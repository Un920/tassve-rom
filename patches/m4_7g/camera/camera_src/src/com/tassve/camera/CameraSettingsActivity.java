package com.tassve.camera;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.Camera;
import android.media.CamcorderProfile;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Grouped-card Material 3 Camera Settings screen (matching TassVESettings &
 * GallerySettingsActivity; all choice/confirm dialogs inherit M4.7F bottom sheets).
 */
@SuppressWarnings("deprecation")
public final class CameraSettingsActivity extends Activity {
    private static final String[] JPEG_LABELS = {"High (95%)", "Medium (85%)", "Low (72%)"};
    private static final int[] JPEG_VALS = {CameraPrefs.JPEG_HIGH, CameraPrefs.JPEG_MED, CameraPrefs.JPEG_LOW};
    private static final String[] VOL_LABELS = {"Shutter", "Zoom", "System volume"};

    private CameraTheme mTheme;
    private CameraPrefs mPrefs;
    private LinearLayout mList;
    private int mCamId;
    private boolean mThemeReg;

    private final List<String> mPicSizeKeys = new ArrayList<String>();
    private final List<String> mPicSizeLabels = new ArrayList<String>();
    private final List<CameraController.VideoQualityOpt> mVidOpts = new ArrayList<CameraController.VideoQualityOpt>();
    private final List<String> mVidQualLabels = new ArrayList<String>();

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mTheme.refresh(c, i);
            rebuild();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mTheme = new CameraTheme(this);
        mPrefs = new CameraPrefs(this);
        mCamId = getIntent().getIntExtra("camera_id", mPrefs.cameraId());
        probeSizes();
        buildShell();
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mThemeReg) {
            registerReceiver(mThemeRx, new IntentFilter(CameraTheme.ACTION_THEME));
            mThemeReg = true;
        }
        mTheme.refresh(this, null);
        rebuild();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mThemeReg) {
            try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {}
            mThemeReg = false;
        }
    }

    @Override
    public void finish() {
        super.finish();
        if (mTheme.animScale > 0f) overridePendingTransition(0, android.R.anim.slide_out_right);
    }

    private void probeSizes() {
        mPicSizeKeys.clear();
        mPicSizeLabels.clear();
        mVidOpts.clear();
        mVidQualLabels.clear();

        // Probe picture sizes & video qualities safely using shared CameraController helpers
        Camera cam = null;
        Camera.Parameters p = null;
        try {
            cam = Camera.open(mCamId);
            p = cam.getParameters();
            List<Camera.Size> sizes = p.getSupportedPictureSizes();
            if (sizes != null) {
                List<Camera.Size> filtered = new ArrayList<Camera.Size>();
                Set<String> seen = new HashSet<String>();
                for (Camera.Size s : sizes) {
                    if (s == null || s.width < 160 || s.height < 120) continue;
                    String k = s.width + "x" + s.height;
                    if (seen.add(k)) filtered.add(s);
                }
                Collections.sort(filtered, new Comparator<Camera.Size>() {
                    @Override public int compare(Camera.Size a, Camera.Size b) {
                        return (b.width * b.height) - (a.width * a.height);
                    }
                });
                for (Camera.Size s : filtered) {
                    mPicSizeKeys.add(s.width + "x" + s.height);
                    mPicSizeLabels.add(CameraController.formatPhotoSizeLabel(s.width, s.height, false));
                }
            }
            mVidOpts.addAll(CameraController.probeVideoQualities(mCamId, p));
        } catch (Throwable ignored) {
            if (mVidOpts.isEmpty()) {
                mVidOpts.addAll(CameraController.probeVideoQualities(mCamId, null));
            }
        } finally {
            if (cam != null) try { cam.release(); } catch (Throwable ignored) {}
        }

        for (CameraController.VideoQualityOpt o : mVidOpts) {
            mVidQualLabels.add(o.label);
        }
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(CameraTheme.WINDOW);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(6, CameraTheme.STATUS_PAD + 4, 10, 8);
        ImageView back = mTheme.icon(this, R.drawable.ic_back, CameraTheme.INK);
        back.setPadding(5, 5, 5, 5);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        hdr.addView(back, new LinearLayout.LayoutParams(28, 28));
        TextView title = mTheme.label(this, "Camera settings", 14f, CameraTheme.INK, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = 6;
        hdr.addView(title, tlp);
        root.addView(hdr);

        ScrollView sv = new ScrollView(this);
        mList = new LinearLayout(this);
        mList.setOrientation(LinearLayout.VERTICAL);
        mList.setPadding(8, 2, 8, 18);
        sv.addView(mList);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void rebuild() {
        mList.removeAllViews();

        // Photo
        addSection("Photo");
        String curPic = mPrefs.pictureSize(mCamId);
        final int picSel = Math.max(0, mPicSizeKeys.indexOf(curPic));
        String picSummary = mPicSizeLabels.isEmpty() ? "Auto"
                : (curPic.length() == 0 ? ("Auto (" + mPicSizeLabels.get(0) + ")")
                : mPicSizeLabels.get(picSel));
        addChoiceRow("Photo resolution", picSummary, 0, 2, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mPicSizeLabels.isEmpty()) return;
                mTheme.showChoiceDialog(CameraSettingsActivity.this, "Photo resolution",
                        mPicSizeLabels.toArray(new String[0]), picSel, new CameraTheme.IntCb() {
                            @Override public void onSelect(int idx) {
                                mPrefs.setPictureSize(mCamId, mPicSizeKeys.get(idx));
                                rebuild();
                            }
                        });
            }
        });

        int qSel = 0;
        for (int i = 0; i < JPEG_VALS.length; i++) if (JPEG_VALS[i] == mPrefs.jpegQuality()) qSel = i;
        final int fqSel = qSel;
        addChoiceRow("JPEG quality", JPEG_LABELS[qSel], 1, 2, new View.OnClickListener() {
            @Override public void onClick(View v) {
                mTheme.showChoiceDialog(CameraSettingsActivity.this, "JPEG quality",
                        JPEG_LABELS, fqSel, new CameraTheme.IntCb() {
                            @Override public void onSelect(int idx) {
                                mPrefs.setJpegQuality(JPEG_VALS[idx]);
                                rebuild();
                            }
                        });
            }
        });

        // Video
        addSection("Video");
        String vSizeCur = mPrefs.videoSize(mCamId);
        int vCur = mPrefs.videoQuality(mCamId);
        int foundVid = 0;
        for (int i = 0; i < mVidOpts.size(); i++) {
            CameraController.VideoQualityOpt o = mVidOpts.get(i);
            if (vSizeCur.length() > 0 && (o.width + "x" + o.height).equals(vSizeCur)) {
                foundVid = i;
                break;
            }
            if (vSizeCur.length() == 0 && o.profile >= 0 && o.profile == vCur) {
                foundVid = i;
            }
        }
        final int vidSel = foundVid;
        String vidSummary = mVidQualLabels.isEmpty() ? "Default"
                : mVidQualLabels.get(vidSel);
        addChoiceRow("Video quality", vidSummary, 0, 1, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mVidQualLabels.isEmpty()) return;
                mTheme.showChoiceDialog(CameraSettingsActivity.this, "Video quality",
                        mVidQualLabels.toArray(new String[0]), vidSel, new CameraTheme.IntCb() {
                            @Override public void onSelect(int idx) {
                                CameraController.VideoQualityOpt o = mVidOpts.get(idx);
                                mPrefs.setVideoSize(mCamId, o.width + "x" + o.height);
                                if (o.profile >= 0) mPrefs.setVideoQuality(mCamId, o.profile);
                                rebuild();
                            }
                        });
            }
        });

        // Controls & sound
        addSection("Controls & sound");
        addSwitchRow("Shutter sound", "Play capture click when taking photos",
                mPrefs.shutterSound(), 0, 3, new SwitchCb() {
                    @Override public void onToggle(boolean on) { mPrefs.setShutterSound(on); }
                });
        final int volSel = Math.max(0, Math.min(2, mPrefs.volumeAction()));
        addChoiceRow("Volume keys action", VOL_LABELS[volSel], 1, 3, new View.OnClickListener() {
            @Override public void onClick(View v) {
                mTheme.showChoiceDialog(CameraSettingsActivity.this, "Volume keys action",
                        VOL_LABELS, volSel, new CameraTheme.IntCb() {
                            @Override public void onSelect(int idx) {
                                mPrefs.setVolumeAction(idx);
                                rebuild();
                            }
                        });
            }
        });
        addSwitchRow("Keep screen bright", "Raise brightness while camera is open",
                mPrefs.keepBright(), 2, 3, new SwitchCb() {
                    @Override public void onToggle(boolean on) { mPrefs.setKeepBright(on); }
                });

        // Storage & location
        addSection("Storage & location");
        addSwitchRow("Save location (GPS)", "Tag photos and videos with GPS coordinates",
                mPrefs.saveLocation(), 0, 3, new SwitchCb() {
                    @Override public void onToggle(boolean on) { mPrefs.setSaveLocation(on); }
                });
        int count = CameraController.countDcimFiles();
        addChoiceRow("Save folder", "/sdcard/DCIM/Camera (" + count + " items)", 1, 3, null);
        addChoiceRow("Reset camera settings", "Restore all defaults", 2, 3, new View.OnClickListener() {
            @Override public void onClick(View v) {
                mTheme.showConfirmDialog(CameraSettingsActivity.this,
                        "Reset camera settings?",
                        "Timer, grid, flash, resolution, and controls will return to defaults.",
                        "Reset", true, new Runnable() {
                            @Override public void run() {
                                mPrefs.resetDefaults();
                                Toast.makeText(CameraSettingsActivity.this,
                                        "Camera settings reset", Toast.LENGTH_SHORT).show();
                                rebuild();
                            }
                        });
            }
        });
    }

    private interface SwitchCb { void onToggle(boolean on); }

    private void addSection(String title) {
        TextView tv = mTheme.label(this, title, 9.5f, mTheme.accent, true);
        tv.setPadding(6, 10, 6, 4);
        mList.addView(tv);
    }

    private void addChoiceRow(String title, String sub, int pos, int count, View.OnClickListener clk) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(12, 9, 12, 9);
        row.setBackground(CameraTheme.groupedCardBg(CameraTheme.CARD, pos, count, 14f, 3f));
        row.addView(mTheme.label(this, title, 11f, CameraTheme.INK, false));
        TextView s = mTheme.label(this, sub, 9.2f, CameraTheme.INK2, false);
        s.setPadding(0, 2, 0, 0);
        row.addView(s);
        if (clk != null) row.setOnClickListener(clk);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 2;
        mList.addView(row, lp);
    }

    private void addSwitchRow(String title, String sub, boolean checked, int pos, int count, final SwitchCb cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(12, 8, 10, 8);
        row.setBackground(CameraTheme.groupedCardBg(CameraTheme.CARD, pos, count, 14f, 3f));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(mTheme.label(this, title, 10.8f, CameraTheme.INK, false));
        TextView s = mTheme.label(this, sub, 8.8f, CameraTheme.INK2, false);
        s.setPadding(0, 2, 0, 0);
        textCol.addView(s);
        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final CameraTheme.M3Switch sw = new CameraTheme.M3Switch(this, checked);
        sw.sync(mTheme.accent, mTheme.accentOn, mTheme.animScale);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(38, 22);
        slp.leftMargin = 8;
        row.addView(sw, slp);

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                cb.onToggle(next);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 2;
        mList.addView(row, lp);
    }
}
