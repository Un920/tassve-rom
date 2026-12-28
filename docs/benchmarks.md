# TassVE ROM — Benchmarks (Stock KitKat vs. Mini Pixel M4.5)

All measurements are captured via [scripts/bench_rom.ps1](../scripts/bench_rom.ps1) against isolated QEMU1 Classic (`-engine classic -gpu off -memory 270`) Android 4.4.4 KitKat (`API 19`) slots. Raw JSON/Markdown reports live under `..\artifacts\benchmarks\`.

---

## 1. Executive Summary — Stock KitKat (`M3.2`) vs. Latest (`M4.5`)

| Metric | Stock KitKat (`M3.2`) | TassVE Mini Pixel (`M4.5`) | Delta | % Change |
| --- | ---: | ---: | ---: | ---: |
| **Idle Total PSS** | `107.64 MB` | **`87.98 MB`** | **`-19.66 MB`** | **`-18.3%`** |
| **Idle ActiveUsed RAM** | `77.25 MB` | **`67.45 MB`** | **`-9.80 MB`** | **`-12.7%`** |
| **Headroom vs. 270 MB (Total PSS)** | `162.36 MB` | **`182.02 MB`** | **`+19.66 MB`** | **`+12.1%`** |
| **Headroom vs. 270 MB (ActiveUsed)** | `192.75 MB` | **`202.55 MB`** | **`+9.80 MB`** | **`+5.1%`** |
| **Post-Stress Total PSS** | `124.69 MB` | **`103.06 MB`** | **`-21.63 MB`** | **`-17.3%`** |
| **Post-Stress ActiveUsed RAM** | `93.66 MB` | **`78.78 MB`** | **`-14.88 MB`** | **`-15.9%`** |
| **Cold Boot (`sys.boot_completed=1`)** | `52.2 s` | `65.9 s`* | `+13.7 s` | `+26.2%` |
| **Launch: `Settings`** | `2,234 ms` | **`2,121 ms`** | **`-113 ms`** | **`-5.1%`** |
| **Launch: `Dialer`** | `1,903 ms` | **`1,648 ms`** | **`-255 ms`** | **`-13.4%`** |
| **Launch: `Calculator`** | `1,546 ms` | **`1,152 ms`** | **`-394 ms`** | **`-25.5%`** |
| **Launch: `Launcher`** | `0 ms` (`ok`) | **`0 ms` (`ok`)** | `0 ms` | `0.0%` |
| **`/system` Used / Free** | `261.9M` / `280.0M` | **`169.0M` / `372.9M`** | **`-92.9M`** | **`-35.5%`** |
| **Crashes (`fatal/anr/native/strict/sysui`)** | `0/0/0/4/0` | **`0/0/0/0/0`** | `-4 StrictMode` | Clean |
| **`LMK_KILLS`** | `0` | **`0`** | `0` | Clean |
| **CA Certs / TLS 1.2 Default** | `156` / `False` | **`174` / `True`** | `+18` roots | Modern HTTPS |

*\*`M4.5` cold boot (`65.9 s`) ran under higher host load following two-boot Dalvik dexopt; steady-state M3.5–M4.3 cold boots averaged `47.4–49.8 s` (`-4.6%` to `-9.2%` vs. stock `52.2 s`).*

For historical context, the unmodified **Android 4.0.4 ICS baseline (`tassve_ics_base`, M1)** recorded:
- Cold boot: `39.2 s` | Idle Total PSS: `126.38 MB` (`129,410 kB`) | Idle ActiveUsed: `105.46 MB` (`107,996 kB`) | `/system` used: `161M` (`yaffs2`)

---

## 2. Full Milestone-by-Milestone Progression

| Milestone | Cold Boot | Idle ActiveUsed | Idle Total PSS | 270 MB Headroom (Act / PSS) | Post-Stress ActiveUsed | Post-Stress Total PSS | Launch (`Set / Dial / Calc / Lnch`) | `/system` Used / Free | Crashes (`F/A/N/S/U`) | `LMK` | `CA` / `TLS1.2` |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | --- | --- | --- | ---: | --- |
| **Stock ICS (`tassve_ics_base`, M1)** | `39.2 s` | `105.46 MB` | `126.38 MB` | `164.54 / 143.62 MB` | — | — | — | `161.0M` / `614.0M` | — | — | — |
| **Stock KitKat (`M3.2`, `tassve_kk_base`)** | `52.2 s` | `77.25 MB` | `107.64 MB` | `192.75 / 162.36 MB` | `93.66 MB` | `124.69 MB` | `2234 / 1903 / 1546 / 0 ms` | `261.9M` / `280.0M` | `0/0/0/4/0` | `0` | `156 / No` |
| **M3.3 Tier 1** | `49.8 s` | `74.34 MB` | `105.39 MB` | `195.66 / 164.61 MB` | `91.07 MB` | `120.81 MB` | `3597 / 1500 / 1202 / 0 ms` | `237.5M` / `304.4M` | `0/0/0/0/0` | `0` | `174 / No` |
| **M3.4a Core Engine** | `47.6 s` | `72.22 MB` | `102.56 MB` | `197.78 / 167.44 MB` | `80.22 MB` | `109.06 MB` | `2843 / 1861 / 1300 / 0 ms` | `201.6M` / `340.3M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M3.4b UI & Apps** | `54.7 s` | `70.90 MB` | `99.13 MB` | `199.10 / 170.87 MB` | `75.94 MB` | `102.48 MB` | `4528 / 2297 / 1186 / 0 ms` | `205.2M` / `336.7M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M3.5 Final Polish & Soak** | `49.7 s` | `74.67 MB` | `101.29 MB` | `195.33 / 168.71 MB` | `81.36 MB` | `106.29 MB` | `1831 / 1833 / 1414 / 0 ms` | `190.4M` / `351.5M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.1 Pixel Foundation** | `47.7 s` | `75.91 MB` | `96.13 MB` | `194.09 / 173.87 MB` | `84.57 MB` | `109.73 MB` | `3807 / 2123 / 1425 / 0 ms` | `190.5M` / `351.4M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.2 Pixel SystemUI** | `49.7 s` | `75.88 MB` | `101.90 MB` | `194.12 / 168.10 MB` | `80.16 MB` | `104.82 MB` | `2481 / 1878 / 1447 / 0 ms` | `189.6M` / `352.3M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.3 Pixel Launcher** | **`47.4 s`** | **`67.09 MB`** | `91.21 MB` | **`202.91`** / `178.79 MB` | `80.26 MB` | `105.52 MB` | **`1481`** / `2321 / 1395 / n/a†` | `175.0M` / `366.9M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.4 Pixel Core Apps** | `64.2 s`‡ | `69.64 MB` | `94.45 MB` | `200.36 / 175.55 MB` | **`72.98 MB`** | **`96.69 MB`** | `1852 / 1797 / 1267 / 0 ms` | `172.5M` / `369.4M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.5 Essential Apps** | `65.9 s`* | `67.45 MB` | **`87.98 MB`** | `202.55` / **`182.02 MB`** | `78.78 MB` | `103.06 MB` | `2121` / **`1648`** / **`1152`** / `0 ms` | **`169.0M` / `372.9M`** | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.6A Pixel Shell Overhaul** | **`47.8 s`** | `72.50 MB` | `97.20 MB` | `197.50 / 172.80 MB` | `84.87 MB` | `109.78 MB` | **`1449`** / `1811` / **`1123`** / `0 ms` | `169.0M / 372.9M` | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |

