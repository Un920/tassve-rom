package android.view.tassve;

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
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Method;

/**
 * Authentic Google Pixel Material 3 Volume Controller replacing KitKat's horizontal Holo VolumePanel.
 * Pure zero-dependency API 19 Java scaled for 240x320 LDPI.
 * - Compact vertical right-edge pill (Ringer button + collapsible 3-mode selector, thick vertical
 *   pill slider with bottom-anchored dark-ink stream icon, bottom "..." More button).
 * - Expanded centered 28dp M3 Volume Sheet (Media, Call, Ring, Alarm thick pill sliders + Settings).
 * - Live reactive to com.tassve.ACTION_THEME_CHANGED & Settings.Global.ANIMATOR_DURATION_SCALE.
 */
public final class PixelVolumeController {
    private static final String ACTION_THEME_CHANGED = "com.tassve.ACTION_THEME_CHANGED";
    private static final long IDLE_TIMEOUT_MS = 3000L;
    private static final int SURFACE_CARD = 0xFF1D1B24;
    private static final int SURFACE_PILL = 0xFF2B2933;
    private static final int OUTLINE_COLOR = 0xFF3A3746;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int SCRIM_COLOR = 0xB008080C;
    private static final int TYPE_VOLUME_OVERLAY = 0x7e4;
    private static final int TYPE_SYSTEM_ERROR = 0x7da;

    private static PixelVolumeController sInstance;

    private final Context mCtx;
    private final AudioManager mAudioManager;
    private final Handler mHandler;
    private final float mDensity;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private int mActiveStream = AudioManager.STREAM_MUSIC;
    private boolean mDragging = false;
    private boolean mRingerOpen = false;
    private boolean mCompactDismissing = false;
    private boolean mExpandedDismissing = false;
    private boolean mReceiverRegistered = false;

    // Compact vertical pill dialog (fixed width — NEVER resizes SurfaceFlinger window!)
    private Dialog mCompactDialog;
    private LinearLayout mCompactRoot;
    private LinearLayout mCompactPill;
    private CircleIconBtn mTopRingerBtn;
    private VerticalVolumePillView mCompactSlider;
    private CircleIconBtn mMoreBtn;
    private ValueAnimator mCompactAnim;

    // Dedicated floating ringer drawer dialog (pure-Canvas right-to-left unfold/fold)
    private Dialog mRingerDialog;
    private RingerDrawerView mRingerDrawer;
    private ValueAnimator mRingerAnim;
    private boolean mRingerDismissing = false;
    private long mLastRingerOutsideCloseMs = 0L;
    private int mLastRingerMode = -1;
    private final Runnable mDelayedRingerClose = new Runnable() {
        @Override
        public void run() {
            if (mRingerOpen && !mRingerDismissing) {
                toggleRingerSelector(false);
                resetTimeout();
            }
        }
    };

    // Expanded 4-stream sheet dialog
    private Dialog mExpandedDialog;
    private View mExpandedScrim;
    private LinearLayout mExpandedCard;
    private TextView mExpandedModePill;
    private TextView mDoneBtn;
    private TextView mSettingsBtn;
    private final HorizontalVolumePillView[] mSheetSliders = new HorizontalVolumePillView[4];
    private final TextView[] mSheetLabels = new TextView[4];
    private ValueAnimator mExpandedAnim;

    // Safe volume warning M3 dialog
    private Dialog mSafeVolDialog;

    // Coalesced off-UI-thread volume IPC for zero-jank finger drag
    private HandlerThread mIpcThread;
    private Handler mIpcHandler;
    private int mPendingIpcStream = -1;
    private int mPendingIpcVol = -1;
    private boolean mPendingIpcScheduled = false;
    private final Runnable mIpcWriteRunnable = new Runnable() {
        @Override
        public void run() {
            final int st, vol;
            synchronized (PixelVolumeController.this) {
                st = mPendingIpcStream;
                vol = mPendingIpcVol;
                mPendingIpcScheduled = false;
            }
            if (mAudioManager != null && st >= 0) {
                try { mAudioManager.setStreamVolume(st, vol, 0); } catch (Throwable ignored) {}
            }
        }
    };

    private static final int[] SHEET_STREAMS = {
            AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_VOICE_CALL,
            AudioManager.STREAM_RING,
            AudioManager.STREAM_ALARM,
    };
    private static final String[] SHEET_NAMES = { "Media", "Call", "Ring", "Alarm" };

