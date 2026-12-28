package com.android.systemui.tassve;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.View;

/**
 * Replaces KitKat's chunky procedural BatteryMeterView drawing with a sleek modern
 * Google Pixel vertical pill battery glyph (rounded cap, rounded capsule body, crisp
 * level fill, and clean charging bolt cutout).
 */
public final class PixelBatteryRenderer {
    private static final Paint sBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sCapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sBoltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sClearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF sBodyRect = new RectF();
    private static final RectF sCapRect = new RectF();
    private static final RectF sFillRect = new RectF();
    private static final Path sClipPath = new Path();
    private static final Path sBoltPath = new Path();

    static {
        sBgPaint.setStyle(Paint.Style.FILL);
        sFillPaint.setStyle(Paint.Style.FILL);
        sCapPaint.setStyle(Paint.Style.FILL);
        sBoltPaint.setStyle(Paint.Style.FILL);
        sBoltPaint.setColor(0xFFFFFFFF);
        sClearPaint.setStyle(Paint.Style.FILL);
        sClearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
    }

    public static void draw(View view, Canvas canvas, int level, boolean plugged, int status) {
        if (view == null || canvas == null) return;
        int vw = view.getWidth();
        int vh = view.getHeight();
        if (vw <= 0 || vh <= 0) return;

        int pct = level < 0 ? 50 : (level > 100 ? 100 : level);
        boolean charging = plugged || status == 2; // BatteryManager.BATTERY_STATUS_CHARGING == 2
        boolean low = (pct <= 15 && !charging);

        int padLeft = view.getPaddingLeft();
        int padTop = view.getPaddingTop();
        int padRight = view.getPaddingRight();
        int padBottom = view.getPaddingBottom();

        float availW = vw - padLeft - padRight;
        float availH = vh - padTop - padBottom;
        if (availW < 4f || availH < 6f) return;

        // Keep sleek Pixel portrait aspect ratio (~0.58 width:height) centered inside view
        float battH = Math.min(availH * 0.88f, Math.max(10f, availH - 2f));
        float battW = Math.min(availW, Math.max(6f, battH * 0.60f));
        float left = padLeft + (availW - battW) * 0.5f;
        float top = padTop + (availH - battH) * 0.5f;
        float bottom = top + battH;
        float right = left + battW;

        float capH = Math.max(1.2f, battH * 0.11f);
        float capW = battW * 0.46f;
        float capLeft = left + (battW - capW) * 0.5f;
        float capGap = Math.max(0.6f, battH * 0.04f);

        float bodyTop = top + capH + capGap;
        float bodyH = bottom - bodyTop;
        float cornerR = Math.max(1.5f, battW * 0.25f);

        sCapRect.set(capLeft, top, capLeft + capW, top + capH + 0.3f);
        sBodyRect.set(left, bodyTop, right, bottom);

        int activeColor = low ? 0xFFF2B8B5 : 0xFFFFFFFF;
        int trackColor = low ? 0x55F2B8B5 : 0x66FFFFFF;
        int capColor = (pct >= 98) ? activeColor : 0x88FFFFFF;

        sCapPaint.setColor(capColor);
        sBgPaint.setColor(trackColor);
        sFillPaint.setColor(activeColor);

        // Save layer only when charging so bolt cuts cleanly transparent against any wallpaper!
        int layer = -1;
        if (charging) {
            layer = canvas.saveLayer(left - 1f, top - 1f, right + 1f, bottom + 1f, null, Canvas.ALL_SAVE_FLAG);
        }

        // Terminal cap
        canvas.drawRoundRect(sCapRect, capH * 0.45f, capH * 0.45f, sCapPaint);

        // Capsule background track
        canvas.drawRoundRect(sBodyRect, cornerR, cornerR, sBgPaint);

        // Active fill clipped cleanly inside the rounded pill body
        if (pct > 0) {
            float fillFrac = pct / 100f;
            float fillH = Math.max(1.5f, bodyH * fillFrac);
            float fillTop = bottom - fillH;

            canvas.save();
            sClipPath.reset();
            sClipPath.addRoundRect(sBodyRect, cornerR, cornerR, Path.Direction.CW);
            canvas.clipPath(sClipPath);
            sFillRect.set(left, fillTop, right, bottom);
            canvas.drawRect(sFillRect, sFillPaint);
            canvas.restore();
        }

        // Crisp centered Material lightning bolt cutout when charging
        if (charging) {
            float cx = (left + right) * 0.5f;
            float cy = (bodyTop + bottom) * 0.5f;
            float bw = battW * 0.52f;
            float bh = bodyH * 0.64f;
            sBoltPath.reset();
            sBoltPath.moveTo(cx + bw * 0.14f, cy - bh * 0.50f);
            sBoltPath.lineTo(cx - bw * 0.48f, cy + bh * 0.08f);
            sBoltPath.lineTo(cx - bw * 0.02f, cy + bh * 0.08f);
            sBoltPath.lineTo(cx - bw * 0.14f, cy + bh * 0.50f);
            sBoltPath.lineTo(cx + bw * 0.48f, cy - bh * 0.08f);
            sBoltPath.lineTo(cx + bw * 0.02f, cy - bh * 0.08f);
            sBoltPath.close();

            // Cut bolt hole cleanly so the transparent status bar wallpaper shines through!
            canvas.drawPath(sBoltPath, sClearPaint);
            if (layer >= 0) canvas.restoreToCount(layer);
        }
    }
}
