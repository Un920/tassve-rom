# Milestone 4.7D-2 — APK-Inspected 1:1 Pixel Phone & In-Call Screen Rebuild

Executed on 2026-12-30 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and the host Android SDK were untouched.

## 1. Real Google Phone APK Inspection (`com.google.android.dialer` v250)

Disassembled `..\artifacts\m4_ref\google_phone.apk` (68,162,009 B, Material 3 Expressive v250) into `..\artifacts\m4_ref\google_phone_src\` via `apktool_2.12.1.jar -s`:

- **Main shell & navigation** (`layout/0x7f0e00da.xml`, `menu/0x7f100009.xml`, `layout/0x7f0e00d8.xml`): `DrawerLayout` + `NavigationView` (`"Phone"` header) and 4-tab `BottomNavigationView` (`Home`, `Contacts`, `Keypad`, `Voicemail`, `minHeight=64dp`).
- **Grouped M3 Recents cards** (`layout/0x7f0e004d.xml`): accent `date_group_label`, `MaterialCardView` (`cornerRadius=28dp`, `marginBottom=2dp`, `marginStart/End=12dp`, `cardElevation=0dp`), circular avatar + call-back action + expandable detail container.
- **Dialpad & keys** (`layout/0x7f0e0093.xml`, `0x7f0e00ca.xml`, `0x7f0e00cd.xml`): rounded dialpad sheet, centered digits + T9 letters, green Call pill (`#1E8E3E` from `0x7f06008e`).
- **In-Call & Incoming** (`layout/0x7f0e00db.xml`, `0x7f0e013b.xml`, `0x7f0e01d2.xml`, `0x7f0e029a.xml`, `0x7f0e02b8.xml`, `0x7f0e02d0.xml`): red End Call pill (`#D93025` from `0x7f060098`), toggleable action pills, clean caller identity grid without dated `"Call from"` text clutter.
- **Exact vector paths extracted** via [gen_gphone_assets.py](../patches/m4_7d2/gen_gphone_assets.py) (rasterized via `resvg-py` to 46 crisp LDPI PNGs): `home` (`0x7f080287`), `contacts` (`0x7f080274`), `keypad_tab` (`0x7f08023e`), `voicemail` (`0x7f08035d`), `phone` (`0x7f08014d`), `call_end` (`0x7f080145`), `add_call` (`0x7f080142`), `keypad` (`0x7f080478`), `mute`/`mute_on` (`0x7f08048f`/`0x7f0802af`), `speaker`/`speaker_on` (`0x7f0804b1`/`0x7f080361`), `hold` (`0x7f080494`), `swap` (`0x7f0804aa`), `merge` (`0x7f080469`), `backspace` (`0x7f080464`), `close` (`0x7f080474`), `more_vert` (`0x7f080492`), `star` (`0x7f0804a9`), `voice_search` (`0x7f08048e`), `person_add` (`0x7f080497`).

## 2. Rebuilt `TassVEPhone.apk` (`55,532 B` / `54.2 KB`, DEX `48,368 B`, SHA-256 `9F5559915A79`)

Pure zero-dependency API 19 Java in [PhoneActivity.java](../patches/m4_6b/phone_src/src/com/tassve/phone/PhoneActivity.java) + [M3RoundedBg.java](../patches/m4_6b/phone_src/src/com/tassve/phone/M3RoundedBg.java) built via [build_phone.ps1](../patches/m4_7d2/build_phone.ps1):

- Top capsule **Search pill** (`#1D1B24`) with hamburger nav drawer trigger, live contact/recents search, mic/clear buttons.
- Slide-in **Navigation Drawer** (`Phone` header, **Contacts**, **Settings**, **Clear call history** with M3 confirm dialog).
- Compact 4-tab **M3 Bottom Navigation Bar** (`Home | Contacts | Keypad | Voicemail`) with sliding animated active pill indicator and Shared X-Axis transitions.
- **Home tab**: Favorites / Quick dial horizontal avatar carousel + stacked grouped M3 Recents cards (`14px` outer corners, `3px` inner corners, `2px` gap), call count grouping (`5551234 (2)`), direction glyph, expandable `Call` / `Text` / `Copy` quick actions.
- **Contacts tab**: alphabetical grouped M3 cards + `+` contact add FAB.
- **Keypad tab**: slide-up rounded `#1D1B24` dialpad sheet, tappable suggested contact match pill, dead-center auto-sizing scrollable digits (`123456789012`, zero clipping), pure-`Canvas` tactile capsule-to-squircle keys, signature green `Call` pill (`#1E8E3E`).
- **Voicemail tab**: clean M3 empty state + `Call voicemail` pill (`*86`).
- Live `com.tassve.ACTION_THEME_CHANGED` + `Settings.Global.animator_duration_scale` reactivity.

