package com.tassve.style;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.provider.Settings;

/**
 * Shared Mini Pixel customization state, presets, luminance ink contrast calculator,
 * and Settings.System / Settings.Global writer + live broadcast dispatcher.
 */
final class StyleStore {
    static final String ACTION_THEME_CHANGED = "com.tassve.ACTION_THEME_CHANGED";

    static final String KEY_ACCENT_COLOR = "tassve_accent_color";
    static final String KEY_ACCENT_ON_COLOR = "tassve_accent_on_color";
    static final String KEY_ICON_SHAPE = "tassve_icon_shape";
    static final String KEY_THEMED_ICONS = "tassve_themed_icons";
    static final String KEY_SHOW_SEARCH_BAR = "tassve_show_search_bar";
    static final String KEY_DRAWER_BLUR = "tassve_drawer_blur";
    static final String KEY_BLUR_TINT = "tassve_blur_tint";
    static final String KEY_LOCK_TINT = "tassve_lock_tint";
    static final String KEY_CLOCK_STYLE = "tassve_clock_widget_style";
    static final String KEY_QS_TILES = "tassve_qs_compact_tiles";
    static final String KEY_ANIM_SCALE = "tassve_anim_scale";

    static final String DEFAULT_ACCENT = "#D0BCFF";
    static final String DEFAULT_ACCENT_ON = "#381E72";
    static final String DEFAULT_SHAPE = "squircle";
    static final String DEFAULT_CLOCK = "stacked";
    static final float DEFAULT_ANIM = 0.5f;

    // Neutral Mini Pixel tokens (docs/m4_design_system.md)
    static final int SURFACE_WINDOW = 0xFF121116;
    static final int SURFACE_CARD = 0xFF1D1B24;
    static final int SURFACE_PILL = 0xFF2B2933;
    static final int OUTLINE_DIVIDER = 0xFF3A3746;
    static final int INK_PRIMARY = 0xFFF4EFF4;
    static final int INK_SECONDARY = 0xFFB5B0C0;
    static final int INK_HINT = 0xFF847F90;

    static final class Preset {
        final String id;
        final String label;
        final String primaryHex;
        final String onHex;
        final int primary;
        final int on;

        Preset(String id, String label, String primaryHex, String onHex) {
            this.id = id;
            this.label = label;
            this.primaryHex = primaryHex;
            this.onHex = onHex;
            this.primary = Color.parseColor(primaryHex);
            this.on = Color.parseColor(onHex);
        }
    }

    static final Preset[] PRESETS = new Preset[] {
            new Preset("lavender", "Lavender", "#D0BCFF", "#381E72"),
            new Preset("blue", "Blue", "#8AB4F8", "#0B2E5C"),
            new Preset("mint", "Mint", "#7DD9B2", "#003826"),
            new Preset("coral", "Coral", "#FFB4AB", "#5F1412"),
            new Preset("amber", "Amber", "#F5C36B", "#442B00"),
            new Preset("rose", "Rose", "#F2B8D4", "#4E1734"),
            new Preset("monochrome", "Mono", "#E2E2E6", "#26262B")
    };

    String accentHex = DEFAULT_ACCENT;
    String accentOnHex = DEFAULT_ACCENT_ON;
    int accentColor = Color.parseColor(DEFAULT_ACCENT);
    int accentOnColor = Color.parseColor(DEFAULT_ACCENT_ON);
    String iconShape = DEFAULT_SHAPE;
    boolean themedIcons = false;
    boolean showSearchBar = false;
    boolean drawerBlur = true;
    int blurTint = 0; // 0, 20, 40, 60 (default 0 = pure blur only)
    int lockTint = 0; // 0 = off, 40 = on
    String clockWidgetStyle = DEFAULT_CLOCK;
    float animScale = DEFAULT_ANIM;

    private final Context mContext;

    StyleStore(Context context) {
        mContext = context.getApplicationContext();
        reload(null);
    }

