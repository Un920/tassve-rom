[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_5'
if (-not (Test-Path (Join-Path $backupDir 'manifest.json'))) {
    throw "Pre-M4.5 backup manifest missing at $backupDir\manifest.json"
}

$work = Join-Path $script:M33ArtifactsDir 'work\m4_5'
$calcApk  = Join-Path $work 'calc_build\TassVECalculator.apk'
$clockApk = Join-Path $work 'clock_build\TassVEClock.apk'
$musicApk = Join-Path $work 'music_build\TassVEMusic.apk'

Write-Host "=== [M4.5 1/4] Build TassVECalculator, TassVEClock, TassVEMusic ==="
& (Join-Path $PSScriptRoot 'build_pure_apk.ps1') -App calc  -OutApk $calcApk
& (Join-Path $PSScriptRoot 'build_pure_apk.ps1') -App clock -OutApk $clockApk
& (Join-Path $PSScriptRoot 'build_pure_apk.ps1') -App music -OutApk $musicApk

Write-Host "=== [M4.5 2/4] Install pure-Java apps & remove replaced stock APKs ==="
Enable-SystemRw -Serial $Serial
foreach ($item in @(
    @{ local = $calcApk;  dst = '/system/app/TassVECalculator.apk'; rm = '/system/app/Calculator.apk'; rmCache = '*Calculator.apk@classes.dex'; newCache = '*TassVECalculator.apk@classes.dex' },
    @{ local = $clockApk; dst = '/system/app/TassVEClock.apk';      rm = '/system/app/DeskClock.apk';  rmCache = '*DeskClock.apk@classes.dex';  newCache = '*TassVEClock.apk@classes.dex' },
    @{ local = $musicApk; dst = '/system/app/TassVEMusic.apk';      rm = '/system/app/Music.apk';      rmCache = '*Music.apk@classes.dex';      newCache = '*TassVEMusic.apk@classes.dex' }
)) {
    $tmp = "$($item.dst).m4_5_new"
    Push-GuestFile -Serial $Serial -LocalPath $item.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($item.dst)' && chmod 0644 '$($item.dst)' && chown root:root '$($item.dst)' && rm -f '$($item.rm)' /data/dalvik-cache/$($item.rmCache) /data/dalvik-cache/$($item.newCache)"
    Write-Host "[M4.5] Installed $($item.dst) (replaced $($item.rm))"
}
Sync-AndRemountRo -Serial $Serial

Write-Host "=== [M4.5 3/4] Theme Mms.apk & Gallery.apk ==="
& (Join-Path $PSScriptRoot '01_theme_mms_gallery.ps1') -AvdName $AvdName -Serial $Serial

Write-Host "=== [M4.5 4/4] APPLY COMPLETE (cold reboot twice for steady-state bench) ==="
