package com.tassve.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;

/**
 * Delegates directly to Android's rebuilt Material 3 system AlertDialog
 * (framework-res.apk: 28dp #2B2930 rounded surface, zero Holo dividers,
 * M3 Lavender radio/checkbox controls, M3 scale+fade animations).
 */
final class M3Dialog {
    interface OnIndex { void onSelect(int index); }
    interface OnMultiSave { void onSave(boolean[] checked); }
    interface OnConfirm { void onConfirm(); }

    private M3Dialog() {}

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
        showStyled(d, accent);
    }

    static void showMultiChoice(Context ctx, String title, final String[] items,
                                boolean[] initial, int accent, int accentOn,
                                final OnMultiSave cb) {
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
                            int accent, int accentOn, final OnConfirm cb) {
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

    private static void showStyled(AlertDialog d, int accent) {
        d.show();
        int[] ids = new int[] {
                DialogInterface.BUTTON_POSITIVE,
                DialogInterface.BUTTON_NEGATIVE,
                DialogInterface.BUTTON_NEUTRAL
        };
        for (int id : ids) {
            Button b = d.getButton(id);
            if (b != null) {
                b.setTextColor(accent);
                b.setAllCaps(false);
            }
        }
    }
}
