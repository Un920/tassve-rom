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

$baseApk = Get-M34bBackupPath -RemotePath '/system/priv-app/SystemUI.apk'
if (-not (Test-Path $baseApk)) {
    throw "Pre-M3.4b backup missing: $baseApk. Run 00_backup_m3_4b.ps1 first."
}

$work = Ensure-M34bWorkDir -SubDir 'systemui'
$smaliDir = Join-Path $work 'smali'
$resDecDir = Join-Path $work 'res_dec'
$outDex = Join-Path $work 'classes.dex'
$resApk = Join-Path $work 'res_rebuilt.apk'
$outApk = Join-Path $work 'SystemUI.apk'

Write-Output "[SystemUI] Disassembling classes.dex & decoding resources..."
Expand-DexWithBaksmali -ArchivePath $baseApk -OutDir $smaliDir
Expand-ApkWithApktool -ApkPath $baseApk -OutDir $resDecDir -NoSources

# 1. ImageWallpaper$DrawableEngine: cap surface to display size (240x320) + RGB_565 + allow downscale
$iwPath = Join-Path $smaliDir 'com\android\systemui\ImageWallpaper$DrawableEngine.smali'
$iw = [System.IO.File]::ReadAllText($iwPath)

$oldSurfW = @'
    iget v6, v3, Landroid/graphics/Point;->x:I

    iget v7, p0, Lcom/android/systemui/ImageWallpaper$DrawableEngine;->mBackgroundWidth:I

    invoke-static {v6, v7}, Ljava/lang/Math;->max(II)I

    move-result v5

    .line 233
    .local v5, "surfaceWidth":I
    iget v6, v3, Landroid/graphics/Point;->y:I

    iget v7, p0, Lcom/android/systemui/ImageWallpaper$DrawableEngine;->mBackgroundHeight:I

    invoke-static {v6, v7}, Ljava/lang/Math;->max(II)I

    move-result v4
'@
$newSurfW = @'
    # TASSVE_M3_4B: clamp ImageWallpaper surface to display size (240x320) instead of 960x800
    iget v5, v3, Landroid/graphics/Point;->x:I

    .line 233
    .local v5, "surfaceWidth":I
    iget v4, v3, Landroid/graphics/Point;->y:I
'@
$iwNorm = ($iw -replace "`r`n", "`n")
$oldSurfWNorm = ($oldSurfW -replace "`r`n", "`n")
if ($iwNorm -notlike "*$oldSurfWNorm*") {
    throw "Context mismatch in ImageWallpaper.updateSurfaceSize()"
}
$iwNorm = $iwNorm.Replace($oldSurfWNorm, ($newSurfW -replace "`r`n", "`n"))

$oldSetFixed = '    invoke-interface {p1, v5, v4}, Landroid/view/SurfaceHolder;->setFixedSize(II)V'
$newSetFixed = @'
    # TASSVE_M3_4B: use RGB_565 (format=4) at 240x320 (153.6 kB vs 3.07 MB = 20x smaller)
    const/4 v6, 0x4

    invoke-interface {p1, v6}, Landroid/view/SurfaceHolder;->setFormat(I)V

    invoke-interface {p1, v5, v4}, Landroid/view/SurfaceHolder;->setFixedSize(II)V
'@ -replace "`r`n", "`n"
if ($iwNorm -notlike "*$oldSetFixed*") {
    throw "Context mismatch in ImageWallpaper setFixedSize()"
}
$iwNorm = $iwNorm.Replace($oldSetFixed, $newSetFixed)

$oldClamp = @'
    invoke-static/range {v15 .. v16}, Ljava/lang/Math;->max(FF)F

    move-result v15

    invoke-static {v1, v15}, Ljava/lang/Math;->max(FF)F

    move-result v1
'@ -replace "`r`n", "`n"
$newClamp = @'
    invoke-static/range {v15 .. v16}, Ljava/lang/Math;->max(FF)F

    move-result v15

    # TASSVE_M3_4B: allow center-crop downscale below 1.0f for 240x320 surface
    move v1, v15
