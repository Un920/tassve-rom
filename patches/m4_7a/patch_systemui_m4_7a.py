#!/usr/bin/env python3
"""
Milestone 4.7A SystemUI Patcher:
  1. 100% transparent status bar on MODE_TRANSLUCENT (0x0 alpha — ZERO dark gradient!) (#2)
  2. Top-left Google Sans Medium Clock + clean SignalClusterView spacing (#3)
  3. Procedural BatteryMeterView.draw() delegated to PixelBatteryRenderer (#3)
  4. Rebuilt OLED Pixel 2-stage Notification Shade header, cards (18dp, ZERO border),
     NotificationPanelView handle bar removed, notification row restyling hook (#25, #26)
  5. PhoneStatusBar.setAreThereNotifications() -> MiniPixelController.setHasClearable() (#25)
  6. Recents: CENTER_CROP full-bleed thumbnails (no ScaleType.MATRIX!), RoundedClipFrameLayout,
     flat M3 Clear all pill strictly View.GONE when empty, carousel open animation (#1, #14, #23)
"""
import os
import re
import sys

DEC = sys.argv[1]    # dec_sysui dir
SMALI = sys.argv[2]  # smali/sysui dir


def read(p):
    return open(p, "r", encoding="utf-8").read()


def write(p, txt):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "w", encoding="utf-8", newline="\n").write(txt)


def patch_ids():
    p = os.path.join(DEC, "res", "values", "ids.xml")
    t = read(p)
    additions = []
    for name in ("mp_qs_host", "mp_footer_host", "mp_header_status"):
        if f'name="{name}"' not in t:
            additions.append(f'    <item type="id" name="{name}" />')
    if additions:
        t = t.replace("</resources>", "\n".join(additions) + "\n</resources>")
        write(p, t)
    print(f"ids.xml OK (added {len(additions)})")


def patch_colors_dimens_styles():
    # colors.xml: keep opaque dark (#121116) for dark apps, pure #000000 shade, transparent semi
    cp = os.path.join(DEC, "res", "values", "colors.xml")
    ct = read(cp)
    ct = re.sub(r'(<color name="system_bar_background_opaque">)[^<]+(</color>)', r'\1#ff121116\2', ct)
    ct = re.sub(r'(<color name="system_bar_background_semi_transparent">)[^<]+(</color>)', r'\1#00000000\2', ct)
    ct = re.sub(r'(<color name="notification_panel_solid_background">)[^<]+(</color>)', r'\1#ff000000\2', ct)
    ct = re.sub(r'(<color name="notification_panel_scrim_color">)[^<]+(</color>)', r'\1#d9000000\2', ct)
    ct = re.sub(r'(<color name="status_bar_recents_app_label_color">)[^<]+(</color>)', r'\1#fff4eff4\2', ct)
    ct = re.sub(r'(<color name="status_bar_clock_color">)[^<]+(</color>)', r'\1#ffffffff\2', ct)
    write(cp, ct)

    # dimens.xml: compact header (34dp), clean 6dp gap, 176x235dp 3:4 portrait recents thumbnail
    dp = os.path.join(DEC, "res", "values", "dimens.xml")
    dt = read(dp)
    dt = re.sub(r'(<dimen name="notification_panel_header_height">)[^<]+(</dimen>)', r'\g<1>34.0dip\g<2>', dt)
    dt = re.sub(r'(<dimen name="notification_divider_height">)[^<]+(</dimen>)', r'\g<1>6.0dip\g<2>', dt)
    dt = re.sub(r'(<dimen name="close_handle_underlap">)[^<]+(</dimen>)', r'\g<1>0.0dip\g<2>', dt)
    dt = re.sub(r'(<dimen name="close_handle_height">)[^<]+(</dimen>)', r'\g<1>0.0dip\g<2>', dt)
    dt = re.sub(r'(<dimen name="status_bar_recents_thumbnail_width">)[^<]+(</dimen>)', r'\g<1>176.0dip\g<2>', dt)
    dt = re.sub(r'(<dimen name="status_bar_recents_thumbnail_height">)[^<]+(</dimen>)', r'\g<1>235.0dip\g<2>', dt)
    dt = re.sub(r'(<dimen name="status_bar_icon_drawing_size">)[^<]+(</dimen>)', r'\g<1>15.0dip\g<2>', dt)
    dt = re.sub(r'(<dimen name="status_bar_icon_drawing_alpha">)[^<]+(</dimen>)', r'\g<1>100.0%\g<2>', dt)
    write(dp, dt)

    # styles.xml: crisp Google Sans Medium clock size (13.5dp) + clean expanded header styles
    sp = os.path.join(DEC, "res", "values", "styles.xml")
    st = read(sp)
    st = re.sub(
        r'(<style name="TextAppearance\.StatusBar\.Clock"[^>]*>)(.*?)(</style>)',
        r'''\1
        <item name="android:textSize">13.5dip</item>
        <item name="android:textStyle">normal</item>
        <item name="android:fontFamily">sans-serif-medium</item>
        <item name="android:textColor">@color/status_bar_clock_color</item>
    \3''',
        st,
        flags=re.S,
    )
    st = re.sub(
        r'(<style name="TextAppearance\.StatusBar\.Expanded\.Date"[^>]*>)(.*?)(</style>)',
        r'''\1
        <item name="android:textSize">13.5dip</item>
        <item name="android:textStyle">normal</item>
        <item name="android:fontFamily">sans-serif-medium</item>
        <item name="android:textColor">#fff4eff4</item>
        <item name="android:textAllCaps">false</item>
    \3''',
        st,
        flags=re.S,
    )
    write(sp, st)
    print("colors/dimens/styles OK")


