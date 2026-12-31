#!/usr/bin/env python3
"""
fix_recents smali & animation patcher.

Patches:
  1. SystemUI.apk:
     - RecentsActivity.smali: delegate lifecycle & back/dismiss cleanly to PixelRecentsView
     - Recents.smali: check PixelRecentsView.toggleIfShowing() before launching; disable legacy preloaders
     - res/anim/recents_*.xml: eliminate double-scale pulse on open/close
  2. services.jar:
     - TaskRecord.smali: on null live screenshot, call requestThumbnail() and fall back to cached lastThumbnail
     - ActivityManagerService.smali: validate reported thumbnail with PixelScreenshotHelper.isValidThumbnail()
       and notify SystemUI via PixelScreenshotHelper.notifyThumbnailUpdated()
     - WindowManagerService.smali: verify PixelScreenshotHelper.screenshot(IIII) hook is present
"""
import os
import re
import sys

DEC_SYSUI = sys.argv[1]
SMALI_SYSUI = sys.argv[2]
SMALI_SERVICES = sys.argv[3]


def read(p):
    with open(p, "r", encoding="utf-8") as f:
        return f.read()


def write(p, t):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(t)


def patch_recents_activity():
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "RecentsActivity.smali")
    src = """.class public Lcom/android/systemui/recent/RecentsActivity;
.super Landroid/app/Activity;
.source "RecentsActivity.java"


# direct methods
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


# virtual methods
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
"""
    write(p, src)
    print("RecentsActivity.smali -> PixelRecentsView delegation OK")


def patch_recents_component():
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "Recents.smali")
    t = read(p)

    # 1. Disable legacy preloadRecentTasksList() / cancelPreloadingRecentTasksList()
    for sig in (
        r'\.method public preloadRecentTasksList\(\)V.*?\.end method',
        r'\.method public cancelPreloadingRecentTasksList\(\)V.*?\.end method',
    ):
        m = re.search(sig, t, flags=re.S)
        assert m, f"Method not found for {sig}"
        name = "preloadRecentTasksList" if "preloadRecentTasksList" in sig else "cancelPreloadingRecentTasksList"
        t = t[:m.start()] + f""".method public {name}()V
    .registers 1

    return-void
.end method""" + t[m.end():]

    # 2. Short-circuit toggleRecents() if PixelRecentsView is already showing, and remove RecentTasksLoader call
    old_start = """.method public toggleRecents(Landroid/view/Display;ILandroid/view/View;)V
    .registers 42
    .param p1, "display"    # Landroid/view/Display;
    .param p2, "layoutDirection"    # I
    .param p3, "statusBarView"    # Landroid/view/View;"""
    assert old_start in t, "toggleRecents signature not found in Recents.smali"
    m = re.search(r'\.method public toggleRecents\(Landroid/view/Display;ILandroid/view/View;\)V.*?\.end method', t, flags=re.S)
    assert m, "toggleRecents body not found"

    new_toggle = """.method public toggleRecents(Landroid/view/Display;ILandroid/view/View;)V
    .registers 9
    .param p1, "display"    # Landroid/view/Display;
    .param p2, "layoutDirection"    # I
    .param p3, "statusBarView"    # Landroid/view/View;

    invoke-static {}, Lcom/android/systemui/tassve/PixelRecentsView;->toggleIfShowing()Z

    move-result v0

    if-eqz v0, :cond_launch

    return-void

    :cond_launch
    :try_start_0
    new-instance v0, Landroid/content/Intent;

    const-string v1, "com.android.systemui.recent.action.TOGGLE_RECENTS"

    invoke-direct {v0, v1}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V

    const-string v1, "com.android.systemui"

    const-string v2, "com.android.systemui.recent.RecentsActivity"

    invoke-virtual {v0, v1, v2}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;

    const/high16 v1, 0x10800000

    invoke-virtual {v0, v1}, Landroid/content/Intent;->setFlags(I)Landroid/content/Intent;

    iget-object v1, p0, Lcom/android/systemui/recent/Recents;->mContext:Landroid/content/Context;

    const v2, 0x7f05000c

    const v3, 0x7f05000d

    invoke-static {v1, v2, v3}, Landroid/app/ActivityOptions;->makeCustomAnimation(Landroid/content/Context;II)Landroid/app/ActivityOptions;

    move-result-object v1

    iget-object v2, p0, Lcom/android/systemui/recent/Recents;->mContext:Landroid/content/Context;

    invoke-virtual {v1}, Landroid/app/ActivityOptions;->toBundle()Landroid/os/Bundle;

    move-result-object v1

    new-instance v3, Landroid/os/UserHandle;

    const/4 v4, -0x2

    invoke-direct {v3, v4}, Landroid/os/UserHandle;-><init>(I)V

    invoke-virtual {v2, v0, v1, v3}, Landroid/content/Context;->startActivityAsUser(Landroid/content/Intent;Landroid/os/Bundle;Landroid/os/UserHandle;)V
    :try_end_34
    .catch Landroid/content/ActivityNotFoundException; {:try_start_0 .. :try_end_34} :catch_35

    :goto_34
    return-void

    :catch_35
    move-exception v0

    const-string v1, "Recents"

    const-string v2, "Failed to launch RecentAppsIntent"

    invoke-static {v1, v2, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)I

    goto :goto_34
.end method"""
    t = t[:m.start()] + new_toggle + t[m.end():]
    write(p, t)
    print("Recents.smali -> clean toggleRecents + no-op preloaders OK")


