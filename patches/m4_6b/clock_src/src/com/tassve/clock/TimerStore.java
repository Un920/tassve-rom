package com.tassve.clock;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.provider.Settings;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Locale;

/**
 * Persistent Timer state + exact AlarmManager scheduling + M3 ongoing notification.
 * Survives app exit, tab switching, and screen-off sleep on Android 4.4 (API 19).
 */
final class TimerStore {
    static final String ACTION_TIMER_EXPIRED = "com.tassve.clock.ACTION_TIMER_EXPIRED";
    static final String ACTION_TIMER_STOP = "com.tassve.clock.ACTION_TIMER_STOP";
    static final String ACTION_TIMER_PLUS_ONE = "com.tassve.clock.ACTION_TIMER_PLUS_ONE";
    static final String ACTION_TIMER_TOGGLE = "com.tassve.clock.ACTION_TIMER_TOGGLE";
    static final String ACTION_TIMER_CHANGED = "com.tassve.clock.ACTION_TIMER_CHANGED";
    static final String ACTION_CLOSE_TIMER_ALERT = "com.tassve.clock.ACTION_CLOSE_TIMER_ALERT";
    static final int NOTIF_ID = 4600;

    private static final String PREFS = "tassve_timer";
    private static final String K_ACTIVE = "active";
    private static final String K_RUNNING = "running";
    private static final String K_EXPIRED = "expired";
    private static final String K_TOTAL_MS = "total_ms";
    private static final String K_REMAIN_MS = "remain_ms";
    private static final String K_END_WALL_MS = "end_wall_ms";
    private static final String K_LABEL = "label";

    static final class State {
        boolean active;
        boolean running;
        boolean expired;
        long totalMs;
        long remainMs;
        long endWallMs;
        String label = "Timer";

        long currentDeltaMs() {
            if (expired || running) {
                return endWallMs - System.currentTimeMillis();
            }
            return remainMs;
        }
    }

    private TimerStore() {}

