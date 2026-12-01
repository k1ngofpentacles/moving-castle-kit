#!/usr/bin/env python3
"""Fill <run dir>/mods with the jars the pack test needs.

Your own mods come from each module's build/libs (the newest jar), so a build can be tested before it is installed.
Everything else comes from `modsDir` in workspace.config.json, limited to the dependency closure of your mods: every
mod they require, what those require, and so on, plus the optional dependencies that folder actually has installed.
Client-only dependencies are skipped (this is a server). With no `modsDir` (a new user has no game instance yet) only
your own jars load, and a mod that needs another mod stops with a message naming it.

Settings are in the `packTest` section of workspace.config.json (modules, extraMods, skipMods, namespaces).

With a test suite (--suite DIR, or packTest.suite in the config; see suites/README.md) the modules, the extra mods and
the names, versions and sources of the mods it needs come from DIR/suite.json. A suite's module is taken from its
build/libs under packTest.modulesDir when it is built there, else from modsDir (a release jar).

Usage (from the kit folder):  python -I tools/pack-test/assemble.py [--from-pack] [--client] [--dest DIR]
  --suite DIR  use that suite (overrides packTest.suite).
  --check      with a suite: list every mod it names as ok, optional or MISSING (with version, licence and where to
               get it), and exit 1 when one is missing. Copies nothing.
  --from-pack  test the jars currently installed in modsDir instead of the workspace builds.
  --client     also follow client-side dependencies (a client harness).
  --dest DIR   fill DIR instead of <run dir>/mods.
  --run-dir D  fill D/mods (default: runDirs.packTest of the config; --dest wins if both are given).
  --module-root PATH  take that module's jar from PATH/build/libs, not mods/<module> (repeatable; the folder name of
               PATH must equal the module's or start with "<module>-", e.g. my-mod-b for my-mod).
  --extra ID[,ID]  more mod ids to load from modsDir for this run, with their dependencies.

Writes <run dir>/assembled.json: the mod ids under test and the jars chosen (run.py reads it).
"""
import glob
import io
import json
import os
import re
import shutil
import sys
import tomllib
import zipfile

sys.dont_write_bytecode = True   # before importing kitconfig: no __pycache__ in the kit
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import kitconfig  # noqa: E402

BUILTIN = {'minecraft', 'neoforge', 'java'}


def mods_toml(path):
    """Return the parsed neoforge.mods.toml of a jar (a path or an open file), or None."""
    try:
        with zipfile.ZipFile(path) as z:
            raw = z.read('META-INF/neoforge.mods.toml').decode('utf-8', 'replace')
    except (KeyError, zipfile.BadZipFile, OSError):
        return None
    return parse_toml(raw)


def nested_tomls(path):
    """Parsed mods.toml of every jar-in-jar (META-INF/jarjar/*.jar) inside a jar."""
    out = []
    try:
        with zipfile.ZipFile(path) as z:
            for name in z.namelist():
                if name.startswith('META-INF/jarjar/') and name.endswith('.jar'):
                    with z.open(name) as inner:
                        toml = mods_toml(io.BytesIO(inner.read()))
                    if toml:
                        out.append(toml)
    except (zipfile.BadZipFile, OSError):
        pass
    return out


def parse_toml(raw):
    # Jars carry ${file.jarVersion} placeholders and occasionally sloppy TOML; placeholders are harmless strings.
    try:
        return tomllib.loads(raw)
    except tomllib.TOMLDecodeError:
        raw = re.sub(r'(?m)^\s*#.*$', '', raw)
        try:
            return tomllib.loads(raw)
        except tomllib.TOMLDecodeError:
            return None


def index(paths):
    """mod id -> (jar path, {dep id: (type, side)}) for every mod each jar declares, including mods it bundles as
    jar-in-jar (those map to the outer jar, which carries them)."""
    out = {}
    for path in paths:
        own = mods_toml(path)
        for toml in ([own] if own else []) + nested_tomls(path):
            add(out, path, toml)
    return out


