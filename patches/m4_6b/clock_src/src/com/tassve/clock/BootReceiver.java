package com.tassve.clock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Restores scheduled alarms, running timer, and NEXT_ALARM_FORMATTED after reboot or clock change.
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        AlarmStore.rescheduleAll(context);
        TimerStore.rescheduleIfRunning(context);
    }
}
