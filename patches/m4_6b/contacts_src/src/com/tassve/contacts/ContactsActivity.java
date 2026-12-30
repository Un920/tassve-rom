package com.tassve.contacts;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentUris;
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
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Event;
import android.provider.ContactsContract.CommonDataKinds.Nickname;
import android.provider.ContactsContract.CommonDataKinds.Note;
import android.provider.ContactsContract.CommonDataKinds.Organization;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.Photo;
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal;
import android.provider.ContactsContract.Data;
import android.provider.Settings;
import android.text.Editable;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pixel M3 Contacts / People (com.tassve.contacts):
 *  - Pill Search bar + alphabetical grouped list with photo / monogram avatars
 *  - Full M3 Detail View (photo, company/title, all phones & emails w/ labels, address, event, notes)
 *  - All Create / Edit actions route exclusively to unified full-screen ContactEditorActivity
 */
public final class ContactsActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int DIALOG_BG = 0xFF211F26;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int DANGER = 0xFFF28B82;
    private static final int[] PAL = { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B, 0xFFF2B8D4, 0xFFC6A0F6 };

    private int mAccent = 0xFFD0BCFF, mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mReg = false;
    private String mQuery = "";
    private long mDetailId = -1L;
    private final List<ContactSummary> mAll = new ArrayList<ContactSummary>();

    private Typeface mBold, mNorm;
    private LinearLayout mContent, mSearchWrap, mHeaderBar;
    private ImageView mBackBtn, mAddFab;
    private TextView mHeaderTitle;
    private EditText mSearchInput;
    private ScrollView mScroll;

    private static final class ContactSummary {
        final long id;
        final String name, firstPhone;
        final Bitmap photo;
        ContactSummary(long id, String n, String p, Bitmap bmp) {
            this.id = id; name = n; firstPhone = p; photo = bmp;
        }
    }

    private static final class LabeledValue {
        final String value, label;
        LabeledValue(String v, String l) { value = v; label = l; }
    }

    private static final class ContactDetail {
        long id;
        String name = "", nickname = "", company = "", title = "";
        String address = "", eventDate = "", eventLabel = "Birthday", notes = "";
        Bitmap photo = null;
        final List<LabeledValue> phones = new ArrayList<LabeledValue>();
        final List<LabeledValue> emails = new ArrayList<LabeledValue>();
    }

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadTheme(i); render(); }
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
        render();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        reloadContacts();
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
        if (mDetailId > 0L && findSummary(mDetailId) == null) {
            mDetailId = -1L;
        }
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void onBackPressed() {
        if (mDetailId > 0L) { mDetailId = -1L; renderWithTransition(-1); return; }
        super.onBackPressed();
    }

    private void buildShell() {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(WINDOW);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(0, statusBarPx(), 0, 0);

        mHeaderBar = new LinearLayout(this);
        mHeaderBar.setOrientation(LinearLayout.HORIZONTAL);
        mHeaderBar.setGravity(Gravity.CENTER_VERTICAL);
        mHeaderBar.setPadding(10, 6, 10, 4);
        mBackBtn = new ImageView(this);
        mBackBtn.setImageResource(R.drawable.ic_back);
        mBackBtn.setPadding(3, 3, 3, 3);
        mBackBtn.setBackground(ovalSel(0x00000000, PILL));
        attachPressScale(mBackBtn, 0.88f);
        mBackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        mHeaderBar.addView(mBackBtn, new LinearLayout.LayoutParams(24, 24));
        mHeaderTitle = new TextView(this);
        mHeaderTitle.setTypeface(mBold);
        mHeaderTitle.setTextColor(INK);
        mHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        mHeaderBar.addView(mHeaderTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        main.addView(mHeaderBar);

        mSearchWrap = new LinearLayout(this);
        mSearchWrap.setOrientation(LinearLayout.HORIZONTAL);
        mSearchWrap.setGravity(Gravity.CENTER_VERTICAL);
        mSearchWrap.setPadding(10, 0, 10, 0);
        ImageView sic = new ImageView(this);
        sic.setImageResource(R.drawable.ic_search);
        sic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mSearchWrap.addView(sic, new LinearLayout.LayoutParams(14, 14));
        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true);
        mSearchInput.setBackground(null);
        mSearchInput.setHint("Search contacts");
        mSearchInput.setHintTextColor(HINT);
        mSearchInput.setTextColor(INK);
        mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mSearchInput.setPadding(7, 0, 4, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                mQuery = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                if (mDetailId <= 0L) renderList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchWrap.addView(mSearchInput, new LinearLayout.LayoutParams(0, 28, 1f));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        swLp.setMargins(10, 2, 10, 6);
        main.addView(mSearchWrap, swLp);

        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mContent = new LinearLayout(this);
        mContent.setOrientation(LinearLayout.VERTICAL);
        mContent.setPadding(10, 0, 10, 56);
        mScroll.addView(mContent);
        main.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        outer.addView(main);

        mAddFab = new ImageView(this);
        mAddFab.setImageResource(R.drawable.ic_add);
        mAddFab.setPadding(10, 10, 10, 10);
        attachPressScale(mAddFab, 0.90f);
        mAddFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchEditor(-1L); }
        });
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(40, 40, Gravity.BOTTOM | Gravity.RIGHT);
        fl.setMargins(0, 0, 12, 14);
        outer.addView(mAddFab, fl);

        setContentView(outer);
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
        overridePendingTransition(android.R.anim.fade_in, 0);
    }

    private void render() {
        M3RoundedBg sb = new M3RoundedBg(CARD, 15f);
        sb.setStroke(OUTLINE, 1f);
        mSearchWrap.setBackground(sb);
        mBackBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mAddFab.setBackground(new M3RoundedBg(mAccent, 13f));
        mAddFab.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);

        if (mDetailId <= 0L) {
            mBackBtn.setVisibility(View.GONE);
            mHeaderTitle.setText("Contacts");
            mHeaderTitle.setPadding(4, 0, 0, 0);
            mSearchWrap.setVisibility(View.VISIBLE);
            mAddFab.setVisibility(View.VISIBLE);
            renderList();
        } else {
            mBackBtn.setVisibility(View.VISIBLE);
            mHeaderTitle.setText("");
            mSearchWrap.setVisibility(View.GONE);
            mAddFab.setVisibility(View.GONE);
            renderDetail(loadDetail(mDetailId));
        }
    }

    private void renderList() {
        mContent.removeAllViews();
        String lastLetter = "";
        int shown = 0;
        for (final ContactSummary c : mAll) {
            if (mQuery.length() > 0 && !c.name.toLowerCase(Locale.US).contains(mQuery)
                    && !c.firstPhone.toLowerCase(Locale.US).contains(mQuery)) continue;
            String letter = c.name.length() > 0 ? c.name.substring(0, 1).toUpperCase(Locale.US) : "#";
            if (!Character.isLetter(letter.charAt(0))) letter = "#";
            if (!letter.equals(lastLetter)) {
                lastLetter = letter;
                TextView hdr = new TextView(this);
                hdr.setText(letter);
                hdr.setTypeface(mBold);
                hdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
                hdr.setTextColor(mAccent);
                hdr.setPadding(6, 6, 0, 3);
                mContent.addView(hdr);
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(8, 7, 10, 7);
            row.setBackground(pillSel(CARD, PILL, 11f));
            attachPressScale(row, 0.97f);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mDetailId = c.id; renderWithTransition(1); }
            });
            row.addView(makeAvatar(c.name, c.photo, 28, 12f), new LinearLayout.LayoutParams(28, 28));
            TextView tv = new TextView(this);
            tv.setText(c.name);
            tv.setTypeface(mBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
            tv.setTextColor(INK);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(9, 0, 0, 0);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4;
            mContent.addView(row, lp);
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("No contacts yet\nTap + to add someone");
            empty.setTypeface(mNorm);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
            empty.setTextColor(HINT);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(16, 48, 16, 48);
            mContent.addView(empty);
        }
    }

    private void renderDetail(final ContactDetail d) {
        mContent.removeAllViews();
        final String primaryPhone = !d.phones.isEmpty() ? d.phones.get(0).value : "";

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(8, 4, 8, 10);
        top.addView(makeAvatar(d.name, d.photo, 62, 24f), new LinearLayout.LayoutParams(62, 62));

        TextView name = new TextView(this);
        name.setText(d.name.length() > 0 ? d.name : "Unnamed contact");
        name.setTypeface(mBold);
        name.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f);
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
            st.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
            st.setTextColor(INK2);
            st.setGravity(Gravity.CENTER);
            st.setPadding(0, 2, 0, 0);
            top.addView(st);
        }
        mContent.addView(top);

        // Action pills: Call | Text | Edit
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al.bottomMargin = 10;
        acts.addView(makeActionPill(R.drawable.ic_phone, "Call", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (primaryPhone.length() == 0) { toast("No phone number"); return; }
                try { startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(primaryPhone)))); }
                catch (Throwable e) { toast("Call unavailable"); }
            }
        }));
        acts.addView(makeActionPill(R.drawable.ic_message, "Text", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (primaryPhone.length() == 0) { toast("No phone number"); return; }
                try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(primaryPhone)))); }
                catch (Throwable e) { toast("Messages unavailable"); }
            }
        }));
        acts.addView(makeActionPill(R.drawable.ic_edit, "Edit", new View.OnClickListener() {
            @Override public void onClick(View v) { launchEditor(d.id); }
        }));
        mContent.addView(acts, al);

        // Contact info card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(new M3RoundedBg(CARD, 12f));
        card.setPadding(11, 9, 11, 6);
        TextView hdr = new TextView(this);
        hdr.setText("Contact info");
        hdr.setTypeface(mBold);
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
        hdr.setTextColor(mAccent);
        hdr.setPadding(0, 0, 0, 5);
        card.addView(hdr);

        for (final LabeledValue lv : d.phones) {
            addInfoRow(card, R.drawable.ic_phone, lv.value, lv.label, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(lv.value)))); }
                    catch (Throwable ignored) { toast("Call unavailable"); }
                }
            });
        }
        for (final LabeledValue lv : d.emails) {
            addInfoRow(card, R.drawable.ic_mail, lv.value, lv.label, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(lv.value)))); }
                    catch (Throwable ignored) { toast("No email app"); }
                }
            });
        }
        if (d.company.length() > 0 || d.title.length() > 0) {
            String orgVal = d.company.length() > 0 ? d.company : d.title;
            String orgLbl = (d.company.length() > 0 && d.title.length() > 0) ? d.title : "Company";
            addInfoRow(card, R.drawable.ic_business, orgVal, orgLbl, null);
        }
        if (d.address.length() > 0) addInfoRow(card, R.drawable.ic_location, d.address, "Address", null);
        if (d.eventDate.length() > 0) addInfoRow(card, R.drawable.ic_event, d.eventDate, d.eventLabel, null);
        if (d.notes.length() > 0) addInfoRow(card, R.drawable.ic_notes, d.notes, "Notes", null);

        if (d.phones.isEmpty() && d.emails.isEmpty() && d.company.length() == 0 && d.title.length() == 0
                && d.address.length() == 0 && d.eventDate.length() == 0 && d.notes.length() == 0) {
            TextView none = new TextView(this);
            none.setText("No details added yet");
            none.setTextColor(HINT);
            none.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
            none.setPadding(0, 2, 0, 6);
            card.addView(none);
        }

        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.bottomMargin = 10;
        mContent.addView(card, cl);

        TextView del = new TextView(this);
        del.setText("Delete contact");
        del.setTypeface(mBold);
        del.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        del.setTextColor(DANGER);
        del.setGravity(Gravity.CENTER);
        del.setBackground(pillSel(CARD, PILL, 14f));
        del.setPadding(10, 8, 10, 8);
        attachPressScale(del, 0.94f);
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmDelete(d); }
        });
        mContent.addView(del);
    }

    private String buildSubtitle(ContactDetail d) {
        if (d.title.length() > 0 && d.company.length() > 0) return d.title + " \u00b7 " + d.company;
        if (d.company.length() > 0) return d.company;
        if (d.title.length() > 0) return d.title;
        if (d.nickname.length() > 0) return "\"" + d.nickname + "\"";
        return "";
    }

    private LinearLayout makeActionPill(int iconRes, String label, View.OnClickListener click) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        attachPressScale(col, 0.90f);
        col.setOnClickListener(click);
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setPadding(9, 9, 9, 9);
        iv.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        iv.setBackground(ovalSel(mAccent, mix(mAccent, 0xFFFFFFFF, 0.22f)));
        col.addView(iv, new LinearLayout.LayoutParams(34, 34));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        tv.setTextColor(INK2);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = 3;
        col.addView(tv, tl);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return col;
    }

    private void addInfoRow(LinearLayout p, int iconRes, String val, String lbl, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, 3, 0, 6);
        if (click != null) {
            row.setBackground(pillSel(0x00000000, PILL, 8f));
            row.setOnClickListener(click);
        }
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(13, 13);
        ilp.topMargin = 2;
        ilp.rightMargin = 8;
        row.addView(ic, ilp);

        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(val);
        t1.setTypeface(mBold);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        t1.setTextColor(INK);
        tc.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(lbl);
        t2.setTypeface(mNorm);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        t2.setTextColor(INK2);
        tc.addView(t2);
        row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        p.addView(row);
    }

    private void confirmDelete(final ContactDetail d) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(new M3RoundedBg(DIALOG_BG, 16f));
        box.setPadding(14, 13, 14, 10);

        TextView t = new TextView(this);
        t.setText("Delete contact?");
        t.setTypeface(mBold);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.2f);
        t.setTextColor(INK);
        box.addView(t);

        TextView m = new TextView(this);
        m.setText("Delete " + d.name + "?");
        m.setTypeface(mNorm);
        m.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        m.setTextColor(INK2);
        m.setPadding(0, 4, 0, 12);
        box.addView(m);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT);
        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTypeface(mBold);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        cancel.setTextColor(mAccent);
        cancel.setPadding(10, 6, 10, 6);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { dlg.dismiss(); } });
        btns.addView(cancel);

        TextView ok = new TextView(this);
        ok.setText("Delete");
        ok.setTypeface(mBold);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        ok.setTextColor(0xFF1A0909);
        ok.setBackground(new M3RoundedBg(DANGER, 12f));
        ok.setPadding(12, 6, 12, 6);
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
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.leftMargin = 6;
        btns.addView(ok, olp);
        box.addView(btns);
        dlg.setContentView(box, new ViewGroup.LayoutParams(196, ViewGroup.LayoutParams.WRAP_CONTENT));
        dlg.show();
    }

    private void deleteContactRaw(long contactId) {
        try {
            getContentResolver().delete(ContactsContract.RawContacts.CONTENT_URI,
                    ContactsContract.RawContacts.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) });
        } catch (Throwable ignored) {}
    }

    private ContactSummary findSummary(long id) {
        for (ContactSummary s : mAll) if (s.id == id) return s;
        return null;
    }

    private void reloadContacts() {
        mAll.clear();
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                    new String[] { ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME },
                    null, null, ContactsContract.Contacts.DISPLAY_NAME + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String name = c.getString(1);
                    if (name == null || name.trim().length() == 0) continue;
                    String phone = firstValue(Phone.CONTENT_URI, Phone.NUMBER, id);
                    Bitmap photo = loadPhotoBitmap(id);
                    mAll.add(new ContactSummary(id, name, phone, photo));
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        Collections.sort(mAll, new Comparator<ContactSummary>() {
            @Override public int compare(ContactSummary a, ContactSummary b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
    }

    private ContactDetail loadDetail(long contactId) {
        ContactDetail d = new ContactDetail();
        d.id = contactId;
        ContactSummary sum = findSummary(contactId);
        if (sum != null) { d.name = sum.name; d.photo = sum.photo; }
        Cursor c = null;
        try {
            c = getContentResolver().query(Data.CONTENT_URI,
                    new String[] { Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA4 },
                    Data.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) }, Data._ID + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String mime = c.getString(0);
                    String d1 = c.getString(1) != null ? c.getString(1).trim() : "";
                    if (Phone.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
                        d.phones.add(new LabeledValue(d1, ContactEditorActivity.phoneLabel(c.getInt(2))));
                    } else if (Email.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
                        d.emails.add(new LabeledValue(d1, ContactEditorActivity.emailLabel(c.getInt(2))));
                    } else if (Organization.CONTENT_ITEM_TYPE.equals(mime)) {
                        d.company = d1;
                        d.title = c.getString(3) != null ? c.getString(3).trim() : "";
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

    private Bitmap loadPhotoBitmap(long contactId) {
        Cursor c = null;
        try {
            c = getContentResolver().query(Data.CONTENT_URI,
                    new String[] { Data.DATA15 },
                    Data.CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?",
                    new String[] { String.valueOf(contactId), Photo.CONTENT_ITEM_TYPE }, null);
            if (c != null && c.moveToFirst()) {
                byte[] b = c.getBlob(0);
                if (b != null && b.length > 0) return BitmapFactory.decodeByteArray(b, 0, b.length);
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return null;
    }

    private String firstValue(Uri uri, String col, long contactId) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[] { col },
                    Data.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) }, null);
            if (c != null && c.moveToFirst()) return c.getString(0) != null ? c.getString(0) : "";
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return "";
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
        if (dur <= 0L) { render(); return; }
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
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
