package com.tassve.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Material 3 thick-pill interactive slider (22px tall, capsule fill, zero Holo thumb). */
final class M3SeekPill extends View {
    interface OnChange { void onValue(int val, boolean done); }

    private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private int mMin = 0, mMax = 100, mVal = 50;
    private int mAccent = 0xFFD0BCFF, mTrack = 0xFF2B2933, mDot = 0xFF381E72;
    private OnChange mCb;

    M3SeekPill(Context c, int min, int max, int val, OnChange cb) {
        super(c);
        mMin = min; mMax = Math.max(min + 1, max); mVal = clamp(val); mCb = cb;
        setClickable(true);
    }

    void setColors(int accent, int track, int dot) { mAccent = accent; mTrack = track; mDot = dot; invalidate(); }
    void setValue(int v) { mVal = clamp(v); invalidate(); }
    private int clamp(int v) { return Math.max(mMin, Math.min(mMax, v)); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = h / 2f;
        mR.set(0, 0, w, h);
        mP.setColor(mTrack);
        c.drawRoundRect(mR, r, r, mP);
        float frac = (mVal - mMin) / (float) (mMax - mMin);
        float fw = Math.max(h, w * frac);
        mR.set(0, 0, fw, h);
        mP.setColor(mAccent);
        c.drawRoundRect(mR, r, r, mP);
        mP.setColor(mDot);
        c.drawCircle(fw - r, r, 3.2f, mP);
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float f = Math.max(0f, Math.min(1f, ev.getX() / Math.max(1f, getWidth())));
            mVal = clamp(Math.round(mMin + f * (mMax - mMin)));
            invalidate();
            if (mCb != null) mCb.onValue(mVal, a == MotionEvent.ACTION_UP);
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
