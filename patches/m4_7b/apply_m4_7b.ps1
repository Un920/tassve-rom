[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [string]$ApkPath = ''
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$WorkDir = Join-Path $script:M33ArtifactsDir 'work\m4_3'
$BackupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_7b'
if (-not $ApkPath) {
    $ApkPath = Join-Path $WorkDir 'TassVELauncher.apk'
}
if (-not (Test-Path $ApkPath)) {
    throw "TassVELauncher.apk not found at $ApkPath. Run patches\m4_3\build_launcher.ps1 first."
}

$targetRemote = '/system/priv-app/TassVELauncher.apk'
$guestBak = Join-Path $BackupDir 'system\priv-app\TassVELauncher.apk'
if (-not (Test-Path $guestBak)) {
    $exists = (Invoke-GuestSh -Serial $Serial -Cmd "if [ -e '$targetRemote' ]; then echo YES; else echo NO; fi").Trim()
    if ($exists -eq 'YES') {
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $guestBak) | Out-Null
        Pull-GuestFile -Serial $Serial -RemotePath $targetRemote -LocalPath $guestBak
        $fi = Get-Item -Path $guestBak
        $hash = (Get-FileHash -Path $guestBak -Algorithm SHA256).Hash
        Write-Host ("  [M4.7B Backup] Saved guest {0} ({1:N0} B, {2})" -f $targetRemote, $fi.Length, $hash.Substring(0, 12))
    }
}

Write-Host "=== [M4.7B] Deploying TassVELauncher.apk to $AvdName ==="
Enable-SystemRw -Serial $Serial
$tmpRemote = '/system/priv-app/TassVELauncher.apk.new'
Push-GuestFile -Serial $Serial -LocalPath $ApkPath -RemotePath $tmpRemote -Mode '0644' -Owner 'root:root'
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmpRemote' '$targetRemote' && chmod 0644 '$targetRemote' && chown root:root '$targetRemote'"
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*TassVELauncher.apk@classes.dex"
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/data/com.tassve.launcher/shared_prefs/tassve_launcher_prefs.xml"
$null = Invoke-GuestSh -Serial $Serial -Cmd "settings put system tassve_drawer_blur 1"
Sync-AndRemountRo -Serial $Serial

$check = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$targetRemote'").Trim()
Write-Host "  $check"
Write-Host "=== [M4.7B] DEPLOY COMPLETE (cold reboot next) ==="
