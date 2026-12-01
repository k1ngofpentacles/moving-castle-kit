"""Style lint: are your 16x16 item sprites inside the measured range of the art they should sit beside?

    python -I tools/art-style/lint.py <module-dir-or-png> [...] [--only name,name] [--all] [--write-baseline]
                                      [--profile profile.json] [--baseline baseline.json]

  <module>          e.g. mods/my-mod (its assets/*/textures/item/**.png), or single .png files
  --only a,b        check only these file names (no extension): what you run on the sprites you just drew
  --all             list every sprite, not only the ones with findings
  --write-baseline  record today's findings in the baseline: art that predates the lint is then reported as OLD and
                    does not fail; anything new or changed must pass.
  --profile, --baseline  override artStyle.profile and artStyle.baseline of workspace.config.json
Exit 1 when a sprite that is not in the baseline FAILs. WARN never fails. The limits come from the profile that
build_profile.py measured from the art you chose as the target. The lint judges habits (outline, ramps, grain); it
cannot judge whether the thing reads as what it is: that is the sheet's job (sheet.py)."""
import glob
import hashlib
import json
import os
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from metrics import metrics  # noqa: E402
from pngio import read_png  # noqa: E402
import styleconfig  # noqa: E402


def findings(m, prof):
    fail, warn = [], []
    lo, hi = prof['colours']['p10'], prof['colours']['p90']
    if m['colours'] > hi * 1.25:
        fail.append(f"{m['colours']} colours (target {lo:.0f}-{hi:.0f}): more than anything in the reference art")
    elif m['colours'] < 5:
        fail.append(f"{m['colours']} colours (target {lo:.0f}-{hi:.0f}): too few tones to show form")
    if m['edge_onecol'] > max(0.75, prof['edge_onecol']['p90'] + 0.08):
        fail.append(f"{m['edge_onecol']:.0%} of the edge is one colour (reference median {prof['edge_onecol']['median']:.0%}): "
                    "flat border; outline with each material's own dark tones, lighter on the lit side")
    if m['hue_shift'] is not None and m['sat'] > 0.25 and m['hue_shift'] < 4:
        warn.append(f"hue shift {m['hue_shift']:.0f} deg between shadows and lights (reference median {prof['hue_shift']['median']:.0f}): "
                    'the ramp only changes brightness')
    if m['grain'] < prof['grain']['p10'] * 0.8:
        warn.append(f"grain {m['grain']:.2f} (reference {prof['grain']['p10']:.2f}-{prof['grain']['p90']:.2f}): flat fills")
    if m['light_x'] > 0.6 or m['light_y'] > 0.9:
        warn.append(f"light centroid ({m['light_x']:+.1f}, {m['light_y']:+.1f}): lit from the bottom or right; the kit lights top-left")
    return fail, warn


def option(argv, name):
    """Remove '--name value' from argv and return the value, or None."""
    if name in argv:
        i = argv.index(name)
        v = argv[i + 1]
        del argv[i:i + 2]
        return v
    return None


def main():
    argv = sys.argv[1:]
    only = option(argv, '--only')
    only = set(only.split(',')) if only else None
    cfg = styleconfig.load()
    prof_path = option(argv, '--profile') or cfg['profile']
    base_path = option(argv, '--baseline') or cfg['baseline']
    args = [a for a in argv if not a.startswith('--')]
    if not os.path.exists(prof_path):
        sys.exit(f'no style profile at {prof_path}.\nBuild one from the art your mod should sit beside:\n'
                 '  python -I tools/art-style/build_profile.py <folder-of-16x16-pngs-or-jar> [...]\n'
                 '(see tools/art-style/README.md); artStyle.profile in workspace.config.json says where it is read from.')
    prof = json.load(open(prof_path, encoding='utf-8'))
    base = json.load(open(base_path, encoding='utf-8')) if os.path.exists(base_path) else {}
    files = []
    for a in args:
        if a.endswith('.png'):
            files.append(a)
        else:
            files += glob.glob(os.path.join(a, 'src', 'main', 'resources', 'assets', '*', 'textures', 'item', '**', '*.png'), recursive=True)
    root = os.path.dirname(os.path.dirname(HERE))
    new_base = {}; bad = 0; counts = {'PASS': 0, 'WARN': 0, 'FAIL': 0, 'OLD': 0, 'skipped': 0}
    if '--write-baseline' not in sys.argv:
        new_base = dict(base)
    for f in sorted(files):
        name = os.path.splitext(os.path.basename(f))[0]
        if only and name not in only:
            continue
        data = open(f, 'rb').read()
        try:
            m = metrics(*read_png(data))
        except Exception:
            m = None
        if not m:
            counts['skipped'] += 1
            continue
        key = os.path.relpath(os.path.abspath(f), root).replace('\\', '/')
        fail, warn = findings(m, prof)
        digest = hashlib.sha1(data).hexdigest()[:12]
        old = fail and base.get(key) == digest and not only
        state = 'OLD' if old else 'FAIL' if fail else 'WARN' if warn else 'PASS'
        counts[state] += 1
        if fail and '--write-baseline' in sys.argv:
            new_base[key] = digest
        if state == 'FAIL':
            bad += 1
        if state in ('FAIL', 'WARN') or '--all' in sys.argv:
            print(f'{state:4s} {key}')
            for line in fail:
                print('       FAIL: ' + line)
            for line in warn:
                print('       warn: ' + line)
    if '--write-baseline' in sys.argv:
        os.makedirs(os.path.dirname(base_path), exist_ok=True)
        with open(base_path, 'w', encoding='utf-8') as out:
            json.dump(dict(sorted(new_base.items())), out, indent=1)
        print(f'baseline written: {len(new_base)} sprites')
        bad = 0
    print('  '.join(f'{k} {v}' for k, v in counts.items()))
    print('VERDICT:', 'FAIL' if bad else 'OK')
    sys.exit(1 if bad else 0)


if __name__ == '__main__':
    main()
