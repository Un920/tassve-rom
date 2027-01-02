#!/usr/bin/env python3
"""
Milestone 4.8 APK optimizer:
- Optionally replaces classes.dex (asserting < 65535 methods).
- Optionally prunes high-DPI (xhdpi/xxhdpi/xxxhdpi/tvdpi) res/* entries ONLY
  when a verified lower-density sibling (ldpi/mdpi/hdpi/nodpi/default) exists.
- 4-byte aligns EVERY non-directory ZIP_STORED entry (incl. resources.arsc,
  .dict, .ogg, .jpg, .png, .so).
- Preserves META-INF/*, AndroidManifest.xml, res/raw/*, res/xml/*, resources.arsc
  and verifies 100% SHA-256 identity for every res/raw/* and res/xml/* entry.
"""
import argparse
import hashlib
import os
import re
import struct
import sys
import zipfile

PRUNE_DENS = {'xhdpi', 'xxhdpi', 'xxxhdpi', 'tvdpi'}
KEEP_SIBLING_DENS = {'ldpi', 'mdpi', 'hdpi', 'nodpi', 'default'}
RES_RE = re.compile(r'^res/([^/]+)/(.+)$')
DENS_RE = re.compile(r'-(ldpi|mdpi|hdpi|xhdpi|xxhdpi|xxxhdpi|tvdpi|nodpi)\b')
NORM_RE = re.compile(r'-(ldpi|mdpi|hdpi|xhdpi|xxhdpi|xxxhdpi|tvdpi)\b')


def pad4(fp, name_bytes):
    rem = (fp.tell() + 30 + len(name_bytes)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('in_apk')
    ap.add_argument('out_apk')
    ap.add_argument('--dex', default=None)
    ap.add_argument('--prune-high-dpi', action='store_true')
    args = ap.parse_args()

    new_dex = None
    if args.dex:
        new_dex = open(args.dex, 'rb').read()
        method_count = struct.unpack_from('<I', new_dex, 88)[0]
        assert method_count < 65535, f'DEX exceeded 65535 methods: {method_count}'

    in_size = os.path.getsize(args.in_apk)
    os.makedirs(os.path.dirname(os.path.abspath(args.out_apk)), exist_ok=True)

    raw_xml_hashes = {}
    pruned_count = 0
    pruned_comp_bytes = 0
    aligned_stored = 0

    with zipfile.ZipFile(args.in_apk, 'r') as zin:
        infos = zin.infolist()

        # Build density sibling map when pruning high-DPI assets.
        by_base = {}
        if args.prune_high_dpi:
            for info in infos:
                fn = info.filename
                m = RES_RE.match(fn)
                if not m:
                    continue
                folder, leaf = m.group(1), m.group(2)
                dm = DENS_RE.search(folder)
                dens = dm.group(1) if dm else 'default'
                norm_folder = NORM_RE.sub('', folder)
                by_base.setdefault((norm_folder, leaf), set()).add(dens)

        def should_prune(fn):
            if not args.prune_high_dpi:
                return False
            if fn.startswith('META-INF/') or fn.startswith('res/raw/') or fn.startswith('res/xml/'):
                return False
            if fn in ('AndroidManifest.xml', 'classes.dex', 'resources.arsc'):
                return False
            m = RES_RE.match(fn)
            if not m:
                return False
            folder, leaf = m.group(1), m.group(2)
            dm = DENS_RE.search(folder)
            if not dm:
                return False
            dens = dm.group(1)
            if dens not in PRUNE_DENS:
                return False
            norm_folder = NORM_RE.sub('', folder)
            sibs = by_base.get((norm_folder, leaf), set())
            return bool(sibs & KEEP_SIBLING_DENS)

        seen = set()
        with zipfile.ZipFile(args.out_apk, 'w') as zout:
            for info in infos:
                fn = info.filename
                if fn in seen:
                    continue
                seen.add(fn)

                if should_prune(fn):
                    pruned_count += 1
                    pruned_comp_bytes += info.compress_size
                    continue

                if fn == 'classes.dex' and new_dex is not None:
                    data = new_dex
                else:
                    data = zin.read(fn)

                if fn.startswith('res/raw/') or fn.startswith('res/xml/'):
                    raw_xml_hashes[fn] = hashlib.sha256(data).hexdigest()

                zi = zipfile.ZipInfo(filename=fn, date_time=info.date_time)
                if fn == 'resources.arsc' or info.compress_type == zipfile.ZIP_STORED:
                    zi.compress_type = zipfile.ZIP_STORED
                else:
                    zi.compress_type = info.compress_type
                zi.external_attr = info.external_attr
                zi.create_system = info.create_system
                zi.flag_bits = info.flag_bits & ~0x8
                zi.extra = b''
                if zi.compress_type == zipfile.ZIP_STORED and not fn.endswith('/'):
                    zi.extra = pad4(zout.fp, fn.encode('utf-8'))
                    aligned_stored += 1
                zout.writestr(zi, data)

    # Post-write integrity verification.
    with zipfile.ZipFile(args.out_apk, 'r') as zchk:
        names = zchk.namelist()
        assert len(names) == len(set(names)), 'Duplicate zip entries found'
        for rn, expected_hash in raw_xml_hashes.items():
            actual_hash = hashlib.sha256(zchk.read(rn)).hexdigest()
            assert actual_hash == expected_hash, f'Modified res entry: {rn}'
        with open(args.out_apk, 'rb') as fp:
            for info in zchk.infolist():
                if info.compress_type == zipfile.ZIP_STORED and not info.filename.endswith('/'):
                    fp.seek(info.header_offset + 26)
                    fn_len, ex_len = struct.unpack('<HH', fp.read(4))
                    data_off = info.header_offset + 30 + fn_len + ex_len
                    assert data_off % 4 == 0, f'Misaligned STORED entry {info.filename}: off%4={data_off%4}'

    out_size = os.path.getsize(args.out_apk)
    saved_kb = (in_size - out_size) / 1024.0
    print(
        f'OPT_APK_OK pruned={pruned_count} saved_kb={saved_kb:.1f} '
        f'aligned_stored={aligned_stored} raw_xml_verified={len(raw_xml_hashes)} '
        f'in_bytes={in_size} out_bytes={out_size}'
    )


if __name__ == '__main__':
    main()
