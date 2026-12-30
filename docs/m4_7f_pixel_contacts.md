# Milestone 4.7F — APK-Inspected 1:1 Pixel Contacts & Contacts Settings Rebuild (`TassVEContacts`)

Executed on 2026-12-30 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and the host Android SDK were untouched.

## 1. Real Google Contacts APK Inspection (`com.google.android.contacts` v4.85)

Downloaded `google_contacts.apk` (`33,960,144 B`, `versionCode: 3288013`, `versionName: 4.85.26.956868485`, `minSdkVersion: 29`, `targetSdkVersion: 37`) into `..\artifacts\m4_ref\google_contacts.apk` and disassembled resources via `apktool_2.12.1.jar -s` into `..\artifacts\m4_ref\google_contacts_src\`:

- **Shell & bottom navigation** (`res/menu/navigation_menu.xml`, `res/layout/people_activity.xml`, `bottom_navigation_view.xml`): 3-tab short M3 Expressive `BottomNavigationView` (`Contacts`, `Highlights`, `Organize`, `m3_comp_nav_bar_container_height=64dp`, active pill indicator `56x32dp`, icon size `24dp`, label gap `4dp`) + `FloatingActionButton` (`marginBottom=16dp`, `marginEnd=24dp`).
- **Search bar & cards** (`open_search_layout_with_collapsing_app_bar.xml`, `raw_contact_list_item.xml`, `favorites_suggestion_card.xml`): `OpenSearchBar` (`m3_comp_search_bar_container_height=56dp`, `"Search contacts"` hint), `40dp` circular avatar rows, M3 shape tokens (`extra_small=4dp`, `medium=12dp`, `large=16dp`, `extra_large=28dp`).
- **Contacts Settings** (`res/xml/preference_display_options.xml`): `My info`, `Sort by`, `Name format`, `Default account`, `Phonetic name`, plus requested `Import (.vcf)`, `Export (.vcf)`, `Blocked numbers`, and `About Contacts`.
- **Dark M3 Expressive surface tokens** (`values/colors.xml`): `surface=#131314`, `surface_container_low=#1b1b1b`, `surface_container=#1e1f20`, `surface_container_high=#282a2c`, `surface_container_highest=#333537`, `on_surface=#e3e3e3`, `on_surface_variant=#c4c7c5`, `outline=#8e918f`.
- **Extracted Material Symbols / Quantum vectors** via [gen_contacts_assets.py](../patches/m4_7f/gen_contacts_assets.py) (36 crisp `22x22` LDPI PNGs rasterized via `resvg-py`, zero blank outputs): nav filled + outline (`quantum_gm_ic_person_*`, `gs_assistant_*`, `gs_book_*`), `gs_search`, `gs_add`, `gs_call`, `gs_google_messages`, `gs_mail`, `gs_star_*`, `gs_edit`, `gs_more_vert`, `gs_share`, `gs_delete`, `quantum_gm_ic_auto_fix`, `gs_download`, `gs_upload`, `gs_block`, `gs_settings`, `gs_arrow_back`, `gs_close`, `gs_check`, `gs_keyboard_arrow_down`, `gs_expand_less`, `gs_info`, `gs_photo_camera`, `gs_person_add`, `gs_work`, `gs_location_on`, `gs_event`, `gs_note_stack`, `gs_filter_list`.

## 2. Pure-Java API 19 Rebuild (`TassVEContacts.apk`)

Built in zero-dependency API 19 Java under [patches/m4_6b/contacts_src/](../patches/m4_6b/contacts_src/) with Google Sans Flex, live `com.tassve.ACTION_THEME_CHANGED` accents, Shared X-Axis transitions, animated bottom-nav pill indicator, and `animator_duration_scale`-aware press feedback:

- **`ContactsActivity.java`**:
  - Top capsule **Search pill** (`"Search contacts"`, instant search across name/phone/company/email, Clear `X`, Settings gear shortcut).
  - Shorter 3-tab **M3 Expressive Bottom Navigation Bar** (`Contacts | Highlights | Organize`) with centered labels and animated sliding pill indicator.
  - **Contacts tab**: batch `Data.CONTENT_URI` loader (zero N+1 queries), grouped rounded tonal containers (`14px` outer / `3px` inner corners), alphabetical section headers, right-edge fast-scroll rail with floating accent letter bubble, and floating `+` FAB.
  - **Highlights tab**: **Favorites** tonal card (`Add` multi-select star dialog) + **Recents** (`CallLog.Calls` matched to contacts) + **Recently added** (`_ID DESC`).
  - **Organize tab**: **Merge & fix** (duplicate name/phone detector & merge preserving `STARRED`), **Import from file (.vcf)** (`TassVEFiles` `ACTION_OPEN_DOCUMENT`), **Export to file (.vcf)** (`TassVEFiles` `ACTION_CREATE_DOCUMENT`), **Blocked numbers** manager, and **Settings**.
  - **Contact Detail**: top bar (`Back | Star | Edit | Overflow`), centered `66px` avatar/monogram, horizontal **pill-shaped action buttons** (`Call`, `Text`, `Email`), rounded tonal `Contact info` card (phones w/ inline SMS icon, emails, org, address, event, notes), and `Contact actions` (`Share contact (vCard)`, `Block/Unblock number`, `Delete contact`).
