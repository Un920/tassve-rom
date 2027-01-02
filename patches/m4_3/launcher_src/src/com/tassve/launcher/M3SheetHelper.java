package com.tassve.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Zero-dependency Material 3 floating UI primitives (API 19, zero AlertDialog,
 * zero Holo divider bars):
 *  - showBottomSheet(): 28dp rounded M3 bottom sheet overlay with dim backdrop
 *  - showAnchorPopup(): Pixel-style floating rounded pill menu anchored next to an icon
 */
final class M3SheetHelper {
    interface OnItemSelected {
        void onSelect(int index);
    }

    static final class Item {
        final String label;
        final String subtitle;
        final boolean destructive;
        final String glyphRes;

        Item(String label, String subtitle, boolean destructive, String glyphRes) {
            this.label = label;
            this.subtitle = subtitle;
            this.destructive = destructive;
            this.glyphRes = glyphRes;
        }
    }

    private M3SheetHelper() {}

    static View showBottomSheet(final FrameLayout root, String title, final Item[] items,
                                ThemeManager theme, final OnItemSelected onSelect) {
        final Context ctx = root.getContext();
        final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        final Typeface reg = Typeface.create("sans-serif", Typeface.NORMAL);

        final FrameLayout scrim = new FrameLayout(ctx);
        scrim.setBackgroundColor(0x99000000);
        scrim.setClickable(true);
        scrim.setAlpha(0f);

        final LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(12, 8, 12, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E1C24);
        // 25dp rounded top corners, flat 0dp bottom corners (zero border)
        float r = dp(ctx, 25f);
        bg.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        sheet.setBackground(bg);

        // Drag handle pill (32dp x 3dp, #5E5A68) + swipe-down-to-dismiss
        FrameLayout grip = new FrameLayout(ctx);
        View handle = new View(ctx);
        GradientDrawable hd = new GradientDrawable();
        hd.setColor(0xFF5E5A68);
        hd.setCornerRadius(dp(ctx, 2f));
        handle.setBackground(hd);
        grip.addView(handle, new FrameLayout.LayoutParams(dp(ctx, 32), dp(ctx, 3), Gravity.CENTER));
        grip.setOnTouchListener(new View.OnTouchListener() {
            private float mStartY;
            private float mLastDy;
            @Override public boolean onTouch(View v, android.view.MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_DOWN) { mStartY = ev.getRawY(); mLastDy = 0f; return true; }
                if (act == android.view.MotionEvent.ACTION_MOVE) {
                    float dy = Math.max(0f, ev.getRawY() - mStartY);
                    mLastDy = dy;
                    sheet.setTranslationY(dy);
                    return true;
                }
                if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                    if (mLastDy > Math.max(dp(ctx, 36), sheet.getHeight() * 0.28f)) {
                        dismissOverlay(root, scrim, sheet);
                    } else {
                        sheet.animate().translationY(0f).setDuration(160L)
                                .setInterpolator(PixelPathInterpolator.emphasizedDecel()).start();
                    }
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 18));
        hLp.bottomMargin = dp(ctx, 4);
        sheet.addView(grip, hLp);

        if (title != null && title.length() > 0) {
            TextView tvTitle = new TextView(ctx);
            tvTitle.setText(title);
            tvTitle.setTypeface(med);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13.5f);
            tvTitle.setTextColor(ThemeManager.INK_PRIMARY);
            tvTitle.setPadding(6, 0, 6, 8);
            sheet.addView(tvTitle);
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final Item it = items[i];
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(8, 6, 10, 6);

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(0xFF2B2933);
            rowBg.setCornerRadius(dp(ctx, 16f));
            row.setBackground(rowBg);

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = 5;

            if (it.glyphRes != null) {
                int resId = ctx.getResources().getIdentifier(it.glyphRes, "drawable", ctx.getPackageName());
                if (resId != 0) {
                    ImageView iv = new ImageView(ctx);
                    iv.setImageResource(resId);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    iv.setPadding(4, 4, 4, 4);
                    GradientDrawable ib = new GradientDrawable();
                    ib.setShape(GradientDrawable.OVAL);
                    int badgeBase = it.destructive ? 0xFFFFB4AB : theme.accentColor;
                    ib.setColor((0x26 << 24) | (badgeBase & 0x00FFFFFF));
                    iv.setBackground(ib);
                    iv.setColorFilter(badgeBase);
                    LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(24, 24);
                    ivLp.rightMargin = 9;
                    row.addView(iv, ivLp);
                }
            }

            LinearLayout txtCol = new LinearLayout(ctx);
            txtCol.setOrientation(LinearLayout.VERTICAL);
            TextView tv = new TextView(ctx);
            tv.setText(it.label);
            tv.setTypeface(med);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f);
            tv.setTextColor(it.destructive ? 0xFFFFB4AB : ThemeManager.INK_PRIMARY);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            txtCol.addView(tv);

