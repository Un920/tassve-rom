#!/usr/bin/env python3
"""
Milestone 5.2 — Strict Static Validation Suite for:
  1. CWM_6.0.5.3_tassve_MTD_flasher.zip
  2. TassVE_MiniPixel_KK444_GT-S5570I.zip
Outputs SHA256SUMS.txt in <out_dir>.
"""
import hashlib
import io
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ARTIFACTS = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts"))
TOOLS = os.path.join(ARTIFACTS, "tools")
AAPT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\aapt.exe"
ZIPALIGN = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\zipalign.exe"
BAKSMALI = os.path.join(TOOLS, "baksmali-3.0.10-fat.jar")


def sha256_bytes(b):
    return hashlib.sha256(b).hexdigest().upper()


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest().upper()


def read_uleb128(buf, off):
    val = 0
    shift = 0
    while off < len(buf):
        b = buf[off]
        off += 1
        val |= (b & 0x7F) << shift
        if (b & 0x80) == 0:
            return val, off
        shift += 7
    return val, off


def parse_arm_arch(elf_bytes):
    """Returns (is_elf, cpu_arch_int_or_None, err_or_None). ARMv7 is cpu_arch == 10."""
    if len(elf_bytes) < 52 or elf_bytes[:4] != b"\x7fELF":
        return False, None, None
    ei_class = elf_bytes[4]
    e_machine = struct.unpack_from("<H", elf_bytes, 18)[0]
    if ei_class != 1 or e_machine != 40:  # ELF32 ARM
        return True, None, f"unexpected class={ei_class} machine={e_machine}"
    e_shoff = struct.unpack_from("<I", elf_bytes, 32)[0]
    e_shentsize, e_shnum = struct.unpack_from("<HH", elf_bytes, 46)
    for i in range(e_shnum):
        sh_off = e_shoff + i * e_shentsize
        if sh_off + 40 > len(elf_bytes):
            break
        sh_type = struct.unpack_from("<I", elf_bytes, sh_off + 4)[0]
        if sh_type == 0x70000003:  # SHT_ARM_ATTRIBUTES
            off, sz = struct.unpack_from("<II", elf_bytes, sh_off + 16)
            sec = elf_bytes[off:off + sz]
            if len(sec) > 5 and sec[0] == ord("A"):
                p = 1
                if p + 4 > len(sec):
                    continue
                sub_len = struct.unpack_from("<I", sec, p)[0]
                sec_end = min(1 + sub_len, len(sec))
                p += 4
                vendor_end = sec.find(b"\x00", p, sec_end)
                if vendor_end == -1:
                    continue
                p = vendor_end + 1
                while p + 5 <= sec_end:
                    sub_start = p
                    tag = sec[sub_start]
                    tlen = struct.unpack_from("<I", sec, sub_start + 1)[0]
                    if tlen < 5:
                        break
                    end = min(sub_start + tlen, sec_end)
                    p = sub_start + 5
                    if tag == 1:  # Tag_File
                        while p < end:
                            attr = sec[p]
                            p += 1
                            if attr in (4, 5, 32, 65, 67):  # NTBS string tags
                                nul = sec.find(b"\x00", p, end)
                                p = (nul + 1) if nul != -1 else end
                            else:
                                val, p = read_uleb128(sec, p)
                                if attr == 6:  # Tag_CPU_arch
                                    return True, val, None
                    p = end
    return True, None, None


def verify_jarsigner(zip_path):
    out = subprocess.check_output(["jarsigner", "-verify", zip_path], text=True, stderr=subprocess.STDOUT)
    return "jar verified." in out


def check_updater_script(script_text, zip_names):
    assert "\r" not in script_text, "updater-script contains CRLF!"
    # Balanced parens and quotes
    in_q = False
    esc = False
    depth = 0
    for ch in script_text:
        if esc:
            esc = False
            continue
        if ch == "\\":
            esc = True
            continue
        if ch == '"':
            in_q = not in_q
        elif not in_q:
            if ch == "(":
                depth += 1
            elif ch == ")":
                depth -= 1
                assert depth >= 0, "Unbalanced ')' in updater-script"
    assert not in_q, "Unclosed string quote in updater-script"
    assert depth == 0, f"Unbalanced parens in updater-script: depth={depth}"


