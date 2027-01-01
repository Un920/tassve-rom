package com.android.keyguard.tassve;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Remastered Pixel Material 3 Lockscreen Cover (shared by Swipe & secure two-stage bouncers).
 * Pure API 19 Java, zero AndroidX, ARMv6-safe, 240x320 LDPI.
 * - Live wallpaper shines through (background transparent; optional host tint via ViewManagerHost$1).
 * - Clock styles: stacked (two-tone accent hour + white minute), bold, minimal.
 * - Shows date, optional owner info, battery/charging caption, frosted padlock badge, and swipe-up cue.
 */
public final class PixelLockOverlay extends FrameLayout {
    static final String KEY_CLOCK_STYLE = "tassve_lock_clock_style";
    static final String KEY_LOCK_TINT = "tassve_lock_tint";
    static final String KEY_OWNER_INFO = "tassve_lock_owner_info";
    static final String KEY_ACCENT = "tassve_accent_color";
    static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";

    private static volatile int sLockTintPct = -1;

    interface CoverCallback {
        void onDragProgress(float progress);
        void onSwipeOpen();
        void onDragCancel();
        void onUserActivity();
        void onThemeUpdated();
    }

    public static void drawHostBackgroundTint(View host, Canvas canvas) {
        if (canvas == null) return;
        if (sLockTintPct < 0 && host != null) {
            try {
                int v = Settings.System.getInt(host.getContext().getContentResolver(), KEY_LOCK_TINT, 0);
                if (v < 0) v = 0;
                if (v > 85) v = 85;
                sLockTintPct = v;
            } catch (Throwable ignored) {
                sLockTintPct = 0;
            }
        }
        int pct = sLockTintPct;
        if (pct > 0) {
            int alpha = Math.round((pct / 100f) * 255f);
            canvas.drawColor(Color.argb(alpha, 0, 0, 0), PorterDuff.Mode.SRC);
        }
    }

    static void setHostTintPct(View host, int pct) {
        int clamped = Math.max(0, Math.min(85, pct));
        sLockTintPct = clamped;
        if (host != null) {
            View root = host.getRootView();
            if (root != null) root.invalidate();
        }
    }

