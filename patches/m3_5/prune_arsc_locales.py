#!/usr/bin/env python3
"""Safe binary resources.arsc locale pruner & global string pool compactor for API 19 APKs.

Keeps default ("") and en* (b'en') RES_TABLE_TYPE_TYPE chunks, drops all other
language chunks, compacts the global string pool (properly preserving styled
strings and remapping span.name indices), remaps all TYPE_STRING references in
kept chunks, and runs a full round-trip self-verification before writing output.

Usage:
  prune_arsc_locales.py --dry-run <apk> [<apk> ...]
  prune_arsc_locales.py <base_apk> <out_apk>
"""
import sys
import os
import struct
import zipfile

RES_STRING_POOL_TYPE = 0x0001
RES_TABLE_TYPE = 0x0002
RES_TABLE_PACKAGE_TYPE = 0x0200
RES_TABLE_TYPE_TYPE = 0x0201
RES_TABLE_TYPE_SPEC_TYPE = 0x0202

SORTED_FLAG = 1 << 0
UTF8_FLAG = 1 << 8
FLAG_COMPLEX = 0x0001
TYPE_STRING = 0x03
NO_ENTRY = 0xFFFFFFFF


def pad_extra_for_4byte_align(fp, filename_bytes, existing_extra=b''):
    cur = fp.tell()
    data_start = cur + 30 + len(filename_bytes) + len(existing_extra)
    rem = data_start % 4
    return existing_extra if rem == 0 else existing_extra + (b'\x00' * (4 - rem))


def decode_utf8_len(buf, pos):
    b = buf[pos]
    if b & 0x80:
        return ((b & 0x7F) << 8) | buf[pos + 1], pos + 2
    return b, pos + 1


def encode_utf8_len(val):
    if val >= 0x80:
        return bytes([((val >> 8) & 0x7F) | 0x80, val & 0xFF])
    return bytes([val])


def decode_utf16_len(buf, pos):
    w = struct.unpack_from('<H', buf, pos)[0]
    if w & 0x8000:
        w2 = struct.unpack_from('<H', buf, pos + 2)[0]
        return ((w & 0x7FFF) << 16) | w2, pos + 4
    return w, pos + 2


def encode_utf16_len(val):
    if val >= 0x8000:
        return struct.pack('<HH', ((val >> 16) & 0x7FFF) | 0x8000, val & 0xFFFF)
    return struct.pack('<H', val)


def parse_string_pool(data, base=0):
    ctype, hsz, csz = struct.unpack_from('<HHI', data, base)
    if ctype != RES_STRING_POOL_TYPE:
        raise RuntimeError(f'Expected RES_STRING_POOL_TYPE at {base}, got 0x{ctype:x}')
    string_count, style_count, flags, strings_start, styles_start = struct.unpack_from('<IIIII', data, base + 8)
    is_utf8 = bool(flags & UTF8_FLAG)

    str_offsets = struct.unpack_from(f'<{string_count}I', data, base + hsz) if string_count else ()
    raw_strings = []
    str_base = base + strings_start
    for i in range(string_count):
        p = str_base + str_offsets[i]
        if is_utf8:
            _u16len, p = decode_utf8_len(data, p)
            blen, p = decode_utf8_len(data, p)
            raw_bytes = bytes(data[p:p + blen])
            # Store original encoded slice for lossless round-trip
            raw_strings.append((raw_bytes, data[str_base + str_offsets[i]:p + blen + 1]))
        else:
            u16len, p = decode_utf16_len(data, p)
            blen = u16len * 2
            raw_bytes = bytes(data[p:p + blen])
            raw_strings.append((raw_bytes, data[str_base + str_offsets[i]:p + blen + 2]))

    style_offsets = struct.unpack_from(f'<{style_count}I', data, base + hsz + string_count * 4) if style_count else ()
    styles = []
    if style_count and styles_start:
        sty_base = base + styles_start
        for i in range(style_count):
            p = sty_base + style_offsets[i]
            spans = []
            while True:
                name_idx = struct.unpack_from('<I', data, p)[0]
                if name_idx == NO_ENTRY:
                    break
                first_char, last_char = struct.unpack_from('<II', data, p + 4)
                spans.append((name_idx, first_char, last_char))
                p += 12
            styles.append(spans)

    return {
        'flags': flags & ~SORTED_FLAG,  # compacted order may not preserve sorted order
        'is_utf8': is_utf8,
        'strings': raw_strings,  # list of (decoded_payload_bytes, full_encoded_bytes_with_nul)
        'styles': styles,        # list of [(name_idx, first_char, last_char), ...]
        'size': csz,
    }


