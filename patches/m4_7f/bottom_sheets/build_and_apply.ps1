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
$RepoRoot = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $ScriptDir))
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$BackupSys = Join-Path $ArtifactsDir 'backups_m4_7f\bottom_sheets\system'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7f_bs'
$OutDir = Join-Path $WorkDir 'out'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$D8Bat = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

# 1. Verify framework-res.apk and framework2.jar already built in $OutDir
$OutFwRes = Join-Path $OutDir 'framework-res.apk'
$OutFw2 = Join-Path $OutDir 'framework2.jar'
if (-not (Test-Path $OutFwRes)) {
    & python (Join-Path $ScriptDir 'patch_fw_sheets.py') (Join-Path $BackupSys 'framework-res.apk') $OutFwRes
    if ($LASTEXITCODE -ne 0) { throw 'patch_fw_sheets.py failed' }
}
if (-not (Test-Path $OutFw2)) { throw "Missing $OutFw2" }

# 2. Build SystemUI.apk (overlay updated com.android.systemui.tassve classes)
Write-Host '=== Build SystemUI.apk ==='
$OrigSysui = Join-Path $BackupSys 'SystemUI.apk'
$SmaliSysui = Join-Path $WorkDir 'smali_sysui'
$SysJava = Join-Path $WorkDir 'sysui_java'
$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
if (Test-Path $SmaliSysui) { Remove-Item -Recurse -Force $SmaliSysui }
if (Test-Path $SysJava) { Remove-Item -Recurse -Force $SysJava }
New-Item -ItemType Directory -Force -Path $SmaliSysui, "$SysJava\classes", "$SysJava\dex", "$SysJava\smali" | Out-Null

& java -jar $BaksmaliJar d -a 19 -o $SmaliSysui $OrigSysui
if ($LASTEXITCODE -ne 0) { throw 'baksmali SystemUI failed' }

$JFiles = @()
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $SysJava 'sources.txt'
[IO.File]::WriteAllLines($ArgFile, ($JFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$SysJava\classes" "@$ArgFile" 2>&1 | Out-String)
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

$DstSys = Join-Path $SmaliSysui 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $DstSys | Out-Null
Copy-Item "$SysJava\smali\com\android\systemui\tassve\*" $DstSys -Recurse -Force

$SysDex = Join-Path $WorkDir 'sysui_classes.dex'
if (Test-Path $SysDex) { Remove-Item -Force $SysDex }
& java -jar $SmaliJar a -a 19 -o $SysDex $SmaliSysui
if ($LASTEXITCODE -ne 0) { throw 'smali assemble SystemUI failed' }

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
if ($LASTEXITCODE -ne 0) { throw 'repack SystemUI failed' }

# 3. Build all updated TassVE APKs
Write-Host '=== Build TassVE Apps ==='
& (Join-Path $RepoRoot 'patches\m4_3\build_launcher.ps1') -OutApk (Join-Path $OutDir 'TassVELauncher.apk')
& (Join-Path $RepoRoot 'patches\m4_4\build_style.ps1') -OutApk (Join-Path $OutDir 'TassVEStyle.apk')
& (Join-Path $RepoRoot 'patches\m4_7e\gallery\build_gallery.ps1') -OutApk (Join-Path $OutDir 'TassVEGallery.apk')
& (Join-Path $RepoRoot 'patches\m4_7d2\build_phone.ps1')
Copy-Item (Join-Path $ArtifactsDir 'work\m4_7d2\out\TassVEPhone.apk') (Join-Path $OutDir 'TassVEPhone.apk') -Force

foreach ($app in @('settings', 'files', 'clock', 'messages', 'calc', 'contacts')) {
    $apkName = @{
        settings = 'TassVESettings.apk'
        files    = 'TassVEFiles.apk'
        clock    = 'TassVEClock.apk'
        messages = 'TassVEMessages.apk'
        calc     = 'TassVECalculator.apk'
        contacts = 'TassVEContacts.apk'
    }[$app]
    & (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -App $app -OutApk (Join-Path $OutDir $apkName)
}

if ($BuildOnly) { Write-Host 'BUILD_ONLY_OK'; return }

# 4. Deploy all 13 artifacts atomically
Write-Host "=== Deploy 13 artifacts to $AvdName ($Serial) ==="
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial

$DeployList = @(
    @{ name = 'framework-res.apk';    remote = '/system/framework/framework-res.apk';       dex = '' },
    @{ name = 'framework2.jar';       remote = '/system/framework/framework2.jar';          dex = '*framework2.jar@classes.dex' },
    @{ name = 'SystemUI.apk';         remote = '/system/priv-app/SystemUI.apk';             dex = '*SystemUI.apk@classes.dex' },
    @{ name = 'TassVELauncher.apk';   remote = '/system/priv-app/TassVELauncher.apk';       dex = '*TassVELauncher.apk@classes.dex' },
    @{ name = 'TassVESettings.apk';   remote = '/system/priv-app/TassVESettings.apk';       dex = '*TassVESettings.apk@classes.dex' },
    @{ name = 'TassVEStyle.apk';      remote = '/system/priv-app/TassVEStyle.apk';          dex = '*TassVEStyle.apk@classes.dex' },
    @{ name = 'TassVEContacts.apk';   remote = '/system/priv-app/TassVEContacts.apk';       dex = '*TassVEContacts.apk@classes.dex' },
    @{ name = 'TassVEMessages.apk';   remote = '/system/priv-app/TassVEMessages.apk';       dex = '*TassVEMessages.apk@classes.dex' },
    @{ name = 'TassVEPhone.apk';      remote = '/system/priv-app/TassVEPhone.apk';          dex = '*TassVEPhone.apk@classes.dex' },
    @{ name = 'TassVEFiles.apk';      remote = '/system/app/TassVEFiles.apk';               dex = '*TassVEFiles.apk@classes.dex' },
    @{ name = 'TassVEClock.apk';      remote = '/system/app/TassVEClock.apk';               dex = '*TassVEClock.apk@classes.dex' },
    @{ name = 'TassVECalculator.apk'; remote = '/system/app/TassVECalculator.apk';          dex = '*TassVECalculator.apk@classes.dex' },
    @{ name = 'TassVEGallery.apk';    remote = '/system/app/TassVEGallery.apk';             dex = '*TassVEGallery.apk@classes.dex' }
)

foreach ($it in $DeployList) {
    $local = Join-Path $OutDir $it.name
    if (-not (Test-Path $local)) { throw "Missing built artifact: $local" }
    $tmp = "$($it.remote).m4_7f_bs"
    Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($it.remote) size mismatch: guest=$remSz host=$locSz"
    }
    $clear = if ($it.dex) { " && rm -f /data/dalvik-cache/$($it.dex)" } else { '' }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($it.remote)' && chmod 0644 '$($it.remote)' && chown root:root '$($it.remote)'$clear"
    Write-Host ("  DEPLOYED {0,-42} ({1:N0} B)" -f $it.remote, $locSz)
}
Sync-AndRemountRo -Serial $Serial
Write-Host '=== DEPLOY_M4_7F_BS_OK (cold reboot next) ==='
