package com.tassve.gallery;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.media.MediaScannerConnection;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Built-in Pixel-style Photo Editor (pure Canvas / ColorMatrix / Bitmap — zero heavy libs).
 * Modes: Enhance | Crop & Rotate | Filters (13 presets) | Adjust (5 sliders + Vignette).
 */
public final class PhotoEditorActivity extends Activity {
    private static final int MODE_ENHANCE = 0;
    private static final int MODE_CROP = 1;
    private static final int MODE_FILTERS = 2;
    private static final int MODE_ADJUST = 3;

    private static final String[] ADJ_NAMES = {"Brightness", "Contrast", "Saturation", "Warmth", "Vignette"};
    private static final String[] ASPECT_LABELS = {"Free", "1:1", "4:3", "16:9", "3:4"};
    private static final float[] ASPECT_VALS = {0f, 1f, 4f / 3f, 16f / 9f, 3f / 4f};

    private GalleryTheme mTheme;
    private String mPath;
    private Bitmap mPreviewSrc;
    private Bitmap mThumbBase;
    private boolean mReg = false;

    private int mMode = MODE_FILTERS;
    private boolean mAutoEnhance = false;
    private boolean mCompareOrig = false;
    private int mFilterIdx = 0;
    private int mAdjIdx = 0;
    private final int[] mAdj = {0, 0, 0, 0, 0}; // bright, contrast, sat, warmth, vignette
    private int mRotateDeg = 0;
    private boolean mFlipH = false;
    private boolean mFlipV = false;
    private int mStraightenDeg = 0;
    private int mAspectIdx = 0;

