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
Write-Output "=== Module E: Purge Unsupported Hardware Features, Dead Settings & A11y Clutter ($serial) ==="

$fwRemote = '/system/framework/framework-res.apk'
$stRemote = '/system/priv-app/Settings.apk'
$jzRemote = '/system/etc/permissions/android.hardware.touchscreen.multitouch.jazzhand.xml'
$camRemote = '/system/etc/permissions/android.hardware.camera.autofocus.xml'

$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $fwRemote -Mode '0644' -Owner 'root:root'
$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $stRemote -Mode '0644' -Owner 'root:root'
$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $jzRemote -Mode '0644' -Owner 'root:root'
$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $camRemote -Mode '0644' -Owner 'root:root'

$work = Ensure-M35WorkDir -SubDir 'settings_e'
$fwIn = Join-Path $work 'fw_base.apk'
$fwOut = Join-Path $work 'framework-res.apk'
$stIn = Join-Path $work 'st_base.apk'
$stResDir = Join-Path $work 'st_res_dec'
$stResApk = Join-Path $work 'st_res_rebuilt.apk'
$stSmaliDir = Join-Path $work 'st_smali'
$stDex = Join-Path $work 'classes.dex'
$stOut = Join-Path $work 'Settings.apk'
$jzLocal = Join-Path $work 'jazzhand.xml'
$camLocal = Join-Path $work 'camera_af.xml'
$patchPy = Join-Path $PSScriptRoot 'patch_arsc_values.py'

# 1. Patch live framework-res.apk: disable Daydream (config_dreamsSupported=0x01110048, config_dreamsEnabledByDefault=0x01110049)
Pull-GuestFile -Serial $serial -RemotePath $fwRemote -LocalPath $fwIn
Write-Output "  [Patch] framework-res.apk: config_dreamsSupported=false, config_dreamsEnabledByDefault=false"
$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
try {
    $out = (& python $patchPy $fwIn $fwOut '0x01110048:0x12:0xffffffff:0' '0x01110049:0x12:0xffffffff:0' 2>&1 | Out-String).Trim()
    $rc = $LASTEXITCODE
} finally {
    $ErrorActionPreference = $prev
}
Write-Output $out
if ($rc -ne 0 -or $out -notmatch 'ARSC_PATCH_OK') {
    throw "patch_arsc_values.py failed on framework-res.apk: $out"
}

# 2. Trim unsupported hardware features from permission XMLs
Pull-GuestFile -Serial $serial -RemotePath $jzRemote -LocalPath $jzLocal
$jzTxt = ([System.IO.File]::ReadAllText($jzLocal)) -replace "`r`n", "`n"
$jzLine = '    <feature name="android.hardware.touchscreen.multitouch.jazzhand" />'
if ($jzTxt -like "*$jzLine*") {
    $jzTxt = $jzTxt.Replace("$jzLine`n", '')
    Write-UnixFile -Path $jzLocal -Content $jzTxt
    Write-Output "  [Patched] Removed android.hardware.touchscreen.multitouch.jazzhand feature"
}

Pull-GuestFile -Serial $serial -RemotePath $camRemote -LocalPath $camLocal
$camTxt = ([System.IO.File]::ReadAllText($camLocal)) -replace "`r`n", "`n"
$camLine = '    <feature name="android.hardware.camera.autofocus" />'
if ($camTxt -like "*$camLine*") {
    $camTxt = $camTxt.Replace("$camLine`n", '')
    Write-UnixFile -Path $camLocal -Content $camTxt
    Write-Output "  [Patched] Removed android.hardware.camera.autofocus feature"
}

# 3. Pull live Settings.apk (preserves M3.4b PrintSettings removal)
Pull-GuestFile -Serial $serial -RemotePath $stRemote -LocalPath $stIn

# Ensure apktool framework cache exists
$fwCacheDir = Join-Path $script:M34bWorkDir 'fw_cache'
if (-not (Test-Path (Join-Path $fwCacheDir '1.apk'))) {
    New-Item -ItemType Directory -Force -Path $fwCacheDir | Out-Null
    $null = & java -jar $script:M34bApktoolJar if $fwOut -p $fwCacheDir 2>&1
}

Write-Output "  [Decode] Decoding Settings.apk resources..."
Expand-ApkWithApktool -ApkPath $stIn -OutDir $stResDir -NoSources

