package com.tassve.launcher;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.provider.Settings;

/**
 * Reads Mini Pixel customization keys from Settings.System and listens live
 * for com.tassve.ACTION_THEME_CHANGED broadcasts with zero reboot overhead.
 */
final class ThemeManager {
    static final String ACTION_THEME_CHANGED = "com.tassve.ACTION_THEME_CHANGED";

    static final String KEY_ACCENT_COLOR = "tassve_accent_color";
    static final String KEY_ACCENT_ON_COLOR = "tassve_accent_on_color";
    static final String KEY_ICON_SHAPE = "tassve_icon_shape";
    static final String KEY_THEMED_ICONS = "tassve_themed_icons";
    static final String KEY_SHOW_SEARCH_BAR = "tassve_show_search_bar";
    static final String KEY_DRAWER_BLUR = "tassve_drawer_blur";
    static final String KEY_BLUR_TINT = "tassve_blur_tint";
    static final String KEY_CLOCK_STYLE = "tassve_clock_widget_style";

    static final String DEFAULT_ACCENT = "#D0BCFF";
    static final String DEFAULT_ACCENT_ON = "#381E72";
    static final String DEFAULT_SHAPE = "squircle";
    static final String DEFAULT_CLOCK = "stacked";

    // Fixed Mini Pixel dark surface & ink tokens (docs/m4_design_system.md)
    static final int SURFACE_WINDOW = 0xFF121116;
    static final int SURFACE_CARD = 0xFF1D1B24;
    static final int SURFACE_PILL = 0xFF2B2933;
    static final int OUTLINE_DIVIDER = 0xFF3A3746;
    static final int OUTLINE_GLASS = 0x38FFFFFF;
    static final int INK_PRIMARY = 0xFFF4EFF4;
    static final int INK_SECONDARY = 0xFFB5B0C0;
    static final int INK_HINT = 0xFF847F90;

    interface Listener {
        void onThemeChanged(ThemeManager theme);
    }

    int accentColor = Color.parseColor(DEFAULT_ACCENT);
    int accentOnColor = Color.parseColor(DEFAULT_ACCENT_ON);
    String iconShape = DEFAULT_SHAPE;
    boolean themedIcons = false;
    boolean showSearchBar = false;
    boolean drawerBlur = true;
    int blurTint = 0; // 0..80 (default 0 = pure blur only, zero dark tint)
    String clockWidgetStyle = DEFAULT_CLOCK;

    private final Context mContext;
    private final Listener mListener;
    private boolean mRegistered = false;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reload(intent);
            if (mListener != null) {
                mListener.onThemeChanged(ThemeManager.this);
            }
        }
    };

    ThemeManager(Context context, Listener listener) {
        mContext = context.getApplicationContext();
        mListener = listener;
        reload(null);
    }

    void register() {
        if (!mRegistered) {
            IntentFilter f = new IntentFilter(ACTION_THEME_CHANGED);
            mContext.registerReceiver(mReceiver, f);
            mRegistered = true;
        }
    }

    void unregister() {
        if (mRegistered) {
            try {
                mContext.unregisterReceiver(mReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mRegistered = false;
        }
    }

    void reload(Intent extraIntent) {
        ContentResolver cr = mContext.getContentResolver();

        String acc = getString(cr, KEY_ACCENT_COLOR, DEFAULT_ACCENT);
        String accOn = getString(cr, KEY_ACCENT_ON_COLOR, DEFAULT_ACCENT_ON);
        String shape = getString(cr, KEY_ICON_SHAPE, DEFAULT_SHAPE);
        int themed = getInt(cr, KEY_THEMED_ICONS, 0);
        int search = getInt(cr, KEY_SHOW_SEARCH_BAR, 0);
        int blur = getInt(cr, KEY_DRAWER_BLUR, 1);
        int tint = getInt(cr, KEY_BLUR_TINT, 0);
        String clock = getString(cr, KEY_CLOCK_STYLE, DEFAULT_CLOCK);

        if (extraIntent != null) {
            if (extraIntent.hasExtra("accent_color")) {
                String v = extraIntent.getStringExtra("accent_color");
                if (v != null && v.length() > 0) acc = v;
            }
            if (extraIntent.hasExtra("accent_on_color")) {
                String v = extraIntent.getStringExtra("accent_on_color");
                if (v != null && v.length() > 0) accOn = v;
            }
            if (extraIntent.hasExtra("icon_shape")) {
                String v = extraIntent.getStringExtra("icon_shape");
                if (v != null && v.length() > 0) shape = v;
            }
            if (extraIntent.hasExtra("themed_icons")) {
                themed = extraIntent.getIntExtra("themed_icons", themed);
            }
            if (extraIntent.hasExtra("show_search_bar")) {
                search = extraIntent.getIntExtra("show_search_bar", search);
            }
            if (extraIntent.hasExtra("drawer_blur")) {
                blur = extraIntent.getIntExtra("drawer_blur", blur);
            }
            if (extraIntent.hasExtra("blur_tint")) {
                tint = extraIntent.getIntExtra("blur_tint", tint);
            }
            if (extraIntent.hasExtra("clock_widget_style")) {
                String v = extraIntent.getStringExtra("clock_widget_style");
                if (v != null && v.length() > 0) clock = v;
            }
        }

        accentColor = parseColorSafe(acc, DEFAULT_ACCENT);
        accentOnColor = parseColorSafe(accOn, DEFAULT_ACCENT_ON);
        iconShape = sanitizeShape(shape);
        themedIcons = themed != 0;
        showSearchBar = search != 0;
        drawerBlur = blur != 0;
        blurTint = Math.max(0, Math.min(80, tint));
        clockWidgetStyle = sanitizeClock(clock);
    }

    /** Returns a subtle dark tonal tint blended with the active accent color. */
    int accentTonalSurface(int baseColor, float accentWeight) {
        int br = Color.red(baseColor);
        int bg = Color.green(baseColor);
        int bb = Color.blue(baseColor);
        int ar = Color.red(accentColor);
        int ag = Color.green(accentColor);
        int ab = Color.blue(accentColor);
        float inv = 1.0f - accentWeight;
        return Color.rgb(
                Math.round(br * inv + ar * accentWeight),
                Math.round(bg * inv + ag * accentWeight),
                Math.round(bb * inv + ab * accentWeight)
        );
    }

    int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    void setClockWidgetStyle(String style) {
        String clean = sanitizeClock(style);
        try {
            Settings.System.putString(mContext.getContentResolver(), KEY_CLOCK_STYLE, clean);
        } catch (SecurityException ignored) {
        }
        clockWidgetStyle = clean;
        Intent b = new Intent(ACTION_THEME_CHANGED);
        b.putExtra("clock_widget_style", clean);
        mContext.sendBroadcast(b);
    }

    private static String getString(ContentResolver cr, String key, String def) {
        String v = Settings.System.getString(cr, key);
        return (v == null || v.length() == 0) ? def : v.trim();
    }

    private static int getInt(ContentResolver cr, String key, int def) {
        try {
            String v = Settings.System.getString(cr, key);
            if (v == null || v.length() == 0) return def;
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int parseColorSafe(String hex, String fallback) {
        try {
            if (hex.startsWith("#")) return Color.parseColor(hex);
            return Color.parseColor("#" + hex);
        } catch (Exception e) {
            return Color.parseColor(fallback);
        }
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
