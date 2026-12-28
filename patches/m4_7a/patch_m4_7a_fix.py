#!/usr/bin/env python3
"""
Milestone 4.7A-Fix Patcher:
  1. SystemUI smali + XML:
     - PhoneStatusBar: expose mStatusBarWindow/mScrollView/makeExpandedVisible/makeExpandedInvisible;
       route expand/collapse completely to PixelShadeView (bypassing KitKat PanelView!)
     - StatusBarWindowView: route touch events straight to PixelShadeView!
     - RecentsHorizontalScrollView: fix scrollPositionOfMostRecent() -> dead-center latest card!
     - RecentsPanelView: animateCardLaunch() when tapping a card!
     - status_bar_recent_panel.xml: move 58dp padding onto recents_linear_layout
  2. services.jar AppTransition.smali:
     - createScaleUpAnimationLocked() -> PixelTransitions.tuneScaleUp (350ms M3 Emphasized)
     - loadAnimation() transit switch -> PixelTransitions.getForTransit (AOSP 15 Shared X-Axis & M3!)
"""
import os
import re
import sys

DEC_SYSUI = sys.argv[1]
SMALI_SYSUI = sys.argv[2]
SMALI_SERVICES = sys.argv[3]


def read(p):
    return open(p, "r", encoding="utf-8").read()


def write(p, t):
    open(p, "w", encoding="utf-8", newline="\n").write(t)


