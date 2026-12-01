---
name: reference-harness
description: Play scripted scenes in a Forge 1.7.10 client running the ORIGINAL release jars of the mods you are porting, and screenshot them, as reference shots to compare a port against. Use when porting something visual (item renders, held poses, block models, mobs, HUDs) to see how the original looked, next to /render-harness.
---

# reference-harness: the original, in a 1.7.10 client

`tools/reference-harness/` launches a Forge 1.7.10 client (RetroFuturaGradle's obfuscated run) with the original
release jars you put in `referenceHarness.jarsDir` (default `reference/jars/legacy-1.7.10`), creates a fresh superflat
creative world at noon (clear weather, no mobs, daylight cycle off), plays each scene of a JSON script, screenshots it
(960x540) and quits by itself. **It opens a game window on your desktop for about a minute** (the first run longer: it
downloads Minecraft 1.7.10, Forge and MCP and decompiles them). Run one harness window at a time; check that no other
Minecraft window is open. With no jars configured it runs vanilla Forge 1.7.10, which is how you test the setup.

## Run

From the kit folder, in the background, output to a log:

```
python -I tools/reference-harness/run.py tools/reference-harness/scenes/example.json > ref.log 2>&1
python -I tools/reference-harness/run.py my-scenes.json --with SomeMod-1.7.10 --run-dir D:/runs/ref > ref.log 2>&1
```

Options: `--with PREFIX` (a jar in `jarsDir` by file-name prefix, repeatable, on top of `referenceHarness.load`),
`--run-dir PATH` (default `runDirs.referenceHarness`; keep it outside the kit), `--no-daemon`. Use forward slashes in a
path under a POSIX-style shell. Configuration (`jarsDir`, `load`, `mavenMods`, `mavenRepos`) is the `referenceHarness`
section of `workspace.config.json`; see `tools/reference-harness/README.md`.

Shots land in `<run dir>/obfuscated/screenshots/<scene>.png`; a copy is kept in `<run dir>/obfuscated/kept/<scene file>/`
because the next run wipes `screenshots/`. Logs: `<run dir>/obfuscated/logs/fml-client-latest.log`, Gradle output
`<run dir>/console.log`.

1. **Read the shots** with the image reader and compare them with the `/render-harness` shots of the same scene names:
   size, placement, facing, colours, animation pose. State what each shows in your notes.
2. **Licence.** Reference shots show other people's mods. They are local comparison material: never commit, publish,
   attach to a release page or ship them, and never copy their art into your own mod. Show them to a collaborator
   locally, saying they are from the original. The kit ships no jars.

## Scene script

Same format as the render harness (`tools/render-harness/scenes/README.md`): `{"scenes": [...]}`, keys `name`, `camera`
(`first`, `third_front`, `third_back`), `wait`, `hud`, `player`, `dummy`, `entities`, `commands`, `actions`, `record`,
`sync`. Keep the same scene names as the port's script so the pairs line up. Differences:

- **Ids** are 1.7.10 registry names, case-sensitive: `"minecraft:diamond_sword"`, `"ModId:ItemName"`; `@meta` for a
  damage value (`"ModId:Thing@1"`); `{"item": "...", "nbt": "{json nbt}"}` for NBT. Entities: `"ModId:Name"` or vanilla
  names (`"Zombie"`). Look the names up in the original's source (the string passed to `GameRegistry.registerItem /
  registerBlock`, `registerModEntity`).
- **Coordinates:** the player stands at (0.5, 4, 0.5) facing south (yaw 0), flying; the flat world's grass layer is y 3.
  **y 3 here is y -61 in the 1.21 harness.**
- **No off hand.** `offhand` is ignored: give an off-hand item a scene of its own.
- **Loadout:** `mainhand`, `head|chest|legs|feet`, `slots` (`{"1": id}`: other hotbar slots), and `baubles` (player only,
  only when an accessory-slot mod, Baubles, is loaded: `{"amulet","ring","ring2","belt"}` or an array).
- **Commands** run on the server as the player (cheats on). 1.7.10 has no `/fill` and no entity selectors, so the harness
  adds `/harness fill x1 y1 z1 x2 y2 z2 <block> [meta]` (absolute, at most 4096 blocks), `/harness clear` (every
  non-player entity), `/harness drop x y z <item[@meta]> [nbt]` (a still item entity), `/harness update x1 y1 z1 x2 y2 z2`
  (resend tiles after `/setblock ... {nbt}`) and `/harness tile x y z` (log a tile entity's data). Blocks stay for later
  scenes: start a scene that builds something with a `/harness fill ... air`.
- **Actions** at tick `at`, on the player or `"target": "dummy"`: `command` (`"command": "/..."`), `swing`, `use_hold`,
  `use_release`, `select_slot` (`"slot": 1`, player only). A new scene releases any hold.
- Entities also take `"spawn": true` (the mob's own spawn finalisation), `head|chest|legs|feet`, `"nbt"`, `"walk": 0.7`
  (a faked limb-swing; they run no AI).
- **Recording** (`record`): `<name>_strip.png` contact sheet (read this one), `<name>.gif` (for a person), `<name>_frames/`,
  and `<name>_sounds.json` (sounds the client started, with `sync` checks). Read the strip, not the GIF.

## Optional integrations

Anything that needs an original mod's own classes goes in by reflection, only when that mod is present (the accessory-slot
`baubles` key is the example: `ReferenceHarness.baublesOf`). Add new state as a `/harness` subcommand or a loadout key
that reflects into the mod; do not compile against the original jars.

## Limits

One screenshot per scene unless it has `record`. The skin is the default one (offline UUID of `Harness`). Particles are
cleared between scenes; name tags, toasts and chat are hidden. Server behaviour is not tested here. A harness pass is not
a check that the port is right: it is a picture of the original to put beside yours.
