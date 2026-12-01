# Scene scripts for the render harness

A scene file is JSON: `{"scenes": [ {...}, {...} ]}`. The harness plays the scenes in order in one fresh superflat
creative world (noon, peaceful, the player flying at 0.5 -60 0.5, standing on the floor at y -61) and writes one PNG per
scene (plus optional frame recordings) to `<run dir>/screenshots/`. `example.json` is a working sample for the template
mod; `_template_block_anim.json` films a vanilla block from six camera positions.

## Scene keys

```json
{"name": "file_name", "camera": "first" | "third_front" | "third_back", "wait": 20, "hud": false,
 "player": {"yaw": 0, "pitch": 0, "mainhand": "id", "offhand": "id", "head|chest|legs|feet": "id",
            "hotbar": {"1": "id"}},
 "dummy":  {"distance": 2.6, "turn": 0, "pitch": 0, "...the same loadout keys...": "..."},
 "entities": [{"type": "ns:id", "distance": 3, "side": 0, "turn": 0, "mainhand": "id", "nbt": "{...}", "walk": false}],
 "commands": ["/setblock 0 -60 4 minecraft:stone"],
 "actions": [{"at": 2, "type": "swing", "target": "dummy"}],
 "record": {"start": 10, "frames": 24, "every": 2, "scale": 0.5}}
```

