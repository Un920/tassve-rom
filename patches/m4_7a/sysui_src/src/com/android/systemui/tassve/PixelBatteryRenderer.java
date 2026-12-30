package com.android.systemui.tassve;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Samsung One UI 8 / 9 inspired horizontal pill battery indicator:
 *  - Pure stadium/capsule silhouette (cornerRadius = h / 2, no protruding nub)
 *  - Left-to-right progress fill: white (normal), emerald green #34C759 (charging),
 *    coral red #FF5E57 (low <= 15%)
 *  - Bold centered percentage number rendered with dual-pass clipRect ink contrast
 *    (dark #121212 over bright fill, crisp #FFFFFF over translucent track) so digits
 *    stay razor-legible at every charge percentage including 50%.
 */
public final class PixelBatteryRenderer {
    private static final Paint sTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sTextDark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sTextLight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF sPillRect = new RectF();
    private static final RectF sFillRect = new RectF();
    private static final Path sClipPath = new Path();
    private static final Paint.FontMetrics sFm = new Paint.FontMetrics();
    private static boolean sShowPct = true;
    private static boolean sShowPctInit = false;

    public static void refreshShowPct(android.content.Context ctx) {
        if (ctx == null) return;
        try {
            sShowPct = android.provider.Settings.System.getInt(
                    ctx.getContentResolver(), "tassve_show_battery_pct", 1) != 0;
            sShowPctInit = true;
        } catch (Throwable ignored) {}
    }

    static {
        sTrackPaint.setStyle(Paint.Style.FILL);
        sFillPaint.setStyle(Paint.Style.FILL);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        sTextDark.setTypeface(bold);
        sTextDark.setTextAlign(Paint.Align.CENTER);
        sTextDark.setColor(0xFF121212);

        sTextLight.setTypeface(bold);
        sTextLight.setTextAlign(Paint.Align.CENTER);
        sTextLight.setColor(0xFFFFFFFF);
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
        if (availW < 10f || availH < 6f) return;

        // Clean One UI 8/9 horizontal pill proportions (~1.85:1 width:height), vertically centered
        float pillH = Math.min(availH * 0.90f, Math.max(8f, availH - 1f));
        float pillW = Math.min(availW, Math.max(pillH * 1.65f, pillH * 1.92f));
        float left = padLeft + (availW - pillW) * 0.5f;
        float top = padTop + (availH - pillH) * 0.5f;
        float right = left + pillW;
        float bottom = top + pillH;
        float radius = pillH * 0.5f;

        sPillRect.set(left, top, right, bottom);

        int trackColor = low ? 0x55FF5E57 : (charging ? 0x4D34C759 : 0x5CFFFFFF);
        int fillColor = low ? 0xFFFF5E57 : (charging ? 0xFF34C759 : 0xFFFFFFFF);
        sTrackPaint.setColor(trackColor);
        sFillPaint.setColor(fillColor);

        // 1. Translucent horizontal capsule track
        canvas.drawRoundRect(sPillRect, radius, radius, sTrackPaint);

        // 2. Left-to-right progress fill clipped cleanly inside pill
        float fillFrac = pct / 100f;
        float fillRight = left + pillW * fillFrac;
        if (pct > 0) {
            canvas.save();
            sClipPath.reset();
            sClipPath.addRoundRect(sPillRect, radius, radius, Path.Direction.CW);
            canvas.clipPath(sClipPath);
            sFillRect.set(left, top, fillRight, bottom);
            canvas.drawRect(sFillRect, sFillPaint);
            canvas.restore();
        }

        // 3. Centered bold percentage with dual-pass contrast clipping (respects tassve_show_battery_pct)
        if (!sShowPctInit) refreshShowPct(view.getContext());
        if (!sShowPct) return;
        String label = String.valueOf(pct);
        float textSize = Math.max(6.8f, pillH * (pct >= 100 ? 0.66f : 0.76f));
        sTextDark.setTextSize(textSize);
        sTextLight.setTextSize(textSize);
        sTextLight.getFontMetrics(sFm);
        float cx = (left + right) * 0.5f;
        float baseline = (top + bottom) * 0.5f - (sFm.ascent + sFm.descent) * 0.5f;

        // Pass A: white text over unfilled right region
        if (fillRight < right) {
            canvas.save();
            canvas.clipRect(Math.max(left, fillRight), top - 1f, right + 1f, bottom + 1f);
            canvas.drawText(label, cx, baseline, sTextLight);
            canvas.restore();
        }

        // Pass B: dark text over bright filled left region
        if (fillRight > left) {
            canvas.save();
            canvas.clipRect(left - 1f, top - 1f, Math.min(right, fillRight), bottom + 1f);
            canvas.drawText(label, cx, baseline, sTextDark);
            canvas.restore();
        }
    }
}
