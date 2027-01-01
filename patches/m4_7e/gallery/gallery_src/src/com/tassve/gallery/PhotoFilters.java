package com.tassve.gallery;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * Pure ColorMatrix + Canvas photo filter & adjust pipeline (zero heavy libs).
 * Includes 13 curated Pixel-style presets + fast auto-enhance + vignette.
 */
final class PhotoFilters {
    static final String[] NAMES = {
            "Original", "Vivid", "Playa", "Honey", "Isla", "Desert",
            "Clay", "Palma", "Modena", "Metro", "West", "Ollie", "Onyx"
    };

    static ColorMatrix filterMatrix(int idx) {
        ColorMatrix m = new ColorMatrix();
        switch (idx) {
            case 1: // Vivid
                m.setSaturation(1.38f);
                m.postConcat(scaleContrast(1.14f, 4f));
                break;
            case 2: // Playa (warm coastal fade)
                m.setSaturation(1.12f);
                m.postConcat(tint(1.06f, 1.02f, 0.94f, 8f, 4f, 6f));
                break;
            case 3: // Honey (golden amber)
                m.setSaturation(1.18f);
                m.postConcat(tint(1.12f, 1.04f, 0.84f, 10f, 4f, -6f));
                break;
            case 4: // Isla (cool teal highlights)
                m.setSaturation(1.08f);
                m.postConcat(tint(0.92f, 1.06f, 1.08f, -4f, 6f, 10f));
                break;
            case 5: // Desert (warm dry contrast)
                m.setSaturation(0.86f);
                m.postConcat(scaleContrast(1.12f, 2f));
                m.postConcat(tint(1.10f, 0.98f, 0.86f, 6f, 2f, -4f));
                break;
            case 6: // Clay (soft terracotta mute)
                m.setSaturation(0.76f);
                m.postConcat(tint(1.08f, 0.96f, 0.92f, 8f, 2f, 2f));
                break;
            case 7: // Palma (lush green pop)
                m.setSaturation(1.22f);
                m.postConcat(tint(0.96f, 1.08f, 0.94f, -2f, 6f, -2f));
                break;
            case 8: // Modena (cinematic rich)
                m.setSaturation(0.82f);
                m.postConcat(scaleContrast(1.24f, -6f));
                m.postConcat(tint(1.02f, 1.0f, 1.06f, 2f, 0f, 6f));
                break;
            case 9: // Metro (cool urban desaturated)
                m.setSaturation(0.62f);
                m.postConcat(scaleContrast(1.16f, -2f));
                m.postConcat(tint(0.94f, 0.98f, 1.08f, -2f, 2f, 8f));
                break;
            case 10: // West (warm vintage film)
                m.setSaturation(0.92f);
                m.postConcat(scaleContrast(1.06f, 10f));
                m.postConcat(tint(1.10f, 1.02f, 0.88f, 8f, 4f, 10f));
                break;
            case 11: // Ollie (crisp matte cool)
                m.setSaturation(0.90f);
                m.postConcat(scaleContrast(0.94f, 12f));
                m.postConcat(tint(0.96f, 1.0f, 1.06f, 4f, 4f, 8f));
                break;
            case 12: // Onyx (high-contrast B&W)
                m.setSaturation(0f);
                m.postConcat(scaleContrast(1.26f, -4f));
                break;
            default:
                break;
        }
        return m;
    }

    static ColorMatrix buildCombined(int filterIdx, boolean autoEnhance,
                                     int brightness, int contrast, int saturation, int warmth) {
        ColorMatrix m = new ColorMatrix();
        if (autoEnhance) {
            m.postConcat(scaleContrast(1.14f, 5f));
            ColorMatrix sat = new ColorMatrix();
            sat.setSaturation(1.18f);
            m.postConcat(sat);
        }
        if (filterIdx > 0) {
            m.postConcat(filterMatrix(filterIdx));
        }
        if (brightness != 0) {
            float off = brightness * 1.4f;
            m.postConcat(new ColorMatrix(new float[]{
                    1, 0, 0, 0, off,
                    0, 1, 0, 0, off,
                    0, 0, 1, 0, off,
                    0, 0, 0, 1, 0
            }));
        }
        if (contrast != 0) {
            float c = 1f + (contrast / 100f) * 0.7f;
            m.postConcat(scaleContrast(c, 0f));
        }
        if (saturation != 0) {
            ColorMatrix sat = new ColorMatrix();
            sat.setSaturation(Math.max(0f, 1f + (saturation / 100f)));
            m.postConcat(sat);
        }
        if (warmth != 0) {
            float w = warmth / 100f;
            m.postConcat(tint(1f + w * 0.16f, 1f + w * 0.03f, 1f - w * 0.16f,
                    w * 10f, 0f, -w * 10f));
        }
        return m;
    }

    private static ColorMatrix scaleContrast(float c, float shift) {
        float t = (1f - c) * 128f + shift;
        return new ColorMatrix(new float[]{
                c, 0, 0, 0, t,
                0, c, 0, 0, t,
                0, 0, c, 0, t,
                0, 0, 0, 1, 0
        });
    }

    private static ColorMatrix tint(float sr, float sg, float sb, float or, float og, float ob) {
        return new ColorMatrix(new float[]{
                sr, 0, 0, 0, or,
                0, sg, 0, 0, og,
                0, 0, sb, 0, ob,
                0, 0, 0, 1, 0
        });
    }

    static void drawVignette(Canvas c, float left, float top, float right, float bottom, int amount) {
        if (amount <= 0) return;
        float cx = (left + right) * 0.5f;
        float cy = (top + bottom) * 0.5f;
        float w = Math.max(1f, right - left);
        float h = Math.max(1f, bottom - top);
        float rad = (float) Math.hypot(w * 0.5f, h * 0.5f);
        int alpha = Math.min(200, Math.round(amount * 1.8f));
        RadialGradient rg = new RadialGradient(cx, cy, rad,
                new int[]{0x00000000, 0x00000000, (alpha << 24)},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(rg);
        c.drawRect(left, top, right, bottom, p);
    }

    static Bitmap renderFilteredThumb(Bitmap src, int filterIdx) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.RGB_565);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(filterMatrix(filterIdx)));
        c.drawBitmap(src, 0, 0, p);
        return out;
    }
}
