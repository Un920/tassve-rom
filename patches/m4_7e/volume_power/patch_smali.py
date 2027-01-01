#!/usr/bin/env python3
"""
Milestone 4.7E Smali Patcher for:
  1. framework.jar      -> android/view/VolumePanel.smali & android/media/AudioService.smali
  2. android.policy.jar -> GlobalActions.smali (+ $7/$8/$9) & PhoneWindowManager.smali
"""
import os
import re
import sys

SMALI_FW = sys.argv[1]
SMALI_POLICY = sys.argv[2]


def patch_volume_panel():
    p = os.path.join(SMALI_FW, "android", "view", "VolumePanel.smali")
    assert os.path.exists(p), f"Missing {p}"
    txt = open(p, "r", encoding="utf-8").read()

    # 1. Hook onShowVolumeChanged(II) -> delegate straight to PixelVolumeController
    m_show = re.search(
        r"(\.method protected onShowVolumeChanged\(II\)V\s+\.registers \d+\s+\.param p1, \"streamType\"[^\n]*\n\s+\.param p2, \"flags\"[^\n]*\n\s+\.prologue\s*)",
        txt,
    )
    assert m_show, "Could not locate VolumePanel.onShowVolumeChanged(II)V header"
    inject_show = (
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
    )
    txt = txt[:m_show.end()] + inject_show + txt[m_show.end():]
    print("  [framework.jar] VolumePanel.onShowVolumeChanged hooked OK")

    # 2. Hook onMuteChanged(II) -> notify PixelVolumeController right at start
    m_mute = re.search(
        r"(\.method protected onMuteChanged\(II\)V\s+\.registers \d+\s+\.param p1, \"streamType\"[^\n]*\n\s+\.param p2, \"flags\"[^\n]*\n\s+\.prologue\s*)",
        txt,
    )
    assert m_mute, "Could not locate VolumePanel.onMuteChanged(II)V header"
    inject_mute = (
        "\n    iget-object v0, p0, Landroid/view/VolumePanel;->mContext:Landroid/content/Context;\n\n"
        "    invoke-static {v0, p1, p2}, Landroid/view/tassve/PixelVolumeController;->onMuteChanged(Landroid/content/Context;II)V\n"
    )
    txt = txt[:m_mute.end()] + inject_mute + txt[m_mute.end():]
    print("  [framework.jar] VolumePanel.onMuteChanged hooked OK")

    # 3. Hook handleMessage case 6 (MSG_RINGER_MODE_CHANGED)
    old_rm = (
        "    :pswitch_4b\n"
        "    iget-object v0, p0, Landroid/view/VolumePanel;->mDialog:Landroid/app/Dialog;\n"
    )
    assert old_rm in txt, "Could not locate VolumePanel.handleMessage :pswitch_4b"
    new_rm = (
        "    :pswitch_4b\n"
        "    iget-object v0, p0, Landroid/view/VolumePanel;->mContext:Landroid/content/Context;\n\n"
        "    invoke-static {v0}, Landroid/view/tassve/PixelVolumeController;->onRingerModeChanged(Landroid/content/Context;)V\n\n"
        "    iget-object v0, p0, Landroid/view/VolumePanel;->mDialog:Landroid/app/Dialog;\n"
    )
    txt = txt.replace(old_rm, new_rm, 1)
    print("  [framework.jar] VolumePanel.handleMessage MSG_RINGER_MODE_CHANGED hooked OK")

    # 4. Hook onDisplaySafeVolumeWarning(I) -> M3 safe volume dialog
    m_safe = re.search(
        r"(\.method protected onDisplaySafeVolumeWarning\(I\)V\s+\.registers \d+\s+\.param p1, \"flags\"[^\n]*\n\s+\.prologue\s*)",
        txt,
    )
    assert m_safe, "Could not locate VolumePanel.onDisplaySafeVolumeWarning(I)V header"
    inject_safe = (
        "\n    iget-object v0, p0, Landroid/view/VolumePanel;->mContext:Landroid/content/Context;\n\n"
        "    iget-object v1, p0, Landroid/view/VolumePanel;->mAudioManager:Landroid/media/AudioManager;\n\n"
        "    invoke-static {v0, v1, p1}, Landroid/view/tassve/PixelVolumeController;->showSafeVolumeWarning(Landroid/content/Context;Landroid/media/AudioManager;I)V\n\n"
        "    return-void\n"
    )
    txt = txt[:m_safe.end()] + inject_safe + txt[m_safe.end():]
    print("  [framework.jar] VolumePanel.onDisplaySafeVolumeWarning hooked OK")

    with open(p, "w", encoding="utf-8", newline="\n") as fp:
        fp.write(txt)


