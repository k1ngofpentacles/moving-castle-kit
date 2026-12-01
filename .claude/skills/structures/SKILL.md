---
name: structures
description: Read, write and author vanilla structure files (.nbt: structure blocks, GameTest templates, Create schematics) and use them as fixtures for headless tests. Use when a feature depends on blocks placed in a pattern, when someone shares a schematic, or when a GameTest needs a bigger or pre-built space.
---

# Structures as test fixtures

`tools/structures/nbt.py` reads and writes the vanilla structure format, which structure blocks, GameTest templates and
Create's Schematic and Quill all use. Standard library only; run from the kit folder:

```
python -I tools/structures/nbt.py show FILE.nbt              # size, palette, a text map per layer
python -I tools/structures/nbt.py empty OUT.nbt X Y Z        # an all-air template (GameTest clears the box first)
python -I tools/structures/nbt.py build LAYOUT.json OUT.nbt  # author from text
```

Layout JSON: `{"size": [3, 3, 3], "key": {"S": "minecraft:stone", "L": "minecraft:oak_log[axis=x]"},
"layers": [["S.S", "...", "S.S"], ...]}`. Layers run bottom first; each layer is a list of rows along z, each row a
string along x; `.` or a space is air. A palette state may carry properties in square brackets. As a library:
`read(path)` gives `(name, value)`, `write(path, value)` writes it back, and `structure(size, blocks)` builds a
template from `{(x, y, z): "state"}`.

## Using a structure in a test

- A GameTest template is a `.nbt` under `src/main/resources/data/<namespace>/structure/<name>.nbt`, named in
  `@GameTest(template = "<name>")`. The kit's headless runner ships `empty` (3x3x3 air) in `tools/pack-test`; make a
  bigger one with `empty OUT.nbt 15 12 15`. The full test-writing procedure is in `play:add-gametest`
  (`docs/playbooks/add-gametest.md`).
- **To test a pattern of blocks** (a multiblock, a machine layout): write a layout JSON, `build` it, check it with
  `show`, put the file where the test can load it, and have the test place nothing itself: it only acts on the
  structure and checks the result.
- **From a person**: a structure built in game and saved with Create's Schematic and Quill (`schematics/*.nbt` in the
  game instance) or a structure block (`saves/<world>/generated/<namespace>/structures/`) is already in this format.
  Copy it to the templates folder, `show` it to check, and write a GameTest that loads it.
- Test names and the vacuous-pass rule (a test must fail when what it compares against is empty) are in the playbook.

## Limits

`build` writes plain blocks only: block entity contents (inventories) and entities are kept when a game-written file is
read and rewritten, but are not authored; set contents in the GameTest. Positions outside the layout are air.
