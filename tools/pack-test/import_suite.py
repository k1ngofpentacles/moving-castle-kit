#!/usr/bin/env python3
"""Fill a test suite folder: copy its test sources in, and write its manifest of required mods.

A suite (see suites/README.md) is suite.json + src/main/java + src/main/resources. Tests are usually written somewhere
else (a working copy next to the mods they test); this script publishes a copy of them into the suite, checks the copy
for private details, and records which third-party mods the tests were last run against, so that someone else can
collect the same jars. No jar is ever copied into the suite.

Usage (from the kit folder):
  python -I tools/pack-test/import_suite.py SUITE --from DIR [--exclude Class[,Class]] [--deny WORD ...]
      Replace SUITE/src with DIR/src/main (java and resources). --exclude leaves test classes out (ones that need
      files the suite does not carry). Every copied text file is then scanned for private details: Windows and
      Unix home paths, e-mail addresses, and each --deny WORD (case-insensitive). Hits are listed and the exit code
      is 1; the copy stays, so fix the source and import again.
  python -I tools/pack-test/import_suite.py SUITE --manifest [--run-dir D]
      Rewrite the "mods" list of SUITE/suite.json from the last assembled run (D/assembled.json and D/mods; default
      runDirs.packTest): every loaded jar that is not one of the suite's modules, with mod id, name, version, file
      name and declared licence. "source" is filled from a launcher index next to the jars (modsDir/.index/*.pw.toml,
      as Prism Launcher and packwiz write it) when there is one. What you wrote by hand in an entry ("source",
      "licence", "optional", "note") is kept when the jar gives nothing better.
"""
import glob
import json
import os
import re
import shutil
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import assemble   # noqa: E402
import kitconfig  # noqa: E402

TEXT = ('.java', '.json', '.toml', '.md', '.txt', '.mcfunction', '.properties', '.cfg', '.snbt')
PRIVATE = [
    (re.compile(r'[A-Za-z]:[\\/]+Users[\\/]', re.I), 'a Windows home path'),
    (re.compile(r'(?<![\w.])/(?:home|Users)/[\w.-]+/'), 'a home path'),
    (re.compile(r'[\w.+-]+@[\w-]+\.[\w.-]+'), 'an e-mail address'),
]
ALLOWED_MAIL = ('noreply@', '@example.', '@Override', '@param')


def option(name):
    return sys.argv[sys.argv.index(name) + 1] if name in sys.argv else None


def options(name):
    return [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == name]


def import_sources(suite_dir, source, exclude, deny):
    src = os.path.join(source, 'src', 'main')
    if not os.path.isdir(os.path.join(src, 'java')):
        raise SystemExit(f'{source} has no src/main/java')
    dest = os.path.join(suite_dir, 'src', 'main')
    shutil.rmtree(os.path.join(suite_dir, 'src'), ignore_errors=True)
    skip = {name + '.java' for name in exclude}
    copied, left_out = 0, []
    for folder, _, names in os.walk(src):
        for name in names:
            if name in skip:
                left_out.append(name)
                continue
            target = os.path.join(dest, os.path.relpath(folder, src))
            os.makedirs(target, exist_ok=True)
            shutil.copy2(os.path.join(folder, name), target)
            copied += 1
    absent = sorted(skip - set(left_out))
    if absent:
        raise SystemExit('--exclude names no file: ' + ', '.join(absent))
    print(f'{copied} files copied to {dest}' + (f' ({len(left_out)} left out: {", ".join(sorted(left_out))})' if left_out else ''))
    hits = scan(dest, deny)
    for line in hits:
        print('  PRIVATE ' + line)
    if hits:
        raise SystemExit(f'{len(hits)} private details in the copy: fix them in {source} and import again')
    print('private-detail scan: clean')


def scan(root, deny):
    words = [(re.compile(re.escape(w), re.I), f'"{w}"') for w in deny]
    hits = []
    for folder, _, names in os.walk(root):
        for name in names:
            if not name.endswith(TEXT):
                continue
            path = os.path.join(folder, name)
            with open(path, encoding='utf-8', errors='replace') as f:
                for n, line in enumerate(f, 1):
                    for pattern, what in PRIVATE + words:
                        m = pattern.search(line)
                        if m and not any(a in m.group(0) or a in line[max(0, m.start() - 1):m.end() + 1] for a in ALLOWED_MAIL):
                            hits.append(f'{os.path.relpath(path, root)}:{n}: {what}: {m.group(0)}')
    return hits


