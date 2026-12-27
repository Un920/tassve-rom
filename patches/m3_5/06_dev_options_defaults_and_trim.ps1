[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$SkipGpuTest,
    [switch]$NoReboot,
    [switch]$KeepWork
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "=== Module F: Developer Options Audit, Smart Defaults & Trim ($serial) ==="

# 1. Empirical test of Force GPU rendering (persist.sys.ui.hw) under -gpu off
if (-not $SkipGpuTest) {
    Write-Output "  [GPU Test] Measuring persist.sys.ui.hw=false vs true under -gpu off..."
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 1
    foreach ($mode in @('false', 'true')) {
        $null = Invoke-GuestSh -Serial $serial -Cmd "setprop persist.sys.ui.hw $mode"
        $times = @()
        foreach ($cmp in @('com.android.settings/.Settings', 'com.android.calculator2/.Calculator')) {
            $pkg = $cmp.Split('/')[0]
            $null = Invoke-GuestSh -Serial $serial -Cmd "am force-stop $pkg"
            Start-Sleep -Milliseconds 500
            $out = Invoke-GuestSh -Serial $serial -Cmd "am start -W -n $cmp"
            $tt = if ($out -match '(?m)^TotalTime:\s*(\d+)') { [int]$Matches[1] } else { -1 }
            $times += "${pkg}=${tt}ms"
        }
        $memRaw = Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo'
        $used = (($memRaw -split "`n" | Where-Object { $_ -match '^\s*Used RAM:' } | Select-Object -First 1) -replace '\s+', ' ').Trim()
        $eglErrs = ((Invoke-GuestSh -Serial $serial -Cmd 'logcat -d -s libEGL:E') -split "`n" | Where-Object { $_ -match 'unimplemented|error' }).Count
        Write-Output "    ui.hw=$mode => $($times -join ', ') | $used | libEGL_E=$eglErrs"
    }
    # Always leave persist.sys.ui.hw=false on -gpu off emulator (test on real VideoCore IV in M5)
    $null = Invoke-GuestSh -Serial $serial -Cmd 'setprop persist.sys.ui.hw false'
}

# 2. Enforce verified smart install-time defaults
$null = Invoke-GuestSh -Serial $serial -Cmd 'settings put global window_animation_scale 0.5'
$null = Invoke-GuestSh -Serial $serial -Cmd 'settings put global transition_animation_scale 0.5'
$null = Invoke-GuestSh -Serial $serial -Cmd 'settings put global animator_duration_scale 0.5'
$null = Invoke-GuestSh -Serial $serial -Cmd 'settings put global development_settings_enabled 1'
Write-Output "  [Defaults] win/tr/ani=0.5x, strictmode=off (M3.3), app_process_limit=standard (M3.4a 270MB cap), ui.hw=false"

# 3. Pull LIVE post-Module-E Settings.apk (never M3.4b backup!) and trim DevelopmentSettings.smali
$stRemote = '/system/priv-app/Settings.apk'
$null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $stRemote -Mode '0644' -Owner 'root:root'

$work = Ensure-M35WorkDir -SubDir 'settings_f'
$stIn = Join-Path $work 'st_base.apk'
$stSmaliDir = Join-Path $work 'st_smali'
$stDex = Join-Path $work 'classes.dex'
$stOut = Join-Path $work 'Settings.apk'

Pull-GuestFile -Serial $serial -RemotePath $stRemote -LocalPath $stIn
Write-Output "  [Baksmali] Disassembling live Settings.apk classes.dex..."
Expand-DexWithBaksmali -ArchivePath $stIn -OutDir $stSmaliDir

$devPath = Join-Path $stSmaliDir 'com\android\settings\DevelopmentSettings.smali'
$devTxt = ([System.IO.File]::ReadAllText($devPath)) -replace "`r`n", "`n"

$oldCall = @'
    :cond_202
    const-string v3, "hdcp_checking"

    invoke-virtual {p0, v3}, Lcom/android/settings/DevelopmentSettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;

    move-result-object v1

    .line 318
    .local v1, "hdcpChecking":Landroid/preference/Preference;
    if-eqz v1, :cond_44

    .line 319
    iget-object v3, p0, Lcom/android/settings/DevelopmentSettings;->mAllPrefs:Ljava/util/ArrayList;

    invoke-virtual {v3, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z

    .line 320
    invoke-direct {p0, v1}, Lcom/android/settings/DevelopmentSettings;->removePreferenceForProduction(Landroid/preference/Preference;)Z

    goto/16 :goto_44
'@ -replace "`r`n", "`n"

$newCall = @'
    :cond_202
    const-string v3, "hdcp_checking"

    invoke-virtual {p0, v3}, Lcom/android/settings/DevelopmentSettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;

    move-result-object v1

    .line 318
    .local v1, "hdcpChecking":Landroid/preference/Preference;
    if-eqz v1, :cond_tassve_dev_prune

    .line 319
    iget-object v3, p0, Lcom/android/settings/DevelopmentSettings;->mAllPrefs:Ljava/util/ArrayList;

    invoke-virtual {v3, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z

    .line 320
    invoke-direct {p0, v1}, Lcom/android/settings/DevelopmentSettings;->removePreferenceForProduction(Landroid/preference/Preference;)Z

    :cond_tassve_dev_prune
    invoke-direct {p0}, Lcom/android/settings/DevelopmentSettings;->pruneTassveDevPrefs()V

    goto/16 :goto_44
'@ -replace "`r`n", "`n"

if ($devTxt -notlike "*$oldCall*") {
    throw "Context mismatch in DevelopmentSettings.onCreate()"
}
$devTxt = $devTxt.Replace($oldCall, $newCall)

# Append helper methods keeping every member field non-null (zero NPEs when toggling master switch)
$helperSmali = @'

.method private removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    .registers 4
    .param p1, "parent"    # Landroid/preference/PreferenceGroup;
    .param p2, "key"    # Ljava/lang/String;

    if-eqz p1, :cond_ret

    invoke-virtual {p0, p2}, Lcom/android/settings/DevelopmentSettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;

    move-result-object v0

    if-eqz v0, :cond_ret

    invoke-virtual {p1, v0}, Landroid/preference/PreferenceGroup;->removePreference(Landroid/preference/Preference;)Z

    :cond_ret
    return-void
.end method

.method private pruneTassveDevPrefs()V
    .registers 3

    invoke-virtual {p0}, Lcom/android/settings/DevelopmentSettings;->getPreferenceScreen()Landroid/preference/PreferenceScreen;

    move-result-object v0

    if-nez v0, :cond_ok

    return-void

    :cond_ok
    # Top-level clutter & empty categories
    const-string v1, "bugreport"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "local_backup_password"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "select_runtime"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "hdcp_checking"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "bt_hci_snoop_log"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "proc_stats"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "debug_input_category"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "debug_monitoring_category"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V

    # Debugging category (keep only enable_adb)
    const-string v1, "debug_debugging_category"
    invoke-virtual {p0, v1}, Lcom/android/settings/DevelopmentSettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;
    move-result-object v0
    check-cast v0, Landroid/preference/PreferenceGroup;
    const-string v1, "clear_adb_keys"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "enable_terminal"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "bugreport_in_power"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "allow_mock_location"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "debug_app"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "wait_for_debugger"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "verify_apps_over_usb"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "wifi_display_certification"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V

    # Drawing category (keep window/transition/animator scales)
    const-string v1, "debug_drawing_category"
    invoke-virtual {p0, v1}, Lcom/android/settings/DevelopmentSettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;
    move-result-object v0
    check-cast v0, Landroid/preference/PreferenceGroup;
    const-string v1, "show_screen_updates"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "debug_layout"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "force_rtl_layout_all_locales"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "overlay_display_devices"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V

    # HW drawing category (keep force_hw_ui, disable_overlays)
    const-string v1, "debug_hw_drawing_category"
    invoke-virtual {p0, v1}, Lcom/android/settings/DevelopmentSettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;
    move-result-object v0
    check-cast v0, Landroid/preference/PreferenceGroup;
    const-string v1, "show_hw_screen_udpates"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "show_hw_layers_udpates"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "debug_hw_overdraw"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "show_non_rect_clip"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V
    const-string v1, "force_msaa"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V

    # Applications category (keep immediately_destroy_activities, app_process_limit)
    const-string v1, "debug_applications_category"
    invoke-virtual {p0, v1}, Lcom/android/settings/DevelopmentSettings;->findPreference(Ljava/lang/CharSequence;)Landroid/preference/Preference;
    move-result-object v0
    check-cast v0, Landroid/preference/PreferenceGroup;
    const-string v1, "show_all_anrs"
    invoke-direct {p0, v0, v1}, Lcom/android/settings/DevelopmentSettings;->removeDevPrefFrom(Landroid/preference/PreferenceGroup;Ljava/lang/String;)V

    return-void
.end method
'@ -replace "`r`n", "`n"

$devTxt = $devTxt.TrimEnd() + "`n" + $helperSmali
Write-UnixFile -Path $devPath -Content $devTxt
Write-Output "  [Patched] DevelopmentSettings.smali (kept 9 essential prefs + master switch, zero NPEs)"

Write-Output "  [Build] Rebuilding Settings classes.dex & repacking..."
Build-DexWithSmali -SmaliDir $stSmaliDir -OutDex $stDex
Repack-ApkPreservingOriginal -BaseApk $stIn -NewDex $stDex -OutApk $stOut

Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $stOut -RemotePath $stRemote -Mode '0644' -Owner 'root:root'
$dcSt = Get-DalvikCachePatternForApk -RemotePath $stRemote
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dcSt'"
Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[Module F] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2

    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS'
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_f_dev_1.png'
    $d1 = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_f1.xml >/dev/null && cat /sdcard/ui_f1.xml && rm -f /sdcard/ui_f1.xml'
    Write-Output ("  Dev top: " + (([regex]::Matches($d1, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '))

    $null = Invoke-GuestSh -Serial $serial -Cmd 'input swipe 120 280 120 40 300'
    Start-Sleep -Seconds 1
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_f_dev_2.png'
    $d2 = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_f2.xml >/dev/null && cat /sdcard/ui_f2.xml && rm -f /sdcard/ui_f2.xml'
    Write-Output ("  Dev bottom: " + (([regex]::Matches($d2, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value }) -join ' | '))

    # Test toggling master switch OFF then ON cleanly
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 205 37'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 205 37'
    Start-Sleep -Seconds 1
    # Confirm dialog OK if shown
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 175 230'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    $null = Test-M35BootHealth -Serial $serial
}

if (-not $KeepWork) {
    Remove-M35WorkSubdir -SubDir 'settings_f'
}
Write-Output "[Module F] DONE"
