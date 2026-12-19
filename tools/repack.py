"""Copy an APK's entries (same order, same compression), replacing some with files, adding new
ones at the end, and dropping the old signature files and the Play source stamp.
usage: repack.py <in.apk> <out.apk> [name=file]... [+name=file]... [@other.apk=folder/]...
  name=file    replace that entry (it must exist)
  +name=file   add a new entry (deflated; it must not exist)
  @apk=folder/ add that folder of another APK, its entries stored or deflated as they are there;
               an entry that +name=file adds too comes from the file, stored the same way"""
import shutil, sys, zipfile
src, dst = sys.argv[1], sys.argv[2]
repl = dict(a.split("=", 1) for a in sys.argv[3:] if a[0] not in "+@")
add = dict(a[1:].split("=", 1) for a in sys.argv[3:] if a.startswith("+"))
folders = [a[1:].rsplit("=", 1) for a in sys.argv[3:] if a.startswith("@")]
drop = lambda n: n == "stamp-cert-sha256" or (n.startswith("META-INF/") and n.rsplit(".", 1)[-1] in ("SF", "RSA", "DSA", "EC", "MF"))
seen = set()
with zipfile.ZipFile(src) as zi, zipfile.ZipFile(dst, "w") as zo:
    names = set(zi.namelist())
    clash = sorted(set(add) & names)
    if clash:
        sys.exit(f"refusing: already in the APK: {clash}")
    for info in zi.infolist():
        n = info.filename
        if drop(n):
            print("drop", n); continue
        out = zipfile.ZipInfo(n, date_time=(1981, 1, 1, 1, 1, 0))
        out.compress_type = info.compress_type
        out.external_attr = info.external_attr
        if n in repl:
            with open(repl[n], "rb") as f: zo.writestr(out, f.read())
            seen.add(n); print("replace", n)
        else:
            with zi.open(info) as r, zo.open(out, "w", force_zip64=info.file_size > 0x7fffffff) as w:
                shutil.copyfileobj(r, w, 1 << 20)
    for apk, folder in folders:
        with zipfile.ZipFile(apk) as other:
            inside = [i for i in other.infolist() if i.filename.startswith(folder)]
            if not inside or names & {i.filename for i in inside}:
                sys.exit(f"refusing: {folder} is not in {apk}, or is in the APK already")
            for info in inside:
                out = zipfile.ZipInfo(info.filename, date_time=(1981, 1, 1, 1, 1, 0))
                out.compress_type = info.compress_type
                out.external_attr = info.external_attr
                mine = add.pop(info.filename, None)
                with (open(mine, "rb") if mine else other.open(info)) as r, zo.open(out, "w") as w:
                    shutil.copyfileobj(r, w, 1 << 20)
                print("add", info.filename, "(its own)" if mine else "")
    for n, path in add.items():
        out = zipfile.ZipInfo(n, date_time=(1981, 1, 1, 1, 1, 0))
        out.compress_type = zipfile.ZIP_DEFLATED
        out.external_attr = 0o644 << 16
        with open(path, "rb") as f: zo.writestr(out, f.read())
        print("add", n)
missing = set(repl) - seen
if missing: sys.exit(f"refusing: not in the APK: {sorted(missing)}")
