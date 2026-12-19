"""Add <uses-permission android:name="<permission>"/> to a binary AndroidManifest.xml (AXML).

The new element is a copy of the manifest's first <uses-permission>, its name pointed at the
permission, put right after that one. The permission's name goes at the end of the string pool,
so no existing index moves; it is a value, not an attribute name, so the resource map stays.

usage: axml_permission.py <in> <out> <permission>
Refuses if the manifest already asks for the permission or has no <uses-permission>."""
import struct
import sys

sys.path.insert(0, __file__.rsplit("/", 1)[0])
from axml_rename import RES_STRING_POOL_TYPE, decode_pool, encode_pool  # noqa: E402

RES_XML_START_ELEMENT_TYPE = 0x0102
RES_XML_END_ELEMENT_TYPE = 0x0103
TYPE_STRING = 0x03


def main(src, dst, permission):
    d = open(src, "rb").read()
    typ, hsize, total = struct.unpack_from("<HHI", d, 0)
    assert typ == 0x0003 and total == len(d), "not an AXML file"
    p = hsize
    ctype, _, csize = struct.unpack_from("<HHI", d, p)
    assert ctype == RES_STRING_POOL_TYPE, "string pool is not the first chunk"
    strings, utf8, flags = decode_pool(d[p:p + csize])
    uses = strings.index("uses-permission") if "uses-permission" in strings else None
    if uses is None:
        sys.exit("refusing: the manifest has no <uses-permission>")
    rest = d[p + csize:]
    # Find the first <uses-permission> element and every permission already asked for.
    o, first, asked = 0, None, set()
    while o < len(rest):
        t, h, s = struct.unpack_from("<HHI", rest, o)
        if t == RES_XML_START_ELEMENT_TYPE and struct.unpack_from("<I", rest, o + 20)[0] == uses:
            _, _, aoff, asize, acount = struct.unpack_from("<iiHHH", rest, o + h)
            for i in range(acount):
                a = o + h + aoff + i * asize
                _, aname, raw, _, _, vtype, vdata = struct.unpack_from("<iiiHBBI", rest, a)
                if strings[aname] == "name" and vtype == TYPE_STRING:
                    asked.add(strings[vdata])
            if first is None:
                first = o
        if t == RES_XML_END_ELEMENT_TYPE and first is not None and struct.unpack_from("<I", rest, o + 20)[0] == uses \
                and not isinstance(first, tuple):
            first = (first, o + s)
        o += s
    if permission in asked:
        sys.exit(f"refusing: the manifest already asks for {permission}")
    start, end = first
    element = bytearray(rest[start:end])
    strings = strings + [permission]
    new = len(strings) - 1
    # Point the copy's android:name at the new string, in its raw and its typed value.
    h = struct.unpack_from("<H", element, 2)[0]
    _, _, aoff, asize, acount = struct.unpack_from("<iiHHH", element, h)
    pointed = False
    for i in range(acount):
        a = h + aoff + i * asize
        _, aname, _, _, _, vtype, _ = struct.unpack_from("<iiiHBBI", element, a)
        if strings[aname] == "name" and vtype == TYPE_STRING:
            struct.pack_into("<i", element, a + 8, new)
            struct.pack_into("<I", element, a + 16, new)
            pointed = True
    assert pointed, "the first <uses-permission> has no android:name string"
    pool = encode_pool(strings, utf8, flags)
    body = pool + rest[:end] + bytes(element) + rest[end:]
    open(dst, "wb").write(struct.pack("<HHI", typ, hsize, hsize + len(body)) + body)
    print(f"  + <uses-permission android:name={permission!r}/>")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:4])
