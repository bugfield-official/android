"""Write a compile-only Java stub of one class from dex files: its public and protected
methods with the exact parameter and return types (bodies empty / default values).
usage: java_stub.py <Lpkg/Class;> <superclass java name> <out.java> <dex>..."""
import re, sys
from androguard.core.dex import DEX
from loguru import logger
logger.remove()

PRIM = {"V": "void", "Z": "boolean", "B": "byte", "S": "short", "C": "char", "I": "int",
        "J": "long", "F": "float", "D": "double"}
DEFAULT = {"void": "", "boolean": "false", "byte": "0", "short": "0", "char": "0", "int": "0",
           "long": "0", "float": "0", "double": "0"}


def jtype(d):
    dims = len(d) - len(d.lstrip("["))
    d = d.lstrip("[")
    t = PRIM.get(d) or d[1:-1].replace("/", ".").replace("$", ".")
    return t + "[]" * dims


def params(desc):
    inner = desc[desc.index("(") + 1:desc.index(")")]
    return re.findall(r"\[*(?:[ZBSCIJFDV]|L[^;]+;)", inner.replace(" ", ""))


cls, sup, out, dexes = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]
pkg, name = cls[1:-1].rsplit("/", 1)
lines = [f"package {pkg.replace('/', '.')};", "",
         "/** Compile-time stand-in generated from the game's dex; never packed into our dex. */",
         f"public class {name} extends {sup} {{"]
for p in dexes:
    for c in DEX(open(p, "rb").read()).get_classes():
        if c.get_name() != cls:
            continue
        for m in c.get_methods():
            acc = m.get_access_flags_string()
            if m.get_name().startswith("<") or "synthetic" in acc or not ("public" in acc or "protected" in acc):
                continue
            desc = m.get_descriptor()
            ret = jtype(desc[desc.index(")") + 1:].strip())
            args = ", ".join(f"{jtype(t)} a{i}" for i, t in enumerate(params(desc)))
            mods = " ".join(x for x in ("public" if "public" in acc else "protected", "static" if "static" in acc else "") if x)
            body = "" if ret == "void" else f" return {DEFAULT.get(ret, 'null')}; "
            lines.append(f"    {mods} {ret} {m.get_name()}({args}) {{{body}}}")
lines.append("}")
open(out, "w").write("\n".join(lines) + "\n")
print(f"{out}: {len(lines) - 5} methods")
