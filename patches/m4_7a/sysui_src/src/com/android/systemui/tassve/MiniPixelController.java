package com.android.systemui.tassve;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.ScaleAnimation;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.systemui.statusbar.phone.PhoneStatusBar;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Milestone 4.7A Ground-Up Pixel Material 3 Notification Shade Controller:
 *  - Pure OLED #000000 backdrop with compact date/status header
 *  - Authentic 2-stage pull-down with 1:1 finger-tracked Stage 2 vertical expansion
 *  - Stage 1: 2x2 wide M3 pills (#1F1E25 inactive ZERO border, #D0BCFF active)
 *  - Stage 2: Thick full-height Brightness pill + full 2x4 QS grid + circular tonal footer
 *  - Official Google Material Symbols Rounded 24px icons
 *  - Notification row restyling (strips KitKat square gray box & icon plate)
 *  - Conditional flat M3 tonal "Clear all" pill strictly View.GONE when 0 clearable items
 *  - Pure custom Material 3 rounded modal dialogs (26dp #211F26, ZERO Holo divider line!)
 */
public final class MiniPixelController {
    private static final String KEY_QS_TILES = "tassve_qs_tiles";
    private static final String DEFAULT_TILES = "wifi,data,sound,rotate,bt,airplane,battery,settings";
    private static final String[] ALL_TILE_IDS = {
            "wifi", "data", "sound", "rotate", "bt", "airplane", "battery", "settings"
    };

    private static Context sCtx;
    private static PhoneStatusBar sBar;
    private static float sDensity = 0.75f;
    private static int sAccentColor = 0xFFD0BCFF;
    private static int sAccentOnColor = 0xFF381E72;

    private static LinearLayout sQsHost;
    private static LinearLayout sFooterHost;
    private static TextView sHeaderStatus;
    private static LinearLayout sStage1Container;
    private static FrameLayout sBrightSlot;
    private static BrightnessPillView sBrightPill;
    private static FrameLayout sStage2Slot;
    private static LinearLayout sStage2Container;
    private static TextView sClearPill;
    private static View sNotifScroll;
    private static ViewGroup sPileView;

    private static boolean sExpanded = false;
    private static float sExpandFrac = 0f;
    private static ValueAnimator sExpandAnim;
    private static int sBrightTargetH = 28;
    private static int sStage2TargetH = 68;

    private static boolean sHasClearable = false;
    private static int sBatteryPct = 50;
    private static boolean sBatteryCharging = false;
    private static List<String> sTileOrder = new ArrayList<String>();
    private static final List<TileViews> sTileViews = new ArrayList<TileViews>();

    // 1:1 finger-tracked Stage 2 drag state
    private static float sTouchStartY = 0f;
    private static float sTouchStartFrac = 0f;
    private static boolean sDraggingStage2 = false;
    private static int sTouchSlop = 6;

    private static final class TileViews {
        String id;
        LinearLayout pill;
        ImageView icon;
        TextView title;
        TextView sub;
    }

    private static int dp(float v) {
        return Math.max(1, Math.round(v * sDensity));
    }

    private static float dpf(float v) {
        return v * sDensity;
    }

    public static void attach(PhoneStatusBar bar) {
        if (bar == null || bar.mNotificationPanel == null) return;
        sBar = bar;
        View panel = bar.mNotificationPanel;
        sCtx = panel.getContext();
        sDensity = sCtx.getResources().getDisplayMetrics().density;
        if (sDensity <= 0f) sDensity = 0.75f;
        sTouchSlop = ViewConfiguration.get(sCtx).getScaledTouchSlop();

        int qsId = resId("mp_qs_host", "id");
        int ftId = resId("mp_footer_host", "id");
        int hsId = resId("mp_header_status", "id");
        int scId = resId("scroll", "id");
        int pileId = resId("latestItems", "id");
        int dateId = resId("date", "id");
        if (qsId == 0 || ftId == 0) return;

        sQsHost = (LinearLayout) panel.findViewById(qsId);
        sFooterHost = (LinearLayout) panel.findViewById(ftId);
        sHeaderStatus = hsId != 0 ? (TextView) panel.findViewById(hsId) : null;
        sNotifScroll = scId != 0 ? panel.findViewById(scId) : null;
        sPileView = pileId != 0 ? (ViewGroup) panel.findViewById(pileId) : null;
        if (sQsHost == null || sFooterHost == null) return;

        // Style header date with Google Sans Medium
        View dateView = dateId != 0 ? panel.findViewById(dateId) : null;
        if (dateView instanceof TextView) {
            TextView dt = (TextView) dateView;
            PixelFont.applyMedium(dt);
            dt.setTextColor(0xFFF4EFF4);
            dt.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(13.5f));
        }
        if (sHeaderStatus != null) {
            PixelFont.applyRegular(sHeaderStatus);
            sHeaderStatus.setTextColor(0xFFB5B0C0);
            sHeaderStatus.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
        }

        // Attach 1:1 finger-tracked Stage 2 drag gesture
        attachStage2Gesture(panel);

        // Register receivers for live theme & hardware state
        try {
            IntentFilter f = new IntentFilter();
            f.addAction("com.tassve.ACTION_THEME_CHANGED");
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
            f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
            f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
            f.addAction("android.bluetooth.adapter.action.STATE_CHANGED");
            Intent sticky = sCtx.registerReceiver(new MiniPixelReceiver(), f);
            if (sticky != null) updateBattery(sticky);
        } catch (Throwable ignored) {
        }

        loadTileOrder();
        buildShadeUi();
        applyTheme();
        updateHeaderStatus();
        applyExpandProgress(0f);
        updateClearAllVisibility();
    }

    private static void attachStage2Gesture(View panel) {
        final View.OnTouchListener dragListener = new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int act = ev.getActionMasked();
                float dragRange = Math.max(dp(90), sBrightTargetH + sStage2TargetH);
                switch (act) {
                    case MotionEvent.ACTION_DOWN:
                        sTouchStartY = ev.getRawY();
                        sTouchStartFrac = sExpandFrac;
                        sDraggingStage2 = false;
                        break;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = ev.getRawY() - sTouchStartY;
                        if (!sDraggingStage2) {
                            boolean pullDown = (!sExpanded && dy > sTouchSlop * 1.4f);
                            boolean pullUp = (sExpanded && dy < -sTouchSlop * 1.4f
                                    && (sNotifScroll == null || sNotifScroll.getScrollY() <= 0));
                            if (pullDown || pullUp) {
                                sDraggingStage2 = true;
                                if (sExpandAnim != null) sExpandAnim.cancel();
                            }
                        }
                        if (sDraggingStage2) {
                            float next = clamp01(sTouchStartFrac + dy / dragRange);
                            applyExpandProgress(next);
                            return true;
                        }
                        break;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (sDraggingStage2) {
                            sDraggingStage2 = false;
                            boolean target = (sTouchStartFrac < 0.5f)
                                    ? (sExpandFrac >= 0.25f)
                                    : (sExpandFrac > 0.72f);
                            setExpanded(target);
                            return true;
                        }
                        break;
                }
                return false;
            }
        };
        panel.setOnTouchListener(dragListener);
        sQsHost.setOnTouchListener(dragListener);
        sFooterHost.setOnTouchListener(dragListener);
    }

    private static void loadTileOrder() {
        sTileOrder.clear();
        try {
            String raw = Settings.System.getString(sCtx.getContentResolver(), KEY_QS_TILES);
            if (raw != null && raw.trim().length() > 0) {
                for (String p : raw.split(",")) {
                    String id = p.trim().toLowerCase();
                    if (isValidTile(id) && !sTileOrder.contains(id)) {
                        sTileOrder.add(id);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (sTileOrder.isEmpty()) {
            sTileOrder.addAll(Arrays.asList(DEFAULT_TILES.split(",")));
        }
    }

    private static boolean isValidTile(String id) {
        for (String t : ALL_TILE_IDS) {
            if (t.equals(id)) return true;
        }
        return false;
    }

    private static void saveTileOrder() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sTileOrder.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(sTileOrder.get(i));
        }
        try {
            Settings.System.putString(sCtx.getContentResolver(), KEY_QS_TILES, sb.toString());
        } catch (Throwable ignored) {
        }
    }

    private static void buildShadeUi() {
        if (sQsHost == null || sFooterHost == null) return;
        sQsHost.removeAllViews();
        sFooterHost.removeAllViews();
        sTileViews.clear();

        sQsHost.setPadding(dp(10), dp(4), dp(10), dp(4));

        int pillH = dp(38);
        int rowGap = dp(6);
        int brightH = dp(28);
        int brightGap = dp(8);
        sBrightTargetH = brightH + brightGap;

        // Stage 2: Thick full-height Brightness pill slider slot (animates 0 -> brightTargetH)
        sBrightSlot = new FrameLayout(sCtx);
        sBrightSlot.setClipChildren(true);
        sBrightPill = new BrightnessPillView(sCtx);
        FrameLayout.LayoutParams bpLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, brightH, Gravity.TOP);
        sBrightSlot.addView(sBrightPill, bpLp);
        sQsHost.addView(sBrightSlot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        // Stage 1: top 2x2 wide M3 pills
        sStage1Container = new LinearLayout(sCtx);
        sStage1Container.setOrientation(LinearLayout.VERTICAL);
        sQsHost.addView(sStage1Container, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Stage 2: rows 2+ slot (animates 0 -> sStage2TargetH)
        sStage2Slot = new FrameLayout(sCtx);
        sStage2Slot.setClipChildren(true);
        sStage2Container = new LinearLayout(sCtx);
        sStage2Container.setOrientation(LinearLayout.VERTICAL);
        sStage2Slot.addView(sStage2Container, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        sQsHost.addView(sStage2Slot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        int stage2RowCount = 0;
        for (int i = 0; i < sTileOrder.size(); i += 2) {
            LinearLayout row = new LinearLayout(sCtx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, pillH);
            rLp.bottomMargin = rowGap;

            TileViews left = createTile(sTileOrder.get(i), pillH);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lLp.rightMargin = rowGap;
            row.addView(left.pill, lLp);
            sTileViews.add(left);

            if (i + 1 < sTileOrder.size()) {
                TileViews right = createTile(sTileOrder.get(i + 1), pillH);
                LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                row.addView(right.pill, rtLp);
                sTileViews.add(right);
            } else {
                row.addView(new View(sCtx), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }

            if (i < 4) {
                sStage1Container.addView(row, rLp);
            } else {
                sStage2Container.addView(row, rLp);
                stage2RowCount++;
            }
        }
        sStage2TargetH = Math.max(0, stage2RowCount * (pillH + rowGap));

        // Clean circular tonal footer (Settings / Edit / Power) + conditional flat M3 Clear all pill
        sFooterHost.setOrientation(LinearLayout.HORIZONTAL);
        sFooterHost.setGravity(Gravity.CENTER_VERTICAL);
        sFooterHost.setPadding(dp(10), dp(4), dp(10), dp(10));

        sFooterHost.addView(createCircleBtn("mp_ic_settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                launchSettings(Settings.ACTION_SETTINGS);
            }
        }));
        sFooterHost.addView(new View(sCtx), new LinearLayout.LayoutParams(dp(8), 1));

        sFooterHost.addView(createCircleBtn("mp_ic_edit", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                showQsEditorDialog();
            }
        }));
        sFooterHost.addView(new View(sCtx), new LinearLayout.LayoutParams(dp(8), 1));

        sFooterHost.addView(createCircleBtn("mp_ic_power", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                try {
                    PowerManager pm = (PowerManager) sCtx.getSystemService(Context.POWER_SERVICE);
                    if (pm != null) pm.goToSleep(SystemClock.uptimeMillis());
                } catch (Throwable ignored) {
                }
            }
        }));

        sFooterHost.addView(new View(sCtx), new LinearLayout.LayoutParams(0, 1, 1f));

        sClearPill = new TextView(sCtx);
        sClearPill.setText("Clear all");
        PixelFont.applyMedium(sClearPill);
        sClearPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12));
        sClearPill.setGravity(Gravity.CENTER);
        sClearPill.setPadding(dp(16), 0, dp(16), 0);
        sClearPill.setVisibility(View.GONE);
        sClearPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                if (sBar != null && sBar.mClearButton != null) {
                    sBar.mClearButton.performClick();
                }
                v.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        updateClearAllVisibility();
                    }
                }, 140);
            }
        });
        sFooterHost.addView(sClearPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));

        updateClearAllVisibility();
    }

    private static ImageView createCircleBtn(String iconName, View.OnClickListener click) {
        ImageView iv = new ImageView(sCtx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(8), dp(8), dp(8), dp(8));
        int id = resId(iconName, "drawable");
        if (id != 0) iv.setImageResource(id);
        iv.setColorFilter(0xFFF4EFF4, PorterDuff.Mode.SRC_IN);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF2B2933);
        iv.setBackground(bg);
        iv.setOnClickListener(click);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
        return iv;
    }

    private static TileViews createTile(final String id, int pillH) {
        final TileViews tv = new TileViews();
        tv.id = id;
        tv.pill = new LinearLayout(sCtx);
        tv.pill.setOrientation(LinearLayout.HORIZONTAL);
        tv.pill.setGravity(Gravity.CENTER_VERTICAL);
        tv.pill.setPadding(dp(10), 0, dp(10), 0);

        tv.icon = new ImageView(sCtx);
        tv.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(17), dp(17));
        iLp.rightMargin = dp(8);
        tv.pill.addView(tv.icon, iLp);

        LinearLayout texts = new LinearLayout(sCtx);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(Gravity.CENTER_VERTICAL);

        tv.title = new TextView(sCtx);
        PixelFont.applyMedium(tv.title);
        tv.title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.3f));
        tv.title.setSingleLine(true);
        tv.title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tv.title);

        tv.sub = new TextView(sCtx);
        PixelFont.applyRegular(tv.sub);
        tv.sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(9.4f));
        tv.sub.setSingleLine(true);
        tv.sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = -dp(0.5f);
        texts.addView(tv.sub, subLp);

        tv.pill.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tv.pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                onTileClick(id);
            }
        });
        tv.pill.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onTileLongClick(id);
                return true;
            }
        });
        return tv;
    }

    public static void resetCollapsed() {
        sExpanded = false;
        if (sExpandAnim != null) {
            sExpandAnim.cancel();
            sExpandAnim = null;
        }
        applyExpandProgress(0f);
    }

    public static void setExpanded(boolean expanded) {
        sExpanded = expanded;
        if (sQsHost == null) return;
        if (expanded && sBrightPill != null) {
            sBrightPill.syncFromSettings();
        }
        updateClearAllVisibility();
        refreshTiles();
        updateHeaderStatus();

        final float target = expanded ? 1f : 0f;
        if (sExpandAnim != null) sExpandAnim.cancel();
        if (Math.abs(sExpandFrac - target) < 0.01f) {
            applyExpandProgress(target);
            return;
        }
        sExpandAnim = ValueAnimator.ofFloat(sExpandFrac, target);
        sExpandAnim.setDuration(240);
        sExpandAnim.setInterpolator(new DecelerateInterpolator(2.2f));
        sExpandAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                applyExpandProgress(((Float) animation.getAnimatedValue()).floatValue());
            }
        });
        sExpandAnim.start();
    }

    private static void applyExpandProgress(float frac) {
        sExpandFrac = clamp01(frac);
        if (sBrightSlot != null) {
            ViewGroup.LayoutParams lp = sBrightSlot.getLayoutParams();
            int h = Math.round(sBrightTargetH * sExpandFrac);
            if (lp.height != h) {
                lp.height = h;
                sBrightSlot.setLayoutParams(lp);
            }
            sBrightSlot.setAlpha(sExpandFrac);
            sBrightSlot.setVisibility(sExpandFrac > 0.01f ? View.VISIBLE : View.GONE);
        }
        if (sStage2Slot != null) {
            ViewGroup.LayoutParams lp = sStage2Slot.getLayoutParams();
            int h = Math.round(sStage2TargetH * sExpandFrac);
            if (lp.height != h) {
                lp.height = h;
                sStage2Slot.setLayoutParams(lp);
            }
            sStage2Slot.setAlpha(sExpandFrac);
            sStage2Slot.setVisibility(sExpandFrac > 0.01f ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Driven directly by PhoneStatusBar.setAreThereNotifications() via
     * NotificationData.hasClearableItems().
     */
    public static void setHasClearable(boolean hasClearable) {
        sHasClearable = hasClearable;
        updateClearAllVisibility();
    }

    public static void updateClearAllVisibility() {
        if (sClearPill == null) return;
        int targetVis = sHasClearable ? View.VISIBLE : View.GONE;
        if (sClearPill.getVisibility() != targetVis) {
            sClearPill.setVisibility(targetVis);
            if (sHasClearable) {
                sClearPill.setAlpha(0f);
                sClearPill.animate().alpha(1f).setDuration(160).start();
            }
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
            int contentId = resId("content", "id");
            int badgeSize = dp(34);
            int badgePad = dp(7);
            int iconLeft = dp(10);
            int textLeft = dp(52);
            styleNotifTree(row, latestId, iconId, titleId, timeId,
                    textId, text2Id, infoId, inbox0, inbox1, inbox2, bigText,
                    contentId, badgeSize, badgePad, iconLeft, textLeft);
        } catch (Throwable ignored) {
        }
    }

    private static void styleNotifTree(View v, int latestId, int iconId, int titleId, int timeId,
                                       int textId, int text2Id, int infoId,
                                       int inbox0, int inbox1, int inbox2, int bigText,
                                       int contentId, int badgeSize, int badgePad,
                                       int iconLeft, int textLeft) {
        if (v == null) return;
        int id = v.getId();

        // Keep LatestItemView (@id/content) rounded 18dp #1C1B22 card background, strip everything inside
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

        // Shift main text LinearLayout right beside the circular icon badge inside notification_template_*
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

    public static void applyTheme() {
        if (sCtx == null) return;
        sAccentColor = loadColor("tassve_accent_color", 0xFFD0BCFF);
        sAccentOnColor = loadColor("tassve_accent_on_color", 0xFF381E72);
        if (sBrightPill != null) sBrightPill.setColors(sAccentColor, sAccentOnColor);
        if (sClearPill != null) {
            GradientDrawable cb = new GradientDrawable();
            cb.setColor(0xFF2B2933);
            cb.setCornerRadius(dp(16));
            sClearPill.setBackground(cb);
            sClearPill.setTextColor(sAccentColor);
        }
        refreshTiles();
        updateClearAllVisibility();
    }

    public static void updateBattery(Intent intent) {
        if (intent == null) return;
        int lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (lvl >= 0 && scale > 0) sBatteryPct = Math.round(lvl * 100f / scale);
        sBatteryCharging = (st == BatteryManager.BATTERY_STATUS_CHARGING
                || st == BatteryManager.BATTERY_STATUS_FULL);
        updateHeaderStatus();
        refreshTiles();
    }

    private static void updateHeaderStatus() {
        if (sHeaderStatus == null) return;
        String net = getMobileDataEnabled() ? "3G · " : "";
        String chg = sBatteryCharging ? "Charging · " : "";
        sHeaderStatus.setText(net + chg + sBatteryPct + "%");
    }

    public static void refreshTiles() {
        if (sCtx == null) return;
        for (TileViews tv : sTileViews) {
            bindTileState(tv);
        }
    }

    private static void bindTileState(TileViews tv) {
        String id = tv.id;
        String title = "";
        String sub = "";
        String icon = "mp_ic_settings";
        boolean active = false;

        if ("wifi".equals(id)) {
            title = "Internet";
            boolean hasNic = new File("/sys/class/net/wlan0").exists();
            WifiManager wm = (WifiManager) sCtx.getSystemService(Context.WIFI_SERVICE);
            if (!hasNic) {
                sub = "No Wi-Fi";
                icon = "mp_ic_wifi_off";
                active = false;
            } else if (wm != null && wm.isWifiEnabled()) {
                sub = "On";
                icon = "mp_ic_wifi";
                active = true;
            } else {
                sub = "Off";
                icon = "mp_ic_wifi_off";
                active = false;
            }
        } else if ("data".equals(id)) {
            title = "Mobile data";
            boolean on = getMobileDataEnabled();
            sub = on ? "3G Active" : "Off";
            icon = on ? "mp_ic_data" : "mp_ic_data_off";
            active = on;
        } else if ("sound".equals(id)) {
            title = "Sound";
            AudioManager am = (AudioManager) sCtx.getSystemService(Context.AUDIO_SERVICE);
            int mode = am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
            if (mode == AudioManager.RINGER_MODE_VIBRATE) {
                sub = "Vibrate";
                icon = "mp_ic_sound_vibrate";
                active = true;
            } else if (mode == AudioManager.RINGER_MODE_SILENT) {
                sub = "Silent";
                icon = "mp_ic_sound_silent";
                active = false;
            } else {
                sub = "Ring";
                icon = "mp_ic_sound_on";
                active = true;
            }
        } else if ("rotate".equals(id)) {
            title = "Auto-rotate";
            boolean on = Settings.System.getInt(sCtx.getContentResolver(),
                    Settings.System.ACCELEROMETER_ROTATION, 0) != 0;
            sub = on ? "On" : "Locked";
            icon = on ? "mp_ic_rotate" : "mp_ic_rotate_off";
            active = on;
        } else if ("bt".equals(id)) {
            title = "Bluetooth";
            BluetoothAdapter ba = safeBtAdapter();
            if (ba == null) {
                sub = "Unavailable";
                icon = "mp_ic_bt_off";
                active = false;
            } else if (ba.isEnabled()) {
                int bonded = 0;
                try {
                    Set<BluetoothDevice> set = ba.getBondedDevices();
                    bonded = set != null ? set.size() : 0;
                } catch (Throwable ignored) {
                }
                sub = bonded > 0 ? bonded + " paired" : "On";
                icon = "mp_ic_bt";
                active = true;
            } else {
                sub = "Off";
                icon = "mp_ic_bt_off";
                active = false;
            }
        } else if ("airplane".equals(id)) {
            title = "Airplane";
            boolean on = Settings.Global.getInt(sCtx.getContentResolver(),
                    Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
            sub = on ? "On" : "Off";
            icon = "mp_ic_airplane";
            active = on;
        } else if ("battery".equals(id)) {
            title = "Battery";
            sub = (sBatteryCharging ? "Charging " : "") + sBatteryPct + "%";
            icon = sBatteryCharging ? "mp_ic_battery_chg" : "mp_ic_battery";
            active = sBatteryCharging;
        } else if ("settings".equals(id)) {
            title = "Settings";
            sub = "System";
            icon = "mp_ic_settings";
            active = false;
        }

        tv.title.setText(title);
        tv.sub.setText(sub);
        int iconRes = resId(icon, "drawable");
        if (iconRes != 0) tv.icon.setImageResource(iconRes);

        // ZERO border on inactive pills! Pure M3 tonal #1F1E25 vs vibrant #D0BCFF active fill
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(19));
        if (active) {
            bg.setColor(sAccentColor);
            tv.title.setTextColor(sAccentOnColor);
            tv.sub.setTextColor((sAccentOnColor & 0x00FFFFFF) | 0xCC000000);
            tv.icon.setColorFilter(sAccentOnColor, PorterDuff.Mode.SRC_IN);
        } else {
            bg.setColor(0xFF1F1E25);
            tv.title.setTextColor(0xFFF4EFF4);
            tv.sub.setTextColor(0xFF9C96A8);
            tv.icon.setColorFilter(0xFFF4EFF4, PorterDuff.Mode.SRC_IN);
        }
        tv.pill.setBackground(bg);
    }

    private static void onTileClick(String id) {
        if ("wifi".equals(id)) {
            boolean hasNic = new File("/sys/class/net/wlan0").exists();
            WifiManager wm = (WifiManager) sCtx.getSystemService(Context.WIFI_SERVICE);
            if (!hasNic) {
                Toast.makeText(sCtx, "No Wi-Fi hardware (emulator eth0)", Toast.LENGTH_SHORT).show();
            } else if (wm != null) {
                boolean ok = wm.setWifiEnabled(!wm.isWifiEnabled());
                if (!ok) Toast.makeText(sCtx, "Wi-Fi toggle unavailable", Toast.LENGTH_SHORT).show();
            }
        } else if ("data".equals(id)) {
            if (!setMobileDataEnabled(!getMobileDataEnabled())) {
                launchSettings(Settings.ACTION_DATA_ROAMING_SETTINGS);
            }
            updateHeaderStatus();
        } else if ("sound".equals(id)) {
            AudioManager am = (AudioManager) sCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int cur = am.getRingerMode();
                int next = (cur == AudioManager.RINGER_MODE_NORMAL) ? AudioManager.RINGER_MODE_VIBRATE
                        : (cur == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT
                        : AudioManager.RINGER_MODE_NORMAL);
                am.setRingerMode(next);
            }
        } else if ("rotate".equals(id)) {
            int cur = Settings.System.getInt(sCtx.getContentResolver(),
                    Settings.System.ACCELEROMETER_ROTATION, 0);
            try {
                Settings.System.putInt(sCtx.getContentResolver(),
                        Settings.System.ACCELEROMETER_ROTATION, cur == 0 ? 1 : 0);
            } catch (Throwable ignored) {
            }
        } else if ("bt".equals(id)) {
            showBluetoothQuickDialog();
            return;
        } else if ("airplane".equals(id)) {
            int cur = Settings.Global.getInt(sCtx.getContentResolver(),
                    Settings.Global.AIRPLANE_MODE_ON, 0);
            boolean next = (cur == 0);
            try {
                Settings.Global.putInt(sCtx.getContentResolver(),
                        Settings.Global.AIRPLANE_MODE_ON, next ? 1 : 0);
                Intent bi = new Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED);
                bi.putExtra("state", next);
                sCtx.sendBroadcast(bi);
            } catch (Throwable ignored) {
            }
        } else if ("battery".equals(id)) {
            launchSettings(Intent.ACTION_POWER_USAGE_SUMMARY);
            return;
        } else if ("settings".equals(id)) {
            launchSettings(Settings.ACTION_SETTINGS);
            return;
        }
        refreshTiles();
    }

    private static void onTileLongClick(String id) {
        if ("wifi".equals(id)) launchSettings(Settings.ACTION_WIFI_SETTINGS);
        else if ("bt".equals(id)) launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
        else if ("data".equals(id)) launchSettings(Settings.ACTION_DATA_ROAMING_SETTINGS);
        else if ("sound".equals(id)) launchSettings(Settings.ACTION_SOUND_SETTINGS);
        else if ("rotate".equals(id)) launchSettings(Settings.ACTION_DISPLAY_SETTINGS);
        else if ("airplane".equals(id)) launchSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
        else if ("battery".equals(id)) launchSettings(Intent.ACTION_POWER_USAGE_SUMMARY);
        else showQsEditorDialog();
    }

    private static Dialog buildM3Modal(LinearLayout outCard) {
        Dialog d = new Dialog(sCtx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setType(WindowManager.LayoutParams.TYPE_STATUS_BAR_PANEL);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.62f;
            w.setAttributes(lp);
        }
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(0xFF211F26);
        cBg.setCornerRadius(dp(26));
        outCard.setOrientation(LinearLayout.VERTICAL);
        outCard.setPadding(dp(18), dp(18), dp(18), dp(16));
        outCard.setBackground(cBg);
        return d;
    }

    private static void showM3Animated(Dialog d, LinearLayout card) {
        d.setContentView(card);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(dp(276), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        d.show();
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator(2.2f))
                .start();
    }

    private static TextView createPillBtn(String text, boolean filled, View.OnClickListener click) {
        TextView btn = new TextView(sCtx);
        btn.setText(text);
        PixelFont.applyMedium(btn);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(16), 0, dp(16), 0);
        btn.setMinimumHeight(dp(34));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(17));
        if (filled) {
            bg.setColor(sAccentColor);
            btn.setTextColor(sAccentOnColor);
        } else {
            bg.setColor(0xFF2B2933);
            btn.setTextColor(sAccentColor);
        }
        btn.setBackground(bg);
        btn.setOnClickListener(click);
        return btn;
    }

    /**
     * Pure Material 3 Bluetooth Quick Modal (ZERO Holo divider line, 26dp #211F26 card).
     */
    private static void showBluetoothQuickDialog() {
        try {
            LinearLayout card = new LinearLayout(sCtx);
            final Dialog d = buildM3Modal(card);
            final BluetoothAdapter ba = safeBtAdapter();

            LinearLayout header = new LinearLayout(sCtx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(sCtx);
            title.setText("Bluetooth");
            PixelFont.applyMedium(title);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(16.5f));
            title.setTextColor(0xFFF4EFF4);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView toggle = new TextView(sCtx);
            PixelFont.applyMedium(toggle);
            toggle.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
            toggle.setGravity(Gravity.CENTER);
            toggle.setPadding(dp(14), 0, dp(14), 0);
            toggle.setMinHeight(dp(28));
            final Runnable syncToggle = new Runnable() {
                @Override
                public void run() {
                    boolean on = (ba != null && ba.isEnabled());
                    toggle.setText(ba == null ? "N/A" : (on ? "On" : "Off"));
                    GradientDrawable tBg = new GradientDrawable();
                    tBg.setCornerRadius(dp(14));
                    tBg.setColor(on ? sAccentColor : 0xFF2B2933);
                    toggle.setBackground(tBg);
                    toggle.setTextColor(on ? sAccentOnColor : 0xFFB5B0C0);
                }
            };
            syncToggle.run();
            toggle.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (ba == null) {
                        Toast.makeText(sCtx, "No Bluetooth adapter on this device", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (ba.isEnabled()) ba.disable();
                    else ba.enable();
                    v.postDelayed(syncToggle, 200);
                    refreshTiles();
                }
            });
            header.addView(toggle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));
            card.addView(header);

            // Body spacing without any Holo divider line!
            LinearLayout body = new LinearLayout(sCtx);
            body.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = dp(12);
            bLp.bottomMargin = dp(14);

            if (ba == null) {
                TextView empty = new TextView(sCtx);
                PixelFont.applyRegular(empty);
                empty.setText("No Bluetooth adapter detected on this emulator. Works with real BT hardware on GT-S5570I.");
                empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                empty.setLineSpacing(dpf(2), 1.0f);
                empty.setTextColor(0xFFB5B0C0);
                body.addView(empty);
            } else if (!ba.isEnabled()) {
                TextView offMsg = new TextView(sCtx);
                PixelFont.applyRegular(offMsg);
                offMsg.setText("Turn on Bluetooth to see paired devices.");
                offMsg.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                offMsg.setTextColor(0xFFB5B0C0);
                body.addView(offMsg);
            } else {
                Set<BluetoothDevice> bonded = ba.getBondedDevices();
                if (bonded == null || bonded.isEmpty()) {
                    TextView none = new TextView(sCtx);
                    PixelFont.applyRegular(none);
                    none.setText("No paired devices yet.");
                    none.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                    none.setTextColor(0xFFB5B0C0);
                    body.addView(none);
                } else {
                    for (BluetoothDevice dev : bonded) {
                        TextView row = new TextView(sCtx);
                        PixelFont.applyMedium(row);
                        String nm = dev.getName();
                        row.setText((nm != null && nm.length() > 0 ? nm : dev.getAddress()) + " · Paired");
                        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.5f));
                        row.setTextColor(0xFFF4EFF4);
                        row.setPadding(dp(12), dp(10), dp(12), dp(10));
                        GradientDrawable rBg = new GradientDrawable();
                        rBg.setColor(0xFF2B2933);
                        rBg.setCornerRadius(dp(14));
                        row.setBackground(rBg);
                        row.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                d.dismiss();
                                launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
                            }
                        });
                        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rl.bottomMargin = dp(6);
                        body.addView(row, rl);
                    }
                }
            }
            card.addView(body, bLp);

            LinearLayout actions = new LinearLayout(sCtx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            TextView pairBtn = createPillBtn("Pair new", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    d.dismiss();
                    launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
                }
            });
            actions.addView(pairBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            actions.addView(new View(sCtx), new LinearLayout.LayoutParams(dp(8), 1));
            TextView doneBtn = createPillBtn("Done", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    d.dismiss();
                }
            });
            actions.addView(doneBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            card.addView(actions);

            showM3Animated(d, card);
        } catch (Throwable t) {
            launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
        }
    }

    /**
     * Pure Material 3 QS Tile Editor Modal (ZERO Holo divider line, Material Symbols arrows).
     */
    private static void showQsEditorDialog() {
        try {
            LinearLayout card = new LinearLayout(sCtx);
            final Dialog d = buildM3Modal(card);

            TextView title = new TextView(sCtx);
            title.setText("Edit Quick Settings");
            PixelFont.applyMedium(title);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(16.5f));
            title.setTextColor(0xFFF4EFF4);
            card.addView(title);

            TextView hint = new TextView(sCtx);
            PixelFont.applyRegular(hint);
            hint.setText("First 4 tiles appear in Stage 1 peek");
            hint.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11));
            hint.setTextColor(0xFFB5B0C0);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.topMargin = dp(3);
            hLp.bottomMargin = dp(12);
            card.addView(hint, hLp);

            ScrollView sv = new ScrollView(sCtx);
            sv.setVerticalScrollBarEnabled(false);
            final LinearLayout list = new LinearLayout(sCtx);
            list.setOrientation(LinearLayout.VERTICAL);
            sv.addView(list);
            card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(216)));

            final Runnable[] rebuilder = new Runnable[1];
            rebuilder[0] = new Runnable() {
                @Override
                public void run() {
                    list.removeAllViews();
                    for (int i = 0; i < sTileOrder.size(); i++) {
                        final int idx = i;
                        String id = sTileOrder.get(i);
                        boolean inPeek = (i < 4);

                        LinearLayout row = new LinearLayout(sCtx);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(dp(12), dp(6), dp(6), dp(6));
                        GradientDrawable rBg = new GradientDrawable();
                        rBg.setColor(inPeek ? 0xFF2D283E : 0xFF2B2933);
                        rBg.setCornerRadius(dp(16));
                        row.setBackground(rBg);

                        View dot = new View(sCtx);
                        GradientDrawable dBg = new GradientDrawable();
                        dBg.setShape(GradientDrawable.OVAL);
                        dBg.setColor(inPeek ? sAccentColor : 0xFF6E697A);
                        dot.setBackground(dBg);
                        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
                        dotLp.rightMargin = dp(10);
                        row.addView(dot, dotLp);

                        TextView lbl = new TextView(sCtx);
                        PixelFont.applyMedium(lbl);
                        lbl.setText(tileLabel(id));
                        lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.2f));
                        lbl.setTextColor(inPeek ? sAccentColor : 0xFFF4EFF4);
                        row.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        if (i > 0) {
                            ImageView up = createEditorIconBtn("mp_ic_up", new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    String tmp = sTileOrder.remove(idx);
                                    sTileOrder.add(idx - 1, tmp);
                                    saveTileOrder();
                                    rebuilder[0].run();
                                }
                            });
                            row.addView(up);
                        }
                        if (i < sTileOrder.size() - 1) {
                            ImageView dn = createEditorIconBtn("mp_ic_down", new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    String tmp = sTileOrder.remove(idx);
                                    sTileOrder.add(idx + 1, tmp);
                                    saveTileOrder();
                                    rebuilder[0].run();
                                }
                            });
                            row.addView(dn);
                        }

                        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
                        rl.bottomMargin = dp(5);
                        list.addView(row, rl);
                    }
                }
            };
            rebuilder[0].run();

            LinearLayout actions = new LinearLayout(sCtx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.topMargin = dp(12);
            TextView done = createPillBtn("Done", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    buildShadeUi();
                    applyTheme();
                    applyExpandProgress(1f);
                    sExpanded = true;
                    d.dismiss();
                }
            });
            actions.addView(done, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
            card.addView(actions, aLp);

            showM3Animated(d, card);
        } catch (Throwable ignored) {
        }
    }

    private static ImageView createEditorIconBtn(String iconName, View.OnClickListener click) {
        ImageView iv = new ImageView(sCtx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(4), dp(4), dp(4), dp(4));
        int id = resId(iconName, "drawable");
        if (id != 0) iv.setImageResource(id);
        iv.setColorFilter(sAccentColor, PorterDuff.Mode.SRC_IN);
        iv.setOnClickListener(click);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(26)));
        return iv;
    }

    private static String tileLabel(String id) {
        if ("wifi".equals(id)) return "Internet";
        if ("data".equals(id)) return "Mobile data";
        if ("sound".equals(id)) return "Sound";
        if ("rotate".equals(id)) return "Auto-rotate";
        if ("bt".equals(id)) return "Bluetooth";
        if ("airplane".equals(id)) return "Airplane";
        if ("battery".equals(id)) return "Battery";
        return "Settings";
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static BluetoothAdapter safeBtAdapter() {
        try {
            return BluetoothAdapter.getDefaultAdapter();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean getMobileDataEnabled() {
        try {
            ConnectivityManager cm = (ConnectivityManager) sCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Method m = ConnectivityManager.class.getDeclaredMethod("getMobileDataEnabled");
            m.setAccessible(true);
            return Boolean.TRUE.equals(m.invoke(cm));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean setMobileDataEnabled(boolean enabled) {
        try {
            ConnectivityManager cm = (ConnectivityManager) sCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Method m = ConnectivityManager.class.getDeclaredMethod("setMobileDataEnabled", boolean.class);
            m.setAccessible(true);
            m.invoke(cm, enabled);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void launchSettings(String action) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            sCtx.startActivity(i);
            if (sBar != null) sBar.animateCollapsePanels();
        } catch (Throwable ignored) {
        }
    }

    private static void pulse(View v) {
        try {
            ScaleAnimation sa = new ScaleAnimation(1f, 0.94f, 1f, 0.94f,
                    ScaleAnimation.RELATIVE_TO_SELF, 0.5f,
                    ScaleAnimation.RELATIVE_TO_SELF, 0.5f);
            sa.setDuration(80);
            sa.setRepeatCount(1);
            sa.setRepeatMode(ScaleAnimation.REVERSE);
            v.startAnimation(sa);
        } catch (Throwable ignored) {
        }
    }

    private static int loadColor(String key, int fallback) {
        try {
            String hex = Settings.System.getString(sCtx.getContentResolver(), key);
            if (hex != null && hex.trim().length() > 0) {
                hex = hex.trim();
                if (!hex.startsWith("#")) hex = "#" + hex;
                return Color.parseColor(hex);
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static int resId(String name, String type) {
        return sCtx.getResources().getIdentifier(name, type, sCtx.getPackageName());
    }
}
