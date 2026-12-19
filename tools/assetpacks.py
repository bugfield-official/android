"""Empty the game's AssetPackConfig, its list of the bundles that Play's asset packs bring: with
none listed, the game downloads them from the update host like any other bundle it lacks. The
file is a plain serialized file in base.apk (no bundle) that ends with the config.

The config: its name, the packs (name, delivery, size), then each bundle's pack, name and file.

usage: assetpacks.py <in serialized file> <out>"""
import struct
import sys

import UnityPy


class Reader:
    def __init__(self, data, at):
        self.data, self.at = data, at

    def number(self, form):
        value, = struct.unpack_from(form, self.data, self.at)
        self.at += struct.calcsize(form)
        return value

    def text(self):
        size = self.number("<i")
        value = self.data[self.at:self.at + size].decode("utf-8")
        self.at += size + -size % 4
        return value


src, dst = sys.argv[1:3]
objs = [o for o in UnityPy.load(src).objects if o.type.name == "MonoBehaviour"]
if len(objs) != 1:
    sys.exit(f"{len(objs)} MonoBehaviours, expected the one AssetPackConfig")
raw = objs[0].get_raw_data()
r = Reader(raw, 28)  # m_GameObject, m_Enabled and m_Script
if r.text() != "AssetPackConfig":
    sys.exit("not the AssetPackConfig")
head = r.at
packs = [(r.text(), r.number("<i"), r.number("<q")) for _ in range(r.number("<i"))]
bundles = [(r.text(), r.text(), r.text()) for _ in range(r.number("<i"))]
if r.at != len(raw) or not packs or any(b[0] not in {p[0] for p in packs} or not b[2].endswith(".bundle") for b in bundles):
    sys.exit("the config does not read as packs and their bundles")
new = raw[:head] + struct.pack("<ii", 0, 0)
# In place: the object is the file's last; its size in the object table and the file size in the
# (big-endian, version 22) header change, nothing else.
file = bytearray(open(src, "rb").read())
version, = struct.unpack_from(">I", file, 8)
file_size, data_offset = struct.unpack_from(">qq", file, 24)
if version != 22 or file_size != len(file) or objs[0].byte_start + objs[0].byte_size != len(file):
    sys.exit("not a version-22 file ending with the config")
entry = struct.pack("<qqI", objs[0].path_id, objs[0].byte_start - data_offset, objs[0].byte_size)
at = file.find(entry, 0, data_offset)
if at < 0 or file.find(entry, at + 1, data_offset) >= 0:
    sys.exit("object table entry not found exactly once")
struct.pack_into("<I", file, at + 16, len(new))
data = bytes(file[:objs[0].byte_start]) + new
data = data[:24] + struct.pack(">q", len(data)) + data[32:]
open(dst, "wb").write(data)
if [o.get_raw_data() for o in UnityPy.load(dst).objects if o.type.name == "MonoBehaviour"] != [new]:
    sys.exit("the emptied config does not read back")
print(f"asset packs: {len(packs)} packs with {len(bundles)} bundles -> none")
