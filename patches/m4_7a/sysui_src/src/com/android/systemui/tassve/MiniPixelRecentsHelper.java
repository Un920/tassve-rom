package com.android.systemui.tassve;

import android.app.ActivityManager;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Milestone 4.7A Pixel Recents Helper:
 *  - Flat Material 3 tonal "Clear all" pill (#2B2933 fill, #D0BCFF Google Sans Medium text,
 *    ZERO border/shadow/gradient, exact vertical/horizontal centering)
 *  - Strictly hides "Clear all" (View.GONE) when task list is empty
 *  - BitmapShader rounded full-bleed CENTER_CROP thumbnail drawable (silky 14dp corners on
 *    both software PixelFlinger and GPU renderers — ZERO square edges or dead margins!)
 *  - Centers the most recent card in the horizontal carousel on open + smooth scale-in motion
 */
public final class MiniPixelRecentsHelper {
    private static final String TAG_CLEAR = "mp_recents_clear";
    private static final int BLUR_W = 60;
    private static final int BLUR_H = 80;
    private static Bitmap sCachedBlurWp;
    private static int sCachedWpGen = -1;

    private static Bitmap getBakedBlurredWallpaper(Context ctx) {
        try {
            WallpaperManager wm = WallpaperManager.getInstance(ctx);
            Drawable d = wm.getDrawable();
            if (d == null) return null;
            int gen = (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null)
                    ? ((BitmapDrawable) d).getBitmap().getGenerationId()
                    : d.hashCode();
            if (sCachedBlurWp != null && !sCachedBlurWp.isRecycled() && sCachedWpGen == gen) {
                return sCachedBlurWp;
            }
            Bitmap small = Bitmap.createBitmap(BLUR_W, BLUR_H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            if (d instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) d).getBitmap();
                if (src != null && !src.isRecycled()) {
                    c.drawBitmap(src, new Rect(0, 0, src.getWidth(), src.getHeight()),
                            new Rect(0, 0, BLUR_W, BLUR_H), null);
                }
            } else {
                d.setBounds(0, 0, BLUR_W, BLUR_H);
                d.draw(c);
            }
            int[] px = new int[BLUR_W * BLUR_H];
            int[] tmp = new int[BLUR_W * BLUR_H];
            small.getPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
            for (int pass = 0; pass < 4; pass++) {
                blurH(px, tmp, BLUR_W, BLUR_H, 4);
                blurV(tmp, px, BLUR_W, BLUR_H, 4);
            }
            // Light translucent dark veil (~22% tint) so blurred wallpaper shines through Recents
            final int tintA = 0x38, invA = 255 - tintA;
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                int r = (((p >> 16) & 0xFF) * invA) / 255;
                int g = (((p >> 8) & 0xFF) * invA) / 255;
                int b = ((p & 0xFF) * invA) / 255;
                px[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
            small.setPixels(px, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
            if (sCachedBlurWp != null && !sCachedBlurWp.isRecycled()) sCachedBlurWp.recycle();
            sCachedBlurWp = small;
            sCachedWpGen = gen;
            return sCachedBlurWp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void blurH(int[] src, int[] dst, int w, int h, int radius) {
        int span = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int x = i < 0 ? 0 : (i >= w ? w - 1 : i);
                int p = src[row + x];
                rSum += (p >> 16) & 0xFF; gSum += (p >> 8) & 0xFF; bSum += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = 0xFF000000 | ((rSum / span) << 16) | ((gSum / span) << 8) | (bSum / span);
                int xOut = x - radius; if (xOut < 0) xOut = 0;
                int xIn = x + radius + 1; if (xIn >= w) xIn = w - 1;
                int pOut = src[row + xOut], pIn = src[row + xIn];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    private static void blurV(int[] src, int[] dst, int w, int h, int radius) {
        int span = radius * 2 + 1;
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int y = i < 0 ? 0 : (i >= h ? h - 1 : i);
                int p = src[y * w + x];
                rSum += (p >> 16) & 0xFF; gSum += (p >> 8) & 0xFF; bSum += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xFF000000 | ((rSum / span) << 16) | ((gSum / span) << 8) | (bSum / span);
                int yOut = y - radius; if (yOut < 0) yOut = 0;
                int yIn = y + radius + 1; if (yIn >= h) yIn = h - 1;
                int pOut = src[yOut * w + x], pIn = src[yIn * w + x];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    private static void applyBakedBlurScrim(ViewGroup recentsRoot) {
        if (recentsRoot == null) return;
        int bgId = recentsRoot.getResources().getIdentifier("recents_bg_protect", "id", recentsRoot.getContext().getPackageName());
        View scrim = bgId != 0 ? recentsRoot.findViewById(bgId) : recentsRoot;
        if (scrim == null) return;
        Bitmap blurred = getBakedBlurredWallpaper(recentsRoot.getContext());
        if (blurred != null && !blurred.isRecycled()) {
            BitmapDrawable bd = new BitmapDrawable(recentsRoot.getResources(), blurred);
            bd.setFilterBitmap(true);
            scrim.setBackground(bd);
        } else {
            scrim.setBackgroundColor(0x66000000);
        }
    }

    private static final class RoundedThumbDrawable extends Drawable {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final BitmapShader mShader;
        private final Matrix mMatrix = new Matrix();
        private final RectF mDst = new RectF();
        private final int mBmpW;
        private final int mBmpH;
        private final float mRadius;

        RoundedThumbDrawable(Bitmap bmp, float radiusPx) {
            mBmpW = bmp.getWidth();
            mBmpH = bmp.getHeight();
            mRadius = radiusPx;
            mShader = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            mPaint.setShader(mShader);
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            mDst.set(b);
            if (mBmpW <= 0 || mBmpH <= 0 || b.width() <= 0 || b.height() <= 0) return;
            float scaleX = b.width() / (float) mBmpW;
            float scaleY = b.height() / (float) mBmpH;
            float scale = Math.max(scaleX, scaleY); // CENTER_CROP: fill 100% edge-to-edge!
            float dx = (b.width() - mBmpW * scale) * 0.5f;
            float dy = (b.height() - mBmpH * scale) * 0.5f;
            mMatrix.setScale(scale, scale);
            mMatrix.postTranslate(dx + b.left, dy + b.top);
            mShader.setLocalMatrix(mMatrix);
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRoundRect(mDst, mRadius, mRadius, mPaint);
        }

        @Override
        public int getIntrinsicWidth() {
            return mBmpW;
        }

        @Override
        public int getIntrinsicHeight() {
            return mBmpH;
        }

        @Override
        public void setAlpha(int alpha) {
            mPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            mPaint.setColorFilter(cf);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    public static void applyRoundedThumbnail(ImageView iv, Drawable src) {
        if (iv == null || src == null) return;
        float d = iv.getContext().getResources().getDisplayMetrics().density;
        if (d <= 0f) d = 0.75f;
        if (src instanceof BitmapDrawable) {
            Bitmap bmp = ((BitmapDrawable) src).getBitmap();
            if (bmp != null && !bmp.isRecycled()) {
                iv.setScaleType(ImageView.ScaleType.FIT_XY);
                iv.setImageDrawable(new RoundedThumbDrawable(bmp, Math.round(14f * d)));
                return;
            }
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageDrawable(src);
    }

    public static void attachRecentsClearPill(final ViewGroup recentsRoot) {
        if (recentsRoot == null) return;
        final Context ctx = recentsRoot.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        if (d <= 0f) d = 0.75f;

        if (recentsRoot.findViewWithTag(TAG_CLEAR) != null) return;

        final TextView btn = new TextView(ctx);
        btn.setTag(TAG_CLEAR);
        btn.setText("Clear all");
        PixelFont.applyMedium(btn);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.round(12.5f * d));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(Math.round(22 * d), 0, Math.round(22 * d), 0);
        btn.setVisibility(View.GONE);

        styleClearPill(ctx, btn);

        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                    if (am != null) {
                        List<ActivityManager.RecentTaskInfo> tasks = am.getRecentTasks(16, ActivityManager.RECENT_IGNORE_UNAVAILABLE);
                        Method removeTask = ActivityManager.class.getDeclaredMethod("removeTask", int.class, int.class);
                        if (tasks != null) {
                            for (ActivityManager.RecentTaskInfo info : tasks) {
                                if (info.persistentId > 0) {
                                    removeTask.invoke(am, info.persistentId, 0);
                                }
                            }
                        }
                    }
                    Method dismiss = recentsRoot.getClass().getMethod("dismissAndGoBack");
                    dismiss.invoke(recentsRoot);
                } catch (Throwable ignored) {
                }
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(34 * d),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(18 * d);
        recentsRoot.addView(btn, lp);
    }

    private static void styleClearPill(Context ctx, TextView btn) {
        float d = ctx.getResources().getDisplayMetrics().density;
        if (d <= 0f) d = 0.75f;
        int accent = 0xFFD0BCFF;
        try {
            String hex = Settings.System.getString(ctx.getContentResolver(), "tassve_accent_color");
            if (hex != null && hex.trim().length() > 0) {
                hex = hex.trim();
                accent = Color.parseColor(hex.startsWith("#") ? hex : "#" + hex);
            }
        } catch (Throwable ignored) {
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF2B2933);
        bg.setCornerRadius(Math.round(17 * d));
        btn.setBackground(bg);
        btn.setTextColor(accent);
    }

    public static void updateEmptyState(ViewGroup recentsRoot, int taskCount) {
        if (recentsRoot == null) return;
        View pill = recentsRoot.findViewWithTag(TAG_CLEAR);
        if (pill == null) return;
        if (pill instanceof TextView) {
            styleClearPill(recentsRoot.getContext(), (TextView) pill);
        }
        int target = (taskCount > 0) ? View.VISIBLE : View.GONE;
        if (pill.getVisibility() != target) {
            pill.setVisibility(target);
            if (target == View.VISIBLE) {
                pill.setAlpha(0f);
                pill.animate().alpha(1f).setDuration(180).start();
            }
        }
        if (taskCount > 0) {
            centerLatestCard(recentsRoot);
        }
    }

    /**
     * Exact horizontal scroll offset centering the MOST RECENT task card dead center
     * inside RecentsHorizontalScrollView (replaces KitKat's broken width-diff formula).
     */
    public static int getMostRecentScrollX(View hsv, ViewGroup linear) {
        if (hsv == null || linear == null) return 0;
        int n = linear.getChildCount();
        if (n <= 0) return 0;
        View last = linear.getChildAt(n - 1);
        if (last.getWidth() > 0 && hsv.getWidth() > 0) {
            int pad = Math.max(0, (hsv.getWidth() - last.getWidth()) / 2);
            if (linear.getPaddingLeft() != pad || linear.getPaddingRight() != pad) {
                linear.setPadding(pad, linear.getPaddingTop(), pad, linear.getPaddingBottom());
                int left = pad;
                for (int i = 0; i < n - 1; i++) {
                    left += linear.getChildAt(i).getWidth();
                }
                return Math.max(0, left + last.getWidth() / 2 - hsv.getWidth() / 2);
            }
        }
        int center = linear.getLeft() + last.getLeft() + last.getWidth() / 2;
        int target = center - hsv.getWidth() / 2;
        return Math.max(0, target);
    }

    public static void animateCardLaunch(View card) {
        if (card == null) return;
        card.animate().cancel();
        card.animate()
                .scaleX(1.16f)
                .scaleY(1.16f)
                .alpha(0.0f)
                .setDuration(260L)
                .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                .start();
    }

    private static void centerLatestCard(final ViewGroup recentsRoot) {
        int cid = recentsRoot.getResources().getIdentifier("recents_container", "id", recentsRoot.getContext().getPackageName());
        final View container = cid != 0 ? recentsRoot.findViewById(cid) : null;
        if (container instanceof HorizontalScrollView) {
            final HorizontalScrollView hsv = (HorizontalScrollView) container;
            hsv.post(new Runnable() {
                @Override
                public void run() {
                    if (hsv.getChildCount() > 0 && hsv.getChildAt(0) instanceof ViewGroup) {
                        ViewGroup inner = (ViewGroup) hsv.getChildAt(0);
                        int targetX = getMostRecentScrollX(hsv, inner);
                        hsv.scrollTo(targetX, 0);
                    }
                }
            });
        }
    }

    public static void animateCarouselOpen(ViewGroup recentsRoot) {
        if (recentsRoot == null) return;
        applyBakedBlurScrim(recentsRoot);
        centerLatestCard(recentsRoot);
        int cid = recentsRoot.getResources().getIdentifier("recents_container", "id", recentsRoot.getContext().getPackageName());
        int bgId = recentsRoot.getResources().getIdentifier("recents_bg_protect", "id", recentsRoot.getContext().getPackageName());
        View container = cid != 0 ? recentsRoot.findViewById(cid) : null;
        View scrim = bgId != 0 ? recentsRoot.findViewById(bgId) : null;
        if (scrim != null) {
            scrim.animate().cancel();
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(240L)
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel()).start();
        }
        if (container != null) {
            container.animate().cancel();
            container.setScaleX(1.12f);
            container.setScaleY(1.12f);
            container.setAlpha(0.0f);
            container.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(1.0f)
                    .setDuration(280L)
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                    .start();
        }
    }
}
