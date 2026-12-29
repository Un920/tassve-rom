package com.tassve.clock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.Scroller;

import java.util.Locale;

/**
 * Tactile circular-wrap vertical scroll wheel picker (Hours / Minutes / Seconds)
 * replacing the clunky numpad. Zero-dependency API 19 Canvas + Scroller physics.
 */
final class M3WheelPicker extends View {
    interface OnValueChange { void onChange(int value); }

    private static final int ROW_H = 34;
    private static final int INK = 0xFFF4EFF4;
    private static final int DIM = 0xFF7D7888;

    private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mUnit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mSelRect = new RectF();
    private final Scroller mScroller;
    private final int mTouchSlop;
    private final int mMinFling;

    private final int mMaxVal; // inclusive (23 or 59)
    private final String mUnitLabel;
    private int mAccent = 0xFFD0BCFF;
    private int mSelBg = 0xFF2B2838;

    private float mScrollY = 0f; // continuous row index * ROW_H
    private int mLastReported = 0;
    private float mLastTouchY = 0f;
    private float mDownY = 0f;
    private boolean mDragging = false;
    private VelocityTracker mVt;
    private OnValueChange mListener;

    M3WheelPicker(Context ctx, int maxVal, String unitLabel, int initialVal) {
        super(ctx);
        mMaxVal = maxVal;
        mUnitLabel = unitLabel;
        mScroller = new Scroller(ctx, new DecelerateInterpolator(2.0f));
        ViewConfiguration vc = ViewConfiguration.get(ctx);
        mTouchSlop = vc.getScaledTouchSlop();
        mMinFling = vc.getScaledMinimumFlingVelocity();
        mTxt.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        mTxt.setTextAlign(Paint.Align.CENTER);
        mUnit.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        mUnit.setTextSize(9.5f);
        mUnit.setTextAlign(Paint.Align.CENTER);
        setValue(initialVal, false);
    }

    void setAccent(int accent, int cardBg) {
        mAccent = accent;
        float i = 0.78f, w = 0.22f;
        mSelBg = Color.rgb(
                Math.round(Color.red(cardBg) * i + Color.red(accent) * w),
                Math.round(Color.green(cardBg) * i + Color.green(accent) * w),
                Math.round(Color.blue(cardBg) * i + Color.blue(accent) * w));
        invalidate();
    }

    void setListener(OnValueChange l) { mListener = l; }

    int getValue() {
        return wrap(Math.round(mScrollY / ROW_H));
    }

    void setValue(int val, boolean smooth) {
        int v = wrap(val);
        float targetY = v * ROW_H;
        if (!smooth) {
            mScroller.forceFinished(true);
            mScrollY = targetY;
            mLastReported = v;
            invalidate();
        } else {
            mScroller.forceFinished(true);
            int cur = Math.round(mScrollY);
            int dy = Math.round(targetY - cur);
            mScroller.startScroll(0, cur, 0, dy, 200);
            invalidate();
        }
    }

    private int count() { return mMaxVal + 1; }

    private int wrap(int idx) {
        int n = count();
        int r = idx % n;
        return r < 0 ? r + n : r;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float cy = h * 0.5f;

        // Center selection pill
        mBg.setColor(mSelBg);
        mSelRect.set(3f, cy - ROW_H * 0.48f, w - 3f, cy + ROW_H * 0.48f);
        c.drawRoundRect(mSelRect, 12f, 12f, mBg);

        // Smooth wheel items (5 slots rendered, clipped cleanly by View bounds)
        float baseIdx = mScrollY / ROW_H;
        int center = Math.round(baseIdx);
        for (int off = -2; off <= 2; off++) {
            int rawIdx = center + off;
            float dist = rawIdx - baseIdx; // in rows
            float y = cy + dist * ROW_H;
            float absD = Math.abs(dist);
            if (absD > 2.2f) continue;
            float norm = Math.max(0f, 1f - absD / 1.9f);
            int alpha = Math.round(255f * (0.20f + 0.80f * norm * norm));
            float textPx = 14f + 10f * norm;
            mTxt.setTextSize(textPx);
            int col = absD < 0.45f ? INK : DIM;
            mTxt.setColor((alpha << 24) | (col & 0x00FFFFFF));
            Paint.FontMetrics fm = mTxt.getFontMetrics();
            float ty = y - (fm.ascent + fm.descent) * 0.5f;
            int val = wrap(rawIdx);
            c.drawText(String.format(Locale.US, "%02d", val), w * 0.5f, ty, mTxt);
        }

        // Subtle unit badge at top-center
        if (mUnitLabel != null && mUnitLabel.length() > 0) {
            mUnit.setColor(mAccent);
            c.drawText(mUnitLabel, w * 0.5f, 11f, mUnit);
        }
    }

    @Override
    public void computeScroll() {
        if (mScroller.computeScrollOffset()) {
            mScrollY = mScroller.getCurrY();
            checkReport();
            postInvalidateOnAnimation();
        } else if (!mDragging) {
            float target = Math.round(mScrollY / ROW_H) * ROW_H;
            if (Math.abs(target - mScrollY) > 0.5f) {
                mScrollY = target;
                checkReport();
                invalidate();
            }
        }
    }

    private void checkReport() {
        int cur = getValue();
        if (cur != mLastReported) {
            mLastReported = cur;
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (mListener != null) mListener.onChange(cur);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mVt == null) mVt = VelocityTracker.obtain();
        mVt.addMovement(ev);
        int act = ev.getActionMasked();
        float y = ev.getY();

        if (act == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            mScroller.forceFinished(true);
            mDownY = y;
            mLastTouchY = y;
            mDragging = false;
            return true;
        }
        if (act == MotionEvent.ACTION_MOVE) {
            float dy = mLastTouchY - y;
            if (!mDragging && Math.abs(y - mDownY) > mTouchSlop) mDragging = true;
            if (mDragging) {
                mScrollY += dy;
                mLastTouchY = y;
                checkReport();
                invalidate();
            }
            return true;
        }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (!mDragging) {
                // Tap above/below center steps -1 / +1 cleanly
                float cy = getHeight() * 0.5f;
                int step = y < cy - ROW_H * 0.45f ? -1 : (y > cy + ROW_H * 0.45f ? 1 : 0);
                if (step != 0) {
                    int target = Math.round(mScrollY / ROW_H) + step;
                    mScroller.startScroll(0, Math.round(mScrollY), 0, target * ROW_H - Math.round(mScrollY), 160);
                    invalidate();
                }
            } else {
                mVt.computeCurrentVelocity(1000);
                int vy = Math.round(-mVt.getYVelocity());
                if (Math.abs(vy) > mMinFling) {
                    int start = Math.round(mScrollY);
                    int proj = start + Math.round(vy * 0.22f);
                    int snap = Math.round(proj / (float) ROW_H) * ROW_H;
                    mScroller.startScroll(0, start, 0, snap - start, 320);
                } else {
                    int start = Math.round(mScrollY);
                    int snap = Math.round(mScrollY / ROW_H) * ROW_H;
                    mScroller.startScroll(0, start, 0, snap - start, 170);
                }
                invalidate();
            }
            mDragging = false;
            if (mVt != null) { mVt.recycle(); mVt = null; }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
