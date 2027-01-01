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
$BackupManifest = Join-Path $ArtifactsDir 'backups_m4_7e\gallery\manifest.json'
if (-not (Test-Path $BackupManifest)) { throw "Pre-M4.7E gallery backup manifest missing: $BackupManifest" }

$deploy = @(
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7e_gallery\out\TassVEGallery.apk'); remote = '/system/app/TassVEGallery.apk'; dex = '*TassVEGallery.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_3\TassVELauncher.apk'); remote = '/system/priv-app/TassVELauncher.apk'; dex = '*TassVELauncher.apk@classes.dex' }
)
foreach ($f in $deploy) {
    if (-not (Test-Path $f.local)) { throw "Missing built APK: $($f.local)" }
}

Write-Host "=== [M4.7E Gallery] Deploying TassVEGallery & updated TassVELauncher to $AvdName ==="
Enable-SystemRw -Serial $Serial

# Confirm Gallery.apk and LegacyCamera.apk remain intact
foreach ($keep in @('/system/app/Gallery.apk', '/system/app/LegacyCamera.apk')) {
    $chk = (Invoke-GuestSh -Serial $Serial -Cmd "if [ -f '$keep' ]; then echo OK; else echo MISSING; fi").Trim()
    if ($chk -ne 'OK') { throw "CRITICAL: $keep missing!" }
    Write-Host "  INTACT $keep"
}

foreach ($f in $deploy) {
    $tmp = "$($f.remote).m4_7e_gal_new"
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

# Disable ONLY legacy Gallery launcher/view/pick components (Camera stays 100% intact)
$disable = @(
    'com.android.gallery/com.android.camera.GalleryPicker',
    'com.android.gallery/com.android.camera.ImageGallery',
    'com.android.gallery/com.android.camera.ViewImage',
    'com.android.gallery/com.android.camera.MovieView',
    'com.android.gallery/com.android.camera.PickWallpaper'
)
foreach ($comp in $disable) {
    $out = (Invoke-GuestSh -Serial $Serial -Cmd "pm disable $comp 2>&1").Trim()
    Write-Host "  $comp -> $out"
}
Write-Host "=== [M4.7E Gallery] DEPLOY COMPLETE (cold reboot next) ==="
