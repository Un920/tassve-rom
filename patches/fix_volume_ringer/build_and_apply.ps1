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
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_volume_ringer'
$WorkDir = Join-Path $ArtifactsDir 'work\fix_volume_ringer'
$OrigFw = Join-Path $WorkDir 'orig\framework.jar'
$OutDir = Join-Path $WorkDir 'out'
$SmaliFw = Join-Path $WorkDir 'smali_fw'
$FwJava = Join-Path $WorkDir 'fw_java'
$FwSrc = Join-Path $RepoRoot 'patches\m4_7e\volume_power\fw_src'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Missing backup manifest: $BackupDir\manifest.json"
}
if (-not (Test-Path $OrigFw)) { throw "Missing live framework.jar base: $OrigFw" }

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

Write-Host "=== 1. Baksmali live framework.jar ==="
if (Test-Path $SmaliFw) { Remove-Item -Recurse -Force $SmaliFw }
New-Item -ItemType Directory -Force -Path $SmaliFw | Out-Null
& java -jar $BaksmaliJar d -a 19 -o $SmaliFw $OrigFw
if ($LASTEXITCODE -ne 0) { throw "baksmali framework.jar failed" }

Write-Host "=== 2. Compile android.view.tassve (polished PixelVolumeController) ==="
if (Test-Path $FwJava) { Remove-Item -Recurse -Force $FwJava }
New-Item -ItemType Directory -Force -Path "$FwJava\classes", "$FwJava\dex", "$FwJava\smali" | Out-Null
$JFiles = Get-ChildItem -Path $FwSrc -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $FwJava 'sources.txt'
[IO.File]::WriteAllLines($ArgFile, ($JFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$FwJava\classes" "@$ArgFile" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac framework failed ($jRc)" }

$FwJar = Join-Path $FwJava 'tassve_fw.jar'
& jar cf $FwJar -C "$FwJava\classes" 'android/view/tassve'
if ($LASTEXITCODE -ne 0) { throw "jar fw failed" }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$FwJava\dex" $FwJar 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 fw failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$FwJava\smali" "$FwJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali fw helper failed" }

# Remove stale PixelVolumeController inner classes, keep Icons & Motion, overlay fresh smali
$DstTassve = Join-Path $SmaliFw 'android\view\tassve'
New-Item -ItemType Directory -Force -Path $DstTassve | Out-Null
Get-ChildItem -Path $DstTassve -Filter 'PixelVolumeController*.smali' -ErrorAction SilentlyContinue | Remove-Item -Force
Copy-Item "$FwJava\smali\android\view\tassve\*" $DstTassve -Recurse -Force

Write-Host "=== 3. Assemble & repack framework.jar ==="
$FwDex = Join-Path $WorkDir 'fw_classes.dex'
if (Test-Path $FwDex) { Remove-Item -Force $FwDex }
& java -jar $SmaliJar a -a 19 -o $FwDex $SmaliFw
if ($LASTEXITCODE -ne 0) { throw "smali assemble framework.jar failed" }

$OutFw = Join-Path $OutDir 'framework.jar'
$py = @'
import os, struct, sys, zipfile
orig_path, new_dex, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
dex_bytes = open(new_dex, 'rb').read()
mth_cnt = struct.unpack_from('<I', dex_bytes, 88)[0]
fld_cnt = struct.unpack_from('<I', dex_bytes, 80)[0]
print(f'  DEX framework.jar: methods={mth_cnt}/65535 fields={fld_cnt}/65535 size={len(dex_bytes)}')
assert mth_cnt < 65535, 'Exceeded 65535 methods!'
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
        zout.writestr(zi, data)
print(f'  REPACK_OK framework.jar ({os.path.getsize(out_path)} B)')
'@
$pyFile = Join-Path $WorkDir '_repack_fw.py'
[IO.File]::WriteAllText($pyFile, $py, (New-Object Text.UTF8Encoding $false))
& python $pyFile $OrigFw $FwDex $OutFw
if ($LASTEXITCODE -ne 0) { throw "repack framework.jar failed" }

if ($BuildOnly) { Write-Host "BUILD_ONLY_OK"; return }

Write-Host "=== 4. Deploy framework.jar to $Serial ==="
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial
$tmp = '/system/framework/framework.jar.vol_new'
Push-GuestFile -Serial $Serial -LocalPath $OutFw -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$locSz = (Get-Item $OutFw).Length
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "framework.jar size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/framework/framework.jar' && chmod 644 '/system/framework/framework.jar' && chown root:root '/system/framework/framework.jar' && rm -f /data/dalvik-cache/*framework.jar*"
Write-Host ("  DEPLOYED /system/framework/framework.jar ({0:N0} B)" -f $locSz)
Sync-AndRemountRo -Serial $Serial
Write-Host "=== DEPLOY COMPLETE (cold reboot next) ==="
