# Milestone 4.7B — Pixel Icons, Scalloped Clock, Unlocked Dock, Frosted Drawer & M3 Wallpaper Picker

Executed on 2026-12-28 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and the host Android SDK were untouched.

Scope covered exclusively **Issues #4, #5, #6, #7, #8, #9, #17, #18**, and `TassVELauncher`'s **#30** dialogs (pure zero-dependency API 19 Java).

## Changes

1. **#4 Authentic Pixel / Lawnicons App Icons:**
   - Added [gen_m4_7b_assets.py](../patches/m4_7b/gen_m4_7b_assets.py), rasterizing real `LawnchairLauncher/lawnicons` SVGs (`phone`, `messaging`, `contacts`, `gallery`, `calendar`, `browser`, `email`, `clock`, `files`, `music`, `style`) plus Google Material Design 24px vector paths (`camera`, `calculator`, `settings`, `recorder`, `downloads`) via `resvg-py`.
   - Generates crisp full-color Google/Pixel badges and true transparent monochrome alpha masks for themed icons (zero solid blobs).
2. **#5 Persistent Default Material You Dark Wallpaper:**
   - Added [BootWallpaperReceiver.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/BootWallpaperReceiver.java) (`RECEIVE_BOOT_COMPLETED`) and tracked `active_wallpaper_name` / `custom_wallpaper_set` in `tassve_launcher_prefs`.
   - `apply_m4_7b.ps1` resets launcher prefs on deploy so `wp_pixel_lavender` seeds persistently across cold reboots unless the user explicitly applies a custom file.
3. **#6 Scalloped Analog Clock 1:1 Match:**
   - Added shared [ScallopedClockRenderer.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/ScallopedClockRenderer.java) used by both `WorkspaceView` and `PixelWidgetHost`.
   - Soft 12-lobe rounded cloud silhouette (`sqrt(0.5 + 0.5*cos(12*theta))`, 144 samples — never spiky), thick rounded pill hour/minute hands, circular orbiting seconds dot, and compact date (`"Mon 28"`) tucked cleanly inside the face.
4. **#7 Unlocked Bottom Dock:**
   - Unlocked the 4-slot dock in `TassveLauncherActivity.java`, `WorkspaceView.java`, and `LayoutStore.java` (reorder within dock, drag out to workspace, drop workspace/drawer items into dock, drag to top `× Remove`).
   - Fixed the destructive `LayoutStore.load()` reseed condition (`|| dock.size() < DOCK_SLOTS || pages.get(0).size() < 6`) so user dock/page edits persist permanently in `layout.json`.
5. **#8 Real Frosted App Drawer Blur:**
   - Synchronized `mHomeLayer` alpha (`1 -> 0`) and subtle scale (`1.0 -> 0.96`) via `AppDrawerSheet.Callbacks.onDrawerProgress()` so zero unblurred home icons bleed through.
   - Upgraded `WallpaperBlurHelper.java` to a 5-pass separable box blur with lighter dark tint (~38%, `0x62`) at full opaque alpha (`0xFF`) inside the rounded drawer sheet clip path.
6. **#9 Drag-Out App Drawer + Pixel Anchor Popup:**
   - Replaced the drawer long-press modal with a Pixel-style floating rounded pill popup anchored directly next to the icon (`App info`, `Hide`, and `Uninstall` for user apps).
   - Dragging past touch slop while long-pressed dismisses the popup, closes the drawer smoothly, and drags the app ghost straight onto the Home screen or dock.
7. **#17 & #30 Zero `AlertDialog` in Launcher:**
   - Removed every `AlertDialog.Builder` call and import from `TassVELauncher`.
   - Added [M3SheetHelper.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/M3SheetHelper.java) providing genuine Material 3 `28dp` rounded bottom sheets (zero Holo divider bars) for Widgets, Home settings, and Hidden apps, plus floating rounded anchor popups.
8. **#18 Built-In Wallpapers & M3 Wallpaper Picker:**
   - Bundled 5 sleek `240x320` Material You dark abstract wallpapers (`wp_pixel_lavender`, `wp_pixel_blue`, `wp_midnight_slate`, `wp_aurora_mint`, `wp_obsidian_rose`, ~2 KB each).
   - Added [WallpaperPickerOverlay.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/WallpaperPickerOverlay.java) with live portrait preview card, thumbnail strip, dynamic-accent `Apply` pill, and `Choose from files` wired directly to `com.tassve.files.FilesActivity`.

## Verification & Metrics

