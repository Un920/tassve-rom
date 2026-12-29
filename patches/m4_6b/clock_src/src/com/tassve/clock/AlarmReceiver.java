package com.tassve.clock;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import java.util.Calendar;

/**
 * Pixel-style alarm receiver:
 *  - Fires full-screen AlarmAlertActivity (whether screen is off, locked, or in another app)
 *  - Posts clean M3 notification with monochrome icon, Snooze (+10m), and Stop actions
 *  - Zero legacy android.R.drawable.ic_menu_close_clear_cancel icons
 */
public final class AlarmReceiver extends BroadcastReceiver {
    static final String ACTION_SNOOZE_ALARM = "com.tassve.clock.ACTION_SNOOZE_ALARM";
    static final String ACTION_CLOSE_ALERT = "com.tassve.clock.ACTION_CLOSE_ALERT";
    static final int NOTIF_BASE = 4500;
    private static final int SNOOZE_MINUTES = 10;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        int id = intent.getIntExtra(AlarmStore.EXTRA_ALARM_ID, 0);
        String label = intent.getStringExtra(AlarmStore.EXTRA_ALARM_LABEL);
        if (label == null || label.length() == 0) label = "Alarm";

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        if (AlarmStore.ACTION_DISMISS_ALARM.equals(action)) {
            AlarmKlaxon.stop();
            if (nm != null) nm.cancel(NOTIF_BASE + id);
            context.sendBroadcast(new Intent(ACTION_CLOSE_ALERT));
            return;
        }

        if (ACTION_SNOOZE_ALARM.equals(action)) {
            AlarmKlaxon.stop();
            if (nm != null) nm.cancel(NOTIF_BASE + id);
            scheduleSnooze(context, id, label);
            context.sendBroadcast(new Intent(ACTION_CLOSE_ALERT));
            return;
        }

        if (AlarmStore.ACTION_FIRE_ALARM.equals(action)) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            PowerManager.WakeLock wl = null;
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                        "TassVEClock:AlarmFire");
                wl.acquire(10000L);
            }
            try {
                AlarmKlaxon.start(context);

                Intent alertIntent = new Intent(context, AlarmAlertActivity.class);
                alertIntent.putExtra(AlarmStore.EXTRA_ALARM_ID, id);
                alertIntent.putExtra(AlarmStore.EXTRA_ALARM_LABEL, label);
                alertIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_NO_USER_ACTION
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);

                PendingIntent alertPi = PendingIntent.getActivity(
                        context, NOTIF_BASE + id, alertIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                Intent dismissIntent = new Intent(context, AlarmReceiver.class);
                dismissIntent.setAction(AlarmStore.ACTION_DISMISS_ALARM);
                dismissIntent.putExtra(AlarmStore.EXTRA_ALARM_ID, id);
                PendingIntent dismissPi = PendingIntent.getBroadcast(
                        context, NOTIF_BASE + id, dismissIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                Intent snoozeIntent = new Intent(context, AlarmReceiver.class);
                snoozeIntent.setAction(ACTION_SNOOZE_ALARM);
                snoozeIntent.putExtra(AlarmStore.EXTRA_ALARM_ID, id);
                snoozeIntent.putExtra(AlarmStore.EXTRA_ALARM_LABEL, label);
                PendingIntent snoozePi = PendingIntent.getBroadcast(
                        context, NOTIF_BASE + id + 1000, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT);

                Calendar now = Calendar.getInstance();
                String timeStr = AlarmStore.formatTime(context,
                        now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));

                Notification.Builder b = new Notification.Builder(context)
                        .setSmallIcon(R.drawable.stat_notify_alarm)
                        .setContentTitle(label)
                        .setContentText(timeStr)
                        .setPriority(Notification.PRIORITY_MAX)
                        .setOngoing(true)
                        .setAutoCancel(false)
                        .setContentIntent(alertPi)
                        .setFullScreenIntent(alertPi, true)
                        .setDeleteIntent(dismissPi)
                        .addAction(R.drawable.ic_notif_snooze, "Snooze", snoozePi)
                        .addAction(R.drawable.ic_notif_stop, "Stop", dismissPi);

                if (nm != null) {
                    nm.notify(NOTIF_BASE + id, b.build());
                }

                // Always launch full-screen Pixel alarm UI immediately (even when awake in another app!)
                try {
                    context.startActivity(alertIntent);
                } catch (Throwable ignored) {}

                AlarmStore.handleFired(context, id);
            } finally {
                if (wl != null && wl.isHeld()) wl.release();
            }
        }
    }

    static void scheduleSnooze(Context ctx, int id, String label) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ctx, AlarmReceiver.class);
        i.setAction(AlarmStore.ACTION_FIRE_ALARM);
        i.putExtra(AlarmStore.EXTRA_ALARM_ID, id);
        i.putExtra(AlarmStore.EXTRA_ALARM_LABEL, label);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, NOTIF_BASE + id, i, PendingIntent.FLAG_UPDATE_CURRENT);
        long trig = System.currentTimeMillis() + SNOOZE_MINUTES * 60000L;
        if (am != null) am.setExact(AlarmManager.RTC_WAKEUP, trig, pi);
        AlarmStore.updateSystemNextAlarm(ctx, trig);
    }
}
