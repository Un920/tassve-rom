package com.tassve.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Material 3 Wallpaper Picker overlay (zero AlertDialog, API 19):
 *  - Segmented Home | Lock live preview toggle
 *  - Live preview card (240x320 portrait ratio) showing Home or Lock screen chrome
 *  - Horizontal strip of 5 built-in Material You dark wallpapers
 *  - "Choose photo" pill wired to Gallery & TassVE Files
 *  - "Apply" opens Pixel M3 "Set wallpaper" bottom sheet: Home / Lock / Both
 */
final class WallpaperPickerOverlay extends FrameLayout {
    interface OnTargetSelected {
        void onTarget(int target);
    }

    interface Callbacks {
        void onApplyBundled(String drawableName, int target);
        void onChooseFromGallery();
        void onChooseFromFiles();
        void onDismiss();
    }

    static final String[] WP_NAMES = {
            "wp_pixel_lavender",
            "wp_pixel_blue",
            "wp_midnight_slate",
            "wp_aurora_mint",
            "wp_obsidian_rose"
    };
    static final String[] WP_LABELS = {
            "Lavender",
            "Pixel Blue",
            "Slate",
            "Aurora",
            "Obsidian"
    };

    private final Callbacks mCallbacks;
    private ThemeManager mTheme;
    private String mSelectedName = WP_NAMES[0];
    private Bitmap mCustomBmp = null;
    private boolean mPreviewLock = false;

    private final TextView mTabHome;
    private final TextView mTabLock;
    private final PreviewView mPreview;
    private final LinearLayout mStrip;
    private final TextView mApplyBtn;
    private final TextView mFilesBtn;
    private final Typeface mMed = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface mReg = Typeface.create("sans-serif", Typeface.NORMAL);

