[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$RestoreGuest
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7b'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) {
    throw "Backup manifest not found: $ManifestPath"
}

Write-Host "=== [M4.7B Rollback] Restoring launcher source files from $BackupDir ==="
$LauncherDir = Join-Path $RepoRoot 'patches\m4_3'
Copy-Item -Path (Join-Path $BackupDir 'launcher_src\*') -Destination (Join-Path $LauncherDir 'launcher_src') -Recurse -Force
Copy-Item -Path (Join-Path $BackupDir 'gen_launcher_assets.py') -Destination (Join-Path $LauncherDir 'gen_launcher_assets.py') -Force
Copy-Item -Path (Join-Path $BackupDir 'build_launcher.ps1') -Destination (Join-Path $LauncherDir 'build_launcher.ps1') -Force

if ($RestoreGuest) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    $guestBak = Join-Path $BackupDir 'system\priv-app\TassVELauncher.apk'
    if (Test-Path $guestBak) {
        Enable-SystemRw -Serial $Serial
        Push-GuestFile -Serial $Serial -LocalPath $guestBak -RemotePath '/system/priv-app/TassVELauncher.apk' -Mode '0644' -Owner 'root:root'
        $null = Invoke-GuestSh -Serial $Serial -Cmd 'rm -f /data/dalvik-cache/*TassVELauncher.apk@classes.dex'
        Sync-AndRemountRo -Serial $Serial
        Write-Host "=== [M4.7B Rollback] Guest APK restored (cold reboot recommended) ==="
    } else {
        Write-Warning "No guest APK backup found at $guestBak"
    }
}

Write-Host "=== [M4.7B Rollback] COMPLETE ==="
