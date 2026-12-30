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

    static String voicemailNumber(Context c) {
        String s = sp(c).getString(KEY_VM_NUMBER, "*86");
        return (s == null || s.trim().length() == 0) ? "*86" : s.trim();
    }
    static void setVoicemailNumber(Context c, String n) {
        sp(c).edit().putString(KEY_VM_NUMBER, n != null ? n.trim() : "*86").apply();
    }

    static boolean voicemailNotif(Context c) { return sp(c).getBoolean(KEY_VM_NOTIF, true); }
    static void setVoicemailNotif(Context c, boolean v) { sp(c).edit().putBoolean(KEY_VM_NOTIF, v).apply(); }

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
