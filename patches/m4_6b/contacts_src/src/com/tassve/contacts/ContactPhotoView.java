package com.tassve.contacts;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/**
 * Pure-Canvas circular avatar supporting either a crisp center-cropped photo
 * (via BitmapShader) or a tonal monogram letter / placeholder icon.
 */
final class ContactPhotoView extends View {
    private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPhoto = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mIcon = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.Rect mDst = new android.graphics.Rect();

    private Bitmap mBitmap;
    private Bitmap mPlaceholder;
    private String mLetter = "";
    private int mBgColor = 0xFF2B2933;
    private int mFgColor = 0xFFD0BCFF;
    private float mTextPx = 12f;

    ContactPhotoView(Context c) {
        super(c);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
    }

    void setPhoto(Bitmap bmp) {
        if (bmp != null) {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int side = Math.min(w, h);
            if (w != h) {
                Bitmap sq = Bitmap.createBitmap(bmp, (w - side) / 2, (h - side) / 2, side, side);
                mBitmap = sq;
            } else {
                mBitmap = bmp;
            }
            mPhoto.setShader(new BitmapShader(mBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        } else {
            mBitmap = null;
            mPhoto.setShader(null);
        }
        invalidate();
    }

    void setMonogram(String letter, int bgColor, int fgColor, float textPx) {
        mLetter = letter != null ? letter : "";
        mBgColor = bgColor;
        mFgColor = fgColor;
        mTextPx = textPx;
        mPlaceholder = null;
        invalidate();
    }

    void setPlaceholder(Bitmap iconBmp, int bgColor, int tintColor) {
        mPlaceholder = iconBmp;
        mBgColor = bgColor;
        mFgColor = tintColor;
        mIcon.setColorFilter(new android.graphics.PorterDuffColorFilter(tintColor, android.graphics.PorterDuff.Mode.SRC_IN));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w, h) * 0.5f;
        float cx = w * 0.5f, cy = h * 0.5f;
        if (mBitmap != null) {
            int bw = mBitmap.getWidth();
            float scale = (r * 2f) / Math.max(1, bw);
            canvas.save();
            canvas.translate(cx - r, cy - r);
            canvas.scale(scale, scale);
            canvas.drawCircle(bw * 0.5f, bw * 0.5f, bw * 0.5f, mPhoto);
            canvas.restore();
            return;
        }
        mBg.setColor(mBgColor);
        canvas.drawCircle(cx, cy, r, mBg);
        if (mLetter.length() > 0) {
            mText.setColor(mFgColor);
            mText.setTextSize(mTextPx);
            Paint.FontMetrics fm = mText.getFontMetrics();
            canvas.drawText(mLetter, cx, cy - (fm.ascent + fm.descent) * 0.5f, mText);
        } else if (mPlaceholder != null) {
            int isz = Math.round(r * 1.05f);
            int il = Math.round(cx - isz * 0.5f), it = Math.round(cy - isz * 0.5f);
            mDst.set(il, it, il + isz, it + isz);
            canvas.drawBitmap(mPlaceholder, null, mDst, mIcon);
        }
    }
}
