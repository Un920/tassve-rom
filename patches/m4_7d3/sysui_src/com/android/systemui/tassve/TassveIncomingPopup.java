package com.android.systemui.tassve;

import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pixel Material 3 Heads-Up Incoming Call Popup Notification (API 19 SystemUI overlay).
 * Slides down above any foreground app when a call rings while screen is ON & unlocked:
 *  - Circular tonal monogram avatar with pulsing ambient halo
 *  - Caller name (PhoneLookup) / formatted number + "Incoming call" accent subtitle
 *  - Red Decline pill (#D93025) & Green Answer pill (#1E8E3E)
 *  - Tap card body to expand full-screen InCallActivity; swipe UP to dismiss banner
 */
final class TassveIncomingPopup {
    static final String ACTION_SHOW_POPUP = "com.tassve.ACTION_SHOW_INCOMING_POPUP";
    static final String ACTION_CALL_ANSWER = "com.tassve.ACTION_CALL_ANSWER";
    static final String ACTION_CALL_DECLINE = "com.tassve.ACTION_CALL_DECLINE";
    static final String ACTION_CALL_OPEN = "com.tassve.ACTION_CALL_OPEN";

    private static final int CARD_BG = 0xFF211F28;
    private static final int CARD_STROKE = 0xFF3A3746;
    private static final int DECLINE_RED = 0xFFD93025;
    private static final int ANSWER_GREEN = 0xFF1E8E3E;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int[] AVATAR_PAL = { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B, 0xFFF2B8D4, 0xFFD0BCFF };

    private static boolean sInit = false;
    private static Context sCtx;
    private static WindowManager sWm;
    private static FrameLayout sRoot;
    private static View sCard;
    private static ValueAnimator sPulse;
    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static boolean sShowing = false;
    private static String sLastNumber = "";

    private TassveIncomingPopup() {}

    static void init(final Context ctx) {
        if (sInit || ctx == null) return;
        sInit = true;
        sCtx = ctx.getApplicationContext();
        sWm = (WindowManager) sCtx.getSystemService(Context.WINDOW_SERVICE);
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(ACTION_SHOW_POPUP);
            f.addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
            sCtx.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    String act = i.getAction();
                    if (ACTION_SHOW_POPUP.equals(act)) {
                        String num = i.getStringExtra("number");
                        showIfAllowed(num);
                    } else if (TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(act)) {
                        String st = i.getStringExtra(TelephonyManager.EXTRA_STATE);
                        if (TelephonyManager.EXTRA_STATE_RINGING.equals(st)) {
                            String num = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
                            showIfAllowed(num);
                        } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(st)
                                || TelephonyManager.EXTRA_STATE_IDLE.equals(st)) {
                            dismiss();
                        }
                    }
                }
            }, f);
        } catch (Throwable ignored) {}
    }

    private static void showIfAllowed(final String rawNum) {
        sMain.post(new Runnable() {
            @Override public void run() {
                if (sCtx == null || sWm == null) return;
                PowerManager pm = (PowerManager) sCtx.getSystemService(Context.POWER_SERVICE);
                KeyguardManager km = (KeyguardManager) sCtx.getSystemService(Context.KEYGUARD_SERVICE);
                if (pm == null || !pm.isScreenOn()) return;
                if (km != null && km.inKeyguardRestrictedInputMode()) return;

                String num = rawNum != null ? rawNum.trim() : "";
                if (sShowing && num.equals(sLastNumber)) return;
                sLastNumber = num;
                showInternal(num);
            }
        });
    }

    private static void showInternal(String num) {
        removeImmediate();
        final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        final Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);
        final int accent = readAccent();
        final float animScale = readAnimScale();

        String name = lookupName(num);
        String titleStr = (name != null && name.length() > 0) ? name : (num.length() > 0 ? num : "Unknown caller");
        String subStr = (name != null && name.length() > 0 && num.length() > 0)
                ? ("Incoming \u00b7 " + num) : "Incoming call";

        sRoot = new FrameLayout(sCtx);
        sRoot.setPadding(8, statusBarPx() + 4, 8, 8);

        final LinearLayout card = new LinearLayout(sCtx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD_BG);
        bg.setCornerRadius(16f);
        bg.setStroke(1, CARD_STROKE);
        card.setBackground(bg);
        card.setPadding(10, 9, 10, 9);
        card.setClipChildren(false);

        // Top identity row
        LinearLayout top = new LinearLayout(sCtx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setClipChildren(false);

        FrameLayout avWrap = new FrameLayout(sCtx);
        avWrap.setClipChildren(false);
        final View halo = new View(sCtx);
        GradientDrawable hg = new GradientDrawable();
        hg.setShape(GradientDrawable.OVAL);
        hg.setColor(Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)));
        halo.setBackground(hg);
        avWrap.addView(halo, new FrameLayout.LayoutParams(34, 34, Gravity.CENTER));

        int avCol = AVATAR_PAL[Math.abs(titleStr.hashCode()) % AVATAR_PAL.length];
        FrameLayout av = new FrameLayout(sCtx);
        GradientDrawable ag = new GradientDrawable();
        ag.setShape(GradientDrawable.OVAL);
        ag.setColor(mix(CARD_BG, avCol, 0.30f));
        av.setBackground(ag);
        TextView init = new TextView(sCtx);
        init.setText(titleStr.length() > 0 ? titleStr.substring(0, 1).toUpperCase() : "#");
        init.setTypeface(bold);
        init.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        init.setTextColor(avCol);
        av.addView(init, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        avWrap.addView(av, new FrameLayout.LayoutParams(26, 26, Gravity.CENTER));
        top.addView(avWrap, new LinearLayout.LayoutParams(40, 40));

        LinearLayout tc = new LinearLayout(sCtx);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setPadding(8, 0, 4, 0);
        TextView nameTv = new TextView(sCtx);
        nameTv.setText(titleStr);
        nameTv.setTypeface(bold);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f);
        nameTv.setTextColor(INK);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(nameTv);

        TextView subTv = new TextView(sCtx);
        subTv.setText(subStr);
        subTv.setTypeface(norm);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f);
        subTv.setTextColor(accent);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(subTv);
        top.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);

        // Action pills row: Decline (#D93025) | Answer (#1E8E3E)
        LinearLayout actions = new LinearLayout(sCtx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 28);
        alp.topMargin = 8;

        LinearLayout decline = makeActionPill("Decline", DECLINE_RED, false, bold);
        decline.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sCtx.sendBroadcast(new Intent(ACTION_CALL_DECLINE));
                dismiss();
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        dlp.rightMargin = 5;
        actions.addView(decline, dlp);

        LinearLayout answer = makeActionPill("Answer", ANSWER_GREEN, true, bold);
        answer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sCtx.sendBroadcast(new Intent(ACTION_CALL_ANSWER));
                dismiss();
            }
        });
        LinearLayout.LayoutParams anlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        anlp.leftMargin = 5;
        actions.addView(answer, anlp);
        card.addView(actions, alp);

        // Tap card body to expand full-screen InCallActivity; swipe UP to dismiss banner
        card.setOnTouchListener(new View.OnTouchListener() {
            float downY = 0f;
            boolean moved = false;
            @Override public boolean onTouch(View v, MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    downY = ev.getRawY();
                    moved = false;
                    return true;
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dy = ev.getRawY() - downY;
                    if (dy < -6f) {
                        moved = true;
                        card.setTranslationY(dy);
                    }
                    return true;
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dy = ev.getRawY() - downY;
                    if (dy < -28f) {
                        dismiss();
                    } else if (!moved && a == MotionEvent.ACTION_UP) {
                        sCtx.sendBroadcast(new Intent(ACTION_CALL_OPEN));
                        dismiss();
                    } else {
                        card.animate().translationY(0f).setDuration(140L).start();
                    }
                    return true;
                }
                return false;
            }
        });

        sRoot.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sCard = card;

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.FILL_HORIZONTAL;

        try {
            sWm.addView(sRoot, lp);
            sShowing = true;
        } catch (Throwable ignored) {
            sShowing = false;
            return;
        }

        // Slide-down + fade M3 entrance animation
        long dur = Math.round(230L * animScale);
        if (dur > 0L) {
            card.setTranslationY(-100f);
            card.setAlpha(0f);
            card.animate().translationY(0f).alpha(1f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
            sPulse = ValueAnimator.ofFloat(0.92f, 1.12f);
            sPulse.setDuration(900L);
            sPulse.setRepeatCount(ValueAnimator.INFINITE);
            sPulse.setRepeatMode(ValueAnimator.REVERSE);
            sPulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    float s = (Float) va.getAnimatedValue();
                    halo.setScaleX(s);
                    halo.setScaleY(s);
                }
            });
            sPulse.start();
        }
    }

    static void dismiss() {
        sMain.post(new Runnable() {
            @Override public void run() {
                if (!sShowing || sRoot == null) return;
                if (sPulse != null) { sPulse.cancel(); sPulse = null; }
                final View root = sRoot;
                final View card = sCard;
                sShowing = false;
                sRoot = null;
                sCard = null;
                sLastNumber = "";
                long dur = Math.round(160L * readAnimScale());
                if (dur > 0L && card != null) {
                    card.animate().translationY(-100f).alpha(0f).setDuration(dur)
                            .setInterpolator(new AccelerateInterpolator(1.6f))
                            .withEndAction(new Runnable() {
                                @Override public void run() {
                                    try { sWm.removeView(root); } catch (Throwable ignored) {}
                                }
                            }).start();
                } else {
                    try { sWm.removeView(root); } catch (Throwable ignored) {}
                }
            }
        });
    }

    private static void removeImmediate() {
        if (sPulse != null) { sPulse.cancel(); sPulse = null; }
        if (sRoot != null && sWm != null) {
            try { sWm.removeView(sRoot); } catch (Throwable ignored) {}
        }
        sRoot = null;
        sCard = null;
        sShowing = false;
    }

    private static LinearLayout makeActionPill(String lbl, int col, boolean answer, Typeface bold) {
        LinearLayout pill = new LinearLayout(sCtx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(col);
        g.setCornerRadius(14f);
        pill.setBackground(g);
        pill.addView(new MiniPhoneGlyph(sCtx, answer), new LinearLayout.LayoutParams(13, 13));
        TextView tv = new TextView(sCtx);
        tv.setText("  " + lbl);
        tv.setTypeface(bold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        tv.setTextColor(0xFFFFFFFF);
        pill.addView(tv);
        return pill;
    }

    private static final class MiniPhoneGlyph extends View {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path mPath = new android.graphics.Path();
        private final boolean mAnswer;
        MiniPhoneGlyph(Context c, boolean answer) {
            super(c);
            mAnswer = answer;
            mP.setColor(0xFFFFFFFF);
            mP.setStyle(Paint.Style.FILL);
        }
        @Override protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight()) / 24f;
            cv.save();
            cv.scale(s, s);
            mPath.reset();
            if (mAnswer) {
                // Solid Material handset (answer)
                mPath.moveTo(6.6f, 10.8f);
                mPath.cubicTo(8.0f, 13.6f, 10.4f, 15.9f, 13.2f, 17.4f);
                mPath.lineTo(15.4f, 15.2f);
                mPath.cubicTo(15.7f, 14.9f, 16.1f, 14.8f, 16.4f, 14.9f);
                mPath.cubicTo(17.5f, 15.3f, 18.7f, 15.5f, 20.0f, 15.5f);
                mPath.cubicTo(20.6f, 15.5f, 21.0f, 15.9f, 21.0f, 16.5f);
                mPath.lineTo(21.0f, 20.0f);
                mPath.cubicTo(21.0f, 20.6f, 20.6f, 21.0f, 20.0f, 21.0f);
                mPath.cubicTo(10.6f, 21.0f, 3.0f, 13.4f, 3.0f, 4.0f);
                mPath.cubicTo(3.0f, 3.4f, 3.4f, 3.0f, 4.0f, 3.0f);
                mPath.lineTo(7.5f, 3.0f);
                mPath.cubicTo(8.1f, 3.0f, 8.5f, 3.4f, 8.5f, 4.0f);
                mPath.cubicTo(8.5f, 5.2f, 8.7f, 6.5f, 9.1f, 7.6f);
                mPath.cubicTo(9.2f, 7.9f, 9.1f, 8.3f, 8.8f, 8.6f);
                mPath.close();
            } else {
                // Solid Material hangup handset (decline)
                mPath.moveTo(12.0f, 9.0f);
                mPath.cubicTo(9.0f, 9.0f, 6.2f, 9.6f, 3.7f, 10.6f);
                mPath.cubicTo(2.9f, 10.9f, 2.4f, 11.6f, 2.4f, 12.4f);
                mPath.lineTo(2.4f, 14.8f);
                mPath.cubicTo(2.4f, 15.7f, 3.2f, 16.4f, 4.1f, 16.4f);
                mPath.cubicTo(4.4f, 16.4f, 4.6f, 16.3f, 4.9f, 16.2f);
                mPath.lineTo(7.4f, 15.0f);
                mPath.cubicTo(8.0f, 14.7f, 8.3f, 14.1f, 8.3f, 13.5f);
                mPath.lineTo(8.3f, 12.3f);
                mPath.cubicTo(9.5f, 12.0f, 10.7f, 11.8f, 12.0f, 11.8f);
                mPath.cubicTo(13.3f, 11.8f, 14.5f, 12.0f, 15.7f, 12.3f);
                mPath.lineTo(15.7f, 13.5f);
                mPath.cubicTo(15.7f, 14.1f, 16.0f, 14.7f, 16.6f, 15.0f);
                mPath.lineTo(19.1f, 16.2f);
                mPath.cubicTo(19.4f, 16.3f, 19.6f, 16.4f, 19.9f, 16.4f);
                mPath.cubicTo(20.8f, 16.4f, 21.6f, 15.7f, 21.6f, 14.8f);
                mPath.lineTo(21.6f, 12.4f);
                mPath.cubicTo(21.6f, 11.6f, 21.1f, 10.9f, 20.3f, 10.6f);
                mPath.cubicTo(17.8f, 9.6f, 15.0f, 9.0f, 12.0f, 9.0f);
                mPath.close();
            }
            cv.drawPath(mPath, mP);
            cv.restore();
        }
    }

    private static String lookupName(String num) {
        if (num == null || num.length() == 0) return "";
        Cursor c = null;
        try {
            Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num));
            c = sCtx.getContentResolver().query(u, new String[] { ContactsContract.PhoneLookup.DISPLAY_NAME }, null, null, null);
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null) return n.trim();
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return "";
    }

    private static int readAccent() {
        try {
            String a = Settings.System.getString(sCtx.getContentResolver(), "tassve_accent_color");
            if (a != null && a.trim().length() > 0) return Color.parseColor(a.trim());
        } catch (Throwable ignored) {}
        return 0xFFD0BCFF;
    }

    private static float readAnimScale() {
        try { return Math.max(0f, Math.min(2f, Settings.Global.getFloat(sCtx.getContentResolver(), "animator_duration_scale"))); }
        catch (Throwable ignored) { return 0.5f; }
    }

    private static int statusBarPx() {
        int id = sCtx.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? sCtx.getResources().getDimensionPixelSize(id) : 18;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }
}
