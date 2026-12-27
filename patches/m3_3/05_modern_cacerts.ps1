[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$openssl = 'C:\Program Files\Git\usr\bin\openssl.exe'
$bundle = 'C:\Program Files\Git\mingw64\etc\ssl\certs\ca-bundle.crt'
if (-not (Test-Path $openssl)) { throw "OpenSSL not found at $openssl" }
if (-not (Test-Path $bundle)) { throw "CA bundle not found at $bundle" }

# Curated modern, non-expired root CAs for today's HTTPS ecosystem.
$targetPatterns = @(
    'CN\s*=\s*ISRG Root X1',
    'CN\s*=\s*ISRG Root X2',
    'CN\s*=\s*DigiCert Global Root G2',
    'CN\s*=\s*DigiCert Global Root G3',
    'CN\s*=\s*GTS Root R1\b',
    'CN\s*=\s*GTS Root R2\b',
    'CN\s*=\s*GTS Root R3\b',
    'CN\s*=\s*GTS Root R4\b',
    'CN\s*=\s*USERTrust RSA Certification Authority',
    'CN\s*=\s*USERTrust ECC Certification Authority',
    'CN\s*=\s*Amazon Root CA 1\b',
    'CN\s*=\s*Amazon Root CA 2\b',
    'CN\s*=\s*Amazon Root CA 3\b',
    'CN\s*=\s*Amazon Root CA 4\b',
    'CN\s*=\s*GlobalSign Root R46\b',
    'CN\s*=\s*GlobalSign Root E46\b',
    'CN\s*=\s*Sectigo Public Server Authentication Root R46\b',
    'CN\s*=\s*Sectigo Public Server Authentication Root E46\b'
)

$stageDir = Join-Path $script:M33ToolsDir 'cacerts'
New-Item -ItemType Directory -Force -Path $stageDir | Out-Null

# Extract matching certs from host bundle into Android-compatible PEM + text format.
$bundleText = [System.IO.File]::ReadAllText($bundle)
$pemMatches = [regex]::Matches($bundleText, '(?s)-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----')

$staged = New-Object System.Collections.Generic.List[object]
$seenSha = @{}
$nowUtc = (Get-Date).ToUniversalTime()

foreach ($m in $pemMatches) {
    $rawPem = $m.Value
    $tmpIn = Join-Path $stageDir '_tmp_in.pem'
    Write-UnixFile -Path $tmpIn -Content ($rawPem + "`n")
    $metaOut = (& $openssl x509 -in $tmpIn -noout -subject -subject_hash_old -enddate -fingerprint -sha256 2>$null | Out-String).Trim()
    if (-not $metaOut) { continue }

    $lines = $metaOut -split "`r?`n"
    $subject = if ($lines.Count -ge 1) { $lines[0].Trim() } else { '' }
    $hashOld = if ($lines.Count -ge 2) { $lines[1].Trim().ToLowerInvariant() } else { '' }
    $endLine = if ($lines.Count -ge 3) { $lines[2].Trim() } else { '' }
    $fpLine = if ($lines.Count -ge 4) { $lines[3].Trim() } else { '' }

    $matched = $false
    foreach ($pat in $targetPatterns) {
        if ($subject -match $pat) { $matched = $true; break }
    }
    if (-not $matched) { continue }
    if ($hashOld -notmatch '^[0-9a-f]{8}$') { continue }

    # Skip expired certificates.
    if ($endLine -match 'notAfter=(.+)$') {
        $expStr = ($Matches[1].Trim() -replace '\s+GMT$', '') -replace '\s+', ' '
        $expDate = [DateTime]::MinValue
        $formats = [string[]]@('MMM d HH:mm:ss yyyy', 'MMM dd HH:mm:ss yyyy')
        if ([DateTime]::TryParseExact($expStr, $formats, [System.Globalization.CultureInfo]::InvariantCulture, [System.Globalization.DateTimeStyles]::AssumeUniversal, [ref]$expDate)) {
            if ($expDate.ToUniversalTime() -lt $nowUtc) {
                Write-Output "  [Skip expired] $subject ($endLine)"
                continue
            }
        }
    }

    $sha256 = ($fpLine -replace '^.*=', '').Trim().ToUpperInvariant()
    if ($seenSha.ContainsKey($sha256)) { continue }
    $seenSha[$sha256] = $true

    # Format matching Android's stock /system/etc/security/cacerts/*.0 (PEM + openssl -text).
    $pemClean = (& $openssl x509 -in $tmpIn -inform PEM -outform PEM | Out-String)
    $textPart = (& $openssl x509 -in $tmpIn -noout -text | Out-String)
    $outPath = Join-Path $stageDir "$hashOld.pem"
    Write-UnixFile -Path $outPath -Content ($pemClean.Trim() + "`n" + $textPart.Trim() + "`n")
    Remove-Item -Path $tmpIn -Force -ErrorAction SilentlyContinue

    $staged.Add([pscustomobject]@{
        subject = $subject
        hashOld = $hashOld
        sha256  = $sha256
        file    = $outPath
    })
}

$tmpInLeft = Join-Path $stageDir '_tmp_in.pem'
if (Test-Path $tmpInLeft) { Remove-Item -Path $tmpInLeft -Force -ErrorAction SilentlyContinue }
Write-Output "[Module E] Staged $($staged.Count) modern root CAs in $stageDir"

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "[Module E] Connected to $serial ($AvdName)"

$existingList = @((Invoke-GuestSh $serial 'ls /system/etc/security/cacerts') -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '^[0-9a-f]{8}\.\d+$' })
$existingSet = New-Object 'System.Collections.Generic.HashSet[string]'
foreach ($e in $existingList) { [void]$existingSet.Add($e) }
Write-Output "[Module E] Existing guest cacerts count: $($existingSet.Count)"

