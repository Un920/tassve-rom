package com.tassve.style;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Tactile press feedback + unified system bottom-sheet AlertDialog delegate.
 */
final class M3Dialog {
    interface OnConfirm { void onConfirm(); }

    private M3Dialog() {}

    static void attachPressScale(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80L).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(140L)
                            .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                }
                return false;
            }
        });
    }

    static void showConfirm(Context ctx, String title, String message, String confirmLabel,
                            int accent, int accentOn, final OnConfirm cb) {
        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(confirmLabel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (cb != null) cb.onConfirm();
                    }
                })
                .show();
    }
}
