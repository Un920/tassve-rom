package com.android.keyguard.tassve;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.keyguard.KeyguardSecurityCallback;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Pixel Material 3 Lockscreen Security Bouncer (PIN / Pattern / Password) for Keyguard.apk.
 * Pure API 19 Java, zero AndroidX, ARMv6-safe, 240x320 LDPI.
 * Reads live tassve_accent_color, tassve_accent_on_color, tassve_lock_tint, tassve_lock_owner_info.
 */
public final class PixelLockSecurityOverlay {
    private static final int WINDOW = 0xEE121116;
    private static final int PILL = 0xFF2B2933;
    private static final int PILL_PRESS = 0xFF3E3A4B;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int DANGER = 0xFFFFB4AB;

    private static int readColor(Context c, String key, int def) {
        try {
            String s = Settings.System.getString(c.getContentResolver(), key);
            if (s != null && s.trim().length() > 0) {
                s = s.trim();
                return Color.parseColor(s.startsWith("#") ? s : ("#" + s));
            }
        } catch (Throwable ignored) {}
        return def;
    }

    private static Object newLpu(Context c) {
        try {
            Class<?> cls = Class.forName("com.android.internal.widget.LockPatternUtils");
            Constructor<?> ct = cls.getConstructor(Context.class);
            return ct.newInstance(c);
        } catch (Throwable ignored) { return null; }
    }

