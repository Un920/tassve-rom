[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_4'
if (-not (Test-Path (Join-Path $backupDir 'manifest.json'))) {
    throw "Pre-M4.4 backup manifest missing at $backupDir\manifest.json"
}

Write-Host "=== [M4.4 1/4] Build & install TassVEStyle.apk ==="
$styleApk = Join-Path $script:M33ArtifactsDir 'work\m4_4\style_build\TassVEStyle.apk'
& (Join-Path $PSScriptRoot 'build_style.ps1') -OutApk $styleApk
Enable-SystemRw -Serial $Serial
$tmp = '/system/priv-app/TassVEStyle.apk.new'
$dst = '/system/priv-app/TassVEStyle.apk'
Push-GuestFile -Serial $Serial -LocalPath $styleApk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$dst' && chmod 0644 '$dst' && chown root:root '$dst' && rm -f /data/dalvik-cache/*TassVEStyle.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial

Write-Host "=== [M4.4 2/4] Patch Settings.apk ==="
& (Join-Path $PSScriptRoot '01_pixel_settings.ps1') -AvdName $AvdName -Serial $Serial

Write-Host "=== [M4.4 3/4] Patch LatinIME.apk ==="
& (Join-Path $PSScriptRoot '02_pixel_keyboard.ps1') -AvdName $AvdName -Serial $Serial

Write-Host "=== [M4.4 4/4] Patch Dialer.apk & Contacts.apk ==="
& (Join-Path $PSScriptRoot '03_pixel_dialer_contacts.ps1') -AvdName $AvdName -Serial $Serial

Write-Host "=== [M4.4] APPLY COMPLETE (cold reboot required) ==="
