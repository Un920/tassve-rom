package com.tassve.calculator;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Lightweight SharedPreferences-backed calculation history store (max 40 items).
 * Uses unit/record separators so no JSON library is needed on API 19.
 */
final class HistoryStore {
    static final class Entry {
        final String formula;
        final String result;
        final long ts;

        Entry(String formula, String result, long ts) {
            this.formula = formula;
            this.result = result;
            this.ts = ts;
        }
    }

    private static final String PREF = "calc_history";
    private static final String KEY_ITEMS = "items";
    private static final String REC_SEP = "\u001e";
    private static final String FLD_SEP = "\u001f";
    private static final int MAX_ENTRIES = 40;

    private final SharedPreferences mPrefs;
    private final ArrayList<Entry> mEntries = new ArrayList<Entry>();

    HistoryStore(Context ctx) {
        mPrefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        load();
    }

    ArrayList<Entry> entries() { return mEntries; }

    void add(String formula, String result) {
        if (formula == null || result == null || formula.length() == 0) return;
        mEntries.add(0, new Entry(formula, result, System.currentTimeMillis()));
        while (mEntries.size() > MAX_ENTRIES) mEntries.remove(mEntries.size() - 1);
        save();
    }

    void clear() {
        mEntries.clear();
        mPrefs.edit().remove(KEY_ITEMS).apply();
    }

    private void load() {
        mEntries.clear();
        String raw = mPrefs.getString(KEY_ITEMS, "");
        if (raw == null || raw.length() == 0) return;
        String[] recs = raw.split(REC_SEP);
        for (String r : recs) {
            String[] parts = r.split(FLD_SEP);
            if (parts.length == 3) {
                try {
                    long ts = Long.parseLong(parts[2]);
                    mEntries.add(new Entry(parts[0], parts[1], ts));
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    private void save() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < mEntries.size(); i++) {
            Entry e = mEntries.get(i);
            if (i > 0) sb.append(REC_SEP);
            sb.append(e.formula).append(FLD_SEP).append(e.result).append(FLD_SEP).append(e.ts);
        }
        mPrefs.edit().putString(KEY_ITEMS, sb.toString()).apply();
    }

    static String dateLabel(long ts) {
        Calendar now = Calendar.getInstance();
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(ts);
        if (sameDay(now, cal)) return "Today";
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(now, cal)) return "Yesterday";
        return new SimpleDateFormat("MMM d", Locale.US).format(new Date(ts));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
