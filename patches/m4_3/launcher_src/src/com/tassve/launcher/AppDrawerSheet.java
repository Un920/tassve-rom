package com.tassve.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Milestone 4.7B Frosted Interactive App Drawer (#8, #9, #17, #30):
 *  - ZERO AlertDialog calls!
 *  - Reports live open/drag progress (0..1) so Home workspace/dock icons fade cleanly 1 -> 0
 *  - Full-alpha multi-pass pre-blurred wallpaper composite with subtle ~38% tint
 *  - Long-press without drag: Pixel-style floating rounded pill menu anchored next to icon
 *  - Long-press WITH drag: closes drawer smoothly & drags icon straight onto Home/Dock
 */
final class AppDrawerSheet extends LinearLayout {
    interface Callbacks {
        void onLaunchApp(AppItem item, View anchor);
        void onAddToHome(AppItem item);
        void onOpenAppInfo(AppItem item);
        void onHideApp(AppItem item);
        void onDismissRequested();
        void onDrawerProgress(float openFraction);
        void onStartDragOut(AppItem item, float rawX, float rawY);
        void onDragOutMove(float rawX, float rawY);
        void onDragOutDrop(AppItem item, float rawX, float rawY);
        FrameLayout getOverlayRoot();
    }

    private final Context mContext;
    private final IconPackManager mIcons;
    private final WallpaperBlurHelper mBlur;
    private final LayoutStore mStore;
    private ThemeManager mTheme;
    private final Callbacks mCallbacks;

    private final EditText mSearchBox;
    private final GridView mGrid;
    private final DrawerAdapter mAdapter;
    private final View mHandleBar;

    private final List<AppItem> mAllApps = new ArrayList<AppItem>();
    private final List<AppItem> mFiltered = new ArrayList<AppItem>();

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClipPath = new Path();
    private final RectF mRect = new RectF();
    private final Rect mSrcRect = new Rect();
    private final Rect mDstRect = new Rect();
    private boolean mOpen = false;
    private int mStatusBarPad = 19;

    private float mDownY = 0f;
    private float mLastRawY = 0f;
    private float mDragStartFrac = 1f;
    private boolean mSwipingClose = false;
    private final int mTouchSlop;
    private VelocityTracker mVelTracker;

    // Smooth zero-overshoot ValueAnimator + pre-baked rounded background cache (no clipPath per frame)
    private float mOpenFraction = 0f;
    private ValueAnimator mSlideAnim;
    private Bitmap mSheetBgCache;
    private int mSheetBgW = 0;
    private int mSheetBgH = 0;
    private boolean mSheetBgDirty = true;

    // Drag-out vs anchor-popup state
    private final Handler mHandler = new Handler();
    private AppItem mPendingItem;
    private View mPendingAnchor;
    private float mItemDownRawX, mItemDownRawY;
    private long mItemDownTimeMs = 0L;
    private boolean mItemPointerDown = false;
    private boolean mItemLongPressed = false;
    private boolean mDraggingOut = false;
    private View mActivePopup;
    private final int mLongPressMs;

    private final Runnable mItemLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mOpen || mSwipingClose || getTranslationY() > 4f
                    || !mItemPointerDown || mPendingItem == null || mPendingAnchor == null || mDraggingOut) {
                return;
            }
            if (android.os.SystemClock.uptimeMillis() - mItemDownTimeMs < mLongPressMs - 20) return;
            mItemLongPressed = true;
            showAnchorPopupFor(mPendingItem, mPendingAnchor);
        }
    };

    private void cancelPendingItemLongPress() {
        mItemPointerDown = false;
        mHandler.removeCallbacks(mItemLongPressRunnable);
    }

    AppDrawerSheet(Context context, IconPackManager icons, WallpaperBlurHelper blur,
                   LayoutStore store, ThemeManager theme, Callbacks callbacks) {
        super(context);
        mContext = context;
        mIcons = icons;
        mBlur = blur;
        mStore = store;
        mTheme = theme;
        mCallbacks = callbacks;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mLongPressMs = Math.max(450, ViewConfiguration.getLongPressTimeout());

        setOrientation(VERTICAL);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        setClickable(true);
        setFocusable(true);
        setVisibility(GONE);

        mScrimPaint.setStyle(Paint.Style.FILL);
        mScrimPaint.setColor(0xEE121116);

        mBorderPaint.setStyle(Paint.Style.STROKE);
        mBorderPaint.setStrokeWidth(1.0f);
        mBorderPaint.setColor(0x40FFFFFF);

        // Top drag handle bar
        LinearLayout handleWrap = new LinearLayout(context);
        handleWrap.setGravity(Gravity.CENTER);
        handleWrap.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 18));
        handleWrap.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onDismissRequested();
            }
        });
        mHandleBar = new View(context);
        handleWrap.addView(mHandleBar, new LayoutParams(36, 3));
        addView(handleWrap);

        // Search pill
        mSearchBox = new EditText(context);
        mSearchBox.setSingleLine(true);
        mSearchBox.setImeOptions(EditorInfo.IME_ACTION_DONE);
        mSearchBox.setHint("Search apps");
        mSearchBox.setHintTextColor(ThemeManager.INK_HINT);
        mSearchBox.setTextColor(ThemeManager.INK_PRIMARY);
        mSearchBox.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
        mSearchBox.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        mSearchBox.setPadding(12, 0, 12, 0);
        LayoutParams sbLp = new LayoutParams(LayoutParams.MATCH_PARENT, 26);
        sbLp.setMargins(10, 0, 10, 6);
        mSearchBox.setLayoutParams(sbLp);
        mSearchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s != null ? s.toString() : "");
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        addView(mSearchBox);

        // 4-column grid
        mGrid = new GridView(context);
        mGrid.setNumColumns(4);
        mGrid.setHorizontalSpacing(2);
        mGrid.setVerticalSpacing(6);
        mGrid.setPadding(6, 6, 6, 18);
        mGrid.setClipToPadding(false);
        mGrid.setClipChildren(false);
        mGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        mGrid.setSelector(android.R.color.transparent);
        mGrid.setVerticalScrollBarEnabled(false);
        mGrid.setCacheColorHint(0);
        mGrid.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        mAdapter = new DrawerAdapter();
        mGrid.setAdapter(mAdapter);
        mGrid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (mItemLongPressed || mDraggingOut) return;
                if (position >= 0 && position < mFiltered.size() && mCallbacks != null) {
                    mCallbacks.onLaunchApp(mFiltered.get(position), view);
                }
            }
        });
        addView(mGrid);

        applyTheme(theme);
    }

    private boolean isGridAtTop() {
        if (mGrid.getChildCount() == 0) return true;
        return mGrid.getFirstVisiblePosition() == 0 && mGrid.getChildAt(0).getTop() >= mGrid.getPaddingTop() - 2;
    }

    private void emitProgress(float frac) {
        if (mCallbacks != null) {
            float clamped = frac < 0f ? 0f : (frac > 1f ? 1f : frac);
            mCallbacks.onDrawerProgress(clamped);
        }
    }

    private float drawerRangePx() {
        return Math.max(240f, getHeight() > 0 ? getHeight() : 320f);
    }

    private void stopSlideAnim() {
        if (mSlideAnim != null) {
            mSlideAnim.cancel();
            mSlideAnim = null;
        }
    }

    private void applyFraction(float frac) {
        float c = frac < 0f ? 0f : (frac > 1f ? 1f : frac);
        mOpenFraction = c;
        float range = drawerRangePx();
        setTranslationY((1f - c) * range);
        if (getAlpha() != 1f) setAlpha(1f);
        emitProgress(c);
    }

    private void animateToFraction(final float target) {
        stopSlideAnim();
        final float clamped = target < 0f ? 0f : (target > 1f ? 1f : target);
        float dist = Math.abs(clamped - mOpenFraction);
        if (dist < 0.005f) {
            applyFraction(clamped);
            if (clamped <= 0.001f && !mOpen) {
                setVisibility(GONE);
                setTranslationY(0f);
            }
            return;
        }
        long dur = Math.max(120L, Math.round(240f * dist));
        mSlideAnim = ValueAnimator.ofFloat(mOpenFraction, clamped);
        mSlideAnim.setDuration(dur);
        mSlideAnim.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        mSlideAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                applyFraction(((Float) animation.getAnimatedValue()).floatValue());
            }
        });
        mSlideAnim.addListener(new AnimatorListenerAdapter() {
            private boolean mCanceled = false;
            @Override public void onAnimationCancel(Animator animation) { mCanceled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                mSlideAnim = null;
                if (mCanceled) return;
                applyFraction(clamped);
                if (clamped <= 0.001f && !mOpen) {
                    setVisibility(GONE);
                    setTranslationY(0f);
                }
            }
        });
        mSlideAnim.start();
    }

    private void invalidateSheetBg() {
        mSheetBgDirty = true;
    }

    private void recycleSheetBg() {
        if (mSheetBgCache != null && !mSheetBgCache.isRecycled()) {
            mSheetBgCache.recycle();
        }
        mSheetBgCache = null;
        mSheetBgW = 0;
        mSheetBgH = 0;
        mSheetBgDirty = true;
    }

    private void ensureSheetBgCache(int w, int h) {
        if (!mSheetBgDirty && mSheetBgCache != null && !mSheetBgCache.isRecycled()
                && mSheetBgW == w && mSheetBgH == h) {
            return;
        }
        if (mSheetBgCache != null && !mSheetBgCache.isRecycled()) {
            mSheetBgCache.recycle();
        }
        mSheetBgCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(mSheetBgCache);
        float top = mStatusBarPad;
        float r = 20f;
        mRect.set(0.5f, top + 0.5f, w - 0.5f, h + r);
        mClipPath.reset();
        mClipPath.addRoundRect(mRect, r, r, Path.Direction.CW);
        c.save();
        c.clipPath(mClipPath);
        Bitmap blurred = mTheme.drawerBlur ? mBlur.getBlurredWallpaper() : null;
        if (blurred != null && !blurred.isRecycled()) {
            mSrcRect.set(0, 0, blurred.getWidth(), blurred.getHeight());
            mDstRect.set(0, 0, w, h);
            c.drawBitmap(blurred, mSrcRect, mDstRect, mBgPaint);
        } else {
            c.drawRect(0, top, w, h, mScrimPaint);
        }
        c.restore();
        c.drawRoundRect(mRect, r, r, mBorderPaint);
        mSheetBgW = w;
        mSheetBgH = h;
        mSheetBgDirty = false;
    }

    @Override
    protected void onDetachedFromWindow() {
        stopSlideAnim();
        recycleSheetBg();
        super.onDetachedFromWindow();
    }

    void beginInteractiveOpen() {
        stopSlideAnim();
        mOpen = true;
        mItemLongPressed = false;
        mDraggingOut = false;
        mGrid.setSelection(0);
        if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
        applyFraction(mOpenFraction);
    }

    void updateInteractiveOpen(float dragUpPx) {
        applyFraction(dragUpPx / drawerRangePx());
    }

    void finishInteractiveOpen(float vyPxPerSec) {
        float range = drawerRangePx();
        float fracVel = (-vyPxPerSec) / range;
        if (mOpenFraction >= 0.22f || fracVel >= 1.2f) {
            mOpen = true;
            animateToFraction(1f);
        } else {
            mOpen = false;
            animateToFraction(0f);
        }
    }

    private void resetVelocity() {
        if (mVelTracker == null) mVelTracker = VelocityTracker.obtain();
        else mVelTracker.clear();
    }

    private void recycleVelocity() {
        if (mVelTracker != null) {
            mVelTracker.recycle();
            mVelTracker = null;
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (mDraggingOut && mPendingItem != null) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_MOVE) {
                if (mCallbacks != null) mCallbacks.onDragOutMove(ev.getRawX(), ev.getRawY());
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                AppItem dropped = mPendingItem;
                mDraggingOut = false;
                mItemLongPressed = false;
                mPendingItem = null;
                mPendingAnchor = null;
                if (mCallbacks != null) mCallbacks.onDragOutDrop(dropped, ev.getRawX(), ev.getRawY());
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (!mOpen) return false;
        if (mDraggingOut) return true;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            mDownY = ev.getRawY();
            mSwipingClose = false;
        } else if (act == MotionEvent.ACTION_MOVE) {
            if (mItemLongPressed && mPendingItem != null) {
                float dx = ev.getRawX() - mItemDownRawX;
                float dy = ev.getRawY() - mItemDownRawY;
                if (dx * dx + dy * dy > mTouchSlop * mTouchSlop) {
                    dismissActivePopup();
                    mDraggingOut = true;
                    if (mCallbacks != null) mCallbacks.onStartDragOut(mPendingItem, ev.getRawX(), ev.getRawY());
                    close();
                    return true;
                }
            }
            float dy = ev.getRawY() - mDownY;
            if (!mItemLongPressed && dy > mTouchSlop * 1.4f && (isGridAtTop() || ev.getY() < mStatusBarPad + 48)) {
                mSwipingClose = true;
                cancelPendingItemLongPress();
                dismissActivePopup();
                return true;
            }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            cancelPendingItemLongPress();
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!mOpen) return false;
        int act = ev.getActionMasked();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
                mDownY = ev.getRawY();
                mLastRawY = mDownY;
                mDragStartFrac = mOpenFraction;
                stopSlideAnim();
                resetVelocity();
                mVelTracker.addMovement(ev);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mVelTracker != null) mVelTracker.addMovement(ev);
                mLastRawY = ev.getRawY();
                float dy = mLastRawY - mDownY;
                if (dy > 0) {
                    mSwipingClose = true;
                    cancelPendingItemLongPress();
                    dismissActivePopup();
                    applyFraction(mDragStartFrac - (dy / drawerRangePx()));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float vy = 0f;
                if (mVelTracker != null) {
                    mVelTracker.computeCurrentVelocity(1000);
                    vy = mVelTracker.getYVelocity();
                    recycleVelocity();
                }
                float pulled = ev.getRawY() - mDownY;
                float fracVel = (-vy) / drawerRangePx();
                if (mSwipingClose && (pulled > 55f || fracVel < -1.2f)) {
                    mOpen = false;
                    mSwipingClose = false;
                    mItemLongPressed = false;
                    cancelPendingItemLongPress();
                    dismissActivePopup();
                    hideKeyboard();
                    mSearchBox.setText("");
                    animateToFraction(0f);
                } else {
                    animateToFraction(1f);
                }
                mSwipingClose = false;
                return true;
        }
        return super.onTouchEvent(ev);
    }

    void setStatusBarPadding(int px) {
        mStatusBarPad = px;
        setPadding(0, mStatusBarPad + 4, 0, 0);
        invalidateSheetBg();
    }

    void setApps(List<AppItem> apps) {
        mAllApps.clear();
        mAllApps.addAll(apps);
        filter(mSearchBox.getText() != null ? mSearchBox.getText().toString() : "");
    }

    void refreshFilter() {
        filter(mSearchBox.getText() != null ? mSearchBox.getText().toString() : "");
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(0x662B2933);
        sbBg.setCornerRadius(13f);
        sbBg.setStroke(1, theme.withAlpha(theme.accentColor, 0x55));
        mSearchBox.setBackground(sbBg);

        GradientDrawable hd = new GradientDrawable();
        hd.setColor(theme.withAlpha(theme.accentColor, 0xDD));
        hd.setCornerRadius(2f);
        mHandleBar.setBackground(hd);

        mAdapter.notifyDataSetChanged();
        invalidateSheetBg();
        invalidate();
    }

    void refreshBlur() {
        invalidateSheetBg();
        invalidate();
    }

    boolean isOpen() {
        return mOpen;
    }

    boolean isDraggingOut() {
        return mDraggingOut;
    }

    void open(boolean focusSearch) {
        if (!mOpen) {
            mOpen = true;
            mItemLongPressed = false;
            mDraggingOut = false;
            mGrid.setSelection(0);
            setVisibility(VISIBLE);
            applyFraction(0f);
            animateToFraction(1f);
        } else if (mOpenFraction < 0.99f) {
            animateToFraction(1f);
        }
        if (focusSearch) {
            mSearchBox.postDelayed(new Runnable() {
                @Override
                public void run() {
                    mSearchBox.requestFocus();
                    InputMethodManager imm = (InputMethodManager)
                            mContext.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(mSearchBox, InputMethodManager.SHOW_IMPLICIT);
                }
            }, 190);
        }
    }

    void close() {
        if (!mOpen && getVisibility() != VISIBLE) return;
        mOpen = false;
        mSwipingClose = false;
        mItemLongPressed = false;
        cancelPendingItemLongPress();
        dismissActivePopup();
        hideKeyboard();
        mSearchBox.setText("");
        animateToFraction(0f);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager)
                mContext.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(mSearchBox.getWindowToken(), 0);
        mSearchBox.clearFocus();
    }

    private void filter(String query) {
        mFiltered.clear();
        String q = query.trim().toLowerCase(Locale.US);
        for (AppItem it : mAllApps) {
            if (mStore.hiddenApps.contains(it.packageName)) continue;
            if (q.length() == 0 || it.label.toLowerCase(Locale.US).contains(q)) {
                mFiltered.add(it);
            }
        }
        if ("az".equals(mStore.sortMode)) {
            Collections.sort(mFiltered, new Comparator<AppItem>() {
                @Override
                public int compare(AppItem a, AppItem b) {
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
        }
        mAdapter.notifyDataSetChanged();
    }

    private boolean isUserApp(String pkg) {
        try {
            ApplicationInfo ai = mContext.getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void dismissActivePopup() {
        if (mActivePopup != null && mActivePopup.getParent() instanceof ViewGroup) {
            ((ViewGroup) mActivePopup.getParent()).removeView(mActivePopup);
        }
        mActivePopup = null;
    }

    private void showAnchorPopupFor(final AppItem item, View anchor) {
        if (mCallbacks == null) return;
        final FrameLayout root = mCallbacks.getOverlayRoot();
        if (root == null) return;
        dismissActivePopup();

        int[] rootLoc = new int[2];
        int[] aLoc = new int[2];
        root.getLocationOnScreen(rootLoc);
        anchor.getLocationOnScreen(aLoc);
        Rect anchorRect = new Rect(
                aLoc[0] - rootLoc[0],
                aLoc[1] - rootLoc[1],
                aLoc[0] - rootLoc[0] + anchor.getWidth(),
                aLoc[1] - rootLoc[1] + anchor.getHeight());

        final boolean removable = isUserApp(item.packageName);
        List<M3SheetHelper.Item> list = new ArrayList<M3SheetHelper.Item>();
        list.add(new M3SheetHelper.Item("App info", null, false, "ic_mono_settings"));
        list.add(new M3SheetHelper.Item("Hide", null, false, "ic_mono_gallery"));
        if (removable) {
            list.add(new M3SheetHelper.Item("Uninstall", null, true, null));
        }

        mActivePopup = M3SheetHelper.showAnchorPopup(root, anchorRect, item.label,
                list.toArray(new M3SheetHelper.Item[0]), mTheme, new M3SheetHelper.OnItemSelected() {
                    @Override
                    public void onSelect(int index) {
                        mActivePopup = null;
                        mItemLongPressed = false;
                        if (index == 0) mCallbacks.onOpenAppInfo(item);
                        else if (index == 1) mCallbacks.onHideApp(item);
                        else if (index == 2 && removable) {
                            Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + item.packageName));
                            del.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            mContext.startActivity(del);
                        }
                    }
                });
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        ensureSheetBgCache(w, h);
        if (mSheetBgCache != null && !mSheetBgCache.isRecycled()) {
            canvas.drawBitmap(mSheetBgCache, 0f, 0f, null);
        }
    }

    private final class DrawerAdapter extends BaseAdapter {
        private final Typeface mFont = Typeface.create("sans-serif", Typeface.NORMAL);

        @Override public int getCount() { return mFiltered.size(); }
        @Override public Object getItem(int position) { return mFiltered.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder vh;
            if (convertView == null) {
                LinearLayout cell = new LinearLayout(mContext);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(2, 4, 2, 4);
                cell.setClipChildren(false);

                ImageView iv = new ImageView(mContext);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(iv, new LayoutParams(IconPackManager.ICON_PX, IconPackManager.ICON_PX));

                TextView tv = new TextView(mContext);
                tv.setTypeface(mFont);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
                tv.setTextColor(ThemeManager.INK_PRIMARY);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                LayoutParams tvLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                tvLp.topMargin = 3;
                cell.addView(tv, tvLp);

                vh = new ViewHolder(iv, tv);
                cell.setTag(vh);
                convertView = cell;
            } else {
                vh = (ViewHolder) convertView.getTag();
            }

            final AppItem item = mFiltered.get(position);
            vh.icon.setImageBitmap(mIcons.getIcon(item, mTheme));
            vh.label.setText(item.label);

            final View cellRef = convertView;
            convertView.setOnTouchListener(new OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent ev) {
                    int act = ev.getActionMasked();
                    if (act == MotionEvent.ACTION_DOWN) {
                        mPendingItem = item;
                        mPendingAnchor = cellRef;
                        mItemDownRawX = ev.getRawX();
                        mItemDownRawY = ev.getRawY();
                        mItemDownTimeMs = android.os.SystemClock.uptimeMillis();
                        mItemPointerDown = true;
                        mItemLongPressed = false;
                        mHandler.removeCallbacks(mItemLongPressRunnable);
                        mHandler.postDelayed(mItemLongPressRunnable, mLongPressMs);
                    } else if (act == MotionEvent.ACTION_MOVE) {
                        float dx = ev.getRawX() - mItemDownRawX;
                        float dy = ev.getRawY() - mItemDownRawY;
                        if (!mItemLongPressed && (dx * dx + dy * dy > mTouchSlop * mTouchSlop)) {
                            mItemPointerDown = false;
                            mHandler.removeCallbacks(mItemLongPressRunnable);
                        } else if (mItemLongPressed && !mDraggingOut && (dx * dx + dy * dy > mTouchSlop * mTouchSlop)) {
                            mItemPointerDown = false;
                            dismissActivePopup();
                            mDraggingOut = true;
                            if (mCallbacks != null) mCallbacks.onStartDragOut(item, ev.getRawX(), ev.getRawY());
                            close();
                            return true;
                        }
                    } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        mItemPointerDown = false;
                        mHandler.removeCallbacks(mItemLongPressRunnable);
                        if (mItemLongPressed) {
                            return true;
                        }
                        mPendingItem = null;
                        mPendingAnchor = null;
                    }
                    return false;
                }
            });
            return convertView;
        }
    }

    private static final class ViewHolder {
        final ImageView icon;
        final TextView label;
        ViewHolder(ImageView icon, TextView label) {
            this.icon = icon;
            this.label = label;
        }
    }
}
