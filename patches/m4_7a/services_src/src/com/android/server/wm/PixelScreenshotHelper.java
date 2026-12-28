package com.android.server.wm;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.SurfaceControl;

/**
 * Reliable task-thumbnail screenshot helper for API 19 / software PixelFlinger.
 * Falls back cleanly when libagl returns null OR an all-black unrendered FBO bitmap
 * on sub-native / layer-filtered SurfaceControl.screenshot() captures.
 */
public final class PixelScreenshotHelper {
    private static boolean isBlank(Bitmap bm) {
        if (bm == null || bm.isRecycled()) return true;
        int w = bm.getWidth();
        int h = bm.getHeight();
        if (w < 8 || h < 8) return true;
        for (int yi = 1; yi <= 5; yi++) {
            int y = (h * yi) / 6;
            for (int xi = 1; xi <= 5; xi++) {
                int x = (w * xi) / 6;
                int c = bm.getPixel(x, y);
                int r = Color.red(c);
                int g = Color.green(c);
                int b = Color.blue(c);
                if (r >= 16 || g >= 16 || b >= 16) {
                    return false;
                }
            }
        }
        return true;
    }

    public static Bitmap screenshot(int width, int height, int minLayer, int maxLayer) {
        Bitmap bm = SurfaceControl.screenshot(width, height, minLayer, maxLayer);
        if (bm != null && !isBlank(bm)) {
            return bm;
        }
        if (bm != null) {
            bm.recycle();
            bm = null;
        }

        int fw = Math.max(width, 240);
        int fh = Math.max(height, 320);
        if (width > height) {
            int tmp = fw;
            fw = fh;
            fh = tmp;
        }
        bm = SurfaceControl.screenshot(fw, fh, minLayer, maxLayer);
        if (bm != null && isBlank(bm)) {
            bm.recycle();
            bm = null;
        }

        if (bm == null) {
            // Exact same full-composite native call used by screencap
            bm = SurfaceControl.screenshot(0, 0);
            if (bm != null && isBlank(bm)) {
                bm.recycle();
                bm = null;
            }
        }
        if (bm == null) {
            return null;
        }

        int targetW = width > 0 ? Math.max(width, Math.min(180, bm.getWidth())) : bm.getWidth();
        int targetH = height > 0 ? Math.max(height, Math.min(240, bm.getHeight())) : bm.getHeight();
        if (width > height && targetW < targetH) {
            int tmp = targetW;
            targetW = targetH;
            targetH = tmp;
        }
        if (bm.getWidth() != targetW || bm.getHeight() != targetH) {
            Bitmap scaled = Bitmap.createScaledBitmap(bm, targetW, targetH, true);
            if (scaled != bm) {
                bm.recycle();
            }
            return scaled;
        }
        return bm;
    }
}
