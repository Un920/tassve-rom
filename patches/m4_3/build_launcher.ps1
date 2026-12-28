[CmdletBinding()]
param(
    [string]$OutApk = '',
    [switch]$CleanWork
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_3'
$BuildDir = Join-Path $WorkDir 'build'
$GenResDir = Join-Path $WorkDir 'gen_res'
$SrcDir = Join-Path $ScriptDir 'launcher_src'
$GenAssetsPy = Join-Path $ScriptDir 'gen_launcher_assets.py'

if (-not $OutApk) {
    $OutApk = Join-Path $WorkDir 'TassVELauncher.apk'
}

# Read-only toolchain references (NEVER write inside these directories)
$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$AaptExe = Join-Path $SdkBuildTools 'aapt.exe'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$ZipAlignExe = Join-Path $SdkBuildTools 'zipalign.exe'
$ApkSignerBat = Join-Path $SdkBuildTools 'apksigner.bat'

foreach ($p in @($AndroidJar, $AaptExe, $D8Bat, $ZipAlignExe, $ApkSignerBat)) {
    if (-not (Test-Path $p)) { throw "Required tool missing: $p" }
}

if (Test-Path $BuildDir) { Remove-Item -Path $BuildDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $BuildDir, (Join-Path $BuildDir 'gen'), (Join-Path $BuildDir 'classes'), (Join-Path $BuildDir 'dex'), (Join-Path $BuildDir 'res') | Out-Null

Write-Host "=== 1. Generate Material Symbols icons & curated dark wallpapers ==="
if (Test-Path $GenResDir) { Remove-Item -Path $GenResDir -Recurse -Force }
& python $GenAssetsPy $GenResDir
if ($LASTEXITCODE -ne 0) { throw "gen_launcher_assets.py failed" }

# Overlay M4.6A SVG-rasterized icons & transparent monochrome glyphs (fixes solid-blob bug)
$M46aPy = Join-Path (Split-Path -Parent $ScriptDir) 'm4_6a\gen_m4_6a_assets.py'
if (Test-Path $M46aPy) {
    $M46aTmp = Join-Path $WorkDir 'm4_6a_assets'
    & python $M46aPy $M46aTmp
    if ($LASTEXITCODE -ne 0) { throw "gen_m4_6a_assets.py failed" }
    Copy-Item -Path (Join-Path $M46aTmp 'launcher\res\*') -Destination $GenResDir -Recurse -Force
}
# Overlay M4.6B launcher icons (Files, Settings, Phone, Contacts, Messages, Calc, Clock, Style)
$M46bPy = Join-Path (Split-Path -Parent $ScriptDir) 'm4_6b\gen_m4_6b_assets.py'
if (Test-Path $M46bPy) {
    & python $M46bPy $GenResDir launcher
    if ($LASTEXITCODE -ne 0) { throw "gen_m4_6b_assets.py launcher failed" }
}
# Overlay M4.7B authentic Lawnicons/Pixel icons & 5 Material You dark wallpapers
$M47bPy = Join-Path (Split-Path -Parent $ScriptDir) 'm4_7b\gen_m4_7b_assets.py'
if (Test-Path $M47bPy) {
    & python $M47bPy $GenResDir
    if ($LASTEXITCODE -ne 0) { throw "gen_m4_7b_assets.py failed" }
}

# Stage combined res dir inside build work folder (keeps git clean of PNGs)
Copy-Item -Path (Join-Path $SrcDir 'res\*') -Destination (Join-Path $BuildDir 'res') -Recurse -Force
Copy-Item -Path (Join-Path $GenResDir '*') -Destination (Join-Path $BuildDir 'res') -Recurse -Force

$Manifest = Join-Path $SrcDir 'AndroidManifest.xml'
$UnsignedResApk = Join-Path $BuildDir 'unsigned_res.apk'

Write-Host "=== 2. Package resources & generate R.java (aapt v1, API 19) ==="
& $AaptExe package -f -m `
    -M $Manifest `
    -S (Join-Path $BuildDir 'res') `
    -I $AndroidJar `
    -J (Join-Path $BuildDir 'gen') `
    -F $UnsignedResApk `
    --min-sdk-version 19 `
    --target-sdk-version 19 `
    --version-code 1 `
    --version-name '4.3.0'
if ($LASTEXITCODE -ne 0) { throw "aapt package failed" }

Write-Host "=== 3. Compile pure Java sources (javac --release 8 vs android-19 android.jar) ==="
$JavaFiles = @()
$JavaFiles += Get-ChildItem -Path (Join-Path $SrcDir 'src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JavaFiles += Get-ChildItem -Path (Join-Path $BuildDir 'gen') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $BuildDir 'javac_sources.txt'
[System.IO.File]::WriteAllLines($ArgFile, ($JavaFiles | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }), (New-Object System.Text.UTF8Encoding $false))

$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$javacOut = (& javac --release 8 -encoding UTF-8 -Xlint:deprecation -classpath $AndroidJar -d (Join-Path $BuildDir 'classes') "@$ArgFile" 2>&1 | Out-String)
$javacRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($javacOut.Trim()) { Write-Host $javacOut.Trim() }
if ($javacRc -ne 0) { throw "javac failed ($javacRc)" }

Write-Host "=== 4. Dex classes (d8 --min-api 19) ==="
$ClassesJar = Join-Path $BuildDir 'classes.jar'
if (Test-Path $ClassesJar) { Remove-Item $ClassesJar -Force }
& jar cf $ClassesJar -C (Join-Path $BuildDir 'classes') .
if ($LASTEXITCODE -ne 0) { throw "jar cf failed ($LASTEXITCODE)" }
$DexOutDir = Join-Path $BuildDir 'dex'
$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$d8Out = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output $DexOutDir $ClassesJar 2>&1 | Out-String)
$d8Rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($d8Out.Trim()) { Write-Host $d8Out.Trim() }
if ($d8Rc -ne 0) { throw "d8 failed ($d8Rc)" }

$ClassesDex = Join-Path $DexOutDir 'classes.dex'
if (-not (Test-Path $ClassesDex)) { throw "classes.dex not produced" }

Write-Host "=== 5. Inject classes.dex, zipalign & sign (v1 JAR sig for API 19) ==="
$UnalignedApk = Join-Path $BuildDir 'unaligned.apk'
Copy-Item -Path $UnsignedResApk -Destination $UnalignedApk -Force
Push-Location $DexOutDir
try {
    & $AaptExe add -f $UnalignedApk 'classes.dex' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "aapt add classes.dex failed" }
} finally {
    Pop-Location
}

$AlignedApk = Join-Path $BuildDir 'aligned.apk'
& $ZipAlignExe -f 4 $UnalignedApk $AlignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

# Create/reuse local signing keystore inside artifacts/work/m4_3 (never in Git)
$Keystore = Join-Path $WorkDir 'tassve_launcher.jks'
if (-not (Test-Path $Keystore)) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    & keytool -genkeypair -keystore $Keystore -storepass tassve19 -keypass tassve19 `
        -alias tassve_launcher -keyalg RSA -keysize 2048 -validity 10000 `
        -sigalg SHA256withRSA -dname "CN=TassVE Launcher,O=TassVE,C=US" 2>&1 | Out-Null
    $ktRc = $LASTEXITCODE
    $ErrorActionPreference = $prev
    if ($ktRc -ne 0) { throw "keytool failed ($ktRc)" }
}

$OutParent = Split-Path -Parent $OutApk
if ($OutParent -and -not (Test-Path $OutParent)) {
    New-Item -ItemType Directory -Force -Path $OutParent | Out-Null
}
if (Test-Path $OutApk) { Remove-Item -Path $OutApk -Force }

$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$signOut = (& $ApkSignerBat sign `
    --ks $Keystore `
    --ks-key-alias tassve_launcher `
    --ks-pass pass:tassve19 `
    --key-pass pass:tassve19 `
    --min-sdk-version 19 `
    --v1-signing-enabled true `
    --v2-signing-enabled false `
    --out $OutApk `
    $AlignedApk 2>&1 | Out-String)
$signRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($signRc -ne 0) { throw "apksigner failed: $signOut" }

$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$verifyOut = (& $ApkSignerBat verify --verbose --min-sdk-version 19 $OutApk 2>&1 | Out-String)
$verifyRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($verifyRc -ne 0) { throw "apksigner verify failed: $verifyOut" }

$fi = Get-Item -Path $OutApk
$sha = (Get-FileHash -Path $OutApk -Algorithm SHA256).Hash
$dexSize = (Get-Item -Path $ClassesDex).Length
Write-Host ("=== BUILD OK: {0} ===" -f $OutApk)
Write-Host ("  APK size : {0:N0} B ({1:N1} KB)" -f $fi.Length, ($fi.Length / 1024.0))
Write-Host ("  DEX size : {0:N0} B ({1:N1} KB)" -f $dexSize, ($dexSize / 1024.0))
Write-Host ("  SHA-256  : {0}" -f $sha)

if ($fi.Length -gt 256000) {
    throw "APK exceeded 250 KB budget ($($fi.Length) B)!"
}

if ($CleanWork) {
    Remove-Item -Path $BuildDir -Recurse -Force -ErrorAction SilentlyContinue
}
