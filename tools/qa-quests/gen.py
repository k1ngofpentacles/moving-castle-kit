#!/usr/bin/env python3
"""Generate FTB Quests QA chapters and the staging datapack from the QA specs (standard library only).

  python -I tools/qa-quests/gen.py [--dry-run] [--out DIR] [--chapters-dir DIR] [--datapack-dir DIR]
                                   [--specs DIR] [--results FILE] [--screenshots DIR]

Each spec in specs/*.json (one feature area) becomes:
  * a chapter "QA: <title>" (file qa_<id>.snbt) with a "Start here" quest (the chapter kit as rewards) and one quest per
    check: its description lists the steps, what should happen, the automated coverage (each GameTest named in the spec,
    PASS/FAIL from the pack-test run's results.json) and the render-harness screenshots that show it; its task is a
    checkmark the tester ticks when it works in game;
  * a staging datapack, qa_staging: one .mcfunction per check (see "Staging").

Where things go (settings: the qaQuests section of workspace.config.json; the command line wins):
  chapters   <gameInstanceDir>/config/ftbquests/quests/chapters/qa_<id>.snbt   or chaptersDir, or --chapters-dir
  datapack   <gameInstanceDir>/qa-staging/qa_staging/                          or datapackDir, or --datapack-dir
  --out DIR  chapters in DIR/chapters, the datapack in DIR/datapacks/qa_staging (for a test run, or to copy from)
With no gameInstanceDir configured, pass --out (or --chapters-dir and --datapack-dir) or --dry-run: nothing is guessed.
Copy the qa_staging folder into saves/<world>/datapacks, then /reload (or reopen the world). In game also /ftbquests reload.

Spec format (JSON; ids use a-z, 0-9, _ and -, because they become function names):
  {"id": "items", "title": "Items", "icon": "ns:item",
   "kit": {"commands": ["/gamemode survival"], "items": ["minecraft:shield"]},
   "checks": [{"id": "worn_cast", "title": "...", "icon": "ns:item", "steps": ["..."], "expect": ["..."],
               "tests": ["short_gametest_name"], "screenshots": ["scene_name"], "after": ["other_check_id"],
               "kit": {"commands": [...], "items": [...]},
               "build": ["/setblock ~ ~ ~3 minecraft:stone", "/summon minecraft:cow ~2 ~ ~4"], "site": "here",
               "commands": ["/say a reward command on this check"]}]}
  kit      the chapter kit (rewards of the Start quest) and the default staging kit. A check's own "kit" replaces it.
  build    commands run at the pad centre (~ ~ ~ is the first air block above the grass; +z is ahead of the player).
  site     "here": no pad and no teleport; kit and build run where the player stands (for checks that need real terrain).

Staging (one click per check). Every check's description starts with a clickable line that runs
/function qa_staging:<spec>/<check>. That function clears the player's inventory and effects, heals and feeds, and asks
for the pad's chunks (forceload); <spec>/<check>/site (scheduled, it retries every half second until the chunks are
loaded) then lays the pad, empties it and runs <spec>/<check>/player as the player (tagged qa_stage by the click, since a
scheduled function runs as the server): that teleports them onto the pad facing +z, gives the kit and runs the build.
  slot     the check's number in the list of all checks (specs in file-name order, checks in order, from 0)
  centre   x = SLOT_X0 + (slot % SLOT_COLUMNS) * SLOT_SPACING, z = SLOT_Z0 + (slot // SLOT_COLUMNS) * SLOT_SPACING, y = PAD_Y
  pad      25 x 25 blocks (PAD_RADIUS 12 around the centre): grass at PAD_Y - 1, dirt under it, air up to PAD_HEIGHT blocks
           above PAD_Y, every non-player entity in that box killed
Needs cheats (singleplayer, or Open to LAN with Allow Cheats): /function is a permission-2 command. Research reset,
chat pass/fail buttons and a verdict log are not part of this (they need a mod of yours); a pass is the tester's tick.
"""
import glob
import hashlib
import json
import os
import re
import sys
from datetime import date

