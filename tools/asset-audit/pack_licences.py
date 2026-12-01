"""List the licence each jar in modsDir declares (neoforge.mods.toml `license`), with its texture count.
A declared licence covers what the author says it covers: check the project's LICENSE for assets before reusing art.

Usage (from the kit folder): python -I tools/asset-audit/pack_licences.py [mods-dir]
modsDir comes from workspace.config.json (or gameInstanceDir/mods) when no folder is given.
"""
import os
import re
import sys
import zipfile

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "pack-test"))
import kitconfig  # noqa: E402

mods = sys.argv[1] if len(sys.argv) > 1 else kitconfig.load()["modsDir"]
if not mods or not os.path.isdir(mods):
    sys.exit("no mods folder: pass one, or set modsDir (or gameInstanceDir) in workspace.config.json")

rows = []
for fn in sorted(os.listdir(mods)):
    if not fn.endswith(".jar"):
        continue
    try:
        with zipfile.ZipFile(os.path.join(mods, fn)) as z:
            names = z.namelist()
            toml = next((n for n in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml") if n in names), None)
            text = z.read(toml).decode("utf-8", "replace") if toml else ""
    except (zipfile.BadZipFile, OSError):
        continue
    m = re.search(r'^\s*license\s*=\s*["\']{1,3}(.*?)["\']{1,3}', text, re.M)
    lic = m.group(1).strip() if m else "?"
    pngs = sum(1 for n in names if n.endswith(".png") and "/textures/" in n)
    rows.append((lic, fn, pngs))

for lic, fn, pngs in sorted(rows, key=lambda r: (r[0].lower(), r[1].lower())):
    print(f"{lic[:40]:40s} {pngs:6d}  {fn}")
print(f"{len(rows)} jar(s) in {mods}")