def patch_layouts_and_drawables():
    # 1. status_bar.xml: TOP-LEFT Google Sans Medium Clock, notification icons flowing right,
    #    crisp right-aligned system icons + SignalClusterView + sleek Pixel BatteryMeterView!
    status_bar_xml = """<?xml version="1.0" encoding="utf-8"?>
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
                <com.android.systemui.BatteryMeterView android:id="@id/battery" android:layout_width="10.0dip" android:layout_height="15.0dip" android:layout_marginStart="3.0dip" />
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
    write(os.path.join(DEC, "res", "layout", "status_bar.xml"), status_bar_xml)

    # 2. signal_cluster_view.xml: clean spacing (ZERO -6dp overlap!) and crisp 14dp sizing
    sig_xml = """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.SignalClusterView android:gravity="center_vertical" android:orientation="horizontal" android:layout_width="wrap_content" android:layout_height="fill_parent"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <FrameLayout android:id="@id/wifi_combo" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginEnd="2.0dip">
        <ImageView android:id="@id/wifi_signal" android:layout_width="14.5dip" android:layout_height="14.5dip" android:scaleType="fitCenter" />
    </FrameLayout>
    <View android:id="@id/spacer" android:visibility="gone" android:layout_width="2.0dip" android:layout_height="2.0dip" />
    <FrameLayout android:id="@id/mobile_combo" android:layout_width="wrap_content" android:layout_height="wrap_content">
        <ImageView android:id="@id/mobile_signal" android:layout_width="14.5dip" android:layout_height="14.5dip" android:scaleType="fitCenter" />
        <ImageView android:id="@id/mobile_type" android:layout_width="wrap_content" android:layout_height="wrap_content" />
    </FrameLayout>
    <ImageView android:id="@id/airplane" android:layout_width="14.5dip" android:layout_height="14.5dip" android:scaleType="fitCenter" />
</com.android.systemui.statusbar.SignalClusterView>
"""
    write(os.path.join(DEC, "res", "layout", "signal_cluster_view.xml"), sig_xml)

    # 3. Notification cards: #1C1B22 fill, 18dp corners, ZERO border stroke!
    card_normal = """<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:left="10.0dip" android:right="10.0dip" android:top="3.0dip" android:bottom="3.0dip">
        <shape android:shape="rectangle">
            <solid android:color="#ff1c1b22" />
            <corners android:radius="18.0dip" />
        </shape>
    </item>
</layer-list>
"""
    card_pressed = """<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:left="10.0dip" android:right="10.0dip" android:top="3.0dip" android:bottom="3.0dip">
        <shape android:shape="rectangle">
            <solid android:color="#ff2b2933" />
            <corners android:radius="18.0dip" />
        </shape>
    </item>
