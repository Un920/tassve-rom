[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7a'
$OutDir = Join-Path $WorkDir 'out'
$FwDir = Join-Path $WorkDir 'fw'
$DecSysui = Join-Path $WorkDir 'dec_sysui'
$SmaliSysui = Join-Path $WorkDir 'smali\sysui'
$AssetsSysui = Join-Path $WorkDir 'assets_sysui'
$OrigSysui = Join-Path $WorkDir 'orig\SystemUI.apk'
$OrigFwRes = Join-Path $WorkDir 'orig\framework-res.apk'

$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$AaptExe = Join-Path $SdkBuildTools 'aapt.exe'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$ApktoolJar = Join-Path $ToolsDir 'apktool_2.12.1.jar'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

Write-Host "=== 1. Compile SystemUI Java helpers (javac --release 8 -> d8 -> baksmali) ==="
$JavaBuild = Join-Path $WorkDir 'sysui_java_build'
if (Test-Path $JavaBuild) { Remove-Item -Recurse -Force $JavaBuild }
New-Item -ItemType Directory -Force -Path "$JavaBuild\classes", "$JavaBuild\dex", "$JavaBuild\smali" | Out-Null

$JavaFiles = @()
$JavaFiles += Get-ChildItem -Path (Join-Path $ScriptDir 'sysui_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JavaFiles += Get-ChildItem -Path (Join-Path $ScriptDir 'sysui_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $JavaBuild 'sources.txt'
[System.IO.File]::WriteAllLines($ArgFile, ($JavaFiles | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }), (New-Object System.Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$JavaBuild\classes" "@$ArgFile" 2>&1 | Out-String)
$jRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($jOut.Trim()) { Write-Host $jOut.Trim() }
if ($jRc -ne 0) { throw "javac sysui_src failed ($jRc)" }

$OnlyOurClasses = Get-ChildItem -Path "$JavaBuild\classes\com\android\systemui\tassve" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$JavaBuild\dex" @OnlyOurClasses 2>&1 | Out-String)
$dRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($dOut.Trim()) { Write-Host $dOut.Trim() }
if ($dRc -ne 0) { throw "d8 sysui_src failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$JavaBuild\smali" "$JavaBuild\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali helper dex failed" }

# Replace com/android/systemui/tassve smali cleanly in SystemUI smali tree
$DstTassveSmali = Join-Path $SmaliSysui 'com\android\systemui\tassve'
if (Test-Path $DstTassveSmali) { Remove-Item -Recurse -Force $DstTassveSmali }
New-Item -ItemType Directory -Force -Path $DstTassveSmali | Out-Null
Copy-Item -Path "$JavaBuild\smali\com\android\systemui\tassve\*" -Destination $DstTassveSmali -Recurse -Force
Write-Host "  Merged com.android.systemui.tassve smali OK"

Write-Host "=== 2. Copy new Material Symbols mp_ic_* icons into dec_sysui before apktool b ==="
foreach ($bucket in @('drawable-mdpi', 'drawable-hdpi', 'drawable-xhdpi')) {
    $srcDir = Join-Path $AssetsSysui "res\$bucket"
    $dstDir = Join-Path $DecSysui "res\$bucket"
    if (Test-Path $srcDir) {
        New-Item -ItemType Directory -Force -Path $dstDir | Out-Null
        Get-ChildItem -Path $srcDir -Filter '*.png' | ForEach-Object {
            Copy-Item -Path $_.FullName -Destination (Join-Path $dstDir $_.Name) -Force
        }
    }
}
foreach ($bucket in @('drawable-ldrtl-mdpi', 'drawable-ldrtl-hdpi', 'drawable-ldrtl-xhdpi')) {
    $srcDir = Join-Path $AssetsSysui "res\$bucket"
    $dstDir = Join-Path $DecSysui "res\$bucket"
    if (Test-Path $srcDir) {
        New-Item -ItemType Directory -Force -Path $dstDir | Out-Null
        Get-ChildItem -Path $srcDir -Filter '*.png' | ForEach-Object {
            Copy-Item -Path $_.FullName -Destination (Join-Path $dstDir $_.Name) -Force
        }
    }
}

Write-Host "=== 3. Patch SystemUI XMLs + smali hooks ==="
& python (Join-Path $ScriptDir 'patch_systemui_m4_7a.py') $DecSysui $SmaliSysui
if ($LASTEXITCODE -ne 0) { throw "patch_systemui_m4_7a.py failed" }

Write-Host "=== 4. Assemble SystemUI classes.dex + resources ==="
$NewSysuiDex = Join-Path $WorkDir 'sysui_classes.dex'
if (Test-Path $NewSysuiDex) { Remove-Item -Force $NewSysuiDex }
& java -jar $SmaliJar a -a 19 -o $NewSysuiDex $SmaliSysui
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $NewSysuiDex)) { throw "smali assemble SystemUI failed" }

$SysuiResApk = Join-Path $WorkDir 'sysui_res.apk'
if (Test-Path $SysuiResApk) { Remove-Item -Force $SysuiResApk }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $ApktoolJar b -p $FwDir -o $SysuiResApk $DecSysui 2>&1 | Out-String)
$bRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($bRc -ne 0 -or -not (Test-Path $SysuiResApk)) {
    Write-Host $bOut
    throw "apktool b SystemUI failed ($bRc)"
}

