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
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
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
import java.util.List;

/**
 * Ultra-lean zero-dependency Mini Pixel Home launcher (com.tassve.launcher).
 * Pure API 19 android.* framework classes, < 250 KB APK, sub-8 MB RAM target.
 */
public final class TassveLauncherActivity extends Activity implements ThemeManager.Listener {
    private static final int REQ_PICK_GALLERY = 1043;

    private ThemeManager mTheme;
    private IconPackManager mIcons;
    private WallpaperBlurHelper mBlur;
    private LayoutStore mStore;

    private LinearLayout mHomeLayer;
    private PixelWidgetHost mWidgetHost;
    private LinearLayout mSearchPill;
    private TextView mSearchLabel;
    private WorkspaceView mWorkspace;
    private LinearLayout mPageDots;
    private LinearLayout mDockCapsule;
    private AppDrawerSheet mDrawer;
    private PageManagerOverlay mPageManager;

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

        // 1. Main Home layer
        mHomeLayer = new LinearLayout(this);
        mHomeLayer.setOrientation(LinearLayout.VERTICAL);
        mHomeLayer.setPadding(0, mStatusBarHeight + 3, 0, 8);
        root.addView(mHomeLayer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Top Pixel Widget Host (At a Glance + Stacked / Scalloped / Minimal)
        mWidgetHost = new PixelWidgetHost(this, mTheme, new PixelWidgetHost.Callbacks() {
            @Override
            public void onLongPressWidget() {
                showClockStylePicker();
            }
        });
        mHomeLayer.addView(mWidgetHost, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, mWidgetHost.desiredHeightPx()));

        // Optional local search bar pill (hidden by default: tassve_show_search_bar=0)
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

        // Multi-page swipeable workspace grid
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
            public void onPageChanged(int pageIndex, int pageCount) {
                renderPageDots(pageIndex, pageCount);
            }

