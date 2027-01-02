package com.android.systemui.tassve;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.ScaleAnimation;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.systemui.statusbar.ExpandableNotificationRow;
import com.android.systemui.statusbar.phone.PhoneStatusBar;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * Self-contained Pixel Material 3 Notification Shade replacing KitKat's PanelView /
 * NotificationPanelView pull-down engine completely.
 *
 *  - Expansion domain: 0.0 (closed) -> 1.0 (Stage 1: 2x2 QS + notifs) -> 2.0 (Stage 2: Brightness + 2x4 QS)
 *  - Stage 0 -> 1: early-easing OLED #000000 scrim + synchronized top header/QS unfold (translationY,
 *    scale 0.94->1.0, alpha) with staggered row parallax + notification stack glide (ZERO rolling curtain!)
 *  - Stage 1 -> 2: continuous 1:1 drag height morph revealing BrightnessPillView + extra QS rows
 *  - Physics: VelocityTracker + Choreographer damped spring settle + M3 Emphasized Accelerate exit
 */
public final class PixelShadeView extends FrameLayout implements Choreographer.FrameCallback {
    private static final String KEY_QS_TILES = "tassve_qs_tiles";
    private static final String DEFAULT_TILES = "wifi,data,sound,rotate,bt,airplane,battery,settings";
    private static final String[] ALL_TILE_IDS = {
            "wifi", "data", "sound", "rotate", "bt", "airplane", "battery", "settings"
    };

    private static PixelShadeView sInstance;

    private final Context mCtx;
    private final PhoneStatusBar mBar;
    private final float mDensity;
    private final int mTouchSlop;

    private View mScrimView;
    private View mStatusBarView;
    private ImageView mBatterySaverIcon;
    private LinearLayout mContentCol;
    private LinearLayout mHeaderRow;
    private TextView mHeaderDate;
    private TextView mHeaderStatus;
    private LinearLayout mQsHost;
    private FrameLayout mBrightSlot;
    private BrightnessPillView mBrightPill;
    private LinearLayout mStage1Box;
    private final List<LinearLayout> mStage1Rows = new ArrayList<LinearLayout>();
    private FrameLayout mStage2Slot;
    private LinearLayout mStage2Box;
    private FrameLayout mNotifSlot;
    private ScrollView mNotifScroll;
    private LinearLayout mFooterRow;
    private TextView mClearPill;

    private int mAccentColor = 0xFFD0BCFF;
    private int mAccentOnColor = 0xFF381E72;
    private boolean mHasClearable = false;
    private int mBatteryPct = 50;
    private boolean mBatteryCharging = false;
    private final List<String> mTileOrder = new ArrayList<String>();
    private final List<TileViews> mTileViews = new ArrayList<TileViews>();

    private int mBrightH;
    private int mBrightGap;
    private int mBrightTargetH;
    private int mStage2TargetH;
    private int mStage1PillH;
    private int mStage2PillH;
    private int mPillH;
    private int mRowGap;

    // Physics & gesture state (ZERO KitKat PanelView!)
    private float mExpansion = 0f; // 0.0 -> 1.0 -> 2.0
    private boolean mSpringRunning = false;
    private float mSpringTarget = 0f;
    private float mSpringVel = 0f;
    private long mLastFrameNs = 0L;
    private ValueAnimator mExitAnim;
    private boolean mCollapsing = false;

    private boolean mTracking = false;
    private boolean mDraggingVertical = false;
    private float mDownY = 0f;
    private float mDownX = 0f;
    private float mDragStartY = 0f;
    private float mLastTouchY = 0f;
    private float mDownExp = 0f;
    private int mGestureStartStage = 0; // 0=closed, 1=Stage1, 2=Stage2
    private VelocityTracker mVelTracker;
    private final Rect mBrightHitRect = new Rect();
    private ExpandableNotificationRow mTouchedNotifRow;
    private boolean mNotifGestureHandled = false;
    private final int[] mNotifHitLoc = new int[2];

    private static final class TileViews {
        String id;
        LinearLayout pill;
        ImageView icon;
        TextView title;
        TextView sub;
    }

    private int dp(float v) {
        return Math.max(1, Math.round(v * mDensity));
    }

    private float dpf(float v) {
        return v * mDensity;
    }

    public static PixelShadeView get() {
        return sInstance;
    }

