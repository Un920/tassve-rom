package com.android.keyguard.tassve;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Remastered Pixel Material 3 Lockscreen Cover (shared by Swipe & secure two-stage bouncers).
 * Pure API 19 Java, zero AndroidX, ARMv6-safe, 240x320 LDPI.
 * - Independent lock screen wallpaper (bundled or custom via LockWallpaperProvider)
 * - 5 live clock styles: stacked | bold | minimal | analog | outline
 * - Customizable clock color (accent or #RRGGBB), clock size (small/medium/large)
 * - Toggleable date, battery status, swipe hint text, and optional owner info
 */
public final class PixelLockOverlay extends FrameLayout {
    static final String KEY_CLOCK_STYLE = "tassve_lock_clock_style";
    static final String KEY_CLOCK_COLOR = "tassve_lock_clock_color";
    static final String KEY_CLOCK_SIZE = "tassve_lock_clock_size";
    static final String KEY_SHOW_DATE = "tassve_lock_show_date";
    static final String KEY_SHOW_BATTERY = "tassve_lock_show_battery";
    static final String KEY_SHOW_HINT = "tassve_lock_show_hint";
    static final String KEY_LOCK_TINT = "tassve_lock_tint";
    static final String KEY_OWNER_INFO = "tassve_lock_owner_info";
    static final String KEY_ACCENT = "tassve_accent_color";
    static final String KEY_LOCK_WP_MODE = "tassve_lock_wp_mode";
    static final String KEY_LOCK_WP_VALUE = "tassve_lock_wp_value";
    static final String KEY_LOCK_WP_VER = "tassve_lock_wp_ver";
    static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";

    private static volatile int sLockTintPct = -1;
    private static volatile String sLockWpKey = null;
    private static volatile Bitmap sLockWpBmp = null;

    interface CoverCallback {
        void onDragProgress(float progress);
        void onSwipeOpen();
        void onDragCancel();
        void onUserActivity();
        void onThemeUpdated();
    }

    static void reloadLockWallpaper(Context ctx) {
        if (ctx == null) return;
        ContentResolver cr = ctx.getContentResolver();
        String mode = "";
        String val = "";
        int ver = 0;
        try {
            String m = Settings.System.getString(cr, KEY_LOCK_WP_MODE);
            String v = Settings.System.getString(cr, KEY_LOCK_WP_VALUE);
            ver = Settings.System.getInt(cr, KEY_LOCK_WP_VER, 0);
            if (m != null) mode = m.trim();
            if (v != null) val = v.trim();
        } catch (Throwable ignored) {}

        String key = mode + "|" + val + "|" + ver;
        if (key.equals(sLockWpKey)) return;

        Bitmap prev = sLockWpBmp;
        Bitmap next = null;
        if ("bundled".equals(mode) && val.length() > 0) {
            try {
                Context lc = ctx.createPackageContext("com.tassve.launcher", 0);
                int id = lc.getResources().getIdentifier(val, "drawable", "com.tassve.launcher");
                if (id != 0) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inScaled = false;
                    opts.inPreferredConfig = Bitmap.Config.RGB_565;
                    next = BitmapFactory.decodeResource(lc.getResources(), id, opts);
                }
            } catch (Throwable ignored) {}
        } else if ("custom".equals(mode) && val.length() > 0) {
            InputStream is = null;
            try {
                is = cr.openInputStream(Uri.parse(val));
                if (is != null) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inPreferredConfig = Bitmap.Config.RGB_565;
                    next = BitmapFactory.decodeStream(is, null, opts);
                }
            } catch (Throwable ignored) {}
            finally {
                if (is != null) try { is.close(); } catch (Throwable ignored) {}
            }
        }
        sLockWpBmp = next;
        sLockWpKey = key;
        if (prev != null && prev != next && !prev.isRecycled()) {
            prev.recycle();
        }
    }

    public static void drawHostBackgroundTint(View host, Canvas canvas) {
        if (canvas == null) return;
        if (host != null && sLockWpKey == null) {
            reloadLockWallpaper(host.getContext());
        }
        if (sLockTintPct < 0 && host != null) {
            try {
                int v = Settings.System.getInt(host.getContext().getContentResolver(), KEY_LOCK_TINT, 0);
                sLockTintPct = Math.max(0, Math.min(85, v));
            } catch (Throwable ignored) {
                sLockTintPct = 0;
            }
        }

        Bitmap bmp = sLockWpBmp;
        int pct = sLockTintPct;
        if (bmp != null && !bmp.isRecycled()) {
            int cw = canvas.getWidth(), ch = canvas.getHeight();
            if (cw > 0 && ch > 0) {
                int bw = bmp.getWidth(), bh = bmp.getHeight();
                float ta = (float) cw / ch;
                float sa = (float) bw / bh;
                Rect sr;
                if (sa > ta) {
                    int cropW = Math.round(bh * ta);
                    sr = new Rect((bw - cropW) / 2, 0, (bw + cropW) / 2, bh);
                } else {
                    int cropH = Math.round(bw / ta);
                    sr = new Rect(0, (bh - cropH) / 2, bw, (bh + cropH) / 2);
                }
                canvas.drawBitmap(bmp, sr, new Rect(0, 0, cw, ch), null);
            }
            if (pct > 0) {
                int alpha = Math.round((pct / 100f) * 255f);
                canvas.drawColor(Color.argb(alpha, 0, 0, 0), PorterDuff.Mode.SRC_OVER);
            }
        } else if (pct > 0) {
            int alpha = Math.round((pct / 100f) * 255f);
            canvas.drawColor(Color.argb(alpha, 0, 0, 0), PorterDuff.Mode.SRC);
        }
    }

    static void setHostTintPct(View host, int pct) {
        sLockTintPct = Math.max(0, Math.min(85, pct));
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

    // Pure-Canvas 12-lobe scalloped Pixel analog clock
    private static final class ScallopedAnalogView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();
        private int mColor = 0xFFD0BCFF;

        ScallopedAnalogView(Context ctx) { super(ctx); }

        void setClockColor(int color) {
            mColor = color;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w * 0.5f, cy = h * 0.5f;
            float outerR = Math.min(w, h) * 0.48f;
            if (outerR <= 4f) return;

            float baseR = outerR * 0.885f;
            float amp = outerR * 0.115f;
            mPath.reset();
            for (int i = 0; i <= 144; i++) {
                double th = (2.0 * Math.PI * i) / 144.0;
                double wave = 0.5 + 0.5 * Math.cos(12.0 * th);
                double r = baseR + amp * Math.sqrt(wave);
                float px = cx + (float) (Math.cos(th) * r);
                float py = cy + (float) (Math.sin(th) * r);
                if (i == 0) mPath.moveTo(px, py);
                else mPath.lineTo(px, py);
            }
            mPath.close();
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(0xD8201D2A);
            c.drawPath(mPath, mPaint);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.2f);
            mPaint.setColor(0x36FFFFFF);
            c.drawPath(mPath, mPaint);

            Calendar cal = Calendar.getInstance();
            int hr = cal.get(Calendar.HOUR);
            int mn = cal.get(Calendar.MINUTE);
            double hAng = Math.toRadians((hr + mn / 60.0) * 30.0 - 90.0);
            double mAng = Math.toRadians(mn * 6.0 - 90.0);

            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setStrokeWidth(Math.max(4.5f, outerR * 0.165f));
            mPaint.setColor(mColor);
            c.drawLine(cx, cy,
                    cx + (float) Math.cos(hAng) * outerR * 0.46f,
                    cy + (float) Math.sin(hAng) * outerR * 0.46f, mPaint);

            mPaint.setStrokeWidth(Math.max(3.2f, outerR * 0.115f));
            mPaint.setColor(0xFFF4EFF4);
            c.drawLine(cx, cy,
                    cx + (float) Math.cos(mAng) * outerR * 0.67f,
                    cy + (float) Math.sin(mAng) * outerR * 0.67f, mPaint);

            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mColor);
            c.drawCircle(cx, cy, Math.max(2.6f, outerR * 0.065f), mPaint);
        }
    }

    // Pure-Canvas tall outlined digital clock
    private static final class OutlineClockView extends View {
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String mText = "12:00";
        private int mColor = 0xFFD0BCFF;
        private float mTextPx = 44f;

        OutlineClockView(Context ctx) {
            super(ctx);
            Typeface b = Typeface.create("sans-serif", Typeface.BOLD);
            mStroke.setTypeface(b);
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeWidth(2.4f);
            mStroke.setStrokeJoin(Paint.Join.ROUND);
            mStroke.setTextAlign(Paint.Align.CENTER);
            mFill.setTypeface(b);
            mFill.setStyle(Paint.Style.FILL);
            mFill.setTextAlign(Paint.Align.CENTER);
        }

        void update(String text, int color, float textPx) {
            mText = text;
            mColor = color;
            mTextPx = textPx;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            mStroke.setTextSize(mTextPx);
            mFill.setTextSize(mTextPx);
            mStroke.setColor(mColor);
            mFill.setColor((mColor & 0x00FFFFFF) | 0x26000000);
            float cx = getWidth() * 0.5f;
            Paint.FontMetrics fm = mStroke.getFontMetrics();
            float cy = getHeight() * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            c.drawText(mText, cx, cy, mFill);
            c.drawText(mText, cx, cy, mStroke);
        }
    }

    private final View mHost;
    private final CoverCallback mCoverCb;
    private final int mTouchSlop;

    private final LinearLayout mStackedBox;
    private final TextView mStackedHour;
    private final TextView mStackedMin;
    private final TextView mBoldClock;
    private final ScallopedAnalogView mAnalogClock;
    private final OutlineClockView mOutlineClock;
    private final TextView mDateView;
    private final TextView mOwnerView;
    private final TextView mStatusView;
    private final LinearLayout mBottomCue;
    private final FrameLayout mLockBadge;
    private final ImageView mLockIcon;
    private final TextView mCueText;

    private int mAccent = 0xFFD0BCFF;
    private int mClockColor = 0xFFD0BCFF;
    private float mSizeMul = 1.0f;
    private String mClockStyle = "stacked";
    private boolean mShowDate = true;
    private boolean mShowBattery = true;
    private boolean mShowHint = true;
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

        LinearLayout topCol = new LinearLayout(context);
        topCol.setOrientation(LinearLayout.VERTICAL);
        topCol.setGravity(Gravity.CENTER_HORIZONTAL);
        topCol.setPadding(12, 42, 12, 8);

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

        // Style 2/3: Bold / Minimal clock
        mBoldClock = new TextView(context);
        mBoldClock.setTypeface(bold);
        mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 42f);
        mBoldClock.setTextColor(0xFFF4EFF4);
        mBoldClock.setIncludeFontPadding(false);
        mBoldClock.setShadowLayer(6f, 0f, 2f, 0x77000000);
        mBoldClock.setGravity(Gravity.CENTER);
        topCol.addView(mBoldClock);

        // Style 4: Scalloped Pixel Analog clock
        mAnalogClock = new ScallopedAnalogView(context);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(104, 104);
        aLp.topMargin = 4;
        aLp.bottomMargin = 4;
        topCol.addView(mAnalogClock, aLp);

        // Style 5: Outlined digital clock
        mOutlineClock = new OutlineClockView(context);
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 58);
        oLp.topMargin = 6;
        topCol.addView(mOutlineClock, oLp);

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

        // Frosted circular padlock badge + optional "Swipe up to unlock" cue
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

        mCueText = new TextView(context);
        mCueText.setText("Swipe up to unlock");
        mCueText.setTypeface(med);
        mCueText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        mCueText.setTextColor(0xDDF4EFF4);
        mCueText.setShadowLayer(4f, 0f, 1f, 0x88000000);
        LinearLayout.LayoutParams cueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cueLp.topMargin = 5;
        mBottomCue.addView(mCueText, cueLp);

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
            try { getContext().unregisterReceiver(mReceiver); } catch (Throwable ignored) {}
            mRegistered = false;
        }
        super.onDetachedFromWindow();
    }

    private void applySettings() {
        ContentResolver cr = getContext().getContentResolver();
        mAccent = readColor(getContext(), KEY_ACCENT, 0xFFD0BCFF);

        try {
            String cc = Settings.System.getString(cr, KEY_CLOCK_COLOR);
            if (cc == null || cc.trim().length() == 0 || "accent".equalsIgnoreCase(cc.trim())) {
                mClockColor = mAccent;
            } else {
                String t = cc.trim();
                mClockColor = Color.parseColor(t.startsWith("#") ? t : ("#" + t));
            }
        } catch (Throwable ignored) {
            mClockColor = mAccent;
        }

        try {
            String cs = Settings.System.getString(cr, KEY_CLOCK_STYLE);
            mClockStyle = (cs != null && cs.trim().length() > 0) ? cs.trim().toLowerCase(Locale.US) : "stacked";
        } catch (Throwable ignored) {
            mClockStyle = "stacked";
        }

        try {
            String sz = Settings.System.getString(cr, KEY_CLOCK_SIZE);
            if ("small".equalsIgnoreCase(sz)) mSizeMul = 0.84f;
            else if ("large".equalsIgnoreCase(sz)) mSizeMul = 1.16f;
            else mSizeMul = 1.0f;
        } catch (Throwable ignored) {
            mSizeMul = 1.0f;
        }

        mShowDate = Settings.System.getInt(cr, KEY_SHOW_DATE, 1) != 0;
        mShowBattery = Settings.System.getInt(cr, KEY_SHOW_BATTERY, 1) != 0;
        mShowHint = Settings.System.getInt(cr, KEY_SHOW_HINT, 1) != 0;

        try {
            mTintPct = Math.max(0, Math.min(85, Settings.System.getInt(cr, KEY_LOCK_TINT, 0)));
        } catch (Throwable ignored) {
            mTintPct = 0;
        }
        try {
            String own = Settings.System.getString(cr, KEY_OWNER_INFO);
            mOwnerText = own != null ? own.trim() : "";
        } catch (Throwable ignored) {
            mOwnerText = "";
        }

        reloadLockWallpaper(getContext());
        setHostTintPct(this, mTintPct);
        setBackgroundColor(0);

        mStackedHour.setTextColor(mClockColor);
        mStackedHour.setTextSize(TypedValue.COMPLEX_UNIT_PX, 44f * mSizeMul);
        mStackedMin.setTextSize(TypedValue.COMPLEX_UNIT_PX, 44f * mSizeMul);
        mAnalogClock.setClockColor(mClockColor);
        int aSize = Math.round(80f * mSizeMul);
        LinearLayout.LayoutParams aLp = (LinearLayout.LayoutParams) mAnalogClock.getLayoutParams();
        if (aLp != null && (aLp.width != aSize || aLp.height != aSize)) {
            aLp.width = aSize;
            aLp.height = aSize;
            mAnalogClock.setLayoutParams(aLp);
        }
        View topCol = (View) mAnalogClock.getParent();
        if (topCol != null) {
            topCol.setPadding(12, ("analog".equals(mClockStyle) || "stacked".equals(mClockStyle)) ? 26 : 42, 12, 6);
        }

        mStackedBox.setVisibility(View.GONE);
        mBoldClock.setVisibility(View.GONE);
        mAnalogClock.setVisibility(View.GONE);
        mOutlineClock.setVisibility(View.GONE);

        if ("bold".equals(mClockStyle)) {
            mBoldClock.setVisibility(View.VISIBLE);
            mBoldClock.setTextColor(mClockColor);
            mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 42f * mSizeMul);
        } else if ("minimal".equals(mClockStyle)) {
            mBoldClock.setVisibility(View.VISIBLE);
            mBoldClock.setTextColor(mClockColor);
            mBoldClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 30f * mSizeMul);
        } else if ("analog".equals(mClockStyle)) {
            mAnalogClock.setVisibility(View.VISIBLE);
        } else if ("outline".equals(mClockStyle)) {
            mOutlineClock.setVisibility(View.VISIBLE);
        } else {
            mStackedBox.setVisibility(View.VISIBLE);
        }

        mCueText.setVisibility(mShowHint ? View.VISIBLE : View.GONE);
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
        String hm = new SimpleDateFormat(is24 ? "HH:mm" : "h:mm", Locale.US).format(now);
        mStackedHour.setText(new SimpleDateFormat(is24 ? "HH" : "hh", Locale.US).format(now));
        mStackedMin.setText(new SimpleDateFormat("mm", Locale.US).format(now));
        mBoldClock.setText(hm);
        mOutlineClock.update(hm, mClockColor, 46f * mSizeMul);
        mAnalogClock.invalidate();
        mDateView.setText(new SimpleDateFormat("EEE, MMM d", Locale.US).format(now));
        mDateView.setVisibility(mShowDate ? View.VISIBLE : View.GONE);

        if (mOwnerText.length() > 0) {
            mOwnerView.setText(mOwnerText);
            mOwnerView.setVisibility(View.VISIBLE);
        } else {
            mOwnerView.setVisibility(View.GONE);
        }

        if (mShowBattery && mBatteryPct >= 0) {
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