def patch_sysui():
    # 1. PhoneStatusBar.smali
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "statusbar", "phone", "PhoneStatusBar.smali")
    t = read(p)

    t = t.replace(".field mStatusBarWindow:", ".field public mStatusBarWindow:")
    t = t.replace(".field mScrollView:", ".field public mScrollView:")
    t = t.replace(".method makeExpandedVisible()V", ".method public makeExpandedVisible()V")
    t = t.replace(".method makeExpandedInvisible()V", ".method public makeExpandedInvisible()V")

    # Replace animateExpandNotificationsPanel() -> PixelShadeView.expandToStage(1)
    m = re.search(r'\.method public animateExpandNotificationsPanel\(\)V.*?\.end method', t, flags=re.S)
    assert m, "animateExpandNotificationsPanel not found"
    t = t[:m.start()] + """.method public animateExpandNotificationsPanel()V
    .registers 2

    invoke-virtual {p0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->panelsEnabled()Z

    move-result v0

    if-eqz v0, :cond_ret

    const/4 v0, 0x1

    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->expandToStage(I)V

    :cond_ret
    return-void
.end method""" + t[m.end():]

    # Replace animateExpandSettingsPanel() -> PixelShadeView.expandToStage(2)
    m = re.search(r'\.method public animateExpandSettingsPanel\(\)V.*?\.end method', t, flags=re.S)
    assert m, "animateExpandSettingsPanel not found"
    t = t[:m.start()] + """.method public animateExpandSettingsPanel()V
    .registers 2

    invoke-virtual {p0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->panelsEnabled()Z

    move-result v0

    if-eqz v0, :cond_ret

    const/4 v0, 0x2

    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->expandToStage(I)V

    :cond_ret
    return-void
.end method""" + t[m.end():]

    # Replace animateCollapsePanels() -> PixelShadeView.collapse()
    m = re.search(r'\.method public animateCollapsePanels\(\)V.*?\.end method', t, flags=re.S)
    assert m, "animateCollapsePanels() not found"
    t = t[:m.start()] + """.method public animateCollapsePanels()V
    .registers 2

    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->collapse()V

    return-void
.end method""" + t[m.end():]

    # Replace animateCollapsePanels(I)V -> collapse PixelShadeView + releaseFocus
    m = re.search(r'\.method public animateCollapsePanels\(I\)V.*?\.end method', t, flags=re.S)
    assert m, "animateCollapsePanels(I) not found"
    t = t[:m.start()] + """.method public animateCollapsePanels(I)V
    .registers 5
    .param p1, "flags"    # I

    invoke-direct {p0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->releaseFocus()V

    and-int/lit8 v0, p1, 0x2

    if-nez v0, :cond_skip1

    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mHandler:Lcom/android/systemui/statusbar/BaseStatusBar$H;

    const/16 v1, 0x3fd

    invoke-virtual {v0, v1}, Lcom/android/systemui/statusbar/BaseStatusBar$H;->removeMessages(I)V

    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mHandler:Lcom/android/systemui/statusbar/BaseStatusBar$H;

    invoke-virtual {v0, v1}, Lcom/android/systemui/statusbar/BaseStatusBar$H;->sendEmptyMessage(I)Z

    :cond_skip1
    and-int/lit8 v0, p1, 0x1

    if-nez v0, :cond_skip2

    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mHandler:Lcom/android/systemui/statusbar/BaseStatusBar$H;

    const/16 v1, 0x401

    invoke-virtual {v0, v1}, Lcom/android/systemui/statusbar/BaseStatusBar$H;->removeMessages(I)V

    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mHandler:Lcom/android/systemui/statusbar/BaseStatusBar$H;

    invoke-virtual {v0, v1}, Lcom/android/systemui/statusbar/BaseStatusBar$H;->sendEmptyMessage(I)Z

    :cond_skip2
    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mStatusBarWindow:Lcom/android/systemui/statusbar/phone/StatusBarWindowView;

    invoke-virtual {v0}, Lcom/android/systemui/statusbar/phone/StatusBarWindowView;->cancelExpandHelper()V

    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->collapse()V

    return-void
.end method""" + t[m.end():]

    # Swap makeExpandedInvisible resetCollapsed -> forceClosed (no loop during exit anim!)
    t = t.replace(
        "invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->resetCollapsed()V",
        "invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->forceClosed()V",
    )
    # Keep legacy mNotificationPanel hidden inside makeExpandedInvisible() too
    t = t.replace(
        "invoke-virtual {v0, v3}, Landroid/widget/ScrollView;->setVisibility(I)V",
        "invoke-virtual {v0, v3}, Landroid/widget/ScrollView;->setVisibility(I)V",
    )
    write(p, t)
    print("PhoneStatusBar.smali -> PixelShadeView routing OK")

    # 2. StatusBarWindowView.smali: route touch straight to PixelShadeView (bypass ExpandHelper/PanelView!)
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "statusbar", "phone", "StatusBarWindowView.smali")
    t = read(p)
    m1 = re.search(r'\.method public onInterceptTouchEvent\(Landroid/view/MotionEvent;\)Z.*?\.end method', t, flags=re.S)
    assert m1, "onInterceptTouchEvent not found"
    t = t[:m1.start()] + """.method public onInterceptTouchEvent(Landroid/view/MotionEvent;)Z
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
.end method""" + t[m1.end():]

    m2 = re.search(r'\.method public onTouchEvent\(Landroid/view/MotionEvent;\)Z.*?\.end method', t, flags=re.S)
    assert m2, "onTouchEvent not found"
    t = t[:m2.start()] + """.method public onTouchEvent(Landroid/view/MotionEvent;)Z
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
.end method""" + t[m2.end():]
    write(p, t)
    print("StatusBarWindowView.smali -> PixelShadeView touch routing OK")

    # 3. RecentsHorizontalScrollView.smali: fix scrollPositionOfMostRecent() -> exact center!
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "RecentsHorizontalScrollView.smali")
    t = read(p)
    m = re.search(r'\.method private scrollPositionOfMostRecent\(\)I.*?\.end method', t, flags=re.S)
    assert m, "scrollPositionOfMostRecent not found"
    t = t[:m.start()] + """.method private scrollPositionOfMostRecent()I
    .registers 2

    iget-object v0, p0, Lcom/android/systemui/recent/RecentsHorizontalScrollView;->mLinearLayout:Landroid/widget/LinearLayout;

    invoke-static {p0, v0}, Lcom/android/systemui/tassve/MiniPixelRecentsHelper;->getMostRecentScrollX(Landroid/view/View;Landroid/view/ViewGroup;)I

    move-result v0

    return v0
.end method""" + t[m.end():]
    write(p, t)
    print("RecentsHorizontalScrollView.scrollPositionOfMostRecent() fixed OK")

    # 4. RecentsPanelView.smali: animate card launch smoothly on click
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "RecentsPanelView.smali")
    t = read(p)
    marker = ".method public handleOnClick(Landroid/view/View;)V\n    .registers 15\n    .param p1, \"view\"    # Landroid/view/View;"
    call = "    invoke-static {p1}, Lcom/android/systemui/tassve/MiniPixelRecentsHelper;->animateCardLaunch(Landroid/view/View;)V"
    if call not in t:
        assert marker in t, "handleOnClick marker not found"
        t = t.replace(marker, marker + "\n\n" + call, 1)
        write(p, t)
    print("RecentsPanelView.handleOnClick -> animateCardLaunch OK")

    # 5. status_bar_recent_panel.xml: move 58dp padding onto recents_linear_layout so card centers EXACTLY!
    rec_panel_xml = """<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.recent.RecentsPanelView android:id="@id/recents_root" android:layout_width="fill_parent" android:layout_height="fill_parent" android:foreground="@null" systemui:recentItemLayout="@layout/status_bar_recent_item"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <FrameLayout android:id="@id/recents_bg_protect" android:background="#eb0c0b10" android:layout_width="fill_parent" android:layout_height="fill_parent">
        <com.android.systemui.recent.RecentsHorizontalScrollView android:layout_gravity="center" android:id="@id/recents_container" android:scrollbars="none" android:fadingEdge="none" android:clipChildren="false" android:clipToPadding="false" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginBottom="20.0dip">
            <LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/recents_linear_layout" android:paddingLeft="58.0dip" android:paddingRight="58.0dip" android:clipChildren="false" android:clipToPadding="false" android:layout_width="wrap_content" android:layout_height="wrap_content" />
        </com.android.systemui.recent.RecentsHorizontalScrollView>
    </FrameLayout>
    <include android:id="@id/recents_no_apps" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="fill_parent" layout="@layout/status_bar_no_recent_apps" />
</com.android.systemui.recent.RecentsPanelView>
"""
    write(os.path.join(DEC_SYSUI, "res", "layout", "status_bar_recent_panel.xml"), rec_panel_xml)
    print("status_bar_recent_panel.xml centered padding OK")


