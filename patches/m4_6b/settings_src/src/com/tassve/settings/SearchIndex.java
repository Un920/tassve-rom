package com.tassve.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Instant live search index covering every Pixel M3 category and sub-setting. */
final class SearchIndex {
    static final int PAGE_HOME = 0;
    static final int PAGE_NET = 1;
    static final int PAGE_BT = 2;
    static final int PAGE_APPS = 3;
    static final int PAGE_APP_INFO = 4;
    static final int PAGE_NOTIF = 5;
    static final int PAGE_BATTERY = 6;
    static final int PAGE_STORAGE = 7;
    static final int PAGE_SOUND = 8;
    static final int PAGE_DISPLAY = 9;
    static final int PAGE_LOCKSCREEN = 10;
    static final int PAGE_STYLE = 11;
    static final int PAGE_SECURITY = 12;
    static final int PAGE_SYSTEM = 13;
    static final int PAGE_LANGUAGES = 14;
    static final int PAGE_DATETIME = 15;
    static final int PAGE_DEVELOPER = 16;
    static final int PAGE_RESET = 17;
    static final int PAGE_ABOUT = 18;

    static final class Item {
        final String title, sub, keywords;
        final int iconRes, badgeCol, page;
        Item(String t, String s, String k, int i, int b, int p) {
            title = t; sub = s; keywords = k.toLowerCase(Locale.US);
            iconRes = i; badgeCol = b; page = p;
        }
    }

    private static final int C_NET = 0xFF8AB4F8;
    private static final int C_BT = 0xFF7DD9B2;
    private static final int C_APPS = 0xFFFFB4AB;
    private static final int C_NOTIF = 0xFFF2B8D4;
    private static final int C_BATT = 0xFFA6DA95;
    private static final int C_STOR = 0xFFF5C36B;
    private static final int C_SOUND = 0xFFC6A0F6;
    private static final int C_DISP = 0xFF89DCEB;
    private static final int C_SEC = 0xFFF28B82;
    private static final int C_SYS = 0xFFB5B0C0;
    private static final int C_ABOUT = 0xFF9FB4CC;

    static List<Item> search(String query, int accent) {
        String q = query.trim().toLowerCase(Locale.US);
        List<Item> all = build(accent);
        List<Item> out = new ArrayList<Item>();
        for (Item it : all) {
            if (it.title.toLowerCase(Locale.US).contains(q)
                    || it.sub.toLowerCase(Locale.US).contains(q)
                    || it.keywords.contains(q)) {
                out.add(it);
            }
        }
        return out;
    }

