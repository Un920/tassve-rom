#!/usr/bin/env python3
"""
fix_ui_polish patcher:
  1. SystemUI PhoneStatusBar.smali: skip mInteractingWindows & 1 -> MODE_OPAQUE override on status bar press
  2. SystemUI BarTransitions$BarBackgroundDrawable.smali: init mMode = 2 (MODE_TRANSLUCENT) instead of -1
  3. SystemUI res/values/dimens.xml, res/layout/status_bar.xml, res/layout/signal_cluster_view.xml:
     tighten icon slot width (24dp -> 16dp) & horizontal padding/margins so more icons fit cleanly
  4. Keyguard KeyguardViewManager$ViewManagerHost$1.smali: remove hardcoded 0x70000000 dark tint fallback
"""
import os
import re
import sys

DEC_SYSUI = sys.argv[1]
SMALI_SYSUI = sys.argv[2]
SMALI_KG = sys.argv[3]


def read(p):
    return open(p, "r", encoding="utf-8").read()


def write(p, t):
    open(p, "w", encoding="utf-8", newline="\n").write(t)


def patch_sysui_smali():
    # 2a. PhoneStatusBar.checkBarModes(): do NOT force MODE_OPAQUE (0) when interacting with status bar
    p = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "statusbar", "phone", "PhoneStatusBar.smali")
    t = read(p)
    old_block = (
        "    iget v1, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mInteractingWindows:I\n\n"
        "    and-int/lit8 v1, v1, 0x1\n\n"
        "    if-eqz v1, :cond_14\n\n"
        "    .line 1938\n"
        "    const/4 v0, 0x0"
    )
    old_block_noline = (
        "    iget v1, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mInteractingWindows:I\n\n"
        "    and-int/lit8 v1, v1, 0x1\n\n"
        "    if-eqz v1, :cond_14\n\n"
        "    const/4 v0, 0x0"
    )
    if old_block in t:
        t = t.replace(old_block, old_block.replace("const/4 v0, 0x0", "nop"), 1)
    elif old_block_noline in t:
        t = t.replace(old_block_noline, old_block_noline.replace("const/4 v0, 0x0", "nop"), 1)
    else:
        # Fallback regex for any line number comment
        pat = re.compile(
            r"(iget v1, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mInteractingWindows:I\s+"
            r"and-int/lit8 v1, v1, 0x1\s+"
            r"if-eqz v1, :cond_[0-9a-z_]+\s+(?:\.line \d+\s+)?)"
            r"const/4 v0, 0x0"
        )
        m = pat.search(t)
        assert m, "PhoneStatusBar.checkBarModes mInteractingWindows block not found"
        t = t[:m.start()] + m.group(1) + "nop" + t[m.end():]
    write(p, t)
    print("PhoneStatusBar.checkBarModes mInteractingWindows override removed OK")

    # 2b. BarTransitions$BarBackgroundDrawable.<init>: init mMode = 2 (MODE_TRANSLUCENT) instead of -1
    p2 = os.path.join(SMALI_SYSUI, "com", "android", "systemui", "statusbar", "phone", "BarTransitions$BarBackgroundDrawable.smali")
    t2 = read(p2)
    pat2 = re.compile(r"const/4 v1, -0x1(\s+(?:\.line \d+\s+)?iput v1, p0, Lcom/android/systemui/statusbar/phone/BarTransitions\$BarBackgroundDrawable;->mMode:I)")
    m2 = pat2.search(t2)
    assert m2, "BarBackgroundDrawable mMode = -1 init not found"
    t2 = t2[:m2.start()] + "const/4 v1, 0x2" + m2.group(1) + t2[m2.end():]
    write(p2, t2)
    print("BarBackgroundDrawable.<init> mMode = MODE_TRANSLUCENT (2) OK")


