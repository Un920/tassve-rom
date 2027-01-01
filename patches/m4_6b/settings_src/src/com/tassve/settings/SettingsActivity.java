package com.tassve.settings;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Stack;

/**
 * Ground-up Google Pixel Material 3 Settings (Android 15/16 grouped-card style).
 * Zero stock KitKat Holo screens, zero fallback to legacy com.android.settings!
 */
public final class SettingsActivity extends Activity {
    private static final int C_NET = 0xFF8AB4F8;
    private static final int C_BT = 0xFF7DD9B2;
    private static final int C_APPS = 0xFFFFB4AB;
    private static final int C_NOTIF = 0xFFF2B8D4;
    private static final int C_BATT = 0xFFA6DA95;
    private static final int C_STOR = 0xFFF5C36B;
    private static final int C_SOUND = 0xFFC6A0F6;
    private static final int C_DISP = 0xFF89DCEB;
    private static final int C_SEC = 0xFFF28B82;
    private static final int C_SYS = 0xFFB5B0C0;
    private static final int C_ABOUT = 0xFF9FB4CC;

    SettingsStore mStore;
    Typeface mBold, mNorm;
    int mPage = SearchIndex.PAGE_HOME;
    boolean mLockVerified = false;
    private final Stack<Integer> mBackStack = new Stack<Integer>();
    private String mAppInfoPkg = "";
    private String mQuery = "";
    private boolean mRxReg = false;
    private boolean mRadioReg = false;
    private boolean mFirstResume = true;

    private LinearLayout mRoot, mTopBar, mSearchWrap, mContent, mHeroTitleWrap;
    private TextView mCompactTitle, mHeroTitle;
    private ImageView mBackBtn, mSearchClear;
    private EditText mSearchInput;
    private ScrollView mScroll;

    private final List<BluetoothDevice> mBtFound = new ArrayList<BluetoothDevice>();

