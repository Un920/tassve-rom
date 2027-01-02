#!/usr/bin/env python3
"""
Milestone 5.2 — Deliverable 1: Build CWM_6.0.5.3_tassve_MTD_flasher.zip
Packages CM11's verified boot.img (4,423,680 B, containing CWM-based Recovery v6.0.5.3 MTD
with set_metadata=True) together with Alberto96's bmlunlock, busybox, and BML-compatible
update-binary so temp CWM v5.0.2.6 (CWM_GT-S5570i.zip) can jump directly to CWM 6.0.5.3 MTD.
"""
import hashlib
import os
import subprocess
import sys
import zipfile

UPDATER_SCRIPT = """ui_print("========================================");
ui_print(" TassVE CWM 6.0.5.3 MTD Recovery Flasher");
ui_print(" Target: GT-S5570I (tassve / bcm21553)");
ui_print("========================================");
ui_print("Extracting bmlunlock, busybox, boot.img...");
package_extract_file("busybox", "/tmp/busybox");
set_perm(0, 0, 0755, "/tmp/busybox");
package_extract_file("bmlunlock", "/tmp/bmlunlock");
set_perm(0, 0, 0755, "/tmp/bmlunlock");
package_extract_file("boot.img", "/tmp/boot.img");
ui_print("Unlocking /dev/block/bml7...");
run_program("/tmp/bmlunlock");
ui_print("Flashing CWM 6.0.5.3 MTD boot.img to bml7...");
run_program("/tmp/busybox", "dd", "if=/tmp/boot.img", "of=/dev/block/bml7");
run_program("/tmp/busybox", "sync");
ui_print("Done! Reboot into Recovery now.");
"""


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest().upper()


def ensure_keystore(keystore_path):
    if os.path.exists(keystore_path):
        return
    os.makedirs(os.path.dirname(keystore_path), exist_ok=True)
    cmd = [
        "keytool", "-genkeypair",
        "-keystore", keystore_path,
        "-storepass", "tassve19",
        "-keypass", "tassve19",
        "-alias", "tassve_ota",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "10000",
        "-sigalg", "SHA256withRSA",
        "-dname", "CN=TassVE OTA,O=TassVE,C=US",
    ]
    subprocess.check_call(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def sign_zip(unsigned_zip, out_zip, keystore_path):
    ensure_keystore(keystore_path)
    if os.path.exists(out_zip):
        os.remove(out_zip)
    cmd = [
        "jarsigner",
        "-keystore", keystore_path,
        "-storepass", "tassve19",
        "-keypass", "tassve19",
        "-sigalg", "SHA256withRSA",
        "-digestalg", "SHA-256",
        "-signedjar", out_zip,
        unsigned_zip,
        "tassve_ota",
    ]
    subprocess.check_call(cmd, stdout=subprocess.DEVNULL)


def main():
    if len(sys.argv) != 6:
        print("Usage: build_cwm_flasher.py <cm11.zip> <cwm_mtd_ref.zip> <work_dir> <keystore.jks> <out.zip>")
        sys.exit(2)
    cm11_zip, cwm_ref_zip, work_dir, keystore_path, out_zip = sys.argv[1:6]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_zip), exist_ok=True)

    unsigned_zip = os.path.join(work_dir, "CWM_6.0.5.3_tassve_MTD_flasher_unsigned.zip")

    with zipfile.ZipFile(cwm_ref_zip, "r") as zref:
        update_binary = zref.read("META-INF/com/google/android/update-binary")
        bmlunlock = zref.read("bmlunlock")
        busybox = zref.read("busybox")

    with zipfile.ZipFile(cm11_zip, "r") as zcm:
        boot_img = zcm.read("boot.img")

    assert len(boot_img) == 4423680, f"Unexpected CM11 boot.img size: {len(boot_img)}"
    assert boot_img[:8] == b"ANDROID!", "Invalid boot.img magic"

    with zipfile.ZipFile(unsigned_zip, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zout:
        entries = [
            ("META-INF/com/google/android/update-binary", update_binary),
            ("META-INF/com/google/android/updater-script", UPDATER_SCRIPT.replace("\r\n", "\n").encode("utf-8")),
            ("bmlunlock", bmlunlock),
            ("busybox", busybox),
            ("boot.img", boot_img),
        ]
        for name, data in entries:
            zi = zipfile.ZipInfo(name, date_time=(2015, 2, 11, 14, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zi.external_attr = 0o100755 << 16 if name.endswith(("update-binary", "bmlunlock", "busybox")) else 0o100644 << 16
            zout.writestr(zi, data)

    sign_zip(unsigned_zip, out_zip, keystore_path)

    with zipfile.ZipFile(out_zip, "r") as zchk:
        assert zchk.testzip() is None, "Output CWM flasher ZIP failed testzip()"
        assert hashlib.sha256(zchk.read("boot.img")).hexdigest() == hashlib.sha256(boot_img).hexdigest()

    sz = os.path.getsize(out_zip)
    sha = sha256_file(out_zip)
    print(f"CWM_FLASHER_OK size={sz} boot_img={len(boot_img)} sha256={sha}")


if __name__ == "__main__":
    main()
