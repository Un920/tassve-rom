package com.tassve.style;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Mini Pixel "Wallpaper & style" hub (com.tassve.style).
 * Pure zero-dependency API 19 Java: M3 animated switches, live color transitions,
 * in-place updates (zero scroll reset), zero AlertDialog, M3 Wallpaper Picker handoff.
 */
public final class StyleActivity extends Activity {
    private static final String[][] SHAPES = new String[][] {
            { "circle", "Circle" },
            { "squircle", "Squircle" },
            { "rounded_square", "Round" },
            { "square", "Square" }
    };
    private static final int[] TINTS = new int[] { 0, 20, 40, 60 };
    private static final String[] TINT_LABELS = new String[] { "0%", "20%", "40%", "60%" };
    private static final float[] ANIMS = new float[] { 0.0f, 0.25f, 0.5f, 1.0f };
    private static final String[] ANIM_LABELS = new String[] { "Off", "0.25x", "0.5x", "1.0x" };

    private StyleStore mStore;
    private Typeface mBold;
    private Typeface mNormal;

    private StylePreviewView mPreview;
    private TextView mWallpaperBtn;
    private SwatchView[] mSwatches;
    private EditText mHexInput;
    private TextView mHexApplyBtn;

    private TextView[] mShapePills;
    private M3Switch mThemedSwitch;

    private M3Switch mBlurSwitch;
    private TextView[] mTintPills;
    private M3Switch mSearchSwitch;

    private TextView[] mAnimPills;
    private TextView mResetBtn;

    private int mDisplayAccent;
    private ValueAnimator mAccentAnim;

    private boolean mRegistered = false;
    private final BroadcastReceiver mThemeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mStore.reload(intent);
            refreshUi(true);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mStore = new StyleStore(this);
        mDisplayAccent = mStore.accentColor;
        mBold = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        mNormal = Typeface.create("sans-serif", Typeface.NORMAL);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(StyleStore.SURFACE_WINDOW);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.requestFocus();

        // Compact flat header bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(10, 6, 10, 5);
        topBar.setBackgroundColor(StyleStore.SURFACE_WINDOW);

