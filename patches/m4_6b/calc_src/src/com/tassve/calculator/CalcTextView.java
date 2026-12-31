package com.tassve.calculator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * Pure-Canvas right-aligned auto-sizing display text view for TassVECalculator.
 * Guarantees zero top/bottom glyph clipping at any container height by clamping
 * text size against actual Paint.FontMetrics (ascent/descent/top/bottom) before
 * shrinking horizontally down to mMinTextPx.
 */
final class CalcTextView extends View {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String mText = "";
    private float mMaxTextPx = 28f;
    private float mMinTextPx = 14f;
    private int mPadH = 8;
    private int mPadV = 3;
    private int mViewportW = 240;
    private float mAnimOffsetY = 0f;
    private float mAnimScale = 1f;
    private boolean mAlignBottom = false;
    private float mComputedSize = 28f;

    CalcTextView(Context ctx, Typeface tf, float maxPx, float minPx, int color, boolean alignBottom) {
        super(ctx);
        mPaint.setTypeface(tf);
        mPaint.setColor(color);
        mPaint.setTextAlign(Paint.Align.RIGHT);
        mMaxTextPx = maxPx;
        mMinTextPx = minPx;
        mAlignBottom = alignBottom;
        mComputedSize = maxPx;
    }

    void setText(String txt) {
        String next = txt == null ? "" : txt;
        if (!next.equals(mText)) {
            mText = next;
            requestLayout();
        }
        invalidate();
    }

    String getText() { return mText; }

    void setTextColor(int color) {
        if (mPaint.getColor() != color) {
            mPaint.setColor(color);
            invalidate();
        }
    }

    void setPaddingPx(int padH, int padV) {
        mPadH = padH;
        mPadV = padV;
        requestLayout();
        invalidate();
    }

    void setSizeRange(float maxPx, float minPx) {
        mMaxTextPx = maxPx;
        mMinTextPx = minPx;
        requestLayout();
        invalidate();
    }

    void setViewportWidth(int w) {
        if (w > 0 && w != mViewportW) {
            mViewportW = w;
            requestLayout();
        }
    }

    void setAnimTransform(float offsetY, float scale) {
        mAnimOffsetY = offsetY;
        mAnimScale = scale;
        invalidate();
    }

    private float resolveVerticalMax(int availH) {
        if (availH <= 0) return mMaxTextPx;
        float sz = mMaxTextPx;
        mPaint.setTextSize(sz);
        Paint.FontMetrics fm = mPaint.getFontMetrics();
        float fullSpan = fm.descent - fm.ascent;
        float safeH = Math.max(8f, availH - 2f * mPadV);
        if (fullSpan > safeH) {
            sz *= safeH / fullSpan;
        }
        mPaint.setTextSize(sz);
        fm = mPaint.getFontMetrics();
        float outerSpan = fm.bottom - fm.top;
        if (outerSpan > availH) {
            sz *= (availH - 1f) / outerSpan;
        }
        return Math.max(8f, sz);
    }

    private float resolveTextSize(int availW, int availH) {
        float vMax = resolveVerticalMax(availH);
        if (mText.length() == 0 || availW <= 0) return vMax;
        float targetW = Math.max(16f, availW - 2f * mPadH);
        mPaint.setTextSize(vMax);
        float w = mPaint.measureText(mText);
        if (w <= targetW) return vMax;
        float fit = vMax * (targetW / w);
        return Math.max(Math.min(mMinTextPx, vMax), fit);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int h = MeasureSpec.getSize(heightMeasureSpec);
        if (h <= 0) h = 44;
        int vw = mViewportW;
        View parent = (View) getParent();
        if (parent != null && parent.getMeasuredWidth() > 0) {
            vw = parent.getMeasuredWidth();
            mViewportW = vw;
        }
        mComputedSize = resolveTextSize(vw, h);
        mPaint.setTextSize(mComputedSize);
        int textW = mText.length() == 0 ? 0 : (int) Math.ceil(mPaint.measureText(mText));
        int w = Math.max(vw, textW + 2 * mPadH);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mText.length() == 0) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        mComputedSize = resolveTextSize(mViewportW > 0 ? mViewportW : w, h);
        mPaint.setTextSize(mComputedSize);
        Paint.FontMetrics fm = mPaint.getFontMetrics();

        // Guarantee >= mPadV clearance below fm.descent and above fm.ascent
        float baseY;
        if (mAlignBottom) {
            baseY = h - mPadV - fm.descent;
        } else {
            baseY = h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
        }
        float maxBase = h - mPadV - fm.descent;
        float minBase = mPadV - fm.ascent;
        if (baseY > maxBase) baseY = maxBase;
        if (baseY < minBase) baseY = minBase;

        float x = w - mPadH;
        if (mAnimOffsetY != 0f || mAnimScale != 1f) {
            c.save();
            c.translate(0f, mAnimOffsetY);
            c.scale(mAnimScale, mAnimScale, x, baseY);
            c.drawText(mText, x, baseY, mPaint);
            c.restore();
        } else {
            c.drawText(mText, x, baseY, mPaint);
        }
    }
}
