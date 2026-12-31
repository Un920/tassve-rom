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
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_lockscreen'
$WorkDir = Join-Path $ArtifactsDir 'work\fix_lockscreen'
$OrigDir = Join-Path $WorkDir 'orig'
$OutDir = Join-Path $WorkDir 'out'
$FwDir = Join-Path $WorkDir 'fw'
$DecKg = Join-Path $WorkDir 'dec_kg'
$SmaliKg = Join-Path $WorkDir 'smali\kg'
$SmaliSvc = Join-Path $WorkDir 'smali\services'

$M46aDir = Join-Path $RepoRoot 'patches\m4_6a'
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$ApktoolJar = Join-Path $ToolsDir 'apktool_2.12.1.jar'
$BaksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'

$OrigKg = Join-Path $OrigDir 'Keyguard.apk'
$OrigSvc = Join-Path $OrigDir 'services.jar'
$OrigFwRes = Join-Path $OrigDir 'framework-res.apk'

foreach ($req in @($OrigKg, $OrigSvc, $OrigFwRes)) {
    if (-not (Test-Path $req)) { throw "Missing staged base file: $req" }
}
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Missing backup manifest: $BackupDir\manifest.json"
}

. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')

New-Item -ItemType Directory -Force -Path $OutDir, $FwDir | Out-Null

Write-Host "=== 1. Install framework-res & decompile Keyguard.apk / services.jar ==="
& java -jar $ApktoolJar if -p $FwDir $OrigFwRes | Out-Null
if ($LASTEXITCODE -ne 0) { throw "apktool if failed" }

foreach ($d in @($DecKg, $SmaliKg, $SmaliSvc)) {
    if (Test-Path $d) { Remove-Item -Recurse -Force $d }
}
New-Item -ItemType Directory -Force -Path $SmaliKg, $SmaliSvc | Out-Null

& java -jar $ApktoolJar d -f -s -p $FwDir -o $DecKg $OrigKg
if ($LASTEXITCODE -ne 0) { throw "apktool d Keyguard failed" }

& java -jar $BaksmaliJar d -a 19 -o $SmaliKg $OrigKg
if ($LASTEXITCODE -ne 0) { throw "baksmali Keyguard failed" }

& java -jar $BaksmaliJar d -a 19 -o $SmaliSvc $OrigSvc
if ($LASTEXITCODE -ne 0) { throw "baksmali services.jar failed" }

