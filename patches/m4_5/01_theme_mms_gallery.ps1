[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$work = Join-Path $script:M33ArtifactsDir 'work\m4_5'
$fwApk = Join-Path $script:M33ArtifactsDir 'backups_m4_1\system\framework\framework-res.apk'
$fwDir = Join-Path $work 'fw'
$genPy = Join-Path $PSScriptRoot 'gen_m4_5_assets.py'
$repackPy = Join-Path (Split-Path -Parent $PSScriptRoot) 'm4_4\repack_preserve.py'
$utf8 = New-Object System.Text.UTF8Encoding $false

New-Item -ItemType Directory -Force -Path $fwDir | Out-Null
if (-not (Test-Path (Join-Path $fwDir '1.apk'))) {
    & java -jar $script:M34bApktoolJar if $fwApk -p $fwDir 2>&1 | Out-Null
}

function Set-XmlColors {
    param([string]$Path, [System.Collections.Specialized.OrderedDictionary]$Map)
    $t = [System.IO.File]::ReadAllText($Path, $utf8)
    foreach ($k in $Map.Keys) {
        $v = $Map[$k]
        $t = $t -replace "<color name=`"$k`">[^<]+</color>", "<color name=`"$k`">$v</color>"
    }
    Write-UnixFile -Path $Path -Content $t
}

# --- 1. MMS.APK (Mini Pixel Dark theme; SMS/MMS telephony 100% untouched) ---
$mmsBak = Join-Path $script:M33ArtifactsDir 'backups_m4_5\system\priv-app\Mms.apk'
$mmsDec = Join-Path $work 'dec_mms'
$mmsAssets = Join-Path $work 'assets\mms'
$mmsRes = Join-Path $work 'mms_res.apk'
$mmsOut = Join-Path $work 'Mms_m4_5.apk'

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$gOut = (& python $genPy mms $mmsAssets $mmsBak 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $gOut -notmatch 'GEN_MMS_OK') { throw "Mms assets failed: $gOut" }
Write-Host "[M4.5 Mms] $gOut"

if (Test-Path $mmsDec) { Remove-Item -Path $mmsDec -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& java -jar $script:M34bApktoolJar d -f -s -p $fwDir -o $mmsDec $mmsBak 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0) { throw "apktool d Mms failed: $dOut" }

Set-XmlColors -Path (Join-Path $mmsDec 'res\values\colors.xml') -Map ([ordered]@{
    'text_hairline'              = '#ff3a3746'
    'message_count_color'        = '#ffb5b0c0'
    'timestamp_color'            = '#ffb5b0c0'
    'unread_bgcolor'             = '#ff1d1b24'
    'read_bgcolor'               = '#ff121116'
    'widget_sender_text_color_read'   = '#ffb5b0c0'
    'widget_sender_text_color_unread' = '#fff4eff4'
    'widget_subject_text_color_read'  = '#ff847f90'
    'widget_subject_text_color_unread'= '#ffb5b0c0'
    'translucent_white'          = '#cc1d1b24'
    'banner_item_activated'      = '#674f378b'
    'banner_item_selected'       = '#ccd0bcff'
    'banner_item_pressed'        = '#67d0bcff'
})

$msPath = Join-Path $mmsDec 'res\values\styles.xml'
$ms = [System.IO.File]::ReadAllText($msPath, $utf8)
$ms = $ms -replace 'parent="@android:style/Theme\.Holo\.Light\.DarkActionBar"', 'parent="@android:style/Theme.Holo"'
$ms = $ms -replace '#ff5c5cff', '#ffd0bcff'
$ms = $ms -replace '#ffff9200', '#66d0bcff'
$ms = $ms -replace '<item name="android:textColor">#ff333333</item>', '<item name="android:textColor">#fff4eff4</item>'
$ms = $ms -replace 'parent="@android:attr/autoCompleteTextViewStyle"', 'parent="@android:style/Widget.AutoCompleteTextView"'
Write-UnixFile -Path $msPath -Content $ms

$ms600Path = Join-Path $mmsDec 'res\values-sw600dp-v13\styles.xml'
if (Test-Path $ms600Path) {
    $ms600 = [System.IO.File]::ReadAllText($ms600Path, $utf8)
    $ms600 = $ms600 -replace 'parent="@android:attr/autoCompleteTextViewStyle"', 'parent="@android:style/Widget.AutoCompleteTextView"'
    Write-UnixFile -Path $ms600Path -Content $ms600
}

foreach ($fn in @('list_item_font_primary.xml', 'list_item_font_secondary.xml', 'listitem_background.xml')) {
    $fp = Join-Path $mmsDec "res\drawable\$fn"
    $ft = [System.IO.File]::ReadAllText($fp, $utf8)
    $ft = $ft -replace '#ff333333', '#fff4eff4'
    $ft = $ft -replace '#ff777777', '#ffb5b0c0'
    $ft = $ft -replace 'android:drawable="@android:color/white"', 'android:drawable="@color/read_bgcolor"'
    Write-UnixFile -Path $fp -Content $ft
}

# Conversation list screen: dark #121116 bg
$clPath = Join-Path $mmsDec 'res\layout\conversation_list_screen.xml'
$cl = [System.IO.File]::ReadAllText($clPath, $utf8)
$cl = $cl -replace 'android:background="@android:color/white"', 'android:background="#ff121116"'
$cl = $cl -replace 'android:cacheColorHint="@android:color/white"', 'android:cacheColorHint="#ff121116"'
$cl = $cl -replace ' style="\?android:attr/listViewWhiteStyle"', ''
$cl = $cl -replace 'android:id="@id/empty"', 'android:id="@id/empty" android:textColor="#ffb5b0c0"'
Write-UnixFile -Path $clPath -Content $cl

# Rounded compose pill drawable XML
$pillXml = @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="#ff1d1b24" />
    <stroke android:width="1.0dip" android:color="#ff3a3746" />
    <corners android:radius="16.0dip" />
    <padding android:left="10.0dip" android:top="4.0dip" android:right="10.0dip" android:bottom="4.0dip" />
</shape>
'@
Write-UnixFile -Path (Join-Path $mmsDec 'res\drawable\mp_compose_pill.xml') -Content $pillXml

# Compose message activity: dark history, rounded dark compose pill, crisp ink
$cmPath = Join-Path $mmsDec 'res\layout\compose_message_activity.xml'
$cm = [System.IO.File]::ReadAllText($cmPath, $utf8)
$cm = $cm -replace 'android:cacheColorHint="@android:color/white"', 'android:cacheColorHint="#ff121116"'
$cm = $cm -replace ' style="\?android:attr/listViewWhiteStyle"', ' android:background="#ff121116"'
$cm = $cm -replace 'android:textColor="@android:color/black"', 'android:textColor="#fff4eff4" android:textColorHint="#ff847f90"'
$cm = $cm -replace 'android:background="#ffeeeeee"', 'android:background="#ff2a2736"'
$cm = $cm -replace 'android:background="#ffffffff"', 'android:background="#ff121116" android:paddingLeft="6.0dip" android:paddingTop="4.0dip" android:paddingRight="6.0dip" android:paddingBottom="4.0dip"'
$cm = $cm -replace 'android:textColor="#cc333333"', 'android:textColor="#ffb5b0c0"'
$cm = $cm -replace 'android:id="@id/embedded_text_editor"', 'android:id="@id/embedded_text_editor" android:background="@drawable/mp_compose_pill"'
Write-UnixFile -Path $cmPath -Content $cm

# Recipients editor: readable light text on dark background
$rePath = Join-Path $mmsDec 'res\layout\recipients_editor.xml'
$re = [System.IO.File]::ReadAllText($rePath, $utf8)
$re = $re -replace 'android:textColor="#ff000000"', 'android:textColor="#fff4eff4" android:textColorHint="#ff847f90"'
Write-UnixFile -Path $rePath -Content $re

# Incoming & Outgoing message bubbles (hairline_left/right.9.png replaced with compiled npTc bubbles)
$rxPath = Join-Path $mmsDec 'res\layout\message_list_item_recv.xml'
$rx = [System.IO.File]::ReadAllText($rxPath, $utf8)
$rx = $rx -replace 'android:textColor="#ff000000"', 'android:textColor="#fff4eff4"'
$rx = $rx -replace 'android:id="@id/date_view" android:background="@drawable/listitem_background"', 'android:id="@id/date_view" android:background="@android:color/transparent"'
$rx = $rx -replace 'android:textColor="@color/text_hairline"', 'android:textColor="#ff847f90"'
Write-UnixFile -Path $rxPath -Content $rx

$txPath = Join-Path $mmsDec 'res\layout\message_list_item_send.xml'
$tx = [System.IO.File]::ReadAllText($txPath, $utf8)
$tx = $tx -replace 'android:textColor="#ff000000"', 'android:textColor="#fff4eff4"'
$tx = $tx -replace 'android:id="@id/date_view" android:background="@drawable/listitem_background"', 'android:id="@id/date_view" android:background="@android:color/transparent"'
$tx = $tx -replace 'android:textColor="@color/text_hairline"', 'android:textColor="#ffd0bcff"'
Write-UnixFile -Path $txPath -Content $tx

if (Test-Path $mmsRes) { Remove-Item -Path $mmsRes -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $script:M34bApktoolJar b -p $fwDir -o $mmsRes $mmsDec 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $mmsRes)) { throw "apktool b Mms failed: $bOut" }

