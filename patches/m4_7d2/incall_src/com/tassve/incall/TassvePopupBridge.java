package com.tassve.incall;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;

import com.android.incallui.CallCommandClient;
import com.android.incallui.CallList;
import com.android.incallui.InCallPresenter;
import com.android.services.telephony.common.Call;

/**
 * Bridges SystemUI's Pixel Heads-Up Incoming Call Popup (TassveIncomingPopup)
 * to Dialer.apk's real KitKat telephony commands without launching full-screen
 * InCallActivity over the user's current app while the screen is ON & unlocked.
 */
public final class TassvePopupBridge {
    private static final String ACTION_SHOW = "com.tassve.ACTION_SHOW_INCOMING_POPUP";
    private static final String ACTION_ANSWER = "com.tassve.ACTION_CALL_ANSWER";
    private static final String ACTION_DECLINE = "com.tassve.ACTION_CALL_DECLINE";
    private static final String ACTION_OPEN = "com.tassve.ACTION_CALL_OPEN";
    private static boolean sReg = false;

    private TassvePopupBridge() {}

    public static void ensureRegistered(Context ctx) {
        if (sReg || ctx == null) return;
        sReg = true;
        try {
            Context app = ctx.getApplicationContext();
            IntentFilter f = new IntentFilter();
            f.addAction(ACTION_ANSWER);
            f.addAction(ACTION_DECLINE);
            f.addAction(ACTION_OPEN);
            app.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    String act = i.getAction();
                    try {
                        CallList cl = CallList.getInstance();
                        CallCommandClient cc = CallCommandClient.getInstance();
                        InCallPresenter icp = InCallPresenter.getInstance();
                        Call inc = cl != null ? cl.getIncomingCall() : null;
                        if (ACTION_ANSWER.equals(act)) {
                            if (inc != null && cc != null) cc.answerCall(inc.getCallId());
                            launchInCall(c);
                        } else if (ACTION_DECLINE.equals(act)) {
                            if (inc != null && cc != null) cc.rejectCall(inc, false, null);
                        } else if (ACTION_OPEN.equals(act)) {
                            launchInCall(c);
                        }
                    } catch (Throwable ignored) {}
                }
            }, f);
        } catch (Throwable ignored) { sReg = false; }
    }

    private static void launchInCall(Context c) {
        try {
            InCallPresenter icp = InCallPresenter.getInstance();
            if (icp != null) icp.bringToForeground(false);
        } catch (Throwable ignored) {}
        try {
            Intent open = new Intent(Intent.ACTION_MAIN);
            open.setClassName("com.android.dialer", "com.android.incallui.InCallActivity");
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            c.startActivity(open);
        } catch (Throwable ignored) {}
    }

    /**
     * Returns true when we should show the Pixel Heads-Up Popup over the current app
     * instead of firing KitKat's full-screen incoming call hijack intent.
     */
    public static boolean handleFullScreenIntent(Context ctx, Call call) {
        ensureRegistered(ctx);
        if (ctx == null || call == null) return false;
        int st = call.getState();
        // Call.State.CALL_WAITING == 3, Call.State.INCOMING == 4 on KitKat AOSP
        if (st != 3 && st != 4) return false;
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            if (pm == null || !pm.isScreenOn()) return false;
            if (km != null && km.inKeyguardRestrictedInputMode()) return false;
            Intent pop = new Intent(ACTION_SHOW);
            pop.putExtra("number", call.getNumber() != null ? call.getNumber() : "");
            ctx.sendBroadcast(pop);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