def add(out, path, toml):
    """Record each mod a mods.toml declares, with its dependencies, under the jar that carries it."""
    deps_table = toml.get('dependencies', {})
    for mod in toml.get('mods', []):
        mid = mod.get('modId')
        if not mid:
            continue
        deps = {}
        for d in deps_table.get(mid, []):
            dtype = str(d.get('type', 'required' if d.get('mandatory', False) else 'optional')).lower()
            deps[d.get('modId')] = (dtype, str(d.get('side', 'BOTH')).upper())
        out.setdefault(mid, (path, deps))


def option(name):
    return sys.argv[sys.argv.index(name) + 1] if name in sys.argv else None


def module_roots(modules):
    """--module-root PATH (repeatable): PATH replaces the module whose folder name its own folder name equals or starts
    with ("<module>-"); every other module stays under mods/."""
    roots = {}
    for i, a in enumerate(sys.argv):
        if a == '--module-root':
            path = os.path.abspath(sys.argv[i + 1])
            name = os.path.basename(path.rstrip('/\\'))
            match = [m for m in modules if name == m or name.startswith(m + '-')]
            if not match:
                raise SystemExit(f'--module-root {path}: its folder name must equal or start with one of {sorted(modules)}')
            roots[match[0]] = path
    return roots


def newest_jar(root):
    jars = [j for j in glob.glob(os.path.join(root, 'build', 'libs', '*.jar'))
            if not j.endswith(('-sources.jar', '-javadoc.jar'))]
    return max(jars, key=os.path.getmtime) if jars else None


def modules_to_test(cfg):
    """The module folder names: the config list, or every folder under mods/ that has a built jar."""
    listed = cfg['packTest']['modules']
    if listed:
        return list(listed)
    root = cfg['modsRoot']
    if not os.path.isdir(root):
        return []
    return sorted(n for n in os.listdir(root) if newest_jar(os.path.join(root, n)))


def module_mod_id(root, jar):
    """The mod id of a module: mod_id in its gradle.properties, else the first mod its newest jar declares."""
    props = os.path.join(root, 'gradle.properties')
    if os.path.exists(props):
        m = re.search(r'(?m)^\s*mod_id\s*=\s*(\S+)', open(props, encoding='utf-8').read())
        if m:
            return m.group(1)
    toml = mods_toml(jar) if jar else None
    if toml and toml.get('mods'):
        return toml['mods'][0].get('modId')
    return None


def jar_version(path, declared):
    """A mod's version: the declared one, or the jar manifest's Implementation-Version when the mods.toml only holds
    the ${file.jarVersion} placeholder."""
    if declared and '${' not in str(declared):
        return str(declared)
    try:
        with zipfile.ZipFile(path) as z:
            m = re.search(r'(?m)^Implementation-Version:\s*(\S+)', z.read('META-INF/MANIFEST.MF').decode('utf-8', 'replace'))
            return m.group(1) if m else ''
    except (KeyError, zipfile.BadZipFile, OSError):
        return ''


def mod_infos(path):
    """[{modId, name, version, licence, url, file}] for the mods a jar declares itself (not its jar-in-jar)."""
    toml = mods_toml(path)
    if not toml:
        return []
    return [{'modId': m.get('modId'), 'name': m.get('displayName', m.get('modId')),
             'version': jar_version(path, m.get('version')), 'licence': str(toml.get('license', '')).strip(),
             'url': m.get('displayURL', ''), 'file': os.path.basename(path)}
            for m in toml.get('mods', []) if m.get('modId')]


def module_source(m):
    """Where a suite module comes from: its release page and its repository, as far as the suite names them."""
    release = f'put the release jar from {m["release"]} in modsDir' if m.get('release') else 'put its release jar in modsDir'
    return f'{release}, or build it from {m.get("repo") or m.get("note") or "its repository"}'


def describe(mid, suite):
    """One line naming a missing mod, with what the suite's manifest knows about it."""
    for m in (suite or {}).get('mods', []):
        if m.get('modId') == mid:
            return (f'  {mid}: {m.get("name", mid)} {m.get("version", "")} (file {m.get("file", "?")}; licence '
                    f'{m.get("licence") or "not stated"}); get it from {m.get("source") or "its author (no link recorded)"}')
    for m in (suite or {}).get('modules', []):
        if m.get('modId') == mid:
            return f'  {mid}: module {m["name"]} {m.get("version", "")}; {module_source(m)}'
    return f'  {mid}: not in the suite manifest (a dependency of another mod)'


