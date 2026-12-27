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

$baseApk = Get-M34bBackupPath -RemotePath '/system/priv-app/Launcher2.apk'
if (-not (Test-Path $baseApk)) {
    throw "Pre-M3.4b backup missing: $baseApk. Run 00_backup_m3_4b.ps1 first."
}

$work = Ensure-M34bWorkDir -SubDir 'launcher'
$smaliDir = Join-Path $work 'smali'
$outDex = Join-Path $work 'classes.dex'
$outApk = Join-Path $work 'Launcher2.apk'

if (-not (Test-Path (Join-Path $smaliDir 'com\android\launcher2\Workspace.smali'))) {
    Write-Output "[Launcher2] Disassembling classes.dex..."
    Expand-DexWithBaksmali -ArchivePath $baseApk -OutDir $smaliDir
} else {
    Write-Output "[Launcher2] Re-disassembling clean classes.dex..."
    Expand-DexWithBaksmali -ArchivePath $baseApk -OutDir $smaliDir
}

# 1. Workspace.setWallpaperDimension(): 2.0f -> 1.0f (request 240x320 instead of 480x320)
$wsPath = Join-Path $smaliDir 'com\android\launcher2\Workspace.smali'
$ws = ([System.IO.File]::ReadAllText($wsPath)) -replace "`r`n", "`n"
$oldWall = @'
    :cond_43
    int-to-float v0, v0

    const/high16 v2, 0x40000000    # 2.0f

    mul-float/2addr v0, v2

    float-to-int v0, v0

    invoke-static {v0, v1}, Ljava/lang/Math;->max(II)I
'@ -replace "`r`n", "`n"
$newWall = @'
    :cond_43
    # TASSVE_M3_4B: request 1x display width wallpaper (240x320) on 270 MB LDPI device
    int-to-float v0, v0

    const/high16 v2, 0x3f800000    # 1.0f

    mul-float/2addr v0, v2

    float-to-int v0, v0

    invoke-static {v0, v1}, Ljava/lang/Math;->max(II)I
'@ -replace "`r`n", "`n"
if ($ws -notlike "*$oldWall*") {
    throw "Context mismatch in Workspace.setWallpaperDimension()"
}
$ws = $ws.Replace($oldWall, $newWall)
Write-UnixFile -Path $wsPath -Content $ws
Write-Output "  [Patched] Workspace.setWallpaperDimension() (2.0f -> 1.0f)"

# 2. IconCache.<init>(): use native display density (120 dpi LDPI) instead of getLauncherLargeIconDensity() (160 dpi MDPI)
$icPath = Join-Path $smaliDir 'com\android\launcher2\IconCache.smali'
$ic = ([System.IO.File]::ReadAllText($icPath)) -replace "`r`n", "`n"
$oldDpi = @'
    invoke-virtual {v0}, Landroid/app/ActivityManager;->getLauncherLargeIconDensity()I

    move-result v1

    iput v1, p0, Lcom/android/launcher2/IconCache;->mIconDpi:I
'@ -replace "`r`n", "`n"
$newDpi = @'
    # TASSVE_M3_4B: native display density (120 dpi LDPI) cuts cached icon bitmap RAM ~44%
    invoke-virtual {p1}, Lcom/android/launcher2/LauncherApplication;->getResources()Landroid/content/res/Resources;

    move-result-object v1

    invoke-virtual {v1}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;

    move-result-object v1

    iget v1, v1, Landroid/util/DisplayMetrics;->densityDpi:I

    iput v1, p0, Lcom/android/launcher2/IconCache;->mIconDpi:I
'@ -replace "`r`n", "`n"
if ($ic -notlike "*$oldDpi*") {
    throw "Context mismatch in IconCache.<init>()"
}
$ic = $ic.Replace($oldDpi, $newDpi)
Write-UnixFile -Path $icPath -Content $ic
Write-Output "  [Patched] IconCache.<init>() (getLauncherLargeIconDensity -> native densityDpi)"

# 3. AppsCustomizePagedView: disable offscreen LAYER_TYPE_HARDWARE page caching
$acPath = Join-Path $smaliDir 'com\android\launcher2\AppsCustomizePagedView.smali'
$ac = ([System.IO.File]::ReadAllText($acPath)) -replace "`r`n", "`n"
$oldLayer = @'
    invoke-virtual {v2}, Landroid/view/View;->getLayerType()I

    move-result v6

    if-eq v6, v9, :cond_5d

    .line 1496
    invoke-virtual {v2, v9, v10}, Landroid/view/View;->setLayerType(ILandroid/graphics/Paint;)V
'@ -replace "`r`n", "`n"
$newLayer = @'
    # TASSVE_M3_4B: keep LAYER_TYPE_NONE (v8) instead of offscreen hardware layer (v9)
    invoke-virtual {v2}, Landroid/view/View;->getLayerType()I

    move-result v6

    if-eq v6, v8, :cond_5d

    .line 1496
    invoke-virtual {v2, v8, v10}, Landroid/view/View;->setLayerType(ILandroid/graphics/Paint;)V
'@ -replace "`r`n", "`n"
if ($ac -notlike "*$oldLayer*") {
    throw "Context mismatch in AppsCustomizePagedView layer caching"
}
$ac = $ac.Replace($oldLayer, $newLayer)
Write-UnixFile -Path $acPath -Content $ac
Write-Output "  [Patched] AppsCustomizePagedView (disable offscreen LAYER_TYPE_HARDWARE)"

Write-Output "[Launcher2] Rebuilding classes.dex & repacking (preserving META-INF)..."
Build-DexWithSmali -SmaliDir $smaliDir -OutDex $outDex
Repack-ApkPreservingOriginal -BaseApk $baseApk -NewDex $outDex -OutApk $outApk

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $outApk -RemotePath '/system/priv-app/Launcher2.apk' -Mode '0644' -Owner 'root:root'
$dc = Get-DalvikCachePatternForApk -RemotePath '/system/priv-app/Launcher2.apk'
$null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dc'"
Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[Launcher2] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $health = Test-M34bBootHealth -Serial $serial
    $health | Out-Null
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_launcher_home.png'

    Write-Output "=== Launcher2 Meminfo (Idle) ==="
    (Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo com.android.launcher') -split "`n" | Where-Object { $_ -match 'Native Heap|Dalvik Heap|Ashmem|\.apk mmap|TOTAL |Views:|AppContexts:' } | ForEach-Object { Write-Output $_ }

    # Open App Drawer (center dock icon @ 120, 295) & swipe once
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 295'
    Start-Sleep -Seconds 2
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_launcher_drawer.png'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input swipe 210 160 30 160 250'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 2

    Write-Output "=== Launcher2 Meminfo (After App Drawer) ==="
    (Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo com.android.launcher') -split "`n" | Where-Object { $_ -match 'Native Heap|Dalvik Heap|Ashmem|\.apk mmap|TOTAL |Views:|AppContexts:' } | ForEach-Object { Write-Output $_ }
}

if (-not $KeepWork) {
    Remove-M34bWorkSubdir -SubDir 'launcher'
}
Write-Output "[Launcher2] DONE"
