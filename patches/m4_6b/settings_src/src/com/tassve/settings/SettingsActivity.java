package com.tassve.settings;

import android.app.Activity;
import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Ground-up Material 3 Pixel Settings Hub (com.tassve.settings, /system/priv-app/).
 * Zero Holo UI on the primary experience; preserves deep legacy sub-screens via
 * clean Android Settings fallback intents so nothing in KitKat is unreachable.
 */
public final class SettingsActivity extends Activity {
    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;

    private static final int PAGE_HOME = 0;
    private static final int PAGE_NET = 1;
    private static final int PAGE_BT = 2;
    private static final int PAGE_APPS = 3;
    private static final int PAGE_BATT = 4;
    private static final int PAGE_STORAGE = 5;
    private static final int PAGE_SOUND = 6;
    private static final int PAGE_DISPLAY = 7;
    private static final int PAGE_STYLE = 8;
    private static final int PAGE_SYSTEM = 9;
    private static final int PAGE_ABOUT = 10;

    private SettingsStore mStore;
    private Typeface mBold, mNorm;
    private int mPage = PAGE_HOME;
    private String mQuery = "";
    private boolean mReg = false;

    private LinearLayout mRoot, mHeaderBar, mSearchWrap, mContent;
    private TextView mHeaderTitle;
    private ImageView mBackBtn;
    private EditText mSearchInput;
    private ScrollView mScroll;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mStore.reload(i);
            renderKeepScroll();
        }
    };

    private interface OnToggle {
        void onToggle(boolean checked, TextView subView, M3Switch sw);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mStore = new SettingsStore(this);
        mBold = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        buildShell();
        render(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(SettingsStore.ACTION_THEME)); mReg = true; }
        mStore.reload(null);
        renderKeepScroll();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void onBackPressed() {
        if (mPage != PAGE_HOME) { navigateTo(PAGE_HOME, false); return; }
        if (mQuery.length() > 0) { mQuery = ""; mSearchInput.setText(""); renderContent(true); return; }
        super.onBackPressed();
    }

    private void navigateTo(int page, boolean forward) {
        mPage = page;
        render(true);
        // M3 Shared X-Axis slide + fade transition
        float startX = forward ? 32f : -32f;
        mContent.animate().cancel();
        mContent.setTranslationX(startX);
        mContent.setAlpha(0f);
        mContent.animate().translationX(0f).alpha(1f).setDuration(210L)
                .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        mHeaderTitle.animate().cancel();
        mHeaderTitle.setTranslationX(startX * 0.45f);
        mHeaderTitle.setAlpha(0f);
        mHeaderTitle.animate().translationX(0f).alpha(1f).setDuration(190L)
                .setInterpolator(new DecelerateInterpolator(2.0f)).start();
    }

    private void buildShell() {
        mRoot = new LinearLayout(this);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        mRoot.setBackgroundColor(WINDOW);
        mRoot.setPadding(0, statusBarPx(), 0, 0);

        mHeaderBar = new LinearLayout(this);
        mHeaderBar.setOrientation(LinearLayout.HORIZONTAL);
        mHeaderBar.setGravity(Gravity.CENTER_VERTICAL);
        mHeaderBar.setPadding(10, 8, 12, 4);

        mBackBtn = new ImageView(this);
        mBackBtn.setImageResource(R.drawable.ic_back);
        mBackBtn.setPadding(3, 3, 3, 3);
        mBackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        mHeaderBar.addView(mBackBtn, new LinearLayout.LayoutParams(24, 24));

        mHeaderTitle = new TextView(this);
        mHeaderTitle.setTypeface(mBold);
        mHeaderTitle.setTextColor(INK);
        mHeaderTitle.setPadding(2, 0, 0, 0);
        mHeaderBar.addView(mHeaderTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mRoot.addView(mHeaderBar);

        // Search pill (shown on home)
        mSearchWrap = new LinearLayout(this);
        mSearchWrap.setOrientation(LinearLayout.HORIZONTAL);
        mSearchWrap.setGravity(Gravity.CENTER_VERTICAL);
        mSearchWrap.setPadding(10, 0, 10, 0);
        ImageView sic = new ImageView(this);
        sic.setImageResource(R.drawable.ic_search);
        sic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mSearchWrap.addView(sic, new LinearLayout.LayoutParams(14, 14));

        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true);
        mSearchInput.setBackground(null);
        mSearchInput.setHint("Search settings");
        mSearchInput.setHintTextColor(HINT);
        mSearchInput.setTextColor(INK);
        mSearchInput.setTypeface(mNorm);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
        mSearchInput.setPadding(7, 0, 4, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s != null ? s.toString().trim() : "";
                if (!q.equals(mQuery)) { mQuery = q; renderContent(true); }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchWrap.addView(mSearchInput, new LinearLayout.LayoutParams(0, 28, 1f));

        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        swLp.setMargins(10, 4, 10, 8);
        mRoot.addView(mSearchWrap, swLp);

        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mContent = new LinearLayout(this);
        mContent.setOrientation(LinearLayout.VERTICAL);
        mContent.setPadding(10, 0, 10, 14);
        mScroll.addView(mContent);
        mRoot.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(mRoot);
    }

    private void render() { render(false); }

    private void renderKeepScroll() {
        final int sy = mScroll.getScrollY();
        render(false);
        mScroll.post(new Runnable() {
            @Override public void run() { mScroll.scrollTo(0, sy); }
        });
    }

    private void render(boolean resetScroll) {
        mSearchWrap.setBackground(roundRect(CARD, 15f, OUTLINE, 1));
        mBackBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        if (mPage == PAGE_HOME) {
            mBackBtn.setVisibility(View.GONE);
            mHeaderTitle.setText("Settings");
            mHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f);
            mHeaderTitle.setPadding(4, 2, 0, 0);
            mSearchWrap.setVisibility(View.VISIBLE);
        } else {
            mBackBtn.setVisibility(View.VISIBLE);
            mHeaderTitle.setText(pageTitle(mPage));
            mHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
            mHeaderTitle.setPadding(6, 0, 0, 0);
            mSearchWrap.setVisibility(View.GONE);
        }
        renderContent(resetScroll);
    }

    private String pageTitle(int p) {
        switch (p) {
            case PAGE_NET: return "Network & internet";
            case PAGE_BT: return "Connected devices";
            case PAGE_APPS: return "Apps & notifications";
            case PAGE_BATT: return "Battery";
            case PAGE_STORAGE: return "Storage";
            case PAGE_SOUND: return "Sound & vibration";
            case PAGE_DISPLAY: return "Display";
            case PAGE_STYLE: return "Wallpaper & style";
            case PAGE_SYSTEM: return "System";
            case PAGE_ABOUT: return "About GT-S5570I";
            default: return "Settings";
        }
    }

    private void renderContent(boolean resetScroll) {
        mContent.removeAllViews();
        switch (mPage) {
            case PAGE_HOME: renderHome(); break;
            case PAGE_NET: renderNetwork(); break;
            case PAGE_BT: renderBluetooth(); break;
            case PAGE_APPS: renderApps(); break;
            case PAGE_BATT: renderBattery(); break;
            case PAGE_STORAGE: renderStorage(); break;
            case PAGE_SOUND: renderSound(); break;
            case PAGE_DISPLAY: renderDisplay(); break;
            case PAGE_STYLE: renderStyle(); break;
            case PAGE_SYSTEM: renderSystem(); break;
            case PAGE_ABOUT: renderAbout(); break;
        }
        if (resetScroll) mScroll.scrollTo(0, 0);
    }

    private static final class CatEntry {
        final String title, sub, keys;
        final int icon, badge, page;
        CatEntry(String t, String s, String k, int i, int b, int p) { title = t; sub = s; keys = k; icon = i; badge = b; page = p; }
    }

    private void renderHome() {
        CatEntry[][] groups = new CatEntry[][] {
                {
                        new CatEntry("Network & internet", "Wi-Fi, mobile, airplane", "wifi network data airplane internet", R.drawable.ic_wifi, 0xFF8AB4F8, PAGE_NET),
                        new CatEntry("Connected devices", "Bluetooth, paired", "bluetooth connected pair device", R.drawable.ic_bt, 0xFF7DD9B2, PAGE_BT),
                },
                {
                        new CatEntry("Apps & notifications", "Manage apps, cache", "apps uninstall cache force stop", R.drawable.ic_apps, 0xFFFFB4AB, PAGE_APPS),
                        new CatEntry("Battery", batteryPct() + "% · health good", "battery saver charging power", R.drawable.ic_battery, 0xFFA6DA95, PAGE_BATT),
                        new CatEntry("Storage", storageShortSummary(), "storage memory disk sdcard cache", R.drawable.ic_storage, 0xFFF5C36B, PAGE_STORAGE),
                },
                {
                        new CatEntry("Sound & vibration", "Volume, ring mode", "sound volume media ring alarm vibrate silent", R.drawable.ic_volume, 0xFFC6A0F6, PAGE_SOUND),
                        new CatEntry("Display", "Brightness, sleep, rotate", "display brightness sleep rotate font", R.drawable.ic_display, 0xFF89DCEB, PAGE_DISPLAY),
                        new CatEntry("Wallpaper & style", "Colors, icons, lock, QS", "wallpaper style theme accent color icon shape lockscreen clock qs blur search anim", R.drawable.ic_palette, mStore.accent, PAGE_STYLE),
                },
                {
                        new CatEntry("System", "Date, language, dev", "system date time language input accessibility developer security", R.drawable.ic_settings, 0xFFB5B0C0, PAGE_SYSTEM),
                        new CatEntry("About phone", "GT-S5570I · KitKat 4.4.4", "about phone version armv6 tls ram model", R.drawable.ic_about, 0xFF9FB4CC, PAGE_ABOUT),
                }
        };

        String q = mQuery.toLowerCase(Locale.US);
        int shown = 0;
        for (CatEntry[] g : groups) {
            List<CatEntry> match = new ArrayList<CatEntry>();
            for (CatEntry e : g) {
                if (q.length() == 0 || e.title.toLowerCase(Locale.US).contains(q)
                        || e.sub.toLowerCase(Locale.US).contains(q) || e.keys.contains(q)) {
                    match.add(e);
                }
            }
            if (match.isEmpty()) continue;
            shown += match.size();
            LinearLayout card = makeGroupCard();
            for (int i = 0; i < match.size(); i++) {
                final CatEntry e = match.get(i);
                card.addView(makeCategoryRow(e.title, e.sub, e.icon, e.badge, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (e.page == PAGE_STYLE) {
                            try {
                                Intent i = new Intent();
                                i.setClassName("com.tassve.style", "com.tassve.style.StyleActivity");
                                startActivity(i);
                                return;
                            } catch (Exception ignored) {
                            }
                        }
                        navigateTo(e.page, true);
                    }
                }));
                if (i < match.size() - 1) addDivider(card);
            }
            addCard(card);
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("No settings match \"" + mQuery + "\"");
            empty.setTypeface(mNorm);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
            empty.setTextColor(HINT);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(12, 36, 12, 36);
            mContent.addView(empty);
        }
    }

    private void renderNetwork() {
        final WifiManager wm = (WifiManager) getSystemService(WIFI_SERVICE);
        boolean wifiOn = wm != null && wm.isWifiEnabled();
        boolean hasWlan = new File("/sys/class/net/wlan0").exists();
        boolean air = Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;

        LinearLayout card = makeGroupCard();
        card.addView(makeToggleRow("Wi-Fi", hasWlan ? (wifiOn ? "On" : "Off") : "No wlan0 on emulator", wifiOn, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                if (wm != null) { wm.setWifiEnabled(on); toast("Wi-Fi " + (on ? "on" : "off")); }
                sub.setText(hasWlan ? (on ? "On" : "Off") : "No wlan0 on emulator");
            }
        }));
        addDivider(card);
        final ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        final boolean dataOn = getMobileDataEnabled(cm);
        card.addView(makeToggleRow("Mobile data", dataOn ? "Enabled" : "Disabled", dataOn, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                setMobileDataEnabled(cm, on);
                sub.setText(on ? "Enabled" : "Disabled");
            }
        }));
        addDivider(card);
        card.addView(makeToggleRow("Airplane mode", air ? "On" : "Off", air, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                try {
                    Settings.Global.putInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, on ? 1 : 0);
                    Intent bi = new Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED);
                    bi.putExtra("state", on);
                    sendBroadcast(bi);
                } catch (Throwable ignored) {}
                sub.setText(on ? "On" : "Off");
            }
        }));
        addCard(card);

        LinearLayout more = makeGroupCard();
        more.addView(makeLinkRow("Wi-Fi networks & advanced", Settings.ACTION_WIFI_SETTINGS));
        addDivider(more);
        more.addView(makeLinkRow("Mobile networks / APN", Settings.ACTION_DATA_ROAMING_SETTINGS));
        addCard(more);
    }

    private void renderBluetooth() {
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        LinearLayout card = makeGroupCard();
        if (bt == null) {
            card.addView(makeInfoRow("Bluetooth", "Unavailable on emulator (real BT on GT-S5570I)"));
            addCard(card);
            return;
        }
        final boolean on = bt.isEnabled();
        card.addView(makeToggleRow("Bluetooth", on ? "On" : "Off", on, new OnToggle() {
            @Override public void onToggle(boolean checked, TextView sub, M3Switch sw) {
                if (checked) bt.enable(); else bt.disable();
                sub.setText(checked ? "On" : "Off");
            }
        }));
        addCard(card);

        LinearLayout paired = makeGroupCard();
        Set<BluetoothDevice> devs = bt.getBondedDevices();
        if (devs == null || devs.isEmpty()) {
            paired.addView(makeInfoRow("Paired devices", "None paired yet"));
        } else {
            for (BluetoothDevice d : devs) paired.addView(makeInfoRow(d.getName(), d.getAddress()));
        }
        addDivider(paired);
        paired.addView(makeLinkRow("Pair new device", Settings.ACTION_BLUETOOTH_SETTINGS));
        addCard(paired);
    }

    private void renderApps() {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        List<ApplicationInfo> userVisible = new ArrayList<ApplicationInfo>();
        for (ApplicationInfo ai : apps) {
            if (pm.getLaunchIntentForPackage(ai.packageName) != null) userVisible.add(ai);
        }
        final PackageManager fpm = pm;
        Collections.sort(userVisible, new Comparator<ApplicationInfo>() {
            @Override public int compare(ApplicationInfo a, ApplicationInfo b) {
                return fpm.getApplicationLabel(a).toString().compareToIgnoreCase(fpm.getApplicationLabel(b).toString());
            }
        });

        LinearLayout card = makeGroupCard();
        for (int i = 0; i < userVisible.size(); i++) {
            final ApplicationInfo ai = userVisible.get(i);
            final String lbl = pm.getApplicationLabel(ai).toString();
            long apkKb = new File(ai.sourceDir).exists() ? (new File(ai.sourceDir).length() / 1024L) : 0L;
            card.addView(makeSimpleRow(lbl, ai.packageName + " · " + apkKb + " KB", new View.OnClickListener() {
                @Override public void onClick(View v) { showAppActions(ai, lbl); }
            }));
            if (i < userVisible.size() - 1) addDivider(card);
        }
        addCard(card);
    }

    private void showAppActions(final ApplicationInfo ai, String label) {
        boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        final String[] opts = isSys
                ? new String[] { "App info", "Force stop (bg)", "Open" }
                : new String[] { "App info", "Force stop (bg)", "Open", "Uninstall" };
        M3Dialog.showActionsSheet(this, label, opts, mStore.accent, new M3Dialog.OnIndex() {
            @Override public void onSelect(int w) {
                String ch = opts[w];
                if ("App info".equals(ch)) {
                    openIntent(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ai.packageName)));
                } else if ("Force stop (bg)".equals(ch)) {
                    ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                    if (am != null) am.killBackgroundProcesses(ai.packageName);
                    toast("Stopped background process");
                } else if ("Open".equals(ch)) {
                    Intent li = getPackageManager().getLaunchIntentForPackage(ai.packageName);
                    if (li != null) openIntent(li);
                } else if ("Uninstall".equals(ch)) {
                    openIntent(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + ai.packageName)));
                }
            }
        });
    }

    private void renderBattery() {
        Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int pct = batteryPct();
        int st = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1) : -1;
        int temp = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) : 0;
        int mv = bi != null ? bi.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) : 0;
        String statusStr = (st == BatteryManager.BATTERY_STATUS_CHARGING) ? "Charging"
                : (st == BatteryManager.BATTERY_STATUS_FULL ? "Full" : "Discharging");

        LinearLayout hero = makeGroupCard();
        hero.setPadding(12, 12, 12, 12);
        TextView big = new TextView(this);
        big.setText(pct + "%");
        big.setTypeface(mBold);
        big.setTextSize(TypedValue.COMPLEX_UNIT_PX, 32f);
        big.setTextColor(mStore.accent);
        hero.addView(big);
        TextView sub = new TextView(this);
        sub.setText(statusStr + " · " + (temp / 10f) + "°C · " + mv + " mV");
        sub.setTypeface(mNorm);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        sub.setTextColor(INK2);
        hero.addView(sub);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(roundRect(PILL, 4f, 0, 0));
        final View fill = new View(this);
        fill.setBackground(roundRect(mStore.accent, 4f, 0, 0));
        final float frac = Math.max(0.03f, pct / 100f);
        final FrameLayout ft = track;
        track.post(new Runnable() {
            @Override public void run() {
                fill.setLayoutParams(new FrameLayout.LayoutParams(Math.round(ft.getWidth() * frac), ViewGroup.LayoutParams.MATCH_PARENT));
            }
        });
        track.addView(fill, new FrameLayout.LayoutParams(24, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 7);
        tlp.topMargin = 8;
        hero.addView(track, tlp);
        addCard(hero);

        final boolean saver = SettingsStore.getInt(getContentResolver(), "tassve_battery_saver", 0) != 0;
        LinearLayout c = makeGroupCard();
        c.addView(makeToggleRow("Battery saver", "Reduces animation to 0x", saver, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                mStore.setInt("tassve_battery_saver", on ? 1 : 0);
                mStore.setAnim(on ? 0.0f : 0.5f);
            }
        }));
        addDivider(c);
        c.addView(makeInfoRow("Hardware budget", "BCM21553 ARMv6 · 270 MB usable RAM"));
        addCard(c);
    }

    @SuppressWarnings("deprecation")
    private void renderStorage() {
        String[] names = { "/system", "/data", "/cache", "/sdcard" };
        File[] paths = { new File("/system"), Environment.getDataDirectory(), Environment.getDownloadCacheDirectory(), Environment.getExternalStorageDirectory() };
        int[] cols = { 0xFF8AB4F8, mStore.accent, 0xFFF5C36B, 0xFF7DD9B2 };
        long[] used = new long[4], total = new long[4];
        for (int i = 0; i < 4; i++) {
            try {
                StatFs sf = new StatFs(paths[i].getAbsolutePath());
                long bs = sf.getBlockSize();
                total[i] = (sf.getBlockCount() * bs) / (1024L * 1024L);
                used[i] = ((sf.getBlockCount() - sf.getAvailableBlocks()) * bs) / (1024L * 1024L);
            } catch (Throwable ignored) {}
        }

        // Segmented M3 storage bar
        LinearLayout hero = makeGroupCard();
        hero.setPadding(12, 10, 12, 10);
        TextView ttl = new TextView(this);
        ttl.setText("Storage overview");
        ttl.setTypeface(mBold);
        ttl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        ttl.setTextColor(INK);
        hero.addView(ttl);

        LinearLayout segBar = new LinearLayout(this);
        segBar.setOrientation(LinearLayout.HORIZONTAL);
        long sumUsed = Math.max(1L, used[0] + used[1] + used[2] + used[3]);
        for (int i = 0; i < 4; i++) {
            View seg = new View(this);
            seg.setBackgroundColor(cols[i]);
            float wt = Math.max(0.06f, used[i] / (float) sumUsed);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, wt);
            if (i < 3) sl.rightMargin = 2;
            segBar.addView(seg, sl);
        }
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 9);
        bLp.topMargin = 8;
        bLp.bottomMargin = 8;
        hero.addView(segBar, bLp);

        for (int i = 0; i < 4; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, 3, 0, 3);
            View dot = new View(this);
            dot.setBackground(oval(cols[i]));
            row.addView(dot, new LinearLayout.LayoutParams(8, 8));
            TextView n = new TextView(this);
            n.setText(names[i]);
            n.setTypeface(mBold);
            n.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            n.setTextColor(INK);
            n.setPadding(7, 0, 0, 0);
            row.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView v = new TextView(this);
            v.setText(used[i] + " / " + total[i] + " MB");
            v.setTypeface(mNorm);
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
            v.setTextColor(INK2);
            row.addView(v);
            hero.addView(row);
        }
        addCard(hero);

        LinearLayout act = makeGroupCard();
        act.addView(makeSimpleRow("Clear app cache", "Opens system storage manager", new View.OnClickListener() {
            @Override public void onClick(View v) { openIntent(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); }
        }));
        addCard(act);
    }

    private void renderSound() {
        final AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;

        // Ring / Vibrate / Silent segmented pill
        LinearLayout modeCard = makeGroupCard();
        modeCard.setPadding(10, 9, 10, 9);
        addSectionLabel(modeCard, "Ring mode");
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        int curMode = am.getRingerMode();
        int[] modes = { AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT };
        String[] mLbl = { "Ring", "Vibrate", "Silent" };
        for (int i = 0; i < 3; i++) {
            final int m = modes[i];
            seg.addView(makeChoicePill(mLbl[i], curMode == m, new View.OnClickListener() {
                @Override public void onClick(View v) { am.setRingerMode(m); render(); }
            }, i < 2 ? 4 : 0));
        }
        modeCard.addView(seg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 26));
        addCard(modeCard);

        LinearLayout sliders = makeGroupCard();
        sliders.setPadding(10, 9, 10, 10);
        addVolumeSlider(sliders, am, "Media volume", AudioManager.STREAM_MUSIC);
        addVolumeSlider(sliders, am, "Ring volume", AudioManager.STREAM_RING);
        addVolumeSlider(sliders, am, "Alarm volume", AudioManager.STREAM_ALARM);
        addCard(sliders);

        LinearLayout more = makeGroupCard();
        more.addView(makeLinkRow("Ringtones & notification sounds", Settings.ACTION_SOUND_SETTINGS));
        addCard(more);
    }

    private void addVolumeSlider(LinearLayout parent, final AudioManager am, String label, final int stream) {
        int max = Math.max(1, am.getStreamMaxVolume(stream));
        int cur = am.getStreamVolume(stream);
        addSectionLabel(parent, label + " (" + cur + "/" + max + ")");
        M3SeekPill s = new M3SeekPill(this, 0, max, cur, new M3SeekPill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                am.setStreamVolume(stream, val, 0);
            }
        });
        s.setColors(mStore.accent, PILL, mStore.accentOn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 20);
        lp.bottomMargin = 8;
        parent.addView(s, lp);
    }

    private void renderDisplay() {
        int br = 128;
        try { br = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS); } catch (Throwable ignored) {}
        LinearLayout card = makeGroupCard();
        card.setPadding(10, 9, 10, 10);
        addSectionLabel(card, "Brightness");
        M3SeekPill bs = new M3SeekPill(this, 10, 255, br, new M3SeekPill.OnChange() {
            @Override public void onValue(int val, boolean done) {
                try { Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, val); } catch (Throwable ignored) {}
            }
        });
        bs.setColors(mStore.accent, PILL, mStore.accentOn);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 20);
        bl.bottomMargin = 6;
        card.addView(bs, bl);
        addCard(card);

        int timeout = 30000;
        try { timeout = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT); } catch (Throwable ignored) {}
        final boolean rot = SettingsStore.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) != 0;

        LinearLayout opts = makeGroupCard();
        final View timeoutRow = makeSimpleRow("Screen timeout", (timeout / 1000) + " seconds", null);
        timeoutRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTimeoutDialog((TextView) timeoutRow.getTag()); }
        });
        opts.addView(timeoutRow);
        addDivider(opts);
        opts.addView(makeToggleRow("Auto-rotate screen", rot ? "On" : "Locked portrait", rot, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                try { Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0); } catch (Throwable ignored) {}
                sub.setText(on ? "On" : "Locked portrait");
            }
        }));
        addDivider(opts);
        opts.addView(makeLinkRow("Font size & display options", Settings.ACTION_DISPLAY_SETTINGS));
        addCard(opts);
    }

    private void showTimeoutDialog(final TextView sub) {
        final int[] ms = { 15000, 30000, 60000, 120000, 300000 };
        String[] lbl = { "15 seconds", "30 seconds", "1 minute", "2 minutes", "5 minutes" };
        int cur = 30000;
        try { cur = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT); } catch (Throwable ignored) {}
        int sel = 1;
        for (int i = 0; i < ms.length; i++) if (ms[i] == cur) sel = i;
        M3Dialog.showSingleChoice(this, "Sleep timeout", lbl, sel, mStore.accent, new M3Dialog.OnIndex() {
            @Override public void onSelect(int w) {
                try { Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, ms[w]); } catch (Throwable ignored) {}
                if (sub != null) sub.setText((ms[w] / 1000) + " seconds");
            }
        });
    }

    private void renderStyle() {
        // 0. Change wallpaper button at top (launches exported M3 Wallpaper Picker)
        TextView wpBtn = makeChoicePill("Change wallpaper", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent wp = new Intent("com.tassve.launcher.ACTION_WALLPAPER_PICKER");
                    wp.setClassName("com.tassve.launcher", "com.tassve.launcher.WallpaperPickerActivity");
                    startActivity(wp);
                } catch (Throwable e) { openIntent(new Intent(Intent.ACTION_SET_WALLPAPER)); }
            }
        }, 0);
        LinearLayout.LayoutParams wpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        wpLp.bottomMargin = 8;
        mContent.addView(wpBtn, wpLp);

        // 1. Accent presets + hex picker
        LinearLayout accCard = makeGroupCard();
        accCard.setPadding(10, 9, 10, 9);
        addSectionLabel(accCard, "Accent color");
        LinearLayout swRow = new LinearLayout(this);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        for (final String[] p : SettingsStore.PRESETS) {
            boolean act = p[1].equalsIgnoreCase(mStore.accentHex);
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Color.parseColor(p[1]));
            if (act) g.setStroke(2, INK);
            dot.setBackground(g);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mStore.setAccent(p[1], p[2]); render(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 22, 1f);
            lp.setMargins(2, 0, 2, 0);
            swRow.addView(dot, lp);
        }
        accCard.addView(swRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 24));
        LinearLayout hexRow = new LinearLayout(this);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hrl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 24);
        hrl.topMargin = 6;
        final EditText hx = new EditText(this);
        hx.setSingleLine(true); hx.setText(mStore.accentHex); hx.setTextColor(INK);
        hx.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        hx.setBackground(roundRect(PILL, 10f, OUTLINE, 1)); hx.setPadding(8, 0, 8, 0);
        hexRow.addView(hx, new LinearLayout.LayoutParams(0, 24, 1f));
        TextView ap = makeChoicePill("Apply", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String n = SettingsStore.normHex(hx.getText().toString());
                if (n == null) toast("Use #RRGGBB");
                else { mStore.setAccent(n, null); render(); }
            }
        }, 0);
        hexRow.addView(ap, new LinearLayout.LayoutParams(52, 24));
        accCard.addView(hexRow, hrl);
        addCard(accCard);

        // 2. Icons & Launcher (clean Pixel dialog row — no cramped 4-pill row)
        LinearLayout icoCard = makeGroupCard();
        final String[] shapeIds = { "circle", "squircle", "rounded_square", "square" };
        final String[] shapeLbls = { "Circle", "Squircle", "Rounded square", "Square" };
        String curShapeLbl = "Squircle";
        for (int i = 0; i < shapeIds.length; i++) if (shapeIds[i].equals(mStore.iconShape)) curShapeLbl = shapeLbls[i];
        final View shapeRow = makeSimpleRow("Icon shape", curShapeLbl, null);
        shapeRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int sel = 1;
                for (int i = 0; i < shapeIds.length; i++) if (shapeIds[i].equals(mStore.iconShape)) sel = i;
                M3Dialog.showSingleChoice(SettingsActivity.this, "Icon shape", shapeLbls, sel, mStore.accent, new M3Dialog.OnIndex() {
                    @Override public void onSelect(int w) {
                        mStore.setStr("tassve_icon_shape", shapeIds[w]);
                        TextView sub = (TextView) shapeRow.getTag();
                        if (sub != null) sub.setText(shapeLbls[w]);
                    }
                });
            }
        });
        icoCard.addView(shapeRow);
        addDivider(icoCard);
        icoCard.addView(makeToggleRow("Themed icons", "Monochrome glyphs", mStore.themedIcons, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) { mStore.setInt("tassve_themed_icons", on ? 1 : 0); }
        }));
        icoCard.addView(makeToggleRow("Frosted drawer blur", "Blurred backdrop", mStore.drawerBlur, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) { mStore.setInt("tassve_drawer_blur", on ? 1 : 0); }
        }));
        icoCard.addView(makeToggleRow("Home search bar", "Bottom search pill", mStore.showSearchBar, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) { mStore.setInt("tassve_show_search_bar", on ? 1 : 0); }
        }));
        addCard(icoCard);

        // 3. Lockscreen clock + tint (Home clock widget removed — independent movable widget)
        LinearLayout lkCard = makeGroupCard();
        final String[] lcIds = { "stacked", "bold", "minimal" };
        final String[] lcLbls = { "Stacked", "Bold", "Minimal" };
        String curLcLbl = "Stacked";
        for (int i = 0; i < lcIds.length; i++) if (lcIds[i].equals(mStore.lockClock)) curLcLbl = lcLbls[i];
        final View lcRow = makeSimpleRow("Lockscreen clock style", curLcLbl, null);
        lcRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int sel = 0;
                for (int i = 0; i < lcIds.length; i++) if (lcIds[i].equals(mStore.lockClock)) sel = i;
                M3Dialog.showSingleChoice(SettingsActivity.this, "Lockscreen clock style", lcLbls, sel, mStore.accent, new M3Dialog.OnIndex() {
                    @Override public void onSelect(int w) {
                        mStore.setStr("tassve_lock_clock_style", lcIds[w]);
                        TextView sub = (TextView) lcRow.getTag();
                        if (sub != null) sub.setText(lcLbls[w]);
                    }
                });
            }
        });
        lkCard.addView(lcRow);
        addDivider(lkCard);
        lkCard.addView(makeToggleRow("Lockscreen wallpaper dim", "Current: " + mStore.lockTint + "%", mStore.lockTint > 0, new OnToggle() {
            @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                int v = on ? 35 : 0;
                mStore.setInt("tassve_lock_tint", v);
                sub.setText("Current: " + v + "%");
            }
        }));
        addCard(lkCard);

        // 4. QS Tile Editor, Status Bar Tuner, Animation speed, Reset
        LinearLayout adv = makeGroupCard();
        final View qsRow = makeSimpleRow("Quick Settings tile order", mStore.qsTiles, null);
        qsRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showQsEditor((TextView) qsRow.getTag()); }
        });
        adv.addView(qsRow);
        addDivider(adv);
        final View sbRow = makeSimpleRow("Status bar icon tuner", mStore.sbHide.length() == 0 ? "All shown" : ("Hidden: " + mStore.sbHide), null);
        sbRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSbTuner((TextView) sbRow.getTag()); }
        });
        adv.addView(sbRow);
        addDivider(adv);
        final View animRow = makeSimpleRow("Animation speed", mStore.animScale + "x", null);
        animRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAnimDialog((TextView) animRow.getTag()); }
        });
        adv.addView(animRow);
        addDivider(adv);
        adv.addView(makeSimpleRow("Reset Mini Pixel defaults", "Restore Lavender theme & toggles", new View.OnClickListener() {
            @Override public void onClick(View v) {
                M3Dialog.showConfirm(SettingsActivity.this, "Reset Mini Pixel defaults?",
                        "Restore Pixel Lavender accent, icon shape, toggles, and animation speed.",
                        "Reset", mStore.accent, mStore.accentOn, new M3Dialog.OnConfirm() {
                            @Override public void onConfirm() {
                                mStore.resetDefaults();
                                toast("Defaults restored");
                                renderKeepScroll();
                            }
                        });
            }
        }));
        addCard(adv);
    }

    private void showQsEditor(final TextView sub) {
        final String[] tiles = { "wifi", "data", "sound", "rotate", "bt", "airplane", "battery", "settings" };
        final List<String> active = new ArrayList<String>(Arrays.asList(mStore.qsTiles.split(",")));
        final boolean[] checked = new boolean[tiles.length];
        for (int i = 0; i < tiles.length; i++) checked[i] = active.contains(tiles[i]);
        M3Dialog.showMultiChoice(this, "Quick Settings tiles", tiles, checked, mStore.accent, mStore.accentOn,
                new M3Dialog.OnMultiSave() {
                    @Override public void onSave(boolean[] res) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < tiles.length; i++) if (res[i]) { if (sb.length() > 0) sb.append(","); sb.append(tiles[i]); }
                        String val = sb.length() == 0 ? "wifi,settings" : sb.toString();
                        mStore.setStr("tassve_qs_tiles", val);
                        if (sub != null) sub.setText(val);
                    }
                });
    }

    private void showSbTuner(final TextView sub) {
        final String[] icons = { "alarm", "bluetooth", "volume", "wifi", "mobile" };
        final List<String> hidden = new ArrayList<String>(Arrays.asList(mStore.sbHide.split(",")));
        final boolean[] shown = new boolean[icons.length];
        for (int i = 0; i < icons.length; i++) shown[i] = !hidden.contains(icons[i]);
        M3Dialog.showMultiChoice(this, "Status bar icons", icons, shown, mStore.accent, mStore.accentOn,
                new M3Dialog.OnMultiSave() {
                    @Override public void onSave(boolean[] res) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < icons.length; i++) if (!res[i]) { if (sb.length() > 0) sb.append(","); sb.append(icons[i]); }
                        String val = sb.toString();
                        mStore.setStr("tassve_sb_hide", val);
                        if (sub != null) sub.setText(val.length() == 0 ? "All shown" : ("Hidden: " + val));
                    }
                });
    }

    private void showAnimDialog(final TextView sub) {
        final float[] sc = { 0.0f, 0.5f, 1.0f, 2.0f };
        String[] lb = { "Off (0x)", "Snappy (0.5x)", "Normal (1.0x)", "Slow (2.0x)" };
        int sel = 1;
        for (int i = 0; i < sc.length; i++) if (Math.abs(mStore.animScale - sc[i]) < 0.05f) sel = i;
        M3Dialog.showSingleChoice(this, "Animation speed", lb, sel, mStore.accent, new M3Dialog.OnIndex() {
            @Override public void onSelect(int w) {
                mStore.setAnim(sc[w]);
                if (sub != null) sub.setText(sc[w] + "x");
            }
        });
    }

    private void renderSystem() {
        LinearLayout c = makeGroupCard();
        c.addView(makeLinkRow("Date & time", Settings.ACTION_DATE_SETTINGS));
        addDivider(c);
        c.addView(makeLinkRow("Language & input", Settings.ACTION_INPUT_METHOD_SETTINGS));
        addDivider(c);
        c.addView(makeLinkRow("Security", Settings.ACTION_SECURITY_SETTINGS));
        addDivider(c);
        c.addView(makeLinkRow("Accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS));
        addDivider(c);
        c.addView(makeLinkRow("Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        addCard(c);
    }

    private void renderAbout() {
        LinearLayout hero = makeGroupCard();
        hero.setPadding(12, 12, 12, 12);
        TextView t = new TextView(this);
        t.setText("TassVE Mini Pixel");
        t.setTypeface(mBold);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        t.setTextColor(mStore.accent);
        hero.addView(t);
        TextView sub = new TextView(this);
        sub.setText("Android 4.4.4 KitKat · API 19 · M4.7C");
        sub.setTypeface(mNorm);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        sub.setTextColor(INK2);
        hero.addView(sub);
        addCard(hero);

        LinearLayout specs = makeGroupCard();
        String[][] kv = {
                { "Device", "Samsung Galaxy Mini Plus (GT-S5570I)" },
                { "Platform", "Broadcom BCM21553 · ARMv6 + VFP" },
                { "RAM Budget", "270 MB usable hardware cap" },
                { "Display", "240×320 @ 120 dpi (LDPI)" },
                { "Security", "TLS 1.2 default · 174 CA roots" },
                { "Build", "TassVE Mini Pixel KitKat 4.4.4" },
        };
        for (int i = 0; i < kv.length; i++) {
            specs.addView(makeInfoRow(kv[i][0], kv[i][1]));
            if (i < kv.length - 1) addDivider(specs);
        }
        addCard(specs);
    }

    // ---- UI Helpers ----
    private LinearLayout makeGroupCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(roundRect(CARD, 12f, 0, 0));
        return c;
    }

    private void addCard(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 8;
        mContent.addView(v, lp);
    }

    private void addDivider(LinearLayout card) {
        View d = new View(this);
        d.setBackgroundColor(0xFF282632);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(12, 0, 12, 0);
        card.addView(d, lp);
    }

    private void addSectionLabel(LinearLayout p, String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        tv.setTextColor(mStore.accent);
        tv.setPadding(2, 0, 0, 4);
        p.addView(tv);
    }

    private View makeCategoryRow(String title, String sub, int iconRes, int badgeCol, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(10, 8, 10, 8);
        r.setBackground(rowSel());
        M3Dialog.attachPressScale(r);
        r.setOnClickListener(click);

        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(oval(mix(CARD, badgeCol, 0.24f)));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(badgeCol, PorterDuff.Mode.SRC_IN);
        badge.addView(iv, new FrameLayout.LayoutParams(14, 14, Gravity.CENTER));
        r.addView(badge, new LinearLayout.LayoutParams(26, 26));

        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setPadding(9, 0, 4, 0);
        TextView t1 = new TextView(this);
        t1.setText(title); t1.setTypeface(mBold); t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f); t1.setTextColor(INK);
        tc.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(sub); t2.setTypeface(mNorm); t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f); t2.setTextColor(INK2);
        t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(t2);
        r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView ch = new ImageView(this);
        ch.setImageResource(R.drawable.ic_chevron);
        ch.setColorFilter(HINT, PorterDuff.Mode.SRC_IN);
        r.addView(ch, new LinearLayout.LayoutParams(12, 12));
        return r;
    }

    private View makeToggleRow(String title, String sub, boolean on, final OnToggle onToggle) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(10, 7, 10, 7);
        r.setBackground(rowSel());
        M3Dialog.attachPressScale(r);
        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(title); t1.setTypeface(mBold); t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f); t1.setTextColor(INK);
        tc.addView(t1);
        final TextView t2 = new TextView(this);
        t2.setText(sub); t2.setTypeface(mNorm); t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f); t2.setTextColor(INK2);
        tc.addView(t2);
        r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final M3Switch sw = new M3Switch(this, on, mStore.accent, mStore.accentOn);
        r.addView(sw, new LinearLayout.LayoutParams(38, 22));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                if (onToggle != null) onToggle.onToggle(next, t2, sw);
            }
        });
        return r;
    }

    private View makeSimpleRow(String title, String sub, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(11, 8, 11, 8);
        r.setBackground(rowSel());
        M3Dialog.attachPressScale(r);
        if (click != null) r.setOnClickListener(click);
        TextView t1 = new TextView(this);
        t1.setText(title); t1.setTypeface(mBold); t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f); t1.setTextColor(INK);
        r.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(sub); t2.setTypeface(mNorm); t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f); t2.setTextColor(INK2);
        t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(t2);
        r.setTag(t2);
        return r;
    }

    private View makeInfoRow(String k, String v) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(11, 7, 11, 7);
        TextView t1 = new TextView(this);
        t1.setText(k); t1.setTypeface(mBold); t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f); t1.setTextColor(INK);
        r.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(v); t2.setTypeface(mNorm); t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f); t2.setTextColor(INK2);
        r.addView(t2);
        return r;
    }

    private View makeLinkRow(String title, final String action) {
        return makeSimpleRow(title, "Opens system detail screen", new View.OnClickListener() {
            @Override public void onClick(View v) { openIntent(new Intent(action)); }
        });
    }

    private TextView makeChoicePill(String text, boolean active, View.OnClickListener click, int rightGap) {
        TextView tv = new TextView(this);
        tv.setText(text); tv.setTypeface(active ? mBold : mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f); tv.setGravity(Gravity.CENTER); tv.setSingleLine(true);
        tv.setBackground(roundRect(active ? mStore.accent : PILL, 11f, active ? 0 : OUTLINE, active ? 0 : 1));
        tv.setTextColor(active ? mStore.accentOn : INK2);
        M3Dialog.attachPressScale(tv);
        tv.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = rightGap;
        tv.setLayoutParams(lp);
        return tv;
    }

    private void openIntent(Intent i) {
        try { startActivity(i); } catch (Throwable e) { toast("Screen unavailable"); }
    }

    private int batteryPct() {
        Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bi == null) return 0;
        int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return lvl >= 0 && sc > 0 ? Math.round(lvl * 100f / sc) : 0;
    }

    @SuppressWarnings("deprecation")
    private String storageShortSummary() {
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long bs = sf.getBlockSize();
            long freeMb = (sf.getAvailableBlocks() * bs) / (1024L * 1024L);
            return freeMb + " MB free (/data)";
        } catch (Throwable ignored) { return "Internal & SD"; }
    }

    private boolean getMobileDataEnabled(ConnectivityManager cm) {
        if (cm == null) return false;
        try {
            Method m = cm.getClass().getDeclaredMethod("getMobileDataEnabled");
            m.setAccessible(true);
            return Boolean.TRUE.equals(m.invoke(cm));
        } catch (Throwable ignored) { return false; }
    }

    private void setMobileDataEnabled(ConnectivityManager cm, boolean en) {
        if (cm == null) return;
        try {
            Method m = cm.getClass().getDeclaredMethod("setMobileDataEnabled", boolean.class);
            m.setAccessible(true);
            m.invoke(cm, en);
        } catch (Throwable ignored) { toast("Needs telephony service"); }
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private static StateListDrawable rowSel() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, roundRect(PILL, 10f, 0, 0));
        s.addState(new int[] {}, roundRect(0x00000000, 10f, 0, 0));
        return s;
    }

    private static GradientDrawable oval(int col) { GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(col); return g; }
    private static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
        return g;
    }
    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