# Remove Cast screen (wifi_display) and Daydream (screensaver) from display_settings.xml.
# Keep notification_pulse in XML so DisplaySettings.onCreate() removes it cleanly via config_intrusiveNotificationLed=false.
$dispPath = Join-Path $stResDir 'res\xml\display_settings.xml'
$dispTxt = ([System.IO.File]::ReadAllText($dispPath)) -replace "`r`n", "`n"
$oldWfd = '    <PreferenceScreen android:title="@string/wifi_display_settings_title" android:key="wifi_display" android:fragment="com.android.settings.wfd.WifiDisplaySettings" />'
$oldDream = '    <PreferenceScreen android:title="@string/screensaver_settings_title" android:key="screensaver" android:fragment="com.android.settings.DreamSettings" />'
if ($dispTxt -notlike "*$oldWfd*" -or $dispTxt -notlike "*$oldDream*") {
    throw "Context mismatch in Settings res/xml/display_settings.xml"
}
$dispTxt = $dispTxt.Replace("$oldWfd`n", '').Replace("$oldDream`n", '')
Write-UnixFile -Path $dispPath -Content $dispTxt
Write-Output "  [Patched] Settings res/xml/display_settings.xml (removed Cast screen + Daydream)"

# 4. Disassemble Settings.apk classes.dex to prune Accessibility clutter NPE-free
Write-Output "  [Baksmali] Disassembling Settings.apk classes.dex..."
Expand-DexWithBaksmali -ArchivePath $stIn -OutDir $stSmaliDir

$a11yPath = Join-Path $stSmaliDir 'com\android\settings\accessibility\AccessibilitySettings.smali'
$a11yTxt = ([System.IO.File]::ReadAllText($a11yPath)) -replace "`r`n", "`n"
$oldA11yEnd = @'
    :cond_e3
    iget-object v6, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mSystemsCategory:Landroid/preference/PreferenceCategory;

    iget-object v7, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mGlobalGesturePreferenceScreen:Landroid/preference/PreferenceScreen;

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    .line 390
    :cond_ea
    return-void
'@ -replace "`r`n", "`n"

$newA11yEnd = @'
    :cond_e3
    iget-object v6, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mSystemsCategory:Landroid/preference/PreferenceCategory;

    iget-object v7, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mGlobalGesturePreferenceScreen:Landroid/preference/PreferenceScreen;

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    .line 390
    :cond_ea
    # TASSVE_M3_5: prune Accessibility clutter cleanly while keeping fields non-null (zero NPEs)
    iget-object v6, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mSystemsCategory:Landroid/preference/PreferenceCategory;

    if-eqz v6, :cond_tassve_a11y_done

    iget-object v7, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mCaptioningPreferenceScreen:Landroid/preference/PreferenceScreen;

    if-eqz v7, :cond_tassve_skip_cap

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    :cond_tassve_skip_cap
    iget-object v7, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mDisplayMagnificationPreferenceScreen:Landroid/preference/PreferenceScreen;

    if-eqz v7, :cond_tassve_skip_mag

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    :cond_tassve_skip_mag
    iget-object v7, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mToggleSpeakPasswordPreference:Landroid/preference/CheckBoxPreference;

    if-eqz v7, :cond_tassve_skip_spk

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    :cond_tassve_skip_spk
    iget-object v7, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mGlobalGesturePreferenceScreen:Landroid/preference/PreferenceScreen;

    if-eqz v7, :cond_tassve_skip_glb

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    :cond_tassve_skip_glb
    iget-object v7, p0, Lcom/android/settings/accessibility/AccessibilitySettings;->mSelectLongPressTimeoutPreference:Landroid/preference/ListPreference;

    if-eqz v7, :cond_tassve_skip_lpt

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    :cond_tassve_skip_lpt
    const-string v7, "tts_settings_preference"

    invoke-virtual {p0, v7}, Lcom/android/settings/accessibility/AccessibilitySettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;

    move-result-object v7

    if-eqz v7, :cond_tassve_a11y_done

    invoke-virtual {v6, v7}, Landroid/preference/PreferenceCategory;->removePreference(Landroid/preference/Preference;)Z

    :cond_tassve_a11y_done
    return-void
'@ -replace "`r`n", "`n"

