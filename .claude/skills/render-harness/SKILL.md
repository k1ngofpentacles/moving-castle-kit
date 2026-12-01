---
name: render-harness
description: Play scripted scenes in a real game client and screenshot them, to check item models, held and worn rendering, poses, first-person views, block animation and particles before handing a build to anyone. Use whenever a change affects how something looks or moves, and to reproduce a visual bug report.
---

# render-harness: scripted client screenshots

`tools/render-harness/` launches a NeoForge 1.21.1 client with your mods (plus the mods they depend on from `modsDir`),
creates a fresh superflat creative world at noon, plays each scene of a JSON script, saves a screenshot per scene and
quits by itself. **It opens a game window on your desktop for a minute or two** (the first run longer: it downloads the
game assets). Run one harness window at a time: check no other Minecraft window is open first.

## Run

Build the mod first (`.\gradlew build > build.log 2>&1` in its folder): it loads the newest jar in each module's
`build/libs`. Then from the kit folder, redirecting to a log file:

```
python -I tools/render-harness/run.py tools/render-harness/scenes/example.json > render.log 2>&1
python -I tools/render-harness/run.py my-scenes.json --run-dir D:/runs/render > render.log 2>&1
```

Options: `--run-dir PATH` (default `runDirs.renderHarness` in `workspace.config.json`; keep it outside the kit),
`--from-pack` (jars installed in `modsDir`), `--keep-mods` (reuse the run dir's `mods`), `--module-root PATH`,
`--extra ID`, `--no-daemon`. Use forward slashes in a path under a POSIX-style shell: backslashes are eaten.
Mods whose ERROR lines are printed: `renderHarness.reportMods` (mod ids), else the mods under test
(`packTest.modules`). With `modsDir` empty only your own jars load.

## Where the shots land

`<run dir>/screenshots/<scene name>.png` (960x540). Recordings add `<name>_strip.png`, `<name>.gif`, `<name>_frames/`
and `<name>_sounds.json`. The run's files are also copied to `<run dir>/kept/<scene file name>/`, because the next run
wipes `screenshots/`. The log is `<run dir>/logs/latest.log`, the Gradle output `<run dir>/console.log`.

## Read the shots

Open each PNG with the image reader and judge it as a player would: is the thing there, the right size, facing the
right way, readable in first and third person, from front, side and back? A missing model shows the purple-black
cube. State what each shot shows in your notes. For motion read the `_strip.png` contact sheet, not the GIF. A harness
pass is not an in-game pass: feel, timing between frames and multiplayer still need a person.

## Write a scene

Copy `tools/render-harness/scenes/example.json` and edit. The format (camera, player pose and loadout, dummy
player, client and server entities, commands, actions, recording, sound sync, block-animation camera presets, hooks
for your own mod's scene actions) is in `tools/render-harness/scenes/README.md`. Habits that save runs: start each
scene that builds something with a `/fill ... air` of its area; put a stone wall behind a small subject for contrast;
release every `use_hold`; take the shot at a `wait` of 3 to 5 ticks for particle bursts and 12 or more for a settled
pose.

## Limits

One screenshot per scene, plus motion only through `record` (cap 120 frames, low resolution). The camera is the local
player (use a `dummy` to see a pose from outside). The skin is a default one. No shaders. Server behaviour (damage,
costs) belongs in `pack-test`.
