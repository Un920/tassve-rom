package com.tassve.style;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Mini Pixel "Wallpaper & style" hub (com.tassve.style).
 * Clean Pixel Settings dialog rows using the rebuilt M3 system AlertDialog,
 * M3 animated switches, in-place updates (zero scroll reset), and live
 * IWindowManager.setAnimationScales(float[]) support.
 */
public final class StyleActivity extends Activity {
    private static final String[] SHAPE_IDS = new String[] { "circle", "squircle", "rounded_square", "square" };
    private static final String[] SHAPE_LABELS = new String[] { "Circle", "Squircle", "Rounded square", "Square" };
    private static final int[] TINTS = new int[] { 0, 20, 40, 60 };
    private static final String[] TINT_LABELS = new String[] { "0% (Pure blur)", "20% subtle", "40% balanced", "60% dark" };
    private static final float[] ANIMS = new float[] { 0.0f, 0.5f, 1.0f, 2.0f };
    private static final String[] ANIM_LABELS = new String[] { "Off (0x)", "Snappy (0.5x)", "Normal (1.0x)", "Slow (2.0x)" };

    private StyleStore mStore;
    private Typeface mBold;
    private Typeface mNormal;

    private StylePreviewView mPreview;
    private TextView mWallpaperBtn;
    private SwatchView[] mSwatches;
    private EditText mHexInput;
    private TextView mHexApplyBtn;

    private TextView mShapeSub;
    private M3Switch mThemedSwitch;

    private M3Switch mBlurSwitch;
    private TextView mTintSub;
    private M3Switch mSearchSwitch;
    private M3Switch mLockTintSwitch;

    private TextView mAnimSub;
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