if ($a11yTxt -notlike "*$oldA11yEnd*") {
    throw "Context mismatch in AccessibilitySettings.initializeAllPreferences()"
}
$a11yTxt = $a11yTxt.Replace($oldA11yEnd, $newA11yEnd)
Write-UnixFile -Path $a11yPath -Content $a11yTxt
Write-Output "  [Patched] AccessibilitySettings.smali (pruned Captions, Magnification, Speak passwords, Shortcut, Touch&hold, TTS)"

# Also hide dead carrier stub 'manage_mobile_plan' in WirelessSettings.smali
$wlPath = Join-Path $stSmaliDir 'com\android\settings\WirelessSettings.smali'
$wlTxt = ([System.IO.File]::ReadAllText($wlPath)) -replace "`r`n", "`n"
$oldPlan = @'
    .local v7, "isMobilePlanEnabled":Z
    if-nez v7, :cond_1f8
'@ -replace "`r`n", "`n"
$newPlan = @'
    .local v7, "isMobilePlanEnabled":Z
    # TASSVE_M3_5: hide dead carrier Mobile plan stub on GT-S5570I
    const/4 v7, 0x0

    if-nez v7, :cond_1f8
'@ -replace "`r`n", "`n"
if ($wlTxt -like "*$oldPlan*") {
    $wlTxt = $wlTxt.Replace($oldPlan, $newPlan)
    Write-UnixFile -Path $wlPath -Content $wlTxt
    Write-Output "  [Patched] WirelessSettings.smali (hidden dead Mobile plan stub)"
}

Write-Output "  [Build] Rebuilding Settings classes.dex, resources, and repacking..."
Build-DexWithSmali -SmaliDir $stSmaliDir -OutDex $stDex
Build-ApkWithApktool -DecodedDir $stResDir -OutApk $stResApk
Repack-ApkPreservingOriginal -BaseApk $stIn -NewDex $stDex -NewResourcesApk $stResApk -OutApk $stOut

Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $fwOut -RemotePath $fwRemote -Mode '0644' -Owner 'root:root'
Push-GuestFile -Serial $serial -LocalPath $stOut -RemotePath $stRemote -Mode '0644' -Owner 'root:root'
Push-GuestFile -Serial $serial -LocalPath $jzLocal -RemotePath $jzRemote -Mode '0644' -Owner 'root:root'
Push-GuestFile -Serial $serial -LocalPath $camLocal -RemotePath $camRemote -Mode '0644' -Owner 'root:root'
$dcSt = Get-DalvikCachePatternForApk -RemotePath $stRemote
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dcSt'"
Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[Module E] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2

    # Verify Display
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -a android.settings.DISPLAY_SETTINGS'
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_e_display.png'
    $dispXml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_e_d.xml >/dev/null && cat /sdcard/ui_e_d.xml && rm -f /sdcard/ui_e_d.xml'
    Write-Output ("  Display items: " + (([regex]::Matches($dispXml, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '))
    Write-Output ("  Cast screen visible: " + ($dispXml -match 'Cast screen'))
    Write-Output ("  Daydream visible:    " + ($dispXml -match 'Daydream'))

    # Verify Wireless & networks (More)
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -a android.settings.WIRELESS_SETTINGS'
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_e_wireless.png'
    $wlXml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_e_w.xml >/dev/null && cat /sdcard/ui_e_w.xml && rm -f /sdcard/ui_e_w.xml'
    Write-Output ("  Wireless items: " + (([regex]::Matches($wlXml, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '))

    # Verify Accessibility
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -a android.settings.ACCESSIBILITY_SETTINGS'
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_e_a11y.png'
    $a11yXml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_e_a.xml >/dev/null && cat /sdcard/ui_e_a.xml && rm -f /sdcard/ui_e_a.xml'
    Write-Output ("  A11y items: " + (([regex]::Matches($a11yXml, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '))

    # Verify kept toggles (Large text + Auto-rotate) work cleanly
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 130'
    Start-Sleep -Milliseconds 500
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 130'
    Start-Sleep -Milliseconds 500
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    $null = Test-M35BootHealth -Serial $serial
}

if (-not $KeepWork) {
    Remove-M35WorkSubdir -SubDir 'settings_e'
}
Write-Output "[Module E] DONE"
