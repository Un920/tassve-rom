package com.tassve.phone;

import android.content.Context;
import android.content.SharedPreferences;

/** Shared preferences for TassVE Phone & PhoneSettingsActivity. */
final class PhonePrefs {
    private static final String PREF = "tassve_phone_prefs";

    static final String KEY_SHOW_QD = "show_quick_dial";
    static final String KEY_QD_MODE = "quick_dial_mode"; // 0=favorites only, 1=favorites+top, 2=recent callers
    static final String KEY_GROUP_CALLS = "group_calls";
    static final String KEY_VM_NUMBER = "voicemail_number";
    static final String KEY_VM_NOTIF = "voicemail_notif";
    static final String KEY_QR_PREFIX = "quick_reply_";
    static final String KEY_SD_NUM = "speed_dial_num_";
    static final String KEY_SD_NAME = "speed_dial_name_";

    // System settings keys shared with Dialer.apk & SystemUI.apk
    static final String SYS_VOL_ANSWER = "tassve_vol_answer";
    static final String SYS_POWER_DECLINE = "tassve_power_decline";

    static final String[] DEFAULT_REPLIES = {
        "Can't talk now. What's up?",
        "I'll call you right back.",
        "I'm on my way.",
        "Can't talk now. Call me later?"
    };

    private PhonePrefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static boolean showQuickDial(Context c) { return sp(c).getBoolean(KEY_SHOW_QD, true); }
    static void setShowQuickDial(Context c, boolean v) { sp(c).edit().putBoolean(KEY_SHOW_QD, v).apply(); }

    static int quickDialMode(Context c) { return sp(c).getInt(KEY_QD_MODE, 1); }
    static void setQuickDialMode(Context c, int m) { sp(c).edit().putInt(KEY_QD_MODE, m).apply(); }

    static boolean groupCalls(Context c) { return sp(c).getBoolean(KEY_GROUP_CALLS, true); }
    static void setGroupCalls(Context c, boolean v) { sp(c).edit().putBoolean(KEY_GROUP_CALLS, v).apply(); }

    /** Allows empty string so user can fully unset voicemail number. */
    static String voicemailNumber(Context c) {
        if (!sp(c).contains(KEY_VM_NUMBER)) return "*86";
        String s = sp(c).getString(KEY_VM_NUMBER, "");
        return s == null ? "" : s.trim();
    }
    static void setVoicemailNumber(Context c, String n) {
        sp(c).edit().putString(KEY_VM_NUMBER, n != null ? n.trim() : "").apply();
    }

    static boolean voicemailNotif(Context c) { return sp(c).getBoolean(KEY_VM_NOTIF, true); }
    static void setVoicemailNotif(Context c, boolean v) { sp(c).edit().putBoolean(KEY_VM_NOTIF, v).apply(); }

    static String speedDialNumber(Context c, int digit) {
        String s = sp(c).getString(KEY_SD_NUM + digit, "");
        return s == null ? "" : s.trim();
    }
    static String speedDialName(Context c, int digit) {
        String s = sp(c).getString(KEY_SD_NAME + digit, "");
        return s == null ? "" : s.trim();
    }
    static void setSpeedDial(Context c, int digit, String name, String number) {
        sp(c).edit()
                .putString(KEY_SD_NAME + digit, name != null ? name.trim() : "")
                .putString(KEY_SD_NUM + digit, number != null ? number.trim() : "")
                .apply();
    }
    static void clearSpeedDial(Context c, int digit) {
        sp(c).edit().remove(KEY_SD_NAME + digit).remove(KEY_SD_NUM + digit).apply();
    }

    static String quickReply(Context c, int idx) {
        String s = sp(c).getString(KEY_QR_PREFIX + idx, DEFAULT_REPLIES[idx]);
        return (s == null || s.trim().length() == 0) ? DEFAULT_REPLIES[idx] : s.trim();
    }
    static void setQuickReply(Context c, int idx, String msg) {
        sp(c).edit().putString(KEY_QR_PREFIX + idx, msg != null ? msg.trim() : DEFAULT_REPLIES[idx]).apply();
    }

    static String quickDialModeLabel(int mode) {
        if (mode == 0) return "Favorites only";
        if (mode == 2) return "Recent callers";
        return "Favorites & top contacts";
    }
}
