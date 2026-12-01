---
name: qa-quests
description: Write QA checks for a mod's player-facing features and turn them into FTB Quests chapters, a staging datapack and a beta checklist. Use when a feature is finished and a human has to try it in game, and before handing testers a beta.
---

# qa-quests: the human half of testing

Automated tests (`pack-test`) and screenshots (`render-harness`) cannot judge feel, motion, balance or whether a screen
makes sense. Those become **checks**: short written tests a person runs in game. `tools/qa-quests/` turns specs
(`specs/*.json`) into:

- FTB Quests chapters `qa_<id>.snbt`: a "Start here" quest with the chapter kit, then one quest per check whose task is
  a checkmark the tester ticks. Each description shows the steps, what should happen, and the automated coverage (PASS or
  FAIL for each GameTest the check names, from the last pack-test run, and the render-harness shots).
- A datapack `qa_staging` with one function per check. The first line of every check is a green click that runs
  `/function qa_staging:<spec>/<check>`: it empties the tester's inventory, builds a fresh pad far from spawn, moves them
  onto it facing +z, gives the check's kit and builds the test setup in front of them.
- A beta export (`export_beta.py`): Markdown checklists, GitHub issue forms and a zip to unzip into an instance.

## When to write checks (the final-product rule)

One check per **player-facing feature**, written when the feature is finished, not per change. No check for a bug fix
(the automated test that guards the fix is the record). A check says what a person must see or feel, and names the
automated tests that already cover the data side, so the tester does not repeat them. Prefer three clear checks over
twenty. If a thing can be judged by a GameTest or a screenshot, do that and leave only the judgement to the check.

## The spec format

```json
{"id": "items", "title": "Items", "icon": "examplemod:example_item",
 "kit": {"commands": ["/gamemode creative"], "items": ["examplemod:example_item"]},
 "checks": [{"id": "frame", "title": "The item in an item frame", "icon": "examplemod:example_item",
             "steps": ["Walk up to the frame."], "expect": ["The item is drawn flat."],
             "tests": ["examplemod_item_stays_in_chest"], "screenshots": ["example_item_on_frame"],
             "after": ["other_check_id"],
             "kit": {"items": ["minecraft:stick"]},
             "build": ["/fill ~-1 ~ ~4 ~1 ~2 ~4 minecraft:stone"], "site": "here",
             "commands": ["/say a button on the quest"]}]}
```

| Key | Meaning |
|---|---|
| `id`, check `id` | Lower case a-z, 0-9, `_`, `-` (they become function names; the generator and the test refuse others) |
| `kit` | On the spec: the rewards of the Start quest and the default staging kit. On a check: replaces the spec's for that check. `items` are given with `give @s`; `commands` run as the tester |
| `tests` | Short GameTest names (`@GameTest` method names). The generator prints PASS/FAIL from `results.json`; the `qa_specs_valid` test fails when one does not exist |
| `screenshots` | Render-harness scene names; the quest says how many are on disk |
| `after` | Check ids that must be ticked first (quest dependencies) |
| `build` | Commands run at the pad centre: `~ ~ ~` is the first air block above the grass, +z is ahead of the player |
| `site` | `"here"`: no pad, no teleport; kit and build run where the player stands (for checks that need real terrain) |
| `commands` | Reward buttons on the check's quest (for set-up that must start when the tester is ready) |

## Staging: the pad rule

Everything is in `gen.py`'s constants and echoed in its docstring.

- **Slot:** the check's number in the list of all checks (specs in file-name order, checks in order, from 0). Adding a spec
  between two others moves the later pads, which does no harm: pads are rebuilt on every click.
- **Centre:** x = 30000 + (slot % 16) * 64, z = 30000 + (slot / 16) * 64, y = 120 (the player's feet).
- **Pad:** 25 x 25 blocks, grass at y 119 over dirt at y 118, the box above it cleared to y 136 and every non-player entity in
  it killed. Pads are 64 apart, so neighbours never touch.
- **Order of work:** the click function clears the inventory and effects, heals and feeds the player, loads the pad's chunks
  (`forceload`), tags the player `qa_stage` (after removing that tag from everyone) and schedules `.../site`. A scheduled
  function runs as the server, not as the player, so `site` waits (retrying every half second) until the four corner chunks
  are loaded, lays the pad, then runs `.../player` as the tagged player: that teleports them (yaw 0, facing +z), gives the
  kit (`execute at @s`, so `@s` and `~` work in kit commands), runs the builds (`~` is the pad centre) and removes the tag.
  `site` then releases the chunks. A staging command that fails does not stop the function.
- **Not included:** research or progression reset, chat pass/fail buttons and a verdict log. They need code inside your mod;
  the tester ticks the quest instead. Add a command of your own to `kit.commands` for anything your mod must reset.
- Needs cheats (singleplayer or Open to LAN with Allow Cheats): `/function` is a permission-2 command.

## Commands

All from the kit folder; paths come from the `qaQuests` section of `workspace.config.json` (see the example config).

```
python -I tools/qa-quests/gen.py --dry-run                 # print, write nothing
python -I tools/qa-quests/gen.py --out C:/some/folder      # chapters in .../chapters, datapack in .../datapacks/qa_staging
python -I tools/qa-quests/gen.py                           # into gameInstanceDir (config/ftbquests/quests/chapters, qa-staging/)
python -I tools/pack-test/run.py --qa                      # a full pack-test run that also checks every spec
python -I tools/qa-quests/export_beta.py C:/some/folder --title "My Mod" --repo owner/repo
```

With `gameInstanceDir` empty, `gen.py` stops and asks for `--out` (or `--dry-run`). Copy the `qa_staging` folder into
`saves/<world>/datapacks/`, `/reload`, and `/ftbquests reload` (or restart) in game.

## What `run.py --qa` does

Before the server starts it writes the chapters and the `qa_staging` datapack into the run dir's world. The server then
parses every staging function; one with a command that does not parse is dropped by Minecraft and listed under PROBLEMS.
The `qa_` GameTests then check each spec: items and icons exist, named GameTests exist, kit, build and reward commands
parse, and every staging function loaded; `qa_staging_runs_as_player` also stages the sample check as a fake player
(its position is not asserted: NeoForge's fake player ignores teleports) and asserts the kit, the build and the removed tag.
`run.py --batch qa_ --qa` runs only these. If FTB Quests is loaded (its jar in
`modsDir`, `"ftbquests"` in `packTest.extraMods`) the run prints how many QA chapters it parsed; otherwise it prints that
the step was skipped. After a full run, when `gameInstanceDir` is set, the chapters are regenerated into the instance with
that run's results.

## Checklist before handing testers a build

1. Every player-facing feature has a check; none for bug fixes.
2. `run.py --qa` reports `RESULT: PASS` and no function problems.
3. `export_beta.py` for the beta pages; write your own SETUP.md (mod versions and links) next to the README it makes.
4. Say honestly in the README what has only been tested headless.
