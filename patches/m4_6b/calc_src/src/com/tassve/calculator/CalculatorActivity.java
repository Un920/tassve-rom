package com.tassve.calculator;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Pixel M3 Calculator (M4.6B):
 *  - Bottom-rounded display container (#1D1B24, 24dp = 18px bottom corners)
 *  - Collapsible scientific strip (sqrt, pi, ^, !, sin, cos, tan, ln) + history
 *  - True circular Material 3 buttons (digits #1D1B24, tonal operators, accent AC & =)
 *  - Live com.tassve.ACTION_THEME_CHANGED recoloring
 */
public final class CalculatorActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int SURFACE_WINDOW = 0xFF121116;
    private static final int SURFACE_CARD = 0xFF1D1B24;
    private static final int SURFACE_CARD_PRS = 0xFF2B2933;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int INK_ERROR = 0xFFFFB4AB;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private boolean mSciOpen = false;
    private boolean mJustEval = false;
    private boolean mRegistered = false;

    private final StringBuilder mExpr = new StringBuilder();
    private final ArrayList<String> mHistory = new ArrayList<String>();

    private LinearLayout mDisplayCard;
    private HorizontalScrollView mExprScroll;
    private TextView mExprView;
    private TextView mPreviewView;
    private LinearLayout mSciStrip;
    private TextView mSciToggle;
    private TextView mHistBtn;
    private TextView mClearBtn;
    private TextView mEqualsBtn;
    private final ArrayList<TextView> mOpBtns = new ArrayList<TextView>();
    private final ArrayList<TextView> mSciBtns = new ArrayList<TextView>();
    private final ArrayList<TextView> mUtilBtns = new ArrayList<TextView>();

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
        loadTheme(null);
        if (savedInstanceState != null) {
            String s = savedInstanceState.getString("expr");
            if (s != null) mExpr.append(s);
            mJustEval = savedInstanceState.getBoolean("done", false);
        }

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);
        int sbH = statusBarPx();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE_WINDOW);

        // Curved bottom-rounded display container (flush top under translucent status bar!)
        mDisplayCard = new LinearLayout(this);
        mDisplayCard.setOrientation(LinearLayout.VERTICAL);
        mDisplayCard.setGravity(Gravity.BOTTOM | Gravity.RIGHT);
        GradientDrawable dispBg = new GradientDrawable();
        dispBg.setColor(SURFACE_CARD);
        dispBg.setCornerRadii(new float[] { 0, 0, 0, 0, 18, 18, 18, 18 });
        mDisplayCard.setBackground(dispBg);
        mDisplayCard.setPadding(12, sbH + 4, 12, 8);

        // Small history pill row at top-left of display card
        LinearLayout dispTop = new LinearLayout(this);
        dispTop.setOrientation(LinearLayout.HORIZONTAL);
        dispTop.setGravity(Gravity.CENTER_VERTICAL);
        mHistBtn = new TextView(this);
        mHistBtn.setText("History");
        mHistBtn.setTypeface(norm);
        mHistBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        mHistBtn.setTextColor(INK_SECONDARY);
        mHistBtn.setPadding(6, 2, 6, 2);
        mHistBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHistory(); }
        });
        dispTop.addView(mHistBtn);
        dispTop.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        mDisplayCard.addView(dispTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mDisplayCard.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        mExprScroll = new HorizontalScrollView(this);
        mExprScroll.setHorizontalScrollBarEnabled(false);
        mExprScroll.setFillViewport(true);
        mExprView = new TextView(this);
        mExprView.setTypeface(bold);
        mExprView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 28f);
        mExprView.setTextColor(INK_PRIMARY);
        mExprView.setSingleLine(true);
        mExprView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        mExprScroll.addView(mExprView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mDisplayCard.addView(mExprScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 34));

        mPreviewView = new TextView(this);
        mPreviewView.setTypeface(norm);
        mPreviewView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        mPreviewView.setTextColor(INK_SECONDARY);
        mPreviewView.setSingleLine(true);
        mPreviewView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        mDisplayCard.addView(mPreviewView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 20));

        root.addView(mDisplayCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Thin collapsible scientific bar + toggle row
        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(10, 4, 10, 2);

        String[] quickSci = new String[] { "\u221a", "\u03c0", "^", "!" };
        String[] quickTok = new String[] { "\u221a(", "\u03c0", "^", "!" };
        for (int i = 0; i < quickSci.length; i++) {
            final String tok = quickTok[i];
            TextView b = makeTextKey(quickSci[i], 11.5f, norm);
            b.setPadding(0, 2, 0, 2);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { tap(v); appendToken(tok, false); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 20, 1f);
            lp.rightMargin = 4;
            toggleRow.addView(b, lp);
            mSciBtns.add(b);
        }

        mSciToggle = makeTextKey("\u25be", 12f, bold);
        mSciToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mSciOpen = !mSciOpen;
                mSciStrip.setVisibility(mSciOpen ? View.VISIBLE : View.GONE);
                mSciToggle.setText(mSciOpen ? "\u25b4" : "\u25be");
            }
        });
        toggleRow.addView(mSciToggle, new LinearLayout.LayoutParams(28, 20));
        root.addView(toggleRow);

        // Expandable scientific row (sin, cos, tan, ln, log)
        mSciStrip = new LinearLayout(this);
        mSciStrip.setOrientation(LinearLayout.HORIZONTAL);
        mSciStrip.setPadding(10, 2, 10, 2);
        mSciStrip.setVisibility(View.GONE);
        String[] extSci = new String[] { "sin", "cos", "tan", "ln", "log" };
        for (int i = 0; i < extSci.length; i++) {
            final String tok = extSci[i] + "(";
            TextView b = makeTextKey(extSci[i], 10f, norm);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { tap(v); appendToken(tok, false); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 22, 1f);
            if (i < extSci.length - 1) lp.rightMargin = 4;
            mSciStrip.addView(b, lp);
            mSciBtns.add(b);
        }
        root.addView(mSciStrip);

        // True circular Material 3 keypad (5x4 grid, 39x39px exact circles on 240px width!)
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
        int cellSz = 38;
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
                    iv.setPadding(10, 10, 10, 10);
                    iv.setBackground(circleSelector(SURFACE_CARD, SURFACE_CARD_PRS));
                    iv.setColorFilter(INK_PRIMARY, PorterDuff.Mode.SRC_IN);
                    iv.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { tap(v); backspace(); }
                    });
                    iv.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) { tap(v); clearAll(); return true; }
                    });
                    cellWrap.addView(iv, new LinearLayout.LayoutParams(cellSz, cellSz));
                } else {
                    TextView btn = makeTextKey(lbl, isOp || isEq ? 18f : (isAc || isUtil ? 12.5f : 16f),
                            isOp || isEq || !isUtil ? bold : norm);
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
                    cellWrap.addView(btn, new LinearLayout.LayoutParams(isAc ? 48 : cellSz, cellSz));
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
    }

    private void applyTheme() {
        int opBg = mix(SURFACE_CARD, mAccent, 0.25f);
        int opPrs = mix(SURFACE_CARD, mAccent, 0.40f);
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
            mClearBtn.setBackground(pillSelector(acBg, opPrs, 19f));
            mClearBtn.setTextColor(mix(mAccent, 0xFFFFFFFF, 0.25f));
        }
        if (mEqualsBtn != null) {
            mEqualsBtn.setBackground(circleSelector(mAccent, mix(mAccent, 0xFFFFFFFF, 0.20f)));
            mEqualsBtn.setTextColor(mAccentOn);
        }
        for (TextView b : mSciBtns) {
            b.setTextColor(mix(INK_SECONDARY, mAccent, 0.20f));
            b.setBackground(pillSelector(0x00000000, SURFACE_CARD_PRS, 10f));
        }
        if (mSciToggle != null) {
            mSciToggle.setBackground(pillSelector(SURFACE_CARD, SURFACE_CARD_PRS, 10f));
            mSciToggle.setTextColor(mAccent);
        }
        if (mHistBtn != null) mHistBtn.setTextColor(mix(INK_SECONDARY, mAccent, 0.25f));
    }

    private void onKey(String lbl) {
        if ("AC".equals(lbl)) clearAll();
        else if ("=".equals(lbl)) evalFinal();
        else if ("()".equals(lbl)) insertParen();
        else if ("%".equals(lbl)) {
            if (mExpr.length() > 0 && isDigitOrClose(mExpr.charAt(mExpr.length() - 1))) {
                mExpr.append('%'); mJustEval = false; updateDisplay();
            }
        } else if (".".equals(lbl)) insertDecimal();
        else if (isOp(lbl.charAt(0))) insertOp(lbl.charAt(0));
        else appendToken(lbl, true);
    }

    private void clearAll() { mExpr.setLength(0); mJustEval = false; mPreviewView.setTextColor(INK_SECONDARY); updateDisplay(); }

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
            mPreviewView.setText("");
            updateExprText();
        } catch (ExprParser.EvalException e) {
            mPreviewView.setTextColor(INK_ERROR);
            mPreviewView.setText(e.getMessage());
        }
    }

    private void updateDisplay() {
        updateExprText();
        mPreviewView.setTextColor(INK_SECONDARY);
        if (mExpr.length() == 0 || mJustEval) { mPreviewView.setText(""); return; }
        String raw = mExpr.toString();
        boolean hasOp = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (isOp(c) || c == '%' || c == '^' || c == '!' || c == '\u03c0' || c == '\u221a' || (c >= 'a' && c <= 'z')) {
                hasOp = true; break;
            }
        }
        if (!hasOp) { mPreviewView.setText(""); return; }
        try {
            mPreviewView.setText(ExprParser.format(ExprParser.evaluate(raw, true)).replace('-', '\u2212'));
        } catch (ExprParser.EvalException e) {
            mPreviewView.setText("Can't divide by 0".equals(e.getMessage()) ? e.getMessage() : "");
            if ("Can't divide by 0".equals(e.getMessage())) mPreviewView.setTextColor(INK_ERROR);
        }
    }

    private void updateExprText() {
        String s = mExpr.toString();
        mExprView.setText(s.length() == 0 ? "0" : s);
        mExprView.setTextSize(TypedValue.COMPLEX_UNIT_PX, s.length() > 16 ? 17f : (s.length() > 11 ? 22f : 28f));
        mExprScroll.post(new Runnable() { @Override public void run() { mExprScroll.fullScroll(View.FOCUS_RIGHT); } });
    }

    private void showHistory() {
        if (mHistory.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("History").setMessage("No calculations yet").setPositiveButton("OK", null).show();
            return;
        }
        final String[] items = mHistory.toArray(new String[mHistory.size()]);
        new AlertDialog.Builder(this).setTitle("History")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int eq = items[w].lastIndexOf(" = ");
                        if (eq > 0) {
                            mExpr.setLength(0);
                            mExpr.append(items[w].substring(eq + 3).replace('-', '\u2212'));
                            mJustEval = true;
                            updateDisplay();
                        }
                    }
                })
                .setNegativeButton("Clear", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { mHistory.clear(); }
                })
                .setPositiveButton("Close", null).show();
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
