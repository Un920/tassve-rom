package com.tassve.settings;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.provider.Settings;

final class SettingsStore {
    static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    static final String[][] PRESETS = {
            { "Lavender", "#D0BCFF", "#381E72" },
            { "Blue", "#8AB4F8", "#0B2E5C" },
            { "Mint", "#7DD9B2", "#003826" },
            { "Coral", "#FFB4AB", "#5F1412" },
            { "Amber", "#F5C36B", "#442B00" },
            { "Rose", "#F2B8D4", "#4E1734" },
            { "Mono", "#E2E2E6", "#26262B" }
    };

    String accentHex = "#D0BCFF", accentOnHex = "#381E72";
    int accent = 0xFFD0BCFF, accentOn = 0xFF381E72;
    String iconShape = "squircle";
    boolean themedIcons = false;
    boolean showSearchBar = false;
    boolean drawerBlur = true;
    String clockWidget = "stacked";
    String lockClock = "stacked";
    int lockTint = 0;
    String qsTiles = "wifi,data,sound,rotate,bt,airplane,battery,settings";
    String sbHide = "";
    float animScale = 0.5f;

    private final Context mCtx;
    SettingsStore(Context c) { mCtx = c.getApplicationContext(); reload(null); }

    void reload(Intent extra) {
        ContentResolver cr = mCtx.getContentResolver();
        accentHex = getStr(cr, "tassve_accent_color", "#D0BCFF");
        accentOnHex = getStr(cr, "tassve_accent_on_color", "#381E72");
        iconShape = getStr(cr, "tassve_icon_shape", "squircle");
        themedIcons = getInt(cr, "tassve_themed_icons", 0) != 0;
        showSearchBar = getInt(cr, "tassve_show_search_bar", 0) != 0;
        drawerBlur = getInt(cr, "tassve_drawer_blur", 1) != 0;
        clockWidget = getStr(cr, "tassve_clock_widget_style", "stacked");
        lockClock = getStr(cr, "tassve_lock_clock_style", "stacked");
        lockTint = getInt(cr, "tassve_lock_tint", 0);
        qsTiles = getStr(cr, "tassve_qs_tiles", "wifi,data,sound,rotate,bt,airplane,battery,settings");
        sbHide = getStr(cr, "tassve_sb_hide", "");
        try { animScale = Float.parseFloat(getStr(cr, "tassve_anim_scale", "0.5")); } catch (Throwable ignored) { animScale = 0.5f; }
        if (extra != null) {
            String ea = extra.getStringExtra("accent_color");
            String eo = extra.getStringExtra("accent_on_color");
            if (ea != null && ea.length() > 0) accentHex = ea;
            if (eo != null && eo.length() > 0) accentOnHex = eo;
        }
        accent = parse(accentHex, 0xFFD0BCFF);
        accentOn = parse(accentOnHex, 0xFF381E72);
    }

    void setAccent(String hex, String onHex) {
        String p = normHex(hex);
        if (p == null) return;
        int c = Color.parseColor(p);
        String o = onHex != null ? onHex : autoOn(c);
        putStr("tassve_accent_color", p);
        putStr("tassve_accent_on_color", o);
        accentHex = p; accentOnHex = o; accent = c; accentOn = Color.parseColor(o);
        broadcast();
    }

    void setStr(String k, String v) { putStr(k, v); reload(null); broadcast(); }
    void setInt(String k, int v) { putInt(k, v); reload(null); broadcast(); }

    void setAnim(float scale) {
        animScale = scale;
        putStr("tassve_anim_scale", String.valueOf(scale));
        applyLiveAnimScale(scale);
        try {
            ContentResolver cr = mCtx.getContentResolver();
            Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, scale);
            Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, scale);
            Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, scale);
        } catch (Throwable ignored) {}
        broadcast();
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

    void resetDefaults() {
        putStr("tassve_accent_color", "#D0BCFF");
        putStr("tassve_accent_on_color", "#381E72");
        putStr("tassve_icon_shape", "squircle");
        putInt("tassve_themed_icons", 0);
        putInt("tassve_show_search_bar", 0);
        putInt("tassve_drawer_blur", 1);
        putStr("tassve_clock_widget_style", "stacked");
        putStr("tassve_lock_clock_style", "stacked");
        putInt("tassve_lock_tint", 0);
        putStr("tassve_qs_tiles", "wifi,data,sound,rotate,bt,airplane,battery,settings");
        putStr("tassve_sb_hide", "");
        setAnim(0.5f);
        reload(null);
        broadcast();
    }

    void broadcast() {
        Intent b = new Intent(ACTION_THEME);
        b.putExtra("accent_color", accentHex);
        b.putExtra("accent_on_color", accentOnHex);
        b.putExtra("icon_shape", iconShape);
        b.putExtra("themed_icons", themedIcons ? 1 : 0);
        b.putExtra("show_search_bar", showSearchBar ? 1 : 0);
        b.putExtra("drawer_blur", drawerBlur ? 1 : 0);
        b.putExtra("clock_widget_style", clockWidget);
        b.putExtra("anim_scale", animScale);
        mCtx.sendBroadcast(b);
    }

    static String normHex(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toUpperCase();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return null;
        for (int i = 0; i < 6; i++) {
            char c = s.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F'))) return null;
        }
        return "#" + s;
    }

    private static String autoOn(int col) {
        double lum = 0.2126 * lin(Color.red(col)) + 0.7152 * lin(Color.green(col)) + 0.0722 * lin(Color.blue(col));
        return lum > 0.30 ? "#181420" : "#F8F6FA";
    }
    private static double lin(int v) { double s = v / 255.0; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4); }

    private void putStr(String k, String v) { try { Settings.System.putString(mCtx.getContentResolver(), k, v); } catch (Throwable ignored) {} }
    private void putInt(String k, int v) { try { Settings.System.putInt(mCtx.getContentResolver(), k, v); } catch (Throwable ignored) {} }
    static String getStr(ContentResolver cr, String k, String def) {
        try { String v = Settings.System.getString(cr, k); return (v == null || v.trim().length() == 0) ? def : v.trim(); }
        catch (Throwable ignored) { return def; }
    }
    static int getInt(ContentResolver cr, String k, int def) {
        try { return Settings.System.getInt(cr, k, def); } catch (Throwable ignored) { return def; }
    }
    private static int parse(String h, int d) { try { return Color.parseColor(h); } catch (Throwable ignored) { return d; } }
}
