package com.tassve.gallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Strictly bounded RGB_565 thumbnail cache & async decoder for 270 MB RAM / 832 MHz.
 */
final class ThumbCache {
    private static final int MAX_BYTES = 6 * 1024 * 1024;
    private static ThumbCache sInstance;

    private final Context mApp;
    private final LruCache<String, Bitmap> mCache;
    private final ExecutorService mExec;
    private final Handler mMain = new Handler(Looper.getMainLooper());

    static synchronized ThumbCache get(Context ctx) {
        if (sInstance == null) sInstance = new ThumbCache(ctx);
        return sInstance;
    }

    private ThumbCache(Context ctx) {
        mApp = ctx.getApplicationContext();
        int maxMem = (int) Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory());
        int cap = Math.min(MAX_BYTES, Math.max(2 * 1024 * 1024, maxMem / 6));
        mCache = new LruCache<String, Bitmap>(cap) {
            @Override protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
        mExec = Executors.newFixedThreadPool(2, new ThreadFactory() {
            @Override public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "tvg-thumb");
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            }
        });
    }

    Bitmap peek(MediaItem item, int px) {
        Bitmap b = mCache.get(item.thumbKey(px));
        return (b != null && !b.isRecycled()) ? b : null;
    }

    void load(final MediaItem item, final int px, final ImageView target) {
        final String key = item.thumbKey(px);
        target.setTag(key);
        Bitmap hit = mCache.get(key);
        if (hit != null && !hit.isRecycled()) {
            target.setImageBitmap(hit);
            return;
        }
        target.setImageDrawable(null);
        mExec.execute(new Runnable() {
            @Override public void run() {
                if (!key.equals(target.getTag())) return;
                final Bitmap bmp = decodeThumb(item, px);
                if (bmp == null) return;
                mCache.put(key, bmp);
                mMain.post(new Runnable() {
                    @Override public void run() {
                        if (key.equals(target.getTag())) {
                            target.setImageBitmap(bmp);
                        }
                    }
                });
            }
        });
    }

    void clear() {
        mCache.evictAll();
    }

    int sizeKb() {
        return mCache.size() / 1024;
    }

    private Bitmap decodeThumb(MediaItem item, int px) {
        try {
            Bitmap raw;
            if (item.isVideo) {
                raw = null;
                if (item.id > 0 && !item.isTrashed) {
                    BitmapFactory.Options vo = new BitmapFactory.Options();
                    vo.inPreferredConfig = Bitmap.Config.RGB_565;
                    raw = MediaStore.Video.Thumbnails.getThumbnail(
                            mApp.getContentResolver(), item.id,
                            MediaStore.Video.Thumbnails.MINI_KIND, vo);
                }
                if (raw == null) {
                    MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                    try {
                        mmr.setDataSource(item.path);
                        raw = mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    } finally {
                        try { mmr.release(); } catch (Throwable ignored) {}
                    }
                }
                if (raw == null) return null;
                Bitmap out = centerCropRgb565(raw, px);
                if (out != raw) raw.recycle();
                return out;
            }
            raw = decodeSampled(item.path, px, px, true);
            if (raw == null) return null;
            Bitmap out = centerCropRgb565(raw, px);
            if (out != raw) raw.recycle();
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bitmap decodeSampled(String path, int reqW, int reqH, boolean applyExif) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            int halfW = bounds.outWidth / 2;
            int halfH = bounds.outHeight / 2;
            while ((halfW / sample) >= reqW && (halfH / sample) >= reqH) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            opts.inDither = true;
            Bitmap bmp = BitmapFactory.decodeFile(path, opts);
            if (bmp == null || !applyExif) return bmp;
            int deg = readExifRotation(path);
            if (deg == 0) return bmp;
            Matrix m = new Matrix();
            m.postRotate(deg);
            Bitmap rot = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (rot != bmp) bmp.recycle();
            return rot;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static int readExifRotation(String path) {
        try {
            ExifInterface ex = new ExifInterface(path);
            int o = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (o == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (o == ExifInterface.ORIENTATION_ROTATE_270) return 270;
        } catch (Throwable ignored) {}
        return 0;
    }

    static Bitmap centerCropRgb565(Bitmap src, int size) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= 0 || h <= 0) return src;
        int min = Math.min(w, h);
        int x = (w - min) / 2;
        int y = (h - min) / 2;
        Bitmap cropped = Bitmap.createBitmap(src, x, y, min, min);
        Bitmap scaled = Bitmap.createScaledBitmap(cropped, size, size, true);
        if (cropped != src && cropped != scaled) cropped.recycle();
        if (scaled.getConfig() != Bitmap.Config.RGB_565) {
            Bitmap r565 = scaled.copy(Bitmap.Config.RGB_565, false);
            if (r565 != null) {
                if (scaled != src) scaled.recycle();
                return r565;
            }
        }
        return scaled;
    }
}
