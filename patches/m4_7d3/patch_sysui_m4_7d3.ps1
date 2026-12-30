[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$D8Bat = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\d8.bat'

$WorkDir = Join-Path $ArtifactsDir 'work\m4_7d3'
$BaseApk = Join-Path $ArtifactsDir 'backups_m4_7d3\SystemUI.apk'
$SmaliDir = Join-Path $WorkDir 'sysui_smali'
$JavaBuild = Join-Path $WorkDir 'sysui_bridge_java'
$NewDex = Join-Path $WorkDir 'sysui_m4_7d3.dex'
$OutApk = Join-Path $WorkDir 'out\SystemUI_m4_7d3.apk'

if (-not (Test-Path $BaseApk)) { throw "Missing SystemUI backup: $BaseApk" }
if (-not (Test-Path $SmaliDir)) { throw "Missing disassembled sysui_smali: $SmaliDir" }

# 1. Compile CallChromeBridge.java -> DEX -> smali
Write-Host "=== [SystemUI] 1. Compile CallChromeBridge ==="
if (Test-Path $JavaBuild) { Remove-Item -Recurse -Force $JavaBuild }
New-Item -ItemType Directory -Force -Path "$JavaBuild\classes", "$JavaBuild\dex", "$JavaBuild\smali" | Out-Null
$jFiles = Get-ChildItem (Join-Path $ScriptDir 'sysui_src\com\android\systemui\tassve') -Filter '*.java' | Select-Object -ExpandProperty FullName
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$JavaBuild\classes" @jFiles 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jRc -ne 0) { Write-Host $jOut; throw "javac CallChromeBridge failed ($jRc)" }

$clsFiles = Get-ChildItem "$JavaBuild\classes\com\android\systemui\tassve" -Filter '*.class' | Select-Object -ExpandProperty FullName
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$JavaBuild\dex" @clsFiles 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dRc -ne 0) { Write-Host $dOut; throw "d8 CallChromeBridge failed ($dRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$JavaBuild\smali" "$JavaBuild\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali CallChromeBridge failed" }

$dstBridge = Join-Path $SmaliDir 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $dstBridge | Out-Null
Copy-Item "$JavaBuild\smali\com\android\systemui\tassve\CallChromeBridge*.smali" $dstBridge -Force
Copy-Item "$JavaBuild\smali\com\android\systemui\tassve\TassveIncomingPopup*.smali" $dstBridge -Force

# 2. Patch PhoneStatusBar.smali: hide mute/speakerphone icons + init BT bridge
Write-Host "=== [SystemUI] 2. Patch PhoneStatusBar.smali ==="
$psb = Join-Path $SmaliDir 'com\android\systemui\statusbar\phone\PhoneStatusBar.smali'
$patchPy = Join-Path $WorkDir '_patch_psb.py'
[IO.File]::WriteAllText($patchPy, @'
import re, sys
p = sys.argv[1]
t = open(p, 'r', encoding='utf-8').read()

# addIcon: call CallChromeBridge.applySlotVisibility(p1, v0) right after v0.set(p4)
add_marker = '    invoke-virtual {v0, p4}, Lcom/android/systemui/statusbar/StatusBarIconView;->set(Lcom/android/internal/statusbar/StatusBarIcon;)Z'
add_hook = add_marker + '\n\n    invoke-static {p1, v0}, Lcom/android/systemui/tassve/CallChromeBridge;->applySlotVisibility(Ljava/lang/String;Landroid/view/View;)V'
if 'CallChromeBridge;->applySlotVisibility' not in t.split('.method public addIcon(', 1)[1][:1500]:
    assert add_marker in t, 'addIcon marker missing'
    t = t.replace(add_marker, add_hook, 1)

# updateIcon: call CallChromeBridge.applySlotVisibility(p1, v0) right after v0.set(p5)
upd_marker = '    invoke-virtual {v0, p5}, Lcom/android/systemui/statusbar/StatusBarIconView;->set(Lcom/android/internal/statusbar/StatusBarIcon;)Z'
upd_hook = upd_marker + '\n\n    invoke-static {p1, v0}, Lcom/android/systemui/tassve/CallChromeBridge;->applySlotVisibility(Ljava/lang/String;Landroid/view/View;)V'
if 'CallChromeBridge;->applySlotVisibility' not in t.split('.method public updateIcon(', 1)[1][:1500]:
    assert upd_marker in t, 'updateIcon marker missing'
    t = t.replace(upd_marker, upd_hook, 1)

# start(): initialize BT headset name bridge
m = re.search(r'(\.method public start\(\)V[\s\S]*?)(\n\.end method)', t)
assert m, 'start() not found'
if 'CallChromeBridge;->initBtBridge' not in m.group(1):
    bt_call = (
        '    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mContext:Landroid/content/Context;\n'
        '    invoke-static {v0}, Lcom/android/systemui/tassve/CallChromeBridge;->initBtBridge(Landroid/content/Context;)V\n'
    )
    body = re.sub(r'^([ \t]*return-void\s*)$', bt_call + '\\1', m.group(1), count=1, flags=re.M)
    t = t[:m.start()] + body + m.group(2) + t[m.end():]

open(p, 'w', encoding='utf-8', newline='\n').write(t)
print('PHONESTATUSBAR_PATCH_OK')
'@, (New-Object Text.UTF8Encoding $false))
& python $patchPy $psb
if ($LASTEXITCODE -ne 0) { throw "PhoneStatusBar patch failed" }

# 3. Assemble DEX and repack preserving META-INF, AndroidManifest, and 4B-aligned resources.arsc
Write-Host "=== [SystemUI] 3. Assemble & repack ==="
if (Test-Path $NewDex) { Remove-Item -Force $NewDex }
& java -jar $SmaliJar a -a 19 -o $NewDex $SmaliDir
if ($LASTEXITCODE -ne 0) { throw "smali assemble SystemUI failed" }

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $OutApk) | Out-Null
$repackPy = Join-Path $WorkDir '_repack_sysui.py'
[IO.File]::WriteAllText($repackPy, @'
import os, struct, sys, zipfile
src, dex, dst = sys.argv[1:4]
new_dex = open(dex, 'rb').read()
def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)
with zipfile.ZipFile(src, 'r') as zi, zipfile.ZipFile(dst, 'w') as zo:
    for info in zi.infolist():
        if info.filename == 'classes.dex':
            z = zipfile.ZipInfo('classes.dex', date_time=(2026,12,30,0,0,0))
            z.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(z, new_dex)
        elif info.filename == 'resources.arsc' or info.compress_type == zipfile.ZIP_STORED:
            data = zi.read(info.filename)
            z = zipfile.ZipInfo(info.filename, date_time=(2026,12,30,0,0,0))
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
    print(f'SYSUI_REPACK_OK size_b={os.path.getsize(dst)} arsc_mod4={off%4}')
'@, (New-Object Text.UTF8Encoding $false))
& python $repackPy $BaseApk $NewDex $OutApk
if ($LASTEXITCODE -ne 0) { throw "SystemUI repack failed" }
$sha = (Get-FileHash $OutApk -Algorithm SHA256).Hash.Substring(0, 12)
Write-Host "BUILD_SYSUI_OK: $OutApk (SHA256 $sha)"
