package com.tassve.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Animated Pixel-style page indicator dots (#24):
 * smoothly morphs active pill width & position in real time from scroll fraction.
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

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float dotH = 4f;
        float dotW = 4f;
        float pillW = 12f;
        float gap = 5f;
        float cy = h / 2f;

        // Calculate total width (1 pill + (count-1) dots + gaps)
        float totalW = pillW + (mCount - 1) * (dotW + gap);
        float startX = (w - totalW) / 2f;

        // Draw inactive dots
        mPaint.setColor(0x66F4EFF4);
        float x = startX;
        int base = (int) Math.floor(mOffset);
        float frac = mOffset - base;

        // Dynamic pill stretch during swipe (Pixel Launcher3 stretch feel!)
        float stretch = 4f * frac * (1f - frac) * 10f; // peaks +10px at midpoint 0.5
        float activeLeft = startX + mOffset * (dotW + gap) - stretch * 0.25f;
        float activeW = pillW + stretch;

        for (int i = 0; i < mCount; i++) {
            float centerX = startX + i * (dotW + gap) + (i == Math.round(mOffset) ? pillW / 2f : dotW / 2f);
            float lw = dotW;
            // Shift dots gently to keep spacing balanced around the moving active pill
            float dx = startX + i * (dotW + gap);
            if (i > base) dx += (pillW - dotW);
            float right = dx + lw;
            mRect.set(dx, cy - dotH / 2f, right, cy + dotH / 2f);
            canvas.drawRoundRect(mRect, dotH / 2f, dotH / 2f, mPaint);
            x += dotW + gap;
        }

        // Draw smoothly morphing active accent pill on top
        mPaint.setColor(mAccent);
        mRect.set(activeLeft, cy - dotH / 2f, activeLeft + activeW, cy + dotH / 2f);
        canvas.drawRoundRect(mRect, dotH / 2f, dotH / 2f, mPaint);
    }
}
