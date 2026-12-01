#!/usr/bin/env python3
"""Export the QA checklist for beta testers into a folder you can publish as a repository (standard library only).

  python -I tools/qa-quests/export_beta.py <out-dir> [--title NAME] [--specs DIR] [--results FILE] [--repo OWNER/REPO]

Writes, from the same specs gen.py turns into FTB Quests chapters:
  README.md                      what the QA is, how to set up (generic), how to test, how to report
  checklists/<id>.md             one page per chapter: steps, what to expect, a tick box per check, automated coverage
  .github/ISSUE_TEMPLATE/        a "QA report" form (chapter, check, result, versions, log) and a bug form
  dist/qa-quests-<date>.zip      the generated chapters and the qa_staging datapack, laid out to unzip into an instance
                                 folder (config/ftbquests/quests/chapters/ and qa-staging/qa_staging/)
  .gitignore                     ignores dist/ (attach the zip to a release instead of committing it)
Nothing here lists your mods: add a SETUP.md of your own (versions, links) next to the README. No licence file is written:
choose one for the repository yourself.
--title   the name used in the README heading (default "Mod")
--repo    OWNER/REPO, so the checklist pages link to the issue forms with an absolute URL (default: relative links)
--results the GameTest results.json for the coverage lines (default: the qaQuests/pack-test settings, see gen.py)
"""
import json
import os
import shutil
import sys
import tempfile
import zipfile
from datetime import date

sys.dont_write_bytecode = True   # before importing gen (which imports kitconfig): no __pycache__ in the kit
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import gen  # noqa: E402


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        f.write(text)


def issue_url(repo, template):
    return f'https://github.com/{repo}/issues/new?template={template}' if repo else f'../../../issues/new?template={template}'


def coverage_lines(check, results):
    tests = check.get('tests', [])
    if not tests:
        return []
    if results is None:
        return ['<sub>Automated tests: ' + ', '.join(f'`{t}`' for t in tests) + ' (no results yet)</sub>']
    marks = {'pass': 'passed', 'fail': 'FAILED', 'not run': 'not run'}
    parts = [f'`{t}` {marks.get(results.get("gametests", {}).get(t), "not run")}' for t in tests]
    return [f'<sub>Automated tests ({results.get("date", "?")}): ' + ', '.join(parts) + '</sub>']


def checklist(spec, results, repo):
    out = [f'# QA: {spec["title"]}', '',
           f'Chapter id `{spec["id"]}`, {len(spec["checks"])} checks. In game this is the FTB Quests chapter '
           f'**QA: {spec["title"]}**; each check there has a green "Set up this check" line that builds its test site '
           f'(it runs `/function qa_staging:{spec["id"]}/<check id>`).', '']
    kit = spec.get('kit', {})
    if kit.get('items'):
        out += ['**Chapter kit:** ' + ', '.join(f'`{i}`' for i in kit['items']), '']
    for n, c in enumerate(spec['checks'], 1):
        out += [f'## {n}. {c["title"]}', '', f'Check id: `{spec["id"]}.{c["id"]}`', '', '**Steps**', '']
        out += [f'{i}. {s}' for i, s in enumerate(c.get('steps', []), 1)]
        out += ['', '**Expect**', ''] + [f'- {e}' for e in c.get('expect', [])]
        out += ['', '- [ ] Works as expected', '']
        out += coverage_lines(c, results)
        out += ['']
    out += ['---', f'Report each check with the [QA report form]({issue_url(repo, "qa-report.yml")}) (chapter `{spec["id"]}`).', '']
    return '\n'.join(out)


def readme(specs, stamp, title, repo):
    total = sum(len(s['checks']) for s in specs)
    rows = '\n'.join(f'| [{s["title"].replace("|", chr(92) + "|")}](checklists/{s["id"]}.md) | `{s["id"]}` | {len(s["checks"])} |' for s in specs)
    return f'''# {title}: beta QA

Checklists for beta testers. Every build here is a **beta**: it passes the automated tests, but much of it has not been
played. You are the first people to play it.

{len(specs)} chapters, {total} checks, generated {stamp} from the QA specs.

## 1. Set up

1. Install the game version and mod loader the mod targets, plus the mod under test and FTB Quests (and its
   dependencies) if you want the quest book. Without the quest book the checklists below hold the same steps.
2. Download `qa-quests-<date>.zip` from this repository's releases and unzip it into the instance folder (the folder
   that holds `mods` and `saves`). It adds `config/ftbquests/quests/chapters/qa_*.snbt` and `qa-staging/qa_staging/`.
3. Make a **new singleplayer world with cheats on** (or Open to LAN with Allow Cheats). Copy the `qa_staging` folder
   from `qa-staging/` into `saves/<your world>/datapacks/`, then run `/reload` in the world (or reopen it). Staging
   empties your inventory, so never use a world you care about.

## 2. Test

Open the quest book. Each **QA:** chapter is one feature. In a check, click the green **Set up this check** line: the
datapack moves you to a fresh pad far from spawn, gives the kit and builds the test setup in front of you. Follow the
steps, then tick the check in the book. Without the quest book run the same command by hand,
`/function qa_staging:<chapter id>/<check id>`.

## 3. Report

- One [QA report]({issue_url(repo, "qa-report.yml")}) per failed check (passes can go in one report per chapter).
  Attach the latest log, and for a crash the crash report from `crash-reports/`.
- Anything that is not a check (a crash on start, a bug you found while playing): a [bug report]({issue_url(repo, "bug.yml")}).
- Say how it felt as well as whether it worked: balance, clarity and fun count.

## Chapters

| Chapter | Id | Checks |
|---|---|---|
{rows}
'''


