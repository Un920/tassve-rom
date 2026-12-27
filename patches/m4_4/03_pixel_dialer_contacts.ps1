[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$work = Join-Path $script:M33ArtifactsDir 'work\m4_4'
$fwApk = Join-Path $script:M33ArtifactsDir 'backups_m4_1\system\framework\framework-res.apk'
$fwDir = Join-Path $work 'fw'
$genPy = Join-Path $PSScriptRoot 'gen_m4_4_assets.py'
$repackPy = Join-Path $PSScriptRoot 'repack_preserve.py'

New-Item -ItemType Directory -Force -Path $fwDir | Out-Null
if (-not (Test-Path (Join-Path $fwDir '1.apk'))) {
    & java -jar $script:M34bApktoolJar if $fwApk -p $fwDir 2>&1 | Out-Null
}

function Set-XmlColors {
    param([string]$Path, [System.Collections.Specialized.OrderedDictionary]$Map)
    $t = Get-Content -Path $Path -Raw
    foreach ($k in $Map.Keys) {
        $v = $Map[$k]
        $t = $t -replace "<color name=`"$k`">[^<]+</color>", "<color name=`"$k`">$v</color>"
    }
    Write-UnixFile -Path $Path -Content $t
}

# ─── 1. DIALER.APK ────────────────────────────────────────────────────────────
$dialerBak = Join-Path $script:M33ArtifactsDir 'backups_m4_4\system\priv-app\Dialer.apk'
$dialerDec = Join-Path $work 'dec_dialer'
$dialerAssets = Join-Path $work 'assets\dialer'
$dialerRes = Join-Path $work 'dialer_res.apk'
$dialerOut = Join-Path $work 'Dialer_m4_4.apk'

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$gOut = (& python $genPy dialer $dialerBak $dialerAssets 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $gOut -notmatch 'GEN_DIALER_OK') { throw "Dialer assets failed: $gOut" }
Write-Host "[M4.4 Dialer] $gOut"

if (Test-Path $dialerDec) { Remove-Item -Path $dialerDec -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& java -jar $script:M34bApktoolJar d -f -s -p $fwDir -o $dialerDec $dialerBak 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0) { throw "apktool d Dialer failed: $dOut" }

Set-XmlColors -Path (Join-Path $dialerDec 'res\values\colors.xml') -Map ([ordered]@{
    'incall_secondary_info_background'           = '#804f378b'
    'people_app_theme_color'                     = '#ffd0bcff'
    'dialpad_digits_text_color'                  = '#fff4eff4'
    'background_dialpad'                         = '#ff121116'
    'background_dialpad_pressed'                 = '#ff2b2933'
    'button_background'                          = '#ff121116'
    'actionbar_background_color'                 = '#ff1d1b24'
    'actionbar_underline'                        = '#ff2a2736'
    'actionbar_text_color'                       = '#fff4eff4'
    'dialpad_secondary_text_color'               = '#ffb5b0c0'
    'primary_text_color'                         = '#fff4eff4'
    'secondary_text_color'                       = '#ffb5b0c0'
    'main_header_separator_color'                = '#ff3a3746'
    'secondary_header_separator_color'           = '#ff2a2736'
    'image_placeholder'                          = '#ff2b2933'
    'dialtacts_secondary_text_color'             = '#ffb5b0c0'
    'letter_tile_default_color'                  = '#ff3b3452'
    'dialtacts_primary_text_color'               = '#fff4eff4'
    'dialpad_primary_text_color'                 = '#ffd0bcff'
    'dialpad_separator_line_color'               = '#ff2a2736'
    'call_log_voicemail_highlight_color'         = '#ffd0bcff'
    'voicemail_playback_seek_bar_yet_to_play'    = '#ff2b2933'
    'voicemail_playback_seek_bar_already_played' = '#ffd0bcff'
    'item_selected'                              = '#44d0bcff'
    'background_dialer_light'                    = '#ff121116'
    'background_dialer_list_items'               = '#ff121116'
    'favorite_contacts_separator_color'          = '#ff2a2736'
    'searchbox_background_color'                 = '#ff1d1b24'
    'searchbox_text_color'                       = '#fff4eff4'
    'searchbox_hint_text_color'                  = '#ff847f90'
    'nofavorite_text_color'                      = '#ffb5b0c0'
    'remove_text_color'                          = '#fff4eff4'
    'speed_dial_text_color'                      = '#ffb5b0c0'
    'all_contacts_button_color'                  = '#ff2b2933'
    'all_contacts_button_pressed_color'          = '#ff3a364a'
    'favorites_menu_background_color'            = '#ff1d1b24'
    'tab_background_gradient_start_color'        = '#ff1d1b24'
    'tab_background_gradient_end_color'          = '#ff1d1b24'
    'tab_background_gradient_start_pressed_color'= '#ff2b2933'
    'tab_background_gradient_end_pressed_color'  = '#ff2b2933'
    'tab_underline_selected_color'               = '#ffd0bcff'
    'tab_underline_color'                        = '#ff2a2736'
    'tab_selected_color'                         = '#ffd0bcff'
    'tab_text_color'                             = '#fff4eff4'
    'contacts_grid_bottom_border_color'          = '#ff2a2736'
})

$dsPath = Join-Path $dialerDec 'res\values\styles.xml'
$ds = Get-Content -Path $dsPath -Raw
$ds = $ds -replace 'parent="@android:style/Theme\.Holo\.Light"', 'parent="@android:style/Theme.Holo"'
$ds = $ds -replace 'parent="@android:style/Widget\.Holo\.Light\.ListView"', 'parent="@android:style/Widget.Holo.ListView"'
$ds = $ds -replace 'parent="@android:style/Widget\.Holo\.Light\.ActionBar\.TabText"', 'parent="@android:style/Widget.Holo.ActionBar.TabText"'
$ds = $ds -replace '#ff33b5e5', '#ffd0bcff'
$ds = $ds -replace '<item name="android:textColor">#ff000000</item>', '<item name="android:textColor">#fff4eff4</item>'
$ds = $ds -replace '<item name="call_log_primary_text_color">#ff000000</item>', '<item name="call_log_primary_text_color">#fff4eff4</item>'
$ds = $ds -replace '<item name="call_log_primary_background_color">#ff000000</item>', '<item name="call_log_primary_background_color">#ff121116</item>'
$ds = $ds -replace '<item name="call_log_secondary_background_color">#ff333333</item>', '<item name="call_log_secondary_background_color">#ff1d1b24</item>'
$ds = $ds -replace '<item name="call_log_voicemail_status_background_color">#ff262626</item>', '<item name="call_log_voicemail_status_background_color">#ff1d1b24</item>'
$ds = $ds -replace '<item name="call_log_primary_text_color">#ff333333</item>', '<item name="call_log_primary_text_color">#fff4eff4</item>'
$ds = $ds -replace '<item name="call_log_primary_background_color">#ffffffff</item>', '<item name="call_log_primary_background_color">#ff121116</item>'
$ds = $ds -replace '<item name="call_log_secondary_text_color">#ff333333</item>', '<item name="call_log_secondary_text_color">#ffb5b0c0</item>'
$ds = $ds -replace '<item name="call_log_secondary_background_color">#ffffffff</item>', '<item name="call_log_secondary_background_color">#ff1d1b24</item>'
$ds = $ds -replace '<item name="call_log_header_color">#ffffffff</item>', '<item name="call_log_header_color">#ffd0bcff</item>'
$ds = $ds -replace '<item name="android:backgroundStacked">#ffffffff</item>', '<item name="android:backgroundStacked">@color/actionbar_background_color</item>'
$ds = $ds -replace '<item name="android:fontFamily">sans-serif-light</item>', '<item name="android:fontFamily">sans-serif</item>'
$ds = $ds -replace '(<style name="DialpadKeyNumberStyle">\r?\n\s*<item name="android:textSize">@dimen/dialpad_key_numbers_size</item>\r?\n\s*<item name="android:textColor">)@color/actionbar_background_color(</item>)', '$1@color/dialpad_primary_text_color$2'
$ds = $ds -replace '(<style name="InCallDialpadKeyNumberStyle">\r?\n\s*<item name="android:textSize">@dimen/dialpad_key_numbers_size</item>\r?\n\s*<item name="android:textColor">)@color/actionbar_background_color(</item>)', '$1@color/dialpad_primary_text_color$2'
Write-UnixFile -Path $dsPath -Content $ds

# Replace dated blue gradient dial background with flat Mini Pixel #121116
$bgDialXml = @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <solid android:color="#ff121116" />
</shape>
'@
Write-UnixFile -Path (Join-Path $dialerDec 'res\drawable\background_dial_holo_dark.xml') -Content $bgDialXml

# Sleek rounded press feedback on Call button (green circle lives inside ic_dial_action_call.png!)
$btnCallXml = @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_pressed="true">
        <shape android:shape="rectangle">
            <solid android:color="#3334a853" />
            <corners android:radius="18.0dip" />
        </shape>
    </item>
    <item android:drawable="@android:color/transparent" />
</selector>
'@
Write-UnixFile -Path (Join-Path $dialerDec 'res\drawable\btn_call.xml') -Content $btnCallXml

if (Test-Path $dialerRes) { Remove-Item -Path $dialerRes -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $script:M34bApktoolJar b -p $fwDir -o $dialerRes $dialerDec 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $dialerRes)) { throw "apktool b Dialer failed: $bOut" }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$rOut = (& python $repackPy $dialerBak $dialerRes $dialerAssets $dialerOut --replace-xml=res/drawable/background_dial_holo_dark.xml,res/drawable/btn_call.xml 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $rOut -notmatch 'REPACK_OK') { throw "Dialer repack failed: $rOut" }
Write-Host "[M4.4 Dialer] $rOut"

