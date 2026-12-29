package com.tassve.clock;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Full-screen Google Pixel Material 3 Alarm Ringing Activity.
 * Wakes screen, displays above Keyguard, pulses accent halo, loops STREAM_ALARM,
 * and offers chunky M3 Expressive Snooze (+10 min) & Stop pill controls.
 */
public final class AlarmAlertActivity extends Activity {
    private static final int WINDOW = 0xFF121116;
    private static final int PILL = 0xFF2B2933;
    private static final int PILL_PRS = 0xFF3E3A4B;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int STOP_RED = 0xFFEA4335;
    private static final int STOP_RED_PRS = 0xFFC5221F;

    private int mAlarmId = 0;
    private String mLabel = "Alarm";
    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private final Handler mHandler = new Handler();
    private TextView mClockView;
    private TextView mDateView;
    private View mHalo;
    private ObjectAnimator mPulse;
    private boolean mReg = false;

    private final BroadcastReceiver mCloseRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { finish(); }
    };

    private final Runnable mTick = new Runnable() {
        @Override public void run() {
            updateClockText();
            mHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        AlarmWakeLock.acquireScreen(this);
        super.onCreate(savedInstanceState);

        readIntent(getIntent());
        loadAccent();
        AlarmKlaxon.start(this);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(16, 16, 16, 18);

        // Pulsing Pixel alarm halo + icon (78px wrap accommodates 62 * 1.24 = 76.9px pulse)
        FrameLayout badgeWrap = new FrameLayout(this);
        mHalo = new View(this);
        mHalo.setBackground(oval(mix(WINDOW, mAccent, 0.25f)));
        badgeWrap.addView(mHalo, new FrameLayout.LayoutParams(62, 62, Gravity.CENTER));
        FrameLayout core = new FrameLayout(this);
        core.setBackground(oval(mix(WINDOW, mAccent, 0.35f)));
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_alarm);
        ic.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
        core.addView(ic, new FrameLayout.LayoutParams(24, 24, Gravity.CENTER));
        badgeWrap.addView(core, new FrameLayout.LayoutParams(44, 44, Gravity.CENTER));
        root.addView(badgeWrap, new LinearLayout.LayoutParams(78, 78));

        // Big bold digital clock
        mClockView = new TextView(this);
        mClockView.setTypeface(bold);
        mClockView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 40f);
        mClockView.setTextColor(INK);
        mClockView.setIncludeFontPadding(false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = 8;
        root.addView(mClockView, clp);

        mDateView = new TextView(this);
        mDateView.setTypeface(norm);
        mDateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        mDateView.setTextColor(INK2);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = 3;
        root.addView(mDateView, dlp);

        TextView lblView = new TextView(this);
        lblView.setText(mLabel);
        lblView.setTypeface(bold);
        lblView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        lblView.setTextColor(mAccent);
        lblView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = 8;
        root.addView(lblView, llp);

        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        // Pixel M3 Expressive stacked wide pill buttons: Snooze (+10m) & Stop (pure-Canvas pills)
        M3PillView snoozeBtn = new M3PillView(this, "Snooze  \u00b7  10m", 12f, bold, INK, PILL, PILL_PRS, 19f);
        snoozeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doSnooze(); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 38);
        slp.bottomMargin = 8;
        root.addView(snoozeBtn, slp);

        M3PillView stopBtn = new M3PillView(this, "Stop", 13f, bold, 0xFFFFFFFF, STOP_RED, STOP_RED_PRS, 20f);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doStop(); }
        });
        root.addView(stopBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 40));

        setContentView(root);
        updateClockText();
        startPulse();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        AlarmWakeLock.acquireScreen(this);
        setIntent(intent);
        readIntent(intent);
        AlarmKlaxon.start(this);
        updateClockText();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) {
            registerReceiver(mCloseRx, new IntentFilter(AlarmReceiver.ACTION_CLOSE_ALERT));
            mReg = true;
        }
        mHandler.post(mTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mTick);
        if (mReg) {
            try { unregisterReceiver(mCloseRx); } catch (IllegalArgumentException ignored) {}
            mReg = false;
        }
    }

    @Override
    protected void onDestroy() {
        if (mPulse != null) { mPulse.cancel(); mPulse = null; }
        AlarmWakeLock.release();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Ignore accidental Back press while alarm is ringing (must tap Snooze or Stop)
    }

    private void readIntent(Intent i) {
        if (i == null) return;
        mAlarmId = i.getIntExtra(AlarmStore.EXTRA_ALARM_ID, 0);
        String l = i.getStringExtra(AlarmStore.EXTRA_ALARM_LABEL);
        if (l != null && l.trim().length() > 0) mLabel = l.trim();
    }

    private void doSnooze() {
        AlarmKlaxon.stop();
        AlarmWakeLock.release();
        cancelNotif();
        AlarmReceiver.scheduleSnooze(this, mAlarmId, mLabel);
        finish();
    }

    private void doStop() {
        AlarmKlaxon.stop();
        AlarmWakeLock.release();
        cancelNotif();
        finish();
    }

    private void cancelNotif() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(AlarmReceiver.NOTIF_BASE + mAlarmId);
    }

    private void updateClockText() {
        Date now = new Date();
        boolean is24 = DateFormat.is24HourFormat(this);
        mClockView.setText(new SimpleDateFormat(is24 ? "HH:mm" : "h:mm", Locale.US).format(now));
        mDateView.setText(new SimpleDateFormat(is24 ? "EEEE, MMM d" : "a  \u00b7  EEEE, MMM d", Locale.US).format(now));
    }

    private void startPulse() {
        mPulse = ObjectAnimator.ofPropertyValuesHolder(mHalo,
                PropertyValuesHolder.ofFloat("scaleX", 0.92f, 1.24f),
                PropertyValuesHolder.ofFloat("scaleY", 0.92f, 1.24f),
                PropertyValuesHolder.ofFloat("alpha", 0.85f, 0.20f));
        mPulse.setDuration(900L);
        mPulse.setRepeatCount(ValueAnimator.INFINITE);
        mPulse.setRepeatMode(ValueAnimator.REVERSE);
        mPulse.setInterpolator(new DecelerateInterpolator(1.4f));
        mPulse.start();
    }

    private void loadAccent() {
        ContentResolver cr = getContentResolver();
        try {
            String a = Settings.System.getString(cr, "tassve_accent_color");
            if (a != null && a.length() > 0) mAccent = Color.parseColor(a.trim());
        } catch (Throwable ignored) {}
        try {
            String o = Settings.System.getString(cr, "tassve_accent_on_color");
            if (o != null && o.length() > 0) mAccentOn = Color.parseColor(o.trim());
        } catch (Throwable ignored) {}
    }

    private static GradientDrawable oval(int col) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(col);
        return g;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }
}
