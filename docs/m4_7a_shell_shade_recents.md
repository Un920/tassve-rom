# Milestone 4.7A — Google Sans Flex, True Transparent Pixel Status Bar, Rebuilt Shade, Recents & Motion

Executed on 2026-12-28 strictly against the isolated writable slot `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and the host Android SDK were untouched.

Scope covered exclusively **Issues #1, #2, #3, #14, #15, #16, #23, #25, #26**, and SystemUI's **#30** dialogs.

## 1. Module 1 — Authentic Google Sans Flex System Font (#3)

- Downloaded official OFL-1.1 release `GoogleSansFlex-v6.000.Android.zip` (`1,799,362 B`, `GoogleSansFlex-Regular.ttf`) from `github.com/googlefonts/googlesans-flex` into `..\artifacts\m4_assets\fonts\google_sans_flex\` (outside Git).
- Instantiated 14 pure static API-19-compatible TTFs using `fontTools.varLib.instancer` (`patches/m4_7a/gen_google_sans_fonts.py`) pinned to `opsz=18`, `ROND=0`, `SPAC=0`, `hhea=(1932, -572, 0)` (`hhea_ratio=1.252`, zero vertical clipping):
  - Normal (`wdth=100`): Regular (`400`), Medium (`500`), Bold (`700`), Light (`300`), Thin (`200`)
  - Italic (`wdth=100, slnt=-10`): Italic, MediumItalic, BoldItalic, LightItalic, ThinItalic
  - Condensed (`wdth=85`): Regular, Bold, Italic, BoldItalic
- Verified every TTF has TrueType magic `00 01 00 00` and zero variation tables (`fvar=False`, `gvar=False`).
- Installed into `/system/fonts/Roboto*.ttf` and added a `sans-serif-medium` family in `/system/etc/system_fonts.xml`. Preserved `DroidSans.ttf -> Roboto-Regular.ttf`, `DroidSans-Bold.ttf -> Roboto-Bold.ttf` symlinks, and all non-Latin, mono, and emoji fonts.

## 2. Module 2 — 100% Transparent Pixel Status Bar, Left Clock & Material Symbols (#2, #3)

- **Root cause of dark gradient band (#2):** Even after M4.6A enabled `BarTransitions.HIGH_END = true`, `BarTransitions$BarBackgroundDrawable.draw()` still applied `const/16 v4, 0x88` (53% alpha dark gradient scrim) in `MODE_TRANSLUCENT`. Patched to `const/4 v4, 0x0` (`#00000000`, 0% alpha) and set `system_bar_background_semi_transparent=#00000000`, keeping `system_bar_background_opaque=#ff121116` for opaque dark apps.
- **Top-left Pixel clock (#3):** Moved `@id/clock` in `status_bar.xml` to the first child of `status_bar_contents` (`gravity="start|center_vertical"`, Google Sans Medium via `PixelFont.applyMedium()`), with notification icons flowing cleanly to its right. Removed KitKat's `-6.0dip` overlap in `signal_cluster_view.xml` and sized signal/Wi-Fi/airplane glyphs cleanly to `14.5dip`.
- **Root cause of legacy Battery & status icons (#3):** KitKat's `BatteryMeterView` draws procedurally on `Canvas` rather than from PNGs, and M4.6A wrote status icons only into `drawable-mdpi-v4/` instead of `drawable-mdpi`, `drawable-hdpi`, `drawable-xhdpi`, and `drawable-ldrtl-*` buckets.
  - Replaced `BatteryMeterView.draw(Canvas)` with a delegation to pure Java `PixelBatteryRenderer.draw()` rendering a sleek modern Pixel vertical pill battery with rounded cap, subtle translucent track, crisp level fill (`#F2B8B5` low <= 15%), and transparent `PorterDuff.Mode.CLEAR` lightning bolt cutout when charging.
  - Fetched **50 official Google Material Symbols Rounded 24px SVGs** from `fonts.gstatic.com` (`..\artifacts\m4_assets\icons_ms_rounded\`), rasterized via `resvg-py`, and injected **198 PNG overrides** across all density buckets (`drawable-mdpi`, `drawable-hdpi`, `drawable-xhdpi`, `drawable-ldrtl-mdpi`, `drawable-ldrtl-hdpi`, `drawable-ldrtl-xhdpi`).

## 3. Module 3 — Rebuilt OLED Pixel Notification Shade & M3 Modal Dialogs (#25, #26, #30)

- Ground-up rebuilt `MiniPixelController.java` + `status_bar_expanded.xml` + `status_bar_expanded_header.xml`:
  - Pure OLED `#000000` backdrop; removed KitKat's bottom `mHandleBar` draw inside `NotificationPanelView.draw()`.
  - Compact header (`Mon, December 28` left in Google Sans Medium, dynamic battery/network status right).
  - **Stage 1:** 2×2 wide Material 3 Quick Settings pills (`38dp` tall, `19dp` full-pill radius, `#1F1E25` inactive with **zero border**, dynamic accent active fill with on-accent ink/icon — tested live with user's `#FFB4AB` Coral accent).
  - **Stage 2 (1:1 finger-tracked vertical expansion):** Smoothly grows/fades the thick full-height `BrightnessPillView` (`28dp` tall, `#2B2933` track, full-height accent fill, centered official Material Symbols `light_mode` sun glyph) + full 2×4 QS grid + circular tonal Settings/Edit/Power footer buttons (`32dp`). Hooks `PhoneStatusBar.makeExpandedInvisible()` -> `resetCollapsed()` so every fresh pull-down starts cleanly at Stage 1.
  - **Notification cards (#25):** Stripped legacy KitKat `notification_bg` square gray boxes and `notification_template_icon_bg` square icon plates recursively across both `expanded` and `bigContentView` trees inside `BaseStatusBar.inflateViews()`. Styled cards as clean `18dp` rounded `#1C1B22` surfaces (zero border) with circular `#2B2933` icon badges and Google Sans typography.
  - **Conditional `"Clear all"` pill:** Driven directly by `PhoneStatusBar.setAreThereNotifications()` via `NotificationData.hasClearableItems()` -> strictly `View.GONE` when zero clearable notifications exist.
  - **Pure M3 modal dialogs (#30):** Verified zero `AlertDialog` references remain in `SystemUI.apk`. Rebuilt both **Edit Quick Settings** (official Material Symbols up/down arrows, Stage-1 peek dot indicators, filled `"Done"` pill) and **Bluetooth Quick Dialog** (`N/A`/`On`/`Off` pill toggle, paired devices, tonal `"Pair new"` + filled `"Done"` pills) as `26dp` rounded `#211F26` modal cards with **zero border, zero horizontal Holo divider line**, dimmed backdrop, and smooth `0.92 -> 1.0` scale + fade entrance.

## 4. Module 4 — Recents Carousel Fix & Pixel Motion (#1, #14, #15, #16, #23)

- **Recents edge-to-edge fitting (#1):** KitKat's `RecentsPanelView.updateThumbnail()` forced `ScaleType.MATRIX` against legacy `120dp` dimensions, shrinking thumbnails into the top-left corner. Replaced with pure-Java `RoundedThumbDrawable` (`BitmapShader` + `CENTER_CROP` matrix + silky anti-aliased `14dp` rounded corners) inside `176×235dp` (`3:4`) card frames, removing KitKat's boxed thumbnail frame and callout line. Updated `RecentsHorizontalScrollView` side padding to `58dp` and centered the most recent card on open.
- **Recents `"Clear all"` & empty state (#14):** Flat M3 tonal pill (`#2B2933` fill, dynamic accent Google Sans Medium text, zero border/shadow, exact centering), strictly `View.GONE` when task count is 0 via `RecentsPanelView.updateUiElements()`. Replaced Holo blue empty text with centered Google Sans Medium `"No recent items"`.
- **Pixel transitions (#15, #16, #23):**
  - App open (#15): Compiled 12 Pixel cubic-decelerate transition XMLs into `framework-res.apk` (`activity_open/close`, `task_open/close`, `wallpaper_open/close`, `arsc_mod4=0`) and synced `TassVELauncher` `mHomeLayer` scale (`1.0 -> 0.94`) & alpha (`1.0 -> 0.72`).
  - Home return (#16): Added lightweight `AppReturnMorphOverlay.java` in `TassVELauncher` that smoothly shrinks a rounded window card into the exact screen bounds of the app's icon when present on the current Home page (or scales down toward center + fades out when launched from Drawer/another page), while zooming `mHomeLayer` back `0.94 -> 1.0`.
  - Recents transition (#23): Replaced empty `recents_launch_from_launcher_enter.xml` and legacy fades with Pixel `1.10 -> 1.0` scale-down + fade animations and `MiniPixelRecentsHelper.animateCarouselOpen()`.

## 5. Scripts & Backup

- Font generator: [patches/m4_7a/gen_google_sans_fonts.py](../patches/m4_7a/gen_google_sans_fonts.py)
- Asset rasterizer: [patches/m4_7a/gen_m4_7a_assets.py](../patches/m4_7a/gen_m4_7a_assets.py)
- SystemUI & motion patchers: [patches/m4_7a/patch_systemui_m4_7a.py](../patches/m4_7a/patch_systemui_m4_7a.py), [patches/m4_7a/patch_motion_m4_7a.py](../patches/m4_7a/patch_motion_m4_7a.py)
- Build, deploy & rollback: [patches/m4_7a/build_m4_7a.ps1](../patches/m4_7a/build_m4_7a.ps1), [patches/m4_7a/apply_m4_7a.ps1](../patches/m4_7a/apply_m4_7a.ps1), [patches/m4_7a/rollback_m4_7a.ps1](../patches/m4_7a/rollback_m4_7a.ps1)
- Pre-M4.7A backup (18 files + SHA-256 `manifest.json`): `..\artifacts\backups_m4_7a\`
- Verified live screenshots under `..\artifacts\screenshots\`:
  - `m4_7a_statusbar_home.png`, `m4_7a_statusbar_with_notif.png`
  - `m4_7a_shade_stage1.png`, `m4_7a_shade_stage2.png`, `m4_7a_shade_with_notif.png`
  - `m4_7a_qs_editor_m3.png`, `m4_7a_bt_dialog_m3.png`
  - `m4_7a_recents_fitted.png`, `m4_7a_recents_empty.png`

## 6. Steady-State Benchmark vs. M4.6B (`bench_rom.ps1`)

Report: `..\artifacts\benchmarks\m4_7a_pixel_shell_v2_20261228_144855.{json,md}`.

| Metric | M4.6B | **M4.7A** | Delta |
| --- | ---: | ---: | ---: |
| Cold boot (`sys.boot_completed=1`) | `52.7 s` | **`47.6 s`** | **`-5.1 s (-9.7%)`** |
| Idle ActiveUsed RAM | `72.61 MB` | `74.33 MB` (`headroom=195.67 MB`) | `+1.72 MB` |
| Idle Total PSS | `98.12 MB` | `99.90 MB` (`headroom=170.10 MB`) | `+1.78 MB` |
| Post-stress ActiveUsed / PSS | `82.18 / 105.01 MB` | `83.66 / 106.65 MB` | `+1.48 / +1.64 MB` |
| Launch: `Settings / Phone / Calc / Lnch` | `6801 / 2966 / 1027 / 0 ms` | **`1207 / 1262 / 1062 / 0 ms`** | Phone **`-57.5%`** |
| Crashes (`F/A/N/S/U`) / `LMK_KILLS` | `0/0/0/0/0` / `0` | **`0/0/0/0/0` / `0`** | Clean |
| CA certs / TLS 1.2 default | `174 / True` | **`174 / True`** | Intact |

## 7. Follow-Up Fix — Standalone `PixelShadeView` & Authentic AOSP 15 / M3 Motion

Addressed two regressions before advancing to M4.7B:

### Fix 1: Standalone `PixelShadeView` (Zero KitKat `PanelView`)
- Replaced KitKat's `PanelView` / `NotificationPanelView` / `PanelBar` pull-down engine completely with standalone `PixelShadeView` (`patches/m4_7a/sysui_src/src/com/android/systemui/tassve/PixelShadeView.java`).
- Reparented KitKat's live `PhoneStatusBar.mScrollView` (keeping `@id/scroll` and `@id/latestItems` intact for `NotificationData`) and hid `panel_holder` / `mNotificationPanel`.
- Routed `StatusBarWindowView.onInterceptTouchEvent()` and `onTouchEvent()` directly into `PixelShadeView` (with exact `StatusBarWindowView` stub descriptor in `sysui_stubs/`), owning `VelocityTracker` + `Choreographer` damped spring settle (`stiffness=280`, `damping=24`) + M3 Emphasized Accelerate exit (`ValueAnimator`).
- Layered choreography across `0.0 -> 1.0 -> 2.0`:
  - **Stage 0 → 1:** Early-easing OLED `#000000` scrim fades in over live Home (no rolling black curtain), header + 2×2 QS rows unfold with synchronized `translationY`, `scale 0.94 -> 1.0`, `alpha`, and staggered parallax while notifications glide underneath.
  - **Stage 1 → 2:** Continuous 1:1 drag morph expands `BrightnessPillView` + remaining QS rows (`2×4` grid) while pushing notifications down.
- Preserved live `ACTION_THEME_CHANGED` accent (`#FFB4AB` Coral verified), conditional `Clear all`, Material Symbols icons, and pure M3 QS Editor / Bluetooth modal cards.

### Fix 2: Authentic AOSP Android 15 / Material 3 Window Transitions & Recents Centering
- Cached all 16 official AOSP Android 15 transition XMLs into `..\artifacts\m4_assets\aosp15_anim\` (`activity_{open,close}`, `task_{open,close}`, `task_fragment_{open,close}`, `wallpaper_{open,close}`).
- Backported zero-dependency 256-sample LUT `PixelPathInterpolator` into `services.jar`, `SystemUI.apk`, and `TassVELauncher.apk` for M3 Emphasized, Emphasized Decelerate, Emphasized Accelerate, and Standard curves.
- Wired `PixelTransitions.java` into `services.jar`'s `AppTransition.smali` (`getForTransit()` and `tuneScaleUp()`):
  - Shared X-Axis activity open/close (~10–12% X travel + cross-fade, 350ms M3 Emphasized).
  - App launch container scale-up (350ms M3 Emphasized) with `TassVELauncher` shrinking `1.0 -> 0.92` + dim (`alpha 0.65`).
  - Home return (`wallpaper_open`): exiting app scales `1.0 -> 0.84` + fade (300ms M3 Emphasized) while `TassVELauncher` zooms `1.06 -> 1.0` (350ms M3 Emphasized Decel) plus `AppReturnMorphOverlay` when the icon is visible.
  - Confirmed live animation scales remain `1.0 / 1.0 / 1.0`.
- **Recents centering root cause:** `RecentsHorizontalScrollView.scrollPositionOfMostRecent()` hardcoded `width - scrollViewWidth`, and `android:fitsSystemWindows="true"` on `recents_linear_layout` wiped out its `58dp` left/right padding (`bounds=[0,31][154,259]`). Removed `fitsSystemWindows` in `status_bar_recent_panel.xml` / `patch_m4_7a_fix.py` and added symmetric padding in `MiniPixelRecentsHelper.getMostRecentScrollX()`, plus `animateCarouselOpen()` (`1.18 -> 1.0`, 300ms M3 Emphasized Decel) and `animateCardLaunch()` (`1.0 -> 1.16` + fade).
- Verified live via `uiautomator`: `RECENTS_LINEAR=[0,40][240,249]`, `Settings bounds=[0,68][32,244]` (peeking left), `Calculator bounds=[54,68][186,244] center_x=120.0` (exact pixel center).

### Fix Verification (Cold Boot + Multi-Frame Proof)
- Cold boot: **`30.2 s`** (`SCALES=1.0/1.0/1.0`).
- Live screenshots under `..\artifacts\screenshots\`:
  - `m4_7a_fix_home.png`, `m4_7a_fix_shade_05_hold.png`, `m4_7a_fix_shade_10_hold.png`, `m4_7a_fix_shade_15_hold.png`, `m4_7a_fix_shade_20_settled.png`
  - `m4_7a_fix_qs_editor.png`, `m4_7a_fix_bt_dialog.png`
  - `m4_7a_fix_recents_centered.png`, `m4_7a_fix_recents_mid.png` (mid-scale Home launch transition), `m4_7a_fix_home_return_f1.png` (mid-exit fade)
- SystemUI PSS: **`14.9 MB`** (Recents) / **`16.1 MB`** (post-stress). Free+Cached RAM: `161.2 MB + 88.7 MB`.
- Stability: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0`, `LMK_KILLS=0`. (11 `Killing` lines in logcat were standard `ActivityManager` empty-process trims.)
- Pre-fix backup preserved in `..\artifacts\backups_m4_7a_fix\` (alongside pre-M4.7A backup in `..\artifacts\backups_m4_7a\`).

## 8. Follow-Up Fix 2 — Recents Direct Transition/Preview, Shade Polish & One UI 8/9 Battery

Resolved all 7 items reported after Fix 1:

1. **App → Recents transition (`Recents.smali` + `recents_*.xml`):** Forced `Recents.toggleRecents()` to always launch via `ActivityOptions.makeCustomAnimation(recents_launch_from_launcher_enter, recents_launch_from_launcher_exit)` instead of KitKat's legacy `makeThumbnailScaleDownAnimation()`, and upgraded `res/anim/recents_*.xml` to `260–300ms` M3-style scale + fade curves paired with `MiniPixelRecentsHelper.animateCarouselOpen()` (`1.12 -> 1.0`, `280ms` M3 Emphasized Decel).
2. **Direct app → Recents preview (`PixelScreenshotHelper.java`):** Root-caused blank/black cards straight from apps (`glCheckFramebufferStatusOES` / all-black `(0, 4, 0)` `RGB_565` FBO returned by `SurfaceControl.screenshot(90, 120, minLayer, maxLayer)`). Added a 5×5 `isBlank()` check and fallback to full-res `SurfaceControl.screenshot(0, 0)` scaled to `180×240` inside `WindowManagerService.screenshotApplications()`.
3. **Smooth slow shade drag (`PixelShadeView.java`):** Latched `mDragStartY` when vertical drag engages (zero initial jump), faded underlying `PhoneStatusBarView` out as Stage 0→1 rises (zero clock collision behind header), gated `mBrightSlot`/`mStage2Slot` strictly off while `exp <= 1.005`, clipped `mQsHost`, and restored `mNotifScroll.setVisibility(View.VISIBLE)` on open so live notifications always appear.
4. **Pull down from anywhere on main homescreen (`WorkspaceView.java`, `TassveLauncherActivity.java`, `AndroidManifest.xml`):** Added `android.permission.EXPAND_STATUS_BAR`, `onSwipeDownShade()` inside `WorkspaceView`, and root `dispatchTouchEvent()` fallback calling `StatusBarManager.expandNotificationsPanel()`.
5. **Strict Stage-1-first latch (`PixelShadeView.java`):** Tracked `mGestureStartStage` at `ACTION_DOWN`. Gestures starting from closed are strictly clamped to `[0.0, 1.0]` and never fling straight to Stage 2; only a second pull down from Stage 1 expands to Stage 2.
6. **Full-screen uniform Stage 2 grid (`PixelShadeView.java`):** Expanded `BrightnessPillView` to `38dp`, Stage 1 pills to `48dp`, and Stage 2 pills to uniform `54dp` with `10dp` row gaps and `38dp` circular footer buttons (`~95%` vertical screen utilization on `240×320`). Faded notification stack cleanly out when Stage 2 is full-screen.
7. **Signal bar alignment & One UI 8/9 horizontal pill battery (`PixelBatteryRenderer.java`, `status_bar.xml`, `signal_cluster_view.xml`):** Replaced vertical battery with a One UI 8/9 horizontal stadium capsule (`26×14dp`, no nub, emerald `#34C759` charging / `#FFFFFF` normal / `#FF5E57` low fill) with dual-pass `clipRect` bold percentage contrast (`#121212` over fill, `#FFFFFF` over track). Re-centered 105 `stat_sys_signal_*` / `stat_sys_wifi_signal_*` PNGs across all density buckets and aligned `signal_cluster_view.xml` vertically (`13.5dp`, `center_vertical`).

### Fix 2 Verification & Artifacts
- Build & patch: [patches/m4_7a/patch_m4_7a_fix2.py](../patches/m4_7a/patch_m4_7a_fix2.py), [patches/m4_7a/services_src/src/com/android/server/wm/PixelScreenshotHelper.java](../patches/m4_7a/services_src/src/com/android/server/wm/PixelScreenshotHelper.java)
- Pre-fix2 backup preserved in `..\artifacts\backups_m4_7a_fix2\`.
- Live screenshots under `..\artifacts\screenshots\`:
  - `m4_7a_fix2_home.png` (One UI 8/9 green `50` horizontal pill + aligned signal)
  - `m4_7a_fix2_home_pulldown_notif.png` (middle-of-home pull-down with live SMS card)
  - `m4_7a_fix2_shade_05_slow.png` (smooth slow drag, status bar faded cleanly)
  - `m4_7a_fix2_hard_fling_stage1.png` (`y=5->310` in `140ms` stopped cleanly at Stage 1)
  - `m4_7a_fix2_stage2_uniform.png` (spacious full-screen uniform 2×4 grid + Brightness pill)
  - `m4_7a_fix2_app_to_recents_settled.png` & `m4_7a_fix2_verify_calc_rec.png` (crisp direct `Settings` and `Calculator` previews straight from app)
- Cold boot: `16.7 s` steady state (`62.3 s` post-dexopt); SystemUI PSS: `15.1–15.8 MB`; crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0`.

## 9. M4.7A Fix 3 — Fresh Recents Previews & Slow-Drag Shade Stability

Fixed both remaining regressions reported after Fix 2:

1. **Direct app-to-Recents preview stuck/stale (`patch_m4_7a_fix3.py`)**
   - **Root cause:** `RecentTasksLoader.cancelLoading()` returns early when `mRecentsPanel.isShowing()` is true, leaving `mLoadedTasks` and `mFirstTask` populated with stale cards/thumbnails across repeated Recents opens.
   - **Fix:** Added `RecentTasksLoader.forceResetForFreshLoad()` (cancels in-flight task/thumbnail loaders, clears `mLoadedTasks` and `mFirstTask`, resets `mFirstScreenful = false` and `mState = CANCELLED`), called it from `Recents.toggleRecents()` in place of `getFirstTask()`, and called it in `RecentsActivity.handleIntent()` while passing `(true, null, false, false)` to `mRecentsPanel.show(...)`.
   - **Verified live (`..\artifacts\screenshots\`):** `fix3c_rec_clock.png`, `fix3c_rec_settings.png`, `fix3c_rec_messages.png`, `fix3c_rec_calc.png`, and `fix3c_rec_direct_calc.png` (direct `Clock` -> `Calculator` -> Recents switch) all show fresh centered previews for every app.

2. **Slow pull-down shade disappearing / flipping direction (`PixelShadeView.java`, `MiniPixelController.java`, `patch_m4_7a_fix3.py`, `TassveLauncherActivity.java`)**
   - **Root cause:** When `StatusBarWindowView.onInterceptTouchEvent()` intercepted a slow pull-down, Android dispatched `ACTION_CANCEL` to KitKat's hidden `PanelBar` / `NotificationPanelView`, triggering `PhoneStatusBarView.onAllPanelsCollapsed()` -> `makeExpandedInvisibleSoon()` (50 ms timer) -> `PhoneStatusBar.makeExpandedInvisible()` -> `forceClosed()`, hiding `PixelShadeView` and shrinking the window back to `19px` mid-drag while `mStatusBarView` kept fading out (`exp > 0.01f && getVisibility() == View.VISIBLE` skipped `ensureWindowExpanded()`). Separately, lift micro-jitter and a `dp(14)` Stage 0 threshold could snap short slow pulls back closed.
   - **Fix:**
     - Added `PixelShadeView.isShadeActive()` / `MiniPixelController.isShadeActive()` and guarded both `PhoneStatusBar.makeExpandedInvisibleSoon()` and `PhoneStatusBar$22.run()` to return immediately while `PixelShadeView` is active.
     - Ignored external `forceClosed()` calls while `mDraggingVertical` is true.
     - Removed the `getVisibility() == View.VISIBLE` gate on `ensureWindowExpanded()` in `applyVisualState(exp)` and ensured `setVisibility(View.VISIBLE)` whenever `exp > 0.005f`.
     - Switched `finishDrag()` to net displacement (`mLastTouchY - mDragStartY`) with a lowered Stage 0 slow-pull threshold (`cur >= 0.05f || totalDy >= dp(6) || expVel >= 0.6f`), keeping the status bar `VISIBLE` (alpha-only fade), and excluded top status bar drags in `TassveLauncherActivity`.
   - **Verified live (`..\artifacts\screenshots\`):**
     - `fix3b_slow_y30.png`, `fix3b_slow_y64.png`, `fix3b_slow_settled.png`: slow `sendevent` drag (`y=5..75`, `-2px` lift wobble to `73`) keeps `mAttrs=fillxfill` continuously, fades/unfolds smoothly, and settles at Stage 1 (`StatusBar` focused).
     - Short slow pull (`y=5->12->20`), middle-of-home pull (`y=150->250`), hard fling (`fix3c_s1_hf.png`, strictly Stage 1), and second pull (`fix3c_s2_220.png`, full-screen uniform 2×4 grid + 38dp Brightness pill) all verified.
   - **Health:** SystemUI PSS `16.0 MB` (`16348 KB`); `logcat -d -s AndroidRuntime:E SystemUI:E WindowManager:E` = `0` error lines.

3. **Stage 1 -> Stage 2 brief pull-up when dragging outside the 4 QS buttons (`patch_m4_7a_fix3.py`)**
   - **Root cause:** KitKat's `PhoneStatusBar$5.onTouch()` (window `OnTouchListener`) calls `animateCollapsePanels()` on every unhandled `ACTION_DOWN` while `mExpandedVisible` is true. Touching on the 4 clickable QS pills consumed `ACTION_DOWN`, bypassing `PhoneStatusBar$5`; touching anywhere else on Stage 1 let `ACTION_DOWN` reach `PhoneStatusBar$5`, starting `PixelShadeView.collapse()` before `onWindowTouch()` pulled the shade back down to Stage 2.
   - **Fix:** Guarded `PhoneStatusBar$5.onTouch()` with `MiniPixelController.isShadeActive()` so unhandled `ACTION_DOWN` events never call `animateCollapsePanels()` while `PixelShadeView` is active.
   - **Verified live (`..\artifacts\screenshots\`):** `input tap 120 180` leaves Stage 1 open; slow `sendevent` drag from `y=180` (`fix4_empty_down.png`, `fix4_empty_y200.png`, `fix4_empty_y215.png`, `fix4_empty_y235.png`, `fix4_empty_end.png`) expands monotonically from Stage 1 to Stage 2 matching drags on the 4 QS buttons; swipe up steps cleanly `Stage 2 -> Stage 1 -> Closed`.
   - **Health:** SystemUI PSS `13.6 MB` (`13952 KB`); `logcat -d -s AndroidRuntime:E SystemUI:E WindowManager:E` = `0` error lines.

## 10. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dirs `..\artifacts\work\m4_7a\`, `..\artifacts\work\m4_7a_fix\`, `..\artifacts\work\m4_7a_fix2\`, `..\artifacts\work\m4_7a_fix3\`, `..\artifacts\work\m4_7a_fix4\`, and `..\artifacts\work\m4_3\` cleaned.
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
