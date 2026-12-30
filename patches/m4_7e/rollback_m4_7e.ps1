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
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7e'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Missing backup manifest: $ManifestPath" }

# Restore source files
Copy-Item "$BackupDir\src\files_src\*" (Join-Path $RepoRoot 'patches\m4_6b\files_src') -Recurse -Force
Copy-Item "$BackupDir\src\gen_m4_6b_assets.py" (Join-Path $RepoRoot 'patches\m4_6b\gen_m4_6b_assets.py') -Force
Copy-Item "$BackupDir\src\ContactEditorActivity.java" (Join-Path $RepoRoot 'patches\m4_6b\contacts_src\src\com\tassve\contacts\ContactEditorActivity.java') -Force
Copy-Item "$BackupDir\src\WallpaperPickerActivity.java" (Join-Path $RepoRoot 'patches\m4_3\launcher_src\src\com\tassve\launcher\WallpaperPickerActivity.java') -Force
Copy-Item "$BackupDir\src\TassveLauncherActivity.java" (Join-Path $RepoRoot 'patches\m4_3\launcher_src\src\com\tassve\launcher\TassveLauncherActivity.java') -Force
Write-Host "[M4.7E Rollback] Restored source files from $BackupDir\src"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    foreach ($pair in @(
        @{ local = "$BackupDir\apks\DocumentsUI.apk";       remote = '/system/app/DocumentsUI.apk';          dex = '*DocumentsUI.apk@classes.dex' },
        @{ local = "$BackupDir\apks\TassVEFiles.apk";       remote = '/system/app/TassVEFiles.apk';          dex = '*TassVEFiles.apk@classes.dex' },
        @{ local = "$BackupDir\apks\TassVEContacts.apk";    remote = '/system/priv-app/TassVEContacts.apk';  dex = '*TassVEContacts.apk@classes.dex' },
        @{ local = "$BackupDir\apks\TassVELauncher.apk";    remote = '/system/priv-app/TassVELauncher.apk';  dex = '*TassVELauncher.apk@classes.dex' }
    )) {
        if (-not (Test-Path $pair.local)) { throw "Missing backup APK: $($pair.local)" }
        $tmp = "$($pair.remote).rb"
        Push-GuestFile -Serial $Serial -LocalPath $pair.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
        $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($pair.remote)' && chmod 644 '$($pair.remote)' && chown root:root '$($pair.remote)' && rm -f /data/dalvik-cache/$($pair.dex)"
        Write-Host "[M4.7E Rollback] Restored $($pair.remote)"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "pm enable com.android.gallery/com.android.camera.ImageGallery 2>/dev/null; pm enable com.android.gallery/com.android.camera.GalleryPicker 2>/dev/null; pm enable com.android.gallery/com.android.camera.CropImage 2>/dev/null; true"
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[M4.7E Rollback] COMPLETE"
