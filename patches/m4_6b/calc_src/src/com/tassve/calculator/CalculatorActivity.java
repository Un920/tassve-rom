package com.tassve.calculator;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Pixel Material 3 Calculator (M4.7D):
 *  - Zero-clipping auto-sizing + HorizontalScrollView expression AND preview output
 *  - Tactile press scale + tonal ripple on every circular key & strip button
 *  - Smooth expression-to-result slide/scale transition on `=`
 *  - Smooth animated collapsible scientific strip + rotating chevron
 *  - Custom M3 rounded History dialog (zero Holo AlertDialog)
 *  - Live com.tassve.ACTION_THEME_CHANGED & animation scale reactive
 */
public final class CalculatorActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int SURFACE_WINDOW = 0xFF121116;
    private static final int SURFACE_CARD = 0xFF1D1B24;
    private static final int SURFACE_CARD_PRS = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int INK_HINT = 0xFF847F90;
    private static final int INK_ERROR = 0xFFFFB4AB;

    private static final int SCI_STRIP_HEIGHT_PX = 24;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mSciOpen = false;
    private boolean mJustEval = false;
    private boolean mRegistered = false;

    private final StringBuilder mExpr = new StringBuilder();
    private final ArrayList<String> mHistory = new ArrayList<String>();

    private Typeface mBold;
    private Typeface mNorm;
    private LinearLayout mDisplayCard;
    private HorizontalScrollView mExprScroll;
    private HorizontalScrollView mPreviewScroll;
    private TextView mExprView;
    private TextView mPreviewView;
    private LinearLayout mSciStrip;
    private ImageView mSciToggleIcon;
    private FrameLayout mSciToggleBtn;
    private LinearLayout mHistBtn;
    private TextView mHistLabel;
    private ImageView mHistIcon;
    private TextView mClearBtn;
    private TextView mEqualsBtn;
    private final ArrayList<TextView> mOpBtns = new ArrayList<TextView>();
    private final ArrayList<TextView> mSciBtns = new ArrayList<TextView>();
    private final ArrayList<TextView> mUtilBtns = new ArrayList<TextView>();
    private ValueAnimator mSciAnim;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            loadTheme(i);
            applyTheme();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        loadTheme(null);
        if (savedInstanceState != null) {
            String s = savedInstanceState.getString("expr");
            if (s != null) mExpr.append(s);
            mJustEval = savedInstanceState.getBoolean("done", false);
        }

        int sbH = statusBarPx();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE_WINDOW);

        // Curved bottom-rounded display container (flush top under translucent status bar)
        mDisplayCard = new LinearLayout(this);
        mDisplayCard.setOrientation(LinearLayout.VERTICAL);
        mDisplayCard.setGravity(Gravity.BOTTOM | Gravity.RIGHT);
        GradientDrawable dispBg = new GradientDrawable();
        dispBg.setColor(SURFACE_CARD);
        dispBg.setCornerRadii(new float[] { 0, 0, 0, 0, 18, 18, 18, 18 });
        mDisplayCard.setBackground(dispBg);
        mDisplayCard.setPadding(12, sbH + 2, 12, 6);

        // Top History chip row
        LinearLayout dispTop = new LinearLayout(this);
        dispTop.setOrientation(LinearLayout.HORIZONTAL);
        dispTop.setGravity(Gravity.CENTER_VERTICAL);
        mHistBtn = new LinearLayout(this);
        mHistBtn.setOrientation(LinearLayout.HORIZONTAL);
        mHistBtn.setGravity(Gravity.CENTER_VERTICAL);
        mHistBtn.setPadding(6, 3, 8, 3);
        mHistBtn.setBackground(pillSelector(0x00000000, SURFACE_CARD_PRS, 10f));
        attachPressScale(mHistBtn, 0.92f);
        mHistIcon = new ImageView(this);
        mHistIcon.setImageResource(R.drawable.ic_history);
        mHistBtn.addView(mHistIcon, new LinearLayout.LayoutParams(11, 11));
        mHistLabel = new TextView(this);
        mHistLabel.setText(" History");
        mHistLabel.setTypeface(mNorm);
        mHistLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        mHistLabel.setIncludeFontPadding(false);
        mHistBtn.addView(mHistLabel);
        mHistBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHistory(); }
        });
        dispTop.addView(mHistBtn);
        dispTop.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        mDisplayCard.addView(dispTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mDisplayCard.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        // Primary expression display: generous 42px height + auto-size + HorizontalScrollView (zero crop!)
        mExprScroll = new HorizontalScrollView(this);
        mExprScroll.setHorizontalScrollBarEnabled(false);
        mExprScroll.setFillViewport(true);
        mExprView = new TextView(this);
        mExprView.setTypeface(mBold);
        mExprView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 27f);
        mExprView.setTextColor(INK_PRIMARY);
        mExprView.setSingleLine(true);
        mExprView.setIncludeFontPadding(false);
        mExprView.setPadding(2, 4, 2, 4);
        mExprView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        mExprScroll.addView(mExprView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mDisplayCard.addView(mExprScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 34));

        // Secondary live preview output: own HorizontalScrollView + auto-size (zero crop!)
        mPreviewScroll = new HorizontalScrollView(this);
        mPreviewScroll.setHorizontalScrollBarEnabled(false);
        mPreviewScroll.setFillViewport(true);
        mPreviewView = new TextView(this);
        mPreviewView.setTypeface(mNorm);
        mPreviewView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        mPreviewView.setTextColor(INK_SECONDARY);
        mPreviewView.setSingleLine(true);
        mPreviewView.setIncludeFontPadding(false);
        mPreviewView.setPadding(2, 1, 2, 1);
        mPreviewView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        mPreviewScroll.addView(mPreviewView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mDisplayCard.addView(mPreviewScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 20));

        root.addView(mDisplayCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Quick scientific bar + animated toggle chevron
        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(10, 4, 10, 2);

        String[] quickSci = new String[] { "\u221a", "\u03c0", "^", "!" };
        String[] quickTok = new String[] { "\u221a(", "\u03c0", "^", "!" };
        for (int i = 0; i < quickSci.length; i++) {
            final String tok = quickTok[i];
            TextView b = makeTextKey(quickSci[i], 11.5f, mNorm);
            attachPressScale(b, 0.90f);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { tap(v); appendToken(tok, false); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 20, 1f);
            lp.rightMargin = 4;
            toggleRow.addView(b, lp);
            mSciBtns.add(b);
        }

        mSciToggleBtn = new FrameLayout(this);
        mSciToggleIcon = new ImageView(this);
        mSciToggleIcon.setImageResource(R.drawable.ic_chevron_down);
        mSciToggleBtn.addView(mSciToggleIcon, new FrameLayout.LayoutParams(14, 14, Gravity.CENTER));
        attachPressScale(mSciToggleBtn, 0.88f);
        mSciToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleScientific(); }
        });
        toggleRow.addView(mSciToggleBtn, new LinearLayout.LayoutParams(28, 20));
        root.addView(toggleRow);

        // Smoothly collapsible scientific row (sin, cos, tan, ln, log)
        mSciStrip = new LinearLayout(this);
        mSciStrip.setOrientation(LinearLayout.HORIZONTAL);
        mSciStrip.setGravity(Gravity.CENTER_VERTICAL);
        mSciStrip.setPadding(10, 1, 10, 1);
        mSciStrip.setAlpha(0f);
        mSciStrip.setVisibility(View.GONE);
        String[] extSci = new String[] { "sin", "cos", "tan", "ln", "log" };
        for (int i = 0; i < extSci.length; i++) {
            final String tok = extSci[i] + "(";
            TextView b = makeTextKey(extSci[i], 10f, mNorm);
            attachPressScale(b, 0.90f);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { tap(v); appendToken(tok, false); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 20, 1f);
            if (i < extSci.length - 1) lp.rightMargin = 4;
            mSciStrip.addView(b, lp);
            mSciBtns.add(b);
        }
        root.addView(mSciStrip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));

        // Circular Material 3 keypad (5x4 grid, 36px circles guarantee zero crop with scientific strip open!)
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(8, 3, 8, 6);
        String[][] rows = new String[][] {
                { "AC", "()", "%", "\u00f7" },
                { "7", "8", "9", "\u00d7" },
                { "4", "5", "6", "\u2212" },
                { "1", "2", "3", "+" },
                { "0", ".", "DEL", "=" }
        };
        int cellSz = 34;
        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, cellSz);
            if (r < rows.length - 1) rlp.bottomMargin = 4;

            for (int c = 0; c < rows[r].length; c++) {
                final String lbl = rows[r][c];
                boolean isOp = "\u00f7".equals(lbl) || "\u00d7".equals(lbl) || "\u2212".equals(lbl) || "+".equals(lbl);
                boolean isEq = "=".equals(lbl);
                boolean isAc = "AC".equals(lbl);
                boolean isUtil = "()".equals(lbl) || "%".equals(lbl);
                boolean isDel = "DEL".equals(lbl);

                LinearLayout cellWrap = new LinearLayout(this);
                cellWrap.setGravity(Gravity.CENTER);

                if (isDel) {
                    ImageView iv = new ImageView(this);
                    iv.setImageResource(R.drawable.ic_backspace);
                    iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                    iv.setPadding(9, 9, 9, 9);
                    iv.setBackground(circleSelector(SURFACE_CARD, SURFACE_CARD_PRS));
                    iv.setColorFilter(INK_PRIMARY, PorterDuff.Mode.SRC_IN);
                    attachPressScale(iv, 0.89f);
                    iv.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { tap(v); backspace(); }
                    });
                    iv.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) { tap(v); clearAll(); return true; }
                    });
                    cellWrap.addView(iv, new LinearLayout.LayoutParams(cellSz, cellSz));
                } else {
                    TextView btn = makeTextKey(lbl, isOp || isEq ? 17.5f : (isAc || isUtil ? 12f : 15.5f),
                            isOp || isEq || !isUtil ? mBold : mNorm);
                    attachPressScale(btn, 0.89f);
                    if (isEq) {
                        mEqualsBtn = btn;
                    } else if (isAc) {
                        mClearBtn = btn;
                    } else if (isOp) {
                        mOpBtns.add(btn);
                    } else if (isUtil) {
                        mUtilBtns.add(btn);
                    } else {
                        btn.setBackground(circleSelector(SURFACE_CARD, SURFACE_CARD_PRS));
                        btn.setTextColor(INK_PRIMARY);
                    }
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { tap(v); onKey(lbl); }
                    });
                    cellWrap.addView(btn, new LinearLayout.LayoutParams(isAc ? 46 : cellSz, cellSz));
                }
                row.addView(cellWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            pad.addView(row, rlp);
        }
        root.addView(pad);

        setContentView(root);
        applyTheme();
        updateDisplay();
    }

    private void toggleScientific() {
        mSciOpen = !mSciOpen;
        if (mSciAnim != null) { mSciAnim.cancel(); mSciAnim = null; }
        long dur = animMs(210L);
        if (dur <= 0L) {
            ViewGroup.LayoutParams lp = mSciStrip.getLayoutParams();
            lp.height = mSciOpen ? SCI_STRIP_HEIGHT_PX : 0;
            mSciStrip.setLayoutParams(lp);
            mSciStrip.setAlpha(mSciOpen ? 1f : 0f);
            mSciStrip.setVisibility(mSciOpen ? View.VISIBLE : View.GONE);
            mSciToggleIcon.setRotation(mSciOpen ? 180f : 0f);
            return;
        }
        mSciToggleIcon.animate().rotation(mSciOpen ? 180f : 0f).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        final int startH = mSciStrip.getVisibility() == View.VISIBLE ? mSciStrip.getHeight() : 0;
        final int endH = mSciOpen ? SCI_STRIP_HEIGHT_PX : 0;
        if (mSciOpen) mSciStrip.setVisibility(View.VISIBLE);
        mSciAnim = ValueAnimator.ofInt(startH, endH);
        mSciAnim.setDuration(dur);
        mSciAnim.setInterpolator(mSciOpen ? new DecelerateInterpolator(2.0f) : new AccelerateInterpolator(1.5f));
        mSciAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                int h = (Integer) va.getAnimatedValue();
                ViewGroup.LayoutParams lp = mSciStrip.getLayoutParams();
                lp.height = h;
                mSciStrip.setLayoutParams(lp);
                mSciStrip.setAlpha(Math.max(0f, Math.min(1f, h / (float) SCI_STRIP_HEIGHT_PX)));
            }
        });
        mSciAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (!mSciOpen) mSciStrip.setVisibility(View.GONE);
            }
        });
        mSciAnim.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mRegistered) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mRegistered = true; }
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
        mAnimScale = readAnimScale(cr);
    }

    private void applyTheme() {
        int opBg = mix(SURFACE_CARD, mAccent, 0.25f);
        int opPrs = mix(SURFACE_CARD, mAccent, 0.42f);
        for (TextView b : mOpBtns) {
            b.setBackground(circleSelector(opBg, opPrs));
            b.setTextColor(mAccent);
        }
        int utilBg = mix(SURFACE_CARD, mAccent, 0.16f);
        for (TextView b : mUtilBtns) {
            b.setBackground(circleSelector(utilBg, opPrs));
            b.setTextColor(INK_PRIMARY);
        }
        if (mClearBtn != null) {
            int acBg = mix(SURFACE_CARD, mAccent, 0.34f);
            mClearBtn.setBackground(pillSelector(acBg, opPrs, 18f));
            mClearBtn.setTextColor(mix(mAccent, 0xFFFFFFFF, 0.25f));
        }
        if (mEqualsBtn != null) {
            mEqualsBtn.setBackground(circleSelector(mAccent, mix(mAccent, 0xFFFFFFFF, 0.22f)));
            mEqualsBtn.setTextColor(mAccentOn);
        }
        for (TextView b : mSciBtns) {
            b.setTextColor(mix(INK_SECONDARY, mAccent, 0.22f));
            b.setBackground(pillSelector(0x00000000, SURFACE_CARD_PRS, 10f));
        }
        if (mSciToggleBtn != null) {
            mSciToggleBtn.setBackground(pillSelector(SURFACE_CARD_PRS, mix(SURFACE_CARD_PRS, mAccent, 0.25f), 10f));
            mSciToggleIcon.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
        }
        int hc = mix(INK_SECONDARY, mAccent, 0.28f);
        mHistLabel.setTextColor(hc);
        mHistIcon.setColorFilter(hc, PorterDuff.Mode.SRC_IN);
    }

    private void onKey(String lbl) {
        if ("AC".equals(lbl)) clearAll();
        else if ("=".equals(lbl)) evalFinal();
        else if ("()".equals(lbl)) insertParen();
        else if ("%".equals(lbl)) {
            if (mExpr.length() > 0 && isDigitOrClose(mExpr.charAt(mExpr.length() - 1))) {
                mExpr.append('%');
                mJustEval = false;
                updateDisplay();
            }
        } else if (".".equals(lbl)) insertDecimal();
        else if (isOp(lbl.charAt(0))) insertOp(lbl.charAt(0));
        else appendToken(lbl, true);
    }

    private void clearAll() {
        mExpr.setLength(0);
        mJustEval = false;
        mPreviewView.setTextColor(INK_SECONDARY);
        long dur = animMs(140L);
        if (dur > 0L) {
            mExprView.animate().cancel();
            mExprView.setAlpha(0.35f);
            mExprView.animate().alpha(1f).setDuration(dur).start();
        }
        updateDisplay();
    }

    private void backspace() {
        mJustEval = false;
        int len = mExpr.length();
        if (len == 0) return;
        String s = mExpr.toString();
        for (String f : new String[] { "sin(", "cos(", "tan(", "log(", "ln(", "\u221a(" }) {
            if (s.endsWith(f)) { mExpr.setLength(len - f.length()); updateDisplay(); return; }
        }
        mExpr.deleteCharAt(len - 1);
        updateDisplay();
    }

    private void appendToken(String tok, boolean replace) {
        if (mJustEval && replace) mExpr.setLength(0);
        mJustEval = false;
        if (mExpr.length() < 48) mExpr.append(tok);
        updateDisplay();
    }

    private void insertOp(char op) {
        mJustEval = false;
        int len = mExpr.length();
        if (len == 0) { if (op == '\u2212') mExpr.append(op); updateDisplay(); return; }
        char last = mExpr.charAt(len - 1);
        if (isOp(last)) {
            if (op == '\u2212' && last != '\u2212' && last != '+') mExpr.append(op);
            else mExpr.setCharAt(len - 1, op);
        } else if (last == '(') {
            if (op == '\u2212') mExpr.append(op);
        } else mExpr.append(op);
        updateDisplay();
    }

    private void insertDecimal() {
        if (mJustEval) { mExpr.setLength(0); mJustEval = false; }
        int i = mExpr.length() - 1;
        while (i >= 0 && (Character.isDigit(mExpr.charAt(i)) || mExpr.charAt(i) == '.')) {
            if (mExpr.charAt(i) == '.') return;
            i--;
        }
        if (mExpr.length() == 0 || !Character.isDigit(mExpr.charAt(mExpr.length() - 1))) mExpr.append('0');
        mExpr.append('.');
        updateDisplay();
    }

    private void insertParen() {
        if (mJustEval) { mExpr.setLength(0); mJustEval = false; }
        int open = 0;
        for (int i = 0; i < mExpr.length(); i++) {
            char c = mExpr.charAt(i);
            if (c == '(') open++; else if (c == ')' && open > 0) open--;
        }
        if (mExpr.length() > 0 && open > 0 && isDigitOrClose(mExpr.charAt(mExpr.length() - 1))) mExpr.append(')');
        else mExpr.append('(');
        updateDisplay();
    }

    private void evalFinal() {
        if (mExpr.length() == 0) return;
        String orig = mExpr.toString();
        try {
            String res = ExprParser.format(ExprParser.evaluate(orig, true));
            mHistory.add(0, orig + " = " + res);
            if (mHistory.size() > 15) mHistory.remove(mHistory.size() - 1);
            mExpr.setLength(0);
            mExpr.append(res.replace('-', '\u2212'));
            mJustEval = true;
            long dur = animMs(210L);
            mPreviewView.setText("");
            updateExprText();
            if (dur > 0L) {
                mExprView.animate().cancel();
                mExprView.setTranslationY(18f);
                mExprView.setScaleX(0.84f);
                mExprView.setScaleY(0.84f);
                mExprView.setAlpha(0.35f);
                mExprView.setTextColor(mAccent);
                mExprView.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(dur).setInterpolator(new DecelerateInterpolator(2.1f))
                        .withEndAction(new Runnable() {
                            @Override public void run() { mExprView.setTextColor(INK_PRIMARY); }
                        }).start();
            } else {
                mExprView.setTextColor(INK_PRIMARY);
            }
        } catch (ExprParser.EvalException e) {
            mPreviewView.setTextColor(INK_ERROR);
            setPreviewText(e.getMessage());
        }
    }

    private void updateDisplay() {
        mExprView.setTextColor(INK_PRIMARY);
        updateExprText();
        mPreviewView.setTextColor(INK_SECONDARY);
        if (mExpr.length() == 0 || mJustEval) { setPreviewText(""); return; }
        String raw = mExpr.toString();
        boolean hasOp = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (isOp(c) || c == '%' || c == '^' || c == '!' || c == '\u03c0' || c == '\u221a' || (c >= 'a' && c <= 'z')) {
                hasOp = true;
                break;
            }
        }
        if (!hasOp) { setPreviewText(""); return; }
        try {
            setPreviewText(ExprParser.format(ExprParser.evaluate(raw, true)).replace('-', '\u2212'));
        } catch (ExprParser.EvalException e) {
            if ("Can't divide by 0".equals(e.getMessage())) {
                mPreviewView.setTextColor(INK_ERROR);
                setPreviewText(e.getMessage());
            } else {
                setPreviewText("");
            }
        }
    }

    private void updateExprText() {
        String s = mExpr.toString();
        mExprView.setText(s.length() == 0 ? "0" : s);
        int len = s.length();
        float sz = len > 19 ? 14f : (len > 14 ? 16.5f : (len > 10 ? 20f : (len > 7 ? 24f : 27.5f)));
        mExprView.setTextSize(TypedValue.COMPLEX_UNIT_PX, sz);
        mExprScroll.post(new Runnable() {
            @Override public void run() { mExprScroll.fullScroll(View.FOCUS_RIGHT); }
        });
    }

    private void setPreviewText(String txt) {
        mPreviewView.setText(txt);
        int len = txt != null ? txt.length() : 0;
        float sz = len > 16 ? 11.5f : (len > 11 ? 13.5f : 15.5f);
        mPreviewView.setTextSize(TypedValue.COMPLEX_UNIT_PX, sz);
        mPreviewScroll.post(new Runnable() {
            @Override public void run() { mPreviewScroll.fullScroll(View.FOCUS_RIGHT); }
        });
    }

    private void showHistory() {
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
        card.setPadding(12, 12, 12, 10);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF211F26);
        bg.setCornerRadius(21f);
        bg.setStroke(1, 0x26FFFFFF);
        card.setBackground(bg);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("History");
        tvTitle.setTypeface(mBold);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13.5f);
        tvTitle.setTextColor(INK_PRIMARY);
        tvTitle.setPadding(4, 0, 4, 8);
        card.addView(tvTitle);

        if (mHistory.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No calculations yet");
            empty.setTypeface(mNorm);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            empty.setTextColor(INK_HINT);
            empty.setPadding(4, 8, 4, 10);
            card.addView(empty);
        } else {
            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (final String item : mHistory) {
                TextView row = new TextView(this);
                row.setText(item);
                row.setTypeface(mNorm);
                row.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
                row.setTextColor(INK_PRIMARY);
                row.setPadding(8, 7, 8, 7);
                row.setBackground(pillSelector(SURFACE_CARD, SURFACE_CARD_PRS, 10f));
                attachPressScale(row, 0.96f);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int eq = item.lastIndexOf(" = ");
                        if (eq > 0) {
                            mExpr.setLength(0);
                            mExpr.append(item.substring(eq + 3).replace('-', '\u2212'));
                            mJustEval = true;
                            updateDisplay();
                        }
                        d.dismiss();
                    }
                });
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = 4;
                list.addView(row, rlp);
            }
            sv.addView(list);
            card.addView(sv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.min(130, mHistory.size() * 30)));
        }

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT);
        btns.setPadding(0, 8, 0, 0);
        if (!mHistory.isEmpty()) {
            TextView clr = dialogBtn("Clear", INK_SECONDARY, new View.OnClickListener() {
                @Override public void onClick(View v) { mHistory.clear(); d.dismiss(); }
            });
            btns.addView(clr);
        }
        TextView close = dialogBtn("Close", mAccent, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        btns.addView(close);
        card.addView(btns);

        FrameLayout wrap = new FrameLayout(this);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(12, 0, 12, 0);
        wrap.addView(card, wlp);
        d.setContentView(wrap);
        d.show();

        long dur = animMs(180L);
        if (dur > 0L) {
            card.setScaleX(0.90f);
            card.setScaleY(0.90f);
            card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(1.9f)).start();
        }
    }

    private TextView dialogBtn(String txt, int col, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        tv.setTextColor(col);
        tv.setPadding(12, 6, 12, 6);
        tv.setBackground(pillSelector(0x00000000, SURFACE_CARD_PRS, 12f));
        attachPressScale(tv, 0.92f);
        tv.setOnClickListener(click);
        return tv;
    }

    private void attachPressScale(final View v, final float pressedScale) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                long downDur = animMs(55L);
                long upDur = animMs(115L);
                if (act == MotionEvent.ACTION_DOWN) {
                    if (downDur > 0L) view.animate().scaleX(pressedScale).scaleY(pressedScale).setDuration(downDur).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (upDur > 0L) view.animate().scaleX(1f).scaleY(1f).setDuration(upDur)
                            .setInterpolator(new DecelerateInterpolator(1.8f)).start();
                    else { view.setScaleX(1f); view.setScaleY(1f); }
                }
                return false;
            }
        });
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private TextView makeTextKey(String txt, float px, Typeface tf) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTypeface(tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setClickable(true);
        return tv;
    }

    private long animMs(long base) { return Math.round(base * mAnimScale); }

    private static float readAnimScale(ContentResolver cr) {
        try {
            return Math.max(0f, Math.min(2f, Settings.Global.getFloat(cr, "animator_duration_scale")));
        } catch (Throwable ignored) {
            try { return Math.max(0f, Math.min(2f, Float.parseFloat(getStr(cr, "tassve_anim_scale", "0.5")))); }
            catch (Throwable ignored2) { return 0.5f; }
        }
    }

    private static boolean isOp(char c) { return c == '+' || c == '\u2212' || c == '-' || c == '\u00d7' || c == '*' || c == '\u00f7' || c == '/'; }
    private static boolean isDigitOrClose(char c) { return (c >= '0' && c <= '9') || c == ')' || c == '%' || c == '!' || c == '\u03c0'; }
    private static void tap(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }

    private static StateListDrawable circleSelector(int n, int p) {
        GradientDrawable pn = new GradientDrawable(); pn.setShape(GradientDrawable.OVAL); pn.setColor(p);
        GradientDrawable nn = new GradientDrawable(); nn.setShape(GradientDrawable.OVAL); nn.setColor(n);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, pn);
        s.addState(new int[] {}, nn);
        return s;
    }

    private static StateListDrawable pillSelector(int n, int p, float r) {
        GradientDrawable pn = new GradientDrawable(); pn.setCornerRadius(r); pn.setColor(p);
        GradientDrawable nn = new GradientDrawable(); nn.setCornerRadius(r); nn.setColor(n);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, pn);
        s.addState(new int[] {}, nn);
        return s;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try { String v = Settings.System.getString(cr, k); return (v == null || v.trim().length() == 0) ? def : v.trim(); }
        catch (Throwable ignored) { return def; }
    }

    private static int parse(String hex, int def) {
        try { return Color.parseColor(hex.trim()); } catch (Throwable ignored) { return def; }
    }
}