# Repack SystemUI.apk preserving original META-INF + AndroidManifest.xml + ZIP_STORED 4B-aligned resources.arsc
$OutSysui = Join-Path $OutDir 'SystemUI.apk'
$repackPy = @'
import os, struct, sys, zipfile
orig_apk, new_dex, res_apk, assets_dir, out_apk = sys.argv[1:6]

# Load all compiled resources from apktool output (arsc + res/**)
res_map = {}
with zipfile.ZipFile(res_apk, 'r') as zr:
    for name in zr.namelist():
        if name == 'resources.arsc' or name.startswith('res/'):
            res_map[name] = zr.read(name)

# Also prepare direct PNG overrides matching exact bucket names (and -v4 variants)
png_map = {}
for root, _, files in os.walk(assets_dir):
    for fn in files:
        if not fn.endswith('.png'): continue
        full = os.path.join(root, fn)
        rel = os.path.relpath(full, assets_dir).replace(os.sep, '/')
        data = open(full, 'rb').read()
        png_map[rel] = data
        # Mirror -v4 suffix
        parts = rel.split('/')
        if len(parts) == 3 and not parts[1].endswith('-v4'):
            png_map[f"{parts[0]}/{parts[1]}-v4/{parts[2]}"] = data

with zipfile.ZipFile(orig_apk, 'r') as zo:
    orig_meta = {n: zo.read(n) for n in zo.namelist() if n.startswith('META-INF/') or n == 'AndroidManifest.xml'}
    orig_store = {i.filename: i.compress_type for i in zo.infolist()}

def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)

with zipfile.ZipFile(out_apk, 'w') as zout:
    seen = set()
    # 1. AndroidManifest.xml + META-INF from original SystemUI
    for name in sorted(orig_meta.keys()):
        if name == 'AndroidManifest.xml' or name.startswith('META-INF/'):
            zi = zipfile.ZipInfo(name, date_time=(2026, 12, 28, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, orig_meta[name])
            seen.add(name)
    # 2. New classes.dex
    zi = zipfile.ZipInfo('classes.dex', date_time=(2026, 12, 28, 0, 0, 0))
    zi.compress_type = zipfile.ZIP_DEFLATED
    zout.writestr(zi, open(new_dex, 'rb').read())
    seen.add('classes.dex')
    # 3. resources.arsc ZIP_STORED 4-byte aligned
    zi = zipfile.ZipInfo('resources.arsc', date_time=(2026, 12, 28, 0, 0, 0))
    zi.compress_type = zipfile.ZIP_STORED
    zi.extra = pad4(zout.fp, b'resources.arsc')
    zout.writestr(zi, res_map['resources.arsc'])
    seen.add('resources.arsc')
    # 4. All res/** entries (prefer raw crisp resvg PNG overrides where filename matches!)
    replaced_png = 0
    for name in sorted(res_map.keys()):
        if name in seen: continue
        data = res_map[name]
        if name in png_map:
            data = png_map[name]
            replaced_png += 1
        zi = zipfile.ZipInfo(name, date_time=(2026, 12, 28, 0, 0, 0))
        if name.endswith('.png'):
            zi.compress_type = zipfile.ZIP_STORED
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        else:
            zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, data)
        seen.add(name)

