package com.tassve.gallery;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ground-up Pixel Material 3 Gallery (240x320 LDPI, API 19 pure Java).
 * Tabs: Photos (sticky date headers + fast scroll) | Albums (2-col) | Search.
 */
public final class GalleryActivity extends Activity {
    private static final int TAB_PHOTOS = 0;
    private static final int TAB_ALBUMS = 1;
    private static final int TAB_SEARCH = 2;

    private static final int FILTER_ALL = 0;
    private static final int FILTER_PHOTOS = 1;
    private static final int FILTER_VIDEOS = 2;
    private static final int FILTER_FAVS = 3;

    private static final int REQ_EDIT = 501;
    private static final int REQ_SETTINGS = 502;

    private GalleryTheme mTheme;
    private GalleryPrefs mPrefs;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mBg = Executors.newSingleThreadExecutor();
    private boolean mReg = false;

    private boolean mPickerMode = false;
    private String mPickMime = "*/*";

    private int mTab = TAB_PHOTOS;
    private int mFilter = FILTER_ALL;
    private String mQuery = "";
    private String mOpenAlbumId = null;
    private String mOpenAlbumName = null;

    private final List<MediaItem> mAll = new ArrayList<MediaItem>();
    private final List<MediaItem> mTrash = new ArrayList<MediaItem>();
    private final List<MediaRepository.Album> mAlbums = new ArrayList<MediaRepository.Album>();
    private final List<MediaItem> mActiveList = new ArrayList<MediaItem>();
    private final Set<String> mSelected = new LinkedHashSet<String>();
    private boolean mSelectMode = false;

    private final List<GridRow> mRows = new ArrayList<GridRow>();
    private GridAdapter mAdapter;

    // UI refs
    private LinearLayout mHeader;
    private TextView mHeaderTitle;
    private ImageView mBackBtn;
    private ImageView mSettingsBtn;
    private TextView mEmptyTrashBtn;
    private LinearLayout mSelectBar;
    private TextView mSelectCount;
    private FrameLayout mContentHost;
    private FrameLayout mPhotosWrap;
    private ListView mListView;
    private TextView mStickyHeader;
    private TextView mScrubBubble;
    private View mScrubRail;
    private ScrollView mAlbumsScroll;
    private LinearLayout mAlbumsGrid;
    private LinearLayout mSearchWrap;
    private EditText mSearchInput;
    private LinearLayout mChipRow;
    private ListView mSearchListView;
    private TextView mEmptyView;
    private FrameLayout mBottomNavWrap;
    private View mNavPill;
    private final LinearLayout[] mNavTabs = new LinearLayout[3];
    private final ImageView[] mNavIcons = new ImageView[3];
    private final TextView[] mNavLabels = new TextView[3];
    private LinearLayout mSelectActionBar;
    private TextView mSelDelLbl;
    private ImageView mSelDelIcon;
    private LinearLayout mSnackbar;
    private TextView mSnackText;
    private TextView mSnackAction;
    private Runnable mSnackUndo;
    private MediaViewerView mViewer;

    private float mPillPos = 0f;
    private ValueAnimator mPillAnim;
    private final Runnable mHideBubble = new Runnable() {
        @Override public void run() { mScrubBubble.setVisibility(View.GONE); }
    };
    private final Runnable mHideSnack = new Runnable() {
        @Override public void run() { mSnackbar.setVisibility(View.GONE); }
    };

