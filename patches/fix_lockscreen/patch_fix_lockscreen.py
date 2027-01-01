#!/usr/bin/env python3
"""
fix_lockscreen patcher (idempotent):
  1. services.jar LockSettingsService.smali:
       allow WRITE_SECURE_SETTINGS OR ACCESS_KEYGUARD_SECURE_STORAGE
       in checkWritePermission(I)V and checkPasswordReadPermission(I)V
  2. services.jar DevicePolicyManagerService.smali:
       allow WRITE_SECURE_SETTINGS OR BIND_DEVICE_ADMIN
       in setActivePasswordState(IIIIIIIII)V
  3. Keyguard.apk res/drawable-mdpi-v4/:
       rasterize official Material Symbols Rounded 24px SVGs via resvg-py:
       mp_kg_backspace.png, mp_kg_check.png, mp_kg_visibility.png, mp_kg_visibility_off.png
  4. Keyguard.apk smali:
       - KeyguardPatternView: move attachPattern from onPause() to onFinishInflate(); resetOverlay in reset()
       - KeyguardPINView: resetOverlay in resetState()
       - KeyguardPasswordView: onResumePassword in onResume(I)V; resetOverlay in resetState()
"""
import io
import os
import re
import sys
import resvg_py
from PIL import Image

DEC_KG = sys.argv[1]
SMALI_KG = sys.argv[2]
SMALI_SVC = sys.argv[3]

KG_SVG_PATHS = {
    "mp_kg_backspace": "M22 3H7c-.69 0-1.23.35-1.59.88L0 12l5.41 8.11c.36.53.9.89 1.59.89h15c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-3 12.59L17.59 17 14 13.41 10.41 17 9 15.59 12.59 12 9 8.41 10.41 7 14 10.59 17.59 7 19 8.41 15.41 12 19 15.59z",
    "mp_kg_check": "M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z",
    "mp_kg_visibility": "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z",
    "mp_kg_visibility_off": "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z",
}


def read_text(p):
    with open(p, "r", encoding="utf-8") as f:
        return f.read()


