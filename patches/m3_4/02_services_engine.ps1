[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('OomTable', 'ProcessCaps', 'LowRamAtlas', 'PrintSpoolerFix')]
    [string[]]$SubPatches = @('OomTable', 'ProcessCaps', 'LowRamAtlas', 'PrintSpoolerFix'),
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupJar = Join-Path $script:M34BackupDir 'framework\services.jar'
if (-not (Test-Path $backupJar)) {
    Write-Output "[M3.4a Services] Backup missing; running backup first..."
    $s0 = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 5
    $null = Backup-M34aOriginals -Serial $s0
}
if (-not (Test-Path $backupJar)) {
    throw "Pre-M3.4a services.jar backup not found: $backupJar"
}

$smaliDir = Join-Path $script:M34WorkDir 'services_smali'
$newDex = Join-Path $script:M34WorkDir 'services_classes.dex'
$outJar = Join-Path $script:M34WorkDir 'services_patched.jar'

if (Test-Path $smaliDir) { Remove-Item -Path $smaliDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $script:M34WorkDir | Out-Null

Write-Output "[M3.4a Services] Disassembling backed-up services.jar (--api 19)..."
Write-Output "[M3.4a Services] SubPatches: $($SubPatches -join ', ')"
& java -jar $script:M34BaksmaliJar d --api 19 -o $smaliDir $backupJar
if ($LASTEXITCODE -ne 0) { throw "baksmali failed on $backupJar" }

$patchPy = @'
import os, re, sys

smali_dir = sys.argv[1]
enabled = set(sys.argv[2].split(',')) if len(sys.argv) > 2 and sys.argv[2] else set()

def read_file(rel):
    p = os.path.join(smali_dir, rel)
    with open(p, 'r', encoding='utf-8', newline='') as f:
        return p, f.read().replace('\r\n', '\n')

def write_file(p, text):
    with open(p, 'w', encoding='utf-8', newline='\n') as f:
        f.write(text)

def replace_exact_once(text, old, new, label):
    cnt = text.count(old)
    if cnt != 1:
        raise RuntimeError(f'Anchor mismatch for {label}: expected 1 match, found {cnt}')
    return text.replace(old, new, 1)

# --- ProcessList.smali ---
if 'OomTable' in enabled or 'ProcessCaps' in enabled:
    pl_path, pl = read_file('com/android/server/am/ProcessList.smali')

    if 'OomTable' in enabled:
        old_arr = (
            '    :array_48\n'
            '    .array-data 8\n'
            '        0x2000\n'
            '        0x3000\n'
            '        0x4000\n'
            '        0x6000\n'
            '        0x7000\n'
            '        0x8000\n'
            '    .end array-data'
        )
        new_arr = (
            '    :array_48\n'
            '    .array-data 8\n'
            '        0x2000\n'
            '        0x3000\n'
            '        0x4000\n'
            '        0x5000\n'
            '        0x6000\n'
            '        0x8000\n'
            '    .end array-data'
        )
        pl = replace_exact_once(pl, old_arr, new_arr, 'ProcessList.mOomMinFreeLow')

        old_scale = (
            '    iget-wide v0, v0, Lcom/android/server/am/ProcessList;->mTotalMemMb:J\n\n'
            '    move-wide/from16 v20, v0\n\n'
            '    const-wide/16 v22, 0x12c'
        )
        new_scale = (
            '    iget-wide v0, v0, Lcom/android/server/am/ProcessList;->mTotalMemMb:J\n\n'
            '    move-wide/from16 v20, v0\n\n'
            '    const-wide/16 v22, 0x15e'
        )
        pl = replace_exact_once(pl, old_scale, new_scale, 'ProcessList.updateOomLevels scaleMem baseline')
        print('PATCHED ProcessList.smali [OomTable]: mOomMinFreeLow=[8,12,16,20,24,32]MB, baseline=350MB')

    if 'ProcessCaps' in enabled:
        pl = replace_exact_once(
            pl,
            '.field static final MAX_CACHED_APPS:I = 0x18',
            '.field static final MAX_CACHED_APPS:I = 0x6',
            'ProcessList.MAX_CACHED_APPS'
        )
        pl = replace_exact_once(
            pl,
            '.field static final MAX_EMPTY_TIME:J = 0x1b7740L',
            '.field static final MAX_EMPTY_TIME:J = 0x493e0L',
            'ProcessList.MAX_EMPTY_TIME'
        )
        pl = replace_exact_once(
            pl,
            '.field static final TRIM_CRITICAL_THRESHOLD:I = 0x3',
            '.field static final TRIM_CRITICAL_THRESHOLD:I = 0x1',
            'ProcessList.TRIM_CRITICAL_THRESHOLD'
        )
        pl = replace_exact_once(
            pl,
            '.field static final TRIM_LOW_THRESHOLD:I = 0x5',
            '.field static final TRIM_LOW_THRESHOLD:I = 0x2',
            'ProcessList.TRIM_LOW_THRESHOLD'
        )
        pl = replace_exact_once(
            pl,
            '    const/16 v0, 0x18\n\n    invoke-static {v0}, Lcom/android/server/am/ProcessList;->computeEmptyProcessLimit(I)I',
            '    const/16 v0, 0x6\n\n    invoke-static {v0}, Lcom/android/server/am/ProcessList;->computeEmptyProcessLimit(I)I',
            'ProcessList.<clinit> computeEmptyProcessLimit'
        )
        pl = replace_exact_once(
            pl,
            '    rsub-int/lit8 v0, v0, 0x18',
            '    rsub-int/lit8 v0, v0, 0x6',
            'ProcessList.<clinit> TRIM_CACHED_APPS'
        )
        print('PATCHED ProcessList.smali [ProcessCaps]: MAX_CACHED_APPS=6, MAX_EMPTY_TIME=5m, TRIM_CRIT=1, TRIM_LOW=2')

    write_file(pl_path, pl)

# --- ActivityManagerService.smali ---
if 'ProcessCaps' in enabled:
    ams_path, ams = read_file('com/android/server/am/ActivityManagerService.smali')

    ams = replace_exact_once(
        ams,
        '    const/16 v0, 0x18\n\n    iput v0, p0, Lcom/android/server/am/ActivityManagerService;->mProcessLimit:I',
        '    const/16 v0, 0x6\n\n    iput v0, p0, Lcom/android/server/am/ActivityManagerService;->mProcessLimit:I',
        'AMS.<init> mProcessLimit'
    )
    ams = replace_exact_once(
        ams,
        '    if-gez p1, :cond_15\n\n    const/16 v0, 0x18',
        '    if-gez p1, :cond_15\n\n    const/16 v0, 0x6',
        'AMS.setProcessLimit default'
    )
    ams = replace_exact_once(
        ams,
        '    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J\n\n'
        '    move-result-wide v7\n\n'
        '    .line 15409\n'
        '    .local v7, "now":J\n'
        '    const-wide/32 v9, 0x1b7740\n\n'
        '    sub-long v41, v7, v9',
        '    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J\n\n'
        '    move-result-wide v7\n\n'
        '    .line 15409\n'
        '    .local v7, "now":J\n'
        '    const-wide/32 v9, 0x493e0\n\n'
        '    sub-long v41, v7, v9',
        'AMS.updateOomAdjLocked oldTime'
    )
    ams = replace_exact_once(
        ams,
        '    const-string v4, "empty for "\n\n'
        '    invoke-virtual {v2, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;\n\n'
        '    move-result-object v2\n\n'
        '    const-wide/32 v9, 0x1b7740',
        '    const-string v4, "empty for "\n\n'
        '    invoke-virtual {v2, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;\n\n'
        '    move-result-object v2\n\n'
        '    const-wide/32 v9, 0x493e0',
        'AMS.updateOomAdjLocked empty log duration'
    )
    ams = replace_exact_once(
        ams,
        '    sget v2, Lcom/android/server/am/ProcessList;->TRIM_EMPTY_APPS:I\n\n'
        '    move/from16 v0, v37\n\n'
        '    if-gt v0, v2, :cond_2ec\n\n'
        '    .line 15587\n'
        '    const/4 v2, 0x3\n\n'
        '    move/from16 v0, v36\n\n'
        '    if-gt v0, v2, :cond_2df',
        '    sget v2, Lcom/android/server/am/ProcessList;->TRIM_EMPTY_APPS:I\n\n'
        '    move/from16 v0, v37\n\n'
        '    if-gt v0, v2, :cond_2ec\n\n'
        '    .line 15587\n'
        '    const/4 v2, 0x1\n\n'
        '    move/from16 v0, v36\n\n'
        '    if-gt v0, v2, :cond_2df',
        'AMS.updateOomAdjLocked TRIM_CRITICAL_THRESHOLD'
    )
    ams = replace_exact_once(
        ams,
        '    :cond_2df\n'
        '    const/4 v2, 0x5\n\n'
        '    move/from16 v0, v36\n\n'
        '    if-gt v0, v2, :cond_2e8',
        '    :cond_2df\n'
        '    const/4 v2, 0x2\n\n'
        '    move/from16 v0, v36\n\n'
        '    if-gt v0, v2, :cond_2e8',
        'AMS.updateOomAdjLocked TRIM_LOW_THRESHOLD'
    )
    write_file(ams_path, ams)
    print('PATCHED ActivityManagerService.smali [ProcessCaps]: mProcessLimit=6, MAX_EMPTY_TIME=5m, TRIM_CRIT=1, TRIM_LOW=2')

# --- AssetAtlasService.smali ---
if 'LowRamAtlas' in enabled:
    aa_path, aa = read_file('com/android/server/AssetAtlasService.smali')
    old_aa = (
        '    iput-object p1, p0, Lcom/android/server/AssetAtlasService;->mContext:Landroid/content/Context;\n\n'
        '    .line 133\n'
        '    invoke-static {p1}, Lcom/android/server/AssetAtlasService;->queryVersionName(Landroid/content/Context;)Ljava/lang/String;'
    )
    new_aa = (
        '    iput-object p1, p0, Lcom/android/server/AssetAtlasService;->mContext:Landroid/content/Context;\n\n'
        '    invoke-static {}, Landroid/app/ActivityManager;->isLowRamDeviceStatic()Z\n\n'
        '    move-result v7\n\n'
        '    if-eqz v7, :cond_tassve_atlas_run\n\n'
        '    const/4 v7, 0x0\n\n'
        '    iput-object v7, p0, Lcom/android/server/AssetAtlasService;->mVersionName:Ljava/lang/String;\n\n'
        '    return-void\n\n'
        '    :cond_tassve_atlas_run\n'
        '    .line 133\n'
        '    invoke-static {p1}, Lcom/android/server/AssetAtlasService;->queryVersionName(Landroid/content/Context;)Ljava/lang/String;'
    )
    aa = replace_exact_once(aa, old_aa, new_aa, 'AssetAtlasService.<init> low_ram skip')
    write_file(aa_path, aa)
    print('PATCHED AssetAtlasService.smali [LowRamAtlas]: skip 768x768 GraphicBuffer on isLowRamDeviceStatic()')

# --- PrintManagerService.smali + RemotePrintSpooler.smali ---
if 'PrintSpoolerFix' in enabled:
    pm_path, pm = read_file('com/android/server/print/PrintManagerService.smali')
    old_pm = (
        '.method public systemRuning()V\n'
        '    .registers 3\n\n'
        '    .prologue\n'
        '    .line 83\n'
        '    invoke-static {}, Lcom/android/internal/os/BackgroundThread;->getHandler()Landroid/os/Handler;'
    )
    new_pm = (
        '.method public systemRuning()V\n'
        '    .registers 6\n\n'
        '    .prologue\n'
        '    iget-object v0, p0, Lcom/android/server/print/PrintManagerService;->mContext:Landroid/content/Context;\n\n'
        '    invoke-virtual {v0}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;\n\n'
        '    move-result-object v0\n\n'
        '    new-instance v1, Landroid/content/Intent;\n\n'
        '    invoke-direct {v1}, Landroid/content/Intent;-><init>()V\n\n'
        '    new-instance v2, Landroid/content/ComponentName;\n\n'
        '    const-string v3, "com.android.printspooler"\n\n'
        '    const-string v4, "com.android.printspooler.PrintSpoolerService"\n\n'
        '    invoke-direct {v2, v3, v4}, Landroid/content/ComponentName;-><init>(Ljava/lang/String;Ljava/lang/String;)V\n\n'
        '    invoke-virtual {v1, v2}, Landroid/content/Intent;->setComponent(Landroid/content/ComponentName;)Landroid/content/Intent;\n\n'
        '    const/4 v2, 0x0\n\n'
        '    invoke-virtual {v0, v1, v2}, Landroid/content/pm/PackageManager;->resolveService(Landroid/content/Intent;I)Landroid/content/pm/ResolveInfo;\n\n'
        '    move-result-object v0\n\n'
        '    if-nez v0, :cond_tassve_print_ok\n\n'
        '    return-void\n\n'
        '    :cond_tassve_print_ok\n'
        '    .line 83\n'
        '    invoke-static {}, Lcom/android/internal/os/BackgroundThread;->getHandler()Landroid/os/Handler;'
    )
    pm = replace_exact_once(pm, old_pm, new_pm, 'PrintManagerService.systemRuning resolveService guard')
    write_file(pm_path, pm)
    print('PATCHED PrintManagerService.smali [PrintSpoolerFix]: early return when PrintSpoolerService absent')

    rps_path, rps = read_file('com/android/server/print/RemotePrintSpooler.smali')
    old_rps = (
        '    invoke-virtual {v6, v7, v8, v10, v9}, Landroid/content/Context;->bindServiceAsUser(Landroid/content/Intent;Landroid/content/ServiceConnection;ILandroid/os/UserHandle;)Z\n\n'
        '    .line 368\n'
        '    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J'
    )
    new_rps = (
        '    invoke-virtual {v6, v7, v8, v10, v9}, Landroid/content/Context;->bindServiceAsUser(Landroid/content/Intent;Landroid/content/ServiceConnection;ILandroid/os/UserHandle;)Z\n\n'
        '    move-result v6\n\n'
        '    if-nez v6, :cond_tassve_bound\n\n'
        '    new-instance v6, Ljava/util/concurrent/TimeoutException;\n\n'
        '    const-string v7, "Cannot get spooler!"\n\n'
        '    invoke-direct {v6, v7}, Ljava/util/concurrent/TimeoutException;-><init>(Ljava/lang/String;)V\n\n'
        '    throw v6\n\n'
        '    :cond_tassve_bound\n'
        '    .line 368\n'
        '    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J'
    )
    rps = replace_exact_once(rps, old_rps, new_rps, 'RemotePrintSpooler.bindLocked fast-fail')
    write_file(rps_path, rps)
    print('PATCHED RemotePrintSpooler.smali [PrintSpoolerFix]: fast-fail on bindServiceAsUser()==false')
'@

$tmpPy = Join-Path $script:M34WorkDir '_patch_services.py'
Write-UnixFile -Path $tmpPy -Content $patchPy
$subArg = ($SubPatches -join ',')
& python $tmpPy $smaliDir $subArg
$rc = $LASTEXITCODE
Remove-Item -Path $tmpPy -Force -ErrorAction SilentlyContinue
if ($rc -ne 0) { throw "services.jar smali patcher failed (rc=$rc)" }

Write-Output "[M3.4a Services] Assembling classes.dex (--api 19)..."
if (Test-Path $newDex) { Remove-Item -Path $newDex -Force }
& java -jar $script:M34SmaliJar a --api 19 -o $newDex $smaliDir
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $newDex)) { throw "smali assembly failed for services" }
Write-Output ("  classes.dex size: {0:N0} bytes" -f (Get-Item $newDex).Length)

