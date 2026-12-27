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
Write-Output "[Module D] Connected to $serial ($AvdName)"

$klFiles = @('/system/usr/keylayout/qwerty.kl', '/system/usr/keylayout/Generic.kl')
$workDir = Join-Path $script:M33ArtifactsDir 'work'
New-Item -ItemType Directory -Force -Path $workDir | Out-Null

Enable-SystemRw -Serial $serial

foreach ($remoteKl in $klFiles) {
    $baseName = Split-Path -Leaf $remoteKl
    $localKl = Join-Path $workDir "m3_3_$baseName"
    Pull-GuestFile -Serial $serial -RemotePath $remoteKl -LocalPath $localKl
    $text = [System.IO.File]::ReadAllText($localKl) -replace "`r`n", "`n" -replace "`r", "`n"
    $before = ($text -split "`n" | Where-Object { $_ -match '^\s*key\s+139\b' }) -join ' | '
    $updated = [regex]::Replace($text, '(?m)^(\s*key\s+139\s+)MENU(\s+.*)$', '${1}APP_SWITCH${2}')
    $after = ($updated -split "`n" | Where-Object { $_ -match '^\s*key\s+139\b' }) -join ' | '
    if ($before -ne $after) {
        Write-UnixFile -Path $localKl -Content $updated
        Push-GuestFile -Serial $serial -LocalPath $localKl -RemotePath $remoteKl -Mode '0644' -Owner 'root:root'
        Write-Output "[Module D] Updated ${remoteKl}: '$before' -> '$after'"
    } else {
        Write-Output "[Module D] Already patched ${remoteKl}: '$after'"
    }
    Remove-Item -Path $localKl -Force -ErrorAction SilentlyContinue
}

Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[Module D] Cold rebooting $AvdName to verify key 139 -> APP_SWITCH..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 8 -ForceRestart
    $q139 = ((Invoke-GuestSh $serial 'cat /system/usr/keylayout/qwerty.kl') -split "`n" | Where-Object { $_ -match '^\s*key\s+139\b' }) -join ' | '
    $g139 = ((Invoke-GuestSh $serial 'cat /system/usr/keylayout/Generic.kl') -split "`n" | Where-Object { $_ -match '^\s*key\s+139\b' }) -join ' | '
    Write-Output "[Module D] Keylayout check:`n  qwerty.kl: $q139`n  Generic.kl: $g139"

    # Unlock Keyguard via input keyevent 82 (same method bench_rom.ps1 uses).
    $null = Invoke-GuestSh $serial 'input keyevent 82'
    Start-Sleep -Seconds 2
    $lockState = ((Invoke-GuestSh $serial 'dumpsys window policy') -split "`n" | Where-Object { $_ -match 'mShowingLockscreen|isStatusBarKeyguard' }) -join "`n"
    Write-Output "[Module D] Post-unlock state:`n$lockState"

    # Launch Settings so Recents opens over an active app.
    $null = Invoke-GuestSh $serial 'am start -W -n com.android.settings/.Settings'
    Start-Sleep -Seconds 2
    $beforeFocus = ((Invoke-GuestSh $serial 'dumpsys window windows') -split "`n" | Where-Object { $_ -match 'mCurrentFocus|mFocusedApp' }) -join "`n"
    Write-Output "[Module D] Focus before left bezel press:`n$beforeFocus"

    # Send physical Left bezel button (KEY_MENU = Linux 139) via QEMU console.
    $res = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_MENU:1 EV_SYN:0:0')
    Start-Sleep -Milliseconds 80
    $res2 = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_MENU:0 EV_SYN:0:0')
    Write-Output "[Module D] QEMU console: $($res -join '; ') | $($res2 -join '; ')"
    Start-Sleep -Seconds 2

    $afterFocus = ((Invoke-GuestSh $serial 'dumpsys window windows') -split "`n" | Where-Object { $_ -match 'mCurrentFocus|mFocusedApp' }) -join "`n"
    $afterAct = ((Invoke-GuestSh $serial 'dumpsys activity activities') -split "`n" | Where-Object { $_ -match 'mFocusedActivity|mResumedActivity|Recents' } | Select-Object -First 10) -join "`n"
    Write-Output "[Module D] Focus after left bezel press:`n$afterFocus`n$afterAct"

    # Capture screenshot of Recent Apps UI.
    $shotDir = Join-Path $script:M33ArtifactsDir 'screenshots'
    New-Item -ItemType Directory -Force -Path $shotDir | Out-Null
    $localPng = Join-Path $shotDir 'm3_3_recents.png'
    $null = Invoke-GuestSh $serial 'screencap -p /sdcard/m3_3_recents.png'
    Pull-GuestFile -Serial $serial -RemotePath '/sdcard/m3_3_recents.png' -LocalPath $localPng
    $null = Invoke-GuestSh $serial 'rm -f /sdcard/m3_3_recents.png'
    $pngLen = (Get-Item $localPng).Length
    Write-Output "[Module D] Saved screenshot: $localPng ($pngLen bytes)"

    # Return to Settings and verify long-press Home behaves cleanly.
    $null = Invoke-GuestSh $serial 'am start -W -n com.android.settings/.Settings'
    Start-Sleep -Seconds 1
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:1 EV_SYN:0:0')
    Start-Sleep -Milliseconds 900
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:0 EV_SYN:0:0')
    Start-Sleep -Seconds 2
    $afterLongHome = ((Invoke-GuestSh $serial 'dumpsys window windows') -split "`n" | Where-Object { $_ -match 'mCurrentFocus|mFocusedApp' }) -join "`n"
    Write-Output "[Module D] Focus after long-press Home:`n$afterLongHome"
}
