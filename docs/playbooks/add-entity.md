# Playbook: add an entity (mob)

Files: `entity/<Name>.java`, the registry (main class or `registry/`), attribute and spawn registration (mod bus
events), `client/` renderer registration, and data: spawn egg model, language, biome modifier, loot table.

1. **Class.** `public class Wisp extends Monster` (or `PathfinderMob`, `Animal`, `Mob`). Constructor
   `(EntityType<? extends Wisp> type, Level level)`. Attributes are a static method:
   ```java
   public static AttributeSupplier.Builder createAttributes() {
       return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.25);
   }
   ```
   Goals go in `registerGoals()`. Keep goals cheap: a goal's `canUse()` runs every tick or every few ticks per mob, so
   it must not scan blocks or entities each time (cache, or throttle with a cooldown).
2. **Entity type.**
   ```java
   public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MOD_ID);
   public static final Supplier<EntityType<Wisp>> WISP = ENTITY_TYPES.register("wisp",
           () -> EntityType.Builder.of(Wisp::new, MobCategory.MONSTER).sized(0.6F, 1.8F).clientTrackingRange(8).build("wisp"));
   ```
   Register `ENTITY_TYPES` on the mod bus. Projectiles are `MobCategory.MISC` with `.updateInterval(10)` (smaller
   means more packets). `build` takes the id string, without namespace.
3. **Attributes.** Mod-bus event, or the mob crashes the game when it spawns ("no attributes"):
   ```java
   modBus.addListener((EntityAttributeCreationEvent e) -> e.put(WISP.get(), Wisp.createAttributes().build()));
   ```
4. **Spawn placement** (natural spawning on the ground, light rules):
   ```java
   modBus.addListener((RegisterSpawnPlacementsEvent e) -> e.register(WISP.get(), SpawnPlacementTypes.ON_GROUND,
           Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE));
   ```
   `Operation` is `AND`, `OR` or `REPLACE` (relative to a predicate already set). A mob with no placement is
   never spawned naturally.
5. **Natural spawns are data**, a biome modifier at `data/examplemod/neoforge/biome_modifier/wisp.json`:
   ```json
   {"type": "neoforge:add_spawns", "biomes": "#minecraft:is_overworld",
    "spawners": [{"type": "examplemod:wisp", "weight": 5, "minCount": 1, "maxCount": 2}]}
   ```
   Expose the chance as a config value if players will want to turn it down.
6. **Renderer** in a client-only class (`@EventBusSubscriber(modid = MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)`):
   `@SubscribeEvent static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerEntityRenderer(ExampleMod.WISP.get(), WispRenderer::new); }`.
   A custom model also needs a `ModelLayerLocation` and a layer definition registered with
   `EntityRenderersEvent.RegisterLayerDefinitions#registerLayerDefinition`. Texture:
   `assets/examplemod/textures/entity/wisp.png`. The class must never be loaded on a dedicated server.
7. **Spawn egg.** `ITEMS.register("wisp_spawn_egg", () -> new DeferredSpawnEggItem(WISP, 0x334455, 0xaabbcc, new Item.Properties()))`
   (NeoForge's `DeferredSpawnEggItem(Supplier<EntityType<Mob>>, int, int, Properties)`; it registers its own colours),
   model `{"parent": "minecraft:item/template_spawn_egg"}`, lang `item.examplemod.wisp_spawn_egg` and
   `entity.examplemod.wisp`.
8. **Loot** is a loot table at `data/examplemod/loot_table/entities/wisp.json`; use a generator.
9. **Test.** A GameTest that spawns it and asserts behaviour: `helper.spawn(ExampleMod.WISP.get(), 1, 1, 1)`,
   then run ticks with `helper.startSequence()` or `helper.runAfterDelay(...)` and assert (`add-gametest.md`).
   Check the attributes exist (`DefaultAttributes`): that is the crash a missing step 3 causes.

## Pitfalls

- Entity ids and the name passed to `build` must match the registered path.
- Saved data goes through `addAdditionalSaveData`/`readAdditionalSaveData`; data the client needs for rendering is
  `SynchedEntityData` (define it in `defineSynchedData(SynchedEntityData.Builder)`), not a payload per tick.
- `isInvulnerableTo`, `hurt` and `tick` run for every mob every tick: keep them cheap.
