package com.tassve.messages;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Compact M3 28dp rounded input dialog for TassVEMessages (API 19). */
final class M3Dialog {
    interface OnText { void onSubmit(String text); }

    private M3Dialog() {}

    static void showInput(Context ctx, String title, String hint, String positive,
                          int accent, int accentOn, float animScale, final OnText cb) {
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
        bg.setColor(0xFF211F26);
        bg.setCornerRadius(28f * ctx.getResources().getDisplayMetrics().density);
        bg.setStroke(1, 0x26FFFFFF);
        card.setBackground(bg);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(0xFFF4EFF4);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.8f);
        tvTitle.setPadding(4, 0, 4, 8);
        card.addView(tvTitle);

        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setHint(hint);
        et.setTextColor(0xFFF4EFF4);
        et.setHintTextColor(0xFF847F90);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        et.setPadding(10, 6, 10, 6);
        GradientDrawable eb = new GradientDrawable();
        eb.setColor(0xFF2B2832);
        eb.setCornerRadius(12f);
        eb.setStroke(1, 0xFF49454F);
        et.setBackground(eb);
        card.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30));

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.addView(pill(ctx, "Cancel", 0xFF2B2832, 0xFF383442, 0xFFF4EFF4, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(6));
        int press = Color.rgb(Math.round(Color.red(accent) * 0.84f),
                Math.round(Color.green(accent) * 0.84f), Math.round(Color.blue(accent) * 0.84f));
        btns.addView(pill(ctx, positive, accent, press, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (cb != null) cb.onSubmit(et.getText().toString().trim());
            }
        }), pillLp(0));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        blp.topMargin = 10;
        card.addView(btns, blp);

        FrameLayout wrap = new FrameLayout(ctx);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(10, 0, 10, 0);
        wrap.addView(card, wlp);
        d.setContentView(wrap);
        d.show();

        long dur = Math.round(180L * animScale);
        if (dur > 0L) {
            card.setScaleX(0.90f); card.setScaleY(0.90f); card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
    }

    private static LinearLayout.LayoutParams pillLp(int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = right;
        return lp;
    }

    private static TextView pill(Context ctx, String t, int n, int p, int ink, View.OnClickListener click) {
        TextView tv = new TextView(ctx);
        tv.setText(t); tv.setTextColor(ink);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        tv.setGravity(Gravity.CENTER);
        StateListDrawable s = new StateListDrawable();
        GradientDrawable gp = new GradientDrawable(); gp.setColor(p); gp.setCornerRadius(14f);
        GradientDrawable gn = new GradientDrawable(); gn.setColor(n); gn.setCornerRadius(14f);
        s.addState(new int[] { android.R.attr.state_pressed }, gp);
        s.addState(new int[] {}, gn);
        tv.setBackground(s);
        tv.setOnClickListener(click);
        return tv;
    }
}
