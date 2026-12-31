package com.android.systemui.tassve;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class MiniPixelReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : "";
        if ("com.tassve.ACTION_THEME_CHANGED".equals(action)) {
            MiniPixelController.applyTheme();
        } else if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
            MiniPixelController.updateBattery(intent);
        } else {
            if ("android.bluetooth.adapter.action.STATE_CHANGED".equals(action)) {
                int st = intent.getIntExtra("android.bluetooth.adapter.extra.STATE", -1);
                if (st == 12) PixelShadeView.ensureBtPermanentDiscoverable(context);
            }
            MiniPixelController.refreshTiles();
        }
    }
}
