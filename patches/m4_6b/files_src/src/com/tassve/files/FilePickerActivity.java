package com.tassve.files;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * TassVE Pixel File Picker — 1:1 Material 3 replica of com.google.android.documentsui v17
 * (drawer_layout_m3, directory_app_bar_m3, search_chip_row_m3, item_photo_grid_m3,
 * item_doc_list_m3, item_root_m3, fragment_save_m3), scaled cleanly for 240x320 LDPI.
 * Handles ACTION_GET_CONTENT, ACTION_OPEN_DOCUMENT, ACTION_CREATE_DOCUMENT, and ACTION_PICK.
 */
public final class FilePickerActivity extends Activity {
    private static final String ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT";
    private static final String ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT";
    private static final String EXTRA_ALLOW_MULTIPLE = "android.intent.extra.ALLOW_MULTIPLE";
    private static final String EXTRA_MIME_TYPES = "android.intent.extra.MIME_TYPES";
    private static final String EXTRA_TITLE = "android.intent.extra.TITLE";

    private static final int ROOT_RECENT = 0;
    private static final int ROOT_IMAGES = 1;
    private static final int ROOT_VIDEOS = 2;
    private static final int ROOT_AUDIO = 3;
    private static final int ROOT_DOCS = 4;
    private static final int ROOT_DOWNLOADS = 5;
    private static final int ROOT_INTERNAL = 6;
    private static final int ROOT_SDCARD = 7;

    private static final int SORT_NEWEST = 0;
    private static final int SORT_NAME_ASC = 1;
    private static final int SORT_NAME_DESC = 2;
    private static final int SORT_SIZE_DESC = 3;

    private static final int DRAWER_WIDTH = 184;
    private static final int THUMB_PX = 76;
    private static final int THUMB_CACHE_BYTES = 2 * 1024 * 1024;

    private final M3 mTheme = new M3();
    private Typeface mBold;
    private Typeface mNorm;
    private boolean mRegistered;

    private boolean mCreateMode;
    private boolean mAllowMultiple;
    private final List<String> mMimeFilters = new ArrayList<String>();
    private String mPrimaryMime = "*/*";

    private File mInternalRoot;
    private File mSdRoot;
    private File mDownloadsDir;
    private File mCurDir;
    private int mCurRoot = ROOT_RECENT;
    private boolean mGridMode;
    private int mSortMode = SORT_NEWEST;
    private String mSearch = "";
    private boolean mDrawerOpen;

    private final Set<String> mSelectedPaths = new LinkedHashSet<String>();
    private final SimpleDateFormat mDateFmt = new SimpleDateFormat("MMM d", Locale.US);
    private final Handler mUi = new Handler(Looper.getMainLooper());
    private LruCache<String, Bitmap> mThumbCache;
    private ExecutorService mThumbPool;
    private volatile int mRenderGen = 0;
    private boolean mRenderedOnce;
    private int mLastAccent;
    private int mLastAccentOn;

    // Views
    private FrameLayout mOuterFrame;
    private LinearLayout mMainCol;
    private LinearLayout mTopBar;
    private LinearLayout mSelBar;
    private TextView mSelCountTxt;
    private TextView mSelDonePill;
    private ImageView mMenuBtn;
    private LinearLayout mSearchPill;
    private ImageView mSearchIcon;
    private EditText mSearchInput;
    private ImageView mSearchClear;
    private ImageView mViewToggleBtn;
    private ImageView mSortBtn;
    private ImageView mNewFolderBtn;
    private HorizontalScrollView mChipScroll;
    private LinearLayout mChipRow;
    private HorizontalScrollView mCrumbScroll;
    private LinearLayout mCrumbRow;
    private ScrollView mScroll;
    private LinearLayout mContent;
    private LinearLayout mSaveBar;
    private EditText mSaveNameInput;
    private TextView mSavePill;
    private View mDrawerScrim;
    private LinearLayout mDrawerSheet;
    private LinearLayout mDrawerList;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mTheme.load(context, intent);
            renderAll();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        mTheme.load(this, null);

