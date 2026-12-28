package com.tassve.files;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * TassVE Files — Lean Material 3 Pixel file manager (zero deps, API 19, 240x320).
 * Home: 2x3 category grid (live counts) + Internal/SD storage usage bars.
 * Browser: breadcrumbs, file rows, Open/Copy/Move/Rename/New Folder/Delete/Details/Share,
 * plus GET_CONTENT / PICK picker mode.
 */
public final class FilesActivity extends Activity {
    private static final int MODE_HOME = 0;
    private static final int MODE_DIR = 1;
    private static final int MODE_CAT = 2;

    private final M3 mTheme = new M3();
    private Typeface mBold;
    private Typeface mNorm;
    private boolean mRegistered;
    private boolean mPickerMode;

    private int mMode = MODE_HOME;
    private File mRootDir;
    private File mCurDir;
    private String mCurCat = "";
    private String mSearch = "";

    private File mClipFile;
    private boolean mClipMove;

    private LinearLayout mRoot;
    private LinearLayout mTopBar;
    private LinearLayout mSearchPill;
    private EditText mSearchInput;
    private ImageView mBackBtn;
    private ImageView mNewFolderBtn;
    private ImageView mSearchIcon;
    private HorizontalScrollView mCrumbScroll;
    private LinearLayout mCrumbRow;
    private LinearLayout mPasteBar;
    private TextView mPasteLabel;
    private TextView mPasteBtn;
    private LinearLayout mContent;
    private ScrollView mScroll;

    private final SimpleDateFormat mDateFmt = new SimpleDateFormat("MMM d", Locale.US);

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mTheme.load(context, intent);
            render();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        mTheme.load(this, null);

        String act = getIntent() != null ? getIntent().getAction() : "";
        mPickerMode = Intent.ACTION_GET_CONTENT.equals(act) || Intent.ACTION_PICK.equals(act);

        mRootDir = Environment.getExternalStorageDirectory();
        if (mRootDir == null || !mRootDir.exists()) mRootDir = new File("/sdcard");
        mCurDir = mRootDir;