    private final Runnable mTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mDragging && !mRingerOpen && !isExpandedShowing()) {
                dismissCompact(true);
            }
        }
    };

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String act = intent != null ? intent.getAction() : "";
            if (ACTION_THEME_CHANGED.equals(act)) {
                mHandler.post(new Runnable() {
                    @Override public void run() { reloadTheme(); }
                });
            } else if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(act)) {
                mHandler.post(new Runnable() {
                    @Override public void run() { refreshRingerUi(); }
                });
            } else if (Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(act)
                    || Intent.ACTION_SCREEN_OFF.equals(act)) {
                mHandler.post(new Runnable() {
                    @Override public void run() {
                        dismissCompact(false);
                        dismissExpanded(false);
                    }
                });
            }
        }
    };

    private PixelVolumeController(Context ctx) {
        Context app = ctx.getApplicationContext();
        mCtx = app != null ? app : ctx;
        mAudioManager = (AudioManager) mCtx.getSystemService(Context.AUDIO_SERVICE);
        mHandler = new Handler(Looper.getMainLooper());
        float d = mCtx.getResources().getDisplayMetrics().density;
        mDensity = d > 0f ? d : 0.75f;
        mAccent = PixelVolumeMotion.readAccent(mCtx);
        mAccentOn = PixelVolumeMotion.readAccentOn(mCtx);
        registerReceivers();
    }

    private void registerReceivers() {
        if (mReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(ACTION_THEME_CHANGED);
            f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
            f.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            mCtx.registerReceiver(mReceiver, f);
            mReceiverRegistered = true;
        } catch (Throwable ignored) {}
    }

    private static synchronized PixelVolumeController get(Context ctx) {
        if (sInstance == null) {
            sInstance = new PixelVolumeController(ctx);
        }
        return sInstance;
    }

    public static void showVolumeChanged(final Context ctx, final int streamType, final int flags) {
        if (ctx == null) return;
        final PixelVolumeController ctrl = get(ctx);
        ctrl.mHandler.post(new Runnable() {
            @Override
            public void run() {
                ctrl.handleVolumeChanged(streamType, flags);
            }
        });
    }

    public static void onMuteChanged(final Context ctx, final int streamType, final int flags) {
        if (ctx == null) return;
        final PixelVolumeController ctrl = get(ctx);
        ctrl.mHandler.post(new Runnable() {
            @Override
            public void run() {
                if (ctrl.isCompactShowing() || ctrl.isExpandedShowing()) {
                    ctrl.refreshAllSliders(true);
                }
            }
        });
    }

    public static void onRingerModeChanged(final Context ctx) {
        if (ctx == null) return;
        final PixelVolumeController ctrl = get(ctx);
        ctrl.mHandler.post(new Runnable() {
            @Override
            public void run() {
                ctrl.refreshRingerUi();
            }
        });
    }

    public static void showSafeVolumeWarning(final Context ctx, final AudioManager am, final int flags) {
        if (ctx == null) return;
        final PixelVolumeController ctrl = get(ctx);
        ctrl.mHandler.post(new Runnable() {
            @Override
            public void run() {
                ctrl.handleSafeVolumeWarning(am, flags);
            }
        });
    }

    public static int getDefaultVolumeStream(Context ctx) {
        if (ctx != null) {
            try {
                if (Settings.System.getInt(ctx.getContentResolver(), "tassve_volume_default_media", 0) != 0) {
                    return AudioManager.STREAM_MUSIC;
                }
            } catch (Throwable ignored) {}
        }
        return AudioManager.STREAM_RING;
    }

    private void postVolumeIpc(int streamType, int vol) {
        if (mIpcHandler == null) {
            mIpcThread = new HandlerThread("PixelVolIpc");
            mIpcThread.start();
            mIpcHandler = new Handler(mIpcThread.getLooper());
        }
        synchronized (this) {
            mPendingIpcStream = streamType;
            mPendingIpcVol = vol;
            if (!mPendingIpcScheduled) {
                mPendingIpcScheduled = true;
                mIpcHandler.post(mIpcWriteRunnable);
            }
        }
    }

    private int dp(float v) {
        return Math.max(1, Math.round(v * mDensity));
    }

    private float dpf(float v) {
        return v * mDensity;
    }

    private int getMax(int streamType) {
        if (mAudioManager == null) return 15;
        int m = mAudioManager.getStreamMaxVolume(streamType);
        return m > 0 ? m : 1;
    }

    private int getVol(int streamType) {
        if (mAudioManager == null) return 0;
        return Math.max(0, mAudioManager.getStreamVolume(streamType));
    }

    private void forceVolumeControlStream(int stream) {
        try {
            if (mAudioManager != null) {
                Method m = mAudioManager.getClass().getMethod("forceVolumeControlStream", int.class);
                m.invoke(mAudioManager, Integer.valueOf(stream));
            }
        } catch (Throwable ignored) {}
    }

    private int getRingerMode() {
        if (mAudioManager == null) return AudioManager.RINGER_MODE_NORMAL;
        return mAudioManager.getRingerMode();
    }

    private String iconForRinger(int mode) {
        if (mode == AudioManager.RINGER_MODE_VIBRATE) return "vibration";
        if (mode == AudioManager.RINGER_MODE_SILENT) return "notifications_off";
        return "notifications_active";
    }

    private String labelForRinger(int mode) {
        if (mode == AudioManager.RINGER_MODE_VIBRATE) return "Vibrate";
        if (mode == AudioManager.RINGER_MODE_SILENT) return "Silent";
        return "Ring";
    }

    private String iconForStream(int streamType, int vol) {
        if (streamType == AudioManager.STREAM_VOICE_CALL
                || streamType == 6 /* STREAM_BLUETOOTH_SCO */) {
            return vol <= 0 ? "volume_off" : "call";
        }
        if (streamType == AudioManager.STREAM_ALARM) {
            return vol <= 0 ? "volume_off" : "alarm";
        }
        if (streamType == AudioManager.STREAM_RING
                || streamType == AudioManager.STREAM_NOTIFICATION
                || streamType == AudioManager.STREAM_SYSTEM) {
            int rm = getRingerMode();
            if (rm == AudioManager.RINGER_MODE_VIBRATE) return "vibration";
            if (rm == AudioManager.RINGER_MODE_SILENT || vol <= 0) return "notifications_off";
            return "notifications_active";
        }
        return vol <= 0 ? "volume_off" : "music_note";
    }

    private void reloadTheme() {
        mAccent = PixelVolumeMotion.readAccent(mCtx);
        mAccentOn = PixelVolumeMotion.readAccentOn(mCtx);
        if (mCompactSlider != null) {
            mCompactSlider.setColors(mAccent, mAccentOn);
        }
        if (mTopRingerBtn != null) {
            updateTopRingerBtnStyle(false);
        }
        if (mRingerDrawer != null) {
            mRingerDrawer.setColors(mAccent, mAccentOn);
        }
        for (int i = 0; i < mSheetSliders.length; i++) {
            if (mSheetSliders[i] != null) mSheetSliders[i].setColors(mAccent, mAccentOn);
        }
        if (mDoneBtn != null) {
            mDoneBtn.setBackground(pillDrawable(mAccent, 0, dp(16)));
            mDoneBtn.setTextColor(mAccentOn);
        }
        if (mExpandedModePill != null) {
            updateExpandedModePill();
        }
    }

    private void handleVolumeChanged(int streamType, int flags) {
        // Ignore remote placeholder (-200) or master (-100) only if invalid
        int effectiveStream = streamType;
        if (effectiveStream < 0 || effectiveStream > 10) {
            effectiveStream = AudioManager.STREAM_MUSIC;
        }
        mActiveStream = effectiveStream;
        mAccent = PixelVolumeMotion.readAccent(mCtx);
        mAccentOn = PixelVolumeMotion.readAccentOn(mCtx);

        if (isExpandedShowing()) {
            refreshAllSliders(true);
            return;
        }
        ensureCompactDialog();
        int vol = getVol(effectiveStream);
        int max = getMax(effectiveStream);
        mCompactSlider.setStreamData(effectiveStream, vol, max, iconForStream(effectiveStream, vol), isCompactShowing());
        mCompactSlider.setColors(mAccent, mAccentOn);
        updateTopRingerBtnStyle(false);
        if (mRingerDrawer != null) mRingerDrawer.setColors(mAccent, mAccentOn);

        if (!isCompactShowing() || mCompactDismissing) {
            showCompactAnimated(effectiveStream);
        }
        resetTimeout();
    }

    private boolean isCompactShowing() {
        return mCompactDialog != null && mCompactDialog.isShowing();
    }

    private boolean isExpandedShowing() {
        return mExpandedDialog != null && mExpandedDialog.isShowing();
    }

    private void resetTimeout() {
        mHandler.removeCallbacks(mTimeoutRunnable);
        if (!mDragging && !mRingerOpen && !isExpandedShowing()) {
            mHandler.postDelayed(mTimeoutRunnable, IDLE_TIMEOUT_MS);
        }
    }

    private void pauseTimeout() {
        mHandler.removeCallbacks(mTimeoutRunnable);
    }

    private GradientDrawable pillDrawable(int fill, int stroke, int radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radiusPx);
        if (stroke != 0) gd.setStroke(1, stroke);
        return gd;
    }

    private void ensureCompactDialog() {
        if (mCompactDialog != null) return;

        mCompactDialog = new Dialog(mCtx) {
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                    if (mRingerOpen) {
                        toggleRingerSelector(false);
                        resetTimeout();
                    } else {
                        dismissCompact(true);
                    }
                    return true;
                }
                return super.onTouchEvent(event);
            }
        };
        mCompactDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        mCompactDialog.setTitle("Volume control");

        mCompactRoot = new LinearLayout(mCtx);
        mCompactRoot.setOrientation(LinearLayout.HORIZONTAL);
        mCompactRoot.setGravity(Gravity.TOP | Gravity.END);
        mCompactRoot.setClipChildren(false);
        mCompactRoot.setClipToPadding(false);

        // Compact right-edge vertical pill (constant width — ringer drawer lives in its own window)
        mCompactPill = new LinearLayout(mCtx);
        mCompactPill.setOrientation(LinearLayout.VERTICAL);
        mCompactPill.setGravity(Gravity.CENTER_HORIZONTAL);
        mCompactPill.setBackground(pillDrawable(SURFACE_CARD, OUTLINE_COLOR, dp(26)));
        int pp = dp(5);
        mCompactPill.setPadding(pp, pp, pp, pp);

        // Top ringer button
        mTopRingerBtn = new CircleIconBtn(mCtx, iconForRinger(getRingerMode()));
        mTopRingerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!mRingerOpen && (SystemClock.uptimeMillis() - mLastRingerOutsideCloseMs) < 240L) {
                    return;
                }
                toggleRingerSelector(!mRingerOpen);
                if (mRingerOpen) pauseTimeout();
                else resetTimeout();
            }
        });
        mCompactPill.addView(mTopRingerBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));

        // Middle thick vertical rounded pill slider
        mCompactSlider = new VerticalVolumePillView(mCtx);
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(dp(42), dp(126));
        slLp.topMargin = dp(6);
        slLp.bottomMargin = dp(6);
        mCompactSlider.setListener(new SliderListener() {
            @Override
            public void onDragStart() {
                mDragging = true;
                pauseTimeout();
            }

            @Override
            public void onValueChanged(int streamType, int newVol) {
                postVolumeIpc(streamType, newVol);
                mCompactSlider.setIcon(iconForStream(streamType, newVol));
                if (streamType == AudioManager.STREAM_RING) refreshRingerUi();
            }

            @Override
            public void onDragEnd() {
                mDragging = false;
                resetTimeout();
            }
        });
        mCompactPill.addView(mCompactSlider, slLp);

        // Bottom "..." More button -> expanded 4-stream sheet
        mMoreBtn = new CircleIconBtn(mCtx, "more_horiz");
        mMoreBtn.setColors(SURFACE_PILL, INK_PRIMARY);
        mMoreBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissRingerDialog(false);
                dismissCompact(false);
                showExpandedSheet();
            }
        });
        mCompactPill.addView(mMoreBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));

        mCompactRoot.addView(mCompactPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mCompactDialog.setContentView(mCompactRoot);
        mCompactDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                mHandler.removeCallbacks(mTimeoutRunnable);
                dismissRingerDialog(false);
                if (mAudioManager != null && !isExpandedShowing()) {
                    forceVolumeControlStream(-1);
                }
            }
        });

        Window w = mCompactDialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setWindowAnimations(0);
            w.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.token = null;
            lp.type = TYPE_VOLUME_OVERLAY;
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.x = dp(8);
            lp.y = 0;
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                    | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            w.setAttributes(lp);
        }
    }

    private void showCompactAnimated(int streamType) {
        if (mCompactAnim != null) {
            mCompactAnim.cancel();
            mCompactAnim = null;
        }
        mCompactDismissing = false;
        dismissRingerDialog(false);

        if (mAudioManager != null) {
            forceVolumeControlStream(streamType);
        }

        final float slideDist = dpf(48);
        final long dur = PixelVolumeMotion.scaledMs(mCtx, 280L);
        if (dur <= 0L) {
            mCompactRoot.setTranslationX(0f);
            mCompactRoot.setAlpha(1f);
            if (!mCompactDialog.isShowing()) mCompactDialog.show();
            return;
        }
        mCompactRoot.setTranslationX(slideDist);
        mCompactRoot.setAlpha(0f);
        if (!mCompactDialog.isShowing()) mCompactDialog.show();
        final ViewTreeObserver vto = mCompactRoot.getViewTreeObserver();
        vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver cur = mCompactRoot.getViewTreeObserver();
                if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long frameTimeNanos) {
                        if (mCompactDismissing || !isCompactShowing()) return;
                        if (mCompactAnim != null) mCompactAnim.cancel();
                        mCompactAnim = ValueAnimator.ofFloat(0f, 1f);
                        mCompactAnim.setDuration(dur);
                        mCompactAnim.setInterpolator(PixelVolumeMotion.emphasizedDecel());
                        mCompactAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                            @Override
                            public void onAnimationUpdate(ValueAnimator a) {
                                float f = ((Float) a.getAnimatedValue()).floatValue();
                                mCompactRoot.setTranslationX(slideDist * (1f - f));
                                mCompactRoot.setAlpha(f);
                            }
                        });
                        mCompactAnim.start();
                    }
                });
                return true;
            }
        });
    }

    private void dismissCompact(boolean animate) {
        dismissRingerDialog(animate);
        if (!isCompactShowing()) return;
        mHandler.removeCallbacks(mTimeoutRunnable);
        if (mCompactAnim != null) {
            mCompactAnim.cancel();
            mCompactAnim = null;
        }
        if (!animate) {
            mCompactDismissing = false;
            try { mCompactDialog.dismiss(); } catch (Throwable ignored) {}
            return;
        }
        long dur = PixelVolumeMotion.scaledMs(mCtx, 200L);
        if (dur <= 0L) {
            mCompactDismissing = false;
            try { mCompactDialog.dismiss(); } catch (Throwable ignored) {}
            return;
        }
        mCompactDismissing = true;
        final float slideDist = dpf(44);
        mCompactAnim = ValueAnimator.ofFloat(0f, 1f);
        mCompactAnim.setDuration(dur);
        mCompactAnim.setInterpolator(PixelVolumeMotion.emphasizedAccel());
        mCompactAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float f = ((Float) a.getAnimatedValue()).floatValue();
                mCompactRoot.setTranslationX(slideDist * f);
                mCompactRoot.setAlpha(1f - f);
            }
        });
        mCompactAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mCompactDismissing) {
                    mCompactDismissing = false;
                    try {
                        if (mCompactDialog != null && mCompactDialog.isShowing()) {
                            mCompactDialog.dismiss();
                        }
                    } catch (Throwable ignored) {}
                }
            }
        });
        mCompactAnim.start();
    }

    private void ensureRingerDialog() {
        if (mRingerDialog != null) return;

        mRingerDialog = new Dialog(mCtx) {
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                    mLastRingerOutsideCloseMs = SystemClock.uptimeMillis();
                    toggleRingerSelector(false);
                    resetTimeout();
                    return true;
                }
                return super.onTouchEvent(event);
            }
        };
        mRingerDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        mRingerDialog.setTitle("Ringer mode");

        mRingerDrawer = new RingerDrawerView(mCtx);
        mRingerDrawer.setColors(mAccent, mAccentOn);
        mRingerDrawer.setOnModeSelected(new RingerModeListener() {
            @Override
            public void onModeSelected(int mode) {
                mHandler.removeCallbacks(mDelayedRingerClose);
                setRingerMode(mode);
                mHandler.postDelayed(mDelayedRingerClose, 110L);
            }
        });

        int dw = dp(124);
        int dh = dp(44);
        mRingerDialog.setContentView(mRingerDrawer, new ViewGroup.LayoutParams(dw, dh));
        mRingerDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                mHandler.removeCallbacks(mDelayedRingerClose);
                mRingerOpen = false;
                mRingerDismissing = false;
                updateTopRingerBtnStyle(true);
            }
        });

        Window w = mRingerDialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setWindowAnimations(0);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.token = null;
            lp.type = TYPE_VOLUME_OVERLAY;
            lp.width = dw;
            lp.height = dh;
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                    | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            w.setAttributes(lp);
        }
    }

    private void positionRingerDialog() {
        if (mRingerDialog == null) return;
        Window w = mRingerDialog.getWindow();
        if (w == null) return;
        int dw = dp(124);
        int dh = dp(44);
        WindowManager.LayoutParams lp = w.getAttributes();
        int[] loc = new int[2];
        if (mTopRingerBtn != null && mTopRingerBtn.getHeight() > 0) {
            mTopRingerBtn.getLocationOnScreen(loc);
        }
        if (loc[0] > dw) {
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = loc[0] - dw - dp(6);
            lp.y = loc[1] + Math.round((mTopRingerBtn.getHeight() - dh) / 2f);
        } else {
            lp.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
            lp.x = dp(66);
            lp.y = -dp(90);
        }
        w.setAttributes(lp);
    }

    private void dismissRingerDialog(boolean animate) {
        mHandler.removeCallbacks(mDelayedRingerClose);
        if (mRingerDialog == null || !mRingerDialog.isShowing()) {
            mRingerOpen = false;
            mRingerDismissing = false;
            return;
        }
        if (mRingerAnim != null) {
            mRingerAnim.cancel();
            mRingerAnim = null;
        }
        mRingerOpen = false;
        updateTopRingerBtnStyle(animate);
        long dur = animate ? PixelVolumeMotion.scaledMs(mCtx, 180L) : 0L;
        if (dur <= 0L) {
            mRingerDismissing = false;
            try { mRingerDialog.dismiss(); } catch (Throwable ignored) {}
            return;
        }
        mRingerDismissing = true;
        final float start = mRingerDrawer != null ? mRingerDrawer.getExpand() : 1f;
        mRingerAnim = ValueAnimator.ofFloat(start, 0f);
        mRingerAnim.setDuration(dur);
        mRingerAnim.setInterpolator(PixelVolumeMotion.emphasizedAccel());
        mRingerAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                if (mRingerDrawer != null) {
                    mRingerDrawer.setExpand(((Float) a.getAnimatedValue()).floatValue());
                }
            }
        });
        mRingerAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mRingerDismissing) {
                    mRingerDismissing = false;
                    try {
                        if (mRingerDialog != null && mRingerDialog.isShowing()) {
                            mRingerDialog.dismiss();
                        }
                    } catch (Throwable ignored) {}
                }
            }
        });
        mRingerAnim.start();
    }

    private void toggleRingerSelector(boolean open) {
        mHandler.removeCallbacks(mDelayedRingerClose);
        if (open) {
            ensureRingerDialog();
            mRingerOpen = true;
            mRingerDismissing = false;
            mRingerDrawer.setColors(mAccent, mAccentOn);
            mRingerDrawer.setActiveMode(getRingerMode(), false);
            positionRingerDialog();
            updateTopRingerBtnStyle(true);
            if (mRingerAnim != null) {
                mRingerAnim.cancel();
                mRingerAnim = null;
            }
            final long dur = PixelVolumeMotion.scaledMs(mCtx, 240L);
            if (dur <= 0L) {
                mRingerDrawer.setExpand(1f);
                if (!mRingerDialog.isShowing()) mRingerDialog.show();
                return;
            }
            final float start = mRingerDialog.isShowing() ? mRingerDrawer.getExpand() : 0f;
            mRingerDrawer.setExpand(start);
            if (!mRingerDialog.isShowing()) mRingerDialog.show();
            mRingerDrawer.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    ViewTreeObserver cur = mRingerDrawer.getViewTreeObserver();
                    if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                    Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                        @Override
                        public void doFrame(long frameTimeNanos) {
                            if (!mRingerOpen || mRingerDismissing || mRingerDialog == null || !mRingerDialog.isShowing()) return;
                            if (mRingerAnim != null) mRingerAnim.cancel();
                            mRingerAnim = ValueAnimator.ofFloat(start, 1f);
                            mRingerAnim.setDuration(dur);
                            mRingerAnim.setInterpolator(PixelVolumeMotion.emphasizedDecel());
                            mRingerAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                                @Override
                                public void onAnimationUpdate(ValueAnimator a) {
                                    mRingerDrawer.setExpand(((Float) a.getAnimatedValue()).floatValue());
                                }
                            });
                            mRingerAnim.start();
                        }
                    });
                    return true;
                }
            });
        } else {
            dismissRingerDialog(true);
        }
    }

    private void setRingerMode(int mode) {
        try {
            if (mAudioManager != null) mAudioManager.setRingerMode(mode);
        } catch (Throwable ignored) {}
        if (mRingerDrawer != null) mRingerDrawer.setActiveMode(mode, true);
        refreshRingerUi();
    }

    private void cycleRingerMode() {
        int cur = getRingerMode();
        int next = (cur == AudioManager.RINGER_MODE_NORMAL)
                ? AudioManager.RINGER_MODE_VIBRATE
                : (cur == AudioManager.RINGER_MODE_VIBRATE
                        ? AudioManager.RINGER_MODE_SILENT
                        : AudioManager.RINGER_MODE_NORMAL);
        setRingerMode(next);
    }

    private void refreshRingerUi() {
        int mode = getRingerMode();
        boolean changed = (mode != mLastRingerMode);
        mLastRingerMode = mode;
        if (mTopRingerBtn != null) {
            if (changed) mTopRingerBtn.setIconAnimated(iconForRinger(mode));
            updateTopRingerBtnStyle(changed);
        }
        if (mRingerDrawer != null && changed) {
            mRingerDrawer.setActiveMode(mode, true);
        }
        if (mCompactSlider != null && isCompactShowing()) {
            int vol = getVol(mActiveStream);
            int max = getMax(mActiveStream);
            mCompactSlider.setStreamData(mActiveStream, vol, max, iconForStream(mActiveStream, vol), true);
        }
        if (mExpandedModePill != null) {
            updateExpandedModePill();
        }
        if (isExpandedShowing()) {
            refreshAllSliders(true);
        }
    }

    private void updateTopRingerBtnStyle(boolean animate) {
        if (mTopRingerBtn == null) return;
        int mode = getRingerMode();
        int bg, fg;
        if (mRingerOpen || mode == AudioManager.RINGER_MODE_NORMAL) {
            bg = mRingerOpen ? mAccent : SURFACE_PILL;
            fg = mRingerOpen ? mAccentOn : mAccent;
        } else {
            bg = SURFACE_PILL;
            fg = INK_PRIMARY;
        }
        long dur = animate ? PixelVolumeMotion.scaledMs(mCtx, 180L) : 0L;
        mTopRingerBtn.setColorsAnimated(bg, fg, dur);
    }

    private void updateExpandedModePill() {
        if (mExpandedModePill == null) return;
        int mode = getRingerMode();
        mExpandedModePill.setText(labelForRinger(mode));
        boolean active = (mode == AudioManager.RINGER_MODE_NORMAL);
        mExpandedModePill.setBackground(pillDrawable(active ? mAccent : SURFACE_PILL, active ? 0 : OUTLINE_COLOR, dp(14)));
        mExpandedModePill.setTextColor(active ? mAccentOn : INK_PRIMARY);
    }

    private void ensureExpandedDialog() {
        if (mExpandedDialog != null) return;

        mExpandedDialog = new Dialog(mCtx) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                int code = event.getKeyCode();
                if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && mAudioManager != null) {
                        int dir = (code == KeyEvent.KEYCODE_VOLUME_UP)
                                ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
                        mAudioManager.adjustSuggestedStreamVolume(
                                dir, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
                        refreshAllSliders(true);
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    dismissExpanded(true);
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        mExpandedDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        mExpandedDialog.setTitle("Volume sheet");

        FrameLayout root = new FrameLayout(mCtx);
        root.setClipChildren(false);

        mExpandedScrim = new View(mCtx);
        mExpandedScrim.setBackgroundColor(SCRIM_COLOR);
        mExpandedScrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissExpanded(true);
            }
        });
        root.addView(mExpandedScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mExpandedCard = new LinearLayout(mCtx);
        mExpandedCard.setOrientation(LinearLayout.VERTICAL);
        mExpandedCard.setBackground(pillDrawable(SURFACE_CARD, OUTLINE_COLOR, dp(28)));
        mExpandedCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        mExpandedCard.setClickable(true); // prevent tap-through to scrim

        // Header row: title + ringer mode pill
        LinearLayout header = new LinearLayout(mCtx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(mCtx);
        title.setText("Sound & volume");
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(14f));
        title.setTextColor(INK_PRIMARY);
        PixelVolumeMotion.applyBold(title);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mExpandedModePill = new TextView(mCtx);
        mExpandedModePill.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(10.5f));
        mExpandedModePill.setPadding(dp(10), dp(4), dp(10), dp(4));
        mExpandedModePill.setGravity(Gravity.CENTER);
        PixelVolumeMotion.applyMedium(mExpandedModePill);
        mExpandedModePill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleRingerMode();
            }
        });
        header.addView(mExpandedModePill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(24)));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = dp(10);
        mExpandedCard.addView(header, hLp);

        // 4 thick M3 pill sliders: Media, Call, Ring, Alarm
        for (int i = 0; i < SHEET_STREAMS.length; i++) {
            final int st = SHEET_STREAMS[i];
            TextView lbl = new TextView(mCtx);
            lbl.setText(SHEET_NAMES[i]);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11f));
            lbl.setTextColor(INK_SECONDARY);
            PixelVolumeMotion.applyMedium(lbl);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.bottomMargin = dp(3);
            lLp.leftMargin = dp(4);
            mSheetLabels[i] = lbl;
            mExpandedCard.addView(lbl, lLp);

            final HorizontalVolumePillView sl = new HorizontalVolumePillView(mCtx);
            sl.setListener(new SliderListener() {
                @Override public void onDragStart() { mDragging = true; }
                @Override
                public void onValueChanged(int streamType, int newVol) {
                    postVolumeIpc(streamType, newVol);
                    sl.setIcon(iconForStream(streamType, newVol));
                    if (streamType == AudioManager.STREAM_RING) refreshRingerUi();
                }
                @Override public void onDragEnd() { mDragging = false; }
            });
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(32));
            sLp.bottomMargin = (i < SHEET_STREAMS.length - 1) ? dp(8) : dp(12);
            mSheetSliders[i] = sl;
            mExpandedCard.addView(sl, sLp);
        }

        // Footer row: Settings pill + Done pill
        LinearLayout footer = new LinearLayout(mCtx);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);

        mSettingsBtn = new TextView(mCtx);
        mSettingsBtn.setText("Settings");
        mSettingsBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
        mSettingsBtn.setTextColor(INK_PRIMARY);
        mSettingsBtn.setGravity(Gravity.CENTER);
        mSettingsBtn.setBackground(pillDrawable(SURFACE_PILL, OUTLINE_COLOR, dp(16)));
        PixelVolumeMotion.applyMedium(mSettingsBtn);
        mSettingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissExpanded(false);
                try {
                    Intent i = new Intent(Settings.ACTION_SOUND_SETTINGS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    mCtx.startActivity(i);
                } catch (Throwable ignored) {}
            }
        });
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, dp(32), 1f);
        stLp.rightMargin = dp(8);
        footer.addView(mSettingsBtn, stLp);

        mDoneBtn = new TextView(mCtx);
        mDoneBtn.setText("Done");
        mDoneBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
        mDoneBtn.setGravity(Gravity.CENTER);
        PixelVolumeMotion.applyBold(mDoneBtn);
        mDoneBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissExpanded(true);
            }
        });
        footer.addView(mDoneBtn, new LinearLayout.LayoutParams(0, dp(32), 1f));

        mExpandedCard.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int screenW = mCtx.getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(screenW - dp(20), dp(296));
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(mExpandedCard, cLp);

        mExpandedDialog.setContentView(root);
        mExpandedDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                mDragging = false;
                if (mAudioManager != null) forceVolumeControlStream(-1);
            }
        });

        Window w = mExpandedDialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setWindowAnimations(0);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.token = null;
            lp.type = TYPE_VOLUME_OVERLAY;
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            lp.dimAmount = 0f;
            w.setAttributes(lp);
        }
    }

    private void showExpandedSheet() {
        ensureExpandedDialog();
        mAccent = PixelVolumeMotion.readAccent(mCtx);
        mAccentOn = PixelVolumeMotion.readAccentOn(mCtx);
        mDoneBtn.setBackground(pillDrawable(mAccent, 0, dp(16)));
        mDoneBtn.setTextColor(mAccentOn);
        updateExpandedModePill();
        refreshAllSliders(false);

        if (mExpandedAnim != null) {
            mExpandedAnim.cancel();
            mExpandedAnim = null;
        }
        mExpandedDismissing = false;
        final long dur = PixelVolumeMotion.scaledMs(mCtx, 280L);
        if (dur <= 0L) {
            mExpandedScrim.setAlpha(1f);
            mExpandedCard.setAlpha(1f);
            mExpandedCard.setScaleX(1f);
            mExpandedCard.setScaleY(1f);
            if (!mExpandedDialog.isShowing()) mExpandedDialog.show();
            return;
        }
        mExpandedScrim.setAlpha(0f);
        mExpandedCard.setAlpha(0f);
        mExpandedCard.setScaleX(0.90f);
        mExpandedCard.setScaleY(0.90f);
        if (!mExpandedDialog.isShowing()) mExpandedDialog.show();
        mExpandedCard.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver cur = mExpandedCard.getViewTreeObserver();
                if (cur.isAlive()) cur.removeOnPreDrawListener(this);
                int cw = mExpandedCard.getWidth(), ch = mExpandedCard.getHeight();
                if (cw > 0 && ch > 0) {
                    mExpandedCard.setPivotX(cw / 2f);
                    mExpandedCard.setPivotY(ch / 2f);
                }
                Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long frameTimeNanos) {
                        if (mExpandedDismissing || !isExpandedShowing()) return;
                        if (mExpandedAnim != null) mExpandedAnim.cancel();
                        mExpandedAnim = ValueAnimator.ofFloat(0f, 1f);
                        mExpandedAnim.setDuration(dur);
                        mExpandedAnim.setInterpolator(PixelVolumeMotion.emphasizedDecel());
                        mExpandedAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                            @Override
                            public void onAnimationUpdate(ValueAnimator a) {
                                float f = ((Float) a.getAnimatedValue()).floatValue();
                                mExpandedScrim.setAlpha(f);
                                mExpandedCard.setAlpha(f);
                                float sc = 0.90f + 0.10f * f;
                                mExpandedCard.setScaleX(sc);
                                mExpandedCard.setScaleY(sc);
                            }
                        });
                        mExpandedAnim.start();
                    }
                });
                return true;
            }
        });
    }

    private void dismissExpanded(boolean animate) {
        if (!isExpandedShowing()) return;
        if (mExpandedAnim != null) {
            mExpandedAnim.cancel();
            mExpandedAnim = null;
        }
        if (!animate) {
            mExpandedDismissing = false;
            try { mExpandedDialog.dismiss(); } catch (Throwable ignored) {}
            return;
        }
        long dur = PixelVolumeMotion.scaledMs(mCtx, 200L);
        if (dur <= 0L) {
            mExpandedDismissing = false;
            try { mExpandedDialog.dismiss(); } catch (Throwable ignored) {}
            return;
        }
        mExpandedDismissing = true;
        mExpandedAnim = ValueAnimator.ofFloat(0f, 1f);
        mExpandedAnim.setDuration(dur);
        mExpandedAnim.setInterpolator(PixelVolumeMotion.emphasizedAccel());
        mExpandedAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float f = ((Float) a.getAnimatedValue()).floatValue();
                mExpandedScrim.setAlpha(1f - f);
                mExpandedCard.setAlpha(1f - f);
                float sc = 1f - 0.08f * f;
                mExpandedCard.setScaleX(sc);
                mExpandedCard.setScaleY(sc);
            }
        });
        mExpandedAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mExpandedDismissing) {
                    mExpandedDismissing = false;
                    try {
                        if (mExpandedDialog != null && mExpandedDialog.isShowing()) {
                            mExpandedDialog.dismiss();
                        }
                    } catch (Throwable ignored) {}
                }
            }
        });
        mExpandedAnim.start();
    }

    private void refreshAllSliders(boolean animate) {
        if (mCompactSlider != null && isCompactShowing()) {
            int vol = getVol(mActiveStream);
            mCompactSlider.setColors(mAccent, mAccentOn);
            mCompactSlider.setStreamData(mActiveStream, vol, getMax(mActiveStream),
                    iconForStream(mActiveStream, vol), animate);
        }
        for (int i = 0; i < SHEET_STREAMS.length; i++) {
            if (mSheetSliders[i] != null) {
                int st = SHEET_STREAMS[i];
                int vol = getVol(st);
                mSheetSliders[i].setColors(mAccent, mAccentOn);
                mSheetSliders[i].setStreamData(st, vol, getMax(st), iconForStream(st, vol), animate);
            }
        }
    }

    private void handleSafeVolumeWarning(final AudioManager am, int flags) {
        if ((flags & AudioManager.FLAG_SHOW_UI) == 0 && !isCompactShowing() && !isExpandedShowing()) {
            return;
        }
        if (mSafeVolDialog != null && mSafeVolDialog.isShowing()) return;
        final Dialog d = new Dialog(mCtx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(mCtx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(pillDrawable(SURFACE_CARD, OUTLINE_COLOR, dp(24)));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView t = new TextView(mCtx);
        t.setText("High volume");
        t.setTextColor(INK_PRIMARY);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(14f));
        PixelVolumeMotion.applyBold(t);
        card.addView(t);

        TextView msg = new TextView(mCtx);
        msg.setText("Raise volume above safe level?");
        msg.setTextColor(INK_SECONDARY);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
        PixelVolumeMotion.applyRegular(msg);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = dp(6);
        mLp.bottomMargin = dp(12);
        card.addView(msg, mLp);

        LinearLayout row = new LinearLayout(mCtx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = new TextView(mCtx);
        cancel.setText("Cancel");
        cancel.setTextColor(INK_PRIMARY);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(pillDrawable(SURFACE_PILL, OUTLINE_COLOR, dp(16)));
        PixelVolumeMotion.applyMedium(cancel);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(32), 1f);
        cLp.rightMargin = dp(8);
        row.addView(cancel, cLp);

        TextView ok = new TextView(mCtx);
        ok.setText("OK");
        ok.setTextColor(mAccentOn);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(11.5f));
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(pillDrawable(mAccent, 0, dp(16)));
        PixelVolumeMotion.applyBold(ok);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    if (am != null) {
                        Method m = am.getClass().getMethod("disableSafeMediaVolume");
                        m.invoke(am);
                    }
                } catch (Throwable ignored) {}
                d.dismiss();
            }
        });
        row.addView(ok, new LinearLayout.LayoutParams(0, dp(32), 1f));
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        d.setContentView(card);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.type = WindowManager.LayoutParams.TYPE_SYSTEM_ERROR;
            lp.width = dp(268);
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            lp.dimAmount = 0.6f;
            w.setAttributes(lp);
        }
        mSafeVolDialog = d;
        d.show();
    }

    private interface SliderListener {
        void onDragStart();
        void onValueChanged(int streamType, int newVol);
        void onDragEnd();
    }

    private interface RingerModeListener {
        void onModeSelected(int mode);
    }

    /** Pure-Canvas right-to-left unfolding 3-mode ringer selector capsule (Ring / Vibrate / Silent). */
    private final class RingerDrawerView extends View {
        private final int[] mModes = {
                AudioManager.RINGER_MODE_NORMAL,
                AudioManager.RINGER_MODE_VIBRATE,
                AudioManager.RINGER_MODE_SILENT
        };
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mActive = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mSlotBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mIcon = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF mCapsule = new RectF();
        private final RectF mIconRect = new RectF();
        private final Bitmap[] mIcons = new Bitmap[3];

        private float mExpand = 0f;
        private float mActivePos = 0f;
        private ValueAnimator mActiveAnim;
        private int mPressedSlot = -1;
        private int mAccentColor = 0xFFD0BCFF;
        private int mOnAccentColor = 0xFF381E72;
        private RingerModeListener mListener;

        RingerDrawerView(Context ctx) {
            super(ctx);
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeWidth(Math.max(1f, dpf(1f)));
            mIcons[0] = PixelVolumeIcons.get("notifications_active");
            mIcons[1] = PixelVolumeIcons.get("vibration");
            mIcons[2] = PixelVolumeIcons.get("notifications_off");
            setClickable(true);
        }

        void setOnModeSelected(RingerModeListener l) { mListener = l; }

        void setColors(int accent, int onAccent) {
            mAccentColor = accent;
            mOnAccentColor = onAccent;
            invalidate();
        }

        float getExpand() { return mExpand; }

        void setExpand(float f) {
            mExpand = Math.max(0f, Math.min(1f, f));
            invalidate();
        }

        void setActiveMode(int mode, boolean animate) {
            int target = 0;
            for (int i = 0; i < 3; i++) {
                if (mModes[i] == mode) { target = i; break; }
            }
            if (mActiveAnim != null) {
                mActiveAnim.cancel();
                mActiveAnim = null;
            }
            long dur = animate ? PixelVolumeMotion.scaledMs(mCtx, 160L) : 0L;
            if (dur <= 0L || Math.abs(target - mActivePos) < 0.01f) {
                mActivePos = target;
                invalidate();
                return;
            }
            mActiveAnim = ValueAnimator.ofFloat(mActivePos, target);
            mActiveAnim.setDuration(dur);
            mActiveAnim.setInterpolator(PixelVolumeMotion.emphasizedDecel());
            mActiveAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    mActivePos = ((Float) a.getAnimatedValue()).floatValue();
                    invalidate();
                }
            });
            mActiveAnim.start();
        }

        private float slotCenterX(int idx, float w) {
            float pad = dpf(4f);
            float slot = (w - pad * 2f - dpf(8f)) / 3f;
            return pad + slot * 0.5f + idx * (slot + dpf(4f));
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0 || mExpand <= 0.005f) return;

            float f = mExpand;
            float alphaF = Math.min(1f, f * 2.2f);
            int bgA = Math.round(255f * alphaF);
            float curW = h + (w - h) * f;
            float left = w - curW;
            float r = h / 2f;

            mCapsule.set(left + 0.5f, 0.5f, w - 0.5f, h - 0.5f);
            mBg.setColor((bgA << 24) | (SURFACE_CARD & 0x00FFFFFF));
            c.drawRoundRect(mCapsule, r, r, mBg);
            mStroke.setColor((bgA << 24) | (OUTLINE_COLOR & 0x00FFFFFF));
            c.drawRoundRect(mCapsule, r, r, mStroke);

            c.save();
            c.clipRect(left, 0f, w, h);

            float pad = dpf(4f);
            float slot = (w - pad * 2f - dpf(8f)) / 3f;
            float slotR = slot / 2f;
            float cy = h / 2f;

            // Inactive slot circles
            for (int i = 0; i < 3; i++) {
                float cx = slotCenterX(i, w);
                float delay = (2 - i) * 0.14f;
                float sf = Math.max(0f, Math.min(1f, (f - delay) / Math.max(0.2f, 1f - delay)));
                if (sf <= 0.01f) continue;
                float inset = (mPressedSlot == i) ? dpf(1.5f) : 0f;
                int sCol = (mPressedSlot == i)
                        ? PixelVolumeMotion.mixColor(SURFACE_PILL, INK_PRIMARY, 0.14f)
                        : SURFACE_PILL;
                mSlotBg.setColor((Math.round(255f * sf) << 24) | (sCol & 0x00FFFFFF));
                c.drawCircle(cx, cy, (slotR - inset) * (0.78f + 0.22f * sf), mSlotBg);
            }

            // Gliding active accent circle
            float actCx = slotCenterX(0, w) + mActivePos * (slot + dpf(4f));
            float actDelay = (2f - mActivePos) * 0.14f;
            float actF = Math.max(0f, Math.min(1f, (f - actDelay) / Math.max(0.2f, 1f - actDelay)));
            if (actF > 0.01f) {
                mActive.setColor((Math.round(255f * actF) << 24) | (mAccentColor & 0x00FFFFFF));
                c.drawCircle(actCx, cy, slotR * (0.76f + 0.24f * actF), mActive);
            }

            // 3 crisp icons staggered right-to-left
            for (int i = 0; i < 3; i++) {
                Bitmap bmp = mIcons[i];
                if (bmp == null || bmp.isRecycled()) continue;
                float delay = (2 - i) * 0.14f;
                float sf = Math.max(0f, Math.min(1f, (f - delay) / Math.max(0.2f, 1f - delay)));
                if (sf <= 0.01f) continue;
                float cx = slotCenterX(i, w);
                float dist = Math.min(1f, Math.abs(i - mActivePos));
                int icCol = PixelVolumeMotion.mixColor(mOnAccentColor, INK_PRIMARY, dist);
                mIcon.setColorFilter(new PorterDuffColorFilter(icCol, PorterDuff.Mode.SRC_IN));
                mIcon.setAlpha(Math.round(255f * sf));
                float sz = Math.round(slot * 0.56f) * (0.72f + 0.28f * sf);
                mIconRect.set(cx - sz / 2f, cy - sz / 2f, cx + sz / 2f, cy + sz / 2f);
                c.drawBitmap(bmp, null, mIconRect, mIcon);
            }

            c.restore();
        }

        private int hitSlot(float x) {
            float w = getWidth();
            if (w <= 0f) return -1;
            int idx = (int) Math.floor((x / w) * 3f);
            if (idx < 0) return 0;
            if (idx > 2) return 2;
            return idx;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                mPressedSlot = hitSlot(ev.getX());
                invalidate();
                return true;
            } else if (act == MotionEvent.ACTION_MOVE) {
                int s = hitSlot(ev.getX());
                if (s != mPressedSlot) { mPressedSlot = s; invalidate(); }
                return true;
            } else if (act == MotionEvent.ACTION_UP) {
                int slot = hitSlot(ev.getX());
                mPressedSlot = -1;
                invalidate();
                if (slot >= 0 && slot < 3 && mListener != null) {
                    mListener.onModeSelected(mModes[slot]);
                }
                return true;
            } else if (act == MotionEvent.ACTION_CANCEL) {
                mPressedSlot = -1;
                invalidate();
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    /** Pure-Canvas circular icon button with smooth press, icon-pop, and color transitions. */
    private final class CircleIconBtn extends View {
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mIcon = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF mRect = new RectF();
        private Bitmap mBmp;
        private String mIconKey = "";
        private int mBgColor = SURFACE_PILL;
        private int mIconColor = INK_PRIMARY;
        private int mTargetBg = SURFACE_PILL;
        private int mTargetIcon = INK_PRIMARY;
        private float mIconScale = 1f;
        private float mIconAlpha = 1f;
        private ValueAnimator mColorAnim;
        private ValueAnimator mIconAnim;
        private boolean mPressed = false;

        CircleIconBtn(Context ctx, String iconKey) {
            super(ctx);
            setClickable(true);
            setIcon(iconKey);
            setColors(SURFACE_PILL, INK_PRIMARY);
        }

        void setIcon(String iconKey) {
            mIconKey = iconKey != null ? iconKey : "";
            mBmp = PixelVolumeIcons.get(mIconKey);
            mIconScale = 1f;
            mIconAlpha = 1f;
            invalidate();
        }

        void setIconAnimated(String iconKey) {
            String next = iconKey != null ? iconKey : "";
            if (next.equals(mIconKey)) return;
            mIconKey = next;
            mBmp = PixelVolumeIcons.get(mIconKey);
            if (mIconAnim != null) {
                mIconAnim.cancel();
                mIconAnim = null;
            }
            long dur = PixelVolumeMotion.scaledMs(mCtx, 160L);
            if (dur <= 0L) {
                mIconScale = 1f;
                mIconAlpha = 1f;
                invalidate();
                return;
            }
            mIconScale = 0.72f;
            mIconAlpha = 0.35f;
            mIconAnim = ValueAnimator.ofFloat(0f, 1f);
            mIconAnim.setDuration(dur);
            mIconAnim.setInterpolator(PixelVolumeMotion.emphasizedDecel());
            mIconAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float f = ((Float) a.getAnimatedValue()).floatValue();
                    mIconScale = 0.72f + 0.28f * f;
                    mIconAlpha = 0.35f + 0.65f * f;
                    invalidate();
                }
            });
            mIconAnim.start();
        }

        void setColors(int bgColor, int iconColor) {
            if (mColorAnim != null) { mColorAnim.cancel(); mColorAnim = null; }
            mBgColor = mTargetBg = bgColor;
            mIconColor = mTargetIcon = iconColor;
            mIcon.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
            invalidate();
        }

        void setColorsAnimated(final int bgColor, final int iconColor, long dur) {
            if (bgColor == mTargetBg && iconColor == mTargetIcon) return;
            mTargetBg = bgColor;
            mTargetIcon = iconColor;
            if (mColorAnim != null) { mColorAnim.cancel(); mColorAnim = null; }
            if (dur <= 0L) {
                mBgColor = bgColor;
                mIconColor = iconColor;
                mIcon.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
                invalidate();
                return;
            }
            final int startBg = mBgColor;
            final int startIc = mIconColor;
            mColorAnim = ValueAnimator.ofFloat(0f, 1f);
            mColorAnim.setDuration(dur);
            mColorAnim.setInterpolator(PixelVolumeMotion.emphasizedDecel());
            mColorAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float f = ((Float) a.getAnimatedValue()).floatValue();
                    mBgColor = PixelVolumeMotion.mixColor(startBg, bgColor, f);
                    mIconColor = PixelVolumeMotion.mixColor(startIc, iconColor, f);
                    mIcon.setColorFilter(new PorterDuffColorFilter(mIconColor, PorterDuff.Mode.SRC_IN));
                    invalidate();
                }
            });
            mColorAnim.start();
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
            float inset = mPressed ? dpf(1.5f) : 0f;
            mBg.setColor(mPressed ? PixelVolumeMotion.mixColor(mBgColor, mIconColor, 0.14f) : mBgColor);
            float r = Math.min(w, h) / 2f - inset;
            c.drawCircle(w / 2f, h / 2f, r, mBg);
            if (mBmp != null && !mBmp.isRecycled()) {
                float sz = Math.round(Math.min(w, h) * 0.56f) * mIconScale;
                mIcon.setAlpha(Math.round(255f * mIconAlpha));
                mRect.set(w / 2f - sz / 2f, h / 2f - sz / 2f, w / 2f + sz / 2f, h / 2f + sz / 2f);
                c.drawBitmap(mBmp, null, mRect, mIcon);
            }
        }
    }

    /** Thick full-width vertical rounded pill slider with bottom-anchored dark-ink stream icon. */
    private final class VerticalVolumePillView extends View implements Choreographer.FrameCallback {
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mIcon = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF mRect = new RectF();
        private final RectF mIconRect = new RectF();

        private int mStream = AudioManager.STREAM_MUSIC;
        private int mVol = 7;
        private int mMax = 15;
        private float mVisualFrac = 0.5f;
        private float mTargetFrac = 0.5f;
        private long mLastFrameNs = 0L;
        private boolean mTicking = false;
        private int mAccentColor = 0xFFD0BCFF;
        private int mOnAccentColor = 0xFF381E72;
        private Bitmap mBmp;
        private SliderListener mListener;
        private boolean mIsDragging = false;

        VerticalVolumePillView(Context ctx) {
            super(ctx);
            mTrack.setColor(SURFACE_PILL);
            setColors(mAccentColor, mOnAccentColor);
        }

        void setListener(SliderListener l) { mListener = l; }

        void setIcon(String key) {
            mBmp = PixelVolumeIcons.get(key);
            invalidate();
        }

        void setColors(int accent, int onAccent) {
            mAccentColor = accent;
            mOnAccentColor = onAccent;
            invalidate();
        }

        private void stopTick() {
            if (mTicking) {
                Choreographer.getInstance().removeFrameCallback(this);
                mTicking = false;
            }
            mLastFrameNs = 0L;
        }

        @Override
        protected void onDetachedFromWindow() {
            stopTick();
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!mTicking) return;
            float dt = (mLastFrameNs == 0L) ? 0.016f : (frameTimeNanos - mLastFrameNs) / 1e9f;
            if (dt < 0.008f) dt = 0.008f;
            if (dt > 0.045f) dt = 0.045f;
            mLastFrameNs = frameTimeNanos;
            float scale = PixelVolumeMotion.animScale(mCtx);
            if (scale <= 0.001f || Math.abs(mTargetFrac - mVisualFrac) < 0.0015f) {
                mVisualFrac = mTargetFrac;
                stopTick();
                invalidate();
                return;
            }
            float k = 16f / Math.max(0.2f, scale);
            float alpha = 1f - (float) Math.exp(-k * dt);
            mVisualFrac += (mTargetFrac - mVisualFrac) * alpha;
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }

        void setStreamData(int stream, int vol, int max, String iconKey, boolean animate) {
            mStream = stream;
            mMax = Math.max(1, max);
            mVol = Math.max(0, Math.min(mMax, vol));
            mBmp = PixelVolumeIcons.get(iconKey);
            mTargetFrac = mVol / (float) mMax;
            float scale = PixelVolumeMotion.animScale(mCtx);
            if (!animate || mIsDragging || scale <= 0.001f || Math.abs(mTargetFrac - mVisualFrac) < 0.0015f) {
                stopTick();
                mVisualFrac = mTargetFrac;
                invalidate();
                return;
            }
            if (!mTicking) {
                mTicking = true;
                mLastFrameNs = 0L;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = w / 2f;
            mRect.set(0f, 0f, w, h);
            c.drawRoundRect(mRect, r, r, mTrack);

            float fillH = w + (h - w) * Math.max(0f, Math.min(1f, mVisualFrac));
            boolean muted = (mVol <= 0 && mVisualFrac <= 0.02f);
            mFill.setColor(muted ? OUTLINE_COLOR : mAccentColor);
            mRect.set(0f, h - fillH, w, h);
            c.drawRoundRect(mRect, r, r, mFill);

            if (mBmp != null && !mBmp.isRecycled()) {
                mIcon.setColorFilter(new PorterDuffColorFilter(
                        muted ? INK_SECONDARY : mOnAccentColor, PorterDuff.Mode.SRC_IN));
                float sz = Math.round(w * 0.56f);
                float cx = w / 2f;
                float cy = h - r;
                mIconRect.set(cx - sz / 2f, cy - sz / 2f, cx + sz / 2f, cy + sz / 2f);
                c.drawBitmap(mBmp, null, mIconRect, mIcon);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            int h = getHeight(), w = getWidth();
            if (h <= w) return false;
            if (act == MotionEvent.ACTION_DOWN) {
                mIsDragging = true;
                stopTick();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (mListener != null) mListener.onDragStart();
                updateFromY(ev.getY(), w, h);
                return true;
            } else if (act == MotionEvent.ACTION_MOVE && mIsDragging) {
                updateFromY(ev.getY(), w, h);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                mIsDragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (mListener != null) mListener.onDragEnd();
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void updateFromY(float y, int w, int h) {
            float topY = w / 2f;
            float botY = h - w / 2f;
            float frac = (botY > topY) ? (botY - y) / (botY - topY) : 0f;
            frac = Math.max(0f, Math.min(1f, frac));
            mVisualFrac = frac;
            mTargetFrac = frac;
            int step = Math.round(frac * mMax);
            if (step != mVol) {
                mVol = step;
                if (mListener != null) mListener.onValueChanged(mStream, step);
            }
            invalidate();
        }
    }

    /** Thick full-height horizontal M3 pill slider for the expanded 4-stream Volume Sheet. */
    private final class HorizontalVolumePillView extends View implements Choreographer.FrameCallback {
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mIcon = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF mRect = new RectF();
        private final RectF mIconRect = new RectF();

        private int mStream = AudioManager.STREAM_MUSIC;
        private int mVol = 7;
        private int mMax = 15;
        private float mVisualFrac = 0.5f;
        private float mTargetFrac = 0.5f;
        private long mLastFrameNs = 0L;
        private boolean mTicking = false;
        private int mAccentColor = 0xFFD0BCFF;
        private int mOnAccentColor = 0xFF381E72;
        private Bitmap mBmp;
        private SliderListener mListener;
        private boolean mIsDragging = false;

        HorizontalVolumePillView(Context ctx) {
            super(ctx);
            mTrack.setColor(SURFACE_PILL);
        }

        void setListener(SliderListener l) { mListener = l; }

        void setIcon(String key) {
            mBmp = PixelVolumeIcons.get(key);
            invalidate();
        }

        void setColors(int accent, int onAccent) {
            mAccentColor = accent;
            mOnAccentColor = onAccent;
            invalidate();
        }

        private void stopTick() {
            if (mTicking) {
                Choreographer.getInstance().removeFrameCallback(this);
                mTicking = false;
            }
            mLastFrameNs = 0L;
        }

        @Override
        protected void onDetachedFromWindow() {
            stopTick();
            super.onDetachedFromWindow();
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!mTicking) return;
            float dt = (mLastFrameNs == 0L) ? 0.016f : (frameTimeNanos - mLastFrameNs) / 1e9f;
            if (dt < 0.008f) dt = 0.008f;
            if (dt > 0.045f) dt = 0.045f;
            mLastFrameNs = frameTimeNanos;
            float scale = PixelVolumeMotion.animScale(mCtx);
            if (scale <= 0.001f || Math.abs(mTargetFrac - mVisualFrac) < 0.0015f) {
                mVisualFrac = mTargetFrac;
                stopTick();
                invalidate();
                return;
            }
            float k = 16f / Math.max(0.2f, scale);
            float alpha = 1f - (float) Math.exp(-k * dt);
            mVisualFrac += (mTargetFrac - mVisualFrac) * alpha;
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }

        void setStreamData(int stream, int vol, int max, String iconKey, boolean animate) {
            mStream = stream;
            mMax = Math.max(1, max);
            mVol = Math.max(0, Math.min(mMax, vol));
            mBmp = PixelVolumeIcons.get(iconKey);
            mTargetFrac = mVol / (float) mMax;
            float scale = PixelVolumeMotion.animScale(mCtx);
            if (!animate || mIsDragging || scale <= 0.001f || Math.abs(mTargetFrac - mVisualFrac) < 0.0015f) {
                stopTick();
                mVisualFrac = mTargetFrac;
                invalidate();
                return;
            }
            if (!mTicking) {
                mTicking = true;
                mLastFrameNs = 0L;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h / 2f;
            mRect.set(0f, 0f, w, h);
            c.drawRoundRect(mRect, r, r, mTrack);

            float fillW = h + (w - h) * Math.max(0f, Math.min(1f, mVisualFrac));
            boolean muted = (mVol <= 0 && mVisualFrac <= 0.02f);
            mFill.setColor(muted ? OUTLINE_COLOR : mAccentColor);
            mRect.set(0f, 0f, fillW, h);
            c.drawRoundRect(mRect, r, r, mFill);

            if (mBmp != null && !mBmp.isRecycled()) {
                mIcon.setColorFilter(new PorterDuffColorFilter(
                        muted ? INK_SECONDARY : mOnAccentColor, PorterDuff.Mode.SRC_IN));
                float sz = Math.round(h * 0.58f);
                float cx = fillW - r;
                float cy = h / 2f;
                mIconRect.set(cx - sz / 2f, cy - sz / 2f, cx + sz / 2f, cy + sz / 2f);
                c.drawBitmap(mBmp, null, mIconRect, mIcon);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            int w = getWidth(), h = getHeight();
            if (w <= h) return false;
            if (act == MotionEvent.ACTION_DOWN) {
                mIsDragging = true;
                stopTick();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (mListener != null) mListener.onDragStart();
                updateFromX(ev.getX(), w, h);
                return true;
            } else if (act == MotionEvent.ACTION_MOVE && mIsDragging) {
                updateFromX(ev.getX(), w, h);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                mIsDragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (mListener != null) mListener.onDragEnd();
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void updateFromX(float x, int w, int h) {
            float minX = h / 2f;
            float maxX = w - h / 2f;
            float frac = (maxX > minX) ? (x - minX) / (maxX - minX) : 0f;
            frac = Math.max(0f, Math.min(1f, frac));
            mVisualFrac = frac;
            mTargetFrac = frac;
            int step = Math.round(frac * mMax);
            if (step != mVol) {
                mVol = step;
                if (mListener != null) mListener.onValueChanged(mStream, step);
            }
            invalidate();
        }
    }
}
