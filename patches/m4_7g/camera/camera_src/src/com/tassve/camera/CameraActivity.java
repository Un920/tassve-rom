package com.tassve.camera;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/**
 * Ground-up Pixel Material 3 Camera for 240x320 LDPI (API 19 pure Java).
 * Immersive OLED black chrome, rounded-corner aspect-matched SurfaceView,
 * grid/focus/EV/countdown overlays, smooth mode morph, Quick Settings bottom sheet,
 * and full system intent handling.
 */
public final class CameraActivity extends Activity
        implements SurfaceHolder.Callback, CameraController.Listener {

    private static final int REQ_SETTINGS = 701;

    private static final int STAGE_W = 240;
    private static final int STAGE_H = 320;

    private CameraTheme mTheme;
    private CameraPrefs mPrefs;
    private CameraController mCam;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private boolean mThemeReg;

    // Intent state
    private boolean mCaptureIntent;
    private boolean mVideoCaptureIntent;
    private boolean mLockMode;
    private Uri mExtraOutputUri;
    private byte[] mReviewJpeg;
    private File mReviewVideo;

    private int mMode = CameraPrefs.MODE_PHOTO;
    private boolean mSurfaceReady;
    private int mCountdownLeft;
    private long mRecStartMs;
    private File mLastFile;
    private boolean mLastIsVideo;

    // UI refs
    private FrameLayout mRoot;
    private FrameLayout mStage;
    private FrameLayout mPreviewFrame;
    private SurfaceView mSurfaceView;
    private ViewfinderOverlays.GridOverlayView mGridView;
    private ViewfinderOverlays.FocusEvOverlayView mFocusView;
    private View mFlashVeil;
    private TextView mCountdownText;
    private LinearLayout mQsPill;
    private ImageView mQsIcon;
    private ImageView mQsChev;
    private LinearLayout mStatusChips;
    private LinearLayout mRecPill;
    private View mRecDot;
    private TextView mRecTime;
    private TextView mZoomPill;
    private TextView mErrorText;

    // Bottom dock
    private FrameLayout mModeTrack;
    private View mModeHighlight;
    private TextView mModePhotoLbl;
    private TextView mModeVideoLbl;
    private ViewfinderOverlays.CircularThumbView mThumbView;
    private ImageView mThumbPlaceholder;
    private FrameLayout mThumbWrap;
    private ViewfinderOverlays.ShutterButtonView mShutterBtn;
    private FrameLayout mRightBtn;
    private ImageView mRightIcon;

    // Review overlay for ACTION_IMAGE_CAPTURE / ACTION_VIDEO_CAPTURE
    private FrameLayout mReviewOverlay;
    private ImageView mReviewImage;
    private TextView mReviewUseBtn;

    private QuickSettingsSheet mQsSheet;

    // Gestures
    private ScaleGestureDetector mScaleDetector;
    private boolean mScaling;
    private float mDownX, mDownY;
    private boolean mMoved;
    private int mPinchStartZoom;
    private float mPinchScaleAccum = 1f;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mTheme.refresh(c, i);
            applyThemeLive();
        }
    };

    private final Runnable mRecTick = new Runnable() {
        @Override public void run() {
            if (mCam == null || !mCam.isRecording()) return;
            long sec = Math.max(0L, (System.currentTimeMillis() - mRecStartMs) / 1000L);
            mRecTime.setText(String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L));
            mRecDot.setAlpha((sec % 2 == 0) ? 1f : 0.35f);
            mMain.postDelayed(this, 500L);
        }
    };

    private final Runnable mCountdownTick = new Runnable() {
        @Override public void run() {
            if (mCountdownLeft <= 0) {
                mCountdownText.setVisibility(View.GONE);
                executeCaptureNow();
                return;
            }
            mCountdownText.setText(String.valueOf(mCountdownLeft));
            mCountdownText.setVisibility(View.VISIBLE);
            mCountdownText.setScaleX(1.35f);
            mCountdownText.setScaleY(1.35f);
            mCountdownText.setAlpha(1f);
            long dur = mTheme.ms(320L);
            if (dur > 0) {
                mCountdownText.animate().scaleX(1f).scaleY(1f).setDuration(dur)
                        .setInterpolator(new DecelerateInterpolator(2.0f)).start();
            } else {
                mCountdownText.setScaleX(1f);
                mCountdownText.setScaleY(1f);
            }
            mCountdownLeft--;
            mMain.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mTheme = new CameraTheme(this);
        mPrefs = new CameraPrefs(this);
        mCam = new CameraController(this, mPrefs, this);

        parseIntent(getIntent());
        buildUi();
        applyThemeLive();
        applyBrightness();
        refreshLatestThumbAsync();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        parseIntent(intent);
        updateModeUi(false);
    }

    private void parseIntent(Intent intent) {
        mCaptureIntent = false;
        mVideoCaptureIntent = false;
        mLockMode = false;
        mExtraOutputUri = null;
        if (intent == null) {
            mMode = mPrefs.mode();
            return;
        }
        String action = intent.getAction();
        if (MediaStore.INTENT_ACTION_VIDEO_CAMERA.equals(action)) {
            mMode = CameraPrefs.MODE_VIDEO;
        } else if (MediaStore.ACTION_VIDEO_CAPTURE.equals(action)) {
            mMode = CameraPrefs.MODE_VIDEO;
            mCaptureIntent = true;
            mVideoCaptureIntent = true;
            mLockMode = true;
            mExtraOutputUri = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT);
        } else if (MediaStore.ACTION_IMAGE_CAPTURE.equals(action)) {
            mMode = CameraPrefs.MODE_PHOTO;
            mCaptureIntent = true;
            mLockMode = true;
            mExtraOutputUri = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT);
        } else if (MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA.equals(action)) {
            mMode = CameraPrefs.MODE_PHOTO;
        } else {
            mMode = mPrefs.mode();
        }
    }

    private void buildUi() {
        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(CameraTheme.OLED);

        // Full-screen 3:4 viewfinder stage (edge-to-edge 240x320)
        mStage = new FrameLayout(this);
        FrameLayout.LayoutParams stageLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        mRoot.addView(mStage, stageLp);

        // Full-bleed aspect-matched preview container
        mPreviewFrame = new FrameLayout(this);
        mPreviewFrame.setBackgroundColor(CameraTheme.OLED);
        mStage.addView(mPreviewFrame, new FrameLayout.LayoutParams(
                STAGE_W, STAGE_H, Gravity.CENTER));

        mSurfaceView = new SurfaceView(this);
        mSurfaceView.getHolder().addCallback(this);
        mPreviewFrame.addView(mSurfaceView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mGridView = new ViewfinderOverlays.GridOverlayView(this);
        mGridView.setMode(mPrefs.gridMode());
        mPreviewFrame.addView(mGridView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mFocusView = new ViewfinderOverlays.FocusEvOverlayView(this);
        mPreviewFrame.addView(mFocusView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Flash blink / camera switch fade veil
        mFlashVeil = new View(this);
        mFlashVeil.setBackgroundColor(Color.BLACK);
        mFlashVeil.setAlpha(0f);
        mFlashVeil.setVisibility(View.GONE);
        mPreviewFrame.addView(mFlashVeil, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Countdown text overlay
        mCountdownText = mTheme.label(this, "", 56f, Color.WHITE, true);
        mCountdownText.setGravity(Gravity.CENTER);
        mCountdownText.setShadowLayer(8f, 0f, 2f, 0xCC000000);
        mCountdownText.setVisibility(View.GONE);
        mPreviewFrame.addView(mCountdownText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Error fallback label
        mErrorText = mTheme.label(this, "", 11f, CameraTheme.INK2, false);
        mErrorText.setGravity(Gravity.CENTER);
        mErrorText.setPadding(16, 16, 16, 16);
        mErrorText.setVisibility(View.GONE);
        mStage.addView(mErrorText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top minimal floating bar over subtle top scrim
        View topScrim = new View(this);
        topScrim.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x88000000, 0x00000000}));
        mStage.addView(topScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 54, Gravity.TOP));

        FrameLayout topBar = new FrameLayout(this);
        topBar.setPadding(8, CameraTheme.STATUS_PAD + 4, 8, 0);
        mQsPill = new LinearLayout(this);
        mQsPill.setOrientation(LinearLayout.HORIZONTAL);
        mQsPill.setGravity(Gravity.CENTER_VERTICAL);
        mQsPill.setPadding(7, 4, 5, 4);
        mQsPill.setBackground(CameraTheme.pressable(CameraTheme.PILL_GLASS, 0xCC33303C, 12f));
        mQsIcon = mTheme.icon(this, R.drawable.ic_tune, Color.WHITE);
        mQsPill.addView(mQsIcon, new LinearLayout.LayoutParams(13, 13));
        mQsChev = mTheme.icon(this, R.drawable.ic_chevron_down, Color.WHITE);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(12, 12);
        chLp.leftMargin = 1;
        mQsPill.addView(mQsChev, chLp);
        mQsPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!mCam.isRecording()) mQsSheet.show(mCam.caps(), mMode);
            }
        });
        topBar.addView(mQsPill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.CENTER_VERTICAL));

        mStatusChips = new LinearLayout(this);
        mStatusChips.setOrientation(LinearLayout.HORIZONTAL);
        mStatusChips.setGravity(Gravity.CENTER_VERTICAL);
        topBar.addView(mStatusChips, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        // Recording red elapsed-time pill
        mRecPill = new LinearLayout(this);
        mRecPill.setOrientation(LinearLayout.HORIZONTAL);
        mRecPill.setGravity(Gravity.CENTER_VERTICAL);
        mRecPill.setPadding(8, 3, 8, 3);
        mRecPill.setBackground(CameraTheme.roundRect(CameraTheme.RED_REC, 12f));
        mRecPill.setVisibility(View.GONE);
        mRecDot = new View(this);
        mRecDot.setBackground(CameraTheme.roundRect(Color.WHITE, 3f));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(5, 5);
        dotLp.rightMargin = 4;
        mRecPill.addView(mRecDot, dotLp);
        mRecTime = mTheme.label(this, "00:00", 9.8f, Color.WHITE, true);
        mRecPill.addView(mRecTime);
        topBar.addView(mRecPill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        mStage.addView(topBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Floating zoom pill
        mZoomPill = mTheme.label(this, "1.0x", 9.8f, Color.WHITE, true);
        mZoomPill.setPadding(9, 3, 9, 3);
        mZoomPill.setBackground(CameraTheme.pressable(CameraTheme.PILL_GLASS, 0xCC33303C, 12f));
        mZoomPill.setVisibility(View.GONE);
        mZoomPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleQuickZoom(); }
        });
        FrameLayout.LayoutParams zLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        zLp.bottomMargin = 98;
        mStage.addView(mZoomPill, zLp);

        // Viewfinder touch router (tap focus, EV drag, pinch zoom, pull-down QS, swipe mode)
        setupViewfinderGestures();

        // Bottom Pixel dock floating over translucent scrim gradient
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setGravity(Gravity.CENTER_HORIZONTAL);
        dock.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x99000000, 0xD8000000}));
        dock.setPadding(12, 4, 12, 8);

        // Mode switcher pill row
        mModeTrack = new FrameLayout(this);
        mModeTrack.setBackground(CameraTheme.roundRect(0x99151419, 12f));
        mModeHighlight = new View(this);
        mModeHighlight.setBackground(CameraTheme.roundRect(CameraTheme.PILL, 10f));
        FrameLayout.LayoutParams hlLp = new FrameLayout.LayoutParams(54, 20, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        hlLp.leftMargin = 2;
        mModeTrack.addView(mModeHighlight, hlLp);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        mModePhotoLbl = mTheme.label(this, "Photo", 9.8f, Color.WHITE, true);
        mModePhotoLbl.setGravity(Gravity.CENTER);
        mModePhotoLbl.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchMode(CameraPrefs.MODE_PHOTO); }
        });
        modeRow.addView(mModePhotoLbl, new LinearLayout.LayoutParams(58, 24));

        mModeVideoLbl = mTheme.label(this, "Video", 9.8f, CameraTheme.INK2, true);
        mModeVideoLbl.setGravity(Gravity.CENTER);
        mModeVideoLbl.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchMode(CameraPrefs.MODE_VIDEO); }
        });
        modeRow.addView(mModeVideoLbl, new LinearLayout.LayoutParams(58, 24));
        mModeTrack.addView(modeRow);

        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(116, 24);
        mtLp.bottomMargin = 4;
        dock.addView(mModeTrack, mtLp);

        // Shutter row: [Thumb] --- [Shutter] --- [Flip/Settings]
        FrameLayout shutterRow = new FrameLayout(this);
        mThumbWrap = new FrameLayout(this);
        mThumbView = new ViewfinderOverlays.CircularThumbView(this);
        mThumbWrap.addView(mThumbView, new FrameLayout.LayoutParams(38, 38));
        mThumbPlaceholder = mTheme.icon(this, R.drawable.ic_gallery_placeholder, CameraTheme.INK2);
        mThumbPlaceholder.setPadding(10, 10, 10, 10);
        mThumbWrap.addView(mThumbPlaceholder, new FrameLayout.LayoutParams(38, 38));
        mThumbWrap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openGallery(); }
        });
        shutterRow.addView(mThumbWrap, new FrameLayout.LayoutParams(
                38, 38, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        mShutterBtn = new ViewfinderOverlays.ShutterButtonView(this);
        mShutterBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onShutterClicked(); }
        });
        shutterRow.addView(mShutterBtn, new FrameLayout.LayoutParams(
                54, 54, Gravity.CENTER));

        mRightBtn = new FrameLayout(this);
        mRightBtn.setBackground(CameraTheme.pressable(0xB82B2933, 0xCC3A3746, 19f));
        mRightIcon = mTheme.icon(this, R.drawable.ic_tune, Color.WHITE);
        mRightIcon.setPadding(9, 9, 9, 9);
        mRightBtn.addView(mRightIcon, new FrameLayout.LayoutParams(38, 38));
        mRightBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onRightButtonClicked(); }
        });
        shutterRow.addView(mRightBtn, new FrameLayout.LayoutParams(
                38, 38, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        dock.addView(shutterRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 58));

        mRoot.addView(dock, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 94, Gravity.BOTTOM));

        // Capture intent review overlay
        buildReviewOverlay();

        // Quick Settings bottom sheet overlay
        mQsSheet = new QuickSettingsSheet(this, mTheme, mPrefs, new QuickSettingsSheet.Callbacks() {
            @Override public void onSettingChanged() {
                mGridView.setMode(mPrefs.gridMode());
                if (mPrefs.saveLocation()) mCam.startLocationUpdates();
                else mCam.stopLocationUpdates();
                mCam.applyAllParameters(mMode);
                updatePreviewBounds();
                updateStatusChips();
            }
            @Override public void onMoreSettings() {
                Intent i = new Intent(CameraActivity.this, CameraSettingsActivity.class);
                i.putExtra("camera_id", mCam.caps().cameraId);
                startActivityForResult(i, REQ_SETTINGS);
                if (mTheme.animScale > 0f) {
                    overridePendingTransition(android.R.anim.slide_in_left, android.R.anim.fade_out);
                }
            }
            @Override public void onSheetStateChanged(boolean open) {
                if (open) {
                    mCam.stopPreviewSafe();
                } else if (mSurfaceReady && mCam.isOpen() && !mCam.isRecording()) {
                    mCam.startPreviewSafe();
                }
            }
        });
        mRoot.addView(mQsSheet.view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(mRoot);
        updateModeUi(false);
        updateStatusChips();
    }

    private void buildReviewOverlay() {
        mReviewOverlay = new FrameLayout(this);
        mReviewOverlay.setBackgroundColor(CameraTheme.OLED);
        mReviewOverlay.setVisibility(View.GONE);
        mReviewImage = new ImageView(this);
        mReviewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mReviewOverlay.addView(mReviewImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(16, 12, 16, 16);
        bar.setBackgroundColor(0xB8000000);

        TextView retake = mTheme.label(this, "Retake", 11f, CameraTheme.INK, true);
        retake.setGravity(Gravity.CENTER);
        retake.setPadding(18, 9, 18, 9);
        retake.setBackground(CameraTheme.pressable(CameraTheme.PILL, 0xFF3A3746, 18f));
        retake.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mReviewJpeg = null;
                mReviewVideo = null;
                mReviewOverlay.setVisibility(View.GONE);
                mCam.startPreviewSafe();
            }
        });
        bar.addView(retake, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View sp = new View(this);
        bar.addView(sp, new LinearLayout.LayoutParams(10, 1));

        mReviewUseBtn = mTheme.label(this, "Use", 11f, mTheme.accentOn, true);
        mReviewUseBtn.setGravity(Gravity.CENTER);
        mReviewUseBtn.setPadding(18, 9, 18, 9);
        mReviewUseBtn.setBackground(CameraTheme.pressable(mTheme.accent,
                CameraTheme.blend(mTheme.accent, Color.BLACK, 0.16f), 18f));
        mReviewUseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finishWithCaptureResult(); }
        });
        bar.addView(mReviewUseBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mReviewOverlay.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        mRoot.addView(mReviewOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void setupViewfinderGestures() {
        mScaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                mScaling = true;
                mPinchStartZoom = mCam.zoomIndex();
                mPinchScaleAccum = 1f;
                return true;
            }
            @Override public boolean onScale(ScaleGestureDetector d) {
                if (!mCam.caps().zoomSupported) return false;
                mPinchScaleAccum *= d.getScaleFactor();
                int delta = Math.round((mPinchScaleAccum - 1f) * mCam.caps().maxZoom * 0.7f);
                mCam.setZoomIndex(mPinchStartZoom + delta);
                updateZoomPill(true);
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector d) {
                mScaling = false;
            }
        });

        mStage.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (mQsSheet.isOpen() || mReviewOverlay.getVisibility() == View.VISIBLE) return false;
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && ev.getY() > STAGE_H - 94) {
                    return false;
                }
                // Route EV slider drag first (translated into mPreviewFrame coords)
                MotionEvent pfEv = MotionEvent.obtain(ev);
                pfEv.offsetLocation(-mPreviewFrame.getLeft(), -mPreviewFrame.getTop());
                boolean handledEv = mFocusView.handleEvTouch(pfEv);
                pfEv.recycle();
                if (handledEv) return true;

                mScaleDetector.onTouchEvent(ev);
                if (mScaling) return true;

                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    mDownX = ev.getX();
                    mDownY = ev.getY();
                    mMoved = false;
                    return true;
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getX() - mDownX;
                    float dy = ev.getY() - mDownY;
                    if (Math.abs(dx) > 10f || Math.abs(dy) > 10f) mMoved = true;
                    return true;
                } else if (a == MotionEvent.ACTION_UP) {
                    float dx = ev.getX() - mDownX;
                    float dy = ev.getY() - mDownY;
                    if (!mMoved) {
                        float lx = ev.getX() - mPreviewFrame.getLeft();
                        float ly = ev.getY() - mPreviewFrame.getTop();
                        if (lx >= 0 && lx <= mPreviewFrame.getWidth()
                                && ly >= 0 && ly <= mPreviewFrame.getHeight()) {
                            mFocusView.showFocusAt(lx, ly);
                            mCam.focusAt(lx / Math.max(1f, mPreviewFrame.getWidth()),
                                    ly / Math.max(1f, mPreviewFrame.getHeight()));
                        }
                    } else if (dy > 42f && Math.abs(dy) > Math.abs(dx) && !mCam.isRecording()) {
                        mQsSheet.show(mCam.caps(), mMode);
                    } else if (Math.abs(dx) > 46f && Math.abs(dx) > Math.abs(dy) && !mLockMode && !mCam.isRecording()) {
                        if (dx < 0 && mMode == CameraPrefs.MODE_PHOTO) switchMode(CameraPrefs.MODE_VIDEO);
                        else if (dx > 0 && mMode == CameraPrefs.MODE_VIDEO) switchMode(CameraPrefs.MODE_PHOTO);
                    }
                    return true;
                }
                return false;
            }
        });
    }

    private void applyThemeLive() {
        mFocusView.syncTheme(mTheme.accent, mTheme.animScale);
        mShutterBtn.setAnimScale(mTheme.animScale);
        mModeHighlight.setBackground(CameraTheme.roundRect(mTheme.containerColor(), 10f));
        mReviewUseBtn.setTextColor(mTheme.accentOn);
        mReviewUseBtn.setBackground(CameraTheme.pressable(mTheme.accent,
                CameraTheme.blend(mTheme.accent, Color.BLACK, 0.16f), 18f));
        updateModeUi(false);
        updateStatusChips();
        updateZoomPill(false);
        mQsSheet.syncTheme();
    }

    private void applyBrightness() {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = mPrefs.keepBright() ? 1.0f : -1.0f;
        getWindow().setAttributes(lp);
    }

    private void switchMode(int next) {
        if (mLockMode || mMode == next || mCam.isRecording()) return;
        cancelCountdown();
        mMode = next;
        mPrefs.setMode(next);
        fadeVeilPulse();
        mCam.applyAllParameters(mMode);
        updatePreviewBounds();
        updateModeUi(true);
        updateStatusChips();
    }

    private void updateModeUi(boolean animate) {
        boolean isVid = (mMode == CameraPrefs.MODE_VIDEO);
        mModeTrack.setVisibility(mLockMode ? View.GONE : View.VISIBLE);
        mShutterBtn.setVideoMode(isVid, animate);
        mModePhotoLbl.setTextColor(isVid ? CameraTheme.INK2 : mTheme.accent);
        mModeVideoLbl.setTextColor(isVid ? mTheme.accent : CameraTheme.INK2);
        float targetX = isVid ? 58f : 0f;
        long dur = animate ? mTheme.ms(210L) : 0L;
        if (dur > 0) {
            mModeHighlight.animate().translationX(targetX).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        } else {
            mModeHighlight.setTranslationX(targetX);
        }
        mThumbWrap.setVisibility(mCaptureIntent ? View.INVISIBLE : View.VISIBLE);
    }

    private void updateRightButton() {
        boolean canFlip = mCam.caps().canFlip;
        mRightIcon.setImageResource(canFlip ? R.drawable.ic_flip_camera : R.drawable.ic_tune);
        mRightIcon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
    }

    private void onRightButtonClicked() {
        if (mCam.isRecording()) return;
        if (mCam.caps().canFlip) {
            long dur = mTheme.ms(280L);
            if (dur > 0) {
                mRightIcon.animate().rotationBy(180f).setDuration(dur)
                        .setInterpolator(new DecelerateInterpolator(2.0f)).start();
            }
            fadeVeilPulse();
            int nextId = (mCam.caps().cameraId + 1) % mCam.caps().numCameras;
            mCam.open(nextId, mMode);
        } else {
            mQsSheet.show(mCam.caps(), mMode);
        }
    }

    private void onShutterClicked() {
        if (!mCam.isOpen()) return;
        if (mMode == CameraPrefs.MODE_VIDEO) {
            if (mCam.isRecording()) {
                mCam.stopVideoRecording(true);
            } else {
                mCam.startVideoRecording(mExtraOutputUri);
            }
            return;
        }
        // Photo mode: cancel running countdown if tapped again
        if (mCountdownLeft > 0) {
            cancelCountdown();
            return;
        }
        int timer = mPrefs.timerSec();
        if (timer > 0) {
            mCountdownLeft = timer;
            mMain.post(mCountdownTick);
        } else {
            executeCaptureNow();
        }
    }

    private void executeCaptureNow() {
        blinkCaptureFlash();
        boolean resumeAfter = !mCaptureIntent;
        mCam.capturePhoto(resumeAfter, mCaptureIntent ? mExtraOutputUri : null);
    }

    private void cancelCountdown() {
        mMain.removeCallbacks(mCountdownTick);
        mCountdownLeft = 0;
        mCountdownText.setVisibility(View.GONE);
    }

    private void blinkCaptureFlash() {
        long dur = Math.max(90L, mTheme.ms(180L));
        mFlashVeil.animate().cancel();
        mFlashVeil.setBackgroundColor(Color.WHITE);
        mFlashVeil.setAlpha(0.72f);
        mFlashVeil.setVisibility(View.VISIBLE);
        mFlashVeil.animate().alpha(0f).setDuration(dur)
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator a) {
                        mFlashVeil.animate().setListener(null);
                        mFlashVeil.setVisibility(View.GONE);
                    }
                }).start();
    }

    private void fadeVeilPulse() {
        long dur = mTheme.ms(160L);
        if (dur <= 0) return;
        mFlashVeil.animate().cancel();
        mFlashVeil.setBackgroundColor(Color.BLACK);
        mFlashVeil.setAlpha(0.68f);
        mFlashVeil.setVisibility(View.VISIBLE);
        mFlashVeil.animate().alpha(0f).setDuration(dur)
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator a) {
                        mFlashVeil.animate().setListener(null);
                        mFlashVeil.setVisibility(View.GONE);
                    }
                }).start();
    }

    private void cycleQuickZoom() {
        CameraController.CameraCapabilities c = mCam.caps();
        if (!c.zoomSupported || c.maxZoom <= 0) return;
        float cur = c.zoomRatioForIndex(mCam.zoomIndex());
        int target = 0;
        if (cur < 1.5f) {
            target = findZoomIndexForRatio(c, 2.0f);
        } else if (cur < 2.8f && c.zoomRatioForIndex(c.maxZoom) >= 3.0f) {
            target = c.maxZoom;
        }
        mCam.setZoomIndex(target);
        updateZoomPill(true);
    }

    private static int findZoomIndexForRatio(CameraController.CameraCapabilities c, float want) {
        int best = 0;
        float diff = Float.MAX_VALUE;
        for (int i = 0; i < c.zoomRatios.size(); i++) {
            float d = Math.abs(c.zoomRatios.get(i) / 100f - want);
            if (d < diff) { diff = d; best = i; }
        }
        return best;
    }

    private void updateZoomPill(boolean pop) {
        CameraController.CameraCapabilities c = mCam.caps();
        if (!c.zoomSupported || c.maxZoom <= 0) {
            mZoomPill.setVisibility(View.GONE);
            return;
        }
        float ratio = c.zoomRatioForIndex(mCam.zoomIndex());
        mZoomPill.setText(String.format(Locale.US, "%.1fx", ratio));
        mZoomPill.setTextColor(ratio > 1.05f ? mTheme.accent : Color.WHITE);
        mZoomPill.setVisibility(View.VISIBLE);
        if (pop && mTheme.animScale > 0f) {
            mZoomPill.animate().cancel();
            mZoomPill.setScaleX(1.12f);
            mZoomPill.setScaleY(1.12f);
            mZoomPill.animate().scaleX(1f).scaleY(1f).setDuration(mTheme.ms(140L)).start();
        }
    }

    private void updateStatusChips() {
        mStatusChips.removeAllViews();
        if (mCam.isRecording()) return;
        CameraController.CameraCapabilities c = mCam.caps();
        if (mPrefs.timerSec() > 0) {
            addStatusChip(mPrefs.timerSec() + "s", mTheme.accent);
        }
        if (mPrefs.saveLocation()) {
            addStatusChip("GPS", mCam.hasLocationFix() ? mTheme.accent : CameraTheme.INK2);
        }
        if (c.hasFlash && !"off".equals(mPrefs.flashMode())) {
            addStatusChip("on".equals(mPrefs.flashMode()) ? "FLASH" : "A", Color.WHITE);
        }
        if (c.hasEv && mCam.evIndex() != 0) {
            float ev = mCam.evIndex() * c.evStep;
            addStatusChip(String.format(Locale.US, "%+.1f", ev), mTheme.accent);
        }
    }

    private void addStatusChip(String text, int color) {
        TextView tv = mTheme.label(this, text, 8.8f, color, true);
        tv.setPadding(6, 2, 6, 2);
        tv.setBackground(CameraTheme.roundRect(CameraTheme.PILL_GLASS, 9f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = 3;
        mStatusChips.addView(tv, lp);
    }

    private void updatePreviewBounds() {
        int[] disp = mCam.displayedPreviewSize();
        float ar = disp[0] / (float) Math.max(1, disp[1]);
        int w = STAGE_W;
        int h = Math.round(w / ar);
        if (h > STAGE_H) {
            h = STAGE_H;
            w = Math.round(h * ar);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.CENTER);
        mPreviewFrame.setLayoutParams(lp);
    }

    private void refreshLatestThumbAsync() {
        new Thread(new Runnable() {
            @Override public void run() {
                final CameraController.LatestMedia lm = CameraController.findLatestDcimMedia(CameraActivity.this);
                mMain.post(new Runnable() {
                    @Override public void run() {
                        if (lm != null && lm.thumb != null) {
                            mLastFile = lm.file;
                            mLastIsVideo = lm.isVideo;
                            mThumbView.setBitmap(lm.thumb);
                            mThumbPlaceholder.setVisibility(View.GONE);
                        } else {
                            mThumbPlaceholder.setVisibility(View.VISIBLE);
                        }
                    }
                });
            }
        }).start();
    }

    private void animateThumbPop(Bitmap thumb) {
        if (thumb != null) {
            mThumbView.setBitmap(thumb);
            mThumbPlaceholder.setVisibility(View.GONE);
        }
        long dur = mTheme.ms(260L);
        if (dur <= 0) return;
        mThumbWrap.setScaleX(0.6f);
        mThumbWrap.setScaleY(0.6f);
        mThumbWrap.animate().scaleX(1f).scaleY(1f).setDuration(dur)
                .setInterpolator(new OvershootInterpolator(2.0f)).start();
    }

    private void openGallery() {
        try {
            if (mLastFile != null && mLastFile.exists()) {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setClassName("com.tassve.gallery", "com.tassve.gallery.ViewerActivity");
                i.setDataAndType(Uri.fromFile(mLastFile), mLastIsVideo ? "video/mp4" : "image/jpeg");
                startActivity(i);
                return;
            }
            Intent g = new Intent();
            g.setClassName("com.tassve.gallery", "com.tassve.gallery.GalleryActivity");
            startActivity(g);
        } catch (Throwable t) {
            try {
                Intent fb = new Intent(Intent.ACTION_VIEW);
                fb.setType("image/*");
                startActivity(fb);
            } catch (Throwable ignored) {
                Toast.makeText(this, "Gallery unavailable", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void finishWithCaptureResult() {
        Intent res = new Intent();
        if (mVideoCaptureIntent && mReviewVideo != null) {
            res.setData(Uri.fromFile(mReviewVideo));
            setResult(RESULT_OK, res);
        } else if (mExtraOutputUri != null) {
            setResult(RESULT_OK);
        } else if (mReviewJpeg != null) {
            Bitmap mini = CameraController.makeIntentThumb(mReviewJpeg, 220);
            if (mini != null) res.putExtra("data", mini);
            setResult(RESULT_OK, res);
        } else {
            setResult(RESULT_CANCELED);
        }
        finish();
    }

    // --- CameraController.Listener ---

    @Override
    public void onCameraOpened(CameraController.CameraCapabilities caps) {
        mErrorText.setVisibility(View.GONE);
        mFocusView.setEvRange(caps.hasEv, caps.minEv, caps.maxEv, mCam.evIndex(),
                new ViewfinderOverlays.FocusEvOverlayView.EvCallback() {
                    @Override public void onEvChanged(int evIndex) {
                        mCam.setEvIndex(evIndex);
                        updateStatusChips();
                    }
                });
        updatePreviewBounds();
        updateRightButton();
        updateZoomPill(false);
        updateStatusChips();
    }

    @Override
    public void onCameraError(String msg) {
        mErrorText.setText(msg);
        mErrorText.setVisibility(View.VISIBLE);
    }

    @Override
    public void onFocusResult(boolean success) {
        mFocusView.setFocusResult(success);
    }

    @Override
    public void onLocationStateChanged(boolean hasFix) {
        updateStatusChips();
    }

    @Override
    public void onPhotoSaved(File file, byte[] jpeg, Bitmap thumb) {
        if (mCaptureIntent) {
            mReviewJpeg = jpeg;
            Bitmap prev = CameraController.makeIntentThumb(jpeg, 320);
            if (prev != null) mReviewImage.setImageBitmap(prev);
            mReviewOverlay.setVisibility(View.VISIBLE);
            return;
        }
        if (file != null) {
            mLastFile = file;
            mLastIsVideo = false;
        }
        animateThumbPop(thumb);
    }

    @Override
    public void onPhotoFailed(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onVideoStarted(File file) {
        mRecStartMs = System.currentTimeMillis();
        mRecTime.setText("00:00");
        mRecPill.setVisibility(View.VISIBLE);
        mQsPill.setVisibility(View.INVISIBLE);
        mStatusChips.setVisibility(View.INVISIBLE);
        mModeTrack.setVisibility(View.INVISIBLE);
        mRightBtn.setVisibility(View.INVISIBLE);
        mShutterBtn.setRecording(true, true);
        mMain.post(mRecTick);
    }

    @Override
    public void onVideoStopped(File file, Bitmap thumb) {
        mMain.removeCallbacks(mRecTick);
        mRecPill.setVisibility(View.GONE);
        mQsPill.setVisibility(View.VISIBLE);
        mStatusChips.setVisibility(View.VISIBLE);
        mModeTrack.setVisibility(mLockMode ? View.GONE : View.VISIBLE);
        mRightBtn.setVisibility(View.VISIBLE);
        mShutterBtn.setRecording(false, true);
        updateStatusChips();
        if (mVideoCaptureIntent && file != null) {
            mReviewVideo = file;
            if (thumb != null) mReviewImage.setImageBitmap(thumb);
            mReviewOverlay.setVisibility(View.VISIBLE);
            return;
        }
        if (file != null) {
            mLastFile = file;
            mLastIsVideo = true;
            animateThumbPop(thumb);
        }
    }

    @Override
    public void onVideoFailed(String msg) {
        mMain.removeCallbacks(mRecTick);
        mRecPill.setVisibility(View.GONE);
        mQsPill.setVisibility(View.VISIBLE);
        mStatusChips.setVisibility(View.VISIBLE);
        mModeTrack.setVisibility(mLockMode ? View.GONE : View.VISIBLE);
        mRightBtn.setVisibility(View.VISIBLE);
        mShutterBtn.setRecording(false, true);
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // --- SurfaceHolder.Callback ---

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        mSurfaceReady = true;
        mCam.setSurfaceHolder(holder);
        if (!mCam.isOpen()) {
            mCam.open(mPrefs.cameraId(), mMode);
        } else {
            mCam.startPreviewSafe();
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        mCam.setSurfaceHolder(holder);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        mSurfaceReady = false;
        mCam.release();
    }

    // --- Lifecycle & Keys ---

    @Override
    protected void onResume() {
        super.onResume();
        if (!mThemeReg) {
            registerReceiver(mThemeRx, new IntentFilter(CameraTheme.ACTION_THEME));
            mThemeReg = true;
        }
        mTheme.refresh(this, null);
        applyThemeLive();
        applyBrightness();
        mGridView.setMode(mPrefs.gridMode());
        if (mPrefs.saveLocation()) mCam.startLocationUpdates();
        else mCam.stopLocationUpdates();
        if (mSurfaceReady && !mCam.isOpen()) {
            mCam.open(mPrefs.cameraId(), mMode);
        } else if (mCam.isOpen()) {
            mCam.applyAllParameters(mMode);
            updatePreviewBounds();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelCountdown();
        if (mThemeReg) {
            try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {}
            mThemeReg = false;
        }
        mCam.release();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mMain.removeCallbacksAndMessages(null);
        mCam.shutdown();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SETTINGS) {
            applyBrightness();
            mGridView.setMode(mPrefs.gridMode());
            if (mPrefs.saveLocation()) mCam.startLocationUpdates();
            else mCam.stopLocationUpdates();
            if (mCam.isOpen()) {
                mCam.applyAllParameters(mMode);
                updatePreviewBounds();
            }
            updateStatusChips();
        }
    }

    @Override
    public void onBackPressed() {
        if (mQsSheet.isOpen()) {
            mQsSheet.hide();
        } else if (mReviewOverlay.getVisibility() == View.VISIBLE) {
            mReviewOverlay.setVisibility(View.GONE);
            mCam.startPreviewSafe();
        } else if (mCam.isRecording()) {
            mCam.stopVideoRecording(true);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            int action = mPrefs.volumeAction();
            if (action == CameraPrefs.VOL_SHUTTER) {
                if (event.getRepeatCount() == 0) onShutterClicked();
                return true;
            } else if (action == CameraPrefs.VOL_ZOOM && mCam.caps().zoomSupported) {
                int step = Math.max(1, mCam.caps().maxZoom / 10);
                int next = mCam.zoomIndex() + (keyCode == KeyEvent.KEYCODE_VOLUME_UP ? step : -step);
                mCam.setZoomIndex(next);
                updateZoomPill(true);
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }
}
