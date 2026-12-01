#!/usr/bin/env python3
"""Render harness: play a scene script in a real game client and collect the screenshots.

  python -I tools/render-harness/run.py SCENES.json [--run-dir PATH] [--from-pack] [--keep-mods] [--module-root PATH]
                                        [--extra ID[,ID]] [--no-daemon]

  --run-dir     the client's game directory (default: runDirs.renderHarness in workspace.config.json).
  --from-pack   use the jars installed in modsDir instead of your workspace builds.
  --keep-mods   reuse <run dir>/mods as it is.
  --module-root a module built somewhere else (PATH/build/libs), see tools/pack-test/assemble.py (repeatable).
  --extra       more mod ids to load from modsDir, with their dependencies.

1. tools/pack-test/assemble.py --client fills <run dir>/mods (your newest builds plus every mod they depend on from
   modsDir, client side included; with no modsDir only your own jars load).
2. Gradle's runClient opens a game window (960x540), the harness mod creates a fresh superflat world, plays every
   scene and screenshots it into <run dir>/screenshots/<scene>.png, then quits by itself.
3. This script prints the harness log lines, ERROR lines that mention your mods, and the screenshot paths.

Which mods' errors are reported: renderHarness.reportMods in workspace.config.json (mod ids), else the mods under test.
It opens a window on the desktop for a minute or two (the first run longer: it downloads the game assets). Run one
harness window at a time.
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
PACKTEST = os.path.join(os.path.dirname(HERE), 'pack-test')
sys.path.insert(0, PACKTEST)
import kitconfig  # noqa: E402

TIMEOUT = 900
OPTIONS = """onboardAccessibility:false
tutorialStep:none
skipMultiplayerWarning:true
joinedFirstServer:true
pauseOnLostFocus:false
renderDistance:4
simulationDistance:5
guiScale:2
narrator:0
soundCategory_master:0.0
"""


def option(name):
    return sys.argv[sys.argv.index(name) + 1] if name in sys.argv else None


def main():
    if len(sys.argv) < 2 or not sys.argv[1].endswith('.json'):
        raise SystemExit(__doc__)
    cfg = kitconfig.load()
    run = os.path.abspath(option('--run-dir') or cfg['renderRunDir'] or '')
    if not option('--run-dir') and not cfg['renderRunDir']:
        raise SystemExit('no run dir: pass --run-dir or set runDirs.renderHarness in workspace.config.json')
    scenes = os.path.abspath(sys.argv[1])
    os.makedirs(run, exist_ok=True)
    if '--keep-mods' not in sys.argv:
        args = ['--client', '--run-dir', run]
        for i, a in enumerate(sys.argv):
            if a == '--module-root':
                args += ['--module-root', os.path.abspath(sys.argv[i + 1])]
            if a == '--extra':
                args += ['--extra', sys.argv[i + 1]]
        if '--from-pack' in sys.argv:
            args.append('--from-pack')
        done = subprocess.run([sys.executable, '-I', os.path.join(PACKTEST, 'assemble.py'), *args])
        if done.returncode:
            print('could not assemble the mods; see above')
            sys.exit(1)
    assembled = {}
    if os.path.exists(os.path.join(run, 'assembled.json')):
        assembled = json.load(open(os.path.join(run, 'assembled.json'), encoding='utf-8'))
    report_ids = [m.lower() for m in (cfg['renderHarness']['reportMods'] or assembled.get('ours', []))] + ['renderharness']

    options = os.path.join(run, 'options.txt')
    if not os.path.exists(options):
        with open(options, 'w') as f:
            f.write(OPTIONS)
    shutil.rmtree(os.path.join(run, 'saves', 'harness'), ignore_errors=True)
    shots = os.path.join(run, 'screenshots')
    shutil.rmtree(shots, ignore_errors=True)
    try:
        os.remove(os.path.join(run, 'logs', 'latest.log'))   # never read a previous run's log as this one's
    except FileNotFoundError:
        pass

    console = os.path.join(run, 'console.log')
    gradlew = os.path.join(HERE, 'gradlew.bat' if os.name == 'nt' else 'gradlew')
    gradle_args = ['runClient', '--console=plain', f'-Pscenes={scenes}', '-Prenderharness.rundir=' + run,
                   '-Prenderharness.builddir=' + os.path.join(run, 'gradle-build'),
                   '--project-cache-dir', os.path.join(run, 'gradle-cache')]
    if '--no-daemon' in sys.argv:
        gradle_args.append('--no-daemon')
    print('starting the client (a window opens for a minute or two)...', flush=True)
    with open(console, 'w', encoding='utf-8', errors='replace') as out:
        try:
            code = subprocess.run([gradlew, *gradle_args], cwd=HERE, stdout=out, stderr=subprocess.STDOUT,
                                  timeout=TIMEOUT).returncode
        except subprocess.TimeoutExpired:
            code = None
    console_text = open(console, encoding='utf-8', errors='replace').read()
    if 'BUILD FAILED' in console_text and not os.path.exists(os.path.join(run, 'logs', 'latest.log')):
        print('\n'.join(l for l in console_text.splitlines() if 'error:' in l or 'FAILED' in l or 'What went wrong' in l))
        sys.exit(1)
    log_path = os.path.join(run, 'logs', 'latest.log')
    log = open(log_path, encoding='utf-8', errors='replace').read() if os.path.exists(log_path) else console_text

    for line in log.splitlines():
        if 'Render harness:' in line:
            print('  ' + line.split('Render harness:', 1)[1].strip())
    mine = [l for l in log.splitlines() if re.search(r'/(ERROR|FATAL)\]', l) and any(o in l.lower() for o in report_ids)]
    if mine:
        print('\n== ERRORS FROM YOUR MODS')
        for l in mine[:40]:
            print('  ' + l)
    # screenshots/ is wiped by the next run: keep this run's files per scene file.
    if glob.glob(os.path.join(shots, '*')):
        kept = os.path.join(run, 'kept', os.path.splitext(os.path.basename(scenes))[0])
        shutil.rmtree(kept, ignore_errors=True)
        shutil.copytree(shots, kept)
        print(f'\nkept until this scene file runs again: {kept}')
    files = sorted(f for f in glob.glob(os.path.join(shots, '*.png')) if not f.endswith('_strip.png'))
    print(f'\n{len(files)} screenshots:')
    for f in files:
        print('  ' + f)
    motion = sorted(glob.glob(os.path.join(shots, '*.gif')) + glob.glob(os.path.join(shots, '*_strip.png')))
    if motion:
        print(f'\n{len(motion)} recording files (read the _strip.png; the .gif is for a person):')
        for f in motion:
            print('  ' + f)
    for f in sorted(glob.glob(os.path.join(shots, '*_sounds.json'))):
        scene_name = os.path.basename(f)[:-len('_sounds.json')]
        data = json.load(open(f, encoding='utf-8'))
        print(f'\n{scene_name}: {len(data["sounds"])} sounds, {len(data["markers"])} markers ({os.path.basename(f)})')
        for s in data.get('sync', []):
            line = f'SYNC {scene_name} {s["marker"]}~{s["sound"]}: {"PASS" if s["pass"] else "FAIL"} offsets {s["offsets"]}'
            if not s['pass']:
                line += (f' (markers {s["markers"]}, max |offset| {s["max_abs_offset"]}, unmatched markers '
                         f'{s["unmatched_markers"]}, unmatched sounds {s["unmatched_sounds"]})')
            print(line)
    if code is None:
        print('TIMEOUT')
    sys.exit(0 if files and code is not None else 1)


if __name__ == '__main__':
    main()
