package com.tassve.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Ensures TassVE's Material You dark wallpaper persists as the default on boot
 * unless the user has explicitly selected a custom wallpaper.
 */
public final class BootWallpaperReceiver extends BroadcastReceiver {
    static final String PREFS = "tassve_launcher_prefs";
    static final String KEY_WP_NAME = "active_wallpaper_name";
    static final String KEY_WP_CUSTOM = "custom_wallpaper_set";
    static final String DEFAULT_WP = "wp_pixel_lavender";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_WP_CUSTOM, false)) {
            return;
        }
        String name = prefs.getString(KEY_WP_NAME, DEFAULT_WP);
        if (name == null || name.length() == 0) name = DEFAULT_WP;
        WallpaperBlurHelper helper = new WallpaperBlurHelper(context);
        helper.applyBundledWallpaper(name);
        helper.release();
    }
}
