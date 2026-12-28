package com.android.server.wm;

import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.LinearInterpolator;
import android.view.animation.ScaleAnimation;
import android.view.animation.TranslateAnimation;

/**
 * Authentic AOSP Android 14/15 & Material 3 Emphasized window transitions backported
 * directly into services.jar AppTransition (API 19 compatible, zero allocations beyond
 * the transition object itself).
 */
public final class PixelTransitions {
    // AOSP WindowManagerPolicy / AppTransition transit constants
    private static final int TRANSIT_ACTIVITY_OPEN = 0x1006;
    private static final int TRANSIT_ACTIVITY_CLOSE = 0x2007;
    private static final int TRANSIT_TASK_OPEN = 0x1008;
    private static final int TRANSIT_TASK_CLOSE = 0x2009;
    private static final int TRANSIT_TASK_TO_FRONT = 0x100a;
    private static final int TRANSIT_TASK_TO_BACK = 0x200b;
    private static final int TRANSIT_WALLPAPER_CLOSE = 0x100d; // opening app from Home
    private static final int TRANSIT_WALLPAPER_OPEN = 0x200c;  // pressing Home from app
    private static final int TRANSIT_WALLPAPER_INTRA_OPEN = 0x100e;
    private static final int TRANSIT_WALLPAPER_INTRA_CLOSE = 0x200f;

    public static Animation getForTransit(int transit, boolean enter) {
        switch (transit) {
            case TRANSIT_ACTIVITY_OPEN:
                return enter ? activityOpenEnter() : activityOpenExit();
            case TRANSIT_ACTIVITY_CLOSE:
                return enter ? activityCloseEnter() : activityCloseExit();
            case TRANSIT_TASK_OPEN:
            case TRANSIT_TASK_TO_FRONT:
                return enter ? taskOpenEnter() : taskOpenExit();
            case TRANSIT_TASK_CLOSE:
            case TRANSIT_TASK_TO_BACK:
                return enter ? taskCloseEnter() : taskCloseExit();
            case TRANSIT_WALLPAPER_OPEN:
            case TRANSIT_WALLPAPER_INTRA_CLOSE:
                // Returning Home from an app (#16)
                return enter ? wallpaperOpenEnter() : wallpaperOpenExit();
            case TRANSIT_WALLPAPER_CLOSE:
            case TRANSIT_WALLPAPER_INTRA_OPEN:
                // Launching an app from Home (#15)
                return enter ? taskOpenEnter() : wallpaperCloseExit();
            default:
                return null;
        }
    }

    /** Patches createScaleUpAnimationLocked interpolators & duration to 350ms M3 Emphasized. */
    public static void tuneScaleUp(Animation anim, boolean enter) {
        if (anim == null) return;
        anim.setDuration(enter ? 350L : 300L);
        if (anim instanceof AnimationSet) {
            AnimationSet set = (AnimationSet) anim;
            for (Animation child : set.getAnimations()) {
                if (child instanceof AlphaAnimation) {
                    child.setDuration(enter ? 140L : 200L);
                    child.setInterpolator(enter ? new LinearInterpolator() : PixelPathInterpolator.emphasizedAccel());
                } else {
                    child.setDuration(enter ? 350L : 300L);
                    child.setInterpolator(enter ? PixelPathInterpolator.emphasized() : PixelPathInterpolator.emphasizedAccel());
                }
            }
        }
    }

