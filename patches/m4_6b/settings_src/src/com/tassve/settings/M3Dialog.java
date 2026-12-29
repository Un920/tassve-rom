package com.tassve.settings;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TimePicker;

/**
 * Delegates directly to Android's rebuilt Material 3 system AlertDialog
 * (framework-res.apk: 28dp #2B2930 rounded surface, zero Holo dividers,
 * M3 accent radio/checkbox controls, M3 scale+fade animations).
 */
final class M3Dialog {
    interface OnIndex { void onSelect(int index); }
    interface OnMultiSave { void onSave(boolean[] checked); }
    interface OnConfirm { void onConfirm(); }
    interface OnText { void onSubmit(String text); }
    interface OnDate { void onDate(int year, int month, int day); }
    interface OnTime { void onTime(int hour, int minute); }

    private M3Dialog() {}

    static void attachPressScale(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.975f).scaleY(0.975f).setDuration(75L).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(130L)
                            .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                }
                return false;
            }
        });
    }

    static void showActionsSheet(Context ctx, String title, final String[] items,
                                 int accent, final OnIndex cb) {
        AlertDialog d = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onSelect(which);
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        showStyled(d, accent);
    }

    static void showSingleChoice(Context ctx, String title, final String[] items,
                                 int selectedIndex, int accent, final OnIndex cb) {
        showSingleChoice(ctx, title, items, selectedIndex, accent, null, cb);
    }

    static void showSingleChoice(Context ctx, String title, final String[] items,
                                 int selectedIndex, int accent,
                                 DialogInterface.OnDismissListener onDismiss,
                                 final OnIndex cb) {
        AlertDialog d = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setSingleChoiceItems(items, selectedIndex, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        if (cb != null) cb.onSelect(which);
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        if (onDismiss != null) d.setOnDismissListener(onDismiss);
        showStyled(d, accent);
    }

    static void showMultiChoice(Context ctx, String title, final String[] items,
                                boolean[] initial, int accent, final OnMultiSave cb) {
        final boolean[] state = new boolean[initial.length];
        System.arraycopy(initial, 0, state, 0, initial.length);
        AlertDialog d = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setMultiChoiceItems(items, state, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        state[which] = isChecked;
                    }
                })
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onSave(state);
                    }
                })
                .create();
        showStyled(d, accent);
    }

    static void showConfirm(Context ctx, String title, String message, String confirmLabel,
                            int accent, final OnConfirm cb) {
        AlertDialog d = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(confirmLabel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onConfirm();
                    }
                })
                .create();
        showStyled(d, accent);
    }

    static void showInfo(Context ctx, String title, String message, int accent) {
        AlertDialog d = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .create();
        showStyled(d, accent);
    }

    static void showTextInput(Context ctx, String title, String hint, String initial,
                              boolean password, String okLabel, int accent, final OnText cb) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(16, 8, 16, 4);

        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setHint(hint);
        et.setHintTextColor(M3Ui.HINT);
        et.setTextColor(M3Ui.INK);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        if (initial != null) et.setText(initial);
        et.setInputType(password
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                : InputType.TYPE_CLASS_TEXT);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(M3Ui.CARD);
        bg.setCornerRadius(10f);
        et.setBackground(bg);
        et.setPadding(10, 6, 10, 6);
        box.addView(et, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 30));

        AlertDialog d = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(okLabel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onSubmit(et.getText().toString());
                    }
                })
                .create();
        showStyled(d, accent);
    }

    static void showDatePicker(Context ctx, int y, int m, int day, int accent, final OnDate cb) {
        DatePickerDialog d = new DatePickerDialog(ctx, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                if (cb != null) cb.onDate(year, month, dayOfMonth);
            }
        }, y, m, day);
        showStyled(d, accent);
    }

    static void showTimePicker(Context ctx, int h, int min, boolean is24h, int accent, final OnTime cb) {
        TimePickerDialog d = new TimePickerDialog(ctx, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                if (cb != null) cb.onTime(hourOfDay, minute);
            }
        }, h, min, is24h);
        showStyled(d, accent);
    }

    private static void showStyled(AlertDialog d, int accent) {
        d.show();
        Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        int[] ids = {
                DialogInterface.BUTTON_POSITIVE,
                DialogInterface.BUTTON_NEGATIVE,
                DialogInterface.BUTTON_NEUTRAL
        };
        for (int id : ids) {
            Button b = d.getButton(id);
            if (b != null) {
                b.setTextColor(accent);
                b.setAllCaps(false);
                b.setTypeface(med);
            }
        }
    }
}