def issue_forms(specs):
    opts = '\n'.join(f'        - {s["id"]}' for s in specs)
    qa = f'''name: QA report
description: Result of one or more QA checks
title: "[QA] <chapter>.<check>: pass/fail"
labels: [qa]
body:
  - type: dropdown
    id: chapter
    attributes:
      label: Chapter
      options:
{opts}
    validations:
      required: true
  - type: input
    id: check
    attributes:
      label: Check id(s)
      description: As shown under each check, e.g. chapter.check (comma-separate several)
    validations:
      required: true
  - type: dropdown
    id: result
    attributes:
      label: Result
      options: [Pass, Fail, Partly works, Could not test]
    validations:
      required: true
  - type: textarea
    id: saw
    attributes:
      label: What you saw
      description: What happened instead of the expected result. Screenshots welcome.
  - type: textarea
    id: feel
    attributes:
      label: How it felt
      description: Balance, clarity, fun (optional)
  - type: input
    id: versions
    attributes:
      label: Mod versions
      description: The mod, its loader and the game version
    validations:
      required: true
  - type: textarea
    id: log
    attributes:
      label: Logs
      description: Drag in latest.log or a crash report
'''
    bug = '''name: Bug report
description: A crash or bug outside a QA check
title: "[Bug] "
labels: [bug]
body:
  - type: textarea
    id: what
    attributes:
      label: What happened
    validations:
      required: true
  - type: textarea
    id: steps
    attributes:
      label: How to make it happen
  - type: input
    id: versions
    attributes:
      label: Mod versions
    validations:
      required: true
  - type: textarea
    id: log
    attributes:
      label: Logs
      description: Drag in latest.log or the crash report
'''
    return qa, bug, 'blank_issues_enabled: true\n'


def bundle(out_dir, specs, results, shots, stamp):
    """The zip: chapters and the datapack, laid out to unzip into an instance folder."""
    tmp = tempfile.mkdtemp()
    try:
        chapters = os.path.join(tmp, 'config', 'ftbquests', 'quests', 'chapters')
        os.makedirs(chapters)
        for s in specs:
            write(os.path.join(chapters, 'qa_' + s['id'] + '.snbt'), gen.snbt(gen.chapter(s, results, shots)) + '\n')
        gen.write_datapack(specs, os.path.join(tmp, 'qa-staging'))
        zpath = os.path.join(out_dir, 'dist', f'qa-quests-{stamp}.zip')
        os.makedirs(os.path.dirname(zpath), exist_ok=True)
        with zipfile.ZipFile(zpath, 'w', zipfile.ZIP_DEFLATED) as z:
            for root, _, files in os.walk(tmp):
                for f in sorted(files):
                    full = os.path.join(root, f)
                    z.write(full, os.path.relpath(full, tmp).replace(os.sep, '/'))
        return zpath
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def main():
    args = [a for a in sys.argv[1:]]
    if not args or args[0].startswith('--'):
        sys.exit(__doc__)
    out = os.path.abspath(args[0])
    title = gen.option('--title') or 'Mod'
    repo = gen.option('--repo') or ''
    stamp = date.today().isoformat()
    sys.argv = [sys.argv[0]] + ['--dry-run'] + sys.argv[1:]   # settings() without the "nowhere to write" check
    s = gen.settings()
    specs = gen.load_specs(s['specs'])
    if not specs:
        sys.exit(f'export_beta.py: no specs (*.json) in {s["specs"]}')
    results = gen.load_results(s['results']) if s['results'] else None
    for old in (os.path.join(out, 'checklists', f) for f in (os.listdir(os.path.join(out, 'checklists')) if os.path.isdir(os.path.join(out, 'checklists')) else [])):
        if old.endswith('.md'):
            os.remove(old)
    for spec in specs:
        write(os.path.join(out, 'checklists', spec['id'] + '.md'), checklist(spec, results, repo))
    write(os.path.join(out, 'README.md'), readme(specs, stamp, title, repo))
    qa, bug, cfg = issue_forms(specs)
    write(os.path.join(out, '.github', 'ISSUE_TEMPLATE', 'qa-report.yml'), qa)
    write(os.path.join(out, '.github', 'ISSUE_TEMPLATE', 'bug.yml'), bug)
    write(os.path.join(out, '.github', 'ISSUE_TEMPLATE', 'config.yml'), cfg)
    if not os.path.exists(os.path.join(out, '.gitignore')):
        write(os.path.join(out, '.gitignore'), 'dist/\n')
    z = bundle(out, specs, results, s['shots'], stamp)
    print(f'{len(specs)} checklists, README, issue forms -> {out}\nquest bundle -> {z}')


if __name__ == '__main__':
    main()