$mmsReplaceXml = (@(
    'res/drawable/list_item_font_primary.xml',
    'res/drawable/list_item_font_secondary.xml',
    'res/drawable/listitem_background.xml',
    'res/drawable/mp_compose_pill.xml',
    'res/layout/conversation_list_screen.xml',
    'res/layout/compose_message_activity.xml',
    'res/layout/recipients_editor.xml',
    'res/layout/message_list_item_recv.xml',
    'res/layout/message_list_item_send.xml'
) -join ',')

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$rOut = (& python $repackPy $mmsBak $mmsRes $mmsAssets $mmsOut "--replace-xml=$mmsReplaceXml" '--add-new=res/drawable/mp_compose_pill.xml' 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $rOut -notmatch 'REPACK_OK') { throw "Mms repack failed: $rOut" }
Write-Host "[M4.5 Mms] $rOut"

# --- 2. GALLERY.APK (safe dark Mini Pixel surfaces; android.media sharedUserId preserved) ---
$galBak = Join-Path $script:M33ArtifactsDir 'backups_m4_5\system\app\Gallery.apk'
$galDec = Join-Path $work 'dec_gallery'
$galAssets = Join-Path $work 'assets\gallery'
$galRes = Join-Path $work 'gallery_res.apk'
$galOut = Join-Path $work 'Gallery_m4_5.apk'
New-Item -ItemType Directory -Force -Path $galAssets | Out-Null