'@ -replace "`r`n", "`n"
if ($iwNorm -notlike "*$oldClamp*") {
    throw "Context mismatch in ImageWallpaper.drawFrame() mScale clamp"
}
$iwNorm = $iwNorm.Replace($oldClamp, $newClamp)

$oldOffsetShift = @'
    .local v7, "availhUnscaled":I
    if-gez v8, :cond_f3
'@ -replace "`r`n", "`n"
$newOffsetShift = @'
    .local v7, "availhUnscaled":I
    # TASSVE_M3_4B: skip unscaled offset shift so center-cropped wallpaper stays on [0..240, 0..320]
    goto :cond_104

    if-gez v8, :cond_f3
'@ -replace "`r`n", "`n"
if ($iwNorm -notlike "*$oldOffsetShift*") {
    throw "Context mismatch in ImageWallpaper.drawFrame() availhUnscaled/offset shift"
}
$iwNorm = $iwNorm.Replace($oldOffsetShift, $newOffsetShift)
Write-UnixFile -Path $iwPath -Content $iwNorm
Write-Output "  [Patched] ImageWallpaper`$DrawableEngine (240x320 RGB_565 + center-crop scale + offset fix)"

# 1b. NetworkController: map LTE/4G status-bar icon to 3G (hardware-accurate 2G/3G GT-S5570I)
$ncPath = Join-Path $smaliDir 'com\android\systemui\statusbar\policy\NetworkController.smali'
$nc = ([System.IO.File]::ReadAllText($ncPath)) -replace "`r`n", "`n"
$oldLteIcon = @'
    .local v0, "show4GforLTE":Z
    if-eqz v0, :cond_1a6
'@ -replace "`r`n", "`n"
$newLteIcon = @'
    .local v0, "show4GforLTE":Z
    # TASSVE_M3_4B: GT-S5570I is 2G/3G-only; map LTE/4G icon to DATA_3G
    goto :cond_1c8

    if-eqz v0, :cond_1a6
'@ -replace "`r`n", "`n"
if ($nc -notlike "*$oldLteIcon*") {
    throw "Context mismatch in NetworkController.updateDataNetType() show4GforLTE"
}
$nc = $nc.Replace($oldLteIcon, $newLteIcon)
Write-UnixFile -Path $ncPath -Content $nc
Write-Output "  [Patched] NetworkController (DATA_4G/DATA_LTE -> DATA_3G)"

# 2. RecentTasksLoader$3: cap loaded recent tasks from 21 (0x15) to 8 (0x8)
$rtl3Path = Join-Path $smaliDir 'com\android\systemui\recent\RecentTasksLoader$3.smali'
$rtl3 = ([System.IO.File]::ReadAllText($rtl3Path)) -replace "`r`n", "`n"
$oldGetRecent = "    const/16 v1, 0x15`n`n    const/4 v2, 0x2`n`n    invoke-virtual {v7, v1, v2}, Landroid/app/ActivityManager;->getRecentTasks(II)Ljava/util/List;"
$newGetRecent = "    # TASSVE_M3_4B: cap Recents list to 8 tasks for 270 MB RAM`n    const/16 v1, 0x8`n`n    const/4 v2, 0x2`n`n    invoke-virtual {v7, v1, v2}, Landroid/app/ActivityManager;->getRecentTasks(II)Ljava/util/List;"
if ($rtl3 -notlike "*$oldGetRecent*") {
    throw "Context mismatch in RecentTasksLoader`$3.getRecentTasks()"
}
$rtl3 = $rtl3.Replace($oldGetRecent, $newGetRecent)