    private static final class GridRow {
        boolean isHeader;
        String header;
        final List<MediaItem> items = new ArrayList<MediaItem>();
        final List<Integer> indices = new ArrayList<Integer>();
    }

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mTheme.refresh(c, i);
            applyTheme();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mTheme = new GalleryTheme(this);
        mPrefs = new GalleryPrefs(this);
        parseIntent(getIntent());
        buildUi();
        applyTheme();
        reloadData();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        parseIntent(intent);
        reloadData();
    }

    private void parseIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        mPickerMode = Intent.ACTION_PICK.equals(action) || Intent.ACTION_GET_CONTENT.equals(action);
        String t = intent.getType();
        mPickMime = (t != null && t.length() > 0) ? t.toLowerCase(Locale.US) : "*/*";
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) {
            registerReceiver(mThemeRx, new IntentFilter(GalleryTheme.ACTION_THEME));
            mReg = true;
        }
        mTheme.refresh(this, null);
        applyTheme();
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
        mBg.shutdownNow();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SETTINGS || (req == REQ_EDIT && res == RESULT_OK)) {
            reloadData();
            if (req == REQ_EDIT && res == RESULT_OK && mViewer.isOpen()) {
                mViewer.close();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (mViewer.isOpen()) {
            if (mViewer.isSheetOpen()) mViewer.hideInfoSheet();
            else mViewer.close();
            return;
        }
        if (mSelectMode) {
            exitSelectMode();
            return;
        }
        if (mOpenAlbumId != null) {
            mOpenAlbumId = null;
            mOpenAlbumName = null;
            mTab = TAB_ALBUMS;
            renderCurrentView();
            return;
        }
        super.onBackPressed();
    }

    private void buildUi() {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(GalleryTheme.WINDOW);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // Top Header
        mHeader = new LinearLayout(this);
        mHeader.setOrientation(LinearLayout.HORIZONTAL);
        mHeader.setGravity(Gravity.CENTER_VERTICAL);
        mHeader.setPadding(10, GalleryTheme.STATUS_PAD + 4, 8, 6);
        mBackBtn = mTheme.icon(this, R.drawable.ic_back, GalleryTheme.INK);
        mBackBtn.setPadding(4, 4, 4, 4);
        mBackBtn.setVisibility(View.GONE);
        mBackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        mHeader.addView(mBackBtn, new LinearLayout.LayoutParams(26, 26));

        mHeaderTitle = mTheme.label(this, mPickerMode ? "Select media" : "Gallery", 14.5f, GalleryTheme.INK, true);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hlp.leftMargin = 2;
        mHeader.addView(mHeaderTitle, hlp);

        mEmptyTrashBtn = mTheme.label(this, "Empty", 9.5f, GalleryTheme.DANGER, true);
        mEmptyTrashBtn.setPadding(10, 5, 10, 5);
        mEmptyTrashBtn.setBackground(GalleryTheme.pressable(GalleryTheme.DANGER_BG, 0xFF7A2628, 12f));
        mEmptyTrashBtn.setVisibility(View.GONE);
        mEmptyTrashBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmEmptyTrash(); }
        });
        mHeader.addView(mEmptyTrashBtn);

        mSettingsBtn = mTheme.icon(this, R.drawable.ic_settings, GalleryTheme.INK2);
        mSettingsBtn.setPadding(5, 5, 5, 5);
        mSettingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivityForResult(new Intent(GalleryActivity.this, GallerySettingsActivity.class), REQ_SETTINGS);
                if (mTheme.animScale > 0f) overridePendingTransition(android.R.anim.slide_in_left, 0);
            }
        });
        mHeader.addView(mSettingsBtn, new LinearLayout.LayoutParams(26, 26));
        col.addView(mHeader);

        // Contextual multi-select header
        mSelectBar = new LinearLayout(this);
        mSelectBar.setOrientation(LinearLayout.HORIZONTAL);
        mSelectBar.setGravity(Gravity.CENTER_VERTICAL);
        mSelectBar.setPadding(6, GalleryTheme.STATUS_PAD + 4, 8, 6);
        mSelectBar.setBackgroundColor(GalleryTheme.CARD);
        mSelectBar.setVisibility(View.GONE);
        ImageView closeSel = mTheme.icon(this, R.drawable.ic_close, GalleryTheme.INK);
        closeSel.setPadding(4, 4, 4, 4);
        closeSel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitSelectMode(); }
        });
        mSelectBar.addView(closeSel, new LinearLayout.LayoutParams(26, 26));
        mSelectCount = mTheme.label(this, "0 selected", 12.5f, GalleryTheme.INK, true);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sclp.leftMargin = 6;
        mSelectBar.addView(mSelectCount, sclp);
        ImageView selAll = mTheme.icon(this, R.drawable.ic_select_all, GalleryTheme.INK2);
        selAll.setPadding(4, 4, 4, 4);
        selAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleSelectAll(); }
        });
        mSelectBar.addView(selAll, new LinearLayout.LayoutParams(26, 26));
        col.addView(mSelectBar);

        // Content host
        mContentHost = new FrameLayout(this);

        // 1. Photos tab (with sticky date header + fast-scroll scrubber)
        mPhotosWrap = new FrameLayout(this);
        mListView = new ListView(this);
        mListView.setDivider(null);
        mListView.setDividerHeight(0);
        mListView.setCacheColorHint(Color.TRANSPARENT);
        mListView.setVerticalScrollBarEnabled(false);
        mAdapter = new GridAdapter();
        mListView.setAdapter(mAdapter);
        mListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int state) {}
            @Override public void onScroll(AbsListView v, int first, int vis, int total) {
                updateStickyHeader(first);
            }
        });
        mPhotosWrap.addView(mListView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mStickyHeader = mTheme.label(this, "", 10.2f, GalleryTheme.INK, true);
        mStickyHeader.setBackgroundColor(GalleryTheme.withAlpha(GalleryTheme.WINDOW, 0xE6));
        mStickyHeader.setPadding(10, 4, 10, 4);
        mStickyHeader.setVisibility(View.GONE);
        mPhotosWrap.addView(mStickyHeader, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        mScrubRail = new View(this);
        mScrubRail.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (mRows.isEmpty()) return false;
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                    float f = Math.max(0f, Math.min(1f, ev.getY() / Math.max(1f, v.getHeight())));
                    int rowIdx = Math.min(mRows.size() - 1, Math.round(f * (mRows.size() - 1)));
                    mListView.setSelection(rowIdx);
                    String dateTxt = headerForRow(rowIdx);
                    if (dateTxt != null && dateTxt.length() > 0) {
                        mScrubBubble.setText(dateTxt);
                        mScrubBubble.setVisibility(View.VISIBLE);
                        mMain.removeCallbacks(mHideBubble);
                        mMain.postDelayed(mHideBubble, 900);
                    }
                    return true;
                }
                return false;
            }
        });
        mPhotosWrap.addView(mScrubRail, new FrameLayout.LayoutParams(
                18, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));

        mScrubBubble = mTheme.label(this, "", 9.5f, GalleryTheme.INK, true);
        mScrubBubble.setPadding(10, 5, 10, 5);
        mScrubBubble.setVisibility(View.GONE);
        FrameLayout.LayoutParams sblp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL | Gravity.END);
        sblp.rightMargin = 22;
        mPhotosWrap.addView(mScrubBubble, sblp);
        mContentHost.addView(mPhotosWrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. Albums tab (2-column rounded cards)
        mAlbumsScroll = new ScrollView(this);
        mAlbumsScroll.setVisibility(View.GONE);
        mAlbumsGrid = new LinearLayout(this);
        mAlbumsGrid.setOrientation(LinearLayout.VERTICAL);
        mAlbumsGrid.setPadding(8, 2, 8, 12);
        mAlbumsScroll.addView(mAlbumsGrid);
        mContentHost.addView(mAlbumsScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 3. Search tab
        mSearchWrap = new LinearLayout(this);
        mSearchWrap.setOrientation(LinearLayout.VERTICAL);
        mSearchWrap.setVisibility(View.GONE);

        LinearLayout searchPill = new LinearLayout(this);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setPadding(10, 0, 8, 0);
        searchPill.setBackground(GalleryTheme.roundRectStroke(GalleryTheme.CARD, 18f, GalleryTheme.OUTLINE, 1));
        searchPill.addView(mTheme.icon(this, R.drawable.ic_search, GalleryTheme.INK2),
                new LinearLayout.LayoutParams(15, 15));
        mSearchInput = new EditText(this);
        mSearchInput.setHint("Search photos, folders, date");
        mSearchInput.setHintTextColor(GalleryTheme.HINT);
        mSearchInput.setTextColor(GalleryTheme.INK);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        mSearchInput.setTypeface(mTheme.norm);
        mSearchInput.setBackgroundColor(Color.TRANSPARENT);
        mSearchInput.setSingleLine(true);
        mSearchInput.setPadding(8, 6, 4, 6);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                mQuery = s.toString().trim().toLowerCase(Locale.US);
                rebuildActiveGrid();
            }
        });
        searchPill.addView(mSearchInput, new LinearLayout.LayoutParams(0, 30, 1f));
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        splp.setMargins(8, 2, 8, 6);
        mSearchWrap.addView(searchPill, splp);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        mChipRow = new LinearLayout(this);
        mChipRow.setPadding(8, 0, 8, 6);
        hsv.addView(mChipRow);
        mSearchWrap.addView(hsv);

        mSearchListView = new ListView(this);
        mSearchListView.setDivider(null);
        mSearchListView.setDividerHeight(0);
        mSearchListView.setCacheColorHint(Color.TRANSPARENT);
        mSearchListView.setAdapter(mAdapter);
        mSearchWrap.addView(mSearchListView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mContentHost.addView(mSearchWrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Empty state
        mEmptyView = mTheme.label(this, "No media yet", 11f, GalleryTheme.HINT, false);
        mEmptyView.setGravity(Gravity.CENTER);
        mEmptyView.setVisibility(View.GONE);
        mContentHost.addView(mEmptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        col.addView(mContentHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom M3 Navigation Bar (Photos | Albums | Search) w/ sliding indicator pill
        mBottomNavWrap = new FrameLayout(this);
        mBottomNavWrap.setBackgroundColor(GalleryTheme.CARD);
        mNavPill = new View(this);
        mNavPill.setBackground(GalleryTheme.roundRect(mTheme.containerColor(), 11f));
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(44, 21, Gravity.TOP | Gravity.START);
        pillLp.topMargin = 5;
        mBottomNavWrap.addView(mNavPill, pillLp);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setPadding(0, 5, 0, 5);
        String[] navTitles = {"Photos", "Albums", "Search"};
        int[] navIcons = {R.drawable.ic_nav_photos, R.drawable.ic_nav_albums, R.drawable.ic_nav_search};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView iv = mTheme.icon(this, navIcons[i], GalleryTheme.INK2);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(16, 16);
            ilp.topMargin = 2;
            tab.addView(iv, ilp);
            TextView tv = mTheme.label(this, navTitles[i], 8.5f, GalleryTheme.INK2, false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = 4;
            tab.addView(tv, tlp);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(idx); }
            });
            mNavTabs[i] = tab;
            mNavIcons[i] = iv;
            mNavLabels[i] = tv;
            navRow.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        mBottomNavWrap.addView(navRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(mBottomNavWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Contextual multi-select bottom action bar
        mSelectActionBar = new LinearLayout(this);
        mSelectActionBar.setOrientation(LinearLayout.HORIZONTAL);
        mSelectActionBar.setGravity(Gravity.CENTER);
        mSelectActionBar.setBackgroundColor(GalleryTheme.CARD);
        mSelectActionBar.setPadding(4, 6, 4, 6);
        mSelectActionBar.setVisibility(View.GONE);
        mSelectActionBar.addView(selActionBtn(R.drawable.ic_share, "Share", new View.OnClickListener() {
            @Override public void onClick(View v) {
                MediaRepository.shareItems(GalleryActivity.this, selectedItems());
                exitSelectMode();
            }
        }));
        mSelectActionBar.addView(selActionBtn(R.drawable.ic_fav_filled, "Fav", new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (MediaItem it : selectedItems()) {
                    if (!it.isTrashed) mPrefs.setFavorite(it.path, true);
                }
                Toast.makeText(GalleryActivity.this, "Added to Favorites", Toast.LENGTH_SHORT).show();
                exitSelectMode();
                reloadData();
            }
        }));
        mSelectActionBar.addView(selActionBtn(R.drawable.ic_folder_move, "Move", new View.OnClickListener() {
            @Override public void onClick(View v) { promptCopyOrMove(); }
        }));
        LinearLayout delCol = new LinearLayout(this);
        delCol.setOrientation(LinearLayout.VERTICAL);
        delCol.setGravity(Gravity.CENTER);
        mSelDelIcon = mTheme.icon(this, R.drawable.ic_delete, GalleryTheme.INK);
        mSelDelLbl = mTheme.label(this, "Trash", 8.2f, GalleryTheme.INK2, false);
        delCol.addView(mSelDelIcon, new LinearLayout.LayoutParams(16, 16));
        delCol.addView(mSelDelLbl);
        delCol.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { deleteSelected(); }
        });
        mSelectActionBar.addView(delCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(mSelectActionBar);

        outer.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Floating M3 Undo Snackbar
        mSnackbar = new LinearLayout(this);
        mSnackbar.setOrientation(LinearLayout.HORIZONTAL);
        mSnackbar.setGravity(Gravity.CENTER_VERTICAL);
        mSnackbar.setPadding(12, 7, 8, 7);
        mSnackbar.setVisibility(View.GONE);
        mSnackText = mTheme.label(this, "", 9.8f, GalleryTheme.INK, false);
        mSnackbar.addView(mSnackText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mSnackAction = mTheme.label(this, "Undo", 9.8f, mTheme.accent, true);
        mSnackAction.setPadding(8, 3, 6, 3);
        mSnackAction.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mMain.removeCallbacks(mHideSnack);
                mSnackbar.setVisibility(View.GONE);
                if (mSnackUndo != null) mSnackUndo.run();
            }
        });
        mSnackbar.addView(mSnackAction);
        FrameLayout.LayoutParams snlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        snlp.setMargins(10, 0, 10, 50);
        outer.addView(mSnackbar, snlp);

        // Full-screen inline MediaViewerView overlay
        mViewer = new MediaViewerView(this, mTheme, mPrefs, new MediaViewerView.Callbacks() {
            @Override public void onClosed() { renderCurrentView(); }
            @Override public void onDataChanged() { reloadData(); }
            @Override public void onEditRequested(MediaItem item) {
                Intent i = new Intent(GalleryActivity.this, PhotoEditorActivity.class);
                i.putExtra("path", item.path);
                startActivityForResult(i, REQ_EDIT);
            }
            @Override public void onDeleteRequested(MediaItem item) { deleteSingle(item); }
            @Override public void onRestoreRequested(MediaItem item) { restoreSingle(item); }
        });
        outer.addView(mViewer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(outer);
        rebuildChips();
        mBottomNavWrap.post(new Runnable() {
            @Override public void run() { positionNavPill(mTab); }
        });
    }

    private LinearLayout selActionBtn(int resId, String lbl, View.OnClickListener clk) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.addView(mTheme.icon(this, resId, GalleryTheme.INK), new LinearLayout.LayoutParams(16, 16));
        ll.addView(mTheme.label(this, lbl, 8.2f, GalleryTheme.INK2, false));
        ll.setOnClickListener(clk);
        ll.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return ll;
    }

    private void applyTheme() {
        mNavPill.setBackground(GalleryTheme.roundRect(mTheme.containerColor(), 11f));
        mScrubBubble.setBackground(GalleryTheme.roundRectStroke(GalleryTheme.DIALOG_BG, 10f, GalleryTheme.OUTLINE, 1));
        mSnackbar.setBackground(GalleryTheme.roundRectStroke(GalleryTheme.DIALOG_BG, 12f, GalleryTheme.OUTLINE, 1));
        mSnackAction.setTextColor(mTheme.accent);
        updateNavColors();
        rebuildChips();
        mViewer.syncTheme();
    }

    private void switchTab(int next) {
        if (next == mTab && mOpenAlbumId == null) return;
        mOpenAlbumId = null;
        mOpenAlbumName = null;
        mTab = next;
        animateNavPill(next);
        renderCurrentView();
    }

    private void animateNavPill(final int target) {
        if (mPillAnim != null) mPillAnim.cancel();
        long dur = mTheme.ms(200);
        if (dur <= 0L) {
            mPillPos = target;
            positionNavPill(target);
            updateNavColors();
            return;
        }
        mPillAnim = ValueAnimator.ofFloat(mPillPos, target);
        mPillAnim.setDuration(dur);
        mPillAnim.setInterpolator(new DecelerateInterpolator(2.2f));
        mPillAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                mPillPos = (Float) a.getAnimatedValue();
                positionNavPill(mPillPos);
            }
        });
        mPillAnim.start();
        updateNavColors();
    }

    private void positionNavPill(float pos) {
        float w = mBottomNavWrap.getWidth();
        if (w <= 0) w = 240f;
        float seg = w / 3f;
        float cx = seg * (pos + 0.5f);
        mNavPill.setTranslationX(cx - 22f);
    }

    private void updateNavColors() {
        int[] off = {R.drawable.ic_nav_photos, R.drawable.ic_nav_albums, R.drawable.ic_nav_search};
        int[] on = {R.drawable.ic_nav_photos_filled, R.drawable.ic_nav_albums_filled, R.drawable.ic_nav_search_filled};
        for (int i = 0; i < 3; i++) {
            boolean sel = (i == mTab);
            mNavIcons[i].setImageResource(sel ? on[i] : off[i]);
            mNavIcons[i].setColorFilter(sel ? mTheme.accent : GalleryTheme.INK2, PorterDuff.Mode.SRC_IN);
            mNavLabels[i].setTextColor(sel ? mTheme.accent : GalleryTheme.INK2);
            mNavLabels[i].setTypeface(sel ? mTheme.bold : mTheme.norm);
        }
    }

    private void rebuildChips() {
        mChipRow.removeAllViews();
        String[] names = {"All", "Photos", "Videos", "Favorites"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean sel = (i == mFilter);
            TextView tv = mTheme.label(this, names[i], 9.2f,
                    sel ? mTheme.accentOn : GalleryTheme.INK, sel);
            tv.setPadding(10, 4, 10, 4);
            tv.setBackground(GalleryTheme.roundRect(sel ? mTheme.accent : GalleryTheme.PILL, 11f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = 5;
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mFilter = idx;
                    rebuildChips();
                    rebuildActiveGrid();
                }
            });
            mChipRow.addView(tv, lp);
        }
    }

    private void reloadData() {
        mBg.execute(new Runnable() {
            @Override public void run() {
                final List<MediaItem> all = MediaRepository.loadAll(GalleryActivity.this, mPrefs);
                final List<MediaItem> trash = MediaRepository.loadTrash(mPrefs);
                final List<MediaRepository.Album> albums = MediaRepository.buildAlbums(all, trash);
                mMain.post(new Runnable() {
                    @Override public void run() {
                        mAll.clear();
                        mAll.addAll(all);
                        mTrash.clear();
                        mTrash.addAll(trash);
                        mAlbums.clear();
                        mAlbums.addAll(albums);
                        renderCurrentView();
                    }
                });
            }
        });
    }

    private void renderCurrentView() {
        boolean inAlbum = (mOpenAlbumId != null);
        boolean isTrashAlbum = MediaRepository.ALBUM_TRASH.equals(mOpenAlbumId);
        mBackBtn.setVisibility(inAlbum ? View.VISIBLE : View.GONE);
        mSettingsBtn.setVisibility((!inAlbum && !mPickerMode) ? View.VISIBLE : View.GONE);
        mEmptyTrashBtn.setVisibility((isTrashAlbum && !mTrash.isEmpty()) ? View.VISIBLE : View.GONE);
        if (inAlbum) mHeaderTitle.setText(mOpenAlbumName);
        else if (mPickerMode) mHeaderTitle.setText("Select media");
        else if (mTab == TAB_PHOTOS) mHeaderTitle.setText("Photos");
        else if (mTab == TAB_ALBUMS) mHeaderTitle.setText("Albums");
        else mHeaderTitle.setText("Search");

        if (mTab == TAB_ALBUMS && !inAlbum) {
            mPhotosWrap.setVisibility(View.GONE);
            mSearchWrap.setVisibility(View.GONE);
            mAlbumsScroll.setVisibility(View.VISIBLE);
            mEmptyView.setVisibility(View.GONE);
            renderAlbums();
        } else if (mTab == TAB_SEARCH && !inAlbum) {
            mPhotosWrap.setVisibility(View.GONE);
            mAlbumsScroll.setVisibility(View.GONE);
            mSearchWrap.setVisibility(View.VISIBLE);
            rebuildActiveGrid();
        } else {
            mAlbumsScroll.setVisibility(View.GONE);
            mSearchWrap.setVisibility(View.GONE);
            mPhotosWrap.setVisibility(View.VISIBLE);
            rebuildActiveGrid();
        }
        updateNavColors();
    }

    private void rebuildActiveGrid() {
        mActiveList.clear();
        List<MediaItem> source;
        if (MediaRepository.ALBUM_TRASH.equals(mOpenAlbumId)) {
            source = mTrash;
        } else if (MediaRepository.ALBUM_FAVORITES.equals(mOpenAlbumId)) {
            source = new ArrayList<MediaItem>();
            for (MediaItem it : mAll) if (it.isFavorite) source.add(it);
        } else if (mOpenAlbumId != null) {
            source = new ArrayList<MediaItem>();
            for (MediaItem it : mAll) if (mOpenAlbumId.equals(it.folderPath)) source.add(it);
        } else {
            source = mAll;
        }

        boolean wantImg = !mPickerMode || mPickMime.startsWith("image/") || mPickMime.equals("*/*");
        boolean wantVid = !mPickerMode || mPickMime.startsWith("video/") || mPickMime.equals("*/*");
        SimpleDateFormat df = new SimpleDateFormat("MMM d yyyy EEE", Locale.US);

        for (MediaItem it : source) {
            if (it.isVideo && !wantVid) continue;
            if (!it.isVideo && !wantImg) continue;
            if (mTab == TAB_SEARCH && mOpenAlbumId == null) {
                if (mFilter == FILTER_PHOTOS && it.isVideo) continue;
                if (mFilter == FILTER_VIDEOS && !it.isVideo) continue;
                if (mFilter == FILTER_FAVS && !it.isFavorite) continue;
                if (mQuery.length() > 0) {
                    String hay = (it.name + " " + it.folderName + " " + df.format(new Date(it.dateTaken)))
                            .toLowerCase(Locale.US);
                    if (!hay.contains(mQuery)) continue;
                }
            }
            mActiveList.add(it);
        }

        // Build rows (date-grouped on Photos tab)
        mRows.clear();
        int cols = mPrefs.gridColumns();
        boolean groupByDate = (mTab == TAB_PHOTOS && mOpenAlbumId == null
                && mPrefs.sortOrder() != GalleryPrefs.SORT_NAME
                && mPrefs.sortOrder() != GalleryPrefs.SORT_SIZE);
        String curHeader = null;
        GridRow curRow = null;
        for (int i = 0; i < mActiveList.size(); i++) {
            MediaItem it = mActiveList.get(i);
            if (groupByDate) {
                String h = MediaRepository.dateHeader(it.dateTaken);
                if (!h.equals(curHeader)) {
                    curHeader = h;
                    GridRow hr = new GridRow();
                    hr.isHeader = true;
                    hr.header = h;
                    mRows.add(hr);
                    curRow = null;
                }
            }
            if (curRow == null || curRow.items.size() >= cols) {
                curRow = new GridRow();
                curRow.isHeader = false;
                mRows.add(curRow);
            }
            curRow.items.add(it);
            curRow.indices.add(i);
        }
        mAdapter.notifyDataSetChanged();
        mEmptyView.setVisibility(mActiveList.isEmpty() ? View.VISIBLE : View.GONE);
        if (mActiveList.isEmpty()) {
            mEmptyView.setText(MediaRepository.ALBUM_TRASH.equals(mOpenAlbumId) ? "Trash is empty"
                    : (mTab == TAB_SEARCH ? "No matching media" : "No media yet"));
        }
        updateStickyHeader(mListView.getFirstVisiblePosition());
    }

    private void renderAlbums() {
        mAlbumsGrid.removeAllViews();
        int cardW = 108;
        for (int i = 0; i < mAlbums.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 0, 0, 8);
            for (int j = 0; j < 2; j++) {
                int idx = i + j;
                if (idx >= mAlbums.size()) {
                    row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                    continue;
                }
                final MediaRepository.Album a = mAlbums.get(idx);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);

                FrameLayout thumbWrap = new FrameLayout(this);
                thumbWrap.setBackground(GalleryTheme.roundRect(GalleryTheme.CARD, 12f));
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                if (a.cover != null) {
                    ThumbCache.get(this).load(a.cover, cardW, iv);
                    thumbWrap.addView(iv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                } else {
                    int ic = MediaRepository.ALBUM_FAVORITES.equals(a.id) ? R.drawable.ic_fav_outline
                            : (MediaRepository.ALBUM_TRASH.equals(a.id) ? R.drawable.ic_delete : R.drawable.ic_folder);
                    ImageView ph = mTheme.icon(this, ic, GalleryTheme.HINT);
                    FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(24, 24, Gravity.CENTER);
                    thumbWrap.addView(ph, plp);
                }
                card.addView(thumbWrap, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 86));

                TextView name = mTheme.label(this, a.name, 10.5f, GalleryTheme.INK, true);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setPadding(2, 4, 2, 0);
                card.addView(name);
                TextView cnt = mTheme.label(this, a.count + (a.count == 1 ? " item" : " items"),
                        8.8f, GalleryTheme.INK2, false);
                cnt.setPadding(2, 1, 2, 0);
                card.addView(cnt);

                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mOpenAlbumId = a.id;
                        mOpenAlbumName = a.name;
                        renderCurrentView();
                    }
                });
                if (!a.virtual && a.path != null) {
                    card.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            mTheme.showConfirm(GalleryActivity.this, "Hide album?",
                                    "Hide \"" + a.name + "\" from Gallery? You can unhide it in Settings.",
                                    "Hide", false, new Runnable() {
                                        @Override public void run() {
                                            mPrefs.hideFolder(a.path);
                                            reloadData();
                                        }
                                    });
                            return true;
                        }
                    });
                }
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j == 0) clp.rightMargin = 4;
                else clp.leftMargin = 4;
                row.addView(card, clp);
            }
            mAlbumsGrid.addView(row);
        }
    }

    private void updateStickyHeader(int first) {
        if (mStickyHeader == null) return;
        boolean groupByDate = (mTab == TAB_PHOTOS && mOpenAlbumId == null
                && mPrefs.sortOrder() != GalleryPrefs.SORT_NAME
                && mPrefs.sortOrder() != GalleryPrefs.SORT_SIZE);
        if (!groupByDate || mRows.isEmpty()) {
            mStickyHeader.setVisibility(View.GONE);
            return;
        }
        View firstChild = mListView.getChildAt(0);
        if (first == 0 && (firstChild == null || firstChild.getTop() >= 0)) {
            mStickyHeader.setVisibility(View.GONE);
            return;
        }
        String h = headerForRow(first);
        if (h != null && h.length() > 0) {
            mStickyHeader.setText(h);
            mStickyHeader.setVisibility(View.VISIBLE);
        } else {
            mStickyHeader.setVisibility(View.GONE);
        }
    }

    private String headerForRow(int rowIdx) {
        for (int i = Math.min(rowIdx, mRows.size() - 1); i >= 0; i--) {
            if (mRows.get(i).isHeader) return mRows.get(i).header;
        }
        return null;
    }

    private void onThumbTap(MediaItem item, int idx, View anchor) {
        if (mSelectMode) {
            toggleSelected(item);
            return;
        }
        if (mPickerMode) {
            Intent res = new Intent();
            res.setData(item.contentUri());
            res.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            setResult(RESULT_OK, res);
            finish();
            return;
        }
        Rect r = new Rect();
        anchor.getGlobalVisibleRect(r);
        mViewer.open(new ArrayList<MediaItem>(mActiveList), idx, r);
    }

    private void toggleSelected(MediaItem item) {
        if (mSelected.contains(item.path)) mSelected.remove(item.path);
        else mSelected.add(item.path);
        if (mSelected.isEmpty()) exitSelectMode();
        else {
            mSelectCount.setText(mSelected.size() + " selected");
            mAdapter.notifyDataSetChanged();
        }
    }

    private void enterSelectMode(MediaItem first) {
        mSelectMode = true;
        mSelected.clear();
        mSelected.add(first.path);
        mHeader.setVisibility(View.GONE);
        mBottomNavWrap.setVisibility(View.GONE);
        mSelectBar.setVisibility(View.VISIBLE);
        mSelectActionBar.setVisibility(View.VISIBLE);
        mSelectCount.setText("1 selected");
        boolean isTrash = MediaRepository.ALBUM_TRASH.equals(mOpenAlbumId);
        mSelDelIcon.setImageResource(isTrash ? R.drawable.ic_restore : R.drawable.ic_delete);
        mSelDelLbl.setText(isTrash ? "Restore" : (mPrefs.trashEnabled() ? "Trash" : "Delete"));
        mAdapter.notifyDataSetChanged();
    }

    private void exitSelectMode() {
        mSelectMode = false;
        mSelected.clear();
        mSelectBar.setVisibility(View.GONE);
        mSelectActionBar.setVisibility(View.GONE);
        mHeader.setVisibility(View.VISIBLE);
        mBottomNavWrap.setVisibility(View.VISIBLE);
        mAdapter.notifyDataSetChanged();
    }

    private void toggleSelectAll() {
        if (mSelected.size() == mActiveList.size()) exitSelectMode();
        else {
            mSelected.clear();
            for (MediaItem it : mActiveList) mSelected.add(it.path);
            mSelectCount.setText(mSelected.size() + " selected");
            mAdapter.notifyDataSetChanged();
        }
    }

    private List<MediaItem> selectedItems() {
        List<MediaItem> out = new ArrayList<MediaItem>();
        for (MediaItem it : mActiveList) if (mSelected.contains(it.path)) out.add(it);
        return out;
    }

    private void deleteSingle(final MediaItem it) {
        if (mPrefs.trashEnabled()) {
            final GalleryPrefs.TrashEntry te = MediaRepository.moveToTrash(this, mPrefs, it);
            if (te != null) {
                showSnackbar("Moved to Trash", "Undo", new Runnable() {
                    @Override public void run() {
                        MediaRepository.restoreFromTrash(GalleryActivity.this, mPrefs, te.trashPath);
                        reloadData();
                    }
                });
            }
            if (mViewer.isOpen()) mViewer.close();
            reloadData();
        } else {
            mTheme.showConfirm(this, "Delete permanently?", it.name, "Delete", true, new Runnable() {
                @Override public void run() {
                    MediaRepository.deletePermanently(GalleryActivity.this, mPrefs, it);
                    if (mViewer.isOpen()) mViewer.close();
                    reloadData();
                }
            });
        }
    }

    private void restoreSingle(MediaItem it) {
        MediaRepository.restoreFromTrash(this, mPrefs, it.path);
        Toast.makeText(this, "Restored", Toast.LENGTH_SHORT).show();
        if (mViewer.isOpen()) mViewer.close();
        reloadData();
    }

    private void deleteSelected() {
        final List<MediaItem> sel = selectedItems();
        if (sel.isEmpty()) return;
        if (MediaRepository.ALBUM_TRASH.equals(mOpenAlbumId)) {
            for (MediaItem it : sel) MediaRepository.restoreFromTrash(this, mPrefs, it.path);
            exitSelectMode();
            Toast.makeText(this, "Restored " + sel.size(), Toast.LENGTH_SHORT).show();
            reloadData();
            return;
        }
        if (mPrefs.trashEnabled()) {
            final List<String> moved = new ArrayList<String>();
            for (MediaItem it : sel) {
                GalleryPrefs.TrashEntry te = MediaRepository.moveToTrash(this, mPrefs, it);
                if (te != null) moved.add(te.trashPath);
            }
            exitSelectMode();
            reloadData();
            showSnackbar("Moved " + moved.size() + " to Trash", "Undo", new Runnable() {
                @Override public void run() {
                    for (String tp : moved) MediaRepository.restoreFromTrash(GalleryActivity.this, mPrefs, tp);
                    reloadData();
                }
            });
        } else {
            mTheme.showConfirm(this, "Delete " + sel.size() + " items?",
                    "This cannot be undone.", "Delete", true, new Runnable() {
                        @Override public void run() {
                            for (MediaItem it : sel) MediaRepository.deletePermanently(GalleryActivity.this, mPrefs, it);
                            exitSelectMode();
                            reloadData();
                        }
                    });
        }
    }

    private void confirmEmptyTrash() {
        mTheme.showConfirm(this, "Empty Trash?",
                "Permanently delete " + mTrash.size() + " items?", "Empty", true, new Runnable() {
                    @Override public void run() {
                        MediaRepository.emptyTrash(mPrefs);
                        Toast.makeText(GalleryActivity.this, "Trash emptied", Toast.LENGTH_SHORT).show();
                        reloadData();
                    }
                });
    }

    private void promptCopyOrMove() {
        final List<MediaItem> sel = selectedItems();
        if (sel.isEmpty()) return;
        final List<String> folders = MediaRepository.availableFolders(mAll);
        String[] labels = new String[folders.size()];
        for (int i = 0; i < folders.size(); i++) labels[i] = new File(folders.get(i)).getName();
        mTheme.showChoiceDialog(this, "Move to folder", labels, -1, new GalleryTheme.IntCb() {
            @Override public void onSelect(final int folderIdx) {
                final File dest = new File(folders.get(folderIdx));
                mTheme.showChoiceDialog(GalleryActivity.this, dest.getName(),
                        new String[]{"Move here", "Copy here"}, 0, new GalleryTheme.IntCb() {
                            @Override public void onSelect(int mode) {
                                boolean move = (mode == 0);
                                for (MediaItem it : sel) {
                                    MediaRepository.copyOrMove(GalleryActivity.this, it, dest, move);
                                }
                                exitSelectMode();
                                Toast.makeText(GalleryActivity.this,
                                        (move ? "Moved " : "Copied ") + sel.size() + " to " + dest.getName(),
                                        Toast.LENGTH_SHORT).show();
                                reloadData();
                            }
                        });
            }
        });
    }

    private void showSnackbar(String text, String actionLabel, Runnable undo) {
        mSnackText.setText(text);
        mSnackAction.setText(actionLabel);
        mSnackUndo = undo;
        mSnackbar.setVisibility(View.VISIBLE);
        mMain.removeCallbacks(mHideSnack);
        mMain.postDelayed(mHideSnack, 4000);
    }

    private final class GridAdapter extends BaseAdapter {
        @Override public int getCount() { return mRows.size(); }
        @Override public Object getItem(int pos) { return mRows.get(pos); }
        @Override public long getItemId(int pos) { return pos; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int pos) { return mRows.get(pos).isHeader ? 0 : 1; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            GridRow row = mRows.get(pos);
            if (row.isHeader) {
                TextView tv = (convert instanceof TextView) ? (TextView) convert
                        : mTheme.label(GalleryActivity.this, "", 10.2f, GalleryTheme.INK, true);
                tv.setText(row.header);
                tv.setPadding(10, 8, 10, 4);
                return tv;
            }
            int cols = mPrefs.gridColumns();
            int gap = 2;
            int w = parent.getWidth() > 0 ? parent.getWidth() : 240;
            int cell = (w - gap * (cols + 1)) / cols;

            LinearLayout ll = new LinearLayout(GalleryActivity.this);
            ll.setOrientation(LinearLayout.HORIZONTAL);
            ll.setPadding(gap, 0, gap, gap);
            for (int i = 0; i < cols; i++) {
                FrameLayout cellWrap = new FrameLayout(GalleryActivity.this);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(cell, cell);
                if (i < cols - 1) clp.rightMargin = gap;
                if (i < row.items.size()) {
                    final MediaItem it = row.items.get(i);
                    final int idx = row.indices.get(i);
                    boolean sel = mSelected.contains(it.path);
                    cellWrap.setBackgroundColor(GalleryTheme.CARD);
                    ImageView iv = new ImageView(GalleryActivity.this);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    ThumbCache.get(GalleryActivity.this).load(it, Math.max(60, cell), iv);
                    if (sel) {
                        iv.setScaleX(0.88f);
                        iv.setScaleY(0.88f);
                    }
                    cellWrap.addView(iv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                    if (it.isVideo) {
                        TextView badge = mTheme.label(GalleryActivity.this,
                                MediaItem.formatDuration(it.durationMs), 7.8f, 0xFFFFFFFF, true);
                        badge.setPadding(4, 1, 4, 1);
                        badge.setBackground(GalleryTheme.roundRect(0xAA000000, 6f));
                        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                                Gravity.BOTTOM | Gravity.END);
                        blp.setMargins(0, 0, 3, 3);
                        cellWrap.addView(badge, blp);
                    }
                    if (it.isFavorite && !mSelectMode) {
                        ImageView fav = mTheme.icon(GalleryActivity.this, R.drawable.ic_fav_filled, mTheme.accent);
                        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(11, 11, Gravity.BOTTOM | Gravity.START);
                        flp.setMargins(3, 0, 0, 3);
                        cellWrap.addView(fav, flp);
                    }
                    if (mSelectMode) {
                        ImageView chk = mTheme.icon(GalleryActivity.this, R.drawable.ic_check,
                                sel ? mTheme.accentOn : Color.TRANSPARENT);
                        GradientDrawable cd = new GradientDrawable();
                        cd.setShape(GradientDrawable.OVAL);
                        if (sel) cd.setColor(mTheme.accent);
                        else { cd.setColor(0x66000000); cd.setStroke(2, 0xFFFFFFFF); }
                        chk.setBackground(cd);
                        chk.setPadding(2, 2, 2, 2);
                        FrameLayout.LayoutParams chlp = new FrameLayout.LayoutParams(15, 15, Gravity.TOP | Gravity.START);
                        chlp.setMargins(3, 3, 0, 0);
                        cellWrap.addView(chk, chlp);
                    }
                    cellWrap.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { onThumbTap(it, idx, v); }
                    });
                    if (!mPickerMode) {
                        cellWrap.setOnLongClickListener(new View.OnLongClickListener() {
                            @Override public boolean onLongClick(View v) {
                                if (!mSelectMode) enterSelectMode(it);
                                else toggleSelected(it);
                                return true;
                            }
                        });
                    }
                }
                ll.addView(cellWrap, clp);
            }
            return ll;
        }
    }
}