    static float readAnimScale(Context ctx) {
        try {
            return Math.max(0f, Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f));
        } catch (Throwable ignored) {
            return 1f;
        }
    }

    static long animMs(Context ctx, long baseMs) {
        float s = readAnimScale(ctx);
        if (s <= 0.01f) return 0L;
        return Math.max(1L, Math.round(baseMs * Math.min(2f, s)));
    }

    static int readColor(Context c, String key, int def) {
        try {
            String s = Settings.System.getString(c.getContentResolver(), key);
            if (s != null && s.trim().length() > 0) {
                s = s.trim();
                return Color.parseColor(s.startsWith("#") ? s : ("#" + s));
            }
        } catch (Throwable ignored) {}
        return def;
    }

    public static void attach(ViewGroup selectorView) {
        if (selectorView == null) return;
        if (selectorView.findViewWithTag("mp_pixel_lock") != null) return;
        Context ctx = selectorView.getContext();

        // Hide legacy KitKat children (GlowPad ring, "Android" CarrierText, EmergencyButton, static XML clocks)
        hideChildren(selectorView);

        PixelLockOverlay overlay = new PixelLockOverlay(ctx, selectorView, null);
        overlay.setTag("mp_pixel_lock");
        selectorView.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private static void hideChildren(ViewGroup vg) {
        if (vg == null) return;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (!"mp_pixel_lock".equals(child.getTag())) {
                child.setVisibility(View.GONE);
                child.setAlpha(0f);
            }
        }
    }

    static PixelLockOverlay createCover(Context ctx, CoverCallback cb) {
        return new PixelLockOverlay(ctx, null, cb);
    }

    private final View mHost;
    private final CoverCallback mCoverCb;
    private final int mTouchSlop;

    private final LinearLayout mStackedBox;
    private final TextView mStackedHour;
    private final TextView mStackedMin;
    private final TextView mBoldClock;
    private final TextView mDateView;
    private final TextView mOwnerView;
    private final TextView mStatusView;
    private final LinearLayout mBottomCue;
    private final FrameLayout mLockBadge;
    private final ImageView mLockIcon;

    private int mAccent = 0xFFD0BCFF;
    private String mClockStyle = "stacked";
    private int mTintPct = 0;
    private String mOwnerText = "";
    private int mBatteryPct = -1;
    private boolean mCharging = false;

    private float mDownY = 0f;
    private boolean mDragging = false;
    private boolean mRegistered = false;
    private boolean mUnlocking = false;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String a = intent.getAction();
            if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
                updateBattery(intent);
            } else if (ACTION_THEME.equals(a)) {
                applySettings();
                if (mCoverCb != null) mCoverCb.onThemeUpdated();
            }
            refreshText();
        }
    };

    private PixelLockOverlay(Context context, View host, CoverCallback coverCb) {
        super(context);
        mHost = host;
        mCoverCb = coverCb;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setBackgroundColor(0);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);

        // Top Pixel clock stack (sized cleanly for 240x320 LDPI)
        LinearLayout topCol = new LinearLayout(context);
        topCol.setOrientation(LinearLayout.VERTICAL);
        topCol.setGravity(Gravity.CENTER_HORIZONTAL);
        topCol.setPadding(12, 44, 12, 8);

        // Style 1: Stacked two-tone Pixel clock
        mStackedBox = new LinearLayout(context);
        mStackedBox.setOrientation(LinearLayout.VERTICAL);
        mStackedBox.setGravity(Gravity.CENTER_HORIZONTAL);

        mStackedHour = new TextView(context);
        mStackedHour.setTypeface(bold);
        mStackedHour.setTextSize(TypedValue.COMPLEX_UNIT_PX, 50f);
        mStackedHour.setIncludeFontPadding(false);
        mStackedHour.setShadowLayer(6f, 0f, 2f, 0x77000000);
        mStackedHour.setGravity(Gravity.CENTER);
        mStackedBox.addView(mStackedHour);

        mStackedMin = new TextView(context);
        mStackedMin.setTypeface(bold);
        mStackedMin.setTextSize(TypedValue.COMPLEX_UNIT_PX, 50f);
        mStackedMin.setTextColor(0xFFF4EFF4);
        mStackedMin.setIncludeFontPadding(false);
        mStackedMin.setShadowLayer(6f, 0f, 2f, 0x77000000);
        mStackedMin.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams minLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        minLp.topMargin = -8;
        mStackedBox.addView(mStackedMin, minLp);
        topCol.addView(mStackedBox);

        // Style 2/3: Bold horizontal / Minimal clock
        mBoldClock = new TextView(context);
        mBoldClock.setTypeface(bold);
        mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 42f);
        mBoldClock.setTextColor(0xFFF4EFF4);
        mBoldClock.setIncludeFontPadding(false);
        mBoldClock.setShadowLayer(6f, 0f, 2f, 0x77000000);
        mBoldClock.setGravity(Gravity.CENTER);
        topCol.addView(mBoldClock);

        // Date
        mDateView = new TextView(context);
        mDateView.setTypeface(med);
        mDateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        mDateView.setTextColor(0xFFF4EFF4);
        mDateView.setShadowLayer(4f, 0f, 1f, 0x88000000);
        mDateView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dateLp.topMargin = 6;
        topCol.addView(mDateView, dateLp);

        // Optional owner info
        mOwnerView = new TextView(context);
        mOwnerView.setTypeface(normal);
        mOwnerView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        mOwnerView.setTextColor(0xE6EAE4F2);
        mOwnerView.setShadowLayer(4f, 0f, 1f, 0x88000000);
        mOwnerView.setGravity(Gravity.CENTER);
        mOwnerView.setMaxLines(2);
        LinearLayout.LayoutParams ownLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ownLp.topMargin = 3;
        topCol.addView(mOwnerView, ownLp);

        // Battery / Charging status
        mStatusView = new TextView(context);
        mStatusView.setTypeface(normal);
        mStatusView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        mStatusView.setTextColor(0xCCDCD6E6);
        mStatusView.setShadowLayer(4f, 0f, 1f, 0x88000000);
        mStatusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = 3;
        topCol.addView(mStatusView, stLp);

        addView(topCol, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // Frosted circular padlock badge + "Swipe up to unlock" cue
        mBottomCue = new LinearLayout(context);
        mBottomCue.setOrientation(LinearLayout.VERTICAL);
        mBottomCue.setGravity(Gravity.CENTER_HORIZONTAL);
        mBottomCue.setPadding(0, 0, 0, 16);

        mLockBadge = new FrameLayout(context);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(0x48000000);
        badgeBg.setStroke(1, 0x3AFFFFFF);
        mLockBadge.setBackground(badgeBg);
        mLockBadge.setClickable(true);

        mLockIcon = new ImageView(context);
        mLockIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int lockRes = context.getResources().getIdentifier("mp_kg_lock", "drawable", context.getPackageName());
        if (lockRes != 0) mLockIcon.setImageResource(lockRes);
        mLockIcon.setColorFilter(0xFFF4EFF4, PorterDuff.Mode.SRC_IN);
        mLockBadge.addView(mLockIcon, new LayoutParams(15, 15, Gravity.CENTER));
        mLockBadge.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                triggerOpen();
            }
        });
        mBottomCue.addView(mLockBadge, new LinearLayout.LayoutParams(30, 30));

        TextView cue = new TextView(context);
        cue.setText("Swipe up to unlock");
        cue.setTypeface(med);
        cue.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        cue.setTextColor(0xDDF4EFF4);
        cue.setShadowLayer(4f, 0f, 1f, 0x88000000);
        LinearLayout.LayoutParams cueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cueLp.topMargin = 5;
        mBottomCue.addView(cue, cueLp);

        addView(mBottomCue, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        applySettings();
        refreshText();
    }

    void refreshLive() {
        applySettings();
        refreshText();
    }

    private void triggerOpen() {
        if (mCoverCb != null) {
            mCoverCb.onUserActivity();
            mCoverCb.onSwipeOpen();
        } else {
            swipeUnlockWithAnim();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!mRegistered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            f.addAction(Intent.ACTION_DATE_CHANGED);
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(ACTION_THEME);
            Intent sticky = getContext().registerReceiver(mReceiver, f);
            if (sticky != null) updateBattery(sticky);
            mRegistered = true;
        }
        mUnlocking = false;
        if (mHost instanceof ViewGroup) hideChildren((ViewGroup) mHost);
        applySettings();
        refreshText();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mRegistered) {
            try {
                getContext().unregisterReceiver(mReceiver);
            } catch (Throwable ignored) {}
            mRegistered = false;
        }
        super.onDetachedFromWindow();
    }

    private void applySettings() {
        ContentResolver cr = getContext().getContentResolver();
        mAccent = readColor(getContext(), KEY_ACCENT, 0xFFD0BCFF);
        try {
            String cs = Settings.System.getString(cr, KEY_CLOCK_STYLE);
            mClockStyle = (cs != null && cs.trim().length() > 0) ? cs.trim().toLowerCase(Locale.US) : "stacked";
        } catch (Throwable ignored) {
            mClockStyle = "stacked";
        }
        try {
            mTintPct = Settings.System.getInt(cr, KEY_LOCK_TINT, 0);
            if (mTintPct < 0) mTintPct = 0;
            if (mTintPct > 85) mTintPct = 85;
        } catch (Throwable ignored) {
            mTintPct = 0;
        }
        try {
            String own = Settings.System.getString(cr, KEY_OWNER_INFO);
            mOwnerText = own != null ? own.trim() : "";
        } catch (Throwable ignored) {
            mOwnerText = "";
        }

        setHostTintPct(this, mTintPct);
        setBackgroundColor(0);

        mStackedHour.setTextColor(mAccent);
        if ("bold".equals(mClockStyle)) {
            mStackedBox.setVisibility(View.GONE);
            mBoldClock.setVisibility(View.VISIBLE);
            mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 42f);
        } else if ("minimal".equals(mClockStyle)) {
            mStackedBox.setVisibility(View.GONE);
            mBoldClock.setVisibility(View.VISIBLE);
            mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 30f);
        } else {
            mStackedBox.setVisibility(View.VISIBLE);
            mBoldClock.setVisibility(View.GONE);
        }
    }

    private void updateBattery(Intent intent) {
        int lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (lvl >= 0 && scale > 0) mBatteryPct = Math.round(lvl * 100f / scale);
        mCharging = (st == BatteryManager.BATTERY_STATUS_CHARGING
                || st == BatteryManager.BATTERY_STATUS_FULL);
    }

    private void refreshText() {
        Date now = new Date();
        boolean is24 = DateFormat.is24HourFormat(getContext());
        mStackedHour.setText(new SimpleDateFormat(is24 ? "HH" : "hh", Locale.US).format(now));
        mStackedMin.setText(new SimpleDateFormat("mm", Locale.US).format(now));
        mBoldClock.setText(new SimpleDateFormat(is24 ? "HH:mm" : "h:mm", Locale.US).format(now));
        mDateView.setText(new SimpleDateFormat("EEE, MMM d", Locale.US).format(now));

        if (mOwnerText.length() > 0) {
            mOwnerView.setText(mOwnerText);
            mOwnerView.setVisibility(View.VISIBLE);
        } else {
            mOwnerView.setVisibility(View.GONE);
        }

        if (mBatteryPct >= 0) {
            mStatusView.setText(mCharging ? ("Charging \u00B7 " + mBatteryPct + "%") : (mBatteryPct + "%"));
            mStatusView.setVisibility(View.VISIBLE);
        } else {
            mStatusView.setVisibility(View.GONE);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (mUnlocking) return true;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            mDownY = ev.getRawY();
            mDragging = false;
            return false;
        } else if (act == MotionEvent.ACTION_MOVE) {
            float dy = ev.getRawY() - mDownY;
            if (dy < -mTouchSlop) {
                mDragging = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mUnlocking) return true;
        int act = ev.getActionMasked();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
                mDownY = ev.getRawY();
                mDragging = false;
                if (mCoverCb != null) mCoverCb.onUserActivity();
                else notifyUserActivity();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dy = ev.getRawY() - mDownY;
                if (dy < -mTouchSlop || mDragging) {
                    mDragging = true;
                    float frac = Math.max(0f, Math.min(1f, (-dy) / 115f));
                    if (mCoverCb != null) {
                        mCoverCb.onDragProgress(frac);
                    } else {
                        setTranslationY(Math.min(0f, dy) * 0.45f);
                        setAlpha(1f - frac * 0.65f);
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float totalUp = mDownY - ev.getRawY();
                if (mCoverCb != null) {
                    if (act == MotionEvent.ACTION_UP && mDragging && totalUp > 42f) {
                        mCoverCb.onSwipeOpen();
                    } else if (mDragging) {
                        mCoverCb.onDragCancel();
                    }
                } else {
                    if (act == MotionEvent.ACTION_UP && mDragging && totalUp > 42f) {
                        swipeUnlockWithAnim();
                    } else {
                        long dur = animMs(getContext(), 180L);
                        animate().translationY(0f).alpha(1f).setDuration(dur)
                                .setInterpolator(new DecelerateInterpolator(2f)).start();
                    }
                }
                mDragging = false;
                return true;
        }
        return true;
    }

    private void swipeUnlockWithAnim() {
        if (mUnlocking) return;
        mUnlocking = true;
        long dur = animMs(getContext(), 150L);
        if (dur <= 0L) {
            unlockLegacy();
            return;
        }
        animate().translationY(-56f).alpha(0f).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(2f))
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        unlockLegacy();
                    }
                }).start();
    }

    private void unlockLegacy() {
        if (mHost == null) return;
        try {
            Field cbField = mHost.getClass().getDeclaredField("mCallback");
            cbField.setAccessible(true);
            Object cb = cbField.get(mHost);
            if (cb != null) {
                Method dismiss = cb.getClass().getMethod("dismiss", boolean.class);
                dismiss.invoke(cb, Boolean.FALSE);
            }
        } catch (Throwable ignored) {}
    }

    private void notifyUserActivity() {
        if (mHost == null) return;
        try {
            Field cbField = mHost.getClass().getDeclaredField("mCallback");
            cbField.setAccessible(true);
            Object cb = cbField.get(mHost);
            if (cb != null) {
                Method ua = cb.getClass().getMethod("userActivity", long.class);
                ua.invoke(cb, 0L);
            }
        } catch (Throwable ignored) {}
    }
}
