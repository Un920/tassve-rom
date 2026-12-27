package com.tassve.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

import java.util.List;

/**
 * Ultra-lean multi-page horizontal swipe pager with VelocityTracker + OverScroller,
 * clean 4x2 / 4x3 icon grid, drag-and-drop move/swap/remove, long-press empty space
 * to open Page Manager, and vertical swipe-up gesture to reveal AppDrawerSheet.
 */
final class WorkspaceView extends View {
    interface Callbacks {
        void onLaunchApp(AppItem item, int iconLeft, int iconTop, int iconW, int iconH);
        void onLongPressEmpty();
        void onSwipeUpDrawer();
        void onPageChanged(int pageIndex, int pageCount);
        void onLayoutModified();
    }

    private final LayoutStore mStore;
    private final IconPackManager mIcons;
    private ThemeManager mTheme;
    private final Callbacks mCallbacks;

    private final OverScroller mScroller;
    private VelocityTracker mVelocity;
    private final int mTouchSlop;
    private final int mMinFlingVel;
    private final Handler mHandler = new Handler();

    private int mCurrentPage = 0;
    private int mRows = 2;

    // Touch & gesture tracking
    private float mDownX, mDownY;
    private float mLastX;
    private boolean mDraggingHorizontal = false;
    private boolean mLongPressFired = false;
    private boolean mSwipeUpTriggered = false;

    // Drag-and-drop icon state
    private boolean mDraggingIcon = false;
    private AppItem mDragItem = null;
    private int mDragFromPage = -1;
    private int mDragFromSlot = -1;
    private float mDragX, mDragY;
    private boolean mOverRemoveZone = false;

    private final Paint mBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRemoveBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRemoveTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGhostPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mTempRect = new RectF();
    private final Rect mSrcRect = new Rect(0, 0, IconPackManager.ICON_PX, IconPackManager.ICON_PX);
    private final RectF mDstRect = new RectF();

