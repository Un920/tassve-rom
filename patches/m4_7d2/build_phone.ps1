[CmdletBinding()]
param([switch]$CleanWork)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7d2\phone_build'
$BuildDir = Join-Path $WorkDir 'build'
$GenResDir = Join-Path $WorkDir 'gen_res'
$SrcDir = Join-Path $RepoRoot 'patches\m4_6b\phone_src'
$GenPy = Join-Path $ScriptDir 'gen_gphone_assets.py'
$OutApk = Join-Path $ArtifactsDir 'work\m4_7d2\out\TassVEPhone.apk'

$AndroidJar = Join-Path $ArtifactsDir 'legacy-sdk\platforms\android-19\android.jar'
$SdkBuildTools = 'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0'
$AaptExe = Join-Path $SdkBuildTools 'aapt.exe'
$D8Bat = Join-Path $SdkBuildTools 'd8.bat'
$ZipAlignExe = Join-Path $SdkBuildTools 'zipalign.exe'
$ApkSignerBat = Join-Path $SdkBuildTools 'apksigner.bat'

if (Test-Path $BuildDir) { Remove-Item -Recurse -Force $BuildDir }
if (Test-Path $GenResDir) { Remove-Item -Recurse -Force $GenResDir }
New-Item -ItemType Directory -Force -Path $BuildDir, "$BuildDir\gen", "$BuildDir\classes", "$BuildDir\dex", "$BuildDir\res", $GenResDir | Out-Null

& python $GenPy $GenResDir phone
if ($LASTEXITCODE -ne 0) { throw "gen_gphone_assets.py phone failed" }

Copy-Item "$SrcDir\res\*" "$BuildDir\res" -Recurse -Force
Copy-Item "$GenResDir\*" "$BuildDir\res" -Recurse -Force

& $AaptExe package -f -m -M "$SrcDir\AndroidManifest.xml" -S "$BuildDir\res" -I $AndroidJar `
    -J "$BuildDir\gen" -F "$BuildDir\unsigned_res.apk" `
    --min-sdk-version 19 --target-sdk-version 19 --version-code 3 --version-name '4.7.2'
if ($LASTEXITCODE -ne 0) { throw "aapt phone failed" }

$JavaFiles = @()
$JavaFiles += Get-ChildItem "$SrcDir\src" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$JavaFiles += Get-ChildItem "$BuildDir\gen" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
$ArgFile = "$BuildDir\sources.txt"
[IO.File]::WriteAllLines($ArgFile, ($JavaFiles | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }), (New-Object Text.UTF8Encoding $false))

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$jOut = (& javac --release 8 -encoding UTF-8 -Xlint:deprecation -classpath $AndroidJar -d "$BuildDir\classes" "@$ArgFile" 2>&1 | Out-String)
$jRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($jOut.Trim()) { Write-Host $jOut.Trim() }
if ($jRc -ne 0) { throw "javac phone failed ($jRc)" }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
& jar cf "$BuildDir\classes.jar" -C "$BuildDir\classes" . 2>&1 | Out-Null
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0) { throw "jar phone failed" }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& $D8Bat --min-api 19 --release --lib $AndroidJar --output "$BuildDir\dex" "$BuildDir\classes.jar" 2>&1 | Out-String)
$dRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($dOut.Trim()) { Write-Host $dOut.Trim() }
if ($dRc -ne 0) { throw "d8 phone failed ($dRc)" }

Copy-Item "$BuildDir\unsigned_res.apk" "$BuildDir\unaligned.apk" -Force
Push-Location "$BuildDir\dex"
try {
    & $AaptExe add -f "$BuildDir\unaligned.apk" 'classes.dex' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "aapt add classes.dex failed" }
} finally { Pop-Location }

& $ZipAlignExe -f 4 "$BuildDir\unaligned.apk" "$BuildDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

# Reuse existing TassVEPhone keystore from m4_6b so upgrade preserves signature
$Keystore = Join-Path $ArtifactsDir 'work\m4_6b\phone_build\tassve_phone.jks'
if (-not (Test-Path $Keystore)) {
    $Keystore = Join-Path $WorkDir 'tassve_phone.jks'
    if (-not (Test-Path $Keystore)) {
        $prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
        & keytool -genkeypair -keystore $Keystore -storepass tassve19 -keypass tassve19 `
            -alias tassve_phone -keyalg RSA -keysize 2048 -validity 10000 `
            -sigalg SHA256withRSA -dname "CN=TassVE Phone,O=TassVE,C=US" 2>&1 | Out-Null
        $ErrorActionPreference = $prev
    }
}

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $OutApk) | Out-Null
if (Test-Path $OutApk) { Remove-Item -Force $OutApk }

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$sOut = (& $ApkSignerBat sign --ks $Keystore --ks-key-alias tassve_phone --ks-pass pass:tassve19 --key-pass pass:tassve19 --min-sdk-version 19 --v1-signing-enabled true --v2-signing-enabled false --out $OutApk "$BuildDir\aligned.apk" 2>&1 | Out-String)
$sRc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($sRc -ne 0) { throw "apksigner failed: $sOut" }

$fi = Get-Item $OutApk
$sha = (Get-FileHash $OutApk -Algorithm SHA256).Hash
$dexSz = (Get-Item "$BuildDir\dex\classes.dex").Length
Write-Host ("BUILD_PHONE_OK: {0} ({1:N0} B / {2:N1} KB, DEX {3:N0} B, SHA256 {4})" -f $OutApk, $fi.Length, ($fi.Length/1024.0), $dexSz, $sha.Substring(0,12))
if ($fi.Length -gt 102400) { throw "TassVEPhone.apk exceeded 100 KB target: $($fi.Length) B" }
if ($CleanWork) { Remove-Item -Recurse -Force $BuildDir -ErrorAction SilentlyContinue }
