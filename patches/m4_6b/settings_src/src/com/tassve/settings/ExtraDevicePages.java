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

    // ---------------- Item 12: Rich Animated M3 Device Care ----------------
    @SuppressWarnings("deprecation")
    static void renderDeviceCare(final SettingsActivity act, LinearLayout content) {
        Intent bi = act.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int lvl = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
        int sc = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
        int battPct = lvl >= 0 && sc > 0 ? Math.round(lvl * 100f / sc) : 0;

        long freeDataMb = 0, totalDataMb = 1;
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long bs = sf.getBlockSize();
            freeDataMb = (sf.getAvailableBlocks() * bs) / (1024L * 1024L);
            totalDataMb = Math.max(1L, (sf.getBlockCount() * bs) / (1024L * 1024L));
        } catch (Throwable ignored) {}
        int storUsedPct = Math.max(4, Math.min(100, Math.round((totalDataMb - freeDataMb) * 100f / totalDataMb)));

        int ramAvailMb = 120, ramCapMb = 270;
        try {
            ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            if (am != null) {
                am.getMemoryInfo(mi);
                ramAvailMb = (int) (mi.availMem / (1024L * 1024L));
            }
        } catch (Throwable ignored) {}
        int ramUsedMb = Math.max(20, ramCapMb - Math.min(ramCapMb, ramAvailMb));
        int ramUsedPct = Math.max(5, Math.min(100, Math.round(ramUsedMb * 100f / ramCapMb)));

        int score = Math.max(50, Math.min(100, Math.round(
                (100 - ramUsedPct) * 0.45f + (100 - storUsedPct) * 0.30f + Math.max(40, battPct) * 0.25f + 18)));
        String grade = score >= 88 ? "Great" : (score >= 70 ? "Good" : "Needs care");

        LinearLayout hero = (LinearLayout) M3Ui.makeCustomCard(act, 12, 12, M3Ui.R_OUTER);
        LinearLayout topRow = new LinearLayout(act);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        final HealthRingView ring = new HealthRingView(act, score, grade, act.mStore.accent, act.mBold, act.mNorm);
        ring.setAnimDuration(act.mStore.animMs(520L));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(78, 78);
        rLp.rightMargin = 11;
        topRow.addView(ring, rLp);

        LinearLayout bars = new LinearLayout(act);
        bars.setOrientation(LinearLayout.VERTICAL);
        bars.addView(makeCareBar(act, "Battery", battPct + "%", battPct, C_BATT));
        bars.addView(makeCareBar(act, "RAM", ramUsedMb + "/" + ramCapMb + " MB", ramUsedPct, 0xFF8AB4F8));
        bars.addView(makeCareBar(act, "Storage", (totalDataMb - freeDataMb) + "/" + totalDataMb + " MB", storUsedPct, C_STOR));
        topRow.addView(bars, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hero.addView(topRow);

        TextView optBtn = M3Ui.makePillBtn(act, "Optimize now", true, act.mStore.accent, act.mStore.accentOn,
                act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int killed = freeBackgroundRam(act);
                        act.toast("Optimized · freed " + killed + " background apps");
                        ring.pulseScore(Math.min(100, ring.mScore + 3));
                    }
                });
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        oLp.topMargin = 10;
        hero.addView(optBtn, oLp);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = 10;
        content.addView(hero, hlp);

        M3Ui.Group g = new M3Ui.Group(act);
        g.add(M3Ui.makeRow(act, "Battery", battPct + "% · percentage & schedule", R.drawable.ic_battery,
                C_BATT, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_BATTERY, true); }
                }));
        g.add(M3Ui.makeRow(act, "Memory (RAM)", ramUsedMb + " MB used · " + ramAvailMb + " MB free", R.drawable.ic_memory,
                0xFF8AB4F8, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_RUNNING_SERVICES, true); }
                }));
        g.add(M3Ui.makeRow(act, "Storage", freeDataMb + " MB free on /data", R.drawable.ic_storage,
                C_STOR, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_STORAGE, true); }
                }));
        M3Ui.addGroup(content, g);
    }

    private static View makeCareBar(SettingsActivity act, String label, String val, final int pct, final int col) {
        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.bottomMargin = 5;
        wrap.setLayoutParams(wlp);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView t1 = new TextView(act);
        t1.setText(label);
        t1.setTypeface(act.mBold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        t1.setTextColor(M3Ui.INK);
        row.addView(t1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t2 = new TextView(act);
        t2.setText(val);
        t2.setTypeface(act.mNorm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.0f);
        t2.setTextColor(M3Ui.INK2);
        row.addView(t2);
        wrap.addView(row);

        final float target = Math.max(0.06f, Math.min(1f, pct / 100f));
        View bar = new View(act) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF r = new android.graphics.RectF();
            @Override protected void onDraw(android.graphics.Canvas c) {
                float w = getWidth(), h = getHeight(), rad = h * 0.5f;
                r.set(0f, 0f, w, h);
                p.setColor(M3Ui.PILL);
                c.drawRoundRect(r, rad, rad, p);
                r.set(0f, 0f, Math.max(h, w * target), h);
                p.setColor(col);
                c.drawRoundRect(r, rad, rad, p);
            }
        };
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 7);
        blp.topMargin = 2;
        wrap.addView(bar, blp);
        return wrap;
    }

    private static final class HealthRingView extends View {
        private final android.graphics.Paint mTrack = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint mArc = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint mNum = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint mLbl = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF mRect = new android.graphics.RectF();
        int mScore;
        private float mSweep;
        private final String mGrade;
        private long mDur = 520L;

        HealthRingView(Context c, int score, String grade, int accent, android.graphics.Typeface bold, android.graphics.Typeface norm) {
            super(c);
            mScore = score;
            mGrade = grade;
            mTrack.setStyle(android.graphics.Paint.Style.STROKE);
            mTrack.setStrokeWidth(7f);
            mTrack.setColor(M3Ui.PILL);
            mArc.setStyle(android.graphics.Paint.Style.STROKE);
            mArc.setStrokeWidth(7f);
            mArc.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            mArc.setColor(accent);
            mNum.setTypeface(bold);
            mNum.setTextAlign(android.graphics.Paint.Align.CENTER);
            mNum.setColor(M3Ui.INK);
            mNum.setTextSize(20f);
            mLbl.setTypeface(norm);
            mLbl.setTextAlign(android.graphics.Paint.Align.CENTER);
            mLbl.setColor(M3Ui.INK2);
            mLbl.setTextSize(8.5f);
            mSweep = score * 3.6f;
        }

        void setAnimDuration(long d) { mDur = d; }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (mDur > 0L) {
                mSweep = 0f;
                post(new Runnable() {
                    @Override public void run() {
                        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, mScore * 3.6f);
                        va.setDuration(mDur);
                        va.setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f));
                        va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                                mSweep = (Float) a.getAnimatedValue();
                                invalidate();
                            }
                        });
                        va.start();
                    }
                });
            }
        }

        void pulseScore(int next) {
            mScore = next;
            if (mDur > 0L) {
                android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(mSweep, next * 3.6f);
                va.setDuration(300L);
                va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                        mSweep = (Float) a.getAnimatedValue();
                        invalidate();
                    }
                });
                va.start();
            } else {
                mSweep = next * 3.6f;
                invalidate();
            }
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float pad = 6f;
            float w = getWidth(), h = getHeight();
            mRect.set(pad, pad, w - pad, h - pad);
            c.drawArc(mRect, 0f, 360f, false, mTrack);
            c.drawArc(mRect, -90f, mSweep, false, mArc);
            float cx = w * 0.5f, cy = h * 0.5f;
            c.drawText(String.valueOf(mScore), cx, cy + 4f, mNum);
            c.drawText(mGrade, cx, cy + 15f, mLbl);
        }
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
