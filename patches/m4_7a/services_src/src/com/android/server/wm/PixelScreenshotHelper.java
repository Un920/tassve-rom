package com.android.server.wm;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.view.SurfaceControl;

/**
 * Reliable task-thumbnail screenshot helper for API 19 / software PixelFlinger.
 * - Latches repeated libagl FBO failures so SurfaceFlinger does not stall on every app switch.
 * - Validates thumbnails with luminance + variance check to reject black and blank OLED windows.
 * - Scales valid captures to the exact requested (width, height).
 * - Posts lock-free explicit broadcast to SystemUI when a fresh thumbnail arrives.
 */
public final class PixelScreenshotHelper {
    public static final String ACTION_TASK_THUMBNAIL_UPDATED =
            "com.tassve.ACTION_TASK_THUMBNAIL_UPDATED";
    public static final String EXTRA_TASK_ID = "task_id";

    private static final boolean IS_QEMU = detectQemu();
    private static volatile boolean sLayerShotFailed = false;

    private static boolean detectQemu() {
        try {
            Object val = Class.forName("android.os.SystemProperties")
                    .getMethod("get", String.class)
                    .invoke(null, "ro.kernel.qemu");
            return "1".equals(val);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isValidThumbnail(Bitmap bm) {
        if (bm == null || bm.isRecycled()) return false;
        int w = bm.getWidth();
        int h = bm.getHeight();
        if (w < 8 || h < 8) return false;

        int minLum = 255;
        int maxLum = 0;
        int brightCount = 0;
        for (int yi = 1; yi <= 5; yi++) {
            int y = (h * yi) / 6;
            for (int xi = 1; xi <= 5; xi++) {
                int x = (w * xi) / 6;
                int c = bm.getPixel(x, y);
                int r = Color.red(c);
                int g = Color.green(c);
                int b = Color.blue(c);
                int mx = Math.max(r, Math.max(g, b));
                int lum = (r * 3 + g * 6 + b) / 10;
                if (lum < minLum) minLum = lum;
                if (lum > maxLum) maxLum = lum;
                if (mx >= 32) brightCount++;
            }
        }
        if (maxLum < 24) return false;
        if ((maxLum - minLum) < 8 && brightCount == 0) return false;
        return true;
    }

    public static Bitmap screenshot(int width, int height, int minLayer, int maxLayer) {
        if (IS_QEMU && sLayerShotFailed) {
            return null;
        }
        Bitmap bm = SurfaceControl.screenshot(width, height, minLayer, maxLayer);
        if (bm == null) {
            // Avoid repeated glCheckFramebufferStatusOES errors / stalls on libagl (-gpu off).
            // Never permanently latch on real hardware where transient FLAG_SECURE/boot nulls occur.
            if (IS_QEMU) {
                sLayerShotFailed = true;
            }
            return null;
        }
        if (!isValidThumbnail(bm)) {
            bm.recycle();
            return null;
        }
        if (width > 0 && height > 0 && (bm.getWidth() != width || bm.getHeight() != height)) {
            Bitmap scaled = Bitmap.createScaledBitmap(bm, width, height, true);
            if (scaled != bm) {
                bm.recycle();
            }
            return scaled;
        }
        return bm;
    }

    public static void notifyThumbnailUpdated(Handler handler, final Context ctx, final int taskId) {
        if (handler == null || ctx == null || taskId < 0) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent i = new Intent(ACTION_TASK_THUMBNAIL_UPDATED);
                    i.setPackage("com.android.systemui");
                    i.putExtra(EXTRA_TASK_ID, taskId);
                    ctx.sendBroadcast(i);
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
