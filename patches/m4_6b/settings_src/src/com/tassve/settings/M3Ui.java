package com.tassve.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Authentic Google Pixel Material 3 (Android 15/16) UI primitives for 240x320 LDPI.
 * Grouped cards: #1D1B24 surface, 20dp (15px) outer corners, 4dp (3px) inner corners,
 * 2px gaps between rows exposing #121116 window background — zero harsh borders/dividers.
 */
final class M3Ui {
    static final int WINDOW = 0xFF121116;
    static final int CARD = 0xFF1D1B24;
    static final int CARD_PRESS = 0xFF2E2B39;
    static final int PILL = 0xFF2B2933;
    static final int TOPBAR_SCROLLED = 0xFF1A1822;
    static final int OUTLINE = 0xFF3A3746;
    static final int INK = 0xFFF4EFF4;
    static final int INK2 = 0xFFB5B0C0;
    static final int HINT = 0xFF847F90;
    static final int DANGER = 0xFFFFB4AB;

    static final float R_OUTER = 15f; // ~20dp on 120dpi
    static final float R_INNER = 3f;  // ~4dp on 120dpi
    static final int GAP_ROW = 2;     // ~2dp crisp tonal separation

    interface OnToggle { void onToggle(boolean checked, TextView subView, M3Switch sw); }

    private M3Ui() {}

