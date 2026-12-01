#!/usr/bin/env python3
"""Run the headless pack test and summarise it.

  python -I tools/pack-test/run.py [--from-pack] [--keep-mods] [--batch PREFIX[,PREFIX...] [--no-static]]
                                   [--module-root PATH] [--run-dir PATH] [--no-daemon] [--no-rerun]

  --batch       run only GameTests whose batch name starts with a prefix, plus the static datapack check
                (datapack_references: a few seconds) unless --no-static. Unselected tests are pruned before the server
                builds its batches (PackFilter.java); a filtered run does not rewrite results.json.
  --run-dir     the server's game directory (default: runDirs.packTest in workspace.config.json).
  --module-root a module built somewhere else (PATH/build/libs), see assemble.py.
  --from-pack   test the jars installed in modsDir instead of the workspace builds.
  --keep-mods   test <run dir>/mods as it is (for example with a jar swapped in by hand).
  --qa          QA quests (tools/qa-quests): before the server starts, write the chapters and the qa_staging datapack
                into the run dir's world, so the server parses every staging function; the qa_ GameTests check every
                spec; after a full run, regenerate the chapters with this run's results if gameInstanceDir is set.
  --suite DIR   run a test suite (DIR/suite.json + DIR/src) in place of the sample tests: its modules, its manifest of
                required mods and its settings (default: packTest.suite of the config). See suites/README.md.
  --check-mods  with a suite: list every mod it needs against modsDir and the module folders, and stop (exit 1 when
                one is missing). Nothing is assembled or run.
  --no-daemon   run Gradle without its daemon.
  --no-rerun    do not re-run failed GameTests alone. By default up to 12 failed tests of a run are run again by
                themselves, once: one that then passes is reported FLAKY (<run dir>/flaky.log) and does not fail the run.

1. assemble.py fills <run dir>/mods (your newest builds, plus the mods they depend on from modsDir) and writes
   <run dir>/assembled.json.
2. Gradle's runGameTestServer starts a NeoForge GameTest server: no window, no player, no EULA. It constructs every
   mod, creates a world (loading all datapacks and registries) and runs the packtest GameTests (PackChecks).
3. This script prints PackChecks' report (<run dir>/packtest-report.txt) and every ERROR/FATAL line from the server log
   that mentions your mods, then exits 0 only if the server ran the tests and nothing of yours failed.
"""
import json
import os
import re
import subprocess
import sys

sys.dont_write_bytecode = True   # before importing kitconfig: no __pycache__ in the kit
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import kitconfig  # noqa: E402

TIMEOUT = 900   # seconds
FLAKY = set()   # tests that failed in the full run and passed alone (not failures in results.json)


def option(name):
    """The value after --name in argv, or None."""
    return sys.argv[sys.argv.index(name) + 1] if name in sys.argv else None


