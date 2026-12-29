package com.tassve.settings;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Material 3 Expressive thick full-height pill slider (28px tall capsule,
 * optional leading icon, subtle vertical indicator, trailing stop dot).
 */
final class M3SeekPill extends View {
    interface OnChange { void onValue(int val, boolean done); }

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF mRect = new RectF();
    private int mMin, mMax, mVal;
    private int mAccent = 0xFFD0BCFF;
    private int mTrack = 0xFF2B2933;
    private int mOnAccent = 0xFF381E72;
    private Bitmap mIcon;
    private OnChange mCb;

    M3SeekPill(Context c, int min, int max, int val, OnChange cb) {
        super(c);
        mMin = min;
        mMax = Math.max(min + 1, max);
        mVal = clamp(val);
        mCb = cb;
        setClickable(true);
    }

    void setIcon(int resId) {
        try {
            mIcon = BitmapFactory.decodeResource(getResources(), resId);
        } catch (Throwable ignored) {}
        invalidate();
    }

    void setColors(int accent, int track, int onAccent) {
        mAccent = accent;
        mTrack = track;
        mOnAccent = onAccent;
        invalidate();
    }

    void setValue(int v) {
        mVal = clamp(v);
        invalidate();
    }

    int getValue() { return mVal; }

    private int clamp(int v) { return Math.max(mMin, Math.min(mMax, v)); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float r = h * 0.5f;

        // Track
        mRect.set(0f, 0f, w, h);
        mPaint.setColor(mTrack);
        c.drawRoundRect(mRect, r, r, mPaint);

        // Filled active capsule
        float frac = (mVal - mMin) / (float) (mMax - mMin);
        float fw = Math.max(h, w * frac);
        mRect.set(0f, 0f, fw, h);
        mPaint.setColor(mAccent);
        c.drawRoundRect(mRect, r, r, mPaint);

        // Leading icon inside active pill
        if (mIcon != null) {
            float is = Math.min(13f, h * 0.50f);
            float ix = r - is * 0.5f;
            float iy = (h - is) * 0.5f;
            mIconPaint.setColorFilter(new PorterDuffColorFilter(mOnAccent, PorterDuff.Mode.SRC_IN));
            mRect.set(ix, iy, ix + is, iy + is);
            c.drawBitmap(mIcon, null, mRect, mIconPaint);
        }

        // Subtle thumb indicator dot/bar near trailing edge of fill
        mPaint.setColor(mOnAccent);
        if (mIcon == null || fw > h * 1.45f) {
            float barW = 2.6f;
            float barH = h * 0.42f;
            float bx = fw - 8.5f;
            mRect.set(bx - barW * 0.5f, (h - barH) * 0.5f, bx + barW * 0.5f, (h + barH) * 0.5f);
            c.drawRoundRect(mRect, 1.3f, 1.3f, mPaint);
        }

        // Stop dot at far right if not at max
        if (fw < w - 8f) {
            mPaint.setColor(mAccent);
            c.drawCircle(w - 6f, h * 0.5f, 1.8f, mPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float f = Math.max(0f, Math.min(1f, ev.getX() / Math.max(1f, getWidth())));
            int next = clamp(Math.round(mMin + f * (mMax - mMin)));
            if (next != mVal || a == MotionEvent.ACTION_UP) {
                mVal = next;
                invalidate();
                if (mCb != null) mCb.onValue(mVal, a == MotionEvent.ACTION_UP);
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