*†M4.3 probe still targeted removed `launcher2.Launcher`; fixed in M4.4 to `com.tassve.launcher/.TassveLauncherActivity`.*
*‡M4.4 cold boot was a first-boot post-dexopt run.*

*Crash column abbreviations: `F` Fatal Exceptions, `A` ANRs, `N` Native Crashes, `S` StrictMode Hits, `U` SystemUI Crashes.*

---

## 3. APK Footprint Comparison (Stock KitKat vs. Mini Pixel)

| Component | Stock / Pre-M4 APK | Final Mini Pixel APK | Size Change | Notes |
| --- | ---: | ---: | ---: | --- |
| **Launcher** (`Launcher2` → `TassVELauncher`) | `15,426,846 B` (`14.71 MB`) | **`113,738 B` (`111.1 KB`)** | **`-99.3%`** | Pure-Java API 19, native Pixel widgets |
| **Clock** (`DeskClock` → `TassVEClock`) | `2,525,525 B` (`2.41 MB`) | **`33,253 B` (`32.5 KB`)** | **`-98.7%`** | Alarm + Timer + Stopwatch, `5.56 MB` PSS |
| **Music** (`Music` → `TassVEMusic`) | `788,924 B` (`770.4 KB`) | **`25,061 B` (`24.5 KB`)** | **`-96.8%`** | MediaStore + shade controls, `4.21 MB` PSS |
| **Calculator** (`Calculator` → `TassVECalculator`) | `325,247 B` (`317.6 KB`) | **`20,965 B` (`20.5 KB`)** | **`-93.6%`** | Live preview + scientific ops, `4.71 MB` PSS |
| **Wallpaper & style** (`TassVEStyle`, new) | — | **`29,157 B` (`28.5 KB`)** | `+28.5 KB` | Live theme hub, `4.18 MB` PSS |
| **Settings** (`Settings.apk`) | `6,405,172 B` (`6.11 MB`) | **`3,780,359 B` (`3.61 MB`)** | **`-41.0%`** | Deduplicated + Material Symbols badges |
| **SystemUI** (`SystemUI.apk`) | `2,186,407 B` (`2.09 MB`) | **`1,258,906 B` (`1.20 MB`)** | **`-42.4%`** | 2-stage wide-pill shade + OLED dark |
| **Keyguard** (`Keyguard.apk`) | `1,414,727 B` (`1.35 MB`) | **`1,402,022 B` (`1.34 MB`)** | `-0.9%` | Native `TextClock` + dark ring lock |
| **Dialer** (`Dialer.apk`) | `1,721,127 B` (`1.64 MB`) | **`1,652,017 B` (`1.58 MB`)** | `-4.0%` | Mini Pixel dark, green Call button |
| **Contacts** (`Contacts.apk`) | `1,492,001 B` (`1.42 MB`) | **`1,459,206 B` (`1.39 MB`)** | `-2.2%` | Mini Pixel dark, modern avatars |
| **Messaging** (`Mms.apk`) | `993,332 B` (`970.1 KB`) | **`967,740 B` (`945.1 KB`)** | `-2.6%` | Dark bubbles + compose pill, telephony intact |
| **Gallery** (`Gallery.apk`) | `651,968 B` (`636.7 KB`) | **`645,043 B` (`629.9 KB`)** | `-1.1%` | Dark surfaces, `android.media` preserved |
| **Keyboard** (`LatinIME.apk`) | `12,621,985 B` (`12.04 MB`) | **`12,606,673 B` (`12.02 MB`)** | `-0.1%` | Flat dark skin, 252 dicts byte-identical |
| **Framework** (`framework-res.apk`) | `11,041,175 B` (`10.53 MB`) | **`11,021,724 B` (`10.51 MB`)** | `-0.2%` | 110 compiled `npTc` drawables + 19 colors |
| **Browser** (`Browser.apk`) | `2,352,942 B` (`2.24 MB`) | `2,352,942 B` (`2.24 MB`) | `0.0%` | Left 100% stock |

