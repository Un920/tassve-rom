package com.android.internal.app;

import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.lang.reflect.Field;

/**
 * Transforms every Android AlertDialog / AlertActivity into a unified Pixel Material 3
 * dark bottom sheet (#1E1C24, 25dp top corners, 0dp bottom corners, centered drag handle,
 * swipe-down-to-dismiss, #2B2933 16dp option cards, live dynamic accent radios/checkboxes
 * and right-aligned M3 pill action buttons).
 */
public final class PixelAlertSheetHelper {
    private static final int SURFACE_SHEET = 0xFF1E1C24;
    private static final int CARD_BG       = 0xFF2B2933;
    private static final int CARD_PRESSED  = 0xFF383543;
    private static final int HANDLE_COLOR  = 0xFF5E5A68;
    private static final int INK_PRIMARY   = 0xFFF4EFF4;
    private static final int INK_HINT      = 0xFF847F90;
    private static final int OFF_CONTROL   = 0xFF8E8A99;
    private static final int DEFAULT_ACCENT    = 0xFFD0BCFF;
    private static final int DEFAULT_ACCENT_ON = 0xFF381E72;

    private static final String TAG_HANDLE = "tassve_bs_handle";
    private static final String TAG_ROW    = "tassve_bs_row";

    // KitKat framework-res internal view IDs
    private static final int ID_PARENT_PANEL     = 0x0102026d;
    private static final int ID_TOP_PANEL        = 0x0102026e;
    private static final int ID_ALERT_TITLE      = 0x01020270;
    private static final int ID_TITLE_DIVIDER    = 0x01020271;
    private static final int ID_BUTTON_PANEL     = 0x01020272;
    private static final int ID_CONTENT_PANEL    = 0x01020275;
    private static final int ID_CUSTOM_PANEL     = 0x01020277;
    private static final int ID_TITLE_DIVIDER_TOP = 0x01020278;

    private PixelAlertSheetHelper() {}

