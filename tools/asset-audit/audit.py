"""Asset licence audit: hash every art/sound/model file in your mods and find where identical bytes come from.

Reference sources (everything configured is indexed by file hash, decoded-pixel hash and silhouette):
  - assetAudit.sources in workspace.config.json: folders of unpacked jars, or jars, each with a licence class
    (free | restricted | unknown) and a credit line;
  - every jar in modsDir (restricted, unless assetAudit.freeMods lists it as free);
  - the vanilla client jar, found in the Gradle cache (restricted).
Each of your files is reported as OWN (no match anywhere), FREE (match only in free sources: credit it), or CHECK (a
match in a restricted or unknown source). Identical bytes in a free AND a restricted source (a free mod that shipped
someone else's art) count as CHECK, since the free mod could not relicense it. DERIVED: same silhouette as restricted
art and matching shading (a recolour or edit). SHAPE: outline only (shared templates; fine).

Usage (from the kit folder): python -I tools/asset-audit/audit.py [module-dir ...]
With no module directories every folder under mods/ is audited. With nothing configured it still runs (vanilla only).
"""
import glob
import hashlib
import json
import os
import sys
import zipfile

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(HERE), "pack-test"))
import kitconfig  # noqa: E402

EXTS = (".png", ".ogg", ".obj", ".mtl", ".mcmeta", ".wav")

DEFAULTS = {
    "sources": [],        # [{path, licence: free|restricted|unknown, credit, label?}]
    "freeMods": [],       # jars in modsDir that are free to reuse: a name substring, or {match, credit}
    "skipJars": [],       # jars in modsDir that are your own (file-name prefixes, lower case): left out of the index
    "vanillaJar": "",     # override for the vanilla client jar; empty = search the Gradle cache
    "privatePaths": [],   # clean_history.py: regular expressions of repo paths that never leave your machine
}


def config():
    """The assetAudit section (defaults filled in) plus the resolved modsDir."""
    raw = {}
    for name in ("workspace.config.json", "workspace.config.example.json"):
        path = os.path.join(kitconfig.KIT, name)
        if os.path.exists(path):
            with open(path, encoding="utf-8") as f:
                raw = json.load(f)
            break
    cfg = dict(DEFAULTS)
    cfg.update(raw.get("assetAudit", {}))
    cfg["modsDir"] = kitconfig.load()["modsDir"]
    return cfg


# label -> (class, credit); class is "free" or "restricted". An unlabelled source is restricted.
LABELS = {}


def licence(label):
    """The credit line when the source is free to reuse, else None (restricted or unknown: counts as CHECK)."""
    cls, credit = LABELS.get(label, ("restricted", ""))
    return (credit or "free") if cls == "free" else None


def png_pixels(data):
    """Decoded RGBA bytes of an 8-bit non-interlaced PNG (types 0, 2, 3, 4, 6), or None. Catches re-saved copies."""
    import struct
    import zlib
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    pos, idat, plte, trns = 8, b"", None, None
    w = h = ctype = depth = inter = 0
    while pos < len(data):
        ln, typ = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + ln]
        pos += 12 + ln
        if typ == b"IHDR":
            w, h, depth, ctype, _, _, inter = struct.unpack(">IIBBBBB", body)
        elif typ == b"PLTE":
            plte = body
        elif typ == b"tRNS":
            trns = body
        elif typ == b"IDAT":
            idat += body
    if depth != 8 or inter or ctype not in (0, 2, 3, 4, 6):
        return None
    ch = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    try:
        raw = zlib.decompress(idat)
    except zlib.error:
        return None
    stride = w * ch
    out = bytearray()
    prev = bytearray(stride)
    i = 0
    for _ in range(h):
        f = raw[i]
        line = bytearray(raw[i + 1:i + 1 + stride])
        i += 1 + stride
        for x in range(stride):
            a = line[x - ch] if x >= ch else 0
            b = prev[x]
            c = prev[x - ch] if x >= ch else 0
            if f == 1:
                line[x] = (line[x] + a) & 255
            elif f == 2:
                line[x] = (line[x] + b) & 255
            elif f == 3:
                line[x] = (line[x] + ((a + b) >> 1)) & 255
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        prev = line
        for x in range(w):
            if ctype == 6:
                px = line[x * 4:x * 4 + 4]
            elif ctype == 2:
                px = line[x * 3:x * 3 + 3] + b"\xff"
            elif ctype == 0:
                px = bytes([line[x]] * 3) + b"\xff"
            elif ctype == 4:
                px = bytes([line[x * 2]] * 3) + bytes([line[x * 2 + 1]])
            else:
                k = line[x]
                px = plte[k * 3:k * 3 + 3] + bytes([trns[k] if trns and k < len(trns) else 255])
            if px[3] == 0:
                px = b"\0\0\0\0"
            out += px
    return b"%dx%d" % (w, h) + bytes(out)