def build_string_pool(pool_flags, strings_encoded, styles_remapped):
    string_count = len(strings_encoded)
    style_count = len(styles_remapped)
    hsz = 28

    str_data = bytearray()
    str_offsets = []
    for enc in strings_encoded:
        str_offsets.append(len(str_data))
        str_data.extend(enc)
    while len(str_data) % 4 != 0:
        str_data.append(0)

    sty_data = bytearray()
    sty_offsets = []
    if style_count > 0:
        for spans in styles_remapped:
            sty_offsets.append(len(sty_data))
            for name_idx, fc, lc in spans:
                sty_data.extend(struct.pack('<III', name_idx, fc, lc))
            sty_data.extend(struct.pack('<I', NO_ENTRY))
        sty_data.extend(struct.pack('<II', NO_ENTRY, NO_ENTRY))
        while len(sty_data) % 4 != 0:
            sty_data.append(0)

    strings_start = hsz + string_count * 4 + style_count * 4
    styles_start = (strings_start + len(str_data)) if style_count > 0 else 0
    total_size = strings_start + len(str_data) + len(sty_data)

    out = bytearray()
    out.extend(struct.pack('<HHI', RES_STRING_POOL_TYPE, hsz, total_size))
    out.extend(struct.pack('<IIIII', string_count, style_count, pool_flags, strings_start, styles_start))
    if string_count:
        out.extend(struct.pack(f'<{string_count}I', *str_offsets))
    if style_count:
        out.extend(struct.pack(f'<{style_count}I', *sty_offsets))
    out.extend(str_data)
    out.extend(sty_data)
    return bytes(out)


def is_kept_type_chunk(data, pos):
    lang = data[pos + 28:pos + 30]
    if lang == b'\x00\x00' or lang == b'en':
        return True
    return False


def collect_refs_in_type_chunk(buf, ppos, sh, refs):
    entry_count = struct.unpack_from('<I', buf, ppos + 12)[0]
    entries_start = struct.unpack_from('<I', buf, ppos + 16)[0]
    offsets_base = ppos + sh
    data_base = ppos + entries_start
    for i in range(entry_count):
        off = struct.unpack_from('<I', buf, offsets_base + i * 4)[0]
        if off == NO_ENTRY:
            continue
        epos = data_base + off
        e_size, e_flags, _e_key = struct.unpack_from('<HHI', buf, epos)
        if e_flags & FLAG_COMPLEX:
            map_count = struct.unpack_from('<I', buf, epos + 12)[0]
            mpos = epos + e_size
            for _ in range(map_count):
                _m_name, _v_sz, _v_r0, v_type, v_data = struct.unpack_from('<IHBBI', buf, mpos)
                if v_type == TYPE_STRING and v_data != NO_ENTRY:
                    refs.add(v_data)
                mpos += 12
        else:
            _v_sz, _v_r0, v_type, v_data = struct.unpack_from('<HBBI', buf, epos + e_size)
            if v_type == TYPE_STRING and v_data != NO_ENTRY:
                refs.add(v_data)


