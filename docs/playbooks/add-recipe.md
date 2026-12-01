# Playbook: add recipes, tags, loot and language through a generator

Vanilla recipes, tags, loot tables and language files are plain JSON. Write them with a script so they stay
consistent and can be regenerated; never edit the output. (Recipes from another mod's own systems are that mod's
business and are not covered here.)

## The generator

Create `tools/gen_all.py` in the module. It holds the data as Python lists and writes the files:

- It starts with a small helper `w(path, obj)` that writes indented JSON under `src/main/resources` and creates folders.
- One function per kind of file (`recipes()`, `tags()`, `loot()`, `lang()`), called from one `main()`.
- Constants: `NS = "examplemod"`, `ROOT = "src/main/resources"`.
- It deletes nothing and is deterministic (sorted keys, same order), so `git diff --stat` shows only real changes.

Run it from the module root: `python -I tools/gen_all.py`. Then check `git diff --stat`.

## File locations (1.21.1: singular folder names)

| Data | Path under `src/main/resources` |
|---|---|
| Recipe | `data/examplemod/recipe/<name>.json` |
| Item or block tag | `data/examplemod/tags/item/<name>.json`, `.../tags/block/<name>.json` (a tag in another namespace: `data/minecraft/tags/item/...`) |
| Block loot table | `data/examplemod/loot_table/blocks/<name>.json` |
| Entity loot | `data/examplemod/loot_table/entities/<name>.json` |
| Language | `assets/examplemod/lang/en_us.json` |
| Advancement (recipe unlock) | `data/examplemod/advancement/recipes/<name>.json` |

## Recipe shapes

- Shaped: `{"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["##", "#S"],
  "key": {"#": {"item": "minecraft:iron_ingot"}, "S": {"tag": "c:rods/wooden"}},
  "result": {"id": "examplemod:example_item", "count": 2}}`.
- Shapeless: `"type": "minecraft:crafting_shapeless"`, `"ingredients": [...]`, same `result`.
- Smelting: `"type": "minecraft:smelting"`, `"ingredient"`, `"result": {"id": ...}`, `"experience"`, `"cookingtime"`;
  blasting, smoking and campfire cooking have their own types.
- Stonecutting, smithing: `minecraft:stonecutting`, `minecraft:smithing_transform`.
- An ingredient is `{"item": "ns:id"}` or `{"tag": "ns:name"}`. In 1.21 the result key is `id`, not `item`.
- Make a recipe conditional on another mod being present with a top-level
  `"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "othermod"}]`.

## Tags and ore-dictionary-style names

Cross-mod conventions use the `c:` namespace (`c:ingots/copper`, `c:rods/wooden`). Accept those in your recipes and
add your own items to them so other mods' recipes see them. A tag file's body is `{"replace": false, "values": ["examplemod:thing"]}`;
an optional entry is `{"id": "othermod:thing", "required": false}`.

## Loot

A block that drops itself: `{"type": "minecraft:block", "pools": [{"rolls": 1.0, "bonus_rolls": 0.0,
"conditions": [{"condition": "minecraft:survives_explosion"}],
"entries": [{"type": "minecraft:item", "name": "examplemod:machine"}]}]}`, plus `"random_sequence": "examplemod:blocks/machine"`.
A block with no table drops nothing.

## Language

One flat object: `item.examplemod.x`, `block.examplemod.x`, `entity.examplemod.x`, `itemGroup.examplemod.tab`,
`tooltip.examplemod.x`. The generator fills it from one list so a registered thing without a name is a visible gap.

## Test

A GameTest (`add-gametest.md`) checks, for every file of the kinds above: it parses, every id it names exists in the
registry, every language key a registered object needs is present, and the recipe manager holds each recipe id you
generated. For one recipe: `helper.getLevel().getRecipeManager().byKey(id)` is present. A recipe that lists an item
that does not exist is skipped with a log line at world load, not an error, which is why this check matters.

## Pitfalls

- A trailing comma, a duplicated key or a BOM breaks the file silently (the game logs it and skips the file).
- A recipe with a typo in an item id is dropped at load; look in the log for "Parsing error loading recipe".
- Changing the pattern of a recipe changes it for existing worlds: that is fine before launch and a migration question after.
