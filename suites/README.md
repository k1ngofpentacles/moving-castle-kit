# Test suites

A **suite** is a folder that holds a whole set of GameTests for a group of mods, plus the list of everything needed to
run them. The runner (`tools/pack-test/run.py`) compiles a suite in place of its sample tests:

```
python -I tools/pack-test/run.py --suite suites/<name> --check-mods    # what is needed, what is there
python -I tools/pack-test/run.py --suite suites/<name>                 # build, load, run, print RESULT
```

`packTest.suite` in `workspace.config.json` sets a default, so `--suite` can be left out.

## What a suite folder holds

| Path | What |
|---|---|
| `suite.json` | The modules under test, the manifest of third-party mods, and the settings below |
| `src/main/java` | The test mod: its `@Mod` class, the `@GameTestHolder("packtest")` classes, support code |
| `src/main/resources` | Its `META-INF/neoforge.mods.toml` (mod id `packtest`), structure templates and test data |

A suite never holds a jar. Third-party mods are named in the manifest and fetched by whoever runs it.

## suite.json

| Key | Meaning |
|---|---|
| `modules` | The mods under test: `{"name": folder, "modId": id, "repo": url, "optional": false}`, plus `"note"` (printed in place of an empty `repo`). Each is taken from `<packTest.modulesDir>/<name>/build/libs` (newest jar) when it is built there, else from `modsDir` as an installed release jar |
| `mods` | The manifest: every other mod the last full run loaded, `{"modId", "name", "version", "file", "licence", "source"}`, plus optional `"optional": true` and `"note"`. Written by `import_suite.py --manifest`. It is what `--check-mods` and the missing-mod messages print. The server loads the dependency closure it computes from the jars themselves; the manifest is the shopping list, not the loader's input |
| `extraMods` | Mod ids loaded although no module requires them (integrations the tests exercise) |
| `skipMods` | Mod ids never loaded, even as someone's optional dependency |
| `namespaces` | Mod ids whose datapack files are checked; empty = the modules |
| `logTokens` | More lower-case words that mark a log `ERROR` line as belonging to the modules |
| `jarInJar` | `{"jar": glob, "entry": glob}`: libraries nested inside a loaded jar that the tests compile against; extracted to `<run dir>/compile-libs` on each run, never committed |
| `timeoutSeconds` | Server time limit for one run |

## Pointing the runner at your jars

Two settings in `workspace.config.json`:

- `modsDir`: a folder of mod jars (a game instance's `mods` folder works as it is; nothing in it is changed). Every
  third-party mod of the manifest is looked up here by mod id, not by file name, so a newer file is accepted and
  `--check-mods` says when its version differs from the one the suite was last run with.
- `packTest.modulesDir`: where the modules' project folders are (default `mods/` in the kit). Leave a module unbuilt
  and put its release jar in `modsDir` instead, and that jar is tested.

When something is missing the run stops before Gradle starts and names each mod, the version the suite was run with,
its file name, its licence and where to get it.

## Publishing tests into a suite

Tests are normally written next to the mods, not here. `tools/pack-test/import_suite.py` copies them in and refuses a
copy that carries private details:

```
python -I tools/pack-test/import_suite.py suites/<name> --from <folder with src/main> [--exclude Class,...] [--deny WORD]
python -I tools/pack-test/run.py --suite suites/<name>
python -I tools/pack-test/import_suite.py suites/<name> --manifest
```

Run the three in that order before each push: the copy, a full run that passes, then the manifest written from what
that run loaded.

## Licences

The test sources are your own code and take the kit's licence unless the suite says otherwise. They compile against
other people's mods; that needs their jars on your machine and gives no right to redistribute them. Keep it that way:
no jar, no decompiled source and no extracted asset of a third-party mod in a suite.
