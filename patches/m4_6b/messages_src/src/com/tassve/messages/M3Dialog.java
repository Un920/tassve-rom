package com.tassve.messages;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Delegates TassVEMessages input dialog to the unified Pixel M3 bottom-sheet AlertDialog. */
final class M3Dialog {
    interface OnText { void onSubmit(String text); }

    private M3Dialog() {}

    static void showInput(Context ctx, String title, String hint, String positive,
                          int accent, int accentOn, float animScale, final OnText cb) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(16, 4, 16, 6);

        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setHint(hint);
        et.setTextColor(0xFFF4EFF4);
        et.setHintTextColor(0xFF847F90);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        et.setPadding(12, 8, 12, 8);
        GradientDrawable eb = new GradientDrawable();
        eb.setColor(0xFF2B2933);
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
}
