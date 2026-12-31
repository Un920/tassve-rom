package com.android.systemui.tassve;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.systemui.statusbar.ExpandableNotificationRow;
import com.android.systemui.statusbar.phone.PhoneStatusBar;

/**
 * Thin facade forwarding PhoneStatusBar & BaseStatusBar smali hooks straight into
 * our standalone PixelShadeView (ZERO KitKat PanelView pull-down!).
 */
public final class MiniPixelController {
    private static Context sCtx;
    private static float sDensity = 0.75f;
    private static int sAccent = 0xFFD0BCFF;
    private static int sAccentOn = 0xFF381E72;
    private static boolean sThemeLoaded = false;

    private static int dp(float v) { return Math.max(1, Math.round(v * sDensity)); }
    private static float dpf(float v) { return v * sDensity; }

    private static void loadThemeColors() {
        if (sCtx == null) return;
        sAccent = readColor("tassve_accent_color", 0xFFD0BCFF);
        sAccentOn = readColor("tassve_accent_on_color", 0xFF381E72);
        sThemeLoaded = true;
    }

    private static int readColor(String key, int fallback) {
        try {
            String v = Settings.System.getString(sCtx.getContentResolver(), key);
            if (v != null && v.trim().length() > 0) return Color.parseColor(v.trim());
        } catch (Throwable ignored) {}
        return fallback;
    }

