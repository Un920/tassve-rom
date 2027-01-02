package com.tassve.phone;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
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
import java.util.List;

/**
 * Native Material 3 Phone Settings (pure API 19 Java, 240x320 LDPI):
 *  - Quick dial: show/hide, source mode, manage pinned/starred contacts
 *  - Sounds & vibration: dialpad tones, vibrate for calls, ringtone picker
 *  - Voicemail: number for long-press 1, notifications, call voicemail, carrier setup
 *  - Calls & history: group repeat calls, quick SMS responses, clear history, carrier settings
 */
public final class PhoneSettingsActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int REQ_RINGTONE = 101;

    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF2B2933;
    private static final int OUTLINE = 0xFF3A3746;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int DIALOG_BG = 0xFF211F26;

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mReg = false;

    private Typeface mBold, mNorm;
    private LinearLayout mList;
    private final List<TextView> mHeaders = new ArrayList<TextView>();
    private final List<M3Switch> mSwitches = new ArrayList<M3Switch>();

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
        overridePendingTransition(0, android.R.anim.slide_out_right);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_RINGTONE && res == RESULT_OK && data != null) {
            Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            try { RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, uri); }
            catch (Throwable ignored) { toast("Could not set ringtone"); }
            rebuild();
        }
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(0, statusBarPx(), 0, 0);

        // Top M3 Header bar with back arrow + "Settings"
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(6, 4, 10, 4);

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        back.setPadding(7, 7, 7, 7);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        top.addView(back, new LinearLayout.LayoutParams(28, 28));

        TextView title = new TextView(this);
        title.setText("Call settings");
        title.setTypeface(mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15.5f);
        title.setTextColor(INK);
        title.setPadding(4, 0, 0, 0);
        top.addView(title);
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 36));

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
        mHeaders.clear();
        mSwitches.clear();

        // 1. Quick dial configuration
        mList.addView(makeHeader("Quick dial"));
        addSwitchRow("Show Quick dial", "Display row above recent calls", PhonePrefs.showQuickDial(this), true, false,
                new ToggleListener() {
                    @Override public void onToggle(boolean on) { PhonePrefs.setShowQuickDial(PhoneSettingsActivity.this, on); }
                });
        addNavRow("Quick dial source", PhonePrefs.quickDialModeLabel(PhonePrefs.quickDialMode(this)), false, false,
                new Runnable() { @Override public void run() { showQuickDialModeDialog(); } });
        addNavRow("Manage pinned contacts", countStarredLabel(), false, false,
                new Runnable() { @Override public void run() { showManageFavoritesDialog(); } });
        addNavRow("Speed dial (2\u20139)", countSpeedDialLabel(), false, true,
                new Runnable() { @Override public void run() { showSpeedDialManagerDialog(); } });

        // 2. Sounds & Vibration
        mList.addView(makeHeader("Sounds & vibration"));
        addSwitchRow("Dialpad tones", "Play sound when pressing keys", getSysInt("dtmf_tone", 1) != 0, true, false,
                new ToggleListener() {
                    @Override public void onToggle(boolean on) { putSysInt("dtmf_tone", on ? 1 : 0); }
                });
        addSwitchRow("Vibrate for calls", "Vibrate on incoming calls", getSysInt("vibrate_when_ringing", 0) != 0, false, false,
                new ToggleListener() {
                    @Override public void onToggle(boolean on) { putSysInt("vibrate_when_ringing", on ? 1 : 0); }
                });
        addNavRow("Phone ringtone", currentRingtoneName(), false, true,
                new Runnable() { @Override public void run() { launchRingtonePicker(); } });

        // 3. Voicemail (accessed via long-press 1 on Keypad; can be unset)
        mList.addView(makeHeader("Voicemail"));
        String vmNum = PhonePrefs.voicemailNumber(this);
        addNavRow("Voicemail number", vmNum.length() > 0 ? (vmNum + " (hold 1 to call)") : "Not set (hold 1 to call)", true, false,
                new Runnable() { @Override public void run() { showVoicemailNumberDialog(); } });
        addSwitchRow("Voicemail notifications", "Show alert for new messages", PhonePrefs.voicemailNotif(this), false, true,
                new ToggleListener() {
                    @Override public void onToggle(boolean on) { PhonePrefs.setVoicemailNotif(PhoneSettingsActivity.this, on); }
                });

        // 4. Accessibility (hardware key call controls)
        mList.addView(makeHeader("Accessibility"));
        addSwitchRow("Volume button answers", "Press Volume Up/Down to answer ringing call",
                getSysInt(PhonePrefs.SYS_VOL_ANSWER, 0) != 0, true, false,
                new ToggleListener() {
                    @Override public void onToggle(boolean on) {
                        putSysInt(PhonePrefs.SYS_VOL_ANSWER, on ? 1 : 0);
                    }
                });
        addSwitchRow("Power button ends call", "Decline ringing or end active call with Power",
                getSysInt(PhonePrefs.SYS_POWER_DECLINE, 0) != 0, false, true,
                new ToggleListener() {
                    @Override public void onToggle(boolean on) {
                        putSysInt(PhonePrefs.SYS_POWER_DECLINE, on ? 1 : 0);
                        Intent i = new Intent("com.tassve.ACTION_SET_CALL_A11Y");
                        i.putExtra("power_hangup", on);
                        sendBroadcast(i);
                    }
                });

        // 4. Calls & Quick responses
        mList.addView(makeHeader("Calls & history"));
        addSwitchRow("Group repeat calls", "Combine consecutive calls (e.g. 888 (5))", PhonePrefs.groupCalls(this), true, false,
                new ToggleListener() {
                    @Override public void onToggle(boolean on) { PhonePrefs.setGroupCalls(PhoneSettingsActivity.this, on); }
                });
        addNavRow("Quick responses", "Edit decline SMS replies", false, false,
                new Runnable() { @Override public void run() { showQuickRepliesDialog(); } });
        addNavRow("Clear call history", "Remove all recent calls", false, false,
                new Runnable() { @Override public void run() { confirmClearHistory(); } });
        addNavRow("Carrier & network", "Call forwarding, waiting, voicemail service", false, true,
                new Runnable() { @Override public void run() { openCarrierSettings(); } });
    }

    private interface ToggleListener { void onToggle(boolean on); }

    private TextView makeHeader(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        tv.setTextColor(mAccent);
        tv.setPadding(8, 8, 8, 4);
        mHeaders.add(tv);
        return tv;
    }

    private void addSwitchRow(String title, String sub, final boolean initial, boolean first, boolean last, final ToggleListener tl) {
        LinearLayout row = makeCardRow(first, last);
        row.addView(makeTextCol(title, sub), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final M3Switch sw = new M3Switch(this, initial);
        sw.setAccent(mAccent, mAccentOn);
        sw.setAnimScale(mAnimScale);
        mSwitches.add(sw);
        row.addView(sw, new LinearLayout.LayoutParams(34, 20));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                tl.onToggle(next);
            }
        });
        mList.addView(row);
    }

    private void addNavRow(String title, String sub, boolean first, boolean last, final Runnable action) {
        LinearLayout row = makeCardRow(first, last);
        row.addView(makeTextCol(title, sub), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        mList.addView(row);
    }

    private LinearLayout makeCardRow(boolean first, boolean last) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        float tr = first ? 14f : 3f;
        float br = last ? 14f : 3f;
        r.setBackground(new M3RoundedBg(CARD, tr, tr, br, br));
        r.setPadding(11, 9, 10, 9);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = last ? 4 : 2;
        r.setLayoutParams(lp);
        return r;
    }

    private LinearLayout makeTextCol(String title, String sub) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, 0, 8, 0);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTypeface(mBold);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
        t.setTextColor(INK);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s = new TextView(this);
            s.setText(sub);
            s.setTypeface(mNorm);
            s.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.4f);
            s.setTextColor(INK2);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(s);
        }
        return col;
    }

    // --- Dialogs ---

    private Dialog makeM3Dialog(String title, LinearLayout body) {
        final Dialog d = new Dialog(this);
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
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f);
        tv.setTextColor(INK);
        tv.setPadding(0, 0, 0, 8);
        box.addView(tv);
        box.addView(body);
        d.setContentView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return d;
    }

    private void showQuickDialModeDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] ref = new Dialog[1];
        int cur = PhonePrefs.quickDialMode(this);
        String[] opts = { "Favorites only", "Favorites & top contacts", "Recent callers" };
        for (int i = 0; i < opts.length; i++) {
            final int mode = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(new M3RoundedBg(mode == cur ? mix(CARD, mAccent, 0.24f) : PILL, 11f));
            row.setPadding(10, 8, 10, 8);
            TextView tv = new TextView(this);
            tv.setText(opts[i]);
            tv.setTypeface(mode == cur ? mBold : mNorm);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            tv.setTextColor(mode == cur ? mAccent : INK);
            row.addView(tv);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    PhonePrefs.setQuickDialMode(PhoneSettingsActivity.this, mode);
                    ref[0].dismiss();
                    rebuild();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 5;
            body.addView(row, lp);
        }
        ref[0] = makeM3Dialog("Quick dial source", body);
        ref[0].show();
    }

    private void showManageFavoritesDialog() {
        final List<long[]> ids = new ArrayList<long[]>();
        final List<String> names = new ArrayList<String>();
        final List<Boolean> starred = new ArrayList<Boolean>();
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                    new String[] { ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.STARRED },
                    ContactsContract.Contacts.HAS_PHONE_NUMBER + "=1", null,
                    ContactsContract.Contacts.DISPLAY_NAME + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String n = c.getString(1);
                    if (n == null || n.trim().length() == 0) continue;
                    ids.add(new long[] { c.getLong(0) });
                    names.add(n);
                    starred.add(c.getInt(2) != 0);
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        if (names.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No contacts with phone numbers.");
            empty.setTextColor(INK2);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
            empty.setPadding(0, 4, 0, 8);
            body.addView(empty);
        } else {
            ScrollView sv = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < names.size(); i++) {
                final int idx = i;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(new M3RoundedBg(PILL, 10f));
                row.setPadding(10, 7, 8, 7);
                TextView tv = new TextView(this);
                tv.setText(names.get(i));
                tv.setTextColor(INK);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
                tv.setSingleLine(true);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                final ImageView st = new ImageView(this);
                st.setImageResource(starred.get(i) ? R.drawable.ic_star : R.drawable.ic_star_outline);
                st.setColorFilter(starred.get(i) ? mAccent : HINT, PorterDuff.Mode.SRC_IN);
                row.addView(st, new LinearLayout.LayoutParams(16, 16));
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean next = !starred.get(idx);
                        starred.set(idx, next);
                        st.setImageResource(next ? R.drawable.ic_star : R.drawable.ic_star_outline);
                        st.setColorFilter(next ? mAccent : HINT, PorterDuff.Mode.SRC_IN);
                        setContactStarred(ids.get(idx)[0], next);
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 4;
                list.addView(row, lp);
            }
            sv.addView(list);
            body.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(130, names.size() * 34)));
        }
        final Dialog d = makeM3Dialog("Pinned contacts", body);
        addCloseBtn(body, d, "Done");
        d.show();
    }

    private void showVoicemailNumberDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final EditText et = new EditText(this);
        et.setText(PhonePrefs.voicemailNumber(this));
        et.setHint("Leave empty to unset");
        et.setHintTextColor(HINT);
        et.setInputType(InputType.TYPE_CLASS_PHONE);
        et.setTextColor(INK);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        et.setBackground(new M3RoundedBg(PILL, 10f));
        et.setPadding(10, 8, 10, 8);
        body.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final Dialog d = makeM3Dialog("Voicemail number", body);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        row.setPadding(0, 8, 0, 0);
        TextView clearBtn = new TextView(this);
        clearBtn.setText("Unset");
        clearBtn.setTypeface(mBold);
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        clearBtn.setTextColor(0xFFF28B82);
        clearBtn.setPadding(8, 6, 10, 6);
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                PhonePrefs.setVoicemailNumber(PhoneSettingsActivity.this, "");
                d.dismiss();
                rebuild();
                toast("Voicemail cleared");
            }
        });
        row.addView(clearBtn);
        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTypeface(mBold);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        cancel.setTextColor(mAccent);
        cancel.setPadding(8, 6, 8, 6);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        row.addView(cancel);
        TextView ok = new TextView(this);
        ok.setText("Save");
        ok.setTypeface(mBold);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        ok.setTextColor(mAccentOn);
        ok.setBackground(new M3RoundedBg(mAccent, 12f));
        ok.setPadding(12, 6, 12, 6);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String val = et.getText().toString().trim();
                PhonePrefs.setVoicemailNumber(PhoneSettingsActivity.this, val);
                d.dismiss();
                rebuild();
                toast(val.length() > 0 ? "Voicemail updated" : "Voicemail cleared");
            }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.leftMargin = 6;
        row.addView(ok, olp);
        body.addView(row);
        d.show();
    }

    private String countSpeedDialLabel() {
        int n = 0;
        for (int i = 2; i <= 9; i++) if (PhonePrefs.speedDialNumber(this, i).length() > 0) n++;
        return n == 0 ? "Hold 2\u20139 on keypad to assign" : (n + " key" + (n == 1 ? "" : "s") + " assigned");
    }

    private void showSpeedDialManagerDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] ref = new Dialog[1];
        for (int d = 2; d <= 9; d++) {
            final int digit = d;
            final String num = PhonePrefs.speedDialNumber(this, d);
            final String nm = PhonePrefs.speedDialName(this, d);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(new M3RoundedBg(PILL, 10f));
            row.setPadding(10, 6, 8, 6);
            TextView key = new TextView(this);
            key.setText(String.valueOf(d));
            key.setTypeface(mBold);
            key.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
            key.setTextColor(mAccent);
            row.addView(key, new LinearLayout.LayoutParams(18, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView info = new TextView(this);
            info.setText(num.length() > 0 ? (nm.length() > 0 ? nm : num) : "Unassigned");
            info.setTextColor(num.length() > 0 ? INK : HINT);
            info.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
            info.setSingleLine(true);
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (num.length() > 0) {
                TextView clr = new TextView(this);
                clr.setText("Clear");
                clr.setTextColor(0xFFF28B82);
                clr.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
                clr.setPadding(6, 3, 4, 3);
                clr.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        PhonePrefs.clearSpeedDial(PhoneSettingsActivity.this, digit);
                        ref[0].dismiss();
                        rebuild();
                        showSpeedDialManagerDialog();
                    }
                });
                row.addView(clr);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4;
            list.addView(row, lp);
        }
        sv.addView(list);
        body.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 148));
        ref[0] = makeM3Dialog("Speed dial (2\u20139)", body);
        addCloseBtn(body, ref[0], "Done");
        ref[0].show();
    }

    private void showQuickRepliesDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final EditText[] edits = new EditText[4];
        for (int i = 0; i < 4; i++) {
            EditText et = new EditText(this);
            et.setText(PhonePrefs.quickReply(this, i));
            et.setSingleLine(true);
            et.setTextColor(INK);
            et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
            et.setBackground(new M3RoundedBg(PILL, 8f));
            et.setPadding(8, 5, 8, 5);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 4;
            body.addView(et, lp);
            edits[i] = et;
        }
        final Dialog d = makeM3Dialog("Quick responses", body);
        addSaveCancel(body, d, "Save", new Runnable() {
            @Override public void run() {
                for (int i = 0; i < 4; i++) PhonePrefs.setQuickReply(PhoneSettingsActivity.this, i, edits[i].getText().toString());
                toast("Quick responses saved");
            }
        });
        d.show();
    }

    private void confirmClearHistory() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView msg = new TextView(this);
        msg.setText("All recent calls will be permanently removed.");
        msg.setTextColor(INK2);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f);
        msg.setPadding(0, 0, 0, 8);
        body.addView(msg);
        final Dialog d = makeM3Dialog("Clear call history?", body);
        addSaveCancel(body, d, "Clear", new Runnable() {
            @Override public void run() {
                try { getContentResolver().delete(CallLog.Calls.CONTENT_URI, null, null); } catch (Throwable ignored) {}
                toast("Call history cleared");
            }
        });
        d.show();
    }

    private void addCloseBtn(LinearLayout body, final Dialog d, String lbl) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.RIGHT);
        row.setPadding(0, 8, 0, 0);
        TextView ok = new TextView(this);
        ok.setText(lbl);
        ok.setTypeface(mBold);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        ok.setTextColor(mAccentOn);
        ok.setBackground(new M3RoundedBg(mAccent, 12f));
        ok.setPadding(12, 6, 12, 6);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); rebuild(); }
        });
        row.addView(ok);
        body.addView(row);
    }

    private void addSaveCancel(LinearLayout body, final Dialog d, String okLbl, final Runnable onOk) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.RIGHT);
        row.setPadding(0, 8, 0, 0);
        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTypeface(mBold);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        cancel.setTextColor(mAccent);
        cancel.setPadding(10, 6, 10, 6);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        row.addView(cancel);

        TextView ok = new TextView(this);
        ok.setText(okLbl);
        ok.setTypeface(mBold);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        ok.setTextColor(mAccentOn);
        ok.setBackground(new M3RoundedBg(mAccent, 12f));
        ok.setPadding(12, 6, 12, 6);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onOk.run(); d.dismiss(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = 6;
        row.addView(ok, lp);
        body.addView(row);
    }

    // --- System integrations ---

    private String countStarredLabel() {
        int n = 0;
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                    new String[] { ContactsContract.Contacts._ID },
                    ContactsContract.Contacts.STARRED + "=1", null, null);
            if (c != null) n = c.getCount();
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return n == 0 ? "No favorites pinned" : (n == 1 ? "1 favorite pinned" : (n + " favorites pinned"));
    }

    private void setContactStarred(long id, boolean starred) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(ContactsContract.Contacts.STARRED, starred ? 1 : 0);
            getContentResolver().update(ContactsContract.Contacts.CONTENT_URI, cv,
                    ContactsContract.Contacts._ID + "=?", new String[] { String.valueOf(id) });
        } catch (Throwable ignored) { toast("Could not update favorite"); }
    }

    private String currentRingtoneName() {
        try {
            Uri u = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE);
            if (u == null) return "Silent";
            Ringtone r = RingtoneManager.getRingtone(this, u);
            if (r != null) return r.getTitle(this);
        } catch (Throwable ignored) {}
        return "Default";
    }

    private void launchRingtonePicker() {
        try {
            Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Phone ringtone");
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                    RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE));
            startActivityForResult(i, REQ_RINGTONE);
        } catch (Throwable ignored) { toast("Ringtone picker unavailable"); }
    }

    private void openCarrierSettings() {
        try {
            Intent i = new Intent();
            i.setClassName("com.android.phone", "com.android.phone.CallFeaturesSetting");
            startActivity(i);
        } catch (Throwable ignored) { toast("Carrier settings unavailable"); }
    }

    private void dialNumber(String num) {
        try { startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num)))); }
        catch (Throwable ignored) { toast("Call unavailable"); }
    }

    private int getSysInt(String key, int def) {
        try { return Settings.System.getInt(getContentResolver(), key, def); }
        catch (Throwable ignored) { return def; }
    }

    private void putSysInt(String key, int val) {
        try { Settings.System.putInt(getContentResolver(), key, val); }
        catch (Throwable ignored) { toast("Setting locked"); }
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

    private static String getStr(ContentResolver cr, String k, String def) {
        try { String v = Settings.System.getString(cr, k); return (v == null || v.trim().length() == 0) ? def : v.trim(); }
        catch (Throwable ignored) { return def; }
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** Pure-Canvas animated M3 Switch matching TassVE Settings & Clock. */
    private static final class M3Switch extends View {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mS = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private int mAccent = 0xFFD0BCFF, mAccentOn = 0xFF381E72;
        private boolean mOn;
        private float mPos, mScale = 0.5f;
        private ValueAnimator mAnim;

        M3Switch(Context c, boolean on) {
            super(c);
            mOn = on; mPos = on ? 1f : 0f;
            mS.setStyle(Paint.Style.STROKE);
            mS.setStrokeWidth(1.2f);
        }
        void setAccent(int a, int o) { mAccent = a; mAccentOn = o; invalidate(); }
        void setAnimScale(float s) { mScale = s; }
        boolean isChecked() { return mOn; }

        void setChecked(boolean on, boolean animate) {
            mOn = on;
            float to = on ? 1f : 0f;
            if (mAnim != null) mAnim.cancel();
            long dur = animate ? Math.round(180L * mScale) : 0L;
            if (dur <= 0L) { mPos = to; invalidate(); return; }
            mAnim = ValueAnimator.ofFloat(mPos, to);
            mAnim.setDuration(dur);
            mAnim.setInterpolator(new DecelerateInterpolator(2f));
            mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    mPos = (Float) va.getAnimatedValue();
                    invalidate();
                }
            });
            mAnim.start();
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float inset = 1.5f;
            float innerH = h - 2f * inset;
            float r = innerH * 0.5f;
            mP.setColor(mix(PILL, mAccent, mPos));
            mR.set(inset, inset, w - inset, h - inset);
            cv.drawRoundRect(mR, r, r, mP);
            if (mPos < 0.99f) {
                mS.setColor(Color.argb(Math.round((1f - mPos) * 255f), Color.red(OUTLINE), Color.green(OUTLINE), Color.blue(OUTLINE)));
                cv.drawRoundRect(mR, r, r, mS);
            }
            float thumbR = (innerH * 0.27f) + mPos * (innerH * 0.13f);
            float cx = (inset + r) + mPos * (w - 2f * inset - innerH);
            mP.setColor(mix(0xFF938F99, mAccentOn, mPos));
            cv.drawCircle(cx, h * 0.5f, thumbR, mP);
        }
    }
}
