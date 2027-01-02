package com.tassve.camera;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Pure-Canvas viewfinder & Pixel dock components (zero GPU shaders required):
 *  - CornerMaskView: crisp OLED #000000 rounded corners over SurfaceView
 *  - GridOverlayView: Off / 3x3 / 4x4 / Golden Ratio hairlines
 *  - FocusEvOverlayView: animated tap-to-focus ring + auto-fading vertical EV slider
 *  - ShutterButtonView: Pixel white ring -> red video circle -> rounded stop square
 *  - CircularThumbView: circular gallery thumbnail preview
 */
final class ViewfinderOverlays {
    private ViewfinderOverlays() {}

    /** Masks SurfaceView corners cleanly in OLED black even on QEMU -gpu off. */
    static final class CornerMaskView extends View {
        private final float mRadius;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();
        private final RectF mRect = new RectF();

        CornerMaskView(Context c, float radius) {
            super(c);
            mRadius = radius;
            mPaint.setColor(CameraTheme.OLED);
            mPath.setFillType(Path.FillType.EVEN_ODD);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            mPath.reset();
            mRect.set(0, 0, w, h);
            mPath.addRect(mRect, Path.Direction.CW);
            mPath.addRoundRect(mRect, mRadius, mRadius, Path.Direction.CW);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(mPath, mPaint);
        }
    }

    /** Rule-of-thirds / 4x4 / Golden Ratio framing grid. */
    static final class GridOverlayView extends View {
        private int mMode = CameraPrefs.GRID_OFF;
        private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mShadow = new Paint(Paint.ANTI_ALIAS_FLAG);

        GridOverlayView(Context c) {
            super(c);
            mLine.setColor(0x90FFFFFF);
            mLine.setStrokeWidth(0.9f);
            mShadow.setColor(0x48000000);
            mShadow.setStrokeWidth(1.8f);
        }

        void setMode(int mode) {
            if (mMode != mode) {
                mMode = mode;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            if (mMode == CameraPrefs.GRID_OFF) return;
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float[] fracs;
            if (mMode == CameraPrefs.GRID_4X4) {
                fracs = new float[]{0.25f, 0.50f, 0.75f};
            } else if (mMode == CameraPrefs.GRID_GOLDEN) {
                fracs = new float[]{0.382f, 0.618f};
            } else {
                fracs = new float[]{1f / 3f, 2f / 3f};
            }
            for (float f : fracs) {
                float x = Math.round(w * f);
                float y = Math.round(h * f);
                c.drawLine(x, 0, x, h, mShadow);
                c.drawLine(0, y, w, y, mShadow);
                c.drawLine(x, 0, x, h, mLine);
                c.drawLine(0, y, w, y, mLine);
            }
        }
    }

    /** Animated tap-to-focus ring + draggable auto-fading vertical EV slider. */
    static final class FocusEvOverlayView extends View {
        interface EvCallback { void onEvChanged(int evIndex); }

        private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Handler mHandler = new Handler(Looper.getMainLooper());

        private float mFx, mFy;
        private float mScale = 1f;
        private float mAlpha = 0f;
        private boolean mLocked;
        private boolean mHasEv;
        private int mMinEv, mMaxEv, mEv;
        private int mAccent = 0xFFD0BCFF;
        private float mAnimScale = 0.5f;
        private boolean mDraggingEv;
        private ValueAnimator mScaleAnim;
        private ValueAnimator mFadeAnim;
        private EvCallback mCb;

        private final Runnable mAutoHide = new Runnable() {
            @Override public void run() { fadeTo(0f, 280L); }
        };

        FocusEvOverlayView(Context c) {
            super(c);
            mRing.setStyle(Paint.Style.STROKE);
            mRing.setStrokeWidth(1.6f);
            mTrack.setColor(0x90FFFFFF);
            mTrack.setStrokeWidth(1.6f);
            mTrack.setStrokeCap(Paint.Cap.ROUND);
            mFill.setColor(0xFFFFFFFF);
            mFill.setStrokeWidth(2.2f);
            mFill.setStrokeCap(Paint.Cap.ROUND);
            mThumb.setColor(0xFFFFFFFF);
        }

        void syncTheme(int accent, float animScale) {
            mAccent = accent;
            mAnimScale = animScale;
            invalidate();
        }

        void setEvRange(boolean hasEv, int minEv, int maxEv, int current, EvCallback cb) {
            mHasEv = hasEv;
            mMinEv = minEv;
            mMaxEv = maxEv;
            mEv = current;
            mCb = cb;
        }