| Key | Meaning |
|---|---|
| `name` | The screenshot file name (`<name>.png`). Required |
| `camera` | The camera is always the local player: `first` (default), `third_front` (looks back at the player), `third_back` |
| `wait` | The scene tick at which the screenshot is taken (default 20, 20 ticks = 1 s). 3 to 5 catches a burst of particles; 12 or more a settled pose |
| `hud` | `true` keeps the HUD (boss bars and the like); default hides it. Name tags and toasts are always hidden |
| `player` | `yaw` (0 faces south +z, 90 west, 180 north, -90 east), `pitch` (positive looks down), the held and worn items, `hotbar` slots |
| `dummy` | A client-side player standing `distance` blocks in front of the camera, facing it (`turn` 90 = its left side, 180 = its back). For side and front views of a pose |
| `entities` | Client-side mobs of any type in front of the camera (`side` moves one to the camera's right). No AI: they hold still, unless `"walk": true` drives their limb animation. `nbt` is SNBT merged into the entity |
| `commands` | Run on the server as the player (permission 4, at 0.5 -60 0.5 facing south) when the scene starts. Blocks stay for later scenes: start each scene that builds something with a `/fill ... air` of its area and `/kill` stray entities |
| `server_commands`, `server_spawn`, `wait_server_ticks` | Server-side work: more commands; `{"type", "pos": [x,y,z], "nbt", "finalize": true, "yaw"}` spawns a real server entity (one object or an array; `finalize` gives mobs their gear); a floor on `wait`. Server entities are discarded before the next scene. Monsters vanish on peaceful: `/difficulty easy` persists |
| `actions` | Run at scene tick `at` on the player or `"target": "dummy"` |
| `record` | Frame recording, below |

An item is `"namespace:id"` or an object `{"item": "ns:id", "components": {"ns:component": value}}` (data
components in their JSON form).

Built-in actions: `swing` (`"hand": "off"`), `command` (`"value": "/..."`, run on the server at that tick, to start
something mid-recording), `use_hold` / `use_release` (hold the use key: the client really uses the main hand item),
`attack_hold` / `attack_release`, `sneak_hold` / `sneak_release`, `main_arm` (`"arm": "left"|"right"`), `select_slot`
(`"slot": 1`; put items there with `hotbar`), `sysprop` (`"key"`, `"value"`: a development override your mod reads at
render time). **Release every hold**, or the next scenes inherit it.

## Recording motion

`"record": {"start": 5, "frames": 24, "every": 1, "scale": 0.5}`: `start` is the scene tick of the first frame,
`frames` (default 24, cap 120), `every` is client ticks between frames (1 = 20 fps), `scale` the output scale. Outputs:

- `<name>_strip.png`: contact sheet, 6 frames a row, 240x135 each. **Read this one** to judge motion.
- `<name>.gif`: looping animation, for a person.
- `<name>_frames/000.png, ...`: the frames at the scaled size.
- `<name>_sounds.json`: every sound the client started while recording (tick, frame, id, volume, distance) and any
  markers. In the strip, an orange bar across the top of a frame means a sound started in it, a cyan bar across the
  bottom means a marker.

Sync check: `"sync": [{"marker": "contact", "sound": "block.stone", "tolerance": 1}]` compares each marker with the
nearest sound whose id contains `sound`; `run.py` prints `SYNC <scene> <marker>~<sound>: PASS|FAIL offsets [...]`
(positive = sound late). Markers come from a hook (below). Markers only count in scenes with `record`.

## Camera presets for block animation

For anything that moves on a block (a beam, a book, a fan). A preset is a `/tp @s x y z yaw pitch` plus the matching
`player.yaw/pitch` and a `record` block. `_template_block_anim.json` has six, for a block at X Y Z = 0 -60 4 (centre
cx = X+0.5, cz = Z+0.5, floor at Y-1); edit the block id and coordinates for yours.

| Preset | Camera feet | Yaw | Distance | Use |
|---|---|---|---|---|
| `close_n` | cx, Y, cz-1.5 | 0 (looks south) | 1.5 | the motion itself; start here |
| `close_e` | cx+1.5, Y, cz | 90 (looks west) | 1.5 | the second axis |
| `close_s` | cx, Y, cz+1.5 | 180 (looks north) | 1.5 | the far face |
| `close_w` | cx-1.5, Y, cz | -90 (looks east) | 1.5 | the other side |
| `above` | cx, Y+2, cz-1 on a barrier at Y+1 | 0 | 3.3 (pitch 72) | footprint, sweep, anything radial |
| `far_n` | cx, Y, cz-5 | 0 | 5 | context, never motion |

The pitch aims at the block's centre from the eye (feet + 1.62): `atan2(feet_y + 1.62 - (Y + 0.5), horizontal distance)`,
so 36.7 at 1.5 blocks and 12.6 at 5. Defaults for the recording: `start` 10 (the chunk and block entity have synced),
`frames` 24, `every` 2, `scale` 0.5, `wait` = start + frames x every + 4; for a fast flicker use `every` 1, for a slow
sweep 3 to 5 with more frames.

- Work out which side the motion happens on (a facing, a beam direction) and film that side. When unknown, run all four
  `close_*` presets once and read the four strips: cheaper than a second round.
- Judge motion only from `close_*`. At 3 blocks a block is about 60 px in a strip frame and a few pixels of movement
  are lost. If a close view still hides it, go closer, or put a contrasting wall (`/fill` quartz or black concrete) one
  block behind.
- `above` stands on a barrier, the one preset that changes the arena; every scene starts with a `/fill ... air` of the
  whole arena, which removes it.

## Hooks (scene support for your own mod)

The harness ships the interface and no implementation. All are public static lists or maps on `RenderHarness`:

| Hook | Type | Use |
|---|---|---|
| `ACTIONS` | `Map<String, BiConsumer<LivingEntity, JsonObject>>` | a new `"type"` for scene `actions` |
| `DECORATORS` | `List<BiConsumer<ItemStack, JsonObject>>` | run on each loadout item given as an object: read your own keys and change the stack |
| `LOADOUT_HOOKS` | `List<BiConsumer<Player, JsonObject>>` | after the standard slots: fill extra inventories (accessory slots) from the loadout JSON |
| `CLEAR_HOOKS` | `List<Consumer<Player>>` | before a loadout: empty those extra inventories |
| `TICK_HOOKS` | `List<Runnable>` | once per scene tick: call `RenderHarness.marker("name")` when a key moment of an animation falls on this tick |

To add them: write `src/main/java/com/example/renderharness/MyModHooks.java` with a `static void register()` that adds
to the lists, and call it from the `RenderHarness` constructor, guarded by `ModList.get().isLoaded("mymod")`. The
harness compiles against the jars in `<run dir>/mods` (compile-only), so your mod's classes are available to it. For
a marker, expose a read-only static in your mod that answers "is this the key moment?" from the same constants the
animation uses.
