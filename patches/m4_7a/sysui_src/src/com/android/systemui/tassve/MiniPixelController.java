package com.android.systemui.tassve;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.android.systemui.statusbar.phone.PhoneStatusBar;

/**
 * Thin facade forwarding PhoneStatusBar & BaseStatusBar smali hooks straight into
 * our standalone PixelShadeView (ZERO KitKat PanelView pull-down!).
 */
public final class MiniPixelController {
    private static Context sCtx;
    private static float sDensity = 0.75f;

    private static int dp(float v) { return Math.max(1, Math.round(v * sDensity)); }
    private static float dpf(float v) { return v * sDensity; }

    public static void attach(PhoneStatusBar bar) {
        if (bar != null && bar.mStatusBarWindow != null) {
            sCtx = bar.mStatusBarWindow.getContext();
            float d = sCtx.getResources().getDisplayMetrics().density;
            if (d > 0f) sDensity = d;
        }
        PixelShadeView.attach(bar);
    }

    public static void expandToStage(int stage) {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.expandToStage(stage);
    }

    public static void collapse() {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.collapse();
    }

    public static void forceClosed() {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.forceClosed();
    }

    public static boolean isShadeActive() {
        PixelShadeView v = PixelShadeView.get();
        return v != null && v.isShadeActive();
    }

    public static void resetCollapsed() {
        forceClosed();
    }

    public static void setExpanded(boolean expanded) {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) {
            if (expanded) v.expandToStage(2);
            else v.collapse();
        }
    }

    public static boolean onWindowInterceptTouch(MotionEvent ev) {
        PixelShadeView v = PixelShadeView.get();
        return v != null && v.onWindowInterceptTouch(ev);
    }

    public static boolean onWindowTouch(MotionEvent ev) {
        PixelShadeView v = PixelShadeView.get();
        return v != null && v.onWindowTouch(ev);
    }

    public static void setHasClearable(boolean hasClearable) {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.setHasClearable(hasClearable);
    }

    public static void applyTheme() {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.onThemeChanged();
    }

    public static void updateBattery(Intent intent) {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.onBatteryIntent(intent);
    }

    public static void refreshTiles() {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) {
            v.updateHeaderDateAndStatus();
            v.refreshTilesInternal();
        }
    }

    /**
     * Recursively strips KitKat's square opaque gray notification box & icon plate from
     * BOTH expanded and bigContentView hierarchies so every card renders as a clean
     * rounded 18dp #1C1B22 Pixel surface with a circular tonal icon badge.
     */
    public static void styleNotificationRow(View row) {
        if (row == null || sCtx == null) return;
        try {
            int latestId = android.content.res.Resources.getSystem().getIdentifier("status_bar_latest_event_content", "id", "android");
            int iconId = android.content.res.Resources.getSystem().getIdentifier("icon", "id", "android");
            int titleId = android.content.res.Resources.getSystem().getIdentifier("title", "id", "android");
            int timeId = android.content.res.Resources.getSystem().getIdentifier("time", "id", "android");
            int textId = android.content.res.Resources.getSystem().getIdentifier("text", "id", "android");
            int text2Id = android.content.res.Resources.getSystem().getIdentifier("text2", "id", "android");
            int infoId = android.content.res.Resources.getSystem().getIdentifier("info", "id", "android");
            int inbox0 = android.content.res.Resources.getSystem().getIdentifier("inbox_text0", "id", "android");
            int inbox1 = android.content.res.Resources.getSystem().getIdentifier("inbox_text1", "id", "android");
            int inbox2 = android.content.res.Resources.getSystem().getIdentifier("inbox_text2", "id", "android");
            int bigText = android.content.res.Resources.getSystem().getIdentifier("big_text", "id", "android");
            int contentId = sCtx.getResources().getIdentifier("content", "id", sCtx.getPackageName());
            styleNotifTree(row, latestId, iconId, titleId, timeId,
                    textId, text2Id, infoId, inbox0, inbox1, inbox2, bigText,
                    contentId, dp(34), dp(7), dp(10), dp(52));
        } catch (Throwable ignored) {}
    }

    private static void styleNotifTree(View v, int latestId, int iconId, int titleId, int timeId,
                                       int textId, int text2Id, int infoId,
                                       int inbox0, int inbox1, int inbox2, int bigText,
                                       int contentId, int badgeSize, int badgePad,
                                       int iconLeft, int textLeft) {
        if (v == null) return;
        int id = v.getId();
        if (id == latestId) {
            v.setBackground(null);
            v.setPadding(dp(10), dp(4), dp(10), dp(4));
        } else if (id == iconId && v instanceof ImageView) {
            GradientDrawable badge = new GradientDrawable();
            badge.setShape(GradientDrawable.OVAL);
            badge.setColor(0xFF2B2933);
            v.setBackground(badge);
            v.setPadding(badgePad, badgePad, badgePad, badgePad);
            ((ImageView) v).setScaleType(ImageView.ScaleType.FIT_CENTER);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                mlp.width = badgeSize;
                mlp.height = badgeSize;
                mlp.leftMargin = iconLeft;
                mlp.setMarginStart(iconLeft);
                mlp.topMargin = dp(10);
                if (mlp instanceof FrameLayout.LayoutParams) {
                    ((FrameLayout.LayoutParams) mlp).gravity = Gravity.TOP | Gravity.START;
                }
                v.setLayoutParams(mlp);
            }
        } else if (id == titleId && v instanceof TextView) {
            PixelFont.applyMedium((TextView) v);
            ((TextView) v).setTextColor(0xFFF4EFF4);
            ((TextView) v).setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(13f));
        } else if ((id == textId || id == text2Id || id == infoId
                || id == inbox0 || id == inbox1 || id == inbox2 || id == bigText) && v instanceof TextView) {
            PixelFont.applyRegular((TextView) v);
            ((TextView) v).setTextColor(0xFFB5B0C0);
            ((TextView) v).setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.2f));
        } else if (id == timeId && v instanceof TextView) {
            PixelFont.applyRegular((TextView) v);
            ((TextView) v).setTextColor(0xFF847F90);
            ((TextView) v).setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(10f));
        }

        if (v instanceof ViewGroup && id != contentId && id != latestId) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams && v.getParent() instanceof View) {
                if (((View) v.getParent()).getId() == latestId) {
                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                    if (mlp.leftMargin > dp(38) || mlp.getMarginStart() > dp(38)) {
                        mlp.leftMargin = textLeft;
                        mlp.setMarginStart(textLeft);
                        v.setLayoutParams(mlp);
                    }
                }
            }
        }

        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                styleNotifTree(vg.getChildAt(i), latestId, iconId, titleId, timeId,
                        textId, text2Id, infoId, inbox0, inbox1, inbox2, bigText,
                        contentId, badgeSize, badgePad, iconLeft, textLeft);
            }
        }
    }
}