        void showFocusAt(float x, float y) {
            mFx = x;
            mFy = y;
            mLocked = false;
            mAlpha = 1f;
            if (mFadeAnim != null) mFadeAnim.cancel();
            if (mScaleAnim != null) mScaleAnim.cancel();
            long dur = Math.round(220L * mAnimScale);
            if (dur > 0) {
                mScale = 1.38f;
                mScaleAnim = ValueAnimator.ofFloat(1.38f, 1.0f);
                mScaleAnim.setDuration(dur);
                mScaleAnim.setInterpolator(new DecelerateInterpolator(2.0f));
                mScaleAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(ValueAnimator a) {
                        mScale = (Float) a.getAnimatedValue();
                        invalidate();
                    }
                });
                mScaleAnim.start();
            } else {
                mScale = 1.0f;
            }
            scheduleHide();
            invalidate();
        }

        void setFocusResult(boolean success) {
            mLocked = success;
            invalidate();
            scheduleHide();
        }

        private void scheduleHide() {
            mHandler.removeCallbacks(mAutoHide);
            mHandler.postDelayed(mAutoHide, 2800L);
        }

        private void fadeTo(float target, long baseMs) {
            if (mFadeAnim != null) mFadeAnim.cancel();
            long dur = Math.round(baseMs * mAnimScale);
            if (dur <= 0) {
                mAlpha = target;
                invalidate();
                return;
            }
            mFadeAnim = ValueAnimator.ofFloat(mAlpha, target);
            mFadeAnim.setDuration(dur);
            mFadeAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    mAlpha = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            mFadeAnim.start();
        }

        private float sliderX() {
            float w = getWidth();
            float right = mFx + 30f;
            return (right + 12f < w) ? right : Math.max(12f, mFx - 30f);
        }

        private float sliderTop() {
            float h = getHeight();
            return Math.max(52f, Math.min(h - 172f, mFy - 36f));
        }

        private float sliderBot() {
            return sliderTop() + 72f;
        }

        boolean isOnEvSlider(MotionEvent ev) {
            if (!mHasEv || mAlpha < 0.15f) return false;
            float sx = sliderX();
            float x = ev.getX(), y = ev.getY();
            return Math.abs(x - sx) <= 18f && y >= sliderTop() - 10f && y <= sliderBot() + 10f;
        }

