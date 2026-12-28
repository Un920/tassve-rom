package com.tassve.files;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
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
import android.widget.ScrollView;
import android.widget.TextView;

/** Compact M3 28dp rounded dialogs & bottom sheets for TassVEFiles (API 19). */
final class M3Dialog {
    static final int SURFACE = 0xFF211F26;
    static final int ROW_BG = 0xFF2B2832;
    static final int ROW_PRESSED = 0xFF383442;
    static final int OUTLINE = 0x26FFFFFF;
    static final int INK = 0xFFF4EFF4;
    static final int INK2 = 0xFFB5B0C0;

    interface OnIndex { void onSelect(int index); }
    interface OnText { void onSubmit(String text); }
    interface OnConfirm { void onConfirm(); }

    private M3Dialog() {}

    private static float dp(Context ctx, float d) {
        return d * ctx.getResources().getDisplayMetrics().density;
    }

    static void showActions(Context ctx, String title, final String[] items, final OnIndex cb) {
        final Dialog d = base(ctx, true);
        LinearLayout card = card(ctx, true, title);
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean del = "Delete".equalsIgnoreCase(items[i]);
            TextView row = label(ctx, items[i], del ? 0xFFFFB4AB : INK, 11f, true);
            row.setPadding(10, 8, 10, 8);
            row.setBackground(sel(ROW_BG, ROW_PRESSED, 14f));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); if (cb != null) cb.onSelect(idx); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < items.length - 1) lp.bottomMargin = 4;
            list.addView(row, lp);
        }
        sv.addView(list);
        card.addView(sv);
        present(d, card, true);
    }

    static void showInput(Context ctx, String title, String initial, String hint, String positive,
                          int accent, int accentOn, final OnText cb) {
        final Dialog d = base(ctx, false);
        LinearLayout card = card(ctx, false, title);
        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setTextColor(INK);
        et.setHintTextColor(0xFF847F90);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        if (hint != null) et.setHint(hint);
        if (initial != null) { et.setText(initial); et.setSelection(initial.length()); }
        et.setPadding(10, 6, 10, 6);
        GradientDrawable eb = new GradientDrawable();
        eb.setColor(ROW_BG);
        eb.setCornerRadius(12f);
        eb.setStroke(1, 0xFF49454F);
        et.setBackground(eb);
        card.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30));

        LinearLayout btns = bar(ctx);
        btns.addView(pill(ctx, "Cancel", false, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(6));
        btns.addView(pill(ctx, positive, true, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (cb != null) cb.onSubmit(et.getText().toString().trim());
            }
        }), pillLp(0));
        card.addView(btns, barLp());
        present(d, card, false);
    }

    static void showConfirm(Context ctx, String title, String message, String positive,
                            int accent, int accentOn, final OnConfirm cb) {
        final Dialog d = base(ctx, false);
        LinearLayout card = card(ctx, false, title);
        TextView tv = label(ctx, message, INK2, 10.2f, false);
        tv.setSingleLine(false);
        tv.setPadding(4, 2, 4, 4);
        card.addView(tv);

        LinearLayout btns = bar(ctx);
        btns.addView(pill(ctx, "Cancel", false, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(6));
        btns.addView(pill(ctx, positive, true, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); if (cb != null) cb.onConfirm(); }
        }), pillLp(0));
        card.addView(btns, barLp());
        present(d, card, false);
    }

    static void showMessage(Context ctx, String title, String message, int accent, int accentOn) {
        final Dialog d = base(ctx, false);
        LinearLayout card = card(ctx, false, title);
        TextView tv = label(ctx, message, INK2, 10f, false);
        tv.setSingleLine(false);
        tv.setPadding(4, 2, 4, 4);
        card.addView(tv);

        LinearLayout btns = bar(ctx);
        btns.addView(pill(ctx, "OK", true, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(0));
        card.addView(btns, barLp());
        present(d, card, false);
    }

    private static Dialog base(Context ctx, boolean bottom) {
        Dialog d = new Dialog(ctx);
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
            lp.gravity = bottom ? Gravity.BOTTOM : Gravity.CENTER;
            w.setAttributes(lp);
        }
        return d;
    }

    private static LinearLayout card(Context ctx, boolean bottom, String title) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(12, bottom ? 8 : 12, 12, 12);
        float r = dp(ctx, 28f);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setStroke(1, OUTLINE);
        if (bottom) bg.setCornerRadii(new float[] { r, r, r, r, r * 0.45f, r * 0.45f, r * 0.45f, r * 0.45f });
        else bg.setCornerRadius(r);
        c.setBackground(bg);
        if (bottom) {
            View h = new View(ctx);
            GradientDrawable hd = new GradientDrawable();
            hd.setColor(0x66B5B0C0);
            hd.setCornerRadius(2f);
            h.setBackground(hd);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(28, 3);
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = 8;
            c.addView(h, hlp);
        }
        TextView tv = label(ctx, title, INK, 12.8f, true);
        tv.setPadding(4, 0, 4, 8);
        c.addView(tv);
        return c;
    }

    private static LinearLayout bar(Context ctx) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        return b;
    }
    private static LinearLayout.LayoutParams barLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        lp.topMargin = 10;
        return lp;
    }
    private static LinearLayout.LayoutParams pillLp(int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = right;
        return lp;
    }
    private static TextView pill(Context ctx, String text, boolean filled, int accent, int accentOn, View.OnClickListener click) {
        TextView tv = label(ctx, text, filled ? accentOn : INK, 10.2f, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(sel(filled ? accent : ROW_BG, filled ? mix(accent, 0xFF000000, 0.16f) : ROW_PRESSED, 14f));
        tv.setOnClickListener(click);
        return tv;
    }
    private static TextView label(Context ctx, String t, int col, float px, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(t); tv.setTextColor(col); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        tv.setSingleLine(true); tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }
    private static StateListDrawable sel(int n, int p, float r) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable gp = new GradientDrawable(); gp.setColor(p); gp.setCornerRadius(r);
        GradientDrawable gn = new GradientDrawable(); gn.setColor(n); gn.setCornerRadius(r);
        s.addState(new int[] { android.R.attr.state_pressed }, gp);
        s.addState(new int[] {}, gn);
        return s;
    }
    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }
    private static void present(Dialog d, LinearLayout card, boolean bottom) {
        FrameLayout wrap = new FrameLayout(card.getContext());
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(8, 0, 8, bottom ? 6 : 0);
        wrap.addView(card, wlp);
        d.setContentView(wrap);
        d.show();
        if (bottom) {
            card.setTranslationY(90f); card.setAlpha(0f);
            card.animate().translationY(0f).alpha(1f).setDuration(220L).setInterpolator(new DecelerateInterpolator(2f)).start();
        } else {
            card.setScaleX(0.90f); card.setScaleY(0.90f); card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180L).setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
    }
}