    void reload(Intent extra) {
        ContentResolver cr = mContext.getContentResolver();
        accentHex = normHex(getStr(cr, KEY_ACCENT_COLOR, DEFAULT_ACCENT), DEFAULT_ACCENT);
        accentOnHex = normHex(getStr(cr, KEY_ACCENT_ON_COLOR, DEFAULT_ACCENT_ON), DEFAULT_ACCENT_ON);
        iconShape = sanitizeShape(getStr(cr, KEY_ICON_SHAPE, DEFAULT_SHAPE));
        themedIcons = getInt(cr, KEY_THEMED_ICONS, 0) != 0;
        showSearchBar = getInt(cr, KEY_SHOW_SEARCH_BAR, 0) != 0;
        drawerBlur = getInt(cr, KEY_DRAWER_BLUR, 1) != 0;
        blurTint = Math.max(0, Math.min(80, getInt(cr, KEY_BLUR_TINT, 0)));
        lockTint = Math.max(0, Math.min(85, getInt(cr, KEY_LOCK_TINT, 0)));
        clockWidgetStyle = sanitizeClock(getStr(cr, KEY_CLOCK_STYLE, DEFAULT_CLOCK));
        animScale = getFloat(cr, KEY_ANIM_SCALE, DEFAULT_ANIM);

        if (extra != null) {
            if (extra.hasExtra("accent_color")) {
                accentHex = normHex(extra.getStringExtra("accent_color"), accentHex);
            }
            if (extra.hasExtra("accent_on_color")) {
                accentOnHex = normHex(extra.getStringExtra("accent_on_color"), accentOnHex);
            }
            if (extra.hasExtra("icon_shape")) {
                iconShape = sanitizeShape(extra.getStringExtra("icon_shape"));
            }
            if (extra.hasExtra("themed_icons")) {
                themedIcons = extra.getIntExtra("themed_icons", themedIcons ? 1 : 0) != 0;
            }
            if (extra.hasExtra("show_search_bar")) {
                showSearchBar = extra.getIntExtra("show_search_bar", showSearchBar ? 1 : 0) != 0;
            }
            if (extra.hasExtra("drawer_blur")) {
                drawerBlur = extra.getIntExtra("drawer_blur", drawerBlur ? 1 : 0) != 0;
            }
            if (extra.hasExtra("clock_widget_style")) {
                clockWidgetStyle = sanitizeClock(extra.getStringExtra("clock_widget_style"));
            }
            if (extra.hasExtra("anim_scale")) {
                animScale = extra.getFloatExtra("anim_scale", animScale);
            }
        }
        accentColor = Color.parseColor(accentHex);
        accentOnColor = Color.parseColor(accentOnHex);
    }

    /** Compute crisp high-contrast ink (#121116 dark vs #FFFFFF light) using WCAG relative luminance. */
    static String computeOnAccentHex(int color) {
        double lum = 0.2126 * linChannel(Color.red(color))
                + 0.7152 * linChannel(Color.green(color))
                + 0.0722 * linChannel(Color.blue(color));
        return lum > 0.30 ? "#181420" : "#F8F6FA";
    }

