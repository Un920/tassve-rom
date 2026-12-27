#!/usr/bin/env python3
"""Clean APK repack helper preserving original META-INF, AndroidManifest.xml,
classes.dex, and untouched res/raw + res/xml bytes, while using res_apk entry
paths for res/* so every path matches aapt2's compiled resources.arsc (-v4 safe!).

Injects compiled binary PNG/.9.png assets from assets_dir directly (preserving
npTc chunks) matching either exact path or stripped -v4 path.
"""
import hashlib
import os
import re
import struct
import sys
import zipfile


def pad4(fp, name_bytes):
    rem = (fp.tell() + 30 + len(name_bytes)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)


def strip_v4(path):
    return re.sub(r'-v\d+/', '/', path)


def main():
    base_apk, res_apk, assets_dir, out_apk = sys.argv[1:5]
    replace_xml = set()
    add_new = set()
    verify_raw = False
    for arg in sys.argv[5:]:
        if arg.startswith('--replace-xml='):
            v = arg.split('=', 1)[1].strip()
            if v:
                replace_xml.update(x.strip() for x in v.split(',') if x.strip())
        elif arg.startswith('--add-new='):
            v = arg.split('=', 1)[1].strip()
            if v:
                add_new.update(x.strip() for x in v.split(',') if x.strip())
        elif arg == '--verify-raw':
            verify_raw = True

    assets = {}
    if assets_dir and os.path.isdir(assets_dir):
        for root, _, files in os.walk(assets_dir):
            for fn in files:
                full = os.path.join(root, fn)
                rel = os.path.relpath(full, assets_dir).replace(os.sep, '/')
                assets[rel] = open(full, 'rb').read()

    raw_hashes_before = {}
    seen = set()
    replaced_assets = 0
    replaced_xml = 0
    kept_base_xml = 0
    added_count = 0

    with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(res_apk, 'r') as zres, zipfile.ZipFile(out_apk, 'w') as zout:
        base_map = {}
        for item in zin.infolist():
            base_map[item.filename] = item
            if verify_raw and item.filename.startswith('res/raw/'):
                raw_hashes_before[item.filename] = hashlib.sha256(zin.read(item.filename)).hexdigest()

        # 1. Preserve original META-INF, AndroidManifest.xml, classes.dex, and non-res entries
        for item in zin.infolist():
            name = item.filename
            if name in seen or name == 'resources.arsc' or name.startswith('res/'):
                continue
            seen.add(name)
            data = zin.read(name)
            zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
            zi.compress_type = item.compress_type
            zi.external_attr = item.external_attr
            zi.create_system = item.create_system
            zi.flag_bits = item.flag_bits & ~0x8
            zi.extra = b''
            if zi.compress_type == zipfile.ZIP_STORED and (name.endswith('.png') or name.endswith('.so')):
                zi.extra = pad4(zout.fp, name.encode('utf-8'))
            zout.writestr(zi, data)

        # 2. Emit resources.arsc from res_apk (ZIP_STORED, 4B aligned)
        arsc_item = zres.getinfo('resources.arsc')
        zi = zipfile.ZipInfo(filename='resources.arsc', date_time=arsc_item.date_time)
        zi.compress_type = zipfile.ZIP_STORED
        zi.external_attr = arsc_item.external_attr
        zi.create_system = arsc_item.create_system
        zi.flag_bits = arsc_item.flag_bits & ~0x8
        zi.extra = pad4(zout.fp, b'resources.arsc')
        zout.writestr(zi, zres.read('resources.arsc'))
        seen.add('resources.arsc')

        # 3. Emit ALL res/* using res_apk entry names (guarantees 100% match with resources.arsc!)
        for item in zres.infolist():
            name = item.filename
            if name in seen or not name.startswith('res/'):
                continue
            seen.add(name)
            alt = strip_v4(name)
            base_hit = name if name in base_map else (alt if alt in base_map else None)

            if name.startswith('res/raw/') and base_hit:
                data = zin.read(base_hit)
                ct = base_map[base_hit].compress_type
            elif name in assets:
                data = assets[name]
                ct = zipfile.ZIP_STORED if name.endswith('.png') else item.compress_type
                replaced_assets += 1
            elif alt in assets:
                data = assets[alt]
                ct = zipfile.ZIP_STORED if name.endswith('.png') else item.compress_type
                replaced_assets += 1
            elif (name in replace_xml or alt in replace_xml):
                data = zres.read(name)
                ct = item.compress_type
                replaced_xml += 1
            elif base_hit and name.endswith('.xml') and ('/xml' in name or '/raw' in name):
                # Preserve untouched binary keyboard/layout XML bytes directly from base_apk
                data = zin.read(base_hit)
                ct = base_map[base_hit].compress_type
                kept_base_xml += 1
            else:
                data = zres.read(name)
                ct = base_map[base_hit].compress_type if base_hit else item.compress_type

            if name in add_new or alt in add_new:
                added_count += 1

            zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
            zi.compress_type = zipfile.ZIP_STORED if (name.endswith('.png') and ct == zipfile.ZIP_STORED) else ct
            zi.external_attr = item.external_attr
            zi.create_system = item.create_system
            zi.flag_bits = item.flag_bits & ~0x8
            zi.extra = b''
            if zi.compress_type == zipfile.ZIP_STORED and (name.endswith('.png') or name.endswith('.so')):
                zi.extra = pad4(zout.fp, name.encode('utf-8'))
            zout.writestr(zi, data)

    # 4. Self-verify output APK
    with zipfile.ZipFile(out_apk, 'r') as zchk:
        names = zchk.namelist()
        assert len(names) == len(set(names)), 'Duplicate entries in output APK!'
        info = zchk.getinfo('resources.arsc')
        with open(out_apk, 'rb') as fp:
            fp.seek(info.header_offset + 26)
            fl, el = struct.unpack('<HH', fp.read(4))
            off = info.header_offset + 30 + fl + el
        assert info.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'Bad resources.arsc align ct={info.compress_type} off={off}'
        if verify_raw:
            for rname, h0 in raw_hashes_before.items():
                assert rname in zchk.namelist(), f'Raw entry missing: {rname}'
                h1 = hashlib.sha256(zchk.read(rname)).hexdigest()
                assert h0 == h1, f'Raw entry changed: {rname}'
        print(f'REPACK_OK entries={len(names)} assets={replaced_assets} xml={replaced_xml} kept_xml={kept_base_xml} added={added_count} raw_ok={len(raw_hashes_before)} size_b={os.path.getsize(out_apk)} arsc_mod4={off%4}')


if __name__ == '__main__':
    main()
