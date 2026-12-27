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
$BackupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_3'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not $ApkPath) {
    $ApkPath = Join-Path $WorkDir 'TassVELauncher.apk'
}
if (-not (Test-Path $ApkPath)) {
    throw "TassVELauncher.apk not found at $ApkPath. Run build_launcher.ps1 first."
}

Write-Host "=== [M4.3] Back up /system/priv-app/Launcher2.apk ==="
New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$launcherRemote = '/system/priv-app/Launcher2.apk'
$launcherLocal = Join-Path $BackupDir 'system\priv-app\Launcher2.apk'
$exists = (Invoke-GuestSh -Serial $Serial -Cmd "if [ -e '$launcherRemote' ]; then echo YES; else echo NO; fi").Trim()

if ($exists -eq 'YES' -and -not (Test-Path $launcherLocal)) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $launcherLocal) | Out-Null
    Pull-GuestFile -Serial $Serial -RemotePath $launcherRemote -LocalPath $launcherLocal
    $fi = Get-Item -Path $launcherLocal
    $hash = (Get-FileHash -Path $launcherLocal -Algorithm SHA256).Hash
    $manifest = [pscustomobject]@{
        updatedUtc = (Get-Date).ToUniversalTime().ToString('o')
        fileCount  = 1
        totalBytes = $fi.Length
        files      = @(
            [pscustomobject]@{
                remotePath   = $launcherRemote
                relativePath = 'system/priv-app/Launcher2.apk'
                sizeBytes    = $fi.Length
                sha256       = $hash
                mode         = '0644'
                owner        = 'root:root'
            }
        )
    }
    Write-UnixFile -Path $ManifestPath -Content (($manifest | ConvertTo-Json -Depth 6) + "`n")
    Write-Host ("  [M4.3 Backup] Saved {0} ({1:N0} B, {2})" -f $launcherRemote, $fi.Length, $hash.Substring(0, 12))
} elseif (Test-Path $launcherLocal) {
    Write-Host "  [M4.3 Backup] Already backed up: $launcherLocal"
} else {
    Write-Host "  [M4.3 Backup] Note: $launcherRemote not present on guest."
}

Write-Host "=== [M4.3] Verify default TassVE customization keys ==="
& (Join-Path (Split-Path -Parent $PSScriptRoot) 'm4_1\01_seed_customization_defaults.ps1') -AvdName $AvdName -Serial $Serial

Write-Host "=== [M4.3] Install TassVELauncher.apk & replace Launcher2.apk ==="
Enable-SystemRw -Serial $Serial

$tmpRemote = '/system/priv-app/TassVELauncher.apk.new'
$targetRemote = '/system/priv-app/TassVELauncher.apk'
Push-GuestFile -Serial $Serial -LocalPath $ApkPath -RemotePath $tmpRemote -Mode '0644' -Owner 'root:root'
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmpRemote' '$targetRemote' && chmod 0644 '$targetRemote' && chown root:root '$targetRemote'"
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$launcherRemote' /data/dalvik-cache/*Launcher2.apk@classes.dex /data/dalvik-cache/*TassVELauncher.apk@classes.dex"
$null = Invoke-GuestSh -Serial $Serial -Cmd 'rm -rf /data/data/com.android.launcher'

Sync-AndRemountRo -Serial $Serial

$check = (Invoke-GuestSh -Serial $Serial -Cmd 'ls -l /system/priv-app/TassVELauncher.apk /system/priv-app/Launcher2.apk 2>&1').Trim()
Write-Host $check
Write-Host "=== [M4.3] INSTALL COMPLETE (cold reboot next) ==="
