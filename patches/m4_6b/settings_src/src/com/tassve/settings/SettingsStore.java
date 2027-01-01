package com.tassve.settings;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.provider.Settings;

import java.lang.reflect.Method;
import java.util.Locale;

final class SettingsStore {
    static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    static final String KEY_ACCENT = "tassve_accent_color";
    static final String KEY_ACCENT_ON = "tassve_accent_on_color";
    static final String KEY_ICON_SHAPE = "tassve_icon_shape";
    static final String KEY_THEMED_ICONS = "tassve_themed_icons";
    static final String KEY_SHOW_SEARCH = "tassve_show_search_bar";
    static final String KEY_DRAWER_BLUR = "tassve_drawer_blur";
    static final String KEY_BLUR_TINT = "tassve_blur_tint";
    static final String KEY_LOCK_CLOCK = "tassve_lock_clock_style";
    static final String KEY_LOCK_CLOCK_COLOR = "tassve_lock_clock_color";
    static final String KEY_LOCK_CLOCK_SIZE = "tassve_lock_clock_size";
    static final String KEY_LOCK_SHOW_DATE = "tassve_lock_show_date";
    static final String KEY_LOCK_SHOW_BATTERY = "tassve_lock_show_battery";
    static final String KEY_LOCK_SHOW_HINT = "tassve_lock_show_hint";
    static final String KEY_LOCK_WP_MODE = "tassve_lock_wp_mode";
    static final String KEY_LOCK_WP_VALUE = "tassve_lock_wp_value";
    static final String KEY_LOCK_WP_VER = "tassve_lock_wp_ver";
    static final String KEY_LOCK_TINT = "tassve_lock_tint";
    static final String KEY_LOCK_OWNER = "tassve_lock_owner_info";
    static final String KEY_QS_TILES = "tassve_qs_tiles";
    static final String KEY_SB_HIDE = "tassve_sb_hide";
    static final String KEY_ANIM = "tassve_anim_scale";
    static final String KEY_BATTERY_SAVER = "tassve_battery_saver";
    static final String KEY_SHOW_BATT_PCT = "tassve_show_battery_pct";
    static final String KEY_BATT_SCHED = "tassve_battery_saver_sched";
    static final String KEY_BATT_AUTO_OFF = "tassve_battery_saver_auto_off";
    static final String KEY_DEVICE_NAME = "tassve_device_name";
    static final String KEY_POWER_DECLINE = "tassve_power_decline";
    static final String KEY_NOTIF_PEEK = "tassve_notif_peek";
    static final String KEY_NOTIF_LOCK = "tassve_notif_lockscreen";
    static final String KEY_NOTIF_LED = "tassve_notif_led";
    static final String KEY_BT_PERM_DISC = "tassve_bt_perm_discoverable";
    static final String KEY_PIN_AUTO_CONFIRM = "tassve_pin_auto_confirm";
    static final String KEY_PIN_LENGTH = "tassve_pin_length";
    static final String DEFAULT_QS = "wifi,data,sound,rotate,bt,airplane,battery,settings";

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
    int blurTint = 0;
    String lockClock = "stacked";
    String lockClockColor = "accent";
    String lockClockSize = "medium";
    boolean lockShowDate = true;
    boolean lockShowBattery = true;
    boolean lockShowHint = true;
    String lockWpMode = "same";
    String lockWpValue = "";
    int lockWpVer = 0;
    int lockTint = 0;
    String lockOwner = "";
    String qsTiles = DEFAULT_QS;
    String sbHide = "";
    float animScale = 1.0f;
    static volatile long sSelfRotateTs = 0L;

    private final Context mCtx;

    SettingsStore(Context c) {
        mCtx = c.getApplicationContext();
        reload(null);
    }

    ContentResolver cr() {
        return mCtx.getContentResolver();
    }

