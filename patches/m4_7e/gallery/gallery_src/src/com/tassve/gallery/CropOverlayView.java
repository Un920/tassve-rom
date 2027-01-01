package com.tassve.gallery;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Interactive rule-of-thirds crop overlay with corner + edge drag handles.
 */
final class CropOverlayView extends View {
    private static final float MIN_SIZE = 32f;
    private static final float HIT = 18f;

    private static final int MODE_NONE = 0;
    private static final int MODE_MOVE = 1;
    private static final int MODE_TL = 2;
    private static final int MODE_TR = 3;
    private static final int MODE_BL = 4;
    private static final int MODE_BR = 5;

    private final Paint mDim = new Paint();
    private final Paint mBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGrid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCorner = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF mBounds = new RectF();
    private final RectF mCrop = new RectF();
    private float mAspect = 0f; // 0 = free
    private int mAccent = 0xFFD0BCFF;
    private int mMode = MODE_NONE;
    private float mLastX, mLastY;

    CropOverlayView(Context c) {
        super(c);
        mDim.setColor(0x99000000);
        mBorder.setStyle(Paint.Style.STROKE);
        mBorder.setStrokeWidth(1.5f);
        mBorder.setColor(0xFFFFFFFF);
        mGrid.setStyle(Paint.Style.STROKE);
        mGrid.setStrokeWidth(0.9f);
        mGrid.setColor(0x66FFFFFF);
        mCorner.setStyle(Paint.Style.STROKE);
        mCorner.setStrokeWidth(3.2f);
        mCorner.setStrokeCap(Paint.Cap.ROUND);
        mCorner.setColor(mAccent);
    }

    void setAccent(int accent) {
        mAccent = accent;
        mCorner.setColor(accent);
        invalidate();
    }

    void setImageBounds(RectF bounds) {
        mBounds.set(bounds);
        resetCrop();
    }

    void setAspect(float aspect) {
        mAspect = aspect;
        if (mBounds.width() <= 0 || mBounds.height() <= 0) return;
        if (aspect <= 0f) {
            invalidate();
            return;
        }
        float bw = mBounds.width(), bh = mBounds.height();
        float cx = mBounds.centerX(), cy = mBounds.centerY();
        float cw, ch;
        if (bw / bh > aspect) {
            ch = bh * 0.90f;
            cw = ch * aspect;
        } else {
            cw = bw * 0.90f;
            ch = cw / aspect;
        }
        mCrop.set(cx - cw * 0.5f, cy - ch * 0.5f, cx + cw * 0.5f, cy + ch * 0.5f);
        invalidate();
    }

    void resetCrop() {
        mCrop.set(mBounds);
        if (mAspect > 0f) setAspect(mAspect);
        invalidate();
    }

    /** Returns normalized [left, top, right, bottom] inside image bounds (0..1). */
    float[] normalizedCrop() {
        if (mBounds.width() <= 0 || mBounds.height() <= 0) return new float[]{0f, 0f, 1f, 1f};
        float l = Math.max(0f, Math.min(1f, (mCrop.left - mBounds.left) / mBounds.width()));
        float t = Math.max(0f, Math.min(1f, (mCrop.top - mBounds.top) / mBounds.height()));
        float r = Math.max(0f, Math.min(1f, (mCrop.right - mBounds.left) / mBounds.width()));
        float b = Math.max(0f, Math.min(1f, (mCrop.bottom - mBounds.top) / mBounds.height()));
        return new float[]{l, t, r, b};
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mBounds.width() <= 0 || mBounds.height() <= 0) return;
        // Dim outside crop
        c.drawRect(mBounds.left, mBounds.top, mBounds.right, mCrop.top, mDim);
        c.drawRect(mBounds.left, mCrop.bottom, mBounds.right, mBounds.bottom, mDim);
        c.drawRect(mBounds.left, mCrop.top, mCrop.left, mCrop.bottom, mDim);
        c.drawRect(mCrop.right, mCrop.top, mBounds.right, mCrop.bottom, mDim);

