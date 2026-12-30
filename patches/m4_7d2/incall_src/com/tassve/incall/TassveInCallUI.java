package com.tassve.incall;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.incallui.AnswerFragment;
import com.android.incallui.CallCommandClient;

import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * TassVE 1:1 Pixel Material 3 Expressive In-Call & Incoming Call UI controller.
 * Attached as a clean pure-Java overlay on top of KitKat's InCallActivity (@id/main),
 * keeping 100% of real telephony/RIL/audio/DTMF/hold/swap/add/merge logic intact
 * underneath by forwarding clicks directly to KitKat's original views/fragments.
 */
public final class TassveInCallUI {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF24222D;
    private static final int PILL_PRS = 0xFF393548;
    private static final int END_RED = 0xFFD93025; // Google Phone v250 0x7f060098
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int[] AVATAR_PAL = { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B, 0xFFF2B8D4, 0xFFD0BCFF };

    private static WeakReference<TassveInCallUI> sInst = new WeakReference<TassveInCallUI>(null);

    private final Activity mAct;
    private final String mPkg;
    private final Resources mRes;
    private final Typeface mBold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
    private final StringBuilder mDtmfBuf = new StringBuilder();

    private AnswerFragment mAnswerFrag;
    private FrameLayout mOverlay;
    private View mHaloOuter, mHaloInner;
    private FrameLayout mAvatarCircle;
    private ImageView mAvatarPhoto, mAvatarGlyph;
    private TextView mStatusView, mTimerPill, mNameView, mNumberView, mDtmfDigits;
    private LinearLayout mActiveControls, mIncomingControls, mMoreSheet, mDtmfSheet;
    private FrameLayout mMoreOverlay, mDtmfOverlay;
    private View mMoreScrim, mDtmfScrim;
    private TassveMorphPill mBtnKeypad, mBtnMute, mBtnSpeaker, mBtnMore, mBtnEnd;
    private TassveIncomingSwipeView mSwipeView;
    private HorizontalScrollView mDtmfScroll;
    private TextView mLblMute, mLblSpeaker;