def patch_sysui_res():
    # 3a. dimens.xml: tighten status_bar_icon_size (24dp -> 16dp) & drawing_size (15dp -> 14dp)
    dp = os.path.join(DEC_SYSUI, "res", "values", "dimens.xml")
    dt = read(dp)
    dt_new = re.sub(
        r'<item type="dimen" name="status_bar_icon_size">[^<]+</item>',
        '<dimen name="status_bar_icon_size">16.0dip</dimen>',
        dt,
    )
    if dt_new == dt:
        dt_new = re.sub(
            r'(<dimen name="status_bar_icon_size">)[^<]+(</dimen>)',
            r'\g<1>16.0dip\g<2>',
            dt,
        )
    assert 'name="status_bar_icon_size">16.0dip</dimen>' in dt_new, "Failed to update status_bar_icon_size"
    dt_new = re.sub(
        r'(<dimen name="status_bar_icon_drawing_size">)[^<]+(</dimen>)',
        r'\g<1>14.0dip\g<2>',
        dt_new,
    )
    assert 'name="status_bar_icon_drawing_size">14.0dip</dimen>' in dt_new, "Failed to update status_bar_icon_drawing_size"
    write(dp, dt_new)
    print("dimens.xml status_bar_icon_size=16dp, drawing_size=14dp OK")

    # 3b. status_bar.xml: tighter spacing around clock, signal cluster, and battery
    sp = os.path.join(DEC_SYSUI, "res", "layout", "status_bar.xml")
    st = read(sp)
    st = st.replace('android:id="@id/clock" android:layout_width="wrap_content" android:layout_height="fill_parent" android:singleLine="true" android:includeFontPadding="false" android:paddingEnd="6.0dip"',
                    'android:id="@id/clock" android:layout_width="wrap_content" android:layout_height="fill_parent" android:singleLine="true" android:includeFontPadding="false" android:paddingEnd="4.0dip"')
    st = st.replace('android:id="@id/signal_battery_cluster" android:layout_width="wrap_content" android:layout_height="fill_parent" android:paddingStart="2.0dip"',
                    'android:id="@id/signal_battery_cluster" android:layout_width="wrap_content" android:layout_height="fill_parent" android:paddingStart="1.0dip"')
    st = st.replace('android:id="@id/battery" android:layout_width="26.0dip" android:layout_height="14.0dip" android:layout_marginStart="4.0dip"',
                    'android:id="@id/battery" android:layout_width="26.0dip" android:layout_height="14.0dip" android:layout_marginStart="3.0dip"')
    write(sp, st)
    print("status_bar.xml tightened spacing OK")

    # 3c. signal_cluster_view.xml: tighter wifi_combo marginEnd (3dp -> 2dp)
    cp = os.path.join(DEC_SYSUI, "res", "layout", "signal_cluster_view.xml")
    ct = read(cp)
    ct = ct.replace('android:id="@id/wifi_combo" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginEnd="3.0dip"',
                    'android:id="@id/wifi_combo" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginEnd="2.0dip"')
    write(cp, ct)
    print("signal_cluster_view.xml tightened marginEnd OK")


def patch_keyguard_smali():
    # 5. Remove hardcoded 0x70000000 dark tint fallback in KeyguardViewManager$ViewManagerHost$1.draw()
    kp = os.path.join(SMALI_KG, "com", "android", "keyguard", "KeyguardViewManager$ViewManagerHost$1.smali")
    kt = read(kp)
    old_fb = (
        "    :cond_44\n"
        "    const/high16 v4, 0x70000000\n\n"
        "    sget-object v5, Landroid/graphics/PorterDuff$Mode;->SRC:Landroid/graphics/PorterDuff$Mode;\n\n"
        "    invoke-virtual {p1, v4, v5}, Landroid/graphics/Canvas;->drawColor(ILandroid/graphics/PorterDuff$Mode;)V\n\n"
        "    goto :goto_43"
    )
    if old_fb in kt:
        kt = kt.replace(old_fb, "    :cond_44\n    goto :goto_43", 1)
    else:
        pat = re.compile(
            r"(:cond_[0-9a-z_]+\s+)const/high16 v4, 0x70000000\s+"
            r"sget-object v5, Landroid/graphics/PorterDuff\$Mode;->SRC:Landroid/graphics/PorterDuff\$Mode;\s+"
            r"invoke-virtual \{p1, v4, v5\}, Landroid/graphics/Canvas;->drawColor\(ILandroid/graphics/PorterDuff\$Mode;\)V\s+"
            r"(goto :goto_[0-9a-z_]+)"
        )
        m = pat.search(kt)
        assert m, "Keyguard 0x70000000 fallback not found"
        kt = kt[:m.start()] + m.group(1) + m.group(2) + kt[m.end():]
    write(kp, kt)
    print("KeyguardViewManager$ViewManagerHost$1.draw() hardcoded 0x70000000 tint removed OK")


def main():
    patch_sysui_smali()
    patch_sysui_res()
    patch_keyguard_smali()
    print("PATCH_UI_POLISH_OK")


if __name__ == "__main__":
    main()
