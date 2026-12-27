package com.tassve.style;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Compact live Canvas preview card reflecting active Mini Pixel accent color,
 * icon shape, themed monochrome mode, clock widget style, and search bar.
 */
final class StylePreviewView extends View {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();
    private final Typeface mBold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface mNormal = Typeface.create("sans-serif", Typeface.NORMAL);
    private StyleStore mStore;

    StylePreviewView(Context context, StyleStore store) {
        super(context);
        mStore = store;
    }

    void update(StyleStore store) {
        mStore = store;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0 || mStore == null) return;

        // Tonal gradient-like rounded card background
        mRect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(mStore.tonalMix(StyleStore.SURFACE_CARD, 0.14f));
        canvas.drawRoundRect(mRect, 12f, 12f, mPaint);

        // Subtle outer accent-tinted hairline border
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(1f);
        mPaint.setColor(mStore.tonalMix(StyleStore.OUTLINE_DIVIDER, 0.35f));
        canvas.drawRoundRect(mRect, 12f, 12f, mPaint);

        // Left side: mini clock preview
        float leftCx = w * 0.25f;
        if ("scalloped_analog".equals(mStore.clockWidgetStyle)) {
            float cy = h * 0.50f;
            float r0 = Math.min(w * 0.12f, h * 0.34f);
            float amp = r0 * 0.12f;
            mPath.reset();
            for (int i = 0; i <= 48; i++) {
                double th = (i / 48.0) * Math.PI * 2.0;
                double r = r0 + amp * Math.cos(12.0 * th);
                float px = leftCx + (float) (Math.cos(th) * r);
                float py = cy + (float) (Math.sin(th) * r);
                if (i == 0) mPath.moveTo(px, py);
                else mPath.lineTo(px, py);
            }
            mPath.close();
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mStore.accentColor);
            canvas.drawPath(mPath, mPaint);

            // Hands
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2.0f);
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setColor(mStore.accentOnColor);
            canvas.drawLine(leftCx, cy, leftCx - r0 * 0.42f, cy - r0 * 0.22f, mPaint);
            canvas.drawLine(leftCx, cy, leftCx + r0 * 0.52f, cy - r0 * 0.32f, mPaint);
        } else if ("minimal".equals(mStore.clockWidgetStyle)) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setTextAlign(Paint.Align.CENTER);
            mPaint.setTypeface(mBold);
            mPaint.setTextSize(15f);
            mPaint.setColor(mStore.accentColor);
            canvas.drawText("10:08", leftCx, h * 0.50f, mPaint);
            mPaint.setTypeface(mNormal);
            mPaint.setTextSize(7.5f);
            mPaint.setColor(StyleStore.INK_SECONDARY);
            canvas.drawText("At a Glance", leftCx, h * 0.72f, mPaint);
        } else {
            // Stacked two-tone digital clock
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setTextAlign(Paint.Align.CENTER);
            mPaint.setTypeface(mBold);
            mPaint.setTextSize(19f);
            mPaint.setColor(mStore.accentColor);
            canvas.drawText("10", leftCx, h * 0.46f, mPaint);
            mPaint.setColor(StyleStore.INK_PRIMARY);
            canvas.drawText("08", leftCx, h * 0.80f, mPaint);
        }

        // Subtle divider between clock preview and icons/accent preview
        float divX = w * 0.47f;
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(1f);
        mPaint.setColor(StyleStore.OUTLINE_DIVIDER);
        canvas.drawLine(divX, 10f, divX, h - 10f, mPaint);

        // Right side top: 3 mini shaped app icons
        float startX = divX + 12f;
        float gap = 8f;
        float sz = 20f;
        float iy = mStore.showSearchBar ? 9f : 13f;
        int[] baseColors = new int[] { 0xFF4285F4, 0xFF34A853, 0xFFEA4335 };
        for (int i = 0; i < 3; i++) {
            float ix = startX + i * (sz + gap);
            mRect.set(ix, iy, ix + sz, iy + sz);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mStore.themedIcons ? mStore.tonalMix(StyleStore.SURFACE_PILL, 0.28f) : baseColors[i]);
            drawShaped(canvas, mRect, mStore.iconShape, mPaint);

            // Inner dot glyph representing icon foreground
            mPaint.setColor(mStore.themedIcons ? mStore.accentColor : 0xF0FFFFFF);
            canvas.drawCircle(ix + sz / 2f, iy + sz / 2f, 3.6f, mPaint);
        }

        // Right side middle: optional mini search bar pill
        float pillY = mStore.showSearchBar ? iy + sz + 6f : iy + sz + 9f;
        if (mStore.showSearchBar) {
            mRect.set(startX, pillY, w - 11f, pillY + 9f);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(StyleStore.SURFACE_PILL);
            canvas.drawRoundRect(mRect, 4.5f, 4.5f, mPaint);
            mPaint.setColor(mStore.accentColor);
            canvas.drawCircle(startX + 5f, pillY + 4.5f, 2f, mPaint);
            pillY += 13f;
        }

        // Right side bottom: active accent hex badge pill
        mRect.set(startX, pillY, w - 11f, pillY + 13f);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(mStore.accentColor);
        canvas.drawRoundRect(mRect, 6.5f, 6.5f, mPaint);
        mPaint.setTextAlign(Paint.Align.CENTER);
        mPaint.setTypeface(mBold);
        mPaint.setTextSize(8f);
        mPaint.setColor(mStore.accentOnColor);
        canvas.drawText(mStore.accentHex + " · " + shortShape(mStore.iconShape),
                mRect.centerX(), mRect.centerY() + 2.8f, mPaint);
    }

    private void drawShaped(Canvas c, RectF r, String shape, Paint p) {
        if ("circle".equals(shape)) {
            c.drawOval(r, p);
        } else if ("squircle".equals(shape)) {
            c.drawRoundRect(r, r.width() * 0.34f, r.height() * 0.34f, p);
        } else if ("rounded_square".equals(shape)) {
            c.drawRoundRect(r, r.width() * 0.22f, r.height() * 0.22f, p);
        } else {
            c.drawRoundRect(r, r.width() * 0.08f, r.height() * 0.08f, p);
        }
    }

    private static String shortShape(String s) {
        if ("circle".equals(s)) return "Circle";
        if ("squircle".equals(s)) return "Squircle";
        if ("rounded_square".equals(s)) return "Round";
        return "Square";
    }
}
