[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot,
    [switch]$KeepWork,
    [switch]$SkipRepro
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "=== Module C: Fix Launcher2 Widget Clipping Past Bottom Dock ($serial) ==="

# 1. Reproduce Analog Clock clipping baseline live BEFORE patching
if (-not $SkipRepro) {
    Write-Output "  [Repro] Placing Analog Clock (2x2) at bottom of home screen..."
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 1
    # Open App Drawer -> Widgets tab
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 295'
    Start-Sleep -Seconds 2
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 90 38'
    Start-Sleep -Seconds 2
    # Long-press Analog clock (left column top widget ~47, 100) and drag down to (120, 210)
    $null = Send-QemuConsoleCommands -Port $Port -Commands @(
        'event send EV_ABS:ABS_X:47 EV_ABS:ABS_Y:100 EV_KEY:BTN_TOUCH:1 EV_SYN:0:0'
    )
    Start-Sleep -Milliseconds 1100
    # Smoothly move to bottom workspace area so Launcher drops it in the lower rows
    foreach ($pt in @(@(60,120), @(80,150), @(100,180), @(120,210), @(120,220))) {
        $null = Send-QemuConsoleCommands -Port $Port -Commands @(
            "event send EV_ABS:ABS_X:$($pt[0]) EV_ABS:ABS_Y:$($pt[1]) EV_SYN:0:0"
        )
        Start-Sleep -Milliseconds 180
    }
    $null = Send-QemuConsoleCommands -Port $Port -Commands @(
        'event send EV_ABS:ABS_X:120 EV_ABS:ABS_Y:220 EV_KEY:BTN_TOUCH:0 EV_SYN:0:0'
    )
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_c_before_widget_clip.png'
    $beforeXml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_c_before.xml >/dev/null && cat /sdcard/ui_c_before.xml && rm -f /sdcard/ui_c_before.xml'
    $hits = [regex]::Matches($beforeXml, 'content-desc="Analog clock"[^>]*bounds="([^"]+)"|class="android\.appwidget\.AppWidgetHostView"[^>]*bounds="([^"]+)"')
    foreach ($h in $hits) {
        Write-Output ("  [Before bounds] " + $h.Value)
    }
}

# 2. Back up live post-M3.4b Launcher2.apk
$backupLauncher = Backup-M35FileIfNeeded -Serial $serial -RemotePath '/system/priv-app/Launcher2.apk' -Mode '0644' -Owner 'root:root'

$work = Ensure-M35WorkDir -SubDir 'launcher'
$liveApk = Join-Path $work 'base.apk'
$decDir = Join-Path $work 'res_dec'
$resApk = Join-Path $work 'res_rebuilt.apk'
$outApk = Join-Path $work 'Launcher2.apk'

if ($backupLauncher -and (Test-Path $backupLauncher)) {
    Write-Output "  [Base] Using backed-up post-M3.4b Launcher2.apk ($((Get-Item $backupLauncher).Length) B)"
    Copy-Item -Path $backupLauncher -Destination $liveApk -Force
} else {
    Write-Output "  [Pull] Pulling current live Launcher2.apk..."
    Pull-GuestFile -Serial $serial -RemotePath '/system/priv-app/Launcher2.apk' -LocalPath $liveApk
}

# Also ensure apktool framework cache uses live framework-res.apk
$fwCacheDir = Join-Path $script:M34bWorkDir 'fw_cache'
$fwCached = Join-Path $fwCacheDir '1.apk'
if (-not (Test-Path $fwCached)) {
    New-Item -ItemType Directory -Force -Path $fwCacheDir | Out-Null
    $liveFw = Join-Path $work 'framework-res.apk'
    Pull-GuestFile -Serial $serial -RemotePath '/system/framework/framework-res.apk' -LocalPath $liveFw
    $null = & java -jar $script:M34bApktoolJar if $liveFw -p $fwCacheDir 2>&1
    Remove-Item -Path $liveFw -Force -ErrorAction SilentlyContinue
}

Write-Output "  [Decode] Decoding Launcher2 resources..."
Expand-ApkWithApktool -ApkPath $liveApk -OutDir $decDir -NoSources

# 3. Patch res/values/dimens.xml for 240x320 LDPI cell geometry
$dimPath = Join-Path $decDir 'res\values\dimens.xml'
$dim = ([System.IO.File]::ReadAllText($dimPath)) -replace "`r`n", "`n"
$dimPatches = @(
    @{ old = '<dimen name="workspace_cell_height_port">100.0dip</dimen>';                                new = '<dimen name="workspace_cell_height_port">70.0dip</dimen>' },
    @{ old = '<item type="dimen" name="workspace_bottom_padding_port">@dimen/button_bar_height</item>'; new = '<item type="dimen" name="workspace_bottom_padding_port">@dimen/button_bar_height_plus_padding</item>' },
    @{ old = '<dimen name="cell_layout_top_padding_port">6.0dip</dimen>';                               new = '<dimen name="cell_layout_top_padding_port">2.0dip</dimen>' },
    @{ old = '<dimen name="app_icon_padding_top">8.0dip</dimen>';                                       new = '<dimen name="app_icon_padding_top">2.0dip</dimen>' },
    @{ old = '<dimen name="app_icon_drawable_padding">6.0dip</dimen>';                                  new = '<dimen name="app_icon_drawable_padding">2.0dip</dimen>' },
    @{ old = '<dimen name="workspace_icon_text_size">12.0sp</dimen>';                                   new = '<dimen name="workspace_icon_text_size">11.0sp</dimen>' }
)
foreach ($p in $dimPatches) {
    if ($dim -notlike "*$($p.old)*") {
        throw "Context mismatch in Launcher2 res/values/dimens.xml: $($p.old)"
    }
    $dim = $dim.Replace($p.old, $p.new)
}
Write-UnixFile -Path $dimPath -Content $dim
Write-Output "  [Patched] Launcher2 res/values/dimens.xml (cell_height 100->70dp, bottom_padding 62->70dp, top/icon padding tightened)"

# 4. Patch res/layout-port/launcher.xml to clip Workspace to padding/children
$layPath = Join-Path $decDir 'res\layout-port\launcher.xml'
$lay = ([System.IO.File]::ReadAllText($layPath)) -replace "`r`n", "`n"
$oldWs = '<com.android.launcher2.Workspace android:id="@id/workspace"'
$newWs = '<com.android.launcher2.Workspace android:id="@id/workspace" android:clipChildren="true" android:clipToPadding="true"'
if ($lay -notlike "*$oldWs*") {
    throw "Context mismatch in Launcher2 res/layout-port/launcher.xml"
}
if ($lay -notlike "*clipToPadding*") {
    $lay = $lay.Replace($oldWs, $newWs)
}
Write-UnixFile -Path $layPath -Content $lay
Write-Output "  [Patched] Launcher2 res/layout-port/launcher.xml (clipChildren=true, clipToPadding=true)"

Write-Output "  [Build] Rebuilding resources & clean-repacking (preserving M3.4b classes.dex + META-INF, zero duplicate res/)..."
Build-ApkWithApktool -DecodedDir $decDir -OutApk $resApk
Repack-M35ApkClean -BaseApk $liveApk -NewResourcesApk $resApk -OutApk $outApk
$outLen = (Get-Item $outApk).Length
if ($outLen -gt 16777216) {
    throw "Clean-repacked Launcher2.apk unexpectedly large ($outLen bytes > 16 MB)!"
}

Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $outApk -RemotePath '/system/priv-app/Launcher2.apk' -Mode '0644' -Owner 'root:root'
$dc = Get-DalvikCachePatternForApk -RemotePath '/system/priv-app/Launcher2.apk'
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dc'"
Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[Module C] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 2
    $null = Save-M35Screenshot -Serial $serial -FileName 'm3_5_c_after_widget_clean.png'
    $afterXml = Invoke-GuestSh -Serial $serial -Cmd 'uiautomator dump /sdcard/ui_c_after.xml >/dev/null && cat /sdcard/ui_c_after.xml && rm -f /sdcard/ui_c_after.xml'
    $hits = [regex]::Matches($afterXml, 'content-desc="Analog clock"[^>]*bounds="([^"]+)"|class="android\.appwidget\.AppWidgetHostView"[^>]*bounds="([^"]+)"|resource-id="com\.android\.launcher:id/hotseat"[^>]*bounds="([^"]+)"')
    foreach ($h in $hits) {
        Write-Output ("  [After bounds] " + $h.Value)
    }
}

if (-not $KeepWork) {
    Remove-M35WorkSubdir -SubDir 'launcher'
}
Write-Output "[Module C] DONE"