            if (it.subtitle != null && it.subtitle.length() > 0) {
                TextView sub = new TextView(ctx);
                sub.setText(it.subtitle);
                sub.setTypeface(reg);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.2f);
                sub.setTextColor(ThemeManager.INK_SECONDARY);
                sub.setSingleLine(true);
                txtCol.addView(sub);
            }
            row.addView(txtCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissOverlay(root, scrim, sheet);
                    if (onSelect != null) onSelect.onSelect(idx);
                }
            });
            list.addView(row, rLp);
        }

        scroll.addView(list);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheet.addView(scroll, scLp);

        FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.gravity = Gravity.BOTTOM;
        shLp.setMargins(0, 0, 0, 0);
        scrim.addView(sheet, shLp);

        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissOverlay(root, scrim, sheet);
            }
        });

        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        sheet.setTranslationY(180f);
        scrim.animate().alpha(1f).setDuration(180L).start();
        sheet.animate().translationY(0f)
                .setDuration(260L)
                .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                .start();
        return scrim;
    }

    static View showAnchorPopup(final FrameLayout root, Rect anchorInRoot, String header,
                                final Item[] items, ThemeManager theme, final OnItemSelected onSelect) {
        final Context ctx = root.getContext();
        final Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        final FrameLayout scrim = new FrameLayout(ctx);
        scrim.setBackgroundColor(Color.TRANSPARENT);
        scrim.setClickable(true);

        final LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(6, 6, 6, 6);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF224212E);
        bg.setCornerRadius(dp(ctx, 20f));
        bg.setStroke(1, 0x33FFFFFF);
        card.setBackground(bg);

        if (header != null && header.length() > 0) {
            TextView tvH = new TextView(ctx);
            tvH.setText(header);
            tvH.setTypeface(med);
            tvH.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.8f);
            tvH.setTextColor(theme.accentColor);
            tvH.setSingleLine(true);
            tvH.setEllipsize(TextUtils.TruncateAt.END);
            tvH.setPadding(8, 2, 8, 4);
            card.addView(tvH);
        }

        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final Item it = items[i];
            LinearLayout pill = new LinearLayout(ctx);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(8, 6, 10, 6);
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(0xFF302C3B);
            pBg.setCornerRadius(dp(ctx, 14f));
            pill.setBackground(pBg);

            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < items.length - 1) pLp.bottomMargin = 4;

            if (it.glyphRes != null) {
                int resId = ctx.getResources().getIdentifier(it.glyphRes, "drawable", ctx.getPackageName());
                if (resId != 0) {
                    ImageView iv = new ImageView(ctx);
                    iv.setImageResource(resId);
                    iv.setColorFilter(it.destructive ? 0xFFFFB4AB : ThemeManager.INK_PRIMARY);
                    LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(13, 13);
                    ivLp.rightMargin = 6;
                    pill.addView(iv, ivLp);
                }
            }

            TextView tv = new TextView(ctx);
            tv.setText(it.label);
            tv.setTypeface(med);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10.6f);
            tv.setTextColor(it.destructive ? 0xFFFFB4AB : ThemeManager.INK_PRIMARY);
            tv.setSingleLine(true);
            pill.addView(tv);

            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissPopup(root, scrim, card);
                    if (onSelect != null) onSelect.onSelect(idx);
                }
            });
            card.addView(pill, pLp);
        }

        int rootW = root.getWidth() > 0 ? root.getWidth() : 240;
        int rootH = root.getHeight() > 0 ? root.getHeight() : 320;
        int cardW = 128;
        int estH = (header != null ? 20 : 0) + items.length * 28 + 16;

        int left = anchorInRoot.centerX() - cardW / 2;
        if (left < 6) left = 6;
        if (left + cardW > rootW - 6) left = rootW - cardW - 6;

        int top = anchorInRoot.top - estH - 4;
        if (top < 24) {
            top = anchorInRoot.bottom + 4;
        }
        if (top + estH > rootH - 8) top = rootH - estH - 8;

        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.leftMargin = left;
        cLp.topMargin = top;
        scrim.addView(card, cLp);

        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissPopup(root, scrim, card);
            }
        });

        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        card.setScaleX(0.86f);
        card.setScaleY(0.86f);
        card.setAlpha(0f);
        card.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(170L)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();
        return scrim;
    }

    static void dismissOverlay(final FrameLayout root, final View scrim, final View sheet) {
        if (scrim.getParent() == null) return;
        scrim.animate().alpha(0f).setDuration(150L).start();
        sheet.animate().translationY(180f).setDuration(180L).withEndAction(new Runnable() {
            @Override
            public void run() {
                root.removeView(scrim);
            }
        }).start();
    }

    static void dismissPopup(final FrameLayout root, final View scrim, final View card) {
        if (scrim.getParent() == null) return;
        card.animate().scaleX(0.90f).scaleY(0.90f).alpha(0f).setDuration(120L).withEndAction(new Runnable() {
            @Override
            public void run() {
                root.removeView(scrim);
            }
        }).start();
    }

    static int dp(Context ctx, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }
}
