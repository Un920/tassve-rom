package com.tassve.incall;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Authentic Pixel horizontal swipe-to-answer / decline pill bar
 * with single-tap fallback on both Decline (left) and Answer (right) circles
 * so 240x320 small/resistive touchscreens stay effortless.
 */
final class TassveIncomingSwipeView extends View {
    interface Listener {
        void onAnswer();
        void onDecline();
    }

    private static final int TRACK_BG = 0xFF1E1C26;
    private static final int TRACK_STROKE = 0xFF343142;
    private static final int DECLINE_RED = 0xFFD93025; // v250 0x7f060098
    private static final int ANSWER_GREEN = 0xFF1E8E3E; // v250 0x7f06008e

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIc = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF mRect = new RectF();
    private final Rect mDst = new Rect();

    private Bitmap mAnswerBmp, mEndBmp, mChevLBmp, mChevRBmp;
    private Listener mListener;
    private float mDragX = 0f;
    private float mDownX = 0f;
    private boolean mDragging = false;
    private boolean mTriggered = false;
    private float mAnimScale = 0.5f;
    private float mHintPhase = 0f;
    private ValueAnimator mHintAnim, mSnapAnim;

    TassveIncomingSwipeView(Context c) {
        super(c);
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(1f);
        mStroke.setColor(TRACK_STROKE);
    }

    void setBitmaps(Bitmap answer, Bitmap end, Bitmap chevL, Bitmap chevR) {
        mAnswerBmp = answer;
        mEndBmp = end;
        mChevLBmp = chevL;
        mChevRBmp = chevR;
        invalidate();
    }

    void setListener(Listener l) { mListener = l; }
    void setAnimScale(float s) { mAnimScale = s; }

    void startPulse() {
        stopPulse();
        mDragX = 0f;
        mTriggered = false;
        if (mAnimScale <= 0f) { mHintPhase = 0.5f; invalidate(); return; }
        mHintAnim = ValueAnimator.ofFloat(0f, 1f);
        mHintAnim.setDuration(1300L);
        mHintAnim.setRepeatCount(ValueAnimator.INFINITE);
        mHintAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mHintPhase = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mHintAnim.start();
    }

    void stopPulse() {
        if (mHintAnim != null) { mHintAnim.cancel(); mHintAnim = null; }
        if (mSnapAnim != null) { mSnapAnim.cancel(); mSnapAnim = null; }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopPulse();
    }

    private float maxTravel() {
        float w = getWidth(), h = getHeight();
        return Math.max(20f, (w - h) * 0.5f - 4f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mTriggered) return true;
        float w = getWidth(), h = getHeight();
        float cx = w * 0.5f;
        float maxT = maxTravel();
        float x = ev.getX();
        int act = ev.getActionMasked();

        if (act == MotionEvent.ACTION_DOWN) {
            if (mSnapAnim != null) mSnapAnim.cancel();
            mDownX = x;
            // Allow dragging center puck OR single-tapping left/right endpoints
            mDragging = Math.abs(x - cx) < h * 0.72f;
            return true;
        } else if (act == MotionEvent.ACTION_MOVE) {
            float dx = x - mDownX;
            if (!mDragging && Math.abs(dx) > 6f) mDragging = true;
            if (mDragging) {
                mDragX = Math.max(-maxT, Math.min(maxT, dx));
                invalidate();
            }
            return true;
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            float dx = x - mDownX;
            if (Math.abs(dx) < 8f && act == MotionEvent.ACTION_UP) {
                // Single-tap option on Decline (left) or Answer (right)
                if (x < h * 1.1f) { fire(false); return true; }
                if (x > w - h * 1.1f) { fire(true); return true; }
            }
            if (mDragX >= maxT * 0.58f) {
                fire(true);
            } else if (mDragX <= -maxT * 0.58f) {
                fire(false);
            } else {
                snapBack();
            }
            mDragging = false;
            return true;
        }
        return super.onTouchEvent(ev);
    }

    private void fire(boolean answer) {
        mTriggered = true;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        stopPulse();
        if (mListener != null) {
            if (answer) mListener.onAnswer();
            else mListener.onDecline();
        }
    }

