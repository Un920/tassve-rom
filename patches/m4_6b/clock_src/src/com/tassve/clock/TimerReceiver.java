package com.tassve.clock;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/**
 * Handles background Timer expiry & notification actions (+1:00, Stop, Pause/Resume).
 * Launches full-screen TimerAlertActivity even when screen is off or inside another app.
 */
public final class TimerReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();

        if (TimerStore.ACTION_TIMER_STOP.equals(action)) {
            TimerStore.clear(context);
            return;
        }
        if (TimerStore.ACTION_TIMER_PLUS_ONE.equals(action)) {
            TimerStore.plusOneMinute(context);
            return;
        }
        if (TimerStore.ACTION_TIMER_TOGGLE.equals(action)) {
            TimerStore.State s = TimerStore.load(context);
            if (s.running) TimerStore.pause(context);
            else TimerStore.resume(context);
            return;
        }
        if (TimerStore.ACTION_TIMER_EXPIRED.equals(action)) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            PowerManager.WakeLock wl = null;
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                        "TassVEClock:TimerExpired");
                wl.acquire(10000L);
            }
            try {
                TimerStore.markExpired(context);
                AlarmKlaxon.start(context);

                Intent alertIntent = new Intent(context, TimerAlertActivity.class);
                alertIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_NO_USER_ACTION
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent alertPi = PendingIntent.getActivity(
                        context, TimerStore.NOTIF_ID, alertIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                Intent plusIntent = new Intent(context, TimerReceiver.class);
                plusIntent.setAction(TimerStore.ACTION_TIMER_PLUS_ONE);
                PendingIntent plusPi = PendingIntent.getBroadcast(
                        context, TimerStore.NOTIF_ID + 2, plusIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                Intent stopIntent = new Intent(context, TimerReceiver.class);
                stopIntent.setAction(TimerStore.ACTION_TIMER_STOP);
                PendingIntent stopPi = PendingIntent.getBroadcast(
                        context, TimerStore.NOTIF_ID + 3, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                Notification.Builder b = new Notification.Builder(context)
                        .setSmallIcon(R.drawable.stat_notify_timer)
                        .setContentTitle("Timer finished")
                        .setContentText("Tap to open or stop")
                        .setPriority(Notification.PRIORITY_MAX)
                        .setOngoing(true)
                        .setAutoCancel(false)
                        .setContentIntent(alertPi)
                        .setFullScreenIntent(alertPi, true)
                        .setDeleteIntent(stopPi)
                        .addAction(R.drawable.ic_notif_plus, "+1:00", plusPi)
                        .addAction(R.drawable.ic_notif_stop, "Stop", stopPi);

                if (nm != null) nm.notify(TimerStore.NOTIF_ID, b.build());
                try { context.startActivity(alertIntent); } catch (Throwable ignored) {}
            } finally {
                if (wl != null && wl.isHeld()) wl.release();
            }
        }
    }
}
