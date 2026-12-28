package com.tassve.messages;

import android.app.IntentService;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.telephony.SmsManager;

/** KitKat default-SMS RESPOND_VIA_MESSAGE quick-reply service. */
public final class HeadlessSmsSendService extends IntentService {
    public HeadlessSmsSendService() { super("HeadlessSmsSendService"); }

    @Override protected void onHandleIntent(Intent intent) {
        if (intent == null || intent.getData() == null) return;
        String addr = intent.getData().getSchemeSpecificPart();
        String body = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (addr == null || body == null || body.length() == 0) return;
        try {
            SmsManager.getDefault().sendTextMessage(addr, null, body, null, null);
            ContentValues cv = new ContentValues();
            cv.put("address", addr);
            cv.put("body", body);
            cv.put("date", System.currentTimeMillis());
            cv.put("read", 1);
            cv.put("type", 2);
            getContentResolver().insert(Uri.parse("content://sms/sent"), cv);
        } catch (Throwable ignored) {}
    }
}
