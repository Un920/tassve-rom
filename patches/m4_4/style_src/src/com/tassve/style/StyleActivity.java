package com.tassve.style;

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
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Ultra-lean zero-dependency Mini Pixel "Wallpaper & style" customization hub
 * (com.tassve.style). Writes Settings.System / Settings.Global keys and fires
 * com.tassve.ACTION_THEME_CHANGED so SystemUI, TassVELauncher, and itself
 * update live with zero reboot.
 */
public final class StyleActivity extends Activity {
    private StyleStore mStore;
    private Typeface mBold;
    private Typeface mNormal;

    private LinearLayout mRootBg;
    private TextView mHeaderTitle;
    private StylePreviewView mPreview;
    private LinearLayout mSwatchRow;
    private EditText mHexInput;
    private TextView mHexApplyBtn;

    private LinearLayout mShapeRow;
    private TextView mThemedToggle;

    private LinearLayout mClockRow;
    private LinearLayout mTintRow;
    private TextView mBlurToggle;
    private TextView mSearchToggle;
    private TextView mWallpaperBtn;

    private LinearLayout mAnimRow;
    private TextView mResetBtn;

    private boolean mRegistered = false;
    private final BroadcastReceiver mThemeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mStore.reload(intent);
            refreshUi();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mStore = new StyleStore(this);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNormal = Typeface.create("sans-serif", Typeface.NORMAL);

        mRootBg = new LinearLayout(this);
        mRootBg.setOrientation(LinearLayout.VERTICAL);
        mRootBg.setBackgroundColor(StyleStore.SURFACE_WINDOW);
        mRootBg.setFocusable(true);
        mRootBg.setFocusableInTouchMode(true);
        mRootBg.requestFocus();

        // Compact flat header bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(10, 6, 10, 5);
        topBar.setBackgroundColor(StyleStore.SURFACE_WINDOW);

        TextView backBtn = new TextView(this);
        backBtn.setText("‹");
        backBtn.setTypeface(mBold);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        backBtn.setTextColor(StyleStore.INK_PRIMARY);
        backBtn.setPadding(2, 0, 10, 1);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(backBtn);