    // AOSP 15 Shared X-Axis horizontal slide (~12% travel + fast cross-fade, 350ms M3 Emphasized)
    private static Animation activityOpenEnter() {
        AnimationSet set = new AnimationSet(false);
        TranslateAnimation tx = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, 0.12f, Animation.RELATIVE_TO_SELF, 0f,
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f);
        tx.setDuration(350L);
        tx.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(0f, 1f);
        a.setStartOffset(40L);
        a.setDuration(110L);
        a.setInterpolator(new LinearInterpolator());
        set.addAnimation(tx);
        set.addAnimation(a);
        set.setZAdjustment(Animation.ZORDER_TOP);
        return set;
    }

    private static Animation activityOpenExit() {
        AnimationSet set = new AnimationSet(false);
        TranslateAnimation tx = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, -0.10f,
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f);
        tx.setDuration(350L);
        tx.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(1f, 0.52f);
        a.setDuration(350L);
        a.setInterpolator(PixelPathInterpolator.emphasizedAccel());
        set.addAnimation(tx);
        set.addAnimation(a);
        return set;
    }

    private static Animation activityCloseEnter() {
        AnimationSet set = new AnimationSet(false);
        TranslateAnimation tx = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, -0.10f, Animation.RELATIVE_TO_SELF, 0f,
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f);
        tx.setDuration(350L);
        tx.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(0.52f, 1f);
        a.setDuration(350L);
        a.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        set.addAnimation(tx);
        set.addAnimation(a);
        return set;
    }

    private static Animation activityCloseExit() {
        AnimationSet set = new AnimationSet(false);
        TranslateAnimation tx = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0.12f,
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f);
        tx.setDuration(350L);
        tx.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(1f, 0f);
        a.setStartOffset(35L);
        a.setDuration(120L);
        a.setInterpolator(new LinearInterpolator());
        set.addAnimation(tx);
        set.addAnimation(a);
        set.setZAdjustment(Animation.ZORDER_TOP);
        return set;
    }

    // Task open / launch from Home fallback (350ms M3 Emphasized container scale-up)
    private static Animation taskOpenEnter() {
        AnimationSet set = new AnimationSet(false);
        ScaleAnimation sc = new ScaleAnimation(
                0.86f, 1f, 0.86f, 1f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(350L);
        sc.setInterpolator(PixelPathInterpolator.emphasized());
        TranslateAnimation ty = new TranslateAnimation(
                Animation.RELATIVE_TO_SELF, 0f, Animation.RELATIVE_TO_SELF, 0f,
                Animation.RELATIVE_TO_SELF, 0.04f, Animation.RELATIVE_TO_SELF, 0f);
        ty.setDuration(350L);
        ty.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(0f, 1f);
        a.setDuration(140L);
        a.setInterpolator(new LinearInterpolator());
        set.addAnimation(sc);
        set.addAnimation(ty);
        set.addAnimation(a);
        set.setZAdjustment(Animation.ZORDER_TOP);
        set.setDetachWallpaper(true);
        return set;
    }

    private static Animation taskOpenExit() {
        AnimationSet set = new AnimationSet(false);
        ScaleAnimation sc = new ScaleAnimation(
                1f, 0.92f, 1f, 0.92f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(350L);
        sc.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(1f, 0.55f);
        a.setDuration(320L);
        a.setInterpolator(PixelPathInterpolator.emphasized());
        set.addAnimation(sc);
        set.addAnimation(a);
        return set;
    }

    private static Animation taskCloseEnter() {
        AnimationSet set = new AnimationSet(false);
        ScaleAnimation sc = new ScaleAnimation(
                0.92f, 1f, 0.92f, 1f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(350L);
        sc.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        AlphaAnimation a = new AlphaAnimation(0.55f, 1f);
        a.setDuration(300L);
        a.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        set.addAnimation(sc);
        set.addAnimation(a);
        return set;
    }

    private static Animation taskCloseExit() {
        AnimationSet set = new AnimationSet(false);
        ScaleAnimation sc = new ScaleAnimation(
                1f, 0.84f, 1f, 0.84f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(320L);
        sc.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(1f, 0f);
        a.setDuration(220L);
        a.setInterpolator(PixelPathInterpolator.emphasizedAccel());
        set.addAnimation(sc);
        set.addAnimation(a);
        set.setZAdjustment(Animation.ZORDER_TOP);
        return set;
    }

    // Pressing Home from an App (wallpaper_open): exiting app scales 1.0->0.84, Home zooms 1.06->1.0!
    private static Animation wallpaperOpenEnter() {
        AnimationSet set = new AnimationSet(false);
        ScaleAnimation sc = new ScaleAnimation(
                1.06f, 1f, 1.06f, 1f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(350L);
        sc.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        AlphaAnimation a = new AlphaAnimation(0.70f, 1f);
        a.setDuration(260L);
        a.setInterpolator(PixelPathInterpolator.emphasizedDecel());
        set.addAnimation(sc);
        set.addAnimation(a);
        set.setDetachWallpaper(true);
        return set;
    }

    private static Animation wallpaperOpenExit() {
        AnimationSet set = new AnimationSet(false);
        ScaleAnimation sc = new ScaleAnimation(
                1f, 0.84f, 1f, 0.84f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(300L);
        sc.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(1f, 0f);
        a.setDuration(220L);
        a.setInterpolator(PixelPathInterpolator.emphasizedAccel());
        set.addAnimation(sc);
        set.addAnimation(a);
        set.setZAdjustment(Animation.ZORDER_TOP);
        return set;
    }

    // Home shrinking behind newly launched app
    private static Animation wallpaperCloseExit() {
        AnimationSet set = new AnimationSet(false);
        ScaleAnimation sc = new ScaleAnimation(
                1f, 0.92f, 1f, 0.92f,
                Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
        sc.setDuration(350L);
        sc.setInterpolator(PixelPathInterpolator.emphasized());
        AlphaAnimation a = new AlphaAnimation(1f, 0.55f);
        a.setDuration(320L);
        a.setInterpolator(PixelPathInterpolator.emphasized());
        set.addAnimation(sc);
        set.addAnimation(a);
        return set;
    }
}