    private static List<Item> build(int accent) {
        List<Item> l = new ArrayList<Item>();
        // Network & internet
        l.add(new Item("Network & internet", "Wi-Fi, mobile, airplane", "network internet connection", R.drawable.ic_wifi, C_NET, PAGE_NET));
        l.add(new Item("Wi-Fi", "Network & internet", "wifi wireless scan password saved network ssid", R.drawable.ic_wifi, C_NET, PAGE_NET));
        l.add(new Item("Mobile network", "Network & internet", "mobile data cellular roaming 2g 3g preferred apn", R.drawable.ic_cell, C_NET, PAGE_NET));
        l.add(new Item("Airplane mode", "Network & internet", "airplane flight mode offline radios", R.drawable.ic_airplane, C_NET, PAGE_NET));
        l.add(new Item("Hotspot & tethering", "Network & internet", "hotspot tethering usb wifi ap share", R.drawable.ic_hotspot, C_NET, PAGE_NET));
        // Connected devices
        l.add(new Item("Connected devices", "Bluetooth, USB", "connected devices bluetooth usb", R.drawable.ic_bt, C_BT, PAGE_BT));
        l.add(new Item("Bluetooth", "Connected devices", "bluetooth bt pair scan paired devices", R.drawable.ic_bt, C_BT, PAGE_BT));
        l.add(new Item("USB connection", "Connected devices", "usb mtp charging storage cable", R.drawable.ic_usb, C_BT, PAGE_BT));
        // Apps
        l.add(new Item("Apps", "Installed apps & permissions", "apps applications uninstall force stop cache data permissions app info disable", R.drawable.ic_apps, C_APPS, PAGE_APPS));
        l.add(new Item("App info & cache", "Apps", "clear cache clear data storage permissions", R.drawable.ic_apps, C_APPS, PAGE_APPS));
        // Notifications
        l.add(new Item("Notifications", "QS tiles, status bar", "notifications alerts peek lockscreen led", R.drawable.ic_notifications, C_NOTIF, PAGE_NOTIF));
        l.add(new Item("Quick Settings tile editor", "Notifications", "quick settings qs tiles order reorder shade", R.drawable.ic_tune, C_NOTIF, PAGE_NOTIF));
        l.add(new Item("Status bar icon tuner", "Notifications", "status bar icons hide alarm wifi mobile volume", R.drawable.ic_tune, C_NOTIF, PAGE_NOTIF));
        // Battery
        l.add(new Item("Battery", "Level, health, battery saver", "battery power charging voltage temp health ram", R.drawable.ic_battery, C_BATT, PAGE_BATTERY));
        l.add(new Item("Battery saver", "Battery", "battery saver low power animation 0x", R.drawable.ic_battery_chg, C_BATT, PAGE_BATTERY));
        // Storage
        l.add(new Item("Storage", "Usage breakdown & cache", "storage disk space memory data system sdcard cache free", R.drawable.ic_storage, C_STOR, PAGE_STORAGE));
        l.add(new Item("Clear cached data", "Storage", "clear cache free space cleanup", R.drawable.ic_delete, C_STOR, PAGE_STORAGE));
        // Sound & vibration
        l.add(new Item("Sound & vibration", "Volumes, ringtones, haptics", "sound audio volume speaker", R.drawable.ic_volume, C_SOUND, PAGE_SOUND));
        l.add(new Item("Ring mode", "Sound & vibration", "ring vibrate silent ringer mute", R.drawable.ic_vibrate, C_SOUND, PAGE_SOUND));
        l.add(new Item("Media & call volume", "Sound & vibration", "media music call voice ring alarm volume slider", R.drawable.ic_volume, C_SOUND, PAGE_SOUND));
        l.add(new Item("Ringtone & notification sound", "Sound & vibration", "ringtone notification tone chime audio picker", R.drawable.ic_ringtone, C_SOUND, PAGE_SOUND));
        l.add(new Item("Touch & haptic feedback", "Sound & vibration", "touch sounds lockscreen sounds haptic dial pad dtmf vibrate", R.drawable.ic_vibrate, C_SOUND, PAGE_SOUND));
        // Display & Lockscreen
        l.add(new Item("Display", "Brightness, timeout, font", "display screen brightness", R.drawable.ic_display, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Auto-rotate screen", "Display", "rotate rotation accelerometer portrait landscape", R.drawable.ic_rotate, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Screen timeout", "Display", "sleep screen timeout off seconds minutes", R.drawable.ic_clock, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Font size", "Display", "font size text scale preview large small", R.drawable.ic_display, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Lockscreen", "Display", "lockscreen clock style stacked bold minimal wallpaper dim tint owner", R.drawable.ic_lock, C_DISP, PAGE_LOCKSCREEN));
        // Wallpaper & style
        l.add(new Item("Wallpaper & style", "Colors, icons, drawer blur", "wallpaper style theme accent hex color lavender blue mint", R.drawable.ic_palette, accent, PAGE_STYLE));
        l.add(new Item("Change wallpaper", "Wallpaper & style", "wallpaper background picker photo", R.drawable.ic_palette, accent, PAGE_STYLE));
        l.add(new Item("Icon shape & themed icons", "Wallpaper & style", "icon shape circle squircle square themed monochrome", R.drawable.ic_apps, accent, PAGE_STYLE));
        l.add(new Item("Frosted drawer blur & tint", "Wallpaper & style", "blur frosted drawer dock tint search bar", R.drawable.ic_tune, accent, PAGE_STYLE));
        l.add(new Item("Reset Mini Pixel defaults", "Wallpaper & style", "reset defaults lavender theme", R.drawable.ic_restart, accent, PAGE_STYLE));
        // Security
        l.add(new Item("Security", "Screen lock, unknown sources", "security lock pin password pattern", R.drawable.ic_security, C_SEC, PAGE_SECURITY));
        l.add(new Item("Unknown sources", "Security", "unknown sources sideload apk install", R.drawable.ic_security, C_SEC, PAGE_SECURITY));
        l.add(new Item("Make passwords visible", "Security", "passwords visible show text", R.drawable.ic_lock, C_SEC, PAGE_SECURITY));
        l.add(new Item("Device administrators", "Security", "device admin administrators policy", R.drawable.ic_security, C_SEC, PAGE_SECURITY));
        // System
        l.add(new Item("System", "Languages, date, developer", "system settings options", R.drawable.ic_settings, C_SYS, PAGE_SYSTEM));
        l.add(new Item("Languages & input", "System", "language locale keyboard latinime input method", R.drawable.ic_language, C_SYS, PAGE_LANGUAGES));
        l.add(new Item("Date & time", "System", "date time timezone 24 hour auto clock", R.drawable.ic_clock, C_SYS, PAGE_DATETIME));
        l.add(new Item("Developer options", "System", "developer usb debugging adb stay awake animation scale touches gpu hw overlay background process limit", R.drawable.ic_code, C_SYS, PAGE_DEVELOPER));
        l.add(new Item("Animation scales", "Developer options", "animation scale window transition animator speed 0x 0.5x 1x 2x", R.drawable.ic_code, C_SYS, PAGE_DEVELOPER));
        l.add(new Item("Reset options", "System", "reset network app preferences factory wipe erase", R.drawable.ic_restart, C_SYS, PAGE_RESET));
        // About
        l.add(new Item("About phone", "GT-S5570I · Android 4.4.4", "about phone model device kernel ip mac ram tls ca certs build number developer unlock", R.drawable.ic_about, C_ABOUT, PAGE_ABOUT));
        l.add(new Item("Build number", "About phone", "build number tap 7 unlock developer", R.drawable.ic_code, C_ABOUT, PAGE_ABOUT));
        return l;
    }
}
