---
name: pack-test
description: Run the headless GameTest server over your mods and their dependencies, read its RESULT, and add tests. Use before handing a build to anyone, and after every gradlew build.
---

# pack-test: the headless GameTest runner

`tools/pack-test/` starts a NeoForge 1.21.1 GameTest server (no window, no player) that loads the newest jar of each
mod you list, plus the mods they depend on from your game instance's `mods` folder. It checks your datapack files
against what the server really loaded, runs every GameTest, and prints one `RESULT: PASS` or `RESULT: FAIL`.

## Set up once

In `workspace.config.json` (copy `workspace.config.example.json`):

| Key | Meaning |
|---|---|
| `runDirs.packTest` | The server's game directory (world, logs, report). Keep it outside the kit |
| `modsDir` (or `gameInstanceDir`) | Where dependencies come from. **Empty is fine**: only your own jars load |
| `packTest.modules` | Folders under `mods/` to test. Empty = every folder with a jar in `build/libs` |
| `packTest.extraMods` | Mod ids from `modsDir` to always load, with their dependencies |
| `packTest.skipMods` | Mod ids never loaded (a client-only mod something lists as a dependency) |
| `packTest.namespaces` | Mod ids whose datapack files and items and blocks are checked. Empty = the tested mods |

Build the mod first (`.\gradlew build > build.log 2>&1` in its folder): the runner tests the jar, not the source.

## Run

From the kit folder, redirecting to a log file (never pipe Gradle into `tail`, `grep` or `head`):

```
python -I tools/pack-test/run.py > packtest.log 2>&1
python -I tools/pack-test/run.py --batch mymod_ > packtest.log 2>&1
```

The first run downloads NeoForge and takes several minutes; later runs take about a minute. Options:
`--batch PREFIX[,PREFIX]` runs only tests whose batch name starts with a prefix, plus the static datapack check
(`--no-static` leaves that out); `--run-dir PATH`; `--from-pack` tests the jars installed in `modsDir` instead of your
builds; `--keep-mods` tests the run dir's `mods` folder as it is; `--module-root PATH` takes a module's jar from
`PATH/build/libs`; `--extra ID` loads one more mod from `modsDir`; `--no-daemon`; `--no-rerun`.

## Suites

A suite is a folder with its own test sources and a manifest of the mods they need (`suites/README.md`). With
`--suite suites/<name>` (or `packTest.suite` in the config) the runner compiles that suite in place of the sample
tests, takes each module from `<packTest.modulesDir>/<name>/build/libs` or, when it is not built there, from `modsDir`,
and stops with the name, version, licence and source of every mod that is missing. `--check-mods` prints that list
without running anything. `tools/pack-test/import_suite.py` copies tests into a suite and writes its manifest.

## Read the result

The log ends with `RESULT: PASS` or `RESULT: FAIL`. In order, it prints:

- `PROBLEMS IN THE LOG`: a mod that failed to construct, a datapack that failed to load, a crash. Fix these first;
  no test ran if the server did not reach them ("No packtest report").
- `ERRORS (n)` and `WARNINGS (n)` from the datapack check (`packtest-report.txt` in the run dir). Errors fail the run.
  Warnings are dangling references in files that carry `neoforge:conditions`, which may be guarded on purpose.
- `BEHAVIOUR TESTS`: a tally line per test that logs `Pack test: N things tested, M problems`.
- `GameTests:` the count, then each failing test by name with its message. A failed test is run again alone, once: one
  that then passes is reported `FLAKY` (kept in `flaky.log`) and does not fail the run. A test that fails twice is real.

`results.json` in the run dir lists each GameTest as `pass`, `fail` or `not run` (a filtered `--batch` run does not
rewrite it). Details: `logs/latest.log`, `console.log`.

## What the datapack check covers

For every mod in `packTest.namespaces`: items, blocks, entity types, enchantments and tags that your JSON files name
exist; recipe files loaded; no file shadows another mod's data path; every registered item and block has an `en_us`
name. A conditioned file gets warnings instead of errors.

## Add a test

Follow `play:add-gametest` (`docs/playbooks/add-gametest.md`). Short form: copy
`tools/pack-test/src/main/java/com/example/packtest/ExampleModTests.java`, give your tests a batch starting with your mod id
(`batch = "mymod_blocks"`), end each with `TestSupport.done(helper, problems)`, and make sure it fails when what it
compares against is empty. Re-run with `--batch mymod_`. The sample tests name `examplemod`: when you rename the
template mod, edit or delete them.

## What it cannot cover

Anything visual (models, textures, animation, GUI), feel and balance, sound, client-only code, multiplayer and
networking (fake players have no connection), other mods' behaviour you do not load, and performance. Hand those to a
human, or to a client harness. A pass means the server loaded, your data resolves, and the tests you wrote passed.
