[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$M47aDir = Join-Path $RepoRoot 'patches\m4_7a'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7a_fix'
$OutDir = Join-Path $ArtifactsDir 'work\m4_7d\out'
$LiveSmali = Join-Path $WorkDir 'live_sysui_smali'
$BaseApk = Join-Path $WorkDir 'out\SystemUI.apk'

$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

if (-not (Test-Path $LiveSmali)) { throw "Missing live_sysui_smali: $LiveSmali" }
if (-not (Test-Path $BaseApk)) { throw "Missing base SystemUI.apk: $BaseApk" }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

# 1. Compile updated com.android.systemui.tassve Java (PixelShadeView solid OLED #000000 scrim)
Write-Host "=== 1. Compile SystemUI tassve helpers ==="
$JavaBuild = Join-Path $WorkDir 'm4_7d4_sysui_java'
if (Test-Path $JavaBuild) { Remove-Item -Recurse -Force $JavaBuild }
New-Item -ItemType Directory -Force -Path "$JavaBuild\classes", "$JavaBuild\dex", "$JavaBuild\smali" | Out-Null
$JFiles = @()
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JFiles += Get-ChildItem -Path (Join-Path $M47aDir 'sysui_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $JavaBuild 'sources.txt'
[IO.File]::WriteAllLines($ArgFile, ($JFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$JavaBuild\classes" "@$ArgFile" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac sysui failed ($jRc)" }

$OnlyOur = Get-ChildItem -Path "$JavaBuild\classes\com\android\systemui\tassve" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$JavaBuild\dex" @OnlyOur 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 sysui failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$JavaBuild\smali" "$JavaBuild\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali failed" }

$DstTassve = Join-Path $LiveSmali 'com\android\systemui\tassve'
if (Test-Path $DstTassve) { Remove-Item -Recurse -Force $DstTassve }
New-Item -ItemType Directory -Force -Path $DstTassve | Out-Null
Copy-Item "$JavaBuild\smali\com\android\systemui\tassve\*" $DstTassve -Recurse -Force
Write-Host "  Updated com.android.systemui.tassve smali OK"

# 2. Patch BaseStatusBar.smali (disable applyLegacyRowBackground + restyle on live tick reapply)
Write-Host "=== 2. Patch BaseStatusBar.smali ==="
$BaseSbPath = Join-Path $LiveSmali 'com\android\systemui\statusbar\BaseStatusBar.smali'
$PatchPy = Join-Path $WorkDir '_m4_7d4_patch_bsb.py'
[IO.File]::WriteAllText($PatchPy, @'
import re, sys
p = sys.argv[1]
t = open(p, 'r', encoding='utf-8').read()
m = re.search(r'\.method protected applyLegacyRowBackground\(Landroid/service/notification/StatusBarNotification;Landroid/view/View;\)V.*?\.end method', t, flags=re.S)
assert m, 'applyLegacyRowBackground not found'
stub = '''.method protected applyLegacyRowBackground(Landroid/service/notification/StatusBarNotification;Landroid/view/View;)V
    .registers 3

    return-void
.end method'''
t = t[:m.start()] + stub + t[m.end():]

upd_marker = '    :cond_28\n    invoke-virtual {p2}, Landroid/service/notification/StatusBarNotification;->getNotification()Landroid/app/Notification;'
upd_check = '    iget-object v4, p1, Lcom/android/systemui/statusbar/NotificationData$Entry;->row:Lcom/android/systemui/statusbar/ExpandableNotificationRow;\n\n    invoke-static {v4}, Lcom/android/systemui/tassve/MiniPixelController;->styleNotificationRow(Landroid/view/View;)V'
if 'MiniPixelController;->styleNotificationRow(Landroid/view/View;)V' not in t.split('.method private updateNotificationViews', 1)[1][:3000]:
    assert upd_marker in t, 'updateNotificationViews :cond_28 marker not found'
    t = t.replace(upd_marker, '    :cond_28\n' + upd_check + '\n\n    invoke-virtual {p2}, Landroid/service/notification/StatusBarNotification;->getNotification()Landroid/app/Notification;', 1)
open(p, 'w', encoding='utf-8', newline='\n').write(t)
print('BASESTATUSBAR_PATCH_OK')
'@, (New-Object Text.UTF8Encoding $false))
& python $PatchPy $BaseSbPath
if ($LASTEXITCODE -ne 0) { throw "BaseStatusBar patch failed" }

# 3. Assemble DEX and repack SystemUI.apk (preserving META-INF, AndroidManifest, resources.arsc alignment, res/)
Write-Host "=== 3. Assemble & repack SystemUI.apk ==="
$NewDex = Join-Path $WorkDir 'm4_7d4_sysui.dex'
if (Test-Path $NewDex) { Remove-Item -Force $NewDex }
& java -jar $SmaliJar a -a 19 -o $NewDex $LiveSmali
if ($LASTEXITCODE -ne 0) { throw "smali assemble failed" }

$OutApk = Join-Path $OutDir 'SystemUI_m4_7d4.apk'
$RepackPy = Join-Path $WorkDir '_m4_7d4_repack_sysui.py'
[IO.File]::WriteAllText($RepackPy, @'
import os, struct, sys, zipfile
src, dex, dst = sys.argv[1:4]
new_dex = open(dex, 'rb').read()
def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)
with zipfile.ZipFile(src, 'r') as zi, zipfile.ZipFile(dst, 'w') as zo:
    for info in zi.infolist():
        if info.filename == 'classes.dex':
            z = zipfile.ZipInfo('classes.dex', date_time=(2026,12,29,0,0,0))
            z.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(z, new_dex)
        elif info.filename == 'resources.arsc' or info.compress_type == zipfile.ZIP_STORED:
            data = zi.read(info.filename)
            z = zipfile.ZipInfo(info.filename, date_time=(2026,12,29,0,0,0))
            z.compress_type = zipfile.ZIP_STORED
            z.extra = pad4(zo.fp, info.filename.encode('utf-8'))
            zo.writestr(z, data)
        else:
            zo.writestr(info, zi.read(info.filename))
with zipfile.ZipFile(dst, 'r') as zc:
    ai = zc.getinfo('resources.arsc')
    with open(dst, 'rb') as fp:
        fp.seek(ai.header_offset + 26)
        fl, el = struct.unpack('<HH', fp.read(4))
        off = ai.header_offset + 30 + fl + el
    assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'arsc align failed: {off}'
print(f'SYSUI_M4_7D4_OK: {dst} ({os.path.getsize(dst):,} B, arsc_mod4=0)')
'@, (New-Object Text.UTF8Encoding $false))
& python $RepackPy $BaseApk $NewDex $OutApk
if ($LASTEXITCODE -ne 0) { throw "repack failed" }
