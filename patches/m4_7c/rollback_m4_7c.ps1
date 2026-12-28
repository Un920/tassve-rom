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
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7c'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) {
    throw "Backup manifest not found: $ManifestPath"
}

Write-Host "=== [M4.7C Rollback] Restoring source files from $BackupDir ==="
Copy-Item -Path (Join-Path $BackupDir 'settings_src\*') -Destination (Join-Path $RepoRoot 'patches\m4_6b\settings_src') -Recurse -Force
Copy-Item -Path (Join-Path $BackupDir 'style_src\*')    -Destination (Join-Path $RepoRoot 'patches\m4_4\style_src') -Recurse -Force
Copy-Item -Path (Join-Path $BackupDir 'files_src\*')    -Destination (Join-Path $RepoRoot 'patches\m4_6b\files_src') -Recurse -Force
Copy-Item -Path (Join-Path $BackupDir 'messages_src\*') -Destination (Join-Path $RepoRoot 'patches\m4_6b\messages_src') -Recurse -Force

if ($RestoreGuest) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    $guestItems = @(
        @{ local = 'system\priv-app\TassVESettings.apk'; remote = '/system/priv-app/TassVESettings.apk' },
        @{ local = 'system\priv-app\TassVEStyle.apk';    remote = '/system/priv-app/TassVEStyle.apk' },
        @{ local = 'system\app\TassVEFiles.apk';         remote = '/system/app/TassVEFiles.apk' },
        @{ local = 'system\priv-app\TassVEMessages.apk'; remote = '/system/priv-app/TassVEMessages.apk' },
        @{ local = 'system\framework\framework-res.apk'; remote = '/system/framework/framework-res.apk' }
    )
    Enable-SystemRw -Serial $Serial
    foreach ($it in $guestItems) {
        $src = Join-Path $BackupDir $it.local
        if (Test-Path $src) {
            Push-GuestFile -Serial $Serial -LocalPath $src -RemotePath $it.remote -Mode '0644' -Owner 'root:root'
            $leaf = Split-Path -Leaf $it.remote
            if ($leaf.EndsWith('.apk') -and $leaf -ne 'framework-res.apk') {
                $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*${leaf}@classes.dex"
            }
            Write-Host "  Restored $($it.remote)"
        }
    }
    Sync-AndRemountRo -Serial $Serial
    Write-Host "=== [M4.7C Rollback] Guest APKs restored (cold reboot recommended) ==="
}

Write-Host "=== [M4.7C Rollback] COMPLETE ==="