def shape(data):
    """Silhouette hash (which pixels are transparent) of a small PNG with partial transparency, else None.
    The same silhouette as restricted art flags a likely recolour or edit of it."""
    try:
        if len(data) < 24 or int.from_bytes(data[16:20], "big") * int.from_bytes(data[20:24], "big") > 4096:
            return None
        px = png_pixels(data)
    except Exception:
        return None
    if not px:
        return None
    w, h = int.from_bytes(data[16:20], "big"), int.from_bytes(data[20:24], "big")
    pix = px[len(b"%dx%d" % (w, h)):]
    mask = bytes(1 if pix[i + 3] > 0 else 0 for i in range(0, len(pix), 4))
    opaque = sum(mask)
    if opaque == len(mask) or opaque < len(mask) // 8:
        return None
    return "shape%d:" % w + hashlib.sha1(mask).hexdigest()


def sha(data):
    """Pixel hash for decodable PNGs (so re-encoded copies still match), byte hash otherwise."""
    try:
        # Pixel decode only up to 512x512 (big sheets are rarely what gets copied; pure Python is slow on them).
        px = png_pixels(data) if len(data) > 24 and int.from_bytes(data[16:20], "big") * int.from_bytes(data[20:24], "big") <= 262144 else None
    except Exception:
        px = None
    return "px" + hashlib.sha1(px).hexdigest() if px else hashlib.sha1(data).hexdigest()


def likeness(d1, d2):
    """(identical-RGB fraction, luminance correlation) over pixels opaque in both; same-size PNGs only."""
    try:
        w1, h1 = int.from_bytes(d1[16:20], "big"), int.from_bytes(d1[20:24], "big")
        w2, h2 = int.from_bytes(d2[16:20], "big"), int.from_bytes(d2[20:24], "big")
        if (w1, h1) != (w2, h2):
            return 0.0, 0.0
        cut = len(b"%dx%d" % (w1, h1))
        p1, p2 = png_pixels(d1)[cut:], png_pixels(d2)[cut:]
    except Exception:
        return 0.0, 0.0
    l1, l2, same = [], [], 0
    for i in range(0, min(len(p1), len(p2)), 4):
        if p1[i + 3] and p2[i + 3]:
            same += p1[i:i + 3] == p2[i:i + 3]
            l1.append(sum(p1[i:i + 3]))
            l2.append(sum(p2[i:i + 3]))
    n = len(l1)
    if n < 16:
        return 0.0, 0.0
    m1, m2 = sum(l1) / n, sum(l2) / n
    v1 = sum((x - m1) ** 2 for x in l1) ** 0.5
    v2 = sum((y - m2) ** 2 for y in l2) ** 0.5
    corr = sum((x - m1) * (y - m2) for x, y in zip(l1, l2)) / (v1 * v2) if v1 and v2 else 0.0
    return same / n, corr


DATA = {}  # (source, path) -> bytes, kept for the likeness pass (shape-indexed files only)


def add(idx, data, src, rel):
    idx.setdefault(sha(data), set()).add((src, rel))
    sk = shape(data)
    if sk:
        idx.setdefault(sk, set()).add((src, rel))
        DATA[(src, rel)] = data


