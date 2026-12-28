#!/usr/bin/env python3
"""
Milestone 4.6A Framework & Services Patcher:
  1. framework-res.apk: inject compiled Pixel M3 window/activity/task/wallpaper anim XMLs (#18)
  2. framework.jar:
     - InputMethodService.onEvaluateInputViewShown(): check show_ime_with_hard_keyboard (default 1) (#4)
     - Activity.onCreateThumbnail(Bitmap, Canvas): pure software 2D Canvas decorView capture (#6)
     - ActivityThread.createThumbnailBitmap(): crisp 144x192 portrait RGB_565 fallback size (#6)
  3. services.jar:
     - ActivityStack.startPausingLocked(): if screenshotActivities() returns null, call requestThumbnail() (#6)
     - ActivityManagerService.sendPendingThumbnail(): save non-null reported thumbnail into ActivityRecord & TaskRecord (#6)
"""
import os
import re
import sys
import zipfile

WORK = sys.argv[1]


def repack_zip_replace(src_zip, dst_zip, replacements):
    """Repack APK/JAR preserving ZIP_STORED alignment for resources.arsc and META-INF."""
    with zipfile.ZipFile(src_zip, "r") as zin, zipfile.ZipFile(dst_zip, "w") as zout:
        seen = set()
        for info in zin.infolist():
            name = info.filename
            if name in seen:
                continue
            seen.add(name)
            data = replacements[name] if name in replacements else zin.read(name)
            zi = zipfile.ZipInfo(name, date_time=info.date_time)
            zi.external_attr = info.external_attr
            if name == "resources.arsc":
                zi.compress_type = zipfile.ZIP_STORED
                # Pad extra field so data starts 4-byte aligned
                header_len = 30 + len(name.encode("utf-8"))
                pos = zout.fp.tell()
                pad = (4 - ((pos + header_len) % 4)) % 4
                if pad:
                    zi.extra = b"\x00" * pad
            else:
                zi.compress_type = info.compress_type
            zout.writestr(zi, data)
        # Add any brand new entries
        for name, data in replacements.items():
            if name not in seen:
                zi = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                zout.writestr(zi, data)


def patch_framework_res():
    src = os.path.join(WORK, "orig", "framework-res.apk")
    dst = os.path.join(WORK, "out", "framework-res.apk")
    dummy_apk = os.path.join(WORK, "anim_dummy", "anims.apk")
    repls = {}
    with zipfile.ZipFile(dummy_apk, "r") as zd:
        for name in zd.namelist():
            if name.startswith("res/anim/") and name.endswith(".xml"):
                repls[name] = zd.read(name)
    assert len(repls) == 12, f"Expected 12 anim XMLs, got {len(repls)}"
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    repack_zip_replace(src, dst, repls)
    # Verify resources.arsc alignment
    with zipfile.ZipFile(dst, "r") as z:
        ai = z.getinfo("resources.arsc")
        assert ai.compress_type == zipfile.ZIP_STORED
        data_off = ai.header_offset + 30 + len(ai.filename) + len(ai.extra)
        assert data_off % 4 == 0, f"arsc misaligned: {data_off}"
    print(f"framework-res.apk OK: {len(repls)} Pixel anims injected, size={os.path.getsize(dst)}")


def patch_ime_smali():
    p = os.path.join(WORK, "smali", "framework", "android", "inputmethodservice", "InputMethodService.smali")
    txt = open(p, "r", encoding="utf-8").read()
    old = """.method public onEvaluateInputViewShown()Z
    .registers 5

    .prologue
    const/4 v1, 0x1

    .line 1117
    invoke-virtual {p0}, Landroid/inputmethodservice/InputMethodService;->getResources()Landroid/content/res/Resources;

    move-result-object v2

    invoke-virtual {v2}, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;

    move-result-object v0

    .line 1118
    .local v0, "config":Landroid/content/res/Configuration;
    iget v2, v0, Landroid/content/res/Configuration;->keyboard:I

    if-eq v2, v1, :cond_12

    iget v2, v0, Landroid/content/res/Configuration;->hardKeyboardHidden:I

    const/4 v3, 0x2

    if-ne v2, v3, :cond_13

    :cond_12
    :goto_12
    return v1

    :cond_13
    const/4 v1, 0x0

    goto :goto_12
.end method"""
    new = """.method public onEvaluateInputViewShown()Z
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
    assert old in txt, "onEvaluateInputViewShown pattern not found!"
    txt = txt.replace(old, new, 1)
    open(p, "w", encoding="utf-8").write(txt)
    print("Patched InputMethodService.onEvaluateInputViewShown() OK")


def patch_activity_thumbnail_smali():
    p = os.path.join(WORK, "smali", "framework", "android", "app", "Activity.smali")
    txt = open(p, "r", encoding="utf-8").read()
    old = """.method public onCreateThumbnail(Landroid/graphics/Bitmap;Landroid/graphics/Canvas;)Z
    .registers 4
    .param p1, "outBitmap"    # Landroid/graphics/Bitmap;
    .param p2, "canvas"    # Landroid/graphics/Canvas;

    .prologue
    .line 1330
    const/4 v0, 0x0

    return v0
.end method"""
    new = """.method public onCreateThumbnail(Landroid/graphics/Bitmap;Landroid/graphics/Canvas;)Z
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

    const v4, -0xedeeeA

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
    # Fix typo in color literal hex (-0xedeeea is 0xFF121116)
    new = new.replace("-0xedeeeA", "0xff121116")
    assert old in txt, "onCreateThumbnail pattern not found!"
    txt = txt.replace(old, new, 1)
    open(p, "w", encoding="utf-8").write(txt)
    print("Patched Activity.onCreateThumbnail() OK")