Write-Output "[M3.4a Services] Repackaging services.jar..."
Repack-JarWithDex -BaseJar $backupJar -NewDex $newDex -OutJar $outJar

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $outJar -RemotePath '/system/framework/services.jar' -Mode '0644' -Owner 'root:root'
$null = Invoke-GuestSh -Serial $serial 'rm -f /system/framework/services.odex'
$null = Invoke-GuestSh -Serial $serial 'rm -rf /data/dalvik-cache/*'
Sync-AndRemountRo -Serial $serial
Write-Output "[M3.4a Services] Pushed patched services.jar, ensured services.odex absent, wiped /data/dalvik-cache/*"

if (-not $NoReboot) {
    Write-Output "[M3.4a Services] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 420 -SettleSeconds 12 -ForceRestart
    $null = Test-M34aBootHealth -Serial $serial

    $lmk = (Invoke-GuestSh -Serial $serial 'cat /sys/module/lowmemorykiller/parameters/minfree').Trim()
    $tuning = ((Invoke-GuestSh -Serial $serial 'dumpsys meminfo') -split "`n" | Where-Object { $_ -match 'Tuning:|Total RAM:|Free RAM:|Used RAM:' }) -join "`n"
    $sysPss = ((Invoke-GuestSh -Serial $serial 'dumpsys meminfo system') -split "`n" | Where-Object { $_ -match '^\s*TOTAL\s+' }) -join "`n"
    $log = Invoke-GuestSh -Serial $serial 'logcat -d -v threadtime'
    $printHits = @($log -split "`n" | Where-Object { $_ -match 'RemotePrintSpooler|PrintSpoolerService' })
    $atlasHits = @($log -split "`n" | Where-Object { $_ -match 'Atlas|AssetAtlas' })

    Write-Output "[M3.4a Services] LMK minfree: $lmk"
    Write-Output "[M3.4a Services] Memory:`n$tuning"
    Write-Output "[M3.4a Services] system_server: $sysPss"
    Write-Output "[M3.4a Services] PrintSpooler logcat hits: $($printHits.Count)"
    Write-Output "[M3.4a Services] AssetAtlas logcat hits: $($atlasHits.Count)"
    if ($printHits.Count -gt 0) { $printHits | ForEach-Object { Write-Output "  $_" } }
    if ($atlasHits.Count -gt 0) { $atlasHits | ForEach-Object { Write-Output "  $_" } }
}
