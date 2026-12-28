package com.android.systemui.tassve;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/**
 * Lightweight rounded-corner clipping FrameLayout for Recents card previews.
 * Uses Path.clipPath so full-bleed thumbnails clip cleanly to 14dp corners with ZERO
 * extra offscreen ARGB_8888 bitmap allocation on 270 MB RAM.
 */
public final class RoundedClipFrameLayout extends FrameLayout {
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();
    private float mRadiusPx;

    public RoundedClipFrameLayout(Context context) {
        this(context, null, 0);
    }

    public RoundedClipFrameLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public RoundedClipFrameLayout(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        float d = context.getResources().getDisplayMetrics().density;
        mRadiusPx = Math.round(14f * (d > 0f ? d : 0.75f));
        setWillNotDraw(false);
    }

    public void setCornerRadiusPx(float r) {
        mRadiusPx = r;
        rebuildPath(getWidth(), getHeight());
        invalidate();
    }

    private void rebuildPath(int w, int h) {
        mPath.reset();
        if (w > 0 && h > 0) {
            mRect.set(0f, 0f, w, h);
            mPath.addRoundRect(mRect, mRadiusPx, mRadiusPx, Path.Direction.CW);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildPath(w, h);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (mRadiusPx > 0f && getWidth() > 0 && getHeight() > 0) {
            int save = canvas.save();
            canvas.clipPath(mPath);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        } else {
            super.dispatchDraw(canvas);
        }
    }
}
