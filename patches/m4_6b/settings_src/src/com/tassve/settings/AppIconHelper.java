package com.tassve.settings;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.util.HashMap;

/**
 * Shared monochrome/shaped app icon renderer for Settings app lists & App info.
 * Reuses com.tassve.launcher's ic_mono_* / ic_app_* resources directly (zero duplicated PNGs).
 */
final class AppIconHelper {
    private static final String LAUNCHER_PKG = "com.tassve.launcher";
    private static final int ICON_PX = 36;
    private static final HashMap<String, String> PKG_MAP = new HashMap<String, String>();
    private static final LruCache<String, Bitmap> sCache = new LruCache<String, Bitmap>(32);
    private static String sCacheKey = "";
    private static String sMaskShape = "";
    private static Bitmap sMaskBmp;

    static {
        PKG_MAP.put("com.android.dialer", "phone");
        PKG_MAP.put("com.android.phone", "phone");
        PKG_MAP.put("com.android.contacts", "contacts");
        PKG_MAP.put("com.android.mms", "messaging");
        PKG_MAP.put("com.android.browser", "browser");
        PKG_MAP.put("com.android.camera2", "camera");
        PKG_MAP.put("com.android.camera", "camera");
        PKG_MAP.put("com.android.gallery3d", "gallery");
        PKG_MAP.put("com.android.gallery", "gallery");
        PKG_MAP.put("com.android.deskclock", "clock");
        PKG_MAP.put("com.android.calculator2", "calculator");
        PKG_MAP.put("com.android.settings", "settings");
        PKG_MAP.put("com.android.providers.downloads.ui", "downloads");
        PKG_MAP.put("com.android.calendar", "calendar");
        PKG_MAP.put("com.android.email", "email");
        PKG_MAP.put("com.android.music", "music");
        PKG_MAP.put("com.android.soundrecorder", "recorder");
        PKG_MAP.put("com.android.filemanager", "files");
        PKG_MAP.put("com.tassve.clock", "clock");
        PKG_MAP.put("com.tassve.calculator", "calculator");
        PKG_MAP.put("com.tassve.music", "music");
        PKG_MAP.put("com.tassve.style", "style");
        PKG_MAP.put("com.tassve.files", "files");
        PKG_MAP.put("com.tassve.settings", "settings");
        PKG_MAP.put("com.tassve.phone", "phone");
        PKG_MAP.put("com.tassve.contacts", "contacts");
        PKG_MAP.put("com.tassve.messages", "messaging");
        PKG_MAP.put("com.tassve.gallery", "gallery");
    }

    static String themeKey(SettingsStore s) {
        String shape = (s.iconShape != null && s.iconShape.length() > 0) ? s.iconShape : "squircle";
        return shape + "|" + (s.themedIcons ? 1 : 0) + "|" + s.accent;
    }

    static Drawable loadIcon(Context ctx, PackageManager pm, ApplicationInfo ai, String label, SettingsStore s) {
        Drawable raw = null;
        try { raw = pm.getApplicationIcon(ai); } catch (Throwable ignored) {}
        String pkg = ai != null ? ai.packageName : null;
        String shape = (s.iconShape != null && s.iconShape.length() > 0) ? s.iconShape : "squircle";
        String key = themeKey(s);
        synchronized (AppIconHelper.class) {
            if (!key.equals(sCacheKey)) {
                sCacheKey = key;
                sCache.evictAll();
            }
            if (pkg != null) {
                Bitmap hit = sCache.get(pkg);
                if (hit != null && !hit.isRecycled()) {
                    return new BitmapDrawable(ctx.getResources(), hit);
                }
            }
        }
        try {
            Bitmap out = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Resources lRes = null;
            try { lRes = pm.getResourcesForApplication(LAUNCHER_PKG); } catch (Throwable ignored) {}
            String packName = resolvePackName(pkg, label);

            Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));

