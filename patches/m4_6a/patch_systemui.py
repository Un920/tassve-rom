#!/usr/bin/env python3
"""Patches SystemUI smali for M4.6A: translucent status bar (#1) + Recents clear pill (#6)."""
import os
import sys

s = sys.argv[1]

# 1. BarTransitions.<clinit>: HIGH_END = true (#1)
p = os.path.join(s, "com", "android", "systemui", "statusbar", "phone", "BarTransitions.smali")
t = open(p, "r", encoding="utf-8").read()
old = "invoke-static {}, Landroid/app/ActivityManager;->isHighEndGfx()Z\n\n    move-result v0"
if old in t:
    t = t.replace(old, "const/4 v0, 0x1", 1)
    open(p, "w", encoding="utf-8").write(t)
    print("Patched BarTransitions.HIGH_END = true")
else:
    print("BarTransitions.HIGH_END already patched")

# 2. BarTransitions$BarBackgroundDrawable.draw: subtle translucent gradient alpha (0x88)
p = os.path.join(s, "com", "android", "systemui", "statusbar", "phone", "BarTransitions$BarBackgroundDrawable.smali")
t = open(p, "r", encoding="utf-8").read()
if "const/16 v4, 0xff" in t:
    t = t.replace("const/16 v4, 0xff", "const/16 v4, 0x88", 1)
    open(p, "w", encoding="utf-8").write(t)
    print("Patched BarBackgroundDrawable translucent alpha = 0x88")

# 3. PhoneStatusBar, PhoneStatusBarView, RecentsPanelView: isHighEndGfx() -> true (keeps ro.config.low_ram=true!)
for rel in [
    os.path.join("com", "android", "systemui", "statusbar", "phone", "PhoneStatusBar.smali"),
    os.path.join("com", "android", "systemui", "statusbar", "phone", "PhoneStatusBarView.smali"),
    os.path.join("com", "android", "systemui", "recent", "RecentsPanelView.smali"),
]:
    p = os.path.join(s, rel)
    t = open(p, "r", encoding="utf-8").read()
    cnt = t.count("invoke-static {}, Landroid/app/ActivityManager;->isHighEndGfx()Z")
    t = t.replace("invoke-static {}, Landroid/app/ActivityManager;->isHighEndGfx()Z\n\n    move-result v0", "const/4 v0, 0x1")
    t = t.replace("invoke-static {}, Landroid/app/ActivityManager;->isHighEndGfx()Z\n\n    move-result v1", "const/4 v1, 0x1")
    open(p, "w", encoding="utf-8").write(t)
    print(f"Patched {os.path.basename(rel)} ({cnt} isHighEndGfx checks)")

# 4. RecentsPanelView.onFinishInflate: attach floating Clear all pill (#6)
p = os.path.join(s, "com", "android", "systemui", "recent", "RecentsPanelView.smali")
t = open(p, "r", encoding="utf-8").read()
marker = "    iput-object v0, p0, Lcom/android/systemui/recent/RecentsPanelView;->mRecentsNoApps:Landroid/view/View;"
hook_line = "invoke-static {p0}, Lcom/android/systemui/tassve/MiniPixelRecentsHelper;->attachRecentsClearPill(Landroid/view/ViewGroup;)V"
if hook_line not in t:
    assert marker in t, "RecentsPanelView hook marker not found"
    t = t.replace(marker, marker + "\n\n    " + hook_line, 1)
    open(p, "w", encoding="utf-8").write(t)
    print("Hooked MiniPixelRecentsHelper.attachRecentsClearPill()")
else:
    print("RecentsPanelView already hooked")

print("PATCH_SYSUI_OK")
