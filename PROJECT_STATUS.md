# TassVE ROM - Project Status

- **Milestone 3 (under-the-hood optimization): COMPLETE** (M3.1 audit, M3.2 baseline, M3.3 Tier 1, M3.4a core engine, M3.4b UI/apps, M3.5 bug fix and soak).
- **Milestone 4.0 (pre-M4 repo-bridge verification & Quick Settings fix): COMPLETE** (see [docs/m4_0_quick_settings_fix.md](docs/m4_0_quick_settings_fix.md)).
- **Milestone 4.1 (Mini Pixel design system, hinted LDPI font & global `framework-res` theme): COMPLETE** (see [docs/m4_1_pixel_foundation.md](docs/m4_1_pixel_foundation.md) and [docs/m4_design_system.md](docs/m4_design_system.md)).
- **Milestone 4.2 (Mini Pixel 2-stage shade, Material Symbols icons, Recents & Lockscreen): COMPLETE** (see [docs/m4_2_pixel_systemui.md](docs/m4_2_pixel_systemui.md)).
- **Milestone 4.3 (Custom Ultra-Lean Mini Pixel Launcher & Native Pixel Widgets): COMPLETE** (see [docs/m4_3_pixel_launcher.md](docs/m4_3_pixel_launcher.md)).
- **Milestone 4.4 (Pixel "Wallpaper & Style" Hub, Mini Pixel Settings, Dialer/Contacts & Flat Dark LatinIME Skin): COMPLETE** (see [docs/m4_4_pixel_core_apps.md](docs/m4_4_pixel_core_apps.md)).
- **Milestone 4.5 (Essential Stock System Apps Overhaul & GitHub Benchmark Suite): COMPLETE** (see [docs/m4_5_pixel_essential_apps.md](docs/m4_5_pixel_essential_apps.md) and [docs/benchmarks.md](docs/benchmarks.md)).
- **Milestone 4.6A (Authentic Pixel System Chrome, Motion, Lockscreen, Recents, Keyboard & Launcher Overhaul): COMPLETE** (see [docs/m4_6a_pixel_shell_overhaul.md](docs/m4_6a_pixel_shell_overhaul.md)).
- **Milestone 4.6B (App Cleanup & Material 3 Pixel Rebuilds: Settings, Files, Clock, Calculator, Phone, Contacts, Messages): COMPLETE** (see [docs/m4_6b_pixel_apps_rebuild.md](docs/m4_6b_pixel_apps_rebuild.md)).
- **Milestone 4.7A (Google Sans Flex Font, 100% Transparent Pixel Status Bar, Rebuilt OLED Shade, M3 Dialogs, Recents & Motion): COMPLETE** (see [docs/m4_7a_shell_shade_recents.md](docs/m4_7a_shell_shade_recents.md)).
- **Milestone 4.7B (Pixel/Lawnicons App Icons, 1:1 Scalloped Analog Clock, Unlocked 5-Slot Centered Pure-Blur Dock, Frosted Drawer, 4-Handle Resize, Zero AlertDialog, Exported M3 Wallpaper Picker & SystemUI Tint Shade / Baked-Blur Recents): COMPLETE** (see [docs/m4_7b_launcher_overhaul.md](docs/m4_7b_launcher_overhaul.md)).
- **Milestone 4.7C (Pixel Settings, Wallpaper & Style, M3 Animated Switches, Scroll-Reset Fix, Shared X-Axis Animations & Global M3 Dialog Overhaul): COMPLETE** (see [docs/m4_7c_settings_dialogs.md](docs/m4_7c_settings_dialogs.md)).
- **Milestone 4.7C-2 (Ground-Up Pixel Material 3 Settings Rebuild — Zero Stock KitKat Fallbacks, 18 Native M3 Sub-Screens, Live Search, Intent Intercepts): COMPLETE** (see [docs/m4_7c2_settings_rebuild.md](docs/m4_7c2_settings_rebuild.md)).
- **Milestone 4.7D (Ground-Up Pixel Material 3 In-Call Screen, Phone, Clock, Calculator & Contacts/Messages Motion Parity) + M4.7D-2 (Pixel Clock Expressive Replica & APK-Inspected 1:1 Pixel Phone/In-Call Rebuild from Google Phone v250) + M4.7D-3 (Live Timer Notification, Scroll-Wheel Picker, In-Place Alarm Animation & Screen-Off Wake): COMPLETE** (see [docs/m4_7d_essential_apps.md](docs/m4_7d_essential_apps.md) and [docs/m4_7d2_pixel_phone.md](docs/m4_7d2_pixel_phone.md)).
- **Milestone 4.7E (Kill Stock DocumentsUI & Build 1:1 Pixel File Picker Mode in `TassVEFiles`, `67.0 KB`, `com.google.android.documentsui` v17 APK-inspected, `PickerFileProvider`, Contacts & Wallpaper Picker wired): COMPLETE** (see [docs/m4_7e_pixel_file_picker.md](docs/m4_7e_pixel_file_picker.md)).
- **Milestone 4.7F (APK-Inspected 1:1 Pixel Contacts & Contacts Settings Rebuild in `TassVEContacts`, `99.5 KB`, `com.google.android.contacts` v4.85 inspected, shorter 3-tab M3 bottom bar, Highlights, Organize, Merge & fix, vCard 3.0 Import/Export via `TassVEFiles`, native M3 Settings; `0` crashes): COMPLETE** (see [docs/m4_7f_pixel_contacts.md](docs/m4_7f_pixel_contacts.md)).
- **Milestone 4.7G (Full Pixel Settings Expansion + SystemUI/Keyguard Hooks: `TassVESettings.apk` `160.9 KB`, Location, Accessibility w/ centered M3 Audio Balance pill, VPN, APN, Hotspot/Tethering, Bluetooth sharing, USB mode, Default apps, Device care, per-app Notifications, Move to SD, Battery % & Saver schedule, Storage categories & SD mount/format, real `LockPatternUtils` PIN/Pattern/Password + `Keyguard` M3 bouncer, Keyboard/Dictionary/Pointer speed, full Timezone picker, on-demand Running services, editable Device name; `0` crashes): COMPLETE.**
- **Milestone 4.7H (15-Bug Polish Pass: `TassVESettings.apk` `168.9 KB`, `SystemUI.apk`, `framework.jar`, `services.jar`; safe `0.25f` Battery Saver animator + eco leaf icon, all audio streams max `15`, `WRITE_SECURE_SETTINGS` app-notif perm, removed vibrate/silent icons & Blink LED, two-way Auto-rotate sync, real Location app icons, `M3SeekPill`-matched Audio Balance slider, sorted Network/Connected hubs + dedicated Wi-Fi/Mobile/Hotspot/BT screens + unified Hotspot dialog, One UI-style M3 QS preview sheets, animated M3 Device care ring gauge; `0` crashes): COMPLETE.**
- **Milestone 4.7I (Multi-Frame Settings & Switch Animations Fix: `TassVESettings.apk` `168.9 KB`, `SystemUI.apk`; removed `animMs()` double-scaling, `1.0x` default scale preserved in Battery Saver, `OnPreDrawListener` Shared X-Axis transitions, deferred `M3Switch` start after IPC/layout, `sSelfRotateTs` guard on Auto-rotate, deferred `Use location` & `HealthRingView` animations, `SystemUI` `onThemeChanged` duration-scale sync; live `fb0` burst proof: 8 unique nav frames, 13 unique switch frames, 11 unique auto-rotate frames, `0` crashes): COMPLETE.**
- **Milestone 4.7J (Audio Balance 1% Precision, App Notif AppOps Identity Fix, Animated Live QS Tile Editor, Permanent Bluetooth Discoverable Toggle: `TassVESettings.apk` `168.9 KB`, `SystemUI.apk`, `services.jar`; removed `±5%` balance deadzone + added `-1% L`/`Center`/`+1% R` pills, wrapped `NotificationManagerService` AppOps calls in `Binder.clearCallingIdentity()` + `WRITE_SECURE_SETTINGS`, added in-place animated swap + tonal aligned arrows + live shade sync for QS tile editor, replaced 2-min BT discoverable with permanent `Always discoverable` toggle; `0` crashes): COMPLETE.**
- **fix(recents) (Pixel M3 Recents Rebuild & Black/Blank Preview Fix: `SystemUI.apk`, `services.jar`; replaced KitKat `RecentsPanelView`/`FadedEdgeDrawHelper` with standalone `PixelRecentsView` carousel, removed black side fading edges, eliminated multi-pulse open animations, fixed `onStop`/toggle blank race, faded side-peek card headers, added `lastThumbnail` fallback + `sLayerShotFailed` latch + `ACTION_TASK_THUMBNAIL_UPDATED` push, rebuilt zero-Holo M3 App Options modal; SystemUI TOTAL PSS `12.6 MB`, `0` crashes): COMPLETE.**
- **fix(calc) (Pixel Calculator 9.1 M3E Rebuild & Bottom Clipping Fix: `TassVECalculator.apk` `90,308 B`; see [docs/fix_calc_pixel_rebuild.md](docs/fix_calc_pixel_rebuild.md); extracted 39 `glyph_*` vectors preserving optical viewport height, `FontMetrics`-clamped `CalcTextView`, morphing pill-to-squircle `CalcKeyButton`, 3x4 scientific + `INV` + `DEG`/`RAD`, inline pull-down History, zero-Holo M3 Clear dialog, live `ACTION_THEME_CHANGED`; TOTAL PSS `6.1 MB`, `0` crashes): COMPLETE.**
- **fix(calendar) (Remove Stock Calendar App, Preserve Date & Time: removed `/system/app/Calendar.apk` + dalvik-cache + app data, kept `/system/priv-app/CalendarProvider.apk`, removed `com.android.calendar` from launcher defaults and routed At a Glance taps to `Settings.ACTION_DATE_SETTINGS`; `TassVELauncher.apk` `142,256 B`, `0` crashes): COMPLETE.**
- **fix(ui) (5 UI Polish Fixes: `SystemUI.apk`, `Keyguard.apk`, `TassVELauncher.apk`, `TassVESettings.apk`, `TassVEStyle.apk`; expandable notifications w/ 1-finger drag + M3 chevron, fixed status bar black flash on press/boot, tightened icon spacing `24dp->16dp`, interactive 60Hz `Choreographer` spring app drawer, removed hardcoded Keyguard `0x70000000` tint and added `Lockscreen dark tint` toggle in Wallpaper & style; `0` crashes): COMPLETE.**
- **Next:** Milestone 5 (real GT-S5570I hardware / CM11 packaging).
- **Milestone 5:** real GT-S5570I hardware / CM11 packaging, upcoming.
- Emulator workbench lives in [tassve-emulator](https://github.com/Un920/tassve-emulator) (v1.0.0, complete).

## Hard Constraints

ARMv6 + VFP only (no ARMv7, no NEON). About 270 MB RAM. 240x320 LDPI. About 180 MB `/data`. Total local artifact budget stays small; never commit binaries.

## M3 Final Metrics

See the headline table in [README.md](README.md) and full detail in [docs/m3_5_bugfix_soak_results.md](docs/m3_5_bugfix_soak_results.md).

## Reports

- [docs/m3_audit_kitkat.md](docs/m3_audit_kitkat.md)
- [docs/baseline_m1.md](docs/baseline_m1.md), [docs/baseline_m2_4_kitkat.md](docs/baseline_m2_4_kitkat.md)
- [docs/m3_3_tier1_results.md](docs/m3_3_tier1_results.md)
- [docs/m3_4a_core_engine.md](docs/m3_4a_core_engine.md), [docs/m3_4b_ui_apps.md](docs/m3_4b_ui_apps.md)
- [docs/m3_5_bugfix_soak_results.md](docs/m3_5_bugfix_soak_results.md)
- [docs/m4_0_quick_settings_fix.md](docs/m4_0_quick_settings_fix.md)
- [docs/m4_design_system.md](docs/m4_design_system.md), [docs/m4_1_pixel_foundation.md](docs/m4_1_pixel_foundation.md)
- [docs/m4_2_pixel_systemui.md](docs/m4_2_pixel_systemui.md), [docs/m4_3_pixel_launcher.md](docs/m4_3_pixel_launcher.md)
- [docs/m4_4_pixel_core_apps.md](docs/m4_4_pixel_core_apps.md)
- [docs/m4_5_pixel_essential_apps.md](docs/m4_5_pixel_essential_apps.md), [docs/benchmarks.md](docs/benchmarks.md)
- [docs/m4_6a_pixel_shell_overhaul.md](docs/m4_6a_pixel_shell_overhaul.md), [docs/m4_6b_pixel_apps_rebuild.md](docs/m4_6b_pixel_apps_rebuild.md)
- [docs/m4_7a_shell_shade_recents.md](docs/m4_7a_shell_shade_recents.md), [docs/m4_7b_launcher_overhaul.md](docs/m4_7b_launcher_overhaul.md), [docs/m4_7c_settings_dialogs.md](docs/m4_7c_settings_dialogs.md), [docs/m4_7c2_settings_rebuild.md](docs/m4_7c2_settings_rebuild.md), [docs/m4_7d_essential_apps.md](docs/m4_7d_essential_apps.md), [docs/m4_7d2_pixel_phone.md](docs/m4_7d2_pixel_phone.md), [docs/m4_7e_pixel_file_picker.md](docs/m4_7e_pixel_file_picker.md), [docs/m4_7f_pixel_contacts.md](docs/m4_7f_pixel_contacts.md)