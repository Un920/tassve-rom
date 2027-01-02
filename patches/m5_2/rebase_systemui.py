#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M4.2 / M4.6A / M4.7A / M4.7D3 / fix_recents / fix_mono_icons / fix_ui_polish
onto CM11 ARMv6 SystemUI.apk (with our eth0-safe PixelShadeView.java).
Preserves CM11 AndroidManifest.xml & META-INF/* byte-for-byte.
"""
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile
from PIL import Image

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ARTIFACTS = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts"))
TOOLS = os.path.join(ARTIFACTS, "tools")
ANDROID_JAR = os.path.join(ARTIFACTS, "legacy-sdk", "platforms", "android-19", "android.jar")
D8_BAT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat"
APKTOOL = os.path.join(TOOLS, "apktool_2.12.1.jar")
BAKSMALI = os.path.join(TOOLS, "baksmali-3.0.10-fat.jar")
SMALI = os.path.join(TOOLS, "smali-3.0.10-fat.jar")
AAPT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\aapt.exe"
OPT_APK_PY = os.path.join(REPO_ROOT, "patches", "m4_8", "optimize_apk.py")


def read_t(p):
    return open(p, "r", encoding="utf-8").read().replace("\r\n", "\n")


def write_t(p, t):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(t)


def collect_java(d):
    out = []
    for dp, _, fns in os.walk(d):
        for fn in sorted(fns):
            if fn.endswith(".java"):
                out.append(os.path.join(dp, fn))
    return out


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
    nw, nh = max(1, int(round(cw * scale))), max(1, int(round(ch * scale)))
    if nw != cw or nh != ch:
        crop = crop.resize((nw, nh), Image.LANCZOS)
    canvas = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    canvas.alpha_composite(crop, ((w - nw) // 2, (h - nh) // 2))
    canvas.save(path, "PNG", optimize=True)
    return True


def compile_sysui_helpers(work_dir):
    bdir = os.path.join(work_dir, "build_sysui_java")
    if os.path.exists(bdir):
        shutil.rmtree(bdir)
    for sub in ("classes", "dex", "smali"):
        os.makedirs(os.path.join(bdir, sub), exist_ok=True)
    m47a = os.path.join(REPO_ROOT, "patches", "m4_7a")
    m47d3 = os.path.join(REPO_ROOT, "patches", "m4_7d3")
    files = (
        collect_java(os.path.join(m47a, "sysui_src"))
        + collect_java(os.path.join(m47a, "sysui_stubs"))
        + collect_java(os.path.join(m47d3, "sysui_src"))
    )
    arg_f = os.path.join(bdir, "sources.txt")
    with open(arg_f, "w", encoding="utf-8") as f:
        for jf in files:
            f.write('"' + jf.replace("\\", "/") + '"\n')
    subprocess.check_call(["javac", "--release", "8", "-encoding", "UTF-8", "-classpath", ANDROID_JAR, "-d", os.path.join(bdir, "classes"), "@" + arg_f])
    cls_jar = os.path.join(bdir, "tassve_sysui.jar")
    subprocess.check_call(["jar", "cf", cls_jar, "-C", os.path.join(bdir, "classes"), "com/android/systemui/tassve"])
    subprocess.check_call([D8_BAT, "--min-api", "19", "--release", "--lib", ANDROID_JAR, "--output", os.path.join(bdir, "dex"), cls_jar])
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", os.path.join(bdir, "smali"), os.path.join(bdir, "dex", "classes.dex")])
    print("  [SystemUI] Compiled com.android.systemui.tassve (incl. eth0 PixelShadeView + CallChromeBridge)")
    return os.path.join(bdir, "smali", "com", "android", "systemui", "tassve")


def patch_sysui_res(dec_dir, assets_dir):
    # Copy mp_ic_* PNGs from gen_m4_7a_assets / gen_pixel_systemui_assets
    for bucket in ("drawable-mdpi", "drawable-hdpi", "drawable-xhdpi", "drawable-ldrtl-mdpi", "drawable-ldrtl-hdpi", "drawable-ldrtl-xhdpi"):
        src_d = os.path.join(assets_dir, "res", bucket)
        if not os.path.isdir(src_d):
            continue
        dst_d = os.path.join(dec_dir, "res", bucket)
        os.makedirs(dst_d, exist_ok=True)
        for fn in os.listdir(src_d):
            if fn.endswith(".png") and not fn.endswith(".9.png"):
                shutil.copy2(os.path.join(src_d, fn), os.path.join(dst_d, fn))

    # ids.xml
    ids_p = os.path.join(dec_dir, "res", "values", "ids.xml")
    ids_t = read_t(ids_p)
    adds = [f'    <item type="id" name="{n}" />' for n in ("mp_qs_host", "mp_footer_host", "mp_header_status") if f'name="{n}"' not in ids_t]
    if adds:
        ids_t = ids_t.replace("</resources>", "\n".join(adds) + "\n</resources>")
        write_t(ids_p, ids_t)

    # colors.xml
    cp = os.path.join(dec_dir, "res", "values", "colors.xml")
    ct = read_t(cp)
    for k, v in [
        ("system_bar_background_opaque", "#ff121116"),
        ("system_bar_background_semi_transparent", "#00000000"),
        ("notification_panel_solid_background", "#ff000000"),
        ("notification_panel_scrim_color", "#d9000000"),
        ("status_bar_recents_app_label_color", "#fff4eff4"),
        ("status_bar_clock_color", "#ffffffff"),
    ]:
        ct = re.sub(rf'(<color name="{k}">)[^<]+(</color>)', rf"\1{v}\2", ct)
    write_t(cp, ct)

    # dimens.xml (tight 16dp slot + 10dp drawing size -> 0.625 scale!)
    dp = os.path.join(dec_dir, "res", "values", "dimens.xml")
    dt = read_t(dp)
    dt = re.sub(r'<item type="dimen" name="status_bar_icon_size">[^<]+</item>', '<dimen name="status_bar_icon_size">16.0dip</dimen>', dt)
    for k, v in [
        ("notification_panel_header_height", "34.0dip"),
        ("notification_divider_height", "6.0dip"),
        ("close_handle_underlap", "0.0dip"),
        ("close_handle_height", "0.0dip"),
        ("status_bar_recents_thumbnail_width", "176.0dip"),
        ("status_bar_recents_thumbnail_height", "235.0dip"),
        ("status_bar_icon_size", "16.0dip"),
        ("status_bar_icon_drawing_size", "10.0dip"),
        ("status_bar_icon_drawing_alpha", "100.0%"),
    ]:
        dt = re.sub(rf'(<dimen name="{k}">)[^<]+(</dimen>)', rf"\g<1>{v}\g<2>", dt)
    write_t(dp, dt)

    # styles.xml
    sp = os.path.join(dec_dir, "res", "values", "styles.xml")
    st = read_t(sp)
    st = re.sub(
        r'(<style name="TextAppearance\.StatusBar\.Clock"[^>]*>)(.*?)(</style>)',
        r'\1\n        <item name="android:textSize">13.5dip</item>\n        <item name="android:textStyle">normal</item>\n        <item name="android:fontFamily">sans-serif-medium</item>\n        <item name="android:textColor">@color/status_bar_clock_color</item>\n    \3',
        st, flags=re.S,
    )
    st = re.sub(
        r'(<style name="TextAppearance\.StatusBar\.Expanded\.Date"[^>]*>)(.*?)(</style>)',
        r'\1\n        <item name="android:textSize">13.5dip</item>\n        <item name="android:textStyle">normal</item>\n        <item name="android:fontFamily">sans-serif-medium</item>\n        <item name="android:textColor">#fff4eff4</item>\n        <item name="android:textAllCaps">false</item>\n    \3',
        st, flags=re.S,
    )
    write_t(sp, st)

    # Notification cards + selector
    write_t(os.path.join(dec_dir, "res", "drawable", "mp_notif_card.xml"), """<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:left="10.0dip" android:right="10.0dip" android:top="3.0dip" android:bottom="3.0dip">
        <shape android:shape="rectangle">
            <solid android:color="#ff1c1b22" />
            <corners android:radius="18.0dip" />
        </shape>
    </item>
</layer-list>
""")
    write_t(os.path.join(dec_dir, "res", "drawable", "mp_notif_card_pressed.xml"), """<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:left="10.0dip" android:right="10.0dip" android:top="3.0dip" android:bottom="3.0dip">
        <shape android:shape="rectangle">
            <solid android:color="#ff2b2933" />
            <corners android:radius="18.0dip" />
        </shape>
    </item>
</layer-list>
""")
    sel_xml = """<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_pressed="true" android:drawable="@drawable/mp_notif_card_pressed" />
    <item android:drawable="@drawable/mp_notif_card" />
</selector>
"""
    write_t(os.path.join(dec_dir, "res", "drawable", "mp_notif_card_sel.xml"), sel_xml)
    write_t(os.path.join(dec_dir, "res", "drawable", "notification_row_legacy_bg.xml"), sel_xml)
    write_t(os.path.join(dec_dir, "res", "drawable", "status_bar_close.xml"),
            '<?xml version="1.0" encoding="utf-8"?>\n<color xmlns:android="http://schemas.android.com/apk/res/android" android:color="#00000000" />\n')

    # status_bar.xml (top-left Google Sans clock + 26x14dp pill battery)
    write_t(os.path.join(dec_dir, "res", "layout", "status_bar.xml"), """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.phone.PhoneStatusBarView android:orientation="vertical" android:id="@id/status_bar" android:background="@android:color/transparent" android:focusable="true" android:fitsSystemWindows="true" android:descendantFocusability="afterDescendants"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <ImageView android:id="@id/notification_lights_out" android:paddingBottom="2.0dip" android:visibility="gone" android:layout_width="@dimen/status_bar_icon_size" android:layout_height="fill_parent" android:src="@drawable/ic_sysbar_lights_out_dot_small" android:scaleType="center" android:paddingStart="6.0dip" />
    <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/status_bar_contents" android:layout_width="fill_parent" android:layout_height="fill_parent" android:paddingStart="8.0dip" android:paddingEnd="8.0dip">
        <com.android.systemui.statusbar.policy.Clock android:textAppearance="@style/TextAppearance.StatusBar.Clock" android:gravity="start|center_vertical" android:id="@id/clock" android:layout_width="wrap_content" android:layout_height="fill_parent" android:singleLine="true" android:includeFontPadding="false" android:paddingEnd="4.0dip" />
        <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/notification_icon_area" android:layout_width="0.0dip" android:layout_height="fill_parent" android:layout_weight="1.0">
            <com.android.systemui.statusbar.StatusBarIconView android:id="@id/moreIcon" android:visibility="gone" android:layout_width="@dimen/status_bar_icon_size" android:layout_height="fill_parent" android:src="@drawable/stat_notify_more" />
            <com.android.systemui.statusbar.phone.IconMerger android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/notificationIcons" android:layout_width="fill_parent" android:layout_height="fill_parent" />
        </LinearLayout>
        <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/system_icon_area" android:layout_width="wrap_content" android:layout_height="fill_parent">
            <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/statusIcons" android:layout_width="wrap_content" android:layout_height="fill_parent" />
            <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/signal_battery_cluster" android:layout_width="wrap_content" android:layout_height="fill_parent" android:paddingStart="1.0dip">
                <include android:id="@id/signal_cluster" android:layout_width="wrap_content" android:layout_height="fill_parent" layout="@layout/signal_cluster_view" />
                <com.android.systemui.BatteryMeterView android:layout_gravity="center_vertical" android:id="@id/battery" android:layout_width="26.0dip" android:layout_height="14.0dip" android:layout_marginStart="3.0dip" />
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
""")

    # signal_cluster_view.xml
    write_t(os.path.join(dec_dir, "res", "layout", "signal_cluster_view.xml"), """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.SignalClusterView android:gravity="center_vertical" android:orientation="horizontal" android:layout_width="wrap_content" android:layout_height="fill_parent"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <FrameLayout android:layout_gravity="center_vertical" android:id="@id/wifi_combo" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginEnd="2.0dip">
        <ImageView android:layout_gravity="center" android:id="@id/wifi_signal" android:layout_width="13.5dip" android:layout_height="13.5dip" android:scaleType="fitCenter" />
    </FrameLayout>
    <View android:id="@id/spacer" android:visibility="gone" android:layout_width="2.0dip" android:layout_height="2.0dip" />
    <FrameLayout android:layout_gravity="center_vertical" android:id="@id/mobile_combo" android:layout_width="wrap_content" android:layout_height="wrap_content">
        <ImageView android:layout_gravity="center" android:id="@id/mobile_signal" android:layout_width="13.5dip" android:layout_height="13.5dip" android:scaleType="fitCenter" />
        <ImageView android:layout_gravity="center_vertical|start" android:id="@id/mobile_type" android:layout_width="wrap_content" android:layout_height="wrap_content" />
    </FrameLayout>
    <ImageView android:layout_gravity="center_vertical" android:id="@id/airplane" android:layout_width="13.5dip" android:layout_height="13.5dip" android:scaleType="fitCenter" />
</com.android.systemui.statusbar.SignalClusterView>
""")

    # status_bar_expanded.xml (OLED #000000, mp_qs_host, mp_footer_host, keeping CM11 carrier_label_container & ribbon_settings_stub gone)
    write_t(os.path.join(dec_dir, "res", "layout", "status_bar_expanded.xml"), """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.phone.NotificationPanelView android:id="@id/notification_panel" android:background="#ff000000" android:paddingTop="0.0dip" android:layout_width="fill_parent" android:layout_height="fill_parent" android:layout_marginStart="0.0dip"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <View android:id="@id/handle" android:background="@android:color/transparent" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="0.0dip" />
    <LinearLayout android:layout_gravity="bottom" android:orientation="vertical" android:id="@id/carrier_label_container" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="0.0dip" android:animateLayoutChanges="false">
        <include android:layout_gravity="bottom" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="0.0dip" layout="@layout/subs_label" />
        <include android:layout_gravity="bottom" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="0.0dip" layout="@layout/carrier_label" />
    </LinearLayout>
    <LinearLayout android:orientation="vertical" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="fill_parent" android:paddingTop="24.0dip" android:animateLayoutChanges="false">
        <include android:layout_width="fill_parent" android:layout_height="@dimen/notification_panel_header_height" layout="@layout/status_bar_expanded_header" />
        <ViewStub android:id="@id/ribbon_settings_stub" android:visibility="gone" android:layout="@layout/ribbon_settings" android:layout_width="0.0dip" android:layout_height="0.0dip" />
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
""")

    # status_bar_expanded_header.xml (with mp_header_status + hidden stock IDs)
    write_t(os.path.join(dec_dir, "res", "layout", "status_bar_expanded_header.xml"), """<?xml version="1.0" encoding="utf-8"?>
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
""")

    # status_bar_notification_row.xml (using mp_notif_card_sel)
    write_t(os.path.join(dec_dir, "res", "layout", "status_bar_notification_row.xml"), """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.ExpandableNotificationRow android:layout_width="fill_parent" android:layout_height="wrap_content"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <View android:layout_gravity="center|top" android:id="@id/top_glow" android:background="@drawable/top_divider_glow" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="2.0dip" android:alpha="0.0" />
    <Button android:gravity="end" android:id="@id/veto" android:background="@null" android:layout_width="48.0dip" android:layout_height="fill_parent" android:paddingStart="8.0dip" android:paddingEnd="8.0dip" android:layout_marginEnd="-80.0dip" />
    <com.android.systemui.statusbar.LatestItemView android:id="@id/content" android:background="@drawable/mp_notif_card_sel" android:focusable="true" android:clickable="true" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginTop="3.0dip" android:layout_marginBottom="3.0dip">
        <com.android.internal.widget.SizeAdaptiveLayout android:id="@id/adaptive" android:layout_width="fill_parent" android:layout_height="wrap_content" />
    </com.android.systemui.statusbar.LatestItemView>
    <View android:layout_gravity="center|bottom" android:id="@id/bottom_glow" android:background="@drawable/bottom_divider_glow" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="2.0dip" android:alpha="0.0" />
    <TextView android:textSize="9.0dip" android:textStyle="bold" android:textColor="#ff00a040" android:layout_gravity="end|bottom" android:id="@id/debug_info" android:padding="2.0dip" android:visibility="invisible" android:layout_width="wrap_content" android:layout_height="wrap_content" android:fontFamily="sans-serif-condensed" />
</com.android.systemui.statusbar.ExpandableNotificationRow>
""")

    # notification_adaptive_wrapper.xml -> transparent background
    adapt_p = os.path.join(dec_dir, "res", "layout", "notification_adaptive_wrapper.xml")
    if os.path.exists(adapt_p):
        write_t(adapt_p, read_t(adapt_p).replace('android:background="@android:color/background_dark"', 'android:background="@null"'))

    # Pulse-free Recents animations (fix_recents)
    anim_dir = os.path.join(dec_dir, "res", "anim")
    write_t(os.path.join(anim_dir, "recents_launch_from_launcher_enter.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="140" android:fromAlpha="0.0" android:toAlpha="1.0" />
</set>
""")
    write_t(os.path.join(anim_dir, "recents_launch_from_launcher_exit.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fillBefore="true" android:fillAfter="true" android:fromAlpha="1.0" android:toAlpha="0.55" android:fillEnabled="true" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>
""")
    write_t(os.path.join(anim_dir, "recents_return_to_launcher_enter.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.65" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>
""")
    write_t(os.path.join(anim_dir, "recents_return_to_launcher_exit.xml"), """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/accelerate_cubic" android:duration="160" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="160" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="1.04" android:fromYScale="1.0" android:toYScale="1.04" />
</set>
""")

    # Recenter signal/wifi PNGs
    recentered = 0
    res_dir = os.path.join(dec_dir, "res")
    for bucket in os.listdir(res_dir):
        if not bucket.startswith("drawable-"):
            continue
        bdir = os.path.join(res_dir, bucket)
        if not os.path.isdir(bdir):
            continue
        for fn in os.listdir(bdir):
            if fn.endswith(".png") and (fn.startswith("stat_sys_signal_") or fn.startswith("stat_sys_wifi_signal_")):
                if recenter_png(os.path.join(bdir, fn), pad_frac=0.06):
                    recentered += 1
    print(f"  [SystemUI] Resources patched OK (recentered {recentered} signal/wifi PNGs)")


def patch_sysui_smali(smali_dir, rec_enter_id, rec_exit_id):
    su = os.path.join(smali_dir, "com", "android", "systemui")

    # 1. BarTransitions$BarBackgroundDrawable: translucent alpha=0x0, init mMode=2
    bb_p = os.path.join(su, "statusbar", "phone", "BarTransitions$BarBackgroundDrawable.smali")
    bb = read_t(bb_p)
    bb = re.sub(r"const/16 (v\d+), 0x88", r"const/4 \1, 0x0", bb, count=1)
    bb = re.sub(r"const/4 (v\d+), -0x1(\s+(?:\.line \d+\s+)?iput \1, p0, Lcom/android/systemui/statusbar/phone/BarTransitions\$BarBackgroundDrawable;->mMode:I)", r"const/4 \1, 0x2\2", bb, count=1)
    write_t(bb_p, bb)

    # 2. NotificationPanelView: remove handle bar draw
    np_p = os.path.join(su, "statusbar", "phone", "NotificationPanelView.smali")
    npv = read_t(np_p)
    npv = re.sub(
        r"\.method public draw\(Landroid/graphics/Canvas;\)V.*?^\.end method",
        """.method public draw(Landroid/graphics/Canvas;)V
    .registers 2
    .param p1, "canvas"    # Landroid/graphics/Canvas;

    invoke-super {p0, p1}, Lcom/android/systemui/statusbar/phone/PanelView;->draw(Landroid/graphics/Canvas;)V

    return-void
.end method""",
        npv, count=1, flags=re.S | re.M,
    )
    write_t(np_p, npv)

    # 3. BatteryMeterView.draw -> PixelBatteryRenderer
    bm_p = os.path.join(su, "BatteryMeterView.smali")
    bm = read_t(bm_p)
    bm, nb = re.subn(
        r"\.method public draw\(Landroid/graphics/Canvas;\)V.*?^\.end method",
        """.method public draw(Landroid/graphics/Canvas;)V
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
.end method""",
        bm, count=1, flags=re.S | re.M,
    )
    assert nb == 1, "BatteryMeterView.draw not found"
    write_t(bm_p, bm)

    # 4. Clock -> Google Sans Medium
    clk_p = os.path.join(su, "statusbar", "policy", "Clock.smali")
    clk = read_t(clk_p)
    clk_marker = "iput-object v0, p0, Lcom/android/systemui/statusbar/policy/Clock;->mIntentReceiver:Landroid/content/BroadcastReceiver;"
    if clk_marker in clk and "PixelFont;->applyMedium" not in clk:
        clk = clk.replace(clk_marker, clk_marker + "\n\n    invoke-static {p0}, Lcom/android/systemui/tassve/PixelFont;->applyMedium(Landroid/widget/TextView;)V", 1)
        write_t(clk_p, clk)

    # 5. StatusBarWindowView touch routing
    sw_p = os.path.join(su, "statusbar", "phone", "StatusBarWindowView.smali")
    sw = read_t(sw_p)
    sw = re.sub(
        r"\.method public onInterceptTouchEvent\(Landroid/view/MotionEvent;\)Z.*?^\.end method",
        """.method public onInterceptTouchEvent(Landroid/view/MotionEvent;)Z
    .registers 3
    .param p1, "ev"    # Landroid/view/MotionEvent;

    invoke-static {p1}, Lcom/android/systemui/tassve/MiniPixelController;->onWindowInterceptTouch(Landroid/view/MotionEvent;)Z

    move-result v0

    if-eqz v0, :cond_super

    const/4 v0, 0x1

    return v0

    :cond_super
    invoke-super {p0, p1}, Landroid/widget/FrameLayout;->onInterceptTouchEvent(Landroid/view/MotionEvent;)Z

    move-result v0

    return v0
.end method""",
        sw, count=1, flags=re.S | re.M,
    )
    sw = re.sub(
        r"\.method public onTouchEvent\(Landroid/view/MotionEvent;\)Z.*?^\.end method",
        """.method public onTouchEvent(Landroid/view/MotionEvent;)Z
    .registers 4
    .param p1, "ev"    # Landroid/view/MotionEvent;

    invoke-static {p1}, Lcom/android/systemui/tassve/MiniPixelController;->onWindowTouch(Landroid/view/MotionEvent;)Z

    move-result v0

    if-eqz v0, :cond_super

    const/4 v0, 0x1

    return v0

    :cond_super
    invoke-super {p0, p1}, Landroid/widget/FrameLayout;->onTouchEvent(Landroid/view/MotionEvent;)Z

    move-result v0

    return v0
.end method""",
        sw, count=1, flags=re.S | re.M,
    )
    write_t(sw_p, sw)

    # 6. BaseStatusBar: styleNotificationRow + disable applyLegacyRowBackground
    bs_p = os.path.join(su, "statusbar", "BaseStatusBar.smali")
    bs = read_t(bs_p)
    bs = re.sub(
        r"\.method protected applyLegacyRowBackground\(Landroid/service/notification/StatusBarNotification;Landroid/view/View;\)V.*?^\.end method",
        """.method protected applyLegacyRowBackground(Landroid/service/notification/StatusBarNotification;Landroid/view/View;)V
    .registers 3
    .param p1, "sbn"    # Landroid/service/notification/StatusBarNotification;
    .param p2, "content"    # Landroid/view/View;

    return-void
.end method""",
        bs, count=1, flags=re.S | re.M,
    )
    m_sbc = re.search(r"invoke-virtual \{v\d+, (v\d+)\}, Lcom/android/systemui/statusbar/NotificationData\$Entry;->setBigContentView\(Landroid/view/View;\)V", bs)
    if m_sbc:
        # Find row register passed to row assignment nearby
        ctx_before = bs[max(0, m_sbc.start() - 1200):m_sbc.start()]
        m_row = re.search(r"iput-object (v\d+), v\d+, Lcom/android/systemui/statusbar/NotificationData\$Entry;->row:", ctx_before)
        if m_row:
            rr = m_row.group(1)
            bs = bs[:m_sbc.end()] + f"\n\n    invoke-static/range {{{rr} .. {rr}}}, Lcom/android/systemui/tassve/MiniPixelController;->styleNotificationRow(Landroid/view/View;)V" + bs[m_sbc.end():]
    write_t(bs_p, bs)

    # 7. PhoneStatusBar.smali hooks
    psb_dir = os.path.join(su, "statusbar", "phone")
    psb_p = os.path.join(psb_dir, "PhoneStatusBar.smali")
    psb = read_t(psb_p)
    for fld in ("mNotificationPanel", "mClearButton", "mStatusBarWindow", "mScrollView"):
        psb = re.sub(rf"\.field {fld}:", f".field public {fld}:", psb)
    for meth in ("makeExpandedVisible()V", "makeExpandedInvisible()V"):
        psb = psb.replace(f".method {meth}", f".method public {meth}")

    # attach() in makeStatusBarView()
    m_att = re.search(r"(invoke-direct \{p0\}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->resetUserSetupObserver\(\)V\s+)", psb)
    if m_att:
        psb = psb[:m_att.end()] + "invoke-static {p0}, Lcom/android/systemui/tassve/MiniPixelController;->attach(Lcom/android/systemui/statusbar/phone/PhoneStatusBar;)V\n\n    " + psb[m_att.end():]
    else:
        # Fallback: end of makeStatusBarView right before `return-object`
        m_msb = re.search(r"\.method protected makeStatusBarView\(\)Lcom/android/systemui/statusbar/phone/PhoneStatusBarView;[\s\S]*?\.end method", psb)
        if m_msb:
            mb = m_msb.group(0)
            mb_new = re.sub(r"(\n[ \t]+return-object v\d+)", r"\n    invoke-static {p0}, Lcom/android/systemui/tassve/MiniPixelController;->attach(Lcom/android/systemui/statusbar/phone/PhoneStatusBar;)V\1", mb, count=1)
            psb = psb[:m_msb.start()] + mb_new + psb[m_msb.end():]

    # Route expand/collapse/flipToSettings/switchToSettings to MiniPixelController
    psb = re.sub(r"\.method public animateExpandNotificationsPanel\(\)V.*?^\.end method", """.method public animateExpandNotificationsPanel()V
    .registers 2

    invoke-virtual {p0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->panelsEnabled()Z

    move-result v0

    if-eqz v0, :cond_ret

    const/4 v0, 0x1

    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->expandToStage(I)V

    :cond_ret
    return-void
.end method""", psb, count=1, flags=re.S | re.M)
    psb = re.sub(r"\.method public animateExpandSettingsPanel\(\)V.*?^\.end method", """.method public animateExpandSettingsPanel()V
    .registers 2

    invoke-virtual {p0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->panelsEnabled()Z

    move-result v0

    if-eqz v0, :cond_ret

    const/4 v0, 0x2

    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->expandToStage(I)V

    :cond_ret
    return-void
.end method""", psb, count=1, flags=re.S | re.M)
    psb = re.sub(r"\.method public animateCollapsePanels\(\)V.*?^\.end method", """.method public animateCollapsePanels()V
    .registers 2

    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->collapse()V

    return-void
.end method""", psb, count=1, flags=re.S | re.M)
    # Also hook animateCollapsePanels(I)V right before return-void
    m_acpi = re.search(r"(\.method public animateCollapsePanels\(I\)V[\s\S]*?)(\n[ \t]*return-void\s*\n\.end method)", psb)
    if m_acpi and "MiniPixelController;->collapse()" not in m_acpi.group(1):
        psb = psb[:m_acpi.start()] + m_acpi.group(1) + "\n    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->collapse()V\n" + m_acpi.group(2) + psb[m_acpi.end():]
    psb = re.sub(r"\.method public flipToSettings\(\)V.*?^\.end method", """.method public flipToSettings()V
    .registers 2

    const/4 v0, 0x1

    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setExpanded(Z)V

    return-void
.end method""", psb, count=1, flags=re.S | re.M)
    psb = re.sub(r"\.method public switchToSettings\(\)V.*?^\.end method", """.method public switchToSettings()V
    .registers 2

    const/4 v0, 0x1

    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setExpanded(Z)V

    return-void
.end method""", psb, count=1, flags=re.S | re.M)

    # setAreThereNotifications -> setHasClearable
    psb = re.sub(
        r"(iget-object (v\d+), p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mClearButton:Landroid/view/View;\s+invoke-virtual \{\2, (v\d+)\}, Landroid/view/View;->setEnabled\(Z\)V)",
        r"\1\n\n    invoke-static {\3}, Lcom/android/systemui/tassve/MiniPixelController;->setHasClearable(Z)V",
        psb, count=1,
    )
    # makeExpandedInvisible -> forceClosed
    psb = re.sub(
        r"(iget-object v\d+, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mStatusBarView:Lcom/android/systemui/statusbar/phone/PhoneStatusBarView;\s+invoke-virtual \{v\d+, v\d+\}, Lcom/android/systemui/statusbar/phone/PhoneStatusBarView;->collapseAllPanels\(Z\)V)",
        r"\1\n\n    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->forceClosed()V",
        psb, count=1,
    )
    # Remove mInteractingWindows & 1 -> MODE_OPAQUE flash
    psb = re.sub(
        r"(iget v1, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mInteractingWindows:I\s+and-int/lit8 v1, v1, 0x1\s+if-eqz v1, :cond_[0-9a-z_]+\s+(?:\.line \d+\s+)?)const/4 v0, 0x0",
        r"\1nop",
        psb, count=1,
    )
    # Guard makeExpandedInvisibleSoon
    psb = re.sub(
        r"(\.method makeExpandedInvisibleSoon\(\)V\s+\.registers \d+\s+\.prologue)",
        r"\1\n    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->isShadeActive()Z\n\n    move-result v0\n\n    if-eqz v0, :cond_shade_idle\n\n    return-void\n\n    :cond_shade_idle",
        psb, count=1,
    )
    # CallChromeBridge hooks (addIcon, updateIcon, start)
    psb = psb.replace(
        "invoke-virtual {v0, p4}, Lcom/android/systemui/statusbar/StatusBarIconView;->set(Lcom/android/internal/statusbar/StatusBarIcon;)Z",
        "invoke-virtual {v0, p4}, Lcom/android/systemui/statusbar/StatusBarIconView;->set(Lcom/android/internal/statusbar/StatusBarIcon;)Z\n\n    invoke-static {p1, v0}, Lcom/android/systemui/tassve/CallChromeBridge;->applySlotVisibility(Ljava/lang/String;Landroid/view/View;)V",
        1,
    )
    psb = psb.replace(
        "invoke-virtual {v0, p5}, Lcom/android/systemui/statusbar/StatusBarIconView;->set(Lcom/android/internal/statusbar/StatusBarIcon;)Z",
        "invoke-virtual {v0, p5}, Lcom/android/systemui/statusbar/StatusBarIconView;->set(Lcom/android/internal/statusbar/StatusBarIcon;)Z\n\n    invoke-static {p1, v0}, Lcom/android/systemui/tassve/CallChromeBridge;->applySlotVisibility(Ljava/lang/String;Landroid/view/View;)V",
        1,
    )
    m_st = re.search(r"(\.method public start\(\)V[\s\S]*?)(\n\.end method)", psb)
    if m_st and "CallChromeBridge;->initBtBridge" not in m_st.group(1):
        bt_call = "    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mContext:Landroid/content/Context;\n    invoke-static {v0}, Lcom/android/systemui/tassve/CallChromeBridge;->initBtBridge(Landroid/content/Context;)V\n"
        body = re.sub(r"^([ \t]*return-void\s*)$", bt_call + r"\1", m_st.group(1), count=1, flags=re.M)
        psb = psb[:m_st.start()] + body + m_st.group(2) + psb[m_st.end():]
    write_t(psb_p, psb)

    # Guard CM11's PhoneStatusBar$* collapse runnable & touch listener (detected dynamically!)
    for fn in sorted(os.listdir(psb_dir)):
        if not (fn.startswith("PhoneStatusBar$") and fn.endswith(".smali")):
            continue
        fp = os.path.join(psb_dir, fn)
        t = read_t(fp)
        changed = False
        if "makeExpandedInvisible()V" in t and ".method public run()V" in t and "isShadeActive" not in t:
            t = re.sub(
                r"(\.method public run\(\)V\s+\.registers \d+\s+(?:\.prologue)?)",
                r"\1\n    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->isShadeActive()Z\n\n    move-result v0\n\n    if-eqz v0, :cond_shade_idle\n\n    return-void\n\n    :cond_shade_idle",
                t, count=1,
            )
            changed = True
            print(f"  [SystemUI] Guarded {fn} collapse runnable")
        if "mExpandedVisible" in t and "animateCollapsePanels()V" in t and "isShadeActive" not in t:
            t = re.sub(
                r"(iget-boolean v0, v0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mExpandedVisible:Z\s+if-eqz v0, (:cond_[0-9a-z_]+)\s+)",
                r"\1invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->isShadeActive()Z\n\n    move-result v0\n\n    if-nez v0, \2\n\n    ",
                t, count=1,
            )
            changed = True
            print(f"  [SystemUI] Guarded {fn} touch collapse listener")
        if changed:
            write_t(fp, t)

    # 8. RecentsActivity.smali & Recents.smali -> PixelRecentsView delegation (using dynamic CM11 anim IDs!)
    rec_act_p = os.path.join(su, "recent", "RecentsActivity.smali")
    write_t(rec_act_p, """.class public Lcom/android/systemui/recent/RecentsActivity;
.super Landroid/app/Activity;
.source "RecentsActivity.java"

.method public constructor <init>()V
    .registers 1
    invoke-direct {p0}, Landroid/app/Activity;-><init>()V
    return-void
.end method

.method public static forceOpaqueBackground(Landroid/content/Context;)Z
    .registers 2
    .param p0, "context"    # Landroid/content/Context;
    const/4 v0, 0x0
    return v0
.end method

.method public dismissAndGoBack()V
    .registers 1
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->dismissAndGoBackStatic(Landroid/app/Activity;)V
    return-void
.end method

.method public dismissAndGoHome()V
    .registers 1
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->dismissAndGoHomeStatic(Landroid/app/Activity;)V
    return-void
.end method

.method isActivityShowing()Z
    .registers 2
    const/4 v0, 0x1
    return v0
.end method

.method public onBackPressed()V
    .registers 1
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->onActivityBackPressed(Landroid/app/Activity;)V
    return-void
.end method

.method protected onCreate(Landroid/os/Bundle;)V
    .registers 2
    .param p1, "savedInstanceState"    # Landroid/os/Bundle;
    invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->attachToActivity(Landroid/app/Activity;)V
    return-void
.end method

.method protected onDestroy()V
    .registers 1
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->onActivityDestroy(Landroid/app/Activity;)V
    invoke-super {p0}, Landroid/app/Activity;->onDestroy()V
    return-void
.end method

.method protected onNewIntent(Landroid/content/Intent;)V
    .registers 2
    .param p1, "intent"    # Landroid/content/Intent;
    invoke-super {p0, p1}, Landroid/app/Activity;->onNewIntent(Landroid/content/Intent;)V
    invoke-static {p0, p1}, Lcom/android/systemui/tassve/PixelRecentsView;->onActivityNewIntent(Landroid/app/Activity;Landroid/content/Intent;)V
    return-void
.end method

.method public onPause()V
    .registers 1
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->onActivityPause(Landroid/app/Activity;)V
    invoke-super {p0}, Landroid/app/Activity;->onPause()V
    return-void
.end method

.method public onResume()V
    .registers 1
    invoke-super {p0}, Landroid/app/Activity;->onResume()V
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->onActivityResume(Landroid/app/Activity;)V
    return-void
.end method

.method public onStart()V
    .registers 1
    invoke-super {p0}, Landroid/app/Activity;->onStart()V
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->onActivityStart(Landroid/app/Activity;)V
    return-void
.end method

.method public onStop()V
    .registers 1
    invoke-static {p0}, Lcom/android/systemui/tassve/PixelRecentsView;->onActivityStop(Landroid/app/Activity;)V
    invoke-super {p0}, Landroid/app/Activity;->onStop()V
    return-void
.end method
""")

    rec_p = os.path.join(su, "recent", "Recents.smali")
    rec = read_t(rec_p)
    rec = re.sub(r"\.method public preloadRecentTasksList\(\)V.*?^\.end method", ".method public preloadRecentTasksList()V\n    .registers 1\n    return-void\n.end method", rec, count=1, flags=re.S | re.M)
    rec = re.sub(r"\.method public cancelPreloadingRecentTasksList\(\)V.*?^\.end method", ".method public cancelPreloadingRecentTasksList()V\n    .registers 1\n    return-void\n.end method", rec, count=1, flags=re.S | re.M)
    new_toggle = f""".method public toggleRecents(Landroid/view/Display;ILandroid/view/View;I)V
    .registers 10
    .param p1, "display"    # Landroid/view/Display;
    .param p2, "layoutDirection"    # I
    .param p3, "statusBarView"    # Landroid/view/View;
    .param p4, "lastApp"    # I

    invoke-static {{}}, Lcom/android/systemui/tassve/PixelRecentsView;->toggleIfShowing()Z

    move-result v0

    if-eqz v0, :cond_launch

    return-void

    :cond_launch
    :try_start_0
    new-instance v0, Landroid/content/Intent;

    const-string v1, "com.android.systemui.recent.action.TOGGLE_RECENTS"

    invoke-direct {{v0, v1}}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    const-string v1, "com.android.systemui"

    const-string v2, "com.android.systemui.recent.RecentsActivity"

    invoke-virtual {{v0, v1, v2}}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    const/high16 v1, 0x10800000

    invoke-virtual {{v0, v1}}, Landroid/content/Intent;->setFlags(I)Landroid/content/Intent;

    iget-object v1, p0, Lcom/android/systemui/recent/Recents;->mContext:Landroid/content/Context;

    const v2, {hex(rec_enter_id)}

    const v3, {hex(rec_exit_id)}

    invoke-static {{v1, v2, v3}}, Landroid/app/ActivityOptions;->makeCustomAnimation(Landroid/content/Context;II)Landroid/app/ActivityOptions;

    move-result-object v1

    iget-object v2, p0, Lcom/android/systemui/recent/Recents;->mContext:Landroid/content/Context;

    invoke-virtual {{v1}}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object v1

    new-instance v3, Landroid/os/UserHandle;

    const/4 v4, -0x2

    invoke-direct {{v3, v4}}, Landroid/os/UserHandle;-><init>(I)V

    invoke-virtual {{v2, v0, v1, v3}}, Landroid/content/Context;->startActivityAsUser(Landroid/content/Intent;Landroid/os/Bundle;Landroid/os/UserHandle;)V
    :try_end_34
    .catch Landroid/content/ActivityNotFoundException; {{:try_start_0 .. :try_end_34}} :catch_35

    :goto_34
    return-void

    :catch_35
    move-exception v0

    const-string v1, "Recents"

    const-string v2, "Failed to launch RecentAppsIntent"

    invoke-static {{v1, v2, v0}}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    goto :goto_34
.end method"""
    rec, nr = re.subn(r"\.method public toggleRecents\(Landroid/view/Display;ILandroid/view/View;I\)V.*?^\.end method", new_toggle, rec, count=1, flags=re.S | re.M)
    assert nr == 1, "Recents.toggleRecents not found"
    write_t(rec_p, rec)
    print(f"  [SystemUI] Smali hooks applied OK (recents anims {hex(rec_enter_id)}/{hex(rec_exit_id)})")


def get_anim_id(apk_path, name):
    out = subprocess.check_output([AAPT, "dump", "resources", apk_path], text=True, errors="replace")
    m = re.search(rf"spec resource (0x[0-9a-fA-F]+) [^:]+:anim/{re.escape(name)}[:\s]", out)
    assert m, f"Missing anim/{name} in {apk_path}"
    return int(m.group(1), 16)


def main():
    if len(sys.argv) != 5:
        print("Usage: rebase_systemui.py <cm11_SystemUI.apk> <cm11_fw_res.apk> <out_SystemUI.apk> <work_dir>")
        sys.exit(2)
    src_apk, fw_res_apk, out_apk, work_dir = sys.argv[1:5]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_apk), exist_ok=True)

    fw_dir = os.path.join(work_dir, "fw_apktool")
    os.makedirs(fw_dir, exist_ok=True)
    if not os.path.exists(os.path.join(fw_dir, "1.apk")):
        subprocess.check_call(["java", "-jar", APKTOOL, "if", fw_res_apk, "-p", fw_dir], stdout=subprocess.DEVNULL)

    assets_dir = os.path.join(work_dir, "assets_sysui")
    assets_kg = os.path.join(work_dir, "assets_kg")
    os.makedirs(assets_dir, exist_ok=True)
    os.makedirs(assets_kg, exist_ok=True)
    subprocess.check_call([sys.executable, os.path.join(REPO_ROOT, "patches", "m4_2", "gen_pixel_systemui_assets.py"), assets_dir, assets_kg])
    svg_dir = os.path.join(ARTIFACTS, "m4_assets", "icons_ms_rounded")
    subprocess.check_call([sys.executable, os.path.join(REPO_ROOT, "patches", "m4_7a", "gen_m4_7a_assets.py"), svg_dir, assets_dir])

    dec_dir = os.path.join(work_dir, "dec_sysui")
    if os.path.exists(dec_dir):
        shutil.rmtree(dec_dir)
    subprocess.check_call(["java", "-jar", APKTOOL, "d", "-f", "-s", "-p", fw_dir, "-o", dec_dir, src_apk], stdout=subprocess.DEVNULL)

    patch_sysui_res(dec_dir, assets_dir)

    res_apk = os.path.join(work_dir, "sysui_res.apk")
    if os.path.exists(res_apk):
        os.remove(res_apk)
    subprocess.check_call(["java", "-jar", APKTOOL, "b", "-p", fw_dir, "-o", res_apk, dec_dir], stdout=subprocess.DEVNULL)

    rec_enter_id = get_anim_id(res_apk, "recents_launch_from_launcher_enter")
    rec_exit_id = get_anim_id(res_apk, "recents_launch_from_launcher_exit")

    smali_dir = os.path.join(work_dir, "smali_sysui")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", smali_dir, src_apk])

    tv_smali = compile_sysui_helpers(work_dir)
    dst_tv = os.path.join(smali_dir, "com", "android", "systemui", "tassve")
    os.makedirs(dst_tv, exist_ok=True)
    shutil.copytree(tv_smali, dst_tv, dirs_exist_ok=True)

    patch_sysui_smali(smali_dir, rec_enter_id, rec_exit_id)

    new_dex = os.path.join(work_dir, "sysui_classes.dex")
    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", SMALI, "a", "-a", "19", "-o", new_dex, smali_dir])
    mth = struct.unpack_from("<I", open(new_dex, "rb").read(), 88)[0]
    assert mth <= 65535, f"SystemUI.apk exceeded 65535 methods: {mth}"

    # Repack preserving CM11 AndroidManifest.xml + META-INF/* + 4B aligned resources.arsc
    res_map = {}
    with zipfile.ZipFile(res_apk, "r") as zr:
        for name in zr.namelist():
            if name == "resources.arsc" or name.startswith("res/"):
                res_map[name] = zr.read(name)

    mid_apk = os.path.join(work_dir, "sysui_mid.apk")
    with zipfile.ZipFile(src_apk, "r") as zo, zipfile.ZipFile(mid_apk, "w") as zout:
        for name in sorted(zo.namelist()):
            if name == "AndroidManifest.xml" or name.startswith("META-INF/"):
                zi = zipfile.ZipInfo(name, date_time=(2027, 1, 2, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                zout.writestr(zi, zo.read(name))
        zi = zipfile.ZipInfo("classes.dex", date_time=(2027, 1, 2, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, open(new_dex, "rb").read())
        zi = zipfile.ZipInfo("resources.arsc", date_time=(2027, 1, 2, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_STORED
        pad = (4 - ((zout.fp.tell() + 30 + len(b"resources.arsc")) % 4)) % 4
        if pad:
            zi.extra = b"\x00" * pad
        zout.writestr(zi, res_map["resources.arsc"])
        for name in sorted(res_map.keys()):
            if name == "resources.arsc":
                continue
            zi = zipfile.ZipInfo(name, date_time=(2027, 1, 2, 0, 0, 0))
            if name.endswith(".png"):
                zi.compress_type = zipfile.ZIP_STORED
                pad = (4 - ((zout.fp.tell() + 30 + len(name.encode("utf-8"))) % 4)) % 4
                if pad:
                    zi.extra = b"\x00" * pad
            else:
                zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, res_map[name])

    subprocess.check_call([sys.executable, OPT_APK_PY, mid_apk, out_apk, "--prune-high-dpi"])
    print(f"SYSTEMUI_REBASE_OK methods={mth}/65535 size={os.path.getsize(out_apk)}")


if __name__ == "__main__":
    main()
