[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupApk = Join-Path $script:M33ArtifactsDir 'backups_m4_2\system\priv-app\Keyguard.apk'
if (-not (Test-Path $backupApk)) {
    throw "Pre-M4.2 Keyguard.apk backup missing at $backupApk"
}
$fwApk = Join-Path $script:M33ArtifactsDir 'backups_m4_1\system\framework\framework-res.apk'
$work = Join-Path $script:M33ArtifactsDir 'work\m4_2'
$fwDir = Join-Path $work 'fw'
$decDir = Join-Path $work 'dec_kg'
$assetsKg = Join-Path $work 'assets_kg'

New-Item -ItemType Directory -Force -Path $fwDir | Out-Null
if (-not (Test-Path (Join-Path $fwDir '1.apk'))) {
    & java -jar $script:M34bApktoolJar if $fwApk -p $fwDir 2>&1 | Out-Null
}
if (-not (Test-Path $assetsKg)) {
    $genPy = Join-Path $PSScriptRoot 'gen_pixel_systemui_assets.py'
    $null = & python $genPy (Join-Path $work 'assets_sysui') $assetsKg 2>&1
}

if (Test-Path $decDir) { Remove-Item -Path $decDir -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& java -jar $script:M34bApktoolJar d -f -s -p $fwDir -o $decDir $backupApk 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($rc -ne 0) { throw "apktool d Keyguard.apk failed: $dOut" }

# 1. Disable legacy camera widget clutter + use clean casing
$boolPath = Join-Path $decDir 'res\values\bools.xml'
$boolTxt = Get-Content -Path $boolPath -Raw
$boolTxt = $boolTxt -replace '<bool name="kg_enable_camera_default_widget">true</bool>', '<bool name="kg_enable_camera_default_widget">false</bool>'
$boolTxt = $boolTxt -replace '<bool name="kg_use_all_caps">true</bool>', '<bool name="kg_use_all_caps">false</bool>'
Write-UnixFile -Path $boolPath -Content $boolTxt

# 2. Pixel Lavender accents & soft gray date text
$colPath = Join-Path $decDir 'res\values\colors.xml'
$colTxt = Get-Content -Path $colPath -Raw
$colTxt = $colTxt -replace '<color name="keyguard_avatar_frame_pressed_color">#ff35b5e5</color>', '<color name="keyguard_avatar_frame_pressed_color">#ffd0bcff</color>'
$colTxt = $colTxt -replace '<color name="clock_white">#ffffffff</color>', '<color name="clock_white">#fff4eff4</color>'
$colTxt = $colTxt -replace '<color name="clock_gray">#80ffffff</color>', '<color name="clock_gray">#ffb5b0c0</color>'
Write-UnixFile -Path $colPath -Content $colTxt

# 3. Crisp 240x320 Pixel lockscreen clock & handle geometry
$dimPath = Join-Path $decDir 'res\values\dimens.xml'
$dimTxt = Get-Content -Path $dimPath -Raw
$dimTxt = $dimTxt -replace '<dimen name="kg_status_clock_font_size">75.0dip</dimen>', '<dimen name="kg_status_clock_font_size">64.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="widget_big_font_size">80.0dip</dimen>', '<dimen name="widget_big_font_size">64.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="kg_clock_top_margin">-16.0dip</dimen>', '<dimen name="kg_clock_top_margin">10.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="glowpadcontainer_bottom_margin">-80.0dip</dimen>', '<dimen name="glowpadcontainer_bottom_margin">-44.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="bottom_text_spacing_digital">-8.0dip</dimen>', '<dimen name="bottom_text_spacing_digital">0.0dip</dimen>'
Write-UnixFile -Path $dimPath -Content $dimTxt

# 4. Crisp Plus Jakarta Sans clock & date styles (zero condensed/thin fuzz on 120 dpi)
$styPath = Join-Path $decDir 'res\values\styles.xml'
$styTxt = Get-Content -Path $styPath -Raw
$styTxt = $styTxt -replace '(?s)(<style name="widget_label">.*?<item name="android:textAllCaps">)true(</item>.*?<item name="android:fontFamily">)sans-serif-condensed(</item>)', '${1}false${2}sans-serif${3}'
$styTxt = $styTxt -replace '(?s)(<style name="big_thin">.*?<item name="android:fontFamily">)sans-serif-thin(</item>)', '${1}sans-serif${2}'
$styTxt = $styTxt -replace '<style name="widget_big_thin" parent="@style/big_thin">', "<style name=`"widget_big_thin`" parent=`"@style/big_thin`">`n        <item name=`"android:textStyle`">bold</item>"
$styTxt = $styTxt -replace '(?s)(<style name="Widget\.Button\.NumPadKey".*?<item name="android:textColor">)#ffffffff(</item>)', '${1}#fff4eff4${2}'
Write-UnixFile -Path $styPath -Content $styTxt

# 5. Clean Pixel Lockscreen selector view: centered bold TextClock + date + minimalist handle (zero white bouncer border!)
$selViewPath = Join-Path $decDir 'res\layout\keyguard_selector_view.xml'
$selViewXml = @'
<?xml version="1.0" encoding="utf-8"?>
<com.android.keyguard.KeyguardSelectorView android:orientation="vertical" android:id="@id/keyguard_selector_view" android:clipChildren="false" android:clipToPadding="false" android:layout_width="fill_parent" android:layout_height="fill_parent" android:contentDescription="@string/keyguard_accessibility_slide_unlock" androidprv:layout_maxHeight="@dimen/keyguard_security_height" androidprv:layout_maxWidth="420.0dip"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:androidprv="http://schemas.android.com/apk/res/com.android.keyguard">
    <FrameLayout android:gravity="center" android:layout_gravity="center" android:clipChildren="false" android:clipToPadding="false" android:layout_width="fill_parent" android:layout_height="fill_parent">
        <LinearLayout android:gravity="center_horizontal" android:orientation="vertical" android:layout_gravity="center|top" android:paddingTop="18.0dip" android:layout_width="fill_parent" android:layout_height="wrap_content">
            <TextClock android:textSize="54.0dip" android:textStyle="bold" android:textColor="#fff4eff4" android:gravity="center" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:includeFontPadding="false" android:format12Hour="h:mm" android:format24Hour="HH:mm" />
            <TextClock android:textSize="13.0dip" android:textColor="#ffb5b0c0" android:gravity="center" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2.0dip" android:singleLine="true" android:format12Hour="EEE, MMM d" android:format24Hour="EEE, MMM d" />
            <include android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginTop="6.0dip" layout="@layout/keyguard_message_area" />
        </LinearLayout>
        <View android:id="@id/keyguard_selector_view_frame" android:background="@null" android:layout_width="fill_parent" android:layout_height="fill_parent" android:layout_marginLeft="16.0dip" android:layout_marginRight="16.0dip" />
        <include layout="@layout/keyguard_glow_pad_container" />
        <include android:layout_gravity="center|bottom" android:id="@id/keyguard_selector_fade_container" android:layout_width="fill_parent" android:layout_height="40.0dip" layout="@layout/keyguard_eca" />
    </FrameLayout>
</com.android.keyguard.KeyguardSelectorView>
'@
Write-UnixFile -Path $selViewPath -Content $selViewXml

# 6. Accent divider in PIN view
$pinPath = Join-Path $decDir 'res\layout\keyguard_pin_view.xml'
$pinTxt = (Get-Content -Path $pinPath -Raw) -replace 'android:background="#55ffffff"', 'android:background="#44d0bcff"'
Write-UnixFile -Path $pinPath -Content $pinTxt

# 7. Rebuild Keyguard resources APK
$resApk = Join-Path $work 'kg_res.apk'
if (Test-Path $resApk) { Remove-Item -Path $resApk -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $script:M34bApktoolJar b -p $fwDir -o $resApk $decDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $resApk)) { throw "apktool b Keyguard failed: $bOut" }

$cleanApk = Join-Path $work 'Keyguard_clean.apk'
Repack-M35ApkClean -BaseApk $backupApk -NewResourcesApk $resApk -OutApk $cleanApk | Out-Host

# 8. Inject minimalist circular lock/unlock handle & dark bouncer .9.png directly
$finalApk = Join-Path $work 'Keyguard_m4_2.apk'
$injectPy = Join-Path $work '_inject_kg.py'
$pyCode = @'
import os, struct, sys, zipfile
base_apk, assets_dir, out_apk = sys.argv[1], sys.argv[2], sys.argv[3]
repl = {}
for root, _, files in os.walk(assets_dir):
    for fn in files:
        full = os.path.join(root, fn)
        rel = os.path.relpath(full, assets_dir).replace(os.sep, '/')
        repl[rel] = open(full, 'rb').read()
        # apktool 2.12.1 emits drawable-mdpi-v4/ for Keyguard.apk
        if rel.startswith('res/drawable-mdpi/'):
            repl[rel.replace('res/drawable-mdpi/', 'res/drawable-mdpi-v4/')] = repl[rel]

def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)

