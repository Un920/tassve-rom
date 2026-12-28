package com.tassve.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

/**
 * Lightweight Pixel Home-return morph overlay (#16):
 *  - When returning from an app whose icon is on the current Home page:
 *    smoothly shrinks a rounded app window into the exact icon bounds with corner-radius morph.
 *  - When returning from an app NOT on the current Home page:
 *    smoothly scales down toward screen center and fades out cleanly.
 *  Zero full-screen bitmap allocations (ARMv6 / 270 MB RAM safe).
 */
final class AppReturnMorphOverlay extends View {
    private final Paint mCardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF mCurRect = new RectF();
    private final RectF mIconDst = new RectF();
    private final Bitmap mIcon;
    private final Rect mTarget;
    private final boolean mToIcon;
    private float mProgress = 0f;

    private AppReturnMorphOverlay(Context context, Bitmap icon, Rect targetInRoot) {
        super(context);
        mIcon = icon;
        mTarget = targetInRoot;
        mToIcon = (targetInRoot != null && targetInRoot.width() > 4 && targetInRoot.height() > 4);
        mCardPaint.setColor(0xFF1D1B24);
        mCardPaint.setStyle(Paint.Style.FILL);
        setClickable(false);
        setFocusable(false);
    }

    static void play(final ViewGroup root, final View homeLayer, Bitmap icon,
                     final Rect targetInRoot, final Runnable onArrive) {
        if (root == null) return;
        final AppReturnMorphOverlay overlay = new AppReturnMorphOverlay(root.getContext(), icon, targetInRoot);
        root.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (homeLayer != null) {
            homeLayer.animate().cancel();
            homeLayer.setScaleX(1.06f);
            homeLayer.setScaleY(1.06f);
            homeLayer.setAlpha(0.72f);
            homeLayer.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(1.0f)
                    .setDuration(350L)
                    .setInterpolator(PixelPathInterpolator.emphasizedDecel())
                    .start();
        }

        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(320L);
        anim.setInterpolator(PixelPathInterpolator.emphasized());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                overlay.mProgress = ((Float) animation.getAnimatedValue()).floatValue();
                overlay.invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                root.removeView(overlay);
                if (onArrive != null) onArrive.run();
            }
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float t = mProgress;
        float radius;
        float cardAlpha;
        float iconAlpha;

        if (mToIcon) {
            float l = mTarget.left * t;
            float top = mTarget.top * t;
            float r = w + (mTarget.right - w) * t;
            float b = h + (mTarget.bottom - h) * t;
            mCurRect.set(l, top, r, b);
            radius = Math.min(mCurRect.width(), mCurRect.height()) * 0.24f * t;
            // Fade card smoothly away right as it seats into the Home icon
            cardAlpha = t < 0.72f ? (1f - t * 0.35f) : Math.max(0f, (1f - t) / 0.28f * 0.75f);
            iconAlpha = Math.min(1f, t * 1.8f) * (t > 0.80f ? (1f - t) / 0.20f : 1f);
        } else {
            float sc = 1.0f - 0.16f * t; // 1.0 -> 0.84 matching AOSP/Pixel wallpaper_open_exit!
            float cw = w * sc;
            float ch = h * sc;
            float l = (w - cw) * 0.5f;
            float top = (h - ch) * 0.5f;
            mCurRect.set(l, top, l + cw, top + ch);
            radius = 22f * t;
            cardAlpha = 1f - t;
            iconAlpha = cardAlpha;
        }

        mCardPaint.setAlpha(Math.round(255f * clamp01(cardAlpha)));
        canvas.drawRoundRect(mCurRect, radius, radius, mCardPaint);

        if (mIcon != null && !mIcon.isRecycled() && iconAlpha > 0.02f) {
            float iconSz = mToIcon
                    ? Math.min(mCurRect.width(), mCurRect.height()) * (0.38f + 0.58f * t)
                    : Math.min(w, h) * 0.18f;
            float cx = mCurRect.centerX();
            float cy = mCurRect.centerY();
            mIconDst.set(cx - iconSz * 0.5f, cy - iconSz * 0.5f, cx + iconSz * 0.5f, cy + iconSz * 0.5f);
            mIconPaint.setAlpha(Math.round(255f * clamp01(iconAlpha)));
            canvas.drawBitmap(mIcon, null, mIconDst, mIconPaint);
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