    private android.database.ContentObserver mRotateObs;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int oldAcc = mStore.accent, oldOn = mStore.accentOn, oldTint = mStore.blurTint;
            String oldShape = mStore.iconShape;
            boolean oldThemed = mStore.themedIcons, oldSearch = mStore.showSearchBar, oldBlur = mStore.drawerBlur;
            mStore.reload(i);
            boolean visualChanged = oldAcc != mStore.accent || oldOn != mStore.accentOn
                    || oldTint != mStore.blurTint || !String.valueOf(oldShape).equals(mStore.iconShape)
                    || oldThemed != mStore.themedIcons || oldSearch != mStore.showSearchBar
                    || oldBlur != mStore.drawerBlur;
            if (visualChanged) renderKeepScroll();
        }
    };

    private final BroadcastReceiver mRadioRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String act = i.getAction();
            if (WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(act)
                    || WifiManager.WIFI_STATE_CHANGED_ACTION.equals(act)) {
                if (mPage == SearchIndex.PAGE_NET) renderKeepScroll();
            } else if (BluetoothDevice.ACTION_FOUND.equals(act)) {
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d != null && d.getAddress() != null) {
                    boolean dup = false;
                    for (BluetoothDevice ex : mBtFound) {
                        if (d.getAddress().equals(ex.getAddress())) { dup = true; break; }
                    }
                    if (!dup) {
                        mBtFound.add(d);
                        if (mPage == SearchIndex.PAGE_BT) renderKeepScroll();
                    }
                }
            } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(act)) {
                int st = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1);
                if (st == BluetoothAdapter.STATE_ON
                        && SettingsStore.getInt(getContentResolver(), SettingsStore.KEY_BT_PERM_DISC, 0) != 0) {
                    NetworkPages.applyBtPermanentDiscoverable(BluetoothAdapter.getDefaultAdapter(), true);
                }
                if (mPage == SearchIndex.PAGE_BT || mPage == SearchIndex.PAGE_BT_DETAIL) renderKeepScroll();
            } else if ("com.tassve.ACTION_QS_SYNC".equals(act)) {
                if (android.os.SystemClock.uptimeMillis() - SettingsStore.sSelfRotateTs < 700L) return;
                if (mPage == SearchIndex.PAGE_ACCESSIBILITY || mPage == SearchIndex.PAGE_DISPLAY) renderKeepScroll();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mStore = new SettingsStore(this);
        mBold = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        buildShell();
        handleIntent(getIntent(), false);
        render(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (handleIntent(intent, true)) {
            render(true);
        }
    }

    private boolean handleIntent(Intent intent, boolean resetStack) {
        if (intent == null) return false;
        String act = intent.getAction();
        if (act == null || Intent.ACTION_MAIN.equals(act) || Settings.ACTION_SETTINGS.equals(act)) {
            if (resetStack) {
                mBackStack.clear();
                mPage = SearchIndex.PAGE_HOME;
                return true;
            }
            return false;
        }
        int target = -1;
        if (Settings.ACTION_WIFI_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_WIFI;
        } else if (Settings.ACTION_DATA_ROAMING_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_MOBILE;
        } else if (Settings.ACTION_WIRELESS_SETTINGS.equals(act)
                || Settings.ACTION_AIRPLANE_MODE_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_NET;
        } else if (Settings.ACTION_BLUETOOTH_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_BT_DETAIL;
        } else if ("android.settings.VPN_SETTINGS".equals(act) || "android.net.vpn.SETTINGS".equals(act)) {
            target = SearchIndex.PAGE_VPN;
        } else if ("android.settings.APN_SETTINGS".equals(act)) {
            target = SearchIndex.PAGE_APN;
        } else if (Settings.ACTION_LOCATION_SOURCE_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_LOCATION;
        } else if (Settings.ACTION_ACCESSIBILITY_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_ACCESSIBILITY;
        } else if ("android.settings.MANAGE_DEFAULT_APPS_SETTINGS".equals(act)) {
            target = SearchIndex.PAGE_DEFAULT_APPS;
        } else if (Settings.ACTION_DISPLAY_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_DISPLAY;
        } else if (Settings.ACTION_SOUND_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_SOUND;
        } else if (Settings.ACTION_APPLICATION_SETTINGS.equals(act)
                || Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS.equals(act)
                || Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_APPS;
        } else if (Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(act)) {
            Uri data = intent.getData();
            if (data != null && data.getSchemeSpecificPart() != null) {
                mAppInfoPkg = data.getSchemeSpecificPart();
                target = SearchIndex.PAGE_APP_INFO;
            } else {
                target = SearchIndex.PAGE_APPS;
            }
        } else if (Settings.ACTION_SECURITY_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_SECURITY;
        } else if (Settings.ACTION_DATE_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_DATETIME;
        } else if (Settings.ACTION_LOCALE_SETTINGS.equals(act)
                || Settings.ACTION_INPUT_METHOD_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_LANGUAGES;
        } else if (Settings.ACTION_DEVICE_INFO_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_ABOUT;
        } else if (Settings.ACTION_INTERNAL_STORAGE_SETTINGS.equals(act)
                || Settings.ACTION_MEMORY_CARD_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_STORAGE;
        } else if (Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS.equals(act)) {
            target = SearchIndex.PAGE_DEVELOPER;
        } else if ("android.settings.NOTIFICATION_SETTINGS".equals(act)) {
            target = SearchIndex.PAGE_NOTIF;
        } else if (Intent.ACTION_POWER_USAGE_SUMMARY.equals(act)) {
            target = SearchIndex.PAGE_BATTERY;
        }
        if (target >= 0) {
            mBackStack.clear();
            mPage = target;
            return true;
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mRxReg) {
            registerReceiver(mThemeRx, new IntentFilter(SettingsStore.ACTION_THEME));
            mRxReg = true;
        }
        if (!mRadioReg) {
            IntentFilter rf = new IntentFilter();
            rf.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
            rf.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
            rf.addAction(BluetoothDevice.ACTION_FOUND);
            rf.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            rf.addAction("com.tassve.ACTION_QS_SYNC");
            registerReceiver(mRadioRx, rf);
            mRadioReg = true;
        }
        if (mRotateObs == null) {
            mRotateObs = new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
                @Override public void onChange(boolean selfChange) {
                    if (android.os.SystemClock.uptimeMillis() - SettingsStore.sSelfRotateTs < 700L) return;
                    if (mPage == SearchIndex.PAGE_ACCESSIBILITY || mPage == SearchIndex.PAGE_DISPLAY) renderKeepScroll();
                }
            };
            try {
                getContentResolver().registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, mRotateObs);
            } catch (Throwable ignored) {}
        }
        mStore.reload(null);
        if (mFirstResume) {
            mFirstResume = false;
        } else {
            renderKeepScroll();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        mLockVerified = false;
        MediaDisplayPages.stopPreview();
        if (mRxReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mRxReg = false; }
        if (mRadioReg) { try { unregisterReceiver(mRadioRx); } catch (IllegalArgumentException ignored) {} mRadioReg = false; }
        if (mRotateObs != null) { try { getContentResolver().unregisterContentObserver(mRotateObs); } catch (Throwable ignored) {} mRotateObs = null; }
    }

    private static boolean isLockPage(int p) {
        return p == SearchIndex.PAGE_SCREEN_LOCK
                || p == SearchIndex.PAGE_CONFIRM_LOCK
                || p == SearchIndex.PAGE_SET_PIN
                || p == SearchIndex.PAGE_SET_PASSWORD
                || p == SearchIndex.PAGE_SET_PATTERN;
    }

    void replacePage(int page) {
        if (page == mPage) return;
        hideKeyboard();
        mPage = page;
        animateNavigate(true);
    }

    @Override
    public void onBackPressed() {
        MediaDisplayPages.stopPreview();
        if (mPage == SearchIndex.PAGE_HOME && mQuery.length() > 0) {
            mQuery = "";
            mSearchInput.setText("");
            hideKeyboard();
            renderContent(true);
            return;
        }
        if (!mBackStack.isEmpty()) {
            int prev = mBackStack.pop();
            if (!isLockPage(prev)) mLockVerified = false;
            mPage = prev;
            animateNavigate(false);
            return;
        }
        if (mPage != SearchIndex.PAGE_HOME) {
            mLockVerified = false;
            mPage = SearchIndex.PAGE_HOME;
            animateNavigate(false);
            return;
        }
        super.onBackPressed();
    }

    void navigateTo(int page, boolean forward) {
        if (page == SearchIndex.PAGE_STYLE) {
            hideKeyboard();
            try {
                Intent i = new Intent();
                i.setClassName("com.tassve.style", "com.tassve.style.StyleActivity");
                startActivity(i);
                return;
            } catch (Throwable ignored) {}
        }
        if (page == SearchIndex.PAGE_SCREEN_LOCK && !mLockVerified
                && SecuritySystemExtras.isSecureLock(this)) {
            page = SearchIndex.PAGE_CONFIRM_LOCK;
        }
        if (!isLockPage(page)) {
            mLockVerified = false;
        }
        if (page == mPage) return;
        hideKeyboard();
        if (forward) mBackStack.push(mPage);
        mPage = page;
        animateNavigate(forward);
    }

    void openAppInfo(String pkg) {
        mAppInfoPkg = pkg;
        navigateTo(SearchIndex.PAGE_APP_INFO, true);
    }

    private void animateNavigate(boolean forward) {
        render(true);
        final long dur = mStore.animMs(280L);
        mContent.animate().cancel();
        mCompactTitle.animate().cancel();
        if (dur <= 0L) {
            mContent.setTranslationX(0f);
            mContent.setAlpha(1f);
            mCompactTitle.setTranslationX(0f);
            mCompactTitle.setAlpha(1f);
            return;
        }
        final float startX = forward ? 64f : -64f;
        final Interpolator interp = new DecelerateInterpolator(2.4f);
        mContent.setTranslationX(startX);
        mContent.setAlpha(0.18f);
        mCompactTitle.setTranslationX(startX * 0.45f);
        mCompactTitle.setAlpha(0.18f);
        final ViewTreeObserver vto = mContent.getViewTreeObserver();
        vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                ViewTreeObserver cur = mContent.getViewTreeObserver();
                if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                mContent.animate().translationX(0f).alpha(1f).setDuration(dur).setInterpolator(interp).start();
                mCompactTitle.animate().translationX(0f).alpha(1f)
                        .setDuration(Math.max(120L, dur - 30L)).setInterpolator(interp).start();
                return true;
            }
        });
    }

    private void buildShell() {
        mRoot = new LinearLayout(this);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        mRoot.setBackgroundColor(M3Ui.WINDOW);
        mRoot.setPadding(0, M3Ui.statusBarPx(this), 0, 0);
        mRoot.setFocusable(true);
        mRoot.setFocusableInTouchMode(true);
        mRoot.requestFocus();

        // Compact sticky top bar (collapses seamlessly with large Home headline)
        mTopBar = new LinearLayout(this);
        mTopBar.setOrientation(LinearLayout.HORIZONTAL);
        mTopBar.setGravity(Gravity.CENTER_VERTICAL);
        mTopBar.setPadding(8, 5, 10, 5);
        mTopBar.setMinimumHeight(32);

        mBackBtn = new ImageView(this);
        mBackBtn.setImageResource(R.drawable.ic_back);
        mBackBtn.setPadding(5, 5, 5, 5);
        mBackBtn.setBackground(M3Ui.pillBg(M3Ui.WINDOW, M3Ui.CARD_PRESS, 14f));
        mBackBtn.setClickable(true);
        M3Dialog.attachPressScale(mBackBtn);
        mBackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        mTopBar.addView(mBackBtn, new LinearLayout.LayoutParams(26, 26));

        mCompactTitle = new TextView(this);
        mCompactTitle.setTypeface(mBold);
        mCompactTitle.setTextColor(M3Ui.INK);
        mCompactTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14.5f);
        mCompactTitle.setPadding(6, 0, 0, 0);
        mTopBar.addView(mCompactTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mRoot.addView(mTopBar);

        // Scrollable content area with collapsing large Google Sans headline on Home
        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(8, 0, 8, 16);

        // Collapsing large "Settings" headline wrapper (visible on Home)
        mHeroTitleWrap = new LinearLayout(this);
        mHeroTitleWrap.setOrientation(LinearLayout.VERTICAL);
        mHeroTitleWrap.setPadding(6, 2, 4, 8);
        mHeroTitle = new TextView(this);
        mHeroTitle.setText("Settings");
        mHeroTitle.setTypeface(mBold);
        mHeroTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        mHeroTitle.setTextColor(M3Ui.INK);
        mHeroTitleWrap.addView(mHeroTitle);
        inner.addView(mHeroTitleWrap);

        // Top rounded Search pill
        mSearchWrap = new LinearLayout(this);
        mSearchWrap.setOrientation(LinearLayout.HORIZONTAL);
        mSearchWrap.setGravity(Gravity.CENTER_VERTICAL);
        mSearchWrap.setPadding(11, 0, 8, 0);
        ImageView sic = new ImageView(this);
        sic.setImageResource(R.drawable.ic_search);
        sic.setColorFilter(M3Ui.INK2, PorterDuff.Mode.SRC_IN);
        mSearchWrap.addView(sic, new LinearLayout.LayoutParams(14, 14));

        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true);
        mSearchInput.setBackground(null);
        mSearchInput.setHint("Search settings");
        mSearchInput.setHintTextColor(M3Ui.HINT);
        mSearchInput.setTextColor(M3Ui.INK);
        mSearchInput.setTypeface(mNorm);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
        mSearchInput.setPadding(8, 0, 4, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s != null ? s.toString().trim() : "";
                mSearchClear.setVisibility(q.length() > 0 ? View.VISIBLE : View.GONE);
                if (!q.equals(mQuery)) {
                    mQuery = q;
                    mHeroTitleWrap.setVisibility(q.length() > 0 ? View.GONE : View.VISIBLE);
                    mScroll.scrollTo(0, 0);
                    renderContent(true);
                    updateCollapsingHeader();
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchWrap.addView(mSearchInput, new LinearLayout.LayoutParams(0, 30, 1f));

        mSearchClear = new ImageView(this);
        mSearchClear.setImageResource(R.drawable.ic_close);
        mSearchClear.setColorFilter(M3Ui.INK2, PorterDuff.Mode.SRC_IN);
        mSearchClear.setPadding(4, 4, 4, 4);
        mSearchClear.setVisibility(View.GONE);
        mSearchClear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mSearchInput.setText(""); }
        });
        mSearchWrap.addView(mSearchClear, new LinearLayout.LayoutParams(20, 20));

        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 32);
        swLp.bottomMargin = 10;
        inner.addView(mSearchWrap, swLp);

        mContent = new LinearLayout(this);
        mContent.setOrientation(LinearLayout.VERTICAL);
        inner.addView(mContent);

        mScroll.addView(inner);
        mRoot.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Collapsing large header scroll transition
        mScroll.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
            @Override public void onScrollChanged() { updateCollapsingHeader(); }
        });

        setContentView(mRoot);
    }

    private void updateCollapsingHeader() {
        int sy = mScroll.getScrollY();
        if (mPage == SearchIndex.PAGE_HOME) {
            if (mQuery.length() > 0) {
                mTopBar.setVisibility(View.VISIBLE);
                mCompactTitle.setAlpha(1f);
                mCompactTitle.setText("Search settings");
                mTopBar.setBackgroundColor(M3Ui.TOPBAR_SCROLLED);
                return;
            }
            float t = Math.max(0f, Math.min(1f, sy / 36f));
            mHeroTitle.setAlpha(1f - t);
            mHeroTitle.setTranslationY(-t * 6f);
            mCompactTitle.setAlpha(t);
            mCompactTitle.setText("Settings");
            mTopBar.setVisibility(sy < 4 ? View.INVISIBLE : View.VISIBLE);
            mTopBar.setBackgroundColor(M3Ui.mix(M3Ui.WINDOW, M3Ui.TOPBAR_SCROLLED, t));
        } else {
            mTopBar.setVisibility(View.VISIBLE);
            float t = Math.max(0f, Math.min(1f, sy / 24f));
            mCompactTitle.setAlpha(1f);
            mTopBar.setBackgroundColor(M3Ui.mix(M3Ui.WINDOW, M3Ui.TOPBAR_SCROLLED, t));
        }
    }

    void renderKeepScroll() {
        final int sy = mScroll.getScrollY();
        render(false);
        mScroll.post(new Runnable() {
            @Override public void run() {
                mScroll.scrollTo(0, sy);
                updateCollapsingHeader();
            }
        });
    }

    void render(boolean resetScroll) {
        mSearchWrap.setBackground(M3Ui.roundRect(0xFF24222D, 16f));
        mBackBtn.setColorFilter(M3Ui.INK, PorterDuff.Mode.SRC_IN);
        mBackBtn.setBackground(M3Ui.pillBg(0x00000000, M3Ui.CARD_PRESS, 14f));
        if (mPage == SearchIndex.PAGE_HOME) {
            mBackBtn.setVisibility(View.GONE);
            mHeroTitleWrap.setVisibility(mQuery.length() > 0 ? View.GONE : View.VISIBLE);
            mSearchWrap.setVisibility(View.VISIBLE);
            mCompactTitle.setText(mQuery.length() > 0 ? "Search settings" : "Settings");
            if (resetScroll) mRoot.requestFocus();
        } else {
            mBackBtn.setVisibility(View.VISIBLE);
            mHeroTitleWrap.setVisibility(View.GONE);
            mSearchWrap.setVisibility(View.GONE);
            mCompactTitle.setText(pageTitle(mPage));
        }
        renderContent(resetScroll);
        updateCollapsingHeader();
    }

    void renderContent(boolean resetScroll) {
        mContent.removeAllViews();
        switch (mPage) {
            case SearchIndex.PAGE_HOME:
                if (mQuery.length() > 0) renderSearchResults();
                else renderHome();
                break;
            case SearchIndex.PAGE_NET: NetworkPages.renderNetwork(this, mContent); break;
            case SearchIndex.PAGE_WIFI: NetworkPages.renderWifi(this, mContent); break;
            case SearchIndex.PAGE_MOBILE: NetworkPages.renderMobile(this, mContent); break;
            case SearchIndex.PAGE_HOTSPOT: NetworkPages.renderHotspot(this, mContent); break;
            case SearchIndex.PAGE_BT: NetworkPages.renderConnectedDevices(this, mContent); break;
            case SearchIndex.PAGE_BT_DETAIL: NetworkPages.renderBluetooth(this, mContent, mBtFound); break;
            case SearchIndex.PAGE_APPS: DevicePages.renderApps(this, mContent); break;
            case SearchIndex.PAGE_APP_INFO: DevicePages.renderAppInfo(this, mContent, mAppInfoPkg); break;
            case SearchIndex.PAGE_NOTIF: DevicePages.renderNotifications(this, mContent); break;
            case SearchIndex.PAGE_BATTERY: DevicePages.renderBattery(this, mContent); break;
            case SearchIndex.PAGE_STORAGE: DevicePages.renderStorage(this, mContent); break;
            case SearchIndex.PAGE_SOUND: MediaDisplayPages.renderSound(this, mContent); break;
            case SearchIndex.PAGE_DISPLAY: MediaDisplayPages.renderDisplay(this, mContent); break;
            case SearchIndex.PAGE_LOCKSCREEN: MediaDisplayPages.renderLockscreen(this, mContent); break;
            case SearchIndex.PAGE_STYLE: MediaDisplayPages.renderStyle(this, mContent); break;
            case SearchIndex.PAGE_SECURITY: SystemPages.renderSecurity(this, mContent); break;
            case SearchIndex.PAGE_SYSTEM: SystemPages.renderSystem(this, mContent); break;
            case SearchIndex.PAGE_LANGUAGES: SystemPages.renderLanguages(this, mContent); break;
            case SearchIndex.PAGE_DATETIME: SystemPages.renderDateTime(this, mContent); break;
            case SearchIndex.PAGE_DEVELOPER: SystemPages.renderDeveloper(this, mContent); break;
            case SearchIndex.PAGE_RESET: SystemPages.renderReset(this, mContent); break;
            case SearchIndex.PAGE_ABOUT: SystemPages.renderAbout(this, mContent); break;
            case SearchIndex.PAGE_LOCATION: LocationA11yPages.renderLocation(this, mContent); break;
            case SearchIndex.PAGE_ACCESSIBILITY: LocationA11yPages.renderAccessibility(this, mContent); break;
            case SearchIndex.PAGE_DEVICE_CARE: ExtraDevicePages.renderDeviceCare(this, mContent); break;
            case SearchIndex.PAGE_VPN: ConnectivityPages.renderVpn(this, mContent); break;
            case SearchIndex.PAGE_APN: ConnectivityPages.renderApn(this, mContent); break;
            case SearchIndex.PAGE_WIFI_DIRECT: ConnectivityPages.renderWifiDirect(this, mContent); break;
            case SearchIndex.PAGE_DEFAULT_APPS: ExtraDevicePages.renderDefaultApps(this, mContent); break;
            case SearchIndex.PAGE_APP_NOTIFS: ExtraDevicePages.renderAppNotifs(this, mContent); break;
            case SearchIndex.PAGE_RUNNING_SERVICES: ExtraDevicePages.renderRunningServices(this, mContent); break;
            case SearchIndex.PAGE_DICTIONARY: SecuritySystemExtras.renderDictionary(this, mContent); break;
            case SearchIndex.PAGE_SCREEN_LOCK: SecuritySystemExtras.renderScreenLock(this, mContent); break;
            case SearchIndex.PAGE_SET_PIN: SecuritySystemExtras.renderPinSetup(this, mContent); break;
            case SearchIndex.PAGE_SET_PASSWORD: SecuritySystemExtras.renderPasswordSetup(this, mContent); break;
            case SearchIndex.PAGE_SET_PATTERN: SecuritySystemExtras.renderPatternSetup(this, mContent); break;
            case SearchIndex.PAGE_CONFIRM_LOCK: SecuritySystemExtras.renderConfirmLock(this, mContent); break;
        }
        if (resetScroll) mScroll.scrollTo(0, 0);
    }

    private String pageTitle(int p) {
        switch (p) {
            case SearchIndex.PAGE_NET: return "Network & internet";
            case SearchIndex.PAGE_WIFI: return "Wi-Fi";
            case SearchIndex.PAGE_MOBILE: return "Mobile network";
            case SearchIndex.PAGE_HOTSPOT: return "Hotspot & tethering";
            case SearchIndex.PAGE_BT: return "Connected devices";
            case SearchIndex.PAGE_BT_DETAIL: return "Bluetooth";
            case SearchIndex.PAGE_APPS: return "Apps";
            case SearchIndex.PAGE_APP_INFO: return "App info";
            case SearchIndex.PAGE_NOTIF: return "Notifications";
            case SearchIndex.PAGE_BATTERY: return "Battery";
            case SearchIndex.PAGE_STORAGE: return "Storage";
            case SearchIndex.PAGE_SOUND: return "Sound & vibration";
            case SearchIndex.PAGE_DISPLAY: return "Display";
            case SearchIndex.PAGE_LOCKSCREEN: return "Lockscreen";
            case SearchIndex.PAGE_STYLE: return "Wallpaper & style";
            case SearchIndex.PAGE_SECURITY: return "Security";
            case SearchIndex.PAGE_SYSTEM: return "System";
            case SearchIndex.PAGE_LANGUAGES: return "Languages & input";
            case SearchIndex.PAGE_DATETIME: return "Date & time";
            case SearchIndex.PAGE_DEVELOPER: return "Developer options";
            case SearchIndex.PAGE_RESET: return "Reset options";
            case SearchIndex.PAGE_ABOUT: return "About phone";
            case SearchIndex.PAGE_LOCATION: return "Location";
            case SearchIndex.PAGE_ACCESSIBILITY: return "Accessibility";
            case SearchIndex.PAGE_DEVICE_CARE: return "Device care";
            case SearchIndex.PAGE_VPN: return "VPN";
            case SearchIndex.PAGE_APN: return "Access Point Names";
            case SearchIndex.PAGE_WIFI_DIRECT: return "Wi-Fi Direct";
            case SearchIndex.PAGE_DEFAULT_APPS: return "Default apps";
            case SearchIndex.PAGE_APP_NOTIFS: return "App notifications";
            case SearchIndex.PAGE_RUNNING_SERVICES: return "Running services";
            case SearchIndex.PAGE_DICTIONARY: return "Personal dictionary";
            case SearchIndex.PAGE_SCREEN_LOCK: return "Screen lock";
            case SearchIndex.PAGE_SET_PIN: return "Set PIN";
            case SearchIndex.PAGE_SET_PASSWORD: return "Set password";
            case SearchIndex.PAGE_SET_PATTERN: return "Set pattern";
            case SearchIndex.PAGE_CONFIRM_LOCK: return "Confirm your lock";
            default: return "Settings";
        }
    }

    private void renderHome() {
        // Group 1: Connectivity
        M3Ui.Group g1 = new M3Ui.Group(this);
        g1.add(catRow("Network & internet", "Wi-Fi, mobile, airplane", R.drawable.ic_wifi, C_NET, SearchIndex.PAGE_NET));
        g1.add(catRow("Connected devices", "Bluetooth, USB", R.drawable.ic_bt, C_BT, SearchIndex.PAGE_BT));
        M3Ui.addGroup(mContent, g1);

        // Group 2: Apps & Notifications
        M3Ui.Group g2 = new M3Ui.Group(this);
        g2.add(catRow("Apps", "Default apps, permissions, cache", R.drawable.ic_apps, C_APPS, SearchIndex.PAGE_APPS));
        g2.add(catRow("Default apps", "Home, SMS, phone, browser", R.drawable.ic_default_apps, C_APPS, SearchIndex.PAGE_DEFAULT_APPS));
        g2.add(catRow("Notifications", "App alerts, QS tiles, status bar", R.drawable.ic_notifications, C_NOTIF, SearchIndex.PAGE_NOTIF));
        M3Ui.addGroup(mContent, g2);

        // Group 3: Device care, Battery & Storage
        M3Ui.Group g3 = new M3Ui.Group(this);
        g3.add(catRow("Device care", "Battery, RAM, storage cleanup", R.drawable.ic_device_care, C_BATT, SearchIndex.PAGE_DEVICE_CARE));
        g3.add(catRow("Battery", batteryPct() + "% · schedule & usage", R.drawable.ic_battery, C_BATT, SearchIndex.PAGE_BATTERY));
        g3.add(catRow("Storage", storageShortSummary(), R.drawable.ic_storage, C_STOR, SearchIndex.PAGE_STORAGE));
        M3Ui.addGroup(mContent, g3);

        // Group 4: Personalization & Media
        M3Ui.Group g4 = new M3Ui.Group(this);
        g4.add(catRow("Sound & vibration", "Volumes, ringtones, alarm", R.drawable.ic_volume, C_SOUND, SearchIndex.PAGE_SOUND));
        g4.add(catRow("Display", "Brightness, font, wake, lockscreen", R.drawable.ic_display, C_DISP, SearchIndex.PAGE_DISPLAY));
        g4.add(catRow("Wallpaper & style", "Colors, icons, blur", R.drawable.ic_palette, mStore.accent, SearchIndex.PAGE_STYLE));
        M3Ui.addGroup(mContent, g4);

        // Group 5: Security, Location, Accessibility, System & About
        M3Ui.Group g5 = new M3Ui.Group(this);
        g5.add(catRow("Security", "PIN, pattern, password, auto-lock", R.drawable.ic_security, C_SEC, SearchIndex.PAGE_SECURITY));
        g5.add(catRow("Location", "GPS, accuracy mode, assisted GPS", R.drawable.ic_location, C_BT, SearchIndex.PAGE_LOCATION));
        g5.add(catRow("Accessibility", "Touch delay, services, balance", R.drawable.ic_accessibility, C_NET, SearchIndex.PAGE_ACCESSIBILITY));
        g5.add(catRow("System", "Languages, keyboards, date, dev", R.drawable.ic_settings, C_SYS, SearchIndex.PAGE_SYSTEM));
        g5.add(catRow("About phone", "Device name · GT-S5570I", R.drawable.ic_about, C_ABOUT, SearchIndex.PAGE_ABOUT));
        M3Ui.addGroup(mContent, g5);
    }

    private void renderSearchResults() {
        List<SearchIndex.Item> hits = SearchIndex.search(mQuery, mStore.accent);
        if (hits.isEmpty()) {
            mContent.addView(M3Ui.makeEmptyText(this, "No settings match \"" + mQuery + "\"", mNorm));
            return;
        }
        M3Ui.addSectionHeader(this, mContent, hits.size() + " results", mStore.accent, mBold);
        M3Ui.Group g = new M3Ui.Group(this);
        for (final SearchIndex.Item it : hits) {
            g.add(M3Ui.makeCategoryRow(this, it.title, it.sub, it.iconRes, it.badgeCol, mBold, mNorm,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            navigateTo(it.page, true);
                        }
                    }));
        }
        M3Ui.addGroup(mContent, g);
    }

    private View catRow(String title, String sub, int icon, int badge, final int page) {
        return M3Ui.makeCategoryRow(this, title, sub, icon, badge, mBold, mNorm,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { navigateTo(page, true); }
                });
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
        } catch (Throwable ignored) { return "Partitions & cache"; }
    }

    void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                View focus = getCurrentFocus();
                if (focus != null && focus.getWindowToken() != null) {
                    imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
                } else if (mSearchInput != null) {
                    imm.hideSoftInputFromWindow(mSearchInput.getWindowToken(), 0);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 902 && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("*/*");
                share.setPackage("com.android.bluetooth");
                share.putExtra(Intent.EXTRA_STREAM, data.getData());
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(share);
            } catch (Throwable e) {
                toast("Bluetooth send unavailable");
            }
        }
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
