#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M3.4a / M4.6A / M4.7A / M4.7J / fix_lockscreen / fix_recents
onto CM11 ARMv6 services.jar.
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


def collect_java(d):
    out = []
    for dp, _, fns in os.walk(d):
        for fn in sorted(fns):
            if fn.endswith(".java"):
                out.append(os.path.join(dp, fn))
    return out


def compile_services_helpers(work_dir):
    bdir = os.path.join(work_dir, "build_svc")
    if os.path.exists(bdir):
        shutil.rmtree(bdir)
    for sub in ("classes", "dex", "smali"):
        os.makedirs(os.path.join(bdir, sub), exist_ok=True)
    m47a = os.path.join(REPO_ROOT, "patches", "m4_7a")
    files = collect_java(os.path.join(m47a, "services_src")) + collect_java(os.path.join(m47a, "services_stubs"))
    arg_f = os.path.join(bdir, "sources.txt")
    with open(arg_f, "w", encoding="utf-8") as f:
        for jf in files:
            f.write('"' + jf.replace("\\", "/") + '"\n')
    subprocess.check_call(["javac", "--release", "8", "-encoding", "UTF-8", "-classpath", ANDROID_JAR, "-d", os.path.join(bdir, "classes"), "@" + arg_f])
    wm_classes = []
    for dp, _, fns in os.walk(os.path.join(bdir, "classes", "com", "android", "server", "wm")):
        for fn in fns:
            if fn.endswith(".class"):
                wm_classes.append(os.path.join(dp, fn))
    subprocess.check_call([D8_BAT, "--min-api", "19", "--release", "--lib", ANDROID_JAR, "--output", os.path.join(bdir, "dex")] + wm_classes)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", os.path.join(bdir, "smali"), os.path.join(bdir, "dex", "classes.dex")])
    return os.path.join(bdir, "smali", "com", "android", "server", "wm")