            if (s.themedIcons) {
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setColor(blend(0xFF24212E, s.accent, 0.16f));
                c.drawRect(0, 0, ICON_PX, ICON_PX, bg);
                Bitmap mono = (lRes != null && packName != null) ? loadResBitmap(lRes, "ic_mono_" + packName) : null;
                if (mono != null) {
                    Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    tint.setColorFilter(new PorterDuffColorFilter(s.accent, PorterDuff.Mode.SRC_IN));
                    c.drawBitmap(mono, null, new Rect(0, 0, ICON_PX, ICON_PX), tint);
                    mono.recycle();
                } else if (raw != null) {
                    Bitmap tmp = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
                    Canvas tc = new Canvas(tmp);
                    int pad = 7;
                    raw.setBounds(pad, pad, ICON_PX - pad, ICON_PX - pad);
                    raw.draw(tc);
                    ColorMatrix cm = new ColorMatrix();
                    cm.setSaturation(0f);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    p.setColorFilter(new ColorMatrixColorFilter(cm));
                    p.setAlpha(210);
                    c.drawBitmap(tmp, 0, 0, p);
                    tmp.recycle();
                }
            } else {
                Bitmap custom = (lRes != null && packName != null) ? loadResBitmap(lRes, "ic_app_" + packName) : null;
                if (custom != null) {
                    c.drawBitmap(custom, null, new Rect(0, 0, ICON_PX, ICON_PX), drawPaint);
                    custom.recycle();
                } else {
                    Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                    bg.setColor(0xFF23212C);
                    c.drawRect(0, 0, ICON_PX, ICON_PX, bg);
                    if (raw != null) {
                        int pad = 4;
                        raw.setBounds(pad, pad, ICON_PX - pad, ICON_PX - pad);
                        raw.draw(c);
                    }
                }
            }
            Bitmap mask = getMask(shape);
            if (mask != null) c.drawBitmap(mask, 0, 0, maskPaint);
            if (pkg != null) {
                synchronized (AppIconHelper.class) { sCache.put(pkg, out); }
            }
            return new BitmapDrawable(ctx.getResources(), out);
        } catch (Throwable ignored) {
            return raw;
        }
    }

    private static Bitmap loadResBitmap(Resources res, String name) {
        try {
            int id = res.getIdentifier(name, "drawable", LAUNCHER_PKG);
            if (id == 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inScaled = false;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeResource(res, id, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String resolvePackName(String pkg, String label) {
        if (pkg != null && PKG_MAP.containsKey(pkg)) return PKG_MAP.get(pkg);
        if (label != null) {
            String ll = label.toLowerCase();
            if (ll.contains("wallpaper") || ll.contains("style")) return "style";
            if (ll.contains("calculator")) return "calculator";
            if (ll.contains("clock")) return "clock";
            if (ll.contains("music")) return "music";
            if (ll.contains("files")) return "files";
            if (ll.contains("settings")) return "settings";
            if (ll.contains("phone")) return "phone";
            if (ll.contains("contacts") || ll.contains("people")) return "contacts";
            if (ll.contains("messages") || ll.contains("messaging")) return "messaging";
            if (ll.contains("gallery")) return "gallery";
            if (ll.contains("camera")) return "camera";
        }
        return null;
    }

    private static int blend(int a, int b, float t) {
        float i = 1f - t;
        int r = Math.round(((a >> 16) & 0xFF) * i + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * i + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * i + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static synchronized Bitmap getMask(String shape) {
        if (sMaskBmp != null && !sMaskBmp.isRecycled() && shape.equals(sMaskShape)) return sMaskBmp;
        Bitmap mask = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(mask);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        float inset = 0.5f;
        float s = ICON_PX - inset * 2f;
        float half = ICON_PX / 2f;
        if ("circle".equals(shape)) {
            c.drawCircle(half, half, s / 2f, p);
        } else if ("square".equals(shape)) {
            float r = ICON_PX * 0.08f;
            c.drawRoundRect(new RectF(inset, inset, ICON_PX - inset, ICON_PX - inset), r, r, p);
        } else if ("rounded_square".equals(shape)) {
            float r = ICON_PX * 0.24f;
            c.drawRoundRect(new RectF(inset, inset, ICON_PX - inset, ICON_PX - inset), r, r, p);
        } else {
            Path path = new Path();
            float rad = s / 2f;
            float invN = 2f / 3.6f;
            int steps = 48;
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
        sMaskShape = shape;
        sMaskBmp = mask;
        return mask;
    }
}