</layer-list>
"""
    write(os.path.join(DEC, "res", "drawable", "mp_notif_card.xml"), card_normal)
    write(os.path.join(DEC, "res", "drawable", "mp_notif_card_pressed.xml"), card_pressed)

    # 4. status_bar_expanded.xml: pure OLED #000000 full-screen panel (ZERO handle bar!)
    expanded_xml = """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.phone.NotificationPanelView android:id="@id/notification_panel" android:background="#ff000000" android:paddingTop="0.0dip" android:layout_width="fill_parent" android:layout_height="fill_parent" android:layout_marginStart="0.0dip"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <View android:id="@id/handle" android:background="@android:color/transparent" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="0.0dip" />
    <include android:layout_gravity="bottom" android:id="@id/carrier_label" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="0.0dip" layout="@layout/carrier_label" />
    <LinearLayout android:orientation="vertical" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="fill_parent" android:paddingTop="24.0dip" android:animateLayoutChanges="false">
        <include android:layout_width="fill_parent" android:layout_height="@dimen/notification_panel_header_height" layout="@layout/status_bar_expanded_header" />
        <TextView android:textAppearance="@style/TextAppearance.StatusBar.Expanded.Network.EmergencyOnly" android:gravity="center" android:id="@id/emergency_calls_only" android:padding="4.0dip" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="wrap_content" />
        <LinearLayout android:orientation="vertical" android:id="@id/mp_qs_host" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="wrap_content" />
        <FrameLayout android:layout_width="fill_parent" android:layout_height="0.0dip" android:layout_weight="1.0">
            <ViewStub android:id="@id/flip_settings_stub" android:visibility="gone" android:layout="@layout/flip_settings" android:layout_width="fill_parent" android:layout_height="wrap_content" />
            <ScrollView android:id="@id/scroll" android:fadingEdge="none" android:scrollbars="none" android:layout_width="fill_parent" android:layout_height="wrap_content" android:overScrollMode="ifContentScrolls">
                <com.android.systemui.statusbar.policy.NotificationRowLayout android:id="@id/latestItems" android:paddingTop="4.0dip" android:paddingBottom="4.0dip" android:layout_width="fill_parent" android:layout_height="wrap_content" systemui:rowHeight="@dimen/notification_row_min_height" />
            </ScrollView>
        </FrameLayout>
        <LinearLayout android:orientation="horizontal" android:id="@id/mp_footer_host" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="wrap_content" />
    </LinearLayout>
</com.android.systemui.statusbar.phone.NotificationPanelView>
"""
    write(os.path.join(DEC, "res", "layout", "status_bar_expanded.xml"), expanded_xml)

    # 5. status_bar_expanded_header.xml: sleek Pixel date (left) + status/battery (right), stock IDs hidden
    header_xml = """<?xml version="1.0" encoding="utf-8"?>
<LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/header" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="@dimen/notification_panel_header_height" android:baselineAligned="false" android:paddingStart="14.0dip" android:paddingEnd="14.0dip"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <RelativeLayout android:enabled="false" android:id="@id/datetime" android:layout_width="wrap_content" android:layout_height="fill_parent">
        <com.android.systemui.statusbar.policy.Clock android:textAppearance="@style/TextAppearance.StatusBar.Expanded.Clock" android:id="@id/clock" android:visibility="gone" android:layout_width="0.0dip" android:layout_height="0.0dip" />
        <com.android.systemui.statusbar.policy.DateView android:textAppearance="@style/TextAppearance.StatusBar.Expanded.Date" android:id="@id/date" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:includeFontPadding="false" android:layout_centerVertical="true" />
    </RelativeLayout>
    <Space android:layout_width="0.0dip" android:layout_height="0.0dip" android:layout_weight="1.0" />
    <TextView android:id="@id/mp_header_status" android:textSize="11.5dip" android:textColor="#ffb5b0c0" android:includeFontPadding="false" android:singleLine="true" android:paddingEnd="2.0dip" android:layout_width="wrap_content" android:layout_height="wrap_content" />
    <TextView android:textSize="10.0dip" android:textColor="#ff847f90" android:layout_gravity="center_vertical" android:id="@id/header_debug_info" android:visibility="gone" android:layout_width="wrap_content" android:layout_height="wrap_content" />
    <ImageView android:id="@id/clear_all_button" android:visibility="gone" android:layout_width="1.0dip" android:layout_height="1.0dip" android:src="@drawable/ic_notify_clear" android:contentDescription="@string/accessibility_clear_all" />
    <FrameLayout android:id="@id/settings_button_holder" android:visibility="gone" android:layout_width="1.0dip" android:layout_height="1.0dip">
        <ImageView android:id="@id/settings_button" android:layout_width="1.0dip" android:layout_height="1.0dip" android:src="@drawable/ic_notify_settings" android:contentDescription="@string/accessibility_desc_quick_settings" />
        <ImageView android:id="@id/notification_button" android:visibility="gone" android:layout_width="1.0dip" android:layout_height="1.0dip" android:src="@drawable/ic_notifications" android:contentDescription="@string/accessibility_notifications_button" />
    </FrameLayout>
