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

## 5. M4.7D-3 Follow-Up — All 8 User-Reported Polish & Feature Fixes

1. **Unclipped Hang-Up Pill (`TassveInCallUI.java`)**: Reduced `avatarWrap` to `92x86px` (`setClipChildren(false)`, halos `78`/`66`, avatar `54`), pills to `42x35px`, red End Call pill to `94x36px` (`topMargin=10`), and vertical padding `(12, statusBar+5, 12, 10)` so the red End Call pill has clean bottom margin in every call state.
2. **Caller Name & Number Above Avatar (`TassveInCallUI.java`)**: Reordered to match Google Phone v250 `layout/0x7f0e013b.xml`: `status -> name -> number -> timer pill -> avatar halo -> bottom controls`.
3. **Hidden Mute & Speaker Status Bar Icons (`SystemUI_m4_7d3.apk`, `1,332,429 B`, `arsc_mod4=0`, SHA-256 `9075AD4A6FE9`)**: Added `CallChromeBridge.applySlotVisibility(slot, view)` hooked into `PhoneStatusBar.addIcon()` and `updateIcon()` ([CallChromeBridge.java](../patches/m4_7d3/sysui_src/com/android/systemui/tassve/CallChromeBridge.java), [patch_sysui_m4_7d3.ps1](../patches/m4_7d3/patch_sysui_m4_7d3.ps1)), setting `View.GONE` for `"mute"` and `"speakerphone"` with zero slot index shift.
4. **Simplified `More` Sheet -> `Hold` + Full Bluetooth Call Audio (`Dialer_m4_7d2.apk`, `1,681,790 B`, `arsc_mod4=0`, SHA-256 `F90A1E4FACFF`)**: Removed Add/Swap/Merge rows. Kept `Hold / Resume` and added full `Bluetooth` call routing via `CallCommandClient.getInstance().setAudioMode(AudioMode.BLUETOOTH)` + `AudioManager` SCO fallback. `CallChromeBridge.initBtBridge()` in `SystemUI.apk` (which already holds `BLUETOOTH` + `WRITE_SETTINGS`) publishes the real connected HFP headset name into `Settings.System["tassve_bt_hfp_name"]`, displayed under `"Bluetooth"` (e.g. `"Pixel Buds Pro"` or `"Not connected"`).
5. **Pixel Missed Call Status Bar & In-App Icon (`framework-res_m4_7d3.apk`, `11,056,606 B`, `arsc_mod4=0`)**: Replaced legacy 2011 hollow `stat_notify_missed_call.png` & `sym_call_missed.png` across all 8 DPI entries in `framework-res.apk` via [patch_framework_missed.py](../patches/m4_7d3/patch_framework_missed.py) with a crisp solid Pixel Material Symbols Rounded handset + missed bounce arrow. Updated `ic_call_in`/`ic_call_out`/`ic_call_missed` in `TassVEPhone.apk` to rounded Material Symbols paths.
6. **Dedicated Native M3 Call Settings (`PhoneSettingsActivity.java` + `PhonePrefs.java`)**: Drawer `Settings` button now opens `PhoneSettingsActivity` inside `TassVEPhone.apk` (`67,899 B` / `66.3 KB`, DEX `71,408 B`, SHA-256 `8D10C8248C64`) with animated pure-`Canvas` M3 switches, grouped rounded cards, Shared X-Axis transitions, and live `ACTION_THEME_CHANGED`:
   - **Quick dial** (Item 8): show/hide row, source mode (`Favorites only` / `Favorites & top contacts` / `Recent callers`), and **Manage pinned contacts** multi-select dialog updating `ContactsContract.Contacts.STARRED` directly.
   - **Sounds & vibration**: dialpad tones (`dtmf_tone`), vibrate on ring (`vibrate_when_ringing`), ringtone picker (`RingtoneManager.ACTION_RINGTONE_PICKER`).
   - **Voicemail**: voicemail number for long-press `1` (default `*86`), voicemail notifications toggle, one-tap Call voicemail.
   - **Calls & history**: group repeat calls toggle, 4 editable quick decline SMS responses, clear call history confirm dialog, and carrier/network settings shortcut (`com.android.phone/.CallFeaturesSetting`).
