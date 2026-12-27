package com.tassve.calculator;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Ultra-lean zero-dependency Mini Pixel Calculator for 240x320 LDPI.
 * Reads Settings.System tassve_accent_color / tassve_accent_on_color and
 * updates live on com.tassve.ACTION_THEME_CHANGED with zero reboot.
 */
public final class CalculatorActivity extends Activity {
    private static final String ACTION_THEME_CHANGED = "com.tassve.ACTION_THEME_CHANGED";
    private static final String KEY_ACCENT = "tassve_accent_color";
    private static final String KEY_ACCENT_ON = "tassve_accent_on_color";
    private static final String DEFAULT_ACCENT = "#D0BCFF";
    private static final String DEFAULT_ACCENT_ON = "#381E72";

    private static final int SURFACE_WINDOW = 0xFF121116;
    private static final int SURFACE_CARD = 0xFF1D1B24;
    private static final int SURFACE_CARD_PRS = 0xFF2B2933;
    private static final int SURFACE_PILL = 0xFF2B2933;
    private static final int SURFACE_PILL_PRS = 0xFF3A3746;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK_PRIMARY = 0xFFF4EFF4;
    private static final int INK_SECONDARY = 0xFFB5B0C0;
    private static final int INK_ERROR = 0xFFFFB4AB;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;

    private final StringBuilder mExpr = new StringBuilder();
    private boolean mJustEvaluated = false;

    private HorizontalScrollView mExprScroll;
    private TextView mExprView;
    private TextView mPreviewView;
    private final ArrayList<TextView> mOpButtons = new ArrayList<TextView>();
    private final ArrayList<TextView> mSciButtons = new ArrayList<TextView>();
    private TextView mEqualsButton;
    private TextView mClearButton;
    private boolean mRegistered = false;

