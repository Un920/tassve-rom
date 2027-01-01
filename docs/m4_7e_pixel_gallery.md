# Milestone 4.7E — Ground-Up 1:1 Pixel Material 3 Gallery Rebuild (`TassVEGallery.apk`)

Executed on 2027-01-01 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and host `Android\Sdk` were untouched.

> **Coexistence note:** Earlier M4.7E File Picker and Volume/Power backups & rollbacks remain untouched at `..\artifacts\backups_m4_7e\` and `patches\m4_7e\rollback_m4_7e*.ps1`. Gallery sources, backups, and rollback live at `patches\m4_7e\gallery\`, `..\artifacts\backups_m4_7e\gallery\`, and [rollback_m4_7e_gallery.ps1](../patches/m4_7e/rollback_m4_7e_gallery.ps1).

## 1. Reference Inspection (`..\artifacts\m4_ref\`)

- **LineageOS Glimpse** (`android_packages_apps_Glimpse`, Apache-2.0, cloned shallowly to `..\artifacts\m4_ref\glimpse_src`): inspected M3 navigation (`fragment_main.xml`, `fragment_main_bottom_app_bar.xml`), full-screen viewer (`activity_view.xml`), slide-up EXIF sheet (`media_info_bottom_sheet_dialog.xml`), 2-column album cards (`album_thumbnail_view.xml`), date headers (`date_header_view.xml`), and settings (`root_preferences.xml`).
- **Google Gallery (`com.google.android.apps.photosgo`)**: proprietary APK not pulled directly (search confirmed APKMirror/Uptodown only); used Apache-2.0 Glimpse layouts + local Material Symbols / Quantum drawables already staged in `..\artifacts\m4_ref\`.
- **Asset extraction** ([gen_gallery_assets.py](../patches/m4_7e/gallery/gen_gallery_assets.py)): rasterized 38 crisp `22x22` LDPI white PNG glyphs via `resvg-py` + PIL plus `48x48` `ic_launcher.png` from `li_gallery.svg` (every icon verified non-blank).

## 2. Camera-Preservation Audit

Live audit of `tassve_kk_mod` confirmed separate APKs (no `Gallery2.apk` on this build):
- `/system/app/Gallery.apk` (`com.android.gallery`, `645,043 B`) — **kept intact** on device.
- `/system/app/LegacyCamera.apk` (`com.android.camera`, `2,625,439 B`) — **kept intact** on device.
- Disabled **only** legacy Gallery UI/picker components via `pm disable`: `GalleryPicker`, `ImageGallery`, `ViewImage`, `MovieView`, `PickWallpaper`.
- Verified `android.media.action.STILL_IMAGE_CAMERA` still launches `LegacyCamera` cleanly (`m4_7e_camera_intact.png`).

## 3. Pure-Java API 19 Architecture (`patches/m4_7e/gallery/gallery_src/`)

Built as zero-dependency API 19 Java (`package="com.tassve.gallery"`, `android:largeHeap="false"`, Google Sans Flex `sans-serif`, live `com.tassve.ACTION_THEME_CHANGED` reactive, respecting live `Settings.Global.ANIMATOR_DURATION_SCALE`):

- **`GalleryActivity.java`**: 3-tab M3 Bottom Navigation Bar (`Photos`, `Albums`, `Search`) with animated sliding tonal pill indicator.
  - **Photos:** Date-grouped timeline (`Today`, `Yesterday`, formatted dates) with pinned sticky header (guarded against top-row overlap), right-edge fast-scroll scrubber + date bubble, video duration pill badges, and favorite markers.
  - **Albums:** 2-column rounded cards (`Favorites`, `Camera`, `Screenshots`, `Download`, plus `Trash`); long-press hides an album (manageable in Settings).
  - **Search:** M3 capsule search pill + filter chips (`All`, `Photos`, `Videos`, `Favorites`) matching filename, folder, or date.
  - **Multi-select & Picker:** Long-press activates circular checkmarks + contextual bottom bar (`Share`, `Fav`, `Move`/Copy, `Trash`/`Restore`). Handles `ACTION_PICK` / `ACTION_GET_CONTENT` MIME-filtered picks.
- **`MediaViewerView.java`, `ZoomImageView.java`, `ViewerActivity.java`**:
  - Shared-element zoom-in from thumbnail bounds and vertical drag-down-to-dismiss with live backdrop alpha fade.
  - Horizontal swipe prev/next, pinch-to-zoom (`1x..4x`), double-tap zoom (`1x <-> 2.5x`), pan, and single-tap chrome toggle.
  - Lean `VideoView` player (software-render compatible on `-gpu off`) with M3 thick-pill scrubber, play/pause, mute/unmute, and instant poster frame.
  - Slide-up M3 EXIF/Details sheet (name, date, resolution, size, duration, MIME, path, camera Make/Model/exposure via `ExifInterface`).
- **`PhotoEditorActivity.java`, `PhotoFilters.java`, `CropOverlayView.java`**:
  - Pure `Canvas` + `ColorMatrix` + `Bitmap` (preview `<= 440px`, save `<= 1600px`).
  - **Enhance:** Auto-enhance toggle + hold-to-compare original.
  - **Crop & Rotate:** Rule-of-thirds overlay with corner brackets, `Free` / `1:1` / `4:3` / `16:9` / `3:4` aspect chips, `90°` Rotate, Flip H/V, and centered `Tilt` straighten slider (`-45°..+45°`).
  - **Filters:** 13 curated Pixel-style presets (`Original`, `Vivid`, `Playa`, `Honey`, `Isla`, `Desert`, `Clay`, `Palma`, `Modena`, `Metro`, `West`, `Ollie`, `Onyx`) with live thumbnail strip.
  - **Adjust:** Centered M3 pill sliders for `Brightness`, `Contrast`, `Saturation`, `Warmth`, plus `Vignette` (`RadialGradient`).
  - **Save:** M3 dialog offering `Save as copy (keep original)` (`*_edited.jpg`) or `Overwrite original`, updating `MediaStore` cleanly.
- **`GallerySettingsActivity.java`**: M4.7C-2 grouped-card M3 Settings (zero Holo): Grid columns (`2`/`3`/`4`), Sort order (`Newest`/`Oldest`/`Name`/`Size`), Viewer background (`OLED Black`/`Theme Surface`), Trash toggle, Auto-play videos, Mute by default, Hidden folders manager, and Clear thumbnail cache (live KB readout).
- **`ThumbCache.java`**: Strict `6 MB` `LruCache`, 2-thread `MIN_PRIORITY` pool, `inSampleSize` + `RGB_565` + EXIF orientation rotation, video frame fallback via `MediaMetadataRetriever`.
- **Launcher integration:** Registered `com.tassve.gallery -> gallery` in `IconPackManager.java` (crisp transparent monochrome glyph, zero solid blobs), updated default page 0 in `LayoutStore.java`, and wired `WallpaperPickerActivity.java` / `TassveLauncherActivity.java` to `com.tassve.gallery/.GalleryActivity`.

## 4. Metrics & Verification

- **Built APKs:**
  - `TassVEGallery.apk`: **`110,200 B` (`107.6 KB`)**, DEX `134,736 B`, SHA-256 `65C583251FD8` (under `184,320 B` cap).
  - `TassVELauncher.apk`: **`146,841 B` (`143.4 KB`)**, DEX `154,288 B`, SHA-256 `14DEEF5335AB`.
- **Gallery PSS:** **`7,462 KB` (`7.3 MB`)** after multi-tab, viewer, and video usage.
- **Benchmark (`m4_7e_pixel_gallery_20270101_221920`):**
  - Cold boot: **`55.2 s`**
  - Idle ActiveUsed: **`67.57 MB`** (`202.43 MB` headroom vs 270 MB cap)
  - Idle Total PSS: **`91.96 MB`** (`178.04 MB` headroom)
  - Stress ActiveUsed: **`78.82 MB`** | Stress PSS: **`100.83 MB`** | **`LMK_KILLS=0`**
  - Launch latency: `Settings: 2,904 ms`, `Phone: 2,409 ms`, `Calculator: 1,136 ms`, `Launcher: 0 ms`
  - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`6` pre-existing emulator hw log loops)
  - TLS: `TLS 1.2` default (`[TLSv1, TLSv1.1, TLSv1.2]`), `174` CA roots
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Fixes caught during visual review:**
  - Startup NPE in `GalleryActivity.onScroll()` before `mStickyHeader` init (`if (mStickyHeader == null) return;`).
  - Double `"Today"` sticky header overlap at scroll top `0` (hidden when `first == 0 && firstChild.getTop() >= 0`).
  - Darkened viewer top gradient scrim (`0xCC` -> `0xE6`) for legibility over bright frames.
- **Proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7e_launcher_gallery_normal.png`, `m4_7e_launcher_gallery_mono.png`
  - `m4_7e_gallery_photos.png`, `m4_7e_gallery_albums.png`, `m4_7e_gallery_search.png`
  - `m4_7e_gallery_viewer.png`, `m4_7e_gallery_exif.png`
  - `m4_7e_gallery_editor_filters.png`, `m4_7e_gallery_editor_crop.png`, `m4_7e_gallery_editor_adjust.png`, `m4_7e_gallery_edited_saved.png`
  - `m4_7e_gallery_settings.png`, `m4_7e_camera_intact.png`
- **Backup & Rollback:** 7 pre-M4.7E files + `manifest.json` in `..\artifacts\backups_m4_7e\gallery\`; rollback via [rollback_m4_7e_gallery.ps1](../patches/m4_7e/rollback_m4_7e_gallery.ps1).
