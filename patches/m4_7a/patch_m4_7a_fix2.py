#!/usr/bin/env python3
"""
Milestone 4.7A Fix-2 Patcher:
  1. Recents.smali (#1): ALWAYS use ActivityOptions.makeCustomAnimation(recents_launch_from_launcher_enter/exit)
     even when jumping straight from an app into Recents (eliminates KitKat's old thumbnail-scale-down anim!).
     Also upgrades res/anim/recents_*.xml to crisp M3-style scale+fade animations.
  2. WindowManagerService.smali (#2): route screenshotApplications() through PixelScreenshotHelper.screenshot()
     so software PixelFlinger / libagl GL_FRAMEBUFFER_COMPLETE_OES failures never drop Recents app previews!
  3. status_bar.xml, signal_cluster_view.xml & signal/wifi PNG optical centering (#7):
     - One UI 8/9 horizontal pill BatteryMeterView (26.0dp x 14.0dp)
     - Optically centered signal & Wi-Fi glyphs matching exact battery vertical midline!
"""
import os
import re
import sys
from PIL import Image

DEC_SYSUI = sys.argv[1]
SMALI_SYSUI = sys.argv[2]
SMALI_SERVICES = sys.argv[3]


def read(p):
    return open(p, "r", encoding="utf-8").read()


def write(p, t):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "w", encoding="utf-8", newline="\n").write(t)


