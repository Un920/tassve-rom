package com.android.internal.policy.impl.tassve;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.provider.Settings;
import android.view.animation.Interpolator;
import android.widget.TextView;
import java.io.File;

/**
 * Shared Material 3 motion curves, Google Sans Flex loader, live animation scale,
 * and dynamic TassVE accent color helpers for PixelPowerMenu (API 19).
 */
public final class PixelPowerMotion {
    private static final int LUT_SIZE = 256;
    private static Interpolator sEmphDecel;
    private static Interpolator sEmphAccel;
    private static Typeface sRegular;
    private static Typeface sMedium;
    private static Typeface sBold;

    private PixelPowerMotion() {}

    public static Interpolator emphasizedDecel() {
        if (sEmphDecel == null) {
            sEmphDecel = makeCubic(0.05f, 0.7f, 0.1f, 1.0f);
        }
        return sEmphDecel;
    }

    public static Interpolator emphasizedAccel() {
        if (sEmphAccel == null) {
            sEmphAccel = makeCubic(0.3f, 0.0f, 0.8f, 0.15f);
        }
        return sEmphAccel;
    }

    private static float cubic(float p0, float p1, float p2, float p3, float u) {
        float m = 1f - u;
        return m * m * m * p0 + 3f * m * m * u * p1 + 3f * m * u * u * p2 + u * u * u * p3;
    }

    private static Interpolator makeCubic(float x1, float y1, float x2, float y2) {
        final int samples = 512;
        float[] xs = new float[samples + 1];
        float[] ys = new float[samples + 1];
        for (int i = 0; i <= samples; i++) {
            float u = i / (float) samples;
            xs[i] = cubic(0f, x1, x2, 1f, u);
            ys[i] = cubic(0f, y1, y2, 1f, u);
        }
        final float[] lut = new float[LUT_SIZE + 1];
        int j = 0;
        for (int i = 0; i <= LUT_SIZE; i++) {
            float t = i / (float) LUT_SIZE;
            while (j < samples - 1 && xs[j + 1] < t) j++;
            float span = xs[j + 1] - xs[j];
            float f = span > 1e-6f ? (t - xs[j]) / span : 0f;
            lut[i] = ys[j] + (ys[j + 1] - ys[j]) * f;
        }
        lut[0] = 0f;
        lut[LUT_SIZE] = 1f;
        return new Interpolator() {
            @Override
            public float getInterpolation(float t) {
                if (t <= 0f) return 0f;
                if (t >= 1f) return 1f;
                float pos = t * LUT_SIZE;
                int idx = (int) pos;
                if (idx >= LUT_SIZE) return 1f;
                float frac = pos - idx;
                return lut[idx] + (lut[idx + 1] - lut[idx]) * frac;
            }
        };
    }

    public static float animScale(Context ctx) {
        try {
            float s = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            if (s < 0f) return 0f;
            if (s > 5f) return 5f;
            return s;
        } catch (Throwable ignored) {
            return 1.0f;
        }
    }

    public static long scaledMs(Context ctx, long baseMs) {
        float s = animScale(ctx);
        if (s <= 0.001f) return 0L;
        return Math.max(16L, Math.round(baseMs * s));
    }

    public static int readAccent(Context ctx) {
        return readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
    }

    public static int readAccentOn(Context ctx) {
        return readColor(ctx, "tassve_accent_on_color", 0xFF381E72);
    }

    private static int readColor(Context ctx, String key, int fallback) {
        try {
            String raw = Settings.System.getString(ctx.getContentResolver(), key);
            if (raw != null) {
                String trimmed = raw.trim();
                if (trimmed.length() > 0) return Color.parseColor(trimmed);
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    public static Typeface regular() {
        if (sRegular == null) sRegular = loadFont("/system/fonts/Roboto-Regular.ttf", Typeface.NORMAL);
        return sRegular;
    }

    public static Typeface medium() {
        if (sMedium == null) sMedium = loadFont("/system/fonts/Roboto-Medium.ttf", Typeface.NORMAL);
        return sMedium;
    }

    public static Typeface bold() {
        if (sBold == null) sBold = loadFont("/system/fonts/Roboto-Bold.ttf", Typeface.BOLD);
        return sBold;
    }

    private static Typeface loadFont(String path, int style) {
        try {
            File f = new File(path);
            if (f.exists() && f.length() > 10000L) {
                return Typeface.createFromFile(f);
            }
        } catch (Throwable ignored) {}
        return Typeface.create("sans-serif", style);
    }

    public static void applyRegular(TextView tv) {
        tv.setTypeface(regular());
        tv.setIncludeFontPadding(false);
    }

    public static void applyMedium(TextView tv) {
        tv.setTypeface(medium());
        tv.setIncludeFontPadding(false);
    }

    public static void applyBold(TextView tv) {
        tv.setTypeface(bold());
        tv.setIncludeFontPadding(false);
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    public static int mixColor(int a, int b, float t) {
        if (t <= 0f) return a;
        if (t >= 1f) return b;
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        return (Math.round(aa + (ba - aa) * t) << 24)
                | (Math.round(ar + (br - ar) * t) << 16)
                | (Math.round(ag + (bg - ag) * t) << 8)
                | Math.round(ab + (bb - ab) * t);
    }
}