7. **Uniform 3-Tab Bottom Nav + Long-Press `1` Voicemail (`PhoneActivity.java`)**: Removed Voicemail tab -> uniform `Home | Contacts | Keypad` 3-tab bar. Key `1` displays a subtle voicemail glyph and long-press dials the configured voicemail number (`PhonePrefs.voicemailNumber()`).

- **Verification (`m4_7d3_phone_fixes_20261230_040929`):** Cold boot `55.2 s`, Idle ActiveUsed **`72.75 MB`** (`197.25 MB` headroom), Idle Total PSS **`93.35 MB`** (`176.65 MB` headroom), Stress ActiveUsed **`82.69 MB`**, Stress PSS **`104.89 MB`**, `LMK_KILLS=0`, crashes `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`8` pre-existing emulator hw log loops), `CACERTS=174`, `TLS12_DEFAULT=True`.
- **Proof screenshots** (`..\artifacts\screenshots\`): `m4_7d3_phone_home.png`, `m4_7d3_phone_keypad.png`, `m4_7d3_phone_settings_2.png`, `m4_7d3_incall_mute_spk.png`, `m4_7d3_incall_more_bt.png`, `m4_7d3_incall_more_bt_name.png`, `m4_7d3_incoming.png`, `m4_7d3_missed_statusbar.png`.
- **Backup & Rollback:** `..\artifacts\backups_m4_7d3\` (5 files + `manifest.json`), [rollback_m4_7d3.ps1](../patches/m4_7d3/rollback_m4_7d3.ps1), [apply_m4_7d3.ps1](../patches/m4_7d3/apply_m4_7d3.ps1).
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).

## 6. M4.7D-4 Follow-Up — Voicemail Unset, Speed Dial (2–9), Tab Order, Accessibility & Pixel Heads-Up Incoming Call Popup

1. **Unsettable Voicemail Number (`PhonePrefs.java`, `PhoneSettingsActivity.java`)**: Removed forced `"*86"` fallback on empty strings; added red `Unset` pill button in the Voicemail number dialog and empty-save support. Shows `"Not set (hold 1 to call)"` when empty; holding `1` when unset toasts `"No voicemail number set"`.
2. **Removed `Call voicemail` button (`PhoneSettingsActivity.java`)**: Removed row from the Voicemail group (`Voicemail notifications` closes the card cleanly).
3. **Speed Dial on long-press `2`–`9` (`PhoneActivity.java`, `PhonePrefs.java`, `PhoneSettingsActivity.java`)**:
   - Long-pressing any unassigned digit `2`–`9` opens a native M3 `"Assign speed dial #N"` dialog to pick any contact or enter a custom number (`m4_7d4_speed_dial_dialog.png`).
   - Assigned keys show a subtle accent dot and dial immediately on long-press (`"Calling <Name>"`).
   - Manage/clear assignments in `Call settings` -> **Speed dial (2–9)**.
4. **Tab order left-to-right: `Keypad | Recents | Contacts` (`PhoneActivity.java`)**: Reordered bottom nav (`TAB_KEYPAD = 0`, `TAB_HOME/Recents = 1` default landing, `TAB_CONTACTS = 2`).
5. **Accessibility call controls (`PhoneSettingsActivity.java`, `TassveInCallUI.java`, `CallChromeBridge.java`, `patch_incall_smali.py`)**:
   - **Volume button answers**: `tassve_vol_answer` hooked into `InCallActivity.onKeyDown()` (`KEYCODE_VOLUME_UP` / `KEYCODE_VOLUME_DOWN` answers ringing call).
   - **Power button ends/declines call**: `tassve_power_decline` hooked into `InCallActivity.onKeyDown()` (`KEYCODE_POWER` declines ringing call) AND synced to real KitKat `Settings.Secure.incall_power_button_behavior` (`2` hangup / `1` screen off) via `SystemUI`'s `CallChromeBridge` (`WRITE_SECURE_SETTINGS`).
6. **Pixel Material 3 Heads-Up Incoming Call Popup (`TassveIncomingPopup.java`, `TassvePopupBridge.java`)**:
   - KitKat lacks native heads-up incoming call banners; added a SystemUI `TYPE_SYSTEM_ERROR` floating banner (`#211F28`, `16px` radius, hairline border, pulsing unclipped avatar halo, `ContactsContract.PhoneLookup` caller name, `"Incoming call"` accent subtitle, solid red `Decline` pill `#D93025` & green `Answer` pill `#1E8E3E` with solid Material handset paths).
   - Smooth M3 slide-down/fade entrance, swipe-up to dismiss, tap body to expand full-screen `InCallActivity`.
   - `StatusBarNotifier.configureFullScreenIntent()` defers full-screen hijack when screen is ON & unlocked so the popup floats cleanly over the user's current app (`m4_7d4_incoming_popup.png`). When screen is off/locked, KitKat launches the full-screen Pixel Incoming Call screen as usual.
   - `Decline` and `Answer` trigger `CallCommandClient.rejectCall()` / `answerCall()` + `InCallActivity` launch directly.

