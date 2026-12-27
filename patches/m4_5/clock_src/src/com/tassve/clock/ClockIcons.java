package com.tassve.clock;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Tiny crisp Material-Symbols-style vector Drawables (zero PNG bloat, live tintable).
 */
final class ClockIcons {
    static final int ICON_ALARM = 0;
    static final int ICON_TIMER = 1;
    static final int ICON_STOPWATCH = 2;

    static Drawable tabIcon(final int kind, final int color) {
        return new Drawable() {
            private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                mStroke.setStyle(Paint.Style.STROKE);
                mStroke.setStrokeCap(Paint.Cap.ROUND);
                mStroke.setStrokeJoin(Paint.Join.ROUND);
                mStroke.setColor(color);
                mFill.setStyle(Paint.Style.FILL);
                mFill.setColor(color);
            }

            @Override
            public void draw(Canvas c) {
                Rect r = getBounds();
                float s = Math.min(r.width(), r.height());
                float cx = r.exactCenterX();
                float cy = r.exactCenterY();
                float rad = s * 0.34f;
                mStroke.setStrokeWidth(Math.max(1.4f, s * 0.11f));

                if (kind == ICON_ALARM) {
                    c.drawCircle(cx, cy + s * 0.04f, rad, mStroke);
                    // Hands
                    c.drawLine(cx, cy + s * 0.04f, cx, cy - rad * 0.45f, mStroke);
                    c.drawLine(cx, cy + s * 0.04f, cx + rad * 0.45f, cy + s * 0.12f, mStroke);
                    // Top bells
                    c.drawLine(cx - rad * 0.95f, cy - rad * 0.65f, cx - rad * 0.50f, cy - rad * 1.0f, mStroke);
                    c.drawLine(cx + rad * 0.95f, cy - rad * 0.65f, cx + rad * 0.50f, cy - rad * 1.0f, mStroke);
                } else if (kind == ICON_TIMER) {
                    float top = cy - rad * 1.05f;
                    float bot = cy + rad * 1.05f;
                    float hw = rad * 0.72f;
                    Path p = new Path();
                    p.moveTo(cx - hw, top);
                    p.lineTo(cx + hw, top);
                    p.lineTo(cx, cy);
                    p.lineTo(cx + hw, bot);
                    p.lineTo(cx - hw, bot);
                    p.lineTo(cx, cy);
                    p.close();
                    c.drawPath(p, mStroke);
                } else {
                    c.drawCircle(cx, cy + s * 0.06f, rad, mStroke);
                    c.drawLine(cx - rad * 0.36f, cy - rad * 0.98f, cx + rad * 0.36f, cy - rad * 0.98f, mStroke);
                    c.drawLine(cx, cy + s * 0.06f, cx + rad * 0.42f, cy - rad * 0.32f, mStroke);
                    c.drawLine(cx + rad * 0.65f, cy - rad * 0.62f, cx + rad * 0.90f, cy - rad * 0.85f, mStroke);
                }
            }

            @Override
            public void setAlpha(int alpha) {
                mStroke.setAlpha(alpha);
                mFill.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
                mStroke.setColorFilter(cf);
                mFill.setColorFilter(cf);
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Compact rounded pill switch drawn cleanly without Holo assets. */
    static void drawSwitch(Canvas c, RectF box, boolean on, int accent, int accentOn) {
        float r = box.height() / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (on) {
            p.setColor(accent);
            c.drawRoundRect(box, r, r, p);
            float tr = r * 0.70f;
            p.setColor(accentOn);
            c.drawCircle(box.right - r, box.centerY(), tr, p);
        } else {
            p.setColor(0xFF2B2933);
            c.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f);
            p.setColor(0xFF6E697A);
            c.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.FILL);
            float tr = r * 0.56f;
            p.setColor(0xFF938F99);
            c.drawCircle(box.left + r, box.centerY(), tr, p);
        }
    }
}