# ─── 2. CONTACTS.APK ──────────────────────────────────────────────────────────
$contactsBak = Join-Path $script:M33ArtifactsDir 'backups_m4_4\system\priv-app\Contacts.apk'
$contactsDec = Join-Path $work 'dec_contacts'
$contactsAssets = Join-Path $work 'assets\contacts'
$contactsRes = Join-Path $work 'contacts_res.apk'
$contactsOut = Join-Path $work 'Contacts_m4_4.apk'

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$gOut = (& python $genPy contacts $contactsBak $contactsAssets 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $gOut -notmatch 'GEN_CONTACTS_OK') { throw "Contacts assets failed: $gOut" }
Write-Host "[M4.4 Contacts] $gOut"

if (Test-Path $contactsDec) { Remove-Item -Path $contactsDec -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& java -jar $script:M34bApktoolJar d -f -s -p $fwDir -o $contactsDec $contactsBak 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0) { throw "apktool d Contacts failed: $dOut" }

Set-XmlColors -Path (Join-Path $contactsDec 'res\values\colors.xml') -Map ([ordered]@{
    'primary_text_color'               = '#fff4eff4'
    'secondary_text_color'             = '#ffb5b0c0'
    'main_header_separator_color'      = '#ff3a3746'
    'secondary_header_separator_color' = '#ff2a2736'
    'people_app_theme_color'           = '#ffd0bcff'
    'image_placeholder'                = '#ff2b2933'
    'dialtacts_secondary_text_color'   = '#ffb5b0c0'
    'letter_tile_default_color'        = '#ff3b3452'
    'quickcontact_list_divider'        = '#ff2a2736'
    'quickcontact_list_background'     = '#ff1d1b24'
    'quickcontact_tab_indicator'       = '#ffd0bcff'
    'quickcontact_track_background'    = '#ff121116'
    'quickcontact_activity_background' = '#ff121116'
    'background_primary'               = '#ff121116'
    'background_social_updates'        = '#ff1d1b24'
    'section_header_text_color'        = '#ffd0bcff'
    'detail_update_tab_text_color'     = '#ffb5b0c0'
    'action_bar_background'            = '#ff1d1b24'
    'action_bar_background_highlight'  = '#ff2b2933'
    'stream_item_stripe_color'         = '#ff3a3746'
})

