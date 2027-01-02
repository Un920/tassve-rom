package com.tassve.camera;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/**
 * Unified M4.7F-style Quick Settings bottom sheet (#1E1C24, 19px top corners,
 * flush bottom, centered drag handle + swipe-down-to-dismiss, #2B2933 tonal cards).
 */
final class QuickSettingsSheet {
    interface Callbacks {
        void onSettingChanged();
        void onMoreSettings();
        void onSheetStateChanged(boolean open);
    }

    private final Context mCtx;
    private final CameraTheme mTheme;
    private final CameraPrefs mPrefs;
    private final Callbacks mCb;

    private final Dialog mDialog;
    private final FrameLayout mRoot;
    private final LinearLayout mSheet;
    private final LinearLayout mBody;
    private final LinearLayout mMoreBtn;
    private final ImageView mMoreGear;
    private final TextView mMoreText;
    private boolean mOpen;
    private int mMode = CameraPrefs.MODE_PHOTO;
    private CameraController.CameraCapabilities mCaps;
    private VelocityTracker mVt;
    private float mDownY;
    private boolean mDragging;

    private static final class CappedScrollView extends ScrollView {
        private final int mMaxH;
        CappedScrollView(Context c, int maxH) { super(c); mMaxH = maxH; }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(mMaxH, View.MeasureSpec.AT_MOST));
        }
    }

    QuickSettingsSheet(Context ctx, CameraTheme theme, CameraPrefs prefs, Callbacks cb) {
        mCtx = ctx;
        mTheme = theme;
        mPrefs = prefs;
        mCb = cb;

        mDialog = new Dialog(ctx);
        mDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        mDialog.setCanceledOnTouchOutside(true);
        mDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                mOpen = false;
                mCb.onSheetStateChanged(false);
            }
        });

        mRoot = new FrameLayout(ctx);

        mSheet = new LinearLayout(ctx);
        mSheet.setOrientation(LinearLayout.VERTICAL);
        mSheet.setBackground(CameraTheme.topSheetBg(CameraTheme.SHEET, 19f));
        mSheet.setClickable(true);
        mSheet.setPadding(10, 0, 10, 8);

        // Drag handle area with swipe-down-to-dismiss
        LinearLayout handleWrap = new LinearLayout(ctx);
        handleWrap.setOrientation(LinearLayout.VERTICAL);
        handleWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        handleWrap.setPadding(0, 6, 0, 2);
        View handle = new View(ctx);
        handle.setBackground(CameraTheme.roundRect(CameraTheme.HANDLE, 2f));
        handleWrap.addView(handle, new LinearLayout.LayoutParams(24, 3));

        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(2, 4, 0, 4);
        TextView title = mTheme.label(ctx, "Quick settings", 12.5f, CameraTheme.INK, true);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView close = mTheme.icon(ctx, R.drawable.ic_close, CameraTheme.INK2);
        close.setPadding(4, 4, 4, 4);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hide(); }
        });
        hdr.addView(close, new LinearLayout.LayoutParams(22, 22));
        handleWrap.addView(hdr, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        attachSwipeDismiss(handleWrap);
        mSheet.addView(handleWrap);

        ScrollView sv = new CappedScrollView(ctx, 196);
        sv.setVerticalScrollBarEnabled(false);
        mBody = new LinearLayout(ctx);
        mBody.setOrientation(LinearLayout.VERTICAL);
        sv.addView(mBody);
        mSheet.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Pinned footer "More settings" pill (always visible without scrolling)
        mMoreBtn = new LinearLayout(ctx);
        mMoreBtn.setOrientation(LinearLayout.HORIZONTAL);
        mMoreBtn.setGravity(Gravity.CENTER);
        mMoreBtn.setPadding(12, 7, 12, 7);
        mMoreGear = mTheme.icon(ctx, R.drawable.ic_settings, mTheme.accent);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(14, 14);
        glp.rightMargin = 6;
        mMoreBtn.addView(mMoreGear, glp);
        mMoreText = mTheme.label(ctx, "More settings", 10.5f, mTheme.accent, true);
        mMoreBtn.addView(mMoreText);
        mMoreBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hide();
                mCb.onMoreSettings();
            }
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = 4;
        mlp.bottomMargin = 2;
        mSheet.addView(mMoreBtn, mlp);

        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        mRoot.addView(mSheet, sheetLp);
        mDialog.setContentView(mRoot);
        Window w = mDialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
            View content = w.findViewById(android.R.id.content);
            if (content != null) content.setPadding(0, 0, 0, 0);
            w.setGravity(Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
            w.setWindowAnimations(android.R.style.Animation_Dialog);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            lp.x = 0;
            lp.y = 0;
            w.setAttributes(lp);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    View view() { return new View(mCtx); }
    boolean isOpen() { return mOpen && mDialog.isShowing(); }

    void show(CameraController.CameraCapabilities caps, int mode) {
        mCaps = caps;
        mMode = mode;
        rebuild();
        mSheet.setTranslationY(0f);
        mOpen = true;
        mCb.onSheetStateChanged(true);
        try {
            mDialog.show();
            Window w = mDialog.getWindow();
            if (w != null) {
                View decor = w.getDecorView();
                if (decor != null) decor.setPadding(0, 0, 0, 0);
                View content = w.findViewById(android.R.id.content);
                if (content != null) content.setPadding(0, 0, 0, 0);
                w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        } catch (Throwable ignored) {
            mOpen = false;
            mCb.onSheetStateChanged(false);
        }
    }

    void hide() {
        mOpen = false;
        try {
            if (mDialog.isShowing()) mDialog.dismiss();
        } catch (Throwable ignored) {}
    }

    void syncTheme() {
        if (mOpen) rebuild();
    }

    private void attachSwipeDismiss(View dragArea) {
        dragArea.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    mDownY = ev.getRawY();
                    mDragging = false;
                    if (mVt != null) mVt.recycle();
                    mVt = VelocityTracker.obtain();
                    mVt.addMovement(ev);
                    return true;
                } else if (a == MotionEvent.ACTION_MOVE) {
                    if (mVt != null) mVt.addMovement(ev);
                    float dy = ev.getRawY() - mDownY;
                    if (dy > 4f) mDragging = true;
                    if (mDragging) mSheet.setTranslationY(Math.max(0f, dy));
                    return true;
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dy = ev.getRawY() - mDownY;
                    float vy = 0f;
                    if (mVt != null) {
                        mVt.addMovement(ev);
                        mVt.computeCurrentVelocity(1000);
                        vy = mVt.getYVelocity();
                        mVt.recycle();
                        mVt = null;
                    }
                    if (mDragging && (dy > 48f || vy > 360f)) {
                        hide();
                    } else {
                        mSheet.animate().translationY(0f).setDuration(Math.max(80L, mTheme.ms(160L))).start();
                    }
                    mDragging = false;
                    return true;
                }
                return false;
            }
        });
    }

    private void rebuild() {
        mBody.removeAllViews();
        if (mCaps == null) return;

        // Refresh pinned "More settings" button theme
        mMoreBtn.setBackground(CameraTheme.pressable(mTheme.containerColor(),
                CameraTheme.blend(mTheme.containerColor(), Color.WHITE, 0.14f), 14f));
        mMoreGear.setColorFilter(mTheme.accent, android.graphics.PorterDuff.Mode.SRC_IN);
        mMoreText.setTextColor(mTheme.accent);

        // 1. Timer (5-step: Off / 2s / 3s / 5s / 10s)
        final int[] timerVals = {0, 2, 3, 5, 10};
        String[] timerLabels = {"Off", "2s", "3s", "5s", "10s"};
        int curTimer = mPrefs.timerSec();
        int timerSel = 0;
        for (int i = 0; i < timerVals.length; i++) {
            if (timerVals[i] == curTimer) timerSel = i;
        }
        addChipCard("Timer", R.drawable.ic_timer_off, timerLabels, timerSel,
                new OnPick() {
                    @Override public void onPick(int idx) {
                        mPrefs.setTimerSec(timerVals[idx]);
                        rebuild();
                        mCb.onSettingChanged();
                    }
                });

        // 2. Flash (capability gated)
        if (mCaps.hasFlash) {
            final List<String> fm = mCaps.flashModes;
            String[] labels = new String[fm.size()];
            int sel = 0;
            String cur = mPrefs.flashMode();
            for (int i = 0; i < fm.size(); i++) {
                labels[i] = capLabel(fm.get(i));
                if (fm.get(i).equals(cur)) sel = i;
            }
            addChipCard("Flash", R.drawable.ic_flash_auto, labels, sel, new OnPick() {
                @Override public void onPick(int idx) {
                    mPrefs.setFlashMode(fm.get(idx));
                    rebuild();
                    mCb.onSettingChanged();
                }
            });
        }

        // 3. Resolution / Video quality quick toggle
        if (mMode == CameraPrefs.MODE_VIDEO && mCaps.videoQualities.size() > 1) {
            final List<CameraController.VideoQualityOpt> vqs = mCaps.videoQualities;
            String[] labels = new String[vqs.size()];
            String curSize = mPrefs.videoSize(mCaps.cameraId);
            int sel = 0;
            for (int i = 0; i < vqs.size(); i++) {
                CameraController.VideoQualityOpt o = vqs.get(i);
                labels[i] = o.label;
                if ((o.width + "x" + o.height).equals(curSize)) sel = i;
            }
            addChipCard("Video quality", R.drawable.ic_video, labels, sel, new OnPick() {
                @Override public void onPick(int idx) {
                    CameraController.VideoQualityOpt o = vqs.get(idx);
                    mPrefs.setVideoSize(mCaps.cameraId, o.width + "x" + o.height);
                    if (o.profile >= 0) mPrefs.setVideoQuality(mCaps.cameraId, o.profile);
                    rebuild();
                    mCb.onSettingChanged();
                }
            });
        } else {
            if (mCaps.hasWideAspect) {
                int sel = "16:9".equals(mPrefs.aspectPref()) ? 1 : 0;
                addChipCard("Aspect ratio", R.drawable.ic_aspect,
                        new String[]{"4:3", "16:9"}, sel, new OnPick() {
                            @Override public void onPick(int idx) {
                                mPrefs.setAspectPref(idx == 1 ? "16:9" : "4:3");
                                mPrefs.setPictureSize(mCaps.cameraId, "");
                                rebuild();
                                mCb.onSettingChanged();
                            }
                        });
            }
            if (mCaps.pictureSizes.size() > 1) {
                int n = Math.min(6, mCaps.pictureSizes.size());
                final String[] vals = new String[n];
                String[] labels = new String[n];
                int sel = 0;
                String cur = mPrefs.pictureSize(mCaps.cameraId);
                for (int i = 0; i < n; i++) {
                    android.hardware.Camera.Size s = mCaps.pictureSizes.get(i);
                    vals[i] = s.width + "x" + s.height;
                    labels[i] = CameraController.formatPhotoSizeLabel(s.width, s.height, true)
                            + " " + vals[i];
                    if (vals[i].equals(cur)) sel = i;
                }
                addChipCard("Resolution", R.drawable.ic_aspect, labels, sel, new OnPick() {
                    @Override public void onPick(int idx) {
                        mPrefs.setPictureSize(mCaps.cameraId, vals[idx]);
                        rebuild();
                        mCb.onSettingChanged();
                    }
                });
            }
        }

        // 4. Grid lines
        addChipCard("Grid lines", R.drawable.ic_grid_3x3,
                new String[]{"Off", "3x3", "4x4", "Golden"},
                mPrefs.gridMode(), new OnPick() {
                    @Override public void onPick(int idx) {
                        mPrefs.setGridMode(idx);
                        rebuild();
                        mCb.onSettingChanged();
                    }
                });

        // 5. Location (GPS) geotagging
        addChipCard("Location (GPS)", R.drawable.ic_location,
                new String[]{"Off", "On"},
                mPrefs.saveLocation() ? 1 : 0,
                new OnPick() {
                    @Override public void onPick(int idx) {
                        mPrefs.setSaveLocation(idx == 1);
                        rebuild();
                        mCb.onSettingChanged();
                    }
                });

        // 6. White balance (capability gated)
        if (mCaps.whiteBalanceModes.size() > 1) {
            final List<String> wb = mCaps.whiteBalanceModes;
            String[] labels = new String[wb.size()];
            int sel = 0;
            String cur = mPrefs.whiteBalance();
            for (int i = 0; i < wb.size(); i++) {
                labels[i] = prettyWb(wb.get(i));
                if (wb.get(i).equals(cur)) sel = i;
            }
            addChipCard("White balance", R.drawable.ic_wb, labels, sel, new OnPick() {
                @Override public void onPick(int idx) {
                    mPrefs.setWhiteBalance(wb.get(idx));
                    rebuild();
                    mCb.onSettingChanged();
                }
            });
        }

        // 7. Color effect (capability gated)
        if (mCaps.colorEffects.size() > 1) {
            final List<String> fx = mCaps.colorEffects;
            String[] labels = new String[fx.size()];
            int sel = 0;
            String cur = mPrefs.colorEffect();
            for (int i = 0; i < fx.size(); i++) {
                labels[i] = capLabel(fx.get(i));
                if (fx.get(i).equals(cur)) sel = i;
            }
            addChipCard("Color filter", R.drawable.ic_filter, labels, sel, new OnPick() {
                @Override public void onPick(int idx) {
                    mPrefs.setColorEffect(fx.get(idx));
                    rebuild();
                    mCb.onSettingChanged();
                }
            });
        }
    }

    private interface OnPick { void onPick(int idx); }

    private void addChipCard(String title, int iconRes, String[] options, int selected, final OnPick cb) {
        LinearLayout card = new LinearLayout(mCtx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(CameraTheme.roundRect(CameraTheme.PILL, 12f));
        card.setPadding(8, 5, 8, 5);

        LinearLayout hdr = new LinearLayout(mCtx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = mTheme.icon(mCtx, iconRes, CameraTheme.INK2);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(12, 12);
        ilp.rightMargin = 5;
        hdr.addView(iv, ilp);
        hdr.addView(mTheme.label(mCtx, title, 9.2f, CameraTheme.INK2, true));
        card.addView(hdr);

        HorizontalScrollView hsv = new HorizontalScrollView(mCtx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(mCtx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 5, 0, 0);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            boolean active = (i == selected);
            TextView chip = mTheme.label(mCtx, options[i], 9.5f,
                    active ? mTheme.accentOn : CameraTheme.INK, active);
            chip.setPadding(9, 4, 9, 4);
            chip.setBackground(CameraTheme.roundRect(
                    active ? mTheme.accent : 0xFF3A3746, 10f));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { cb.onPick(idx); }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = 4;
            row.addView(chip, clp);
        }
        hsv.addView(row);
        card.addView(hsv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 4;
        mBody.addView(card, lp);
    }

    private static String prettyWb(String s) {
        if ("cloudy-daylight".equals(s)) return "Cloudy";
        if ("incandescent".equals(s)) return "Warm";
        if ("fluorescent".equals(s)) return "Fluor";
        return capLabel(s);
    }

    private static String capLabel(String s) {
        if (s == null || s.length() == 0) return "";
        String t = s.replace('-', ' ').replace('_', ' ');
        return t.substring(0, 1).toUpperCase(Locale.US) + t.substring(1);
    }
}