# Verify resources.arsc 4-byte alignment
with zipfile.ZipFile(out_apk, 'r') as zchk:
    info = zchk.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(info.header_offset + 26)
        fl, el = struct.unpack('<HH', fp.read(4))
        off = info.header_offset + 30 + fl + el
    assert info.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f"arsc misaligned: {off}"
print(f"SYSUI_M4_7A_REPACK_OK png_over={replaced_png} size_b={os.path.getsize(out_apk)} arsc_mod4=0")
'@
$RepackPyPath = Join-Path $WorkDir '_repack_sysui.py'
[System.IO.File]::WriteAllText($RepackPyPath, $repackPy, (New-Object System.Text.UTF8Encoding $false))
& python $RepackPyPath $OrigSysui $NewSysuiDex $SysuiResApk $AssetsSysui $OutSysui
if ($LASTEXITCODE -ne 0) { throw "SystemUI repack failed" }

Write-Host "=== 5. Compile Pixel M3 motion anim XMLs -> framework-res.apk ==="
$AnimDir = Join-Path $WorkDir 'anim_dummy'
if (Test-Path $AnimDir) { Remove-Item -Recurse -Force $AnimDir }
New-Item -ItemType Directory -Force -Path "$AnimDir\res\anim" | Out-Null

$dummyManifest = @'
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.tassve.animdummy">
    <application />
</manifest>
'@
[System.IO.File]::WriteAllText("$AnimDir\AndroidManifest.xml", $dummyManifest, (New-Object System.Text.UTF8Encoding $false))

$anims = @{
    # App Open (#15): crisp Pixel scale-up + fade-in (~260ms cubic decelerate)
    'activity_open_enter.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.88" android:toXScale="1.0" android:fromYScale="0.88" android:toYScale="1.0" />
    <translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:fromYDelta="4.0%" android:toYDelta="0.0%" />
</set>
'@
    'activity_open_exit.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.45" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>
'@
    'activity_close_enter.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="0.45" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="250" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>
'@
    'activity_close_exit.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="200" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="240" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.88" android:fromYScale="1.0" android:toYScale="0.88" />
</set>
'@
    'task_open_enter.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.88" android:toXScale="1.0" android:fromYScale="0.88" android:toYScale="1.0" />
    <translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:fromYDelta="4.0%" android:toYDelta="0.0%" />
</set>
'@
    'task_open_exit.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.45" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>
'@
    'task_close_enter.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="0.45" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="250" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>
'@
    'task_close_exit.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="200" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="240" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.88" android:fromYScale="1.0" android:toYScale="0.88" />
</set>
'@
    # Home Return (#16): wallpaper_open_enter (Home returns) + wallpaper_open_exit (app shrinks smoothly!)
    'wallpaper_open_enter.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="200" android:fromAlpha="0.72" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>
'@
    'wallpaper_open_exit.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="250" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.78" android:fromYScale="1.0" android:toYScale="0.78" />
</set>
'@
    'wallpaper_close_enter.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.86" android:toXScale="1.0" android:fromYScale="0.86" android:toYScale="1.0" />
</set>
'@
    'wallpaper_close_exit.xml' = @'
<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.55" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>
'@
}

foreach ($k in $anims.Keys) {
    [System.IO.File]::WriteAllText("$AnimDir\res\anim\$k", $anims[$k], (New-Object System.Text.UTF8Encoding $false))
}
& $AaptExe package -f -M "$AnimDir\AndroidManifest.xml" -S "$AnimDir\res" -I $AndroidJar -F "$AnimDir\anims.apk"
if ($LASTEXITCODE -ne 0) { throw "aapt anim dummy failed" }

$OutFwRes = Join-Path $OutDir 'framework-res.apk'
& python (Join-Path $ScriptDir 'patch_motion_m4_7a.py') $OrigFwRes "$AnimDir\anims.apk" $OutFwRes
if ($LASTEXITCODE -ne 0) { throw "patch_motion_m4_7a.py failed" }

Write-Host "=== 6. Build TassVELauncher.apk (app-open & Home-return morph) ==="
$OutLauncher = Join-Path $OutDir 'TassVELauncher.apk'
& (Join-Path (Split-Path -Parent $ScriptDir) 'm4_3\build_launcher.ps1') -OutApk $OutLauncher
if ($LASTEXITCODE -ne 0) { throw "build_launcher.ps1 failed" }

Write-Host "BUILD_M4_7A_ALL_OK: $OutDir"
