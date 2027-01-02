# Milestone 4.7G — Ground-Up Pixel Material 3 Camera Rebuild (`TassVECamera.apk`)

Executed on 2027-01-02 strictly against `tassve_kk_mod` (`emulator-5554`). Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, host `Android\Sdk`, and physical device `52037214fa0114c3` were untouched.

> **Coexistence note:** Earlier M4.7G Settings scripts/backups remain untouched at `..\artifacts\backups_fix_m4_7g\` and [rollback_m4_7g_settings.ps1](../patches/m4_7g/rollback_m4_7g_settings.ps1). Pixel Camera sources, backups, and rollback live at `patches\m4_7g\camera\`, `..\artifacts\backups_m4_7g\`, and [rollback_m4_7g.ps1](../patches/m4_7g/rollback_m4_7g.ps1).

## 1. Reference Inspection (`..\artifacts\m4_ref\`)

- **LineageOS Aperture** (`android_packages_apps_Aperture`, Apache-2.0, cloned shallowly to `..\artifacts\m4_ref\aperture_src`): inspected `activity_camera.xml`, `count_down_view.xml`, and vector drawables (`ic_flash_*`, `ic_timer_*`, `ic_grid_*`, `ic_aspect_ratio`, `ic_settings`, `ic_close`, `ic_check`, `ic_image`).
- **Google Pixel Camera M3 specs:** OLED `#000000` chrome, rounded-corner preview, solid white shutter ring morphing into red video circle / rounded stop square, flanking circular thumbnail & camera-flip/quick-settings button, compact bottom-sheet Quick Settings with tonal cards and active pill highlights.
- **Asset generation** ([gen_camera_assets.py](../patches/m4_7g/camera/gen_camera_assets.py)): rasterized 26 crisp `22x22` LDPI white PNG glyphs via `resvg-py` + PIL (incl. `ic_location`) plus `48x48` dark-slate `#3C4043` `ic_launcher.png` matching `gen_m4_7b_assets.py`.

## 2. Legacy Camera Preservation & Disable

Live audit of `tassve_kk_mod` confirmed:
- `/system/app/LegacyCamera.apk` (`com.android.camera`, `2,625,439 B`) — **kept intact** on device for clean rollback.
- Disabled **only** legacy camera UI components via `pm disable`:
  - `com.android.camera/com.android.camera.Camera`
  - `com.android.camera/com.android.camera.VideoCamera`
- Result: only `TassVECamera` appears in the Launcher/Drawer and handles `STILL_IMAGE_CAMERA`, `VIDEO_CAMERA`, `ACTION_IMAGE_CAPTURE`, and `ACTION_VIDEO_CAPTURE`.

## 3. Pure-Java API 19 Architecture (`patches/m4_7g/camera/camera_src/`)

Built as zero-dependency API 19 Java (`package="com.tassve.camera"`, `android:largeHeap="false"`, Google Sans Flex `sans-serif`, live `com.tassve.ACTION_THEME_CHANGED` reactive, respecting live `Settings.Global.ANIMATOR_DURATION_SCALE`):

- **`CameraActivity.java`:**
  - Immersive OLED `#000000` chrome with rounded-corner `SurfaceView` masked by pure-`Canvas` `CornerMaskView` (software-render safe on `-gpu off`) sized to the exact displayed preview aspect ratio (zero stretch/distortion).
  - Top minimal bar: Quick Settings pill (top-left), live Timer/Flash/EV status chips, and red elapsed-time recording pill (`00:00`) when recording video.
  - Gestures: pinch-to-zoom (`ScaleGestureDetector`) with floating animated zoom pill (`1.0x`), tap-to-focus/meter animated ring + auto-fading vertical EV slider, vertical pull-down to open Quick Settings, horizontal swipe to switch Photo <-> Video.
  - Bottom Pixel dock: gliding Photo/Video tonal pill row, tactile center `ShutterButtonView` (spring squeeze + smooth white circle -> red video circle -> rounded stop square morph), left circular live DCIM thumbnail launching `com.tassve.gallery/.ViewerActivity`, right circular camera-flip button (180° flip animation when `numCameras > 1`; swaps gracefully to Quick Settings on single-camera hardware).
  - Full intent handling: `STILL_IMAGE_CAMERA`, `VIDEO_CAMERA`, `ACTION_IMAGE_CAPTURE` (`EXTRA_OUTPUT` URI or thumbnail bitmap return), and `ACTION_VIDEO_CAPTURE`, plus Retake/Use review overlay.