replaced = 0
with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
    for item in zin.infolist():
        name = item.filename
        data = repl[name] if name in repl else zin.read(name)
        if name in repl: replaced += 1
        zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
        zi.compress_type = zipfile.ZIP_STORED if (name == 'resources.arsc' or item.compress_type == zipfile.ZIP_STORED) else item.compress_type
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zi.extra = b''
        if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.png')):
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        zout.writestr(zi, data)

with zipfile.ZipFile(out_apk, 'r') as zchk:
    info = zchk.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(info.header_offset + 26)
        fl, el = struct.unpack('<HH', fp.read(4))
        off = info.header_offset + 30 + fl + el
    assert info.compress_type == zipfile.ZIP_STORED and off % 4 == 0
    print(f'KG_INJECT_OK replaced={replaced} size_b={os.path.getsize(out_apk)} arsc_mod4={off%4}')
'@
Write-UnixFile -Path $injectPy -Content $pyCode
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$iOut = (& python $injectPy $cleanApk $assetsKg $finalApk 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($rc -ne 0 -or $iOut -notmatch 'KG_INJECT_OK') { throw "Keyguard PNG injection failed: $iOut" }
Write-Host "[M4.2 Keyguard] $iOut"

# 9. Deploy atomically
Enable-SystemRw -Serial $Serial
$tmpRemote = '/system/priv-app/Keyguard.apk.m4_2_new'
$targetRemote = '/system/priv-app/Keyguard.apk'
Push-GuestFile -Serial $Serial -LocalPath $finalApk -RemotePath $tmpRemote -Mode '0644' -Owner 'root:root'
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmpRemote'").Trim()
$remoteSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
$localSz = (Get-Item -Path $finalApk).Length
if ("$remoteSz" -ne "$localSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmpRemote'"
    throw "Keyguard size mismatch: guest=$remoteSz host=$localSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmpRemote' '$targetRemote' && chmod 0644 '$targetRemote' && chown root:root '$targetRemote'"
Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.2 Keyguard] Deployed Keyguard.apk ($localSz B). Cold reboot required."
