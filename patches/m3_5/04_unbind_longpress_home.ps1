[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot,
    [switch]$KeepWork
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "=== Module D: Unbind Long-Press Home ($serial) ==="

$fwRemote = '/system/framework/framework-res.apk'
$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $fwRemote -Mode '0644' -Owner 'root:root'

$work = Ensure-M35WorkDir -SubDir 'fw_longpress'
$baseFw = Join-Path $work 'base.apk'
$outFw = Join-Path $work 'framework-res.apk'
$patchPy = Join-Path $PSScriptRoot 'patch_arsc_values.py'

Pull-GuestFile -Serial $serial -RemotePath $fwRemote -LocalPath $baseFw
Write-Output "  [Patch] config_longPressOnHomeBehavior (0x010e0028): 1 -> 0"
$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
try {
    $out = (& python $patchPy $baseFw $outFw '0x010e0028:0x10:1:0' 2>&1 | Out-String).Trim()
    $rc = $LASTEXITCODE
} finally {
    $ErrorActionPreference = $prev
}
Write-Output $out
if ($rc -ne 0 -or $out -notmatch 'ARSC_PATCH_OK') {
    throw "patch_arsc_values.py failed: $out"
}

Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $outFw -RemotePath $fwRemote -Mode '0644' -Owner 'root:root'
Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[Module D] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 12 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial

    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2

    # 1. Open Settings -> short-tap Home -> verify Launcher
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -n com.android.settings/.Settings'
    Start-Sleep -Seconds 2
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:1 EV_SYN:0:0')
    Start-Sleep -Milliseconds 120
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:0 EV_SYN:0:0')
    Start-Sleep -Seconds 2
    $fShort = ((Invoke-GuestSh -Serial $serial -Cmd 'dumpsys window windows') -split "`n" | Where-Object { $_ -match 'mCurrentFocus=' } | Select-Object -First 1).Trim()
    Write-Output "  [Test 1] Short Home from Settings => $fShort"

    # 2. Long-press Home from Settings -> verify Recents does NOT open
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -n com.android.settings/.Settings'
    Start-Sleep -Seconds 2
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:1 EV_SYN:0:0')
    Start-Sleep -Milliseconds 1200
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:0 EV_SYN:0:0')
    Start-Sleep -Seconds 2
    $fLongSet = ((Invoke-GuestSh -Serial $serial -Cmd 'dumpsys window windows') -split "`n" | Where-Object { $_ -match 'mCurrentFocus=' } | Select-Object -First 1).Trim()
    Write-Output "  [Test 2] Long-press Home from Settings => $fLongSet"

    # 3. Long-press Home from Launcher -> verify Recents does NOT open
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 1
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:1 EV_SYN:0:0')
    Start-Sleep -Milliseconds 1200
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_HOME:0 EV_SYN:0:0')
    Start-Sleep -Seconds 2
    $fLongHome = ((Invoke-GuestSh -Serial $serial -Cmd 'dumpsys window windows') -split "`n" | Where-Object { $_ -match 'mCurrentFocus=' } | Select-Object -First 1).Trim()
    Write-Output "  [Test 3] Long-press Home from Launcher => $fLongHome"

    # 4. Left physical key 139 -> verify Recents DOES open
    $null = Send-QemuConsoleCommands -Port $Port -Commands @(
        'event send EV_KEY:KEY_MENU:1 EV_SYN:0:0',
        'event send EV_KEY:KEY_MENU:0 EV_SYN:0:0'
    )
    Start-Sleep -Seconds 2
    $fKey139 = ((Invoke-GuestSh -Serial $serial -Cmd 'dumpsys window windows') -split "`n" | Where-Object { $_ -match 'mCurrentFocus=' } | Select-Object -First 1).Trim()
    Write-Output "  [Test 4] Left Key 139 => $fKey139"
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
}

if (-not $KeepWork) {
    Remove-M35WorkSubdir -SubDir 'fw_longpress'
}
Write-Output "[Module D] DONE"