def remap_refs_in_type_chunk(buf, sh, remap):
    entry_count = struct.unpack_from('<I', buf, 12)[0]
    entries_start = struct.unpack_from('<I', buf, 16)[0]
    offsets_base = sh
    data_base = entries_start
    for i in range(entry_count):
        off = struct.unpack_from('<I', buf, offsets_base + i * 4)[0]
        if off == NO_ENTRY:
            continue
        epos = data_base + off
        e_size, e_flags, _e_key = struct.unpack_from('<HHI', buf, epos)
        if e_flags & FLAG_COMPLEX:
            map_count = struct.unpack_from('<I', buf, epos + 12)[0]
            mpos = epos + e_size
            for _ in range(map_count):
                v_type = buf[mpos + 7]
                v_data = struct.unpack_from('<I', buf, mpos + 8)[0]
                if v_type == TYPE_STRING and v_data != NO_ENTRY:
                    struct.pack_into('<I', buf, mpos + 8, remap[v_data])
                mpos += 12
        else:
            v_type = buf[epos + e_size + 3]
            v_data = struct.unpack_from('<I', buf, epos + e_size + 4)[0]
            if v_type == TYPE_STRING and v_data != NO_ENTRY:
                struct.pack_into('<I', buf, epos + e_size + 4, remap[v_data])


def extract_kept_signature(arsc_bytes):
    """Build deterministic map of (pkg_id, type_id, config_bytes, entry_id) -> resolved value(s)."""
    t_type, t_hsz, t_csz = struct.unpack_from('<HHI', arsc_bytes, 0)
    if t_type != RES_TABLE_TYPE or t_csz != len(arsc_bytes):
        raise RuntimeError('Bad ResTable header')
    pool = parse_string_pool(arsc_bytes, t_hsz)
    sig = {}
    pos = t_hsz + pool['size']
    while pos + 8 <= len(arsc_bytes):
        ctype, chsz, ccsz = struct.unpack_from('<HHI', arsc_bytes, pos)
        if ctype == RES_TABLE_PACKAGE_TYPE:
            pkg_id = struct.unpack_from('<I', arsc_bytes, pos + 8)[0]
            ppos = pos + chsz
            pend = pos + ccsz
            while ppos + 8 <= pend:
                st, sh, sc = struct.unpack_from('<HHI', arsc_bytes, ppos)
                if st == RES_TABLE_TYPE_TYPE and is_kept_type_chunk(arsc_bytes, ppos):
                    type_id = arsc_bytes[ppos + 8]
                    entry_count = struct.unpack_from('<I', arsc_bytes, ppos + 12)[0]
                    entries_start = struct.unpack_from('<I', arsc_bytes, ppos + 16)[0]
                    cfg_bytes = arsc_bytes[ppos + 20:ppos + sh]
                    offsets_base = ppos + sh
                    data_base = ppos + entries_start
                    for i in range(entry_count):
                        off = struct.unpack_from('<I', arsc_bytes, offsets_base + i * 4)[0]
                        if off == NO_ENTRY:
                            continue
                        epos = data_base + off
                        e_size, e_flags, e_key = struct.unpack_from('<HHI', arsc_bytes, epos)
                        if e_flags & FLAG_COMPLEX:
                            parent = struct.unpack_from('<I', arsc_bytes, epos + 8)[0]
                            map_count = struct.unpack_from('<I', arsc_bytes, epos + 12)[0]
                            mpos = epos + e_size
                            items = []
                            for _ in range(map_count):
                                m_name, _v_sz, _v_r0, v_type, v_data = struct.unpack_from('<IHBBI', arsc_bytes, mpos)
                                if v_type == TYPE_STRING and v_data != NO_ENTRY:
                                    assert v_data < len(pool['strings']), f'OOB string {v_data}'
                                    st_spans = tuple(
                                        (pool['strings'][sn][0], fc, lc)
                                        for (sn, fc, lc) in (pool['styles'][v_data] if v_data < len(pool['styles']) else [])
                                    )
                                    val = (v_type, pool['strings'][v_data][0], st_spans)
                                else:
                                    val = (v_type, v_data)
                                items.append((m_name, val))
                                mpos += 12
                            sig[(pkg_id, type_id, cfg_bytes, i)] = ('complex', e_key, parent, tuple(items))
                        else:
                            _v_sz, _v_r0, v_type, v_data = struct.unpack_from('<HBBI', arsc_bytes, epos + e_size)
                            if v_type == TYPE_STRING and v_data != NO_ENTRY:
                                assert v_data < len(pool['strings']), f'OOB string {v_data}'
                                st_spans = tuple(
                                    (pool['strings'][sn][0], fc, lc)
                                    for (sn, fc, lc) in (pool['styles'][v_data] if v_data < len(pool['styles']) else [])
                                )
                                val = (v_type, pool['strings'][v_data][0], st_spans)
                            else:
                                val = (v_type, v_data)
                            sig[(pkg_id, type_id, cfg_bytes, i)] = ('simple', e_key, val)
                ppos += sc
        pos += ccsz
    return sig


