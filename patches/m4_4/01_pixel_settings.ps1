[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupApk = Join-Path $script:M33ArtifactsDir 'backups_m4_4\system\priv-app\Settings.apk'
if (-not (Test-Path $backupApk)) { throw "Backup missing: $backupApk" }
$fwApk = Join-Path $script:M33ArtifactsDir 'backups_m4_1\system\framework\framework-res.apk'

$work = Join-Path $script:M33ArtifactsDir 'work\m4_4'
$fwDir = Join-Path $work 'fw'
$decDir = Join-Path $work 'dec_settings'
$assetsDir = Join-Path $work 'assets\settings'
$resApk = Join-Path $work 'settings_res.apk'
$finalApk = Join-Path $work 'Settings_m4_4.apk'

New-Item -ItemType Directory -Force -Path $fwDir | Out-Null
if (-not (Test-Path (Join-Path $fwDir '1.apk'))) {
    & java -jar $script:M34bApktoolJar if $fwApk -p $fwDir 2>&1 | Out-Null
}

# 1. Generate Material Symbols Rounded badge icons + ic_settings_style.png
$genPy = Join-Path $PSScriptRoot 'gen_m4_4_assets.py'
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$gOut = (& python $genPy settings $backupApk $assetsDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $gOut -notmatch 'GEN_SETTINGS_OK') { throw "Settings assets failed: $gOut" }
Write-Host "[M4.4 Settings] $gOut"

# 2. Fresh decode (-s preserves classes.dex untouched!)
if (Test-Path $decDir) { Remove-Item -Path $decDir -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& java -jar $script:M34bApktoolJar d -f -s -p $fwDir -o $decDir $backupApk 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0) { throw "apktool d Settings failed: $dOut" }

# 3. Copy ic_settings_style.png into dec_settings so apktool assigns a clean resource ID
Copy-Item -Path (Join-Path $assetsDir 'res\drawable-mdpi\ic_settings_style.png') `
          -Destination (Join-Path $decDir 'res\drawable-mdpi\ic_settings_style.png') -Force

# 4. Add id + strings for Wallpaper & style header (strict UTF-8 read so ellipsis stays intact!)
$utf8NoBom = New-Object System.Text.UTF8Encoding $false
$idsPath = Join-Path $decDir 'res\values\ids.xml'
$idsTxt = [System.IO.File]::ReadAllText($idsPath, $utf8NoBom)
if ($idsTxt -notmatch 'name="style_settings"') {
    $idsTxt = $idsTxt -replace '</resources>', "    <item type=`"id`" name=`"style_settings`" />`n</resources>"
    Write-UnixFile -Path $idsPath -Content $idsTxt
}

$strPath = Join-Path $decDir 'res\values\strings.xml'
$strTxt = [System.IO.File]::ReadAllText($strPath, $utf8NoBom)
if ($strTxt -notmatch 'name="style_settings_title"') {
    $strAdd = "    <string name=`"style_settings_title`">Wallpaper &amp; style</string>`n    <string name=`"style_settings_summary`">Colors, icons, clock &amp; motion</string>`n</resources>"
    $strTxt = $strTxt -replace '</resources>', $strAdd
    Write-UnixFile -Path $strPath -Content $strTxt
}

# 5. Prepend top-level Wallpaper & style entry at very top of settings_headers.xml
$hdrPath = Join-Path $decDir 'res\xml\settings_headers.xml'
$hdrTxt = [System.IO.File]::ReadAllText($hdrPath, $utf8NoBom)
if ($hdrTxt -notmatch 'com\.tassve\.style\.StyleActivity') {
    $entry = @"
    <header android:icon="@drawable/ic_settings_style" android:id="@id/style_settings" android:title="@string/style_settings_title" android:summary="@string/style_settings_summary">
        <intent android:action="android.intent.action.MAIN" android:targetPackage="com.tassve.style" android:targetClass="com.tassve.style.StyleActivity" />
    </header>
"@
    $hdrTxt = $hdrTxt -replace '(<preference-headers[^>]*>\r?\n)', "`$1$entry`n"
    Write-UnixFile -Path $hdrPath -Content $hdrTxt
}

# 6. Patch colors.xml & styles.xml to Mini Pixel Dark surfaces & Lavender accents
$colPath = Join-Path $decDir 'res\values\colors.xml'
$colTxt = [System.IO.File]::ReadAllText($colPath, $utf8NoBom)
$colTxt = $colTxt -replace '<color name="divider_color">#[0-9a-fA-F]+</color>', '<color name="divider_color">#ff2a2736</color>'
$colTxt = $colTxt -replace '<color name="title_color">[^<]+</color>', '<color name="title_color">#ffd0bcff</color>'
$colTxt = $colTxt -replace '<color name="setup_divider_color_dark">#[0-9a-fA-F]+</color>', '<color name="setup_divider_color_dark">#ff2a2736</color>'
$colTxt = $colTxt -replace '<color name="circle_avatar_frame_color">#[0-9a-fA-F]+</color>', '<color name="circle_avatar_frame_color">#ffd0bcff</color>'
if ($colTxt -notmatch 'name="mini_pixel_window"') {
    $colTxt = $colTxt -replace '</resources>', "    <color name=`"mini_pixel_window`">#ff121116</color>`n</resources>"
}
Write-UnixFile -Path $colPath -Content $colTxt

$styPath = Join-Path $decDir 'res\values\styles.xml'
$styTxt = Get-Content -Path $styPath -Raw
if ($styTxt -notmatch '@color/mini_pixel_window') {
    $styTxt = $styTxt -replace '(<style name="Theme\.Settings" parent="@android:style/Theme\.Holo">\r?\n)', "`$1        <item name=`"android:windowBackground`">@color/mini_pixel_window</item>`n        <item name=`"android:colorBackground`">@color/mini_pixel_window</item>`n"
    Write-UnixFile -Path $styPath -Content $styTxt
}

# 7. Rebuild resources with apktool b
if (Test-Path $resApk) { Remove-Item -Path $resApk -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $script:M34bApktoolJar b -p $fwDir -o $resApk $decDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $resApk)) { throw "apktool b Settings failed: $bOut" }

# 8. Clean repack preserving META-INF, AndroidManifest.xml, classes.dex, ZIP_STORED 4B-aligned resources.arsc
$repackPy = Join-Path $PSScriptRoot 'repack_preserve.py'
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$rOut = (& python $repackPy $backupApk $resApk $assetsDir $finalApk --replace-xml=res/xml/settings_headers.xml --add-new=res/drawable-mdpi/ic_settings_style.png 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $rOut -notmatch 'REPACK_OK') { throw "Settings repack failed: $rOut" }
Write-Host "[M4.4 Settings] $rOut"

# 9. Deploy atomically + clear dalvik-cache
Enable-SystemRw -Serial $Serial
$tmp = '/system/priv-app/Settings.apk.m4_4_new'
$dst = '/system/priv-app/Settings.apk'
Push-GuestFile -Serial $Serial -LocalPath $finalApk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
$locSz = (Get-Item $finalApk).Length
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "Settings size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$dst' && chmod 0644 '$dst' && chown root:root '$dst' && rm -f /data/dalvik-cache/*Settings.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.4 Settings] Deployed Settings.apk ($locSz B)"
