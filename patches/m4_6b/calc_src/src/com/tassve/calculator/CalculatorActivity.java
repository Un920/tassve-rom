package com.tassve.calculator;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Pixel Calculator 9.1 (Material 3 Expressive) ground-up API 19 rebuild.
 *  - Flat seamless #121116 surface (no boxed display card)
 *  - Locked display height (72px) invariant across scientific expand/collapse
 *  - FontMetrics-clamped CalcTextView (mathematically zero bottom/top clipping)
 *  - Real Pixel Calculator 9.1 vector glyphs extracted via resvg-py
 *  - Pure-Canvas CalcKeyButton morphing roundPercent 1.0 (pill) -> 0.5 (squircle)
 *  - Inline pull-down History panel (tap icon or drag display down/up)
 *  - Full 3x4 scientific pad (normal + INV + DEG/RAD)
 *  - Live com.tassve.ACTION_THEME_CHANGED accents, zero Holo dialogs
 */
public final class CalculatorActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";

    private static final int SURFACE_WINDOW = 0xFF121116;
    private static final int SURFACE_HISTORY = 0xFF1D1B24;
    private static final int SURFACE_STD = 0xFF26242E;
    private static final int SURFACE_STD_PRS = 0xFF353240;
    private static final int SURFACE_PILL_PRS = 0xFF2E2B39;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int INK_HINT = 0xFF847F90;
    private static final int INK_ERROR = 0xFFFFB4AB;

    // 240x320 LDPI geometry constants (statusBarPx = 18 -> total 302px usable)
    private static final int TOOLBAR_H = 24;
    private static final int DISPLAY_H = 72;
    private static final int FORMULA_H = 44;
    private static final int PREVIEW_H = 26;
    private static final int TOGGLE_H = 20;
    private static final int SCI_OPEN_H = 68;
    private static final int PAD_BOTTOM_MARGIN = 4;
    private static final int PAD_SIDE_MARGIN = 6;
    private static final int PAD_H_GAP = 5;
    private static final int HIST_PANEL_H = 192;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private boolean mSciOpen = false;
    private boolean mInvMode = false;
    private boolean mDegreeMode = true;
    private boolean mHistOpen = false;
    private boolean mJustEval = false;
    private boolean mRegistered = false;

    private float mSciFrac = 0f;
    private float mHistFrac = 0f;
    private int mSbH = 18;
    private int mTouchSlop = 8;

    private final StringBuilder mExpr = new StringBuilder();
    private HistoryStore mHistoryStore;
    private final HashMap<String, Bitmap> mBmpCache = new HashMap<String, Bitmap>();

    private Typeface mBold;
    private Typeface mNorm;

    private CalcRootLayout mRoot;
    private FrameLayout mToolbar;
    private CalcKeyButton mHistToggleBtn;
    private CalcKeyButton mModePill;
    private CalcKeyButton mOverflowBtn;

    private FrameLayout mHistoryPanel;
    private ScrollView mHistoryScroll;
    private LinearLayout mHistoryList;
    private LinearLayout mHistoryEmpty;

    private LinearLayout mDisplayWrap;
    private View mDragHandle;
    private TextView mExprHeader;
    private HorizontalScrollView mFormulaScroll;
    private CalcTextView mFormulaView;
    private HorizontalScrollView mPreviewScroll;
    private CalcTextView mPreviewView;

    private CalcKeyButton mSciToggleBtn;
    private FrameLayout mSciPad;
    private FrameLayout mStdPad;

    private final ArrayList<CalcKeyButton> mStdKeys = new ArrayList<CalcKeyButton>();
    private final ArrayList<CalcKeyButton> mOpKeys = new ArrayList<CalcKeyButton>();
    private final ArrayList<CalcKeyButton> mSciKeys = new ArrayList<CalcKeyButton>();
    private CalcKeyButton mClearKey;
    private CalcKeyButton mEqualsKey;
    private CalcKeyButton mInvKey;
    private CalcKeyButton mModeKey;
    private CalcKeyButton mSqrtKey;
    private CalcKeyButton mSinKey;
    private CalcKeyButton mCosKey;
    private CalcKeyButton mTanKey;
    private CalcKeyButton mLnKey;
    private CalcKeyButton mLogKey;

    private ValueAnimator mSciAnim;
    private ValueAnimator mHistAnim;
    private ValueAnimator mClearWashAnim;
    private ValueAnimator mEvalAnim;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadTheme(i);
            applyTheme();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        mHistoryStore = new HistoryStore(this);
        mSbH = statusBarPx();
        mTouchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        loadTheme(null);

        if (savedInstanceState != null) {
            String s = savedInstanceState.getString("expr");
            if (s != null) mExpr.append(s);
            mJustEval = savedInstanceState.getBoolean("done", false);
            mDegreeMode = savedInstanceState.getBoolean("deg", true);
            mSciOpen = savedInstanceState.getBoolean("sci", false);
            mInvMode = savedInstanceState.getBoolean("inv", false);
            mSciFrac = mSciOpen ? 1f : 0f;
        }

        mRoot = new CalcRootLayout(this);
        mRoot.setBackgroundColor(SURFACE_WINDOW);

        buildHistoryPanel();
        buildDisplay();
        buildSciToggleAndPad();
        buildStdPad();
        buildToolbar();

        setContentView(mRoot);
        applyTheme();
        updateInvGlyphs(false);
        updateModeUI(false);
        updateDisplay();
        rebuildHistoryList();
        mRoot.requestLayout();
    }

    private void buildToolbar() {
        mToolbar = new FrameLayout(this);

        mHistToggleBtn = new CalcKeyButton(this);
        mHistToggleBtn.setGlyph(bmp(R.drawable.ic_history), 0.72f);
        mHistToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); setHistoryOpen(!mHistOpen, true); }
        });
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(26, 22, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        hlp.leftMargin = 6;
        mToolbar.addView(mHistToggleBtn, hlp);

        mModePill = new CalcKeyButton(this);
        mModePill.setLabel(mDegreeMode ? "DEG" : "RAD", 8.5f, mBold);
        mModePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); toggleDegreeMode(); }
        });
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(30, 16, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        mlp.leftMargin = 36;
        mToolbar.addView(mModePill, mlp);

        mOverflowBtn = new CalcKeyButton(this);
        mOverflowBtn.setGlyph(bmp(R.drawable.ic_more_vert), 0.74f);
        mOverflowBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); showOverflowMenu(); }
        });
        FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(24, 22, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        olp.rightMargin = 6;
        mToolbar.addView(mOverflowBtn, olp);

        mRoot.addView(mToolbar);
    }

    private void buildHistoryPanel() {
        mHistoryPanel = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE_HISTORY);
        bg.setCornerRadii(new float[] { 0, 0, 0, 0, 16, 16, 16, 16 });
        bg.setStroke(1, 0x1AFFFFFF);
        mHistoryPanel.setBackground(bg);
        mHistoryPanel.setVisibility(View.INVISIBLE);

        mHistoryScroll = new ScrollView(this);
        mHistoryScroll.setVerticalScrollBarEnabled(false);
        mHistoryList = new LinearLayout(this);
        mHistoryList.setOrientation(LinearLayout.VERTICAL);
        mHistoryList.setPadding(10, 6, 10, 10);
        mHistoryScroll.addView(mHistoryList, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mHistoryPanel.addView(mHistoryScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mHistoryEmpty = new LinearLayout(this);
        mHistoryEmpty.setOrientation(LinearLayout.VERTICAL);
        mHistoryEmpty.setGravity(Gravity.CENTER);
        ImageView emptyIcon = new ImageView(this);
        emptyIcon.setImageBitmap(bmp(R.drawable.ic_history));
        emptyIcon.setColorFilter(INK_HINT, PorterDuff.Mode.SRC_IN);
        mHistoryEmpty.addView(emptyIcon, new LinearLayout.LayoutParams(24, 24));
        TextView emptyTxt = new TextView(this);
        emptyTxt.setText("No history");
        emptyTxt.setTypeface(mNorm);
        emptyTxt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        emptyTxt.setTextColor(INK_HINT);
        LinearLayout.LayoutParams etlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etlp.topMargin = 5;
        mHistoryEmpty.addView(emptyTxt, etlp);
        mHistoryPanel.addView(mHistoryEmpty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mRoot.addView(mHistoryPanel);
    }

    private void buildDisplay() {
        mDisplayWrap = new LinearLayout(this);
        mDisplayWrap.setOrientation(LinearLayout.VERTICAL);
        mDisplayWrap.setBackgroundColor(SURFACE_WINDOW);

        // Subtle pill drag handle (becomes prominent when History is open/dragging)
        LinearLayout handleRow = new LinearLayout(this);
        handleRow.setGravity(Gravity.CENTER);
        mDragHandle = new View(this);
        GradientDrawable dhBg = new GradientDrawable();
        dhBg.setColor(0x55B5B0C0);
        dhBg.setCornerRadius(2f);
        mDragHandle.setBackground(dhBg);
        mDragHandle.setAlpha(0.28f);
        handleRow.addView(mDragHandle, new LinearLayout.LayoutParams(26, 3));
        mDisplayWrap.addView(handleRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 6));

        mExprHeader = new TextView(this);
        mExprHeader.setText("Current expression");
        mExprHeader.setTypeface(mNorm);
        mExprHeader.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.5f);
        mExprHeader.setTextColor(INK_SECONDARY);
        mExprHeader.setIncludeFontPadding(false);
        mExprHeader.setPadding(10, 0, 10, 0);
        mExprHeader.setAlpha(0f);
        mExprHeader.setVisibility(View.GONE);
        mDisplayWrap.addView(mExprHeader, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mFormulaScroll = new HorizontalScrollView(this);
        mFormulaScroll.setHorizontalScrollBarEnabled(false);
        mFormulaScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mFormulaScroll.setFillViewport(true);
        mFormulaView = new CalcTextView(this, mBold, 30f, 15f, INK_PRIMARY, true);
        mFormulaView.setPaddingPx(10, 3);
        mFormulaView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { copyToClipboard(mFormulaView.getText()); return true; }
        });
        mFormulaScroll.addView(mFormulaView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mDisplayWrap.addView(mFormulaScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, FORMULA_H));

        mPreviewScroll = new HorizontalScrollView(this);
        mPreviewScroll.setHorizontalScrollBarEnabled(false);
        mPreviewScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mPreviewScroll.setFillViewport(true);
        mPreviewView = new CalcTextView(this, mNorm, 17f, 12f, mAccent, false);
        mPreviewView.setPaddingPx(10, 2);
        mPreviewView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { copyToClipboard(mPreviewView.getText()); return true; }
        });
        mPreviewScroll.addView(mPreviewView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mDisplayWrap.addView(mPreviewScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, PREVIEW_H));

        mRoot.addView(mDisplayWrap);
    }

    private void buildSciToggleAndPad() {
        mSciToggleBtn = new CalcKeyButton(this);
        mSciToggleBtn.setGlyph(bmp(mSciOpen ? R.drawable.ic_collapse_sci : R.drawable.ic_expand_sci), 0.78f);
        mSciToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); toggleScientific(); }
        });
        mRoot.addView(mSciToggleBtn);

        mSciPad = new FrameLayout(this);
        mSciPad.setVisibility(mSciOpen ? View.VISIBLE : View.INVISIBLE);

        // 3x4 scientific grid matching Pixel Calculator 9.1 scientific_4x3.xml
        mSqrtKey = makeSciKey(R.drawable.glyph_op_sqrt, 0.72f, new View.OnClickListener() {
            @Override public void onClick(View v) {
                tap(v);
                if (mInvMode) appendRaw("\u00b2", false);
                else appendRaw("\u221a(", false);
            }
        });
        CalcKeyButton piKey = makeSciKey(R.drawable.glyph_const_pi, 0.76f, tokenClick("\u03c0", false));
        CalcKeyButton powKey = makeSciKey(R.drawable.glyph_op_pow, 0.72f, tokenClick("^", false));
        CalcKeyButton factKey = makeSciKey(R.drawable.glyph_op_fact, 0.74f, tokenClick("!", false));

        mModeKey = makeSciKey(mDegreeMode ? R.drawable.glyph_mode_deg : R.drawable.glyph_mode_rad, 0.78f, new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); toggleDegreeMode(); }
        });
        mSinKey = makeSciKey(R.drawable.glyph_fun_sin, 0.78f, new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); appendRaw(mInvMode ? "sin\u207b\u00b9(" : "sin(", false); }
        });
        mCosKey = makeSciKey(R.drawable.glyph_fun_cos, 0.78f, new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); appendRaw(mInvMode ? "cos\u207b\u00b9(" : "cos(", false); }
        });
        mTanKey = makeSciKey(R.drawable.glyph_fun_tan, 0.78f, new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); appendRaw(mInvMode ? "tan\u207b\u00b9(" : "tan(", false); }
        });

        mInvKey = makeSciKey(R.drawable.glyph_inv, 0.78f, new View.OnClickListener() {
            @Override public void onClick(View v) {
                tap(v);
                mInvMode = !mInvMode;
                mInvKey.setChecked(mInvMode, true);
                updateInvGlyphs(true);
            }
        });
        CalcKeyButton eKey = makeSciKey(R.drawable.glyph_const_e, 0.76f, tokenClick("e", false));
        mLnKey = makeSciKey(R.drawable.glyph_fun_ln, 0.78f, new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); appendRaw(mInvMode ? "e^(" : "ln(", false); }
        });
        mLogKey = makeSciKey(R.drawable.glyph_fun_log, 0.78f, new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); appendRaw(mInvMode ? "10^(" : "log(", false); }
        });

        CalcKeyButton[] arr = new CalcKeyButton[] {
                mSqrtKey, piKey, powKey, factKey,
                mModeKey, mSinKey, mCosKey, mTanKey,
                mInvKey, eKey, mLnKey, mLogKey
        };
        for (CalcKeyButton k : arr) {
            mSciKeys.add(k);
            mSciPad.addView(k);
        }
        mRoot.addView(mSciPad);
    }

    private void buildStdPad() {
        mStdPad = new FrameLayout(this);

        final String[] tokens = new String[] {
                "AC", "()", "%", "\u00f7",
                "7",  "8",  "9", "\u00d7",
                "4",  "5",  "6", "\u2212",
                "1",  "2",  "3", "+",
                "0",  ".",  "DEL", "="
        };
        final int[] glyphIds = new int[] {
                R.drawable.glyph_clr, R.drawable.glyph_parens, R.drawable.glyph_op_pct, R.drawable.glyph_op_div,
                R.drawable.glyph_digit_7, R.drawable.glyph_digit_8, R.drawable.glyph_digit_9, R.drawable.glyph_op_mul,
                R.drawable.glyph_digit_4, R.drawable.glyph_digit_5, R.drawable.glyph_digit_6, R.drawable.glyph_op_sub,
                R.drawable.glyph_digit_1, R.drawable.glyph_digit_2, R.drawable.glyph_digit_3, R.drawable.glyph_op_add,
                R.drawable.glyph_digit_0, R.drawable.glyph_point, R.drawable.glyph_del, R.drawable.glyph_eq
        };
        final float[] scales = new float[] {
                0.70f, 0.72f, 0.72f, 0.90f,
                0.76f, 0.76f, 0.76f, 0.90f,
                0.76f, 0.76f, 0.76f, 0.90f,
                0.76f, 0.76f, 0.76f, 0.90f,
                0.76f, 0.72f, 0.62f, 0.90f
        };

        for (int i = 0; i < tokens.length; i++) {
            final String tok = tokens[i];
            CalcKeyButton k = new CalcKeyButton(this);
            k.setGlyph(bmp(glyphIds[i]), scales[i]);
            if ("AC".equals(tok)) {
                mClearKey = k;
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { tap(v); clearAll(); }
                });
            } else if ("=".equals(tok)) {
                mEqualsKey = k;
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { tap(v); evalFinal(); }
                });
            } else if ("DEL".equals(tok)) {
                mStdKeys.add(k);
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { tap(v); backspace(); }
                });
                k.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { tap(v); clearAll(); return true; }
                });
            } else if ("()".equals(tok) || "%".equals(tok) || "\u00f7".equals(tok)
                    || "\u00d7".equals(tok) || "\u2212".equals(tok) || "+".equals(tok)) {
                mOpKeys.add(k);
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { tap(v); onKey(tok); }
                });
            } else {
                mStdKeys.add(k);
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { tap(v); onKey(tok); }
                });
            }
            mStdPad.addView(k);
        }

        mRoot.addView(mStdPad);
    }

    private CalcKeyButton makeSciKey(int resId, float scale, View.OnClickListener click) {
        CalcKeyButton k = new CalcKeyButton(this);
        k.setGlyph(bmp(resId), scale);
        k.setOnClickListener(click);
        return k;
    }

    private View.OnClickListener tokenClick(final String tok, final boolean replace) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) { tap(v); appendRaw(tok, replace); }
        };
    }

    /** Custom root layout guaranteeing locked display height & smooth sci/history transitions. */
    private final class CalcRootLayout extends FrameLayout {
        private float mDownX, mDownY;
        private boolean mDraggingHist = false;
        private float mDragStartFrac = 0f;

        CalcRootLayout(Context ctx) { super(ctx); }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int W = MeasureSpec.getSize(wSpec);
            int H = MeasureSpec.getSize(hSpec);
            setMeasuredDimension(W, H);

            if (mFormulaView != null) mFormulaView.setViewportWidth(W);
            if (mPreviewView != null) mPreviewView.setViewportWidth(W);

            mToolbar.measure(MeasureSpec.makeMeasureSpec(W, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(TOOLBAR_H, MeasureSpec.EXACTLY));

            int histH = Math.round(HIST_PANEL_H * mHistFrac);
            mHistoryPanel.measure(MeasureSpec.makeMeasureSpec(W, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(1, histH), MeasureSpec.EXACTLY));

            mDisplayWrap.measure(MeasureSpec.makeMeasureSpec(W, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(DISPLAY_H, MeasureSpec.EXACTLY));

            mSciToggleBtn.measure(MeasureSpec.makeMeasureSpec(28, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(18, MeasureSpec.EXACTLY));

            int availAfterDisplay = H - (mSbH + TOOLBAR_H + DISPLAY_H + TOGGLE_H + PAD_BOTTOM_MARGIN);
            int sciH = Math.round(SCI_OPEN_H * mSciFrac);
            int stdH = availAfterDisplay - sciH;
            if (stdH < 80) stdH = 80;

            mSciPad.measure(MeasureSpec.makeMeasureSpec(W, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(1, sciH), MeasureSpec.EXACTLY));
            measureGrid(mSciPad, W, sciH, 3, 4, 2);

            mStdPad.measure(MeasureSpec.makeMeasureSpec(W, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(stdH, MeasureSpec.EXACTLY));
            int vGap = Math.round(4f - 2f * mSciFrac);
            measureGrid(mStdPad, W, stdH, 5, 4, vGap);
        }

        private void measureGrid(ViewGroup g, int W, int H, int rows, int cols, int vGap) {
            if (H <= 2) return;
            int innerW = W - 2 * PAD_SIDE_MARGIN - (cols - 1) * PAD_H_GAP;
            int cellW = innerW / cols;
            int innerH = H - (rows - 1) * vGap;
            int cellH = Math.max(1, innerH / rows);
            int n = g.getChildCount();
            for (int i = 0; i < n; i++) {
                g.getChildAt(i).measure(
                        MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY));
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int W = r - l;
            int H = b - t;
            int topY = mSbH;

            mToolbar.layout(0, topY, W, topY + TOOLBAR_H);

            int histH = Math.round(HIST_PANEL_H * mHistFrac);
            int histBottom = topY + TOOLBAR_H + histH;
            mHistoryPanel.layout(0, topY + TOOLBAR_H, W, histBottom);

            int dispY = histBottom;
            mDisplayWrap.layout(0, dispY, W, dispY + DISPLAY_H);

            int togY = dispY + DISPLAY_H;
            mSciToggleBtn.layout(8, togY + 1, 36, togY + 19);

            int padTop = togY + TOGGLE_H;
            int availAfterDisplay = H - (mSbH + TOOLBAR_H + DISPLAY_H + TOGGLE_H + PAD_BOTTOM_MARGIN);
            int sciH = Math.round(SCI_OPEN_H * mSciFrac);
            int stdH = availAfterDisplay - sciH;
            if (stdH < 80) stdH = 80;

            mSciPad.layout(0, padTop, W, padTop + Math.max(1, sciH));
            layoutGrid(mSciPad, W, sciH, 3, 4, 2);

            int stdTop = padTop + sciH;
            mStdPad.layout(0, stdTop, W, stdTop + stdH);
            int vGap = Math.round(4f - 2f * mSciFrac);
            layoutGrid(mStdPad, W, stdH, 5, 4, vGap);
        }

        private void layoutGrid(ViewGroup g, int W, int H, int rows, int cols, int vGap) {
            if (H <= 2) return;
            int innerW = W - 2 * PAD_SIDE_MARGIN - (cols - 1) * PAD_H_GAP;
            int cellW = innerW / cols;
            int extraW = innerW - cellW * cols;
            int startX = PAD_SIDE_MARGIN + extraW / 2;
            int innerH = H - (rows - 1) * vGap;
            int cellH = Math.max(1, innerH / rows);
            int extraH = innerH - cellH * rows;
            int startY = extraH / 2;
            int n = g.getChildCount();
            for (int i = 0; i < n; i++) {
                int row = i / cols;
                int col = i % cols;
                int cx = startX + col * (cellW + PAD_H_GAP);
                int cy = startY + row * (cellH + vGap);
                g.getChildAt(i).layout(cx, cy, cx + cellW, cy + cellH);
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            float x = ev.getX();
            float y = ev.getY();
            if (act == MotionEvent.ACTION_DOWN) {
                mDownX = x;
                mDownY = y;
                mDraggingHist = false;
                mDragStartFrac = mHistFrac;
            } else if (act == MotionEvent.ACTION_MOVE) {
                float dy = y - mDownY;
                float dx = x - mDownX;
                boolean inDisplay = mDownY >= mDisplayWrap.getTop() && mDownY <= mDisplayWrap.getBottom();
                if (inDisplay && Math.abs(dy) > mTouchSlop && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                    mDraggingHist = true;
                    if (mHistAnim != null) { mHistAnim.cancel(); mHistAnim = null; }
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!mDraggingHist) return super.onTouchEvent(ev);
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_MOVE) {
                float dy = ev.getY() - mDownY;
                float next = Math.max(0f, Math.min(1f, mDragStartFrac + dy / HIST_PANEL_H));
                applyHistoryFrac(next);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                mDraggingHist = false;
                boolean open = mHistFrac > (mHistOpen ? 0.72f : 0.25f);
                setHistoryOpen(open, true);
                return true;
            }
            return true;
        }
    }

    private void toggleScientific() {
        mSciOpen = !mSciOpen;
        if (mSciAnim != null) { mSciAnim.cancel(); mSciAnim = null; }
        mSciToggleBtn.swapGlyph(bmp(mSciOpen ? R.drawable.ic_collapse_sci : R.drawable.ic_expand_sci), 0.78f);
        if (mSciOpen) mSciPad.setVisibility(View.VISIBLE);
        mSciAnim = ValueAnimator.ofFloat(mSciFrac, mSciOpen ? 1f : 0f);
        mSciAnim.setDuration(220L);
        mSciAnim.setInterpolator(new DecelerateInterpolator(2.0f));
        mSciAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mSciFrac = (Float) va.getAnimatedValue();
                // Ramp alpha in second half (matches MotionScene framePosition 54..100)
                float a = Math.max(0f, Math.min(1f, (mSciFrac - 0.35f) / 0.65f));
                mSciPad.setAlpha(a);
                mRoot.requestLayout();
            }
        });
        mSciAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (!mSciOpen) mSciPad.setVisibility(View.INVISIBLE);
            }
        });
        mSciAnim.start();
    }

    private void setHistoryOpen(boolean open, boolean animate) {
        mHistOpen = open;
        if (mHistAnim != null) { mHistAnim.cancel(); mHistAnim = null; }
        if (open) {
            rebuildHistoryList();
            mHistoryPanel.setVisibility(View.VISIBLE);
            mExprHeader.setVisibility(View.VISIBLE);
        }
        updateHistoryToggleStyle();
        if (!animate) {
            applyHistoryFrac(open ? 1f : 0f);
            return;
        }
        mHistAnim = ValueAnimator.ofFloat(mHistFrac, open ? 1f : 0f);
        mHistAnim.setDuration(260L);
        mHistAnim.setInterpolator(new DecelerateInterpolator(2.1f));
        mHistAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                applyHistoryFrac((Float) va.getAnimatedValue());
            }
        });
        mHistAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (!mHistOpen) {
                    mHistoryPanel.setVisibility(View.INVISIBLE);
                    mExprHeader.setVisibility(View.GONE);
                }
            }
        });
        mHistAnim.start();
    }

    private void applyHistoryFrac(float frac) {
        mHistFrac = frac;
        if (frac > 0.01f && mHistoryPanel.getVisibility() != View.VISIBLE) {
            mHistoryPanel.setVisibility(View.VISIBLE);
        }
        if (frac > 0.01f && mExprHeader.getVisibility() != View.VISIBLE) {
            mExprHeader.setVisibility(View.VISIBLE);
        }
        // Shrink formula/preview rows slightly when "Current expression" header is visible
        // so mPreviewScroll NEVER overflows the fixed 72px display container.
        ViewGroup.LayoutParams flp = mFormulaScroll.getLayoutParams();
        ViewGroup.LayoutParams plp = mPreviewScroll.getLayoutParams();
        if (flp != null && plp != null) {
            int fH = Math.round(FORMULA_H - 10f * frac);
            int pH = Math.round(PREVIEW_H - 4f * frac);
            if (flp.height != fH) { flp.height = fH; mFormulaScroll.setLayoutParams(flp); }
            if (plp.height != pH) { plp.height = pH; mPreviewScroll.setLayoutParams(plp); }
        }
        mHistoryPanel.setAlpha(Math.max(0f, Math.min(1f, frac * 1.15f)));
        mExprHeader.setAlpha(Math.max(0f, Math.min(1f, (frac - 0.35f) / 0.65f)));
        mDragHandle.setAlpha(0.28f + 0.55f * frac);
        mRoot.requestLayout();
    }

    private void updateHistoryToggleStyle() {
        if (mHistOpen) {
            int tonal = mix(SURFACE_HISTORY, mAccent, 0.28f);
            mHistToggleBtn.setStyle(tonal, mix(SURFACE_HISTORY, mAccent, 0.42f), mAccent);
        } else {
            mHistToggleBtn.setStyle(0x00000000, SURFACE_PILL_PRS, INK_SECONDARY);
        }
    }

    private void toggleDegreeMode() {
        mDegreeMode = !mDegreeMode;
        updateModeUI(true);
        updateDisplay();
    }

    private void updateModeUI(boolean animate) {
        mModePill.setLabel(mDegreeMode ? "DEG" : "RAD", 8.5f, mBold);
        if (mModeKey != null) {
            Bitmap next = bmp(mDegreeMode ? R.drawable.glyph_mode_deg : R.drawable.glyph_mode_rad);
            if (animate) mModeKey.swapGlyph(next, 0.78f);
            else mModeKey.setGlyph(next, 0.78f);
        }
    }

    private void updateInvGlyphs(boolean animate) {
        swapOrSet(mSqrtKey, mInvMode ? R.drawable.glyph_op_sqr : R.drawable.glyph_op_sqrt, mInvMode ? 0.76f : 0.72f, animate);
        swapOrSet(mSinKey, mInvMode ? R.drawable.glyph_fun_arcsin : R.drawable.glyph_fun_sin, mInvMode ? 0.56f : 0.78f, animate);
        swapOrSet(mCosKey, mInvMode ? R.drawable.glyph_fun_arccos : R.drawable.glyph_fun_cos, mInvMode ? 0.56f : 0.78f, animate);
        swapOrSet(mTanKey, mInvMode ? R.drawable.glyph_fun_arctan : R.drawable.glyph_fun_tan, mInvMode ? 0.56f : 0.78f, animate);
        swapOrSet(mLnKey, mInvMode ? R.drawable.glyph_fun_exp : R.drawable.glyph_fun_ln, mInvMode ? 0.54f : 0.78f, animate);
        swapOrSet(mLogKey, mInvMode ? R.drawable.glyph_fun_10pow : R.drawable.glyph_fun_log, mInvMode ? 0.54f : 0.78f, animate);
    }

    private void swapOrSet(CalcKeyButton btn, int resId, float scale, boolean animate) {
        if (btn == null) return;
        Bitmap b = bmp(resId);
        if (animate) btn.swapGlyph(b, scale);
        else btn.setGlyph(b, scale);
    }

    @Override
    public void onBackPressed() {
        if (mHistOpen) {
            setHistoryOpen(false, true);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mRegistered) {
            registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME));
            mRegistered = true;
        }
        loadTheme(null);
        applyTheme();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mRegistered) {
            try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {}
            mRegistered = false;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("expr", mExpr.toString());
        out.putBoolean("done", mJustEval);
        out.putBoolean("deg", mDegreeMode);
        out.putBoolean("sci", mSciOpen);
        out.putBoolean("inv", mInvMode);
    }

    private void loadTheme(Intent extra) {
        ContentResolver cr = getContentResolver();
        String a = getStr(cr, "tassve_accent_color", "#D0BCFF");
        String o = getStr(cr, "tassve_accent_on_color", "#381E72");
        if (extra != null) {
            String ea = extra.getStringExtra("accent_color");
            String eo = extra.getStringExtra("accent_on_color");
            if (ea != null && ea.length() > 0) a = ea;
            if (eo != null && eo.length() > 0) o = eo;
        }
        mAccent = parse(a, 0xFFD0BCFF);
        mAccentOn = parse(o, 0xFF381E72);
    }

    private void applyTheme() {
        int opBg = mix(SURFACE_HISTORY, mAccent, 0.22f);
        int opPrs = mix(SURFACE_HISTORY, mAccent, 0.38f);
        int opInk = mix(INK_PRIMARY, mAccent, 0.38f);

        int clrBg = mix(SURFACE_HISTORY, mAccent, 0.36f);
        int clrPrs = mix(SURFACE_HISTORY, mAccent, 0.50f);
        int clrInk = mix(mAccent, 0xFFFFFFFF, 0.45f);

        for (CalcKeyButton k : mStdKeys) k.setStyle(SURFACE_STD, SURFACE_STD_PRS, INK_PRIMARY);
        for (CalcKeyButton k : mOpKeys) k.setStyle(opBg, opPrs, opInk);
        for (CalcKeyButton k : mSciKeys) k.setStyle(opBg, opPrs, opInk);
        if (mInvKey != null) mInvKey.setCheckedStyle(mAccent, mAccentOn);
        if (mClearKey != null) mClearKey.setStyle(clrBg, clrPrs, clrInk);
        if (mEqualsKey != null) mEqualsKey.setStyle(mAccent, mix(mAccent, 0xFFFFFFFF, 0.22f), mAccentOn);

        mOverflowBtn.setStyle(0x00000000, SURFACE_PILL_PRS, INK_SECONDARY);
        mSciToggleBtn.setStyle(SURFACE_STD, SURFACE_STD_PRS, mAccent);
        mModePill.setStyle(SURFACE_STD, SURFACE_STD_PRS, mAccent);
        updateHistoryToggleStyle();

        mPreviewView.setTextColor(mix(INK_SECONDARY, mAccent, 0.55f));
        mFormulaView.setTextColor(mJustEval ? mix(INK_PRIMARY, mAccent, 0.45f) : INK_PRIMARY);
    }

    private void onKey(String lbl) {
        if ("()".equals(lbl)) insertParen();
        else if ("%".equals(lbl)) {
            if (mExpr.length() > 0 && isDigitOrClose(mExpr.charAt(mExpr.length() - 1))) {
                mExpr.append('%');
                mJustEval = false;
                updateDisplay();
            }
        } else if (".".equals(lbl)) insertDecimal();
        else if (isOp(lbl.charAt(0))) insertOp(lbl.charAt(0));
        else appendRaw(lbl, true);
    }

    private void clearAll() {
        mExpr.setLength(0);
        mJustEval = false;
        mPreviewView.setTextColor(mix(INK_SECONDARY, mAccent, 0.55f));
        updateDisplay();
        // Pixel Calculator AC tonal display wash pulse (ArgbEvaluator)
        if (mClearWashAnim != null) { mClearWashAnim.cancel(); mClearWashAnim = null; }
        int peak = mix(SURFACE_WINDOW, mAccent, 0.24f);
        mClearWashAnim = ValueAnimator.ofObject(new ArgbEvaluator(), SURFACE_WINDOW, peak, SURFACE_WINDOW);
        mClearWashAnim.setDuration(240L);
        mClearWashAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mDisplayWrap.setBackgroundColor((Integer) va.getAnimatedValue());
            }
        });
        mClearWashAnim.start();
    }

    private void backspace() {
        mJustEval = false;
        int len = mExpr.length();
        if (len == 0) return;
        String s = mExpr.toString();
        String[] funcs = new String[] {
                "sin\u207b\u00b9(", "cos\u207b\u00b9(", "tan\u207b\u00b9(",
                "sin(", "cos(", "tan(", "log(", "ln(", "10^(", "e^(", "\u221a("
        };
        for (String f : funcs) {
            if (s.endsWith(f)) {
                mExpr.setLength(len - f.length());
                updateDisplay();
                return;
            }
        }
        mExpr.deleteCharAt(len - 1);
        updateDisplay();
    }

    private void appendRaw(String tok, boolean replaceOnDone) {
        if (mJustEval && replaceOnDone) mExpr.setLength(0);
        mJustEval = false;
        if (mExpr.length() < 64) mExpr.append(tok);
        updateDisplay();
    }

    private void insertOp(char op) {
        mJustEval = false;
        int len = mExpr.length();
        if (len == 0) {
            if (op == '\u2212') mExpr.append(op);
            updateDisplay();
            return;
        }
        char last = mExpr.charAt(len - 1);
        if (isOp(last)) {
            if (op == '\u2212' && last != '\u2212' && last != '+') mExpr.append(op);
            else mExpr.setCharAt(len - 1, op);
        } else if (last == '(') {
            if (op == '\u2212') mExpr.append(op);
        } else {
            mExpr.append(op);
        }
        updateDisplay();
    }

    private void insertDecimal() {
        if (mJustEval) { mExpr.setLength(0); mJustEval = false; }
        int i = mExpr.length() - 1;
        while (i >= 0 && (Character.isDigit(mExpr.charAt(i)) || mExpr.charAt(i) == '.')) {
            if (mExpr.charAt(i) == '.') return;
            i--;
        }
        if (mExpr.length() == 0 || !Character.isDigit(mExpr.charAt(mExpr.length() - 1))) {
            mExpr.append('0');
        }
        mExpr.append('.');
        updateDisplay();
    }

    private void insertParen() {
        if (mJustEval) { mExpr.setLength(0); mJustEval = false; }
        int open = 0;
        for (int i = 0; i < mExpr.length(); i++) {
            char c = mExpr.charAt(i);
            if (c == '(') open++;
            else if (c == ')' && open > 0) open--;
        }
        if (mExpr.length() > 0 && open > 0 && isDigitOrClose(mExpr.charAt(mExpr.length() - 1))) {
            mExpr.append(')');
        } else {
            mExpr.append('(');
        }
        updateDisplay();
    }

    private void evalFinal() {
        if (mExpr.length() == 0) return;
        String orig = mExpr.toString();
        try {
            String formatted = ExprParser.format(ExprParser.evaluate(orig, true, mDegreeMode))
                    .replace('-', '\u2212');
            mHistoryStore.add(ExprParser.formatGrouped(orig), formatted);
            rebuildHistoryList();

            mExpr.setLength(0);
            mExpr.append(formatted.replace(",", ""));
            mJustEval = true;

            mPreviewView.setText("");
            mFormulaView.setText(formatted);
            mFormulaView.setTextColor(mix(INK_PRIMARY, mAccent, 0.45f));
            scrollEnd(mFormulaScroll);

            if (mEvalAnim != null) { mEvalAnim.cancel(); mEvalAnim = null; }
            final int startInk = mAccent;
            final int endInk = mix(INK_PRIMARY, mAccent, 0.25f);
            final ArgbEvaluator argb = new ArgbEvaluator();
            mEvalAnim = ValueAnimator.ofFloat(0f, 1f);
            mEvalAnim.setDuration(220L);
            mEvalAnim.setInterpolator(new DecelerateInterpolator(2.0f));
            mEvalAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    float f = (Float) va.getAnimatedValue();
                    mFormulaView.setAnimTransform(18f * (1f - f), 0.78f + 0.22f * f);
                    mFormulaView.setTextColor((Integer) argb.evaluate(f, startInk, endInk));
                }
            });
            mEvalAnim.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) {
                    mFormulaView.setAnimTransform(0f, 1f);
                }
            });
            mEvalAnim.start();
        } catch (ExprParser.EvalException e) {
            mPreviewView.setTextColor(INK_ERROR);
            mPreviewView.setText(e.getMessage());
            scrollEnd(mPreviewScroll);
        }
    }

    private void updateDisplay() {
        mFormulaView.setTextColor(mJustEval ? mix(INK_PRIMARY, mAccent, 0.25f) : INK_PRIMARY);
        String raw = mExpr.toString();
        mFormulaView.setText(raw.length() == 0 ? "0" : ExprParser.formatGrouped(raw));
        scrollEnd(mFormulaScroll);

        mPreviewView.setTextColor(mix(INK_SECONDARY, mAccent, 0.55f));
        if (raw.length() == 0 || mJustEval || !hasOperation(raw)) {
            mPreviewView.setText("");
            return;
        }
        try {
            String res = ExprParser.format(ExprParser.evaluate(raw, true, mDegreeMode))
                    .replace('-', '\u2212');
            mPreviewView.setText(res);
            scrollEnd(mPreviewScroll);
        } catch (ExprParser.EvalException e) {
            if ("Can't divide by 0".equals(e.getMessage())) {
                mPreviewView.setTextColor(INK_ERROR);
                mPreviewView.setText(e.getMessage());
            } else {
                mPreviewView.setText("");
            }
        }
    }

    private void rebuildHistoryList() {
        mHistoryList.removeAllViews();
        ArrayList<HistoryStore.Entry> list = mHistoryStore.entries();
        if (list.isEmpty()) {
            mHistoryEmpty.setVisibility(View.VISIBLE);
            mHistoryScroll.setVisibility(View.GONE);
            return;
        }
        mHistoryEmpty.setVisibility(View.GONE);
        mHistoryScroll.setVisibility(View.VISIBLE);

        String lastDate = "";
        for (int i = 0; i < list.size(); i++) {
            final HistoryStore.Entry e = list.get(i);
            String label = HistoryStore.dateLabel(e.ts);
            if (!label.equals(lastDate)) {
                lastDate = label;
                TextView dh = new TextView(this);
                dh.setText(label);
                dh.setTypeface(mBold);
                dh.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
                dh.setTextColor(mAccent);
                dh.setPadding(2, i == 0 ? 0 : 8, 2, 2);
                mHistoryList.addView(dh);
            }

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(4, 3, 4, 4);

            TextView fTv = new TextView(this);
            fTv.setText(e.formula);
            fTv.setTypeface(mNorm);
            fTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
            fTv.setTextColor(INK_SECONDARY);
            fTv.setGravity(Gravity.RIGHT);
            fTv.setSingleLine(true);
            fTv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tap(v);
                    mExpr.setLength(0);
                    mExpr.append(e.formula.replace(",", ""));
                    mJustEval = false;
                    updateDisplay();
                    setHistoryOpen(false, true);
                }
            });
            item.addView(fTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView rTv = new TextView(this);
            rTv.setText(e.result);
            rTv.setTypeface(mBold);
            rTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15.5f);
            rTv.setTextColor(INK_PRIMARY);
            rTv.setGravity(Gravity.RIGHT);
            rTv.setSingleLine(true);
            rTv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tap(v);
                    mExpr.setLength(0);
                    mExpr.append(e.result.replace(",", ""));
                    mJustEval = true;
                    updateDisplay();
                    setHistoryOpen(false, true);
                }
            });
            item.addView(rTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            mHistoryList.addView(item);

            if (i < list.size() - 1) {
                View div = new View(this);
                div.setBackgroundColor(0x18FFFFFF);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                dlp.topMargin = 3;
                dlp.bottomMargin = 2;
                mHistoryList.addView(div, dlp);
            }
        }
    }

    private void showOverflowMenu() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.45f;
            lp.width = 160;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.TOP | Gravity.RIGHT;
            lp.x = 6;
            lp.y = mSbH + TOOLBAR_H;
            w.setAttributes(lp);
        }

        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(6, 6, 6, 6);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF211F26);
        bg.setCornerRadius(14f);
        bg.setStroke(1, 0x26FFFFFF);
        menu.setBackground(bg);

        menu.addView(menuRow(R.drawable.ic_clear_history, "Clear history", new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); showClearConfirm(); }
        }));
        menu.addView(menuRow(R.drawable.ic_copy, "Copy result", new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                String txt = mPreviewView.getText().length() > 0 ? mPreviewView.getText() : mFormulaView.getText();
                copyToClipboard(txt);
            }
        }));

        d.setContentView(menu);
        d.show();
    }

    private LinearLayout menuRow(int iconRes, String label, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(8, 8, 10, 8);
        row.setClickable(true);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp(iconRes));
        iv.setColorFilter(INK_PRIMARY, PorterDuff.Mode.SRC_IN);
        row.addView(iv, new LinearLayout.LayoutParams(15, 15));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        tv.setTextColor(INK_PRIMARY);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = 8;
        row.addView(tv, tlp);
        row.setOnClickListener(click);
        return row;
    }

    private void showClearConfirm() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.62f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.CENTER;
            w.setAttributes(lp);
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(14, 14, 14, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF211F26);
        bg.setCornerRadius(20f);
        bg.setStroke(1, 0x26FFFFFF);
        card.setBackground(bg);

        TextView msg = new TextView(this);
        msg.setText("Clear history and memory?");
        msg.setTypeface(mBold);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        msg.setTextColor(INK_PRIMARY);
        msg.setPadding(2, 0, 2, 12);
        card.addView(msg);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT);

        CalcKeyButton cancel = new CalcKeyButton(this);
        cancel.setLabel("Cancel", 10.5f, mBold);
        cancel.setStyle(0x00000000, SURFACE_PILL_PRS, INK_SECONDARY);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(56, 26);
        clp.rightMargin = 6;
        btns.addView(cancel, clp);

        CalcKeyButton clear = new CalcKeyButton(this);
        clear.setLabel("Clear", 10.5f, mBold);
        clear.setStyle(mAccent, mix(mAccent, 0xFFFFFFFF, 0.22f), mAccentOn);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mHistoryStore.clear();
                rebuildHistoryList();
                d.dismiss();
            }
        });
        btns.addView(clear, new LinearLayout.LayoutParams(56, 26));
        card.addView(btns);

        FrameLayout wrap = new FrameLayout(this);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(14, 0, 14, 0);
        wrap.addView(card, wlp);
        d.setContentView(wrap);
        d.show();
    }

    private void copyToClipboard(String txt) {
        if (txt == null || txt.length() == 0) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Calculator", txt));
            Toast.makeText(this, "Text copied", Toast.LENGTH_SHORT).show();
        }
    }

    private Bitmap bmp(int resId) {
        String k = String.valueOf(resId);
        Bitmap b = mBmpCache.get(k);
        if (b == null) {
            b = BitmapFactory.decodeResource(getResources(), resId);
            if (b != null) mBmpCache.put(k, b);
        }
        return b;
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private static void scrollEnd(final HorizontalScrollView sv) {
        sv.post(new Runnable() {
            @Override public void run() { sv.fullScroll(View.FOCUS_RIGHT); }
        });
    }

    private static boolean hasOperation(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isOp(c) || c == '%' || c == '^' || c == '!' || c == '\u00b2'
                    || c == '\u03c0' || c == '\u221a' || c == 'e' || (c >= 'a' && c <= 'z')) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOp(char c) {
        return c == '+' || c == '\u2212' || c == '-' || c == '\u00d7' || c == '*' || c == '\u00f7' || c == '/';
    }

    private static boolean isDigitOrClose(char c) {
        return (c >= '0' && c <= '9') || c == ')' || c == '%' || c == '!' || c == '\u00b2' || c == '\u03c0' || c == 'e';
    }

    private static void tap(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v != null && v.length() > 0) ? v : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int parse(String hex, int def) {
        try { return Color.parseColor(hex); } catch (Throwable ignored) { return def; }
    }
}