def patch_process_list_and_ams(smali_dir):
    pl_p = os.path.join(smali_dir, "com", "android", "server", "am", "ProcessList.smali")
    pl = read_t(pl_p)
    # OomTable: replace mOomMinFreeLow array ([8,12,16,24,28,32] -> [8,12,16,20,24,32] MB)
    pl = pl.replace(
        "        0x2000\n        0x3000\n        0x4000\n        0x6000\n        0x7000\n        0x8000",
        "        0x2000\n        0x3000\n        0x4000\n        0x5000\n        0x6000\n        0x8000",
        1,
    )
    pl = pl.replace("const-wide/16 v22, 0x12c", "const-wide/16 v22, 0x15e", 1)
    # ProcessCaps (CM11 initializes MAX_CACHED_APPS dynamically from ro.sys.fw.bg_apps_limit)
    pl = pl.replace(".field static final MAX_EMPTY_TIME:J = 0x1b7740L", ".field static final MAX_EMPTY_TIME:J = 0x493e0L")
    pl = pl.replace(".field static final TRIM_CRITICAL_THRESHOLD:I = 0x3", ".field static final TRIM_CRITICAL_THRESHOLD:I = 0x1")
    pl = pl.replace(".field static final TRIM_LOW_THRESHOLD:I = 0x5", ".field static final TRIM_LOW_THRESHOLD:I = 0x2")
    write_t(pl_p, pl)
    print("  [services.jar] ProcessList OomTable/ProcessCaps patched OK")

    ams_p = os.path.join(smali_dir, "com", "android", "server", "am", "ActivityManagerService.smali")
    ams = read_t(ams_p)
    ams = ams.replace("const-wide/32 v9, 0x1b7740", "const-wide/32 v9, 0x493e0")
    # Limit default mProcessLimit to 6
    ams = re.sub(
        r"(const/16 v0, )0x18(\s+iput v0, p0, Lcom/android/server/am/ActivityManagerService;->mProcessLimit:I)",
        r"\g<1>0x6\2",
        ams,
        count=1,
    )
    # sendPendingThumbnail: validate + persist + notify SystemUI
    m_spt = re.search(r"\.method public sendPendingThumbnail\(Lcom/android/server/am/ActivityRecord;Ljava/lang/CharSequence;Landroid/graphics/Bitmap;\)V[\s\S]*?\.end method", ams)
    if m_spt:
        spt = m_spt.group(0)
        # Try matching `:cond_X\n    if-nez p3, :cond_Y`
        m_cond = re.search(r"(:cond_[0-9a-z_]+\s+)(if-nez p3, :cond_[0-9a-z_]+)", spt)
        if m_cond:
            inject = (
                "if-eqz p3, :cond_tassve_save_done\n\n"
                "    invoke-static {p3}, Lcom/android/server/wm/PixelScreenshotHelper;->isValidThumbnail(Landroid/graphics/Bitmap;)Z\n\n"
                "    move-result v7\n\n"
                "    if-nez v7, :cond_tassve_valid_th\n\n"
                "    const/4 p3, 0x0\n\n"
                "    goto :cond_tassve_save_done\n\n"
                "    :cond_tassve_valid_th\n"
                "    invoke-virtual {p1, p3, p4}, Lcom/android/server/am/ActivityRecord;->updateThumbnail(Landroid/graphics/Bitmap;Ljava/lang/CharSequence;)V\n\n"
                "    iget-object v7, p1, Lcom/android/server/am/ActivityRecord;->task:Lcom/android/server/am/TaskRecord;\n\n"
                "    if-eqz v7, :cond_tassve_save_done\n\n"
                "    iput-object p3, v7, Lcom/android/server/am/TaskRecord;->lastThumbnail:Landroid/graphics/Bitmap;\n\n"
                "    iget-object v8, p0, Lcom/android/server/am/ActivityManagerService;->mHandler:Landroid/os/Handler;\n\n"
                "    iget-object v6, p0, Lcom/android/server/am/ActivityManagerService;->mContext:Landroid/content/Context;\n\n"
                "    iget v7, v7, Lcom/android/server/am/TaskRecord;->taskId:I\n\n"
                "    invoke-static {v8, v6, v7}, Lcom/android/server/wm/PixelScreenshotHelper;->notifyThumbnailUpdated(Landroid/os/Handler;Landroid/content/Context;I)V\n\n"
                "    :cond_tassve_save_done\n    "
            )
            spt_new = spt[:m_cond.start()] + m_cond.group(1) + inject + m_cond.group(2) + spt[m_cond.end():]
            ams = ams[:m_spt.start()] + spt_new + ams[m_spt.end():]
            print("  [services.jar] AMS.sendPendingThumbnail hooked OK")
    write_t(ams_p, ams)


