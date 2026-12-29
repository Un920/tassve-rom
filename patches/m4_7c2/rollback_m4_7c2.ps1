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
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7c2'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) {
    throw "Backup manifest not found: $ManifestPath"
}

Write-Host "=== [M4.7C-2 Rollback] Restoring source files from $BackupDir ==="
$DstSettings = Join-Path $RepoRoot 'patches\m4_6b\settings_src'
if (Test-Path $DstSettings) { Remove-Item -Path $DstSettings -Recurse -Force }
New-Item -ItemType Directory -Force -Path $DstSettings | Out-Null
Copy-Item -Path (Join-Path $BackupDir 'settings_src\*') -Destination $DstSettings -Recurse -Force
Copy-Item -Path (Join-Path $BackupDir 'gen_m4_6b_assets.py') -Destination (Join-Path $RepoRoot 'patches\m4_6b\gen_m4_6b_assets.py') -Force
Copy-Item -Path (Join-Path $BackupDir 'build_m4_6b_apk.ps1') -Destination (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -Force

if ($RestoreGuest) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    $srcApk = Join-Path $BackupDir 'system\priv-app\TassVESettings.apk'
    if (-not (Test-Path $srcApk)) { throw "Backed-up APK missing: $srcApk" }
    Enable-SystemRw -Serial $Serial
    Push-GuestFile -Serial $Serial -LocalPath $srcApk -RemotePath '/system/priv-app/TassVESettings.apk' -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*TassVESettings.apk@classes.dex"
    $disabledPath = Join-Path $BackupDir 'disabled_settings_activities.txt'
    if (Test-Path $disabledPath) {
        Get-Content $disabledPath | ForEach-Object {
            $c = $_.Trim()
            if ($c) { $null = Invoke-GuestSh -Serial $Serial -Cmd "pm enable '$c' 2>/dev/null || true" }
        }
    }
    Sync-AndRemountRo -Serial $Serial
    Write-Host "=== [M4.7C-2 Rollback] Guest APK restored (cold reboot recommended) ==="
}

Write-Host "=== [M4.7C-2 Rollback] COMPLETE ==="
