package com.android.internal.policy.impl.tassve;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.WindowManagerPolicy;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.android.internal.policy.impl.PixelPowerBridge;
import java.lang.reflect.Method;

/**
 * Authentic full-screen Google Pixel Material 3 Power Menu replacing KitKat's GlobalActions dialog.
 * - Full-screen dimmed backdrop (#D808080C) with M3 Emphasized scale+fade entrance/exit.
 * - Centered 2x2 grid of 22dp rounded cards: Emergency (tonal red #5C1A1B / #FFB4AB), Lock,
 *   Power off, Restart (long-press Restart -> Reboot to Recovery).
 * - Inline M3 confirmation cards (zero Holo dialogs).
 * - Live reactive to com.tassve.ACTION_THEME_CHANGED & Settings.Global.ANIMATOR_DURATION_SCALE.
 */
public final class PixelPowerMenu {
    private static final String ACTION_THEME_CHANGED = "com.tassve.ACTION_THEME_CHANGED";
    private static final int BACKDROP_COLOR = 0xD808080C;
    private static final int SURFACE_CARD = 0xFF1D1B24;
    private static final int SURFACE_PILL = 0xFF2B2933;
    private static final int OUTLINE_COLOR = 0xFF3A3746;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int EMERGENCY_BG = 0xFF5C1A1B;
    private static final int EMERGENCY_INK = 0xFFFFB4AB;
    private static final int TYPE_KEYGUARD_DIALOG = 0x7d9;

    private static PixelPowerMenu sInstance;

    private final Context mCtx;
    private final Handler mHandler;
    private final float mDensity;
    private WindowManagerPolicy.WindowManagerFuncs mFuncs;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private boolean mShowing = false;
    private boolean mDismissing = false;
    private boolean mReceiverRegistered = false;

    private Dialog mDialog;
    private View mBackdrop;
    private FrameLayout mCenterHost;
    private LinearLayout mGridView;
    private LinearLayout mConfirmView;
    private ValueAnimator mAnim;

    private PowerCardView mEmergencyCard;
    private PowerCardView mLockCard;
    private PowerCardView mPowerOffCard;
    private PowerCardView mRestartCard;