def prune_arsc(arsc_bytes, verify=True):
    t_type, t_hsz, t_csz = struct.unpack_from('<HHI', arsc_bytes, 0)
    if t_type != RES_TABLE_TYPE or t_csz != len(arsc_bytes):
        raise RuntimeError(f'Invalid ResTable header: type=0x{t_type:x} size={t_csz} len={len(arsc_bytes)}')
    pkg_count = struct.unpack_from('<I', arsc_bytes, 8)[0]

    pool = parse_string_pool(arsc_bytes, t_hsz)
    orig_n_str = len(pool['strings'])
    orig_n_sty = len(pool['styles'])

    # Walk packages, keep non-excluded chunks, collect referenced string indices
    refs = set()
    kept_chunks_total = 0
    dropped_chunks_total = 0
    packages_parsed = []

    pos = t_hsz + pool['size']
    while pos + 8 <= len(arsc_bytes):
        ctype, chsz, ccsz = struct.unpack_from('<HHI', arsc_bytes, pos)
        if ctype != RES_TABLE_PACKAGE_TYPE:
            # Preserve any unknown top-level chunk verbatim
            packages_parsed.append(('raw', arsc_bytes[pos:pos + ccsz]))
            pos += ccsz
            continue
        pkg_header = arsc_bytes[pos:pos + chsz]
        children = []
        ppos = pos + chsz
        pend = pos + ccsz
        while ppos + 8 <= pend:
            st, sh, sc = struct.unpack_from('<HHI', arsc_bytes, ppos)
            if st == RES_TABLE_TYPE_TYPE:
                if is_kept_type_chunk(arsc_bytes, ppos):
                    kept_chunks_total += 1
                    collect_refs_in_type_chunk(arsc_bytes, ppos, sh, refs)
                    children.append(('type', sh, bytearray(arsc_bytes[ppos:ppos + sc])))
                else:
                    dropped_chunks_total += 1
            else:
                children.append(('raw', sh, arsc_bytes[ppos:ppos + sc]))
            ppos += sc
        packages_parsed.append(('pkg', pkg_header, children))
        pos += ccsz

    # Transitively include string indices referenced by styles of kept styled strings
    if orig_n_sty > 0:
        queue = [idx for idx in refs if idx < orig_n_sty]
        seen_sty = set(queue)
        while queue:
            idx = queue.pop()
            for name_idx, _fc, _lc in pool['styles'][idx]:
                if name_idx not in refs:
                    refs.add(name_idx)
                    if name_idx < orig_n_sty and name_idx not in seen_sty:
                        seen_sty.add(name_idx)
                        queue.append(name_idx)

    # Order: styled referenced indices FIRST (must be 0 .. new_style_count - 1),
    # then unstyled referenced indices.
    styled_refs = sorted(idx for idx in refs if idx < orig_n_sty)
    unstyled_refs = sorted(idx for idx in refs if idx >= orig_n_sty)
    ordered_old = styled_refs + unstyled_refs
    remap = {old_i: new_i for new_i, old_i in enumerate(ordered_old)}

    new_strings_enc = [pool['strings'][old_i][1] for old_i in ordered_old]
    new_styles = []
    for old_i in styled_refs:
        new_spans = [(remap[sn], fc, lc) for (sn, fc, lc) in pool['styles'][old_i]]
        new_styles.append(new_spans)

    new_pool_bytes = build_string_pool(pool['flags'], new_strings_enc, new_styles)

    # Rebuild packages with remapped string references
    out_body = bytearray()
    out_body.extend(new_pool_bytes)
    for item in packages_parsed:
        if item[0] == 'raw':
            out_body.extend(item[1])
            continue
        _, pkg_header, children = item
        pkg_body = bytearray()
        for ckind, sh, cbuf in children:
            if ckind == 'type':
                remap_refs_in_type_chunk(cbuf, sh, remap)
                pkg_body.extend(cbuf)
            else:
                pkg_body.extend(cbuf)
        new_pkg_hdr = bytearray(pkg_header)
        struct.pack_into('<I', new_pkg_hdr, 4, len(new_pkg_hdr) + len(pkg_body))
        out_body.extend(new_pkg_hdr)
        out_body.extend(pkg_body)

    out_hdr = struct.pack('<HHII', RES_TABLE_TYPE, 12, 12 + len(out_body), pkg_count)
    out_bytes = out_hdr + bytes(out_body)

    if verify:
        sig_orig = extract_kept_signature(arsc_bytes)
        sig_new = extract_kept_signature(out_bytes)
        if sig_orig != sig_new:
            raise RuntimeError(
                f'Verification mismatch: orig_entries={len(sig_orig)} new_entries={len(sig_new)}'
            )

    stats = {
        'orig_bytes': len(arsc_bytes),
        'new_bytes': len(out_bytes),
        'saved_bytes': len(arsc_bytes) - len(out_bytes),
        'orig_strings': orig_n_str,
        'new_strings': len(new_strings_enc),
        'orig_styles': orig_n_sty,
        'new_styles': len(new_styles),
        'kept_types': kept_chunks_total,
        'dropped_types': dropped_chunks_total,
    }
    return out_bytes, stats


