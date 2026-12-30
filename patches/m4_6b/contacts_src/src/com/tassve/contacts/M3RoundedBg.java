package com.tassve.contacts;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Pure-Canvas M3 rounded rectangle drawable (zero black-corner dirty-rect
 * artifacts under KitKat API 19 software rendering).
 */
final class M3RoundedBg extends Drawable {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mPath = new Path();
    private float[] mRadii;
    private int mFill;
    private int mStrokeColor;
    private float mStrokeWidth;

    M3RoundedBg(int fill, float tl, float tr, float br, float bl) {
        mFill = fill;
        mRadii = new float[] { tl, tl, tr, tr, br, br, bl, bl };
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(fill);
        mStroke.setStyle(Paint.Style.STROKE);
    }

    M3RoundedBg(int fill, float r) {
        this(fill, r, r, r, r);
    }

    void setFill(int fill) {
        mFill = fill;
        mPaint.setColor(fill);
        invalidateSelf();
    }

    void setStroke(int color, float width) {
        mStrokeColor = color;
        mStrokeWidth = width;
        mStroke.setColor(color);
        mStroke.setStrokeWidth(width);
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float half = mStrokeWidth * 0.5f;
        mRect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
        mPath.reset();
        mPath.addRoundRect(mRect, mRadii, Path.Direction.CW);
        if (Color.alpha(mFill) > 0) canvas.drawPath(mPath, mPaint);
        if (mStrokeWidth > 0f && Color.alpha(mStrokeColor) > 0) canvas.drawPath(mPath, mStroke);
    }

    @Override public void setAlpha(int alpha) { mPaint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) { mPaint.setColorFilter(cf); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
