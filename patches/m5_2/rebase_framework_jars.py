#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M4.6A / M4.7E / M4.7F / M4.7H / fix_volume_ringer onto CM11:
  - framework2.jar (55,361 methods free!): hosts ALL new TassVE framework helpers:
      * com.android.internal.app.PixelAlertSheetHelper*
      * android.view.tassve.{PixelVolumeController*, PixelVolumeIcons, PixelVolumeMotion}
    plus AlertController.installContent()V hook.
  - framework.jar (63,188/65,535 — TIGHT!): ONLY minimal smali hooks (ZERO new classes):
      * InputMethodService.onEvaluateInputViewShown()Z
      * Activity.onCreateThumbnail(Bitmap, Canvas)Z
      * ActivityThread thumbnail size (144x192)
      * VolumePanel hooks -> android.view.tassve.PixelVolumeController (in framework2.jar on BOOTCLASSPATH)
      * AudioService.getActiveStreamType + MAX_STREAM_VOLUME=15
  - android.policy.jar: hosts com.android.internal.policy.impl.PixelPowerBridge* & tassve.PixelPower*
    plus GlobalActions.showDialog + PhoneWindowManager hooks.
"""
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ARTIFACTS = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts"))
TOOLS = os.path.join(ARTIFACTS, "tools")
ANDROID_JAR = os.path.join(ARTIFACTS, "legacy-sdk", "platforms", "android-19", "android.jar")
D8_BAT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat"
BAKSMALI = os.path.join(TOOLS, "baksmali-3.0.10-fat.jar")
SMALI = os.path.join(TOOLS, "smali-3.0.10-fat.jar")


def read_t(p):
    return open(p, "r", encoding="utf-8").read().replace("\r\n", "\n")


def write_t(p, t):
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(t)


def compile_java_to_smali(label, java_files, jar_paths, build_dir):
    if os.path.exists(build_dir):
        shutil.rmtree(build_dir)
    for sub in ("classes", "dex", "smali"):
        os.makedirs(os.path.join(build_dir, sub), exist_ok=True)
    arg_file = os.path.join(build_dir, "sources.txt")
    with open(arg_file, "w", encoding="utf-8") as f:
        for jf in java_files:
            f.write('"' + jf.replace("\\", "/") + '"\n')
    subprocess.check_call(
        ["javac", "--release", "8", "-encoding", "UTF-8", "-classpath", ANDROID_JAR,
         "-d", os.path.join(build_dir, "classes"), "@" + arg_file]
    )
    cls_jar = os.path.join(build_dir, "out.jar")
    cmd = ["jar", "cf", cls_jar]
    for jp in jar_paths:
        cmd += ["-C", os.path.join(build_dir, "classes"), jp]
    subprocess.check_call(cmd)
    subprocess.check_call(
        [D8_BAT, "--min-api", "19", "--release", "--lib", ANDROID_JAR,
         "--output", os.path.join(build_dir, "dex"), cls_jar]
    )
    subprocess.check_call(
        ["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", os.path.join(build_dir, "smali"),
         os.path.join(build_dir, "dex", "classes.dex")]
    )
    print(f"  COMPILED {label} -> smali OK")
    return os.path.join(build_dir, "smali")


def collect_java(root_dir):
    out = []
    for dp, _, fns in os.walk(root_dir):
        for fn in sorted(fns):
            if fn.endswith(".java"):
                out.append(os.path.join(dp, fn))
    return out


def repack_jar(in_jar, new_dex, out_jar, label):
    dex_bytes = open(new_dex, "rb").read()
    mth = struct.unpack_from("<I", dex_bytes, 88)[0]
    fld = struct.unpack_from("<I", dex_bytes, 80)[0]
    print(f"  DEX {label:20s}: methods={mth}/65535 fields={fld}/65535 size={len(dex_bytes)}")
    assert mth <= 65535, f"{label} exceeded 65535 methods: {mth}"
    os.makedirs(os.path.dirname(out_jar), exist_ok=True)
    with zipfile.ZipFile(in_jar, "r") as zin, zipfile.ZipFile(out_jar, "w") as zout:
        seen = set()
        for info in zin.infolist():
            if info.filename in seen:
                continue
            seen.add(info.filename)
            data = dex_bytes if info.filename == "classes.dex" else zin.read(info.filename)
            zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
            zi.compress_type = info.compress_type
            zi.external_attr = info.external_attr
            zi.create_system = info.create_system
            zi.flag_bits = info.flag_bits & ~0x8
            zout.writestr(zi, data)
        if "classes.dex" not in seen:
            zi = zipfile.ZipInfo("classes.dex", date_time=(2027, 1, 2, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, dex_bytes)
    print(f"  REPACK_OK {label} ({os.path.getsize(out_jar)} B)")


def patch_fw2(in_jar, out_jar, work_dir):
    print("=== Rebase framework2.jar (hosting AlertSheet + VolumeController helpers) ===")
    smali_dir = os.path.join(work_dir, "smali_fw2")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", smali_dir, in_jar])

    # 1. Compile PixelAlertSheetHelper.java -> com/android/internal/app/
    bs_src = os.path.join(REPO_ROOT, "patches", "m4_7f", "bottom_sheets", "fw2_src")
    bs_smali = compile_java_to_smali(
        "PixelAlertSheetHelper",
        collect_java(bs_src),
        ["com/android/internal/app"],
        os.path.join(work_dir, "build_bs"),
    )
    dst_app = os.path.join(smali_dir, "com", "android", "internal", "app")
    for fn in os.listdir(os.path.join(bs_smali, "com", "android", "internal", "app")):
        if fn.startswith("PixelAlertSheetHelper"):
            shutil.copy2(os.path.join(bs_smali, "com", "android", "internal", "app", fn), os.path.join(dst_app, fn))

    # 2. Compile PixelVolumeController/Icons/Motion -> android/view/tassve/ (in framework2.jar to spare framework.jar!)
    vol_src = os.path.join(REPO_ROOT, "patches", "m4_7e", "volume_power", "fw_src")
    vol_smali = compile_java_to_smali(
        "PixelVolumeController",
        collect_java(vol_src),
        ["android/view/tassve"],
        os.path.join(work_dir, "build_vol"),
    )
    dst_vol = os.path.join(smali_dir, "android", "view", "tassve")
    os.makedirs(dst_vol, exist_ok=True)
    shutil.copytree(os.path.join(vol_smali, "android", "view", "tassve"), dst_vol, dirs_exist_ok=True)

    # 3. Hook AlertController.installContent()V -> PixelAlertSheetHelper.apply(...)
    subprocess.check_call([sys.executable, os.path.join(REPO_ROOT, "patches", "m4_7f", "bottom_sheets", "patch_fw2_smali.py"), smali_dir])

    new_dex = os.path.join(work_dir, "fw2_classes.dex")
    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", SMALI, "a", "-a", "19", "-o", new_dex, smali_dir])
    repack_jar(in_jar, new_dex, out_jar, "framework2.jar")


def patch_fw(in_jar, out_jar, work_dir):
    print("=== Rebase framework.jar (minimal hooks ONLY — zero new classes!) ===")
    smali_dir = os.path.join(work_dir, "smali_fw")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", smali_dir, in_jar])

    # 1. InputMethodService.onEvaluateInputViewShown()Z
    ims_p = os.path.join(smali_dir, "android", "inputmethodservice", "InputMethodService.smali")
    ims = read_t(ims_p)
    pat_ims = re.compile(r"\.method public onEvaluateInputViewShown\(\)Z.*?^\.end method", re.S | re.M)
    new_ims = """.method public onEvaluateInputViewShown()Z
    .registers 5

    .prologue
    const/4 v1, 0x1

    invoke-virtual {p0}, Landroid/inputmethodservice/InputMethodService;->getResources()Landroid/content/res/Resources;

    move-result-object v2

    invoke-virtual {v2}, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;

    move-result-object v0

    iget v2, v0, Landroid/content/res/Configuration;->keyboard:I

    if-eq v2, v1, :cond_12

    iget v2, v0, Landroid/content/res/Configuration;->hardKeyboardHidden:I

    const/4 v3, 0x2

    if-ne v2, v3, :cond_13

    :cond_12
    :goto_12
    return v1

    :cond_13
    :try_start_ime
    invoke-virtual {p0}, Landroid/inputmethodservice/InputMethodService;->getContentResolver()Landroid/content/ContentResolver;

    move-result-object v2

    const-string v3, "show_ime_with_hard_keyboard"

    invoke-static {v2, v3, v1}, Landroid/provider/Settings$Secure;->getInt(Landroid/content/ContentResolver;Ljava/lang/String;I)I

    move-result v2
    :try_end_ime
    .catch Ljava/lang/Throwable; {:try_start_ime .. :try_end_ime} :catch_ime

    if-eqz v2, :cond_14

    goto :goto_12

    :cond_14
    const/4 v1, 0x0

    goto :goto_12

    :catch_ime
    move-exception v2

    goto :goto_12
