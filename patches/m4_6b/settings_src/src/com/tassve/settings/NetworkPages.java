package com.tassve.settings;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cleanly organized Material 3 hubs & dedicated sub-screens:
 *  - Network & internet hub -> Wi-Fi, Mobile network (NO Network operators), Hotspot & tethering, VPN
 *  - Connected devices hub -> Bluetooth (dedicated screen), USB mode
 */
final class NetworkPages {
    private static final int C_NET = 0xFF8AB4F8;
    private static final int C_BT = 0xFF7DD9B2;

    static boolean hasWifiHardware(Context ctx) {
        if (ctx == null) return false;
        WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
        if (wm == null) return false;
        String iface = "wlan0";
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object val = sp.getMethod("get", String.class, String.class).invoke(null, "wifi.interface", "wlan0");
            if (val instanceof String && ((String) val).length() > 0) iface = (String) val;
        } catch (Throwable ignored) {}
        if (new File("/sys/class/net/" + iface).exists()
                || new File("/sys/class/net/wlan0").exists()
                || new File("/sys/class/net/eth0").exists()) return true;
        try {
            return ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI);
        } catch (Throwable ignored) {
            return false;
        }
    }

    // 1. Network & internet HUB
    static void renderNetwork(final SettingsActivity act, LinearLayout content) {
        WifiManager wm = (WifiManager) act.getSystemService(SettingsActivity.WIFI_SERVICE);
        boolean hasWlan = hasWifiHardware(act);
        boolean wifiOn = hasWlan && wm != null && wm.isWifiEnabled();
        boolean airOn = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;

        M3Ui.Group main = new M3Ui.Group(act);
        main.add(M3Ui.makeRow(act, "Wi-Fi",
                hasWlan ? (wifiOn ? "On" : "Off") : "No Wi-Fi hardware",
                R.drawable.ic_wifi, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_WIFI, true); }
                }));
        main.add(M3Ui.makeRow(act, "Mobile network", "Mobile data, roaming, APN",
                R.drawable.ic_cell, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_MOBILE, true); }
                }));
        main.add(M3Ui.makeToggleRow(act, "Airplane mode", airOn ? "On · radios paused" : "Off",
                R.drawable.ic_airplane, 0xFFF5C36B, airOn, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.AIRPLANE_MODE_ON, on ? 1 : 0);
                        try {
                            Intent bi = new Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED);
                            bi.putExtra("state", on);
                            act.sendBroadcast(bi);
                        } catch (Throwable ignored) {}
                        sub.setText(on ? "On · radios paused" : "Off");
                    }
                }));
        M3Ui.addGroup(content, main);

        M3Ui.Group sharing = new M3Ui.Group(act);
        sharing.add(M3Ui.makeRow(act, "Hotspot & tethering", "Wi-Fi hotspot, USB, Bluetooth",
                R.drawable.ic_hotspot, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_HOTSPOT, true); }
                }));
        M3Ui.addGroup(content, sharing);

        M3Ui.Group vpnG = new M3Ui.Group(act);
        vpnG.add(M3Ui.makeRow(act, "VPN", "PPTP, L2TP/IPSec profiles",
                R.drawable.ic_vpn, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_VPN, true); }
                }));
        M3Ui.addGroup(content, vpnG);
    }

    // 2. Dedicated Wi-Fi screen
    static void renderWifi(final SettingsActivity act, LinearLayout content) {
        final WifiManager wm = (WifiManager) act.getSystemService(SettingsActivity.WIFI_SERVICE);
        final boolean hasWlan = hasWifiHardware(act);
        boolean wifiOn = wm != null && wm.isWifiEnabled();

        M3Ui.Group master = new M3Ui.Group(act);
        master.add(M3Ui.makeToggleRow(act, "Use Wi-Fi",
                hasWlan ? (wifiOn ? "On" : "Off") : "No Wi-Fi hardware",
                R.drawable.ic_wifi, C_NET, wifiOn, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        if (wm != null) {
                            try { wm.setWifiEnabled(on); } catch (Throwable ignored) {}
                            if (on && hasWlan) try { wm.startScan(); } catch (Throwable ignored) {}
                            act.toast("Wi-Fi " + (on ? "turning on" : "off"));
                        }
                        sub.setText(hasWlan ? (on ? "On" : "Off") : "No Wi-Fi hardware");
                    }
                }));
        M3Ui.addGroup(content, master);

        M3Ui.addSectionHeader(act, content, "Networks", act.mStore.accent, act.mBold);
        M3Ui.Group nets = new M3Ui.Group(act);
        if (!hasWlan) {
            nets.add(M3Ui.makeInfoRow(act, "No Wi-Fi hardware detected",
                    "No Wi-Fi adapter detected on this device.",
                    act.mBold, act.mNorm));
        } else if (wm == null || !wifiOn) {
            nets.add(M3Ui.makeInfoRow(act, "Wi-Fi is off",
                    "Turn on Wi-Fi above to see available networks.", act.mBold, act.mNorm));
        } else {
            WifiInfo info = null;
            try { info = wm.getConnectionInfo(); } catch (Throwable ignored) {}
            String curSsid = info != null && info.getSSID() != null ? stripQuotes(info.getSSID()) : "";
            Map<String, WifiConfiguration> saved = new HashMap<String, WifiConfiguration>();
            try {
                List<WifiConfiguration> cfg = wm.getConfiguredNetworks();
                if (cfg != null) for (WifiConfiguration wc : cfg) if (wc.SSID != null) saved.put(stripQuotes(wc.SSID), wc);
            } catch (Throwable ignored) {}
            List<ScanResult> results = null;
            try { results = wm.getScanResults(); } catch (Throwable ignored) {}
            if (results != null) {
                Map<String, ScanResult> best = new HashMap<String, ScanResult>();
                for (ScanResult sr : results) {
                    if (sr.SSID == null || sr.SSID.length() == 0) continue;
                    ScanResult prev = best.get(sr.SSID);
                    if (prev == null || sr.level > prev.level) best.put(sr.SSID, sr);
                }
                List<ScanResult> sorted = new ArrayList<ScanResult>(best.values());
                Collections.sort(sorted, new Comparator<ScanResult>() {
                    @Override public int compare(ScanResult a, ScanResult b) { return b.level - a.level; }
                });
                for (final ScanResult sr : sorted) {
                    final boolean isConn = sr.SSID.equals(curSsid);
                    final WifiConfiguration wc = saved.get(sr.SSID);
                    final boolean secured = sr.capabilities != null && (sr.capabilities.contains("WPA")
                            || sr.capabilities.contains("WEP") || sr.capabilities.contains("PSK"));
                    int bars = WifiManager.calculateSignalLevel(sr.level, 4) + 1;
                    nets.add(M3Ui.makeRow(act, sr.SSID,
                            (isConn ? "Connected" : (wc != null ? "Saved" : "Available")) + " · Signal " + bars + "/4",
                            secured ? R.drawable.ic_wifi_lock : R.drawable.ic_wifi,
                            isConn ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, false,
                            new View.OnClickListener() {
                                @Override public void onClick(View v) { showWifiDialog(act, wm, sr.SSID, secured, isConn, wc); }
                            }));
                    saved.remove(sr.SSID);
                }
            }
            for (final Map.Entry<String, WifiConfiguration> e : saved.entrySet()) {
                final String ssid = e.getKey();
                final WifiConfiguration wc = e.getValue();
                final boolean isConn = ssid.equals(curSsid);
                nets.add(M3Ui.makeRow(act, ssid, isConn ? "Connected" : "Saved · out of range",
                        R.drawable.ic_wifi, isConn ? act.mStore.accent : M3Ui.HINT,
                        act.mBold, act.mNorm, false, new View.OnClickListener() {
                            @Override public void onClick(View v) { showWifiDialog(act, wm, ssid, false, isConn, wc); }
                        }));
            }
            nets.add(M3Ui.makeRow(act, "Refresh scan", "Search for nearby networks",
                    R.drawable.ic_refresh, act.mStore.accent, act.mBold, act.mNorm, false,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            try { wm.startScan(); } catch (Throwable ignored) {}
                            act.toast("Scanning Wi-Fi...");
                        }
                    }));
        }
        M3Ui.addGroup(content, nets);

        M3Ui.addSectionHeader(act, content, "Wi-Fi preferences", act.mStore.accent, act.mBold);
        M3Ui.Group prefs = new M3Ui.Group(act);
        boolean pubNotif = SettingsStore.getGlobalInt(act.getContentResolver(), "wifi_networks_available_notification_on", 0) != 0;
        prefs.add(M3Ui.makeToggleRow(act, "Notify for public networks", "Alert when open Wi-Fi is available",
                R.drawable.ic_wifi, C_NET, pubNotif, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        act.mStore.putGlobalInt("wifi_networks_available_notification_on", on ? 1 : 0);
                    }
                }));
        prefs.add(M3Ui.makeRow(act, "Add hidden network", "Connect by SSID & password",
                R.drawable.ic_wifi_lock, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showTextInput(act, "Hidden network SSID", "Exact network name", "", false, "Next",
                                act.mStore.accent, new M3Dialog.OnText() {
                                    @Override public void onSubmit(final String ssid) {
                                        if (ssid.trim().length() == 0) return;
                                        M3Dialog.showTextInput(act, "Password (" + ssid.trim() + ")", "Empty = Open", "", true, "Save",
                                                act.mStore.accent, new M3Dialog.OnText() {
                                                    @Override public void onSubmit(String pwd) {
                                                        if (wm == null) return;
                                                        WifiConfiguration wc = new WifiConfiguration();
                                                        wc.SSID = "\"" + ssid.trim() + "\"";
                                                        wc.hiddenSSID = true;
                                                        if (pwd.length() > 0) wc.preSharedKey = "\"" + pwd + "\"";
                                                        else wc.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                                                        try {
                                                            int id = wm.addNetwork(wc);
                                                            if (id >= 0) { wm.enableNetwork(id, true); wm.saveConfiguration(); act.toast("Added " + ssid.trim()); }
                                                        } catch (Throwable ignored) { act.toast("Wi-Fi unavailable"); }
                                                    }
                                                });
                                    }
                                });
                    }
                }));
        prefs.add(M3Ui.makeRow(act, "Wi-Fi Direct", "Peer-to-peer device discovery",
                R.drawable.ic_wifi, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_WIFI_DIRECT, true); }
                }));
        M3Ui.addGroup(content, prefs);
    }

    // 3. Dedicated Mobile network screen (NO Network operators!)
    static void renderMobile(final SettingsActivity act, LinearLayout content) {
        final ConnectivityManager cm = (ConnectivityManager) act.getSystemService(SettingsActivity.CONNECTIVITY_SERVICE);
        boolean dataOn = getMobileDataEnabled(cm);
        boolean roaming = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.DATA_ROAMING, 0) != 0;
        final int[] netModes = { 1, 2, 0 };
        final String[] netLabels = { "2G only (GSM)", "3G only (WCDMA)", "2G/3G auto" };
        int curMode = SettingsStore.getGlobalInt(act.getContentResolver(), "preferred_network_mode", 0);
        String curModeLbl = "2G/3G auto";
        for (int i = 0; i < netModes.length; i++) if (netModes[i] == curMode) curModeLbl = netLabels[i];

        M3Ui.Group mob = new M3Ui.Group(act);
        mob.add(M3Ui.makeToggleRow(act, "Mobile data", dataOn ? "Enabled" : "Disabled",
                R.drawable.ic_cell, C_NET, dataOn, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        setMobileDataEnabled(act, cm, on);
                        sub.setText(on ? "Enabled" : "Disabled");
                    }
                }));
        mob.add(M3Ui.makeToggleRow(act, "Data roaming", roaming ? "Allowed when roaming" : "Off",
                roaming, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        act.mStore.putGlobalInt(Settings.Global.DATA_ROAMING, on ? 1 : 0);
                        sub.setText(on ? "Allowed when roaming" : "Off");
                    }
                }));
        final View modeRow = M3Ui.makeRow(act, "Preferred network type", curModeLbl, 0, 0,
                act.mBold, act.mNorm, true, null);
        modeRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int c = SettingsStore.getGlobalInt(act.getContentResolver(), "preferred_network_mode", 0);
                int sel = 2;
                for (int i = 0; i < netModes.length; i++) if (netModes[i] == c) sel = i;
                M3Dialog.showSingleChoice(act, "Preferred network", netLabels, sel, act.mStore.accent,
                        new M3Dialog.OnIndex() {
                            @Override public void onSelect(int w) {
                                act.mStore.putGlobalInt("preferred_network_mode", netModes[w]);
                                ((TextView) modeRow.getTag()).setText(netLabels[w]);
                                act.toast("Set " + netLabels[w]);
                            }
                        });
            }
        });
        mob.add(modeRow);
        mob.add(M3Ui.makeRow(act, "Access Point Names (APN)", "Carrier data & MMS settings",
                R.drawable.ic_sim, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_APN, true); }
                }));
        M3Ui.addGroup(content, mob);
    }

    // 4. Dedicated Hotspot & tethering screen
    static void renderHotspot(final SettingsActivity act, LinearLayout content) {
        final WifiManager wm = (WifiManager) act.getSystemService(SettingsActivity.WIFI_SERVICE);
        final ConnectivityManager cm = (ConnectivityManager) act.getSystemService(SettingsActivity.CONNECTIVITY_SERVICE);
        final boolean hasWlan = hasWifiHardware(act);
        boolean apOn = isWifiApEnabled(wm);
        WifiConfiguration curCfg = null;
        try { curCfg = (WifiConfiguration) wm.getClass().getMethod("getWifiApConfiguration").invoke(wm); } catch (Throwable ignored) {}
        String apSub = (curCfg != null && curCfg.SSID != null && curCfg.SSID.length() > 0)
                ? (curCfg.SSID + (curCfg.preSharedKey != null && curCfg.preSharedKey.length() > 0 ? " · WPA2 PSK" : " · Open"))
                : "SSID, WPA2 password, security";

        M3Ui.Group g = new M3Ui.Group(act);
        g.add(M3Ui.makeToggleRow(act, "Wi-Fi hotspot",
                hasWlan ? (apOn ? "Sharing mobile data" : "Off") : "Needs Wi-Fi AP hardware",
                R.drawable.ic_hotspot, C_NET, apOn, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        if (!hasWlan) {
                            sw.setChecked(false, true);
                            act.toast("Hotspot unavailable");
                            return;
                        }
                        if (!setWifiApEnabled(wm, on)) {
                            sw.setChecked(!on, true);
                            act.toast("Hotspot requires system AP permission");
                        } else sub.setText(on ? "Sharing mobile data" : "Off");
                    }
                }));
        g.add(M3Ui.makeRow(act, "Configure hotspot", apSub,
                R.drawable.ic_tune, C_NET, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { ConnectivityPages.showHotspotConfigDialog(act, wm); }
                }));
        M3Ui.addGroup(content, g);

        M3Ui.addSectionHeader(act, content, "Tethering", act.mStore.accent, act.mBold);
        M3Ui.Group t = new M3Ui.Group(act);
        boolean usbTeth = !"Not active".equals(usbTetherStatus(act, cm));
        t.add(M3Ui.makeToggleRow(act, "USB tethering", usbTetherStatus(act, cm),
                R.drawable.ic_usb, C_NET, usbTeth, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        if (!ConnectivityPages.setUsbTethering(cm, on)) {
                            sw.setChecked(!on, true);
                            act.toast("Connect USB cable to tether");
                        } else sub.setText(usbTetherStatus(act, cm));
                    }
                }));
        t.add(M3Ui.makeRow(act, "Bluetooth tethering", "Share internet via Bluetooth PAN",
                R.drawable.ic_bt, C_BT, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showConfirm(act, "Bluetooth tethering", "Enable Bluetooth PAN internet sharing?",
                                "Enable", act.mStore.accent, new M3Dialog.OnConfirm() {
                                    @Override public void onConfirm() { ConnectivityPages.setBluetoothTethering(act, true); }
                                });
                    }
                }));
        M3Ui.addGroup(content, t);
    }

    // 5. Connected devices HUB (Bluetooth dedicated screen + active USB mode)
    static void renderConnectedDevices(final SettingsActivity act, LinearLayout content) {
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        String btSub = bt == null ? "Unavailable on emulator"
                : (bt.isEnabled() ? ("On · " + bt.getBondedDevices().size() + " paired") : "Off");
        M3Ui.Group g = new M3Ui.Group(act);
        g.add(M3Ui.makeRow(act, "Bluetooth", btSub, R.drawable.ic_bt, C_BT, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_BT_DETAIL, true); }
                }));
        Intent bi = act.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int plugged = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0;
        String usbState = SettingsStore.getProp("sys.usb.state", "disconnected");
        String usbLabel = plugged == BatteryManager.BATTERY_PLUGGED_USB ? "Connected (USB)"
                : (plugged == BatteryManager.BATTERY_PLUGGED_AC ? "Connected (AC)" : "Not connected");
        g.add(M3Ui.makeRow(act, "USB", usbLabel + " · " + usbState, R.drawable.ic_usb, C_BT, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { ConnectivityPages.showUsbModeDialog(act); }
                }));
        M3Ui.addGroup(content, g);
    }

    // 6. Dedicated Bluetooth screen
    static void renderBluetooth(final SettingsActivity act, LinearLayout content,
                                final List<BluetoothDevice> discovered) {
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        M3Ui.Group master = new M3Ui.Group(act);
        if (bt == null) {
            master.add(M3Ui.makeInfoRow(act, "Bluetooth unavailable",
                    "Emulator kernel has no Bluetooth radio. Paired & nearby devices appear on GT-S5570I hardware.",
                    act.mBold, act.mNorm));
            M3Ui.addGroup(content, master);
        } else {
            final boolean on = bt.isEnabled();
            master.add(M3Ui.makeToggleRow(act, "Use Bluetooth", on ? "On · " + bt.getName() : "Off",
                    R.drawable.ic_bt, C_BT, on, act.mStore, act.mBold, act.mNorm,
                    new M3Ui.OnToggle() {
                        @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                            try {
                                if (checked) {
                                    bt.enable();
                                    if (SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_BT_PERM_DISC, 0) != 0) {
                                        sw.postDelayed(new Runnable() {
                                            @Override public void run() { applyBtPermanentDiscoverable(bt, true); }
                                        }, 800L);
                                    }
                                } else {
                                    bt.disable();
                                }
                            } catch (Throwable ignored) {}
                            sub.setText(checked ? "Turning on..." : "Off");
                        }
                    }));
            M3Ui.addGroup(content, master);

            M3Ui.addSectionHeader(act, content, "Paired devices", act.mStore.accent, act.mBold);
            M3Ui.Group paired = new M3Ui.Group(act);
            Set<BluetoothDevice> devs = null;
            try { devs = bt.getBondedDevices(); } catch (Throwable ignored) {}
            if (devs == null || devs.isEmpty()) {
                paired.add(M3Ui.makeInfoRow(act, "No paired devices",
                        on ? "Tap Scan below to discover nearby devices." : "Turn on Bluetooth to manage devices.",
                        act.mBold, act.mNorm));
            } else {
                for (final BluetoothDevice d : devs) {
                    final String nm = d.getName() != null ? d.getName() : d.getAddress();
                    paired.add(M3Ui.makeRow(act, nm, d.getAddress() + " · Paired", R.drawable.ic_bt,
                            C_BT, act.mBold, act.mNorm, false, new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    M3Dialog.showActionsSheet(act, nm, new String[] { "Forget device" },
                                            act.mStore.accent, new M3Dialog.OnIndex() {
                                                @Override public void onSelect(int w) {
                                                    removeBond(d);
                                                    act.toast("Forgot " + nm);
                                                    act.renderKeepScroll();
                                                }
                                            });
                                }
                            }));
                }
            }
            M3Ui.addGroup(content, paired);

            M3Ui.addSectionHeader(act, content, "Available devices", act.mStore.accent, act.mBold);
            M3Ui.Group avail = new M3Ui.Group(act);
            if (on) {
                for (final BluetoothDevice d : discovered) {
                    final String nm = d.getName() != null ? d.getName() : d.getAddress();
                    avail.add(M3Ui.makeRow(act, nm, "Tap to pair · " + d.getAddress(), R.drawable.ic_bt,
                            M3Ui.INK2, act.mBold, act.mNorm, false, new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    try { d.createBond(); act.toast("Pairing with " + nm); } catch (Throwable ignored) {}
                                }
                            }));
                }
                avail.add(M3Ui.makeRow(act, "Scan for devices",
                        bt.isDiscovering() ? "Scanning..." : "Find nearby Bluetooth devices",
                        R.drawable.ic_refresh, act.mStore.accent, act.mBold, act.mNorm, false,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                try {
                                    if (bt.isDiscovering()) bt.cancelDiscovery();
                                    discovered.clear();
                                    bt.startDiscovery();
                                    act.toast("Scanning Bluetooth...");
                                } catch (Throwable ignored) {}
                            }
                        }));
            } else {
                avail.add(M3Ui.makeInfoRow(act, "Bluetooth is off",
                        "Enable Bluetooth to scan for devices.", act.mBold, act.mNorm));
            }
            M3Ui.addGroup(content, avail);
        }

        M3Ui.addSectionHeader(act, content, "Device & file sharing", act.mStore.accent, act.mBold);
        M3Ui.Group btMore = new M3Ui.Group(act);
        btMore.add(M3Ui.makeRow(act, "Rename this device",
                bt != null ? bt.getName() : SettingsStore.getStr(act.getContentResolver(), SettingsStore.KEY_DEVICE_NAME, "GT-S5570I"),
                R.drawable.ic_about, C_BT, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String cur = bt != null && bt.getName() != null ? bt.getName() : "GT-S5570I";
                        M3Dialog.showTextInput(act, "Device name", "Bluetooth name", cur, false, "Save",
                                act.mStore.accent, new M3Dialog.OnText() {
                                    @Override public void onSubmit(String nm) {
                                        if (nm.trim().length() == 0) return;
                                        act.mStore.setStr(SettingsStore.KEY_DEVICE_NAME, nm.trim());
                                        if (bt != null) try { bt.setName(nm.trim()); } catch (Throwable ignored) {}
                                        act.toast("Renamed to " + nm.trim());
                                        act.renderKeepScroll();
                                    }
                                });
                    }
                }));
        boolean permDisc = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_BT_PERM_DISC, 0) != 0;
        if (!permDisc && bt != null) {
            try { permDisc = bt.getScanMode() == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE; }
            catch (Throwable ignored) {}
        }
        String discSub = permDisc
                ? (bt != null && bt.isEnabled() ? "Visible permanently (no timeout)" : "Saved · applies when Bluetooth is on")
                : "Hidden from nearby devices";
        btMore.add(M3Ui.makeToggleRow(act, "Always discoverable", discSub,
                R.drawable.ic_bt, C_BT, permDisc, act.mStore, act.mBold, act.mNorm,
                new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                        act.mStore.putSysInt(SettingsStore.KEY_BT_PERM_DISC, checked ? 1 : 0);
                        boolean ok = applyBtPermanentDiscoverable(bt, checked);
                        sub.setText(checked
                                ? (bt != null && bt.isEnabled() ? "Visible permanently (no timeout)" : "Saved · applies when Bluetooth is on")
                                : "Hidden from nearby devices");
                        if (checked && bt != null && bt.isEnabled() && !ok) {
                            try {
                                Intent di = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
                                di.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 0);
                                act.startActivity(di);
                            } catch (Throwable ignored) {}
                        }
                    }
                }));
        btMore.add(M3Ui.makeRow(act, "Send file via Bluetooth", "Pick a file to share",
                R.drawable.ic_send_file, C_BT, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.setType("*/*");
                            act.startActivityForResult(i, 902);
                        } catch (Throwable e) { act.toast("File picker unavailable"); }
                    }
                }));
        btMore.add(M3Ui.makeRow(act, "Received files", "View /sdcard/bluetooth",
                R.drawable.ic_storage, C_BT, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { ConnectivityPages.showReceivedBtFiles(act); }
                }));
        M3Ui.addGroup(content, btMore);
    }

    private static void showWifiDialog(final SettingsActivity act, final WifiManager wm,
                                       final String ssid, final boolean secured,
                                       final boolean connected, final WifiConfiguration saved) {
        if (connected) {
            M3Dialog.showActionsSheet(act, ssid, new String[] { "Disconnect", "Forget network" },
                    act.mStore.accent, new M3Dialog.OnIndex() {
                        @Override public void onSelect(int w) {
                            if (w == 0) { try { wm.disconnect(); } catch (Throwable ignored) {} act.toast("Disconnected from " + ssid); }
                            else if (saved != null) { try { wm.removeNetwork(saved.networkId); wm.saveConfiguration(); } catch (Throwable ignored) {} act.toast("Forgot " + ssid); }
                            act.renderKeepScroll();
                        }
                    });
        } else if (saved != null) {
            M3Dialog.showActionsSheet(act, ssid, new String[] { "Connect", "Forget network" },
                    act.mStore.accent, new M3Dialog.OnIndex() {
                        @Override public void onSelect(int w) {
                            if (w == 0) { try { wm.enableNetwork(saved.networkId, true); wm.reconnect(); } catch (Throwable ignored) {} act.toast("Connecting to " + ssid); }
                            else { try { wm.removeNetwork(saved.networkId); wm.saveConfiguration(); } catch (Throwable ignored) {} act.toast("Forgot " + ssid); }
                            act.renderKeepScroll();
                        }
                    });
        } else if (secured) {
            M3Dialog.showTextInput(act, "Connect to " + ssid, "Password", "", true, "Connect",
                    act.mStore.accent, new M3Dialog.OnText() {
                        @Override public void onSubmit(String pwd) {
                            WifiConfiguration wc = new WifiConfiguration();
                            wc.SSID = "\"" + ssid + "\"";
                            wc.preSharedKey = "\"" + pwd + "\"";
                            try {
                                int id = wm.addNetwork(wc);
                                if (id >= 0) { wm.enableNetwork(id, true); wm.saveConfiguration(); wm.reconnect(); act.toast("Connecting to " + ssid); }
                            } catch (Throwable ignored) { act.toast("Wi-Fi error"); }
                        }
                    });
        } else {
            M3Dialog.showConfirm(act, "Connect to " + ssid + "?", "This is an open network.",
                    "Connect", act.mStore.accent, new M3Dialog.OnConfirm() {
                        @Override public void onConfirm() {
                            WifiConfiguration wc = new WifiConfiguration();
                            wc.SSID = "\"" + ssid + "\"";
                            wc.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                            try {
                                int id = wm.addNetwork(wc);
                                if (id >= 0) { wm.enableNetwork(id, true); wm.saveConfiguration(); wm.reconnect(); act.toast("Connecting to " + ssid); }
                            } catch (Throwable ignored) {}
                        }
                    });
        }
    }

    private static String stripQuotes(String s) {
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) return s.substring(1, s.length() - 1);
        return s;
    }

    private static boolean getMobileDataEnabled(ConnectivityManager cm) {
        if (cm == null) return false;
        try {
            Method m = cm.getClass().getDeclaredMethod("getMobileDataEnabled");
            m.setAccessible(true);
            return Boolean.TRUE.equals(m.invoke(cm));
        } catch (Throwable ignored) { return false; }
    }

    private static void setMobileDataEnabled(SettingsActivity act, ConnectivityManager cm, boolean en) {
        if (cm == null) return;
        try {
            Method m = cm.getClass().getDeclaredMethod("setMobileDataEnabled", boolean.class);
            m.setAccessible(true);
            m.invoke(cm, en);
        } catch (Throwable ignored) { act.toast("Needs telephony service"); }
    }

    private static boolean isWifiApEnabled(WifiManager wm) {
        if (wm == null) return false;
        try { return Boolean.TRUE.equals(wm.getClass().getMethod("isWifiApEnabled").invoke(wm)); }
        catch (Throwable ignored) { return false; }
    }

    private static boolean setWifiApEnabled(WifiManager wm, boolean en) {
        if (wm == null) return false;
        try {
            if (en) wm.setWifiEnabled(false);
            return Boolean.TRUE.equals(wm.getClass().getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class).invoke(wm, null, en));
        } catch (Throwable ignored) { return false; }
    }

    private static String usbTetherStatus(SettingsActivity act, ConnectivityManager cm) {
        if (cm == null) return "Unavailable";
        try {
            String[] ifaces = (String[]) cm.getClass().getMethod("getTetheredIfaces").invoke(cm);
            if (ifaces != null && ifaces.length > 0) return "Active (" + ifaces[0] + ")";
        } catch (Throwable ignored) {}
        return "Not active";
    }

    static boolean applyBtPermanentDiscoverable(BluetoothAdapter bt, boolean on) {
        if (bt == null || !bt.isEnabled()) return false;
        try {
            if (on) {
                try { bt.getClass().getMethod("setDiscoverableTimeout", int.class).invoke(bt, 0); }
                catch (Throwable ignored) {}
                Object r = bt.getClass().getMethod("setScanMode", int.class, int.class)
                        .invoke(bt, BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE, 0);
                return Boolean.TRUE.equals(r);
            } else {
                Object r = bt.getClass().getMethod("setScanMode", int.class, int.class)
                        .invoke(bt, BluetoothAdapter.SCAN_MODE_CONNECTABLE, 0);
                return Boolean.TRUE.equals(r);
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void removeBond(BluetoothDevice d) {
        try { d.getClass().getMethod("removeBond").invoke(d); } catch (Throwable ignored) {}
    }
}
