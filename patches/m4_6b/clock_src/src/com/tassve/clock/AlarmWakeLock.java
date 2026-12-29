package com.tassve.clock;

import android.content.Context;
import android.os.PowerManager;

/**
 * Holds a SCREEN_BRIGHT_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP so alarms and expired
 * timers reliably wake the display from deep sleep (mScreenOn=false) on API 19.
 * Note: ACQUIRE_CAUSES_WAKEUP is ignored with PARTIAL_WAKE_LOCK on Android 4.4.
 */
final class AlarmWakeLock {
    private static PowerManager.WakeLock sScreenWl;
    private static final long MAX_HOLD_MS = 60000L;

    private AlarmWakeLock() {}

    @SuppressWarnings("deprecation")
    static synchronized void acquireScreen(Context ctx) {
        try {
            if (sScreenWl != null && sScreenWl.isHeld()) {
                sScreenWl.acquire(MAX_HOLD_MS);
                return;
            }
            PowerManager pm = (PowerManager) ctx.getApplicationContext()
                    .getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                sScreenWl = pm.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                                | PowerManager.ACQUIRE_CAUSES_WAKEUP
                                | PowerManager.ON_AFTER_RELEASE,
                        "TassVEClock:AlertWake");
                sScreenWl.setReferenceCounted(false);
                sScreenWl.acquire(MAX_HOLD_MS);
            }
        } catch (Throwable ignored) {
            sScreenWl = null;
        }
    }

    static synchronized void release() {
        try {
            if (sScreenWl != null && sScreenWl.isHeld()) sScreenWl.release();
        } catch (Throwable ignored) {}
        sScreenWl = null;
    }
}
