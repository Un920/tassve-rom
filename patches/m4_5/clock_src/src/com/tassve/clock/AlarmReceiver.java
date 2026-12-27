package com.tassve.clock;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.PowerManager;

/**
 * Handles fired alarms and Dismiss actions with minimal wake-lock duration.
 */
public final class AlarmReceiver extends BroadcastReceiver {
    private static final int NOTIF_BASE = 4500;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        int id = intent.getIntExtra(AlarmStore.EXTRA_ALARM_ID, 0);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        if (AlarmStore.ACTION_DISMISS_ALARM.equals(action)) {
            if (nm != null) nm.cancel(NOTIF_BASE + id);
            return;
        }

        if (AlarmStore.ACTION_FIRE_ALARM.equals(action)) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            PowerManager.WakeLock wl = null;
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TassVEClock:Alarm");
                wl.acquire(10000L);
            }
            try {
                String label = intent.getStringExtra(AlarmStore.EXTRA_ALARM_LABEL);
                if (label == null || label.length() == 0) label = "Alarm";

                Intent openIntent = new Intent(context, ClockActivity.class);
                openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                PendingIntent openPi = PendingIntent.getActivity(
                        context, NOTIF_BASE + id, openIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                Intent dismissIntent = new Intent(context, AlarmReceiver.class);
                dismissIntent.setAction(AlarmStore.ACTION_DISMISS_ALARM);
                dismissIntent.putExtra(AlarmStore.EXTRA_ALARM_ID, id);
                PendingIntent dismissPi = PendingIntent.getBroadcast(
                        context, NOTIF_BASE + id, dismissIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                if (sound == null) {
                    sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                }

                Notification.Builder b = new Notification.Builder(context)
                        .setSmallIcon(R.drawable.ic_launcher)
                        .setContentTitle(label)
                        .setContentText("Tap to open Clock")
                        .setPriority(Notification.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .setContentIntent(openPi)
                        .setDeleteIntent(dismissPi)
                        .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPi)
                        .setVibrate(new long[] { 0, 300, 200, 300 });
                if (sound != null) b.setSound(sound);

                if (nm != null) {
                    nm.notify(NOTIF_BASE + id, b.build());
                }
                AlarmStore.handleFired(context, id);
            } finally {
                if (wl != null && wl.isHeld()) wl.release();
            }
        }
    }
}