.end method"""
    ims, n = pat_ims.subn(new_ims, ims, count=1)
    assert n == 1, "IMS.onEvaluateInputViewShown not found"
    write_t(ims_p, ims)
    print("  [framework.jar] InputMethodService.onEvaluateInputViewShown hooked OK")

    # 2. Activity.onCreateThumbnail(Bitmap, Canvas)Z
    act_p = os.path.join(smali_dir, "android", "app", "Activity.smali")
    act = read_t(act_p)
    pat_act = re.compile(r"\.method public onCreateThumbnail\(Landroid/graphics/Bitmap;Landroid/graphics/Canvas;\)Z.*?^\.end method", re.S | re.M)
    new_act = """.method public onCreateThumbnail(Landroid/graphics/Bitmap;Landroid/graphics/Canvas;)Z
    .registers 11
    .param p1, "outBitmap"    # Landroid/graphics/Bitmap;
    .param p2, "canvas"    # Landroid/graphics/Canvas;

    .prologue
    const/4 v0, 0x0

    if-eqz p1, :cond_ret

    if-nez p2, :cond_start

    :cond_ret
    return v0

    :cond_start
    :try_start_th
    iget-object v1, p0, Landroid/app/Activity;->mWindow:Landroid/view/Window;

    if-eqz v1, :cond_ret

    invoke-virtual {v1}, Landroid/view/Window;->getDecorView()Landroid/view/View;

    move-result-object v1

    if-eqz v1, :cond_ret

    invoke-virtual {v1}, Landroid/view/View;->getWidth()I

    move-result v2

    invoke-virtual {v1}, Landroid/view/View;->getHeight()I

    move-result v3

    if-lez v2, :cond_ret

    if-lez v3, :cond_ret

    const v4, 0xff121116

    invoke-virtual {p1, v4}, Landroid/graphics/Bitmap;->eraseColor(I)V

    invoke-virtual {p2}, Landroid/graphics/Canvas;->save()I

    invoke-virtual {p1}, Landroid/graphics/Bitmap;->getWidth()I

    move-result v4

    int-to-float v4, v4

    int-to-float v2, v2

    div-float/2addr v4, v2

    invoke-virtual {p1}, Landroid/graphics/Bitmap;->getHeight()I

    move-result v5

    int-to-float v5, v5

    int-to-float v3, v3

    div-float/2addr v5, v3

    cmpl-float v6, v4, v5

    if-lez v6, :cond_sc

    move v5, v4

    :cond_sc
    invoke-virtual {p2, v5, v5}, Landroid/graphics/Canvas;->scale(FF)V

    invoke-virtual {v1, p2}, Landroid/view/View;->draw(Landroid/graphics/Canvas;)V

    invoke-virtual {p2}, Landroid/graphics/Canvas;->restore()V
    :try_end_th
    .catch Ljava/lang/Throwable; {:try_start_th .. :try_end_th} :catch_th

    const/4 v0, 0x1

    return v0

    :catch_th
    move-exception v1

    return v0
