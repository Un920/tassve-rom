[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$SkipDeploy
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7d2\phone_incall'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Missing backup manifest: $ManifestPath" }

# Restore source files
Copy-Item "$BackupDir\phone_src\*" (Join-Path $RepoRoot 'patches\m4_6b\phone_src') -Recurse -Force
Copy-Item "$BackupDir\gen_m4_6b_assets.py" (Join-Path $RepoRoot 'patches\m4_6b\gen_m4_6b_assets.py') -Force
Copy-Item "$BackupDir\patch_dialer_incall.ps1" (Join-Path $RepoRoot 'patches\m4_7d\patch_dialer_incall.ps1') -Force
Copy-Item "$BackupDir\gen_incall_assets.py" (Join-Path $RepoRoot 'patches\m4_7d\gen_incall_assets.py') -Force
Write-Host "[M4.7D-2 Rollback] Restored Phone & Dialer sources from $BackupDir"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    $phoneApk = Join-Path $BackupDir 'apks\TassVEPhone.apk'
    $dialerApk = Join-Path $BackupDir 'apks\Dialer_m4_7d.apk'
    Enable-SystemRw -Serial $Serial
    foreach ($pair in @(
        @{ local = $phoneApk;  remote = '/system/priv-app/TassVEPhone.apk'; dex = '*TassVEPhone.apk@classes.dex' },
        @{ local = $dialerApk; remote = '/system/priv-app/Dialer.apk';      dex = '*Dialer.apk@classes.dex' }
    )) {
        if (-not (Test-Path $pair.local)) { throw "Missing backup APK: $($pair.local)" }
        $tmp = "$($pair.remote).rb"
        Push-GuestFile -Serial $Serial -LocalPath $pair.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
        $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($pair.remote)' && chmod 0644 '$($pair.remote)' && chown root:root '$($pair.remote)' && rm -f /data/dalvik-cache/$($pair.dex)"
        Write-Host "[M4.7D-2 Rollback] Restored $($pair.remote)"
    }
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[M4.7D-2 Rollback] COMPLETE"