    public static void attach(PhoneStatusBar bar) {
        if (bar == null || bar.mStatusBarWindow == null) return;
        if (sInstance != null) return;

        ViewGroup win = bar.mStatusBarWindow;
        Context ctx = win.getContext();

        // Hide KitKat legacy PanelHolder / NotificationPanelView completely!
        int phId = ctx.getResources().getIdentifier("panel_holder", "id", ctx.getPackageName());
        if (phId != 0) {
            View ph = win.findViewById(phId);
            if (ph != null) ph.setVisibility(View.GONE);
        }
        if (bar.mNotificationPanel != null) {
            bar.mNotificationPanel.setVisibility(View.GONE);
        }

        PixelShadeView shade = new PixelShadeView(ctx, bar);
        int sbId = ctx.getResources().getIdentifier("status_bar", "id", ctx.getPackageName());
        if (sbId != 0) shade.mStatusBarView = win.findViewById(sbId);
        sInstance = shade;
        win.addView(shade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Register live receivers for theme & hardware state
        try {
            IntentFilter f = new IntentFilter();
            f.addAction("com.tassve.ACTION_THEME_CHANGED");
            f.addAction("com.tassve.ACTION_QS_SYNC");
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
            f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
            f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
            f.addAction("android.bluetooth.adapter.action.STATE_CHANGED");
            f.addAction(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_DATE_CHANGED);
            Intent sticky = ctx.registerReceiver(new MiniPixelReceiver(), f);
            if (sticky != null) shade.onBatteryIntent(sticky);
        } catch (Throwable ignored) {
        }
        shade.attachBatterySaverIcon();
        shade.updateBatterySaverIcon();
    }

    private void attachBatterySaverIcon() {
        try {
            if (mStatusBarView == null || mBatterySaverIcon != null) return;
            int clusterId = mCtx.getResources().getIdentifier("signal_battery_cluster", "id", mCtx.getPackageName());
            int battId = mCtx.getResources().getIdentifier("battery", "id", mCtx.getPackageName());
            if (clusterId == 0 || battId == 0) return;
            View cluster = mStatusBarView.findViewById(clusterId);
            if (!(cluster instanceof ViewGroup)) return;
            ViewGroup vg = (ViewGroup) cluster;
            View batt = vg.findViewById(battId);
            int idx = batt != null ? vg.indexOfChild(batt) : vg.getChildCount();

            ImageView iv = new ImageView(mCtx);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            try {
                java.io.InputStream is = mCtx.getAssets().open("mp_ic_battery_saver.png");
                Bitmap bm = BitmapFactory.decodeStream(is);
                is.close();
                if (bm != null) iv.setImageBitmap(bm);
            } catch (Throwable ignored) {}
            iv.setColorFilter(0xFFA6DA95, PorterDuff.Mode.SRC_IN);
            iv.setVisibility(View.GONE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(11), dp(11));
            lp.gravity = Gravity.CENTER_VERTICAL;
            lp.leftMargin = dp(3);
            vg.addView(iv, idx, lp);
            mBatterySaverIcon = iv;
        } catch (Throwable ignored) {}
    }

    private void updateBatterySaverIcon() {
        if (mBatterySaverIcon == null) return;
        boolean on = false;
        try {
            on = Settings.System.getInt(mCtx.getContentResolver(), "tassve_battery_saver", 0) != 0;
        } catch (Throwable ignored) {}
        int target = on ? View.VISIBLE : View.GONE;
        if (mBatterySaverIcon.getVisibility() != target) {
            mBatterySaverIcon.setVisibility(target);
        }
    }

    private PixelShadeView(Context ctx, PhoneStatusBar bar) {
        super(ctx);
        mCtx = ctx;
        mBar = bar;
        float d = ctx.getResources().getDisplayMetrics().density;
        mDensity = d > 0f ? d : 0.75f;
        mTouchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();

        setVisibility(View.GONE);
        setClipChildren(false);
        setClipToPadding(false);

        // 1. Translucent black backdrop scrim (~53% tint over underlying screen)
        mScrimView = new View(ctx);
        mScrimView.setBackgroundColor(0x88000000);
        mScrimView.setAlpha(0f);
        addView(mScrimView, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. Main vertical Pixel shade column
        mContentCol = new LinearLayout(ctx);
        mContentCol.setOrientation(LinearLayout.VERTICAL);
        mContentCol.setClipChildren(false);
        mContentCol.setClipToPadding(false);
        mContentCol.setPadding(0, dp(12), 0, 0);
        addView(mContentCol, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Header row: date (left, Google Sans Medium) + status/battery (right)
        mHeaderRow = new LinearLayout(ctx);
        mHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        mHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        mHeaderRow.setPadding(dp(14), dp(2), dp(14), dp(6));

        mHeaderDate = new TextView(ctx);
        PixelFont.applyMedium(mHeaderDate);
        mHeaderDate.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(13.5f));
        mHeaderDate.setTextColor(0xFFF4EFF4);
        mHeaderDate.setSingleLine(true);
        mHeaderRow.addView(mHeaderDate, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mHeaderStatus = new TextView(ctx);
        PixelFont.applyRegular(mHeaderStatus);
        mHeaderStatus.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
        mHeaderStatus.setTextColor(0xFFB5B0C0);
        mHeaderStatus.setSingleLine(true);
        mHeaderRow.addView(mHeaderStatus);
        mContentCol.addView(mHeaderRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Quick Settings host (Brightness + Stage 1 2x2 + Stage 2 extra rows)
        mQsHost = new LinearLayout(ctx);
        mQsHost.setOrientation(LinearLayout.VERTICAL);
        mQsHost.setClipChildren(true);
        mQsHost.setClipToPadding(false);
        mQsHost.setPadding(dp(10), dp(2), dp(10), dp(0));
        mContentCol.addView(mQsHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Reparent KitKat's LIVE mScrollView (with NotificationRowLayout latestItems) right here!
        mNotifSlot = new NotifCardsHost(ctx);
        mNotifSlot.setClipChildren(true);
        mNotifSlot.setClipToPadding(true);
        mContentCol.addView(mNotifSlot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        reparentLiveNotificationScroll();

        // Circular tonal footer (Settings, Edit, Power) + conditional flat M3 Clear all pill
        mFooterRow = new LinearLayout(ctx);
        mFooterRow.setOrientation(LinearLayout.HORIZONTAL);
        mFooterRow.setGravity(Gravity.CENTER_VERTICAL);
        mFooterRow.setPadding(dp(12), dp(6), dp(12), dp(12));
        mContentCol.addView(mFooterRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        loadTileOrder();
        buildQsAndFooter();
        applyThemeInternal();
        updateHeaderDateAndStatus();
        applyVisualState(0f);
    }

    private void reparentLiveNotificationScroll() {
        try {
            if (mBar.mScrollView != null) {
                mNotifScroll = mBar.mScrollView;
                ViewGroup parent = (ViewGroup) mNotifScroll.getParent();
                if (parent != null) parent.removeView(mNotifScroll);
                mNotifScroll.setVisibility(View.VISIBLE);
                mNotifScroll.setVerticalScrollBarEnabled(false);
                mNotifScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
                mNotifSlot.addView(mNotifScroll, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        } catch (Throwable ignored) {
        }
    }

    private void buildQsAndFooter() {
        mQsHost.removeAllViews();
        mFooterRow.removeAllViews();
        mTileViews.clear();
        mStage1Rows.clear();

        mStage1PillH = dp(48);
        mStage2PillH = dp(54);
        mPillH = mStage1PillH;
        mRowGap = dp(10);
        mBrightH = dp(38);
        mBrightGap = dp(10);
        mBrightTargetH = mBrightH + mBrightGap;

        // Stage 2: Brightness pill slider slot
        mBrightSlot = new FrameLayout(mCtx);
        mBrightSlot.setClipChildren(true);
        mBrightPill = new BrightnessPillView(mCtx);
        mBrightSlot.addView(mBrightPill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, mBrightH, Gravity.TOP));
        mQsHost.addView(mBrightSlot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        // Stage 1: top 2x2 wide M3 pills
        mStage1Box = new LinearLayout(mCtx);
        mStage1Box.setOrientation(LinearLayout.VERTICAL);
        mStage1Box.setClipChildren(true);
        mQsHost.addView(mStage1Box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Stage 2: remaining rows (full uniform height!)
        mStage2Slot = new FrameLayout(mCtx);
        mStage2Slot.setClipChildren(true);
        mStage2Box = new LinearLayout(mCtx);
        mStage2Box.setOrientation(LinearLayout.VERTICAL);
        mStage2Slot.addView(mStage2Box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        mQsHost.addView(mStage2Slot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        int s2Rows = 0;
        for (int i = 0; i < mTileOrder.size(); i += 2) {
            boolean isStage1 = (i < 4);
            int rowH = isStage1 ? mStage1PillH : mStage2PillH;
            LinearLayout row = new LinearLayout(mCtx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowH);
            rLp.bottomMargin = mRowGap;

            TileViews left = createTile(mTileOrder.get(i));
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lLp.rightMargin = mRowGap;
            row.addView(left.pill, lLp);
            mTileViews.add(left);

            if (i + 1 < mTileOrder.size()) {
                TileViews right = createTile(mTileOrder.get(i + 1));
                row.addView(right.pill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                mTileViews.add(right);
            } else {
                row.addView(new View(mCtx), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }

            if (isStage1) {
                mStage1Box.addView(row, rLp);
                mStage1Rows.add(row);
            } else {
                mStage2Box.addView(row, rLp);
                s2Rows++;
            }
        }
        mStage2TargetH = Math.max(0, s2Rows * (mStage2PillH + mRowGap));

        // Footer: circular tonal Settings, Edit, Power + conditional Clear all pill
        mFooterRow.addView(createCircleBtn("mp_ic_settings", new OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                launchSettings(Settings.ACTION_SETTINGS);
            }
        }));
        mFooterRow.addView(new View(mCtx), new LinearLayout.LayoutParams(dp(8), 1));
        mFooterRow.addView(createCircleBtn("mp_ic_edit", new OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                showQsEditorDialog();
            }
        }));
        mFooterRow.addView(new View(mCtx), new LinearLayout.LayoutParams(dp(8), 1));
        mFooterRow.addView(createCircleBtn("mp_ic_power", new OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                collapse();
                postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            mCtx.sendBroadcast(new Intent("com.tassve.ACTION_SHOW_POWER_MENU"));
                        } catch (Throwable ignored) {
                        }
                    }
                }, 120L);
            }
        }));
        mFooterRow.addView(new View(mCtx), new LinearLayout.LayoutParams(0, 1, 1f));

        mClearPill = new TextView(mCtx);
        mClearPill.setText("Clear all");
        PixelFont.applyMedium(mClearPill);
        mClearPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12f));
        mClearPill.setGravity(Gravity.CENTER);
        mClearPill.setPadding(dp(16), 0, dp(16), 0);
        mClearPill.setVisibility(View.GONE);
        mClearPill.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                if (mBar.mClearButton != null) mBar.mClearButton.performClick();
                postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        updateClearPillVisibility();
                        if (!mHasClearable) collapse();
                    }
                }, 140);
            }
        });
        mFooterRow.addView(mClearPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
        updateClearPillVisibility();
    }

    // ------------------------------------------------------------------
    // Window-level touch tracking (OWNED 100% by PixelShadeView!)
    // ------------------------------------------------------------------
    public boolean onWindowInterceptTouch(MotionEvent ev) {
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            mDownX = ev.getRawX();
            mDownY = ev.getRawY();
            mDragStartY = mDownY;
            mLastTouchY = mDownY;
            mDownExp = mExpansion;
            mGestureStartStage = (mExpansion >= 1.50f) ? 2 : (mExpansion >= 0.08f ? 1 : 0);
            mDraggingVertical = false;
            mTracking = false;
            mTouchedNotifRow = null;
            mNotifGestureHandled = false;

            // Don't hijack horizontal brightness pill scrubbing
            if (mExpansion > 1.05f && mBrightPill != null && mBrightPill.isShown()) {
                mBrightPill.getGlobalVisibleRect(mBrightHitRect);
                if (mBrightHitRect.contains((int) ev.getRawX(), (int) ev.getRawY())) {
                    return false;
                }
            }
            if (mGestureStartStage == 1) {
                mTouchedNotifRow = findExpandableRowAt(ev.getRawX(), ev.getRawY());
            }
            mTracking = true;
            cancelAnimations();
            resetVelocity();
            mVelTracker.addMovement(ev);
            return false;
        }
        if (act == MotionEvent.ACTION_MOVE && mNotifGestureHandled) {
            return true;
        }
        if (act == MotionEvent.ACTION_MOVE && mTracking) {
            mVelTracker.addMovement(ev);
            mLastTouchY = ev.getRawY();
            float dx = ev.getRawX() - mDownX;
            float dy = mLastTouchY - mDownY;
            if (!mDraggingVertical && mTouchedNotifRow != null
                    && Math.abs(dy) > mTouchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                if (dy > dp(12) && !mTouchedNotifRow.isUserExpanded()) {
                    setNotificationExpanded(mTouchedNotifRow, true);
                    mNotifGestureHandled = true;
                    mTracking = false;
                    recycleVelocity();
                    return true;
                } else if (dy < -dp(12) && mTouchedNotifRow.isUserExpanded()) {
                    setNotificationExpanded(mTouchedNotifRow, false);
                    mNotifGestureHandled = true;
                    mTracking = false;
                    recycleVelocity();
                    return true;
                }
            }
            if (!mDraggingVertical && Math.abs(dy) > mTouchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                boolean canPullDown = (mGestureStartStage == 0) ? (dy > 0f) : (mExpansion < 1.99f && dy > 0f);
                boolean canPullUp = (mGestureStartStage > 0 && mExpansion > 0.01f && dy < 0f
                        && (mNotifScroll == null || mNotifScroll.getScrollY() <= 0 || mExpansion >= 1.05f));
                if (canPullDown || canPullUp) {
                    mDraggingVertical = true;
                    mDragStartY = mDownY + (dy > 0f ? mTouchSlop : -mTouchSlop);
                    mDownExp = mExpansion;
                    if (mExpansion <= 0.001f) {
                        openWindowForShade();
                    }
                    applyDragExpansion(mLastTouchY);
                    return true;
                }
            }
        }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (mNotifGestureHandled) {
                mNotifGestureHandled = false;
                mTouchedNotifRow = null;
                mTracking = false;
                recycleVelocity();
                return true;
            }
            mTouchedNotifRow = null;
            if (mDraggingVertical) {
                finishDrag();
                return true;
            }
            mTracking = false;
            recycleVelocity();
        }
        return mDraggingVertical;
    }

    private void applyDragExpansion(float rawY) {
        float dy = rawY - mDragStartY;
        float stageRange = (mGestureStartStage == 0) ? dp(125) : dp(110);
        float maxExp = (mGestureStartStage == 0) ? 1.0f : 2.0f;
        float next = clamp(mDownExp + dy / Math.max(1f, stageRange), 0f, maxExp);
        applyVisualState(next);
    }

    public boolean onWindowTouch(MotionEvent ev) {
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            if (!mTracking) {
                mDownX = ev.getRawX();
                mDownY = ev.getRawY();
                mDragStartY = mDownY;
                mLastTouchY = mDownY;
                mDownExp = mExpansion;
                mGestureStartStage = (mExpansion >= 1.50f) ? 2 : (mExpansion >= 0.08f ? 1 : 0);
                mDraggingVertical = false;
                mTracking = true;
                cancelAnimations();
                resetVelocity();
            }
            mVelTracker.addMovement(ev);
            return mExpansion > 0f;
        }
        if (act == MotionEvent.ACTION_MOVE && mTracking) {
            mVelTracker.addMovement(ev);
            mLastTouchY = ev.getRawY();
            float dyTotal = mLastTouchY - mDownY;
            if (!mDraggingVertical && Math.abs(dyTotal) > mTouchSlop) {
                boolean canPullDown = (mGestureStartStage == 0) ? (dyTotal > 0f) : (mExpansion < 1.99f && dyTotal > 0f);
                boolean canPullUp = (mGestureStartStage > 0 && mExpansion > 0.01f && dyTotal < 0f);
                if (canPullDown || canPullUp) {
                    mDraggingVertical = true;
                    mDragStartY = mDownY + (dyTotal > 0f ? mTouchSlop : -mTouchSlop);
                    mDownExp = mExpansion;
                    if (mExpansion <= 0.001f) openWindowForShade();
                }
            }
            if (mDraggingVertical) {
                applyDragExpansion(mLastTouchY);
                return true;
            }
        }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (mNotifGestureHandled) {
                mNotifGestureHandled = false;
                mTouchedNotifRow = null;
                mTracking = false;
                recycleVelocity();
                return true;
            }
            mTouchedNotifRow = null;
            if (mDraggingVertical) {
                finishDrag();
                return true;
            }
            mTracking = false;
            recycleVelocity();
        }
        return mExpansion > 0f;
    }

    public boolean isShadeActive() {
        return mDraggingVertical || mSpringRunning || mCollapsing || mExpansion > 0.005f;
    }

    private void finishDrag() {
        mDraggingVertical = false;
        mTracking = false;
        float vy = 0f;
        if (mVelTracker != null) {
            mVelTracker.computeCurrentVelocity(1000);
            vy = mVelTracker.getYVelocity();
            recycleVelocity();
        }
        float expVel = vy / Math.max(1f, dp(125));
        float totalDy = mLastTouchY - mDragStartY;
        float cur = mExpansion;

        // First pull from closed ALWAYS stops at Stage 1 (NEVER jumps directly to Stage 2!).
        // Use net displacement so slow drags with lift micro-jitter never flip to pull-up.
        if (mGestureStartStage == 0) {
            boolean deliberateFlickUp = (expVel < -2.4f && totalDy < dp(18));
            if (!deliberateFlickUp && (cur >= 0.05f || totalDy >= dp(6) || expVel >= 0.6f)) {
                animateSpringTo(1.0f, Math.min(2.6f, Math.max(0f, expVel * 0.35f)));
            } else {
                collapse();
            }
            return;
        }

        if (mGestureStartStage == 1) {
            if (totalDy > dp(18) && expVel > -2.5f) {
                animateSpringTo(2.0f, Math.min(2.6f, Math.max(0f, expVel * 0.35f)));
            } else if (expVel > 1.3f) {
                animateSpringTo(2.0f, Math.min(2.6f, expVel * 0.35f));
            } else if ((totalDy < -dp(18) && expVel < 1.8f) || expVel < -1.8f) {
                collapse();
            } else {
                animateSpringTo(1.0f, 0f);
            }
            return;
        }

        // Started at Stage 2
        if (expVel < -5.2f) {
            collapse();
        } else if ((totalDy < -dp(18) && expVel < 1.8f) || expVel < -1.4f || cur < 1.65f) {
            animateSpringTo(1.0f, Math.min(0f, expVel * 0.35f));
        } else {
            animateSpringTo(2.0f, Math.max(0f, expVel * 0.30f));
        }
    }

    // ------------------------------------------------------------------
    // Programmatic open / expand / collapse
    // ------------------------------------------------------------------
    private void ensureWindowExpanded() {
        try {
            ViewGroup win = mBar.mStatusBarWindow;
            if (win == null) return;
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) win.getLayoutParams();
            if (lp != null && (lp.height != ViewGroup.LayoutParams.MATCH_PARENT
                    || (lp.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0)) {
                lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                lp.flags = (lp.flags & ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                        | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
                WindowManager wm = (WindowManager) mCtx.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) wm.updateViewLayout(win, lp);
            }
        } catch (Throwable ignored) {
        }
    }

    private void openWindowForShade() {
        mCollapsing = false;
        updateHeaderDateAndStatus();
        refreshTilesInternal();
        if (mBrightPill != null) mBrightPill.syncFromSettings();
        if (mNotifScroll != null) mNotifScroll.setVisibility(View.VISIBLE);
        setVisibility(View.VISIBLE);
        try {
            mBar.makeExpandedVisible();
        } catch (Throwable ignored) {
        }
        ensureWindowExpanded();
    }

    public void expandToStage(int stage) {
        cancelAnimations();
        openWindowForShade();
        float target = stage >= 2 ? 2.0f : 1.0f;
        animateSpringTo(target, 2.2f);
    }

    public void collapse() {
        if (mExpansion <= 0.001f && getVisibility() != View.VISIBLE) {
            return;
        }
        if (mCollapsing) return;
        cancelAnimations();
        mCollapsing = true;
        final float start = Math.max(0f, mExpansion);
        mExitAnim = ValueAnimator.ofFloat(start, 0f);
        mExitAnim.setDuration(Math.max(160L, Math.round(240f * Math.min(1f, start))));
        mExitAnim.setInterpolator(PixelPathInterpolator.emphasizedAccel());
        mExitAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                applyVisualState(((Float) animation.getAnimatedValue()).floatValue());
            }
        });
        mExitAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                mCollapsing = false;
                mExitAnim = null;
                applyVisualState(0f);
                setVisibility(View.GONE);
                try {
                    mBar.makeExpandedInvisible();
                } catch (Throwable ignored) {
                }
            }
        });
        mExitAnim.start();
    }

    /** Called only when external system forces window hidden (no exit anim or active drag). */
    public void forceClosed() {
        if (mCollapsing || mDraggingVertical) return;
        cancelAnimations();
        applyVisualState(0f);
        setVisibility(View.GONE);
    }

    private void animateSpringTo(float target, float initialVel) {
        cancelAnimations();
        mCollapsing = false;
        mSpringTarget = target;
        mSpringVel = initialVel;
        mSpringRunning = true;
        mLastFrameNs = 0L;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!mSpringRunning) return;
        float dt = (mLastFrameNs == 0L) ? (1f / 60f) : ((frameTimeNanos - mLastFrameNs) / 1e9f);
        mLastFrameNs = frameTimeNanos;
        if (dt > 0.05f) dt = 0.05f;

        // Damped spring oscillator (zeta ~= 0.72 -> crisp subtle Pixel overshoot settle!)
        float stiffness = 280f;
        float damping = 24f;
        float x = mExpansion;
        float disp = x - mSpringTarget;
        float accel = -stiffness * disp - damping * mSpringVel;
        mSpringVel += accel * dt;
        x += mSpringVel * dt;

        if (Math.abs(x - mSpringTarget) < 0.004f && Math.abs(mSpringVel) < 0.02f) {
            mSpringRunning = false;
            applyVisualState(mSpringTarget);
            if (mSpringTarget <= 0.001f) {
                setVisibility(View.GONE);
                try {
                    mBar.makeExpandedInvisible();
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        applyVisualState(clamp(x, 0f, 2.08f));
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void cancelAnimations() {
        if (mSpringRunning) {
            mSpringRunning = false;
            Choreographer.getInstance().removeFrameCallback(this);
        }
        if (mExitAnim != null) {
            mExitAnim.cancel();
            mExitAnim = null;
        }
        mCollapsing = false;
    }

    // ------------------------------------------------------------------
    // Signature Pixel layered visual choreography (0.0 -> 1.0 -> 2.0)
    // ------------------------------------------------------------------
    public void applyVisualState(float exp) {
        mExpansion = exp;

        // Stage 0 -> 1 progress (keep clean overshoot only when heading to Stage 1/2!)
        float p1 = clamp01(exp);
        float over1 = (mSpringTarget >= 0.99f && mSpringTarget <= 1.01f)
                ? Math.max(0f, Math.min(0.06f, exp - 1.0f))
                : 0f;

        // 0. Fade out underlying status bar alpha smoothly (KEEP VISIBLE so touch/layout never glitches!)
        if (mStatusBarView != null) {
            float sbAlpha = 1f - clamp01(p1 * 2.0f);
            mStatusBarView.setAlpha(sbAlpha);
            if (mStatusBarView.getVisibility() != View.VISIBLE) {
                mStatusBarView.setVisibility(View.VISIBLE);
            }
        }
        if (exp > 0.005f) {
            if (getVisibility() != View.VISIBLE) setVisibility(View.VISIBLE);
            ensureWindowExpanded();
        }

        // 1. Full-screen OLED #000000 scrim fades smoothly in early (NO rolling black curtain!)
        float scrimAlpha = clamp01(p1 * 1.45f);
        mScrimView.setAlpha(scrimAlpha);

        // 2. Header unfolds cleanly from top (scale 0.94 -> 1.0, alpha, translationY)
        float hAlpha = clamp01(p1 * 1.30f);
        float hScale = 0.94f + 0.06f * p1 + over1 * 0.08f;
        mHeaderRow.setAlpha(hAlpha);
        mHeaderRow.setScaleX(hScale);
        mHeaderRow.setScaleY(hScale);
        mHeaderRow.setTranslationY(-dp(10) * (1f - p1) + dp(8) * over1);

        // 3. Stage 1 -> 2 progress (STRICTLY 0 while <= 1.005 so brightness never peeks behind Stage 1!)
        float s2 = (exp > 1.005f) ? clamp01((exp - 1.005f) / 0.995f) : 0f;
        float s2Over = Math.max(0f, exp - 2.0f);

        // 4. Stage 1 2x2 QS rows unfold with staggered parallax & morph smoothly to Stage 2 uniform height!
        int curS1H = Math.round(mStage1PillH + (mStage2PillH - mStage1PillH) * s2);
        for (int i = 0; i < mStage1Rows.size(); i++) {
            View row = mStage1Rows.get(i);
            ViewGroup.LayoutParams rLp = row.getLayoutParams();
            if (rLp != null && rLp.height != curS1H) {
                rLp.height = curS1H;
                row.setLayoutParams(rLp);
            }
            float delay = i * 0.10f;
            float pr = clamp01((p1 - delay) / (1f - delay));
            float sc = 0.94f + 0.06f * pr + over1 * 0.10f;
            row.setAlpha(pr);
            row.setScaleX(sc);
            row.setScaleY(sc);
            row.setTranslationY(-dp(18 + i * 5) * (1f - pr) + dp(12) * over1);
        }

        // 5. Stage 1 -> 2 continuous height morph (spacious Brightness pill + uniform 2x2 rows!)
        if (mBrightSlot != null) {
            int bh = Math.round(mBrightTargetH * s2);
            ViewGroup.LayoutParams lp = mBrightSlot.getLayoutParams();
            if (lp.height != bh) {
                lp.height = bh;
                mBrightSlot.setLayoutParams(lp);
            }
            int vis = s2 > 0.005f ? View.VISIBLE : View.GONE;
            if (mBrightSlot.getVisibility() != vis) mBrightSlot.setVisibility(vis);
            mBrightSlot.setAlpha(clamp01(s2 * 1.25f));
            mBrightSlot.setScaleX(0.95f + 0.05f * s2 + s2Over * 0.06f);
            mBrightSlot.setScaleY(0.85f + 0.15f * s2 + s2Over * 0.08f);
        }
        if (mStage2Slot != null) {
            int sh = Math.round(mStage2TargetH * s2);
            ViewGroup.LayoutParams lp = mStage2Slot.getLayoutParams();
            if (lp.height != sh) {
                lp.height = sh;
                mStage2Slot.setLayoutParams(lp);
            }
            int vis = s2 > 0.005f ? View.VISIBLE : View.GONE;
            if (mStage2Slot.getVisibility() != vis) mStage2Slot.setVisibility(vis);
            mStage2Slot.setAlpha(clamp01(s2 * 1.15f));
            mStage2Slot.setTranslationY(-dp(12) * (1f - s2) + dp(10) * s2Over);
        }

        // 6. Notification stack slides in for Stage 1 and fades smoothly away for full-screen Stage 2
        float pn = clamp01((p1 - 0.14f) / 0.86f) * clamp01(1f - s2 * 1.65f);
        mNotifSlot.setAlpha(pn);
        mNotifSlot.setTranslationY(-dp(16) * (1f - clamp01(p1)) + dp(20) * s2);
        int nVis = (s2 > 0.68f || p1 <= 0.01f) ? View.INVISIBLE : View.VISIBLE;
        if (mNotifSlot.getVisibility() != nVis) mNotifSlot.setVisibility(nVis);

        // 7. Footer fades and lifts smoothly into place (pinned cleanly at bottom)
        float pf = clamp01((p1 - 0.22f) / 0.78f);
        mFooterRow.setAlpha(pf);
        mFooterRow.setTranslationY(dp(12) * (1f - pf));
    }

    // ------------------------------------------------------------------
    // Live state updates (theme, battery, notifications, QS tiles)
    // ------------------------------------------------------------------
    public void onThemeChanged() {
        PixelBatteryRenderer.refreshShowPct(mCtx);
        try {
            float a = Settings.Global.getFloat(mCtx.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            Class.forName("android.animation.ValueAnimator")
                    .getMethod("setDurationScale", float.class)
                    .invoke(null, Math.max(0.0f, a));
        } catch (Throwable ignored) {}
        String prevOrder = joinTileOrder();
        loadTileOrder();
        if (!prevOrder.equals(joinTileOrder())) {
            buildQsAndFooter();
            applyThemeInternal();
            applyVisualState(mExpansion);
            return;
        }
        try {
            int bId = mCtx.getResources().getIdentifier("battery", "id", mCtx.getPackageName());
            if (bId != 0 && mStatusBarView != null) {
                View bv = mStatusBarView.findViewById(bId);
                if (bv != null) bv.invalidate();
            }
        } catch (Throwable ignored) {}
        applyThemeInternal();
    }

    public void onBatteryIntent(Intent intent) {
        if (intent == null) return;
        int lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (lvl >= 0 && scale > 0) mBatteryPct = Math.round(lvl * 100f / scale);
        mBatteryCharging = (st == BatteryManager.BATTERY_STATUS_CHARGING
                || st == BatteryManager.BATTERY_STATUS_FULL);
        // Battery Saver schedule (zero polling — runs only on sticky ACTION_BATTERY_CHANGED)
        try {
            int sched = Settings.System.getInt(mCtx.getContentResolver(), "tassve_battery_saver_sched", 0);
            int curSaver = Settings.System.getInt(mCtx.getContentResolver(), "tassve_battery_saver", 0);
            boolean autoOff = Settings.System.getInt(mCtx.getContentResolver(), "tassve_battery_saver_auto_off", 1) != 0;
            if (sched > 0 && !mBatteryCharging && mBatteryPct <= sched && curSaver == 0) {
                float curW = Settings.Global.getFloat(mCtx.getContentResolver(), Settings.Global.WINDOW_ANIMATION_SCALE, 1.0f);
                float curA = Settings.Global.getFloat(mCtx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
                if (curW > 0.05f) {
                    Settings.System.putString(mCtx.getContentResolver(), "tassve_anim_scale_prev", String.valueOf(curW));
                }
                float keepA = curA > 0.05f ? curA : 1.0f;
                Settings.System.putInt(mCtx.getContentResolver(), "tassve_battery_saver", 1);
                Settings.System.putString(mCtx.getContentResolver(), "tassve_anim_scale", String.valueOf(keepA));
                Settings.Global.putFloat(mCtx.getContentResolver(), Settings.Global.WINDOW_ANIMATION_SCALE, 0.0f);
                Settings.Global.putFloat(mCtx.getContentResolver(), Settings.Global.TRANSITION_ANIMATION_SCALE, 0.0f);
                Settings.Global.putFloat(mCtx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, keepA);
                applySafeAnimScales(0.0f, 0.0f, keepA);
                mCtx.sendBroadcast(new Intent("com.tassve.ACTION_THEME_CHANGED"));
            } else if (autoOff && mBatteryCharging && mBatteryPct >= 90 && curSaver != 0) {
                float prev = 1.0f;
                try {
                    String ps = Settings.System.getString(mCtx.getContentResolver(), "tassve_anim_scale_prev");
                    if (ps != null && ps.trim().length() > 0) prev = Float.parseFloat(ps.trim());
                } catch (Throwable ignored) {}
                if (prev <= 0.05f) prev = 1.0f;
                Settings.System.putInt(mCtx.getContentResolver(), "tassve_battery_saver", 0);
                Settings.System.putString(mCtx.getContentResolver(), "tassve_anim_scale", String.valueOf(prev));
                Settings.Global.putFloat(mCtx.getContentResolver(), Settings.Global.WINDOW_ANIMATION_SCALE, prev);
                Settings.Global.putFloat(mCtx.getContentResolver(), Settings.Global.TRANSITION_ANIMATION_SCALE, prev);
                Settings.Global.putFloat(mCtx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, prev);
                applySafeAnimScales(prev, prev, prev);
                mCtx.sendBroadcast(new Intent("com.tassve.ACTION_THEME_CHANGED"));
            }
        } catch (Throwable ignored) {}
        updateBatterySaverIcon();
        updateHeaderDateAndStatus();
        refreshTilesInternal();
    }

    private static void applySafeAnimScales(float w, float t, float a) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Object b = sm.getMethod("getService", String.class).invoke(null, "window");
            Object wm = Class.forName("android.view.IWindowManager$Stub").getMethod("asInterface", android.os.IBinder.class).invoke(null, b);
            wm.getClass().getMethod("setAnimationScales", float[].class).invoke(wm, (Object) new float[] { w, t, a });
        } catch (Throwable ignored) {}
        try {
            Class.forName("android.animation.ValueAnimator").getMethod("setDurationScale", float.class).invoke(null, a);
        } catch (Throwable ignored) {}
    }

    public void setHasClearable(boolean hasClearable) {
        mHasClearable = hasClearable;
        updateClearPillVisibility();
    }

    private void updateClearPillVisibility() {
        if (mClearPill == null) return;
        int target = mHasClearable ? View.VISIBLE : View.GONE;
        if (mClearPill.getVisibility() != target) {
            mClearPill.setVisibility(target);
        }
    }

    public void updateHeaderDateAndStatus() {
        if (mHeaderDate != null) {
            CharSequence fmt = DateFormat.format("EEE, MMMM d", new Date());
            mHeaderDate.setText(fmt);
        }
        if (mHeaderStatus != null) {
            String net = getMobileDataEnabled() ? "3G · " : "";
            String chg = mBatteryCharging ? "Charging · " : "";
            mHeaderStatus.setText(net + chg + mBatteryPct + "%");
        }
    }

    private void applyThemeInternal() {
        mAccentColor = loadColor("tassve_accent_color", 0xFFD0BCFF);
        mAccentOnColor = loadColor("tassve_accent_on_color", 0xFF381E72);
        if (mBrightPill != null) mBrightPill.setColors(mAccentColor, mAccentOnColor);
        if (mClearPill != null) {
            GradientDrawable cb = new GradientDrawable();
            cb.setColor(0xFF2B2933);
            cb.setCornerRadius(dp(16));
            mClearPill.setBackground(cb);
            mClearPill.setTextColor(mAccentColor);
        }
        updateBatterySaverIcon();
        refreshTilesInternal();
        updateClearPillVisibility();
    }

    public void refreshTilesInternal() {
        for (TileViews tv : mTileViews) bindTileState(tv);
    }

    private void loadTileOrder() {
        mTileOrder.clear();
        try {
            String raw = Settings.System.getString(mCtx.getContentResolver(), KEY_QS_TILES);
            if (raw != null && raw.trim().length() > 0) {
                for (String p : raw.split(",")) {
                    String id = p.trim().toLowerCase();
                    if (isValidTile(id) && !mTileOrder.contains(id)) mTileOrder.add(id);
                }
            }
        } catch (Throwable ignored) {
        }
        if (mTileOrder.isEmpty()) mTileOrder.addAll(Arrays.asList(DEFAULT_TILES.split(",")));
    }

    private static boolean isValidTile(String id) {
        for (String t : ALL_TILE_IDS) if (t.equals(id)) return true;
        return false;
    }

    private String joinTileOrder() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < mTileOrder.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(mTileOrder.get(i));
        }
        return sb.toString();
    }

    private void saveTileOrder() {
        try {
            Settings.System.putString(mCtx.getContentResolver(), KEY_QS_TILES, joinTileOrder());
            mCtx.sendBroadcast(new Intent("com.tassve.ACTION_QS_SYNC"));
        } catch (Throwable ignored) {
        }
        buildQsAndFooter();
        applyThemeInternal();
        applyVisualState(mExpansion);
    }

    public static void ensureBtPermanentDiscoverable(Context ctx) {
        try {
            if (Settings.System.getInt(ctx.getContentResolver(), "tassve_bt_perm_discoverable", 0) == 0) return;
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba == null || !ba.isEnabled()) return;
            try { ba.getClass().getMethod("setDiscoverableTimeout", int.class).invoke(ba, 0); }
            catch (Throwable ignored) {}
            ba.getClass().getMethod("setScanMode", int.class, int.class)
                    .invoke(ba, BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE, 0);
        } catch (Throwable ignored) {}
    }

    private ImageView createCircleBtn(String iconName, OnClickListener click) {
        ImageView iv = new ImageView(mCtx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(8), dp(8), dp(8), dp(8));
        int id = resId(iconName, "drawable");
        if (id != 0) iv.setImageResource(id);
        iv.setColorFilter(0xFFF4EFF4, PorterDuff.Mode.SRC_IN);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF2B2933);
        iv.setBackground(bg);
        iv.setOnClickListener(click);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        return iv;
    }

    private TileViews createTile(final String id) {
        final TileViews tv = new TileViews();
        tv.id = id;
        tv.pill = new LinearLayout(mCtx);
        tv.pill.setOrientation(LinearLayout.HORIZONTAL);
        tv.pill.setGravity(Gravity.CENTER_VERTICAL);
        tv.pill.setPadding(dp(12), 0, dp(12), 0);

        tv.icon = new ImageView(mCtx);
        tv.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(20), dp(20));
        iLp.rightMargin = dp(10);
        tv.pill.addView(tv.icon, iLp);

        LinearLayout texts = new LinearLayout(mCtx);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(Gravity.CENTER_VERTICAL);

        tv.title = new TextView(mCtx);
        PixelFont.applyMedium(tv.title);
        tv.title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.2f));
        tv.title.setSingleLine(true);
        tv.title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tv.title);

        tv.sub = new TextView(mCtx);
        PixelFont.applyRegular(tv.sub);
        tv.sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(9.8f));
        tv.sub.setSingleLine(true);
        tv.sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = -dp(0.5f);
        texts.addView(tv.sub, sLp);

        tv.pill.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tv.pill.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                onTileClick(id);
            }
        });
        tv.pill.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onTileLongClick(id);
                return true;
            }
        });
        return tv;
    }

    private boolean hasWifiHardware() {
        WifiManager wm = (WifiManager) mCtx.getSystemService(Context.WIFI_SERVICE);
        if (wm == null) return false;
        String iface = "wlan0";
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object val = sp.getMethod("get", String.class, String.class).invoke(null, "wifi.interface", "wlan0");
            if (val instanceof String && ((String) val).length() > 0) iface = (String) val;
        } catch (Throwable ignored) {}
        if (new File("/sys/class/net/" + iface).exists()
                || new File("/sys/class/net/wlan0").exists()
                || new File("/sys/class/net/eth0").exists()) return true;
        try {
            return mCtx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void bindTileState(TileViews tv) {
        String id = tv.id, title = "", sub = "", icon = "mp_ic_settings";
        boolean active = false;
        if ("wifi".equals(id)) {
            title = "Internet";
            boolean hasNic = hasWifiHardware();
            WifiManager wm = (WifiManager) mCtx.getSystemService(Context.WIFI_SERVICE);
            if (!hasNic) { sub = "No Wi-Fi"; icon = "mp_ic_wifi_off"; }
            else if (wm != null && wm.isWifiEnabled()) { sub = "On"; icon = "mp_ic_wifi"; active = true; }
            else { sub = "Off"; icon = "mp_ic_wifi_off"; }
        } else if ("data".equals(id)) {
            title = "Mobile data";
            boolean on = getMobileDataEnabled();
            sub = on ? "3G Active" : "Off";
            icon = on ? "mp_ic_data" : "mp_ic_data_off";
            active = on;
        } else if ("sound".equals(id)) {
            title = "Sound";
            AudioManager am = (AudioManager) mCtx.getSystemService(Context.AUDIO_SERVICE);
            int mode = am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
            if (mode == AudioManager.RINGER_MODE_VIBRATE) { sub = "Vibrate"; icon = "mp_ic_sound_vibrate"; active = true; }
            else if (mode == AudioManager.RINGER_MODE_SILENT) { sub = "Silent"; icon = "mp_ic_sound_silent"; }
            else { sub = "Ring"; icon = "mp_ic_sound_on"; active = true; }
        } else if ("rotate".equals(id)) {
            title = "Auto-rotate";
            boolean on = Settings.System.getInt(mCtx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) != 0;
            sub = on ? "On" : "Locked";
            icon = on ? "mp_ic_rotate" : "mp_ic_rotate_off";
            active = on;
        } else if ("bt".equals(id)) {
            title = "Bluetooth";
            BluetoothAdapter ba = safeBtAdapter();
            if (ba == null) { sub = "Unavailable"; icon = "mp_ic_bt_off"; }
            else if (ba.isEnabled()) {
                int bonded = 0;
                try { Set<BluetoothDevice> s = ba.getBondedDevices(); bonded = s != null ? s.size() : 0; } catch (Throwable ignored) {}
                sub = bonded > 0 ? bonded + " paired" : "On";
                icon = "mp_ic_bt"; active = true;
            } else { sub = "Off"; icon = "mp_ic_bt_off"; }
        } else if ("airplane".equals(id)) {
            title = "Airplane";
            boolean on = Settings.Global.getInt(mCtx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
            sub = on ? "On" : "Off"; icon = "mp_ic_airplane"; active = on;
        } else if ("battery".equals(id)) {
            title = "Battery";
            sub = (mBatteryCharging ? "Charging " : "") + mBatteryPct + "%";
            icon = mBatteryCharging ? "mp_ic_battery_chg" : "mp_ic_battery";
            active = mBatteryCharging;
        } else {
            title = "Settings"; sub = "System"; icon = "mp_ic_settings";
        }
        tv.title.setText(title);
        tv.sub.setText(sub);
        int ir = resId(icon, "drawable");
        if (ir != 0) tv.icon.setImageResource(ir);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(27));
        if (active) {
            bg.setColor(mAccentColor);
            tv.title.setTextColor(mAccentOnColor);
            tv.sub.setTextColor((mAccentOnColor & 0x00FFFFFF) | 0xCC000000);
            tv.icon.setColorFilter(mAccentOnColor, PorterDuff.Mode.SRC_IN);
        } else {
            bg.setColor(0xFF1F1E25);
            tv.title.setTextColor(0xFFF4EFF4);
            tv.sub.setTextColor(0xFF9C96A8);
            tv.icon.setColorFilter(0xFFF4EFF4, PorterDuff.Mode.SRC_IN);
        }
        tv.pill.setBackground(bg);
    }

    private void onTileClick(String id) {
        if ("wifi".equals(id)) {
            boolean hasNic = hasWifiHardware();
            WifiManager wm = (WifiManager) mCtx.getSystemService(Context.WIFI_SERVICE);
            if (!hasNic) Toast.makeText(mCtx, "No Wi-Fi hardware", Toast.LENGTH_SHORT).show();
            else if (wm != null && !wm.setWifiEnabled(!wm.isWifiEnabled()))
                Toast.makeText(mCtx, "Wi-Fi toggle unavailable", Toast.LENGTH_SHORT).show();
        } else if ("data".equals(id)) {
            if (!setMobileDataEnabled(!getMobileDataEnabled())) launchSettings(Settings.ACTION_DATA_ROAMING_SETTINGS);
            updateHeaderDateAndStatus();
        } else if ("sound".equals(id)) {
            AudioManager am = (AudioManager) mCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int c = am.getRingerMode();
                am.setRingerMode(c == AudioManager.RINGER_MODE_NORMAL ? AudioManager.RINGER_MODE_VIBRATE
                        : (c == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL));
            }
        } else if ("rotate".equals(id)) {
            int cur = Settings.System.getInt(mCtx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            boolean next = (cur == 0);
            try { Settings.System.putInt(mCtx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, next ? 1 : 0); } catch (Throwable ignored) {}
            try {
                Class<?> sm = Class.forName("android.os.ServiceManager");
                Object b = sm.getMethod("getService", String.class).invoke(null, "window");
                Object wm = Class.forName("android.view.IWindowManager$Stub").getMethod("asInterface", android.os.IBinder.class).invoke(null, b);
                if (next) wm.getClass().getMethod("thawRotation").invoke(wm);
                else wm.getClass().getMethod("freezeRotation", int.class).invoke(wm, -1);
            } catch (Throwable ignored) {}
            try { mCtx.sendBroadcast(new Intent("com.tassve.ACTION_QS_SYNC")); } catch (Throwable ignored) {}
        } else if ("bt".equals(id)) {
            BluetoothAdapter ba = safeBtAdapter();
            if (ba == null) Toast.makeText(mCtx, "No Bluetooth hardware", Toast.LENGTH_SHORT).show();
            else {
                try { if (ba.isEnabled()) ba.disable(); else ba.enable(); } catch (Throwable ignored) {}
            }
        } else if ("airplane".equals(id)) {
            boolean next = Settings.Global.getInt(mCtx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 0;
            try {
                Settings.Global.putInt(mCtx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, next ? 1 : 0);
                Intent bi = new Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED);
                bi.putExtra("state", next);
                mCtx.sendBroadcast(bi);
            } catch (Throwable ignored) {}
        } else if ("battery".equals(id)) {
            launchSettings(Intent.ACTION_POWER_USAGE_SUMMARY);
            return;
        } else if ("settings".equals(id)) {
            launchSettings(Settings.ACTION_SETTINGS);
            return;
        }
        refreshTilesInternal();
    }

    private void onTileLongClick(String id) {
        if ("wifi".equals(id)) { showWifiQuickDialog(); return; }
        else if ("bt".equals(id)) { showBluetoothQuickDialog(); return; }
        else if ("data".equals(id)) launchSettings(Settings.ACTION_DATA_ROAMING_SETTINGS);
        else if ("sound".equals(id)) launchSettings(Settings.ACTION_SOUND_SETTINGS);
        else if ("rotate".equals(id)) launchSettings(Settings.ACTION_DISPLAY_SETTINGS);
        else if ("airplane".equals(id)) launchSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
        else if ("battery".equals(id)) launchSettings(Intent.ACTION_POWER_USAGE_SUMMARY);
        else showQsEditorDialog();
    }

    // ------------------------------------------------------------------
    // Unified Pixel Material 3 Bottom Sheet Modals (flush #1E1C24)
    // ------------------------------------------------------------------
    private Dialog buildM3Modal(final LinearLayout outCard) {
        final Dialog d = new Dialog(mCtx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setType(WindowManager.LayoutParams.TYPE_STATUS_BAR_PANEL);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.62f;
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.x = 0;
            lp.y = 0;
            lp.horizontalMargin = 0f;
            lp.verticalMargin = 0f;
            w.setAttributes(lp);
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
        }
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(0xFF1E1C24);
        float topR = dpf(25f);
        cBg.setCornerRadii(new float[] { topR, topR, topR, topR, 0f, 0f, 0f, 0f });
        outCard.setOrientation(LinearLayout.VERTICAL);
        outCard.setPadding(dp(16), dp(8), dp(16), dp(14));
        outCard.setBackground(cBg);

        // Centered drag handle pill (32dp x 3dp, #5E5A68) + swipe-down-to-dismiss
        FrameLayout grip = new FrameLayout(mCtx);
        View pill = new View(mCtx);
        GradientDrawable pd = new GradientDrawable();
        pd.setColor(0xFF5E5A68);
        pd.setCornerRadius(dpf(2f));
        pill.setBackground(pd);
        grip.addView(pill, new FrameLayout.LayoutParams(dp(32), dp(3), Gravity.CENTER));
        grip.setOnTouchListener(new OnTouchListener() {
            private float mStartY;
            private float mLastDy;
            private boolean mClosing;
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (mClosing) return false;
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    mStartY = ev.getRawY();
                    mLastDy = 0f;
                    return true;
                } else if (act == MotionEvent.ACTION_MOVE) {
                    float dy = Math.max(0f, ev.getRawY() - mStartY);
                    mLastDy = dy;
                    outCard.setTranslationY(dy);
                    int sh = Math.max(1, outCard.getHeight());
                    outCard.setAlpha(1f - 0.25f * Math.min(1f, dy / (float) sh));
                    return true;
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    int sh = Math.max(1, outCard.getHeight());
                    if (mLastDy > Math.max(dp(40), sh * 0.28f)) {
                        mClosing = true;
                        dismissM3Animated(d, outCard, null);
                    } else {
                        long dur = Math.round(170f * readAnimScaleSafe());
                        if (dur <= 0L) {
                            outCard.setTranslationY(0f);
                            outCard.setAlpha(1f);
                        } else {
                            outCard.animate().translationY(0f).alpha(1f).setDuration(dur)
                                    .setInterpolator(PixelPathInterpolator.emphasizedDecel()).start();
                        }
                    }
                    return true;
                }
                return false;
            }
        });
        outCard.addView(grip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));
        return d;
    }

    private float readAnimScaleSafe() {
        try {
            float s = Settings.Global.getFloat(mCtx.getContentResolver(), "animator_duration_scale", 0.5f);
            return Math.max(0f, Math.min(2f, s));
        } catch (Throwable ignored) {
            return 0.5f;
        }
    }

    private void showM3Animated(Dialog d, final LinearLayout card) {
        d.setContentView(card);
        Window w = d.getWindow();
        if (w != null) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            View content = w.findViewById(android.R.id.content);
            if (content != null) content.setPadding(0, 0, 0, 0);
        }
        final long dur = Math.round(250f * readAnimScaleSafe());
        final int startY = Math.max(dp(180), card.getMeasuredHeight());
        card.setAlpha(dur > 0L ? 0f : 1f);
        card.setTranslationY(dur > 0L ? startY : 0f);
        d.show();
        if (dur > 0L) {
            card.animate().alpha(1f).translationY(0f)
                    .setDuration(dur)
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                    .setListener(null)
                    .start();
        }
    }

    private void dismissM3Animated(final Dialog d, final View card, final Runnable after) {
        long dur = Math.round(180f * readAnimScaleSafe());
        if (card == null || dur <= 0L) {
            try { d.dismiss(); } catch (Throwable ignored) {}
            if (after != null) after.run();
            return;
        }
        int dist = Math.max(dp(180), card.getHeight());
        card.animate().alpha(0f).translationY(dist)
                .setDuration(dur)
                .setInterpolator(PixelPathInterpolator.emphasizedAccel())
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator a) {
                        try { d.dismiss(); } catch (Throwable ignored) {}
                        if (after != null) after.run();
                    }
                }).start();
    }

    private void showWifiQuickDialog() {
        try {
            final LinearLayout card = new LinearLayout(mCtx);
            final Dialog d = buildM3Modal(card);
            final WifiManager wm = (WifiManager) mCtx.getSystemService(Context.WIFI_SERVICE);
            final boolean hasNic = hasWifiHardware();

            LinearLayout header = new LinearLayout(mCtx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(mCtx);
            title.setText("Wi-Fi");
            PixelFont.applyMedium(title);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(16.5f));
            title.setTextColor(0xFFF4EFF4);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView toggle = new TextView(mCtx);
            PixelFont.applyMedium(toggle);
            toggle.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
            toggle.setGravity(Gravity.CENTER);
            toggle.setPadding(dp(14), 0, dp(14), 0);
            final Runnable syncToggle = new Runnable() {
                @Override public void run() {
                    boolean on = (hasNic && wm != null && wm.isWifiEnabled());
                    toggle.setText(!hasNic ? "N/A" : (on ? "On" : "Off"));
                    GradientDrawable tBg = new GradientDrawable();
                    tBg.setCornerRadius(dp(14));
                    tBg.setColor(on ? mAccentColor : 0xFF2B2933);
                    toggle.setBackground(tBg);
                    toggle.setTextColor(on ? mAccentOnColor : 0xFFB5B0C0);
                }
            };
            syncToggle.run();
            toggle.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    if (!hasNic || wm == null) {
                        Toast.makeText(mCtx, "No Wi-Fi adapter on emulator", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        boolean next = !wm.isWifiEnabled();
                        wm.setWifiEnabled(next);
                        if (next) wm.startScan();
                    } catch (Throwable ignored) {}
                    v.postDelayed(syncToggle, 200);
                    refreshTilesInternal();
                }
            });
            header.addView(toggle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));
            card.addView(header);

            ScrollView sv = new ScrollView(mCtx);
            sv.setVerticalScrollBarEnabled(false);
            LinearLayout body = new LinearLayout(mCtx);
            body.setOrientation(LinearLayout.VERTICAL);
            if (!hasNic || wm == null) {
                TextView msg = new TextView(mCtx);
                PixelFont.applyRegular(msg);
                msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                msg.setTextColor(0xFFB5B0C0);
                msg.setText("No Wi-Fi hardware detected on emulator. Available networks appear here on GT-S5570I.");
                body.addView(msg);
            } else if (!wm.isWifiEnabled()) {
                TextView msg = new TextView(mCtx);
                PixelFont.applyRegular(msg);
                msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                msg.setTextColor(0xFFB5B0C0);
                msg.setText("Turn on Wi-Fi above to see available networks.");
                body.addView(msg);
            } else {
                WifiInfo info = null;
                try { info = wm.getConnectionInfo(); } catch (Throwable ignored) {}
                String curSsid = info != null && info.getSSID() != null ? info.getSSID().replace("\"", "") : "";
                List<ScanResult> res = null;
                try { res = wm.getScanResults(); } catch (Throwable ignored) {}
                int shown = 0;
                if (res != null) {
                    for (final ScanResult sr : res) {
                        if (sr.SSID == null || sr.SSID.length() == 0) continue;
                        boolean conn = sr.SSID.equals(curSsid);
                        TextView row = new TextView(mCtx);
                        PixelFont.applyMedium(row);
                        row.setText(sr.SSID + (conn ? " · Connected" : ""));
                        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.2f));
                        row.setTextColor(conn ? mAccentColor : 0xFFF4EFF4);
                        row.setPadding(dp(12), dp(9), dp(12), dp(9));
                        GradientDrawable rBg = new GradientDrawable();
                        rBg.setColor(0xFF2B2933);
                        rBg.setCornerRadius(dp(14));
                        row.setBackground(rBg);
                        row.setOnClickListener(new OnClickListener() {
                            @Override public void onClick(View v) {
                                dismissM3Animated(d, card, new Runnable() {
                                    @Override public void run() { launchSettings(Settings.ACTION_WIFI_SETTINGS); }
                                });
                            }
                        });
                        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rl.bottomMargin = dp(6);
                        body.addView(row, rl);
                        shown++;
                        if (shown >= 6) break;
                    }
                }
                if (shown == 0) {
                    TextView msg = new TextView(mCtx);
                    PixelFont.applyRegular(msg);
                    msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                    msg.setTextColor(0xFFB5B0C0);
                    msg.setText("Searching for networks...");
                    body.addView(msg);
                }
            }
            sv.addView(body);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = dp(12);
            bLp.bottomMargin = dp(14);
            card.addView(sv, bLp);

            LinearLayout actions = new LinearLayout(mCtx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            actions.addView(createPillBtn("Details", false, new OnClickListener() {
                @Override public void onClick(View v) {
                    dismissM3Animated(d, card, new Runnable() {
                        @Override public void run() { launchSettings(Settings.ACTION_WIFI_SETTINGS); }
                    });
                }
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            actions.addView(new View(mCtx), new LinearLayout.LayoutParams(dp(8), 1));
            actions.addView(createPillBtn("Done", true, new OnClickListener() {
                @Override public void onClick(View v) { dismissM3Animated(d, card, null); }
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            card.addView(actions);
            showM3Animated(d, card);
        } catch (Throwable t) {
            launchSettings(Settings.ACTION_WIFI_SETTINGS);
        }
    }

    private TextView createPillBtn(String text, boolean filled, OnClickListener click) {
        TextView btn = new TextView(mCtx);
        btn.setText(text);
        PixelFont.applyMedium(btn);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12f));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(16), 0, dp(16), 0);
        btn.setMinimumHeight(dp(34));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(17));
        if (filled) { bg.setColor(mAccentColor); btn.setTextColor(mAccentOnColor); }
        else { bg.setColor(0xFF2B2933); btn.setTextColor(mAccentColor); }
        btn.setBackground(bg);
        btn.setOnClickListener(click);
        return btn;
    }

    private void showBluetoothQuickDialog() {
        try {
            LinearLayout card = new LinearLayout(mCtx);
            final Dialog d = buildM3Modal(card);
            final BluetoothAdapter ba = safeBtAdapter();

            LinearLayout header = new LinearLayout(mCtx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(mCtx);
            title.setText("Bluetooth");
            PixelFont.applyMedium(title);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(16.5f));
            title.setTextColor(0xFFF4EFF4);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView toggle = new TextView(mCtx);
            PixelFont.applyMedium(toggle);
            toggle.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
            toggle.setGravity(Gravity.CENTER);
            toggle.setPadding(dp(14), 0, dp(14), 0);
            final Runnable syncToggle = new Runnable() {
                @Override
                public void run() {
                    boolean on = (ba != null && ba.isEnabled());
                    toggle.setText(ba == null ? "N/A" : (on ? "On" : "Off"));
                    GradientDrawable tBg = new GradientDrawable();
                    tBg.setCornerRadius(dp(14));
                    tBg.setColor(on ? mAccentColor : 0xFF2B2933);
                    toggle.setBackground(tBg);
                    toggle.setTextColor(on ? mAccentOnColor : 0xFFB5B0C0);
                }
            };
            syncToggle.run();
            toggle.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (ba == null) {
                        Toast.makeText(mCtx, "No Bluetooth adapter on this device", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (ba.isEnabled()) ba.disable();
                    else ba.enable();
                    v.postDelayed(syncToggle, 200);
                    refreshTilesInternal();
                }
            });
            header.addView(toggle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));
            card.addView(header);

            LinearLayout body = new LinearLayout(mCtx);
            body.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = dp(12);
            bLp.bottomMargin = dp(14);
            TextView msg = new TextView(mCtx);
            PixelFont.applyRegular(msg);
            msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
            msg.setTextColor(0xFFB5B0C0);
            if (ba == null) msg.setText("No Bluetooth adapter detected on this emulator. Works with real BT hardware on GT-S5570I.");
            else if (!ba.isEnabled()) msg.setText("Turn on Bluetooth to see paired devices.");
            else {
                Set<BluetoothDevice> b = ba.getBondedDevices();
                if (b == null || b.isEmpty()) msg.setText("No paired devices yet.");
                else msg = null;
            }
            if (msg != null) body.addView(msg);
            else if (ba != null) {
                for (BluetoothDevice dev : ba.getBondedDevices()) {
                    TextView row = new TextView(mCtx);
                    PixelFont.applyMedium(row);
                    String nm = dev.getName();
                    row.setText((nm != null && nm.length() > 0 ? nm : dev.getAddress()) + " · Paired");
                    row.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.5f));
                    row.setTextColor(0xFFF4EFF4);
                    row.setPadding(dp(12), dp(10), dp(12), dp(10));
                    GradientDrawable rBg = new GradientDrawable();
                    rBg.setColor(0xFF2B2933);
                    rBg.setCornerRadius(dp(14));
                    row.setBackground(rBg);
                    row.setOnClickListener(new OnClickListener() {
                        @Override public void onClick(View v) { d.dismiss(); launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS); }
                    });
                    LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rl.bottomMargin = dp(6);
                    body.addView(row, rl);
                }
            }
            card.addView(body, bLp);

            LinearLayout actions = new LinearLayout(mCtx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            actions.addView(createPillBtn("Details", false, new OnClickListener() {
                @Override public void onClick(View v) {
                    dismissM3Animated(d, card, new Runnable() {
                        @Override public void run() { launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS); }
                    });
                }
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            actions.addView(new View(mCtx), new LinearLayout.LayoutParams(dp(8), 1));
            actions.addView(createPillBtn("Done", true, new OnClickListener() {
                @Override public void onClick(View v) { dismissM3Animated(d, card, null); }
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            card.addView(actions);
            showM3Animated(d, card);
        } catch (Throwable t) {
            launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
        }
    }

    private void showQsEditorDialog() {
        try {
            final LinearLayout card = new LinearLayout(mCtx);
            final Dialog d = buildM3Modal(card);

            TextView title = new TextView(mCtx);
            title.setText("Edit Quick Settings");
            PixelFont.applyMedium(title);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(16.5f));
            title.setTextColor(0xFFF4EFF4);
            card.addView(title);

            TextView hint = new TextView(mCtx);
            PixelFont.applyRegular(hint);
            hint.setText("First 4 tiles appear in Stage 1 peek");
            hint.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11f));
            hint.setTextColor(0xFFB5B0C0);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.topMargin = dp(3);
            hLp.bottomMargin = dp(12);
            card.addView(hint, hLp);

            ScrollView sv = new ScrollView(mCtx);
            sv.setVerticalScrollBarEnabled(false);
            final LinearLayout list = new LinearLayout(mCtx);
            list.setOrientation(LinearLayout.VERTICAL);
            sv.addView(list);
            card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(216)));

            final int[] animPair = { -1, -1, 0 };
            final Runnable[] rebuilder = new Runnable[1];
            rebuilder[0] = new Runnable() {
                @Override
                public void run() {
                    list.removeAllViews();
                    for (int i = 0; i < mTileOrder.size(); i++) {
                        final int idx = i;
                        String id = mTileOrder.get(i);
                        boolean inPeek = (i < 4);
                        LinearLayout row = new LinearLayout(mCtx);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(dp(12), dp(5), dp(6), dp(5));
                        GradientDrawable rBg = new GradientDrawable();
                        rBg.setColor(inPeek ? 0xFF2D283E : 0xFF2B2933);
                        rBg.setCornerRadius(dp(16));
                        row.setBackground(rBg);

                        View dot = new View(mCtx);
                        GradientDrawable dBg = new GradientDrawable();
                        dBg.setShape(GradientDrawable.OVAL);
                        dBg.setColor(inPeek ? mAccentColor : 0xFF6E697A);
                        dot.setBackground(dBg);
                        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
                        dotLp.rightMargin = dp(10);
                        row.addView(dot, dotLp);

                        TextView lbl = new TextView(mCtx);
                        PixelFont.applyMedium(lbl);
                        lbl.setText(tileLabel(id));
                        lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.2f));
                        lbl.setTextColor(inPeek ? mAccentColor : 0xFFF4EFF4);
                        row.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        if (i > 0) {
                            row.addView(createEditorIconBtn("mp_ic_up", new OnClickListener() {
                                @Override public void onClick(View v) {
                                    View c = list.getChildAt(idx);
                                    View t = list.getChildAt(idx - 1);
                                    int dy = (c != null && t != null) ? (c.getTop() - t.getTop()) : dp(41);
                                    String tmp = mTileOrder.remove(idx);
                                    mTileOrder.add(idx - 1, tmp);
                                    animPair[0] = idx - 1;
                                    animPair[1] = idx;
                                    animPair[2] = dy;
                                    saveTileOrder();
                                    rebuilder[0].run();
                                }
                            }));
                        } else {
                            row.addView(createEditorSpacer());
                        }
                        if (i < mTileOrder.size() - 1) {
                            row.addView(createEditorIconBtn("mp_ic_down", new OnClickListener() {
                                @Override public void onClick(View v) {
                                    View c = list.getChildAt(idx);
                                    View t = list.getChildAt(idx + 1);
                                    int dy = (c != null && t != null) ? (t.getTop() - c.getTop()) : dp(41);
                                    String tmp = mTileOrder.remove(idx);
                                    mTileOrder.add(idx + 1, tmp);
                                    animPair[0] = idx + 1;
                                    animPair[1] = idx;
                                    animPair[2] = -dy;
                                    saveTileOrder();
                                    rebuilder[0].run();
                                }
                            }));
                        } else {
                            row.addView(createEditorSpacer());
                        }
                        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
                        rl.bottomMargin = dp(5);
                        list.addView(row, rl);
                    }
                    final int ai = animPair[0], bi = animPair[1], dy = animPair[2];
                    animPair[0] = -1; animPair[1] = -1; animPair[2] = 0;
                    if (ai >= 0 && bi >= 0 && dy != 0) {
                        final View va = list.getChildAt(ai);
                        final View vb = list.getChildAt(bi);
                        if (va != null && vb != null) {
                            va.setTranslationY(dy);
                            vb.setTranslationY(-dy);
                            list.getViewTreeObserver().addOnPreDrawListener(
                                    new android.view.ViewTreeObserver.OnPreDrawListener() {
                                        @Override public boolean onPreDraw() {
                                            android.view.ViewTreeObserver vto = list.getViewTreeObserver();
                                            if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                                            va.animate().translationY(0f).setDuration(220)
                                                    .setInterpolator(PixelPathInterpolator.emphasizedDecel()).start();
                                            vb.animate().translationY(0f).setDuration(220)
                                                    .setInterpolator(PixelPathInterpolator.emphasizedDecel()).start();
                                            return true;
                                        }
                                    });
                        }
                    }
                }
            };
            rebuilder[0].run();

            LinearLayout actions = new LinearLayout(mCtx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.topMargin = dp(12);
            actions.addView(createPillBtn("Done", true, new OnClickListener() {
                @Override public void onClick(View v) {
                    dismissM3Animated(d, card, new Runnable() {
                        @Override public void run() {
                            buildQsAndFooter();
                            applyThemeInternal();
                            applyVisualState(mExpansion);
                        }
                    });
                }
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            card.addView(actions, aLp);
            showM3Animated(d, card);
        } catch (Throwable ignored) {}
    }

    private View createEditorSpacer() {
        View v = new View(mCtx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
        lp.leftMargin = dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    private ImageView createEditorIconBtn(String iconName, OnClickListener click) {
        ImageView iv = new ImageView(mCtx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(5), dp(5), dp(5), dp(5));
        int id = resId(iconName, "drawable");
        if (id != 0) iv.setImageResource(id);
        iv.setColorFilter(mAccentColor, PorterDuff.Mode.SRC_IN);
        android.graphics.drawable.StateListDrawable sld = new android.graphics.drawable.StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0xFF4D465E);
        pressed.setCornerRadius(dp(14));
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(0xFF363340);
        normal.setCornerRadius(dp(14));
        sld.addState(new int[] { android.R.attr.state_pressed }, pressed);
        sld.addState(new int[0], normal);
        iv.setBackground(sld);
        iv.setClickable(true);
        iv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(70).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                }
                return false;
            }
        });
        iv.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
        lp.leftMargin = dp(4);
        iv.setLayoutParams(lp);
        return iv;
    }

    private static String tileLabel(String id) {
        if ("wifi".equals(id)) return "Internet";
        if ("data".equals(id)) return "Mobile data";
        if ("sound".equals(id)) return "Sound";
        if ("rotate".equals(id)) return "Auto-rotate";
        if ("bt".equals(id)) return "Bluetooth";
        if ("airplane".equals(id)) return "Airplane";
        if ("battery".equals(id)) return "Battery";
        return "Settings";
    }

    private void resetVelocity() {
        if (mVelTracker == null) mVelTracker = VelocityTracker.obtain();
        else mVelTracker.clear();
    }

    private void recycleVelocity() {
        if (mVelTracker != null) { mVelTracker.recycle(); mVelTracker = null; }
    }

    private static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

    private BluetoothAdapter safeBtAdapter() {
        try { return BluetoothAdapter.getDefaultAdapter(); } catch (Throwable ignored) { return null; }
    }

    private boolean getMobileDataEnabled() {
        try {
            ConnectivityManager cm = (ConnectivityManager) mCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Method m = ConnectivityManager.class.getDeclaredMethod("getMobileDataEnabled");
            m.setAccessible(true);
            return Boolean.TRUE.equals(m.invoke(cm));
        } catch (Throwable ignored) { return false; }
    }

    private boolean setMobileDataEnabled(boolean enabled) {
        try {
            ConnectivityManager cm = (ConnectivityManager) mCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Method m = ConnectivityManager.class.getDeclaredMethod("setMobileDataEnabled", boolean.class);
            m.setAccessible(true);
            m.invoke(cm, enabled);
            return true;
        } catch (Throwable ignored) { return false; }
    }

    private void launchSettings(String action) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            mCtx.startActivity(i);
            collapse();
        } catch (Throwable ignored) {}
    }

    private void pulse(View v) {
        try {
            ScaleAnimation sa = new ScaleAnimation(1f, 0.94f, 1f, 0.94f,
                    ScaleAnimation.RELATIVE_TO_SELF, 0.5f, ScaleAnimation.RELATIVE_TO_SELF, 0.5f);
            sa.setDuration(80);
            sa.setRepeatCount(1);
            sa.setRepeatMode(ScaleAnimation.REVERSE);
            v.startAnimation(sa);
        } catch (Throwable ignored) {}
    }

    private int loadColor(String key, int fallback) {
        try {
            String hex = Settings.System.getString(mCtx.getContentResolver(), key);
            if (hex != null && hex.trim().length() > 0) {
                hex = hex.trim();
                if (!hex.startsWith("#")) hex = "#" + hex;
                return Color.parseColor(hex);
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    public void invalidateNotifCards() {
        if (mNotifSlot != null) mNotifSlot.invalidate();
    }

    public static void toggleNotificationExpand(ExpandableNotificationRow row) {
        if (sInstance == null || row == null || !row.isExpandable()) return;
        sInstance.setNotificationExpanded(row, !row.isUserExpanded());
    }

    private ExpandableNotificationRow findExpandableRowAt(float rawX, float rawY) {
        if (mNotifScroll == null || mNotifScroll.getVisibility() != View.VISIBLE) return null;
        if (mNotifScroll.getChildCount() == 0) return null;
        View pile = mNotifScroll.getChildAt(0);
        if (!(pile instanceof ViewGroup)) return null;
        ViewGroup vg = (ViewGroup) pile;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View ch = vg.getChildAt(i);
            if (!(ch instanceof ExpandableNotificationRow) || ch.getVisibility() != View.VISIBLE) continue;
            ExpandableNotificationRow row = (ExpandableNotificationRow) ch;
            if (!row.isExpandable()) continue;
            row.getLocationOnScreen(mNotifHitLoc);
            if (rawX >= mNotifHitLoc[0] && rawX <= mNotifHitLoc[0] + row.getWidth()
                    && rawY >= mNotifHitLoc[1] && rawY <= mNotifHitLoc[1] + row.getHeight()) {
                return row;
            }
        }
        return null;
    }

    private void setNotificationExpanded(final ExpandableNotificationRow row, final boolean expand) {
        if (row == null || !row.isExpandable()) return;
        final int collapsedH = dp(70);
        final int startH = Math.max(dp(56), row.getHeight());
        final int width = row.getWidth() > 0 ? row.getWidth() : getWidth();
        int targetH;
        row.setUserLocked(true);
        if (expand) {
            row.setUserExpanded(true);
            row.setExpanded(true);
            int wSpec = View.MeasureSpec.makeMeasureSpec(Math.max(1, width), View.MeasureSpec.EXACTLY);
            int hSpec = View.MeasureSpec.makeMeasureSpec(dp(260), View.MeasureSpec.AT_MOST);
            row.measure(wSpec, hSpec);
            targetH = Math.max(collapsedH + dp(12), row.getMeasuredHeight());
        } else {
            row.setUserExpanded(false);
            row.setExpanded(false);
            targetH = collapsedH;
        }
        final View chev = row.findViewWithTag("mp_notif_chevron");
        if (chev != null) {
            chev.animate().rotation(expand ? 180f : 0f)
                    .setDuration(220L)
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                    .start();
        }
        final ViewGroup.LayoutParams lp = row.getLayoutParams();
        if (lp == null || Math.abs(targetH - startH) <= 2) {
            if (lp != null) {
                lp.height = expand ? ViewGroup.LayoutParams.WRAP_CONTENT : collapsedH;
                row.setLayoutParams(lp);
            }
            row.setUserLocked(false);
            invalidateNotifCards();
            return;
        }
        final int finalTargetH = targetH;
        ValueAnimator va = ValueAnimator.ofInt(startH, finalTargetH);
        va.setDuration(220L);
        va.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                lp.height = ((Integer) animation.getAnimatedValue()).intValue();
                row.setLayoutParams(lp);
                invalidateNotifCards();
            }
        });
        va.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                lp.height = expand ? ViewGroup.LayoutParams.WRAP_CONTENT : collapsedH;
                row.setLayoutParams(lp);
                row.setUserLocked(false);
                invalidateNotifCards();
            }
        });
        va.start();
    }

    /**
     * Draws inset 18dp rounded M3 cards behind every visible notification row directly in
     * PixelShadeView's FrameLayout pass, eliminating KitKat ExpandableNotificationRow /
     * RemoteViews.reapply() background-skip frames during 1-second live ticks.
     */
    private final class NotifCardsHost extends FrameLayout {
        private final Paint mCardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mCardRect = new RectF();
        private final int mInsetH = dp(10);
        private final int mInsetV = dp(3);
        private final float mRadius = dpf(18f);

        NotifCardsHost(Context ctx) {
            super(ctx);
            mCardPaint.setColor(0xFF1C1B22);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            int hostSaved = canvas.save();
            canvas.clipRect(0, 0, getWidth(), getHeight());
            if (mNotifScroll != null && mNotifScroll.getVisibility() == View.VISIBLE) {
                View pile = (mNotifScroll.getChildCount() > 0) ? mNotifScroll.getChildAt(0) : null;
                if (pile instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) pile;
                    int n = vg.getChildCount();
                    int saved = -1;
                    if (mNotifScroll.getScrollY() > 0) {
                        saved = canvas.save();
                        canvas.clipRect(mNotifScroll.getLeft(), mNotifScroll.getTop(),
                                mNotifScroll.getRight(), mNotifScroll.getBottom());
                    }
                    for (int i = 0; i < n; i++) {
                        View row = vg.getChildAt(i);
                        if (row == null || row.getVisibility() != View.VISIBLE || row.getHeight() <= 0) continue;
                        float left = row.getLeft() + row.getTranslationX();
                        float top = row.getTop() + row.getTranslationY();
                        View cur = (View) row.getParent();
                        while (cur != null && cur != this) {
                            left += cur.getLeft() - cur.getScrollX() + cur.getTranslationX();
                            top += cur.getTop() - cur.getScrollY() + cur.getTranslationY();
                            Object p = cur.getParent();
                            cur = (p instanceof View) ? (View) p : null;
                        }
                        if (cur != this) continue;
                        float a = row.getAlpha();
                        if (a <= 0.01f) continue;
                        mCardPaint.setAlpha(a >= 0.99f ? 255 : Math.round(clamp01(a) * 255f));
                        mCardRect.set(left + mInsetH, top + mInsetV,
                                left + row.getWidth() - mInsetH, top + row.getHeight() - mInsetV);
                        canvas.drawRoundRect(mCardRect, mRadius, mRadius, mCardPaint);
                    }
                    if (saved >= 0) canvas.restoreToCount(saved);
                }
            }
            super.dispatchDraw(canvas);
            canvas.restoreToCount(hostSaved);
        }
    }

    private int resId(String name, String type) {
        return mCtx.getResources().getIdentifier(name, type, mCtx.getPackageName());
    }
}
