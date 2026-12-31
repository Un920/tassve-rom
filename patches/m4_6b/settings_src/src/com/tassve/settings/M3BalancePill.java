package com.tassve.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Material 3 Expressive centered audio balance pill slider matching M3SeekPill 1:1.
 * Exact 1% resolution across -100..+100 (-100 = Left, 0 = dead Center, +100 = Right).
 */
final class M3BalancePill extends View {
    interface OnChange { void onValue(int val, boolean done); }

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private int mVal = 0;
    private float mAnimVal = 0f;
    private int mAccent = 0xFFD0BCFF;
    private int mTrack = 0xFF2B2933;
    private int mOnAccent = 0xFF381E72;
    private ValueAnimator mAnim;
    private final OnChange mCb;

    M3BalancePill(Context c, int val, OnChange cb) {
        super(c);
        mVal = clamp(val);
        mAnimVal = mVal;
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
        if (mAnim != null) { mAnim.cancel(); mAnim = null; }
        mVal = clamp(v);
        mAnimVal = mVal;
        invalidate();
    }

    void animateTo(int target, long durMs) {
        if (mAnim != null) { mAnim.cancel(); mAnim = null; }
        final int clamped = clamp(target);
        mVal = clamped;
        if (durMs <= 0L) {
            mAnimVal = clamped;
            invalidate();
            return;
        }
        mAnim = ValueAnimator.ofFloat(mAnimVal, clamped);
        mAnim.setDuration(durMs);
        mAnim.setInterpolator(new DecelerateInterpolator(2.0f));
        mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mAnimVal = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mAnim.start();
    }

    int getValue() { return mVal; }

    private static int clamp(int v) { return Math.max(-100, Math.min(100, v)); }

    @Override
    protected void onDetachedFromWindow() {
        if (mAnim != null) { mAnim.cancel(); mAnim = null; }
        super.onDetachedFromWindow();
    }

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

        // 3. Continuous full-height accent capsule growing smoothly from dead center
        float halfSpan = Math.max(1f, cx - r);
        float px = cx + (mAnimVal / 100f) * halfSpan;
        float left = Math.min(cx - r, px - r);
        float right = Math.max(cx + r, px + r);
        mRect.set(left, 0f, right, h);
        mPaint.setColor(mAccent);
        c.drawRoundRect(mRect, r, r, mPaint);

        // 4. Subtle center reference tick when offset
        if (Math.abs(mAnimVal) > 1f) {
            mPaint.setColor(M3Ui.withAlpha(mOnAccent, 130));
            mRect.set(cx - 0.8f, h * 0.30f, cx + 0.8f, h * 0.70f);
            c.drawRoundRect(mRect, 0.8f, 0.8f, mPaint);
        }

        // 5. Crisp vertical thumb indicator bar moving 1:1 with pointer
        float barW = 2.6f;
        float barH = h * 0.42f;
        mPaint.setColor(mOnAccent);
        mRect.set(px - barW * 0.5f, (h - barH) * 0.5f, px + barW * 0.5f, (h + barH) * 0.5f);
        c.drawRoundRect(mRect, 1.3f, 1.3f, mPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            if (a == MotionEvent.ACTION_DOWN && mAnim != null) { mAnim.cancel(); mAnim = null; }
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float w = Math.max(1f, getWidth());
            float f = Math.max(0f, Math.min(1f, ev.getX() / w));
            int next = clamp(Math.round((f * 2f - 1f) * 100f));
            if (next != mVal || a == MotionEvent.ACTION_UP) {
                mVal = next;
                mAnimVal = next;
                invalidate();
                if (mCb != null) mCb.onValue(mVal, a == MotionEvent.ACTION_UP);
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