def patch_atlas_and_print(smali_dir):
    aa_p = os.path.join(smali_dir, "com", "android", "server", "AssetAtlasService.smali")
    aa = read_t(aa_p)
    old_aa = (
        "    iput-object p1, p0, Lcom/android/server/AssetAtlasService;->mContext:Landroid/content/Context;\n\n"
        "    .line 133\n"
        "    invoke-static {p1}, Lcom/android/server/AssetAtlasService;->queryVersionName(Landroid/content/Context;)Ljava/lang/String;"
    )
    if re.search(r"iput-object p1, p0, Lcom/android/server/AssetAtlasService;->mContext:Landroid/content/Context;\s+(?:\.line \d+\s+)?invoke-static \{p1\}, Lcom/android/server/AssetAtlasService;->queryVersionName", aa):
        aa = re.sub(
            r"(iput-object p1, p0, Lcom/android/server/AssetAtlasService;->mContext:Landroid/content/Context;\s+)",
            r"\1invoke-static {}, Landroid/app/ActivityManager;->isLowRamDeviceStatic()Z\n\n"
            r"    move-result v7\n\n"
            r"    if-eqz v7, :cond_tassve_atlas_run\n\n"
            r"    const/4 v7, 0x0\n\n"
            r"    iput-object v7, p0, Lcom/android/server/AssetAtlasService;->mVersionName:Ljava/lang/String;\n\n"
            r"    return-void\n\n"
            r"    :cond_tassve_atlas_run\n    ",
            aa,
            count=1,
        )
        write_t(aa_p, aa)
        print("  [services.jar] AssetAtlasService low_ram skip OK")

    pm_p = os.path.join(smali_dir, "com", "android", "server", "print", "PrintManagerService.smali")
    if os.path.exists(pm_p):
        pm = read_t(pm_p)
        m_pm = re.search(r"\.method public systemRuning\(\)V\s+\.registers \d+\s+\.prologue\s*", pm)
        if m_pm:
            pm = pm[:m_pm.start()] + (
                ".method public systemRuning()V\n"
                "    .registers 6\n\n"
                "    .prologue\n"
                "    iget-object v0, p0, Lcom/android/server/print/PrintManagerService;->mContext:Landroid/content/Context;\n\n"
                "    invoke-virtual {v0}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;\n\n"
                "    move-result-object v0\n\n"
                "    new-instance v1, Landroid/content/Intent;\n\n"
                "    invoke-direct {v1}, Landroid/content/Intent;-><init>()V\n\n"
                "    new-instance v2, Landroid/content/ComponentName;\n\n"
                '    const-string v3, "com.android.printspooler"\n\n'
                '    const-string v4, "com.android.printspooler.PrintSpoolerService"\n\n'
                "    invoke-direct {v2, v3, v4}, Landroid/content/ComponentName;-><init>(Ljava/lang/String;Ljava/lang/String;)V\n\n"
                "    invoke-virtual {v1, v2}, Landroid/content/Intent;->setComponent(Landroid/content/ComponentName;)Landroid/content/Intent;\n\n"
                "    const/4 v2, 0x0\n\n"
                "    invoke-virtual {v0, v1, v2}, Landroid/content/pm/PackageManager;->resolveService(Landroid/content/Intent;I)Landroid/content/pm/ResolveInfo;\n\n"
                "    move-result-object v0\n\n"
                "    if-nez v0, :cond_tassve_print_ok\n\n"
                "    return-void\n\n"
                "    :cond_tassve_print_ok\n    "
            ) + pm[m_pm.end():]
            write_t(pm_p, pm)
            print("  [services.jar] PrintManagerService guard OK")

    rps_p = os.path.join(smali_dir, "com", "android", "server", "print", "RemotePrintSpooler.smali")
    if os.path.exists(rps_p):
        rps = read_t(rps_p)
        m_rps = re.search(r"(invoke-virtual \{v6, v7, v8, v10, v9\}, Landroid/content/Context;->bindServiceAsUser\(Landroid/content/Intent;Landroid/content/ServiceConnection;ILandroid/os/UserHandle;\)Z\s+)", rps)
        if m_rps:
            rps = rps[:m_rps.end()] + (
                "move-result v6\n\n"
                "    if-nez v6, :cond_tassve_bound\n\n"
                "    new-instance v6, Ljava/util/concurrent/TimeoutException;\n\n"
                '    const-string v7, "Cannot get spooler!"\n\n'
                "    invoke-direct {v6, v7}, Ljava/util/concurrent/TimeoutException;-><init>(Ljava/lang/String;)V\n\n"
                "    throw v6\n\n"
                "    :cond_tassve_bound\n    "
            ) + rps[m_rps.end():]
            write_t(rps_p, rps)
            print("  [services.jar] RemotePrintSpooler fast-fail OK")


