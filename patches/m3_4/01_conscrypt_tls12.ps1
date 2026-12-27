[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupJar = Join-Path $script:M34BackupDir 'framework\conscrypt.jar'
if (-not (Test-Path $backupJar)) {
    Write-Output "[M3.4a Conscrypt] Backup missing; running backup first..."
    $s0 = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 5
    $null = Backup-M34aOriginals -Serial $s0
}
if (-not (Test-Path $backupJar)) {
    throw "Pre-M3.4a conscrypt.jar backup not found: $backupJar"
}

$smaliDir = Join-Path $script:M34WorkDir 'conscrypt_smali'
$newDex = Join-Path $script:M34WorkDir 'conscrypt_classes.dex'
$outJar = Join-Path $script:M34WorkDir 'conscrypt_patched.jar'

if (Test-Path $smaliDir) { Remove-Item -Path $smaliDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $script:M34WorkDir | Out-Null

Write-Output "[M3.4a Conscrypt] Disassembling backed-up conscrypt.jar (--api 19)..."
& java -jar $script:M34BaksmaliJar d --api 19 -o $smaliDir $backupJar
if ($LASTEXITCODE -ne 0) { throw "baksmali failed on $backupJar" }

$patchPy = @'
import os, re, sys

smali_dir = sys.argv[1]

def read_file(rel):
    p = os.path.join(smali_dir, rel)
    with open(p, 'r', encoding='utf-8', newline='') as f:
        return p, f.read().replace('\r\n', '\n')

def write_file(p, text):
    with open(p, 'w', encoding='utf-8', newline='\n') as f:
        f.write(text)

def replace_exact_once(text, old, new, label):
    cnt = text.count(old)
    if cnt != 1:
        raise RuntimeError(f'Anchor mismatch for {label}: expected 1 match, found {cnt}')
    return text.replace(old, new, 1)

# 1. Patch NativeCrypto.smali
nc_path, nc = read_file('com/android/org/conscrypt/NativeCrypto.smali')

# 1a. Register 14 modern TLS 1.2 AEAD GCM and SHA-256/SHA-384 cipher suites supported natively by libssl.so (OpenSSL 1.0.1e).
added_suites = [
    ('TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256', 'ECDHE-ECDSA-AES128-GCM-SHA256'),
    ('TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256', 'ECDHE-RSA-AES128-GCM-SHA256'),
    ('TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384', 'ECDHE-ECDSA-AES256-GCM-SHA384'),
    ('TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384', 'ECDHE-RSA-AES256-GCM-SHA384'),
    ('TLS_DHE_RSA_WITH_AES_128_GCM_SHA256', 'DHE-RSA-AES128-GCM-SHA256'),
    ('TLS_DHE_RSA_WITH_AES_256_GCM_SHA384', 'DHE-RSA-AES256-GCM-SHA384'),
    ('TLS_RSA_WITH_AES_128_GCM_SHA256', 'AES128-GCM-SHA256'),
    ('TLS_RSA_WITH_AES_256_GCM_SHA384', 'AES256-GCM-SHA384'),
    ('TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA256', 'ECDHE-ECDSA-AES128-SHA256'),
    ('TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256', 'ECDHE-RSA-AES128-SHA256'),
    ('TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA384', 'ECDHE-ECDSA-AES256-SHA384'),
    ('TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA384', 'ECDHE-RSA-AES256-SHA384'),
    ('TLS_RSA_WITH_AES_128_CBC_SHA256', 'AES128-SHA256'),
    ('TLS_RSA_WITH_AES_256_CBC_SHA256', 'AES256-SHA256'),
]
insert_lines = []
for std_name, ossl_name in added_suites:
    insert_lines.append(f'    const-string v1, "{std_name}"\n\n    const-string v2, "{ossl_name}"\n\n    invoke-static {{v1, v2}}, Lcom/android/org/conscrypt/NativeCrypto;->add(Ljava/lang/String;Ljava/lang/String;)V\n\n')
insert_block = ''.join(insert_lines)

anchor_clinit = (
    '    const-string v1, "SSL_RSA_WITH_RC4_128_MD5"\n\n'
    '    const-string v2, "RC4-MD5"\n\n'
    '    invoke-static {v1, v2}, Lcom/android/org/conscrypt/NativeCrypto;->add(Ljava/lang/String;Ljava/lang/String;)V'
)
nc = replace_exact_once(nc, anchor_clinit, insert_block + anchor_clinit, 'NativeCrypto.<clinit> add() anchor')

# 1b. Replace getDefaultProtocols() -> ["TLSv1", "TLSv1.1", "TLSv1.2"] (drop SSLv3 from default; keep in getSupportedProtocols()).
old_proto = (
    '.method public static getDefaultProtocols()[Ljava/lang/String;\n'
    '    .registers 3\n'
    '\n'
    '    .prologue\n'
    '    .line 822\n'
    '    const/4 v0, 0x2\n'
    '\n'
    '    new-array v0, v0, [Ljava/lang/String;\n'
    '\n'
    '    const/4 v1, 0x0\n'
    '\n'
    '    const-string v2, "SSLv3"\n'
    '\n'
    '    aput-object v2, v0, v1\n'
    '\n'
    '    const/4 v1, 0x1\n'
    '\n'
    '    const-string v2, "TLSv1"\n'
    '\n'
    '    aput-object v2, v0, v1\n'
    '\n'
    '    return-object v0\n'
    '.end method'
)
new_proto = (
    '.method public static getDefaultProtocols()[Ljava/lang/String;\n'
    '    .registers 3\n'
    '\n'
    '    .prologue\n'
    '    const/4 v0, 0x3\n'
    '\n'
    '    new-array v0, v0, [Ljava/lang/String;\n'
    '\n'
    '    const/4 v1, 0x0\n'
    '\n'
    '    const-string v2, "TLSv1"\n'
    '\n'
    '    aput-object v2, v0, v1\n'
    '\n'
    '    const/4 v1, 0x1\n'
    '\n'
    '    const-string v2, "TLSv1.1"\n'
    '\n'
    '    aput-object v2, v0, v1\n'
    '\n'
    '    const/4 v1, 0x2\n'
    '\n'
    '    const-string v2, "TLSv1.2"\n'
    '\n'
    '    aput-object v2, v0, v1\n'
    '\n'
    '    return-object v0\n'
    '.end method'
)
nc = replace_exact_once(nc, old_proto, new_proto, 'NativeCrypto.getDefaultProtocols()')

# 1c. Replace getDefaultCipherSuites() with modern-ordered 27-entry list preferring ECDHE+GCM AEAD.
default_ciphers = [
    'TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256',
    'TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256',
    'TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384',
    'TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384',
    'TLS_DHE_RSA_WITH_AES_128_GCM_SHA256',
    'TLS_DHE_RSA_WITH_AES_256_GCM_SHA384',
    'TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA256',
    'TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256',
    'TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA384',
    'TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA384',
    'TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA',
    'TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA',
    'TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA',
    'TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA',
    'TLS_DHE_RSA_WITH_AES_128_CBC_SHA',
    'TLS_DHE_RSA_WITH_AES_256_CBC_SHA',
    'TLS_RSA_WITH_AES_128_GCM_SHA256',
    'TLS_RSA_WITH_AES_256_GCM_SHA384',
    'TLS_RSA_WITH_AES_128_CBC_SHA256',
    'TLS_RSA_WITH_AES_256_CBC_SHA256',
    'TLS_RSA_WITH_AES_128_CBC_SHA',
    'TLS_RSA_WITH_AES_256_CBC_SHA',
    'TLS_ECDH_ECDSA_WITH_AES_128_CBC_SHA',
    'TLS_ECDH_RSA_WITH_AES_128_CBC_SHA',
    'SSL_RSA_WITH_3DES_EDE_CBC_SHA',
    'SSL_RSA_WITH_RC4_128_SHA',
    'TLS_EMPTY_RENEGOTIATION_INFO_SCSV',
]
cipher_body = [
    '.method public static getDefaultCipherSuites()[Ljava/lang/String;',
    '    .registers 3',
    '',
    '    .prologue',
    f'    const/16 v0, {hex(len(default_ciphers))}',
    '',
    '    new-array v0, v0, [Ljava/lang/String;',
    '',
]
for idx, c in enumerate(default_ciphers):
    if idx < 8:
        cipher_body.append(f'    const/4 v1, {hex(idx)}')
    else:
        cipher_body.append(f'    const/16 v1, {hex(idx)}')
    cipher_body.append('')
    cipher_body.append(f'    const-string v2, "{c}"')
    cipher_body.append('')
    cipher_body.append('    aput-object v2, v0, v1')
    cipher_body.append('')
cipher_body.append('    return-object v0')
cipher_body.append('.end method')
new_ciphers = '\n'.join(cipher_body)

pat_ciphers = re.compile(
    r'\.method public static getDefaultCipherSuites\(\)\[Ljava/lang/String;.*?^\.end method',
    re.S | re.M
)
matches = pat_ciphers.findall(nc)
if len(matches) != 1:
    raise RuntimeError(f'Anchor mismatch for getDefaultCipherSuites(): expected 1, found {len(matches)}')
nc = pat_ciphers.sub(new_ciphers, nc, count=1)
write_file(nc_path, nc)
print('PATCHED NativeCrypto.smali (+14 ciphers, default=[TLSv1,TLSv1.1,TLSv1.2], 27 ordered default ciphers)')

# 2. Null-guard CipherSuite.getByName() in OpenSSLServerSocketImpl.checkEnabledCipherSuites()
srv_path, srv = read_file('com/android/org/conscrypt/OpenSSLServerSocketImpl.smali')
old_srv = (
    '    invoke-static {v1}, Lcom/android/org/conscrypt/CipherSuite;->getByName(Ljava/lang/String;)Lcom/android/org/conscrypt/CipherSuite;\n\n'
    '    move-result-object v5\n\n'
    '    invoke-virtual {v5}, Lcom/android/org/conscrypt/CipherSuite;->getServerKeyType()Ljava/lang/String;'
)
new_srv = (
    '    invoke-static {v1}, Lcom/android/org/conscrypt/CipherSuite;->getByName(Ljava/lang/String;)Lcom/android/org/conscrypt/CipherSuite;\n\n'
    '    move-result-object v5\n\n'
    '    if-eqz v5, :cond_18\n\n'
    '    invoke-virtual {v5}, Lcom/android/org/conscrypt/CipherSuite;->getServerKeyType()Ljava/lang/String;'
)
srv = replace_exact_once(srv, old_srv, new_srv, 'OpenSSLServerSocketImpl.checkEnabledCipherSuites null-guard')
write_file(srv_path, srv)
print('PATCHED OpenSSLServerSocketImpl.smali (CipherSuite.getByName null-guard)')

# 3. Null-guard CipherSuite.getByName() in OpenSSLSocketImpl.startHandshake() server-mode loop
sock_path, sock = read_file('com/android/org/conscrypt/OpenSSLSocketImpl.smali')
old_sock = (
    '    invoke-static/range {v21 .. v21}, Lcom/android/org/conscrypt/CipherSuite;->getByName(Ljava/lang/String;)Lcom/android/org/conscrypt/CipherSuite;\n\n'
    '    move-result-object v2\n\n'
    '    invoke-virtual {v2}, Lcom/android/org/conscrypt/CipherSuite;->getServerKeyType()Ljava/lang/String;'
)
new_sock = (
    '    invoke-static/range {v21 .. v21}, Lcom/android/org/conscrypt/CipherSuite;->getByName(Ljava/lang/String;)Lcom/android/org/conscrypt/CipherSuite;\n\n'
    '    move-result-object v2\n\n'
    '    if-eqz v2, :cond_a1\n\n'
    '    invoke-virtual {v2}, Lcom/android/org/conscrypt/CipherSuite;->getServerKeyType()Ljava/lang/String;'
)
sock = replace_exact_once(sock, old_sock, new_sock, 'OpenSSLSocketImpl.startHandshake null-guard')
write_file(sock_path, sock)
print('PATCHED OpenSSLSocketImpl.smali (CipherSuite.getByName null-guard)')
'@

$tmpPy = Join-Path $script:M34WorkDir '_patch_conscrypt.py'
Write-UnixFile -Path $tmpPy -Content $patchPy
& python $tmpPy $smaliDir
$rc = $LASTEXITCODE
Remove-Item -Path $tmpPy -Force -ErrorAction SilentlyContinue
if ($rc -ne 0) { throw "Conscrypt smali patcher failed (rc=$rc)" }

Write-Output "[M3.4a Conscrypt] Assembling classes.dex (--api 19)..."
if (Test-Path $newDex) { Remove-Item -Path $newDex -Force }
& java -jar $script:M34SmaliJar a --api 19 -o $newDex $smaliDir
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $newDex)) { throw "smali assembly failed for conscrypt" }
Write-Output ("  classes.dex size: {0:N0} bytes" -f (Get-Item $newDex).Length)

