[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$ApktoolJar = Join-Path $ToolsDir 'apktool_2.12.1.jar'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'
$FwDir = Join-Path $ArtifactsDir 'work\m4_4\fw'

$WorkDir = Join-Path $ArtifactsDir 'work\m4_7d2'
$DecDir = Join-Path $ArtifactsDir 'work\m4_7d\dec_dialer'
$SmaliDir = Join-Path $WorkDir 'dialer_smali'
$JavaBuild = Join-Path $WorkDir 'incall_java'
$AssetsDir = Join-Path $WorkDir 'incall_assets'
$ResApk = Join-Path $WorkDir 'dialer_res_m4_7d2.apk'
$NewDex = Join-Path $WorkDir 'dialer_m4_7d2.dex'
$BaseApk = Join-Path $ArtifactsDir 'work\m4_7d\Dialer_m4_7d.apk'
if (-not (Test-Path $BaseApk)) { $BaseApk = Join-Path $ArtifactsDir 'backups_m4_7d\system\priv-app\Dialer.apk' }
$OutApk = Join-Path $WorkDir 'out\Dialer_m4_7d2.apk'

$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$GenPy = Join-Path $ScriptDir 'gen_gphone_assets.py'
$PatchSmaliPy = Join-Path $ScriptDir 'patch_incall_smali.py'

# 1. Generate Google Phone v250 vector assets
Write-Host "=== 1. Generate Google Phone v250 vector icons ==="
if (Test-Path $AssetsDir) { Remove-Item -Recurse -Force $AssetsDir }
& python $GenPy $AssetsDir incall
if ($LASTEXITCODE -ne 0) { throw "gen_gphone_assets.py incall failed" }

$nodpiDst = Join-Path $DecDir 'res\drawable-nodpi'
New-Item -ItemType Directory -Force -Path $nodpiDst | Out-Null
Copy-Item "$AssetsDir\res\drawable-nodpi\*" $nodpiDst -Force
Copy-Item "$AssetsDir\res\drawable-mdpi\*" (Join-Path $DecDir 'res\drawable-mdpi') -Force
Copy-Item "$AssetsDir\res\drawable-hdpi\*" (Join-Path $DecDir 'res\drawable-hdpi') -Force

# 2. Rebuild Dialer resources via apktool
Write-Host "=== 2. Build Dialer resources ==="
$smaliInDec = Join-Path $DecDir 'smali'
if (Test-Path $smaliInDec) { Remove-Item -Recurse -Force $smaliInDec }
if (Test-Path $ResApk) { Remove-Item -Force $ResApk }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $ApktoolJar b -p $FwDir -o $ResApk $DecDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $ResApk)) { throw "apktool b Dialer failed: $bOut" }
Write-Host "  apktool build OK"

# 3. Compile pure API 19 com.tassve.incall.* Java -> DEX -> smali
Write-Host "=== 3. Compile com.tassve.incall Java ==="
if (Test-Path $JavaBuild) { Remove-Item -Recurse -Force $JavaBuild }
New-Item -ItemType Directory -Force -Path "$JavaBuild\classes", "$JavaBuild\dex", "$JavaBuild\smali" | Out-Null

$JFiles = @()
$JFiles += Get-ChildItem (Join-Path $ScriptDir 'incall_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JFiles += Get-ChildItem (Join-Path $ScriptDir 'incall_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = "$JavaBuild\sources.txt"
[IO.File]::WriteAllLines($ArgFile, ($JFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$JavaBuild\classes" "@$ArgFile" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac incall failed ($jRc)" }

$OnlyOur = Get-ChildItem "$JavaBuild\classes\com\tassve\incall" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$JavaBuild\dex" @OnlyOur 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 incall failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$JavaBuild\smali" "$JavaBuild\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali incall failed" }

# 4. Refresh clean dialer_smali from BaseApk, inject com.tassve.incall, apply surgical hooks
Write-Host "=== 4. Patch Dialer smali ==="
if (Test-Path $SmaliDir) { Remove-Item -Recurse -Force $SmaliDir }
New-Item -ItemType Directory -Force -Path $SmaliDir | Out-Null
$origDex = Join-Path $WorkDir 'dialer_orig_classes.dex'
& python -c "import zipfile; z=zipfile.ZipFile(r'$BaseApk'); open(r'$origDex','wb').write(z.read('classes.dex'))"
& java -jar $BaksmaliJar d -a 19 -o $SmaliDir $origDex
if ($LASTEXITCODE -ne 0) { throw "baksmali base Dialer failed" }

$DstTassve = Join-Path $SmaliDir 'com\tassve\incall'
New-Item -ItemType Directory -Force -Path $DstTassve | Out-Null
Copy-Item "$JavaBuild\smali\com\tassve\incall\*" $DstTassve -Recurse -Force

& python $PatchSmaliPy $SmaliDir
if ($LASTEXITCODE -ne 0) { throw "patch_incall_smali.py failed" }

# 5. Assemble new classes.dex
Write-Host "=== 5. Assemble classes.dex & repack Dialer.apk ==="
if (Test-Path $NewDex) { Remove-Item -Force $NewDex }
& java -jar $SmaliJar a -a 19 -o $NewDex $SmaliDir
if ($LASTEXITCODE -ne 0) { throw "smali assemble Dialer failed" }

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $OutApk) | Out-Null
$RepackScript = Join-Path $WorkDir '_repack_dialer.py'
[IO.File]::WriteAllText($RepackScript, @'
import os, re, struct, sys, zipfile
base_apk, res_apk, new_dex_path, out_apk = sys.argv[1:5]
new_dex = open(new_dex_path, 'rb').read()
def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)
def strip_v4(p):
    return re.sub(r'-v\d+/', '/', p)