    private EditorPreviewView mPreview;
    private CropOverlayView mCropOverlay;
    private LinearLayout mToolPanel;
    private final LinearLayout[] mTabBtns = new LinearLayout[4];
    private final ImageView[] mTabIcons = new ImageView[4];
    private final TextView[] mTabLabels = new TextView[4];

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mTheme.refresh(c, i);
            mCropOverlay.setAccent(mTheme.accent);
            updateTabsUi();
            rebuildToolPanel();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mTheme = new GalleryTheme(this);
        mPath = getIntent() != null ? getIntent().getStringExtra("path") : null;
        if (mPath == null || !new File(mPath).exists()) {
            Toast.makeText(this, "Missing photo", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        mPreviewSrc = ThumbCache.decodeSampled(mPath, 440, 440, true);
        if (mPreviewSrc == null) {
            Toast.makeText(this, "Cannot decode photo", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        mThumbBase = ThumbCache.centerCropRgb565(mPreviewSrc, 42);
        buildUi();
        selectMode(MODE_FILTERS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) {
            registerReceiver(mThemeRx, new IntentFilter(GalleryTheme.ACTION_THEME));
            mReg = true;
        }
        mTheme.refresh(this, null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) {
            try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {}
            mReg = false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mPreviewSrc != null && !mPreviewSrc.isRecycled()) mPreviewSrc.recycle();
        if (mThumbBase != null && !mThumbBase.isRecycled()) mThumbBase.recycle();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(GalleryTheme.VIEWER_BLACK);

        // Top bar: Close | Title | Hold-to-compare | Save pill
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(6, GalleryTheme.STATUS_PAD + 2, 8, 4);

        ImageView close = mTheme.icon(this, R.drawable.ic_close, GalleryTheme.INK);
        close.setPadding(5, 5, 5, 5);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        top.addView(close, new LinearLayout.LayoutParams(26, 26));

        TextView title = mTheme.label(this, "Edit", 12f, GalleryTheme.INK, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = 6;
        top.addView(title, tlp);

        TextView resetBtn = mTheme.label(this, "Reset", 9.5f, GalleryTheme.INK2, true);
        resetBtn.setPadding(8, 5, 8, 5);
        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetAll(); }
        });
        top.addView(resetBtn);

        TextView saveBtn = mTheme.label(this, "Save", 10f, mTheme.accentOn, true);
        saveBtn.setPadding(12, 5, 12, 5);
        saveBtn.setBackground(GalleryTheme.pressable(mTheme.accent,
                GalleryTheme.blend(mTheme.accent, 0, 0.18f), 14f));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { promptSave(); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = 4;
        top.addView(saveBtn, slp);
        root.addView(top);

        // Preview stage + Crop overlay
        FrameLayout stage = new FrameLayout(this);
        mPreview = new EditorPreviewView(this);
        stage.addView(mPreview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mCropOverlay = new CropOverlayView(this);
        mCropOverlay.setAccent(mTheme.accent);
        mCropOverlay.setVisibility(View.GONE);
        stage.addView(mCropOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Tool sub-panel
        mToolPanel = new LinearLayout(this);
        mToolPanel.setOrientation(LinearLayout.VERTICAL);
        mToolPanel.setBackgroundColor(GalleryTheme.WINDOW);
        mToolPanel.setPadding(8, 6, 8, 4);
        root.addView(mToolPanel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Bottom 4-tab editor mode bar
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(GalleryTheme.CARD);
        tabs.setPadding(4, 4, 4, 6);
        int[] icons = {R.drawable.ic_enhance, R.drawable.ic_crop, R.drawable.ic_filter, R.drawable.ic_tune};
        String[] labels = {"Enhance", "Crop", "Filters", "Adjust"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(2, 4, 2, 4);
            ImageView iv = mTheme.icon(this, icons[i], GalleryTheme.INK2);
            b.addView(iv, new LinearLayout.LayoutParams(16, 16));
            TextView tv = mTheme.label(this, labels[i], 8.2f, GalleryTheme.INK2, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = 2;
            b.addView(tv, llp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectMode(idx); }
            });
            mTabBtns[i] = b;
            mTabIcons[i] = iv;
            mTabLabels[i] = tv;
            tabs.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabs);
        setContentView(root);
    }

    private void selectMode(int mode) {
        mMode = mode;
        mCropOverlay.setVisibility(mode == MODE_CROP ? View.VISIBLE : View.GONE);
        if (mode == MODE_CROP) mCropOverlay.setImageBounds(mPreview.drawRect());
        updateTabsUi();
        rebuildToolPanel();
        mPreview.invalidate();
    }

    private void updateTabsUi() {
        for (int i = 0; i < 4; i++) {
            boolean sel = (i == mMode);
            mTabBtns[i].setBackground(sel
                    ? GalleryTheme.roundRect(GalleryTheme.withAlpha(mTheme.accent, 0x2E), 12f)
                    : null);
            mTabIcons[i].setColorFilter(sel ? mTheme.accent : GalleryTheme.INK2, PorterDuff.Mode.SRC_IN);
            mTabLabels[i].setTextColor(sel ? mTheme.accent : GalleryTheme.INK2);
            mTabLabels[i].setTypeface(sel ? mTheme.bold : mTheme.norm);
        }
    }

    private void resetAll() {
        mAutoEnhance = false;
        mFilterIdx = 0;
        for (int i = 0; i < mAdj.length; i++) mAdj[i] = 0;
        mRotateDeg = 0;
        mFlipH = false;
        mFlipV = false;
        mStraightenDeg = 0;
        mAspectIdx = 0;
        mCropOverlay.resetCrop();
        rebuildToolPanel();
        mPreview.invalidate();
    }

    private void rebuildToolPanel() {
        mToolPanel.removeAllViews();
        if (mMode == MODE_ENHANCE) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            row.setPadding(0, 6, 0, 8);
            final TextView enhancePill = mTheme.label(this,
                    mAutoEnhance ? "Auto-enhance: ON" : "Auto-enhance", 10.5f,
                    mAutoEnhance ? mTheme.accentOn : GalleryTheme.INK, true);
            enhancePill.setPadding(16, 8, 16, 8);
            enhancePill.setBackground(GalleryTheme.pressable(
                    mAutoEnhance ? mTheme.accent : GalleryTheme.PILL,
                    GalleryTheme.withAlpha(mTheme.accent, 0x55), 16f));
            enhancePill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mAutoEnhance = !mAutoEnhance;
                    rebuildToolPanel();
                    mPreview.invalidate();
                }
            });
            row.addView(enhancePill);
            mToolPanel.addView(row);
            TextView hint = mTheme.label(this, "Tap photo to compare original", 8.5f, GalleryTheme.HINT, false);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(0, 0, 0, 4);
            mToolPanel.addView(hint);
        } else if (mMode == MODE_CROP) {
            // Aspect chips row
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout ar = new LinearLayout(this);
            ar.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < ASPECT_LABELS.length; i++) {
                final int idx = i;
                boolean sel = (i == mAspectIdx);
                TextView chip = mTheme.label(this, ASPECT_LABELS[i], 9.2f,
                        sel ? mTheme.accentOn : GalleryTheme.INK, sel);
                chip.setPadding(9, 4, 9, 4);
                chip.setBackground(GalleryTheme.roundRect(sel ? mTheme.accent : GalleryTheme.PILL, 10f));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = 4;
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mAspectIdx = idx;
                        mCropOverlay.setAspect(ASPECT_VALS[idx]);
                        rebuildToolPanel();
                    }
                });
                ar.addView(chip, lp);
            }
            hsv.addView(ar);
            mToolPanel.addView(hsv);

            // Rotate + Flip buttons
            LinearLayout btns = new LinearLayout(this);
            btns.setGravity(Gravity.CENTER);
            btns.setPadding(0, 6, 0, 4);
            btns.addView(smallIconBtn(R.drawable.ic_rotate_right, "90°", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mRotateDeg = (mRotateDeg + 90) % 360;
                    mPreview.invalidate();
                    mCropOverlay.setImageBounds(mPreview.drawRect());
                }
            }));
            btns.addView(smallIconBtn(R.drawable.ic_flip_h, "Flip H", new View.OnClickListener() {
                @Override public void onClick(View v) { mFlipH = !mFlipH; mPreview.invalidate(); }
            }));
            btns.addView(smallIconBtn(R.drawable.ic_flip_v, "Flip V", new View.OnClickListener() {
                @Override public void onClick(View v) { mFlipV = !mFlipV; mPreview.invalidate(); }
            }));
            mToolPanel.addView(btns);

            // Straighten slider (-45..+45)
            LinearLayout stRow = new LinearLayout(this);
            stRow.setGravity(Gravity.CENTER_VERTICAL);
            final TextView stVal = mTheme.label(this, "Tilt " + mStraightenDeg + "°", 8.8f, GalleryTheme.INK2, true);
            stRow.addView(stVal, new LinearLayout.LayoutParams(44, ViewGroup.LayoutParams.WRAP_CONTENT));
            GalleryTheme.M3PillSlider st = new GalleryTheme.M3PillSlider(this, -45, 45, mStraightenDeg, true,
                    new GalleryTheme.M3PillSlider.OnChange() {
                        @Override public void onValue(int val, boolean done) {
                            mStraightenDeg = val;
                            stVal.setText("Tilt " + val + "°");
                            mPreview.invalidate();
                        }
                    });
            st.setColors(mTheme.accent, mTheme.accentOn, GalleryTheme.PILL);
            stRow.addView(st, new LinearLayout.LayoutParams(0, 16, 1f));
            mToolPanel.addView(stRow);
        } else if (mMode == MODE_FILTERS) {
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout strip = new LinearLayout(this);
            strip.setPadding(0, 2, 0, 2);
            for (int i = 0; i < PhotoFilters.NAMES.length; i++) {
                final int idx = i;
                boolean sel = (i == mFilterIdx);
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER);
                col.setPadding(3, 3, 3, 3);
                if (sel) col.setBackground(GalleryTheme.roundRectStroke(
                        GalleryTheme.withAlpha(mTheme.accent, 0x22), 8f, mTheme.accent, 2));

                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageBitmap(PhotoFilters.renderFilteredThumb(mThumbBase, idx));
                col.addView(iv, new LinearLayout.LayoutParams(36, 36));

                TextView tv = mTheme.label(this, PhotoFilters.NAMES[i], 8f,
                        sel ? mTheme.accent : GalleryTheme.INK2, sel);
                tv.setPadding(0, 2, 0, 0);
                col.addView(tv);
                col.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mFilterIdx = idx;
                        rebuildToolPanel();
                        mPreview.invalidate();
                    }
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.rightMargin = 4;
                strip.addView(col, clp);
            }
            hsv.addView(strip);
            mToolPanel.addView(hsv);
        } else if (mMode == MODE_ADJUST) {
            LinearLayout valRow = new LinearLayout(this);
            valRow.setGravity(Gravity.CENTER_VERTICAL);
            valRow.setPadding(2, 0, 2, 4);
            valRow.addView(mTheme.label(this, ADJ_NAMES[mAdjIdx], 9.5f, GalleryTheme.INK, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final TextView readout = mTheme.label(this, String.valueOf(mAdj[mAdjIdx]), 9.5f, mTheme.accent, true);
            valRow.addView(readout);
            mToolPanel.addView(valRow);

            boolean isVignette = (mAdjIdx == 4);
            GalleryTheme.M3PillSlider sl = new GalleryTheme.M3PillSlider(this,
                    isVignette ? 0 : -100, 100, mAdj[mAdjIdx], !isVignette,
                    new GalleryTheme.M3PillSlider.OnChange() {
                        @Override public void onValue(int val, boolean done) {
                            mAdj[mAdjIdx] = val;
                            readout.setText(String.valueOf(val));
                            mPreview.invalidate();
                        }
                    });
            sl.setColors(mTheme.accent, mTheme.accentOn, GalleryTheme.PILL);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 18);
            slp.bottomMargin = 6;
            mToolPanel.addView(sl, slp);

            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this);
            for (int i = 0; i < ADJ_NAMES.length; i++) {
                final int idx = i;
                boolean sel = (i == mAdjIdx);
                TextView c = mTheme.label(this, ADJ_NAMES[i], 9f,
                        sel ? mTheme.accentOn : GalleryTheme.INK, sel);
                c.setPadding(9, 4, 9, 4);
                c.setBackground(GalleryTheme.roundRect(sel ? mTheme.accent : GalleryTheme.PILL, 10f));
                c.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mAdjIdx = idx;
                        rebuildToolPanel();
                    }
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.rightMargin = 4;
                chips.addView(c, clp);
            }
            hsv.addView(chips);
            mToolPanel.addView(hsv);
        }
    }

    private LinearLayout smallIconBtn(int resId, String lbl, View.OnClickListener clk) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setGravity(Gravity.CENTER_VERTICAL);
        ll.setPadding(8, 4, 8, 4);
        ll.setBackground(GalleryTheme.pressable(GalleryTheme.PILL, GalleryTheme.OUTLINE, 10f));
        ll.addView(mTheme.icon(this, resId, GalleryTheme.INK), new LinearLayout.LayoutParams(13, 13));
        TextView tv = mTheme.label(this, lbl, 8.8f, GalleryTheme.INK, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = 3;
        ll.addView(tv, lp);
        ll.setOnClickListener(clk);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.setMargins(3, 0, 3, 0);
        ll.setLayoutParams(olp);
        return ll;
    }

    private void promptSave() {
        mTheme.showChoiceDialog(this, "Save changes",
                new String[]{"Save as copy (keep original)", "Overwrite original"}, 0,
                new GalleryTheme.IntCb() {
                    @Override public void onSelect(int idx) {
                        saveBitmap(idx == 1);
                    }
                });
    }

    private void saveBitmap(boolean overwrite) {
        try {
            Bitmap src = ThumbCache.decodeSampled(mPath, 1600, 1600, true);
            if (src == null) throw new IllegalStateException("decode failed");
            Matrix m = new Matrix();
            m.postRotate(mRotateDeg + mStraightenDeg);
            m.postScale(mFlipH ? -1f : 1f, mFlipV ? -1f : 1f);
            Bitmap xformed = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            if (xformed != src) src.recycle();

            // Apply crop if in crop mode or adjusted
            float[] nc = mCropOverlay.normalizedCrop();
            int cx = Math.max(0, Math.round(nc[0] * xformed.getWidth()));
            int cy = Math.max(0, Math.round(nc[1] * xformed.getHeight()));
            int cw = Math.max(1, Math.min(xformed.getWidth() - cx, Math.round((nc[2] - nc[0]) * xformed.getWidth())));
            int ch = Math.max(1, Math.min(xformed.getHeight() - cy, Math.round((nc[3] - nc[1]) * xformed.getHeight())));

            Bitmap out = Bitmap.createBitmap(cw, ch, Bitmap.Config.RGB_565);
            Canvas canvas = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            ColorMatrix cm = PhotoFilters.buildCombined(mFilterIdx, mAutoEnhance,
                    mAdj[0], mAdj[1], mAdj[2], mAdj[3]);
            p.setColorFilter(new ColorMatrixColorFilter(cm));
            canvas.drawBitmap(xformed, -cx, -cy, p);
            PhotoFilters.drawVignette(canvas, 0, 0, cw, ch, mAdj[4]);
            xformed.recycle();

            File dst;
            if (overwrite) {
                dst = new File(mPath);
            } else {
                File orig = new File(mPath);
                String name = orig.getName();
                int dot = name.lastIndexOf('.');
                String base = dot > 0 ? name.substring(0, dot) : name;
                dst = MediaRepository.uniqueFile(new File(orig.getParentFile(), base + "_edited.jpg"));
            }
            FileOutputStream fos = null;
            try {
                fos = new FileOutputStream(dst);
                out.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                fos.flush();
            } finally {
                if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
            }
            out.recycle();
            ThumbCache.get(this).clear();
            MediaScannerConnection.scanFile(getApplicationContext(),
                    new String[]{dst.getAbsolutePath()}, null, null);
            Toast.makeText(this, overwrite ? "Saved" : "Saved copy: " + dst.getName(), Toast.LENGTH_SHORT).show();
            Intent res = new Intent();
            res.putExtra("saved_path", dst.getAbsolutePath());
            setResult(RESULT_OK, res);
            finish();
        } catch (Throwable e) {
            Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show();
        }
    }

    private final class EditorPreviewView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF mDrawRect = new RectF();
        private final Matrix mM = new Matrix();

        EditorPreviewView(Context c) {
            super(c);
        }

        RectF drawRect() { return mDrawRect; }

        @Override
        protected void onDraw(Canvas c) {
            if (mPreviewSrc == null || mPreviewSrc.isRecycled()) return;
            float vw = getWidth() - 12f;
            float vh = getHeight() - 12f;
            if (vw <= 0 || vh <= 0) return;

            boolean swap = (mRotateDeg == 90 || mRotateDeg == 270);
            float bw = swap ? mPreviewSrc.getHeight() : mPreviewSrc.getWidth();
            float bh = swap ? mPreviewSrc.getWidth() : mPreviewSrc.getHeight();
            float scale = Math.min(vw / bw, vh / bh);
            float dw = bw * scale;
            float dh = bh * scale;
            float left = (getWidth() - dw) * 0.5f;
            float top = (getHeight() - dh) * 0.5f;
            mDrawRect.set(left, top, left + dw, top + dh);

            c.save();
            if (mCompareOrig) {
                mPaint.setColorFilter(null);
            } else {
                ColorMatrix cm = PhotoFilters.buildCombined(mFilterIdx, mAutoEnhance,
                        mAdj[0], mAdj[1], mAdj[2], mAdj[3]);
                mPaint.setColorFilter(new ColorMatrixColorFilter(cm));
            }
            mM.reset();
            mM.postTranslate(-mPreviewSrc.getWidth() * 0.5f, -mPreviewSrc.getHeight() * 0.5f);
            mM.postRotate(mRotateDeg + (mCompareOrig ? 0 : mStraightenDeg));
            mM.postScale((mFlipH ? -1f : 1f) * scale, (mFlipV ? -1f : 1f) * scale);
            mM.postTranslate(getWidth() * 0.5f, getHeight() * 0.5f);
            c.drawBitmap(mPreviewSrc, mM, mPaint);
            if (!mCompareOrig && mAdj[4] > 0) {
                PhotoFilters.drawVignette(c, mDrawRect.left, mDrawRect.top,
                        mDrawRect.right, mDrawRect.bottom, mAdj[4]);
            }
            c.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                mCompareOrig = true;
                invalidate();
                return true;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                mCompareOrig = false;
                invalidate();
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }
}