def main():
    if len(sys.argv) != 5:
        print("Usage: validate_m5_2.py <cwm_flasher.zip> <rom.zip> <orig_cm11.zip> <out_dir>")
        sys.exit(2)
    cwm_zip, rom_zip, cm11_zip, out_dir = sys.argv[1:5]
    results = []

    def record(name, ok, detail=""):
        results.append((name, ok, detail))
        print(f"  [{'PASS' if ok else 'FAIL'}] {name}: {detail}")
        if not ok:
            raise AssertionError(f"Validation failed: {name} ({detail})")

    print("=== VALIDATE 1: CWM_6.0.5.3_tassve_MTD_flasher.zip ===")
    with zipfile.ZipFile(cwm_zip, "r") as zc, zipfile.ZipFile(cm11_zip, "r") as zcm:
        record("cwm_testzip", zc.testzip() is None, "CRC OK")
        record("cwm_signed", verify_jarsigner(cwm_zip), "jarsigner verified")
        names = set(zc.namelist())
        for req in ("META-INF/com/google/android/update-binary", "META-INF/com/google/android/updater-script", "bmlunlock", "busybox", "boot.img"):
            record(f"cwm_has_{os.path.basename(req)}", req in names, "present")
        cm_boot_sha = sha256_bytes(zcm.read("boot.img"))
        cwm_boot = zc.read("boot.img")
        record("cwm_boot_img_match", len(cwm_boot) == 4423680 and sha256_bytes(cwm_boot) == cm_boot_sha, f"{len(cwm_boot)} B SHA={cm_boot_sha[:12]}")
        us = zc.read("META-INF/com/google/android/updater-script").decode("utf-8")
        check_updater_script(us, names)
        record("cwm_updater_syntax", "/dev/block/bml7" in us and "bmlunlock" in us, "writes boot.img -> /dev/block/bml7")
        for tool in ("bmlunlock", "busybox"):
            is_elf, arch, err = parse_arm_arch(zc.read(tool))
            record(f"cwm_elf_{tool}", is_elf and (arch is None or arch <= 9), f"arch_tag={arch} err={err}")

    print("=== VALIDATE 2: TassVE_MiniPixel_KK444_GT-S5570I.zip ===")
    tmp = tempfile.mkdtemp(prefix="m52_val_")
    try:
        with zipfile.ZipFile(rom_zip, "r") as zr, zipfile.ZipFile(cm11_zip, "r") as zcm:
            record("rom_testzip", zr.testzip() is None, "CRC OK")
            record("rom_signed", verify_jarsigner(rom_zip), "jarsigner verified")
            names = set(zr.namelist())

            # Unpacked /system size
            sys_bytes = sum(i.file_size for i in zr.infolist() if i.filename.startswith("system/"))
            sys_mib = sys_bytes / (1024.0 * 1024.0)
            record("system_budget", sys_mib < 215.0, f"{sys_bytes:,} B = {sys_mib:.2f} MiB (headroom +{230.0-sys_mib:.2f} vs 230 / +{215.0-sys_mib:.2f} vs 215 MiB)")

            # Zero emulator-only contamination
            goldfish = [n for n in names if "goldfish" in n.lower()]
            record("no_emulator_files", len(goldfish) == 0, f"goldfish={goldfish}")
            record("no_trebuchet", "system/priv-app/Trebuchet.apk" not in names, "Trebuchet removed")
            record("has_initd_script", "system/etc/init.d/99tassve_tune" in names, "99tassve_tune present")

            # ELF scan across ALL /system ELFs (.so, .ko, bin/, xbin/)
            armv7_hits = []
            elf_checked = 0
            for info in zr.infolist():
                n = info.filename
                if not n.startswith("system/"):
                    continue
                if n.endswith((".so", ".ko")) or n.startswith(("system/bin/", "system/xbin/")):
                    data = zr.read(n)
                    is_elf, arch, err = parse_arm_arch(data)
                    if is_elf:
                        elf_checked += 1
                        if arch is not None and arch >= 10:  # Tag_CPU_arch 10 = ARMv7
                            armv7_hits.append((n, arch))
            record("zero_armv7_elf", len(armv7_hits) == 0, f"checked={elf_checked} armv7={armv7_hits}")

            # Verify patched/injected APKs & JARs
            patched_cm_apks = [
                "system/framework/framework-res.apk",
                "system/priv-app/SystemUI.apk",
                "system/priv-app/Keyguard.apk",
                "system/priv-app/Dialer.apk",
                "system/priv-app/Settings.apk",
                "system/priv-app/Contacts.apk",
                "system/priv-app/Mms.apk",
                "system/priv-app/TeleService.apk",
                "system/app/LatinIME.apk",
            ]
            tassve_apks = sorted(n for n in names if os.path.basename(n).startswith("TassVE") and n.endswith(".apk"))
            record("tassve_11_apks", len(tassve_apks) == 11, f"count={len(tassve_apks)}")

            home_pkgs = []
            for apk_rel in patched_cm_apks + tassve_apks:
                local = os.path.join(tmp, os.path.basename(apk_rel))
                with open(local, "wb") as f:
                    f.write(zr.read(apk_rel))

                # aapt integrity
                rc_a = subprocess.call([AAPT, "dump", "xmltree", local, "AndroidManifest.xml"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                assert rc_a == 0, f"aapt failed on {apk_rel}"

                # zipalign -c 4
                rc_z = subprocess.call([ZIPALIGN, "-c", "4", local], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                assert rc_z == 0, f"zipalign failed on {apk_rel}"

                # arsc_mod4 == 0
                with zipfile.ZipFile(local, "r") as za:
                    ai = za.getinfo("resources.arsc")
                    with open(local, "rb") as fp:
                        fp.seek(ai.header_offset + 26)
                        fnl, exl = struct.unpack("<HH", fp.read(4))
                        off = ai.header_offset + 30 + fnl + exl
                    assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f"arsc misaligned: {apk_rel}"

                    # TassVE APKs: 0 .so + jarsigner verified
                    if apk_rel in tassve_apks:
                        sos = [x for x in za.namelist() if x.endswith(".so")]
                        assert len(sos) == 0, f".so inside {apk_rel}: {sos}"
                        assert verify_jarsigner(local), f"jarsigner failed on {apk_rel}"
                    else:
                        # CM11 APKs: preserve exact original AndroidManifest.xml + CERT.RSA byte-for-byte!
                        with zipfile.ZipFile(io.BytesIO(zcm.read(apk_rel)), "r") as zorig:
                            assert sha256_bytes(za.read("AndroidManifest.xml")) == sha256_bytes(zorig.read("AndroidManifest.xml")), f"Manifest modified: {apk_rel}"
                            assert sha256_bytes(za.read("META-INF/CERT.RSA")) == sha256_bytes(zorig.read("META-INF/CERT.RSA")), f"CERT.RSA modified: {apk_rel}"
                        if apk_rel == "system/app/LatinIME.apk":
                            with zipfile.ZipFile(io.BytesIO(zcm.read(apk_rel)), "r") as zorig:
                                dicts = [x for x in zorig.namelist() if x.startswith("res/raw/") and x.endswith(".dict")]
                                for dn in dicts:
                                    assert sha256_bytes(za.read(dn)) == sha256_bytes(zorig.read(dn)), f"Dict modified: {dn}"

                # Check HOME intent
                xml_out = subprocess.check_output([AAPT, "dump", "xmltree", local, "AndroidManifest.xml"], text=True, errors="replace")
                if "android.intent.category.HOME" in xml_out:
                    home_pkgs.append(apk_rel)

            record("apks_integrity_align_sig", True, f"{len(patched_cm_apks)} CM11 + {len(tassve_apks)} TassVE APKs OK (aapt/zipalign/arsc_mod4/sig)")
            real_homes = [p for p in home_pkgs if p != "system/priv-app/Settings.apk"]
            record("single_home_launcher", real_homes == ["system/priv-app/TassVELauncher.apk"], f"HOME={real_homes} (Settings.apk CryptKeeper ignored)")

            # Verify DEX method counts + baksmali decode on every patched JAR & key APK
            dex_targets = [
                "system/framework/conscrypt.jar",
                "system/framework/framework.jar",
                "system/framework/framework2.jar",
                "system/framework/android.policy.jar",
                "system/framework/services.jar",
                "system/priv-app/SystemUI.apk",
                "system/priv-app/Keyguard.apk",
                "system/priv-app/Dialer.apk",
            ]
            for rel in dex_targets:
                local = os.path.join(tmp, os.path.basename(rel))
                data = zr.read(rel)
                with open(local, "wb") as f:
                    f.write(data)
                with zipfile.ZipFile(local, "r") as zd:
                    dex = zd.read("classes.dex")
                    mth = struct.unpack_from("<I", dex, 88)[0]
                    assert mth <= 65535, f"{rel} DEX overflow: {mth}"
                    if rel == "system/framework/conscrypt.jar":
                        assert b"TLSv1.2" in dex and b"TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256" in dex
                    if rel == "system/framework/framework2.jar":
                        assert b"PixelAlertSheetHelper" in dex and b"PixelVolumeController" in dex
                # Full baksmali verify
                out_sm = os.path.join(tmp, "sm_" + os.path.basename(rel))
                subprocess.check_call(["java", "-jar", BAKSMALI, "d", "-a", "19", "-o", out_sm, local])
                record(f"dex_{os.path.basename(rel)}", True, f"methods={mth}/65535 baksmali=OK")

            # Check no "No wlan0" hardcoded in SystemUI / TassVESettings
            for chk_apk in ("system/priv-app/SystemUI.apk", "system/priv-app/TassVESettings.apk"):
                with zipfile.ZipFile(io.BytesIO(zr.read(chk_apk)), "r") as za:
                    dex = za.read("classes.dex")
                    assert b"No wlan0" not in dex and b"without wlan0" not in dex, f"Found hardcoded wlan0 error in {chk_apk}"
            record("wifi_eth0_clean", True, "zero 'No wlan0' strings in SystemUI & TassVESettings")

            # Fonts & system_fonts.xml
            fonts_xml = zr.read("system/etc/system_fonts.xml").decode("utf-8")
            record("system_fonts_xml", "sans-serif-medium" in fonts_xml, "sans-serif-medium declared")
            gsf_names = [
                "Roboto-Regular.ttf", "Roboto-Medium.ttf", "Roboto-Bold.ttf", "Roboto-Light.ttf", "Roboto-Thin.ttf",
                "Roboto-Italic.ttf", "Roboto-MediumItalic.ttf", "Roboto-BoldItalic.ttf", "Roboto-LightItalic.ttf", "Roboto-ThinItalic.ttf",
                "RobotoCondensed-Regular.ttf", "RobotoCondensed-Bold.ttf", "RobotoCondensed-Italic.ttf", "RobotoCondensed-BoldItalic.ttf",
            ]
            for fn in gsf_names:
                fb = zr.read(f"system/fonts/{fn}")
                assert fb[:4] == b"\x00\x01\x00\x00" and b"fvar" not in fb[:4096], f"Bad TTF: {fn}"
            record("google_sans_14_ttfs", True, "14 static TTFs verified (no fvar)")

            # CA certs
            ca_cnt = len([n for n in names if n.startswith("system/etc/security/cacerts/") and re.match(r"^[0-9a-f]{8}\.\d+$", os.path.basename(n))])
            record("cacerts_count", ca_cnt == 174, f"count={ca_cnt}")

            # Keylayouts
            for kl in ("sec_key.kl", "sec_keypad.kl", "Generic.kl", "qwerty.kl"):
                kt = zr.read(f"system/usr/keylayout/{kl}").decode("utf-8")
                assert re.search(r"^key\s+139\s+APP_SWITCH\b", kt, re.M), f"key 139 not APP_SWITCH in {kl}"
            record("keylayout_139", True, "sec_key/sec_keypad/Generic/qwerty -> APP_SWITCH")

            # build.prop
            bp = zr.read("system/build.prop").decode("utf-8")
            for req in ("wifi.interface=eth0", "wifi.ap.interface=wl0.1", "ro.config.low_ram=true", "ro.sf.lcd_density=120", "ro.modversion=TassVE-MiniPixel-KK444-GT-S5570I"):
                assert req in bp, f"Missing build.prop line: {req}"
            record("build_prop_ok", True, "hardware props + TassVE branding OK")

            # updater-script
            us = zr.read("META-INF/com/google/android/updater-script").decode("utf-8")
            check_updater_script(us, names)
            missing_meta = []
            for m in re.finditer(r'set_metadata\("(/system/[^"]+)"', us):
                rel = m.group(1).lstrip("/")
                if rel not in names and rel.rstrip("/") not in {x.rstrip("/") for x in names} and not any(x.startswith(rel + "/") for x in names):
                    if f'"{m.group(1)}"' not in us.split("symlink(")[1].split("set_metadata_recursive(")[0]:
                        missing_meta.append(rel)
            record("updater_script_ok", len(missing_meta) == 0 and "99tassve_tune" in us and '"GT-S5570I"' in us and '"tassve"' in us, f"missing_meta={missing_meta}")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    # Write SHA256SUMS.txt
    sums_path = os.path.join(out_dir, "SHA256SUMS.txt")
    lines = []
    for p in (cwm_zip, rom_zip):
        h = sha256_file(p)
        sz = os.path.getsize(p)
        lines.append(f"{h}  {os.path.basename(p)}  ({sz:,} B)")
    with open(sums_path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    print(f"=== SHA256SUMS.txt ===\n" + "\n".join(lines))
    print(f"VALIDATION_ALL_PASS checks={len(results)}")


if __name__ == "__main__":
    main()
