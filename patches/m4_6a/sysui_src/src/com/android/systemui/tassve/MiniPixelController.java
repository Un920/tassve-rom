package com.android.systemui.tassve;

import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.ScaleAnimation;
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
 * Milestone 4.6A Mini Pixel SystemUI Shade Controller:
 *  - True 2-stage swipe-down drag physics (Stage 1 <-> Stage 2 anywhere on shade, NO gray tap-bar!) (#10, #20)
 *  - Concept-exact thick full-height BrightnessPillView with sun icon inside fill (#12)
 *  - Material Symbols Rounded QS tiles + customizable QS Tile Editor (tassve_qs_tiles) (#11)
 *  - Conditional "Clear all" pill hidden when 0 clearable notifications (#13)
 *  - Honest Wi-Fi state & inline Material 3 dark Bluetooth Quick Dialog (#14)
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
    private static LinearLayout sStage1Container;
    private static LinearLayout sStage2Container;
    private static BrightnessPillView sBrightPill;
    private static TextView sClearPill;
    private static ImageView sEditBtn;
    private static View sNotifScroll;
    private static ViewGroup sPileView;

    private static boolean sExpanded = false;
    private static int sBatteryPct = 50;
    private static boolean sBatteryCharging = false;
    private static List<String> sTileOrder = new ArrayList<String>();
    private static final List<TileViews> sTileViews = new ArrayList<TileViews>();

    // Drag-to-expand Stage 2 tracking
    private static float sTouchStartY = 0f;
    private static boolean sDraggingStage2 = false;
    private static int sTouchSlop = 8;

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

    private static int dpf(float v) {
        return Math.round(v * sDensity);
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
        int scId = resId("scroll", "id");
        int pileId = resId("latestItems", "id");
        if (qsId == 0 || ftId == 0) return;

        sQsHost = (LinearLayout) panel.findViewById(qsId);
        sFooterHost = (LinearLayout) panel.findViewById(ftId);
        sNotifScroll = scId != 0 ? panel.findViewById(scId) : null;
        sPileView = pileId != 0 ? (ViewGroup) panel.findViewById(pileId) : null;
        if (sQsHost == null || sFooterHost == null) return;

        // Wire global drag-down/up anywhere on shade to switch Stage 1 <-> Stage 2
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

        // Watch notification list changes for conditional "Clear all" visibility (#13)
        if (sPileView != null) {
            sPileView.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    updateClearAllVisibility();
                }
            });
        }

        loadTileOrder();
        buildShadeUi();
        applyTheme();
        setExpanded(false);
    }

    private static void attachStage2Gesture(View panel) {
        final View.OnTouchListener dragListener = new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int act = ev.getActionMasked();
                switch (act) {
                    case MotionEvent.ACTION_DOWN:
                        sTouchStartY = ev.getRawY();
                        sDraggingStage2 = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dy = ev.getRawY() - sTouchStartY;
                        if (!sExpanded && dy > sTouchSlop * 2.2f) {
                            sDraggingStage2 = true;
                            setExpanded(true);
                            return true;
                        } else if (sExpanded && dy < -sTouchSlop * 2.2f) {
                            // Only collapse Stage 2 if user isn't scrolling down inside notifications
                            boolean notifAtTop = (sNotifScroll == null || sNotifScroll.getScrollY() <= 0);
                            if (notifAtTop) {
                                sDraggingStage2 = true;
                                setExpanded(false);
                                return true;
                            }
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (sDraggingStage2) {
                            sDraggingStage2 = false;
                            return true;
                        }
                        break;
                }
                return false;
            }
        };
        panel.setOnTouchListener(dragListener);
        if (sQsHost != null) sQsHost.setOnTouchListener(dragListener);
        if (sFooterHost != null) sFooterHost.setOnTouchListener(dragListener);
    }

    private static void loadTileOrder() {
        sTileOrder.clear();
        try {
            String raw = Settings.System.getString(sCtx.getContentResolver(), KEY_QS_TILES);
            if (raw != null && raw.trim().length() > 0) {
                String[] parts = raw.split(",");
                for (String p : parts) {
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

        sQsHost.setPadding(dp(8), dp(2), dp(8), dp(4));

        // Stage 2 Brightness pill (full-height rounded pill matching concept render!)
        sBrightPill = new BrightnessPillView(sCtx);
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(32));
        bpLp.bottomMargin = dp(8);
        sQsHost.addView(sBrightPill, bpLp);

        // Stage 1: top 2x2 quick-peek grid (first 4 enabled tiles)
        sStage1Container = new LinearLayout(sCtx);
        sStage1Container.setOrientation(LinearLayout.VERTICAL);
        sQsHost.addView(sStage1Container, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Stage 2: remaining tiles (rows 2+)
        sStage2Container = new LinearLayout(sCtx);
        sStage2Container.setOrientation(LinearLayout.VERTICAL);
        sQsHost.addView(sStage2Container, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < sTileOrder.size(); i += 2) {
            LinearLayout row = new LinearLayout(sCtx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
            rLp.bottomMargin = dp(6);

            TileViews left = createTile(sTileOrder.get(i));
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lLp.rightMargin = dp(6);
            row.addView(left.pill, lLp);
            sTileViews.add(left);

            if (i + 1 < sTileOrder.size()) {
                TileViews right = createTile(sTileOrder.get(i + 1));
                LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                row.addView(right.pill, rtLp);
                sTileViews.add(right);
            } else {
                row.addView(new View(sCtx), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }

            if (i < 4) sStage1Container.addView(row, rLp);
            else sStage2Container.addView(row, rLp);
        }

        // Clean compact footer (Settings circle, Power circle, Edit pencil circle, conditional Clear all pill)
        // NO thin gray tap-bar!
        sFooterHost.setOrientation(LinearLayout.HORIZONTAL);
        sFooterHost.setGravity(Gravity.CENTER_VERTICAL);
        sFooterHost.setPadding(dp(10), dp(4), dp(10), dp(8));

        sFooterHost.addView(createCircleBtn("mp_ic_settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                launchSettings(Settings.ACTION_SETTINGS);
            }
        }));
        View gap1 = new View(sCtx);
        sFooterHost.addView(gap1, new LinearLayout.LayoutParams(dp(8), 1));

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
        View gap2 = new View(sCtx);
        sFooterHost.addView(gap2, new LinearLayout.LayoutParams(dp(8), 1));

        sEditBtn = createCircleBtn("mp_ic_edit", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pulse(v);
                showQsEditorDialog();
            }
        });
        sFooterHost.addView(sEditBtn);

        View spacer = new View(sCtx);
        sFooterHost.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        sClearPill = new TextView(sCtx);
        sClearPill.setText("Clear all");
        sClearPill.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        sClearPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(13));
        sClearPill.setGravity(Gravity.CENTER);
        sClearPill.setPadding(dp(14), dp(6), dp(14), dp(6));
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
                }, 120);
            }
        });
        sFooterHost.addView(sClearPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));

        updateClearAllVisibility();
    }

    private static ImageView createCircleBtn(String iconName, View.OnClickListener click) {
        ImageView iv = new ImageView(sCtx);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setPadding(dp(9), dp(9), dp(9), dp(9));
        int id = resId(iconName, "drawable");
        if (id != 0) iv.setImageResource(id);
        iv.setColorFilter(0xFFF4EFF4, PorterDuff.Mode.SRC_IN);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF2B2933);
        iv.setBackground(bg);
        iv.setOnClickListener(click);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        return iv;
    }

    private static TileViews createTile(final String id) {
        final TileViews tv = new TileViews();
        tv.id = id;
        tv.pill = new LinearLayout(sCtx);
        tv.pill.setOrientation(LinearLayout.HORIZONTAL);
        tv.pill.setGravity(Gravity.CENTER_VERTICAL);
        tv.pill.setPadding(dp(10), dp(4), dp(8), dp(4));

        tv.icon = new ImageView(sCtx);
        tv.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(20), dp(20));
        iLp.rightMargin = dp(8);
        tv.pill.addView(tv.icon, iLp);

        LinearLayout texts = new LinearLayout(sCtx);
        texts.setOrientation(LinearLayout.VERTICAL);

        tv.title = new TextView(sCtx);
        tv.title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        tv.title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.2f));
        tv.title.setSingleLine(true);
        tv.title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tv.title);

        tv.sub = new TextView(sCtx);
        tv.sub.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        tv.sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(10.5f));
        tv.sub.setSingleLine(true);
        tv.sub.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tv.sub);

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

    public static void setExpanded(boolean expanded) {
        sExpanded = expanded;
        if (sQsHost == null) return;
        updateClearAllVisibility();
        if (sBrightPill != null) {
            if (expanded) {
                sBrightPill.syncFromSettings();
                animateReveal(sBrightPill, 0);
            } else {
                sBrightPill.setVisibility(View.GONE);
            }
        }
        if (sStage2Container != null) {
            if (expanded) {
                animateReveal(sStage2Container, 35);
            } else {
                sStage2Container.setVisibility(View.GONE);
            }
        }
        refreshTiles();
    }

    private static void animateReveal(View v, long delay) {
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        v.setAlpha(0f);
        v.setTranslationY(-dp(10));
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();
    }

    public static void updateClearAllVisibility() {
        if (sClearPill == null) return;
        boolean hasClearable = false;
        try {
            if (sPileView != null && sPileView.getChildCount() > 0) {
                if (sBar != null && sBar.mClearButton != null) {
                    hasClearable = sBar.mClearButton.isEnabled() || sPileView.getChildCount() > 0;
                } else {
                    hasClearable = true;
                }
            }
        } catch (Throwable ignored) {
        }
        // Strictly hide when zero clearable notifications (#13)
        int targetVis = hasClearable ? View.VISIBLE : View.GONE;
        if (sClearPill.getVisibility() != targetVis) {
            sClearPill.setVisibility(targetVis);
            if (hasClearable) {
                sClearPill.setAlpha(0f);
                sClearPill.animate().alpha(1f).setDuration(160).start();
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
            cb.setCornerRadius(dp(18));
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
        refreshTiles();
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
            icon = "mp_ic_rotate";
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
            icon = "mp_ic_battery";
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

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        if (active) {
            bg.setColor(sAccentColor);
            tv.title.setTextColor(sAccentOnColor);
            tv.sub.setTextColor((sAccentOnColor & 0x00FFFFFF) | 0xCC000000);
            tv.icon.setColorFilter(sAccentOnColor, PorterDuff.Mode.SRC_IN);
        } else {
            bg.setColor(0xFF1D1B24);
            bg.setStroke(1, 0xFF2B2933);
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
                boolean next = !wm.isWifiEnabled();
                boolean ok = wm.setWifiEnabled(next);
                if (!ok) Toast.makeText(sCtx, "Wi-Fi toggle unavailable", Toast.LENGTH_SHORT).show();
            }
        } else if ("data".equals(id)) {
            boolean next = !getMobileDataEnabled();
            if (!setMobileDataEnabled(next)) {
                launchSettings(Settings.ACTION_DATA_ROAMING_SETTINGS);
            }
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
            // Sleek inline Material 3 Bluetooth Quick Dialog (#14)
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

    /**
     * Inline Material 3 dark Bluetooth Quick Dialog (#14):
     * master pill toggle, paired devices list, "Pair new device", "Done".
     */
    private static void showBluetoothQuickDialog() {
        try {
            final Dialog d = new Dialog(sCtx);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            Window w = d.getWindow();
            if (w != null) {
                w.setType(WindowManager.LayoutParams.TYPE_STATUS_BAR_PANEL);
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }

            final BluetoothAdapter ba = safeBtAdapter();
            LinearLayout card = new LinearLayout(sCtx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(14), dp(14), dp(12));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setColor(0xF51D1B24);
            cBg.setCornerRadius(dp(20));
            cBg.setStroke(1, 0xFF3A3746);
            card.setBackground(cBg);

            // Title row
            LinearLayout header = new LinearLayout(sCtx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(sCtx);
            title.setText("Bluetooth");
            title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(16));
            title.setTextColor(0xFFF4EFF4);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView toggle = new TextView(sCtx);
            toggle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            toggle.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
            toggle.setGravity(Gravity.CENTER);
            toggle.setPadding(dp(12), dp(5), dp(12), dp(5));
            Runnable syncToggle = new Runnable() {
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
            final Runnable syncRef = syncToggle;
            toggle.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (ba == null) {
                        Toast.makeText(sCtx, "No Bluetooth adapter on this device", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (ba.isEnabled()) ba.disable();
                    else ba.enable();
                    v.postDelayed(syncRef, 200);
                    refreshTiles();
                }
            });
            header.addView(toggle);
            card.addView(header);

            // Divider
            View div = new View(sCtx);
            div.setBackgroundColor(0xFF2B2933);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            dLp.setMargins(0, dp(10), 0, dp(8));
            card.addView(div, dLp);

            // Paired devices list
            if (ba == null) {
                TextView empty = new TextView(sCtx);
                empty.setText("No Bluetooth adapter detected (emulator).\nWorks with real BT hardware on GT-S5570I.");
                empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                empty.setTextColor(0xFFB5B0C0);
                empty.setPadding(0, dp(4), 0, dp(8));
                card.addView(empty);
            } else if (!ba.isEnabled()) {
                TextView offMsg = new TextView(sCtx);
                offMsg.setText("Turn on Bluetooth to see paired devices.");
                offMsg.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                offMsg.setTextColor(0xFFB5B0C0);
                offMsg.setPadding(0, dp(4), 0, dp(8));
                card.addView(offMsg);
            } else {
                Set<BluetoothDevice> bonded = ba.getBondedDevices();
                if (bonded == null || bonded.isEmpty()) {
                    TextView none = new TextView(sCtx);
                    none.setText("No paired devices yet.");
                    none.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
                    none.setTextColor(0xFFB5B0C0);
                    none.setPadding(0, dp(4), 0, dp(8));
                    card.addView(none);
                } else {
                    for (final BluetoothDevice dev : bonded) {
                        TextView row = new TextView(sCtx);
                        String nm = dev.getName();
                        row.setText((nm != null && nm.length() > 0 ? nm : dev.getAddress()) + "  ·  Paired");
                        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.5f));
                        row.setTextColor(0xFFF4EFF4);
                        row.setPadding(dp(8), dp(7), dp(8), dp(7));
                        row.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                Toast.makeText(sCtx, "Opening Bluetooth settings…", Toast.LENGTH_SHORT).show();
                                d.dismiss();
                                launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
                            }
                        });
                        card.addView(row);
                    }
                }
            }

            // Action row: Pair new device + Done
            LinearLayout actions = new LinearLayout(sCtx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aLp.topMargin = dp(8);

            TextView pairBtn = new TextView(sCtx);
            pairBtn.setText("Pair new");
            pairBtn.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            pairBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12));
            pairBtn.setTextColor(sAccentColor);
            pairBtn.setPadding(dp(6), dp(6), dp(10), dp(6));
            pairBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    d.dismiss();
                    launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
                }
            });
            actions.addView(pairBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView doneBtn = new TextView(sCtx);
            doneBtn.setText("Done");
            doneBtn.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            doneBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12));
            doneBtn.setTextColor(sAccentOnColor);
            doneBtn.setPadding(dp(16), dp(6), dp(16), dp(6));
            GradientDrawable doneBg = new GradientDrawable();
            doneBg.setColor(sAccentColor);
            doneBg.setCornerRadius(dp(16));
            doneBtn.setBackground(doneBg);
            doneBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    d.dismiss();
                }
            });
            actions.addView(doneBtn);
            card.addView(actions, aLp);

            d.setContentView(card);
            if (w != null) {
                w.setLayout(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            d.show();
        } catch (Throwable t) {
            launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS);
        }
    }

    /**
     * Inline Pixel QS Tile Editor (#11): reorder tiles (↑/↓) & choose Stage 1 peek vs Stage 2 grid.
     */
    private static void showQsEditorDialog() {
        try {
            final Dialog d = new Dialog(sCtx);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            Window w = d.getWindow();
            if (w != null) {
                w.setType(WindowManager.LayoutParams.TYPE_STATUS_BAR_PANEL);
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }

            final LinearLayout card = new LinearLayout(sCtx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(12), dp(12), dp(10));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setColor(0xF81D1B24);
            cBg.setCornerRadius(dp(20));
            cBg.setStroke(1, 0xFF3A3746);
            card.setBackground(cBg);

            TextView title = new TextView(sCtx);
            title.setText("Edit Quick Settings");
            title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(15));
            title.setTextColor(0xFFF4EFF4);
            card.addView(title);

            TextView hint = new TextView(sCtx);
            hint.setText("Top 4 appear in Stage 1 peek");
            hint.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(10.5f));
            hint.setTextColor(0xFFB5B0C0);
            hint.setPadding(0, dp(2), 0, dp(8));
            card.addView(hint);

            ScrollView sv = new ScrollView(sCtx);
            final LinearLayout list = new LinearLayout(sCtx);
            list.setOrientation(LinearLayout.VERTICAL);
            sv.addView(list);
            card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));

            final Runnable[] rebuilder = new Runnable[1];
            rebuilder[0] = new Runnable() {
                @Override
                public void run() {
                    list.removeAllViews();
                    for (int i = 0; i < sTileOrder.size(); i++) {
                        final int idx = i;
                        String id = sTileOrder.get(i);
                        LinearLayout row = new LinearLayout(sCtx);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(dp(8), dp(6), dp(6), dp(6));
                        GradientDrawable rBg = new GradientDrawable();
                        rBg.setColor(i < 4 ? 0xFF2E2942 : 0xFF25232E);
                        rBg.setCornerRadius(dp(12));
                        row.setBackground(rBg);

                        TextView lbl = new TextView(sCtx);
                        lbl.setText((i < 4 ? "★ " : "  ") + tileLabel(id));
                        lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.5f));
                        lbl.setTextColor(i < 4 ? sAccentColor : 0xFFF4EFF4);
                        row.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        if (i > 0) {
                            TextView up = miniEditorBtn("↑");
                            up.setOnClickListener(new View.OnClickListener() {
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
                            TextView dn = miniEditorBtn("↓");
                            dn.setOnClickListener(new View.OnClickListener() {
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
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rl.bottomMargin = dp(4);
                        list.addView(row, rl);
                    }
                }
            };
            rebuilder[0].run();

            TextView done = new TextView(sCtx);
            done.setText("Done");
            done.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            done.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.5f));
            done.setGravity(Gravity.CENTER);
            done.setTextColor(sAccentOnColor);
            done.setPadding(dp(16), dp(7), dp(16), dp(7));
            GradientDrawable db = new GradientDrawable();
            db.setColor(sAccentColor);
            db.setCornerRadius(dp(16));
            done.setBackground(db);
            done.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    buildShadeUi();
                    applyTheme();
                    setExpanded(true);
                    d.dismiss();
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(8);
            card.addView(done, dlp);

            d.setContentView(card);
            if (w != null) w.setLayout(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT);
            d.show();
        } catch (Throwable ignored) {
        }
    }

    private static TextView miniEditorBtn(String txt) {
        TextView tv = new TextView(sCtx);
        tv.setText(txt);
        tv.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(13));
        tv.setTextColor(sAccentColor);
        tv.setPadding(dp(8), dp(2), dp(8), dp(2));
        return tv;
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
            sa.setDuration(90);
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
