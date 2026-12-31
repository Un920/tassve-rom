package com.tassve.settings;

import android.app.AlarmManager;
import android.app.admin.DevicePolicyManager;
import android.bluetooth.BluetoothAdapter;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Native M3 sub-screens for Security, System, Languages & input, Date & time,
 * Developer options, Reset options, and About phone (with Build tap-7x unlock).
 */
final class SystemPages {
    private static int sBuildTaps = 0;

    static void renderSecurity(final SettingsActivity act, LinearLayout content) {
        String lockStatus = SecuritySystemExtras.currentLockStatus(act);

        M3Ui.Group sec = new M3Ui.Group(act);
        sec.add(M3Ui.makeRow(act, "Screen lock", lockStatus,
                R.drawable.ic_lock, 0xFFF28B82, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_SCREEN_LOCK, true); }
                }));

        final int[] autoLocks = { 0, 5000, 15000, 30000, 60000, 120000, 300000, 600000 };
        final String[] autoLbls = { "Immediately", "5 seconds", "15 seconds", "30 seconds", "1 minute", "2 minutes", "5 minutes", "10 minutes" };
        int curAl = SettingsStore.getSecureInt(act.getContentResolver(), "lock_screen_lock_after_timeout", 5000);
        int alIdx = 1;
        for (int i = 0; i < autoLocks.length; i++) if (autoLocks[i] == curAl) alIdx = i;
        final View alRow = M3Ui.makeRow(act, "Auto-lock timeout", autoLbls[alIdx],
                R.drawable.ic_timer, 0xFFF28B82, act.mBold, act.mNorm, true, null);
        final int fAlIdx = alIdx;
        alRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showSingleChoice(act, "Lock after screen timeout", autoLbls, fAlIdx, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.putSecureInt("lock_screen_lock_after_timeout", autoLocks[w]);
                                ((TextView) alRow.getTag()).setText(autoLbls[w]);
                                act.toast("Auto-lock: " + autoLbls[w]);
                            }
                        });
            }
        });
        sec.add(alRow);

        boolean pwrLock = SettingsStore.getSecureInt(act.getContentResolver(), "lockscreen.power_button_instantly_locks", 1) != 0;
        sec.add(M3Ui.makeToggleRow(act, "Power button instantly locks",
                "Lock device immediately on screen off", pwrLock, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSecureInt("lockscreen.power_button_instantly_locks", on ? 1 : 0);
                    }
                }));

        boolean unk = SettingsStore.getGlobalInt(act.getContentResolver(),
                Settings.Global.INSTALL_NON_MARKET_APPS, 0) != 0;
        sec.add(M3Ui.makeToggleRow(act, "Unknown sources",
                unk ? "Allow installing APKs outside store" : "Blocked",
                R.drawable.ic_security, 0xFFF28B82, unk, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.INSTALL_NON_MARKET_APPS, on ? 1 : 0);
                        act.mStore.putSecureInt("install_non_market_apps", on ? 1 : 0);
                        s.setText(on ? "Allow installing APKs outside store" : "Blocked");
                    }
                }));

        boolean showPwd = SettingsStore.getInt(act.getContentResolver(),
                Settings.System.TEXT_SHOW_PASSWORD, 1) != 0;
        sec.add(M3Ui.makeToggleRow(act, "Make passwords visible",
                showPwd ? "Briefly show characters as you type" : "Always hide characters",
                showPwd, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSysInt(Settings.System.TEXT_SHOW_PASSWORD, on ? 1 : 0);
                        s.setText(on ? "Briefly show characters as you type" : "Always hide characters");
                    }
                }));
        M3Ui.addGroup(content, sec);

        // Device administrators
        M3Ui.addSectionHeader(act, content, "Device administrators", act.mStore.accent, act.mBold);
        M3Ui.Group adm = new M3Ui.Group(act);
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) act.getSystemService(SettingsActivity.DEVICE_POLICY_SERVICE);
            PackageManager pm = act.getPackageManager();
            List<ComponentName> active = dpm != null ? dpm.getActiveAdmins() : null;
            List<ResolveInfo> avail = pm.queryBroadcastReceivers(
                    new Intent("android.app.action.DEVICE_ADMIN_ENABLED"), 0);
            if ((active == null || active.isEmpty()) && (avail == null || avail.isEmpty())) {
                adm.add(M3Ui.makeInfoRow(act, "No device admins", "No apps hold administrator privileges.", act.mBold, act.mNorm));
            } else {
                if (active != null) {
                    for (ComponentName cn : active) {
                        adm.add(M3Ui.makeInfoRow(act, cn.getPackageName(), "Active · " + cn.getShortClassName(), act.mBold, act.mNorm));
                    }
                }
                if (avail != null) {
                    for (ResolveInfo ri : avail) {
                        ComponentName cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
                        if (active != null && active.contains(cn)) continue;
                        adm.add(M3Ui.makeInfoRow(act, ri.loadLabel(pm).toString(), "Inactive · " + ri.activityInfo.packageName, act.mBold, act.mNorm));
                    }
                }
            }
        } catch (Throwable ignored) {
            adm.add(M3Ui.makeInfoRow(act, "Device admins", "None active", act.mBold, act.mNorm));
        }
        M3Ui.addGroup(content, adm);
    }

    static void renderSystem(final SettingsActivity act, LinearLayout content) {
        boolean devOn = SettingsStore.getGlobalInt(act.getContentResolver(),
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
        M3Ui.Group g = new M3Ui.Group(act);
        g.add(M3Ui.makeRow(act, "Languages & input", "Language, keyboard, LatinIME",
                R.drawable.ic_language, 0xFFB5B0C0, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_LANGUAGES, true); }
                }));
        g.add(M3Ui.makeRow(act, "Date & time", "Automatic sync, 24-hour, zone",
                R.drawable.ic_clock, 0xFFB5B0C0, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_DATETIME, true); }
                }));
        if (devOn) {
            g.add(M3Ui.makeRow(act, "Developer options", "USB debugging, animations, GPU",
                    R.drawable.ic_code, act.mStore.accent, act.mBold, act.mNorm, true, new View.OnClickListener() {
                        @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_DEVELOPER, true); }
                    }));
        }
        g.add(M3Ui.makeRow(act, "Reset options", "Network, app prefs, factory reset",
                R.drawable.ic_restart, 0xFFB5B0C0, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_RESET, true); }
                }));
        M3Ui.addGroup(content, g);
    }

    static void renderLanguages(final SettingsActivity act, LinearLayout content) {
        Locale cur = Locale.getDefault();
        M3Ui.Group lang = new M3Ui.Group(act);
        final View langRow = M3Ui.makeRow(act, "System language", cur.getDisplayName(cur),
                R.drawable.ic_language, 0xFF8AB4F8, act.mBold, act.mNorm, true, null);
        langRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final Locale[] locs = {
                        Locale.US, Locale.UK, new Locale("es", "ES"),
                        new Locale("fr", "FR"), new Locale("de", "DE"),
                        new Locale("pt", "BR"), new Locale("ru", "RU"),
                        new Locale("tr", "TR"), new Locale("ar", "EG"),
                        Locale.JAPAN, Locale.SIMPLIFIED_CHINESE
                };
                String[] lbls = new String[locs.length];
                int sel = 0;
                for (int i = 0; i < locs.length; i++) {
                    lbls[i] = locs[i].getDisplayName(locs[i]);
                    if (locs[i].getLanguage().equals(Locale.getDefault().getLanguage())) sel = i;
                }
                M3Dialog.showSingleChoice(act, "Language", lbls, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                boolean ok = act.mStore.applyLocale(locs[w]);
                                ((TextView) langRow.getTag()).setText(locs[w].getDisplayName(locs[w]));
                                act.toast(ok ? "Language updated" : "Saved locale preference");
                            }
                        });
            }
        });
        lang.add(langRow);
        M3Ui.addGroup(content, lang);

        // Active keyboard
        M3Ui.addSectionHeader(act, content, "Keyboard & input", act.mStore.accent, act.mBold);
        InputMethodManager imm = (InputMethodManager) act.getSystemService(SettingsActivity.INPUT_METHOD_SERVICE);
        final List<InputMethodInfo> imes = imm != null ? imm.getEnabledInputMethodList() : Collections.<InputMethodInfo>emptyList();
        final String curIme = SettingsStore.getSecureStr(act.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD, "");
        String curImeLbl = "Default keyboard";
        for (InputMethodInfo info : imes) {
            if (info.getId().equals(curIme)) {
                try { curImeLbl = info.loadLabel(act.getPackageManager()).toString(); } catch (Throwable ignored) {}
            }
        }
        M3Ui.Group kb = new M3Ui.Group(act);
        final View imeRow = M3Ui.makeRow(act, "Default keyboard", curImeLbl, 0, 0, act.mBold, act.mNorm, true, null);
        imeRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (imes.isEmpty()) { act.toast("No keyboards enabled"); return; }
                String[] lbls = new String[imes.size()];
                int sel = 0;
                for (int i = 0; i < imes.size(); i++) {
                    lbls[i] = imes.get(i).loadLabel(act.getPackageManager()).toString();
                    if (imes.get(i).getId().equals(curIme)) sel = i;
                }
                M3Dialog.showSingleChoice(act, "Choose keyboard", lbls, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                InputMethodInfo chosen = imes.get(w);
                                act.mStore.putSecureStr(Settings.Secure.DEFAULT_INPUT_METHOD, chosen.getId());
                                ((TextView) imeRow.getTag()).setText(chosen.loadLabel(act.getPackageManager()).toString());
                            }
                        });
            }
        });
        kb.add(imeRow);

        // Native LatinIME-friendly typing prefs
        boolean autoCap = SettingsStore.getInt(act.getContentResolver(), Settings.System.TEXT_AUTO_CAPS, 1) != 0;
        boolean autoPunct = SettingsStore.getInt(act.getContentResolver(), Settings.System.TEXT_AUTO_PUNCTUATE, 1) != 0;
        boolean autoRep = SettingsStore.getInt(act.getContentResolver(), Settings.System.TEXT_AUTO_REPLACE, 1) != 0;
        kb.add(M3Ui.makeToggleRow(act, "Auto-capitalization", "Capitalize first word in sentence",
                autoCap, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSysInt(Settings.System.TEXT_AUTO_CAPS, on ? 1 : 0);
                    }
                }));
        kb.add(M3Ui.makeToggleRow(act, "Auto-punctuation", "Double-space inserts period",
                autoPunct, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSysInt(Settings.System.TEXT_AUTO_PUNCTUATE, on ? 1 : 0);
                    }
                }));
        kb.add(M3Ui.makeToggleRow(act, "Auto-correction", "Fix mistyped words",
                autoRep, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSysInt(Settings.System.TEXT_AUTO_REPLACE, on ? 1 : 0);
                    }
                }));
        kb.add(M3Ui.makeRow(act, "Personal dictionary", "Add or remove custom words",
                R.drawable.ic_keyboard, act.mStore.accent, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_DICTIONARY, true); }
                }));
        boolean spellOn = SettingsStore.getSecureInt(act.getContentResolver(), "spell_checker_enabled", 1) != 0;
        kb.add(M3Ui.makeToggleRow(act, "Spell checker", "Underline misspelled words",
                spellOn, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSecureInt("spell_checker_enabled", on ? 1 : 0);
                    }
                }));
        M3Ui.addGroup(content, kb);

        // Pointer speed slider
        M3Ui.addSectionHeader(act, content, "Pointer speed", act.mStore.accent, act.mBold);
        LinearLayout ptrCard = (LinearLayout) M3Ui.makeCustomCard(act, 12, 10, M3Ui.R_OUTER);
        int ptrCur = SettingsStore.getInt(act.getContentResolver(), "pointer_speed", 0);
        M3SeekPill ptrPill = new M3SeekPill(act, -7, 7, ptrCur, new M3SeekPill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                if (done) act.mStore.putSysInt("pointer_speed", val);
            }
        });
        ptrPill.setColors(act.mStore.accent, M3Ui.PILL, act.mStore.accentOn);
        ptrCard.addView(ptrPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 26));
        content.addView(ptrCard);
    }

    static void renderDateTime(final SettingsActivity act, LinearLayout content) {
        final boolean autoTime = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.AUTO_TIME, 1) != 0;
        final boolean autoTz = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.AUTO_TIME_ZONE, 1) != 0;
        final boolean is24 = DateFormat.is24HourFormat(act);
        final Calendar cal = Calendar.getInstance();

        M3Ui.Group auto = new M3Ui.Group(act);
        auto.add(M3Ui.makeToggleRow(act, "Automatic date & time", "Use network-provided time",
                autoTime, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.AUTO_TIME, on ? 1 : 0);
                    }
                }));
        auto.add(M3Ui.makeToggleRow(act, "Automatic time zone", "Use network-provided time zone",
                autoTz, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.AUTO_TIME_ZONE, on ? 1 : 0);
                    }
                }));
        auto.add(M3Ui.makeToggleRow(act, "Use 24-hour format", is24 ? "13:00" : "1:00 PM",
                is24, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSysStr(Settings.System.TIME_12_24, on ? "24" : "12");
                        act.sendBroadcast(new Intent(Intent.ACTION_TIME_CHANGED));
                        s.setText(on ? "13:00" : "1:00 PM");
                    }
                }));
        M3Ui.addGroup(content, auto);

        M3Ui.addSectionHeader(act, content, "Manual", act.mStore.accent, act.mBold);
        M3Ui.Group man = new M3Ui.Group(act);
        final View dateRow = M3Ui.makeRow(act, "Set date",
                String.format(Locale.US, "%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)),
                0, 0, act.mBold, act.mNorm, true, null);
        dateRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Calendar c = Calendar.getInstance();
                M3Dialog.showDatePicker(act, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH),
                        act.mStore.accent, new M3Dialog.OnDate() {
                            @Override public void onDate(int y, int m, int d) {
                                Calendar nc = Calendar.getInstance();
                                nc.set(y, m, d);
                                try {
                                    ((AlarmManager) act.getSystemService(SettingsActivity.ALARM_SERVICE)).setTime(nc.getTimeInMillis());
                                    ((TextView) dateRow.getTag()).setText(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d));
                                } catch (Throwable ignored) { act.toast("Needs SET_TIME permission"); }
                            }
                        });
            }
        });
        man.add(dateRow);

        final View timeRow = M3Ui.makeRow(act, "Set time",
                String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)),
                0, 0, act.mBold, act.mNorm, true, null);
        timeRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Calendar c = Calendar.getInstance();
                M3Dialog.showTimePicker(act, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE),
                        DateFormat.is24HourFormat(act), act.mStore.accent, new M3Dialog.OnTime() {
                            @Override public void onTime(int h, int min) {
                                Calendar nc = Calendar.getInstance();
                                nc.set(Calendar.HOUR_OF_DAY, h);
                                nc.set(Calendar.MINUTE, min);
                                nc.set(Calendar.SECOND, 0);
                                try {
                                    ((AlarmManager) act.getSystemService(SettingsActivity.ALARM_SERVICE)).setTime(nc.getTimeInMillis());
                                    ((TextView) timeRow.getTag()).setText(String.format(Locale.US, "%02d:%02d", h, min));
                                } catch (Throwable ignored) { act.toast("Needs SET_TIME permission"); }
                            }
                        });
            }
        });
        man.add(timeRow);

        String curTz = TimeZone.getDefault().getID();
        final View tzRow = M3Ui.makeRow(act, "Select time zone", curTz, 0, 0, act.mBold, act.mNorm, true, null);
        tzRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SecuritySystemExtras.showFullTimezoneDialog(act, (TextView) tzRow.getTag());
            }
        });
        man.add(tzRow);
        M3Ui.addGroup(content, man);
    }

    static void renderDeveloper(final SettingsActivity act, LinearLayout content) {
        boolean devOn = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
        boolean adb = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.ADB_ENABLED, 0) != 0;
        boolean awake = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0;
        boolean touches = SettingsStore.getInt(act.getContentResolver(), "show_touches", 0) != 0;
        boolean gpu = "true".equalsIgnoreCase(SettingsStore.getProp("persist.sys.ui.hw", "false"));
        boolean noHwOv = SettingsStore.getInt(act.getContentResolver(), "tassve_disable_hw_overlays", 0) != 0;

        M3Ui.Group top = new M3Ui.Group(act);
        top.add(M3Ui.makeToggleRow(act, "Use developer options", devOn ? "Enabled" : "Disabled",
                R.drawable.ic_code, act.mStore.accent, devOn, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, on ? 1 : 0);
                        s.setText(on ? "Enabled" : "Disabled");
                    }
                }));
        M3Ui.addGroup(content, top);

        M3Ui.addSectionHeader(act, content, "Debugging", act.mStore.accent, act.mBold);
        M3Ui.Group dbg = new M3Ui.Group(act);
        dbg.add(M3Ui.makeToggleRow(act, "USB debugging", adb ? "Active when USB connected" : "Off",
                adb, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.ADB_ENABLED, on ? 1 : 0);
                        s.setText(on ? "Active when USB connected" : "Off");
                    }
                }));
        dbg.add(M3Ui.makeToggleRow(act, "Stay awake", "Screen stays on while charging",
                awake, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.STAY_ON_WHILE_PLUGGED_IN, on ? 3 : 0);
                    }
                }));
        dbg.add(M3Ui.makeToggleRow(act, "Show taps", "Visual feedback for touches",
                touches, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSysInt("show_touches", on ? 1 : 0);
                    }
                }));
        dbg.add(M3Ui.makeRow(act, "Default USB configuration",
                SettingsStore.getProp("persist.sys.usb.config", "mtp,adb"),
                R.drawable.ic_usb, act.mStore.accent, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { ConnectivityPages.showUsbModeDialog(act); }
                }));
        M3Ui.addGroup(content, dbg);

        // Live animation scales calling IWindowManager.setAnimationScales(float[])
        M3Ui.addSectionHeader(act, content, "Drawing & animations", act.mStore.accent, act.mBold);
        M3Ui.Group draw = new M3Ui.Group(act);
        draw.add(makeAnimRow(act, "Window animation scale", 0));
        draw.add(makeAnimRow(act, "Transition animation scale", 1));
        draw.add(makeAnimRow(act, "Animator duration scale", 2));
        draw.add(M3Ui.makeToggleRow(act, "Force GPU rendering", "Use 2D hardware acceleration",
                gpu, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        boolean ok = SettingsStore.setProp("persist.sys.ui.hw", on ? "true" : "false");
                        if (!ok) act.toast("Saved pref (root needed for sysprop)");
                    }
                }));
        draw.add(M3Ui.makeToggleRow(act, "Disable HW overlays", "Always use GPU for screen compositing",
                noHwOv, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.putSysInt("tassve_disable_hw_overlays", on ? 1 : 0);
                        SettingsStore.setProp("debug.sf.hw", on ? "1" : "0");
                    }
                }));
        M3Ui.addGroup(content, draw);

        // Background process limit
        M3Ui.addSectionHeader(act, content, "Apps", act.mStore.accent, act.mBold);
        final int[] limits = { -1, 0, 1, 2, 3, 4 };
        final String[] limLbls = { "Standard limit", "No background processes", "At most 1 process", "At most 2 processes", "At most 3 processes", "At most 4 processes" };
        int curLim = act.mStore.getProcessLimit();
        String curLimLbl = "Standard limit";
        for (int i = 0; i < limits.length; i++) if (limits[i] == curLim) curLimLbl = limLbls[i];
        M3Ui.Group apps = new M3Ui.Group(act);
        final View limRow = M3Ui.makeRow(act, "Background process limit", curLimLbl, 0, 0, act.mBold, act.mNorm, true, null);
        limRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int c = act.mStore.getProcessLimit();
                int sel = 0;
                for (int i = 0; i < limits.length; i++) if (limits[i] == c) sel = i;
                M3Dialog.showSingleChoice(act, "Background process limit", limLbls, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.setProcessLimit(limits[w]);
                                ((TextView) limRow.getTag()).setText(limLbls[w]);
                                act.toast(limLbls[w]);
                            }
                        });
            }
        });
        apps.add(limRow);
        apps.add(M3Ui.makeRow(act, "Running services", "On-demand memory & service list",
                R.drawable.ic_memory, act.mStore.accent, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_RUNNING_SERVICES, true); }
                }));
        M3Ui.addGroup(content, apps);
    }

    private static View makeAnimRow(final SettingsActivity act, final String label, final int which) {
        final float[] vals = { 0.0f, 0.5f, 1.0f, 1.5f, 2.0f };
        final String[] lbls = { "Animation off (0x)", "0.5x", "1.0x", "1.5x", "2.0x" };
        float cur = act.mStore.getAnimScale(which);
        final View row = M3Ui.makeRow(act, label, SettingsStore.formatScale(cur) + "x",
                0, 0, act.mBold, act.mNorm, true, null);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                float c = act.mStore.getAnimScale(which);
                int sel = 1;
                for (int i = 0; i < vals.length; i++) if (Math.abs(c - vals[i]) < 0.05f) sel = i;
                M3Dialog.showSingleChoice(act, label, lbls, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.setAnimScaleIndex(which, vals[w]);
                                ((TextView) row.getTag()).setText(SettingsStore.formatScale(vals[w]) + "x");
                                act.toast("Applied live: " + SettingsStore.formatScale(vals[w]) + "x");
                            }
                        });
            }
        });
        return row;
    }

    static void renderReset(final SettingsActivity act, LinearLayout content) {
        M3Ui.Group g = new M3Ui.Group(act);
        g.add(M3Ui.makeRow(act, "Reset Wi-Fi, mobile & Bluetooth", "Clear saved networks & turn radios default",
                R.drawable.ic_wifi, 0xFF8AB4F8, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showConfirm(act, "Reset network settings?",
                                "Saved Wi-Fi networks and Bluetooth state will be reset.",
                                "Reset", act.mStore.accent, new M3Dialog.OnConfirm() {
                                    @Override public void onConfirm() {
                                        try {
                                            WifiManager wm = (WifiManager) act.getSystemService(SettingsActivity.WIFI_SERVICE);
                                            if (wm != null && wm.getConfiguredNetworks() != null) {
                                                for (WifiConfiguration wc : wm.getConfiguredNetworks()) wm.removeNetwork(wc.networkId);
                                                wm.saveConfiguration();
                                            }
                                            BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                                            if (bt != null && bt.isEnabled()) bt.disable();
                                            act.mStore.putGlobalInt(Settings.Global.AIRPLANE_MODE_ON, 0);
                                        } catch (Throwable ignored) {}
                                        act.toast("Network settings reset");
                                    }
                                });
                    }
                }));
        g.add(M3Ui.makeRow(act, "Reset app preferences", "Re-enable disabled apps & clear cache",
                R.drawable.ic_apps, 0xFFFFB4AB, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showConfirm(act, "Reset app preferences?",
                                "Disabled apps will be re-enabled. Your app data is kept.",
                                "Reset", act.mStore.accent, new M3Dialog.OnConfirm() {
                                    @Override public void onConfirm() {
                                        PackageManager pm = act.getPackageManager();
                                        try {
                                            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                                                if (!ai.enabled) {
                                                    try {
                                                        pm.setApplicationEnabledSetting(ai.packageName,
                                                                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, 0);
                                                    } catch (Throwable ignored) {}
                                                }
                                            }
                                        } catch (Throwable ignored) {}
                                        DevicePages.clearAppCache();
                                        act.toast("App preferences reset");
                                    }
                                });
                    }
                }));
        g.add(M3Ui.makeRow(act, "Reset Mini Pixel defaults", "Restore Lavender theme & toggles",
                R.drawable.ic_palette, act.mStore.accent, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showConfirm(act, "Reset Mini Pixel defaults?",
                                "Restore Pixel Lavender accent, icon shape, blur, and animation speed.",
                                "Reset", act.mStore.accent, new M3Dialog.OnConfirm() {
                                    @Override public void onConfirm() {
                                        act.mStore.resetDefaults();
                                        act.toast("Defaults restored");
                                    }
                                });
                    }
                }));
        g.add(M3Ui.makeRow(act, "Erase all data (factory reset)", "Wipes all personal data from device",
                R.drawable.ic_delete, M3Ui.DANGER, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showConfirm(act, "Erase all data?",
                                "This removes all accounts, apps, and files from the device. Cannot be undone.",
                                "Erase all", M3Ui.DANGER, new M3Dialog.OnConfirm() {
                                    @Override public void onConfirm() {
                                        try { act.sendBroadcast(new Intent("android.intent.action.MASTER_CLEAR")); }
                                        catch (Throwable ignored) { act.toast("Requires MASTER_CLEAR permission"); }
                                    }
                                });
                    }
                }));
        M3Ui.addGroup(content, g);
    }

    static void renderAbout(final SettingsActivity act, LinearLayout content) {
        // Hero card
        LinearLayout hero = (LinearLayout) M3Ui.makeCustomCard(act, 14, 14, M3Ui.R_OUTER);
        TextView t = new TextView(act);
        t.setText("TassVE Mini Pixel");
        t.setTypeface(act.mBold);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        t.setTextColor(act.mStore.accent);
        hero.addView(t);
        TextView sub = new TextView(act);
        sub.setText("Android 4.4.4 KitKat · API 19 · M4.7C-2");
        sub.setTypeface(act.mNorm);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        sub.setTextColor(M3Ui.INK2);
        hero.addView(sub);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = 10;
        content.addView(hero, hlp);

        // Device details
        M3Ui.addSectionHeader(act, content, "Device & OS", act.mStore.accent, act.mBold);
        M3Ui.Group dev = new M3Ui.Group(act);
        final String curDevName = SettingsStore.getStr(act.getContentResolver(),
                SettingsStore.KEY_DEVICE_NAME, "Galaxy Mini Plus (GT-S5570I)");
        final View nameRow = M3Ui.makeRow(act, "Device name", curDevName,
                R.drawable.ic_about, act.mStore.accent, act.mBold, act.mNorm, true, null);
        nameRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showTextInput(act, "Device name", "Shown on Bluetooth & hotspot",
                        curDevName, false, "Save", act.mStore.accent, new M3Dialog.OnText() {
                            @Override public void onSubmit(String nm) {
                                String t = nm.trim();
                                if (t.length() == 0) return;
                                act.mStore.setStr(SettingsStore.KEY_DEVICE_NAME, t);
                                act.mStore.putGlobalInt("device_name_set", 1);
                                try {
                                    Settings.Global.putString(act.getContentResolver(), "device_name", t);
                                } catch (Throwable ignored) {}
                                try {
                                    BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                                    if (bt != null) bt.setName(t);
                                } catch (Throwable ignored) {}
                                ((TextView) nameRow.getTag()).setText(t);
                                act.toast("Device name updated");
                            }
                        });
            }
        });
        dev.add(nameRow);
        dev.add(M3Ui.makeInfoRow(act, "Android version", "4.4.4 TassVE Mini Pixel", act.mBold, act.mNorm));
        dev.add(M3Ui.makeInfoRow(act, "Platform", "Broadcom BCM21553 · ARMv6 + VFP", act.mBold, act.mNorm));
        dev.add(M3Ui.makeInfoRow(act, "RAM profile", DevicePages.readRamSummary(), act.mBold, act.mNorm));
        dev.add(M3Ui.makeInfoRow(act, "Display", "240×320 @ 120 dpi (LDPI)", act.mBold, act.mNorm));
        M3Ui.addGroup(content, dev);

        // Identifiers & Security
        M3Ui.addSectionHeader(act, content, "Hardware & build", act.mStore.accent, act.mBold);
        M3Ui.Group ids = new M3Ui.Group(act);
        ids.add(M3Ui.makeInfoRow(act, "Kernel version", readKernelVersion(), act.mBold, act.mNorm));
        ids.add(M3Ui.makeInfoRow(act, "IP address", readIpAddress(), act.mBold, act.mNorm));
        ids.add(M3Ui.makeInfoRow(act, "MAC address", readMacAddress(), act.mBold, act.mNorm));
        ids.add(M3Ui.makeInfoRow(act, "TLS & certificates", "TLS 1.2 default · " + countCaCerts() + " CAs", act.mBold, act.mNorm));

        final View buildRow = M3Ui.makeRow(act, "Build number",
                (Build.DISPLAY != null && Build.DISPLAY.length() > 0 ? Build.DISPLAY : "KTU84P") + " · TassVE M4.7C-2",
                0, 0, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean enabled = SettingsStore.getGlobalInt(act.getContentResolver(),
                                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
                        sBuildTaps++;
                        if (enabled && sBuildTaps >= 3) {
                            act.toast("You are already a developer");
                        } else if (sBuildTaps >= 7) {
                            act.mStore.putGlobalInt(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1);
                            act.toast("You are now a developer!");
                            sBuildTaps = 0;
                        } else if (sBuildTaps >= 3) {
                            act.toast((7 - sBuildTaps) + " steps away from developer options");
                        }
                    }
                });
        ids.add(buildRow);
        M3Ui.addGroup(content, ids);
    }

    private static String readKernelVersion() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/version"));
            String line = br.readLine();
            if (line != null && line.length() > 0) {
                return line.length() > 64 ? line.substring(0, 64) + "..." : line;
            }
        } catch (Throwable ignored) {}
        finally { if (br != null) try { br.close(); } catch (Throwable ignored) {} }
        return System.getProperty("os.version", "Linux");
    }

    private static String readIpAddress() {
        try {
            List<NetworkInterface> ifaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface ni : ifaces) {
                if (ni.isLoopback()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address) return addr.getHostAddress();
                }
            }
        } catch (Throwable ignored) {}
        return "Unavailable";
    }

    private static String readMacAddress() {
        try {
            List<NetworkInterface> ifaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface ni : ifaces) {
                if (ni.isLoopback()) continue;
                byte[] mac = ni.getHardwareAddress();
                if (mac == null || mac.length == 0) continue;
                StringBuilder sb = new StringBuilder();
                for (byte b : mac) {
                    if (sb.length() > 0) sb.append(':');
                    sb.append(String.format(Locale.US, "%02X", b));
                }
                return sb.toString();
            }
        } catch (Throwable ignored) {}
        return "02:00:00:00:00:00";
    }

    private static int countCaCerts() {
        try {
            File d = new File("/system/etc/security/cacerts");
            String[] list = d.list();
            if (list != null) return list.length;
        } catch (Throwable ignored) {}
        return 174;
    }
}