    static State load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        State s = new State();
        s.active = sp.getBoolean(K_ACTIVE, false);
        s.running = sp.getBoolean(K_RUNNING, false);
        s.expired = sp.getBoolean(K_EXPIRED, false);
        s.totalMs = sp.getLong(K_TOTAL_MS, 0L);
        s.remainMs = sp.getLong(K_REMAIN_MS, 0L);
        s.endWallMs = sp.getLong(K_END_WALL_MS, 0L);
        s.label = sp.getString(K_LABEL, "Timer");
        if (s.active && s.running && !s.expired && System.currentTimeMillis() >= s.endWallMs) {
            s.expired = true;
            s.running = false;
        }
        return s;
    }

    static void start(Context ctx, long durationMs, String label) {
        if (durationMs <= 0L) return;
        long endWall = System.currentTimeMillis() + durationMs;
        saveRaw(ctx, true, true, false, durationMs, durationMs, endWall, label == null ? "Timer" : label);
        scheduleExpiry(ctx, endWall);
        showOngoingNotification(ctx);
        TimerTickService.ensureRunning(ctx);
        notifyChanged(ctx);
    }

    static void pause(Context ctx) {
        State s = load(ctx);
        if (!s.active || !s.running) return;
        long rem = Math.max(1000L, s.endWallMs - System.currentTimeMillis());
        saveRaw(ctx, true, false, false, s.totalMs, rem, 0L, s.label);
        cancelExpiry(ctx);
        TimerTickService.stop(ctx);
        showOngoingNotification(ctx);
        notifyChanged(ctx);
    }

    static void resume(Context ctx) {
        State s = load(ctx);
        if (!s.active || s.running) return;
        long rem = s.remainMs > 0L ? s.remainMs : Math.max(1000L, s.totalMs);
        long endWall = System.currentTimeMillis() + rem;
        saveRaw(ctx, true, true, false, Math.max(s.totalMs, rem), rem, endWall, s.label);
        scheduleExpiry(ctx, endWall);
        showOngoingNotification(ctx);
        TimerTickService.ensureRunning(ctx);
        notifyChanged(ctx);
    }

    static void plusOneMinute(Context ctx) {
        State s = load(ctx);
        if (!s.active) return;
        if (s.expired) {
            long endWall = System.currentTimeMillis() + 60000L;
            saveRaw(ctx, true, true, false, 60000L, 60000L, endWall, s.label);
            AlarmKlaxon.stop();
            cancelNotif(ctx);
            scheduleExpiry(ctx, endWall);
            showOngoingNotification(ctx);
            TimerTickService.ensureRunning(ctx);
            ctx.sendBroadcast(new Intent(ACTION_CLOSE_TIMER_ALERT));
        } else if (s.running) {
            long endWall = Math.max(System.currentTimeMillis(), s.endWallMs) + 60000L;
            long total = s.totalMs + 60000L;
            saveRaw(ctx, true, true, false, total, endWall - System.currentTimeMillis(), endWall, s.label);
            scheduleExpiry(ctx, endWall);
            showOngoingNotification(ctx);
            TimerTickService.ensureRunning(ctx);
        } else {
            long rem = s.remainMs + 60000L;
            long total = Math.max(s.totalMs + 60000L, rem);
            saveRaw(ctx, true, false, false, total, rem, 0L, s.label);
            showOngoingNotification(ctx);
        }
        notifyChanged(ctx);
    }

    static void reset(Context ctx) {
        State s = load(ctx);
        if (!s.active) return;
        AlarmKlaxon.stop();
        cancelExpiry(ctx);
        TimerTickService.stop(ctx);
        cancelNotif(ctx);
        saveRaw(ctx, true, false, false, s.totalMs, s.totalMs, 0L, s.label);
        ctx.sendBroadcast(new Intent(ACTION_CLOSE_TIMER_ALERT));
        notifyChanged(ctx);
    }

    static void clear(Context ctx) {
        AlarmKlaxon.stop();
        cancelExpiry(ctx);
        TimerTickService.stop(ctx);
        cancelNotif(ctx);
        saveRaw(ctx, false, false, false, 0L, 0L, 0L, "Timer");
        ctx.sendBroadcast(new Intent(ACTION_CLOSE_TIMER_ALERT));
        notifyChanged(ctx);
    }

    static void markExpired(Context ctx) {
        TimerTickService.stop(ctx);
        State s = load(ctx);
        long endWall = s.endWallMs > 0L ? s.endWallMs : System.currentTimeMillis();
        saveRaw(ctx, true, false, true, s.totalMs > 0L ? s.totalMs : 60000L, 0L, endWall, s.label);
        notifyChanged(ctx);
    }

    static void rescheduleIfRunning(Context ctx) {
        State s = load(ctx);
        if (s.active && s.running && !s.expired) {
            scheduleExpiry(ctx, s.endWallMs);
            TimerTickService.ensureRunning(ctx);
        }
    }

    static int loadAccent(Context ctx) {
        try {
            String a = Settings.System.getString(ctx.getContentResolver(), "tassve_accent_color");
            if (a != null && a.trim().length() > 0) return Color.parseColor(a.trim());
        } catch (Throwable ignored) {}
        return 0xFFD0BCFF;
    }

    static int loadAccentOn(Context ctx) {
        try {
            String a = Settings.System.getString(ctx.getContentResolver(), "tassve_accent_on_color");
            if (a != null && a.trim().length() > 0) return Color.parseColor(a.trim());
        } catch (Throwable ignored) {}
        return 0xFF381E72;
    }

    static void showOngoingNotification(Context ctx) {
        State s = load(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (!s.active || s.expired) return;

        Intent open = new Intent(ctx, ClockActivity.class);
        open.setAction("android.intent.action.SHOW_TIMERS");
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(ctx, NOTIF_ID, open, PendingIntent.FLAG_UPDATE_CURRENT);

        PendingIntent togglePi = broadcastPi(ctx, ACTION_TIMER_TOGGLE, NOTIF_ID + 1);
        PendingIntent plusPi = broadcastPi(ctx, ACTION_TIMER_PLUS_ONE, NOTIF_ID + 2);
        PendingIntent stopPi = broadcastPi(ctx, ACTION_TIMER_STOP, NOTIF_ID + 3);

        int accent = loadAccent(ctx);
        int accentOn = loadAccentOn(ctx);

        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.notif_timer);
        rv.setTextViewText(R.id.tassve_notif_timer_label, s.running ? "Timer" : "Timer paused");
        rv.setTextColor(R.id.tassve_notif_timer_label, 0xFFB5B0C0);
        rv.setTextViewText(R.id.tassve_notif_timer_time, formatDuration(Math.max(0L, s.currentDeltaMs())));
        rv.setTextColor(R.id.tassve_notif_timer_time, s.running ? 0xFFF4EFF4 : 0xFFB5B0C0);

        // Primary action: Pause/Resume in active accent with dark on-accent text.
        rv.setViewVisibility(R.id.tassve_notif_btn_toggle, View.VISIBLE);
        rv.setInt(R.id.tassve_notif_btn_toggle_bg, "setColorFilter", accent);
        rv.setTextViewText(R.id.tassve_notif_btn_toggle_txt, s.running ? "Pause" : "Resume");
        rv.setTextColor(R.id.tassve_notif_btn_toggle_txt, accentOn);

        // Secondary actions: matching tonal #2B2933 pills with uniform crisp light text.
        rv.setInt(R.id.tassve_notif_btn_plus_bg, "setColorFilter", 0xFF2B2933);
        rv.setTextColor(R.id.tassve_notif_btn_plus_txt, 0xFFF4EFF4);
        rv.setInt(R.id.tassve_notif_btn_stop_bg, "setColorFilter", 0xFF2B2933);
        rv.setTextColor(R.id.tassve_notif_btn_stop_txt, 0xFFF4EFF4);

        rv.setOnClickPendingIntent(R.id.tassve_notif_btn_toggle, togglePi);
        rv.setOnClickPendingIntent(R.id.tassve_notif_btn_plus, plusPi);
        rv.setOnClickPendingIntent(R.id.tassve_notif_btn_stop, stopPi);

        Notification n = new Notification.Builder(ctx)
                .setSmallIcon(R.drawable.stat_notify_timer)
                .setContentTitle(s.running ? "Timer" : "Timer paused")
                .setContentText(formatDuration(Math.max(0L, s.currentDeltaMs())))
                .setOngoing(s.running)
                .setOnlyAlertOnce(true)
                .setPriority(Notification.PRIORITY_LOW)
                .setContentIntent(openPi)
                .setShowWhen(false)
                .build();
        n.contentView = rv;
        n.bigContentView = rv;
        nm.notify(NOTIF_ID, n);
    }

    static void cancelNotif(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_ID);
    }

    static String formatDuration(long ms) {
        boolean neg = ms < 0L;
        long abs = Math.abs(ms);
        long sec = neg ? (abs / 1000L) : ((abs + 999L) / 1000L);
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        String prefix = neg ? "-" : "";
        if (h > 0L) return String.format(Locale.US, "%s%d:%02d:%02d", prefix, h, m, s);
        return String.format(Locale.US, "%s%02d:%02d", prefix, m, s);
    }

    private static void saveRaw(Context ctx, boolean active, boolean running, boolean expired,
                                long totalMs, long remainMs, long endWallMs, String label) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(K_ACTIVE, active)
                .putBoolean(K_RUNNING, running)
                .putBoolean(K_EXPIRED, expired)
                .putLong(K_TOTAL_MS, totalMs)
                .putLong(K_REMAIN_MS, remainMs)
                .putLong(K_END_WALL_MS, endWallMs)
                .putString(K_LABEL, label)
                .commit();
    }

    private static void scheduleExpiry(Context ctx, long endWallMs) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = broadcastPi(ctx, ACTION_TIMER_EXPIRED, NOTIF_ID);
        if (am != null) {
            am.cancel(pi);
            am.setExact(AlarmManager.RTC_WAKEUP, endWallMs, pi);
        }
    }

    private static void cancelExpiry(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = broadcastPi(ctx, ACTION_TIMER_EXPIRED, NOTIF_ID);
        if (am != null) am.cancel(pi);
    }

    private static PendingIntent broadcastPi(Context ctx, String action, int req) {
        Intent i = new Intent(ctx, TimerReceiver.class);
        i.setAction(action);
        return PendingIntent.getBroadcast(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void notifyChanged(Context ctx) {
        ctx.sendBroadcast(new Intent(ACTION_TIMER_CHANGED));
    }
}
