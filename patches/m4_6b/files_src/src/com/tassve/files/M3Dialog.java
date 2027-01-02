package com.tassve.files;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.widget.EditText;
import android.widget.LinearLayout;

/**
 * Delegates all TassVEFiles dialogs directly to the unified system
 * Pixel Material 3 bottom-sheet AlertDialog framework.
 */
final class M3Dialog {
    static final int CARD_BG = 0xFF2B2933;
    static final int INK = 0xFFF4EFF4;

    interface OnIndex { void onSelect(int index); }
    interface OnText { void onSubmit(String text); }
    interface OnConfirm { void onConfirm(); }

    private M3Dialog() {}

    static void showActions(Context ctx, String title, final String[] items, final OnIndex cb) {
        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onSelect(which);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    static void showInput(Context ctx, String title, String initial, String hint, String positive,
                          int accent, int accentOn, final OnText cb) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(16, 4, 16, 6);

        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setTextColor(INK);
        et.setHintTextColor(0xFF847F90);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        if (hint != null) et.setHint(hint);
        if (initial != null) {
            et.setText(initial);
            et.setSelection(initial.length());
        }
        et.setPadding(12, 8, 12, 8);
        GradientDrawable eb = new GradientDrawable();
        eb.setColor(CARD_BG);
        eb.setCornerRadius(14f);
        et.setBackground(eb);
        box.addView(et, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 34));

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(positive, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onSubmit(et.getText().toString().trim());
                    }
                })
                .show();
    }

    static void showConfirm(Context ctx, String title, String message, String positive,
                            int accent, int accentOn, final OnConfirm cb) {
        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(positive, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onConfirm();
                    }
                })
                .show();
    }

    static void showMessage(Context ctx, String title, String message, int accent, int accentOn) {
        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }
}
