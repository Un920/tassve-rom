package com.tassve.contacts;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Pure-Canvas Material 3 Expressive animated switch (API 19 LDPI).
 */
final class M3Switch extends View {
    private static final int TRACK_OFF = 0xFF2B2933;
    private static final int OUTLINE_OFF = 0xFF847F90;
    private static final int THUMB_OFF = 0xFF938F99;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();

    private boolean mChecked;
    private float mPos;
    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private ValueAnimator mAnim;

    M3Switch(Context c, boolean checked) {
        super(c);
        mChecked = checked;
        mPos = checked ? 1f : 0f;
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(1.2f);
    }

    void setAccent(int accent, int onAccent) {
        mAccent = accent;
        mAccentOn = onAccent;
        invalidate();
    }

    void setAnimScale(float scale) {
        mAnimScale = scale;
    }

    boolean isChecked() { return mChecked; }

    void setChecked(boolean checked, boolean animate) {
        if (mChecked == checked) return;
        mChecked = checked;
        if (mAnim != null) mAnim.cancel();
        long dur = animate ? Math.round(180L * mAnimScale) : 0L;
        if (dur <= 0L) {
            mPos = checked ? 1f : 0f;
            invalidate();
            return;
        }
        mAnim = ValueAnimator.ofFloat(mPos, checked ? 1f : 0f);
        mAnim.setDuration(dur);
        mAnim.setInterpolator(new DecelerateInterpolator(2.0f));
        mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                mPos = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        mAnim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float inset = 1.5f;
        float innerH = h - 2f * inset;
        float r = innerH * 0.5f;
        mRect.set(inset, inset, w - inset, h - inset);
        mPaint.setColor(blend(TRACK_OFF, mAccent, mPos));
        canvas.drawRoundRect(mRect, r, r, mPaint);
        if (mPos < 0.99f) {
            mStroke.setColor(blend(OUTLINE_OFF, mAccent, mPos));
            canvas.drawRoundRect(mRect, r, r, mStroke);
        }
        float thumbR = (innerH * 0.27f) + mPos * (innerH * 0.13f);
        float startX = inset + r;
        float endX = w - inset - r;
        float cx = startX + (endX - startX) * mPos;
        mPaint.setColor(blend(THUMB_OFF, mAccentOn, mPos));
        canvas.drawCircle(cx, h * 0.5f, thumbR, mPaint);
    }

    private static int blend(int a, int b, float t) {
        float i = 1f - t;
        int r = Math.round(((a >> 16) & 0xFF) * i + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * i + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * i + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
