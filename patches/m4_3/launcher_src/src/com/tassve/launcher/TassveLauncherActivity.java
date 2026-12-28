package com.tassve.launcher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Milestone 4.6A TassVELauncher:
 *  - Translucent status bar with wallpaper flowing continuously behind (#1)
 *  - Full-height unclipped 4x4 grid with real movable/resizable widgets (#8, #21)
 *  - Pixel zoom-out Home Overview with live miniature page previews (#9)
 *  - Animated dot-to-pill PageIndicatorView driven by real-time scroll offset (#24)
 *  - Interactive visibly-frosted AppDrawerSheet with swipe-down-to-close (#15, #22, #23)
 *  - Genuine SVG Material Symbols icons + zero solid-blob monochrome icons (#16)
 *  - Smooth ActivityOptions scale-up origin animations (#18)
 */
public final class TassveLauncherActivity extends Activity implements ThemeManager.Listener {
    private static final int REQ_PICK_GALLERY = 1043;

    private ThemeManager mTheme;
    private IconPackManager mIcons;
    private WallpaperBlurHelper mBlur;
    private LayoutStore mStore;

    private FrameLayout mRoot;
    private LinearLayout mHomeLayer;
    private LinearLayout mSearchPill;
    private TextView mSearchLabel;
    private WorkspaceView mWorkspace;
    private PageIndicatorView mPageIndicator;
    private LinearLayout mDockCapsule;
    private AppDrawerSheet mDrawer;
    private PageManagerOverlay mPageManager;

    private String mLastLaunchedPkg;
    private Bitmap mLastLaunchedIcon;
    private boolean mReturnAnimPending = false;
    private long mLastLaunchTimeMs = 0L;

    private int mStatusBarHeight = 19;
    private float mDockDownY;
    private boolean mDockSwiped = false;
    private int mTouchSlop;
    private boolean mReceiversRegistered = false;

    private final BroadcastReceiver mSysReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_WALLPAPER_CHANGED.equals(action)) {
                mBlur.invalidate();
                if (mDrawer != null) mDrawer.refreshBlur();
            } else if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                int lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int pct = (lvl >= 0 && sc > 0) ? Math.round(lvl * 100f / sc) : 50;
                boolean chg = (st == BatteryManager.BATTERY_STATUS_CHARGING
                        || st == BatteryManager.BATTERY_STATUS_FULL);
                if (mWorkspace != null) mWorkspace.setBatteryState(pct, chg);
            } else if (Intent.ACTION_TIME_TICK.equals(action)
                    || Intent.ACTION_TIME_CHANGED.equals(action)
                    || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                if (mWorkspace != null) mWorkspace.invalidate();
            } else {
                reloadAppsAndViews();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);

        mStatusBarHeight = resolveStatusBarHeight();
        mTouchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        mTheme = new ThemeManager(this, this);
        mIcons = new IconPackManager(this);
        mBlur = new WallpaperBlurHelper(this);
        mStore = new LayoutStore(this);

        List<AppItem> installed = mStore.queryLaunchableApps();
        mStore.load(installed);

        FrameLayout root = new FrameLayout(this);
        mRoot = root;
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // 1. Main Home layer (zero hardcoded clock header!)
        mHomeLayer = new LinearLayout(this);
        mHomeLayer.setOrientation(LinearLayout.VERTICAL);
        mHomeLayer.setClipChildren(false);
        mHomeLayer.setClipToPadding(false);
        mHomeLayer.setPadding(0, mStatusBarHeight + 4, 0, 8);
        root.addView(mHomeLayer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Optional local search bar pill (tassve_show_search_bar=1)
        mSearchPill = new LinearLayout(this);
        mSearchPill.setOrientation(LinearLayout.HORIZONTAL);
        mSearchPill.setGravity(Gravity.CENTER_VERTICAL);
        mSearchPill.setPadding(10, 0, 12, 0);
        View magIcon = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.4f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(ThemeManager.INK_SECONDARY);
            }
            @Override
            protected void onDraw(Canvas canvas) {
                canvas.drawCircle(5.5f, 5.5f, 3.5f, p);
                canvas.drawLine(8.2f, 8.2f, 11.2f, 11.2f, p);
            }
        };
        LinearLayout.LayoutParams magLp = new LinearLayout.LayoutParams(13, 13);
        magLp.rightMargin = 6;
        mSearchPill.addView(magIcon, magLp);
        mSearchLabel = new TextView(this);
        mSearchLabel.setText("Search apps");
        mSearchLabel.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        mSearchLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mSearchLabel.setTextColor(ThemeManager.INK_SECONDARY);
        mSearchPill.addView(mSearchLabel);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24);
        spLp.setMargins(12, 2, 12, 4);
        mSearchPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mDrawer.open(true);
            }
        });
        mHomeLayer.addView(mSearchPill, spLp);

        // Full-height unclipped 4x4 Workspace (movable/resizable widgets + app icons!)
        mWorkspace = new WorkspaceView(this, mStore, mIcons, mTheme, new WorkspaceView.Callbacks() {
            @Override
            public void onLaunchApp(AppItem item, int iconLeft, int iconTop, int iconW, int iconH) {
                launchApp(item, mWorkspace, iconLeft, iconTop, iconW, iconH);
            }

            @Override
            public void onLongPressEmpty() {
                mPageManager.open();
            }

            @Override
            public void onSwipeUpDrawer() {
                mDrawer.open(false);
            }

            @Override
            public void onSwipeDownShade() {
                expandNotificationShade();
            }

            @Override
            public void onScrollProgress(float pageOffset, int pageCount) {
                if (mPageIndicator != null) {
                    mPageIndicator.setState(pageOffset, pageCount, mTheme.accentColor);
                }
            }

            @Override
            public void onLayoutModified() {
                if (mPageManager.isOpen()) mPageManager.rebuild();
            }

            @Override
            public void onWidgetTap(WidgetItem widget) {
                try {
                    if (WidgetItem.TYPE_STACKED_CLOCK.equals(widget.type)
                            || WidgetItem.TYPE_SCALLOPED_CLOCK.equals(widget.type)) {
                        Intent i = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } else if (WidgetItem.TYPE_BATTERY_PILL.equals(widget.type)) {
                        Intent i = new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } else {
                        Intent i = new Intent(Settings.ACTION_SETTINGS);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    }
                } catch (Exception ignored) {
                }
            }
        });
        mHomeLayer.addView(mWorkspace, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Animated Pixel dot-to-pill page indicator (#24) + subtle drawer chevron
        LinearLayout indicatorRow = new LinearLayout(this);
        indicatorRow.setOrientation(LinearLayout.VERTICAL);
        indicatorRow.setGravity(Gravity.CENTER_HORIZONTAL);
        indicatorRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mDrawer.open(false);
            }
        });

        mPageIndicator = new PageIndicatorView(this);
        indicatorRow.addView(mPageIndicator, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 8));

        View chevron = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();
            {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.5f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(0xAAF4EFF4);
            }
            @Override
            protected void onDraw(Canvas canvas) {
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                path.reset();
                path.moveTo(cx - 5f, cy + 2f);
                path.lineTo(cx, cy - 2f);
                path.lineTo(cx + 5f, cy + 2f);
                canvas.drawPath(path, p);
            }
        };
        indicatorRow.addView(chevron, new LinearLayout.LayoutParams(40, 8));

        mHomeLayer.addView(indicatorRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 16));

        // Floating rounded 4-icon dock capsule
        mDockCapsule = new LinearLayout(this);
        mDockCapsule.setOrientation(LinearLayout.HORIZONTAL);
        mDockCapsule.setGravity(Gravity.CENTER_VERTICAL);
        mDockCapsule.setPadding(6, 5, 6, 5);
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 48);
        dockLp.setMargins(10, 2, 10, 0);
        mDockCapsule.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    mDockDownY = ev.getRawY();
                } else if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    if (mDockDownY - ev.getRawY() > mTouchSlop * 1.4f) {
                        mDrawer.open(false);
                        return true;
                    }
                }
                return false;
            }
        });
        mHomeLayer.addView(mDockCapsule, dockLp);

        // 2. Frosted interactive App Drawer sheet
        mDrawer = new AppDrawerSheet(this, mIcons, mBlur, mStore, mTheme, new AppDrawerSheet.Callbacks() {
            @Override
            public void onLaunchApp(AppItem item, View anchor) {
                launchApp(item, anchor, 0, 0, anchor.getWidth(), anchor.getHeight());
                mDrawer.close();
            }

            @Override
            public void onAddToHome(AppItem item) {
                int target = mStore.addItemToPage(item, mWorkspace.getCurrentPage(), mWorkspace.getMaxSlots());
                mDrawer.close();
                mWorkspace.smoothScrollToPage(target);
                mWorkspace.invalidate();
                mPageIndicator.setState(target, mStore.pages.size(), mTheme.accentColor);
                Toast.makeText(TassveLauncherActivity.this,
                        "Added " + item.label + " to Page " + (target + 1), Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onOpenAppInfo(AppItem item) {
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + item.packageName));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception ignored) {
                }
            }

            @Override
            public void onHideApp(AppItem item) {
                mStore.hiddenApps.add(item.packageName);
                mStore.save();
                mDrawer.refreshFilter();
                Toast.makeText(TassveLauncherActivity.this,
                        "Hidden " + item.label + " (restore in Home settings)", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onDismissRequested() {
                mDrawer.close();
            }
        });
        mDrawer.setStatusBarPadding(mStatusBarHeight);
        mDrawer.setApps(installed);
        root.addView(mDrawer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 3. Pixel Zoom-Out Home Overview (#9)
        mPageManager = new PageManagerOverlay(this, mStore, mWorkspace, mTheme, new PageManagerOverlay.Callbacks() {
            @Override
            public void onPagesChanged(int jumpToPage) {
                mWorkspace.snapToPage(jumpToPage);
                mPageIndicator.setState(mWorkspace.getCurrentPage(), mStore.pages.size(), mTheme.accentColor);
            }

            @Override
            public void onPickWallpaperStyle() {
                mPageManager.close();
                try {
                    Intent i = new Intent();
                    i.setComponent(new ComponentName("com.tassve.style", "com.tassve.style.StyleActivity"));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception e) {
                    showWallpaperPicker();
                }
            }

            @Override
            public void onOpenWidgetsSheet() {
                showWidgetsPicker();
            }

            @Override
            public void onOpenHomeSettings() {
                showHomeSettingsDialog();
            }

            @Override
            public void onDismiss() {
                mPageManager.close();
            }
        });
        root.addView(mPageManager, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);
        applyThemeAll();
        registerReceivers();

        // Warm up cached pre-blurred wallpaper once
        root.post(new Runnable() {
            @Override
            public void run() {
                android.content.SharedPreferences prefs = getSharedPreferences("tassve_launcher_prefs", MODE_PRIVATE);
                if (!prefs.getBoolean("default_wp_seeded", false)) {
                    if (mBlur.applyBundledWallpaper("wp_pixel_lavender")) {
                        prefs.edit().putBoolean("default_wp_seeded", true).apply();
                    }
                }
                mBlur.getBlurredWallpaper();
                if (mDrawer != null) mDrawer.refreshBlur();
            }
        });
    }

    private void registerReceivers() {
        mTheme.register();
        if (!mReceiversRegistered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_WALLPAPER_CHANGED);
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            Intent sticky = registerReceiver(mSysReceiver, f);
            if (sticky != null) {
                int lvl = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                if (lvl >= 0 && sc > 0) {
                    mWorkspace.setBatteryState(Math.round(lvl * 100f / sc),
                            st == BatteryManager.BATTERY_STATUS_CHARGING
                                    || st == BatteryManager.BATTERY_STATUS_FULL);
                }
            }

            IntentFilter pkgF = new IntentFilter();
            pkgF.addAction(Intent.ACTION_PACKAGE_ADDED);
            pkgF.addAction(Intent.ACTION_PACKAGE_REMOVED);
            pkgF.addAction(Intent.ACTION_PACKAGE_CHANGED);
            pkgF.addDataScheme("package");
            registerReceiver(mSysReceiver, pkgF);
            mReceiversRegistered = true;
        }
    }

    private void expandNotificationShade() {
        try {
            Object sbm = getSystemService("statusbar");
            if (sbm != null) {
                java.lang.reflect.Method m = sbm.getClass().getMethod("expandNotificationsPanel");
                m.invoke(sbm);
            }
        } catch (Throwable ignored) {
        }
    }

    private float mRootDownX, mRootDownY;
    private boolean mRootShadeTriggered;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (mDrawer != null && !mDrawer.isOpen() && mPageManager != null && !mPageManager.isOpen()) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                mRootDownX = ev.getRawX();
                mRootDownY = ev.getRawY();
                mRootShadeTriggered = false;
            } else if (act == MotionEvent.ACTION_MOVE && !mRootShadeTriggered && mRootDownY > mStatusBarHeight + 2) {
                float dx = ev.getRawX() - mRootDownX;
                float dy = ev.getRawY() - mRootDownY;
                if (dy > mTouchSlop * 2.0f && dy > Math.abs(dx) * 1.4f) {
                    mRootShadeTriggered = true;
                    MotionEvent cancel = MotionEvent.obtain(ev);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    expandNotificationShade();
                    return true;
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                mRootShadeTriggered = false;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mWorkspace != null) mWorkspace.invalidate();
        if (mReturnAnimPending && (System.currentTimeMillis() - mLastLaunchTimeMs > 180L)) {
            playReturnToHomeTransition();
        } else {
            resetHomeLayerTransform();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (mDrawer.isOpen()) mDrawer.close();
        if (mPageManager.isOpen()) mPageManager.close();
        mWorkspace.clearWidgetSelection();
        mWorkspace.smoothScrollToPage(mStore.mainPage);
        if (mReturnAnimPending) {
            playReturnToHomeTransition();
        }
    }

    private void resetHomeLayerTransform() {
        if (mHomeLayer != null) {
            mHomeLayer.animate().cancel();
            mHomeLayer.setScaleX(1f);
            mHomeLayer.setScaleY(1f);
            mHomeLayer.setAlpha(1f);
        }
    }

    private Rect findHomeIconRectInRoot(String pkg) {
        if (pkg == null || mRoot == null) return null;
        int[] rootLoc = new int[2];
        mRoot.getLocationOnScreen(rootLoc);

        // 1. Check current Home Workspace page
        if (mWorkspace != null) {
            Rect local = mWorkspace.findIconLocalRect(pkg);
            if (local != null) {
                int[] wsLoc = new int[2];
                mWorkspace.getLocationOnScreen(wsLoc);
                local.offset(wsLoc[0] - rootLoc[0], wsLoc[1] - rootLoc[1]);
                return local;
            }
        }
        // 2. Check Dock capsule
        if (mDockCapsule != null && mStore != null) {
            for (int i = 0; i < mStore.dock.size() && i < mDockCapsule.getChildCount(); i++) {
                if (pkg.equals(mStore.dock.get(i).packageName)) {
                    View child = mDockCapsule.getChildAt(i);
                    int[] cLoc = new int[2];
                    child.getLocationOnScreen(cLoc);
                    return new Rect(
                            cLoc[0] - rootLoc[0],
                            cLoc[1] - rootLoc[1],
                            cLoc[0] - rootLoc[0] + child.getWidth(),
                            cLoc[1] - rootLoc[1] + child.getHeight());
                }
            }
        }
        return null;
    }

    private void playReturnToHomeTransition() {
        mReturnAnimPending = false;
        final String pkg = mLastLaunchedPkg;
        final Bitmap icon = mLastLaunchedIcon;
        final Rect target = findHomeIconRectInRoot(pkg);
        AppReturnMorphOverlay.play(mRoot, mHomeLayer, icon, target, new Runnable() {
            @Override
            public void run() {
                if (target != null && mWorkspace != null) {
                    mWorkspace.invalidate();
                }
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (mPageManager.isOpen()) mPageManager.close();
        else if (mDrawer.isOpen()) mDrawer.close();
        else mWorkspace.clearWidgetSelection();
    }

    @Override
    public void onThemeChanged(ThemeManager theme) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                applyThemeAll();
            }
        });
    }

    private void applyThemeAll() {
        mIcons.syncTheme(mTheme);
        mSearchPill.setVisibility(mTheme.showSearchBar ? View.VISIBLE : View.GONE);
        GradientDrawable spBg = new GradientDrawable();
        spBg.setColor(0xC81D1B24);
        spBg.setCornerRadius(12f);
        spBg.setStroke(1, mTheme.withAlpha(mTheme.accentColor, 0x55));
        mSearchPill.setBackground(spBg);
        mSearchLabel.setTextColor(ThemeManager.INK_SECONDARY);

        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(0xB81D1B24);
        dockBg.setCornerRadius(16f);
        dockBg.setStroke(1, 0x44FFFFFF);
        mDockCapsule.setBackground(dockBg);

        mWorkspace.applyTheme(mTheme);
        renderDock();
        mPageIndicator.setState(mWorkspace.getCurrentPage(), mStore.pages.size(), mTheme.accentColor);
        mDrawer.applyTheme(mTheme);
        mPageManager.applyTheme(mTheme);
    }

    private void reloadAppsAndViews() {
        List<AppItem> installed = mStore.queryLaunchableApps();
        mStore.load(installed);
        mDrawer.setApps(installed);
        renderDock();
        mWorkspace.invalidate();
        mPageIndicator.setState(mWorkspace.getCurrentPage(), mStore.pages.size(), mTheme.accentColor);
    }

    private void renderDock() {
        mDockCapsule.removeAllViews();
        for (int i = 0; i < mStore.dock.size(); i++) {
            final AppItem item = mStore.dock.get(i);
            final ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(mIcons.getIcon(item, mTheme));
            iv.setPadding(2, 1, 2, 1);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mDockSwiped) { mDockSwiped = false; return; }
                    launchApp(item, iv, 0, 0, iv.getWidth(), iv.getHeight());
                }
            });
            iv.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent ev) {
                    int action = ev.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        mDockDownY = ev.getRawY();
                        mDockSwiped = false;
                    } else if (action == MotionEvent.ACTION_MOVE) {
                        if (!mDockSwiped && mDockDownY - ev.getRawY() > mTouchSlop * 1.1f) {
                            mDockSwiped = true;
                            v.setPressed(false);
                            mDrawer.open(false);
                            return true;
                        }
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        if (mDockSwiped) {
                            v.setPressed(false);
                            mDockSwiped = false;
                            return true;
                        }
                    }
                    return false;
                }
            });
            mDockCapsule.addView(iv, new LinearLayout.LayoutParams(0, IconPackManager.ICON_PX + 2, 1f));
        }
    }

    private void launchApp(AppItem item, View anchor, int startX, int startY, int startW, int startH) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        intent.setComponent(new ComponentName(item.packageName, item.className));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            mLastLaunchedPkg = item.packageName;
            mLastLaunchedIcon = mIcons != null ? mIcons.getIcon(item, mTheme) : null;
            mLastLaunchTimeMs = System.currentTimeMillis();
            mReturnAnimPending = true;

            if (mHomeLayer != null) {
                mHomeLayer.animate().cancel();
                mHomeLayer.animate()
                        .scaleX(0.92f)
                        .scaleY(0.92f)
                        .alpha(0.65f)
                        .setDuration(350L)
                        .setInterpolator(PixelPathInterpolator.emphasized())
                        .start();
            }

            if (anchor != null && startW > 0 && startH > 0) {
                ActivityOptions opts = ActivityOptions.makeScaleUpAnimation(
                        anchor, startX, startY, startW, startH);
                startActivity(intent, opts.toBundle());
            } else {
                startActivity(intent);
            }
        } catch (Exception e) {
            mReturnAnimPending = false;
            resetHomeLayerTransform();
            Toast.makeText(this, "Cannot open " + item.label, Toast.LENGTH_SHORT).show();
        }
    }

    private void showWidgetsPicker() {
        final CharSequence[] labels = {
                "Stacked Pixel Clock (4×2)",
                "Scalloped Analog Clock (2×2)",
                "At a Glance (4×1)",
                "Battery & RAM Pill (4×1)"
        };
        final String[] types = {
                WidgetItem.TYPE_STACKED_CLOCK,
                WidgetItem.TYPE_SCALLOPED_CLOCK,
                WidgetItem.TYPE_AT_A_GLANCE,
                WidgetItem.TYPE_BATTERY_PILL
        };
        final int[] sx = {4, 2, 4, 4};
        final int[] sy = {2, 2, 1, 1};
        new AlertDialog.Builder(this)
                .setTitle("Add Widget")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int page = mStore.addWidget(mWorkspace.getCurrentPage(), types[which], sx[which], sy[which]);
                        mPageManager.close();
                        mWorkspace.smoothScrollToPage(page);
                        mWorkspace.invalidate();
                        mPageIndicator.setState(page, mStore.pages.size(), mTheme.accentColor);
                        Toast.makeText(TassveLauncherActivity.this,
                                "Added " + WidgetItem.labelFor(types[which]), Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showHomeSettingsDialog() {
        final List<String> opts = new ArrayList<String>();
        opts.add("Drawer sort: " + ("az".equals(mStore.sortMode) ? "A–Z" : "Custom"));
        opts.add("Hidden apps (" + mStore.hiddenApps.size() + ")");
        opts.add("Wallpaper picker");
        opts.add("System Settings");
        new AlertDialog.Builder(this)
                .setTitle("Home Settings")
                .setItems(opts.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            mStore.sortMode = "az".equals(mStore.sortMode) ? "custom" : "az";
                            mStore.save();
                            mDrawer.refreshFilter();
                            Toast.makeText(TassveLauncherActivity.this,
                                    "Drawer sort: " + mStore.sortMode, Toast.LENGTH_SHORT).show();
                        } else if (which == 1) {
                            showHiddenAppsDialog();
                        } else if (which == 2) {
                            showWallpaperPicker();
                        } else {
                            mPageManager.close();
                            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        }
                    }
                })
                .show();
    }

    private void showHiddenAppsDialog() {
        if (mStore.hiddenApps.isEmpty()) {
            Toast.makeText(this, "No hidden apps", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] pkgs = mStore.hiddenApps.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Tap to restore")
                .setItems(pkgs, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        mStore.hiddenApps.remove(pkgs[which]);
                        mStore.save();
                        mDrawer.refreshFilter();
                        Toast.makeText(TassveLauncherActivity.this, "Restored " + pkgs[which], Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showWallpaperPicker() {
        final CharSequence[] labels = {"Pixel Lavender (Default)", "Pixel Blue", "Midnight Slate", "Pick from Gallery..."};
        final String[] drawables = {"wp_pixel_lavender", "wp_pixel_blue", "wp_midnight_slate"};
        new AlertDialog.Builder(this)
                .setTitle("Wallpaper")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which < drawables.length) {
                            if (mBlur.applyBundledWallpaper(drawables[which])) {
                                mDrawer.refreshBlur();
                                Toast.makeText(TassveLauncherActivity.this, "Wallpaper updated", Toast.LENGTH_SHORT).show();
                            }
                        } else {
                            Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
                            try { startActivityForResult(pick, REQ_PICK_GALLERY); } catch (Exception ignored) {}
                        }
                    }
                })
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_GALLERY && resultCode == RESULT_OK && data != null && data.getData() != null) {
            InputStream is = null;
            try {
                is = getContentResolver().openInputStream(data.getData());
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
                if (bmp != null) {
                    WallpaperManager.getInstance(this).setBitmap(bmp);
                    bmp.recycle();
                    mBlur.invalidate();
                    mDrawer.refreshBlur();
                }
            } catch (Exception ignored) {
            } finally {
                if (is != null) try { is.close(); } catch (Exception ignored) {}
            }
        }
    }

    private int resolveStatusBarHeight() {
        int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return resId > 0 ? getResources().getDimensionPixelSize(resId) : 19;
    }

    @Override
    protected void onDestroy() {
        mTheme.unregister();
        if (mReceiversRegistered) {
            try { unregisterReceiver(mSysReceiver); } catch (IllegalArgumentException ignored) {}
            mReceiversRegistered = false;
        }
        mIcons.release();
        mBlur.release();
        super.onDestroy();
    }
}
