package com.tassve.contacts;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ContentProviderOperation;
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
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.Intents.Insert;
import android.provider.ContactsContract.RawContacts;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Unified full-screen Pixel Material 3 Contact Creator & Editor (240x320 LDPI).
 * Handles ACTION_INSERT, ACTION_INSERT_OR_EDIT, and ACTION_EDIT against real
 * ContactsContract (RawContacts + Data) with zero fallback to stock KitKat editor.
 */
public final class ContactEditorActivity extends Activity {
    private static final String ACTION_THEME = "com.tassve.ACTION_THEME_CHANGED";
    private static final int REQ_PICK_PHOTO = 201;

    private static final int WINDOW = 0xFF121116;
    private static final int CARD = 0xFF1D1B24;
    private static final int PILL = 0xFF262430;
    private static final int PILL_PRS = 0xFF393548;
    private static final int OUTLINE = 0xFF3E3B4A;
    private static final int DIALOG_BG = 0xFF211F26;
    private static final int INK = 0xFFF4EFF4;
    private static final int INK2 = 0xFFB5B0C0;
    private static final int HINT = 0xFF847F90;
    private static final int DANGER = 0xFFF28B82;

    private static final int[] PHONE_TYPES = {
            Phone.TYPE_MOBILE, Phone.TYPE_HOME, Phone.TYPE_WORK, Phone.TYPE_MAIN, Phone.TYPE_OTHER
    };
    private static final String[] PHONE_LABELS = { "Mobile", "Home", "Work", "Main", "Other" };

    private static final int[] EMAIL_TYPES = {
            Email.TYPE_HOME, Email.TYPE_WORK, Email.TYPE_OTHER
    };
    private static final String[] EMAIL_LABELS = { "Home", "Work", "Other" };

    private static final int[] EVENT_TYPES = {
            Event.TYPE_BIRTHDAY, Event.TYPE_ANNIVERSARY, Event.TYPE_OTHER
    };
    private static final String[] EVENT_LABELS = { "Birthday", "Anniversary", "Other" };

    private int mAccent = 0xFFD0BCFF;
    private int mAccentOn = 0xFF381E72;
    private float mAnimScale = 0.5f;
    private boolean mReg = false;

    private boolean mIsEdit = false;
    private long mContactId = -1L;
    private long mRawContactId = -1L;
    private boolean mNameExpanded = false;
    private boolean mMoreExpanded = false;
    private boolean mPhotoChanged = false;
    private boolean mPhotoRemoved = false;
    private byte[] mPhotoBytes = null;
    private Bitmap mPhotoBmp = null;
    private Bitmap mPersonIconBmp = null;
    private String mInitialSnapshot = "";
    private int mEventType = Event.TYPE_BIRTHDAY;

    private Typeface mBold, mNorm;
    private ScrollView mScroll;
    private View mTopDivider;
    private ImageView mCloseBtn, mNameChevron, mMoreChevron;
    private TextView mTitleView, mSavePill, mPhotoBtn, mRemovePhotoBtn, mStorageChip;
    private ContactPhotoView mAvatarView;
    private LinearLayout mExtraNameBox, mMoreFieldsBox, mPhonesContainer, mEmailsContainer;
    private LinearLayout mAddPhonePill, mAddEmailPill, mMoreToggleRow;
    private TextView mAddPhoneTxt, mAddEmailTxt, mEventLabelTxt;
    private LinearLayout mEventLabelPill;

    private OutlinedField mFirstField, mLastField, mPrefixField, mMiddleField, mSuffixField, mNickField;
    private OutlinedField mPhoneticFirstField, mPhoneticLastField;
    private OutlinedField mCompanyField, mTitleField;
    private OutlinedField mAddressField, mEventField, mNotesField;

    private final List<OutlinedField> mAllFields = new ArrayList<OutlinedField>();
    private final List<TypedRow> mPhoneRows = new ArrayList<TypedRow>();
    private final List<TypedRow> mEmailRows = new ArrayList<TypedRow>();

    private static final class TypedRow {
        LinearLayout root;
        OutlinedField field;
        LinearLayout labelPill;
        TextView labelText;
        ImageView removeBtn;
        int type;
        boolean isPhone;
    }

    private final class OutlinedField {
        LinearLayout wrap;
        FrameLayout box;
        TextView caption;
        EditText input;
        M3RoundedBg bg;
        boolean focused;
        String hintText;

