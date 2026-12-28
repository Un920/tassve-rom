package com.android.server.wm;

import android.view.animation.Interpolator;

/**
 * Lightweight API-19 backport of Material 3 PathInterpolator / cubic-bezier curves
 * using a precomputed 256-sample LUT (zero per-frame allocations on ARMv6).
 */
public final class PixelPathInterpolator implements Interpolator {
    private static final int LUT_SIZE = 256;

    private static PixelPathInterpolator sEmphasized;
    private static PixelPathInterpolator sEmphasizedDecel;
    private static PixelPathInterpolator sEmphasizedAccel;
    private static PixelPathInterpolator sStandard;

    private final float[] mLut;

    private PixelPathInterpolator(float[] lut) {
        mLut = lut;
    }

    /** M3 Emphasized: M 0,0 C 0.05,0 0.133333,0.06 0.166666,0.4 C 0.208333,0.82 0.25,1 1,1 */
    public static PixelPathInterpolator emphasized() {
        if (sEmphasized == null) {
            sEmphasized = new PixelPathInterpolator(buildTwoSegmentLut(
                    0.05f, 0.0f, 0.133333f, 0.06f, 0.166666f, 0.4f,
                    0.208333f, 0.82f, 0.25f, 1.0f));
        }
        return sEmphasized;
    }

    /** M3 Emphasized Decelerate (enter): cubic-bezier(0.05, 0.7, 0.1, 1.0) */
    public static PixelPathInterpolator emphasizedDecel() {
        if (sEmphasizedDecel == null) {
            sEmphasizedDecel = new PixelPathInterpolator(buildCubicLut(0.05f, 0.7f, 0.1f, 1.0f));
        }
        return sEmphasizedDecel;
    }

    /** M3 Emphasized Accelerate (exit): cubic-bezier(0.3, 0.0, 0.8, 0.15) */
    public static PixelPathInterpolator emphasizedAccel() {
        if (sEmphasizedAccel == null) {
            sEmphasizedAccel = new PixelPathInterpolator(buildCubicLut(0.3f, 0.0f, 0.8f, 0.15f));
        }
        return sEmphasizedAccel;
    }

    /** M3 Standard: cubic-bezier(0.2, 0.0, 0.0, 1.0) */
    public static PixelPathInterpolator standard() {
        if (sStandard == null) {
            sStandard = new PixelPathInterpolator(buildCubicLut(0.2f, 0.0f, 0.0f, 1.0f));
        }
        return sStandard;
    }

    private static float cubic(float p0, float p1, float p2, float p3, float u) {
        float m = 1f - u;
        return m * m * m * p0 + 3f * m * m * u * p1 + 3f * m * u * u * p2 + u * u * u * p3;
    }

    private static float[] buildCubicLut(float x1, float y1, float x2, float y2) {
        float[] xs = new float[513];
        float[] ys = new float[513];
        for (int i = 0; i <= 512; i++) {
            float u = i / 512f;
            xs[i] = cubic(0f, x1, x2, 1f, u);
            ys[i] = cubic(0f, y1, y2, 1f, u);
        }
        return resample(xs, ys);
    }

    private static float[] buildTwoSegmentLut(
            float x1, float y1, float x2, float y2, float xm, float ym,
            float x3, float y3, float x4, float y4) {
        float[] xs = new float[513];
        float[] ys = new float[513];
        for (int i = 0; i <= 256; i++) {
            float u = i / 256f;
            xs[i] = cubic(0f, x1, x2, xm, u);
            ys[i] = cubic(0f, y1, y2, ym, u);
        }
        for (int i = 1; i <= 256; i++) {
            float u = i / 256f;
            xs[256 + i] = cubic(xm, x3, x4, 1f, u);
            ys[256 + i] = cubic(ym, y3, y4, 1f, u);
        }
        return resample(xs, ys);
    }

    private static float[] resample(float[] xs, float[] ys) {
        float[] lut = new float[LUT_SIZE + 1];
        int j = 0;
        for (int i = 0; i <= LUT_SIZE; i++) {
            float t = i / (float) LUT_SIZE;
            while (j < xs.length - 2 && xs[j + 1] < t) j++;
            float span = xs[j + 1] - xs[j];
            float f = span > 1e-6f ? (t - xs[j]) / span : 0f;
            lut[i] = ys[j] + (ys[j + 1] - ys[j]) * f;
        }
        lut[0] = 0f;
        lut[LUT_SIZE] = 1f;
        return lut;
    }

    @Override
    public float getInterpolation(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float pos = t * LUT_SIZE;
        int idx = (int) pos;
        if (idx >= LUT_SIZE) return 1f;
        float frac = pos - idx;
        return mLut[idx] + (mLut[idx + 1] - mLut[idx]) * frac;
    }
}
