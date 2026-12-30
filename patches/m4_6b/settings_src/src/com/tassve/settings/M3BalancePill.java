package com.tassve.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Pixel UI style centered audio balance pill slider (-100 = full Left, 0 = dead Center, +100 = full Right).
 * Pill thumb sits dead center at 0 and fills outward left or right from the midpoint.
 */
final class M3BalancePill extends View {
    interface OnChange { void onValue(int val, boolean done); }

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private int mVal = 0; // -100..+100
    private int mAccent = 0xFFD0BCFF;
    private int mTrack = 0xFF2B2933;
    private int mOnAccent = 0xFF381E72;
    private final OnChange mCb;

    M3BalancePill(Context c, int val, OnChange cb) {
        super(c);
        mVal = clamp(val);
        mCb = cb;
        setClickable(true);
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

    private static int clamp(int v) { return Math.max(-100, Math.min(100, v)); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float r = h * 0.5f;
        float cx = w * 0.5f;

        // 1. Full capsule track
        mRect.set(0f, 0f, w, h);
        mPaint.setColor(mTrack);
        c.drawRoundRect(mRect, r, r, mPaint);

        // 2. Active accent bar extending left or right from dead center
        float halfUsable = Math.max(1f, cx - r * 0.5f);
        float px = cx + (mVal / 100f) * halfUsable;
        if (Math.abs(mVal) >= 2) {
            float left = Math.min(cx, px);
            float right = Math.max(cx, px);
            mRect.set(left - 2f, 2f, right + 2f, h - 2f);
            mPaint.setColor(M3Ui.withAlpha(mAccent, 180));
            c.drawRoundRect(mRect, (h - 4f) * 0.5f, (h - 4f) * 0.5f, mPaint);
        }

        // 3. Subtle center notch tick
        mPaint.setColor(M3Ui.HINT);
        mRect.set(cx - 0.8f, 3f, cx + 0.8f, h - 3f);
        c.drawRoundRect(mRect, 0.8f, 0.8f, mPaint);

        // 4. Pill thumb (dead center at 0)
        float thumbW = Math.max(10f, h * 0.42f);
        float thumbH = h - 4f;
        mRect.set(px - thumbW * 0.5f, 2f, px + thumbW * 0.5f, 2f + thumbH);
        mPaint.setColor(mAccent);
        c.drawRoundRect(mRect, thumbW * 0.5f, thumbW * 0.5f, mPaint);

        // Inner grip line on thumb
        mPaint.setColor(mOnAccent);
        mRect.set(px - 1f, h * 0.30f, px + 1f, h * 0.70f);
        c.drawRoundRect(mRect, 1f, 1f, mPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float w = Math.max(1f, getWidth());
            float f = Math.max(0f, Math.min(1f, ev.getX() / w));
            int next = Math.round((f * 2f - 1f) * 100f);
            // Soft snap to dead center within +/-4
            if (Math.abs(next) <= 4) next = 0;
            next = clamp(next);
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
