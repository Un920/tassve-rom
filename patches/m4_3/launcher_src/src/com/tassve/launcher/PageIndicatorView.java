package com.tassve.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Animated Pixel-style page indicator dots:
 * Smoothly morphs each indicator between a 4px dot and a 12px active pill
 * using cumulative left-to-right flow (zero overshoot, zero jump).
 */
final class PageIndicatorView extends View {
    private int mCount = 1;
    private float mOffset = 0f;
    private int mAccent = 0xFFD0BCFF;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();

    PageIndicatorView(Context context) {
        super(context);
        mPaint.setStyle(Paint.Style.FILL);
    }

    void setState(float pageOffset, int count, int accent) {
        mCount = Math.max(1, count);
        mOffset = Math.max(0f, Math.min(mCount - 1, pageOffset));
        mAccent = accent;
        invalidate();
    }

    private static int blendColor(int c0, int c1, float t) {
        int a0 = (c0 >>> 24) & 0xFF, r0 = (c0 >> 16) & 0xFF, g0 = (c0 >> 8) & 0xFF, b0 = c0 & 0xFF;
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int a = Math.round(a0 + (a1 - a0) * t);
        int r = Math.round(r0 + (r1 - r0) * t);
        int g = Math.round(g0 + (g1 - g0) * t);
        int b = Math.round(b0 + (b1 - b0) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        final float dotH = 4f;
        final float dotW = 4f;
        final float pillW = 12f;
        final float gap = 5f;
        final float cy = h / 2f;
        final int inactiveColor = 0x66F4EFF4;

        // Exact sum of indicator widths stays strictly constant: pillW + (mCount - 1) * dotW
        float totalW = pillW + (mCount - 1) * (dotW + gap);
        float x = (w - totalW) / 2f;

        for (int i = 0; i < mCount; i++) {
            float dist = Math.abs(i - mOffset);
            float t = dist >= 1f ? 0f : (1f - dist);
            float iw = dotW + (pillW - dotW) * t;
            mPaint.setColor(blendColor(inactiveColor, mAccent, t));
            mRect.set(x, cy - dotH / 2f, x + iw, cy + dotH / 2f);
            canvas.drawRoundRect(mRect, dotH / 2f, dotH / 2f, mPaint);
            x += iw + gap;
        }
    }
}