    public static void attach(PhoneStatusBar bar) {
        if (bar != null && bar.mStatusBarWindow != null) {
            sCtx = bar.mStatusBarWindow.getContext();
            float d = sCtx.getResources().getDisplayMetrics().density;
            if (d > 0f) sDensity = d;
            loadThemeColors();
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
        loadThemeColors();
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.onThemeChanged();
        PixelRecentsView.notifyThemeChanged();
    }

    public static void updateBattery(Intent intent) {
        PixelShadeView v = PixelShadeView.get();
        if (v != null) v.onBatteryIntent(intent);
    }

    public static void refreshTiles() {
        loadThemeColors();
        PixelShadeView v = PixelShadeView.get();
        if (v != null) {
            v.updateHeaderDateAndStatus();
            v.refreshTilesInternal();
        }
    }

    /**
     * Transforms standard KitKat notification hierarchies into authentic Google Pixel
     * Material 3 cards:
     *  - Accent circular badge with tinted dark glyph (Material You rule)
     *  - Tight Google Sans hierarchy (no KitKat 64dp minHeight / dead voids)
     *  - Borderless accent Google Sans Medium text actions (no giant KitKat icons, no divider)
     */
    public static void styleNotificationRow(View row) {
        if (row == null || sCtx == null) return;
        if (!sThemeLoaded) loadThemeColors();
        row.setDrawingCacheEnabled(false);
        if (row.getBackground() != null) row.setBackground(null);
        PixelShadeView psv = PixelShadeView.get();
        if (psv != null) psv.invalidateNotifCards();
        try {
            Resources sys = Resources.getSystem();
            int latestId = sys.getIdentifier("status_bar_latest_event_content", "id", "android");
            int iconId = sys.getIdentifier("icon", "id", "android");
            int titleId = sys.getIdentifier("title", "id", "android");
            int timeId = sys.getIdentifier("time", "id", "android");
            int textId = sys.getIdentifier("text", "id", "android");
            int text2Id = sys.getIdentifier("text2", "id", "android");
            int infoId = sys.getIdentifier("info", "id", "android");
            int inbox0 = sys.getIdentifier("inbox_text0", "id", "android");
            int inbox1 = sys.getIdentifier("inbox_text1", "id", "android");
            int inbox2 = sys.getIdentifier("inbox_text2", "id", "android");
            int bigText = sys.getIdentifier("big_text", "id", "android");
            int actionsId = sys.getIdentifier("actions", "id", "android");
            int actionDivId = sys.getIdentifier("action_divider", "id", "android");
            int overflowDivId = sys.getIdentifier("overflow_divider", "id", "android");
            int line1Id = sys.getIdentifier("line1", "id", "android");
            int line3Id = sys.getIdentifier("line3", "id", "android");
            int rightIconId = sys.getIdentifier("right_icon", "id", "android");
            int contentId = sCtx.getResources().getIdentifier("content", "id", sCtx.getPackageName());
            int adaptiveId = sCtx.getResources().getIdentifier("adaptive", "id", sCtx.getPackageName());

            int badgeSize = dp(34);
            int badgePad = dp(8);
            int iconLeft = dp(10);
            int textLeft = iconLeft + badgeSize + dp(12); // 56dp flush-left column

            styleNotifTree(row, latestId, iconId, titleId, timeId,
                    textId, text2Id, infoId, inbox0, inbox1, inbox2, bigText,
                    actionsId, actionDivId, overflowDivId, line1Id, line3Id, rightIconId,
                    contentId, adaptiveId, badgeSize, badgePad, iconLeft, textLeft, false);

            // Attach or update M3 upper-right expand/collapse chevron on ALL expandable OR collapsible rows
            if (row instanceof ExpandableNotificationRow) {
                final ExpandableNotificationRow exRow = (ExpandableNotificationRow) row;
                final boolean nativeExp = exRow.isExpandable();
                final boolean compactExp = !nativeExp && hasCollapsibleBody(exRow, textId, text2Id, line3Id);
                View existing = exRow.findViewWithTag("mp_notif_chevron");
                if (nativeExp || compactExp) {
                    ImageView chev;
                    if (existing instanceof ImageView) {
                        chev = (ImageView) existing;
                    } else {
                        chev = new ImageView(sCtx);
                        chev.setTag("mp_notif_chevron");
                        chev.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        int downId = sCtx.getResources().getIdentifier("mp_ic_down", "drawable", sCtx.getPackageName());
                        if (downId != 0) chev.setImageResource(downId);
                        chev.setColorFilter(0xFFC4BFCF, PorterDuff.Mode.SRC_IN);
                        int p = dp(4);
                        chev.setPadding(p, p, p, p);
                        GradientDrawable bg = new GradientDrawable();
                        bg.setShape(GradientDrawable.OVAL);
                        bg.setColor(0xFF2B2933);
                        chev.setBackground(bg);
                        chev.setClickable(true);
                        chev.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                PixelShadeView.toggleNotificationExpand(exRow);
                            }
                        });
                        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                                dp(18), dp(18), Gravity.TOP | Gravity.END);
                        clp.rightMargin = dp(16);
                        clp.topMargin = dp(10);
                        exRow.addView(chev, clp);
                    }
                    chev.setVisibility(View.VISIBLE);
                    if (nativeExp) {
                        chev.setRotation(exRow.isUserExpanded() ? 180f : 0f);
                    } else {
                        boolean collapsed = PixelShadeView.isCompactCollapsed(exRow);
                        chev.setRotation(collapsed ? 0f : 180f);
                        setCompactBodyVisibility(exRow, textId, text2Id, line3Id, collapsed ? View.GONE : View.VISIBLE);
                    }
                    chev.bringToFront();
                } else if (existing != null) {
                    existing.setVisibility(View.GONE);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void styleNotifTree(View v, int latestId, int iconId, int titleId, int timeId,
                                       int textId, int text2Id, int infoId,
                                       int inbox0, int inbox1, int inbox2, int bigText,
                                       int actionsId, int actionDivId, int overflowDivId,
                                       int line1Id, int line3Id, int rightIconId,
                                       int contentId, int adaptiveId, int badgeSize, int badgePad,
                                       int iconLeft, int textLeft, boolean inActions) {
        if (v == null) return;
        int id = v.getId();

        if (id == actionDivId || id == overflowDivId) {
            v.setVisibility(View.GONE);
            return;
        }

        if (id == contentId) {
            if (v.getBackground() != null) v.setBackground(null);
        } else if (id == adaptiveId && v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View ch = vg.getChildAt(i);
                if (ch.getId() == View.NO_ID && ch.getBackground() instanceof ColorDrawable) {
                    ch.setBackground(null);
                    ch.setAlpha(0f);
                }
            }
        } else if (id == latestId) {
            if (v.getBackground() != null) v.setBackground(null);
            v.setMinimumHeight(0);
            int pl = dp(10), pt = dp(2), pr = dp(10), pb = dp(4);
            if (v.getPaddingLeft() != pl || v.getPaddingTop() != pt
                    || v.getPaddingRight() != pr || v.getPaddingBottom() != pb) {
                v.setPadding(pl, pt, pr, pb);
            }
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                v.setLayoutParams(lp);
            }
        } else if (id == rightIconId && v instanceof ImageView) {
            v.setVisibility(View.GONE);
        } else if (id == iconId && v instanceof ImageView) {
            String badgeTag = "mp_badge:" + sAccent + ":" + sAccentOn;
            if (!badgeTag.equals(v.getTag())) {
                GradientDrawable badge = new GradientDrawable();
                badge.setShape(GradientDrawable.OVAL);
                badge.setColor(sAccent);
                v.setBackground(badge);
                v.setPadding(badgePad, badgePad, badgePad, badgePad);
                ImageView iv = (ImageView) v;
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setColorFilter(sAccentOn, PorterDuff.Mode.SRC_IN);
                v.setTag(badgeTag);
            }
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                int tm = dp(6);
                if (mlp.width != badgeSize || mlp.height != badgeSize
                        || mlp.leftMargin != iconLeft || mlp.topMargin != tm) {
                    mlp.width = badgeSize;
                    mlp.height = badgeSize;
                    mlp.leftMargin = iconLeft;
                    mlp.setMarginStart(iconLeft);
                    mlp.topMargin = tm;
                    if (mlp instanceof FrameLayout.LayoutParams) {
                        ((FrameLayout.LayoutParams) mlp).gravity = Gravity.TOP | Gravity.START;
                    }
                    v.setLayoutParams(mlp);
                }
            }
        } else if (id == actionsId && v instanceof ViewGroup) {
            if (v.getBackground() != null) v.setBackground(null);
            v.setMinimumHeight(0);
            int pl = dp(10), pt = dp(4), pr = dp(10), pb = dp(10);
            if (v.getPaddingLeft() != pl || v.getPaddingTop() != pt
                    || v.getPaddingRight() != pr || v.getPaddingBottom() != pb) {
                v.setPadding(pl, pt, pr, pb);
            }
            if (v instanceof LinearLayout) {
                ((LinearLayout) v).setGravity(Gravity.CENTER_VERTICAL);
            }
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                int tm = dp(6);
                if (mlp.height != ViewGroup.LayoutParams.WRAP_CONTENT || mlp.topMargin != tm
                        || mlp.bottomMargin != 0 || mlp.leftMargin != 0) {
                    mlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    mlp.topMargin = tm;
                    mlp.bottomMargin = 0;
                    mlp.leftMargin = 0;
                    mlp.setMarginStart(0);
                    v.setLayoutParams(mlp);
                }
            }
            styleActionPills((ViewGroup) v, actionDivId, overflowDivId);
            return;
        } else if (inActions && v instanceof TextView) {
            return;
        } else if (id == titleId && v instanceof TextView) {
            TextView tv = (TextView) v;
            PixelFont.applyMedium(tv);
            tv.setTextColor(0xFFF4EFF4);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(14.5f));
            tv.setIncludeFontPadding(false);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            if (v.getParent() instanceof View && ((View) v.getParent()).getId() == line1Id) {
                tv.setMaxWidth(dp(104));
                ViewGroup.LayoutParams tlp = tv.getLayoutParams();
                if (tlp instanceof LinearLayout.LayoutParams) {
                    LinearLayout.LayoutParams lltp = (LinearLayout.LayoutParams) tlp;
                    if (lltp.width != ViewGroup.LayoutParams.WRAP_CONTENT || lltp.weight != 0f) {
                        lltp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                        lltp.weight = 0f;
                        tv.setLayoutParams(lltp);
                    }
                }
            }
        } else if ((id == textId || id == text2Id || id == infoId
                || id == inbox0 || id == inbox1 || id == inbox2 || id == bigText) && v instanceof TextView) {
            TextView tv = (TextView) v;
            PixelFont.applyRegular(tv);
            tv.setTextColor(0xFFC4BFCF);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.2f));
            tv.setIncludeFontPadding(false);
        } else if (id == timeId && v instanceof TextView) {
            TextView tv = (TextView) v;
            PixelFont.applyRegular(tv);
            tv.setTextColor(0xFF938E9E);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(10.5f));
            tv.setIncludeFontPadding(false);
            ViewGroup.LayoutParams tlp = tv.getLayoutParams();
            if (tlp instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams lltp = (LinearLayout.LayoutParams) tlp;
                int lm = dp(6);
                if (lltp.leftMargin != lm || lltp.rightMargin != 0 || lltp.weight != 0f) {
                    lltp.leftMargin = lm;
                    lltp.setMarginStart(lm);
                    lltp.rightMargin = 0;
                    lltp.setMarginEnd(0);
                    lltp.weight = 0f;
                    tv.setLayoutParams(lltp);
                }
            }
        } else if (id == line1Id || id == line3Id) {
            v.setMinimumHeight(0);
            if (id == line1Id) {
                int pe = dp(26);
                if (v.getPaddingRight() != pe) {
                    v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), pe, v.getPaddingBottom());
                }
            }
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                int tm = (id == line3Id) ? dp(2) : 0;
                if (mlp.topMargin != tm || mlp.bottomMargin != 0) {
                    mlp.topMargin = tm;
                    mlp.bottomMargin = 0;
                    v.setLayoutParams(mlp);
                }
            }
        }

        // Collapse KitKat's 64dp minHeight on text-column wrapper and align left margin with badge.
        if (v instanceof ViewGroup && id != contentId && id != latestId && id != actionsId) {
            v.setMinimumHeight(0);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams && v.getParent() instanceof View) {
                View parent = (View) v.getParent();
                int pid = parent.getId();
                if (pid == latestId) {
                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                    int tm = dp(2), bm = dp(2);
                    if (mlp.leftMargin > dp(34) || mlp.getMarginStart() > dp(34)) {
                        if (mlp.leftMargin != textLeft || mlp.topMargin != tm || mlp.bottomMargin != bm) {
                            mlp.leftMargin = textLeft;
                            mlp.setMarginStart(textLeft);
                            mlp.topMargin = tm;
                            mlp.bottomMargin = bm;
                            v.setLayoutParams(mlp);
                        }
                    }
                    if (v.getPaddingTop() > dp(12)) {
                        v.setPadding(v.getPaddingLeft(), dp(2), v.getPaddingRight(), dp(2));
                    }
                }
            }
        }

        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                styleNotifTree(vg.getChildAt(i), latestId, iconId, titleId, timeId,
                        textId, text2Id, infoId, inbox0, inbox1, inbox2, bigText,
                        actionsId, actionDivId, overflowDivId, line1Id, line3Id, rightIconId,
                        contentId, adaptiveId, badgeSize, badgePad, iconLeft, textLeft, inActions);
            }
        }
    }

    static boolean hasCollapsibleBody(View row) {
        if (row == null) return false;
        Resources sys = Resources.getSystem();
        int textId = sys.getIdentifier("text", "id", "android");
        int text2Id = sys.getIdentifier("text2", "id", "android");
        int line3Id = sys.getIdentifier("line3", "id", "android");
        return hasCollapsibleBody(row, textId, text2Id, line3Id);
    }

    private static boolean hasCollapsibleBody(View v, int textId, int text2Id, int line3Id) {
        if (v == null) return false;
        int id = v.getId();
        if ((id == textId || id == text2Id) && v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            if (cs != null && cs.length() > 0) return true;
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (hasCollapsibleBody(vg.getChildAt(i), textId, text2Id, line3Id)) return true;
            }
        }
        return false;
    }

    static void setCompactBodyVisibility(View row, int vis) {
        if (row == null) return;
        Resources sys = Resources.getSystem();
        int textId = sys.getIdentifier("text", "id", "android");
        int text2Id = sys.getIdentifier("text2", "id", "android");
        int line3Id = sys.getIdentifier("line3", "id", "android");
        setCompactBodyVisibility(row, textId, text2Id, line3Id, vis);
    }

    private static void setCompactBodyVisibility(View v, int textId, int text2Id, int line3Id, int vis) {
        if (v == null) return;
        int id = v.getId();
        if (id == textId || id == text2Id || id == line3Id) {
            if (id != line3Id && v instanceof TextView) {
                CharSequence cs = ((TextView) v).getText();
                if (cs == null || cs.length() == 0) {
                    v.setVisibility(View.GONE);
                    return;
                }
            }
            v.setVisibility(vis);
            if (id == line3Id) return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                setCompactBodyVisibility(vg.getChildAt(i), textId, text2Id, line3Id, vis);
            }
        }
    }

    private static void styleActionPills(ViewGroup actions, int actionDivId, int overflowDivId) {
        int count = actions.getChildCount();
        int btnCount = 0;
        for (int i = 0; i < count; i++) {
            View ch = actions.getChildAt(i);
            int cid = ch.getId();
            if (cid == actionDivId || cid == overflowDivId) {
                ch.setVisibility(View.GONE);
            } else if (ch instanceof TextView && ch.getVisibility() != View.GONE) {
                btnCount++;
            }
        }
        int idx = 0;
        for (int i = 0; i < count; i++) {
            View ch = actions.getChildAt(i);
            if (!(ch instanceof TextView) || ch.getVisibility() == View.GONE) continue;
            TextView tv = (TextView) ch;
            boolean primary = (idx == 0);
            tv.setCompoundDrawables(null, null, null, null);
            tv.setCompoundDrawablesRelative(null, null, null, null);
            tv.setCompoundDrawablePadding(0);
            PixelFont.applyMedium(tv);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.2f));
            tv.setAllCaps(false);
            tv.setIncludeFontPadding(false);
            tv.setSingleLine(true);
            tv.setMinWidth(0);
            tv.setMinHeight(0);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(8), 0, dp(8), 0);
            if (primary) {
                String tag = "mp_pill_pri:" + sAccent + ":" + sAccentOn;
                if (!tag.equals(tv.getTag())) {
                    tv.setTextColor(sAccentOn);
                    tv.setBackground(makePillBg(sAccent, blendWhite(sAccent, 0.20f)));
                    tv.setTag(tag);
                }
            } else {
                String tag = "mp_pill_sec";
                if (!tag.equals(tv.getTag())) {
                    tv.setTextColor(0xFFF4EFF4);
                    tv.setBackground(makePillBg(0xFF2B2933, 0xFF3E3A4B));
                    tv.setTag(tag);
                }
            }
            ViewGroup.LayoutParams lp = tv.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams llp = (LinearLayout.LayoutParams) lp;
                int gap = (idx < btnCount - 1) ? dp(6) : 0;
                int h = dp(32);
                if (llp.width != 0 || llp.height != h || llp.weight != 1f
                        || llp.leftMargin != 0 || llp.rightMargin != gap) {
                    llp.width = 0;
                    llp.height = h;
                    llp.weight = 1f;
                    llp.leftMargin = 0;
                    llp.setMarginStart(0);
                    llp.rightMargin = gap;
                    llp.setMarginEnd(gap);
                    tv.setLayoutParams(llp);
                }
            }
            idx++;
        }
    }

    private static StateListDrawable makePillBg(int normal, int pressed) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable p = new GradientDrawable();
        p.setColor(pressed);
        p.setCornerRadius(dpf(16f));
        GradientDrawable n = new GradientDrawable();
        n.setColor(normal);
        n.setCornerRadius(dpf(16f));
        s.addState(new int[] { android.R.attr.state_pressed }, p);
        s.addState(new int[] {}, n);
        return s;
    }

    private static int blendWhite(int col, float w) {
        float i = 1f - w;
        return Color.argb(0xFF,
                Math.round(Color.red(col) * i + 255f * w),
                Math.round(Color.green(col) * i + 255f * w),
                Math.round(Color.blue(col) * i + 255f * w));
    }
}
