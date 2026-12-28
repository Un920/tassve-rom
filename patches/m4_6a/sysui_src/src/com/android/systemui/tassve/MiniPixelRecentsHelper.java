package com.android.systemui.tassve;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Adds a sleek Pixel-style floating "Clear all" pill to SystemUI's RecentsPanelView
 * and exposes clean carousel styling without risking AOSP RecentsActivity lifecycle bugs.
 */
public final class MiniPixelRecentsHelper {
    public static void attachRecentsClearPill(final ViewGroup recentsRoot) {
        if (recentsRoot == null) return;
        final Context ctx = recentsRoot.getContext();
        final float d = ctx.getResources().getDisplayMetrics().density;

        // Prevent duplicate injection
        if (recentsRoot.findViewWithTag("mp_recents_clear") != null) return;

        final TextView btn = new TextView(ctx);
        btn.setTag("mp_recents_clear");
        btn.setText("Clear all");
        btn.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.round(12.5f * d));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(Math.round(20 * d), Math.round(8 * d), Math.round(20 * d), Math.round(8 * d));

        int accent = 0xFFD0BCFF;
        try {
            String hex = Settings.System.getString(ctx.getContentResolver(), "tassve_accent_color");
            if (hex != null && hex.trim().length() > 0) {
                accent = Color.parseColor(hex.trim().startsWith("#") ? hex.trim() : "#" + hex.trim());
            }
        } catch (Throwable ignored) {
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE2B2933);
        bg.setCornerRadius(Math.round(18 * d));
        bg.setStroke(1, 0xFF3A3746);
        btn.setBackground(bg);
        btn.setTextColor(accent);

        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                    if (am != null) {
                        List<ActivityManager.RecentTaskInfo> tasks = am.getRecentTasks(16, ActivityManager.RECENT_IGNORE_UNAVAILABLE);
                        Method removeTask = ActivityManager.class.getDeclaredMethod("removeTask", int.class, int.class);
                        if (tasks != null) {
                            for (ActivityManager.RecentTaskInfo info : tasks) {
                                if (info.persistentId > 0) {
                                    removeTask.invoke(am, info.persistentId, 0);
                                }
                            }
                        }
                    }
                    Method dismiss = recentsRoot.getClass().getMethod("dismissAndGoBack");
                    dismiss.invoke(recentsRoot);
                } catch (Throwable ignored) {
                }
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(34 * d),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(16 * d);
        recentsRoot.addView(btn, lp);
    }
}
