package com.tassve.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Material 3 Expressive centered audio balance pill slider matching M3SeekPill 1:1.
 * -100 = Left, 0 = dead Center, +100 = Right.
 */
final class M3BalancePill extends View {
    interface OnChange { void onValue(int val, boolean done); }

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private int mVal = 0;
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

        // 1. Full capsule track (identical to M3SeekPill)
        mRect.set(0f, 0f, w, h);
        mPaint.setColor(mTrack);
        c.drawRoundRect(mRect, r, r, mPaint);

        // 2. End stop dots matching M3SeekPill
        mPaint.setColor(mAccent);
        c.drawCircle(6f, r, 1.8f, mPaint);
        c.drawCircle(w - 6f, r, 1.8f, mPaint);

        // 3. Full-height thick accent capsule expanding left/right from dead center
        float halfSpan = Math.max(1f, cx - r);
        float px = cx + (mVal / 100f) * halfSpan;
        float left, right;
        if (mVal == 0) {
            left = cx - r;
            right = cx + r;
        } else if (mVal < 0) {
            left = Math.min(cx - r, px - r);
            right = cx + r * 0.25f;
        } else {
            left = cx - r * 0.25f;
            right = Math.max(cx + r, px + r);
        }
        mRect.set(left, 0f, right, h);
        mPaint.setColor(mAccent);
        c.drawRoundRect(mRect, r, r, mPaint);

        // 4. Subtle center reference tick when offset
        if (mVal != 0) {
            mPaint.setColor(M3Ui.withAlpha(mOnAccent, 130));
            mRect.set(cx - 0.8f, h * 0.30f, cx + 0.8f, h * 0.70f);
            c.drawRoundRect(mRect, 0.8f, 0.8f, mPaint);
        }

        // 5. Crisp vertical thumb indicator bar matching M3SeekPill
        float barW = 2.6f;
        float barH = h * 0.42f;
        float bx = (mVal == 0) ? cx : (mVal < 0 ? left + 8.5f : right - 8.5f);
        mPaint.setColor(mOnAccent);
        mRect.set(bx - barW * 0.5f, (h - barH) * 0.5f, bx + barW * 0.5f, (h + barH) * 0.5f);
        c.drawRoundRect(mRect, 1.3f, 1.3f, mPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float w = Math.max(1f, getWidth());
            float f = Math.max(0f, Math.min(1f, ev.getX() / w));
            int next = Math.round((f * 2f - 1f) * 100f);
            if (Math.abs(next) <= 5) next = 0;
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