def check(cfg, suite, installed):
    """--check: list every mod the suite names against modsDir and the module folders; exit 1 when one is missing."""
    if not suite:
        raise SystemExit('--check needs a suite (run.py --suite DIR, or packTest.suite in workspace.config.json)')
    print(f'suite {suite["name"] or suite["dir"]}; modsDir: {cfg["modsDir"] or "not set"}; modules in: {cfg["modsRoot"]}')
    bad = 0
    for m in suite['modules']:
        jar = newest_jar(os.path.join(cfg['modsRoot'], m['name']))
        where = ('built: ' + os.path.basename(jar)) if jar else ('installed: ' + os.path.basename(installed[m['modId']][0])) \
            if m['modId'] in installed else None
        if not where and not m.get('optional'):
            bad += 1
        if jar or m['modId'] in installed:
            have = next((i['version'] for i in mod_infos(jar or installed[m['modId']][0]) if i['modId'] == m['modId']), '')
            # a module's jar version may carry a prefix (2.0.3-thaumaturge.0.2.12 for 0.2.12)
            if m.get('version') and have and not have.endswith(m['version']):
                where += f'   (suite written for {m["version"]}: a newer or older jar may not compile with it)'
        print(f'  {"ok     " if where else "optional" if m.get("optional") else "MISSING"} module {m["name"]} ({m["modId"]}): '
              + (where or f'{m.get("version", "")}; {module_source(m)}'))
    for m in suite['mods']:
        mid = m.get('modId')
        if mid in installed:
            have = next((i['version'] for i in mod_infos(installed[mid][0]) if i['modId'] == mid), '')
            note = '' if not m.get('version') or have == m['version'] else f'   (manifest version {m["version"]}: tested with that one)'
            print(f'  ok      {mid} {have}{note}')
        elif m.get('optional'):
            print(f'  optional {mid}: absent (tests that need it are skipped or left out)')
        else:
            bad += 1
            print('  MISSING' + describe(mid, suite)[1:])
    print(f'\n{bad} missing' if bad else '\nall present')
    sys.exit(1 if bad else 0)


def extract_jar_in_jar(suite, run_dir, run_mods):
    """Suite jarInJar rules: copy jars nested inside an assembled jar to <run dir>/compile-libs, where the test compile
    finds them (for tests that call a library a mod bundles). Nothing is added to the server: it loads them itself."""
    import fnmatch
    libs = os.path.join(run_dir, 'compile-libs')
    shutil.rmtree(libs, ignore_errors=True)
    os.makedirs(libs)
    for rule in (suite or {}).get('jarInJar', []):
        for outer in glob.glob(os.path.join(run_mods, rule['jar'])):
            with zipfile.ZipFile(outer) as z:
                for name in z.namelist():
                    if fnmatch.fnmatch(name, rule['entry']):
                        with open(os.path.join(libs, os.path.basename(name)), 'wb') as f:
                            f.write(z.read(name))