def repack_apk_with_arsc(base_apk, out_apk, new_arsc):
    with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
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
        assert off % 4 == 0, f'resources.arsc not 4-byte aligned: off={off}'
        assert info.compress_type == zipfile.ZIP_STORED, 'resources.arsc must be ZIP_STORED'
        return off


def main():
    args = sys.argv[1:]
    if not args:
        print(__doc__, file=sys.stderr)
        sys.exit(2)
    if args[0] == '--dry-run':
        total_orig = 0
        total_saved = 0
        for apk in args[1:]:
            name = os.path.basename(apk)
            try:
                with zipfile.ZipFile(apk, 'r') as z:
                    if 'resources.arsc' not in z.namelist():
                        continue
                    arsc = z.read('resources.arsc')
                _new_arsc, st = prune_arsc(arsc, verify=True)
                total_orig += st['orig_bytes']
                total_saved += st['saved_bytes']
                print(
                    f"DRYRUN {name:28s} orig={st['orig_bytes']/1024:7.1f}KB "
                    f"new={st['new_bytes']/1024:7.1f}KB saved={st['saved_bytes']/1024:7.1f}KB "
                    f"str={st['orig_strings']}->{st['new_strings']} sty={st['orig_styles']}->{st['new_styles']} "
                    f"types={st['kept_types']}/{st['kept_types']+st['dropped_types']} VERIFY=OK"
                )
            except Exception as e:
                print(f"DRYRUN {name:28s} ERROR: {e}")
        print(f"TOTAL orig={total_orig/1024:.1f}KB saved={total_saved/1024:.1f}KB ({total_saved/1024/1024:.2f}MB)")
        return

    if len(args) != 2:
        print(__doc__, file=sys.stderr)
        sys.exit(2)
    base_apk, out_apk = args[0], args[1]
    with zipfile.ZipFile(base_apk, 'r') as z:
        arsc = z.read('resources.arsc')
    new_arsc, st = prune_arsc(arsc, verify=True)
    off = repack_apk_with_arsc(base_apk, out_apk, new_arsc)
    print(
        f"PRUNE_OK {os.path.basename(base_apk)} orig={st['orig_bytes']} new={st['new_bytes']} "
        f"saved={st['saved_bytes']} str={st['orig_strings']}->{st['new_strings']} "
        f"sty={st['orig_styles']}->{st['new_styles']} dropped={st['dropped_types']} "
        f"arsc_mod4={off % 4} VERIFY=OK"
    )


if __name__ == '__main__':
    main()