$csPath = Join-Path $contactsDec 'res\values\styles.xml'
$cs = Get-Content -Path $csPath -Raw
$cs = $cs -replace 'parent="@android:style/Theme\.Holo\.Light', 'parent="@android:style/Theme.Holo'
$cs = $cs -replace 'parent="@android:style/Widget\.Holo\.Light\.ListView"', 'parent="@android:style/Widget.Holo.ListView"'
$cs = $cs -replace 'parent="@android:style/Widget\.Holo\.Light\.ActionBar"', 'parent="@android:style/Widget.Holo.ActionBar"'
$cs = $cs -replace 'parent="@android:style/Widget\.Holo\.Light\.Spinner"', 'parent="@android:style/Widget.Holo.Spinner"'
$cs = $cs -replace 'Widget\.Holo\.Light\.PopupMenu', 'Widget.Holo.PopupMenu'
$cs = $cs -replace '<item name="android:textColor">#ff000000</item>', '<item name="android:textColor">#fff4eff4</item>'
$cs = $cs -replace '<item name="android:textColor">@android:color/black</item>', '<item name="android:textColor">#fff4eff4</item>'
$cs = $cs -replace '<item name="android:textColorHint">#ffcccccc</item>', '<item name="android:textColorHint">#ff847f90</item>'
$cs = $cs -replace '<item name="android:background">#ff7e7e87</item>', '<item name="android:background">@color/secondary_header_separator_color</item>'
Write-UnixFile -Path $csPath -Content $cs

