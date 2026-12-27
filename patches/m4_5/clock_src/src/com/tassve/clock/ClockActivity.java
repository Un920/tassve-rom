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
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ultra-lean zero-dependency Mini Pixel Clock for 240x320 LDPI:
 *  - Alarm tab: rounded #1D1B24 alarm cards, pill switches, AlarmManager.setExact,
 *    updates Settings.System.NEXT_ALARM_FORMATTED live for TassVELauncher At a Glance.
 *  - Timer tab: circular progress arc, quick presets, Start/Pause/Reset pills.
 *  - Stopwatch tab: MM:SS.cc readout, Start/Pause/Lap/Reset pills, scrollable laps.
 *  - Live com.tassve.ACTION_THEME_CHANGED accent support, zero idle battery drain.
 */
public final class ClockActivity extends Activity {
    private static final String ACTION_THEME_CHANGED = "com.tassve.ACTION_THEME_CHANGED";
    private static final String KEY_ACCENT = "tassve_accent_color";
    private static final String KEY_ACCENT_ON = "tassve_accent_on_color";
    private static final String DEFAULT_ACCENT = "#D0BCFF";
    private static final String DEFAULT_ACCENT_ON = "#381E72";

    private static final int SURFACE_WINDOW = 0xFF121116;
    private static final int SURFACE_CARD = 0xFF1D1B24;
    private static final int SURFACE_PILL = 0xFF2B2933;
    private static final int SURFACE_PILL_PRS = 0xFF3A3746;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int INK_HINT = 0xFF847F90;
    private static final int INK_ERROR = 0xFFFFB4AB;

    private static final int TAB_ALARM = 0;
    private static final int TAB_TIMER = 1;
    private static final int TAB_STOPWATCH = 2;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private int mTab = TAB_ALARM;

    private Typeface mBold;
    private Typeface mNormal;
    private final Handler mHandler = new Handler();

    // Header & tabs
    private TextView mTitleView;
    private TextView mAddAlarmBtn;
    private final LinearLayout[] mTabPills = new LinearLayout[3];
    private final ImageView[] mTabIcons = new ImageView[3];
    private final TextView[] mTabLabels = new TextView[3];
    private final View[] mTabPages = new View[3];

    // Alarm tab
    private LinearLayout mAlarmList;
    private TextView mAlarmEmpty;

    // Timer tab
    private RingProgressView mTimerRing;
    private TextView mTimerDigits;
    private TextView mTimerStartBtn;
    private TextView mTimerResetBtn;
    private long mTimerTotalMs = 60000L;
    private long mTimerRemainMs = 60000L;
    private long mTimerEndRealtime = 0L;
    private boolean mTimerRunning = false;
    private final List<TextView> mPresetBtns = new ArrayList<TextView>();

    // Stopwatch tab
    private TextView mSwDigits;
    private TextView mSwStartBtn;
    private TextView mSwLapResetBtn;
    private LinearLayout mLapList;
    private long mSwBaseRealtime = 0L;
    private long mSwAccumMs = 0L;
    private boolean mSwRunning = false;
    private final List<Long> mLaps = new ArrayList<Long>();

    private boolean mVisible = false;
    private boolean mRegistered = false;

