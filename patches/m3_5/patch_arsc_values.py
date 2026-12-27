#!/usr/bin/env python3
"""ID-indexed binary resources.arsc Res_value patcher for Android API 19 APKs.

Preserves original META-INF, AndroidManifest.xml, classes.dex, and 4-byte-aligned
ZIP_STORED resources.arsc. Fails loudly if any target (res_id, expected_type,
expected_old_data) does not match.

Usage:
  patch_arsc_values.py <base_apk> <out_apk> <spec> [<spec> ...]
Where <spec> is:
  <res_id_hex>:<data_type_hex>:<old_val_int>:<new_val_int>
Example:
  0x010e0028:0x10:1:0   # config_longPressOnHomeBehavior TYPE_INT_DEC 1 -> 0
  0x01110048:0x12:0xffffffff:0  # config_dreamsSupported TYPE_INT_BOOLEAN true -> false
"""
import sys
import struct
import zipfile

RES_STRING_POOL_TYPE = 0x0001
RES_TABLE_TYPE = 0x0002
RES_TABLE_PACKAGE_TYPE = 0x0200
RES_TABLE_TYPE_TYPE = 0x0201
RES_TABLE_TYPE_SPEC_TYPE = 0x0202
FLAG_COMPLEX = 0x0001
NO_ENTRY = 0xFFFFFFFF


def pad_extra_for_4byte_align(fp, filename_bytes, existing_extra=b''):
    cur = fp.tell()
    data_start = cur + 30 + len(filename_bytes) + len(existing_extra)
    rem = data_start % 4
    return existing_extra if rem == 0 else existing_extra + (b'\x00' * (4 - rem))


def parse_specs(spec_args):
    specs = {}
    for s in spec_args:
        parts = s.split(':')
        if len(parts) != 4:
            raise ValueError(f'Invalid spec (expected id:type:old:new): {s}')
        res_id = int(parts[0], 0)
        dtype = int(parts[1], 0)
        old_val = int(parts[2], 0) & 0xFFFFFFFF
        new_val = int(parts[3], 0) & 0xFFFFFFFF
        specs[res_id] = (dtype, old_val, new_val)
    return specs


def patch_arsc_bytes(arsc_bytes, specs):
    buf = bytearray(arsc_bytes)
    t_type, t_hsz, t_csz = struct.unpack_from('<HHI', buf, 0)
    if t_type != RES_TABLE_TYPE or t_csz != len(buf):
        raise RuntimeError(f'Invalid ResTable header: type=0x{t_type:x} size={t_csz} len={len(buf)}')

    matched = {k: 0 for k in specs}
    pos = t_hsz
    while pos + 8 <= len(buf):
        ctype, chsz, ccsz = struct.unpack_from('<HHI', buf, pos)
        if ctype == RES_TABLE_PACKAGE_TYPE:
            pkg_id = struct.unpack_from('<I', buf, pos + 8)[0]
            ppos = pos + chsz
            pend = pos + ccsz
            while ppos + 8 <= pend:
                st, sh, sc = struct.unpack_from('<HHI', buf, ppos)
                if st == RES_TABLE_TYPE_TYPE:
                    type_id = buf[ppos + 8]
                    entry_count = struct.unpack_from('<I', buf, ppos + 12)[0]
                    entries_start = struct.unpack_from('<I', buf, ppos + 16)[0]
                    offsets_base = ppos + sh
                    data_base = ppos + entries_start

                    # Config language (for logging)
                    lang = buf[ppos + 28:ppos + 30].decode('ascii', 'ignore').strip('\x00')
                    ctry = buf[ppos + 30:ppos + 32].decode('ascii', 'ignore').strip('\x00')
                    cfg_name = (lang + ('-' + ctry if ctry else '')) or 'default'

                    for entry_id in range(entry_count):
                        res_id = (pkg_id << 24) | (type_id << 16) | entry_id
                        if res_id not in specs:
                            continue
                        off = struct.unpack_from('<I', buf, offsets_base + entry_id * 4)[0]
                        if off == NO_ENTRY:
                            continue
                        epos = data_base + off
                        e_size, e_flags, e_key = struct.unpack_from('<HHI', buf, epos)
                        if e_flags & FLAG_COMPLEX:
                            raise RuntimeError(f'Resource 0x{res_id:08x} is complex (bag), not simple value')
                        vpos = epos + e_size
                        v_size, v_res0, v_dtype, v_data = struct.unpack_from('<HBBI', buf, vpos)
                        exp_dtype, exp_old, new_val = specs[res_id]
                        if v_dtype != exp_dtype:
                            raise RuntimeError(
                                f'Type mismatch on 0x{res_id:08x} ({cfg_name}): got 0x{v_dtype:02x}, expected 0x{exp_dtype:02x}'
                            )
                        if v_data == new_val:
                            matched[res_id] += 1
                            print(f'  ALREADY_SET 0x{res_id:08x} ({cfg_name}) off=0x{vpos+4:x} type=0x{v_dtype:02x} val=0x{new_val:08x}')
                            continue
                        if v_data != exp_old:
                            raise RuntimeError(
                                f'Old value mismatch on 0x{res_id:08x} ({cfg_name}): got 0x{v_data:08x}, expected 0x{exp_old:08x}'
                            )
                        struct.pack_into('<I', buf, vpos + 4, new_val)
                        matched[res_id] += 1
                        print(f'  PATCHED 0x{res_id:08x} ({cfg_name}) off=0x{vpos+4:x} type=0x{v_dtype:02x} 0x{exp_old:08x}->0x{new_val:08x}')
                ppos += sc
        pos += ccsz

    for res_id, cnt in matched.items():
        if cnt == 0:
            raise RuntimeError(f'Resource 0x{res_id:08x} was not matched in resources.arsc')
    return bytes(buf)


def main():
    if len(sys.argv) < 4:
        print(__doc__, file=sys.stderr)
        sys.exit(2)
    base_apk, out_apk = sys.argv[1], sys.argv[2]
    specs = parse_specs(sys.argv[3:])

    with zipfile.ZipFile(base_apk, 'r') as zin:
        orig_arsc = zin.read('resources.arsc')
        new_arsc = patch_arsc_bytes(orig_arsc, specs)
        with zipfile.ZipFile(out_apk, 'w') as zout:
            for item in zin.infolist():
                data = new_arsc if item.filename == 'resources.arsc' else zin.read(item.filename)
                zi = zipfile.ZipInfo(filename=item.filename, date_time=item.date_time)
                zi.compress_type = zipfile.ZIP_STORED if item.filename == 'resources.arsc' else item.compress_type
                zi.external_attr = item.external_attr
                zi.create_system = item.create_system
                zi.flag_bits = item.flag_bits & ~0x8
                zi.extra = b''
                if zi.compress_type == zipfile.ZIP_STORED and (
                    item.filename == 'resources.arsc' or item.filename.endswith('.so') or item.filename.endswith('.png')
                ):
                    zi.extra = pad_extra_for_4byte_align(zout.fp, item.filename.encode('utf-8'), b'')
                zout.writestr(zi, data)

    with zipfile.ZipFile(out_apk, 'r') as zchk:
        info = zchk.getinfo('resources.arsc')
        with open(out_apk, 'rb') as fp:
            fp.seek(info.header_offset + 26)
            fn_len, ex_len = struct.unpack('<HH', fp.read(4))
            off = info.header_offset + 30 + fn_len + ex_len
        print(f'ARSC_PATCH_OK entries={len(zchk.namelist())} arsc_compress={info.compress_type} arsc_mod4={off % 4}')


if __name__ == '__main__':
    main()
