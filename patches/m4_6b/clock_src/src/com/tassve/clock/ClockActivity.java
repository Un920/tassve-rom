package com.tassve.clock;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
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
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pixel Material 3 Expressive Clock (M4.7D-2):
 *  - Alarm: active card highlight tint, animated M3Switch, expandable chips,
 *           animated MDC-style M3TimePickerDialog, full-screen AlarmAlertActivity
 *  - Clock: crisp analog face + digital time + date + next alarm badge
 *  - Timer: real Quick Timers preset grid (1m/5m/10m/15m/30m/1h) + `+` custom keypad sheet
 *           + active circular ring card + background AlarmManager expiry -> TimerAlertActivity
 *  - Stopwatch: authentic Google Clock 8.1+ ringless digital readout + oversized labeled
 *               stacked buttons (Start / Pause / Resume / Lap / Reset) + block lap cards
 */
public final class ClockActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int PILL_PRS = 0xFF3E3A4B;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int CORAL = 0xFFF28B82;
    private static final int STOP_RED = 0xFFEA4335;

    private static final int TAB_ALARM = 0;
    private static final int TAB_CLOCK = 1;
    private static final int TAB_TIMER = 2;
    private static final int TAB_STOPWATCH = 3;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private int mTab = TAB_ALARM;
    private int mExpandedAlarmId = -1;

    private Typeface mBold;
    private Typeface mNorm;
    private final Handler mHandler = new Handler();

    private TextView mTitle;
    private ImageView mAddFab;
    private FrameLayout mNavRowWrap;
    private View mActiveNavBar;
    private int mNavTabWidth = 0;
    private final FrameLayout[] mNavPill = new FrameLayout[4];
    private final ImageView[] mNavIcon = new ImageView[4];
    private final TextView[] mNavLbl = new TextView[4];
    private final View[] mPages = new View[4];

    // Alarm
    private LinearLayout mAlarmList;
    private TextView mAlarmEmpty;
    private final List<AlarmRowHolder> mAlarmRows = new ArrayList<AlarmRowHolder>();

    private static final class AlarmRowHolder {
        int id;
        AlarmStore.Alarm alarm;
        LinearLayout card;
        LinearLayout extra;
        ImageView chev;
        TextView timeTv;
        TextView metaTv;
        TextView[] dayPills = new TextView[7];
        M3PillView editBtn;
        M3PillView delBtn;
        ValueAnimator anim;
        boolean expanded;
    }

    // Clock
    private AnalogClockView mAnalog;
    private TextView mDigitalClock;
    private TextView mDateView;
    private TextView mNextAlarmChip;

    // Timer — Presets grid + Active ring card + Scroll-wheel picker overlay
    private LinearLayout mTimerPresetsView;
    private LinearLayout mTimerActiveView;
    private FrameLayout mTimerKeypadSheet;
    private final List<M3PillView> mPresetCards = new ArrayList<M3PillView>();
    private M3WheelPicker mWheelH;
    private M3WheelPicker mWheelM;
    private M3WheelPicker mWheelS;
    private M3PillView mTimerKeypadStart;
    private M3PillView mTimerKeypadCancel;
    private RingView mTimerRing;
    private TextView mTimerDigits;
    private TextView mTimerTotalSub;
    private M3PillView mPlusOnePill;
    private ImageView mTimerDeleteBtn;
    private ImageView mTimerResetBtn;
    private M3PillView mTimerMainBtn;
    private boolean mKeypadOpen = false;

    // Stopwatch — Authentic Google Clock 8.1+ (NO filling ring, stacked labeled buttons, block lap cards)
    private TextView mSwMainDigits;
    private TextView mSwSubDigits;
    private M3PillView mSwPrimaryBtn;
    private LinearLayout mSwSecRow;
    private M3PillView mSwLapBtn;
    private M3PillView mSwResetBtn;
    private LinearLayout mLapList;
    private long mSwBaseRt = 0L;
    private long mSwAccumMs = 0L;
    private boolean mSwRun = false;
    private final List<long[]> mLaps = new ArrayList<long[]>(); // { totalMs, deltaMs }

    private boolean mVisible = false;
    private boolean mReg = false;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadTheme(i); applyTheme(); }
    };

    private final BroadcastReceiver mTimerRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (mTab == TAB_TIMER) refreshTimerUi();
        }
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
            if (!mVisible) return;
            TimerStore.State s = TimerStore.load(ClockActivity.this);
            if (!s.active || (!s.running && !s.expired)) return;
            if (mTab == TAB_TIMER) refreshTimerUi();
            mHandler.postDelayed(this, s.expired ? 250L : 100L);
        }
    };

    private final Runnable mSwTick = new Runnable() {
        @Override public void run() {
            if (!mVisible || !mSwRun) return;
            updateSwDigits();
            mHandler.postDelayed(this, 66L);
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

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(12, 4, 12, 2);
        mTitle = new TextView(this);
        mTitle.setTypeface(mBold);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16.5f);
        mTitle.setTextColor(INK);
        mTitle.setIncludeFontPadding(false);
        header.addView(mTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));

        FrameLayout body = new FrameLayout(this);
        mPages[TAB_ALARM] = buildAlarmPage();
        mPages[TAB_CLOCK] = buildClockPage();
        mPages[TAB_TIMER] = buildTimerPage();
        mPages[TAB_STOPWATCH] = buildStopwatchPage();
        for (View p : mPages) {
            body.addView(p, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        // Bottom-right rounded-square M3 Expressive FAB (+ alarm on Alarm tab, + custom timer on Timer tab)
        mAddFab = new ImageView(this);
        mAddFab.setImageResource(R.drawable.ic_add);
        mAddFab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mAddFab.setPadding(10, 10, 10, 10);
        attachPressScale(mAddFab, 0.90f);
        mAddFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mTab == TAB_ALARM) showAlarmDialog(null);
                else if (mTab == TAB_TIMER) setKeypadOpen(true, true);
            }
        });
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(38, 38, Gravity.BOTTOM | Gravity.RIGHT);
        fabLp.setMargins(0, 0, 12, 10);
        body.addView(mAddFab, fabLp);

        // Custom timer keypad overlay sheet
        mTimerKeypadSheet = buildTimerKeypadOverlay();
        mTimerKeypadSheet.setVisibility(View.GONE);
        body.addView(mTimerKeypadSheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // M3 Bottom Nav Bar with sliding pill indicator
        mNavRowWrap = new FrameLayout(this);
        mNavRowWrap.setBackgroundColor(CARD);
        mActiveNavBar = new View(this);
        FrameLayout.LayoutParams indLp = new FrameLayout.LayoutParams(40, 20, Gravity.TOP | Gravity.LEFT);
        indLp.topMargin = 5;
        mNavRowWrap.addView(mActiveNavBar, indLp);

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(4, 5, 4, 5);
        String[] labels = { "Alarm", "Clock", "Timer", "Stop" };
        int[] icons = { R.drawable.ic_alarm, R.drawable.ic_clock, R.drawable.ic_timer, R.drawable.ic_stopwatch };
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            attachPressScale(tab, 0.91f);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (mKeypadOpen) setKeypadOpen(false, false);
                    selectTab(idx, true);
                }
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
        mNavRowWrap.addView(nav, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mNavRowWrap.post(new Runnable() {
            @Override public void run() {
                mNavTabWidth = (mNavRowWrap.getWidth() - 8) / 4;
                syncNavIndicator(false);
            }
        });
        root.addView(mNavRowWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 42));

        setContentView(root);
        handleIntent(getIntent());
        applyTheme();
        selectTab(mTab, false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        selectTab(mTab, false);
    }

    @Override
    public void onBackPressed() {
        if (mKeypadOpen) { setKeypadOpen(false, true); return; }
        super.onBackPressed();
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String a = intent.getAction();
        if (AlarmClock.ACTION_SET_TIMER.equals(a) || "android.intent.action.SHOW_TIMERS".equals(a)) {
            mTab = TAB_TIMER;
            int len = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1);
            if (len > 0) TimerStore.start(this, len * 1000L, "Timer");
        } else if (AlarmClock.ACTION_SHOW_ALARMS.equals(a) || AlarmClock.ACTION_SET_ALARM.equals(a)) {
            mTab = TAB_ALARM;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        mVisible = true;
        if (!mReg) {
            registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME));
            registerReceiver(mTimerRx, new IntentFilter(TimerStore.ACTION_TIMER_CHANGED));
            mReg = true;
        }
        loadTheme(null);
        applyTheme();
        refreshAlarms();
        refreshTimerUi();
        syncTickers();
        syncNavIndicator(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mVisible = false;
        mHandler.removeCallbacks(mClockTick);
        mHandler.removeCallbacks(mTimerTick);
        mHandler.removeCallbacks(mSwTick);
        if (mReg) {
            try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {}
            try { unregisterReceiver(mTimerRx); } catch (IllegalArgumentException ignored) {}
            mReg = false;
        }
        // Keep ongoing notification synced when user leaves app with an active timer
        TimerStore.State s = TimerStore.load(this);
        if (s.active && !s.expired) TimerStore.showOngoingNotification(this);
    }

    // ─── ALARM TAB ────────────────────────────────────────────────────────────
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

    private void refreshAlarms() {
        List<AlarmStore.Alarm> list = AlarmStore.loadAll(this);
        for (AlarmRowHolder old : mAlarmRows) {
            if (old.anim != null) { old.anim.cancel(); old.anim = null; }
        }
        mAlarmRows.clear();
        mAlarmList.removeAllViews();
        if (list.isEmpty()) { mAlarmEmpty.setVisibility(View.VISIBLE); return; }
        mAlarmEmpty.setVisibility(View.GONE);
        for (final AlarmStore.Alarm a : list) {
            final boolean expanded = (a.id == mExpandedAlarmId);
            final AlarmRowHolder h = new AlarmRowHolder();
            h.id = a.id;
            h.alarm = a;
            h.expanded = expanded;

            final LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            int cardBg = a.enabled ? mix(CARD, mAccent, 0.14f) : CARD;
            card.setBackground(roundRect(cardBg, 15f, a.enabled ? mix(OUTLINE, mAccent, 0.35f) : OUTLINE, 1));
            card.setPadding(10, 8, 10, 8);
            h.card = card;

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout timeCol = new LinearLayout(this);
            timeCol.setOrientation(LinearLayout.VERTICAL);
            TextView tv = new TextView(this);
            tv.setText(AlarmStore.formatTime(this, a.hour, a.minute));
            tv.setTypeface(mBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
            tv.setTextColor(a.enabled ? INK : INK2);
            tv.setIncludeFontPadding(false);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAlarmDialog(a); }
            });
            h.timeTv = tv;
            timeCol.addView(tv);
            TextView meta = new TextView(this);
            meta.setText(a.label + " \u00b7 " + formatDaysSummary(a.days));
            meta.setTypeface(mNorm);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            meta.setTextColor(a.enabled ? mix(INK2, mAccent, 0.25f) : HINT);
            meta.setIncludeFontPadding(false);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ml.topMargin = 2;
            h.metaTv = meta;
            timeCol.addView(meta, ml);
            top.addView(timeCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final ImageView chev = new ImageView(this);
            chev.setImageResource(R.drawable.ic_chevron_down);
            chev.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
            chev.setRotation(expanded ? 180f : 0f);
            chev.setPadding(4, 4, 4, 4);
            h.chev = chev;
            top.addView(chev, new LinearLayout.LayoutParams(20, 20));

            final M3Switch sw = new M3Switch(this, a.enabled, mAccent, mAccentOn);
            sw.setAnimDuration(animMs(200L));
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean next = !a.enabled;
                    sw.setChecked(next, true);
                    List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                    for (AlarmStore.Alarm x : all) if (x.id == a.id) x.enabled = next;
                    AlarmStore.saveAll(ClockActivity.this, all);
                    a.enabled = next;
                    int nextBg = next ? mix(CARD, mAccent, 0.14f) : CARD;
                    card.setBackground(roundRect(nextBg, 15f, next ? mix(OUTLINE, mAccent, 0.35f) : OUTLINE, 1));
                    h.timeTv.setTextColor(next ? INK : INK2);
                    h.metaTv.setTextColor(next ? mix(INK2, mAccent, 0.25f) : HINT);
                    styleDayPills(h);
                }
            });
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(36, 21);
            swLp.leftMargin = 6;
            top.addView(sw, swLp);
            card.addView(top);

            final LinearLayout extra = new LinearLayout(this);
            extra.setOrientation(LinearLayout.VERTICAL);
            extra.setVisibility(expanded ? View.VISIBLE : View.GONE);
            extra.setAlpha(expanded ? 1f : 0f);
            h.extra = extra;

            LinearLayout days = new LinearLayout(this);
            days.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = 7;
            for (int d = 0; d < 7; d++) {
                final int bit = 1 << d;
                TextView pill = new TextView(this);
                pill.setText(AlarmStore.DAY_LETTERS[d]);
                pill.setTypeface(mBold);
                pill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                pill.setGravity(Gravity.CENTER);
                pill.setIncludeFontPadding(false);
                pill.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                        for (AlarmStore.Alarm x : all) if (x.id == a.id) x.days ^= bit;
                        AlarmStore.saveAll(ClockActivity.this, all);
                        a.days ^= bit;
                        h.metaTv.setText(a.label + " \u00b7 " + formatDaysSummary(a.days));
                        styleDayPills(h);
                    }
                });
                h.dayPills[d] = pill;
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(19, 19);
                plp.rightMargin = 4;
                days.addView(pill, plp);
            }
            styleDayPills(h);
            extra.addView(days, dlp);

            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 24);
            al.topMargin = 6;
            M3PillView editBtn = makeM3Pill("Edit", 9.2f, PILL, PILL_PRS, mAccent, 11f);
            editBtn.setPadding(6, 0, 6, 0);
            editBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAlarmDialog(a); }
            });
            h.editBtn = editBtn;
            acts.addView(editBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 22));
            acts.addView(new View(this), new LinearLayout.LayoutParams(6, 1));
            M3PillView delBtn = makeM3Pill("Delete", 9.2f, PILL, PILL_PRS, CORAL, 11f);
            delBtn.setPadding(6, 0, 6, 0);
            delBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmDelete(a); }
            });
            h.delBtn = delBtn;
            acts.addView(delBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 22));
            extra.addView(acts, al);
            card.addView(extra);

            // Expand/collapse strictly in-place (zero list rebuild, zero parent View.scale black corners).
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleAlarmExpand(h); }
            });

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = 6;
            mAlarmRows.add(h);
            mAlarmList.addView(card, clp);
        }
    }

    private void styleDayPills(AlarmRowHolder h) {
        for (int d = 0; d < 7; d++) {
            TextView pill = h.dayPills[d];
            if (pill == null) continue;
            boolean on = (h.alarm.days & (1 << d)) != 0;
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(on ? (h.alarm.enabled ? mAccent : PILL) : 0x00000000);
            if (!on) bg.setStroke(1, OUTLINE);
            pill.setBackground(bg);
            pill.setTextColor(on ? (h.alarm.enabled ? mAccentOn : INK) : HINT);
        }
    }

    private void toggleAlarmExpand(AlarmRowHolder target) {
        boolean willExpand = !target.expanded;
        mExpandedAlarmId = willExpand ? target.id : -1;
        for (AlarmRowHolder h : mAlarmRows) {
            if (h == target) animateRowExtra(h, willExpand);
            else if (h.expanded) animateRowExtra(h, false);
        }
    }

    private void animateRowExtra(final AlarmRowHolder h, final boolean expand) {
        h.expanded = expand;
        if (h.anim != null) { h.anim.cancel(); h.anim = null; }
        h.chev.animate().cancel();
        long dur = animMs(220L);
        if (dur <= 0L) {
            ViewGroup.LayoutParams lp = h.extra.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            h.extra.setLayoutParams(lp);
            h.extra.setVisibility(expand ? View.VISIBLE : View.GONE);
            h.extra.setAlpha(expand ? 1f : 0f);
            h.chev.setRotation(expand ? 180f : 0f);
            return;
        }
        h.chev.animate().rotation(expand ? 180f : 0f).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(2.0f)).start();

        int w = h.card.getWidth() - h.card.getPaddingLeft() - h.card.getPaddingRight();
        if (w <= 0) w = getResources().getDisplayMetrics().widthPixels - 36;
        h.extra.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int measuredH = Math.max(1, h.extra.getMeasuredHeight());
        final int startH = h.extra.getVisibility() == View.VISIBLE ? h.extra.getHeight() : 0;
        final int endH = expand ? measuredH : 0;

        if (expand) {
            ViewGroup.LayoutParams lp = h.extra.getLayoutParams();
            lp.height = startH;
            h.extra.setLayoutParams(lp);
            h.extra.setVisibility(View.VISIBLE);
        }

        final ValueAnimator va = ValueAnimator.ofInt(startH, endH);
        va.setDuration(dur);
        va.setInterpolator(new DecelerateInterpolator(2.1f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator anim) {
                int cur = (Integer) anim.getAnimatedValue();
                ViewGroup.LayoutParams lp = h.extra.getLayoutParams();
                lp.height = cur;
                h.extra.setLayoutParams(lp);
                h.extra.setAlpha(Math.max(0f, Math.min(1f, cur / (float) measuredH)));
            }
        });
        va.addListener(new AnimatorListenerAdapter() {
            private boolean mCancelled = false;
            @Override public void onAnimationCancel(Animator a) { mCancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (mCancelled) return;
                ViewGroup.LayoutParams lp = h.extra.getLayoutParams();
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                h.extra.setLayoutParams(lp);
                if (expand) {
                    h.extra.setAlpha(1f);
                } else {
                    h.extra.setVisibility(View.GONE);
                    h.extra.setAlpha(0f);
                }
                if (h.anim == va) h.anim = null;
            }
        });
        h.anim = va;
        va.start();
    }

    // ─── CLOCK TAB ────────────────────────────────────────────────────────────
    private View buildClockPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(12, 8, 12, 8);

        mAnalog = new AnalogClockView(this);
        page.addView(mAnalog, new LinearLayout.LayoutParams(98, 98));

        mDigitalClock = new TextView(this);
        mDigitalClock.setTypeface(mBold);
        mDigitalClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 32f);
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

    // ─── TIMER TAB (Quick Presets + Active Card + Custom Keypad Overlay) ──────
    private View buildTimerPage() {
        FrameLayout wrap = new FrameLayout(this);

        // 1) Quick Timers Preset Grid (clean Pixel Timer landing — NOT a naked numberpad!)
        mTimerPresetsView = new LinearLayout(this);
        mTimerPresetsView.setOrientation(LinearLayout.VERTICAL);
        mTimerPresetsView.setBackgroundColor(WINDOW);
        mTimerPresetsView.setPadding(10, 4, 10, 52);

        TextView sub = new TextView(this);
        sub.setText("Quick timers");
        sub.setTypeface(mNorm);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        sub.setTextColor(INK2);
        sub.setPadding(2, 0, 0, 8);
        mTimerPresetsView.addView(sub);

        String[] pLabels = { "1m", "5m", "10m", "15m", "30m", "1h" };
        long[] pMs = { 60000L, 300000L, 600000L, 900000L, 1800000L, 3600000L };
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 58);
            rlp.bottomMargin = 8;
            for (int c = 0; c < 3; c++) {
                int idx = r * 3 + c;
                final long durMs = pMs[idx];
                M3PillView card = makeM3Pill(pLabels[idx], 18f, CARD, mix(CARD, mAccent, 0.22f), INK, 16f);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        TimerStore.start(ClockActivity.this, durMs, "Timer");
                        refreshTimerUi();
                        syncTickers();
                    }
                });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < 2) cl.rightMargin = 7;
                row.addView(card, cl);
                mPresetCards.add(card);
            }
            mTimerPresetsView.addView(row, rlp);
        }

        TextView hint = new TextView(this);
        hint.setText("Tap a preset or + for custom time");
        hint.setTypeface(mNorm);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        hint.setTextColor(HINT);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 6, 0, 0);
        mTimerPresetsView.addView(hint);

        wrap.addView(mTimerPresetsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2) Active / Paused / Expired Timer Ring Card
        mTimerActiveView = new LinearLayout(this);
        mTimerActiveView.setOrientation(LinearLayout.VERTICAL);
        mTimerActiveView.setGravity(Gravity.CENTER_HORIZONTAL);
        mTimerActiveView.setBackgroundColor(WINDOW);
        mTimerActiveView.setPadding(12, 4, 12, 6);

        FrameLayout ringWrap = new FrameLayout(this);
        mTimerRing = new RingView(this);
        ringWrap.addView(mTimerRing, new FrameLayout.LayoutParams(112, 112, Gravity.CENTER));
        LinearLayout inside = new LinearLayout(this);
        inside.setOrientation(LinearLayout.VERTICAL);
        inside.setGravity(Gravity.CENTER);
        mTimerDigits = new TextView(this);
        mTimerDigits.setTypeface(mBold);
        mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
        mTimerDigits.setTextColor(INK);
        mTimerDigits.setIncludeFontPadding(false);
        mTimerDigits.setSingleLine(true);
        mTimerDigits.setGravity(Gravity.CENTER);
        inside.addView(mTimerDigits, new LinearLayout.LayoutParams(94, ViewGroup.LayoutParams.WRAP_CONTENT));
        mTimerTotalSub = new TextView(this);
        mTimerTotalSub.setTypeface(mNorm);
        mTimerTotalSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        mTimerTotalSub.setTextColor(INK2);
        mTimerTotalSub.setIncludeFontPadding(false);
        mTimerTotalSub.setSingleLine(true);
        mTimerTotalSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(94, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = 3;
        inside.addView(mTimerTotalSub, slp);
        ringWrap.addView(inside, new FrameLayout.LayoutParams(96, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        mTimerActiveView.addView(ringWrap, new LinearLayout.LayoutParams(114, 114));

        // Secondary action row: Delete | +1:00 | Reset
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 28);
        ml.topMargin = 8;
        ml.bottomMargin = 10;

        mTimerDeleteBtn = new ImageView(this);
        mTimerDeleteBtn.setImageResource(R.drawable.ic_delete);
        mTimerDeleteBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mTimerDeleteBtn.setPadding(6, 6, 6, 6);
        mTimerDeleteBtn.setBackground(ovalSel(PILL, PILL_PRS));
        mTimerDeleteBtn.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        attachPressScale(mTimerDeleteBtn, 0.89f);
        mTimerDeleteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                TimerStore.clear(ClockActivity.this);
                refreshTimerUi();
                syncTickers();
            }
        });
        mid.addView(mTimerDeleteBtn, new LinearLayout.LayoutParams(28, 28));

        mid.addView(new View(this), new LinearLayout.LayoutParams(10, 1));

        mPlusOnePill = makeM3Pill("+1:00", 10.5f, mix(CARD, mAccent, 0.22f), mix(CARD, mAccent, 0.36f), mAccent, 14f);
        mPlusOnePill.setPadding(8, 0, 8, 0);
        mPlusOnePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                TimerStore.plusOneMinute(ClockActivity.this);
                refreshTimerUi();
                syncTickers();
            }
        });
        mid.addView(mPlusOnePill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 28));

        mid.addView(new View(this), new LinearLayout.LayoutParams(10, 1));

        mTimerResetBtn = new ImageView(this);
        mTimerResetBtn.setImageResource(R.drawable.ic_refresh);
        mTimerResetBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mTimerResetBtn.setPadding(6, 6, 6, 6);
        mTimerResetBtn.setBackground(ovalSel(PILL, PILL_PRS));
        mTimerResetBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        attachPressScale(mTimerResetBtn, 0.89f);
        mTimerResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                TimerStore.reset(ClockActivity.this);
                refreshTimerUi();
                syncTickers();
            }
        });
        mid.addView(mTimerResetBtn, new LinearLayout.LayoutParams(28, 28));
        mTimerActiveView.addView(mid, ml);

        // Wide M3 Expressive labeled primary pill: Pause / Resume / Stop
        mTimerMainBtn = makeM3Pill("Pause", 12.5f, mAccent, mix(mAccent, 0xFFFFFFFF, 0.20f), mAccentOn, 18f);
        mTimerMainBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                TimerStore.State s = TimerStore.load(ClockActivity.this);
                if (s.expired) TimerStore.clear(ClockActivity.this);
                else if (s.running) TimerStore.pause(ClockActivity.this);
                else TimerStore.resume(ClockActivity.this);
                refreshTimerUi();
                syncTickers();
            }
        });
        mTimerActiveView.addView(mTimerMainBtn, new LinearLayout.LayoutParams(140, 36));

        wrap.addView(mTimerActiveView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        refreshTimerUi();
        return wrap;
    }

    private FrameLayout buildTimerKeypadOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(WINDOW);
        overlay.setClickable(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackgroundColor(WINDOW);
        box.setPadding(12, 4, 12, 8);

        TextView head = new TextView(this);
        head.setText("Custom duration");
        head.setTypeface(mNorm);
        head.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        head.setTextColor(INK2);
        head.setGravity(Gravity.CENTER);
        box.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(CARD, 18f, OUTLINE, 1));
        card.setPadding(8, 8, 8, 8);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = 6;

        // Dedicated HOURS / MIN / SEC header row so labels never overlap scrolled digits.
        LinearLayout labelsRow = new LinearLayout(this);
        labelsRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] units = { "HOURS", "MIN", "SEC" };
        for (int i = 0; i < 3; i++) {
            TextView u = new TextView(this);
            u.setText(units[i]);
            u.setTypeface(mBold);
            u.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
            u.setTextColor(INK2);
            u.setGravity(Gravity.CENTER);
            labelsRow.addView(u, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (i < 2) labelsRow.addView(new View(this), new LinearLayout.LayoutParams(10, 1));
        }
        card.addView(labelsRow);

        LinearLayout wheelsRow = new LinearLayout(this);
        wheelsRow.setOrientation(LinearLayout.HORIZONTAL);
        wheelsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 104);
        wrLp.topMargin = 2;

        M3WheelPicker.OnValueChange onChange = new M3WheelPicker.OnValueChange() {
            @Override public void onChange(int value) { updateWheelStartState(); }
        };
        mWheelH = new M3WheelPicker(this, 23, "", 0);
        mWheelM = new M3WheelPicker(this, 59, "", 5);
        mWheelS = new M3WheelPicker(this, 59, "", 0);
        mWheelH.setListener(onChange);
        mWheelM.setListener(onChange);
        mWheelS.setListener(onChange);

        wheelsRow.addView(mWheelH, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        wheelsRow.addView(makeColon(), new LinearLayout.LayoutParams(10, ViewGroup.LayoutParams.WRAP_CONTENT));
        wheelsRow.addView(mWheelM, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        wheelsRow.addView(makeColon(), new LinearLayout.LayoutParams(10, ViewGroup.LayoutParams.WRAP_CONTENT));
        wheelsRow.addView(mWheelS, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        card.addView(wheelsRow, wrLp);
        box.addView(card, cardLp);

        box.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 34);
        mTimerKeypadCancel = makeM3Pill("Cancel", 11.5f, PILL, PILL_PRS, INK, 17f);
        mTimerKeypadCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setKeypadOpen(false, true); }
        });
        bot.addView(mTimerKeypadCancel, new LinearLayout.LayoutParams(0, 34, 1f));
        bot.addView(new View(this), new LinearLayout.LayoutParams(8, 1));
        mTimerKeypadStart = makeM3Pill("Start", 12f, mAccent, mix(mAccent, 0xFFFFFFFF, 0.20f), mAccentOn, 17f);
        mTimerKeypadStart.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long ms = selectedWheelMs();
                if (ms <= 0L) return;
                setKeypadOpen(false, false);
                TimerStore.start(ClockActivity.this, ms, "Timer");
                refreshTimerUi();
                syncTickers();
            }
        });
        bot.addView(mTimerKeypadStart, new LinearLayout.LayoutParams(0, 34, 1.3f));
        box.addView(bot, bl);

        overlay.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        updateWheelStartState();
        return overlay;
    }

    private TextView makeColon() {
        TextView c = new TextView(this);
        c.setText(":");
        c.setTypeface(mBold);
        c.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f);
        c.setTextColor(INK2);
        c.setGravity(Gravity.CENTER);
        c.setIncludeFontPadding(false);
        return c;
    }

    private long selectedWheelMs() {
        if (mWheelH == null || mWheelM == null || mWheelS == null) return 0L;
        return (mWheelH.getValue() * 3600L + mWheelM.getValue() * 60L + mWheelS.getValue()) * 1000L;
    }

    private void updateWheelStartState() {
        if (mTimerKeypadStart == null) return;
        boolean has = selectedWheelMs() > 0L;
        mTimerKeypadStart.setEnabledUi(has);
        mTimerKeypadStart.setStyle(has ? mAccent : PILL,
                has ? mix(mAccent, 0xFFFFFFFF, 0.20f) : PILL_PRS,
                has ? mAccentOn : HINT, 17f);
    }

    private void setKeypadOpen(boolean open, boolean animate) {
        mKeypadOpen = open;
        if (open) updateWheelStartState();
        long dur = animate ? animMs(190L) : 0L;
        mTimerKeypadSheet.animate().cancel();
        if (dur <= 0L) {
            mTimerKeypadSheet.setVisibility(open ? View.VISIBLE : View.GONE);
            mTimerKeypadSheet.setTranslationY(0f);
            mTimerKeypadSheet.setAlpha(open ? 1f : 0f);
            syncFabVisibility();
            return;
        }
        if (open) {
            mTimerKeypadSheet.setVisibility(View.VISIBLE);
            mTimerKeypadSheet.setTranslationY(80f);
            mTimerKeypadSheet.setAlpha(0f);
            mTimerKeypadSheet.animate().translationY(0f).alpha(1f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        } else {
            mTimerKeypadSheet.animate().translationY(60f).alpha(0f).setDuration(animMs(150L))
                    .withEndAction(new Runnable() {
                        @Override public void run() { mTimerKeypadSheet.setVisibility(View.GONE); }
                    }).start();
        }
        syncFabVisibility();
    }

    private void refreshTimerUi() {
        TimerStore.State s = TimerStore.load(this);
        mTimerPresetsView.setVisibility(s.active ? View.GONE : View.VISIBLE);
        mTimerActiveView.setVisibility(s.active ? View.VISIBLE : View.GONE);
        syncFabVisibility();
        if (!s.active) return;

        long delta = s.currentDeltaMs();
        mTimerDigits.setText(TimerStore.formatDuration(delta));
        mTimerDigits.setTextColor(s.expired ? CORAL : INK);
        mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.abs(delta) >= 3600000L ? 18f : 22f);

        mTimerTotalSub.setText(s.expired ? "Time's up" : (TimerStore.formatDuration(s.totalMs) + " total"));
        mTimerTotalSub.setTextColor(s.expired ? CORAL : INK2);

        float frac = s.expired ? 1f : (s.totalMs > 0 ? Math.max(0f, Math.min(1f, delta / (float) s.totalMs)) : 0f);
        int ringCol = s.expired ? STOP_RED : (s.running ? mAccent : mix(mAccent, HINT, 0.45f));
        mTimerRing.setState(frac, ringCol);

        mPlusOnePill.setStyle(mix(CARD, mAccent, 0.22f), mix(CARD, mAccent, 0.36f), mAccent, 14f);

        if (s.expired) {
            mTimerMainBtn.setText("Stop");
            mTimerMainBtn.setStyle(STOP_RED, mix(STOP_RED, 0xFF000000, 0.18f), 0xFFFFFFFF, 18f);
        } else if (s.running) {
            mTimerMainBtn.setText("Pause");
            mTimerMainBtn.setStyle(mix(CARD, mAccent, 0.30f), mix(CARD, mAccent, 0.44f), mAccent, 12f);
        } else {
            mTimerMainBtn.setText("Resume");
            mTimerMainBtn.setStyle(mAccent, mix(mAccent, 0xFFFFFFFF, 0.20f), mAccentOn, 18f);
        }
    }

    // ─── STOPWATCH TAB (Google Clock 8.1+ M3 Expressive — ZERO filling ring!) ──
    private View buildStopwatchPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(12, 12, 12, 6);

        // Big clean digital readout (no filling ring!)
        LinearLayout dispWrap = new LinearLayout(this);
        dispWrap.setOrientation(LinearLayout.HORIZONTAL);
        dispWrap.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        dispWrap.setPadding(0, 14, 0, 14);
        dispWrap.setBackground(roundRect(CARD, 18f, 0, 0));

        mSwMainDigits = new TextView(this);
        mSwMainDigits.setTypeface(mBold);
        mSwMainDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 36f);
        mSwMainDigits.setTextColor(INK);
        mSwMainDigits.setIncludeFontPadding(false);
        dispWrap.addView(mSwMainDigits);

        mSwSubDigits = new TextView(this);
        mSwSubDigits.setTypeface(mBold);
        mSwSubDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        mSwSubDigits.setTextColor(mAccent);
        mSwSubDigits.setIncludeFontPadding(false);
        LinearLayout.LayoutParams sdlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sdlp.bottomMargin = 3;
        sdlp.leftMargin = 2;
        dispWrap.addView(mSwSubDigits, sdlp);
        page.addView(dispWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Oversized labeled M3 Expressive stacked controls (matching Google Clock 8.1+)
        mSwPrimaryBtn = makeM3Pill("Start", 13.5f, mAccent, mix(mAccent, 0xFFFFFFFF, 0.20f), mAccentOn, 19f);
        mSwPrimaryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (mSwRun) {
                    mSwAccumMs += SystemClock.elapsedRealtime() - mSwBaseRt;
                    mSwRun = false;
                } else {
                    mSwBaseRt = SystemClock.elapsedRealtime();
                    mSwRun = true;
                }
                syncTickers();
                updateSwControls();
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 38);
        plp.topMargin = 10;
        page.addView(mSwPrimaryBtn, plp);

        mSwSecRow = new LinearLayout(this);
        mSwSecRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 32);
        slp.topMargin = 6;
        slp.bottomMargin = 8;

        mSwLapBtn = makeM3Pill("Lap", 11.5f, PILL, PILL_PRS, INK, 16f);
        mSwLapBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!mSwRun) return;
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                long total = mSwAccumMs + (SystemClock.elapsedRealtime() - mSwBaseRt);
                long prev = mLaps.isEmpty() ? 0L : mLaps.get(0)[0];
                mLaps.add(0, new long[] { total, total - prev });
                if (mLaps.size() > 25) mLaps.remove(mLaps.size() - 1);
                rebuildLaps(true);
            }
        });
        mSwSecRow.addView(mSwLapBtn, new LinearLayout.LayoutParams(0, 32, 1f));
        mSwSecRow.addView(new View(this), new LinearLayout.LayoutParams(8, 1));

        mSwResetBtn = makeM3Pill("Reset", 11.5f, PILL, PILL_PRS, INK, 16f);
        mSwResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                mSwRun = false;
                mSwAccumMs = 0L;
                mLaps.clear();
                syncTickers();
                rebuildLaps(false);
                updateSwDigits();
                updateSwControls();
            }
        });
        mSwSecRow.addView(mSwResetBtn, new LinearLayout.LayoutParams(0, 32, 1f));
        page.addView(mSwSecRow, slp);

        // Structured block Lap Cards list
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

    private void updateSwDigits() {
        long ms = mSwAccumMs + (mSwRun ? SystemClock.elapsedRealtime() - mSwBaseRt : 0L);
        long cs = (ms / 10L) % 100L;
        long s = (ms / 1000L) % 60L;
        long m = (ms / 60000L) % 60L;
        long h = ms / 3600000L;
        mSwMainDigits.setText(h > 0L
                ? String.format(Locale.US, "%d:%02d:%02d", h, m, s)
                : String.format(Locale.US, "%02d:%02d", m, s));
        mSwMainDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, h > 0L ? 27f : 36f);
        mSwSubDigits.setText(String.format(Locale.US, ".%02d", cs));
        mSwSubDigits.setTextColor(mSwRun ? mAccent : INK2);
    }

    private void updateSwControls() {
        boolean hasTime = mSwRun || mSwAccumMs > 0L;
        if (mSwRun) {
            mSwPrimaryBtn.setText("Pause");
            mSwPrimaryBtn.setStyle(mix(CARD, mAccent, 0.30f), mix(CARD, mAccent, 0.44f), mAccent, 12f);
        } else {
            mSwPrimaryBtn.setText(hasTime ? "Resume" : "Start");
            mSwPrimaryBtn.setStyle(mAccent, mix(mAccent, 0xFFFFFFFF, 0.20f), mAccentOn, 19f);
        }
        mSwSecRow.setVisibility(hasTime ? View.VISIBLE : View.GONE);
        mSwLapBtn.setEnabledUi(mSwRun);
    }

    private void rebuildLaps(boolean animateNewest) {
        mLapList.removeAllViews();
        int n = mLaps.size();
        for (int i = 0; i < n; i++) {
            long[] lap = mLaps.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(roundRect(CARD, 10f, OUTLINE, 1));
            card.setPadding(10, 6, 10, 6);

            TextView idx = new TextView(this);
            idx.setText("#" + (n - i));
            idx.setTypeface(mBold);
            idx.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            idx.setTextColor(mAccent);
            card.addView(idx, new LinearLayout.LayoutParams(26, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView delta = new TextView(this);
            delta.setText("+" + fmtSw(lap[1]));
            delta.setTypeface(mNorm);
            delta.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            delta.setTextColor(INK2);
            card.addView(delta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView total = new TextView(this);
            total.setText(fmtSw(lap[0]));
            total.setTypeface(mBold);
            total.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            total.setTextColor(INK);
            card.addView(total);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4;
            mLapList.addView(card, lp);
            if (animateNewest && i == 0 && animMs(160L) > 0L) {
                card.setAlpha(0f);
                card.setTranslationY(-8f);
                card.animate().alpha(1f).translationY(0f).setDuration(animMs(160L))
                        .setInterpolator(new DecelerateInterpolator(2.0f)).start();
            }
        }
    }

    private static String fmtSw(long ms) {
        return String.format(Locale.US, "%02d:%02d.%02d", ms / 60000L, (ms / 1000L) % 60L, (ms / 10L) % 100L);
    }

    // ─── NAVIGATION & THEME ───────────────────────────────────────────────────
    private void selectTab(int t, boolean animate) {
        int prev = mTab;
        mTab = t;
        String[] titles = { "Alarm", "Clock", "Timer", "Stopwatch" };
        mTitle.setText(titles[t]);
        syncFabVisibility();

        long dur = animate ? animMs(190L) : 0L;
        int dir = t >= prev ? 1 : -1;
        for (int i = 0; i < 4; i++) {
            final View p = mPages[i];
            p.animate().cancel();
            if (i == t) {
                p.setVisibility(View.VISIBLE);
                if (dur > 0L && prev != t) {
                    p.setAlpha(0f);
                    p.setTranslationX(dir * 20f);
                    p.animate().alpha(1f).translationX(0f).setDuration(dur)
                            .setInterpolator(new DecelerateInterpolator(2.0f)).start();
                } else { p.setAlpha(1f); p.setTranslationX(0f); }
            } else {
                p.setVisibility(View.GONE);
                p.setAlpha(1f);
                p.setTranslationX(0f);
            }
        }
        styleNav();
        syncNavIndicator(animate && prev != t);
        syncTickers();
        if (t == TAB_ALARM) refreshAlarms();
        if (t == TAB_CLOCK) updateClockTab();
        if (t == TAB_TIMER) refreshTimerUi();
        if (t == TAB_STOPWATCH) { updateSwDigits(); updateSwControls(); }
    }

    private void syncFabVisibility() {
        if (mAddFab == null) return;
        TimerStore.State s = TimerStore.load(this);
        boolean show = (mTab == TAB_ALARM) || (mTab == TAB_TIMER && !s.active && !mKeypadOpen);
        mAddFab.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void syncTickers() {
        mHandler.removeCallbacks(mClockTick);
        mHandler.removeCallbacks(mTimerTick);
        mHandler.removeCallbacks(mSwTick);
        if (!mVisible) return;
        if (mTab == TAB_CLOCK) mHandler.post(mClockTick);
        TimerStore.State s = TimerStore.load(this);
        if (s.active && (s.running || s.expired) && mTab == TAB_TIMER) mHandler.post(mTimerTick);
        if (mTab == TAB_STOPWATCH && mSwRun) mHandler.post(mSwTick);
    }

    private String formatDaysSummary(int mask) {
        if (mask == AlarmStore.ALL_DAYS) return "Every day";
        if (mask == AlarmStore.WEEKDAYS) return "Weekdays";
        if (mask == 0) return "Once";
        String[] shortD = { "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun" };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((mask & (1 << i)) != 0) { if (sb.length() > 0) sb.append(", "); sb.append(shortD[i]); }
        }
        return sb.toString();
    }

    private void showAlarmDialog(final AlarmStore.Alarm edit) {
        M3TimePickerDialog.show(this, edit, mAccent, mAccentOn, mAnimScale,
                new M3TimePickerDialog.OnSave() {
                    @Override public void onSave(int hour24, int minute, int daysMask, String label) {
                        List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                        if (edit == null) {
                            all.add(new AlarmStore.Alarm(AlarmStore.allocateId(ClockActivity.this),
                                    hour24, minute, true, daysMask, label));
                        } else {
                            for (AlarmStore.Alarm x : all) {
                                if (x.id == edit.id) { x.hour = hour24; x.minute = minute; x.enabled = true; x.days = daysMask; x.label = label; }
                            }
                        }
                        AlarmStore.saveAll(ClockActivity.this, all);
                        refreshAlarms();
                    }
                },
                edit == null ? null : new M3TimePickerDialog.OnDelete() {
                    @Override public void onDelete() {
                        AlarmStore.delete(ClockActivity.this, edit.id);
                        refreshAlarms();
                    }
                });
    }

    private void confirmDelete(final AlarmStore.Alarm a) {
        M3TimePickerDialog.showConfirm(this, "Delete alarm?",
                AlarmStore.formatTime(this, a.hour, a.minute) + " \u00b7 " + a.label,
                "Delete", mAccent, mAnimScale,
                new M3TimePickerDialog.OnConfirm() {
                    @Override public void onConfirm() {
                        AlarmStore.delete(ClockActivity.this, a.id);
                        refreshAlarms();
                    }
                });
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
            mNextAlarmChip.setText("Alarm \u00b7 " + next.trim());
            mNextAlarmChip.setBackground(roundRect(mix(CARD, mAccent, 0.22f), 12f, 0, 0));
            mNextAlarmChip.setTextColor(mAccent);
        } else { mNextAlarmChip.setVisibility(View.GONE); }
    }

    private void applyTheme() {
        mAddFab.setBackground(roundRect(mAccent, 12f, 0, 0));
        mAddFab.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        mActiveNavBar.setBackground(roundRect(mix(CARD, mAccent, 0.28f), 10f, 0, 0));
        long pressMs = animMs(110L);
        int presetPrs = mix(CARD, mAccent, 0.22f);
        for (M3PillView c : mPresetCards) {
            c.setStyle(CARD, presetPrs, INK, 16f);
            c.setAnimDuration(pressMs);
        }
        if (mWheelH != null) mWheelH.setAccent(mAccent, CARD);
        if (mWheelM != null) mWheelM.setAccent(mAccent, CARD);
        if (mWheelS != null) mWheelS.setAccent(mAccent, CARD);
        if (mTimerKeypadCancel != null) mTimerKeypadCancel.setAnimDuration(pressMs);
        if (mTimerKeypadStart != null) mTimerKeypadStart.setAnimDuration(pressMs);
        if (mPlusOnePill != null) mPlusOnePill.setAnimDuration(pressMs);
        if (mTimerMainBtn != null) mTimerMainBtn.setAnimDuration(pressMs);
        if (mSwPrimaryBtn != null) mSwPrimaryBtn.setAnimDuration(pressMs);
        if (mSwLapBtn != null) mSwLapBtn.setAnimDuration(pressMs);
        if (mSwResetBtn != null) mSwResetBtn.setAnimDuration(pressMs);
        updateWheelStartState();
        styleNav();
        if (mTab == TAB_ALARM) refreshAlarms();
        if (mTab == TAB_CLOCK) updateClockTab();
        if (mTab == TAB_TIMER) refreshTimerUi();
        if (mTab == TAB_STOPWATCH) { updateSwDigits(); updateSwControls(); }
    }

    private void styleNav() {
        for (int i = 0; i < 4; i++) {
            boolean sel = (i == mTab);
            mNavIcon[i].setColorFilter(sel ? mAccent : INK2, PorterDuff.Mode.SRC_IN);
            mNavLbl[i].setTextColor(sel ? mAccent : INK2);
            mNavLbl[i].setTypeface(sel ? mBold : mNorm);
        }
    }

    private void syncNavIndicator(boolean animate) {
        if (mNavTabWidth <= 0) return;
        float targetX = 4f + mTab * mNavTabWidth + (mNavTabWidth - 40f) * 0.5f;
        long dur = animMs(210L);
        if (!animate || dur <= 0L) { mActiveNavBar.setTranslationX(targetX); mActiveNavBar.setScaleX(1f); return; }
        mActiveNavBar.animate().cancel();
        mActiveNavBar.animate().translationX(targetX).setDuration(dur).setInterpolator(new DecelerateInterpolator(2.1f)).start();
        ValueAnimator pulse = ValueAnimator.ofFloat(0.72f, 1f);
        pulse.setDuration(dur);
        pulse.setInterpolator(new OvershootInterpolator(1.1f));
        pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) { mActiveNavBar.setScaleX((Float) va.getAnimatedValue()); }
        });
        pulse.start();
    }

    private void attachPressScale(final View v, final float pressedScale) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                long downDur = animMs(60L), upDur = animMs(120L);
                if (act == MotionEvent.ACTION_DOWN) {
                    if (downDur > 0L) view.animate().scaleX(pressedScale).scaleY(pressedScale).setDuration(downDur).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (upDur > 0L) view.animate().scaleX(1f).scaleY(1f).setDuration(upDur)
                            .setInterpolator(new DecelerateInterpolator(1.8f)).start();
                    else { view.setScaleX(1f); view.setScaleY(1f); }
                }
                return false;
            }
        });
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
        mAnimScale = readAnimScale(cr);
    }

    private long animMs(long base) { return Math.round(base * mAnimScale); }

    private static float readAnimScale(ContentResolver cr) {
        try { return Math.max(0f, Math.min(2f, Settings.Global.getFloat(cr, "animator_duration_scale"))); }
        catch (Throwable ignored) {
            try { return Math.max(0f, Math.min(2f, Float.parseFloat(getStr(cr, "tassve_anim_scale", "0.5")))); }
            catch (Throwable ignored2) { return 0.5f; }
        }
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private M3PillView makeM3Pill(String txt, float px, int fill, int prs, int ink, float r) {
        M3PillView p = new M3PillView(this, txt, px, mBold, ink, fill, prs, r);
        p.setAnimDuration(animMs(110L));
        return p;
    }

    private static StateListDrawable ovalSel(int n, int p) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable gp = new GradientDrawable(); gp.setShape(GradientDrawable.OVAL); gp.setColor(p);
        GradientDrawable gn = new GradientDrawable(); gn.setShape(GradientDrawable.OVAL); gn.setColor(n);
        s.addState(new int[] { android.R.attr.state_pressed }, gp);
        s.addState(new int[] {}, gn);
        return s;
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

        RingView(Context c) {
            super(c);
            mP.setStyle(Paint.Style.STROKE);
            mP.setStrokeWidth(7f);
            mP.setStrokeCap(Paint.Cap.ROUND);
        }
        void setState(float f, int col) { mFrac = f; mColor = col; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float p = 7f;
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
            mP.setStyle(Paint.Style.FILL); mP.setColor(CARD); c.drawCircle(cx, cy, r, mP);
            mP.setStyle(Paint.Style.STROKE); mP.setStrokeWidth(1.5f); mP.setColor(OUTLINE); c.drawCircle(cx, cy, r, mP);
            Calendar cal = Calendar.getInstance();
            float s = cal.get(Calendar.SECOND);
            float m = cal.get(Calendar.MINUTE) + s / 60f;
            float h = (cal.get(Calendar.HOUR) % 12) + m / 60f;
            mP.setStrokeCap(Paint.Cap.ROUND);
            drawHand(c, cx, cy, h * 30f, r * 0.48f, 3.6f, INK);
            drawHand(c, cx, cy, m * 6f, r * 0.68f, 2.6f, INK2);
            drawHand(c, cx, cy, s * 6f, r * 0.74f, 1.4f, mAccent);
            mP.setStyle(Paint.Style.FILL); mP.setColor(mAccent); c.drawCircle(cx, cy, 3.2f, mP);
        }

        private void drawHand(Canvas c, float cx, float cy, float deg, float len, float w, int col) {
            double rad = Math.toRadians(deg - 90.0);
            mP.setColor(col); mP.setStrokeWidth(w);
            c.drawLine(cx, cy, cx + (float) Math.cos(rad) * len, cy + (float) Math.sin(rad) * len, mP);
        }
    }
}