def main():
    cfg = kitconfig.load(option('--suite'), need_suite_sources='--check' not in sys.argv)
    suite = cfg['suite']
    settings = cfg['packTest']
    from_pack = '--from-pack' in sys.argv
    client = '--client' in sys.argv
    run_dir = os.path.abspath(option('--run-dir')) if option('--run-dir') else cfg['runDir']
    if not run_dir and not option('--dest'):
        raise SystemExit('no run dir: pass --run-dir or set runDirs.packTest in workspace.config.json')
    run_mods = os.path.abspath(option('--dest')) if option('--dest') else os.path.join(run_dir, 'mods')

    mods_dir = cfg['modsDir']
    if mods_dir and not os.path.isdir(mods_dir):
        print(f'note: modsDir {mods_dir} does not exist; only your own jars will load')
        mods_dir = ''
    installed = index(glob.glob(os.path.join(mods_dir, '*.jar'))) if mods_dir else {}   # .disabled jars are skipped, as the game skips them

    if '--check' in sys.argv:
        check(cfg, suite, installed)
    modules = modules_to_test(cfg)
    if not modules:
        raise SystemExit('no module to test: list folders under mods/ in packTest.modules, or build one (jar in build/libs)')
    roots = module_roots(modules)
    suite_modules = {m['name']: m for m in (suite or {}).get('modules', [])}
    ours = {}   # mod id -> jar
    absent_modules = []
    for module in list(modules):
        root = roots.get(module) or os.path.join(cfg['modsRoot'], module)
        jar = newest_jar(root)
        mid = suite_modules.get(module, {}).get('modId') or module_mod_id(root, jar)
        if not mid:
            raise SystemExit(f'cannot tell the mod id of {root}: set mod_id in its gradle.properties or build it')
        # A suite's module may be built here (modulesDir/<name>/build/libs) or installed as a release jar in modsDir.
        if from_pack or (suite and not jar):
            if mid in installed:
                ours[mid] = installed[mid][0]
            elif suite_modules.get(module, {}).get('optional'):
                modules.remove(module)
            elif suite:
                absent_modules.append(mid)
            else:
                raise SystemExit(f'{mid} is not installed in modsDir ({mods_dir or "not set"})')
        else:
            if not jar:
                raise SystemExit(f'no jar in {root}/build/libs: build it first')
            ours[mid] = jar
    if absent_modules:
        raise SystemExit('modules under test not found (neither built under ' + cfg['modsRoot'] + ' nor installed in modsDir '
                         + (mods_dir or '(not set)') + '):\n' + '\n'.join(describe(m, suite) for m in absent_modules))
    ours_index = index(ours.values())

    extra = list(settings['extraMods']) + [m.strip() for m in (option('--extra') or '').split(',') if m.strip()]
    absent = [m for m in extra if m not in installed]
    if absent:
        raise SystemExit('mods not found in modsDir (' + (mods_dir or 'not set') + '):\n'
                         + '\n'.join(describe(m, suite) for m in absent))
    skip = set(settings['skipMods'])

    # Walk the dependency closure.
    chosen, missing, todo = {}, [], list(ours) + extra
    while todo:
        mid = todo.pop()
        if mid in chosen or mid in BUILTIN or mid in skip:
            continue
        entry = ours_index.get(mid) if mid in ours else installed.get(mid)
        if entry is None:
            missing.append(mid)
            continue
        chosen[mid] = entry[0]
        for dep, (dtype, side) in entry[1].items():
            if (side == 'CLIENT' and not client) or dep in BUILTIN or dep in skip:
                continue
            if dtype == 'required' or (dtype == 'optional' and dep in installed):
                todo.append(dep)

    if missing:
        raise SystemExit('required mods not found:\n' + '\n'.join(describe(m, suite) for m in sorted(missing)) + '\n'
                         + ('Put their jars in modsDir (workspace.config.json), or list client-only ones in packTest.skipMods.'
                            if mods_dir else 'modsDir is empty: set it (or gameInstanceDir) to a mods folder that has them.')
                         + (' The full list: python -I tools/pack-test/assemble.py --check' if suite else ''))

    shutil.rmtree(run_mods, ignore_errors=True)
    os.makedirs(run_mods)
    jars = sorted(set(chosen.values()))
    for jar in jars:
        shutil.copy2(jar, run_mods)
    os.makedirs(os.path.dirname(run_mods), exist_ok=True)
    namespaces = settings['namespaces'] or sorted(ours)
    with open(os.path.join(os.path.dirname(run_mods), 'assembled.json'), 'w', encoding='utf-8') as f:
        json.dump({'ours': sorted(ours), 'namespaces': namespaces, 'jars': [os.path.basename(j) for j in jars],
                   'modules': modules, 'suite': suite['dir'] if suite else ''}, f, indent=1)
    if not option('--dest'):
        extract_jar_in_jar(suite, run_dir, run_mods)
    print(f'{len(jars)} jars in {run_mods} (your mods: {"modsDir" if from_pack else "module builds, else modsDir"}):')
    for jar in jars:
        print('  ' + os.path.basename(jar))


if __name__ == '__main__':
    main()
