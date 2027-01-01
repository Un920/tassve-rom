package com.tassve.launcher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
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
    private WallpaperPickerOverlay mWallpaperPicker;
    private ImageView mDragGhost;
    private TextView mRemovePill;
    private int mDockDragFromIdx = -1;
    private boolean mDockDragging = false;
    private float mDockDownX;
    private final android.os.Handler mDockHandler = new android.os.Handler();
    private Runnable mDockLongPressRunnable;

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
                if (mDockCapsule != null) mDockCapsule.invalidate();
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
            public void onDrawerDragStart() {
                mDrawer.beginInteractiveOpen();
            }

            @Override
            public void onDrawerDragMove(float dyUpPx) {
                mDrawer.updateInteractiveOpen(dyUpPx);
            }

            @Override
            public void onDrawerDragEnd(float vyPxPerSec) {
                mDrawer.finishInteractiveOpen(vyPxPerSec);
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
                    } else if (WidgetItem.TYPE_AT_A_GLANCE.equals(widget.type)) {
                        try {
                            Intent i = new Intent(Settings.ACTION_DATE_SETTINGS);
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                        } catch (Exception e) {
                            Intent i = new Intent(Settings.ACTION_SETTINGS);
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                        }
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

            @Override
            public boolean onTryDropToDock(int pageIdx, AppItem item, float rawX, float rawY) {
                clearDockHoverPreview();
                int insertIdx = dockInsertIndexAtScreen(rawX, rawY);
                if (insertIdx < 0) return false;
                mStore.dropPageItemToDock(pageIdx, item, insertIdx);
                renderDock();
                mWorkspace.invalidate();
                return true;
            }

            @Override
            public void onDragOverlayChanged(boolean active, float rawX, float rawY) {
                if (active) updateDockHoverPreview(rawX, rawY, -1);
                else clearDockHoverPreview();
            }

            @Override
            public void onExternalDragGhost(boolean active, AppItem item, float rawX, float rawY) {
                if (!active || item == null) {
                    if (mDragGhost != null) mDragGhost.setVisibility(View.GONE);
                    return;
                }
                if (mDragGhost != null && mRoot != null) {
                    if (mDragGhost.getVisibility() != View.VISIBLE) {
                        mDragGhost.setImageBitmap(mIcons.getIcon(item, mTheme));
                        mDragGhost.setVisibility(View.VISIBLE);
                        mDragGhost.bringToFront();
                    }
                    int[] rootLoc = new int[2];
                    mRoot.getLocationOnScreen(rootLoc);
                    float half = (IconPackManager.ICON_PX + 8) / 2f;
                    mDragGhost.setX(rawX - rootLoc[0] - half);
                    mDragGhost.setY(rawY - rootLoc[1] - half);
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

        // Floating frosted rounded 5-icon dynamic centered dock capsule
        mDockCapsule = new LinearLayout(this) {
            private final Paint mWpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            private final Paint mTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint mRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path mClip = new Path();
            private final android.graphics.RectF mRect = new android.graphics.RectF();
            private final Rect mSrc = new Rect();
            private final Rect mDst = new Rect();
            private final int[] mLoc = new int[2];
            {
                setWillNotDraw(false);
                mTintPaint.setStyle(Paint.Style.FILL);
                mRimPaint.setStyle(Paint.Style.STROKE);
                mRimPaint.setStrokeWidth(1.0f);
                mRimPaint.setColor(0x48FFFFFF);
            }
            @Override
            protected void onDraw(Canvas canvas) {
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;
                float r = 18f;
                mRect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
                mClip.reset();
                mClip.addRoundRect(mRect, r, r, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(mClip);
                Bitmap blurred = (mTheme != null && mTheme.drawerBlur && mBlur != null)
                        ? mBlur.getBlurredWallpaper() : null;
                if (blurred != null && !blurred.isRecycled()) {
                    getLocationOnScreen(mLoc);
                    int screenW = getResources().getDisplayMetrics().widthPixels;
                    int screenH = getResources().getDisplayMetrics().heightPixels;
                    if (screenW <= 0) screenW = 240;
                    if (screenH <= 0) screenH = 320;
                    int bw = blurred.getWidth();
                    int bh = blurred.getHeight();
                    int sx0 = Math.max(0, Math.min(bw - 1, Math.round(mLoc[0] * bw / (float) screenW)));
                    int sy0 = Math.max(0, Math.min(bh - 1, Math.round(mLoc[1] * bh / (float) screenH)));
                    int sx1 = Math.max(sx0 + 1, Math.min(bw, Math.round((mLoc[0] + w) * bw / (float) screenW)));
                    int sy1 = Math.max(sy0 + 1, Math.min(bh, Math.round((mLoc[1] + h) * bh / (float) screenH)));
                    mSrc.set(sx0, sy0, sx1, sy1);
                    mDst.set(0, 0, w, h);
                    canvas.drawBitmap(blurred, mSrc, mDst, mWpPaint);
                    // Tint is now controlled purely by WallpaperBlurHelper (tassve_blur_tint, default 0 = pure blur only)
                } else {
                    mTintPaint.setColor(0xB81D1B24);
                    canvas.drawRect(0, 0, w, h, mTintPaint);
                }
                canvas.restore();
                canvas.drawRoundRect(mRect, r, r, mRimPaint);
            }
        };
        mDockCapsule.setOrientation(LinearLayout.HORIZONTAL);
        mDockCapsule.setGravity(Gravity.CENTER);
        mDockCapsule.setPadding(6, 5, 6, 5);
        android.animation.LayoutTransition dockAnim = new android.animation.LayoutTransition();
        dockAnim.setDuration(220L);
        dockAnim.setInterpolator(android.animation.LayoutTransition.CHANGE_APPEARING, PixelPathInterpolator.emphasizedDecel());
        dockAnim.setInterpolator(android.animation.LayoutTransition.CHANGE_DISAPPEARING, PixelPathInterpolator.emphasizedDecel());
        dockAnim.setInterpolator(android.animation.LayoutTransition.APPEARING, PixelPathInterpolator.emphasizedDecel());
        dockAnim.setInterpolator(android.animation.LayoutTransition.DISAPPEARING, PixelPathInterpolator.emphasizedAccel());
        mDockCapsule.setLayoutTransition(dockAnim);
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

            @Override
            public void onDrawerProgress(float openFraction) {
                if (mHomeLayer != null) {
                    float a = 1f - openFraction * 1.4f;
                    mHomeLayer.setAlpha(a < 0f ? 0f : (a > 1f ? 1f : a));
                    mHomeLayer.setTranslationY(-12f * openFraction);
                }
            }

            @Override
            public void onStartDragOut(AppItem item, float rawX, float rawY) {
                showDragGhost(item, rawX, rawY, false);
            }

            @Override
            public void onDragOutMove(float rawX, float rawY) {
                moveDragGhost(rawX, rawY, false);
            }

            @Override
            public void onDragOutDrop(AppItem item, float rawX, float rawY) {
                hideDragGhost();
                clearDockHoverPreview();
                int insertIdx = dockInsertIndexAtScreen(rawX, rawY);
                if (insertIdx >= 0) {
                    mStore.dropDrawerItemToDock(item, insertIdx);
                    renderDock();
                    Toast.makeText(TassveLauncherActivity.this,
                            "Added " + item.label + " to dock", Toast.LENGTH_SHORT).show();
                } else {
                    int[] cr = mWorkspace.cellAtScreen(rawX, rawY);
                    int page = mStore.dropDrawerItemToPage(item, mWorkspace.getCurrentPage(), cr[0], cr[1]);
                    mWorkspace.smoothScrollToPage(page);
                    mWorkspace.invalidate();
                    mPageIndicator.setState(page, mStore.pages.size(), mTheme.accentColor);
                }
            }

            @Override
            public FrameLayout getOverlayRoot() {
                return mRoot;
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
                showWallpaperPicker();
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

        // 4. Built-in M3 Wallpaper Picker overlay (#18)
        mWallpaperPicker = new WallpaperPickerOverlay(this, mTheme, new WallpaperPickerOverlay.Callbacks() {
            @Override
            public void onApplyBundled(String drawableName, int target) {
                if (mBlur.applyBundledWallpaperTarget(drawableName, target)) {
                    mDrawer.refreshBlur();
                    Toast.makeText(TassveLauncherActivity.this, WallpaperBlurHelper.targetToast(target), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onChooseFromGallery() {
                launchGalleryPicker();
            }

            @Override
            public void onChooseFromFiles() {
                launchTassveFilesPicker();
            }

            @Override
            public void onDismiss() {
            }
        });
        root.addView(mWallpaperPicker, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 5. Floating drag ghost + remove pill for unlocked dock & drawer drag-out
        mRemovePill = new TextView(this);
        mRemovePill.setText("×  Remove");
        mRemovePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mRemovePill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mRemovePill.setGravity(Gravity.CENTER);
        mRemovePill.setVisibility(View.GONE);
        FrameLayout.LayoutParams rpLp = new FrameLayout.LayoutParams(98, 24);
        rpLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        rpLp.topMargin = mStatusBarHeight + 6;
        root.addView(mRemovePill, rpLp);

        mDragGhost = new ImageView(this);
        mDragGhost.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mDragGhost.setVisibility(View.GONE);
        mDragGhost.setAlpha(0.92f);
        root.addView(mDragGhost, new FrameLayout.LayoutParams(IconPackManager.ICON_PX + 8, IconPackManager.ICON_PX + 8));

        setContentView(root);
        applyThemeAll();
        registerReceivers();

        // Warm up cached pre-blurred wallpaper & enforce default Material You dark wallpaper once
        root.post(new Runnable() {
            @Override
            public void run() {
                SharedPreferences prefs = getSharedPreferences(BootWallpaperReceiver.PREFS, MODE_PRIVATE);
                if (!prefs.getBoolean("default_wp_seeded", false)) {
                    if (mBlur.applyBundledWallpaper(BootWallpaperReceiver.DEFAULT_WP)) {
                        prefs.edit()
                                .putString(BootWallpaperReceiver.KEY_WP_NAME, BootWallpaperReceiver.DEFAULT_WP)
                                .putBoolean(BootWallpaperReceiver.KEY_WP_CUSTOM, false)
                                .putBoolean("default_wp_seeded", true)
                                .apply();
                    }
                }
                mBlur.getBlurredWallpaper();
                if (mDrawer != null) mDrawer.refreshBlur();
                if (mDockCapsule != null) mDockCapsule.invalidate();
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
        // Completely suppress shade pull-down during ANY icon/widget/dock/drawer drag!
        boolean dragging = mDockDragging
                || (mWorkspace != null && mWorkspace.isDragging())
                || (mDrawer != null && mDrawer.isDraggingOut());
        if (dragging) {
            mRootShadeTriggered = false;
            return super.dispatchTouchEvent(ev);
        }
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
        if (mWallpaperPicker != null && mWallpaperPicker.isOpen()) mWallpaperPicker.close();
        else if (mPageManager.isOpen()) mPageManager.close();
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
        mBlur.setTintPercent(mTheme.blurTint);
        mSearchPill.setVisibility(mTheme.showSearchBar ? View.VISIBLE : View.GONE);
        GradientDrawable spBg = new GradientDrawable();
        spBg.setColor(0xC81D1B24);
        spBg.setCornerRadius(12f);
        spBg.setStroke(1, mTheme.withAlpha(mTheme.accentColor, 0x55));
        mSearchPill.setBackground(spBg);
        mSearchLabel.setTextColor(ThemeManager.INK_SECONDARY);

        mDockCapsule.setBackground(null);
        mDockCapsule.invalidate();

        mWorkspace.applyTheme(mTheme);
        renderDock();
        mPageIndicator.setState(mWorkspace.getCurrentPage(), mStore.pages.size(), mTheme.accentColor);
        mDrawer.applyTheme(mTheme);
        mPageManager.applyTheme(mTheme);
        if (mWallpaperPicker != null) mWallpaperPicker.applyTheme(mTheme);
    }

    private void reloadAppsAndViews() {
        List<AppItem> installed = mStore.queryLaunchableApps();
        mStore.load(installed);
        mDrawer.setApps(installed);
        renderDock();
        mWorkspace.invalidate();
        mPageIndicator.setState(mWorkspace.getCurrentPage(), mStore.pages.size(), mTheme.accentColor);
    }

    private int dockSlotAtScreen(float rawX, float rawY) {
        if (mDockCapsule == null) return -1;
        int[] loc = new int[2];
        mDockCapsule.getLocationOnScreen(loc);
        if (rawY < loc[1] - 12 || rawY > loc[1] + mDockCapsule.getHeight() + 14) return -1;
        if (rawX < loc[0] - 8 || rawX > loc[0] + mDockCapsule.getWidth() + 8) return -1;
        float rel = (rawX - loc[0]) / Math.max(1f, mDockCapsule.getWidth());
        int slot = (int) (rel * LayoutStore.DOCK_SLOTS);
        if (slot < 0) slot = 0;
        if (slot >= LayoutStore.DOCK_SLOTS) slot = LayoutStore.DOCK_SLOTS - 1;
        return slot;
    }

    private void showDragGhost(AppItem item, float rawX, float rawY, boolean showRemove) {
        if (mDragGhost == null || mRoot == null) return;
        mDragGhost.setImageBitmap(mIcons.getIcon(item, mTheme));
        mDragGhost.setVisibility(View.VISIBLE);
        if (mRemovePill != null) mRemovePill.setVisibility(showRemove ? View.VISIBLE : View.GONE);
        moveDragGhost(rawX, rawY, showRemove);
    }

    /** Computes exact insertion index (0..dock.size()) between centered dock icon midpoints. */
    private int dockInsertIndexAtScreen(float rawX, float rawY) {
        if (mDockCapsule == null) return -1;
        int[] loc = new int[2];
        mDockCapsule.getLocationOnScreen(loc);
        if (rawY < loc[1] - 18 || rawY > loc[1] + mDockCapsule.getHeight() + 18) return -1;
        if (rawX < loc[0] - 12 || rawX > loc[0] + mDockCapsule.getWidth() + 12) return -1;
        int count = mDockCapsule.getChildCount();
        if (count == 0) return 0;
        for (int i = 0; i < count; i++) {
            View child = mDockCapsule.getChildAt(i);
            int[] cLoc = new int[2];
            child.getLocationOnScreen(cLoc);
            float midX = cLoc[0] + child.getWidth() / 2f;
            if (rawX < midX) return i;
        }
        return count;
    }

    private int mLastDockHoverIdx = -1;

    private void updateDockHoverPreview(float rawX, float rawY, int excludeIdx) {
        int idx = dockInsertIndexAtScreen(rawX, rawY);
        if (idx == mLastDockHoverIdx) return;
        mLastDockHoverIdx = idx;
        int count = mDockCapsule.getChildCount();
        float shift = 11f;
        for (int i = 0; i < count; i++) {
            View child = mDockCapsule.getChildAt(i);
            if (i == excludeIdx) continue;
            float tx = 0f;
            if (idx >= 0 && count < LayoutStore.DOCK_SLOTS) {
                tx = (i < idx) ? -shift : shift;
            } else if (idx >= 0 && excludeIdx >= 0) {
                // Live Pixel reorder slide preview inside dock
                int clamped = Math.min(idx, count - 1);
                if (excludeIdx < clamped && i > excludeIdx && i <= clamped) tx = -36f;
                else if (excludeIdx > clamped && i >= clamped && i < excludeIdx) tx = 36f;
            }
            child.animate().translationX(tx)
                    .setDuration(180L)
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                    .start();
        }
    }

    private void clearDockHoverPreview() {
        mLastDockHoverIdx = -1;
        if (mDockCapsule == null) return;
        for (int i = 0; i < mDockCapsule.getChildCount(); i++) {
            mDockCapsule.getChildAt(i).animate().translationX(0f)
                    .setDuration(180L)
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                    .start();
        }
    }

    private void moveDragGhost(float rawX, float rawY, boolean showRemove) {
        if (mDragGhost == null || mRoot == null) return;
        int[] rootLoc = new int[2];
        mRoot.getLocationOnScreen(rootLoc);
        float half = (IconPackManager.ICON_PX + 8) / 2f;
        mDragGhost.setX(rawX - rootLoc[0] - half);
        mDragGhost.setY(rawY - rootLoc[1] - half);
        if (mWorkspace != null && mWorkspace.isScreenPointInside(rawX, rawY)) {
            mWorkspace.checkExternalEdgeFlip(rawX);
            clearDockHoverPreview();
        } else {
            if (mWorkspace != null) mWorkspace.cancelEdgeFlip();
            updateDockHoverPreview(rawX, rawY, mDockDragging ? mDockDragFromIdx : -1);
        }
        if (showRemove && mRemovePill != null) {
            boolean over = (rawY - rootLoc[1]) < (mStatusBarHeight + 34);
            GradientDrawable rp = new GradientDrawable();
            rp.setColor(over ? 0xE6B3261E : 0xEE1D1B24);
            rp.setCornerRadius(12f);
            mRemovePill.setBackground(rp);
            mRemovePill.setTextColor(over ? 0xFFFFFFFF : mTheme.accentColor);
        }
    }

    private void hideDragGhost() {
        clearDockHoverPreview();
        if (mWorkspace != null) mWorkspace.cancelEdgeFlip();
        if (mDragGhost != null) mDragGhost.setVisibility(View.GONE);
        if (mRemovePill != null) mRemovePill.setVisibility(View.GONE);
    }

    private void renderDock() {
        int count = mStore.dock.size();
        int dockInnerW = Math.max(180, (mDockCapsule.getWidth() > 0 ? mDockCapsule.getWidth() : 220) - 12);
        int slotW = count <= 0 ? 40 : Math.min(42, Math.max(34, (dockInnerW - Math.max(0, count - 1) * 4) / count));

        // Reuse existing ImageViews by componentKey to eliminate add/remove flicker
        java.util.HashMap<String, ImageView> existing = new java.util.HashMap<String, ImageView>();
        for (int i = 0; i < mDockCapsule.getChildCount(); i++) {
            View c = mDockCapsule.getChildAt(i);
            Object tag = c.getTag();
            if (tag instanceof String && c instanceof ImageView) {
                existing.put((String) tag, (ImageView) c);
            }
        }

        // Remove views no longer in the dock (let LayoutTransition animate them out smoothly)
        java.util.HashSet<String> keepKeys = new java.util.HashSet<String>();
        for (AppItem it : mStore.dock) keepKeys.add(it.componentKey());
        for (int i = mDockCapsule.getChildCount() - 1; i >= 0; i--) {
            View c = mDockCapsule.getChildAt(i);
            Object tag = c.getTag();
            if (!(tag instanceof String) || !keepKeys.contains(tag)) {
                mDockCapsule.removeViewAt(i);
            }
        }

        for (int i = 0; i < count; i++) {
            final int dockIdx = i;
            final AppItem item = mStore.dock.get(i);
            final String key = item.componentKey();
            ImageView iv = existing.get(key);
            boolean isNew = (iv == null);
            if (isNew) {
                iv = new ImageView(this);
                iv.setTag(key);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setPadding(2, 1, 2, 1);
            }
            final ImageView ivRef = iv;
            iv.setImageBitmap(mIcons.getIcon(item, mTheme));
            iv.setTranslationX(0f);
            iv.setAlpha(1f);
            iv.setScaleX(1f);
            iv.setScaleY(1f);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mDockSwiped || mDockDragging) { mDockSwiped = false; return; }
                    launchApp(item, ivRef, 0, 0, ivRef.getWidth(), ivRef.getHeight());
                }
            });
            iv.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent ev) {
                    int action = ev.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        mDockDownX = ev.getRawX();
                        mDockDownY = ev.getRawY();
                        mDockSwiped = false;
                        mDockDragging = false;
                        mDockDragFromIdx = dockIdx;
                        final float startX = ev.getRawX();
                        final float startY = ev.getRawY();
                        if (mDockLongPressRunnable != null) mDockHandler.removeCallbacks(mDockLongPressRunnable);
                        mDockLongPressRunnable = new Runnable() {
                            @Override
                            public void run() {
                                if (!mDockSwiped && mDockDragFromIdx == dockIdx) {
                                    mDockDragging = true;
                                    v.setAlpha(0.35f);
                                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                                    showDragGhost(item, startX, startY, true);
                                }
                            }
                        };
                        mDockHandler.postDelayed(mDockLongPressRunnable, Math.max(450, ViewConfiguration.getLongPressTimeout()));
                    } else if (action == MotionEvent.ACTION_MOVE) {
                        if (mDockDragging) {
                            moveDragGhost(ev.getRawX(), ev.getRawY(), true);
                            return true;
                        }
                        float dx = ev.getRawX() - mDockDownX;
                        float dy = mDockDownY - ev.getRawY();
                        if (Math.abs(dx) > mTouchSlop) {
                            if (mDockLongPressRunnable != null) mDockHandler.removeCallbacks(mDockLongPressRunnable);
                        }
                        if (!mDockSwiped && dy > mTouchSlop * 1.4f && dy > Math.abs(dx) * 1.3f) {
                            if (mDockLongPressRunnable != null) mDockHandler.removeCallbacks(mDockLongPressRunnable);
                            mDockSwiped = true;
                            v.setPressed(false);
                            mDrawer.open(false);
                            return true;
                        }
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        if (mDockLongPressRunnable != null) mDockHandler.removeCallbacks(mDockLongPressRunnable);
                        if (mDockDragging) {
                            mDockDragging = false;
                            v.setAlpha(1f);
                            hideDragGhost();
                            int[] rootLoc = new int[2];
                            mRoot.getLocationOnScreen(rootLoc);
                            float rawX = ev.getRawX();
                            float rawY = ev.getRawY();
                            if ((rawY - rootLoc[1]) < (mStatusBarHeight + 34)) {
                                mStore.removeFromDock(mDockDragFromIdx);
                            } else {
                                int targetSlot = dockSlotAtScreen(rawX, rawY);
                                if (targetSlot >= 0) {
                                    int clamped = Math.min(targetSlot, Math.max(0, mStore.dock.size() - 1));
                                    mStore.reorderDock(mDockDragFromIdx, clamped);
                                } else if (mWorkspace.isScreenPointInside(rawX, rawY)) {
                                    int[] cr = mWorkspace.cellAtScreen(rawX, rawY);
                                    mStore.moveDockItemToPage(mDockDragFromIdx, mWorkspace.getCurrentPage(), cr[0], cr[1]);
                                    mWorkspace.invalidate();
                                }
                            }
                            mDockDragFromIdx = -1;
                            renderDock();
                            return true;
                        }
                        if (mDockSwiped) {
                            v.setPressed(false);
                            mDockSwiped = false;
                            return true;
                        }
                    }
                    return false;
                }
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(slotW, IconPackManager.ICON_PX + 2);
            if (i < count - 1) lp.rightMargin = 4;
            if (isNew) {
                mDockCapsule.addView(iv, Math.min(i, mDockCapsule.getChildCount()), lp);
            } else {
                int curIdx = mDockCapsule.indexOfChild(iv);
                if (curIdx != i) {
                    mDockCapsule.removeViewAt(curIdx);
                    mDockCapsule.addView(iv, Math.min(i, mDockCapsule.getChildCount()), lp);
                } else {
                    iv.setLayoutParams(lp);
                }
            }
        }
        mDockCapsule.invalidate();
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
        final String[] types = {
                WidgetItem.TYPE_STACKED_CLOCK,
                WidgetItem.TYPE_SCALLOPED_CLOCK,
                WidgetItem.TYPE_AT_A_GLANCE,
                WidgetItem.TYPE_BATTERY_PILL
        };
        final int[] sx = {4, 2, 4, 4};
        final int[] sy = {2, 2, 1, 1};
        M3SheetHelper.Item[] items = {
                new M3SheetHelper.Item("Stacked Pixel Clock", "4×2 · Two-tone digital", false, "ic_mono_clock"),
                new M3SheetHelper.Item("Scalloped Analog Clock", "2×2 · Rounded 12-lobe cloud", false, "ic_mono_clock"),
                new M3SheetHelper.Item("At a Glance", "4×1 · Date & battery status", false, "ic_mono_calendar"),
                new M3SheetHelper.Item("Battery & RAM Pill", "4×1 · Live system metrics", false, "ic_mono_settings")
        };
        M3SheetHelper.showBottomSheet(mRoot, "Add widget", items, mTheme, new M3SheetHelper.OnItemSelected() {
            @Override
            public void onSelect(int which) {
                int page = mStore.addWidget(mWorkspace.getCurrentPage(), types[which], sx[which], sy[which]);
                mPageManager.close();
                mWorkspace.smoothScrollToPage(page);
                mWorkspace.invalidate();
                mPageIndicator.setState(page, mStore.pages.size(), mTheme.accentColor);
                Toast.makeText(TassveLauncherActivity.this,
                        "Added " + WidgetItem.labelFor(types[which]), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showHomeSettingsDialog() {
        M3SheetHelper.Item[] items = {
                new M3SheetHelper.Item("Drawer sort",
                        "Current: " + ("az".equals(mStore.sortMode) ? "A–Z" : "Custom"), false, "ic_mono_files"),
                new M3SheetHelper.Item("Dock & drawer tint",
                        "Current: " + mTheme.blurTint + "% (0% = pure blur)", false, "ic_mono_gallery"),
                new M3SheetHelper.Item("Hidden apps",
                        mStore.hiddenApps.size() + " hidden", false, "ic_mono_gallery"),
                new M3SheetHelper.Item("Wallpapers", "Built-in & Gallery / Files", false, "ic_mono_style"),
                new M3SheetHelper.Item("Wallpaper & style", "Colors, shapes & themed icons", false, "ic_mono_style"),
                new M3SheetHelper.Item("System Settings", "Open device settings", false, "ic_mono_settings")
        };
        M3SheetHelper.showBottomSheet(mRoot, "Home settings", items, mTheme, new M3SheetHelper.OnItemSelected() {
            @Override
            public void onSelect(int which) {
                if (which == 0) {
                    mStore.sortMode = "az".equals(mStore.sortMode) ? "custom" : "az";
                    mStore.save();
                    mDrawer.refreshFilter();
                    Toast.makeText(TassveLauncherActivity.this,
                            "Drawer sort: " + mStore.sortMode, Toast.LENGTH_SHORT).show();
                } else if (which == 1) {
                    int next = (mTheme.blurTint + 20) > 60 ? 0 : (mTheme.blurTint + 20);
                    try {
                        Settings.System.putInt(getContentResolver(), ThemeManager.KEY_BLUR_TINT, next);
                    } catch (Throwable ignored) {}
                    Intent b = new Intent(ThemeManager.ACTION_THEME_CHANGED);
                    b.putExtra("blur_tint", next);
                    sendBroadcast(b);
                    Toast.makeText(TassveLauncherActivity.this,
                            "Blur tint: " + next + "%", Toast.LENGTH_SHORT).show();
                } else if (which == 2) {
                    showHiddenAppsDialog();
                } else if (which == 3) {
                    mPageManager.close();
                    showWallpaperPicker();
                } else if (which == 4) {
                    mPageManager.close();
                    try {
                        Intent i = new Intent();
                        i.setComponent(new ComponentName("com.tassve.style", "com.tassve.style.StyleActivity"));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } catch (Exception e) {
                        showWallpaperPicker();
                    }
                } else {
                    mPageManager.close();
                    startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            }
        });
    }

    private void showHiddenAppsDialog() {
        if (mStore.hiddenApps.isEmpty()) {
            Toast.makeText(this, "No hidden apps", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] pkgs = mStore.hiddenApps.toArray(new String[0]);
        M3SheetHelper.Item[] items = new M3SheetHelper.Item[pkgs.length];
        for (int i = 0; i < pkgs.length; i++) {
            items[i] = new M3SheetHelper.Item(pkgs[i], "Tap to restore", false, null);
        }
        M3SheetHelper.showBottomSheet(mRoot, "Hidden apps", items, mTheme, new M3SheetHelper.OnItemSelected() {
            @Override
            public void onSelect(int which) {
                mStore.hiddenApps.remove(pkgs[which]);
                mStore.save();
                mDrawer.refreshFilter();
                Toast.makeText(TassveLauncherActivity.this, "Restored " + pkgs[which], Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showWallpaperPicker() {
        SharedPreferences prefs = getSharedPreferences(BootWallpaperReceiver.PREFS, MODE_PRIVATE);
        String active = prefs.getString(BootWallpaperReceiver.KEY_WP_NAME, BootWallpaperReceiver.DEFAULT_WP);
        mWallpaperPicker.open(active);
    }

    private void launchGalleryPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_PICK,
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            pick.setType("image/*");
            pick.setComponent(new ComponentName("com.tassve.gallery", "com.tassve.gallery.GalleryActivity"));
            startActivityForResult(pick, REQ_PICK_GALLERY);
        } catch (Exception e) {
            try {
                startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), REQ_PICK_GALLERY);
            } catch (Exception ignored) {
                Toast.makeText(this, "Gallery not available", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void launchTassveFilesPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setComponent(new ComponentName("com.tassve.files", "com.tassve.files.FilePickerActivity"));
            startActivityForResult(pick, REQ_PICK_GALLERY);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(fallback, REQ_PICK_GALLERY);
            } catch (Exception ignored) {
                Toast.makeText(this, "TassVE Files not available", Toast.LENGTH_SHORT).show();
            }
        }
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
                final Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
                if (bmp != null) {
                    if (mWallpaperPicker != null && mWallpaperPicker.isOpen()) {
                        mWallpaperPicker.setCustomPreviewBitmap(bmp);
                        mWallpaperPicker.showSetTargetSheet(new WallpaperPickerOverlay.OnTargetSelected() {
                            @Override
                            public void onTarget(int target) {
                                if (mBlur.applyCustomBitmapTarget(bmp, target)) {
                                    mDrawer.refreshBlur();
                                    Toast.makeText(TassveLauncherActivity.this,
                                            WallpaperBlurHelper.targetToast(target), Toast.LENGTH_SHORT).show();
                                }
                                mWallpaperPicker.clearCustomPreviewBitmap();
                                mWallpaperPicker.close();
                            }
                        });
                    } else {
                        mBlur.applyCustomBitmapTarget(bmp, WallpaperBlurHelper.TARGET_BOTH);
                        bmp.recycle();
                        mDrawer.refreshBlur();
                        Toast.makeText(this, "Wallpaper applied", Toast.LENGTH_SHORT).show();
                    }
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
