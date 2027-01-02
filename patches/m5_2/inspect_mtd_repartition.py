#!/usr/bin/env python3
"""
Milestone 5.2 — Deliverable 3: MTD Repartition Feasibility Inspector (Prep for M5.4)
Inspects CM11's boot.img header cmdline and decompressed LZMA zImage kernel config/strings
to determine whether CONFIG_MTD_CMDLINE_PARTS (`mtdparts=`) is supported.
"""
import gzip
import lzma
import os
import re
import struct
import sys


def inspect_boot_img(boot_img_path, current_system_mib=None):
    data = open(boot_img_path, "rb").read()
    magic, ksize, kaddr, rsize, raddr, ssize, saddr, tags, pagesz, u1, u2, name, cmdline = struct.unpack(
        "<8sIIIIIIIIII16s512s", data[:576]
    )
    assert magic == b"ANDROID!", f"Bad boot.img magic: {magic!r}"
    hdr_cmdline = cmdline.rstrip(b"\0").decode("ascii", "replace")

    zimg = data[pagesz:pagesz + ksize]
    lzma_idx = zimg.find(b"\x5d\x00\x00")
    assert lzma_idx >= 0, "LZMA kernel payload not found inside zImage"
    vmlinux = lzma.LZMADecompressor(format=lzma.FORMAT_ALONE).decompress(zimg[lzma_idx:])

    ik_st = vmlinux.find(b"IKCFG_ST")
    ik_ed = vmlinux.find(b"IKCFG_ED", ik_st) if ik_st >= 0 else -1
    assert ik_st >= 0 and ik_ed > ik_st, "Embedded IKCFG (/proc/config.gz) not found"
    cfg = gzip.decompress(vmlinux[ik_st + 8:ik_ed]).decode("utf-8", "replace")

    cfg_map = {}
    for line in cfg.splitlines():
        if "=" in line and not line.startswith("#"):
            k, v = line.split("=", 1)
            cfg_map[k] = v

    keys = [
        "CONFIG_CMDLINE",
        "CONFIG_CMDLINE_EXTEND",
        "CONFIG_MTD_PARTITIONS",
        "CONFIG_MTD_CMDLINE_PARTS",
        "CONFIG_MTD_ONENAND_BCM_XBOARD",
        "CONFIG_MTD_NAND_BRCM_NVSRAM",
        "CONFIG_YAFFS_FS",
        "CONFIG_YAFFS_YAFFS2",
    ]
    print(f"boot.img: size={len(data)} B, ksize={ksize} B, rsize={rsize} B, pagesz={pagesz}")
    print(f"boot.img header cmdline: {hdr_cmdline!r}")
    print(f"zImage LZMA offset={lzma_idx}, decompressed vmlinux={len(vmlinux)} B")
    for k in keys:
        print(f"  {k}={cfg_map.get(k, 'NOT_SET')}")

    has_mtdparts = b"mtdparts=" in vmlinux
    has_cmdlinepart = b"cmdlinepart" in vmlinux
    print(f"vmlinux strings: mtdparts={has_mtdparts}, cmdlinepart={has_cmdlinepart}")

    for label, val in [("230MiB (0x0e600000)", 0x0E600000), ("197.25MiB (0x0c540000)", 0x0C540000)]:
        cnt = vmlinux.count(struct.pack("<I", val))
        print(f"  hardcoded u32 {label}: count={cnt}")

    supported = (
        cfg_map.get("CONFIG_MTD_CMDLINE_PARTS") == "y"
        and cfg_map.get("CONFIG_CMDLINE_EXTEND") == "y"
        and has_mtdparts
        and has_cmdlinepart
    )
    print(f"VERDICT: CONFIG_MTD_CMDLINE_PARTS={'SUPPORTED' if supported else 'UNSUPPORTED'}")
    if current_system_mib is not None:
        # Target 10-15 MiB YAFFS2 bad-block & growth reserve above current unpacked /system
        new_sys_mib = int((current_system_mib + 15) // 5 * 5)
        gain_mib = 230.0 - new_sys_mib
        print(f"  current /system={current_system_mib:.2f} MiB -> safe M5.4 /system={new_sys_mib} MiB -> /data gain=+{gain_mib:.0f} MiB ({197.25+gain_mib:.2f} MiB total)")
    return 0 if supported else 1


if __name__ == "__main__":
    p = sys.argv[1]
    sys_mib = float(sys.argv[2]) if len(sys.argv) > 2 else None
    sys.exit(inspect_boot_img(p, sys_mib))