        TextView backBtn = new TextView(this);
        backBtn.setText("‹");
        backBtn.setTypeface(mBold);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 19f);
        backBtn.setTextColor(StyleStore.INK_PRIMARY);
        backBtn.setPadding(2, 0, 10, 1);
        M3Dialog.attachPressScale(backBtn);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topBar.addView(backBtn);

        TextView headerTitle = new TextView(this);
        headerTitle.setText("Wallpaper & style");
        headerTitle.setTypeface(mBold);
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13.5f);
        headerTitle.setTextColor(StyleStore.INK_PRIMARY);
        topBar.addView(headerTitle);
        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(8, 2, 8, 12);

        // 1. Live Mini Preview card
        mPreview = new StylePreviewView(this, mStore);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 66);
        prevLp.bottomMargin = 7;
        content.addView(mPreview, prevLp);

        // 2. Prominent Change Wallpaper button at TOP
        mWallpaperBtn = new TextView(this);
        mWallpaperBtn.setText("Change wallpaper");
        mWallpaperBtn.setTypeface(mBold);
        mWallpaperBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        mWallpaperBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 28);
        wpLp.bottomMargin = 7;
        M3Dialog.attachPressScale(mWallpaperBtn);
        mWallpaperBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openWallpaperPicker(); }
        });
        content.addView(mWallpaperBtn, wpLp);

        // 3. Accent Color Picker card (swatches built ONCE)
        LinearLayout accentCard = makeCard("Accent color");
        LinearLayout swatchRow = new LinearLayout(this);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
        mSwatches = new SwatchView[StyleStore.PRESETS.length];
        for (int i = 0; i < StyleStore.PRESETS.length; i++) {
            final StyleStore.Preset p = StyleStore.PRESETS[i];
            SwatchView sv = new SwatchView(this, p.primary, p.on);
            sv.setContentDescription(p.label);
            M3Dialog.attachPressScale(sv);
            sv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mHexInput.clearFocus();
                    mStore.setAccent(p.primaryHex, p.onHex);
                    mHexInput.setText(p.primaryHex);
                    refreshUi(true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 26, 1f);
            lp.leftMargin = 1;
            lp.rightMargin = 1;
            swatchRow.addView(sv, lp);
            mSwatches[i] = sv;
        }
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 28);
        srLp.bottomMargin = 6;
        accentCard.addView(swatchRow, srLp);

        LinearLayout hexRow = new LinearLayout(this);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);

        mHexInput = new EditText(this);
        mHexInput.setSingleLine(true);
        mHexInput.setHint("#D0BCFF");
        mHexInput.setHintTextColor(StyleStore.INK_HINT);
        mHexInput.setTextColor(StyleStore.INK_PRIMARY);
        mHexInput.setTypeface(mNormal);
        mHexInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mHexInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        mHexInput.setFilters(new InputFilter[] { new InputFilter.LengthFilter(7) });
        mHexInput.setPadding(8, 3, 8, 3);
        hexRow.addView(mHexInput, new LinearLayout.LayoutParams(0, 24, 1f));

        mHexApplyBtn = new TextView(this);
        mHexApplyBtn.setText("Apply");
        mHexApplyBtn.setTypeface(mBold);
        mHexApplyBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        mHexApplyBtn.setGravity(Gravity.CENTER);
        mHexApplyBtn.setPadding(10, 0, 10, 0);
        LinearLayout.LayoutParams haLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, 24);
        haLp.leftMargin = 6;
        M3Dialog.attachPressScale(mHexApplyBtn);
        mHexApplyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String parsed = StyleStore.parseUserHex(mHexInput.getText().toString());
                if (parsed == null) {
                    Toast.makeText(StyleActivity.this, "Enter 6-digit hex (e.g. #8AB4F8)", Toast.LENGTH_SHORT).show();
                    return;
                }
                hideKeyboard();
                mStore.setAccent(parsed, null);
                refreshUi(true);
                Toast.makeText(StyleActivity.this, "Applied " + parsed, Toast.LENGTH_SHORT).show();
            }
        });
        hexRow.addView(mHexApplyBtn, haLp);
        accentCard.addView(hexRow);
        content.addView(accentCard, cardLp());

        // 4. Icon Style card
        LinearLayout iconCard = makeCard("Icon style");
        LinearLayout shapeRow = new LinearLayout(this);
        shapeRow.setOrientation(LinearLayout.HORIZONTAL);
        mShapePills = new TextView[SHAPES.length];
        for (int i = 0; i < SHAPES.length; i++) {
            final String id = SHAPES[i][0];
            TextView pill = buildPill(SHAPES[i][1], i < SHAPES.length - 1 ? 3 : 0, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mStore.setIconShape(id);
                    updateShapePills();
                    mPreview.update(mStore);
                }
            });
            shapeRow.addView(pill);
            mShapePills[i] = pill;
        }
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24);
        shLp.bottomMargin = 6;
        iconCard.addView(shapeRow, shLp);

        mThemedSwitch = makeToggleRow(iconCard, "Themed monochrome icons", mStore.themedIcons, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !mStore.themedIcons;
                mStore.setThemedIcons(next);
                mThemedSwitch.setChecked(next, true);
                mPreview.update(mStore);
            }
        });
        content.addView(iconCard, cardLp());

        // 5. Home & Drawer card (Home clock widget option REMOVED — clock is now an independent movable widget)
        LinearLayout homeCard = makeCard("Home & drawer");
        mBlurSwitch = makeToggleRow(homeCard, "Frosted drawer blur", mStore.drawerBlur, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !mStore.drawerBlur;
                mStore.setDrawerBlur(next);
                mBlurSwitch.setChecked(next, true);
            }
        });
        TextView tintLbl = new TextView(this);
        tintLbl.setText("Dock & drawer tint");
        tintLbl.setTypeface(mNormal);
        tintLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        tintLbl.setTextColor(StyleStore.INK_SECONDARY);
        tintLbl.setPadding(2, 4, 0, 3);
        homeCard.addView(tintLbl);

        LinearLayout tintRow = new LinearLayout(this);
        tintRow.setOrientation(LinearLayout.HORIZONTAL);
        mTintPills = new TextView[TINTS.length];
        for (int i = 0; i < TINTS.length; i++) {
            final int tv = TINTS[i];
            TextView pill = buildPill(TINT_LABELS[i], i < TINTS.length - 1 ? 4 : 0, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mStore.setBlurTint(tv);
                    updateTintPills();
                }
            });
            tintRow.addView(pill);
            mTintPills[i] = pill;
        }
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 22);
        tLp.bottomMargin = 5;
        homeCard.addView(tintRow, tLp);

        mSearchSwitch = makeToggleRow(homeCard, "Home search bar", mStore.showSearchBar, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !mStore.showSearchBar;
                mStore.setShowSearchBar(next);
                mSearchSwitch.setChecked(next, true);
                mPreview.update(mStore);
            }
        });
        content.addView(homeCard, cardLp());

        // 6. Animation speed card
        LinearLayout animCard = makeCard("Animation speed");
        LinearLayout animRow = new LinearLayout(this);
        animRow.setOrientation(LinearLayout.HORIZONTAL);
        mAnimPills = new TextView[ANIMS.length];
        for (int i = 0; i < ANIMS.length; i++) {
            final float sc = ANIMS[i];
            TextView pill = buildPill(ANIM_LABELS[i], i < ANIMS.length - 1 ? 3 : 0, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean ok = mStore.setAnimScale(sc);
                    updateAnimPills();
                    if (!ok) {
                        Toast.makeText(StyleActivity.this,
                                "Saved pref (Global scale requires priv-app)", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            animRow.addView(pill);
            mAnimPills[i] = pill;
        }
        animCard.addView(animRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24));
        content.addView(animCard, cardLp());

        // 7. Reset button (opens M3 confirmation dialog)
        mResetBtn = new TextView(this);
        mResetBtn.setText("Reset to Mini Pixel defaults");
        mResetBtn.setTypeface(mBold);
        mResetBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        mResetBtn.setGravity(Gravity.CENTER);
        mResetBtn.setPadding(8, 0, 8, 0);
        LinearLayout.LayoutParams rstLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 28);
        rstLp.topMargin = 2;
        M3Dialog.attachPressScale(mResetBtn);
        mResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmReset(); }
        });
        content.addView(mResetBtn, rstLp);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        refreshUi(false);
        registerReceiverSafe();
    }

    @Override
    protected void onResume() {
        super.onResume();
        mStore.reload(null);
        refreshUi(false);
    }

    @Override
    protected void onDestroy() {
        if (mAccentAnim != null) mAccentAnim.cancel();
        if (mRegistered) {
            try { unregisterReceiver(mThemeReceiver); } catch (IllegalArgumentException ignored) {}
            mRegistered = false;
        }
        super.onDestroy();
    }

    private void registerReceiverSafe() {
        if (!mRegistered) {
            registerReceiver(mThemeReceiver, new IntentFilter(StyleStore.ACTION_THEME_CHANGED));
            mRegistered = true;
        }
    }

    private LinearLayout makeCard(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(8, 6, 8, 7);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(StyleStore.SURFACE_CARD);
        bg.setCornerRadius(12f);
        bg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
        card.setBackground(bg);

        TextView lbl = new TextView(this);
        lbl.setText(title);
        lbl.setTypeface(mBold);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        lbl.setTextColor(StyleStore.INK_SECONDARY);
        lbl.setPadding(2, 0, 0, 5);
        card.addView(lbl);
        return card;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 6;
        return lp;
    }

    private M3Switch makeToggleRow(LinearLayout parent, String label, boolean initial, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(2, 3, 0, 3);
        StateListDrawable sld = new StateListDrawable();
        GradientDrawable p = new GradientDrawable(); p.setColor(0x22FFFFFF); p.setCornerRadius(8f);
        GradientDrawable n = new GradientDrawable(); n.setColor(0x00000000); n.setCornerRadius(8f);
        sld.addState(new int[] { android.R.attr.state_pressed }, p);
        sld.addState(new int[] {}, n);
        row.setBackground(sld);
        M3Dialog.attachPressScale(row);
        row.setOnClickListener(click);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(mNormal);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.9f);
        tv.setTextColor(StyleStore.INK_PRIMARY);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        M3Switch sw = new M3Switch(this, initial, mStore.accentColor, mStore.accentOnColor);
        row.addView(sw, new LinearLayout.LayoutParams(38, 22));

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 26);
        rLp.topMargin = 1;
        parent.addView(row, rLp);
        return sw;
    }

    private TextView buildPill(String text, int rightGap, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        M3Dialog.attachPressScale(tv);
        tv.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = rightGap;
        tv.setLayoutParams(lp);
        return tv;
    }

    private void refreshUi(boolean animate) {
        mPreview.update(mStore);

        if (animate && mDisplayAccent != mStore.accentColor) {
            if (mAccentAnim != null) mAccentAnim.cancel();
            mAccentAnim = ValueAnimator.ofObject(new ArgbEvaluator(), mDisplayAccent, mStore.accentColor);
            mAccentAnim.setDuration(260L);
            mAccentAnim.setInterpolator(new DecelerateInterpolator(1.6f));
            mAccentAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    mDisplayAccent = (Integer) va.getAnimatedValue();
                    applyAccentColors();
                }
            });
            mAccentAnim.start();
        } else {
            mDisplayAccent = mStore.accentColor;
            applyAccentColors();
        }

        // Hex input styling
        GradientDrawable hexBg = new GradientDrawable();
        hexBg.setColor(StyleStore.SURFACE_PILL);
        hexBg.setCornerRadius(12f);
        hexBg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
        mHexInput.setBackground(hexBg);
        mHexInput.setHint(mStore.accentHex);
        if (!mHexInput.hasFocus()) {
            mHexInput.setText(mStore.accentHex);
        }

        // Update swatches in place
        for (int i = 0; i < StyleStore.PRESETS.length; i++) {
            boolean active = StyleStore.PRESETS[i].primaryHex.equalsIgnoreCase(mStore.accentHex);
            mSwatches[i].setActive(active, animate);
        }

        mThemedSwitch.setChecked(mStore.themedIcons, animate);
        mBlurSwitch.setChecked(mStore.drawerBlur, animate);
        mSearchSwitch.setChecked(mStore.showSearchBar, animate);
        updateShapePills();
        updateTintPills();
        updateAnimPills();
    }

    private void applyAccentColors() {
        GradientDrawable applyBg = new GradientDrawable();
        applyBg.setColor(mDisplayAccent);
        applyBg.setCornerRadius(12f);
        mHexApplyBtn.setBackground(applyBg);
        mHexApplyBtn.setTextColor(mStore.accentOnColor);

        GradientDrawable wpBg = new GradientDrawable();
        wpBg.setColor(mixColor(StyleStore.SURFACE_PILL, mDisplayAccent, 0.24f));
        wpBg.setCornerRadius(14f);
        wpBg.setStroke(1, mixColor(StyleStore.OUTLINE_DIVIDER, mDisplayAccent, 0.45f));
        mWallpaperBtn.setBackground(wpBg);
        mWallpaperBtn.setTextColor(StyleStore.INK_PRIMARY);

        GradientDrawable rstBg = new GradientDrawable();
        rstBg.setColor(StyleStore.SURFACE_CARD);
        rstBg.setCornerRadius(14f);
        rstBg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
        mResetBtn.setBackground(rstBg);
        mResetBtn.setTextColor(mDisplayAccent);

        mThemedSwitch.setColors(mDisplayAccent, mStore.accentOnColor);
        mBlurSwitch.setColors(mDisplayAccent, mStore.accentOnColor);
        mSearchSwitch.setColors(mDisplayAccent, mStore.accentOnColor);
        updateShapePills();
        updateTintPills();
        updateAnimPills();
    }

    private void updateShapePills() {
        for (int i = 0; i < SHAPES.length; i++) {
            stylePill(mShapePills[i], SHAPES[i][0].equals(mStore.iconShape));
        }
    }

    private void updateTintPills() {
        for (int i = 0; i < TINTS.length; i++) {
            stylePill(mTintPills[i], mStore.blurTint == TINTS[i]);
        }
    }

    private void updateAnimPills() {
        for (int i = 0; i < ANIMS.length; i++) {
            stylePill(mAnimPills[i], Math.abs(mStore.animScale - ANIMS[i]) < 0.05f);
        }
    }

    private void stylePill(TextView tv, boolean active) {
        tv.setTypeface(active ? mBold : mNormal);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12f);
        if (active) {
            bg.setColor(mDisplayAccent);
            tv.setTextColor(mStore.accentOnColor);
        } else {
            bg.setColor(StyleStore.SURFACE_PILL);
            bg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
            tv.setTextColor(StyleStore.INK_SECONDARY);
        }
        tv.setBackground(bg);
    }

    private void openWallpaperPicker() {
        try {
            Intent direct = new Intent("com.tassve.launcher.ACTION_WALLPAPER_PICKER");
            direct.setClassName("com.tassve.launcher", "com.tassve.launcher.WallpaperPickerActivity");
            startActivity(direct);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent pick = new Intent(Intent.ACTION_SET_WALLPAPER);
            startActivity(pick);
        } catch (Exception e) {
            Toast.makeText(this, "No wallpaper picker installed", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmReset() {
        M3Dialog.showConfirm(this, "Reset style defaults?",
                "Restore Pixel Lavender accent, icon shape, blur, and animation speed.",
                "Reset", mStore.accentColor, mStore.accentOnColor, new M3Dialog.OnConfirm() {
                    @Override public void onConfirm() {
                        mHexInput.clearFocus();
                        boolean ok = mStore.resetDefaults();
                        mHexInput.setText(StyleStore.DEFAULT_ACCENT);
                        refreshUi(true);
                        Toast.makeText(StyleActivity.this,
                                ok ? "Reset to Mini Pixel defaults" : "Reset defaults (anim pref only)",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && mHexInput != null) {
                imm.hideSoftInputFromWindow(mHexInput.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {}
    }

    private static int mixColor(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static final class SwatchView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mColor;
        private final int mOnColor;
        private float mSel; // 0..1
        private boolean mActive;
        private ValueAnimator mAnim;

        SwatchView(Context context, int color, int onColor) {
            super(context);
            mColor = color;
            mOnColor = onColor;
        }

        void setActive(boolean active, boolean animate) {
            if (mActive == active && !animate) return;
            mActive = active;
            float target = active ? 1f : 0f;
            if (mAnim != null) mAnim.cancel();
            if (!animate || getWidth() == 0) {
                mSel = target;
                invalidate();
                return;
            }
            mAnim = ValueAnimator.ofFloat(mSel, target);
            mAnim.setDuration(200L);
            mAnim.setInterpolator(new DecelerateInterpolator(1.7f));
            mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    mSel = (Float) va.getAnimatedValue();
                    invalidate();
                }
            });
            mAnim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 2.5f;
            if (mSel > 0.02f) {
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(1.6f);
                mPaint.setColor((Math.round(255f * mSel) << 24) | 0x00F4EFF4);
                canvas.drawCircle(cx, cy, r + 1.2f * mSel, mPaint);
            }
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mColor);
            canvas.drawCircle(cx, cy, r - 1.2f * mSel, mPaint);
            if (mSel > 0.25f) {
                float gt = Math.min(1f, (mSel - 0.25f) / 0.75f);
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(1.7f);
                mPaint.setStrokeCap(Paint.Cap.ROUND);
                mPaint.setStrokeJoin(Paint.Join.ROUND);
                mPaint.setColor((Math.round(255f * gt) << 24) | (mOnColor & 0x00FFFFFF));
                float s = 0.6f + 0.4f * gt;
                canvas.drawLine(cx - 3.6f * s, cy + 0.1f * s, cx - 1.0f * s, cy + 2.8f * s, mPaint);
                canvas.drawLine(cx - 1.0f * s, cy + 2.8f * s, cx + 4.0f * s, cy - 2.5f * s, mPaint);
            }
        }
    }
}