    void reload(Intent extra) {
        ContentResolver cr = cr();
        accentHex = getStr(cr, KEY_ACCENT, "#D0BCFF");
        accentOnHex = getStr(cr, KEY_ACCENT_ON, "#381E72");
        iconShape = getStr(cr, KEY_ICON_SHAPE, "squircle");
        themedIcons = getInt(cr, KEY_THEMED_ICONS, 0) != 0;
        showSearchBar = getInt(cr, KEY_SHOW_SEARCH, 0) != 0;
        drawerBlur = getInt(cr, KEY_DRAWER_BLUR, 1) != 0;
        blurTint = Math.max(0, Math.min(80, getInt(cr, KEY_BLUR_TINT, 0)));
        lockClock = getStr(cr, KEY_LOCK_CLOCK, "stacked");
        lockClockColor = getStr(cr, KEY_LOCK_CLOCK_COLOR, "accent");
        lockClockSize = getStr(cr, KEY_LOCK_CLOCK_SIZE, "medium");
        lockShowDate = getInt(cr, KEY_LOCK_SHOW_DATE, 1) != 0;
        lockShowBattery = getInt(cr, KEY_LOCK_SHOW_BATTERY, 1) != 0;
        lockShowHint = getInt(cr, KEY_LOCK_SHOW_HINT, 1) != 0;
        lockWpMode = getStr(cr, KEY_LOCK_WP_MODE, "same");
        lockWpValue = getStr(cr, KEY_LOCK_WP_VALUE, "");
        lockWpVer = getInt(cr, KEY_LOCK_WP_VER, 0);
        lockTint = Math.max(0, Math.min(80, getInt(cr, KEY_LOCK_TINT, 0)));
        lockOwner = getStr(cr, KEY_LOCK_OWNER, "");
        qsTiles = getStr(cr, KEY_QS_TILES, DEFAULT_QS);
        sbHide = getStr(cr, KEY_SB_HIDE, "");
        try {
            animScale = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE,
                    Float.parseFloat(getStr(cr, KEY_ANIM, "1.0")));
        } catch (Throwable ignored) {
            animScale = 1.0f;
        }
        if (extra != null) {
            String ea = extra.getStringExtra("accent_color");
            String eo = extra.getStringExtra("accent_on_color");
            if (ea != null && ea.length() > 0) accentHex = ea;
            if (eo != null && eo.length() > 0) accentOnHex = eo;
            if (extra.hasExtra("icon_shape")) iconShape = extra.getStringExtra("icon_shape");
            if (extra.hasExtra("themed_icons")) themedIcons = extra.getIntExtra("themed_icons", 0) != 0;
            if (extra.hasExtra("show_search_bar")) showSearchBar = extra.getIntExtra("show_search_bar", 0) != 0;
            if (extra.hasExtra("drawer_blur")) drawerBlur = extra.getIntExtra("drawer_blur", 1) != 0;
            if (extra.hasExtra("blur_tint")) blurTint = extra.getIntExtra("blur_tint", blurTint);
            if (extra.hasExtra("anim_scale")) animScale = extra.getFloatExtra("anim_scale", animScale);
        }
        applyInProcessDurationScale(animScale);
        accent = parseColor(accentHex, 0xFFD0BCFF);
        accentOn = parseColor(accentOnHex, 0xFF381E72);
    }

    void setAccent(String hex, String onHex) {
        String p = normHex(hex);
        if (p == null) return;
        int c = Color.parseColor(p);
        String o = onHex != null ? onHex : autoOn(c);
        putSysStr(KEY_ACCENT, p);
        putSysStr(KEY_ACCENT_ON, o);
        accentHex = p;
        accentOnHex = o;
        accent = c;
        accentOn = Color.parseColor(o);
        broadcast();
    }

    void setStr(String k, String v) {
        putSysStr(k, v);
        reload(null);
        broadcast();
    }

    void setInt(String k, int v) {
        putSysInt(k, v);
        reload(null);
        broadcast();
    }

    boolean setAnim(float scale) {
        animScale = scale;
        putSysStr(KEY_ANIM, formatScale(scale));
        boolean ok = applyLiveAnimScales(scale, scale, scale);
        putGlobalFloat(Settings.Global.WINDOW_ANIMATION_SCALE, scale);
        putGlobalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE, scale);
        putGlobalFloat(Settings.Global.ANIMATOR_DURATION_SCALE, scale);
        broadcast();
        return ok;
    }

    boolean setAnimScaleIndex(int which, float scale) {
        float w = getAnimScale(0);
        float t = getAnimScale(1);
        float a = getAnimScale(2);
        if (which == 0) {
            w = scale;
            putGlobalFloat(Settings.Global.WINDOW_ANIMATION_SCALE, scale);
        } else if (which == 1) {
            t = scale;
            putGlobalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE, scale);
        } else {
            a = scale;
            putGlobalFloat(Settings.Global.ANIMATOR_DURATION_SCALE, scale);
            animScale = scale;
            putSysStr(KEY_ANIM, formatScale(scale));
        }
        boolean ok = applyLiveAnimScales(w, t, a);
        broadcast();
        return ok;
    }

    float getAnimScale(int which) {
        String key = which == 0 ? Settings.Global.WINDOW_ANIMATION_SCALE
                : (which == 1 ? Settings.Global.TRANSITION_ANIMATION_SCALE
                : Settings.Global.ANIMATOR_DURATION_SCALE);
        try {
            return Settings.Global.getFloat(cr(), key, animScale);
        } catch (Throwable ignored) {
            return animScale;
        }
    }

    static boolean applyLiveAnimScales(float windowS, float transS, float animS) {
        applyInProcessDurationScale(animS);
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Object binder = sm.getMethod("getService", String.class).invoke(null, "window");
            if (binder == null) return false;
            Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
            Object wm = stub.getMethod("asInterface", android.os.IBinder.class).invoke(null, binder);
            if (wm == null) return false;
            wm.getClass().getMethod("setAnimationScales", float[].class)
                    .invoke(wm, (Object) new float[] { windowS, transS, animS });
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void applyInProcessDurationScale(float scale) {
        try {
            Class.forName("android.animation.ValueAnimator")
                    .getMethod("setDurationScale", float.class)
                    .invoke(null, Math.max(0.0f, scale));
        } catch (Throwable ignored) {}
    }

    void setBatterySaver(boolean on) {
        if (on) {
            float curW = getAnimScale(0);
            float curA = getAnimScale(2);
            if (curW > 0.05f) putSysStr("tassve_anim_scale_prev", formatScale(curW));
            else if (curA > 0.05f) putSysStr("tassve_anim_scale_prev", formatScale(curA));
            float keepA = curA > 0.05f ? curA : 1.0f;
            putSysInt(KEY_BATTERY_SAVER, 1);
            // Keep animator duration scale intact so M3 switches & pill feedback stay smooth while heavy window/transition anims stop
            animScale = keepA;
            putSysStr(KEY_ANIM, formatScale(keepA));
            putGlobalFloat(Settings.Global.WINDOW_ANIMATION_SCALE, 0.0f);
            putGlobalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE, 0.0f);
            putGlobalFloat(Settings.Global.ANIMATOR_DURATION_SCALE, keepA);
            applyLiveAnimScales(0.0f, 0.0f, keepA);
        } else {
            float prev = 1.0f;
            try {
                prev = Float.parseFloat(getStr(cr(), "tassve_anim_scale_prev", "1.0"));
            } catch (Throwable ignored) {}
            if (prev <= 0.05f) prev = 1.0f;
            putSysInt(KEY_BATTERY_SAVER, 0);
            animScale = prev;
            putSysStr(KEY_ANIM, formatScale(prev));
            putGlobalFloat(Settings.Global.WINDOW_ANIMATION_SCALE, prev);
            putGlobalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE, prev);
            putGlobalFloat(Settings.Global.ANIMATOR_DURATION_SCALE, prev);
            applyLiveAnimScales(prev, prev, prev);
        }
        broadcast();
    }

    boolean setAutoRotate(boolean on) {
        sSelfRotateTs = android.os.SystemClock.uptimeMillis();
        putSysInt(Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0);
        boolean ok = false;
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Object binder = sm.getMethod("getService", String.class).invoke(null, "window");
            if (binder != null) {
                Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
                Object wm = stub.getMethod("asInterface", android.os.IBinder.class).invoke(null, binder);
                if (wm != null) {
                    if (on) wm.getClass().getMethod("thawRotation").invoke(wm);
                    else wm.getClass().getMethod("freezeRotation", int.class).invoke(wm, -1);
                    ok = true;
                }
            }
        } catch (Throwable ignored) {}
        try { mCtx.sendBroadcast(new Intent("com.tassve.ACTION_QS_SYNC")); } catch (Throwable ignored) {}
        return ok;
    }

    void setPowerEndsCall(boolean on) {
        putSysInt(KEY_POWER_DECLINE, on ? 1 : 0);
        putSecureInt("incall_power_button_behavior", on ? 2 : 1);
        try {
            Intent i = new Intent("com.tassve.ACTION_SET_CALL_A11Y");
            i.putExtra("power_hangup", on);
            mCtx.sendBroadcast(i);
        } catch (Throwable ignored) {}
    }

    boolean applyFontScale(float scale) {
        putSysStr(Settings.System.FONT_SCALE, String.valueOf(scale));
        try {
            Class<?> amn = Class.forName("android.app.ActivityManagerNative");
            Object am = amn.getMethod("getDefault").invoke(null);
            Configuration cfg = (Configuration) am.getClass().getMethod("getConfiguration").invoke(am);
            cfg.fontScale = scale;
            am.getClass().getMethod("updatePersistentConfiguration", Configuration.class).invoke(am, cfg);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean applyLocale(Locale loc) {
        try {
            Class<?> amn = Class.forName("android.app.ActivityManagerNative");
            Object am = amn.getMethod("getDefault").invoke(null);
            Configuration cfg = (Configuration) am.getClass().getMethod("getConfiguration").invoke(am);
            cfg.setLocale(loc);
            try {
                java.lang.reflect.Field uf = cfg.getClass().getField("userSetLocale");
                uf.setBoolean(cfg, true);
            } catch (Throwable ignored) {}
            am.getClass().getMethod("updatePersistentConfiguration", Configuration.class).invoke(am, cfg);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean setProcessLimit(int limit) {
        try {
            Class<?> amn = Class.forName("android.app.ActivityManagerNative");
            Object am = amn.getMethod("getDefault").invoke(null);
            am.getClass().getMethod("setProcessLimit", int.class).invoke(am, limit);
            putGlobalInt("always_finish_activities", 0);
            putSysInt("tassve_bg_limit", limit);
            return true;
        } catch (Throwable ignored) {
            putSysInt("tassve_bg_limit", limit);
            return false;
        }
    }

    int getProcessLimit() {
        try {
            Class<?> amn = Class.forName("android.app.ActivityManagerNative");
            Object am = amn.getMethod("getDefault").invoke(null);
            Object r = am.getClass().getMethod("getProcessLimit").invoke(am);
            if (r instanceof Integer) return (Integer) r;
        } catch (Throwable ignored) {}
        return getInt(cr(), "tassve_bg_limit", -1);
    }

    static String getProp(String key, String def) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method m = sp.getMethod("get", String.class, String.class);
            String v = (String) m.invoke(null, key, def);
            return v != null ? v : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    static boolean setProp(String key, String val) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            sp.getMethod("set", String.class, String.class).invoke(null, key, val);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    long animMs(long baseMs) {
        if (animScale <= 0.01f) return 0L;
        return baseMs;
    }

    void resetDefaults() {
        putSysStr(KEY_ACCENT, "#D0BCFF");
        putSysStr(KEY_ACCENT_ON, "#381E72");
        putSysStr(KEY_ICON_SHAPE, "squircle");
        putSysInt(KEY_THEMED_ICONS, 0);
        putSysInt(KEY_SHOW_SEARCH, 0);
        putSysInt(KEY_DRAWER_BLUR, 1);
        putSysInt(KEY_BLUR_TINT, 0);
        putSysStr(KEY_LOCK_CLOCK, "stacked");
        putSysStr(KEY_LOCK_CLOCK_COLOR, "accent");
        putSysStr(KEY_LOCK_CLOCK_SIZE, "medium");
        putSysInt(KEY_LOCK_SHOW_DATE, 1);
        putSysInt(KEY_LOCK_SHOW_BATTERY, 1);
        putSysInt(KEY_LOCK_SHOW_HINT, 1);
        putSysStr(KEY_LOCK_WP_MODE, "same");
        putSysStr(KEY_LOCK_WP_VALUE, "");
        putSysInt(KEY_LOCK_TINT, 0);
        putSysStr(KEY_LOCK_OWNER, "");
        putSysStr(KEY_QS_TILES, DEFAULT_QS);
        putSysStr(KEY_SB_HIDE, "");
        putSysInt(KEY_BATTERY_SAVER, 0);
        setAnim(1.0f);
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
        b.putExtra("blur_tint", blurTint);
        b.putExtra("clock_widget_style", lockClock);
        b.putExtra("anim_scale", animScale);
        mCtx.sendBroadcast(b);
    }

    static String formatScale(float s) {
        if (Math.abs(s) < 0.02f) return "0.0";
        if (Math.abs(s - 0.5f) < 0.02f) return "0.5";
        if (Math.abs(s - 1.0f) < 0.02f) return "1.0";
        if (Math.abs(s - 1.5f) < 0.02f) return "1.5";
        if (Math.abs(s - 2.0f) < 0.02f) return "2.0";
        return String.format(Locale.US, "%.1f", s);
    }

    static String normHex(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toUpperCase(Locale.US);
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

    private static double lin(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    void putSysStr(String k, String v) { try { Settings.System.putString(cr(), k, v); } catch (Throwable ignored) {} }
    void putSysInt(String k, int v) { try { Settings.System.putInt(cr(), k, v); } catch (Throwable ignored) {} }
    void putGlobalInt(String k, int v) { try { Settings.Global.putInt(cr(), k, v); } catch (Throwable ignored) {} }
    void putGlobalFloat(String k, float v) { try { Settings.Global.putFloat(cr(), k, v); } catch (Throwable ignored) {} }
    void putSecureInt(String k, int v) { try { Settings.Secure.putInt(cr(), k, v); } catch (Throwable ignored) {} }
    void putSecureStr(String k, String v) { try { Settings.Secure.putString(cr(), k, v); } catch (Throwable ignored) {} }

    static String getStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.trim().length() == 0) ? def : v.trim();
        } catch (Throwable ignored) { return def; }
    }

    static int getInt(ContentResolver cr, String k, int def) {
        try { return Settings.System.getInt(cr, k, def); } catch (Throwable ignored) { return def; }
    }

    static int getGlobalInt(ContentResolver cr, String k, int def) {
        try { return Settings.Global.getInt(cr, k, def); } catch (Throwable ignored) { return def; }
    }

    static int getSecureInt(ContentResolver cr, String k, int def) {
        try { return Settings.Secure.getInt(cr, k, def); } catch (Throwable ignored) { return def; }
    }

    static String getSecureStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.Secure.getString(cr, k);
            return v == null ? def : v;
        } catch (Throwable ignored) { return def; }
    }

    static int parseColor(String h, int d) {
        try { return Color.parseColor(h); } catch (Throwable ignored) { return d; }
    }
}
