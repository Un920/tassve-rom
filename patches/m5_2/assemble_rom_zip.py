#!/usr/bin/env python3
"""
Milestone 5.2 — Assemble & sign TassVE_MiniPixel_KK444_GT-S5570I.zip
from read-only CM11 base ZIP + rebased M3/M4 binaries + 11 pure-DEX TassVE apps +
Google Sans Flex static TTFs + 174 modern CA roots + keylayouts + init.d/99tassve_tune.
"""
import hashlib
import os
import re
import shutil
import subprocess
import sys
import zipfile

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ARTIFACTS = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts"))
OPT_APK_PY = os.path.join(REPO_ROOT, "patches", "m4_8", "optimize_apk.py")
GEN_FONTS_PY = os.path.join(REPO_ROOT, "patches", "m4_7a", "gen_google_sans_fonts.py")
GOOGLE_SANS_SRC = os.path.join(ARTIFACTS, "m4_assets", "fonts", "google_sans_flex", "GoogleSansFlex-Regular.ttf")
CACERTS_SRC = os.path.join(ARTIFACTS, "tools", "cacerts")

REMOVE_PRIV_APPS = {
    "Trebuchet.apk",
    "ThemeChooser.apk",
    "VoiceDialer.apk",
    "WallpaperCropper.apk",
}

REMOVE_APPS = {
    "Apollo.apk",
    "BasicDreams.apk",
    "Browser.apk",
    "CMFileManager.apk",
    "Calculator.apk",
    "Calendar.apk",
    "Camera2.apk",
    "DSPManager.apk",
    "DeskClock.apk",
    "Development.apk",
    "DocumentsUI.apk",
    "DownloadProviderUi.apk",
    "Gallery2.apk",
    "LiveWallpapers.apk",
    "LiveWallpapersPicker.apk",
    "LockClock.apk",
    "PicoTts.apk",
    "PrintSpooler.apk",
    "SoundRecorder.apk",
    "Term.apk",
    "WhisperPush.apk",
}

PRIV_TASSVE_APPS = [
    "TassVELauncher.apk",
    "TassVESettings.apk",
    "TassVEStyle.apk",
    "TassVEContacts.apk",
    "TassVEMessages.apk",
    "TassVEPhone.apk",
]
REG_TASSVE_APPS = [
    "TassVEFiles.apk",
    "TassVEClock.apk",
    "TassVECalculator.apk",
    "TassVEGallery.apk",
    "TassVECamera.apk",
]

