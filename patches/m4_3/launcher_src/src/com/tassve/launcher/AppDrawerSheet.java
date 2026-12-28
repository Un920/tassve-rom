package com.tassve.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Milestone 4.6A Frosted Interactive App Drawer (#15, #21, #22, #23):
 *  - Swipe-down gesture (scrollY == 0 or handle/search bar) drags & closes 1:1 with finger!
 *  - Lighter visibly frosted wallpaper (4-pass blur + ~56% tint) + crisp 1px #40FFFFFF outline
 *  - Zero top-row icon clipping (clean padding + clipToPadding=false + clipChildren=false)
 *  - Interactive long-press popup: Add to Home | App Info | Hide from Drawer | Uninstall
 */
final class AppDrawerSheet extends LinearLayout {
    interface Callbacks {
        void onLaunchApp(AppItem item, View anchor);
        void onAddToHome(AppItem item);
        void onOpenAppInfo(AppItem item);
        void onHideApp(AppItem item);
        void onDismissRequested();
    }

    private final Context mContext;
    private final IconPackManager mIcons;
    private final WallpaperBlurHelper mBlur;
    private final LayoutStore mStore;
    private ThemeManager mTheme;
    private final Callbacks mCallbacks;

    private final EditText mSearchBox;
    private final GridView mGrid;
    private final DrawerAdapter mAdapter;
    private final View mHandleBar;

    private final List<AppItem> mAllApps = new ArrayList<AppItem>();
    private final List<AppItem> mFiltered = new ArrayList<AppItem>();

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClipPath = new Path();
    private final RectF mRect = new RectF();
    private final Rect mSrcRect = new Rect();
    private final Rect mDstRect = new Rect();
    private boolean mOpen = false;
    private int mStatusBarPad = 19;

    // 1:1 finger-tracked swipe-down-to-close (#15)
    private float mDownY = 0f;
    private boolean mSwipingClose = false;
    private final int mTouchSlop;

    AppDrawerSheet(Context context, IconPackManager icons, WallpaperBlurHelper blur,
                   LayoutStore store, ThemeManager theme, Callbacks callbacks) {
        super(context);
        mContext = context;
        mIcons = icons;
        mBlur = blur;
        mStore = store;
        mTheme = theme;
        mCallbacks = callbacks;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        setOrientation(VERTICAL);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        setClickable(true);
        setFocusable(true);
        setVisibility(GONE);

        mScrimPaint.setStyle(Paint.Style.FILL);
        mScrimPaint.setColor(0xC8121116);

        // Crisp 1px #40FFFFFF top rounded outline (#23)
        mBorderPaint.setStyle(Paint.Style.STROKE);
        mBorderPaint.setStrokeWidth(1.2f);
        mBorderPaint.setColor(0x66FFFFFF);

        // Top drag handle bar
        LinearLayout handleWrap = new LinearLayout(context);
        handleWrap.setGravity(Gravity.CENTER);
        handleWrap.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 18));
        handleWrap.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onDismissRequested();
            }
        });
        mHandleBar = new View(context);
        handleWrap.addView(mHandleBar, new LayoutParams(36, 3));
        addView(handleWrap);

        // Search pill
        mSearchBox = new EditText(context);
        mSearchBox.setSingleLine(true);
        mSearchBox.setImeOptions(EditorInfo.IME_ACTION_DONE);
        mSearchBox.setHint("Search apps");
        mSearchBox.setHintTextColor(ThemeManager.INK_HINT);
        mSearchBox.setTextColor(ThemeManager.INK_PRIMARY);
        mSearchBox.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.2f);
        mSearchBox.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        mSearchBox.setPadding(12, 0, 12, 0);
        LayoutParams sbLp = new LayoutParams(LayoutParams.MATCH_PARENT, 26);
        sbLp.setMargins(10, 0, 10, 6);
        mSearchBox.setLayoutParams(sbLp);
        mSearchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s != null ? s.toString() : "");
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });
        addView(mSearchBox);

        // 4-column unclipped grid (#21: generous top/bottom padding + clipToPadding=false!)
        mGrid = new GridView(context);
        mGrid.setNumColumns(4);
        mGrid.setHorizontalSpacing(2);
        mGrid.setVerticalSpacing(6);
        mGrid.setPadding(6, 6, 6, 18);
        mGrid.setClipToPadding(false);
        mGrid.setClipChildren(false);
        mGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        mGrid.setSelector(android.R.color.transparent);
        mGrid.setVerticalScrollBarEnabled(false);
        mGrid.setCacheColorHint(0);
        mGrid.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        mAdapter = new DrawerAdapter();
        mGrid.setAdapter(mAdapter);
        mGrid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < mFiltered.size() && mCallbacks != null) {
                    mCallbacks.onLaunchApp(mFiltered.get(position), view);
                }
            }
        });
        mGrid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < mFiltered.size()) {
                    showAppActions(mFiltered.get(position));
                    return true;
                }
                return false;
            }
        });
        addView(mGrid);

        applyTheme(theme);
    }

    private boolean isGridAtTop() {
        if (mGrid.getChildCount() == 0) return true;
        return mGrid.getFirstVisiblePosition() == 0 && mGrid.getChildAt(0).getTop() >= mGrid.getPaddingTop() - 2;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (!mOpen) return false;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            mDownY = ev.getRawY();
            mSwipingClose = false;
        } else if (act == MotionEvent.ACTION_MOVE) {
            float dy = ev.getRawY() - mDownY;
            if (dy > mTouchSlop * 1.4f && (isGridAtTop() || ev.getY() < mStatusBarPad + 48)) {
                mSwipingClose = true;
                return true;
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!mOpen) return false;
        int act = ev.getActionMasked();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
                mDownY = ev.getRawY();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dy = ev.getRawY() - mDownY;
                if (dy > 0) {
                    mSwipingClose = true;
                    setTranslationY(dy);
                    float h = Math.max(240f, getHeight());
                    setAlpha(Math.max(0.25f, 1f - (dy / h) * 0.85f));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float pulled = ev.getRawY() - mDownY;
                if (mSwipingClose && pulled > 55f) {
                    close();
                } else {
                    animate().translationY(0f).alpha(1f)
                            .setDuration(180)
                            .setInterpolator(new DecelerateInterpolator(2.0f))
                            .start();
                }
                mSwipingClose = false;
                return true;
        }
        return super.onTouchEvent(ev);
    }

    void setStatusBarPadding(int px) {
        mStatusBarPad = px;
        setPadding(0, mStatusBarPad + 4, 0, 0);
    }

    void setApps(List<AppItem> apps) {
        mAllApps.clear();
        mAllApps.addAll(apps);
        filter(mSearchBox.getText() != null ? mSearchBox.getText().toString() : "");
    }

    void refreshFilter() {
        filter(mSearchBox.getText() != null ? mSearchBox.getText().toString() : "");
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(0x992B2933);
        sbBg.setCornerRadius(13f);
        sbBg.setStroke(1, theme.withAlpha(theme.accentColor, 0x66));
        mSearchBox.setBackground(sbBg);

        GradientDrawable hd = new GradientDrawable();
        hd.setColor(theme.withAlpha(theme.accentColor, 0xDD));
        hd.setCornerRadius(2f);
        mHandleBar.setBackground(hd);

        mAdapter.notifyDataSetChanged();
        invalidate();
    }

    void refreshBlur() {
        invalidate();
    }

    boolean isOpen() {
        return mOpen;
    }

    void open(boolean focusSearch) {
        if (!mOpen) {
            mOpen = true;
            mGrid.setSelection(0);
            setVisibility(VISIBLE);
            setTranslationY(Math.max(240f, getHeight() > 0 ? getHeight() : 320f));
            setAlpha(0.25f);
            invalidate();
            animate().translationY(0f).alpha(1f)
                    .setDuration(230)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        }
        if (focusSearch) {
            mSearchBox.postDelayed(new Runnable() {
                @Override
                public void run() {
                    mSearchBox.requestFocus();
                    InputMethodManager imm = (InputMethodManager)
                            mContext.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(mSearchBox, InputMethodManager.SHOW_IMPLICIT);
                }
            }, 190);
        }
    }

    void close() {
        if (!mOpen) return;
        mOpen = false;
        hideKeyboard();
        mSearchBox.setText("");
        float targetY = Math.max(240f, getHeight() > 0 ? getHeight() : 320f);
        animate().translationY(targetY).alpha(0f)
                .setDuration(190)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (!mOpen) {
                            setVisibility(GONE);
                            setTranslationY(0f);
                            setAlpha(1f);
                        }
                    }
                }).start();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager)
                mContext.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(mSearchBox.getWindowToken(), 0);
        mSearchBox.clearFocus();
    }

    private void filter(String query) {
        mFiltered.clear();
        String q = query.trim().toLowerCase(Locale.US);
        for (AppItem it : mAllApps) {
            if (mStore.hiddenApps.contains(it.packageName)) continue;
            if (q.length() == 0 || it.label.toLowerCase(Locale.US).contains(q)) {
                mFiltered.add(it);
            }
        }
        if ("az".equals(mStore.sortMode)) {
            Collections.sort(mFiltered, new Comparator<AppItem>() {
                @Override
                public int compare(AppItem a, AppItem b) {
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
        }
        mAdapter.notifyDataSetChanged();
    }

    private boolean isUserApp(String pkg) {
        try {
            ApplicationInfo ai = mContext.getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void showAppActions(final AppItem item) {
        final boolean removable = isUserApp(item.packageName);
        CharSequence[] options = removable
                ? new CharSequence[]{"Add to Home", "App Info", "Hide from Drawer", "Uninstall"}
                : new CharSequence[]{"Add to Home", "App Info", "Hide from Drawer"};
        new AlertDialog.Builder(mContext)
                .setTitle(item.label)
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (mCallbacks == null) return;
                        if (which == 0) mCallbacks.onAddToHome(item);
                        else if (which == 1) mCallbacks.onOpenAppInfo(item);
                        else if (which == 2) mCallbacks.onHideApp(item);
                        else if (which == 3 && removable) {
                            Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + item.packageName));
                            del.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            mContext.startActivity(del);
                        }
                    }
                })
                .show();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float top = mStatusBarPad;
        float r = 18f;
        mRect.set(0.5f, top + 0.5f, w - 0.5f, h + r);

        mClipPath.reset();
        mClipPath.addRoundRect(mRect, r, r, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(mClipPath);

        Bitmap blurred = mTheme.drawerBlur ? mBlur.getBlurredWallpaper() : null;
        if (blurred != null && !blurred.isRecycled()) {
            mSrcRect.set(0, 0, blurred.getWidth(), blurred.getHeight());
            mDstRect.set(0, 0, w, h);
            canvas.drawBitmap(blurred, mSrcRect, mDstRect, mBgPaint);
        } else {
            canvas.drawRect(0, top, w, h, mScrimPaint);
        }
        canvas.restore();

        // Crisp 1px #40FFFFFF top rounded glass outline (#23)
        canvas.drawRoundRect(mRect, r, r, mBorderPaint);
    }

    private final class DrawerAdapter extends BaseAdapter {
        private final Typeface mFont = Typeface.create("sans-serif", Typeface.NORMAL);

        @Override public int getCount() { return mFiltered.size(); }
        @Override public Object getItem(int position) { return mFiltered.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder vh;
            if (convertView == null) {
                LinearLayout cell = new LinearLayout(mContext);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(2, 4, 2, 4);
                cell.setClipChildren(false);

                ImageView iv = new ImageView(mContext);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(iv, new LayoutParams(IconPackManager.ICON_PX, IconPackManager.ICON_PX));

                TextView tv = new TextView(mContext);
                tv.setTypeface(mFont);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.0f);
                tv.setTextColor(ThemeManager.INK_PRIMARY);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                LayoutParams tvLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                tvLp.topMargin = 3;
                cell.addView(tv, tvLp);

                vh = new ViewHolder(iv, tv);
                cell.setTag(vh);
                convertView = cell;
            } else {
                vh = (ViewHolder) convertView.getTag();
            }

            AppItem item = mFiltered.get(position);
            vh.icon.setImageBitmap(mIcons.getIcon(item, mTheme));
            vh.label.setText(item.label);
            return convertView;
        }
    }

    private static final class ViewHolder {
        final ImageView icon;
        final TextView label;
        ViewHolder(ImageView icon, TextView label) {
            this.icon = icon;
            this.label = label;
        }
    }
}