Write-Output "[M3.4a Conscrypt] Repackaging conscrypt.jar..."
Repack-JarWithDex -BaseJar $backupJar -NewDex $newDex -OutJar $outJar

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $outJar -RemotePath '/system/framework/conscrypt.jar' -Mode '0644' -Owner 'root:root'
Remove-M34aDependentOdex -Serial $serial
Sync-AndRemountRo -Serial $serial
Write-Output "[M3.4a Conscrypt] Pushed patched conscrypt.jar and invalidated dependent .odex + dalvik-cache."

if (-not $NoReboot) {
    Write-Output "[M3.4a Conscrypt] Cold rebooting $AvdName (first BCP dexopt may take 2-4 min)..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 420 -SettleSeconds 10 -ForceRestart
    $health = Test-M34aBootHealth -Serial $serial

    # Run TlsProbe
    $probeDex = Join-Path $script:M33ToolsDir 'tls_probe.dex'
    if (Test-Path $probeDex) {
        Push-GuestFile -Serial $serial -LocalPath $probeDex -RemotePath '/data/local/tmp/tls_probe.dex' -Mode '0644' -Owner 'root:root'
        $tlsOut = (Invoke-GuestSh -Serial $serial 'dalvikvm -cp /data/local/tmp/tls_probe.dex TlsProbe').Trim()
        $null = Invoke-GuestSh -Serial $serial 'rm -f /data/local/tmp/tls_probe.dex'
        Write-Output "[M3.4a Conscrypt] TlsProbe:`n$tlsOut"
    }

    # Check /system and /data free space
    $dfOut = (Invoke-GuestSh -Serial $serial 'df /system /data /cache').Trim()
    Write-Output "[M3.4a Conscrypt] Storage:`n$dfOut"
}
