"""Point the Android client's InitConfigAsset at the in-app relay: the release config's
LoginServer and FallBackLoginServer (so the game never asks the HTTPDNS service), CDNAddress,
and an empty FallBackCDNAddress. Field order as BugfieldLauncher's core init_config.rs. The
file is a plain serialized file in base.apk (no bundle), so the object may change size.
usage: initconfig.py <in serialized file> <out> <login server url> <cdn url>"""
import struct, sys
import UnityPy

PROPERTY = ["i32:DevelopmentMode", "str:RemoteServerIP", "u16:Port", "i32:RemoteServerEnum",
            "byte:AutoLocalServer", "str:LoginServer", "str:FallBackLoginServer", "i32:Timeout",
            "str:LogServerIP", "u16:LogServerPort"] + ["byte:debug"] * 11 + [
            "pptr:NetworkLogConfig", "i32:YooAssetMode", "str:CDNAddress", "str:FallBackCDNAddress"] + [
            "byte:preload"] * 4 + ["str:ProgramVersion", "byte:VerifyProgramVersion", "i32:ForceLanguage"]
LAYOUT = ["pptr:m_GameObject", "byte:m_Enabled", "pptr:m_Script", "str:m_Name"] + \
         [f"{k}:editor.{n}" for k, n in (f.split(":") for f in PROPERTY)] + \
         [f"{k}:release.{n}" for k, n in (f.split(":") for f in PROPERTY)]


def decode(b):
    out, p = [], 0

    def align():
        nonlocal p
        pad = -p % 4
        if any(b[p:p + pad]):
            sys.exit(f"non-zero padding at {p}")
        p += pad
    for field in LAYOUT:
        kind, name = field.split(":", 1)
        if kind == "i32":
            v = struct.unpack_from("<i", b, p)[0]; p += 4
        elif kind == "u16":
            v = struct.unpack_from("<H", b, p)[0]; p += 2; align()
        elif kind == "byte":
            v = b[p]; p += 1; align()
        elif kind == "pptr":
            v = struct.unpack_from("<iq", b, p); p += 12
        else:
            n = struct.unpack_from("<i", b, p)[0]
            v = b[p + 4:p + 4 + n].decode("utf-8"); p += 4 + n; align()
        out.append([kind, name, v])
    if p != len(b):
        sys.exit(f"{len(b) - p} bytes left after the config")
    return out


def encode(fields):
    out = bytearray()
    pad = lambda: out.extend(b"\0" * (-len(out) % 4))
    for kind, _, v in fields:
        if kind == "i32": out += struct.pack("<i", v)
        elif kind == "u16": out += struct.pack("<H", v); pad()
        elif kind == "byte": out.append(v); pad()
        elif kind == "pptr": out += struct.pack("<iq", *v)
        else:
            s = v.encode("utf-8"); out += struct.pack("<i", len(s)) + s; pad()
    return bytes(out)


src, dst, login, cdn = sys.argv[1:5]
env = UnityPy.load(src)
objs = [o for o in env.objects if o.type.name == "MonoBehaviour"]
if len(objs) != 1:
    sys.exit(f"{len(objs)} MonoBehaviours, expected the one InitConfigAsset")
raw = objs[0].get_raw_data()
fields = decode(raw)
if encode(fields) != raw:
    sys.exit("the codec does not give back the shipped bytes")
by = {name: f for f in fields for name in [f[1]]}
if by["m_Name"][2] != "InitConfigAsset":
    sys.exit("not the InitConfigAsset")
for name, value in [("release.LoginServer", login), ("release.FallBackLoginServer", login),
                    ("release.CDNAddress", cdn), ("release.FallBackCDNAddress", "")]:
    print(f"  {name}: {by[name][2]!r} -> {value!r}")
    by[name][2] = value
new = encode(fields)
# In place: the object is the file's last; its size in the object table and the file size in
# the (big-endian, version 22) header change, nothing else.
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
again = decode([o for o in UnityPy.load(dst).objects if o.type.name == "MonoBehaviour"][0].get_raw_data())
for f in again:
    if f[1].startswith("release.") and f[0] == "str":
        print(f"  check {f[1]} = {f[2]!r}")
print(f"wrote {dst}: {len(data)} bytes (was {len(open(src, 'rb').read())})")