    private final BroadcastReceiver mThemeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadTheme(intent);
            applyAccentColors();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadTheme(null);
        if (savedInstanceState != null) {
            String saved = savedInstanceState.getString("expr");
            if (saved != null) mExpr.append(saved);
            mJustEvaluated = savedInstanceState.getBoolean("done", false);
        }

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SURFACE_WINDOW);
        root.setPadding(6, 6, 6, 6);

        // Display card
        LinearLayout display = new LinearLayout(this);
        display.setOrientation(LinearLayout.VERTICAL);
        display.setGravity(Gravity.BOTTOM | Gravity.RIGHT);
        display.setBackground(roundRect(SURFACE_CARD, 12, OUTLINE, 1));
        display.setPadding(10, 6, 10, 8);
        LinearLayout.LayoutParams dispLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f);
        dispLp.bottomMargin = 6;
        root.addView(display, dispLp);

        mExprScroll = new HorizontalScrollView(this);
        mExprScroll.setHorizontalScrollBarEnabled(false);
        mExprScroll.setFillViewport(true);
        mExprView = new TextView(this);
        mExprView.setTypeface(bold);
        mExprView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f);
        mExprView.setTextColor(INK_PRIMARY);
        mExprView.setSingleLine(true);
        mExprView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        mExprScroll.addView(mExprView, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.MATCH_PARENT));
        display.addView(mExprScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 38));

        mPreviewView = new TextView(this);
        mPreviewView.setTypeface(normal);
        mPreviewView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        mPreviewView.setTextColor(INK_SECONDARY);
        mPreviewView.setSingleLine(true);
        mPreviewView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        display.addView(mPreviewView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 22));

        // Compact scientific row
        String[] sciLabels = new String[] { "\u221a", "^", "\u03c0", "sin", "cos" };
        String[] sciTokens = new String[] { "\u221a(", "^", "\u03c0", "sin(", "cos(" };
        LinearLayout sciRow = new LinearLayout(this);
        sciRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams sciLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24);
        sciLp.bottomMargin = 5;
        for (int i = 0; i < sciLabels.length; i++) {
            final String tok = sciTokens[i];
            TextView b = makeKey(sciLabels[i], 11f, normal, true);
            b.setBackground(pillSelector(SURFACE_CARD, SURFACE_PILL_PRS, 12));
            b.setTextColor(INK_SECONDARY);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    tap(v);
                    appendToken(tok, false);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i < sciLabels.length - 1) lp.rightMargin = 4;
            sciRow.addView(b, lp);
            mSciButtons.add(b);
        }
        root.addView(sciRow, sciLp);

        // 5x4 keypad grid
        String[][] rows = new String[][] {
                { "AC", "()", "%", "\u00f7" },
                { "7", "8", "9", "\u00d7" },
                { "4", "5", "6", "\u2212" },
                { "1", "2", "3", "+" },
                { "0", ".", "\u2190", "=" }
        };

        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 33);
            if (r < rows.length - 1) rowLp.bottomMargin = 4;

            for (int c = 0; c < rows[r].length; c++) {
                final String label = rows[r][c];
                boolean isOp = "\u00f7".equals(label) || "\u00d7".equals(label)
                        || "\u2212".equals(label) || "+".equals(label);
                boolean isEq = "=".equals(label);
                boolean isUtil = "AC".equals(label) || "()".equals(label)
                        || "%".equals(label) || "\u2190".equals(label);

                TextView btn = makeKey(label, isEq || isOp ? 19f : ("\u2190".equals(label) ? 17f : (isUtil ? 13f : 16f)),
                        isOp || isEq || !isUtil ? bold : normal, false);

                if (isEq) {
                    mEqualsButton = btn;
                } else if (isOp) {
                    mOpButtons.add(btn);
                } else if (isUtil) {
                    btn.setBackground(pillSelector(SURFACE_PILL, SURFACE_PILL_PRS, 17));
                    btn.setTextColor(INK_PRIMARY);
                    if ("AC".equals(label)) mClearButton = btn;
                } else {
                    btn.setBackground(pillSelector(SURFACE_CARD, SURFACE_CARD_PRS, 17));
                    btn.setTextColor(INK_PRIMARY);
                }

                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        tap(v);
                        onKey(label);
                    }
                });
                if ("\u2190".equals(label)) {
                    btn.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            tap(v);
                            clearAll();
                            return true;
                        }
                    });
                }

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
                if (c < rows[r].length - 1) lp.rightMargin = 5;
                row.addView(btn, lp);
            }
            root.addView(row, rowLp);
        }

        setContentView(root);
        applyAccentColors();
        updateDisplay();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mRegistered) {
            registerReceiver(mThemeReceiver, new IntentFilter(ACTION_THEME_CHANGED));
            mRegistered = true;
        }
        loadTheme(null);
        applyAccentColors();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mRegistered) {
            try {
                unregisterReceiver(mThemeReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mRegistered = false;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("expr", mExpr.toString());
        outState.putBoolean("done", mJustEvaluated);
    }

    private void loadTheme(Intent extra) {
        ContentResolver cr = getContentResolver();
        String aHex = getStr(cr, KEY_ACCENT, DEFAULT_ACCENT);
        String oHex = getStr(cr, KEY_ACCENT_ON, DEFAULT_ACCENT_ON);
        if (extra != null) {
            if (extra.hasExtra("accent_color")) {
                String v = extra.getStringExtra("accent_color");
                if (v != null && v.length() > 0) aHex = v;
            }
            if (extra.hasExtra("accent_on_color")) {
                String v = extra.getStringExtra("accent_on_color");
                if (v != null && v.length() > 0) oHex = v;
            }
        }
        mAccent = parseColorSafe(aHex, 0xFFD0BCFF);
        mAccentOn = parseColorSafe(oHex, 0xFF381E72);
    }

    private void applyAccentColors() {
        int opBg = mix(SURFACE_CARD, mAccent, 0.28f);
        int opPrs = mix(SURFACE_CARD, mAccent, 0.42f);
        for (TextView b : mOpButtons) {
            b.setBackground(pillSelector(opBg, opPrs, 17));
            b.setTextColor(mAccent);
        }
        if (mEqualsButton != null) {
            int eqPrs = mix(mAccent, 0xFFFFFFFF, 0.18f);
            mEqualsButton.setBackground(pillSelector(mAccent, eqPrs, 17));
            mEqualsButton.setTextColor(mAccentOn);
        }
        if (mClearButton != null) {
            mClearButton.setTextColor(mix(INK_PRIMARY, mAccent, 0.35f));
        }
        for (TextView b : mSciButtons) {
            b.setTextColor(mix(INK_SECONDARY, mAccent, 0.22f));
        }
        if (mJustEvaluated && mExprView != null) {
            mExprView.setTextColor(INK_PRIMARY);
        }
    }

    private void onKey(String label) {
        if ("AC".equals(label)) {
            clearAll();
        } else if ("\u2190".equals(label)) {
            backspace();
        } else if ("=".equals(label)) {
            evaluateFinal();
        } else if ("()".equals(label)) {
            insertParen();
        } else if ("%".equals(label)) {
            if (mExpr.length() > 0) {
                char last = mExpr.charAt(mExpr.length() - 1);
                if (isDigitOrClose(last)) {
                    mExpr.append('%');
                    mJustEvaluated = false;
                    updateDisplay();
                }
            }
        } else if (".".equals(label)) {
            insertDecimal();
        } else if (isOperator(label.charAt(0))) {
            insertOperator(label.charAt(0));
        } else {
            appendToken(label, true);
        }
    }

    private void clearAll() {
        mExpr.setLength(0);
        mJustEvaluated = false;
        mExprView.setTextColor(INK_PRIMARY);
        mPreviewView.setTextColor(INK_SECONDARY);
        updateDisplay();
    }

    private void backspace() {
        mJustEvaluated = false;
        int len = mExpr.length();
        if (len == 0) return;
        // Delete function prefixes atomically
        String s = mExpr.toString();
        String[] funcs = new String[] { "sin(", "cos(", "tan(", "log(", "ln(", "\u221a(" };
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

    private void appendToken(String tok, boolean replaceAfterEval) {
        if (mJustEvaluated && replaceAfterEval) {
            mExpr.setLength(0);
        }
        mJustEvaluated = false;
        if (mExpr.length() < 48) {
            mExpr.append(tok);
        }
        updateDisplay();
    }

    private void insertOperator(char op) {
        mJustEvaluated = false;
        int len = mExpr.length();
        if (len == 0) {
            if (op == '\u2212') mExpr.append(op);
            updateDisplay();
            return;
        }
        char last = mExpr.charAt(len - 1);
        if (isOperator(last)) {
            if (op == '\u2212' && last != '\u2212' && last != '+') {
                mExpr.append(op);
            } else {
                mExpr.setCharAt(len - 1, op);
            }
        } else if (last == '(') {
            if (op == '\u2212') mExpr.append(op);
        } else {
            mExpr.append(op);
        }
        updateDisplay();
    }

    private void insertDecimal() {
        if (mJustEvaluated) {
            mExpr.setLength(0);
            mJustEvaluated = false;
        }
        int len = mExpr.length();
        int i = len - 1;
        while (i >= 0 && (Character.isDigit(mExpr.charAt(i)) || mExpr.charAt(i) == '.')) {
            if (mExpr.charAt(i) == '.') return;
            i--;
        }
        if (len == 0 || !Character.isDigit(mExpr.charAt(len - 1))) {
            mExpr.append('0');
        }
        mExpr.append('.');
        updateDisplay();
    }

    private void insertParen() {
        if (mJustEvaluated) {
            mExpr.setLength(0);
            mJustEvaluated = false;
        }
        int open = 0;
        for (int i = 0; i < mExpr.length(); i++) {
            char c = mExpr.charAt(i);
            if (c == '(') open++;
            else if (c == ')' && open > 0) open--;
        }
        if (mExpr.length() == 0) {
            mExpr.append('(');
        } else {
            char last = mExpr.charAt(mExpr.length() - 1);
            if (open > 0 && isDigitOrClose(last)) {
                mExpr.append(')');
            } else {
                mExpr.append('(');
            }
        }
        updateDisplay();
    }

    private void evaluateFinal() {
        if (mExpr.length() == 0) return;
        try {
            double v = ExprParser.evaluate(mExpr.toString(), true);
            String res = ExprParser.format(v);
            mExpr.setLength(0);
            mExpr.append(res.replace('-', '\u2212'));
            mJustEvaluated = true;
            mExprView.setTextColor(INK_PRIMARY);
            mPreviewView.setText("");
            updateExprText();
        } catch (ExprParser.EvalException ex) {
            mPreviewView.setTextColor(INK_ERROR);
            mPreviewView.setText(ex.getMessage());
        }
    }

    private void updateDisplay() {
        updateExprText();
        mPreviewView.setTextColor(INK_SECONDARY);
        if (mExpr.length() == 0 || mJustEvaluated) {
            mPreviewView.setText("");
            return;
        }
        String raw = mExpr.toString();
        if (!hasOperatorOrFunc(raw)) {
            mPreviewView.setText("");
            return;
        }
        try {
            double v = ExprParser.evaluate(raw, true);
            mPreviewView.setText(ExprParser.format(v).replace('-', '\u2212'));
        } catch (ExprParser.EvalException ex) {
            if ("Can't divide by 0".equals(ex.getMessage())) {
                mPreviewView.setTextColor(INK_ERROR);
                mPreviewView.setText(ex.getMessage());
            } else {
                mPreviewView.setText("");
            }
        }
    }

    private void updateExprText() {
        String s = mExpr.toString();
        mExprView.setText(s.length() == 0 ? "0" : s);
        float px = 26f;
        if (s.length() > 12) px = 21f;
        if (s.length() > 18) px = 17f;
        mExprView.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        mExprScroll.post(new Runnable() {
            @Override
            public void run() {
                mExprScroll.fullScroll(View.FOCUS_RIGHT);
            }
        });
    }

    private static boolean hasOperatorOrFunc(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isOperator(c) || c == '%' || c == '^' || c == '\u03c0'
                    || c == '\u221a' || (c >= 'a' && c <= 'z')) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOperator(char c) {
        return c == '+' || c == '\u2212' || c == '-' || c == '\u00d7' || c == '*'
                || c == '\u00f7' || c == '/';
    }

    private static boolean isDigitOrClose(char c) {
        return (c >= '0' && c <= '9') || c == ')' || c == '%' || c == '\u03c0';
    }

    private TextView makeKey(String label, float px, Typeface tf, boolean compact) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setClickable(true);
        if (!compact) tv.setHapticFeedbackEnabled(true);
        return tv;
    }

    private static void tap(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    private static StateListDrawable pillSelector(int normal, int pressed, float radius) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[] { android.R.attr.state_pressed }, roundRect(pressed, radius, 0, 0));
        sld.addState(new int[] {}, roundRect(normal, radius, 0, 0));
        return sld;
    }

    private static GradientDrawable roundRect(int fill, float radius, int strokeColor, int strokePx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radius);
        if (strokePx > 0) gd.setStroke(strokePx, strokeColor);
        return gd;
    }

    private static int mix(int a, int b, float w) {
        float inv = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * inv + Color.red(b) * w),
                Math.round(Color.green(a) * inv + Color.green(b) * w),
                Math.round(Color.blue(a) * inv + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try {
            String v = Settings.System.getString(cr, k);
            return (v == null || v.length() == 0) ? def : v.trim();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int parseColorSafe(String hex, int fallback) {
        try {
            return Color.parseColor(hex.trim());
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
