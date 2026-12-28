package com.tassve.clock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Vibrator;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pixel M3 Clock (M4.6B):
 *  - Authentic M3 bottom nav bar with tonal pill active indicator across 4 tabs:
 *    Alarm | Clock | Timer | Stopwatch
 *  - Alarm: rounded cards, day-of-week circular pills, M3 pill switch, accent FAB (+)
 *  - Clock: crisp bold digital + analog face + date + next alarm badge
 *  - Timer: circular accent progress ring, +1:00 tonal pill, Play/Pause/Reset FABs
 *  - Stopwatch: circular progress ring, Start/Pause/Lap/Reset pills, lap list
 */
public final class ClockActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;

    private static final int TAB_ALARM = 0;
    private static final int TAB_CLOCK = 1;
    private static final int TAB_TIMER = 2;
    private static final int TAB_STOPWATCH = 3;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private int mTab = TAB_ALARM;

    private Typeface mBold;
    private Typeface mNorm;
    private final Handler mHandler = new Handler();

    private TextView mTitle;
    private ImageView mAddFab;
    private final FrameLayout[] mNavPill = new FrameLayout[4];
    private final ImageView[] mNavIcon = new ImageView[4];
    private final TextView[] mNavLbl = new TextView[4];
    private final View[] mPages = new View[4];

    // Alarm
    private LinearLayout mAlarmList;
    private TextView mAlarmEmpty;

    // Clock
    private AnalogClockView mAnalog;
    private TextView mDigitalClock;
    private TextView mDateView;
    private TextView mNextAlarmChip;

    // Timer
    private RingView mTimerRing;
    private TextView mTimerDigits;
    private ImageView mTimerPlayFab;
    private ImageView mTimerResetBtn;
    private TextView mPlusOnePill;
    private long mTimerTotalMs = 60000L;
    private long mTimerRemainMs = 60000L;
    private long mTimerEndRt = 0L;
    private boolean mTimerRun = false;

    // Stopwatch
    private RingView mSwRing;
    private TextView mSwDigits;
    private TextView mSwStartBtn;
    private TextView mSwLapBtn;
    private LinearLayout mLapList;
    private long mSwBaseRt = 0L;
    private long mSwAccumMs = 0L;
    private boolean mSwRun = false;
    private final List<Long> mLaps = new ArrayList<Long>();

    private boolean mVisible = false;
    private boolean mReg = false;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadTheme(i); applyTheme(); }
    };

    private final Runnable mClockTick = new Runnable() {
        @Override public void run() {
            if (!mVisible || mTab != TAB_CLOCK) return;
            updateClockTab();
            mHandler.postDelayed(this, 1000L);
        }
    };

    private final Runnable mTimerTick = new Runnable() {
        @Override public void run() {
            if (!mVisible || !mTimerRun) return;
            long rem = mTimerEndRt - SystemClock.elapsedRealtime();
            if (rem <= 0L) {
                mTimerRemainMs = 0L;
                mTimerRun = false;
                updateTimerUi();
                notifyTimerDone();
                return;
            }
            mTimerRemainMs = rem;
            updateTimerUi();
            mHandler.postDelayed(this, 200L);
        }
    };

    private final Runnable mSwTick = new Runnable() {
        @Override public void run() {
            if (!mVisible || !mSwRun) return;
            updateSwDigits();
            mHandler.postDelayed(this, 50L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        loadTheme(null);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(0, statusBarPx(), 0, 0);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(12, 5, 12, 4);
        mTitle = new TextView(this);
        mTitle.setTypeface(mBold);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f);
        mTitle.setTextColor(INK);
        header.addView(mTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 32));

        // Center frame with floating FAB overlay for Alarm tab
        FrameLayout body = new FrameLayout(this);
        mPages[TAB_ALARM] = buildAlarmPage();
        mPages[TAB_CLOCK] = buildClockPage();
        mPages[TAB_TIMER] = buildTimerPage();
        mPages[TAB_STOPWATCH] = buildStopwatchPage();
        for (View p : mPages) {
            body.addView(p, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        mAddFab = new ImageView(this);
        mAddFab.setImageResource(R.drawable.ic_add);
        mAddFab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mAddFab.setPadding(10, 10, 10, 10);
        mAddFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAlarmDialog(null); }
        });
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(38, 38, Gravity.BOTTOM | Gravity.RIGHT);
        fabLp.setMargins(0, 0, 12, 10);
        body.addView(mAddFab, fabLp);

        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // M3 Bottom Navigation Bar (4 tabs with tonal pill active indicator)
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(CARD);
        nav.setPadding(4, 5, 4, 5);
        String[] labels = { "Alarm", "Clock", "Timer", "Stop" };
        int[] icons = { R.drawable.ic_alarm, R.drawable.ic_clock, R.drawable.ic_timer, R.drawable.ic_stopwatch };
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(idx); }
            });
            FrameLayout pill = new FrameLayout(this);
            ImageView iv = new ImageView(this);
            iv.setImageResource(icons[i]);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            pill.addView(iv, new FrameLayout.LayoutParams(14, 14, Gravity.CENTER));
            tab.addView(pill, new LinearLayout.LayoutParams(40, 20));

            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTypeface(mBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            tv.setSingleLine(true);
            tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = 2;
            tab.addView(tv, tlp);

            mNavPill[i] = pill;
            mNavIcon[i] = iv;
            mNavLbl[i] = tv;
            nav.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        root.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 42));

        setContentView(root);
        handleIntent(getIntent());
        applyTheme();
        selectTab(mTab);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        selectTab(mTab);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String a = intent.getAction();
        if (AlarmClock.ACTION_SET_TIMER.equals(a) || "android.intent.action.SHOW_TIMERS".equals(a)) {
            mTab = TAB_TIMER;
            int len = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1);
            if (len > 0) { mTimerTotalMs = len * 1000L; mTimerRemainMs = mTimerTotalMs; mTimerRun = false; }
        } else if (AlarmClock.ACTION_SHOW_ALARMS.equals(a) || AlarmClock.ACTION_SET_ALARM.equals(a)) {
            mTab = TAB_ALARM;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        mVisible = true;
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        applyTheme();
        refreshAlarms();
        syncTickers();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mVisible = false;
        mHandler.removeCallbacks(mClockTick);
        mHandler.removeCallbacks(mTimerTick);
        mHandler.removeCallbacks(mSwTick);
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    private View buildAlarmPage() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(8, 2, 8, 56);
        mAlarmList = new LinearLayout(this);
        mAlarmList.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(mAlarmList);
        mAlarmEmpty = new TextView(this);
        mAlarmEmpty.setText("No alarms\nTap + to create one");
        mAlarmEmpty.setTypeface(mNorm);
        mAlarmEmpty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        mAlarmEmpty.setTextColor(HINT);
        mAlarmEmpty.setGravity(Gravity.CENTER);
        mAlarmEmpty.setPadding(10, 56, 10, 56);
        wrap.addView(mAlarmEmpty);
        sv.addView(wrap);
        return sv;
    }

    private View buildClockPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(12, 8, 12, 8);

        mAnalog = new AnalogClockView(this);
        page.addView(mAnalog, new LinearLayout.LayoutParams(98, 98));

        mDigitalClock = new TextView(this);
        mDigitalClock.setTypeface(mBold);
        mDigitalClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 34f);
        mDigitalClock.setTextColor(INK);
        mDigitalClock.setIncludeFontPadding(false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = 10;
        page.addView(mDigitalClock, dlp);

        mDateView = new TextView(this);
        mDateView.setTypeface(mNorm);
        mDateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        mDateView.setTextColor(INK2);
        LinearLayout.LayoutParams datLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        datLp.topMargin = 3;
        page.addView(mDateView, datLp);

        mNextAlarmChip = new TextView(this);
        mNextAlarmChip.setTypeface(mBold);
        mNextAlarmChip.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        mNextAlarmChip.setPadding(10, 4, 10, 4);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = 10;
        page.addView(mNextAlarmChip, nl);

        updateClockTab();
        return page;
    }

    private View buildTimerPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(10, 8, 10, 8);

        FrameLayout ringWrap = new FrameLayout(this);
        mTimerRing = new RingView(this);
        ringWrap.addView(mTimerRing, new FrameLayout.LayoutParams(128, 128, Gravity.CENTER));
        mTimerDigits = new TextView(this);
        mTimerDigits.setTypeface(mBold);
        mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        mTimerDigits.setTextColor(INK);
        mTimerDigits.setGravity(Gravity.CENTER);
        ringWrap.addView(mTimerDigits, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        page.addView(ringWrap, new LinearLayout.LayoutParams(130, 130));

        // +1:00 tonal pill + quick reset row
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 26);
        ml.topMargin = 8;
        ml.bottomMargin = 12;

        mPlusOnePill = makePill("+1:00", 11f, CARD, PILL, INK);
        mPlusOnePill.setPadding(14, 0, 14, 0);
        mPlusOnePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mTimerRemainMs += 60000L;
                mTimerTotalMs = Math.max(mTimerTotalMs + (mTimerRun ? 60000L : 0L), mTimerRemainMs);
                if (mTimerRun) mTimerEndRt += 60000L;
                updateTimerUi();
            }
        });
        mid.addView(mPlusOnePill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 26));
        page.addView(mid, ml);

        // Play/Pause & Reset M3 FABs
        LinearLayout ctrls = new LinearLayout(this);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        ctrls.setGravity(Gravity.CENTER);

        mTimerResetBtn = new ImageView(this);
        mTimerResetBtn.setImageResource(R.drawable.ic_refresh);
        mTimerResetBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mTimerResetBtn.setPadding(9, 9, 9, 9);
        mTimerResetBtn.setBackground(roundRect(PILL, 12f, 0, 0));
        mTimerResetBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mTimerResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mTimerRun = false;
                mTimerRemainMs = mTimerTotalMs;
                syncTickers();
                updateTimerUi();
            }
        });
        ctrls.addView(mTimerResetBtn, new LinearLayout.LayoutParams(36, 36));

        View sp = new View(this);
        ctrls.addView(sp, new LinearLayout.LayoutParams(14, 1));

        mTimerPlayFab = new ImageView(this);
        mTimerPlayFab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mTimerPlayFab.setPadding(11, 11, 11, 11);
        mTimerPlayFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mTimerRun) {
                    mTimerRemainMs = Math.max(0L, mTimerEndRt - SystemClock.elapsedRealtime());
                    mTimerRun = false;
                } else {
                    if (mTimerRemainMs <= 0L) mTimerRemainMs = mTimerTotalMs = 60000L;
                    mTimerEndRt = SystemClock.elapsedRealtime() + mTimerRemainMs;
                    mTimerRun = true;
                }
                syncTickers();
                updateTimerUi();
            }
        });
        ctrls.addView(mTimerPlayFab, new LinearLayout.LayoutParams(44, 44));
        page.addView(ctrls);

        updateTimerUi();
        return page;
    }

    private View buildStopwatchPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(10, 4, 10, 4);

        FrameLayout ringWrap = new FrameLayout(this);
        mSwRing = new RingView(this);
        ringWrap.addView(mSwRing, new FrameLayout.LayoutParams(126, 126, Gravity.CENTER));
        mSwDigits = new TextView(this);
        mSwDigits.setTypeface(mBold);
        mSwDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17.5f);
        mSwDigits.setTextColor(INK);
        mSwDigits.setGravity(Gravity.CENTER);
        ringWrap.addView(mSwDigits, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        page.addView(ringWrap, new LinearLayout.LayoutParams(128, 128));

        LinearLayout ctrls = new LinearLayout(this);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        clp.topMargin = 6;
        clp.bottomMargin = 6;

        mSwLapBtn = makePill("Reset", 11f, PILL, OUTLINE, INK);
        mSwLapBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mSwRun) {
                    long el = mSwAccumMs + (SystemClock.elapsedRealtime() - mSwBaseRt);
                    mLaps.add(0, el);
                    if (mLaps.size() > 20) mLaps.remove(mLaps.size() - 1);
                    rebuildLaps();
                } else {
                    mSwAccumMs = 0L;
                    mLaps.clear();
                    rebuildLaps();
                    updateSwDigits();
                }
            }
        });
        ctrls.addView(mSwLapBtn, new LinearLayout.LayoutParams(0, 30, 1f));
        ctrls.addView(new View(this), new LinearLayout.LayoutParams(8, 1));
        mSwStartBtn = makePill("Start", 11f, mAccent, mAccent, mAccentOn);
        mSwStartBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mSwRun) { mSwAccumMs += SystemClock.elapsedRealtime() - mSwBaseRt; mSwRun = false; }
                else { mSwBaseRt = SystemClock.elapsedRealtime(); mSwRun = true; }
                syncTickers();
                updateSwControls();
            }
        });
        ctrls.addView(mSwStartBtn, new LinearLayout.LayoutParams(0, 30, 1.3f));
        page.addView(ctrls, clp);

        ScrollView ls = new ScrollView(this);
        ls.setVerticalScrollBarEnabled(false);
        mLapList = new LinearLayout(this);
        mLapList.setOrientation(LinearLayout.VERTICAL);
        ls.addView(mLapList);
        page.addView(ls, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        updateSwDigits();
        updateSwControls();
        return page;
    }

    private void selectTab(int t) {
        mTab = t;
        String[] titles = { "Alarm", "Clock", "Timer", "Stopwatch" };
        mTitle.setText(titles[t]);
        mAddFab.setVisibility(t == TAB_ALARM ? View.VISIBLE : View.GONE);
        for (int i = 0; i < 4; i++) mPages[i].setVisibility(i == t ? View.VISIBLE : View.GONE);
        styleNav();
        syncTickers();
        if (t == TAB_ALARM) refreshAlarms();
        if (t == TAB_CLOCK) updateClockTab();
        if (t == TAB_TIMER) updateTimerUi();
        if (t == TAB_STOPWATCH) { updateSwDigits(); updateSwControls(); }
    }

    private void syncTickers() {
        mHandler.removeCallbacks(mClockTick);
        mHandler.removeCallbacks(mTimerTick);
        mHandler.removeCallbacks(mSwTick);
        if (!mVisible) return;
        if (mTab == TAB_CLOCK) mHandler.post(mClockTick);
        if (mTab == TAB_TIMER && mTimerRun) mHandler.post(mTimerTick);
        if (mTab == TAB_STOPWATCH && mSwRun) mHandler.post(mSwTick);
    }

    private void refreshAlarms() {
        List<AlarmStore.Alarm> list = AlarmStore.loadAll(this);
        mAlarmList.removeAllViews();
        if (list.isEmpty()) { mAlarmEmpty.setVisibility(View.VISIBLE); return; }
        mAlarmEmpty.setVisibility(View.GONE);
        for (final AlarmStore.Alarm a : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(roundRect(CARD, 12f, a.enabled ? mix(OUTLINE, mAccent, 0.35f) : OUTLINE, 1));
            card.setPadding(10, 7, 10, 7);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAlarmDialog(a); }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { confirmDelete(a); return true; }
            });

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView tv = new TextView(this);
            tv.setText(AlarmStore.formatTime(this, a.hour, a.minute));
            tv.setTypeface(mBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f);
            tv.setTextColor(a.enabled ? INK : INK2);
            tv.setIncludeFontPadding(false);
            top.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            SwitchPill sw = new SwitchPill(this, a.enabled, mAccent, mAccentOn);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                    for (AlarmStore.Alarm x : all) if (x.id == a.id) x.enabled = !x.enabled;
                    AlarmStore.saveAll(ClockActivity.this, all);
                    refreshAlarms();
                }
            });
            top.addView(sw, new LinearLayout.LayoutParams(34, 20));
            card.addView(top);

            // Day-of-week circular pills
            LinearLayout days = new LinearLayout(this);
            days.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = 5;
            for (int d = 0; d < 7; d++) {
                final int bit = 1 << d;
                boolean on = (a.days & bit) != 0;
                TextView pill = new TextView(this);
                pill.setText(AlarmStore.DAY_LETTERS[d]);
                pill.setTypeface(mBold);
                pill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                pill.setGravity(Gravity.CENTER);
                pill.setIncludeFontPadding(false);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(on ? (a.enabled ? mAccent : PILL) : 0x00000000);
                if (!on) bg.setStroke(1, OUTLINE);
                pill.setBackground(bg);
                pill.setTextColor(on ? (a.enabled ? mAccentOn : INK) : HINT);
                pill.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                        for (AlarmStore.Alarm x : all) if (x.id == a.id) x.days ^= bit;
                        AlarmStore.saveAll(ClockActivity.this, all);
                        refreshAlarms();
                    }
                });
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(17, 17);
                plp.rightMargin = 4;
                days.addView(pill, plp);
            }
            card.addView(days, dlp);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = 6;
            mAlarmList.addView(card, clp);
        }
    }

    private void showAlarmDialog(final AlarmStore.Alarm edit) {
        final int[] hm = { edit != null ? edit.hour : 7, edit != null ? edit.minute : 0 };
        final int[] mask = { edit != null ? edit.days : AlarmStore.WEEKDAYS };
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(CARD);
        box.setPadding(12, 10, 12, 8);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        final TextView preview = new TextView(this);
        preview.setTypeface(mBold);
        preview.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        preview.setTextColor(mAccent);
        preview.setText(AlarmStore.formatTime(this, hm[0], hm[1]));
        box.addView(preview);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        rlp.topMargin = 8;
        String[] bLbl = { "H-", "H+", "-5m", "+5m" };
        for (int i = 0; i < 4; i++) {
            final int k = i;
            TextView b = makePill(bLbl[i], 10.5f, PILL, OUTLINE, INK);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (k == 0) hm[0] = (hm[0] + 23) % 24;
                    else if (k == 1) hm[0] = (hm[0] + 1) % 24;
                    else if (k == 2) hm[1] = (hm[1] + 55) % 60;
                    else hm[1] = (hm[1] + 5) % 60;
                    preview.setText(AlarmStore.formatTime(ClockActivity.this, hm[0], hm[1]));
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 26, 1f);
            if (i < 3) lp.rightMargin = 4;
            row.addView(b, lp);
        }
        box.addView(row, rlp);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(edit == null ? "New alarm" : "Edit alarm")
                .setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                        if (edit == null) {
                            all.add(new AlarmStore.Alarm(AlarmStore.allocateId(ClockActivity.this),
                                    hm[0], hm[1], true, mask[0], "Alarm"));
                        } else {
                            for (AlarmStore.Alarm x : all) {
                                if (x.id == edit.id) { x.hour = hm[0]; x.minute = hm[1]; x.enabled = true; x.days = mask[0]; }
                            }
                        }
                        AlarmStore.saveAll(ClockActivity.this, all);
                        refreshAlarms();
                    }
                })
                .setNegativeButton("Cancel", null);
        if (edit != null) {
            b.setNeutralButton("Delete", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    AlarmStore.delete(ClockActivity.this, edit.id);
                    refreshAlarms();
                }
            });
        }
        b.show();
    }

    private void confirmDelete(final AlarmStore.Alarm a) {
        new AlertDialog.Builder(this)
                .setTitle("Delete alarm?")
                .setMessage(AlarmStore.formatTime(this, a.hour, a.minute))
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        AlarmStore.delete(ClockActivity.this, a.id);
                        refreshAlarms();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void updateClockTab() {
        Date now = new Date();
        boolean is24 = DateFormat.is24HourFormat(this);
        mDigitalClock.setText(new SimpleDateFormat(is24 ? "HH:mm" : "h:mm a", Locale.US).format(now));
        mDateView.setText(new SimpleDateFormat("EEEE, MMM d", Locale.US).format(now));
        mAnalog.setAccent(mAccent);
        mAnalog.invalidate();
        String next = Settings.System.getString(getContentResolver(), Settings.System.NEXT_ALARM_FORMATTED);
        if (next != null && next.trim().length() > 0) {
            mNextAlarmChip.setVisibility(View.VISIBLE);
            mNextAlarmChip.setText("Alarm · " + next.trim());
            mNextAlarmChip.setBackground(roundRect(mix(CARD, mAccent, 0.22f), 12f, 0, 0));
            mNextAlarmChip.setTextColor(mAccent);
        } else {
            mNextAlarmChip.setVisibility(View.GONE);
        }
    }

    private void updateTimerUi() {
        long secTotal = (mTimerRemainMs + 999L) / 1000L;
        long h = secTotal / 3600L, m = (secTotal % 3600L) / 60L, s = secTotal % 60L;
        if (h > 0) {
            mTimerDigits.setText(String.format(Locale.US, "%d:%02d:%02d", h, m, s));
            mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
        } else {
            mTimerDigits.setText(String.format(Locale.US, "%02d:%02d", m, s));
            mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        }
        float frac = mTimerTotalMs > 0 ? Math.max(0f, Math.min(1f, mTimerRemainMs / (float) mTimerTotalMs)) : 0f;
        mTimerRing.setState(frac, mAccent);
        mTimerPlayFab.setImageResource(mTimerRun ? R.drawable.ic_pause : R.drawable.ic_play);
        mTimerPlayFab.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        mTimerPlayFab.setBackground(roundRect(mAccent, 14f, 0, 0));
        mPlusOnePill.setBackground(roundRect(mix(CARD, mAccent, 0.22f), 13f, 0, 0));
        mPlusOnePill.setTextColor(mAccent);
    }

    private void notifyTimerDone() {
        Toast.makeText(this, "Timer finished", Toast.LENGTH_SHORT).show();
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(new long[] { 0, 250, 150, 250 }, -1);
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (u != null) { Ringtone r = RingtoneManager.getRingtone(this, u); if (r != null) r.play(); }
        } catch (Throwable ignored) {}
    }

    private void updateSwDigits() {
        long ms = mSwAccumMs + (mSwRun ? SystemClock.elapsedRealtime() - mSwBaseRt : 0L);
        long cs = (ms / 10L) % 100L, s = (ms / 1000L) % 60L, m = ms / 60000L;
        mSwDigits.setText(String.format(Locale.US, "%02d:%02d.%02d", m, s, cs));
        mSwRing.setState((ms % 60000L) / 60000f, mAccent);
    }

    private void updateSwControls() {
        mSwStartBtn.setText(mSwRun ? "Pause" : "Start");
        mSwStartBtn.setBackground(roundRect(mAccent, 15f, 0, 0));
        mSwStartBtn.setTextColor(mAccentOn);
        mSwLapBtn.setText(mSwRun ? "Lap" : "Reset");
    }

    private void rebuildLaps() {
        mLapList.removeAllViews();
        int n = mLaps.size();
        for (int i = 0; i < n; i++) {
            long ms = mLaps.get(i);
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setBackground(roundRect(CARD, 8f, OUTLINE, 1));
            r.setPadding(10, 4, 10, 4);
            TextView l = new TextView(this);
            l.setText("Lap " + (n - i));
            l.setTypeface(mNorm);
            l.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            l.setTextColor(INK2);
            r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView t = new TextView(this);
            t.setText(String.format(Locale.US, "%02d:%02d.%02d", ms / 60000L, (ms / 1000L) % 60L, (ms / 10L) % 100L));
            t.setTypeface(mBold);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            t.setTextColor(INK);
            r.addView(t);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 3;
            mLapList.addView(r, lp);
        }
    }

    private void applyTheme() {
        mAddFab.setBackground(roundRect(mAccent, 12f, 0, 0));
        mAddFab.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        styleNav();
        if (mTab == TAB_ALARM) refreshAlarms();
        if (mTab == TAB_CLOCK) updateClockTab();
        if (mTab == TAB_TIMER) updateTimerUi();
        if (mTab == TAB_STOPWATCH) { updateSwDigits(); updateSwControls(); }
    }

    private void styleNav() {
        int activePill = mix(CARD, mAccent, 0.28f);
        for (int i = 0; i < 4; i++) {
            boolean sel = (i == mTab);
            mNavPill[i].setBackground(sel ? roundRect(activePill, 10f, 0, 0) : null);
            mNavIcon[i].setColorFilter(sel ? mAccent : INK2, PorterDuff.Mode.SRC_IN);
            mNavLbl[i].setTextColor(sel ? mAccent : INK2);
            mNavLbl[i].setTypeface(sel ? mBold : mNorm);
        }
    }

    private void loadTheme(Intent extra) {
        ContentResolver cr = getContentResolver();
        String a = getStr(cr, "tassve_accent_color", "#D0BCFF");
        String o = getStr(cr, "tassve_accent_on_color", "#381E72");
        if (extra != null) {
            String ea = extra.getStringExtra("accent_color");
            String eo = extra.getStringExtra("accent_on_color");
            if (ea != null && ea.length() > 0) a = ea;
            if (eo != null && eo.length() > 0) o = eo;
        }
        try { mAccent = Color.parseColor(a); } catch (Throwable ignored) { mAccent = 0xFFD0BCFF; }
        try { mAccentOn = Color.parseColor(o); } catch (Throwable ignored) { mAccentOn = 0xFF381E72; }
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private TextView makePill(String txt, float px, int fill, int prs, int ink) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        tv.setTextColor(ink);
        tv.setGravity(Gravity.CENTER);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, roundRect(prs, 15f, 0, 0));
        s.addState(new int[] {}, roundRect(fill, 15f, 0, 0));
        tv.setBackground(s);
        return tv;
    }

    private static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
        return g;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try { String v = Settings.System.getString(cr, k); return (v == null || v.trim().length() == 0) ? def : v.trim(); }
        catch (Throwable ignored) { return def; }
    }

    private static final class RingView extends View {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private float mFrac = 1f;
        private int mColor = 0xFFD0BCFF;

        RingView(Context c) { super(c); mP.setStyle(Paint.Style.STROKE); mP.setStrokeWidth(7f); mP.setStrokeCap(Paint.Cap.ROUND); }
        void setState(float f, int col) { mFrac = f; mColor = col; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float p = 8f;
            mR.set(p, p, getWidth() - p, getHeight() - p);
            mP.setColor(PILL);
            c.drawArc(mR, 0, 360, false, mP);
            if (mFrac > 0.005f) {
                mP.setColor(mColor);
                c.drawArc(mR, -90, 360f * mFrac, false, mP);
            }
        }
    }

    private static final class AnalogClockView extends View {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int mAccent = 0xFFD0BCFF;

        AnalogClockView(Context c) { super(c); }
        void setAccent(int c) { mAccent = c; }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 4f;
            mP.setStyle(Paint.Style.FILL);
            mP.setColor(CARD);
            c.drawCircle(cx, cy, r, mP);
            mP.setStyle(Paint.Style.STROKE);
            mP.setStrokeWidth(1.5f);
            mP.setColor(OUTLINE);
            c.drawCircle(cx, cy, r, mP);
            Calendar cal = Calendar.getInstance();
            float s = cal.get(Calendar.SECOND);
            float m = cal.get(Calendar.MINUTE) + s / 60f;
            float h = (cal.get(Calendar.HOUR) % 12) + m / 60f;
            mP.setStrokeCap(Paint.Cap.ROUND);
            drawHand(c, cx, cy, h * 30f, r * 0.48f, 3.6f, INK);
            drawHand(c, cx, cy, m * 6f, r * 0.68f, 2.6f, INK2);
            drawHand(c, cx, cy, s * 6f, r * 0.74f, 1.4f, mAccent);
            mP.setStyle(Paint.Style.FILL);
            mP.setColor(mAccent);
            c.drawCircle(cx, cy, 3.2f, mP);
        }

        private void drawHand(Canvas c, float cx, float cy, float deg, float len, float w, int col) {
            double rad = Math.toRadians(deg - 90.0);
            mP.setColor(col);
            mP.setStrokeWidth(w);
            c.drawLine(cx, cy, cx + (float) Math.cos(rad) * len, cy + (float) Math.sin(rad) * len, mP);
        }
    }

    private static final class SwitchPill extends View {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean mOn;
        private final int mAcc, mAccOn;

        SwitchPill(Context c, boolean on, int acc, int accOn) { super(c); mOn = on; mAcc = acc; mAccOn = accOn; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            mP.setStyle(Paint.Style.FILL);
            mP.setColor(mOn ? mAcc : PILL);
            c.drawRoundRect(new RectF(0, 0, w, h), r, r, mP);
            if (!mOn) {
                mP.setStyle(Paint.Style.STROKE); mP.setStrokeWidth(1f); mP.setColor(OUTLINE);
                c.drawRoundRect(new RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f), r, r, mP);
            }
            mP.setStyle(Paint.Style.FILL);
            mP.setColor(mOn ? mAccOn : HINT);
            c.drawCircle(mOn ? w - r : r, r, mOn ? r - 3.5f : r - 5f, mP);
        }
    }
}
