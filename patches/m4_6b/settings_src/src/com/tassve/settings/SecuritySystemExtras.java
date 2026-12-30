package com.tassve.settings;

import android.app.AlarmManager;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Settings;
import android.provider.UserDictionary;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Extra M4.7G native M3 system screens:
 *  - Real Screen Lock setup: None / Swipe / Pattern / PIN / Password via LockPatternUtils (Item 26)
 *  - Personal Dictionary CRUD via UserDictionary.Words (Item 28)
 *  - Full searchable Timezone picker over all TimeZone.getAvailableIDs() (Item 29)
 */
final class SecuritySystemExtras {
    private static Object newLockPatternUtils(Context ctx) {
        try {
            Class<?> cls = Class.forName("com.android.internal.widget.LockPatternUtils");
            Constructor<?> ctor = cls.getConstructor(Context.class);
            return ctor.newInstance(ctx);
        } catch (Throwable ignored) { return null; }
    }

    static String currentLockStatus(Context ctx) {
        int lockDisabled = SettingsStore.getSecureInt(ctx.getContentResolver(), "lockscreen.disabled", 0);
        Object lpu = newLockPatternUtils(ctx);
        if (lpu != null) {
            try {
                boolean hasPat = Boolean.TRUE.equals(lpu.getClass().getMethod("isLockPatternEnabled").invoke(lpu));
                boolean hasPwd = Boolean.TRUE.equals(lpu.getClass().getMethod("isLockPasswordEnabled").invoke(lpu));
                int q = (Integer) lpu.getClass().getMethod("getKeyguardStoredPasswordQuality").invoke(lpu);
                if (hasPat) return "Pattern";
                if (hasPwd) return q >= 262144 ? "Password" : "PIN";
            } catch (Throwable ignored) {}
        }
        return lockDisabled != 0 ? "None" : "Swipe";
    }

    private static void clearLock(SettingsActivity act) {
        Object lpu = newLockPatternUtils(act);
        if (lpu != null) {
            try { lpu.getClass().getMethod("clearLock", boolean.class).invoke(lpu, false); } catch (Throwable ignored) {}
        }
    }

    private static void setLockDisabled(SettingsActivity act, boolean dis) {
        act.mStore.putSecureInt("lockscreen.disabled", dis ? 1 : 0);
        Object lpu = newLockPatternUtils(act);
        if (lpu != null) {
            try { lpu.getClass().getMethod("setLockScreenDisabled", boolean.class).invoke(lpu, dis); } catch (Throwable ignored) {}
        }
    }

