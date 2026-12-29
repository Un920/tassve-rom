package com.tassve.contacts;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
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
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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
 *  - Pill Search bar + alphabetical grouped list with tonal monogram avatars
 *  - Clean M3 Detail View (large avatar, circular Call / Text / Edit pills, Info card)
 *  - Full Add / Edit / Delete writing directly to ContactsContract!
 */
public final class ContactsActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int[] PAL = { 0xFF8AB4F8, 0xFF7DD9B2, 0xFFFFB4AB, 0xFFF5C36B, 0xFFF2B8D4, 0xFFC6A0F6 };

    private int mAccent = 0xFFD0BCFF, mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mReg = false;
    private String mQuery = "";
    private Contact mDetail = null;
    private final List<Contact> mAll = new ArrayList<Contact>();

    private Typeface mBold, mNorm;
    private LinearLayout mContent, mSearchWrap, mHeaderBar;
    private ImageView mBackBtn, mAddFab;
    private TextView mHeaderTitle;
    private EditText mSearchInput;

    private static final class Contact {
        long id; String name, phone, email;
        Contact(long id, String n, String p, String e) { this.id = id; name = n; phone = p; email = e; }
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
        reloadContacts();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        reloadContacts();
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void onBackPressed() {
        if (mDetail != null) { mDetail = null; renderWithTransition(-1); return; }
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
        mHeaderTitle.setTypeface(mBold); mHeaderTitle.setTextColor(INK);
        mHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        mHeaderBar.addView(mHeaderTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        main.addView(mHeaderBar);

        mSearchWrap = new LinearLayout(this);
        mSearchWrap.setOrientation(LinearLayout.HORIZONTAL);
        mSearchWrap.setGravity(Gravity.CENTER_VERTICAL);
        mSearchWrap.setPadding(10, 0, 10, 0);
        ImageView sic = new ImageView(this);
        sic.setImageResource(R.drawable.ic_search); sic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mSearchWrap.addView(sic, new LinearLayout.LayoutParams(14, 14));
        mSearchInput = new EditText(this);
        mSearchInput.setSingleLine(true); mSearchInput.setBackground(null);
        mSearchInput.setHint("Search contacts"); mSearchInput.setHintTextColor(HINT);
        mSearchInput.setTextColor(INK); mSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        mSearchInput.setPadding(7, 0, 4, 0);
        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                mQuery = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                if (mDetail == null) renderList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        mSearchWrap.addView(mSearchInput, new LinearLayout.LayoutParams(0, 28, 1f));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 30);
        swLp.setMargins(10, 2, 10, 6);
        main.addView(mSearchWrap, swLp);

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        mContent = new LinearLayout(this);
        mContent.setOrientation(LinearLayout.VERTICAL);
        mContent.setPadding(10, 0, 10, 56);
        sc.addView(mContent);
        main.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        outer.addView(main);

        mAddFab = new ImageView(this);
        mAddFab.setImageResource(R.drawable.ic_add);
        mAddFab.setPadding(10, 10, 10, 10);
        attachPressScale(mAddFab, 0.90f);
        mAddFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showEditDialog(null); }
        });
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(40, 40, Gravity.BOTTOM | Gravity.RIGHT);
        fl.setMargins(0, 0, 12, 14);
        outer.addView(mAddFab, fl);

        setContentView(outer);
    }

    private void render() {
        mSearchWrap.setBackground(roundRect(CARD, 15f, OUTLINE, 1));
        mBackBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mAddFab.setBackground(roundRect(mAccent, 13f, 0, 0));
        mAddFab.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);

        if (mDetail == null) {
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
            renderDetail(mDetail);
        }
    }

    private void renderList() {
        mContent.removeAllViews();
        String lastLetter = "";
        int shown = 0;
        for (final Contact c : mAll) {
            if (mQuery.length() > 0 && !c.name.toLowerCase(Locale.US).contains(mQuery)
                    && !c.phone.toLowerCase(Locale.US).contains(mQuery)) continue;
            String letter = c.name.length() > 0 ? c.name.substring(0, 1).toUpperCase(Locale.US) : "#";
            if (!Character.isLetter(letter.charAt(0))) letter = "#";
            if (!letter.equals(lastLetter)) {
                lastLetter = letter;
                TextView hdr = new TextView(this);
                hdr.setText(letter); hdr.setTypeface(mBold); hdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
                hdr.setTextColor(mAccent); hdr.setPadding(6, 6, 0, 3);
                mContent.addView(hdr);
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(8, 7, 10, 7);
            row.setBackground(pillSel(CARD, PILL, 11f));
            attachPressScale(row, 0.97f);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mDetail = c; renderWithTransition(1); }
            });
            row.addView(makeAvatar(c.name, 28, 12f), new LinearLayout.LayoutParams(28, 28));
            TextView tv = new TextView(this);
            tv.setText(c.name); tv.setTypeface(mBold); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
            tv.setTextColor(INK); tv.setPadding(9, 0, 0, 0);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4;
            mContent.addView(row, lp);
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("No contacts yet\nTap + to add someone");
            empty.setTypeface(mNorm); empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
            empty.setTextColor(HINT); empty.setGravity(Gravity.CENTER); empty.setPadding(16, 48, 16, 48);
            mContent.addView(empty);
        }
    }

    private void renderDetail(final Contact c) {
        mContent.removeAllViews();
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(8, 6, 8, 12);
        top.addView(makeAvatar(c.name, 64, 26f), new LinearLayout.LayoutParams(64, 64));

        TextView name = new TextView(this);
        name.setText(c.name); name.setTypeface(mBold); name.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f);
        name.setTextColor(INK); name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = 8;
        top.addView(name, nl);
        mContent.addView(top);

        // Action pills: Call | Text | Edit
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al.bottomMargin = 12;
        acts.addView(makeActionPill(R.drawable.ic_phone, "Call", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(c.phone)))); }
                catch (Throwable e) { toast("Call unavailable"); }
            }
        }));
        acts.addView(makeActionPill(R.drawable.ic_message, "Text", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(c.phone)))); }
                catch (Throwable e) { toast("Messages unavailable"); }
            }
        }));
        acts.addView(makeActionPill(R.drawable.ic_edit, "Edit", new View.OnClickListener() {
            @Override public void onClick(View v) { showEditDialog(c); }
        }));
        mContent.addView(acts, al);

        // Rounded Contact Info card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(CARD, 12f, 0, 0));
        card.setPadding(12, 10, 12, 10);
        TextView hdr = new TextView(this);
        hdr.setText("Contact info"); hdr.setTypeface(mBold); hdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        hdr.setTextColor(mAccent); hdr.setPadding(0, 0, 0, 6);
        card.addView(hdr);
        if (c.phone.length() > 0) addInfoPair(card, "Phone", c.phone);
        if (c.email.length() > 0) addInfoPair(card, "Email", c.email);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.bottomMargin = 10;
        mContent.addView(card, cl);

        TextView del = new TextView(this);
        del.setText("Delete contact"); del.setTypeface(mBold); del.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        del.setTextColor(0xFFF28B82); del.setGravity(Gravity.CENTER);
        del.setBackground(pillSel(CARD, PILL, 14f));
        del.setPadding(10, 8, 10, 8);
        attachPressScale(del, 0.94f);
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmDelete(c); }
        });
        mContent.addView(del);
    }

    private LinearLayout makeActionPill(int iconRes, String label, View.OnClickListener click) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER);
        attachPressScale(col, 0.90f);
        col.setOnClickListener(click);
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes); iv.setPadding(9, 9, 9, 9);
        iv.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        iv.setBackground(ovalSel(mAccent, mix(mAccent, 0xFFFFFFFF, 0.22f)));
        col.addView(iv, new LinearLayout.LayoutParams(34, 34));
        TextView tv = new TextView(this);
        tv.setText(label); tv.setTypeface(mNorm); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f); tv.setTextColor(INK2);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = 3;
        col.addView(tv, tl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        col.setLayoutParams(lp);
        return col;
    }

    private void addInfoPair(LinearLayout p, String k, String v) {
        TextView t1 = new TextView(this);
        t1.setText(v); t1.setTypeface(mBold); t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f); t1.setTextColor(INK);
        p.addView(t1);
        TextView t2 = new TextView(this);
        t2.setText(k); t2.setTypeface(mNorm); t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f); t2.setTextColor(INK2);
        t2.setPadding(0, 0, 0, 6);
        p.addView(t2);
    }

    private void showEditDialog(final Contact editing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(12, 8, 12, 4);
        final EditText nEt = new EditText(this); nEt.setHint("Full name"); nEt.setSingleLine(true); nEt.setTextColor(INK);
        final EditText pEt = new EditText(this); pEt.setHint("Phone number"); pEt.setSingleLine(true); pEt.setTextColor(INK);
        final EditText eEt = new EditText(this); eEt.setHint("Email (optional)"); eEt.setSingleLine(true); eEt.setTextColor(INK);
        if (editing != null) { nEt.setText(editing.name); pEt.setText(editing.phone); eEt.setText(editing.email); }
        box.addView(nEt); box.addView(pEt); box.addView(eEt);

        new AlertDialog.Builder(this)
                .setTitle(editing == null ? "New contact" : "Edit contact")
                .setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String n = nEt.getText().toString().trim();
                        String p = pEt.getText().toString().trim();
                        String e = eEt.getText().toString().trim();
                        if (n.length() == 0 && p.length() == 0) return;
                        if (editing != null) deleteContactRaw(editing.id);
                        insertContact(n.length() > 0 ? n : p, p, e);
                        reloadContacts();
                        mDetail = null;
                        render();
                        toast(editing == null ? "Contact saved" : "Contact updated");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void confirmDelete(final Contact c) {
        new AlertDialog.Builder(this)
                .setTitle("Delete contact?")
                .setMessage("Delete " + c.name + "?")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        deleteContactRaw(c.id);
                        reloadContacts();
                        mDetail = null;
                        render();
                        toast("Deleted");
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void insertContact(String name, String phone, String email) {
        ArrayList<ContentProviderOperation> ops = new ArrayList<ContentProviderOperation>();
        ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
        ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name).build());
        if (phone.length() > 0) {
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build());
        }
        if (email.length() > 0) {
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email).build());
        }
        try { getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops); }
        catch (Throwable ex) { toast("Save failed"); }
    }

    private void deleteContactRaw(long contactId) {
        try {
            getContentResolver().delete(ContactsContract.RawContacts.CONTENT_URI,
                    ContactsContract.RawContacts.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) });
        } catch (Throwable ignored) {}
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
                    String phone = firstValue(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            ContactsContract.CommonDataKinds.Phone.NUMBER, id);
                    String email = firstValue(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                            ContactsContract.CommonDataKinds.Email.ADDRESS, id);
                    mAll.add(new Contact(id, name, phone, email));
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        Collections.sort(mAll, new Comparator<Contact>() {
            @Override public int compare(Contact a, Contact b) { return a.name.compareToIgnoreCase(b.name); }
        });
    }

    private String firstValue(Uri uri, String col, long contactId) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[] { col },
                    ContactsContract.Data.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) }, null);
            if (c != null && c.moveToFirst()) return c.getString(0) != null ? c.getString(0) : "";
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return "";
    }

    private FrameLayout makeAvatar(String name, int sz, float txtPx) {
        int col = PAL[Math.abs(name.hashCode()) % PAL.length];
        FrameLayout f = new FrameLayout(this);
        f.setBackground(oval(mix(CARD, col, 0.30f)));
        TextView tv = new TextView(this);
        tv.setText(name.trim().length() > 0 ? name.trim().substring(0, 1).toUpperCase(Locale.US) : "#");
        tv.setTypeface(mBold); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, txtPx); tv.setTextColor(col);
        f.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return f;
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

    private static StateListDrawable ovalSel(int n, int p) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, oval(p));
        s.addState(new int[] {}, oval(n));
        return s;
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
