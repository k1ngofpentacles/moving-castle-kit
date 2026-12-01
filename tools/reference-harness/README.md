# Reference harness

A Forge 1.7.10 client that loads the original release jars of mods you supply and screenshots scripted scenes, so a port
can be compared with the original. The scene format mirrors the render harness (`tools/render-harness`), so the same
scene names line up shot against shot. How to run it is in `.claude/skills/reference-harness/SKILL.md`; this file is for
whoever maintains it.

**The kit ships no mods.** Put the original jars in `referenceHarness.jarsDir` (default `reference/jars/legacy-1.7.10`)
yourself. With nothing configured it runs vanilla Forge 1.7.10 plus the harness mod, which is what `scenes/example.json`
uses.

## Licence rule

Screenshots made with other people's mods are local comparison material. Never commit, publish or ship them (the
`.gitignore` blocks `*.png`, `*.gif` and every jar except the Gradle wrapper), and never copy their art into your own
mod. Showing one to a collaborator locally, as "from the original", is fine. The harness reads and renders those jars
at run time only; it contains none of their code (anything that touches an original mod's classes goes in by reflection).

## Configuration

`referenceHarness` section of `workspace.config.json` (see the `_comment_referenceHarness` key in the example):

| Key | Meaning |
|---|---|
| `jarsDir` | Folder with the original jars, searched by file name, not recursively. Default `reference/jars/legacy-1.7.10` |
| `load` | File-name prefixes always loaded (`"SomeMod-1.7.10"` matches `SomeMod-1.7.10-2.0.jar`). Every prefix must match a jar |
| `mavenMods` | Maven coordinates fetched at run time into the mods folder, without transitive dependencies. Default none |
| `mavenRepos` | Extra repository URLs for those coordinates (the GTNH Maven is always on) |

Command line: `--with PREFIX` (more jars, repeatable), `--run-dir PATH` (default `runDirs.referenceHarness`; keep it
outside the kit), `--no-daemon`.

Example of an optional integration: an accessory-slot mod (Baubles). Put `"com.azanor.baubles:Baubles:1.0.1.10"` in
`mavenMods` (it is on the GTNH Maven). When that mod is loaded, a scene's `player.baubles` fills its slots
(`{"amulet": id, "ring": id, "ring2": id, "belt": id}` or an array); when it is not, the key is ignored. The harness
reaches it only by reflection (`ReferenceHarness.baublesOf`), so nothing is compiled against it. Do the same for any
other mod: reflection, never a compile dependency, and only when the mod is present.

## How it is put together

- **RetroFuturaGradle 1.4.9** (GTNH Maven), Gradle 8.14.3 wrapper, run by JDK 21. RFG 2.x needs Gradle 9 and Java 25 to
  run Gradle, so it is not used. RFG pins Forge 1.7.10-10.13.4.1614 and MCP `stable_12`; `build.gradle` states them.
- **Obfuscated run.** `runObfClient` reobfuscates the harness mod to SRG names and runs vanilla 1.7.10 plus Forge
  universal with launchwrapper, as a real install would, so original release jars load unchanged (coremods included).
  The game directory is `<run dir>/obfuscated`. RFG wipes and refills `obfuscated/mods` from the `referenceMods`
  configuration (`mavenMods`) and `<run dir>/mods` (filled by `run.py`).
- **Java 8.** Compiling and running use a Java 8 toolchain (vendor Adoptium). Gradle's foojay resolver normally downloads
  one. If that download fails, unpack a JDK 8 into `~/.gradle/jdks/jdk8u<build>` (under `GRADLE_USER_HOME` instead when you set it) (any Temurin 8 zip from adoptium.net,
  checksum checked): `run.py` points `JAVA8_HOME` at the newest `jdk8u*` there, and `gradle.properties` makes Gradle use
  it before provisioning. Or set `JAVA8_HOME` yourself.
- **Player identity.** The run task's default user "Developer" makes RFG look up a real account at Mojang (a real skin in
  every shot). `build.gradle` sets `Harness` and its offline UUID on the run task: no lookup, the default skin. The UUID
  is the offline UUID Minecraft derives from the name (`UUID.nameUUIDFromBytes("OfflinePlayer:Harness")`).
