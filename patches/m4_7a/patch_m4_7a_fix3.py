#!/usr/bin/env python3
"""
Milestone 4.7A Fix-3 Patcher:
  1. RecentTasksLoader.smali: add public forceResetForFreshLoad() that cancels any
     in-flight loaders, clears stale mLoadedTasks, and resets mState = CANCELLED
     (bypassing the mRecentsPanel.isShowing() early return that kept Recents stuck
     on stale app cards/thumbnails!).
  2. Recents.smali: replace stale getFirstTask() call with forceResetForFreshLoad().
  3. RecentsActivity.smali: in handleIntent(), call forceResetForFreshLoad() and pass
     null/false/false into mRecentsPanel.show(true, null, false, false) so EVERY
     Recents open (especially straight from an app) always reloads fresh tasks &
     fresh live previews!
"""
import os
import sys

SMALI_SYSUI = sys.argv[1]


def read(p):
    return open(p, "r", encoding="utf-8").read()


def write(p, t):
    open(p, "w", encoding="utf-8", newline="\n").write(t)


def patch_loader():
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "RecentTasksLoader.smali")
    t = read(p)
    if ".method public forceResetForFreshLoad()V" not in t:
        method_code = """
.method public forceResetForFreshLoad()V
    .registers 4

    const/4 v2, 0x0

    const/4 v1, 0x0

    iget-object v0, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mTaskLoader:Landroid/os/AsyncTask;

    if-eqz v0, :cond_t

    invoke-virtual {v0, v1}, Landroid/os/AsyncTask;->cancel(Z)Z

    iput-object v2, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mTaskLoader:Landroid/os/AsyncTask;

    :cond_t
    iget-object v0, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mThumbnailLoader:Landroid/os/AsyncTask;

    if-eqz v0, :cond_th

    invoke-virtual {v0, v1}, Landroid/os/AsyncTask;->cancel(Z)Z

    iput-object v2, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mThumbnailLoader:Landroid/os/AsyncTask;

    :cond_th
    iput-object v2, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mLoadedTasks:Ljava/util/ArrayList;

    iput-object v2, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mFirstTask:Lcom/android/systemui/recent/TaskDescription;

    iput-boolean v1, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mFirstScreenful:Z

    sget-object v0, Lcom/android/systemui/recent/RecentTasksLoader$State;->CANCELLED:Lcom/android/systemui/recent/RecentTasksLoader$State;

    iput-object v0, p0, Lcom/android/systemui/recent/RecentTasksLoader;->mState:Lcom/android/systemui/recent/RecentTasksLoader$State;

    return-void
.end method
"""
        t = t + "\n" + method_code
        write(p, t)
    print("RecentTasksLoader.smali -> forceResetForFreshLoad() OK")


def patch_recents():
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "Recents.smali")
    t = read(p)
    old_call = "invoke-virtual/range {v34 .. v34}, Lcom/android/systemui/recent/RecentTasksLoader;->getFirstTask()Lcom/android/systemui/recent/TaskDescription;\n\n    move-result-object v13"
    new_call = "invoke-virtual/range {v34 .. v34}, Lcom/android/systemui/recent/RecentTasksLoader;->forceResetForFreshLoad()V\n\n    const/4 v13, 0x0"
    if "forceResetForFreshLoad()V" not in t:
        assert old_call in t, "getFirstTask() call not found in Recents.smali"
        t = t.replace(old_call, new_call, 1)
        write(p, t)
    print("Recents.smali -> forceResetForFreshLoad() OK")


def patch_recents_activity():
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "recent", "RecentsActivity.smali")
    t = read(p)
    old_block = """    iget-object v3, p0, Lcom/android/systemui/recent/RecentsActivity;->mRecentsPanel:Lcom/android/systemui/recent/RecentsPanelView;

    invoke-virtual {v0}, Lcom/android/systemui/recent/RecentTasksLoader;->getLoadedTasks()Ljava/util/ArrayList;

    move-result-object v4

    invoke-virtual {v0}, Lcom/android/systemui/recent/RecentTasksLoader;->isFirstScreenful()Z

    move-result v5

    invoke-virtual {v3, v2, v4, v5, v1}, Lcom/android/systemui/recent/RecentsPanelView;->show(ZLjava/util/ArrayList;ZZ)V"""
    new_block = """    invoke-virtual {v0}, Lcom/android/systemui/recent/RecentTasksLoader;->forceResetForFreshLoad()V

    iget-object v3, p0, Lcom/android/systemui/recent/RecentsActivity;->mRecentsPanel:Lcom/android/systemui/recent/RecentsPanelView;

    const/4 v4, 0x0

    const/4 v5, 0x0

    const/4 v1, 0x0

    invoke-virtual {v3, v2, v4, v5, v1}, Lcom/android/systemui/recent/RecentsPanelView;->show(ZLjava/util/ArrayList;ZZ)V"""
    if "forceResetForFreshLoad()V" not in t:
        assert old_block in t, "handleIntent show() block not found in RecentsActivity.smali"
        t = t.replace(old_block, new_block, 1)
        write(p, t)
    print("RecentsActivity.smali -> fresh reload on every open OK")


