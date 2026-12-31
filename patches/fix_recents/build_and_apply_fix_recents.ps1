[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_recents'
$WorkDir = Join-Path $ArtifactsDir 'work\fix_recents'
$OrigDir = Join-Path $WorkDir 'orig'
$OutDir = Join-Path $WorkDir 'out'
$FwDir = Join-Path $WorkDir 'fw'
$DecSysui = Join-Path $WorkDir 'dec_sysui'
$SmaliSysui = Join-Path $WorkDir 'smali\sysui'
$SmaliServices = Join-Path $WorkDir 'smali\services'

$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$ApktoolJar = Join-Path $ToolsDir 'apktool_2.12.1.jar'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

$OrigSysui = Join-Path $OrigDir 'SystemUI.apk'
$OrigServices = Join-Path $OrigDir 'services.jar'
$OrigFwRes = Join-Path $OrigDir 'framework-res.apk'

foreach ($req in @($OrigSysui, $OrigServices, $OrigFwRes)) {
    if (-not (Test-Path $req)) {
        throw "Missing pulled live base file: $req"
    }
}

New-Item -ItemType Directory -Force -Path $OutDir, $FwDir | Out-Null

Write-Host "=== 1. Install framework-res & decompile live SystemUI.apk / services.jar ==="
& java -jar $ApktoolJar if -p $FwDir $OrigFwRes | Out-Null
if ($LASTEXITCODE -ne 0) { throw "apktool if failed" }

if (Test-Path $DecSysui) { Remove-Item -Recurse -Force $DecSysui }
if (Test-Path $SmaliSysui) { Remove-Item -Recurse -Force $SmaliSysui }
if (Test-Path $SmaliServices) { Remove-Item -Recurse -Force $SmaliServices }
New-Item -ItemType Directory -Force -Path $SmaliSysui, $SmaliServices | Out-Null

& java -jar $ApktoolJar d -f -s -p $FwDir -o $DecSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw "apktool d SystemUI failed" }

& java -jar $BaksmaliJar d -a 19 -o $SmaliSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw "baksmali SystemUI failed" }

& java -jar $BaksmaliJar d -a 19 -o $SmaliServices $OrigServices
if ($LASTEXITCODE -ne 0) { throw "baksmali services.jar failed" }

Write-Host "=== 2. Compile SystemUI Java (with PixelRecentsView) ==="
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
# Overlay ONLY compiled classes so existing live classes (e.g. CallChromeBridge) remain intact.
Copy-Item "$SysJava\smali\com\android\systemui\tassve\*" $DstSys -Recurse -Force
Write-Host "  Merged com.android.systemui.tassve OK"

Write-Host "=== 3. Compile services.jar Java (updated PixelScreenshotHelper) ==="
$SrvJava = Join-Path $WorkDir 'srv_java_build'
if (Test-Path $SrvJava) { Remove-Item -Recurse -Force $SrvJava }
New-Item -ItemType Directory -Force -Path "$SrvJava\classes", "$SrvJava\dex", "$SrvJava\smali" | Out-Null
$SFiles = @()
$SFiles += Get-ChildItem -Path (Join-Path $M47aDir 'services_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$SFiles += Get-ChildItem -Path (Join-Path $M47aDir 'services_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$SArg = Join-Path $SrvJava 'sources.txt'
[IO.File]::WriteAllLines($SArg, ($SFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))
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
if ($LASTEXITCODE -ne 0) { throw "baksmali services helper failed" }
Copy-Item "$SrvJava\smali\com\android\server\wm\*.smali" (Join-Path $SmaliServices 'com\android\server\wm') -Force
Write-Host "  Merged com.android.server.wm.Pixel* OK"

Write-Host "=== 4. Patch SystemUI & services.jar smali + anim XMLs ==="
& python (Join-Path $ScriptDir 'patch_fix_recents.py') $DecSysui $SmaliSysui $SmaliServices
if ($LASTEXITCODE -ne 0) { throw "patch_fix_recents.py failed" }

Write-Host "=== 5. Assemble & repack SystemUI.apk (ZIP_STORED 4-byte aligned arsc) ==="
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
    zout.writestr(zi, open(new_dex,'rb').read()); seen.add('classes.dex')
    zi = zipfile.ZipInfo('resources.arsc', date_time=(2026,12,31,0,0,0))
    zi.compress_type = zipfile.ZIP_STORED
    zi.extra = pad4(zout.fp, b'resources.arsc')
    zout.writestr(zi, res_map['resources.arsc']); seen.add('resources.arsc')
    for name in sorted(res_map):
        if name in seen: continue
        data = orig_png[name] if name in orig_png else res_map[name]
        zi = zipfile.ZipInfo(name, date_time=(2026,12,31,0,0,0))
        if name.endswith('.png'):
            zi.compress_type = zipfile.ZIP_STORED
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        else:
            zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, data); seen.add(name)
