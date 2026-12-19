"""Test builds only: add <profileable android:shell="true"/> under <application> in a binary
AndroidManifest.xml, so simpleperf can profile the app on a normal phone.

The two new strings go at the end of the string pool (no existing index moves); the resource
map is extended with zeros up to the new "shell" string, which maps to android:shell.

usage: axml_profileable.py <in> <out>"""
import struct
import sys

sys.path.insert(0, __file__.rsplit("/", 1)[0])
from axml_rename import RES_STRING_POOL_TYPE, decode_pool, encode_pool  # noqa: E402

RES_XML_RESOURCE_MAP_TYPE = 0x0180
RES_XML_START_ELEMENT_TYPE = 0x0102
RES_XML_END_ELEMENT_TYPE = 0x0103
ANDROID_NS = "http://schemas.android.com/apk/res/android"
ATTR_SHELL = 16844180  # android.R.attr.shell (android.jar)
TYPE_INT_BOOLEAN = 0x12
NONE = 0xFFFFFFFF


def main(src, dst):
    d = open(src, "rb").read()
    typ, hsize, total = struct.unpack_from("<HHI", d, 0)
    assert typ == 0x0003 and total == len(d), "not an AXML file"
    p = hsize
    ctype, _, csize = struct.unpack_from("<HHI", d, p)
    assert ctype == RES_STRING_POOL_TYPE, "string pool is not the first chunk"
    strings, utf8, flags = decode_pool(d[p:p + csize])
    if "profileable" in strings:
        sys.exit("refusing: the manifest already names profileable")
    ns = strings.index(ANDROID_NS)
    app = strings.index("application")
    strings = strings + ["profileable", "shell"]
    i_prof, i_shell = len(strings) - 2, len(strings) - 1
    q = p + csize
    rtype, rhsize, rsize = struct.unpack_from("<HHI", d, q)
    assert rtype == RES_XML_RESOURCE_MAP_TYPE, "no resource map after the string pool"
    ids = list(struct.unpack_from(f"<{(rsize - rhsize) // 4}I", d, q + rhsize))
    assert len(ids) <= i_shell, "resource map longer than the old string pool"
    ids += [0] * (i_shell - len(ids)) + [ATTR_SHELL]
    resmap = struct.pack("<HHI", RES_XML_RESOURCE_MAP_TYPE, 8, 8 + 4 * len(ids)) + struct.pack(f"<{len(ids)}I", *ids)
    rest = d[q + rsize:]
    # Find <application>'s start tag in the rest and put the new element right after it.
    o = 0
    insert_at = None
    while o < len(rest):
        t, h, s = struct.unpack_from("<HHI", rest, o)
        if t == RES_XML_START_ELEMENT_TYPE and struct.unpack_from("<I", rest, o + 20)[0] == app:
            line = struct.unpack_from("<I", rest, o + 8)[0]
            insert_at = o + s
            break
        o += s
    assert insert_at is not None, "no <application> element"
    attr = struct.pack("<IIIHBBI", ns, i_shell, NONE, 8, 0, TYPE_INT_BOOLEAN, 0xFFFFFFFF)
    start = struct.pack("<HHIII", RES_XML_START_ELEMENT_TYPE, 16, 16 + 20 + len(attr), line, NONE) \
        + struct.pack("<IIHHHHHH", NONE, i_prof, 20, 20, 1, 0, 0, 0) + attr
    end = struct.pack("<HHIII", RES_XML_END_ELEMENT_TYPE, 16, 24, line, NONE) + struct.pack("<II", NONE, i_prof)
    rest = rest[:insert_at] + start + end + rest[insert_at:]
    pool = encode_pool(strings, utf8, flags)
    body = pool + resmap + rest
    open(dst, "wb").write(struct.pack("<HHI", typ, hsize, hsize + len(body)) + body)
    print(f"added <profileable android:shell=\"true\"/> under <application> (strings {i_prof}, {i_shell})")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