        mHeaderTitle = new TextView(this);
        mHeaderTitle.setText("Wallpaper & style");
        mHeaderTitle.setTypeface(mBold);
        mHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        mHeaderTitle.setTextColor(StyleStore.INK_PRIMARY);
        topBar.addView(mHeaderTitle);
        mRootBg.addView(topBar, new LinearLayout.LayoutParams(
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

        // 2. Accent Color Picker card
        LinearLayout accentCard = makeCard("Accent color");
        mSwatchRow = new LinearLayout(this);
        mSwatchRow.setOrientation(LinearLayout.HORIZONTAL);
        mSwatchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 28);
        srLp.bottomMargin = 6;
        accentCard.addView(mSwatchRow, srLp);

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
        mHexApplyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String parsed = StyleStore.parseUserHex(mHexInput.getText().toString());
                if (parsed == null) {
                    Toast.makeText(StyleActivity.this, "Enter 6-digit hex (e.g. #8AB4F8)", Toast.LENGTH_SHORT).show();
                    return;
                }
                hideKeyboard();
                mStore.setAccent(parsed, null);
                refreshUi();
                Toast.makeText(StyleActivity.this, "Applied " + parsed, Toast.LENGTH_SHORT).show();
            }
        });
        hexRow.addView(mHexApplyBtn, haLp);
        accentCard.addView(hexRow);
        content.addView(accentCard, cardLp());

        // 3. Icon Style card
        LinearLayout iconCard = makeCard("Icon style");
        mShapeRow = new LinearLayout(this);
        mShapeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24);
        shLp.bottomMargin = 6;
        iconCard.addView(mShapeRow, shLp);

        mThemedToggle = makeToggleRow(iconCard, "Themed monochrome icons", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mStore.setThemedIcons(!mStore.themedIcons);
                refreshUi();
            }
        });
        content.addView(iconCard, cardLp());

        // 4. Home & Drawer card
        LinearLayout homeCard = makeCard("Home & drawer");
        mClockRow = new LinearLayout(this);
        mClockRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24);
        clLp.bottomMargin = 6;
        homeCard.addView(mClockRow, clLp);

        mBlurToggle = makeToggleRow(homeCard, "Frosted drawer blur", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mStore.setDrawerBlur(!mStore.drawerBlur);
                refreshUi();
            }
        });
        TextView tintLbl = new TextView(this);
        tintLbl.setText("Dock & drawer tint");
        tintLbl.setTypeface(mNormal);
        tintLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        tintLbl.setTextColor(StyleStore.INK_SECONDARY);
        tintLbl.setPadding(2, 2, 0, 2);
        homeCard.addView(tintLbl);
        mTintRow = new LinearLayout(this);
        mTintRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 22);
        tLp.bottomMargin = 5;
        homeCard.addView(mTintRow, tLp);
        mSearchToggle = makeToggleRow(homeCard, "Home search bar", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mStore.setShowSearchBar(!mStore.showSearchBar);
                refreshUi();
            }
        });

        mWallpaperBtn = new TextView(this);
        mWallpaperBtn.setText("Change wallpaper");
        mWallpaperBtn.setTypeface(mBold);
        mWallpaperBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        mWallpaperBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24);
        wpLp.topMargin = 4;
        mWallpaperBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openWallpaperPicker();
            }
        });
        homeCard.addView(mWallpaperBtn, wpLp);
        content.addView(homeCard, cardLp());

        // 5. Motion & Animation Speed card
        LinearLayout animCard = makeCard("Animation speed");
        mAnimRow = new LinearLayout(this);
        mAnimRow.setOrientation(LinearLayout.HORIZONTAL);
        animCard.addView(mAnimRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 24));
        content.addView(animCard, cardLp());

        // 6. Reset to Mini Pixel Defaults button
        mResetBtn = new TextView(this);
        mResetBtn.setText("Reset to Mini Pixel defaults");
        mResetBtn.setTypeface(mBold);
        mResetBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        mResetBtn.setGravity(Gravity.CENTER);
        mResetBtn.setPadding(8, 0, 8, 0);
        LinearLayout.LayoutParams rstLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 28);
        rstLp.topMargin = 2;
        mResetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmReset();
            }
        });
        content.addView(mResetBtn, rstLp);

        scroll.addView(content);
        mRootBg.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(mRootBg);
        refreshUi();
        registerReceiverSafe();
    }

    @Override
    protected void onResume() {
        super.onResume();
        mStore.reload(null);
        refreshUi();
    }

    @Override
    protected void onDestroy() {
        if (mRegistered) {
            try {
                unregisterReceiver(mThemeReceiver);
            } catch (IllegalArgumentException ignored) {
            }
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
        bg.setCornerRadius(10f);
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

    private TextView makeToggleRow(LinearLayout parent, String label, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(2, 2, 0, 2);
        row.setOnClickListener(click);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(mNormal);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        tv.setTextColor(StyleStore.INK_PRIMARY);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView pill = new TextView(this);
        pill.setTypeface(mBold);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(7, 2, 7, 2);
        row.addView(pill, new LinearLayout.LayoutParams(34, 18));

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 22);
        rLp.topMargin = 1;
        parent.addView(row, rLp);
        return pill;
    }

    private void refreshUi() {
        mPreview.update(mStore);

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

        GradientDrawable applyBg = new GradientDrawable();
        applyBg.setColor(mStore.accentColor);
        applyBg.setCornerRadius(12f);
        mHexApplyBtn.setBackground(applyBg);
        mHexApplyBtn.setTextColor(mStore.accentOnColor);

        // Swatches
        mSwatchRow.removeAllViews();
        for (int i = 0; i < StyleStore.PRESETS.length; i++) {
            final StyleStore.Preset p = StyleStore.PRESETS[i];
            boolean active = p.primaryHex.equalsIgnoreCase(mStore.accentHex);
            SwatchView sv = new SwatchView(this, p.primary, p.on, active);
            sv.setContentDescription(p.label);
            sv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mHexInput.clearFocus();
                    mStore.setAccent(p.primaryHex, p.onHex);
                    mHexInput.setText(p.primaryHex);
                    refreshUi();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 26, 1f);
            lp.leftMargin = 1;
            lp.rightMargin = 1;
            mSwatchRow.addView(sv, lp);
        }

        // Icon shape pills
        mShapeRow.removeAllViews();
        String[][] shapes = new String[][] {
                { "circle", "Circle" },
                { "squircle", "Squircle" },
                { "rounded_square", "Round" },
                { "square", "Square" }
        };
        for (int i = 0; i < shapes.length; i++) {
            final String id = shapes[i][0];
            String lbl = shapes[i][1];
            mShapeRow.addView(makeChoicePill(lbl, id.equals(mStore.iconShape), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mStore.setIconShape(id);
                    refreshUi();
                }
            }, i < shapes.length - 1 ? 3 : 0));
        }

        styleTogglePill(mThemedToggle, mStore.themedIcons);

        // Clock style pills
        mClockRow.removeAllViews();
        String[][] clocks = new String[][] {
                { "stacked", "Stacked" },
                { "scalloped_analog", "Analog" },
                { "minimal", "Minimal" }
        };
        for (int i = 0; i < clocks.length; i++) {
            final String id = clocks[i][0];
            String lbl = clocks[i][1];
            mClockRow.addView(makeChoicePill(lbl, id.equals(mStore.clockWidgetStyle), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mStore.setClockStyle(id);
                    refreshUi();
                }
            }, i < clocks.length - 1 ? 4 : 0));
        }

        styleTogglePill(mBlurToggle, mStore.drawerBlur);
        mTintRow.removeAllViews();
        int[] tints = new int[] { 0, 20, 40, 60 };
        String[] tintLabels = new String[] { "0%", "20%", "40%", "60%" };
        for (int i = 0; i < tints.length; i++) {
            final int tv = tints[i];
            mTintRow.addView(makeChoicePill(tintLabels[i], mStore.blurTint == tv, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mStore.setBlurTint(tv);
                    refreshUi();
                }
            }, i < tints.length - 1 ? 4 : 0));
        }
        styleTogglePill(mSearchToggle, mStore.showSearchBar);

        GradientDrawable wpBg = new GradientDrawable();
        wpBg.setColor(mStore.tonalMix(StyleStore.SURFACE_PILL, 0.22f));
        wpBg.setCornerRadius(12f);
        wpBg.setStroke(1, mStore.tonalMix(StyleStore.OUTLINE_DIVIDER, 0.45f));
        mWallpaperBtn.setBackground(wpBg);
        mWallpaperBtn.setTextColor(StyleStore.INK_PRIMARY);

        // Animation speed pills
        mAnimRow.removeAllViews();
        float[] vals = new float[] { 0.0f, 0.25f, 0.5f, 1.0f };
        String[] labels = new String[] { "Off", "0.25x", "0.5x", "1.0x" };
        for (int i = 0; i < vals.length; i++) {
            final float sc = vals[i];
            boolean sel = Math.abs(mStore.animScale - sc) < 0.05f;
            mAnimRow.addView(makeChoicePill(labels[i], sel, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean ok = mStore.setAnimScale(sc);
                    refreshUi();
                    if (!ok) {
                        Toast.makeText(StyleActivity.this,
                                "Saved pref (Global scale requires priv-app)", Toast.LENGTH_SHORT).show();
                    }
                }
            }, i < vals.length - 1 ? 3 : 0));
        }

        GradientDrawable rstBg = new GradientDrawable();
        rstBg.setColor(StyleStore.SURFACE_CARD);
        rstBg.setCornerRadius(14f);
        rstBg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
        mResetBtn.setBackground(rstBg);
        mResetBtn.setTextColor(mStore.accentColor);
    }

    private TextView makeChoicePill(String text, boolean active, View.OnClickListener click, int rightGap) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(active ? mBold : mNormal);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12f);
        if (active) {
            bg.setColor(mStore.accentColor);
            tv.setTextColor(mStore.accentOnColor);
        } else {
            bg.setColor(StyleStore.SURFACE_PILL);
            bg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
            tv.setTextColor(StyleStore.INK_SECONDARY);
        }
        tv.setBackground(bg);
        tv.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = rightGap;
        tv.setLayoutParams(lp);
        return tv;
    }

    private void styleTogglePill(TextView pill, boolean on) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(9f);
        if (on) {
            bg.setColor(mStore.accentColor);
            pill.setText("ON");
            pill.setTextColor(mStore.accentOnColor);
        } else {
            bg.setColor(StyleStore.SURFACE_PILL);
            bg.setStroke(1, StyleStore.OUTLINE_DIVIDER);
            pill.setText("OFF");
            pill.setTextColor(StyleStore.INK_SECONDARY);
        }
        pill.setBackground(bg);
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
        mHexInput.clearFocus();
        boolean ok = mStore.resetDefaults();
        mHexInput.setText(StyleStore.DEFAULT_ACCENT);
        refreshUi();
        Toast.makeText(this,
                ok ? "Reset to Mini Pixel defaults" : "Reset defaults (anim pref only)",
                Toast.LENGTH_SHORT).show();
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && mHexInput != null) {
                imm.hideSoftInputFromWindow(mHexInput.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {
        }
    }

    private static final class SwatchView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mColor;
        private final int mOnColor;
        private final boolean mActive;

        SwatchView(Context context, int color, int onColor, boolean active) {
            super(context);
            mColor = color;
            mOnColor = onColor;
            mActive = active;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 2.5f;
            if (mActive) {
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(1.6f);
                mPaint.setColor(0xFFF4EFF4);
                canvas.drawCircle(cx, cy, r + 1.2f, mPaint);
            }
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(mColor);
            canvas.drawCircle(cx, cy, mActive ? r - 1.2f : r, mPaint);
            if (mActive) {
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(1.7f);
                mPaint.setStrokeCap(Paint.Cap.ROUND);
                mPaint.setStrokeJoin(Paint.Join.ROUND);
                mPaint.setColor(mOnColor);
                canvas.drawLine(cx - 3.6f, cy + 0.1f, cx - 1.0f, cy + 2.8f, mPaint);
                canvas.drawLine(cx - 1.0f, cy + 2.8f, cx + 4.0f, cy - 2.5f, mPaint);
            }
        }
    }
}