.end method"""
    act, n = pat_act.subn(new_act, act, count=1)
    assert n == 1, "Activity.onCreateThumbnail not found"
    write_t(act_p, act)
    print("  [framework.jar] Activity.onCreateThumbnail hooked OK")

    # 3. ActivityThread thumbnail size 144x192 (if anchor matches)
    at_p = os.path.join(smali_dir, "android", "app", "ActivityThread.smali")
    at = read_t(at_p)
    old_at = re.compile(
        r"const v\d+, 0x1050001\s+invoke-virtual \{v\d+, v\d+\}, Landroid/content/res/Resources;->getDimensionPixelSize\(I\)I\s+move-result (v\d+)\s+"
        r"iput \1, p0, Landroid/app/ActivityThread;->mThumbnailHeight:I\s+(?:\.line \d+\s+)?"
        r"const v\d+, 0x1050002\s+invoke-virtual \{v\d+, v\d+\}, Landroid/content/res/Resources;->getDimensionPixelSize\(I\)I\s+move-result (v\d+)\s+"
        r"iput \2, p0, Landroid/app/ActivityThread;->mThumbnailWidth:I"
    )
    m_at = old_at.search(at)
    if m_at:
        rh, rw = m_at.group(1), m_at.group(2)
        at = at[:m_at.start()] + (
            f"const/16 {rh}, 0xc0\n\n    iput {rh}, p0, Landroid/app/ActivityThread;->mThumbnailHeight:I\n\n"
            f"    const/16 {rw}, 0x90\n\n    iput {rw}, p0, Landroid/app/ActivityThread;->mThumbnailWidth:I"
        ) + at[m_at.end():]
        write_t(at_p, at)
        print("  [framework.jar] ActivityThread thumbnail size 144x192 OK")
    else:
        print("  [framework.jar] WARN: ActivityThread thumbnail size anchor skipped")

    # 4. VolumePanel hooks -> android.view.tassve.PixelVolumeController (in framework2.jar)
    vp_p = os.path.join(smali_dir, "android", "view", "VolumePanel.smali")
    vp = read_t(vp_p)
    m_show = re.search(
        r"(\.method protected onShowVolumeChanged\(II\)V\s+\.registers \d+\s+\.param p1, \"streamType\"[^\n]*\n\s+\.param p2, \"flags\"[^\n]*\n\s+\.prologue\s*)",
        vp,
    )
    assert m_show, "VolumePanel.onShowVolumeChanged not found"
    vp = vp[:m_show.end()] + (
        "\n    iget-object v0, p0, Landroid/view/VolumePanel;->mContext:Landroid/content/Context;\n\n"
        "    invoke-static {v0, p1, p2}, Landroid/view/tassve/PixelVolumeController;->showVolumeChanged(Landroid/content/Context;II)V\n\n"
        "    and-int/lit8 v0, p2, 0x10\n\n"
        "    if-eqz v0, :cond_vp_ret\n\n"
        "    iget-object v0, p0, Landroid/view/VolumePanel;->mAudioService:Landroid/media/AudioService;\n\n"
        "    invoke-virtual {v0, p1}, Landroid/media/AudioService;->isStreamAffectedByRingerMode(I)Z\n\n"
        "    move-result v0\n\n"
        "    if-eqz v0, :cond_vp_ret\n\n"
        "    iget-object v0, p0, Landroid/view/VolumePanel;->mAudioManager:Landroid/media/AudioManager;\n\n"
        "    invoke-virtual {v0}, Landroid/media/AudioManager;->getRingerMode()I\n\n"
        "    move-result v0\n\n"
        "    const/4 v1, 0x1\n\n"
        "    if-ne v0, v1, :cond_vp_ret\n\n"
        "    const/4 v0, 0x4\n\n"
        "    invoke-virtual {p0, v0}, Landroid/view/VolumePanel;->obtainMessage(I)Landroid/os/Message;\n\n"
        "    move-result-object v0\n\n"
        "    const-wide/16 v1, 0x12c\n\n"
        "    invoke-virtual {p0, v0, v1, v2}, Landroid/view/VolumePanel;->sendMessageDelayed(Landroid/os/Message;J)Z\n\n"
        "    :cond_vp_ret\n"
        "    return-void\n"
    ) + vp[m_show.end():]

    m_mute = re.search(
        r"(\.method protected onMuteChanged\(II\)V\s+\.registers \d+\s+\.param p1, \"streamType\"[^\n]*\n\s+\.param p2, \"flags\"[^\n]*\n\s+\.prologue\s*)",
        vp,
    )
    assert m_mute, "VolumePanel.onMuteChanged not found"
    vp = vp[:m_mute.end()] + (
        "\n    iget-object v0, p0, Landroid/view/VolumePanel;->mContext:Landroid/content/Context;\n\n"
        "    invoke-static {v0, p1, p2}, Landroid/view/tassve/PixelVolumeController;->onMuteChanged(Landroid/content/Context;II)V\n"
    ) + vp[m_mute.end():]

    # Hook MSG_RINGER_MODE_CHANGED (case 6 in handleMessage packed-switch)
    hm_m = re.search(r"\.method public handleMessage\(Landroid/os/Message;\)V[\s\S]*?\.end method", vp)
    assert hm_m, "VolumePanel.handleMessage not found"
    hm = hm_m.group(0)
    # In CM11 packed-switch: case 0,1,2,3,4,5,6 -> 7th entry (index 6)
    sw_m = re.search(r"\.packed-switch 0x0\s+((?::pswitch_[0-9a-z_]+\s+)+)\.end packed-switch", hm)
    assert sw_m, "VolumePanel handleMessage packed-switch not found"
    labels = re.findall(r":pswitch_[0-9a-z_]+", sw_m.group(1))
    rm_label = labels[6]
    assert rm_label + "\n" in hm, f"Label {rm_label} not found in handleMessage"
    hm_new = hm.replace(
        rm_label + "\n",
        rm_label + "\n    iget-object v0, p0, Landroid/view/VolumePanel;->mContext:Landroid/content/Context;\n\n"
        "    invoke-static {v0}, Landroid/view/tassve/PixelVolumeController;->onRingerModeChanged(Landroid/content/Context;)V\n\n",
        1,
    )
    vp = vp[:hm_m.start()] + hm_new + vp[hm_m.end():]

    m_safe = re.search(
        r"(\.method protected onDisplaySafeVolumeWarning\(I\)V\s+\.registers \d+\s+\.param p1, \"flags\"[^\n]*\n\s+\.prologue\s*)",
        vp,
    )
    assert m_safe, "VolumePanel.onDisplaySafeVolumeWarning not found"
    vp = vp[:m_safe.end()] + (
        "\n    iget-object v0, p0, Landroid/view/VolumePanel;->mContext:Landroid/content/Context;\n\n"
        "    iget-object v1, p0, Landroid/view/VolumePanel;->mAudioManager:Landroid/media/AudioManager;\n\n"
        "    invoke-static {v0, v1, p1}, Landroid/view/tassve/PixelVolumeController;->showSafeVolumeWarning(Landroid/content/Context;Landroid/media/AudioManager;I)V\n\n"
        "    return-void\n"
    ) + vp[m_safe.end():]
    write_t(vp_p, vp)
    print(f"  [framework.jar] VolumePanel hooked OK (MSG_RINGER_MODE_CHANGED={rm_label})")

    # 5. AudioService: getActiveStreamType default STREAM_RING -> getDefaultVolumeStream + MAX_STREAM_VOLUME=15
    aud_p = os.path.join(smali_dir, "android", "media", "AudioService.smali")
    aud = read_t(aud_p)
    # Find array label for MAX_STREAM_VOLUME
    msv_m = re.search(r"fill-array-data v0, (:array_[0-9a-fA-F]+)\s+sput-object v0, Landroid/media/AudioService;->MAX_STREAM_VOLUME", aud)
    if msv_m:
        arr_lbl = msv_m.group(1)
        arr_pat = re.compile(rf"({re.escape(arr_lbl)}\s+\.array-data 4\s+)([\s\S]*?)(\s*\.end array-data)")
        am = arr_pat.search(aud)
        if am:
            vals = re.findall(r"0x[0-9a-fA-F]+", am.group(2))
            new_vals = "\n".join("        0xf" for _ in vals)
            aud = aud[:am.start()] + am.group(1) + new_vals + am.group(3) + aud[am.end():]
            print(f"  [framework.jar] AudioService.MAX_STREAM_VOLUME set to 15 ({len(vals)} streams)")

    m_gas = re.search(r"\.method private getActiveStreamType\(I\)I[\s\S]*?\.end method", aud)
    assert m_gas, "AudioService.getActiveStreamType not found"
    gas = m_gas.group(0)
    # Replace final fallback `move p1, v1` (where v1 == 2 / STREAM_RING) or `const/4 p1, 0x2`
    if re.search(r":cond_[0-9a-z_]+\s+const/4 p1, 0x2\s+goto :goto_19", gas):
        gas_new = re.sub(
            r"(:cond_[0-9a-z_]+)\s+const/4 p1, 0x2(\s+goto :goto_19)",
            r"\1\n    iget-object v0, p0, Landroid/media/AudioService;->mContext:Landroid/content/Context;\n\n"
            r"    invoke-static {v0}, Landroid/view/tassve/PixelVolumeController;->getDefaultVolumeStream(Landroid/content/Context;)I\n\n"
            r"    move-result p1\2",
            gas,
            count=1,
        )
    else:
        gas_new = re.sub(
            r"(:cond_[0-9a-z_]+)\s+move p1, v1(\s+(?:\.line \d+\s+)?goto :goto_19)",
            r"\1\n    iget-object v0, p0, Landroid/media/AudioService;->mContext:Landroid/content/Context;\n\n"
            r"    invoke-static {v0}, Landroid/view/tassve/PixelVolumeController;->getDefaultVolumeStream(Landroid/content/Context;)I\n\n"
            r"    move-result p1\2",
            gas,
            count=1,
        )
    assert gas_new != gas, "AudioService.getActiveStreamType fallback anchor not matched"
    aud = aud[:m_gas.start()] + gas_new + aud[m_gas.end():]
    write_t(aud_p, aud)
    print("  [framework.jar] AudioService.getActiveStreamType hooked OK")

    new_dex = os.path.join(work_dir, "fw_classes.dex")
    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", SMALI, "a", "-a", "19", "-o", new_dex, smali_dir])
    repack_jar(in_jar, new_dex, out_jar, "framework.jar")


def patch_policy(in_jar, out_jar, work_dir):
    print("=== Rebase android.policy.jar (PixelPowerMenu + lockscreen volume key) ===")
    smali_dir = os.path.join(work_dir, "smali_policy")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", smali_dir, in_jar])

    vp_dir = os.path.join(REPO_ROOT, "patches", "m4_7e", "volume_power")
    pol_files = collect_java(os.path.join(vp_dir, "policy_src")) + collect_java(os.path.join(vp_dir, "policy_stubs"))
    pol_smali = compile_java_to_smali(
        "PixelPowerMenu",
        pol_files,
        [
            "com/android/internal/policy/impl/PixelPowerBridge.class",
            "com/android/internal/policy/impl/PixelPowerBridge$1.class",
            "com/android/internal/policy/impl/PixelPowerBridge$1$1.class",
            "com/android/internal/policy/impl/tassve",
        ],
        os.path.join(work_dir, "build_policy"),
    )
    dst_pkg = os.path.join(smali_dir, "com", "android", "internal", "policy", "impl")
    dst_tv = os.path.join(dst_pkg, "tassve")
    os.makedirs(dst_tv, exist_ok=True)
    for fn in os.listdir(os.path.join(pol_smali, "com", "android", "internal", "policy", "impl")):
        if fn.startswith("PixelPowerBridge"):
            shutil.copy2(os.path.join(pol_smali, "com", "android", "internal", "policy", "impl", fn), os.path.join(dst_pkg, fn))
    shutil.copytree(os.path.join(pol_smali, "com", "android", "internal", "policy", "impl", "tassve"), dst_tv, dirs_exist_ok=True)

    # 1. GlobalActions.showDialog(ZZ)V
    ga_p = os.path.join(dst_pkg, "GlobalActions.smali")
    ga = read_t(ga_p)
    m_show = re.search(
        r"(\.method public showDialog\(ZZ\)V\s+\.registers )(\d+)(\s+\.param p1, \"keyguardLocked\"[^\n]*\n\s+\.param p2, \"isDeviceProvisioned\"[^\n]*\n\s+\.prologue\s*)",
        ga,
    )
    if not m_show:
        m_show = re.search(
            r"(\.method public showDialog\(ZZ\)V\s+\.registers )(\d+)(\s+\.param p1, [^\n]*\n\s+\.param p2, [^\n]*\n\s+\.prologue\s*)",
            ga,
        )
    assert m_show, "GlobalActions.showDialog(ZZ)V not found"
    regs = max(int(m_show.group(2)), 5)
    inject = (
        "\n    iget-object v0, p0, Lcom/android/internal/policy/impl/GlobalActions;->mContext:Landroid/content/Context;\n\n"
        "    iget-object v1, p0, Lcom/android/internal/policy/impl/GlobalActions;->mWindowManagerFuncs:Landroid/view/WindowManagerPolicy$WindowManagerFuncs;\n\n"
        "    invoke-static {v0, v1, p1, p2}, Lcom/android/internal/policy/impl/tassve/PixelPowerMenu;->show(Landroid/content/Context;Landroid/view/WindowManagerPolicy$WindowManagerFuncs;ZZ)V\n\n"
        "    return-void\n"
    )
    ga = ga[:m_show.start()] + m_show.group(1) + str(regs) + m_show.group(3) + inject + ga[m_show.end():]
    write_t(ga_p, ga)
    print(f"  [android.policy.jar] GlobalActions.showDialog hooked OK (regs={regs})")

    # Neutralize GlobalActions inner receiver/listener/observer subclasses (detect dynamically by method signature!)
    neutralized = 0
    for fn in sorted(os.listdir(dst_pkg)):
        if not (fn.startswith("GlobalActions$") and fn.endswith(".smali")):
            continue
        sp = os.path.join(dst_pkg, fn)
        st = read_t(sp)
        changed = False
        for sig in [
            r"(\.method public onServiceStateChanged\(Landroid/telephony/ServiceState;\)V\s+\.registers \d+\s+\.param p1[^\n]*\n\s+\.prologue\s*)",
            r"(\.method public onReceive\(Landroid/content/Context;Landroid/content/Intent;\)V\s+\.registers \d+\s+\.param p1[^\n]*\n\s+\.param p2[^\n]*\n\s+\.prologue\s*)",
            r"(\.method public onChange\(Z\)V\s+\.registers \d+\s+\.param p1[^\n]*\n\s+\.prologue\s*)",
        ]:
            sm = re.search(sig, st)
            if sm and ("mAirplaneModeOn" in st or "mAdapter" in st or "mAirplaneState" in st):
                st = st[:sm.end()] + "\n    return-void\n" + st[sm.end():]
                changed = True
                neutralized += 1
        if changed:
            write_t(sp, st)
    print(f"  [android.policy.jar] Neutralized {neutralized} legacy GlobalActions listeners")

    # 2. PhoneWindowManager: attachPolicy in init()
    pwm_p = os.path.join(dst_pkg, "PhoneWindowManager.smali")
    pwm = read_t(pwm_p)
    m_init = re.search(
        r"(iget-object v\d+, p0, Lcom/android/internal/policy/impl/PhoneWindowManager;->mMultiuserReceiver:Landroid/content/BroadcastReceiver;\s+"
        r"invoke-virtual \{p1, v\d+, v\d+\}, Landroid/content/Context;->registerReceiver\(Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;\)Landroid/content/Intent;)",
        pwm,
    )
    if m_init:
        pwm = pwm[:m_init.end()] + "\n\n    invoke-static {p0, p1}, Lcom/android/internal/policy/impl/PixelPowerBridge;->attachPolicy(Lcom/android/internal/policy/impl/PhoneWindowManager;Landroid/content/Context;)V" + pwm[m_init.end():]
        print("  [android.policy.jar] PhoneWindowManager.init -> attachPolicy hooked OK")
    else:
        print("  [android.policy.jar] WARN: mMultiuserReceiver anchor not found in PhoneWindowManager.init")

    # Lockscreen volume key hook in interceptKeyBeforeQueueing (flexible register match)
    m_kg = re.search(
        r"(invoke-virtual/range \{p0 \.\. p0\}, Lcom/android/internal/policy/impl/PhoneWindowManager;->isMusicActive\(\)Z\s+"
        r"move-result (v\d+)\s+"
        r"if-eqz \2, (:cond_[0-9a-z_]+)\s+)",
        pwm,
    )
    if m_kg:
        rv, lbl = m_kg.group(2), m_kg.group(3)
        # Find action flags register (`and-int/lit8 vX, vX, -0x2`) nearby to skip safely
        tail = pwm[m_kg.start():m_kg.start() + 1200]
        if "handleKeyguardVolumeKey" not in tail:
            # Find keyCode register in interceptKeyBeforeQueueing header (`invoke-virtual/range {p1 .. p1}, Landroid/view/KeyEvent;->getKeyCode()I`)
            pwm_inject = (
                f"invoke-virtual/range {{p0 .. p0}}, Lcom/android/internal/policy/impl/PhoneWindowManager;->isMusicActive()Z\n\n"
                f"    move-result {rv}\n\n"
                f"    if-nez {rv}, :cond_kg_music_ok\n\n"
                f"    if-eqz p3, {lbl}\n\n"
                f"    invoke-direct/range {{p0 .. p0}}, Lcom/android/internal/policy/impl/PhoneWindowManager;->keyguardIsShowingTq()Z\n\n"
                f"    move-result {rv}\n\n"
                f"    if-eqz {rv}, {lbl}\n\n"
                f"    :cond_kg_music_ok\n"
            )
            # Only hook full key forwarding if we know exact keyCode/result regs (otherwise keep safe)
            kc_m = re.search(r"invoke-virtual/range \{p1 \.\. p1\}, Landroid/view/KeyEvent;->getKeyCode\(\)I\s+move-result (v\d+)", pwm[:m_kg.start()][-4000:])
            res_m = re.search(r"and-int/lit8 (v\d+), \1, -0x2", pwm[m_kg.end():m_kg.end() + 800])
            if kc_m and res_m:
                rkc, rres = kc_m.group(1), res_m.group(1)
                pwm_inject = (
                    f"invoke-virtual/range {{p0 .. p0}}, Lcom/android/internal/policy/impl/PhoneWindowManager;->isMusicActive()Z\n\n"
                    f"    move-result {rv}\n\n"
                    f"    if-nez {rv}, :cond_kg_music_ok\n\n"
                    f"    if-eqz p3, {lbl}\n\n"
                    f"    invoke-direct/range {{p0 .. p0}}, Lcom/android/internal/policy/impl/PhoneWindowManager;->keyguardIsShowingTq()Z\n\n"
                    f"    move-result {rv}\n\n"
                    f"    if-eqz {rv}, {lbl}\n\n"
                    f"    move-object/from16 v0, p0\n\n"
                    f"    iget-object {rv}, v0, Lcom/android/internal/policy/impl/PhoneWindowManager;->mContext:Landroid/content/Context;\n\n"
                    f"    invoke-static {{v0, {rv}, {rkc}}}, Lcom/android/internal/policy/impl/PixelPowerBridge;->handleKeyguardVolumeKey(Lcom/android/internal/policy/impl/PhoneWindowManager;Landroid/content/Context;I)V\n\n"
                    f"    and-int/lit8 {rres}, {rres}, -0x2\n\n"
                    f"    goto/16 :goto_7\n\n"
                    f"    :cond_kg_music_ok\n"
                )
                print(f"  [android.policy.jar] PhoneWindowManager lockscreen vol hook OK (rv={rv} kc={rkc} res={rres})")
            pwm = pwm[:m_kg.start()] + pwm_inject + pwm[m_kg.end():]
    else:
        print("  [android.policy.jar] WARN: isMusicActive() volume anchor not matched (skipped)")
    write_t(pwm_p, pwm)

    new_dex = os.path.join(work_dir, "policy_classes.dex")
    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", SMALI, "a", "-a", "19", "-o", new_dex, smali_dir])
    repack_jar(in_jar, new_dex, out_jar, "android.policy.jar")


def main():
    if len(sys.argv) != 4:
        print("Usage: rebase_framework_jars.py <cm11_fw_dir> <out_fw_dir> <work_dir>")
        sys.exit(2)
    cm_fw, out_fw, work_dir = sys.argv[1:4]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(out_fw, exist_ok=True)
    patch_fw2(os.path.join(cm_fw, "framework2.jar"), os.path.join(out_fw, "framework2.jar"), work_dir)
    patch_fw(os.path.join(cm_fw, "framework.jar"), os.path.join(out_fw, "framework.jar"), work_dir)
    patch_policy(os.path.join(cm_fw, "android.policy.jar"), os.path.join(out_fw, "android.policy.jar"), work_dir)
    print("FRAMEWORK_JARS_REBASE_OK")


if __name__ == "__main__":
    main()
