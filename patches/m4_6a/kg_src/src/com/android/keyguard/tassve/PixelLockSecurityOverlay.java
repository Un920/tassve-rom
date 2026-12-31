package com.android.keyguard.tassve;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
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
import android.view.animation.CycleInterpolator;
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
import java.util.ArrayList;
import java.util.List;

/**
 * Pixel Material 3 Lockscreen Security Bouncer (PIN / Pattern / Password) for Keyguard.apk.
 * Pure API 19 Java, zero AndroidX, ARMv6-safe, 240x320 LDPI.
 * Reads live tassve_accent_color, tassve_accent_on_color, tassve_lock_tint, tassve_lock_owner_info.
 */
public final class PixelLockSecurityOverlay {
    private static final int WINDOW = 0xEE121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int PILL = 0xFF2B2933;
    private static final int KEY_ACTION = 0xFF24222D;
    private static final int PILL_PRESS = 0xFF3E3A4B;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF6E697A;
    private static final int DOT_IDLE = 0xFF5A5568;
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

    private static int drawableId(Context c, String name) {
        return c.getResources().getIdentifier(name, "drawable", c.getPackageName());
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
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

    private static KeyguardSecurityCallback resolveCallback(ViewGroup host, KeyguardSecurityCallback fallback) {
        if (host != null) {
            Class<?> cls = host.getClass();
            while (cls != null && cls != Object.class) {
                try {
                    Field f = cls.getDeclaredField("mCallback");
                    f.setAccessible(true);
                    Object v = f.get(host);
                    if (v instanceof KeyguardSecurityCallback) {
                        return (KeyguardSecurityCallback) v;
                    }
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

    private static View getOverlayRoot(ViewGroup host) {
        if (host == null) return null;
        Object tagged = host.getTag(0x7F0F0002);
        if (tagged instanceof View) return (View) tagged;
        return host.findViewWithTag("mp_kg_sec");
    }

    private static void mountFullscreen(final ViewGroup host, final View root) {
        hideLegacy(host);
        host.setTag(0x7F0F0002, root);
        root.setClickable(true);
        final Runnable doMount = new Runnable() {
            @Override public void run() {
                ViewGroup target = host;
                android.view.ViewParent p = host.getParent();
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
        if (host == null) return;
        View root = getOverlayRoot(host);
        if (root == null) return;
        Object r = root.getTag(0x7F0F0001);
        if (r instanceof Runnable) {
            ((Runnable) r).run();
        }
    }

    public static void onResumePassword(final ViewGroup host) {
        if (host == null) return;
        resetOverlay(host);
        View root = getOverlayRoot(host);
        final View v = root != null ? root.findViewWithTag("mp_kg_pwd_et") : null;
        if (v instanceof EditText) {
            final EditText et = (EditText) v;
            et.post(new Runnable() {
                @Override public void run() {
                    et.requestFocus();
                    InputMethodManager imm = (InputMethodManager) host.getContext()
                            .getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private static void shake(final View v) {
        v.animate().cancel();
        v.setTranslationX(0f);
        v.animate().translationX(8f).setDuration(260L).setInterpolator(new CycleInterpolator(3f))
                .withEndAction(new Runnable() {
                    @Override public void run() { v.setTranslationX(0f); }
                }).start();
    }

    private static GradientDrawable round(int col, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(col);
        g.setCornerRadius(r);
        return g;
    }

    private static GradientDrawable roundStroke(int col, float r, int strokeCol, int sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(col);
        g.setCornerRadius(r);
        g.setStroke(sw, strokeCol);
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

    private static ImageView makeLockIcon(Context ctx, int accent, int size) {
        ImageView iv = new ImageView(ctx);
        int res = drawableId(ctx, "mp_kg_lock");
        if (res != 0) iv.setImageResource(res);
        iv.setColorFilter(accent, PorterDuff.Mode.SRC_IN);
        iv.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return iv;
    }

    private static final class PinDotsView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mAccent;
        private int mCount = 0;
        private boolean mError = false;

        PinDotsView(Context c, int accent) {
            super(c);
            mAccent = accent;
        }

        void setState(int count, boolean error) {
            mCount = count;
            mError = error;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth();
            float cy = getHeight() * 0.5f;
            int total = Math.max(4, mCount);
            float spacing = total <= 6 ? 14f : (total <= 8 ? 12f : 9.5f);
            float startX = w * 0.5f - (total - 1) * spacing * 0.5f;
            for (int i = 0; i < total; i++) {
                float cx = startX + i * spacing;
                if (i < mCount) {
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setColor(mError ? DANGER : mAccent);
                    c.drawCircle(cx, cy, 4.2f, mPaint);
                } else {
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(1.5f);
                    mPaint.setColor(mError ? DANGER : DOT_IDLE);
                    c.drawCircle(cx, cy, 3.2f, mPaint);
                }
            }
        }
    }

    public static void attachPin(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || getOverlayRoot(host) != null) return;
        final Context ctx = host.getContext();
        final int accent = readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
        final int accentOn = readColor(ctx, "tassve_accent_on_color", 0xFF381E72);

        final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        final StringBuilder entered = new StringBuilder();

        LinearLayout root = new LinearLayout(ctx);
        root.setTag("mp_kg_sec");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(12, 26, 12, 10);

        root.addView(makeLockIcon(ctx, accent, 16));

        final TextView title = new TextView(ctx);
        title.setText("Enter PIN");
        title.setTypeface(med);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13.5f);
        title.setTextColor(INK);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = 3;
        root.addView(title, tlp);

        final FrameLayout dotsPill = new FrameLayout(ctx);
        dotsPill.setBackground(roundStroke(CARD, 14f, OUTLINE, 1));
        final PinDotsView dots = new PinDotsView(ctx, accent);
        dotsPill.addView(dots, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(164, 26);
        dlp.topMargin = 8;
        dlp.bottomMargin = 10;
        root.addView(dotsPill, dlp);

        final FrameLayout backKey = new FrameLayout(ctx);
        backKey.setClickable(true);
        backKey.setBackground(ovalBtn(KEY_ACTION, PILL_PRESS));
        final ImageView backIv = new ImageView(ctx);
        int bsRes = drawableId(ctx, "mp_kg_backspace");
        if (bsRes != 0) backIv.setImageResource(bsRes);
        backIv.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        backKey.addView(backIv, new FrameLayout.LayoutParams(16, 16, Gravity.CENTER));

        final FrameLayout okKey = new FrameLayout(ctx);
        okKey.setClickable(true);
        final ImageView okIv = new ImageView(ctx);
        int ckRes = drawableId(ctx, "mp_kg_check");
        if (ckRes != 0) okIv.setImageResource(ckRes);
        okKey.addView(okIv, new FrameLayout.LayoutParams(16, 16, Gravity.CENTER));

        final Runnable refreshUi = new Runnable() {
            @Override public void run() {
                int len = entered.length();
                dots.setState(len, false);
                dotsPill.setBackground(roundStroke(CARD, 14f, OUTLINE, 1));
                backIv.setAlpha(len > 0 ? 1f : 0.4f);
                boolean ready = len > 0;
                okKey.setBackground(ovalBtn(ready ? accent : KEY_ACTION,
                        ready ? mix(accent, INK, 0.18f) : PILL_PRESS));
                okIv.setColorFilter(ready ? accentOn : HINT, PorterDuff.Mode.SRC_IN);
            }
        };

        final Runnable resetState = new Runnable() {
            @Override public void run() {
                entered.setLength(0);
                title.setText("Enter PIN");
                title.setTextColor(INK);
                refreshUi.run();
            }
        };
        root.setTag(0x7F0F0001, resetState);

        backKey.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                notifyUserActivity(host, cb);
                if (entered.length() > 0) entered.deleteCharAt(entered.length() - 1);
                title.setText("Enter PIN");
                title.setTextColor(INK);
                refreshUi.run();
            }
        });
        backKey.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                notifyUserActivity(host, cb);
                resetState.run();
                return true;
            }
        });
        okKey.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                notifyUserActivity(host, cb);
                if (entered.length() == 0) return;
                if (checkPassword(ctx, entered.toString())) {
                    unlockSuccess(host, cb);
                } else {
                    notifyFailedAttempt(host, cb);
                    title.setText("Wrong PIN");
                    title.setTextColor(DANGER);
                    dots.setState(entered.length(), true);
                    dotsPill.setBackground(roundStroke(CARD, 14f, DANGER, 1));
                    shake(dotsPill);
                    entered.setLength(0);
                    dotsPill.postDelayed(new Runnable() {
                        @Override public void run() {
                            dots.setState(0, false);
                            dotsPill.setBackground(roundStroke(CARD, 14f, OUTLINE, 1));
                            okKey.setBackground(ovalBtn(KEY_ACTION, PILL_PRESS));
                            okIv.setColorFilter(HINT, PorterDuff.Mode.SRC_IN);
                            backIv.setAlpha(0.4f);
                        }
                    }, 360L);
                }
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
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(40, 40);
                lp.setMargins(7, 3, 7, 3);
                if (r == 3 && c == 0) {
                    row.addView(backKey, lp);
                } else if (r == 3 && c == 2) {
                    row.addView(okKey, lp);
                } else {
                    final String digit = rows[r][c];
                    TextView btn = new TextView(ctx);
                    btn.setText(digit);
                    btn.setTypeface(med);
                    btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f);
                    btn.setGravity(Gravity.CENTER);
                    btn.setTextColor(INK);
                    btn.setBackground(ovalBtn(PILL, PILL_PRESS));
                    btn.setClickable(true);
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            notifyUserActivity(host, cb);
                            if (entered.length() >= 12) return;
                            entered.append(digit);
                            title.setText("Enter PIN");
                            title.setTextColor(INK);
                            refreshUi.run();
                        }
                    });
                    row.addView(btn, lp);
                }
            }
            pad.addView(row);
        }
        root.addView(pad);
        refreshUi.run();
        mountFullscreen(host, root);
    }

    public static void attachPattern(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || getOverlayRoot(host) != null) return;
        final Context ctx = host.getContext();
        final int accent = readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
        final boolean showPath = Settings.Secure.getInt(ctx.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;

        Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LinearLayout root = new LinearLayout(ctx);
        root.setTag("mp_kg_sec");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(WINDOW);
        root.setPadding(16, 26, 16, 20);

        root.addView(makeLockIcon(ctx, accent, 18));

        final TextView title = new TextView(ctx);
        title.setText("Draw pattern");
        title.setTypeface(med);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f);
        title.setTextColor(INK);
        title.setPadding(0, 6, 0, 10);
        root.addView(title);

        KgPatternView grid = new KgPatternView(ctx, accent, showPath, new KgPatternView.Cb() {
            @Override public void onStart() {
                notifyUserActivity(host, cb);
            }
            @Override public void onDone(List<Integer> cells) {
                if (checkPattern(ctx, cells)) {
                    unlockSuccess(host, cb);
                } else {
                    notifyFailedAttempt(host, cb);
                    title.setText("Wrong pattern");
                    title.setTextColor(DANGER);
                    shake(title);
                }
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(180, 180));
        root.setTag(0x7F0F0001, new Runnable() {
            @Override public void run() {
                title.setText("Draw pattern");
                title.setTextColor(INK);
            }
        });
        mountFullscreen(host, root);
    }

    public static void attachPassword(final ViewGroup host, final KeyguardSecurityCallback cb) {
        if (host == null || getOverlayRoot(host) != null) return;
        final Context ctx = host.getContext();
        final int accent = readColor(ctx, "tassve_accent_color", 0xFFD0BCFF);
        final int accentOn = readColor(ctx, "tassve_accent_on_color", 0xFF381E72);

        final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        final Typeface norm = Typeface.create("sans-serif", Typeface.NORMAL);
        final boolean[] visible = new boolean[1];

        LinearLayout root = new LinearLayout(ctx);
        root.setTag("mp_kg_sec");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(16, 28, 16, 12);

        FrameLayout badge = new FrameLayout(ctx);
        GradientDrawable bBg = new GradientDrawable();
        bBg.setShape(GradientDrawable.OVAL);
        bBg.setColor((accent & 0x00FFFFFF) | 0x33000000);
        badge.setBackground(bBg);
        badge.addView(makeLockIcon(ctx, accent, 15), new FrameLayout.LayoutParams(15, 15, Gravity.CENTER));
        root.addView(badge, new LinearLayout.LayoutParams(30, 30));

        final TextView title = new TextView(ctx);
        title.setText("Enter password");
        title.setTypeface(med);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f);
        title.setTextColor(INK);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 6, 0, 10);
        root.addView(title);

        final LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(12, 0, 6, 0);
        pill.setBackground(roundStroke(PILL, 18f, accent, 2));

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
                eye.setColorFilter(visible[0] ? accent : INK2, PorterDuff.Mode.SRC_IN);
            }
        });
        pill.addView(eye, new LinearLayout.LayoutParams(28, 28));
        root.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36));

        final Runnable submit = new Runnable() {
            @Override public void run() {
                notifyUserActivity(host, cb);
                String p = et.getText() != null ? et.getText().toString() : "";
                if (checkPassword(ctx, p)) {
                    InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.hideSoftInputFromWindow(et.getWindowToken(), 0);
                    unlockSuccess(host, cb);
                } else {
                    notifyFailedAttempt(host, cb);
                    title.setText("Wrong password");
                    title.setTextColor(DANGER);
                    pill.setBackground(roundStroke(PILL, 18f, DANGER, 2));
                    shake(pill);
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

        TextView unlock = new TextView(ctx);
        unlock.setText("Unlock");
        unlock.setTypeface(med);
        unlock.setTextColor(accentOn);
        unlock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        unlock.setGravity(Gravity.CENTER);
        unlock.setBackground(round(accent, 17f));
        unlock.setClickable(true);
        unlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { submit.run(); }
        });
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 34);
        ulp.topMargin = 10;
        root.addView(unlock, ulp);

        root.setTag(0x7F0F0001, new Runnable() {
            @Override public void run() {
                title.setText("Enter password");
                title.setTextColor(INK);
                pill.setBackground(roundStroke(PILL, 18f, accent, 2));
                et.setText("");
            }
        });

        mountFullscreen(host, root);
        et.post(new Runnable() {
            @Override public void run() {
                et.requestFocus();
                InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private static final class KgPatternView extends View {
        interface Cb {
            void onStart();
            void onDone(List<Integer> cells);
        }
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
                if (mCb != null) mCb.onStart();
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
