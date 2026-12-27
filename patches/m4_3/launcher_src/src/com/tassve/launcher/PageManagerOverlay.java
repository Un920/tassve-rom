package com.tassve.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Clean Material You Page Manager overlay triggered by long-pressing an empty area
 * on the workspace. Supports:
 *  - Add Page / Delete Empty Page / Reorder Pages / Set Main Home Page
 *  - Switch Clock Widget Style
 *  - Open built-in Material You Wallpaper Picker
 *  - Open System Settings
 */
final class PageManagerOverlay extends LinearLayout {
    interface Callbacks {
        void onPagesChanged(int jumpToPage);
        void onPickClockStyle();
        void onPickWallpaper();
        void onOpenSettings();
        void onDismiss();
    }

    private final Context mContext;
    private final LayoutStore mStore;
    private ThemeManager mTheme;
    private final Callbacks mCallbacks;

    private final LinearLayout mPageStrip;
    private final TextView mTitleView;
    private final LinearLayout mActionRow1;
    private final LinearLayout mActionRow2;
    private final LinearLayout mCard;

    private final Typeface mBold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface mNormal = Typeface.create("sans-serif", Typeface.NORMAL);

    PageManagerOverlay(Context context, LayoutStore store, ThemeManager theme, Callbacks callbacks) {
        super(context);
        mContext = context;
        mStore = store;
        mTheme = theme;
        mCallbacks = callbacks;

        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setBackgroundColor(0xD80A090F);
        setClickable(true);
        setVisibility(GONE);
        setPadding(10, 20, 10, 12);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onDismiss();
            }
        });

        mCard = new LinearLayout(context);
        mCard.setOrientation(VERTICAL);
        mCard.setPadding(10, 10, 10, 10);
        mCard.setClickable(true);
        addView(mCard, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mTitleView = new TextView(context);
        mTitleView.setText("Home Pages & Style");
        mTitleView.setTypeface(mBold);
        mTitleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f);
        mTitleView.setTextColor(ThemeManager.INK_PRIMARY);
        mTitleView.setGravity(Gravity.CENTER);
        mTitleView.setPadding(0, 0, 0, 8);
        mCard.addView(mTitleView);

        HorizontalScrollView hsv = new HorizontalScrollView(context);
        hsv.setHorizontalScrollBarEnabled(false);
        mPageStrip = new LinearLayout(context);
        mPageStrip.setOrientation(HORIZONTAL);
        mPageStrip.setGravity(Gravity.CENTER_VERTICAL);
        hsv.addView(mPageStrip);
        LayoutParams hsvLp = new LayoutParams(LayoutParams.MATCH_PARENT, 92);
        hsvLp.bottomMargin = 10;
        mCard.addView(hsv, hsvLp);

        mActionRow1 = new LinearLayout(context);
        mActionRow1.setOrientation(HORIZONTAL);
        mActionRow1.setGravity(Gravity.CENTER);
        LayoutParams r1Lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        r1Lp.bottomMargin = 6;
        mCard.addView(mActionRow1, r1Lp);

        mActionRow2 = new LinearLayout(context);
        mActionRow2.setOrientation(HORIZONTAL);
        mActionRow2.setGravity(Gravity.CENTER);
        mCard.addView(mActionRow2, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        applyTheme(theme);
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xF51D1B24);
        cardBg.setCornerRadius(14f);
        cardBg.setStroke(1, ThemeManager.OUTLINE_DIVIDER);
        mCard.setBackground(cardBg);
        rebuild();
    }

    void open() {
        rebuild();
        setVisibility(VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(150).start();
    }

    void close() {
        if (getVisibility() != VISIBLE) return;
        setVisibility(GONE);
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    void rebuild() {
        mPageStrip.removeAllViews();
        int count = mStore.pages.size();
        for (int i = 0; i < count; i++) {
            final int idx = i;
            List<AppItem> items = mStore.pages.get(i);
            boolean isMain = (idx == mStore.mainPage);

            LinearLayout pageCard = new LinearLayout(mContext);
            pageCard.setOrientation(VERTICAL);
            pageCard.setGravity(Gravity.CENTER_HORIZONTAL);
            pageCard.setPadding(6, 5, 6, 5);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(isMain ? mTheme.accentTonalSurface(ThemeManager.SURFACE_PILL, 0.25f) : ThemeManager.SURFACE_PILL);
            bg.setCornerRadius(10f);
            bg.setStroke(isMain ? 2 : 1, isMain ? mTheme.accentColor : ThemeManager.OUTLINE_DIVIDER);
            pageCard.setBackground(bg);

            // Top row: Home star button (set Main) + Delete button (if empty & >1 page)
            LinearLayout top = new LinearLayout(mContext);
            top.setOrientation(HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout homeBtn = new LinearLayout(mContext);
            homeBtn.setOrientation(HORIZONTAL);
            homeBtn.setGravity(Gravity.CENTER_VERTICAL);
            homeBtn.setPadding(3, 1, 3, 1);
            HomeIconView house = new HomeIconView(mContext,
                    isMain ? mTheme.accentColor : ThemeManager.INK_SECONDARY, isMain);
            homeBtn.addView(house, new LayoutParams(11, 11));
            if (isMain) {
                TextView mainLbl = new TextView(mContext);
                mainLbl.setText(" MAIN");
                mainLbl.setTypeface(mBold);
                mainLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.5f);
                mainLbl.setTextColor(mTheme.accentColor);
                homeBtn.addView(mainLbl);
            }
            homeBtn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    mStore.setMainPage(idx);
                    rebuild();
                    if (mCallbacks != null) mCallbacks.onPagesChanged(idx);
                    Toast.makeText(mContext, "Page " + (idx + 1) + " set as Home", Toast.LENGTH_SHORT).show();
                }
            });
            top.addView(homeBtn);

            if (count > 1 && items.isEmpty()) {
                TextView delBtn = new TextView(mContext);
                delBtn.setText("×");
                delBtn.setTypeface(mBold);
                delBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
                delBtn.setTextColor(0xFFFFB4AB);
                delBtn.setPadding(6, 0, 2, 0);
                delBtn.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (mStore.deleteEmptyPage(idx)) {
                            rebuild();
                            if (mCallbacks != null) mCallbacks.onPagesChanged(mStore.mainPage);
                        }
                    }
                });
                top.addView(delBtn);
            }
            pageCard.addView(top);

            // Page number & count
            TextView lbl = new TextView(mContext);
            lbl.setText("Page " + (idx + 1));
            lbl.setTypeface(mBold);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.5f);
            lbl.setTextColor(ThemeManager.INK_PRIMARY);
            lbl.setPadding(0, 6, 0, 1);
            pageCard.addView(lbl);

            TextView cnt = new TextView(mContext);
            cnt.setText(items.isEmpty() ? "Empty" : items.size() + " apps");
            cnt.setTypeface(mNormal);
            cnt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.8f);
            cnt.setTextColor(ThemeManager.INK_SECONDARY);
            pageCard.addView(cnt);

            pageCard.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mCallbacks != null) {
                        mCallbacks.onPagesChanged(idx);
                        mCallbacks.onDismiss();
                    }
                }
            });

            // Reorder arrows
            LinearLayout arrows = new LinearLayout(mContext);
            arrows.setOrientation(HORIZONTAL);
            arrows.setGravity(Gravity.CENTER);
            arrows.setPadding(0, 4, 0, 0);
            if (idx > 0) {
                arrows.addView(miniArrow("‹", new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        mStore.movePage(idx, idx - 1);
                        rebuild();
                        if (mCallbacks != null) mCallbacks.onPagesChanged(idx - 1);
                    }
                }));
            }
            if (idx < count - 1) {
                arrows.addView(miniArrow("›", new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        mStore.movePage(idx, idx + 1);
                        rebuild();
                        if (mCallbacks != null) mCallbacks.onPagesChanged(idx + 1);
                    }
                }));
            }
            pageCard.addView(arrows);

            LayoutParams pLp = new LayoutParams(78, 86);
            pLp.rightMargin = (idx < count - 1) ? 6 : 0;
            mPageStrip.addView(pageCard, pLp);
        }

        // Action pills
        mActionRow1.removeAllViews();
        mActionRow1.addView(actionPill("+ Add Page", true, new OnClickListener() {
            @Override
            public void onClick(View v) {
                int np = mStore.addPage();
                rebuild();
                if (mCallbacks != null) mCallbacks.onPagesChanged(np);
            }
        }));
        mActionRow1.addView(actionPill("Clock Style", false, new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onPickClockStyle();
            }
        }));

        mActionRow2.removeAllViews();
        mActionRow2.addView(actionPill("Wallpaper", false, new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onPickWallpaper();
            }
        }));
        mActionRow2.addView(actionPill("Settings", false, new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onOpenSettings();
            }
        }));
    }

    private TextView miniArrow(String glyph, OnClickListener listener) {
        TextView tv = new TextView(mContext);
        tv.setText(glyph);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f);
        tv.setTextColor(mTheme.accentColor);
        tv.setPadding(8, 0, 8, 0);
        tv.setOnClickListener(listener);
        return tv;
    }

    private TextView actionPill(String text, boolean primary, OnClickListener listener) {
        TextView tv = new TextView(mContext);
        tv.setText(text);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(10, 6, 10, 6);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(14f);
        if (primary) {
            bg.setColor(mTheme.accentColor);
            tv.setTextColor(mTheme.accentOnColor);
        } else {
            bg.setColor(ThemeManager.SURFACE_PILL);
            bg.setStroke(1, ThemeManager.OUTLINE_DIVIDER);
            tv.setTextColor(ThemeManager.INK_PRIMARY);
        }
        tv.setBackground(bg);
        tv.setOnClickListener(listener);
        LayoutParams lp = new LayoutParams(0, 26, 1f);
        lp.leftMargin = 3;
        lp.rightMargin = 3;
        tv.setLayoutParams(lp);
        return tv;
    }

    private static final class HomeIconView extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();

        HomeIconView(Context context, int color, boolean filled) {
            super(context);
            mPaint.setColor(color);
            mPaint.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.2f);
            mPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            mPath.reset();
            mPath.moveTo(w * 0.5f, h * 0.12f);
            mPath.lineTo(w * 0.90f, h * 0.50f);
            mPath.lineTo(w * 0.76f, h * 0.50f);
            mPath.lineTo(w * 0.76f, h * 0.88f);
            mPath.lineTo(w * 0.24f, h * 0.88f);
            mPath.lineTo(w * 0.24f, h * 0.50f);
            mPath.lineTo(w * 0.10f, h * 0.50f);
            mPath.close();
            canvas.drawPath(mPath, mPaint);
        }
    }
}