- **`ContactsSettingsActivity.java`**: Native M3 grouped-card Settings (zero Holo) with **My info**, **Sort by** (`First name` / `Last name`), **Name format** (`First name first` / `Last name first`), **Phonetic name** (`Hide if empty` / `Always show`), **Default storage** (`Phone` / `SIM` with live `TelephonyManager` check), **Import (.vcf)**, **Export (.vcf)**, **Blocked numbers**, and **About Contacts**.
- **`ContactEditorActivity.java`**: Preserved all existing fields, `ContactsContract` read/write, and `TassVEFiles` photo picker intact; added **Phonetic first/last** fields obeying `ContactsPrefs.phoneticMode()` and a tappable `"Saving to: Phone / SIM"` chip.
- **`ContactsPrefs.java`**, **`VCardCodec.java`** (pure-Java vCard 3.0 reader/writer/single-card serializer), **`M3Switch.java`** (pure-`Canvas` animated M3 switch).
- **`PhoneActivity.java`** (`TassVEPhone`): tapping a contact row in the Contacts tab opens `com.tassve.contacts/.ContactsActivity` Contact Detail; tapping the green phone icon calls directly.
- **Built APKs**:
  - `TassVEContacts.apk`: **`101,861 B / 99.5 KB`** (DEX `136,460 B`, SHA-256 `BB091A811EE4`, under `122,880 B` cap)
  - `TassVEPhone.apk`: **`71,995 B / 70.3 KB`** (DEX `84,164 B`, SHA-256 `5A2D9FEF0B3E`)

## 3. Verification & Benchmark (`m4_7f_pixel_contacts_1to1_20261230_180147`)

- **Cold boot**: **`55.6 s`**
- **Idle ActiveUsed**: **`71.5 MB`** (`198.5 MB` headroom vs 270 MB cap); **Idle Total PSS**: **`96.36 MB`** (`173.64 MB` headroom)
- **Stress ActiveUsed**: **`80.84 MB`**; **Stress Total PSS**: **`103.53 MB`**; **`LMK_KILLS=0`**
- **`TassVEContacts` PSS**: `3,459–3,939 KB` (`3.4–3.8 MB`) cold launch; `6,190–7,185 KB` (`6.0–7.0 MB`) after multi-tab + Settings + File Picker usage.
- **Launch latency**: `Settings: 6,750 ms`, `Phone: 3,728 ms`, `Calculator: 1,439 ms`, `Launcher: 0 ms`
- **Crashes**: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`8` pre-existing emulator hw log loops)
- **TLS**: `TLS 1.2` default (`[TLSv1, TLSv1.1, TLSv1.2]`), `174` CA roots
- **Live functional proofs**:
  - Export `.vcf` via `TassVEFiles` `ACTION_CREATE_DOCUMENT` wrote `/sdcard/Download/contacts.vcf` (`325 B`, valid `BEGIN:VCARD` / `VERSION:3.0` / `N:Lin;Maya;;;` / `FN:Maya Lin` / `ORG:Pixel Lab` / `TITLE:Lead` / `TEL;TYPE=CELL:5550199`).
  - Implicit `ACTION_INSERT` (`vnd.android.cursor.dir/contact`, no `-n`) resolved directly to `com.tassve.contacts/.ContactEditorActivity`.
  - Live `com.tassve.ACTION_THEME_CHANGED` broadcast switched FAB, section headers, and bottom-nav indicator pill to Mint `#7DD9B2` immediately.
- **Proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7f_contacts_tab.png` (Contacts tab: Search pill, Settings shortcut, grouped tonal cards, centered 3-tab M3 bottom bar, FAB)
  - `m4_7f_highlights_tab.png` (Highlights tab: Favorites + Recently added)
  - `m4_7f_organize_tab.png` (Organize tab: Merge & fix, Import/Export `.vcf`, Blocked numbers)
  - `m4_7f_contact_detail.png` (Contact Detail: centered avatar, pill-shaped `Call | Text | Email` buttons, star/edit/overflow, tonal info card)
  - `m4_7f_settings_sort_dialog.png` (M3 rounded `Sort by` dialog over `Contacts settings`)
  - `m4_7f_vcf_export_picker.png` (Export `.vcf` handoff to `TassVEFiles` `ACTION_CREATE_DOCUMENT`)
  - `m4_7f_theme_accent.png` (Live `ACTION_THEME_CHANGED` switch to Mint `#7DD9B2`)
  - `m4_7f_vcf_import_picker.png` (Bonus: `ContactEditorActivity` M3 `"Save contact to"` Phone/SIM dialog + floating outlined field caption)
- **Safety**: `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Deploy / Rollback / Backup**: [apply_m4_7f.ps1](../patches/m4_7f/apply_m4_7f.ps1), [rollback_m4_7f.ps1](../patches/m4_7f/rollback_m4_7f.ps1), pre-M4.7F backup (13 files + `manifest.json`) in `..\artifacts\backups_m4_7f\`.
