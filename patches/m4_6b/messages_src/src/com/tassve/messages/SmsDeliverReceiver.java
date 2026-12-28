package com.tassve.messages;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.telephony.SmsMessage;

/** KitKat default-SMS SMS_DELIVER receiver — persists incoming SMS to content://sms/inbox. */
public final class SmsDeliverReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        Bundle b = intent.getExtras();
        if (b == null) return;
        Object[] pdus = (Object[]) b.get("pdus");
        if (pdus == null) return;
        String format = b.getString("format");
        for (Object pdu : pdus) {
            try {
                SmsMessage msg = SmsMessage.createFromPdu((byte[]) pdu);
                ContentValues cv = new ContentValues();
                cv.put("address", msg.getOriginatingAddress());
                cv.put("body", msg.getMessageBody());
                cv.put("date", msg.getTimestampMillis());
                cv.put("read", 0);
                cv.put("type", 1);
                ctx.getContentResolver().insert(Uri.parse("content://sms/inbox"), cv);
            } catch (Throwable ignored) {}
        }
    }
}