- **`CameraController.java`:**
  - Hardware-safe API 19 capability probing via `Camera.getNumberOfCameras()`, `Camera.getCameraInfo()`, `Camera.Parameters`, and `CamcorderProfile.hasProfile()`. Every `setParameters()` call is guarded against `RuntimeException`.
  - QEMU emulated camera probed on `tassve_kk_mod`: `1` camera (`Facing: BACK`, `Orientation: 90`), single-camera flip gracefully hidden, unsupported flash/color-effects gracefully hidden, `640x480` (`0.3 MP`) / `352x288` / `320x240` (`0.1 MP`) photo sizes, `CamcorderProfile` + `getSupportedVideoSizes()` video profiles, `Auto` / `Daylight` / `Warm` white balance.
  - Real GT-S5570I sensor label mapping & probing: `2048x1536` (`3.2 MP`), `1600x1200` (`2.0 MP`), `1280x960` (`1.3 MP`), `320x240` (`0.1 MP`) for photos; `QVGA (320x240)` and `QCIF (176x144)` (plus any higher driver profiles) for video.
  - Hardware-safe GPS geotagging (`LocationManager` GPS/Network providers, `Camera.Parameters` GPS tags + `ExifInterface` DMS `TAG_GPS_*` + `MediaRecorder.setLocation()`, live `GPS` status chip, cleanly removed when off).
  - Saves JPEGs to `/sdcard/DCIM/Camera/IMG_yyyyMMdd_HHmmss.jpg` with EXIF metadata (`MAKE`, `MODEL`, `DATETIME`, `ORIENTATION`, optional `GPS_*`) and immediate `MediaScannerConnection.scanFile()` + `ACTION_MEDIA_SCANNER_SCAN_FILE`.
  - Video recording via `MediaRecorder` with automatic video-only fallback (`MPEG_4` + `MPEG_4_SP`) if audio capture init fails.
- **`ViewfinderOverlays.java`:** pure-`Canvas` `CornerMaskView`, `GridOverlayView` (`Off` / `3x3` / `4x4` / `Golden Ratio`), `FocusEvOverlayView`, `ShutterButtonView`, and `CircularThumbView`.
- **`QuickSettingsSheet.java`:** unified M4.7F-style flush `#1E1C24` bottom sheet hosted in a dedicated `android.app.Dialog` window (above `SurfaceView` in SurfaceFlinger) with drag handle, swipe-down-to-dismiss, tonal `#2B2933` cards, live accent active pills, 5-step timer (`Off` / `2s` / `3s` / `5s` / `10s`), mode-aware photo/video resolution chips, `Location (GPS)` toggle, and a **pinned** `"More settings"` pill below a height-capped `ScrollView`. Pauses camera preview (`stopPreviewSafe()`) while open and resumes cleanly on dismiss, completely eliminating `-gpu off` `SurfaceView` tearing.
- **`CameraSettingsActivity.java`:** grouped-card M3 Settings (Photo resolution w/ exact MP labels, JPEG quality, Video quality incl. `QVGA 320x240` & `QCIF 176x144`, Shutter sound M3 switch, Volume keys action, Keep screen bright M3 switch, Save location (GPS) M3 switch, Save folder with live DCIM count, Reset camera settings). All choice/confirm dialogs delegate to `AlertDialog.Builder` and inherit M4.7F bottom sheets automatically.
- **`CameraTheme.java` & `CameraPrefs.java`:** live `tassve_accent_color` / `tassve_accent_on_color` + `ANIMATOR_DURATION_SCALE` reader, pure-`Canvas` `M3Switch` with `1.5f` inset, and `SharedPreferences` persistence.
- **Launcher integration:** registered `com.tassve.camera -> camera` in `IconPackManager.java` (crisp transparent monochrome glyph, zero solid blobs) and updated `LayoutStore.java` to hide legacy `com.android.camera` / `com.android.camera2`, migrate existing shortcuts, and prefer `com.tassve.camera`.

