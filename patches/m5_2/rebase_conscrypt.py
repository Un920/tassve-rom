#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M3.4a TLS 1.2 + modern cipher suites onto CM11 ARMv6 conscrypt.jar.
"""
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile

DEFAULT_CIPHERS = [
    "TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256",
    "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
    "TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384",
    "TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384",
    "TLS_DHE_RSA_WITH_AES_128_GCM_SHA256",
    "TLS_DHE_RSA_WITH_AES_256_GCM_SHA384",
    "TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA256",
    "TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256",
    "TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA384",
    "TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA384",
    "TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA",
    "TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA",
    "TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA",
    "TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA",
    "TLS_DHE_RSA_WITH_AES_128_CBC_SHA",
    "TLS_DHE_RSA_WITH_AES_256_CBC_SHA",
    "TLS_RSA_WITH_AES_128_GCM_SHA256",
    "TLS_RSA_WITH_AES_256_GCM_SHA384",
    "TLS_RSA_WITH_AES_128_CBC_SHA256",
    "TLS_RSA_WITH_AES_256_CBC_SHA256",
    "TLS_RSA_WITH_AES_128_CBC_SHA",
    "TLS_RSA_WITH_AES_256_CBC_SHA",
    "TLS_ECDH_ECDSA_WITH_AES_128_CBC_SHA",
    "TLS_ECDH_RSA_WITH_AES_128_CBC_SHA",
    "SSL_RSA_WITH_3DES_EDE_CBC_SHA",
    "SSL_RSA_WITH_RC4_128_SHA",
    "TLS_EMPTY_RENEGOTIATION_INFO_SCSV",
]

ADDED_SUITES = [
    ("TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256", "ECDHE-ECDSA-AES128-GCM-SHA256"),
    ("TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256", "ECDHE-RSA-AES128-GCM-SHA256"),
    ("TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384", "ECDHE-ECDSA-AES256-GCM-SHA384"),
    ("TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384", "ECDHE-RSA-AES256-GCM-SHA384"),
    ("TLS_DHE_RSA_WITH_AES_128_GCM_SHA256", "DHE-RSA-AES128-GCM-SHA256"),
    ("TLS_DHE_RSA_WITH_AES_256_GCM_SHA384", "DHE-RSA-AES256-GCM-SHA384"),
    ("TLS_RSA_WITH_AES_128_GCM_SHA256", "AES128-GCM-SHA256"),
    ("TLS_RSA_WITH_AES_256_GCM_SHA384", "AES256-GCM-SHA384"),
    ("TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA256", "ECDHE-ECDSA-AES128-SHA256"),
    ("TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256", "ECDHE-RSA-AES128-SHA256"),
    ("TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA384", "ECDHE-ECDSA-AES256-SHA384"),
    ("TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA384", "ECDHE-RSA-AES256-SHA384"),
    ("TLS_RSA_WITH_AES_128_CBC_SHA256", "AES128-SHA256"),
    ("TLS_RSA_WITH_AES_256_CBC_SHA256", "AES256-SHA256"),
]


def read_smali(path):
    with open(path, "r", encoding="utf-8", newline="") as f:
        return f.read().replace("\r\n", "\n")


def write_smali(path, text):
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def patch_null_guard(text, label, skip_lbl=None):
    pat = re.compile(
        r"(invoke-static(?:/range)? \{[^}]+\}, Lcom/android/org/conscrypt/CipherSuite;->getByName\(Ljava/lang/String;\)Lcom/android/org/conscrypt/CipherSuite;\s+"
        r"move-result-object (v\d+)\s+"
        r")(invoke-virtual \{\2\}, Lcom/android/org/conscrypt/CipherSuite;->getServerKeyType\(\)Ljava/lang/String;)"
    )
    m = pat.search(text)
    if not m:
        raise RuntimeError(f"CipherSuite.getByName anchor not found in {label}")
    if "if-eqz " + m.group(2) in text[max(0, m.start() - 40):m.end()]:
        return text
    if skip_lbl is None:
        tail = text[m.end():m.end() + 400]
        cm = re.search(r"if-(?:eq|ne)z \w+, (:cond_[0-9a-z_]+)", tail)
        if not cm:
            raise RuntimeError(f"Skip label not found in {label}")
        skip_lbl = cm.group(1)
    repl = f"{m.group(1)}if-eqz {m.group(2)}, {skip_lbl}\n\n    {m.group(3)}"
    return text[:m.start()] + repl + text[m.end():]


def main():
    if len(sys.argv) != 6:
        print("Usage: rebase_conscrypt.py <in.jar> <out.jar> <work_dir> <baksmali.jar> <smali.jar>")
        sys.exit(2)
    in_jar, out_jar, work_dir, baksmali_jar, smali_jar = sys.argv[1:6]
    smali_dir = os.path.join(work_dir, "conscrypt_smali")
    new_dex = os.path.join(work_dir, "conscrypt_classes.dex")
    if os.path.exists(smali_dir):
        shutil.rmtree(smali_dir)
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_jar), exist_ok=True)

    subprocess.check_call(["java", "-jar", baksmali_jar, "d", "-a", "19", "-o", smali_dir, in_jar])

    # 1. NativeCrypto.smali
    nc_path = os.path.join(smali_dir, "com", "android", "org", "conscrypt", "NativeCrypto.smali")
    nc = read_smali(nc_path)

    anchor_clinit = (
        '    const-string v1, "SSL_RSA_WITH_RC4_128_MD5"\n\n'
        '    const-string v2, "RC4-MD5"\n\n'
        '    invoke-static {v1, v2}, Lcom/android/org/conscrypt/NativeCrypto;->add(Ljava/lang/String;Ljava/lang/String;)V'
    )
    assert nc.count(anchor_clinit) == 1, f"NativeCrypto anchor mismatch: {nc.count(anchor_clinit)}"
    insert_block = "".join(
        f'    const-string v1, "{std}"\n\n    const-string v2, "{ossl}"\n\n'
        f'    invoke-static {{v1, v2}}, Lcom/android/org/conscrypt/NativeCrypto;->add(Ljava/lang/String;Ljava/lang/String;)V\n\n'
        for std, ossl in ADDED_SUITES
    )
    nc = nc.replace(anchor_clinit, insert_block + anchor_clinit, 1)

    pat_proto = re.compile(r"\.method public static getDefaultProtocols\(\)\[Ljava/lang/String;.*?^\.end method", re.S | re.M)
    new_proto = """.method public static getDefaultProtocols()[Ljava/lang/String;
    .registers 3

    .prologue
    const/4 v0, 0x3

    new-array v0, v0, [Ljava/lang/String;

    const/4 v1, 0x0

    const-string v2, "TLSv1"

    aput-object v2, v0, v1

    const/4 v1, 0x1

    const-string v2, "TLSv1.1"

    aput-object v2, v0, v1

    const/4 v1, 0x2

    const-string v2, "TLSv1.2"

    aput-object v2, v0, v1

    return-object v0
.end method"""
    nc, n1 = pat_proto.subn(new_proto, nc, count=1)
    assert n1 == 1, "getDefaultProtocols() not found"

    cipher_lines = [
        ".method public static getDefaultCipherSuites()[Ljava/lang/String;",
        "    .registers 3",
        "",
        "    .prologue",
        f"    const/16 v0, {hex(len(DEFAULT_CIPHERS))}",
        "",
        "    new-array v0, v0, [Ljava/lang/String;",
        "",
    ]
    for idx, c in enumerate(DEFAULT_CIPHERS):
        op = "const/4" if idx < 8 else "const/16"
        cipher_lines += [f"    {op} v1, {hex(idx)}", "", f'    const-string v2, "{c}"', "", "    aput-object v2, v0, v1", ""]
    cipher_lines += ["    return-object v0", ".end method"]
    pat_ciphers = re.compile(r"\.method public static getDefaultCipherSuites\(\)\[Ljava/lang/String;.*?^\.end method", re.S | re.M)
    nc, n2 = pat_ciphers.subn("\n".join(cipher_lines), nc, count=1)
    assert n2 == 1, "getDefaultCipherSuites() not found"
    write_smali(nc_path, nc)

    # 2. OpenSSLServerSocketImpl.smali null-guard
    srv_path = os.path.join(smali_dir, "com", "android", "org", "conscrypt", "OpenSSLServerSocketImpl.smali")
    srv = patch_null_guard(read_smali(srv_path), "OpenSSLServerSocketImpl")
    write_smali(srv_path, srv)

    # 3. OpenSSLSocketImpl.smali null-guard
    sock_path = os.path.join(smali_dir, "com", "android", "org", "conscrypt", "OpenSSLSocketImpl.smali")
    sock = patch_null_guard(read_smali(sock_path), "OpenSSLSocketImpl")
    write_smali(sock_path, sock)

    if os.path.exists(new_dex):
        os.remove(new_dex)
    subprocess.check_call(["java", "-jar", smali_jar, "a", "-a", "19", "-o", new_dex, smali_dir])
    dex_bytes = open(new_dex, "rb").read()
    mth = struct.unpack_from("<I", dex_bytes, 88)[0]
    assert mth <= 65535, f"conscrypt.jar exceeded 65535 methods: {mth}"

    with zipfile.ZipFile(in_jar, "r") as zin, zipfile.ZipFile(out_jar, "w") as zout:
        seen = set()
        for info in zin.infolist():
            if info.filename in seen:
                continue
            seen.add(info.filename)
            data = dex_bytes if info.filename == "classes.dex" else zin.read(info.filename)
            zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
            zi.compress_type = info.compress_type
            zi.external_attr = info.external_attr
            zi.create_system = info.create_system
            zi.flag_bits = info.flag_bits & ~0x8
            zout.writestr(zi, data)

    print(f"CONSCRYPT_REBASE_OK methods={mth}/65535 size={os.path.getsize(out_jar)}")


if __name__ == "__main__":
    main()
