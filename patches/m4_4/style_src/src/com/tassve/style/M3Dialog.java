package com.tassve.style;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Compact M3 28dp rounded confirmation dialog + tactile press feedback (API 19). */
final class M3Dialog {
    static final int SURFACE = 0xFF211F26;
    static final int ROW_BG = 0xFF2B2832;
    static final int ROW_PRESSED = 0xFF383442;
    static final int OUTLINE = 0x26FFFFFF;
    static final int INK = 0xFFF4EFF4;
    static final int INK2 = 0xFFB5B0C0;

    interface OnConfirm { void onConfirm(); }

    private M3Dialog() {}

    static float dp(Context ctx, float d) {
        return d * ctx.getResources().getDisplayMetrics().density;
    }

    static void attachPressScale(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80L).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(140L)
                            .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                }
                return false;
            }
        });
    }

    static void showConfirm(Context ctx, String title, String message, String confirmLabel,
                            int accent, int accentOn, final OnConfirm cb) {
        final Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.62f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.CENTER;
            w.setAttributes(lp);
        }

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(12, 12, 12, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadius(dp(ctx, 28f));
        bg.setStroke(1, OUTLINE);
        card.setBackground(bg);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(INK);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.8f);
        tvTitle.setPadding(4, 0, 4, 5);
        card.addView(tvTitle);

        TextView tvMsg = new TextView(ctx);
        tvMsg.setText(message);
        tvMsg.setTextColor(INK2);
        tvMsg.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        tvMsg.setPadding(4, 0, 4, 10);
        card.addView(tvMsg);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.addView(makePill(ctx, "Cancel", false, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(6));
        btns.addView(makePill(ctx, confirmLabel, true, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (cb != null) cb.onConfirm();
            }
        }), pillLp(0));
        card.addView(btns, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));

        FrameLayout wrap = new FrameLayout(ctx);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(10, 0, 10, 0);
        wrap.addView(card, wlp);
        d.setContentView(wrap);
        d.show();

        card.setScaleX(0.90f);
        card.setScaleY(0.90f);
        card.setAlpha(0f);
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180L)
                .setInterpolator(new DecelerateInterpolator(1.8f)).start();
    }

    private static LinearLayout.LayoutParams pillLp(int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = right;
        return lp;
    }

    private static TextView makePill(Context ctx, String text, boolean filled,
                                     int accent, int accentOn, View.OnClickListener click) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(filled ? accentOn : INK);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        tv.setGravity(Gravity.CENTER);
        StateListDrawable sld = new StateListDrawable();
        int base = filled ? accent : ROW_BG;
        int press = filled ? mix(accent, 0xFF000000, 0.16f) : ROW_PRESSED;
        sld.addState(new int[] { android.R.attr.state_pressed }, round(press, 14f));
        sld.addState(new int[] {}, round(base, 14f));
        tv.setBackground(sld);
        attachPressScale(tv);
        tv.setOnClickListener(click);
        return tv;
    }

    private static GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }
}
