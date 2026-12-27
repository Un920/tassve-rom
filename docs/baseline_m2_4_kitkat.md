# Milestone 2.4 Baseline — Android 4.4.4 KitKat (API 19) vs ICS 4.0.3 (API 15)

Captured: `2026-12-27` (`tassve_kk_base`, `sysimg_armv7a-19_r03.zip` + `android-19_r04.zip`, Emulator `28.0.25` QEMU1 `-engine classic -gpu off -no-window -qemu -vnc 127.0.0.1:0`).
Note: Google's API 19 rev 3 system image reports `ro.build.version.release=4.4.4` (`API 19`) and `ro.config.low_ram=true`.

## 1. Side-by-Side Comparison: ICS (Slot 1) vs KitKat (Slot 2)

| Metric | Slot 1: ICS (`tassve_ics_base`) | Slot 2: KitKat (`tassve_kk_base`) | Notes / GT-S5570I Impact |
| --- | --- | --- | --- |
| Android / API / ABI | `4.0.4` / API `15` / `armeabi-v7a` | `4.4.4` / API `19` / `armeabi-v7a` | Slot label tracks CM11 / KitKat target |
| Cold boot (`sys.boot_completed=1`) | `39.2 s` | `69.8 s` (post-init boot) | KitKat slower by ~`30.6 s` on QEMU1 ARM; first-ever dexopt init took longer |
| `MemTotal` | `341,560 kB` (`333.55 MB`) | `339,048 kB` (`331.10 MB`) | Emulator `28.0.25` `340 MB` floor (~`61–64 MB` above real `270 MB` HW cap) |
| `ActiveUsed` (`Total - Free - Buffers - Cached`) | `107,996 kB` (`105.46 MB`) | `72,408 kB` (`70.71 MB`) | KitKat `low_ram=true` trims baseline active anon footprint (~`34.8 MB` lower) |
| `Cached` (+ `Buffers`) | `87,324 kB` (`85.28 MB`) | `111,864 kB` (`109.24 MB`) | KitKat `Buffers: 5,012 kB`, `Cached: 106,852 kB` |
| `MemFree` | `146,240 kB` (`142.81 MB`) | `154,776 kB` (`151.15 MB`) | Both comfortably leave headroom under `340 MB` floor |
| `dumpsys meminfo` RAM Summary | Total PSS `129,410 kB` (`126.38 MB`) | Used RAM `107,793 kB` (`87,097 kB` used PSS), Free RAM `278,655 kB` | KitKat `low_ram` keeps Launcher/Core/Settings noticeably leaner |
| `dalvik.vm.heapsize` / `low_ram` | `64m` / unset | `64m` / `ro.config.low_ram=true` | `heapgrowthlimit` and `heapstartsize` unset on both |
| `/system` (`df`) | `161M` / `775M` (`yaffs2` ro) | `261.9M` / `541.9M` (`ext4` ro) | **+100.9 MB larger** on KitKat (`system.img` = `550.00 MB`, not truncated) |
| `/data` (`df`) | `6M` / `174M` (`yaffs2` rw) | `13.4M` / `177.0M` (`ext4` rw) | **+7.4 MB more used** on KitKat (matches `180M` limit) |
| `/cache` (`df`) | `1M` / `64M` (`yaffs2` rw) | `4.1M` / `65.0M` (`ext4` rw) | Clean |
| SD card (`df`) | `/mnt/sdcard` `24K` / `509M` | `/storage/sdcard` `4.0K` / `510.0M` | **API 19 quirk:** mounts at `/storage/sdcard` (alias added to `TelemetryParser`) |
| VNC Full-Frame Pull FPS | `28.79 fps` (`34.58 ms` avg) | `28.41 fps` (`35.20 ms` avg) | RFB `003.008`, `240x320`, `16 bpp`, `-gpu off` |
| VNC Active Drag FPS | `24.24–28.51 fps` | `32.31 fps` (`30` frames in `0.93s`) | `KK_SWIPE_DIFF=89.98%`, `KK_TAP_OK_DIFF=3.45%` |
| QEMU1 Key Latency (`KEY_MENU`) | `0–2 ms` | `0.15 ms` down / `0.12 ms` up | Verified `EV_KEY:KEY_MENU:<1\|0> EV_SYN:0:0` |
| Logcat (`logcat -v threadtime`) | `697/697` parsed | `4,002` lines (`1,999` `threadtime`, `792` `W+`) | Streams & parses cleanly on API 19 without `-T` |
| Baseline Screenshot | `..\artifacts\m1_baseline.png` (`35,029 bytes`) | `..\artifacts\screenshots\tassve_kk_20261227_043323.png` (`18,645 bytes`) | Visually verified `240x320` KitKat launcher |
| Clean Baseline Checkpoint | `tassve_ics_base\m1_clean` (`22.28 MB`) | `tassve_kk_base\kk_clean` (`246.00 MB`) | Ext4 images allocated to full size (`userdata-qemu.img` `180 MB`, `cache.img` `66 MB`) |

## 2. Top KitKat Processes by PSS (`dumpsys meminfo`)

| Rank | Process | PID | PSS (kB) |
| --- | --- | --- | --- |
| 1 | `system` (`system_server`) | 356 | `18,120` |
| 2 | `zygote` | 59 | `17,349` |
| 3 | `com.android.systemui` | 431 | `13,695` |
| 4 | `com.android.launcher` | 674 | `9,577` |
| 5 | `com.android.phone` | 580 | `8,437` |
| 6 | `com.android.inputmethod.latin` | 557 | `7,532` |
| 7 | `android.process.acore` | 553 | `4,944` |
| 8 | `com.android.settings` | 602 | `4,412` |
| 9 | `android.process.media` | 614 | `4,205` |
| 10 | `com.android.printspooler` | 626 | `3,203` |

## 3. Observations Against GT-S5570I Constraints (`270 MB` RAM / `180 MB` `/data`)

1. **`ro.config.low_ram=true` pays off:** KitKat's used PSS (`87.1 MB`) and active anon footprint (`70.7 MB`) are substantially leaner than ICS (`129.4 MB` PSS / `105.5 MB` active). Even subtracting the `~61 MB` virtual reserve above the real `270 MB` cap, KitKat leaves strong headroom at idle before M3 debloating.
2. **Storage tradeoff:** KitKat's `/system` (`261.9 MB` used) is `100.9 MB` larger than ICS (`161 MB`), and `/data` uses `13.4 MB` vs `6 MB`. On real GT-S5570I MTD partitions, CM11 will require tighter `/system` debloating (e.g. removing `printspooler`, unused TTS/live wallpapers/email) and `/sd-ext` offloading for user apps.
3. **Host disk impact:** API 19's uncompressed `system.img` (`550 MB`), `userdata.img` (`200 MB`), `tassve_kk_base.avd` (incl. `512 MB` `sdcard.img`), and ext4 `kk_clean` checkpoint (`246 MB`) brought total `..\artifacts\` usage to **`3,500.81 MB (3.419 GB)`** (`9.96 GB` free on `C:\`).
4. **ADB transport note:** Unlike ICS (which needed `127.0.0.1:5555` fallback), KitKat auto-registered cleanly as `emulator-5554 device`. Connecting `127.0.0.1:5555` simultaneously marks the second transport `offline` because QEMU1 accepts one ADB transport at a time. Always target one serial explicitly (`-s emulator-5554` or `-s 127.0.0.1:5555`).
