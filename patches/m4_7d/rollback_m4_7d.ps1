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
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7d'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) {
    throw "Backup manifest not found: $ManifestPath"
}

Write-Host "=== [M4.7D Rollback] Restoring source files from $BackupDir ==="
$DstPatches = Join-Path $RepoRoot 'patches\m4_6b'
foreach ($d in @('phone_src','clock_src','calc_src','contacts_src','messages_src')) {
    $dst = Join-Path $DstPatches $d
    $src = Join-Path $BackupDir "src\$d"
    if (Test-Path $src) {
        if (Test-Path $dst) { Remove-Item -Path $dst -Recurse -Force }
        New-Item -ItemType Directory -Force -Path $dst | Out-Null
        Copy-Item -Path (Join-Path $src '*') -Destination $dst -Recurse -Force
    }
}
$genBak = Join-Path $BackupDir 'src\gen_m4_6b_assets.py'
if (Test-Path $genBak) {
    Copy-Item -Path $genBak -Destination (Join-Path $DstPatches 'gen_m4_6b_assets.py') -Force
}

if ($RestoreGuest) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    $apks = @(
        @{ local = 'system\priv-app\Dialer.apk';       remote = '/system/priv-app/Dialer.apk';       dex = '*Dialer.apk@classes.dex' },
        @{ local = 'system\priv-app\TassVEPhone.apk';  remote = '/system/priv-app/TassVEPhone.apk';  dex = '*TassVEPhone.apk@classes.dex' },
        @{ local = 'system\app\TassVEClock.apk';       remote = '/system/app/TassVEClock.apk';       dex = '*TassVEClock.apk@classes.dex' },
        @{ local = 'system\app\TassVECalculator.apk';  remote = '/system/app/TassVECalculator.apk';  dex = '*TassVECalculator.apk@classes.dex' },
        @{ local = 'system\priv-app\TassVEContacts.apk'; remote = '/system/priv-app/TassVEContacts.apk'; dex = '*TassVEContacts.apk@classes.dex' },
        @{ local = 'system\priv-app\TassVEMessages.apk'; remote = '/system/priv-app/TassVEMessages.apk'; dex = '*TassVEMessages.apk@classes.dex' }
    )
    foreach ($a in $apks) {
        $srcApk = Join-Path $BackupDir $a.local
        if (-not (Test-Path $srcApk)) { throw "Backed-up APK missing: $srcApk" }
        Push-GuestFile -Serial $Serial -LocalPath $srcApk -RemotePath $a.remote -Mode '0644' -Owner 'root:root'
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/$($a.dex)"
        Write-Host "  Restored $($a.remote)"
    }
    Sync-AndRemountRo -Serial $Serial
    Write-Host "=== [M4.7D Rollback] Guest APKs restored (cold reboot recommended) ==="
}

Write-Host "=== [M4.7D Rollback] COMPLETE ==="
