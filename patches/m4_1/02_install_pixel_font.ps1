[CmdletBinding()]
param(
    [ValidateSet('inter', 'pjs')]
    [string]$FontFamily = 'pjs',
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$fontRoot = Join-Path $script:M33ArtifactsDir "m4_assets\fonts\$FontFamily"
if (-not (Test-Path $fontRoot)) {
    throw "Cached font directory not found: $fontRoot"
}

if ($FontFamily -eq 'inter') {
    $map = [ordered]@{
        'Roboto-Regular.ttf'             = 'Inter-Regular.ttf'
        'Roboto-Bold.ttf'                = 'Inter-Bold.ttf'
        'Roboto-Italic.ttf'              = 'Inter-Italic.ttf'
        'Roboto-BoldItalic.ttf'          = 'Inter-BoldItalic.ttf'
        'Roboto-Light.ttf'               = 'Inter-Light.ttf'
        'Roboto-LightItalic.ttf'         = 'Inter-LightItalic.ttf'
        'Roboto-Thin.ttf'                = 'Inter-Thin.ttf'
        'Roboto-ThinItalic.ttf'          = 'Inter-ThinItalic.ttf'
        'RobotoCondensed-Regular.ttf'    = 'Inter-Regular.ttf'
        'RobotoCondensed-Bold.ttf'       = 'Inter-Bold.ttf'
        'RobotoCondensed-Italic.ttf'     = 'Inter-Italic.ttf'
        'RobotoCondensed-BoldItalic.ttf' = 'Inter-BoldItalic.ttf'
    }
} else {
    $map = [ordered]@{
        'Roboto-Regular.ttf'             = 'PlusJakartaSans-Regular.ttf'
        'Roboto-Bold.ttf'                = 'PlusJakartaSans-Bold.ttf'
        'Roboto-Italic.ttf'              = 'PlusJakartaSans-Italic.ttf'
        'Roboto-BoldItalic.ttf'          = 'PlusJakartaSans-BoldItalic.ttf'
        'Roboto-Light.ttf'               = 'PlusJakartaSans-Light.ttf'
        'Roboto-LightItalic.ttf'         = 'PlusJakartaSans-LightItalic.ttf'
        'Roboto-Thin.ttf'                = 'PlusJakartaSans-ExtraLight.ttf'
        'Roboto-ThinItalic.ttf'          = 'PlusJakartaSans-ExtraLightItalic.ttf'
        'RobotoCondensed-Regular.ttf'    = 'PlusJakartaSans-Regular.ttf'
        'RobotoCondensed-Bold.ttf'       = 'PlusJakartaSans-Bold.ttf'
        'RobotoCondensed-Italic.ttf'     = 'PlusJakartaSans-Italic.ttf'
        'RobotoCondensed-BoldItalic.ttf' = 'PlusJakartaSans-BoldItalic.ttf'
    }
}

# Validate every source TTF locally: exists, size > 20KB, TrueType magic header (00 01 00 00) and NO 'fvar' table
foreach ($dstName in $map.Keys) {
    $srcPath = Join-Path $fontRoot $map[$dstName]
    if (-not (Test-Path $srcPath)) {
        throw "Missing source font file: $srcPath"
    }
    $fi = Get-Item -Path $srcPath
    if ($fi.Length -lt 20000) {
        throw "Source font file suspiciously small ($($fi.Length) B): $srcPath"
    }
    $bytes = [System.IO.File]::ReadAllBytes($srcPath)
    if ($bytes[0] -ne 0 -or $bytes[1] -ne 1 -or $bytes[2] -ne 0 -or $bytes[3] -ne 0) {
        throw "Not a valid TrueType (.ttf) sfnt header (00 01 00 00): $srcPath"
    }
}

# Verify backup exists before touching /system/fonts/
$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_1\system\fonts'
foreach ($dstName in $map.Keys) {
    $bak = Join-Path $backupDir $dstName
    if (-not (Test-Path $bak)) {
        throw "Backup missing for $dstName at $bak. Run backup first."
    }
}

# Check no variable fonts ('fvar') via Python fontTools
$checkPy = @'
import sys, os
from fontTools.ttLib import TTFont
d = sys.argv[1]
for fn in sys.argv[2:]:
    p = os.path.join(d, fn)
    ft = TTFont(p)
    assert 'fvar' not in ft, f'Variable font forbidden on API 19: {fn}'
    ft.close()
print('STATIC_TTF_CHECK=OK')
'@
$tmpPy = Join-Path $script:M35WorkDir '_check_ttf.py'
Ensure-M35WorkDir | Out-Null
Write-UnixFile -Path $tmpPy -Content $checkPy
$uniqueSrcs = @($map.Values | Select-Object -Unique)
$chkOut = (& python $tmpPy $fontRoot @uniqueSrcs 2>&1 | Out-String).Trim()
Remove-Item -Path $tmpPy -Force -ErrorAction SilentlyContinue
if ($LASTEXITCODE -ne 0 -or $chkOut -notmatch 'STATIC_TTF_CHECK=OK') {
    throw "Static TTF validation failed: $chkOut"
}
Write-Host "[M4.1 Font] $chkOut (family=$FontFamily)"

Enable-SystemRw -Serial $Serial
foreach ($dstName in $map.Keys) {
    $srcPath = Join-Path $fontRoot $map[$dstName]
    $remotePath = "/system/fonts/$dstName"
    Push-GuestFile -Serial $Serial -LocalPath $srcPath -RemotePath $remotePath -Mode '0644' -Owner 'root:root'
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$remotePath'").Trim()
    $remoteSize = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    $localSize = (Get-Item -Path $srcPath).Length
    if ("$remoteSize" -ne "$localSize") {
        throw "Size mismatch after push for ${remotePath}: guest=$remoteSize host=$localSize (ls='$lsLine')"
    }
    Write-Host ("  [Font] {0} <- {1} ({2:N0} B)" -f $dstName, $map[$dstName], $localSize)
}

# Confirm DroidSans symlinks intact
$links = (Invoke-GuestSh -Serial $Serial -Cmd 'ls -l /system/fonts/DroidSans.ttf /system/fonts/DroidSans-Bold.ttf').Trim()
Write-Host "[M4.1 Font] Symlinks:`n$links"

Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.1 Font] Installed $FontFamily cleanly. Cold reboot required for full Zygote/FreeType reload."
