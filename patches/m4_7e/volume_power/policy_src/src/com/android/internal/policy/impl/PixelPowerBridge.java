package com.android.internal.policy.impl;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.PowerManager;
import android.os.SystemClock;
import java.lang.reflect.Method;

/**
 * Package-private bridge inside android.policy.jar connecting SystemUI's QS footer Power button
 * and PixelPowerMenu's Lock card cleanly to PhoneWindowManager.
 */
public final class PixelPowerBridge {
    public static final String ACTION_SHOW_POWER_MENU = "com.tassve.ACTION_SHOW_POWER_MENU";
    private static PhoneWindowManager sPolicy;
    private static boolean sAttached = false;

    private PixelPowerBridge() {}

    public static void attachPolicy(final PhoneWindowManager pwm, Context ctx) {
        if (pwm == null || ctx == null) return;
        sPolicy = pwm;
        if (sAttached) return;
        sAttached = true;
        try {
            IntentFilter f = new IntentFilter(ACTION_SHOW_POWER_MENU);
            BroadcastReceiver rx = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (pwm.mHandler != null) {
                        pwm.mHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                pwm.showGlobalActionsDialog();
                            }
                        });
                    }
                }
            };
            ctx.registerReceiver(rx, f, "android.permission.STATUS_BAR_SERVICE", pwm.mHandler);
        } catch (Throwable ignored) {}
    }

    public static void lockScreen(Context ctx) {
        try {
            if (sPolicy != null) {
                sPolicy.lockNow(null);
            }
        } catch (Throwable ignored) {}
        try {
            if (ctx != null) {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    Method m = pm.getClass().getMethod("goToSleep", long.class);
                    m.invoke(pm, Long.valueOf(SystemClock.uptimeMillis()));
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void handleKeyguardVolumeKey(PhoneWindowManager pwm, Context ctx, int keyCode) {
        if (ctx == null) return;
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int dir = (keyCode == 24 /* KEYCODE_VOLUME_UP */)
                    ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            int flags = AudioManager.FLAG_SHOW_UI
                    | AudioManager.FLAG_PLAY_SOUND
                    | AudioManager.FLAG_VIBRATE;
            am.adjustSuggestedStreamVolume(dir, AudioManager.USE_DEFAULT_STREAM_TYPE, flags);
        } catch (Throwable ignored) {}
    }
}