- **Built APK:** `134,064 B` (`130.9 KB`, `-15.9 KB` vs prior `149,940 B`, well under `250 KB` budget), SHA-256 `06325D1FE11902A740C8B6F26C5F058A920AE56F1E90F401968A53B7A356714E`.
- **Cold reboot:** `61.6 s` (`sys.boot_completed=1`).
- **TassVELauncher PSS:** `9,579 KB` (~`9.4 MB`).
- **Stability:** `fatal=0`, `anr=0`, `native=0`, `strict=0`, `lmk=0`.
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Backups & Rollback:** Pre-M4.7B backup (19 launcher source files + guest `TassVELauncher.apk` + SHA-256 manifest) in `..\artifacts\backups_m4_7b\`; rollback via [rollback_m4_7b.ps1](../patches/m4_7b/rollback_m4_7b.ps1).
- **Live proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7b_home.png`, `m4_7b_home_color_icons.png`
  - `m4_7b_drawer_blur.png`, `m4_7b_drawer_popup.png`
  - `m4_7b_overview.png`, `m4_7b_home_settings_sheet.png`, `m4_7b_widgets_sheet.png`
  - `m4_7b_scalloped_clock.png`, `m4_7b_wallpaper_picker.png`, `m4_7b_dock_edited.png`
  - `TassVEFiles` handoff confirmed via `dumpsys activity activities` (`com.tassve.files/.FilesActivity`).

## Follow-Up Fixes (Task 2 Polish)

1. **Frosted Bottom Dock & Lighter Blur:** Replaced flat dock `GradientDrawable` with screen-coordinate cropped `WallpaperBlurHelper.getBlurredWallpaper()` inside a rounded capsule `Path` + light frosted veil (`0x331B1824`) + `1px` `0x48FFFFFF` outline when `tassve_drawer_blur=1`. Lowered drawer blur tint from `0x62` to `0x4E` (~30%) for clearer glass translucency.
2. **App Drawer Long-Press Threshold:** Added `mItemPointerDown` + `mItemDownTimeMs` guard requiring a continuous hold (`>= max(450ms, getLongPressTimeout())`) within `mTouchSlop` before opening the anchor popup. Quick taps launch apps cleanly; immediate drags cancel the runnable without firing the popup.
3. **Exported M3 `WallpaperPickerActivity`:** Added [WallpaperPickerActivity.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/WallpaperPickerActivity.java) exported in `AndroidManifest.xml` for `android.intent.action.SET_WALLPAPER` and `com.tassve.launcher.ACTION_WALLPAPER_PICKER` (automatically wired into `TassVEStyle` / Settings `Change wallpaper`).
4. **Cross-Page Icon & Widget Dragging:** Added 400ms edge-flip detection (`EDGE_ZONE_PX=22f`) inside `WorkspaceView.java` (auto-creates a new page on the right edge up to 8 pages) and cross-page drop/swap for both app icons and widgets. Wired external edge-flip checks during dock/drawer drags.
5. **Suppress Shade Pull-Down During Drags:** `TassveLauncherActivity.dispatchTouchEvent()` suppresses `expandNotificationShade()` whenever `mDockDragging`, `mWorkspace.isDragging()`, or `mDrawer.isDraggingOut()` is true.
6. **Dynamic Centered 5-Slot Animated Dock:** Increased `LayoutStore.DOCK_SLOTS` from `4` to `5`, removed empty right-side spacer views, set `Gravity.CENTER` with dynamic slot sizing, and attached an M3 `LayoutTransition` (`220ms`) plus scale entrance animation.

