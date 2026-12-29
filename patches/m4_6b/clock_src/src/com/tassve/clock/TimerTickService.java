package com.tassve.clock;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Lightweight START_NOT_STICKY service that updates the custom Timer notification
 * once per second only while a timer is running and the display is awake.
 * Stops itself immediately on pause, reset, stop, or expiry (zero idle footprint).
 */
public final class TimerTickService extends Service {
    private final Handler mHandler = new Handler();
    private PowerManager mPm;
    private boolean mScreenRxReg = false;

    private final BroadcastReceiver mScreenOnRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            refreshAndSchedule();
        }
    };

    private final Runnable mTick = new Runnable() {
        @Override public void run() {
            refreshAndSchedule();
        }
    };

    static void ensureRunning(Context ctx) {
        try {
            ctx.getApplicationContext().startService(
                    new Intent(ctx.getApplicationContext(), TimerTickService.class));
        } catch (Throwable ignored) {}
    }

    static void stop(Context ctx) {
        try {
            ctx.getApplicationContext().stopService(
                    new Intent(ctx.getApplicationContext(), TimerTickService.class));
        } catch (Throwable ignored) {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mPm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (!mScreenRxReg) {
            registerReceiver(mScreenOnRx, new IntentFilter(Intent.ACTION_SCREEN_ON));
            mScreenRxReg = true;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        refreshAndSchedule();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacks(mTick);
        if (mScreenRxReg) {
            try { unregisterReceiver(mScreenOnRx); } catch (IllegalArgumentException ignored) {}
            mScreenRxReg = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void refreshAndSchedule() {
        mHandler.removeCallbacks(mTick);
        TimerStore.State s = TimerStore.load(this);
        if (!s.active || !s.running || s.expired) {
            stopSelf();
            return;
        }
        if (mPm != null && !mPm.isScreenOn()) {
            // Avoid waking CPU while screen is off; ACTION_SCREEN_ON resumes ticking.
            return;
        }
        TimerStore.showOngoingNotification(this);
        long rem = Math.max(0L, s.endWallMs - System.currentTimeMillis());
        long delay = rem % 1000L;
        if (delay < 80L) delay += 1000L;
        else delay += 30L;
        mHandler.postDelayed(mTick, Math.min(1030L, Math.max(200L, delay)));
    }
}
