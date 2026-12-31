package com.tassve.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Material 3 animated toggle switch (API 19, zero dependencies).
 * Updates purely in place and respects live animation scale.
 */
final class M3Switch extends View {
    private static final int TRACK_OFF_FILL = 0xFF2B2933;
    private static final int TRACK_OFF_STROKE = 0xFF49454F;
    private static final int THUMB_OFF = 0xFF938F99;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mCheckPath = new Path();

    private boolean mChecked;
    private float mProgress;
    private int mAccent;
    private int mAccentOn;
    private long mDurMs = 260L;
    private ValueAnimator mAnim;
    private Runnable mPendingStart;

    M3Switch(Context ctx, boolean checked, int accent, int accentOn) {
        super(ctx);
        mChecked = checked;
        mProgress = checked ? 1f : 0f;
        mAccent = accent;
        mAccentOn = accentOn;
        setClickable(false);
        setFocusable(false);
    }

    boolean isChecked() { return mChecked; }

    void setAnimDuration(long ms) { mDurMs = ms; }

    void setColors(int accent, int accentOn) {
        if (mAccent == accent && mAccentOn == accentOn) return;
        mAccent = accent;
        mAccentOn = accentOn;
        invalidate();
    }

    void setChecked(boolean checked, boolean animate) {
        if (mChecked == checked) return;
        mChecked = checked;
        if (mPendingStart != null) { removeCallbacks(mPendingStart); mPendingStart = null; }
        if (mAnim != null) { mAnim.cancel(); mAnim = null; }
        final float target = checked ? 1f : 0f;
        if (!animate || mDurMs <= 0L || getWidth() == 0) {
            mProgress = target;
            invalidate();
            return;
        }
        final boolean toChecked = checked;
        final long dur = mDurMs;
        mPendingStart = new Runnable() {
            @Override public void run() {
                mPendingStart = null;
                if (mAnim != null) { mAnim.cancel(); mAnim = null; }
                mAnim = ValueAnimator.ofFloat(mProgress, target);
                mAnim.setDuration(dur);
                mAnim.setInterpolator(toChecked ? new OvershootInterpolator(1.05f) : new DecelerateInterpolator(1.8f));
                mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(ValueAnimator va) {
                        mProgress = (Float) va.getAnimatedValue();
                        invalidate();
                    }
                });
                mAnim.start();
            }
        };
        post(mPendingStart);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mPendingStart != null) { removeCallbacks(mPendingStart); mPendingStart = null; }
        if (mAnim != null) { mAnim.cancel(); mAnim = null; }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(38, wSpec), resolveSize(22, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        float t = Math.max(0f, Math.min(1f, mProgress));
        float strokeW = 1.4f;
        float inset = strokeW * 0.5f + 0.8f;
        mRect.set(inset, inset, w - inset, h - inset);
        float innerH = h - 2f * inset;
        float radius = innerH * 0.5f;

        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(blend(TRACK_OFF_FILL, mAccent, t));
        c.drawRoundRect(mRect, radius, radius, mPaint);

        if (t < 0.99f) {
            int alpha = Math.round(255f * (1f - t));
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(strokeW);
            mPaint.setColor((alpha << 24) | (TRACK_OFF_STROKE & 0x00FFFFFF));
            c.drawRoundRect(mRect, radius, radius, mPaint);
        }

        float cy = h * 0.5f;
        float minX = inset + radius;
        float maxX = w - inset - radius;
        float cx = minX + (maxX - minX) * mProgress;
        float offR = innerH * 0.27f;
        float onR = innerH * 0.40f;
        float thumbR = offR + (onR - offR) * t;

        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(blend(THUMB_OFF, mAccentOn, t));
        c.drawCircle(cx, cy, thumbR, mPaint);

        if (t > 0.35f) {
            float gt = Math.min(1f, (t - 0.35f) / 0.65f);
            float gs = thumbR * 0.58f * (0.6f + 0.4f * gt);
            mCheckPath.reset();
            mCheckPath.moveTo(cx - gs * 0.85f, cy + gs * 0.05f);
            mCheckPath.lineTo(cx - gs * 0.15f, cy + gs * 0.72f);
            mCheckPath.lineTo(cx + gs * 0.90f, cy - gs * 0.55f);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.5f);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setStrokeJoin(Paint.Join.ROUND);
            mPaint.setColor((Math.round(255f * gt) << 24) | (mAccent & 0x00FFFFFF));
            c.drawPath(mCheckPath, mPaint);
        } else if (t < 0.35f) {
            float gt = 1f - (t / 0.35f);
            float gs = thumbR * 0.42f;
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.1f);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setColor((Math.round(140f * gt) << 24) | (TRACK_OFF_FILL & 0x00FFFFFF));
            c.drawLine(cx - gs, cy - gs, cx + gs, cy + gs, mPaint);
            c.drawLine(cx + gs, cy - gs, cx - gs, cy + gs, mPaint);
        }
    }

    private static int blend(int a, int b, float t) {
        float i = 1f - t;
        return Color.argb(
                Math.round(Color.alpha(a) * i + Color.alpha(b) * t),
                Math.round(Color.red(a) * i + Color.red(b) * t),
                Math.round(Color.green(a) * i + Color.green(b) * t),
                Math.round(Color.blue(a) * i + Color.blue(b) * t));
    }
}