def patch_audio_service():
    p = os.path.join(SMALI_FW, "android", "media", "AudioService.smali")
    assert os.path.exists(p), f"Missing {p}"
    txt = open(p, "r", encoding="utf-8").read()

    old = (
        "    :cond_30\n"
        "    const/4 p1, 0x2\n\n"
        "    goto :goto_19\n"
    )
    assert old in txt, "Could not locate :cond_30 default STREAM_RING in AudioService.getActiveStreamType"
    new = (
        "    :cond_30\n"
        "    iget-object v0, p0, Landroid/media/AudioService;->mContext:Landroid/content/Context;\n\n"
        "    invoke-static {v0}, Landroid/view/tassve/PixelVolumeController;->getDefaultVolumeStream(Landroid/content/Context;)I\n\n"
        "    move-result p1\n\n"
        "    goto :goto_19\n"
    )
    txt = txt.replace(old, new, 1)
    with open(p, "w", encoding="utf-8", newline="\n") as fp:
        fp.write(txt)
    print("  [framework.jar] AudioService.getActiveStreamType -> getDefaultVolumeStream hooked OK")


def patch_global_actions():
    p = os.path.join(SMALI_POLICY, "com", "android", "internal", "policy", "impl", "GlobalActions.smali")
    assert os.path.exists(p), f"Missing {p}"
    txt = open(p, "r", encoding="utf-8").read()

    m_show = re.search(
        r"(\.method public showDialog\(ZZ\)V\s+\.registers \d+\s+\.param p1, \"keyguardShowing\"[^\n]*\n\s+\.param p2, \"isDeviceProvisioned\"[^\n]*\n\s+\.prologue\s*)",
        txt,
    )
    assert m_show, "Could not locate GlobalActions.showDialog(ZZ)V header"
    inject = (
        "\n    iget-object v0, p0, Lcom/android/internal/policy/impl/GlobalActions;->mContext:Landroid/content/Context;\n\n"
        "    iget-object v1, p0, Lcom/android/internal/policy/impl/GlobalActions;->mWindowManagerFuncs:Landroid/view/WindowManagerPolicy$WindowManagerFuncs;\n\n"
        "    invoke-static {v0, v1, p1, p2}, Lcom/android/internal/policy/impl/tassve/PixelPowerMenu;->show(Landroid/content/Context;Landroid/view/WindowManagerPolicy$WindowManagerFuncs;ZZ)V\n\n"
        "    return-void\n"
    )
    header = m_show.group(1)
    rm = re.search(r"\.registers (\d+)", header)
    reg_n = int(rm.group(1))
    if reg_n < 5:
        header = re.sub(r"\.registers \d+", ".registers 5", header, count=1)
    txt = txt[:m_show.start()] + header + inject + txt[m_show.end():]
    with open(p, "w", encoding="utf-8", newline="\n") as fp:
        fp.write(txt)
    print(f"  [android.policy.jar] GlobalActions.showDialog(ZZ)V hooked OK (registers={max(reg_n,5)})")

    # Neutralize legacy KitKat listeners that assume mAirplaneModeOn/mAdapter exist
    for sub, sig in [
        ("GlobalActions$7.smali", r"(\.method public onServiceStateChanged\(Landroid/telephony/ServiceState;\)V\s+\.registers \d+\s+\.param p1[^\n]*\n\s+\.prologue\s*)"),
        ("GlobalActions$8.smali", r"(\.method public onReceive\(Landroid/content/Context;Landroid/content/Intent;\)V\s+\.registers \d+\s+\.param p1[^\n]*\n\s+\.param p2[^\n]*\n\s+\.prologue\s*)"),
        ("GlobalActions$9.smali", r"(\.method public onChange\(Z\)V\s+\.registers \d+\s+\.param p1[^\n]*\n\s+\.prologue\s*)"),
    ]:
        sp = os.path.join(SMALI_POLICY, "com", "android", "internal", "policy", "impl", sub)
        if os.path.exists(sp):
            stxt = open(sp, "r", encoding="utf-8").read()
            sm = re.search(sig, stxt)
            assert sm, f"Could not locate target method in {sub}"
            stxt = stxt[:sm.end()] + "\n    return-void\n" + stxt[sm.end():]
            with open(sp, "w", encoding="utf-8", newline="\n") as fp:
                fp.write(stxt)
            print(f"  [android.policy.jar] {sub} neutralized OK")


