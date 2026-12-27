# Milestone 1 Baseline Metrics & M2 Interface Spec

Captured: `2026-12-26T21:38:13Z` (local `2026-12-27 01:08+03:30`) via [capture_baseline.ps1](../scripts/capture_baseline.ps1).
Target AVD: `tassve_ics_base` (unmodified Android 4.0.4 / API 15 `armeabi-v7a` goldfish on Emulator `28.0.25` QEMU1).
Launch flags: `-avd tassve_ics_base -engine classic -port 5554 -memory 270 -gpu off -no-audio -no-boot-anim -sdcard ..\artifacts\avd\tassve_ics_base.avd\sdcard.img -no-window`
Resolved ADB serial: `127.0.0.1:5555` (`tcp-fallback`; `emulator-5554` was not auto-listed even with physical phone disconnected, so M2 must keep `127.0.0.1:<port+1>` fallback).

## 1. M1 Baseline Metrics

| Metric | Value | Notes |
| --- | --- | --- |
| Cold boot time (`sys.boot_completed=1`) | `39.2 s` | Measured from `launch_emu.ps1` start; +`10 s` settle wait before telemetry |
| OS / SDK / ABI | Android `4.0.4` / API `15` / `armeabi-v7a` | `ro.product.model=sdk`, `uid=0(root) gid=0(root)` |
| Display / Density | `240x320` px @ `120 dpi` | `qemu.sf.lcd_density=120`; `sw240dp w320dp h401dp smll port` |
| `MemTotal` | `341,560 kB` (`333.55 MB`) | Clamped to Emulator `28.0.25` `340 MB` floor (see Section 2) |
| `MemFree` | `146,240 kB` (`142.81 MB`) | Raw free RAM (excludes reclaimable page cache) |
| `Buffers` | `16 kB` (`0.02 MB`) | `free` utility absent on API 15 image |
| `Cached` | `87,308 kB` (`85.26 MB`) | Page cache (`MemFree + Cached = 233,548 kB` / `228.07 MB` available) |
| Total PSS (`dumpsys meminfo`) | `129,410 kB` (`126.38 MB`) | `Unknown` `32,991 kB`, `Dalvik` `30,409 kB`, `Native` `20,115 kB` |
| Dalvik heap limit (`dalvik.vm.heapsize`) | `64m` | `heapstartsize` and `heapgrowthlimit` unset |
| Idle CPU (`top -n 1`) | `9%` busy (`User 6%`, `System 3%`) | `91%` idle (`273/305` ticks) |
| `/proc/stat` 1 s delta | `67.59%` busy / `32.41%` idle | `dTot=108`, `dIdle=35` (captured while post-boot activity settled at +10s) |
| `/system` (`yaffs2`, `mtdblock0`) | `161M` used / `614M` free (`775M` total) | Read-only; not truncated |
| `/data` (`yaffs2`, `mtdblock1`) | `6M` used / `168M` free (`174M` total) | Matches `disk.dataPartition.size=180M` cap |
| `/cache` (`yaffs2`, `mtdblock2`) | `1M` used / `62M` free (`64M` total) | Clean |
| `/mnt/sdcard` (`vfat`, `vold/179:0`) | `24K` used / `509M` free (`509M` total) | Auto-mounted by `vold` after boot settles |
| Baseline screenshot | `..\artifacts\m1_baseline.png` | `35,029 bytes`, PNG `240x320`, 8-bit RGB (`color_type=2`), `13.0%` non-zero decompressed bytes, visually verified ICS lockscreen |
| Total `..\artifacts\` disk usage | `1,599.37 MB` (`1.562 GB`) | Includes `m1_clean` checkpoint (`22.28 MB`); well under `2.5 GB` cap |

### Top 10 Processes by PSS (`dumpsys meminfo`)

| Rank | Process | PID | PSS (kB) | OOM Group |
| --- | --- | --- | --- | --- |
| 1 | `com.android.launcher` | 208 | `19,210` | Foreground |
| 2 | `android.process.acore` | 254 | `15,443` | Background |
| 3 | `system` (`system_server`) | 102 | `15,200` | System |
| 4 | `com.android.systemui` | 160 | `12,218` | Persistent |
| 5 | `com.android.settings` | 233 | `10,292` | Background |
| 6 | `com.android.contacts` | 361 | `7,687` | Background |
| 7 | `com.android.email` | 415 | `7,609` | Background |
| 8 | `com.android.phone` | 193 | `7,485` | Persistent |
| 9 | `com.android.inputmethod.latin` | 177 | `6,401` | Perceptible |
| 10 | `android.process.media` | 384 | `4,916` | A Services |

## 2. RAM Floor Caveat (`340 MB` Emulator vs `270 MB` Real Hardware)

Android Emulator `28.0.25` enforces a `340 MB` minimum RAM floor in `hardware-qemu.ini` even when both `hw.ramSize=270` and `-memory 270` are specified (`MemTotal: 341,560 kB`). Real GT-S5570I hardware exposes **~270 MB usable RAM** (`~70 MB` less than the emulator).

**Enforcement rule for M3/M4:** Treat the extra `70 MB` as a non-allocatable virtual GPU carveout headroom. Subtract `70 MB` from emulator `MemFree`/`MemAvailable` (i.e. keep `MemTotal - MemFree - Buffers - Cached` plus active PSS comfortably below `~200 MB` target ceiling) so any build validated on the emulator stays safe on real BCM21553 hardware.

## 3. Verified M2 Workbench Interface Spec

### A. Framebuffer (`/dev/graphics/fb0`)

- **Device node:** `/dev/graphics/fb0` (`crw-rw---- root graphics 29, 0`; readable by root ADB shell)
- **Sysfs values (`/sys/class/graphics/fb0/`):**
  - `virtual_size`: `240,640` (double-buffered vertical `240x320`)
  - `bits_per_pixel`: `16` (**RGB565**, 2 bytes/pixel, little-endian)
  - `stride`: `480` bytes/row
  - `modes`: `U:240x320p-1302`
  - `pan`: `0,320` (active display page starts at `y=320`; byte offset = `320 * 480 = 153,600` when `pan` is `0,320`, `0` when `pan` is `0,0`)
- **Single-frame byte size:** `240 * 320 * 2 = 153,600 bytes` (`150 KiB`)
- **Capture benchmark (`dd if=/dev/graphics/fb0 of=/data/local/tmp/fb0_test.raw bs=153600 count=1`):**
  - Read 1: `110.9 ms`
  - Read 2: `101.0 ms`
  - Read 3: `104.8 ms`
  - Verified `153,600 bytes` pulled, `94.4%` non-zero bytes (~`9-10 FPS` max via `dd`).
- **M2 note:** Read `pan` (or pull full `307,200` bytes and crop by `pan` y-offset) to avoid showing the back buffer page; alternatively use `screencap -p` -> `pull` when lossless PNG snapshots are desired (API 15 does **not** support `adb exec-out`).

### B. Input Device & Hardware Buttons

- **Single input device:** `/dev/input/event0` (`name="qwerty2"`, handlers `kbd mouse0 event0`)
- **Touchscreen axes (`EV_ABS` / `0003`):**
  - `0000` (`ABS_X`): `min 0, max 239`
  - `0001` (`ABS_Y`): `min 0, max 319`
  - `0002` (`ABS_Z` / pressure): `min 0, max 1`
- **Supported key event types:** `EV_KEY` (`405` code aliases), `EV_REL`, `EV_ABS`, `EV_SW`.
- **Verified key injection:** `adb -s <serial> shell input keyevent 82` (Menu) succeeded (`exit_code=0`, `1,243.1 ms` one-shot latency).
- **Standard Android API 15 keycodes for M2 hardware bar:**
  - Power: `26` (`KEYCODE_POWER`)
  - Volume Up: `24` (`KEYCODE_VOLUME_UP`)
  - Volume Down: `25` (`KEYCODE_VOLUME_DOWN`)
  - Menu: `82` (`KEYCODE_MENU`)
  - Home: `3` (`KEYCODE_HOME`)
  - Back: `4` (`KEYCODE_BACK`)
  - Note: For low-latency injection in M2, QEMU console `event send EV_KEY:<name>:1` / `:0` is also available once authenticated.

### C. QEMU Console Port (`127.0.0.1:5554`)

- **Authentication required:** Yes (`Android Console: Authentication required`). Token file is `%USERPROFILE%\.emulator_console_auth_token` (read locally in memory; **never** log or commit token contents).
- **Auth sequence:** Send `auth <token>\n`, expect `OK`.
- **Verified commands:** `help`, `avd name` (`tassve_ics_base`), `avd status` (`virtual device is running`), `event types`, `kill` (shuts down cleanly with zero leftover processes or `.lock` files).

### D. Snapshots vs. Disk Checkpoints

- **Live QEMU1 snapshots are NOT supported** on this AVD's block devices:
  - `avd snapshot list` -> `KO: No available block device supports snapshots`
  - `avd snapshot save m1_clean` -> returned misleading `OK`, but subsequent `avd snapshot list` still returned `KO: No block device can accept snapshots` and no snapshot file was created.
- **Working workflow (disk checkpoints):** Use [checkpoint_avd.ps1](https://github.com/Un920/tassve-emulator/blob/main/scripts/checkpoint_avd.ps1) while emulator is stopped (`save` / `restore` / `list`). Stores `userdata-qemu.img`, `cache.img`, and SHA256 `metadata.json` under `..\artifacts\checkpoints\<name>\`.
- **Saved baseline checkpoint:** `m1_clean` (`22.28 MB`)
  - `userdata-qemu.img`: `23,303,772 bytes` (`SHA256: 67A169F61502FD00F647F12D47B3FA5E1C660A00F4F7F24BA6379854B3CA261B`)
  - `cache.img`: `59,100 bytes` (`SHA256: BBCCC5F515E54A54C30EB115A03D1D0439FB4BCDD09FEA3614F9819251A1D6B2`)

## 4. `/proc/stat` Format Note (for M2 CPU Meter)

API 15 `/proc/stat` line 1 format: `cpu  <user> <nice> <system> <idle> <iowait> <irq> <softirq> <steal> <guest>`.
Example captured sample:
```text
stat1=cpu  3314 110 1509 44 0 3 7 0 0
stat2=cpu  3345 131 1530 79 0 3 7 0 0
```
CPU busy % = `((delta_total - (delta_idle + delta_iowait)) / delta_total) * 100`.