    static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    static int statusBarPx(Context c) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? c.getResources().getDimensionPixelSize(id) : 18;
    }

    static GradientDrawable roundRect(int fill, float r) {
        return roundRect(fill, r, 0, 0);
    }

    static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
        return g;
    }

    static GradientDrawable roundRectCorners(int fill, float topR, float botR) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadii(new float[] { topR, topR, topR, topR, botR, botR, botR, botR });
        return g;
    }

    static StateListDrawable rowBg(int normal, int pressed, float topR, float botR) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, roundRectCorners(pressed, topR, botR));
        s.addState(new int[] {}, roundRectCorners(normal, topR, botR));
        return s;
    }

    static StateListDrawable pillBg(int normal, int pressed, float r) {
        return rowBg(normal, pressed, r, r);
    }

    static GradientDrawable oval(int col) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(col);
        return g;
    }

    static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    static int withAlpha(int col, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (col & 0x00FFFFFF);
    }

    /** Builder that stamps Android 15/16 grouped-card radii (20dp outer, 4dp inner, 2px gap). */
    static final class Group {
        private final Context mCtx;
        private final LinearLayout mBox;
        private int mCount = 0;

        Group(Context ctx) {
            mCtx = ctx;
            mBox = new LinearLayout(ctx);
            mBox.setOrientation(LinearLayout.VERTICAL);
        }

        Group add(View row) {
            if (row == null) return this;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (mCount > 0) lp.topMargin = GAP_ROW;
            mBox.addView(row, lp);
            mCount++;
            return this;
        }

        LinearLayout build() {
            int n = mBox.getChildCount();
            for (int i = 0; i < n; i++) {
                View ch = mBox.getChildAt(i);
                float topR = (i == 0) ? R_OUTER : R_INNER;
                float botR = (i == n - 1) ? R_OUTER : R_INNER;
                int bgNormal = CARD;
                int bgPress = CARD_PRESS;
                if (ch.isClickable()) {
                    ch.setBackground(rowBg(bgNormal, bgPress, topR, botR));
                } else {
                    ch.setBackground(roundRectCorners(bgNormal, topR, botR));
                }
            }
            return mBox;
        }

        boolean isEmpty() { return mCount == 0; }
    }

    static void addGroup(LinearLayout parent, Group g, int bottomMargin) {
        if (g == null || g.isEmpty()) return;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = bottomMargin;
        parent.addView(g.build(), lp);
    }

    static void addGroup(LinearLayout parent, Group g) {
        addGroup(parent, g, 10);
    }

    static void addSectionHeader(Context ctx, LinearLayout parent, String text, int accent, Typeface bold) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTypeface(bold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        tv.setTextColor(accent);
        tv.setPadding(6, 4, 6, 4);
        parent.addView(tv);
    }

    static View makeBadge(Context ctx, int iconRes, int badgeCol, int size, int iconSize) {
        FrameLayout badge = new FrameLayout(ctx);
        badge.setBackground(oval(mix(CARD, badgeCol, 0.25f)));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(badgeCol, PorterDuff.Mode.SRC_IN);
        badge.addView(iv, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        badge.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return badge;
    }

    static View makeCategoryRow(Context ctx, String title, String sub, int iconRes, int badgeCol,
                                Typeface bold, Typeface norm, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(10, 9, 10, 9);
        r.setClickable(true);
        M3Dialog.attachPressScale(r);
        r.setOnClickListener(click);

        r.addView(makeBadge(ctx, iconRes, badgeCol, 28, 14), new LinearLayout.LayoutParams(28, 28));

        LinearLayout tc = new LinearLayout(ctx);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setPadding(9, 0, 4, 0);
        TextView t1 = new TextView(ctx);
        t1.setText(title);
        t1.setTypeface(bold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
        t1.setTextColor(INK);
        t1.setSingleLine(true);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(t1);
        if (sub != null && sub.length() > 0) {
            TextView t2 = new TextView(ctx);
            t2.setText(sub);
            t2.setTypeface(norm);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.9f);
            t2.setTextColor(INK2);
            t2.setSingleLine(true);
            t2.setEllipsize(TextUtils.TruncateAt.END);
            tc.addView(t2);
        }
        r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView ch = new ImageView(ctx);
        ch.setImageResource(R.drawable.ic_chevron);
        ch.setColorFilter(HINT, PorterDuff.Mode.SRC_IN);
        r.addView(ch, new LinearLayout.LayoutParams(12, 12));
        return r;
    }

    static View makeRow(Context ctx, String title, String sub, int iconRes, int iconCol,
                        Typeface bold, Typeface norm, boolean showChevron, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(11, 9, 10, 9);
        if (click != null) {
            r.setClickable(true);
            M3Dialog.attachPressScale(r);
            r.setOnClickListener(click);
        }

        if (iconRes != 0) {
            ImageView iv = new ImageView(ctx);
            iv.setImageResource(iconRes);
            iv.setColorFilter(iconCol != 0 ? iconCol : INK2, PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(16, 16);
            ilp.rightMargin = 9;
            r.addView(iv, ilp);
        }

        LinearLayout tc = new LinearLayout(ctx);
        tc.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(ctx);
        t1.setText(title);
        t1.setTypeface(bold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        t1.setTextColor(INK);
        t1.setSingleLine(true);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(t1);
        TextView t2 = new TextView(ctx);
        t2.setText(sub != null ? sub : "");
        t2.setTypeface(norm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
        t2.setTextColor(INK2);
        t2.setMaxLines(2);
        t2.setEllipsize(TextUtils.TruncateAt.END);
        if (sub == null || sub.length() == 0) t2.setVisibility(View.GONE);
        tc.addView(t2);
        r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.setTag(t2);

        if (showChevron) {
            ImageView ch = new ImageView(ctx);
            ch.setImageResource(R.drawable.ic_chevron);
            ch.setColorFilter(HINT, PorterDuff.Mode.SRC_IN);
            r.addView(ch, new LinearLayout.LayoutParams(12, 12));
        }
        return r;
    }

    static View makeToggleRow(Context ctx, String title, String sub, boolean checked,
                              SettingsStore store, Typeface bold, Typeface norm,
                              final OnToggle cb) {
        return makeToggleRow(ctx, title, sub, 0, 0, checked, store, bold, norm, cb);
    }

    static View makeToggleRow(Context ctx, String title, String sub, int iconRes, int iconCol,
                              boolean checked, final SettingsStore store, Typeface bold, Typeface norm,
                              final OnToggle cb) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(11, 8, 10, 8);
        r.setClickable(true);
        M3Dialog.attachPressScale(r);

        if (iconRes != 0) {
            ImageView iv = new ImageView(ctx);
            iv.setImageResource(iconRes);
            iv.setColorFilter(iconCol != 0 ? iconCol : INK2, PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(16, 16);
            ilp.rightMargin = 9;
            r.addView(iv, ilp);
        }

        LinearLayout tc = new LinearLayout(ctx);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setPadding(0, 0, 6, 0);
        TextView t1 = new TextView(ctx);
        t1.setText(title);
        t1.setTypeface(bold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
        t1.setTextColor(INK);
        tc.addView(t1);
        final TextView t2 = new TextView(ctx);
        t2.setText(sub != null ? sub : "");
        t2.setTypeface(norm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.7f);
        t2.setTextColor(INK2);
        if (sub == null || sub.length() == 0) t2.setVisibility(View.GONE);
        tc.addView(t2);
        r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final M3Switch sw = new M3Switch(ctx, checked, store.accent, store.accentOn);
        sw.setAnimDuration(store.animMs(260L));
        r.addView(sw, new LinearLayout.LayoutParams(36, 21));
        r.setTag(sw);

        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setAnimDuration(store.animMs(260L));
                sw.setChecked(next, true);
                if (cb != null) cb.onToggle(next, t2, sw);
            }
        });
        return r;
    }

    static View makeInfoRow(Context ctx, String label, String value, Typeface bold, Typeface norm) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(12, 8, 12, 8);
        TextView t1 = new TextView(ctx);
        t1.setText(label);
        t1.setTypeface(bold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.0f);
        t1.setTextColor(INK);
        r.addView(t1);
        TextView t2 = new TextView(ctx);
        t2.setText(value);
        t2.setTypeface(norm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        t2.setTextColor(INK2);
        r.addView(t2);
        r.setTag(t2);
        return r;
    }

    static View makeCustomCard(Context ctx, int padH, int padV, float radius) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(padH, padV, padH, padV);
        c.setBackground(roundRect(CARD, radius));
        return c;
    }

    static TextView makePillBtn(Context ctx, String text, boolean primary, int accent, int accentOn,
                                Typeface bold, View.OnClickListener click) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTypeface(bold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        int bg = primary ? accent : PILL;
        int press = primary ? mix(accent, INK, 0.2f) : CARD_PRESS;
        tv.setBackground(pillBg(bg, press, 14f));
        tv.setTextColor(primary ? accentOn : INK);
        tv.setClickable(true);
        tv.setPadding(10, 0, 10, 0);
        M3Dialog.attachPressScale(tv);
        tv.setOnClickListener(click);
        return tv;
    }

    static TextView makeEmptyText(Context ctx, String text, Typeface norm) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTypeface(norm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        tv.setTextColor(HINT);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(14, 24, 14, 24);
        return tv;
    }

    static View makeHintBanner(Context ctx, String text, int iconRes, int accent, Typeface norm) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(10, 8, 10, 8);
        b.setBackground(roundRect(mix(WINDOW, accent, 0.12f), 13f));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(accent, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(14, 14);
        ilp.rightMargin = 8;
        b.addView(iv, ilp);
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTypeface(norm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.9f);
        tv.setTextColor(INK2);
        b.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    /** Compact live M3 preview card for Wallpaper & style sub-screen. */
    static final class StylePreviewView extends View {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private int mAccent, mAccentOn;
        private String mShape = "squircle";
        private boolean mThemed, mSearch;

        StylePreviewView(Context ctx, SettingsStore store) {
            super(ctx);
            update(store);
        }

        void update(SettingsStore s) {
            mAccent = s.accent;
            mAccentOn = s.accentOn;
            mShape = s.iconShape;
            mThemed = s.themedIcons;
            mSearch = s.showSearchBar;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            mR.set(0, 0, w, h);
            mP.setColor(CARD);
            c.drawRoundRect(mR, 15f, 15f, mP);

            // Subtle tonal wallpaper glow
            mP.setColor(withAlpha(mAccent, 36));
            c.drawCircle(w * 0.22f, h * 0.35f, h * 0.55f, mP);
            mP.setColor(withAlpha(mAccentOn, 64));
            c.drawCircle(w * 0.85f, h * 0.78f, h * 0.45f, mP);

            // Scalloped clock emblem on left
            float cx = 30f, cy = h * 0.5f, r = 18f;
            mP.setColor(mAccent);
            c.drawCircle(cx, cy, r, mP);
            mP.setColor(mAccentOn);
            c.drawLine(cx, cy, cx, cy - 8f, mP);
            c.drawLine(cx, cy, cx + 6f, cy + 2f, mP);
            mP.setColor(withAlpha(mAccentOn, 200));
            c.drawCircle(cx, cy, 2.2f, mP);

            // 4 sample app icons reflecting shape & themed toggle
            int[] cols = mThemed
                    ? new int[] { mAccent, mAccent, mAccent, mAccent }
                    : new int[] { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B };
            float ir = "circle".equals(mShape) ? 9f
                    : ("square".equals(mShape) ? 1.5f
                    : ("rounded_square".equals(mShape) ? 3.5f : 6f));
            float startX = 68f, gap = 28f, sz = 18f, iy = mSearch ? 12f : (h - sz) * 0.5f;
            for (int i = 0; i < 4; i++) {
                float x = startX + i * gap;
                mR.set(x, iy, x + sz, iy + sz);
                mP.setColor(mThemed ? withAlpha(mAccent, 60) : cols[i]);
                c.drawRoundRect(mR, ir, ir, mP);
                mP.setColor(mThemed ? mAccent : 0xFFFFFFFF);
                c.drawCircle(x + sz * 0.5f, iy + sz * 0.5f, 3.2f, mP);
            }

            // Optional home search pill
            if (mSearch) {
                mR.set(startX, h - 18f, w - 14f, h - 8f);
                mP.setColor(PILL);
                c.drawRoundRect(mR, 5f, 5f, mP);
                mP.setColor(mAccent);
                c.drawCircle(startX + 7f, h - 13f, 2.2f, mP);
            }
        }
    }
}
