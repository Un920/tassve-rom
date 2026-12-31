package com.tassve.calculator;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Pure-Canvas Material 3 Expressive keypad button matching Pixel Calculator 9.1.
 * Morphs corner radius smoothly from full stadium pill (roundPercent=1.0) to
 * rounded squircle (roundPercent=0.5) on press with zero -gpu off corner artifacts.
 * Uses native ValueAnimator durations (never manually double-scaled).
 */
final class CalcKeyButton extends View {
    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final RectF mDst = new RectF();

    private Bitmap mGlyph;
    private String mLabel;
    private int mNormalBg;
    private int mPressBg;
    private int mTint;
    private float mGlyphScale = 0.44f;
    private float mPress = 0f;
    private boolean mChecked = false;
    private float mCheckedFrac = 0f;
    private int mCheckedBg;
    private int mCheckedTint;
    private float mGlyphAlpha = 1f;
    private boolean mHasBg = true;
    private ValueAnimator mPressAnim;
    private ValueAnimator mCheckAnim;
    private ValueAnimator mSwapAnim;

    CalcKeyButton(Context ctx) {
        super(ctx);
        mTextPaint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
    }

    void setStyle(int normalBg, int pressBg, int tint) {
        mNormalBg = normalBg;
        mPressBg = pressBg;
        mTint = tint;
        mHasBg = Color.alpha(normalBg) > 0 || Color.alpha(pressBg) > 0;
        invalidate();
    }

    void setCheckedStyle(int checkedBg, int checkedTint) {
        mCheckedBg = checkedBg;
        mCheckedTint = checkedTint;
        invalidate();
    }

    void setChecked(boolean checked, boolean animate) {
        if (mChecked == checked) return;
        mChecked = checked;
        if (mCheckAnim != null) { mCheckAnim.cancel(); mCheckAnim = null; }
        float target = checked ? 1f : 0f;
        if (!animate) {
            mCheckedFrac = target;
            invalidate();
            return;
        }
        mCheckAnim = ValueAnimator.ofFloat(mCheckedFrac, target);
        mCheckAnim.setDuration(160L);
        mCheckAnim.setInterpolator(new DecelerateInterpolator(2.0f));
        mCheckAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mCheckedFrac = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mCheckAnim.start();
    }

    void setGlyph(Bitmap bmp, float scaleFraction) {
        mGlyph = bmp;
        mGlyphScale = scaleFraction;
        mLabel = null;
        invalidate();
    }

    void swapGlyph(final Bitmap next, final float scaleFraction) {
        if (mGlyph == next) return;
        if (mSwapAnim != null) { mSwapAnim.cancel(); mSwapAnim = null; }
        mSwapAnim = ValueAnimator.ofFloat(1f, 0f, 1f);
        mSwapAnim.setDuration(160L);
        mSwapAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            private boolean swapped = false;
            @Override public void onAnimationUpdate(ValueAnimator va) {
                float f = va.getAnimatedFraction();
                if (!swapped && f >= 0.5f) {
                    mGlyph = next;
                    mGlyphScale = scaleFraction;
                    swapped = true;
                }
                mGlyphAlpha = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mSwapAnim.start();
    }

    void setLabel(String txt, float px, Typeface tf) {
        mLabel = txt;
        mGlyph = null;
        mTextPaint.setTextSize(px);
        mTextPaint.setTypeface(tf);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!isEnabled()) return false;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            animatePress(1f, 75L);
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            animatePress(0f, 190L);
        }
        return super.onTouchEvent(ev);
    }

    private void animatePress(float target, long dur) {
        if (mPressAnim != null) { mPressAnim.cancel(); mPressAnim = null; }
        mPressAnim = ValueAnimator.ofFloat(mPress, target);
        mPressAnim.setDuration(dur);
        mPressAnim.setInterpolator(new DecelerateInterpolator(2.0f));
        mPressAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mPress = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mPressAnim.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        // Morph roundPercent: 1.0 (full pill) -> 0.5 (squircle) on press or checked state
        float morph = Math.max(mPress, mCheckedFrac);
        float inset = mPress * 0.9f;
        mRect.set(inset, inset, w - inset, h - inset);
        float minSide = Math.min(mRect.width(), mRect.height());
        float maxR = minSide * 0.5f;
        float squircleR = minSide * 0.28f;
        float r = maxR + (squircleR - maxR) * morph;

        if (mHasBg) {
            int baseBg = mCheckedFrac > 0f ? blend(mNormalBg, mCheckedBg, mCheckedFrac) : mNormalBg;
            int bg = mPress > 0f ? blend(baseBg, mPressBg, mPress) : baseBg;
            if (Color.alpha(bg) > 0) {
                mBgPaint.setColor(bg);
                c.drawRoundRect(mRect, r, r, mBgPaint);
            }
        }

        int tint = mCheckedFrac > 0f ? blend(mTint, mCheckedTint, mCheckedFrac) : mTint;
        if (mGlyph != null) {
            float maxH = h * mGlyphScale;
            float maxW = w * 0.74f;
            float gw = mGlyph.getWidth();
            float gh = mGlyph.getHeight();
            if (gw > 0f && gh > 0f) {
                float s = Math.min(maxH / gh, maxW / gw);
                float dw = gw * s;
                float dh = gh * s;
                float dx = (w - dw) * 0.5f;
                float dy = (h - dh) * 0.5f;
                mDst.set(dx, dy, dx + dw, dy + dh);
                mGlyphPaint.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN));
                mGlyphPaint.setAlpha(Math.round(255f * mGlyphAlpha));
                c.drawBitmap(mGlyph, null, mDst, mGlyphPaint);
            }
        } else if (mLabel != null && mLabel.length() > 0) {
            mTextPaint.setColor(tint);
            mTextPaint.setAlpha(Math.round(Color.alpha(tint) * mGlyphAlpha));
            Paint.FontMetrics fm = mTextPaint.getFontMetrics();
            float ty = h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            c.drawText(mLabel, w * 0.5f, ty, mTextPaint);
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
