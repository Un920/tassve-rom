package com.tassve.incall;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Pure-Canvas Google Phone M3 Expressive shape-morphing pill toggle button.
 * Off state: full capsule (#24222D) with light glyph.
 * On state: morphs corner radius to rounded squircle (9px) + accent fill + dark glyph.
 * Zero black-corner dirty rects under API 19 software rendering.
 */
final class TassveMorphPill extends View {
    private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIc = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF mRect = new RectF();
    private final Rect mDst = new Rect();

    private Bitmap mOffBmp, mOnBmp;
    private int mOffBg = 0xFF24222D;
    private int mOnBg = 0xFFD0BCFF;
    private int mOffFg = 0xFFF4EFF4;
    private int mOnFg = 0xFF381E72;
    private int mIconSize = 18;
    private boolean mChecked = false;
    private boolean mMorphEnabled = true;
    private float mMorph = 0f; // 0 = off capsule, 1 = on squircle
    private float mPress = 0f;
    private float mAnimScale = 0.5f;
    private ValueAnimator mMorphAnim, mPressAnim;

    TassveMorphPill(Context c) {
        super(c);
        setClickable(true);
    }

    void setBitmaps(Bitmap offBmp, Bitmap onBmp, int iconSizePx) {
        mOffBmp = offBmp;
        mOnBmp = (onBmp != null) ? onBmp : offBmp;
        mIconSize = iconSizePx;
        invalidate();
    }

    void setColors(int offBg, int onBg, int offFg, int onFg) {
        mOffBg = offBg;
        mOnBg = onBg;
        mOffFg = offFg;
        mOnFg = onFg;
        invalidate();
    }

    void setAnimScale(float scale) { mAnimScale = scale; }
    void setMorphEnabled(boolean enabled) { mMorphEnabled = enabled; }
    boolean isChecked() { return mChecked; }

    void setChecked(boolean checked, boolean animate) {
        if (mChecked == checked && Math.abs(mMorph - (checked ? 1f : 0f)) < 0.01f) return;
        mChecked = checked;
        float to = checked ? 1f : 0f;
        if (mMorphAnim != null) mMorphAnim.cancel();
        long dur = animate ? Math.round(210L * mAnimScale) : 0L;
        if (dur <= 0L) {
            mMorph = to;
            invalidate();
            return;
        }
        mMorphAnim = ValueAnimator.ofFloat(mMorph, to);
        mMorphAnim.setDuration(dur);
        mMorphAnim.setInterpolator(new DecelerateInterpolator(2.2f));
        mMorphAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mMorph = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mMorphAnim.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!isEnabled()) return false;
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) animPress(1f);
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) animPress(0f);
        return super.onTouchEvent(ev);
    }

    private void animPress(float to) {
        if (mPressAnim != null) mPressAnim.cancel();
        long dur = Math.round((to > mPress ? 65L : 130L) * mAnimScale);
        if (dur <= 0L) { mPress = to; invalidate(); return; }
        mPressAnim = ValueAnimator.ofFloat(mPress, to);
        mPressAnim.setDuration(dur);
        mPressAnim.setInterpolator(new DecelerateInterpolator(2f));
        mPressAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mPress = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mPressAnim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float inset = mPress * 1.3f;
        float capR = (h - inset * 2f) * 0.5f;
        float sqR = 9f;
        float r = mMorphEnabled ? (capR + (sqR - capR) * mMorph) : capR;

        int fill = mixColor(mOffBg, mOnBg, mMorph);
        if (mPress > 0f) fill = mixColor(fill, 0xFFFFFFFF, 0.14f * mPress);
        if (!isEnabled()) fill = Color.argb(120, Color.red(fill), Color.green(fill), Color.blue(fill));
        mBg.setColor(fill);
        mRect.set(inset, inset, w - inset, h - inset);
        canvas.drawRoundRect(mRect, r, r, mBg);

        Bitmap bmp = mMorph >= 0.5f ? mOnBmp : mOffBmp;
        if (bmp != null) {
            int fg = mixColor(mOffFg, mOnFg, mMorph);
            if (!isEnabled()) fg = Color.argb(110, Color.red(fg), Color.green(fg), Color.blue(fg));
            mIc.setColorFilter(new PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN));
            int sz = mIconSize;
            int l = Math.round((w - sz) * 0.5f);
            int t = Math.round((h - sz) * 0.5f);
            mDst.set(l, t, l + sz, t + sz);
            canvas.drawBitmap(bmp, null, mDst, mIc);
        }
    }

    private static int mixColor(int a, int b, float w) {
        float i = 1f - w;
        return Color.argb(
                Math.round(Color.alpha(a) * i + Color.alpha(b) * w),
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }
}
