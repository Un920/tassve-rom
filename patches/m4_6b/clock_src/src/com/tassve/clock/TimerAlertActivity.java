package com.tassve.clock;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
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

/**
 * Full-screen Google Pixel Material 3 Timer Expired Screen.
 * Shows live negative overtime counter (-00:05), pulsing coral halo,
 * looping alarm sound/vibration, +1:00 pill, and red Stop pill.
 */
public final class TimerAlertActivity extends Activity {
    private static final int WINDOW = 0xFF121116;
    private static final int PILL = 0xFF2B2933;
    private static final int PILL_PRS = 0xFF3E3A4B;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int CORAL = 0xFFF28B82;
    private static final int STOP_RED = 0xFFEA4335;
    private static final int STOP_RED_PRS = 0xFFC5221F;

    private final Handler mHandler = new Handler();
    private TextView mOvertimeView;
    private View mHalo;
    private ObjectAnimator mPulse;
    private boolean mReg = false;

    private final BroadcastReceiver mCloseRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { finish(); }
    };

    private final Runnable mTick = new Runnable() {
        @Override public void run() {
            TimerStore.State s = TimerStore.load(TimerAlertActivity.this);
            long delta = Math.min(0L, s.currentDeltaMs());
            mOvertimeView.setText(TimerStore.formatDuration(delta));
            mHandler.postDelayed(this, 250L);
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

        AlarmKlaxon.start(this);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(16, 24, 16, 20);

        FrameLayout badgeWrap = new FrameLayout(this);
        mHalo = new View(this);
        mHalo.setBackground(oval(mix(WINDOW, STOP_RED, 0.30f)));
        badgeWrap.addView(mHalo, new FrameLayout.LayoutParams(62, 62, Gravity.CENTER));
        FrameLayout core = new FrameLayout(this);
        core.setBackground(oval(mix(WINDOW, STOP_RED, 0.42f)));
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_timer);
        ic.setColorFilter(CORAL, PorterDuff.Mode.SRC_IN);
        core.addView(ic, new FrameLayout.LayoutParams(24, 24, Gravity.CENTER));
        badgeWrap.addView(core, new FrameLayout.LayoutParams(44, 44, Gravity.CENTER));
        root.addView(badgeWrap, new LinearLayout.LayoutParams(78, 78));

        TextView title = new TextView(this);
        title.setText("Timer finished");
        title.setTypeface(norm);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f);
        title.setTextColor(INK2);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = 12;
        root.addView(title, tlp);

        mOvertimeView = new TextView(this);
        mOvertimeView.setTypeface(bold);
        mOvertimeView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 40f);
        mOvertimeView.setTextColor(CORAL);
        mOvertimeView.setIncludeFontPadding(false);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.topMargin = 8;
        root.addView(mOvertimeView, olp);

        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        M3PillView plusBtn = new M3PillView(this, "+1:00", 13f, bold, INK, PILL, PILL_PRS, 20f);
        plusBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AlarmWakeLock.release();
                TimerStore.plusOneMinute(TimerAlertActivity.this);
                finish();
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 40);
        plp.bottomMargin = 10;
        root.addView(plusBtn, plp);

        M3PillView stopBtn = new M3PillView(this, "Stop", 13.5f, bold, 0xFFFFFFFF, STOP_RED, STOP_RED_PRS, 22f);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AlarmWakeLock.release();
                TimerStore.clear(TimerAlertActivity.this);
                finish();
            }
        });
        root.addView(stopBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 44));

        setContentView(root);
        startPulse();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        AlarmWakeLock.acquireScreen(this);
        AlarmKlaxon.start(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) {
            registerReceiver(mCloseRx, new IntentFilter(TimerStore.ACTION_CLOSE_TIMER_ALERT));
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
        // Must tap +1:00 or Stop
    }

    private void startPulse() {
        mPulse = ObjectAnimator.ofPropertyValuesHolder(mHalo,
                PropertyValuesHolder.ofFloat("scaleX", 0.92f, 1.24f),
                PropertyValuesHolder.ofFloat("scaleY", 0.92f, 1.24f),
                PropertyValuesHolder.ofFloat("alpha", 0.85f, 0.20f));
        mPulse.setDuration(750L);
        mPulse.setRepeatCount(ValueAnimator.INFINITE);
        mPulse.setRepeatMode(ValueAnimator.REVERSE);
        mPulse.setInterpolator(new DecelerateInterpolator(1.4f));
        mPulse.start();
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
