#!/usr/bin/env python3
"""Reference harness: play a scene script in a Forge 1.7.10 client with the ORIGINAL mod jars you supply loaded, and
collect the screenshots, as reference shots for a port (compare them with tools/render-harness).

  python -I tools/reference-harness/run.py SCENES.json [--run-dir PATH] [--with PREFIX ...] [--no-daemon]

  --run-dir  the harness's working folder (default: runDirs.referenceHarness in workspace.config.json). The game
             directory is <run dir>/obfuscated, the jars are copied to <run dir>/mods.
  --with     one more jar to load, by file-name prefix (repeatable), on top of referenceHarness.load.

1. Copies the jars named by referenceHarness.load (file-name prefixes) and --with from referenceHarness.jarsDir
   (default reference/jars/legacy-1.7.10) into <run dir>/mods. Gradle adds referenceHarness.mavenMods (Maven
   coordinates, default none) and the reobfuscated harness mod. With nothing configured it runs vanilla Forge 1.7.10.
2. Gradle's runObfClient opens a game window (960x540), the harness mod creates a fresh superflat world, plays every
   scene and screenshots it into <run dir>/obfuscated/screenshots/<scene>.png (a scene with a "record" key also gets
   <scene>.gif, <scene>_strip.png and <scene>_frames/), then quits by itself.
3. Prints the harness log lines, ERROR lines that mention the loaded mods, and the screenshot paths.

It opens a window on the desktop for a minute or two (the first run longer: it downloads and decompiles 1.7.10). Run
one harness window at a time. The screenshots show other people's mods: local comparison material only, never
commit or publish them.
"""
import glob
import json
import os
import re
import shutil
import subprocess
import sys

sys.dont_write_bytecode = True   # before importing kitconfig: no __pycache__ in the kit
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(HERE), 'pack-test'))
import kitconfig  # noqa: E402

TIMEOUT = 1800
DEFAULT_JARS_DIR = 'reference/jars/legacy-1.7.10'
OPTIONS = """pauseOnLostFocus:false
renderDistance:4
guiScale:2
fancyGraphics:true
snooperEnabled:false
soundCategory_master:0.0
lang:en_US
"""


def option(name):
    return sys.argv[sys.argv.index(name) + 1] if name in sys.argv and sys.argv.index(name) + 1 < len(sys.argv) else None


def settings():
    """The referenceHarness section of workspace.config.json (or the example file) with defaults, and the run dir."""
    raw = {}
    for name in ('workspace.config.json', 'workspace.config.example.json'):
        path = os.path.join(kitconfig.KIT, name)
        if os.path.exists(path):
            with open(path, encoding='utf-8') as f:
                raw = json.load(f)
            break
    section = {'jarsDir': DEFAULT_JARS_DIR, 'load': [], 'mavenMods': [], 'mavenRepos': []}
    section.update(raw.get('referenceHarness', {}))
    section['jarsDir'] = kitconfig.resolve(section['jarsDir'] or DEFAULT_JARS_DIR)
    section['runDir'] = kitconfig.resolve(raw.get('runDirs', {}).get('referenceHarness', ''))
    return section


def java8_home():
    """A Java 8 JDK unpacked under <Gradle home>/jdks (see README.md), else None and foojay provisions one."""
    if os.environ.get('JAVA8_HOME'):
        return os.environ['JAVA8_HOME']
    home = os.environ.get('GRADLE_USER_HOME') or os.path.join(os.path.expanduser('~'), '.gradle')
    found = sorted(glob.glob(os.path.join(home, 'jdks', 'jdk8u*')))
    return found[-1] if found else None


def print_sync(shots):
    """One line per "sync" check in a scene's <name>_sounds.json; informational, never changes the exit code."""
    for path in sorted(glob.glob(os.path.join(shots, '*_sounds.json'))):
        scene = os.path.basename(path)[:-len('_sounds.json')]
        try:
            with open(path, encoding='utf-8') as f:
                data = json.load(f)
        except (OSError, ValueError) as e:
            print(f'SYNC {scene}: unreadable {path}: {e}')
            continue
        for c in data.get('sync', []):
            head = f"SYNC {scene} {c['marker']}~{c['sound']}:"
            if c['status'] == 'NO MARKERS':
                print(f'{head} NO MARKERS')
            else:
                print(f"{head} {c['status']} offsets {c['offsets']} (max {c['max_abs_offset']}, tolerance "
                      f"{c['tolerance']}, unmatched markers {c['unmatched_markers']}, unmatched sounds "
                      f"{c['unmatched_sounds']})")


