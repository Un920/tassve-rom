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
import android.os.BatteryManager;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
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
 * Milestone 4.6A Full Pixel Lockscreen Overlay (#3, #25):
 *  - Removes legacy "Android" carrier text completely
 *  - Removes KitKat GlowPad ring handle
 *  - Plus Jakarta Sans across ALL lockscreen texts (zero thin fallback)
 *  - Swipe-up-ANYWHERE-to-unlock with smooth 1:1 vertical drag & fade
 *  - Customizable clock style (tassve_lock_clock_style: stacked | bold | minimal)
 *  - Customizable wallpaper tint/scrim (tassve_lock_tint: 0..100, default 0 = NO dim!)
 *  - Live reactive to com.tassve.ACTION_THEME_CHANGED
 */
public final class PixelLockOverlay extends FrameLayout {
    private static final String KEY_CLOCK_STYLE = "tassve_lock_clock_style";
    private static final String KEY_LOCK_TINT = "tassve_lock_tint";
    private static final String KEY_ACCENT = "tassve_accent_color";
    private static volatile int sLockTintPct = -1;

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

    private final View mHost;
    private final float mDensity;
    private final int mTouchSlop;

    private final LinearLayout mStackedBox;
    private final TextView mStackedHour;
    private final TextView mStackedMin;
    private final TextView mBoldClock;
    private final TextView mDateView;
    private final TextView mStatusView;
    private final LinearLayout mBottomCue;
    private final ImageView mLockIcon;

    private int mAccent = 0xFFD0BCFF;
    private String mClockStyle = "stacked";
    private int mTintPct = 0; // 0 = completely clear wallpaper!
    private int mBatteryPct = -1;
    private boolean mCharging = false;

    private float mDownY = 0f;
    private boolean mDragging = false;
    private boolean mRegistered = false;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String a = intent.getAction();
            if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
                updateBattery(intent);
            } else if ("com.tassve.ACTION_THEME_CHANGED".equals(a)) {
                applySettings();
            }
            refreshText();
        }
    };

    public static void attach(ViewGroup selectorView) {
        if (selectorView == null) return;
        if (selectorView.findViewWithTag("mp_pixel_lock") != null) return;
        Context ctx = selectorView.getContext();

        // Hide all legacy children (GlowPad ring, "Android" CarrierText, static XML clocks)
        for (int i = 0; i < selectorView.getChildCount(); i++) {
            View child = selectorView.getChildAt(i);
            child.setVisibility(View.GONE);
        }

        PixelLockOverlay overlay = new PixelLockOverlay(ctx, selectorView);
        overlay.setTag("mp_pixel_lock");
        selectorView.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private PixelLockOverlay(Context context, View host) {
        super(context);
        mHost = host;
        mDensity = Math.max(0.75f, context.getResources().getDisplayMetrics().density);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);

        // Top / Center clock stack
        LinearLayout topCol = new LinearLayout(context);
        topCol.setOrientation(LinearLayout.VERTICAL);
        topCol.setGravity(Gravity.CENTER_HORIZONTAL);
        topCol.setPadding(dp(16), dp(52), dp(16), dp(12));

        // Style 1: Stacked Two-Tone Pixel Clock
        mStackedBox = new LinearLayout(context);
        mStackedBox.setOrientation(LinearLayout.VERTICAL);
        mStackedBox.setGravity(Gravity.CENTER_HORIZONTAL);

        mStackedHour = new TextView(context);
        mStackedHour.setTypeface(bold);
        mStackedHour.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(66));
        mStackedHour.setIncludeFontPadding(false);
        mStackedHour.setShadowLayer(6f, 0f, 2f, 0x77000000);
        mStackedHour.setGravity(Gravity.CENTER);
        mStackedBox.addView(mStackedHour);

        mStackedMin = new TextView(context);
        mStackedMin.setTypeface(bold);
        mStackedMin.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(66));
        mStackedMin.setTextColor(0xFFF4EFF4);
        mStackedMin.setIncludeFontPadding(false);
        mStackedMin.setShadowLayer(6f, 0f, 2f, 0x77000000);
        mStackedMin.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams minLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        minLp.topMargin = -dp(10);
        mStackedBox.addView(mStackedMin, minLp);
        topCol.addView(mStackedBox);

        // Style 2/3: Bold Horizontal / Minimal Clock
        mBoldClock = new TextView(context);
        mBoldClock.setTypeface(bold);
        mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(54));
        mBoldClock.setTextColor(0xFFF4EFF4);
        mBoldClock.setIncludeFontPadding(false);
        mBoldClock.setShadowLayer(6f, 0f, 2f, 0x77000000);
        mBoldClock.setGravity(Gravity.CENTER);
        topCol.addView(mBoldClock);

        // Date
        mDateView = new TextView(context);
        mDateView.setTypeface(bold);
        mDateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(14));
        mDateView.setTextColor(0xFFF4EFF4);
        mDateView.setShadowLayer(4f, 0f, 1f, 0x88000000);
        mDateView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dateLp.topMargin = dp(8);
        topCol.addView(mDateView, dateLp);

        // Battery / Charging status (NO "Android" carrier text!)
        mStatusView = new TextView(context);
        mStatusView.setTypeface(normal);
        mStatusView.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12));
        mStatusView.setTextColor(0xFFDCD6E6);
        mStatusView.setShadowLayer(4f, 0f, 1f, 0x88000000);
        mStatusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(4);
        topCol.addView(mStatusView, stLp);

        addView(topCol, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // Minimalist bottom lock icon + "Swipe up to unlock" cue
        mBottomCue = new LinearLayout(context);
        mBottomCue.setOrientation(LinearLayout.VERTICAL);
        mBottomCue.setGravity(Gravity.CENTER_HORIZONTAL);
        mBottomCue.setPadding(0, 0, 0, dp(22));

        mLockIcon = new ImageView(context);
        mLockIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int lockRes = context.getResources().getIdentifier("mp_kg_lock", "drawable", context.getPackageName());
        if (lockRes != 0) mLockIcon.setImageResource(lockRes);
        mLockIcon.setColorFilter(0xFFF4EFF4, PorterDuff.Mode.SRC_IN);
        mBottomCue.addView(mLockIcon, new LinearLayout.LayoutParams(dp(22), dp(22)));

        TextView cue = new TextView(context);
        cue.setText("Swipe up to unlock");
        cue.setTypeface(normal);
        cue.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11));
        cue.setTextColor(0xCCF4EFF4);
        cue.setShadowLayer(4f, 0f, 1f, 0x88000000);
        LinearLayout.LayoutParams cueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cueLp.topMargin = dp(6);
        mBottomCue.addView(cue, cueLp);

        addView(mBottomCue, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        applySettings();
        refreshText();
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
            f.addAction("com.tassve.ACTION_THEME_CHANGED");
            Intent sticky = getContext().registerReceiver(mReceiver, f);
            if (sticky != null) updateBattery(sticky);
            mRegistered = true;
        }
        applySettings();
        refreshText();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mRegistered) {
            try {
                getContext().unregisterReceiver(mReceiver);
            } catch (Throwable ignored) {
            }
            mRegistered = false;
        }
        super.onDetachedFromWindow();
    }

    private void applySettings() {
        ContentResolver cr = getContext().getContentResolver();
        try {
            String acc = Settings.System.getString(cr, KEY_ACCENT);
            if (acc != null && acc.trim().length() > 0) {
                acc = acc.trim();
                mAccent = Color.parseColor(acc.startsWith("#") ? acc : "#" + acc);
            }
        } catch (Throwable ignored) {
        }
        try {
            String cs = Settings.System.getString(cr, KEY_CLOCK_STYLE);
            if (cs != null && cs.trim().length() > 0) mClockStyle = cs.trim().toLowerCase();
            else mClockStyle = "stacked";
        } catch (Throwable ignored) {
        }
        try {
            mTintPct = Settings.System.getInt(cr, KEY_LOCK_TINT, 0);
            if (mTintPct < 0) mTintPct = 0;
            if (mTintPct > 85) mTintPct = 85;
        } catch (Throwable ignored) {
            mTintPct = 0;
        }

        // Full-screen wallpaper dark tint is drawn on ViewManagerHost behind status bar (0 = clear!)
        sLockTintPct = mTintPct;
        setBackgroundColor(0);
        View root = getRootView();
        if (root != null) root.invalidate();

        mStackedHour.setTextColor(mAccent);
        if ("bold".equals(mClockStyle)) {
            mStackedBox.setVisibility(View.GONE);
            mBoldClock.setVisibility(View.VISIBLE);
            mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(54));
        } else if ("minimal".equals(mClockStyle)) {
            mStackedBox.setVisibility(View.GONE);
            mBoldClock.setVisibility(View.VISIBLE);
            mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(38));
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

        if (mBatteryPct >= 0) {
            mStatusView.setText(mCharging ? ("Charging, " + mBatteryPct + "%") : (mBatteryPct + "%"));
            mStatusView.setVisibility(View.VISIBLE);
        } else {
            mStatusView.setVisibility(View.GONE);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int act = ev.getActionMasked();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
                mDownY = ev.getRawY();
                mDragging = false;
                notifyUserActivity();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dy = ev.getRawY() - mDownY;
                if (dy < -mTouchSlop) {
                    mDragging = true;
                    float frac = Math.min(1f, (-dy) / dp(140));
                    setTranslationY(dy * 0.45f);
                    setAlpha(1f - frac * 0.65f);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float totalUp = mDownY - ev.getRawY();
                if (mDragging && totalUp > dp(52)) {
                    unlock();
                } else {
                    animate().translationY(0f).alpha(1f).setDuration(180).start();
                }
                mDragging = false;
                return true;
        }
        return true;
    }

    private void unlock() {
        try {
            Field cbField = mHost.getClass().getDeclaredField("mCallback");
            cbField.setAccessible(true);
            Object cb = cbField.get(mHost);
            if (cb != null) {
                Method dismiss = cb.getClass().getMethod("dismiss", boolean.class);
                dismiss.invoke(cb, Boolean.FALSE);
            }
        } catch (Throwable ignored) {
        }
    }

    private void notifyUserActivity() {
        try {
            Field cbField = mHost.getClass().getDeclaredField("mCallback");
            cbField.setAccessible(true);
            Object cb = cbField.get(mHost);
            if (cb != null) {
                Method ua = cb.getClass().getMethod("userActivity", long.class);
                ua.invoke(cb, 0L);
            }
        } catch (Throwable ignored) {
        }
    }

    private int dp(float v) {
        return Math.max(1, Math.round(v * mDensity));
    }

    private int dpf(float v) {
        return Math.round(v * mDensity);
    }
}
