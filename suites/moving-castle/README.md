# Suite: moving-castle

The GameTests of seven NeoForge 1.21.1 mods that are developed together: a small shared library and six ports of
older magic add-ons onto the mod Thaumaturge. Format of this folder: `../README.md`.

| Module folder | Mod id | Version tested | Repository (jar: its Releases page) |
|---|---|---|---|
| `castle-lib` | `castlelib` | 0.2.0 | https://github.com/k1ngofpentacles/castle-lib |
| `aspect-interpreter` | `aspect_interpreter` | 1.11.2 | https://github.com/k1ngofpentacles/aspect-interpreter |
| `forbidden-magic-thaumaturge` | `forbiddenmagic` | 0.2.12 | https://github.com/k1ngofpentacles/forbidden-magic-thaumaturge |
| `thaumic-concilium` | `thaumicconcilium` | 0.33.2 | https://github.com/k1ngofpentacles/thaumic-concilium |
| `thaumic-horizons` | `thaumichorizons` | 0.12.4 | https://github.com/k1ngofpentacles/thaumic-horizons |
| `gadomancy` | `gadomancy` | 0.17.3 | https://github.com/k1ngofpentacles/gadomancy |
| `thaumic-bases` | `thaumicbases` | 0.15.2 | https://github.com/k1ngofpentacles/thaumic-bases |

The tests call the mods' classes directly, so they belong to exactly these versions: with a newer or older module jar
some classes may not compile, and the runner then names them. Some of these versions are GitHub pre-releases.

Players: install each mod from the latest stable Release on its repository's Releases page. The `main` branches are
development and can be ahead of what this suite was last run against.

## Licence

The test sources in this folder are MIT (`LICENSE` here, the same text as the kit's). They compile against the mods
in the manifest, each under its own licence; none of those mods is covered by this licence or included here.

## Size

133 test classes, about 58,000 lines, 1,156 GameTests (1,151 test methods; a few run in more than one variant), plus
the static datapack check over all seven mods. Test classes are named after the project's work steps
(`Phase5bMinigameTests`, `BasesB4Tests`, `GadomancyG2Tests`), not after features; the test method names say what is
checked.

## What it needs

- The seven modules, each either built under `packTest.modulesDir` or as a release jar in `modsDir`.
- The 27 third-party mods in the `mods` list of `suite.json`, in `modsDir`. Several are All Rights Reserved
  (Thaumaturge, the FTB mods, Witchery and its add-ons, Domino Trees): get each from its own page; none may be
  redistributed, and none is in this repository.
- `kubejs` and `rhino` must not load (their player-join hook breaks GameTest's mock players); the suite skips them
  even when `modsDir` has them.

`python -I tools/pack-test/run.py --suite suites/moving-castle --check-mods` lists all of it as ok or MISSING.

## Last full run

2026-12-01, from a clean copy of this repository, every module as its release jar in `modsDir`, against the versions
above and in the manifest: 36 jars loaded, datapack check 0 errors and 11 warnings (guarded references), 1,156
GameTests, `RESULT: PASS`. One test failed in the full run and passed when run again alone (reported FLAKY):
`subject_damage_follows_the_original_formula`. Earlier runs the same day flickered on
`bolts_hit_only_their_kind`, `gear_weakness_three_strikes_three_of_four` and
`nightmare_plane_shift_carries_the_horse_and_any_rider` instead, and two runs had none. About a quarter of an hour on
a warm Gradle cache.

## Left out

`QaSpecTests` is not in this copy: it reads the project's QA quest files, which are not published. The kit's own
sample (`tools/pack-test/src`, run with `--qa`) shows the same check on the sample spec.

## Where the tests come from

They are written in the project's working copy and copied here by `tools/pack-test/import_suite.py` before a push, so
this folder is a snapshot. The date of the last full run above is the date of the snapshot. Comments in the tests
refer to the project's internal records (design notes, decisions, step names) that are not part of this repository.