        // Rule of thirds
        float tw = mCrop.width() / 3f;
        float th = mCrop.height() / 3f;
        for (int i = 1; i <= 2; i++) {
            c.drawLine(mCrop.left + tw * i, mCrop.top, mCrop.left + tw * i, mCrop.bottom, mGrid);
            c.drawLine(mCrop.left, mCrop.top + th * i, mCrop.right, mCrop.top + th * i, mGrid);
        }
        c.drawRect(mCrop, mBorder);

        // Crisp accent corner brackets
        float cl = Math.min(14f, Math.min(mCrop.width(), mCrop.height()) * 0.28f);
        // TL
        c.drawLine(mCrop.left, mCrop.top, mCrop.left + cl, mCrop.top, mCorner);
        c.drawLine(mCrop.left, mCrop.top, mCrop.left, mCrop.top + cl, mCorner);
        // TR
        c.drawLine(mCrop.right, mCrop.top, mCrop.right - cl, mCrop.top, mCorner);
        c.drawLine(mCrop.right, mCrop.top, mCrop.right, mCrop.top + cl, mCorner);
        // BL
        c.drawLine(mCrop.left, mCrop.bottom, mCrop.left + cl, mCrop.bottom, mCorner);
        c.drawLine(mCrop.left, mCrop.bottom, mCrop.left, mCrop.bottom - cl, mCorner);
        // BR
        c.drawLine(mCrop.right, mCrop.bottom, mCrop.right - cl, mCrop.bottom, mCorner);
        c.drawLine(mCrop.right, mCrop.bottom, mCrop.right, mCrop.bottom - cl, mCorner);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mBounds.width() <= 0 || mBounds.height() <= 0) return false;
        float x = ev.getX(), y = ev.getY();
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            mLastX = x;
            mLastY = y;
            if (near(x, y, mCrop.left, mCrop.top)) mMode = MODE_TL;
            else if (near(x, y, mCrop.right, mCrop.top)) mMode = MODE_TR;
            else if (near(x, y, mCrop.left, mCrop.bottom)) mMode = MODE_BL;
            else if (near(x, y, mCrop.right, mCrop.bottom)) mMode = MODE_BR;
            else if (mCrop.contains(x, y)) mMode = MODE_MOVE;
            else mMode = MODE_NONE;
            return mMode != MODE_NONE;
        }
        if (a == MotionEvent.ACTION_MOVE && mMode != MODE_NONE) {
            float dx = x - mLastX;
            float dy = y - mLastY;
            mLastX = x;
            mLastY = y;
            if (mMode == MODE_MOVE) {
                float nl = Math.max(mBounds.left, Math.min(mBounds.right - mCrop.width(), mCrop.left + dx));
                float nt = Math.max(mBounds.top, Math.min(mBounds.bottom - mCrop.height(), mCrop.top + dy));
                mCrop.offsetTo(nl, nt);
            } else {
                float l = mCrop.left, t = mCrop.top, r = mCrop.right, b = mCrop.bottom;
                if (mMode == MODE_TL || mMode == MODE_BL) l = clamp(l + dx, mBounds.left, r - MIN_SIZE);
                if (mMode == MODE_TR || mMode == MODE_BR) r = clamp(r + dx, l + MIN_SIZE, mBounds.right);
                if (mMode == MODE_TL || mMode == MODE_TR) t = clamp(t + dy, mBounds.top, b - MIN_SIZE);
                if (mMode == MODE_BL || mMode == MODE_BR) b = clamp(b + dy, t + MIN_SIZE, mBounds.bottom);
                if (mAspect > 0f) {
                    float w = r - l;
                    float h = w / mAspect;
                    if (mMode == MODE_TL || mMode == MODE_TR) t = Math.max(mBounds.top, b - h);
                    else b = Math.min(mBounds.bottom, t + h);
                }
                mCrop.set(l, t, r, b);
            }
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            mMode = MODE_NONE;
            return true;
        }
        return false;
    }

    private static boolean near(float x, float y, float tx, float ty) {
        return Math.abs(x - tx) <= HIT && Math.abs(y - ty) <= HIT;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
