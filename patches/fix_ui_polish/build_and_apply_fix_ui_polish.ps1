[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [string]$BackupName = 'backups_fix_ui_polish2',
    [string]$WorkName = 'fix_ui_polish2',
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$BackupDir = Join-Path $ArtifactsDir $BackupName
$WorkDir = Join-Path $ArtifactsDir "work\$WorkName"
$OrigDir = Join-Path $WorkDir 'orig'
$OutDir = Join-Path $WorkDir 'out'
$FwDir = Join-Path $WorkDir 'fw'
$DecSysui = Join-Path $WorkDir 'dec_sysui'
$SmaliSysui = Join-Path $WorkDir 'smali\sysui'
$SmaliKg = Join-Path $WorkDir 'smali\kg'

$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$ApktoolJar = Join-Path $ToolsDir 'apktool_2.12.1.jar'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

$OrigSysui = Join-Path $OrigDir 'SystemUI.apk'
$OrigKg = Join-Path $OrigDir 'Keyguard.apk'
$OrigFwRes = Join-Path $OrigDir 'framework-res.apk'

foreach ($req in @($OrigSysui, $OrigKg, $OrigFwRes)) {
    if (-not (Test-Path $req)) { throw "Missing staged base file: $req" }
}
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Missing backup manifest: $BackupDir\manifest.json"
}

New-Item -ItemType Directory -Force -Path $OutDir, $FwDir | Out-Null

Write-Host "=== 1. Install framework-res & decompile live SystemUI.apk / Keyguard.apk ==="
& java -jar $ApktoolJar if -p $FwDir $OrigFwRes | Out-Null
if ($LASTEXITCODE -ne 0) { throw "apktool if failed" }

foreach ($d in @($DecSysui, $SmaliSysui, $SmaliKg)) {
    if (Test-Path $d) { Remove-Item -Recurse -Force $d }
}
New-Item -ItemType Directory -Force -Path $SmaliSysui, $SmaliKg | Out-Null

& java -jar $ApktoolJar d -f -s -p $FwDir -o $DecSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw "apktool d SystemUI failed" }

& java -jar $BaksmaliJar d -a 19 -o $SmaliSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw "baksmali SystemUI failed" }

& java -jar $BaksmaliJar d -a 19 -o $SmaliKg $OrigKg
if ($LASTEXITCODE -ne 0) { throw "baksmali Keyguard failed" }

Write-Host "=== 2. Compile SystemUI Java (expandable notifs) ==="
$SysJava = Join-Path $WorkDir 'sysui_java_build'
if (Test-Path $SysJava) { Remove-Item -Recurse -Force $SysJava }
New-Item -ItemType Directory -Force -Path "$SysJava\classes", "$SysJava\dex", "$SysJava\smali" | Out-Null
$JFiles = @()
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $SysJava 'sources.txt'
[IO.File]::WriteAllLines($ArgFile, ($JFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$SysJava\classes" "@$ArgFile" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac sysui failed ($jRc)" }

$SysClassesJar = Join-Path $SysJava 'tassve_classes.jar'
& jar cf $SysClassesJar -C "$SysJava\classes" 'com/android/systemui/tassve'
if ($LASTEXITCODE -ne 0) { throw "jar sysui classes failed" }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$SysJava\dex" $SysClassesJar 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 sysui failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$SysJava\smali" "$SysJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali sysui helper failed" }
$DstSys = Join-Path $SmaliSysui 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $DstSys | Out-Null
Copy-Item "$SysJava\smali\com\android\systemui\tassve\*" $DstSys -Recurse -Force
Write-Host "  Merged com.android.systemui.tassve OK"

