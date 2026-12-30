[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupManifest = Join-Path $ArtifactsDir 'backups_m4_7e\manifest.json'
if (-not (Test-Path $BackupManifest)) { throw "Pre-M4.7E backup manifest missing: $BackupManifest" }

$deploy = @(
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVEFiles.apk');    remote = '/system/app/TassVEFiles.apk';          dex = '*TassVEFiles.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVEContacts.apk'); remote = '/system/priv-app/TassVEContacts.apk';  dex = '*TassVEContacts.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVELauncher.apk'); remote = '/system/priv-app/TassVELauncher.apk';  dex = '*TassVELauncher.apk@classes.dex' }
)

foreach ($f in $deploy) {
    if (-not (Test-Path $f.local)) { throw "Missing built APK: $($f.local)" }
}

Write-Host "=== [M4.7E] Removing legacy DocumentsUI & deploying Pixel File Picker to $AvdName ==="
Enable-SystemRw -Serial $Serial

# 1. Remove stock KitKat DocumentsUI.apk and its dalvik-cache
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /system/app/DocumentsUI.apk /system/priv-app/DocumentsUI.apk /data/dalvik-cache/*DocumentsUI.apk@classes.dex"
Write-Host "  REMOVED /system/app/DocumentsUI.apk (+ dalvik-cache)"

# 2. Verify core storage providers remain 100% intact
foreach ($prov in @(
    '/system/priv-app/ExternalStorageProvider.apk',
    '/system/priv-app/MediaProvider.apk',
    '/system/priv-app/DownloadProvider.apk'
)) {
    $chk = (Invoke-GuestSh -Serial $Serial -Cmd "if [ -f '$prov' ]; then echo OK; else echo MISSING; fi").Trim()
    if ($chk -ne 'OK') { throw "CRITICAL: Core provider missing: $prov" }
    Write-Host "  INTACT $prov"
}

# 3. Deploy updated TassVEFiles, TassVEContacts, and TassVELauncher
foreach ($f in $deploy) {
    $tmp = "$($f.remote).m4_7e_new"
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

# 4. Disable legacy Gallery picker component so GET_CONTENT/PICK image/* never triggers a chooser
$disOut = (Invoke-GuestSh -Serial $Serial -Cmd "pm disable com.android.gallery/com.android.camera.ImageGallery 2>&1").Trim()
Write-Host "  com.android.gallery/com.android.camera.ImageGallery -> $disOut"

Write-Host "=== [M4.7E] DEPLOY COMPLETE (cold reboot next) ==="
