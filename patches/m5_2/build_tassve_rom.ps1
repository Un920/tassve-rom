[CmdletBinding()]
param(
    [switch]$SkipValidate
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$HwDir = Join-Path $ArtifactsDir 'm5_hardware'
$CmSys = Join-Path $HwDir 'cm11_extracted\system'
$CmZip = Join-Path $HwDir 'cm-11.0.0-GT-S5570i-tassve.zip'
$CwmRefZip = Join-Path $HwDir 'MTD_ClockWorkMod_Recovery_6_TassVE_4.0_Compatible.zip'
$OutHwDir = Join-Path $HwDir 'out'

$WorkDir = Join-Path $ArtifactsDir 'work\m5_2'
$RebasedOut = Join-Path $WorkDir 'out'
$StageApps = Join-Path $WorkDir 'tassve_apps'
$Keystore = Join-Path $WorkDir 'tassve_ota.jks'
$BaksmaliJar = Join-Path $ArtifactsDir 'tools\baksmali-3.0.10-fat.jar'
$SmaliJar = Join-Path $ArtifactsDir 'tools\smali-3.0.10-fat.jar'

New-Item -ItemType Directory -Force -Path $WorkDir, $RebasedOut, $StageApps, $OutHwDir | Out-Null

# 1. Deliverable 1: CWM 6.0.5.3 MTD flasher ZIP
Write-Host '=== [1/7] Build CWM_6.0.5.3_tassve_MTD_flasher.zip ==='
$CwmOut = Join-Path $OutHwDir 'CWM_6.0.5.3_tassve_MTD_flasher.zip'
& python (Join-Path $ScriptDir 'build_cwm_flasher.py') $CmZip $CwmRefZip $WorkDir $Keystore $CwmOut
if ($LASTEXITCODE -ne 0) { throw 'build_cwm_flasher.py failed' }

# 2. Rebuild TassVESettings.apk (eth0 wifi.interface fix) and stage all 11 pure-DEX TassVE apps
Write-Host '=== [2/7] Rebuild TassVESettings & stage 11 pure-DEX TassVE APKs ==='
& (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -App settings -OutApk (Join-Path $StageApps 'TassVESettings.apk')
if ($LASTEXITCODE -ne 0) { throw 'TassVESettings rebuild failed' }
foreach ($a in @('TassVELauncher.apk', 'TassVEStyle.apk', 'TassVEContacts.apk', 'TassVEMessages.apk', 'TassVEPhone.apk', 'TassVEFiles.apk', 'TassVEClock.apk', 'TassVECalculator.apk', 'TassVEGallery.apk')) {
    Copy-Item (Join-Path $ArtifactsDir "work\m4_7f_bs\out\$a") (Join-Path $StageApps $a) -Force
}
Copy-Item (Join-Path $ArtifactsDir 'work\m4_7g_camera\out\TassVECamera.apk') (Join-Path $StageApps 'TassVECamera.apk') -Force

# 3. Rebase conscrypt.jar, framework-res.apk, LatinIME.apk
Write-Host '=== [3/7] Rebase conscrypt.jar, framework-res.apk, LatinIME.apk ==='
& python (Join-Path $ScriptDir 'rebase_conscrypt.py') "$CmSys\framework\conscrypt.jar" "$RebasedOut\framework\conscrypt.jar" "$WorkDir\conscrypt" $BaksmaliJar $SmaliJar
if ($LASTEXITCODE -ne 0) { throw 'rebase_conscrypt.py failed' }
& python (Join-Path $ScriptDir 'rebase_framework_res.py') "$CmSys\framework\framework-res.apk" "$RebasedOut\framework\framework-res.apk" "$WorkDir\fw_res"
if ($LASTEXITCODE -ne 0) { throw 'rebase_framework_res.py failed' }
& python (Join-Path $ScriptDir 'rebase_latinime.py') "$CmSys\app\LatinIME.apk" "$RebasedOut\app\LatinIME.apk" "$WorkDir\latinime"
if ($LASTEXITCODE -ne 0) { throw 'rebase_latinime.py failed' }

# 4. Rebase framework2.jar, framework.jar, android.policy.jar, services.jar
Write-Host '=== [4/7] Rebase framework2.jar, framework.jar, android.policy.jar, services.jar ==='
& python (Join-Path $ScriptDir 'rebase_framework_jars.py') "$CmSys\framework" "$RebasedOut\framework" "$WorkDir\fw_jars"
if ($LASTEXITCODE -ne 0) { throw 'rebase_framework_jars.py failed' }
& python (Join-Path $ScriptDir 'rebase_services.py') "$CmSys\framework\services.jar" "$RebasedOut\framework\services.jar" "$WorkDir\services"
if ($LASTEXITCODE -ne 0) { throw 'rebase_services.py failed' }

# 5. Rebase SystemUI.apk, Keyguard.apk, Dialer.apk
Write-Host '=== [5/7] Rebase SystemUI.apk, Keyguard.apk, Dialer.apk ==='
& python (Join-Path $ScriptDir 'rebase_systemui.py') "$CmSys\priv-app\SystemUI.apk" "$CmSys\framework\framework-res.apk" "$RebasedOut\priv-app\SystemUI.apk" "$WorkDir\sysui"
if ($LASTEXITCODE -ne 0) { throw 'rebase_systemui.py failed' }
& python (Join-Path $ScriptDir 'rebase_keyguard.py') "$CmSys\priv-app\Keyguard.apk" "$CmSys\framework\framework-res.apk" "$RebasedOut\priv-app\Keyguard.apk" "$WorkDir\keyguard"
if ($LASTEXITCODE -ne 0) { throw 'rebase_keyguard.py failed' }
& python (Join-Path $ScriptDir 'rebase_dialer.py') "$CmSys\priv-app\Dialer.apk" "$RebasedOut\priv-app\Dialer.apk" "$WorkDir\dialer"
if ($LASTEXITCODE -ne 0) { throw 'rebase_dialer.py failed' }

# 6. Assemble & sign TassVE_MiniPixel_KK444_GT-S5570I.zip
Write-Host '=== [6/7] Assemble & sign TassVE_MiniPixel_KK444_GT-S5570I.zip ==='
$RomOut = Join-Path $OutHwDir 'TassVE_MiniPixel_KK444_GT-S5570I.zip'
& python (Join-Path $ScriptDir 'assemble_rom_zip.py') $CmZip $RebasedOut $StageApps $WorkDir $Keystore $RomOut
if ($LASTEXITCODE -ne 0) { throw 'assemble_rom_zip.py failed' }

# 7. Run strict static validation suite
if (-not $SkipValidate) {
    Write-Host '=== [7/7] Run strict static validation suite ==='
    & python (Join-Path $ScriptDir 'validate_m5_2.py') $CwmOut $RomOut $CmZip $OutHwDir
    if ($LASTEXITCODE -ne 0) { throw 'validate_m5_2.py failed' }
}

Write-Host 'M5_2_BUILD_ALL_OK'