def main():
    args = sys.argv[1:]
    if not args or not args[0].endswith('.json'):
        raise SystemExit(__doc__)
    cfg = settings()
    run = option('--run-dir') or cfg['runDir']
    if not run:
        raise SystemExit('no run dir: pass --run-dir or set runDirs.referenceHarness in workspace.config.json')
    run = os.path.abspath(run)
    scenes = os.path.abspath(args[0])
    extra = [args[i + 1] for i, a in enumerate(args) if a == '--with' and i + 1 < len(args)]
    prefixes = list(cfg['load']) + extra

    mods = os.path.join(run, 'mods')
    shutil.rmtree(mods, ignore_errors=True)
    os.makedirs(mods)
    jars = []
    for prefix in prefixes:
        hits = [f for f in os.listdir(cfg['jarsDir']) if f.startswith(prefix) and f.endswith('.jar')] \
            if os.path.isdir(cfg['jarsDir']) else []
        if not hits:
            raise SystemExit(f'no jar starting with {prefix!r} in {cfg["jarsDir"]} (referenceHarness.jarsDir)')
        jars += [h for h in hits if h not in jars]
    for jar in jars:
        shutil.copy2(os.path.join(cfg['jarsDir'], jar), mods)

    game = os.path.join(run, 'obfuscated')   # RetroFuturaGradle's obfuscated-client game directory
    os.makedirs(game, exist_ok=True)
    options = os.path.join(game, 'options.txt')
    if not os.path.exists(options):
        with open(options, 'w') as f:
            f.write(OPTIONS)
    shutil.rmtree(os.path.join(game, 'saves', 'harness'), ignore_errors=True)
    shots = os.path.join(game, 'screenshots')
    shutil.rmtree(shots, ignore_errors=True)
    for log in ('latest.log', 'fml-client-latest.log'):
        try:
            os.remove(os.path.join(game, 'logs', log))   # never read a previous run's log as this one's
        except FileNotFoundError:
            pass

    env = dict(os.environ)
    jdk = java8_home()
    if jdk:
        env['JAVA8_HOME'] = jdk
    console = os.path.join(run, 'console.log')
    gradlew = os.path.join(HERE, 'gradlew.bat' if os.name == 'nt' else 'gradlew')
    gradle_args = ['runObfClient', '--console=plain', f'-Pscenes={scenes}', '-Pharness.rundir=' + run,
                   '-Pharness.builddir=' + os.path.join(run, 'gradle-build'),
                   '--project-cache-dir', os.path.join(run, 'gradle-cache')]
    if cfg['mavenMods']:
        gradle_args.append('-Pharness.mavenMods=' + ','.join(cfg['mavenMods']))
    if cfg['mavenRepos']:
        gradle_args.append('-Pharness.mavenRepos=' + ','.join(cfg['mavenRepos']))
    if '--no-daemon' in sys.argv:
        gradle_args.append('--no-daemon')
    print(f'mods: {", ".join(jars) or "(none)"}' + (f' + Maven: {", ".join(cfg["mavenMods"])}' if cfg['mavenMods'] else '')
          + ' + referenceharness')
    print('starting the 1.7.10 client (a window opens for a minute or two)...', flush=True)
    with open(console, 'w', encoding='utf-8', errors='replace') as out:
        try:
            code = subprocess.run([gradlew, *gradle_args], cwd=HERE, stdout=out, stderr=subprocess.STDOUT,
                                  timeout=TIMEOUT, env=env).returncode
        except subprocess.TimeoutExpired:
            code = None
    with open(console, encoding='utf-8', errors='replace') as f:
        console_text = f.read()
    log_path = os.path.join(game, 'logs', 'fml-client-latest.log')
    if 'BUILD FAILED' in console_text and not os.path.exists(log_path):
        print('\n'.join(l for l in console_text.splitlines() if 'error:' in l or 'FAILED' in l or 'wrong' in l))
        sys.exit(1)
    if os.path.exists(log_path):
        with open(log_path, encoding='utf-8', errors='replace') as f:
            log = f.read()
    else:
        log = console_text

    for line in log.splitlines():
        if 'Reference harness:' in line:
            print('  ' + line.split('Reference harness:', 1)[1].strip())
    # ERROR lines that mention a loaded jar (its file-name prefix, lower case) or the harness itself.
    names = [re.sub(r'[^a-z0-9]', '', p.lower()) for p in prefixes] + ['referenceharness']
    errors = [l for l in log.splitlines() if re.search(r'\[(ERROR|FATAL)\]', l)
              and any(n and n in re.sub(r'[^a-z0-9]', '', l.lower()) for n in names)]
    if errors:
        print('\n== ERRORS FROM THE LOADED MODS')
        for l in errors[:40]:
            print('  ' + l)
    # screenshots/ is wiped by the next run, whoever starts it: keep this run's files per scene file. Only a re-run of
    # the same scene file replaces them.
    if glob.glob(os.path.join(shots, '*')):
        kept = os.path.join(game, 'kept', os.path.splitext(os.path.basename(scenes))[0])
        shutil.rmtree(kept, ignore_errors=True)
        shutil.copytree(shots, kept)
        print(f'\nkept until this scene file runs again: {kept}')
    files = sorted(glob.glob(os.path.join(shots, '*.png')) + glob.glob(os.path.join(shots, '*.gif')))
    print(f'\n{len(files)} files (agents: read the *_strip.png contact sheets; the *.gif is for a person):')
    for f in files:
        print('  ' + f)
    print_sync(shots)
    if code is None:
        print('TIMEOUT')
    sys.exit(0 if files and code is not None else 1)


if __name__ == '__main__':
    main()