def patch_statusbar_panel_race():
    """Prevent KitKat's hidden PanelBar ACTION_CANCEL timer from collapsing PixelShadeView mid-drag."""
    marker = "invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->isShadeActive()Z"
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "statusbar", "phone", "PhoneStatusBar.smali")
    t = read(p)
    if marker not in t:
        target = ".method makeExpandedInvisibleSoon()V\n    .registers 5\n\n    .prologue"
        repl = (
            ".method makeExpandedInvisibleSoon()V\n"
            "    .registers 5\n\n"
            "    .prologue\n"
            "    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->isShadeActive()Z\n\n"
            "    move-result v0\n\n"
            "    if-eqz v0, :cond_shade_idle\n\n"
            "    return-void\n\n"
            "    :cond_shade_idle"
        )
        assert target in t, "makeExpandedInvisibleSoon() not found in PhoneStatusBar.smali"
        t = t.replace(target, repl, 1)
        write(p, t)
    print("PhoneStatusBar.smali -> makeExpandedInvisibleSoon() guarded OK")

    p2 = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "statusbar", "phone", "PhoneStatusBar$22.smali")
    t2 = read(p2)
    if marker not in t2:
        target2 = ".method public run()V\n    .registers 2\n\n    .prologue"
        repl2 = (
            ".method public run()V\n"
            "    .registers 2\n\n"
            "    .prologue\n"
            "    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->isShadeActive()Z\n\n"
            "    move-result v0\n\n"
            "    if-eqz v0, :cond_shade_idle\n\n"
            "    return-void\n\n"
            "    :cond_shade_idle"
        )
        assert target2 in t2, "PhoneStatusBar$22.run() not found"
        t2 = t2.replace(target2, repl2, 1)
        write(p2, t2)
    print("PhoneStatusBar$22.smali -> guarded OK")

    # KitKat's PhoneStatusBar$5 (window OnTouchListener) calls animateCollapsePanels()
    # on EVERY unhandled ACTION_DOWN while mExpandedVisible is true! That caused pulling
    # down from anywhere outside the 4 QS buttons on Stage 1 to collapse UP first before
    # expanding to Stage 2. Guard it so PixelShadeView owns the gesture cleanly.
    p3 = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "statusbar", "phone", "PhoneStatusBar$5.smali")
    t3 = read(p3)
    if marker not in t3:
        target3 = (
            "    iget-boolean v0, v0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mExpandedVisible:Z\n\n"
            "    if-eqz v0, :cond_16\n\n"
            "    .line 386\n"
            "    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar$5;->this$0:Lcom/android/systemui/statusbar/phone/PhoneStatusBar;\n\n"
            "    invoke-virtual {v0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->animateCollapsePanels()V"
        )
        repl3 = (
            "    iget-boolean v0, v0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mExpandedVisible:Z\n\n"
            "    if-eqz v0, :cond_16\n\n"
            "    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->isShadeActive()Z\n\n"
            "    move-result v0\n\n"
            "    if-nez v0, :cond_16\n\n"
            "    .line 386\n"
            "    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar$5;->this$0:Lcom/android/systemui/statusbar/phone/PhoneStatusBar;\n\n"
            "    invoke-virtual {v0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->animateCollapsePanels()V"
        )
        assert target3 in t3, "PhoneStatusBar$5 animateCollapsePanels() block not found"
        t3 = t3.replace(target3, repl3, 1)
        write(p3, t3)
    print("PhoneStatusBar$5.smali -> collapse-on-down guarded OK")


def main():
    patch_loader()
    patch_recents()
    patch_recents_activity()
    patch_statusbar_panel_race()
    print("PATCH_M4_7A_FIX3_OK")


if __name__ == "__main__":
    main()