def patch_phone_window_manager():
    p = os.path.join(SMALI_POLICY, "com", "android", "internal", "policy", "impl", "PhoneWindowManager.smali")
    assert os.path.exists(p), f"Missing {p}"
    txt = open(p, "r", encoding="utf-8").read()

    anchor = (
        "    iget-object v2, p0, Lcom/android/internal/policy/impl/PhoneWindowManager;->mMultiuserReceiver:Landroid/content/BroadcastReceiver;\n\n"
        "    invoke-virtual {p1, v2, v0}, Landroid/content/Context;->registerReceiver(Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)Landroid/content/Intent;\n"
    )
    assert anchor in txt, "Could not locate mMultiuserReceiver registerReceiver anchor in PhoneWindowManager.smali"
    inject = (
        anchor
        + "\n    invoke-static {p0, p1}, Lcom/android/internal/policy/impl/PixelPowerBridge;->attachPolicy(Lcom/android/internal/policy/impl/PhoneWindowManager;Landroid/content/Context;)V\n"
    )
    txt = txt.replace(anchor, inject, 1)

    # Allow hardware volume keys to adjust volume & show Pixel VolumeController on idle lockscreen
    kg_anchor = (
        "    invoke-virtual/range {p0 .. p0}, Lcom/android/internal/policy/impl/PhoneWindowManager;->isMusicActive()Z\n\n"
        "    move-result v12\n\n"
        "    if-eqz v12, :cond_7\n"
    )
    assert kg_anchor in txt, "Could not locate isMusicActive() anchor in PhoneWindowManager.smali"
    kg_inject = (
        "    invoke-virtual/range {p0 .. p0}, Lcom/android/internal/policy/impl/PhoneWindowManager;->isMusicActive()Z\n\n"
        "    move-result v12\n\n"
        "    if-nez v12, :cond_kg_music_ok\n\n"
        "    if-eqz p3, :cond_7\n\n"
        "    invoke-direct/range {p0 .. p0}, Lcom/android/internal/policy/impl/PhoneWindowManager;->keyguardIsShowingTq()Z\n\n"
        "    move-result v12\n\n"
        "    if-eqz v12, :cond_7\n\n"
        "    move-object/from16 v0, p0\n\n"
        "    iget-object v12, v0, Lcom/android/internal/policy/impl/PhoneWindowManager;->mContext:Landroid/content/Context;\n\n"
        "    invoke-static {v0, v12, v7}, Lcom/android/internal/policy/impl/PixelPowerBridge;->handleKeyguardVolumeKey(Lcom/android/internal/policy/impl/PhoneWindowManager;Landroid/content/Context;I)V\n\n"
        "    and-int/lit8 v10, v10, -0x2\n\n"
        "    goto/16 :goto_7\n\n"
        "    :cond_kg_music_ok\n"
    )
    txt = txt.replace(kg_anchor, kg_inject, 1)

    with open(p, "w", encoding="utf-8", newline="\n") as fp:
        fp.write(txt)
    print("  [android.policy.jar] PhoneWindowManager.init + lockscreen volume key hooked OK")


def main():
    patch_volume_panel()
    patch_audio_service()
    patch_global_actions()
    patch_phone_window_manager()
    print("PATCH_SMALI_OK")


if __name__ == "__main__":
    main()