with zipfile.ZipFile(out_apk,'r') as zc:
    ai = zc.getinfo('resources.arsc')
    with open(out_apk,'rb') as fp:
        fp.seek(ai.header_offset+26); fl,el = struct.unpack('<HH', fp.read(4))
        off = ai.header_offset+30+fl+el
    assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0
print(f"SYSUI_FIX_RECENTS_OK size_b={os.path.getsize(out_apk)} arsc_mod4=0")
'@
[IO.File]::WriteAllText("$WorkDir\_repack_sysui.py", $repackSys, (New-Object Text.UTF8Encoding $false))
& python "$WorkDir\_repack_sysui.py" $OrigSysui $NewSysDex $SysResApk $OutSysui
if ($LASTEXITCODE -ne 0) { throw "SystemUI repack failed" }

Write-Host "=== 6. Assemble & repack services.jar ==="
$NewSrvDex = Join-Path $WorkDir 'services_classes.dex'
if (Test-Path $NewSrvDex) { Remove-Item -Force $NewSrvDex }
& java -jar $SmaliJar a -a 19 -o $NewSrvDex $SmaliServices
if ($LASTEXITCODE -ne 0) { throw "smali assemble services.jar failed" }
$OutSrv = Join-Path $OutDir 'services.jar'
& python -c "
import zipfile, sys
src, dex, dst = sys.argv[1:4]
with zipfile.ZipFile(src,'r') as zi, zipfile.ZipFile(dst,'w') as zo:
    for info in zi.infolist():
        if info.filename == 'classes.dex':
            z = zipfile.ZipInfo('classes.dex', date_time=(2026,12,31,0,0,0))
            z.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(z, open(dex,'rb').read())
        else:
            zo.writestr(info, zi.read(info.filename))
print('SERVICES_JAR_OK')
" $OrigServices $NewSrvDex $OutSrv
if ($LASTEXITCODE -ne 0) { throw "services.jar repack failed" }

if ($BuildOnly) {
    Write-Host "BUILD_FIX_RECENTS_ONLY_OK"
    exit 0
}

Write-Host "=== 7. Deploy to $AvdName ($Serial) ==="
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Backup manifest missing: $BackupDir\manifest.json"
}

Enable-SystemRw -Serial $Serial
foreach ($item in @(
    @{ local = $OutSrv;   remote = '/system/framework/services.jar' },
    @{ local = $OutSysui; remote = '/system/priv-app/SystemUI.apk' }
)) {
    $tmp = "$($item.remote).fix_recents_new"
    Push-GuestFile -Serial $Serial -LocalPath $item.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($item.remote)' && chmod 0644 '$($item.remote)' && chown root:root '$($item.remote)'"
    Write-Host ("DEPLOYED {0} ({1:N0} B)" -f $item.remote, (Get-Item $item.local).Length)
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*services.jar* /data/dalvik-cache/*SystemUI.apk*"
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [fix_recents] DEPLOY COMPLETE (cold reboot next) ==="
