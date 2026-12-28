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
import android.view.animation.DecelerateInterpolator;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Authentic Pixel Launcher Zoom-Out Home Overview (#9):
 *  - Shows actual live miniature preview cards of each page (widgets + icons!)
 *  - Inline reorder (< / >), Set MAIN home badge, Delete empty page (×), + Add page
 *  - Sleek Material 3 bottom action pill bar: Wallpaper & style | Widgets | Home settings
 */
final class PageManagerOverlay extends LinearLayout {
    interface Callbacks {
        void onPagesChanged(int jumpToPage);
        void onPickWallpaperStyle();
        void onOpenWidgetsSheet();
        void onOpenHomeSettings();
        void onDismiss();
    }

    private final Context mContext;
    private final LayoutStore mStore;
    private final WorkspaceView mWorkspace;
    private ThemeManager mTheme;
    private final Callbacks mCallbacks;

    private final LinearLayout mPageStrip;
    private final LinearLayout mBottomBar;
    private final Typeface mBold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface mNormal = Typeface.create("sans-serif", Typeface.NORMAL);

    PageManagerOverlay(Context context, LayoutStore store, WorkspaceView workspace,
                       ThemeManager theme, Callbacks callbacks) {
        super(context);
        mContext = context;
        mStore = store;
        mWorkspace = workspace;
        mTheme = theme;
        mCallbacks = callbacks;

        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setBackgroundColor(0xC80A090F);
        setClickable(true);
        setVisibility(GONE);
        setPadding(8, 28, 8, 14);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onDismiss();
            }
        });

        TextView title = new TextView(context);
        title.setText("Home Overview");
        title.setTypeface(mBold);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
        title.setTextColor(0xCCF4EFF4);
        title.setPadding(0, 0, 0, 8);
        addView(title, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        HorizontalScrollView hsv = new HorizontalScrollView(context);
        hsv.setHorizontalScrollBarEnabled(false);
        mPageStrip = new LinearLayout(context);
        mPageStrip.setOrientation(HORIZONTAL);
        mPageStrip.setGravity(Gravity.CENTER_VERTICAL);
        mPageStrip.setPadding(8, 2, 8, 2);
        hsv.addView(mPageStrip);
        LayoutParams hsvLp = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        hsvLp.bottomMargin = 10;
        addView(hsv, hsvLp);

        // Sleek Material 3 bottom action pill bar
        mBottomBar = new LinearLayout(context);
        mBottomBar.setOrientation(HORIZONTAL);
        mBottomBar.setGravity(Gravity.CENTER);
        mBottomBar.setPadding(2, 4, 2, 2);
        addView(mBottomBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        applyTheme(theme);
    }

    void applyTheme(ThemeManager theme) {
        mTheme = theme;
        rebuild();
    }

    void open() {
        rebuild();
        setVisibility(VISIBLE);
        setAlpha(0f);
        setScaleX(1.06f);
        setScaleY(1.06f);
        animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(200)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();
    }

    void close() {
        if (getVisibility() != VISIBLE) return;
        animate().alpha(0f).scaleX(1.04f).scaleY(1.04f)
                .setDuration(150)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        setVisibility(GONE);
                        setScaleX(1f);
                        setScaleY(1f);
                    }
                }).start();
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    void rebuild() {
        mPageStrip.removeAllViews();
        int count = mStore.pages.size();
        for (int i = 0; i < count; i++) {
            final int idx = i;
            boolean isMain = (idx == mStore.mainPage);
            boolean empty = mStore.pages.get(i).isEmpty()
                    && (i >= mStore.widgets.size() || mStore.widgets.get(i).isEmpty());

            LinearLayout col = new LinearLayout(mContext);
            col.setOrientation(VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);

            // Top mini controls: MAIN badge / home button + delete button
            LinearLayout top = new LinearLayout(mContext);
            top.setOrientation(HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.setPadding(0, 0, 0, 3);
            HomeIconView house = new HomeIconView(mContext,
                    isMain ? mTheme.accentColor : ThemeManager.INK_SECONDARY, isMain);
            LinearLayout hBtn = new LinearLayout(mContext);
            hBtn.setOrientation(HORIZONTAL);
            hBtn.setGravity(Gravity.CENTER_VERTICAL);
            hBtn.addView(house, new LayoutParams(11, 11));
            if (isMain) {
                TextView ml = new TextView(mContext);
                ml.setText(" Home");
                ml.setTypeface(mBold);
                ml.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.5f);
                ml.setTextColor(mTheme.accentColor);
                hBtn.addView(ml);
            }
            hBtn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    mStore.setMainPage(idx);
                    rebuild();
                    if (mCallbacks != null) mCallbacks.onPagesChanged(idx);
                    Toast.makeText(mContext, "Page " + (idx + 1) + " set as Home", Toast.LENGTH_SHORT).show();
                }
            });
            top.addView(hBtn);
            if (count > 1 && empty) {
                TextView del = new TextView(mContext);
                del.setText("  ×");
                del.setTypeface(mBold);
                del.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
                del.setTextColor(0xFFFFB4AB);
                del.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (mStore.deleteEmptyPage(idx)) {
                            rebuild();
                            if (mCallbacks != null) mCallbacks.onPagesChanged(mStore.mainPage);
                        }
                    }
                });
                top.addView(del);
            }
            col.addView(top);

            // Live miniature home page preview card!
            final View preview = new View(mContext) {
                @Override
                protected void onDraw(Canvas canvas) {
                    mWorkspace.renderMiniPage(canvas, idx, getWidth(), getHeight());
                }
            };
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(isMain ? 0xCC242032 : 0xB8181620);
            pBg.setCornerRadius(12f);
            pBg.setStroke(isMain ? 2 : 1, isMain ? mTheme.accentColor : 0x55FFFFFF);
            preview.setBackground(pBg);
            preview.setPadding(3, 3, 3, 3);
            preview.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mCallbacks != null) {
                        mCallbacks.onPagesChanged(idx);
                        mCallbacks.onDismiss();
                    }
                }
            });
            col.addView(preview, new LayoutParams(118, 152));

            // Reorder arrows
            LinearLayout arrows = new LinearLayout(mContext);
            arrows.setOrientation(HORIZONTAL);
            arrows.setGravity(Gravity.CENTER);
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
            TextView pgLbl = new TextView(mContext);
            pgLbl.setText("P" + (idx + 1));
            pgLbl.setTypeface(mNormal);
            pgLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.5f);
            pgLbl.setTextColor(ThemeManager.INK_SECONDARY);
            pgLbl.setPadding(4, 2, 4, 0);
            arrows.addView(pgLbl);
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
            col.addView(arrows);

            LayoutParams cLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            cLp.rightMargin = 8;
            mPageStrip.addView(col, cLp);
        }

        // "+ Add Page" ghost card
        LinearLayout addCard = new LinearLayout(mContext);
        addCard.setOrientation(VERTICAL);
        addCard.setGravity(Gravity.CENTER);
        GradientDrawable aBg = new GradientDrawable();
        aBg.setColor(0x552B2933);
        aBg.setCornerRadius(12f);
        aBg.setStroke(1, 0x66FFFFFF);
        addCard.setBackground(aBg);
        TextView plus = new TextView(mContext);
        plus.setText("+\nPage");
        plus.setGravity(Gravity.CENTER);
        plus.setTypeface(mBold);
        plus.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f);
        plus.setTextColor(mTheme.accentColor);
        addCard.addView(plus);
        addCard.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                int np = mStore.addPage();
                rebuild();
                if (mCallbacks != null) mCallbacks.onPagesChanged(np);
            }
        });
        mPageStrip.addView(addCard, new LayoutParams(68, 152));

        // Sleek Material 3 bottom action pill bar: Wallpaper & style | Widgets | Home settings
        mBottomBar.removeAllViews();
        mBottomBar.addView(actionPill("Style", true, new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onPickWallpaperStyle();
            }
        }));
        mBottomBar.addView(actionPill("Widgets", false, new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onOpenWidgetsSheet();
            }
        }));
        mBottomBar.addView(actionPill("Home", false, new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCallbacks != null) mCallbacks.onOpenHomeSettings();
            }
        }));
    }

    private TextView miniArrow(String glyph, OnClickListener listener) {
        TextView tv = new TextView(mContext);
        tv.setText(glyph);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        tv.setTextColor(mTheme.accentColor);
        tv.setPadding(8, 0, 8, 0);
        tv.setOnClickListener(listener);
        return tv;
    }

    private TextView actionPill(String text, boolean primary, OnClickListener listener) {
        TextView tv = new TextView(mContext);
        tv.setText(text);
        tv.setTypeface(mBold);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(8, 7, 8, 7);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(16f);
        if (primary) {
            bg.setColor(mTheme.accentColor);
            tv.setTextColor(mTheme.accentOnColor);
        } else {
            bg.setColor(0xEE2B2933);
            bg.setStroke(1, ThemeManager.OUTLINE_DIVIDER);
            tv.setTextColor(ThemeManager.INK_PRIMARY);
        }
        tv.setBackground(bg);
        tv.setOnClickListener(listener);
        LayoutParams lp = new LayoutParams(0, 28, 1f);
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
