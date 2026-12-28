[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('files','settings','calc','clock','phone','contacts','messages')]
    [string]$App,
    [string]$OutApk = '',
    [switch]$CleanWork
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$WorkDir = Join-Path $ArtifactsDir "work\m4_6b\${App}_build"
$BuildDir = Join-Path $WorkDir 'build'
$GenResDir = Join-Path $WorkDir 'gen_res'
$SrcDir = Join-Path $ScriptDir "${App}_src"
$GenAssetsPy = Join-Path $ScriptDir 'gen_m4_6b_assets.py'

$meta = @{
    files    = @{ apk = 'TassVEFiles.apk';      maxBytes = 102400; alias = 'tassve_files';    cn = 'TassVE Files' }
    settings = @{ apk = 'TassVESettings.apk';   maxBytes = 122880; alias = 'tassve_settings'; cn = 'TassVE Settings' }
    calc     = @{ apk = 'TassVECalculator.apk'; maxBytes = 102400; alias = 'tassve_calc';     cn = 'TassVE Calculator' }
    clock    = @{ apk = 'TassVEClock.apk';      maxBytes = 122880; alias = 'tassve_clock';    cn = 'TassVE Clock' }
    phone    = @{ apk = 'TassVEPhone.apk';      maxBytes = 122880; alias = 'tassve_phone';    cn = 'TassVE Phone' }
    contacts = @{ apk = 'TassVEContacts.apk';   maxBytes = 122880; alias = 'tassve_contacts'; cn = 'TassVE Contacts' }
    messages = @{ apk = 'TassVEMessages.apk';   maxBytes = 122880; alias = 'tassve_messages'; cn = 'TassVE Messages' }
}[$App]

if (-not $OutApk) { $OutApk = Join-Path $ArtifactsDir "work\m4_6b\out\$($meta.apk)" }

# Read-only toolchain references (NEVER write inside legacy-sdk or host SDK)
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
if (Test-Path $GenResDir) { Remove-Item -Path $GenResDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $BuildDir, (Join-Path $BuildDir 'gen'), (Join-Path $BuildDir 'classes'), (Join-Path $BuildDir 'dex'), (Join-Path $BuildDir 'res'), $GenResDir | Out-Null

& python $GenAssetsPy $GenResDir $App
if ($LASTEXITCODE -ne 0) { throw "gen_m4_6b_assets.py $App failed" }

Copy-Item -Path (Join-Path $SrcDir 'res\*') -Destination (Join-Path $BuildDir 'res') -Recurse -Force
Copy-Item -Path (Join-Path $GenResDir '*') -Destination (Join-Path $BuildDir 'res') -Recurse -Force

$Manifest = Join-Path $SrcDir 'AndroidManifest.xml'
$UnsignedResApk = Join-Path $BuildDir 'unsigned_res.apk'

& $AaptExe package -f -m `
    -M $Manifest `
    -S (Join-Path $BuildDir 'res') `
    -I $AndroidJar `
    -J (Join-Path $BuildDir 'gen') `
    -F $UnsignedResApk `
    --min-sdk-version 19 `
    --target-sdk-version 19 `
    --version-code 2 `
    --version-name '4.6.2'
if ($LASTEXITCODE -ne 0) { throw "aapt package $App failed" }

$JavaFiles = @()
$JavaFiles += Get-ChildItem -Path (Join-Path $SrcDir 'src') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JavaFiles += Get-ChildItem -Path (Join-Path $BuildDir 'gen') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = Join-Path $BuildDir 'javac_sources.txt'
[System.IO.File]::WriteAllLines($ArgFile, ($JavaFiles | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }), (New-Object System.Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$javacOut = (& javac --release 8 -encoding UTF-8 -Xlint:deprecation -classpath $AndroidJar -d (Join-Path $BuildDir 'classes') "@$ArgFile" 2>&1 | Out-String)
$javacRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($javacOut.Trim()) { Write-Host $javacOut.Trim() }
if ($javacRc -ne 0) { throw "javac $App failed ($javacRc)" }

$ClassesDir = Join-Path $BuildDir 'classes'
$ClassesJar = Join-Path $BuildDir 'classes.jar'
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jarOut = (& jar cf $ClassesJar -C $ClassesDir . 2>&1 | Out-String)
$jarRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($jarRc -ne 0) { throw "jar $App failed ($jarRc): $jarOut" }
$DexOutDir = Join-Path $BuildDir 'dex'
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$d8Out = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output $DexOutDir $ClassesJar 2>&1 | Out-String)
$d8Rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($d8Out.Trim()) { Write-Host $d8Out.Trim() }
if ($d8Rc -ne 0) { throw "d8 $App failed ($d8Rc)" }

$ClassesDex = Join-Path $DexOutDir 'classes.dex'
$UnalignedApk = Join-Path $BuildDir 'unaligned.apk'
Copy-Item -Path $UnsignedResApk -Destination $UnalignedApk -Force
Push-Location $DexOutDir
try {
    & $AaptExe add -f $UnalignedApk 'classes.dex' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "aapt add classes.dex failed" }
} finally { Pop-Location }

$AlignedApk = Join-Path $BuildDir 'aligned.apk'
& $ZipAlignExe -f 4 $UnalignedApk $AlignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$Keystore = Join-Path $WorkDir "$($meta.alias).jks"
if (-not (Test-Path $Keystore)) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    & keytool -genkeypair -keystore $Keystore -storepass tassve19 -keypass tassve19 `
        -alias $meta.alias -keyalg RSA -keysize 2048 -validity 10000 `
        -sigalg SHA256withRSA -dname "CN=$($meta.cn),O=TassVE,C=US" 2>&1 | Out-Null
    $ktRc = $LASTEXITCODE
    $ErrorActionPreference = $prev
    if ($ktRc -ne 0) { throw "keytool failed ($ktRc)" }
}

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $OutApk) | Out-Null
if (Test-Path $OutApk) { Remove-Item -Path $OutApk -Force }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$signOut = (& $ApkSignerBat sign --ks $Keystore --ks-key-alias $meta.alias --ks-pass pass:tassve19 --key-pass pass:tassve19 --min-sdk-version 19 --v1-signing-enabled true --v2-signing-enabled false --out $OutApk $AlignedApk 2>&1 | Out-String)
$signRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($signRc -ne 0) { throw "apksigner failed: $signOut" }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$verifyOut = (& $ApkSignerBat verify --verbose --min-sdk-version 19 $OutApk 2>&1 | Out-String)
$verifyRc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($verifyRc -ne 0) { throw "apksigner verify failed: $verifyOut" }

$fi = Get-Item -Path $OutApk
$sha = (Get-FileHash -Path $OutApk -Algorithm SHA256).Hash
$dexSize = (Get-Item -Path $ClassesDex).Length
Write-Host ("BUILD_{0}_OK: {1} ({2:N0} B / {3:N1} KB, DEX {4:N0} B, SHA256 {5})" -f $App.ToUpper(), $OutApk, $fi.Length, ($fi.Length/1024.0), $dexSize, $sha.Substring(0,12))
if ($fi.Length -gt $meta.maxBytes) { throw "$($meta.apk) exceeded $($meta.maxBytes) B target: $($fi.Length) B" }
if ($CleanWork) { Remove-Item -Path $BuildDir -Recurse -Force -ErrorAction SilentlyContinue }
