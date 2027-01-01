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
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7e\gallery'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Missing backup manifest: $ManifestPath" }

# Restore Launcher source files
foreach ($f in @('IconPackManager.java', 'LayoutStore.java', 'WallpaperPickerActivity.java', 'TassveLauncherActivity.java')) {
    Copy-Item "$BackupDir\src\$f" (Join-Path $RepoRoot "patches\m4_3\launcher_src\src\com\tassve\launcher\$f") -Force
}
Write-Host "[M4.7E Gallery Rollback] Restored Launcher source files from $BackupDir\src"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial

    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /system/app/TassVEGallery.apk /data/dalvik-cache/*TassVEGallery.apk@classes.dex"
    Write-Host "[M4.7E Gallery Rollback] Removed /system/app/TassVEGallery.apk"

    $launcherApk = "$BackupDir\apks\TassVELauncher.apk"
    if (Test-Path $launcherApk) {
        $tmp = '/system/priv-app/TassVELauncher.apk.rb'
        Push-GuestFile -Serial $Serial -LocalPath $launcherApk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
        $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/priv-app/TassVELauncher.apk' && chmod 644 '/system/priv-app/TassVELauncher.apk' && chown root:root '/system/priv-app/TassVELauncher.apk' && rm -f /data/dalvik-cache/*TassVELauncher.apk@classes.dex"
        Write-Host "[M4.7E Gallery Rollback] Restored /system/priv-app/TassVELauncher.apk"
    }

    $null = Invoke-GuestSh -Serial $Serial -Cmd "pm enable com.android.gallery/com.android.camera.GalleryPicker 2>/dev/null; pm enable com.android.gallery/com.android.camera.ViewImage 2>/dev/null; pm enable com.android.gallery/com.android.camera.MovieView 2>/dev/null; pm enable com.android.gallery/com.android.camera.PickWallpaper 2>/dev/null; true"
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[M4.7E Gallery Rollback] COMPLETE"
