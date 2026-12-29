package com.tassve.clock;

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
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Vibrator;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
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
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pixel Material 3 Clock (M4.7D):
 *  - Bottom nav with smooth animated sliding active pill indicator & Shared X-Axis transitions
 *  - Alarm: expandable cards, animated M3Switch, tactile press ripples, genuine M3 Time Picker
 *  - Clock: crisp analog + bold digital + date + next alarm badge
 *  - Timer: Pixel-style `00h 00m 00s` numeric setup keypad + ZERO-clipping running ring view
 *           with +1:00, Reset, Delete & morphing Pause/Resume FAB
 *  - Stopwatch: compact circular ring fitting 240x320, Start/Pause/Lap/Reset pills, lap list
 *  - Live com.tassve.ACTION_THEME_CHANGED & animation scale reactive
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
    private static final int DIM_DIGIT = 0xFF5A5566;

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

    // Clock
    private AnalogClockView mAnalog;
    private TextView mDigitalClock;
    private TextView mDateView;
    private TextView mNextAlarmChip;

    // Timer — Setup keypad + Running ring view (zero clipping on 240x320!)
    private LinearLayout mTimerSetupBox;
    private LinearLayout mTimerRunBox;
    private TextView mTimerInputView;
    private ImageView mTimerBsBtn;
    private LinearLayout mTimerStartBtn;
    private ImageView mTimerStartIc;
    private final List<View> mTimerKeys = new ArrayList<View>();
    private final StringBuilder mTimerEntry = new StringBuilder(); // max 6 digits HHMMSS

    private RingView mTimerRing;
    private TextView mTimerDigits;
    private TextView mTimerTotalSub;
    private TextView mPlusOnePill;
    private ImageView mTimerDeleteBtn;
    private ImageView mTimerResetBtn;
    private FrameLayout mTimerPlayFab;
    private ImageView mTimerPlayIc;
    private boolean mTimerModeActive = false; // false = keypad setup, true = ring active/paused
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
            mHandler.postDelayed(this, 120L);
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
        header.setPadding(12, 4, 12, 2);
        mTitle = new TextView(this);
        mTitle.setTypeface(mBold);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16.5f);
        mTitle.setTextColor(INK);
        mTitle.setIncludeFontPadding(false);
        header.addView(mTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));

        // Center body (320 - 19 status - 28 header - 42 nav = 231px usable!)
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
        attachPressScale(mAddFab, 0.90f);
        mAddFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAlarmDialog(null); }
        });
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(38, 38, Gravity.BOTTOM | Gravity.RIGHT);
        fabLp.setMargins(0, 0, 12, 10);
        body.addView(mAddFab, fabLp);

        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // M3 Bottom Navigation Bar with smooth sliding indicator pill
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
                @Override public void onClick(View v) { selectTab(idx, true); }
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

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String a = intent.getAction();
        if (AlarmClock.ACTION_SET_TIMER.equals(a) || "android.intent.action.SHOW_TIMERS".equals(a)) {
            mTab = TAB_TIMER;
            int len = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1);
            if (len > 0) {
                mTimerTotalMs = len * 1000L;
                mTimerRemainMs = mTimerTotalMs;
                mTimerModeActive = true;
                mTimerRun = false;
            }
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
        syncNavIndicator(false);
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

    private View buildTimerPage() {
        FrameLayout wrap = new FrameLayout(this);

        // 1) Pixel-style `00h 00m 00s` numeric keypad setup (fits 212px inside 231px!)
        mTimerSetupBox = new LinearLayout(this);
        mTimerSetupBox.setOrientation(LinearLayout.VERTICAL);
        mTimerSetupBox.setBackgroundColor(WINDOW);
        mTimerSetupBox.setGravity(Gravity.CENTER_HORIZONTAL);
        mTimerSetupBox.setPadding(12, 2, 12, 6);

        LinearLayout dispRow = new LinearLayout(this);
        dispRow.setOrientation(LinearLayout.HORIZONTAL);
        dispRow.setGravity(Gravity.CENTER);
        mTimerInputView = new TextView(this);
        mTimerInputView.setTypeface(mBold);
        mTimerInputView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
        mTimerInputView.setIncludeFontPadding(false);
        mTimerInputView.setGravity(Gravity.CENTER);
        dispRow.addView(mTimerInputView, new LinearLayout.LayoutParams(0, 32, 1f));
        mTimerSetupBox.addView(dispRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 34));

        String[][] rows = {
                { "1", "2", "3" },
                { "4", "5", "6" },
                { "7", "8", "9" },
                { "00", "0", "DEL" }
        };
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 30);
            rlp.topMargin = 4;
            for (int c = 0; c < 3; c++) {
                final String k = rows[r][c];
                if ("DEL".equals(k)) {
                    mTimerBsBtn = new ImageView(this);
                    mTimerBsBtn.setImageResource(R.drawable.ic_backspace);
                    mTimerBsBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                    mTimerBsBtn.setPadding(7, 7, 7, 7);
                    mTimerBsBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
                    attachPressScale(mTimerBsBtn, 0.90f);
                    mTimerBsBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            if (mTimerEntry.length() > 0) {
                                mTimerEntry.deleteCharAt(mTimerEntry.length() - 1);
                                updateTimerInputView();
                            }
                        }
                    });
                    mTimerBsBtn.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            mTimerEntry.setLength(0);
                            updateTimerInputView();
                            return true;
                        }
                    });
                    LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    row.addView(mTimerBsBtn, kl);
                    mTimerKeys.add(mTimerBsBtn);
                } else {
                    TextView tv = new TextView(this);
                    tv.setText(k);
                    tv.setTypeface(mBold);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, "00".equals(k) ? 13f : 15f);
                    tv.setTextColor(INK);
                    tv.setGravity(Gravity.CENTER);
                    tv.setIncludeFontPadding(false);
                    attachPressScale(tv, 0.90f);
                    tv.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            appendTimerDigits(k);
                        }
                    });
                    LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    kl.rightMargin = 6;
                    row.addView(tv, kl);
                    mTimerKeys.add(tv);
                }
            }
            mTimerSetupBox.addView(row, rlp);
        }

        mTimerStartBtn = new LinearLayout(this);
        mTimerStartBtn.setGravity(Gravity.CENTER);
        attachPressScale(mTimerStartBtn, 0.91f);
        mTimerStartIc = new ImageView(this);
        mTimerStartIc.setImageResource(R.drawable.ic_play);
        mTimerStartBtn.addView(mTimerStartIc, new LinearLayout.LayoutParams(16, 16));
        mTimerStartBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long ms = parseTimerEntryMs();
                if (ms <= 0L) {
                    Toast.makeText(ClockActivity.this, "Enter a duration", Toast.LENGTH_SHORT).show();
                    return;
                }
                mTimerTotalMs = ms;
                mTimerRemainMs = ms;
                mTimerEndRt = SystemClock.elapsedRealtime() + ms;
                mTimerRun = true;
                switchTimerMode(true, true);
                syncTickers();
            }
        });
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(68, 32);
        stLp.topMargin = 10;
        mTimerSetupBox.addView(mTimerStartBtn, stLp);
        wrap.addView(mTimerSetupBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2) Running / Paused circular progress ring (fits ~204px inside 231px -> zero clipping!)
        mTimerRunBox = new LinearLayout(this);
        mTimerRunBox.setOrientation(LinearLayout.VERTICAL);
        mTimerRunBox.setBackgroundColor(WINDOW);
        mTimerRunBox.setGravity(Gravity.CENTER_HORIZONTAL);
        mTimerRunBox.setPadding(10, 4, 10, 6);

        FrameLayout ringWrap = new FrameLayout(this);
        mTimerRing = new RingView(this);
        ringWrap.addView(mTimerRing, new FrameLayout.LayoutParams(110, 110, Gravity.CENTER));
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
        inside.addView(mTimerDigits, new LinearLayout.LayoutParams(92, ViewGroup.LayoutParams.WRAP_CONTENT));
        mTimerTotalSub = new TextView(this);
        mTimerTotalSub.setTypeface(mNorm);
        mTimerTotalSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.5f);
        mTimerTotalSub.setTextColor(INK2);
        mTimerTotalSub.setIncludeFontPadding(false);
        mTimerTotalSub.setSingleLine(true);
        mTimerTotalSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(92, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = 3;
        inside.addView(mTimerTotalSub, subLp);
        ringWrap.addView(inside, new FrameLayout.LayoutParams(
                94, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        mTimerRunBox.addView(ringWrap, new LinearLayout.LayoutParams(112, 112));

        // Action pills row: Delete | +1:00 | Reset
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
                mTimerRun = false;
                mTimerRemainMs = 0L;
                syncTickers();
                switchTimerMode(false, true);
            }
        });
        mid.addView(mTimerDeleteBtn, new LinearLayout.LayoutParams(28, 28));

        mid.addView(new View(this), new LinearLayout.LayoutParams(10, 1));

        mPlusOnePill = makePill("+1:00", 10.5f, CARD, PILL_PRS, INK);
        mPlusOnePill.setPadding(12, 0, 12, 0);
        attachPressScale(mPlusOnePill, 0.91f);
        mPlusOnePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mTimerRemainMs += 60000L;
                mTimerTotalMs = Math.max(mTimerTotalMs + (mTimerRun ? 60000L : 0L), mTimerRemainMs);
                if (mTimerRun) mTimerEndRt += 60000L;
                updateTimerUi();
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
                mTimerRun = false;
                mTimerRemainMs = mTimerTotalMs;
                syncTickers();
                updateTimerUi();
            }
        });
        mid.addView(mTimerResetBtn, new LinearLayout.LayoutParams(28, 28));
        mTimerRunBox.addView(mid, ml);

        // Morphing Pause / Resume FAB pill (width & corner radius animate!)
        mTimerPlayFab = new FrameLayout(this);
        mTimerPlayIc = new ImageView(this);
        mTimerPlayIc.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mTimerPlayFab.addView(mTimerPlayIc, new FrameLayout.LayoutParams(18, 18, Gravity.CENTER));
        attachPressScale(mTimerPlayFab, 0.91f);
        mTimerPlayFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mTimerRun) {
                    mTimerRemainMs = Math.max(0L, mTimerEndRt - SystemClock.elapsedRealtime());
                    mTimerRun = false;
                } else {
                    if (mTimerRemainMs <= 0L) mTimerRemainMs = mTimerTotalMs > 0L ? mTimerTotalMs : 60000L;
                    mTimerEndRt = SystemClock.elapsedRealtime() + mTimerRemainMs;
                    mTimerRun = true;
                }
                syncTickers();
                morphTimerFab(true);
                updateTimerUi();
            }
        });
        mTimerRunBox.addView(mTimerPlayFab, new LinearLayout.LayoutParams(68, 36));
        wrap.addView(mTimerRunBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        updateTimerInputView();
        switchTimerMode(mTimerModeActive, false);
        updateTimerUi();
        return wrap;
    }

    private void appendTimerDigits(String k) {
        if (mTimerEntry.length() == 0 && (k.equals("0") || k.equals("00"))) return;
        for (int i = 0; i < k.length(); i++) {
            if (mTimerEntry.length() < 6) mTimerEntry.append(k.charAt(i));
        }
        updateTimerInputView();
    }

    private long parseTimerEntryMs() {
        String padded = "000000" + mTimerEntry.toString();
        padded = padded.substring(padded.length() - 6);
        int h = Integer.parseInt(padded.substring(0, 2));
        int m = Integer.parseInt(padded.substring(2, 4));
        int s = Integer.parseInt(padded.substring(4, 6));
        return (h * 3600L + m * 60L + s) * 1000L;
    }

    private void updateTimerInputView() {
        String padded = "000000" + mTimerEntry.toString();
        padded = padded.substring(padded.length() - 6);
        String text = padded.substring(0, 2) + "h " + padded.substring(2, 4) + "m " + padded.substring(4, 6) + "s";
        SpannableString sp = new SpannableString(text);
        int typedLen = mTimerEntry.length();
        // Color active digits in primary ink, leading zeros in dim
        int[] digitPos = { 0, 1, 4, 5, 8, 9 };
        int firstActive = 6 - typedLen;
        for (int i = 0; i < 6; i++) {
            int col = i >= firstActive ? INK : DIM_DIGIT;
            sp.setSpan(new ForegroundColorSpan(col), digitPos[i], digitPos[i] + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        sp.setSpan(new ForegroundColorSpan(firstActive <= 1 ? mAccent : DIM_DIGIT), 2, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new ForegroundColorSpan(firstActive <= 3 ? mAccent : DIM_DIGIT), 6, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new ForegroundColorSpan(firstActive <= 5 ? mAccent : DIM_DIGIT), 10, 11, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        mTimerInputView.setText(sp);

        boolean hasVal = typedLen > 0;
        mTimerStartBtn.setBackground(pillSel(hasVal ? mAccent : PILL,
                hasVal ? mix(mAccent, 0xFFFFFFFF, 0.22f) : PILL_PRS, 16f));
        mTimerStartIc.setColorFilter(hasVal ? mAccentOn : HINT, PorterDuff.Mode.SRC_IN);
    }

    private void switchTimerMode(boolean active, boolean animate) {
        mTimerModeActive = active;
        long dur = animMs(200L);
        if (!animate || dur <= 0L) {
            mTimerSetupBox.setVisibility(active ? View.GONE : View.VISIBLE);
            mTimerRunBox.setVisibility(active ? View.VISIBLE : View.GONE);
            mTimerSetupBox.setAlpha(1f);
            mTimerRunBox.setAlpha(1f);
            mTimerSetupBox.setTranslationX(0f);
            mTimerRunBox.setTranslationX(0f);
            morphTimerFab(false);
            updateTimerUi();
            return;
        }
        final View show = active ? mTimerRunBox : mTimerSetupBox;
        final View hide = active ? mTimerSetupBox : mTimerRunBox;
        int dir = active ? 1 : -1;
        hide.animate().cancel();
        show.animate().cancel();
        show.setVisibility(View.VISIBLE);
        show.setAlpha(0f);
        show.setTranslationX(dir * 20f);
        show.animate().alpha(1f).translationX(0f).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        hide.animate().alpha(0f).translationX(-dir * 16f).setDuration(animMs(150L))
                .withEndAction(new Runnable() {
                    @Override public void run() { hide.setVisibility(View.GONE); hide.setTranslationX(0f); }
                }).start();
        morphTimerFab(false);
        updateTimerUi();
    }

    private void morphTimerFab(boolean animate) {
        final int targetW = mTimerRun ? 82 : 64;
        final float targetR = mTimerRun ? 11f : 18f;
        final int bgCol = mTimerRun ? mix(CARD, mAccent, 0.30f) : mAccent;
        final int fgCol = mTimerRun ? mAccent : mAccentOn;
        mTimerPlayIc.setImageResource(mTimerRun ? R.drawable.ic_pause : R.drawable.ic_play);
        mTimerPlayIc.setColorFilter(fgCol, PorterDuff.Mode.SRC_IN);

        long dur = animMs(190L);
        if (!animate || dur <= 0L) {
            ViewGroup.LayoutParams lp = mTimerPlayFab.getLayoutParams();
            lp.width = targetW;
            mTimerPlayFab.setLayoutParams(lp);
            mTimerPlayFab.setBackground(pillSel(bgCol, mix(bgCol, 0xFFFFFFFF, 0.16f), targetR));
            return;
        }
        final int startW = mTimerPlayFab.getWidth() > 0 ? mTimerPlayFab.getWidth() : targetW;
        final float startR = mTimerRun ? 18f : 11f;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(dur);
        va.setInterpolator(new DecelerateInterpolator(2.0f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator anim) {
                float t = (Float) anim.getAnimatedValue();
                ViewGroup.LayoutParams lp = mTimerPlayFab.getLayoutParams();
                lp.width = Math.round(startW + (targetW - startW) * t);
                mTimerPlayFab.setLayoutParams(lp);
                float r = startR + (targetR - startR) * t;
                mTimerPlayFab.setBackground(pillSel(bgCol, mix(bgCol, 0xFFFFFFFF, 0.16f), r));
            }
        });
        va.start();
    }

    private View buildStopwatchPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(10, 4, 10, 4);

        FrameLayout ringWrap = new FrameLayout(this);
        mSwRing = new RingView(this);
        ringWrap.addView(mSwRing, new FrameLayout.LayoutParams(106, 106, Gravity.CENTER));
        mSwDigits = new TextView(this);
        mSwDigits.setTypeface(mBold);
        mSwDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15.5f);
        mSwDigits.setTextColor(INK);
        mSwDigits.setIncludeFontPadding(false);
        mSwDigits.setGravity(Gravity.CENTER);
        ringWrap.addView(mSwDigits, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        page.addView(ringWrap, new LinearLayout.LayoutParams(108, 108));

        LinearLayout ctrls = new LinearLayout(this);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        clp.topMargin = 6;
        clp.bottomMargin = 6;

        mSwLapBtn = makePill("Reset", 11f, PILL, PILL_PRS, INK);
        attachPressScale(mSwLapBtn, 0.92f);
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
        attachPressScale(mSwStartBtn, 0.92f);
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

    private void selectTab(int t, boolean animate) {
        int prev = mTab;
        mTab = t;
        String[] titles = { "Alarm", "Clock", "Timer", "Stopwatch" };
        mTitle.setText(titles[t]);
        mAddFab.setVisibility(t == TAB_ALARM ? View.VISIBLE : View.GONE);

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
                } else {
                    p.setAlpha(1f);
                    p.setTranslationX(0f);
                }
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
            final boolean expanded = (a.id == mExpandedAlarmId);
            final LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(roundRect(CARD, 13f, a.enabled ? mix(OUTLINE, mAccent, 0.35f) : OUTLINE, 1));
            card.setPadding(10, 7, 10, 7);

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
            timeCol.addView(tv);
            TextView meta = new TextView(this);
            meta.setText(a.label + " \u00b7 " + formatDaysSummary(a.days));
            meta.setTypeface(mNorm);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            meta.setTextColor(HINT);
            meta.setIncludeFontPadding(false);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ml.topMargin = 2;
            timeCol.addView(meta, ml);
            top.addView(timeCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final ImageView chev = new ImageView(this);
            chev.setImageResource(R.drawable.ic_chevron_down);
            chev.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
            chev.setRotation(expanded ? 180f : 0f);
            chev.setPadding(4, 4, 4, 4);
            top.addView(chev, new LinearLayout.LayoutParams(20, 20));

            final M3Switch sw = new M3Switch(this, a.enabled, mAccent, mAccentOn);
            sw.setAnimDuration(animMs(210L));
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean next = !a.enabled;
                    sw.setChecked(next, true);
                    List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                    for (AlarmStore.Alarm x : all) if (x.id == a.id) x.enabled = next;
                    AlarmStore.saveAll(ClockActivity.this, all);
                    a.enabled = next;
                    card.setBackground(roundRect(CARD, 13f, next ? mix(OUTLINE, mAccent, 0.35f) : OUTLINE, 1));
                }
            });
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(36, 21);
            swLp.leftMargin = 6;
            top.addView(sw, swLp);
            card.addView(top);

            // Expandable detail tray (day chips + Edit / Delete)
            final LinearLayout extra = new LinearLayout(this);
            extra.setOrientation(LinearLayout.VERTICAL);
            extra.setVisibility(expanded ? View.VISIBLE : View.GONE);

            LinearLayout days = new LinearLayout(this);
            days.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = 7;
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
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(19, 19);
                plp.rightMargin = 4;
                days.addView(pill, plp);
            }
            extra.addView(days, dlp);

            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setGravity(Gravity.RIGHT);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 24);
            al.topMargin = 6;
            TextView editBtn = makePill("Edit", 9.2f, PILL, PILL_PRS, mAccent);
            editBtn.setPadding(10, 0, 10, 0);
            editBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAlarmDialog(a); }
            });
            acts.addView(editBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 22));
            acts.addView(new View(this), new LinearLayout.LayoutParams(6, 1));
            TextView delBtn = makePill("Delete", 9.2f, PILL, PILL_PRS, 0xFFF28B82);
            delBtn.setPadding(10, 0, 10, 0);
            delBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmDelete(a); }
            });
            acts.addView(delBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 22));
            extra.addView(acts, al);
            card.addView(extra);

            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean willExpand = (mExpandedAlarmId != a.id);
                    mExpandedAlarmId = willExpand ? a.id : -1;
                    long dur = animMs(180L);
                    if (dur > 0L) {
                        chev.animate().rotation(willExpand ? 180f : 0f).setDuration(dur).start();
                        extra.setVisibility(willExpand ? View.VISIBLE : View.GONE);
                        if (willExpand) {
                            extra.setAlpha(0f);
                            extra.setTranslationY(-6f);
                            extra.animate().alpha(1f).translationY(0f).setDuration(dur)
                                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
                        }
                    }
                    refreshAlarms();
                }
            });
            attachPressScale(card, 0.975f);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = 6;
            mAlarmList.addView(card, clp);
        }
    }

    private String formatDaysSummary(int mask) {
        if (mask == AlarmStore.ALL_DAYS) return "Every day";
        if (mask == AlarmStore.WEEKDAYS) return "Weekdays";
        if (mask == 0) return "Once";
        String[] shortD = { "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun" };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((mask & (1 << i)) != 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(shortD[i]);
            }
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
                                if (x.id == edit.id) {
                                    x.hour = hour24;
                                    x.minute = minute;
                                    x.enabled = true;
                                    x.days = daysMask;
                                    x.label = label;
                                }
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
        } else {
            mNextAlarmChip.setVisibility(View.GONE);
        }
    }

    private void updateTimerUi() {
        long secTotal = (mTimerRemainMs + 999L) / 1000L;
        long h = secTotal / 3600L, m = (secTotal % 3600L) / 60L, s = secTotal % 60L;
        if (h > 0) {
            mTimerDigits.setText(String.format(Locale.US, "%d:%02d:%02d", h, m, s));
            mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18.5f);
        } else {
            mTimerDigits.setText(String.format(Locale.US, "%02d:%02d", m, s));
            mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f);
        }
        long totSec = (mTimerTotalMs + 999L) / 1000L;
        long th = totSec / 3600L, tm = (totSec % 3600L) / 60L, ts = totSec % 60L;
        mTimerTotalSub.setText(th > 0 ? String.format(Locale.US, "%dh %02dm", th, tm)
                : String.format(Locale.US, "%02d:%02d total", tm, ts));
        float frac = mTimerTotalMs > 0 ? Math.max(0f, Math.min(1f, mTimerRemainMs / (float) mTimerTotalMs)) : 0f;
        mTimerRing.setState(frac, mTimerRun ? mAccent : mix(mAccent, HINT, 0.45f));
        mPlusOnePill.setBackground(pillSel(mix(CARD, mAccent, 0.22f), mix(CARD, mAccent, 0.36f), 14f));
        mPlusOnePill.setTextColor(mAccent);
        morphTimerFab(false);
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
        mSwStartBtn.setBackground(pillSel(mAccent, mix(mAccent, 0xFFFFFFFF, 0.20f), 15f));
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
        mActiveNavBar.setBackground(roundRect(mix(CARD, mAccent, 0.28f), 10f, 0, 0));
        int keyPrs = mix(PILL, mAccent, 0.26f);
        for (View k : mTimerKeys) k.setBackground(pillSel(PILL, keyPrs, 15f));
        updateTimerInputView();
        styleNav();
        if (mTab == TAB_ALARM) refreshAlarms();
        if (mTab == TAB_CLOCK) updateClockTab();
        if (mTab == TAB_TIMER) updateTimerUi();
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
        if (!animate || dur <= 0L) {
            mActiveNavBar.setTranslationX(targetX);
            mActiveNavBar.setScaleX(1f);
            return;
        }
        mActiveNavBar.animate().cancel();
        mActiveNavBar.animate().translationX(targetX).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(2.1f)).start();
        ValueAnimator pulse = ValueAnimator.ofFloat(0.72f, 1f);
        pulse.setDuration(dur);
        pulse.setInterpolator(new OvershootInterpolator(1.1f));
        pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mActiveNavBar.setScaleX((Float) va.getAnimatedValue());
            }
        });
        pulse.start();
    }

    private void attachPressScale(final View v, final float pressedScale) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                long downDur = animMs(60L);
                long upDur = animMs(120L);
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
        try {
            return Math.max(0f, Math.min(2f, Settings.Global.getFloat(cr, "animator_duration_scale")));
        } catch (Throwable ignored) {
            try { return Math.max(0f, Math.min(2f, Float.parseFloat(getStr(cr, "tassve_anim_scale", "0.5")))); }
            catch (Throwable ignored2) { return 0.5f; }
        }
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
        tv.setIncludeFontPadding(false);
        tv.setBackground(pillSel(fill, prs, 15f));
        return tv;
    }

    private static StateListDrawable ovalSel(int n, int p) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable gp = new GradientDrawable(); gp.setShape(GradientDrawable.OVAL); gp.setColor(p);
        GradientDrawable gn = new GradientDrawable(); gn.setShape(GradientDrawable.OVAL); gn.setColor(n);
        s.addState(new int[] { android.R.attr.state_pressed }, gp);
        s.addState(new int[] {}, gn);
        return s;
    }

    private static StateListDrawable pillSel(int n, int p, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, roundRect(p, r, 0, 0));
        s.addState(new int[] {}, roundRect(n, r, 0, 0));
        return s;
    }

    private static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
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
            mP.setStrokeWidth(6.5f);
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
}
