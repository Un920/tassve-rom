package com.tassve.settings;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.media.AudioManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Native M3 sub-screens for Location (Item 1) and Accessibility (Items 2 & 30).
 * Accessibility contains ONLY requested items:
 *  - Touch & hold delay
 *  - Accessibility services list
 *  - Auto-rotate screen (wired to IWindowManager thaw/freeze)
 *  - Power button ends call (synced with Phone app settings)
 *  - Mono audio
 *  - Audio balance pill slider (dead center at 0)
 */
final class LocationA11yPages {
    private static final int C_LOC = 0xFF7DD9B2;
    private static final int C_A11Y = 0xFF8AB4F8;

    static void renderLocation(final SettingsActivity act, LinearLayout content) {
        final int mode = SettingsStore.getSecureInt(act.getContentResolver(), Settings.Secure.LOCATION_MODE,
                Settings.Secure.LOCATION_MODE_OFF);
        final boolean on = mode != Settings.Secure.LOCATION_MODE_OFF;

        M3Ui.Group master = new M3Ui.Group(act);
        master.add(M3Ui.makeToggleRow(act, "Use location",
                on ? modeLabel(mode) : "Off",
                R.drawable.ic_location, C_LOC, on, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                        int next = checked ? Settings.Secure.LOCATION_MODE_HIGH_ACCURACY
                                : Settings.Secure.LOCATION_MODE_OFF;
                        act.mStore.putSecureInt(Settings.Secure.LOCATION_MODE, next);
                        sub.setText(checked ? modeLabel(next) : "Off");
                        act.toast(checked ? "Location enabled" : "Location off");
                        sw.postDelayed(new Runnable() {
                            @Override public void run() { act.renderKeepScroll(); }
                        }, 340L);
                    }
                }));
        M3Ui.addGroup(content, master);

        M3Ui.addSectionHeader(act, content, "Location mode", act.mStore.accent, act.mBold);
        M3Ui.Group modeG = new M3Ui.Group(act);
        final int[] modes = {
                Settings.Secure.LOCATION_MODE_HIGH_ACCURACY,
                Settings.Secure.LOCATION_MODE_BATTERY_SAVING,
                Settings.Secure.LOCATION_MODE_SENSORS_ONLY
        };
        final String[] labels = {
                "High accuracy (GPS, Wi-Fi, mobile)",
                "Battery saving (Wi-Fi & mobile)",
                "Device only (GPS only)"
        };
        int curSel = 0;
        for (int i = 0; i < modes.length; i++) if (modes[i] == mode) curSel = i;
        final View modeRow = M3Ui.makeRow(act, "Mode", on ? modeLabel(mode) : "Off",
                R.drawable.ic_location, C_LOC, act.mBold, act.mNorm, true, null);
        final int fSel = curSel;
        modeRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showSingleChoice(act, "Location mode", labels, fSel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.putSecureInt(Settings.Secure.LOCATION_MODE, modes[w]);
                                act.toast("Set " + modeLabel(modes[w]));
                                act.renderKeepScroll();
                            }
                        });
            }
        });
        modeG.add(modeRow);

        boolean agps = SettingsStore.getGlobalInt(act.getContentResolver(), "assisted_gps_enabled", 1) != 0;
        modeG.add(M3Ui.makeToggleRow(act, "Assisted GPS", "Use carrier data for faster GPS fix",
                agps, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                        act.mStore.putGlobalInt("assisted_gps_enabled", checked ? 1 : 0);
                    }
                }));
        M3Ui.addGroup(content, modeG);

        // Live provider status
        LocationManager lm = (LocationManager) act.getSystemService(Context.LOCATION_SERVICE);
        String gpsSt = "Unavailable", netSt = "Unavailable";
        if (lm != null) {
            try { gpsSt = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? "Enabled" : "Off"; } catch (Throwable ignored) {}
            try { netSt = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? "Enabled" : "Off"; } catch (Throwable ignored) {}
        }
        M3Ui.addSectionHeader(act, content, "Providers", act.mStore.accent, act.mBold);
        M3Ui.Group prov = new M3Ui.Group(act);
        prov.add(M3Ui.makeInfoRow(act, "GPS satellites", gpsSt, act.mBold, act.mNorm));
        prov.add(M3Ui.makeInfoRow(act, "Network location", netSt, act.mBold, act.mNorm));
        M3Ui.addGroup(content, prov);

        // Apps requesting location permission
        M3Ui.addSectionHeader(act, content, "Apps with location access", act.mStore.accent, act.mBold);
        M3Ui.Group appsG = new M3Ui.Group(act);
        try {
            PackageManager pm = act.getPackageManager();
            List<PackageInfo> pkgs = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS);
            int shown = 0;
            for (final PackageInfo pi : pkgs) {
                if (pi.requestedPermissions == null) continue;
                boolean usesLoc = false;
                for (String perm : pi.requestedPermissions) {
                    if ("android.permission.ACCESS_FINE_LOCATION".equals(perm)
                            || "android.permission.ACCESS_COARSE_LOCATION".equals(perm)) {
                        usesLoc = true;
                        break;
                    }
                }
                if (!usesLoc) continue;
                if ("com.android.settings".equals(pi.packageName)) continue;
                String lbl = pi.packageName;
                try { lbl = pm.getApplicationLabel(pi.applicationInfo).toString(); } catch (Throwable ignored) {}
                android.graphics.drawable.Drawable appIcon = null;
                try { appIcon = pm.getApplicationIcon(pi.applicationInfo); } catch (Throwable ignored) {}

                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(10, 7, 10, 7);
                row.setClickable(true);
                M3Dialog.attachPressScale(row);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { act.openAppInfo(pi.packageName); }
                });
                android.widget.ImageView iv = new android.widget.ImageView(act);
                if (appIcon != null) iv.setImageDrawable(appIcon);
                else iv.setImageResource(R.drawable.ic_apps);
                iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                row.addView(iv, new LinearLayout.LayoutParams(24, 24));
                LinearLayout tc = new LinearLayout(act);
                tc.setOrientation(LinearLayout.VERTICAL);
                tc.setPadding(9, 0, 4, 0);
                TextView t1 = new TextView(act);
                t1.setText(lbl);
                t1.setTypeface(act.mBold);
                t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
                t1.setTextColor(M3Ui.INK);
                t1.setSingleLine(true);
                t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tc.addView(t1);
                TextView t2 = new TextView(act);
                t2.setText(pi.packageName);
                t2.setTypeface(act.mNorm);
                t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
                t2.setTextColor(M3Ui.INK2);
                t2.setSingleLine(true);
                t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tc.addView(t2);
                row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                android.widget.ImageView ch = new android.widget.ImageView(act);
                ch.setImageResource(R.drawable.ic_chevron);
                ch.setColorFilter(M3Ui.HINT, android.graphics.PorterDuff.Mode.SRC_IN);
                row.addView(ch, new LinearLayout.LayoutParams(11, 11));
                appsG.add(row);
                shown++;
                if (shown >= 12) break;
            }
            if (shown == 0) {
                appsG.add(M3Ui.makeInfoRow(act, "No location apps", "No installed apps request GPS access.", act.mBold, act.mNorm));
            }
        } catch (Throwable ignored) {
            appsG.add(M3Ui.makeInfoRow(act, "Location apps", "Unable to query packages", act.mBold, act.mNorm));
        }
        M3Ui.addGroup(content, appsG);
    }

    private static String modeLabel(int mode) {
        if (mode == Settings.Secure.LOCATION_MODE_HIGH_ACCURACY) return "High accuracy";
        if (mode == Settings.Secure.LOCATION_MODE_BATTERY_SAVING) return "Battery saving";
        if (mode == Settings.Secure.LOCATION_MODE_SENSORS_ONLY) return "Device only";
        return "Off";
    }

    static void renderAccessibility(final SettingsActivity act, LinearLayout content) {
        // 1. Touch & hold delay
        M3Ui.addSectionHeader(act, content, "Interaction & controls", act.mStore.accent, act.mBold);
        M3Ui.Group inter = new M3Ui.Group(act);
        final int[] delays = { 400, 1000, 1500 };
        final String[] delayLbls = { "Short (0.4 s)", "Medium (1.0 s)", "Long (1.5 s)" };
        int curDelay = SettingsStore.getSecureInt(act.getContentResolver(), "long_press_timeout", 400);
        int curIdx = 0;
        if (curDelay >= 1400) curIdx = 2;
        else if (curDelay >= 800) curIdx = 1;
        final View delayRow = M3Ui.makeRow(act, "Touch & hold delay", delayLbls[curIdx],
                R.drawable.ic_timer, C_A11Y, act.mBold, act.mNorm, true, null);
        final int fCurIdx = curIdx;
        delayRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showSingleChoice(act, "Touch & hold delay", delayLbls, fCurIdx, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.putSecureInt("long_press_timeout", delays[w]);
                                ((TextView) delayRow.getTag()).setText(delayLbls[w]);
                                act.toast("Set " + delayLbls[w]);
                            }
                        });
            }
        });
        inter.add(delayRow);

        // 2. Auto-rotate screen (wired directly to IWindowManager thaw/freeze)
        boolean rot = SettingsStore.getInt(act.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) != 0;
        inter.add(M3Ui.makeToggleRow(act, "Auto-rotate screen", rot ? "On" : "Locked portrait",
                R.drawable.ic_rotate, C_A11Y, rot, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                        act.mStore.setAutoRotate(checked);
                        sub.setText(checked ? "On" : "Locked portrait");
                    }
                }));

        // 3. Power button ends call (synced with PhoneSettingsActivity!)
        boolean pwrEnd = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_POWER_DECLINE, 0) != 0
                || SettingsStore.getSecureInt(act.getContentResolver(), "incall_power_button_behavior", 1) == 2;
        inter.add(M3Ui.makeToggleRow(act, "Power button ends call",
                "Decline ringing or end active call with Power",
                R.drawable.ic_accessibility, C_A11Y, pwrEnd, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                        act.mStore.setPowerEndsCall(checked);
                        act.toast(checked ? "Power ends call enabled" : "Power ends call disabled");
                    }
                }));
        M3Ui.addGroup(content, inter);

        // 4. Audio (Mono audio + centered Pixel UI Balance slider for BT/AUX headphones)
        M3Ui.addSectionHeader(act, content, "Audio & headphones", act.mStore.accent, act.mBold);
        M3Ui.Group aud = new M3Ui.Group(act);
        boolean mono = SettingsStore.getInt(act.getContentResolver(), "master_mono", 0) != 0;
        aud.add(M3Ui.makeToggleRow(act, "Mono audio",
                "Combine channels when playing audio",
                R.drawable.ic_headphones, C_A11Y, mono, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                        act.mStore.putSysInt("master_mono", checked ? 1 : 0);
                        act.toast("Mono audio saved");
                    }
                }));
        M3Ui.addGroup(content, aud);

        // Centered Pixel UI Audio Balance card
        LinearLayout balCard = (LinearLayout) M3Ui.makeCustomCard(act, 12, 10, M3Ui.R_OUTER);
        LinearLayout balTop = new LinearLayout(act);
        balTop.setOrientation(LinearLayout.HORIZONTAL);
        TextView balLbl = new TextView(act);
        balLbl.setText("Audio balance");
        balLbl.setTypeface(act.mBold);
        balLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
        balLbl.setTextColor(M3Ui.INK);
        balTop.addView(balLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        float savedBal = 0f;
        try { savedBal = Settings.System.getFloat(act.getContentResolver(), "master_balance", 0f); }
        catch (Throwable ignored) {}
        int balInt = Math.max(-100, Math.min(100, Math.round(savedBal * 100f)));

        final TextView balVal = new TextView(act);
        balVal.setText(fmtBalance(balInt));
        balVal.setTypeface(act.mNorm);
        balVal.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        balVal.setTextColor(act.mStore.accent);
        balTop.addView(balVal);
        balCard.addView(balTop);

        TextView routeTv = new TextView(act);
        routeTv.setText(audioRouteStatus(act) + " · Saved for audio HAL");
        routeTv.setTypeface(act.mNorm);
        routeTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
        routeTv.setTextColor(M3Ui.INK2);
        routeTv.setPadding(0, 1, 0, 7);
        balCard.addView(routeTv);

        final M3BalancePill bp = new M3BalancePill(act, balInt, new M3BalancePill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                balVal.setText(fmtBalance(val));
                if (done) {
                    try {
                        Settings.System.putFloat(act.getContentResolver(), "master_balance", val / 100f);
                    } catch (Throwable ignored) {}
                }
            }
        });
        bp.setColors(act.mStore.accent, M3Ui.PILL, act.mStore.accentOn);
        balCard.addView(bp, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));

        LinearLayout lrRow = new LinearLayout(act);
        lrRow.setOrientation(LinearLayout.HORIZONTAL);
        lrRow.setPadding(0, 6, 0, 0);
        TextView lBtn = M3Ui.makePillBtn(act, "-1% L", false, act.mStore.accent, act.mStore.accentOn, act.mBold,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int next = Math.max(-100, bp.getValue() - 1);
                        bp.animateTo(next, act.mStore.animMs(120L));
                        balVal.setText(fmtBalance(next));
                        try { Settings.System.putFloat(act.getContentResolver(), "master_balance", next / 100f); }
                        catch (Throwable ignored) {}
                    }
                });
        TextView cBtn = M3Ui.makePillBtn(act, "Center", false, act.mStore.accent, act.mStore.accentOn, act.mBold,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        bp.animateTo(0, act.mStore.animMs(200L));
                        balVal.setText(fmtBalance(0));
                        try { Settings.System.putFloat(act.getContentResolver(), "master_balance", 0f); }
                        catch (Throwable ignored) {}
                    }
                });
        TextView rBtn = M3Ui.makePillBtn(act, "+1% R", false, act.mStore.accent, act.mStore.accentOn, act.mBold,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int next = Math.min(100, bp.getValue() + 1);
                        bp.animateTo(next, act.mStore.animMs(120L));
                        balVal.setText(fmtBalance(next));
                        try { Settings.System.putFloat(act.getContentResolver(), "master_balance", next / 100f); }
                        catch (Throwable ignored) {}
                    }
                });
        lBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f); lBtn.setPadding(2, 0, 2, 0);
        cBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f); cBtn.setPadding(2, 0, 2, 0);
        rBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f); rBtn.setPadding(2, 0, 2, 0);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, 22, 1f); lp1.rightMargin = 4;
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, 22, 1f); lp2.rightMargin = 4;
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, 22, 1f);
        lrRow.addView(lBtn, lp1);
        lrRow.addView(cBtn, lp2);
        lrRow.addView(rBtn, lp3);
        balCard.addView(lrRow);

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = 10;
        content.addView(balCard, bLp);

        content.addView(M3Ui.makeHintBanner(act,
                "Stock KitKat AudioFlinger has no native stereo-balance/mono DSP; values persist for CM11 audio HAL.",
                R.drawable.ic_info, act.mStore.accent, act.mNorm),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 5. Accessibility services list
        M3Ui.addSectionHeader(act, content, "Downloaded services", act.mStore.accent, act.mBold);
        M3Ui.Group svcG = new M3Ui.Group(act);
        try {
            AccessibilityManager am = (AccessibilityManager) act.getSystemService(Context.ACCESSIBILITY_SERVICE);
            List<AccessibilityServiceInfo> list = am != null ? am.getInstalledAccessibilityServiceList() : null;
            String curRaw = SettingsStore.getSecureStr(act.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "");
            final List<String> enabled = new ArrayList<String>();
            if (curRaw.length() > 0) enabled.addAll(Arrays.asList(curRaw.split(":")));
            if (list == null || list.isEmpty()) {
                svcG.add(M3Ui.makeInfoRow(act, "No accessibility services installed",
                        "Install a service such as TalkBack to configure it here.", act.mBold, act.mNorm));
            } else {
                for (AccessibilityServiceInfo info : list) {
                    final String id = info.getId();
                    String title = id;
                    try { title = info.getResolveInfo().loadLabel(act.getPackageManager()).toString(); } catch (Throwable ignored) {}
                    boolean isEn = enabled.contains(id);
                    svcG.add(M3Ui.makeToggleRow(act, title, isEn ? "On" : "Off",
                            isEn, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                                @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                                    if (checked) { if (!enabled.contains(id)) enabled.add(id); }
                                    else { enabled.remove(id); }
                                    StringBuilder sb = new StringBuilder();
                                    for (String s : enabled) {
                                        if (s.trim().length() == 0) continue;
                                        if (sb.length() > 0) sb.append(':');
                                        sb.append(s);
                                    }
                                    act.mStore.putSecureStr(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, sb.toString());
                                    act.mStore.putSecureInt(Settings.Secure.ACCESSIBILITY_ENABLED, sb.length() > 0 ? 1 : 0);
                                    sub.setText(checked ? "On" : "Off");
                                }
                            }));
                }
            }
        } catch (Throwable ignored) {
            svcG.add(M3Ui.makeInfoRow(act, "Accessibility services", "Unavailable", act.mBold, act.mNorm));
        }
        M3Ui.addGroup(content, svcG);
    }

    private static String fmtBalance(int v) {
        if (v == 0) return "Center";
        if (v < 0) return Math.abs(v) + "% Left";
        return v + "% Right";
    }

    @SuppressWarnings("deprecation")
    private static String audioRouteStatus(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                if (am.isBluetoothA2dpOn() || am.isBluetoothScoOn()) return "Bluetooth headphones connected";
                if (am.isWiredHeadsetOn()) return "Wired headphones connected";
            }
            Intent hs = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_HEADSET_PLUG));
            if (hs != null && hs.getIntExtra("state", 0) == 1) return "Wired headphones connected";
        } catch (Throwable ignored) {}
        return "Applies to BT & wired headphones";
    }
}