def patch_wm_and_recents(smali_dir):
    # 1. WindowManagerService.screenshot -> PixelScreenshotHelper.screenshot
    wms_p = os.path.join(smali_dir, "com", "android", "server", "wm", "WindowManagerService.smali")
    wms = read_t(wms_p)
    m_sc = re.search(r"invoke-static \{([^}]+)\}, Landroid/view/SurfaceControl;->screenshot\(IIII\)Landroid/graphics/Bitmap;", wms)
    assert m_sc, "WMS SurfaceControl.screenshot(IIII) not found"
    wms = wms[:m_sc.start()] + f"invoke-static {{{m_sc.group(1)}}}, Lcom/android/server/wm/PixelScreenshotHelper;->screenshot(IIII)Landroid/graphics/Bitmap;" + wms[m_sc.end():]
    write_t(wms_p, wms)
    print("  [services.jar] WMS.screenshot -> PixelScreenshotHelper OK")

    # 2. AppTransition: createScaleUpAnimationLocked + loadAnimation
    at_p = os.path.join(smali_dir, "com", "android", "server", "wm", "AppTransition.smali")
    at = read_t(at_p)
    m_su = re.search(
        r"(move/from16 v0, p3\s+move/from16 v1, p4\s+move/from16 v2, p3\s+move/from16 v3, p4\s+invoke-virtual \{(v\d+), v0, v1, v2, v3\}, Landroid/view/animation/Animation;->initialize\(IIII\)V)",
        at,
    )
    if m_su:
        reg_a = m_su.group(2)
        at = at[:m_su.start()] + f"move/from16 v0, p2\n\n    invoke-static {{{reg_a}, v0}}, Lcom/android/server/wm/PixelTransitions;->tuneScaleUp(Landroid/view/animation/Animation;Z)V\n\n    " + m_su.group(1) + at[m_su.end():]
        print("  [services.jar] AppTransition.createScaleUpAnimationLocked hooked OK")
    m_la = re.search(r"\.method loadAnimation\(Landroid/view/WindowManager\$LayoutParams;IZII\)Landroid/view/animation/Animation;[\s\S]*?\.end method", at)
    if m_la:
        la = m_la.group(0)
        m_gt = re.search(r"(:goto_3e\s+)(if-eqz v\d+, :cond_[0-9a-z_]+)", la)
        if m_gt:
            la_new = la[:m_gt.start()] + (
                ":goto_3e\n"
                "    invoke-static {p2, p3}, Lcom/android/server/wm/PixelTransitions;->getForTransit(IZ)Landroid/view/animation/Animation;\n\n"
                "    move-result-object v6\n\n"
                "    if-eqz v6, :cond_tassve_xml\n\n"
                "    goto :goto_12\n\n"
                "    :cond_tassve_xml\n    "
            ) + m_gt.group(2) + la[m_gt.end():]
            at = at[:m_la.start()] + la_new + at[m_la.end():]
            print("  [services.jar] AppTransition.loadAnimation hooked OK")
    write_t(at_p, at)

    # 3. ActivityStack.startPausingLocked + TaskRecord.getTaskTopThumbnailLocked
    as_p = os.path.join(smali_dir, "com", "android", "server", "am", "ActivityStack.smali")
    ast = read_t(as_p)
    m_as = re.search(
        r"(invoke-virtual \{p0, (v\d+)\}, Lcom/android/server/am/ActivityStack;->screenshotActivities\(Lcom/android/server/am/ActivityRecord;\)Landroid/graphics/Bitmap;\s+move-result-object (v\d+)\s+invoke-virtual \{\2, \3, v\d+\}, Lcom/android/server/am/ActivityRecord;->updateThumbnail\(Landroid/graphics/Bitmap;Ljava/lang/CharSequence;\)V)",
        ast,
    )
    if m_as:
        rr, rb = m_as.group(2), m_as.group(3)
        ast = ast[:m_as.end()] + (
            f"\n\n    if-nez {rb}, :cond_tassve_th_ok\n\n"
            f"    :try_start_tassve_th\n"
            f"    iget-object {rb}, {rr}, Lcom/android/server/am/ActivityRecord;->app:Lcom/android/server/am/ProcessRecord;\n\n"
            f"    if-eqz {rb}, :cond_tassve_th_ok\n\n"
            f"    iget-object {rb}, {rb}, Lcom/android/server/am/ProcessRecord;->thread:Landroid/app/IApplicationThread;\n\n"
            f"    if-eqz {rb}, :cond_tassve_th_ok\n\n"
            f"    iget-object v6, {rr}, Lcom/android/server/am/ActivityRecord;->appToken:Landroid/view/IApplicationToken$Stub;\n\n"
            f"    invoke-interface {{{rb}, v6}}, Landroid/app/IApplicationThread;->requestThumbnail(Landroid/os/IBinder;)V\n"
            f"    :try_end_tassve_th\n"
            f"    .catch Ljava/lang/Throwable; {{:try_start_tassve_th .. :try_end_tassve_th}} :catch_tassve_th\n\n"
            f"    goto :goto_tassve_th_ok\n\n"
            f"    :catch_tassve_th\n"
            f"    move-exception {rb}\n\n"
            f"    :goto_tassve_th_ok\n"
            f"    :cond_tassve_th_ok"
        ) + ast[m_as.end():]
        write_t(as_p, ast)
        print("  [services.jar] ActivityStack.startPausingLocked fallback OK")

    tr_p = os.path.join(smali_dir, "com", "android", "server", "am", "TaskRecord.smali")
    tr = read_t(tr_p)
    m_tr = re.search(
        r"(iget-object v2, p0, Lcom/android/server/am/TaskRecord;->stack:Lcom/android/server/am/ActivityStack;\s+"
        r"invoke-virtual \{v2, v1\}, Lcom/android/server/am/ActivityStack;->screenshotActivities\(Lcom/android/server/am/ActivityRecord;\)Landroid/graphics/Bitmap;\s+"
        r"move-result-object v2\s+(?:\.line \d+\s+)?:goto_10\s+return-object v2)",
        tr,
    )
    if m_tr:
        tr = tr[:m_tr.start()] + (
            "iget-object v2, p0, Lcom/android/server/am/TaskRecord;->stack:Lcom/android/server/am/ActivityStack;\n\n"
            "    invoke-virtual {v2, v1}, Lcom/android/server/am/ActivityStack;->screenshotActivities(Lcom/android/server/am/ActivityRecord;)Landroid/graphics/Bitmap;\n\n"
            "    move-result-object v2\n\n"
            "    if-nez v2, :cond_tassve_fb_end\n\n"
            "    :try_start_tassve_fb\n"
            "    iget-object v2, v1, Lcom/android/server/am/ActivityRecord;->app:Lcom/android/server/am/ProcessRecord;\n\n"
            "    if-eqz v2, :cond_tassve_fb_last\n\n"
            "    iget-object v2, v2, Lcom/android/server/am/ProcessRecord;->thread:Landroid/app/IApplicationThread;\n\n"
            "    if-eqz v2, :cond_tassve_fb_last\n\n"
            "    iget-object v3, v1, Lcom/android/server/am/ActivityRecord;->appToken:Landroid/view/IApplicationToken$Stub;\n\n"
            "    invoke-interface {v2, v3}, Landroid/app/IApplicationThread;->requestThumbnail(Landroid/os/IBinder;)V\n"
            "    :try_end_tassve_fb\n"
            "    .catch Ljava/lang/Throwable; {:try_start_tassve_fb .. :try_end_tassve_fb} :catch_tassve_fb\n\n"
            "    :catch_tassve_fb\n"
            "    :cond_tassve_fb_last\n"
            "    iget-object v2, p0, Lcom/android/server/am/TaskRecord;->lastThumbnail:Landroid/graphics/Bitmap;\n\n"
            "    :cond_tassve_fb_end\n"
            "    :goto_10\n"
            "    return-object v2"
        ) + tr[m_tr.end():]
        write_t(tr_p, tr)
        print("  [services.jar] TaskRecord.getTaskTopThumbnailLocked fallback OK")