        // 4. Icon Style card (clean Pixel dialog row — no cramped 4-pill row!)
        LinearLayout iconCard = makeCard("Icons");
        mShapeSub = makeDialogRow(iconCard, "Icon shape", new View.OnClickListener() {
            @Override public void onClick(View v) { showIconShapeDialog(); }
        });
        addThinDivider(iconCard);
        mThemedSwitch = makeToggleRow(iconCard, "Themed monochrome icons", mStore.themedIcons, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !mStore.themedIcons;
                mStore.setThemedIcons(next);
                mThemedSwitch.setChecked(next, true);
                mPreview.update(mStore);
            }
        });
        content.addView(iconCard, cardLp());

        // 5. Home & Drawer card (clean Pixel dialog row for Dock & drawer tint)
        LinearLayout homeCard = makeCard("Home & drawer");
        mBlurSwitch = makeToggleRow(homeCard, "Frosted drawer blur", mStore.drawerBlur, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !mStore.drawerBlur;
                mStore.setDrawerBlur(next);
                mBlurSwitch.setChecked(next, true);
            }
        });
        addThinDivider(homeCard);
        mTintSub = makeDialogRow(homeCard, "Dock & drawer tint", new View.OnClickListener() {
            @Override public void onClick(View v) { showTintDialog(); }
        });
        addThinDivider(homeCard);
        mSearchSwitch = makeToggleRow(homeCard, "Home search bar", mStore.showSearchBar, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !mStore.showSearchBar;
                mStore.setShowSearchBar(next);
                mSearchSwitch.setChecked(next, true);
                mPreview.update(mStore);
            }
        });
        addThinDivider(homeCard);
        mLockTintSwitch = makeToggleRow(homeCard, "Lockscreen dark tint", mStore.lockTint > 0, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !(mStore.lockTint > 0);
                mStore.setLockTint(next ? 44 : 0);
                mLockTintSwitch.setChecked(next, true);
            }
        });
        content.addView(homeCard, cardLp());

        // 6. Motion card (clean Pixel dialog row for Animation speed: 0x, 0.5x, 1.0x, 2.0x)
        LinearLayout animCard = makeCard("Motion");
        mAnimSub = makeDialogRow(animCard, "Animation speed", new View.OnClickListener() {
            @Override public void onClick(View v) { showAnimDialog(); }
        });
        content.addView(animCard, cardLp());

        // 7. Reset button (opens rebuilt system M3 AlertDialog)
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
        card.setPadding(8, 6, 8, 6);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(StyleStore.SURFACE_CARD);
        bg.setCornerRadius(14f);
        bg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
        card.setBackground(bg);

        TextView lbl = new TextView(this);
        lbl.setText(title);
        lbl.setTypeface(mBold);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        lbl.setTextColor(StyleStore.INK_SECONDARY);
        lbl.setPadding(2, 0, 0, 4);
        card.addView(lbl);
        return card;
    }

    private void addThinDivider(LinearLayout card) {
        View d = new View(this);
        d.setBackgroundColor(0xFF282632);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(2, 2, 2, 2);
        card.addView(d, lp);
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 6;
        return lp;
    }

    private TextView makeDialogRow(LinearLayout parent, String title, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(2, 5, 2, 5);
        row.setBackground(rowRipple());
        M3Dialog.attachPressScale(row);
        row.setOnClickListener(click);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTypeface(mBold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
        t1.setTextColor(StyleStore.INK_PRIMARY);
        row.addView(t1);

        TextView t2 = new TextView(this);
        t2.setTypeface(mNormal);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        t2.setTextColor(StyleStore.INK_SECONDARY);
        row.addView(t2);

        parent.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return t2;
    }

    private M3Switch makeToggleRow(LinearLayout parent, String label, boolean initial, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(2, 4, 0, 4);
        row.setBackground(rowRipple());
        M3Dialog.attachPressScale(row);
        row.setOnClickListener(click);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(mNormal);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.1f);
        tv.setTextColor(StyleStore.INK_PRIMARY);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        M3Switch sw = new M3Switch(this, initial, mStore.accentColor, mStore.accentOnColor);
        row.addView(sw, new LinearLayout.LayoutParams(38, 22));

        parent.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 28));
        return sw;
    }

    private StateListDrawable rowRipple() {
        StateListDrawable sld = new StateListDrawable();
        GradientDrawable p = new GradientDrawable(); p.setColor(0x22FFFFFF); p.setCornerRadius(8f);
        GradientDrawable n = new GradientDrawable(); n.setColor(0x00000000); n.setCornerRadius(8f);
        sld.addState(new int[] { android.R.attr.state_pressed }, p);
        sld.addState(new int[] {}, n);
        return sld;
    }

    private void showIconShapeDialog() {
        int sel = 1;
        for (int i = 0; i < SHAPE_IDS.length; i++) if (SHAPE_IDS[i].equals(mStore.iconShape)) sel = i;
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Icon shape")
                .setSingleChoiceItems(SHAPE_LABELS, sel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        mStore.setIconShape(SHAPE_IDS[which]);
                        updateSubtitles();
                        mPreview.update(mStore);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        showStyledAlert(d);
    }

    private void showTintDialog() {
        int sel = 0;
        for (int i = 0; i < TINTS.length; i++) if (TINTS[i] == mStore.blurTint) sel = i;
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Dock & drawer tint")
                .setSingleChoiceItems(TINT_LABELS, sel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        mStore.setBlurTint(TINTS[which]);
                        updateSubtitles();
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        showStyledAlert(d);
    }

    private void showAnimDialog() {
        int sel = 1;
        for (int i = 0; i < ANIMS.length; i++) if (Math.abs(mStore.animScale - ANIMS[i]) < 0.05f) sel = i;
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Animation speed")
                .setSingleChoiceItems(ANIM_LABELS, sel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        boolean ok = mStore.setAnimScale(ANIMS[which]);
                        updateSubtitles();
                        dialog.dismiss();
                        if (!ok) {
                            Toast.makeText(StyleActivity.this,
                                    "Saved pref (SET_ANIMATION_SCALE required for live WMS)", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        showStyledAlert(d);
    }

    private void confirmReset() {
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Reset style defaults?")
                .setMessage("Restore Pixel Lavender accent, icon shape, blur, and animation speed.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        mHexInput.clearFocus();
                        boolean ok = mStore.resetDefaults();
                        mHexInput.setText(StyleStore.DEFAULT_ACCENT);
                        refreshUi(true);
                        Toast.makeText(StyleActivity.this,
                                ok ? "Reset to Mini Pixel defaults" : "Reset defaults (anim pref only)",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .create();
        showStyledAlert(d);
    }

    private void showStyledAlert(AlertDialog d) {
        d.show();
        int[] ids = new int[] { DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL };
        for (int id : ids) {
            Button b = d.getButton(id);
            if (b != null) {
                b.setTextColor(mStore.accentColor);
                b.setAllCaps(false);
                b.setTypeface(mBold);
            }
        }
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

        GradientDrawable hexBg = new GradientDrawable();
        hexBg.setColor(StyleStore.SURFACE_PILL);
        hexBg.setCornerRadius(12f);
        hexBg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
        mHexInput.setBackground(hexBg);
        mHexInput.setHint(mStore.accentHex);
        if (!mHexInput.hasFocus()) {
            mHexInput.setText(mStore.accentHex);
        }

        for (int i = 0; i < StyleStore.PRESETS.length; i++) {
            boolean active = StyleStore.PRESETS[i].primaryHex.equalsIgnoreCase(mStore.accentHex);
            mSwatches[i].setActive(active, animate);
        }

        mThemedSwitch.setChecked(mStore.themedIcons, animate);
        mBlurSwitch.setChecked(mStore.drawerBlur, animate);
        mSearchSwitch.setChecked(mStore.showSearchBar, animate);
        mLockTintSwitch.setChecked(mStore.lockTint > 0, animate);
        updateSubtitles();
    }

    private void updateSubtitles() {
        String shapeLbl = "Squircle";
        for (int i = 0; i < SHAPE_IDS.length; i++) if (SHAPE_IDS[i].equals(mStore.iconShape)) shapeLbl = SHAPE_LABELS[i];
        mShapeSub.setText(shapeLbl);

        String tintLbl = mStore.blurTint + "%";
        for (int i = 0; i < TINTS.length; i++) if (TINTS[i] == mStore.blurTint) tintLbl = TINT_LABELS[i];
        mTintSub.setText(tintLbl);

        String animLbl = mStore.animScale + "x";
        for (int i = 0; i < ANIMS.length; i++) if (Math.abs(mStore.animScale - ANIMS[i]) < 0.05f) animLbl = ANIM_LABELS[i];
        mAnimSub.setText(animLbl);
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
        mLockTintSwitch.setColors(mDisplayAccent, mStore.accentOnColor);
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
            startActivity(new Intent(Intent.ACTION_SET_WALLPAPER));
        } catch (Exception e) {
            Toast.makeText(this, "No wallpaper picker installed", Toast.LENGTH_SHORT).show();
        }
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
        private float mSel;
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
