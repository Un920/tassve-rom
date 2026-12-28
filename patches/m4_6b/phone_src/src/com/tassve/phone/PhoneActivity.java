package com.tassve.phone;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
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
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pixel M3 Phone (com.tassve.phone):
 *  - Bottom nav: Favorites | Recents (CallLog.Calls) | Contacts (ContactsContract)
 *  - Rounded-square M3 Dialpad FAB + true Pixel M3 Dialpad bottom sheet
 *  - Live number-to-contact match + signature rounded green Call pill (#34A853)
 */
public final class PhoneActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int CALL_GREEN = 0xFF34A853;
    private static final int MISSED_RED = 0xFFF28B82;
    private static final int[] AVATAR_PAL = { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B, 0xFFF2B8D4, 0xFFC6A0F6 };

    private static final int TAB_FAV = 0;
    private static final int TAB_RECENTS = 1;
    private static final int TAB_CONTACTS = 2;

    private int mAccent = 0xFFD0BCFF, mAccentOn = 0xFF381E72;
    private int mTab = TAB_RECENTS;
    private boolean mDialpadOpen = false;
    private boolean mReg = false;
    private String mQuery = "";
    private final StringBuilder mDigits = new StringBuilder();
    private final List<ContactRow> mAllContacts = new ArrayList<ContactRow>();

    private Typeface mBold, mNorm;
    private LinearLayout mListWrap, mSearchWrap, mDialpadSheet, mMatchRow;
    private EditText mSearchInput;
    private TextView mDigitsView, mMatchView, mCallPill;
    private ImageView mDialFab;
    private final FrameLayout[] mNavPill = new FrameLayout[3];
    private final ImageView[] mNavIcon = new ImageView[3];
    private final TextView[] mNavLbl = new TextView[3];

    private final SimpleDateFormat mTimeFmt = new SimpleDateFormat("MMM d, HH:mm", Locale.US);

    private static final class ContactRow {
        final String name, number; final boolean starred;
        ContactRow(String n, String p, boolean s) { name = n; number = p; starred = s; }
    }

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadTheme(i); applyTheme(); renderList(); }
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
        renderList();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        applyTheme();
        renderList();
    }

    private void handleIntent(Intent i) {
        if (i != null && Intent.ACTION_DIAL.equals(i.getAction())) {
            Uri u = i.getData();
            if (u != null && u.getSchemeSpecificPart() != null) {
                mDigits.setLength(0);
                mDigits.append(u.getSchemeSpecificPart());
                updateDigits();
            }
            setDialpadOpen(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        loadContactsCache();
        applyTheme();
        renderList();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void onBackPressed() {
        if (mDialpadOpen) { setDialpadOpen(false); return; }
        super.onBackPressed();
    }

    private void buildShell() {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(WINDOW);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(0, statusBarPx(), 0, 0);

        // Search pill header
        mSearchWrap = new LinearLayout(this);
        mSearchWrap.setOrientation(LinearLayout.HORIZONTAL);
        mSearchWrap.setGravity(Gravity.CENTER_VERTICAL);
        mSearchWrap.setPadding(10, 0, 10, 0);
        ImageView sic = new ImageView(this);
        sic.setImageResource(R.drawable.ic_search);
        sic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mSearchWrap.addView(sic, new LinearLayout.LayoutParams(14, 14));
        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true); mSearchInput.setBackground(null);
        mSearchInput.setHint("Search contacts & calls"); mSearchInput.setHintTextColor(HINT);
        mSearchInput.setTextColor(INK); mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mSearchInput.setPadding(7, 0, 4, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                mQuery = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                renderList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchWrap.addView(mSearchInput, new LinearLayout.LayoutParams(0, 28, 1f));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        swLp.setMargins(10, 6, 10, 6);
        main.addView(mSearchWrap, swLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        mListWrap = new LinearLayout(this);
        mListWrap.setOrientation(LinearLayout.VERTICAL);
        mListWrap.setPadding(8, 0, 8, 56);
        scroll.addView(mListWrap);
        main.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // M3 Bottom nav bar (Favorites, Recents, Contacts)
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(CARD);
        nav.setPadding(6, 5, 6, 5);
        String[] labels = { "Favorites", "Recents", "Contacts" };
        int[] icons = { R.drawable.ic_star, R.drawable.ic_recents, R.drawable.ic_contacts };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mTab = idx; applyTheme(); renderList(); }
            });
            FrameLayout pill = new FrameLayout(this);
            ImageView iv = new ImageView(this);
            iv.setImageResource(icons[i]);
            pill.addView(iv, new FrameLayout.LayoutParams(14, 14, Gravity.CENTER));
            tab.addView(pill, new LinearLayout.LayoutParams(44, 20));
            TextView tv = new TextView(this);
            tv.setText(labels[i]); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f); tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = 2;
            tab.addView(tv, tl);
            mNavPill[i] = pill; mNavIcon[i] = iv; mNavLbl[i] = tv;
            nav.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        main.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 42));
        outer.addView(main);

        // Floating rounded-square M3 Dialpad FAB
        mDialFab = new ImageView(this);
        mDialFab.setImageResource(R.drawable.ic_dialpad);
        mDialFab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mDialFab.setPadding(10, 10, 10, 10);
        mDialFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDialpadOpen(true); }
        });
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(40, 40, Gravity.BOTTOM | Gravity.RIGHT);
        fabLp.setMargins(0, 0, 12, 50);
        outer.addView(mDialFab, fabLp);

        // True Pixel M3 Dialpad bottom sheet overlay
        mDialpadSheet = buildDialpadSheet();
        mDialpadSheet.setVisibility(View.GONE);
        outer.addView(mDialpadSheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(outer);
    }

    private LinearLayout buildDialpadSheet() {
        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setBackgroundColor(0xB0000000);
        overlay.setClickable(true);

        View dimTop = new View(this);
        dimTop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDialpadOpen(false); }
        });
        overlay.addView(dimTop, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadii(new float[] { 18, 18, 18, 18, 0, 0, 0, 0 });
        sheet.setBackground(bg);
        sheet.setPadding(10, 6, 10, 10);
        sheet.setClickable(true);

        // Match bar
        mMatchRow = new LinearLayout(this);
        mMatchRow.setOrientation(LinearLayout.HORIZONTAL);
        mMatchRow.setGravity(Gravity.CENTER_VERTICAL);
        mMatchView = new TextView(this);
        mMatchView.setTypeface(mBold);
        mMatchView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        mMatchView.setGravity(Gravity.CENTER);
        mMatchRow.addView(mMatchView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 18));
        sheet.addView(mMatchRow);

        // Digits + backspace row
        LinearLayout disp = new LinearLayout(this);
        disp.setOrientation(LinearLayout.HORIZONTAL);
        disp.setGravity(Gravity.CENTER_VERTICAL);
        disp.setPadding(6, 2, 2, 6);
        mDigitsView = new TextView(this);
        mDigitsView.setTypeface(mBold);
        mDigitsView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24f);
        mDigitsView.setTextColor(INK);
        mDigitsView.setGravity(Gravity.CENTER);
        mDigitsView.setSingleLine(true);
        mDigitsView.setEllipsize(TextUtils.TruncateAt.START);
        disp.addView(mDigitsView, new LinearLayout.LayoutParams(0, 32, 1f));

        ImageView bs = new ImageView(this);
        bs.setImageResource(R.drawable.ic_backspace);
        bs.setPadding(6, 6, 6, 6);
        bs.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        bs.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mDigits.length() > 0) { mDigits.deleteCharAt(mDigits.length() - 1); updateDigits(); }
            }
        });
        bs.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { mDigits.setLength(0); updateDigits(); return true; }
        });
        disp.addView(bs, new LinearLayout.LayoutParams(28, 28));
        LinearLayout.LayoutParams dispLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 34);
        dispLp.bottomMargin = 2;
        sheet.addView(disp, dispLp);

        // 4x3 Pixel dialpad keys
        String[][] nums = { { "1", "2", "3" }, { "4", "5", "6" }, { "7", "8", "9" }, { "*", "0", "#" } };
        String[][] subs = { { "", "ABC", "DEF" }, { "GHI", "JKL", "MNO" }, { "PQRS", "TUV", "WXYZ" }, { "", "+", "" } };
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 38);
            rlp.bottomMargin = 4;
            for (int c = 0; c < 3; c++) {
                final String d = nums[r][c];
                LinearLayout k = new LinearLayout(this);
                k.setOrientation(LinearLayout.VERTICAL);
                k.setGravity(Gravity.CENTER);
                k.setBackground(pillSel(PILL, OUTLINE, 19f));
                k.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        mDigits.append(d); updateDigits();
                    }
                });
                if ("0".equals(d)) {
                    k.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) { mDigits.append("+"); updateDigits(); return true; }
                    });
                }
                TextView dt = new TextView(this);
                dt.setText(d); dt.setTypeface(mBold); dt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f);
                dt.setTextColor(INK); dt.setIncludeFontPadding(false); dt.setGravity(Gravity.CENTER);
                k.addView(dt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (subs[r][c].length() > 0) {
                    TextView st = new TextView(this);
                    st.setText(subs[r][c]); st.setTypeface(mNorm); st.setTextSize(TypedValue.COMPLEX_UNIT_PX, 7.2f);
                    st.setTextColor(HINT); st.setIncludeFontPadding(false); st.setGravity(Gravity.CENTER);
                    k.addView(st, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < 2) kl.rightMargin = 5;
                row.addView(k, kl);
            }
            sheet.addView(row, rlp);
        }

        // Bottom row: hide button + signature Pixel green Call pill
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER);
        bot.setPadding(0, 6, 0, 2);

        ImageView hide = new ImageView(this);
        hide.setImageResource(R.drawable.ic_close);
        hide.setPadding(8, 8, 8, 8);
        hide.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        hide.setBackground(oval(PILL));
        hide.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setDialpadOpen(false); }
        });
        bot.addView(hide, new LinearLayout.LayoutParams(34, 34));

        View g1 = new View(this);
        bot.addView(g1, new LinearLayout.LayoutParams(12, 1));

        LinearLayout callBtn = new LinearLayout(this);
        callBtn.setOrientation(LinearLayout.HORIZONTAL);
        callBtn.setGravity(Gravity.CENTER);
        callBtn.setBackground(pillSel(CALL_GREEN, 0xFF2B8F45, 20f));
        callBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { placeCall(mDigits.toString().trim()); }
        });
        ImageView ph = new ImageView(this);
        ph.setImageResource(R.drawable.ic_phone);
        ph.setColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
        callBtn.addView(ph, new LinearLayout.LayoutParams(16, 16));
        mCallPill = new TextView(this);
        mCallPill.setText("  Call"); mCallPill.setTypeface(mBold);
        mCallPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f); mCallPill.setTextColor(0xFFFFFFFF);
        callBtn.addView(mCallPill);
        bot.addView(callBtn, new LinearLayout.LayoutParams(104, 36));
        sheet.addView(bot);

        overlay.addView(sheet);
        return overlay;
    }

    private void setDialpadOpen(boolean open) {
        mDialpadOpen = open;
        mDialpadSheet.setVisibility(open ? View.VISIBLE : View.GONE);
        mDialFab.setVisibility(open ? View.GONE : View.VISIBLE);
    }

    private void updateDigits() {
        String d = mDigits.toString();
        mDigitsView.setText(d);
        if (d.length() == 0) { mMatchView.setText(""); return; }
        String normD = d.replaceAll("[^0-9+]", "");
        for (ContactRow c : mAllContacts) {
            if (c.number.replaceAll("[^0-9+]", "").contains(normD)) {
                mMatchView.setText(c.name + " · " + c.number);
                mMatchView.setTextColor(mAccent);
                return;
            }
        }
        mMatchView.setText("");
    }

    private void placeCall(String num) {
        if (num == null || num.length() == 0) { toast("Enter a number"); return; }
        try {
            Intent call = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num)));
            startActivity(call);
        } catch (Throwable e) {
            try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)))); }
            catch (Throwable ignored) { toast("Call unavailable"); }
        }
    }

    private void renderList() {
        mListWrap.removeAllViews();
        if (mTab == TAB_RECENTS) renderRecents();
        else renderContacts(mTab == TAB_FAV);
    }

    private void renderRecents() {
        Cursor c = null;
        int count = 0;
        try {
            c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                    new String[] { CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE },
                    null, null, CallLog.Calls.DATE + " DESC");
            if (c != null) {
                while (c.moveToNext() && count < 40) {
                    final String num = c.getString(0) != null ? c.getString(0) : "";
                    String name = c.getString(1);
                    String disp = (name != null && name.length() > 0) ? name : num;
                    int type = c.getInt(2);
                    long dt = c.getLong(3);
                    if (mQuery.length() > 0 && !disp.toLowerCase(Locale.US).contains(mQuery) && !num.contains(mQuery)) continue;

                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(8, 7, 8, 7);
                    row.setBackground(pillSel(CARD, PILL, 11f));
                    row.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { placeCall(num); }
                    });

                    FrameLayout av = makeAvatar(disp);
                    row.addView(av, new LinearLayout.LayoutParams(28, 28));

                    LinearLayout tc = new LinearLayout(this);
                    tc.setOrientation(LinearLayout.VERTICAL); tc.setPadding(8, 0, 4, 0);
                    TextView t1 = new TextView(this);
                    t1.setText(disp); t1.setTypeface(mBold); t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
                    t1.setTextColor(type == CallLog.Calls.MISSED_TYPE ? MISSED_RED : INK); t1.setSingleLine(true);
                    tc.addView(t1);
                    String typeLbl = type == CallLog.Calls.INCOMING_TYPE ? "Incoming" : (type == CallLog.Calls.OUTGOING_TYPE ? "Outgoing" : "Missed");
                    TextView t2 = new TextView(this);
                    t2.setText(typeLbl + " · " + mTimeFmt.format(new Date(dt)));
                    t2.setTypeface(mNorm); t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f); t2.setTextColor(INK2);
                    tc.addView(t2);
                    row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    ImageView callIc = new ImageView(this);
                    callIc.setImageResource(R.drawable.ic_phone);
                    callIc.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
                    callIc.setPadding(5, 5, 5, 5);
                    row.addView(callIc, new LinearLayout.LayoutParams(24, 24));

                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = 4;
                    mListWrap.addView(row, lp);
                    count++;
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        if (count == 0) addEmpty("No recent calls\nTap the dialpad to place a call");
    }

    private void renderContacts(boolean favOnly) {
        int count = 0;
        for (final ContactRow cr : mAllContacts) {
            if (favOnly && !cr.starred) continue;
            if (mQuery.length() > 0 && !cr.name.toLowerCase(Locale.US).contains(mQuery) && !cr.number.contains(mQuery)) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(8, 7, 8, 7);
            row.setBackground(pillSel(CARD, PILL, 11f));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { placeCall(cr.number); }
            });
            row.addView(makeAvatar(cr.name), new LinearLayout.LayoutParams(28, 28));
            LinearLayout tc = new LinearLayout(this);
            tc.setOrientation(LinearLayout.VERTICAL); tc.setPadding(8, 0, 4, 0);
            TextView t1 = new TextView(this);
            t1.setText(cr.name); t1.setTypeface(mBold); t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f); t1.setTextColor(INK);
            tc.addView(t1);
            TextView t2 = new TextView(this);
            t2.setText(cr.number); t2.setTypeface(mNorm); t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f); t2.setTextColor(INK2);
            tc.addView(t2);
            row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageView ph = new ImageView(this);
            ph.setImageResource(R.drawable.ic_phone); ph.setColorFilter(CALL_GREEN, PorterDuff.Mode.SRC_IN); ph.setPadding(5, 5, 5, 5);
            row.addView(ph, new LinearLayout.LayoutParams(24, 24));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4;
            mListWrap.addView(row, lp);
            count++;
        }
        if (count == 0) addEmpty(favOnly ? "No favorite contacts yet" : "No contacts saved");
    }

    private void loadContactsCache() {
        mAllContacts.clear();
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[] { ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.STARRED },
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String n = c.getString(0);
                    String p = c.getString(1);
                    if (n != null && p != null) mAllContacts.add(new ContactRow(n, p, c.getInt(2) != 0));
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
    }

    private FrameLayout makeAvatar(String name) {
        int col = AVATAR_PAL[Math.abs(name.hashCode()) % AVATAR_PAL.length];
        FrameLayout f = new FrameLayout(this);
        f.setBackground(oval(mix(CARD, col, 0.30f)));
        TextView tv = new TextView(this);
        String ch = name.trim().length() > 0 ? name.trim().substring(0, 1).toUpperCase(Locale.US) : "#";
        tv.setText(ch); tv.setTypeface(mBold); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f); tv.setTextColor(col);
        f.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return f;
    }

    private void addEmpty(String msg) {
        TextView tv = new TextView(this);
        tv.setText(msg); tv.setTypeface(mNorm); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        tv.setTextColor(HINT); tv.setGravity(Gravity.CENTER); tv.setPadding(16, 48, 16, 48);
        mListWrap.addView(tv);
    }

    private void applyTheme() {
        mSearchWrap.setBackground(roundRect(CARD, 15f, OUTLINE, 1));
        mDialFab.setBackground(roundRect(mAccent, 13f, 0, 0));
        mDialFab.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        int activePill = mix(CARD, mAccent, 0.28f);
        for (int i = 0; i < 3; i++) {
            boolean sel = (i == mTab);
            mNavPill[i].setBackground(sel ? roundRect(activePill, 10f, 0, 0) : null);
            mNavIcon[i].setColorFilter(sel ? mAccent : INK2, PorterDuff.Mode.SRC_IN);
            mNavLbl[i].setTextColor(sel ? mAccent : INK2);
            mNavLbl[i].setTypeface(sel ? mBold : mNorm);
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
    }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private static StateListDrawable pillSel(int n, int p, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, roundRect(p, r, 0, 0));
        s.addState(new int[] {}, roundRect(n, r, 0, 0));
        return s;
    }
    private static GradientDrawable oval(int col) { GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(col); return g; }
    private static GradientDrawable roundRect(int fill, float r, int stroke, int sw) {
        GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(r);
        if (sw > 0) g.setStroke(sw, stroke);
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
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
