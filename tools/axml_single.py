"""Make a binary AndroidManifest.xml (AXML) one of an app that is a single APK: take the split
attributes off <manifest>, so Android asks for no other APK beside it.

usage: axml_single.py <in> <out>
Refuses if <manifest> does not ask for splits."""
import struct
import sys

sys.path.insert(0, __file__.rsplit("/", 1)[0])
from axml_rename import RES_STRING_POOL_TYPE, decode_pool  # noqa: E402

RES_XML_START_ELEMENT_TYPE = 0x0102
SPLIT = {"requiredSplitTypes", "splitTypes", "isSplitRequired"}


def main(src, dst):
    d = open(src, "rb").read()
    typ, hsize, total = struct.unpack_from("<HHI", d, 0)
    assert typ == 0x0003 and total == len(d), "not an AXML file"
    ctype, _, csize = struct.unpack_from("<HHI", d, hsize)
    assert ctype == RES_STRING_POOL_TYPE, "string pool is not the first chunk"
    strings, _, _ = decode_pool(d[hsize:hsize + csize])
    o = hsize + csize
    while struct.unpack_from("<H", d, o)[0] != RES_XML_START_ELEMENT_TYPE:
        o += struct.unpack_from("<I", d, o + 4)[0]
    _, h, size = struct.unpack_from("<HHI", d, o)
    _, name, start, asize, count = struct.unpack_from("<iiHHH", d, o + h)
    assert strings[name] == "manifest", "the first element is not <manifest>"
    first = o + h + start
    kept, gone = [], []
    for i in range(count):
        a = d[first + i * asize:first + (i + 1) * asize]
        attribute = strings[struct.unpack_from("<i", a, 4)[0]]
        if attribute in SPLIT:
            gone.append(attribute)
        else:
            kept.append(a)
    if "requiredSplitTypes" not in gone:
        sys.exit("refusing: <manifest> asks for no splits")
    element = bytearray(d[o:first] + b"".join(kept) + d[first + count * asize:o + size])
    struct.pack_into("<I", element, 4, len(element))
    struct.pack_into("<H", element, h + 12, len(kept))
    # idIndex, classIndex and styleIndex count attributes from 1; <manifest> has none of them.
    assert struct.unpack_from("<HHH", element, h + 14) == (0, 0, 0), "an id, class or style on <manifest>"
    out = bytearray(d[:o] + element + d[o + size:])
    struct.pack_into("<I", out, 4, len(out))
    open(dst, "wb").write(out)
    print("  - <manifest>", ", ".join(gone))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(*sys.argv[1:3])