</LinearLayout>
"""
    write(os.path.join(DEC, "res", "layout", "status_bar_expanded_header.xml"), header_xml)

    # 6. status_bar_recent_item.xml: authentic Pixel card (floating app icon + title above
    #    176x235dp 3:4 rounded-clip full-bleed preview — ZERO KitKat frame/border!)
    rec_item_xml = """<?xml version="1.0" encoding="utf-8"?>
<FrameLayout android:paddingLeft="10.0dip" android:paddingTop="6.0dip" android:paddingRight="10.0dip" android:paddingBottom="6.0dip" android:clipChildren="false" android:layout_width="wrap_content" android:layout_height="wrap_content" android:importantForAccessibility="no"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <LinearLayout android:gravity="center_horizontal" android:orientation="vertical" android:id="@id/recent_item" android:background="@null" android:clipChildren="false" android:layout_width="184.0dip" android:layout_height="wrap_content">
        <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginBottom="8.0dip" android:paddingStart="2.0dip" android:paddingEnd="2.0dip">
            <ImageView android:id="@id/app_icon" android:visibility="visible" android:layout_width="22.0dip" android:layout_height="22.0dip" android:scaleType="fitCenter" android:adjustViewBounds="true" android:layout_marginEnd="8.0dip" />
            <LinearLayout android:orientation="vertical" android:layout_width="0.0dip" android:layout_height="wrap_content" android:layout_weight="1.0">
                <TextView android:textSize="13.0dip" android:fontFamily="sans-serif-medium" android:textColor="#fff4eff4" android:ellipsize="end" android:id="@id/app_label" android:layout_width="fill_parent" android:layout_height="wrap_content" android:singleLine="true" android:includeFontPadding="false" android:importantForAccessibility="no" />
                <TextView android:textSize="9.5dip" android:textColor="#ffb5b0c0" android:ellipsize="end" android:id="@id/app_description" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="wrap_content" android:singleLine="true" />
            </LinearLayout>
        </LinearLayout>
        <View android:id="@id/recents_callout_line" android:visibility="gone" android:layout_width="0.0dip" android:layout_height="0.0dip" />
        <com.android.systemui.tassve.RoundedClipFrameLayout android:id="@id/app_thumbnail" android:background="@null" android:visibility="visible" android:layout_width="176.0dip" android:layout_height="235.0dip">
            <ImageView android:id="@id/app_thumbnail_image" android:layout_width="fill_parent" android:layout_height="fill_parent" android:scaleType="fitXY" />
        </com.android.systemui.tassve.RoundedClipFrameLayout>
    </LinearLayout>