## 4. Metrics & Verification

- **Built APKs:**
  - `TassVECamera.apk`: **`84,639 B` (`82.7 KB`)**, DEX `109,840 B`, SHA-256 `868D09000099` (`-96.8%` vs `LegacyCamera.apk` `2,625,439 B`; well under `184,320 B` cap).
  - `TassVELauncher.apk`: **`150,937 B` (`147.4 KB`)**, DEX `155,124 B`, SHA-256 `EBD4F5436A61`.
- **Camera PSS:** **`5,869 KB` (`5.7 MB`)** live (`dumpsys meminfo com.tassve.camera`, after parity update).
- **Live Capture & Gallery Link:**
  - Captured `/sdcard/DCIM/Camera/IMG_20270101_201836.jpg` (`27,208 B`).
  - Verified MediaStore row `_id=1108` (`_display_name=IMG_20270101_201836.jpg`, `_size=27208`).
  - Verified circular bottom-left thumbnail updated immediately and tapping it launched `com.tassve.gallery/.ViewerActivity` displaying the exact captured photo.
  - Verified `ACTION_IMAGE_CAPTURE` focused cleanly in `com.tassve.camera/.CameraActivity`.
- **Visual Fix Caught During Review:**
  - Initial child-view `QuickSettingsSheet` showed a horizontal `SurfaceView` punch-through tear on QEMU `-gpu off`. Moved `QuickSettingsSheet` to a dedicated `Dialog` window, cleared default dialog paddings, tightened card padding for `240x320`, and paused camera preview while the sheet is open — verified 100% clean in `m4_7g_quick_settings.png`.
- **Benchmark (`m4_7g_pixel_camera_20270102_103737`):**
  - Cold boot: **`67.2 s`** (post-reboot steady state: `66.0 s`)
  - Idle ActiveUsed: **`69.54 MB`** (`200.46 MB` headroom vs 270 MB cap)
  - Idle Total PSS: **`93.16 MB`** (`176.84 MB` headroom)
  - Stress ActiveUsed: **`79.23 MB`** | Stress PSS: **`102.01 MB`** | **`LMK_KILLS=0`**
  - Launch latency: `Settings: 2,534 ms`, `Phone: 2,350 ms`, `Calculator: 1,452 ms`, `Launcher: 0 ms`
  - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`6` pre-existing emulator hw log loops)
  - TLS: `TLS 1.2` default (`[TLSv1, TLSv1.1, TLSv1.2]`), `174` CA roots
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7g_launcher_normal.png`, `m4_7g_launcher_mono.png`
  - `m4_7g_photo_viewfinder.png`, `m4_7g_video_mode.png`
  - `m4_7g_quick_settings.png`, `m4_7g_qs_parity.png`, `m4_7g_qs_gps.png`, `m4_7g_camera_settings.png`, `m4_7g_settings_gps.png`
  - `m4_7g_after_capture.png`, `m4_7g_thumbnail_to_gallery.png`
- **Backup & Rollback:** `..\artifacts\backups_m4_7g\` (`manifest.json` + pre-M4.7G `TassVELauncher.apk`, `IconPackManager.java`, `LayoutStore.java`); rollback via [rollback_m4_7g.ps1](../patches/m4_7g/rollback_m4_7g.ps1).
