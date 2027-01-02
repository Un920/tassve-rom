#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M4.7D2 Pixel M3 In-Call UI onto CM11 ARMv6 Dialer.apk.
Keeps CM11 RIL/call audio 100% intact. Preserves AndroidManifest.xml & META-INF/*.
"""
import os
import shutil
import struct
import subprocess
import sys

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ARTIFACTS = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts"))
TOOLS = os.path.join(ARTIFACTS, "tools")
ANDROID_JAR = os.path.join(ARTIFACTS, "legacy-sdk", "platforms", "android-19", "android.jar")
D8_BAT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat"
BAKSMALI = os.path.join(TOOLS, "baksmali-3.0.10-fat.jar")
SMALI = os.path.join(TOOLS, "smali-3.0.10-fat.jar")
PATCH_INCALL_PY = os.path.join(REPO_ROOT, "patches", "m4_7d2", "patch_incall_smali.py")
OPT_APK_PY = os.path.join(REPO_ROOT, "patches", "m4_8", "optimize_apk.py")


def collect_java(d):
    out = []
    for dp, _, fns in os.walk(d):
        for fn in sorted(fns):
            if fn.endswith(".java"):
                out.append(os.path.join(dp, fn))
    return out


def main():
    if len(sys.argv) != 4:
        print("Usage: rebase_dialer.py <cm11_Dialer.apk> <out_Dialer.apk> <work_dir>")
        sys.exit(2)
    src_apk, out_apk, work_dir = sys.argv[1:4]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_apk), exist_ok=True)

    smali_dir = os.path.join(work_dir, "smali_dialer")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", smali_dir, src_apk])

    bdir = os.path.join(work_dir, "build_incall")
    if os.path.exists(bdir):
        shutil.rmtree(bdir)
    for sub in ("classes", "dex", "smali"):
        os.makedirs(os.path.join(bdir, sub), exist_ok=True)

    m47d2 = os.path.join(REPO_ROOT, "patches", "m4_7d2")
    files = collect_java(os.path.join(m47d2, "incall_src")) + collect_java(os.path.join(m47d2, "incall_stubs"))
    arg_f = os.path.join(bdir, "sources.txt")
    with open(arg_f, "w", encoding="utf-8") as f:
        for jf in files:
            f.write('"' + jf.replace("\\", "/") + '"\n')
    subprocess.check_call(["javac", "--release", "8", "-encoding", "UTF-8", "-classpath", ANDROID_JAR, "-d", os.path.join(bdir, "classes"), "@" + arg_f])
    cls_jar = os.path.join(bdir, "tassve_incall.jar")
    subprocess.check_call(["jar", "cf", cls_jar, "-C", os.path.join(bdir, "classes"), "com/tassve/incall"])
    subprocess.check_call([D8_BAT, "--min-api", "19", "--release", "--lib", ANDROID_JAR, "--output", os.path.join(bdir, "dex"), cls_jar])
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", os.path.join(bdir, "smali"), os.path.join(bdir, "dex", "classes.dex")])

    dst_tv = os.path.join(smali_dir, "com", "tassve", "incall")
    os.makedirs(dst_tv, exist_ok=True)
    shutil.copytree(os.path.join(bdir, "smali", "com", "tassve", "incall"), dst_tv, dirs_exist_ok=True)

    # Patch InCallActivity/AnswerFragment/CallCardFragment/CallButtonFragment/StatusBarNotifier
    # CM11 uses invoke-virtual (not invoke-direct) for InCallActivity.initializeInCall()V.
    patched_incall = os.path.join(work_dir, "_patch_incall_cm11.py")
    src_py = open(PATCH_INCALL_PY, "r", encoding="utf-8").read().replace(
        'marker="invoke-direct {p0}, Lcom/android/incallui/InCallActivity;->initializeInCall()V"',
        'marker="invoke-virtual {p0}, Lcom/android/incallui/InCallActivity;->initializeInCall()V"',
    ).replace(
        '"setCallState(ILcom/android/services/telephony/common/Call$DisconnectCause;ZLjava/lang/String;Ljava/lang/String;)V"',
        '"setCallState(ILcom/android/services/telephony/common/Call$DisconnectCause;ZLjava/lang/String;Ljava/lang/String;ZI)V"',
    ).replace(
        "invoke-virtual {p1, p2, v1}, Landroid/app/Notification$Builder;->setFullScreenIntent(Landroid/app/PendingIntent;Z)Landroid/app/Notification$Builder;",
        "invoke-virtual {p1, p2, v2}, Landroid/app/Notification$Builder;->setFullScreenIntent(Landroid/app/PendingIntent;Z)Landroid/app/Notification$Builder;",
    ).replace(
        "    iget-object v2, p0, Lcom/android/incallui/StatusBarNotifier;->mContext:Landroid/content/Context;\n"
        "    invoke-static {v2, p3}, Lcom/tassve/incall/TassvePopupBridge;->handleFullScreenIntent(Landroid/content/Context;Lcom/android/services/telephony/common/Call;)Z\n"
        "    move-result v2",
        "    iget-object v3, p0, Lcom/android/incallui/StatusBarNotifier;->mContext:Landroid/content/Context;\n"
        "    invoke-static {v3, p3}, Lcom/tassve/incall/TassvePopupBridge;->handleFullScreenIntent(Landroid/content/Context;Lcom/android/services/telephony/common/Call;)Z\n"
        "    move-result v3\n"
        "    if-nez v3, :tassve_skip_fsi",
    ).replace(
        "    if-nez v2, :tassve_skip_fsi\n",
        "",
    )
    with open(patched_incall, "w", encoding="utf-8") as f:
        f.write(src_py)
    subprocess.check_call([sys.executable, patched_incall, smali_dir])

    new_dex = os.path.join(work_dir, "dialer_classes.dex")
    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", SMALI, "a", "-a", "19", "-o", new_dex, smali_dir])
    mth = struct.unpack_from("<I", open(new_dex, "rb").read(), 88)[0]
    assert mth <= 65535, f"Dialer.apk exceeded 65535 methods: {mth}"

    subprocess.check_call([sys.executable, OPT_APK_PY, src_apk, out_apk, "--dex", new_dex, "--prune-high-dpi"])
    print(f"DIALER_REBASE_OK methods={mth}/65535 size={os.path.getsize(out_apk)}")


if __name__ == "__main__":
    main()
