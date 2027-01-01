[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'
if ($Serial -eq '52037214fa0114c3' -or $Serial -notmatch '^emulator-\d+$') {
    throw "REFUSED: Serial must be an emulator, got '$Serial'"
}

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_mono_icons'
$WorkDir = Join-Path $ArtifactsDir 'work\fix_mono_icons'
$OrigSysui = Join-Path $WorkDir 'orig\SystemUI.apk'
$OutDir = Join-Path $WorkDir 'out'
$SmaliSysui = Join-Path $WorkDir 'smali_sysui'
$SysJava = Join-Path $WorkDir 'sysui_java'
$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Missing backup manifest: $BackupDir\manifest.json"
}
if (-not (Test-Path $OrigSysui)) { throw "Missing live SystemUI base: $OrigSysui" }

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

Write-Host "=== 1. Baksmali live SystemUI.apk ==="
if (Test-Path $SmaliSysui) { Remove-Item -Recurse -Force $SmaliSysui }
New-Item -ItemType Directory -Force -Path $SmaliSysui | Out-Null
& java -jar $BaksmaliJar d -a 19 -o $SmaliSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw "baksmali SystemUI failed" }

Write-Host "=== 2. Compile com.android.systemui.tassve (with TassveIconHelper) ==="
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

$SysJar = Join-Path $SysJava 'tassve_classes.jar'
& jar cf $SysJar -C "$SysJava\classes" 'com/android/systemui/tassve'
if ($LASTEXITCODE -ne 0) { throw "jar sysui failed" }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$SysJava\dex" $SysJar 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 sysui failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$SysJava\smali" "$SysJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali helper failed" }

# Overlay ONLY compiled com.android.systemui.tassve classes (preserves all existing SystemUI hooks)
$DstSys = Join-Path $SmaliSysui 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $DstSys | Out-Null
Copy-Item "$SysJava\smali\com\android\systemui\tassve\*" $DstSys -Recurse -Force

Write-Host "=== 3. Assemble & repack SystemUI.apk (ZIP_STORED 4-byte aligned arsc) ==="
$SysDex = Join-Path $WorkDir 'sysui_classes.dex'
if (Test-Path $SysDex) { Remove-Item -Force $SysDex }
& java -jar $SmaliJar a -a 19 -o $SysDex $SmaliSysui
if ($LASTEXITCODE -ne 0) { throw "smali assemble SystemUI failed" }

$OutSysui = Join-Path $OutDir 'SystemUI.apk'
$py = @'
import os, struct, sys, zipfile
orig_path, new_dex, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
dex_bytes = open(new_dex, 'rb').read()
mth_cnt = struct.unpack_from('<I', dex_bytes, 88)[0]
fld_cnt = struct.unpack_from('<I', dex_bytes, 80)[0]
print(f'  DEX SystemUI.apk: methods={mth_cnt}/65535 fields={fld_cnt}/65535 size={len(dex_bytes)}')
assert mth_cnt < 65535, 'Exceeded 65535 methods!'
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
with zipfile.ZipFile(out_path, 'r') as zc:
    ai = zc.getinfo('resources.arsc')
    with open(out_path, 'rb') as fp:
        fp.seek(ai.header_offset + 26)
        fnl, exl = struct.unpack('<HH', fp.read(4))
        off = ai.header_offset + 30 + fnl + exl
        assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'arsc misaligned: {off}'
print(f'  REPACK_OK SystemUI.apk ({os.path.getsize(out_path)} B, arsc_mod4=0)')
'@
$pyFile = Join-Path $WorkDir '_repack_sysui.py'
[IO.File]::WriteAllText($pyFile, $py, (New-Object Text.UTF8Encoding $false))
& python $pyFile $OrigSysui $SysDex $OutSysui
if ($LASTEXITCODE -ne 0) { throw "repack SystemUI failed" }

Write-Host "=== 4. Build TassVESettings.apk (with AppIconHelper) ==="
& (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -App settings
$OutSettings = Join-Path $ArtifactsDir 'work\m4_6b\out\TassVESettings.apk'
if (-not (Test-Path $OutSettings)) { throw "Missing TassVESettings.apk" }

if ($BuildOnly) { Write-Host "BUILD_ONLY_OK"; return }

Write-Host "=== 5. Deploy to $Serial ==="
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial
foreach ($f in @(
    @{ local = $OutSysui;    remote = '/system/priv-app/SystemUI.apk';       dex = '*SystemUI.apk@classes.dex' },
    @{ local = $OutSettings; remote = '/system/priv-app/TassVESettings.apk'; dex = '*TassVESettings.apk@classes.dex' }
)) {
    $tmp = "$($f.remote).mono_new"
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
Write-Host "=== DEPLOY COMPLETE (cold reboot next) ==="
