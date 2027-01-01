package com.tassve.settings;

import android.app.AlarmManager;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.provider.UserDictionary;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.CycleInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Extra M4.7G native M3 system screens:
 *  - Real Screen Lock setup: None / Swipe / Pattern / PIN / Password via LockPatternUtils
 *  - Remastered Pixel M3 PIN & Password setup screens matching Keyguard bouncer
 *  - Personal Dictionary CRUD via UserDictionary.Words
 *  - Full searchable Timezone picker over all TimeZone.getAvailableIDs()
 */
final class SecuritySystemExtras {
    private static final String TAG = "TassVESettings";
    private static final int KEY_BG = 0xFF2B2933;
    private static final int KEY_ACTION_BG = 0xFF24222D;
    private static final int KEY_PRESS = 0xFF3E3A4B;
    private static final int DOT_IDLE = 0xFF5A5568;

    private static Object newLockPatternUtils(Context ctx) {
        try {
            Class<?> cls = Class.forName("com.android.internal.widget.LockPatternUtils");
            Constructor<?> ctor = cls.getConstructor(Context.class);
            return ctor.newInstance(ctx);
        } catch (Throwable e) {
            Log.w(TAG, "LockPatternUtils unavailable", e);
            return null;
        }
    }

    static String currentLockStatus(Context ctx) {
        Object lpu = newLockPatternUtils(ctx);
        if (lpu != null) {
            try {
                boolean hasPat = Boolean.TRUE.equals(lpu.getClass().getMethod("isLockPatternEnabled").invoke(lpu));
                boolean hasPwd = Boolean.TRUE.equals(lpu.getClass().getMethod("isLockPasswordEnabled").invoke(lpu));
                int q = (Integer) lpu.getClass().getMethod("getKeyguardStoredPasswordQuality").invoke(lpu);
                if (hasPat) return "Pattern";
                if (hasPwd) return q >= 262144 ? "Password" : "PIN";
                boolean disabled = Boolean.TRUE.equals(lpu.getClass().getMethod("isLockScreenDisabled").invoke(lpu));
                return disabled ? "None" : "Swipe";
            } catch (Throwable e) {
                Log.w(TAG, "currentLockStatus failed", e);
            }
        }
        int lockDisabled = SettingsStore.getSecureInt(ctx.getContentResolver(), "lockscreen.disabled", 0);
        return lockDisabled != 0 ? "None" : "Swipe";
    }

