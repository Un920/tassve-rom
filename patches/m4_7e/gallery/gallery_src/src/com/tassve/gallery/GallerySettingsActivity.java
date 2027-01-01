package com.tassve.gallery;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Native Material 3 grouped-card Gallery Settings (zero Holo dialogs).
 */
public final class GallerySettingsActivity extends Activity {
    private static final String[] SORT_LABELS = {"Newest first", "Oldest first", "Name (A-Z)", "Size (largest)"};
    private static final String[] BG_LABELS = {"OLED Black", "Theme Surface"};
    private static final String[] COL_LABELS = {"2 columns", "3 columns", "4 columns"};

    private GalleryTheme mTheme;
    private GalleryPrefs mPrefs;
    private LinearLayout mList;
    private boolean mReg = false;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mTheme.refresh(c, i);
            rebuild();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mTheme = new GalleryTheme(this);
        mPrefs = new GalleryPrefs(this);
        buildShell();
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) {
            registerReceiver(mThemeRx, new IntentFilter(GalleryTheme.ACTION_THEME));
            mReg = true;
        }
        mTheme.refresh(this, null);
        rebuild();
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
    public void finish() {
        super.finish();
        if (mTheme.animScale > 0f) overridePendingTransition(0, android.R.anim.slide_out_right);
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(GalleryTheme.WINDOW);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(6, GalleryTheme.STATUS_PAD + 4, 10, 8);
        ImageView back = mTheme.icon(this, R.drawable.ic_back, GalleryTheme.INK);
        back.setPadding(5, 5, 5, 5);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        hdr.addView(back, new LinearLayout.LayoutParams(28, 28));
        TextView title = mTheme.label(this, "Gallery settings", 14f, GalleryTheme.INK, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = 6;
        hdr.addView(title, tlp);
        root.addView(hdr);

        ScrollView sv = new ScrollView(this);
        mList = new LinearLayout(this);
        mList.setOrientation(LinearLayout.VERTICAL);
        mList.setPadding(8, 2, 8, 16);
        sv.addView(mList);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void rebuild() {
        mList.removeAllViews();
        addSection("Display");
        addChoiceRow("Grid columns", mPrefs.gridColumns() + " columns", 0, 3, new View.OnClickListener() {
            @Override public void onClick(View v) {
                mTheme.showChoiceDialog(GallerySettingsActivity.this, "Grid columns",
                        COL_LABELS, mPrefs.gridColumns() - 2, new GalleryTheme.IntCb() {
                            @Override public void onSelect(int idx) {
                                mPrefs.setGridColumns(idx + 2);
                                setResult(RESULT_OK);
                                rebuild();
                            }
                        });
            }
        });
        addChoiceRow("Sort order", SORT_LABELS[Math.max(0, Math.min(3, mPrefs.sortOrder()))], 1, 3,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mTheme.showChoiceDialog(GallerySettingsActivity.this, "Sort order",
                                SORT_LABELS, mPrefs.sortOrder(), new GalleryTheme.IntCb() {
                                    @Override public void onSelect(int idx) {
                                        mPrefs.setSortOrder(idx);
                                        setResult(RESULT_OK);
                                        rebuild();
                                    }
                                });
                    }
                });
        addChoiceRow("Viewer background", BG_LABELS[Math.max(0, Math.min(1, mPrefs.viewerBg()))], 2, 3,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mTheme.showChoiceDialog(GallerySettingsActivity.this, "Viewer background",
                                BG_LABELS, mPrefs.viewerBg(), new GalleryTheme.IntCb() {
                                    @Override public void onSelect(int idx) {
                                        mPrefs.setViewerBg(idx);
                                        setResult(RESULT_OK);
                                        rebuild();
                                    }
                                });
                    }
                });

        addSection("Library & video");
        addSwitchRow("Trash (Recycle Bin)", "Keep deleted items before permanent removal",
                mPrefs.trashEnabled(), 0, 3, new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        mPrefs.setTrashEnabled(on);
                        setResult(RESULT_OK);
                    }
                });
        addSwitchRow("Auto-play videos", "Start playback when opening a video",
                mPrefs.videoAutoPlay(), 1, 3, new SwitchCb() {
                    @Override public void onToggle(boolean on) { mPrefs.setVideoAutoPlay(on); }
                });
        addSwitchRow("Mute videos by default", "Start videos silently until unmuted",
                mPrefs.videoMuteDefault(), 2, 3, new SwitchCb() {
                    @Override public void onToggle(boolean on) { mPrefs.setVideoMuteDefault(on); }
                });

        addSection("Storage & privacy");
        int hCount = mPrefs.hiddenFolders().size();
        addChoiceRow("Hidden folders", hCount == 0 ? "None hidden" : (hCount + " hidden"), 0, 2,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { manageHiddenFolders(); }
                });
        int kb = ThumbCache.get(this).sizeKb();
        addChoiceRow("Clear thumbnail cache", kb + " KB in memory", 1, 2,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ThumbCache.get(GallerySettingsActivity.this).clear();
                        Toast.makeText(GallerySettingsActivity.this, "Cache cleared", Toast.LENGTH_SHORT).show();
                        rebuild();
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
        row.setBackground(GalleryTheme.groupedCardBg(GalleryTheme.CARD, pos, count, 14f, 3f));
        row.addView(mTheme.label(this, title, 11f, GalleryTheme.INK, false));
        TextView s = mTheme.label(this, sub, 9.2f, GalleryTheme.INK2, false);
        s.setPadding(0, 2, 0, 0);
        row.addView(s);
        row.setOnClickListener(clk);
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
        row.setBackground(GalleryTheme.groupedCardBg(GalleryTheme.CARD, pos, count, 14f, 3f));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(mTheme.label(this, title, 10.8f, GalleryTheme.INK, false));
        TextView s = mTheme.label(this, sub, 8.8f, GalleryTheme.INK2, false);
        s.setPadding(0, 2, 0, 0);
        textCol.addView(s);
        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final GalleryTheme.M3Switch sw = new GalleryTheme.M3Switch(this, checked);
        sw.sync(mTheme.accent, mTheme.accentOn, mTheme.animScale);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(36, 20);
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

    private void manageHiddenFolders() {
        Set<String> hidden = mPrefs.hiddenFolders();
        final List<String> list = new ArrayList<String>(hidden);
        if (list.isEmpty()) {
            Toast.makeText(this, "Long-press an album to hide it", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            labels[i] = "Unhide: " + new File(list.get(i)).getName();
        }
        mTheme.showChoiceDialog(this, "Hidden folders", labels, -1, new GalleryTheme.IntCb() {
            @Override public void onSelect(int idx) {
                mPrefs.unhideFolder(list.get(idx));
                setResult(RESULT_OK);
                Toast.makeText(GallerySettingsActivity.this, "Folder restored", Toast.LENGTH_SHORT).show();
                rebuild();
            }
        });
    }
}
