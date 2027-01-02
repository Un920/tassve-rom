[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'

if ($Serial -eq '52037214fa0114c3' -or $Serial -notmatch '^emulator-\d+$') {
    throw "REFUSED: Serial must be an emulator, got '$Serial'"
}

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_8'
$BackupSysDir = Join-Path $BackupDir 'system'
$BackupSrcDir = Join-Path $BackupDir 'src'
$ManifestPath = Join-Path $BackupDir 'manifest.json'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_8'
$OutDir = Join-Path $WorkDir 'out'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$D8Bat = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'
$OptPy = Join-Path $ScriptDir 'optimize_apk.py'

$Targets = @(
    @{ name = 'services.jar';       remote = '/system/framework/services.jar' },
    @{ name = 'framework-res.apk';  remote = '/system/framework/framework-res.apk' },
    @{ name = 'SystemUI.apk';       remote = '/system/priv-app/SystemUI.apk' },
    @{ name = 'TassVESettings.apk'; remote = '/system/priv-app/TassVESettings.apk' },
    @{ name = 'Keyguard.apk';       remote = '/system/priv-app/Keyguard.apk' },
    @{ name = 'Settings.apk';       remote = '/system/priv-app/Settings.apk' },
    @{ name = 'Dialer.apk';         remote = '/system/priv-app/Dialer.apk' },
    @{ name = 'Contacts.apk';       remote = '/system/priv-app/Contacts.apk' },
    @{ name = 'Mms.apk';            remote = '/system/priv-app/Mms.apk' },
    @{ name = 'TeleService.apk';    remote = '/system/priv-app/TeleService.apk' },
    @{ name = 'LatinIME.apk';       remote = '/system/app/LatinIME.apk' }
)

New-Item -ItemType Directory -Force -Path $BackupSysDir, $BackupSrcDir, $OutDir | Out-Null

Write-Host "=== [1/5] Ensure $AvdName booted on $Serial ==="
$Serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 5

Write-Host "=== [2/5] Backup live system binaries into $BackupDir ==="
if (-not (Test-Path $ManifestPath)) {
    $entries = @()
    foreach ($t in $Targets) {
        $dst = Join-Path $BackupSysDir $t.name
        Pull-GuestFile -Serial $Serial -RemotePath $t.remote -LocalPath $dst
        $sz = (Get-Item $dst).Length
        $hash = (Get-FileHash $dst -Algorithm SHA256).Hash
        $entries += [pscustomobject]@{
            name   = $t.name
            remote = $t.remote
            local  = $dst
            bytes  = $sz
            sha256 = $hash
        }
        Write-Host ("  BACKUP {0,-20} {1,10:N0} B  {2}" -f $t.name, $sz, $hash.Substring(0, 12))
    }
    $manifest = [pscustomobject]@{
        milestone = 'm4_8'
        avdName   = $AvdName
        created   = (Get-Date).ToUniversalTime().ToString('o')
        files     = $entries
    }
    $Utf8 = New-Object System.Text.UTF8Encoding $false
    [System.IO.File]::WriteAllText($ManifestPath, ($manifest | ConvertTo-Json -Depth 6) + "`n", $Utf8)
    Write-Host "  Wrote $ManifestPath"
} else {
    Write-Host "  Existing backup manifest preserved: $ManifestPath"
}

Write-Host "=== [3/5] Build patched jars/APKs & optimize ==="

# 3a. services.jar (PixelScreenshotHelper IS_QEMU latch guard)
Write-Host "  -> services.jar"
$OrigSrv = Join-Path $BackupSysDir 'services.jar'
$SmaliSrv = Join-Path $WorkDir 'smali_services'
$SrvJava = Join-Path $WorkDir 'srv_java'
if (Test-Path $SmaliSrv) { Remove-Item -Recurse -Force $SmaliSrv }
if (Test-Path $SrvJava) { Remove-Item -Recurse -Force $SrvJava }
New-Item -ItemType Directory -Force -Path $SmaliSrv, "$SrvJava\classes", "$SrvJava\dex", "$SrvJava\smali" | Out-Null

& java -jar $BaksmaliJar d -a 19 -o $SmaliSrv $OrigSrv
if ($LASTEXITCODE -ne 0) { throw 'baksmali services.jar failed' }

$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
$SFiles = @()
$SFiles += Get-ChildItem -Path (Join-Path $M47aDir 'services_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$SFiles += Get-ChildItem -Path (Join-Path $M47aDir 'services_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$SArg = Join-Path $SrvJava 'sources.txt'
[IO.File]::WriteAllLines($SArg, ($SFiles | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }), (New-Object Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$SrvJava\classes" "@$SArg" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac services failed ($jRc)" }

$OnlySrv = Get-ChildItem -Path "$SrvJava\classes\com\android\server\wm" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$SrvJava\dex" @OnlySrv 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 services failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$SrvJava\smali" "$SrvJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw 'baksmali services helper failed' }

Copy-Item "$SrvJava\smali\com\android\server\wm\PixelScreenshotHelper*.smali" (Join-Path $SmaliSrv 'com\android\server\wm') -Force

$SrvDex = Join-Path $WorkDir 'services_classes.dex'
if (Test-Path $SrvDex) { Remove-Item -Force $SrvDex }
& java -jar $SmaliJar a -a 19 -o $SrvDex $SmaliSrv
if ($LASTEXITCODE -ne 0) { throw 'smali assemble services.jar failed' }

$OutSrv = Join-Path $OutDir 'services.jar'
$repackSrvPy = @'
import os, struct, sys, zipfile
orig_jar, new_dex, out_jar = sys.argv[1], sys.argv[2], sys.argv[3]
dex_bytes = open(new_dex, 'rb').read()
mth = struct.unpack_from('<I', dex_bytes, 88)[0]
assert mth < 65535, f'services.jar exceeded 65535 methods: {mth}'
with zipfile.ZipFile(orig_jar, 'r') as zin, zipfile.ZipFile(out_jar, 'w') as zout:
    seen = set()
    for info in zin.infolist():
        if info.filename in seen: continue
        seen.add(info.filename)
        data = dex_bytes if info.filename == 'classes.dex' else zin.read(info.filename)
        zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        zi.compress_type = info.compress_type
        zi.external_attr = info.external_attr
        zi.create_system = info.create_system
        zi.flag_bits = info.flag_bits & ~0x8
        zout.writestr(zi, data)
print(f'REPACK_SRV_OK methods={mth}/65535 out_bytes={os.path.getsize(out_jar)}')
'@
$repackSrvPyFile = Join-Path $WorkDir '_repack_srv.py'
Write-UnixFile -Path $repackSrvPyFile -Content $repackSrvPy
& python $repackSrvPyFile $OrigSrv $SrvDex $OutSrv
if ($LASTEXITCODE -ne 0) { throw 'repack services.jar failed' }

# 3b. SystemUI.apk (PixelShadeView FEATURE_WIFI fix + safe high-DPI prune + 4-byte align)
Write-Host "  -> SystemUI.apk"
$OrigSysui = Join-Path $BackupSysDir 'SystemUI.apk'
$SmaliSysui = Join-Path $WorkDir 'smali_sysui'
$SysJava = Join-Path $WorkDir 'sysui_java'
if (Test-Path $SmaliSysui) { Remove-Item -Recurse -Force $SmaliSysui }
if (Test-Path $SysJava) { Remove-Item -Recurse -Force $SysJava }
New-Item -ItemType Directory -Force -Path $SmaliSysui, "$SysJava\classes", "$SysJava\dex", "$SysJava\smali" | Out-Null

& java -jar $BaksmaliJar d -a 19 -o $SmaliSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw 'baksmali SystemUI failed' }

$JFiles = @()
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JArg = Join-Path $SysJava 'sources.txt'
[IO.File]::WriteAllLines($JArg, ($JFiles | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }), (New-Object Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$SysJava\classes" "@$JArg" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac SystemUI failed ($jRc)" }

$SysJar = Join-Path $SysJava 'tassve_classes.jar'
& jar cf $SysJar -C "$SysJava\classes" 'com/android/systemui/tassve'
if ($LASTEXITCODE -ne 0) { throw 'jar SystemUI failed' }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$SysJava\dex" $SysJar 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 SystemUI failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$SysJava\smali" "$SysJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw 'baksmali SystemUI helper failed' }

# Overlay ONLY compiled classes (never delete dir first so CallChromeBridge/TassveIncomingPopup stay intact).
$DstSys = Join-Path $SmaliSysui 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $DstSys | Out-Null
Copy-Item "$SysJava\smali\com\android\systemui\tassve\*" $DstSys -Recurse -Force

$SysDex = Join-Path $WorkDir 'sysui_classes.dex'
if (Test-Path $SysDex) { Remove-Item -Force $SysDex }
& java -jar $SmaliJar a -a 19 -o $SysDex $SmaliSysui
if ($LASTEXITCODE -ne 0) { throw 'smali assemble SystemUI failed' }

$OutSysui = Join-Path $OutDir 'SystemUI.apk'
& python $OptPy $OrigSysui $OutSysui --dex $SysDex --prune-high-dpi
if ($LASTEXITCODE -ne 0) { throw 'optimize_apk SystemUI failed' }

# 3c. TassVESettings.apk (NetworkPages / ConnectivityPages FEATURE_WIFI fix)
Write-Host "  -> TassVESettings.apk"
& (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -App settings
$BuiltSettings = Join-Path $ArtifactsDir 'work\m4_6b\out\TassVESettings.apk'
if (-not (Test-Path $BuiltSettings)) { throw "Missing built TassVESettings.apk: $BuiltSettings" }
$OutTassveSettings = Join-Path $OutDir 'TassVESettings.apk'
Copy-Item $BuiltSettings $OutTassveSettings -Force
$jsOut = (& jarsigner -verify $OutTassveSettings 2>&1 | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or $jsOut -notmatch 'jar verified') {
    throw "jarsigner verify failed for TassVESettings.apk: $jsOut"
}
Write-Host "  TassVESettings.apk verified ($((Get-Item $OutTassveSettings).Length) B)"

# 3d. Safe high-DPI prune + universal 4-byte ZIP_STORED alignment for remaining 8 patched stock APKs
foreach ($apk in @('framework-res.apk', 'Keyguard.apk', 'Settings.apk', 'LatinIME.apk', 'Dialer.apk', 'Contacts.apk', 'Mms.apk', 'TeleService.apk')) {
    Write-Host "  -> $apk"
    $inA = Join-Path $BackupSysDir $apk
    $outA = Join-Path $OutDir $apk
    & python $OptPy $inA $outA --prune-high-dpi
    if ($LASTEXITCODE -ne 0) { throw "optimize_apk failed on $apk" }
}

# 3e. CM11 / real-hardware init.d bridge
$InitDScript = @'
#!/system/bin/sh
# TassVE M4.8 CM11/real-hardware init.d bridge for VM/LMK/IO tuning.
if [ "$(getprop sys.tassve.tuned 2>/dev/null)" = "1" ]; then
    exit 0
fi
if [ -x /system/etc/tassve_tune.sh ]; then
    /system/etc/tassve_tune.sh
fi
'@ -replace "`r`n", "`n"
$InitDLocal = Join-Path $OutDir '99tassve_tune'
Write-UnixFile -Path $InitDLocal -Content ($InitDScript + "`n")

Write-Host "=== [4/5] Deploy atomically to $Serial ==="
Enable-SystemRw -Serial $Serial
foreach ($t in $Targets) {
    $local = Join-Path $OutDir $t.name
    $tmp = "$($t.remote).m4_8_new"
    $locSz = (Get-Item $local).Length
    Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($t.name) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($t.remote)' && chmod 644 '$($t.remote)' && chown root:root '$($t.remote)'"
    Write-Host ("  DEPLOYED {0,-20} {1,10:N0} B" -f $t.name, $locSz)
}

$null = Invoke-GuestSh -Serial $Serial -Cmd 'mkdir -p /system/etc/init.d && chmod 755 /system/etc/init.d && chown root:root /system/etc/init.d'
Push-GuestFile -Serial $Serial -LocalPath $InitDLocal -RemotePath '/system/etc/init.d/99tassve_tune' -Mode '0755' -Owner 'root:root'
Write-Host "  DEPLOYED /system/etc/init.d/99tassve_tune (0755 root:root)"

# Wipe dalvik-cache (required for BOOTCLASSPATH services.jar + updated framework-res/APKs)
# and clean stale temp captures / old tombstones.
$null = Invoke-GuestSh -Serial $Serial -Cmd 'rm -rf /data/dalvik-cache/* /data/local/tmp/* /data/tombstones/tombstone_*'
Sync-AndRemountRo -Serial $Serial

# Disable legacy Dialer entry point ONLY (preserve InCallActivity, CallDetailActivity, receivers, TeleService).
$disOut = (Invoke-GuestSh -Serial $Serial -Cmd 'pm disable com.android.dialer/com.android.dialer.DialtactsActivity').Trim()
Write-Host "  $disOut"
if ($disOut -notmatch 'new state:\s*disabled') {
    Write-Warning "Unexpected pm disable output: $disOut"
}
$prCheck = Invoke-GuestSh -Serial $Serial -Cmd 'cat /data/system/users/0/package-restrictions.xml'
if ($prCheck -match 'InCallActivity') {
    throw 'SAFETY VIOLATION: InCallActivity appears in package-restrictions.xml!'
}

Write-Host "=== [5/5] Finish ==="
if (-not $NoReboot) {
    Write-Host "  Cold rebooting $AvdName for Boot #1 Dalvik dexopt..."
    $Serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 420 -SettleSeconds 15 -ForceRestart
    Write-Host "  Boot #1 OK on $Serial"
}
Write-Host "M4_8_APPLY_OK"