- **Built APKs:** `TassVEPhone.apk` (`71,995 B` / `70.3 KB`, SHA-256 `8DD0A9F3799B`), `Dialer_m4_7d2.apk` (`1,682,797 B`, `arsc_mod4=0`, SHA-256 `341A07A8BE44`), `SystemUI_m4_7d3.apk` (`1,337,602 B`, `arsc_mod4=0`, SHA-256 `98E846E5B9CA`).
- **Benchmark (`m4_7d4_popup_speeddial_a11y_20261230_114841`):** Cold boot `60.4 s`, Idle ActiveUsed **`70.11 MB`** (`199.89 MB` headroom), Idle Total PSS **`94.16 MB`** (`175.84 MB` headroom), Stress ActiveUsed **`80.53 MB`**, Stress PSS **`103.28 MB`**, `LMK_KILLS=0`, crashes `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`8` pre-existing emulator hw log loops), `CACERTS=174`, `TLS12_DEFAULT=True`.
- **Proof screenshots** (`..\artifacts\screenshots\`): `m4_7d4_speed_dial_dialog.png` (showing `Keypad | Recents | Contacts` + native M3 Speed dial dialog), `m4_7d4_incoming_popup.png` (floating Pixel heads-up popup right over `Call settings`).
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).

## 7. Unified Pixel Material 3 Contact Creator & Editor (`TassVEContacts` + `TassVEPhone` + `TassVEMessages`)

Eliminated both duplicate contact creators (stock KitKat `com.android.contacts/.activities.ContactEditorActivity` fallback from Phone, and old 3-field `AlertDialog` popup in `TassVEContacts`) with a single full-screen Pixel M3 `ContactEditorActivity` built from scratch:

1. **Full-Screen `ContactEditorActivity.java` (`TassVEContacts.apk`, `55,359 B` / `54.1 KB`, DEX `71,744 B`, SHA-256 `95B20AC257AC`)**:
   - Pure API 19 Java + Google Sans Flex + Material Symbols Rounded icons (`gen_m4_6b_assets.py`), live `ACTION_THEME_CHANGED` accents, press-scale + fade transitions, and pure-`Canvas` `M3RoundedBg` / `ContactPhotoView` (`BitmapShader` circular cropping).
   - Sticky top bar: Close (`X`, dirty-checked M3 `"Discard changes?"` dialog), `"Create contact"` / `"Edit contact"`, and filled accent `"Save"` pill.
   - Centered circular avatar (live monogram update on typing First name!) + `"Add picture"` / `"Change photo"` / `"Remove"` pills using `ACTION_GET_CONTENT` (`image/*`, compatible with Gallery & `TassVEFiles`), center-cropped to `256x256` JPEG in `Photo.PHOTO`.
   - Rounded M3 outlined input fields (`9px` / `12dp` LDPI corners, live accent focus border + floating mini caption, calm unfocused launch state) covering:
     - First name, Last name + expandable Prefix / Middle / Suffix / Nickname.
     - Company & Title (`Organization`).
     - Repeatable Phone rows with M3 rounded label picker dialog (`Mobile` / `Home` / `Work` / `Main` / `Other`, crisp chevron drawable — zero tofu glyphs) + `"+ Add phone"` pill.
     - Repeatable Email rows with M3 label picker (`Home` / `Work` / `Other`) + `"+ Add email"` pill.
     - Collapsible `"More fields"` (auto-expanded when populated): Address (`StructuredPostal`), Birthday / Significant date (`Event` + type pill + `DatePickerDialog`), and Notes (`Note`).
   - Full `ContactsContract` read/write: in-place `Data` updates on `RawContacts` in Edit mode (preserving `CONTACT_ID`, `STARRED`, and Speed Dial links) and atomic `applyBatch` inserts in Create mode. Honors incoming `Insert.PHONE`, `SECONDARY_PHONE`, `TERTIARY_PHONE`, `NAME`, `EMAIL`, `COMPANY`, `JOB_TITLE`, `POSTAL`, `NOTES` extras.
2. **Enhanced `ContactsActivity.java` Detail View**: Deleted `showEditDialog()` & `insertContact()` completely; `"+"` FAB and `"Edit"` pill launch `ContactEditorActivity`. Detail view renders circular photo/monogram, Company/Title/Nickname subtitle, all Phone & Email rows with labels, Address, Birthday/Event, Notes, and M3 `"Delete contact?"` dialog. Handles `ACTION_VIEW` on item contact URIs.
3. **System-Wide Deduplication (`AndroidManifest.xml`, `apply_contact_editor.ps1`)**:
   - Exported `ContactEditorActivity` at `priority="200"` for `ACTION_INSERT`, `ACTION_INSERT_OR_EDIT`, and `ACTION_EDIT` on `Contacts`, `RawContacts`, and `person` dir/item MIME types. Added `READ_EXTERNAL_STORAGE` for picked photos.
   - Disabled 8 stock `com.android.contacts` editor/launcher activities (`PeopleActivity`, `ContactEditorActivity`, `ContactEditorAccountsChangedActivity`, `ContactDetailActivity`, `ConfirmAddDetailActivity`, `ShowOrCreateActivity`, `ContactSelectionActivity`, `QuickContactActivity`) while keeping `ContactsProvider.apk` 100% intact.
   - Wired `TassVEPhone` (`71,995 B` / `70.3 KB`, SHA-256 `C846F65A81D2`): added `"Create new contact"` + `"Add to existing"` pill bar above Keypad for unknown dialed numbers, `"Save"` chip on expanded unknown Recents rows, native M3 contact picker for `"Add to existing"` launching `ACTION_EDIT` + `Insert.PHONE`.
   - Wired `TassVEMessages` (`29,887 B` / `29.2 KB`, SHA-256 `8896529C729F`): added `ic_person_add` header action on unknown SMS threads launching `ContactEditorActivity` with `Insert.PHONE`.
4. **Live Verification & Safety**:
   - Implicit `ACTION_INSERT` (`vnd.android.cursor.dir/contact`) resolves strictly to `com.tassve.contacts/.ContactEditorActivity` (zero fallback to stock KitKat).
   - End-to-end tested & screenshot-verified in `..\artifacts\screenshots\`: `m4_7d2_contact_editor_phone_keypad.png`, `m4_7d2_contact_editor_from_phone.png`, `m4_7d2_contact_editor_from_phone_scrolled.png`, `m4_7d2_contact_editor_two_phones.png`, `m4_7d2_contact_editor_label_picker.png`, `m4_7d2_contact_editor_more_fields.png`, `m4_7d2_contact_editor_filled.png`, `m4_7d2_contact_editor_contacts_list.png`, `m4_7d2_contact_editor_detail.png`, `m4_7d2_contact_editor_detail_scrolled.png`, `m4_7d2_contact_editor_from_contacts.png`, `m4_7d2_contact_editor_edit.png`, `m4_7d2_contact_editor_edit_scrolled.png`, `m4_7d2_contact_editor_in_phone.png`.
   - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (note: broad `lowmemorykiller|Killing .*adj` logcat grep counted `10` lines during heavy interactive `uiautomator`/`am force-stop` testing; no foreground crash observed).
   - Safety: `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
   - Deploy script: [apply_contact_editor.ps1](../patches/m4_7d2/apply_contact_editor.ps1). Pre-change APK backups in `..\artifacts\backups_m4_7d2\contact_editor\`.
