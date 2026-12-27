[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "[Module B] Connected to $serial ($AvdName)"

$dfBefore = (Invoke-GuestSh $serial 'df /system').Trim()
Write-Output "[Module B] /system before:`n$dfBefore"

# Verified safe bloat candidates from M3.1 audit (keep all core phone/UI/testing APKs).
$targets = @(
    '/system/app/Email.apk', '/system/app/Email.odex',
    '/system/app/Exchange2.apk', '/system/app/Exchange2.odex',
    '/system/app/OpenWnn.apk', '/system/app/OpenWnn.odex',
    '/system/app/PinyinIME.apk', '/system/app/PinyinIME.odex',
    '/system/app/PrintSpooler.apk', '/system/app/PrintSpooler.odex',
    '/system/app/QuickSearchBox.apk', '/system/app/QuickSearchBox.odex',
    '/system/app/LiveWallpapersPicker.apk', '/system/app/LiveWallpapersPicker.odex',
    '/system/app/BasicDreams.apk', '/system/app/BasicDreams.odex',
    '/system/app/Protips.apk', '/system/app/Protips.odex',
    '/system/app/PicoTts.apk', '/system/app/PicoTts.odex',
    '/system/app/SpeechRecorder.apk', '/system/app/SpeechRecorder.odex',
    '/system/app/CustomLocale.apk', '/system/app/CustomLocale.odex',
    '/system/app/Development.apk', '/system/app/Development.odex',
    '/system/app/DevelopmentSettings.apk', '/system/app/DevelopmentSettings.odex',
    '/system/app/GpsLocationTest.apk', '/system/app/GpsLocationTest.odex',
    '/system/app/ConnectivityTest.apk', '/system/app/ConnectivityTest.odex',
    '/system/app/NetSpeed.apk', '/system/app/NetSpeed.odex',
    '/system/app/SdkSetup.apk', '/system/app/SdkSetup.odex'
)

# Append any Pico TTS voice files present.
$picoRaw = Invoke-GuestSh $serial 'ls /system/tts/lang_pico 2>/dev/null'
foreach ($line in ($picoRaw -split "`n")) {
    $f = $line.Trim()
    if ($f -and $f -notmatch 'No such file') {
        $targets += "/system/tts/lang_pico/$f"
    }
}

Enable-SystemRw -Serial $serial

[int64]$totalBytesFreed = 0
$removedCount = 0
foreach ($path in $targets) {
    $szLine = (Invoke-GuestSh $serial "ls -l '$path' 2>/dev/null").Trim()
    if (-not $szLine -or $szLine -match 'No such file') {
        continue
    }
    [int64]$bytes = 0
    if ($szLine -match '^\S+\s+\S+\s+\S+\s+(\d+)\s+') {
        $bytes = [int64]$Matches[1]
    }
    $null = Invoke-GuestSh $serial "rm -f '$path'"
    $verify = (Invoke-GuestSh $serial "ls '$path' 2>/dev/null").Trim()
    if (-not $verify) {
        $totalBytesFreed += $bytes
        $removedCount++
        Write-Output ("  Removed {0} ({1:N0} B)" -f $path, $bytes)
    } else {
        Write-Warning "  Failed to remove $path"
    }
}

# Remove empty lang_pico dir if empty.
$null = Invoke-GuestSh $serial 'rmdir /system/tts/lang_pico 2>/dev/null || true'

# Clean matching orphaned dalvik-cache entries on /data if any exist.
$orphanNames = @('Email', 'Exchange2', 'OpenWnn', 'PinyinIME', 'PrintSpooler', 'QuickSearchBox', 'LiveWallpapersPicker', 'BasicDreams', 'Protips', 'PicoTts', 'SpeechRecorder', 'CustomLocale', 'Development', 'DevelopmentSettings', 'GpsLocationTest', 'ConnectivityTest', 'NetSpeed', 'SdkSetup')
foreach ($n in $orphanNames) {
    $null = Invoke-GuestSh $serial "rm -f /data/dalvik-cache/*${n}.apk* 2>/dev/null || true"
}

# Disable stock Music so MediaPlaybackService does not idle at ~3.2 MB PSS until M4 replacement.
$pmOut = (Invoke-GuestSh $serial 'pm disable com.android.music 2>&1').Trim()
Write-Output "[Module B] $pmOut"

Sync-AndRemountRo -Serial $serial
$mbFreed = [math]::Round($totalBytesFreed / 1MB, 2)
Write-Output "[Module B] Removed $removedCount files, freed $totalBytesFreed bytes ($mbFreed MB) from /system."

if (-not $NoReboot) {
    Write-Output "[Module B] Cold rebooting $AvdName to verify clean boot & no regressions..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 12 -ForceRestart
    $dfAfter = (Invoke-GuestSh $serial 'df /system').Trim()
    Write-Output "[Module B] /system after:`n$dfAfter"
    $memRaw = Invoke-GuestSh $serial 'dumpsys meminfo'
    $idleProcs = ($memRaw -split "`n" | Where-Object { $_ -match 'printspooler|com\.android\.music|Total RAM|Free RAM|Used RAM' }) -join "`n"
    Write-Output "[Module B] Idle check:`n$idleProcs"
    $logRaw = Invoke-GuestSh $serial 'logcat -d *:W'
    $pkgErrs = ($logRaw -split "`n" | Where-Object { $_ -match 'QuickSearchBox|PrintSpooler|ActivityNotFoundException|FATAL EXCEPTION|Email|Exchange2|PicoTts' } | Select-Object -First 30) -join "`n"
    Write-Output "[Module B] Missing-pkg/crash scan:`n$pkgErrs"
}
