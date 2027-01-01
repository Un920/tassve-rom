[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $ScriptDir))
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7e_vol_power'
$OrigDir = Join-Path $WorkDir 'orig'
$OutDir = Join-Path $WorkDir 'out'

$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$D8Bat = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

$OrigFw = Join-Path $OrigDir 'framework.jar'
$OrigPolicy = Join-Path $OrigDir 'android.policy.jar'
$OrigSysui = Join-Path $OrigDir 'SystemUI.apk'

foreach ($req in @($OrigFw, $OrigPolicy, $OrigSysui, $AndroidJar, $D8Bat, $BaksmaliJar, $SmaliJar)) {
    if (-not (Test-Path $req)) { throw "Missing required file: $req" }
}
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Build-DexSmali {
    param(
        [string]$Label,
        [string]$BuildDir,
        [string[]]$JavaFiles,
        [string[]]$JarPaths
    )
    if (Test-Path $BuildDir) { Remove-Item -Recurse -Force $BuildDir }
    New-Item -ItemType Directory -Force -Path "$BuildDir\classes", "$BuildDir\dex", "$BuildDir\smali" | Out-Null
    $argFile = Join-Path $BuildDir 'sources.txt'
    [IO.File]::WriteAllLines($argFile, ($JavaFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$BuildDir\classes" "@$argFile" 2>&1 | Out-String)
    $jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
    if ($jRc -ne 0) { Write-Host $jOut; throw "javac $Label failed ($jRc)" }

    $clsJar = Join-Path $BuildDir 'out_classes.jar'
    $jarArgs = @('cf', $clsJar)
    foreach ($jp in $JarPaths) { $jarArgs += @('-C', "$BuildDir\classes", $jp) }
    & jar @jarArgs
    if ($LASTEXITCODE -ne 0) { throw "jar $Label failed" }

    $prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$BuildDir\dex" $clsJar 2>&1 | Out-String)
    $dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
    if ($dRc -ne 0) { Write-Host $dOut; throw "d8 $Label failed ($dRc)" }

    & java -jar $BaksmaliJar d -a 19 -o "$BuildDir\smali" "$BuildDir\dex\classes.dex"
    if ($LASTEXITCODE -ne 0) { throw "baksmali $Label failed" }
    Write-Host "  Compiled $Label -> smali OK"
}

Write-Host "=== 1. Disassemble live framework.jar, android.policy.jar, SystemUI.apk ==="
$SmaliFw = Join-Path $WorkDir 'smali\fw'
$SmaliPolicy = Join-Path $WorkDir 'smali\policy'
$SmaliSysui = Join-Path $WorkDir 'smali\sysui'
foreach ($d in @($SmaliFw, $SmaliPolicy, $SmaliSysui)) {
    if (Test-Path $d) { Remove-Item -Recurse -Force $d }
    New-Item -ItemType Directory -Force -Path $d | Out-Null
}
& java -jar $BaksmaliJar d -a 19 -o $SmaliFw $OrigFw
if ($LASTEXITCODE -ne 0) { throw "baksmali framework.jar failed" }
& java -jar $BaksmaliJar d -a 19 -o $SmaliPolicy $OrigPolicy
if ($LASTEXITCODE -ne 0) { throw "baksmali android.policy.jar failed" }
& java -jar $BaksmaliJar d -a 19 -o $SmaliSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw "baksmali SystemUI.apk failed" }

Write-Host "=== 2. Compile Java sources ==="
$FwJavaFiles = Get-ChildItem -Path (Join-Path $ScriptDir 'fw_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
Build-DexSmali -Label 'framework_vol' -BuildDir (Join-Path $WorkDir 'build_fw') -JavaFiles $FwJavaFiles -JarPaths @('android/view/tassve')

$PolJavaFiles = @()
$PolJavaFiles += Get-ChildItem -Path (Join-Path $ScriptDir 'policy_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$PolJavaFiles += Get-ChildItem -Path (Join-Path $ScriptDir 'policy_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$PolBridgeClasses = @('com/android/internal/policy/impl/tassve')
Build-DexSmali -Label 'policy_pwr' -BuildDir (Join-Path $WorkDir 'build_policy') -JavaFiles $PolJavaFiles -JarPaths @('com/android/internal/policy/impl/PixelPowerBridge.class', 'com/android/internal/policy/impl/PixelPowerBridge$1.class', 'com/android/internal/policy/impl/PixelPowerBridge$1$1.class', 'com/android/internal/policy/impl/tassve')

$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
$SysJavaFiles = @()
$SysJavaFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$SysJavaFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
Build-DexSmali -Label 'sysui_tassve' -BuildDir (Join-Path $WorkDir 'build_sysui') -JavaFiles $SysJavaFiles -JarPaths @('com/android/systemui/tassve')

Write-Host "=== 3. Merge compiled smali & apply hooks ==="
$DstFw = Join-Path $SmaliFw 'android\view\tassve'
New-Item -ItemType Directory -Force -Path $DstFw | Out-Null
Copy-Item (Join-Path $WorkDir 'build_fw\smali\android\view\tassve\*') $DstFw -Recurse -Force

$DstPolPkg = Join-Path $SmaliPolicy 'com\android\internal\policy\impl'
$DstPolTassve = Join-Path $DstPolPkg 'tassve'
New-Item -ItemType Directory -Force -Path $DstPolTassve | Out-Null
Copy-Item (Join-Path $WorkDir 'build_policy\smali\com\android\internal\policy\impl\PixelPowerBridge*.smali') $DstPolPkg -Force
Copy-Item (Join-Path $WorkDir 'build_policy\smali\com\android\internal\policy\impl\tassve\*') $DstPolTassve -Recurse -Force

$DstSys = Join-Path $SmaliSysui 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $DstSys | Out-Null
Copy-Item (Join-Path $WorkDir 'build_sysui\smali\com\android\systemui\tassve\*') $DstSys -Recurse -Force

& python (Join-Path $ScriptDir 'patch_smali.py') $SmaliFw $SmaliPolicy
if ($LASTEXITCODE -ne 0) { throw "patch_smali.py failed" }

Write-Host "=== 4. Assemble DEX files & verify method counts ==="
$FwDex = Join-Path $WorkDir 'fw_classes.dex'
$PolDex = Join-Path $WorkDir 'policy_classes.dex'
$SysDex = Join-Path $WorkDir 'sysui_classes.dex'
foreach ($d in @($FwDex, $PolDex, $SysDex)) { if (Test-Path $d) { Remove-Item -Force $d } }

& java -jar $SmaliJar a -a 19 -o $FwDex $SmaliFw
if ($LASTEXITCODE -ne 0) { throw "smali assemble framework.jar failed" }
& java -jar $SmaliJar a -a 19 -o $PolDex $SmaliPolicy
if ($LASTEXITCODE -ne 0) { throw "smali assemble android.policy.jar failed" }
& java -jar $SmaliJar a -a 19 -o $SysDex $SmaliSysui
if ($LASTEXITCODE -ne 0) { throw "smali assemble SystemUI.apk failed" }

$checkPy = @'
import struct, sys
for label, p in [('framework.jar', sys.argv[1]), ('android.policy.jar', sys.argv[2]), ('SystemUI.apk', sys.argv[3])]:
    data = open(p, 'rb').read()
    mth_cnt = struct.unpack_from('<I', data, 88)[0]
    fld_cnt = struct.unpack_from('<I', data, 80)[0]
    print(f'  DEX {label:20s}: methods={mth_cnt}/65535 fields={fld_cnt}/65535 size={len(data)}')
    assert mth_cnt < 65535, f'{label} exceeded 65535 methods!'
'@
$checkPyFile = Join-Path $WorkDir '_check_dex.py'
[IO.File]::WriteAllText($checkPyFile, $checkPy, (New-Object Text.UTF8Encoding $false))
& python $checkPyFile $FwDex $PolDex $SysDex
if ($LASTEXITCODE -ne 0) { throw "DEX method count check failed" }

Write-Host "=== 5. Repack framework.jar, android.policy.jar, SystemUI.apk ==="
$repackPy = @'
import os, struct, sys, zipfile
orig_path, new_dex, out_path, check_arsc = sys.argv[1], sys.argv[2], sys.argv[3], (sys.argv[4] == '1')
dex_bytes = open(new_dex, 'rb').read()
def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)
with zipfile.ZipFile(orig_path, 'r') as zin, zipfile.ZipFile(out_path, 'w') as zout:
    seen = set()
    for info in zin.infolist():
        name = info.filename
        if name in seen: continue
        seen.add(name)
        data = dex_bytes if name == 'classes.dex' else zin.read(name)
        zi = zipfile.ZipInfo(name, date_time=info.date_time)
        zi.compress_type = info.compress_type
        zi.external_attr = info.external_attr
        zi.create_system = info.create_system
        zi.flag_bits = info.flag_bits & ~0x8
        zi.extra = b''
        if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.png')):
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        zout.writestr(zi, data)
    if 'classes.dex' not in seen:
        zi = zipfile.ZipInfo('classes.dex', date_time=(2027,1,1,0,0,0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, dex_bytes)
if check_arsc:
    with zipfile.ZipFile(out_path, 'r') as zc:
        ai = zc.getinfo('resources.arsc')
        with open(out_path, 'rb') as fp:
            fp.seek(ai.header_offset + 26)
            fnl, exl = struct.unpack('<HH', fp.read(4))
            off = ai.header_offset + 30 + fnl + exl
            assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'arsc misaligned: off={off}'
print(f'  REPACK_OK {os.path.basename(out_path)} ({os.path.getsize(out_path)} B)')
'@
$repackPyFile = Join-Path $WorkDir '_repack.py'
[IO.File]::WriteAllText($repackPyFile, $repackPy, (New-Object Text.UTF8Encoding $false))

$OutFw = Join-Path $OutDir 'framework.jar'
$OutPolicy = Join-Path $OutDir 'android.policy.jar'
$OutSysui = Join-Path $OutDir 'SystemUI.apk'
& python $repackPyFile $OrigFw $FwDex $OutFw 0
if ($LASTEXITCODE -ne 0) { throw "repack framework.jar failed" }
& python $repackPyFile $OrigPolicy $PolDex $OutPolicy 0
if ($LASTEXITCODE -ne 0) { throw "repack android.policy.jar failed" }
& python $repackPyFile $OrigSysui $SysDex $OutSysui 1
if ($LASTEXITCODE -ne 0) { throw "repack SystemUI.apk failed" }

if ($BuildOnly) {
    Write-Host "=== BUILD_ONLY COMPLETE ==="
    return
}

Write-Host "=== 6. Deploy atomically to $AvdName ==="
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial
foreach ($item in @(
    @{ local = $OutFw;     remote = '/system/framework/framework.jar';      dex = '*framework.jar@classes.dex' },
    @{ local = $OutPolicy; remote = '/system/framework/android.policy.jar'; dex = '*android.policy.jar@classes.dex' },
    @{ local = $OutSysui;  remote = '/system/priv-app/SystemUI.apk';        dex = '*SystemUI.apk@classes.dex' }
)) {
    $tmp = "$($item.remote).m4_7e_vp"
    Push-GuestFile -Serial $Serial -LocalPath $item.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $item.local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($item.remote) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($item.remote)' && chmod 0644 '$($item.remote)' && chown root:root '$($item.remote)' && rm -f /data/dalvik-cache/$($item.dex)"
    Write-Host ("  DEPLOYED {0} ({1:N0} B)" -f $item.remote, $locSz)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [M4.7E Volume/Power] DEPLOY COMPLETE (cold reboot next) ==="
