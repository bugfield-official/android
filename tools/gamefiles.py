"""List the files the app downloads before the game starts: the bundles of the game's asset packs
(its AssetPackConfig), with what the game's own manifest says of each.

The list, as the app reads it (GameFiles): the game's program version, then a line for each file:
MD5 (its name on the update host), size in bytes, CRC-32 as the manifest writes it.

usage: gamefiles.py <AssetPackConfig serialized file> <base.apk> <out>"""
import re
import struct
import sys
import zipfile

import UnityPy

PACKAGE = "assets/yoo/DefaultPackage/PackageManifest_DefaultPackage"
#: A bundle's record in the manifest: its MD5, its CRC-32 in hexadecimal, its size.
RECORD = re.compile(rb"\x20\x00([0-9a-f]{32})\x08\x00([0-9a-f]{8})(.{8})", re.S)

config, apk, out = sys.argv[1:4]
raw = next(o for o in UnityPy.load(config).objects if o.type.name == "MonoBehaviour").get_raw_data()
wanted = [m.decode() for m in re.findall(rb"\x27\x00\x00\x00([0-9a-f]{32})\.bundle", raw)]
with zipfile.ZipFile(apk) as z:
    program = z.read(f"{PACKAGE}.version").decode().strip()
    manifest = z.read(f"{PACKAGE}_{program}.bytes")
known = {m[1].decode(): (struct.unpack("<Q", m[3])[0], m[2].decode()) for m in RECORD.finditer(manifest)}
missing = [w for w in wanted if w not in known]
if not wanted or missing or len(set(wanted)) != len(wanted):
    sys.exit(f"{len(wanted)} files in the packs, {len(missing)} not in the manifest")
lines = [program] + [f"{w} {known[w][0]} {known[w][1]}" for w in sorted(wanted)]
open(out, "w").write("\n".join(lines) + "\n")
print(f"game files: {len(wanted)}, {sum(known[w][0] for w in wanted) / 1e9:.2f} GB, program {program}")
