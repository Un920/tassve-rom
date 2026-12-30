package com.tassve.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Canvas Material 3 3x3 pattern grid for Screen Lock setup (no AndroidX).
 * Cell indices are 0..8 (row * 3 + col).
 */
final class M3PatternView extends View {
    interface OnPatternListener {
        void onPatternStart();
        void onPatternComplete(List<Integer> cells);
    }

    private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Integer> mSelected = new ArrayList<Integer>();
    private final float[] mCx = new float[9];
    private final float[] mCy = new float[9];
    private float mCurX, mCurY;
    private boolean mDragging = false;
    private boolean mError = false;
    private int mAccent = 0xFFD0BCFF;
    private OnPatternListener mListener;

    M3PatternView(Context ctx, int accent, OnPatternListener listener) {
        super(ctx);
        mAccent = accent;
        mListener = listener;
        mLinePaint.setStyle(Paint.Style.STROKE);
        mLinePaint.setStrokeCap(Paint.Cap.ROUND);
        mLinePaint.setStrokeJoin(Paint.Join.ROUND);
        mLinePaint.setStrokeWidth(4.5f);
        mRingPaint.setStyle(Paint.Style.STROKE);
        mRingPaint.setStrokeWidth(2f);
        setClickable(true);
    }

    void setAccent(int accent) {
        mAccent = accent;
        invalidate();
    }

    void setError(boolean err) {
        mError = err;
        invalidate();
    }

    void clearPattern() {
        mSelected.clear();
        mError = false;
        mDragging = false;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float cellW = w / 3f;
        float cellH = h / 3f;
        for (int i = 0; i < 9; i++) {
            mCx[i] = (i % 3 + 0.5f) * cellW;
            mCy[i] = (i / 3 + 0.5f) * cellH;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int activeCol = mError ? M3Ui.DANGER : mAccent;
        if (mSelected.size() > 0) {
            mLinePaint.setColor(M3Ui.withAlpha(activeCol, 190));
            for (int i = 1; i < mSelected.size(); i++) {
                int a = mSelected.get(i - 1);
                int b = mSelected.get(i);
                c.drawLine(mCx[a], mCy[a], mCx[b], mCy[b], mLinePaint);
            }
            if (mDragging) {
                int last = mSelected.get(mSelected.size() - 1);
                c.drawLine(mCx[last], mCy[last], mCurX, mCurY, mLinePaint);
            }
        }
        for (int i = 0; i < 9; i++) {
            boolean hit = mSelected.contains(i);
            if (hit) {
                mDotPaint.setColor(M3Ui.withAlpha(activeCol, 52));
                c.drawCircle(mCx[i], mCy[i], 13f, mDotPaint);
                mRingPaint.setColor(activeCol);
                c.drawCircle(mCx[i], mCy[i], 13f, mRingPaint);
                mDotPaint.setColor(activeCol);
                c.drawCircle(mCx[i], mCy[i], 5.2f, mDotPaint);
            } else {
                mDotPaint.setColor(M3Ui.HINT);
                c.drawCircle(mCx[i], mCy[i], 4.2f, mDotPaint);
            }
        }
    }

    private int hitCell(float x, float y) {
        float thresh = Math.min(getWidth(), getHeight()) / 6.2f;
        float t2 = thresh * thresh;
        for (int i = 0; i < 9; i++) {
            float dx = x - mCx[i], dy = y - mCy[i];
            if (dx * dx + dy * dy <= t2) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        float x = ev.getX(), y = ev.getY();
        if (a == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            mSelected.clear();
            mError = false;
            mDragging = true;
            mCurX = x;
            mCurY = y;
            int idx = hitCell(x, y);
            if (idx >= 0) mSelected.add(idx);
            if (mListener != null) mListener.onPatternStart();
            invalidate();
            return true;
        } else if (a == MotionEvent.ACTION_MOVE && mDragging) {
            mCurX = x;
            mCurY = y;
            int idx = hitCell(x, y);
            if (idx >= 0 && !mSelected.contains(idx)) {
                if (!mSelected.isEmpty()) {
                    int prev = mSelected.get(mSelected.size() - 1);
                    int r1 = prev / 3, c1 = prev % 3;
                    int r2 = idx / 3, c2 = idx % 3;
                    if (Math.abs(r1 - r2) != 1 && Math.abs(c1 - c2) != 1) {
                        int mid = ((r1 + r2) / 2) * 3 + ((c1 + c2) / 2);
                        if (!mSelected.contains(mid)) mSelected.add(mid);
                    }
                }
                mSelected.add(idx);
            }
            invalidate();
            return true;
        } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && mDragging) {
            mDragging = false;
            invalidate();
            if (mListener != null && !mSelected.isEmpty()) {
                mListener.onPatternComplete(new ArrayList<Integer>(mSelected));
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