def patch_activity_thread_size():
    p = os.path.join(WORK, "smali", "framework", "android", "app", "ActivityThread.smali")
    txt = open(p, "r", encoding="utf-8").read()
    # Set portrait thumbnail dimensions directly to crisp 144x192 (3:4 portrait, ~54KB RGB_565)
    old = """    const v6, 0x1050001

    invoke-virtual {v3, v6}, Landroid/content/res/Resources;->getDimensionPixelSize(I)I

    move-result v2

    iput v2, p0, Landroid/app/ActivityThread;->mThumbnailHeight:I

    .line 2929
    const v6, 0x1050002

    invoke-virtual {v3, v6}, Landroid/content/res/Resources;->getDimensionPixelSize(I)I

    move-result v5

    iput v5, p0, Landroid/app/ActivityThread;->mThumbnailWidth:I"""
    new = """    const/16 v2, 0xc0

    iput v2, p0, Landroid/app/ActivityThread;->mThumbnailHeight:I

    const/16 v5, 0x90

    iput v5, p0, Landroid/app/ActivityThread;->mThumbnailWidth:I"""
    if old in txt:
        txt = txt.replace(old, new, 1)
        open(p, "w", encoding="utf-8").write(txt)
        print("Patched ActivityThread thumbnail size 144x192 OK")
    else:
        print("WARN: ActivityThread size pattern not matched (keeping stock dimens)")


def patch_services_thumbnails():
    # 1. ActivityStack.startPausingLocked: when screenshotActivities returns null, call requestThumbnail
    p1 = os.path.join(WORK, "smali", "services", "com", "android", "server", "am", "ActivityStack.smali")
    txt1 = open(p1, "r", encoding="utf-8").read()
    old1 = """    :cond_7c
    invoke-virtual {p0, v3}, Lcom/android/server/am/ActivityStack;->screenshotActivities(Lcom/android/server/am/ActivityRecord;)Landroid/graphics/Bitmap;

    move-result-object v4

    invoke-virtual {v3, v4, v5}, Lcom/android/server/am/ActivityRecord;->updateThumbnail(Landroid/graphics/Bitmap;Ljava/lang/CharSequence;)V"""
    new1 = """    :cond_7c
    invoke-virtual {p0, v3}, Lcom/android/server/am/ActivityStack;->screenshotActivities(Lcom/android/server/am/ActivityRecord;)Landroid/graphics/Bitmap;

    move-result-object v4

    invoke-virtual {v3, v4, v5}, Lcom/android/server/am/ActivityRecord;->updateThumbnail(Landroid/graphics/Bitmap;Ljava/lang/CharSequence;)V

    if-nez v4, :cond_tassve_th_ok

    :try_start_tassve_th
    iget-object v4, v3, Lcom/android/server/am/ActivityRecord;->app:Lcom/android/server/am/ProcessRecord;

    if-eqz v4, :cond_tassve_th_ok

    iget-object v4, v4, Lcom/android/server/am/ProcessRecord;->thread:Landroid/app/IApplicationThread;

    if-eqz v4, :cond_tassve_th_ok

    iget-object v6, v3, Lcom/android/server/am/ActivityRecord;->appToken:Landroid/view/IApplicationToken$Stub;

    invoke-interface {v4, v6}, Landroid/app/IApplicationThread;->requestThumbnail(Landroid/os/IBinder;)V
    :try_end_tassve_th
    .catch Ljava/lang/Throwable; {:try_start_tassve_th .. :try_end_tassve_th} :catch_tassve_th

    goto :goto_tassve_th_ok

    :catch_tassve_th
    move-exception v4

    :goto_tassve_th_ok
    :cond_tassve_th_ok"""
    assert old1 in txt1, "ActivityStack.startPausingLocked pattern not found!"
    txt1 = txt1.replace(old1, new1, 1)
    open(p1, "w", encoding="utf-8").write(txt1)
    print("Patched ActivityStack.startPausingLocked() fallback OK")

    # 2. ActivityManagerService.sendPendingThumbnail: persist non-null reported thumbnail
    p2 = os.path.join(WORK, "smali", "services", "com", "android", "server", "am", "ActivityManagerService.smali")
    txt2 = open(p2, "r", encoding="utf-8").read()
    old2 = """    .line 7282
    :cond_c
    if-nez p3, :cond_1a"""
    new2 = """    .line 7282
    :cond_c
    if-eqz p3, :cond_tassve_save_done

    invoke-virtual {p1, p3, p4}, Lcom/android/server/am/ActivityRecord;->updateThumbnail(Landroid/graphics/Bitmap;Ljava/lang/CharSequence;)V

    iget-object v7, p1, Lcom/android/server/am/ActivityRecord;->task:Lcom/android/server/am/TaskRecord;

    if-eqz v7, :cond_tassve_save_done

    iput-object p3, v7, Lcom/android/server/am/TaskRecord;->lastThumbnail:Landroid/graphics/Bitmap;

    :cond_tassve_save_done
    if-nez p3, :cond_1a"""
    assert old2 in txt2, "ActivityManagerService.sendPendingThumbnail pattern not found!"
    txt2 = txt2.replace(old2, new2, 1)
    open(p2, "w", encoding="utf-8").write(txt2)
    print("Patched ActivityManagerService.sendPendingThumbnail() persist OK")


def main():
    patch_framework_res()
    patch_ime_smali()
    patch_activity_thumbnail_smali()
    patch_activity_thread_size()
    patch_services_thumbnails()
    print("PHASE2_PY_DONE")


if __name__ == "__main__":
    main()