Write-Host "=== 2b. Compile Keyguard Java (full-screen host tint hook) ==="
$M46aDir = Join-Path $RepoRoot 'patches\m4_6a'
$KgJava = Join-Path $WorkDir 'kg_java_build'
if (Test-Path $KgJava) { Remove-Item -Recurse -Force $KgJava }
New-Item -ItemType Directory -Force -Path "$KgJava\classes", "$KgJava\dex", "$KgJava\smali" | Out-Null
$KgFiles = @()
$KgFiles += Get-ChildItem -Path (Join-Path $M46aDir 'kg_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$KgFiles += Get-ChildItem -Path (Join-Path $M46aDir 'kg_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$KgArg = Join-Path $KgJava 'sources.txt'
[IO.File]::WriteAllLines($KgArg, ($KgFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$kjOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$KgJava\classes" "@$KgArg" 2>&1 | Out-String)
$kjRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($kjRc -ne 0) { Write-Host $kjOut; throw "javac keyguard failed ($kjRc)" }

$KgClassesJar = Join-Path $KgJava 'tassve_kg_classes.jar'
& jar cf $KgClassesJar -C "$KgJava\classes" 'com/android/keyguard/tassve'
if ($LASTEXITCODE -ne 0) { throw "jar keyguard classes failed" }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$kdOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$KgJava\dex" $KgClassesJar 2>&1 | Out-String)
$kdRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($kdRc -ne 0) { Write-Host $kdOut; throw "d8 keyguard failed ($kdRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$KgJava\smali" "$KgJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali keyguard helper failed" }
$DstKg = Join-Path $SmaliKg 'com\android\keyguard\tassve'
New-Item -ItemType Directory -Force -Path $DstKg | Out-Null
Copy-Item "$KgJava\smali\com\android\keyguard\tassve\*" $DstKg -Recurse -Force
Write-Host "  Merged com.android.keyguard.tassve OK"

Write-Host "=== 3. Patch SystemUI & Keyguard smali + SystemUI res ==="
& python (Join-Path $ScriptDir 'patch_ui_polish.py') $DecSysui $SmaliSysui $SmaliKg
if ($LASTEXITCODE -ne 0) { throw "patch_ui_polish.py failed" }

Write-Host "=== 4. Assemble & repack SystemUI.apk (ZIP_STORED 4-byte aligned arsc) ==="
$NewSysDex = Join-Path $WorkDir 'sysui_classes.dex'
if (Test-Path $NewSysDex) { Remove-Item -Force $NewSysDex }
& java -jar $SmaliJar a -a 19 -o $NewSysDex $SmaliSysui
if ($LASTEXITCODE -ne 0) { throw "smali assemble SystemUI failed" }

$SysResApk = Join-Path $WorkDir 'sysui_res.apk'
if (Test-Path $SysResApk) { Remove-Item -Force $SysResApk }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $ApktoolJar b -p $FwDir -o $SysResApk $DecSysui 2>&1 | Out-String)
$bRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($bRc -ne 0 -or -not (Test-Path $SysResApk)) { Write-Host $bOut; throw "apktool b SystemUI failed" }

$OutSysui = Join-Path $OutDir 'SystemUI.apk'
$repackSys = @'
import os, struct, sys, zipfile
orig_apk, new_dex, res_apk, out_apk = sys.argv[1:5]
with zipfile.ZipFile(res_apk, 'r') as zr:
    res_map = {n: zr.read(n) for n in zr.namelist() if n == 'resources.arsc' or n.startswith('res/')}
with zipfile.ZipFile(orig_apk, 'r') as zo:
    orig_meta = {n: zo.read(n) for n in zo.namelist() if n.startswith('META-INF/') or n == 'AndroidManifest.xml'}
    orig_png = {n: zo.read(n) for n in zo.namelist() if n.endswith('.png')}
def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)
with zipfile.ZipFile(out_apk, 'w') as zout:
    seen = set()
    for name in sorted(orig_meta):
        zi = zipfile.ZipInfo(name, date_time=(2026,12,31,0,0,0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, orig_meta[name]); seen.add(name)
    zi = zipfile.ZipInfo('classes.dex', date_time=(2026,12,31,0,0,0))
    zi.compress_type = zipfile.ZIP_DEFLATED
    zout.writestr(zi, open(new_dex, 'rb').read()); seen.add('classes.dex')
    for name in sorted(res_map):
        if name in seen: continue
        data = orig_png[name] if name in orig_png else res_map[name]
        zi = zipfile.ZipInfo(name, date_time=(2026,12,31,0,0,0))
        if name == 'resources.arsc' or name.endswith('.png'):
            zi.compress_type = zipfile.ZIP_STORED
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        else:
            zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, data); seen.add(name)
with zipfile.ZipFile(out_apk, 'r') as zc:
    ai = zc.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(ai.header_offset + 26)
        fnl, exl = struct.unpack('<HH', fp.read(4))
        off = ai.header_offset + 30 + fnl + exl
        assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'arsc bad: {ai.compress_type} off={off}'
print(f'REPACK_SYSUI_OK size={os.path.getsize(out_apk)}')
'@
$repackSysPy = Join-Path $WorkDir '_repack_sysui.py'
[IO.File]::WriteAllText($repackSysPy, $repackSys, (New-Object Text.UTF8Encoding $false))
& python $repackSysPy $OrigSysui $NewSysDex $SysResApk $OutSysui
if ($LASTEXITCODE -ne 0) { throw "repack SystemUI failed" }

Write-Host "=== 5. Assemble & repack Keyguard.apk ==="
$NewKgDex = Join-Path $WorkDir 'kg_classes.dex'
if (Test-Path $NewKgDex) { Remove-Item -Force $NewKgDex }
& java -jar $SmaliJar a -a 19 -o $NewKgDex $SmaliKg
if ($LASTEXITCODE -ne 0) { throw "smali assemble Keyguard failed" }

$OutKg = Join-Path $OutDir 'Keyguard.apk'
$repackKg = @'
import os, struct, sys, zipfile
orig_apk, new_dex, out_apk = sys.argv[1:4]
def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)
with zipfile.ZipFile(orig_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
    for item in zin.infolist():
        name = item.filename
        data = open(new_dex, 'rb').read() if name == 'classes.dex' else zin.read(name)
        zi = zipfile.ZipInfo(name, date_time=item.date_time)
        zi.compress_type = item.compress_type
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zi.extra = b''
        if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.png')):
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        zout.writestr(zi, data)
print(f'REPACK_KG_OK size={os.path.getsize(out_apk)}')
'@
$repackKgPy = Join-Path $WorkDir '_repack_kg.py'
[IO.File]::WriteAllText($repackKgPy, $repackKg, (New-Object Text.UTF8Encoding $false))
& python $repackKgPy $OrigKg $NewKgDex $OutKg
if ($LASTEXITCODE -ne 0) { throw "repack Keyguard failed" }

Write-Host "=== 6. Build TassVELauncher.apk, TassVESettings.apk, TassVEStyle.apk ==="
$OutLauncher = Join-Path $OutDir 'TassVELauncher.apk'
$OutSettings = Join-Path $OutDir 'TassVESettings.apk'
$OutStyle = Join-Path $OutDir 'TassVEStyle.apk'
& (Join-Path $RepoRoot 'patches\m4_3\build_launcher.ps1') -OutApk $OutLauncher
if ($LASTEXITCODE -ne 0) { throw "build_launcher failed" }
& (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -App settings -OutApk $OutSettings
if ($LASTEXITCODE -ne 0) { throw "build settings failed" }
& (Join-Path $RepoRoot 'patches\m4_4\build_style.ps1') -OutApk $OutStyle
if ($LASTEXITCODE -ne 0) { throw "build style failed" }

if ($BuildOnly) {
    Write-Host "=== BUILD_ONLY COMPLETE ==="
    return
}

Write-Host "=== 7. Deploy all 5 APKs to $AvdName ==="
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial

$deployList = @(
    @{ local = $OutSysui;    remote = '/system/priv-app/SystemUI.apk';       dex = '*SystemUI.apk@classes.dex' },
    @{ local = $OutKg;       remote = '/system/priv-app/Keyguard.apk';       dex = '*Keyguard.apk@classes.dex' },
    @{ local = $OutLauncher; remote = '/system/priv-app/TassVELauncher.apk'; dex = '*TassVELauncher.apk@classes.dex' },
    @{ local = $OutSettings; remote = '/system/priv-app/TassVESettings.apk'; dex = '*TassVESettings.apk@classes.dex' },
    @{ local = $OutStyle;    remote = '/system/priv-app/TassVEStyle.apk';    dex = '*TassVEStyle.apk@classes.dex' }
)

foreach ($f in $deployList) {
    $tmp = "$($f.remote).fix_uip_new"
    Push-GuestFile -Serial $Serial -LocalPath $f.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $f.local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($f.remote) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remote)' && chmod 644 '$($f.remote)' && chown root:root '$($f.remote)' && rm -f /data/dalvik-cache/$($f.dex)"
    Write-Host ("  DEPLOYED {0} ({1:N0} B)" -f $f.remote, $locSz)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [fix_ui_polish] DEPLOY COMPLETE (cold reboot next) ==="
