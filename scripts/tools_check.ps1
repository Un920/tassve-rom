[CmdletBinding()]
param(
    [switch]$RebuildProbe
)

$ErrorActionPreference = 'Stop'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$ProbeSmali = Join-Path $PSScriptRoot 'TlsProbe.smali'
$ProbeDex = Join-Path $ToolsDir 'tls_probe.dex'

Write-Output "=== Java ==="
$ErrorActionPreference = 'Continue'
$javaOut = (& java -version 2>&1 | Out-String).Trim()
$ErrorActionPreference = 'Stop'
Write-Output $javaOut

Write-Output "`n=== Bytecode JARs ($ToolsDir) ==="
$baksmaliJar = Join-Path $ToolsDir 'baksmali-3.0.10-fat.jar'
$smaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'
$apktoolCandidates = @(
    (Join-Path $ToolsDir 'apktool_2.12.1.jar'),
    (Join-Path $ToolsDir 'apktool_3.0.3.jar')
)
$apktoolJar = $apktoolCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1

foreach ($j in @($baksmaliJar, $smaliJar)) {
    if (-not (Test-Path $j)) {
        throw "Missing required tool JAR: $j"
    }
    $fi = Get-Item $j
    $h = (Get-FileHash -Path $j -Algorithm SHA256).Hash
    Write-Output ("OK {0} ({1:N2} MB) SHA256={2}" -f $fi.Name, ($fi.Length / 1MB), $h)
}
if (-not $apktoolJar) {
    throw "No apktool JAR found in $ToolsDir"
}
$afi = Get-Item $apktoolJar
$ah = (Get-FileHash -Path $apktoolJar -Algorithm SHA256).Hash
Write-Output ("OK {0} ({1:N2} MB) SHA256={2}" -f $afi.Name, ($afi.Length / 1MB), $ah)

Write-Output "`n=== Tool Versions ==="
$ErrorActionPreference = 'Continue'
Write-Output ("baksmali: " + ((& java -jar $baksmaliJar --version 2>&1 | Out-String).Trim()))
Write-Output ("smali:    " + ((& java -jar $smaliJar --version 2>&1 | Out-String).Trim()))
Write-Output ("apktool:  " + ((& java -jar $apktoolJar --version 2>&1 | Out-String).Trim()))
$ErrorActionPreference = 'Stop'

if (($RebuildProbe -or -not (Test-Path $ProbeDex)) -and (Test-Path $ProbeSmali)) {
    Write-Output "`n=== Building tls_probe.dex (--api 19) ==="
    $ErrorActionPreference = 'Continue'
    & java -jar $smaliJar a --api 19 -o $ProbeDex $ProbeSmali 2>&1 | ForEach-Object { Write-Output $_ }
    $rc = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($rc -ne 0 -or -not (Test-Path $ProbeDex)) {
        throw "Failed to assemble $ProbeDex from $ProbeSmali"
    }
    Write-Output ("OK tls_probe.dex ({0} bytes)" -f (Get-Item $ProbeDex).Length)
} elseif (Test-Path $ProbeDex) {
    Write-Output ("`nOK tls_probe.dex already exists ({0} bytes)" -f (Get-Item $ProbeDex).Length)
}
