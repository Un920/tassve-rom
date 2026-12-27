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
Write-Output "=== Module B: Remove Fallback.apk ('Unsupported action' stub) ($serial) ==="

$fbPath = '/system/app/Fallback.apk'
$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $fbPath -Mode '0644' -Owner 'root:root'

Enable-SystemRw -Serial $serial
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$fbPath' /data/dalvik-cache/*Fallback.apk*"
Sync-AndRemountRo -Serial $serial
Write-Output "  [Removed] $fbPath and matching dalvik-cache"

if (-not $NoReboot) {
    Write-Output "[Module B] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 12 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial

    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -a android.intent.action.GET_CONTENT -t "image/*"'
    Start-Sleep -Seconds 2
    $xml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_b.xml >/dev/null && cat /sdcard/ui_b.xml && rm -f /sdcard/ui_b.xml'
    if ($xml -notmatch 'Gallery') {
        $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 18 37'
        Start-Sleep -Seconds 1
        $xml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_b.xml >/dev/null && cat /sdcard/ui_b.xml && rm -f /sdcard/ui_b.xml'
    }
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_b_after_picker.png'
    $items = ([regex]::Matches($xml, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '
    Write-Output "  Picker items: $items"
    Write-Output ("  Has Gallery: " + ($xml -match 'Gallery'))
    Write-Output ("  Has Unsupported action: " + ($xml -match 'Unsupported action'))

    # Verify setting wallpaper via Launcher2.WallpaperChooser works cleanly
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -n com.android.launcher/com.android.launcher2.WallpaperChooser'
    Start-Sleep -Seconds 2
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 155'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 1
    $null = Test-M35BootHealth -Serial $serial
}
Write-Output "[Module B] DONE"
