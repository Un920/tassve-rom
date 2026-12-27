[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot,
    [switch]$KeepWork
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_4b.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$tsBase = Get-M34bBackupPath -RemotePath '/system/priv-app/TeleService.apk'
$stBase = Get-M34bBackupPath -RemotePath '/system/priv-app/Settings.apk'
if (-not (Test-Path $tsBase)) { throw "Missing backup: $tsBase" }
if (-not (Test-Path $stBase)) { throw "Missing backup: $stBase" }

$tsWork = Ensure-M34bWorkDir -SubDir 'ts_build'
$stWork = Ensure-M34bWorkDir -SubDir 'st_build'
$tsResDir = Join-Path $tsWork 'res_dec'
$stResDir = Join-Path $stWork 'res_dec'
$tsResApk = Join-Path $tsWork 'res_rebuilt.apk'
$stResApk = Join-Path $stWork 'res_rebuilt.apk'
$tsOutApk = Join-Path $tsWork 'TeleService.apk'
$stOutApk = Join-Path $stWork 'Settings.apk'

Write-Output "[TeleService] Decoding resources..."
Expand-ApkWithApktool -ApkPath $tsBase -OutDir $tsResDir -NoSources

# 1. Strip ALL 4G/LTE/CDMA/EvDo/Global options from TeleService res/values/arrays.xml
$arraysPath = Join-Path $tsResDir 'res\values\arrays.xml'
$arrays = ([System.IO.File]::ReadAllText($arraysPath)) -replace "`r`n", "`n"

$replacements = @(
    @{
        old = @'
    <string-array name="preferred_network_mode_choices">
        <item>LTE / WCDMA</item>
        <item>LTE</item>
        <item>Global</item>
        <item>GSM/WCDMA/LTE</item>
        <item>CDMA + LTE/EvDo</item>
        <item>CDMA/EvDo/GSM/WCDMA</item>
        <item>EvDo only</item>
        <item>CDMA w/o EvDo</item>
        <item>CDMA/EvDo auto</item>
        <item>GSM/WCDMA auto</item>
        <item>WCDMA only</item>
        <item>GSM only</item>
        <item>GSM/WCDMA preferred</item>
    </string-array>
    <string-array name="preferred_network_mode_values">
        <item>12</item>
        <item>11</item>
        <item>10</item>
        <item>9</item>
        <item>8</item>
        <item>7</item>
        <item>6</item>
        <item>5</item>
        <item>4</item>
        <item>3</item>
        <item>2</item>
        <item>1</item>
        <item>0</item>
    </string-array>
'@
        new = @'
    <string-array name="preferred_network_mode_choices">
        <item>WCDMA only</item>
        <item>GSM only</item>
        <item>GSM/WCDMA preferred</item>
    </string-array>
    <string-array name="preferred_network_mode_values">
        <item>2</item>
        <item>1</item>
        <item>0</item>
    </string-array>
'@
    },
    @{
        old = @'
    <string-array name="enabled_networks_except_gsm_choices">
        <item>@string/network_lte</item>
        <item>@string/network_3G</item>
    </string-array>
    <string-array name="enabled_networks_except_gsm_4g_choices">
        <item>@string/network_4G</item>
        <item>@string/network_3G</item>
    </string-array>
    <string-array name="enabled_networks_except_gsm_values">
        <item>9</item>
        <item>0</item>
    </string-array>
'@
        new = @'
    <string-array name="enabled_networks_except_gsm_choices">
        <item>@string/network_3G</item>
    </string-array>
    <string-array name="enabled_networks_except_gsm_4g_choices">
        <item>@string/network_3G</item>
    </string-array>
    <string-array name="enabled_networks_except_gsm_values">
        <item>0</item>
    </string-array>
'@
    },
    @{
        old = @'
    <string-array name="enabled_networks_choices">
        <item>@string/network_lte</item>
        <item>@string/network_3G</item>
        <item>@string/network_2G</item>
    </string-array>
    <string-array name="enabled_networks_4g_choices">
        <item>@string/network_4G</item>
        <item>@string/network_3G</item>
        <item>@string/network_2G</item>
    </string-array>
    <string-array name="enabled_networks_values">
        <item>9</item>
        <item>0</item>
        <item>1</item>
    </string-array>
'@
        new = @'
    <string-array name="enabled_networks_choices">
        <item>@string/network_3G</item>
        <item>@string/network_2G</item>
    </string-array>
    <string-array name="enabled_networks_4g_choices">
        <item>@string/network_3G</item>
        <item>@string/network_2G</item>
    </string-array>
    <string-array name="enabled_networks_values">
        <item>0</item>
        <item>1</item>
    </string-array>
'@
    },
    @{
        old = @'
    <string-array name="enabled_networks_cdma_choices">
        <item>@string/network_lte</item>
        <item>@string/network_3G</item>
        <item>@string/network_1x</item>
        <item>@string/network_global</item>
    </string-array>
    <string-array name="enabled_networks_cdma_values">
        <item>8</item>
        <item>4</item>
        <item>5</item>
        <item>10</item>
    </string-array>
'@
        new = @'
    <string-array name="enabled_networks_cdma_choices">
        <item>@string/network_3G</item>
        <item>@string/network_1x</item>
    </string-array>
    <string-array name="enabled_networks_cdma_values">
        <item>4</item>
        <item>5</item>
    </string-array>
'@
    }
)

foreach ($r in $replacements) {
    $oldNorm = ($r.old -replace "`r`n", "`n")
    $newNorm = ($r.new -replace "`r`n", "`n")
    if ($arrays -notlike "*$oldNorm*") {
        throw "Context mismatch in TeleService res/values/arrays.xml"
    }
    $arrays = $arrays.Replace($oldNorm, $newNorm)
}
Write-UnixFile -Path $arraysPath -Content $arrays
Write-Output "  [Patched] TeleService res/values/arrays.xml (all 4G/LTE/CDMA-LTE modes stripped)"

Write-Output "[TeleService] Rebuilding resources & repacking..."
Build-ApkWithApktool -DecodedDir $tsResDir -OutApk $tsResApk
Repack-ApkPreservingOriginal -BaseApk $tsBase -NewResourcesApk $tsResApk -OutApk $tsOutApk

Write-Output "[Settings] Decoding resources..."
Expand-ApkWithApktool -ApkPath $stBase -OutDir $stResDir -NoSources

# 2. Remove dead Printing header from Settings res/xml/settings_headers.xml
$hdrPath = Join-Path $stResDir 'res\xml\settings_headers.xml'
$hdr = ([System.IO.File]::ReadAllText($hdrPath)) -replace "`r`n", "`n"
$oldPrint = "    <header android:icon=`"@android:drawable/ic_print`" android:id=`"@id/print_settings`" android:title=`"@string/print_settings`" android:fragment=`"com.android.settings.print.PrintSettingsFragment`" />`n"
if ($hdr -notlike "*$oldPrint*") {
    throw "Context mismatch in Settings res/xml/settings_headers.xml (print_settings)"
}
$hdr = $hdr.Replace($oldPrint, '')
Write-UnixFile -Path $hdrPath -Content $hdr
Write-Output "  [Patched] Settings res/xml/settings_headers.xml (removed dead Printing header)"

Write-Output "[Settings] Rebuilding resources & repacking..."
Build-ApkWithApktool -DecodedDir $stResDir -OutApk $stResApk
Repack-ApkPreservingOriginal -BaseApk $stBase -NewResourcesApk $stResApk -OutApk $stOutApk

# 3. Deploy APKs + add delimited telephony props in /system/build.prop
$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $tsOutApk -RemotePath '/system/priv-app/TeleService.apk' -Mode '0644' -Owner 'root:root'
Push-GuestFile -Serial $serial -LocalPath $stOutApk -RemotePath '/system/priv-app/Settings.apk' -Mode '0644' -Owner 'root:root'
$dcTs = Get-DalvikCachePatternForApk -RemotePath '/system/priv-app/TeleService.apk'
$dcSt = Get-DalvikCachePatternForApk -RemotePath '/system/priv-app/Settings.apk'
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dcTs' '$dcSt'"

# Update /system/build.prop idempotently
$localProp = Join-Path $tsWork 'build.prop'
Pull-GuestFile -Serial $serial -RemotePath '/system/build.prop' -LocalPath $localProp
$propTxt = ([System.IO.File]::ReadAllText($localProp)) -replace "`r`n", "`n"
$propTxt = [regex]::Replace($propTxt, "(?s)\n?# >>> TASSVE_M3_4B_TELEPHONY_BEGIN.*?# <<< TASSVE_M3_4B_TELEPHONY_END\n?", "")
$block = @"

# >>> TASSVE_M3_4B_TELEPHONY_BEGIN
ro.telephony.default_network=0
telephony.lteOnGsmDevice=0
telephony.lteOnCdmaDevice=0
# <<< TASSVE_M3_4B_TELEPHONY_END
"@ -replace "`r`n", "`n"
Write-UnixFile -Path $localProp -Content ($propTxt.TrimEnd() + $block + "`n")
Push-GuestFile -Serial $serial -LocalPath $localProp -RemotePath '/system/build.prop' -Mode '0644' -Owner 'root:root'
Write-Output "  [Patched] /system/build.prop (ro.telephony.default_network=0, telephony.lteOnGsmDevice=0)"

Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[TeleService+Settings] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $health = Test-M34bBootHealth -Serial $serial
    $health | Out-Null
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2

    Write-Output "=== 3-Run Settings Cold Launch (After) ==="
    $times = @()
    for ($i = 1; $i -le 3; $i++) {
        $null = Invoke-GuestSh -Serial $serial -Cmd 'am force-stop com.android.settings'
        Start-Sleep -Seconds 1
        $out = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -n com.android.settings/.Settings'
        $t = if ($out -match '(?m)^TotalTime:\s*(\d+)') { [int]$Matches[1] } else { -1 }
        $times += $t
        Start-Sleep -Seconds 1
    }
    $avg = [math]::Round(($times | Measure-Object -Average).Average, 0)
    Write-Output ("  Settings runs=[{0}] avg={1} ms" -f ($times -join ', '), $avg)

    Write-Output "=== Settings & Phone Meminfo ==="
    (Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo com.android.settings') -split "`n" | Where-Object { $_ -match 'Native Heap|Dalvik Heap|TOTAL |Views:' } | ForEach-Object { Write-Output "  Settings: $_" }
    (Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo com.android.phone') -split "`n" | Where-Object { $_ -match 'Native Heap|Dalvik Heap|TOTAL |Local Binders:' } | ForEach-Object { Write-Output "  Phone:    $_" }

    # Screenshots of Settings top and bottom (verify Printing gone)
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_settings_main.png'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input swipe 120 280 120 40 300'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input swipe 120 280 120 40 300'
    Start-Sleep -Seconds 1
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_settings_bottom.png'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_setb.xml'
    $sb = Invoke-GuestSh -Serial $serial -Cmd 'cat /sdcard/ui_setb.xml'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'rm -f /sdcard/ui_setb.xml'
    Write-Output "  Printing visible: $($sb -match 'Printing')"

    # Mobile networks -> Preferred network type verification
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -n com.android.phone/.MobileNetworkSettings'
    Start-Sleep -Seconds 2
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_mobile_networks.png'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 90 190'
    Start-Sleep -Seconds 1
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_preferred_net.png'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_prefb.xml'
    $pb = Invoke-GuestSh -Serial $serial -Cmd 'cat /sdcard/ui_prefb.xml'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'rm -f /sdcard/ui_prefb.xml'
    Write-Output "=== Preferred network type dialog (After) ==="
    [regex]::Matches($pb, 'text="([^"]+)"') | ForEach-Object { Write-Output "  $($_.Groups[1].Value)" }

    # Tap 2G and verify preferred_network_mode updates to 1, then restore 3G (0)
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 195'
    Start-Sleep -Seconds 1
    $mode2g = (Invoke-GuestSh -Serial $serial -Cmd 'settings get global preferred_network_mode').Trim()
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 90 190'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 155'
    Start-Sleep -Seconds 1
    $mode3g = (Invoke-GuestSh -Serial $serial -Cmd 'settings get global preferred_network_mode').Trim()
    Write-Output "  Mode switch test: 2G->$mode2g  3G->$mode3g"
    Write-Output ("  Props: default_net={0} lteOnGsm={1} lteOnCdma={2}" -f `
        (Invoke-GuestSh -Serial $serial -Cmd 'getprop ro.telephony.default_network').Trim(), `
        (Invoke-GuestSh -Serial $serial -Cmd 'getprop telephony.lteOnGsmDevice').Trim(), `
        (Invoke-GuestSh -Serial $serial -Cmd 'getprop telephony.lteOnCdmaDevice').Trim())
}

if (-not $KeepWork) {
    Remove-M34bWorkSubdir -SubDir 'ts_build'
    Remove-M34bWorkSubdir -SubDir 'st_build'
    Remove-M34bWorkSubdir -SubDir 'ts_smali'
    Remove-M34bWorkSubdir -SubDir 'ts_res'
    Remove-M34bWorkSubdir -SubDir 'st_smali'
    Remove-M34bWorkSubdir -SubDir 'st_res'
}
Write-Output "[TeleService+Settings] DONE"