    private static double linChannel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    static String parseUserHex(String raw) {
        if (raw == null) return null;
        String clean = raw.trim().toUpperCase();
        if (clean.startsWith("#")) clean = clean.substring(1);
        if (clean.length() != 6) return null;
        for (int i = 0; i < 6; i++) {
            char c = clean.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'A' && c <= 'F');
            if (!ok) return null;
        }
        return "#" + clean;
    }

    void setAccent(String hex, String onHex) {
        String p = normHex(hex, DEFAULT_ACCENT);
        int pc = Color.parseColor(p);
        String o = (onHex != null) ? normHex(onHex, computeOnAccentHex(pc)) : computeOnAccentHex(pc);
        accentHex = p;
        accentOnHex = o;
        accentColor = pc;
        accentOnColor = Color.parseColor(o);
        putStr(KEY_ACCENT_COLOR, p);
        putStr(KEY_ACCENT_ON_COLOR, o);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("accent_color", p);
        b.putExtra("accent_on_color", o);
        mContext.sendBroadcast(b);
    }

    void setIconShape(String shape) {
        String s = sanitizeShape(shape);
        iconShape = s;
        putStr(KEY_ICON_SHAPE, s);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("icon_shape", s);
        mContext.sendBroadcast(b);
    }

    void setThemedIcons(boolean enabled) {
        themedIcons = enabled;
        putInt(KEY_THEMED_ICONS, enabled ? 1 : 0);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("themed_icons", enabled ? 1 : 0);
        mContext.sendBroadcast(b);
    }

    void setClockStyle(String style) {
        String s = sanitizeClock(style);
        clockWidgetStyle = s;
        putStr(KEY_CLOCK_STYLE, s);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("clock_widget_style", s);
        mContext.sendBroadcast(b);
    }

    void setDrawerBlur(boolean enabled) {
        drawerBlur = enabled;
        putInt(KEY_DRAWER_BLUR, enabled ? 1 : 0);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("drawer_blur", enabled ? 1 : 0);
        mContext.sendBroadcast(b);
    }

    void setBlurTint(int tintPct) {
        int clamped = Math.max(0, Math.min(80, tintPct));
        blurTint = clamped;
        putInt(KEY_BLUR_TINT, clamped);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("blur_tint", clamped);
        mContext.sendBroadcast(b);
    }

    void setLockTint(int tintPct) {
        int clamped = Math.max(0, Math.min(85, tintPct));
        lockTint = clamped;
        putInt(KEY_LOCK_TINT, clamped);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("lock_tint", clamped);
        mContext.sendBroadcast(b);
    }

    void setShowSearchBar(boolean enabled) {
        showSearchBar = enabled;
        putInt(KEY_SHOW_SEARCH_BAR, enabled ? 1 : 0);
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("show_search_bar", enabled ? 1 : 0);
        mContext.sendBroadcast(b);
    }

    /** Applies scale live via IWindowManager.setAnimationScales AND Settings.Global. */
    boolean setAnimScale(float scale) {
        animScale = scale;
        String sval = formatScale(scale);
        putStr(KEY_ANIM_SCALE, sval);
        boolean ok = applyLiveAnimScale(scale);
        try {
            ContentResolver cr = mContext.getContentResolver();
            Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, scale);
            Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, scale);
            Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, scale);
        } catch (Throwable ignored) {
            ok = false;
        }
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("anim_scale", scale);
        mContext.sendBroadcast(b);
        return ok;
    }

    static boolean applyLiveAnimScale(float scale) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Object binder = sm.getMethod("getService", String.class).invoke(null, "window");
            if (binder == null) return false;
            Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
            Object wm = stub.getMethod("asInterface", android.os.IBinder.class).invoke(null, binder);
            if (wm == null) return false;
            wm.getClass().getMethod("setAnimationScales", float[].class)
                    .invoke(wm, (Object) new float[] { scale, scale, scale });
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean resetDefaults() {
        accentHex = DEFAULT_ACCENT;
        accentOnHex = DEFAULT_ACCENT_ON;
        accentColor = Color.parseColor(DEFAULT_ACCENT);
        accentOnColor = Color.parseColor(DEFAULT_ACCENT_ON);
        iconShape = DEFAULT_SHAPE;
        themedIcons = false;
        showSearchBar = false;
        drawerBlur = true;
        clockWidgetStyle = DEFAULT_CLOCK;
        animScale = DEFAULT_ANIM;

        putStr(KEY_ACCENT_COLOR, DEFAULT_ACCENT);
        putStr(KEY_ACCENT_ON_COLOR, DEFAULT_ACCENT_ON);
        putStr(KEY_ICON_SHAPE, DEFAULT_SHAPE);
        putInt(KEY_THEMED_ICONS, 0);
        putInt(KEY_SHOW_SEARCH_BAR, 0);
        putInt(KEY_DRAWER_BLUR, 1);
        putStr(KEY_CLOCK_STYLE, DEFAULT_CLOCK);
        putInt(KEY_QS_TILES, 4);
        putStr(KEY_ANIM_SCALE, "0.5");

        boolean globalOk = applyLiveAnimScale(DEFAULT_ANIM);
        try {
            ContentResolver cr = mContext.getContentResolver();
            Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, DEFAULT_ANIM);
            Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, DEFAULT_ANIM);
            Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, DEFAULT_ANIM);
        } catch (Throwable ignored) {
            globalOk = false;
        }

        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("accent_color", DEFAULT_ACCENT);
        b.putExtra("accent_on_color", DEFAULT_ACCENT_ON);
        b.putExtra("icon_shape", DEFAULT_SHAPE);
        b.putExtra("themed_icons", 0);
        b.putExtra("show_search_bar", 0);
        b.putExtra("drawer_blur", 1);
        b.putExtra("clock_widget_style", DEFAULT_CLOCK);
        b.putExtra("qs_compact_tiles", 4);
        b.putExtra("anim_scale", DEFAULT_ANIM);
        mContext.sendBroadcast(b);
        return globalOk;
    }

    int tonalMix(int base, float weight) {
        float inv = 1f - weight;
        return Color.rgb(
                Math.round(Color.red(base) * inv + Color.red(accentColor) * weight),
                Math.round(Color.green(base) * inv + Color.green(accentColor) * weight),
                Math.round(Color.blue(base) * inv + Color.blue(accentColor) * weight)
        );
    }

    private static String formatScale(float s) {
        if (Math.abs(s - 0.0f) < 0.01f) return "0.0";
        if (Math.abs(s - 0.25f) < 0.01f) return "0.25";
        if (Math.abs(s - 0.5f) < 0.01f) return "0.5";
        if (Math.abs(s - 1.0f) < 0.01f) return "1.0";
        if (Math.abs(s - 2.0f) < 0.01f) return "2.0";
        return String.valueOf(s);
    }

    private void putStr(String k, String v) {
        try {
            Settings.System.putString(mContext.getContentResolver(), k, v);
        } catch (Throwable ignored) {
        }
    }

    private void putInt(String k, int v) {
        try {
            Settings.System.putInt(mContext.getContentResolver(), k, v);
        } catch (Throwable ignored) {
        }
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.length() == 0) ? def : v.trim();
        } catch (Throwable e) {
            return def;
        }
    }

    private static int getInt(ContentResolver cr, String k, int def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.length() == 0) ? def : Integer.parseInt(v.trim());
        } catch (Throwable e) {
            return def;
        }
    }

    private static float getFloat(ContentResolver cr, String k, float def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.length() == 0) ? def : Float.parseFloat(v.trim());
        } catch (Throwable e) {
            return def;
        }
    }

    private static String normHex(String hex, String fallback) {
        String p = parseUserHex(hex);
        return p != null ? p : fallback;
    }

    private static String sanitizeShape(String s) {
        if ("circle".equals(s) || "squircle".equals(s)
                || "rounded_square".equals(s) || "square".equals(s)) {
            return s;
        }
        return DEFAULT_SHAPE;
    }

    private static String sanitizeClock(String s) {
        if ("stacked".equals(s) || "scalloped_analog".equals(s) || "minimal".equals(s)) {
            return s;
        }
        return DEFAULT_CLOCK;
    }
}