    private Bitmap mBmpKeypad, mBmpMute, mBmpMuteOn, mBmpSpeaker, mBmpSpeakerOn;
    private Bitmap mBmpHold, mBmpAdd, mBmpSwap, mBmpMerge, mBmpMore, mBmpEnd, mBmpAnswer;
    private Bitmap mBmpPerson, mBmpClose, mBmpBt, mBmpMsg, mBmpChevL, mBmpChevR;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mReg = false;
    private boolean mIncoming = false;
    private boolean mDialpadOpen = false;
    private boolean mMoreOpen = false;
    private boolean mMuted = false;
    private boolean mHeld = false;
    private boolean mSpeaker = false;
    private boolean mBtActive = false;
    private String mBtDeviceName = "";
    private TextView mMoreHoldLbl, mMoreBtTitle, mMoreBtSub;
    private ImageView mMoreBtIcon, mMoreHoldIcon;
    private LinearLayout mMoreBtRow, mMoreHoldRow;
    private String mCurrentName = "";
    private String mCurrentNum = "";
    private ValueAnimator mPulseAnim;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadTheme(i);
            applyTheme();
        }
    };

    private TassveInCallUI(Activity act) {
        mAct = act;
        mPkg = act.getPackageName();
        mRes = act.getResources();
        loadBitmaps();
        loadTheme(null);
        buildOverlay();
        applyTheme();
        attachToActivity();
    }

    // --- Static hooks called from minimal smali edits ---

    public static void attach(Activity act) {
        if (act == null) return;
        try {
            TassveInCallUI prev = sInst.get();
            if (prev != null && prev.mAct == act) return;
            sInst = new WeakReference<TassveInCallUI>(new TassveInCallUI(act));
        } catch (Throwable ignored) {}
    }

    public static void onResume(Activity act) {
        TassveInCallUI ui = sInst.get();
        if (ui != null && ui.mAct == act) ui.handleResume();
    }

    public static void onPause(Activity act) {
        TassveInCallUI ui = sInst.get();
        if (ui != null && ui.mAct == act) ui.handlePause();
    }

    public static void onDestroy(Activity act) {
        TassveInCallUI ui = sInst.get();
        if (ui != null && ui.mAct == act) {
            ui.handleDestroy();
            sInst = new WeakReference<TassveInCallUI>(null);
        }
    }

    /** Accessibility hardware key handler (Volume Up/Down answers, Power declines/ends ringing call). */
    public static boolean onKeyDown(Activity act, int keyCode) {
        TassveInCallUI ui = sInst.get();
        if (ui == null || ui.mAct != act || !ui.mIncoming || ui.mAnswerFrag == null) return false;
        try {
            ContentResolver cr = act.getContentResolver();
            if (keyCode == 24 || keyCode == 25) { // KEYCODE_VOLUME_UP / KEYCODE_VOLUME_DOWN
                if (Settings.System.getInt(cr, "tassve_vol_answer", 0) != 0) {
                    ui.mAnswerFrag.onAnswer();
                    return true;
                }
            } else if (keyCode == 26) { // KEYCODE_POWER
                if (Settings.System.getInt(cr, "tassve_power_decline", 0) != 0) {
                    ui.mAnswerFrag.onDecline();
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static void onPrimaryName(String name) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updateName(name);
    }

    public static void onPrimaryNumber(String num) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updateNumber(num);
    }

    public static void onPrimaryImage(Drawable img) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updatePhoto(img);
    }

    public static void onElapsedTime(boolean show, String text) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updateTimer(show, text);
    }

    public static void onCallStateText(CharSequence status) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updateStatus(status);
    }

    public static void onMuteChanged(boolean muted) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updateMute(muted);
    }

    public static void onHoldChanged(boolean held) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updateHold(held);
    }

    public static void onAudioChanged(int mode) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.updateAudio(mode);
    }

    public static void onDialpadVisible(boolean show) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) ui.setDialpadOpen(show, true, false);
    }

    public static void onIncomingChanged(AnswerFragment frag, boolean show) {
        TassveInCallUI ui = sInst.get();
        if (ui != null) {
            ui.mAnswerFrag = frag;
            ui.setIncomingMode(show);
        }
    }

    // --- Lifecycle ---

    private void attachToActivity() {
        View root = mAct.findViewById(id("main"));
        if (root instanceof FrameLayout) {
            FrameLayout fl = (FrameLayout) root;
            fl.addView(mOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    private void handleResume() {
        if (!mReg) {
            try { mAct.registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
            catch (Throwable ignored) {}
        }
        loadTheme(null);
        applyTheme();
        syncAudioFromManager();
        if (mIncoming) startRingingPulse();
    }

    private void handlePause() {
        if (mReg) {
            try { mAct.unregisterReceiver(mThemeRx); } catch (Throwable ignored) {}
            mReg = false;
        }
        stopRingingPulse();
        mSwipeView.stopPulse();
    }

    private void handleDestroy() {
        handlePause();
    }

    // --- UI Construction ---

    private void buildOverlay() {
        mOverlay = new FrameLayout(mAct);
        mOverlay.setBackgroundColor(WINDOW);
        mOverlay.setClickable(true);

        LinearLayout col = new LinearLayout(mAct);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(12, statusBarPx() + 5, 12, 10);

        // 1. Top call status (Google Phone v250 layout/0x7f0e013b order: status -> name -> number -> timer -> avatar!)
        mStatusView = new TextView(mAct);
        mStatusView.setTypeface(mNorm);
        mStatusView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        mStatusView.setTextColor(INK2);
        mStatusView.setGravity(Gravity.CENTER);
        mStatusView.setSingleLine(true);
        mStatusView.setPadding(10, 1, 10, 1);
        col.addView(mStatusView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2. Prominent caller name ABOVE avatar
        mNameView = new TextView(mAct);
        mNameView.setTypeface(mBold);
        mNameView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18.5f);
        mNameView.setTextColor(INK);
        mNameView.setGravity(Gravity.CENTER);
        mNameView.setSingleLine(true);
        mNameView.setEllipsize(TextUtils.TruncateAt.END);
        mNameView.setPadding(6, 1, 6, 1);
        LinearLayout.LayoutParams nmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nmLp.topMargin = 2;
        col.addView(mNameView, nmLp);

        // 3. Clean secondary phone number ABOVE avatar
        mNumberView = new TextView(mAct);
        mNumberView.setTypeface(mNorm);
        mNumberView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        mNumberView.setTextColor(INK2);
        mNumberView.setGravity(Gravity.CENTER);
        mNumberView.setSingleLine(true);
        LinearLayout.LayoutParams numLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        numLp.topMargin = 1;
        col.addView(mNumberView, numLp);

        // 4. Live call timer pill ABOVE avatar
        mTimerPill = new TextView(mAct);
        mTimerPill.setTypeface(mBold);
        mTimerPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mTimerPill.setGravity(Gravity.CENTER);
        mTimerPill.setSingleLine(true);
        mTimerPill.setPadding(10, 2, 10, 2);
        mTimerPill.setVisibility(View.GONE);
        LinearLayout.LayoutParams tpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tpLp.topMargin = 3;
        col.addView(mTimerPill, tpLp);

        col.addView(new View(mAct), new LinearLayout.LayoutParams(1, 0, 1f));

        // 5. Centered caller monogram / photo avatar with unclipped concentric glow halo
        FrameLayout avatarWrap = new FrameLayout(mAct);
        avatarWrap.setClipChildren(false);
        mHaloOuter = new View(mAct);
        avatarWrap.addView(mHaloOuter, new FrameLayout.LayoutParams(78, 78, Gravity.CENTER));
        mHaloInner = new View(mAct);
        avatarWrap.addView(mHaloInner, new FrameLayout.LayoutParams(66, 66, Gravity.CENTER));

        mAvatarCircle = new FrameLayout(mAct);
        mAvatarPhoto = new ImageView(mAct);
        mAvatarPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mAvatarPhoto.setVisibility(View.GONE);
        mAvatarCircle.addView(mAvatarPhoto, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mAvatarGlyph = new ImageView(mAct);
        mAvatarGlyph.setImageBitmap(mBmpPerson);
        mAvatarGlyph.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mAvatarCircle.addView(mAvatarGlyph, new FrameLayout.LayoutParams(30, 30, Gravity.CENTER));
        avatarWrap.addView(mAvatarCircle, new FrameLayout.LayoutParams(54, 54, Gravity.CENTER));
        col.addView(avatarWrap, new LinearLayout.LayoutParams(92, 86));

        col.addView(new View(mAct), new LinearLayout.LayoutParams(1, 0, 1.0f));

        // --- Active In-Call Controls: 4 shape-morphing pills + larger red End Call pill ---
        mActiveControls = new LinearLayout(mAct);
        mActiveControls.setOrientation(LinearLayout.VERTICAL);
        mActiveControls.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout pillRow = new LinearLayout(mAct);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER);

        mBtnKeypad = makeControlPill(mBmpKeypad, mBmpKeypad, 17);
        mBtnMute = makeControlPill(mBmpMute, mBmpMuteOn, 17);
        mBtnSpeaker = makeControlPill(mBmpSpeaker, mBmpSpeakerOn, 17);
        mBtnMore = makeControlPill(mBmpMore, mBmpMore, 17);

        mBtnKeypad.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                setDialpadOpen(!mDialpadOpen, true, true);
            }
        });
        mBtnMute.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                clickOrig("muteButton");
            }
        });
        mBtnSpeaker.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                clickOrig("audioButton");
            }
        });
        mBtnMore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                setMoreOpen(true, true);
            }
        });

        pillRow.addView(wrapLabeled(mBtnKeypad, "Keypad", null));
        pillRow.addView(wrapLabeled(mBtnMute, "Mute", new TextRef() { @Override public void set(TextView t) { mLblMute = t; } }));
        pillRow.addView(wrapLabeled(mBtnSpeaker, "Speaker", new TextRef() { @Override public void set(TextView t) { mLblSpeaker = t; } }));
        pillRow.addView(wrapLabeled(mBtnMore, "More", null));
        mActiveControls.addView(pillRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Larger rounded red End Call pill (#D93025 from Google Phone v250 0x7f060098) — unclipped!
        mBtnEnd = new TassveMorphPill(mAct);
        mBtnEnd.setBitmaps(mBmpEnd, mBmpEnd, 20);
        mBtnEnd.setMorphEnabled(false);
        mBtnEnd.setColors(END_RED, END_RED, 0xFFFFFFFF, 0xFFFFFFFF);
        mBtnEnd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                clickOrig("endButton");
            }
        });
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(94, 36);
        endLp.topMargin = 10;
        mActiveControls.addView(mBtnEnd, endLp);

        col.addView(mActiveControls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- Incoming Call Controls: Message quick-reply chip + horizontal swipe-to-answer/decline ---
        mIncomingControls = new LinearLayout(mAct);
        mIncomingControls.setOrientation(LinearLayout.VERTICAL);
        mIncomingControls.setGravity(Gravity.CENTER_HORIZONTAL);
        mIncomingControls.setVisibility(View.GONE);

        LinearLayout msgChip = new LinearLayout(mAct);
        msgChip.setOrientation(LinearLayout.HORIZONTAL);
        msgChip.setGravity(Gravity.CENTER);
        msgChip.setBackground(roundRect(PILL, 12f, 0, 0));
        msgChip.setPadding(12, 6, 12, 6);
        ImageView msgIc = new ImageView(mAct);
        msgIc.setImageBitmap(mBmpMsg);
        msgIc.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        msgChip.addView(msgIc, new LinearLayout.LayoutParams(12, 12));
        TextView msgTxt = new TextView(mAct);
        msgTxt.setText("  Message");
        msgTxt.setTypeface(mBold);
        msgTxt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        msgTxt.setTextColor(INK);
        msgTxt.setIncludeFontPadding(false);
        msgChip.addView(msgTxt);
        msgChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mAnswerFrag != null) mAnswerFrag.onText();
            }
        });
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mcLp.bottomMargin = 14;
        mIncomingControls.addView(msgChip, mcLp);

        mSwipeView = new TassveIncomingSwipeView(mAct);
        mSwipeView.setBitmaps(mBmpAnswer, mBmpEnd, mBmpChevL, mBmpChevR);
        mSwipeView.setListener(new TassveIncomingSwipeView.Listener() {
            @Override public void onAnswer() {
                if (mAnswerFrag != null) mAnswerFrag.onAnswer();
            }
            @Override public void onDecline() {
                if (mAnswerFrag != null) mAnswerFrag.onDecline();
            }
        });
        mIncomingControls.addView(mSwipeView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 46));

        col.addView(mIncomingControls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mOverlay.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Inline DTMF Keypad bottom sheet ---
        mDtmfOverlay = buildDtmfSheet();
        mDtmfOverlay.setVisibility(View.GONE);
        mOverlay.addView(mDtmfOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- More actions bottom sheet (Hold / Swap / Add call / Merge) ---
        mMoreOverlay = buildMoreSheet();
        mMoreOverlay.setVisibility(View.GONE);
        mOverlay.addView(mMoreOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private interface TextRef { void set(TextView t); }

    private TassveMorphPill makeControlPill(Bitmap offB, Bitmap onB, int icSz) {
        TassveMorphPill p = new TassveMorphPill(mAct);
        p.setBitmaps(offB, onB, icSz);
        return p;
    }

    private LinearLayout wrapLabeled(View pill, String label, TextRef ref) {
        LinearLayout w = new LinearLayout(mAct);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setGravity(Gravity.CENTER_HORIZONTAL);
        w.addView(pill, new LinearLayout.LayoutParams(42, 35));
        TextView tv = new TextView(mAct);
        tv.setText(label);
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
        tv.setTextColor(INK2);
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = 3;
        w.addView(tv, tl);
        if (ref != null) ref.set(tv);
        w.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return w;
    }

    private FrameLayout buildDtmfSheet() {
        FrameLayout ov = new FrameLayout(mAct);
        mDtmfScrim = new View(mAct);
        mDtmfScrim.setBackgroundColor(0x8C000000);
        mDtmfScrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDialpadOpen(false, true, true); }
        });
        ov.addView(mDtmfScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mDtmfSheet = new LinearLayout(mAct);
        mDtmfSheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadii(new float[] { 18, 18, 18, 18, 0, 0, 0, 0 });
        mDtmfSheet.setBackground(bg);
        mDtmfSheet.setPadding(10, 6, 10, 8);
        mDtmfSheet.setClickable(true);

        // Handle + digits row
        View handle = new View(mAct);
        handle.setBackground(roundRect(0xFF4A4658, 2f, 0, 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(26, 3);
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = 5;
        mDtmfSheet.addView(handle, hlp);

        LinearLayout dispRow = new LinearLayout(mAct);
        dispRow.setOrientation(LinearLayout.HORIZONTAL);
        dispRow.setGravity(Gravity.CENTER_VERTICAL);
        dispRow.addView(new View(mAct), new LinearLayout.LayoutParams(24, 1));
        mDtmfScroll = new HorizontalScrollView(mAct);
        mDtmfScroll.setHorizontalScrollBarEnabled(false);
        mDtmfScroll.setFillViewport(true);
        mDtmfDigits = new TextView(mAct);
        mDtmfDigits.setTypeface(mBold);
        mDtmfDigits.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        mDtmfDigits.setTextColor(INK);
        mDtmfDigits.setGravity(Gravity.CENTER);
        mDtmfDigits.setSingleLine(true);
        mDtmfDigits.setIncludeFontPadding(false);
        mDtmfScroll.addView(mDtmfDigits, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dispRow.addView(mDtmfScroll, new LinearLayout.LayoutParams(0, 26, 1f));

        ImageView hide = new ImageView(mAct);
        hide.setImageBitmap(mBmpClose);
        hide.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        hide.setPadding(5, 5, 5, 5);
        hide.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDialpadOpen(false, true, true); }
        });
        dispRow.addView(hide, new LinearLayout.LayoutParams(24, 24));
        mDtmfSheet.addView(dispRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28));

        String[][] digits = { { "1", "2", "3" }, { "4", "5", "6" }, { "7", "8", "9" }, { "*", "0", "#" } };
        String[][] subs = { { "", "ABC", "DEF" }, { "GHI", "JKL", "MNO" }, { "PQRS", "TUV", "WXYZ" }, { "", "+", "" } };
        String[][] viewIds = { { "one", "two", "three" }, { "four", "five", "six" }, { "seven", "eight", "nine" }, { "star", "zero", "pound" } };

        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(mAct);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
            rlp.bottomMargin = 4;
            for (int c = 0; c < 3; c++) {
                final String d = digits[r][c];
                final String vid = viewIds[r][c];
                DtmfKeyView k = new DtmfKeyView(mAct, d, subs[r][c]);
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        mDtmfBuf.append(d);
                        mDtmfDigits.setText(mDtmfBuf.toString());
                        mDtmfScroll.post(new Runnable() {
                            @Override public void run() { mDtmfScroll.fullScroll(View.FOCUS_RIGHT); }
                        });
                        // Forward straight to KitKat's real DialpadKeyButton for real RIL DTMF!
                        clickOrig(vid);
                    }
                });
                LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < 2) kl.rightMargin = 5;
                row.addView(k, kl);
            }
            mDtmfSheet.addView(row, rlp);
        }

        // Compact End Call pill inside DTMF sheet so user can hang up without closing keypad
        TassveMorphPill endSmall = new TassveMorphPill(mAct);
        endSmall.setBitmaps(mBmpEnd, mBmpEnd, 19);
        endSmall.setMorphEnabled(false);
        endSmall.setColors(END_RED, END_RED, 0xFFFFFFFF, 0xFFFFFFFF);
        endSmall.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { clickOrig("endButton"); }
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(82, 32);
        elp.gravity = Gravity.CENTER_HORIZONTAL;
        elp.topMargin = 3;
        mDtmfSheet.addView(endSmall, elp);

        ov.addView(mDtmfSheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return ov;
    }

    private FrameLayout buildMoreSheet() {
        FrameLayout ov = new FrameLayout(mAct);
        mMoreScrim = new View(mAct);
        mMoreScrim.setBackgroundColor(0x8C000000);
        mMoreScrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMoreOpen(false, true); }
        });
        ov.addView(mMoreScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mMoreSheet = new LinearLayout(mAct);
        mMoreSheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadii(new float[] { 18, 18, 18, 18, 0, 0, 0, 0 });
        mMoreSheet.setBackground(bg);
        mMoreSheet.setPadding(12, 8, 12, 12);
        mMoreSheet.setClickable(true);

        View handle = new View(mAct);
        handle.setBackground(roundRect(0xFF4A4658, 2f, 0, 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(26, 3);
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = 8;
        mMoreSheet.addView(handle, hlp);

        // Hold / Resume (only non-audio option requested)
        mMoreHoldRow = new LinearLayout(mAct);
        mMoreHoldRow.setOrientation(LinearLayout.HORIZONTAL);
        mMoreHoldRow.setGravity(Gravity.CENTER_VERTICAL);
        mMoreHoldRow.setBackground(roundRect(PILL, 13f, 0, 0));
        mMoreHoldRow.setPadding(12, 10, 12, 10);
        mMoreHoldIcon = new ImageView(mAct);
        mMoreHoldIcon.setImageBitmap(mBmpHold);
        mMoreHoldIcon.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mMoreHoldRow.addView(mMoreHoldIcon, new LinearLayout.LayoutParams(16, 16));
        mMoreHoldLbl = new TextView(mAct);
        mMoreHoldLbl.setText("Hold");
        mMoreHoldLbl.setTypeface(mBold);
        mMoreHoldLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mMoreHoldLbl.setTextColor(INK);
        mMoreHoldLbl.setPadding(10, 0, 0, 0);
        mMoreHoldRow.addView(mMoreHoldLbl);
        mMoreHoldRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setMoreOpen(false, true);
                clickOrig("holdButton");
            }
        });
        LinearLayout.LayoutParams hrlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hrlp.bottomMargin = 6;
        mMoreSheet.addView(mMoreHoldRow, hrlp);

        // Full Bluetooth HFP call audio toggle displaying connected device name under title
        mMoreBtRow = new LinearLayout(mAct);
        mMoreBtRow.setOrientation(LinearLayout.HORIZONTAL);
        mMoreBtRow.setGravity(Gravity.CENTER_VERTICAL);
        mMoreBtRow.setBackground(roundRect(PILL, 13f, 0, 0));
        mMoreBtRow.setPadding(12, 9, 12, 9);
        mMoreBtIcon = new ImageView(mAct);
        mMoreBtIcon.setImageBitmap(mBmpBt);
        mMoreBtIcon.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mMoreBtRow.addView(mMoreBtIcon, new LinearLayout.LayoutParams(16, 16));
        LinearLayout btCol = new LinearLayout(mAct);
        btCol.setOrientation(LinearLayout.VERTICAL);
        btCol.setPadding(10, 0, 0, 0);
        mMoreBtTitle = new TextView(mAct);
        mMoreBtTitle.setText("Bluetooth");
        mMoreBtTitle.setTypeface(mBold);
        mMoreBtTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mMoreBtTitle.setTextColor(INK);
        btCol.addView(mMoreBtTitle);
        mMoreBtSub = new TextView(mAct);
        mMoreBtSub.setText("Not connected");
        mMoreBtSub.setTypeface(mNorm);
        mMoreBtSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
        mMoreBtSub.setTextColor(INK2);
        mMoreBtSub.setSingleLine(true);
        mMoreBtSub.setEllipsize(TextUtils.TruncateAt.END);
        btCol.addView(mMoreBtSub);
        mMoreBtRow.addView(btCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mMoreBtRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleBluetoothAudio();
                setMoreOpen(false, true);
            }
        });
        mMoreSheet.addView(mMoreBtRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ov.addView(mMoreSheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return ov;
    }

    private void refreshBtDeviceInfo() {
        String name = getStr(mAct.getContentResolver(), "tassve_bt_hfp_name", "");
        if (name.length() == 0) {
            try {
                AudioManager am = (AudioManager) mAct.getSystemService(Context.AUDIO_SERVICE);
                if (am != null && am.isBluetoothScoOn()) name = "Bluetooth headset";
            } catch (Throwable ignored) {}
        }
        mBtDeviceName = name;
        if (mMoreBtSub != null) {
            if (name.length() > 0) {
                mMoreBtSub.setText(mBtActive ? (name + " \u00b7 Active") : name);
            } else {
                mMoreBtSub.setText("Not connected");
            }
        }
        if (mMoreBtRow != null) {
            mMoreBtRow.setBackground(roundRect(mBtActive ? mAccent : PILL, 13f, 0, 0));
            int fg = mBtActive ? mAccentOn : INK;
            int subFg = mBtActive ? mAccentOn : INK2;
            mMoreBtTitle.setTextColor(fg);
            mMoreBtSub.setTextColor(subFg);
            mMoreBtIcon.setColorFilter(fg, PorterDuff.Mode.SRC_IN);
        }
        if (mMoreHoldRow != null) {
            mMoreHoldRow.setBackground(roundRect(mHeld ? mAccent : PILL, 13f, 0, 0));
            int fg = mHeld ? mAccentOn : INK;
            mMoreHoldLbl.setText(mHeld ? "Resume" : "Hold");
            mMoreHoldLbl.setTextColor(fg);
            mMoreHoldIcon.setColorFilter(fg, PorterDuff.Mode.SRC_IN);
        }
    }

    private void toggleBluetoothAudio() {
        try {
            // AudioMode.BLUETOOTH = 2, AudioMode.EARPIECE = 1 (verified from AudioMode.smali)
            int targetMode = mBtActive ? 1 : 2;
            CallCommandClient cc = CallCommandClient.getInstance();
            if (cc != null) cc.setAudioMode(targetMode);
            AudioManager am = (AudioManager) mAct.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                if (!mBtActive) {
                    am.setSpeakerphoneOn(false);
                    am.startBluetoothSco();
                    am.setBluetoothScoOn(true);
                } else {
                    am.setBluetoothScoOn(false);
                    am.stopBluetoothSco();
                }
            }
        } catch (Throwable ignored) {}
    }

    // --- State updates ---

    private void setIncomingMode(boolean incoming) {
        mIncoming = incoming;
        if (incoming) {
            setDialpadOpen(false, false, false);
            setMoreOpen(false, false);
            mActiveControls.setVisibility(View.GONE);
            mIncomingControls.setVisibility(View.VISIBLE);
            mStatusView.setText("Incoming call");
            mStatusView.setTextColor(mAccent);
            mTimerPill.setVisibility(View.GONE);
            mSwipeView.startPulse();
            startRingingPulse();
        } else {
            mIncomingControls.setVisibility(View.GONE);
            mActiveControls.setVisibility(View.VISIBLE);
            mStatusView.setTextColor(INK2);
            mSwipeView.stopPulse();
            stopRingingPulse();
        }
    }

    private void setDialpadOpen(boolean open, boolean animate, boolean notifyOrig) {
        if (mDialpadOpen == open && mDtmfOverlay.getVisibility() == (open ? View.VISIBLE : View.GONE)) return;
        mDialpadOpen = open;
        mBtnKeypad.setChecked(open, animate);
        if (notifyOrig) clickOrig("dialpadButton");
        long dur = animate ? animMs(210L) : 0L;
        if (dur <= 0L) {
            mDtmfOverlay.setVisibility(open ? View.VISIBLE : View.GONE);
            mDtmfScrim.setAlpha(open ? 1f : 0f);
            mDtmfSheet.setTranslationY(0f);
            return;
        }
        mDtmfScrim.animate().cancel();
        mDtmfSheet.animate().cancel();
        if (open) {
            mDtmfOverlay.setVisibility(View.VISIBLE);
            mDtmfScrim.setAlpha(0f);
            mDtmfSheet.setTranslationY(220f);
            mDtmfScrim.animate().alpha(1f).setDuration(dur).start();
            mDtmfSheet.animate().translationY(0f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
        } else {
            mDtmfScrim.animate().alpha(0f).setDuration(animMs(160L)).start();
            mDtmfSheet.animate().translationY(220f).setDuration(animMs(170L))
                    .setInterpolator(new AccelerateInterpolator(1.6f))
                    .withEndAction(new Runnable() {
                        @Override public void run() { mDtmfOverlay.setVisibility(View.GONE); }
                    }).start();
        }
    }

    private void setMoreOpen(boolean open, boolean animate) {
        if (mMoreOpen == open && mMoreOverlay.getVisibility() == (open ? View.VISIBLE : View.GONE)) return;
        mMoreOpen = open;
        if (open) refreshBtDeviceInfo();
        mBtnMore.setChecked(open || mHeld || mBtActive, animate);
        long dur = animate ? animMs(190L) : 0L;
        if (dur <= 0L) {
            mMoreOverlay.setVisibility(open ? View.VISIBLE : View.GONE);
            mMoreScrim.setAlpha(open ? 1f : 0f);
            mMoreSheet.setTranslationY(0f);
            return;
        }
        mMoreScrim.animate().cancel();
        mMoreSheet.animate().cancel();
        if (open) {
            mMoreOverlay.setVisibility(View.VISIBLE);
            mMoreScrim.setAlpha(0f);
            mMoreSheet.setTranslationY(180f);
            mMoreScrim.animate().alpha(1f).setDuration(dur).start();
            mMoreSheet.animate().translationY(0f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
        } else {
            mMoreScrim.animate().alpha(0f).setDuration(animMs(150L)).start();
            mMoreSheet.animate().translationY(180f).setDuration(animMs(160L))
                    .setInterpolator(new AccelerateInterpolator(1.6f))
                    .withEndAction(new Runnable() {
                        @Override public void run() { mMoreOverlay.setVisibility(View.GONE); }
                    }).start();
        }
    }

    private void updateName(String name) {
        mCurrentName = name != null ? name.trim() : "";
        mNameView.setText(mCurrentName.length() > 0 ? mCurrentName : mCurrentNum);
        updateAvatarTint();
    }

    private void updateNumber(String num) {
        mCurrentNum = num != null ? num.trim() : "";
        if (mCurrentNum.length() > 0 && !mCurrentNum.equals(mCurrentName)) {
            mNumberView.setText(mCurrentNum);
            mNumberView.setVisibility(View.VISIBLE);
        } else {
            mNumberView.setVisibility(View.GONE);
        }
        if (mCurrentName.length() == 0) mNameView.setText(mCurrentNum);
    }

    private void updatePhoto(Drawable img) {
        if (img != null) {
            mAvatarPhoto.setImageDrawable(img);
            mAvatarPhoto.setVisibility(View.VISIBLE);
            mAvatarGlyph.setVisibility(View.GONE);
        } else {
            mAvatarPhoto.setVisibility(View.GONE);
            mAvatarGlyph.setVisibility(View.VISIBLE);
        }
    }

    private void updateTimer(boolean show, String text) {
        if (show && text != null && text.length() > 0) {
            mTimerPill.setText(text);
            mTimerPill.setVisibility(View.VISIBLE);
        } else {
            mTimerPill.setVisibility(View.GONE);
        }
    }

    private void updateStatus(CharSequence status) {
        if (mIncoming) return;
        String s = status != null ? status.toString().trim() : "";
        // Strip any dated "Call from " prefix if present
        if (s.toLowerCase(Locale.US).startsWith("call from ")) s = s.substring(10);
        mStatusView.setText(s.length() > 0 ? s : "Connected");
    }

    private void updateMute(boolean muted) {
        mMuted = muted;
        mBtnMute.setChecked(muted, true);
        if (mLblMute != null) mLblMute.setTextColor(muted ? mAccent : INK2);
    }

    private void updateHold(boolean held) {
        mHeld = held;
        mBtnMore.setChecked(held || mBtActive || mMoreOpen, true);
        if (held) mStatusView.setText("On hold");
        refreshBtDeviceInfo();
    }

    private void updateAudio(int mode) {
        // AudioMode.SPEAKER == 8, AudioMode.BLUETOOTH == 2 on KitKat AOSP
        boolean spk = (mode & 8) != 0;
        boolean bt = (mode & 2) != 0;
        mSpeaker = spk;
        mBtActive = bt;
        mBtnSpeaker.setChecked(spk, true);
        mBtnMore.setChecked(mHeld || bt || mMoreOpen, true);
        if (mLblSpeaker != null) mLblSpeaker.setTextColor(spk ? mAccent : INK2);
        refreshBtDeviceInfo();
    }

    private void syncAudioFromManager() {
        try {
            AudioManager am = (AudioManager) mAct.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                mSpeaker = am.isSpeakerphoneOn();
                mBtActive = am.isBluetoothScoOn();
                mBtnSpeaker.setChecked(mSpeaker, false);
                mBtnMore.setChecked(mHeld || mBtActive || mMoreOpen, false);
            }
        } catch (Throwable ignored) {}
        refreshBtDeviceInfo();
    }

    private void startRingingPulse() {
        stopRingingPulse();
        if (mAnimScale <= 0f) return;
        mPulseAnim = ValueAnimator.ofFloat(0.95f, 1.14f);
        mPulseAnim.setDuration(1100L);
        mPulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        mPulseAnim.setRepeatMode(ValueAnimator.REVERSE);
        mPulseAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                float s = (Float) va.getAnimatedValue();
                mHaloOuter.setScaleX(s);
                mHaloOuter.setScaleY(s);
                mHaloInner.setScaleX(1f + (s - 1f) * 0.5f);
                mHaloInner.setScaleY(1f + (s - 1f) * 0.5f);
            }
        });
        mPulseAnim.start();
    }

    private void stopRingingPulse() {
        if (mPulseAnim != null) { mPulseAnim.cancel(); mPulseAnim = null; }
        mHaloOuter.setScaleX(1f); mHaloOuter.setScaleY(1f);
        mHaloInner.setScaleX(1f); mHaloInner.setScaleY(1f);
    }

    private void applyTheme() {
        mBtnKeypad.setColors(PILL, mAccent, INK, mAccentOn);
        mBtnMute.setColors(PILL, mAccent, INK, mAccentOn);
        mBtnSpeaker.setColors(PILL, mAccent, INK, mAccentOn);
        mBtnMore.setColors(PILL, mAccent, INK, mAccentOn);
        mBtnKeypad.setAnimScale(mAnimScale);
        mBtnMute.setAnimScale(mAnimScale);
        mBtnSpeaker.setAnimScale(mAnimScale);
        mBtnMore.setAnimScale(mAnimScale);
        mBtnEnd.setAnimScale(mAnimScale);
        mSwipeView.setAnimScale(mAnimScale);

        mTimerPill.setTextColor(mAccent);
        mTimerPill.setBackground(roundRect(mix(WINDOW, mAccent, 0.20f), 10f, 0, 0));
        mHaloOuter.setBackground(oval(Color.argb(26, Color.red(mAccent), Color.green(mAccent), Color.blue(mAccent))));
        mHaloInner.setBackground(oval(Color.argb(46, Color.red(mAccent), Color.green(mAccent), Color.blue(mAccent))));
        updateAvatarTint();
        if (mIncoming) mStatusView.setTextColor(mAccent);
        if (mLblMute != null) mLblMute.setTextColor(mMuted ? mAccent : INK2);
        if (mLblSpeaker != null) mLblSpeaker.setTextColor(mSpeaker ? mAccent : INK2);
    }

    private void updateAvatarTint() {
        int col = mAccent;
        if (mCurrentName.length() > 0) {
            col = AVATAR_PAL[Math.abs(mCurrentName.hashCode()) % AVATAR_PAL.length];
        }
        mAvatarCircle.setBackground(oval(mix(CARD, col, 0.26f)));
        mAvatarGlyph.setColorFilter(col, PorterDuff.Mode.SRC_IN);
    }

    // --- Pure-Canvas DTMF key ---

    private final class DtmfKeyView extends View {
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mDP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mSP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final String mD, mS;
        private float mPress = 0f;

        DtmfKeyView(Context c, String d, String s) {
            super(c);
            mD = d; mS = s;
            setClickable(true);
            mDP.setColor(INK); mDP.setTypeface(mBold); mDP.setTextSize(14.5f); mDP.setTextAlign(Paint.Align.CENTER);
            mSP.setColor(HINT); mSP.setTypeface(mNorm); mSP.setTextSize(6.2f); mSP.setTextAlign(Paint.Align.CENTER);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { mPress = 1f; invalidate(); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { mPress = 0f; invalidate(); }
            return super.onTouchEvent(ev);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = (h * 0.5f) * (1f - 0.48f * mPress);
            mBg.setColor(mPress > 0f ? mix(PILL, mAccent, 0.30f) : PILL);
            mRect.set(mPress, mPress, w - mPress, h - mPress);
            canvas.drawRoundRect(mRect, r, r, mBg);
            float cx = w * 0.5f;
            if (mS.length() > 0) {
                canvas.drawText(mD, cx, h * 0.52f, mDP);
                canvas.drawText(mS, cx, h * 0.80f, mSP);
            } else {
                Paint.FontMetrics fm = mDP.getFontMetrics();
                canvas.drawText(mD, cx, h * 0.5f - (fm.ascent + fm.descent) * 0.5f, mDP);
            }
        }
    }

    // --- Helpers ---

    private void clickOrig(String resName) {
        try {
            View v = mAct.findViewById(id(resName));
            if (v != null && v.isEnabled()) v.performClick();
        } catch (Throwable ignored) {}
    }

    private int id(String name) { return mRes.getIdentifier(name, "id", mPkg); }

    private Bitmap bmp(String name) {
        try {
            int rid = mRes.getIdentifier(name, "drawable", mPkg);
            if (rid > 0) return BitmapFactory.decodeResource(mRes, rid);
        } catch (Throwable ignored) {}
        return null;
    }

    private void loadBitmaps() {
        mBmpKeypad = bmp("tassve_g_keypad");
        mBmpMute = bmp("tassve_g_mute");
        mBmpMuteOn = bmp("tassve_g_mute_on");
        mBmpSpeaker = bmp("tassve_g_speaker");
        mBmpSpeakerOn = bmp("tassve_g_speaker_on");
        mBmpHold = bmp("tassve_g_hold");
        mBmpAdd = bmp("tassve_g_add");
        mBmpSwap = bmp("tassve_g_swap");
        mBmpMerge = bmp("tassve_g_merge");
        mBmpMore = bmp("tassve_g_more");
        mBmpEnd = bmp("tassve_g_end");
        mBmpAnswer = bmp("tassve_g_answer");
        mBmpPerson = bmp("tassve_g_person");
        mBmpClose = bmp("tassve_g_close");
        mBmpBt = bmp("tassve_g_bluetooth");
        mBmpMsg = bmp("tassve_g_message");
        mBmpChevL = bmp("tassve_g_chev_l");
        mBmpChevR = bmp("tassve_g_chev_r");
    }

    private void loadTheme(Intent extra) {
        ContentResolver cr = mAct.getContentResolver();
        String a = getStr(cr, "tassve_accent_color", "#D0BCFF");
        String o = getStr(cr, "tassve_accent_on_color", "#381E72");
        if (extra != null) {
            String ea = extra.getStringExtra("accent_color");
            String eo = extra.getStringExtra("accent_on_color");
            if (ea != null && ea.length() > 0) a = ea;
            if (eo != null && eo.length() > 0) o = eo;
        }
        try { mAccent = Color.parseColor(a); } catch (Throwable ignored) { mAccent = 0xFFD0BCFF; }
        try { mAccentOn = Color.parseColor(o); } catch (Throwable ignored) { mAccentOn = 0xFF381E72; }
        try { mAnimScale = Math.max(0f, Math.min(2f, Settings.Global.getFloat(cr, "animator_duration_scale"))); }
        catch (Throwable ignored) { mAnimScale = 0.5f; }
    }

    private long animMs(long base) { return Math.round(base * mAnimScale); }

    private int statusBarPx() {
        int i = mRes.getIdentifier("status_bar_height", "dimen", "android");
        return i > 0 ? mRes.getDimensionPixelSize(i) : 18;
    }

    private static GradientDrawable oval(int col) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(col);
        return g;
    }

    private static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
        return g;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try { String v = Settings.System.getString(cr, k); return (v == null || v.trim().length() == 0) ? def : v.trim(); }
        catch (Throwable ignored) { return def; }
    }
}
