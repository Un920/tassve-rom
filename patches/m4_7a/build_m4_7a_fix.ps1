[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7a_fix'
$OutDir = Join-Path $WorkDir 'out'
$FwDir = Join-Path $WorkDir 'fw'
$DecSysui = Join-Path $WorkDir 'dec_sysui'
$SmaliSysui = Join-Path $WorkDir 'smali\sysui'
$SmaliServices = Join-Path $WorkDir 'smali\services'
$OrigSysui = Join-Path $WorkDir 'orig\SystemUI.apk'
$OrigServices = Join-Path $WorkDir 'orig\services.jar'
$OrigFwRes = Join-Path $WorkDir 'orig\framework-res.apk'

$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$AaptExe = Join-Path $SdkBuildTools 'aapt.exe'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$ApktoolJar = Join-Path $ToolsDir 'apktool_2.12.1.jar'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

Write-Host "=== 1. Compile SystemUI Java (PixelShadeView + PixelPathInterpolator + Recents) ==="
$SysJava = Join-Path $WorkDir 'sysui_java_build'
if (Test-Path $SysJava) { Remove-Item -Recurse -Force $SysJava }
New-Item -ItemType Directory -Force -Path "$SysJava\classes", "$SysJava\dex", "$SysJava\smali" | Out-Null
$JFiles = @()
$JFiles += Get-ChildItem -Path (Join-Path $ScriptDir 'sysui_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JFiles += Get-ChildItem -Path (Join-Path $ScriptDir 'sysui_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $SysJava 'sources.txt'
[IO.File]::WriteAllLines($ArgFile, ($JFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$SysJava\classes" "@$ArgFile" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac sysui failed ($jRc)" }

$OnlyOur = Get-ChildItem -Path "$SysJava\classes\com\android\systemui\tassve" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$SysJava\dex" @OnlyOur 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 sysui failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$SysJava\smali" "$SysJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali sysui helper failed" }
$DstSys = Join-Path $SmaliSysui 'com\android\systemui\tassve'
if (Test-Path $DstSys) { Remove-Item -Recurse -Force $DstSys }
New-Item -ItemType Directory -Force -Path $DstSys | Out-Null
Copy-Item "$SysJava\smali\com\android\systemui\tassve\*" $DstSys -Recurse -Force
Write-Host "  Merged com.android.systemui.tassve OK"

Write-Host "=== 2. Compile services.jar Java (PixelPathInterpolator + PixelTransitions) ==="
$SrvJava = Join-Path $WorkDir 'srv_java_build'
if (Test-Path $SrvJava) { Remove-Item -Recurse -Force $SrvJava }
New-Item -ItemType Directory -Force -Path "$SrvJava\classes", "$SrvJava\dex", "$SrvJava\smali" | Out-Null
$SFiles = Get-ChildItem -Path (Join-Path $ScriptDir 'services_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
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

Write-Host "=== 3. Patch SystemUI + services.jar smali & XML ==="
& python (Join-Path $ScriptDir 'patch_m4_7a_fix.py') $DecSysui $SmaliSysui $SmaliServices
if ($LASTEXITCODE -ne 0) { throw "patch_m4_7a_fix.py failed" }

Write-Host "=== 4. Assemble & repack SystemUI.apk ==="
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
    # Keep original crisp Material Symbols PNGs intact from live SystemUI.apk
    orig_png = {n: zo.read(n) for n in zo.namelist() if n.endswith('.png')}
def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)
with zipfile.ZipFile(out_apk, 'w') as zout:
    seen = set()
    for name in sorted(orig_meta):
        zi = zipfile.ZipInfo(name, date_time=(2026,12,28,0,0,0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, orig_meta[name]); seen.add(name)
    zi = zipfile.ZipInfo('classes.dex', date_time=(2026,12,28,0,0,0))
    zi.compress_type = zipfile.ZIP_DEFLATED
    zout.writestr(zi, open(new_dex,'rb').read()); seen.add('classes.dex')
    zi = zipfile.ZipInfo('resources.arsc', date_time=(2026,12,28,0,0,0))
    zi.compress_type = zipfile.ZIP_STORED
    zi.extra = pad4(zout.fp, b'resources.arsc')
    zout.writestr(zi, res_map['resources.arsc']); seen.add('resources.arsc')
    for name in sorted(res_map):
        if name in seen: continue
        data = orig_png[name] if name in orig_png else res_map[name]
        zi = zipfile.ZipInfo(name, date_time=(2026,12,28,0,0,0))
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
print(f"SYSUI_FIX_REPACK_OK size_b={os.path.getsize(out_apk)} arsc_mod4=0")
'@
[IO.File]::WriteAllText("$WorkDir\_repack_sysui.py", $repackSys, (New-Object Text.UTF8Encoding $false))
& python "$WorkDir\_repack_sysui.py" $OrigSysui $NewSysDex $SysResApk $OutSysui
if ($LASTEXITCODE -ne 0) { throw "SystemUI repack failed" }

Write-Host "=== 5. Assemble & repack services.jar ==="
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
            z = zipfile.ZipInfo('classes.dex', date_time=(2026,12,28,0,0,0))
            z.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(z, open(dex,'rb').read())
        else:
            zo.writestr(info, zi.read(info.filename))
print('SERVICES_JAR_OK')
" $OrigServices $NewSrvDex $OutSrv
if ($LASTEXITCODE -ne 0) { throw "services.jar repack failed" }

Write-Host "=== 6. Rebuild framework-res.apk AOSP-15 fallback XMLs ==="
$AnimDir = Join-Path $WorkDir 'anim_dummy'
if (Test-Path $AnimDir) { Remove-Item -Recurse -Force $AnimDir }
New-Item -ItemType Directory -Force -Path "$AnimDir\res\anim" | Out-Null
[IO.File]::WriteAllText("$AnimDir\AndroidManifest.xml", '<?xml version="1.0" encoding="utf-8"?><manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.tassve.animdummy"><application /></manifest>', (New-Object Text.UTF8Encoding $false))

$anims = @{
    # Shared X-Axis fallbacks matching AOSP 15 (services.jar applies true M3 Emphasized PathInterpolator!)
    'activity_open_enter.xml' = '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:fromXDelta="12.0%" android:toXDelta="0.0%" /><alpha android:interpolator="@android:interpolator/linear" android:startOffset="40" android:duration="110" android:fromAlpha="0.0" android:toAlpha="1.0" /></set>'
    'activity_open_exit.xml'  = '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:fromXDelta="0.0%" android:toXDelta="-10.0%" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:fromAlpha="1.0" android:toAlpha="0.52" /></set>'
    'activity_close_enter.xml'= '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:fromXDelta="-10.0%" android:toXDelta="0.0%" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:fromAlpha="0.52" android:toAlpha="1.0" /></set>'
    'activity_close_exit.xml' = '<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android"><translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:fromXDelta="0.0%" android:toXDelta="12.0%" /><alpha android:interpolator="@android:interpolator/linear" android:startOffset="35" android:duration="120" android:fromAlpha="1.0" android:toAlpha="0.0" /></set>'
    'task_open_enter.xml'     = '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:pivotX="50%" android:pivotY="50%" android:fromXScale="0.86" android:toXScale="1.0" android:fromYScale="0.86" android:toYScale="1.0" /><alpha android:interpolator="@android:interpolator/linear" android:duration="140" android:fromAlpha="0.0" android:toAlpha="1.0" /></set>'
    'task_open_exit.xml'      = '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:pivotX="50%" android:pivotY="50%" android:fromXScale="1.0" android:toXScale="0.92" android:fromYScale="1.0" android:toYScale="0.92" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="320" android:fromAlpha="1.0" android:toAlpha="0.55" /></set>'
    'task_close_enter.xml'    = '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:pivotX="50%" android:pivotY="50%" android:fromXScale="0.92" android:toXScale="1.0" android:fromYScale="0.92" android:toYScale="1.0" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="300" android:fromAlpha="0.55" android:toAlpha="1.0" /></set>'
    'task_close_exit.xml'     = '<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="320" android:pivotX="50%" android:pivotY="50%" android:fromXScale="1.0" android:toXScale="0.84" android:fromYScale="1.0" android:toYScale="0.84" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.0" /></set>'
    'wallpaper_open_enter.xml'= '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:pivotX="50%" android:pivotY="50%" android:fromXScale="1.06" android:toXScale="1.0" android:fromYScale="1.06" android:toYScale="1.0" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:fromAlpha="0.70" android:toAlpha="1.0" /></set>'
    'wallpaper_open_exit.xml' = '<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="300" android:pivotX="50%" android:pivotY="50%" android:fromXScale="1.0" android:toXScale="0.84" android:fromYScale="1.0" android:toYScale="0.84" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.0" /></set>'
    'wallpaper_close_enter.xml'='<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:pivotX="50%" android:pivotY="50%" android:fromXScale="0.86" android:toXScale="1.0" android:fromYScale="0.86" android:toYScale="1.0" /><alpha android:interpolator="@android:interpolator/linear" android:duration="140" android:fromAlpha="0.0" android:toAlpha="1.0" /></set>'
    'wallpaper_close_exit.xml'= '<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android"><scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="350" android:pivotX="50%" android:pivotY="50%" android:fromXScale="1.0" android:toXScale="0.92" android:fromYScale="1.0" android:toYScale="0.92" /><alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="320" android:fromAlpha="1.0" android:toAlpha="0.55" /></set>'
}
foreach ($k in $anims.Keys) {
    [IO.File]::WriteAllText("$AnimDir\res\anim\$k", "<?xml version=`"1.0`" encoding=`"utf-8`"?>`n$($anims[$k])", (New-Object Text.UTF8Encoding $false))
}
& $AaptExe package -f -M "$AnimDir\AndroidManifest.xml" -S "$AnimDir\res" -I $AndroidJar -F "$AnimDir\anims.apk"
if ($LASTEXITCODE -ne 0) { throw "aapt anim dummy failed" }
& python (Join-Path $ScriptDir 'patch_motion_m4_7a.py') $OrigFwRes "$AnimDir\anims.apk" (Join-Path $OutDir 'framework-res.apk')
if ($LASTEXITCODE -ne 0) { throw "patch_motion_m4_7a.py failed" }

Write-Host "=== 7. Build TassVELauncher.apk ==="
& (Join-Path (Split-Path -Parent $ScriptDir) 'm4_3\build_launcher.ps1') -OutApk (Join-Path $OutDir 'TassVELauncher.apk')
if ($LASTEXITCODE -ne 0) { throw "build_launcher.ps1 failed" }

Write-Host "BUILD_M4_7A_FIX_ALL_OK"
