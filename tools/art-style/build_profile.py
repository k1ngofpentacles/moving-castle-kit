"""Measure the style your new art must sit beside, and save it as numbers (profile.json) for lint.py.

    python -I tools/art-style/build_profile.py [--out profile.json] SOURCE [SOURCE ...]

SOURCE is a reference set: a folder of 16x16 PNGs (searched recursively), or a jar, from which every
assets/*/textures/item/**.png is read (add #namespace to take one namespace only: some.jar#examplemod). Give a label
with LABEL=SOURCE. Several sets combine into one range: for each measure the lint's range runs from the lowest p10 to
the highest p90 of the sets, so art that sits beside two families may resemble either. The kit ships no profile: build
yours from the art your mod should sit beside, and make sure you may study it (measuring is reading, but what you then
draw is yours). Only statistics are stored, never pixels. Default output: artStyle.profile in workspace.config.json.
Standard library only."""
import json
import os
import re
import sys
import zipfile

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from metrics import metrics, KEYS  # noqa: E402
from pngio import read_png  # noqa: E402
import styleconfig  # noqa: E402


def sprites(source):
    """Metrics of every readable 16-wide sprite in a folder or a jar (optionally 'jar#namespace')."""
    namespace = None
    if '#' in source and not os.path.isdir(source):
        source, namespace = source.rsplit('#', 1)
    out = []
    if os.path.isdir(source):
        for dp, _, fns in os.walk(source):
            for fn in fns:
                if fn.lower().endswith('.png'):
                    out.append(open(os.path.join(dp, fn), 'rb').read())
    elif zipfile.is_zipfile(source):
        rx = re.compile(r'^assets/' + (re.escape(namespace) if namespace else '[^/]+') + r'/textures/item/.*\.png$')
        with zipfile.ZipFile(source) as z:
            out = [z.read(n) for n in z.namelist() if rx.match(n)]
    else:
        sys.exit(f'not a folder or a jar: {source}')
    ms = []
    for data in out:
        try:
            m = metrics(*read_png(data))
        except Exception:
            m = None
        if m:
            ms.append(m)
    return ms


def summarise(label, ms):
    out = {'sprites': len(ms)}
    print(f'{label}: {len(ms)} item sprites')
    for k in KEYS:
        v = sorted(m[k] for m in ms if m[k] is not None)
        if not v:
            continue
        q = lambda f: round(v[min(len(v) - 1, int(f * len(v)))], 3)
        out[k] = {'p10': q(.1), 'median': q(.5), 'p90': q(.9)}
        print(f'  {k:12s} p10 {q(.1):7.2f}  median {q(.5):7.2f}  p90 {q(.9):7.2f}')
    return out


def main():
    argv = sys.argv[1:]
    out_path = None
    if '--out' in argv:
        i = argv.index('--out')
        out_path = os.path.abspath(argv[i + 1])
        del argv[i:i + 2]
    if not argv:
        sys.exit(__doc__)
    out_path = out_path or styleconfig.load()['profile']
    sets = {}
    for i, a in enumerate(argv):
        label, src = (a.split('=', 1) if '=' in a and not os.path.exists(a) else (None, a))
        label = label or os.path.basename(src.split('#')[0].rstrip('/\\')) or f'set{i + 1}'
        ms = sprites(src)
        if not ms:
            sys.exit(f'no usable 16x16 sprites in {src}')
        sets[label] = summarise(label, ms)
    prof = {'sets': sets}
    print('TARGET RANGE (union of the sets)')
    for k in KEYS:
        parts = [s[k] for s in sets.values() if k in s]
        if parts:
            prof[k] = {'p10': min(p['p10'] for p in parts), 'p90': max(p['p90'] for p in parts),
                       'median': parts[0]['median']}
            print(f"  {k:12s} {prof[k]['p10']:7.2f} .. {prof[k]['p90']:7.2f}")
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump(prof, f, indent=1)
    print('profile written:', out_path)


if __name__ == '__main__':
    main()