Enable-SystemRw -Serial $serial

$added = 0
$skipped = 0
$workDir = Join-Path $script:M33ArtifactsDir 'work'
New-Item -ItemType Directory -Force -Path $workDir | Out-Null

foreach ($cert in $staged) {
    $h = $cert.hashOld
    $matchingGuest = @($existingSet | Where-Object { $_ -like "$h.*" } | Sort-Object)
    $alreadyPresent = $false
    foreach ($gf in $matchingGuest) {
        $tmpG = Join-Path $workDir "_cmp_$gf"
        Pull-GuestFile -Serial $serial -RemotePath "/system/etc/security/cacerts/$gf" -LocalPath $tmpG
        $gFp = (& $openssl x509 -in $tmpG -noout -fingerprint -sha256 2>$null | Out-String).Trim()
        Remove-Item -Path $tmpG -Force -ErrorAction SilentlyContinue
        $gSha = ($gFp -replace '^.*=', '').Trim().ToUpperInvariant()
        if ($gSha -eq $cert.sha256) {
            $alreadyPresent = $true
            break
        }
    }
    if ($alreadyPresent) {
        $skipped++
        Write-Output "  [Skip identical] $h ($($cert.subject))"
        continue
    }

    # Find lowest free index without ever overwriting an existing cert.
    $idx = 0
    while ($existingSet.Contains("$h.$idx")) { $idx++ }
    $targetName = "$h.$idx"
    Push-GuestFile -Serial $serial -LocalPath $cert.file -RemotePath "/system/etc/security/cacerts/$targetName" -Mode '0644' -Owner 'root:root'
    [void]$existingSet.Add($targetName)
    $added++
    Write-Output "  [Added] $targetName ($($cert.subject))"
}

Sync-AndRemountRo -Serial $serial
Write-Output "[Module E] Added=$added, Skipped=$skipped, Total=$($existingSet.Count)"

if (-not $NoReboot) {
    Write-Output "[Module E] Cold rebooting $AvdName to verify TrustManager loads new roots..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 8 -ForceRestart

    $countAfter = @((Invoke-GuestSh $serial 'ls /system/etc/security/cacerts') -split "`n" | Where-Object { $_.Trim() -match '^[0-9a-f]{8}\.\d+$' }).Count
    Write-Output "[Module E] Post-boot /system/etc/security/cacerts count: $countAfter"

    # Assemble CaProbe.smali if needed and verify Android's X509TrustManager accepts the new roots.
    $smaliJar = Join-Path $script:M33ToolsDir 'smali-3.0.10-fat.jar'
    $probeSmali = Join-Path $PSScriptRoot 'CaProbe.smali'
    $probeDex = Join-Path $script:M33ToolsDir 'ca_probe.dex'
    if (-not (Test-Path $probeDex) -and (Test-Path $smaliJar) -and (Test-Path $probeSmali)) {
        & java -jar $smaliJar a --api 19 -o $probeDex $probeSmali 2>&1 | Out-Null
    }
    if (Test-Path $probeDex) {
        $guestDex = '/data/local/tmp/ca_probe.dex'
        Push-GuestFile -Serial $serial -LocalPath $probeDex -RemotePath $guestDex -Mode '0644' -Owner 'root:root'
        $probeOut = (Invoke-GuestSh $serial "dalvikvm -cp $guestDex CaProbe").Trim()
        $null = Invoke-GuestSh $serial "rm -f $guestDex"
        Write-Output "[Module E] CaProbe:`n$probeOut"
    }

    $sslErrs = ((Invoke-GuestSh $serial 'logcat -d') -split "`n" | Where-Object { $_ -match 'KeyStore|TrustManager|CertificateException|cacerts|X509' } | Select-Object -First 20) -join "`n"
    Write-Output "[Module E] SSL/KeyStore logcat check:`n$sslErrs"
}
