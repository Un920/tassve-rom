package com.tassve.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.util.HashMap;

/**
 * Lean shared icon cache rendering 36x36px LDPI icons with selectable shape masks
 * (circle | squircle | rounded_square | square), Material You themed-icon tinting,
 * and built-in Material Symbols Rounded drawables for core system apps.
 */
final class IconPackManager {
    static final int ICON_PX = 36;

    private final Context mContext;
    private final PackageManager mPm;
    private final Resources mRes;
    private final LruCache<String, Bitmap> mCache;
    private final HashMap<String, String> mPkgMap = new HashMap<String, String>();

    private String mCachedKey = "";
    private Bitmap mMaskBitmap;
    private final Paint mMaskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mDrawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    IconPackManager(Context context) {
        mContext = context.getApplicationContext();
        mPm = mContext.getPackageManager();
        mRes = mContext.getResources();
        // ~40 icons * 36 * 36 * 4 bytes = ~207 KB max cache
        mCache = new LruCache<String, Bitmap>(48) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return 1;
            }
        };
        mMaskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));

        mPkgMap.put("com.android.dialer", "phone");
        mPkgMap.put("com.android.phone", "phone");
        mPkgMap.put("com.android.contacts", "contacts");
        mPkgMap.put("com.android.mms", "messaging");
        mPkgMap.put("com.android.browser", "browser");
        mPkgMap.put("com.android.camera2", "camera");
        mPkgMap.put("com.android.camera", "camera");
        mPkgMap.put("com.android.gallery3d", "gallery");
        mPkgMap.put("com.android.deskclock", "clock");
        mPkgMap.put("com.android.calculator2", "calculator");
        mPkgMap.put("com.android.settings", "settings");
        mPkgMap.put("com.android.providers.downloads.ui", "downloads");
        mPkgMap.put("com.android.calendar", "calendar");
        mPkgMap.put("com.android.email", "email");
        mPkgMap.put("com.android.music", "music");
        mPkgMap.put("com.android.soundrecorder", "recorder");
    }

    void syncTheme(ThemeManager theme) {
        String key = theme.iconShape + "|" + (theme.themedIcons ? 1 : 0) + "|" + theme.accentColor;
        if (!key.equals(mCachedKey)) {
            mCachedKey = key;
            mCache.evictAll();
            mMaskBitmap = buildShapeMask(theme.iconShape, ICON_PX);
        }
    }

    Bitmap getIcon(AppItem item, ThemeManager theme) {
        syncTheme(theme);
        String compKey = item.componentKey();
        Bitmap cached = mCache.get(compKey);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        Bitmap rendered = renderIcon(item, theme);
        mCache.put(compKey, rendered);
        return rendered;
    }

    private Bitmap renderIcon(AppItem item, ThemeManager theme) {
        Bitmap out = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        String packName = resolvePackName(item.packageName, item.className);
        if (theme.themedIcons) {
            // Tonal dark container tinted subtly with active accent
            int containerColor = theme.accentTonalSurface(ThemeManager.SURFACE_CARD, 0.22f);
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(containerColor);
            c.drawRect(0, 0, ICON_PX, ICON_PX, bg);

            if (packName != null) {
                Bitmap mono = loadResBitmap("ic_mono_" + packName);
                if (mono != null) {
                    Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    tint.setColorFilter(new PorterDuffColorFilter(theme.accentColor, PorterDuff.Mode.SRC_IN));
                    Rect dst = new Rect(1, 1, ICON_PX - 1, ICON_PX - 1);
                    c.drawBitmap(mono, null, dst, tint);
                    mono.recycle();
                    applyMask(c);
                    return out;
                }
            }
            // Fallback for unknown apps in themed mode: subtle tinted silhouette inside tonal pill
            Drawable sys = loadSystemIcon(item);
            if (sys != null) {
                Bitmap tmp = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
                Canvas tc = new Canvas(tmp);
                int pad = 7;
                sys.setBounds(pad, pad, ICON_PX - pad, ICON_PX - pad);
                sys.draw(tc);
                Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                tint.setColorFilter(new PorterDuffColorFilter(theme.accentColor, PorterDuff.Mode.SRC_ATOP));
                c.drawBitmap(tmp, 0, 0, tint);
                tmp.recycle();
            }
            applyMask(c);
            return out;
        }

        // Full-color mode: prefer built-in Material Symbols Rounded icon pack
        if (packName != null) {
            Bitmap custom = loadResBitmap("ic_app_" + packName);
            if (custom != null) {
                c.drawBitmap(custom, null, new Rect(0, 0, ICON_PX, ICON_PX), mDrawPaint);
                custom.recycle();
                applyMask(c);
                return out;
            }
        }

        // Fallback: place legacy system icon cleanly inside subtle dark surface badge
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(0xFF23212C);
        c.drawRect(0, 0, ICON_PX, ICON_PX, bg);
        Drawable sys = loadSystemIcon(item);
        if (sys != null) {
            int pad = 4;
            sys.setBounds(pad, pad, ICON_PX - pad, ICON_PX - pad);
            sys.draw(c);
        }
        applyMask(c);
        return out;
    }

    private void applyMask(Canvas c) {
        if (mMaskBitmap != null) {
            c.drawBitmap(mMaskBitmap, 0, 0, mMaskPaint);
        }
    }

    private String resolvePackName(String pkg, String cls) {
        if (cls != null) {
            String low = cls.toLowerCase();
            if (low.contains("gallery")) return "gallery";
            if (low.contains("camera")) return "camera";
            if (low.contains("dialtacts") || low.contains("dialer")) return "phone";
        }
        if (mPkgMap.containsKey(pkg)) return mPkgMap.get(pkg);
        return null;
    }

    private Bitmap loadResBitmap(String name) {
        int id = mRes.getIdentifier(name, "drawable", mContext.getPackageName());
        if (id == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeResource(mRes, id, opts);
    }

    private Drawable loadSystemIcon(AppItem item) {
        try {
            return mPm.getActivityIcon(new ComponentName(item.packageName, item.className));
        } catch (PackageManager.NameNotFoundException e) {
            try {
                return mPm.getApplicationIcon(item.packageName);
            } catch (PackageManager.NameNotFoundException ignored) {
                return null;
            }
        }
    }

    private static Bitmap buildShapeMask(String shape, int size) {
        Bitmap mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(mask);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        float inset = 0.5f;
        float s = size - inset * 2f;
        float half = size / 2f;

        if ("circle".equals(shape)) {
            c.drawCircle(half, half, s / 2f, p);
        } else if ("square".equals(shape)) {
            float r = size * 0.08f;
            c.drawRoundRect(new RectF(inset, inset, size - inset, size - inset), r, r, p);
        } else if ("rounded_square".equals(shape)) {
            float r = size * 0.24f;
            c.drawRoundRect(new RectF(inset, inset, size - inset, size - inset), r, r, p);
        } else {
            // Smooth Material You squircle (superellipse exponent n=3.6)
            Path path = new Path();
            float rad = s / 2f;
            float n = 3.6f;
            float invN = 2f / n;
            int steps = 64;
            for (int i = 0; i <= steps; i++) {
                double t = (2.0 * Math.PI * i) / steps;
                double ct = Math.cos(t);
                double st = Math.sin(t);
                float x = half + (float) (Math.signum(ct) * Math.pow(Math.abs(ct), invN) * rad);
                float y = half + (float) (Math.signum(st) * Math.pow(Math.abs(st), invN) * rad);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, p);
        }
        return mask;
    }

    void release() {
        mCache.evictAll();
        if (mMaskBitmap != null && !mMaskBitmap.isRecycled()) {
            mMaskBitmap.recycle();
            mMaskBitmap = null;
        }
    }
}
