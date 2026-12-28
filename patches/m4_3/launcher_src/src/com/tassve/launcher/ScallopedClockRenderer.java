package com.tassve.launcher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Shared 1:1 Google Pixel Material You Scalloped Analog Clock renderer:
 *  - Soft 12-lobe rounded cloud silhouette (plump convex petals, never a spiky star)
 *  - Thick rounded pill hour & minute hands
 *  - Circular orbiting seconds dot
 *  - Compact date ("Wed 12") tucked cleanly inside the face
 */
final class ScallopedClockRenderer {
    private static final int SAMPLES = 144;
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("EEE d", Locale.US);

    private ScallopedClockRenderer() {}

    static void buildCloudPath(Path out, float cx, float cy, float outerR) {
        out.reset();
        // Using sqrt(0.5 + 0.5*cos(12*theta)) produces broad, pillowy rounded lobes
        // with gentle creases between them — exact Pixel scalloped cloud silhouette.
        float baseR = outerR * 0.885f;
        float amp = outerR * 0.115f;
        for (int i = 0; i <= SAMPLES; i++) {
            double th = (2.0 * Math.PI * i) / SAMPLES;
            double wave = 0.5 + 0.5 * Math.cos(12.0 * th);
            double lobe = Math.sqrt(wave);
            double r = baseR + amp * lobe;
            float x = cx + (float) (r * Math.cos(th));
            float y = cy + (float) (r * Math.sin(th));
            if (i == 0) out.moveTo(x, y);
            else out.lineTo(x, y);
        }
        out.close();
    }

    static void draw(Canvas canvas, Path path, Paint fillPaint, Paint strokePaint,
                     Paint textPaint, float cx, float cy, float outerR,
                     int faceColor, int accentColor, int inkColor, Calendar cal) {
        buildCloudPath(path, cx, cy, outerR);

        // Soft flat Material You tonal cloud surface
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(faceColor);
        canvas.drawPath(path, fillPaint);

        // Subtle glass rim (very soft, never harsh)
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Math.max(0.8f, outerR * 0.018f));
        strokePaint.setColor(0x2EFFFFFF);
        canvas.drawPath(path, strokePaint);

        // Compact date ("Wed 12") tucked cleanly inside the clock face
        String dateText = DATE_FMT.format(cal.getTime());
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(Math.max(7.2f, outerR * 0.22f));
        textPaint.setColor((inkColor & 0x00FFFFFF) | 0xDD000000);
        textPaint.clearShadowLayer();
        canvas.drawText(dateText, cx, cy + outerR * 0.43f, textPaint);

        int hour = cal.get(Calendar.HOUR);
        int minute = cal.get(Calendar.MINUTE);
        int second = cal.get(Calendar.SECOND);

        // Thick rounded pill hour hand (accent color)
        double hAng = Math.toRadians(((hour % 12) + minute / 60.0) * 30.0 - 90.0);
        float hLen = outerR * 0.46f;
        float hTail = -outerR * 0.04f;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeWidth(Math.max(4.2f, outerR * 0.165f));
        strokePaint.setColor(accentColor);
        canvas.drawLine(
                cx + (float) Math.cos(hAng) * hTail,
                cy + (float) Math.sin(hAng) * hTail,
                cx + (float) Math.cos(hAng) * hLen,
                cy + (float) Math.sin(hAng) * hLen,
                strokePaint);

        // Thick rounded pill minute hand (crisp primary ink)
        double mAng = Math.toRadians((minute + second / 60.0) * 6.0 - 90.0);
        float mLen = outerR * 0.66f;
        float mTail = -outerR * 0.04f;
        strokePaint.setStrokeWidth(Math.max(3.2f, outerR * 0.118f));
        strokePaint.setColor(inkColor);
        canvas.drawLine(
                cx + (float) Math.cos(mAng) * mTail,
                cy + (float) Math.sin(mAng) * mTail,
                cx + (float) Math.cos(mAng) * mLen,
                cy + (float) Math.sin(mAng) * mLen,
                strokePaint);

        // Circular orbiting seconds dot
        double sAng = Math.toRadians(second * 6.0 - 90.0);
        float sOrbit = outerR * 0.72f;
        float sx = cx + (float) Math.cos(sAng) * sOrbit;
        float sy = cy + (float) Math.sin(sAng) * sOrbit;
        fillPaint.setColor(accentColor);
        canvas.drawCircle(sx, sy, Math.max(2.0f, outerR * 0.068f), fillPaint);

        // Center pivot dot
        fillPaint.setColor(inkColor);
        canvas.drawCircle(cx, cy, Math.max(1.8f, outerR * 0.052f), fillPaint);
    }
}