## 3. Rebuilt Live In-Call & Incoming Call UI (`Dialer_m4_7d2.apk`, `1,680,819 B`, `arsc_mod4=0`, SHA-256 `869BF8A0904D`)

Pure API 19 Java overlay (`com.tassve.incall.*`: [TassveInCallUI.java](../patches/m4_7d2/incall_src/com/tassve/incall/TassveInCallUI.java), [TassveMorphPill.java](../patches/m4_7d2/incall_src/com/tassve/incall/TassveMorphPill.java), [TassveIncomingSwipeView.java](../patches/m4_7d2/incall_src/com/tassve/incall/TassveIncomingSwipeView.java)) wired via minimal 1-line surgical hooks in `InCallActivity`, `AnswerFragment`, `CallCardFragment`, and `CallButtonFragment` ([patch_incall_smali.py](../patches/m4_7d2/patch_incall_smali.py), [patch_dialer_m4_7d2.ps1](../patches/m4_7d2/patch_dialer_m4_7d2.ps1)), preserving 100% of real KitKat telephony/RIL/audio/DTMF/hold/swap/add/merge logic for real GT-S5570I hardware:

- **Active In-Call screen**: top status (`Connected`) + accent call timer pill (`00:01` / `00:09`), centered unclipped concentric glowing avatar halo (`112px` container, `setClipChildren(false)`), bold caller name/number, 4 pure-`Canvas` **shape-morphing pill toggles** (`Keypad`, `Mute`, `Speaker`, `More` -> bottom sheet for Hold/Add/Swap/Merge) that morph from oval (`h/2`) to rounded squircle (`9px`) + live accent fill when toggled, larger rounded red `End Call` pill (`#D93025`, `98x40px`).
- **Inline DTMF keypad sheet**: slide-up `#1D1B24` rounded sheet with dead-center digits (`234`), close `X`, 4x3 pill keys forwarding directly to KitKat's real `DialpadKeyButton` views, top timer still visible, red End Call pill at bottom.
- **Incoming Call screen**: clean `"Incoming call"` header, pulsing halo avatar, bold caller number (`555-1234`, zero `"Call from"` clutter), `"Message"` quick-reply chip, authentic horizontal **swipe-to-answer/decline pill track** (red Decline left, draggable pulsing puck center with animated outward chevrons, green Answer right) **plus single-tap** fallback on Decline/Answer circles.

## 4. Verification & Metrics

- **Benchmark (`m4_7d2_pixel_phone_1to1_20261230_024937`):**
  - Cold boot: **`47.8 s`**
  - Idle ActiveUsed: **`73.76 MB`** (`196.24 MB` headroom vs 270 MB cap); Idle Total PSS: **`98.87 MB`** (`171.13 MB` headroom)
  - Stress ActiveUsed: **`80.01 MB`**; Stress PSS: **`102.8 MB`**; `LMK_KILLS=0`
  - Launch latency: `Settings: 1,170 ms`, `Phone: 3,255 ms`, `Calculator: 1,067 ms`, `Launcher: 0 ms`
  - `/system` used/free: **`167.3M` / `374.6M`**
  - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`8` pre-existing emulator hw log loops)
  - TLS: `TLS 1.2` default (`[TLSv1, TLSv1.1, TLSv1.2]`), `174` CA roots
- **Live proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7d2_phone_home.png` (Home tab: Search pill, Quick dial, grouped M3 Recents, 4-tab bottom nav)
  - `m4_7d2_phone_drawer.png` (Nav drawer: Contacts, Settings, Clear call history)
  - `m4_7d2_phone_keypad.png` (Rounded Keypad sheet, centered `123456789012`, zero clipping)
  - `m4_7d2_phone_theme.png` (Live `ACTION_THEME_CHANGED` switch to Mint `#7DD9B2`)
  - `m4_7d2_incall_888.png` (Live active call `888`, unclipped concentric halo, oval pills, red End Call)
  - `m4_7d2_incall_toggled.png` (Mute + Speaker toggled into rounded squircles)
  - `m4_7d2_incall_dtmf.png` (Inline DTMF sheet, centered `234`, visible `00:19` timer)
  - `m4_7d2_incoming_check.png` (Live `gsm call 5551234` Incoming Call screen with swipe + single-tap track; final `m4_7d2_incoming.png` captured during screen transition frame)
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Backups & Rollback:** Pre-M4.7D-2 Phone & Dialer sources/APKs + SHA-256 manifest (10 files) in `..\artifacts\backups_m4_7d2\phone_incall\`; rollback via [rollback_m4_7d2.ps1](../patches/m4_7d2/rollback_m4_7d2.ps1). Clock backups in `..\artifacts\backups_m4_7d2\clock_src\` untouched.
- **Deploy:** [apply_m4_7d2.ps1](../patches/m4_7d2/apply_m4_7d2.ps1).