    private static boolean clearLock(SettingsActivity act) {
        Object lpu = newLockPatternUtils(act);
        if (lpu == null) return false;
        try {
            lpu.getClass().getMethod("clearLock", boolean.class).invoke(lpu, false);
            act.mStore.putSysInt(SettingsStore.KEY_PIN_LENGTH, 0);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "clearLock failed", e);
            return false;
        }
    }

    private static boolean setLockDisabled(SettingsActivity act, boolean dis) {
        Object lpu = newLockPatternUtils(act);
        if (lpu == null) return false;
        try {
            lpu.getClass().getMethod("setLockScreenDisabled", boolean.class).invoke(lpu, dis);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "setLockScreenDisabled failed", e);
            return false;
        }
    }

    private static boolean savePassword(SettingsActivity act, String pwd, int quality) {
        Object lpu = newLockPatternUtils(act);
        if (lpu == null) return false;
        if (!clearLock(act) || !setLockDisabled(act, false)) return false;
        try {
            Method m = lpu.getClass().getMethod("saveLockPassword", String.class, int.class);
            m.invoke(lpu, pwd, quality);
            act.mStore.putSysInt(SettingsStore.KEY_PIN_LENGTH, quality == 131072 ? pwd.length() : 0);
            act.mStore.broadcast();
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "saveLockPassword failed", e);
            return false;
        }
    }

    private static boolean savePattern(SettingsActivity act, List<Integer> cells) {
        Object lpu = newLockPatternUtils(act);
        if (lpu == null) return false;
        if (!clearLock(act) || !setLockDisabled(act, false)) return false;
        try {
            Class<?> cellCls = Class.forName("com.android.internal.widget.LockPatternView$Cell");
            Method of = cellCls.getMethod("of", int.class, int.class);
            List<Object> pat = new ArrayList<Object>();
            for (int idx : cells) pat.add(of.invoke(null, idx / 3, idx % 3));
            lpu.getClass().getMethod("saveLockPattern", List.class).invoke(lpu, pat);
            lpu.getClass().getMethod("setLockPatternEnabled", boolean.class).invoke(lpu, true);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "saveLockPattern failed", e);
            return false;
        }
    }

    private static View makeLockRow(SettingsActivity act, String title, String sub, int iconRes,
                                    boolean active, boolean hasNext, View.OnClickListener click) {
        View row = M3Ui.makeRow(act, title, sub, iconRes,
                active ? act.mStore.accent : M3Ui.INK2, act.mBold, act.mNorm, hasNext, click);
        if (active && row instanceof LinearLayout) {
            ImageView check = new ImageView(act);
            check.setImageResource(R.drawable.ic_check);
            check.setColorFilter(act.mStore.accent, PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(14, 14);
            clp.leftMargin = 6;
            clp.rightMargin = hasNext ? 4 : 0;
            LinearLayout ll = (LinearLayout) row;
            int idx = hasNext ? Math.max(0, ll.getChildCount() - 1) : ll.getChildCount();
            ll.addView(check, idx, clp);
        }
        return row;
    }

    static boolean isSecureLock(Context ctx) {
        String cur = currentLockStatus(ctx);
        return "PIN".equals(cur) || "Password".equals(cur) || "Pattern".equals(cur);
    }

    private static boolean verifyPassword(Context ctx, String pwd) {
        Object lpu = newLockPatternUtils(ctx);
        if (lpu == null) return false;
        try {
            return Boolean.TRUE.equals(lpu.getClass().getMethod("checkPassword", String.class).invoke(lpu, pwd));
        } catch (Throwable e) {
            Log.w(TAG, "verifyPassword failed", e);
            return false;
        }
    }

    private static boolean verifyPattern(Context ctx, List<Integer> cells) {
        Object lpu = newLockPatternUtils(ctx);
        if (lpu == null) return false;
        try {
            Class<?> cellCls = Class.forName("com.android.internal.widget.LockPatternView$Cell");
            Method of = cellCls.getMethod("of", int.class, int.class);
            List<Object> pat = new ArrayList<Object>();
            for (int idx : cells) pat.add(of.invoke(null, idx / 3, idx % 3));
            return Boolean.TRUE.equals(lpu.getClass().getMethod("checkPattern", List.class).invoke(lpu, pat));
        } catch (Throwable e) {
            Log.w(TAG, "verifyPattern failed", e);
            return false;
        }
    }

    static void renderConfirmLock(final SettingsActivity act, LinearLayout content) {
        String cur = currentLockStatus(act);
        if (!isSecureLock(act)) {
            act.mLockVerified = true;
            act.replacePage(SearchIndex.PAGE_SCREEN_LOCK);
            return;
        }
        final int accent = act.mStore.accent;
        final int accentOn = act.mStore.accentOn;

        if ("PIN".equals(cur)) {
            final StringBuilder entered = new StringBuilder();
            final boolean autoConfirm = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_PIN_AUTO_CONFIRM, 0) != 0;
            final int savedLen = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_PIN_LENGTH, 0);
            final boolean[] checking = new boolean[1];

            LinearLayout wrap = new LinearLayout(act);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setGravity(Gravity.CENTER_HORIZONTAL);
            wrap.setPadding(6, 4, 6, 4);

            final TextView title = new TextView(act);
            title.setText("Confirm your PIN");
            title.setTypeface(act.mBold);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13.0f);
            title.setTextColor(M3Ui.INK);
            title.setGravity(Gravity.CENTER);
            wrap.addView(title);

            final TextView sub = new TextView(act);
            sub.setText("Enter your current PIN");
            sub.setTypeface(act.mNorm);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            sub.setTextColor(M3Ui.INK2);
            sub.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = 1;
            wrap.addView(sub, slp);

            final FrameLayout dotsPill = new FrameLayout(act);
            dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.OUTLINE, 1));
            final M3PinDotsView dots = new M3PinDotsView(act, accent);
            dotsPill.addView(dots, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(160, 24);
            dlp.topMargin = 6;
            dlp.bottomMargin = 8;
            wrap.addView(dotsPill, dlp);

            final int pressTint = mixArgb(KEY_BG, accent, 0.35f);
            final MorphPinKey backKey = new MorphPinKey(act, KEY_ACTION_BG, pressTint);
            final ImageView backIv = new ImageView(act);
            backIv.setImageResource(R.drawable.ic_backspace);
            backIv.setColorFilter(M3Ui.INK2, PorterDuff.Mode.SRC_IN);
            backKey.addView(backIv, new FrameLayout.LayoutParams(15, 15, Gravity.CENTER));

            final MorphPinKey okKey = new MorphPinKey(act, KEY_ACTION_BG, KEY_PRESS);
            final ImageView okIv = new ImageView(act);
            okIv.setImageResource(R.drawable.ic_check);
            okKey.addView(okIv, new FrameLayout.LayoutParams(15, 15, Gravity.CENTER));

            final Runnable refreshUi = new Runnable() {
                @Override public void run() {
                    int len = entered.length();
                    dots.setState(len, false);
                    dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.OUTLINE, 1));
                    backIv.setAlpha(len > 0 ? 1f : 0.4f);
                    boolean ready = len >= 4;
                    okKey.setColors(ready ? accent : KEY_ACTION_BG,
                            ready ? M3Ui.mix(accent, M3Ui.INK, 0.18f) : KEY_PRESS);
                    okIv.setColorFilter(ready ? accentOn : M3Ui.HINT, PorterDuff.Mode.SRC_IN);
                }
            };

            final Runnable submit = new Runnable() {
                @Override public void run() {
                    String pin = entered.toString();
                    if (pin.length() == 0) { checking[0] = false; return; }
                    if (verifyPassword(act, pin)) {
                        act.mLockVerified = true;
                        act.replacePage(SearchIndex.PAGE_SCREEN_LOCK);
                    } else {
                        dots.setState(pin.length(), true);
                        dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.DANGER, 1));
                        sub.setTextColor(M3Ui.DANGER);
                        sub.setText("Wrong PIN");
                        shakeView(dotsPill, act.mStore);
                        entered.setLength(0);
                        checking[0] = false;
                        dotsPill.postDelayed(new Runnable() {
                            @Override public void run() {
                                dots.setState(0, false);
                                dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.OUTLINE, 1));
                                okKey.setColors(KEY_ACTION_BG, KEY_PRESS);
                                okIv.setColorFilter(M3Ui.HINT, PorterDuff.Mode.SRC_IN);
                                backIv.setAlpha(0.4f);
                            }
                        }, 360L);
                    }
                }
            };

            backKey.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (checking[0]) return;
                    if (entered.length() > 0) {
                        entered.deleteCharAt(entered.length() - 1);
                        sub.setTextColor(M3Ui.INK2);
                        sub.setText("Enter your current PIN");
                        refreshUi.run();
                    }
                }
            });
            backKey.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    entered.setLength(0);
                    checking[0] = false;
                    sub.setTextColor(M3Ui.INK2);
                    sub.setText("Enter your current PIN");
                    refreshUi.run();
                    return true;
                }
            });
            okKey.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!checking[0]) {
                        checking[0] = true;
                        submit.run();
                    }
                }
            });

            String[][] rows = {
                    { "1", "2", "3" },
                    { "4", "5", "6" },
                    { "7", "8", "9" },
                    { "", "0", "" }
            };
            LinearLayout pad = new LinearLayout(act);
            pad.setOrientation(LinearLayout.VERTICAL);
            pad.setGravity(Gravity.CENTER_HORIZONTAL);
            for (int r = 0; r < 4; r++) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER);
                for (int c = 0; c < 3; c++) {
                    LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(38, 38);
                    klp.setMargins(6, 2, 6, 2);
                    if (r == 3 && c == 0) {
                        row.addView(backKey, klp);
                    } else if (r == 3 && c == 2) {
                        row.addView(okKey, klp);
                    } else {
                        final String digit = rows[r][c];
                        MorphPinKey key = new MorphPinKey(act, KEY_BG, pressTint);
                        TextView tv = new TextView(act);
                        tv.setText(digit);
                        tv.setTypeface(act.mBold);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16f);
                        tv.setTextColor(M3Ui.INK);
                        tv.setGravity(Gravity.CENTER);
                        key.addView(tv, new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                        key.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                if (checking[0] || entered.length() >= 12) return;
                                entered.append(digit);
                                sub.setTextColor(M3Ui.INK2);
                                sub.setText("Enter your current PIN");
                                refreshUi.run();
                                if (autoConfirm && savedLen >= 4 && entered.length() == savedLen) {
                                    checking[0] = true;
                                    dotsPill.postDelayed(submit, 90L);
                                }
                            }
                        });
                        row.addView(key, klp);
                    }
                }
                pad.addView(row);
            }
            wrap.addView(pad);
            refreshUi.run();
            content.addView(wrap);
            return;
        }

        if ("Password".equals(cur)) {
            final boolean[] visible = new boolean[1];
            LinearLayout wrap = new LinearLayout(act);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(6, 6, 6, 6);

            LinearLayout header = new LinearLayout(act);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(M3Ui.makeBadge(act, R.drawable.ic_password, accent, 26, 13),
                    new LinearLayout.LayoutParams(26, 26));
            LinearLayout hText = new LinearLayout(act);
            hText.setOrientation(LinearLayout.VERTICAL);
            hText.setPadding(9, 0, 0, 0);
            TextView title = new TextView(act);
            title.setText("Confirm your password");
            title.setTypeface(act.mBold);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.6f);
            title.setTextColor(M3Ui.INK);
            hText.addView(title);
            TextView sub = new TextView(act);
            sub.setText("Enter your current password");
            sub.setTypeface(act.mNorm);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
            sub.setTextColor(M3Ui.INK2);
            hText.addView(sub);
            header.addView(hText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.bottomMargin = 10;
            wrap.addView(header, hlp);

            final LinearLayout pill = new LinearLayout(act);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(12, 0, 6, 0);
            pill.setBackground(M3Ui.roundRect(M3Ui.PILL, 18f, accent, 2));

            final EditText et = new EditText(act);
            et.setSingleLine(true);
            et.setBackground(null);
            et.setHint("Password");
            et.setHintTextColor(M3Ui.HINT);
            et.setTextColor(M3Ui.INK);
            et.setTypeface(act.mNorm);
            et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            et.setImeOptions(EditorInfo.IME_ACTION_DONE);
            pill.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            final ImageView eye = new ImageView(act);
            eye.setImageResource(R.drawable.ic_visibility_off);
            eye.setColorFilter(M3Ui.INK2, PorterDuff.Mode.SRC_IN);
            eye.setPadding(6, 6, 6, 6);
            eye.setClickable(true);
            eye.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int sel = et.getSelectionEnd();
                    visible[0] = !visible[0];
                    et.setInputType(visible[0]
                            ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                            : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
                    et.setTypeface(act.mNorm);
                    if (sel >= 0 && sel <= et.getText().length()) et.setSelection(sel);
                    eye.setImageResource(visible[0] ? R.drawable.ic_visibility : R.drawable.ic_visibility_off);
                    eye.setColorFilter(visible[0] ? accent : M3Ui.INK2, PorterDuff.Mode.SRC_IN);
                }
            });
            pill.addView(eye, new LinearLayout.LayoutParams(28, 28));
            wrap.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36));

            final TextView caption = new TextView(act);
            caption.setText("");
            caption.setTypeface(act.mNorm);
            caption.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            caption.setTextColor(M3Ui.DANGER);
            caption.setPadding(6, 5, 6, 0);
            caption.setMinHeight(16);
            wrap.addView(caption);

            LinearLayout actions = new LinearLayout(act);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 30);
            alp.topMargin = 6;
            TextView cancelBtn = M3Ui.makePillBtn(act, "Cancel", false, accent, accentOn, act.mBold,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { act.onBackPressed(); }
                    });
            final TextView nextBtn = M3Ui.makePillBtn(act, "Next", false, accent, accentOn, act.mBold, null);
            LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            blp1.rightMargin = 4;
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            blp2.leftMargin = 4;
            actions.addView(cancelBtn, blp1);
            actions.addView(nextBtn, blp2);
            wrap.addView(actions, alp);

            final Runnable updateBtn = new Runnable() {
                @Override public void run() {
                    boolean ready = et.getText() != null && et.getText().length() > 0;
                    nextBtn.setBackground(M3Ui.pillBg(ready ? accent : M3Ui.PILL,
                            ready ? M3Ui.mix(accent, M3Ui.INK, 0.18f) : M3Ui.CARD_PRESS, 15f));
                    nextBtn.setTextColor(ready ? accentOn : M3Ui.HINT);
                }
            };

            final Runnable submit = new Runnable() {
                @Override public void run() {
                    String p = et.getText() != null ? et.getText().toString() : "";
                    if (p.length() == 0) return;
                    if (verifyPassword(act, p)) {
                        act.hideKeyboard();
                        act.mLockVerified = true;
                        act.replacePage(SearchIndex.PAGE_SCREEN_LOCK);
                    } else {
                        pill.setBackground(M3Ui.roundRect(M3Ui.PILL, 18f, M3Ui.DANGER, 2));
                        caption.setText("Wrong password");
                        shakeView(pill, act.mStore);
                        et.setText("");
                        updateBtn.run();
                    }
                }
            };
            nextBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { submit.run(); }
            });
            et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                    submit.run();
                    return true;
                }
            });
            et.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                    pill.setBackground(M3Ui.roundRect(M3Ui.PILL, 18f, accent, 2));
                    caption.setText("");
                    updateBtn.run();
                }
                @Override public void afterTextChanged(Editable s) {}
            });

            updateBtn.run();
            content.addView(wrap);
            et.post(new Runnable() {
                @Override public void run() {
                    et.requestFocus();
                    InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
                }
            });
            return;
        }

        // Pattern confirmation
        LinearLayout card = (LinearLayout) M3Ui.makeCustomCard(act, 14, 14, M3Ui.R_OUTER);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        final TextView prompt = new TextView(act);
        prompt.setText("Confirm your pattern");
        prompt.setTypeface(act.mBold);
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
        prompt.setTextColor(M3Ui.INK);
        prompt.setPadding(0, 0, 0, 8);
        card.addView(prompt);

        final M3PatternView[] gridRef = new M3PatternView[1];
        M3PatternView grid = new M3PatternView(act, accent, new M3PatternView.OnPatternListener() {
            @Override public void onPatternStart() {
                prompt.setTextColor(M3Ui.INK);
                prompt.setText("Confirm your pattern");
            }
            @Override public void onPatternComplete(List<Integer> cells) {
                if (verifyPattern(act, cells)) {
                    act.mLockVerified = true;
                    act.replacePage(SearchIndex.PAGE_SCREEN_LOCK);
                } else {
                    prompt.setTextColor(M3Ui.DANGER);
                    prompt.setText("Wrong pattern");
                    shakeView(gridRef[0], act.mStore);
                    if (gridRef[0] != null) gridRef[0].setError(true);
                }
            }
        });
        gridRef[0] = grid;
        card.addView(grid, new LinearLayout.LayoutParams(170, 170));

        TextView cancel = M3Ui.makePillBtn(act, "Cancel", false, accent, accentOn,
                act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.onBackPressed(); }
                });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        clp.topMargin = 10;
        card.addView(cancel, clp);
        content.addView(card);
    }

    static void renderScreenLock(final SettingsActivity act, LinearLayout content) {
        if (isSecureLock(act) && !act.mLockVerified) {
            renderConfirmLock(act, content);
            return;
        }
        String cur = currentLockStatus(act);
        M3Ui.addSectionHeader(act, content, "Current: " + cur, act.mStore.accent, act.mBold);

        M3Ui.Group g = new M3Ui.Group(act);
        g.add(makeLockRow(act, "None", "Unlock straight to Home", R.drawable.ic_lock,
                "None".equals(cur), false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean ok = clearLock(act) && setLockDisabled(act, true);
                        act.toast(ok ? "Screen lock set to None" : "Could not change screen lock");
                        act.renderKeepScroll();
                    }
                }));
        g.add(makeLockRow(act, "Swipe", "No security · swipe up to unlock", R.drawable.ic_lock,
                "Swipe".equals(cur), false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean ok = clearLock(act) && setLockDisabled(act, false);
                        act.toast(ok ? "Screen lock set to Swipe" : "Could not change screen lock");
                        act.renderKeepScroll();
                    }
                }));
        g.add(makeLockRow(act, "Pattern", "Draw a 3×3 unlock pattern", R.drawable.ic_pattern,
                "Pattern".equals(cur), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        act.navigateTo(SearchIndex.PAGE_SET_PATTERN, true);
                    }
                }));
        g.add(makeLockRow(act, "PIN", "4 or more digits", R.drawable.ic_pin,
                "PIN".equals(cur), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        act.navigateTo(SearchIndex.PAGE_SET_PIN, true);
                    }
                }));
        g.add(makeLockRow(act, "Password", "4 or more characters", R.drawable.ic_password,
                "Password".equals(cur), true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        act.navigateTo(SearchIndex.PAGE_SET_PASSWORD, true);
                    }
                }));
        M3Ui.addGroup(content, g);

        boolean patVis = SettingsStore.getSecureInt(act.getContentResolver(), "lock_pattern_visible_pattern", 1) != 0;
        boolean autoConfirm = SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_PIN_AUTO_CONFIRM, 0) != 0;
        M3Ui.Group opt = new M3Ui.Group(act);
        opt.add(M3Ui.makeToggleRow(act, "Auto-confirm unlock", "Unlock PIN without pressing Enter",
                autoConfirm, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        act.mStore.setInt(SettingsStore.KEY_PIN_AUTO_CONFIRM, on ? 1 : 0);
                    }
                }));
        opt.add(M3Ui.makeToggleRow(act, "Make pattern visible", "Show connecting line on lockscreen",
                patVis, act.mStore, act.mBold, act.mNorm, new M3Ui.OnToggle() {
                    @Override public void onToggle(boolean on, TextView sub, M3Switch sw) {
                        Object lpu = newLockPatternUtils(act);
                        if (lpu != null) {
                            try {
                                lpu.getClass().getMethod("setVisiblePatternEnabled", boolean.class).invoke(lpu, on);
                            } catch (Throwable e) {
                                Log.w(TAG, "setVisiblePatternEnabled failed", e);
                            }
                        }
                    }
                }));
        opt.add(M3Ui.makeRow(act, "Lockscreen clock & style", "Clock style, dim tint, owner text",
                R.drawable.ic_palette, act.mStore.accent, act.mBold, act.mNorm, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { act.navigateTo(SearchIndex.PAGE_LOCKSCREEN, true); }
                }));
        M3Ui.addGroup(content, opt);
    }

    private static StateListDrawable ovalBg(int normal, int pressed) {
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

    private static void shakeView(View v, SettingsStore store) {
        long dur = store.animMs(280L);
        if (dur <= 0L) return;
        v.animate().cancel();
        v.setTranslationX(0f);
        v.animate().translationX(8f).setDuration(dur).setInterpolator(new CycleInterpolator(3f))
                .withEndAction(new Runnable() {
                    @Override public void run() { v.setTranslationX(0f); }
                }).start();
    }

    // ---------------- Remastered Pixel M3 PIN Setup ----------------
    private static int mixArgb(int a, int b, float w) {
        float i = 1f - w;
        return Color.argb(
                Math.round(Color.alpha(a) * i + Color.alpha(b) * w),
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static final class MorphPinKey extends FrameLayout {
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private int mBaseCol;
        private int mPressCol;
        private float mFrac = 0f;
        private float mTarget = 0f;
        private long mLast = 0L;
        private boolean mAnim = false;

        MorphPinKey(Context ctx, int baseCol, int pressCol) {
            super(ctx);
            mBaseCol = baseCol;
            mPressCol = pressCol;
            setWillNotDraw(false);
            setClickable(true);
        }

        void setColors(int baseCol, int pressCol) {
            mBaseCol = baseCol;
            mPressCol = pressCol;
            invalidate();
        }

        private void go(float t) {
            mTarget = t;
            mLast = android.os.SystemClock.uptimeMillis();
            mAnim = true;
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) go(1f);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) go(0f);
            return super.onTouchEvent(ev);
        }

        @Override protected void onDraw(Canvas c) {
            if (mAnim) {
                long now = android.os.SystemClock.uptimeMillis();
                float dt = Math.min(50f, Math.max(1f, now - mLast));
                mLast = now;
                if (mFrac < mTarget) mFrac = Math.min(mTarget, mFrac + dt / 90f);
                else if (mFrac > mTarget) mFrac = Math.max(mTarget, mFrac - dt / 180f);
                if (Math.abs(mFrac - mTarget) < 0.005f) {
                    mFrac = mTarget;
                    mAnim = false;
                } else {
                    postInvalidateOnAnimation();
                }
            }
            float w = getWidth(), h = getHeight();
            float s = 1f - 0.08f * mFrac;
            float dx = w * (1f - s) * 0.5f;
            float dy = h * (1f - s) * 0.5f;
            mRect.set(dx, dy, w - dx, h - dy);
            float maxR = Math.min(mRect.width(), mRect.height()) * 0.5f;
            float rad = maxR + (9f - maxR) * mFrac;
            mBg.setColor(mixArgb(mBaseCol, mPressCol, mFrac));
            c.drawRoundRect(mRect, rad, rad, mBg);
        }
    }

    private static final class M3PinDotsView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] mPop = new float[12];
        private int mCount = 0;
        private boolean mError = false;
        private final int mAccent;
        private long mLast = 0L;
        private boolean mAnim = false;

        M3PinDotsView(Context ctx, int accent) {
            super(ctx);
            mAccent = accent;
        }

        void setState(int count, boolean error) {
            int cl = Math.max(0, Math.min(12, count));
            if (cl > mCount) {
                for (int i = mCount; i < cl; i++) mPop[i] = 0.01f;
            }
            mCount = cl;
            mError = error;
            mLast = android.os.SystemClock.uptimeMillis();
            mAnim = true;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            boolean more = false;
            if (mAnim) {
                long now = android.os.SystemClock.uptimeMillis();
                float dt = Math.min(50f, Math.max(1f, now - mLast));
                mLast = now;
                for (int i = 0; i < 12; i++) {
                    if (i < mCount && mPop[i] < 1f) {
                        mPop[i] = Math.min(1f, mPop[i] + dt / 170f);
                        if (mPop[i] < 1f) more = true;
                    } else if (i >= mCount && mPop[i] > 0f) {
                        mPop[i] = Math.max(0f, mPop[i] - dt / 110f);
                        if (mPop[i] > 0f) more = true;
                    }
                }
                if (!more) mAnim = false;
            }
            float w = getWidth();
            float cy = getHeight() * 0.5f;
            int total = Math.max(4, mCount);
            float spacing = total <= 6 ? 14f : (total <= 8 ? 12f : 9.5f);
            float startX = w * 0.5f - (total - 1) * spacing * 0.5f;
            for (int i = 0; i < total; i++) {
                float cx = startX + i * spacing;
                float p = i < 12 ? mPop[i] : 0f;
                if (p > 0.01f) {
                    float s = i < mCount ? (1f + (float) Math.sin(p * Math.PI) * 0.3f * (1f - p)) : p;
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setColor(mError ? M3Ui.DANGER : mAccent);
                    c.drawCircle(cx, cy, 4.2f * Math.max(0.15f, s), mPaint);
                } else {
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(1.5f);
                    mPaint.setColor(mError ? M3Ui.DANGER : DOT_IDLE);
                    c.drawCircle(cx, cy, 3.2f, mPaint);
                }
            }
            if (more) postInvalidateOnAnimation();
        }
    }

    static void renderPinSetup(final SettingsActivity act, LinearLayout content) {
        final int accent = act.mStore.accent;
        final int accentOn = act.mStore.accentOn;
        final String[] firstPin = new String[1];
        final StringBuilder entered = new StringBuilder();
        final boolean[] isConfirm = new boolean[1];
        final boolean[] autoUnlock = new boolean[] {
                SettingsStore.getInt(act.getContentResolver(), SettingsStore.KEY_PIN_AUTO_CONFIRM, 0) != 0
        };

        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        wrap.setPadding(6, 0, 6, 2);

        final TextView title = new TextView(act);
        title.setText("Set a PIN");
        title.setTypeface(act.mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.6f);
        title.setTextColor(M3Ui.INK);
        title.setGravity(Gravity.CENTER);
        wrap.addView(title);

        final TextView sub = new TextView(act);
        sub.setText("Step 1 of 2 · At least 4 digits");
        sub.setTypeface(act.mNorm);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.4f);
        sub.setTextColor(M3Ui.INK2);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = 1;
        wrap.addView(sub, slp);

        final FrameLayout dotsPill = new FrameLayout(act);
        dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.OUTLINE, 1));
        final M3PinDotsView dots = new M3PinDotsView(act, accent);
        dotsPill.addView(dots, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(158, 22);
        dlp.topMargin = 4;
        dlp.bottomMargin = 5;
        wrap.addView(dotsPill, dlp);

        final int pressTint = mixArgb(KEY_BG, accent, 0.35f);
        final MorphPinKey backKey = new MorphPinKey(act, KEY_ACTION_BG, pressTint);
        final ImageView backIv = new ImageView(act);
        backIv.setImageResource(R.drawable.ic_backspace);
        backIv.setColorFilter(M3Ui.INK2, PorterDuff.Mode.SRC_IN);
        backKey.addView(backIv, new FrameLayout.LayoutParams(15, 15, Gravity.CENTER));

        final MorphPinKey okKey = new MorphPinKey(act, KEY_ACTION_BG, KEY_PRESS);
        final ImageView okIv = new ImageView(act);
        okIv.setImageResource(R.drawable.ic_arrow_forward);
        okKey.addView(okIv, new FrameLayout.LayoutParams(15, 15, Gravity.CENTER));

        final Runnable refreshUi = new Runnable() {
            @Override public void run() {
                int len = entered.length();
                dots.setState(len, false);
                dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.OUTLINE, 1));
                backIv.setAlpha(len > 0 ? 1f : 0.4f);
                boolean ready = len >= 4;
                okIv.setImageResource(isConfirm[0] ? R.drawable.ic_check : R.drawable.ic_arrow_forward);
                okKey.setColors(ready ? accent : KEY_ACTION_BG,
                        ready ? M3Ui.mix(accent, M3Ui.INK, 0.18f) : KEY_PRESS);
                okIv.setColorFilter(ready ? accentOn : M3Ui.HINT, PorterDuff.Mode.SRC_IN);
            }
        };

        final Runnable showError = new Runnable() {
            @Override public void run() {
                dots.setState(entered.length(), true);
                dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.DANGER, 1));
                sub.setTextColor(M3Ui.DANGER);
                shakeView(dotsPill, act.mStore);
            }
        };

        final Runnable stepConfirm = new Runnable() {
            @Override public void run() {
                isConfirm[0] = true;
                entered.setLength(0);
                title.setText("Re-enter your PIN");
                sub.setTextColor(M3Ui.INK2);
                sub.setText("Step 2 of 2 · Confirm your PIN");
                refreshUi.run();
                long dur = act.mStore.animMs(180L);
                if (dur > 0L) {
                    title.setAlpha(0.2f);
                    title.animate().alpha(1f).setDuration(dur).setInterpolator(new DecelerateInterpolator(1.8f)).start();
                }
            }
        };

        backKey.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (entered.length() > 0) {
                    entered.deleteCharAt(entered.length() - 1);
                    sub.setTextColor(M3Ui.INK2);
                    sub.setText(isConfirm[0] ? "Step 2 of 2 · Confirm your PIN" : "Step 1 of 2 · At least 4 digits");
                    refreshUi.run();
                }
            }
        });
        backKey.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                entered.setLength(0);
                sub.setTextColor(M3Ui.INK2);
                sub.setText(isConfirm[0] ? "Step 2 of 2 · Confirm your PIN" : "Step 1 of 2 · At least 4 digits");
                refreshUi.run();
                return true;
            }
        });

        okKey.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String cur = entered.toString();
                if (cur.length() < 4) {
                    sub.setText("Use at least 4 digits");
                    showError.run();
                    return;
                }
                if (!isConfirm[0]) {
                    firstPin[0] = cur;
                    stepConfirm.run();
                } else {
                    if (cur.equals(firstPin[0])) {
                        act.mStore.putSysInt(SettingsStore.KEY_PIN_AUTO_CONFIRM, autoUnlock[0] ? 1 : 0);
                        boolean ok = savePassword(act, firstPin[0], 131072);
                        act.toast(ok ? "PIN saved" : "Could not save PIN");
                        act.onBackPressed();
                    } else {
                        sub.setText("PINs don't match. Try again.");
                        showError.run();
                        entered.setLength(0);
                        dotsPill.postDelayed(new Runnable() {
                            @Override public void run() {
                                dots.setState(0, false);
                                dotsPill.setBackground(M3Ui.roundRect(M3Ui.CARD, 12f, M3Ui.OUTLINE, 1));
                                okKey.setColors(KEY_ACTION_BG, KEY_PRESS);
                                okIv.setColorFilter(M3Ui.HINT, PorterDuff.Mode.SRC_IN);
                                backIv.setAlpha(0.4f);
                            }
                        }, 360L);
                    }
                }
            }
        });

        String[][] rows = {
                { "1", "2", "3" },
                { "4", "5", "6" },
                { "7", "8", "9" },
                { "", "0", "" }
        };
        LinearLayout pad = new LinearLayout(act);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setGravity(Gravity.CENTER_HORIZONTAL);
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(36, 36);
                klp.setMargins(6, 2, 6, 2);
                if (r == 3 && c == 0) {
                    row.addView(backKey, klp);
                } else if (r == 3 && c == 2) {
                    row.addView(okKey, klp);
                } else {
                    final String digit = rows[r][c];
                    MorphPinKey key = new MorphPinKey(act, KEY_BG, pressTint);
                    TextView tv = new TextView(act);
                    tv.setText(digit);
                    tv.setTypeface(act.mBold);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15.5f);
                    tv.setTextColor(M3Ui.INK);
                    tv.setGravity(Gravity.CENTER);
                    key.addView(tv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    key.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (entered.length() >= 12) return;
                            entered.append(digit);
                            sub.setTextColor(M3Ui.INK2);
                            sub.setText(isConfirm[0] ? "Step 2 of 2 · Confirm your PIN" : "Step 1 of 2 · At least 4 digits");
                            refreshUi.run();
                        }
                    });
                    row.addView(key, klp);
                }
            }
            pad.addView(row);
        }
        wrap.addView(pad);

        // Compact M3 pill toggle: Auto-confirm unlock (fits cleanly on 240x320 with zero scroll)
        final LinearLayout autoChip = new LinearLayout(act);
        autoChip.setOrientation(LinearLayout.HORIZONTAL);
        autoChip.setGravity(Gravity.CENTER);
        autoChip.setPadding(10, 0, 10, 0);
        autoChip.setClickable(true);
        final ImageView autoIv = new ImageView(act);
        autoIv.setImageResource(R.drawable.ic_check);
        autoChip.addView(autoIv, new LinearLayout.LayoutParams(12, 12));
        final TextView autoTv = new TextView(act);
        autoTv.setText("Auto-confirm unlock");
        autoTv.setTypeface(act.mBold);
        autoTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
        autoTv.setPadding(5, 0, 0, 0);
        autoChip.addView(autoTv);

        final Runnable paintAutoChip = new Runnable() {
            @Override public void run() {
                boolean on = autoUnlock[0];
                autoChip.setBackground(M3Ui.roundRect(
                        on ? mixArgb(M3Ui.CARD, accent, 0.24f) : M3Ui.CARD,
                        12f, on ? accent : M3Ui.OUTLINE, 1));
                autoIv.setVisibility(on ? View.VISIBLE : View.GONE);
                autoIv.setColorFilter(accent, PorterDuff.Mode.SRC_IN);
                autoTv.setPadding(on ? 5 : 0, 0, 0, 0);
                autoTv.setTextColor(on ? accent : M3Ui.INK2);
            }
        };
        autoChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                autoUnlock[0] = !autoUnlock[0];
                act.mStore.setInt(SettingsStore.KEY_PIN_AUTO_CONFIRM, autoUnlock[0] ? 1 : 0);
                paintAutoChip.run();
            }
        });
        paintAutoChip.run();
        LinearLayout.LayoutParams aclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 24);
        aclp.topMargin = 5;
        wrap.addView(autoChip, aclp);

        refreshUi.run();
        content.addView(wrap);
    }

    // ---------------- Remastered Pixel M3 Password Setup ----------------
    static void renderPasswordSetup(final SettingsActivity act, LinearLayout content) {
        final int accent = act.mStore.accent;
        final int accentOn = act.mStore.accentOn;
        final String[] firstPwd = new String[1];
        final boolean[] isConfirm = new boolean[1];
        final boolean[] visible = new boolean[1];

        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(6, 4, 6, 6);

        // Compact header row (matches M3 lockscreen + stays above IME)
        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(M3Ui.makeBadge(act, R.drawable.ic_password, accent, 26, 13),
                new LinearLayout.LayoutParams(26, 26));

        LinearLayout hText = new LinearLayout(act);
        hText.setOrientation(LinearLayout.VERTICAL);
        hText.setPadding(9, 0, 0, 0);
        final TextView title = new TextView(act);
        title.setText("Set a password");
        title.setTypeface(act.mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.8f);
        title.setTextColor(M3Ui.INK);
        hText.addView(title);

        final TextView sub = new TextView(act);
        sub.setText("Step 1 of 2 · At least 4 characters");
        sub.setTypeface(act.mNorm);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
        sub.setTextColor(M3Ui.INK2);
        hText.addView(sub);
        header.addView(hText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = 10;
        wrap.addView(header, hlp);

        // M3 tonal/outlined password pill with eye toggle
        final LinearLayout pill = new LinearLayout(act);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(12, 0, 6, 0);
        pill.setBackground(M3Ui.roundRect(M3Ui.PILL, 18f, accent, 2));

        final EditText et = new EditText(act);
        et.setSingleLine(true);
        et.setBackground(null);
        et.setHint("Password");
        et.setHintTextColor(M3Ui.HINT);
        et.setTextColor(M3Ui.INK);
        et.setTypeface(act.mNorm);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        pill.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final ImageView eye = new ImageView(act);
        eye.setImageResource(R.drawable.ic_visibility_off);
        eye.setColorFilter(M3Ui.INK2, PorterDuff.Mode.SRC_IN);
        eye.setPadding(6, 6, 6, 6);
        eye.setClickable(true);
        eye.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int sel = et.getSelectionEnd();
                visible[0] = !visible[0];
                et.setInputType(visible[0]
                        ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                        : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
                et.setTypeface(act.mNorm);
                if (sel >= 0 && sel <= et.getText().length()) et.setSelection(sel);
                eye.setImageResource(visible[0] ? R.drawable.ic_visibility : R.drawable.ic_visibility_off);
                eye.setColorFilter(visible[0] ? accent : M3Ui.INK2, PorterDuff.Mode.SRC_IN);
            }
        });
        pill.addView(eye, new LinearLayout.LayoutParams(28, 28));
        wrap.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36));

        final TextView caption = new TextView(act);
        caption.setText("0 / 4+ characters");
        caption.setTypeface(act.mNorm);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        caption.setTextColor(M3Ui.HINT);
        caption.setPadding(6, 5, 6, 0);
        caption.setMinHeight(16);
        wrap.addView(caption);

        // Action row: Cancel/Back + Next/Confirm
        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 30);
        alp.topMargin = 8;

        final TextView leftBtn = M3Ui.makePillBtn(act, "Cancel", false, accent, accentOn, act.mBold, null);
        final TextView rightBtn = M3Ui.makePillBtn(act, "Next", false, accent, accentOn, act.mBold, null);

        LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        blp1.rightMargin = 4;
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        blp2.leftMargin = 4;
        actions.addView(leftBtn, blp1);
        actions.addView(rightBtn, blp2);
        wrap.addView(actions, alp);

        final Runnable updateState = new Runnable() {
            @Override public void run() {
                int len = et.getText() != null ? et.getText().length() : 0;
                boolean ready = len >= 4;
                pill.setBackground(M3Ui.roundRect(M3Ui.PILL, 18f, accent, 2));
                if (isConfirm[0]) {
                    leftBtn.setText("Back");
                    rightBtn.setText("Confirm");
                    caption.setTextColor(ready ? accent : M3Ui.HINT);
                    caption.setText(ready ? "Press Confirm to save" : "Re-enter your password");
                } else {
                    leftBtn.setText("Cancel");
                    rightBtn.setText("Next");
                    caption.setTextColor(ready ? accent : M3Ui.HINT);
                    caption.setText(ready ? "Ready" : (len + " / 4+ characters"));
                }
                rightBtn.setBackground(M3Ui.pillBg(ready ? accent : M3Ui.PILL,
                        ready ? M3Ui.mix(accent, M3Ui.INK, 0.18f) : M3Ui.CARD_PRESS, 15f));
                rightBtn.setTextColor(ready ? accentOn : M3Ui.HINT);
            }
        };

        final Runnable submit = new Runnable() {
            @Override public void run() {
                String cur = et.getText() != null ? et.getText().toString() : "";
                if (cur.length() < 4) {
                    pill.setBackground(M3Ui.roundRect(M3Ui.PILL, 18f, M3Ui.DANGER, 2));
                    caption.setTextColor(M3Ui.DANGER);
                    caption.setText("Use at least 4 characters");
                    shakeView(pill, act.mStore);
                    return;
                }
                if (!isConfirm[0]) {
                    firstPwd[0] = cur;
                    isConfirm[0] = true;
                    title.setText("Re-enter password");
                    sub.setText("Step 2 of 2 · Confirm password");
                    et.setImeOptions(EditorInfo.IME_ACTION_DONE);
                    et.setText("");
                    updateState.run();
                } else {
                    if (cur.equals(firstPwd[0])) {
                        boolean ok = savePassword(act, firstPwd[0], 327680);
                        act.hideKeyboard();
                        act.toast(ok ? "Password saved" : "Could not save password");
                        act.onBackPressed();
                    } else {
                        pill.setBackground(M3Ui.roundRect(M3Ui.PILL, 18f, M3Ui.DANGER, 2));
                        caption.setTextColor(M3Ui.DANGER);
                        caption.setText("Passwords don't match");
                        shakeView(pill, act.mStore);
                        et.setText("");
                    }
                }
            }
        };

        leftBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (isConfirm[0]) {
                    isConfirm[0] = false;
                    firstPwd[0] = null;
                    title.setText("Set a password");
                    sub.setText("Step 1 of 2 · At least 4 characters");
                    et.setImeOptions(EditorInfo.IME_ACTION_NEXT);
                    et.setText("");
                    updateState.run();
                } else {
                    act.onBackPressed();
                }
            }
        });
        rightBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { submit.run(); }
        });
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                submit.run();
                return true;
            }
        });
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { updateState.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        View banner = M3Ui.makeHintBanner(act,
                "Remember your password. You'll need it to unlock your device.",
                R.drawable.ic_info, accent, act.mNorm);
        LinearLayout.LayoutParams bnlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bnlp.topMargin = 12;
        wrap.addView(banner, bnlp);

        updateState.run();
        content.addView(wrap);
        et.post(new Runnable() {
            @Override public void run() {
                et.requestFocus();
                InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    static void renderPatternSetup(final SettingsActivity act, final LinearLayout content) {
        final List<Integer>[] firstRef = new List[1];
        LinearLayout card = (LinearLayout) M3Ui.makeCustomCard(act, 14, 14, M3Ui.R_OUTER);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        final TextView prompt = new TextView(act);
        prompt.setText("Draw an unlock pattern (4+ dots)");
        prompt.setTypeface(act.mBold);
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        prompt.setTextColor(M3Ui.INK);
        prompt.setPadding(0, 0, 0, 8);
        card.addView(prompt);

        final M3PatternView[] gridRef = new M3PatternView[1];
        M3PatternView grid = new M3PatternView(act, act.mStore.accent, new M3PatternView.OnPatternListener() {
            @Override public void onPatternStart() {}
            @Override public void onPatternComplete(List<Integer> cells) {
                if (cells.size() < 4) {
                    prompt.setText("Connect at least 4 dots");
                    if (gridRef[0] != null) gridRef[0].setError(true);
                    return;
                }
                if (firstRef[0] == null) {
                    firstRef[0] = cells;
                    prompt.setText("Draw pattern again to confirm");
                    if (gridRef[0] != null) gridRef[0].clearPattern();
                } else {
                    if (firstRef[0].equals(cells)) {
                        boolean ok = savePattern(act, cells);
                        act.toast(ok ? "Pattern saved" : "Could not save pattern");
                        act.onBackPressed();
                    } else {
                        firstRef[0] = null;
                        prompt.setText("Patterns didn't match. Try again.");
                        if (gridRef[0] != null) gridRef[0].setError(true);
                    }
                }
            }
        });
        gridRef[0] = grid;
        card.addView(grid, new LinearLayout.LayoutParams(170, 170));

        TextView cancel = M3Ui.makePillBtn(act, "Cancel", false, act.mStore.accent, act.mStore.accentOn,
                act.mBold, new View.OnClickListener() {
                    @Override public void onClick(View v) { act.onBackPressed(); }
                });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        clp.topMargin = 10;
        card.addView(cancel, clp);
        content.addView(card);
    }

    // ---------------- Item 28: Personal Dictionary ----------------
    static void renderDictionary(final SettingsActivity act, LinearLayout content) {
        M3Ui.Group top = new M3Ui.Group(act);
        top.add(M3Ui.makeRow(act, "Add word", "Save custom word for keyboard", R.drawable.ic_keyboard,
                act.mStore.accent, act.mBold, act.mNorm, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        M3Dialog.showTextInput(act, "Add word", "Word or phrase", "", false, "Add",
                                act.mStore.accent, new M3Dialog.OnText() {
                                    @Override public void onSubmit(String word) {
                                        if (word.trim().length() == 0) return;
                                        try {
                                            ContentValues cv = new ContentValues();
                                            cv.put(UserDictionary.Words.WORD, word.trim());
                                            cv.put(UserDictionary.Words.FREQUENCY, 250);
                                            cv.put(UserDictionary.Words.LOCALE, Locale.getDefault().toString());
                                            act.getContentResolver().insert(UserDictionary.Words.CONTENT_URI, cv);
                                            act.toast("Added \"" + word.trim() + "\"");
                                            act.renderKeepScroll();
                                        } catch (Throwable e) { act.toast("Dictionary unavailable"); }
                                    }
                                });
                    }
                }));
        M3Ui.addGroup(content, top);

        M3Ui.addSectionHeader(act, content, "Saved words", act.mStore.accent, act.mBold);
        M3Ui.Group g = new M3Ui.Group(act);
        Cursor c = null;
        int count = 0;
        try {
            c = act.getContentResolver().query(UserDictionary.Words.CONTENT_URI,
                    new String[] { UserDictionary.Words._ID, UserDictionary.Words.WORD },
                    null, null, UserDictionary.Words.WORD + " ASC");
            while (c != null && c.moveToNext() && count < 40) {
                final long id = c.getLong(0);
                final String w = c.getString(1);
                g.add(M3Ui.makeRow(act, w, "Tap to remove", R.drawable.ic_delete, M3Ui.HINT,
                        act.mBold, act.mNorm, false, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                try {
                                    act.getContentResolver().delete(
                                            Uri.withAppendedPath(UserDictionary.Words.CONTENT_URI, String.valueOf(id)),
                                            null, null);
                                    act.toast("Removed \"" + w + "\"");
                                    act.renderKeepScroll();
                                } catch (Throwable ignored) {}
                            }
                        }));
                count++;
            }
        } catch (Throwable ignored) {}
        finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} }
        if (count == 0) {
            g.add(M3Ui.makeInfoRow(act, "No custom words", "Tap Add word above to add entries.", act.mBold, act.mNorm));
        }
        M3Ui.addGroup(content, g);
    }

    // ---------------- Item 29: Full Searchable Timezone Picker ----------------
    static void showFullTimezoneDialog(final SettingsActivity act, final TextView sub) {
        M3Dialog.showTextInput(act, "Filter time zones", "City or region (empty = all)", "", false, "Show",
                act.mStore.accent, new M3Dialog.OnText() {
                    @Override public void onSubmit(String query) {
                        String q = query != null ? query.trim().toLowerCase(Locale.US) : "";
                        String[] allIds = TimeZone.getAvailableIDs();
                        List<String> ids = new ArrayList<String>();
                        for (String id : allIds) {
                            if (id.contains("/") && (q.length() == 0 || id.toLowerCase(Locale.US).contains(q))) {
                                ids.add(id);
                            }
                        }
                        if (ids.isEmpty()) { act.toast("No matching time zones"); return; }
                        Collections.sort(ids, new Comparator<String>() {
                            @Override public int compare(String a, String b) {
                                int d = TimeZone.getTimeZone(a).getRawOffset() - TimeZone.getTimeZone(b).getRawOffset();
                                return d != 0 ? d : a.compareTo(b);
                            }
                        });
                        final String[] arr = ids.toArray(new String[0]);
                        final String[] lbls = new String[arr.length];
                        String curTz = TimeZone.getDefault().getID();
                        int sel = 0;
                        long now = System.currentTimeMillis();
                        for (int i = 0; i < arr.length; i++) {
                            int offMin = TimeZone.getTimeZone(arr[i]).getOffset(now) / 60000;
                            String sign = offMin >= 0 ? "+" : "-";
                            int abs = Math.abs(offMin);
                            lbls[i] = String.format(Locale.US, "(GMT%s%02d:%02d) %s", sign, abs / 60, abs % 60, arr[i].replace('_', ' '));
                            if (arr[i].equals(curTz)) sel = i;
                        }
                        M3Dialog.showSingleChoice(act, "Select time zone (" + arr.length + ")", lbls, sel, act.mStore.accent,
                                new M3Dialog.OnIndex() {
                                    @Override public void onSelect(int w) {
                                        try {
                                            ((AlarmManager) act.getSystemService(SettingsActivity.ALARM_SERVICE)).setTimeZone(arr[w]);
                                            if (sub != null) sub.setText(arr[w]);
                                            act.toast("Time zone: " + arr[w]);
                                        } catch (Throwable ignored) { act.toast("Needs SET_TIME_ZONE permission"); }
                                    }
                                });
                    }
                });
    }
}
