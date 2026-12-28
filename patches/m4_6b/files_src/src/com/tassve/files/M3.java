package com.tassve.files;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.provider.Settings;
import android.widget.ImageView;

final class M3 {
    static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    static final int WINDOW = 0xFF121116;
    static final int CARD = 0xFF1D1B24;
    static final int PILL = 0xFF2B2933;
    static final int OUTLINE = 0xFF3A3746;
    static final int INK = 0xFFF4EFF4;
    static final int INK2 = 0xFFB5B0C0;
    static final int HINT = 0xFF847F90;
    static final int ERROR = 0xFFFFB4AB;

    int accent = 0xFFD0BCFF;
    int accentOn = 0xFF381E72;

    void load(Context ctx, Intent extra) {
        ContentResolver cr = ctx.getContentResolver();
        String a = getStr(cr, "tassve_accent_color", "#D0BCFF");
        String o = getStr(cr, "tassve_accent_on_color", "#381E72");
        if (extra != null) {
            String ea = extra.getStringExtra("accent_color");
            String eo = extra.getStringExtra("accent_on_color");
            if (ea != null && ea.length() > 0) a = ea;
            if (eo != null && eo.length() > 0) o = eo;
        }
        accent = parse(a, 0xFFD0BCFF);
        accentOn = parse(o, 0xFF381E72);
    }

    int container() { return mix(CARD, accent, 0.24f); }

    static int statusBarPx(Context ctx) {
        int id = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? ctx.getResources().getDimensionPixelSize(id) : 18;
    }

    static GradientDrawable round(int color, float r, int stroke, int sw) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(r);
        if (sw > 0) d.setStroke(sw, stroke);
        return d;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    static StateListDrawable selector(int normal, int pressed, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, round(pressed, r, 0, 0));
        s.addState(new int[] {}, round(normal, r, 0, 0));
        return s;
    }

    static void tint(ImageView iv, int color) {
        iv.setColorFilter(color, PorterDuff.Mode.SRC_IN);
    }

    static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.trim().length() == 0) ? def : v.trim();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int parse(String hex, int def) {
        try { return Color.parseColor(hex.trim()); }
        catch (Throwable ignored) { return def; }
    }
}
