# TassVE Mini Pixel (Material You Dark) Design System & Customization Contract

Shared visual and runtime contract for **M4.1** (`framework-res.apk` + system font), **M4.2** (`SystemUI.apk` + `Keyguard.apk`), **M4.3** (`Launcher2.apk` + Pixel widgets), and **M4.4** (`Settings.apk` -> *Wallpaper & Style*).

Target hardware: **Samsung Galaxy Mini (GT-S5570I)** — `240x320` @ `120 dpi` (LDPI, `density = 0.75`, `1 dp = 0.75 px`), ARMv6 + VFP, `270 MB` RAM.

---

## 1. Color Tokens — Mini Pixel (Material You Dark)

### Neutral Surfaces (OLED-tuned)

| Token | Hex | ARGB (KitKat `TYPE_INT_COLOR`) | Usage |
| --- | --- | --- | --- |
| `surface_shade` | `#000000` | `0xFF000000` | Notification shade / Quick Settings backdrop, lockscreen tint base |
| `surface_window` | `#121116` | `0xFF121116` | `background_holo_dark`, `background_dark`, ActionBar solid fill, Settings/app window background |
| `surface_card` | `#1D1B24` | `0xFF1D1B24` | Elevated cards, `AlertDialog`, popups, menus, Toast background |
| `surface_pill` | `#2B2933` | `0xFF2B2933` | Inactive pills, switch off track, button normal, EditText container, progress track |
| `outline_divider` | `#3A3746` | `0xFF3A3746` | Subtle 1 px borders, list dividers, switch off outline |

### Typography / Ink Tokens

| Token | Hex | ARGB | Usage |
| --- | --- | --- | --- |
| `ink_primary` | `#F4EFF4` | `0xFFF4EFF4` | Primary titles, body text (`bright_foreground_dark`, `primary_text_holo_dark` target) |
| `ink_secondary` | `#B5B0C0` | `0xFFB5B0C0` | Summaries, secondary metadata (`dim_foreground_dark`) |
| `ink_hint` | `#847F90` | `0xFF847F90` | Input hints, timestamps (`hint_foreground_holo_dark`) |
| `ink_disabled` | `#6E697A` | `0xFF6E697A` | Disabled labels (`80%` alpha on icons/thumbs) |

### Default Accent Seed — Pixel Lavender

| Token | Hex | ARGB | Usage |
| --- | --- | --- | --- |
| `accent_primary` | `#D0BCFF` | `0xFFD0BCFF` | Active switches, check/radio fill, slider/progress fill, focused underline, overscroll glow, links |
| `accent_on_primary` | `#381E72` | `0xFF381E72` | Ink/icon/thumb checkmark drawn on top of `accent_primary` |
| `accent_container` | `#4F378B` | `0xFF4F378B` | Active tonal container, pressed/selected highlights (or alpha `0x44` of `accent_primary`) |
| `accent_highlight` | `#66D0BCFF` | `0x66D0BCFF` | Text selection highlight (`highlighted_text_holo_dark`) |
| `accent_pressed` | `#33D0BCFF` | `0x33D0BCFF` | List pressed / ripple-like flat tonal highlight |

### Curated Material You Presets (for M4.4 *Wallpaper & Style*)

| Preset ID | Label | `primary` | `on_primary` | `container` |
| --- | --- | --- | --- | --- |
| `lavender` *(default)* | Pixel Lavender | `#D0BCFF` | `#381E72` | `#4F378B` |
| `blue` | Pixel Blue | `#8AB4F8` | `#0B2E5C` | `#24477A` |
| `mint` | Mint | `#7DD9B2` | `#003826` | `#1C5440` |
| `coral` | Coral | `#FFB4AB` | `#5F1412` | `#7E2926` |
| `amber` | Amber | `#F5C36B` | `#442B00` | `#63420A` |
| `rose` | Rose | `#F2B8D4` | `#4E1734` | `#6B2D4E` |
| `monochrome` | Monochrome | `#E2E2E6` | `#26262B` | `#424249` |

All 7 presets maintain high contrast (`>= 4.5:1`) between `primary`/`on_primary` and `primary`/`surface_window`.

---

## 2. LDPI Spacing, Radii & Component Sizing (`240x320` @ `120 dpi`)

Because `1 dp = 0.75 px` on LDPI, rounded shapes and stroke weights must snap cleanly to whole pixels without blurry half-pixel fringes.