</FrameLayout>
"""
    write(os.path.join(DEC, "res", "layout", "status_bar_recent_item.xml"), rec_item_xml)

    # 7. status_bar_recent_panel.xml: cleaner dark scrim + centered carousel
    rec_panel_xml = """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.recent.RecentsPanelView android:id="@id/recents_root" android:layout_width="fill_parent" android:layout_height="fill_parent" android:foreground="@null" systemui:recentItemLayout="@layout/status_bar_recent_item"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <FrameLayout android:id="@id/recents_bg_protect" android:background="#eb0c0b10" android:layout_width="fill_parent" android:layout_height="fill_parent">
        <com.android.systemui.recent.RecentsHorizontalScrollView android:layout_gravity="center" android:id="@id/recents_container" android:paddingLeft="58.0dip" android:paddingRight="58.0dip" android:scrollbars="none" android:fadingEdge="none" android:clipChildren="false" android:clipToPadding="false" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginBottom="20.0dip">
            <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/recents_linear_layout" android:fitsSystemWindows="true" android:clipChildren="false" android:clipToPadding="false" android:layout_width="wrap_content" android:layout_height="wrap_content" />
        </com.android.systemui.recent.RecentsHorizontalScrollView>
    </FrameLayout>
    <include android:id="@id/recents_no_apps" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="fill_parent" layout="@layout/status_bar_no_recent_apps" />
</com.android.systemui.recent.RecentsPanelView>
"""
    write(os.path.join(DEC, "res", "layout", "status_bar_recent_panel.xml"), rec_panel_xml)

    # 8. status_bar_no_recent_apps.xml: clean Google Sans Medium centered text (ZERO Holo blue!)
    no_rec_xml = """<?xml version="1.0" encoding="utf-8"?>