def main():
    if '--help' in sys.argv or '-h' in sys.argv:
        print(__doc__)
        return
    global TIMEOUT
    cfg = kitconfig.load(option('--suite'), need_suite_sources='--check-mods' not in sys.argv)
    suite = cfg['suite']
    if suite and suite['timeoutSeconds']:
        TIMEOUT = int(suite['timeoutSeconds'])
    if '--check-mods' in sys.argv:   # list the suite's mods against modsDir and the module folders, then stop
        sys.exit(subprocess.run([sys.executable, '-I', os.path.join(HERE, 'assemble.py'), '--check']
                                + (['--suite', suite['dir']] if suite else [])).returncode)
    batch = option('--batch')
    run = os.path.abspath(option('--run-dir') or cfg['runDir'] or '')
    if not option('--run-dir') and not cfg['runDir']:
        raise SystemExit('no run dir: pass --run-dir or set runDirs.packTest in workspace.config.json')
    args = ['--run-dir', run] + [a for a in sys.argv[1:] if a == '--from-pack'] + (['--suite', suite['dir']] if suite else [])
    for i, a in enumerate(sys.argv):
        if a == '--module-root':
            args += ['--module-root', os.path.abspath(sys.argv[i + 1])]
        if a == '--extra':
            args += ['--extra', sys.argv[i + 1]]
    os.makedirs(run, exist_ok=True)
    if '--keep-mods' not in sys.argv:
        done = subprocess.run([sys.executable, '-I', os.path.join(HERE, 'assemble.py'), *args])
        if done.returncode:
            print('\nRESULT: FAIL (could not assemble the mods; see above)')
            sys.exit(1)
    for stale in ('packtest-report.txt', os.path.join('logs', 'latest.log')):
        try:
            os.remove(os.path.join(run, stale))
        except FileNotFoundError:
            pass

    assembled = {}
    if os.path.exists(os.path.join(run, 'assembled.json')):
        assembled = json.load(open(os.path.join(run, 'assembled.json'), encoding='utf-8'))
    qa = '--qa' in sys.argv
    ours_ids = [m.lower() for m in assembled.get('ours', [])] + ['packtest'] + (['qa_staging'] if qa else []) \
        + [t.lower() for t in (suite['logTokens'] if suite else [])]
    namespaces = assembled.get('namespaces') or assembled.get('ours', [])
    if qa:
        qa_prepare(cfg, run)

    console = os.path.join(run, 'console.log')
    gradlew = os.path.join(HERE, 'gradlew.bat' if os.name == 'nt' else 'gradlew')
    # Own classes and Gradle project cache per run dir: two run dirs never delete each other's outputs.
    gradle_args = ['runGameTestServer', '--console=plain', '-Ppacktest.rundir=' + run,
                   '-Ppacktest.builddir=' + os.path.join(run, 'gradle-build'),
                   '--project-cache-dir', os.path.join(run, 'gradle-cache')]
    if namespaces:
        gradle_args.append('-Ppacktest.namespaces=' + ','.join(namespaces))
    if suite:
        gradle_args.append('-Ppacktest.suite=' + suite['dir'].replace('\\', '/'))
    if qa:
        gradle_args += ['-Ppacktest.qaspecs=' + qa_specs_dir(cfg), '-Ppacktest.qa=true']
    if '--no-daemon' in sys.argv:
        gradle_args.append('--no-daemon')
    if batch:
        gradle_args.append('-Ppacktest.batch=' + batch)
        if '--no-static' in sys.argv:
            gradle_args.append('-Ppacktest.static=false')
    # Drop compiled test classes whose source is gone: Gradle can leave them behind, and the GameTest server would then
    # run a deleted test.
    classes = os.path.join(run, 'gradle-build', 'classes', 'java', 'main')
    sources = os.path.join(suite['dir'] if suite else HERE, 'src', 'main', 'java')
    for folder, _, names in os.walk(classes):
        for name in names:
            if name.endswith('.class'):
                rel = os.path.relpath(os.path.join(folder, name.split('$')[0].removesuffix('.class') + '.java'), classes)
                if not os.path.exists(os.path.join(sources, rel)):
                    os.remove(os.path.join(folder, name))
                    print('removed stale test class ' + name, flush=True)
    print('starting the GameTest server (a minute or two)' + (f', batches {batch}' if batch else '') + '...', flush=True)
    with open(console, 'w', encoding='utf-8', errors='replace') as out:
        try:
            proc = subprocess.run([gradlew, *gradle_args], cwd=HERE, stdout=out,
                                  stderr=subprocess.STDOUT, timeout=TIMEOUT)
            code = proc.returncode
        except subprocess.TimeoutExpired:
            code = None

    # The tests did not compile: say which classes and why, not "the server stopped". The usual cause is a module or
    # mod jar of another version than the tests were written against.
    console_text = open(console, encoding='utf-8', errors='replace').read()
    errors = re.findall(r'[\\/](\w+\.java):(\d+): error: (.*)', console_text)
    if code and errors and 'compileJava' in console_text:
        print(f'THE TESTS DID NOT COMPILE ({len(errors)} errors shown by javac; full text in {console}):')
        per_file = {}
        for name, line, why in errors:
            per_file.setdefault(name, []).append(f'{line}: {why}')
        for name, lines in sorted(per_file.items(), key=lambda kv: -len(kv[1])):
            print(f'  {name}: {len(lines)} errors, first at line {lines[0]}')
        print('A test class calls something the loaded jars do not have: compare your jar versions with the manifest\n'
              '(--check-mods), or leave the class out (set ORG_GRADLE_PROJECT_packtestExclude=Class1,Class2).')
        print('\nRESULT: FAIL (the tests did not compile)')
        sys.exit(1)

    log_path = os.path.join(run, 'logs', 'latest.log')
    log = open(log_path, encoding='utf-8', errors='replace').read() if os.path.exists(log_path) else ''
    if not log:
        log = open(console, encoding='utf-8', errors='replace').read()

    failed = False
    print()
    if code is None:
        print(f'TIMEOUT: the server did not finish within {TIMEOUT}s (see {console})')
        failed = True

    # Load failures: mod construction, registry/datapack loading, crashes.
    fatal = [l for l in log.splitlines() if re.search(r'/(ERROR|FATAL)\]', l)]
    # Your mods' errors, plus failures that stop loading whoever causes them. Other mods' ordinary errors are only counted.
    ours = [l for l in fatal if any(o in l.lower() for o in ours_ids)
            or 'Registry loading errors' in l or 'Crash report' in l or 'Failed to create mod instance' in l
            or 'Failed to load datapacks' in l]
    crash = re.findall(r'(Crash report saved to:.*|Failed to load datapacks.*|Unbound values in registry.*|'
                       r'Failed to create mod instance.*|Cannot get config value.*)', log)
    # A failing GameTest logs its own ERROR lines ("Pack test: <message>", then the reporter's "<test> failed at ...!
    # <messages>"). Those belong to the test: whether they fail the run is decided below, after the re-run alone, so a
    # FLAKY test does not fail the run through its log lines. They are printed under GameTests, not here.
    test_fails = re.findall(r'LogTestReporter/\]: (\S+) failed at [^!]*! (.*)', log)

    def from_a_test(line):
        if 'LogTestReporter/]' in line and ' failed at ' in line:
            return True
        m = re.search(r'\[packtest/\]: Pack test: (.*)', line)
        return bool(m) and any(m.group(1).strip() in why for _, why in test_fails)

    test_lines = [l for l in ours if from_a_test(l)]
    hard = [l for l in ours if l not in test_lines]
    if crash or hard:
        failed = True
        print('== PROBLEMS IN THE LOG (load failures, crashes, failed behaviour checks)')
        for line in dict.fromkeys(crash + hard):
            print('  ' + re.sub(r'^\[[^\]]*\] \[[^\]]*\] \[[^\]]*\]: (Pack test: )?', '', line)[:400])
        print()
    other = len(fatal) - len(ours)

    report = os.path.join(run, 'packtest-report.txt')
    if os.path.exists(report):
        text = open(report, encoding='utf-8').read()
        print(text.rstrip())
        if not text.startswith('== ERRORS (0)'):
            failed = True
    elif batch and '--no-static' in sys.argv and re.search(r'required tests (passed|failed)', log):
        pass   # the report is written by the static datapack check, which --no-static leaves out: not a load failure
    else:
        print(f'No packtest report: the server stopped before the tests ran (a load failure; see above and {log_path}).')
        failed = True

    tallies = re.findall(r'Pack test: (\d+ .+ tested, \d+ problems)', log)
    if tallies:
        print('\n== BEHAVIOUR TESTS')
        for line in tallies:
            print('  ' + line)
    if qa:
        print('\n== QA QUESTS')
        for line in re.findall(r'Pack test: (QA .*)', log):
            print('  ' + line)
        if not re.search(r'Pack test: QA FTB Quests: ', log):
            print('  QA FTB Quests: no line in the log (the qa_ftbquests_chapters test did not run)')
    if batch:
        flt = re.findall(r'Pack test filter: (.*)', log)
        print('\n== BATCH FILTER\n  ' + ('\n  '.join(flt) if flt else 'no filter line in the log (the filter did not run: all tests ran?)'))
        failed |= not flt or any(l.startswith('NO MATCH') for l in flt)
    summary = re.search(r'(All \d+ required tests passed.*|\d+ required tests failed.*)', log)
    if summary:
        print('\nGameTests: ' + summary.group(1))
        if 'failed' in summary.group(1):
            fails = re.findall(r'LogTestReporter/\]: (\S+) failed at [^!]*! (.*)', log)
            for name, why in fails:
                print(f'  {name}: {why}')
            # Flaky or broken? Re-run the failed tests alone, once. A test that passes alone is FLAKY (load or
            # neighbour interference): reported and logged in <run dir>/flaky.log, but it does not fail the run.
            names = sorted({n.rsplit('.', 1)[-1] for n, _ in fails})
            still = set(names)
            if names and len(names) <= 12 and code is not None and '--no-rerun' not in sys.argv:
                print(f'\nre-running {len(names)} failed test(s) alone...', flush=True)
                os.replace(log_path, log_path + '.full')
                rerun_args = [a for a in gradle_args if not a.startswith('-Ppacktest.batch')]
                with open(os.path.join(run, 'console-rerun.log'), 'w', encoding='utf-8', errors='replace') as out:
                    try:
                        subprocess.run([gradlew, *rerun_args, '-Ppacktest.only=' + ','.join(names)], cwd=HERE,
                                       stdout=out, stderr=subprocess.STDOUT, timeout=TIMEOUT)
                    except subprocess.TimeoutExpired:
                        pass
                relog = open(log_path, encoding='utf-8', errors='replace').read() if os.path.exists(log_path) else ''
                if re.search(r'required tests (passed|failed)', relog):
                    still = {n.rsplit('.', 1)[-1] for n in re.findall(r'LogTestReporter/\]: (\S+) failed at', relog)}
                else:
                    print(f'  the re-run did not finish: failures stand ({os.path.join(run, "console-rerun.log")})')
                if os.path.exists(log_path):
                    os.replace(log_path, log_path + '.rerun')
                os.replace(log_path + '.full', log_path)
                flaky = [n for n in names if n not in still]
                FLAKY.update(flaky)
                if flaky:
                    from datetime import datetime
                    with open(os.path.join(run, 'flaky.log'), 'a', encoding='utf-8') as f:
                        for n in flaky:
                            f.write(f'{datetime.now():%Y-%m-%d %H:%M} {n}\n')
                    print('  FLAKY (failed in the full run, passed alone; counts in flaky.log): ' + ', '.join(flaky))
                if still:
                    print('  FAIL again alone: ' + ', '.join(sorted(still)))
            if still:
                failed = True
    if test_fails and not (summary and 'failed' in summary.group(1)):
        # Tests failed but the run never printed its summary (it stopped early): nothing re-ran them, so they stand.
        print('\nGameTests failed before the run finished:')
        for name, why in test_fails:
            print(f'  {name}: {why}')
        failed = True
    print(f'\n{other} ERROR lines from other mods (not yours) in {log_path}')
    print('\nRESULT: ' + ('FAIL' if failed else 'PASS'))
    if not batch:   # a filtered run says nothing about the tests it skipped: results.json keeps the last full run
        write_results(run, log, failed, tallies, assembled.get('modules', []), suite)
        if qa and cfg['gameInstanceDir']:
            qa_generate(cfg, ['--results', os.path.join(run, 'results.json')], 'QA chapters with this run\'s results')
    sys.exit(1 if failed else 0)