# Replace white Contacts empty-state panel & background_holo_light gradient with flat Mini Pixel #121116
$unavailPath = Join-Path $contactsDec 'res\layout\contacts_unavailable_fragment.xml'
$unavailTxt = [System.IO.File]::ReadAllText($unavailPath, (New-Object System.Text.UTF8Encoding $false))
$unavailTxt = $unavailTxt -replace 'android:background="@drawable/panel_message"', 'android:background="@color/background_primary"'
Write-UnixFile -Path $unavailPath -Content $unavailTxt

$bgLightXml = @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <solid android:color="#ff121116" />
</shape>
'@
Write-UnixFile -Path (Join-Path $contactsDec 'res\drawable\background_holo_light.xml') -Content $bgLightXml

if (Test-Path $contactsRes) { Remove-Item -Path $contactsRes -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $script:M34bApktoolJar b -p $fwDir -o $contactsRes $contactsDec 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $contactsRes)) { throw "apktool b Contacts failed: $bOut" }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$rOut = (& python $repackPy $contactsBak $contactsRes $contactsAssets $contactsOut --replace-xml=res/layout/contacts_unavailable_fragment.xml,res/drawable/background_holo_light.xml 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $rOut -notmatch 'REPACK_OK') { throw "Contacts repack failed: $rOut" }
Write-Host "[M4.4 Contacts] $rOut"

# ─── 3. DEPLOY BOTH ATOMICALLY ────────────────────────────────────────────────
Enable-SystemRw -Serial $Serial
foreach ($item in @(
    @{ local = $dialerOut;   dst = '/system/priv-app/Dialer.apk';   cache = '*Dialer.apk@classes.dex' },
    @{ local = $contactsOut; dst = '/system/priv-app/Contacts.apk'; cache = '*Contacts.apk@classes.dex' }
)) {
    $tmp = "$($item.dst).m4_4_new"
    Push-GuestFile -Serial $Serial -LocalPath $item.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    $locSz = (Get-Item $item.local).Length
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($item.dst) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($item.dst)' && chmod 0644 '$($item.dst)' && chown root:root '$($item.dst)' && rm -f /data/dalvik-cache/$($item.cache)"
    Write-Host "[M4.4] Deployed $($item.dst) ($locSz B)"
}
Sync-AndRemountRo -Serial $Serial