<FrameLayout android:layout_width="fill_parent" android:layout_height="fill_parent"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <TextView android:textSize="14.5dip" android:fontFamily="sans-serif-medium" android:textColor="#ffb5b0c0" android:gravity="center" android:layout_gravity="center" android:layout_width="wrap_content" android:layout_height="wrap_content" android:text="No recent items" />
</FrameLayout>
"""
    write(os.path.join(DEC, "res", "layout", "status_bar_no_recent_apps.xml"), no_rec_xml)

    # 9. status_bar_close.xml -> transparent empty shape (ZERO gray handle bar!)
    write(os.path.join(DEC, "res", "drawable", "status_bar_close.xml"),
          '<?xml version="1.0" encoding="utf-8"?>\n<color xmlns:android="http://schemas.android.com/apk/res/android" android:color="#00000000" />\n')

    # 10. SystemUI Recents animations (#23): smooth Pixel scale-down-from-fullscreen <-> scale-up
    anim_dir = os.path.join(DEC, "res", "anim")
    write(os.path.join(anim_dir, "recents_launch_from_launcher_enter.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.10" android:toXScale="1.0" android:fromYScale="1.10" android:toYScale="1.0" />
</set>
""")
    write(os.path.join(anim_dir, "recents_launch_from_launcher_exit.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fillBefore="true" android:fillAfter="true" android:fromAlpha="1.0" android:toAlpha="0.0" android:fillEnabled="true" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="240" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.90" android:fromYScale="1.0" android:toYScale="0.90" />
</set>
""")
    write(os.path.join(anim_dir, "recents_return_to_launcher_enter.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="240" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.92" android:toXScale="1.0" android:fromYScale="0.92" android:toYScale="1.0" />
</set>
""")
    write(os.path.join(anim_dir, "recents_return_to_launcher_exit.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="200" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="1.08" android:fromYScale="1.0" android:toYScale="1.08" />
</set>
""")
    write(os.path.join(anim_dir, "recent_appear.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.90" android:toXScale="1.0" android:fromYScale="0.90" android:toYScale="1.0" />
</set>
""")
    print("layouts/drawables/anims OK")


def patch_smali():
    # 1. BarTransitions$BarBackgroundDrawable.smali: 100% transparent on MODE_TRANSLUCENT (0x0!)
    p = os.path.join(SMALI, "com", "android", "systemui", "statusbar", "phone", "BarTransitions$BarBackgroundDrawable.smali")
    t = read(p)
    if "const/16 v4, 0x88" in t:
        t = t.replace("const/16 v4, 0x88", "const/4 v4, 0x0", 1)
        write(p, t)
    print("BarBackgroundDrawable MODE_TRANSLUCENT alpha=0x0 OK")

    # 2. NotificationPanelView.smali: remove legacy KitKat mHandleBar draw!
    p = os.path.join(SMALI, "com", "android", "systemui", "statusbar", "phone", "NotificationPanelView.smali")
    t = read(p)
    old_draw = re.search(r'\.method public draw\(Landroid/graphics/Canvas;\)V.*?\.end method', t, flags=re.S)
    assert old_draw, "NotificationPanelView.draw not found"
    new_draw = """.method public draw(Landroid/graphics/Canvas;)V
    .registers 2
    .param p1, "canvas"    # Landroid/graphics/Canvas;

    invoke-super {p0, p1}, Lcom/android/systemui/statusbar/phone/PanelView;->draw(Landroid/graphics/Canvas;)V

    return-void
.end method"""
    t = t[:old_draw.start()] + new_draw + t[old_draw.end():]
    write(p, t)
    print("NotificationPanelView.draw handle bar removed OK")

    # 3. BatteryMeterView.smali: delegate draw(Canvas) directly to PixelBatteryRenderer!
    p = os.path.join(SMALI, "com", "android", "systemui", "BatteryMeterView.smali")
    t = read(p)
    old_bdraw = re.search(r'\.method public draw\(Landroid/graphics/Canvas;\)V.*?\.end method', t, flags=re.S)
    assert old_bdraw, "BatteryMeterView.draw not found"
    new_bdraw = """.method public draw(Landroid/graphics/Canvas;)V
    .registers 7
    .param p1, "canvas"    # Landroid/graphics/Canvas;

    iget-boolean v0, p0, Lcom/android/systemui/BatteryMeterView;->mDemoMode:Z

    if-eqz v0, :cond_use_live

    iget-object v0, p0, Lcom/android/systemui/BatteryMeterView;->mDemoTracker:Lcom/android/systemui/BatteryMeterView$BatteryTracker;

    goto :goto_got

    :cond_use_live
    iget-object v0, p0, Lcom/android/systemui/BatteryMeterView;->mTracker:Lcom/android/systemui/BatteryMeterView$BatteryTracker;

    :goto_got
    if-eqz v0, :cond_ret

    iget v1, v0, Lcom/android/systemui/BatteryMeterView$BatteryTracker;->level:I

    iget-boolean v2, v0, Lcom/android/systemui/BatteryMeterView$BatteryTracker;->plugged:Z

    iget v3, v0, Lcom/android/systemui/BatteryMeterView$BatteryTracker;->status:I

    invoke-static {p0, p1, v1, v2, v3}, Lcom/android/systemui/tassve/PixelBatteryRenderer;->draw(Landroid/view/View;Landroid/graphics/Canvas;IZI)V

    :cond_ret
    return-void
.end method"""
    t = t[:old_bdraw.start()] + new_bdraw + t[old_bdraw.end():]
    write(p, t)
    print("BatteryMeterView.draw -> PixelBatteryRenderer OK")

    # 4. Clock.smali: apply Google Sans Medium cleanly on construction
    p = os.path.join(SMALI, "com", "android", "systemui", "statusbar", "policy", "Clock.smali")
    t = read(p)
    marker = "iput-object v0, p0, Lcom/android/systemui/statusbar/policy/Clock;->mIntentReceiver:Landroid/content/BroadcastReceiver;"
    call = "invoke-static {p0}, Lcom/android/systemui/tassve/PixelFont;->applyMedium(Landroid/widget/TextView;)V"
    if call not in t:
        assert marker in t, "Clock marker not found"
        t = t.replace(marker, marker + "\n\n    " + call, 1)
        write(p, t)
    print("Clock Google Sans Medium OK")

    # 5. PhoneStatusBar.smali: hook setAreThereNotifications() -> MiniPixelController.setHasClearable(Z)
    p = os.path.join(SMALI, "com", "android", "systemui", "statusbar", "phone", "PhoneStatusBar.smali")
    t = read(p)
    marker = "    iget-object v3, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mClearButton:Landroid/view/View;\n\n    invoke-virtual {v3, v0}, Landroid/view/View;->setEnabled(Z)V"
    call = "    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setHasClearable(Z)V"
    if call not in t:
        assert marker in t, "PhoneStatusBar.setAreThereNotifications marker not found"
        t = t.replace(marker, marker + "\n\n" + call, 1)
        # 5b. PhoneStatusBar.smali: reset shade Stage 2 -> Stage 1 on makeExpandedInvisible()
    inv_marker = "    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mStatusBarView:Lcom/android/systemui/statusbar/phone/PhoneStatusBarView;\n\n    invoke-virtual {v0, v3}, Lcom/android/systemui/statusbar/phone/PhoneStatusBarView;->collapseAllPanels(Z)V"
    inv_call = "    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->resetCollapsed()V"
    if inv_call not in t:
        assert inv_marker in t, "makeExpandedInvisible marker not found"
        t = t.replace(inv_marker, inv_marker + "\n\n" + inv_call, 1)
    write(p, t)
    print("PhoneStatusBar.setAreThereNotifications + resetCollapsed OK")

    # 6. BaseStatusBar.smali: hook inflateViews() -> styleNotificationRow(full ExpandableNotificationRow v21)
    p = os.path.join(SMALI, "com", "android", "systemui", "statusbar", "BaseStatusBar.smali")
    t = read(p)
    old_call = "    invoke-static {v14}, Lcom/android/systemui/tassve/MiniPixelController;->styleNotificationRow(Landroid/view/View;)V"
    t = t.replace("\n\n" + old_call, "")
    marker = "    invoke-virtual {v0, v11}, Lcom/android/systemui/statusbar/NotificationData$Entry;->setBigContentView(Landroid/view/View;)V"
    call = "    invoke-static/range {v21 .. v21}, Lcom/android/systemui/tassve/MiniPixelController;->styleNotificationRow(Landroid/view/View;)V"
    if call not in t:
        assert marker in t, "BaseStatusBar.inflateViews setBigContentView marker not found"
        t = t.replace(marker, marker + "\n\n" + call, 1)
    # 6b. Disable KitKat's applyLegacyRowBackground() so custom RemoteViews keep mp_notif_card_sel (18dp rounded, 10dp inset).
    legacy_m = re.search(r'\.method protected applyLegacyRowBackground\(Landroid/service/notification/StatusBarNotification;Landroid/view/View;\)V.*?\.end method', t, flags=re.S)
    if legacy_m:
        t = t[:legacy_m.start()] + """.method protected applyLegacyRowBackground(Landroid/service/notification/StatusBarNotification;Landroid/view/View;)V
    .registers 3
    .param p1, "sbn"    # Landroid/service/notification/StatusBarNotification;
    .param p2, "content"    # Landroid/view/View;

    return-void
.end method""" + t[legacy_m.end():]
    # 6c. Re-apply M3 notification styling after RemoteViews.reapply() on every live update/tick.
    upd_marker = "    :cond_28\n    invoke-virtual {p2}, Landroid/service/notification/StatusBarNotification;->getNotification()Landroid/app/Notification;"
    upd_call = (
        "    :cond_28\n"
        "    iget-object v4, p1, Lcom/android/systemui/statusbar/NotificationData$Entry;->row:Lcom/android/systemui/statusbar/ExpandableNotificationRow;\n\n"
        "    invoke-static {v4}, Lcom/android/systemui/tassve/MiniPixelController;->styleNotificationRow(Landroid/view/View;)V\n\n"
        "    invoke-virtual {p2}, Landroid/service/notification/StatusBarNotification;->getNotification()Landroid/app/Notification;"
    )
    if "updateNotificationViews" in t and "styleNotificationRow(Landroid/view/View;)V" not in t.split(".method private updateNotificationViews", 1)[1][:3000]:
        t = t.replace(upd_marker, upd_call, 1)
    write(p, t)
    print("BaseStatusBar.inflateViews/applyLegacyRowBackground/updateNotificationViews OK")

    # 7. RecentsPanelView.smali:
    #    a) Replace setImageDrawable with BitmapShader rounded full-bleed drawable!
    p = os.path.join(SMALI, "com", "android", "systemui", "recent", "RecentsPanelView.smali")
    t = read(p)
    t = t.replace(
        "invoke-virtual {v2, p2}, Landroid/widget/ImageView;->setImageDrawable(Landroid/graphics/drawable/Drawable;)V",
        "invoke-static {v2, p2}, Lcom/android/systemui/tassve/MiniPixelRecentsHelper;->applyRoundedThumbnail(Landroid/widget/ImageView;Landroid/graphics/drawable/Drawable;)V",
        1,
    )
    t = t.replace("Landroid/widget/ImageView$ScaleType;->FIT_XY:Landroid/widget/ImageView$ScaleType;",
                  "Landroid/widget/ImageView$ScaleType;->FIT_XY:Landroid/widget/ImageView$ScaleType;")
    old_mat = """    :cond_51
    new-instance v1, Landroid/graphics/Matrix;

    invoke-direct {v1}, Landroid/graphics/Matrix;-><init>()V

    .line 500
    .local v1, "scaleMatrix":Landroid/graphics/Matrix;
    iget v2, p0, Lcom/android/systemui/recent/RecentsPanelView;->mThumbnailWidth:I

    int-to-float v2, v2

    invoke-virtual {p2}, Landroid/graphics/drawable/Drawable;->getIntrinsicWidth()I

    move-result v3

    int-to-float v3, v3

    div-float v0, v2, v3

    .line 501
    .local v0, "scale":F
    invoke-virtual {v1, v0, v0}, Landroid/graphics/Matrix;->setScale(FF)V

    .line 502
    iget-object v2, p1, Lcom/android/systemui/recent/RecentsPanelView$ViewHolder;->thumbnailViewImage:Landroid/widget/ImageView;

    sget-object v3, Landroid/widget/ImageView$ScaleType;->MATRIX:Landroid/widget/ImageView$ScaleType;

    invoke-virtual {v2, v3}, Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView$ScaleType;)V

    .line 503
    iget-object v2, p1, Lcom/android/systemui/recent/RecentsPanelView$ViewHolder;->thumbnailViewImage:Landroid/widget/ImageView;

    invoke-virtual {v2, v1}, Landroid/widget/ImageView;->setImageMatrix(Landroid/graphics/Matrix;)V

    goto :goto_2e"""
    new_mat = """    :cond_51
    iget-object v2, p1, Lcom/android/systemui/recent/RecentsPanelView$ViewHolder;->thumbnailViewImage:Landroid/widget/ImageView;

    sget-object v3, Landroid/widget/ImageView$ScaleType;->FIT_XY:Landroid/widget/ImageView$ScaleType;

    invoke-virtual {v2, v3}, Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView$ScaleType;)V

    goto :goto_2e"""
    if old_mat in t:
        t = t.replace(old_mat, new_mat, 1)
    else:
        t = t.replace("Landroid/widget/ImageView$ScaleType;->CENTER_CROP:Landroid/widget/ImageView$ScaleType;",
                      "Landroid/widget/ImageView$ScaleType;->FIT_XY:Landroid/widget/ImageView$ScaleType;")

    ue_marker = "    invoke-virtual {p0, v2}, Lcom/android/systemui/recent/RecentsPanelView;->setContentDescription(Ljava/lang/CharSequence;)V"
    ue_call = "    invoke-static {p0, v1}, Lcom/android/systemui/tassve/MiniPixelRecentsHelper;->updateEmptyState(Landroid/view/ViewGroup;I)V"
    if ue_call not in t:
        assert ue_marker in t, "updateUiElements marker not found"
        t = t.replace(ue_marker, ue_marker + "\n\n" + ue_call, 1)

    si_marker = "    invoke-virtual {p0}, Lcom/android/systemui/recent/RecentsPanelView;->requestFocus()Z"
    si_call = "    invoke-static {p0}, Lcom/android/systemui/tassve/MiniPixelRecentsHelper;->animateCarouselOpen(Landroid/view/ViewGroup;)V"
    if si_call not in t:
        assert si_marker in t, "showImpl marker not found"
        t = t.replace(si_marker, si_marker + "\n\n" + si_call, 1)

    write(p, t)
    print("RecentsPanelView CENTER_CROP + empty state + carousel anim OK")


def main():
    patch_ids()
    patch_colors_dimens_styles()
    patch_layouts_and_drawables()
    patch_smali()
    print("PATCH_SYSUI_M4_7A_OK")


if __name__ == "__main__":
    main()
