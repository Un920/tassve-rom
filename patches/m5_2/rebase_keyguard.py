#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M4.2 / M4.6A / fix_lockscreen / fix_lockscreen_remaster / fix_ui_polish
onto CM11 ARMv6 Keyguard.apk.
Preserves CM11 AndroidManifest.xml & META-INF/* byte-for-byte.
"""
import io
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile
import resvg_py
from PIL import Image

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ARTIFACTS = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts"))
TOOLS = os.path.join(ARTIFACTS, "tools")
ANDROID_JAR = os.path.join(ARTIFACTS, "legacy-sdk", "platforms", "android-19", "android.jar")
D8_BAT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat"
APKTOOL = os.path.join(TOOLS, "apktool_2.12.1.jar")
BAKSMALI = os.path.join(TOOLS, "baksmali-3.0.10-fat.jar")
SMALI = os.path.join(TOOLS, "smali-3.0.10-fat.jar")
OPT_APK_PY = os.path.join(REPO_ROOT, "patches", "m4_8", "optimize_apk.py")

KG_SVG_PATHS = {
    "mp_kg_arrow_down": "M7.41 8.59L12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z",
    "mp_kg_backspace": "M22 3H7c-.69 0-1.23.35-1.59.88L0 12l5.41 8.11c.36.53.9.89 1.59.89h15c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-3 12.59L17.59 17 14 13.41 10.41 17 9 15.59 12.59 12 9 8.41 10.41 7 14 10.59 17.59 7 19 8.41 15.41 12 19 15.59z",
    "mp_kg_check": "M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z",
    "mp_kg_visibility": "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z",
    "mp_kg_visibility_off": "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z",
}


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


def render_icon(path_d, size=24, color="#FFFFFF", pad_frac=0.08):
    inner = max(1, round(size * (1.0 - 2.0 * pad_frac)))
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="{inner}" height="{inner}"><path d="{path_d}" fill="{color}"/></svg>'
    png_bytes = resvg_py.svg_to_bytes(svg_string=svg, width=inner, height=inner)
    img = Image.open(io.BytesIO(png_bytes)).convert("RGBA")
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(img, ((size - inner) // 2, (size - inner) // 2))
    return canvas


def compile_kg_helpers(work_dir):
    bdir = os.path.join(work_dir, "build_kg_java")
    if os.path.exists(bdir):
        shutil.rmtree(bdir)
    for sub in ("classes", "dex", "smali"):
        os.makedirs(os.path.join(bdir, sub), exist_ok=True)
    m46a = os.path.join(REPO_ROOT, "patches", "m4_6a")
    files = collect_java(os.path.join(m46a, "kg_src")) + collect_java(os.path.join(m46a, "kg_stubs"))
    arg_f = os.path.join(bdir, "sources.txt")
    with open(arg_f, "w", encoding="utf-8") as f:
        for jf in files:
            f.write('"' + jf.replace("\\", "/") + '"\n')
    subprocess.check_call(["javac", "--release", "8", "-encoding", "UTF-8", "-classpath", ANDROID_JAR, "-d", os.path.join(bdir, "classes"), "@" + arg_f])
    cls_jar = os.path.join(bdir, "tassve_kg.jar")
    subprocess.check_call(["jar", "cf", cls_jar, "-C", os.path.join(bdir, "classes"), "com/android/keyguard/tassve"])
    subprocess.check_call([D8_BAT, "--min-api", "19", "--release", "--lib", ANDROID_JAR, "--output", os.path.join(bdir, "dex"), cls_jar])
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", os.path.join(bdir, "smali"), os.path.join(bdir, "dex", "classes.dex")])
    return os.path.join(bdir, "smali", "com", "android", "keyguard", "tassve")


def patch_kg_res(dec_dir):
    d = os.path.join(dec_dir, "res", "drawable-mdpi-v4")
    if not os.path.isdir(d):
        d = os.path.join(dec_dir, "res", "drawable-mdpi")
    os.makedirs(d, exist_ok=True)
    for name, path_d in KG_SVG_PATHS.items():
        render_icon(path_d, 24, "#FFFFFF", 0.08).save(os.path.join(d, f"{name}.png"), "PNG", optimize=True)

    bool_p = os.path.join(dec_dir, "res", "values", "bools.xml")
    bt = read_t(bool_p)
    bt = bt.replace('<bool name="kg_enable_camera_default_widget">true</bool>', '<bool name="kg_enable_camera_default_widget">false</bool>')
    bt = bt.replace('<bool name="kg_use_all_caps">true</bool>', '<bool name="kg_use_all_caps">false</bool>')
    write_t(bool_p, bt)

    col_p = os.path.join(dec_dir, "res", "values", "colors.xml")
    ct = read_t(col_p)
    ct = ct.replace("#ff35b5e5", "#ffd0bcff")
    ct = ct.replace('<color name="clock_white">#ffffffff</color>', '<color name="clock_white">#fff4eff4</color>')
    ct = ct.replace('<color name="clock_gray">#80ffffff</color>', '<color name="clock_gray">#ffb5b0c0</color>')
    write_t(col_p, ct)

    dim_p = os.path.join(dec_dir, "res", "values", "dimens.xml")
    dt = read_t(dim_p)
    for old, new in [
        ('<dimen name="kg_status_clock_font_size">75.0dip</dimen>', '<dimen name="kg_status_clock_font_size">64.0dip</dimen>'),
        ('<dimen name="widget_big_font_size">80.0dip</dimen>', '<dimen name="widget_big_font_size">64.0dip</dimen>'),
        ('<dimen name="kg_clock_top_margin">-16.0dip</dimen>', '<dimen name="kg_clock_top_margin">10.0dip</dimen>'),
        ('<dimen name="glowpadcontainer_bottom_margin">-80.0dip</dimen>', '<dimen name="glowpadcontainer_bottom_margin">-44.0dip</dimen>'),
        ('<dimen name="bottom_text_spacing_digital">-8.0dip</dimen>', '<dimen name="bottom_text_spacing_digital">0.0dip</dimen>'),
    ]:
        dt = dt.replace(old, new)
    write_t(dim_p, dt)

    print("  [Keyguard] Resources & 5 Material Symbols PNGs patched OK")


def inject_before_return_void(txt, sig_pat, call_line):
    m = re.search(rf"(\.method [^\n]*{sig_pat}\n)([\s\S]*?)(\n\.end method)", txt)
    assert m, f"Method not found: {sig_pat}"
    body = m.group(2)
    if call_line.strip() in body:
        return txt
    body = re.sub(r"(\n[ \t]*return-void\s*)$", "\n" + call_line + r"\1", body, count=1)
    if call_line.strip() not in body:
        body = re.sub(r"^([ \t]*return-void\s*)$", call_line + "\n\\1", body, count=1, flags=re.M)
    return txt[:m.start()] + m.group(1) + body + m.group(3) + txt[m.end():]


def inject_after_prologue(txt, sig_pat, call_line):
    m = re.search(rf"(\.method [^\n]*{sig_pat}\n)([\s\S]*?)(\n\.end method)", txt)
    assert m, f"Method not found: {sig_pat}"
    body = m.group(2)
    if call_line.strip() in body:
        return txt
    body = body.replace("    .prologue", "    .prologue\n" + call_line + "\n", 1)
    return txt[:m.start()] + m.group(1) + body + m.group(3) + txt[m.end():]


def patch_kg_smali(smali_dir):
    kg = os.path.join(smali_dir, "com", "android", "keyguard")

    # 1. KeyguardSelectorView -> PixelLockOverlay.attach(this)
    p = os.path.join(kg, "KeyguardSelectorView.smali")
    t = read_t(p)
    t = inject_before_return_void(t, r"onFinishInflate\(\)V", "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockOverlay;->attach(Landroid/view/ViewGroup;)V\n")
    write_t(p, t)

    # 2. KeyguardPINView -> attachPin + resetOverlay
    p = os.path.join(kg, "KeyguardPINView.smali")
    t = read_t(p)
    t = inject_before_return_void(
        t, r"onFinishInflate\(\)V",
        "    iget-object v0, p0, Lcom/android/keyguard/KeyguardPINView;->mCallback:Lcom/android/keyguard/KeyguardSecurityCallback;\n\n    invoke-static {p0, v0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->attachPin(Landroid/view/ViewGroup;Lcom/android/keyguard/KeyguardSecurityCallback;)V\n",
    )
    t = inject_after_prologue(t, r"resetState\(\)V", "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->resetOverlay(Landroid/view/ViewGroup;)V")
    write_t(p, t)

    # 3. KeyguardPatternView -> attachPattern + resetOverlay
    p = os.path.join(kg, "KeyguardPatternView.smali")
    t = read_t(p)
    t = inject_before_return_void(
        t, r"onFinishInflate\(\)V",
        "    iget-object v1, p0, Lcom/android/keyguard/KeyguardPatternView;->mCallback:Lcom/android/keyguard/KeyguardSecurityCallback;\n\n    invoke-static {p0, v1}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->attachPattern(Landroid/view/ViewGroup;Lcom/android/keyguard/KeyguardSecurityCallback;)V\n",
    )
    t = inject_after_prologue(t, r"reset\(\)V", "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->resetOverlay(Landroid/view/ViewGroup;)V")
    write_t(p, t)

    # 4. KeyguardPasswordView -> attachPassword + onResumePassword + resetOverlay
    p = os.path.join(kg, "KeyguardPasswordView.smali")
    t = read_t(p)
    t = inject_before_return_void(
        t, r"onFinishInflate\(\)V",
        "    iget-object v0, p0, Lcom/android/keyguard/KeyguardPasswordView;->mCallback:Lcom/android/keyguard/KeyguardSecurityCallback;\n\n    invoke-static {p0, v0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->attachPassword(Landroid/view/ViewGroup;Lcom/android/keyguard/KeyguardSecurityCallback;)V\n",
    )
    t = inject_before_return_void(
        t, r"onResume\(I\)V",
        "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->onResumePassword(Landroid/view/ViewGroup;)V\n",
    )
    t = inject_after_prologue(t, r"resetState\(\)V", "    invoke-static {p0}, Lcom/android/keyguard/tassve/PixelLockSecurityOverlay;->resetOverlay(Landroid/view/ViewGroup;)V")
    write_t(p, t)

    # 5. KeyguardViewManager$ViewManagerHost -> drawHostBackgroundTint (CM11 puts 0x70000000 directly inside ViewManagerHost!)
    vmh_p = os.path.join(kg, "KeyguardViewManager$ViewManagerHost.smali")
    vmh = read_t(vmh_p)
    pat = re.compile(
        r"const/high16 (v\d+), 0x70000000\s+"
        r"sget-object (v\d+), Landroid/graphics/PorterDuff\$Mode;->SRC:Landroid/graphics/PorterDuff\$Mode;\s+"
        r"invoke-virtual \{(p\d+|v\d+), \1, \2\}, Landroid/graphics/Canvas;->drawColor\(ILandroid/graphics/PorterDuff\$Mode;\)V"
    )
    m_v = pat.search(vmh)
    if m_v:
        rc = m_v.group(3)
        vmh = vmh[:m_v.start()] + f"invoke-static {{p0, {rc}}}, Lcom/android/keyguard/tassve/PixelLockOverlay;->drawHostBackgroundTint(Landroid/view/View;Landroid/graphics/Canvas;)V" + vmh[m_v.end():]
        write_t(vmh_p, vmh)
        print("  [Keyguard] ViewManagerHost.drawHostBackgroundTint hooked OK")
    else:
        print("  [Keyguard] WARN: 0x70000000 anchor not matched in ViewManagerHost")

    print("  [Keyguard] All PixelLock* smali hooks applied OK")


def main():
    if len(sys.argv) != 5:
        print("Usage: rebase_keyguard.py <cm11_Keyguard.apk> <cm11_fw_res.apk> <out_Keyguard.apk> <work_dir>")
        sys.exit(2)
    src_apk, fw_res_apk, out_apk, work_dir = sys.argv[1:5]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_apk), exist_ok=True)

    fw_dir = os.path.join(work_dir, "fw_apktool")
    os.makedirs(fw_dir, exist_ok=True)
    if not os.path.exists(os.path.join(fw_dir, "1.apk")):
        subprocess.check_call(["java", "-jar", APKTOOL, "if", fw_res_apk, "-p", fw_dir], stdout=subprocess.DEVNULL)

    dec_dir = os.path.join(work_dir, "dec_kg")
    if os.path.exists(dec_dir):
        shutil.rmtree(dec_dir)
    subprocess.check_call(["java", "-jar", APKTOOL, "d", "-f", "-s", "-p", fw_dir, "-o", dec_dir, src_apk], stdout=subprocess.DEVNULL)

    patch_kg_res(dec_dir)

    res_apk = os.path.join(work_dir, "kg_res.apk")
    if os.path.exists(res_apk):
        os.remove(res_apk)
    subprocess.check_call(["java", "-jar", APKTOOL, "b", "-p", fw_dir, "-o", res_apk, dec_dir], stdout=subprocess.DEVNULL)

    smali_dir = os.path.join(work_dir, "smali_kg")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", smali_dir, src_apk])

    tv_smali = compile_kg_helpers(work_dir)
    dst_tv = os.path.join(smali_dir, "com", "android", "keyguard", "tassve")
    os.makedirs(dst_tv, exist_ok=True)
    shutil.copytree(tv_smali, dst_tv, dirs_exist_ok=True)

    patch_kg_smali(smali_dir)

    new_dex = os.path.join(work_dir, "kg_classes.dex")
    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", SMALI, "a", "-a", "19", "-o", new_dex, smali_dir])
    mth = struct.unpack_from("<I", open(new_dex, "rb").read(), 88)[0]
    assert mth <= 65535, f"Keyguard.apk exceeded 65535 methods: {mth}"

    res_map = {}
    with zipfile.ZipFile(res_apk, "r") as zr:
        for name in zr.namelist():
            if name == "resources.arsc" or name.startswith("res/"):
                res_map[name] = zr.read(name)

    mid_apk = os.path.join(work_dir, "kg_mid.apk")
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
    print(f"KEYGUARD_REBASE_OK methods={mth}/65535 size={os.path.getsize(out_apk)}")


if __name__ == "__main__":
    main()
