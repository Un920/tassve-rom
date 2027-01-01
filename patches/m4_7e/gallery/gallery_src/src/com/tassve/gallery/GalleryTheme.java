package com.tassve.gallery;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Shared Mini Pixel Material 3 theme tokens, live Settings.System accent sync,
 * animation scale reader, and zero-Holo pure-Canvas widgets (240x320 LDPI).
 */
final class GalleryTheme {
    static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";

    static final int WINDOW = 0xFF121116;
    static final int VIEWER_BLACK = 0xFF000000;
    static final int CARD = 0xFF1D1B24;
    static final int PILL = 0xFF2B2933;
    static final int OUTLINE = 0xFF3A3746;
    static final int DIALOG_BG = 0xFF211F26;
    static final int INK = 0xFFF4EFF4;
    static final int INK2 = 0xFFB5B0C0;
    static final int HINT = 0xFF847F90;
    static final int DANGER = 0xFFF28B82;
    static final int DANGER_BG = 0xFF5C1A1B;

    static final int STATUS_PAD = 20;

    int accent = 0xFFD0BCFF;
    int accentOn = 0xFF381E72;
    float animScale = 0.5f;

    Typeface bold;
    Typeface norm;

    GalleryTheme(Context ctx) {
        bold = Typeface.create("sans-serif", Typeface.BOLD);
        norm = Typeface.create("sans-serif", Typeface.NORMAL);
        refresh(ctx, null);
    }

    void refresh(Context ctx, Intent bcast) {
        String a = bcast != null ? bcast.getStringExtra("accent_color") : null;
        String o = bcast != null ? bcast.getStringExtra("accent_on_color") : null;
        if (a == null || a.length() == 0) {
            a = Settings.System.getString(ctx.getContentResolver(), "tassve_accent_color");
        }
        if (o == null || o.length() == 0) {
            o = Settings.System.getString(ctx.getContentResolver(), "tassve_accent_on_color");
        }
        accent = parseColor(a, 0xFFD0BCFF);
        accentOn = parseColor(o, 0xFF381E72);
        try {
            float sc = Settings.Global.getFloat(ctx.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 0.5f);
            animScale = Math.max(0f, Math.min(2f, sc));
        } catch (Throwable ignored) {
            animScale = 0.5f;
        }
    }

    long ms(long base) {
        return Math.round(base * animScale);
    }

    int containerColor() {
        return blend(CARD, accent, 0.24f);
    }

    static int parseColor(String hex, int def) {
        if (hex == null || hex.length() == 0) return def;
        try {
            return Color.parseColor(hex.startsWith("#") ? hex : ("#" + hex));
        } catch (Throwable ignored) {
            return def;
        }
    }

    static int withAlpha(int c, int a) {
        return (c & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    static int blend(int a, int b, float t) {
        float i = 1f - t;
        int r = Math.round(((a >> 16) & 0xFF) * i + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * i + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * i + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static GradientDrawable roundRect(int fill, float radius) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radius);
        return gd;
    }

    static GradientDrawable roundRectStroke(int fill, float radius, int stroke, int strokePx) {
        GradientDrawable gd = roundRect(fill, radius);
        gd.setStroke(strokePx, stroke);
        return gd;
    }

    static GradientDrawable groupedCardBg(int fill, int pos, int count, float outerR, float innerR) {
        float top = (pos == 0) ? outerR : innerR;
        float bot = (pos == count - 1) ? outerR : innerR;
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadii(new float[]{top, top, top, top, bot, bot, bot, bot});
        return gd;
    }

    static StateListDrawable pressable(int normal, int pressed, float radius) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, roundRect(pressed, radius));
        sld.addState(new int[]{}, roundRect(normal, radius));
        return sld;
    }