def jar_licence(path):
    """The licence a jar declares in its mod metadata (display only), or '?'."""
    import re
    try:
        with zipfile.ZipFile(path) as z:
            names = z.namelist()
            toml = next((n for n in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml") if n in names), None)
            text = z.read(toml).decode("utf-8", "replace") if toml else ""
    except (zipfile.BadZipFile, OSError):
        return "?"
    m = re.search(r'^\s*license\s*=\s*["\']{1,3}(.*?)["\']{1,3}', text, re.M)
    return m.group(1).strip() if m else "?"


def find_vanilla(cfg):
    if cfg["vanillaJar"]:
        p = kitconfig.resolve(cfg["vanillaJar"])
        return p if os.path.exists(p) else None
    gradle = os.path.join(os.environ.get("GRADLE_USER_HOME") or os.path.join(os.path.expanduser("~"), ".gradle"), "caches")
    hits = sorted(glob.glob(os.path.join(gradle, "neoformruntime", "artifacts", "minecraft_*_client.jar")))
    hits += sorted(glob.glob(os.path.join(gradle, "**", "minecraft_*_client.jar"), recursive=True)) if not hits else []
    return hits[-1] if hits else None


def index_folder(idx, label, base):
    n = 0
    for dp, _, fns in os.walk(base):
        for fn in fns:
            if fn.lower().endswith(EXTS):
                p = os.path.join(dp, fn)
                with open(p, "rb") as f:
                    add(idx, f.read(), label, os.path.relpath(p, base).replace("\\", "/"))
                n += 1
    return n


def index_jar(idx, label, path):
    n = 0
    try:
        with zipfile.ZipFile(path) as z:
            for name in z.namelist():
                if name.lower().endswith(EXTS) and not name.endswith("/"):
                    add(idx, z.read(name), label, name)
                    n += 1
    except (zipfile.BadZipFile, OSError) as e:
        print("skip", label, e, file=sys.stderr)
    return n


def index(cfg=None):
    cfg = cfg or config()
    idx = {}  # hash -> set of (source, path)
    LABELS.clear()
    report = []
    for s in cfg["sources"]:
        path = kitconfig.resolve(s.get("path", ""))
        label = s.get("label") or os.path.basename(path.rstrip("/\\"))
        cls = "free" if s.get("licence") == "free" else "restricted"
        if not os.path.exists(path):
            report.append((label, cls, "missing: " + path))
            continue
        LABELS[label] = (cls, s.get("credit", ""))
        n = index_folder(idx, label, path) if os.path.isdir(path) else index_jar(idx, label, path)
        report.append((label, cls, f"{n} files"))
    mods_dir = cfg["modsDir"]
    skip = tuple(p.lower() for p in cfg["skipJars"])
    free = [(f, "") if isinstance(f, str) else (f["match"], f.get("credit", "")) for f in cfg["freeMods"]]
    if mods_dir and os.path.isdir(mods_dir):
        for fn in sorted(os.listdir(mods_dir)):
            if not fn.endswith(".jar") or fn.lower().startswith(skip):
                continue
            cls, credit = "restricted", ""
            for match, c in free:
                if match.lower() in fn.lower():
                    cls, credit = "free", c
            LABELS[fn] = (cls, credit)
            n = index_jar(idx, fn, os.path.join(mods_dir, fn))
            report.append((fn, cls, f"{n} files, declares licence {jar_licence(os.path.join(mods_dir, fn))}"))
    vanilla = find_vanilla(cfg)
    if vanilla:
        LABELS["vanilla"] = ("restricted", "")
        report.append(("vanilla", "restricted", f"{index_jar(idx, 'vanilla', vanilla)} files from {vanilla}"))
    else:
        report.append(("vanilla", "-", "client jar not found in the Gradle cache (build the template mod once)"))
    print(f"indexed {len(report)} source(s):")
    for label, cls, note in report:
        print(f"  [{cls}] {label}: {note}")
    if not cfg["sources"] and not (mods_dir and os.path.isdir(mods_dir)):
        print("  (no assetAudit.sources and no modsDir configured: matches against vanilla art only)")
    return idx


def audit(module, idx):
    res = os.path.join(module, "src", "main", "resources")
    rows = []
    for dp, _, fns in os.walk(res):
        for fn in fns:
            if not fn.lower().endswith(EXTS):
                continue
            p = os.path.join(dp, fn)
            with open(p, "rb") as f:
                data = f.read()
            hits = idx.get(sha(data), set())
            rel = os.path.relpath(p, res).replace("\\", "/")
            if fn.endswith(".mcmeta") and len(data) < 400:
                continue  # animation timing only: not a creative work, identical by coincidence
            if not hits:
                rows.append(("OWN", rel, ""))
                continue
            lics = {(s, licence(s)) for s, _ in hits}
            restricted = sorted(s for s, l in lics if l is None)
            where = "; ".join(sorted(f"{s}:{q}" for s, q in hits))[:300]
            rows.append(("CHECK" if restricted else "FREE", rel, where))
    # Second signal for everything not already a straight restricted copy: the same silhouette as restricted art.
    for kind, rel, _ in list(rows):
        if kind == "CHECK" or not rel.endswith(".png"):
            continue
        with open(os.path.join(res, rel), "rb") as f:
            mine = f.read()
        sk = shape(mine)
        best = None
        for s, q in (idx.get(sk, set()) if sk else ()):
            if licence(s) is not None:
                continue
            same, corr = likeness(mine, DATA[(s, q)])
            score = max(same, corr)
            if best is None or score > best[0]:
                best = (score, same, corr, f"{s}:{q}")
        # Same outline AND matching shading (or many identical pixels) = an edit of that art; outline alone = a template.
        if best and (best[2] >= 0.8 or best[1] >= 0.3):
            rows.append(("DERIVED", rel, f"same {best[1]:.2f} corr {best[2]:.2f}  {best[3]}"))
        elif best:
            rows.append(("SHAPE", rel, f"same {best[1]:.2f} corr {best[2]:.2f}  {best[3]}"))
    return rows


def main():
    mods_root = os.path.join(kitconfig.KIT, "mods")
    mods = sys.argv[1:] or [os.path.join(mods_root, d) for d in sorted(os.listdir(mods_root))
                            if os.path.isdir(os.path.join(mods_root, d))]
    idx = index()
    total = {"OWN": 0, "FREE": 0, "CHECK": 0, "DERIVED": 0, "SHAPE": 0}
    for m in mods:
        rows = audit(m, idx)
        print(f"== {os.path.basename(os.path.normpath(m))}: {sum(1 for r in rows if r[0] in ('OWN', 'FREE', 'CHECK'))} files")
        for kind, rel, where in sorted(rows):
            total[kind] += 1
            if kind in ("CHECK", "DERIVED") or (kind == "OWN" and len(rows) <= 12):
                print(f"  {kind} {rel}" + (f"  <=  {where}" if where else ""))
        for k in ("OWN", "FREE", "CHECK", "DERIVED", "SHAPE"):
            print(f"  {k}: {sum(1 for r in rows if r[0] == k)}")
    print("TOTAL", total)


if __name__ == "__main__":
    main()