def patch_recents_anims():
    anim_dir = os.path.join(DEC_SYSUI, "res", "anim")
    # Enter: fast pure alpha (NO window scale -> eliminates double-scale pulse!)
    write(
        os.path.join(anim_dir, "recents_launch_from_launcher_enter.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="140" android:fromAlpha="0.0" android:toAlpha="1.0" />
</set>
""",
    )
    write(
        os.path.join(anim_dir, "recents_launch_from_launcher_exit.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fillBefore="true" android:fillAfter="true" android:fromAlpha="1.0" android:toAlpha="0.55" android:fillEnabled="true" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>
""",
    )
    write(
        os.path.join(anim_dir, "recents_return_to_launcher_enter.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="normal"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.65" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>
""",
    )
    write(
        os.path.join(anim_dir, "recents_return_to_launcher_exit.xml"),
        """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/accelerate_cubic" android:duration="160" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="160" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="1.04" android:fromYScale="1.0" android:toYScale="1.04" />
</set>
""",
    )
    print("recents_*.xml pulse-free animations OK")


def patch_services_task_record():
    p = os.path.join(SMALI_SERVICES, "com", "android", "server", "am", "TaskRecord.smali")
    t = read(p)
    old_block = """    iget-object v2, p0, Lcom/android/server/am/TaskRecord;->stack:Lcom/android/server/am/ActivityStack;

    invoke-virtual {v2, v1}, Lcom/android/server/am/ActivityStack;->screenshotActivities(Lcom/android/server/am/ActivityRecord;)Landroid/graphics/Bitmap;

    move-result-object v2

    .line 331
    :goto_10
    return-object v2"""
    new_block = """    iget-object v2, p0, Lcom/android/server/am/TaskRecord;->stack:Lcom/android/server/am/ActivityStack;

    invoke-virtual {v2, v1}, Lcom/android/server/am/ActivityStack;->screenshotActivities(Lcom/android/server/am/ActivityRecord;)Landroid/graphics/Bitmap;

    move-result-object v2

    if-eqz v2, :cond_tassve_req_fb

    goto :goto_10

    :cond_tassve_req_fb
    :try_start_tassve_fb
    iget-object v2, v1, Lcom/android/server/am/ActivityRecord;->app:Lcom/android/server/am/ProcessRecord;

    if-eqz v2, :cond_tassve_fb_end

    iget-object v2, v2, Lcom/android/server/am/ProcessRecord;->thread:Landroid/app/IApplicationThread;

    if-eqz v2, :cond_tassve_fb_end

    iget-object v3, v1, Lcom/android/server/am/ActivityRecord;->appToken:Landroid/view/IApplicationToken$Stub;

    invoke-interface {v2, v3}, Landroid/app/IApplicationThread;->requestThumbnail(Landroid/os/IBinder;)V
    :try_end_tassve_fb
    .catch Ljava/lang/Throwable; {:try_start_tassve_fb .. :try_end_tassve_fb} :catch_tassve_fb

    goto :cond_tassve_fb_end

    :catch_tassve_fb
    move-exception v2

    :cond_tassve_fb_end
    goto :cond_11

    .line 331
    :goto_10
    return-object v2"""
    assert old_block in t, "TaskRecord.getTaskTopThumbnailLocked block not found"
    t = t.replace(old_block, new_block, 1)
    write(p, t)
    print("TaskRecord.smali -> requestThumbnail + lastThumbnail fallback OK")


def patch_services_ams():
    p = os.path.join(SMALI_SERVICES, "com", "android", "server", "am", "ActivityManagerService.smali")
    t = read(p)
    old_block = """    .line 7282
    :cond_c
    if-eqz p3, :cond_17

    invoke-virtual {p1, p3, p4}, Lcom/android/server/am/ActivityRecord;->updateThumbnail(Landroid/graphics/Bitmap;Ljava/lang/CharSequence;)V

    iget-object v7, p1, Lcom/android/server/am/ActivityRecord;->task:Lcom/android/server/am/TaskRecord;

    if-eqz v7, :cond_17

    iput-object p3, v7, Lcom/android/server/am/TaskRecord;->lastThumbnail:Landroid/graphics/Bitmap;

    :cond_17"""
    new_block = """    .line 7282
    :cond_c
    if-eqz p3, :cond_17

    invoke-static {p3}, Lcom/android/server/wm/PixelScreenshotHelper;->isValidThumbnail(Landroid/graphics/Bitmap;)Z

    move-result v7

    if-nez v7, :cond_tassve_valid_th

    const/4 p3, 0x0

    goto :cond_17

    :cond_tassve_valid_th
    invoke-virtual {p1, p3, p4}, Lcom/android/server/am/ActivityRecord;->updateThumbnail(Landroid/graphics/Bitmap;Ljava/lang/CharSequence;)V

    iget-object v7, p1, Lcom/android/server/am/ActivityRecord;->task:Lcom/android/server/am/TaskRecord;

    if-eqz v7, :cond_17

    iput-object p3, v7, Lcom/android/server/am/TaskRecord;->lastThumbnail:Landroid/graphics/Bitmap;

    iget-object v8, p0, Lcom/android/server/am/ActivityManagerService;->mHandler:Landroid/os/Handler;

    iget-object v6, p0, Lcom/android/server/am/ActivityManagerService;->mContext:Landroid/content/Context;

    iget v7, v7, Lcom/android/server/am/TaskRecord;->taskId:I

    invoke-static {v8, v6, v7}, Lcom/android/server/wm/PixelScreenshotHelper;->notifyThumbnailUpdated(Landroid/os/Handler;Landroid/content/Context;I)V

    :cond_17"""
    assert old_block in t, "AMS.sendPendingThumbnail block not found"
    t = t.replace(old_block, new_block, 1)
    write(p, t)
    print("ActivityManagerService.smali -> validate + notifyThumbnailUpdated OK")


def verify_wms():
    p = os.path.join(SMALI_SERVICES, "com", "android", "server", "wm", "WindowManagerService.smali")
    t = read(p)
    assert "Lcom/android/server/wm/PixelScreenshotHelper;->screenshot(IIII)Landroid/graphics/Bitmap;" in t, \
        "WindowManagerService.smali missing PixelScreenshotHelper.screenshot(IIII) hook"
    print("WindowManagerService.smali -> PixelScreenshotHelper hook verified OK")


def main():
    patch_recents_activity()
    patch_recents_component()
    patch_recents_anims()
    patch_services_task_record()
    patch_services_ams()
    verify_wms()
    print("PATCH_FIX_RECENTS_OK")


if __name__ == "__main__":
    main()