sys.dont_write_bytecode = True   # before importing kitconfig: no __pycache__ in the kit
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(HERE), 'pack-test'))
import kitconfig  # noqa: E402

# Staging geometry (see the docstring). Far from spawn, one pad per check, 64 blocks apart (a 25-block pad never touches
# its neighbour), 16 pads to a row.
SLOT_X0 = 30000
SLOT_Z0 = 30000
SLOT_SPACING = 64
SLOT_COLUMNS = 16
PAD_Y = 120          # the player's feet; the grass is the layer below
PAD_RADIUS = 12      # 25 x 25
PAD_HEIGHT = 16      # air cleared from PAD_Y up
PACK_FORMAT = 48     # data pack format of Minecraft 1.21.1
DATAPACK = 'qa_staging'
STAGE_TAG = 'qa_stage'   # put on the clicking player by the click function; the scheduled steps find them by it
ID_RE = re.compile(r'^[a-z0-9_\-]+$')


def qid(*parts):
    """A stable 16-hex-digit FTB Quests id from names (never 0)."""
    h = hashlib.sha1('/'.join(parts).encode()).hexdigest()[:16].upper()
    return h if int(h, 16) else '0000000000000001'


def snbt(v, indent=0):
    pad = '\t' * indent
    if isinstance(v, bool):
        return 'true' if v else 'false'
    if isinstance(v, int):
        return str(v)
    if isinstance(v, float):
        return f'{v}d'
    if isinstance(v, str):
        return '"' + v.replace('\\', '\\\\').replace('"', '\\"') + '"'
    if isinstance(v, list):
        if not v:
            return '[ ]'
        return '[\n' + ',\n'.join(pad + '\t' + snbt(x, indent + 1) for x in v) + '\n' + pad + ']'
    if isinstance(v, dict):
        return '{\n' + ',\n'.join(f'{pad}\t{k}: {snbt(x, indent + 1)}' for k, x in v.items()) + '\n' + pad + '}'
    raise TypeError(type(v))


def load_specs(specs_dir):
    """Every spec in the folder in file-name order; raises SystemExit naming the problem when one is malformed."""
    specs = []
    for path in sorted(glob.glob(os.path.join(specs_dir, '*.json'))):
        name = os.path.basename(path)
        try:
            spec = json.load(open(path, encoding='utf-8'))
        except ValueError as e:
            raise SystemExit(f'{name}: not valid JSON: {e}')
        problems = []
        if not ID_RE.match(str(spec.get('id', ''))):
            problems.append('"id" must be set and use only a-z, 0-9, _ and -')
        if not spec.get('title'):
            problems.append('"title" is missing')
        if not spec.get('checks'):
            problems.append('"checks" is empty')
        seen = set()
        for c in spec.get('checks', []):
            cid = str(c.get('id', ''))
            if not ID_RE.match(cid):
                problems.append(f'check id {cid!r} must use only a-z, 0-9, _ and -')
            if cid in seen:
                problems.append(f'check id {cid!r} is used twice')
            seen.add(cid)
            if not c.get('title'):
                problems.append(f'check {cid}: "title" is missing')
        if problems:
            raise SystemExit(f'{name}: ' + '; '.join(problems))
        specs.append(spec)
    return specs


def load_results(path):
    try:
        return json.load(open(path, encoding='utf-8'))
    except (OSError, ValueError):
        return None


def coverage(check, results, shots_dir):
    lines = []
    tests = check.get('tests', [])
    if tests:
        if results is None:
            lines.append('&7Automated: ' + ', '.join(tests) + ' (no pack-test results yet)')
        else:
            for t in tests:
                status = results.get('gametests', {}).get(t)
                mark = '&a✔ PASS' if status == 'pass' else '&c✘ FAIL' if status == 'fail' else '&7? not run'
                lines.append(f'{mark}&r  pack test {t}  &8({results.get("date", "?")})')
    shots = check.get('screenshots', [])
    if shots:
        have = [s for s in shots if shots_dir and os.path.exists(os.path.join(shots_dir, s + '.png'))]
        lines.append('&7Render harness shots: ' + ', '.join(shots)
                     + ('' if len(have) == len(shots) else f' &8({len(have)}/{len(shots)} on disk)'))
    return lines


