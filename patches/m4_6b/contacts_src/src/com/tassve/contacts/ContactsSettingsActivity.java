package com.tassve.contacts;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * Native Material 3 Expressive Contacts Settings (zero Holo, 240x320 LDPI).
 * Mirrors preference_display_options.xml from Google Contacts v4.85 plus
 * Import/Export (.vcf), Blocked numbers, and About Contacts.
 */
public final class ContactsSettingsActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final String ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT";
    private static final String ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT";
    private static final int REQ_IMPORT_VCF = 301;
    private static final int REQ_EXPORT_VCF = 302;

    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int DIALOG_BG = 0xFF211F26;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int DANGER = 0xFFF28B82;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mReg = false;

    private Typeface mBold, mNorm;
    private LinearLayout mList;
    private ImageView mBackBtn;

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadTheme(i);
            rebuild();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        loadTheme(null);
        buildShell();
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        rebuild();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void finish() {
        super.finish();
        if (mAnimScale > 0f) overridePendingTransition(0, android.R.anim.slide_out_right);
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
                rebuild();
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

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(0, statusBarPx(), 0, 0);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(6, 4, 10, 4);

        mBackBtn = new ImageView(this);
        mBackBtn.setImageResource(R.drawable.ic_back);
        mBackBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mBackBtn.setPadding(6, 6, 6, 6);
        mBackBtn.setBackground(pillSel(0x00000000, PILL, 13f, 13f));
        mBackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        top.addView(mBackBtn, new LinearLayout.LayoutParams(26, 26));

        TextView title = new TextView(this);
        title.setText("Contacts settings");
        title.setTypeface(mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14.5f);
        title.setTextColor(INK);
        title.setPadding(5, 0, 0, 0);
        top.addView(title);
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 34));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mList = new LinearLayout(this);
        mList.setOrientation(LinearLayout.VERTICAL);
        mList.setPadding(8, 2, 8, 16);
        sv.addView(mList);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void rebuild() {
        mList.removeAllViews();
        mBackBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);

        // 1. Profile — My info
        mList.addView(makeHeader("Profile"));
        String myName = ContactsPrefs.myInfoName(this);
        String myPhone = ContactsPrefs.myInfoPhone(this);
        String mySub = myName.length() > 0
                ? (myPhone.length() > 0 ? myName + " \u00b7 " + myPhone : myName)
                : "Set up your profile";
        addRow(R.drawable.ic_person, "My info", mySub, true, true, new Runnable() {
            @Override public void run() { showMyInfoDialog(); }
        });

        // 2. Display
        mList.addView(makeHeader("Display"));
        final int sortBy = ContactsPrefs.sortBy(this);
        addRow(R.drawable.ic_sort, "Sort by", ContactsPrefs.sortByLabel(sortBy), true, false, new Runnable() {
            @Override public void run() {
                showRadioDialog("Sort by", new String[] { "First name", "Last name" }, sortBy, new ChoiceCallback() {
                    @Override public void onPick(int idx) {
                        ContactsPrefs.setSortBy(ContactsSettingsActivity.this, idx);
                        rebuild();
                    }
                });
            }
        });
        final int fmt = ContactsPrefs.nameFormat(this);
        addRow(R.drawable.ic_person, "Name format", ContactsPrefs.nameFormatLabel(fmt), false, true, new Runnable() {
            @Override public void run() {
                showRadioDialog("Name format", new String[] { "First name first", "Last name first" }, fmt, new ChoiceCallback() {
                    @Override public void onPick(int idx) {
                        ContactsPrefs.setNameFormat(ContactsSettingsActivity.this, idx);
                        rebuild();
                    }
                });
            }
        });

        // 3. Edit contacts
        mList.addView(makeHeader("Edit contacts"));
        final int phon = ContactsPrefs.phoneticMode(this);
        addRow(R.drawable.ic_edit, "Phonetic name", ContactsPrefs.phoneticModeLabel(phon), true, false, new Runnable() {
            @Override public void run() {
                showRadioDialog("Phonetic name", new String[] { "Hide if empty", "Always show" }, phon, new ChoiceCallback() {
                    @Override public void onPick(int idx) {
                        ContactsPrefs.setPhoneticMode(ContactsSettingsActivity.this, idx);
                        rebuild();
                    }
                });
            }
        });
        final int store = ContactsPrefs.defaultStorage(this);
        boolean simOk = ContactsPrefs.isSimAvailable(this);
        String storeSub = ContactsPrefs.defaultStorageLabel(store) + (simOk ? "" : " (SIM unavailable)");
        addRow(R.drawable.ic_business, "Default storage", storeSub, false, true, new Runnable() {
            @Override public void run() { showStorageDialog(); }
        });

        // 4. Manage contacts
        mList.addView(makeHeader("Manage contacts"));
        addRow(R.drawable.ic_import, "Import (.vcf)", "Open vCard file with TassVE Files", true, false, new Runnable() {
            @Override public void run() { launchImportVcf(); }
        });
        addRow(R.drawable.ic_export, "Export (.vcf)", "Save vCard 3.0 via TassVE Files", false, false, new Runnable() {
            @Override public void run() { launchExportVcf(); }
        });
        int blkCount = ContactsPrefs.blockedNumbers(this).size();
        addRow(R.drawable.ic_block, "Blocked numbers",
                blkCount == 0 ? "No numbers blocked" : (blkCount + (blkCount == 1 ? " number blocked" : " numbers blocked")),
                false, true, new Runnable() {
                    @Override public void run() { showBlockedDialog(); }
                });

        // 5. About
        mList.addView(makeHeader("About"));
        final int total = countContacts();
        addRow(R.drawable.ic_info, "About Contacts", "TassVE Contacts 4.7F \u00b7 " + total + " contacts", true, true, new Runnable() {
            @Override public void run() { showAboutDialog(total); }
        });
    }

    private interface ChoiceCallback { void onPick(int idx); }

    private TextView makeHeader(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        tv.setTextColor(mAccent);
        tv.setPadding(8, 8, 8, 3);
        return tv;
    }

    private void addRow(int iconRes, String title, String sub, boolean first, boolean last, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        float tr = first ? 14f : 3f;
        float br = last ? 14f : 3f;
        row.setBackground(pillSel(CARD, PILL, tr, br));
        row.setPadding(10, 8, 10, 8);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });

        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(15, 15);
        ilp.rightMargin = 9;
        row.addView(ic, ilp);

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
        t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        t2.setTextColor(INK2);
        t2.setSingleLine(true);
        t2.setEllipsize(TextUtils.TruncateAt.END);
        t2.setPadding(0, 1, 0, 0);
        t2.setIncludeFontPadding(false);
        tc.addView(t2);
        row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = last ? 4 : 2;
        mList.addView(row, lp);
    }

    private void showRadioDialog(String title, String[] options, int selected, final ChoiceCallback cb) {
        final Dialog d = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle(title));
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            boolean sel = (i == selected);
            LinearLayout opt = new LinearLayout(this);
            opt.setOrientation(LinearLayout.HORIZONTAL);
            opt.setGravity(Gravity.CENTER_VERTICAL);
            opt.setPadding(10, 8, 10, 8);
            opt.setBackground(pillSel(sel ? mix(DIALOG_BG, mAccent, 0.22f) : 0x00000000, PILL, 10f, 10f));
            TextView tv = new TextView(this);
            tv.setText(options[i]);
            tv.setTypeface(sel ? mBold : mNorm);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
            tv.setTextColor(sel ? mAccent : INK);
            opt.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (sel) {
                ImageView ck = new ImageView(this);
                ck.setImageResource(R.drawable.ic_check);
                ck.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
                opt.addView(ck, new LinearLayout.LayoutParams(13, 13));
            }
            opt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); cb.onPick(idx); }
            });
            box.addView(opt);
        }
        d.setContentView(box, new ViewGroup.LayoutParams(198, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showStorageDialog() {
        boolean simOk = ContactsPrefs.isSimAvailable(this);
        String simLbl = simOk ? "SIM card" : "SIM card (not inserted)";
        showRadioDialog("Default storage", new String[] { "Phone", simLbl },
                ContactsPrefs.defaultStorage(this), new ChoiceCallback() {
                    @Override public void onPick(int idx) {
                        if (idx == ContactsPrefs.STORAGE_SIM && !ContactsPrefs.isSimAvailable(ContactsSettingsActivity.this)) {
                            toast("No SIM card ready — using Phone");
                            ContactsPrefs.setDefaultStorage(ContactsSettingsActivity.this, ContactsPrefs.STORAGE_PHONE);
                        } else {
                            ContactsPrefs.setDefaultStorage(ContactsSettingsActivity.this, idx);
                        }
                        rebuild();
                    }
                });
    }

    private void showMyInfoDialog() {
        final Dialog d = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("My info"));
        final EditText etName = makeField("Your name", ContactsPrefs.myInfoName(this), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText etPhone = makeField("Phone number", ContactsPrefs.myInfoPhone(this), InputType.TYPE_CLASS_PHONE);
        final EditText etEmail = makeField("Email address", ContactsPrefs.myInfoEmail(this), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        final EditText etOrg = makeField("Company", ContactsPrefs.myInfoOrg(this), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.addView(etName, fieldLp());
        box.addView(etPhone, fieldLp());
        box.addView(etEmail, fieldLp());
        box.addView(etOrg, fieldLp());

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.RIGHT);
        btns.setPadding(0, 6, 0, 0);
        TextView cancel = makeFlatBtn("Cancel", mAccent);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        btns.addView(cancel);
        TextView save = makeFilledBtn("Save", mAccent, mAccentOn);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ContactsPrefs.setMyInfo(ContactsSettingsActivity.this,
                        etName.getText().toString(), etPhone.getText().toString(),
                        etEmail.getText().toString(), etOrg.getText().toString());
                d.dismiss();
                toast("Profile saved");
                rebuild();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = 6;
        btns.addView(save, slp);
        box.addView(btns);
        d.setContentView(box, new ViewGroup.LayoutParams(208, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showBlockedDialog() {
        final Dialog d = newDialog();
        final LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Blocked numbers"));

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText et = makeField("Enter number", "", InputType.TYPE_CLASS_PHONE);
        addRow.addView(et, new LinearLayout.LayoutParams(0, 28, 1f));
        TextView addBtn = makeFilledBtn("Add", mAccent, mAccentOn);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 28);
        alp.leftMargin = 5;
        addRow.addView(addBtn, alp);
        box.addView(addRow);

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, 6, 0, 2);
        ScrollView sv = new ScrollView(this);
        sv.addView(listBox);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = new Runnable() {
            @Override public void run() {
                listBox.removeAllViews();
                List<String> nums = ContactsPrefs.blockedNumbers(ContactsSettingsActivity.this);
                if (nums.isEmpty()) {
                    TextView empty = new TextView(ContactsSettingsActivity.this);
                    empty.setText("No blocked numbers");
                    empty.setTextColor(HINT);
                    empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
                    empty.setPadding(4, 6, 4, 6);
                    listBox.addView(empty);
                    return;
                }
                for (final String num : nums) {
                    LinearLayout row = new LinearLayout(ContactsSettingsActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(8, 5, 4, 5);
                    row.setBackground(new M3RoundedBg(CARD, 9f));
                    TextView tv = new TextView(ContactsSettingsActivity.this);
                    tv.setText(num);
                    tv.setTextColor(INK);
                    tv.setTypeface(mBold);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
                    row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    ImageView rm = new ImageView(ContactsSettingsActivity.this);
                    rm.setImageResource(R.drawable.ic_close);
                    rm.setColorFilter(DANGER, PorterDuff.Mode.SRC_IN);
                    rm.setPadding(5, 5, 5, 5);
                    rm.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ContactsPrefs.removeBlocked(ContactsSettingsActivity.this, num);
                            refresh[0].run();
                            rebuild();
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
                ContactsPrefs.addBlocked(ContactsSettingsActivity.this, n);
                et.setText("");
                refresh[0].run();
                rebuild();
            }
        });

        TextView done = makeFlatBtn("Done", mAccent);
        done.setGravity(Gravity.RIGHT);
        done.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.gravity = Gravity.RIGHT;
        dlp.topMargin = 4;
        box.addView(done, dlp);

        d.setContentView(box, new ViewGroup.LayoutParams(208, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showAboutDialog(int total) {
        final Dialog d = newDialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("About Contacts"));
        TextView msg = new TextView(this);
        msg.setText("TassVE Contacts 4.7F\n\nPure zero-dependency API 19 Material 3 Expressive rebuild modeled on Google Contacts v4.85.\n\nSaved contacts: " + total + "\nStorage: ContactsProvider + vCard 3.0\nPicker: TassVEFiles");
        msg.setTextColor(INK2);
        msg.setTypeface(mNorm);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
        msg.setPadding(4, 2, 4, 10);
        box.addView(msg);
        TextView ok = makeFilledBtn("OK", mAccent, mAccentOn);
        ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.gravity = Gravity.RIGHT;
        box.addView(ok, olp);
        d.setContentView(box, new ViewGroup.LayoutParams(206, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void launchImportVcf() {
        try {
            Intent i = new Intent(ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra("android.intent.extra.MIME_TYPES", new String[] { "text/x-vcard", "text/vcard" });
            startActivityForResult(i, REQ_IMPORT_VCF);
        } catch (Throwable e) {
            toast("File picker unavailable");
        }
    }

    private void launchExportVcf() {
        try {
            Intent i = new Intent(ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/x-vcard");
            i.putExtra("android.intent.extra.TITLE", "contacts.vcf");
            startActivityForResult(i, REQ_EXPORT_VCF);
        } catch (Throwable e) {
            toast("File picker unavailable");
        }
    }

    private int countContacts() {
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                    new String[] { ContactsContract.Contacts._ID }, null, null, null);
            return c != null ? c.getCount() : 0;
        } catch (Throwable ignored) { return 0; }
        finally { if (c != null) c.close(); }
    }

    private EditText makeField(String hint, String val, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(HINT);
        et.setText(val);
        et.setTextColor(INK);
        et.setTypeface(mNorm);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        et.setSingleLine(true);
        et.setInputType(inputType);
        et.setPadding(8, 5, 8, 5);
        M3RoundedBg bg = new M3RoundedBg(WINDOW, 8f);
        bg.setStroke(OUTLINE, 1f);
        et.setBackground(bg);
        return et;
    }

    private LinearLayout.LayoutParams fieldLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 28);
        lp.bottomMargin = 5;
        return lp;
    }

    private TextView makeFlatBtn(String lbl, int color) {
        TextView tv = new TextView(this);
        tv.setText(lbl);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        tv.setTextColor(color);
        tv.setPadding(10, 5, 10, 5);
        return tv;
    }

    private TextView makeFilledBtn(String lbl, int bg, int fg) {
        TextView tv = new TextView(this);
        tv.setText(lbl);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        tv.setTextColor(fg);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(new M3RoundedBg(bg, 12f));
        tv.setPadding(12, 5, 12, 5);
        return tv;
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

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private static StateListDrawable pillSel(int n, int p, float tr, float br) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, new M3RoundedBg(p, tr, tr, br, br));
        s.addState(new int[] {}, new M3RoundedBg(n, tr, tr, br, br));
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

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
