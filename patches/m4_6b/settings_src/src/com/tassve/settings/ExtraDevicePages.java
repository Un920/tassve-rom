package com.tassve.settings;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Debug;
import android.os.Environment;
import android.os.IBinder;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Extra M4.7G native M3 screens:
 *  - Default apps (Item 11)
 *  - Device care: Battery / RAM / Storage dashboard (Item 12)
 *  - App notifications list & per-app toggle helper (Items 13 & 15)
 *  - Running services / Memory on-demand snapshot (Item 31)
 *  - MediaStore storage category breakdown & SD card mount/unmount/format helpers (Items 23, 24, 25)
 */
final class ExtraDevicePages {
    private static final int C_APPS = 0xFFFFB4AB;
    private static final int C_BATT = 0xFFA6DA95;
    private static final int C_STOR = 0xFFF5C36B;
    private static final int C_NOTIF = 0xFFF2B8D4;

    // ---------------- Item 11: Default Apps ----------------
    static void renderDefaultApps(final SettingsActivity act, LinearLayout content) {
        M3Ui.Group g = new M3Ui.Group(act);
        g.add(makeDefaultPickerRow(act, "Home app", new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)));
        g.add(makeDefaultPickerRow(act, "Browser app", new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))));
        g.add(makeDefaultPickerRow(act, "Phone app", new Intent(Intent.ACTION_DIAL, Uri.parse("tel:123"))));

        final PackageManager pm = act.getPackageManager();
        String smsPkg = SettingsStore.getSecureStr(act.getContentResolver(), "sms_default_application", "com.tassve.messages");
        g.add(M3Ui.makeRow(act, "SMS app", appLabel(pm, smsPkg), R.drawable.ic_default_apps, C_APPS,
                act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        List<ResolveInfo> list = pm.queryIntentActivities(
                                new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), 0);
                        showAppChoice(act, "Default SMS app", list, new OnPkgPick() {
                            @Override public void onPick(String pkg) {
                                act.mStore.putSecureStr("sms_default_application", pkg);
                                act.toast("SMS app set to " + appLabel(pm, pkg));
                                act.renderKeepScroll();
                            }
                        });
                    }
                }));
        M3Ui.addGroup(content, g);

        M3Ui.Group clr = new M3Ui.Group(act);
        clr.add(M3Ui.makeRow(act, "Clear all preferred apps", "Prompt again when opening links/actions",
                R.drawable.ic_restart, act.mStore.accent, act.mBold, act.mNorm, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int n = 0;
                        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                            try { pm.clearPackagePreferredActivities(ai.packageName); n++; } catch (Throwable ignored) {}
                        }
                        act.toast("Cleared defaults across " + n + " apps");
                    }
                }));
        M3Ui.addGroup(content, clr);
    }

    private interface OnPkgPick { void onPick(String pkg); }

    private static View makeDefaultPickerRow(final SettingsActivity act, final String title, final Intent probe) {
        final PackageManager pm = act.getPackageManager();
        ResolveInfo cur = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY);
        String curLbl = cur != null ? cur.loadLabel(pm).toString() : "None";
        return M3Ui.makeRow(act, title, curLbl, R.drawable.ic_default_apps, C_APPS,
                act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        List<ResolveInfo> list = pm.queryIntentActivities(probe, 0);
                        if (list == null || list.isEmpty()) { act.toast("No apps available"); return; }
                        showAppChoice(act, title, list, new OnPkgPick() {
                            @Override public void onPick(String pkg) {
                                act.toast("Clear defaults in App info to change " + title);
                                act.openAppInfo(pkg);
                            }
                        });
                    }
                });
    }

    private static void showAppChoice(final SettingsActivity act, String title, final List<ResolveInfo> list, final OnPkgPick cb) {
        if (list == null || list.isEmpty()) { act.toast("No matching apps"); return; }
        PackageManager pm = act.getPackageManager();
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) labels[i] = list.get(i).loadLabel(pm).toString();
        M3Dialog.showSingleChoice(act, title, labels, 0, act.mStore.accent,
                new M3Dialog.OnIndex() {
                    @Override public void onSelect(int w) {
                        cb.onPick(list.get(w).activityInfo.packageName);
                    }
                });
    }

    private static String appLabel(PackageManager pm, String pkg) {
        try { return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (Throwable ignored) { return pkg; }
    }

    // ---------------- Item 12: Device Care ----------------
    @SuppressWarnings("deprecation")
    static void renderDeviceCare(final SettingsActivity act, LinearLayout content) {
        Intent bi = act.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int lvl = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
        int sc = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
        int battPct = lvl >= 0 && sc > 0 ? Math.round(lvl * 100f / sc) : 0;

        long freeDataMb = 0;
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            freeDataMb = (sf.getAvailableBlocks() * (long) sf.getBlockSize()) / (1024L * 1024L);
        } catch (Throwable ignored) {}

        LinearLayout hero = (LinearLayout) M3Ui.makeCustomCard(act, 14, 14, M3Ui.R_OUTER);
        TextView hTitle = new TextView(act);
        hTitle.setText("Device care");
        hTitle.setTypeface(act.mBold);
        hTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        hTitle.setTextColor(act.mStore.accent);
        hero.addView(hTitle);
        TextView hSub = new TextView(act);
        hSub.setText("Battery " + battPct + "% · " + DevicePages.readRamSummary() + " · " + freeDataMb + " MB free");
        hSub.setTypeface(act.mNorm);
        hSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        hSub.setTextColor(M3Ui.INK2);
        hSub.setPadding(0, 3, 0, 10);
        hero.addView(hSub);

        TextView optBtn = M3Ui.makePillBtn(act, "Optimize now", true, act.mStore.accent, act.mStore.accentOn,
                act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int killed = freeBackgroundRam(act);
                        act.toast("Freed background memory (" + killed + " apps)");
                        act.renderKeepScroll();
                    }
                });
        hero.addView(optBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = 10;
        content.addView(hero, hlp);

        M3Ui.Group g = new M3Ui.Group(act);
        g.add(M3Ui.makeRow(act, "Battery", battPct + "% · percentage & schedule", R.drawable.ic_battery,
                C_BATT, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_BATTERY, true); }
                }));
        g.add(M3Ui.makeRow(act, "Memory (RAM)", DevicePages.readRamSummary(), R.drawable.ic_memory,
                0xFF8AB4F8, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_RUNNING_SERVICES, true); }
                }));
        g.add(M3Ui.makeRow(act, "Storage", freeDataMb + " MB free on /data", R.drawable.ic_storage,
                C_STOR, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_STORAGE, true); }
                }));
        M3Ui.addGroup(content, g);
    }

    private static int freeBackgroundRam(Context ctx) {
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return 0;
        int n = 0;
        PackageManager pm = ctx.getPackageManager();
        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
            if (ai.packageName.equals(ctx.getPackageName())) continue;
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            try { am.killBackgroundProcesses(ai.packageName); n++; } catch (Throwable ignored) {}
        }
        return n;
    }

    // ---------------- Items 13 & 15: Per-app Notifications ----------------
    static boolean isAppNotifEnabled(String pkg, int uid) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "notification");
            Object nm = Class.forName("android.app.INotificationManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            return Boolean.TRUE.equals(nm.getClass().getMethod("areNotificationsEnabledForPackage", String.class, int.class)
                    .invoke(nm, pkg, uid));
        } catch (Throwable ignored) { return true; }
    }

    static boolean setAppNotifEnabled(String pkg, int uid, boolean en) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "notification");
            Object nm = Class.forName("android.app.INotificationManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            nm.getClass().getMethod("setNotificationsEnabledForPackage", String.class, int.class, boolean.class)
                    .invoke(nm, pkg, uid, en);
            return true;
        } catch (Throwable ignored) { return false; }
    }

    static void renderAppNotifs(final SettingsActivity act, LinearLayout content) {
        PackageManager pm = act.getPackageManager();
        List<ApplicationInfo> apps = new ArrayList<ApplicationInfo>();
        for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
            if (pm.getLaunchIntentForPackage(ai.packageName) != null) apps.add(ai);
        }
        Collections.sort(apps, new Comparator<ApplicationInfo>() {
            @Override public int compare(ApplicationInfo a, ApplicationInfo b) {
                return appLabel(act.getPackageManager(), a.packageName)
                        .compareToIgnoreCase(appLabel(act.getPackageManager(), b.packageName));
            }
        });
        M3Ui.addSectionHeader(act, content, apps.size() + " apps", act.mStore.accent, act.mBold);
        M3Ui.Group g = new M3Ui.Group(act);
        for (final ApplicationInfo ai : apps) {
            boolean en = isAppNotifEnabled(ai.packageName, ai.uid);
            g.add(M3Ui.makeToggleRow(act, appLabel(pm, ai.packageName), en ? "Allowed" : "Muted",
                    R.drawable.ic_notifications, C_NOTIF, en, act.mStore, act.mBold, act.mNorm,
                    new M3Ui.OnToggle() {
                        @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                            boolean ok = setAppNotifEnabled(ai.packageName, ai.uid, on);
                            if (ok) sub.setText(on ? "Allowed" : "Muted");
                            else { sw.setChecked(!on, true); act.toast("Permission denied"); }
                        }
                    }));
        }
        M3Ui.addGroup(content, g);
    }

    // ---------------- Item 31: Running Services (On-demand, ZERO background overhead) ----------------
    static void renderRunningServices(final SettingsActivity act, LinearLayout content) {
        final ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) {
            content.addView(M3Ui.makeEmptyText(act, "ActivityManager unavailable", act.mNorm));
            return;
        }
        M3Ui.Group top = new M3Ui.Group(act);
        top.add(M3Ui.makeInfoRow(act, "RAM snapshot", DevicePages.readRamSummary(), act.mBold, act.mNorm));
        top.add(M3Ui.makeRow(act, "Refresh", "On-demand snapshot (zero polling)", R.drawable.ic_refresh,
                act.mStore.accent, act.mBold, act.mNorm, false, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.renderKeepScroll(); }
                }));
        M3Ui.addGroup(content, top);

        List<ActivityManager.RunningServiceInfo> svcs = am.getRunningServices(40);
        M3Ui.addSectionHeader(act, content, (svcs != null ? svcs.size() : 0) + " running services", act.mStore.accent, act.mBold);
        M3Ui.Group g = new M3Ui.Group(act);
        if (svcs != null) {
            for (final ActivityManager.RunningServiceInfo rsi : svcs) {
                int pssKb = 0;
                try {
                    Debug.MemoryInfo[] mi = am.getProcessMemoryInfo(new int[] { rsi.pid });
                    if (mi != null && mi.length > 0) pssKb = mi[0].getTotalPss();
                } catch (Throwable ignored) {}
                final String pkg = rsi.service.getPackageName();
                final String cls = rsi.service.getShortClassName();
                g.add(M3Ui.makeRow(act, pkg, cls + " · " + (pssKb / 1024f > 0.1f ? String.format("%.1f MB", pssKb / 1024f) : (pssKb + " KB")),
                        R.drawable.ic_memory, 0xFF8AB4F8, act.mBold, act.mNorm, false,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                M3Dialog.showConfirm(act, "Stop " + pkg + "?",
                                        "Stops background processes for this app.",
                                        "Stop", M3Ui.DANGER, new M3Dialog.OnConfirm() {
                                            @Override public void onConfirm() {
                                                am.killBackgroundProcesses(pkg);
                                                act.toast("Stopped " + pkg);
                                                act.renderKeepScroll();
                                            }
                                        });
                            }
                        }));
            }
        }
        M3Ui.addGroup(content, g);
    }

    // ---------------- Item 23: MediaStore Category Totals ----------------
    static long[] queryMediaCategories(Context ctx) {
        // [images, videos, audio, docs]
        long[] res = new long[4];
        res[0] = sumMediaColumn(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        res[1] = sumMediaColumn(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
        res[2] = sumMediaColumn(ctx, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
        try {
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dl != null && dl.exists()) res[3] = dirSizeShallow(dl, 2);
        } catch (Throwable ignored) {}
        return res;
    }

    private static long sumMediaColumn(Context ctx, Uri uri) {
        long sum = 0L;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, new String[] { "_size" }, null, null, null);
            while (c != null && c.moveToNext()) sum += Math.max(0L, c.getLong(0));
        } catch (Throwable ignored) {}
        finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} }
        return sum;
    }

    private static long dirSizeShallow(File d, int depth) {
        if (depth < 0 || d == null || !d.isDirectory()) return 0L;
        File[] list = d.listFiles();
        if (list == null) return 0L;
        long sum = 0L;
        for (File f : list) sum += f.isDirectory() ? dirSizeShallow(f, depth - 1) : f.length();
        return sum;
    }

    // ---------------- Item 24: SD Card Mount / Unmount / Format ----------------
    static void mountVolume(String path, boolean mount, boolean format, SettingsActivity act) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "mount");
            Object ms = Class.forName("android.os.storage.IMountService$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            if (format) {
                ms.getClass().getMethod("formatVolume", String.class).invoke(ms, path);
                act.toast("Format requested for " + path);
            } else if (mount) {
                ms.getClass().getMethod("mountVolume", String.class).invoke(ms, path);
                act.toast("Mounting " + path);
            } else {
                ms.getClass().getMethod("unmountVolume", String.class, boolean.class, boolean.class)
                        .invoke(ms, path, true, false);
                act.toast("Unmounting " + path);
            }
        } catch (Throwable e) {
            act.toast("Volume action unavailable on emulator");
        }
    }
}
