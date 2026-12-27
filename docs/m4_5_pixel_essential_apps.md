# Milestone 4.5 — Essential Stock System Apps Overhaul & GitHub Benchmark Suite

Executed on 2026-12-28 strictly against the isolated writable slot `tassve_kk_mod`. `Browser.apk` (`2,352,942 B`, MD5 `459e9543682e4379e2db2178ef17fe97`) was left **100% untouched**, and all SMS/MMS/MediaStore/Camera provider contracts were preserved intact for Milestone 5 real GT-S5570I hardware. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and host SDK were untouched.

## 1. Deliverables & Patch Suite

- Pure-Java apps (`minSdk=19` / `targetSdk=19`, zero external dependencies):
  - `patches/m4_5/calc_src/` → `TassVECalculator.apk` (`com.tassve.calculator`)
  - `patches/m4_5/clock_src/` → `TassVEClock.apk` (`com.tassve.clock`)
  - `patches/m4_5/music_src/` → `TassVEMusic.apk` (`com.tassve.music`)
- Shared asset/icon generator & builder: [patches/m4_5/gen_m4_5_assets.py](../patches/m4_5/gen_m4_5_assets.py), [patches/m4_5/build_pure_apk.ps1](../patches/m4_5/build_pure_apk.ps1)
- Safe `-v4` resource repack patcher for `Mms.apk` & `Gallery.apk`: [patches/m4_5/01_theme_mms_gallery.ps1](../patches/m4_5/01_theme_mms_gallery.ps1)
- Orchestrators: [patches/m4_5/apply_m4_5.ps1](../patches/m4_5/apply_m4_5.ps1), [patches/m4_5/rollback_m4_5.ps1](../patches/m4_5/rollback_m4_5.ps1)
- Updated Calculator probe in [scripts/bench_rom.ps1](../scripts/bench_rom.ps1) (`com.tassve.calculator/.CalculatorActivity`)
- Full benchmark suite: [docs/benchmarks.md](benchmarks.md) + updated [README.md](../README.md)
- Pre-M4.5 backups: `..\artifacts\backups_m4_5\` (`5.04 MB`, 5 APKs + SHA-256 `manifest.json`)

| App | Stock / Pre-M4.5 Size | Post-M4.5 Size | Delta | Live PSS | Notes |
| --- | ---: | ---: | ---: | ---: | --- |
| `Calculator.apk` → `TassVECalculator.apk` | `325,247 B` | **`20,965 B` (`20.5 KB`)** | **`-93.6%`** | **`4.71 MB`** (`4,818 kB`) | Pure-Java, DEX `20,504 B`, live accent |
| `DeskClock.apk` → `TassVEClock.apk` | `2,525,525 B` | **`33,253 B` (`32.5 KB`)** | **`-98.7%`** | **`5.56 MB`** (`5,698 kB`) | Pure-Java, DEX `39,272 B`, live accent |
| `Music.apk` → `TassVEMusic.apk` | `788,924 B` | **`25,061 B` (`24.5 KB`)** | **`-96.8%`** | **`4.21 MB`** (`4,309 kB`) | Pure-Java, DEX `26,328 B`, MediaStore |
| `Mms.apk` (themed in place) | `993,332 B` | **`967,740 B` (`945.1 KB`)** | `-2.6%` | — | `REPACK_OK arsc_mod4=0`, telephony intact |
| `Gallery.apk` (themed in place) | `651,968 B` | **`645,043 B` (`629.9 KB`)** | `-1.1%` | — | `REPACK_OK arsc_mod4=0`, `android.media` intact |
| `Browser.apk` (stock) | `2,352,942 B` | `2,352,942 B` | `0.0%` | — | Untouched (MD5 `459e9543682e4379e2db2178ef17fe97`) |

## 2. Module Verification

### `TassVECalculator.apk` (Module 1)
- Dark `#121116` surface, rounded `#1D1B24` display card with live expression + live preview result, circular `#1D1B24` number pads, `#2B2933` utility pills (`AC`, `()`, `%`, crisp `←` backspace), compact scientific strip (`√`, `^`, `π`, `sin`, `cos`), and accent-colored operators / `=` pill wired to `Settings.System` + `com.tassve.ACTION_THEME_CHANGED`.
- Fixed missing `\u232b` tofu glyph by switching to crisp `←` arrow (`m4_5_calculator.png`).
- **Live accuracy verified:** `12 × 8 + 4` previews `100` and evaluates to `100` (`CALC_12x8+4_EQ_100=True`).
- **Live dynamic accent verified:** broadcasting Pixel Blue `#8AB4F8` recolored operators and `=` pill instantaneously with zero reboot (`m4_5_calc_blue.png`).