    private static boolean checkPassword(Context c, String pwd) {
        Object lpu = newLpu(c);
        if (lpu == null) return false;
        try {
            return Boolean.TRUE.equals(lpu.getClass().getMethod("checkPassword", String.class).invoke(lpu, pwd));
        } catch (Throwable ignored) { return false; }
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
        } catch (Throwable ignored) { return false; }
    }

    private static void dismiss(KeyguardSecurityCallback cb) {
        if (cb != null) {
            try { cb.dismiss(false); } catch (Throwable ignored) {}
        }
    }

    private static GradientDrawable round(int col, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(col);
        g.setCornerRadius(r);
        return g;
    }

    private static StateListDrawable ovalBtn(int normal, int pressed) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable p = new GradientDrawable();
        p.setShape(GradientDrawable.OVAL);
        p.setColor(pressed);
        GradientDrawable n = new GradientDrawable();
        n.setShape(GradientDrawable.OVAL);
        n.setColor(normal);
        s.addState(new int[] { android.R.attr.state_pressed }, p);
        s.addState(new int[] {}, n);
        return s;
    }

    private static void hideLegacy(ViewGroup host) {
        for (int i = 0; i < host.getChildCount(); i++) {
            View ch = host.getChildAt(i);
            if (!"mp_kg_sec".equals(ch.getTag())) ch.setVisibility(View.GONE);
        }
    }

    public static void attachPin(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || host.findViewWithTag("mp_kg_sec") != null) return;
        final Context ctx = host.getContext();
        final int accent = readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
        final int accentOn = readColor(ctx, "tassve_accent_on_color", 0xFF381E72);
        hideLegacy(host);

        final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        final StringBuilder entered = new StringBuilder();

        LinearLayout root = new LinearLayout(ctx);
        root.setTag("mp_kg_sec");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(16, 26, 16, 14);

        final TextView title = new TextView(ctx);
        title.setText("Enter PIN");
        title.setTypeface(bold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        title.setTextColor(INK);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        final TextView dots = new TextView(ctx);
        dots.setText("");
        dots.setTypeface(bold);
        dots.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f);
        dots.setTextColor(accent);
        dots.setGravity(Gravity.CENTER);
        dots.setMinHeight(34);
        dots.setPadding(0, 6, 0, 8);
        root.addView(dots);

        final Runnable updateDots = new Runnable() {
            @Override public void run() {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < entered.length(); i++) sb.append("● ");
                dots.setText(sb.toString().trim());
            }
        };

        String[][] rows = {
                { "1", "2", "3" },
                { "4", "5", "6" },
                { "7", "8", "9" },
                { "⌫", "0", "✓" }
        };
        LinearLayout pad = new LinearLayout(ctx);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setGravity(Gravity.CENTER_HORIZONTAL);
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                final String key = rows[r][c];
                TextView btn = new TextView(ctx);
                btn.setText(key);
                btn.setTypeface(bold);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, "⌫".equals(key) ? 14f : 18f);
                btn.setGravity(Gravity.CENTER);
                boolean isOk = "✓".equals(key);
                btn.setTextColor(isOk ? accentOn : INK);
                btn.setBackground(ovalBtn(isOk ? accent : PILL, isOk ? accent : PILL_PRESS));
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        title.setTextColor(INK);
                        title.setText("Enter PIN");
                        dots.setTextColor(accent);
                        if ("⌫".equals(key)) {
                            if (entered.length() > 0) entered.deleteCharAt(entered.length() - 1);
                            updateDots.run();
                        } else if ("✓".equals(key)) {
                            if (entered.length() == 0) return;
                            if (checkPassword(ctx, entered.toString())) {
                                dismiss(cb);
                            } else {
                                title.setText("Wrong PIN");
                                title.setTextColor(DANGER);
                                dots.setTextColor(DANGER);
                                entered.setLength(0);
                                updateDots.run();
                            }
                        } else if (entered.length() < 12) {
                            entered.append(key);
                            updateDots.run();
                        }
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(44, 44);
                lp.setMargins(7, 4, 7, 4);
                row.addView(btn, lp);
            }
            pad.addView(row);
        }
        root.addView(pad);
        host.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public static void attachPattern(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || host.findViewWithTag("mp_kg_sec") != null) return;
        final Context ctx = host.getContext();
        final int accent = readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
        final boolean showPath = Settings.Secure.getInt(ctx.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;
        hideLegacy(host);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        LinearLayout root = new LinearLayout(ctx);
        root.setTag("mp_kg_sec");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(WINDOW);
        root.setPadding(16, 28, 16, 20);

        final TextView title = new TextView(ctx);
        title.setText("Draw pattern");
        title.setTypeface(bold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        title.setTextColor(INK);
        title.setPadding(0, 0, 0, 12);
        root.addView(title);

        KgPatternView grid = new KgPatternView(ctx, accent, showPath, new KgPatternView.Cb() {
            @Override public void onDone(List<Integer> cells) {
                if (checkPattern(ctx, cells)) {
                    dismiss(cb);
                } else {
                    title.setText("Wrong pattern");
                    title.setTextColor(DANGER);
                }
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(180, 180));
        host.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public static void attachPassword(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || host.findViewWithTag("mp_kg_sec") != null) return;
        final Context ctx = host.getContext();
        final int accent = readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
        final int accentOn = readColor(ctx, "tassve_accent_on_color", 0xFF381E72);
        hideLegacy(host);

        Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
        LinearLayout root = new LinearLayout(ctx);
        root.setTag("mp_kg_sec");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(20, 48, 20, 20);

        final TextView title = new TextView(ctx);
        title.setText("Enter password");
        title.setTypeface(bold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        title.setTextColor(INK);
        title.setPadding(0, 0, 0, 14);
        root.addView(title);

        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setTextColor(INK);
        et.setHintTextColor(INK2);
        et.setHint("Password");
        et.setBackground(round(PILL, 16f));
        et.setPadding(14, 10, 14, 10);
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        final Runnable submit = new Runnable() {
            @Override public void run() {
                String p = et.getText() != null ? et.getText().toString() : "";
                if (checkPassword(ctx, p)) {
                    InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.hideSoftInputFromWindow(et.getWindowToken(), 0);
                    dismiss(cb);
                } else {
                    title.setText("Wrong password");
                    title.setTextColor(DANGER);
                    et.setText("");
                }
            }
        };
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                submit.run();
                return true;
            }
        });
        root.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 38));

        TextView unlock = new TextView(ctx);
        unlock.setText("Unlock");
        unlock.setTypeface(bold);
        unlock.setTextColor(accentOn);
        unlock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        unlock.setGravity(Gravity.CENTER);
        unlock.setBackground(round(accent, 16f));
        unlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { submit.run(); }
        });
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 34);
        ulp.topMargin = 12;
        root.addView(unlock, ulp);

        host.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        et.requestFocus();
    }

    private static final class KgPatternView extends View {
        interface Cb { void onDone(List<Integer> cells); }
        private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Integer> mSel = new ArrayList<Integer>();
        private final float[] mCx = new float[9], mCy = new float[9];
        private final int mAccent;
        private final boolean mShow;
        private final Cb mCb;
        private float mCurX, mCurY;
        private boolean mDrag;

        KgPatternView(Context c, int accent, boolean show, Cb cb) {
            super(c);
            mAccent = accent; mShow = show; mCb = cb;
            mLine.setStyle(Paint.Style.STROKE);
            mLine.setStrokeWidth(4.5f);
            mLine.setStrokeCap(Paint.Cap.ROUND);
            mRing.setStyle(Paint.Style.STROKE);
            mRing.setStrokeWidth(2f);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            for (int i = 0; i < 9; i++) {
                mCx[i] = (i % 3 + 0.5f) * (w / 3f);
                mCy[i] = (i / 3 + 0.5f) * (h / 3f);
            }
        }

        @Override protected void onDraw(Canvas c) {
            if (mShow && mSel.size() > 0) {
                mLine.setColor((mAccent & 0x00FFFFFF) | 0xBB000000);
                for (int i = 1; i < mSel.size(); i++) {
                    int a = mSel.get(i - 1), b = mSel.get(i);
                    c.drawLine(mCx[a], mCy[a], mCx[b], mCy[b], mLine);
                }
                if (mDrag) {
                    int last = mSel.get(mSel.size() - 1);
                    c.drawLine(mCx[last], mCy[last], mCurX, mCurY, mLine);
                }
            }
            for (int i = 0; i < 9; i++) {
                boolean hit = mShow && mSel.contains(i);
                if (hit) {
                    mRing.setColor(mAccent);
                    c.drawCircle(mCx[i], mCy[i], 13f, mRing);
                    mDot.setColor(mAccent);
                    c.drawCircle(mCx[i], mCy[i], 5.5f, mDot);
                } else {
                    mDot.setColor(0xFF847F90);
                    c.drawCircle(mCx[i], mCy[i], 4.5f, mDot);
                }
            }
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

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            float x = ev.getX(), y = ev.getY();
            if (a == MotionEvent.ACTION_DOWN) {
                mSel.clear(); mDrag = true; mCurX = x; mCurY = y;
                int id = hit(x, y); if (id >= 0) mSel.add(id);
                invalidate(); return true;
            } else if (a == MotionEvent.ACTION_MOVE && mDrag) {
                mCurX = x; mCurY = y;
                int id = hit(x, y);
                if (id >= 0 && !mSel.contains(id)) mSel.add(id);
                invalidate(); return true;
            } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && mDrag) {
                mDrag = false;
                List<Integer> copy = new ArrayList<Integer>(mSel);
                mSel.clear();
                invalidate();
                if (!copy.isEmpty() && mCb != null) mCb.onDone(copy);
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }
}
