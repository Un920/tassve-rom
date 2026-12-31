# Handoff - TassVE ROM

Read this, then [PROJECT_STATUS.md](PROJECT_STATUS.md).

## Workspace

- ROM repo: `C:\Users\Un9\Desktop\GT-S5570I\tassve-rom` (`https://github.com/Un920/tassve-rom.git`, branch `main`)
- Emulator repo (sibling, provides launch/stop/checkpoint scripts): `..\tassve-emulator` (`https://github.com/Un920/tassve-emulator.git`)
- Shared external artifacts (not in Git): `..\artifacts\` (legacy-sdk, avd, checkpoints, tools, benchmarks)

## Safety Rules

- Never read, list, modify, or delete `..\backups\`.
- Never modify `..\artifacts\avd\`, `legacy-sdk\`, `checkpoints\`, `tools\`, `downloads\` baseline content, or the host Android SDK.
- Never print or commit `%USERPROFILE%\.emulator_console_auth_token`.
- Never commit APKs, JARs, images, screenshots, or ZIPs.
- Patch only private mod slots (`tassve_kk_mod`); baselines `tassve_ics_base` and `tassve_kk_base` are protected.

## State

M3, M4.0, M4.1, M4.2, M4.3, M4.4, M4.5, M4.6A, M4.6B, M4.7A, M4.7B, M4.7C, M4.7C-2, **M4.7D**, **M4.7D-2**, **M4.7D-3**, **M4.7E**, **M4.7F**, **M4.7G**, and **M4.7H** (15-bug polish pass: Battery Saver safe `0.25f` animator + `ValueAnimator.setDurationScale` fix + status bar eco leaf icon, all 10 `AudioService.MAX_STREAM_VOLUME` streams raised to `15`, `NotificationManagerService` `WRITE_SECURE_SETTINGS` permission fix, permanently removed status bar vibrate/silent icons & Blink LED, two-way `ACTION_QS_SYNC` Auto-rotate sync, real app icons in Location, rebuilt `M3SeekPill`-matching centered Audio Balance slider, sorted Network & Connected hubs + dedicated Wi-Fi/Mobile/Hotspot/Bluetooth sub-screens + unified M3 Hotspot dialog + removed Network operators, One UI-style M3 Wi-Fi/BT long-press QS previews, rich animated M3 Device care ring gauge; `0` crashes) are **COMPLETE** (see [PROJECT_STATUS.md](PROJECT_STATUS.md)). Replay includes `.\patches\m4_7h\apply_m4_7h.ps1` (rollback: `.\patches\m4_7h\rollback_m4_7h.ps1`). Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**Milestone 5** — Real GT-S5570I Hardware Port / CM11 packaging.

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.