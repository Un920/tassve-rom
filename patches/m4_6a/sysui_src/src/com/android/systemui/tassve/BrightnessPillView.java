package com.android.systemui.tassve;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;

/**
 * Pixel / Material 3 full-height rounded pill brightness slider (#12):
 *  - Track: full-height dark pill (#2B2933, 24dp tall, 12dp radius)
 *  - Active fill: full-height accent pill (#D0BCFF, exact same height & radius)
 *  - Material Symbols sun icon centered INSIDE the right end of active fill in #381E72
 *  - ZERO thin line, ZERO protruding circular thumb blob
 */
public final class BrightnessPillView extends View {
    private static final int MIN_B = 10;
    private static final int MAX_B = 255;

    private final Context mContext;
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF mTrackRect = new RectF();
    private final RectF mFillRect = new RectF();
    private final RectF mIconRect = new RectF();

    private Bitmap mSunBitmap;
    private float mProgress = 0.7f;
    private int mAccent = 0xFFD0BCFF;
    private int mOnAccent = 0xFF381E72;
    private boolean mDragging = false;

    public BrightnessPillView(Context context) {
        super(context);
        mContext = context;
        mTrackPaint.setColor(0xFF2B2933);
        mTrackPaint.setStyle(Paint.Style.FILL);
        mFillPaint.setColor(mAccent);
        mFillPaint.setStyle(Paint.Style.FILL);
        setColors(mAccent, mOnAccent);
        loadSunBitmap();
        syncFromSettings();
    }

    private void loadSunBitmap() {
        try {
            int id = mContext.getResources().getIdentifier("mp_ic_sun", "drawable", mContext.getPackageName());
            if (id != 0) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                mSunBitmap = BitmapFactory.decodeResource(mContext.getResources(), id, opts);
            }
        } catch (Throwable ignored) {
        }
    }

    public void setColors(int accent, int onAccent) {
        mAccent = accent;
        mOnAccent = onAccent;
        mFillPaint.setColor(accent);
        mIconPaint.setColorFilter(new PorterDuffColorFilter(onAccent, PorterDuff.Mode.SRC_IN));
        invalidate();
    }

    public void syncFromSettings() {
        try {
            int cur = Settings.System.getInt(mContext.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 180);
            mProgress = clamp01((cur - MIN_B) / (float) (MAX_B - MIN_B));
        } catch (Throwable ignored) {
        }
        invalidate();
    }

    private void writeBrightness(float frac) {
        mProgress = clamp01(frac);
        int val = Math.round(MIN_B + mProgress * (MAX_B - MIN_B));
        try {
            Settings.System.putInt(mContext.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(mContext.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, val);
        } catch (Throwable ignored) {
        }
        invalidate();
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float r = h / 2f;
        mTrackRect.set(0f, 0f, w, h);
        canvas.drawRoundRect(mTrackRect, r, r, mTrackPaint);

        // Minimum fill width equals pill height so the sun icon ALWAYS fits cleanly inside
        float fillW = Math.max(h, w * mProgress);
        mFillRect.set(0f, 0f, fillW, h);
        canvas.drawRoundRect(mFillRect, r, r, mFillPaint);

        if (mSunBitmap != null && !mSunBitmap.isRecycled()) {
            float iconSz = Math.round(h * 0.62f);
            float cx = fillW - r;
            float cy = h / 2f;
            mIconRect.set(cx - iconSz / 2f, cy - iconSz / 2f, cx + iconSz / 2f, cy + iconSz / 2f);
            canvas.drawBitmap(mSunBitmap, null, mIconRect, mIconPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int w = getWidth();
        int h = getHeight();
        if (w <= 0) return false;

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mDragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(event.getX(), w, h);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mDragging) {
                    updateFromX(event.getX(), w, h);
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mDragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateFromX(float x, int w, int h) {
        float minX = h / 2f;
        float maxX = w - h / 2f;
        float frac = (maxX > minX) ? (x - minX) / (maxX - minX) : 0.5f;
        writeBrightness(frac);
    }
}
