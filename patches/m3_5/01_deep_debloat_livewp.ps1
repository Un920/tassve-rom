[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "=== Module A: Residual App, Service & Live Wallpaper Sweep ($serial) ==="
Write-Output ("  Before /system: " + (Get-GuestDiskLine -Serial $serial -Mount '/system'))
Write-Output ("  Before /data:   " + (Get-GuestDiskLine -Serial $serial -Mount '/data'))

# Back up live wallpaper permission XML before removal
$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath '/system/etc/permissions/android.software.live_wallpaper.xml' -Mode '0644' -Owner 'root:root'

$targets = @(
    @{ pkg = 'com.example.android.apis';         stem = 'ApiDemos' },
    @{ pkg = 'com.example.android.livecubes';    stem = 'CubeLiveWallpapers' },
    @{ pkg = 'com.android.gesture.builder';      stem = 'GestureBuilder' },
    @{ pkg = 'com.android.smoketest.tests';      stem = 'SmokeTest' },
    @{ pkg = 'com.android.smoketest';            stem = 'SmokeTestApp' },
    @{ pkg = 'com.example.android.softkeyboard'; stem = 'SoftKeyboard' },
    @{ pkg = 'com.android.widgetpreview';        stem = 'WidgetPreview' }
)

[int64]$dataBytesFreed = 0
foreach ($t in $targets) {
    $szOut = Invoke-GuestSh -Serial $serial -Cmd "ls -l /data/app/$($t.stem).apk /data/app/$($t.stem).odex 2>/dev/null"
    foreach ($line in ($szOut -split "`n")) {
        if ($line -match '^\S+\s+\S+\s+\S+\s+(\d+)\s+') {
            $dataBytesFreed += [int64]$Matches[1]
        }
    }
    $pmOut = (Invoke-GuestSh -Serial $serial -Cmd "pm uninstall $($t.pkg)").Trim()
    $null = Invoke-GuestSh -Serial $serial -Cmd "rm -f /data/app/$($t.stem).apk /data/app/$($t.stem).odex /data/dalvik-cache/*$($t.stem)*"
    Write-Output "  [Uninstall] $($t.pkg) ($($t.stem)): $pmOut"
}

Enable-SystemRw -Serial $serial
[int64]$sysBytesFreed = 0
$lwXml = '/system/etc/permissions/android.software.live_wallpaper.xml'
$lwSz = (Invoke-GuestSh -Serial $serial -Cmd "ls -l '$lwXml' 2>/dev/null").Trim()
if ($lwSz -match '^\S+\s+\S+\s+\S+\s+(\d+)\s+') {
    $sysBytesFreed += [int64]$Matches[1]
}
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$lwXml'"
$null = Invoke-GuestSh -Serial $serial -Cmd 'rmdir /system/tts 2>/dev/null || true'
Write-Output ("  [Removed] {0} ({1} B) and empty /system/tts" -f $lwXml, $sysBytesFreed)
Sync-AndRemountRo -Serial $serial

Write-Output ("  Freed est: /data={0:N2} MB ({1:N0} B), /system={2:N2} MB ({3:N0} B)" -f ($dataBytesFreed / 1MB), $dataBytesFreed, ($sysBytesFreed / 1MB), $sysBytesFreed)

if (-not $NoReboot) {
    Write-Output "[Module A] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 12 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial
    Write-Output ("  After /system: " + (Get-GuestDiskLine -Serial $serial -Mount '/system'))
    Write-Output ("  After /data:   " + (Get-GuestDiskLine -Serial $serial -Mount '/data'))

    $pkgs = Invoke-GuestSh -Serial $serial -Cmd 'pm list packages -f'
    $left = @()
    foreach ($t in $targets) {
        if ($pkgs -match ([regex]::Escape($t.pkg) + '$|(?m)=' + [regex]::Escape($t.pkg) + '\s*$')) {
            $left += $t.pkg
        }
    }
    Write-Output ("  Remaining removed pkgs: " + $(if ($left.Count -eq 0) { 'NONE' } else { $left -join ', ' }))

    # Verify App Drawer and Wallpaper Chooser
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 295'
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_a_drawer.png'
    $drawerXml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_a_drw.xml >/dev/null && cat /sdcard/ui_a_drw.xml && rm -f /sdcard/ui_a_drw.xml'
    $drawerApps = ([regex]::Matches($drawerXml, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '
    Write-Output "  Drawer items: $drawerApps"

    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input swipe 120 120 120 120 1000'
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_a_wp_chooser.png'
    $wpXml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_a_wp.xml >/dev/null && cat /sdcard/ui_a_wp.xml && rm -f /sdcard/ui_a_wp.xml'
    $wpItems = ([regex]::Matches($wpXml, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '
    Write-Output "  Wallpaper chooser items: $wpItems"
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 4'
}
Write-Output "[Module A] DONE"
