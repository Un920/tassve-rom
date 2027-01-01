package com.tassve.settings;

import android.app.ActivityManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Native M3 sub-screens for Apps + App Info, Notifications (QS Editor + Status Bar Tuner),
 * Battery, and Storage (async StatFs + segmented bar + clear cached data).
 */
final class DevicePages {
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final String[] ALL_QS = { "wifi", "data", "sound", "rotate", "bt", "airplane", "battery", "settings" };
    private static final String[] SB_ICONS = { "alarm", "bluetooth", "wifi", "mobile" };

    static final class AppRow {
        final String pkg, label;
        final boolean isSystem;
        final long apkBytes;
        final Drawable icon;
        AppRow(String p, String l, boolean sys, long b, Drawable ic) {
            pkg = p; label = l; isSystem = sys; apkBytes = b; icon = ic;
        }
    }

    static boolean sShowAllApps = false;
    static String sAppFilter = "";
    private static List<AppRow> sCachedApps;
    private static String sCachedAppsThemeKey = "";

    static void clearAppCache() { sCachedApps = null; sCachedAppsThemeKey = ""; }

    static void renderApps(final SettingsActivity act, final LinearLayout content) {
        // User / All segmented pill
        LinearLayout seg = new LinearLayout(act);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        TextView userPill = M3Ui.makePillBtn(act, "Apps", !sShowAllApps,
                act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!sShowAllApps) return;
                        sShowAllApps = false;
                        act.renderContent(true);
                    }
                });
        TextView allPill = M3Ui.makePillBtn(act, "All apps", sShowAllApps,
                act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (sShowAllApps) return;
                        sShowAllApps = true;
                        act.renderContent(true);
                    }
                });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, 26, 1f);
        p1.rightMargin = 4;
        seg.addView(userPill, p1);
        seg.addView(allPill, new LinearLayout.LayoutParams(0, 26, 1f));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 26);
        sLp.bottomMargin = 7;
        content.addView(seg, sLp);

        // App search box
        LinearLayout sw = new LinearLayout(act);
        sw.setOrientation(LinearLayout.HORIZONTAL);
        sw.setGravity(Gravity.CENTER_VERTICAL);
        sw.setPadding(10, 0, 10, 0);
        sw.setBackground(M3Ui.roundRect(M3Ui.CARD, 14f));
        ImageView sic = new ImageView(act);
        sic.setImageResource(R.drawable.ic_search);
        sic.setColorFilter(M3Ui.INK2, PorterDuff.Mode.SRC_IN);
        sw.addView(sic, new LinearLayout.LayoutParams(13, 13));
        final EditText et = new EditText(act);
        et.setSingleLine(true);
        et.setBackground(null);
        et.setHint("Filter apps");
        et.setHintTextColor(M3Ui.HINT);
        et.setTextColor(M3Ui.INK);
        et.setTypeface(act.mNorm);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        et.setPadding(7, 0, 4, 0);
        if (sAppFilter.length() > 0) et.setText(sAppFilter);
        sw.addView(et, new LinearLayout.LayoutParams(0, 26, 1f));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        swLp.bottomMargin = 8;
        content.addView(sw, swLp);

        final LinearLayout listHost = new LinearLayout(act);
        listHost.setOrientation(LinearLayout.VERTICAL);
        content.addView(listHost);

        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                sAppFilter = s != null ? s.toString().trim() : "";
                if (sCachedApps != null) populateAppList(act, listHost, sCachedApps);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        final String themeKey = AppIconHelper.themeKey(act.mStore);
        if (sCachedApps != null && themeKey.equals(sCachedAppsThemeKey)) {
            populateAppList(act, listHost, sCachedApps);
            return;
        }
        listHost.addView(M3Ui.makeEmptyText(act, "Loading apps...", act.mNorm));
        new Thread(new Runnable() {
            @Override public void run() {
                final List<AppRow> loaded = loadInstalledApps(act);
                sCachedApps = loaded;
                sCachedAppsThemeKey = themeKey;
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (act.isFinishing() || act.mPage != SearchIndex.PAGE_APPS) return;
                        populateAppList(act, listHost, loaded);
                    }
                });
            }
        }).start();
    }

    private static List<AppRow> loadInstalledApps(SettingsActivity act) {
        PackageManager pm = act.getPackageManager();
        List<ApplicationInfo> raw = pm.getInstalledApplications(0);
        List<AppRow> out = new ArrayList<AppRow>();
        for (ApplicationInfo ai : raw) {
            if (ai.packageName == null) continue;
            boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            String label = ai.packageName;
            try { label = pm.getApplicationLabel(ai).toString(); } catch (Throwable ignored) {}
            long sz = 0L;
            try { File f = new File(ai.sourceDir); if (f.exists()) sz = f.length(); } catch (Throwable ignored) {}
            Drawable ic = AppIconHelper.loadIcon(act, pm, ai, label, act.mStore);
            out.add(new AppRow(ai.packageName, label, isSys, sz, ic));
        }
        Collections.sort(out, new Comparator<AppRow>() {
            @Override public int compare(AppRow a, AppRow b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    private static void populateAppList(final SettingsActivity act, LinearLayout host, List<AppRow> all) {
        host.removeAllViews();
        PackageManager pm = act.getPackageManager();
        String q = sAppFilter.toLowerCase(Locale.US);
        M3Ui.Group g = new M3Ui.Group(act);
        int count = 0;
        for (final AppRow ar : all) {
            if (!sShowAllApps && ar.isSystem && pm.getLaunchIntentForPackage(ar.pkg) == null) continue;
            if (q.length() > 0 && !ar.label.toLowerCase(Locale.US).contains(q)
                    && !ar.pkg.toLowerCase(Locale.US).contains(q)) continue;
            LinearLayout r = new LinearLayout(act);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(10, 7, 10, 7);
            r.setClickable(true);
            M3Dialog.attachPressScale(r);
            r.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { act.openAppInfo(ar.pkg); }
            });

            ImageView iv = new ImageView(act);
            if (ar.icon != null) iv.setImageDrawable(ar.icon);
            else iv.setImageResource(R.drawable.ic_apps);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            r.addView(iv, new LinearLayout.LayoutParams(24, 24));

            LinearLayout tc = new LinearLayout(act);
            tc.setOrientation(LinearLayout.VERTICAL);
            tc.setPadding(9, 0, 4, 0);
            TextView t1 = new TextView(act);
            t1.setText(ar.label);
            t1.setTypeface(act.mBold);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
            t1.setTextColor(M3Ui.INK);
            t1.setSingleLine(true);
            t1.setEllipsize(TextUtils.TruncateAt.END);
            tc.addView(t1);
            TextView t2 = new TextView(act);
            t2.setText(fmtBytes(ar.apkBytes) + (ar.isSystem ? " · System" : " · User"));
            t2.setTypeface(act.mNorm);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            t2.setTextColor(M3Ui.INK2);
            tc.addView(t2);
            r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            ImageView ch = new ImageView(act);
            ch.setImageResource(R.drawable.ic_chevron);
            ch.setColorFilter(M3Ui.HINT, PorterDuff.Mode.SRC_IN);
            r.addView(ch, new LinearLayout.LayoutParams(11, 11));
            g.add(r);
            count++;
        }
        if (count == 0) {
            host.addView(M3Ui.makeEmptyText(act, "No matching apps", act.mNorm));
        } else {
            M3Ui.addSectionHeader(act, host, count + " apps", act.mStore.accent, act.mBold);
            M3Ui.addGroup(host, g);
        }
    }

    static void renderAppInfo(final SettingsActivity act, LinearLayout content, final String pkg) {
        final PackageManager pm = act.getPackageManager();
        ApplicationInfo ai;
        PackageInfo pi;
        try {
            ai = pm.getApplicationInfo(pkg, 0);
            pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS);
        } catch (Throwable e) {
            content.addView(M3Ui.makeEmptyText(act, "App not found: " + pkg, act.mNorm));
            return;
        }
        final String label = pm.getApplicationLabel(ai).toString();
        final boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        final boolean enabled = ai.enabled;
        final long apkBytes = new File(ai.sourceDir).exists() ? new File(ai.sourceDir).length() : 0L;
        final File dataDir = new File(ai.dataDir);
        final long dataBytes = dataDir.exists() ? dirSizeFast(dataDir, 2) : 0L;

        // Hero card
        LinearLayout hero = (LinearLayout) M3Ui.makeCustomCard(act, 12, 12, M3Ui.R_OUTER);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView ic = new ImageView(act);
        Drawable heroIc = AppIconHelper.loadIcon(act, pm, ai, label, act.mStore);
        if (heroIc != null) ic.setImageDrawable(heroIc);
        else ic.setImageResource(R.drawable.ic_apps);
        hero.addView(ic, new LinearLayout.LayoutParams(36, 36));
        TextView nm = new TextView(act);
        nm.setText(label);
        nm.setTypeface(act.mBold);
        nm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13.5f);
        nm.setTextColor(M3Ui.INK);
        nm.setPadding(0, 6, 0, 1);
        hero.addView(nm);
        TextView pv = new TextView(act);
        pv.setText("v" + (pi.versionName != null ? pi.versionName : "1.0") + " · " + pkg);
        pv.setTypeface(act.mNorm);
        pv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        pv.setTextColor(M3Ui.INK2);
        pv.setSingleLine(true);
        pv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        hero.addView(pv);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = 8;
        content.addView(hero, hLp);

        // Action pills (Open, Force stop, Uninstall / Disable)
        LinearLayout acts = new LinearLayout(act);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        final Intent launch = pm.getLaunchIntentForPackage(pkg);
        TextView openBtn = M3Ui.makePillBtn(act, "Open", launch != null,
                act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (launch != null) { try { act.startActivity(launch); } catch (Throwable ignored) { act.toast("Cannot launch"); } }
                        else act.toast("No launcher activity");
                    }
                });
        TextView stopBtn = M3Ui.makePillBtn(act, "Force stop", false,
                act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        forceStop(act, pkg);
                        act.toast("Stopped " + label);
                    }
                });
        TextView thirdBtn = M3Ui.makePillBtn(act, isSys ? (enabled ? "Disable" : "Enable") : "Uninstall",
                false, act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!isSys) {
                            try { act.startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg))); }
                            catch (Throwable ignored) {}
                        } else {
                            int nextState = enabled
                                    ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                                    : PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
                            try {
                                pm.setApplicationEnabledSetting(pkg, nextState, 0);
                                act.toast(label + (enabled ? " disabled" : " enabled"));
                                clearAppCache();
                                act.renderKeepScroll();
                            } catch (Throwable e) {
                                act.toast("Cannot toggle protected app");
                            }
                        }
                    }
                });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, 28, 1f); b1.rightMargin = 4;
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, 28, 1f); b2.rightMargin = 4;
        acts.addView(openBtn, b1);
        acts.addView(stopBtn, b2);
        acts.addView(thirdBtn, new LinearLayout.LayoutParams(0, 28, 1f));
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        aLp.bottomMargin = 10;
        content.addView(acts, aLp);

        // Storage & Cache
        M3Ui.addSectionHeader(act, content, "Storage & cache", act.mStore.accent, act.mBold);
        M3Ui.Group stor = new M3Ui.Group(act);
        stor.add(M3Ui.makeInfoRow(act, "App size", fmtBytes(apkBytes), act.mBold, act.mNorm));
        stor.add(M3Ui.makeInfoRow(act, "Data & cache", dataBytes > 0 ? fmtBytes(dataBytes) : "Protected", act.mBold, act.mNorm));
        if (!isSys) {
            final boolean onSd = (ai.flags & ApplicationInfo.FLAG_EXTERNAL_STORAGE) != 0;
            stor.add(M3Ui.makeRow(act, onSd ? "Move to internal storage" : "Move to SD card",
                    onSd ? "Currently on external storage" : "Free space on /data",
                    R.drawable.ic_sdcard, act.mStore.accent, act.mBold, act.mNorm, false,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            movePkgStorage(pm, pkg, !onSd, act);
                        }
                    }));
        }
        boolean notifEn = ExtraDevicePages.isAppNotifEnabled(pkg, ai.uid);
        stor.add(M3Ui.makeToggleRow(act, "Notifications", notifEn ? "Allowed" : "Muted",
                R.drawable.ic_notifications, 0xFFF2B8D4, notifEn, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        boolean ok = ExtraDevicePages.setAppNotifEnabled(pkg, ai.uid, on);
                        if (ok) sub.setText(on ? "Allowed" : "Muted");
                        else { sw.setChecked(!on, true); act.toast("Permission denied"); }
                    }
                }));
        stor.add(M3Ui.makeRow(act, "Clear cache", "Delete temporary files", R.drawable.ic_delete,
                act.mStore.accent, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        clearPkgCache(pm, pkg);
                        act.toast("Cache clear requested for " + label);
                    }
                }));
        stor.add(M3Ui.makeRow(act, "Clear data", "Reset app settings & accounts", R.drawable.ic_restart,
                M3Ui.DANGER, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showConfirm(act, "Clear " + label + " data?",
                                "All app files, settings, and databases will be permanently deleted.",
                                "Clear", M3Ui.DANGER, new M3Dialog.OnConfirm() {
                                    @Override public void onConfirm() {
                                        boolean ok = clearPkgData(act, pkg);
                                        act.toast(ok ? "Data cleared" : "Needs CLEAR_APP_USER_DATA");
                                    }
                                });
                    }
                }));
        M3Ui.addGroup(content, stor);

        // Permissions
        M3Ui.addSectionHeader(act, content, "Permissions", act.mStore.accent, act.mBold);
        M3Ui.Group perms = new M3Ui.Group(act);
        String[] req = pi.requestedPermissions;
        if (req == null || req.length == 0) {
            perms.add(M3Ui.makeInfoRow(act, "No permissions requested", "Runs without special access", act.mBold, act.mNorm));
        } else {
            int max = Math.min(req.length, 24);
            for (int i = 0; i < max; i++) {
                String shortName = req[i].replace("android.permission.", "").replace('_', ' ').toLowerCase(Locale.US);
                perms.add(M3Ui.makeInfoRow(act, shortName, req[i], act.mBold, act.mNorm));
            }
            if (req.length > max) {
                perms.add(M3Ui.makeInfoRow(act, "+" + (req.length - max) + " more", "System permissions", act.mBold, act.mNorm));
            }
        }
        M3Ui.addGroup(content, perms);
    }

    static void renderNotifications(final SettingsActivity act, LinearLayout content) {
        boolean peek = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_NOTIF_PEEK, 1) != 0;
        boolean lock = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_NOTIF_LOCK, 1) != 0;

        // App Notifications + Behavior
        M3Ui.Group appNG = new M3Ui.Group(act);
        appNG.add(M3Ui.makeRow(act, "App notifications", "Allow or mute alerts per app",
                R.drawable.ic_notifications, 0xFFF2B8D4, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_APP_NOTIFS, true); }
                }));
        M3Ui.addGroup(content, appNG);

        M3Ui.addSectionHeader(act, content, "Behavior", act.mStore.accent, act.mBold);
        M3Ui.Group beh = new M3Ui.Group(act);
        beh.add(M3Ui.makeToggleRow(act, "Heads-up peek", "Show banner alerts while active",
                R.drawable.ic_notifications, 0xFFF2B8D4, peek, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_NOTIF_PEEK, on ? 1 : 0);
                    }
                }));
        beh.add(M3Ui.makeToggleRow(act, "Lockscreen notifications", "Display alerts on lockscreen",
                lock, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_NOTIF_LOCK, on ? 1 : 0);
                    }
                }));
        M3Ui.addGroup(content, beh);

        // Quick Settings Tile Editor (in-place animated M3 reorder + live shade sync)
        M3Ui.addSectionHeader(act, content, "Quick Settings tile editor", act.mStore.accent, act.mBold);
        final List<String> order = new ArrayList<String>();
        for (String t : act.mStore.qsTiles.split(",")) {
            String s = t.trim();
            if (s.length() > 0 && !order.contains(s)) order.add(s);
        }
        final LinearLayout qsBox = new LinearLayout(act);
        qsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qbLp.bottomMargin = 10;
        content.addView(qsBox, qbLp);
        rebuildQsEditor(qsBox, order, act, -1, -1, 0f);

        // Status bar icon tuner
        M3Ui.addSectionHeader(act, content, "Status bar icon tuner", act.mStore.accent, act.mBold);
        final List<String> hidden = new ArrayList<String>();
        if (act.mStore.sbHide.length() > 0) {
            hidden.addAll(Arrays.asList(act.mStore.sbHide.split(",")));
        }
        M3Ui.Group sb = new M3Ui.Group(act);
        for (final String icName : SB_ICONS) {
            boolean shown = !hidden.contains(icName);
            sb.add(M3Ui.makeToggleRow(act, prettyTile(icName), shown ? "Shown in status bar" : "Hidden",
                    shown, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                        @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                            if (on) hidden.remove(icName);
                            else if (!hidden.contains(icName)) hidden.add(icName);
                            act.mStore.setStr(SettingsStore.KEY_SB_HIDE, join(hidden));
                            sub.setText(on ? "Shown in status bar" : "Hidden");
                        }
                    }));
        }
        M3Ui.addGroup(content, sb);
    }

    static void renderBattery(final SettingsActivity act, LinearLayout content) {
        Intent bi = act.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int lvl = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
        int sc = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
        int pct = (lvl >= 0 && sc > 0) ? Math.round(lvl * 100f / sc) : 0;
        int st = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1) : -1;
        int temp = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) : 0;
        int mv = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) : 0;
        int h = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN) : 0;
        int plugged = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0;
        String tech = bi != null && bi.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) != null
                ? bi.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) : "Li-ion";

        String statusStr = st == BatteryManager.BATTERY_STATUS_CHARGING ? "Charging"
                : (st == BatteryManager.BATTERY_STATUS_FULL ? "Full" : "Discharging");
        String healthStr = h == BatteryManager.BATTERY_HEALTH_GOOD ? "Good"
                : (h == BatteryManager.BATTERY_HEALTH_OVERHEAT ? "Overheat"
                : (h == BatteryManager.BATTERY_HEALTH_COLD ? "Cold" : "Normal"));
        String plugStr = plugged == BatteryManager.BATTERY_PLUGGED_AC ? "AC adapter"
                : (plugged == BatteryManager.BATTERY_PLUGGED_USB ? "USB" : "On battery");

        // M3 Hero pill battery card
        LinearLayout hero = (LinearLayout) M3Ui.makeCustomCard(act, 14, 14, M3Ui.R_OUTER);
        TextView big = new TextView(act);
        big.setText(pct + "%");
        big.setTypeface(act.mBold);
        big.setTextSize(TypedValue.COMPLEX_UNIT_PX, 34f);
        big.setTextColor(act.mStore.accent);
        hero.addView(big);

        TextView sub = new TextView(act);
        sub.setText(statusStr + " · " + plugStr);
        sub.setTypeface(act.mNorm);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        sub.setTextColor(M3Ui.INK2);
        hero.addView(sub);

        final float frac = Math.max(0.08f, Math.min(1f, pct / 100f));
        final int fillCol = pct <= 15 ? M3Ui.DANGER : act.mStore.accent;
        View pillBar = new View(act) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF r = new android.graphics.RectF();
            @Override protected void onDraw(android.graphics.Canvas c) {
                float w = getWidth(), h = getHeight(), rad = h * 0.5f;
                r.set(0f, 0f, w, h);
                p.setColor(M3Ui.PILL);
                c.drawRoundRect(r, rad, rad, p);
                float fw = Math.max(h, w * frac);
                r.set(0f, 0f, fw, h);
                p.setColor(fillCol);
                c.drawRoundRect(r, rad, rad, p);
            }
        };
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 18);
        tlp.topMargin = 10;
        hero.addView(pillBar, tlp);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = 10;
        content.addView(hero, hlp);

        // Battery Saver & Status bar percentage & Schedule
        boolean saver = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_BATTERY_SAVER, 0) != 0;
        boolean showPct = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_SHOW_BATT_PCT, 1) != 0;
        final int[] schedVals = { 0, 10, 15, 20, 25, 30 };
        final String[] schedLbls = { "Off", "At 10%", "At 15%", "At 20%", "At 25%", "At 30%" };
        int curSched = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_BATT_SCHED, 0);
        int sIdx = 0;
        for (int i = 0; i < schedVals.length; i++) if (schedVals[i] == curSched) sIdx = i;
        boolean autoOff = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_BATT_AUTO_OFF, 1) != 0;

        M3Ui.Group saverG = new M3Ui.Group(act);
        saverG.add(M3Ui.makeToggleRow(act, "Battery percentage", "Show % inside status bar battery pill",
                R.drawable.ic_battery, 0xFFA6DA95, showPct, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_SHOW_BATT_PCT, on ? 1 : 0);
                        act.toast(on ? "Battery % shown" : "Battery % hidden");
                    }
                }));
        saverG.add(M3Ui.makeToggleRow(act, "Battery saver", saver ? "Active · leaf shown in status bar" : "Reduces window & transition animations",
                R.drawable.ic_battery_chg, 0xFFA6DA95, saver, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setBatterySaver(on);
                        s.setText(on ? "Active · leaf shown in status bar" : "Reduces window & transition animations");
                    }
                }));
        final View schRow = M3Ui.makeRow(act, "Battery saver schedule", schedLbls[sIdx],
                R.drawable.ic_timer, 0xFFA6DA95, act.mBold, act.mNorm, true, null);
        final int fSIdx = sIdx;
        schRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showSingleChoice(act, "Turn on automatically", schedLbls, fSIdx, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.setInt(SettingsStore.KEY_BATT_SCHED, schedVals[w]);
                                ((TextView) schRow.getTag()).setText(schedLbls[w]);
                                act.toast("Schedule: " + schedLbls[w]);
                            }
                        });
            }
        });
        saverG.add(schRow);
        saverG.add(M3Ui.makeToggleRow(act, "Turn off when charged", "Disable saver above 90% on charger",
                autoOff, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView s, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_BATT_AUTO_OFF, on ? 1 : 0);
                    }
                }));
        M3Ui.addGroup(content, saverG);

        // On-demand battery & uptime breakdown (zero background polling)
        long upMin = android.os.SystemClock.uptimeMillis() / 60000L;
        long elMin = android.os.SystemClock.elapsedRealtime() / 60000L;
        long sleepMin = Math.max(0L, elMin - upMin);
        M3Ui.addSectionHeader(act, content, "Usage breakdown (since boot)", act.mStore.accent, act.mBold);
        M3Ui.Group useG = new M3Ui.Group(act);
        useG.add(M3Ui.makeInfoRow(act, "Awake time", upMin + " min active", act.mBold, act.mNorm));
        useG.add(M3Ui.makeInfoRow(act, "Deep sleep", sleepMin + " min suspended", act.mBold, act.mNorm));
        M3Ui.addGroup(content, useG);

        // Live metrics
        M3Ui.addSectionHeader(act, content, "Battery health & metrics", act.mStore.accent, act.mBold);
        M3Ui.Group m = new M3Ui.Group(act);
        m.add(M3Ui.makeInfoRow(act, "Health", healthStr + " (" + tech + ")", act.mBold, act.mNorm));
        m.add(M3Ui.makeInfoRow(act, "Temperature", (temp / 10f) + " °C", act.mBold, act.mNorm));
        m.add(M3Ui.makeInfoRow(act, "Voltage", mv + " mV", act.mBold, act.mNorm));
        m.add(M3Ui.makeInfoRow(act, "Memory budget", readRamSummary(), act.mBold, act.mNorm));
        M3Ui.addGroup(content, m);
    }

    @SuppressWarnings("deprecation")
    static void renderStorage(final SettingsActivity act, final LinearLayout content) {
        final LinearLayout host = new LinearLayout(act);
        host.setOrientation(LinearLayout.VERTICAL);
        content.addView(host);
        host.addView(M3Ui.makeEmptyText(act, "Calculating storage...", act.mNorm));

        new Thread(new Runnable() {
            @Override public void run() {
                final String[] names = { "/data", "/system", "/sdcard", "/cache" };
                final File[] paths = {
                        Environment.getDataDirectory(),
                        new File("/system"),
                        Environment.getExternalStorageDirectory(),
                        Environment.getDownloadCacheDirectory()
                };
                final int[] cols = { act.mStore.accent, 0xFF8AB4F8, 0xFF7DD9B2, 0xFFF5C36B };
                final long[] used = new long[4], total = new long[4], free = new long[4];
                for (int i = 0; i < 4; i++) {
                    try {
                        StatFs sf = new StatFs(paths[i].getAbsolutePath());
                        long bs = sf.getBlockSize();
                        total[i] = (sf.getBlockCount() * bs) / (1024L * 1024L);
                        free[i] = (sf.getAvailableBlocks() * bs) / (1024L * 1024L);
                        used[i] = Math.max(0L, total[i] - free[i]);
                    } catch (Throwable ignored) {}
                }
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (act.isFinishing() || act.mPage != SearchIndex.PAGE_STORAGE) return;
                        host.removeAllViews();

                        // Segmented M3 storage hero bar
                        LinearLayout hero = (LinearLayout) M3Ui.makeCustomCard(act, 12, 12, M3Ui.R_OUTER);
                        long totalAll = Math.max(1L, total[0] + total[1] + total[2] + total[3]);
                        long usedAll = used[0] + used[1] + used[2] + used[3];
                        long freeAll = free[0] + free[1] + free[2] + free[3];
                        TextView big = new TextView(act);
                        big.setText(usedAll + " MB used");
                        big.setTypeface(act.mBold);
                        big.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
                        big.setTextColor(M3Ui.INK);
                        hero.addView(big);
                        TextView sub = new TextView(act);
                        sub.setText(freeAll + " MB free of " + totalAll + " MB");
                        sub.setTypeface(act.mNorm);
                        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
                        sub.setTextColor(M3Ui.INK2);
                        hero.addView(sub);

                        LinearLayout bar = new LinearLayout(act);
                        bar.setOrientation(LinearLayout.HORIZONTAL);
                        for (int i = 0; i < 4; i++) {
                            View seg = new View(act);
                            seg.setBackground(M3Ui.roundRect(cols[i], 4f));
                            float wt = Math.max(0.04f, used[i] / (float) totalAll);
                            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, wt);
                            sl.rightMargin = 2;
                            bar.addView(seg, sl);
                        }
                        View freeSeg = new View(act);
                        freeSeg.setBackground(M3Ui.roundRect(M3Ui.PILL, 4f));
                        bar.addView(freeSeg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT,
                                Math.max(0.06f, freeAll / (float) totalAll)));
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 12);
                        blp.topMargin = 10;
                        hero.addView(bar, blp);

                        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        hlp.bottomMargin = 10;
                        host.addView(hero, hlp);

                        // Open in Files / Free up space shortcut
                        TextView openFiles = M3Ui.makePillBtn(act, "Open in Files · Free up space", true,
                                act.mStore.accent, act.mStore.accentOn, act.mBold, new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        try {
                                            Intent fi = new Intent();
                                            fi.setClassName("com.tassve.files", "com.tassve.files.FilesActivity");
                                            act.startActivity(fi);
                                        } catch (Throwable e) { act.toast("Files app unavailable"); }
                                    }
                                });
                        LinearLayout.LayoutParams ofLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
                        ofLp.bottomMargin = 10;
                        host.addView(openFiles, ofLp);

                        // Category breakdown (MediaStore)
                        long[] cats = ExtraDevicePages.queryMediaCategories(act);
                        String[] catNames = { "Images", "Videos", "Audio", "Downloads" };
                        int[] catCols = { 0xFF8AB4F8, 0xFFC6A0F6, 0xFFF2B8D4, 0xFF7DD9B2 };
                        M3Ui.addSectionHeader(act, host, "Categories", act.mStore.accent, act.mBold);
                        M3Ui.Group catG = new M3Ui.Group(act);
                        for (int ci = 0; ci < 4; ci++) {
                            catG.add(M3Ui.makeRow(act, catNames[ci], fmtBytes(cats[ci]),
                                    R.drawable.ic_storage, catCols[ci], act.mBold, act.mNorm, false, null));
                        }
                        M3Ui.addGroup(host, catG);

                        // SD Card Mount / Unmount / Format
                        final String sdPath = Environment.getExternalStorageDirectory().getAbsolutePath();
                        String sdState = Environment.getExternalStorageState();
                        boolean mounted = Environment.MEDIA_MOUNTED.equals(sdState);
                        M3Ui.addSectionHeader(act, host, "SD card", act.mStore.accent, act.mBold);
                        M3Ui.Group sdG = new M3Ui.Group(act);
                        sdG.add(M3Ui.makeRow(act, mounted ? "Unmount SD card" : "Mount SD card",
                                "State: " + sdState, R.drawable.ic_sdcard, 0xFFF5C36B, act.mBold, act.mNorm, false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        ExtraDevicePages.mountVolume(sdPath, !Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()), false, act);
                                    }
                                }));
                        sdG.add(M3Ui.makeRow(act, "Format SD card", "Erase all files on external storage",
                                R.drawable.ic_delete, M3Ui.DANGER, act.mBold, act.mNorm, false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        M3Dialog.showConfirm(act, "Format SD card?",
                                                "All photos, music, and files on the SD card will be erased.",
                                                "Format", M3Ui.DANGER, new M3Dialog.OnConfirm() {
                                                    @Override public void onConfirm() {
                                                        ExtraDevicePages.mountVolume(sdPath, false, true, act);
                                                    }
                                                });
                                    }
                                }));
                        M3Ui.addGroup(host, sdG);

                        // Tappable breakdown
                        M3Ui.addSectionHeader(act, host, "Partitions", act.mStore.accent, act.mBold);
                        M3Ui.Group parts = new M3Ui.Group(act);
                        for (int i = 0; i < 4; i++) {
                            final int idx = i;
                            LinearLayout r = new LinearLayout(act);
                            r.setOrientation(LinearLayout.HORIZONTAL);
                            r.setGravity(Gravity.CENTER_VERTICAL);
                            r.setPadding(11, 9, 10, 9);
                            r.setClickable(true);
                            M3Dialog.attachPressScale(r);
                            r.setOnClickListener(new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    if (idx == 0) {
                                        act.navigateTo(SearchIndex.PAGE_APPS, true);
                                    } else {
                                        M3Dialog.showInfo(act, names[idx],
                                                "Path: " + paths[idx].getAbsolutePath()
                                                        + "\nUsed: " + used[idx] + " MB"
                                                        + "\nFree: " + free[idx] + " MB"
                                                        + "\nTotal: " + total[idx] + " MB",
                                                act.mStore.accent);
                                    }
                                }
                            });
                            View dot = new View(act);
                            dot.setBackground(M3Ui.oval(cols[i]));
                            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(10, 10);
                            dlp.rightMargin = 9;
                            r.addView(dot, dlp);
                            LinearLayout tc = new LinearLayout(act);
                            tc.setOrientation(LinearLayout.VERTICAL);
                            TextView t1 = new TextView(act);
                            t1.setText(names[i]);
                            t1.setTypeface(act.mBold);
                            t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
                            t1.setTextColor(M3Ui.INK);
                            tc.addView(t1);
                            TextView t2 = new TextView(act);
                            t2.setText(used[i] + " MB used · " + free[i] + " MB free");
                            t2.setTypeface(act.mNorm);
                            t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.7f);
                            t2.setTextColor(M3Ui.INK2);
                            tc.addView(t2);
                            r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                            ImageView ch = new ImageView(act);
                            ch.setImageResource(R.drawable.ic_chevron);
                            ch.setColorFilter(M3Ui.HINT, PorterDuff.Mode.SRC_IN);
                            r.addView(ch, new LinearLayout.LayoutParams(11, 11));
                            parts.add(r);
                        }
                        M3Ui.addGroup(host, parts);

                        // One-tap clear cached data
                        M3Ui.Group cl = new M3Ui.Group(act);
                        cl.add(M3Ui.makeRow(act, "Clear cached data", "Free up temporary app caches",
                                R.drawable.ic_delete, act.mStore.accent, act.mBold, act.mNorm, false,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        M3Dialog.showConfirm(act, "Clear cached data?",
                                                "This clears temporary cache files for all apps.",
                                                "Clear", act.mStore.accent, new M3Dialog.OnConfirm() {
                                                    @Override public void onConfirm() {
                                                        freeAllCaches(act.getPackageManager());
                                                        act.toast("Cleared app caches");
                                                        act.renderKeepScroll();
                                                    }
                                                });
                                    }
                                }));
                        M3Ui.addGroup(host, cl);
                    }
                });
            }
        }).start();
    }

    private static void rebuildQsEditor(final LinearLayout qsBox, final List<String> order,
                                        final SettingsActivity act, final int animFrom, final int animTo, final float dy) {
        qsBox.removeAllViews();
        int totalRows = order.size() + 1;
        for (int i = 0; i < order.size(); i++) {
            final int idx = i;
            final String tile = order.get(i);
            boolean inPeek = (i < 4);
            float topR = (i == 0) ? M3Ui.R_OUTER : M3Ui.R_INNER;
            float botR = (i == totalRows - 1) ? M3Ui.R_OUTER : M3Ui.R_INNER;

            LinearLayout r = new LinearLayout(act);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(11, 5, 7, 5);
            r.setBackground(M3Ui.roundRectCorners(M3Ui.CARD, topR, botR));

            View dot = new View(act);
            dot.setBackground(M3Ui.oval(inPeek ? act.mStore.accent : M3Ui.HINT));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(6, 6);
            dlp.rightMargin = 8;
            r.addView(dot, dlp);

            TextView tv = new TextView(act);
            tv.setText((idx + 1) + ". " + prettyTile(tile));
            tv.setTypeface(act.mBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
            tv.setTextColor(inPeek ? M3Ui.INK : M3Ui.INK2);
            r.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (idx > 0) {
                r.addView(makeSmallIconBtn(act, R.drawable.ic_up, act.mStore.accent, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        View curV = qsBox.getChildAt(idx);
                        View dstV = qsBox.getChildAt(idx - 1);
                        float dY = (curV != null && dstV != null) ? (curV.getTop() - dstV.getTop()) : 38f;
                        Collections.swap(order, idx, idx - 1);
                        String joined = join(order);
                        act.mStore.qsTiles = joined;
                        act.mStore.putSysStr(SettingsStore.KEY_QS_TILES, joined);
                        act.mStore.broadcast();
                        rebuildQsEditor(qsBox, order, act, idx - 1, idx, dY);
                    }
                }));
            } else {
                r.addView(makeIconSpacer(act));
            }
            if (idx < order.size() - 1) {
                r.addView(makeSmallIconBtn(act, R.drawable.ic_down, act.mStore.accent, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        View curV = qsBox.getChildAt(idx);
                        View dstV = qsBox.getChildAt(idx + 1);
                        float dY = (curV != null && dstV != null) ? (dstV.getTop() - curV.getTop()) : 38f;
                        Collections.swap(order, idx, idx + 1);
                        String joined = join(order);
                        act.mStore.qsTiles = joined;
                        act.mStore.putSysStr(SettingsStore.KEY_QS_TILES, joined);
                        act.mStore.broadcast();
                        rebuildQsEditor(qsBox, order, act, idx + 1, idx, -dY);
                    }
                }));
            } else {
                r.addView(makeIconSpacer(act));
            }

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = M3Ui.GAP_ROW;
            qsBox.addView(r, lp);
        }

        View chooseRow = M3Ui.makeRow(act, "Choose active tiles", "Add or remove shade tiles",
                R.drawable.ic_tune, act.mStore.accent, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean[] checked = new boolean[ALL_QS.length];
                        for (int i = 0; i < ALL_QS.length; i++) checked[i] = order.contains(ALL_QS[i]);
                        M3Dialog.showMultiChoice(act, "Quick Settings tiles", ALL_QS, checked,
                                act.mStore.accent, new M3Dialog.OnMultiSave() {
                                    @Override public void onSave(boolean[] res) {
                                        List<String> next = new ArrayList<String>();
                                        for (int i = 0; i < ALL_QS.length; i++) if (res[i]) next.add(ALL_QS[i]);
                                        if (next.isEmpty()) next.add("wifi");
                                        order.clear();
                                        order.addAll(next);
                                        String joined = join(order);
                                        act.mStore.qsTiles = joined;
                                        act.mStore.putSysStr(SettingsStore.KEY_QS_TILES, joined);
                                        act.mStore.broadcast();
                                        rebuildQsEditor(qsBox, order, act, -1, -1, 0f);
                                    }
                                });
                    }
                });
        chooseRow.setBackground(M3Ui.rowBg(M3Ui.CARD, M3Ui.CARD_PRESS, M3Ui.R_INNER, M3Ui.R_OUTER));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = M3Ui.GAP_ROW;
        qsBox.addView(chooseRow, clp);

        final long dur = act.mStore.animMs(220L);
        if (dur > 0L && animFrom >= 0 && animTo >= 0) {
            final View a = qsBox.getChildAt(animFrom);
            final View b = qsBox.getChildAt(animTo);
            if (a != null && b != null) {
                a.setTranslationY(dy);
                b.setTranslationY(-dy);
                qsBox.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        android.view.ViewTreeObserver vto = qsBox.getViewTreeObserver();
                        if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                        android.view.animation.DecelerateInterpolator interp =
                                new android.view.animation.DecelerateInterpolator(2.2f);
                        a.animate().translationY(0f).setDuration(dur).setInterpolator(interp).start();
                        b.animate().translationY(0f).setDuration(dur).setInterpolator(interp).start();
                        return true;
                    }
                });
            }
        }
    }

    private static View makeIconSpacer(SettingsActivity act) {
        View sp = new View(act);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(26, 26);
        lp.leftMargin = 3;
        sp.setLayoutParams(lp);
        return sp;
    }

    private static View makeSmallIconBtn(SettingsActivity act, int res, int col, View.OnClickListener click) {
        ImageView iv = new ImageView(act);
        iv.setImageResource(res);
        iv.setColorFilter(col, PorterDuff.Mode.SRC_IN);
        iv.setPadding(5, 5, 5, 5);
        iv.setBackground(M3Ui.pillBg(M3Ui.PILL, M3Ui.mix(M3Ui.PILL, col, 0.30f), 13f));
        iv.setClickable(true);
        M3Dialog.attachPressScale(iv);
        iv.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(26, 26);
        lp.leftMargin = 3;
        iv.setLayoutParams(lp);
        return iv;
    }

    private static String prettyTile(String t) {
        if ("wifi".equals(t)) return "Wi-Fi";
        if ("data".equals(t)) return "Mobile data";
        if ("bt".equals(t)) return "Bluetooth";
        if ("rotate".equals(t)) return "Auto-rotate";
        if ("sound".equals(t)) return "Sound";
        if ("airplane".equals(t)) return "Airplane";
        if ("battery".equals(t)) return "Battery";
        if ("settings".equals(t)) return "Settings";
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        return sb.toString();
    }

    private static void forceStop(SettingsActivity act, String pkg) {
        ActivityManager am = (ActivityManager) act.getSystemService(SettingsActivity.ACTIVITY_SERVICE);
        if (am == null) return;
        try {
            Method m = am.getClass().getMethod("forceStopPackage", String.class);
            m.invoke(am, pkg);
        } catch (Throwable ignored) {
            try { am.killBackgroundProcesses(pkg); } catch (Throwable ignored2) {}
        }
    }

    private static void clearPkgCache(PackageManager pm, String pkg) {
        try {
            Class<?> obs = Class.forName("android.content.pm.IPackageDataObserver");
            Method m = pm.getClass().getMethod("deleteApplicationCacheFiles", String.class, obs);
            m.invoke(pm, pkg, null);
        } catch (Throwable ignored) {}
    }

    private static boolean clearPkgData(SettingsActivity act, String pkg) {
        ActivityManager am = (ActivityManager) act.getSystemService(SettingsActivity.ACTIVITY_SERVICE);
        if (am == null) return false;
        try {
            Class<?> obs = Class.forName("android.content.pm.IPackageDataObserver");
            Method m = am.getClass().getMethod("clearApplicationUserData", String.class, obs);
            return Boolean.TRUE.equals(m.invoke(am, pkg, null));
        } catch (Throwable ignored) { return false; }
    }

    private static void freeAllCaches(PackageManager pm) {
        try {
            Class<?> obs = Class.forName("android.content.pm.IPackageDataObserver");
            Method m = pm.getClass().getMethod("freeStorageAndNotify", long.class, obs);
            m.invoke(pm, Long.MAX_VALUE, null);
        } catch (Throwable ignored) {}
    }

    private static void movePkgStorage(PackageManager pm, String pkg, boolean toSd, SettingsActivity act) {
        try {
            int flag = toSd ? 2 : 1; // MOVE_EXTERNAL_MEDIA=2, MOVE_INTERNAL=1
            Class<?> obs = Class.forName("android.content.pm.IPackageMoveObserver");
            Method m = pm.getClass().getMethod("movePackage", String.class, obs, int.class);
            m.invoke(pm, pkg, null, flag);
            act.toast(toSd ? "Moving to SD card..." : "Moving to internal storage...");
        } catch (Throwable e) {
            act.toast("Move unavailable for this app");
        }
    }

    private static long dirSizeFast(File dir, int depth) {
        if (depth < 0 || dir == null || !dir.isDirectory()) return 0L;
        File[] list = dir.listFiles();
        if (list == null) return 0L;
        long sum = 0L;
        for (File f : list) {
            sum += f.isDirectory() ? dirSizeFast(f, depth - 1) : f.length();
        }
        return sum;
    }

    static String fmtBytes(long b) {
        if (b >= 1024L * 1024L) return String.format(Locale.US, "%.1f MB", b / (1024f * 1024f));
        return Math.max(1L, b / 1024L) + " KB";
    }

    static String readRamSummary() {
        long totalKb = 0, freeKb = 0, cachedKb = 0;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/meminfo"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("MemTotal:")) totalKb = parseKb(line);
                else if (line.startsWith("MemFree:")) freeKb = parseKb(line);
                else if (line.startsWith("Cached:")) cachedKb = parseKb(line);
            }
        } catch (Throwable ignored) {}
        finally { if (br != null) try { br.close(); } catch (Throwable ignored) {} }
        if (totalKb <= 0) return "270 MB hardware cap";
        return ((freeKb + cachedKb) / 1024L) + " MB available / " + (totalKb / 1024L) + " MB (270 MB cap)";
    }

    private static long parseKb(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length >= 2) { try { return Long.parseLong(parts[1]); } catch (Throwable ignored) {} }
        return 0L;
    }
}