def patch_nms_and_lock(smali_dir):
    # M4.7J NotificationManagerService
    nms_p = os.path.join(smali_dir, "com", "android", "server", "NotificationManagerService.smali")
    nms = read_t(nms_p)
    new_set = """.method public setNotificationsEnabledForPackage(Ljava/lang/String;IZ)V
    .registers 12
    .param p1, "pkg"    # Ljava/lang/String;
    .param p2, "uid"    # I
    .param p3, "enabled"    # Z

    .prologue
    const/4 v4, 0x1

    const/4 v2, 0x0

    iget-object v0, p0, Lcom/android/server/NotificationManagerService;->mContext:Landroid/content/Context;

    const-string v1, "android.permission.WRITE_SECURE_SETTINGS"

    invoke-virtual {v0, v1}, Landroid/content/Context;->checkCallingOrSelfPermission(Ljava/lang/String;)I

    move-result v0

    if-eqz v0, :cond_f

    invoke-virtual {p0}, Lcom/android/server/NotificationManagerService;->checkCallerIsSystem()V

    :cond_f
    invoke-static {}, Landroid/os/Binder;->clearCallingIdentity()J

    move-result-wide v6

    :try_start_33
    iget-object v1, p0, Lcom/android/server/NotificationManagerService;->mAppOps:Landroid/app/AppOpsManager;

    const/16 v3, 0xb

    if-eqz p3, :cond_55

    move v0, v2

    :goto_3a
    invoke-virtual {v1, v3, p2, p1, v0}, Landroid/app/AppOpsManager;->setMode(IILjava/lang/String;I)V

    if-nez p3, :cond_49

    invoke-static {p2}, Landroid/os/UserHandle;->getUserId(I)I

    move-result v5

    move-object v0, p0

    move-object v1, p1

    move v3, v2

    invoke-virtual/range {v0 .. v5}, Lcom/android/server/NotificationManagerService;->cancelAllNotificationsInt(Ljava/lang/String;IIZI)Z
    :try_end_49
    .catchall {:try_start_33 .. :try_end_49} :catchall_4d

    :cond_49
    invoke-static {v6, v7}, Landroid/os/Binder;->restoreCallingIdentity(J)V

    return-void

    :catchall_4d
    move-exception v0

    invoke-static {v6, v7}, Landroid/os/Binder;->restoreCallingIdentity(J)V

    throw v0

    :cond_55
    move v0, v4

    goto :goto_3a
.end method"""
    new_are = """.method public areNotificationsEnabledForPackage(Ljava/lang/String;I)Z
    .registers 7
    .param p1, "pkg"    # Ljava/lang/String;
    .param p2, "uid"    # I

    .prologue
    iget-object v0, p0, Lcom/android/server/NotificationManagerService;->mContext:Landroid/content/Context;

    const-string v1, "android.permission.WRITE_SECURE_SETTINGS"

    invoke-virtual {v0, v1}, Landroid/content/Context;->checkCallingOrSelfPermission(Ljava/lang/String;)I

    move-result v0

    if-eqz v0, :cond_d

    invoke-virtual {p0}, Lcom/android/server/NotificationManagerService;->checkCallerIsSystem()V

    :cond_d
    invoke-static {}, Landroid/os/Binder;->clearCallingIdentity()J

    move-result-wide v2

    :try_start_11
    iget-object v0, p0, Lcom/android/server/NotificationManagerService;->mAppOps:Landroid/app/AppOpsManager;

    const/16 v1, 0xb

    invoke-virtual {v0, v1, p2, p1}, Landroid/app/AppOpsManager;->checkOpNoThrow(IILjava/lang/String;)I

    move-result v0
    :try_end_19
    .catchall {:try_start_11 .. :try_end_19} :catchall_22

    invoke-static {v2, v3}, Landroid/os/Binder;->restoreCallingIdentity(J)V

    if-nez v0, :cond_20

    const/4 v0, 0x1

    :goto_1f
    return v0

    :cond_20
    const/4 v0, 0x0

    goto :goto_1f

    :catchall_22
    move-exception v0

    invoke-static {v2, v3}, Landroid/os/Binder;->restoreCallingIdentity(J)V

    throw v0
.end method"""
    nms, n1 = re.subn(r"\.method public setNotificationsEnabledForPackage\(Ljava/lang/String;IZ\)V.*?^\.end method", new_set, nms, count=1, flags=re.S | re.M)
    nms, n2 = re.subn(r"\.method public areNotificationsEnabledForPackage\(Ljava/lang/String;I\)Z.*?^\.end method", new_are, nms, count=1, flags=re.S | re.M)
    assert n1 == 1 and n2 == 1, f"NMS methods mismatch: {n1}, {n2}"
    # Make checkCallerIsSystem() package-visible/public if private
    nms = nms.replace(".method private checkCallerIsSystem()V", ".method checkCallerIsSystem()V")
    nms = nms.replace("invoke-direct {p0}, Lcom/android/server/NotificationManagerService;->checkCallerIsSystem()V", "invoke-virtual {p0}, Lcom/android/server/NotificationManagerService;->checkCallerIsSystem()V")
    write_t(nms_p, nms)
    print("  [services.jar] NotificationManagerService AppOps identity fix OK")

    # LockSettingsService + DevicePolicyManagerService (reuse fix_lockscreen logic)
    lss_p = os.path.join(smali_dir, "com", "android", "server", "LockSettingsService.smali")
    lss = read_t(lss_p)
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
    lss, nr = re.subn(r"\.method private final checkPasswordReadPermission\(I\)V.*?^\.end method", new_read, lss, count=1, flags=re.S | re.M)
    lss, nw = re.subn(r"\.method private final checkWritePermission\(I\)V.*?^\.end method", new_write, lss, count=1, flags=re.S | re.M)
    assert nr == 1 and nw == 1, f"LockSettingsService checks mismatch: {nr}, {nw}"

    # Wrap mLockPatternUtils.passwordToHash(password) in clearCallingIdentity/restoreCallingIdentity
    mm = re.search(r"(\.method public setLockPassword\(Ljava/lang/String;I\).*?\.end method)", lss, flags=re.S)
    assert mm, "LockSettingsService.setLockPassword not found"
    body = mm.group(1)
    if "clearCallingIdentity" not in body:
        cm = re.search(
            r"(invoke-virtual \{v\d+, p1\}, Lcom/android/internal/widget/LockPatternUtils;->passwordToHash\(Ljava/lang/String;\)\[B\s+"
            r"move-result-object v\d+)",
            body,
        )
        assert cm, "passwordToHash call not found in LockSettingsService.setLockPassword"
        wrapped = (
            "invoke-static {}, Landroid/os/Binder;->clearCallingIdentity()J\n\n"
            "    move-result-wide v2\n\n"
            "    :try_start_tassve_id_setLockPassword\n"
            "    " + cm.group(1) + "\n"
            "    :try_end_tassve_id_setLockPassword\n"
            "    .catchall {:try_start_tassve_id_setLockPassword .. :try_end_tassve_id_setLockPassword} :catchall_tassve_id_setLockPassword\n\n"
            "    invoke-static {v2, v3}, Landroid/os/Binder;->restoreCallingIdentity(J)V\n\n"
            "    goto :goto_tassve_id_done_setLockPassword\n\n"
            "    :catchall_tassve_id_setLockPassword\n"
            "    move-exception v4\n\n"
            "    invoke-static {v2, v3}, Landroid/os/Binder;->restoreCallingIdentity(J)V\n\n"
            "    throw v4\n\n"
            "    :goto_tassve_id_done_setLockPassword"
        )
        new_body = body[:cm.start()] + wrapped + body[cm.end():]
        reg_m = re.search(r"\.registers (\d+)", new_body)
        if reg_m and int(reg_m.group(1)) < 8:
            new_body = new_body[:reg_m.start()] + ".registers 8" + new_body[reg_m.end():]
        lss = lss[:mm.start()] + new_body + lss[mm.end():]

    cpm = re.search(r"(\.method public checkPassword\(Ljava/lang/String;I\)Z.*?\.end method)", lss, flags=re.S)
    assert cpm, "LockSettingsService.checkPassword not found"
    cp_body = cpm.group(1)
    if "try_start_tassve_cp" not in cp_body:
        ccm = re.search(
            r"(iget-object v8, p0, Lcom/android/server/LockSettingsService;->mLockPatternUtils:Lcom/android/internal/widget/LockPatternUtils;\s+"
            r"invoke-virtual \{v8, p1\}, Lcom/android/internal/widget/LockPatternUtils;->passwordToHash\(Ljava/lang/String;\)\[B\s+"
            r"move-result-object v2)",
            cp_body,
        )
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
        lss = lss[:cpm.start()] + cp_new + lss[cpm.end():]

    write_t(lss_p, lss)
    print("  [services.jar] LockSettingsService permissions + passwordToHash identity OK")

    dpms_p = os.path.join(smali_dir, "com", "android", "server", "DevicePolicyManagerService.smali")
    dpms = read_t(dpms_p)
    old_pat = re.compile(
        r"(\.method public setActivePasswordState\(IIIIIIIII\)V.*?"
        r"invoke-direct \{p0, p9\}, Lcom/android/server/DevicePolicyManagerService;->enforceCrossUserPermission\(I\)V\s+"
        r"(?:\.line \d+\s+)?)"
        r"iget-object (v\d+), p0, Lcom/android/server/DevicePolicyManagerService;->mContext:Landroid/content/Context;\s+"
        r"const-string (v\d+), \"android\.permission\.BIND_DEVICE_ADMIN\"\s+"
        r"const/4 (v\d+), 0x0\s+"
        r"invoke-virtual \{\2, \3, \4\}, Landroid/content/Context;->enforceCallingOrSelfPermission\(Ljava/lang/String;Ljava/lang/String;\)V",
        flags=re.S,
    )
    m_dp = old_pat.search(dpms)
    if m_dp:
        rc, r1, r2 = m_dp.group(2), m_dp.group(3), m_dp.group(4)
        repl = (
            f'{m_dp.group(1)}iget-object {rc}, p0, Lcom/android/server/DevicePolicyManagerService;->mContext:Landroid/content/Context;\n\n'
            f'    const-string {r1}, "android.permission.BIND_DEVICE_ADMIN"\n\n'
            f'    invoke-virtual {{{rc}, {r1}}}, Landroid/content/Context;->checkCallingOrSelfPermission(Ljava/lang/String;)I\n\n'
            f'    move-result {r1}\n\n'
            f'    if-eqz {r1}, :cond_tassve_dpms_ws\n\n'
            f'    const-string {r1}, "android.permission.WRITE_SECURE_SETTINGS"\n\n'
            f'    const/4 {r2}, 0x0\n\n'
            f'    invoke-virtual {{{rc}, {r1}, {r2}}}, Landroid/content/Context;->enforceCallingOrSelfPermission(Ljava/lang/String;Ljava/lang/String;)V\n\n'
            f'    :cond_tassve_dpms_ws'
        )
        dpms = dpms[:m_dp.start()] + repl + dpms[m_dp.end():]
        write_t(dpms_p, dpms)
        print("  [services.jar] DevicePolicyManagerService.setActivePasswordState OK")


