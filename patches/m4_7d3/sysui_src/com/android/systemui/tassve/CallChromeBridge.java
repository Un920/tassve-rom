package com.android.systemui.tassve;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.provider.Settings;
import android.view.View;

import java.util.List;

/**
 * M4.7D-3 SystemUI helper:
 *  1. Hides KitKat's "mute" and "speakerphone" status bar icons without shifting slot indices.
 *  2. Publishes the active Bluetooth HFP headset name into Settings.System ("tassve_bt_hfp_name")
 *     so Dialer's In-Call UI (which lacks BLUETOOTH permission) can show the real device name.
 */
public final class CallChromeBridge {
    private static final String KEY_BT_NAME = "tassve_bt_hfp_name";
    private static boolean sInit = false;

    private CallChromeBridge() {}

    public static void applySlotVisibility(String slot, View iconView) {
        if (iconView == null) return;
        if ("mute".equals(slot) || "speakerphone".equals(slot)) {
            iconView.setVisibility(View.GONE);
        }
    }

    public static void initBtBridge(final Context ctx) {
        if (sInit || ctx == null) return;
        sInit = true;
        try {
            final Context app = ctx.getApplicationContext();
            TassveIncomingPopup.init(app);
            refreshBtName(app);
            IntentFilter f = new IntentFilter();
            f.addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED);
            f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            f.addAction("com.tassve.ACTION_SET_CALL_A11Y");
            app.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    if ("com.tassve.ACTION_SET_CALL_A11Y".equals(i.getAction())) {
                        boolean hang = i.getBooleanExtra("power_hangup", false);
                        try {
                            // 2 = INCALL_POWER_BUTTON_BEHAVIOR_HANGUP, 1 = SCREEN_OFF
                            Settings.Secure.putInt(app.getContentResolver(), "incall_power_button_behavior", hang ? 2 : 1);
                        } catch (Throwable ignored) {}
                        return;
                    }
                    if (BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED.equals(i.getAction())) {
                        int st = i.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED);
                        if (st == BluetoothProfile.STATE_CONNECTED) {
                            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                            if (d != null && d.getName() != null) {
                                saveName(app, d.getName());
                                return;
                            }
                        } else if (st == BluetoothProfile.STATE_DISCONNECTED) {
                            saveName(app, "");
                            return;
                        }
                    }
                    refreshBtName(app);
                }
            }, f);
        } catch (Throwable ignored) {}
    }

    private static void refreshBtName(final Context ctx) {
        try {
            final BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba == null || !ba.isEnabled()) { saveName(ctx, ""); return; }
            ba.getProfileProxy(ctx, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    String name = "";
                    try {
                        List<BluetoothDevice> devs = proxy.getConnectedDevices();
                        if (devs != null && !devs.isEmpty()) {
                            String n = devs.get(0).getName();
                            if (n != null) name = n.trim();
                        }
                    } catch (Throwable ignored) {}
                    saveName(ctx, name);
                    try { ba.closeProfileProxy(profile, proxy); } catch (Throwable ignored) {}
                }
                @Override public void onServiceDisconnected(int profile) {}
            }, BluetoothProfile.HEADSET);
        } catch (Throwable ignored) { saveName(ctx, ""); }
    }

    private static void saveName(Context ctx, String name) {
        try {
            Settings.System.putString(ctx.getContentResolver(), KEY_BT_NAME, name != null ? name : "");
        } catch (Throwable ignored) {}
    }
}