def qa_specs_dir(cfg):
    return os.path.abspath(cfg['qaQuests']['specsDir'])


def qa_generate(cfg, args, what):
    """Run tools/qa-quests/gen.py with these arguments; print what it said."""
    gen = os.path.join(os.path.dirname(HERE), 'qa-quests', 'gen.py')
    done = subprocess.run([sys.executable, '-I', gen, *args], capture_output=True, text=True)
    print(f'--qa: {what}:')
    for line in (done.stdout + done.stderr).splitlines():
        print('  ' + line)
    return done.returncode == 0


def qa_prepare(cfg, run):
    """--qa: before the server starts, write the chapters (for FTB Quests, when it is loaded) and the qa_staging datapack
    into the run dir's world, so the server loads and parses every staging function."""
    chapters = os.path.join(run, 'config', 'ftbquests', 'quests', 'chapters')
    datapacks = os.path.join(run, 'world', 'datapacks')
    if not qa_generate(cfg, ['--chapters-dir', chapters, '--datapack-dir', datapacks,
                             '--results', os.path.join(run, 'results.json')], 'generated into the run dir'):
        print('\nRESULT: FAIL (the QA generator failed; see above)')
        sys.exit(1)


def write_results(run, log, failed, tallies, modules, suite=None):
    """<run dir>/results.json: every GameTest's pass/fail and the tallies (a QA-list generator can read it).
    Format: {date, result, tallies, gametests: {short test name: pass|fail|not run}}."""
    import glob
    from datetime import date
    names = set()
    roots = [os.path.join(suite['dir'] if suite else HERE, 'src')] + [os.path.join(kitconfig.KIT, 'mods', m, 'src') for m in modules]
    for root in roots:
        for src in glob.glob(os.path.join(root, '**', '*.java'), recursive=True):
            names.update(re.findall(r'@GameTest\([^)]*\)\s*public static void (\w+)', open(src, encoding='utf-8').read()))
    failures = {n.rsplit('.', 1)[-1] for n in re.findall(r'LogTestReporter/\]: (\S+) failed at', log)} - FLAKY
    ran = bool(re.search(r'required tests (passed|failed)', log))
    results = {'date': date.today().isoformat(), 'result': 'FAIL' if failed else 'PASS', 'tallies': tallies,
               'gametests': {n: ('fail' if n in failures else 'pass' if ran else 'not run') for n in sorted(names)}}
    with open(os.path.join(run, 'results.json'), 'w', encoding='utf-8') as f:
        json.dump(results, f, indent=1)


if __name__ == '__main__':
    main()
