package com.tassve.camera;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Shared Mini Pixel Material 3 theme tokens, live Settings.System accent sync,
 * animation-scale helper, and zero-Holo pure-Canvas widgets (240x320 LDPI).
 */
final class CameraTheme {
    static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";

    static final int OLED = 0xFF000000;
    static final int WINDOW = 0xFF121116;
    static final int SHEET = 0xFF1E1C24;
    static final int CARD = 0xFF1D1B24;
    static final int PILL = 0xFF2B2933;
    static final int PILL_GLASS = 0xB81E1C24;
    static final int HANDLE = 0xFF5E5A68;
    static final int OUTLINE = 0xFF3A3746;
    static final int INK = 0xFFF4EFF4;
    static final int INK2 = 0xFFB5B0C0;
    static final int HINT = 0xFF847F90;
    static final int RED_REC = 0xFFEA4335;
    static final int DANGER = 0xFFF28B82;
    static final int DANGER_BG = 0xFF5C1A1B;

    static final int STATUS_PAD = 20;

    int accent = 0xFFD0BCFF;
    int accentOn = 0xFF381E72;
    float animScale = 0.5f;

    final Typeface bold;
    final Typeface norm;

    CameraTheme(Context ctx) {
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

    static GradientDrawable topSheetBg(int fill, float topRadius) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadii(new float[]{topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f});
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

    interface IntCb { void onSelect(int idx); }

    void showChoiceDialog(Activity act, String title, String[] items, int selected, final IntCb cb) {
        new AlertDialog.Builder(act)
                .setTitle(title)
                .setSingleChoiceItems(items, selected, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        if (cb != null) cb.onSelect(which);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    void showConfirmDialog(Activity act, String title, String msg, String confirmLabel,
                           final boolean danger, final Runnable onOk) {
        AlertDialog d = new AlertDialog.Builder(act)
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(confirmLabel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (onOk != null) onOk.run();
                    }
                })
                .create();
        d.show();
        if (danger) {
            Button ok = d.getButton(DialogInterface.BUTTON_POSITIVE);
            if (ok != null) {
                ok.setBackground(pressable(DANGER_BG, 0xFF7A2628, 14f));
                ok.setTextColor(DANGER);
            }
        }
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
}
