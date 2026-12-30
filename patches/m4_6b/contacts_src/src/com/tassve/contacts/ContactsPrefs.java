package com.tassve.contacts;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistent preferences and formatting helpers for TassVE Contacts.
 */
final class ContactsPrefs {
    private static final String PREF_NAME = "tassve_contacts_prefs";

    static final int SORT_FIRST = 0;
    static final int SORT_LAST = 1;

    static final int FORMAT_FIRST_FIRST = 0;
    static final int FORMAT_LAST_FIRST = 1;

    static final int PHONETIC_HIDE = 0;
    static final int PHONETIC_ALWAYS = 1;

    static final int STORAGE_PHONE = 0;
    static final int STORAGE_SIM = 1;

    private static final String K_SORT = "sort_by";
    private static final String K_FORMAT = "name_format";
    private static final String K_PHONETIC = "phonetic_mode";
    private static final String K_STORAGE = "default_storage";
    private static final String K_MY_NAME = "my_info_name";
    private static final String K_MY_PHONE = "my_info_phone";
    private static final String K_MY_EMAIL = "my_info_email";
    private static final String K_MY_ORG = "my_info_org";
    private static final String K_BLOCKED = "blocked_numbers";

    private ContactsPrefs() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    static int sortBy(Context c) { return prefs(c).getInt(K_SORT, SORT_FIRST); }
    static void setSortBy(Context c, int v) { prefs(c).edit().putInt(K_SORT, v).apply(); }
    static String sortByLabel(int v) { return v == SORT_LAST ? "Last name" : "First name"; }

    static int nameFormat(Context c) { return prefs(c).getInt(K_FORMAT, FORMAT_FIRST_FIRST); }
    static void setNameFormat(Context c, int v) { prefs(c).edit().putInt(K_FORMAT, v).apply(); }
    static String nameFormatLabel(int v) { return v == FORMAT_LAST_FIRST ? "Last name first" : "First name first"; }

    static int phoneticMode(Context c) { return prefs(c).getInt(K_PHONETIC, PHONETIC_HIDE); }
    static void setPhoneticMode(Context c, int v) { prefs(c).edit().putInt(K_PHONETIC, v).apply(); }
    static String phoneticModeLabel(int v) { return v == PHONETIC_ALWAYS ? "Always show" : "Hide if empty"; }

    static int defaultStorage(Context c) { return prefs(c).getInt(K_STORAGE, STORAGE_PHONE); }
    static void setDefaultStorage(Context c, int v) { prefs(c).edit().putInt(K_STORAGE, v).apply(); }
    static String defaultStorageLabel(int v) { return v == STORAGE_SIM ? "SIM" : "Phone"; }

    static boolean isSimAvailable(Context c) {
        try {
            TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            return tm != null && tm.getSimState() == TelephonyManager.SIM_STATE_READY;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String myInfoName(Context c) { return prefs(c).getString(K_MY_NAME, ""); }
    static String myInfoPhone(Context c) { return prefs(c).getString(K_MY_PHONE, ""); }
    static String myInfoEmail(Context c) { return prefs(c).getString(K_MY_EMAIL, ""); }
    static String myInfoOrg(Context c) { return prefs(c).getString(K_MY_ORG, ""); }

    static void setMyInfo(Context c, String name, String phone, String email, String org) {
        prefs(c).edit()
                .putString(K_MY_NAME, safe(name))
                .putString(K_MY_PHONE, safe(phone))
                .putString(K_MY_EMAIL, safe(email))
                .putString(K_MY_ORG, safe(org))
                .apply();
    }

    static List<String> blockedNumbers(Context c) {
        String raw = prefs(c).getString(K_BLOCKED, "");
        List<String> out = new ArrayList<String>();
        if (raw == null || raw.length() == 0) return out;
        String[] parts = raw.split("\\n");
        for (String p : parts) {
            String t = p.trim();
            if (t.length() > 0) out.add(t);
        }
        return out;
    }

    static void saveBlockedNumbers(Context c, List<String> list) {
        Set<String> uniq = new LinkedHashSet<String>();
        for (String s : list) {
            String t = safe(s);
            if (t.length() > 0) uniq.add(t);
        }
        StringBuilder sb = new StringBuilder();
        for (String s : uniq) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(s);
        }
        String joined = sb.toString();
        prefs(c).edit().putString(K_BLOCKED, joined).apply();
        try {
            Settings.System.putString(c.getContentResolver(), "tassve_blocked_numbers", joined.replace('\n', ','));
        } catch (Throwable ignored) {}
    }

    static boolean isBlocked(Context c, String phone) {
        String d = normalizeDigits(phone);
        if (d.length() == 0) return false;
        for (String b : blockedNumbers(c)) {
            String bd = normalizeDigits(b);
            if (bd.length() == 0) continue;
            if (d.equals(bd) || (d.length() >= 7 && bd.length() >= 7 && (d.endsWith(bd) || bd.endsWith(d)))) {
                return true;
            }
        }
        return false;
    }

    static void addBlocked(Context c, String phone) {
        String t = safe(phone);
        if (t.length() == 0) return;
        List<String> list = blockedNumbers(c);
        if (!isBlocked(c, t)) {
            list.add(t);
            saveBlockedNumbers(c, list);
        }
    }

    static void removeBlocked(Context c, String phone) {
        String target = normalizeDigits(phone);
        List<String> list = blockedNumbers(c);
        List<String> next = new ArrayList<String>();
        for (String s : list) {
            if (target.length() > 0 ? !normalizeDigits(s).equals(target) : !s.equals(phone)) {
                next.add(s);
            }
        }
        saveBlockedNumbers(c, next);
    }

    static String formatDisplayName(String given, String family, String fallback, int formatMode) {
        String g = safe(given);
        String f = safe(family);
        if (g.length() > 0 && f.length() > 0) {
            return formatMode == FORMAT_LAST_FIRST ? (f + ", " + g) : (g + " " + f);
        }
        if (g.length() > 0) return g;
        if (f.length() > 0) return f;
        return safe(fallback);
    }

    static String sortKey(String given, String family, String fallback, int sortMode) {
        String g = safe(given);
        String f = safe(family);
        String fb = safe(fallback);
        if (sortMode == SORT_LAST) {
            if (f.length() > 0) return f + " " + g + " " + fb;
            if (fb.length() > 0) {
                int sp = fb.lastIndexOf(' ');
                if (sp >= 0 && sp < fb.length() - 1) {
                    return fb.substring(sp + 1) + " " + fb.substring(0, sp);
                }
            }
        }
        if (g.length() > 0) return g + " " + f + " " + fb;
        return fb.length() > 0 ? fb : f;
    }

    static String normalizeDigits(String phone) {
        if (phone == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < phone.length(); i++) {
            char ch = phone.charAt(i);
            if (ch >= '0' && ch <= '9') sb.append(ch);
        }
        return sb.toString();
    }

    static String matchKey(String phone) {
        String d = normalizeDigits(phone);
        if (d.length() > 7) return d.substring(d.length() - 7);
        return d;
    }

    private static String safe(String s) {
        return s != null ? s.trim() : "";
    }
}