    private void snapBack() {
        long dur = Math.round(220L * mAnimScale);
        if (dur <= 0L) { mDragX = 0f; invalidate(); return; }
        mSnapAnim = ValueAnimator.ofFloat(mDragX, 0f);
        mSnapAnim.setDuration(dur);
        mSnapAnim.setInterpolator(new OvershootInterpolator(1.1f));
        mSnapAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mDragX = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mSnapAnim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float r = h * 0.5f;
        float maxT = maxTravel();
        float frac = Math.max(-1f, Math.min(1f, mDragX / maxT)); // -1 decline, +1 answer

        // Outer pill track tinted subtly red/green as user drags
        int trackCol = TRACK_BG;
        if (frac > 0.05f) trackCol = mix(TRACK_BG, ANSWER_GREEN, frac * 0.36f);
        else if (frac < -0.05f) trackCol = mix(TRACK_BG, DECLINE_RED, -frac * 0.36f);
        mPaint.setColor(trackCol);
        mRect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        canvas.drawRoundRect(mRect, r, r, mPaint);
        canvas.drawRoundRect(mRect, r, r, mStroke);

        float cy = h * 0.5f;
        float endR = (h - 10f) * 0.5f;
        float lx = r;
        float rx = w - r;

        // Left Decline circle (single-tap + drop target)
        mPaint.setColor(frac < -0.25f ? DECLINE_RED : mix(TRACK_BG, DECLINE_RED, 0.85f));
        canvas.drawCircle(lx, cy, endR, mPaint);
        drawBmp(canvas, mEndBmp, lx, cy, 17, 0xFFFFFFFF);

        // Right Answer circle (single-tap + drop target)
        mPaint.setColor(frac > 0.25f ? ANSWER_GREEN : mix(TRACK_BG, ANSWER_GREEN, 0.85f));
        canvas.drawCircle(rx, cy, endR, mPaint);
        drawBmp(canvas, mAnswerBmp, rx, cy, 17, 0xFFFFFFFF);

        // Subtle outward pulsing chevrons when near center
        if (Math.abs(frac) < 0.2f) {
            float alphaF = 0.28f + 0.45f * (float) Math.sin(mHintPhase * Math.PI);
            int aCol = Color.argb(Math.round(alphaF * 255f), 0xB5, 0xB0, 0xC0);
            float off = mHintPhase * 6f;
            drawBmp(canvas, mChevLBmp, w * 0.5f - 28f - off, cy, 11, aCol);
            drawBmp(canvas, mChevRBmp, w * 0.5f + 28f + off, cy, 11, aCol);
        }

        // Center draggable puck with subtle glow ring (kept cleanly inside track bounds)
        float px = w * 0.5f + mDragX;
        float puckR = (h - 12f) * 0.5f;
        int puckCol = 0xFFF4EFF4;
        int glyphCol = 0xFF1E8E3E;
        Bitmap puckBmp = mAnswerBmp;
        if (frac > 0.15f) {
            puckCol = mix(0xFFF4EFF4, ANSWER_GREEN, frac);
            glyphCol = mix(ANSWER_GREEN, 0xFFFFFFFF, frac);
        } else if (frac < -0.15f) {
            puckCol = mix(0xFFF4EFF4, DECLINE_RED, -frac);
            glyphCol = mix(DECLINE_RED, 0xFFFFFFFF, -frac);
            puckBmp = mEndBmp;
        }
        mPaint.setColor(Color.argb(46, Color.red(puckCol), Color.green(puckCol), Color.blue(puckCol)));
        canvas.drawCircle(px, cy, puckR + 2.5f + 1.5f * (float) Math.sin(mHintPhase * Math.PI), mPaint);
        mPaint.setColor(puckCol);
        canvas.drawCircle(px, cy, puckR, mPaint);
        drawBmp(canvas, puckBmp, px, cy, 18, glyphCol);
    }

    private void drawBmp(Canvas canvas, Bitmap bmp, float cx, float cy, int sz, int col) {
        if (bmp == null) return;
        mIc.setColorFilter(new PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN));
        int l = Math.round(cx - sz * 0.5f);
        int t = Math.round(cy - sz * 0.5f);
        mDst.set(l, t, l + sz, t + sz);
        canvas.drawBitmap(bmp, null, mDst, mIc);
    }

    private static int mix(int a, int b, float w) {
        float i = 1f - w;
        return Color.rgb(
                Math.round(Color.red(a) * i + Color.red(b) * w),
                Math.round(Color.green(a) * i + Color.green(b) * w),
                Math.round(Color.blue(a) * i + Color.blue(b) * w));
    }
}