    private static boolean savePassword(SettingsActivity act, String pwd, int quality) {
        Object lpu = newLockPatternUtils(act);
        if (lpu == null) return false;
        try {
            clearLock(act);
            setLockDisabled(act, false);
            Method m = lpu.getClass().getMethod("saveLockPassword", String.class, int.class);
            m.invoke(lpu, pwd, quality);
            act.mStore.putSecureInt("lockscreen.password_type", quality);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static boolean savePattern(SettingsActivity act, List<Integer> cells) {
        Object lpu = newLockPatternUtils(act);
        if (lpu == null) return false;
        try {
            Class<?> cellCls = Class.forName("com.android.internal.widget.LockPatternView$Cell");
            Method of = cellCls.getMethod("of", int.class, int.class);
            List<Object> pat = new ArrayList<Object>();
            for (int idx : cells) pat.add(of.invoke(null, idx / 3, idx % 3));
            clearLock(act);
            setLockDisabled(act, false);
            lpu.getClass().getMethod("saveLockPattern", List.class).invoke(lpu, pat);
            act.mStore.putSecureInt("lockscreen.password_type", 65536);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    static void renderScreenLock(final SettingsActivity act, LinearLayout content) {
        String cur = currentLockStatus(act);
        M3Ui.addSectionHeader(act, content, "Current: " + cur, act.mStore.accent, act.mBold);

        M3Ui.Group g = new M3Ui.Group(act);
        g.add(M3Ui.makeRow(act, "None", "Unlock straight to Home", R.drawable.ic_lock,
                "None".equals(cur) ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        clearLock(act);
                        setLockDisabled(act, true);
                        act.toast("Screen lock set to None");
                        act.renderKeepScroll();
                    }
                }));
        g.add(M3Ui.makeRow(act, "Swipe", "No security · swipe up to unlock", R.drawable.ic_lock,
                "Swipe".equals(cur) ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        clearLock(act);
                        setLockDisabled(act, false);
                        act.toast("Screen lock set to Swipe");
                        act.renderKeepScroll();
                    }
                }));
        g.add(M3Ui.makeRow(act, "Pattern", "Draw a 3×3 unlock pattern", R.drawable.ic_pattern,
                "Pattern".equals(cur) ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showPatternSetup(act, content); }
                }));
        g.add(M3Ui.makeRow(act, "PIN", "4 or more digits", R.drawable.ic_pin,
                "PIN".equals(cur) ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showPinPasswordSetup(act, true); }
                }));
        g.add(M3Ui.makeRow(act, "Password", "4 or more characters", R.drawable.ic_password,
                "Password".equals(cur) ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showPinPasswordSetup(act, false); }
                }));
        M3Ui.addGroup(content, g);

        // Pattern visibility & Lockscreen customization link
        boolean patVis = SettingsStore.getSecureInt(act.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;
        M3Ui.Group opt = new M3Ui.Group(act);
        opt.add(M3Ui.makeToggleRow(act, "Make pattern visible", "Show connecting line on lockscreen",
                patVis, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        act.mStore.putSecureInt("lock_pattern_visible_pattern", on ? 1 : 0);
                        act.mStore.putSysInt("lock_pattern_visible_pattern", on ? 1 : 0);
                        Object lpu = newLockPatternUtils(act);
                        if (lpu != null) {
                            try { lpu.getClass().getMethod("setVisiblePatternEnabled", boolean.class).invoke(lpu, on); }
                            catch (Throwable ignored) {}
                        }
                    }
                }));
        opt.add(M3Ui.makeRow(act, "Lockscreen clock & style", "Clock style, dim tint, owner text",
                R.drawable.ic_palette, act.mStore.accent, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_LOCKSCREEN, true); }
                }));
        M3Ui.addGroup(content, opt);
    }

    private static void showPinPasswordSetup(final SettingsActivity act, final boolean isPin) {
        final String kind = isPin ? "PIN" : "Password";
        final String hint = isPin ? "At least 4 digits" : "At least 4 characters";
        M3Dialog.showTextInput(act, "Set " + kind, hint, "", true, "Next", act.mStore.accent,
                new M3Dialog.OnText() {
                    @Override public void onSubmit(final String first) {
                        if (first.length() < 4 || (isPin && !first.matches("[0-9]+"))) {
                            act.toast(isPin ? "Use 4+ digits only" : "Use 4+ characters");
                            return;
                        }
                        M3Dialog.showTextInput(act, "Confirm " + kind, "Re-enter " + kind.toLowerCase(Locale.US),
                                "", true, "Save", act.mStore.accent, new M3Dialog.OnText() {
                                    @Override public void onSubmit(String second) {
                                        if (!first.equals(second)) {
                                            act.toast(kind + "s do not match");
                                            return;
                                        }
                                        // PASSWORD_QUALITY_NUMERIC = 131072, PASSWORD_QUALITY_ALPHANUMERIC = 327680
                                        boolean ok = savePassword(act, first, isPin ? 131072 : 327680);
                                        act.toast(ok ? (kind + " saved") : ("Could not save " + kind));
                                        act.renderKeepScroll();
                                    }
                                });
                    }
                });
    }

    private static void showPatternSetup(final SettingsActivity act, final LinearLayout content) {
        content.removeAllViews();
        final List<Integer>[] firstRef = new List[1];
        LinearLayout card = (LinearLayout) M3Ui.makeCustomCard(act, 14, 14, M3Ui.R_OUTER);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        final TextView prompt = new TextView(act);
        prompt.setText("Draw an unlock pattern (4+ dots)");
        prompt.setTypeface(act.mBold);
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        prompt.setTextColor(M3Ui.INK);
        prompt.setPadding(0, 0, 0, 8);
        card.addView(prompt);

        final M3PatternView pv = new M3PatternView(act, act.mStore.accent, null);
        pv.setOnClickListener(null);
        M3PatternView grid = new M3PatternView(act, act.mStore.accent, new M3PatternView.OnPatternListener() {
            @Override public void onPatternStart() {}
            @Override public void onPatternComplete(List<Integer> cells) {
                if (cells.size() < 4) {
                    prompt.setText("Connect at least 4 dots");
                    return;
                }
                if (firstRef[0] == null) {
                    firstRef[0] = cells;
                    prompt.setText("Draw pattern again to confirm");
                } else {
                    if (firstRef[0].equals(cells)) {
                        boolean ok = savePattern(act, cells);
                        act.toast(ok ? "Pattern saved" : "Could not save pattern");
                        act.render(true);
                    } else {
                        firstRef[0] = null;
                        prompt.setText("Patterns didn't match. Try again.");
                    }
                }
            }
        });
        card.addView(grid, new LinearLayout.LayoutParams(170, 170));

        TextView cancel = M3Ui.makePillBtn(act, "Cancel", false, act.mStore.accent, act.mStore.accentOn,
                act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.render(true); }
                });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        clp.topMargin = 10;
        card.addView(cancel, clp);
        content.addView(card);
    }

    // ---------------- Item 28: Personal Dictionary ----------------
    static void renderDictionary(final SettingsActivity act, LinearLayout content) {
        M3Ui.Group top = new M3Ui.Group(act);
        top.add(M3Ui.makeRow(act, "Add word", "Save custom word for keyboard", R.drawable.ic_keyboard,
                act.mStore.accent, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showTextInput(act, "Add word", "Word or phrase", "", false, "Add",
                                act.mStore.accent, new M3Dialog.OnText() {
                                    @Override public void onSubmit(String word) {
                                        if (word.trim().length() == 0) return;
                                        try {
                                            ContentValues cv = new ContentValues();
                                            cv.put(UserDictionary.Words.WORD, word.trim());
                                            cv.put(UserDictionary.Words.FREQUENCY, 250);
                                            cv.put(UserDictionary.Words.LOCALE, Locale.getDefault().toString());
                                            act.getContentResolver().insert(UserDictionary.Words.CONTENT_URI, cv);
                                            act.toast("Added \"" + word.trim() + "\"");
                                            act.renderKeepScroll();
                                        } catch (Throwable e) { act.toast("Dictionary unavailable"); }
                                    }
                                });
                    }
                }));
        M3Ui.addGroup(content, top);

        M3Ui.addSectionHeader(act, content, "Saved words", act.mStore.accent, act.mBold);
        M3Ui.Group g = new M3Ui.Group(act);
        Cursor c = null;
        int count = 0;
        try {
            c = act.getContentResolver().query(UserDictionary.Words.CONTENT_URI,
                    new String[] { UserDictionary.Words._ID, UserDictionary.Words.WORD },
                    null, null, UserDictionary.Words.WORD + " ASC");
            while (c != null && c.moveToNext() && count < 40) {
                final long id = c.getLong(0);
                final String w = c.getString(1);
                g.add(M3Ui.makeRow(act, w, "Tap to remove", R.drawable.ic_delete, M3Ui.HINT,
                        act.mBold, act.mNorm, false, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                try {
                                    act.getContentResolver().delete(
                                            Uri.withAppendedPath(UserDictionary.Words.CONTENT_URI, String.valueOf(id)),
                                            null, null);
                                    act.toast("Removed \"" + w + "\"");
                                    act.renderKeepScroll();
                                } catch (Throwable ignored) {}
                            }
                        }));
                count++;
            }
        } catch (Throwable ignored) {}
        finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} }
        if (count == 0) {
            g.add(M3Ui.makeInfoRow(act, "No custom words", "Tap Add word above to add entries.", act.mBold, act.mNorm));
        }
        M3Ui.addGroup(content, g);
    }

    // ---------------- Item 29: Full Searchable Timezone Picker ----------------
    static void showFullTimezoneDialog(final SettingsActivity act, final TextView sub) {
        M3Dialog.showTextInput(act, "Filter time zones", "City or region (empty = all)", "", false, "Show",
                act.mStore.accent, new M3Dialog.OnText() {
                    @Override public void onSubmit(String query) {
                        String q = query != null ? query.trim().toLowerCase(Locale.US) : "";
                        String[] allIds = TimeZone.getAvailableIDs();
                        List<String> ids = new ArrayList<String>();
                        for (String id : allIds) {
                            if (id.contains("/") && (q.length() == 0 || id.toLowerCase(Locale.US).contains(q))) {
                                ids.add(id);
                            }
                        }
                        if (ids.isEmpty()) { act.toast("No matching time zones"); return; }
                        Collections.sort(ids, new Comparator<String>() {
                            @Override public int compare(String a, String b) {
                                int d = TimeZone.getTimeZone(a).getRawOffset() - TimeZone.getTimeZone(b).getRawOffset();
                                return d != 0 ? d : a.compareTo(b);
                            }
                        });
                        final String[] arr = ids.toArray(new String[0]);
                        final String[] lbls = new String[arr.length];
                        String curTz = TimeZone.getDefault().getID();
                        int sel = 0;
                        long now = System.currentTimeMillis();
                        for (int i = 0; i < arr.length; i++) {
                            int offMin = TimeZone.getTimeZone(arr[i]).getOffset(now) / 60000;
                            String sign = offMin >= 0 ? "+" : "-";
                            int abs = Math.abs(offMin);
                            lbls[i] = String.format(Locale.US, "(GMT%s%02d:%02d) %s", sign, abs / 60, abs % 60, arr[i].replace('_', ' '));
                            if (arr[i].equals(curTz)) sel = i;
                        }
                        M3Dialog.showSingleChoice(act, "Select time zone (" + arr.length + ")", lbls, sel, act.mStore.accent,
                                new M3Dialog.OnIndex() {
                                    @Override public void onSelect(int w) {
                                        try {
                                            ((AlarmManager) act.getSystemService(SettingsActivity.ALARM_SERVICE)).setTimeZone(arr[w]);
                                            if (sub != null) sub.setText(arr[w]);
                                            act.toast("Time zone: " + arr[w]);
                                        } catch (Throwable ignored) { act.toast("Needs SET_TIME_ZONE permission"); }
                                    }
                                });
                    }
                });
    }
}