---

## 4. Methodology & the 270 MB vs. 340 MB RAM Cap

- **Why we track against `270 MB` instead of `340 MB`:** Android Emulator `28.0.25` (QEMU1 Classic) enforces an internal `~340 MB` (`339,048 kB`) RAM floor even when `-memory 270` and `hw.ramSize=270` are set. Real **Samsung Galaxy Mini Plus (GT-S5570I)** hardware exposes only **~270 MB** of usable RAM (~`61–70 MB` less than the emulator).
- **Enforcement rule:** `bench_rom.ps1` reports `headroom = 270 MB - ActiveUsed` and `headroom = 270 MB - TotalPSS`, treating the emulator's extra ~`61 MB` as unavailable carveout headroom. Keeping `Idle Total PSS` at **`87.98 MB`** leaves **`182.02 MB`** free for foreground apps, telephony, and buffers on real BCM21553 hardware.
- **Launch latency:** Measured via `am start -W -n <component>` after unlocking Keyguard (`input keyevent 82`), using `TotalTime` (`ms`).
- **Two-boot steady-state protocol:** After deploying new or repacked APKs, `tassve_kk_mod` undergoes one cold boot to complete Dalvik dexopt into `/data/dalvik-cache`, followed by a second clean cold boot for `bench_rom.ps1`.
- **Raw M4.5 report:** `..\artifacts\benchmarks\m4_5_pixel_essential_apps_20261228_010336.{json,md}`.