    WallpaperPickerOverlay(Context context, ThemeManager theme, Callbacks callbacks) {
        super(context);
        mTheme = theme;
        mCallbacks = callbacks;
        setVisibility(GONE);
        setBackgroundColor(0xFF121116);
        setClickable(true);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(12, 24, 12, 10);

        // Header bar
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText("Wallpapers");
        title.setTypeface(mMed);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14.5f);
        title.setTextColor(ThemeManager.INK_PRIMARY);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = new TextView(context);
        closeBtn.setText("Close");
        closeBtn.setTypeface(mMed);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        closeBtn.setTextColor(ThemeManager.INK_SECONDARY);
        closeBtn.setPadding(10, 4, 10, 4);
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(0xFF25222F);
        cBg.setCornerRadius(14f);
        closeBtn.setBackground(cBg);
        closeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                clearCustomPreviewBitmap();
                close();
                if (mCallbacks != null) mCallbacks.onDismiss();
            }
        });
        header.addView(closeBtn);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = 6;
        root.addView(header, hLp);

        // Segmented Home | Lock preview toggle pill
        LinearLayout tabs = new LinearLayout(context);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(2, 2, 2, 2);
        GradientDrawable tabWrapBg = new GradientDrawable();
        tabWrapBg.setColor(0xFF1E1C26);
        tabWrapBg.setCornerRadius(13f);
        tabWrapBg.setStroke(1, 0xFF333040);
        tabs.setBackground(tabWrapBg);

        mTabHome = makeTab("Home screen");
        mTabLock = makeTab("Lock screen");
        mTabHome.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                mPreviewLock = false;
                updateTabUi();
                mPreview.invalidate();
            }
        });
        mTabLock.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                mPreviewLock = true;
                updateTabUi();
                mPreview.invalidate();
            }
        });
        tabs.addView(mTabHome, new LinearLayout.LayoutParams(0, 22, 1f));
        tabs.addView(mTabLock, new LinearLayout.LayoutParams(0, 22, 1f));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(164, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.gravity = Gravity.CENTER_HORIZONTAL;
        tLp.bottomMargin = 6;
        root.addView(tabs, tLp);

        // Live preview card
        mPreview = new PreviewView(context);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(114, 0, 1f);
        pLp.gravity = Gravity.CENTER_HORIZONTAL;
        pLp.bottomMargin = 7;
        root.addView(mPreview, pLp);

        // Horizontal wallpaper thumbnail strip
        HorizontalScrollView hsv = new HorizontalScrollView(context);
        hsv.setHorizontalScrollBarEnabled(false);
        mStrip = new LinearLayout(context);
        mStrip.setOrientation(LinearLayout.HORIZONTAL);
        mStrip.setGravity(Gravity.CENTER_VERTICAL);
        hsv.addView(mStrip);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 66);
        sLp.bottomMargin = 7;
        root.addView(hsv, sLp);

        // Action pills row
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        mFilesBtn = new TextView(context);
        mFilesBtn.setText("Choose photo");
        mFilesBtn.setTypeface(mMed);
        mFilesBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        mFilesBtn.setGravity(Gravity.CENTER);
        mFilesBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                M3SheetHelper.Item[] opts = {
                        new M3SheetHelper.Item("Gallery", "Browse pictures & photos", false, "ic_mono_gallery"),
                        new M3SheetHelper.Item("Files", "Pick using lean TassVE Files", false, "ic_mono_files")
                };
                M3SheetHelper.showBottomSheet(WallpaperPickerOverlay.this, "Choose custom photo",
                        opts, mTheme, new M3SheetHelper.OnItemSelected() {
                            @Override
                            public void onSelect(int index) {
                                if (mCallbacks == null) return;
                                if (index == 0) mCallbacks.onChooseFromGallery();
                                else mCallbacks.onChooseFromFiles();
                            }
                        });
            }
        });
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, 30, 1.15f);
        fLp.rightMargin = 6;
        actions.addView(mFilesBtn, fLp);

        mApplyBtn = new TextView(context);
        mApplyBtn.setText("Apply");
        mApplyBtn.setTypeface(mMed);
        mApplyBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.8f);
        mApplyBtn.setGravity(Gravity.CENTER);
        mApplyBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showSetTargetSheet(new OnTargetSelected() {
                    @Override
                    public void onTarget(int target) {
                        if (mCallbacks != null) mCallbacks.onApplyBundled(mSelectedName, target);
                        close();
                    }
                });
            }
        });
        actions.addView(mApplyBtn, new LinearLayout.LayoutParams(0, 30, 0.85f));
        root.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyTheme(theme);
    }

    private TextView makeTab(String label) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTypeface(mMed);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(true);
        return tv;
    }

    private void updateTabUi() {
        GradientDrawable act = new GradientDrawable();
        act.setColor(mTheme.accentColor);
        act.setCornerRadius(11f);
        mTabHome.setBackground(!mPreviewLock ? act : null);
        mTabHome.setTextColor(!mPreviewLock ? mTheme.accentOnColor : ThemeManager.INK_SECONDARY);
        mTabLock.setBackground(mPreviewLock ? act : null);
        mTabLock.setTextColor(mPreviewLock ? mTheme.accentOnColor : ThemeManager.INK_SECONDARY);
    }

    void showSetTargetSheet(final OnTargetSelected cb) {
        M3SheetHelper.Item[] opts = {
                new M3SheetHelper.Item("Home screen", "Keep lock screen wallpaper", false, "ic_wp_home"),
                new M3SheetHelper.Item("Lock screen", "Keep home screen wallpaper", false, "ic_wp_lock"),
                new M3SheetHelper.Item("Home and lock screens", "Apply to both screens", false, "ic_wp_both")
        };
        M3SheetHelper.showBottomSheet(this, "Set wallpaper", opts, mTheme, new M3SheetHelper.OnItemSelected() {
            @Override
            public void onSelect(int index) {
                if (cb != null) cb.onTarget(index);
            }
        });
    }

    void setCustomPreviewBitmap(Bitmap bmp) {
        if (mCustomBmp != null && mCustomBmp != bmp && !mCustomBmp.isRecycled()) {
            mCustomBmp.recycle();
        }
        mCustomBmp = bmp;
        mPreview.invalidate();
    }

    void clearCustomPreviewBitmap() {
        if (mCustomBmp != null && !mCustomBmp.isRecycled()) {
            mCustomBmp.recycle();
        }
        mCustomBmp = null;
        mPreview.invalidate();
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        GradientDrawable fBg = new GradientDrawable();
        fBg.setColor(0xFF282532);
        fBg.setCornerRadius(15f);
        mFilesBtn.setBackground(fBg);
        mFilesBtn.setTextColor(ThemeManager.INK_PRIMARY);

        GradientDrawable aBg = new GradientDrawable();
        aBg.setColor(theme.accentColor);
        aBg.setCornerRadius(15f);
        mApplyBtn.setBackground(aBg);
        mApplyBtn.setTextColor(theme.accentOnColor);
        updateTabUi();
        rebuildStrip();
        mPreview.setWallpaper(mSelectedName);
    }

    void open(String currentName) {
        if (currentName != null && currentName.length() > 0) mSelectedName = currentName;
        rebuildStrip();
        mPreview.setWallpaper(mSelectedName);
        setVisibility(VISIBLE);
        setAlpha(0f);
        setTranslationY(24f);
        animate().alpha(1f).translationY(0f)
                .setDuration(220L)
                .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                .start();
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    void close() {
        if (getVisibility() != VISIBLE) return;
        animate().alpha(0f).translationY(24f).setDuration(160L).withEndAction(new Runnable() {
            @Override
            public void run() {
                setVisibility(GONE);
                setTranslationY(0f);
                setAlpha(1f);
            }
        }).start();
    }

    private void rebuildStrip() {
        mStrip.removeAllViews();
        for (int i = 0; i < WP_NAMES.length; i++) {
            final String name = WP_NAMES[i];
            final String label = WP_LABELS[i];
            boolean sel = mCustomBmp == null && name.equals(mSelectedName);

            LinearLayout col = new LinearLayout(getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(46, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = 6;

            ThumbView tv = new ThumbView(getContext(), name, sel, mTheme.accentColor);
            col.addView(tv, new LinearLayout.LayoutParams(42, 52));

            TextView lbl = new TextView(getContext());
            lbl.setText(label);
            lbl.setTypeface(sel ? mMed : mReg);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
            lbl.setTextColor(sel ? mTheme.accentColor : ThemeManager.INK_SECONDARY);
            lbl.setGravity(Gravity.CENTER);
            lbl.setSingleLine(true);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = 2;
            col.addView(lbl, lLp);

            col.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    clearCustomPreviewBitmap();
                    mSelectedName = name;
                    rebuildStrip();
                    mPreview.setWallpaper(name);
                }
            });
            mStrip.addView(col, cLp);
        }
    }

    private static Bitmap decodeWp(Context ctx, String name, int sample) {
        int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        if (id == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeResource(ctx.getResources(), id, opts);
    }

    private static final class ThumbView extends View {
        private final Bitmap mBmp;
        private final boolean mSelected;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final android.graphics.Path mPath = new android.graphics.Path();

        ThumbView(Context ctx, String name, boolean selected, int accent) {
            super(ctx);
            mBmp = decodeWp(ctx, name, 4);
            mSelected = selected;
            mBorder.setStyle(Paint.Style.STROKE);
            mBorder.setStrokeWidth(2.2f);
            mBorder.setColor(accent);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            mRect.set(1.5f, 1.5f, w - 1.5f, h - 1.5f);
            mPath.reset();
            mPath.addRoundRect(mRect, 9f, 9f, android.graphics.Path.Direction.CW);
            canvas.save();
            canvas.clipPath(mPath);
            if (mBmp != null && !mBmp.isRecycled()) {
                canvas.drawBitmap(mBmp, null, mRect, mPaint);
            }
            canvas.restore();
            if (mSelected) {
                canvas.drawRoundRect(mRect, 9f, 9f, mBorder);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (mBmp != null && !mBmp.isRecycled()) mBmp.recycle();
            super.onDetachedFromWindow();
        }
    }

    private final class PreviewView extends View {
        private Bitmap mBmp;
        private String mName;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mUiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final android.graphics.Path mPath = new android.graphics.Path();

        PreviewView(Context ctx) {
            super(ctx);
        }

        void setWallpaper(String name) {
            if (name == null) return;
            if (name.equals(mName) && mBmp != null && !mBmp.isRecycled()) {
                invalidate();
                return;
            }
            if (mBmp != null && !mBmp.isRecycled()) mBmp.recycle();
            mName = name;
            mBmp = decodeWp(getContext(), name, 1);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            mRect.set(1f, 1f, w - 1f, h - 1f);
            mPath.reset();
            mPath.addRoundRect(mRect, 16f, 16f, android.graphics.Path.Direction.CW);
            canvas.save();
            canvas.clipPath(mPath);

            Bitmap drawBmp = (mCustomBmp != null && !mCustomBmp.isRecycled()) ? mCustomBmp : mBmp;
            if (drawBmp != null && !drawBmp.isRecycled()) {
                int sw = drawBmp.getWidth(), sh = drawBmp.getHeight();
                float ta = w / h, sa = (float) sw / sh;
                Rect sr;
                if (sa > ta) {
                    int cw = Math.round(sh * ta);
                    sr = new Rect((sw - cw) / 2, 0, (sw + cw) / 2, sh);
                } else {
                    int ch = Math.round(sw / ta);
                    sr = new Rect(0, (sh - ch) / 2, sw, (sh + ch) / 2);
                }
                canvas.drawBitmap(drawBmp, sr, mRect, mPaint);
            }

            if (mPreviewLock) {
                int tintPct = Settings.System.getInt(getContext().getContentResolver(), "tassve_lock_tint", 0);
                if (tintPct > 0) {
                    canvas.drawColor((Math.round(tintPct * 2.55f) << 24));
                }
                String style = Settings.System.getString(getContext().getContentResolver(), "tassve_lock_clock_style");
                if (style == null) style = "stacked";
                mUiPaint.setTextAlign(Paint.Align.CENTER);
                mUiPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
                if ("bold".equals(style) || "minimal".equals(style)) {
                    mUiPaint.setColor(0xFFF4EFF4);
                    mUiPaint.setTextSize("minimal".equals(style) ? 16f : 22f);
                    canvas.drawText("10:09", w / 2f, h * 0.34f, mUiPaint);
                } else if ("analog".equals(style)) {
                    float cx = w / 2f, cy = h * 0.34f, r = 20f;
                    mUiPaint.setColor(0xCC242030);
                    canvas.drawCircle(cx, cy, r, mUiPaint);
                    mUiPaint.setStyle(Paint.Style.STROKE);
                    mUiPaint.setStrokeCap(Paint.Cap.ROUND);
                    mUiPaint.setStrokeWidth(3.5f);
                    mUiPaint.setColor(mTheme.accentColor);
                    canvas.drawLine(cx, cy, cx - 7f, cy - 5f, mUiPaint);
                    mUiPaint.setStrokeWidth(2.4f);
                    mUiPaint.setColor(0xFFF4EFF4);
                    canvas.drawLine(cx, cy, cx + 9f, cy - 9f, mUiPaint);
                    mUiPaint.setStyle(Paint.Style.FILL);
                } else {
                    mUiPaint.setColor(mTheme.accentColor);
                    mUiPaint.setTextSize(24f);
                    canvas.drawText("10", w / 2f, h * 0.30f, mUiPaint);
                    mUiPaint.setColor(0xFFF4EFF4);
                    canvas.drawText("09", w / 2f, h * 0.46f, mUiPaint);
                }
                mUiPaint.setColor(0xDDF4EFF4);
                mUiPaint.setTextSize(7f);
                mUiPaint.setTypeface(mReg);
                canvas.drawText("Fri, Jan 1", w / 2f, h * 0.56f, mUiPaint);
                // Bottom frosted padlock badge
                mUiPaint.setColor(0x66000000);
                canvas.drawCircle(w / 2f, h - 22f, 9f, mUiPaint);
                mUiPaint.setStyle(Paint.Style.STROKE);
                mUiPaint.setStrokeWidth(1f);
                mUiPaint.setColor(0x55FFFFFF);
                canvas.drawCircle(w / 2f, h - 22f, 9f, mUiPaint);
                mUiPaint.setStyle(Paint.Style.FILL);
            } else {
                // Mini mock Pixel home chrome
                mUiPaint.setColor(mTheme.accentColor);
                mUiPaint.setTextAlign(Paint.Align.CENTER);
                mUiPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
                mUiPaint.setTextSize(22f);
                canvas.drawText("10", w / 2f, h * 0.28f, mUiPaint);
                mUiPaint.setColor(0xFFF4EFF4);
                canvas.drawText("09", w / 2f, h * 0.42f, mUiPaint);
                // Mini dock pill
                mUiPaint.setColor(0x881D1B24);
                canvas.drawRoundRect(new RectF(10f, h - 24f, w - 10f, h - 7f), 9f, 9f, mUiPaint);
            }
            canvas.restore();

            mUiPaint.setStyle(Paint.Style.STROKE);
            mUiPaint.setStrokeWidth(1.2f);
            mUiPaint.setColor(0x44FFFFFF);
            canvas.drawRoundRect(mRect, 16f, 16f, mUiPaint);
            mUiPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (mBmp != null && !mBmp.isRecycled()) {
                mBmp.recycle();
                mBmp = null;
            }
            super.onDetachedFromWindow();
        }
    }
}