    TextView label(Context c, String text, float pxSize, int color, boolean isBold) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, pxSize);
        tv.setTextColor(color);
        tv.setTypeface(isBold ? bold : norm);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    ImageView icon(Context c, int resId, int tint) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (tint != 0) iv.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        return iv;
    }

    static void showM3Dialog(Dialog d) {
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(220, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    Dialog createDialog(Activity act) {
        Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return d;
    }

    LinearLayout dialogCard(Context c, String title) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(14, 14, 14, 12);
        card.setBackground(roundRectStroke(DIALOG_BG, 16f, OUTLINE, 1));
        if (title != null && title.length() > 0) {
            TextView tv = label(c, title, 12.5f, INK, true);
            tv.setPadding(2, 0, 2, 8);
            card.addView(tv);
        }
        return card;
    }

    TextView dialogBtn(Context c, String text, boolean primary) {
        TextView btn = label(c, text, 10.5f, primary ? accentOn : accent, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(12, 6, 12, 6);
        int bg = primary ? accent : Color.TRANSPARENT;
        int prs = primary ? blend(accent, 0xFF000000, 0.16f) : withAlpha(accent, 0x26);
        btn.setBackground(pressable(bg, prs, 12f));
        return btn;
    }

    void showConfirm(Activity act, String title, String msg, String confirmLabel,
                     final boolean danger, final Runnable onOk) {
        final Dialog d = createDialog(act);
        LinearLayout card = dialogCard(act, title);
        TextView body = label(act, msg, 10.2f, INK2, false);
        body.setPadding(2, 0, 2, 12);
        card.addView(body);

        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView cancel = dialogBtn(act, "Cancel", false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        TextView ok = label(act, confirmLabel, 10.5f, danger ? DANGER : accentOn, true);
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(12, 6, 12, 6);
        ok.setBackground(pressable(danger ? DANGER_BG : accent,
                danger ? 0xFF7A2628 : blend(accent, 0xFF000000, 0.16f), 12f));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (onOk != null) onOk.run();
            }
        });
        row.addView(cancel);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = 6;
        row.addView(ok, lp);
        card.addView(row);
        d.setContentView(card);
        showM3Dialog(d);
    }

    interface IntCb { void onSelect(int idx); }

    void showChoiceDialog(Activity act, String title, String[] items, int selected, final IntCb cb) {
        final Dialog d = createDialog(act);
        LinearLayout card = dialogCard(act, title);
        ScrollView sv = new ScrollView(act);
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean sel = (i == selected);
            LinearLayout r = new LinearLayout(act);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(8, 8, 8, 8);
            r.setBackground(pressable(sel ? withAlpha(accent, 0x26) : Color.TRANSPARENT,
                    withAlpha(accent, 0x3A), 10f));

            View dot = new View(act);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            if (sel) {
                ring.setColor(accent);
            } else {
                ring.setColor(Color.TRANSPARENT);
                ring.setStroke(2, HINT);
            }
            dot.setBackground(ring);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(10, 10);
            dlp.rightMargin = 9;
            r.addView(dot, dlp);

            TextView tv = label(act, items[i], 10.8f, sel ? accent : INK, sel);
            r.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (cb != null) cb.onSelect(idx);
                }
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = 2;
            list.addView(r, rlp);
        }
        sv.addView(list);
        card.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout foot = new LinearLayout(act);
        foot.setGravity(Gravity.END);
        foot.setPadding(0, 8, 0, 0);
        TextView close = dialogBtn(act, "Cancel", false);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        foot.addView(close);
        card.addView(foot);
        d.setContentView(card);
        showM3Dialog(d);
    }

    /** Pure-Canvas M3 animated switch with 1.5f inset so OFF pill never clips. */
    static final class M3Switch extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private boolean mChecked;
        private float mPos;
        private int mAccent = 0xFFD0BCFF;
        private int mAccentOn = 0xFF381E72;
        private float mAnimScale = 0.5f;
        private ValueAnimator mAnim;

        M3Switch(Context c, boolean checked) {
            super(c);
            mChecked = checked;
            mPos = checked ? 1f : 0f;
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeWidth(1.2f);
        }

        void sync(int accent, int onAccent, float scale) {
            mAccent = accent;
            mAccentOn = onAccent;
            mAnimScale = scale;
            invalidate();
        }

        boolean isChecked() { return mChecked; }

        void setChecked(boolean checked, boolean animate) {
            if (mChecked == checked) return;
            mChecked = checked;
            if (mAnim != null) mAnim.cancel();
            long dur = animate ? Math.round(180L * mAnimScale) : 0L;
            if (dur <= 0L) {
                mPos = checked ? 1f : 0f;
                invalidate();
                return;
            }
            mAnim = ValueAnimator.ofFloat(mPos, checked ? 1f : 0f);
            mAnim.setDuration(dur);
            mAnim.setInterpolator(new DecelerateInterpolator(2.0f));
            mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    mPos = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            mAnim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float inset = 1.5f;
            float innerH = h - 2f * inset;
            float r = innerH * 0.5f;
            mRect.set(inset, inset, w - inset, h - inset);
            mPaint.setColor(blend(PILL, mAccent, mPos));
            canvas.drawRoundRect(mRect, r, r, mPaint);
            if (mPos < 0.99f) {
                mStroke.setColor(blend(HINT, mAccent, mPos));
                canvas.drawRoundRect(mRect, r, r, mStroke);
            }
            float thumbR = (innerH * 0.27f) + mPos * (innerH * 0.13f);
            float cx = (inset + r) + (w - 2f * (inset + r)) * mPos;
            mPaint.setColor(blend(0xFF938F99, mAccentOn, mPos));
            canvas.drawCircle(cx, h * 0.5f, thumbR, mPaint);
        }
    }

    /** Thick M3 capsule slider (supports standard min..max and centered -max..+max). */
    static final class M3PillSlider extends View {
        interface OnChange { void onValue(int val, boolean done); }

        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final boolean mCentered;
        private int mMin, mMax, mVal;
        private int mAccent = 0xFFD0BCFF;
        private int mOnAccent = 0xFF381E72;
        private int mTrack = PILL;
        private OnChange mCb;

        M3PillSlider(Context c, int min, int max, int val, boolean centered, OnChange cb) {
            super(c);
            mMin = min;
            mMax = Math.max(min + 1, max);
            mCentered = centered;
            mVal = clamp(val);
            mCb = cb;
            setClickable(true);
        }

        void setColors(int accent, int onAccent, int track) {
            mAccent = accent;
            mOnAccent = onAccent;
            mTrack = track;
            invalidate();
        }

        void setRange(int min, int max, int val) {
            mMin = min;
            mMax = Math.max(min + 1, max);
            mVal = clamp(val);
            invalidate();
        }

        void setValue(int v) {
            int nv = clamp(v);
            if (nv != mVal) {
                mVal = nv;
                invalidate();
            }
        }

        int getValue() { return mVal; }

        private int clamp(int v) { return Math.max(mMin, Math.min(mMax, v)); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h * 0.5f;
            mRect.set(0, 0, w, h);
            mPaint.setColor(mTrack);
            c.drawRoundRect(mRect, r, r, mPaint);

            if (mCentered) {
                float cx = w * 0.5f;
                float norm = (mVal - mMin) / (float) (mMax - mMin) * 2f - 1f;
                float halfSpan = Math.max(1f, cx - r);
                float px = cx + norm * halfSpan;
                mRect.set(Math.min(cx - r, px - r), 0, Math.max(cx + r, px + r), h);
                mPaint.setColor(mAccent);
                c.drawRoundRect(mRect, r, r, mPaint);
                mPaint.setColor(mOnAccent);
                float barH = h * 0.44f;
                mRect.set(px - 1.3f, (h - barH) * 0.5f, px + 1.3f, (h + barH) * 0.5f);
                c.drawRoundRect(mRect, 1.3f, 1.3f, mPaint);
            } else {
                float f = (mVal - mMin) / (float) (mMax - mMin);
                float fw = Math.max(h, w * f);
                mRect.set(0, 0, fw, h);
                mPaint.setColor(mAccent);
                c.drawRoundRect(mRect, r, r, mPaint);
                mPaint.setColor(mOnAccent);
                float barH = h * 0.44f;
                float bx = Math.max(r, fw - 7.5f);
                mRect.set(bx - 1.3f, (h - barH) * 0.5f, bx + 1.3f, (h + barH) * 0.5f);
                c.drawRoundRect(mRect, 1.3f, 1.3f, mPaint);
                if (fw < w - 8f) {
                    mPaint.setColor(mAccent);
                    c.drawCircle(w - 5.5f, r, 1.6f, mPaint);
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float f = Math.max(0f, Math.min(1f, ev.getX() / Math.max(1f, getWidth())));
                int next = clamp(Math.round(mMin + f * (mMax - mMin)));
                if (next != mVal || a == MotionEvent.ACTION_UP) {
                    mVal = next;
                    invalidate();
                    if (mCb != null) mCb.onValue(mVal, a == MotionEvent.ACTION_UP);
                }
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }
}
