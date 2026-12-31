package com.tassve.settings;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pDeviceList;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Environment;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Native M3 sub-screens for M4.7G connectivity expansions:
 *  - VPN (Item 3): legacy PPTP/L2TP/IPSec profile CRUD + connect/disconnect + VpnService apps
 *  - APN (Item 4): full CRUD over content://telephony/carriers + preferapn
 *  - Wi-Fi Direct (Item 6): WifiP2pManager peer discovery
 *  - Hotspot Config dialog (Item 7): SSID, Open/WPA2 PSK, Password
 *  - USB mode selector helper (Item 9): MTP/PTP/UMS/Charging preserving adb
 *  - Bluetooth helpers (Item 8): rename, discoverable, send file, received files
 */
final class ConnectivityPages {
    private static final int C_NET = 0xFF8AB4F8;
    private static final int C_BT = 0xFF7DD9B2;
    private static final String PREF_VPN = "tassve_vpn_profiles";

    // ---------------- Item 3: VPN ----------------
    static void renderVpn(final SettingsActivity act, LinearLayout content) {
        String activeStatus = getActiveVpnStatus();
        M3Ui.Group top = new M3Ui.Group(act);
        top.add(M3Ui.makeInfoRow(act, "VPN status", activeStatus, act.mBold, act.mNorm));
        if (!"Not connected".equals(activeStatus)) {
            top.add(M3Ui.makeRow(act, "Disconnect VPN", "Stop active tunnel", R.drawable.ic_close,
                    M3Ui.DANGER, act.mBold, act.mNorm, false, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            disconnectLegacyVpn();
                            act.toast("VPN disconnect requested");
                            act.renderKeepScroll();
                        }
                    }));
        }
        M3Ui.addGroup(content, top);

        M3Ui.addSectionHeader(act, content, "VPN profiles", act.mStore.accent, act.mBold);
        final List<JSONObject> profiles = loadVpnProfiles(act);
        M3Ui.Group profG = new M3Ui.Group(act);
        if (profiles.isEmpty()) {
            profG.add(M3Ui.makeInfoRow(act, "No VPN profiles",
                    "Tap Add VPN below to create a PPTP or L2TP/IPSec profile.", act.mBold, act.mNorm));
        } else {
            for (int i = 0; i < profiles.size(); i++) {
                final int idx = i;
                final JSONObject p = profiles.get(i);
                final String name = p.optString("name", "VPN");
                final String server = p.optString("server", "");
                final String type = p.optString("type", "PPTP");
                profG.add(M3Ui.makeRow(act, name, type + " · " + server, R.drawable.ic_vpn,
                        C_NET, act.mBold, act.mNorm, true, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                M3Dialog.showActionsSheet(act, name,
                                        new String[] { "Connect", "Delete profile" },
                                        act.mStore.accent, new M3Dialog.OnIndex() {
                                            @Override public void onSelect(int w) {
                                                if (w == 0) {
                                                    boolean ok = connectLegacyVpn(p);
                                                    act.toast(ok ? "Connecting " + name + "..." : "VPN service unavailable");
                                                    act.renderKeepScroll();
                                                } else {
                                                    profiles.remove(idx);
                                                    saveVpnProfiles(act, profiles);
                                                    act.toast("Deleted " + name);
                                                    act.renderKeepScroll();
                                                }
                                            }
                                        });
                            }
                        }));
            }
        }
        profG.add(M3Ui.makeRow(act, "Add VPN profile", "PPTP, L2TP/IPSec PSK, IPSec Xauth",
                R.drawable.ic_vpn, act.mStore.accent, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        showAddVpnDialog(act, profiles);
                    }
                }));
        M3Ui.addGroup(content, profG);
    }

    private static void showAddVpnDialog(final SettingsActivity act, final List<JSONObject> profiles) {
        M3Dialog.showTextInput(act, "New VPN name", "e.g. Work VPN", "", false, "Next",
                act.mStore.accent, new M3Dialog.OnText() {
                    @Override public void onSubmit(final String name) {
                        final String nm = name.trim();
                        if (nm.length() == 0) { act.toast("Name required"); return; }
                        M3Dialog.showTextInput(act, "Server address", "vpn.example.com", "", false, "Next",
                                act.mStore.accent, new M3Dialog.OnText() {
                                    @Override public void onSubmit(final String server) {
                                        final String srv = server.trim();
                                        if (srv.length() == 0) { act.toast("Server required"); return; }
                                        final String[] types = { "PPTP", "L2TP/IPSec PSK", "IPSec Xauth PSK" };
                                        M3Dialog.showSingleChoice(act, "VPN type", types, 0, act.mStore.accent,
                                                new M3Dialog.OnIndex() {
                                                    @Override public void onSelect(int w) {
                                                        try {
                                                            JSONObject o = new JSONObject();
                                                            o.put("name", nm);
                                                            o.put("server", srv);
                                                            o.put("type", types[w]);
                                                            o.put("typeIdx", w);
                                                            profiles.add(o);
                                                            saveVpnProfiles(act, profiles);
                                                            act.toast("Saved " + nm);
                                                            act.renderKeepScroll();
                                                        } catch (Throwable ignored) {}
                                                    }
                                                });
                                    }
                                });
                    }
                });
    }

    private static List<JSONObject> loadVpnProfiles(Context ctx) {
        List<JSONObject> out = new ArrayList<JSONObject>();
        try {
            String raw = ctx.getSharedPreferences(PREF_VPN, Context.MODE_PRIVATE).getString("list", "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) out.add(arr.getJSONObject(i));
        } catch (Throwable ignored) {}
        return out;
    }

    private static void saveVpnProfiles(Context ctx, List<JSONObject> list) {
        JSONArray arr = new JSONArray();
        for (JSONObject o : list) arr.put(o);
        ctx.getSharedPreferences(PREF_VPN, Context.MODE_PRIVATE).edit().putString("list", arr.toString()).apply();
    }

    private static String getActiveVpnStatus() {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "connectivity");
            Object cm = Class.forName("android.net.IConnectivityManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            Object cfg = cm.getClass().getMethod("getLegacyVpnInfo").invoke(cm);
            if (cfg != null) {
                Field sf = cfg.getClass().getField("state");
                int st = sf.getInt(cfg);
                if (st == 3) return "Connected";
                if (st == 2) return "Connecting...";
                if (st == 4) return "Timed out";
                if (st == 5) return "Failed";
            }
        } catch (Throwable ignored) {}
        return "Not connected";
    }

    private static void disconnectLegacyVpn() {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "connectivity");
            Object cm = Class.forName("android.net.IConnectivityManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            cm.getClass().getMethod("prepareVpn", String.class, String.class).invoke(cm, "[Legacy VPN]", "[Legacy VPN]");
        } catch (Throwable ignored) {}
    }

    private static boolean connectLegacyVpn(JSONObject p) {
        try {
            Class<?> vpCls = Class.forName("com.android.internal.net.VpnProfile");
            Object vp = vpCls.getConstructor(String.class).newInstance(String.valueOf(System.currentTimeMillis()));
            vpCls.getField("name").set(vp, p.optString("name", "VPN"));
            vpCls.getField("server").set(vp, p.optString("server", ""));
            vpCls.getField("type").setInt(vp, p.optInt("typeIdx", 0));
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "connectivity");
            Object cm = Class.forName("android.net.IConnectivityManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            cm.getClass().getMethod("startLegacyVpn", vpCls).invoke(cm, vp);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---------------- Item 4: APN ----------------
    private static final Uri APN_URI = Uri.parse("content://telephony/carriers");
    private static final Uri PREF_APN_URI = Uri.parse("content://telephony/carriers/preferapn");

    static void renderApn(final SettingsActivity act, LinearLayout content) {
        String selectedId = "";
        Cursor pc = null;
        try {
            pc = act.getContentResolver().query(PREF_APN_URI, new String[] { "_id" }, null, null, null);
            if (pc != null && pc.moveToFirst()) selectedId = pc.getString(0);
        } catch (Throwable ignored) {}
        finally { if (pc != null) try { pc.close(); } catch (Throwable ignored) {} }

        TelephonyManager tm = (TelephonyManager) act.getSystemService(Context.TELEPHONY_SERVICE);
        String numeric = tm != null ? tm.getSimOperator() : "";
        M3Ui.Group top = new M3Ui.Group(act);
        top.add(M3Ui.makeRow(act, "Add new APN", "Create carrier access point", R.drawable.ic_sim,
                act.mStore.accent, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { showApnEditor(act, null, "", ""); }
                }));
        M3Ui.addGroup(content, top);

        M3Ui.addSectionHeader(act, content, "Access points", act.mStore.accent, act.mBold);
        M3Ui.Group listG = new M3Ui.Group(act);
        Cursor c = null;
        int count = 0;
        try {
            String sel = (numeric != null && numeric.length() > 0) ? ("numeric=\"" + numeric + "\"") : null;
            c = act.getContentResolver().query(APN_URI, new String[] { "_id", "name", "apn" }, sel, null, "_id ASC");
            while (c != null && c.moveToNext() && count < 30) {
                final String id = c.getString(0);
                final String nm = c.getString(1) != null ? c.getString(1) : "APN";
                final String apn = c.getString(2) != null ? c.getString(2) : "";
                boolean isSel = id.equals(selectedId);
                listG.add(M3Ui.makeRow(act, (isSel ? "● " : "") + nm, apn + (isSel ? " · Selected" : ""),
                        R.drawable.ic_sim, isSel ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, true,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                M3Dialog.showActionsSheet(act, nm,
                                        new String[] { "Use this APN", "Edit", "Delete" },
                                        act.mStore.accent, new M3Dialog.OnIndex() {
                                            @Override public void onSelect(int w) {
                                                if (w == 0) {
                                                    try {
                                                        ContentValues cv = new ContentValues();
                                                        cv.put("apn_id", id);
                                                        act.getContentResolver().update(PREF_APN_URI, cv, null, null);
                                                        act.toast("Selected " + nm);
                                                    } catch (Throwable e) { act.toast("Needs WRITE_APN_SETTINGS"); }
                                                } else if (w == 1) {
                                                    showApnEditor(act, id, nm, apn);
                                                    return;
                                                } else {
                                                    try {
                                                        act.getContentResolver().delete(Uri.withAppendedPath(APN_URI, id), null, null);
                                                        act.toast("Deleted " + nm);
                                                    } catch (Throwable e) { act.toast("Cannot delete APN"); }
                                                }
                                                act.renderKeepScroll();
                                            }
                                        });
                            }
                        }));
                count++;
            }
        } catch (Throwable ignored) {}
        finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} }
        if (count == 0) {
            listG.add(M3Ui.makeInfoRow(act, "No APNs found",
                    "Insert a SIM card or tap Add new APN above.", act.mBold, act.mNorm));
        }
        M3Ui.addGroup(content, listG);
    }

    private static void showApnEditor(final SettingsActivity act, final String id, String curName, String curApn) {
        M3Dialog.showTextInput(act, id == null ? "New APN name" : "Edit APN name", "Carrier name",
                curName, false, "Next", act.mStore.accent, new M3Dialog.OnText() {
                    @Override public void onSubmit(final String name) {
                        M3Dialog.showTextInput(act, "APN", "e.g. internet",
                                curApn, false, "Save", act.mStore.accent, new M3Dialog.OnText() {
                                    @Override public void onSubmit(String apn) {
                                        try {
                                            TelephonyManager tm = (TelephonyManager) act.getSystemService(Context.TELEPHONY_SERVICE);
                                            String num = tm != null && tm.getSimOperator() != null ? tm.getSimOperator() : "00101";
                                            ContentValues cv = new ContentValues();
                                            cv.put("name", name.trim());
                                            cv.put("apn", apn.trim());
                                            cv.put("numeric", num);
                                            if (num.length() >= 3) cv.put("mcc", num.substring(0, 3));
                                            if (num.length() > 3) cv.put("mnc", num.substring(3));
                                            if (id == null) act.getContentResolver().insert(APN_URI, cv);
                                            else act.getContentResolver().update(Uri.withAppendedPath(APN_URI, id), cv, null, null);
                                            act.toast("APN saved");
                                            act.renderKeepScroll();
                                        } catch (Throwable e) {
                                            act.toast("Needs WRITE_APN_SETTINGS");
                                        }
                                    }
                                });
                    }
                });
    }

    // ---------------- Item 6: Wi-Fi Direct ----------------
    static void renderWifiDirect(final SettingsActivity act, LinearLayout content) {
        final boolean hasWlan = new File("/sys/class/net/wlan0").exists();
        M3Ui.Group g = new M3Ui.Group(act);
        if (!hasWlan) {
            g.add(M3Ui.makeInfoRow(act, "Wi-Fi Direct unavailable",
                    "Emulator runs without wlan0. GT-S5570I hardware supports peer-to-peer Wi-Fi Direct discovery.",
                    act.mBold, act.mNorm));
        } else {
            final WifiP2pManager p2p = (WifiP2pManager) act.getSystemService(Context.WIFI_P2P_SERVICE);
            g.add(M3Ui.makeRow(act, "Search for peers", "Scan nearby Wi-Fi Direct devices",
                    R.drawable.ic_refresh, act.mStore.accent, act.mBold, act.mNorm, false,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (p2p == null) { act.toast("P2P service unavailable"); return; }
                            final WifiP2pManager.Channel ch = p2p.initialize(act, Looper.getMainLooper(), null);
                            p2p.discoverPeers(ch, new WifiP2pManager.ActionListener() {
                                @Override public void onSuccess() {
                                    act.toast("Searching Wi-Fi Direct peers...");
                                    p2p.requestPeers(ch, new WifiP2pManager.PeerListListener() {
                                        @Override public void onPeersAvailable(WifiP2pDeviceList peers) {
                                            int n = 0;
                                            for (WifiP2pDevice d : peers.getDeviceList()) n++;
                                            act.toast(n + " peer(s) found");
                                        }
                                    });
                                }
                                @Override public void onFailure(int r) { act.toast("Discovery failed (" + r + ")"); }
                            });
                        }
                    }));
        }
        M3Ui.addGroup(content, g);
    }

    // ---------------- Item 7: Unified M3 Hotspot Config Dialog ----------------
    static void showHotspotConfigDialog(final SettingsActivity act, final WifiManager wm) {
        if (wm == null) { act.toast("Wi-Fi service unavailable"); return; }
        WifiConfiguration cur = null;
        try {
            cur = (WifiConfiguration) wm.getClass().getMethod("getWifiApConfiguration").invoke(wm);
        } catch (Throwable ignored) {}
        final String curSsid = (cur != null && cur.SSID != null && cur.SSID.length() > 0) ? cur.SSID : "TassVE-Hotspot";
        final String curPwd = (cur != null && cur.preSharedKey != null) ? cur.preSharedKey : "";
        final boolean[] isWpa = { cur == null || cur.allowedKeyManagement.get(WifiConfiguration.KeyMgmt.WPA_PSK) || curPwd.length() > 0 };

        android.widget.LinearLayout box = new android.widget.LinearLayout(act);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(14, 8, 14, 4);

        final TextView ssidLbl = new TextView(act);
        ssidLbl.setText("Hotspot name (SSID)");
        ssidLbl.setTextColor(M3Ui.INK2);
        ssidLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        ssidLbl.setPadding(2, 0, 0, 3);
        box.addView(ssidLbl);

        final android.widget.EditText ssidEt = new android.widget.EditText(act);
        ssidEt.setSingleLine(true);
        ssidEt.setText(curSsid);
        ssidEt.setTextColor(M3Ui.INK);
        ssidEt.setHint("Network name");
        ssidEt.setHintTextColor(M3Ui.HINT);
        ssidEt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        ssidEt.setBackground(M3Ui.roundRect(M3Ui.CARD, 10f));
        ssidEt.setPadding(10, 6, 10, 6);
        box.addView(ssidEt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));

        final TextView secLbl = new TextView(act);
        secLbl.setText("Security");
        secLbl.setTextColor(M3Ui.INK2);
        secLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        secLbl.setPadding(2, 8, 0, 4);
        box.addView(secLbl);

        LinearLayout seg = new LinearLayout(act);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] btns = new TextView[2];
        final android.widget.EditText pwdEt = new android.widget.EditText(act);
        final TextView pwdLbl = new TextView(act);

        final Runnable syncSec = new Runnable() {
            @Override public void run() {
                for (int j = 0; j < 2; j++) {
                    boolean active = (j == 0) == isWpa[0];
                    btns[j].setBackground(M3Ui.pillBg(active ? act.mStore.accent : M3Ui.PILL,
                            active ? M3Ui.mix(act.mStore.accent, M3Ui.INK, 0.2f) : M3Ui.CARD_PRESS, 12f));
                    btns[j].setTextColor(active ? act.mStore.accentOn : M3Ui.INK);
                }
                int vis = isWpa[0] ? View.VISIBLE : View.GONE;
                pwdLbl.setVisibility(vis);
                pwdEt.setVisibility(vis);
            }
        };
        btns[0] = M3Ui.makePillBtn(act, "WPA2 PSK", isWpa[0], act.mStore.accent, act.mStore.accentOn, act.mBold,
                new View.OnClickListener() { @Override public void onClick(View v) { isWpa[0] = true; syncSec.run(); } });
        btns[1] = M3Ui.makePillBtn(act, "Open", !isWpa[0], act.mStore.accent, act.mStore.accentOn, act.mBold,
                new View.OnClickListener() { @Override public void onClick(View v) { isWpa[0] = false; syncSec.run(); } });
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(0, 26, 1f);
        lp0.rightMargin = 5;
        seg.addView(btns[0], lp0);
        seg.addView(btns[1], new LinearLayout.LayoutParams(0, 26, 1f));
        box.addView(seg);

        pwdLbl.setText("Password (min 8 chars)");
        pwdLbl.setTextColor(M3Ui.INK2);
        pwdLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        pwdLbl.setPadding(2, 8, 0, 3);
        box.addView(pwdLbl);

        pwdEt.setSingleLine(true);
        pwdEt.setText(curPwd);
        pwdEt.setTextColor(M3Ui.INK);
        pwdEt.setHint("Enter password");
        pwdEt.setHintTextColor(M3Ui.HINT);
        pwdEt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        pwdEt.setBackground(M3Ui.roundRect(M3Ui.CARD, 10f));
        pwdEt.setPadding(10, 6, 10, 6);
        box.addView(pwdEt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));
        syncSec.run();

        android.app.AlertDialog d = new android.app.AlertDialog.Builder(act)
                .setTitle("Configure hotspot")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        String s = ssidEt.getText() != null ? ssidEt.getText().toString().trim() : "";
                        String pwd = pwdEt.getText() != null ? pwdEt.getText().toString() : "";
                        if (s.length() == 0) { act.toast("SSID required"); return; }
                        if (isWpa[0] && pwd.length() < 8) { act.toast("WPA2 password needs 8+ chars"); return; }
                        try {
                            WifiConfiguration nc = new WifiConfiguration();
                            nc.SSID = s;
                            if (isWpa[0]) {
                                nc.preSharedKey = pwd;
                                nc.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK);
                            } else {
                                nc.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                            }
                            wm.getClass().getMethod("setWifiApConfiguration", WifiConfiguration.class).invoke(wm, nc);
                            act.toast("Hotspot saved: " + s);
                            act.renderKeepScroll();
                        } catch (Throwable e) {
                            act.toast("Hotspot config requires system permission");
                        }
                    }
                })
                .create();
        d.show();
        android.widget.Button p = d.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
        android.widget.Button n = d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE);
        if (p != null) p.setTextColor(act.mStore.accent);
        if (n != null) n.setTextColor(act.mStore.accent);
    }

    static boolean setUsbTethering(ConnectivityManager cm, boolean on) {
        if (cm == null) return false;
        try {
            Method m = cm.getClass().getMethod("setUsbTethering", boolean.class);
            int res = (Integer) m.invoke(cm, on);
            return res == 0;
        } catch (Throwable ignored) { return false; }
    }

    static void setBluetoothTethering(final SettingsActivity act, final boolean on) {
        try {
            final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
            if (bt == null) { act.toast("Bluetooth unavailable"); return; }
            bt.getProfileProxy(act, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    try {
                        proxy.getClass().getMethod("setBluetoothTethering", boolean.class).invoke(proxy, on);
                        act.toast("Bluetooth tethering " + (on ? "on" : "off"));
                    } catch (Throwable ignored) {}
                    bt.closeProfileProxy(profile, proxy);
                }
                @Override public void onServiceDisconnected(int profile) {}
            }, 5); // BluetoothProfile.PAN = 5
        } catch (Throwable ignored) { act.toast("BT tethering unavailable"); }
    }

    // ---------------- Item 8: Bluetooth Received Files ----------------
    static void showReceivedBtFiles(final SettingsActivity act) {
        File dir = new File(Environment.getExternalStorageDirectory(), "bluetooth");
        File[] files = dir.exists() ? dir.listFiles() : null;
        if (files == null || files.length == 0) {
            M3Dialog.showInfo(act, "Received files", "No files in /sdcard/bluetooth yet.", act.mStore.accent);
            return;
        }
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) {
            names[i] = files[i].getName() + " (" + DevicePages.fmtBytes(files[i].length()) + ")";
        }
        M3Dialog.showSingleChoice(act, "Received Bluetooth files", names, 0, act.mStore.accent,
                new M3Dialog.OnIndex() {
                    @Override public void onSelect(int w) {
                        try {
                            Intent fi = new Intent();
                            fi.setClassName("com.tassve.files", "com.tassve.files.FilesActivity");
                            act.startActivity(fi);
                        } catch (Throwable ignored) {}
                    }
                });
    }

    // ---------------- Item 9: USB Mode Selector ----------------
    static void showUsbModeDialog(final SettingsActivity act) {
        final String[] funcs = { "mtp", "ptp", "mass_storage", "none" };
        final String[] labels = { "File transfer (MTP)", "Photo transfer (PTP)", "USB Mass Storage", "No data transfer (Charging)" };
        String curCfg = SettingsStore.getProp("persist.sys.usb.config", "mtp,adb");
        int sel = 0;
        for (int i = 0; i < funcs.length; i++) {
            if (curCfg.contains(funcs[i])) { sel = i; break; }
        }
        M3Dialog.showSingleChoice(act, "USB mode", labels, sel, act.mStore.accent,
                new M3Dialog.OnIndex() {
                    @Override public void onSelect(int w) {
                        boolean adbOn = SettingsStore.getGlobalInt(act.getContentResolver(), Settings.Global.ADB_ENABLED, 0) != 0;
                        String target = "none".equals(funcs[w]) ? (adbOn ? "adb" : "none")
                                : (adbOn ? (funcs[w] + ",adb") : funcs[w]);
                        try {
                            Object um = act.getSystemService("usb");
                            if (um != null && !"none".equals(funcs[w])) {
                                um.getClass().getMethod("setCurrentFunction", String.class, boolean.class)
                                        .invoke(um, funcs[w], true);
                            }
                        } catch (Throwable ignored) {}
                        SettingsStore.setProp("persist.sys.usb.config", target);
                        act.toast("USB mode: " + labels[w]);
                        act.renderKeepScroll();
                    }
                });
    }
}
