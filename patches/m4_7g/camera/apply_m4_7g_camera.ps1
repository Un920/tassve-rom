[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

$PatchesDir = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
. (Join-Path $PatchesDir 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupManifest = Join-Path $ArtifactsDir 'backups_m4_7g\manifest.json'
if (-not (Test-Path $BackupManifest)) { throw "Pre-M4.7G backup manifest missing: $BackupManifest" }

$deploy = @(
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7g_camera\out\TassVECamera.apk'); remote = '/system/app/TassVECamera.apk'; dex = '*TassVECamera.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_3\TassVELauncher.apk'); remote = '/system/priv-app/TassVELauncher.apk'; dex = '*TassVELauncher.apk@classes.dex' }
)
foreach ($f in $deploy) {
    if (-not (Test-Path $f.local)) { throw "Missing built APK: $($f.local)" }
}

Write-Host "=== [M4.7G Camera] Deploying TassVECamera & updated TassVELauncher to $AvdName ==="
Enable-SystemRw -Serial $Serial

$chk = (Invoke-GuestSh -Serial $Serial -Cmd "if [ -f '/system/app/LegacyCamera.apk' ]; then echo OK; else echo MISSING; fi").Trim()
if ($chk -ne 'OK') { throw "CRITICAL: /system/app/LegacyCamera.apk missing!" }
Write-Host "  INTACT /system/app/LegacyCamera.apk (kept for rollback)"

foreach ($f in $deploy) {
    $tmp = "$($f.remote).m4_7g_cam_new"
    Push-GuestFile -Serial $Serial -LocalPath $f.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $f.local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($f.remote) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remote)' && chmod 644 '$($f.remote)' && chown root:root '$($f.remote)' && rm -f /data/dalvik-cache/$($f.dex)"
    Write-Host ("  DEPLOYED {0} ({1:N0} B)" -f $f.remote, $locSz)
}

Sync-AndRemountRo -Serial $Serial

$disable = @(
    'com.android.camera/com.android.camera.Camera',
    'com.android.camera/com.android.camera.VideoCamera'
)
foreach ($comp in $disable) {
    $out = (Invoke-GuestSh -Serial $Serial -Cmd "pm disable $comp 2>&1").Trim()
    Write-Host "  $comp -> $out"
}
Write-Host "=== [M4.7G Camera] DEPLOY COMPLETE (cold reboot next) ==="