def patch_recents_anim():
    # 1. Force Recents.toggleRecents() to ALWAYS launch via custom M3 animation (never KitKat thumbnailScaleDown!)
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "Recents.smali")
    t = read(p)
    marker = "    if-nez v13, :cond_84"
    assert marker in t, "if-nez v13, :cond_84 not found in Recents.smali"
    # Always fall into the custom-animation branch (0x7f05000c, 0x7f05000d)
    t = t.replace(
        "    if-nez v13, :cond_84",
        "    # Always use Pixel custom animation when entering Recents (from Home OR straight from app!)\n    goto :cond_always_custom\n    :cond_always_custom",
        1,
    )
    # Also ensure forceOpaqueBackground() check always takes custom animation path
    old_opaque = "    if-eqz v34, :cond_62"
    assert old_opaque in t, "if-eqz v34, :cond_62 not found in Recents.smali"
    t = t.replace(old_opaque, "    nop", 1)
    write(p, t)
    print("Recents.smali -> always M3 custom transition OK")

    # 2. Upgrade recents_*.xml inside SystemUI
    anim_dir = os.path.join(DEC_SYSUI, "res", "anim")
    write(
        os.path.join(anim_dir, "recents_launch_from_launcher_enter.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_quint" android:duration="240" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_quint" android:duration="300" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.12" android:toXScale="1.0" android:fromYScale="1.12" android:toYScale="1.0" />
</set>
""",
    )
    write(
        os.path.join(anim_dir, "recents_launch_from_launcher_exit.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/accelerate_cubic" android:duration="220" android:fillBefore="true" android:fillAfter="true" android:fromAlpha="1.0" android:toAlpha="0.0" android:fillEnabled="true" />
    <scale android:interpolator="@android:interpolator/decelerate_quint" android:duration="300" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.86" android:fromYScale="1.0" android:toYScale="0.86" />
</set>
""",
    )
    write(
        os.path.join(anim_dir, "recents_return_to_launcher_enter.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_quint" android:duration="240" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_quint" android:duration="280" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.92" android:toXScale="1.0" android:fromYScale="0.92" android:toYScale="1.0" />
</set>
""",
    )
    write(
        os.path.join(anim_dir, "recents_return_to_launcher_exit.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/accelerate_cubic" android:duration="200" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_quint" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="1.10" android:fromYScale="1.0" android:toYScale="1.10" />
</set>
""",
    )
    print("recents_*.xml M3 animations OK")


def patch_screenshot_helper():
    p = os.path.join(SMALI_SERVICES, "com", "android", "server", "wm", "WindowManagerService.smali")
    t = read(p)
    old_call = "invoke-static {v12, v9, v0, v1}, Landroid/view/SurfaceControl;->screenshot(IIII)Landroid/graphics/Bitmap;"
    new_call = "invoke-static {v12, v9, v0, v1}, Lcom/android/server/wm/PixelScreenshotHelper;->screenshot(IIII)Landroid/graphics/Bitmap;"
    assert old_call in t, "SurfaceControl.screenshot call not found in WindowManagerService.smali"
    t = t.replace(old_call, new_call, 1)
    write(p, t)
    print("WindowManagerService.smali -> PixelScreenshotHelper OK")


def recenter_png(path, pad_frac=0.06):
    im = Image.open(path).convert("RGBA")
    bbox = im.getbbox()
    if not bbox:
        return False
    w, h = im.size
    crop = im.crop(bbox)
    cw, ch = crop.size
    avail = max(1, int(round(min(w, h) * (1.0 - 2.0 * pad_frac))))
    scale = avail / float(max(cw, ch))
    nw = max(1, int(round(cw * scale)))
    nh = max(1, int(round(ch * scale)))
    if nw != cw or nh != ch:
        crop = crop.resize((nw, nh), Image.LANCZOS)
    canvas = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ox = (w - nw) // 2
    oy = (h - nh) // 2
    canvas.alpha_composite(crop, (ox, oy))
    canvas.save(path, "PNG", optimize=True)
    return True


def patch_statusbar_battery_signal():
    # 1. status_bar.xml: One UI 8/9 horizontal pill BatteryMeterView (26dp x 14dp) + crisp vertical alignment
    sb_xml = """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.phone.PhoneStatusBarView android:orientation="vertical" android:id="@id/status_bar" android:background="@android:color/transparent" android:focusable="true" android:fitsSystemWindows="true" android:descendantFocusability="afterDescendants"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <ImageView android:id="@id/notification_lights_out" android:paddingBottom="2.0dip" android:visibility="gone" android:layout_width="@dimen/status_bar_icon_size" android:layout_height="fill_parent" android:src="@drawable/ic_sysbar_lights_out_dot_small" android:scaleType="center" android:paddingStart="6.0dip" />
    <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/status_bar_contents" android:layout_width="fill_parent" android:layout_height="fill_parent" android:paddingStart="8.0dip" android:paddingEnd="8.0dip">
        <com.android.systemui.statusbar.policy.Clock android:textAppearance="@style/TextAppearance.StatusBar.Clock" android:gravity="start|center_vertical" android:id="@id/clock" android:layout_width="wrap_content" android:layout_height="fill_parent" android:singleLine="true" android:includeFontPadding="false" android:paddingEnd="6.0dip" />
        <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/notification_icon_area" android:layout_width="0.0dip" android:layout_height="fill_parent" android:layout_weight="1.0">
            <com.android.systemui.statusbar.StatusBarIconView android:id="@id/moreIcon" android:visibility="gone" android:layout_width="@dimen/status_bar_icon_size" android:layout_height="fill_parent" android:src="@drawable/stat_notify_more" />
            <com.android.systemui.statusbar.phone.IconMerger android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/notificationIcons" android:layout_width="fill_parent" android:layout_height="fill_parent" />
        </LinearLayout>
        <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/system_icon_area" android:layout_width="wrap_content" android:layout_height="fill_parent">
            <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/statusIcons" android:layout_width="wrap_content" android:layout_height="fill_parent" />
            <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/signal_battery_cluster" android:layout_width="wrap_content" android:layout_height="fill_parent" android:paddingStart="2.0dip">
                <include android:id="@id/signal_cluster" android:layout_width="wrap_content" android:layout_height="fill_parent" layout="@layout/signal_cluster_view" />
                <com.android.systemui.BatteryMeterView android:layout_gravity="center_vertical" android:id="@id/battery" android:layout_width="26.0dip" android:layout_height="14.0dip" android:layout_marginStart="4.0dip" />
            </LinearLayout>
        </LinearLayout>
    </LinearLayout>
    <LinearLayout android:orientation="horizontal" android:id="@id/ticker" android:animationCache="false" android:layout_width="fill_parent" android:layout_height="fill_parent" android:paddingStart="8.0dip">
        <ImageSwitcher android:id="@id/tickerIcon" android:layout_width="@dimen/status_bar_icon_size" android:layout_height="@dimen/status_bar_icon_size" android:layout_marginEnd="4.0dip">
            <com.android.systemui.statusbar.AnimatedImageView android:layout_width="@dimen/status_bar_icon_size" android:layout_height="@dimen/status_bar_icon_size" android:scaleType="center" />
            <com.android.systemui.statusbar.AnimatedImageView android:layout_width="@dimen/status_bar_icon_size" android:layout_height="@dimen/status_bar_icon_size" android:scaleType="center" />
        </ImageSwitcher>
        <com.android.systemui.statusbar.phone.TickerView android:id="@id/tickerText" android:paddingTop="2.0dip" android:layout_width="0.0dip" android:layout_height="wrap_content" android:layout_weight="1.0" android:paddingEnd="10.0dip">
            <TextView android:textAppearance="@style/TextAppearance.StatusBar.PhoneTicker" android:layout_width="fill_parent" android:layout_height="wrap_content" android:singleLine="true" />
            <TextView android:textAppearance="@style/TextAppearance.StatusBar.PhoneTicker" android:layout_width="fill_parent" android:layout_height="wrap_content" android:singleLine="true" />
        </com.android.systemui.statusbar.phone.TickerView>
    </LinearLayout>
</com.android.systemui.statusbar.phone.PhoneStatusBarView>
"""
    write(os.path.join(DEC_SYSUI, "res", "layout", "status_bar.xml"), sb_xml)

    # 2. signal_cluster_view.xml: centered optical alignment matching 14dp horizontal pill battery!
    sig_xml = """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.SignalClusterView android:gravity="center_vertical" android:orientation="horizontal" android:layout_width="wrap_content" android:layout_height="fill_parent"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <FrameLayout android:layout_gravity="center_vertical" android:id="@id/wifi_combo" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginEnd="3.0dip">
        <ImageView android:layout_gravity="center" android:id="@id/wifi_signal" android:layout_width="13.5dip" android:layout_height="13.5dip" android:scaleType="fitCenter" />
    </FrameLayout>
    <View android:id="@id/spacer" android:visibility="gone" android:layout_width="2.0dip" android:layout_height="2.0dip" />
    <FrameLayout android:layout_gravity="center_vertical" android:id="@id/mobile_combo" android:layout_width="wrap_content" android:layout_height="wrap_content">
        <ImageView android:layout_gravity="center" android:id="@id/mobile_signal" android:layout_width="13.5dip" android:layout_height="13.5dip" android:scaleType="fitCenter" />
        <ImageView android:layout_gravity="center_vertical|start" android:id="@id/mobile_type" android:layout_width="wrap_content" android:layout_height="wrap_content" />
    </FrameLayout>
    <ImageView android:layout_gravity="center_vertical" android:id="@id/airplane" android:layout_width="13.5dip" android:layout_height="13.5dip" android:scaleType="fitCenter" />
</com.android.systemui.statusbar.SignalClusterView>
"""
    write(os.path.join(DEC_SYSUI, "res", "layout", "signal_cluster_view.xml"), sig_xml)

    # 3. Re-center signal & wifi PNGs tightly on their ink bounding box across all buckets!
    res_dir = os.path.join(DEC_SYSUI, "res")
    fixed = 0
    for bucket in os.listdir(res_dir):
        if not bucket.startswith("drawable-"):
            continue
        bdir = os.path.join(res_dir, bucket)
        if not os.path.isdir(bdir):
            continue
        for fn in os.listdir(bdir):
            if fn.endswith(".png") and (fn.startswith("stat_sys_signal_") or fn.startswith("stat_sys_wifi_signal_")):
                if recenter_png(os.path.join(bdir, fn), pad_frac=0.06):
                    fixed += 1
    print(f"status_bar.xml / signal_cluster_view.xml OK, recentered {fixed} PNGs")


def main():
    patch_recents_anim()
    patch_screenshot_helper()
    patch_statusbar_battery_signal()
    print("PATCH_M4_7A_FIX2_OK")


if __name__ == "__main__":
    main()