    public static void apply(Context ctx, final DialogInterface di, final Window window,
                             final ListView listView, Button btnPos, Button btnNeg, Button btnNeu) {
        if (ctx == null || window == null) return;
        try {
            final ContentResolver cr = ctx.getContentResolver();
            final int accent = readColor(cr, "tassve_accent_color", DEFAULT_ACCENT);
            final int accentOn = readColor(cr, "tassve_accent_on_color", DEFAULT_ACCENT_ON);
            final float animScale = readAnimScale(cr);

            // 1. Anchor window flush to bottom, edge-to-edge
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            View decor = window.getDecorView();
            if (decor != null) decor.setPadding(0, 0, 0, 0);
            View contentRoot = window.findViewById(android.R.id.content);
            if (contentRoot != null) contentRoot.setPadding(0, 0, 0, 0);

            WindowManager.LayoutParams lp = window.getAttributes();
            if (lp != null) {
                lp.gravity = Gravity.BOTTOM | Gravity.FILL_HORIZONTAL;
                lp.width = WindowManager.LayoutParams.MATCH_PARENT;
                lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
                lp.dimAmount = 0.62f;
                lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                lp.x = 0;
                lp.y = 0;
                lp.horizontalMargin = 0f;
                lp.verticalMargin = 0f;
                if ((lp.flags & WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) == 0) {
                    lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
                }
                window.setAttributes(lp);
            }
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);

            // 2. Unified #1E1C24 sheet background (25dp top, 0dp bottom, zero border)
            final View parentRaw = window.findViewById(ID_PARENT_PANEL);
            if (!(parentRaw instanceof LinearLayout)) return;
            final LinearLayout parentPanel = (LinearLayout) parentRaw;

            clearBg(window.findViewById(ID_TOP_PANEL));
            clearBg(window.findViewById(ID_CONTENT_PANEL));
            clearBg(window.findViewById(ID_CUSTOM_PANEL));
            clearBg(window.findViewById(ID_BUTTON_PANEL));

            ViewGroup.LayoutParams pLp = parentPanel.getLayoutParams();
            if (pLp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mp = (ViewGroup.MarginLayoutParams) pLp;
                mp.leftMargin = 0;
                mp.rightMargin = 0;
                mp.bottomMargin = 0;
                mp.topMargin = 0;
                parentPanel.setLayoutParams(mp);
            }

            float topR = dpF(ctx, 25f);
            GradientDrawable sheetBg = new GradientDrawable();
            sheetBg.setColor(SURFACE_SHEET);
            sheetBg.setCornerRadii(new float[] { topR, topR, topR, topR, 0f, 0f, 0f, 0f });
            parentPanel.setBackground(sheetBg);

            // 3. Max-height cap (~80% screen height so tall lists scroll cleanly with visible scrim)
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            final int maxSheetH = Math.round(dm.heightPixels * 0.80f);
            final boolean[] heightCapped = new boolean[] { false };
            final Rect visFrame = new Rect();
            parentPanel.getViewTreeObserver().addOnGlobalLayoutListener(
                    new ViewTreeObserver.OnGlobalLayoutListener() {
                        @Override
                        public void onGlobalLayout() {
                            if (heightCapped[0]) return;
                            try {
                                int h = parentPanel.getHeight();
                                if (h <= maxSheetH) return;
                                View d = window.getDecorView();
                                if (d != null) {
                                    d.getWindowVisibleDisplayFrame(visFrame);
                                    if (visFrame.height() > 0 && visFrame.height() <= maxSheetH) {
                                        return;
                                    }
                                }
                                WindowManager.LayoutParams wlp = window.getAttributes();
                                if (wlp != null) {
                                    heightCapped[0] = true;
                                    wlp.height = maxSheetH;
                                    window.setAttributes(wlp);
                                }
                            } catch (Throwable ignored) {}
                        }
                    });

            // 4. Centered drag handle pill (32dp x 3dp, #5E5A68) + swipe-down-to-dismiss
            FrameLayout handleWrap = null;
            if (parentPanel.findViewWithTag(TAG_HANDLE) == null) {
                handleWrap = new FrameLayout(ctx);
                handleWrap.setTag(TAG_HANDLE);
                View pill = new View(ctx);
                GradientDrawable pd = new GradientDrawable();
                pd.setColor(HANDLE_COLOR);
                pd.setCornerRadius(dpF(ctx, 2f));
                pill.setBackground(pd);
                FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                        dp(ctx, 32), dp(ctx, 3), Gravity.CENTER);
                handleWrap.addView(pill, pillLp);
                parentPanel.addView(handleWrap, 0, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 20)));
            }

            View topPanel = window.findViewById(ID_TOP_PANEL);
            View.OnTouchListener dragListener = new SwipeDismissListener(ctx, parentPanel, di, animScale);
            if (handleWrap != null) handleWrap.setOnTouchListener(dragListener);
            if (topPanel != null) topPanel.setOnTouchListener(dragListener);

            // 5. Title & divider cleanup
            View td1 = window.findViewById(ID_TITLE_DIVIDER);
            if (td1 != null) td1.setVisibility(View.GONE);
            View td2 = window.findViewById(ID_TITLE_DIVIDER_TOP);
            if (td2 != null) td2.setVisibility(View.GONE);
            View titleRaw = window.findViewById(ID_ALERT_TITLE);
            if (titleRaw instanceof TextView) {
                TextView tvTitle = (TextView) titleRaw;
                tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                tvTitle.setTextColor(INK_PRIMARY);
                tvTitle.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            }

            // 6. Option cards + dynamic accent radio/checkbox controls
            if (listView != null) {
                styleListView(ctx, listView, accent, accentOn);
            }

            // 7. Right-aligned M3 pill action buttons
            styleButtons(ctx, window.findViewById(ID_BUTTON_PANEL), btnNeu, btnNeg, btnPos, accent, accentOn);

            // 8. EditText polish inside customPanel
            View customPanel = window.findViewById(ID_CUSTOM_PANEL);
            View customInner = window.findViewById(android.R.id.custom);
            if (customPanel != null && customPanel.getVisibility() != View.GONE) {
                boolean hasStyledEdit = styleEditTexts(ctx, customPanel);
                if (hasStyledEdit && customInner != null
                        && customInner.getPaddingLeft() == 0 && customInner.getPaddingRight() == 0) {
                    customInner.setPadding(dp(ctx, 16), dp(ctx, 2), dp(ctx, 16), dp(ctx, 4));
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void clearBg(View v) {
        if (v != null) v.setBackground(null);
    }

    private static void styleListView(final Context ctx, final ListView listView,
                                      final int accent, final int accentOn) {
        listView.setPadding(dp(ctx, 12), dp(ctx, 2), dp(ctx, 12), dp(ctx, 6));
        listView.setClipToPadding(false);
        listView.setDivider(new ColorDrawable(Color.TRANSPARENT));
        listView.setDividerHeight(dp(ctx, 6));
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setVerticalScrollBarEnabled(false);

        final int choiceMode = listView.getChoiceMode();
        listView.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                styleRow(ctx, child, choiceMode, accent, accentOn);
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {}
        });

        for (int i = 0; i < listView.getChildCount(); i++) {
            styleRow(ctx, listView.getChildAt(i), choiceMode, accent, accentOn);
        }
    }

    private static void styleRow(Context ctx, View child, int choiceMode, int accent, int accentOn) {
        if (child == null) return;
        if (!(child instanceof TextView) && child.getId() != android.R.id.text1) return;
        if (TAG_ROW.equals(child.getTag(ID_PARENT_PANEL))) return;

        float r = dpF(ctx, 16f);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] { android.R.attr.state_pressed }, roundRect(CARD_PRESSED, r));
        bg.addState(new int[0], roundRect(CARD_BG, r));
        child.setBackground(bg);
        child.setPadding(dp(ctx, 14), dp(ctx, 9), dp(ctx, 14), dp(ctx, 9));

        if (child instanceof TextView) {
            TextView tv = (TextView) child;
            tv.setTextColor(INK_PRIMARY);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        if (child instanceof CheckedTextView && choiceMode != ListView.CHOICE_MODE_NONE) {
            CheckedTextView ctv = (CheckedTextView) child;
            ctv.setCheckMarkDrawable(null);
            boolean isMulti = (choiceMode == ListView.CHOICE_MODE_MULTIPLE);
            PixelChoiceDrawable d = new PixelChoiceDrawable(ctx, isMulti, accent, accentOn);
            ctv.setCompoundDrawablesWithIntrinsicBounds(d, null, null, null);
            ctv.setCompoundDrawablePadding(dp(ctx, 12));
            ctv.refreshDrawableState();
        }
        try {
            child.setTag(ID_PARENT_PANEL, TAG_ROW);
        } catch (Throwable ignored) {}
    }

    private static void styleButtons(Context ctx, View buttonPanel, Button btnNeu, Button btnNeg,
                                     Button btnPos, int accent, int accentOn) {
        Button[] ordered = new Button[] { btnNeu, btnNeg, btnPos };
        LinearLayout bar = null;
        int firstVis = -1;
        for (int i = 0; i < ordered.length; i++) {
            Button b = ordered[i];
            if (b == null || b.getVisibility() != View.VISIBLE) continue;
            if (firstVis == -1) firstVis = i;
            if (bar == null && b.getParent() instanceof LinearLayout) {
                bar = (LinearLayout) b.getParent();
            }
            boolean isPrimary = (b == btnPos);
            float r = dpF(ctx, 18f);
            StateListDrawable sld = new StateListDrawable();
            if (isPrimary) {
                sld.addState(new int[] { android.R.attr.state_pressed },
                        roundRect(darken(accent, 0.16f), r));
                sld.addState(new int[0], roundRect(accent, r));
                b.setTextColor(accentOn);
            } else {
                sld.addState(new int[] { android.R.attr.state_pressed },
                        roundRect(CARD_PRESSED, r));
                sld.addState(new int[0], roundRect(CARD_BG, r));
                b.setTextColor(accent);
            }
            b.setBackground(sld);
            b.setAllCaps(false);
            b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(dp(ctx, 34));
            b.setMinimumHeight(dp(ctx, 34));
            b.setPadding(dp(ctx, 16), 0, dp(ctx, 16), 0);

            ViewGroup.LayoutParams rawLp = b.getLayoutParams();
            if (rawLp instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) rawLp;
                blp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                blp.height = dp(ctx, 34);
                blp.weight = 0f;
                blp.leftMargin = (i == firstVis) ? 0 : dp(ctx, 8);
                blp.rightMargin = 0;
                blp.topMargin = 0;
                blp.bottomMargin = 0;
                b.setLayoutParams(blp);
            }
        }
        if (bar != null) {
            bar.setShowDividers(LinearLayout.SHOW_DIVIDER_NONE);
            bar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(ctx, 16), dp(ctx, 8), dp(ctx, 16), dp(ctx, 4));
        }
        if (buttonPanel instanceof LinearLayout) {
            ((LinearLayout) buttonPanel).setShowDividers(LinearLayout.SHOW_DIVIDER_NONE);
        }
    }

    private static boolean styleEditTexts(Context ctx, View v) {
        boolean found = false;
        if (v instanceof EditText) {
            EditText et = (EditText) v;
            found = true;
            if (!(et.getBackground() instanceof GradientDrawable)) {
                et.setBackground(roundRect(CARD_BG, dpF(ctx, 14f)));
                et.setTextColor(INK_PRIMARY);
                et.setHintTextColor(INK_HINT);
                et.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (styleEditTexts(ctx, vg.getChildAt(i))) found = true;
            }
        }
        return found;
    }

    private static final class SwipeDismissListener implements View.OnTouchListener {
        private final View mSheet;
        private final DialogInterface mDi;
        private final float mAnimScale;
        private final int mDismissDist;
        private final float mDismissVel;
        private float mStartY;
        private float mLastDy;
        private VelocityTracker mVt;
        private boolean mDismissing;

        SwipeDismissListener(Context ctx, View sheet, DialogInterface di, float animScale) {
            mSheet = sheet;
            mDi = di;
            mAnimScale = animScale;
            mDismissDist = dp(ctx, 40);
            mDismissVel = dpF(ctx, 320f);
        }

        @Override
        public boolean onTouch(View v, MotionEvent ev) {
            if (mDismissing || mDi == null) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                mStartY = ev.getRawY();
                mLastDy = 0f;
                if (mVt != null) mVt.recycle();
                mVt = VelocityTracker.obtain();
                mVt.addMovement(ev);
                return true;
            }
            if (mVt != null) mVt.addMovement(ev);
            if (action == MotionEvent.ACTION_MOVE) {
                float dy = ev.getRawY() - mStartY;
                if (dy < 0f) dy = 0f;
                mLastDy = dy;
                mSheet.setTranslationY(dy);
                int sh = Math.max(1, mSheet.getHeight());
                float frac = Math.min(1f, dy / (float) sh);
                mSheet.setAlpha(1f - 0.25f * frac);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                float vy = 0f;
                if (mVt != null) {
                    mVt.computeCurrentVelocity(1000);
                    vy = mVt.getYVelocity();
                    mVt.recycle();
                    mVt = null;
                }
                int sh = Math.max(1, mSheet.getHeight());
                boolean shouldDismiss = isCancelable(mDi)
                        && (mLastDy > Math.max(mDismissDist, sh * 0.28f) || vy > mDismissVel);
                if (shouldDismiss) {
                    mDismissing = true;
                    long dur = Math.round(150f * mAnimScale);
                    if (dur <= 0L) {
                        try { mDi.cancel(); } catch (Throwable ignored) {}
                    } else {
                        mSheet.animate().translationY(sh).alpha(0f).setDuration(dur)
                                .setInterpolator(new DecelerateInterpolator(1.2f))
                                .withEndAction(new Runnable() {
                                    @Override
                                    public void run() {
                                        try { mDi.cancel(); } catch (Throwable ignored) {}
                                    }
                                }).start();
                    }
                } else {
                    long dur = Math.round(170f * mAnimScale);
                    if (dur <= 0L) {
                        mSheet.setTranslationY(0f);
                        mSheet.setAlpha(1f);
                    } else {
                        mSheet.animate().translationY(0f).alpha(1f).setDuration(dur)
                                .setInterpolator(new DecelerateInterpolator(2.0f)).start();
                    }
                }
                return true;
            }
            return false;
        }
    }

    private static boolean isCancelable(DialogInterface di) {
        if (!(di instanceof Dialog)) return true;
        try {
            Field f = Dialog.class.getDeclaredField("mCancelable");
            f.setAccessible(true);
            return f.getBoolean(di);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Pure-Canvas M3 radio/checkbox drawable tinted dynamically with active system accent. */
    private static final class PixelChoiceDrawable extends Drawable {
        private final boolean mMulti;
        private final int mAccent;
        private final int mAccentOn;
        private final int mSize;
        private final float mStroke;
        private final float mCheckStroke;
        private final float mCheckRadius;
        private boolean mChecked;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final Path mPath = new Path();

        PixelChoiceDrawable(Context ctx, boolean multi, int accent, int accentOn) {
            mMulti = multi;
            mAccent = accent;
            mAccentOn = accentOn;
            mSize = dp(ctx, 18);
            mStroke = dpF(ctx, 1.8f);
            mCheckStroke = dpF(ctx, 2.0f);
            mCheckRadius = dpF(ctx, 3.5f);
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean checked = false;
            if (state != null) {
                for (int s : state) {
                    if (s == android.R.attr.state_checked) {
                        checked = true;
                        break;
                    }
                }
            }
            if (checked != mChecked) {
                mChecked = checked;
                invalidateSelf();
                return true;
            }
            return false;
        }

        @Override
        public int getIntrinsicWidth() {
            return mSize;
        }

        @Override
        public int getIntrinsicHeight() {
            return mSize;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float half = Math.min(b.width(), b.height()) * 0.5f - mStroke * 0.7f;
            if (half <= 1f) return;

            if (!mMulti) {
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(mStroke);
                mPaint.setColor(mChecked ? mAccent : OFF_CONTROL);
                c.drawCircle(cx, cy, half, mPaint);
                if (mChecked) {
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setColor(mAccent);
                    c.drawCircle(cx, cy, half * 0.52f, mPaint);
                }
            } else {
                float box = half * 0.96f;
                mRect.set(cx - box, cy - box, cx + box, cy + box);
                if (mChecked) {
                    mPaint.setStyle(Paint.Style.FILL);
                    mPaint.setColor(mAccent);
                    c.drawRoundRect(mRect, mCheckRadius, mCheckRadius, mPaint);
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(mCheckStroke);
                    mPaint.setStrokeCap(Paint.Cap.ROUND);
                    mPaint.setStrokeJoin(Paint.Join.ROUND);
                    mPaint.setColor(mAccentOn);
                    mPath.reset();
                    mPath.moveTo(cx - box * 0.50f, cy + box * 0.04f);
                    mPath.lineTo(cx - box * 0.14f, cy + box * 0.42f);
                    mPath.lineTo(cx + box * 0.54f, cy - box * 0.36f);
                    c.drawPath(mPath, mPaint);
                } else {
                    mPaint.setStyle(Paint.Style.STROKE);
                    mPaint.setStrokeWidth(mStroke);
                    mPaint.setColor(OFF_CONTROL);
                    c.drawRoundRect(mRect, mCheckRadius, mCheckRadius, mPaint);
                }
            }
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(ColorFilter cf) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static int readColor(ContentResolver cr, String key, int fallback) {
        try {
            String s = Settings.System.getString(cr, key);
            if (s != null && s.length() > 0) return Color.parseColor(s);
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static float readAnimScale(ContentResolver cr) {
        try {
            float s = Settings.Global.getFloat(cr, "animator_duration_scale", 0.5f);
            if (s < 0f) return 0f;
            if (s > 2f) return 2f;
            return s;
        } catch (Throwable ignored) {
            return 0.5f;
        }
    }

    private static GradientDrawable roundRect(int color, float radius) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(radius);
        return gd;
    }

    private static int darken(int color, float frac) {
        float m = 1f - frac;
        return Color.rgb(
                Math.round(Color.red(color) * m),
                Math.round(Color.green(color) * m),
                Math.round(Color.blue(color) * m));
    }

    private static int dp(Context ctx, float d) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, d, ctx.getResources().getDisplayMetrics()));
    }

    private static float dpF(Context ctx, float d) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, d, ctx.getResources().getDisplayMetrics());
    }
}