    private final Runnable mLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mDraggingHorizontal || mSwipeUpTriggered) return;
            mLongPressFired = true;
            AppItem hit = hitTestItem(mCurrentPage, mDownX, mDownY);
            if (hit != null) {
                startIconDrag(hit, mCurrentPage, mDownX, mDownY);
            } else if (mCallbacks != null) {
                mCallbacks.onLongPressEmpty();
            }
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

        mLabelPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        mLabelPaint.setTextSize(8.8f);
        mLabelPaint.setColor(ThemeManager.INK_PRIMARY);
        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        mLabelPaint.setShadowLayer(2.5f, 0f, 1f, 0xCC000000);

        mRemoveBgPaint.setStyle(Paint.Style.FILL);
        mRemoveBgPaint.setColor(0xDD2B2933);

        mRemoveTextPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        mRemoveTextPaint.setTextSize(10f);
        mRemoveTextPaint.setColor(ThemeManager.INK_PRIMARY);
        mRemoveTextPaint.setTextAlign(Paint.Align.CENTER);

        mGhostPaint.setAlpha(220);
        mGhostPaint.setFilterBitmap(true);
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        int nextRows = "minimal".equals(theme.clockWidgetStyle) ? 3 : 2;
        if (nextRows != mRows) {
            mRows = nextRows;
            requestLayout();
        }
        invalidate();
    }

    int getMaxSlots() {
        return LayoutStore.COLS * mRows;
    }

    int getCurrentPage() {
        return mCurrentPage;
    }

    void snapToPage(int page) {
        mCurrentPage = clampPage(page);
        mScroller.abortAnimation();
        scrollTo(mCurrentPage * Math.max(1, getWidth()), 0);
        notifyPageChanged();
        invalidate();
    }

    void smoothScrollToPage(int page) {
        int target = clampPage(page);
        int w = Math.max(1, getWidth());
        int targetX = target * w;
        int dx = targetX - getScrollX();
        mCurrentPage = target;
        mScroller.startScroll(getScrollX(), 0, dx, 0, Math.min(280, Math.max(140, Math.abs(dx))));
        notifyPageChanged();
        invalidate();
    }

    private void notifyPageChanged() {
        if (mCallbacks != null) mCallbacks.onPageChanged(mCurrentPage, mStore.pages.size());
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
        }
    }

    @Override
    public void computeScroll() {
        if (mScroller.computeScrollOffset()) {
            scrollTo(mScroller.getCurrX(), 0);
            invalidate();
        }
    }

    private float cellWidth() {
        return (getWidth() - 12f) / LayoutStore.COLS;
    }

    private float cellHeight() {
        return (getHeight() - 4f) / mRows;
    }

    private RectF iconRectForSlot(int pageIndex, int slot) {
        int col = slot % LayoutStore.COLS;
        int row = slot / LayoutStore.COLS;
        float cw = cellWidth();
        float ch = cellHeight();
        float cx = pageIndex * getWidth() + 6f + col * cw + cw / 2f;
        float iconSz = Math.min(IconPackManager.ICON_PX, Math.min(cw - 8f, ch - 16f));
        float top = 2f + row * ch + Math.max(1f, (ch - iconSz - 14f) / 2f);
        mDstRect.set(cx - iconSz / 2f, top, cx + iconSz / 2f, top + iconSz);
        return mDstRect;
    }

    private int slotAt(float localX, float localY) {
        float cw = cellWidth();
        float ch = cellHeight();
        int col = (int) ((localX - 6f) / cw);
        int row = (int) ((localY - 2f) / ch);
        if (col < 0) col = 0;
        if (col >= LayoutStore.COLS) col = LayoutStore.COLS - 1;
        if (row < 0) row = 0;
        if (row >= mRows) row = mRows - 1;
        return row * LayoutStore.COLS + col;
    }

    private AppItem hitTestItem(int pageIdx, float localX, float localY) {
        if (pageIdx < 0 || pageIdx >= mStore.pages.size()) return null;
        float cw = cellWidth();
        float ch = cellHeight();
        if (localX < 6f || localX > getWidth() - 6f || localY < 0f || localY > getHeight()) return null;
        int col = (int) ((localX - 6f) / cw);
        int row = (int) ((localY - 2f) / ch);
        if (col < 0 || col >= LayoutStore.COLS || row < 0 || row >= mRows) return null;
        int targetSlot = row * LayoutStore.COLS + col;
        for (AppItem it : mStore.pages.get(pageIdx)) {
            if (it.slot == targetSlot) return it;
        }
        return null;
    }

    private void startIconDrag(AppItem item, int pageIdx, float x, float y) {
        mDraggingIcon = true;
        mDragItem = item;
        mDragFromPage = pageIdx;
        mDragFromSlot = item.slot;
        mDragX = x;
        mDragY = y;
        mOverRemoveZone = y < 24f;
        invalidate();
    }

    private void finishIconDrag(float x, float y) {
        if (mDragItem != null && mDragFromPage >= 0 && mDragFromPage < mStore.pages.size()) {
            List<AppItem> page = mStore.pages.get(mDragFromPage);
            if (mOverRemoveZone) {
                page.remove(mDragItem);
                mStore.save();
                if (mCallbacks != null) mCallbacks.onLayoutModified();
            } else {
                int targetSlot = slotAt(x, y);
                if (targetSlot != mDragFromSlot) {
                    AppItem occupant = null;
                    for (AppItem it : page) {
                        if (it != mDragItem && it.slot == targetSlot) {
                            occupant = it;
                            break;
                        }
                    }
                    if (occupant != null) {
                        occupant.slot = mDragFromSlot;
                    }
                    mDragItem.slot = targetSlot;
                    mStore.save();
                    if (mCallbacks != null) mCallbacks.onLayoutModified();
                }
            }
        }
        mDraggingIcon = false;
        mDragItem = null;
        mDragFromPage = -1;
        mDragFromSlot = -1;
        mOverRemoveZone = false;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        int pageCount = mStore.pages.size();
        float cw = cellWidth();
        float scrollX = getScrollX();

        for (int p = 0; p < pageCount; p++) {
            float pageLeft = p * w;
            if (pageLeft + w < scrollX - 2 || pageLeft > scrollX + w + 2) continue;

            List<AppItem> items = mStore.pages.get(p);
            for (AppItem it : items) {
                if (it.slot < 0 || it.slot >= getMaxSlots()) continue;
                if (mDraggingIcon && it == mDragItem) continue;

                RectF dst = iconRectForSlot(p, it.slot);
                Bitmap bmp = mIcons.getIcon(it, mTheme);
                if (bmp != null) {
                    canvas.drawBitmap(bmp, mSrcRect, dst, mBitmapPaint);
                }
                CharSequence ellip = TextUtils.ellipsize(it.label, mLabelPaint, cw - 3f, TextUtils.TruncateAt.END);
                canvas.drawText(ellip, 0, ellip.length(), dst.centerX(), dst.bottom + 11f, mLabelPaint);
            }
        }

        // Draw active drag-and-drop overlay
        if (mDraggingIcon && mDragItem != null) {
            float pillW = 92f;
            float pillTop = 2f;
            mTempRect.set(scrollX + w / 2f - pillW / 2f, pillTop, scrollX + w / 2f + pillW / 2f, pillTop + 20f);
            mRemoveBgPaint.setColor(mOverRemoveZone ? 0xE6B3261E : 0xDD1D1B24);
            canvas.drawRoundRect(mTempRect, 10f, 10f, mRemoveBgPaint);
            mRemoveTextPaint.setColor(mOverRemoveZone ? 0xFFFFFFFF : mTheme.accentColor);
            canvas.drawText("×  Remove", scrollX + w / 2f, pillTop + 13.5f, mRemoveTextPaint);

            Bitmap bmp = mIcons.getIcon(mDragItem, mTheme);
            if (bmp != null) {
                float sz = IconPackManager.ICON_PX + 6f;
                mDstRect.set(scrollX + mDragX - sz / 2f, mDragY - sz / 2f,
                        scrollX + mDragX + sz / 2f, mDragY + sz / 2f);
                canvas.drawBitmap(bmp, mSrcRect, mDstRect, mGhostPaint);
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
                mHandler.postDelayed(mLongPressRunnable, ViewConfiguration.getLongPressTimeout());
                return true;

            case MotionEvent.ACTION_MOVE:
                if (mDraggingIcon) {
                    mDragX = x;
                    mDragY = y;
                    mOverRemoveZone = y < 24f;
                    invalidate();
                    return true;
                }
                float dx = x - mDownX;
                float dy = y - mDownY;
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
                    mDraggingHorizontal = true;
                }
                if (mDraggingHorizontal) {
                    float step = mLastX - x;
                    int maxScroll = Math.max(0, (mStore.pages.size() - 1) * getWidth());
                    int target = Math.round(getScrollX() + step);
                    if (target < -16) target = -16;
                    if (target > maxScroll + 16) target = maxScroll + 16;
                    scrollTo(target, 0);
                }
                mLastX = x;
                return true;

            case MotionEvent.ACTION_UP:
                mHandler.removeCallbacks(mLongPressRunnable);
                if (mDraggingIcon) {
                    finishIconDrag(x, y);
                } else if (mDraggingHorizontal) {
                    mVelocity.computeCurrentVelocity(1000);
                    float vx = mVelocity.getXVelocity();
                    int w = Math.max(1, getWidth());
                    int page = mCurrentPage;
                    if (vx < -mMinFlingVel * 3 && page < mStore.pages.size() - 1) {
                        page++;
                    } else if (vx > mMinFlingVel * 3 && page > 0) {
                        page--;
                    } else {
                        page = Math.round(getScrollX() / (float) w);
                    }
                    smoothScrollToPage(page);
                } else if (!mLongPressFired && !mSwipeUpTriggered) {
                    AppItem hit = hitTestItem(mCurrentPage, x, y);
                    if (hit != null && mCallbacks != null) {
                        RectF r = iconRectForSlot(mCurrentPage, hit.slot);
                        int screenLeft = Math.round(r.left - mCurrentPage * getWidth());
                        mCallbacks.onLaunchApp(hit, screenLeft, Math.round(r.top),
                                Math.round(r.width()), Math.round(r.height()));
                    }
                }
                recycleVelocity();
                return true;

            case MotionEvent.ACTION_CANCEL:
                mHandler.removeCallbacks(mLongPressRunnable);
                if (mDraggingIcon) {
                    mDraggingIcon = false;
                    mDragItem = null;
                    invalidate();
                } else if (mDraggingHorizontal) {
                    smoothScrollToPage(mCurrentPage);
                }
                recycleVelocity();
                return true;
        }
        return super.onTouchEvent(ev);
    }

    private void recycleVelocity() {
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
    }
}