$oldLoopCap = "    const/16 v1, 0x15`n`n    if-ge v12, v1, :cond_5d"
$newLoopCap = "    const/16 v1, 0x8`n`n    if-ge v12, v1, :cond_5d"
if ($rtl3 -notlike "*$oldLoopCap*") {
    throw "Context mismatch in RecentTasksLoader`$3 loop limit"
}
$rtl3 = $rtl3.Replace($oldLoopCap, $newLoopCap)
Write-UnixFile -Path $rtl3Path -Content $rtl3
Write-Output "  [Patched] RecentTasksLoader`$3 (max recent tasks 21 -> 8)"

# 3. SystemUI res/values/dimens.xml: compact Recents thumbnail dimensions for 240x320 LDPI
$dimPath = Join-Path $resDecDir 'res\values\dimens.xml'
$dim = ([System.IO.File]::ReadAllText($dimPath)) -replace "`r`n", "`n"
$oldTW = '<dimen name="status_bar_recents_thumbnail_width">164.0dip</dimen>'
$newTW = '<dimen name="status_bar_recents_thumbnail_width">120.0dip</dimen>'
$oldTH = '<dimen name="status_bar_recents_thumbnail_height">145.0dip</dimen>'
$newTH = '<dimen name="status_bar_recents_thumbnail_height">100.0dip</dimen>'
if ($dim -notlike "*$oldTW*" -or $dim -notlike "*$oldTH*") {
    throw "Context mismatch in SystemUI res/values/dimens.xml"
}
$dim = $dim.Replace($oldTW, $newTW).Replace($oldTH, $newTH)
Write-UnixFile -Path $dimPath -Content $dim
Write-Output "  [Patched] res/values/dimens.xml (Recents thumbnail 164x145dp -> 120x100dp)"

Write-Output "[SystemUI] Rebuilding classes.dex, resources.arsc & repacking (preserving META-INF)..."
Build-DexWithSmali -SmaliDir $smaliDir -OutDex $outDex
Build-ApkWithApktool -DecodedDir $resDecDir -OutApk $resApk
Repack-ApkPreservingOriginal -BaseApk $baseApk -NewDex $outDex -NewResourcesApk $resApk -OutApk $outApk

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $outApk -RemotePath '/system/priv-app/SystemUI.apk' -Mode '0644' -Owner 'root:root'
$dc = Get-DalvikCachePatternForApk -RemotePath '/system/priv-app/SystemUI.apk'
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dc'"
Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[SystemUI] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $health = Test-M34bBootHealth -Serial $serial
    $health | Out-Null
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_systemui_launcher.png'

    Write-Output "=== SurfaceFlinger ImageWallpaper after patch ==="
    $sf = Invoke-GuestSh -Serial $serial -Cmd 'dumpsys SurfaceFlinger'
    $sf -split "`n" | Where-Object { $_ -match 'ImageWallpaper|activeBuffer=' } | Select-Object -First 12 | ForEach-Object { Write-Output $_ }

    Write-Output "=== SystemUI Meminfo (Idle) ==="
    (Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo com.android.systemui') -split "`n" | Where-Object { $_ -match 'Native Heap|Dalvik Heap|Ashmem|TOTAL |Views:|AppContexts:' } | ForEach-Object { Write-Output $_ }

    # Notification shade screenshot
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input swipe 120 2 120 280 250'
    Start-Sleep -Seconds 1
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_systemui_shade.png'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 4'
    Start-Sleep -Seconds 1

    # Recents screenshot via physical Key 139
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -n com.android.settings/.Settings'
    Start-Sleep -Seconds 1
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_MENU:1 EV_SYN:0:0', 'event send EV_KEY:KEY_MENU:0 EV_SYN:0:0')
    Start-Sleep -Seconds 4
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_systemui_recents.png'

    Write-Output "=== SystemUI Meminfo (After Shade + Recents) ==="
    (Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo com.android.systemui') -split "`n" | Where-Object { $_ -match 'Native Heap|Dalvik Heap|Ashmem|TOTAL |Views:|AppContexts:' } | ForEach-Object { Write-Output $_ }
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 4'
}

if (-not $KeepWork) {
    Remove-M34bWorkSubdir -SubDir 'systemui'
}
Write-Output "[SystemUI] DONE"
