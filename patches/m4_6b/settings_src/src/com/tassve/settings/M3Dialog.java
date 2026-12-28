package com.tassve.settings;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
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
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Zero-dependency Material 3 28dp rounded dialogs & bottom sheets (API 19).
 * Surface #211F26, zero Holo divider bars, crisp radio/checkbox rows,
 * M3 pill buttons, and smooth scale+fade / slide-up entrance.
 */
final class M3Dialog {
    static final int SURFACE = 0xFF211F26;
    static final int ROW_BG = 0xFF2B2832;
    static final int ROW_PRESSED = 0xFF383442;
    static final int OUTLINE = 0x26FFFFFF;
    static final int INK = 0xFFF4EFF4;
    static final int INK2 = 0xFFB5B0C0;
    static final int MUTED = 0xFF847F90;

    interface OnIndex { void onSelect(int index); }
    interface OnMultiSave { void onSave(boolean[] checked); }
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
                    view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80L).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(140L)
                            .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                }
                return false;
            }
        });
    }

    static void showActionsSheet(Context ctx, String title, final String[] items,
                                 int accent, final OnIndex cb) {
        final Dialog d = createBaseDialog(ctx, true);
        final LinearLayout card = buildCard(ctx, true, title, accent);
        LinearLayout list = makeScrollList(ctx, card);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean destructive = "Delete".equalsIgnoreCase(items[i]) || "Uninstall".equalsIgnoreCase(items[i]);
            LinearLayout row = makeItemRow(ctx);
            TextView tv = makeLabel(ctx, items[i], destructive ? 0xFFFFB4AB : INK, 11f, true);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            attachPressScale(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (cb != null) cb.onSelect(idx);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < items.length - 1) lp.bottomMargin = 4;
            list.addView(row, lp);
        }
        present(d, card, true);
    }

    static void showSingleChoice(Context ctx, String title, final String[] items,
                                 int selectedIndex, final int accent, final OnIndex cb) {
        final Dialog d = createBaseDialog(ctx, true);
        final LinearLayout card = buildCard(ctx, true, title, accent);
        LinearLayout list = makeScrollList(ctx, card);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final boolean sel = (i == selectedIndex);
            LinearLayout row = makeItemRow(ctx);
            RadioDot dot = new RadioDot(ctx, sel, accent);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(16, 16);
            dlp.rightMargin = 9;
            row.addView(dot, dlp);
            TextView tv = makeLabel(ctx, items[i], sel ? accent : INK, 11f, sel);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            attachPressScale(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (cb != null) cb.onSelect(idx);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < items.length - 1) lp.bottomMargin = 4;
            list.addView(row, lp);
        }
        LinearLayout btns = makeButtonBar(ctx);
        btns.addView(makePillButton(ctx, "Cancel", false, accent, 0xFF000000, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(0));
        card.addView(btns, barLp());
        present(d, card, true);
    }

    static void showMultiChoice(Context ctx, String title, final String[] items,
                                boolean[] initial, final int accent, final int accentOn,
                                final OnMultiSave cb) {
        final boolean[] state = new boolean[initial.length];
        System.arraycopy(initial, 0, state, 0, initial.length);
        final Dialog d = createBaseDialog(ctx, true);
        final LinearLayout card = buildCard(ctx, true, title, accent);
        LinearLayout list = makeScrollList(ctx, card);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout row = makeItemRow(ctx);
            final CheckBoxDot box = new CheckBoxDot(ctx, state[i], accent, accentOn);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(16, 16);
            blp.rightMargin = 9;
            row.addView(box, blp);
            final TextView tv = makeLabel(ctx, items[i], INK, 11f, state[i]);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            attachPressScale(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    state[idx] = !state[idx];
                    box.setChecked(state[idx]);
                    tv.setTypeface(Typeface.create(state[idx] ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < items.length - 1) lp.bottomMargin = 4;
            list.addView(row, lp);
        }
        LinearLayout btns = makeButtonBar(ctx);
        btns.addView(makePillButton(ctx, "Cancel", false, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(6));
        btns.addView(makePillButton(ctx, "Save", true, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (cb != null) cb.onSave(state);
            }
        }), pillLp(0));
        card.addView(btns, barLp());
        present(d, card, true);
    }

    static void showConfirm(Context ctx, String title, String message, String confirmLabel,
                            int accent, int accentOn, final OnConfirm cb) {
        final Dialog d = createBaseDialog(ctx, false);
        final LinearLayout card = buildCard(ctx, false, title, accent);
        if (message != null && message.length() > 0) {
            TextView msg = makeLabel(ctx, message, INK2, 10.2f, false);
            msg.setSingleLine(false);
            msg.setPadding(4, 2, 4, 8);
            card.addView(msg);
        }
        LinearLayout btns = makeButtonBar(ctx);
        btns.addView(makePillButton(ctx, "Cancel", false, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }), pillLp(6));
        btns.addView(makePillButton(ctx, confirmLabel, true, accent, accentOn, new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (cb != null) cb.onConfirm();
            }
        }), pillLp(0));
        card.addView(btns, barLp());
        present(d, card, false);
    }

    private static Dialog createBaseDialog(Context ctx, boolean bottom) {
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

    private static LinearLayout buildCard(Context ctx, boolean bottom, String title, int accent) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(12, bottom ? 8 : 12, 12, 12);
        float r = dp(ctx, 28f);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setStroke(1, OUTLINE);
        if (bottom) bg.setCornerRadii(new float[] { r, r, r, r, r * 0.45f, r * 0.45f, r * 0.45f, r * 0.45f });
        else bg.setCornerRadius(r);
        card.setBackground(bg);

        if (bottom) {
            View handle = new View(ctx);
            GradientDrawable hd = new GradientDrawable();
            hd.setColor(0x66B5B0C0);
            hd.setCornerRadius(2f);
            handle.setBackground(hd);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(28, 3);
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = 8;
            card.addView(handle, hlp);
        }

        if (title != null && title.length() > 0) {
            TextView tv = makeLabel(ctx, title, INK, 13f, true);
            tv.setPadding(4, 0, 4, 8);
            card.addView(tv);
        }
        return card;
    }

    private static LinearLayout makeScrollList(Context ctx, LinearLayout card) {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.addView(sv, lp);
        return list;
    }

    private static LinearLayout makeItemRow(Context ctx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(10, 8, 10, 8);
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[] { android.R.attr.state_pressed }, round(ROW_PRESSED, 14f));
        sld.addState(new int[] {}, round(ROW_BG, 14f));
        row.setBackground(sld);
        return row;
    }

    private static LinearLayout makeButtonBar(Context ctx) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        return b;
    }

    private static LinearLayout.LayoutParams barLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 28);
        lp.topMargin = 10;
        return lp;
    }

    private static LinearLayout.LayoutParams pillLp(int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private static TextView makePillButton(Context ctx, String label, boolean filled,
                                           int accent, int accentOn, View.OnClickListener click) {
        TextView tv = makeLabel(ctx, label, filled ? accentOn : INK, 10.2f, true);
        tv.setGravity(Gravity.CENTER);
        int base = filled ? accent : ROW_BG;
        int press = filled ? mix(accent, 0xFF000000, 0.16f) : ROW_PRESSED;
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[] { android.R.attr.state_pressed }, round(press, 14f));
        sld.addState(new int[] {}, round(base, 14f));
        tv.setBackground(sld);
        attachPressScale(tv);
        tv.setOnClickListener(click);
        return tv;
    }

    private static TextView makeLabel(Context ctx, String text, int color, float px, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }

    private static void present(Dialog d, final LinearLayout card, boolean bottom) {
        FrameLayout wrap = new FrameLayout(card.getContext());
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(8, 0, 8, bottom ? 6 : 0);
        wrap.addView(card, wlp);
        d.setContentView(wrap);
        d.show();
        if (bottom) {
            card.setTranslationY(90f);
            card.setAlpha(0f);
            card.animate().translationY(0f).alpha(1f).setDuration(220L)
                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        } else {
            card.setScaleX(0.90f);
            card.setScaleY(0.90f);
            card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180L)
                    .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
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

    private static final class RadioDot extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean mSelected;
        private final int mAccent;
        RadioDot(Context ctx, boolean selected, int accent) {
            super(ctx);
            mSelected = selected;
            mAccent = accent;
        }
        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() * 0.5f, cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy) - 1.5f;
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.5f);
            mPaint.setColor(mSelected ? mAccent : MUTED);
            c.drawCircle(cx, cy, r, mPaint);
            if (mSelected) {
                mPaint.setStyle(Paint.Style.FILL);
                mPaint.setColor(mAccent);
                c.drawCircle(cx, cy, r * 0.52f, mPaint);
            }
        }
    }

    private static final class CheckBoxDot extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();
        private final android.graphics.RectF mRect = new android.graphics.RectF();
        private boolean mChecked;
        private final int mAccent, mAccentOn;
        CheckBoxDot(Context ctx, boolean checked, int accent, int accentOn) {
            super(ctx);
            mChecked = checked;
            mAccent = accent;
            mAccentOn = accentOn;
        }
        void setChecked(boolean checked) {
            mChecked = checked;
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (mChecked) {
                mPaint.setStyle(Paint.Style.FILL);
                mPaint.setColor(mAccent);
                mRect.set(1f, 1f, w - 1f, h - 1f);
                c.drawRoundRect(mRect, 3.5f, 3.5f, mPaint);
                mPath.reset();
                mPath.moveTo(w * 0.25f, h * 0.52f);
                mPath.lineTo(w * 0.43f, h * 0.72f);
                mPath.lineTo(w * 0.76f, h * 0.30f);
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(1.6f);
                mPaint.setStrokeCap(Paint.Cap.ROUND);
                mPaint.setStrokeJoin(Paint.Join.ROUND);
                mPaint.setColor(mAccentOn);
                c.drawPath(mPath, mPaint);
            } else {
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(1.4f);
                mPaint.setColor(MUTED);
                mRect.set(1.5f, 1.5f, w - 1.5f, h - 1.5f);
                c.drawRoundRect(mRect, 3.5f, 3.5f, mPaint);
            }
        }
    }
}