- **Run dir.** Everything the run writes, including Gradle's build and project cache (`gradle-build`, `gradle-cache`), is
  under the run dir, so the kit folder stays clean.

## Harness mod (`src/main/java/com/example/referenceharness/`)

- `ReferenceHarness`: the scene runner (client tick) and a queue of work for the integrated server thread (server tick):
  teleport, dressing, commands. Inactive unless the system property `harness.script` names a scene file.
- `HarnessCommand`: `/harness fill|clear|drop|update|tile`, because 1.7.10 has no `/fill` and no `/kill @e[...]`.
- `Recorder`: frame recording (`record` key) to a strip, a GIF and frame files, plus the sound log.

## Scenes

`scenes/example.json`: a held diamond sword, then a furnace placed in front of the camera (vanilla content only).
Format: as `tools/render-harness/scenes/README.md` with the differences in the skill (ids, coordinates, no off hand).

## Quirks

- **Coordinates.** The flat world (`2;7,2x3,2;1;`: bedrock, two dirt, grass; no villages) has its grass top at y 4. The
  player stands at (0.5, 4, 0.5) facing south, flying. A block at y 3 is the grass layer. Compared with the 1.21 harness
  (floor at y -61), y 3 here is y -61 there.
- **No off hand.** Scenes that use one in the 1.21 script need a scene of their own.
- **Holding use.** 1.7.10 stops using an item when the use key is not held, so `use_hold` on the player presses the use
  key binding (without touching the real mouse) until `use_release` or the next scene. On the dummy it sets the
  "eating" flag, which `EntityOtherPlayerMP` turns into item use.
- **HUD overlays.** Some mods draw their overlay only while `mc.inGameHasFocus` is set. A `hud: true` scene sets that field
  every tick without grabbing the mouse.
- **Grass regrows** in pits dug with `/harness fill ... air` (vanilla grass spread): later shots may show a stray patch.
- Item ids are the 1.7.10 registry names, case-sensitive (`minecraft:diamond_sword`, `ModId:ItemName@meta`). Entity types
  are `ModId:Name` (FML's `ModId.Name`) or vanilla names (`Zombie`).
- The first run downloads Minecraft, Forge and MCP and decompiles and recompiles Minecraft (a few minutes). Later runs
  take about a minute. Master volume is 0.001 so that sounds still reach the log without making noise.

## Not exercised by the sample scene

Armour slots, `baubles`, `nbt` items, `swing`, actions on the dummy, third-person cameras, `record` and the sound sync
exist and are inherited from a harness that was used on real mods, but `example.json` uses none of them. Check the first
shot that does.

- RFG keeps its Minecraft build cache in `tools/reference-harness/build/rfg` (about 100 MB, gitignored) whatever the run
  dir is, and the Gradle daemon holds two jars there open: delete the folder after the daemon has exited, or run with
  `--no-daemon` to be able to delete it at once.

## Run status

- `scenes/example.json` with no jars configured (vanilla Forge 1.7.10 plus the harness), `--run-dir` outside the kit:
  ran to completion twice and wrote both screenshots (a sword in the first-person hand, a furnace placed in front).
- **Not run from a clean folder.** It ran from the kit inside the workspace, on a machine whose Gradle user home already
  held the RFG, Minecraft 1.7.10 and JDK 8 downloads of earlier runs, so the first-download path (foojay JDK 8
  provisioning, the first decompile) was not exercised from nothing. Not run: loading real original jars (`load`,
  `--with`), `mavenMods`/`mavenRepos`, the `baubles` key, `record`.