        OutlinedField(String hint, int inputType, boolean multiLine) {
            hintText = hint;
            wrap = new LinearLayout(ContactEditorActivity.this);
            wrap.setOrientation(LinearLayout.VERTICAL);

            caption = new TextView(ContactEditorActivity.this);
            caption.setText(hint);
            caption.setTypeface(mBold);
            caption.setTextSize(TypedValue.COMPLEX_UNIT_PX, 7.6f);
            caption.setIncludeFontPadding(false);
            caption.setPadding(8, 0, 4, 2);
            caption.setVisibility(View.GONE);
            wrap.addView(caption);

            box = new FrameLayout(ContactEditorActivity.this);
            bg = new M3RoundedBg(WINDOW, 9f);
            bg.setStroke(OUTLINE, 1f);
            box.setBackground(bg);

            input = new EditText(ContactEditorActivity.this);
            input.setBackground(null);
            input.setHint(hint);
            input.setHintTextColor(HINT);
            input.setTextColor(INK);
            input.setTypeface(mNorm);
            input.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
            input.setPadding(9, multiLine ? 7 : 6, 9, multiLine ? 7 : 6);
            input.setInputType(inputType);
            if (multiLine) {
                input.setSingleLine(false);
                input.setMinLines(2);
                input.setMaxLines(4);
                input.setGravity(Gravity.TOP | Gravity.LEFT);
            } else {
                input.setSingleLine(true);
            }
            input.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    focused = hasFocus;
                    updateStyle();
                    if (hasFocus && mScroll != null) {
                        mScroll.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (input.hasFocus()) {
                                    android.graphics.Rect r = new android.graphics.Rect(0, 0, box.getWidth(), box.getHeight() + 14);
                                    box.requestRectangleOnScreen(r, false);
                                }
                            }
                        }, 180L);
                    }
                }
            });
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                    updateCaptionVisibility();
                    if (OutlinedField.this == mFirstField && mPhotoBmp == null) updateAvatarPreview();
                }
                @Override public void afterTextChanged(Editable s) {}
            });

            box.addView(input, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    multiLine ? ViewGroup.LayoutParams.WRAP_CONTENT : 30));
            wrap.addView(box, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mAllFields.add(this);
        }

        void updateCaptionVisibility() {
            boolean show = focused || input.getText().length() > 0;
            caption.setVisibility(show ? View.VISIBLE : View.GONE);
            caption.setTextColor(focused ? mAccent : INK2);
        }

        void updateStyle() {
            bg.setFill(focused ? 0xFF17151D : WINDOW);
            bg.setStroke(focused ? mAccent : OUTLINE, focused ? 1.5f : 1f);
            updateCaptionVisibility();
        }

        String text() {
            return input.getText() != null ? input.getText().toString().trim() : "";
        }

        void setText(String s) {
            input.setText(s != null ? s : "");
            updateCaptionVisibility();
        }
    }

    private final BroadcastReceiver mThemeRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadTheme(i);
            applyTheme();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBold = Typeface.create("sans-serif", Typeface.BOLD);
        mNorm = Typeface.create("sans-serif", Typeface.NORMAL);
        mPersonIconBmp = BitmapFactory.decodeResource(getResources(), R.drawable.ic_person);
        loadTheme(null);
        buildUi();
        populateFromIntent(getIntent());
        applyTheme();
        mInitialSnapshot = takeSnapshot();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReg) { registerReceiver(mThemeRx, new IntentFilter(ACTION_THEME)); mReg = true; }
        loadTheme(null);
        applyTheme();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mReg) { try { unregisterReceiver(mThemeRx); } catch (IllegalArgumentException ignored) {} mReg = false; }
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    @Override
    public void onBackPressed() {
        handleClose();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK_PHOTO && res == RESULT_OK && data != null && data.getData() != null) {
            loadPickedPhoto(data.getData());
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(WINDOW);
        root.setPadding(0, statusBarPx(), 0, 0);
        root.setFocusableInTouchMode(true);
        root.requestFocus();

        // Top App Bar: Close (X), Title, filled accent Save pill
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(6, 5, 8, 5);
        topBar.setBackgroundColor(WINDOW);

        mCloseBtn = new ImageView(this);
        mCloseBtn.setImageResource(R.drawable.ic_close);
        mCloseBtn.setPadding(5, 5, 5, 5);
        mCloseBtn.setBackground(ovalSel(0x00000000, PILL_PRS));
        attachPressScale(mCloseBtn, 0.88f);
        mCloseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { handleClose(); }
        });
        topBar.addView(mCloseBtn, new LinearLayout.LayoutParams(26, 26));

        mTitleView = new TextView(this);
        mTitleView.setText("Create contact");
        mTitleView.setTypeface(mBold);
        mTitleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        mTitleView.setTextColor(INK);
        mTitleView.setSingleLine(true);
        mTitleView.setPadding(6, 0, 4, 0);
        topBar.addView(mTitleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mSavePill = new TextView(this);
        mSavePill.setText("Save");
        mSavePill.setTypeface(mBold);
        mSavePill.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        mSavePill.setGravity(Gravity.CENTER);
        mSavePill.setPadding(12, 5, 12, 5);
        attachPressScale(mSavePill, 0.92f);
        mSavePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveContact(); }
        });
        topBar.addView(mSavePill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 25));
        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 36));

        mTopDivider = new View(this);
        mTopDivider.setBackgroundColor(0xFF252230);
        mTopDivider.setAlpha(0f);
        root.addView(mTopDivider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Scrollable form body
        mScroll = new ScrollView(this) {
            @Override protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                mTopDivider.setAlpha(t > 4 ? 1f : 0f);
            }
        };
        mScroll.setVerticalScrollBarEnabled(false);
        mScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(8, 4, 8, 56);

        // 1. Photo Header
        LinearLayout photoHeader = new LinearLayout(this);
        photoHeader.setOrientation(LinearLayout.VERTICAL);
        photoHeader.setGravity(Gravity.CENTER_HORIZONTAL);
        photoHeader.setPadding(0, 4, 0, 10);

        mAvatarView = new ContactPhotoView(this);
        attachPressScale(mAvatarView, 0.93f);
        mAvatarView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPhotoActions(); }
        });
        photoHeader.addView(mAvatarView, new LinearLayout.LayoutParams(58, 58));

        LinearLayout photoBtns = new LinearLayout(this);
        photoBtns.setOrientation(LinearLayout.HORIZONTAL);
        photoBtns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pblp.topMargin = 7;

        LinearLayout addPicPill = new LinearLayout(this);
        addPicPill.setOrientation(LinearLayout.HORIZONTAL);
        addPicPill.setGravity(Gravity.CENTER);
        addPicPill.setPadding(10, 4, 10, 4);
        addPicPill.setBackground(pillSel(PILL, PILL_PRS, 12f));
        attachPressScale(addPicPill, 0.93f);
        ImageView camIc = new ImageView(this);
        camIc.setImageResource(R.drawable.ic_photo_camera);
        camIc.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        addPicPill.addView(camIc, new LinearLayout.LayoutParams(12, 12));
        mPhotoBtn = new TextView(this);
        mPhotoBtn.setText("  Add picture");
        mPhotoBtn.setTypeface(mBold);
        mPhotoBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
        mPhotoBtn.setTextColor(INK);
        mPhotoBtn.setIncludeFontPadding(false);
        addPicPill.addView(mPhotoBtn);
        addPicPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickPhoto(); }
        });
        photoBtns.addView(addPicPill);

        mRemovePhotoBtn = new TextView(this);
        mRemovePhotoBtn.setText("Remove");
        mRemovePhotoBtn.setTypeface(mBold);
        mRemovePhotoBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        mRemovePhotoBtn.setTextColor(DANGER);
        mRemovePhotoBtn.setPadding(9, 4, 9, 4);
        mRemovePhotoBtn.setBackground(pillSel(0x00000000, PILL_PRS, 12f));
        mRemovePhotoBtn.setVisibility(View.GONE);
        mRemovePhotoBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { removePhoto(); }
        });
        LinearLayout.LayoutParams rpl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rpl.leftMargin = 5;
        photoBtns.addView(mRemovePhotoBtn, rpl);
        photoHeader.addView(photoBtns, pblp);

        mStorageChip = new TextView(this);
        mStorageChip.setText("Saving to: " + ContactsPrefs.defaultStorageLabel(ContactsPrefs.defaultStorage(this)));
        mStorageChip.setTypeface(mBold);
        mStorageChip.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.2f);
        mStorageChip.setTextColor(INK2);
        mStorageChip.setPadding(9, 3, 9, 3);
        mStorageChip.setBackground(pillSel(CARD, PILL_PRS, 10f));
        mStorageChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showStorageChoiceDialog(); }
        });
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.topMargin = 5;
        photoHeader.addView(mStorageChip, sclp);

        form.addView(photoHeader);

        // 2. Name Section (First / Last + expandable Prefix / Middle / Suffix / Nickname)
        LinearLayout nameSec = makeSection(R.drawable.ic_person);
        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.setGravity(Gravity.BOTTOM);
        mFirstField = new OutlinedField("First name",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_VARIATION_PERSON_NAME, false);
        firstRow.addView(mFirstField.wrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mNameChevron = new ImageView(this);
        mNameChevron.setImageResource(R.drawable.ic_expand_more);
        mNameChevron.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mNameChevron.setPadding(5, 5, 5, 5);
        mNameChevron.setBackground(ovalSel(0x00000000, PILL_PRS));
        mNameChevron.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleExtraName(!mNameExpanded, true); }
        });
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(24, 24);
        chLp.leftMargin = 3;
        chLp.bottomMargin = 3;
        firstRow.addView(mNameChevron, chLp);
        nameSec.addView(firstRow);

        mLastField = new OutlinedField("Last name",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_VARIATION_PERSON_NAME, false);
        addSpaced(nameSec, mLastField.wrap, 6);

        mPhoneticFirstField = new OutlinedField("Phonetic first",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        mPhoneticLastField = new OutlinedField("Phonetic last",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        boolean alwaysPhonetic = ContactsPrefs.phoneticMode(this) == ContactsPrefs.PHONETIC_ALWAYS;
        if (alwaysPhonetic) {
            addSpaced(nameSec, mPhoneticFirstField.wrap, 6);
            addSpaced(nameSec, mPhoneticLastField.wrap, 6);
        }

        mExtraNameBox = new LinearLayout(this);
        mExtraNameBox.setOrientation(LinearLayout.VERTICAL);
        mExtraNameBox.setVisibility(View.GONE);
        mPrefixField = new OutlinedField("Prefix", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        mMiddleField = new OutlinedField("Middle name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        mSuffixField = new OutlinedField("Suffix", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        mNickField = new OutlinedField("Nickname", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        addSpaced(mExtraNameBox, mPrefixField.wrap, 6);
        addSpaced(mExtraNameBox, mMiddleField.wrap, 6);
        addSpaced(mExtraNameBox, mSuffixField.wrap, 6);
        addSpaced(mExtraNameBox, mNickField.wrap, 6);
        if (!alwaysPhonetic) {
            addSpaced(mExtraNameBox, mPhoneticFirstField.wrap, 6);
            addSpaced(mExtraNameBox, mPhoneticLastField.wrap, 6);
        }
        nameSec.addView(mExtraNameBox);
        form.addView(wrapSectionRow(nameSec, 0));

        // 3. Company & Title
        LinearLayout orgSec = makeSection(R.drawable.ic_business);
        mCompanyField = new OutlinedField("Company", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        mTitleField = new OutlinedField("Title", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        orgSec.addView(mCompanyField.wrap);
        addSpaced(orgSec, mTitleField.wrap, 6);
        form.addView(wrapSectionRow(orgSec, 10));

        // 4. Phone Numbers (repeatable + label selector)
        LinearLayout phoneSec = makeSection(R.drawable.ic_phone);
        mPhonesContainer = new LinearLayout(this);
        mPhonesContainer.setOrientation(LinearLayout.VERTICAL);
        phoneSec.addView(mPhonesContainer);
        mAddPhonePill = makeAddRowPill("Add phone", new View.OnClickListener() {
            @Override public void onClick(View v) {
                TypedRow row = addPhoneRow("", Phone.TYPE_MOBILE, true);
                row.field.input.requestFocus();
            }
        });
        mAddPhoneTxt = (TextView) mAddPhonePill.getChildAt(1);
        addSpaced(phoneSec, mAddPhonePill, 6);
        form.addView(wrapSectionRow(phoneSec, 10));

        // 5. Emails (repeatable + label selector)
        LinearLayout emailSec = makeSection(R.drawable.ic_mail);
        mEmailsContainer = new LinearLayout(this);
        mEmailsContainer.setOrientation(LinearLayout.VERTICAL);
        emailSec.addView(mEmailsContainer);
        mAddEmailPill = makeAddRowPill("Add email", new View.OnClickListener() {
            @Override public void onClick(View v) {
                TypedRow row = addEmailRow("", Email.TYPE_HOME, true);
                row.field.input.requestFocus();
            }
        });
        mAddEmailTxt = (TextView) mAddEmailPill.getChildAt(1);
        addSpaced(emailSec, mAddEmailPill, 6);
        form.addView(wrapSectionRow(emailSec, 10));

        // 6. Collapsible "More fields" (Address, Birthday/Date, Notes)
        mMoreToggleRow = new LinearLayout(this);
        mMoreToggleRow.setOrientation(LinearLayout.HORIZONTAL);
        mMoreToggleRow.setGravity(Gravity.CENTER_VERTICAL);
        mMoreToggleRow.setPadding(10, 8, 10, 8);
        mMoreToggleRow.setBackground(pillSel(CARD, PILL_PRS, 12f));
        attachPressScale(mMoreToggleRow, 0.96f);
        mMoreToggleRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMoreFields(!mMoreExpanded, true); }
        });
        TextView moreLbl = new TextView(this);
        moreLbl.setText("More fields");
        moreLbl.setTypeface(mBold);
        moreLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.2f);
        moreLbl.setTextColor(INK2);
        mMoreToggleRow.addView(moreLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mMoreChevron = new ImageView(this);
        mMoreChevron.setImageResource(R.drawable.ic_expand_more);
        mMoreChevron.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        mMoreToggleRow.addView(mMoreChevron, new LinearLayout.LayoutParams(15, 15));
        addSpaced(form, mMoreToggleRow, 12);

        mMoreFieldsBox = new LinearLayout(this);
        mMoreFieldsBox.setOrientation(LinearLayout.VERTICAL);
        mMoreFieldsBox.setVisibility(View.GONE);

        LinearLayout addrSec = makeSection(R.drawable.ic_location);
        mAddressField = new OutlinedField("Address",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_MULTI_LINE, true);
        addrSec.addView(mAddressField.wrap);
        mMoreFieldsBox.addView(wrapSectionRow(addrSec, 8));

        LinearLayout evSec = makeSection(R.drawable.ic_event);
        mEventField = new OutlinedField("Significant date (YYYY-MM-DD)", InputType.TYPE_CLASS_DATETIME, false);
        evSec.addView(mEventField.wrap);
        LinearLayout evRow = new LinearLayout(this);
        evRow.setOrientation(LinearLayout.HORIZONTAL);
        evRow.setGravity(Gravity.CENTER_VERTICAL);
        mEventLabelPill = makeLabelChip(eventLabel(mEventType));
        mEventLabelTxt = (TextView) mEventLabelPill.getChildAt(0);
        mEventLabelPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showEventTypeDialog(); }
        });
        evRow.addView(mEventLabelPill);
        TextView pickDate = new TextView(this);
        pickDate.setText("Pick date");
        pickDate.setTypeface(mBold);
        pickDate.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        pickDate.setTextColor(INK);
        pickDate.setBackground(pillSel(PILL, PILL_PRS, 10f));
        pickDate.setPadding(8, 3, 8, 3);
        pickDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openDatePicker(); }
        });
        LinearLayout.LayoutParams pdl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pdl.leftMargin = 6;
        evRow.addView(pickDate, pdl);
        addSpaced(evSec, evRow, 4);
        mMoreFieldsBox.addView(wrapSectionRow(evSec, 10));

        LinearLayout noteSec = makeSection(R.drawable.ic_notes);
        mNotesField = new OutlinedField("Notes",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE, true);
        noteSec.addView(mNotesField.wrap);
        mMoreFieldsBox.addView(wrapSectionRow(noteSec, 10));

        form.addView(mMoreFieldsBox);

        mScroll.addView(form);
        root.addView(mScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private LinearLayout makeSection(int iconRes) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setTag(Integer.valueOf(iconRes));
        return col;
    }

    private LinearLayout wrapSectionRow(LinearLayout fieldsCol, int topMargin) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        ImageView ic = new ImageView(this);
        Object tag = fieldsCol.getTag();
        if (tag instanceof Integer) ic.setImageResource((Integer) tag);
        ic.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        ic.setPadding(1, 7, 1, 1);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(15, 22);
        ilp.rightMargin = 6;
        row.addView(ic, ilp);
        row.addView(fieldsCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = topMargin;
        row.setLayoutParams(rlp);
        return row;
    }

    private LinearLayout makeAddRowPill(String text, View.OnClickListener click) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.HORIZONTAL);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(9, 4, 11, 4);
        p.setBackground(pillSel(CARD, PILL_PRS, 12f));
        attachPressScale(p, 0.94f);
        ImageView plus = new ImageView(this);
        plus.setImageResource(R.drawable.ic_add);
        p.addView(plus, new LinearLayout.LayoutParams(12, 12));
        TextView tv = new TextView(this);
        tv.setText("  " + text);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
        tv.setIncludeFontPadding(false);
        p.addView(tv);
        p.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 24);
        p.setLayoutParams(lp);
        return p;
    }

    private LinearLayout makeLabelChip(String text) {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(pillSel(PILL, PILL_PRS, 10f));
        chip.setPadding(8, 3, 6, 3);
        attachPressScale(chip, 0.93f);
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.6f);
        tv.setTextColor(INK2);
        tv.setIncludeFontPadding(false);
        chip.addView(tv);
        ImageView ar = new ImageView(this);
        ar.setImageResource(R.drawable.ic_expand_more);
        ar.setColorFilter(INK2, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(10, 10);
        alp.leftMargin = 3;
        chip.addView(ar, alp);
        return chip;
    }

    private TypedRow addPhoneRow(String number, int type, boolean animate) {
        final TypedRow r = new TypedRow();
        r.isPhone = true;
        r.type = type;
        r.root = new LinearLayout(this);
        r.root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout inputLine = new LinearLayout(this);
        inputLine.setOrientation(LinearLayout.HORIZONTAL);
        inputLine.setGravity(Gravity.CENTER_VERTICAL);

        r.field = new OutlinedField("Phone", InputType.TYPE_CLASS_PHONE, false);
        r.field.setText(number);
        inputLine.addView(r.field.wrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        r.removeBtn = new ImageView(this);
        r.removeBtn.setImageResource(R.drawable.ic_close);
        r.removeBtn.setColorFilter(HINT, PorterDuff.Mode.SRC_IN);
        r.removeBtn.setPadding(5, 5, 5, 5);
        r.removeBtn.setBackground(ovalSel(0x00000000, PILL_PRS));
        r.removeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { removeTypedRow(r); }
        });
        LinearLayout.LayoutParams rml = new LinearLayout.LayoutParams(22, 22);
        rml.leftMargin = 3;
        inputLine.addView(r.removeBtn, rml);
        r.root.addView(inputLine);

        LinearLayout lblLine = new LinearLayout(this);
        lblLine.setOrientation(LinearLayout.HORIZONTAL);
        r.labelPill = makeLabelChip(phoneLabel(type));
        r.labelText = (TextView) r.labelPill.getChildAt(0);
        r.labelPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTypeDialog(r); }
        });
        lblLine.addView(r.labelPill);
        addSpaced(r.root, lblLine, 4);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!mPhoneRows.isEmpty()) rlp.topMargin = 7;
        mPhoneRows.add(r);
        mPhonesContainer.addView(r.root, rlp);
        r.field.updateStyle();
        updateRemoveButtons(mPhoneRows);
        if (animate && animMs(160L) > 0L) {
            r.root.setAlpha(0f);
            r.root.setTranslationY(-6f);
            r.root.animate().alpha(1f).translationY(0f).setDuration(animMs(160L))
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
        }
        return r;
    }

    private TypedRow addEmailRow(String addr, int type, boolean animate) {
        final TypedRow r = new TypedRow();
        r.isPhone = false;
        r.type = type;
        r.root = new LinearLayout(this);
        r.root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout inputLine = new LinearLayout(this);
        inputLine.setOrientation(LinearLayout.HORIZONTAL);
        inputLine.setGravity(Gravity.CENTER_VERTICAL);

        r.field = new OutlinedField("Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, false);
        r.field.setText(addr);
        inputLine.addView(r.field.wrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        r.removeBtn = new ImageView(this);
        r.removeBtn.setImageResource(R.drawable.ic_close);
        r.removeBtn.setColorFilter(HINT, PorterDuff.Mode.SRC_IN);
        r.removeBtn.setPadding(5, 5, 5, 5);
        r.removeBtn.setBackground(ovalSel(0x00000000, PILL_PRS));
        r.removeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { removeTypedRow(r); }
        });
        LinearLayout.LayoutParams rml = new LinearLayout.LayoutParams(22, 22);
        rml.leftMargin = 3;
        inputLine.addView(r.removeBtn, rml);
        r.root.addView(inputLine);

        LinearLayout lblLine = new LinearLayout(this);
        lblLine.setOrientation(LinearLayout.HORIZONTAL);
        r.labelPill = makeLabelChip(emailLabel(type));
        r.labelText = (TextView) r.labelPill.getChildAt(0);
        r.labelPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTypeDialog(r); }
        });
        lblLine.addView(r.labelPill);
        addSpaced(r.root, lblLine, 4);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!mEmailRows.isEmpty()) rlp.topMargin = 7;
        mEmailRows.add(r);
        mEmailsContainer.addView(r.root, rlp);
        r.field.updateStyle();
        updateRemoveButtons(mEmailRows);
        if (animate && animMs(160L) > 0L) {
            r.root.setAlpha(0f);
            r.root.setTranslationY(-6f);
            r.root.animate().alpha(1f).translationY(0f).setDuration(animMs(160L))
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
        }
        return r;
    }

    private void removeTypedRow(TypedRow r) {
        List<TypedRow> list = r.isPhone ? mPhoneRows : mEmailRows;
        LinearLayout container = r.isPhone ? mPhonesContainer : mEmailsContainer;
        if (list.size() <= 1) {
            r.field.setText("");
            return;
        }
        mAllFields.remove(r.field);
        list.remove(r);
        container.removeView(r.root);
        if (!list.isEmpty()) {
            LinearLayout.LayoutParams firstLp = (LinearLayout.LayoutParams) list.get(0).root.getLayoutParams();
            firstLp.topMargin = 0;
            list.get(0).root.setLayoutParams(firstLp);
        }
        updateRemoveButtons(list);
    }

    private void updateRemoveButtons(List<TypedRow> list) {
        int vis = list.size() > 1 ? View.VISIBLE : View.GONE;
        for (TypedRow r : list) r.removeBtn.setVisibility(vis);
    }

    private void toggleExtraName(boolean expand, boolean animate) {
        mNameExpanded = expand;
        mNameChevron.setImageResource(expand ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        mExtraNameBox.setVisibility(expand ? View.VISIBLE : View.GONE);
        if (expand && animate && animMs(160L) > 0L) {
            mExtraNameBox.setAlpha(0f);
            mExtraNameBox.animate().alpha(1f).setDuration(animMs(160L)).start();
        }
    }

    private void toggleMoreFields(boolean expand, boolean animate) {
        mMoreExpanded = expand;
        mMoreChevron.setImageResource(expand ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        mMoreFieldsBox.setVisibility(expand ? View.VISIBLE : View.GONE);
        if (expand && animate) {
            if (animMs(180L) > 0L) {
                mMoreFieldsBox.setAlpha(0f);
                mMoreFieldsBox.animate().alpha(1f).setDuration(animMs(180L)).start();
            }
            mScroll.post(new Runnable() {
                @Override public void run() { mScroll.smoothScrollBy(0, 90); }
            });
        }
    }

    private void populateFromIntent(Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        Uri data = intent != null ? intent.getData() : null;

        // Check if editing an existing contact URI
        if (data != null && (Intent.ACTION_EDIT.equals(action) || Intent.ACTION_INSERT_OR_EDIT.equals(action))) {
            if ("content".equals(data.getScheme())) {
                String type = null;
                try { type = getContentResolver().getType(data); } catch (Throwable ignored) {}
                boolean isItem = (type != null && type.startsWith("vnd.android.cursor.item/"))
                        || data.toString().contains("/contacts/") || data.toString().contains("/raw_contacts/");
                if (isItem && !data.toString().endsWith("/contacts") && !data.toString().endsWith("/raw_contacts")) {
                    resolveAndLoadContact(data);
                }
            }
        }

        mTitleView.setText(mIsEdit ? "Edit contact" : "Create contact");

        // Always honor incoming Insert extras (creates pre-filled fields or appends to existing contact!)
        if (intent != null) {
            String extraName = intent.getStringExtra(Insert.NAME);
            if (!mIsEdit && notEmpty(extraName)) {
                String[] parts = extraName.trim().split("\\s+", 2);
                mFirstField.setText(parts[0]);
                if (parts.length > 1) mLastField.setText(parts[1]);
            }
            String extraCompany = intent.getStringExtra(Insert.COMPANY);
            if (notEmpty(extraCompany) && mCompanyField.text().length() == 0) mCompanyField.setText(extraCompany);
            String extraTitle = intent.getStringExtra(Insert.JOB_TITLE);
            if (notEmpty(extraTitle) && mTitleField.text().length() == 0) mTitleField.setText(extraTitle);
            String extraPostal = intent.getStringExtra(Insert.POSTAL);
            if (notEmpty(extraPostal) && mAddressField.text().length() == 0) {
                mAddressField.setText(extraPostal);
                toggleMoreFields(true, false);
            }
            String extraNotes = intent.getStringExtra(Insert.NOTES);
            if (notEmpty(extraNotes) && mNotesField.text().length() == 0) {
                mNotesField.setText(extraNotes);
                toggleMoreFields(true, false);
            }

            appendExtraPhone(intent.getStringExtra(Insert.PHONE), intent.getIntExtra(Insert.PHONE_TYPE, Phone.TYPE_MOBILE));
            appendExtraPhone(intent.getStringExtra(Insert.SECONDARY_PHONE), intent.getIntExtra(Insert.SECONDARY_PHONE_TYPE, Phone.TYPE_HOME));
            appendExtraPhone(intent.getStringExtra(Insert.TERTIARY_PHONE), intent.getIntExtra(Insert.TERTIARY_PHONE_TYPE, Phone.TYPE_WORK));

            appendExtraEmail(intent.getStringExtra(Insert.EMAIL), intent.getIntExtra(Insert.EMAIL_TYPE, Email.TYPE_HOME));
            appendExtraEmail(intent.getStringExtra(Insert.SECONDARY_EMAIL), intent.getIntExtra(Insert.SECONDARY_EMAIL_TYPE, Email.TYPE_WORK));
        }

        if (mPhoneRows.isEmpty()) addPhoneRow("", Phone.TYPE_MOBILE, false);
        if (mEmailRows.isEmpty()) addEmailRow("", Email.TYPE_HOME, false);
        updateAvatarPreview();
    }

    private void appendExtraPhone(String num, int type) {
        if (!notEmpty(num)) return;
        String t = num.trim();
        for (TypedRow r : mPhoneRows) {
            if (r.field.text().equals(t)) return;
        }
        addPhoneRow(t, normalizePhoneType(type), false);
    }

    private void appendExtraEmail(String addr, int type) {
        if (!notEmpty(addr)) return;
        String t = addr.trim();
        for (TypedRow r : mEmailRows) {
            if (r.field.text().equalsIgnoreCase(t)) return;
        }
        addEmailRow(t, normalizeEmailType(type), false);
    }

    private void resolveAndLoadContact(Uri uri) {
        ContentResolver cr = getContentResolver();
        String s = uri.toString();
        if (s.contains("/raw_contacts/")) {
            try {
                mRawContactId = ContentUris.parseId(uri);
                Cursor rc = cr.query(RawContacts.CONTENT_URI,
                        new String[] { RawContacts.CONTACT_ID },
                        RawContacts._ID + "=?", new String[] { String.valueOf(mRawContactId) }, null);
                if (rc != null) {
                    if (rc.moveToFirst()) mContactId = rc.getLong(0);
                    rc.close();
                }
            } catch (Throwable ignored) {}
        } else {
            try {
                Uri resolved = ContactsContract.Contacts.lookupContact(cr, uri);
                if (resolved != null) mContactId = ContentUris.parseId(resolved);
                else mContactId = ContentUris.parseId(uri);
            } catch (Throwable ignored) {}
            if (mContactId > 0L) {
                Cursor rc = null;
                try {
                    rc = cr.query(RawContacts.CONTENT_URI,
                            new String[] { RawContacts._ID },
                            RawContacts.CONTACT_ID + "=? AND " + RawContacts.DELETED + "=0",
                            new String[] { String.valueOf(mContactId) }, null);
                    if (rc != null && rc.moveToFirst()) mRawContactId = rc.getLong(0);
                } catch (Throwable ignored) {} finally { if (rc != null) rc.close(); }
            }
        }
        if (mContactId <= 0L && mRawContactId <= 0L) return;
        mIsEdit = true;

        String sel = mRawContactId > 0L ? (Data.RAW_CONTACT_ID + "=?") : (Data.CONTACT_ID + "=?");
        String[] args = { String.valueOf(mRawContactId > 0L ? mRawContactId : mContactId) };
        Cursor c = null;
        boolean hasExtraName = false;
        boolean hasMore = false;
        try {
            c = cr.query(Data.CONTENT_URI, new String[] {
                    Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.DATA5, Data.DATA6, Data.DATA7, Data.DATA9, Data.DATA15
            }, sel, args, Data._ID + " ASC");
            if (c != null) {
                while (c.moveToNext()) {
                    String mime = c.getString(0);
                    if (StructuredName.CONTENT_ITEM_TYPE.equals(mime)) {
                        String given = safe(c.getString(2));
                        String family = safe(c.getString(3));
                        String prefix = safe(c.getString(4));
                        String middle = safe(c.getString(5));
                        String suffix = safe(c.getString(6));
                        String phFirst = safe(c.getString(7));
                        String phLast = safe(c.getString(8));
                        if (given.length() == 0 && family.length() == 0 && notEmpty(c.getString(1))) {
                            String[] parts = c.getString(1).trim().split("\\s+", 2);
                            given = parts[0];
                            if (parts.length > 1) family = parts[1];
                        }
                        mFirstField.setText(given);
                        mLastField.setText(family);
                        mPrefixField.setText(prefix);
                        mMiddleField.setText(middle);
                        mSuffixField.setText(suffix);
                        mPhoneticFirstField.setText(phFirst);
                        mPhoneticLastField.setText(phLast);
                        if (prefix.length() > 0 || middle.length() > 0 || suffix.length() > 0
                                || phFirst.length() > 0 || phLast.length() > 0) hasExtraName = true;
                    } else if (Nickname.CONTENT_ITEM_TYPE.equals(mime)) {
                        String nick = safe(c.getString(1));
                        if (nick.length() > 0) { mNickField.setText(nick); hasExtraName = true; }
                    } else if (Organization.CONTENT_ITEM_TYPE.equals(mime)) {
                        mCompanyField.setText(safe(c.getString(1)));
                        mTitleField.setText(safe(c.getString(4)));
                    } else if (Phone.CONTENT_ITEM_TYPE.equals(mime)) {
                        String num = safe(c.getString(1));
                        if (num.length() > 0) addPhoneRow(num, normalizePhoneType(c.getInt(2)), false);
                    } else if (Email.CONTENT_ITEM_TYPE.equals(mime)) {
                        String em = safe(c.getString(1));
                        if (em.length() > 0) addEmailRow(em, normalizeEmailType(c.getInt(2)), false);
                    } else if (StructuredPostal.CONTENT_ITEM_TYPE.equals(mime)) {
                        String addr = safe(c.getString(1));
                        if (addr.length() > 0) { mAddressField.setText(addr); hasMore = true; }
                    } else if (Event.CONTENT_ITEM_TYPE.equals(mime)) {
                        String dt = safe(c.getString(1));
                        if (dt.length() > 0) {
                            mEventField.setText(dt);
                            mEventType = normalizeEventType(c.getInt(2));
                            mEventLabelTxt.setText(eventLabel(mEventType));
                            hasMore = true;
                        }
                    } else if (Note.CONTENT_ITEM_TYPE.equals(mime)) {
                        String nt = safe(c.getString(1));
                        if (nt.length() > 0) { mNotesField.setText(nt); hasMore = true; }
                    } else if (Photo.CONTENT_ITEM_TYPE.equals(mime)) {
                        byte[] blob = c.getBlob(9);
                        if (blob != null && blob.length > 0) {
                            mPhotoBytes = blob;
                            mPhotoBmp = BitmapFactory.decodeByteArray(blob, 0, blob.length);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {} finally { if (c != null) c.close(); }

        if (hasExtraName) toggleExtraName(true, false);
        if (hasMore) toggleMoreFields(true, false);
    }

    private void saveContact() {
        String first = mFirstField.text();
        String last = mLastField.text();
        String prefix = mPrefixField.text();
        String middle = mMiddleField.text();
        String suffix = mSuffixField.text();
        String phFirst = mPhoneticFirstField.text();
        String phLast = mPhoneticLastField.text();
        String nick = mNickField.text();
        String company = mCompanyField.text();
        String title = mTitleField.text();
        String addr = mAddressField.text();
        String eventDate = mEventField.text();
        String notes = mNotesField.text();

        List<TypedRow> validPhones = new ArrayList<TypedRow>();
        for (TypedRow r : mPhoneRows) if (r.field.text().length() > 0) validPhones.add(r);
        List<TypedRow> validEmails = new ArrayList<TypedRow>();
        for (TypedRow r : mEmailRows) if (r.field.text().length() > 0) validEmails.add(r);

        boolean hasName = first.length() > 0 || last.length() > 0 || prefix.length() > 0
                || middle.length() > 0 || suffix.length() > 0 || nick.length() > 0;
        if (!hasName && company.length() == 0 && validPhones.isEmpty() && validEmails.isEmpty()) {
            toast("Add a name or phone number");
            return;
        }

        ArrayList<ContentProviderOperation> ops = new ArrayList<ContentProviderOperation>();
        int rawIdx = 0;
        boolean editingRaw = (mIsEdit && mRawContactId > 0L);

        if (editingRaw) {
            // In-place update: preserve RawContact ID, Contact ID, Starred & Speed Dial links!
            String[] managedMimes = {
                    StructuredName.CONTENT_ITEM_TYPE, Nickname.CONTENT_ITEM_TYPE,
                    Organization.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE,
                    Email.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE,
                    Event.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE
            };
            for (String m : managedMimes) {
                ops.add(ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection(Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?",
                                new String[] { String.valueOf(mRawContactId), m })
                        .build());
            }
            if (mPhotoChanged || mPhotoRemoved) {
                ops.add(ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection(Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?",
                                new String[] { String.valueOf(mRawContactId), Photo.CONTENT_ITEM_TYPE })
                        .build());
            }
        } else {
            rawIdx = ops.size();
            ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_TYPE, null)
                    .withValue(RawContacts.ACCOUNT_NAME, null)
                    .build());
        }

        if (prefix.length() > 0 || first.length() > 0 || middle.length() > 0 || last.length() > 0 || suffix.length() > 0
                || phFirst.length() > 0 || phLast.length() > 0) {
            ContentProviderOperation.Builder b = newDataInsert(editingRaw, rawIdx, StructuredName.CONTENT_ITEM_TYPE);
            if (prefix.length() > 0) b.withValue(StructuredName.PREFIX, prefix);
            if (first.length() > 0) b.withValue(StructuredName.GIVEN_NAME, first);
            if (middle.length() > 0) b.withValue(StructuredName.MIDDLE_NAME, middle);
            if (last.length() > 0) b.withValue(StructuredName.FAMILY_NAME, last);
            if (suffix.length() > 0) b.withValue(StructuredName.SUFFIX, suffix);
            if (phFirst.length() > 0) b.withValue(StructuredName.PHONETIC_GIVEN_NAME, phFirst);
            if (phLast.length() > 0) b.withValue(StructuredName.PHONETIC_FAMILY_NAME, phLast);
            ops.add(b.build());
        }
        if (nick.length() > 0) {
            ops.add(newDataInsert(editingRaw, rawIdx, Nickname.CONTENT_ITEM_TYPE)
                    .withValue(Nickname.NAME, nick)
                    .withValue(Nickname.TYPE, Nickname.TYPE_DEFAULT)
                    .build());
        }
        if (company.length() > 0 || title.length() > 0) {
            ContentProviderOperation.Builder b = newDataInsert(editingRaw, rawIdx, Organization.CONTENT_ITEM_TYPE)
                    .withValue(Organization.TYPE, Organization.TYPE_WORK);
            if (company.length() > 0) b.withValue(Organization.COMPANY, company);
            if (title.length() > 0) b.withValue(Organization.TITLE, title);
            ops.add(b.build());
        }
        for (TypedRow r : validPhones) {
            ops.add(newDataInsert(editingRaw, rawIdx, Phone.CONTENT_ITEM_TYPE)
                    .withValue(Phone.NUMBER, r.field.text())
                    .withValue(Phone.TYPE, r.type)
                    .build());
        }
        for (TypedRow r : validEmails) {
            ops.add(newDataInsert(editingRaw, rawIdx, Email.CONTENT_ITEM_TYPE)
                    .withValue(Email.ADDRESS, r.field.text())
                    .withValue(Email.TYPE, r.type)
                    .build());
        }
        if (addr.length() > 0) {
            ops.add(newDataInsert(editingRaw, rawIdx, StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(StructuredPostal.FORMATTED_ADDRESS, addr)
                    .withValue(StructuredPostal.TYPE, StructuredPostal.TYPE_HOME)
                    .build());
        }
        if (eventDate.length() > 0) {
            ops.add(newDataInsert(editingRaw, rawIdx, Event.CONTENT_ITEM_TYPE)
                    .withValue(Event.START_DATE, eventDate)
                    .withValue(Event.TYPE, mEventType)
                    .build());
        }
        if (notes.length() > 0) {
            ops.add(newDataInsert(editingRaw, rawIdx, Note.CONTENT_ITEM_TYPE)
                    .withValue(Note.NOTE, notes)
                    .build());
        }
        if (mPhotoBytes != null && mPhotoBytes.length > 0 && (!editingRaw || mPhotoChanged)) {
            ops.add(newDataInsert(editingRaw, rawIdx, Photo.CONTENT_ITEM_TYPE)
                    .withValue(Photo.PHOTO, mPhotoBytes)
                    .build());
        }

        try {
            android.content.ContentProviderResult[] results = getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
            Uri outUri = null;
            if (editingRaw && mContactId > 0L) {
                outUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, mContactId);
            } else if (results != null && results.length > 0 && results[0].uri != null) {
                long newRawId = ContentUris.parseId(results[0].uri);
                Cursor rc = getContentResolver().query(RawContacts.CONTENT_URI,
                        new String[] { RawContacts.CONTACT_ID },
                        RawContacts._ID + "=?", new String[] { String.valueOf(newRawId) }, null);
                if (rc != null) {
                    if (rc.moveToFirst()) outUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, rc.getLong(0));
                    rc.close();
                }
                if (outUri == null) outUri = results[0].uri;
            }
            toast(mIsEdit ? "Contact updated" : "Contact saved");
            Intent res = new Intent();
            if (outUri != null) res.setData(outUri);
            setResult(RESULT_OK, res);
            finish();
        } catch (Throwable ex) {
            toast("Save failed");
        }
    }

    private ContentProviderOperation.Builder newDataInsert(boolean editingRaw, int rawIdx, String mime) {
        ContentProviderOperation.Builder b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValue(Data.MIMETYPE, mime);
        if (editingRaw) b.withValue(Data.RAW_CONTACT_ID, Long.valueOf(mRawContactId));
        else b.withValueBackReference(Data.RAW_CONTACT_ID, rawIdx);
        return b;
    }

    private void pickPhoto() {
        try {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(pick, REQ_PICK_PHOTO);
        } catch (Throwable e) {
            toast("No photo picker found");
        }
    }

    private void showStorageChoiceDialog() {
        final Dialog d = newM3Dialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Save contact to"));
        boolean simOk = ContactsPrefs.isSimAvailable(this);
        String[] opts = { "Phone", simOk ? "SIM card" : "SIM card (not inserted)" };
        int cur = ContactsPrefs.defaultStorage(this);
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            boolean sel = (i == cur);
            TextView tv = new TextView(this);
            tv.setText(opts[i]);
            tv.setTypeface(sel ? mBold : mNorm);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.4f);
            tv.setTextColor(sel ? mAccent : INK);
            tv.setPadding(10, 7, 10, 7);
            tv.setBackground(pillSel(sel ? mix(DIALOG_BG, mAccent, 0.22f) : 0x00000000, PILL_PRS, 10f));
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (idx == ContactsPrefs.STORAGE_SIM && !ContactsPrefs.isSimAvailable(ContactEditorActivity.this)) {
                        toast("No SIM card ready — using Phone");
                        ContactsPrefs.setDefaultStorage(ContactEditorActivity.this, ContactsPrefs.STORAGE_PHONE);
                    } else {
                        ContactsPrefs.setDefaultStorage(ContactEditorActivity.this, idx);
                    }
                    if (mStorageChip != null) {
                        mStorageChip.setText("Saving to: " + ContactsPrefs.defaultStorageLabel(ContactsPrefs.defaultStorage(ContactEditorActivity.this)));
                    }
                    d.dismiss();
                }
            });
            box.addView(tv);
        }
        d.setContentView(box, new ViewGroup.LayoutParams(192, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showPhotoActions() {
        if (mPhotoBmp == null) { pickPhoto(); return; }
        final Dialog d = newM3Dialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Contact photo"));
        box.addView(makeDialogOption("Choose new picture", false, new Runnable() {
            @Override public void run() { d.dismiss(); pickPhoto(); }
        }));
        box.addView(makeDialogOption("Remove picture", true, new Runnable() {
            @Override public void run() { d.dismiss(); removePhoto(); }
        }));
        d.setContentView(box, new ViewGroup.LayoutParams(196, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void removePhoto() {
        mPhotoBytes = null;
        mPhotoBmp = null;
        mPhotoChanged = true;
        mPhotoRemoved = true;
        updateAvatarPreview();
    }

    private void loadPickedPhoto(Uri uri) {
        InputStream in = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            in = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(in, null, bounds);
            if (in != null) { in.close(); in = null; }
            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > 512) sample *= 2;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            in = getContentResolver().openInputStream(uri);
            Bitmap raw = BitmapFactory.decodeStream(in, null, opts);
            if (raw == null) { toast("Could not read image"); return; }

            int side = Math.min(raw.getWidth(), raw.getHeight());
            Bitmap sq = Bitmap.createBitmap(raw, (raw.getWidth() - side) / 2, (raw.getHeight() - side) / 2, side, side);
            Bitmap scaled = Bitmap.createScaledBitmap(sq, 256, 256, true);
            if (sq != raw && sq != scaled) sq.recycle();
            if (raw != scaled) raw.recycle();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos);
            mPhotoBytes = baos.toByteArray();
            mPhotoBmp = scaled;
            mPhotoChanged = true;
            mPhotoRemoved = false;
            updateAvatarPreview();
        } catch (Throwable e) {
            toast("Could not load photo");
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private void updateAvatarPreview() {
        if (mPhotoBmp != null) {
            mAvatarView.setPhoto(mPhotoBmp);
            mPhotoBtn.setText("  Change photo");
            mRemovePhotoBtn.setVisibility(View.VISIBLE);
            return;
        }
        mAvatarView.setPhoto(null);
        String fn = mFirstField != null ? mFirstField.text() : "";
        if (fn.length() > 0) {
            mAvatarView.setMonogram(fn.substring(0, 1).toUpperCase(Locale.US),
                    mix(CARD, mAccent, 0.28f), mAccent, 24f);
        } else {
            mAvatarView.setPlaceholder(mPersonIconBmp, mix(CARD, mAccent, 0.22f), mAccent);
        }
        mPhotoBtn.setText("  Add picture");
        mRemovePhotoBtn.setVisibility(View.GONE);
    }

    private void showTypeDialog(final TypedRow row) {
        final String[] labels = row.isPhone ? PHONE_LABELS : EMAIL_LABELS;
        final int[] types = row.isPhone ? PHONE_TYPES : EMAIL_TYPES;
        final Dialog d = newM3Dialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle(row.isPhone ? "Phone label" : "Email label"));
        for (int i = 0; i < labels.length; i++) {
            final int t = types[i];
            final String lbl = labels[i];
            boolean sel = (row.type == t);
            LinearLayout opt = new LinearLayout(this);
            opt.setOrientation(LinearLayout.HORIZONTAL);
            opt.setGravity(Gravity.CENTER_VERTICAL);
            opt.setPadding(10, 7, 10, 7);
            opt.setBackground(pillSel(sel ? mix(DIALOG_BG, mAccent, 0.22f) : 0x00000000, PILL_PRS, 10f));
            TextView tv = new TextView(this);
            tv.setText(lbl);
            tv.setTypeface(sel ? mBold : mNorm);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            tv.setTextColor(sel ? mAccent : INK);
            opt.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (sel) {
                ImageView ck = new ImageView(this);
                ck.setImageResource(R.drawable.ic_check);
                ck.setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
                opt.addView(ck, new LinearLayout.LayoutParams(13, 13));
            }
            opt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    row.type = t;
                    row.labelText.setText(lbl);
                    d.dismiss();
                }
            });
            box.addView(opt);
        }
        d.setContentView(box, new ViewGroup.LayoutParams(184, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void showEventTypeDialog() {
        final Dialog d = newM3Dialog();
        LinearLayout box = newDialogBox();
        box.addView(makeDialogTitle("Date label"));
        for (int i = 0; i < EVENT_LABELS.length; i++) {
            final int t = EVENT_TYPES[i];
            final String lbl = EVENT_LABELS[i];
            boolean sel = (mEventType == t);
            TextView tv = new TextView(this);
            tv.setText(lbl);
            tv.setTypeface(sel ? mBold : mNorm);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            tv.setTextColor(sel ? mAccent : INK);
            tv.setPadding(10, 7, 10, 7);
            tv.setBackground(pillSel(sel ? mix(DIALOG_BG, mAccent, 0.22f) : 0x00000000, PILL_PRS, 10f));
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mEventType = t;
                    mEventLabelTxt.setText(lbl);
                    d.dismiss();
                }
            });
            box.addView(tv);
        }
        d.setContentView(box, new ViewGroup.LayoutParams(184, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private void openDatePicker() {
        Calendar cal = Calendar.getInstance();
        String cur = mEventField.text();
        if (cur.matches("\\d{4}-\\d{2}-\\d{2}")) {
            try {
                cal.set(Integer.parseInt(cur.substring(0, 4)),
                        Integer.parseInt(cur.substring(5, 7)) - 1,
                        Integer.parseInt(cur.substring(8, 10)));
            } catch (Throwable ignored) {}
        }
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker view, int y, int m, int d) {
                mEventField.setText(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d));
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void handleClose() {
        if (!takeSnapshot().equals(mInitialSnapshot)) {
            final Dialog d = newM3Dialog();
            LinearLayout box = newDialogBox();
            box.addView(makeDialogTitle("Discard changes?"));
            TextView msg = new TextView(this);
            msg.setText("Unsaved edits will be lost.");
            msg.setTypeface(mNorm);
            msg.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
            msg.setTextColor(INK2);
            msg.setPadding(4, 2, 4, 10);
            box.addView(msg);

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.setGravity(Gravity.RIGHT);
            TextView keep = new TextView(this);
            keep.setText("Keep editing");
            keep.setTypeface(mBold);
            keep.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
            keep.setTextColor(mAccent);
            keep.setPadding(8, 6, 8, 6);
            keep.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
            btns.addView(keep);

            TextView disc = new TextView(this);
            disc.setText("Discard");
            disc.setTypeface(mBold);
            disc.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f);
            disc.setTextColor(0xFF1A0909);
            disc.setBackground(new M3RoundedBg(DANGER, 12f));
            disc.setPadding(11, 6, 11, 6);
            disc.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    setResult(RESULT_CANCELED);
                    finish();
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = 6;
            btns.addView(disc, dlp);
            box.addView(btns);
            d.setContentView(box, new ViewGroup.LayoutParams(200, ViewGroup.LayoutParams.WRAP_CONTENT));
            d.show();
            return;
        }
        setResult(RESULT_CANCELED);
        finish();
    }

    private String takeSnapshot() {
        StringBuilder sb = new StringBuilder();
        for (OutlinedField f : mAllFields) sb.append(f.text()).append('|');
        for (TypedRow r : mPhoneRows) sb.append('P').append(r.type).append(':').append(r.field.text()).append('|');
        for (TypedRow r : mEmailRows) sb.append('E').append(r.type).append(':').append(r.field.text()).append('|');
        sb.append(mEventType).append('|').append(mPhotoChanged ? 1 : 0).append('|').append(mPhotoRemoved ? 1 : 0);
        return sb.toString();
    }

    private void applyTheme() {
        mCloseBtn.setColorFilter(INK, PorterDuff.Mode.SRC_IN);
        mSavePill.setBackground(pillSel(mAccent, mix(mAccent, 0xFFFFFFFF, 0.18f), 13f));
        mSavePill.setTextColor(mAccentOn);
        ((ImageView) mAddPhonePill.getChildAt(0)).setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
        mAddPhoneTxt.setTextColor(mAccent);
        mAddPhonePill.setBackground(pillSel(mix(CARD, mAccent, 0.14f), PILL_PRS, 12f));
        ((ImageView) mAddEmailPill.getChildAt(0)).setColorFilter(mAccent, PorterDuff.Mode.SRC_IN);
        mAddEmailTxt.setTextColor(mAccent);
        mAddEmailPill.setBackground(pillSel(mix(CARD, mAccent, 0.14f), PILL_PRS, 12f));
        for (OutlinedField f : mAllFields) f.updateStyle();
        updateAvatarPreview();
    }

    private Dialog newM3Dialog() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return d;
    }

    private LinearLayout newDialogBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(new M3RoundedBg(DIALOG_BG, 16f));
        box.setPadding(12, 12, 12, 10);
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

    private TextView makeDialogOption(String label, boolean danger, final Runnable run) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTypeface(mNorm);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
        tv.setTextColor(danger ? DANGER : INK);
        tv.setPadding(10, 8, 10, 8);
        tv.setBackground(pillSel(0x00000000, PILL_PRS, 10f));
        tv.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { run.run(); } });
        return tv;
    }

    private void addSpaced(LinearLayout p, View child, int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        p.addView(child, lp);
    }

    private void attachPressScale(final View v, final float s) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                long dDown = animMs(60L), dUp = animMs(120L);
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

    private long animMs(long base) { return Math.round(base * mAnimScale); }

    private int statusBarPx() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 18;
    }

    private static int normalizePhoneType(int t) {
        for (int pt : PHONE_TYPES) if (pt == t) return t;
        return Phone.TYPE_OTHER;
    }
    private static int normalizeEmailType(int t) {
        for (int et : EMAIL_TYPES) if (et == t) return t;
        return Email.TYPE_OTHER;
    }
    private static int normalizeEventType(int t) {
        for (int ev : EVENT_TYPES) if (ev == t) return t;
        return Event.TYPE_OTHER;
    }
    static String phoneLabel(int t) {
        for (int i = 0; i < PHONE_TYPES.length; i++) if (PHONE_TYPES[i] == t) return PHONE_LABELS[i];
        return "Other";
    }
    static String emailLabel(int t) {
        for (int i = 0; i < EMAIL_TYPES.length; i++) if (EMAIL_TYPES[i] == t) return EMAIL_LABELS[i];
        return "Other";
    }
    static String eventLabel(int t) {
        for (int i = 0; i < EVENT_TYPES.length; i++) if (EVENT_TYPES[i] == t) return EVENT_LABELS[i];
        return "Other";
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
    private static android.graphics.drawable.GradientDrawable oval(int col) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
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
    private static boolean notEmpty(String s) { return s != null && s.trim().length() > 0; }
    private static String safe(String s) { return s != null ? s.trim() : ""; }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
