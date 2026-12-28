package com.tassve.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Milestone 4.6A Full-Height 4x4 WorkspaceView (#8, #21, #24):
 *  - ZERO hardcoded top clock stealing half the screen!
 *  - Renders real movable/resizable widgets (At a Glance, Stacked Pixel Clock,
 *    Scalloped Analog Clock, Battery & RAM Pill) directly on the 4x4 grid!
 *  - Long-press widget enters resize/drag mode (resize handle toggles sizes!)
 *  - Drag-to-top "× Remove" pill removes icons or widgets cleanly
 *  - Real-time onScrollProgress(pageOffset, pageCount) drives animated page indicator (#24)
 */
final class WorkspaceView extends View {
    interface Callbacks {
        void onLaunchApp(AppItem item, int iconLeft, int iconTop, int iconW, int iconH);
        void onLongPressEmpty();
        void onSwipeUpDrawer();
        void onSwipeDownShade();
        void onScrollProgress(float pageOffset, int pageCount);
        void onLayoutModified();
        void onWidgetTap(WidgetItem widget);
        boolean onTryDropToDock(int pageIdx, AppItem item, float rawX, float rawY);
        void onDragOverlayChanged(boolean active, float rawX, float rawY);
    }

    private final LayoutStore mStore;
    private final IconPackManager mIcons;
    private ThemeManager mTheme;
    private final Callbacks mCallbacks;

    private final OverScroller mScroller;
    private VelocityTracker mVelocity;
    private final int mTouchSlop;
    private final int mMinFlingVel;
    private final android.os.Handler mHandler = new android.os.Handler();

    private int mCurrentPage = 0;
    private int mBatteryPct = 50;
    private boolean mBatteryCharging = false;

    private float mDownX, mDownY, mLastX;
    private boolean mDraggingHorizontal = false;
    private boolean mLongPressFired = false;
    private boolean mSwipeUpTriggered = false;

    // Dragging icon OR widget
    private boolean mDraggingIcon = false;
    private AppItem mDragItem = null;
    private WidgetItem mDragWidget = null;
    private WidgetItem mSelectedWidget = null; // shows resize frame!
    private int mDragFromPage = -1;
    private int mDragFromSlot = -1;
    private float mDragX, mDragY;
    private boolean mOverRemoveZone = false;
    private int mEdgeFlipDir = 0; // -1 left, +1 right, 0 none
    private static final float EDGE_ZONE_PX = 22f;
    private static final long EDGE_FLIP_DELAY_MS = 400L;
    private static final int MAX_PAGES = 8;

    private final Runnable mEdgeFlipRunnable = new Runnable() {
        @Override
        public void run() {
            if (mEdgeFlipDir == 0) return;
            if (mEdgeFlipDir < 0 && mCurrentPage > 0) {
                smoothScrollToPage(mCurrentPage - 1);
            } else if (mEdgeFlipDir > 0) {
                if (mCurrentPage < mStore.pages.size() - 1) {
                    smoothScrollToPage(mCurrentPage + 1);
                } else if (mStore.pages.size() < MAX_PAGES) {
                    int np = mStore.addPage();
                    smoothScrollToPage(np);
                    if (mCallbacks != null) mCallbacks.onLayoutModified();
                }
            }
            mEdgeFlipDir = 0;
        }
    };

    private final Paint mBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mClockBig = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGhostPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mTempRect = new RectF();
    private final Rect mSrcRect = new Rect(0, 0, IconPackManager.ICON_PX, IconPackManager.ICON_PX);
    private final RectF mDstRect = new RectF();
    private final Path mScallopPath = new Path();

    private final Runnable mLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mDraggingHorizontal || mSwipeUpTriggered) return;
            mLongPressFired = true;
            AppItem hitApp = hitTestItem(mCurrentPage, mDownX, mDownY);
            if (hitApp != null) {
                mSelectedWidget = null;
                startIconDrag(hitApp, mCurrentPage, mDownX, mDownY);
                return;
            }
            WidgetItem hitW = hitTestWidget(mCurrentPage, mDownX, mDownY);
            if (hitW != null) {
                mSelectedWidget = hitW;
                mDraggingIcon = true;
                mDragWidget = hitW;
                mDragItem = null;
                mDragFromPage = mCurrentPage;
                mDragX = mDownX;
                mDragY = mDownY;
                mOverRemoveZone = mDownY < 26f;
                invalidate();
                return;
            }
            mSelectedWidget = null;
            if (mCallbacks != null) mCallbacks.onLongPressEmpty();
            invalidate();
        }
    };

    WorkspaceView(Context context, LayoutStore store, IconPackManager icons,
                  ThemeManager theme, Callbacks callbacks) {
        super(context);
        mStore = store;
        mIcons = icons;
        mTheme = theme;
        mCallbacks = callbacks;
        mScroller = new OverScroller(context);
        ViewConfiguration vc = ViewConfiguration.get(context);
        mTouchSlop = vc.getScaledTouchSlop();
        mMinFlingVel = vc.getScaledMinimumFlingVelocity();
        mCurrentPage = clampPage(store.mainPage);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);

        mLabelPaint.setTypeface(normal);
        mLabelPaint.setTextSize(8.8f);
        mLabelPaint.setColor(ThemeManager.INK_PRIMARY);
        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        mLabelPaint.setShadowLayer(2.5f, 0f, 1f, 0xCC000000);

        mTextPaint.setTypeface(normal);
        mTextPaint.setColor(ThemeManager.INK_PRIMARY);
        mTextPaint.setTextAlign(Paint.Align.CENTER);

        mClockBig.setTypeface(bold);
        mClockBig.setTextAlign(Paint.Align.CENTER);
        mClockBig.setShadowLayer(4f, 0f, 1f, 0x99000000);

        mStrokePaint.setStyle(Paint.Style.STROKE);
        mStrokePaint.setStrokeWidth(1.5f);

        mGhostPaint.setAlpha(220);
        mGhostPaint.setFilterBitmap(true);
    }

    void setBatteryState(int pct, boolean charging) {
        mBatteryPct = pct;
        mBatteryCharging = charging;
        invalidate();
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        invalidate();
    }

    int getMaxSlots() {
        return LayoutStore.MAX_SLOTS;
    }

    int getCurrentPage() {
        return mCurrentPage;
    }

    boolean isDragging() {
        return mDraggingIcon;
    }

    void cancelEdgeFlip() {
        mEdgeFlipDir = 0;
        mHandler.removeCallbacks(mEdgeFlipRunnable);
    }

    void checkExternalEdgeFlip(float rawX) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        updateEdgeFlip(rawX - loc[0]);
    }

    private void updateEdgeFlip(float localX) {
        int dir = 0;
        if (localX < EDGE_ZONE_PX && mCurrentPage > 0) dir = -1;
        else if (localX > getWidth() - EDGE_ZONE_PX && (mCurrentPage < mStore.pages.size() - 1 || mStore.pages.size() < MAX_PAGES)) dir = 1;
        if (dir != mEdgeFlipDir) {
            mHandler.removeCallbacks(mEdgeFlipRunnable);
            mEdgeFlipDir = dir;
            if (dir != 0) {
                mHandler.postDelayed(mEdgeFlipRunnable, EDGE_FLIP_DELAY_MS);
            }
        }
    }

    void clearWidgetSelection() {
        if (mSelectedWidget != null) {
            mSelectedWidget = null;
            invalidate();
        }
    }

    void snapToPage(int page) {
        mCurrentPage = clampPage(page);
        mScroller.abortAnimation();
        scrollTo(mCurrentPage * Math.max(1, getWidth()), 0);
        notifyProgress();
        invalidate();
    }

    void smoothScrollToPage(int page) {
        int target = clampPage(page);
        int w = Math.max(1, getWidth());
        int targetX = target * w;
        int dx = targetX - getScrollX();
        mCurrentPage = target;
        mScroller.startScroll(getScrollX(), 0, dx, 0, Math.min(260, Math.max(140, Math.abs(dx))));
        notifyProgress();
        invalidate();
    }

    private void notifyProgress() {
        if (mCallbacks == null) return;
        int w = Math.max(1, getWidth());
        float frac = Math.max(0f, Math.min(mStore.pages.size() - 1, getScrollX() / (float) w));
        mCallbacks.onScrollProgress(frac, mStore.pages.size());
    }

    private int clampPage(int p) {
        int count = Math.max(1, mStore.pages.size());
        return p < 0 ? 0 : (p >= count ? count - 1 : p);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0) {
            mCurrentPage = clampPage(mCurrentPage);
            scrollTo(mCurrentPage * w, 0);
            notifyProgress();
        }
    }

    @Override
    public void computeScroll() {
        if (mScroller.computeScrollOffset()) {
            scrollTo(mScroller.getCurrX(), 0);
            notifyProgress();
            invalidate();
        }
    }

    private float cellWidth() {
        return (getWidth() - 12f) / LayoutStore.COLS;
    }

    private float cellHeight() {
        return (getHeight() - 8f) / LayoutStore.ROWS;
    }

    private RectF iconRectForSlot(int pageIndex, int slot) {
        int col = slot % LayoutStore.COLS;
        int row = slot / LayoutStore.COLS;
        float cw = cellWidth();
        float ch = cellHeight();
        float cx = pageIndex * getWidth() + 6f + col * cw + cw / 2f;
        float iconSz = Math.min(IconPackManager.ICON_PX, Math.min(cw - 8f, ch - 15f));
        float top = 4f + row * ch + Math.max(1f, (ch - iconSz - 13f) / 2f);
        mDstRect.set(cx - iconSz / 2f, top, cx + iconSz / 2f, top + iconSz);
        return mDstRect;
    }

    private RectF rectForWidget(int pageIndex, WidgetItem w) {
        float cw = cellWidth();
        float ch = cellHeight();
        float left = pageIndex * getWidth() + 6f + w.col * cw + 3f;
        float top = 4f + w.row * ch + 3f;
        float right = left + w.spanX * cw - 6f;
        float bottom = top + w.spanY * ch - 6f;
        mTempRect.set(left, top, right, bottom);
        return mTempRect;
    }

    private int[] cellAt(float localX, float localY) {
        float cw = cellWidth();
        float ch = cellHeight();
        int col = (int) ((localX - 6f) / cw);
        int row = (int) ((localY - 4f) / ch);
        if (col < 0) col = 0;
        if (col >= LayoutStore.COLS) col = LayoutStore.COLS - 1;
        if (row < 0) row = 0;
        if (row >= LayoutStore.ROWS) row = LayoutStore.ROWS - 1;
        return new int[]{col, row};
    }

    private AppItem hitTestItem(int pageIdx, float localX, float localY) {
        if (pageIdx < 0 || pageIdx >= mStore.pages.size()) return null;
        if (localX < 6f || localX > getWidth() - 6f || localY < 0f || localY > getHeight()) return null;
        int[] cr = cellAt(localX, localY);
        int targetSlot = cr[1] * LayoutStore.COLS + cr[0];
        for (AppItem it : mStore.pages.get(pageIdx)) {
            if (it.slot == targetSlot) return it;
        }
        return null;
    }

    private WidgetItem hitTestWidget(int pageIdx, float localX, float localY) {
        if (pageIdx < 0 || pageIdx >= mStore.widgets.size()) return null;
        int[] cr = cellAt(localX, localY);
        for (WidgetItem w : mStore.widgets.get(pageIdx)) {
            if (w.occupies(cr[0], cr[1])) return w;
        }
        return null;
    }

    private boolean hitResizeHandle(int pageIdx, WidgetItem w, float localX, float localY) {
        RectF r = rectForWidget(pageIdx, w);
        float rx = r.right - pageIdx * getWidth();
        float ry = r.bottom;
        return Math.abs(localX - rx) <= 18f && Math.abs(localY - ry) <= 18f;
    }

    private void startIconDrag(AppItem item, int pageIdx, float x, float y) {
        mDraggingIcon = true;
        mDragItem = item;
        mDragWidget = null;
        mDragFromPage = pageIdx;
        mDragFromSlot = item.slot;
        mDragX = x;
        mDragY = y;
        mOverRemoveZone = y < 26f;
        invalidate();
    }

    private void finishDrag(float x, float y) {
        cancelEdgeFlip();
        int targetPage = mCurrentPage;
        while (mStore.widgets.size() < mStore.pages.size()) {
            mStore.widgets.add(new java.util.ArrayList<WidgetItem>());
        }
        if (mDragWidget != null && mDragFromPage >= 0 && mDragFromPage < mStore.widgets.size()) {
            List<WidgetItem> srcWl = mStore.widgets.get(mDragFromPage);
            if (mOverRemoveZone) {
                srcWl.remove(mDragWidget);
                mSelectedWidget = null;
                mStore.save();
                if (mCallbacks != null) mCallbacks.onLayoutModified();
            } else {
                int[] cr = cellAt(x, y);
                int nc = Math.max(0, Math.min(LayoutStore.COLS - mDragWidget.spanX, cr[0]));
                int nr = Math.max(0, Math.min(LayoutStore.ROWS - mDragWidget.spanY, cr[1]));
                WidgetItem ignore = (targetPage == mDragFromPage) ? mDragWidget : null;
                if (mStore.isRectFree(targetPage, nc, nr, mDragWidget.spanX, mDragWidget.spanY, ignore)) {
                    if (targetPage != mDragFromPage) {
                        srcWl.remove(mDragWidget);
                        mStore.widgets.get(targetPage).add(mDragWidget);
                    }
                    mDragWidget.col = nc;
                    mDragWidget.row = nr;
                    mStore.save();
                    if (mCallbacks != null) mCallbacks.onLayoutModified();
                } else if (targetPage != mDragFromPage) {
                    // Find any free slot on target page
                    for (int r = 0; r <= LayoutStore.ROWS - mDragWidget.spanY; r++) {
                        boolean placed = false;
                        for (int c = 0; c <= LayoutStore.COLS - mDragWidget.spanX; c++) {
                            if (mStore.isRectFree(targetPage, c, r, mDragWidget.spanX, mDragWidget.spanY, null)) {
                                srcWl.remove(mDragWidget);
                                mDragWidget.col = c;
                                mDragWidget.row = r;
                                mStore.widgets.get(targetPage).add(mDragWidget);
                                mStore.save();
                                if (mCallbacks != null) mCallbacks.onLayoutModified();
                                placed = true;
                                break;
                            }
                        }
                        if (placed) break;
                    }
                }
            }
        } else if (mDragItem != null && mDragFromPage >= 0 && mDragFromPage < mStore.pages.size()) {
            List<AppItem> srcPage = mStore.pages.get(mDragFromPage);
            List<AppItem> dstPage = mStore.pages.get(targetPage);
            if (mOverRemoveZone) {
                srcPage.remove(mDragItem);
                mStore.save();
                if (mCallbacks != null) mCallbacks.onLayoutModified();
            } else if (y > getHeight() - 4f && mCallbacks != null) {
                // Dragged down into the unlocked dock region!
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                mCallbacks.onTryDropToDock(mDragFromPage, mDragItem, loc[0] + x, loc[1] + y);
            } else {
                int[] cr = cellAt(x, y);
                int targetSlot = cr[1] * LayoutStore.COLS + cr[0];
                if (targetPage != mDragFromPage) {
                    if (mStore.isCellFree(targetPage, cr[0], cr[1], null, null)) {
                        srcPage.remove(mDragItem);
                        mDragItem.slot = targetSlot;
                        dstPage.add(mDragItem);
                        mStore.save();
                        if (mCallbacks != null) mCallbacks.onLayoutModified();
                    } else {
                        // Swap across pages if occupied by an app icon (not widget)
                        AppItem occ = null;
                        for (AppItem it : dstPage) {
                            if (it.slot == targetSlot) { occ = it; break; }
                        }
                        if (occ != null) {
                            srcPage.remove(mDragItem);
                            dstPage.remove(occ);
                            occ.slot = mDragFromSlot;
                            mDragItem.slot = targetSlot;
                            srcPage.add(occ);
                            dstPage.add(mDragItem);
                            mStore.save();
                            if (mCallbacks != null) mCallbacks.onLayoutModified();
                        } else {
                            int free = mStore.firstFreeSlot(targetPage);
                            if (free >= 0) {
                                srcPage.remove(mDragItem);
                                mDragItem.slot = free;
                                dstPage.add(mDragItem);
                                mStore.save();
                                if (mCallbacks != null) mCallbacks.onLayoutModified();
                            }
                        }
                    }
                } else if (targetSlot != mDragFromSlot && mStore.isCellFree(mDragFromPage, cr[0], cr[1], null, mDragItem)) {
                    mDragItem.slot = targetSlot;
                    mStore.save();
                    if (mCallbacks != null) mCallbacks.onLayoutModified();
                } else if (targetSlot != mDragFromSlot) {
                    // Swap with another icon if not occupied by a widget
                    AppItem occ = null;
                    for (AppItem it : srcPage) {
                        if (it != mDragItem && it.slot == targetSlot) { occ = it; break; }
                    }
                    if (occ != null) {
                        occ.slot = mDragFromSlot;
                        mDragItem.slot = targetSlot;
                        mStore.save();
                        if (mCallbacks != null) mCallbacks.onLayoutModified();
                    }
                }
            }
        }
        mDraggingIcon = false;
        mDragItem = null;
        mDragWidget = null;
        mDragFromPage = -1;
        mDragFromSlot = -1;
        mOverRemoveZone = false;
        invalidate();
    }

    /** Renders a miniature page preview card directly into a Canvas for Pixel Overview (#9)! */
    void renderMiniPage(Canvas canvas, int pageIdx, float width, float height) {
        if (pageIdx < 0 || pageIdx >= mStore.pages.size()) return;
        float sx = width / Math.max(1f, getWidth());
        float sy = height / Math.max(1f, getHeight());
        canvas.save();
        canvas.scale(sx, sy);
        canvas.translate(-pageIdx * getWidth(), 0);
        drawPageContent(canvas, pageIdx);
        canvas.restore();
    }

    private void drawPageContent(Canvas canvas, int p) {
        // Draw widgets on this page
        if (p < mStore.widgets.size()) {
            for (WidgetItem wt : mStore.widgets.get(p)) {
                if (mDraggingIcon && wt == mDragWidget) continue;
                RectF r = rectForWidget(p, wt);
                drawWidget(canvas, wt, r, wt == mSelectedWidget);
            }
        }
        // Draw app icons on this page
        float cw = cellWidth();
        for (AppItem it : mStore.pages.get(p)) {
            if (it.slot < 0 || it.slot >= LayoutStore.MAX_SLOTS) continue;
            if (mDraggingIcon && it == mDragItem) continue;
            RectF dst = iconRectForSlot(p, it.slot);
            Bitmap bmp = mIcons.getIcon(it, mTheme);
            if (bmp != null) {
                canvas.drawBitmap(bmp, mSrcRect, dst, mBitmapPaint);
            }
            CharSequence ellip = TextUtils.ellipsize(it.label, mLabelPaint, cw - 3f, TextUtils.TruncateAt.END);
            canvas.drawText(ellip, 0, ellip.length(), dst.centerX(), dst.bottom + 10.5f, mLabelPaint);
        }
    }

    private void drawWidget(Canvas canvas, WidgetItem wt, RectF r, boolean selected) {
        Calendar cal = Calendar.getInstance();
        Date now = cal.getTime();
        boolean is24 = DateFormat.is24HourFormat(getContext());

        if (WidgetItem.TYPE_STACKED_CLOCK.equals(wt.type)) {
            float hPx = r.height();
            boolean showDate = (wt.spanY >= 2 && wt.spanX >= 3);
            float datePad = showDate ? 18f : 0f;
            float availH = Math.max(20f, hPx - datePad);
            float fontSize = Math.min(availH * 0.50f, r.width() * 0.32f);
            mClockBig.setTextSize(fontSize);
            float cx = r.centerX();
            float bodyTop = r.top + datePad;
            float topY = bodyTop + fontSize * 0.86f;
            float botY = topY + fontSize * 0.86f;

            if (showDate) {
                mTextPaint.setTextSize(9.5f);
                mTextPaint.setColor(0xDDF4EFF4);
                mTextPaint.setShadowLayer(2f, 0f, 1f, 0xCC000000);
                String glance = new SimpleDateFormat("EEE, MMM d", Locale.US).format(now)
                        + "  ·  " + (mBatteryCharging ? "↑" : "") + mBatteryPct + "%";
                canvas.drawText(glance, cx, r.top + 12f, mTextPaint);
                mTextPaint.clearShadowLayer();
            }

            mClockBig.setColor(mTheme.accentColor);
            canvas.drawText(new SimpleDateFormat(is24 ? "HH" : "hh", Locale.US).format(now), cx, topY, mClockBig);
            mClockBig.setColor(ThemeManager.INK_PRIMARY);
            canvas.drawText(new SimpleDateFormat("mm", Locale.US).format(now), cx, botY, mClockBig);
        } else if (WidgetItem.TYPE_SCALLOPED_CLOCK.equals(wt.type)) {
            float cx = r.centerX();
            float cy = r.centerY();
            float outerR = Math.min(r.width(), r.height()) * 0.45f;
            int face = mTheme.accentTonalSurface(0xE8242030, 0.24f);
            ScallopedClockRenderer.draw(canvas, mScallopPath, mPillPaint, mStrokePaint,
                    mTextPaint, cx, cy, outerR, face, mTheme.accentColor, ThemeManager.INK_PRIMARY, cal);
        } else if (WidgetItem.TYPE_AT_A_GLANCE.equals(wt.type)) {
            mTextPaint.setTextAlign(Paint.Align.LEFT);
            mTextPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            mTextPaint.setTextSize(12.5f);
            mTextPaint.setColor(ThemeManager.INK_PRIMARY);
            mTextPaint.setShadowLayer(3f, 0f, 1f, 0xBB000000);
            canvas.drawText(new SimpleDateFormat("EEE, MMM d", Locale.US).format(now),
                    r.left + 6f, r.centerY() - 1f, mTextPaint);

            mTextPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            mTextPaint.setTextSize(9.5f);
            mTextPaint.setColor(0xFFDCD6E6);
            String alarm = Settings.System.getString(getContext().getContentResolver(),
                    Settings.System.NEXT_ALARM_FORMATTED);
            String sub = (mBatteryCharging ? "↑" : "") + mBatteryPct + "%";
            if (alarm != null && alarm.trim().length() > 0) sub += "  ·  " + alarm.trim();
            canvas.drawText(sub, r.left + 6f, r.centerY() + 12f, mTextPaint);
            mTextPaint.clearShadowLayer();
            mTextPaint.setTextAlign(Paint.Align.CENTER);
        } else {
            // Battery & RAM pill widget
            mPillPaint.setColor(0xCC1D1B24);
            canvas.drawRoundRect(r, 14f, 14f, mPillPaint);
            mStrokePaint.setColor(mTheme.withAlpha(mTheme.accentColor, 0x66));
            mStrokePaint.setStrokeWidth(1.2f);
            canvas.drawRoundRect(r, 14f, 14f, mStrokePaint);

            String memStr = "RAM";
            try {
                ActivityManager am = (ActivityManager) getContext().getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    memStr = Math.round(mi.availMem / (1024f * 1024f)) + " MB free";
                }
            } catch (Throwable ignored) {
            }
            mTextPaint.setTextSize(10.5f);
            mTextPaint.setColor(mTheme.accentColor);
            canvas.drawText((mBatteryCharging ? "↑" : "") + mBatteryPct + "%  ·  " + memStr,
                    r.centerX(), r.centerY() + 4f, mTextPaint);
        }

        // Long-press resize frame + bottom-right resize knob!
        if (selected) {
            mStrokePaint.setColor(mTheme.accentColor);
            mStrokePaint.setStrokeWidth(2f);
            canvas.drawRoundRect(r, 12f, 12f, mStrokePaint);
            mPillPaint.setColor(mTheme.accentColor);
            canvas.drawCircle(r.right, r.bottom, 6f, mPillPaint);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float scrollX = getScrollX();
        for (int p = 0; p < mStore.pages.size(); p++) {
            float pageLeft = p * w;
            if (pageLeft + w < scrollX - 2 || pageLeft > scrollX + w + 2) continue;
            drawPageContent(canvas, p);
        }

        // Drag-to-remove pill + ghost preview
        if (mDraggingIcon && (mDragItem != null || mDragWidget != null)) {
            float pillW = 94f;
            float pillTop = 2f;
            mTempRect.set(scrollX + w / 2f - pillW / 2f, pillTop, scrollX + w / 2f + pillW / 2f, pillTop + 22f);
            mPillPaint.setColor(mOverRemoveZone ? 0xE6B3261E : 0xEE1D1B24);
            canvas.drawRoundRect(mTempRect, 11f, 11f, mPillPaint);
            mTextPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            mTextPaint.setTextSize(10f);
            mTextPaint.setColor(mOverRemoveZone ? 0xFFFFFFFF : mTheme.accentColor);
            canvas.drawText("×  Remove", scrollX + w / 2f, pillTop + 14.5f, mTextPaint);
            mTextPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));

            if (mDragItem != null) {
                Bitmap bmp = mIcons.getIcon(mDragItem, mTheme);
                if (bmp != null) {
                    float sz = IconPackManager.ICON_PX + 6f;
                    mDstRect.set(scrollX + mDragX - sz / 2f, mDragY - sz / 2f,
                            scrollX + mDragX + sz / 2f, mDragY + sz / 2f);
                    canvas.drawBitmap(bmp, mSrcRect, mDstRect, mGhostPaint);
                }
            } else if (mDragWidget != null) {
                float ww = mDragWidget.spanX * cellWidth() * 0.6f;
                float hh = mDragWidget.spanY * cellHeight() * 0.6f;
                mTempRect.set(scrollX + mDragX - ww / 2f, mDragY - hh / 2f,
                        scrollX + mDragX + ww / 2f, mDragY + hh / 2f);
                mPillPaint.setColor(0x66D0BCFF);
                canvas.drawRoundRect(mTempRect, 12f, 12f, mPillPaint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mVelocity == null) mVelocity = VelocityTracker.obtain();
        mVelocity.addMovement(ev);

        float x = ev.getX();
        float y = ev.getY();

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mScroller.abortAnimation();
                mDownX = x;
                mDownY = y;
                mLastX = x;
                mDraggingHorizontal = false;
                mLongPressFired = false;
                mSwipeUpTriggered = false;
                mHandler.removeCallbacks(mLongPressRunnable);

                // If a widget resize handle is tapped, cycle its size immediately!
                if (mSelectedWidget != null && hitResizeHandle(mCurrentPage, mSelectedWidget, x, y)) {
                    mSelectedWidget.toggleSize(LayoutStore.COLS, LayoutStore.ROWS);
                    mStore.save();
                    invalidate();
                    return true;
                }
                mHandler.postDelayed(mLongPressRunnable, ViewConfiguration.getLongPressTimeout());
                return true;

            case MotionEvent.ACTION_MOVE:
                if (mDraggingIcon) {
                    mDragX = x;
                    mDragY = y;
                    mOverRemoveZone = y < 26f;
                    updateEdgeFlip(x);
                    invalidate();
                    return true;
                }
                float dx = x - mDownX;
                float dy = y - mDownY;
                if (!mDraggingHorizontal && Math.abs(dy) > mTouchSlop * 1.5f && dy > 0 && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                    mHandler.removeCallbacks(mLongPressRunnable);
                    if (!mSwipeUpTriggered && mCallbacks != null) {
                        mSwipeUpTriggered = true;
                        mCallbacks.onSwipeDownShade();
                    }
                    return true;
                }
                if (!mDraggingHorizontal && Math.abs(dy) > mTouchSlop * 1.6f && dy < 0 && Math.abs(dy) > Math.abs(dx) * 1.3f) {
                    mHandler.removeCallbacks(mLongPressRunnable);
                    if (!mSwipeUpTriggered && mCallbacks != null) {
                        mSwipeUpTriggered = true;
                        mCallbacks.onSwipeUpDrawer();
                    }
                    return true;
                }
                if (!mDraggingHorizontal && Math.abs(dx) > mTouchSlop && Math.abs(dx) >= Math.abs(dy)) {
                    mHandler.removeCallbacks(mLongPressRunnable);
                    mSelectedWidget = null;
                    mDraggingHorizontal = true;
                }
                if (mDraggingHorizontal) {
                    float step = mLastX - x;
                    int maxScroll = Math.max(0, (mStore.pages.size() - 1) * getWidth());
                    int target = Math.round(getScrollX() + step);
                    if (target < -18) target = -18;
                    if (target > maxScroll + 18) target = maxScroll + 18;
                    scrollTo(target, 0);
                    notifyProgress();
                }
                mLastX = x;
                return true;

            case MotionEvent.ACTION_UP:
                mHandler.removeCallbacks(mLongPressRunnable);
                if (mDraggingIcon) {
                    finishDrag(x, y);
                } else if (mDraggingHorizontal) {
                    mVelocity.computeCurrentVelocity(1000);
                    float vx = mVelocity.getXVelocity();
                    int w = Math.max(1, getWidth());
                    int page = mCurrentPage;
                    if (vx < -mMinFlingVel * 3 && page < mStore.pages.size() - 1) page++;
                    else if (vx > mMinFlingVel * 3 && page > 0) page--;
                    else page = Math.round(getScrollX() / (float) w);
                    smoothScrollToPage(page);
                } else if (!mLongPressFired && !mSwipeUpTriggered) {
                    AppItem hit = hitTestItem(mCurrentPage, x, y);
                    if (hit != null && mCallbacks != null) {
                        mSelectedWidget = null;
                        RectF r = iconRectForSlot(mCurrentPage, hit.slot);
                        int screenLeft = Math.round(r.left - mCurrentPage * getWidth());
                        mCallbacks.onLaunchApp(hit, screenLeft, Math.round(r.top),
                                Math.round(r.width()), Math.round(r.height()));
                    } else {
                        WidgetItem hw = hitTestWidget(mCurrentPage, x, y);
                        if (hw != null && mCallbacks != null) {
                            mSelectedWidget = null;
                            mCallbacks.onWidgetTap(hw);
                        } else {
                            clearWidgetSelection();
                        }
                    }
                }
                recycleVelocity();
                return true;

            case MotionEvent.ACTION_CANCEL:
                mHandler.removeCallbacks(mLongPressRunnable);
                cancelEdgeFlip();
                if (mDraggingIcon) {
                    mDraggingIcon = false;
                    mDragItem = null;
                    mDragWidget = null;
                    invalidate();
                } else if (mDraggingHorizontal) {
                    smoothScrollToPage(mCurrentPage);
                }
                recycleVelocity();
                return true;
        }
        return super.onTouchEvent(ev);
    }

    /**
     * Returns the visible screen-local bounds of an app icon on the current Home page,
     * or null if the app is not placed on the current page.
     */
    Rect findIconLocalRect(String packageName) {
        if (packageName == null || mCurrentPage < 0 || mCurrentPage >= mStore.pages.size()) return null;
        for (AppItem it : mStore.pages.get(mCurrentPage)) {
            if (packageName.equals(it.packageName)) {
                RectF r = iconRectForSlot(mCurrentPage, it.slot);
                int offX = mCurrentPage * getWidth();
                return new Rect(
                        Math.round(r.left - offX),
                        Math.round(r.top),
                        Math.round(r.right - offX),
                        Math.round(r.bottom));
            }
        }
        return null;
    }

    /** Converts screen coordinates into a workspace cell (col, row). */
    int[] cellAtScreen(float rawX, float rawY) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        return cellAt(rawX - loc[0], rawY - loc[1]);
    }

    boolean isScreenPointInside(float rawX, float rawY) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        return rawY >= loc[1] && rawY <= loc[1] + getHeight()
                && rawX >= loc[0] && rawX <= loc[0] + getWidth();
    }

    private void recycleVelocity() {
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
    }
}