    private final BroadcastReceiver mThemeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadTheme(intent);
            applyTheme();
        }
    };

    private final Runnable mTimerTick = new Runnable() {
        @Override
        public void run() {
            if (!mTimerRunning || !mVisible) return;
            long rem = mTimerEndRealtime - SystemClock.elapsedRealtime();
            if (rem <= 0L) {
                mTimerRemainMs = 0L;
                mTimerRunning = false;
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
        @Override
        public void run() {
            if (!mSwRunning || !mVisible) return;
            updateStopwatchDigits();
            mHandler.postDelayed(this, 50L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNormal = Typeface.create("sans-serif", Typeface.NORMAL);
        loadTheme(null);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE_WINDOW);

        // Compact flat header (34px)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(12, 4, 10, 4);
        mTitleView = new TextView(this);
        mTitleView.setTypeface(mBold);
        mTitleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f);
        mTitleView.setTextColor(INK_PRIMARY);
        header.addView(mTitleView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        mAddAlarmBtn = new TextView(this);
        mAddAlarmBtn.setText("+");
        mAddAlarmBtn.setTypeface(mBold);
        mAddAlarmBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        mAddAlarmBtn.setGravity(Gravity.CENTER);
        mAddAlarmBtn.setIncludeFontPadding(false);
        mAddAlarmBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAlarmDialog(null);
            }
        });
        header.addView(mAddAlarmBtn, new LinearLayout.LayoutParams(32, 24));
        root.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 36));

        // Content container
        FrameLayout content = new FrameLayout(this);
        mTabPages[TAB_ALARM] = buildAlarmPage();
        mTabPages[TAB_TIMER] = buildTimerPage();
        mTabPages[TAB_STOPWATCH] = buildStopwatchPage();
        for (View p : mTabPages) {
            content.addView(p, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        root.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Subtle top divider + 3-tab bottom pill nav bar (46px)
        View div = new View(this);
        div.setBackgroundColor(0xFF23202E);
        root.addView(div, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(SURFACE_WINDOW);
        nav.setPadding(6, 4, 6, 4);
        String[] labels = new String[] { "Alarm", "Timer", "Stopwatch" };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(2, 3, 2, 2);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tab.addView(iv, new LinearLayout.LayoutParams(16, 16));
            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTypeface(mBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
            tv.setSingleLine(true);
            tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = 2;
            tab.addView(tv, tlp);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectTab(idx);
                }
            });
            mTabPills[i] = tab;
            mTabIcons[i] = iv;
            mTabLabels[i] = tv;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i < 2) lp.rightMargin = 4;
            nav.addView(tab, lp);
        }
        root.addView(nav, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 46));

        setContentView(root);
        handleIntentTab(getIntent());
        applyTheme();
        selectTab(mTab);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntentTab(intent);
        selectTab(mTab);
    }

    private void handleIntentTab(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (AlarmClock.ACTION_SET_TIMER.equals(action) || "android.intent.action.SHOW_TIMERS".equals(action)) {
            mTab = TAB_TIMER;
            int len = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1);
            if (len > 0) {
                mTimerTotalMs = len * 1000L;
                mTimerRemainMs = mTimerTotalMs;
                mTimerRunning = false;
            }
        } else if (AlarmClock.ACTION_SHOW_ALARMS.equals(action) || AlarmClock.ACTION_SET_ALARM.equals(action)) {
            mTab = TAB_ALARM;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        mVisible = true;
        if (!mRegistered) {
            registerReceiver(mThemeReceiver, new IntentFilter(ACTION_THEME_CHANGED));
            mRegistered = true;
        }
        loadTheme(null);
        applyTheme();
        refreshAlarms();
        syncTickers();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mVisible = false;
        mHandler.removeCallbacks(mTimerTick);
        mHandler.removeCallbacks(mSwTick);
        if (mRegistered) {
            try {
                unregisterReceiver(mThemeReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mRegistered = false;
        }
    }

    private View buildAlarmPage() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(10, 4, 10, 10);

        mAlarmList = new LinearLayout(this);
        mAlarmList.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(mAlarmList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        mAlarmEmpty = new TextView(this);
        mAlarmEmpty.setText("No alarms set.\nTap + to add an alarm.");
        mAlarmEmpty.setTypeface(mNormal);
        mAlarmEmpty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        mAlarmEmpty.setTextColor(INK_HINT);
        mAlarmEmpty.setGravity(Gravity.CENTER);
        mAlarmEmpty.setPadding(12, 48, 12, 48);
        wrap.addView(mAlarmEmpty, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        sv.addView(wrap);
        return sv;
    }

    private View buildTimerPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(10, 6, 10, 8);

        FrameLayout ringWrap = new FrameLayout(this);
        mTimerRing = new RingProgressView(this);
        ringWrap.addView(mTimerRing, new FrameLayout.LayoutParams(126, 126, Gravity.CENTER));
        mTimerDigits = new TextView(this);
        mTimerDigits.setTypeface(mBold);
        mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        mTimerDigits.setTextColor(INK_PRIMARY);
        mTimerDigits.setGravity(Gravity.CENTER);
        ringWrap.addView(mTimerDigits, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(128, 128);
        rlp.bottomMargin = 8;
        page.addView(ringWrap, rlp);

        // Quick preset pills
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setGravity(Gravity.CENTER);
        int[] secs = new int[] { 30, 60, 300, 600 };
        String[] pNames = new String[] { "+30s", "+1m", "+5m", "10m" };
        for (int i = 0; i < secs.length; i++) {
            final int s = secs[i];
            final boolean isSet = (i == 3);
            TextView pill = makePillButton(pNames[i], 10.5f, SURFACE_CARD, SURFACE_PILL_PRS, INK_SECONDARY);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSet) {
                        mTimerRunning = false;
                        mTimerTotalMs = s * 1000L;
                        mTimerRemainMs = mTimerTotalMs;
                    } else if (!mTimerRunning) {
                        mTimerRemainMs += s * 1000L;
                        mTimerTotalMs = Math.max(mTimerTotalMs, mTimerRemainMs);
                        if (mTimerRemainMs == s * 1000L) mTimerTotalMs = mTimerRemainMs;
                    }
                    syncTickers();
                    updateTimerUi();
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, 26, 1f);
            if (i < secs.length - 1) plp.rightMargin = 4;
            presets.addView(pill, plp);
            mPresetBtns.add(pill);
        }
        LinearLayout.LayoutParams preLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 26);
        preLp.bottomMargin = 10;
        page.addView(presets, preLp);

        // Control pills
        LinearLayout ctrls = new LinearLayout(this);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        mTimerResetBtn = makePillButton("Reset", 12.5f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        mTimerResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mTimerRunning = false;
                mTimerRemainMs = mTimerTotalMs;
                syncTickers();
                updateTimerUi();
            }
        });
        ctrls.addView(mTimerResetBtn, new LinearLayout.LayoutParams(0, 34, 1f));
        View gap = new View(this);
        ctrls.addView(gap, new LinearLayout.LayoutParams(8, 1));
        mTimerStartBtn = makePillButton("Start", 12.5f, mAccent, mAccent, mAccentOn);
        mTimerStartBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mTimerRunning) {
                    mTimerRemainMs = Math.max(0L, mTimerEndRealtime - SystemClock.elapsedRealtime());
                    mTimerRunning = false;
                } else {
                    if (mTimerRemainMs <= 0L) mTimerRemainMs = mTimerTotalMs;
                    if (mTimerRemainMs <= 0L) mTimerRemainMs = mTimerTotalMs = 60000L;
                    mTimerEndRealtime = SystemClock.elapsedRealtime() + mTimerRemainMs;
                    mTimerRunning = true;
                }
                syncTickers();
                updateTimerUi();
            }
        });
        ctrls.addView(mTimerStartBtn, new LinearLayout.LayoutParams(0, 34, 1.3f));
        page.addView(ctrls, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 34));

        updateTimerUi();
        return page;
    }

    private View buildStopwatchPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(10, 8, 10, 6);

        mSwDigits = new TextView(this);
        mSwDigits.setTypeface(mBold);
        mSwDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 29f);
        mSwDigits.setTextColor(INK_PRIMARY);
        mSwDigits.setGravity(Gravity.CENTER);
        mSwDigits.setIncludeFontPadding(false);
        mSwDigits.setBackground(roundRect(SURFACE_CARD, 14, OUTLINE, 1));
        mSwDigits.setPadding(8, 8, 8, 8);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 68);
        dlp.bottomMargin = 10;
        page.addView(mSwDigits, dlp);

        LinearLayout ctrls = new LinearLayout(this);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        mSwLapResetBtn = makePillButton("Reset", 12.5f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        mSwLapResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mSwRunning) {
                    long elapsed = mSwAccumMs + (SystemClock.elapsedRealtime() - mSwBaseRealtime);
                    mLaps.add(0, elapsed);
                    if (mLaps.size() > 20) mLaps.remove(mLaps.size() - 1);
                    rebuildLapList();
                } else {
                    mSwAccumMs = 0L;
                    mLaps.clear();
                    rebuildLapList();
                    updateStopwatchDigits();
                }
            }
        });
        ctrls.addView(mSwLapResetBtn, new LinearLayout.LayoutParams(0, 34, 1f));
        View gap = new View(this);
        ctrls.addView(gap, new LinearLayout.LayoutParams(8, 1));
        mSwStartBtn = makePillButton("Start", 12.5f, mAccent, mAccent, mAccentOn);
        mSwStartBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mSwRunning) {
                    mSwAccumMs += SystemClock.elapsedRealtime() - mSwBaseRealtime;
                    mSwRunning = false;
                } else {
                    mSwBaseRealtime = SystemClock.elapsedRealtime();
                    mSwRunning = true;
                }
                syncTickers();
                updateStopwatchControls();
            }
        });
        ctrls.addView(mSwStartBtn, new LinearLayout.LayoutParams(0, 34, 1.3f));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 34);
        clp.bottomMargin = 8;
        page.addView(ctrls, clp);

        ScrollView lapScroll = new ScrollView(this);
        lapScroll.setVerticalScrollBarEnabled(false);
        mLapList = new LinearLayout(this);
        mLapList.setOrientation(LinearLayout.VERTICAL);
        lapScroll.addView(mLapList);
        page.addView(lapScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        updateStopwatchDigits();
        updateStopwatchControls();
        return page;
    }

    private void selectTab(int tab) {
        mTab = tab;
        String[] titles = new String[] { "Alarm", "Timer", "Stopwatch" };
        mTitleView.setText(titles[tab]);
        mAddAlarmBtn.setVisibility(tab == TAB_ALARM ? View.VISIBLE : View.INVISIBLE);
        for (int i = 0; i < 3; i++) {
            mTabPages[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
        }
        styleTabBar();
        syncTickers();
        if (tab == TAB_ALARM) refreshAlarms();
        if (tab == TAB_TIMER) updateTimerUi();
        if (tab == TAB_STOPWATCH) {
            updateStopwatchDigits();
            updateStopwatchControls();
        }
    }

    private void syncTickers() {
        mHandler.removeCallbacks(mTimerTick);
        mHandler.removeCallbacks(mSwTick);
        if (!mVisible) return;
        if (mTab == TAB_TIMER && mTimerRunning) {
            mHandler.post(mTimerTick);
        }
        if (mTab == TAB_STOPWATCH && mSwRunning) {
            mHandler.post(mSwTick);
        }
    }

    private void refreshAlarms() {
        List<AlarmStore.Alarm> list = AlarmStore.loadAll(this);
        mAlarmList.removeAllViews();
        if (list.isEmpty()) {
            mAlarmEmpty.setVisibility(View.VISIBLE);
            return;
        }
        mAlarmEmpty.setVisibility(View.GONE);
        for (final AlarmStore.Alarm a : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(roundRect(SURFACE_CARD, 14, a.enabled ? mix(OUTLINE, mAccent, 0.35f) : OUTLINE, 1));
            card.setPadding(12, 8, 10, 8);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAlarmDialog(a);
                }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    confirmDeleteAlarm(a);
                    return true;
                }
            });

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            TextView timeTv = new TextView(this);
            timeTv.setText(AlarmStore.formatTime(this, a.hour, a.minute));
            timeTv.setTypeface(mBold);
            timeTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
            timeTv.setTextColor(a.enabled ? INK_PRIMARY : INK_SECONDARY);
            timeTv.setIncludeFontPadding(false);
            textCol.addView(timeTv);

            TextView metaTv = new TextView(this);
            metaTv.setText(a.label + (a.repeatDaily ? " · Daily" : " · Once"));
            metaTv.setTypeface(mNormal);
            metaTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            metaTv.setTextColor(a.enabled ? mix(INK_SECONDARY, mAccent, 0.25f) : INK_HINT);
            metaTv.setSingleLine(true);
            textCol.addView(metaTv);

            card.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            // Pill switch toggle
            final SwitchPillView sw = new SwitchPillView(this, a.enabled, mAccent, mAccentOn);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                    for (AlarmStore.Alarm item : all) {
                        if (item.id == a.id) {
                            item.enabled = !item.enabled;
                            break;
                        }
                    }
                    AlarmStore.saveAll(ClockActivity.this, all);
                    refreshAlarms();
                }
            });
            card.addView(sw, new LinearLayout.LayoutParams(34, 20));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = 6;
            mAlarmList.addView(card, clp);
        }
    }

    private void showAlarmDialog(final AlarmStore.Alarm editing) {
        final int[] hm = new int[] {
                editing != null ? editing.hour : 7,
                editing != null ? editing.minute : 0
        };
        final boolean[] repeat = new boolean[] { editing == null || editing.repeatDaily };

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(SURFACE_CARD);
        box.setPadding(12, 10, 12, 8);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        final TextView preview = new TextView(this);
        preview.setTypeface(mBold);
        preview.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        preview.setTextColor(mAccent);
        preview.setGravity(Gravity.CENTER);
        preview.setText(AlarmStore.formatTime(this, hm[0], hm[1]));
        box.addView(preview);

        // Hour / Min +/- rows
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 30);
        rlp.topMargin = 8;

        TextView hMinus = makePillButton("H-", 11.5f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        TextView hPlus = makePillButton("H+", 11.5f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        TextView mMinus = makePillButton("-5m", 11.5f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        TextView mPlus = makePillButton("+5m", 11.5f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);

        hMinus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hm[0] = (hm[0] + 23) % 24;
                preview.setText(AlarmStore.formatTime(ClockActivity.this, hm[0], hm[1]));
            }
        });
        hPlus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hm[0] = (hm[0] + 1) % 24;
                preview.setText(AlarmStore.formatTime(ClockActivity.this, hm[0], hm[1]));
            }
        });
        mMinus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hm[1] = (hm[1] + 55) % 60;
                preview.setText(AlarmStore.formatTime(ClockActivity.this, hm[0], hm[1]));
            }
        });
        mPlus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hm[1] = (hm[1] + 5) % 60;
                preview.setText(AlarmStore.formatTime(ClockActivity.this, hm[0], hm[1]));
            }
        });

        TextView[] btns = new TextView[] { hMinus, hPlus, mMinus, mPlus };
        for (int i = 0; i < btns.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 28, 1f);
            if (i < btns.length - 1) lp.rightMargin = 4;
            row.addView(btns[i], lp);
        }
        box.addView(row, rlp);

        final TextView repBtn = makePillButton(
                repeat[0] ? "Repeat: Daily" : "Repeat: Once", 11f, SURFACE_PILL, SURFACE_PILL_PRS, INK_PRIMARY);
        repBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                repeat[0] = !repeat[0];
                repBtn.setText(repeat[0] ? "Repeat: Daily" : "Repeat: Once");
            }
        });
        LinearLayout.LayoutParams repLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 28);
        repLp.topMargin = 8;
        box.addView(repBtn, repLp);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(editing == null ? "New alarm" : "Edit alarm")
                .setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        List<AlarmStore.Alarm> all = AlarmStore.loadAll(ClockActivity.this);
                        if (editing == null) {
                            all.add(new AlarmStore.Alarm(
                                    AlarmStore.allocateId(ClockActivity.this),
                                    hm[0], hm[1], true, repeat[0], "Alarm"));
                        } else {
                            for (AlarmStore.Alarm a : all) {
                                if (a.id == editing.id) {
                                    a.hour = hm[0];
                                    a.minute = hm[1];
                                    a.enabled = true;
                                    a.repeatDaily = repeat[0];
                                    break;
                                }
                            }
                        }
                        AlarmStore.saveAll(ClockActivity.this, all);
                        refreshAlarms();
                    }
                })
                .setNegativeButton("Cancel", null);
        if (editing != null) {
            b.setNeutralButton("Delete", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    AlarmStore.delete(ClockActivity.this, editing.id);
                    refreshAlarms();
                }
            });
        }
        b.show();
    }

    private void confirmDeleteAlarm(final AlarmStore.Alarm a) {
        new AlertDialog.Builder(this)
                .setTitle("Delete alarm?")
                .setMessage(AlarmStore.formatTime(this, a.hour, a.minute))
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        AlarmStore.delete(ClockActivity.this, a.id);
                        refreshAlarms();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateTimerUi() {
        long secTotal = (mTimerRemainMs + 999L) / 1000L;
        long h = secTotal / 3600L;
        long m = (secTotal % 3600L) / 60L;
        long s = secTotal % 60L;
        if (h > 0) {
            mTimerDigits.setText(String.format(Locale.US, "%d:%02d:%02d", h, m, s));
            mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
        } else {
            mTimerDigits.setText(String.format(Locale.US, "%02d:%02d", m, s));
            mTimerDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        }
        float frac = mTimerTotalMs > 0 ? Math.max(0f, Math.min(1f, mTimerRemainMs / (float) mTimerTotalMs)) : 0f;
        mTimerRing.setState(frac, mAccent);
        mTimerStartBtn.setText(mTimerRunning ? "Pause" : "Start");
        mTimerStartBtn.setBackground(pillSelector(mAccent, mix(mAccent, 0xFFFFFFFF, 0.16f), 17));
        mTimerStartBtn.setTextColor(mAccentOn);
    }

    private void notifyTimerDone() {
        Toast.makeText(this, "Timer finished", Toast.LENGTH_SHORT).show();
        try {
            Vibrator vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vib != null) vib.vibrate(new long[] { 0, 250, 150, 250 }, -1);
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri != null) {
                Ringtone r = RingtoneManager.getRingtone(this, uri);
                if (r != null) r.play();
            }
        } catch (Throwable ignored) {
        }
    }

    private void updateStopwatchDigits() {
        long ms = mSwAccumMs;
        if (mSwRunning) ms += SystemClock.elapsedRealtime() - mSwBaseRealtime;
        long cs = (ms / 10L) % 100L;
        long s = (ms / 1000L) % 60L;
        long m = (ms / 60000L);
        mSwDigits.setText(String.format(Locale.US, "%02d:%02d.%02d", m, s, cs));
    }

    private void updateStopwatchControls() {
        mSwStartBtn.setText(mSwRunning ? "Pause" : "Start");
        mSwStartBtn.setBackground(pillSelector(mAccent, mix(mAccent, 0xFFFFFFFF, 0.16f), 17));
        mSwStartBtn.setTextColor(mAccentOn);
        mSwLapResetBtn.setText(mSwRunning ? "Lap" : "Reset");
    }

    private void rebuildLapList() {
        mLapList.removeAllViews();
        int total = mLaps.size();
        for (int i = 0; i < total; i++) {
            long ms = mLaps.get(i);
            long cs = (ms / 10L) % 100L;
            long s = (ms / 1000L) % 60L;
            long m = (ms / 60000L);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackground(roundRect(SURFACE_CARD, 10, OUTLINE, 1));
            row.setPadding(10, 5, 10, 5);

            TextView idx = new TextView(this);
            idx.setText("Lap " + (total - i));
            idx.setTypeface(mNormal);
            idx.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
            idx.setTextColor(INK_SECONDARY);
            row.addView(idx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView val = new TextView(this);
            val.setText(String.format(Locale.US, "%02d:%02d.%02d", m, s, cs));
            val.setTypeface(mBold);
            val.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
            val.setTextColor(mAccent);
            row.addView(val);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4;
            mLapList.addView(row, lp);
        }
    }

    private void loadTheme(Intent extra) {
        ContentResolver cr = getContentResolver();
        String aHex = getStr(cr, KEY_ACCENT, DEFAULT_ACCENT);
        String oHex = getStr(cr, KEY_ACCENT_ON, DEFAULT_ACCENT_ON);
        if (extra != null) {
            if (extra.hasExtra("accent_color")) {
                String v = extra.getStringExtra("accent_color");
                if (v != null && v.length() > 0) aHex = v;
            }
            if (extra.hasExtra("accent_on_color")) {
                String v = extra.getStringExtra("accent_on_color");
                if (v != null && v.length() > 0) oHex = v;
            }
        }
        mAccent = parseColorSafe(aHex, 0xFFD0BCFF);
        mAccentOn = parseColorSafe(oHex, 0xFF381E72);
    }

    private void applyTheme() {
        mAddAlarmBtn.setBackground(roundRect(mAccent, 12, 0, 0));
        mAddAlarmBtn.setTextColor(mAccentOn);
        styleTabBar();
        if (mTimerRing != null) updateTimerUi();
        if (mSwStartBtn != null) updateStopwatchControls();
        if (mAlarmList != null && mTab == TAB_ALARM) refreshAlarms();
        if (mLapList != null && !mLaps.isEmpty()) rebuildLapList();
    }

    private void styleTabBar() {
        int[] kinds = new int[] { ClockIcons.ICON_ALARM, ClockIcons.ICON_TIMER, ClockIcons.ICON_STOPWATCH };
        for (int i = 0; i < 3; i++) {
            boolean active = (i == mTab);
            if (active) {
                mTabPills[i].setBackground(roundRect(mix(SURFACE_CARD, mAccent, 0.25f), 14, 0, 0));
                mTabIcons[i].setImageDrawable(ClockIcons.tabIcon(kinds[i], mAccent));
                mTabLabels[i].setTextColor(mAccent);
            } else {
                mTabPills[i].setBackground(null);
                mTabIcons[i].setImageDrawable(ClockIcons.tabIcon(kinds[i], INK_SECONDARY));
                mTabLabels[i].setTextColor(INK_SECONDARY);
            }
        }
    }

    private TextView makePillButton(String text, float px, int bg, int prs, int fg) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        tv.setTextColor(fg);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setBackground(pillSelector(bg, prs, 17));
        tv.setClickable(true);
        return tv;
    }

    private static StateListDrawable pillSelector(int normal, int pressed, float radius) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[] { android.R.attr.state_pressed }, roundRect(pressed, radius, 0, 0));
        sld.addState(new int[] {}, roundRect(normal, radius, 0, 0));
        return sld;
    }

    private static GradientDrawable roundRect(int fill, float radius, int strokeColor, int strokePx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radius);
        if (strokePx > 0) gd.setStroke(strokePx, strokeColor);
        return gd;
    }

    private static int mix(int a, int b, float w) {
        float inv = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * inv + Color.red(b) * w),
                Math.round(Color.green(a) * inv + Color.green(b) * w),
                Math.round(Color.blue(a) * inv + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.length() == 0) ? def : v.trim();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int parseColorSafe(String hex, int fallback) {
        try {
            return Color.parseColor(hex.trim());
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static final class RingProgressView extends View {
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mArc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mOval = new RectF();
        private float mFrac = 1f;

        RingProgressView(Context context) {
            super(context);
            mTrack.setStyle(Paint.Style.STROKE);
            mTrack.setStrokeWidth(7f);
            mTrack.setColor(SURFACE_PILL);
            mArc.setStyle(Paint.Style.STROKE);
            mArc.setStrokeWidth(7f);
            mArc.setStrokeCap(Paint.Cap.ROUND);
        }

        void setState(float frac, int accent) {
            mFrac = frac;
            mArc.setColor(accent);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float pad = 6f;
            mOval.set(pad, pad, getWidth() - pad, getHeight() - pad);
            canvas.drawArc(mOval, 0f, 360f, false, mTrack);
            if (mFrac > 0.001f) {
                canvas.drawArc(mOval, -90f, 360f * mFrac, false, mArc);
            }
        }
    }

    private static final class SwitchPillView extends View {
        private final boolean mOn;
        private final int mAccent;
        private final int mAccentOn;
        private final RectF mBox = new RectF();

        SwitchPillView(Context context, boolean on, int accent, int accentOn) {
            super(context);
            mOn = on;
            mAccent = accent;
            mAccentOn = accentOn;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            mBox.set(1f, 1f, getWidth() - 1f, getHeight() - 1f);
            ClockIcons.drawSwitch(canvas, mBox, mOn, mAccent, mAccentOn);
        }
    }
}
