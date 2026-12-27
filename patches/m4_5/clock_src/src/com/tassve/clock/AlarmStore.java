package com.tassve.clock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.text.format.DateFormat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight alarm persistence + AlarmManager scheduler + NEXT_ALARM_FORMATTED
 * updater so active alarms display live inside TassVELauncher's At a Glance widget.
 */
final class AlarmStore {
    static final String ACTION_FIRE_ALARM = "com.tassve.clock.ACTION_FIRE_ALARM";
    static final String ACTION_DISMISS_ALARM = "com.tassve.clock.ACTION_DISMISS_ALARM";
    static final String EXTRA_ALARM_ID = "alarm_id";
    static final String EXTRA_ALARM_LABEL = "alarm_label";

    private static final String PREFS = "tassve_alarms";
    private static final String KEY_LIST = "list";
    private static final String KEY_NEXT_ID = "next_id";

    static final class Alarm {
        int id;
        int hour;
        int minute;
        boolean enabled;
        boolean repeatDaily;
        String label;

        Alarm(int id, int hour, int minute, boolean enabled, boolean repeatDaily, String label) {
            this.id = id;
            this.hour = hour;
            this.minute = minute;
            this.enabled = enabled;
            this.repeatDaily = repeatDaily;
            this.label = label == null ? "Alarm" : label;
        }
    }

    static List<Alarm> loadAll(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_LIST, null);
        List<Alarm> out = new ArrayList<Alarm>();
        if (raw == null) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Alarm(
                        o.getInt("id"),
                        o.getInt("hour"),
                        o.getInt("minute"),
                        o.optBoolean("enabled", false),
                        o.optBoolean("repeat", true),
                        o.optString("label", "Alarm")));
            }
        } catch (Throwable ignored) {
        }
        sort(out);
        return out;
    }

    static void saveAll(Context ctx, List<Alarm> list) {
        sort(list);
        JSONArray arr = new JSONArray();
        for (Alarm a : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", a.id);
                o.put("hour", a.hour);
                o.put("minute", a.minute);
                o.put("enabled", a.enabled);
                o.put("repeat", a.repeatDaily);
                o.put("label", a.label);
                arr.put(o);
            } catch (Throwable ignored) {
            }
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LIST, arr.toString())
                .commit();
        rescheduleAll(ctx, list);
    }

    static int allocateId(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int id = sp.getInt(KEY_NEXT_ID, 1);
        sp.edit().putInt(KEY_NEXT_ID, id + 1).commit();
        return id;
    }

    static void delete(Context ctx, int id) {
        cancelAlarm(ctx, id);
        List<Alarm> list = loadAll(ctx);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id == id) list.remove(i);
        }
        saveAll(ctx, list);
    }

    static void handleFired(Context ctx, int id) {
        List<Alarm> list = loadAll(ctx);
        boolean changed = false;
        for (Alarm a : list) {
            if (a.id == id) {
                if (!a.repeatDaily) {
                    a.enabled = false;
                }
                changed = true;
                break;
            }
        }
        if (changed) {
            saveAll(ctx, list);
        } else {
            rescheduleAll(ctx, list);
        }
    }

    static void rescheduleAll(Context ctx) {
        rescheduleAll(ctx, loadAll(ctx));
    }

    private static void rescheduleAll(Context ctx, List<Alarm> list) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        long soonest = Long.MAX_VALUE;
        for (Alarm a : list) {
            cancelAlarm(ctx, a.id);
            if (a.enabled) {
                long trigger = nextTriggerMillis(a.hour, a.minute);
                PendingIntent pi = buildPending(ctx, a);
                if (am != null) {
                    am.setExact(AlarmManager.RTC_WAKEUP, trigger, pi);
                }
                if (trigger < soonest) soonest = trigger;
            }
        }
        updateSystemNextAlarm(ctx, soonest == Long.MAX_VALUE ? 0L : soonest);
    }

    static void cancelAlarm(Context ctx, int id) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ctx, AlarmReceiver.class);
        i.setAction(ACTION_FIRE_ALARM);
        i.putExtra(EXTRA_ALARM_ID, id);
        PendingIntent pi = PendingIntent.getBroadcast(
                ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_NO_CREATE);
        if (pi != null && am != null) {
            am.cancel(pi);
            pi.cancel();
        }
    }

    static long nextTriggerMillis(int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        if (cal.getTimeInMillis() <= System.currentTimeMillis() + 500L) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return cal.getTimeInMillis();
    }

    private static PendingIntent buildPending(Context ctx, Alarm a) {
        Intent i = new Intent(ctx, AlarmReceiver.class);
        i.setAction(ACTION_FIRE_ALARM);
        i.putExtra(EXTRA_ALARM_ID, a.id);
        i.putExtra(EXTRA_ALARM_LABEL, a.label);
        return PendingIntent.getBroadcast(ctx, a.id, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void updateSystemNextAlarm(Context ctx, long triggerMillis) {
        String formatted = "";
        if (triggerMillis > 0L) {
            boolean is24 = DateFormat.is24HourFormat(ctx);
            SimpleDateFormat fmt = new SimpleDateFormat(is24 ? "EEE HH:mm" : "EEE h:mm a", Locale.US);
            formatted = fmt.format(new Date(triggerMillis));
        }
        try {
            Settings.System.putString(ctx.getContentResolver(),
                    Settings.System.NEXT_ALARM_FORMATTED, formatted);
        } catch (Throwable ignored) {
        }
    }

    static String formatTime(Context ctx, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        boolean is24 = DateFormat.is24HourFormat(ctx);
        SimpleDateFormat fmt = new SimpleDateFormat(is24 ? "HH:mm" : "h:mm a", Locale.US);
        return fmt.format(c.getTime());
    }

    private static void sort(List<Alarm> list) {
        Collections.sort(list, new Comparator<Alarm>() {
            @Override
            public int compare(Alarm a, Alarm b) {
                int am = a.hour * 60 + a.minute;
                int bm = b.hour * 60 + b.minute;
                if (am != bm) return am - bm;
                return a.id - b.id;
            }
        });
    }
}