def main():
    if len(sys.argv) != 4:
        print("Usage: rebase_services.py <cm11_services.jar> <out_services.jar> <work_dir>")
        sys.exit(2)
    in_jar, out_jar, work_dir = sys.argv[1:4]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_jar), exist_ok=True)

    smali_dir = os.path.join(work_dir, "smali_svc")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", smali_dir, in_jar])

    wm_helpers = compile_services_helpers(work_dir)
    dst_wm = os.path.join(smali_dir, "com", "android", "server", "wm")
    for fn in os.listdir(wm_helpers):
        if fn.startswith("Pixel"):
            shutil.copy2(os.path.join(wm_helpers, fn), os.path.join(dst_wm, fn))

    patch_process_list_and_ams(smali_dir)
    patch_atlas_and_print(smali_dir)
    patch_wm_and_recents(smali_dir)
    patch_nms_and_lock(smali_dir)

    new_dex = os.path.join(work_dir, "svc_classes.dex")
    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", SMALI, "a", "-a", "19", "-o", new_dex, smali_dir])
    dex_bytes = open(new_dex, "rb").read()
    mth = struct.unpack_from("<I", dex_bytes, 88)[0]
    assert mth <= 65535, f"services.jar exceeded 65535 methods: {mth}"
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
    print(f"SERVICES_REBASE_OK methods={mth}/65535 size={os.path.getsize(out_jar)}")


if __name__ == "__main__":
    main()