            @Override
            public void onLayoutModified() {
                if (mPageManager.isOpen()) mPageManager.rebuild();
            }
        });
        mHomeLayer.addView(mWorkspace, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Page indicator dots + subtle drawer upward chevron
        LinearLayout indicatorRow = new LinearLayout(this);
        indicatorRow.setOrientation(LinearLayout.VERTICAL);
        indicatorRow.setGravity(Gravity.CENTER_HORIZONTAL);
        indicatorRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mDrawer.open(false);
            }
        });

        mPageDots = new LinearLayout(this);
        mPageDots.setOrientation(LinearLayout.HORIZONTAL);
        mPageDots.setGravity(Gravity.CENTER);
        indicatorRow.addView(mPageDots, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, 6));

        View chevron = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();
            {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.6f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(0xBBF4EFF4);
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
        indicatorRow.addView(chevron, new LinearLayout.LayoutParams(40, 10));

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

        // 2. Frosted App Drawer sheet overlay
        mDrawer = new AppDrawerSheet(this, mIcons, mBlur, mTheme, new AppDrawerSheet.Callbacks() {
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
                renderPageDots(target, mStore.pages.size());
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
            public void onDismissRequested() {
                mDrawer.close();
            }
        });
        mDrawer.setStatusBarPadding(mStatusBarHeight);
        mDrawer.setApps(installed);
        root.addView(mDrawer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 3. Page Manager overlay
        mPageManager = new PageManagerOverlay(this, mStore, mTheme, new PageManagerOverlay.Callbacks() {
            @Override
            public void onPagesChanged(int jumpToPage) {
                mWorkspace.snapToPage(jumpToPage);
                renderPageDots(mWorkspace.getCurrentPage(), mStore.pages.size());
            }

            @Override
            public void onPickClockStyle() {
                showClockStylePicker();
            }

            @Override
            public void onPickWallpaper() {
                showWallpaperPicker();
            }

            @Override
            public void onOpenSettings() {
                mPageManager.close();
                try {
                    Intent i = new Intent(Settings.ACTION_SETTINGS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception ignored) {
                }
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

        // Warm up cached pre-blurred wallpaper once (and seed default Material You wallpaper on first boot)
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
        mWidgetHost.register();
        if (!mReceiversRegistered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_WALLPAPER_CHANGED);
            registerReceiver(mSysReceiver, f);

            IntentFilter pkgF = new IntentFilter();
            pkgF.addAction(Intent.ACTION_PACKAGE_ADDED);
            pkgF.addAction(Intent.ACTION_PACKAGE_REMOVED);
            pkgF.addAction(Intent.ACTION_PACKAGE_CHANGED);
            pkgF.addDataScheme("package");
            registerReceiver(mSysReceiver, pkgF);
            mReceiversRegistered = true;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        mWidgetHost.refreshClockAndGlance();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (mDrawer.isOpen()) mDrawer.close();
        if (mPageManager.isOpen()) mPageManager.close();
        mWorkspace.smoothScrollToPage(mStore.mainPage);
    }

    @Override
    public void onBackPressed() {
        if (mPageManager.isOpen()) {
            mPageManager.close();
        } else if (mDrawer.isOpen()) {
            mDrawer.close();
        }
        // Never finish the home screen on Back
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
        mWidgetHost.applyTheme(mTheme);
        LinearLayout.LayoutParams wLp = (LinearLayout.LayoutParams) mWidgetHost.getLayoutParams();
        wLp.height = mWidgetHost.desiredHeightPx();
        mWidgetHost.setLayoutParams(wLp);

        mSearchPill.setVisibility(mTheme.showSearchBar ? View.VISIBLE : View.GONE);
        GradientDrawable spBg = new GradientDrawable();
        spBg.setColor(0xC81D1B24);
        spBg.setCornerRadius(12f);
        spBg.setStroke(1, mTheme.withAlpha(mTheme.accentColor, 0x55));
        mSearchPill.setBackground(spBg);
        mSearchLabel.setTextColor(ThemeManager.INK_SECONDARY);

        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(0xBA1D1B24);
        dockBg.setCornerRadius(16f);
        dockBg.setStroke(1, ThemeManager.OUTLINE_GLASS);
        mDockCapsule.setBackground(dockBg);

        mWorkspace.applyTheme(mTheme);
        renderDock();
        renderPageDots(mWorkspace.getCurrentPage(), mStore.pages.size());
        mDrawer.applyTheme(mTheme);
        mPageManager.applyTheme(mTheme);
    }

    private void reloadAppsAndViews() {
        List<AppItem> installed = mStore.queryLaunchableApps();
        mStore.load(installed);
        mDrawer.setApps(installed);
        renderDock();
        mWorkspace.invalidate();
        renderPageDots(mWorkspace.getCurrentPage(), mStore.pages.size());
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
                    if (mDockSwiped) {
                        mDockSwiped = false;
                        return;
                    }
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
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, IconPackManager.ICON_PX + 2, 1f);
            mDockCapsule.addView(iv, lp);
        }
    }

    private void renderPageDots(int current, int count) {
        mPageDots.removeAllViews();
        if (count <= 1) {
            View dot = new View(this);
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(mTheme.withAlpha(mTheme.accentColor, 0xCC));
            gd.setCornerRadius(3f);
            dot.setBackground(gd);
            mPageDots.addView(dot, new LinearLayout.LayoutParams(12, 4));
            return;
        }
        for (int i = 0; i < count; i++) {
            boolean active = (i == current);
            View dot = new View(this);
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(active ? mTheme.accentColor : 0x66F4EFF4);
            gd.setCornerRadius(3f);
            dot.setBackground(gd);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(active ? 12 : 4, 4);
            if (i < count - 1) lp.rightMargin = 4;
            mPageDots.addView(dot, lp);
        }
    }

    private void launchApp(AppItem item, View anchor, int startX, int startY, int startW, int startH) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        intent.setComponent(new ComponentName(item.packageName, item.className));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            if (anchor != null && startW > 0 && startH > 0) {
                ActivityOptions opts = ActivityOptions.makeScaleUpAnimation(
                        anchor, startX, startY, startW, startH);
                startActivity(intent, opts.toBundle());
            } else {
                startActivity(intent);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open " + item.label, Toast.LENGTH_SHORT).show();
        }
    }

    private void showClockStylePicker() {
        final String[] styles = {"stacked", "scalloped_analog", "minimal"};
        final CharSequence[] labels = {
                "Stacked Two-Tone Digital",
                "Scalloped Analog (Flower)",
                "Minimal (At a Glance only)"
        };
        int checked = 0;
        for (int i = 0; i < styles.length; i++) {
            if (styles[i].equals(mTheme.clockWidgetStyle)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Clock Widget Style")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        mTheme.setClockWidgetStyle(styles[which]);
                        applyThemeAll();
                        dialog.dismiss();
                    }
                })
                .show();
    }

    private void showWallpaperPicker() {
        final CharSequence[] labels = {
                "Pixel Lavender (Default)",
                "Pixel Blue",
                "Midnight Slate",
                "Pick from Gallery..."
        };
        final String[] drawables = {
                "wp_pixel_lavender",
                "wp_pixel_blue",
                "wp_midnight_slate"
        };
        new AlertDialog.Builder(this)
                .setTitle("Wallpaper")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which < drawables.length) {
                            boolean ok = mBlur.applyBundledWallpaper(drawables[which]);
                            if (ok) {
                                mDrawer.refreshBlur();
                                Toast.makeText(TassveLauncherActivity.this,
                                        "Wallpaper updated", Toast.LENGTH_SHORT).show();
                            }
                        } else {
                            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                            pick.setType("image/*");
                            try {
                                startActivityForResult(pick, REQ_PICK_GALLERY);
                            } catch (Exception e) {
                                Toast.makeText(TassveLauncherActivity.this,
                                        "Gallery unavailable", Toast.LENGTH_SHORT).show();
                            }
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
                    Toast.makeText(this, "Wallpaper updated", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Could not load image", Toast.LENGTH_SHORT).show();
            } finally {
                if (is != null) {
                    try {
                        is.close();
                    } catch (Exception ignored) {
                    }
                }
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
        mWidgetHost.unregister();
        if (mReceiversRegistered) {
            try {
                unregisterReceiver(mSysReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mReceiversRegistered = false;
        }
        mIcons.release();
        mBlur.release();
        super.onDestroy();
    }
}
