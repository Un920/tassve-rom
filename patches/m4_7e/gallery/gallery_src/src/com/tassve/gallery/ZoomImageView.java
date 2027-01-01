package com.tassve.gallery;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Pinch-to-zoom, double-tap zoom, pan, single-tap chrome toggle, and
 * interactive vertical drag-down-to-dismiss matching Pixel Photos.
 */
final class ZoomImageView extends View {
    interface Listener {
        void onSingleTap();
        void onDragDismissProgress(float progress, float dy);
        void onDragDismissFinish(boolean dismiss);
    }

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix mDrawMatrix = new Matrix();
    private final ScaleGestureDetector mScaleDet;
    private final GestureDetector mGestDet;

    private Bitmap mBmp;
    private float mBaseScale = 1f;
    private float mZoom = 1f;
    private float mPanX = 0f, mPanY = 0f;
    private float mDragY = 0f;
    private boolean mDraggingDismiss = false;
    private float mLastX, mLastY;
    private int mActivePtr = -1;
    private float mAnimScale = 0.5f;
    private Listener mListener;
    private ValueAnimator mZoomAnim;

    ZoomImageView(Context ctx) {
        super(ctx);
        mScaleDet = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float next = Math.max(1f, Math.min(4f, mZoom * d.getScaleFactor()));
                mZoom = next;
                clampPan();
                invalidate();
                return true;
            }
        });
        mGestDet = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (mListener != null) mListener.onSingleTap();
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                float target = mZoom > 1.25f ? 1f : 2.5f;
                animateZoom(target);
                return true;
            }
        });
    }

    void setListener(Listener l) { mListener = l; }
    void setAnimScale(float s) { mAnimScale = s; }

    void setBitmap(Bitmap b) {
        mBmp = b;
        mZoom = 1f;
        mPanX = 0f;
        mPanY = 0f;
        mDragY = 0f;
        computeBase();
        invalidate();
    }

    void resetZoom() {
        mZoom = 1f;
        mPanX = 0f;
        mPanY = 0f;
        invalidate();
    }

    boolean isZoomed() { return mZoom > 1.05f; }

    private void animateZoom(float target) {
        if (mZoomAnim != null) mZoomAnim.cancel();
        final float start = mZoom;
        final float sx = mPanX, sy = mPanY;
        long dur = Math.round(200L * mAnimScale);
        if (dur <= 0L) {
            mZoom = target;
            if (target <= 1.01f) { mPanX = 0f; mPanY = 0f; }
            clampPan();
            invalidate();
            return;
        }
        mZoomAnim = ValueAnimator.ofFloat(0f, 1f);
        mZoomAnim.setDuration(dur);
        mZoomAnim.setInterpolator(new DecelerateInterpolator(2f));
        mZoomAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                mZoom = start + (target - start) * t;
                if (target <= 1.01f) {
                    mPanX = sx * (1f - t);
                    mPanY = sy * (1f - t);
                }
                clampPan();
                invalidate();
            }
        });
        mZoomAnim.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computeBase();
    }

    private void computeBase() {
        if (mBmp == null || getWidth() <= 0 || getHeight() <= 0) {
            mBaseScale = 1f;
            return;
        }
        float sx = getWidth() / (float) mBmp.getWidth();
        float sy = getHeight() / (float) mBmp.getHeight();
        mBaseScale = Math.min(sx, sy);
    }

    private void clampPan() {
        if (mBmp == null || getWidth() <= 0 || getHeight() <= 0) return;
        float dw = mBmp.getWidth() * mBaseScale * mZoom;
        float dh = mBmp.getHeight() * mBaseScale * mZoom;
        float maxX = Math.max(0f, (dw - getWidth()) * 0.5f);
        float maxY = Math.max(0f, (dh - getHeight()) * 0.5f);
        mPanX = Math.max(-maxX, Math.min(maxX, mPanX));
        mPanY = Math.max(-maxY, Math.min(maxY, mPanY));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mBmp == null || mBmp.isRecycled()) return;
        float vw = getWidth(), vh = getHeight();
        float bw = mBmp.getWidth(), bh = mBmp.getHeight();
        float s = mBaseScale * mZoom;
        if (mDraggingDismiss && mDragY > 0f) {
            float p = Math.min(1f, mDragY / Math.max(1f, vh * 0.45f));
            s *= (1f - p * 0.25f);
        }
        mDrawMatrix.reset();
        mDrawMatrix.postTranslate(-bw * 0.5f, -bh * 0.5f);
        mDrawMatrix.postScale(s, s);
        mDrawMatrix.postTranslate(vw * 0.5f + mPanX, vh * 0.5f + mPanY + mDragY);
        c.drawBitmap(mBmp, mDrawMatrix, mPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        mScaleDet.onTouchEvent(ev);
        mGestDet.onTouchEvent(ev);
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            mLastX = ev.getX();
            mLastY = ev.getY();
            mActivePtr = ev.getPointerId(0);
            mDraggingDismiss = false;
            return true;
        }
        if (a == MotionEvent.ACTION_MOVE) {
            if (mScaleDet.isInProgress() || ev.getPointerCount() > 1) return true;
            float x = ev.getX(), y = ev.getY();
            float dx = x - mLastX;
            float dy = y - mLastY;
            if (mZoom > 1.05f) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                mPanX += dx;
                mPanY += dy;
                clampPan();
                mLastX = x;
                mLastY = y;
                invalidate();
                return true;
            }
            if (!mDraggingDismiss && dy > 10f && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                mDraggingDismiss = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (mDraggingDismiss) {
                mDragY = Math.max(0f, mDragY + dy);
                mLastX = x;
                mLastY = y;
                float p = Math.min(1f, mDragY / Math.max(1f, getHeight() * 0.45f));
                if (mListener != null) mListener.onDragDismissProgress(p, mDragY);
                invalidate();
                return true;
            }
            return false;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (mDraggingDismiss) {
                boolean dismiss = mDragY > getHeight() * 0.18f;
                if (dismiss) {
                    mDraggingDismiss = false;
                    if (mListener != null) mListener.onDragDismissFinish(true);
                } else {
                    final float from = mDragY;
                    mDraggingDismiss = false;
                    long dur = Math.round(180L * mAnimScale);
                    if (dur <= 0L) {
                        mDragY = 0f;
                        if (mListener != null) mListener.onDragDismissProgress(0f, 0f);
                        invalidate();
                    } else {
                        ValueAnimator va = ValueAnimator.ofFloat(from, 0f);
                        va.setDuration(dur);
                        va.setInterpolator(new DecelerateInterpolator(2f));
                        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                            @Override public void onAnimationUpdate(ValueAnimator an) {
                                mDragY = (Float) an.getAnimatedValue();
                                float p = Math.min(1f, mDragY / Math.max(1f, getHeight() * 0.45f));
                                if (mListener != null) mListener.onDragDismissProgress(p, mDragY);
                                invalidate();
                            }
                        });
                        va.start();
                    }
                    if (mListener != null) mListener.onDragDismissFinish(false);
                }
            }
            mActivePtr = -1;
            return true;
        }
        return true;
    }
}