        boolean handleEvTouch(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                if (!isOnEvSlider(ev)) return false;
                mDraggingEv = true;
                mHandler.removeCallbacks(mAutoHide);
                updateEvFromY(ev.getY());
                return true;
            }
            if (!mDraggingEv) return false;
            if (a == MotionEvent.ACTION_MOVE) {
                updateEvFromY(ev.getY());
                return true;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                mDraggingEv = false;
                scheduleHide();
                return true;
            }
            return false;
        }

        private void updateEvFromY(float y) {
            float t = sliderTop(), b = sliderBot();
            float frac = 1f - Math.max(0f, Math.min(1f, (y - t) / Math.max(1f, b - t)));
            int next = Math.round(mMinEv + frac * (mMaxEv - mMinEv));
            if (next != mEv) {
                mEv = next;
                invalidate();
                if (mCb != null) mCb.onEvChanged(mEv);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            if (mAlpha <= 0.01f) return;
            int a = Math.round(255 * mAlpha);
            int ringColor = mLocked ? mAccent : Color.WHITE;
            mRing.setColor(CameraTheme.withAlpha(ringColor, a));
            float r = 17f * mScale;
            c.drawCircle(mFx, mFy, r, mRing);
            // Four crisp micro-ticks inside the focus ring
            float tick = 3.2f;
            c.drawLine(mFx - r, mFy, mFx - r + tick, mFy, mRing);
            c.drawLine(mFx + r - tick, mFy, mFx + r, mFy, mRing);
            c.drawLine(mFx, mFy - r, mFx, mFy - r + tick, mRing);
            c.drawLine(mFx, mFy + r - tick, mFx, mFy + r, mRing);

            if (mHasEv && mMaxEv > mMinEv) {
                float sx = sliderX();
                float st = sliderTop(), sb = sliderBot();
                float frac = (mEv - mMinEv) / (float) (mMaxEv - mMinEv);
                float ty = sb - frac * (sb - st);
                mTrack.setColor(CameraTheme.withAlpha(0xFFFFFFFF, Math.round(a * 0.45f)));
                mFill.setColor(CameraTheme.withAlpha(mAccent, a));
                mThumb.setColor(CameraTheme.withAlpha(Color.WHITE, a));
                c.drawLine(sx, st, sx, sb, mTrack);
                float mid = (st + sb) * 0.5f;
                c.drawLine(sx, mid, sx, ty, mFill);
                // Sun/EV indicator dot
                c.drawCircle(sx, ty, 5.2f, mThumb);
                c.drawCircle(sx, ty, 2.2f, mFill);
            }
        }
    }

    /** Tactile Pixel shutter button morphing between Photo, Video idle, and Video recording. */
    static final class ShutterButtonView extends View {
        private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();

        private float mPressScale = 1f;
        private float mVideoFrac = 0f;
        private float mRecFrac = 0f;
        private float mAnimScale = 0.5f;
        private ValueAnimator mPressAnim;
        private ValueAnimator mVideoAnim;
        private ValueAnimator mRecAnim;

        ShutterButtonView(Context c) {
            super(c);
            mRing.setStyle(Paint.Style.STROKE);
            mRing.setStrokeWidth(2.8f);
            mRing.setColor(Color.WHITE);
            setClickable(true);
        }

        void setAnimScale(float scale) { mAnimScale = scale; }

        void setVideoMode(boolean video, boolean animate) {
            float target = video ? 1f : 0f;
            if (mVideoAnim != null) mVideoAnim.cancel();
            long dur = animate ? Math.round(220L * mAnimScale) : 0L;
            if (dur <= 0) {
                mVideoFrac = target;
                invalidate();
                return;
            }
            mVideoAnim = ValueAnimator.ofFloat(mVideoFrac, target);
            mVideoAnim.setDuration(dur);
            mVideoAnim.setInterpolator(new DecelerateInterpolator(2.0f));
            mVideoAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    mVideoFrac = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            mVideoAnim.start();
        }

        void setRecording(boolean rec, boolean animate) {
            float target = rec ? 1f : 0f;
            if (mRecAnim != null) mRecAnim.cancel();
            long dur = animate ? Math.round(200L * mAnimScale) : 0L;
            if (dur <= 0) {
                mRecFrac = target;
                invalidate();
                return;
            }
            mRecAnim = ValueAnimator.ofFloat(mRecFrac, target);
            mRecAnim.setDuration(dur);
            mRecAnim.setInterpolator(new OvershootInterpolator(1.2f));
            mRecAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    mRecFrac = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            mRecAnim.start();
        }

        private void animatePress(float target) {
            if (mPressAnim != null) mPressAnim.cancel();
            long dur = Math.round(130L * mAnimScale);
            if (dur <= 0) {
                mPressScale = target;
                invalidate();
                return;
            }
            mPressAnim = ValueAnimator.ofFloat(mPressScale, target);
            mPressAnim.setDuration(dur);
            mPressAnim.setInterpolator(target < 1f ? new DecelerateInterpolator() : new OvershootInterpolator(2.0f));
            mPressAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    mPressScale = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            mPressAnim.start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) animatePress(0.86f);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) animatePress(1.0f);
            return super.onTouchEvent(ev);
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float outerR = Math.min(cx, cy) - 2.6f;
            c.drawCircle(cx, cy, outerR, mRing);

            int innerColor = CameraTheme.blend(Color.WHITE, CameraTheme.RED_REC, mVideoFrac);
            mInner.setColor(innerColor);

            float circleHalf = (outerR - 4.8f) * mPressScale;
            float squareHalf = 8.8f * mPressScale;
            float half = circleHalf + (squareHalf - circleHalf) * mRecFrac;
            float corner = circleHalf + (4.2f - circleHalf) * mRecFrac;
            mRect.set(cx - half, cy - half, cx + half, cy + half);
            c.drawRoundRect(mRect, corner, corner, mInner);
        }
    }

    /** Circular thumbnail preview for the latest DCIM photo/video. */
    static final class CircularThumbView extends View {
        private Bitmap mBmp;
        private BitmapShader mShader;
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mImg = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix mMatrix = new Matrix();

        CircularThumbView(Context c) {
            super(c);
            mBg.setColor(CameraTheme.PILL);
            mRing.setStyle(Paint.Style.STROKE);
            mRing.setStrokeWidth(1.2f);
            mRing.setColor(0x44FFFFFF);
        }

        void setBitmap(Bitmap b) {
            mBmp = b;
            if (b != null) {
                mShader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                mImg.setShader(mShader);
            } else {
                mShader = null;
                mImg.setShader(null);
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy) - 1f;
            c.drawCircle(cx, cy, r, mBg);
            if (mBmp != null && mShader != null && !mBmp.isRecycled()) {
                float s = (r * 2f) / Math.max(1f, Math.min(mBmp.getWidth(), mBmp.getHeight()));
                mMatrix.reset();
                mMatrix.postScale(s, s);
                mMatrix.postTranslate(cx - mBmp.getWidth() * s * 0.5f, cy - mBmp.getHeight() * s * 0.5f);
                mShader.setLocalMatrix(mMatrix);
                c.drawCircle(cx, cy, r - 0.5f, mImg);
            }
            c.drawCircle(cx, cy, r, mRing);
        }
    }
}
