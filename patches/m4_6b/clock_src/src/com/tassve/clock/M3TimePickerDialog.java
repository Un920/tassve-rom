package com.tassve.clock;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Authentic Pixel Material 3 Alarm Time Picker + M3 Confirm Dialog (240x320 LDPI).
 * Zero Holo Date/TimePicker or AlertDialog fallbacks.
 */
final class M3TimePickerDialog {
    interface OnSave { void onSave(int hour24, int minute, int daysMask, String label); }
    interface OnDelete { void onDelete(); }
    interface OnConfirm { void onConfirm(); }

    private static final int SURFACE = 0xFF211F26;
    private static final int DIAL_BG = 0xFF1A1820;
    private static final int PILL = 0xFF2B2832;
    private static final int PILL_PRS = 0xFF3A3644;
    private static final int OUTLINE = 0xFF49454F;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int ERR_RED = 0xFFF28B82;

    private M3TimePickerDialog() {}

    static void show(final Context ctx, final AlarmStore.Alarm edit,
                     final int accent, final int accentOn, final float animScale,
                     final OnSave onSave, final OnDelete onDelete) {
        final boolean is24 = DateFormat.is24HourFormat(ctx);
        final int[] hour24 = { edit != null ? edit.hour : 7 };
        final int[] minute = { edit != null ? edit.minute : 0 };
        final int[] mask = { edit != null ? edit.days : AlarmStore.WEEKDAYS };
        final boolean[] pickMinute = { false };

        final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        final Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);
        final int containerCol = mix(SURFACE, accent, 0.28f);

        final Dialog d = makeBaseDialog(ctx);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(10, 8, 10, 7);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadius(18f);
        bg.setStroke(1, 0x26FFFFFF);
        card.setBackground(bg);