        mThumbCache = new LruCache<String, Bitmap>(THUMB_CACHE_BYTES) {
            @Override protected int sizeOf(String key, Bitmap value) {
                return value != null ? value.getByteCount() : 0;
            }
        };
        mThumbPool = Executors.newFixedThreadPool(2, new ThreadFactory() {
            @Override public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "tassve-thumb");
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            }
        });

        resolveRoots();
        parseIntent(getIntent());
        buildUi();
        renderAll();
        mRenderedOnce = true;
        mLastAccent = mTheme.accent;
        mLastAccentOn = mTheme.accentOn;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mRegistered) {
            registerReceiver(mThemeRx, new IntentFilter(M3.ACTION_THEME));
            mRegistered = true;
        }
        mTheme.load(this, null);
        if (!mRenderedOnce || mTheme.accent != mLastAccent || mTheme.accentOn != mLastAccentOn) {
            mRenderedOnce = true;
            mLastAccent = mTheme.accent;
            mLastAccentOn = mTheme.accentOn;
            renderAll();
        }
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
    protected void onDestroy() {
        if (mThumbPool != null) {
            mThumbPool.shutdownNow();
            mThumbPool = null;
        }
        if (mThumbCache != null) {
            mThumbCache.evictAll();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (mDrawerOpen) {
            setDrawerOpen(false);
            return;
        }
        if (!mSelectedPaths.isEmpty()) {
            mSelectedPaths.clear();
            renderAll();
            return;
        }
        if (mSearch.length() > 0) {
            mSearch = "";
            mSearchInput.setText("");
            renderContent();
            return;
        }
        if (isDirRoot(mCurRoot)) {
            File base = (mCurRoot == ROOT_SDCARD && mSdRoot != null) ? mSdRoot : mInternalRoot;
            if (mCurDir != null && !mCurDir.equals(base)) {
                File p = mCurDir.getParentFile();
                if (p != null && p.canRead() && p.getAbsolutePath().startsWith(base.getAbsolutePath())) {
                    mCurDir = p;
                    renderAll();
                    return;
                }
            }
        }
        setResult(RESULT_CANCELED);
        super.onBackPressed();
    }

    private void resolveRoots() {
        mInternalRoot = Environment.getExternalStorageDirectory();
        if (mInternalRoot == null || !mInternalRoot.exists()) mInternalRoot = new File("/sdcard");
        mDownloadsDir = new File(mInternalRoot, "Download");
        if (!mDownloadsDir.exists()) mDownloadsDir.mkdirs();
        mCurDir = mDownloadsDir;

        String sec = System.getenv("SECONDARY_STORAGE");
        if (sec != null && sec.length() > 0) {
            for (String p : sec.split(":")) {
                File f = new File(p);
                if (f.exists() && f.isDirectory() && f.canRead() && !f.equals(mInternalRoot)) {
                    mSdRoot = f;
                    break;
                }
            }
        }
    }

    private void parseIntent(Intent intent) {
        String action = intent != null ? intent.getAction() : "";
        mCreateMode = ACTION_CREATE_DOCUMENT.equals(action);
        mAllowMultiple = !mCreateMode && intent != null && intent.getBooleanExtra(EXTRA_ALLOW_MULTIPLE, false);

        mMimeFilters.clear();
        if (intent != null) {
            String[] extras = intent.getStringArrayExtra(EXTRA_MIME_TYPES);
            if (extras != null) {
                for (String m : extras) {
                    if (m != null && m.trim().length() > 0) mMimeFilters.add(m.trim().toLowerCase(Locale.US));
                }
            }
            String t = intent.getType();
            if (t != null && t.trim().length() > 0) {
                String tl = t.trim().toLowerCase(Locale.US);
                if (mMimeFilters.isEmpty()) mMimeFilters.add(tl);
                mPrimaryMime = tl;
            } else if (!mMimeFilters.isEmpty()) {
                mPrimaryMime = mMimeFilters.get(0);
            }
        }
        if (mMimeFilters.isEmpty()) mMimeFilters.add("*/*");

        if (mCreateMode) {
            mCurRoot = ROOT_DOWNLOADS;
            mCurDir = mDownloadsDir;
            mGridMode = false;
        } else if (isPureMimeCategory("image/")) {
            mCurRoot = ROOT_IMAGES;
            mGridMode = true;
        } else if (isPureMimeCategory("video/")) {
            mCurRoot = ROOT_VIDEOS;
            mGridMode = true;
        } else if (isPureMimeCategory("audio/")) {
            mCurRoot = ROOT_AUDIO;
            mGridMode = false;
        } else {
            mCurRoot = ROOT_RECENT;
            mGridMode = false;
        }
    }

    private boolean isPureMimeCategory(String prefix) {
        if (mMimeFilters.isEmpty()) return false;
        for (String m : mMimeFilters) {
            if (!m.startsWith(prefix)) return false;
        }
        return true;
    }

    private boolean allowsCategory(int root) {
        if (allowsAll()) return true;
        if (root == ROOT_RECENT || root == ROOT_DOWNLOADS || root == ROOT_INTERNAL || root == ROOT_SDCARD) return true;
        for (String m : mMimeFilters) {
            if (root == ROOT_IMAGES && m.startsWith("image/")) return true;
            if (root == ROOT_VIDEOS && m.startsWith("video/")) return true;
            if (root == ROOT_AUDIO && m.startsWith("audio/")) return true;
            if (root == ROOT_DOCS && (m.startsWith("text/") || m.contains("pdf") || m.contains("document")
                    || m.contains("msword") || m.contains("json") || m.contains("xml"))) return true;
        }
        return false;
    }

    private boolean allowsAll() {
        for (String m : mMimeFilters) {
            if ("*/*".equals(m) || "*".equals(m)) return true;
        }
        return false;
    }

    private boolean matchesMime(File f) {
        if (f == null || f.isDirectory()) return true;
        if (allowsAll()) return true;
        String mime = PickerFileProvider.mimeForName(f.getName()).toLowerCase(Locale.US);
        String name = f.getName().toLowerCase(Locale.US);
        for (String pat : mMimeFilters) {
            if ("*/*".equals(pat) || pat.equals(mime)) return true;
            if (pat.endsWith("/*")) {
                String p = pat.substring(0, pat.length() - 1);
                if (mime.startsWith(p)) return true;
                if ("image/".equals(p) && isImageExt(name)) return true;
                if ("video/".equals(p) && ends(name, ".mp4", ".3gp", ".mkv", ".avi", ".webm")) return true;
                if ("audio/".equals(p) && ends(name, ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac")) return true;
                if ("text/".equals(p) && ends(name, ".txt", ".md", ".csv", ".log", ".json", ".xml")) return true;
            }
        }
        return false;
    }

    private static boolean isDirRoot(int root) {
        return root == ROOT_INTERNAL || root == ROOT_SDCARD || root == ROOT_DOWNLOADS;
    }

    private void buildUi() {
        mOuterFrame = new FrameLayout(this);
        mOuterFrame.setBackgroundColor(M3.WINDOW);

        mMainCol = new LinearLayout(this);
        mMainCol.setOrientation(LinearLayout.VERTICAL);
        mMainCol.setBackgroundColor(M3.WINDOW);
        mMainCol.setPadding(0, M3.statusBarPx(this), 0, 0);
        mMainCol.setFocusable(true);
        mMainCol.setFocusableInTouchMode(true);
        mMainCol.requestFocus();

        // Top bar container (swaps between Search App Bar and Multi-Select Action Bar)
        FrameLayout topWrap = new FrameLayout(this);
        mTopBar = new LinearLayout(this);
        mTopBar.setOrientation(LinearLayout.HORIZONTAL);
        mTopBar.setGravity(Gravity.CENTER_VERTICAL);
        mTopBar.setPadding(6, 5, 6, 4);

        mMenuBtn = makeIconBtn(R.drawable.ic_menu, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mSearch.length() > 0) {
                    mSearch = "";
                    mSearchInput.setText("");
                    renderContent();
                } else if (isInsideSubfolder()) {
                    onBackPressed();
                } else {
                    setDrawerOpen(true);
                }
            }
        });
        mTopBar.addView(mMenuBtn, new LinearLayout.LayoutParams(24, 24));

        mSearchPill = new LinearLayout(this);
        mSearchPill.setOrientation(LinearLayout.HORIZONTAL);
        mSearchPill.setGravity(Gravity.CENTER_VERTICAL);
        mSearchPill.setPadding(7, 0, 4, 0);

        mSearchIcon = new ImageView(this);
        mSearchIcon.setImageResource(R.drawable.ic_search);
        mSearchIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mSearchPill.addView(mSearchIcon, new LinearLayout.LayoutParams(12, 12));

        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true);
        mSearchInput.setBackground(null);
        mSearchInput.setHint("Search");
        mSearchInput.setHintTextColor(M3.HINT);
        mSearchInput.setTextColor(M3.INK);
        mSearchInput.setTypeface(mNorm);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        mSearchInput.setPadding(5, 0, 2, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s != null ? s.toString().trim() : "";
                if (!q.equals(mSearch)) {
                    mSearch = q;
                    mSearchClear.setVisibility(q.length() > 0 ? View.VISIBLE : View.GONE);
                    updateMenuIcon();
                    renderContent();
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchPill.addView(mSearchInput, new LinearLayout.LayoutParams(0, 25, 1f));

        mSearchClear = makeIconBtn(R.drawable.ic_close, new View.OnClickListener() {
            @Override public void onClick(View v) {
                mSearch = "";
                mSearchInput.setText("");
                mSearchClear.setVisibility(View.GONE);
                renderContent();
            }
        });
        mSearchClear.setVisibility(View.GONE);
        mSearchPill.addView(mSearchClear, new LinearLayout.LayoutParams(18, 18));

        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, 26, 1f);
        spLp.leftMargin = 3;
        spLp.rightMargin = 3;
        mTopBar.addView(mSearchPill, spLp);

        mViewToggleBtn = makeIconBtn(R.drawable.ic_grid_view, new View.OnClickListener() {
            @Override public void onClick(View v) {
                mGridMode = !mGridMode;
                updateViewToggleIcon();
                renderContent();
            }
        });
        mTopBar.addView(mViewToggleBtn, new LinearLayout.LayoutParams(22, 24));

        mSortBtn = makeIconBtn(R.drawable.ic_sort, new View.OnClickListener() {
            @Override public void onClick(View v) { showSortDialog(); }
        });
        mTopBar.addView(mSortBtn, new LinearLayout.LayoutParams(22, 24));

        mNewFolderBtn = makeIconBtn(R.drawable.ic_new_folder, new View.OnClickListener() {
            @Override public void onClick(View v) { showNewFolderDialog(); }
        });
        mTopBar.addView(mNewFolderBtn, new LinearLayout.LayoutParams(22, 24));
        topWrap.addView(mTopBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Contextual multi-select bar
        mSelBar = new LinearLayout(this);
        mSelBar.setOrientation(LinearLayout.HORIZONTAL);
        mSelBar.setGravity(Gravity.CENTER_VERTICAL);
        mSelBar.setPadding(8, 5, 8, 5);
        mSelBar.setVisibility(View.GONE);

        ImageView selClose = makeIconBtn(R.drawable.ic_close, new View.OnClickListener() {
            @Override public void onClick(View v) {
                mSelectedPaths.clear();
                renderAll();
            }
        });
        M3.tint(selClose, M3.INK);
        mSelBar.addView(selClose, new LinearLayout.LayoutParams(24, 24));

        mSelCountTxt = new TextView(this);
        mSelCountTxt.setTypeface(mBold);
        mSelCountTxt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        mSelCountTxt.setTextColor(M3.INK);
        mSelCountTxt.setPadding(8, 0, 8, 0);
        mSelBar.addView(mSelCountTxt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mSelDonePill = new TextView(this);
        mSelDonePill.setText("Select");
        mSelDonePill.setTypeface(mBold);
        mSelDonePill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        mSelDonePill.setGravity(Gravity.CENTER);
        mSelDonePill.setPadding(12, 0, 12, 0);
        mSelDonePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { returnSelectedResult(); }
        });
        mSelBar.addView(mSelDonePill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 24));
        topWrap.addView(mSelBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mMainCol.addView(topWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Horizontal M3 filter chips row (search_chip_row_m3)
        mChipScroll = new HorizontalScrollView(this);
        mChipScroll.setHorizontalScrollBarEnabled(false);
        mChipRow = new LinearLayout(this);
        mChipRow.setOrientation(LinearLayout.HORIZONTAL);
        mChipRow.setGravity(Gravity.CENTER_VERTICAL);
        mChipRow.setPadding(8, 2, 8, 4);
        mChipScroll.addView(mChipRow);
        mMainCol.addView(mChipScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Breadcrumb row
        mCrumbScroll = new HorizontalScrollView(this);
        mCrumbScroll.setHorizontalScrollBarEnabled(false);
        mCrumbRow = new LinearLayout(this);
        mCrumbRow.setOrientation(LinearLayout.HORIZONTAL);
        mCrumbRow.setGravity(Gravity.CENTER_VERTICAL);
        mCrumbRow.setPadding(10, 0, 10, 4);
        mCrumbScroll.addView(mCrumbRow);
        mMainCol.addView(mCrumbScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Subtle divider below header
        View div = new View(this);
        div.setBackgroundColor(0xFF23212D);
        mMainCol.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Content scroll
        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mContent = new LinearLayout(this);
        mContent.setOrientation(LinearLayout.VERTICAL);
        mContent.setPadding(8, 6, 8, 12);
        mScroll.addView(mContent);
        mMainCol.addView(mScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Save-As bottom bar (fragment_save_m3)
        mSaveBar = new LinearLayout(this);
        mSaveBar.setOrientation(LinearLayout.HORIZONTAL);
        mSaveBar.setGravity(Gravity.CENTER_VERTICAL);
        mSaveBar.setPadding(8, 6, 8, 7);
        mSaveBar.setBackgroundColor(M3.CARD);
        mSaveBar.setVisibility(mCreateMode ? View.VISIBLE : View.GONE);

        mSaveNameInput = new EditText(this);
        mSaveNameInput.setSingleLine(true);
        mSaveNameInput.setHint("File name");
        mSaveNameInput.setHintTextColor(M3.HINT);
        mSaveNameInput.setTextColor(M3.INK);
        mSaveNameInput.setTypeface(mNorm);
        mSaveNameInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        mSaveNameInput.setPadding(9, 0, 9, 0);
        mSaveNameInput.setBackground(M3.round(M3.PILL, 8f, M3.OUTLINE, 1));
        String initName = getIntent() != null ? getIntent().getStringExtra(EXTRA_TITLE) : null;
        if (initName == null || initName.trim().length() == 0) initName = defaultCreateFilename();
        mSaveNameInput.setText(initName);
        mSaveNameInput.setSelection(initName.length());
        mSaveBar.addView(mSaveNameInput, new LinearLayout.LayoutParams(0, 26, 1f));

        mSavePill = new TextView(this);
        mSavePill.setText("Save");
        mSavePill.setTypeface(mBold);
        mSavePill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        mSavePill.setGravity(Gravity.CENTER);
        mSavePill.setPadding(12, 0, 12, 0);
        mSavePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { handleCreateSave(); }
        });
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 26);
        svLp.leftMargin = 6;
        mSaveBar.addView(mSavePill, svLp);

        View saveDiv = new View(this);
        saveDiv.setBackgroundColor(M3.OUTLINE);
        saveDiv.setVisibility(mCreateMode ? View.VISIBLE : View.GONE);
        mMainCol.addView(saveDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        mMainCol.addView(mSaveBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mOuterFrame.addView(mMainCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Modal Roots Drawer scrim + sheet (drawer_layout_m3)
        mDrawerScrim = new View(this);
        mDrawerScrim.setBackgroundColor(0x88000000);
        mDrawerScrim.setVisibility(View.GONE);
        mDrawerScrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDrawerOpen(false); }
        });
        mOuterFrame.addView(mDrawerScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mDrawerSheet = new LinearLayout(this);
        mDrawerSheet.setOrientation(LinearLayout.VERTICAL);
        mDrawerSheet.setPadding(8, M3.statusBarPx(this) + 10, 8, 12);
        mDrawerSheet.setVisibility(View.GONE);
        mDrawerSheet.setClickable(true);
        GradientDrawable dBg = new GradientDrawable();
        dBg.setColor(0xFF1A1822);
        dBg.setCornerRadii(new float[] { 0f, 0f, 16f, 16f, 16f, 16f, 0f, 0f });
        mDrawerSheet.setBackground(dBg);

        TextView dHeader = new TextView(this);
        dHeader.setText(mCreateMode ? "Save to" : "Open from");
        dHeader.setTypeface(mBold);
        dHeader.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        dHeader.setTextColor(M3.INK);
        dHeader.setPadding(10, 2, 8, 10);
        mDrawerSheet.addView(dHeader);

        ScrollView dScroll = new ScrollView(this);
        dScroll.setVerticalScrollBarEnabled(false);
        mDrawerList = new LinearLayout(this);
        mDrawerList.setOrientation(LinearLayout.VERTICAL);
        dScroll.addView(mDrawerList);
        mDrawerSheet.addView(dScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        mOuterFrame.addView(mDrawerSheet, new FrameLayout.LayoutParams(
                DRAWER_WIDTH, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT));

        setContentView(mOuterFrame);
    }

    private boolean isInsideSubfolder() {
        if (!isDirRoot(mCurRoot) || mCurDir == null) return false;
        File base = (mCurRoot == ROOT_SDCARD && mSdRoot != null) ? mSdRoot
                : (mCurRoot == ROOT_DOWNLOADS ? mDownloadsDir : mInternalRoot);
        return !mCurDir.equals(base);
    }

    private void updateMenuIcon() {
        boolean showBack = mSearch.length() > 0 || isInsideSubfolder();
        mMenuBtn.setImageResource(showBack ? R.drawable.ic_back : R.drawable.ic_menu);
        M3.tint(mMenuBtn, M3.INK);
    }

    private void updateViewToggleIcon() {
        mViewToggleBtn.setImageResource(mGridMode ? R.drawable.ic_list_view : R.drawable.ic_grid_view);
        M3.tint(mViewToggleBtn, M3.INK2);
    }

    private void renderAll() {
        boolean selActive = !mSelectedPaths.isEmpty();
        mTopBar.setVisibility(selActive ? View.GONE : View.VISIBLE);
        mSelBar.setVisibility(selActive ? View.VISIBLE : View.GONE);
        if (selActive) {
            mSelBar.setBackgroundColor(mTheme.container());
            mSelCountTxt.setText(mSelectedPaths.size() + " selected");
            mSelDonePill.setBackground(M3.selector(mTheme.accent, M3.mix(mTheme.accent, 0xFF000000, 0.16f), 12f));
            mSelDonePill.setTextColor(mTheme.accentOn);
        }

        mSearchPill.setBackground(M3.round(M3.CARD, 13f, M3.OUTLINE, 1));
        M3.tint(mSearchIcon, M3.INK2);
        M3.tint(mSearchClear, M3.INK2);
        M3.tint(mSortBtn, M3.INK2);
        M3.tint(mNewFolderBtn, mTheme.accent);
        mNewFolderBtn.setVisibility(mCreateMode && isDirRoot(mCurRoot) ? View.VISIBLE : View.GONE);
        updateMenuIcon();
        updateViewToggleIcon();

        if (mCreateMode) {
            mSavePill.setBackground(M3.selector(mTheme.accent, M3.mix(mTheme.accent, 0xFF000000, 0.16f), 13f));
            mSavePill.setTextColor(mTheme.accentOn);
        }

        renderChips();
        renderBreadcrumbs();
        renderDrawerItems();
        renderContent();
    }

    private void renderChips() {
        mChipRow.removeAllViews();
        if (mCreateMode) {
            mChipScroll.setVisibility(View.GONE);
            return;
        }
        mChipScroll.setVisibility(View.VISIBLE);
        int[] roots = new int[] { ROOT_RECENT, ROOT_IMAGES, ROOT_VIDEOS, ROOT_AUDIO, ROOT_DOCS, ROOT_DOWNLOADS };
        String[] labels = new String[] { "Recent", "Images", "Videos", "Audio", "Docs", "Downloads" };
        int[] icons = new int[] { R.drawable.ic_recent, R.drawable.ic_chip_image, R.drawable.ic_chip_video,
                R.drawable.ic_chip_audio, R.drawable.ic_chip_doc, R.drawable.ic_root_download };

        for (int i = 0; i < roots.length; i++) {
            final int rt = roots[i];
            if (!allowsCategory(rt)) continue;
            boolean active = (mCurRoot == rt);

            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(active ? 6 : 8, 0, 8, 0);
            chip.setBackground(active
                    ? M3.round(mTheme.container(), 8f, mTheme.accent, 1)
                    : M3.round(M3.CARD, 8f, M3.OUTLINE, 1));

            ImageView iv = new ImageView(this);
            iv.setImageResource(active ? R.drawable.ic_check : icons[i]);
            M3.tint(iv, active ? mTheme.accent : M3.INK2);
            chip.addView(iv, new LinearLayout.LayoutParams(12, 12));

            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTypeface(active ? mBold : mNorm);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
            tv.setTextColor(active ? mTheme.accent : M3.INK);
            tv.setPadding(4, 0, 0, 0);
            chip.addView(tv);

            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectRoot(rt);
                }
            });
            M3.attachPressScale(chip, 0.95f, mTheme.animMs(60L), mTheme.animMs(110L));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 22);
            clp.rightMargin = 5;
            mChipRow.addView(chip, clp);
        }
    }

    private void renderBreadcrumbs() {
        mCrumbRow.removeAllViews();
        if (!isDirRoot(mCurRoot) || mCurDir == null) {
            mCrumbScroll.setVisibility(View.GONE);
            return;
        }
        mCrumbScroll.setVisibility(View.VISIBLE);
        final File base = (mCurRoot == ROOT_SDCARD && mSdRoot != null) ? mSdRoot : mInternalRoot;
        final String baseLabel = (mCurRoot == ROOT_SDCARD && mSdRoot != null) ? "SD card" : "Internal";

        addCrumb(baseLabel, mCurDir.equals(base), new View.OnClickListener() {
            @Override public void onClick(View v) { mCurDir = base; renderAll(); }
        });
        String bp = base.getAbsolutePath();
        String cp = mCurDir.getAbsolutePath();
        if (cp.startsWith(bp) && cp.length() > bp.length()) {
            String rel = cp.substring(bp.length());
            if (rel.startsWith("/")) rel = rel.substring(1);
            String acc = bp;
            String[] parts = rel.split("/");
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].length() == 0) continue;
                acc = acc + "/" + parts[i];
                final File target = new File(acc);
                addCrumbSep();
                addCrumb(parts[i], i == parts.length - 1, new View.OnClickListener() {
                    @Override public void onClick(View v) { mCurDir = target; renderAll(); }
                });
            }
        }
        mCrumbScroll.post(new Runnable() {
            @Override public void run() { mCrumbScroll.fullScroll(View.FOCUS_RIGHT); }
        });
    }

    private void addCrumb(String txt, boolean active, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTypeface(active ? mBold : mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        tv.setTextColor(active ? mTheme.accent : M3.INK2);
        tv.setPadding(3, 2, 3, 2);
        if (click != null) tv.setOnClickListener(click);
        mCrumbRow.addView(tv);
    }

    private void addCrumbSep() {
        TextView tv = new TextView(this);
        tv.setText(">");
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f);
        tv.setTextColor(M3.HINT);
        tv.setPadding(2, 2, 2, 2);
        mCrumbRow.addView(tv);
    }

    private void renderDrawerItems() {
        mDrawerList.removeAllViews();
        if (!mCreateMode) {
            addDrawerRow(ROOT_RECENT, "Recent", R.drawable.ic_recent);
            if (allowsCategory(ROOT_IMAGES)) addDrawerRow(ROOT_IMAGES, "Images", R.drawable.ic_chip_image);
            if (allowsCategory(ROOT_VIDEOS)) addDrawerRow(ROOT_VIDEOS, "Videos", R.drawable.ic_chip_video);
            if (allowsCategory(ROOT_AUDIO)) addDrawerRow(ROOT_AUDIO, "Audio", R.drawable.ic_chip_audio);
            if (allowsCategory(ROOT_DOCS)) addDrawerRow(ROOT_DOCS, "Documents", R.drawable.ic_chip_doc);
            View sep = new View(this);
            sep.setBackgroundColor(M3.OUTLINE);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            slp.topMargin = 5;
            slp.bottomMargin = 5;
            slp.leftMargin = 8;
            slp.rightMargin = 8;
            mDrawerList.addView(sep, slp);
        }
        addDrawerRow(ROOT_DOWNLOADS, "Downloads", R.drawable.ic_root_download);
        addDrawerRow(ROOT_INTERNAL, "Internal storage", R.drawable.ic_phone_storage);
        if (mSdRoot != null) addDrawerRow(ROOT_SDCARD, "SD card", R.drawable.ic_sd_card);
    }

    private void addDrawerRow(final int root, String label, int iconRes) {
        boolean active = (mCurRoot == root);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(10, 0, 10, 0);
        row.setBackground(active
                ? M3.round(mTheme.container(), 16f, 0, 0)
                : M3.selector(0x00000000, M3.PILL, 16f));

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        M3.tint(iv, active ? mTheme.accent : M3.INK2);
        row.addView(iv, new LinearLayout.LayoutParams(16, 16));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(active ? mBold : mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        tv.setTextColor(active ? mTheme.accent : M3.INK);
        tv.setPadding(10, 0, 0, 0);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setDrawerOpen(false);
                selectRoot(root);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        lp.bottomMargin = 2;
        mDrawerList.addView(row, lp);
    }

    private void selectRoot(int root) {
        mCurRoot = root;
        if (root == ROOT_DOWNLOADS) mCurDir = mDownloadsDir;
        else if (root == ROOT_INTERNAL) mCurDir = mInternalRoot;
        else if (root == ROOT_SDCARD && mSdRoot != null) mCurDir = mSdRoot;
        if (root == ROOT_IMAGES || root == ROOT_VIDEOS) mGridMode = true;
        else if (root == ROOT_AUDIO || root == ROOT_DOCS) mGridMode = false;
        mSearch = "";
        mSearchInput.setText("");
        mSearchClear.setVisibility(View.GONE);
        renderAll();
    }

    private void setDrawerOpen(boolean open) {
        if (mDrawerOpen == open) return;
        mDrawerOpen = open;
        long dur = mTheme.animMs(200L);
        if (open) {
            mDrawerScrim.setVisibility(View.VISIBLE);
            mDrawerSheet.setVisibility(View.VISIBLE);
            if (dur > 0L) {
                mDrawerScrim.setAlpha(0f);
                mDrawerScrim.animate().alpha(1f).setDuration(dur).start();
                mDrawerSheet.setTranslationX(-DRAWER_WIDTH);
                mDrawerSheet.animate().translationX(0f).setDuration(dur)
                        .setInterpolator(new DecelerateInterpolator(2f)).start();
            } else {
                mDrawerScrim.setAlpha(1f);
                mDrawerSheet.setTranslationX(0f);
            }
        } else {
            if (dur > 0L) {
                mDrawerScrim.animate().alpha(0f).setDuration(dur).start();
                mDrawerSheet.animate().translationX(-DRAWER_WIDTH).setDuration(dur)
                        .withEndAction(new Runnable() {
                            @Override public void run() {
                                if (!mDrawerOpen) {
                                    mDrawerScrim.setVisibility(View.GONE);
                                    mDrawerSheet.setVisibility(View.GONE);
                                }
                            }
                        }).start();
            } else {
                mDrawerScrim.setVisibility(View.GONE);
                mDrawerSheet.setVisibility(View.GONE);
            }
        }
    }

    private void renderContent() {
        mRenderGen++;
        mContent.removeAllViews();
        List<File> items = loadItems();

        String q = mSearch.toLowerCase(Locale.US);
        List<File> shown = new ArrayList<File>();
        for (File f : items) {
            if (f == null || f.getName().startsWith(".")) continue;
            if (q.length() > 0 && !f.getName().toLowerCase(Locale.US).contains(q)) continue;
            if (!isDirRoot(mCurRoot) && !matchesMime(f)) continue;
            if (mCreateMode && !f.isDirectory() && !matchesMime(f)) continue;
            shown.add(f);
        }
        sortFiles(shown);

        if (shown.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(16, 48, 16, 48);
            ImageView eic = new ImageView(this);
            eic.setImageResource(mCurRoot == ROOT_IMAGES ? R.drawable.ic_chip_image : R.drawable.ic_folder);
            M3.tint(eic, M3.HINT);
            empty.addView(eic, new LinearLayout.LayoutParams(28, 28));
            TextView etv = new TextView(this);
            etv.setText(mSearch.length() > 0 ? "No matching files" : "No items");
            etv.setTypeface(mNorm);
            etv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
            etv.setTextColor(M3.HINT);
            etv.setPadding(0, 8, 0, 0);
            empty.addView(etv);
            mContent.addView(empty);
            return;
        }

        if (mGridMode) renderGrid(shown);
        else renderList(shown);
        mScroll.scrollTo(0, 0);
    }

    private void renderGrid(List<File> files) {
        int cols = 3;
        int cellPx = 72; // (240 - 16 padding - 8 gaps) / 3 = 72px
        int gap = 4;
        LinearLayout row = null;
        for (int i = 0; i < files.size(); i++) {
            final File f = files.get(i);
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = gap;
                mContent.addView(row, rlp);
            }
            boolean compatible = matchesMime(f);
            boolean selected = mSelectedPaths.contains(f.getAbsolutePath());

            FrameLayout cell = new FrameLayout(this);
            cell.setAlpha(compatible ? 1f : 0.36f);
            cell.setBackground(M3.round(M3.CARD, 10f, selected ? mTheme.accent : 0, selected ? 2 : 0));

            if (isImageExt(f.getName().toLowerCase(Locale.US))) {
                ThumbView tv = new ThumbView(this, 10f);
                tv.setTag(f.getAbsolutePath());
                cell.addView(tv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                loadThumbAsync(f, tv);
            } else {
                LinearLayout inner = new LinearLayout(this);
                inner.setOrientation(LinearLayout.VERTICAL);
                inner.setGravity(Gravity.CENTER);
                inner.setPadding(4, 4, 4, 4);
                ImageView ic = new ImageView(this);
                ic.setImageResource(iconFor(f));
                M3.tint(ic, badgeColorFor(f));
                inner.addView(ic, new LinearLayout.LayoutParams(22, 22));
                TextView lbl = new TextView(this);
                lbl.setText(f.getName());
                lbl.setTypeface(mNorm);
                lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                lbl.setTextColor(M3.INK);
                lbl.setSingleLine(true);
                lbl.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                lbl.setGravity(Gravity.CENTER);
                lbl.setPadding(0, 4, 0, 0);
                inner.addView(lbl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                cell.addView(inner, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            if (selected) {
                View scrim = new View(this);
                scrim.setBackground(M3.round(0x44000000, 10f, mTheme.accent, 2));
                cell.addView(scrim, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                FrameLayout chk = new FrameLayout(this);
                chk.setBackground(M3.oval(mTheme.accent));
                ImageView ci = new ImageView(this);
                ci.setImageResource(R.drawable.ic_check);
                M3.tint(ci, mTheme.accentOn);
                chk.addView(ci, new FrameLayout.LayoutParams(12, 12, Gravity.CENTER));
                FrameLayout.LayoutParams chLp = new FrameLayout.LayoutParams(18, 18, Gravity.TOP | Gravity.RIGHT);
                chLp.setMargins(0, 4, 4, 0);
                cell.addView(chk, chLp);
            }

            if (compatible) {
                cell.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { onItemClick(f); }
                });
                cell.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { return onItemLongClick(f); }
                });
                M3.attachPressScale(cell, 0.95f, mTheme.animMs(55L), mTheme.animMs(110L));
            }

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(cellPx, cellPx);
            if (i % cols < cols - 1) clp.rightMargin = gap;
            row.addView(cell, clp);
        }
    }

    private void renderList(List<File> files) {
        for (final File f : files) {
            boolean compatible = matchesMime(f);
            boolean selected = mSelectedPaths.contains(f.getAbsolutePath());

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(8, 5, 8, 5);
            row.setAlpha(compatible ? 1f : 0.38f);
            row.setBackground(selected
                    ? M3.round(mTheme.container(), 10f, mTheme.accent, 1)
                    : M3.selector(M3.CARD, M3.PILL, 10f));

            FrameLayout lead = new FrameLayout(this);
            if (!f.isDirectory() && isImageExt(f.getName().toLowerCase(Locale.US))) {
                ThumbView tv = new ThumbView(this, 6f);
                tv.setTag(f.getAbsolutePath());
                lead.addView(tv, new FrameLayout.LayoutParams(28, 28));
                loadThumbAsync(f, tv);
            } else {
                int bc = badgeColorFor(f);
                lead.setBackground(M3.oval(M3.mix(M3.CARD, bc, 0.24f)));
                ImageView ic = new ImageView(this);
                ic.setImageResource(iconFor(f));
                M3.tint(ic, bc);
                lead.addView(ic, new FrameLayout.LayoutParams(14, 14, Gravity.CENTER));
            }
            row.addView(lead, new LinearLayout.LayoutParams(28, 28));

            LinearLayout tc = new LinearLayout(this);
            tc.setOrientation(LinearLayout.VERTICAL);
            tc.setPadding(8, 0, 6, 0);
            TextView nm = new TextView(this);
            nm.setText(f.getName());
            nm.setTypeface(mBold);
            nm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
            nm.setTextColor(M3.INK);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            tc.addView(nm);

            String meta = (f.isDirectory() ? "Folder" : formatSize(f.length()))
                    + " · " + mDateFmt.format(new Date(f.lastModified()));
            TextView sub = new TextView(this);
            sub.setText(meta);
            sub.setTypeface(mNorm);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            sub.setTextColor(M3.INK2);
            tc.addView(sub);
            row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (selected) {
                FrameLayout chk = new FrameLayout(this);
                chk.setBackground(M3.oval(mTheme.accent));
                ImageView ci = new ImageView(this);
                ci.setImageResource(R.drawable.ic_check);
                M3.tint(ci, mTheme.accentOn);
                chk.addView(ci, new FrameLayout.LayoutParams(11, 11, Gravity.CENTER));
                row.addView(chk, new LinearLayout.LayoutParams(18, 18));
            }

            if (compatible) {
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { onItemClick(f); }
                });
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { return onItemLongClick(f); }
                });
            }

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = 4;
            mContent.addView(row, rlp);
        }
    }

    private void onItemClick(File f) {
        if (f.isDirectory()) {
            mCurDir = f;
            if (!isDirRoot(mCurRoot)) mCurRoot = ROOT_INTERNAL;
            mSearch = "";
            mSearchInput.setText("");
            mSearchClear.setVisibility(View.GONE);
            renderAll();
            return;
        }
        if (mCreateMode) {
            mSaveNameInput.setText(f.getName());
            mSaveNameInput.setSelection(f.getName().length());
            return;
        }
        if (!mSelectedPaths.isEmpty()) {
            toggleSelect(f);
            return;
        }
        returnSingleResult(f, false);
    }

    private boolean onItemLongClick(File f) {
        if (f.isDirectory() || mCreateMode || !mAllowMultiple) return false;
        toggleSelect(f);
        return true;
    }

    private void toggleSelect(File f) {
        String p = f.getAbsolutePath();
        if (mSelectedPaths.contains(p)) mSelectedPaths.remove(p);
        else mSelectedPaths.add(p);
        renderAll();
    }

    private void returnSingleResult(File f, boolean grantWrite) {
        Uri uri = PickerFileProvider.uriForFile(f);
        Intent res = new Intent();
        res.setData(uri);
        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if (grantWrite) flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        res.addFlags(flags);
        setResult(RESULT_OK, res);
        finish();
    }

    private void returnSelectedResult() {
        if (mSelectedPaths.isEmpty()) return;
        List<Uri> uris = new ArrayList<Uri>();
        for (String p : mSelectedPaths) {
            File f = new File(p);
            if (f.exists() && f.isFile()) uris.add(PickerFileProvider.uriForFile(f));
        }
        if (uris.isEmpty()) return;
        Intent res = new Intent();
        if (uris.size() == 1) {
            res.setData(uris.get(0));
        } else {
            ClipData clip = ClipData.newRawUri("files", uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            res.setClipData(clip);
            res.setData(uris.get(0));
        }
        res.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        setResult(RESULT_OK, res);
        finish();
    }

    private void handleCreateSave() {
        String name = mSaveNameInput.getText() != null ? mSaveNameInput.getText().toString().trim() : "";
        if (name.length() == 0 || name.contains("/") || name.contains("..")) {
            Toast.makeText(this, "Enter a valid file name", Toast.LENGTH_SHORT).show();
            return;
        }
        File dir = (mCurDir != null && mCurDir.isDirectory()) ? mCurDir : mDownloadsDir;
        if (!dir.exists()) dir.mkdirs();
        final File target = new File(dir, name);
        if (target.exists()) {
            M3Dialog.showConfirm(this, "Replace file?",
                    "\"" + name + "\" already exists. Replace it?", "Replace",
                    mTheme.accent, mTheme.accentOn, new M3Dialog.OnConfirm() {
                        @Override public void onConfirm() { createAndReturn(target); }
                    });
            return;
        }
        createAndReturn(target);
    }

    private void createAndReturn(File target) {
        try {
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (!target.exists() && !target.createNewFile()) {
                Toast.makeText(this, "Could not create file", Toast.LENGTH_SHORT).show();
                return;
            }
            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(target)));
            returnSingleResult(target, true);
        } catch (Throwable e) {
            Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void showSortDialog() {
        final String[] opts = new String[] { "Newest first", "Name (A–Z)", "Name (Z–A)", "Largest first" };
        M3Dialog.showActions(this, "Sort by", opts, new M3Dialog.OnIndex() {
            @Override public void onSelect(int idx) {
                mSortMode = idx;
                renderContent();
            }
        });
    }

    private void showNewFolderDialog() {
        M3Dialog.showInput(this, "New folder", null, "Folder name", "Create",
                mTheme.accent, mTheme.accentOn, new M3Dialog.OnText() {
                    @Override public void onSubmit(String n) {
                        if (n.length() == 0) return;
                        File dir = (mCurDir != null && mCurDir.isDirectory()) ? mCurDir : mDownloadsDir;
                        File nf = new File(dir, n);
                        Toast.makeText(FilePickerActivity.this,
                                nf.mkdirs() ? "Folder created" : "Could not create", Toast.LENGTH_SHORT).show();
                        renderContent();
                    }
                });
    }

    private List<File> loadItems() {
        List<File> out = new ArrayList<File>();
        if (mSearch.length() > 0 && !isDirRoot(mCurRoot)) {
            scanRec(mInternalRoot, out, 0, 200);
            return out;
        }
        if (isDirRoot(mCurRoot)) {
            File d = (mCurDir != null && mCurDir.exists()) ? mCurDir : mDownloadsDir;
            File[] arr = d.listFiles();
            if (arr != null) out.addAll(Arrays.asList(arr));
            return out;
        }
        if (mCurRoot == ROOT_IMAGES || mCurRoot == ROOT_VIDEOS || mCurRoot == ROOT_AUDIO) {
            Uri uri = mCurRoot == ROOT_IMAGES ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    : (mCurRoot == ROOT_VIDEOS ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
            Cursor c = null;
            try {
                c = getContentResolver().query(uri, new String[] { MediaStore.MediaColumns.DATA },
                        null, null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC");
                if (c != null) {
                    while (c.moveToNext()) {
                        String p = c.getString(0);
                        if (p != null) {
                            File f = new File(p);
                            if (f.exists() && f.isFile()) out.add(f);
                        }
                    }
                }
            } catch (Throwable ignored) {} finally {
                if (c != null) c.close();
            }
            if (!out.isEmpty()) return out;
            scanCategoryRec(mInternalRoot, mCurRoot, out, 0);
            return out;
        }
        if (mCurRoot == ROOT_DOCS) {
            scanCategoryRec(mInternalRoot, ROOT_DOCS, out, 0);
            return out;
        }
        // ROOT_RECENT
        scanRec(mInternalRoot, out, 0, 180);
        return out;
    }

    private void scanRec(File dir, List<File> out, int depth, int cap) {
        if (dir == null || depth > 4 || out.size() >= cap) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (out.size() >= cap) return;
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) scanRec(f, out, depth + 1, cap);
            else out.add(f);
        }
    }

    private void scanCategoryRec(File dir, int root, List<File> out, int depth) {
        if (dir == null || depth > 4 || out.size() >= 180) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) scanCategoryRec(f, root, out, depth + 1);
            else {
                String n = f.getName().toLowerCase(Locale.US);
                if (root == ROOT_IMAGES && isImageExt(n)) out.add(f);
                else if (root == ROOT_VIDEOS && ends(n, ".mp4", ".3gp", ".mkv", ".avi", ".webm")) out.add(f);
                else if (root == ROOT_AUDIO && ends(n, ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac")) out.add(f);
                else if (root == ROOT_DOCS && ends(n, ".pdf", ".txt", ".doc", ".docx", ".md", ".csv", ".json", ".xml")) out.add(f);
            }
        }
    }

    private void sortFiles(List<File> list) {
        Collections.sort(list, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                if (mSortMode == SORT_NAME_ASC) return a.getName().compareToIgnoreCase(b.getName());
                if (mSortMode == SORT_NAME_DESC) return b.getName().compareToIgnoreCase(a.getName());
                if (mSortMode == SORT_SIZE_DESC) return Long.compare(b.length(), a.length());
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
    }

    private void loadThumbAsync(final File file, final ThumbView target) {
        final String key = file.getAbsolutePath() + "@" + file.lastModified();
        Bitmap cached = mThumbCache != null ? mThumbCache.get(key) : null;
        if (cached != null && !cached.isRecycled()) {
            target.setBitmap(cached);
            return;
        }
        if (mThumbPool == null) return;
        final int gen = mRenderGen;
        mThumbPool.execute(new Runnable() {
            @Override public void run() {
                if (gen != mRenderGen) return;
                final Bitmap bmp = decodeThumb(file);
                if (bmp == null) return;
                if (mThumbCache != null) mThumbCache.put(key, bmp);
                if (gen != mRenderGen) return;
                mUi.post(new Runnable() {
                    @Override public void run() {
                        if (gen == mRenderGen && file.getAbsolutePath().equals(target.getTag())) {
                            target.setBitmap(bmp);
                        }
                    }
                });
            }
        });
    }

    private static Bitmap decodeThumb(File file) {
        try {
            BitmapFactory.Options b = new BitmapFactory.Options();
            b.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), b);
            if (b.outWidth <= 0 || b.outHeight <= 0) return null;
            int sample = 1;
            int minDim = Math.min(b.outWidth, b.outHeight);
            while (minDim / (sample * 2) >= THUMB_PX) sample *= 2;

            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap raw = BitmapFactory.decodeFile(file.getAbsolutePath(), o);
            if (raw == null) return null;
            int side = Math.min(raw.getWidth(), raw.getHeight());
            int x = (raw.getWidth() - side) / 2;
            int y = (raw.getHeight() - side) / 2;
            Bitmap sq = Bitmap.createBitmap(raw, x, y, side, side);
            Bitmap scaled = Bitmap.createScaledBitmap(sq, THUMB_PX, THUMB_PX, true);
            if (sq != raw && sq != scaled) sq.recycle();
            if (raw != scaled) raw.recycle();
            return scaled;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final class ThumbView extends View {
        private Bitmap mBmp;
        private final float mRadius;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final Path mPath = new Path();

        ThumbView(Context ctx, float radius) {
            super(ctx);
            mRadius = radius;
            mBg.setColor(M3.CARD);
        }

        void setBitmap(Bitmap b) {
            mBmp = b;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            mRect.set(0f, 0f, w, h);
            mPath.reset();
            mPath.addRoundRect(mRect, mRadius, mRadius, Path.Direction.CW);
            c.save();
            c.clipPath(mPath);
            if (mBmp != null && !mBmp.isRecycled()) {
                c.drawBitmap(mBmp, null, mRect, mPaint);
            } else {
                c.drawRect(mRect, mBg);
            }
            c.restore();
        }
    }

    private String defaultCreateFilename() {
        String ext = ".txt";
        if (mPrimaryMime != null) {
            if (mPrimaryMime.startsWith("image/png")) ext = ".png";
            else if (mPrimaryMime.startsWith("image/")) ext = ".jpg";
            else if (mPrimaryMime.contains("pdf")) ext = ".pdf";
            else if (mPrimaryMime.contains("json")) ext = ".json";
            else if (mPrimaryMime.startsWith("audio/")) ext = ".mp3";
            else if (mPrimaryMime.startsWith("video/")) ext = ".mp4";
        }
        return "document" + ext;
    }

    private static boolean isImageExt(String n) {
        return ends(n, ".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp");
    }

    private static boolean ends(String s, String... exts) {
        for (String e : exts) if (s.endsWith(e)) return true;
        return false;
    }

    private static int iconFor(File f) {
        if (f.isDirectory()) return R.drawable.ic_folder;
        String n = f.getName().toLowerCase(Locale.US);
        if (isImageExt(n)) return R.drawable.ic_chip_image;
        if (ends(n, ".mp4", ".3gp", ".mkv", ".avi", ".webm")) return R.drawable.ic_chip_video;
        if (ends(n, ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac")) return R.drawable.ic_chip_audio;
        if (n.endsWith(".apk")) return R.drawable.ic_apk;
        return R.drawable.ic_chip_doc;
    }

    private int badgeColorFor(File f) {
        if (f.isDirectory()) return mTheme.accent;
        String n = f.getName().toLowerCase(Locale.US);
        if (isImageExt(n)) return 0xFFF5A97F;
        if (ends(n, ".mp4", ".3gp", ".mkv", ".avi", ".webm")) return 0xFFF28FAD;
        if (ends(n, ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac")) return 0xFFB4BEFE;
        if (n.endsWith(".apk")) return 0xFFA6DA95;
        return 0xFF8BD5CA;
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024f);
        return String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f));
    }

    private ImageView makeIconBtn(int res, View.OnClickListener click) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(3, 3, 3, 3);
        iv.setOnClickListener(click);
        return iv;
    }
}
