# Milestone 4.7E — Remove Stock DocumentsUI & Build 1:1 Pixel File Picker Mode (`TassVEFiles`)

Executed on 2026-12-30 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and the host Android SDK were untouched.

## 1. Real Pixel File Picker APK Inspection (`com.google.android.documentsui` v17)

Downloaded `DocumentsUIGoogle.apk` (`10,078,462 B`, `versionCode: 370546200`, `versionName: 17`, `minSdkVersion: 31`, `targetSdkVersion: 37`) into `..\artifacts\m4_ref\google_documentsui.apk` and disassembled resources via `apktool_2.12.1.jar -s` into `..\artifacts\m4_ref\google_documentsui_src\`:

- **Shell & drawer** (`layout/drawer_layout_m3.xml`, `layout/item_root_m3.xml`): modal slide-out Roots drawer with capsule active highlight, root header, and subtle section divider separating category roots from storage roots.
- **Top app bar & filter chips** (`layout/directory_app_bar_m3.xml`, `layout/directory_header_m3.xml`, `layout/search_chip_row_m3.xml`): hamburger menu, capsule `"Search"` bar, Grid/List toggle, Sort action, contextual selection bar, and horizontal M3 filter chips (`Recent`, `Images`, `Videos`, `Audio`, `Docs`, `Downloads`).
- **Grid & list items** (`layout/item_photo_grid_m3.xml`, `layout/item_doc_list_m3.xml`): rounded thumbnail grid cells with selection check circle & accent border, clean list rows with rounded thumbnail/tonal badge + `MIDDLE`-ellipsized filename + `size · date` metadata.
- **Save-As bar** (`layout/fragment_save_m3.xml`): bottom bar with filename `EditText` and filled accent `"Save"` pill.
- **Extracted M3 vector icons** via [gen_picker_assets.py](../patches/m4_7e/gen_picker_assets.py) (14 crisp `22x22` LDPI PNGs rasterized via `resvg-py`): `ic_menu` (`ic_hamburger_m3.xml`), `ic_grid_view` (`ic_menu_view_grid_m3.xml`), `ic_list_view` (`ic_menu_view_list_m3.xml`), `ic_sort` (`ic_sort_m3.xml`), `ic_check` (`ic_check_m3.xml`, sanitized leading typo `'v'` before `'M'`), `ic_recent` (`ic_root_recent_m3.xml`), `ic_phone_storage` (`ic_root_smartphone.xml`), `ic_sd_card` (`ic_sd_storage.xml`), `ic_chip_image`, `ic_chip_video`, `ic_chip_audio`, `ic_chip_doc`, `ic_root_download`, and `ic_save`.

## 2. Dedicated Pixel File Picker Mode Inside `TassVEFiles` (Pure API 19 Java)

- **`AndroidManifest.xml`** ([AndroidManifest.xml](../patches/m4_6b/files_src/AndroidManifest.xml)):
  - Kept `.FilesActivity` strictly for `MAIN` + `LAUNCHER` + `DEFAULT`.
  - Added exported `.FilePickerActivity` at `priority="1000"` for `ACTION_GET_CONTENT`, `ACTION_OPEN_DOCUMENT`, `ACTION_CREATE_DOCUMENT`, and `ACTION_PICK` (`image/*`, `audio/*`, `video/*`, `*/*`).
  - Added `.PickerFileProvider` (`com.tassve.files.provider`, `exported="false"`, `grantUriPermissions="true"`).
- **`PickerFileProvider.java`** ([PickerFileProvider.java](../patches/m4_6b/files_src/src/com/tassve/files/PickerFileProvider.java)):
  - Serves canonicalized `content://com.tassve.files.provider/storage/<rel>` URIs (rejecting path traversal).
  - Supports `OpenableColumns.DISPLAY_NAME`, `OpenableColumns.SIZE`, `_data`, MIME resolution, and `openFile()` modes (`r`, `w`, `wt`, `wa`, `rw`, `rwt`) for `FLAG_GRANT_READ_URI_PERMISSION` / `FLAG_GRANT_WRITE_URI_PERMISSION` across UIDs.
- **`FilePickerActivity.java`** ([FilePickerActivity.java](../patches/m4_6b/files_src/src/com/tassve/files/FilePickerActivity.java)):
  - Real MIME-type filtering (`getType()` + `EXTRA_MIME_TYPES`), defaulting `image/*` and `video/*` straight into a 3-column `72x72` rounded thumbnail grid and `*/*` into `Recent` list mode.
  - Incompatible files are excluded in category/recent views and dimmed (`0.38f`) / disabled in directory browsing.
  - Async thumbnail loader with `2 MB` `LruCache`, 2-thread `MIN_PRIORITY` pool, `RGB_565` `76x76` center-crop, and `mRenderGen` stale-task cancellation (eliminates double-render stalls on launch).
  - Supports single-select tap-to-pick, multi-select (`EXTRA_ALLOW_MULTIPLE` via `ClipData` + contextual `"Select"` pill bar), and `ACTION_CREATE_DOCUMENT` (filename bar + overwrite confirmation + accent `"Save"` pill).
  - Live `com.tassve.ACTION_THEME_CHANGED` accents, Google Sans Flex typography, calm unfocused launch state, and `animator_duration_scale`-aware drawer/press transitions.
