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
 * Off: outlined pill track (#49454F), small neutral thumb with subtle cross.
 * On: solid accent pill track, larger thumb with crisp checkmark glyph.
 */
final class M3Switch extends View {
    private static final int TRACK_OFF_FILL = 0xFF2B2933;
    private static final int TRACK_OFF_STROKE = 0xFF49454F;
    private static final int THUMB_OFF = 0xFF938F99;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mCheckPath = new Path();

    private boolean mChecked;
    private float mProgress; // 0f = off, 1f = on
    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private ValueAnimator mAnim;

    M3Switch(Context ctx, boolean checked, int accent, int accentOn) {
        super(ctx);
        mChecked = checked;
        mProgress = checked ? 1f : 0f;
        mAccent = accent;
        mAccentOn = accentOn;
        setClickable(false);
        setFocusable(false);
    }

    boolean isChecked() {
        return mChecked;
    }

    void setColors(int accent, int accentOn) {
        if (mAccent == accent && mAccentOn == accentOn) return;
        mAccent = accent;
        mAccentOn = accentOn;
        invalidate();
    }

    void setChecked(boolean checked, boolean animate) {
        if (mChecked == checked) return;
        mChecked = checked;
        if (mAnim != null) {
            mAnim.cancel();
            mAnim = null;
        }
        float target = checked ? 1f : 0f;
        if (!animate || getWidth() == 0) {
            mProgress = target;
            invalidate();
            return;
        }
        mAnim = ValueAnimator.ofFloat(mProgress, target);
        mAnim.setDuration(220L);
        mAnim.setInterpolator(checked ? new OvershootInterpolator(1.1f) : new DecelerateInterpolator(1.8f));
        mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator va) {
                mProgress = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mAnim.start();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = resolveSize(38, wSpec);
        int h = resolveSize(22, hSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        float t = Math.max(0f, Math.min(1f, mProgress));
        float strokeW = 1.4f;
        float halfStroke = strokeW * 0.5f;
        mRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke);
        float radius = (h - strokeW) * 0.5f;

        // Track fill
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(blendColor(TRACK_OFF_FILL, mAccent, t));
        c.drawRoundRect(mRect, radius, radius, mPaint);

        // Track outline (fades out as switch turns on)
        if (t < 0.99f) {
            int alpha = Math.round(255f * (1f - t));
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(strokeW);
            mPaint.setColor((alpha << 24) | (TRACK_OFF_STROKE & 0x00FFFFFF));
            c.drawRoundRect(mRect, radius, radius, mPaint);
        }

        // Sliding circular thumb (small when off, larger when on)
        float cy = h * 0.5f;
        float minX = h * 0.5f;
        float maxX = w - h * 0.5f;
        // Allow subtle overshoot for tactile spring feel
        float cx = minX + (maxX - minX) * mProgress;
        float offR = h * 0.25f;
        float onR = h * 0.37f;
        float thumbR = offR + (onR - offR) * t;

        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(blendColor(THUMB_OFF, mAccentOn, t));
        c.drawCircle(cx, cy, thumbR, mPaint);

        // Crisp checkmark glyph when on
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
            int ga = Math.round(255f * gt);
            mPaint.setColor((ga << 24) | (mAccent & 0x00FFFFFF));
            c.drawPath(mCheckPath, mPaint);
        } else if (t < 0.35f) {
            // Subtle cross glyph inside off thumb
            float gt = 1f - (t / 0.35f);
            float gs = thumbR * 0.44f;
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.1f);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            int ga = Math.round(140f * gt);
            mPaint.setColor((ga << 24) | (TRACK_OFF_FILL & 0x00FFFFFF));
            c.drawLine(cx - gs, cy - gs, cx + gs, cy + gs, mPaint);
            c.drawLine(cx + gs, cy - gs, cx - gs, cy + gs, mPaint);
        }
    }

    private static int blendColor(int from, int to, float t) {
        float inv = 1f - t;
        int a = Math.round(Color.alpha(from) * inv + Color.alpha(to) * t);
        int r = Math.round(Color.red(from) * inv + Color.red(to) * t);
        int g = Math.round(Color.green(from) * inv + Color.green(to) * t);
        int b = Math.round(Color.blue(from) * inv + Color.blue(to) * t);
        return Color.argb(a, r, g, b);
    }
}