if (Test-Path $galDec) { Remove-Item -Path $galDec -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& java -jar $script:M34bApktoolJar d -f -s -p $fwDir -o $galDec $galBak 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0) { throw "apktool d Gallery failed: $dOut" }

Set-XmlColors -Path (Join-Path $galDec 'res\values\colors.xml') -Map ([ordered]@{
    'bubble_dark_background' = '#e01d1b24'
})

foreach ($rel in @('res\layout\gallerypicker.xml', 'res\layout\gallerypicker_no_images.xml', 'res\layout\image_gallery.xml', 'res\layout\custom_gallery_title.xml')) {
    $fp = Join-Path $galDec $rel
    $ft = [System.IO.File]::ReadAllText($fp, $utf8)
    $ft = $ft -replace '#ff000000', '#ff121116'
    $ft = $ft -replace '#ffbebebe', '#ffb5b0c0'
    $ft = $ft -replace 'android:background="@android:drawable/bottom_bar"', 'android:background="#ff1d1b24"'
    if ($rel -like '*custom_gallery_title*') {
        $ft = $ft -replace 'android:id="@id/screen"', 'android:id="@id/screen" android:background="#ff1d1b24"'
    }
    Write-UnixFile -Path $fp -Content $ft
}

if (Test-Path $galRes) { Remove-Item -Path $galRes -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $script:M34bApktoolJar b -p $fwDir -o $galRes $galDec 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $galRes)) { throw "apktool b Gallery failed: $bOut" }

$galReplaceXml = 'res/layout/gallerypicker.xml,res/layout/gallerypicker_no_images.xml,res/layout/image_gallery.xml,res/layout/custom_gallery_title.xml'
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$rOut = (& python $repackPy $galBak $galRes $galAssets $galOut "--replace-xml=$galReplaceXml" 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $rOut -notmatch 'REPACK_OK') { throw "Gallery repack failed: $rOut" }
Write-Host "[M4.5 Gallery] $rOut"

if ($BuildOnly) { Write-Host "[M4.5] BuildOnly complete."; return }

# --- 3. DEPLOY ATOMICALLY ---
Enable-SystemRw -Serial $Serial
foreach ($item in @(
    @{ local = $mmsOut; dst = '/system/priv-app/Mms.apk'; cache = '*Mms.apk@classes.dex' },
    @{ local = $galOut; dst = '/system/app/Gallery.apk';  cache = '*Gallery.apk@classes.dex' }
)) {
    $tmp = "$($item.dst).m4_5_new"
    Push-GuestFile -Serial $Serial -LocalPath $item.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    $locSz = (Get-Item $item.local).Length
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($item.dst) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($item.dst)' && chmod 0644 '$($item.dst)' && chown root:root '$($item.dst)' && rm -f /data/dalvik-cache/$($item.cache)"
    Write-Host "[M4.5] Deployed $($item.dst) ($locSz B)"
}
Sync-AndRemountRo -Serial $Serial
