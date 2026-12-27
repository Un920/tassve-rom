package com.tassve.launcher;

import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Native, zero-bloat API 19 Pixel widgets scaled mathematically for 240x320:
 *  - Pixel At a Glance (date + live battery/charging + next alarm)
 *  - Stacked Two-Tone Digital Clock (hours in active accent over crisp minutes)
 *  - Scalloped/Flower 12-Lobe Analog Clock (Canvas/Path, zero bitmaps)
 *  - Minimal mode (At a Glance only, freeing an extra full row of icons)
 */
final class PixelWidgetHost extends LinearLayout {
    interface Callbacks {
        void onLongPressWidget();
    }

    private final Context mContext;
    private final Callbacks mCallbacks;
    private ThemeManager mTheme;

    private final TextView mGlanceView;
    private final LinearLayout mStackedBox;
    private final TextView mHourView;
    private final TextView mMinuteView;
    private final ScallopedClockView mScallopedView;

    private int mBatteryPct = -1;
    private boolean mCharging = false;
    private boolean mRegistered = false;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                updateBattery(intent);
            }
            refreshClockAndGlance();
        }
    };

    PixelWidgetHost(Context context, ThemeManager theme, Callbacks callbacks) {
        super(context);
        mContext = context;
        mTheme = theme;
        mCallbacks = callbacks;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(8, 2, 8, 2);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);

        // 1. At a Glance smart line
        mGlanceView = new TextView(context);
        mGlanceView.setTypeface(normal);
        mGlanceView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mGlanceView.setTextColor(ThemeManager.INK_PRIMARY);
        mGlanceView.setShadowLayer(2f, 0f, 1f, 0xCC000000);
        mGlanceView.setGravity(Gravity.CENTER);
        mGlanceView.setSingleLine(true);
        mGlanceView.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 16));
        mGlanceView.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                openCalendarOrClock();
            }
        });
        mGlanceView.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (mCallbacks != null) mCallbacks.onLongPressWidget();
                return true;
            }
        });
        addView(mGlanceView);

        // 2. Stacked Two-Tone Digital Clock
        mStackedBox = new LinearLayout(context);
        mStackedBox.setOrientation(VERTICAL);
        mStackedBox.setGravity(Gravity.CENTER);
        mStackedBox.setLayoutParams(new LayoutParams(LayoutParams.WRAP_CONTENT, 76));

        mHourView = new TextView(context);
        mHourView.setTypeface(bold);
        mHourView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 33f);
        mHourView.setIncludeFontPadding(false);
        mHourView.setLineSpacing(0f, 1.0f);
        mHourView.setGravity(Gravity.CENTER);
        mHourView.setShadowLayer(4f, 0f, 1f, 0x99000000);
        mStackedBox.addView(mHourView, new LayoutParams(LayoutParams.WRAP_CONTENT, 37));

        mMinuteView = new TextView(context);
        mMinuteView.setTypeface(bold);
        mMinuteView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 33f);
        mMinuteView.setIncludeFontPadding(false);
        mMinuteView.setLineSpacing(0f, 1.0f);
        mMinuteView.setGravity(Gravity.CENTER);
        mMinuteView.setTextColor(ThemeManager.INK_PRIMARY);
        mMinuteView.setShadowLayer(4f, 0f, 1f, 0x99000000);
        mStackedBox.addView(mMinuteView, new LayoutParams(LayoutParams.WRAP_CONTENT, 37));

        mStackedBox.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                openClock();
            }
        });
        mStackedBox.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (mCallbacks != null) mCallbacks.onLongPressWidget();
                return true;
            }
        });
        addView(mStackedBox);

        // 3. Scalloped / Flower 12-Lobe Analog Clock
        mScallopedView = new ScallopedClockView(context);
        LayoutParams scLp = new LayoutParams(70, 70);
        scLp.topMargin = 1;
        mScallopedView.setLayoutParams(scLp);
        mScallopedView.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                openClock();
            }
        });
        mScallopedView.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (mCallbacks != null) mCallbacks.onLongPressWidget();
                return true;
            }
        });
        addView(mScallopedView);

        applyTheme(theme);
    }

    void register() {
        if (mRegistered) return;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        Intent sticky = mContext.registerReceiver(mReceiver, f);
        if (sticky != null) updateBattery(sticky);
        mRegistered = true;
        refreshClockAndGlance();
    }

    void unregister() {
        if (!mRegistered) return;
        try {
            mContext.unregisterReceiver(mReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        mRegistered = false;
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        mHourView.setTextColor(theme.accentColor);
        mScallopedView.setColors(theme.accentTonalSurface(ThemeManager.SURFACE_CARD, 0.20f),
                theme.accentColor, ThemeManager.INK_PRIMARY);

        String style = theme.clockWidgetStyle;
        if ("scalloped_analog".equals(style)) {
            mStackedBox.setVisibility(GONE);
            mScallopedView.setVisibility(VISIBLE);
        } else if ("minimal".equals(style)) {
            mStackedBox.setVisibility(GONE);
            mScallopedView.setVisibility(GONE);
        } else {
            mStackedBox.setVisibility(VISIBLE);
            mScallopedView.setVisibility(GONE);
        }
        refreshClockAndGlance();
    }

    int desiredHeightPx() {
        if ("minimal".equals(mTheme.clockWidgetStyle)) return 22;
        return 96;
    }

    void refreshClockAndGlance() {
        Calendar cal = Calendar.getInstance();
        Date now = cal.getTime();
        boolean is24 = DateFormat.is24HourFormat(mContext);
        SimpleDateFormat hFmt = new SimpleDateFormat(is24 ? "HH" : "hh", Locale.US);
        SimpleDateFormat mFmt = new SimpleDateFormat("mm", Locale.US);
        SimpleDateFormat dFmt = new SimpleDateFormat("EEE, MMM d", Locale.US);

        mHourView.setText(hFmt.format(now));
        mMinuteView.setText(mFmt.format(now));

        StringBuilder sb = new StringBuilder(dFmt.format(now));
        if (mBatteryPct >= 0) {
            sb.append("  ·  ");
            if (mCharging) sb.append("↑");
            sb.append(mBatteryPct).append("%");
        }
        String alarm = Settings.System.getString(mContext.getContentResolver(),
                Settings.System.NEXT_ALARM_FORMATTED);
        if (alarm != null && alarm.trim().length() > 0) {
            sb.append("  ·  ").append(alarm.trim());
        }
        mGlanceView.setText(sb.toString());

        if (mScallopedView.getVisibility() == VISIBLE) {
            mScallopedView.setTime(cal.get(Calendar.HOUR), cal.get(Calendar.MINUTE));
        }
    }

    private void updateBattery(Intent intent) {
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (level >= 0 && scale > 0) {
            mBatteryPct = Math.round((level * 100f) / scale);
        }
        mCharging = (status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL);
    }

    private void openClock() {
        try {
            Intent i = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(i);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent i = mContext.getPackageManager().getLaunchIntentForPackage("com.android.deskclock");
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                mContext.startActivity(i);
            }
        } catch (Exception ignored) {
        }
    }

    private void openCalendarOrClock() {
        try {
            Uri.Builder builder = Uri.parse("content://com.android.calendar/time").buildUpon();
            ContentUris.appendId(builder, System.currentTimeMillis());
            Intent i = new Intent(Intent.ACTION_VIEW, builder.build());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(i);
            return;
        } catch (Exception ignored) {
        }
        openClock();
    }

    /**
     * Native Material You 12-lobe scalloped/flower analog clock drawn cleanly
     * via polar Path (zero bitmaps, razor-sharp anti-aliased on 240x320).
     */
    private static final class ScallopedClockView extends View {
        private final Path mPath = new Path();
        private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mHourPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mMinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mPinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private int mHour = 10;
        private int mMinute = 10;
        private int mLastW = -1;
        private int mLastH = -1;

        ScallopedClockView(Context context) {
            super(context);
            mFillPaint.setStyle(Paint.Style.FILL);
            mFillPaint.setColor(0xE01D1B24);

            mStrokePaint.setStyle(Paint.Style.STROKE);
            mStrokePaint.setStrokeWidth(1.2f);
            mStrokePaint.setColor(ThemeManager.OUTLINE_GLASS);

            mHourPaint.setStyle(Paint.Style.STROKE);
            mHourPaint.setStrokeCap(Paint.Cap.ROUND);
            mHourPaint.setStrokeWidth(4.5f);

            mMinPaint.setStyle(Paint.Style.STROKE);
            mMinPaint.setStrokeCap(Paint.Cap.ROUND);
            mMinPaint.setStrokeWidth(3.2f);

            mPinPaint.setStyle(Paint.Style.FILL);

            mTickPaint.setStyle(Paint.Style.FILL);
            mTickPaint.setColor(0x66F4EFF4);
        }

        void setColors(int surface, int accent, int ink) {
            mFillPaint.setColor((surface & 0x00FFFFFF) | 0xE6000000);
            mHourPaint.setColor(ink);
            mMinPaint.setColor(accent);
            mPinPaint.setColor(accent);
            invalidate();
        }

        void setTime(int hour, int minute) {
            mHour = hour;
            mMinute = minute;
            invalidate();
        }

        private void rebuildPath(int w, int h) {
            mPath.reset();
            float cx = w / 2f;
            float cy = h / 2f;
            float baseR = Math.min(w, h) * 0.43f;
            float amp = Math.min(w, h) * 0.045f;
            int samples = 96;
            for (int i = 0; i <= samples; i++) {
                double theta = (2.0 * Math.PI * i) / samples;
                double r = baseR + amp * Math.cos(12.0 * theta);
                float x = cx + (float) (r * Math.cos(theta));
                float y = cy + (float) (r * Math.sin(theta));
                if (i == 0) mPath.moveTo(x, y);
                else mPath.lineTo(x, y);
            }
            mPath.close();
            mLastW = w;
            mLastH = h;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (w != mLastW || h != mLastH) rebuildPath(w, h);

            float cx = w / 2f;
            float cy = h / 2f;
            float dialR = Math.min(w, h) * 0.36f;

            canvas.drawPath(mPath, mFillPaint);
            canvas.drawPath(mPath, mStrokePaint);

            // 4 subtle cardinal dot ticks
            for (int i = 0; i < 4; i++) {
                double ang = Math.toRadians(i * 90 - 90);
                float tx = cx + (float) Math.cos(ang) * dialR * 0.88f;
                float ty = cy + (float) Math.sin(ang) * dialR * 0.88f;
                canvas.drawCircle(tx, ty, 1.3f, mTickPaint);
            }

            // Hour hand
            double hAng = Math.toRadians(((mHour % 12) + mMinute / 60.0) * 30.0 - 90.0);
            float hx = cx + (float) Math.cos(hAng) * (dialR * 0.56f);
            float hy = cy + (float) Math.sin(hAng) * (dialR * 0.56f);
            canvas.drawLine(cx, cy, hx, hy, mHourPaint);

            // Minute hand
            double mAng = Math.toRadians(mMinute * 6.0 - 90.0);
            float mx = cx + (float) Math.cos(mAng) * (dialR * 0.82f);
            float my = cy + (float) Math.sin(mAng) * (dialR * 0.82f);
            canvas.drawLine(cx, cy, mx, my, mMinPaint);

            // Center pin
            canvas.drawCircle(cx, cy, 3.0f, mPinPaint);
        }
    }
}
