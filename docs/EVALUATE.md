# Evaluating this kit

Exact commands from a clean copy, and what a passing result looks like. Background: `ARCHITECTURE.md`.

There are three levels. Level 1 needs nothing but this repository. Level 2 runs the real project's GameTest suite and
needs its mods' jars, which this repository does not and may not contain. Level 3 is reading.

Prerequisites: Windows, JDK 21 with `JAVA_HOME` set, Python 3.11 or newer, git. All commands run from the repository
root (called "the kit folder" in the tools' own help).
Never pipe Gradle into `tail`, `grep` or `head` (the daemon keeps the pipe open): redirect to a file and read it.

## Level 1: the tooling by itself (no other mods)

```
copy workspace.config.example.json workspace.config.json
cd mods\example-mod
.\gradlew build > build.log 2>&1
cd ..\..
python -I tools/pack-test/run.py --qa > packtest.log 2>&1
```

Set `runDirs.packTest` in `workspace.config.json` first if the default (`%USERPROFILE%/mc-runs/packtest`) does not
suit. The first run downloads NeoForge and takes several minutes.

Passing: `packtest.log` ends with `RESULT: PASS`; above it `== ERRORS (0)` and `GameTests: All 7 required tests
passed :)`. The run directory then holds `results.json` with seven tests marked `pass`. Without `--qa` there are four.

To see a failure reported: change an expected value in `tools/pack-test/src/main/java/com/example/packtest/ExampleModTests.java`, run
again, and the log names the test with its message and ends `RESULT: FAIL` (exit code 1).

Other tools that run with no other mods (each prints its own usage with `--help` or in its skill file under
`.claude/skills/`):

| Command | Passing looks like |
|---|---|
| `python -I tools/ctx/ctx.py find gametest` then `python -I tools/ctx/ctx.py get play:add-gametest` | Keys listed; the playbook printed |
| `python -I tools/qa-quests/gen.py --dry-run` | The sample spec's quest chapter and staging functions printed, nothing written |
| `python -I tools/structures/nbt.py show tools/pack-test/src/main/resources/data/packtest/structure/empty.nbt` | Size and palette of the template |
| `python -I tools/asset-audit/audit.py mods/example-mod` | One texture, marked OWN |
| `python -I tools/render-harness/run.py` | Opens a game window, writes two screenshots to the run directory, quits. Needs a display; look at the shots |

## Level 2: the real suite (needs the mods)

`suites/moving-castle` holds 1,151 GameTests for seven mods. Its `suite.json` lists the seven modules with the
version the tests were written for and their release pages, and the 27 third-party mods the last full run loaded,
with version, file name, licence and download page.

1. Put the third-party jars in one folder (a game instance's `mods` folder works) and set `modsDir` in
   `workspace.config.json` to it.
2. Supply the seven modules, at the versions in `suites/moving-castle/README.md`, either way:
   - the release jar from each module's GitHub Releases page, in the same `modsDir` (the simple way; the reference
     run was done like this), or
   - source: clone each into `mods/<module folder>`, check out the tag of that version, build each with
     `.\gradlew build > build.log 2>&1`. Set `packTest.modulesDir` if they live elsewhere. A build under
     `modulesDir` wins over an installed jar.
3. Check, then run:

```
python -I tools/pack-test/run.py --suite suites/moving-castle --check-mods
python -I tools/pack-test/run.py --suite suites/moving-castle > suite.log 2>&1
```

`--check-mods` prints one line per module and per mod: `ok` (with a note when your version differs from the
manifest's), or `MISSING` with name, version, file, licence and where to get it; exit code 1 when anything is missing.
A run with something missing stops before Gradle starts with the same lines and `RESULT: FAIL (could not assemble the
mods; see above)`.

Passing: `suite.log` ends with `RESULT: PASS`, with `== ERRORS (0)` from the datapack check. A handful of tests may be
listed as `FLAKY` (failed in the full run, passed when run again alone); they do not fail the run and are counted in
`flaky.log`. The reference run is recorded in `suites/moving-castle/README.md`. One batch only:
`--batch <prefix>` (for example `--batch bases_`); one test: `--only <test name>`.

What a different result means:

| You see | Meaning |
|---|---|
| `required mods not found` | A dependency of a dependency is absent; it is named. Add it to `modsDir` |
| `THE TESTS DID NOT COMPILE`, then `RESULT: FAIL (the tests did not compile)` | A module or mod jar whose version differs from the one the tests were written for (they call the mods' classes directly). The classes and first error lines are listed; `--check-mods` shows which version differs |
| `PROBLEMS IN THE LOG` | A mod failed to load or a datapack failed; no test verdict is meaningful until that is fixed |
| Tests failing twice | Real failures against your versions |

## Level 3: what cannot be run from here

- The modules' sources are in their own repositories; this kit carries the tests and the tooling, not the mods.
- The reference harness needs original 1.7.10 jars you supply; without them it runs vanilla Forge 1.7.10 only.
- The research audit and the text-style lint are specific to the host mod and are not in the kit.
- Looks, motion, feel, balance and multiplayer have no automatic verdict anywhere in this set-up. The QA quest
  generator only organises the human's checks.
- Token costs in `ARCHITECTURE.md` come from the project's own transcripts, which are not published. `tools/usage.py`
  reproduces the report on your own.

## Questions an evaluation could ask

1. Do the tests assert behaviour, or only that code ran? Read a few classes in `suites/moving-castle/src`.
2. How much of each mod do they reach? There is no coverage measurement; that is a known gap.
3. Is the flaky rule hiding order dependence? `flaky.log` and a few repeated full runs answer it.
4. Does a builder's packet hold enough to do the task without guessing? `templates/` has the brief form;
   `python -I tools/ctx/ctx.py pack <brief>` shows what a builder would start from.
5. Are the weaknesses in `ARCHITECTURE.md`, section 7, the right list?
