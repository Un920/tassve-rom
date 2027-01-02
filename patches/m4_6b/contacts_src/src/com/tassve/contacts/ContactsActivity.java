package com.tassve.contacts;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Event;
import android.provider.ContactsContract.CommonDataKinds.Nickname;
import android.provider.ContactsContract.CommonDataKinds.Note;
import android.provider.ContactsContract.CommonDataKinds.Organization;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.Photo;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * TassVE Contacts 4.7F — 1:1 Material 3 Expressive rebuild from inspected
 * Google Contacts (com.google.android.contacts v4.85.26.956868485) APK.
 * Zero-dependency pure API 19 Java scaled for 240x320 LDPI.
 */
public final class ContactsActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final String ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT";
    private static final String ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT";
    private static final int REQ_IMPORT_VCF = 201;
    private static final int REQ_EXPORT_VCF = 202;

    private static final int TAB_CONTACTS = 0;
    private static final int TAB_HIGHLIGHTS = 1;
    private static final int TAB_ORGANIZE = 2;

    private static final int WINDOW = 0xFF121116;
    private static final int NAV_BG = 0xFF18171E;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int DIALOG_BG = 0xFF211F26;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int DANGER = 0xFFF28B82;
    private static final int[] PAL = { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B, 0xFFF2B8D4, 0xFFC6A0F6 };

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mReg = false;

    private int mTab = TAB_CONTACTS;
    private String mQuery = "";
    private long mDetailId = -1L;

    private final List<ContactSummary> mAll = new ArrayList<ContactSummary>();
    private final List<DuplicatePair> mDuplicates = new ArrayList<DuplicatePair>();
    private final Map<String, View> mSectionViews = new LinkedHashMap<String, View>();
    private final List<String> mSectionLetters = new ArrayList<String>();

    private Typeface mBold, mNorm;
    private LinearLayout mContent, mSearchWrap, mDetailBar, mBottomNav;
    private FrameLayout mNavRowWrap, mListWrap;
    private View mNavIndicator;
    private final ImageView[] mNavIcons = new ImageView[3];
    private final TextView[] mNavLabels = new TextView[3];
    private ImageView mClearSearchBtn, mSettingsIcon, mAddFab;
    private ImageView mDetailBack, mDetailStar, mDetailEdit, mDetailMore;
    private EditText mSearchInput;
    private ScrollView mScroll;
    private LinearLayout mFastRail;
    private TextView mFastBubble;

    private static final class ContactSummary {
        final long id;
        String given = "", family = "", rawDisplay = "", display = "", sortKey = "";
        String phonetic = "", company = "", firstPhone = "", firstEmail = "";
        boolean starred = false;
        Bitmap photo = null;
        final List<String> phoneKeys = new ArrayList<String>();
        final List<String> allEmails = new ArrayList<String>();
        ContactSummary(long id) { this.id = id; }
    }

    private static final class DuplicatePair {
        final ContactSummary a, b;
        final String reason;
        DuplicatePair(ContactSummary a, ContactSummary b, String r) { this.a = a; this.b = b; reason = r; }
    }

    private static final class LabeledValue {
        final String value, label;
        LabeledValue(String v, String l) { value = v; label = l; }
    }

    private static final class ContactDetail {
        long id;
        boolean starred = false;
        String name = "", nickname = "", company = "", title = "", phonetic = "";
        String address = "", eventDate = "", eventLabel = "Birthday", notes = "";
        Bitmap photo = null;
        final List<LabeledValue> phones = new ArrayList<LabeledValue>();
        final List<LabeledValue> emails = new ArrayList<LabeledValue>();
    }

    private static final class RecentItem {
        final long contactId;
        final String title, sub;
        final Bitmap photo;
        final int callType;
        RecentItem(long cid, String t, String s, Bitmap p, int ct) {
            contactId = cid; title = t; sub = s; photo = p; callType = ct;
        }
    }

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadTheme(i);
            applyChromeTheme();
            render();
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
        reloadContacts();
        applyChromeTheme();
        render();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        reloadContacts();
        applyChromeTheme();
        render();
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            Uri u = intent.getData();
            String s = u.toString();
            if (s.contains("/contacts/") && !s.endsWith("/contacts")) {
                try {
                    Uri resolved = ContactsContract.Contacts.lookupContact(getContentResolver(), u);
                    mDetailId = ContentUris.parseId(resolved != null ? resolved : u);
                } catch (Throwable ignored) {}
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        reloadContacts();
        if (mDetailId > 0L && findSummary(mDetailId) == null) mDetailId = -1L;
        applyChromeTheme();
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_IMPORT_VCF) {
            InputStream in = null;
            try {
                in = getContentResolver().openInputStream(uri);
                int n = VCardCodec.importFromStream(this, in);
                toast("Imported " + n + (n == 1 ? " contact" : " contacts"));
                reloadContacts();
                render();
            } catch (Throwable e) {
                toast("Import failed");
            } finally {
                if (in != null) try { in.close(); } catch (Throwable ignored) {}
            }
        } else if (req == REQ_EXPORT_VCF) {
            OutputStream out = null;
            try {
                out = getContentResolver().openOutputStream(uri);
                int n = VCardCodec.exportAll(this, out);
                toast("Exported " + n + (n == 1 ? " contact" : " contacts"));
            } catch (Throwable e) {
                toast("Export failed");
            } finally {
                if (out != null) try { out.close(); } catch (Throwable ignored) {}
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (mDetailId > 0L) { mDetailId = -1L; renderWithTransition(-1); return; }
        if (mTab != TAB_CONTACTS) { switchTab(TAB_CONTACTS); return; }
        super.onBackPressed();
    }

    private void buildShell() {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(WINDOW);
        outer.setFocusableInTouchMode(true);
        outer.requestFocus();

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(0, statusBarPx(), 0, 0);

        // Top Search pill (matches Google Contacts OpenSearchBar)
        mSearchWrap = new LinearLayout(this);
        mSearchWrap.setOrientation(LinearLayout.HORIZONTAL);
        mSearchWrap.setGravity(Gravity.CENTER_VERTICAL);
        mSearchWrap.setPadding(9, 0, 4, 0);

        ImageView sic = new ImageView(this);
        sic.setImageResource(R.drawable.ic_search);
        sic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mSearchWrap.addView(sic, new LinearLayout.LayoutParams(13, 13));

        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true);
        mSearchInput.setBackground(null);
        mSearchInput.setHint("Search contacts");
        mSearchInput.setHintTextColor(HINT);
        mSearchInput.setTextColor(INK);
        mSearchInput.setTypeface(mNorm);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        mSearchInput.setPadding(6, 0, 2, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                mQuery = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                mClearSearchBtn.setVisibility(mQuery.length() > 0 ? View.VISIBLE : View.GONE);
                if (mDetailId <= 0L && mTab == TAB_CONTACTS) renderContactsTab();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchWrap.addView(mSearchInput, new LinearLayout.LayoutParams(0, 28, 1f));

        mClearSearchBtn = new ImageView(this);
        mClearSearchBtn.setImageResource(R.drawable.ic_close);
        mClearSearchBtn.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mClearSearchBtn.setPadding(5, 5, 5, 5);
        mClearSearchBtn.setVisibility(View.GONE);
        mClearSearchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mSearchInput.setText(""); }
        });
        mSearchWrap.addView(mClearSearchBtn, new LinearLayout.LayoutParams(22, 22));

        mSettingsIcon = new ImageView(this);
        mSettingsIcon.setImageResource(R.drawable.ic_settings);
        mSettingsIcon.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mSettingsIcon.setPadding(5, 5, 5, 5);
        mSettingsIcon.setBackground(ovalSel(0x00000000, PILL));
        attachPressScale(mSettingsIcon, 0.88f);
        mSettingsIcon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSettings(); }
        });
        mSearchWrap.addView(mSettingsIcon, new LinearLayout.LayoutParams(24, 24));

        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        swLp.setMargins(8, 4, 8, 4);
        main.addView(mSearchWrap, swLp);

        // Detail Top App Bar (Back | spacer | Star | Edit | Overflow)
        mDetailBar = new LinearLayout(this);
        mDetailBar.setOrientation(LinearLayout.HORIZONTAL);
        mDetailBar.setGravity(Gravity.CENTER_VERTICAL);
        mDetailBar.setPadding(6, 4, 6, 2);
        mDetailBar.setVisibility(View.GONE);
        mDetailBack = makeHeaderIcon(R.drawable.ic_back, new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        mDetailBar.addView(mDetailBack, new LinearLayout.LayoutParams(26, 26));
        View spacer = new View(this);
        mDetailBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        mDetailStar = makeHeaderIcon(R.drawable.ic_star_outline, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleDetailStar(); }
        });
        mDetailEdit = makeHeaderIcon(R.drawable.ic_edit, new View.OnClickListener() {
            @Override public void onClick(View v) { if (mDetailId > 0L) launchEditor(mDetailId); }
        });
        mDetailMore = makeHeaderIcon(R.drawable.ic_more, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mDetailId > 0L) showDetailOverflow(loadDetail(mDetailId));
            }
        });
        mDetailBar.addView(mDetailStar, new LinearLayout.LayoutParams(26, 26));
        mDetailBar.addView(mDetailEdit, new LinearLayout.LayoutParams(26, 26));
        mDetailBar.addView(mDetailMore, new LinearLayout.LayoutParams(26, 26));
        main.addView(mDetailBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 32));

        // Main Scroll area + right-edge alphabetical fast-scroll rail
        mListWrap = new FrameLayout(this);
        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mContent = new LinearLayout(this);
        mContent.setOrientation(LinearLayout.VERTICAL);
        mContent.setPadding(8, 2, 8, 52);
        mScroll.addView(mContent);
        mListWrap.addView(mScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mFastRail = new LinearLayout(this);
        mFastRail.setOrientation(LinearLayout.VERTICAL);
        mFastRail.setGravity(Gravity.CENTER);
        mFastRail.setPadding(0, 6, 1, 50);
        mFastRail.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                return handleFastScroll(v, ev);
            }
        });
        mListWrap.addView(mFastRail, new FrameLayout.LayoutParams(
                14, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));

        mFastBubble = new TextView(this);
        mFastBubble.setTypeface(mBold);
        mFastBubble.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        mFastBubble.setGravity(Gravity.CENTER);
        mFastBubble.setVisibility(View.GONE);
        FrameLayout.LayoutParams fbLp = new FrameLayout.LayoutParams(34, 34, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        fbLp.rightMargin = 20;
        mListWrap.addView(mFastBubble, fbLp);

        main.addView(mListWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Shorter Material 3 Expressive Bottom Navigation Bar (Contacts | Highlights | Organize)
        mBottomNav = new LinearLayout(this);
        mBottomNav.setOrientation(LinearLayout.VERTICAL);
        mBottomNav.setBackgroundColor(NAV_BG);

        View navDivider = new View(this);
        navDivider.setBackgroundColor(0xFF23212D);
        mBottomNav.addView(navDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        mNavRowWrap = new FrameLayout(this);
        mNavIndicator = new View(this);
        FrameLayout.LayoutParams indLp = new FrameLayout.LayoutParams(44, 19, Gravity.TOP | Gravity.LEFT);
        indLp.topMargin = 4;
        mNavRowWrap.addView(mNavIndicator, indLp);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = { "Contacts", "Highlights", "Organize" };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, 6, 0, 3);
            attachPressScale(item, 0.92f);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(idx); }
            });
            ImageView iv = new ImageView(this);
            mNavIcons[i] = iv;
            item.addView(iv, new LinearLayout.LayoutParams(15, 15));
            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setGravity(Gravity.CENTER_HORIZONTAL);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 7.8f);
            tv.setIncludeFontPadding(false);
            tv.setPadding(0, 3, 0, 0);
            mNavLabels[i] = tv;
            item.addView(tv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            navRow.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        mNavRowWrap.addView(navRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mBottomNav.addView(mNavRowWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 41));
        main.addView(mBottomNav);

        outer.addView(main);

        // Floating M3 '+' FAB (Contacts tab only)
        mAddFab = new ImageView(this);
        mAddFab.setImageResource(R.drawable.ic_add);
        mAddFab.setPadding(9, 9, 9, 9);
        attachPressScale(mAddFab, 0.90f);
        mAddFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchEditor(-1L); }
        });
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(38, 38, Gravity.BOTTOM | Gravity.RIGHT);
        fl.setMargins(0, 0, 10, 52);
        outer.addView(mAddFab, fl);

        setContentView(outer);
    }

    private ImageView makeHeaderIcon(int res, View.OnClickListener click) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        iv.setPadding(5, 5, 5, 5);
        iv.setBackground(ovalSel(0x00000000, PILL));
        attachPressScale(iv, 0.88f);
        iv.setOnClickListener(click);
        return iv;
    }

    private void applyChromeTheme() {
        M3RoundedBg sb = new M3RoundedBg(CARD, 15f);
        sb.setStroke(OUTLINE, 1f);
        mSearchWrap.setBackground(sb);
        mAddFab.setBackground(new M3RoundedBg(mAccent, 12f));
        mAddFab.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        mNavIndicator.setBackground(new M3RoundedBg(mix(NAV_BG, mAccent, 0.28f), 10f));
        mFastBubble.setBackground(new M3RoundedBg(mAccent, 17f));
        mFastBubble.setTextColor(mAccentOn);
        mDetailBack.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mDetailEdit.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mDetailMore.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        updateNavVisuals(false);
    }

    private void switchTab(int idx) {
        if (mTab == idx && mDetailId <= 0L) return;
        int dir = idx >= mTab ? 1 : -1;
        mTab = idx;
        mDetailId = -1L;
        updateNavVisuals(true);
        renderWithTransition(dir);
    }

    private void updateNavVisuals(boolean animate) {
        int[] filled = { R.drawable.ic_nav_contacts_filled, R.drawable.ic_nav_highlights_filled, R.drawable.ic_nav_organize_filled };
        int[] outline = { R.drawable.ic_nav_contacts, R.drawable.ic_nav_highlights, R.drawable.ic_nav_organize };
        for (int i = 0; i < 3; i++) {
            boolean active = (i == mTab);
            mNavIcons[i].setImageResource(active ? filled[i] : outline[i]);
            mNavIcons[i].setColorFilter(active ? mAccent : INK2, PorterDuff.Mode.SRC_IN);
            mNavLabels[i].setTextColor(active ? INK : INK2);
            mNavLabels[i].setTypeface(active ? mBold : mNorm);
        }
        Runnable move = new Runnable() {
            @Override public void run() {
                int w = mNavRowWrap.getWidth();
                if (w <= 0) return;
                float slot = w / 3f;
                float targetX = slot * mTab + (slot - mNavIndicator.getWidth()) * 0.5f;
                long dur = animate ? Math.round(180L * mAnimScale) : 0L;
                if (dur > 0L) {
                    mNavIndicator.animate().x(targetX).setDuration(dur)
                            .setInterpolator(new DecelerateInterpolator(2.0f)).start();
                } else {
                    mNavIndicator.setX(targetX);
                }
            }
        };
        if (mNavRowWrap.getWidth() > 0) move.run();
        else mNavRowWrap.post(move);
    }

    private void render() {
        if (mDetailId > 0L) {
            mSearchWrap.setVisibility(View.GONE);
            mDetailBar.setVisibility(View.VISIBLE);
            mBottomNav.setVisibility(View.GONE);
            mAddFab.setVisibility(View.GONE);
            mFastRail.setVisibility(View.GONE);
            mFastBubble.setVisibility(View.GONE);
            mContent.setPadding(8, 2, 8, 18);
            renderDetail(loadDetail(mDetailId));
            return;
        }
        mSearchWrap.setVisibility(View.VISIBLE);
        mDetailBar.setVisibility(View.GONE);
        mBottomNav.setVisibility(View.VISIBLE);
        mAddFab.setVisibility(mTab == TAB_CONTACTS ? View.VISIBLE : View.GONE);
        mFastRail.setVisibility(mTab == TAB_CONTACTS ? View.VISIBLE : View.GONE);
        mContent.setPadding(8, 2, mTab == TAB_CONTACTS ? 16 : 8, 52);
        updateNavVisuals(false);
        if (mTab == TAB_CONTACTS) renderContactsTab();
        else if (mTab == TAB_HIGHLIGHTS) renderHighlightsTab();
        else renderOrganizeTab();
    }

    // ---- TAB 0: CONTACTS ----
    private void renderContactsTab() {
        mContent.removeAllViews();
        mSectionViews.clear();
        mSectionLetters.clear();

        List<ContactSummary> shown = new ArrayList<ContactSummary>();
        for (ContactSummary c : mAll) {
            if (mQuery.length() > 0) {
                boolean match = c.display.toLowerCase(Locale.US).contains(mQuery)
                        || c.rawDisplay.toLowerCase(Locale.US).contains(mQuery)
                        || c.firstPhone.toLowerCase(Locale.US).contains(mQuery)
                        || c.company.toLowerCase(Locale.US).contains(mQuery)
                        || c.firstEmail.toLowerCase(Locale.US).contains(mQuery);
                if (!match) continue;
            }
            shown.add(c);
        }

        if (shown.isEmpty()) {
            addEmpty(mQuery.length() > 0 ? "No matching contacts" : "No contacts yet\nTap + to add someone");
            rebuildFastRail();
            return;
        }

        int i = 0;
        while (i < shown.size()) {
            String letter = sectionLetter(shown.get(i).sortKey);
            int j = i;
            while (j < shown.size() && sectionLetter(shown.get(j).sortKey).equals(letter)) j++;
            TextView hdr = makeSectionHeader(letter);
            mContent.addView(hdr);
            mSectionViews.put(letter, hdr);
            mSectionLetters.add(letter);

            for (int k = i; k < j; k++) {
                final ContactSummary c = shown.get(k);
                boolean first = (k == i), last = (k == j - 1);
                LinearLayout row = makeGroupedRow(first, last, new View.OnClickListener() {
                    @Override public void onClick(View v) { mDetailId = c.id; renderWithTransition(1); }
                });
                row.addView(makeAvatar(c.display, c.photo, 28, 11.5f), new LinearLayout.LayoutParams(28, 28));
                LinearLayout tc = new LinearLayout(this);
                tc.setOrientation(LinearLayout.VERTICAL);
                tc.setPadding(8, 0, 4, 0);
                TextView tv = new TextView(this);
                tv.setText(c.display);
                tv.setTypeface(mBold);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.8f);
                tv.setTextColor(INK);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setIncludeFontPadding(false);
                tc.addView(tv);
                String sub = c.firstPhone.length() > 0 ? c.firstPhone : c.company;
                if (sub.length() > 0) {
                    TextView st = new TextView(this);
                    st.setText(sub);
                    st.setTypeface(mNorm);
                    st.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                    st.setTextColor(INK2);
                    st.setSingleLine(true);
                    st.setEllipsize(TextUtils.TruncateAt.END);
                    st.setIncludeFontPadding(false);
                    tc.addView(st);
                }
                row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (c.starred) {
                    ImageView st = new ImageView(this);
                    st.setImageResource(R.drawable.ic_star_filled);
                    st.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
                    st.setPadding(2, 2, 2, 2);
                    row.addView(st, new LinearLayout.LayoutParams(13, 13));
                }
                mContent.addView(row);
            }
            i = j;
        }
        rebuildFastRail();
    }

    private void rebuildFastRail() {
        mFastRail.removeAllViews();
        if (mSectionLetters.size() < 2 || mQuery.length() > 0) {
            mFastRail.setVisibility(View.GONE);
            return;
        }
        mFastRail.setVisibility(View.VISIBLE);
        int maxShown = Math.min(mSectionLetters.size(), 22);
        for (int i = 0; i < maxShown; i++) {
            String l = mSectionLetters.get(i * mSectionLetters.size() / maxShown);
            TextView tv = new TextView(this);
            tv.setText(l);
            tv.setTypeface(mBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 6.8f);
            tv.setTextColor(INK2);
            tv.setGravity(Gravity.CENTER);
            tv.setIncludeFontPadding(false);
            mFastRail.addView(tv, new LinearLayout.LayoutParams(12, 0, 1f));
        }
    }

    private boolean handleFastScroll(View rail, MotionEvent ev) {
        if (mSectionLetters.isEmpty()) return false;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
            float top = rail.getPaddingTop();
            float h = Math.max(1f, rail.getHeight() - top - rail.getPaddingBottom());
            float frac = Math.max(0f, Math.min(0.999f, (ev.getY() - top) / h));
            int idx = (int) (frac * mSectionLetters.size());
            String letter = mSectionLetters.get(idx);
            View target = mSectionViews.get(letter);
            if (target != null) mScroll.scrollTo(0, Math.max(0, target.getTop() - 2));
            mFastBubble.setText(letter);
            mFastBubble.setVisibility(View.VISIBLE);
            return true;
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            mFastBubble.setVisibility(View.GONE);
            return true;
        }
        return false;
    }

    // ---- TAB 1: HIGHLIGHTS ----
    private void renderHighlightsTab() {
        mContent.removeAllViews();

        // Favorites header + Add chip
        LinearLayout favHdr = new LinearLayout(this);
        favHdr.setOrientation(LinearLayout.HORIZONTAL);
        favHdr.setGravity(Gravity.CENTER_VERTICAL);
        favHdr.setPadding(4, 4, 2, 4);
        TextView ft = new TextView(this);
        ft.setText("Favorites");
        ft.setTypeface(mBold);
        ft.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        ft.setTextColor(mAccent);
        favHdr.addView(ft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView addFav = new TextView(this);
        addFav.setText("Add");
        addFav.setTypeface(mBold);
        addFav.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        addFav.setTextColor(mAccent);
        addFav.setPadding(8, 3, 8, 3);
        addFav.setBackground(pillSel(mix(CARD, mAccent, 0.16f), PILL, 10f));
        addFav.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showManageFavoritesDialog(); }
        });
        favHdr.addView(addFav);
        mContent.addView(favHdr);

        List<ContactSummary> favs = new ArrayList<ContactSummary>();
        for (ContactSummary c : mAll) if (c.starred) favs.add(c);

        LinearLayout favCard = new LinearLayout(this);
        favCard.setOrientation(LinearLayout.VERTICAL);
        favCard.setBackground(new M3RoundedBg(CARD, 14f));
        favCard.setPadding(8, 10, 8, 10);
        if (favs.isEmpty()) {
            TextView ef = new TextView(this);
            ef.setText("Star people you contact often");
            ef.setTypeface(mNorm);
            ef.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
            ef.setTextColor(HINT);
            ef.setGravity(Gravity.CENTER);
            ef.setPadding(6, 10, 6, 10);
            favCard.addView(ef);
        } else {
            int idx = 0;
            while (idx < favs.size()) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int col = 0; col < 3; col++) {
                    if (idx < favs.size()) {
                        final ContactSummary c = favs.get(idx++);
                        LinearLayout tile = new LinearLayout(this);
                        tile.setOrientation(LinearLayout.VERTICAL);
                        tile.setGravity(Gravity.CENTER_HORIZONTAL);
                        tile.setPadding(2, 4, 2, 6);
                        attachPressScale(tile, 0.91f);
                        tile.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) { mDetailId = c.id; renderWithTransition(1); }
                        });
                        tile.addView(makeAvatar(c.display, c.photo, 40, 15f), new LinearLayout.LayoutParams(40, 40));
                        TextView nm = new TextView(this);
                        nm.setText(c.display);
                        nm.setTypeface(mBold);
                        nm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
                        nm.setTextColor(INK);
                        nm.setSingleLine(true);
                        nm.setEllipsize(TextUtils.TruncateAt.END);
                        nm.setGravity(Gravity.CENTER);
                        nm.setPadding(0, 4, 0, 0);
                        tile.addView(nm, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                        row.addView(tile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    } else {
                        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                    }
                }
                favCard.addView(row);
            }
        }
        LinearLayout.LayoutParams fcl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fcl.bottomMargin = 8;
        mContent.addView(favCard, fcl);

        // Recent interactions (from CallLog matched to contacts)
        List<RecentItem> recents = loadRecentCalls();
        if (!recents.isEmpty()) {
            mContent.addView(makeSectionHeader("Recents"));
            for (int i = 0; i < recents.size(); i++) {
                final RecentItem r = recents.get(i);
                LinearLayout row = makeGroupedRow(i == 0, i == recents.size() - 1, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (r.contactId > 0L) { mDetailId = r.contactId; renderWithTransition(1); }
                    }
                });
                row.addView(makeAvatar(r.title, r.photo, 26, 10.5f), new LinearLayout.LayoutParams(26, 26));
                LinearLayout tc = new LinearLayout(this);
                tc.setOrientation(LinearLayout.VERTICAL);
                tc.setPadding(8, 0, 4, 0);
                TextView t1 = new TextView(this);
                t1.setText(r.title);
                t1.setTypeface(mBold);
                t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
                t1.setTextColor(INK);
                t1.setSingleLine(true);
                t1.setIncludeFontPadding(false);
                tc.addView(t1);
                TextView t2 = new TextView(this);
                t2.setText(r.sub);
                t2.setTypeface(mNorm);
                t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                t2.setTextColor(r.callType == CallLog.Calls.MISSED_TYPE ? DANGER : INK2);
                t2.setSingleLine(true);
                t2.setIncludeFontPadding(false);
                tc.addView(t2);
                row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                mContent.addView(row);
            }
        }

        // Recently added contacts (top 5 by _ID DESC)
        List<ContactSummary> newest = new ArrayList<ContactSummary>(mAll);
        Collections.sort(newest, new Comparator<ContactSummary>() {
            @Override public int compare(ContactSummary a, ContactSummary b) {
                return a.id < b.id ? 1 : (a.id > b.id ? -1 : 0);
            }
        });
        int showN = Math.min(5, newest.size());
        if (showN > 0) {
            mContent.addView(makeSectionHeader("Recently added"));
            for (int i = 0; i < showN; i++) {
                final ContactSummary c = newest.get(i);
                LinearLayout row = makeGroupedRow(i == 0, i == showN - 1, new View.OnClickListener() {
                    @Override public void onClick(View v) { mDetailId = c.id; renderWithTransition(1); }
                });
                row.addView(makeAvatar(c.display, c.photo, 26, 10.5f), new LinearLayout.LayoutParams(26, 26));
                TextView tv = new TextView(this);
                tv.setText(c.display);
                tv.setTypeface(mBold);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
                tv.setTextColor(INK);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(8, 0, 0, 0);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                mContent.addView(row);
            }
        }
    }

    // ---- TAB 2: ORGANIZE ----
    private void renderOrganizeTab() {
        mContent.removeAllViews();
        detectDuplicates();

        mContent.addView(makeSectionHeader("Organize"));
        int dupCount = mDuplicates.size();
        addOrganizeRow(R.drawable.ic_merge, "Merge & fix",
                dupCount == 0 ? "No duplicates found" : (dupCount + (dupCount == 1 ? " duplicate pair" : " duplicate pairs")),
                dupCount > 0 ? mAccent : INK2, true, false, new Runnable() {
                    @Override public void run() { showMergeDialog(); }
                });
        addOrganizeRow(R.drawable.ic_import, "Import from file (.vcf)",
                "Load vCard contacts via TassVE Files", INK2, false, false, new Runnable() {
                    @Override public void run() { launchImportVcf(); }
                });
        addOrganizeRow(R.drawable.ic_export, "Export to file (.vcf)",
                "Save " + mAll.size() + " contacts as vCard 3.0", INK2, false, true, new Runnable() {
                    @Override public void run() { launchExportVcf(); }
                });

        mContent.addView(makeSectionHeader("Manage"));
        int blkCount = ContactsPrefs.blockedNumbers(this).size();
        addOrganizeRow(R.drawable.ic_block, "Blocked numbers",
                blkCount == 0 ? "No numbers blocked" : (blkCount + (blkCount == 1 ? " number blocked" : " numbers blocked")),
                INK2, true, false, new Runnable() {
                    @Override public void run() { showBlockedDialog(); }
                });
        addOrganizeRow(R.drawable.ic_settings, "Settings",
                "My info, sort order, name format, .vcf", INK2, false, true, new Runnable() {
                    @Override public void run() { openSettings(); }
                });
    }

    private void addOrganizeRow(int iconRes, String title, String sub, int iconTint, boolean first, boolean last, final Runnable action) {
        LinearLayout row = makeGroupedRow(first, last, new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        row.setPadding(10, 9, 10, 9);
        FrameLayout icWrap = new FrameLayout(this);
        icWrap.setBackground(new M3RoundedBg(mix(CARD, iconTint, 0.16f), 14f));
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ic.setPadding(6, 6, 6, 6);
        icWrap.addView(ic, new FrameLayout.LayoutParams(26, 26, Gravity.CENTER));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(26, 26);
        ilp.rightMargin = 9;
        row.addView(icWrap, ilp);

        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTypeface(mBold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        t1.setTextColor(INK);
        t1.setIncludeFontPadding(false);
        tc.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(sub);
        t2.setTypeface(mNorm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.4f);
        t2.setTextColor(INK2);
        t2.setSingleLine(true);
        t2.setEllipsize(TextUtils.TruncateAt.END);
        t2.setPadding(0, 1, 0, 0);
        t2.setIncludeFontPadding(false);
        tc.addView(t2);
        row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mContent.addView(row);
    }

    // ---- CONTACT DETAIL ----
    private void renderDetail(final ContactDetail d) {
        mContent.removeAllViews();
        final String primaryPhone = !d.phones.isEmpty() ? d.phones.get(0).value : "";
        final String primaryEmail = !d.emails.isEmpty() ? d.emails.get(0).value : "";

        mDetailStar.setImageResource(d.starred ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        mDetailStar.setColorFilter(d.starred ? mAccent : INK, PorterDuff.Mode.SRC_IN);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(8, 2, 8, 10);
        top.addView(makeAvatar(d.name, d.photo, 66, 26f), new LinearLayout.LayoutParams(66, 66));

        TextView name = new TextView(this);
        name.setText(d.name.length() > 0 ? d.name : "Unnamed contact");
        name.setTypeface(mBold);
        name.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16.5f);
        name.setTextColor(INK);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = 7;
        top.addView(name, nl);

        String sub = buildSubtitle(d);
        if (sub.length() > 0) {
            TextView st = new TextView(this);
            st.setText(sub);
            st.setTypeface(mNorm);
            st.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
            st.setTextColor(INK2);
            st.setGravity(Gravity.CENTER);
            st.setPadding(0, 2, 0, 0);
            top.addView(st);
        }
        mContent.addView(top);

        // Horizontal pill-shaped action buttons: Call | Text | Email
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al.bottomMargin = 10;

        acts.addView(makePillAction(R.drawable.ic_phone, "Call", primaryPhone.length() > 0, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (primaryPhone.length() == 0) { toast("No phone number"); return; }
                dialNumber(primaryPhone);
            }
        }));
        acts.addView(makePillAction(R.drawable.ic_message, "Text", primaryPhone.length() > 0, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (primaryPhone.length() == 0) { toast("No phone number"); return; }
                smsNumber(primaryPhone);
            }
        }));
        acts.addView(makePillAction(R.drawable.ic_mail, "Email", primaryEmail.length() > 0, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (primaryEmail.length() == 0) { toast("No email address"); return; }
                try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(primaryEmail)))); }
                catch (Throwable e) { toast("No email app"); }
            }
        }));
        mContent.addView(acts, al);

        // Contact info rounded tonal container
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(new M3RoundedBg(CARD, 14f));
        card.setPadding(11, 9, 9, 6);
        TextView hdr = new TextView(this);
        hdr.setText("Contact info");
        hdr.setTypeface(mBold);
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
        hdr.setTextColor(mAccent);
        hdr.setPadding(0, 0, 0, 5);
        card.addView(hdr);

        for (final LabeledValue lv : d.phones) {
            addInfoRow(card, R.drawable.ic_phone, lv.value, lv.label, true, new View.OnClickListener() {
                @Override public void onClick(View v) { dialNumber(lv.value); }
            }, new View.OnClickListener() {
                @Override public void onClick(View v) { smsNumber(lv.value); }
            });
        }
        for (final LabeledValue lv : d.emails) {
            addInfoRow(card, R.drawable.ic_mail, lv.value, lv.label, false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(lv.value)))); }
                    catch (Throwable ignored) { toast("No email app"); }
                }
            }, null);
        }
        if (d.company.length() > 0 || d.title.length() > 0) {
            addInfoRow(card, R.drawable.ic_business, d.company.length() > 0 ? d.company : d.title,
                    (d.company.length() > 0 && d.title.length() > 0) ? d.title : "Company", false, null, null);
        }
        if (d.address.length() > 0) addInfoRow(card, R.drawable.ic_location, d.address, "Address", false, null, null);
        if (d.eventDate.length() > 0) addInfoRow(card, R.drawable.ic_event, d.eventDate, d.eventLabel, false, null, null);
        if (d.notes.length() > 0) addInfoRow(card, R.drawable.ic_notes, d.notes, "Notes", false, null, null);

        if (d.phones.isEmpty() && d.emails.isEmpty() && d.company.length() == 0 && d.title.length() == 0
                && d.address.length() == 0 && d.eventDate.length() == 0 && d.notes.length() == 0) {
            TextView none = new TextView(this);
            none.setText("No details added yet");
            none.setTextColor(HINT);
            none.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
            none.setPadding(0, 2, 0, 6);
            card.addView(none);
        }
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.bottomMargin = 8;
        mContent.addView(card, cl);

        // Contact actions rounded tonal container
        boolean blocked = primaryPhone.length() > 0 && ContactsPrefs.isBlocked(this, primaryPhone);
        mContent.addView(makeActionListRow(R.drawable.ic_share, "Share contact (vCard)", INK, true, false, new Runnable() {
            @Override public void run() { shareVCard(d); }
        }));
        if (primaryPhone.length() > 0) {
            final boolean isBlk = blocked;
            mContent.addView(makeActionListRow(R.drawable.ic_block, isBlk ? "Unblock number" : "Block number",
                    isBlk ? mAccent : INK, false, false, new Runnable() {
                        @Override public void run() {
                            if (isBlk) { ContactsPrefs.removeBlocked(ContactsActivity.this, primaryPhone); toast("Unblocked"); }
                            else { ContactsPrefs.addBlocked(ContactsActivity.this, primaryPhone); toast("Blocked"); }
                            renderDetail(loadDetail(d.id));
                        }
                    }));
        }
        mContent.addView(makeActionListRow(R.drawable.ic_delete, "Delete contact", DANGER, false, true, new Runnable() {
            @Override public void run() { confirmDelete(d); }
        }));
    }

    private LinearLayout makePillAction(int iconRes, String label, boolean enabled, boolean gap, View.OnClickListener click) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        int bg = enabled ? mix(CARD, mAccent, 0.24f) : CARD;
        int fg = enabled ? mAccent : HINT;
        pill.setBackground(pillSel(bg, PILL, 15f));
        pill.setPadding(6, 0, 6, 0);
        attachPressScale(pill, 0.92f);
        pill.setOnClickListener(click);

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(fg, PorterDuff.Mode.SRC_IN);
        pill.addView(iv, new LinearLayout.LayoutParams(12, 12));

        TextView tv = new TextView(this);
        tv.setText(" " + label);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        tv.setTextColor(fg);
        tv.setIncludeFontPadding(false);
        pill.addView(tv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 30, 1f);
        if (gap) lp.leftMargin = 5;
        pill.setLayoutParams(lp);
        return pill;
    }

    private LinearLayout makeActionListRow(int iconRes, String label, int color, boolean first, boolean last, final Runnable run) {
        LinearLayout row = makeGroupedRow(first, last, new View.OnClickListener() {
            @Override public void onClick(View v) { run.run(); }
        });
        row.setPadding(11, 9, 11, 9);
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(14, 14);
        ilp.rightMargin = 9;
        row.addView(ic, ilp);
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        tv.setTextColor(color);
        tv.setIncludeFontPadding(false);
        row.addView(tv);
        return row;
    }

    private void addInfoRow(LinearLayout p, int iconRes, String val, String lbl, boolean showSms,
                            View.OnClickListener click, View.OnClickListener smsClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 3, 2, 6);
        if (click != null) {
            row.setBackground(pillSel(0x00000000, PILL, 8f));
            row.setOnClickListener(click);
        }
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(13, 13);
        ilp.rightMargin = 8;
        row.addView(ic, ilp);

        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(val);
        t1.setTypeface(mBold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        t1.setTextColor(INK);
        tc.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(lbl);
        t2.setTypeface(mNorm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
        t2.setTextColor(INK2);
        tc.addView(t2);
        row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (showSms && smsClick != null) {
            ImageView msg = new ImageView(this);
            msg.setImageResource(R.drawable.ic_message);
            msg.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
            msg.setPadding(5, 5, 5, 5);
            msg.setBackground(ovalSel(0x00000000, PILL));
            msg.setOnClickListener(smsClick);
            row.addView(msg, new LinearLayout.LayoutParams(22, 22));
        }
        p.addView(row);
    }

    private void showDetailOverflow(final ContactDetail d) {
        final Dialog dlg = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle(d.name.length() > 0 ? d.name : "Contact"));
        box.addView(makeDialogOpt("Share contact (vCard)", INK, new Runnable() {
            @Override public void run() { dlg.dismiss(); shareVCard(d); }
        }));
        if (!d.phones.isEmpty()) {
            final String p = d.phones.get(0).value;
            final boolean blk = ContactsPrefs.isBlocked(this, p);
            box.addView(makeDialogOpt(blk ? "Unblock number" : "Block number", INK, new Runnable() {
                @Override public void run() {
                    dlg.dismiss();
                    if (blk) ContactsPrefs.removeBlocked(ContactsActivity.this, p);
                    else ContactsPrefs.addBlocked(ContactsActivity.this, p);
                    toast(blk ? "Unblocked" : "Blocked");
                    renderDetail(loadDetail(d.id));
                }
            }));
        }
        box.addView(makeDialogOpt("Delete contact", DANGER, new Runnable() {
            @Override public void run() { dlg.dismiss(); confirmDelete(d); }
        }));
        dlg.setContentView(box, new ViewGroup.LayoutParams(196, ViewGroup.LayoutParams.WRAP_CONTENT));
        dlg.show();
    }

    private void toggleDetailStar() {
        if (mDetailId <= 0L) return;
        ContactSummary s = findSummary(mDetailId);
        boolean next = s == null || !s.starred;
        try {
            ContentValues cv = new ContentValues();
            cv.put(ContactsContract.Contacts.STARRED, next ? 1 : 0);
            getContentResolver().update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, mDetailId),
                    cv, null, null);
            if (s != null) s.starred = next;
            mDetailStar.setImageResource(next ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
            mDetailStar.setColorFilter(next ? mAccent : INK, PorterDuff.Mode.SRC_IN);
            toast(next ? "Added to favorites" : "Removed from favorites");
        } catch (Throwable ignored) {}
    }

    private void shareVCard(ContactDetail d) {
        String vcf = VCardCodec.exportSingle(this, d.id);
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, d.name);
            send.putExtra(Intent.EXTRA_TEXT, vcf);
            startActivity(Intent.createChooser(send, "Share vCard"));
        } catch (Throwable e) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(d.name, vcf));
                toast("vCard copied to clipboard");
            } catch (Throwable ignored) { toast("Share unavailable"); }
        }
    }

    // ---- DIALOGS: FAVORITES, MERGE & FIX, BLOCKED, DELETE ----
    private void showManageFavoritesDialog() {
        final Dialog d = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Favorites"));
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (final ContactSummary c : mAll) {
            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(6, 5, 6, 5);
            row.setBackground(pillSel(0x00000000, PILL, 8f));
            TextView tv = new TextView(this);
            tv.setText(c.display);
            tv.setTextColor(INK);
            tv.setTypeface(mNorm);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final ImageView st = new ImageView(this);
            st.setImageResource(c.starred ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
            st.setColorFilter(c.starred ? mAccent : HINT, PorterDuff.Mode.SRC_IN);
            row.addView(st, new LinearLayout.LayoutParams(15, 15));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    c.starred = !c.starred;
                    try {
                        ContentValues cv = new ContentValues();
                        cv.put(ContactsContract.Contacts.STARRED, c.starred ? 1 : 0);
                        getContentResolver().update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, c.id),
                                cv, null, null);
                    } catch (Throwable ignored) {}
                    st.setImageResource(c.starred ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
                    st.setColorFilter(c.starred ? mAccent : HINT, PorterDuff.Mode.SRC_IN);
                }
            });
            list.addView(row);
        }
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 160));
        TextView done = makeFilledBtn("Done", mAccent, mAccentOn);
        done.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); render(); }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.gravity = Gravity.RIGHT;
        dlp.topMargin = 8;
        box.addView(done, dlp);
        d.setContentView(box, new ViewGroup.LayoutParams(204, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showMergeDialog() {
        detectDuplicates();
        final Dialog d = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Merge & fix"));
        if (mDuplicates.isEmpty()) {
            TextView ok = new TextView(this);
            ok.setText("All contacts look clean. No duplicate names or numbers found.");
            ok.setTextColor(INK2);
            ok.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
            ok.setPadding(4, 4, 4, 10);
            box.addView(ok);
        } else {
            ScrollView sv = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (final DuplicatePair pair : mDuplicates) {
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(new M3RoundedBg(CARD, 10f));
                card.setPadding(8, 6, 8, 6);
                LinearLayout tc = new LinearLayout(this);
                tc.setOrientation(LinearLayout.VERTICAL);
                TextView t1 = new TextView(this);
                t1.setText(pair.a.display + " + " + pair.b.display);
                t1.setTypeface(mBold);
                t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
                t1.setTextColor(INK);
                tc.addView(t1);
                TextView t2 = new TextView(this);
                t2.setText(pair.reason);
                t2.setTextColor(INK2);
                t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
                tc.addView(t2);
                card.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView mBtn = makeFilledBtn("Merge", mAccent, mAccentOn);
                mBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        mergeContacts(pair.a, pair.b);
                        d.dismiss();
                        reloadContacts();
                        render();
                        toast("Merged contacts");
                    }
                });
                card.addView(mBtn);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.bottomMargin = 4;
                list.addView(card, clp);
            }
            sv.addView(list);
            box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        TextView close = new TextView(this);
        close.setText("Close");
        close.setTypeface(mBold);
        close.setTextColor(mAccent);
        close.setPadding(10, 6, 10, 4);
        close.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.RIGHT;
        clp.topMargin = 4;
        box.addView(close, clp);
        d.setContentView(box, new ViewGroup.LayoutParams(210, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showBlockedDialog() {
        final Dialog d = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Blocked numbers"));
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText et = new EditText(this);
        et.setHint("Enter number");
        et.setHintTextColor(HINT);
        et.setTextColor(INK);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_PHONE);
        et.setPadding(8, 4, 8, 4);
        M3RoundedBg ebg = new M3RoundedBg(WINDOW, 8f);
        ebg.setStroke(OUTLINE, 1f);
        et.setBackground(ebg);
        addRow.addView(et, new LinearLayout.LayoutParams(0, 28, 1f));
        TextView addBtn = makeFilledBtn("Add", mAccent, mAccentOn);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 28);
        alp.leftMargin = 5;
        addRow.addView(addBtn, alp);
        box.addView(addRow);

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, 6, 0, 2);
        box.addView(listBox);
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = new Runnable() {
            @Override public void run() {
                listBox.removeAllViews();
                List<String> nums = ContactsPrefs.blockedNumbers(ContactsActivity.this);
                if (nums.isEmpty()) {
                    TextView empty = new TextView(ContactsActivity.this);
                    empty.setText("No blocked numbers");
                    empty.setTextColor(HINT);
                    empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
                    empty.setPadding(4, 6, 4, 6);
                    listBox.addView(empty);
                    return;
                }
                for (final String num : nums) {
                    LinearLayout row = new LinearLayout(ContactsActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(8, 5, 4, 5);
                    row.setBackground(new M3RoundedBg(CARD, 9f));
                    TextView tv = new TextView(ContactsActivity.this);
                    tv.setText(num);
                    tv.setTextColor(INK);
                    tv.setTypeface(mBold);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
                    row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    ImageView rm = new ImageView(ContactsActivity.this);
                    rm.setImageResource(R.drawable.ic_close);
                    rm.setColorFilter(DANGER, PorterDuff.Mode.SRC_IN);
                    rm.setPadding(5, 5, 5, 5);
                    rm.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ContactsPrefs.removeBlocked(ContactsActivity.this, num);
                            refresh[0].run();
                            if (mTab == TAB_ORGANIZE) renderOrganizeTab();
                        }
                    });
                    row.addView(rm, new LinearLayout.LayoutParams(22, 22));
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = 3;
                    listBox.addView(row, rlp);
                }
            }
        };
        refresh[0].run();
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String n = et.getText().toString().trim();
                if (n.length() == 0) return;
                ContactsPrefs.addBlocked(ContactsActivity.this, n);
                et.setText("");
                refresh[0].run();
                if (mTab == TAB_ORGANIZE) renderOrganizeTab();
            }
        });
        TextView done = new TextView(this);
        done.setText("Done");
        done.setTypeface(mBold);
        done.setTextColor(mAccent);
        done.setPadding(10, 6, 10, 4);
        done.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.gravity = Gravity.RIGHT;
        dlp.topMargin = 4;
        box.addView(done, dlp);
        d.setContentView(box, new ViewGroup.LayoutParams(206, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void confirmDelete(final ContactDetail d) {
        final Dialog dlg = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Delete contact?"));
        TextView m = new TextView(this);
        m.setText("Delete " + d.name + "?");
        m.setTypeface(mNorm);
        m.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        m.setTextColor(INK2);
        m.setPadding(4, 2, 4, 12);
        box.addView(m);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT);
        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTypeface(mBold);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        cancel.setTextColor(mAccent);
        cancel.setPadding(10, 5, 10, 5);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { dlg.dismiss(); } });
        btns.addView(cancel);

        TextView ok = makeFilledBtn("Delete", DANGER, 0xFF1A0909);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                deleteContactRaw(d.id);
                reloadContacts();
                mDetailId = -1L;
                render();
                toast("Deleted");
                dlg.dismiss();
            }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.leftMargin = 6;
        btns.addView(ok, olp);
        box.addView(btns);
        dlg.setContentView(box, new ViewGroup.LayoutParams(196, ViewGroup.LayoutParams.WRAP_CONTENT));
        dlg.show();
    }

    // ---- DATA LOADING (SINGLE BATCH QUERY, ZERO N+1) ----
    private void reloadContacts() {
        mAll.clear();
        ContentResolver cr = getContentResolver();
        int sortMode = ContactsPrefs.sortBy(this);
        int fmtMode = ContactsPrefs.nameFormat(this);
        Map<Long, ContactSummary> byId = new LinkedHashMap<Long, ContactSummary>();

        Cursor cc = null;
        try {
            cc = cr.query(ContactsContract.Contacts.CONTENT_URI,
                    new String[] { ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.STARRED },
                    null, null, null);
            if (cc != null) {
                while (cc.moveToNext()) {
                    long id = cc.getLong(0);
                    ContactSummary cs = new ContactSummary(id);
                    cs.rawDisplay = safe(cc.getString(1));
                    cs.starred = cc.getInt(2) != 0;
                    byId.put(Long.valueOf(id), cs);
                }
            }
        } catch (Throwable ignored) {} finally { if (cc != null) cc.close(); }

        if (!byId.isEmpty()) {
            Cursor dc = null;
            try {
                dc = cr.query(Data.CONTENT_URI,
                        new String[] { Data.CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA7, Data.DATA9, Data.DATA15 },
                        null, null, Data._ID + " ASC");
                if (dc != null) {
                    while (dc.moveToNext()) {
                        ContactSummary cs = byId.get(Long.valueOf(dc.getLong(0)));
                        if (cs == null) continue;
                        String mime = dc.getString(1);
                        if (StructuredName.CONTENT_ITEM_TYPE.equals(mime)) {
                            cs.given = safe(dc.getString(3));
                            cs.family = safe(dc.getString(4));
                            String pg = safe(dc.getString(5));
                            String pf = safe(dc.getString(6));
                            if (pg.length() > 0 || pf.length() > 0) cs.phonetic = (pg + " " + pf).trim();
                        } else if (Phone.CONTENT_ITEM_TYPE.equals(mime)) {
                            String p = safe(dc.getString(2));
                            if (p.length() > 0) {
                                if (cs.firstPhone.length() == 0) cs.firstPhone = p;
                                String mk = ContactsPrefs.matchKey(p);
                                if (mk.length() >= 4 && !cs.phoneKeys.contains(mk)) cs.phoneKeys.add(mk);
                            }
                        } else if (Email.CONTENT_ITEM_TYPE.equals(mime)) {
                            String em = safe(dc.getString(2));
                            if (em.length() > 0) {
                                if (cs.firstEmail.length() == 0) cs.firstEmail = em;
                                cs.allEmails.add(em.toLowerCase(Locale.US));
                            }
                        } else if (Organization.CONTENT_ITEM_TYPE.equals(mime)) {
                            if (cs.company.length() == 0) cs.company = safe(dc.getString(2));
                        } else if (Photo.CONTENT_ITEM_TYPE.equals(mime)) {
                            byte[] b = dc.getBlob(7);
                            if (b != null && b.length > 0 && cs.photo == null) {
                                cs.photo = BitmapFactory.decodeByteArray(b, 0, b.length);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {} finally { if (dc != null) dc.close(); }
        }

        for (ContactSummary cs : byId.values()) {
            cs.display = ContactsPrefs.formatDisplayName(cs.given, cs.family, cs.rawDisplay, fmtMode);
            if (cs.display.length() == 0 && cs.firstPhone.length() > 0) cs.display = cs.firstPhone;
            if (cs.display.length() == 0) continue;
            cs.sortKey = ContactsPrefs.sortKey(cs.given, cs.family, cs.rawDisplay, sortMode);
            mAll.add(cs);
        }

        Collections.sort(mAll, new Comparator<ContactSummary>() {
            @Override public int compare(ContactSummary a, ContactSummary b) {
                return a.sortKey.compareToIgnoreCase(b.sortKey);
            }
        });
    }

    private void detectDuplicates() {
        mDuplicates.clear();
        Set<String> seen = new HashSet<String>();
        for (int i = 0; i < mAll.size(); i++) {
            ContactSummary a = mAll.get(i);
            for (int j = i + 1; j < mAll.size(); j++) {
                ContactSummary b = mAll.get(j);
                String reason = null;
                if (a.rawDisplay.length() > 0 && a.rawDisplay.equalsIgnoreCase(b.rawDisplay)) {
                    reason = "Same name";
                } else {
                    for (String k : a.phoneKeys) {
                        if (k.length() >= 7 && b.phoneKeys.contains(k)) {
                            reason = "Same phone number";
                            break;
                        }
                    }
                }
                if (reason != null) {
                    String pk = a.id + ":" + b.id;
                    if (seen.add(pk)) mDuplicates.add(new DuplicatePair(a, b, reason));
                }
            }
        }
    }

    private void mergeContacts(ContactSummary keep, ContactSummary drop) {
        ContentResolver cr = getContentResolver();
        long keepRaw = findRawContactId(keep.id);
        long dropRaw = findRawContactId(drop.id);
        if (keepRaw <= 0L || dropRaw <= 0L) return;

        Set<String> existing = new HashSet<String>();
        Cursor kc = null;
        try {
            kc = cr.query(Data.CONTENT_URI, new String[] { Data.MIMETYPE, Data.DATA1 },
                    Data.RAW_CONTACT_ID + "=?", new String[] { String.valueOf(keepRaw) }, null);
            if (kc != null) {
                while (kc.moveToNext()) {
                    existing.add(kc.getString(0) + "|" + safe(kc.getString(1)).toLowerCase(Locale.US));
                }
            }
        } catch (Throwable ignored) {} finally { if (kc != null) kc.close(); }

        ArrayList<ContentProviderOperation> ops = new ArrayList<ContentProviderOperation>();
        Cursor dc = null;
        try {
            dc = cr.query(Data.CONTENT_URI,
                    new String[] { Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4 },
                    Data.RAW_CONTACT_ID + "=?", new String[] { String.valueOf(dropRaw) }, null);
            if (dc != null) {
                while (dc.moveToNext()) {
                    String mime = dc.getString(0);
                    String d1 = safe(dc.getString(1));
                    if (StructuredName.CONTENT_ITEM_TYPE.equals(mime) || Photo.CONTENT_ITEM_TYPE.equals(mime)) continue;
                    String key = mime + "|" + d1.toLowerCase(Locale.US);
                    if (d1.length() > 0 && !existing.contains(key)) {
                        ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                                .withValue(Data.RAW_CONTACT_ID, Long.valueOf(keepRaw))
                                .withValue(Data.MIMETYPE, mime)
                                .withValue(Data.DATA1, d1)
                                .withValue(Data.DATA2, dc.getString(2))
                                .withValue(Data.DATA3, dc.getString(3))
                                .withValue(Data.DATA4, dc.getString(4))
                                .build());
                        existing.add(key);
                    }
                }
            }
        } catch (Throwable ignored) {} finally { if (dc != null) dc.close(); }

        try {
            if (!ops.isEmpty()) cr.applyBatch(ContactsContract.AUTHORITY, ops);
            if (drop.starred && !keep.starred) {
                ContentValues cv = new ContentValues();
                cv.put(ContactsContract.Contacts.STARRED, 1);
                cr.update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, keep.id), cv, null, null);
            }
            cr.delete(RawContacts.CONTENT_URI, RawContacts._ID + "=?", new String[] { String.valueOf(dropRaw) });
        } catch (Throwable ignored) {}
    }

    private long findRawContactId(long contactId) {
        Cursor c = null;
        try {
            c = getContentResolver().query(RawContacts.CONTENT_URI,
                    new String[] { RawContacts._ID },
                    RawContacts.CONTACT_ID + "=? AND " + RawContacts.DELETED + "=0",
                    new String[] { String.valueOf(contactId) }, null);
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return -1L;
    }

    private List<RecentItem> loadRecentCalls() {
        List<RecentItem> out = new ArrayList<RecentItem>();
        Map<String, ContactSummary> byPhone = new HashMap<String, ContactSummary>();
        for (ContactSummary cs : mAll) {
            for (String mk : cs.phoneKeys) byPhone.put(mk, cs);
        }
        Cursor c = null;
        try {
            c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                    new String[] { CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE, CallLog.Calls.TYPE },
                    null, null, CallLog.Calls.DATE + " DESC");
            SimpleDateFormat sdf = new SimpleDateFormat("MMM d, HH:mm", Locale.US);
            Set<String> seen = new HashSet<String>();
            if (c != null) {
                while (c.moveToNext() && out.size() < 5) {
                    String num = safe(c.getString(0));
                    String mk = ContactsPrefs.matchKey(num);
                    if (mk.length() == 0 || !seen.add(mk)) continue;
                    ContactSummary match = byPhone.get(mk);
                    if (match == null) continue;
                    long dt = c.getLong(2);
                    int type = c.getInt(3);
                    String kind = type == CallLog.Calls.MISSED_TYPE ? "Missed"
                            : (type == CallLog.Calls.OUTGOING_TYPE ? "Outgoing" : "Incoming");
                    out.add(new RecentItem(match.id, match.display, kind + " \u00b7 " + sdf.format(new Date(dt)), match.photo, type));
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return out;
    }

    private ContactDetail loadDetail(long contactId) {
        ContactDetail d = new ContactDetail();
        d.id = contactId;
        ContactSummary sum = findSummary(contactId);
        if (sum != null) { d.name = sum.display; d.photo = sum.photo; d.starred = sum.starred; d.phonetic = sum.phonetic; }
        Cursor c = null;
        try {
            c = getContentResolver().query(Data.CONTENT_URI,
                    new String[] { Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA4 },
                    Data.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) }, Data._ID + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String mime = c.getString(0);
                    String d1 = safe(c.getString(1));
                    if (Phone.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
                        d.phones.add(new LabeledValue(d1, ContactEditorActivity.phoneLabel(c.getInt(2))));
                    } else if (Email.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
                        d.emails.add(new LabeledValue(d1, ContactEditorActivity.emailLabel(c.getInt(2))));
                    } else if (Organization.CONTENT_ITEM_TYPE.equals(mime)) {
                        d.company = d1;
                        d.title = safe(c.getString(3));
                    } else if (Nickname.CONTENT_ITEM_TYPE.equals(mime)) {
                        d.nickname = d1;
                    } else if (StructuredPostal.CONTENT_ITEM_TYPE.equals(mime)) {
                        d.address = d1;
                    } else if (Event.CONTENT_ITEM_TYPE.equals(mime)) {
                        d.eventDate = d1;
                        d.eventLabel = ContactEditorActivity.eventLabel(c.getInt(2));
                    } else if (Note.CONTENT_ITEM_TYPE.equals(mime)) {
                        d.notes = d1;
                    }
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return d;
    }

    private void deleteContactRaw(long contactId) {
        try {
            getContentResolver().delete(RawContacts.CONTENT_URI,
                    RawContacts.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) });
        } catch (Throwable ignored) {}
    }

    private void launchEditor(long contactId) {
        Intent i = new Intent(this, ContactEditorActivity.class);
        if (contactId > 0L) {
            i.setAction(Intent.ACTION_EDIT);
            i.setData(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId));
        } else {
            i.setAction(Intent.ACTION_INSERT);
            i.setData(ContactsContract.Contacts.CONTENT_URI);
        }
        startActivity(i);
        if (mAnimScale > 0f) overridePendingTransition(android.R.anim.fade_in, 0);
    }

    private void openSettings() {
        startActivity(new Intent(this, ContactsSettingsActivity.class));
        if (mAnimScale > 0f) overridePendingTransition(android.R.anim.slide_in_left, 0);
    }

    private void launchImportVcf() {
        try {
            Intent i = new Intent(ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra("android.intent.extra.MIME_TYPES", new String[] { "text/x-vcard", "text/vcard" });
            startActivityForResult(i, REQ_IMPORT_VCF);
        } catch (Throwable e) { toast("File picker unavailable"); }
    }

    private void launchExportVcf() {
        try {
            Intent i = new Intent(ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/x-vcard");
            i.putExtra("android.intent.extra.TITLE", "contacts.vcf");
            startActivityForResult(i, REQ_EXPORT_VCF);
        } catch (Throwable e) { toast("File picker unavailable"); }
    }

    private void dialNumber(String num) {
        try { startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num)))); }
        catch (Throwable e) { toast("Call unavailable"); }
    }

    private void smsNumber(String num) {
        try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num)))); }
        catch (Throwable e) { toast("Messages unavailable"); }
    }

    // ---- UI HELPERS ----
    private LinearLayout makeGroupedRow(boolean first, boolean last, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(8, 7, 10, 7);
        float tr = first ? 14f : 3f;
        float br = last ? 14f : 3f;
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] { android.R.attr.state_pressed }, new M3RoundedBg(PILL, tr, tr, br, br));
        bg.addState(new int[] {}, new M3RoundedBg(CARD, tr, tr, br, br));
        row.setBackground(bg);
        attachPressScale(row, 0.97f);
        row.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = last ? 5 : 2;
        row.setLayoutParams(lp);
        return row;
    }

    private TextView makeSectionHeader(String title) {
        TextView hdr = new TextView(this);
        hdr.setText(title);
        hdr.setTypeface(mBold);
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
        hdr.setTextColor(mAccent);
        hdr.setPadding(6, 5, 0, 3);
        return hdr;
    }

    private void addEmpty(String msg) {
        TextView empty = new TextView(this);
        empty.setText(msg);
        empty.setTypeface(mNorm);
        empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        empty.setTextColor(HINT);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(16, 48, 16, 48);
        mContent.addView(empty);
    }

    private String buildSubtitle(ContactDetail d) {
        List<String> parts = new ArrayList<String>();
        if (d.title.length() > 0 && d.company.length() > 0) parts.add(d.title + " \u00b7 " + d.company);
        else if (d.company.length() > 0) parts.add(d.company);
        else if (d.title.length() > 0) parts.add(d.title);
        else if (d.nickname.length() > 0) parts.add("\"" + d.nickname + "\"");
        if (d.phonetic.length() > 0) parts.add(d.phonetic);
        return TextUtils.join(" \u00b7 ", parts);
    }

    private ContactSummary findSummary(long id) {
        for (ContactSummary s : mAll) if (s.id == id) return s;
        return null;
    }

    private ContactPhotoView makeAvatar(String name, Bitmap photo, int sz, float txtPx) {
        ContactPhotoView av = new ContactPhotoView(this);
        if (photo != null) {
            av.setPhoto(photo);
        } else {
            int col = PAL[Math.abs(name.hashCode()) % PAL.length];
            String letter = name.trim().length() > 0 ? name.trim().substring(0, 1).toUpperCase(Locale.US) : "#";
            av.setMonogram(letter, mix(CARD, col, 0.30f), col, txtPx);
        }
        return av;
    }

    private String sectionLetter(String s) {
        if (s == null || s.length() == 0) return "#";
        String c = s.substring(0, 1).toUpperCase(Locale.US);
        return Character.isLetter(c.charAt(0)) ? c : "#";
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
        try { mAnimScale = Math.max(0f, Math.min(2f, Settings.Global.getFloat(cr, "animator_duration_scale"))); }
        catch (Throwable ignored) { mAnimScale = 0.5f; }
    }

    private void renderWithTransition(int dir) {
        long dur = Math.round(190L * mAnimScale);
        if (dur <= 0L) { render(); mScroll.scrollTo(0, 0); return; }
        mContent.animate().cancel();
        mContent.setAlpha(0f);
        mContent.setTranslationX(dir * 20f);
        render();
        mScroll.scrollTo(0, 0);
        mContent.animate().alpha(1f).translationX(0f).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(2.0f)).start();
    }

    private void attachPressScale(final View v, final float s) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                long dDown = Math.round(60L * mAnimScale);
                long dUp = Math.round(120L * mAnimScale);
                if (act == MotionEvent.ACTION_DOWN) {
                    if (dDown > 0L) view.animate().scaleX(s).scaleY(s).setDuration(dDown).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (dUp > 0L) view.animate().scaleX(1f).scaleY(1f).setDuration(dUp)
                            .setInterpolator(new DecelerateInterpolator(1.8f)).start();
                    else { view.setScaleX(1f); view.setScaleY(1f); }
                }
                return false;
            }
        });
    }

    private Dialog newDialog() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
            lp.width = android.view.WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            lp.flags |= android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            w.setAttributes(lp);
            View decor = w.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
        }
        return d;
    }

    private LinearLayout newDialogBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E1C24);
        float r = 25f * getResources().getDisplayMetrics().density;
        bg.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f });
        box.setBackground(bg);
        box.setPadding(14, 10, 14, 12);
        View handle = new View(this);
        GradientDrawable hd = new GradientDrawable();
        hd.setColor(0xFF5E5A68);
        hd.setCornerRadius(2f);
        handle.setBackground(hd);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(28, 3);
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = 8;
        box.addView(handle, hlp);
        return box;
    }

    private TextView makeDialogTitle(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(mBold);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        t.setTextColor(INK);
        t.setPadding(4, 0, 4, 6);
        return t;
    }

    private TextView makeDialogOpt(String lbl, int color, final Runnable r) {
        TextView tv = new TextView(this);
        tv.setText(lbl);
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
        tv.setTextColor(color);
        tv.setPadding(10, 8, 10, 8);
        tv.setBackground(pillSel(0x00000000, PILL, 10f));
        tv.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        return tv;
    }

    private TextView makeFilledBtn(String lbl, int bg, int fg) {
        TextView tv = new TextView(this);
        tv.setText(lbl);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        tv.setTextColor(fg);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(new M3RoundedBg(bg, 12f));
        tv.setPadding(11, 5, 11, 5);
        return tv;
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }
    private static StateListDrawable ovalSel(int n, int p) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, oval(p));
        s.addState(new int[] {}, oval(n));
        return s;
    }
    private static StateListDrawable pillSel(int n, int p, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, new M3RoundedBg(p, r));
        s.addState(new int[] {}, new M3RoundedBg(n, r));
        return s;
    }
    private static GradientDrawable oval(int col) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(col);
        return g;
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
    private static String safe(String s) { return s != null ? s.trim() : ""; }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
