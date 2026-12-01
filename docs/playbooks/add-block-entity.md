# Playbook: add a block with a block entity

A block entity holds state or does work that a block state cannot (an inventory, a timer, a stored value). If you only
need a few fixed variants, use block state properties and no block entity.

Files: a block class and a block entity class under `block/`, a registry class (or the main class) for both
registrations, `assets/examplemod/blockstates/`, `models/block/`, `models/item/`, `data/examplemod/loot_table/blocks/`
and the language file.

1. **Registers.** Add to the main class (and `register(modBus)` each):
   ```java
   public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
   public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
           DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE, MOD_ID);

   public static final DeferredBlock<MachineBlock> MACHINE = BLOCKS.registerBlock("machine", MachineBlock::new,
           BlockBehaviour.Properties.of().strength(2.0F).requiresCorrectToolForDrops());
   public static final DeferredItem<BlockItem> MACHINE_ITEM = ITEMS.registerSimpleBlockItem("machine", MACHINE);
   public static final Supplier<BlockEntityType<MachineBlockEntity>> MACHINE_BE = BLOCK_ENTITIES.register("machine",
           () -> BlockEntityType.Builder.of(MachineBlockEntity::new, MACHINE.get()).build(null));
   ```
   `registerBlock(name, Function<Properties, B>, Properties)` hands the properties to your constructor.
2. **Block class** `extends BaseEntityBlock`. In 1.21 it must provide a codec:
   ```java
   public static final MapCodec<MachineBlock> CODEC = simpleCodec(MachineBlock::new);
   @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
   @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
   @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new MachineBlockEntity(pos, state); }
   ```
   `BaseEntityBlock#getRenderShape` returns `INVISIBLE` by default: override it to `MODEL` unless a block entity
   renderer draws the block, or the block is invisible in game.
3. **A ticker that is free when idle.** Return a ticker only if the block ever ticks, and make the tick's first line
   return while there is nothing to do:
   ```java
   @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
       return level.isClientSide() ? null : createTickerHelper(type, ExampleMod.MACHINE_BE.get(), MachineBlockEntity::serverTick);
   }
   ```
   (`createTickerHelper` is a protected static method of `BaseEntityBlock`.) Return `null` if nothing ticks. A
   block entity that ticks forever on every loaded chunk is the commonest source of lag.
4. **Block entity class.** The constructor calls `super(ExampleMod.MACHINE_BE.get(), pos, state)`. Save and load:
   ```java
   @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
       super.saveAdditional(tag, registries); tag.putInt("progress", progress);
   }
   @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
       super.loadAdditional(tag, registries); progress = tag.getInt("progress");
   }
   ```
   Both take a `HolderLookup.Provider` in 1.21 (they are `protected`). Call `setChanged()` after every change, or the
   data is not saved when the chunk unloads.
5. **Sync to the client** only what the client draws. After a change: `setChanged();
   level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);` and override
   `getUpdateTag(HolderLookup.Provider)` to return `saveWithoutMetadata(registries)` and `getUpdatePacket()` to return
   `ClientboundBlockEntityDataPacket.create(this)`. One-off effects (a particle burst) are a payload instead
   (`add-payload.md`).
6. **Menu and screen** (only if the block has a GUI): a menu class, a registered `MenuType`
   (`IMenuTypeExtension.create`), opened from the block's `useWithoutItem` through `player.openMenu(new SimpleMenuProvider(...))`
   on the server, and a screen registered on the client with `RegisterMenuScreensEvent`.
7. **Renderer** (only if the block is drawn by code): a `BlockEntityRenderer` registered with
   `EntityRenderersEvent.RegisterRenderers#registerBlockEntityRenderer` in a client-only class.
8. **Data.** Blockstate JSON (`{"variants": {"": {"model": "examplemod:block/machine"}}}`), block model, item model
   (`{"parent": "examplemod:block/machine"}`), loot table (`data/examplemod/loot_table/blocks/machine.json`, drop
   itself), language key `block.examplemod.machine`, and tags if it needs a tool
   (`data/minecraft/tags/block/mineable/pickaxe.json`). Generate them.
9. **Test.** A GameTest that places the block, calls the logic, and asserts state and saved data
   (`add-gametest.md`); also assert that an idle machine's state is unchanged after N ticks.

## Pitfalls

- A block with no loot table drops nothing; a block entity block without `requiresCorrectToolForDrops` and a tag can
  be broken by hand and drop nothing.
- Never keep a reference to a `Level` or another block entity's data across ticks: look it up, or use capabilities.
- Do not write to the world in `loadAdditional`: the level may not be set yet.