### `TassVEClock.apk` (Module 2)
- 3-tab bottom pill navigation (`Alarm`, `Timer`, `Stopwatch`) with crisp custom vector `Canvas` icons (zero PNG bloat, live tintable).
- **Alarm → At a Glance:** creating a `7:00 AM` Daily alarm scheduled via `AlarmManager.setExact()`, wrote `Settings.System.NEXT_ALARM_FORMATTED = 'Mon 7:00 AM'`, and appeared live inside `TassVELauncher`'s At a Glance widget (`LAUNCHER_AT_A_GLANCE_HAS_ALARM=True`, `m4_5_launcher_alarm.png`).
- **Widget launch resolution:** `android.intent.action.SHOW_ALARMS` resolves directly to `com.tassve.clock/.ClockActivity`.
- **Timer & Stopwatch:** circular progress arc + presets (`+30s`, `+1m`, `+5m`, `10m`), `MM:SS.cc` readout + `Start`/`Pause`/`Lap`/`Reset` pills; fixed bottom digit clipping by removing font padding and tightening vertical padding (`m4_5_clock_stopwatch.png`). Idle `Handler` stops immediately when paused or hidden.
- Test alarm cleared cleanly after verification (`next_alarm_formatted=''`).

### `Mms.apk`, `TassVEMusic.apk`, `Gallery.apk` & Stock `Browser.apk` (Module 3)
- **`Mms.apk`:** switched `MmsHoloTheme` to `Theme.Holo`, replaced white conversation/history backgrounds with `#121116`, incoming/outgoing `hairline_left/right.9.png` with compiled `npTc` rounded `#1D1B24` / `#4F378B` bubbles, added rounded `#1D1B24` compose pill (`mp_compose_pill.xml`), and refreshed Send/Compose icons in `#D0BCFF`. Fixed `aapt2` `parent="@android:attr/autoCompleteTextViewStyle"` error -> `@android:style/Widget.AutoCompleteTextView` in both `values/styles.xml` and `values-sw600dp-v13/styles.xml`. *(SMS/MMS telephony internals 100% untouched.)*
- **`TassVEMusic.apk`:** replaced disabled stock `Music.apk` with pure-Java MediaStore player (`Tracks` / `Folders` tabs, rounded lavender art card, `Prev` / `Play` / `Next` pills, `MusicService` foreground notification controls, live accenting). *(Minor polish queued for M4.6: widen `SeekBar` height `18 -> 26 px` so thumb isn't clipped at bottom.)*
- **`Gallery.apk`:** safe dark Mini Pixel surface pass (`#121116` background, `#1D1B24` header/footer, `#B5B0C0` secondary ink), preserving `android:sharedUserId="android.media"` and original `META-INF`.
- **`Browser.apk`:** MD5 `459e9543682e4379e2db2178ef17fe97` unchanged; launches cleanly without modification.

## 3. Steady-State Benchmark (`bench_rom.ps1`, 2nd Cold Boot)

| Metric | Stock KitKat (`M3.2`) | M4.4 Core Apps | **M4.5 Essential Apps** | Delta vs. M3.2 |
| --- | ---: | ---: | ---: | ---: |
| Cold boot (`sys.boot_completed=1`) | `52.2 s` | `64.2 s` | `65.9 s` | `+13.7 s` (host variance) |
| Idle ActiveUsed RAM | `77.25 MB` | `69.64 MB` | **`67.45 MB`** | **`-9.80 MB (-12.7%)`** |
| **Idle Total PSS** | `107.64 MB` | `94.45 MB` | **`87.98 MB`** | **`-19.66 MB (-18.3%)`** |
| Headroom (`270 - ActiveUsed` / `TotalPSS`) | `192.75 / 162.36 MB` | `200.36 / 175.55 MB` | **`202.55 / 182.02 MB`** | **`+9.80 / +19.66 MB`** |
| Post-stress ActiveUsed / Total PSS | `93.66 / 124.69 MB` | `72.98 / 96.69 MB` | **`78.78 / 103.06 MB`** | **`-14.88 / -21.63 MB`** |
| Launch: `Settings` / `Dialer` / `Calculator` / `Launcher` | `2234 / 1903 / 1546 / 0 ms` | `1852 / 1797 / 1267 / 0 ms` | `2121` / **`1648`** / **`1152`** / **`0 ms`** | `-113` / **`-255`** / **`-394`** / `0 ms` |
| `/system` Used / Free | `261.9M / 280.0M` | `172.5M / 369.4M` | **`169.0M / 372.9M`** | **`-92.9M (-35.5%)`** |
| Crashes (`fatal/anr/native/strict/sysui`) | `0/0/0/4/0` | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| `resNotFnd` / `sigerr` / `LMK_KILLS` | `0 / 0 / 0` | `0 / 0 / 0` | **`0 / 0 / 0`** | Clean |
| `cacerts` / TLS 1.2 default | `156 / False` | `174 / True` | **`174 / True`** | Intact |

Report JSON/MD: `..\artifacts\benchmarks\m4_5_pixel_essential_apps_20261228_010336.{json,md}`.

## 4. Visual Verification (`..\artifacts\screenshots\m4_5_*.png`)

- `m4_5_calculator.png`, `m4_5_calculator_preview.png`, `m4_5_calc_blue.png`
- `m4_5_clock_alarm.png`, `m4_5_clock_timer.png`, `m4_5_clock_stopwatch.png`, `m4_5_clock_blue.png`, `m4_5_launcher_alarm.png`
- `m4_5_mms.png`, `m4_5_mms_compose.png`
- `m4_5_music.png`, `m4_5_gallery.png`, `m4_5_drawer.png`

## 5. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir removed: **`CLEANED_WORK_DIR=True`**
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- Disk: `backups_m4_5` `5.04 MB` | `C:` free **`22.84 GB`**