        buildShell();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mRegistered) {
            registerReceiver(mThemeRx, new IntentFilter(M3.ACTION_THEME));
            mRegistered = true;
        }
        mTheme.load(this, null);
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mRegistered) {
            try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {}
            mRegistered = false;
        }
    }

    @Override
    public void onBackPressed() {
        if (mSearch.length() > 0) {
            mSearch = "";
            mSearchInput.setText("");
            render();
            return;
        }
        if (mMode == MODE_DIR) {
            File p = mCurDir.getParentFile();
            if (p != null && p.canRead() && !mCurDir.equals(mRootDir) && !mCurDir.getAbsolutePath().equals("/")) {
                mCurDir = p;
                render();
                return;
            }
            mMode = MODE_HOME;
            render();
            return;
        }
        if (mMode == MODE_CAT) {
            mMode = MODE_HOME;
            render();
            return;
        }
        super.onBackPressed();
    }

    private void buildShell() {
        mRoot = new LinearLayout(this);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        mRoot.setBackgroundColor(M3.WINDOW);
        mRoot.setPadding(0, M3.statusBarPx(this), 0, 0);

        // Top app bar with M3 search pill
        mTopBar = new LinearLayout(this);
        mTopBar.setOrientation(LinearLayout.HORIZONTAL);
        mTopBar.setGravity(Gravity.CENTER_VERTICAL);
        mTopBar.setPadding(8, 6, 8, 5);

        mBackBtn = makeIconBtn(R.drawable.ic_back, 26, new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        mTopBar.addView(mBackBtn, new LinearLayout.LayoutParams(24, 24));

        mSearchPill = new LinearLayout(this);
        mSearchPill.setOrientation(LinearLayout.HORIZONTAL);
        mSearchPill.setGravity(Gravity.CENTER_VERTICAL);
        mSearchPill.setPadding(8, 0, 6, 0);

        mSearchIcon = new ImageView(this);
        mSearchIcon.setImageResource(R.drawable.ic_search);
        mSearchIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mSearchPill.addView(mSearchIcon, new LinearLayout.LayoutParams(13, 13));

        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true);
        mSearchInput.setBackground(null);
        mSearchInput.setHint(mPickerMode ? "Pick a file..." : "Search files");
        mSearchInput.setHintTextColor(M3.HINT);
        mSearchInput.setTextColor(M3.INK);
        mSearchInput.setTypeface(mNorm);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mSearchInput.setPadding(6, 0, 4, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s != null ? s.toString().trim() : "";
                if (!q.equals(mSearch)) {
                    mSearch = q;
                    renderContentOnly();
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchPill.addView(mSearchInput, new LinearLayout.LayoutParams(0, 26, 1f));

        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, 28, 1f);
        spLp.leftMargin = 4;
        spLp.rightMargin = 4;
        mTopBar.addView(mSearchPill, spLp);

        mNewFolderBtn = makeIconBtn(R.drawable.ic_new_folder, 26, new View.OnClickListener() {
            @Override public void onClick(View v) { showNewFolderDialog(); }
        });
        mTopBar.addView(mNewFolderBtn, new LinearLayout.LayoutParams(24, 24));
        mRoot.addView(mTopBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Breadcrumb bar
        mCrumbScroll = new HorizontalScrollView(this);
        mCrumbScroll.setHorizontalScrollBarEnabled(false);
        mCrumbRow = new LinearLayout(this);
        mCrumbRow.setOrientation(LinearLayout.HORIZONTAL);
        mCrumbRow.setGravity(Gravity.CENTER_VERTICAL);
        mCrumbRow.setPadding(10, 0, 10, 4);
        mCrumbScroll.addView(mCrumbRow);
        mRoot.addView(mCrumbScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Clipboard paste bar (for Copy / Move)
        mPasteBar = new LinearLayout(this);
        mPasteBar.setOrientation(LinearLayout.HORIZONTAL);
        mPasteBar.setGravity(Gravity.CENTER_VERTICAL);
        mPasteBar.setPadding(10, 4, 8, 4);
        mPasteLabel = new TextView(this);
        mPasteLabel.setTypeface(mNorm);
        mPasteLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        mPasteLabel.setTextColor(M3.INK);
        mPasteLabel.setSingleLine(true);
        mPasteLabel.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        mPasteBar.addView(mPasteLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mPasteBtn = makePill("Paste", true, new View.OnClickListener() {
            @Override public void onClick(View v) { doPaste(); }
        });
        mPasteBar.addView(mPasteBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 22));

        ImageView cancelClip = makeIconBtn(R.drawable.ic_close, 20, new View.OnClickListener() {
            @Override public void onClick(View v) { mClipFile = null; render(); }
        });
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(20, 20);
        ccLp.leftMargin = 4;
        mPasteBar.addView(cancelClip, ccLp);
        mRoot.addView(mPasteBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mContent = new LinearLayout(this);
        mContent.setOrientation(LinearLayout.VERTICAL);
        mContent.setPadding(8, 2, 8, 12);
        mScroll.addView(mContent);
        mRoot.addView(mScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(mRoot);
    }

    private void render() {
        mSearchPill.setBackground(M3.round(M3.CARD, 14f, M3.OUTLINE, 1));
        M3.tint(mSearchIcon, M3.INK2);
        M3.tint(mBackBtn, mMode == MODE_HOME ? M3.HINT : M3.INK);
        mBackBtn.setVisibility(mMode == MODE_HOME ? View.GONE : View.VISIBLE);
        M3.tint(mNewFolderBtn, mTheme.accent);
        mNewFolderBtn.setVisibility(mMode == MODE_DIR ? View.VISIBLE : View.GONE);

        if (mClipFile != null && mMode == MODE_DIR) {
            mPasteBar.setVisibility(View.VISIBLE);
            mPasteBar.setBackgroundColor(mTheme.container());
            mPasteLabel.setText((mClipMove ? "Move: " : "Copy: ") + mClipFile.getName());
            mPasteBtn.setBackground(M3.round(mTheme.accent, 11f, 0, 0));
            mPasteBtn.setTextColor(mTheme.accentOn);
        } else {
            mPasteBar.setVisibility(View.GONE);
        }

        renderBreadcrumbs();
        renderContentOnly();
    }

    private void renderBreadcrumbs() {
        mCrumbRow.removeAllViews();
        if (mMode == MODE_HOME) {
            mCrumbScroll.setVisibility(View.GONE);
            return;
        }
        mCrumbScroll.setVisibility(View.VISIBLE);
        addCrumb("Files", false, new View.OnClickListener() {
            @Override public void onClick(View v) { mMode = MODE_HOME; render(); }
        });
        if (mMode == MODE_CAT) {
            addCrumbSep();
            addCrumb(mCurCat, true, null);
            return;
        }
        String rootPath = mRootDir.getAbsolutePath();
        String curPath = mCurDir.getAbsolutePath();
        if (curPath.startsWith(rootPath)) {
            addCrumbSep();
            addCrumb("SD Card", curPath.equals(rootPath), new View.OnClickListener() {
                @Override public void onClick(View v) { mCurDir = mRootDir; render(); }
            });
            String rel = curPath.substring(rootPath.length());
            if (rel.startsWith("/")) rel = rel.substring(1);
            if (rel.length() > 0) {
                String[] parts = rel.split("/");
                String acc = rootPath;
                for (int i = 0; i < parts.length; i++) {
                    acc = acc + "/" + parts[i];
                    final File target = new File(acc);
                    addCrumbSep();
                    addCrumb(parts[i], i == parts.length - 1, new View.OnClickListener() {
                        @Override public void onClick(View v) { mCurDir = target; render(); }
                    });
                }
            }
        } else {
            addCrumbSep();
            addCrumb(curPath, true, null);
        }
        mCrumbScroll.post(new Runnable() {
            @Override public void run() { mCrumbScroll.fullScroll(View.FOCUS_RIGHT); }
        });
    }

    private void addCrumb(String txt, boolean active, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTypeface(active ? mBold : mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        tv.setTextColor(active ? mTheme.accent : M3.INK2);
        tv.setPadding(3, 2, 3, 2);
        if (click != null) tv.setOnClickListener(click);
        mCrumbRow.addView(tv);
    }

    private void addCrumbSep() {
        TextView tv = new TextView(this);
        tv.setText("/");
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        tv.setTextColor(M3.HINT);
        tv.setPadding(1, 2, 1, 2);
        mCrumbRow.addView(tv);
    }

    private void renderContentOnly() {
        mContent.removeAllViews();
        if (mMode == MODE_HOME && mSearch.length() == 0) {
            renderHome();
        } else if (mMode == MODE_CAT) {
            renderFileList(queryCategoryFiles(mCurCat));
        } else if (mMode == MODE_DIR) {
            File[] arr = mCurDir.listFiles();
            List<File> list = new ArrayList<File>();
            if (arr != null) list.addAll(Arrays.asList(arr));
            renderFileList(list);
        } else {
            // Search across storage
            List<File> found = new ArrayList<File>();
            searchRecursive(mRootDir, mSearch.toLowerCase(Locale.US), found, 0);
            renderFileList(found);
        }
        mScroll.scrollTo(0, 0);
    }

    private void renderHome() {
        TextView h = new TextView(this);
        h.setText("Categories");
        h.setTypeface(mBold);
        h.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        h.setTextColor(M3.INK2);
        h.setPadding(4, 2, 0, 5);
        mContent.addView(h);

        String[][] cats = new String[][] {
                { "Downloads", String.valueOf(countCategory("Downloads")), "0xFF5FA8FF" },
                { "Images", String.valueOf(countCategory("Images")), "0xFFF5A97F" },
                { "Videos", String.valueOf(countCategory("Videos")), "0xFFF28FAD" },
                { "Audio", String.valueOf(countCategory("Audio")), "0xFFB4BEFE" },
                { "Documents", String.valueOf(countCategory("Documents")), "0xFF8BD5CA" },
                { "APKs", String.valueOf(countCategory("APKs")), "0xFFA6DA95" }
        };
        int[] catIcons = new int[] {
                R.drawable.ic_downloads, R.drawable.ic_image, R.drawable.ic_video,
                R.drawable.ic_audio, R.drawable.ic_doc, R.drawable.ic_apk
        };

        // 2x3 rounded card grid
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 48);
            rlp.bottomMargin = 5;
            for (int c = 0; c < 2; c++) {
                int idx = r * 2 + c;
                final String catName = cats[idx][0];
                String cnt = cats[idx][1];
                int badgeColor = (int) Long.parseLong(cats[idx][2].substring(2), 16) | 0xFF000000;

                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(8, 6, 6, 6);
                card.setBackground(M3.selector(M3.CARD, M3.PILL, 12f));
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mCurCat = catName;
                        mMode = MODE_CAT;
                        render();
                    }
                });

                FrameLayout badge = new FrameLayout(this);
                badge.setBackground(M3.oval(M3.mix(M3.CARD, badgeColor, 0.25f)));
                ImageView iv = new ImageView(this);
                iv.setImageResource(catIcons[idx]);
                M3.tint(iv, badgeColor);
                badge.addView(iv, new FrameLayout.LayoutParams(14, 14, Gravity.CENTER));
                card.addView(badge, new LinearLayout.LayoutParams(26, 26));

                LinearLayout tc = new LinearLayout(this);
                tc.setOrientation(LinearLayout.VERTICAL);
                tc.setPadding(7, 0, 0, 0);
                TextView t1 = new TextView(this);
                t1.setText(catName);
                t1.setTypeface(mBold);
                t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
                t1.setTextColor(M3.INK);
                t1.setSingleLine(true);
                tc.addView(t1);
                TextView t2 = new TextView(this);
                t2.setText(cnt + (cnt.equals("1") ? " item" : " items"));
                t2.setTypeface(mNorm);
                t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
                t2.setTextColor(M3.INK2);
                tc.addView(t2);
                card.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c == 0) clp.rightMargin = 5;
                row.addView(card, clp);
            }
            mContent.addView(row, rlp);
        }

        // Storage Card (Internal + SD Card live bars)
        TextView sh = new TextView(this);
        sh.setText("Storage");
        sh.setTypeface(mBold);
        sh.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        sh.setTextColor(M3.INK2);
        sh.setPadding(4, 4, 0, 5);
        mContent.addView(sh);

        mContent.addView(buildStorageCard("Internal storage", Environment.getDataDirectory(), new View.OnClickListener() {
            @Override public void onClick(View v) { mCurDir = mRootDir; mMode = MODE_DIR; render(); }
        }));

        View gap = new View(this);
        mContent.addView(gap, new LinearLayout.LayoutParams(1, 5));

        mContent.addView(buildStorageCard("SD Card", mRootDir, new View.OnClickListener() {
            @Override public void onClick(View v) { mCurDir = mRootDir; mMode = MODE_DIR; render(); }
        }));
    }

    @SuppressWarnings("deprecation")
    private View buildStorageCard(String title, File path, View.OnClickListener click) {
        long totalMb = 0, usedMb = 0;
        try {
            StatFs sf = new StatFs(path.getAbsolutePath());
            long bs = sf.getBlockSize();
            long tot = sf.getBlockCount() * bs;
            long avail = sf.getAvailableBlocks() * bs;
            totalMb = tot / (1024L * 1024L);
            usedMb = (tot - avail) / (1024L * 1024L);
        } catch (Throwable ignored) {}
        float frac = totalMb > 0 ? Math.max(0.03f, Math.min(1f, usedMb / (float) totalMb)) : 0f;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(10, 8, 10, 9);
        card.setBackground(M3.selector(M3.CARD, M3.PILL, 12f));
        card.setOnClickListener(click);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_storage);
        M3.tint(ic, mTheme.accent);
        top.addView(ic, new LinearLayout.LayoutParams(16, 16));

        TextView ttl = new TextView(this);
        ttl.setText(title);
        ttl.setTypeface(mBold);
        ttl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.8f);
        ttl.setTextColor(M3.INK);
        ttl.setPadding(7, 0, 0, 0);
        top.addView(ttl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView info = new TextView(this);
        info.setText(usedMb + " / " + totalMb + " MB");
        info.setTypeface(mNorm);
        info.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        info.setTextColor(M3.INK2);
        top.addView(info);
        card.addView(top);

        // Capsule progress bar
        FrameLayout track = new FrameLayout(this);
        track.setBackground(M3.round(M3.PILL, 3f, 0, 0));
        View fill = new View(this);
        fill.setBackground(M3.round(mTheme.accent, 3f, 0, 0));
        final float fFrac = frac;
        final FrameLayout fTrack = track;
        final View fFill = fill;
        track.post(new Runnable() {
            @Override public void run() {
                int w = Math.max(6, Math.round(fTrack.getWidth() * fFrac));
                fFill.setLayoutParams(new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        });
        track.addView(fill, new FrameLayout.LayoutParams(24, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 5);
        tlp.topMargin = 7;
        card.addView(track, tlp);

        return card;
    }

    private void renderFileList(List<File> files) {
        String q = mSearch.toLowerCase(Locale.US);
        List<File> shown = new ArrayList<File>();
        for (File f : files) {
            if (f == null || f.getName().startsWith(".")) continue;
            if (q.length() == 0 || f.getName().toLowerCase(Locale.US).contains(q)) {
                shown.add(f);
            }
        }
        Collections.sort(shown, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        if (shown.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No files here");
            empty.setTypeface(mNorm);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
            empty.setTextColor(M3.HINT);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(12, 48, 12, 48);
            mContent.addView(empty);
            return;
        }

        for (final File f : shown) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(8, 6, 4, 6);
            row.setBackground(M3.selector(M3.CARD, M3.PILL, 10f));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onOpenItem(f); }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { showItemMenu(f); return true; }
            });

            FrameLayout badge = new FrameLayout(this);
            int bc = badgeColorFor(f);
            badge.setBackground(M3.oval(M3.mix(M3.CARD, bc, 0.24f)));
            ImageView ic = new ImageView(this);
            ic.setImageResource(iconFor(f));
            M3.tint(ic, bc);
            badge.addView(ic, new FrameLayout.LayoutParams(14, 14, Gravity.CENTER));
            row.addView(badge, new LinearLayout.LayoutParams(26, 26));

            LinearLayout tc = new LinearLayout(this);
            tc.setOrientation(LinearLayout.VERTICAL);
            tc.setPadding(8, 0, 4, 0);
            TextView name = new TextView(this);
            name.setText(f.getName());
            name.setTypeface(mBold);
            name.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            name.setTextColor(M3.INK);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            tc.addView(name);

            String meta = (f.isDirectory() ? "Folder" : formatSize(f.length()))
                    + " · " + mDateFmt.format(new Date(f.lastModified()));
            TextView sub = new TextView(this);
            sub.setText(meta);
            sub.setTypeface(mNorm);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
            sub.setTextColor(M3.INK2);
            tc.addView(sub);
            row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            ImageView more = makeIconBtn(R.drawable.ic_more, 24, new View.OnClickListener() {
                @Override public void onClick(View v) { showItemMenu(f); }
            });
            M3.tint(more, M3.INK2);
            row.addView(more, new LinearLayout.LayoutParams(22, 24));

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = 4;
            mContent.addView(row, rlp);
        }
    }

    private void onOpenItem(File f) {
        if (f.isDirectory()) {
            mCurDir = f;
            mMode = MODE_DIR;
            mSearch = "";
            mSearchInput.setText("");
            render();
            return;
        }
        if (mPickerMode) {
            Intent res = new Intent();
            res.setData(Uri.fromFile(f));
            setResult(RESULT_OK, res);
            finish();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.fromFile(f), mimeFor(f.getName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable e) {
            Toast.makeText(this, "No app to open file", Toast.LENGTH_SHORT).show();
        }
    }

    private void showItemMenu(final File f) {
        String[] opts = f.isDirectory()
                ? new String[] { "Open", "Copy", "Move", "Rename", "Details", "Delete" }
                : new String[] { "Open", "Share", "Copy", "Move", "Rename", "Details", "Delete" };
        new AlertDialog.Builder(this)
                .setTitle(f.getName())
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String choice = opts[which];
                        if ("Open".equals(choice)) onOpenItem(f);
                        else if ("Share".equals(choice)) shareFile(f);
                        else if ("Copy".equals(choice)) { mClipFile = f; mClipMove = false; toast("Copied — pick folder & Paste"); render(); }
                        else if ("Move".equals(choice)) { mClipFile = f; mClipMove = true; toast("Ready to move — pick folder & Paste"); render(); }
                        else if ("Rename".equals(choice)) showRenameDialog(f);
                        else if ("Details".equals(choice)) showDetails(f);
                        else if ("Delete".equals(choice)) confirmDelete(f);
                    }
                }).show();
    }

    private void shareFile(File f) {
        try {
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType(mimeFor(f.getName()));
            s.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
            startActivity(Intent.createChooser(s, "Share " + f.getName()));
        } catch (Throwable e) {
            toast("Unable to share");
        }
    }

    private void showNewFolderDialog() {
        final EditText et = new EditText(this);
        et.setHint("Folder name");
        et.setSingleLine(true);
        et.setTextColor(M3.INK);
        new AlertDialog.Builder(this)
                .setTitle("New folder")
                .setView(et)
                .setPositiveButton("Create", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = et.getText().toString().trim();
                        if (n.length() == 0) return;
                        File nf = new File(mCurDir, n);
                        toast(nf.mkdirs() ? "Folder created" : "Could not create");
                        render();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRenameDialog(final File f) {
        final EditText et = new EditText(this);
        et.setText(f.getName());
        et.setSingleLine(true);
        et.setTextColor(M3.INK);
        new AlertDialog.Builder(this)
                .setTitle("Rename")
                .setView(et)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = et.getText().toString().trim();
                        if (n.length() == 0) return;
                        File nf = new File(f.getParentFile(), n);
                        toast(f.renameTo(nf) ? "Renamed" : "Rename failed");
                        render();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(final File f) {
        new AlertDialog.Builder(this)
                .setTitle("Delete?")
                .setMessage("Delete \"" + f.getName() + "\" permanently?")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        boolean ok = deleteRec(f);
                        toast(ok ? "Deleted" : "Delete failed");
                        render();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showDetails(File f) {
        String perm = (f.canRead() ? "r" : "-") + (f.canWrite() ? "w" : "-") + (f.canExecute() ? "x" : "-");
        String msg = "Path: " + f.getAbsolutePath()
                + "\nType: " + (f.isDirectory() ? "Folder" : mimeFor(f.getName()))
                + "\nSize: " + (f.isDirectory() ? "Folder" : formatSize(f.length()))
                + "\nPerms: " + perm
                + "\nModified: " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(f.lastModified()));
        new AlertDialog.Builder(this)
                .setTitle(f.getName())
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .show();
    }

    private void doPaste() {
        if (mClipFile == null || mMode != MODE_DIR) return;
        File dst = new File(mCurDir, mClipFile.getName());
        if (dst.equals(mClipFile)) { toast("Same folder"); return; }
        boolean ok;
        try {
            if (mClipMove) {
                ok = mClipFile.renameTo(dst);
                if (!ok) {
                    copyRec(mClipFile, dst);
                    ok = deleteRec(mClipFile);
                }
            } else {
                copyRec(mClipFile, dst);
                ok = true;
            }
        } catch (IOException e) {
            ok = false;
        }
        toast(ok ? (mClipMove ? "Moved" : "Copied") : "Operation failed");
        if (ok && mClipMove) mClipFile = null;
        render();
    }

    private static void copyRec(File src, File dst) throws IOException {
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) throw new IOException("mkdir failed");
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) copyRec(k, new File(dst, k.getName()));
            return;
        }
        FileInputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
            out.close();
        }
    }

    private static boolean deleteRec(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRec(k);
        }
        return f.delete();
    }

    private int countCategory(String cat) {
        if ("Downloads".equals(cat)) {
            File dl = new File(mRootDir, "Download");
            File[] arr = dl.listFiles();
            int n = 0;
            if (arr != null) for (File f : arr) if (!f.getName().startsWith(".")) n++;
            return n;
        }
        Uri uri = mediaUriFor(cat);
        if (uri != null) {
            Cursor c = null;
            try {
                c = getContentResolver().query(uri, new String[] { "_id" }, null, null, null);
                if (c != null) return c.getCount();
            } catch (Throwable ignored) {}
            finally { if (c != null) c.close(); }
        }
        return queryCategoryFiles(cat).size();
    }

    private List<File> queryCategoryFiles(String cat) {
        List<File> out = new ArrayList<File>();
        if ("Downloads".equals(cat)) {
            File dl = new File(mRootDir, "Download");
            File[] arr = dl.listFiles();
            if (arr != null) out.addAll(Arrays.asList(arr));
            return out;
        }
        Uri uri = mediaUriFor(cat);
        if (uri != null) {
            Cursor c = null;
            try {
                c = getContentResolver().query(uri, new String[] { MediaStore.MediaColumns.DATA }, null, null, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        String p = c.getString(0);
                        if (p != null) {
                            File f = new File(p);
                            if (f.exists()) out.add(f);
                        }
                    }
                    if (!out.isEmpty()) return out;
                }
            } catch (Throwable ignored) {}
            finally { if (c != null) c.close(); }
        }
        scanByExt(mRootDir, cat, out, 0);
        return out;
    }

    private static Uri mediaUriFor(String cat) {
        if ("Images".equals(cat)) return MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        if ("Videos".equals(cat)) return MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        if ("Audio".equals(cat)) return MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        return null;
    }

    private static void scanByExt(File dir, String cat, List<File> out, int depth) {
        if (dir == null || depth > 4 || out.size() > 150) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) scanByExt(f, cat, out, depth + 1);
            else if (matchesCat(f.getName().toLowerCase(Locale.US), cat)) out.add(f);
        }
    }

    private static void searchRecursive(File dir, String q, List<File> out, int depth) {
        if (dir == null || depth > 4 || out.size() > 100) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (f.getName().startsWith(".")) continue;
            if (f.getName().toLowerCase(Locale.US).contains(q)) out.add(f);
            if (f.isDirectory()) searchRecursive(f, q, out, depth + 1);
        }
    }

    private static boolean matchesCat(String n, String cat) {
        if ("Images".equals(cat)) return ends(n, ".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp");
        if ("Videos".equals(cat)) return ends(n, ".mp4", ".3gp", ".mkv", ".avi", ".webm");
        if ("Audio".equals(cat)) return ends(n, ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac");
        if ("Documents".equals(cat)) return ends(n, ".pdf", ".txt", ".doc", ".docx", ".md", ".csv", ".json", ".xml");
        if ("APKs".equals(cat)) return n.endsWith(".apk");
        return false;
    }

    private static boolean ends(String s, String... exts) {
        for (String e : exts) if (s.endsWith(e)) return true;
        return false;
    }

    private static int iconFor(File f) {
        if (f.isDirectory()) return R.drawable.ic_folder;
        String n = f.getName().toLowerCase(Locale.US);
        if (ends(n, ".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp")) return R.drawable.ic_image;
        if (ends(n, ".mp4", ".3gp", ".mkv", ".avi", ".webm")) return R.drawable.ic_video;
        if (ends(n, ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac")) return R.drawable.ic_audio;
        if (n.endsWith(".apk")) return R.drawable.ic_apk;
        return R.drawable.ic_doc;
    }

    private int badgeColorFor(File f) {
        if (f.isDirectory()) return mTheme.accent;
        String n = f.getName().toLowerCase(Locale.US);
        if (ends(n, ".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp")) return 0xFFF5A97F;
        if (ends(n, ".mp4", ".3gp", ".mkv", ".avi", ".webm")) return 0xFFF28FAD;
        if (ends(n, ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac")) return 0xFFB4BEFE;
        if (n.endsWith(".apk")) return 0xFFA6DA95;
        return 0xFF8BD5CA;
    }

    private static String mimeFor(String name) {
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String ext = name.substring(dot + 1).toLowerCase(Locale.US);
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (m != null) return m;
        }
        return "*/*";
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024f);
        return String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f));
    }

    private ImageView makeIconBtn(int res, int pad, View.OnClickListener click) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(4, 4, 4, 4);
        iv.setOnClickListener(click);
        return iv;
    }

    private TextView makePill(String txt, boolean primary, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(10, 0, 10, 0);
        tv.setOnClickListener(click);
        return tv;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