def patch_services_app_transition():
    p = os.path.join(SMALI_SERVICES, "com", "android", "server", "wm", "AppTransition.smali")
    t = read(p)

    # 1. Hook createScaleUpAnimationLocked -> PixelTransitions.tuneScaleUp(v11, p2) right before initialize
    m1 = """    move/from16 v0, p3

    move/from16 v1, p4

    move/from16 v2, p3

    move/from16 v3, p4

    invoke-virtual {v11, v0, v1, v2, v3}, Landroid/view/animation/Animation;->initialize(IIII)V"""
    call1 = "    move/from16 v0, p2\n\n    invoke-static {v11, v0}, Lcom/android/server/wm/PixelTransitions;->tuneScaleUp(Landroid/view/animation/Animation;Z)V"
    if "PixelTransitions;->tuneScaleUp" not in t:
        assert m1 in t, "createScaleUpAnimationLocked initialize marker not found"
        t = t.replace(m1, call1 + "\n\n" + m1, 1)

    # 2. Hook loadAnimation(lp, transit, enter, appWidth, appHeight) transit switch -> PixelTransitions.getForTransit!
    m2 = """    .line 567
    :goto_3e
    if-eqz v7, :cond_91"""
    call2 = """    .line 567
    :goto_3e
    invoke-static {p2, p3}, Lcom/android/server/wm/PixelTransitions;->getForTransit(IZ)Landroid/view/animation/Animation;

    move-result-object v6

    if-eqz v6, :cond_tassve_xml

    goto :goto_12

    :cond_tassve_xml
    if-eqz v7, :cond_91"""
    if "PixelTransitions;->getForTransit" not in t:
        assert m2 in t, "loadAnimation transit marker not found"
        t = t.replace(m2, call2, 1)

    write(p, t)
    print("services.jar AppTransition.smali -> PixelTransitions M3/AOSP15 OK")


def main():
    patch_sysui()
    patch_services_app_transition()
    print("PATCH_M4_7A_FIX_OK")


if __name__ == "__main__":
    main()