    private ImageView mConfirmIcon;
    private TextView mConfirmTitle;
    private TextView mConfirmSub;
    private TextView mConfirmCancel;
    private TextView mConfirmAction;
    private Runnable mPendingConfirm;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String act = intent != null ? intent.getAction() : "";
            if (ACTION_THEME_CHANGED.equals(act)) {
                mHandler.post(new Runnable() {
                    @Override public void run() { reloadTheme(); }
                });
            } else if (Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(act)
                    || Intent.ACTION_SCREEN_OFF.equals(act)) {
                mHandler.post(new Runnable() {
                    @Override public void run() { dismiss(false); }
                });
            }
        }
    };

    private PixelPowerMenu(Context ctx) {
        Context app = ctx.getApplicationContext();
        mCtx = app != null ? app : ctx;
        mHandler = new Handler(Looper.getMainLooper());
        float d = mCtx.getResources().getDisplayMetrics().density;
        mDensity = d > 0f ? d : 0.75f;
        mAccent = PixelPowerMotion.readAccent(mCtx);
        mAccentOn = PixelPowerMotion.readAccentOn(mCtx);
        registerReceivers();
    }

    private void registerReceivers() {
        if (mReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(ACTION_THEME_CHANGED);
            f.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            mCtx.registerReceiver(mReceiver, f);
            mReceiverRegistered = true;
        } catch (Throwable ignored) {}
    }

    public static void show(final Context ctx, final WindowManagerPolicy.WindowManagerFuncs funcs,
            final boolean keyguardShowing, final boolean deviceProvisioned) {
        if (ctx == null) return;
        if (sInstance == null) {
            sInstance = new PixelPowerMenu(ctx);
        }
        final PixelPowerMenu menu = sInstance;
        menu.mFuncs = funcs;
        menu.mHandler.post(new Runnable() {
            @Override
            public void run() {
                menu.handleShow();
            }
        });
    }

    private int dp(float v) {
        return Math.max(1, Math.round(v * mDensity));
    }

    private float dpf(float v) {
        return v * mDensity;
    }

    private GradientDrawable roundBg(int fill, int stroke, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radiusPx);
        if (stroke != 0) gd.setStroke(1, stroke);
        return gd;
    }

    private void reloadTheme() {
        mAccent = PixelPowerMotion.readAccent(mCtx);
        mAccentOn = PixelPowerMotion.readAccentOn(mCtx);
        if (mLockCard != null) {
            mLockCard.setStyle(SURFACE_CARD, OUTLINE_COLOR,
                    PixelPowerMotion.withAlpha(mAccent, 0x2E), mAccent, INK_PRIMARY);
        }
        if (mPowerOffCard != null) {
            mPowerOffCard.setStyle(SURFACE_CARD, OUTLINE_COLOR,
                    PixelPowerMotion.withAlpha(mAccent, 0x2E), mAccent, INK_PRIMARY);
        }
        if (mRestartCard != null) {
            mRestartCard.setStyle(SURFACE_CARD, OUTLINE_COLOR,
                    PixelPowerMotion.withAlpha(mAccent, 0x2E), mAccent, INK_PRIMARY);
        }
        if (mConfirmAction != null) {
            mConfirmAction.setBackground(roundBg(mAccent, 0, dp(20)));
            mConfirmAction.setTextColor(mAccentOn);
        }
        if (mConfirmIcon != null) {
            mConfirmIcon.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
        }
    }

    private void ensureDialog() {
        if (mDialog != null) return;

        mDialog = new Dialog(mCtx) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    if (mConfirmView != null && mConfirmView.getVisibility() == View.VISIBLE) {
                        hideConfirmCard();
                    } else {
                        PixelPowerMenu.this.dismiss(true);
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        mDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        mDialog.setTitle("GlobalActions");

        FrameLayout root = new FrameLayout(mCtx);
        mBackdrop = new View(mCtx);
        mBackdrop.setBackgroundColor(BACKDROP_COLOR);
        mBackdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mConfirmView != null && mConfirmView.getVisibility() == View.VISIBLE) {
                    hideConfirmCard();
                } else {
                    dismiss(true);
                }
            }
        });
        root.addView(mBackdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mCenterHost = new FrameLayout(mCtx);
        mCenterHost.setClipChildren(false);
        FrameLayout.LayoutParams hostLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(mCenterHost, hostLp);

        // 2x2 grid sized cleanly for 240x320 (212px wide: two 101px cards + 10px gap)
        int cardW = 101;
        int cardH = 92;
        int gap = 10;

        mGridView = new LinearLayout(mCtx);
        mGridView.setOrientation(LinearLayout.VERTICAL);
        mGridView.setGravity(Gravity.CENTER);

        LinearLayout row1 = new LinearLayout(mCtx);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        mEmergencyCard = new PowerCardView(mCtx, "emergency", "Emergency");
        mEmergencyCard.setStyle(EMERGENCY_BG, 0,
                PixelPowerMotion.withAlpha(EMERGENCY_INK, 0x26), EMERGENCY_INK, EMERGENCY_INK);
        mEmergencyCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(false);
                launchEmergencyDialer();
            }
        });
        LinearLayout.LayoutParams r1l = new LinearLayout.LayoutParams(cardW, cardH);
        r1l.rightMargin = gap;
        row1.addView(mEmergencyCard, r1l);

        mLockCard = new PowerCardView(mCtx, "lock", "Lock");
        mLockCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(false);
                PixelPowerBridge.lockScreen(mCtx);
            }
        });
        row1.addView(mLockCard, new LinearLayout.LayoutParams(cardW, cardH));

        LinearLayout.LayoutParams row1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row1Lp.bottomMargin = gap;
        mGridView.addView(row1, row1Lp);

        LinearLayout row2 = new LinearLayout(mCtx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        mPowerOffCard = new PowerCardView(mCtx, "power", "Power off");
        mPowerOffCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showConfirmCard("power", "Power off?", "Shut down device", "Power off", new Runnable() {
                    @Override
                    public void run() {
                        dismiss(false);
                        triggerShutdown();
                    }
                });
            }
        });
        LinearLayout.LayoutParams r2l = new LinearLayout.LayoutParams(cardW, cardH);
        r2l.rightMargin = gap;
        row2.addView(mPowerOffCard, r2l);

        mRestartCard = new PowerCardView(mCtx, "restart_alt", "Restart");
        mRestartCard.setLongClickable(true);
        mRestartCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showConfirmCard("restart_alt", "Restart?", "Restart device", "Restart", new Runnable() {
                    @Override
                    public void run() {
                        dismiss(false);
                        triggerReboot(null);
                    }
                });
            }
        });
        mRestartCard.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                try { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); } catch (Throwable ignored) {}
                showConfirmCard("recovery", "Reboot to Recovery?", "Restart into recovery mode", "Recovery", new Runnable() {
                    @Override
                    public void run() {
                        dismiss(false);
                        triggerReboot("recovery");
                    }
                });
                return true;
            }
        });
        row2.addView(mRestartCard, new LinearLayout.LayoutParams(cardW, cardH));
        mGridView.addView(row2, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mCenterHost.addView(mGridView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Inline M3 confirmation card (replaces Holo shutdown confirm dialog)
        mConfirmView = new LinearLayout(mCtx);
        mConfirmView.setOrientation(LinearLayout.VERTICAL);
        mConfirmView.setGravity(Gravity.CENTER_HORIZONTAL);
        mConfirmView.setBackground(roundBg(SURFACE_CARD, OUTLINE_COLOR, dp(24)));
        mConfirmView.setPadding(16, 16, 16, 14);
        mConfirmView.setVisibility(View.GONE);
        mConfirmView.setClickable(true);

        mConfirmIcon = new ImageView(mCtx);
        mConfirmIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mConfirmView.addView(mConfirmIcon, new LinearLayout.LayoutParams(28, 28));

        mConfirmTitle = new TextView(mCtx);
        mConfirmTitle.setTextColor(INK_PRIMARY);
        mConfirmTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        mConfirmTitle.setGravity(Gravity.CENTER);
        PixelPowerMotion.applyBold(mConfirmTitle);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = 8;
        mConfirmView.addView(mConfirmTitle, tLp);

        mConfirmSub = new TextView(mCtx);
        mConfirmSub.setTextColor(INK_SECONDARY);
        mConfirmSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mConfirmSub.setGravity(Gravity.CENTER);
        PixelPowerMotion.applyRegular(mConfirmSub);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = 4;
        sLp.bottomMargin = 14;
        mConfirmView.addView(mConfirmSub, sLp);

        LinearLayout btnRow = new LinearLayout(mCtx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        mConfirmCancel = new TextView(mCtx);
        mConfirmCancel.setText("Cancel");
        mConfirmCancel.setTextColor(INK_PRIMARY);
        mConfirmCancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mConfirmCancel.setGravity(Gravity.CENTER);
        mConfirmCancel.setBackground(roundBg(SURFACE_PILL, OUTLINE_COLOR, 16));
        PixelPowerMotion.applyMedium(mConfirmCancel);
        mConfirmCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideConfirmCard(); }
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, 30, 1f);
        cLp.rightMargin = 8;
        btnRow.addView(mConfirmCancel, cLp);

        mConfirmAction = new TextView(mCtx);
        mConfirmAction.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mConfirmAction.setGravity(Gravity.CENTER);
        PixelPowerMotion.applyBold(mConfirmAction);
        mConfirmAction.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Runnable r = mPendingConfirm;
                mPendingConfirm = null;
                if (r != null) r.run();
            }
        });
        btnRow.addView(mConfirmAction, new LinearLayout.LayoutParams(0, 30, 1f));
        mConfirmView.addView(btnRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mCenterHost.addView(mConfirmView, new FrameLayout.LayoutParams(
                212, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        mDialog.setContentView(root);
        mDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                mShowing = false;
                mDismissing = false;
                mPendingConfirm = null;
                if (mGridView != null) {
                    mGridView.setVisibility(View.VISIBLE);
                    mGridView.setAlpha(1f);
                    mGridView.setScaleX(1f);
                    mGridView.setScaleY(1f);
                }
                if (mConfirmView != null) mConfirmView.setVisibility(View.GONE);
            }
        });

        Window w = mDialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setWindowAnimations(0);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.type = TYPE_KEYGUARD_DIALOG;
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            lp.dimAmount = 0f;
            lp.setTitle("GlobalActions");
            w.setAttributes(lp);
        }
    }

    private void handleShow() {
        ensureDialog();
        reloadTheme();
        mGridView.setVisibility(View.VISIBLE);
        mGridView.setAlpha(1f);
        mConfirmView.setVisibility(View.GONE);
        mPendingConfirm = null;

        if (mAnim != null) {
            mAnim.cancel();
            mAnim = null;
        }
        mDismissing = false;
        mShowing = true;

        final long dur = PixelPowerMotion.scaledMs(mCtx, 320L);
        if (dur <= 0L) {
            mBackdrop.setAlpha(1f);
            mCenterHost.setAlpha(1f);
            mCenterHost.setScaleX(1f);
            mCenterHost.setScaleY(1f);
            mCenterHost.setTranslationY(0f);
            if (!mDialog.isShowing()) mDialog.show();
            return;
        }
        mBackdrop.setAlpha(0f);
        mCenterHost.setAlpha(0f);
        mCenterHost.setScaleX(0.86f);
        mCenterHost.setScaleY(0.86f);
        mCenterHost.setTranslationY(dpf(16f));
        if (!mDialog.isShowing()) mDialog.show();
        mCenterHost.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver cur = mCenterHost.getViewTreeObserver();
                if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                int w = mCenterHost.getWidth(), h = mCenterHost.getHeight();
                if (w > 0 && h > 0) {
                    mCenterHost.setPivotX(w / 2f);
                    mCenterHost.setPivotY(h / 2f);
                }
                Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long frameTimeNanos) {
                        if (mDismissing || mDialog == null || !mDialog.isShowing()) return;
                        if (mAnim != null) mAnim.cancel();
                        mAnim = ValueAnimator.ofFloat(0f, 1f);
                        mAnim.setDuration(dur);
                        mAnim.setInterpolator(PixelPowerMotion.emphasizedDecel());
                        mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                            @Override
                            public void onAnimationUpdate(ValueAnimator a) {
                                float f = ((Float) a.getAnimatedValue()).floatValue();
                                mBackdrop.setAlpha(f);
                                mCenterHost.setAlpha(f);
                                float sc = 0.86f + 0.14f * f;
                                mCenterHost.setScaleX(sc);
                                mCenterHost.setScaleY(sc);
                                mCenterHost.setTranslationY(dpf(16f) * (1f - f));
                            }
                        });
                        mAnim.start();
                    }
                });
                return true;
            }
        });
    }

    private void dismiss(boolean animate) {
        if (mDialog == null || !mDialog.isShowing()) return;
        if (mAnim != null) {
            mAnim.cancel();
            mAnim = null;
        }
        if (!animate) {
            mDismissing = false;
            try { mDialog.dismiss(); } catch (Throwable ignored) {}
            return;
        }
        long dur = PixelPowerMotion.scaledMs(mCtx, 220L);
        if (dur <= 0L) {
            mDismissing = false;
            try { mDialog.dismiss(); } catch (Throwable ignored) {}
            return;
        }
        mDismissing = true;
        int hw = mCenterHost.getWidth(), hh = mCenterHost.getHeight();
        if (hw > 0 && hh > 0) {
            mCenterHost.setPivotX(hw / 2f);
            mCenterHost.setPivotY(hh / 2f);
        }
        mAnim = ValueAnimator.ofFloat(0f, 1f);
        mAnim.setDuration(dur);
        mAnim.setInterpolator(PixelPowerMotion.emphasizedAccel());
        mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float f = ((Float) a.getAnimatedValue()).floatValue();
                mBackdrop.setAlpha(1f - f);
                mCenterHost.setAlpha(1f - f);
                float sc = 1f - 0.12f * f;
                mCenterHost.setScaleX(sc);
                mCenterHost.setScaleY(sc);
                mCenterHost.setTranslationY(dpf(12f) * f);
            }
        });
        mAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mDismissing) {
                    mDismissing = false;
                    try {
                        if (mDialog != null && mDialog.isShowing()) mDialog.dismiss();
                    } catch (Throwable ignored) {}
                }
            }
        });
        mAnim.start();
    }

    private void showConfirmCard(String iconKey, String title, String sub, String actionLabel, Runnable onConfirm) {
        mPendingConfirm = onConfirm;
        Bitmap bm = PixelPowerIcons.get(iconKey);
        if (bm != null) mConfirmIcon.setImageBitmap(bm);
        mConfirmIcon.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
        mConfirmTitle.setText(title);
        mConfirmSub.setText(sub);
        mConfirmAction.setText(actionLabel);
        mConfirmAction.setBackground(roundBg(mAccent, 0, 16));
        mConfirmAction.setTextColor(mAccentOn);

        mGridView.setVisibility(View.GONE);
        mConfirmView.setVisibility(View.VISIBLE);
        animateCardReveal(mConfirmView, 240L);
    }

    private void hideConfirmCard() {
        mPendingConfirm = null;
        mConfirmView.setVisibility(View.GONE);
        mGridView.setVisibility(View.VISIBLE);
        animateCardReveal(mGridView, 240L);
    }

    private void animateCardReveal(final View target, long baseMs) {
        final long dur = PixelPowerMotion.scaledMs(mCtx, baseMs);
        if (dur <= 0L) {
            target.setAlpha(1f);
            target.setScaleX(1f);
            target.setScaleY(1f);
            return;
        }
        target.setAlpha(0f);
        target.setScaleX(0.90f);
        target.setScaleY(0.90f);
        target.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver cur = target.getViewTreeObserver();
                if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                int w = target.getWidth(), h = target.getHeight();
                if (w > 0 && h > 0) {
                    target.setPivotX(w / 2f);
                    target.setPivotY(h / 2f);
                }
                Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long frameTimeNanos) {
                        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
                        va.setDuration(dur);
                        va.setInterpolator(PixelPowerMotion.emphasizedDecel());
                        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                            @Override
                            public void onAnimationUpdate(ValueAnimator a) {
                                float f = ((Float) a.getAnimatedValue()).floatValue();
                                target.setAlpha(f);
                                float sc = 0.90f + 0.10f * f;
                                target.setScaleX(sc);
                                target.setScaleY(sc);
                            }
                        });
                        va.start();
                    }
                });
                return true;
            }
        });
    }

    private void launchEmergencyDialer() {
        try {
            Intent i = new Intent("com.android.phone.EmergencyDialer.DIAL");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
            mCtx.startActivity(i);
            return;
        } catch (Throwable ignored) {}
        try {
            Intent d = new Intent(Intent.ACTION_DIAL);
            d.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mCtx.startActivity(d);
        } catch (Throwable ignored) {}
    }

    private void triggerShutdown() {
        try {
            if (mFuncs != null) {
                mFuncs.shutdown(false);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            Class<?> st = Class.forName("com.android.server.power.ShutdownThread");
            Method m = st.getMethod("shutdown", Context.class, boolean.class);
            m.invoke(null, mCtx, Boolean.FALSE);
        } catch (Throwable ignored) {}
    }

    private void triggerReboot(String reason) {
        try {
            Class<?> st = Class.forName("com.android.server.power.ShutdownThread");
            Method m = st.getMethod("reboot", Context.class, String.class, boolean.class);
            m.invoke(null, mCtx, reason, Boolean.FALSE);
            return;
        } catch (Throwable ignored) {}
        try {
            PowerManager pm = (PowerManager) mCtx.getSystemService(Context.POWER_SERVICE);
            if (pm != null) pm.reboot(reason);
        } catch (Throwable ignored) {}
    }

    /** Pure-Canvas 22dp rounded M3 action card with circular icon badge & animated press inset. */
    private final class PowerCardView extends View {
        private final Paint mCardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mBadgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mCardRect = new RectF();
        private final RectF mIconRect = new RectF();

        private final Bitmap mBmp;
        private final String mLabel;
        private int mBgColor = SURFACE_CARD;
        private int mStrokeColor = OUTLINE_COLOR;
        private int mBadgeColor = 0x2ED0BCFF;
        private int mIconColor = 0xFFD0BCFF;
        private int mTextColor = INK_PRIMARY;
        private boolean mPressed = false;

        PowerCardView(Context ctx, String iconKey, String label) {
            super(ctx);
            mBmp = PixelPowerIcons.get(iconKey);
            mLabel = label;
            setClickable(true);
            mStrokePaint.setStyle(Paint.Style.STROKE);
            mStrokePaint.setStrokeWidth(1f);
            mTextPaint.setTypeface(PixelPowerMotion.medium());
            mTextPaint.setTextSize(10.5f);
            mTextPaint.setTextAlign(Paint.Align.CENTER);
        }

        void setStyle(int bg, int stroke, int badge, int iconColor, int textColor) {
            mBgColor = bg;
            mStrokeColor = stroke;
            mBadgeColor = badge;
            mIconColor = iconColor;
            mTextColor = textColor;
            mIconPaint.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
            invalidate();
        }

        @Override
        public void setPressed(boolean pressed) {
            if (mPressed != pressed) {
                mPressed = pressed;
                invalidate();
            }
            super.setPressed(pressed);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            float inset = mPressed ? 2f : 0f;
            float r = dp(22);
            mCardRect.set(inset + 0.5f, inset + 0.5f, w - inset - 0.5f, h - inset - 0.5f);
            mCardPaint.setColor(mPressed ? PixelPowerMotion.mixColor(mBgColor, mIconColor, 0.14f) : mBgColor);
            c.drawRoundRect(mCardRect, r, r, mCardPaint);
            if (mStrokeColor != 0) {
                mStrokePaint.setColor(mStrokeColor);
                c.drawRoundRect(mCardRect, r, r, mStrokePaint);
            }

            float cx = w / 2f;
            float badgeCy = h * 0.40f;
            float badgeR = 19f;
            mBadgePaint.setColor(mBadgeColor);
            c.drawCircle(cx, badgeCy, badgeR, mBadgePaint);

            if (mBmp != null && !mBmp.isRecycled()) {
                float sz = 20f;
                mIconRect.set(cx - sz / 2f, badgeCy - sz / 2f, cx + sz / 2f, badgeCy + sz / 2f);
                c.drawBitmap(mBmp, null, mIconRect, mIconPaint);
            }

            mTextPaint.setColor(mTextColor);
            float labelY = h * 0.78f;
            c.drawText(mLabel, cx, labelY, mTextPaint);
        }
    }
}