- **Built APKs**:
  - `TassVEFiles.apk`: **`68,629 B / 67.0 KB`** (DEX `81,136 B`, SHA-256 `6BF871FC0CF0`)
  - `TassVEContacts.apk`: **`55,359 B / 54.1 KB`** (DEX `71,668 B`, SHA-256 `F900A347F2EA`)
  - `TassVELauncher.apk`: **`142,256 B / 138.9 KB`** (DEX `143,456 B`, SHA-256 `620FFA48D380632AB3395509AD27597350CD5FE15030107AF1F71B7D2D83496F`)

## 3. Legacy `DocumentsUI` Removal & System-Wide Wiring

- Deploy script [apply_m4_7e.ps1](../patches/m4_7e/apply_m4_7e.ps1):
  - Removed `/system/app/DocumentsUI.apk` and `/data/dalvik-cache/*DocumentsUI.apk@classes.dex`.
  - Verified `/system/priv-app/ExternalStorageProvider.apk`, `/system/priv-app/MediaProvider.apk`, and `/system/priv-app/DownloadProvider.apk` remain 100% intact.
  - Disabled `com.android.gallery/com.android.camera.ImageGallery` so `image/*` picks never pop a legacy Gallery chooser.
- Wired `ContactEditorActivity.pickPhoto()` (direct `ACTION_GET_CONTENT` without `createChooser`), `WallpaperPickerActivity.onChooseFromFiles()`, and `TassveLauncherActivity.launchTassveFilesPicker()` directly to `com.tassve.files/.FilePickerActivity`.
- **Intent audit (`dumpsys package`, API 19 `pm` lacks `query-activities`)**:
  - `OPEN_DOCUMENT`: solely `com.tassve.files/.FilePickerActivity`.
  - `CREATE_DOCUMENT`: solely `com.tassve.files/.FilePickerActivity`.
  - `GET_CONTENT` / `PICK`: `com.tassve.files/.FilePickerActivity` (`priority="1000"`); legacy `ContactSelectionActivity` and `ImageGallery` disabled; zero `DocumentsUI` anywhere (`pm list packages | grep -i documentsui` empty).

## 4. Verification & Metrics

- **Cold boot**: `72.6 s` (post-fix cold reboot; initial post-removal cold boot `45.8 s`).
- **Memory**: `com.tassve.files` TOTAL PSS **`6,344 KB` (`6.2 MB`)**; `MemTotal: 339,048 kB`, `MemFree: 167,052 kB`, `Cached: 90,924 kB`.
- **Crashes**: `FATAL=0`, `ANR=0`, `native=0`, `StrictMode=0`, `SystemUI=0`, `lowmemorykiller=0` (1 unrelated pre-existing `SystemServer` `SecurityException` during early boot; **0** `SecurityException` from `PickerFileProvider` / `TassVEFiles` / `TassVEContacts` / `TassVELauncher`).
- **Proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7e_contacts_picker_grid.png` (Contacts `"Add picture"` -> `FilePickerActivity` 3x3 rounded thumbnail grid, visible `✓` on `Images` chip, calm unfocused `Search` pill)
  - `m4_7e_contacts_avatar_editor.png` & `m4_7e_contacts_avatar_detail.png` (Picked `pixel_sunset.jpg` saved and rendered cleanly as circular avatar on contact `Mina`)
  - `m4_7e_open_doc_chips.png` (`ACTION_OPEN_DOCUMENT` `*/*` with horizontal M3 filter chips and visible `✓` on `Recent`)
  - `m4_7e_roots_drawer.png` (Slide-out M3 Roots drawer: `Recent`, `Images`, `Videos`, `Audio`, `Documents`, `Downloads`, `Internal storage`)
  - `m4_7e_create_doc_saveas.png` (`ACTION_CREATE_DOCUMENT` Save-As bar; tapping `Save` created `/sdcard/Download/notes.txt`)
  - `m4_7e_files_launcher_normal.png` (Normal Launcher launch -> regular `FilesActivity` manager)
  - `m4_7e_wallpaper_picker_files.png` (Wallpaper Picker `"Choose photo" -> "Files"` -> `FilePickerActivity` `image/*` grid)
- **Safety**: `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Backup & Rollback**: 14 pre-M4.7E APKs/sources + SHA-256 manifest in `..\artifacts\backups_m4_7e\`; rollback via [rollback_m4_7e.ps1](../patches/m4_7e/rollback_m4_7e.ps1).
