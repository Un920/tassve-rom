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
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_notif_center'
$WorkDir = Join-Path $ArtifactsDir 'work\fix_notif_center'
$OrigSysui = Join-Path $WorkDir 'orig\SystemUI.apk'
$OutDir = Join-Path $WorkDir 'out'
$SmaliSysui = Join-Path $WorkDir 'smali\sysui'

$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$D8Bat = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

if (-not (Test-Path $OrigSysui)) { throw "Missing staged SystemUI.apk: $OrigSysui" }
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) { throw "Missing backup manifest: $BackupDir\manifest.json" }

New-Item -ItemType Directory -Force -Path $OutDir, $SmaliSysui | Out-Null

Write-Host "=== 1. Baksmali live SystemUI.apk ==="
& java -jar $BaksmaliJar d -a 19 -o $SmaliSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw "baksmali SystemUI failed" }

Write-Host "=== 2. Compile updated com.android.systemui.tassve ==="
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
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$SysJava\dex" $SysClassesJar 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 sysui failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$SysJava\smali" "$SysJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali helper failed" }
$DstSys = Join-Path $SmaliSysui 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $DstSys | Out-Null
Copy-Item "$SysJava\smali\com\android\systemui\tassve\*" $DstSys -Recurse -Force

Write-Host "=== 3. Assemble & repack SystemUI.apk (ZIP_STORED 4-byte aligned arsc) ==="
$NewSysDex = Join-Path $WorkDir 'sysui_classes.dex'
& java -jar $SmaliJar a -a 19 -o $NewSysDex $SmaliSysui
if ($LASTEXITCODE -ne 0) { throw "smali assemble failed" }

$OutSysui = Join-Path $OutDir 'SystemUI.apk'
$repackPy = Join-Path $WorkDir '_repack_sysui.py'
$repackCode = @'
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
with zipfile.ZipFile(out_apk, 'r') as zc:
    ai = zc.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(ai.header_offset + 26)
        fnl, exl = struct.unpack('<HH', fp.read(4))
        off = ai.header_offset + 30 + fnl + exl
        assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'arsc bad: {ai.compress_type} off={off}'
print(f'REPACK_SYSUI_OK size={os.path.getsize(out_apk)}')
'@
[IO.File]::WriteAllText($repackPy, $repackCode, (New-Object Text.UTF8Encoding $false))
& python $repackPy $OrigSysui $NewSysDex $OutSysui
if ($LASTEXITCODE -ne 0) { throw "repack failed" }

if ($BuildOnly) { Write-Host "=== BUILD_ONLY COMPLETE ==="; return }

Write-Host "=== 4. Deploy SystemUI.apk to $AvdName ==="
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial
$tmp = '/system/priv-app/SystemUI.apk.fix_nc_new'
Push-GuestFile -Serial $Serial -LocalPath $OutSysui -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$locSz = (Get-Item $OutSysui).Length
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "SystemUI.apk size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/priv-app/SystemUI.apk' && chmod 644 '/system/priv-app/SystemUI.apk' && chown root:root '/system/priv-app/SystemUI.apk' && rm -f /data/dalvik-cache/*SystemUI.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host ("=== [fix_notif_center] DEPLOYED /system/priv-app/SystemUI.apk ({0:N0} B; cold reboot next) ===" -f $locSz)
