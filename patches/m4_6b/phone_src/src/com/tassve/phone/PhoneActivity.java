package com.tassve.phone;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * TassVE Phone — 1:1 pure-Java API 19 replica of Google Phone v250
 * (com.google.android.dialer M3 Expressive), scaled for 240x320 LDPI:
 *  - Top Search pill + slide-in Navigation Drawer (Contacts, Settings, Clear call history)
 *  - 4-tab short M3 Bottom Navigation bar (menu/0x7f100009): Home | Contacts | Keypad | Voicemail
 *  - Home tab merges Favorites horizontal carousel + grouped M3 Recents call cards (0x7f0e004d)
 *  - Keypad tab opens rounded dialpad sheet with suggested contact match & zero digit clipping
 *  - Live com.tassve.ACTION_THEME_CHANGED & Settings.Global.animator_duration_scale reactivity
 */
public final class PhoneActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";

    // Mini Pixel OLED Dark tokens (docs/m4_design_system.md) + Google Phone v250 call colors
    private static final int WINDOW = 0xFF121116;
    private static final int NAV_BG = 0xFF17151D;
    private static final int CARD = 0xFF1D1B24;
    private static final int CARD_PRS = 0xFF2A2734;
    private static final int PILL = 0xFF262430;
    private static final int PILL_PRS = 0xFF393548;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int CALL_GREEN = 0xFF1E8E3E; // v250 0x7f06008e
    private static final int CALL_GREEN_PRS = 0xFF177030;
    private static final int MISSED_RED = 0xFFF28B82;
    private static final int[] AVATAR_PAL = { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B, 0xFFF2B8D4, 0xFFD0BCFF };

    // Requested order left -> right: Keypad (0) | Recents (1, default) | Contacts (2)
    private static final int TAB_KEYPAD = 0;
    private static final int TAB_HOME = 1;
    private static final int TAB_CONTACTS = 2;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private int mTab = TAB_HOME;
    private boolean mDrawerOpen = false;
    private boolean mReg = false;
    private String mQuery = "";
    private String mExpandedKey = "";
    private final StringBuilder mDigits = new StringBuilder();
    private final List<ContactRow> mAllContacts = new ArrayList<ContactRow>();
    private final List<CallGroup> mCallGroups = new ArrayList<CallGroup>();

    private Typeface mBold, mNorm;
    private FrameLayout mRoot;
    private LinearLayout mMainCol, mSearchPill, mContentWrap, mNavRow;
    private FrameLayout mNavWrap, mDrawerOverlay, mAddContactFab;
    private View mNavIndicator, mDrawerScrim;
    private LinearLayout mDrawerPanel, mKeypadSheet, mMatchRow, mCreateContactRow;
    private ScrollView mListScroll;
    private HorizontalScrollView mDigitsScroll;
    private EditText mSearchInput;
    private ImageView mMenuBtn, mSearchClear, mVoiceBtn, mBsBtn, mCallBtnIcon;
    private TextView mDigitsView, mMatchName, mMatchNum, mCallBtnTxt, mDrawerHeader;
    private LinearLayout mCallBtn;
    private final ImageView[] mNavIcon = new ImageView[3];
    private final TextView[] mNavLbl = new TextView[3];
    private final List<DialKeyView> mDialKeys = new ArrayList<DialKeyView>();
    private final List<TextView> mSectionHeaders = new ArrayList<TextView>();
    private int mNavTabW = 0;
    private int mPrevContentTab = TAB_HOME;

    private final SimpleDateFormat mTimeOnly = new SimpleDateFormat("HH:mm", Locale.US);
    private final SimpleDateFormat mDateShort = new SimpleDateFormat("MMM d", Locale.US);

    private static final class ContactRow {
        final long id;
        final String name, number;
        final boolean starred;
        ContactRow(long i, String n, String p, boolean s) { id = i; name = n; number = p; starred = s; }
    }

    private static final class CallGroup {
        final String number, name, bucket, key;
        final int type, count;
        final long date;
        CallGroup(String num, String nm, int t, long d, int c, String b, String k) {
            number = num; name = nm; type = t; date = d; count = c; bucket = b; key = k;
        }
        String display() { return (name != null && name.length() > 0) ? name : number; }
    }

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadTheme(i);
            applyTheme();
            renderCurrentTab(false, 0);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        loadTheme(null);
        buildShell();
        handleIntent(getIntent());
        applyTheme();
        loadContactsCache();
        loadCallGroups();
        renderCurrentTab(false, 0);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        applyTheme();
        loadContactsCache();
        loadCallGroups();
        renderCurrentTab(false, 0);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String act = i.getAction();
        if (Intent.ACTION_DIAL.equals(act)) {
            Uri u = i.getData();
            if (u != null && u.getSchemeSpecificPart() != null) {
                mDigits.setLength(0);
                mDigits.append(u.getSchemeSpecificPart());
                updateDigits(false);
            }
            mTab = TAB_KEYPAD;
        } else if (Intent.ACTION_VIEW.equals(act)) {
            mTab = TAB_HOME;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        loadContactsCache();
        loadCallGroups();
        applyTheme();
        renderCurrentTab(false, 0);
        syncNavIndicator(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void onBackPressed() {
        if (mDrawerOpen) { setDrawerOpen(false, true); return; }
        if (mQuery.length() > 0) { mSearchInput.setText(""); return; }
        if (mTab == TAB_KEYPAD) { switchTab(TAB_HOME); return; }
        super.onBackPressed();
    }

    private void buildShell() {
        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(WINDOW);

        mMainCol = new LinearLayout(this);
        mMainCol.setOrientation(LinearLayout.VERTICAL);
        mMainCol.setPadding(0, statusBarPx(), 0, 0);

        // Top Search pill + Hamburger nav drawer trigger (Google Phone v250 style)
        mSearchPill = new LinearLayout(this);
        mSearchPill.setOrientation(LinearLayout.HORIZONTAL);
        mSearchPill.setGravity(Gravity.CENTER_VERTICAL);
        mSearchPill.setPadding(4, 0, 4, 0);

        mMenuBtn = new ImageView(this);
        mMenuBtn.setImageResource(R.drawable.ic_menu);
        mMenuBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mMenuBtn.setPadding(6, 6, 6, 6);
        mMenuBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mMenuBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDrawerOpen(true, true); }
        });
        mSearchPill.addView(mMenuBtn, new LinearLayout.LayoutParams(26, 26));

        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true);
        mSearchInput.setBackground(null);
        mSearchInput.setHint("Search contacts");
        mSearchInput.setHintTextColor(HINT);
        mSearchInput.setTextColor(INK);
        mSearchInput.setTypeface(mNorm);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mSearchInput.setIncludeFontPadding(false);
        mSearchInput.setPadding(4, 0, 4, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                mQuery = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                boolean has = mQuery.length() > 0;
                mSearchClear.setVisibility(has ? View.VISIBLE : View.GONE);
                mVoiceBtn.setVisibility(has ? View.GONE : View.VISIBLE);
                if (has && mTab == TAB_KEYPAD) {
                    mTab = TAB_HOME;
                    applyNavColors();
                    syncNavIndicator(true);
                }
                renderCurrentTab(false, 0);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchPill.addView(mSearchInput, new LinearLayout.LayoutParams(0, 26, 1f));

        mVoiceBtn = new ImageView(this);
        mVoiceBtn.setImageResource(R.drawable.ic_voice);
        mVoiceBtn.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mVoiceBtn.setPadding(6, 6, 6, 6);
        mVoiceBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mVoiceBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toast("Voice search unavailable"); }
        });
        mSearchPill.addView(mVoiceBtn, new LinearLayout.LayoutParams(24, 24));

        mSearchClear = new ImageView(this);
        mSearchClear.setImageResource(R.drawable.ic_close);
        mSearchClear.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mSearchClear.setPadding(6, 6, 6, 6);
        mSearchClear.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mSearchClear.setVisibility(View.GONE);
        mSearchClear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mSearchInput.setText(""); }
        });
        mSearchPill.addView(mSearchClear, new LinearLayout.LayoutParams(24, 24));

        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        spLp.setMargins(8, 5, 8, 4);
        mMainCol.addView(mSearchPill, spLp);

        // Main content area: scrollable list OR rounded Keypad sheet OR Voicemail tab
        FrameLayout bodyFrame = new FrameLayout(this);

        mListScroll = new ScrollView(this);
        mListScroll.setVerticalScrollBarEnabled(false);
        mListScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mContentWrap = new LinearLayout(this);
        mContentWrap.setOrientation(LinearLayout.VERTICAL);
        mContentWrap.setPadding(8, 2, 8, 10);
        mListScroll.addView(mContentWrap);
        bodyFrame.addView(mListScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Add contact FAB (shown on Contacts tab only)
        mAddContactFab = new FrameLayout(this);
        ImageView addIv = new ImageView(this);
        addIv.setImageResource(R.drawable.ic_person_add);
        addIv.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        mAddContactFab.addView(addIv, new FrameLayout.LayoutParams(16, 16, Gravity.CENTER));
        mAddContactFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAddContact(""); }
        });
        mAddContactFab.setVisibility(View.GONE);
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(34, 34, Gravity.BOTTOM | Gravity.RIGHT);
        fabLp.setMargins(0, 0, 10, 10);
        bodyFrame.addView(mAddContactFab, fabLp);

        // Rounded Keypad Sheet (authentic Google Phone v250 Keypad tab, 0x7f0e0093 / 0x7f0e00ca)
        mKeypadSheet = buildKeypadSheet();
        mKeypadSheet.setVisibility(View.GONE);
        bodyFrame.addView(mKeypadSheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mMainCol.addView(bodyFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Short M3 Bottom Navigation Bar (uniform 3 tabs: Keypad | Recents | Contacts; voicemail on hold-1)
        mNavWrap = new FrameLayout(this);
        mNavWrap.setBackgroundColor(NAV_BG);

        mNavIndicator = new View(this);
        FrameLayout.LayoutParams indLp = new FrameLayout.LayoutParams(44, 17, Gravity.TOP | Gravity.LEFT);
        indLp.topMargin = 4;
        mNavWrap.addView(mNavIndicator, indLp);

        mNavRow = new LinearLayout(this);
        mNavRow.setOrientation(LinearLayout.HORIZONTAL);
        mNavRow.setPadding(6, 3, 6, 3);
        String[] navLabels = { "Keypad", "Recents", "Contacts" };
        int[] navIcons = { R.drawable.ic_keypad, R.drawable.ic_home, R.drawable.ic_contacts };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(idx); }
            });
            FrameLayout icSlot = new FrameLayout(this);
            ImageView iv = new ImageView(this);
            iv.setImageResource(navIcons[i]);
            icSlot.addView(iv, new FrameLayout.LayoutParams(13, 13, Gravity.CENTER));
            tab.addView(icSlot, new LinearLayout.LayoutParams(44, 18));

            TextView tv = new TextView(this);
            tv.setText(navLabels[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.0f);
            tv.setIncludeFontPadding(false);
            tv.setSingleLine(true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = 1;
            tab.addView(tv, tlp);

            mNavIcon[i] = iv;
            mNavLbl[i] = tv;
            mNavRow.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        mNavWrap.addView(mNavRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mNavWrap.post(new Runnable() {
            @Override public void run() {
                mNavTabW = (mNavWrap.getWidth() - 12) / 3;
                syncNavIndicator(false);
            }
        });
        mMainCol.addView(mNavWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36));
        mRoot.addView(mMainCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Slide-in Navigation Drawer (0x7f0e00da / 0x7f0e00d8)
        mDrawerOverlay = buildNavDrawer();
        mDrawerOverlay.setVisibility(View.GONE);
        mRoot.addView(mDrawerOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(mRoot);
    }

    private LinearLayout buildKeypadSheet() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.BOTTOM);
        outer.setPadding(0, 2, 0, 0);

        // Suggested contact match pill (above rounded sheet)
        mMatchRow = new LinearLayout(this);
        mMatchRow.setOrientation(LinearLayout.HORIZONTAL);
        mMatchRow.setGravity(Gravity.CENTER_VERTICAL);
        mMatchRow.setPadding(10, 4, 10, 4);
        mMatchRow.setVisibility(View.INVISIBLE);
        mMatchRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String n = mMatchNum.getText().toString();
                if (n.length() > 0) placeCall(n);
            }
        });
        LinearLayout mtc = new LinearLayout(this);
        mtc.setOrientation(LinearLayout.VERTICAL);
        mMatchName = new TextView(this);
        mMatchName.setTypeface(mBold);
        mMatchName.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        mMatchName.setTextColor(INK);
        mMatchName.setSingleLine(true);
        mMatchName.setEllipsize(TextUtils.TruncateAt.END);
        mMatchName.setIncludeFontPadding(false);
        mtc.addView(mMatchName);
        mMatchNum = new TextView(this);
        mMatchNum.setTypeface(mNorm);
        mMatchNum.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
        mMatchNum.setTextColor(INK2);
        mMatchNum.setSingleLine(true);
        mMatchNum.setIncludeFontPadding(false);
        mtc.addView(mMatchNum);
        mMatchRow.addView(mtc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView mic = new ImageView(this);
        mic.setImageResource(R.drawable.ic_phone);
        mic.setColorFilter(CALL_GREEN, PorterDuff.Mode.SRC_IN);
        mMatchRow.addView(mic, new LinearLayout.LayoutParams(13, 13));
        FrameLayout matchSlot = new FrameLayout(this);
        matchSlot.addView(mMatchRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Create new contact / Add to contact pill bar (shown when dialed number is unknown)
        mCreateContactRow = new LinearLayout(this);
        mCreateContactRow.setOrientation(LinearLayout.HORIZONTAL);
        mCreateContactRow.setGravity(Gravity.CENTER_VERTICAL);
        mCreateContactRow.setVisibility(View.INVISIBLE);

        LinearLayout createNewBtn = new LinearLayout(this);
        createNewBtn.setOrientation(LinearLayout.HORIZONTAL);
        createNewBtn.setGravity(Gravity.CENTER);
        createNewBtn.setBackground(pillSel(CARD, CARD_PRS, 13f));
        createNewBtn.setPadding(8, 0, 8, 0);
        ImageView pAddIc = new ImageView(this);
        pAddIc.setImageResource(R.drawable.ic_person_add);
        pAddIc.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        createNewBtn.addView(pAddIc, new LinearLayout.LayoutParams(12, 12));
        TextView pAddTv = new TextView(this);
        pAddTv.setText(" Create new contact");
        pAddTv.setTypeface(mBold);
        pAddTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        pAddTv.setTextColor(INK);
        pAddTv.setIncludeFontPadding(false);
        pAddTv.setSingleLine(true);
        createNewBtn.addView(pAddTv);
        createNewBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAddContact(mDigits.toString().trim()); }
        });
        mCreateContactRow.addView(createNewBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        TextView addExistingBtn = new TextView(this);
        addExistingBtn.setText("Add to existing");
        addExistingBtn.setTypeface(mBold);
        addExistingBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.4f);
        addExistingBtn.setTextColor(INK2);
        addExistingBtn.setGravity(Gravity.CENTER);
        addExistingBtn.setBackground(pillSel(CARD, CARD_PRS, 13f));
        addExistingBtn.setPadding(8, 0, 8, 0);
        addExistingBtn.setIncludeFontPadding(false);
        addExistingBtn.setSingleLine(true);
        addExistingBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddToExistingPicker(mDigits.toString().trim()); }
        });
        LinearLayout.LayoutParams aeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        aeLp.leftMargin = 4;
        mCreateContactRow.addView(addExistingBtn, aeLp);

        matchSlot.addView(mCreateContactRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 26);
        mrLp.setMargins(10, 0, 10, 4);
        outer.addView(matchSlot, mrLp);

        // Rounded M3 Dialpad Surface Sheet
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(new M3RoundedBg(CARD, 18f, 18f, 0f, 0f));
        sheet.setPadding(10, 6, 10, 7);

        // Auto-sizing scrollable digits + backspace (left spacer keeps digits dead-center!)
        LinearLayout disp = new LinearLayout(this);
        disp.setOrientation(LinearLayout.HORIZONTAL);
        disp.setGravity(Gravity.CENTER_VERTICAL);
        disp.setPadding(0, 0, 0, 2);
        disp.addView(new View(this), new LinearLayout.LayoutParams(26, 1));

        mDigitsScroll = new HorizontalScrollView(this);
        mDigitsScroll.setHorizontalScrollBarEnabled(false);
        mDigitsScroll.setFillViewport(true);
        mDigitsView = new TextView(this);
        mDigitsView.setTypeface(mBold);
        mDigitsView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
        mDigitsView.setTextColor(INK);
        mDigitsView.setGravity(Gravity.CENTER);
        mDigitsView.setSingleLine(true);
        mDigitsView.setIncludeFontPadding(false);
        mDigitsView.setPadding(4, 2, 4, 2);
        mDigitsScroll.addView(mDigitsView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        disp.addView(mDigitsScroll, new LinearLayout.LayoutParams(0, 30, 1f));

        mBsBtn = new ImageView(this);
        mBsBtn.setImageResource(R.drawable.ic_backspace);
        mBsBtn.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mBsBtn.setPadding(6, 6, 6, 6);
        mBsBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mBsBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (mDigits.length() > 0) { mDigits.deleteCharAt(mDigits.length() - 1); updateDigits(false); }
            }
        });
        mBsBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                mDigits.setLength(0);
                updateDigits(false);
                return true;
            }
        });
        disp.addView(mBsBtn, new LinearLayout.LayoutParams(26, 26));
        sheet.addView(disp, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 32));

        // 4x3 pure-Canvas M3 pill keys (zero black-corner artifacts, zero clipping!)
        String[][] nums = { { "1", "2", "3" }, { "4", "5", "6" }, { "7", "8", "9" }, { "*", "0", "#" } };
        String[][] subs = { { "", "ABC", "DEF" }, { "GHI", "JKL", "MNO" }, { "PQRS", "TUV", "WXYZ" }, { "", "+", "" } };
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 32);
            rlp.bottomMargin = 4;
            for (int c = 0; c < 3; c++) {
                final String d = nums[r][c];
                DialKeyView k = new DialKeyView(this, d, subs[r][c]);
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        if (mDigits.length() < 32) { mDigits.append(d); updateDigits(true); }
                    }
                });
                if ("1".equals(d)) {
                    k.setSubIcon(R.drawable.ic_voicemail);
                    k.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            String vm = PhonePrefs.voicemailNumber(PhoneActivity.this);
                            if (vm.length() == 0) {
                                toast("No voicemail number set");
                                return true;
                            }
                            toast("Calling voicemail (" + vm + ")");
                            placeCall(vm);
                            return true;
                        }
                    });
                } else if ("0".equals(d)) {
                    k.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            if (mDigits.length() < 32) { mDigits.append("+"); updateDigits(true); }
                            return true;
                        }
                    });
                } else if (d.length() == 1 && d.charAt(0) >= '2' && d.charAt(0) <= '9') {
                    final int digit = d.charAt(0) - '0';
                    k.setSpeedDialDigit(digit);
                    k.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            handleSpeedDialLongPress(digit);
                            return true;
                        }
                    });
                }
                LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < 2) kl.rightMargin = 5;
                row.addView(k, kl);
                mDialKeys.add(k);
            }
            sheet.addView(row, rlp);
        }

        // Signature Pixel green rounded Call pill (#1E8E3E from v250 0x7f06008e)
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER);
        bot.setPadding(0, 3, 0, 1);

        mCallBtn = new LinearLayout(this);
        mCallBtn.setOrientation(LinearLayout.HORIZONTAL);
        mCallBtn.setGravity(Gravity.CENTER);
        mCallBtn.setBackground(pillSel(CALL_GREEN, CALL_GREEN_PRS, 18f));
        mCallBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String target = mDigits.toString().trim();
                if (target.length() == 0 && !mCallGroups.isEmpty()) {
                    mDigits.append(mCallGroups.get(0).number);
                    updateDigits(false);
                    return;
                }
                placeCall(target);
            }
        });
        mCallBtnIcon = new ImageView(this);
        mCallBtnIcon.setImageResource(R.drawable.ic_phone);
        mCallBtnIcon.setColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
        mCallBtn.addView(mCallBtnIcon, new LinearLayout.LayoutParams(14, 14));
        mCallBtnTxt = new TextView(this);
        mCallBtnTxt.setText("  Call");
        mCallBtnTxt.setTypeface(mBold);
        mCallBtnTxt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        mCallBtnTxt.setIncludeFontPadding(false);
        mCallBtnTxt.setTextColor(0xFFFFFFFF);
        mCallBtn.addView(mCallBtnTxt);
        bot.addView(mCallBtn, new LinearLayout.LayoutParams(86, 32));
        sheet.addView(bot);

        outer.addView(sheet, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return outer;
    }

    private FrameLayout buildNavDrawer() {
        FrameLayout ov = new FrameLayout(this);
        mDrawerScrim = new View(this);
        mDrawerScrim.setBackgroundColor(0xA6000000);
        mDrawerScrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDrawerOpen(false, true); }
        });
        ov.addView(mDrawerScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mDrawerPanel = new LinearLayout(this);
        mDrawerPanel.setOrientation(LinearLayout.VERTICAL);
        mDrawerPanel.setBackground(new M3RoundedBg(CARD, 0f, 16f, 16f, 0f));
        mDrawerPanel.setPadding(10, statusBarPx() + 14, 10, 12);
        mDrawerPanel.setClickable(true);

        mDrawerHeader = new TextView(this);
        mDrawerHeader.setText("Phone");
        mDrawerHeader.setTypeface(mBold);
        mDrawerHeader.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f);
        mDrawerHeader.setTextColor(INK);
        mDrawerHeader.setPadding(8, 2, 8, 12);
        mDrawerPanel.addView(mDrawerHeader);

        addDrawerItem(R.drawable.ic_contacts, "Contacts", new Runnable() {
            @Override public void run() { setDrawerOpen(false, true); switchTab(TAB_CONTACTS); }
        });
        addDrawerItem(R.drawable.ic_settings, "Settings", new Runnable() {
            @Override public void run() {
                setDrawerOpen(false, true);
                startActivity(new Intent(PhoneActivity.this, PhoneSettingsActivity.class));
                overridePendingTransition(android.R.anim.slide_in_left, 0);
            }
        });
        View div = new View(this);
        div.setBackgroundColor(OUTLINE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        dlp.setMargins(6, 6, 6, 6);
        mDrawerPanel.addView(div, dlp);

        addDrawerItem(R.drawable.ic_delete, "Clear call history", new Runnable() {
            @Override public void run() { setDrawerOpen(false, true); confirmClearHistory(); }
        });

        ov.addView(mDrawerPanel, new FrameLayout.LayoutParams(168, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT));
        return ov;
    }

    private void addDrawerItem(int iconRes, String title, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(10, 9, 10, 9);
        row.setBackground(pillSel(0x00000000, PILL_PRS, 14f));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        row.addView(iv, new LinearLayout.LayoutParams(15, 15));
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        tv.setTextColor(INK);
        tv.setPadding(10, 0, 0, 0);
        row.addView(tv);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 2;
        mDrawerPanel.addView(row, lp);
    }

    private void setDrawerOpen(boolean open, boolean animate) {
        if (mDrawerOpen == open && mDrawerOverlay.getVisibility() == (open ? View.VISIBLE : View.GONE)) return;
        mDrawerOpen = open;
        long dur = animMs(210L);
        if (!animate || dur <= 0L) {
            mDrawerOverlay.setVisibility(open ? View.VISIBLE : View.GONE);
            mDrawerScrim.setAlpha(open ? 1f : 0f);
            mDrawerPanel.setTranslationX(0f);
            return;
        }
        mDrawerScrim.animate().cancel();
        mDrawerPanel.animate().cancel();
        if (open) {
            mDrawerOverlay.setVisibility(View.VISIBLE);
            mDrawerScrim.setAlpha(0f);
            mDrawerPanel.setTranslationX(-172f);
            mDrawerScrim.animate().alpha(1f).setDuration(dur).start();
            mDrawerPanel.animate().translationX(0f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
        } else {
            mDrawerScrim.animate().alpha(0f).setDuration(animMs(170L)).start();
            mDrawerPanel.animate().translationX(-172f).setDuration(animMs(170L))
                    .setInterpolator(new AccelerateInterpolator(1.6f))
                    .withEndAction(new Runnable() {
                        @Override public void run() { mDrawerOverlay.setVisibility(View.GONE); }
                    }).start();
        }
    }

    private void confirmClearHistory() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            w.setAttributes(lp);
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E1C24);
        float r = 25f * getResources().getDisplayMetrics().density;
        bg.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f });
        box.setBackground(bg);
        box.setPadding(14, 12, 14, 12);

        TextView t = new TextView(this);
        t.setText("Clear call history?");
        t.setTypeface(mBold);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f);
        t.setTextColor(INK);
        box.addView(t);

        TextView msg = new TextView(this);
        msg.setText("All recent calls will be removed.");
        msg.setTypeface(mNorm);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        msg.setTextColor(INK2);
        msg.setPadding(0, 5, 0, 12);
        box.addView(msg);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT);
        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTypeface(mBold);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        cancel.setTextColor(mAccent);
        cancel.setPadding(10, 6, 10, 6);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        btns.addView(cancel);

        TextView ok = new TextView(this);
        ok.setText("Clear");
        ok.setTypeface(mBold);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        ok.setTextColor(mAccentOn);
        ok.setBackground(new M3RoundedBg(mAccent, 12f));
        ok.setPadding(12, 6, 12, 6);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { getContentResolver().delete(CallLog.Calls.CONTENT_URI, null, null); } catch (Throwable ignored) {}
                mExpandedKey = "";
                loadCallGroups();
                renderCurrentTab(false, 0);
                toast("Call history cleared");
                d.dismiss();
            }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.leftMargin = 6;
        btns.addView(ok, olp);
        box.addView(btns);
        d.setContentView(box, new ViewGroup.LayoutParams(196, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void switchTab(int idx) {
        if (idx == mTab) return;
        int dir = idx > mTab ? 1 : -1;
        mTab = idx;
        applyNavColors();
        syncNavIndicator(true);
        renderCurrentTab(true, dir);
    }

    private void renderCurrentTab(boolean animate, int dir) {
        boolean isKeypad = (mTab == TAB_KEYPAD);
        mAddContactFab.setVisibility(mTab == TAB_CONTACTS ? View.VISIBLE : View.GONE);
        mSearchPill.setVisibility(isKeypad ? View.GONE : View.VISIBLE);

        long dur = animate ? animMs(190L) : 0L;
        if (isKeypad) {
            mListScroll.setVisibility(View.GONE);
            if (mKeypadSheet.getVisibility() != View.VISIBLE) {
                mKeypadSheet.setVisibility(View.VISIBLE);
                if (dur > 0L) {
                    mKeypadSheet.animate().cancel();
                    mKeypadSheet.setTranslationY(120f);
                    mKeypadSheet.setAlpha(0f);
                    mKeypadSheet.animate().translationY(0f).alpha(1f).setDuration(dur)
                            .setInterpolator(new DecelerateInterpolator(2.2f)).start();
                } else {
                    mKeypadSheet.setTranslationY(0f);
                    mKeypadSheet.setAlpha(1f);
                }
            }
            updateDigits(false);
            return;
        }

        if (mKeypadSheet.getVisibility() == View.VISIBLE) {
            mKeypadSheet.setVisibility(View.GONE);
        }
        mListScroll.setVisibility(View.VISIBLE);
        mSectionHeaders.clear();
        mContentWrap.removeAllViews();

        if (mTab == TAB_HOME) renderHomeTab();
        else renderContactsTab();

        if (dur > 0L && mPrevContentTab != mTab) {
            mContentWrap.animate().cancel();
            mContentWrap.setAlpha(0f);
            mContentWrap.setTranslationX(dir * 16f);
            mContentWrap.animate().alpha(1f).translationX(0f).setDuration(dur)
                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        }
        mPrevContentTab = mTab;
        if (animate) mListScroll.scrollTo(0, 0);
    }

    private void renderHomeTab() {
        // 1. Favorites / Quick dial horizontal carousel (configurable in PhoneSettingsActivity)
        if (mQuery.length() == 0 && PhonePrefs.showQuickDial(this)) {
            int qdMode = PhonePrefs.quickDialMode(this);
            List<ContactRow> favs = new ArrayList<ContactRow>();
            String qdTitle = "Favorites";
            if (qdMode == 2) {
                qdTitle = "Quick dial";
                List<String> seen = new ArrayList<String>();
                for (CallGroup g : mCallGroups) {
                    if (seen.contains(g.number)) continue;
                    seen.add(g.number);
                    favs.add(new ContactRow(-1L, g.display(), g.number, false));
                    if (favs.size() >= 6) break;
                }
            } else {
                for (ContactRow cr : mAllContacts) if (cr.starred) favs.add(cr);
                if (qdMode == 1 && favs.isEmpty() && !mAllContacts.isEmpty()) {
                    qdTitle = "Quick dial";
                    for (int i = 0; i < Math.min(6, mAllContacts.size()); i++) favs.add(mAllContacts.get(i));
                }
            }
            if (!favs.isEmpty()) {
                TextView fh = makeSectionHeader(qdTitle);
                mContentWrap.addView(fh);
                HorizontalScrollView hsv = new HorizontalScrollView(this);
                hsv.setHorizontalScrollBarEnabled(false);
                LinearLayout car = new LinearLayout(this);
                car.setOrientation(LinearLayout.HORIZONTAL);
                car.setPadding(2, 2, 2, 6);
                for (final ContactRow cr : favs) {
                    LinearLayout tile = new LinearLayout(this);
                    tile.setOrientation(LinearLayout.VERTICAL);
                    tile.setGravity(Gravity.CENTER_HORIZONTAL);
                    tile.setPadding(4, 2, 4, 2);
                    tile.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { placeCall(cr.number); }
                    });
                    FrameLayout avWrap = new FrameLayout(this);
                    avWrap.addView(makeAvatar(cr.name, 34), new FrameLayout.LayoutParams(34, 34, Gravity.CENTER));
                    if (cr.starred) {
                        FrameLayout st = new FrameLayout(this);
                        st.setBackground(new M3RoundedBg(WINDOW, 6f));
                        ImageView sv = new ImageView(this);
                        sv.setImageResource(R.drawable.ic_star);
                        sv.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
                        st.addView(sv, new FrameLayout.LayoutParams(7, 7, Gravity.CENTER));
                        avWrap.addView(st, new FrameLayout.LayoutParams(11, 11, Gravity.BOTTOM | Gravity.RIGHT));
                    }
                    tile.addView(avWrap, new LinearLayout.LayoutParams(34, 34));
                    TextView nm = new TextView(this);
                    String first = cr.name.trim().split("\\s+")[0];
                    nm.setText(first);
                    nm.setTypeface(mNorm);
                    nm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                    nm.setTextColor(INK2);
                    nm.setSingleLine(true);
                    nm.setEllipsize(TextUtils.TruncateAt.END);
                    nm.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(44, ViewGroup.LayoutParams.WRAP_CONTENT);
                    nlp.topMargin = 3;
                    tile.addView(nm, nlp);
                    car.addView(tile, new LinearLayout.LayoutParams(50, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                hsv.addView(car);
                mContentWrap.addView(hsv);
            }
        }

        // 2. Grouped M3 Recents call cards (Google Phone v250 0x7f0e004d stacked corners)
        List<CallGroup> shown = new ArrayList<CallGroup>();
        for (CallGroup g : mCallGroups) {
            if (mQuery.length() > 0 && !g.display().toLowerCase(Locale.US).contains(mQuery) && !g.number.contains(mQuery)) continue;
            shown.add(g);
        }
        if (shown.isEmpty()) {
            addEmpty(mQuery.length() > 0 ? "No matching calls" : "No recent calls yet");
            return;
        }
        int i = 0;
        while (i < shown.size()) {
            String bucket = shown.get(i).bucket;
            int j = i;
            while (j < shown.size() && shown.get(j).bucket.equals(bucket)) j++;
            mContentWrap.addView(makeSectionHeader(bucket));
            for (int k = i; k < j; k++) {
                boolean first = (k == i);
                boolean last = (k == j - 1);
                mContentWrap.addView(makeRecentCard(shown.get(k), first, last));
            }
            i = j;
        }
    }

    private View makeRecentCard(final CallGroup g, boolean first, boolean last) {
        final boolean expanded = g.key.equals(mExpandedKey);
        float topR = first ? 14f : 3f;
        float botR = last ? 14f : 3f;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(new M3RoundedBg(expanded ? CARD_PRS : CARD, topR, topR, botR, botR));
        card.setPadding(8, 6, 6, 6);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mExpandedKey = expanded ? "" : g.key;
                renderCurrentTab(false, 0);
            }
        });

        top.addView(makeAvatar(g.display(), 26), new LinearLayout.LayoutParams(26, 26));

        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setPadding(8, 0, 4, 0);
        TextView t1 = new TextView(this);
        t1.setText(g.display() + (g.count > 1 ? " (" + g.count + ")" : ""));
        t1.setTypeface(mBold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        t1.setTextColor(g.type == CallLog.Calls.MISSED_TYPE ? MISSED_RED : INK);
        t1.setSingleLine(true);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        t1.setIncludeFontPadding(false);
        tc.addView(t1);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = 2;
        ImageView dirIc = new ImageView(this);
        int dirRes = g.type == CallLog.Calls.MISSED_TYPE ? R.drawable.ic_call_missed
                : (g.type == CallLog.Calls.OUTGOING_TYPE ? R.drawable.ic_call_out : R.drawable.ic_call_in);
        dirIc.setImageResource(dirRes);
        dirIc.setColorFilter(g.type == CallLog.Calls.MISSED_TYPE ? MISSED_RED : INK2, PorterDuff.Mode.SRC_IN);
        meta.addView(dirIc, new LinearLayout.LayoutParams(9, 9));

        String ts = ("Today".equals(g.bucket) || "Yesterday".equals(g.bucket))
                ? mTimeOnly.format(new Date(g.date)) : mDateShort.format(new Date(g.date));
        String tName = g.type == CallLog.Calls.MISSED_TYPE ? "Missed"
                : (g.type == CallLog.Calls.OUTGOING_TYPE ? "Outgoing" : "Incoming");
        TextView t2 = new TextView(this);
        t2.setText(" " + tName + " \u00b7 " + ts);
        t2.setTypeface(mNorm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
        t2.setTextColor(INK2);
        t2.setSingleLine(true);
        t2.setIncludeFontPadding(false);
        meta.addView(t2);
        tc.addView(meta, mlp);
        top.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView callBtn = new ImageView(this);
        callBtn.setImageResource(R.drawable.ic_phone);
        callBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        callBtn.setPadding(6, 6, 6, 6);
        callBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { placeCall(g.number); }
        });
        top.addView(callBtn, new LinearLayout.LayoutParams(24, 24));
        card.addView(top);

        if (expanded) {
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setGravity(Gravity.CENTER_VERTICAL);
            acts.setPadding(4, 6, 4, 2);
            acts.addView(makeActionChip(R.drawable.ic_phone, "Call", mAccent, mAccentOn, new Runnable() {
                @Override public void run() { placeCall(g.number); }
            }), chipLp(false));
            acts.addView(makeActionChip(R.drawable.ic_message, "Text", PILL, INK, new Runnable() {
                @Override public void run() {
                    try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(g.number)))); }
                    catch (Throwable ignored) { toast("Messaging unavailable"); }
                }
            }), chipLp(true));
            acts.addView(makeActionChip(R.drawable.ic_copy, "Copy", PILL, INK, new Runnable() {
                @Override public void run() {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("number", g.number));
                    toast("Copied");
                }
            }), chipLp(true));
            if (g.name == null || g.name.length() == 0) {
                acts.addView(makeActionChip(R.drawable.ic_person_add, "Save", PILL, mAccent, new Runnable() {
                    @Override public void run() { showSaveNumberSheet(g.number); }
                }), chipLp(true));
            }
            card.addView(acts);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = last ? 6 : 2;
        card.setLayoutParams(lp);
        return card;
    }

    private void renderContactsTab() {
        List<ContactRow> shown = new ArrayList<ContactRow>();
        for (ContactRow cr : mAllContacts) {
            if (mQuery.length() > 0 && !cr.name.toLowerCase(Locale.US).contains(mQuery) && !cr.number.contains(mQuery)) continue;
            shown.add(cr);
        }
        if (shown.isEmpty()) {
            addEmpty(mQuery.length() > 0 ? "No matching contacts" : "No contacts saved");
            return;
        }
        int i = 0;
        while (i < shown.size()) {
            String letter = firstLetter(shown.get(i).name);
            int j = i;
            while (j < shown.size() && firstLetter(shown.get(j).name).equals(letter)) j++;
            mContentWrap.addView(makeSectionHeader(letter));
            for (int k = i; k < j; k++) {
                final ContactRow cr = shown.get(k);
                boolean first = (k == i), last = (k == j - 1);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(new M3RoundedBg(CARD, first ? 14f : 3f, first ? 14f : 3f, last ? 14f : 3f, last ? 14f : 3f));
                card.setPadding(8, 6, 6, 6);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            Intent i = new Intent(Intent.ACTION_VIEW,
                                    android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, cr.id));
                            i.setClassName("com.tassve.contacts", "com.tassve.contacts.ContactsActivity");
                            startActivity(i);
                        } catch (Throwable ignored) { placeCall(cr.number); }
                    }
                });
                card.addView(makeAvatar(cr.name, 26), new LinearLayout.LayoutParams(26, 26));
                LinearLayout tc = new LinearLayout(this);
                tc.setOrientation(LinearLayout.VERTICAL);
                tc.setPadding(8, 0, 4, 0);
                TextView t1 = new TextView(this);
                t1.setText(cr.name);
                t1.setTypeface(mBold);
                t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
                t1.setTextColor(INK);
                t1.setSingleLine(true);
                t1.setIncludeFontPadding(false);
                tc.addView(t1);
                TextView t2 = new TextView(this);
                t2.setText(cr.number);
                t2.setTypeface(mNorm);
                t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                t2.setTextColor(INK2);
                t2.setSingleLine(true);
                t2.setIncludeFontPadding(false);
                tc.addView(t2);
                card.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (cr.starred) {
                    ImageView st = new ImageView(this);
                    st.setImageResource(R.drawable.ic_star);
                    st.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
                    st.setPadding(4, 4, 4, 4);
                    card.addView(st, new LinearLayout.LayoutParams(18, 18));
                }
                ImageView ph = new ImageView(this);
                ph.setImageResource(R.drawable.ic_phone);
                ph.setColorFilter(CALL_GREEN, PorterDuff.Mode.SRC_IN);
                ph.setPadding(6, 6, 6, 6);
                ph.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { placeCall(cr.number); }
                });
                card.addView(ph, new LinearLayout.LayoutParams(24, 24));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = last ? 6 : 2;
                mContentWrap.addView(card, lp);
            }
            i = j;
        }
    }

    private LinearLayout makeActionChip(int iconRes, String lbl, int bg, int fg, final Runnable act) {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(new M3RoundedBg(bg, 11f));
        chip.setPadding(6, 4, 6, 4);
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(fg, PorterDuff.Mode.SRC_IN);
        chip.addView(iv, new LinearLayout.LayoutParams(10, 10));
        TextView tv = new TextView(this);
        tv.setText(" " + lbl);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
        tv.setTextColor(fg);
        tv.setIncludeFontPadding(false);
        chip.addView(tv);
        chip.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { act.run(); } });
        return chip;
    }

    private LinearLayout.LayoutParams chipLp(boolean gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 22, 1f);
        if (gap) lp.leftMargin = 4;
        return lp;
    }

    private TextView makeSectionHeader(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        tv.setTextColor(mAccent);
        tv.setPadding(8, 5, 8, 5);
        mSectionHeaders.add(tv);
        return tv;
    }

    private FrameLayout makeAvatar(String name, int sizePx) {
        int col = AVATAR_PAL[Math.abs(name.hashCode()) % AVATAR_PAL.length];
        FrameLayout f = new FrameLayout(this);
        f.setBackground(new M3RoundedBg(mix(CARD, col, 0.28f), sizePx * 0.5f));
        TextView tv = new TextView(this);
        String t = name.trim();
        String ch = t.length() > 0 ? t.substring(0, 1).toUpperCase(Locale.US) : "#";
        tv.setText(ch);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx * 0.44f);
        tv.setTextColor(col);
        tv.setIncludeFontPadding(false);
        f.addView(tv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return f;
    }

    private void addEmpty(String msg) {
        TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        tv.setTextColor(HINT);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(16, 40, 16, 40);
        mContentWrap.addView(tv);
    }

    private void updateDigits(boolean pop) {
        String d = mDigits.toString();
        mDigitsView.setText(d);
        int len = d.length();
        float sz = len > 16 ? 12.5f : (len > 12 ? 15f : (len > 8 ? 17.5f : 21f));
        mDigitsView.setTextSize(TypedValue.COMPLEX_UNIT_PX, sz);
        mDigitsScroll.post(new Runnable() {
            @Override public void run() { mDigitsScroll.fullScroll(View.FOCUS_RIGHT); }
        });
        mBsBtn.setVisibility(len > 0 ? View.VISIBLE : View.INVISIBLE);
        if (pop && animMs(80L) > 0L) {
            mDigitsView.animate().cancel();
            mDigitsView.setAlpha(0.75f);
            mDigitsView.animate().alpha(1f).setDuration(animMs(90L)).start();
        }
        String norm = d.replaceAll("[^0-9+]", "");
        if (norm.length() > 0) {
            for (ContactRow cr : mAllContacts) {
                if (cr.number.replaceAll("[^0-9+]", "").contains(norm)) {
                    mMatchName.setText(cr.name);
                    mMatchNum.setText(cr.number);
                    mMatchRow.setVisibility(View.VISIBLE);
                    if (mCreateContactRow != null) mCreateContactRow.setVisibility(View.INVISIBLE);
                    return;
                }
            }
            mMatchRow.setVisibility(View.INVISIBLE);
            if (mCreateContactRow != null) mCreateContactRow.setVisibility(View.VISIBLE);
            return;
        }
        mMatchRow.setVisibility(View.INVISIBLE);
        if (mCreateContactRow != null) mCreateContactRow.setVisibility(View.INVISIBLE);
    }

    private void placeCall(String num) {
        if (num == null || num.length() == 0) { toast("Enter a number"); return; }
        try {
            startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num))));
        } catch (Throwable e) {
            try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)))); }
            catch (Throwable ignored) { toast("Call unavailable"); }
        }
    }

    private void openAddContact(String num) {
        try {
            Intent i = new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI);
            i.setClassName("com.tassve.contacts", "com.tassve.contacts.ContactEditorActivity");
            if (num != null && num.length() > 0) i.putExtra(ContactsContract.Intents.Insert.PHONE, num);
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, 0);
        } catch (Throwable ignored) { toast("Contacts unavailable"); }
    }

    private void openEditContactWithPhone(long contactId, String num) {
        try {
            Uri uri = android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId);
            Intent i = new Intent(Intent.ACTION_EDIT, uri);
            i.setClassName("com.tassve.contacts", "com.tassve.contacts.ContactEditorActivity");
            if (num != null && num.length() > 0) i.putExtra(ContactsContract.Intents.Insert.PHONE, num);
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, 0);
        } catch (Throwable ignored) { toast("Contacts unavailable"); }
    }

    private void showSaveNumberSheet(final String num) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            w.setAttributes(lp);
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E1C24);
        float r = 25f * getResources().getDisplayMetrics().density;
        bg.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f });
        box.setBackground(bg);
        box.setPadding(14, 12, 14, 12);

        TextView title = new TextView(this);
        title.setText(num);
        title.setTypeface(mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        title.setTextColor(INK);
        title.setPadding(6, 0, 6, 8);
        box.addView(title);

        TextView cNew = new TextView(this);
        cNew.setText("Create new contact");
        cNew.setTypeface(mNorm);
        cNew.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        cNew.setTextColor(INK);
        cNew.setPadding(10, 8, 10, 8);
        cNew.setBackground(pillSel(0x00000000, PILL_PRS, 10f));
        cNew.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); openAddContact(num); }
        });
        box.addView(cNew);

        TextView cAdd = new TextView(this);
        cAdd.setText("Add to existing contact");
        cAdd.setTypeface(mNorm);
        cAdd.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        cAdd.setTextColor(INK);
        cAdd.setPadding(10, 8, 10, 8);
        cAdd.setBackground(pillSel(0x00000000, PILL_PRS, 10f));
        cAdd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); showAddToExistingPicker(num); }
        });
        box.addView(cAdd);

        d.setContentView(box, new ViewGroup.LayoutParams(198, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showAddToExistingPicker(final String num) {
        if (mAllContacts.isEmpty()) { openAddContact(num); return; }
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            w.setAttributes(lp);
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E1C24);
        float r = 25f * getResources().getDisplayMetrics().density;
        bg.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f });
        box.setBackground(bg);
        box.setPadding(14, 12, 14, 12);

        TextView title = new TextView(this);
        title.setText("Add to contact");
        title.setTypeface(mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        title.setTextColor(INK);
        title.setPadding(4, 0, 4, 6);
        box.addView(title);

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        List<Long> seen = new ArrayList<Long>();
        for (final ContactRow cr : mAllContacts) {
            if (cr.id <= 0L || seen.contains(cr.id)) continue;
            seen.add(cr.id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(pillSel(PILL, PILL_PRS, 9f));
            row.setPadding(8, 6, 8, 6);
            row.addView(makeAvatar(cr.name, 20), new LinearLayout.LayoutParams(20, 20));
            TextView nm = new TextView(this);
            nm.setText("  " + cr.name);
            nm.setTextColor(INK);
            nm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(nm);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); openEditContactWithPhone(cr.id, num); }
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = 4;
            list.addView(row, rlp);
        }
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.min(140, Math.max(36, seen.size() * 34))));

        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTypeface(mBold);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        cancel.setTextColor(mAccent);
        cancel.setGravity(Gravity.RIGHT);
        cancel.setPadding(8, 8, 6, 2);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        box.addView(cancel);

        d.setContentView(box, new ViewGroup.LayoutParams(204, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void loadContactsCache() {
        mAllContacts.clear();
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[] { ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.STARRED },
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String n = c.getString(1), p = c.getString(2);
                    if (n != null && p != null) mAllContacts.add(new ContactRow(id, n, p, c.getInt(3) != 0));
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
    }

    private void loadCallGroups() {
        mCallGroups.clear();
        Cursor c = null;
        try {
            c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                    new String[] { CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE },
                    null, null, CallLog.Calls.DATE + " DESC");
            if (c != null) {
                Calendar now = Calendar.getInstance();
                Calendar yest = Calendar.getInstance();
                yest.add(Calendar.DAY_OF_YEAR, -1);
                String lastNum = null, lastBucket = null, lastName = null;
                int lastType = 0, lastCount = 0;
                long lastDate = 0L;
                int total = 0;
                while (c.moveToNext() && total < 60) {
                    String num = c.getString(0) != null ? c.getString(0) : "";
                    String name = c.getString(1);
                    int type = c.getInt(2);
                    long dt = c.getLong(3);
                    String bucket = dayBucket(dt, now, yest);
                    if (PhonePrefs.groupCalls(this) && lastNum != null && lastNum.equals(num) && lastBucket.equals(bucket)) {
                        lastCount++;
                    } else {
                        if (lastNum != null) {
                            mCallGroups.add(new CallGroup(lastNum, lastName, lastType, lastDate, lastCount, lastBucket,
                                    lastNum + "_" + lastDate));
                        }
                        lastNum = num; lastName = name; lastType = type; lastDate = dt; lastCount = 1; lastBucket = bucket;
                    }
                    total++;
                }
                if (lastNum != null) {
                    mCallGroups.add(new CallGroup(lastNum, lastName, lastType, lastDate, lastCount, lastBucket,
                            lastNum + "_" + lastDate));
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
    }

    private static String dayBucket(long ms, Calendar now, Calendar yest) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) return "Today";
        if (c.get(Calendar.YEAR) == yest.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == yest.get(Calendar.DAY_OF_YEAR)) return "Yesterday";
        return "Older";
    }

    private static String firstLetter(String s) {
        if (s == null || s.trim().length() == 0) return "#";
        char ch = Character.toUpperCase(s.trim().charAt(0));
        return (ch >= 'A' && ch <= 'Z') ? String.valueOf(ch) : "#";
    }

    private void applyTheme() {
        M3RoundedBg sp = new M3RoundedBg(CARD, 14f);
        sp.setStroke(OUTLINE, 1f);
        mSearchPill.setBackground(sp);
        mMatchRow.setBackground(new M3RoundedBg(CARD, 13f));
        mAddContactFab.setBackground(new M3RoundedBg(mAccent, 11f));
        ImageView fabIc = (ImageView) mAddContactFab.getChildAt(0);
        fabIc.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        mNavIndicator.setBackground(new M3RoundedBg(mix(NAV_BG, mAccent, 0.28f), 9f));
        for (DialKeyView k : mDialKeys) k.setAccent(mAccent);
        for (TextView tv : mSectionHeaders) tv.setTextColor(mAccent);
        applyNavColors();
    }

    private void applyNavColors() {
        for (int i = 0; i < 3; i++) {
            boolean sel = (i == mTab);
            mNavIcon[i].setColorFilter(sel ? mAccent : INK2, PorterDuff.Mode.SRC_IN);
            mNavLbl[i].setTextColor(sel ? mAccent : INK2);
            mNavLbl[i].setTypeface(sel ? mBold : mNorm);
        }
    }

    private void syncNavIndicator(boolean animate) {
        if (mNavTabW <= 0) return;
        float tx = 6f + mTab * mNavTabW + (mNavTabW - 44f) * 0.5f;
        long dur = animate ? animMs(200L) : 0L;
        if (dur <= 0L) {
            mNavIndicator.setTranslationX(tx);
            mNavIndicator.setScaleX(1f);
            return;
        }
        mNavIndicator.animate().cancel();
        mNavIndicator.animate().translationX(tx).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(2.1f)).start();
        ValueAnimator pulse = ValueAnimator.ofFloat(0.75f, 1f);
        pulse.setDuration(dur);
        pulse.setInterpolator(new OvershootInterpolator(1.05f));
        pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mNavIndicator.setScaleX((Float) va.getAnimatedValue());
            }
        });
        pulse.start();
    }

    /** Pure-Canvas M3 Expressive dialpad key: capsule -> rounded squircle on press. */
    private final class DialKeyView extends View {
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mDigitP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mSubP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final String mDigit, mSub;
        private android.graphics.Bitmap mSubBmp;
        private final Paint mIcP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.Rect mIcDst = new android.graphics.Rect();
        private int mSpeedDigit = 0;
        private int mAccentCol = 0xFFD0BCFF;
        private float mPress = 0f;
        private ValueAnimator mAnim;

        DialKeyView(Context c, String d, String s) {
            super(c);
            mDigit = d; mSub = s;
            setClickable(true);
            mDigitP.setColor(INK);
            mDigitP.setTypeface(mBold);
            mDigitP.setTextSize("*".equals(d) || "#".equals(d) ? 16f : 15f);
            mDigitP.setTextAlign(Paint.Align.CENTER);
            mSubP.setColor(HINT);
            mSubP.setTypeface(mNorm);
            mSubP.setTextSize(6.4f);
            mSubP.setTextAlign(Paint.Align.CENTER);
            mIcP.setColorFilter(new android.graphics.PorterDuffColorFilter(HINT, PorterDuff.Mode.SRC_IN));
        }

        void setSubIcon(int resId) {
            mSubBmp = android.graphics.BitmapFactory.decodeResource(getResources(), resId);
            invalidate();
        }

        void setSpeedDialDigit(int d) { mSpeedDigit = d; invalidate(); }

        void setAccent(int col) { mAccentCol = col; invalidate(); }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) animatePress(1f);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) animatePress(0f);
            return super.onTouchEvent(ev);
        }

        private void animatePress(float to) {
            if (mAnim != null) mAnim.cancel();
            long dur = animMs(to > mPress ? 65L : 140L);
            if (dur <= 0L) { mPress = to; invalidate(); return; }
            mAnim = ValueAnimator.ofFloat(mPress, to);
            mAnim.setDuration(dur);
            mAnim.setInterpolator(new DecelerateInterpolator(2f));
            mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    mPress = (Float) va.getAnimatedValue();
                    invalidate();
                }
            });
            mAnim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float inset = mPress * 1.1f;
            float r = (h * 0.5f) * (1f - 0.52f * mPress); // capsule -> squircle on tap!
            mBg.setColor(mix(PILL, mAccentCol, 0.28f * mPress));
            mRect.set(inset, inset, w - inset, h - inset);
            canvas.drawRoundRect(mRect, r, r, mBg);
            float cx = w * 0.5f;
            if (mSubBmp != null) {
                canvas.drawText(mDigit, cx, h * 0.52f, mDigitP);
                int iw = 10, ih = 10;
                int il = Math.round(cx - iw * 0.5f), it = Math.round(h * 0.62f);
                mIcDst.set(il, it, il + iw, it + ih);
                canvas.drawBitmap(mSubBmp, null, mIcDst, mIcP);
            } else if (mSub.length() > 0) {
                canvas.drawText(mDigit, cx, h * 0.52f, mDigitP);
                canvas.drawText(mSub, cx, h * 0.80f, mSubP);
            } else {
                Paint.FontMetrics fm = mDigitP.getFontMetrics();
                canvas.drawText(mDigit, cx, h * 0.5f - (fm.ascent + fm.descent) * 0.5f, mDigitP);
            }
            if (mSpeedDigit >= 2 && PhonePrefs.speedDialNumber(getContext(), mSpeedDigit).length() > 0) {
                mBg.setColor(mAccentCol);
                canvas.drawCircle(w - 10f, 8f, 2.2f, mBg);
            }
        }
    }

    private void loadTheme(Intent extra) {
        ContentResolver cr = getContentResolver();
        String a = getStr(cr, "tassve_accent_color", "#D0BCFF");
        String o = getStr(cr, "tassve_accent_on_color", "#381E72");
        if (extra != null) {
            String ea = extra.getStringExtra("accent_color");
            String eo = extra.getStringExtra("accent_on_color");
            if (ea != null && ea.length() > 0) a = ea;
            if (eo != null && eo.length() > 0) o = eo;
        }
        try { mAccent = Color.parseColor(a); } catch (Throwable ignored) { mAccent = 0xFFD0BCFF; }
        try { mAccentOn = Color.parseColor(o); } catch (Throwable ignored) { mAccentOn = 0xFF381E72; }
        mAnimScale = readAnimScale(cr);
    }

    private long animMs(long base) { return Math.round(base * mAnimScale); }

    private static float readAnimScale(ContentResolver cr) {
        try { return Math.max(0f, Math.min(2f, Settings.Global.getFloat(cr, "animator_duration_scale"))); }
        catch (Throwable ignored) {
            try { return Math.max(0f, Math.min(2f, Float.parseFloat(getStr(cr, "tassve_anim_scale", "0.5")))); }
            catch (Throwable ignored2) { return 0.5f; }
        }
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private static StateListDrawable pillSel(int n, int p, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, new M3RoundedBg(p, r));
        s.addState(new int[] {}, new M3RoundedBg(n, r));
        return s;
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private static String getStr(ContentResolver cr, String k, String def) {
        try { String v = Settings.System.getString(cr, k); return (v == null || v.trim().length() == 0) ? def : v.trim(); }
        catch (Throwable ignored) { return def; }
    }

    private void handleSpeedDialLongPress(final int digit) {
        String num = PhonePrefs.speedDialNumber(this, digit);
        if (num.length() > 0) {
            String nm = PhonePrefs.speedDialName(this, digit);
            toast("Calling " + (nm.length() > 0 ? nm : num));
            placeCall(num);
            return;
        }
        showAssignSpeedDialDialog(digit);
    }

    private void showAssignSpeedDialDialog(final int digit) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            w.setAttributes(lp);
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E1C24);
        float r = 25f * getResources().getDisplayMetrics().density;
        bg.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f });
        box.setBackground(bg);
        box.setPadding(14, 12, 14, 12);

        TextView title = new TextView(this);
        title.setText("Assign speed dial #" + digit);
        title.setTypeface(mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        title.setTextColor(INK);
        box.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Pick a contact or enter a number");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        sub.setTextColor(INK2);
        sub.setPadding(0, 2, 0, 7);
        box.addView(sub);

        final EditText et = new EditText(this);
        et.setHint("Phone number");
        et.setHintTextColor(HINT);
        et.setTextColor(INK);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        et.setBackground(new M3RoundedBg(PILL, 10f));
        et.setPadding(9, 6, 9, 6);
        et.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        box.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!mAllContacts.isEmpty()) {
            ScrollView sv = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(0, 6, 0, 2);
            for (final ContactRow cr : mAllContacts) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(new M3RoundedBg(PILL, 9f));
                row.setPadding(9, 6, 9, 6);
                row.addView(makeAvatar(cr.name, 20), new LinearLayout.LayoutParams(20, 20));
                TextView nm = new TextView(this);
                nm.setText("  " + cr.name + " \u00b7 " + cr.number);
                nm.setTextColor(INK);
                nm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
                nm.setSingleLine(true);
                nm.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(nm);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        PhonePrefs.setSpeedDial(PhoneActivity.this, digit, cr.name, cr.number);
                        for (DialKeyView k : mDialKeys) k.invalidate();
                        toast("Speed dial #" + digit + " = " + cr.name);
                        d.dismiss();
                    }
                });
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = 4;
                list.addView(row, rlp);
            }
            sv.addView(list);
            box.addView(sv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.min(100, mAllContacts.size() * 34)));
        }

        LinearLayout btns = new LinearLayout(this);
        btns.setGravity(Gravity.RIGHT);
        btns.setPadding(0, 8, 0, 0);
        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTypeface(mBold);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        cancel.setTextColor(mAccent);
        cancel.setPadding(8, 5, 8, 5);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        btns.addView(cancel);

        TextView save = new TextView(this);
        save.setText("Assign");
        save.setTypeface(mBold);
        save.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        save.setTextColor(mAccentOn);
        save.setBackground(new M3RoundedBg(mAccent, 12f));
        save.setPadding(12, 5, 12, 5);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String num = et.getText().toString().trim();
                if (num.length() == 0) { toast("Pick a contact or enter number"); return; }
                PhonePrefs.setSpeedDial(PhoneActivity.this, digit, num, num);
                for (DialKeyView k : mDialKeys) k.invalidate();
                toast("Speed dial #" + digit + " saved");
                d.dismiss();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = 6;
        btns.addView(save, slp);
        box.addView(btns);
        d.setContentView(box, new ViewGroup.LayoutParams(208, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
