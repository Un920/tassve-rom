package com.tassve.clock;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Pure-Canvas Material 3 rounded pill button (API 19 software-renderer safe).
 * Animates fill blend and subtle press inset directly on Canvas — zero black
 * dirty-rect corner artifacts caused by View.animate().scale() + StateListDrawable.
 */
final class M3PillView extends View {
    private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();

    private String mText = "";
    private int mNormalBg = 0xFF2B2933;
    private int mPressBg = 0xFF3E3A4B;
    private int mStrokeCol = 0;
    private int mStrokeW = 0;
    private float mRadius = 14f;
    private float mPress = 0f;
    private boolean mEnabledUi = true;
    private long mAnimDur = 110L;
    private ValueAnimator mAnim;

    M3PillView(Context ctx, String text, float textPx, Typeface tf, int textCol,
               int normalBg, int pressBg, float radius) {
        super(ctx);
        mText = text == null ? "" : text;
        mNormalBg = normalBg;
        mPressBg = pressBg;
        mRadius = radius;
        mTxt.setTextSize(textPx);
        mTxt.setTypeface(tf);
        mTxt.setColor(textCol);
        mTxt.setTextAlign(Paint.Align.CENTER);
        mStroke.setStyle(Paint.Style.STROKE);
        setClickable(true);
    }

    void setText(String t) { mText = t == null ? "" : t; invalidate(); }
    void setTextColor(int c) { mTxt.setColor(c); invalidate(); }
    void setAnimDuration(long ms) { mAnimDur = ms; }

    void setStyle(int normalBg, int pressBg, int textCol, float radius) {
        mNormalBg = normalBg;
        mPressBg = pressBg;
        mTxt.setColor(textCol);
        mRadius = radius;
        invalidate();
    }

    void setBorder(int color, int widthPx) {
        mStrokeCol = color;
        mStrokeW = widthPx;
        mStroke.setColor(color);
        mStroke.setStrokeWidth(widthPx);
        invalidate();
    }

    void setEnabledUi(boolean enabled) {
        mEnabledUi = enabled;
        setEnabled(enabled);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int wm = MeasureSpec.getMode(widthMeasureSpec);
        int ws = MeasureSpec.getSize(widthMeasureSpec);
        int hm = MeasureSpec.getMode(heightMeasureSpec);
        int hs = MeasureSpec.getSize(heightMeasureSpec);

        int w;
        if (wm == MeasureSpec.EXACTLY) {
            w = ws;
        } else {
            int desired = Math.round(mTxt.measureText(mText)) + getPaddingLeft() + getPaddingRight() + 18;
            w = (wm == MeasureSpec.AT_MOST) ? Math.min(desired, ws) : desired;
        }

        int h;
        if (hm == MeasureSpec.EXACTLY) {
            h = hs;
        } else {
            Paint.FontMetrics fm = mTxt.getFontMetrics();
            int desired = Math.round(fm.descent - fm.ascent) + getPaddingTop() + getPaddingBottom() + 10;
            h = (hm == MeasureSpec.AT_MOST) ? Math.min(desired, hs) : desired;
        }
        setMeasuredDimension(w, h);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!isEnabled() || !mEnabledUi) return false;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            animatePress(1f, Math.min(70L, mAnimDur));
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            animatePress(0f, mAnimDur);
        }
        return super.onTouchEvent(ev);
    }

    private void animatePress(float target, long dur) {
        if (mAnim != null) { mAnim.cancel(); mAnim = null; }
        if (dur <= 0L) { mPress = target; invalidate(); return; }
        mAnim = ValueAnimator.ofFloat(mPress, target);
        mAnim.setDuration(dur);
        mAnim.setInterpolator(new DecelerateInterpolator(1.8f));
        mAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                mPress = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        mAnim.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float inset = mPress * 1.4f;
        float halfS = mStrokeW > 0 ? mStrokeW * 0.5f : 0f;
        mRect.set(inset + halfS, inset + halfS, w - inset - halfS, h - inset - halfS);
        float r = Math.min(mRadius, Math.min(mRect.width(), mRect.height()) * 0.5f);

        int bg = blend(mNormalBg, mPressBg, mPress);
        if (!mEnabledUi) bg = withAlpha(bg, 110);
        mBg.setColor(bg);
        c.drawRoundRect(mRect, r, r, mBg);

        if (mStrokeW > 0 && mStrokeCol != 0) {
            mStroke.setColor(mEnabledUi ? mStrokeCol : withAlpha(mStrokeCol, 90));
            c.drawRoundRect(mRect, r, r, mStroke);
        }

        if (mText.length() > 0) {
            int base = mTxt.getColor();
            int prev = base;
            if (!mEnabledUi) mTxt.setColor(withAlpha(base, 115));
            Paint.FontMetrics fm = mTxt.getFontMetrics();
            float ty = h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            c.drawText(mText, w * 0.5f, ty, mTxt);
            if (!mEnabledUi) mTxt.setColor(prev);
        }
    }

    private static int blend(int a, int b, float t) {
        float i = 1f - t;
        return Color.argb(
                Math.round(Color.alpha(a) * i + Color.alpha(b) * t),
                Math.round(Color.red(a) * i + Color.red(b) * t),
                Math.round(Color.green(a) * i + Color.green(b) * t),
                Math.round(Color.blue(a) * i + Color.blue(b) * t));
    }

    private static int withAlpha(int col, int a) {
        return (a << 24) | (col & 0x00FFFFFF);
    }
}
