"""Rewrite strings in a binary AndroidManifest.xml (AXML) string pool, and the package name in
resources.arsc. Indexes stay the same, so only the pool chunk and the file size change.

usage:
  axml_rename.py manifest <in> <out> <old=new>...   exact or prefix rules: "a=b" exact,
                                                     "a.*=b.*" prefix (a + rest -> b + rest)
  axml_rename.py arsc <in> <out> <old> <new>        package name field (128 UTF-16 units)
  axml_rename.py arsc-strings <in> <out> <old=new>... exact string values in the global pool
Prints every string it changed; refuses if an exact rule matched nothing."""
import struct
import sys

RES_STRING_POOL_TYPE = 0x0001
UTF8_FLAG = 0x100


def decode_pool(chunk):
    typ, hsize, size, count, styles, flags, s_start, st_start = struct.unpack_from("<HHIIIIII", chunk, 0)
    assert typ == RES_STRING_POOL_TYPE and styles == 0, "string pool with styles not handled"
    offs = struct.unpack_from(f"<{count}I", chunk, hsize)
    utf8 = bool(flags & UTF8_FLAG)
    out = []
    for o in offs:
        p = s_start + o
        if utf8:
            n = chunk[p]; p += 1
            if n & 0x80: p += 1                      # utf-16 length, 2 bytes
            n = chunk[p]; p += 1
            if n & 0x80: n = ((n & 0x7F) << 8) | chunk[p]; p += 1
            out.append(chunk[p:p + n].decode("utf-8"))
        else:
            n, = struct.unpack_from("<H", chunk, p); p += 2
            if n & 0x8000:
                n2, = struct.unpack_from("<H", chunk, p); p += 2
                n = ((n & 0x7FFF) << 16) | n2
            out.append(chunk[p:p + 2 * n].decode("utf-16-le"))
    return out, utf8, flags


def encode_pool(strings, utf8, flags):
    data, offs = bytearray(), []
    for s in strings:
        offs.append(len(data))
        if utf8:
            b = s.encode("utf-8")
            for n in (len(s), len(b)):
                data += bytes([n]) if n < 0x80 else bytes([0x80 | (n >> 8), n & 0xFF])
            data += b + b"\0"
        else:
            n = len(s.encode("utf-16-le")) // 2
            data += struct.pack("<H", n) if n < 0x8000 else struct.pack("<HH", 0x8000 | (n >> 16), n & 0xFFFF)
            data += s.encode("utf-16-le") + b"\0\0"
    while len(data) % 4:
        data += b"\0"
    hsize = 28
    s_start = hsize + 4 * len(strings)
    size = s_start + len(data)
    return struct.pack("<HHIIIIII", RES_STRING_POOL_TYPE, hsize, size, len(strings), 0, flags, s_start, 0) \
        + struct.pack(f"<{len(strings)}I", *offs) + bytes(data)


def manifest(src, dst, rules):
    d = open(src, "rb").read()
    typ, hsize, total = struct.unpack_from("<HHI", d, 0)
    assert typ == 0x0003 and total == len(d), "not an AXML file"
    p = hsize
    ctype, chsize, csize = struct.unpack_from("<HHI", d, p)
    assert ctype == RES_STRING_POOL_TYPE, "string pool is not the first chunk"
    strings, utf8, flags = decode_pool(d[p:p + csize])
    exact = {a: b for a, b in rules if not a.endswith(".*")}
    prefix = [(a[:-1], b[:-1]) for a, b in rules if a.endswith(".*")]
    used = set()
    new = []
    for s in strings:
        t = s
        if s in exact:
            t = exact[s]; used.add(s)
        else:
            for a, b in prefix:
                if s.startswith(a):
                    t = b + s[len(a):]; break
        if t != s:
            print(f"  {s!r} -> {t!r}")
        new.append(t)
    missing = set(exact) - used
    if missing:
        sys.exit(f"refusing: no string matched {sorted(missing)}")
    pool = encode_pool(new, utf8, flags)
    rest = d[p + csize:]
    out = struct.pack("<HHI", typ, hsize, hsize + len(pool) + len(rest)) + pool + rest
    open(dst, "wb").write(out)


def arsc_strings(src, dst, rules):
    """Rename exact string values in resources.arsc's global string pool (e.g. the app's
    label). Styled strings keep their spans: style records name strings by index, so the
    style section is carried over as is after the new string data."""
    d = open(src, "rb").read()
    ttype, thsize, tsize, packages = struct.unpack_from("<HHII", d, 0)
    assert ttype == 0x0002 and tsize == len(d), "not a resource table"
    p = thsize
    typ, hsize, csize, count, styles, flags, s_start, st_start = struct.unpack_from("<HHIIIIII", d, p)
    assert typ == RES_STRING_POOL_TYPE and hsize == 28, "no global string pool"
    chunk = d[p:p + csize]
    style_offs = chunk[hsize + 4 * count:hsize + 4 * (count + styles)]
    style_data = chunk[st_start:] if styles else b""
    # The same pool without its styles, for decode_pool: string offsets, then the string data.
    sdata_old = chunk[s_start:st_start if styles else len(chunk)]
    plain_start = hsize + 4 * count
    plain = struct.pack("<HHIIIIII", typ, hsize, plain_start + len(sdata_old), count, 0, flags, plain_start, 0) \
        + chunk[hsize:hsize + 4 * count] + sdata_old
    strings, utf8, _ = decode_pool(plain)
    exact = dict(rules)
    used = set()
    new = []
    for s in strings:
        t = exact.get(s, s)
        if t != s:
            used.add(s)
            print(f"  {s!r} -> {t!r}")
        new.append(t)
    missing = set(exact) - used
    if missing:
        sys.exit(f"refusing: no string matched {sorted(missing)}")
    pool = encode_pool(new, utf8, flags)          # Header + string offsets + string data
    offs = pool[28:28 + 4 * count]
    sdata = pool[28 + 4 * count:]
    new_s_start = 28 + 4 * (count + styles)
    new_st_start = new_s_start + len(sdata) if styles else 0
    body = offs + style_offs + sdata + style_data
    head = struct.pack("<HHIIIIII", typ, hsize, 28 + len(body), count, styles, flags, new_s_start, new_st_start)
    rest = d[p + csize:]
    out = struct.pack("<HHII", ttype, thsize, thsize + 28 + len(body) + len(rest), packages) + head + body + rest
    open(dst, "wb").write(out)


def arsc(src, dst, old, new):
    d = bytearray(open(src, "rb").read())
    want = old.encode("utf-16-le")
    field = want + b"\0" * (256 - len(want))
    at = d.find(field)
    if at < 0 or d.find(field, at + 1) >= 0:
        sys.exit("refusing: package name field not found exactly once")
    nb = new.encode("utf-16-le")
    assert len(nb) < 256
    d[at:at + 256] = nb + b"\0" * (256 - len(nb))
    open(dst, "wb").write(d)
    print(f"  arsc package {old!r} -> {new!r} at {at:#x}")


if __name__ == "__main__":
    if sys.argv[1] == "manifest":
        manifest(sys.argv[2], sys.argv[3], [r.split("=", 1) for r in sys.argv[4:]])
    elif sys.argv[1] == "arsc-strings":
        arsc_strings(sys.argv[2], sys.argv[3], [r.split("=", 1) for r in sys.argv[4:]])
    elif sys.argv[1] == "arsc":
        arsc(*sys.argv[2:6])
    else:
        sys.exit(__doc__)
