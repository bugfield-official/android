"""Name the game "Bugfield" in a plain globalgamemanagers (PlayerSettings, no type tree), as the
PC launcher does inside data.unity3d: the company name followed by the product name, both Unity
strings, is found once in the PlayerSettings object; the new name takes 4 bytes less (8 letters,
no padding), so the object keeps its place, its size in the object table shrinks by 4 and the
4 bytes it gives up become zeros. The file keeps its length.
usage: product_name.py <in> <out>"""
import struct, sys
import UnityPy

OLD = b"\x06\x00\x00\x00Inutan\x00\x00\x09\x00\x00\x00OverField\x00\x00\x00"
NEW = b"\x06\x00\x00\x00Inutan\x00\x00\x08\x00\x00\x00Bugfield"
src, dst = sys.argv[1:3]
env = UnityPy.load(src)
ps = [o for o in env.objects if o.type.name == "PlayerSettings"]
if len(ps) != 1:
    sys.exit(f"{len(ps)} PlayerSettings objects")
o = ps[0]
data = bytearray(open(src, "rb").read())
start, size = o.byte_start, o.byte_size
at = data.find(OLD, start, start + size)
if at < 0 or data.find(OLD, at + 1, start + size) >= 0:
    sys.exit("the company and product names are not in PlayerSettings exactly once")
rest = data[at + len(OLD):start + size]
data[at:start + size] = NEW + rest + b"\0" * (len(OLD) - len(NEW))
version, = struct.unpack_from(">I", data, 8)
data_offset = struct.unpack_from(">q", data, 32)[0] if version >= 22 else struct.unpack_from(">I", data, 12)[0]
entry = struct.pack("<qqI", o.path_id, start - data_offset, size)
e = data.find(entry, 0, data_offset)
if e < 0 or data.find(entry, e + 1, data_offset) >= 0:
    sys.exit("PlayerSettings' object table entry not found exactly once")
struct.pack_into("<I", data, e + 16, size - 4)
open(dst, "wb").write(data)
again = [x for x in UnityPy.load(dst).objects if x.type.name == "PlayerSettings"][0]
raw = again.get_raw_data()
print(f"PlayerSettings {size} -> {again.byte_size} bytes, at the same place: {again.byte_start == start}; "
      f"names now {raw[raw.find(NEW[:10]):raw.find(NEW[:10]) + len(NEW)]!r}; file {len(data)} bytes")