INIT_D_SCRIPT = """#!/system/bin/sh
# TassVE M5.2 CM11 GT-S5570I boot tuning + one-time first-boot setup
if [ "$(getprop sys.tassve.tuned 2>/dev/null)" = "1" ]; then
    exit 0
fi

LMK_MINFREE="2048,3072,4096,5120,6144,8192"

apply_vm_io() {
    echo 50 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
    if [ -b /dev/block/zram0 ]; then
        echo 40 > /proc/sys/vm/swappiness 2>/dev/null
    else
        echo 0 > /proc/sys/vm/swappiness 2>/dev/null
    fi
    echo 10 > /proc/sys/vm/dirty_ratio 2>/dev/null
    echo 3 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
    echo 2048 > /proc/sys/vm/min_free_kbytes 2>/dev/null

    for dev in /sys/block/mtdblock*/queue/scheduler /sys/block/mmcblk*/queue/scheduler; do
        if [ -f "$dev" ]; then
            case "$(cat "$dev" 2>/dev/null)" in
                *noop*) echo noop > "$dev" 2>/dev/null ;;
                *deadline*) echo deadline > "$dev" 2>/dev/null ;;
            esac
        fi
    done
}

apply_lmk() {
    if [ -f /sys/module/lowmemorykiller/parameters/minfree ]; then
        echo "$LMK_MINFREE" > /sys/module/lowmemorykiller/parameters/minfree 2>/dev/null
    fi
}

apply_vm_io
apply_lmk

(
    i=0
    while [ "$i" -lt 90 ]; do
        bc="$(getprop sys.boot_completed 2>/dev/null)"
        case "$bc" in
            1) break ;;
        esac
        sleep 2
        i=$((i + 1))
    done
    sleep 3
    apply_vm_io
    apply_lmk

    if [ ! -f /data/system/.tassve_m5_init_done ]; then
        pm disable com.android.dialer/com.android.dialer.DialtactsActivity >/dev/null 2>&1
        pm disable com.android.contacts/com.android.contacts.activities.PeopleActivity >/dev/null 2>&1
        for c in \\
            com.android.settings/.Settings \\
            'com.android.settings/.Settings$WifiSettingsActivity' \\
            'com.android.settings/.Settings$WirelessSettingsActivity' \\
            'com.android.settings/.Settings$BluetoothSettingsActivity' \\
            'com.android.settings/.Settings$DisplaySettingsActivity' \\
            'com.android.settings/.Settings$SoundSettingsActivity' \\
            'com.android.settings/.Settings$ManageApplicationsActivity' \\
            com.android.settings/.applications.InstalledAppDetails \\
            'com.android.settings/.Settings$SecuritySettingsActivity' \\
            'com.android.settings/.Settings$DateTimeSettingsActivity' \\
            'com.android.settings/.Settings$LocalePickerActivity' \\
            'com.android.settings/.Settings$InputMethodAndLanguageSettingsActivity' \\
            'com.android.settings/.Settings$DeviceInfoSettingsActivity' \\
            'com.android.settings/.Settings$StorageSettingsActivity' \\
            'com.android.settings/.Settings$DevelopmentSettingsActivity' \\
            'com.android.settings/.Settings$PowerUsageSummaryActivity'; do
            pm disable "$c" >/dev/null 2>&1
        done
        settings put secure show_ime_with_hard_keyboard 1 >/dev/null 2>&1
        settings put system tassve_lock_clock_style stacked >/dev/null 2>&1
        settings put system tassve_lock_tint 0 >/dev/null 2>&1
        settings put system tassve_qs_tiles wifi,data,sound,rotate,bt,airplane,battery,settings >/dev/null 2>&1
        settings put global window_animation_scale 1.0 >/dev/null 2>&1
        settings put global transition_animation_scale 1.0 >/dev/null 2>&1
        settings put global animator_duration_scale 1.0 >/dev/null 2>&1
        settings put secure sms_default_application com.android.mms >/dev/null 2>&1
        touch /data/system/.tassve_m5_init_done 2>/dev/null
    fi

    cur="$(cat /sys/module/lowmemorykiller/parameters/minfree 2>/dev/null)"
    setprop sys.tassve.tuned 1
    log -t TassveTune "applied vm/io/lmk minfree=$cur"
) >/dev/null 2>&1 </dev/null &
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
    subprocess.check_call([
        "keytool", "-genkeypair", "-keystore", keystore_path,
        "-storepass", "tassve19", "-keypass", "tassve19",
        "-alias", "tassve_ota", "-keyalg", "RSA", "-keysize", "2048",
        "-validity", "10000", "-sigalg", "SHA256withRSA",
        "-dname", "CN=TassVE OTA,O=TassVE,C=US",
    ], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def patch_keylayouts(stage_sys):
    kl_dir = os.path.join(stage_sys, "usr", "keylayout")
    for fn in ("sec_key.kl", "sec_keypad.kl", "Generic.kl", "qwerty.kl"):
        p = os.path.join(kl_dir, fn)
        assert os.path.exists(p), f"Missing keylayout: {p}"
        txt = open(p, "r", encoding="utf-8").read()
        new_txt, n = re.subn(r"^(key\s+139\s+)MENU\b", r"\1APP_SWITCH", txt, flags=re.M)
        assert n >= 1, f"key 139 MENU not found in {fn}"
        with open(p, "w", encoding="utf-8", newline="\n") as f:
            f.write(new_txt)
        print(f"  Keylayout patched: {fn} (key 139 MENU -> APP_SWITCH)")


def patch_system_fonts_xml(stage_sys):
    p = os.path.join(stage_sys, "etc", "system_fonts.xml")
    txt = open(p, "r", encoding="utf-8").read().replace("\r\n", "\n")
    if "sans-serif-medium" not in txt:
        medium_block = """    <family>
        <nameset>
            <name>sans-serif-medium</name>
        </nameset>
        <fileset>
            <file>Roboto-Medium.ttf</file>
            <file>Roboto-MediumItalic.ttf</file>
        </fileset>
    </family>

    <family>
        <nameset>
            <name>sans-serif-light</name>"""
        txt, n = re.subn(r"<family>\s*<nameset>\s*<name>sans-serif-light</name>", medium_block, txt, count=1)
        assert n == 1, "sans-serif-light anchor missing in system_fonts.xml"
        with open(p, "w", encoding="utf-8", newline="\n") as f:
            f.write(txt)
    print("  system_fonts.xml patched (sans-serif-medium)")


def inject_modern_cacerts(stage_sys):
    dst_dir = os.path.join(stage_sys, "etc", "security", "cacerts")
    existing = set(os.listdir(dst_dir))
    existing_fps = set()
    for fn in existing:
        full = os.path.join(dst_dir, fn)
        txt = open(full, "rb").read()
        existing_fps.add(hashlib.sha256(txt).hexdigest())
    added = 0
    for fn in sorted(os.listdir(CACERTS_SRC)):
        if not fn.endswith(".pem"):
            continue
        h = fn[:-4]
        src_p = os.path.join(CACERTS_SRC, fn)
        data = open(src_p, "rb").read()
        # Deduplicate by PEM body hash
        idx = 0
        while f"{h}.{idx}" in existing:
            idx += 1
        target = f"{h}.{idx}"
        with open(os.path.join(dst_dir, target), "wb") as f:
            f.write(data.replace(b"\r\n", b"\n"))
        existing.add(target)
        added += 1
    total = len([f for f in os.listdir(dst_dir) if re.match(r"^[0-9a-f]{8}\.\d+$", f)])
    print(f"  CA certs injected: +{added} -> total={total}")
    return total


def patch_build_prop(stage_sys):
    p = os.path.join(stage_sys, "build.prop")
    lines = open(p, "r", encoding="utf-8").read().replace("\r\n", "\n").splitlines()
    overrides = {
        "ro.build.display.id": "TassVE Mini Pixel 4.4.4 KTU84Q",
        "ro.modversion": "TassVE-MiniPixel-KK444-GT-S5570I",
        "ro.cm.display.version": "TassVE-MiniPixel-KK444",
    }
    seen = set()
    out = []
    for line in lines:
        if "=" in line and not line.lstrip().startswith("#"):
            k = line.split("=", 1)[0].strip()
            if k in overrides:
                out.append(f"{k}={overrides[k]}")
                seen.add(k)
                continue
        out.append(line)
    for k, v in overrides.items():
        if k not in seen:
            out.append(f"{k}={v}")
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out) + "\n")
    print("  build.prop branded (CM11/Broadcom hardware props preserved)")


def build_updater_script(orig_script_bytes, stage_root):
    lines = orig_script_bytes.decode("utf-8").replace("\r\n", "\n").splitlines()
    out = [
        'assert(getprop("ro.product.device") == "tassve" ||',
        '       getprop("ro.build.product") == "tassve" ||',
        '       getprop("ro.product.device") == "GT-S5570I" ||',
        '       getprop("ro.build.product") == "GT-S5570I" ||',
        '       getprop("ro.product.device") == "GT-S5570i" ||',
        '       getprop("ro.build.product") == "GT-S5570i" ||',
        '       getprop("ro.product.device") == "gt-s5570i" ||',
        '       getprop("ro.build.product") == "gt-s5570i" ||',
        '       abort("This package is for device: tassve,GT-S5570I; this device is " + getprop("ro.product.device") + "."););',
        'ui_print("========================================");',
        'ui_print(" TassVE Mini Pixel KK 4.4.4 (GT-S5570I)");',
        'ui_print(" Base: CM11 ARMv6 + VFP | M5.2 Build");',
        'ui_print("========================================");',
        'show_progress(0.500000, 0);',
    ]
    # Collect symlinks that will be created so we don't drop their set_metadata lines
    skip = False
    for line in lines:
        s = line.strip()
        # Skip original assert block (lines 1-5), backuptool backup/restore, and otasigcheck
        if s.startswith("assert(") or s.startswith('getprop("ro.build.product")') or s.startswith('getprop("ro.product.device")') or s.startswith('abort("This package'):
            continue
        if any(k in s for k in ("backuptool.sh", "backuptool.functions", "otasigcheck.sh", "releasekey", "sha1_check(")):
            continue
        if s.startswith('mount("yaffs2", "MTD", "userdata", "/data");') or s == 'unmount("/data");':
            continue
        if s == 'mount("yaffs2", "MTD", "system", "/system");' and len(out) < 20:
            continue
        if s == 'unmount("/system");' and len(out) < 20:
            continue
        if s == "show_progress(0.500000, 0);":
            continue
        # Drop explicit set_metadata("/system/...") lines whose target was removed
        m_sm = re.match(r'^set_metadata\("(/system/[^"]+)"', s)
        if m_sm:
            rel = m_sm.group(1).lstrip("/")
            full = os.path.join(stage_root, rel.replace("/", os.sep))
            if not os.path.exists(full):
                continue
        out.append(line)
        if s == 'set_metadata("/system/etc/init.d", "uid", 0, "gid", 0, "mode", 0755, "capabilities", 0x0, "selabel", "u:object_r:system_file:s0");':
            out.append('set_metadata("/system/etc/init.d/99tassve_tune", "uid", 0, "gid", 0, "mode", 0755, "capabilities", 0x0, "selabel", "u:object_r:system_file:s0");')
    return ("\n".join(out) + "\n").encode("utf-8")


def main():
    if len(sys.argv) != 7:
        print("Usage: assemble_rom_zip.py <cm11.zip> <rebased_out_dir> <tassve_apps_dir> <work_dir> <keystore.jks> <final_rom.zip>")
        sys.exit(2)
    cm11_zip, rebased_dir, apps_dir, work_dir, keystore_path, out_zip = sys.argv[1:7]
    stage = os.path.join(work_dir, "staging")
    if os.path.exists(stage):
        shutil.rmtree(stage)
    os.makedirs(stage, exist_ok=True)
    os.makedirs(os.path.dirname(out_zip), exist_ok=True)

    print("=== [1/6] Extract CM11 base ZIP (read-only) ===")
    with zipfile.ZipFile(cm11_zip, "r") as z:
        z.extractall(stage)

    stage_sys = os.path.join(stage, "system")

    print("=== [2/6] Debloat stock replacements & unused assets ===")
    for fn in sorted(REMOVE_PRIV_APPS):
        p = os.path.join(stage_sys, "priv-app", fn)
        if os.path.exists(p):
            os.remove(p)
    for fn in sorted(REMOVE_APPS):
        p = os.path.join(stage_sys, "app", fn)
        if os.path.exists(p):
            os.remove(p)
    for drel in (os.path.join("tts", "lang_pico"), os.path.join("usr", "srec")):
        dp = os.path.join(stage_sys, drel)
        if os.path.isdir(dp):
            shutil.rmtree(dp)

    # Optimize kept CM11 APKs (Settings, Contacts, Mms, TeleService) for 4B alignment + safe high-DPI prune
    for sub, fn in [("priv-app", "Settings.apk"), ("priv-app", "Contacts.apk"), ("priv-app", "Mms.apk"), ("priv-app", "TeleService.apk")]:
        p = os.path.join(stage_sys, sub, fn)
        tmp_p = p + ".opt"
        subprocess.check_call([sys.executable, OPT_APK_PY, p, tmp_p, "--prune-high-dpi"])
        os.replace(tmp_p, p)

    print("=== [3/6] Inject rebased framework/apps, 11 TassVE APKs, fonts, CA certs ===")
    for sub in ("framework", "priv-app", "app"):
        src_sub = os.path.join(rebased_dir, sub)
        if os.path.isdir(src_sub):
            for fn in os.listdir(src_sub):
                shutil.copy2(os.path.join(src_sub, fn), os.path.join(stage_sys, sub, fn))
                print(f"  INJECT rebased {sub}/{fn}")

    for fn in PRIV_TASSVE_APPS:
        shutil.copy2(os.path.join(apps_dir, fn), os.path.join(stage_sys, "priv-app", fn))
    for fn in REG_TASSVE_APPS:
        shutil.copy2(os.path.join(apps_dir, fn), os.path.join(stage_sys, "app", fn))
    print(f"  INJECT 11 pure-DEX TassVE*.apk (6 priv-app, 5 app)")

    # Generate 14 static Google Sans Flex TTFs into system/fonts/
    fonts_tmp = os.path.join(work_dir, "gsf_fonts")
    if os.path.exists(fonts_tmp):
        shutil.rmtree(fonts_tmp)
    subprocess.check_call([sys.executable, GEN_FONTS_PY, GOOGLE_SANS_SRC, fonts_tmp])
    for fn in sorted(os.listdir(fonts_tmp)):
        if fn.endswith(".ttf"):
            shutil.copy2(os.path.join(fonts_tmp, fn), os.path.join(stage_sys, "fonts", fn))
    patch_system_fonts_xml(stage_sys)
    inject_modern_cacerts(stage_sys)

    print("=== [4/6] Apply GT-S5570I hardware quirks (keylayout, init.d, build.prop) ===")
    patch_keylayouts(stage_sys)
    initd_dir = os.path.join(stage_sys, "etc", "init.d")
    os.makedirs(initd_dir, exist_ok=True)
    with open(os.path.join(initd_dir, "99tassve_tune"), "w", encoding="utf-8", newline="\n") as f:
        f.write(INIT_D_SCRIPT.replace("\r\n", "\n"))
    patch_build_prop(stage_sys)

    # Remove old CM11 signatures & releasekey/otacert
    for rel in ("META-INF/CERT.RSA", "META-INF/CERT.SF", "META-INF/MANIFEST.MF", "META-INF/com/android/otacert", "META-INF/org/cyanogenmod/releasekey"):
        rp = os.path.join(stage, rel.replace("/", os.sep))
        if os.path.exists(rp):
            os.remove(rp)

    # Rewrite updater-script cleanly
    us_p = os.path.join(stage, "META-INF", "com", "google", "android", "updater-script")
    us_new = build_updater_script(open(us_p, "rb").read(), stage)
    with open(us_p, "wb") as f:
        f.write(us_new)

    # Measure exact unpacked /system size
    sys_bytes = 0
    sys_files = 0
    for dp, _, fns in os.walk(stage_sys):
        for fn in fns:
            sys_bytes += os.path.getsize(os.path.join(dp, fn))
            sys_files += 1
    sys_mib = sys_bytes / (1024.0 * 1024.0)
    print(f"=== [5/6] Unpacked /system: {sys_bytes:,} B ({sys_mib:.2f} MiB, {sys_files} files) ===")
    print(f"  Headroom vs 230.00 MiB raw MTD: {230.0 - sys_mib:+.2f} MiB")
    print(f"  Headroom vs 215.00 MiB YAFFS2:  {215.0 - sys_mib:+.2f} MiB")
    assert sys_mib < 215.0, f"Unpacked /system exceeds 215 MiB safe YAFFS2 budget: {sys_mib:.2f} MiB"

    print("=== [6/6] Package & sign TassVE_MiniPixel_KK444_GT-S5570I.zip ===")
    unsigned_zip = os.path.join(work_dir, "TassVE_MiniPixel_KK444_GT-S5570I_unsigned.zip")
    if os.path.exists(unsigned_zip):
        os.remove(unsigned_zip)
    with zipfile.ZipFile(unsigned_zip, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zout:
        for dp, dns, fns in os.walk(stage):
            dns.sort()
            for fn in sorted(fns):
                full = os.path.join(dp, fn)
                arc = os.path.relpath(full, stage).replace(os.sep, "/")
                zi = zipfile.ZipInfo(arc, date_time=(2027, 1, 2, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                if arc.startswith(("system/bin/", "system/xbin/", "system/etc/init.d/")) or arc.endswith("update-binary"):
                    zi.external_attr = 0o100755 << 16
                else:
                    zi.external_attr = 0o100644 << 16
                with open(full, "rb") as fp:
                    zout.writestr(zi, fp.read())

    ensure_keystore(keystore_path)
    if os.path.exists(out_zip):
        os.remove(out_zip)
    subprocess.check_call([
        "jarsigner", "-keystore", keystore_path,
        "-storepass", "tassve19", "-keypass", "tassve19",
        "-sigalg", "SHA256withRSA", "-digestalg", "SHA-256",
        "-signedjar", out_zip, unsigned_zip, "tassve_ota",
    ], stdout=subprocess.DEVNULL)

    sz = os.path.getsize(out_zip)
    sha = sha256_file(out_zip)
    print(f"ROM_ZIP_OK size={sz} sys_bytes={sys_bytes} sys_mib={sys_mib:.2f} sha256={sha}")


if __name__ == "__main__":
    main()
