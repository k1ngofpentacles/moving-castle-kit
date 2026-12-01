# Playbook: add an item

Files in the template (`mods/example-mod`): `ExampleMod.java` (registers), `assets/examplemod/models/item/*.json`,
`assets/examplemod/textures/item/*.png`, `assets/examplemod/lang/en_us.json`.

1. **Register.** In `ExampleMod.java` next to `EXAMPLE_ITEM` (the `ITEMS` register is already added to the mod bus):
   ```java
   public static final DeferredItem<Item> RAW_THING = ITEMS.registerSimpleItem("raw_thing", new Item.Properties());
   ```
   An item with its own class: `ITEMS.register("thing_tool", () -> new ThingToolItem(new Item.Properties().stacksTo(1)))`
   (`DeferredRegister.Items#register(String, Supplier)`). A block item: `ITEMS.registerSimpleBlockItem("my_block", MY_BLOCK)`
   (it takes the `DeferredBlock`, or a name plus a block supplier). Durability, stack size, fire resistance and the
   like are `Item.Properties` calls.
2. **Item state** (charge, mode, a stored id) is a data component, not raw NBT. Create a register once:
   ```java
   public static final DeferredRegister.DataComponents COMPONENTS =
           DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);
   public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CHARGE =
           COMPONENTS.registerComponentType("charge", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
   ```
   and call `COMPONENTS.register(modBus)`. Read with `stack.get(CHARGE.get())`, write with `stack.set(CHARGE.get(), 3)`.
   Leave out `networkSynchronized` and the client will never see the value (tooltips and models read it on the client).
3. **Creative tab.** Add `event.accept(RAW_THING)` in the `BuildCreativeModeTabContentsEvent` handler for the tab it
   belongs in. An item in no tab can only be obtained with `/give`.
4. **Model.** `assets/examplemod/models/item/raw_thing.json`:
   `{"parent": "minecraft:item/generated", "textures": {"layer0": "examplemod:item/raw_thing"}}` (use
   `minecraft:item/handheld` for tools). Texture: `assets/examplemod/textures/item/raw_thing.png`, 16x16 PNG. For
   many items write the JSON with a generator (see "Generators" below).
5. **Language.** `assets/examplemod/lang/en_us.json`: key `item.examplemod.raw_thing`. Tooltips are
   `Component.translatable("tooltip.examplemod.raw_thing")` added in `appendHoverText`.
6. **Behaviour** goes in the item class by overriding `use`, `useOn`, `inventoryTick`, `getCraftingRemainingItem` and
   so on. `inventoryTick` runs for every stack in every inventory every tick: do nothing there unless the stack has
   state that needs it.
7. **Test.** A plain item needs no test beyond the load check (the GameTest server starting proves the registration).
   Behaviour gets a GameTest: build the stack, call the method, assert the result (`add-gametest.md`).

## Generators

Models, language entries and recipes for many items are repetitive. Write `tools/gen_all.py` once: it writes every
generated JSON file from a list of names, and you re-run it instead of editing JSON. Generated files are never edited
by hand: the next run overwrites the edit. Check `git diff --stat` after a run.

## Pitfalls

- The id is lower case with underscores; the texture, model, lang key and registry name must all use the same string.
- A missing model or texture shows the purple-black cube, not an error: look at the item in a creative tab, or script a shot of it held and on an item frame with the `render-harness` skill (`tools/render-harness/scenes/example.json`).
- `Item.Properties#durability` already sets stack size 1; a durable item with a stack size above 1 throws when the
  item is built ("cannot have both durability and be stackable"), so do not also call `stacksTo(16)`.
- `new Item.Properties()` instances are single use: build one per registration.
