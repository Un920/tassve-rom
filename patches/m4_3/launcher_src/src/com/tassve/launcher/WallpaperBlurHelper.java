package com.tassve.launcher;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;

/**
 * Zero runtime blur overhead: samples the live wallpaper down to ~60x80 px
 * (~19 KB RAM), runs a fast 2-pass box blur in < 5 ms, pre-composites the dark
 * frosted scrim, and caches the single bitmap for instant AppDrawerSheet drawing.
 */
final class WallpaperBlurHelper {
    private static final String TAG = "TassveBlur";
    private static final int BLUR_W = 60;
    private static final int BLUR_H = 80;
    private static final int RADIUS = 3;

    private final Context mContext;
    private Bitmap mCachedBlur;
    private boolean mDirty = true;
    private int mTintPercent = 0;

    WallpaperBlurHelper(Context context) {
        mContext = context.getApplicationContext();
    }

    void setTintPercent(int tintPct) {
        int clamped = Math.max(0, Math.min(80, tintPct));
        if (clamped != mTintPercent) {
            mTintPercent = clamped;
            mDirty = true;
        }
    }

    void invalidate() {
        mDirty = true;
    }

    Bitmap getBlurredWallpaper() {
        if (!mDirty && mCachedBlur != null && !mCachedBlur.isRecycled()) {
            return mCachedBlur;
        }
        mDirty = false;
        long t0 = SystemClock.uptimeMillis();
        Bitmap next = buildBlurred();
        if (next != null) {
            if (mCachedBlur != null && !mCachedBlur.isRecycled()) {
                mCachedBlur.recycle();
            }
            mCachedBlur = next;
            Log.d(TAG, "blurred " + BLUR_W + "x" + BLUR_H + " in " + (SystemClock.uptimeMillis() - t0) + " ms");
        }
        return mCachedBlur;
    }

    private Bitmap buildBlurred() {
        try {
            WallpaperManager wm = WallpaperManager.getInstance(mContext);
            Drawable d = wm.getDrawable();
            if (d == null) return null;

            Bitmap small = Bitmap.createBitmap(BLUR_W, BLUR_H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            if (d instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) d).getBitmap();
                if (src != null && !src.isRecycled()) {
                    // Center-crop src to portrait 3:4 aspect
                    int sw = src.getWidth();
                    int sh = src.getHeight();
                    float targetAspect = (float) BLUR_W / BLUR_H;
                    float srcAspect = (float) sw / sh;
                    Rect srcRect;
                    if (srcAspect > targetAspect) {
                        int cw = Math.round(sh * targetAspect);
                        int x0 = (sw - cw) / 2;
                        srcRect = new Rect(x0, 0, x0 + cw, sh);
                    } else {
                        int ch = Math.round(sw / targetAspect);
                        int y0 = (sh - ch) / 2;
                        srcRect = new Rect(0, y0, sw, y0 + ch);
                    }
                    c.drawBitmap(src, srcRect, new Rect(0, 0, BLUR_W, BLUR_H), null);
                }
            } else {
                d.setBounds(0, 0, BLUR_W, BLUR_H);
                d.draw(c);
            }

            int[] px = new int[BLUR_W * BLUR_H];
            int[] tmp = new int[BLUR_W * BLUR_H];
            small.getPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);

            // Strong 5-pass separable box blur (smooth creamy frosted glass!)
            for (int pass = 0; pass < 5; pass++) {
                blurHorizontal(px, tmp, BLUR_W, BLUR_H, 4);
                blurVertical(tmp, px, BLUR_W, BLUR_H, 4);
            }

            // Configurable dark frosted tint (default 0% = pure blur only, zero dark veil)
            final int tr = 0x16, tg = 0x14, tb = 0x1D;
            final int tintA = Math.round(255f * (mTintPercent / 100f));
            final int invA = 255 - tintA;
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                int r = (((p >> 16) & 0xFF) * invA + tr * tintA) / 255;
                int g = (((p >> 8) & 0xFF) * invA + tg * tintA) / 255;
                int b = ((p & 0xFF) * invA + tb * tintA) / 255;
                px[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }

            small.setPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
            return small;
        } catch (Throwable t) {
            Log.w(TAG, "blur skipped: " + t.getMessage());
            return null;
        }
    }

    private static void blurHorizontal(int[] src, int[] dst, int w, int h, int radius) {
        int span = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int x = clamp(i, 0, w - 1);
                int p = src[row + x];
                rSum += (p >> 16) & 0xFF;
                gSum += (p >> 8) & 0xFF;
                bSum += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = 0xFF000000 | ((rSum / span) << 16) | ((gSum / span) << 8) | (bSum / span);
                int pOut = src[row + clamp(x - radius, 0, w - 1)];
                int pIn = src[row + clamp(x + radius + 1, 0, w - 1)];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    private static void blurVertical(int[] src, int[] dst, int w, int h, int radius) {
        int span = radius * 2 + 1;
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int y = clamp(i, 0, h - 1);
                int p = src[y * w + x];
                rSum += (p >> 16) & 0xFF;
                gSum += (p >> 8) & 0xFF;
                bSum += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xFF000000 | ((rSum / span) << 16) | ((gSum / span) << 8) | (bSum / span);
                int pOut = src[clamp(y - radius, 0, h - 1) * w + x];
                int pIn = src[clamp(y + radius + 1, 0, h - 1) * w + x];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    boolean applyBundledWallpaper(String drawableName) {
        int id = mContext.getResources().getIdentifier(drawableName, "drawable", mContext.getPackageName());
        if (id == 0) return false;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap bmp = BitmapFactory.decodeResource(mContext.getResources(), id, opts);
        if (bmp == null) return false;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(mContext);
            wm.setBitmap(bmp);
            invalidate();
            return true;
        } catch (IOException e) {
            Log.w(TAG, "setBitmap failed: " + e.getMessage());
            return false;
        } finally {
            bmp.recycle();
        }
    }

    void release() {
        if (mCachedBlur != null && !mCachedBlur.isRecycled()) {
            mCachedBlur.recycle();
            mCachedBlur = null;
        }
    }
}