        // Header row: title + optional Delete icon
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(ctx);
        title.setText(edit == null ? "Select time" : "Edit alarm");
        title.setTypeface(bold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        title.setTextColor(INK2);
        title.setIncludeFontPadding(false);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (edit != null && onDelete != null) {
            ImageView del = new ImageView(ctx);
            del.setImageResource(R.drawable.ic_delete);
            del.setColorFilter(ERR_RED, PorterDuff.Mode.SRC_IN);
            del.setPadding(4, 4, 4, 4);
            del.setBackground(ovalSel(0x00000000, PILL_PRS));
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); onDelete.onDelete(); }
            });
            hdr.addView(del, new LinearLayout.LayoutParams(22, 22));
        }
        card.addView(hdr);

        // Dual HH : MM interactive pills + AM/PM tonal toggle
        LinearLayout timeRow = new LinearLayout(ctx);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 38);
        trLp.topMargin = 4;

        final TextView hPill = new TextView(ctx);
        hPill.setTypeface(bold);
        hPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f);
        hPill.setGravity(Gravity.CENTER);
        hPill.setIncludeFontPadding(false);
        timeRow.addView(hPill, new LinearLayout.LayoutParams(50, 36));

        TextView colon = new TextView(ctx);
        colon.setText(":");
        colon.setTypeface(bold);
        colon.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f);
        colon.setTextColor(INK);
        colon.setGravity(Gravity.CENTER);
        colon.setIncludeFontPadding(false);
        timeRow.addView(colon, new LinearLayout.LayoutParams(10, 36));

        final TextView mPill = new TextView(ctx);
        mPill.setTypeface(bold);
        mPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f);
        mPill.setGravity(Gravity.CENTER);
        mPill.setIncludeFontPadding(false);
        timeRow.addView(mPill, new LinearLayout.LayoutParams(50, 36));

        final TextView amBtn = new TextView(ctx);
        final TextView pmBtn = new TextView(ctx);
        if (!is24) {
            LinearLayout amPm = new LinearLayout(ctx);
            amPm.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable apBg = new GradientDrawable();
            apBg.setColor(PILL);
            apBg.setCornerRadius(6f);
            apBg.setStroke(1, OUTLINE);
            amPm.setBackground(apBg);
            amBtn.setText("AM"); amBtn.setTypeface(bold); amBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
            amBtn.setGravity(Gravity.CENTER); amBtn.setIncludeFontPadding(false);
            pmBtn.setText("PM"); pmBtn.setTypeface(bold); pmBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
            pmBtn.setGravity(Gravity.CENTER); pmBtn.setIncludeFontPadding(false);
            amPm.addView(amBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            amPm.addView(pmBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(26, 36);
            apLp.leftMargin = 6;
            timeRow.addView(amPm, apLp);
        }
        card.addView(timeRow, trLp);

        // Interactive M3 Clock Dial
        final M3ClockDialView dial = new M3ClockDialView(ctx, accent, accentOn, is24);
        LinearLayout.LayoutParams dialLp = new LinearLayout.LayoutParams(124, 124);
        dialLp.gravity = Gravity.CENTER_HORIZONTAL;
        dialLp.topMargin = 5;
        card.addView(dial, dialLp);

        // Day-of-week circular chips
        LinearLayout daysRow = new LinearLayout(ctx);
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        daysRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 22);
        drLp.topMargin = 5;
        final TextView[] dayBtns = new TextView[7];
        for (int i = 0; i < 7; i++) {
            final int bit = 1 << i;
            final TextView chip = new TextView(ctx);
            chip.setText(AlarmStore.DAY_LETTERS[i]);
            chip.setTypeface(bold);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
            chip.setGravity(Gravity.CENTER);
            chip.setIncludeFontPadding(false);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    mask[0] ^= bit;
                    styleDays(dayBtns, mask[0], accent, accentOn);
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(19, 19);
            if (i < 6) clp.rightMargin = 3;
            daysRow.addView(chip, clp);
            dayBtns[i] = chip;
        }
        styleDays(dayBtns, mask[0], accent, accentOn);
        card.addView(daysRow, drLp);

        // Label input pill
        final EditText labelEt = new EditText(ctx);
        labelEt.setSingleLine(true);
        labelEt.setHint("Alarm label");
        labelEt.setHintTextColor(HINT);
        labelEt.setTextColor(INK);
        labelEt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        labelEt.setPadding(8, 2, 8, 2);
        labelEt.setText(edit != null && !"Alarm".equals(edit.label) ? edit.label : "");
        labelEt.setBackground(roundRect(PILL, 8f, OUTLINE, 1));
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 24);
        etLp.topMargin = 5;
        card.addView(labelEt, etLp);

        // Refresh UI lambda helper
        final Runnable refresh = new Runnable() {
            @Override public void run() {
                int dispH = is24 ? hour24[0] : ((hour24[0] % 12 == 0) ? 12 : (hour24[0] % 12));
                hPill.setText(String.format(Locale.US, "%02d", dispH));
                mPill.setText(String.format(Locale.US, "%02d", minute[0]));
                boolean mMode = pickMinute[0];
                hPill.setBackground(roundRect(mMode ? PILL : containerCol, 8f, 0, 0));
                hPill.setTextColor(mMode ? INK : accent);
                mPill.setBackground(roundRect(mMode ? containerCol : PILL, 8f, 0, 0));
                mPill.setTextColor(mMode ? accent : INK);
                if (!is24) {
                    boolean isAm = hour24[0] < 12;
                    GradientDrawable amBg = new GradientDrawable();
                    amBg.setColor(isAm ? containerCol : Color.TRANSPARENT);
                    amBg.setCornerRadii(new float[] { 5, 5, 5, 5, 0, 0, 0, 0 });
                    amBtn.setBackground(amBg);
                    amBtn.setTextColor(isAm ? accent : INK2);
                    GradientDrawable pmBg = new GradientDrawable();
                    pmBg.setColor(!isAm ? containerCol : Color.TRANSPARENT);
                    pmBg.setCornerRadii(new float[] { 0, 0, 0, 0, 5, 5, 5, 5 });
                    pmBtn.setBackground(pmBg);
                    pmBtn.setTextColor(!isAm ? accent : INK2);
                }
                dial.setState(hour24[0], minute[0], mMode);
            }
        };

        hPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickMinute[0] = false; refresh.run(); }
        });
        mPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickMinute[0] = true; refresh.run(); }
        });
        if (!is24) {
            amBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (hour24[0] >= 12) hour24[0] -= 12;
                    refresh.run();
                }
            });
            pmBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (hour24[0] < 12) hour24[0] += 12;
                    refresh.run();
                }
            });
        }

        dial.setListener(new M3ClockDialView.Listener() {
            @Override public void onChange(int h24, int min, boolean released) {
                hour24[0] = h24;
                minute[0] = min;
                if (released && !pickMinute[0]) {
                    pickMinute[0] = true;
                }
                refresh.run();
            }
        });

        refresh.run();

        // Right-aligned Cancel / OK action row
        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 26);
        blp.topMargin = 5;

        TextView cancelBtn = actionBtn(ctx, "Cancel", norm, accent, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        btns.addView(cancelBtn);
        btns.addView(new View(ctx), new LinearLayout.LayoutParams(4, 1));
        TextView okBtn = actionBtn(ctx, "OK", bold, accent, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String lbl = labelEt.getText().toString().trim();
                if (lbl.length() == 0) lbl = "Alarm";
                d.dismiss();
                if (onSave != null) onSave.onSave(hour24[0], minute[0], mask[0], lbl);
            }
        });
        btns.addView(okBtn);
        card.addView(btns, blp);

        showAnimated(d, card, animScale);
    }

    static void showConfirm(Context ctx, String title, String message, String positive,
                            int accent, float animScale, final OnConfirm cb) {
        final Dialog d = makeBaseDialog(ctx);
        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(14, 12, 14, 10);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadius(18f);
        bg.setStroke(1, 0x26FFFFFF);
        card.setBackground(bg);

        TextView tvT = new TextView(ctx);
        tvT.setText(title);
        tvT.setTypeface(bold);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        tvT.setTextColor(INK);
        card.addView(tvT);

        TextView tvM = new TextView(ctx);
        tvM.setText(message);
        tvM.setTypeface(norm);
        tvM.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        tvM.setTextColor(INK2);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = 5;
        card.addView(tvM, ml);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 28);
        bl.topMargin = 10;
        btns.addView(actionBtn(ctx, "Cancel", norm, accent, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        }));
        btns.addView(actionBtn(ctx, positive, bold, ERR_RED, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); if (cb != null) cb.onConfirm(); }
        }));
        card.addView(btns, bl);
        showAnimated(d, card, animScale);
    }

    private static Dialog makeBaseDialog(Context ctx) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.65f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.CENTER;
            w.setAttributes(lp);
        }
        return d;
    }

    private static void showAnimated(Dialog d, View card, float animScale) {
        int sw = d.getContext().getResources().getDisplayMetrics().widthPixels;
        FrameLayout wrap = new FrameLayout(d.getContext());
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                sw - 24, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        wrap.addView(card, wlp);
        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(sw, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
        if (w != null) {
            w.setLayout(sw, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        long dur = Math.round(190L * animScale);
        if (dur > 0L) {
            card.setScaleX(0.90f);
            card.setScaleY(0.90f);
            card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        }
    }

    private static void styleDays(TextView[] btns, int mask, int accent, int accentOn) {
        for (int i = 0; i < 7; i++) {
            boolean on = (mask & (1 << i)) != 0;
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(on ? accent : Color.TRANSPARENT);
            if (!on) g.setStroke(1, OUTLINE);
            btns[i].setBackground(g);
            btns[i].setTextColor(on ? accentOn : INK2);
        }
    }

    private static TextView actionBtn(Context ctx, String txt, Typeface tf, int col, View.OnClickListener click) {
        TextView tv = new TextView(ctx);
        tv.setText(txt);
        tv.setTypeface(tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        tv.setTextColor(col);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setPadding(10, 4, 10, 4);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, roundRect(PILL_PRS, 12f, 0, 0));
        s.addState(new int[] {}, roundRect(0x00000000, 12f, 0, 0));
        tv.setBackground(s);
        tv.setOnClickListener(click);
        return tv;
    }

    private static StateListDrawable ovalSel(int n, int p) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable gp = new GradientDrawable(); gp.setShape(GradientDrawable.OVAL); gp.setColor(p);
        GradientDrawable gn = new GradientDrawable(); gn.setShape(GradientDrawable.OVAL); gn.setColor(n);
        s.addState(new int[] { android.R.attr.state_pressed }, gp);
        s.addState(new int[] {}, gn);
        return s;
    }

    private static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
        return g;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    /** Interactive touch/drag Material 3 analog clock dial (12h & 24h). */
    private static final class M3ClockDialView extends View {
        interface Listener { void onChange(int hour24, int minute, boolean released); }

        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mAccent, mAccentOn;
        private final boolean mIs24;
        private int mHour24 = 7, mMin = 0;
        private boolean mMinMode = false;
        private Listener mListener;

        M3ClockDialView(Context c, int acc, int accOn, boolean is24) {
            super(c);
            mAccent = acc;
            mAccentOn = accOn;
            mIs24 = is24;
            mTxt.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            mTxt.setTextAlign(Paint.Align.CENTER);
        }

        void setListener(Listener l) { mListener = l; }

        void setState(int h24, int min, boolean minMode) {
            mHour24 = h24;
            mMin = min;
            mMinMode = minMode;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w * 0.5f, cy = h * 0.5f;
            float r = Math.min(cx, cy) - 2f;

            // Circular dial surface
            mP.setStyle(Paint.Style.FILL);
            mP.setColor(DIAL_BG);
            c.drawCircle(cx, cy, r, mP);

            float outerR = r - 13f;
            float innerR = r - 29f;

            float selAngleDeg;
            float selDist;
            if (mMinMode) {
                selAngleDeg = mMin * 6f;
                selDist = outerR;
            } else if (mIs24) {
                boolean inner = (mHour24 == 0 || mHour24 > 12);
                selAngleDeg = (mHour24 % 12) * 30f;
                selDist = inner ? innerR : outerR;
            } else {
                selAngleDeg = (mHour24 % 12) * 30f;
                selDist = outerR;
            }

            double rad = Math.toRadians(selAngleDeg - 90.0);
            float sx = cx + (float) Math.cos(rad) * selDist;
            float sy = cy + (float) Math.sin(rad) * selDist;

            // Selector arm + center dot + thumb circle
            mP.setColor(mAccent);
            mP.setStrokeWidth(1.8f);
            c.drawLine(cx, cy, sx, sy, mP);
            c.drawCircle(cx, cy, 3f, mP);
            c.drawCircle(sx, sy, 11f, mP);

            // Minute dot if not multiple of 5
            if (mMinMode && (mMin % 5 != 0)) {
                mP.setColor(mAccentOn);
                c.drawCircle(sx, sy, 2f, mP);
            }

            // Dial labels
            mTxt.setTextSize(8.8f);
            Paint.FontMetrics fm = mTxt.getFontMetrics();
            float textOff = -(fm.ascent + fm.descent) * 0.5f;

            if (mMinMode) {
                for (int i = 0; i < 12; i++) {
                    int val = i * 5;
                    double a = Math.toRadians(i * 30.0 - 90.0);
                    float tx = cx + (float) Math.cos(a) * outerR;
                    float ty = cy + (float) Math.sin(a) * outerR + textOff;
                    mTxt.setColor(val == mMin ? mAccentOn : INK);
                    c.drawText(String.format(Locale.US, "%02d", val), tx, ty, mTxt);
                }
            } else {
                for (int i = 0; i < 12; i++) {
                    int val = (i == 0) ? 12 : i;
                    double a = Math.toRadians(i * 30.0 - 90.0);
                    float tx = cx + (float) Math.cos(a) * outerR;
                    float ty = cy + (float) Math.sin(a) * outerR + textOff;
                    boolean hit = mIs24 ? (mHour24 == val) : ((mHour24 % 12) == (i % 12));
                    mTxt.setColor(hit ? mAccentOn : INK);
                    c.drawText(String.valueOf(val), tx, ty, mTxt);
                }
                if (mIs24) {
                    mTxt.setTextSize(7.2f);
                    Paint.FontMetrics fm2 = mTxt.getFontMetrics();
                    float off2 = -(fm2.ascent + fm2.descent) * 0.5f;
                    for (int i = 0; i < 12; i++) {
                        int val = (i == 0) ? 0 : i + 12;
                        double a = Math.toRadians(i * 30.0 - 90.0);
                        float tx = cx + (float) Math.cos(a) * innerR;
                        float ty = cy + (float) Math.sin(a) * innerR + off2;
                        mTxt.setColor(mHour24 == val ? mAccentOn : INK2);
                        c.drawText(String.format(Locale.US, "%02d", val), tx, ty, mTxt);
                    }
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE || act == MotionEvent.ACTION_UP) {
                getParent().requestDisallowInterceptTouchEvent(true);
                float cx = getWidth() * 0.5f, cy = getHeight() * 0.5f;
                float dx = ev.getX() - cx, dy = ev.getY() - cy;
                float dist = (float) Math.hypot(dx, dy);
                double deg = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
                if (deg < 0) deg += 360.0;

                if (mMinMode) {
                    int m = Math.round((float) (deg / 6.0)) % 60;
                    mMin = m;
                } else {
                    int idx = Math.round((float) (deg / 30.0)) % 12;
                    if (mIs24) {
                        float mid = (Math.min(cx, cy) - 21f);
                        boolean inner = dist < mid;
                        mHour24 = inner ? (idx == 0 ? 0 : idx + 12) : (idx == 0 ? 12 : idx);
                    } else {
                        boolean pm = mHour24 >= 12;
                        mHour24 = idx + (pm ? 12 : 0);
                    }
                }
                invalidate();
                if (mListener != null) mListener.onChange(mHour24, mMin, act == MotionEvent.ACTION_UP);
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }
}
