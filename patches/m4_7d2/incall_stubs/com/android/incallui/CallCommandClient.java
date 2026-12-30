package com.android.incallui;

import com.android.services.telephony.common.Call;

/** Updated compile-time stub matching Dialer.apk's CallCommandClient (excluded from DEX). */
public final class CallCommandClient {
    public static CallCommandClient getInstance() { return null; }
    public void setAudioMode(int mode) {}
    public void answerCall(int callId) {}
    public void rejectCall(Call call, boolean rejectWithMessage, String message) {}
}