seen = set()
with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(res_apk, 'r') as zres, zipfile.ZipFile(out_apk, 'w') as zout:
    base_map = {i.filename: i for i in zin.infolist()}
    # 1. Preserve META-INF, AndroidManifest.xml, non-res entries; swap classes.dex
    for item in zin.infolist():
        name = item.filename
        if name in seen or name == 'resources.arsc' or name.startswith('res/'):
            continue
        seen.add(name)
        if name == 'classes.dex':
            zi = zipfile.ZipInfo(name, date_time=(2026, 12, 30, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, new_dex)
        else:
            data = zin.read(name)
            zi = zipfile.ZipInfo(name, date_time=item.date_time)
            zi.compress_type = item.compress_type
            zi.external_attr = item.external_attr
            zi.extra = pad4(zout.fp, name.encode('utf-8')) if zi.compress_type == zipfile.ZIP_STORED and (name.endswith('.png') or name.endswith('.so')) else b''
            zout.writestr(zi, data)
    # 2. Emit 4B-aligned stored resources.arsc from res_apk
    ai = zres.getinfo('resources.arsc')
    zi = zipfile.ZipInfo('resources.arsc', date_time=ai.date_time)
    zi.compress_type = zipfile.ZIP_STORED
    zi.external_attr = ai.external_attr
    zi.extra = pad4(zout.fp, b'resources.arsc')
    zout.writestr(zi, zres.read('resources.arsc'))
    seen.add('resources.arsc')
    # 3. Emit ALL res/* from res_apk (matches resources.arsc paths & includes tassve_g_*.png!)
    for item in zres.infolist():
        name = item.filename
        if name in seen or not name.startswith('res/'):
            continue
        seen.add(name)
        alt = strip_v4(name)
        bh = name if name in base_map else (alt if alt in base_map else None)
        if name.startswith('res/raw/') and bh:
            data = zin.read(bh)
            ct = base_map[bh].compress_type
        else:
            data = zres.read(name)
            ct = base_map[bh].compress_type if bh else item.compress_type
        zi = zipfile.ZipInfo(name, date_time=item.date_time)
        zi.compress_type = zipfile.ZIP_STORED if (name.endswith('.png') and ct == zipfile.ZIP_STORED) else ct
        zi.external_attr = item.external_attr
        zi.extra = pad4(zout.fp, name.encode('utf-8')) if zi.compress_type == zipfile.ZIP_STORED and (name.endswith('.png') or name.endswith('.so')) else b''
        zout.writestr(zi, data)
with zipfile.ZipFile(out_apk, 'r') as zc:
    names = zc.namelist()
    assert len(names) == len(set(names)), 'Duplicate entries'
    ai = zc.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(ai.header_offset + 26)
        fl, el = struct.unpack('<HH', fp.read(4))
        off = ai.header_offset + 30 + fl + el
    assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'arsc align fail {off}'
    g_cnt = sum(1 for n in names if 'tassve_g_' in n)
    print(f'DIALER_REPACK_OK entries={len(names)} g_icons={g_cnt} size_b={os.path.getsize(out_apk)} arsc_mod4={off%4}')
'@, (New-Object Text.UTF8Encoding $false))

& python $RepackScript $BaseApk $ResApk $NewDex $OutApk
if ($LASTEXITCODE -ne 0) { throw "Dialer repack failed" }
$sha = (Get-FileHash $OutApk -Algorithm SHA256).Hash.Substring(0, 12)
Write-Host "BUILD_DIALER_OK: $OutApk (SHA256 $sha)"
