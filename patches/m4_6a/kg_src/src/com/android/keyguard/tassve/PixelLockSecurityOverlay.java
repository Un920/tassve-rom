package com.android.keyguard.tassve;

import android.animation.ValueAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.CycleInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.keyguard.KeyguardSecurityCallback;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Remastered Pixel Material 3 Two-Stage Lockscreen Security Bouncer (Pattern / PIN / Password).
 * Stage 1: Clean Pixel Lockscreen Cover (live wallpaper + Pixel Clock + Date + Owner + Battery + Swipe cue).
 * Stage 2: Translucent wallpaper-backed Bouncer with animated transitions, morphing M3 keypad,
 *          expressive popping PIN dots, optional PIN auto-confirm unlock, and glowing Pattern grid.
 * Pure API 19 Java, zero AndroidX, ARMv6-safe, 240x320 LDPI.
 */
public final class PixelLockSecurityOverlay {
    static final String KEY_PIN_AUTO_CONFIRM = "tassve_pin_auto_confirm";
    static final String KEY_PIN_LENGTH = "tassve_pin_length";

    private static final int TAG_ROOT = 0x7F0F0002;
    private static final int TAG_STAGE = 0x7F0F0001;

    private static final int FROST_PILL = 0xB82B2933;
    private static final int FROST_ACTION = 0xA824222D;
    private static final int FROST_CARD = 0xBA1D1B24;
    private static final int FROST_STROKE = 0x44FFFFFF;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFD5D0DE;
    private static final int HINT = 0xFF9A95A6;
    private static final int DOT_IDLE = 0xAAFFFFFF;
    private static final int DANGER = 0xFFFFB4AB;

    private static int drawableId(Context c, String name) {
        return c.getResources().getIdentifier(name, "drawable", c.getPackageName());
    }

