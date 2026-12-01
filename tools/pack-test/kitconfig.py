"""Reads the kit's workspace.config.json for the pack-test scripts (standard library only).

Relative paths in the config are relative to the kit folder (two levels above this file). %VAR%, $VAR and ~ are
expanded. When workspace.config.json does not exist, workspace.config.example.json is used.
"""
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
KIT = os.path.dirname(os.path.dirname(HERE))

PACK_TEST_DEFAULTS = {
    'modules': [],        # folders under mods/ to test; empty = every folder there that has a jar in build/libs
    'extraMods': [],      # mod ids from modsDir to always load (with their dependencies)
    'skipMods': [],       # mod ids never loaded (client-only mods that something lists as a dependency)
    'namespaces': [],     # mod ids whose datapack files and registered content are checked; empty = the tested mods
    'modulesDir': 'mods', # where the module folders are (each with build/libs)
    'suite': '',          # a test suite folder (suite.json + src/); empty = the sample tests in tools/pack-test/src
}

SUITE_DEFAULTS = {
    'name': '',
    'modules': [],         # [{"name": folder, "modId": id, "repo": url, "optional": false}]
    'mods': [],            # the manifest of third-party mods: [{"modId", "name", "version", "file", "licence", "source"}]
    'extraMods': [],
    'skipMods': [],
    'namespaces': [],
    'logTokens': [],       # more lower-case words that mark a log ERROR line as yours
    'jarInJar': [],        # [{"jar": glob in <run dir>/mods, "entry": glob inside it}]: extracted for compiling
    'timeoutSeconds': 0,
}


def load_suite(path, need_sources=True):
    """A suite folder's suite.json with defaults, plus 'dir' (absolute), or None when no suite is set."""
    path = resolve(path)
    if not path:
        return None
    file = os.path.join(path, 'suite.json')
    if not os.path.exists(file):
        raise SystemExit(f'suite: no suite.json in {path}')
    with open(file, encoding='utf-8') as f:
        suite = dict(SUITE_DEFAULTS, **json.load(f))
    suite['dir'] = path
    if need_sources and not os.path.isdir(os.path.join(path, "src", "main", "java")):
        raise SystemExit(f'suite {path} has no src/main/java: its test sources are not there yet (see its README)')
    return suite


QA_DEFAULTS = {
    'specsDir': 'tools/qa-quests/specs',   # the QA specs (*.json)
    'chaptersDir': '',    # empty: <gameInstanceDir>/config/ftbquests/quests/chapters
    'datapackDir': '',    # empty: <gameInstanceDir>/qa-staging; the pack folder qa_staging is written inside it
    'resultsFile': '',    # empty: <runDirs.packTest>/results.json
    'screenshotsDir': '', # empty: <runDirs.renderHarness>/screenshots
}


def expand(path):
    return os.path.expanduser(os.path.expandvars(path)) if path else ''


def resolve(path):
    """An absolute path from a config value (relative values are relative to the kit folder), or '' when empty."""
    path = expand(path)
    if not path:
        return ''
    return os.path.normpath(path if os.path.isabs(path) else os.path.join(KIT, path))


def load(suite=None, need_suite_sources=True):
    """The config dict with its paths resolved: modsDir, packTestRunDir, and the packTest section with defaults.
    `suite`: a suite folder that overrides packTest.suite (run.py --suite)."""
    for name in ('workspace.config.json', 'workspace.config.example.json'):
        path = os.path.join(KIT, name)
        if os.path.exists(path):
            with open(path, encoding='utf-8') as f:
                raw = json.load(f)
            break
    else:
        raw = {}
    mods_dir = resolve(raw.get('modsDir', ''))
    if not mods_dir and raw.get('gameInstanceDir'):
        mods_dir = os.path.join(resolve(raw['gameInstanceDir']), 'mods')
    section = dict(PACK_TEST_DEFAULTS)
    section.update(raw.get('packTest', {}))
    qa = dict(QA_DEFAULTS)
    qa.update(raw.get('qaQuests', {}))
    for key in ('specsDir', 'chaptersDir', 'datapackDir', 'resultsFile', 'screenshotsDir'):
        qa[key] = resolve(qa.get(key, ''))
    game = resolve(raw.get('gameInstanceDir', ''))
    loaded = load_suite(suite or section.get("suite", ""), need_suite_sources)
    if loaded:   # a suite names its own modules and settings; the config's lists add to them
        section['modules'] = [m['name'] for m in loaded['modules']]
        section['extraMods'] = list(loaded['extraMods']) + [m for m in section['extraMods'] if m not in loaded['extraMods']]
        section['skipMods'] = list(loaded['skipMods']) + [m for m in section['skipMods'] if m not in loaded['skipMods']]
        section['namespaces'] = section['namespaces'] or list(loaded['namespaces'])
    return {
        'suite': loaded,
        'modulesDir': resolve(section.get('modulesDir') or 'mods'),
        'gameInstanceDir': game,
        'qaQuests': qa,
        'modsDir': mods_dir,
        'runDir': resolve(raw.get('runDirs', {}).get('packTest', '')),
        'packTest': section,
        'renderRunDir': resolve(raw.get('runDirs', {}).get('renderHarness', '')),
        'renderHarness': dict({'reportMods': []}, **raw.get('renderHarness', {})),
        'modsRoot': resolve(section.get('modulesDir') or 'mods'),
    }
