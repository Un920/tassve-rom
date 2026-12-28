[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
if ($AvdName -ne 'tassve_kk_mod') {
    throw "SAFETY: M4.7A only modifies tassve_kk_mod (got '$AvdName')."
}

$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$Adb = Join-Path $ArtifactsDir 'legacy-sdk\platform-tools\adb.exe'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7a'
$OutDir = Join-Path $WorkDir 'out'
$FontsDir = Join-Path $WorkDir 'fonts'

Write-Host "=== Deploying M4.7A to $AvdName ($Serial) ==="
& $Adb -s $Serial root | Out-Null
Start-Sleep -Seconds 2
& $Adb -s $Serial remount | Out-Null

# 1. Verify and push 14 static Google Sans Flex TTFs (preserving DroidSans symlinks & non-Latin/mono/emoji fonts!)
$fontCheck = & python -c "
import os, sys
from fontTools.ttLib import TTFont
d = sys.argv[1]
files = sorted(f for f in os.listdir(d) if f.endswith('.ttf'))
assert len(files) == 14, len(files)
for fn in files:
    p = os.path.join(d, fn)
    with open(p, 'rb') as fp: assert fp.read(4) == b'\x00\x01\x00\x00'
    ft = TTFont(p)
    assert 'fvar' not in ft, fn
    ft.close()
print('TTF_STATIC_OK', len(files))
" $FontsDir
if ($LASTEXITCODE -ne 0) { throw "Static TTF verification failed: $fontCheck" }
Write-Host "  $fontCheck"

Get-ChildItem -Path $FontsDir -Filter '*.ttf' | ForEach-Object {
    $remote = "/system/fonts/$($_.Name)"
    & $Adb -s $Serial push $_.FullName $remote | Out-Null
    & $Adb -s $Serial shell "chmod 644 $remote; chown 0:0 $remote"
    Write-Host "  Pushed $($_.Name) -> $remote ($($_.Length) B)"
}

# 2. Update /system/etc/system_fonts.xml adding sans-serif-medium -> Roboto-Medium.ttf
$sysFontsXml = Join-Path $WorkDir 'system_fonts.xml'
$origXml = Get-Content (Join-Path $ArtifactsDir 'backups_m4_7a\system_fonts.xml') -Raw
if ($origXml -notmatch 'sans-serif-medium') {
    $mediumBlock = @"
    <family>
        <nameset>
            <name>sans-serif-medium</name>
        </nameset>
        <fileset>
            <file>Roboto-Medium.ttf</file>
            <file>Roboto-MediumItalic.ttf</file>
        </fileset>
    </family>

    <family>
        <nameset>
            <name>sans-serif-light</name>
"@
    $newXml = $origXml -replace '<family>\s*<nameset>\s*<name>sans-serif-light</name>', $mediumBlock
} else {
    $newXml = $origXml
}
[System.IO.File]::WriteAllText($sysFontsXml, $newXml, (New-Object System.Text.UTF8Encoding $false))
& $Adb -s $Serial push $sysFontsXml /system/etc/system_fonts.xml | Out-Null
& $Adb -s $Serial shell "chmod 644 /system/etc/system_fonts.xml; chown 0:0 /system/etc/system_fonts.xml"
Write-Host "  Updated /system/etc/system_fonts.xml (sans-serif-medium)"

# 3. Push SystemUI.apk, framework-res.apk, TassVELauncher.apk
$bins = @(
    @{ local='framework-res.apk'; remote='/system/framework/framework-res.apk' },
    @{ local='SystemUI.apk';      remote='/system/priv-app/SystemUI.apk' },
    @{ local='TassVELauncher.apk'; remote='/system/priv-app/TassVELauncher.apk' }
)
foreach ($b in $bins) {
    $src = Join-Path $OutDir $b.local
    if (-not (Test-Path $src)) { throw "Missing artifact: $src" }
    & $Adb -s $Serial push $src $b.remote | Out-Null
    & $Adb -s $Serial shell "chmod 644 $($b.remote); chown 0:0 $($b.remote)"
    Write-Host "  Pushed $($b.local) -> $($b.remote) ($((Get-Item $src).Length) B)"
}

# 4. Verify DroidSans symlinks intact
$links = (& $Adb -s $Serial shell "ls -l /system/fonts/DroidSans.ttf /system/fonts/DroidSans-Bold.ttf" | Out-String).Trim()
Write-Host "  Symlinks:`n$links"

# 5. Clear stale dalvik-cache entries and sync
& $Adb -s $Serial shell "rm -f /data/dalvik-cache/system@priv-app@SystemUI.apk@classes.dex /data/dalvik-cache/system@priv-app@TassVELauncher.apk@classes.dex; sync"
Write-Host "M4_7A_DEPLOY_OK (cold reboot required)"
