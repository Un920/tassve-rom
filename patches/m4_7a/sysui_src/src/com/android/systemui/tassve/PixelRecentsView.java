package com.android.systemui.tassve;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Dialog;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Standalone Pixel Material 3 Recents UI replacing KitKat's RecentsPanelView,
 * RecentsHorizontalScrollView, FadedEdgeDrawHelper, and RecentTasksLoader.
 *
 *  - Zero black fading edge shades.
 *  - Single clean open animation guarded per Activity start (zero multi-pulse).
 *  - Snap-to-card horizontal carousel with damped spring physics and focus scale.
 *  - Vertical swipe-up-to-dismiss + one-tap close button + rebuilt zero-Holo M3 dialog.
 *  - Lean bounded thumbnail LRU cache + live ACTION_TASK_THUMBNAIL_UPDATED refresh.
 *  - Pure zero-dependency API 19 Java (240x320 LDPI, ARMv6-safe).
 */
public final class PixelRecentsView extends FrameLayout {
    public static final String ACTION_CLOSE = "com.android.systemui.recent.action.CLOSE";
    public static final String ACTION_TOGGLE = "com.android.systemui.recent.action.TOGGLE_RECENTS";
    public static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    public static final String ACTION_THUMB_UPDATED = "com.tassve.ACTION_TASK_THUMBNAIL_UPDATED";
    public static final String EXTRA_TASK_ID = "task_id";

    private static final int MAX_RECENT_TASKS = 8;
    private static final int MAX_THUMB_CACHE = 8;
    private static final int MAX_META_CACHE = 24;
    private static final int BLUR_W = 60;
    private static final int BLUR_H = 80;

    private static final int FLAG_NO_MOVE_ANIMATION = 0x200;
    private static final int SYSUI_LAYOUT_FLAGS =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;

    private static Activity sActivity;
    private static PixelRecentsView sView;
    private static boolean sForeground = false;
    private static boolean sVisible = false;

    private static Bitmap sBlurWallpaper;
    private static int sBlurWallpaperGen = -1;