Write-Host "=== 2. Compile Keyguard tassve Java overlay ==="
$KgJava = Join-Path $WorkDir 'kg_java_build'
if (Test-Path $KgJava) { Remove-Item -Recurse -Force $KgJava }
New-Item -ItemType Directory -Force -Path "$KgJava\classes", "$KgJava\dex", "$KgJava\smali" | Out-Null
$KgFiles = @()
$KgFiles += Get-ChildItem -Path (Join-Path $M46aDir 'kg_src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$KgFiles += Get-ChildItem -Path (Join-Path $M46aDir 'kg_stubs') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$KgArg = Join-Path $KgJava 'sources.txt'
[IO.File]::WriteAllLines($KgArg, ($KgFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$kjOut = (& javac --release 8 -encoding UTF-8 -classpath $AndroidJar -d "$KgJava\classes" "@$KgArg" 2>&1 | Out-String)
$kjRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($kjRc -ne 0) { Write-Host $kjOut; throw "javac keyguard failed ($kjRc)" }

$KgClassesJar = Join-Path $KgJava 'tassve_kg_classes.jar'
& jar cf $KgClassesJar -C "$KgJava\classes" 'com/android/keyguard/tassve'
if ($LASTEXITCODE -ne 0) { throw "jar keyguard classes failed" }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$kdOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$KgJava\dex" $KgClassesJar 2>&1 | Out-String)
$kdRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($kdRc -ne 0) { Write-Host $kdOut; throw "d8 keyguard failed ($kdRc)" }

& java -jar $BaksmaliJar d -a 19 -o "$KgJava\smali" "$KgJava\dex\classes.dex"
if ($LASTEXITCODE -ne 0) { throw "baksmali keyguard helper failed" }
$DstKg = Join-Path $SmaliKg 'com\android\keyguard\tassve'
if (Test-Path $DstKg) { Remove-Item -Recurse -Force $DstKg }
New-Item -ItemType Directory -Force -Path $DstKg | Out-Null
Copy-Item "$KgJava\smali\com\android\keyguard\tassve\*" $DstKg -Recurse -Force
Write-Host "  Merged com.android.keyguard.tassve OK"

Write-Host "=== 3. Run patch_fix_lockscreen.py (assets + smali) ==="
& python (Join-Path $ScriptDir 'patch_fix_lockscreen.py') $DecKg $SmaliKg $SmaliSvc
if ($LASTEXITCODE -ne 0) { throw "patch_fix_lockscreen.py failed" }

Write-Host "=== 4. Assemble & clean-repack Keyguard.apk ==="
$NewKgDex = Join-Path $WorkDir 'kg_classes.dex'
if (Test-Path $NewKgDex) { Remove-Item -Force $NewKgDex }
& java -jar $SmaliJar a -a 19 -o $NewKgDex $SmaliKg
if ($LASTEXITCODE -ne 0) { throw "smali assemble Keyguard failed" }

$KgResApk = Join-Path $WorkDir 'kg_res.apk'
if (Test-Path $KgResApk) { Remove-Item -Force $KgResApk }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $ApktoolJar b -p $FwDir -o $KgResApk $DecKg 2>&1 | Out-String)
$bRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($bRc -ne 0 -or -not (Test-Path $KgResApk)) { Write-Host $bOut; throw "apktool b Keyguard failed" }

$OutKg = Join-Path $OutDir 'Keyguard.apk'
Repack-M35ApkClean -BaseApk $OrigKg -NewDex $NewKgDex -NewResourcesApk $KgResApk -OutApk $OutKg

Write-Host "=== 5. Assemble & repack services.jar ==="
$NewSvcDex = Join-Path $WorkDir 'services_classes.dex'
if (Test-Path $NewSvcDex) { Remove-Item -Force $NewSvcDex }
& java -jar $SmaliJar a -a 19 -o $NewSvcDex $SmaliSvc
if ($LASTEXITCODE -ne 0) { throw "smali assemble services.jar failed" }

$OutSvc = Join-Path $OutDir 'services.jar'
& python -c "
import zipfile, sys
src, dex, dst = sys.argv[1:4]
with zipfile.ZipFile(src,'r') as zi, zipfile.ZipFile(dst,'w') as zo:
    for info in zi.infolist():
        if info.filename == 'classes.dex':
            z = zipfile.ZipInfo('classes.dex', date_time=(2026,12,31,0,0,0))
            z.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(z, open(dex,'rb').read())
        else:
            zo.writestr(info, zi.read(info.filename))
print('SERVICES_JAR_OK')
" $OrigSvc $NewSvcDex $OutSvc
if ($LASTEXITCODE -ne 0) { throw "services.jar repack failed" }

Write-Host "=== 6. Build TassVESettings.apk ==="
$OutSettings = Join-Path $OutDir 'TassVESettings.apk'
& (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -App settings -OutApk $OutSettings
if ($LASTEXITCODE -ne 0) { throw "build settings failed" }

if ($BuildOnly) {
    Write-Host "=== BUILD_ONLY COMPLETE ==="
    return
}

Write-Host "=== 7. Deploy 3 artifacts to $AvdName ($Serial) ==="
Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial

$deployList = @(
    @{ local = $OutSvc;      remote = '/system/framework/services.jar';      dex = '*services.jar*' },
    @{ local = $OutKg;       remote = '/system/priv-app/Keyguard.apk';       dex = '*Keyguard.apk*' },
    @{ local = $OutSettings; remote = '/system/priv-app/TassVESettings.apk'; dex = '*TassVESettings.apk*' }
)

foreach ($f in $deployList) {
    $tmp = "$($f.remote).fix_ls_new"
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
Write-Host "=== [fix_lockscreen] DEPLOY COMPLETE (cold reboot next) ==="