    private static int mixRgb(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static int mixArgb(int a, int b, float w) {
        float i = 1f - w;
        return Color.argb(
                Math.round(Color.alpha(a) * i + Color.alpha(b) * w),
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static Object newLpu(Context c) {
        try {
            Class<?> cls = Class.forName("com.android.internal.widget.LockPatternUtils");
            Constructor<?> ct = cls.getConstructor(Context.class);
            return ct.newInstance(c);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean checkPassword(Context c, String pwd) {
        Object lpu = newLpu(c);
        if (lpu == null) return false;
        try {
            return Boolean.TRUE.equals(lpu.getClass().getMethod("checkPassword", String.class).invoke(lpu, pwd));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean checkPattern(Context c, List<Integer> cells) {
        Object lpu = newLpu(c);
        if (lpu == null) return false;
        try {
            Class<?> cellCls = Class.forName("com.android.internal.widget.LockPatternView$Cell");
            Method of = cellCls.getMethod("of", int.class, int.class);
            List<Object> pat = new ArrayList<Object>();
            for (int idx : cells) pat.add(of.invoke(null, idx / 3, idx % 3));
            return Boolean.TRUE.equals(lpu.getClass().getMethod("checkPattern", List.class).invoke(lpu, pat));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static KeyguardSecurityCallback resolveCallback(ViewGroup host, KeyguardSecurityCallback fallback) {
        if (host != null) {
            Class<?> cls = host.getClass();
            while (cls != null && cls != Object.class) {
                try {
                    Field f = cls.getDeclaredField("mCallback");
                    f.setAccessible(true);
                    Object v = f.get(host);
                    if (v instanceof KeyguardSecurityCallback) return (KeyguardSecurityCallback) v;
                    break;
                } catch (NoSuchFieldException ignored) {
                    cls = cls.getSuperclass();
                } catch (Throwable ignored) {
                    break;
                }
            }
        }
        return fallback;
    }

    private static void unlockSuccess(ViewGroup host, KeyguardSecurityCallback fallback) {
        KeyguardSecurityCallback cb = resolveCallback(host, fallback);
        if (cb != null) {
            try { cb.reportSuccessfulUnlockAttempt(); } catch (Throwable ignored) {}
            try { cb.dismiss(true); } catch (Throwable ignored) {}
        }
    }

    private static void notifyFailedAttempt(ViewGroup host, KeyguardSecurityCallback fallback) {
        KeyguardSecurityCallback cb = resolveCallback(host, fallback);
        if (cb != null) {
            try { cb.reportFailedUnlockAttempt(); } catch (Throwable ignored) {}
        }
    }

    private static void notifyUserActivity(ViewGroup host, KeyguardSecurityCallback fallback) {
        KeyguardSecurityCallback cb = resolveCallback(host, fallback);
        if (cb != null) {
            try { cb.userActivity(5000L); } catch (Throwable ignored) {}
        }
    }

    private static void hideIme(View v) {
        if (v == null) return;
        try {
            InputMethodManager imm = (InputMethodManager) v.getContext()
                    .getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    private static void showIme(final EditText et) {
        if (et == null) return;
        et.post(new Runnable() {
            @Override public void run() {
                et.requestFocus();
                try {
                    InputMethodManager imm = (InputMethodManager) et.getContext()
                            .getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void hideLegacy(ViewGroup host) {
        if (host == null) return;
        for (int i = 0; i < host.getChildCount(); i++) {
            View ch = host.getChildAt(i);
            if (!"mp_kg_sec".equals(ch.getTag())) {
                ch.setVisibility(View.GONE);
                ch.setAlpha(0f);
            }
        }
    }

    private static void hideHostSiblings(ViewGroup target, View root) {
        if (target == null) return;
        for (int i = 0; i < target.getChildCount(); i++) {
            View ch = target.getChildAt(i);
            if (ch != root) {
                ch.setVisibility(View.INVISIBLE);
                ch.setAlpha(0f);
            }
        }
    }

    private static View getOverlayRoot(ViewGroup host) {
        if (host == null) return null;
        Object tagged = host.getTag(TAG_ROOT);
        if (tagged instanceof View) return (View) tagged;
        return host.findViewWithTag("mp_kg_sec");
    }

    private static void mountFullscreen(final ViewGroup host, final View root) {
        hideLegacy(host);
        host.setTag(TAG_ROOT, root);
        root.setClickable(true);
        final Runnable doMount = new Runnable() {
            @Override public void run() {
                ViewGroup target = host;
                ViewParent p = host.getParent();
                while (p instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) p;
                    if ("KeyguardHostView".equals(vg.getClass().getSimpleName())) {
                        target = vg;
                        break;
                    }
                    p = vg.getParent();
                }
                View existing = target.findViewWithTag("mp_kg_sec");
                if (existing != null && existing != root) {
                    target.removeView(existing);
                }
                if (root.getParent() instanceof ViewGroup && root.getParent() != target) {
                    ((ViewGroup) root.getParent()).removeView(root);
                }
                if (root.getParent() == null) {
                    target.addView(root, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
                hideHostSiblings(target, root);
                hideLegacy(host);
                root.bringToFront();
            }
        };
        host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                host.post(doMount);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                host.post(new Runnable() {
                    @Override public void run() {
                        if (root.getParent() instanceof ViewGroup) {
                            ((ViewGroup) root.getParent()).removeView(root);
                        }
                    }
                });
            }
        });
        if (host.getWindowToken() != null || host.getParent() != null) {
            host.post(doMount);
        }
    }

    public static void resetOverlay(ViewGroup host) {
        View root = getOverlayRoot(host);
        if (root instanceof PixelSecureLockStage) {
            ((PixelSecureLockStage) root).resetToCover();
        }
    }

    public static void onResumePassword(final ViewGroup host) {
        // Always resume to Stage 1 Cover first with keyboard hidden; IME opens when Stage 2 opens.
        View root = getOverlayRoot(host);
        if (root instanceof PixelSecureLockStage) {
            PixelSecureLockStage stage = (PixelSecureLockStage) root;
            stage.resetToCover();
            hideIme(stage);
        }
    }

    private static void shake(final View v) {
        long dur = PixelLockOverlay.animMs(v.getContext(), 280L);
        if (dur <= 0L) return;
        v.animate().cancel();
        v.setTranslationX(0f);
        v.animate().translationX(8f).setDuration(dur).setInterpolator(new CycleInterpolator(3f))
                .withEndAction(new Runnable() {
                    @Override public void run() { v.setTranslationX(0f); }
                }).start();
    }

    private static GradientDrawable roundStroke(int col, float r, int strokeCol, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(col);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, strokeCol);
        return g;
    }

    // ==================== Unified Two-Stage Pixel Lockscreen ====================

    interface BouncerLogic {
        void onThemeOrReset(int accent, int accentOn);
        void onBouncerOpened();
        void onBouncerClosed();
    }

    private static final class PixelSecureLockStage extends FrameLayout {
        private final ViewGroup mHost;
        private final KeyguardSecurityCallback mCb;
        private final PixelLockOverlay mCover;
        private final View mScrim;
        private final LinearLayout mBouncerRoot;
        private final LinearLayout mHeaderRow;
        private final ImageView mHeaderLock;
        private final TextView mHeaderClock;
        private final FrameLayout mBody;

        private BouncerLogic mLogic;
        private int mAccent;
        private int mAccentOn;
        private float mProgress = 0f;
        private ValueAnimator mAnim;
        private boolean mUnlocking = false;
        private boolean mHeaderRegistered = false;
        private float mHeaderDownY = 0f;
        private boolean mHeaderDrag = false;
        private final int mTouchSlop;

        private final BroadcastReceiver mClockRx = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                updateHeaderClock();
            }
        };

        PixelSecureLockStage(Context ctx, final ViewGroup host, final KeyguardSecurityCallback cb) {
            super(ctx);
            mHost = host;
            mCb = cb;
            mTouchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            setTag("mp_kg_sec");
            setBackgroundColor(0);
            setFocusableInTouchMode(true);

            mAccent = PixelLockOverlay.readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
            mAccentOn = PixelLockOverlay.readColor(ctx, "tassve_accent_on_color", 0xFF381E72);

            // Stage 1: Shared Pixel Lockscreen Cover (transparent -> live wallpaper visible)
            mCover = PixelLockOverlay.createCover(ctx, new PixelLockOverlay.CoverCallback() {
                @Override public void onDragProgress(float progress) {
                    if (mUnlocking) return;
                    cancelAnim();
                    setProgress(progress);
                }
                @Override public void onSwipeOpen() {
                    if (mUnlocking) return;
                    animateTo(1f);
                }
                @Override public void onDragCancel() {
                    if (mUnlocking) return;
                    animateTo(0f);
                }
                @Override public void onUserActivity() {
                    notifyUserActivity(mHost, mCb);
                }
                @Override public void onThemeUpdated() {
                    reloadTheme();
                }
            });
            addView(mCover, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Stage 2A: Translucent gradient scrim (wallpaper remains softly visible!)
            mScrim = new View(ctx);
            mScrim.setBackground(makeScrimDrawable(mAccent));
            mScrim.setClickable(true);
            mScrim.setVisibility(View.GONE);
            addView(mScrim, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Stage 2B: Bouncer container (header clock + collapse + body)
            mBouncerRoot = new LinearLayout(ctx);
            mBouncerRoot.setOrientation(LinearLayout.VERTICAL);
            mBouncerRoot.setGravity(Gravity.CENTER_HORIZONTAL);
            mBouncerRoot.setVisibility(View.GONE);
            mBouncerRoot.setPadding(0, 20, 0, 8);

            mHeaderRow = new LinearLayout(ctx);
            mHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
            mHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
            mHeaderRow.setPadding(8, 0, 8, 0);

            ImageView backArrow = new ImageView(ctx);
            int arRes = drawableId(ctx, "mp_kg_arrow_down");
            if (arRes != 0) backArrow.setImageResource(arRes);
            backArrow.setColorFilter(0xFFE6E1EB, PorterDuff.Mode.SRC_IN);
            backArrow.setPadding(4, 4, 4, 4);
            backArrow.setClickable(true);
            backArrow.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    notifyUserActivity(mHost, mCb);
                    hideIme(PixelSecureLockStage.this);
                    animateTo(0f);
                }
            });
            mHeaderRow.addView(backArrow, new LinearLayout.LayoutParams(24, 24));

            LinearLayout centerChip = new LinearLayout(ctx);
            centerChip.setOrientation(LinearLayout.HORIZONTAL);
            centerChip.setGravity(Gravity.CENTER);
            mHeaderLock = new ImageView(ctx);
            int lRes = drawableId(ctx, "mp_kg_lock");
            if (lRes != 0) mHeaderLock.setImageResource(lRes);
            mHeaderLock.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
            centerChip.addView(mHeaderLock, new LinearLayout.LayoutParams(12, 12));

            mHeaderClock = new TextView(ctx);
            mHeaderClock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            mHeaderClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            mHeaderClock.setTextColor(0xDDF4EFF4);
            mHeaderClock.setPadding(4, 0, 0, 0);
            centerChip.addView(mHeaderClock);

            mHeaderRow.addView(centerChip, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            mHeaderRow.addView(new View(ctx), new LinearLayout.LayoutParams(24, 24));

            mHeaderRow.setOnTouchListener(new OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent ev) {
                    if (mUnlocking) return true;
                    int a = ev.getActionMasked();
                    if (a == MotionEvent.ACTION_DOWN) {
                        mHeaderDownY = ev.getRawY();
                        mHeaderDrag = false;
                        return false;
                    } else if (a == MotionEvent.ACTION_MOVE) {
                        float dy = ev.getRawY() - mHeaderDownY;
                        if (dy > mTouchSlop || mHeaderDrag) {
                            mHeaderDrag = true;
                            cancelAnim();
                            float p = 1f - clamp01(Math.max(0f, dy) / 115f);
                            setProgress(p);
                            return true;
                        }
                    } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && mHeaderDrag) {
                        float dy = ev.getRawY() - mHeaderDownY;
                        mHeaderDrag = false;
                        if (a == MotionEvent.ACTION_UP && dy > 34f) {
                            hideIme(PixelSecureLockStage.this);
                            animateTo(0f);
                        } else {
                            animateTo(1f);
                        }
                        return true;
                    }
                    return false;
                }
            });

            mBouncerRoot.addView(mHeaderRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 24));

            mBody = new FrameLayout(ctx);
            mBouncerRoot.addView(mBody, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            addView(mBouncerRoot, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            updateHeaderClock();
            setProgress(0f);
        }

        private GradientDrawable makeScrimDrawable(int accent) {
            int top = mixArgb(0x9E110F16, (accent & 0x00FFFFFF) | 0x9E000000, 0.10f);
            int bot = mixArgb(0xC2110F16, (accent & 0x00FFFFFF) | 0xC2000000, 0.10f);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { top, bot });
            return g;
        }

        void setBouncerContent(View v, BouncerLogic logic) {
            mLogic = logic;
            mBody.removeAllViews();
            mBody.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        int getAccent() { return mAccent; }
        int getAccentOn() { return mAccentOn; }

        void reloadTheme() {
            Context ctx = getContext();
            mAccent = PixelLockOverlay.readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
            mAccentOn = PixelLockOverlay.readColor(ctx, "tassve_accent_on_color", 0xFF381E72);
            PixelLockOverlay.reloadLockWallpaper(ctx);
            View root = getRootView();
            if (root != null) root.invalidate();
            mScrim.setBackground(makeScrimDrawable(mAccent));
            mHeaderLock.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
            if (mLogic != null) mLogic.onThemeOrReset(mAccent, mAccentOn);
        }

        void resetToCover() {
            cancelAnim();
            mUnlocking = false;
            setScaleX(1f);
            setScaleY(1f);
            setAlpha(1f);
            mCover.refreshLive();
            reloadTheme();
            updateHeaderClock();
            if (mLogic != null) mLogic.onBouncerClosed();
            setProgress(0f);
            hideIme(this);
            if (getParent() instanceof ViewGroup) hideHostSiblings((ViewGroup) getParent(), this);
            hideLegacy(mHost);
        }

        void performUnlock() {
            if (mUnlocking) return;
            mUnlocking = true;
            hideIme(this);
            long dur = PixelLockOverlay.animMs(getContext(), 130L);
            if (dur <= 0L) {
                unlockSuccess(mHost, mCb);
                return;
            }
            animate().scaleX(1.04f).scaleY(1.04f).alpha(0f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2f))
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            unlockSuccess(mHost, mCb);
                        }
                    }).start();
        }

        private void cancelAnim() {
            if (mAnim != null) {
                mAnim.cancel();
                mAnim = null;
            }
        }

        private void animateTo(final float target) {
            cancelAnim();
            long dur = PixelLockOverlay.animMs(getContext(), 230L);
            if (dur <= 0L || Math.abs(mProgress - target) < 0.01f) {
                setProgress(target);
                if (target >= 0.99f && mLogic != null) mLogic.onBouncerOpened();
                else if (target <= 0.01f && mLogic != null) mLogic.onBouncerClosed();
                return;
            }
            if (target >= 0.99f) requestFocus();
            ValueAnimator va = ValueAnimator.ofFloat(mProgress, target);
            va.setDuration(dur);
            va.setInterpolator(new DecelerateInterpolator(2.2f));
            va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator animation) {
                    setProgress((Float) animation.getAnimatedValue());
                }
            });
            va.addListener(new android.animation.AnimatorListenerAdapter() {
                boolean cancelled = false;
                @Override public void onAnimationCancel(android.animation.Animator animation) {
                    cancelled = true;
                }
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    if (cancelled) return;
                    if (target >= 0.99f && mLogic != null) mLogic.onBouncerOpened();
                    else if (target <= 0.01f && mLogic != null) mLogic.onBouncerClosed();
                }
            });
            mAnim = va;
            va.start();
        }

        private void setProgress(float p) {
            mProgress = clamp01(p);
            if (mProgress <= 0.001f) {
                mCover.setVisibility(View.VISIBLE);
                mCover.setTranslationY(0f);
                mCover.setAlpha(1f);
                mCover.setScaleX(1f);
                mCover.setScaleY(1f);
                mScrim.setVisibility(View.GONE);
                mBouncerRoot.setVisibility(View.GONE);
            } else {
                mCover.setVisibility(mProgress >= 0.99f ? View.GONE : View.VISIBLE);
                mCover.setTranslationY(-mProgress * 52f);
                mCover.setAlpha(clamp01(1f - mProgress * 1.25f));
                float cs = 1f - 0.04f * mProgress;
                mCover.setScaleX(cs);
                mCover.setScaleY(cs);

                mScrim.setVisibility(View.VISIBLE);
                mScrim.setAlpha(mProgress);

                mBouncerRoot.setVisibility(View.VISIBLE);
                mBouncerRoot.setTranslationY((1f - mProgress) * 44f);
                mBouncerRoot.setAlpha(clamp01((mProgress - 0.1f) / 0.9f));
                float bs = 0.96f + 0.04f * mProgress;
                mBouncerRoot.setScaleX(bs);
                mBouncerRoot.setScaleY(bs);
            }
        }

        private void updateHeaderClock() {
            boolean is24 = DateFormat.is24HourFormat(getContext());
            mHeaderClock.setText(new SimpleDateFormat(is24 ? "HH:mm" : "h:mm", Locale.US).format(new Date()));
        }

        @Override public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP
                    && mProgress > 0.2f && !mUnlocking) {
                hideIme(this);
                animateTo(0f);
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!mHeaderRegistered) {
                IntentFilter f = new IntentFilter();
                f.addAction(Intent.ACTION_TIME_TICK);
                f.addAction(Intent.ACTION_TIME_CHANGED);
                f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
                getContext().registerReceiver(mClockRx, f);
                mHeaderRegistered = true;
            }
            updateHeaderClock();
            if (getParent() instanceof ViewGroup) hideHostSiblings((ViewGroup) getParent(), this);
            hideLegacy(mHost);
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == View.VISIBLE) {
                if (getParent() instanceof ViewGroup) hideHostSiblings((ViewGroup) getParent(), this);
                hideLegacy(mHost);
            }
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (getParent() instanceof ViewGroup) hideHostSiblings((ViewGroup) getParent(), this);
            hideLegacy(mHost);
        }

        @Override protected void onDetachedFromWindow() {
            cancelAnim();
            if (mHeaderRegistered) {
                try { getContext().unregisterReceiver(mClockRx); } catch (Throwable ignored) {}
                mHeaderRegistered = false;
            }
            super.onDetachedFromWindow();
        }
    }

    // ==================== Animated M3 Expressive PIN Dots ====================

    private static final class AnimatedPinDotsView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final float[] mDotAnim = new float[12]; // 0 = empty, 0..1 = popping in
        private int mAccent;
        private int mCount = 0;
        private int mMinSlots = 4;
        private boolean mError = false;
        private long mLastTick = 0L;
        private boolean mAnimating = false;

        AnimatedPinDotsView(Context c, int accent) {
            super(c);
            mAccent = accent;
        }

        void setAccent(int accent) {
            mAccent = accent;
            invalidate();
        }

        void setMinSlots(int slots) {
            mMinSlots = Math.max(4, Math.min(12, slots));
            invalidate();
        }

        void setState(int count, boolean error) {
            int clamped = Math.max(0, Math.min(12, count));
            boolean instant = PixelLockOverlay.readAnimScale(getContext()) <= 0.01f;
            if (instant) {
                for (int i = 0; i < 12; i++) mDotAnim[i] = i < clamped ? 1f : 0f;
                mAnimating = false;
            } else {
                if (clamped > mCount) {
                    for (int i = mCount; i < clamped; i++) mDotAnim[i] = 0.01f;
                }
                mLastTick = android.os.SystemClock.uptimeMillis();
                mAnimating = true;
            }
            mCount = clamped;
            mError = error;
            invalidate();
        }

        private float overshootScale(float t) {
            if (t <= 0f) return 0f;
            if (t >= 1f) return 1f;
            float inv = 1f - t;
            return 1f - inv * inv * inv + (float) Math.sin(t * Math.PI) * 0.34f * inv;
        }

        @Override protected void onDraw(Canvas c) {
            boolean needMore = false;
            if (mAnimating) {
                long now = android.os.SystemClock.uptimeMillis();
                float dt = Math.min(50f, Math.max(1f, now - mLastTick));
                mLastTick = now;
                float scale = Math.max(0.25f, Math.min(2f, PixelLockOverlay.readAnimScale(getContext())));
                float inStep = dt / (180f * scale);
                float outStep = dt / (110f * scale);
                for (int i = 0; i < 12; i++) {
                    if (i < mCount) {
                        if (mDotAnim[i] < 1f) {
                            mDotAnim[i] = Math.min(1f, mDotAnim[i] + inStep);
                            if (mDotAnim[i] < 1f) needMore = true;
                        }
                    } else if (mDotAnim[i] > 0f) {
                        mDotAnim[i] = Math.max(0f, mDotAnim[i] - outStep);
                        if (mDotAnim[i] > 0f) needMore = true;
                    }
                }
                if (!needMore) mAnimating = false;
            }

            float w = getWidth();
            float cy = getHeight() * 0.5f;
            int total = Math.max(mMinSlots, mCount);
            float spacing = total <= 6 ? 15f : (total <= 8 ? 12.5f : 10f);
            float startX = w * 0.5f - (total - 1) * spacing * 0.5f;

            for (int i = 0; i < total; i++) {
                float cx = startX + i * spacing;
                float p = i < 12 ? mDotAnim[i] : 0f;
                if (p > 0.01f) {
                    float s = i < mCount ? overshootScale(p) : p;
                    float r = 4.3f * Math.max(0.1f, s);
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setColor(mError ? DANGER : mAccent);

                    // Expressive shape morph while popping in, settling into crisp circle
                    if (i < mCount && p < 0.85f) {
                        int kind = i % 4;
                        if (kind == 1) {
                            mRect.set(cx - r, cy - r, cx + r, cy + r);
                            c.drawRoundRect(mRect, r * (0.4f + 0.6f * p), r * (0.4f + 0.6f * p), mPaint);
                        } else if (kind == 2) {
                            c.save();
                            c.rotate(45f * (1f - p), cx, cy);
                            mRect.set(cx - r * 0.9f, cy - r * 0.9f, cx + r * 0.9f, cy + r * 0.9f);
                            c.drawRoundRect(mRect, r * 0.35f, r * 0.35f, mPaint);
                            c.restore();
                        } else if (kind == 3) {
                            mRect.set(cx - r * 1.15f, cy - r * 0.82f, cx + r * 1.15f, cy + r * 0.82f);
                            c.drawRoundRect(mRect, r * 0.82f, r * 0.82f, mPaint);
                        } else {
                            c.drawCircle(cx, cy, r, mPaint);
                        }
                    } else {
                        c.drawCircle(cx, cy, r, mPaint);
                    }
                } else {
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(1.4f);
                    mPaint.setColor(mError ? DANGER : DOT_IDLE);
                    c.drawCircle(cx, cy, 3.1f, mPaint);
                }
            }
            if (needMore) postInvalidateOnAnimation();
        }
    }

    // ==================== Morphing Circle -> Squircle PIN Key ====================

    private static final class AnimatedPinKey extends FrameLayout {
        private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private int mBaseCol;
        private int mPressCol;
        private float mPressFrac = 0f;
        private float mTargetFrac = 0f;
        private long mLastTick = 0L;
        private boolean mAnimating = false;

        AnimatedPinKey(Context ctx, int baseCol, int pressCol) {
            super(ctx);
            mBaseCol = baseCol;
            mPressCol = pressCol;
            setWillNotDraw(false);
            setClickable(true);
        }

        void setColors(int baseCol, int pressCol) {
            mBaseCol = baseCol;
            mPressCol = pressCol;
            invalidate();
        }

        private void setTarget(float target) {
            mTargetFrac = target;
            if (PixelLockOverlay.readAnimScale(getContext()) <= 0.01f) {
                mPressFrac = target;
                mAnimating = false;
                invalidate();
                return;
            }
            mLastTick = android.os.SystemClock.uptimeMillis();
            mAnimating = true;
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                setTarget(1f);
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                setTarget(0f);
            }
            return super.onTouchEvent(ev);
        }

        @Override protected void onDraw(Canvas c) {
            if (mAnimating) {
                long now = android.os.SystemClock.uptimeMillis();
                float dt = Math.min(50f, Math.max(1f, now - mLastTick));
                mLastTick = now;
                float scale = Math.max(0.25f, Math.min(2f, PixelLockOverlay.readAnimScale(getContext())));
                if (mPressFrac < mTargetFrac) {
                    mPressFrac = Math.min(mTargetFrac, mPressFrac + dt / (90f * scale));
                } else if (mPressFrac > mTargetFrac) {
                    mPressFrac = Math.max(mTargetFrac, mPressFrac - dt / (190f * scale));
                }
                if (Math.abs(mPressFrac - mTargetFrac) < 0.005f) {
                    mPressFrac = mTargetFrac;
                    mAnimating = false;
                } else {
                    postInvalidateOnAnimation();
                }
            }
            float w = getWidth(), h = getHeight();
            float s = 1f - 0.08f * mPressFrac;
            float dx = w * (1f - s) * 0.5f;
            float dy = h * (1f - s) * 0.5f;
            mRect.set(dx, dy, w - dx, h - dy);
            float maxR = Math.min(mRect.width(), mRect.height()) * 0.5f;
            float rad = maxR + (10f - maxR) * mPressFrac;
            mBgPaint.setColor(mixArgb(mBaseCol, mPressCol, mPressFrac));
            c.drawRoundRect(mRect, rad, rad, mBgPaint);
        }
    }

    // ==================== Animated Pattern Grid ====================

    private static final class AnimatedPatternView extends View {
        interface Cb {
            void onStart();
            void onDone(List<Integer> cells);
        }

        private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Integer> mSel = new ArrayList<Integer>();
        private final float[] mCx = new float[9], mCy = new float[9];
        private final float[] mPop = new float[9];
        private int mAccent;
        private boolean mShow;
        private final Cb mCb;
        private float mCurX, mCurY;
        private boolean mDrag = false;
        private boolean mError = false;
        private boolean mFadingOut = false;
        private float mFadeAlpha = 1f;
        private long mLastTick = 0L;
        private boolean mAnimating = false;

        AnimatedPatternView(Context c, int accent, boolean show, Cb cb) {
            super(c);
            mAccent = accent;
            mShow = show;
            mCb = cb;
            mLine.setStyle(Paint.Style.STROKE);
            mLine.setStrokeWidth(4.2f);
            mLine.setStrokeCap(Paint.Cap.ROUND);
            mLine.setStrokeJoin(Paint.Join.ROUND);
            mGlow.setStyle(Paint.Style.STROKE);
            mGlow.setStrokeWidth(9f);
            mGlow.setStrokeCap(Paint.Cap.ROUND);
            mGlow.setStrokeJoin(Paint.Join.ROUND);
            mRing.setStyle(Paint.Style.STROKE);
            mRing.setStrokeWidth(1.8f);
        }

        void setConfig(int accent, boolean show) {
            mAccent = accent;
            mShow = show;
            invalidate();
        }

        void clearAll() {
            mSel.clear();
            mDrag = false;
            mError = false;
            mFadingOut = false;
            mFadeAlpha = 1f;
            for (int i = 0; i < 9; i++) mPop[i] = 0f;
            mAnimating = false;
            invalidate();
        }

        void triggerError() {
            mError = true;
            mDrag = false;
            mFadeAlpha = 1f;
            mFadingOut = false;
            invalidate();
            postDelayed(new Runnable() {
                @Override public void run() {
                    if (PixelLockOverlay.readAnimScale(getContext()) <= 0.01f) {
                        clearAll();
                        return;
                    }
                    mFadingOut = true;
                    mLastTick = android.os.SystemClock.uptimeMillis();
                    mAnimating = true;
                    invalidate();
                }
            }, 380L);
        }

        private void popCell(int idx) {
            if (idx < 0 || idx >= 9) return;
            if (PixelLockOverlay.readAnimScale(getContext()) <= 0.01f) {
                mPop[idx] = 1f;
            } else {
                mPop[idx] = 0.01f;
                mLastTick = android.os.SystemClock.uptimeMillis();
                mAnimating = true;
            }
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            for (int i = 0; i < 9; i++) {
                mCx[i] = (i % 3 + 0.5f) * (w / 3f);
                mCy[i] = (i / 3 + 0.5f) * (h / 3f);
            }
        }

        @Override protected void onDraw(Canvas c) {
            boolean needMore = false;
            if (mAnimating) {
                long now = android.os.SystemClock.uptimeMillis();
                float dt = Math.min(50f, Math.max(1f, now - mLastTick));
                mLastTick = now;
                float scale = Math.max(0.25f, Math.min(2f, PixelLockOverlay.readAnimScale(getContext())));
                float popStep = dt / (190f * scale);
                for (int i = 0; i < 9; i++) {
                    if (mPop[i] > 0f && mPop[i] < 1f) {
                        mPop[i] = Math.min(1f, mPop[i] + popStep);
                        if (mPop[i] < 1f) needMore = true;
                    }
                }
                if (mFadingOut) {
                    mFadeAlpha = Math.max(0f, mFadeAlpha - dt / (180f * scale));
                    if (mFadeAlpha > 0f) {
                        needMore = true;
                    } else {
                        clearAll();
                        return;
                    }
                }
                if (!needMore) mAnimating = false;
            }

            int baseCol = mError ? DANGER : mAccent;
            int alphaByte = Math.round(255f * mFadeAlpha);
            boolean drawPath = (mShow || mError) && mSel.size() > 0;

            if (drawPath) {
                mGlow.setColor((baseCol & 0x00FFFFFF) | (Math.round(0x38 * mFadeAlpha) << 24));
                mLine.setColor((baseCol & 0x00FFFFFF) | (Math.round(0xD8 * mFadeAlpha) << 24));
                for (int i = 1; i < mSel.size(); i++) {
                    int a = mSel.get(i - 1), b = mSel.get(i);
                    c.drawLine(mCx[a], mCy[a], mCx[b], mCy[b], mGlow);
                    c.drawLine(mCx[a], mCy[a], mCx[b], mCy[b], mLine);
                }
                if (mDrag && !mError) {
                    int last = mSel.get(mSel.size() - 1);
                    c.drawLine(mCx[last], mCy[last], mCurX, mCurY, mGlow);
                    c.drawLine(mCx[last], mCy[last], mCurX, mCurY, mLine);
                }
            }

            for (int i = 0; i < 9; i++) {
                boolean hit = (mShow || mError) && mSel.contains(i);
                if (hit) {
                    float p = mPop[i] > 0f ? mPop[i] : 1f;
                    float ringR = 5f + 11f * p;
                    float dotR = 4.2f + (float) Math.sin(p * Math.PI) * 3.0f + 1.4f * p;
                    mHalo.setColor((baseCol & 0x00FFFFFF) | (Math.round(0x34 * mFadeAlpha) << 24));
                    c.drawCircle(mCx[i], mCy[i], ringR, mHalo);
                    mRing.setColor((baseCol & 0x00FFFFFF) | (alphaByte << 24));
                    c.drawCircle(mCx[i], mCy[i], ringR, mRing);
                    mDot.setColor((baseCol & 0x00FFFFFF) | (alphaByte << 24));
                    c.drawCircle(mCx[i], mCy[i], dotR, mDot);
                } else {
                    mHalo.setColor(0x55000000);
                    c.drawCircle(mCx[i], mCy[i], 6.4f, mHalo);
                    mDot.setColor(0xDDF4EFF4);
                    c.drawCircle(mCx[i], mCy[i], 4.2f, mDot);
                }
            }

            if (needMore) postInvalidateOnAnimation();
        }

        private int hit(float x, float y) {
            float t = Math.min(getWidth(), getHeight()) / 6f;
            float t2 = t * t;
            for (int i = 0; i < 9; i++) {
                float dx = x - mCx[i], dy = y - mCy[i];
                if (dx * dx + dy * dy <= t2) return i;
            }
            return -1;
        }

        private void addWithMidpoint(int idx) {
            if (!mSel.isEmpty()) {
                int prev = mSel.get(mSel.size() - 1);
                int r1 = prev / 3, c1 = prev % 3;
                int r2 = idx / 3, c2 = idx % 3;
                if (Math.abs(r1 - r2) != 1 && Math.abs(c1 - c2) != 1) {
                    int mid = ((r1 + r2) / 2) * 3 + ((c1 + c2) / 2);
                    if (!mSel.contains(mid)) {
                        mSel.add(mid);
                        popCell(mid);
                    }
                }
            }
            mSel.add(idx);
            popCell(idx);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            float x = ev.getX(), y = ev.getY();
            if (a == MotionEvent.ACTION_DOWN) {
                if (mError) clearAll();
                mSel.clear();
                mDrag = true;
                mCurX = x;
                mCurY = y;
                int id = hit(x, y);
                if (id >= 0) {
                    mSel.add(id);
                    popCell(id);
                }
                if (mCb != null) mCb.onStart();
                invalidate();
                return true;
            } else if (a == MotionEvent.ACTION_MOVE && mDrag) {
                mCurX = x;
                mCurY = y;
                int id = hit(x, y);
                if (id >= 0 && !mSel.contains(id)) addWithMidpoint(id);
                invalidate();
                return true;
            } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && mDrag) {
                mDrag = false;
                List<Integer> copy = new ArrayList<Integer>(mSel);
                invalidate();
                if (!copy.isEmpty() && mCb != null) mCb.onDone(copy);
                else clearAll();
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    // ==================== Attach PIN ====================

    public static void attachPin(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || getOverlayRoot(host) != null) return;
        final Context ctx = host.getContext();
        final PixelSecureLockStage stage = new PixelSecureLockStage(ctx, host, cb);
        final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        final StringBuilder entered = new StringBuilder();
        final boolean[] checking = new boolean[1];

        final int[] accentRef = { stage.getAccent() };
        final int[] accentOnRef = { stage.getAccentOn() };
        final boolean[] autoRef = new boolean[1];
        final int[] pinLenRef = new int[1];

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(8, 2, 8, 6);

        final TextView title = new TextView(ctx);
        title.setText("Enter PIN");
        title.setTypeface(med);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        title.setTextColor(INK);
        title.setGravity(Gravity.CENTER);
        body.addView(title);

        final FrameLayout dotsPill = new FrameLayout(ctx);
        dotsPill.setBackground(roundStroke(FROST_CARD, 13f, FROST_STROKE, 1));
        final AnimatedPinDotsView dots = new AnimatedPinDotsView(ctx, accentRef[0]);
        dotsPill.addView(dots, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(168, 26);
        dlp.topMargin = 5;
        dlp.bottomMargin = 6;
        body.addView(dotsPill, dlp);

        final AnimatedPinKey backKey = new AnimatedPinKey(ctx, FROST_ACTION, 0xCC454054);
        final ImageView backIv = new ImageView(ctx);
        int bsRes = drawableId(ctx, "mp_kg_backspace");
        if (bsRes != 0) backIv.setImageResource(bsRes);
        backIv.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        backKey.addView(backIv, new FrameLayout.LayoutParams(16, 16, Gravity.CENTER));

        final AnimatedPinKey okKey = new AnimatedPinKey(ctx, FROST_ACTION, 0xCC454054);
        final ImageView okIv = new ImageView(ctx);
        int ckRes = drawableId(ctx, "mp_kg_check");
        if (ckRes != 0) okIv.setImageResource(ckRes);
        okKey.addView(okIv, new FrameLayout.LayoutParams(16, 16, Gravity.CENTER));

        final List<AnimatedPinKey> digitKeys = new ArrayList<AnimatedPinKey>();

        final Runnable refreshUi = new Runnable() {
            @Override public void run() {
                int len = entered.length();
                dots.setMinSlots(autoRef[0] && pinLenRef[0] >= 4 ? pinLenRef[0] : 4);
                dots.setState(len, false);
                dotsPill.setBackground(roundStroke(FROST_CARD, 13f, FROST_STROKE, 1));
                backIv.setAlpha(len > 0 ? 1f : 0.4f);

                boolean hideOk = autoRef[0] && pinLenRef[0] >= 4;
                okKey.setVisibility(hideOk ? View.INVISIBLE : View.VISIBLE);
                boolean ready = len > 0;
                int acc = accentRef[0];
                int accOn = accentOnRef[0];
                okKey.setColors(ready ? acc : FROST_ACTION,
                        ready ? mixArgb(acc, 0xFFFFFFFF, 0.22f) : 0xCC454054);
                okIv.setColorFilter(ready ? accOn : HINT, PorterDuff.Mode.SRC_IN);

                int pressTint = mixArgb(FROST_PILL, (acc & 0x00FFFFFF) | 0xD8000000, 0.45f);
                for (AnimatedPinKey k : digitKeys) k.setColors(FROST_PILL, pressTint);
                backKey.setColors(FROST_ACTION, pressTint);
            }
        };

        final Runnable reloadAutoPrefs = new Runnable() {
            @Override public void run() {
                autoRef[0] = Settings.System.getInt(ctx.getContentResolver(), KEY_PIN_AUTO_CONFIRM, 0) != 0;
                pinLenRef[0] = Settings.System.getInt(ctx.getContentResolver(), KEY_PIN_LENGTH, 0);
            }
        };

        final Runnable showWrong = new Runnable() {
            @Override public void run() {
                notifyFailedAttempt(host, cb);
                title.setText("Wrong PIN");
                title.setTextColor(DANGER);
                dots.setState(entered.length(), true);
                dotsPill.setBackground(roundStroke(FROST_CARD, 13f, DANGER, 1));
                shake(dotsPill);
                entered.setLength(0);
                checking[0] = false;
                dotsPill.postDelayed(new Runnable() {
                    @Override public void run() {
                        dots.setState(0, false);
                        dotsPill.setBackground(roundStroke(FROST_CARD, 13f, FROST_STROKE, 1));
                        okKey.setColors(FROST_ACTION, 0xCC454054);
                        okIv.setColorFilter(HINT, PorterDuff.Mode.SRC_IN);
                        backIv.setAlpha(0.4f);
                    }
                }, 360L);
            }
        };

        final Runnable verifyPin = new Runnable() {
            @Override public void run() {
                if (entered.length() == 0) return;
                checking[0] = true;
                if (checkPassword(ctx, entered.toString())) {
                    stage.performUnlock();
                } else {
                    showWrong.run();
                }
            }
        };

        backKey.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                notifyUserActivity(host, cb);
                if (checking[0]) return;
                if (entered.length() > 0) entered.deleteCharAt(entered.length() - 1);
                title.setText("Enter PIN");
                title.setTextColor(INK);
                refreshUi.run();
            }
        });
        backKey.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                notifyUserActivity(host, cb);
                entered.setLength(0);
                checking[0] = false;
                title.setText("Enter PIN");
                title.setTextColor(INK);
                refreshUi.run();
                return true;
            }
        });
        okKey.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                notifyUserActivity(host, cb);
                if (!checking[0]) verifyPin.run();
            }
        });

        String[][] rows = {
                { "1", "2", "3" },
                { "4", "5", "6" },
                { "7", "8", "9" },
                { "", "0", "" }
        };
        LinearLayout pad = new LinearLayout(ctx);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setGravity(Gravity.CENTER_HORIZONTAL);
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(42, 42);
                lp.setMargins(7, 3, 7, 3);
                if (r == 3 && c == 0) {
                    row.addView(backKey, lp);
                } else if (r == 3 && c == 2) {
                    row.addView(okKey, lp);
                } else {
                    final String digit = rows[r][c];
                    AnimatedPinKey key = new AnimatedPinKey(ctx, FROST_PILL, accentRef[0]);
                    TextView tv = new TextView(ctx);
                    tv.setText(digit);
                    tv.setTypeface(med);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17.5f);
                    tv.setGravity(Gravity.CENTER);
                    tv.setTextColor(INK);
                    key.addView(tv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    key.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            notifyUserActivity(host, cb);
                            if (checking[0] || entered.length() >= 12) return;
                            entered.append(digit);
                            title.setText("Enter PIN");
                            title.setTextColor(INK);
                            refreshUi.run();

                            if (autoRef[0]) {
                                if (pinLenRef[0] >= 4 && entered.length() == pinLenRef[0]) {
                                    checking[0] = true;
                                    dotsPill.postDelayed(verifyPin, 90L);
                                } else if (pinLenRef[0] < 4 && entered.length() >= 4) {
                                    if (checkPassword(ctx, entered.toString())) {
                                        checking[0] = true;
                                        dotsPill.postDelayed(new Runnable() {
                                            @Override public void run() { stage.performUnlock(); }
                                        }, 80L);
                                    }
                                }
                            }
                        }
                    });
                    digitKeys.add(key);
                    row.addView(key, lp);
                }
            }
            pad.addView(row);
        }
        body.addView(pad);

        reloadAutoPrefs.run();
        refreshUi.run();

        stage.setBouncerContent(body, new BouncerLogic() {
            @Override public void onThemeOrReset(int accent, int accentOn) {
                accentRef[0] = accent;
                accentOnRef[0] = accentOn;
                dots.setAccent(accent);
                reloadAutoPrefs.run();
                entered.setLength(0);
                checking[0] = false;
                title.setText("Enter PIN");
                title.setTextColor(INK);
                refreshUi.run();
            }
            @Override public void onBouncerOpened() {}
            @Override public void onBouncerClosed() {}
        });
        mountFullscreen(host, stage);
    }

    // ==================== Attach Pattern ====================

    public static void attachPattern(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || getOverlayRoot(host) != null) return;
        final Context ctx = host.getContext();
        final PixelSecureLockStage stage = new PixelSecureLockStage(ctx, host, cb);
        final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(12, 4, 12, 16);

        final TextView title = new TextView(ctx);
        title.setText("Draw pattern");
        title.setTypeface(med);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        title.setTextColor(INK);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = 10;
        body.addView(title, tlp);

        boolean showPath = Settings.Secure.getInt(ctx.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;
        final AnimatedPatternView[] gridRef = new AnimatedPatternView[1];
        AnimatedPatternView grid = new AnimatedPatternView(ctx, stage.getAccent(), showPath,
                new AnimatedPatternView.Cb() {
                    @Override public void onStart() {
                        notifyUserActivity(host, cb);
                        title.setText("Draw pattern");
                        title.setTextColor(INK);
                    }
                    @Override public void onDone(List<Integer> cells) {
                        if (checkPattern(ctx, cells)) {
                            stage.performUnlock();
                        } else {
                            notifyFailedAttempt(host, cb);
                            title.setText("Wrong pattern");
                            title.setTextColor(DANGER);
                            shake(gridRef[0]);
                            gridRef[0].triggerError();
                        }
                    }
                });
        gridRef[0] = grid;
        body.addView(grid, new LinearLayout.LayoutParams(188, 188));

        stage.setBouncerContent(body, new BouncerLogic() {
            @Override public void onThemeOrReset(int accent, int accentOn) {
                boolean vis = Settings.Secure.getInt(ctx.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;
                gridRef[0].setConfig(accent, vis);
                gridRef[0].clearAll();
                title.setText("Draw pattern");
                title.setTextColor(INK);
            }
            @Override public void onBouncerOpened() {}
            @Override public void onBouncerClosed() {
                gridRef[0].clearAll();
            }
        });
        mountFullscreen(host, stage);
    }

    // ==================== Attach Password ====================

    public static void attachPassword(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || getOverlayRoot(host) != null) return;
        final Context ctx = host.getContext();
        final PixelSecureLockStage stage = new PixelSecureLockStage(ctx, host, cb);
        final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        final Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);
        final boolean[] visible = new boolean[1];
        final int[] accentRef = { stage.getAccent() };
        final int[] accentOnRef = { stage.getAccentOn() };

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(16, 4, 16, 8);

        final TextView title = new TextView(ctx);
        title.setText("Enter password");
        title.setTypeface(med);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f);
        title.setTextColor(INK);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = 8;
        body.addView(title, tlp);

        final LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(12, 0, 6, 0);
        pill.setBackground(roundStroke(0xC42B2933, 18f, accentRef[0], 2));

        final EditText et = new EditText(ctx);
        et.setTag("mp_kg_pwd_et");
        et.setSingleLine(true);
        et.setBackground(null);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setTypeface(norm);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        et.setTextColor(INK);
        et.setHintTextColor(HINT);
        et.setHint("Password");
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        pill.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final ImageView eye = new ImageView(ctx);
        final int visRes = drawableId(ctx, "mp_kg_visibility");
        final int visOffRes = drawableId(ctx, "mp_kg_visibility_off");
        if (visOffRes != 0) eye.setImageResource(visOffRes);
        eye.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        eye.setPadding(6, 6, 6, 6);
        eye.setClickable(true);
        eye.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                notifyUserActivity(host, cb);
                int sel = et.getSelectionEnd();
                visible[0] = !visible[0];
                et.setInputType(visible[0]
                        ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                        : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
                et.setTypeface(norm);
                if (sel >= 0 && sel <= et.getText().length()) et.setSelection(sel);
                int r = visible[0] ? visRes : visOffRes;
                if (r != 0) eye.setImageResource(r);
                eye.setColorFilter(visible[0] ? accentRef[0] : INK2, PorterDuff.Mode.SRC_IN);
                eye.setScaleX(0.8f);
                eye.setScaleY(0.8f);
                eye.animate().scaleX(1f).scaleY(1f).setDuration(PixelLockOverlay.animMs(ctx, 130L)).start();
            }
        });
        pill.addView(eye, new LinearLayout.LayoutParams(28, 28));
        body.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36));

        final TextView unlock = new TextView(ctx);
        unlock.setText("Unlock");
        unlock.setTypeface(med);
        unlock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        unlock.setGravity(Gravity.CENTER);
        unlock.setClickable(true);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 34);
        ulp.topMargin = 10;
        body.addView(unlock, ulp);

        final Runnable updateUnlockBtn = new Runnable() {
            @Override public void run() {
                boolean ready = et.getText() != null && et.getText().length() > 0;
                unlock.setBackground(roundStroke(ready ? accentRef[0] : FROST_ACTION, 17f, 0, 0));
                unlock.setTextColor(ready ? accentOnRef[0] : HINT);
            }
        };

        final Runnable submit = new Runnable() {
            @Override public void run() {
                notifyUserActivity(host, cb);
                String p = et.getText() != null ? et.getText().toString() : "";
                if (p.length() == 0) return;
                if (checkPassword(ctx, p)) {
                    stage.performUnlock();
                } else {
                    notifyFailedAttempt(host, cb);
                    title.setText("Wrong password");
                    title.setTextColor(DANGER);
                    pill.setBackground(roundStroke(0xC42B2933, 18f, DANGER, 2));
                    shake(pill);
                    et.setText("");
                    updateUnlockBtn.run();
                }
            }
        };

        unlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.setScaleX(0.95f);
                v.setScaleY(0.95f);
                v.animate().scaleX(1f).scaleY(1f).setDuration(PixelLockOverlay.animMs(ctx, 130L)).start();
                submit.run();
            }
        });
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                submit.run();
                return true;
            }
        });
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                updateUnlockBtn.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        updateUnlockBtn.run();

        stage.setBouncerContent(body, new BouncerLogic() {
            @Override public void onThemeOrReset(int accent, int accentOn) {
                accentRef[0] = accent;
                accentOnRef[0] = accentOn;
                title.setText("Enter password");
                title.setTextColor(INK);
                pill.setBackground(roundStroke(0xC42B2933, 18f, accent, 2));
                eye.setColorFilter(visible[0] ? accent : INK2, PorterDuff.Mode.SRC_IN);
                et.setText("");
                updateUnlockBtn.run();
            }
            @Override public void onBouncerOpened() {
                showIme(et);
            }
            @Override public void onBouncerClosed() {
                hideIme(et);
                et.clearFocus();
            }
        });
        mountFullscreen(host, stage);
    }
}
