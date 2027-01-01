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
    static final int PAGE_LOCATION = 19;
    static final int PAGE_ACCESSIBILITY = 20;
    static final int PAGE_DEVICE_CARE = 21;
    static final int PAGE_VPN = 22;
    static final int PAGE_APN = 23;
    static final int PAGE_WIFI_DIRECT = 24;
    static final int PAGE_DEFAULT_APPS = 25;
    static final int PAGE_APP_NOTIFS = 26;
    static final int PAGE_RUNNING_SERVICES = 27;
    static final int PAGE_DICTIONARY = 28;
    static final int PAGE_SCREEN_LOCK = 29;
    static final int PAGE_WIFI = 30;
    static final int PAGE_MOBILE = 31;
    static final int PAGE_HOTSPOT = 32;
    static final int PAGE_BT_DETAIL = 33;
    static final int PAGE_SET_PIN = 34;
    static final int PAGE_SET_PASSWORD = 35;
    static final int PAGE_SET_PATTERN = 36;
    static final int PAGE_CONFIRM_LOCK = 37;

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
    private static final int C_LOC = 0xFF7DD9B2;
    private static final int C_A11Y = 0xFF8AB4F8;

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
        l.add(new Item("Network & internet", "Wi-Fi, mobile, hotspot, VPN", "network internet connection", R.drawable.ic_wifi, C_NET, PAGE_NET));
        l.add(new Item("Wi-Fi", "Network & internet", "wifi wireless scan password saved network ssid hidden", R.drawable.ic_wifi, C_NET, PAGE_WIFI));
        l.add(new Item("Wi-Fi Direct", "Wi-Fi", "wifi direct p2p peer", R.drawable.ic_wifi, C_NET, PAGE_WIFI_DIRECT));
        l.add(new Item("Notify for public networks", "Wi-Fi", "wifi public open notification", R.drawable.ic_wifi, C_NET, PAGE_WIFI));
        l.add(new Item("Mobile network", "Network & internet", "mobile data cellular roaming 2g 3g preferred", R.drawable.ic_cell, C_NET, PAGE_MOBILE));
        l.add(new Item("Access Point Names (APN)", "Mobile network", "apn carrier mobile data mms proxy", R.drawable.ic_sim, C_NET, PAGE_APN));
        l.add(new Item("VPN", "Network & internet", "vpn pptp l2tp ipsec profile tunnel", R.drawable.ic_vpn, C_NET, PAGE_VPN));
        l.add(new Item("Airplane mode", "Network & internet", "airplane flight mode offline radios", R.drawable.ic_airplane, C_NET, PAGE_NET));
        l.add(new Item("Hotspot & tethering", "Network & internet", "hotspot tethering usb bluetooth wifi ap ssid wpa2 password", R.drawable.ic_hotspot, C_NET, PAGE_HOTSPOT));
        // Connected devices
        l.add(new Item("Connected devices", "Bluetooth, USB mode", "connected devices bluetooth usb mtp ptp ums", R.drawable.ic_bt, C_BT, PAGE_BT));
        l.add(new Item("Bluetooth", "Connected devices", "bluetooth bt pair scan paired rename discoverable send receive file a2dp hfp", R.drawable.ic_bt, C_BT, PAGE_BT_DETAIL));
        l.add(new Item("USB mode", "Connected devices", "usb mtp ptp mass storage charging cable mode", R.drawable.ic_usb, C_BT, PAGE_BT));
        // Apps
        l.add(new Item("Apps", "Default apps, permissions, cache", "apps applications uninstall force stop cache data permissions app info disable move sd", R.drawable.ic_apps, C_APPS, PAGE_APPS));
        l.add(new Item("Default apps", "Apps", "default home launcher sms phone dialer browser clear defaults", R.drawable.ic_default_apps, C_APPS, PAGE_DEFAULT_APPS));
        l.add(new Item("Move to SD card", "Apps", "move sd card internal storage", R.drawable.ic_sdcard, C_APPS, PAGE_APPS));
        // Notifications
        l.add(new Item("Notifications", "App alerts, QS tiles, status bar", "notifications alerts peek lockscreen led", R.drawable.ic_notifications, C_NOTIF, PAGE_NOTIF));
        l.add(new Item("App notifications", "Notifications", "per app mute block allow notification toggle", R.drawable.ic_notifications, C_NOTIF, PAGE_APP_NOTIFS));
        l.add(new Item("Quick Settings tile editor", "Notifications", "quick settings qs tiles order reorder shade", R.drawable.ic_tune, C_NOTIF, PAGE_NOTIF));
        l.add(new Item("Status bar icon tuner", "Notifications", "status bar icons hide alarm wifi mobile volume", R.drawable.ic_tune, C_NOTIF, PAGE_NOTIF));
        // Device care, Battery, Storage
        l.add(new Item("Device care", "Battery, RAM, storage cleanup", "device care ram memory optimize clean cache battery storage", R.drawable.ic_device_care, C_BATT, PAGE_DEVICE_CARE));
        l.add(new Item("Battery", "Percentage, schedule, usage", "battery power charging voltage temp health percentage status bar", R.drawable.ic_battery, C_BATT, PAGE_BATTERY));
        l.add(new Item("Battery saver & schedule", "Battery", "battery saver low power schedule percent auto off", R.drawable.ic_battery_chg, C_BATT, PAGE_BATTERY));
        l.add(new Item("Battery usage breakdown", "Battery", "battery usage uptime awake deep sleep screen", R.drawable.ic_battery, C_BATT, PAGE_BATTERY));
        l.add(new Item("Storage", "Categories, SD card, Files", "storage disk space images videos audio documents apps sd card mount unmount format free up", R.drawable.ic_storage, C_STOR, PAGE_STORAGE));
        l.add(new Item("SD card mount & format", "Storage", "sd card unmount mount format eject", R.drawable.ic_sdcard, C_STOR, PAGE_STORAGE));
        // Sound & vibration
        l.add(new Item("Sound & vibration", "Volumes, ringtones, haptics", "sound audio volume speaker notification", R.drawable.ic_volume, C_SOUND, PAGE_SOUND));
        l.add(new Item("Notification volume", "Sound & vibration", "notification volume slider stream", R.drawable.ic_notifications, C_SOUND, PAGE_SOUND));
        l.add(new Item("Alarm & ringtone sound", "Sound & vibration", "ringtone notification alarm tone chime audio picker", R.drawable.ic_ringtone, C_SOUND, PAGE_SOUND));
        l.add(new Item("Ring mode", "Sound & vibration", "ring vibrate silent ringer mute", R.drawable.ic_vibrate, C_SOUND, PAGE_SOUND));
        l.add(new Item("Default volume control", "Sound & vibration", "default volume buttons control media ring stream", R.drawable.ic_volume, C_SOUND, PAGE_SOUND));
        l.add(new Item("Touch & haptic feedback", "Sound & vibration", "touch sounds lockscreen sounds haptic dial pad dtmf vibrate", R.drawable.ic_vibrate, C_SOUND, PAGE_SOUND));
        // Display & Lockscreen
        l.add(new Item("Display", "Brightness, timeout, font, wake", "display screen brightness wake plug", R.drawable.ic_display, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Wake on plug", "Display", "wake plug charger screen on", R.drawable.ic_battery_chg, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Auto-rotate screen", "Display & Accessibility", "rotate rotation accelerometer portrait landscape", R.drawable.ic_rotate, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Screen timeout", "Display", "sleep screen timeout off seconds minutes", R.drawable.ic_clock, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Font size", "Display", "font size text scale preview large small", R.drawable.ic_display, C_DISP, PAGE_DISPLAY));
        l.add(new Item("Lockscreen", "Display", "lockscreen clock style stacked bold minimal wallpaper dim tint owner pattern visible", R.drawable.ic_lock, C_DISP, PAGE_LOCKSCREEN));
        // Wallpaper & style
        l.add(new Item("Wallpaper & style", "Colors, icons, drawer blur", "wallpaper style theme accent hex color lavender blue mint lockscreen tint dim", R.drawable.ic_palette, accent, PAGE_STYLE));
        // Security
        l.add(new Item("Security", "Screen lock, auto-lock, admins", "security lock pin password pattern auto lock timeout", R.drawable.ic_security, C_SEC, PAGE_SECURITY));
        l.add(new Item("Screen lock (PIN / Pattern / Password)", "Security", "screen lock pin pattern password swipe none", R.drawable.ic_lock, C_SEC, PAGE_SCREEN_LOCK));
        l.add(new Item("Auto-lock timeout", "Security", "auto lock timeout power button instantly locks", R.drawable.ic_timer, C_SEC, PAGE_SECURITY));
        l.add(new Item("Unknown sources", "Security", "unknown sources sideload apk install", R.drawable.ic_security, C_SEC, PAGE_SECURITY));
        l.add(new Item("Device administrators", "Security", "device admin administrators policy", R.drawable.ic_security, C_SEC, PAGE_SECURITY));
        // Location & Accessibility
        l.add(new Item("Location", "GPS, mode, assisted GPS", "location gps high accuracy battery saving device only agps", R.drawable.ic_location, C_LOC, PAGE_LOCATION));
        l.add(new Item("Accessibility", "Touch delay, services, audio", "accessibility touch hold delay services mono audio balance headphones power button ends call auto rotate", R.drawable.ic_accessibility, C_A11Y, PAGE_ACCESSIBILITY));
        l.add(new Item("Audio balance (L / R)", "Accessibility", "audio balance left right headphones bluetooth aux mono", R.drawable.ic_headphones, C_A11Y, PAGE_ACCESSIBILITY));
        l.add(new Item("Power button ends call", "Accessibility", "power button ends call hangup decline", R.drawable.ic_accessibility, C_A11Y, PAGE_ACCESSIBILITY));
        l.add(new Item("Touch & hold delay", "Accessibility", "touch hold delay long press timeout short medium long", R.drawable.ic_timer, C_A11Y, PAGE_ACCESSIBILITY));
        // System
        l.add(new Item("System", "Languages, keyboards, date, dev", "system settings options", R.drawable.ic_settings, C_SYS, PAGE_SYSTEM));
        l.add(new Item("Languages & keyboard", "System", "language locale keyboard latinime input method pointer speed spell checker", R.drawable.ic_keyboard, C_SYS, PAGE_LANGUAGES));
        l.add(new Item("Personal dictionary", "Languages & keyboard", "dictionary words add delete", R.drawable.ic_keyboard, C_SYS, PAGE_DICTIONARY));
        l.add(new Item("Date & time", "System", "date time timezone 24 hour auto clock gmt", R.drawable.ic_clock, C_SYS, PAGE_DATETIME));
        l.add(new Item("Developer options", "System", "developer usb debugging adb stay awake animation scale touches gpu hw overlay background process limit", R.drawable.ic_code, C_SYS, PAGE_DEVELOPER));
        l.add(new Item("Running services", "Developer options", "running services memory ram stop process", R.drawable.ic_memory, C_SYS, PAGE_RUNNING_SERVICES));
        l.add(new Item("Reset options", "System", "reset network app preferences factory wipe erase", R.drawable.ic_restart, C_SYS, PAGE_RESET));
        // About
        l.add(new Item("About phone", "Device name, GT-S5570I, Android 4.4.4", "about phone model device name kernel ip mac ram tls ca certs build number developer unlock", R.drawable.ic_about, C_ABOUT, PAGE_ABOUT));
        l.add(new Item("Device name", "About phone", "device name edit rename bluetooth hotspot", R.drawable.ic_about, C_ABOUT, PAGE_ABOUT));
        l.add(new Item("Build number", "About phone", "build number tap 7 unlock developer", R.drawable.ic_code, C_ABOUT, PAGE_ABOUT));
        return l;
    }
}