### Follow-Up Verification
- **Built APK:** `134,064 B` (`130.9 KB`), SHA-256 `DB678A0D28A22C9679D92A21DDD8341AEB84CE061FF0B86104D4CD6CB6D7D479`.
- **Cold reboot:** `60.5 s`.
- **TassVELauncher PSS:** `6,835 KB` (~`6.7 MB`).
- **Stability:** `fatal=0`, `anr=0`, `native=0`, `strict=0`, `lmk=0`.
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Live proof screenshots** (`..\artifacts\screenshots\`): `m4_7b_fix_home.png`, `m4_7b_fix_drawer.png`, `m4_7b_fix_drawer_popup.png`, `m4_7b_fix_wallpaper_exported.png`, `m4_7b_fix_dock_3.png`, `m4_7b_fix_dock_5.png`.

## Follow-Up Fixes (Polish Pass 2)

1. **Pure Blur Default (`0%` Tint) + Configurable Tint Setting:** Removed hardcoded dock dark veil (`0x331B1824`) and parameterized `WallpaperBlurHelper` via `Settings.System` key `tassve_blur_tint` (default `0` = pure blur only). Added live `0% / 20% / 40% / 60%` tint selector in both `TassVEStyle` and Launcher's Home Settings sheet.
2. **Direct Wallpaper Picker + Gallery/Files M3 Sheet:** `StyleActivity.openWallpaperPicker()` now launches `com.tassve.launcher/.WallpaperPickerActivity` directly (eliminating the legacy white Holo `Choose wallpaper` dialog). Clicking `Choose photo` inside `WallpaperPickerOverlay` opens a `28dp` M3 bottom sheet offering **Gallery** (`MediaStore`) vs **Files** (`com.tassve.files/.FilesActivity`).
3. **Pixel Insert-Between Dock & Live Gap Preview:** Updated `LayoutStore.dropPageItemToDock()` and `dropDrawerItemToDock()` to **insert in between** existing dock icons when `dock.size() < 5` (swap only when full). Added `dockInsertIndexAtScreen()` + `updateDockHoverPreview()` so dock icons smoothly slide apart/reorder (`180ms` M3 Emphasized Decel) while hovering.
4. **Drop Outlines & Landing Animations for All Home Elements:** `WorkspaceView` now draws a rounded Material You cell/rect drop-zone outline for both app icons (`1×1`) and widgets (`spanX × spanY`) during drag, and animates dropped icons smoothly from release coordinates into final slot bounds (`ValueAnimator`, `210ms`, `scale 1.12 -> 1.0`).
5. **Interactive 4-Edge Pill Handle Widget Resize:** Replaced the broken corner tap circle with a Pixel rounded selection frame and 4 midpoint pill handles (`RESIZE_LEFT`, `RESIZE_TOP`, `RESIZE_RIGHT`, `RESIZE_BOTTOM`). Dragging any handle updates a live cell-snapped preview rect and commits valid bounds on release.
6. **Unified `Wallpaper & style` & Exact Cloud Clock Preview:** `SettingsActivity` now launches `com.tassve.style/.StyleActivity` directly so there is one source of truth. Replaced the spiky star inside `StylePreviewView.java` with the exact soft 12-lobe rounded cloud Pixel clock (pill hands, orbiting seconds dot, compact date).
7. **Zero-Overshoot `PageIndicatorView`:** Replaced the stretch-overshoot formula with cumulative left-to-right width interpolation (`dotW -> pillW` with exact color blending) for zero overshoot and symmetric spacing.

### Polish Pass 2 Verification
- **Built APKs:** `TassVELauncher.apk` (`138,160 B`, SHA-256 `7D09B4EC5E8B...`), `TassVEStyle.apk` (`29,157 B`, SHA-256 `0EB9B9DBDC59...`), `TassVESettings.apk` (`46,913 B`, SHA-256 `3B0A9955204E...`).
- **Cold reboot:** `63.3 s`. `TassVELauncher` PSS: `8,072 KB` (~`7.9 MB`).
- **Stability:** `fatal=0`, `anr=0`, `native=0`, `strict=0`, `lmk=0`.
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Live proof screenshots** (`..\artifacts\screenshots\`): `m4_7b_p2_home.png`, `m4_7b_p2_picker_sheet.png`, `m4_7b_p2_widget_resize.png`.

## Follow-Up Fixes (Polish Pass 3 & SystemUI Backdrop)

1. **Drawer Popup Leak on Close (`15fe7ef`):** `AppDrawerSheet.java` cancels `mItemLongPressRunnable` and clears `mItemPointerDown` on swipe-close start (`onInterceptTouchEvent`, `onTouchEvent`), `close()`, and inside the runnable guard (`!mOpen || mSwipingClose || getTranslationY() > 4f`).
2. **Dock Add/Remove Flicker (`15fe7ef`):** `TassveLauncherActivity.renderDock()` reconciles existing dock `ImageView`s in place by `componentKey()` instead of calling `removeAllViews()` with duplicate scale animations.
3. **Dragged App Hovering Over Dock (`15fe7ef`):** `WorkspaceView` delegates its dragged app ghost to `mRoot`'s top-most `mDragGhost` via `onExternalDragGhost()` so dragged icons always float over the dock capsule.
4. **Shade Block During Widget Resize (`9206cc1`):** `WorkspaceView.isDragging()` now returns `mDraggingIcon || mResizeEdge != RESIZE_NONE` and calls `requestDisallowInterceptTouchEvent(true)` when resizing starts.
5. **Gliding Drop Outline & Red Collision Tint (`9206cc1`):** `WorkspaceView` smoothly lerps `mDropOutlineCur` (`k = 0.34f` via `postInvalidateOnAnimation()`) tile-to-tile during drag and tints outlines Material 3 red (`#FF5449`) when an icon hovers over a widget or a widget/resize collides.
6. **Notification Shade Tint-Only & Recents Baked Blur (`be3d61e`):** `PixelShadeView.java` scrim lowered from solid `0xFF000000` to translucent `0x88000000` (tint only, zero blur for 1-core ARMv6 performance). `MiniPixelRecentsHelper.java` caches a 4-pass pre-blurred `60×80` wallpaper (~19 KB RAM, `~22%` dark tint `0x38`, invalidated on wallpaper generation change) behind `recents_bg_protect`.

### Final Verification (`15fe7ef`–`be3d61e`)
- `TassVELauncher.apk`: `142,256 B` (`138.9 KB`), SHA-256 `CA8CAD722DABC89348B6F57BAC40FD59A423D4AC51F9A1F56E98A480BC2E16DE`, PSS `7,382 KB` (~`7.2 MB`).
- `SystemUI.apk`: `1,328,800 B` (`SystemUIService` verified), PSS `10,954 KB` (~`10.7 MB`).
- Stability: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `lmk=0`.
- Safety: `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).