def write_text(p, s):
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def render_icon(path_d, size=24, color="#FFFFFF", pad_frac=0.08):
    inner = max(1, round(size * (1.0 - 2.0 * pad_frac)))
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" '
        f'width="{inner}" height="{inner}">'
        f'<path d="{path_d}" fill="{color}"/></svg>'
    )
    png_bytes = resvg_py.svg_to_bytes(svg_string=svg, width=inner, height=inner)
    img = Image.open(io.BytesIO(png_bytes)).convert("RGBA")
    if inner == size:
        return img
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(img, ((size - inner) // 2, (size - inner) // 2))
    return canvas


def patch_keyguard_assets():
    d = os.path.join(DEC_KG, "res", "drawable-mdpi-v4")
    if not os.path.isdir(d):
        d = os.path.join(DEC_KG, "res", "drawable-mdpi")
    os.makedirs(d, exist_ok=True)
    for name, path_d in KG_SVG_PATHS.items():
        out = os.path.join(d, f"{name}.png")
        render_icon(path_d, 24, "#FFFFFF", 0.08).save(out, "PNG", optimize=True)
    print(f"Keyguard assets written to {d}: {len(KG_SVG_PATHS)} PNGs")


def patch_lock_settings_service():
    p = os.path.join(SMALI_SVC, "com", "android", "server", "LockSettingsService.smali")
    t = read_text(p)

    new_read = """.method private final checkPasswordReadPermission(I)V
    .registers 5
    .param p1, "userId"    # I

    .prologue
    iget-object v0, p0, Lcom/android/server/LockSettingsService;->mContext:Landroid/content/Context;

    const-string v1, "android.permission.ACCESS_KEYGUARD_SECURE_STORAGE"

    invoke-virtual {v0, v1}, Landroid/content/Context;->checkCallingOrSelfPermission(Ljava/lang/String;)I

    move-result v1

    if-nez v1, :cond_tassve_read_ws

    return-void

    :cond_tassve_read_ws
    const-string v1, "android.permission.WRITE_SECURE_SETTINGS"

    const-string v2, "LockSettingsRead"

    invoke-virtual {v0, v1, v2}, Landroid/content/Context;->enforceCallingOrSelfPermission(Ljava/lang/String;Ljava/lang/String;)V

    return-void
.end method"""

    new_write = """.method private final checkWritePermission(I)V
    .registers 5
    .param p1, "userId"    # I

    .prologue
    iget-object v0, p0, Lcom/android/server/LockSettingsService;->mContext:Landroid/content/Context;

    const-string v1, "android.permission.ACCESS_KEYGUARD_SECURE_STORAGE"

    invoke-virtual {v0, v1}, Landroid/content/Context;->checkCallingOrSelfPermission(Ljava/lang/String;)I

    move-result v1

    if-nez v1, :cond_tassve_write_ws

    return-void

    :cond_tassve_write_ws
    const-string v1, "android.permission.WRITE_SECURE_SETTINGS"

    const-string v2, "LockSettingsWrite"

    invoke-virtual {v0, v1, v2}, Landroid/content/Context;->enforceCallingOrSelfPermission(Ljava/lang/String;Ljava/lang/String;)V

    return-void
.end method"""

    if "cond_tassve_read_ws" not in t:
        t, n = re.subn(
            r"\.method private final checkPasswordReadPermission\(I\)V.*?\.end method",
            new_read, t, count=1, flags=re.S
        )
        assert n == 1, "LockSettingsService.checkPasswordReadPermission not found"
    if "cond_tassve_write_ws" not in t:
        t, n = re.subn(
            r"\.method private final checkWritePermission\(I\)V.*?\.end method",
            new_write, t, count=1, flags=re.S
        )
        assert n == 1, "LockSettingsService.checkWritePermission not found"

    # Wrap mLockPatternUtils.passwordToHash(password) in clearCallingIdentity/restoreCallingIdentity
    # inside setLockPassword() ONLY (where original .registers 5 only uses v0, v1, so bumping to
    # .registers 8 makes v2, v3, v4 free without clobbering any live register).
    for m_name in ("setLockPassword",):
        pat = re.compile(
            rf"(\.method public {m_name}\(Ljava/lang/String;I\).*?\.end method)",
            flags=re.S,
        )
        mm = pat.search(t)
        assert mm, f"LockSettingsService.{m_name} not found"
        body = mm.group(1)
        if "clearCallingIdentity" in body:
            continue
        call_pat = re.compile(
            r"(invoke-virtual \{v\d+, p1\}, Lcom/android/internal/widget/LockPatternUtils;->passwordToHash\(Ljava/lang/String;\)\[B\s+"
            r"move-result-object (v\d+))"
        )
        cm = call_pat.search(body)
        assert cm, f"passwordToHash call not found in LockSettingsService.{m_name}"
        old_call = cm.group(1)
        out_reg = cm.group(2)
        wrapped = (
            "invoke-static {}, Landroid/os/Binder;->clearCallingIdentity()J\n\n"
            "    move-result-wide v2\n\n"
            "    :try_start_tassve_id_" + m_name + "\n"
            "    " + old_call + "\n"
            "    :try_end_tassve_id_" + m_name + "\n"
            "    .catchall {:try_start_tassve_id_" + m_name + " .. :try_end_tassve_id_" + m_name + "} :catchall_tassve_id_" + m_name + "\n\n"
            "    invoke-static {v2, v3}, Landroid/os/Binder;->restoreCallingIdentity(J)V\n\n"
            "    goto :goto_tassve_id_done_" + m_name + "\n\n"
            "    :catchall_tassve_id_" + m_name + "\n"
            "    move-exception v4\n\n"
            "    invoke-static {v2, v3}, Landroid/os/Binder;->restoreCallingIdentity(J)V\n\n"
            "    throw v4\n\n"
            "    :goto_tassve_id_done_" + m_name
        )
        new_body = body[:cm.start()] + wrapped + body[cm.end():]
        # Ensure enough registers for v2, v3, v4
        reg_m = re.search(r"\.registers (\d+)", new_body)
        if reg_m and int(reg_m.group(1)) < 8:
            new_body = new_body[:reg_m.start()] + ".registers 8" + new_body[reg_m.end():]
        t = t[:mm.start()] + new_body + t[mm.end():]

    # Wrap mLockPatternUtils.passwordToHash(password) inside checkPassword(Ljava/lang/String;I)Z
    # keeping .registers 14 untouched (at :cond_23, v0, v1, v3 are dead).
    cp_pat = re.compile(
        r"(\.method public checkPassword\(Ljava/lang/String;I\)Z.*?\.end method)",
        flags=re.S,
    )
    cpm = cp_pat.search(t)
    assert cpm, "LockSettingsService.checkPassword not found"
    cp_body = cpm.group(1)
    if "try_start_tassve_cp" not in cp_body:
        cp_call = re.compile(
            r"(iget-object v8, p0, Lcom/android/server/LockSettingsService;->mLockPatternUtils:Lcom/android/internal/widget/LockPatternUtils;\s+"
            r"invoke-virtual \{v8, p1\}, Lcom/android/internal/widget/LockPatternUtils;->passwordToHash\(Ljava/lang/String;\)\[B\s+"
            r"move-result-object v2)"
        )
        ccm = cp_call.search(cp_body)
        assert ccm, "passwordToHash call not found in LockSettingsService.checkPassword"
        cp_wrapped = (
            "invoke-static {}, Landroid/os/Binder;->clearCallingIdentity()J\n\n"
            "    move-result-wide v0\n\n"
            "    :try_start_tassve_cp\n"
            "    " + ccm.group(1) + "\n"
            "    :try_end_tassve_cp\n"
            "    .catchall {:try_start_tassve_cp .. :try_end_tassve_cp} :catchall_tassve_cp\n\n"
            "    invoke-static {v0, v1}, Landroid/os/Binder;->restoreCallingIdentity(J)V\n\n"
            "    goto :goto_tassve_cp_done\n\n"
            "    :catchall_tassve_cp\n"
            "    move-exception v3\n\n"
            "    invoke-static {v0, v1}, Landroid/os/Binder;->restoreCallingIdentity(J)V\n\n"
            "    throw v3\n\n"
            "    :goto_tassve_cp_done"
        )
        cp_new = cp_body[:ccm.start()] + cp_wrapped + cp_body[ccm.end():]
        t = t[:cpm.start()] + cp_new + t[cpm.end():]

    write_text(p, t)
    print("LockSettingsService permissions + passwordToHash identity (setLockPassword + checkPassword) patched OK")


def patch_device_policy_service():
    p = os.path.join(SMALI_SVC, "com", "android", "server", "DevicePolicyManagerService.smali")
    t = read_text(p)
    if "cond_tassve_dpms_ws" in t:
        print("DevicePolicyManagerService.setActivePasswordState already patched OK")
        return

    old_pat = re.compile(
        r"(\.method public setActivePasswordState\(IIIIIIIII\)V.*?"
        r"invoke-direct \{p0, p9\}, Lcom/android/server/DevicePolicyManagerService;->enforceCrossUserPermission\(I\)V\s+"
        r"(?:\.line \d+\s+)?)"
        r"iget-object v3, p0, Lcom/android/server/DevicePolicyManagerService;->mContext:Landroid/content/Context;\s+"
        r"const-string v4, \"android\.permission\.BIND_DEVICE_ADMIN\"\s+"
        r"const/4 v5, 0x0\s+"
        r"invoke-virtual \{v3, v4, v5\}, Landroid/content/Context;->enforceCallingOrSelfPermission\(Ljava/lang/String;Ljava/lang/String;\)V",
        flags=re.S,
    )
    m = old_pat.search(t)
    assert m, "DevicePolicyManagerService.setActivePasswordState permission check not found"
    repl = (
        m.group(1)
        + 'iget-object v3, p0, Lcom/android/server/DevicePolicyManagerService;->mContext:Landroid/content/Context;\n\n'
        + '    const-string v4, "android.permission.BIND_DEVICE_ADMIN"\n\n'
        + '    invoke-virtual {v3, v4}, Landroid/content/Context;->checkCallingOrSelfPermission(Ljava/lang/String;)I\n\n'
        + '    move-result v4\n\n'
        + '    if-eqz v4, :cond_tassve_dpms_ws\n\n'
        + '    const-string v4, "android.permission.WRITE_SECURE_SETTINGS"\n\n'
        + '    const/4 v5, 0x0\n\n'
        + '    invoke-virtual {v3, v4, v5}, Landroid/content/Context;->enforceCallingOrSelfPermission(Ljava/lang/String;Ljava/lang/String;)V\n\n'
        + '    :cond_tassve_dpms_ws'
    )
    t = t[:m.start()] + repl + t[m.end():]
    write_text(p, t)
    print("DevicePolicyManagerService.setActivePasswordState patched OK")


def patch_keyguard_pattern():
    p = os.path.join(SMALI_KG, "com", "android", "keyguard", "KeyguardPatternView.smali")
    t = read_text(p)

    # 1. Remove misplaced attachPattern in onPause()
    t = re.sub(
        r"\n\s*iget-object v0, p0, Lcom/android/keyguard/KeyguardPatternView;->mCallback:Lcom/android/keyguard/KeyguardSecurityCallback;\s+"
        r"invoke-static \{p0, v0\}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->attachPattern\(Landroid/view/ViewGroup;Lcom/android/keyguard/KeyguardSecurityCallback;\)V\s*",
        "\n",
        t,
    )

    # 2. Inject attachPattern at end of onFinishInflate() (right before return-void / :cond_93)
    def repl_inflate(m):
        body = m.group(0)
        if "attachPattern" in body:
            return body
        target = "    :cond_93\n    return-void"
        assert target in body, "KeyguardPatternView.onFinishInflate return anchor not found"
        return body.replace(
            target,
            "    :cond_93\n"
            "    iget-object v1, p0, Lcom/android/keyguard/KeyguardPatternView;->mCallback:Lcom/android/keyguard/KeyguardSecurityCallback;\n\n"
            "    invoke-static {p0, v1}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->attachPattern(Landroid/view/ViewGroup;Lcom/android/keyguard/KeyguardSecurityCallback;)V\n\n"
            "    return-void",
            1,
        )

    t, n = re.subn(r"\.method protected onFinishInflate\(\)V.*?\.end method", repl_inflate, t, count=1, flags=re.S)
    assert n == 1, "KeyguardPatternView.onFinishInflate not found"

    # 3. Call resetOverlay at start of reset()
    def repl_reset(m):
        body = m.group(0)
        if "resetOverlay" in body:
            return body
        anchor = "    .prologue"
        assert anchor in body, "KeyguardPatternView.reset prologue not found"
        return body.replace(
            anchor,
            "    .prologue\n"
            "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->resetOverlay(Landroid/view/ViewGroup;)V\n",
            1,
        )

    t, n = re.subn(r"\.method public reset\(\)V.*?\.end method", repl_reset, t, count=1, flags=re.S)
    assert n == 1, "KeyguardPatternView.reset not found"
    write_text(p, t)
    print("KeyguardPatternView patched OK")


def patch_keyguard_pin():
    p = os.path.join(SMALI_KG, "com", "android", "keyguard", "KeyguardPINView.smali")
    t = read_text(p)

    def repl_reset(m):
        body = m.group(0)
        if "resetOverlay" in body:
            return body
        anchor = "    .prologue"
        assert anchor in body, "KeyguardPINView.resetState prologue not found"
        return body.replace(
            anchor,
            "    .prologue\n"
            "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->resetOverlay(Landroid/view/ViewGroup;)V\n",
            1,
        )

    t, n = re.subn(r"\.method protected resetState\(\)V.*?\.end method", repl_reset, t, count=1, flags=re.S)
    assert n == 1, "KeyguardPINView.resetState not found"
    write_text(p, t)
    print("KeyguardPINView patched OK")


def patch_keyguard_password():
    p = os.path.join(SMALI_KG, "com", "android", "keyguard", "KeyguardPasswordView.smali")
    t = read_text(p)

    def repl_resume(m):
        body = m.group(0)
        if "onResumePassword" in body:
            return body
        target = "    :cond_16\n    return-void"
        assert target in body, "KeyguardPasswordView.onResume return anchor not found"
        return body.replace(
            target,
            "    :cond_16\n"
            "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->onResumePassword(Landroid/view/ViewGroup;)V\n\n"
            "    return-void",
            1,
        )

    t, n = re.subn(r"\.method public onResume\(I\)V.*?\.end method", repl_resume, t, count=1, flags=re.S)
    assert n == 1, "KeyguardPasswordView.onResume not found"

    def repl_reset(m):
        body = m.group(0)
        if "resetOverlay" in body:
            return body
        anchor = "    .prologue"
        assert anchor in body, "KeyguardPasswordView.resetState prologue not found"
        return body.replace(
            anchor,
            "    .prologue\n"
            "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->resetOverlay(Landroid/view/ViewGroup;)V\n",
            1,
        )

    t, n = re.subn(r"\.method protected resetState\(\)V.*?\.end method", repl_reset, t, count=1, flags=re.S)
    assert n == 1, "KeyguardPasswordView.resetState not found"
    write_text(p, t)
    print("KeyguardPasswordView patched OK")


def main():
    patch_keyguard_assets()
    patch_lock_settings_service()
    patch_device_policy_service()
    patch_keyguard_pattern()
    patch_keyguard_pin()
    patch_keyguard_password()
    print("PATCH_FIX_LOCKSCREEN_OK")


if __name__ == "__main__":
    main()
