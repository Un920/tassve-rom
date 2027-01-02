#!/usr/bin/env python3
"""
Milestone 4.7F Smali Patcher for framework2.jar:
Hooks AlertController.installContent()V right after setupView()V to invoke:
  PixelAlertSheetHelper.apply(mContext, mDialogInterface, mWindow, mListView,
                              mButtonPositive, mButtonNegative, mButtonNeutral)
"""
import os
import re
import sys

SMALI_DIR = sys.argv[1]
TARGET = os.path.join(SMALI_DIR, "com", "android", "internal", "app", "AlertController.smali")
assert os.path.exists(TARGET), f"Missing {TARGET}"

txt = open(TARGET, "r", encoding="utf-8").read()

# Idempotency check
if "PixelAlertSheetHelper;->apply" in txt:
    print("  [framework2.jar] AlertController.installContent already hooked")
    sys.exit(0)

m = re.search(
    r"(\.method public installContent\(\)V\s+\.registers )(\d+)([\s\S]*?invoke-direct \{p0\}, Lcom/android/internal/app/AlertController;->setupView\(\)V\s+)",
    txt,
)
assert m, "Could not locate AlertController.installContent()V + setupView()V call"

old_regs = int(m.group(2))
new_regs = max(old_regs, 8)  # v0..v6 for 7 args + p0 (v7)

inject = (
    "\n"
    "    iget-object v0, p0, Lcom/android/internal/app/AlertController;->mContext:Landroid/content/Context;\n\n"
    "    iget-object v1, p0, Lcom/android/internal/app/AlertController;->mDialogInterface:Landroid/content/DialogInterface;\n\n"
    "    iget-object v2, p0, Lcom/android/internal/app/AlertController;->mWindow:Landroid/view/Window;\n\n"
    "    iget-object v3, p0, Lcom/android/internal/app/AlertController;->mListView:Landroid/widget/ListView;\n\n"
    "    iget-object v4, p0, Lcom/android/internal/app/AlertController;->mButtonPositive:Landroid/widget/Button;\n\n"
    "    iget-object v5, p0, Lcom/android/internal/app/AlertController;->mButtonNegative:Landroid/widget/Button;\n\n"
    "    iget-object v6, p0, Lcom/android/internal/app/AlertController;->mButtonNeutral:Landroid/widget/Button;\n\n"
    "    invoke-static/range {v0 .. v6}, Lcom/android/internal/app/PixelAlertSheetHelper;->apply("
    "Landroid/content/Context;Landroid/content/DialogInterface;Landroid/view/Window;"
    "Landroid/widget/ListView;Landroid/widget/Button;Landroid/widget/Button;Landroid/widget/Button;)V\n\n"
)

replacement = m.group(1) + str(new_regs) + m.group(3) + inject
txt = txt[:m.start()] + replacement + txt[m.end():]

with open(TARGET, "w", encoding="utf-8", newline="\n") as f:
    f.write(txt)

print(f"  [framework2.jar] AlertController.installContent hooked OK (registers {old_regs}->{new_regs})")