    private static final LinkedHashMap<Integer, Bitmap> sThumbCache =
            new LinkedHashMap<Integer, Bitmap>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, Bitmap> eldest) {
                    return size() > MAX_THUMB_CACHE;
                }
            };

    private static final LinkedHashMap<String, Bitmap> sPkgThumbCache =
            new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_THUMB_CACHE;
                }
            };

    private static final LinkedHashMap<String, AppMeta> sMetaCache =
            new LinkedHashMap<String, AppMeta>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, AppMeta> eldest) {
                    return size() > MAX_META_CACHE;
                }
            };

    private static Method sGetTaskTopThumbnail;
    private static boolean sGetTaskTopThumbnailChecked = false;
    private static Method sRemoveTaskMethod;
    private static boolean sRemoveTaskChecked = false;

    private final Activity mActivity;
    private final Context mCtx;
    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private final float mDensity;
    private final int mTouchSlop;
    private final AtomicInteger mLoadGen = new AtomicInteger(0);

    private final List<TaskItem> mTasks = new ArrayList<TaskItem>();
    private final List<CardView> mCardViews = new ArrayList<CardView>();

    private View mWallpaperBg;
    private CarouselView mCarousel;
    private LinearLayout mBottomControls;
    private PageDotsView mPageDots;
    private TextView mClearPill;
    private LinearLayout mEmptyState;
    private ImageView mEmptyIcon;

    private BroadcastReceiver mReceiver;
    private Dialog mOptionsDialog;

    private int mAccentColor = 0xFFD0BCFF;
    private int mAccentOnColor = 0xFF381E72;
    private boolean mThemedIcons = false;
    private String mIconShape = "squircle";
    private String mIconThemeKey = "";
    private boolean mHasAnimatedOpen = false;
    private ValueAnimator mOpenAnim;
    private boolean mPendingRetry = false;
    private int mRetryCount = 0;

    private final Runnable mRetryRunnable = new Runnable() {
        @Override
        public void run() {
            mPendingRetry = false;
            if (!sVisible || mTasks.isEmpty()) return;
            boolean needAny = false;
            for (int i = 0; i < mTasks.size(); i++) {
                if (mTasks.get(i).thumb == null) {
                    needAny = true;
                    break;
                }
            }
            if (needAny) {
                fetchMissingThumbnailsAsync();
                if (mRetryCount < 1) {
                    mRetryCount++;
                    mPendingRetry = true;
                    mUiHandler.postDelayed(mRetryRunnable, 200L);
                }
            }
        }
    };

    private static final class AppMeta {
        final String label;
        Drawable icon;

        AppMeta(String label, Drawable icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class TaskItem {
        final int taskId;
        final int persistentId;
        final String packageName;
        final String componentKey;
        final Intent intent;
        final String label;
        Drawable icon;
        Bitmap thumb;

        TaskItem(int taskId, int persistentId, String packageName, String componentKey,
                 Intent intent, String label, Drawable icon, Bitmap thumb) {
            this.taskId = taskId;
            this.persistentId = persistentId;
            this.packageName = packageName;
            this.componentKey = componentKey;
            this.intent = intent;
            this.label = label;
            this.icon = icon;
            this.thumb = thumb;
        }
    }

    // -------------------------------------------------------------------------
    // Static lifecycle hooks invoked from RecentsActivity.smali / Recents.smali
    // -------------------------------------------------------------------------

    public static void attachToActivity(Activity act) {
        if (act == null) return;
        sActivity = act;
        try {
            Window w = act.getWindow();
            if (w != null) {
                Method addPriv = Window.class.getMethod("addPrivateFlags", int.class);
                addPriv.invoke(w, FLAG_NO_MOVE_ANIMATION);
                w.setBackgroundDrawable(new ColorDrawable(0xFF121116));
            }
        } catch (Throwable ignored) {
        }
        PixelRecentsView view = new PixelRecentsView(act);
        view.setSystemUiVisibility(SYSUI_LAYOUT_FLAGS);
        sView = view;
        act.setContentView(view);
        view.registerReceivers();
    }

    public static void onActivityStart(Activity act) {
        if (sView == null && act != null) {
            attachToActivity(act);
        }
        sVisible = true;
        if (sView != null) {
            sView.loadThemeColors();
            sView.updateThemeVisuals();
            sView.applyWallpaperBackground(false);
            sView.reloadAndPresent();
        }
    }

    public static void onActivityResume(Activity act) {
        sForeground = true;
        sVisible = true;
    }

    public static void onActivityNewIntent(Activity act, Intent intent) {
        if (act != null && intent != null) {
            act.setIntent(intent);
        }
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_TOGGLE.equals(action) && sForeground && sVisible && sView != null) {
            sView.dismissAndGoBack();
            return;
        }
        sVisible = true;
        if (sView != null) {
            sView.loadThemeColors();
            sView.updateThemeVisuals();
            sView.reloadAndPresent();
        }
    }

    public static void onActivityPause(Activity act) {
        sForeground = false;
        if (act != null) {
            try {
                int enter = act.getResources().getIdentifier(
                        "recents_return_to_launcher_enter", "anim", act.getPackageName());
                int exit = act.getResources().getIdentifier(
                        "recents_return_to_launcher_exit", "anim", act.getPackageName());
                if (enter != 0 && exit != 0) {
                    act.overridePendingTransition(enter, exit);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void onActivityStop(Activity act) {
        sVisible = false;
        if (sView != null) {
            sView.mUiHandler.removeCallbacks(sView.mRetryRunnable);
            sView.mPendingRetry = false;
            sView.mLoadGen.incrementAndGet();
            sView.cancelOpenAnimation();
            sView.mCarousel.stopSpring();
            sView.mHasAnimatedOpen = false;
            sView.dismissOptionsDialog();
        }
    }

    public static void onActivityDestroy(Activity act) {
        if (sView != null && sView.mActivity == act) {
            sView.unregisterReceivers();
            sView.mUiHandler.removeCallbacks(sView.mRetryRunnable);
            sView.mLoadGen.incrementAndGet();
            sView.cancelOpenAnimation();
            sView.mCarousel.stopSpring();
            sView.dismissOptionsDialog();
            sView = null;
        }
        if (sActivity == act) {
            sActivity = null;
            sForeground = false;
            sVisible = false;
        }
    }

    public static void onActivityBackPressed(Activity act) {
        if (sView != null) {
            if (sView.mOptionsDialog != null && sView.mOptionsDialog.isShowing()) {
                sView.dismissOptionsDialog();
                return;
            }
            sView.dismissAndGoBack();
            return;
        }
        if (act != null) act.finish();
    }

    public static void dismissAndGoBackStatic(Activity act) {
        if (sView != null) {
            sView.dismissAndGoBack();
        } else if (act != null) {
            act.finish();
        }
    }

    public static void dismissAndGoHomeStatic(Activity act) {
        if (sView != null) {
            sView.dismissAndGoHome();
        } else if (act != null) {
            goHome(act);
            act.finish();
        }
    }

    public static boolean toggleIfShowing() {
        if (sForeground && sVisible && sView != null) {
            final PixelRecentsView v = sView;
            v.post(new Runnable() {
                @Override
                public void run() {
                    if (sVisible && sView == v) {
                        v.dismissAndGoBack();
                    }
                }
            });
            return true;
        }
        return false;
    }

    public static void notifyThemeChanged() {
        if (sView != null) {
            sView.post(new Runnable() {
                @Override
                public void run() {
                    if (sView != null) {
                        sView.loadThemeColors();
                        sView.updateThemeVisuals();
                    }
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // Constructor & View construction
    // -------------------------------------------------------------------------

    private int dp(float v) {
        return Math.max(1, Math.round(v * mDensity));
    }

    private float dpf(float v) {
        return v * mDensity;
    }

    private PixelRecentsView(Activity activity) {
        super(activity);
        mActivity = activity;
        mCtx = activity.getApplicationContext();
        float d = getResources().getDisplayMetrics().density;
        mDensity = d > 0f ? d : 0.75f;
        mTouchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();

        setClipChildren(false);
        setClipToPadding(false);

        loadThemeColors();
        buildUi();
        applyWallpaperBackground(false);
    }

    private void buildUi() {
        // Full-bleed baked blurred wallpaper layer (zero black side shades!)
        mWallpaperBg = new View(mActivity);
        mWallpaperBg.setBackgroundColor(0xFF121116);
        addView(mWallpaperBg, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Tap outside cards returns home
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissAndGoHome();
            }
        });

        // Snap-paging card carousel centered vertically between status bar & bottom controls
        mCarousel = new CarouselView(mActivity);
        LayoutParams cLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        cLp.topMargin = dp(28);
        cLp.bottomMargin = dp(64);
        addView(mCarousel, cLp);

        // Bottom controls container (page dots + Clear all pill)
        mBottomControls = new LinearLayout(mActivity);
        mBottomControls.setOrientation(LinearLayout.VERTICAL);
        mBottomControls.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams bLp = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bLp.bottomMargin = dp(14);

        mPageDots = new PageDotsView(mActivity);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(8));
        dotLp.bottomMargin = dp(8);
        mBottomControls.addView(mPageDots, dotLp);

        mClearPill = new TextView(mActivity);
        mClearPill.setText("Clear all");
        PixelFont.applyMedium(mClearPill);
        mClearPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.5f));
        mClearPill.setGravity(Gravity.CENTER);
        mClearPill.setPadding(dp(16), 0, dp(18), 0);
        mClearPill.setCompoundDrawablePadding(dp(6));
        mClearPill.setVisibility(View.GONE);
        mClearPill.setClickable(true);
        mClearPill.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                clearAllTasks();
            }
        });
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        mBottomControls.addView(mClearPill, pillLp);
        addView(mBottomControls, bLp);

        // M3 Empty State
        mEmptyState = new LinearLayout(mActivity);
        mEmptyState.setOrientation(LinearLayout.VERTICAL);
        mEmptyState.setGravity(Gravity.CENTER);
        mEmptyState.setVisibility(View.GONE);
        mEmptyState.setClickable(true);
        mEmptyState.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissAndGoHome();
            }
        });

        FrameLayout badge = new FrameLayout(mActivity);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(0xFF2B2933);
        badge.setBackground(badgeBg);
        mEmptyIcon = new ImageView(mActivity);
        int clearRes = resId("mp_ic_clear", "drawable");
        if (clearRes != 0) mEmptyIcon.setImageResource(clearRes);
        mEmptyIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams eIconLp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER);
        badge.addView(mEmptyIcon, eIconLp);
        LinearLayout.LayoutParams bdgLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        bdgLp.bottomMargin = dp(12);
        mEmptyState.addView(badge, bdgLp);

        TextView emptyTitle = new TextView(mActivity);
        emptyTitle.setText("No recent items");
        PixelFont.applyMedium(emptyTitle);
        emptyTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(14.5f));
        emptyTitle.setTextColor(0xFFF4EFF4);
        emptyTitle.setGravity(Gravity.CENTER);
        mEmptyState.addView(emptyTitle);

        TextView emptySub = new TextView(mActivity);
        emptySub.setText("Tap anywhere to return home");
        PixelFont.applyRegular(emptySub);
        emptySub.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11f));
        emptySub.setTextColor(0xFFB5B0C0);
        emptySub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        mEmptyState.addView(emptySub, subLp);

        addView(mEmptyState, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        updateThemeVisuals();
    }

    private void registerReceivers() {
        if (mReceiver != null) return;
        mReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                String action = intent.getAction();
                if (ACTION_CLOSE.equals(action)) {
                    if (sVisible && !sForeground) {
                        mActivity.finish();
                    }
                } else if (ACTION_THEME.equals(action)) {
                    loadThemeColors(intent);
                    updateThemeVisuals();
                } else if (Intent.ACTION_WALLPAPER_CHANGED.equals(action)) {
                    applyWallpaperBackground(true);
                } else if (ACTION_THUMB_UPDATED.equals(action)) {
                    int tid = intent.getIntExtra(EXTRA_TASK_ID, -1);
                    if (sVisible && tid >= 0) {
                        onThumbnailUpdatedBroadcast(tid);
                    }
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(ACTION_CLOSE);
        f.addAction(ACTION_THEME);
        f.addAction(ACTION_THUMB_UPDATED);
        f.addAction(Intent.ACTION_WALLPAPER_CHANGED);
        try {
            mActivity.registerReceiver(mReceiver, f);
        } catch (Throwable ignored) {
        }
    }

    private void unregisterReceivers() {
        if (mReceiver == null) return;
        try {
            mActivity.unregisterReceiver(mReceiver);
        } catch (Throwable ignored) {
        }
        mReceiver = null;
    }

    // -------------------------------------------------------------------------
    // Theme & Wallpaper Blur
    // -------------------------------------------------------------------------

    private void loadThemeColors() {
        loadThemeColors(null);
    }

    private void loadThemeColors(Intent extra) {
        mAccentColor = readColor("tassve_accent_color", 0xFFD0BCFF);
        mAccentOnColor = readColor("tassve_accent_on_color", 0xFF381E72);
        int themed = 0;
        try {
            themed = Settings.System.getInt(mCtx.getContentResolver(), "tassve_themed_icons", 0);
        } catch (Throwable ignored) {}
        String shape = null;
        try {
            shape = Settings.System.getString(mCtx.getContentResolver(), "tassve_icon_shape");
        } catch (Throwable ignored) {}
        if (extra != null) {
            if (extra.hasExtra("themed_icons")) themed = extra.getIntExtra("themed_icons", themed);
            if (extra.hasExtra("icon_shape")) shape = extra.getStringExtra("icon_shape");
        }
        mThemedIcons = (themed != 0);
        mIconShape = (shape != null && shape.length() > 0) ? shape : "squircle";
        String nextKey = mIconShape + "|" + (mThemedIcons ? 1 : 0) + "|" + mAccentColor;
        if (!nextKey.equals(mIconThemeKey)) {
            mIconThemeKey = nextKey;
            sMetaCache.clear();
            refreshCardIcons();
        }
    }

    private void refreshCardIcons() {
        if (mCardViews.isEmpty()) return;
        PackageManager pm = mCtx.getPackageManager();
        for (int i = 0; i < mCardViews.size(); i++) {
            CardView cv = mCardViews.get(i);
            AppMeta meta = getAppMeta(pm, cv.item.intent, cv.item.componentKey);
            if (meta != null && meta.icon != null) {
                cv.item.icon = meta.icon;
                cv.iconView.setImageDrawable(meta.icon);
                cv.preview.setAppIcon(meta.icon);
            }
        }
    }

    private int readColor(String key, int fallback) {
        try {
            String hex = Settings.System.getString(mCtx.getContentResolver(), key);
            if (hex != null && hex.trim().length() > 0) {
                hex = hex.trim();
                return Color.parseColor(hex.startsWith("#") ? hex : "#" + hex);
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private float readAnimScale() {
        try {
            return Settings.Global.getFloat(
                    mCtx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
        } catch (Throwable ignored) {
            return 1.0f;
        }
    }

    private void updateThemeVisuals() {
        // Clear all M3 tonal pill
        StateListDrawable sld = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0xFF3D3A48);
        pressed.setCornerRadius(dpf(17));
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(0xFF2B2933);
        normal.setCornerRadius(dpf(17));
        sld.addState(new int[] { android.R.attr.state_pressed }, pressed);
        sld.addState(new int[0], normal);
        mClearPill.setBackground(sld);
        mClearPill.setTextColor(mAccentColor);

        int clearRes = resId("mp_ic_clear", "drawable");
        if (clearRes != 0) {
            Drawable icon = getResources().getDrawable(clearRes);
            if (icon != null) {
                icon = icon.mutate();
                icon.setColorFilter(mAccentColor, PorterDuff.Mode.SRC_IN);
                int sz = dp(14);
                icon.setBounds(0, 0, sz, sz);
                mClearPill.setCompoundDrawables(icon, null, null, null);
            }
        }
        if (mEmptyIcon != null) {
            mEmptyIcon.setColorFilter(mAccentColor, PorterDuff.Mode.SRC_IN);
        }
        if (mPageDots != null) {
            mPageDots.setAccentColor(mAccentColor);
        }
        for (int i = 0; i < mCardViews.size(); i++) {
            mCardViews.get(i).preview.setAccentColor(mAccentColor);
        }
    }

    private void applyWallpaperBackground(boolean forceRefresh) {
        Bitmap blurred = getBakedBlurredWallpaper(mCtx, forceRefresh);
        if (blurred != null && !blurred.isRecycled()) {
            BitmapDrawable bd = new BitmapDrawable(getResources(), blurred);
            bd.setFilterBitmap(true);
            mWallpaperBg.setBackground(bd);
        } else {
            mWallpaperBg.setBackgroundColor(0xFF121116);
        }
    }

    private static Bitmap getBakedBlurredWallpaper(Context ctx, boolean forceRefresh) {
        try {
            WallpaperManager wm = WallpaperManager.getInstance(ctx);
            Drawable d = wm.getDrawable();
            if (d == null) return null;
            int gen = (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null)
                    ? ((BitmapDrawable) d).getBitmap().getGenerationId()
                    : d.hashCode();
            if (!forceRefresh && sBlurWallpaper != null && !sBlurWallpaper.isRecycled()
                    && sBlurWallpaperGen == gen) {
                return sBlurWallpaper;
            }
            Bitmap small = Bitmap.createBitmap(BLUR_W, BLUR_H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            if (d instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) d).getBitmap();
                if (src != null && !src.isRecycled()) {
                    c.drawBitmap(src, new Rect(0, 0, src.getWidth(), src.getHeight()),
                            new Rect(0, 0, BLUR_W, BLUR_H), null);
                }
            } else {
                d.setBounds(0, 0, BLUR_W, BLUR_H);
                d.draw(c);
            }
            int[] px = new int[BLUR_W * BLUR_H];
            int[] tmp = new int[BLUR_W * BLUR_H];
            small.getPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
            for (int pass = 0; pass < 4; pass++) {
                blurH(px, tmp, BLUR_W, BLUR_H, 4);
                blurV(tmp, px, BLUR_W, BLUR_H, 4);
            }
            // Subtle 28% OLED dark veil so blurred wallpaper glows cleanly behind cards
            final int invA = 255 - 0x48;
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                int r = (((p >> 16) & 0xFF) * invA) / 255;
                int g = (((p >> 8) & 0xFF) * invA) / 255;
                int b = ((p & 0xFF) * invA) / 255;
                px[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
            small.setPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
            if (sBlurWallpaper != null && !sBlurWallpaper.isRecycled()) {
                sBlurWallpaper.recycle();
            }
            sBlurWallpaper = small;
            sBlurWallpaperGen = gen;
            return sBlurWallpaper;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void blurH(int[] src, int[] dst, int w, int h, int radius) {
        int span = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int x = i < 0 ? 0 : (i >= w ? w - 1 : i);
                int p = src[row + x];
                rSum += (p >> 16) & 0xFF;
                gSum += (p >> 8) & 0xFF;
                bSum += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = 0xFF000000 | ((rSum / span) << 16) | ((gSum / span) << 8) | (bSum / span);
                int xOut = x - radius;
                if (xOut < 0) xOut = 0;
                int xIn = x + radius + 1;
                if (xIn >= w) xIn = w - 1;
                int pOut = src[row + xOut], pIn = src[row + xIn];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    private static void blurV(int[] src, int[] dst, int w, int h, int radius) {
        int span = radius * 2 + 1;
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int y = i < 0 ? 0 : (i >= h ? h - 1 : i);
                int p = src[y * w + x];
                rSum += (p >> 16) & 0xFF;
                gSum += (p >> 8) & 0xFF;
                bSum += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xFF000000 | ((rSum / span) << 16) | ((gSum / span) << 8) | (bSum / span);
                int yOut = y - radius;
                if (yOut < 0) yOut = 0;
                int yIn = y + radius + 1;
                if (yIn >= h) yIn = h - 1;
                int pOut = src[yOut * w + x], pIn = src[yIn * w + x];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Task Enumeration & Lean Thumbnail Caching
    // -------------------------------------------------------------------------

    private void reloadAndPresent() {
        mUiHandler.removeCallbacks(mRetryRunnable);
        mPendingRetry = false;
        mRetryCount = 0;
        mLoadGen.incrementAndGet();

        List<TaskItem> loaded = enumerateRecentTasks();
        mTasks.clear();
        mTasks.addAll(loaded);

        rebuildCards();
        updateEmptyOrPopulatedUi();
        playOpenAnimationOnce();

        boolean needAny = false;
        for (int i = 0; i < mTasks.size(); i++) {
            if (mTasks.get(i).thumb == null) {
                needAny = true;
                break;
            }
        }
        if (needAny) {
            fetchMissingThumbnailsAsync();
            if (!mPendingRetry) {
                mPendingRetry = true;
                mUiHandler.postDelayed(mRetryRunnable, 140L);
            }
        }
    }

    private List<TaskItem> enumerateRecentTasks() {
        List<TaskItem> result = new ArrayList<TaskItem>();
        ActivityManager am = (ActivityManager) mCtx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return result;
        PackageManager pm = mCtx.getPackageManager();
        ActivityInfo homeInfo = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .resolveActivityInfo(pm, 0);
        String sysuiPkg = mCtx.getPackageName();

        List<ActivityManager.RecentTaskInfo> recent = null;
        try {
            recent = am.getRecentTasks(12, ActivityManager.RECENT_IGNORE_UNAVAILABLE);
        } catch (Throwable ignored) {
        }
        if (recent == null) return result;

        Set<Integer> aliveIds = new HashSet<Integer>();
        List<TaskItem> newestFirst = new ArrayList<TaskItem>();
        for (int i = 0; i < recent.size() && newestFirst.size() < MAX_RECENT_TASKS; i++) {
            ActivityManager.RecentTaskInfo info = recent.get(i);
            if (info == null || info.baseIntent == null) continue;
            Intent intent = new Intent(info.baseIntent);
            if (info.origActivity != null) {
                intent.setComponent(info.origActivity);
            }
            ComponentName cmp = intent.getComponent();
            if (cmp == null) continue;
            if (isHomeActivity(cmp, homeInfo)) continue;
            String pkg = cmp.getPackageName();
            if (sysuiPkg.equals(pkg)) continue;

            intent.setFlags((intent.getFlags() & ~Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            String cmpKey = cmp.flattenToShortString();
            AppMeta meta = getAppMeta(pm, intent, cmpKey);
            if (meta == null) continue;

            aliveIds.add(info.persistentId);
            Bitmap thumb = queryValidThumbnail(am, info.persistentId, pkg);
            newestFirst.add(new TaskItem(info.id, info.persistentId, pkg, cmpKey,
                    intent, meta.label, meta.icon, thumb));
        }

        // Prune dead task entries from thumbnail cache
        Iterator<Integer> it = sThumbCache.keySet().iterator();
        while (it.hasNext()) {
            if (!aliveIds.contains(it.next())) {
                it.remove();
            }
        }

        // Order oldest (0) -> most recent (N-1) so latest card sits on the right/active
        for (int i = newestFirst.size() - 1; i >= 0; i--) {
            result.add(newestFirst.get(i));
        }
        return result;
    }

    private Bitmap queryValidThumbnail(ActivityManager am, int persistentId, String pkg) {
        // Fast path: live kernel/AMS thumbnail
        Bitmap fresh = fetchTaskTopThumbnail(am, persistentId);
        if (isValidPreview(fresh)) {
            sThumbCache.put(persistentId, fresh);
            if (pkg != null) sPkgThumbCache.put(pkg, fresh);
            return fresh;
        }
        // Fallback 1: previously validated thumbnail for this exact task
        Bitmap cached = sThumbCache.get(persistentId);
        if (isValidPreview(cached)) {
            return cached;
        }
        // Fallback 2: previously validated thumbnail for this package (restarted task)
        if (pkg != null) {
            Bitmap pkgCached = sPkgThumbCache.get(pkg);
            if (isValidPreview(pkgCached)) {
                return pkgCached;
            }
        }
        return null;
    }

    private static Bitmap fetchTaskTopThumbnail(ActivityManager am, int persistentId) {
        if (am == null || persistentId < 0) return null;
        try {
            if (!sGetTaskTopThumbnailChecked) {
                sGetTaskTopThumbnailChecked = true;
                sGetTaskTopThumbnail = ActivityManager.class.getMethod("getTaskTopThumbnail", int.class);
            }
            if (sGetTaskTopThumbnail != null) {
                Object out = sGetTaskTopThumbnail.invoke(am, persistentId);
                if (out instanceof Bitmap) return (Bitmap) out;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean removeTaskCompat(ActivityManager am, int persistentId, int flags) {
        if (am == null || persistentId < 0) return false;
        try {
            if (!sRemoveTaskChecked) {
                sRemoveTaskChecked = true;
                sRemoveTaskMethod = ActivityManager.class.getMethod("removeTask", int.class, int.class);
            }
            if (sRemoveTaskMethod != null) {
                Object res = sRemoveTaskMethod.invoke(am, persistentId, flags);
                return Boolean.TRUE.equals(res);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isValidPreview(Bitmap bm) {
        if (bm == null || bm.isRecycled()) return false;
        int w = bm.getWidth();
        int h = bm.getHeight();
        if (w < 8 || h < 8) return false;
        int minLum = 255;
        int maxLum = 0;
        int brightCount = 0;
        for (int yi = 1; yi <= 5; yi++) {
            int y = (h * yi) / 6;
            for (int xi = 1; xi <= 5; xi++) {
                int x = (w * xi) / 6;
                int c = bm.getPixel(x, y);
                int r = Color.red(c);
                int g = Color.green(c);
                int b = Color.blue(c);
                int mx = Math.max(r, Math.max(g, b));
                int lum = (r * 3 + g * 6 + b) / 10;
                if (lum < minLum) minLum = lum;
                if (lum > maxLum) maxLum = lum;
                if (mx >= 32) brightCount++;
            }
        }
        if (maxLum < 24) return false;
        if ((maxLum - minLum) < 8 && brightCount == 0) return false;
        return true;
    }

    private static boolean isHomeActivity(ComponentName cmp, ActivityInfo homeInfo) {
        return homeInfo != null
                && homeInfo.packageName.equals(cmp.getPackageName())
                && homeInfo.name.equals(cmp.getClassName());
    }

    private AppMeta getAppMeta(PackageManager pm, Intent intent, String cmpKey) {
        AppMeta cached = sMetaCache.get(cmpKey);
        if (cached != null) return cached;
        try {
            ResolveInfo ri = pm.resolveActivity(intent, 0);
            if (ri == null || ri.activityInfo == null) return null;
            CharSequence cs = ri.activityInfo.loadLabel(pm);
            if (cs == null || cs.length() == 0) return null;
            Drawable rawIcon = null;
            try {
                rawIcon = ri.activityInfo.loadIcon(pm);
            } catch (Throwable ignored) {
            }
            Drawable icon = TassveIconHelper.renderIcon(
                    mCtx, pm,
                    ri.activityInfo.packageName, ri.activityInfo.name, cs.toString(),
                    rawIcon, 36, mAccentColor, mIconShape, mThemedIcons);
            AppMeta meta = new AppMeta(cs.toString(), icon);
            sMetaCache.put(cmpKey, meta);
            return meta;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void fetchMissingThumbnailsAsync() {
        final int gen = mLoadGen.get();
        final List<Integer> missingIds = new ArrayList<Integer>();
        final List<String> missingPkgs = new ArrayList<String>();
        for (int i = 0; i < mTasks.size(); i++) {
            TaskItem item = mTasks.get(i);
            if (item.thumb == null) {
                missingIds.add(item.persistentId);
                missingPkgs.add(item.packageName);
            }
        }
        if (missingIds.isEmpty()) return;

        new Thread(new Runnable() {
            @Override
            public void run() {
                ActivityManager am = (ActivityManager) mCtx.getSystemService(Context.ACTIVITY_SERVICE);
                if (am == null) return;
                for (int i = 0; i < missingIds.size(); i++) {
                    if (mLoadGen.get() != gen || !sVisible) return;
                    final int pid = missingIds.get(i);
                    final String pkg = missingPkgs.get(i);
                    final Bitmap bm = fetchTaskTopThumbnail(am, pid);
                    if (isValidPreview(bm)) {
                        mUiHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (mLoadGen.get() != gen || !sVisible) return;
                                applyFetchedThumbnail(pid, pkg, bm);
                            }
                        });
                    }
                }
            }
        }, "RecentsThumbFetch").start();
    }

    private void onThumbnailUpdatedBroadcast(final int taskId) {
        final int gen = mLoadGen.get();
        new Thread(new Runnable() {
            @Override
            public void run() {
                ActivityManager am = (ActivityManager) mCtx.getSystemService(Context.ACTIVITY_SERVICE);
                if (am == null) return;
                final Bitmap bm = fetchTaskTopThumbnail(am, taskId);
                if (isValidPreview(bm)) {
                    mUiHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (mLoadGen.get() != gen || !sVisible) return;
                            applyFetchedThumbnail(taskId, null, bm);
                        }
                    });
                }
            }
        }, "RecentsThumbPush").start();
    }

    private void applyFetchedThumbnail(int taskIdOrPersistentId, String pkg, Bitmap bm) {
        if (!isValidPreview(bm)) return;
        for (int i = 0; i < mTasks.size(); i++) {
            TaskItem item = mTasks.get(i);
            if (item.persistentId == taskIdOrPersistentId || item.taskId == taskIdOrPersistentId) {
                item.thumb = bm;
                sThumbCache.put(item.persistentId, bm);
                if (item.packageName != null) sPkgThumbCache.put(item.packageName, bm);
                if (i < mCardViews.size()) {
                    mCardViews.get(i).preview.setBitmap(bm, true);
                }
                return;
            }
        }
        if (pkg != null) {
            sPkgThumbCache.put(pkg, bm);
        }
    }

    // -------------------------------------------------------------------------
    // Cards & Presentation
    // -------------------------------------------------------------------------

    private void rebuildCards() {
        mCarousel.removeAllViews();
        mCardViews.clear();
        for (int i = 0; i < mTasks.size(); i++) {
            TaskItem item = mTasks.get(i);
            CardView card = new CardView(mActivity, item);
            mCardViews.add(card);
            mCarousel.addView(card);
        }
        int active = Math.max(0, mTasks.size() - 1);
        mCarousel.resetToIndex(active);
        mPageDots.setCount(mTasks.size());
        mPageDots.setPosition(active);
    }

    private void updateEmptyOrPopulatedUi() {
        boolean empty = mTasks.isEmpty();
        mEmptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        mCarousel.setVisibility(empty ? View.GONE : View.VISIBLE);
        mClearPill.setVisibility(empty ? View.GONE : View.VISIBLE);
        mPageDots.setVisibility(mTasks.size() >= 2 ? View.VISIBLE : View.GONE);
    }

    private void cancelOpenAnimation() {
        if (mOpenAnim != null) {
            mOpenAnim.cancel();
            mOpenAnim = null;
        }
    }

    private void playOpenAnimationOnce() {
        if (mHasAnimatedOpen) return;
        mHasAnimatedOpen = true;
        cancelOpenAnimation();

        float scale = readAnimScale();
        if (scale <= 0f) {
            mCarousel.setAlpha(1f);
            mCarousel.setScaleX(1f);
            mCarousel.setScaleY(1f);
            mBottomControls.setAlpha(1f);
            mEmptyState.setAlpha(1f);
            return;
        }
        long dur = Math.max(80L, Math.round(240f * Math.min(scale, 1.5f)));
        mCarousel.setAlpha(0f);
        mCarousel.setScaleX(1.08f);
        mCarousel.setScaleY(1.08f);
        mBottomControls.setAlpha(0f);
        mEmptyState.setAlpha(0f);

        mOpenAnim = ValueAnimator.ofFloat(0f, 1f);
        mOpenAnim.setDuration(dur);
        mOpenAnim.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        mOpenAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float f = (Float) animation.getAnimatedValue();
                float s = 1.08f - 0.08f * f;
                mCarousel.setScaleX(s);
                mCarousel.setScaleY(s);
                mCarousel.setAlpha(f);
                mBottomControls.setAlpha(f);
                mEmptyState.setAlpha(f);
            }
        });
        mOpenAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                mCarousel.setScaleX(1f);
                mCarousel.setScaleY(1f);
                mCarousel.setAlpha(1f);
                mBottomControls.setAlpha(1f);
                mEmptyState.setAlpha(1f);
                mOpenAnim = null;
            }
        });
        mOpenAnim.start();
    }

    // -------------------------------------------------------------------------
    // Actions: Launch, Dismiss, Clear All, Go Back, Go Home, M3 Options Dialog
    // -------------------------------------------------------------------------

    private void launchTask(TaskItem item, View previewView) {
        if (item == null) return;
        dismissOptionsDialog();
        ActivityManager am = (ActivityManager) mCtx.getSystemService(Context.ACTIVITY_SERVICE);
        BundleOpts opts = buildScaleUpOpts(previewView);
        try {
            if (item.taskId >= 0 && am != null) {
                am.moveTaskToFront(item.taskId, ActivityManager.MOVE_TASK_WITH_HOME,
                        opts != null ? opts.bundle : null);
            } else if (item.intent != null) {
                Intent i = new Intent(item.intent);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
                        | Intent.FLAG_ACTIVITY_TASK_ON_HOME);
                if (opts != null && opts.bundle != null) {
                    mCtx.startActivity(i, opts.bundle);
                } else {
                    mCtx.startActivity(i);
                }
            }
        } catch (Throwable ignored) {
        }
        mActivity.finish();
    }

    private static final class BundleOpts {
        final android.os.Bundle bundle;
        BundleOpts(android.os.Bundle b) { this.bundle = b; }
    }

    private BundleOpts buildScaleUpOpts(View preview) {
        if (preview == null || preview.getWidth() <= 0 || preview.getHeight() <= 0) return null;
        try {
            ActivityOptions ao = ActivityOptions.makeScaleUpAnimation(
                    preview, 0, 0, preview.getWidth(), preview.getHeight());
            return new BundleOpts(ao.toBundle());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void dismissTaskAt(final int index) {
        if (index < 0 || index >= mTasks.size()) return;
        final TaskItem item = mTasks.remove(index);
        final CardView card = mCardViews.remove(index);
        mCarousel.removeView(card);

        sThumbCache.remove(item.persistentId);
        if (item.packageName != null) sPkgThumbCache.remove(item.packageName);

        ActivityManager am = (ActivityManager) mCtx.getSystemService(Context.ACTIVITY_SERVICE);
        removeTaskCompat(am, item.persistentId, 1);

        if (mTasks.isEmpty()) {
            sForeground = false;
            sVisible = false;
            dismissAndGoHome();
            return;
        }
        int nextIdx = Math.min(index, mTasks.size() - 1);
        mPageDots.setCount(mTasks.size());
        mPageDots.setVisibility(mTasks.size() >= 2 ? View.VISIBLE : View.GONE);
        mCarousel.snapToIndexAfterRemoval(nextIdx);
    }

    private void animateAndDismissCard(final CardView card) {
        final int idx = mCardViews.indexOf(card);
        if (idx < 0) return;
        float dist = Math.max(dp(180), mCarousel.getHeight());
        card.animate().cancel();
        card.animate()
                .translationY(-dist)
                .alpha(0f)
                .scaleX(0.9f)
                .scaleY(0.9f)
                .setDuration(180L)
                .setInterpolator(PixelPathInterpolator.emphasizedAccel())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        card.animate().setListener(null);
                        int curIdx = mCardViews.indexOf(card);
                        if (curIdx >= 0) {
                            dismissTaskAt(curIdx);
                        }
                    }
                })
                .start();
    }

    private void clearAllTasks() {
        if (mTasks.isEmpty()) return;
        sForeground = false;
        sVisible = false;
        dismissOptionsDialog();
        final List<TaskItem> toClear = new ArrayList<TaskItem>(mTasks);
        float dist = Math.max(dp(180), mCarousel.getHeight());

        for (int i = 0; i < mCardViews.size(); i++) {
            CardView cv = mCardViews.get(i);
            cv.animate().cancel();
            cv.animate()
                    .translationY(-dist)
                    .alpha(0f)
                    .setDuration(180L)
                    .setInterpolator(PixelPathInterpolator.emphasizedAccel())
                    .start();
        }
        mUiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                ActivityManager am = (ActivityManager) mCtx.getSystemService(Context.ACTIVITY_SERVICE);
                for (int i = 0; i < toClear.size(); i++) {
                    TaskItem t = toClear.get(i);
                    removeTaskCompat(am, t.persistentId, 1);
                }
                sThumbCache.clear();
                sPkgThumbCache.clear();
                mTasks.clear();
                mCardViews.clear();
                mCarousel.removeAllViews();
                dismissAndGoHome();
            }
        }, 180L);
    }

    private void dismissAndGoBack() {
        dismissOptionsDialog();
        ActivityManager am = (ActivityManager) mCtx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            List<ActivityManager.RecentTaskInfo> recent = null;
            try {
                recent = am.getRecentTasks(2,
                        ActivityManager.RECENT_WITH_EXCLUDED
                                | ActivityManager.RECENT_IGNORE_UNAVAILABLE);
            } catch (Throwable ignored) {
            }
            if (recent != null && recent.size() > 1) {
                ActivityManager.RecentTaskInfo prev = recent.get(1);
                Intent base = prev != null && prev.baseIntent != null
                        ? new Intent(prev.baseIntent) : null;
                if (base != null && prev.origActivity != null) {
                    base.setComponent(prev.origActivity);
                }
                ComponentName cmp = base != null ? base.getComponent() : null;
                ActivityInfo homeInfo = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .resolveActivityInfo(mCtx.getPackageManager(), 0);
                if (cmp != null && !isHomeActivity(cmp, homeInfo)
                        && !mCtx.getPackageName().equals(cmp.getPackageName())) {
                    for (int i = 0; i < mTasks.size(); i++) {
                        TaskItem item = mTasks.get(i);
                        if (item.persistentId == prev.persistentId
                                || (prev.id >= 0 && item.taskId == prev.id)) {
                            CardView card = i < mCardViews.size() ? mCardViews.get(i) : null;
                            launchTask(item, card != null ? card.preview : null);
                            return;
                        }
                    }
                    if (prev.id >= 0) {
                        try {
                            am.moveTaskToFront(prev.id, ActivityManager.MOVE_TASK_WITH_HOME);
                            mActivity.finish();
                            return;
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
        dismissAndGoHome();
    }

    private void dismissAndGoHome() {
        dismissOptionsDialog();
        goHome(mActivity);
        mActivity.finish();
    }

    private static void goHome(Activity act) {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            act.startActivity(home);
        } catch (Throwable ignored) {
        }
    }

    private void dismissOptionsDialog() {
        if (mOptionsDialog != null) {
            try {
                if (mOptionsDialog.isShowing()) mOptionsDialog.dismiss();
            } catch (Throwable ignored) {
            }
            mOptionsDialog = null;
        }
    }

    private void showAppOptionsDialog(final TaskItem item, final CardView card) {
        dismissOptionsDialog();
        if (item == null || mActivity.isFinishing()) return;

        final Dialog d = new Dialog(mActivity);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final LinearLayout root = new LinearLayout(mActivity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(14));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFF1E1C24);
        float topR = dpf(25);
        cardBg.setCornerRadii(new float[] { topR, topR, topR, topR, 0f, 0f, 0f, 0f });
        root.setBackground(cardBg);

        // Centered drag handle pill (32dp x 3dp, #5E5A68) + swipe-down-to-dismiss
        FrameLayout grip = new FrameLayout(mActivity);
        View pill = new View(mActivity);
        GradientDrawable pd = new GradientDrawable();
        pd.setColor(0xFF5E5A68);
        pd.setCornerRadius(dpf(2));
        pill.setBackground(pd);
        grip.addView(pill, new FrameLayout.LayoutParams(dp(32), dp(3), Gravity.CENTER));
        grip.setOnTouchListener(new OnTouchListener() {
            private float mStartY;
            private float mLastDy;
            @Override public boolean onTouch(View v, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) { mStartY = ev.getRawY(); mLastDy = 0f; return true; }
                if (act == MotionEvent.ACTION_MOVE) {
                    float dy = Math.max(0f, ev.getRawY() - mStartY);
                    mLastDy = dy;
                    root.setTranslationY(dy);
                    return true;
                }
                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (mLastDy > Math.max(dp(36), root.getHeight() * 0.28f)) dismissOptionsDialog();
                    else root.animate().translationY(0f).setDuration(150L)
                            .setInterpolator(PixelPathInterpolator.emphasizedDecel()).start();
                    return true;
                }
                return false;
            }
        });
        root.addView(grip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));

        // Header: icon + app title
        LinearLayout hdr = new LinearLayout(mActivity);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(mActivity);
        if (item.icon != null) iv.setImageDrawable(item.icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        ivLp.rightMargin = dp(10);
        hdr.addView(iv, ivLp);

        TextView title = new TextView(mActivity);
        title.setText(item.label);
        PixelFont.applyMedium(title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(15.5f));
        title.setTextColor(0xFFF4EFF4);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = dp(12);
        root.addView(hdr, hdrLp);

        // Action row: App info
        root.addView(buildDialogActionRow("mp_ic_settings", "App info", new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissOptionsDialog();
                try {
                    Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", item.packageName, null));
                    info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    mActivity.startActivity(info);
                } catch (Throwable ignored) {
                }
            }
        }));

        // Action row: Close app
        root.addView(buildDialogActionRow("mp_ic_close", "Close app", new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissOptionsDialog();
                animateAndDismissCard(card);
            }
        }));

        // Cancel tonal pill
        TextView cancel = new TextView(mActivity);
        cancel.setText("Cancel");
        PixelFont.applyMedium(cancel);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(12.5f));
        cancel.setTextColor(mAccentColor);
        cancel.setGravity(Gravity.CENTER);
        StateListDrawable cSld = new StateListDrawable();
        GradientDrawable cPressed = new GradientDrawable();
        cPressed.setColor(0xFF3D3A48);
        cPressed.setCornerRadius(dpf(17));
        GradientDrawable cNormal = new GradientDrawable();
        cNormal.setColor(0xFF2B2933);
        cNormal.setCornerRadius(dpf(17));
        cSld.addState(new int[] { android.R.attr.state_pressed }, cPressed);
        cSld.addState(new int[0], cNormal);
        cancel.setBackground(cSld);
        cancel.setClickable(true);
        cancel.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissOptionsDialog();
            }
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        cLp.topMargin = dp(10);
        root.addView(cancel, cLp);

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.62f;
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.x = 0;
            lp.y = 0;
            lp.horizontalMargin = 0f;
            lp.verticalMargin = 0f;
            w.setAttributes(lp);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
            View content = w.findViewById(android.R.id.content);
            if (content != null) content.setPadding(0, 0, 0, 0);
        }
        d.setCanceledOnTouchOutside(true);
        mOptionsDialog = d;
        d.show();

        // Smooth M3 bottom-sheet slide-up + fade
        float s = readAnimScale();
        if (s > 0f) {
            root.setTranslationY(dpf(180));
            root.setAlpha(0f);
            root.animate().translationY(0f).alpha(1f)
                    .setDuration(Math.max(80L, Math.round(240f * Math.min(s, 1.5f))))
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                    .start();
        }
    }

    private LinearLayout buildDialogActionRow(String iconName, String label, OnClickListener click) {
        LinearLayout row = new LinearLayout(mActivity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        StateListDrawable sld = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0xFF34313E);
        pressed.setCornerRadius(dpf(14));
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(0xFF2B2933);
        normal.setCornerRadius(dpf(14));
        sld.addState(new int[] { android.R.attr.state_pressed }, pressed);
        sld.addState(new int[0], normal);
        row.setBackground(sld);
        row.setClickable(true);
        row.setOnClickListener(click);

        ImageView iv = new ImageView(mActivity);
        int ir = resId(iconName, "drawable");
        if (ir != 0) iv.setImageResource(ir);
        iv.setColorFilter(mAccentColor, PorterDuff.Mode.SRC_IN);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        iLp.rightMargin = dp(10);
        row.addView(iv, iLp);

        TextView tv = new TextView(mActivity);
        tv.setText(label);
        PixelFont.applyMedium(tv);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(13f));
        tv.setTextColor(0xFFF4EFF4);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(6);
        row.setLayoutParams(rLp);
        return row;
    }

    private int resId(String name, String type) {
        return getResources().getIdentifier(name, type, mCtx.getPackageName());
    }

    // -------------------------------------------------------------------------
    // Inner View: PageDotsView (active capsule in live accent)
    // -------------------------------------------------------------------------

    private final class PageDotsView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private int mCount = 0;
        private float mPos = 0f;
        private int mAccent = 0xFFD0BCFF;

        PageDotsView(Context ctx) {
            super(ctx);
        }

        void setAccentColor(int color) {
            mAccent = color;
            invalidate();
        }

        void setCount(int count) {
            mCount = count;
            requestLayout();
            invalidate();
        }

        void setPosition(float pos) {
            mPos = pos;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int dot = dp(4);
            int activeW = dp(12);
            int gap = dp(5);
            int w = mCount <= 0 ? 0 : activeW + Math.max(0, mCount - 1) * (dot + gap) + dp(4);
            setMeasuredDimension(w, dp(8));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mCount < 2) return;
            float dot = dpf(4);
            float activeW = dpf(12);
            float gap = dpf(5);
            float cy = getHeight() * 0.5f;
            float r = dot * 0.5f;
            float clamped = Math.max(0f, Math.min(mCount - 1, mPos));
            float x = dpf(2);
            for (int i = 0; i < mCount; i++) {
                float dist = Math.abs(clamped - i);
                float focus = dist >= 1f ? 0f : (1f - dist);
                float w = dot + (activeW - dot) * focus;
                mPaint.setColor(blendColor(0x55FFFFFF, mAccent, focus));
                mRect.set(x, cy - r, x + w, cy + r);
                canvas.drawRoundRect(mRect, r, r, mPaint);
                x += w + gap;
            }
        }
    }

    private static int blendColor(int c0, int c1, float f) {
        int a = Math.round(Color.alpha(c0) + (Color.alpha(c1) - Color.alpha(c0)) * f);
        int r = Math.round(Color.red(c0) + (Color.red(c1) - Color.red(c0)) * f);
        int g = Math.round(Color.green(c0) + (Color.green(c1) - Color.green(c0)) * f);
        int b = Math.round(Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * f);
        return Color.argb(a, r, g, b);
    }

    // -------------------------------------------------------------------------
    // Inner View: CardPreviewView (single-pass BitmapShader rounded card)
    // -------------------------------------------------------------------------

    private final class CardPreviewView extends View {
        private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mBmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix mMatrix = new Matrix();
        private final RectF mDst = new RectF();
        private Drawable mAppIcon;
        private final float mRadius;

        private Bitmap mBitmap;
        private BitmapShader mShader;
        private int mCrossfadeAlpha = 255;
        private ValueAnimator mFadeAnim;
        private int mAccent = 0xFFD0BCFF;

        CardPreviewView(Context ctx, TaskItem item) {
            super(ctx);
            mAppIcon = item.icon;
            mRadius = dpf(16);
            mBgPaint.setColor(0xFF1D1B24);
            mBorderPaint.setStyle(Paint.Style.STROKE);
            mBorderPaint.setStrokeWidth(Math.max(1f, dpf(1f)));
            mBorderPaint.setColor(0x2EFFFFFF);
            mAccent = mAccentColor;
            updateHaloColor();
            if (item.thumb != null) {
                setBitmap(item.thumb, false);
            }
        }

        void setAccentColor(int accent) {
            mAccent = accent;
            updateHaloColor();
            invalidate();
        }

        void setAppIcon(Drawable icon) {
            mAppIcon = icon;
            invalidate();
        }

        private void updateHaloColor() {
            mHaloPaint.setColor(Color.argb(44, Color.red(mAccent), Color.green(mAccent), Color.blue(mAccent)));
        }

        void setBitmap(Bitmap bm, boolean animate) {
            if (bm == null || bm.isRecycled()) return;
            mBitmap = bm;
            mShader = new BitmapShader(bm, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            mBmpPaint.setShader(mShader);
            updateShaderMatrix();
            if (mFadeAnim != null) {
                mFadeAnim.cancel();
                mFadeAnim = null;
            }
            if (animate && readAnimScale() > 0f) {
                mCrossfadeAlpha = 0;
                mFadeAnim = ValueAnimator.ofInt(0, 255);
                mFadeAnim.setDuration(140L);
                mFadeAnim.setInterpolator(PixelPathInterpolator.standard());
                mFadeAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(ValueAnimator animation) {
                        mCrossfadeAlpha = (Integer) animation.getAnimatedValue();
                        invalidate();
                    }
                });
                mFadeAnim.start();
            } else {
                mCrossfadeAlpha = 255;
                invalidate();
            }
        }

        private void updateShaderMatrix() {
            if (mShader == null || mBitmap == null || mBitmap.isRecycled()) return;
            int w = getWidth();
            int h = getHeight();
            int bw = mBitmap.getWidth();
            int bh = mBitmap.getHeight();
            if (w <= 0 || h <= 0 || bw <= 0 || bh <= 0) return;
            float scale = Math.max(w / (float) bw, h / (float) bh);
            float dx = (w - bw * scale) * 0.5f;
            float dy = (h - bh * scale) * 0.5f;
            mMatrix.setScale(scale, scale);
            mMatrix.postTranslate(dx, dy);
            mShader.setLocalMatrix(mMatrix);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float half = mBorderPaint.getStrokeWidth() * 0.5f;
            mDst.set(half, half, w - half, h - half);
            updateShaderMatrix();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            // Card surface fill
            canvas.drawRoundRect(mDst, mRadius, mRadius, mBgPaint);

            // Placeholder when awaiting thumbnail (never a black rectangle!)
            if (mShader == null || mCrossfadeAlpha < 255) {
                float cx = w * 0.5f;
                float cy = h * 0.48f;
                canvas.drawCircle(cx, cy, dp(36), mHaloPaint);
                if (mAppIcon != null) {
                    int sz = dp(44);
                    int l = Math.round(cx - sz * 0.5f);
                    int t = Math.round(cy - sz * 0.5f);
                    mAppIcon.setBounds(l, t, l + sz, t + sz);
                    mAppIcon.draw(canvas);
                }
            }

            // Rounded full-bleed CENTER_CROP preview
            if (mShader != null && mBitmap != null && !mBitmap.isRecycled()) {
                mBmpPaint.setAlpha(mCrossfadeAlpha);
                canvas.drawRoundRect(mDst, mRadius, mRadius, mBmpPaint);
            }

            // Crisp hairline border so OLED dark apps pop cleanly off blurred wallpaper
            canvas.drawRoundRect(mDst, mRadius, mRadius, mBorderPaint);
        }
    }

    // -------------------------------------------------------------------------
    // Inner View: CardView (header + preview + close affordance)
    // -------------------------------------------------------------------------

    private final class CardView extends LinearLayout {
        final TaskItem item;
        final LinearLayout header;
        final ImageView iconView;
        final ImageView closeBtn;
        final CardPreviewView preview;

        CardView(Context ctx, final TaskItem item) {
            super(ctx);
            this.item = item;
            setOrientation(VERTICAL);
            setClipChildren(false);
            setClipToPadding(false);

            header = new LinearLayout(ctx);
            header.setOrientation(HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(2), 0, dp(2), dp(6));
            header.setClickable(true);
            header.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAppOptionsDialog(item, CardView.this);
                }
            });

            iconView = new ImageView(ctx);
            if (item.icon != null) iconView.setImageDrawable(item.icon);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(22), dp(22));
            iLp.rightMargin = dp(8);
            header.addView(iconView, iLp);

            TextView label = new TextView(ctx);
            label.setText(item.label);
            PixelFont.applyMedium(label);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(13.5f));
            label.setTextColor(0xFFF4EFF4);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            header.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            closeBtn = new ImageView(ctx);
            int closeRes = resId("mp_ic_close", "drawable");
            if (closeRes != 0) closeBtn.setImageResource(closeRes);
            closeBtn.setColorFilter(0xFFE6E0EC, PorterDuff.Mode.SRC_IN);
            closeBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            closeBtn.setPadding(dp(5), dp(5), dp(5), dp(5));
            StateListDrawable cSld = new StateListDrawable();
            GradientDrawable cPressed = new GradientDrawable();
            cPressed.setShape(GradientDrawable.OVAL);
            cPressed.setColor(0x664D465E);
            GradientDrawable cNormal = new GradientDrawable();
            cNormal.setShape(GradientDrawable.OVAL);
            cNormal.setColor(0x442B2933);
            cSld.addState(new int[] { android.R.attr.state_pressed }, cPressed);
            cSld.addState(new int[0], cNormal);
            closeBtn.setBackground(cSld);
            closeBtn.setClickable(true);
            closeBtn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    animateAndDismissCard(CardView.this);
                }
            });
            LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(dp(24), dp(24));
            clLp.leftMargin = dp(6);
            header.addView(closeBtn, clLp);

            addView(header, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));

            preview = new CardPreviewView(ctx, item);
            addView(preview, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
    }

    // -------------------------------------------------------------------------
    // Inner View: CarouselView (snap-paging + damped spring + swipe-up dismiss)
    // -------------------------------------------------------------------------

    private final class CarouselView extends ViewGroup implements Choreographer.FrameCallback {
        private final int mCardW;
        private final int mGap;
        private final int mStep;
        private final int mHeaderH;

        private float mScrollPos = 0f; // in card-index units (0 .. count-1)
        private float mSpringTarget = 0f;
        private float mSpringVel = 0f;
        private boolean mSpringRunning = false;
        private long mLastFrameNs = 0L;

        private static final int MODE_NONE = 0;
        private static final int MODE_HORIZ = 1;
        private static final int MODE_VERT = 2;

        private int mDragMode = MODE_NONE;
        private float mDownX = 0f;
        private float mDownY = 0f;
        private float mStartScrollPos = 0f;
        private CardView mActiveCard;
        private VelocityTracker mVel;
        private boolean mLongPressFired = false;

        private final Runnable mLongPressRunnable = new Runnable() {
            @Override
            public void run() {
                if (mDragMode == MODE_NONE && mActiveCard != null) {
                    mLongPressFired = true;
                    mActiveCard.animate().scaleX(1f).scaleY(1f).setDuration(80L).start();
                    showAppOptionsDialog(mActiveCard.item, mActiveCard);
                }
            }
        };

        CarouselView(Context ctx) {
            super(ctx);
            mCardW = dp(188);
            mGap = dp(14);
            mStep = mCardW + mGap;
            mHeaderH = dp(30);
            setClipChildren(false);
            setClipToPadding(false);
        }

        void resetToIndex(int idx) {
            stopSpring();
            int max = Math.max(0, getChildCount() - 1);
            mScrollPos = Math.max(0f, Math.min(max, idx));
            mSpringTarget = mScrollPos;
            requestLayout();
            applyCardTransforms();
        }

        void snapToIndexAfterRemoval(int idx) {
            int max = Math.max(0, getChildCount() - 1);
            float target = Math.max(0f, Math.min(max, idx));
            requestLayout();
            startSpring(target, 0f);
        }

        void stopSpring() {
            if (mSpringRunning) {
                Choreographer.getInstance().removeFrameCallback(this);
                mSpringRunning = false;
            }
        }

        private void startSpring(float target, float velCardsPerSec) {
            int max = Math.max(0, getChildCount() - 1);
            mSpringTarget = Math.max(0f, Math.min(max, target));
            mSpringVel = velCardsPerSec;
            if (readAnimScale() <= 0f) {
                stopSpring();
                mScrollPos = mSpringTarget;
                applyCardTransforms();
                return;
            }
            if (!mSpringRunning) {
                mSpringRunning = true;
                mLastFrameNs = 0L;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!mSpringRunning) return;
            float dt = mLastFrameNs == 0L ? 0.016f
                    : Math.min(0.05f, (frameTimeNanos - mLastFrameNs) / 1_000_000_000f);
            mLastFrameNs = frameTimeNanos;

            final float stiffness = 300f;
            final float damping = 26f;
            float disp = mScrollPos - mSpringTarget;
            float acc = -stiffness * disp - damping * mSpringVel;
            mSpringVel += acc * dt;
            mScrollPos += mSpringVel * dt;

            if (Math.abs(disp) < 0.002f && Math.abs(mSpringVel) < 0.02f) {
                mScrollPos = mSpringTarget;
                mSpringVel = 0f;
                mSpringRunning = false;
                applyCardTransforms();
                return;
            }
            applyCardTransforms();
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            int previewH = Math.min(dp(250), Math.max(dp(140), h - mHeaderH - dp(8)));
            int cardH = mHeaderH + previewH;
            int cwSpec = MeasureSpec.makeMeasureSpec(mCardW, MeasureSpec.EXACTLY);
            int chSpec = MeasureSpec.makeMeasureSpec(cardH, MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(cwSpec, chSpec);
            }
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            int h = b - t;
            int n = getChildCount();
            for (int i = 0; i < n; i++) {
                View child = getChildAt(i);
                int ch = child.getMeasuredHeight();
                int top = Math.max(0, (h - ch) / 2);
                int left = (w - mCardW) / 2;
                child.layout(left, top, left + mCardW, top + ch);
            }
            applyCardTransforms();
        }

        private void applyCardTransforms() {
            int n = getChildCount();
            for (int i = 0; i < n; i++) {
                View child = getChildAt(i);
                float rel = i - mScrollPos;
                child.setTranslationX(rel * mStep);
                float abs = Math.abs(rel);
                float t = abs >= 1f ? 1f : abs;
                float s = 1.0f - 0.08f * t;
                child.setScaleX(s);
                child.setScaleY(s);
                child.setAlpha(1.0f - 0.20f * t);
                if (child instanceof CardView) {
                    CardView card = (CardView) child;
                    card.header.setAlpha(Math.max(0f, 1f - abs * 1.4f));
                    card.closeBtn.setClickable(abs < 0.35f);
                }
            }
            mPageDots.setPosition(mScrollPos);
        }

        private CardView findCardAt(float x, float y) {
            int n = getChildCount();
            CardView best = null;
            float bestDist = Float.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                View c = getChildAt(i);
                if (!(c instanceof CardView)) continue;
                float tx = c.getTranslationX();
                float left = c.getLeft() + tx;
                float right = c.getRight() + tx;
                float top = c.getTop();
                float bottom = c.getBottom();
                if (x >= left && x <= right && y >= top && y <= bottom) {
                    float d = Math.abs((left + right) * 0.5f - x);
                    if (d < bestDist) {
                        bestDist = d;
                        best = (CardView) c;
                    }
                }
            }
            return best;
        }

        private boolean isInsideView(View v, float rawX, float rawY) {
            if (v == null || v.getVisibility() != View.VISIBLE) return false;
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            return rawX >= loc[0] && rawX <= loc[0] + v.getWidth()
                    && rawY >= loc[1] && rawY <= loc[1] + v.getHeight();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                CardView hit = findCardAt(ev.getX(), ev.getY());
                // Let header / close button handle their own taps directly
                if (hit != null && (isInsideView(hit.closeBtn, ev.getRawX(), ev.getRawY())
                        || isInsideView(hit.header, ev.getRawX(), ev.getRawY()))) {
                    return false;
                }
                return true;
            }
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (mVel == null) mVel = VelocityTracker.obtain();
            mVel.addMovement(ev);

            switch (act) {
                case MotionEvent.ACTION_DOWN: {
                    stopSpring();
                    mDownX = ev.getX();
                    mDownY = ev.getY();
                    mStartScrollPos = mScrollPos;
                    mDragMode = MODE_NONE;
                    mLongPressFired = false;
                    mActiveCard = findCardAt(mDownX, mDownY);
                    if (mActiveCard != null) {
                        mActiveCard.animate().scaleX(0.97f).scaleY(0.97f).setDuration(70L).start();
                        mUiHandler.postDelayed(mLongPressRunnable, ViewConfiguration.getLongPressTimeout());
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getX() - mDownX;
                    float dy = ev.getY() - mDownY;
                    if (mDragMode == MODE_NONE) {
                        if (Math.abs(dx) > mTouchSlop && Math.abs(dx) >= Math.abs(dy)) {
                            mDragMode = MODE_HORIZ;
                            mUiHandler.removeCallbacks(mLongPressRunnable);
                            if (mActiveCard != null) {
                                mActiveCard.animate().cancel();
                                applyCardTransforms();
                            }
                        } else if (Math.abs(dy) > mTouchSlop && Math.abs(dy) > Math.abs(dx)
                                && mActiveCard != null) {
                            mDragMode = MODE_VERT;
                            mUiHandler.removeCallbacks(mLongPressRunnable);
                            mActiveCard.animate().cancel();
                        }
                    }

                    if (mDragMode == MODE_HORIZ) {
                        int max = Math.max(0, getChildCount() - 1);
                        float raw = mStartScrollPos - dx / (float) mStep;
                        if (raw < 0f) raw = raw * 0.25f;
                        else if (raw > max) raw = max + (raw - max) * 0.25f;
                        mScrollPos = raw;
                        applyCardTransforms();
                    } else if (mDragMode == MODE_VERT && mActiveCard != null) {
                        float ty = dy < 0f ? dy : dy * 0.22f;
                        mActiveCard.setTranslationY(ty);
                        if (ty < 0f) {
                            float p = Math.min(1f, -ty / Math.max(1f, mActiveCard.getHeight() * 0.7f));
                            mActiveCard.setAlpha(1f - 0.70f * p);
                            float s = 1f - 0.08f * p;
                            mActiveCard.setScaleX(s);
                            mActiveCard.setScaleY(s);
                        } else {
                            mActiveCard.setAlpha(1f);
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    mUiHandler.removeCallbacks(mLongPressRunnable);
                    mVel.computeCurrentVelocity(1000);
                    float vx = mVel.getXVelocity();
                    float vy = mVel.getYVelocity();

                    if (mDragMode == MODE_HORIZ) {
                        int max = Math.max(0, getChildCount() - 1);
                        float flingThresh = dpf(350f);
                        int target;
                        if (Math.abs(vx) > flingThresh) {
                            target = vx < 0f ? (int) Math.floor(mScrollPos) + 1
                                    : (int) Math.ceil(mScrollPos) - 1;
                        } else {
                            target = Math.round(mScrollPos);
                        }
                        target = Math.max(0, Math.min(max, target));
                        startSpring(target, -vx / (float) mStep);
                    } else if (mDragMode == MODE_VERT && mActiveCard != null) {
                        float ty = mActiveCard.getTranslationY();
                        float dismissDist = mActiveCard.getHeight() * 0.28f;
                        float dismissVel = -dpf(600f);
                        if (act == MotionEvent.ACTION_UP && (-ty > dismissDist || vy < dismissVel)) {
                            animateAndDismissCard(mActiveCard);
                        } else {
                            mActiveCard.animate().cancel();
                            mActiveCard.animate()
                                    .translationY(0f)
                                    .alpha(1f)
                                    .scaleX(1f)
                                    .scaleY(1f)
                                    .setDuration(180L)
                                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                                    .start();
                        }
                    } else if (act == MotionEvent.ACTION_UP && !mLongPressFired) {
                        if (mActiveCard != null) {
                            mActiveCard.animate().cancel();
                            applyCardTransforms();
                            int cardIdx = mCardViews.indexOf(mActiveCard);
                            int centered = Math.round(mScrollPos);
                            if (cardIdx >= 0 && cardIdx != centered) {
                                startSpring(cardIdx, 0f);
                            } else {
                                launchTask(mActiveCard.item, mActiveCard.preview);
                            }
                        } else {
                            // Tapped empty space outside cards -> return Home
                            dismissAndGoHome();
                        }
                    } else if (mActiveCard != null) {
                        mActiveCard.animate().cancel();
                        applyCardTransforms();
                    }

                    mActiveCard = null;
                    mDragMode = MODE_NONE;
                    if (mVel != null) {
                        mVel.recycle();
                        mVel = null;
                    }
                    return true;
                }
            }
            return true;
        }
    }
}