def launcher_links(mods_dir):
    """file name -> project page, from a launcher's index of the mods folder (modsDir/.index/*.pw.toml)."""
    links = {}
    for path in glob.glob(os.path.join(mods_dir or '', '.index', '*.pw.toml')):
        text = open(path, encoding='utf-8', errors='replace').read()
        name = re.search(r"(?m)^filename\s*=\s*['\"](.*?)['\"]\s*$", text)
        cf = re.search(r'(?s)\[update\.curseforge\].*?project-id\s*=\s*(\d+)', text)
        mr = re.search(r"(?s)\[update\.modrinth\].*?mod-id\s*=\s*['\"]([^'\"]+)", text)
        if name and (cf or mr):
            links[name.group(1)] = (f'https://www.curseforge.com/projects/{cf.group(1)}' if cf
                                    else f'https://modrinth.com/mod/{mr.group(1)}')
    return links


def write_manifest(suite_dir, run_dir):
    file = os.path.join(suite_dir, 'suite.json')
    with open(file, encoding='utf-8') as f:
        suite = json.load(f)
    cfg = kitconfig.load(suite_dir, need_suite_sources=False)
    run_dir = run_dir or cfg['runDir']
    record = os.path.join(run_dir, 'assembled.json')
    if not os.path.exists(record):
        raise SystemExit(f'no {record}: run the suite once (run.py --suite ...), then write the manifest')
    with open(record, encoding='utf-8') as f:
        jars = json.load(f)['jars']
    links = launcher_links(cfg['modsDir'])
    module_ids = {m['modId'] for m in suite.get('modules', [])}
    old = {m.get('modId'): m for m in suite.get('mods', [])}
    mods = []
    for jar in jars:
        for info in assemble.mod_infos(os.path.join(run_dir, 'mods', jar)):
            if info['modId'] in module_ids:
                continue
            kept = old.get(info['modId'], {})
            entry = {'modId': info['modId'], 'name': info['name'], 'version': info['version'], 'file': info['file'],
                     'licence': info['licence'] or kept.get('licence', ''),
                     'source': links.get(jar) or kept.get('source') or info['url']}
            for key in ('optional', 'note'):
                if key in kept:
                    entry[key] = kept[key]
            mods.append(entry)
    mods.sort(key=lambda m: m['modId'])
    gone = sorted(set(old) - {m['modId'] for m in mods})
    suite['mods'] = mods
    text = json.dumps(suite, indent=2, ensure_ascii=False)
    # one mod per line: the list is long and is read as a table
    text = re.sub(r'\{\s*("modId":[^{}]*?)\s*\}', lambda m: '{' + re.sub(r'\s*\n\s*', ' ', m.group(1)) + '}', text)
    with open(file, 'w', encoding='utf-8', newline='\n') as f:
        f.write(text + '\n')
    without = [m['modId'] for m in mods if not m['source']]
    print(f'{len(mods)} mods written to {file}')
    if without:
        print('no source link (add "source" by hand; it is kept): ' + ', '.join(without))
    if gone:
        print('no longer loaded, removed: ' + ', '.join(gone))


def main():
    if len(sys.argv) < 2 or sys.argv[1].startswith('-'):
        raise SystemExit(__doc__)
    suite_dir = kitconfig.resolve(sys.argv[1])
    if not os.path.exists(os.path.join(suite_dir, 'suite.json')):
        raise SystemExit(f'no suite.json in {suite_dir}')
    if '--manifest' in sys.argv:
        write_manifest(suite_dir, os.path.abspath(option('--run-dir')) if option('--run-dir') else '')
    elif option('--from'):
        exclude = [c.strip() for c in (option('--exclude') or '').split(',') if c.strip()]
        import_sources(suite_dir, os.path.abspath(option('--from')), exclude, options('--deny'))
    else:
        raise SystemExit(__doc__)


if __name__ == '__main__':
    main()