def function_id(spec, check):
    return f'{DATAPACK}:{spec["id"]}/{check["id"]}'


def stage_line(spec, check, label='▶ Set up this check (click)'):
    """A description line FTB Quests renders as a clickable text component: one click stages the check."""
    return json.dumps({'text': label, 'color': 'green', 'bold': True,
                       'clickEvent': {'action': 'run_command', 'value': '/function ' + function_id(spec, check)},
                       'hoverEvent': {'action': 'show_text', 'contents': 'Moves you to a fresh test site with this check\'s kit and build'}},
                      ensure_ascii=False)


def bare(command):
    """A command without its leading slash."""
    return command.strip().lstrip('/')


def kit_commands(kit):
    """The kit as plain commands (no slash): its commands, then a give per item."""
    return [bare(c) for c in kit.get('commands', [])] + ['give @s ' + it for it in kit.get('items', [])]


def slot_centre(slot):
    return (SLOT_X0 + (slot % SLOT_COLUMNS) * SLOT_SPACING, PAD_Y, SLOT_Z0 + (slot // SLOT_COLUMNS) * SLOT_SPACING)


def staging_files(specs):
    """The datapack: {path relative to the pack folder: text}. One function per check, plus its site function."""
    files = {'pack.mcmeta': json.dumps({'pack': {'pack_format': PACK_FORMAT,
                                                  'description': 'Generated QA staging (tools/qa-quests/gen.py): one function per check'}}, indent=2) + '\n'}
    slot = 0
    for spec in specs:
        for check in spec['checks']:
            fid = function_id(spec, check)
            kit = kit_commands(check['kit'] if 'kit' in check else spec.get('kit', {}))
            build = [bare(c) for c in check.get('build', [])]
            head = [f'# Generated by tools/qa-quests/gen.py from {spec["id"]}.json: do not edit.',
                    f'# QA check {spec["id"]}.{check["id"]}: {check["title"]}']
            clear = ['clear @s', 'effect clear @s', 'effect give @s minecraft:instant_health 1 10 true',
                     'effect give @s minecraft:saturation 1 20 true']
            base = f'data/{DATAPACK}/function/{spec["id"]}/{check["id"]}'
            if check.get('site') == 'here':
                body = head + ['# site "here": no pad, no teleport; kit and build run where you stand.'] + clear + kit \
                    + ['execute at @s run ' + c for c in build]
                files[base + '.mcfunction'] = '\n'.join(body) + '\n'
            else:
                cx, cy, cz = slot_centre(slot)
                x1, x2, z1, z2 = cx - PAD_RADIUS, cx + PAD_RADIUS, cz - PAD_RADIUS, cz + PAD_RADIUS
                site = f'{fid}/site'
                who = f'{fid}/player'
                tester = f'@a[tag={STAGE_TAG},limit=1]'
                # A scheduled function runs as the server, not the player: tag the player here, find them by the tag later.
                body = head + [f'# slot {slot}: pad centre {cx} {cy} {cz}',
                               f'tag @a[tag={STAGE_TAG}] remove {STAGE_TAG}',
                               f'tag @s add {STAGE_TAG}'] + clear + [
                    f'forceload add {x1} {z1} {x2} {z2}',
                    f'schedule function {site} 5t replace']
                files[base + '.mcfunction'] = '\n'.join(body) + '\n'
                retry = f'return run schedule function {site} 10t replace'
                lay = head + [f'# slot {slot}: runs as the server: waits for the four corner chunks, lays the pad, hands the tagged player to {who}']
                lay += [f'execute unless loaded {x} {cy} {z} run {retry}' for x in (x1, x2) for z in (z1, z2)]
                lay += [
                    f'fill {x1} {cy - 2} {z1} {x2} {cy - 2} {z2} minecraft:dirt',
                    f'fill {x1} {cy - 1} {z1} {x2} {cy - 1} {z2} minecraft:grass_block',
                    f'fill {x1} {cy} {z1} {x2} {cy + PAD_HEIGHT} {z2} minecraft:air',
                    f'kill @e[type=!minecraft:player,x={x1},y={cy},z={z1},dx={2 * PAD_RADIUS},dy={PAD_HEIGHT},dz={2 * PAD_RADIUS}]',
                    f'execute as {tester} run function {who}',
                    f'forceload remove {x1} {z1} {x2} {z2}']
                files[base + '/site.mcfunction'] = '\n'.join(lay) + '\n'
                play = head + [f'# slot {slot}: runs as the tagged player: to the pad, kit, build, then the tag goes',
                               f'tp @s {cx} {cy} {cz} 0 0'] + ['execute at @s run ' + c for c in kit] \
                    + [f'execute positioned {cx} {cy} {cz} run {c}' for c in build] + [f'tag @s remove {STAGE_TAG}']
                files[base + '/player.mcfunction'] = '\n'.join(play) + '\n'
            slot += 1
    return files


def write_datapack(specs, folder):
    """Write staging_files under <folder>/qa_staging, replacing a previous copy. Returns the file count."""
    import shutil
    root = os.path.join(folder, DATAPACK)
    shutil.rmtree(root, ignore_errors=True)
    files = staging_files(specs)
    for rel, text in files.items():
        path = os.path.join(root, *rel.split('/'))
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'w', encoding='utf-8', newline='\n') as f:
            f.write(text)
    return len(files)


def chapter(spec, results, shots_dir):
    cid = spec['id']
    kit = spec.get('kit', {})
    rewards = [{'id': qid('qa', cid, 'kit', 'cmd', str(i)), 'type': 'command', 'command': bare(c), 'elevate_perms': True,
                'silent': True} for i, c in enumerate(kit.get('commands', []))]
    rewards += [{'id': qid('qa', cid, 'kit', 'item', str(i)), 'type': 'item', 'item': {'id': it.split()[0], 'count': 1}}
                for i, it in enumerate(kit.get('items', []))]
    quests = [{
        'id': qid('qa', cid, 'kit'), 'x': 0.0, 'y': 0.0, 'shape': 'gear', 'size': 1.5,
        'title': '&6Start here', 'icon': {'id': spec.get('icon', 'minecraft:chest'), 'count': 1},
        'description': [stage_line(spec, spec['checks'][0], '▶ Start this chapter (click)'),
                        '',
                        'Each check stages itself: one click moves you to its own fresh pad far from spawn,',
                        'empties your inventory, gives its kit and builds what it tests. Look around, follow the steps,',
                        'then tick the check here when it works.',
                        'Needs cheats (singleplayer, or Open to LAN with Allow Cheats) and the qa_staging datapack in the world.',
                        'Warning: staging empties your inventory.',
                        '', '&7Optional: the rewards below hand out the whole chapter kit at once.',
                        '', '&7Generated ' + date.today().isoformat() + ' by tools/qa-quests/gen.py.'],
        'tasks': [{'id': qid('qa', cid, 'kit', 'task'), 'type': 'checkmark', 'title': 'Take the kit'}],
        'rewards': rewards,
    }]
    ids = {c['id']: qid('qa', cid, c['id']) for c in spec['checks']}
    for n, check in enumerate(spec['checks']):
        desc = [stage_line(spec, check), '', '&lSteps']
        desc += [f'{i + 1}. {s}' for i, s in enumerate(check.get('steps', []))]
        desc += ['', '&lExpect'] + ['- ' + e for e in check.get('expect', [])]
        cov = coverage(check, results, shots_dir)
        if cov:
            desc += ['', '&lAlready checked'] + cov
        desc += ['', '&7Tick the box when it works in game. If not, note what you saw.']
        deps = [ids[a] for a in check.get('after', []) if a in ids]
        # a check may carry command rewards (one button each), for staging that must start when the tester is ready
        check_rewards = [{'id': qid('qa', cid, check['id'], 'cmd', str(i)), 'type': 'command', 'command': bare(c),
                          'elevate_perms': True, 'silent': True} for i, c in enumerate(check.get('commands', []))]
        quests.append({
            'id': ids[check['id']], 'x': float(2 + (n % 5) * 2), 'y': float((n // 5) * 2),
            'title': check['title'], 'icon': {'id': check.get('icon', spec.get('icon', 'minecraft:book')), 'count': 1},
            'description': desc, 'dependencies': deps,
            'tasks': [{'id': qid('qa', cid, check['id'], 'task'), 'type': 'checkmark', 'title': 'Works as expected'}],
            **({'rewards': check_rewards} if check_rewards else {}),
        })
    return {
        'id': qid('qa', cid), 'group': '', 'order_index': 900, 'filename': 'qa_' + cid,
        'title': '&dQA: ' + spec['title'],
        'icon': {'id': spec.get('icon', 'minecraft:book'), 'count': 1},
        'subtitle': ['Human checks for ' + spec['title'] + '; generated, edits are overwritten.'],
        'default_quest_shape': '', 'default_hide_dependency_lines': False,
        'quests': quests, 'quest_links': [], 'images': [],
    }


def option(name):
    return sys.argv[sys.argv.index(name) + 1] if name in sys.argv else None


def settings():
    """Resolved folders and files from the config and the command line: a dict, or SystemExit with what is missing."""
    cfg = kitconfig.load()
    qa = cfg['qaQuests']
    game = cfg['gameInstanceDir']
    out = option('--out')
    chapters = option('--chapters-dir') or (os.path.join(os.path.abspath(out), 'chapters') if out else '') or qa['chaptersDir'] \
        or (os.path.join(game, 'config', 'ftbquests', 'quests', 'chapters') if game else '')
    datapack = option('--datapack-dir') or (os.path.join(os.path.abspath(out), 'datapacks') if out else '') or qa['datapackDir'] \
        or (os.path.join(game, 'qa-staging') if game else '')
    dry = '--dry-run' in sys.argv
    if not dry and not (chapters and datapack):
        raise SystemExit('gen.py: gameInstanceDir is empty in workspace.config.json, so there is nowhere to write.\n'
                         '  Pass --out DIR (chapters in DIR/chapters, datapack in DIR/datapacks/qa_staging), or --dry-run to print,\n'
                         '  or set gameInstanceDir (or qaQuests.chaptersDir and qaQuests.datapackDir) in workspace.config.json.')
    results = option('--results') or qa['resultsFile'] or (os.path.join(cfg['runDir'], 'results.json') if cfg['runDir'] else '')
    shots = option('--screenshots') or qa['screenshotsDir'] or (os.path.join(cfg['renderRunDir'], 'screenshots') if cfg['renderRunDir'] else '')
    specs_dir = option('--specs') or qa['specsDir']
    return {'dry': dry, 'chapters': os.path.abspath(chapters) if chapters else '',
            'datapack': os.path.abspath(datapack) if datapack else '',
            'results': os.path.abspath(results) if results else '', 'shots': os.path.abspath(shots) if shots else '',
            'specs': os.path.abspath(specs_dir)}


def main():
    s = settings()
    specs = load_specs(s['specs'])
    if not specs:
        raise SystemExit(f'gen.py: no specs (*.json) in {s["specs"]}')
    results = load_results(s['results']) if s['results'] else None
    for spec in specs:
        text = snbt(chapter(spec, results, s['shots'])) + '\n'
        out = os.path.join(s['chapters'] or '<chapters dir>', 'qa_' + spec['id'] + '.snbt')
        if s['dry']:
            print(f'--- {out}\n{text[:1500]}')
        else:
            os.makedirs(s['chapters'], exist_ok=True)
            with open(out, 'w', encoding='utf-8', newline='\n') as f:
                f.write(text)
            print(f'QA chapter {spec["title"]}: {len(spec["checks"])} checks -> {out}')
    files = staging_files(specs)
    if s['dry']:
        for rel, text in list(files.items())[:3]:
            print(f'--- {rel}\n{text[:600]}')
        print(f'(dry run: {len(files)} datapack files would be written)')
    else:
        n = write_datapack(specs, s['datapack'])
        print(f'QA staging datapack: {n} files -> {os.path.join(s["datapack"], DATAPACK)}'
              + ('' if results else '  (no GameTest results yet: coverage lines say so)'))


if __name__ == '__main__':
    main()
