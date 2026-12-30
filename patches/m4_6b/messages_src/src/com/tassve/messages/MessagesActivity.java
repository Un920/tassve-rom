package com.tassve.messages;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentValues;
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
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telephony.SmsManager;
import android.text.TextUtils;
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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pixel M3 Messages (com.tassve.messages):
 *  - Conversation list reading content://sms with circular monogram avatars,
 *    unread bold styling, timestamps, snippet & extended "Start chat" FAB
 *  - Thread view with asymmetric Pixel bubbles (incoming #1D1B24, outgoing accent fill)
 *    + rounded bottom pill compose bar wired to SmsManager + content://sms/sent
 */
public final class MessagesActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final Uri SMS_URI = Uri.parse("content://sms");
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
    private String mActiveAddr = null;

    private Typeface mBold, mNorm;
    private LinearLayout mHeaderBar, mListContent, mStartFab, mComposeBar, mComposePill;
    private ImageView mBackBtn, mAddContactBtn, mCallBtn, mSendBtn;
    private TextView mHeaderTitle, mFabText;
    private ImageView mFabIcon;
    private ScrollView mScroll;
    private EditText mComposeInput;

    private final SimpleDateFormat mShortFmt = new SimpleDateFormat("HH:mm", Locale.US);
    private final SimpleDateFormat mDateFmt = new SimpleDateFormat("MMM d", Locale.US);

    private static final class ThreadItem {
        String address, name, snippet;
        long date;
        boolean unread;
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
        render();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        render();
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String act = i.getAction();
        if (Intent.ACTION_SENDTO.equals(act) || Intent.ACTION_SEND.equals(act)) {
            Uri d = i.getData();
            if (d != null && d.getSchemeSpecificPart() != null && d.getSchemeSpecificPart().length() > 0) {
                mActiveAddr = d.getSchemeSpecificPart();
            }
            String body = i.getStringExtra(Intent.EXTRA_TEXT);
            if (body != null && mComposeInput != null) mComposeInput.setText(body);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void onBackPressed() {
        if (mActiveAddr != null) { mActiveAddr = null; renderWithTransition(-1); return; }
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
        mHeaderBar.setPadding(10, 8, 10, 6);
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
        mHeaderTitle.setSingleLine(true); mHeaderTitle.setEllipsize(TextUtils.TruncateAt.END);
        mHeaderBar.addView(mHeaderTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mAddContactBtn = new ImageView(this);
        mAddContactBtn.setImageResource(R.drawable.ic_person_add);
        mAddContactBtn.setPadding(4, 4, 4, 4);
        mAddContactBtn.setBackground(ovalSel(0x00000000, PILL));
        attachPressScale(mAddContactBtn, 0.88f);
        mAddContactBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mActiveAddr != null) {
                    try {
                        Intent i = new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI);
                        i.setClassName("com.tassve.contacts", "com.tassve.contacts.ContactEditorActivity");
                        i.putExtra(ContactsContract.Intents.Insert.PHONE, mActiveAddr);
                        startActivity(i);
                    } catch (Throwable ignored) {}
                }
            }
        });
        mHeaderBar.addView(mAddContactBtn, new LinearLayout.LayoutParams(24, 24));

        mCallBtn = new ImageView(this);
        mCallBtn.setImageResource(R.drawable.ic_phone);
        mCallBtn.setPadding(4, 4, 4, 4);
        mCallBtn.setBackground(ovalSel(0x00000000, PILL));
        attachPressScale(mCallBtn, 0.88f);
        mCallBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mActiveAddr != null) {
                    try { startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(mActiveAddr)))); }
                    catch (Throwable ignored) {}
                }
            }
        });
        mHeaderBar.addView(mCallBtn, new LinearLayout.LayoutParams(24, 24));
        main.addView(mHeaderBar);

        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mListContent = new LinearLayout(this);
        mListContent.setOrientation(LinearLayout.VERTICAL);
        mListContent.setPadding(8, 2, 8, 12);
        mScroll.addView(mListContent);
        main.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom rounded pill compose bar (thread mode)
        mComposeBar = new LinearLayout(this);
        mComposeBar.setOrientation(LinearLayout.HORIZONTAL);
        mComposeBar.setGravity(Gravity.CENTER_VERTICAL);
        mComposeBar.setPadding(8, 4, 8, 7);
        mComposeBar.setBackgroundColor(WINDOW);

        mComposePill = new LinearLayout(this);
        mComposePill.setOrientation(LinearLayout.HORIZONTAL);
        mComposePill.setGravity(Gravity.CENTER_VERTICAL);
        mComposePill.setPadding(12, 2, 10, 2);
        mComposeInput = new EditText(this);
        mComposeInput.setBackground(null);
        mComposeInput.setHint("Text message"); mComposeInput.setHintTextColor(HINT);
        mComposeInput.setTextColor(INK); mComposeInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
        mComposeInput.setMaxLines(3);
        mComposePill.addView(mComposeInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mComposeBar.addView(mComposePill, new LinearLayout.LayoutParams(0, 32, 1f));

        mSendBtn = new ImageView(this);
        mSendBtn.setImageResource(R.drawable.ic_send);
        mSendBtn.setPadding(8, 8, 8, 8);
        attachPressScale(mSendBtn, 0.89f);
        mSendBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendSms(); }
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(32, 32);
        sl.leftMargin = 6;
        mComposeBar.addView(mSendBtn, sl);
        main.addView(mComposeBar);
        outer.addView(main);

        // Extended M3 "Start chat" FAB
        mStartFab = new LinearLayout(this);
        mStartFab.setOrientation(LinearLayout.HORIZONTAL);
        mStartFab.setGravity(Gravity.CENTER_VERTICAL);
        mStartFab.setPadding(12, 8, 13, 8);
        attachPressScale(mStartFab, 0.92f);
        mStartFab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showNewChatDialog(); }
        });
        mFabIcon = new ImageView(this);
        mFabIcon.setImageResource(R.drawable.ic_chat_add);
        mStartFab.addView(mFabIcon, new LinearLayout.LayoutParams(15, 15));
        mFabText = new TextView(this);
        mFabText.setText("Start chat"); mFabText.setTypeface(mBold);
        mFabText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        LinearLayout.LayoutParams ftl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ftl.leftMargin = 6;
        mStartFab.addView(mFabText, ftl);
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 34, Gravity.BOTTOM | Gravity.RIGHT);
        fabLp.setMargins(0, 0, 12, 12);
        outer.addView(mStartFab, fabLp);

        setContentView(outer);
    }

    private void render() {
        mBackBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mAddContactBtn.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mCallBtn.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mStartFab.setBackground(pillSel(mAccent, mix(mAccent, 0xFFFFFFFF, 0.22f), 13f));
        mFabIcon.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);
        mFabText.setTextColor(mAccentOn);
        mComposePill.setBackground(roundRect(CARD, 16f, OUTLINE, 1));
        mSendBtn.setBackground(ovalSel(mAccent, mix(mAccent, 0xFFFFFFFF, 0.22f)));
        mSendBtn.setColorFilter(mAccentOn, PorterDuff.Mode.SRC_IN);

        if (mActiveAddr == null) {
            mBackBtn.setVisibility(View.GONE);
            mAddContactBtn.setVisibility(View.GONE);
            mCallBtn.setVisibility(View.GONE);
            mHeaderTitle.setText("Messages");
            mHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f);
            mHeaderTitle.setPadding(4, 0, 0, 0);
            mComposeBar.setVisibility(View.GONE);
            mStartFab.setVisibility(View.VISIBLE);
            mListContent.setPadding(8, 2, 8, 56);
            renderConversations();
        } else {
            String resolved = resolveName(mActiveAddr);
            mBackBtn.setVisibility(View.VISIBLE);
            mAddContactBtn.setVisibility(resolved.equals(mActiveAddr) ? View.VISIBLE : View.GONE);
            mCallBtn.setVisibility(View.VISIBLE);
            mHeaderTitle.setText(resolved);
            mHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14.5f);
            mHeaderTitle.setPadding(6, 0, 4, 0);
            mComposeBar.setVisibility(View.VISIBLE);
            mStartFab.setVisibility(View.GONE);
            mListContent.setPadding(8, 4, 8, 8);
            renderThread(mActiveAddr);
        }
    }

    private void renderConversations() {
        mListContent.removeAllViews();
        Map<String, ThreadItem> map = new LinkedHashMap<String, ThreadItem>();
        Cursor c = null;
        try {
            c = getContentResolver().query(SMS_URI,
                    new String[] { "address", "body", "date", "read" }, null, null, "date DESC");
            if (c != null) {
                while (c.moveToNext()) {
                    String addr = c.getString(0);
                    if (addr == null || addr.trim().length() == 0) continue;
                    String key = addr.trim();
                    if (!map.containsKey(key)) {
                        ThreadItem ti = new ThreadItem();
                        ti.address = key;
                        ti.name = resolveName(key);
                        ti.snippet = c.getString(1) != null ? c.getString(1) : "";
                        ti.date = c.getLong(2);
                        ti.unread = c.getInt(3) == 0;
                        map.put(key, ti);
                    }
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }

        List<ThreadItem> list = new ArrayList<ThreadItem>(map.values());
        Collections.sort(list, new Comparator<ThreadItem>() {
            @Override public int compare(ThreadItem a, ThreadItem b) { return Long.compare(b.date, a.date); }
        });

        if (list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No conversations yet\nTap Start chat to message someone");
            empty.setTypeface(mNorm); empty.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
            empty.setTextColor(HINT); empty.setGravity(Gravity.CENTER); empty.setPadding(14, 52, 14, 52);
            mListContent.addView(empty);
            return;
        }

        for (final ThreadItem ti : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(8, 8, 9, 8);
            row.setBackground(pillSel(CARD, PILL, 12f));
            attachPressScale(row, 0.97f);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mActiveAddr = ti.address; renderWithTransition(1); }
            });
            row.addView(makeAvatar(ti.name), new LinearLayout.LayoutParams(30, 30));

            LinearLayout tc = new LinearLayout(this);
            tc.setOrientation(LinearLayout.VERTICAL); tc.setPadding(8, 0, 4, 0);
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView nm = new TextView(this);
            nm.setText(ti.name); nm.setTypeface(mBold);
            nm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f); nm.setTextColor(INK);
            nm.setSingleLine(true); nm.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView tm = new TextView(this);
            tm.setText(formatWhen(ti.date)); tm.setTypeface(ti.unread ? mBold : mNorm);
            tm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
            tm.setTextColor(ti.unread ? mAccent : HINT);
            top.addView(tm);
            tc.addView(top);

            TextView sn = new TextView(this);
            sn.setText(ti.snippet); sn.setTypeface(ti.unread ? mBold : mNorm);
            sn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.4f);
            sn.setTextColor(ti.unread ? INK : INK2);
            sn.setSingleLine(true); sn.setEllipsize(TextUtils.TruncateAt.END);
            tc.addView(sn);
            row.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 5;
            mListContent.addView(row, lp);
        }
    }

    private void renderThread(String addr) {
        mListContent.removeAllViews();
        // Mark read
        try {
            ContentValues cv = new ContentValues(); cv.put("read", 1);
            getContentResolver().update(SMS_URI, cv, "address=? AND read=0", new String[] { addr });
        } catch (Throwable ignored) {}

        int count = 0;
        Cursor c = null;
        try {
            c = getContentResolver().query(SMS_URI,
                    new String[] { "body", "type", "date" }, "address=?", new String[] { addr }, "date ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String body = c.getString(0) != null ? c.getString(0) : "";
                    boolean out = (c.getInt(1) == 2);
                    long dt = c.getLong(2);
                    addBubble(body, mShortFmt.format(new Date(dt)), out);
                    count++;
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }

        if (count == 0) {
            TextView tip = new TextView(this);
            tip.setText("New conversation with " + resolveName(addr));
            tip.setTypeface(mNorm); tip.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
            tip.setTextColor(HINT); tip.setGravity(Gravity.CENTER); tip.setPadding(12, 36, 12, 36);
            mListContent.addView(tip);
        }
        mScroll.post(new Runnable() { @Override public void run() { mScroll.fullScroll(View.FOCUS_DOWN); } });
    }

    private void addBubble(String text, String time, boolean out) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(out ? Gravity.RIGHT : Gravity.LEFT);

        TextView b = new TextView(this);
        b.setText(text); b.setTypeface(mNorm); b.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        b.setTextColor(out ? mAccentOn : INK);
        b.setPadding(10, 6, 10, 6);
        b.setMaxWidth(172);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(out ? mAccent : CARD);
        // Asymmetric Pixel corners: sharp bottom corner on sender's side
        gd.setCornerRadii(out
                ? new float[] { 14, 14, 14, 14, 4, 4, 14, 14 }
                : new float[] { 14, 14, 14, 14, 14, 14, 4, 4 });
        b.setBackground(gd);
        wrap.addView(b);

        TextView tm = new TextView(this);
        tm.setText(time); tm.setTypeface(mNorm); tm.setTextSize(TypedValue.COMPLEX_UNIT_PX, 7.8f);
        tm.setTextColor(HINT); tm.setPadding(4, 1, 4, 4);
        wrap.addView(tm);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 2;
        mListContent.addView(wrap, lp);
    }

    private void sendSms() {
        String text = mComposeInput.getText().toString().trim();
        if (mActiveAddr == null || text.length() == 0) return;
        try {
            SmsManager.getDefault().sendTextMessage(mActiveAddr, null, text, null, null);
        } catch (Throwable e) {
            Toast.makeText(this, "Queued locally (no radio)", Toast.LENGTH_SHORT).show();
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put("address", mActiveAddr);
            cv.put("body", text);
            cv.put("date", System.currentTimeMillis());
            cv.put("read", 1);
            cv.put("type", 2);
            getContentResolver().insert(Uri.parse("content://sms/sent"), cv);
        } catch (Throwable ignored) {}
        mComposeInput.setText("");
        renderThread(mActiveAddr);
    }

    private void showNewChatDialog() {
        M3Dialog.showInput(this, "Start chat", "Phone number or name", "Open",
                mAccent, mAccentOn, mAnimScale, new M3Dialog.OnText() {
                    @Override public void onSubmit(String n) {
                        if (n.length() > 0) { mActiveAddr = n; renderWithTransition(1); }
                    }
                });
    }

    private String resolveName(String addr) {
        Cursor c = null;
        try {
            c = getContentResolver().query(
                    Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(addr)),
                    new String[] { ContactsContract.PhoneLookup.DISPLAY_NAME }, null, null, null);
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }
        return addr;
    }

    private String formatWhen(long ms) {
        long age = System.currentTimeMillis() - ms;
        return age < 86400000L ? mShortFmt.format(new Date(ms)) : mDateFmt.format(new Date(ms));
    }

    private FrameLayout makeAvatar(String name) {
        int col = PAL[Math.abs(name.hashCode()) % PAL.length];
        FrameLayout f = new FrameLayout(this);
        f.setBackground(oval(mix(CARD, col, 0.30f)));
        TextView tv = new TextView(this);
        tv.setText(name.trim().length() > 0 ? name.trim().substring(0, 1).toUpperCase(Locale.US) : "#");
        tv.setTypeface(mBold); tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f); tv.setTextColor(col);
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
        mListContent.animate().cancel();
        mListContent.setAlpha(0f);
        mListContent.setTranslationX(dir * 20f);
        render();
        mListContent.animate().alpha(1f).translationX(0f).setDuration(dur)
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
}