| Primitive | Radius (dp) | Size / Stroke Notes (`px` at 120 dpi) |
| --- | --- | --- |
| Elevated Cards | `14-16 dp` | `10-12 px` corner radius; `1 px` `#3A3746` border |
| Dialogs / Menus | `16 dp` | `12 px` corner radius; `#1D1B24` fill, `1 px` `#3A3746` border, compact padding |
| Pills / Buttons / Inputs | `16-20 dp` | Full-capsule ends (`h / 2`), flat fill, zero Holo bevels |
| Toast | `18 dp` | Full-capsule pill `#1D1B24` + `1 px` `#3A3746` border; compact `12px x 6px` inner padding |
| Switch | capsule | Track `#2B2933` + `1 px` `#3A3746` (off) / `#D0BCFF` (on); circular thumb `#938F99` (off) / `#381E72` (on) |
| Checkbox | `4 dp` | `14x14 px` box (`3 px` corner radius); `#847F90` outline (off) / `#D0BCFF` fill + `#381E72` check (on) |
| Radio button | circle | `14x14 px` ring; `#847F90` ring (off) / `#D0BCFF` ring + inner dot (on) |
| Progress / SeekBar | capsule | Thick rounded track (`4 px` `#2B2933`, `#D0BCFF` fill); circular thumb (`10-12 px` `#D0BCFF`) |
| List Dividers | flat | `1 px` `#2B2933` / `#3A3746` hairline (subtle, never harsh white) |
| Typography Target | `9-12 sp` | Hint-tuned static TTF (`Inter` or `Plus Jakarta Sans` selected in M4.1 A/B test) |

---

## 3. ROM-Wide Customization Contract

### `Settings.System` Keys

Initialized by `patches\m4_1\01_seed_customization_defaults.ps1`. Consumers read these keys at startup and on theme broadcast.

| Key | Type | Allowed Values | Default | Consumers |
| --- | --- | --- | --- | --- |
| `tassve_accent_color` | string (hex) | `#RRGGBB` | `#D0BCFF` | M4.2 SystemUI, M4.3 Launcher/Widgets, M4.4 Settings |
| `tassve_accent_on_color` | string (hex) | `#RRGGBB` | `#381E72` | M4.2 SystemUI, M4.3 Launcher/Widgets, M4.4 Settings |
| `tassve_icon_shape` | string | `circle` \| `squircle` \| `rounded_square` \| `square` | `squircle` | M4.3 Launcher, M4.4 Settings |
| `tassve_themed_icons` | int | `0` \| `1` | `0` | M4.3 Launcher, M4.4 Settings |
| `tassve_show_search_bar` | int | `0` \| `1` | `0` *(hidden)* | M4.3 Launcher, M4.4 Settings |
| `tassve_drawer_blur` | int | `0` \| `1` | `1` *(frosted)* | M4.3 Launcher, M4.4 Settings |
| `tassve_clock_widget_style` | string | `stacked` \| `scalloped_analog` \| `minimal` | `stacked` | M4.3 Widgets, M4.4 Settings |
| `tassve_qs_compact_tiles` | int | `2`..`6` | `4` | M4.2 SystemUI, M4.4 Settings |
| `tassve_anim_scale` | float (string) | `0.0` \| `0.5` \| `1.0` | `0.5` | M4.4 Settings (syncs `Settings.Global` animation scales) |

### Live Update Broadcast

- **Action:** `com.tassve.ACTION_THEME_CHANGED`
- **Sender:** M4.4 *Wallpaper & Style* (or `adb shell am broadcast -a com.tassve.ACTION_THEME_CHANGED`)
- **Optional Extras:**
  - `accent_color` (`String`, `#RRGGBB`)
  - `accent_on_color` (`String`, `#RRGGBB`)
  - `icon_shape` (`String`)
  - `themed_icons` (`int`, `0|1`)
  - `show_search_bar` (`int`, `0|1`)
  - `drawer_blur` (`int`, `0|1`)
  - `clock_widget_style` (`String`)
  - `qs_compact_tiles` (`int`)
  - `anim_scale` (`float`)
- **Contract Rule:** Receivers must re-read `Settings.System` if extras are omitted, fall back cleanly to the defaults above on invalid/missing values, and never allocate full-screen ARGB_8888 bitmaps needlessly on 270 MB RAM.
