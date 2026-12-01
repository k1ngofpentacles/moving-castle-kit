package dev.movingcastle.packtest;

import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.api.entity.trait.MobTraits;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCrystalAccess;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.content.research.pool.AspectPools;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttributes;
import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import com.mojang.serialization.JsonOps;
import dev.movingcastle.gadomancy.aura.AuraEffectHandler;
import dev.movingcastle.gadomancy.aura.AuraResearch;
import dev.movingcastle.gadomancy.aura.PylonColumn;
import dev.movingcastle.gadomancy.aura.effect.AuraEffect;
import dev.movingcastle.gadomancy.aura.effect.DenySpawnsEffect;
import dev.movingcastle.gadomancy.aura.effect.EldritchLadderEffect;
import dev.movingcastle.gadomancy.aura.effect.FreezeEffect;
import dev.movingcastle.gadomancy.aura.effect.LightningEffect;
import dev.movingcastle.gadomancy.aura.effect.PotionAuraEffect;
import dev.movingcastle.gadomancy.aura.effect.SpawnMobEffect;
import dev.movingcastle.gadomancy.aura.effect.TickBlocksEffect;
import dev.movingcastle.gadomancy.aura.effect.UndeadEffect;
import dev.movingcastle.gadomancy.block.AuraPylonBlock;
import dev.movingcastle.gadomancy.block.AuraPylonBlockEntity;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GMobEffects;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G1-3: the Aura Pylon's effects. The shipped table (data map {@code gadomancy:aura_effect}), each effect type fired by hand with a short
 * range (the tests of a batch share one level, so nothing here uses the real 8 to 64 block ranges on live aspects), the five mob effects,
 * the research unlock, and one burning column end to end on the test datapack's own binding.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyEffectTests {
    private GadomancyEffectTests() {
    }

    private static ResourceLocation id(String ns, String path) {
        return ResourceLocation.fromNamespaceAndPath(ns, path);
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceLocation id) {
        return level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY).getHolder(ResourceKey.create(IAspect.REGISTRY_KEY, id)).orElse(null);
    }

    private static AuraEffect bound(ServerLevel level, String aspect) {
        Holder<IAspect> holder = aspect(level, aspect.contains(":") ? ResourceLocation.parse(aspect) : id("thaumaturge", aspect));
        return holder == null ? null : AuraEffectHandler.bound(holder);
    }

    /** An effect from JSON, through the data map's codec. */
    private static AuraEffect effect(String json) {
        return AuraEffect.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static <T extends Mob> T mob(ServerLevel level, EntityType<T> type, BlockPos at) {
        T mob = type.create(level);
        mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    /** Every host aspect the design binds has its effect with the original's numbers; the unbound ones have none. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_table_binds_every_aspect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        String[] expected = {"aer", "aqua", "terra", "ordo", "perditio", "aversio", "praemunio", "motus", "sensus", "volatus", "potentia",
                "tenebrae", "mortuus", "humanus", "instrumentum", "vinculum", "desiderium", "victus", "lux", "vitium", "gelum", "exanimis",
                "auram", "cognitio", "fabrico", "herba", "ignis", "alienis", "spiritus", "praecantatio", "bestia", "vitreus"};
        for (String a : expected) {
            if (bound(level, a) == null) {
                problems.add(a + " has no effect bound");
            }
        }
        for (String a : new String[]{"alkimia", "vacuos", "permutatio", "metallum"}) {
            if (bound(level, a) != null) {
                problems.add(a + " has an effect bound");
            }
        }
        if (!(bound(level, "aer") instanceof PotionAuraEffect aer) || !aer.effect().is(MobEffects.MOVEMENT_SPEED) || aer.amplifier() != 1
                || aer.add() != 6 || aer.cap() != 7200 || aer.timing().interval() != 4 || aer.timing().range() != 8.0 || !aer.ambient()) {
            problems.add("aer is not speed II, +6 up to 6 minutes, every 4 ticks: " + bound(level, "aer"));
        }
        if (!(bound(level, "desiderium") instanceof PotionAuraEffect luck) || !luck.effect().is(GMobEffects.MINING_LUCK) || luck.amplifier() != 1) {
            problems.add("desiderium is not Mining Luck II");
        }
        if (!(bound(level, "vitreus") instanceof PotionAuraEffect glass) || !glass.playersOnly() || !glass.effect().is(GMobEffects.ACHROMATIC)) {
            problems.add("vitreus is not Achromatic for players only");
        }
        if (!(bound(level, "lux") instanceof DenySpawnsEffect lux) || lux.timing().interval() != 4 || lux.timing().range() != 64.0) {
            problems.add("lux is not the spawn denial at range 64 every 4 ticks");
        }
        if (!(bound(level, "herba") instanceof TickBlocksEffect herba) || herba.blocks() != 180 || herba.timing().interval() != 1) {
            problems.add("herba is not 180 blocks every tick");
        }
        if (!(bound(level, "gelum") instanceof FreezeEffect gelum) || gelum.timing().interval() != 2 || gelum.minBlocks() != 10
                || gelum.extraBlocks() != 10 || gelum.cap() != 3600 || gelum.amplifier() != 1) {
            problems.add("gelum's numbers are off: " + bound(level, "gelum"));
        }
        if (!(bound(level, "exanimis") instanceof UndeadEffect undead) || undead.timing().range() != 10.0 || undead.buffs().size() != 3
                || undead.spawner().chance() != 60 || !undead.spawner().spawnRules()) {
            problems.add("exanimis' numbers are off: " + bound(level, "exanimis"));
        }
        if (!(bound(level, "spiritus") instanceof SpawnMobEffect soul) || soul.spawner().gear().isEmpty() || !soul.spawner().nonPeaceful()
                || soul.spawner().entities().size() != 2 || soul.spawner().effects().size() != 1) {
            problems.add("spiritus' numbers are off: " + bound(level, "spiritus"));
        }
        // tempestas: through the optional tag, on Thaumic Additions' ventus (installed in the test pack)
        if (aspect(level, id("thaumadditions", "ventus")) == null) {
            problems.add("thaumadditions:ventus is missing from the test pack");
        } else if (!(bound(level, "thaumadditions:ventus") instanceof LightningEffect bolt) || bolt.chance() != 10) {
            problems.add("ventus is not bound to lightning");
        }
        // another mod's data file merges into the table (the test mod binds machina)
        if (!(bound(level, "machina") instanceof PotionAuraEffect glow) || !glow.effect().is(MobEffects.GLOWING)) {
            problems.add("the test datapack's machina binding did not load");
        }
        TestSupport.done(helper, problems);
    }

    /** The potion effect adds its ticks per fire up to the cap, at its amplifier, to living things in range only. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_potion_adds_up_to_the_cap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        Pig near = mob(level, EntityType.PIG, origin.east());
        Pig far = mob(level, EntityType.PIG, origin.east(6));
        AuraEffect effect = effect("{\"type\":\"gadomancy:potion\",\"range\":2.0,\"effect\":\"minecraft:haste\",\"amplifier\":2,\"add\":7,\"cap\":20}");
        AuraEffectHandler.fire(level, origin, effect);
        MobEffectInstance first = near.getEffect(MobEffects.DIG_SPEED);
        if (first == null || first.getDuration() != 7 || first.getAmplifier() != 2 || !first.isAmbient()) {
            problems.add("first fire gave " + first);
        }
        AuraEffectHandler.fire(level, origin, effect);
        AuraEffectHandler.fire(level, origin, effect);
        AuraEffectHandler.fire(level, origin, effect);
        MobEffectInstance capped = near.getEffect(MobEffects.DIG_SPEED);
        if (capped == null || capped.getDuration() != 14) {
            problems.add("after four fires the duration is " + (capped == null ? null : capped.getDuration()) + ", expected 14 (cap 20, add 7)");
        }
        if (far.hasEffect(MobEffects.DIG_SPEED)) {
            problems.add("a pig 6 blocks away got the effect at range 2");
        }
        near.discard();
        far.discard();
        TestSupport.done(helper, problems);
    }

    /** A formed column burning the test binding (machina: glowing) reaches a mob in range through the real dispatch. */
    @GameTest(batch = "gadomancy_g1", template = "empty", timeoutTicks = 200)
    public static void effects_burning_column_applies_its_binding(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos input = helper.absolutePos(new BlockPos(7, 2, 7));
        for (int i = 0; i < 3; i++) {
            level.setBlock(input.above(i), GBlocks.AURA_PYLON.get().defaultBlockState().setValue(AuraPylonBlock.BASE, i == 0), 3);
        }
        level.setBlock(input.above(3), GBlocks.PYLON_PEAK.get().defaultBlockState(), 3);
        PylonColumn.form(level, input.above(3));
        BlockPos master = input.above(2);
        Holder<IAspect> machina = aspect(level, id("thaumaturge", "machina"));
        Vec3 at = AuraPylonBlockEntity.hover(master).add(1.2, 0, 0);
        ItemEntity crystal = new ItemEntity(level, at.x, at.y, at.z, EssentiaCrystalAccess.create(machina, 1));
        crystal.setDeltaMovement(Vec3.ZERO);
        crystal.setPickUpDelay(32767);
        level.addFreshEntity(crystal);
        Pig pig = mob(level, EntityType.PIG, master.east(2));
        boolean[] fed = {false};
        helper.succeedWhen(() -> {
            AuraPylonBlockEntity m = (AuraPylonBlockEntity) level.getBlockEntity(master);
            AuraPylonBlockEntity in = (AuraPylonBlockEntity) level.getBlockEntity(input);
            helper.assertTrue(m != null && in != null && !m.crystal().isEmpty(), "the crystal is not caught yet");
            if (!fed[0]) {
                fed[0] = in.insert(machina, 5, Direction.DOWN, false) > 0;
            }
            helper.assertTrue(pig.hasEffect(MobEffects.GLOWING), "the pig is not glowing yet");
            pig.discard();
        });
    }

    /** Gelum: slowness on the living, still water sources to ice, flowing water left alone. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_freeze_turns_still_water_to_ice(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(11, 3, 3));
        level.setBlock(origin.below(), Blocks.GLASS.defaultBlockState(), 3);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            level.setBlock(origin.relative(d), Blocks.GLASS.defaultBlockState(), 3);
        }
        level.setBlock(origin, Blocks.WATER.defaultBlockState(), 3);
        Pig pig = mob(level, EntityType.PIG, origin.above());
        AuraEffect effect = effect("{\"type\":\"gadomancy:freeze\",\"range\":2.0,\"min_blocks\":27,\"extra_blocks\":1}");
        AuraEffectHandler.fire(level, origin, effect);
        MobEffectInstance slow = pig.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slow == null || slow.getAmplifier() != 1 || slow.getDuration() != 5) {
            problems.add("slowness II +5 expected, got " + slow);
        }
        // the picks are random (the centre is 1 pick in 8): a few fires make the miss chance negligible
        for (int i = 0; i < 12 && !level.getBlockState(origin).is(Blocks.ICE); i++) {
            AuraEffectHandler.fire(level, origin, effect);
        }
        if (!level.getBlockState(origin).is(Blocks.ICE)) {
            problems.add("the water source did not freeze: " + level.getBlockState(origin));
        }
        level.setBlock(origin, Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 3), 3);
        for (int i = 0; i < 6; i++) {
            AuraEffectHandler.fire(level, origin, effect);
        }
        if (level.getBlockState(origin).is(Blocks.ICE)) {
            problems.add("flowing water froze");
        }
        pig.discard();
        level.setBlock(origin, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    /** Victus grows babies, pannus regrows wool, ignis sets alight, vitium poisons with flux taint, exanimis buffs only the undead. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_on_animals_and_undead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 11));
        Pig baby = mob(level, EntityType.PIG, origin.east());
        baby.setAge(-24000);
        Sheep sheep = mob(level, EntityType.SHEEP, origin.west());
        sheep.setSheared(true);
        Zombie zombie = mob(level, EntityType.ZOMBIE, origin.north());
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"gadomancy:grow_babies\",\"range\":2.0,\"chance\":1}"));
        if (baby.isBaby()) {
            problems.add("the baby pig did not grow up");
        }
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"gadomancy:regrow_wool\",\"range\":2.0,\"chance\":1}"));
        if (sheep.isSheared()) {
            problems.add("the sheep is still sheared");
        }
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"gadomancy:undead\",\"range\":2.0,\"buffs\":[{\"effect\":\"minecraft:strength\","
                + "\"amplifier\":1},{\"effect\":\"minecraft:speed\"},{\"effect\":\"minecraft:regeneration\"}],\"chance\":1000000,"
                + "\"entities\":[\"thaumaturge:brainy_zombie\"],\"spawn_rules\":true}"));
        MobEffectInstance strength = zombie.getEffect(MobEffects.DAMAGE_BOOST);
        // regeneration is refused by every undead mob, as in 1.7.10 (EntityLivingBase.isPotionApplicable): the original's third buff
        // never took either
        if (strength == null || strength.getAmplifier() != 1 || strength.getDuration() != 30 || strength.isAmbient()
                || !zombie.hasEffect(MobEffects.MOVEMENT_SPEED) || zombie.hasEffect(MobEffects.REGENERATION)) {
            problems.add("the zombie's buffs are off: " + zombie.getActiveEffects());
        }
        if (baby.hasEffect(MobEffects.DAMAGE_BOOST)) {
            problems.add("a pig got the undead buffs");
        }
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"gadomancy:taint\",\"range\":2.0,\"poison_chance\":1,\"blocks\":0}"));
        MobEffectInstance taint = sheep.getEffect(TTMobEffects.FLUX_TAINT);
        if (taint == null || taint.getDuration() != 400 || taint.getAmplifier() != 0) {
            problems.add("flux taint for 400 ticks expected, got " + taint);
        }
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"gadomancy:ignite\",\"range\":2.0}"));
        if (baby.getRemainingFireTicks() != 200) {
            problems.add("the pig burns for " + baby.getRemainingFireTicks() + " ticks, expected 200");
        }
        baby.discard();
        sheep.discard();
        zombie.discard();
        TestSupport.done(helper, problems);
    }

    /** Spawn effects: the animal list, the placing on the ground, spiritus' gear and invisibility; lightning strikes the column's top. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_spawn_mobs_and_lightning(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(11, 2, 11));
        SpawnMobEffect beasts = (SpawnMobEffect) effect("{\"type\":\"gadomancy:spawn_mob\",\"chance\":1,\"entities\":[\"minecraft:chicken\"]}");
        if (beasts.blockCount(level.random) != 1 || beasts.affectsEntities()) {
            problems.add("a 1 in 1 spawner did not ask for one block");
        }
        Entity chicken = beasts.spawner().spawn(level, origin.above(3));
        if (chicken == null || chicken.getType() != EntityType.CHICKEN) {
            problems.add("no chicken spawned: " + chicken);
        } else {
            if (!level.isEmptyBlock(chicken.blockPosition()) || level.isEmptyBlock(chicken.blockPosition().below())) {
                problems.add("the chicken was not put on the ground: " + chicken.position());
            }
            chicken.discard();
        }
        SpawnMobEffect soul = (SpawnMobEffect) bound(level, "spiritus");
        Entity ghost = soul.spawner().spawn(level, origin.above(3));
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            if (ghost != null) {
                problems.add("spiritus spawned on peaceful");
            }
        } else if (!(ghost instanceof Monster m)) {
            problems.add("spiritus spawned " + ghost);
        } else {
            if (m.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty() || m.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
                problems.add("the ghost has no weapon or no pumpkin");
            }
            if (m.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.BOW) && m.getType() != EntityType.SKELETON) {
                problems.add("a zombie got the bow");
            }
            MobEffectInstance unseen = m.getEffect(MobEffects.INVISIBILITY);
            if (unseen == null || unseen.getAmplifier() != 1 || unseen.getDuration() != 525600 * 1200) {
                problems.add("the ghost's invisibility is " + unseen);
            }
            m.discard();
        }
        LightningEffect lightning = (LightningEffect) effect("{\"type\":\"gadomancy:lightning\",\"chance\":1}");
        lightning.affectBlock(level, origin, origin);
        List<LightningBolt> bolts = level.getEntitiesOfClass(LightningBolt.class, new AABB(origin).inflate(0.5, 400, 0.5));
        if (bolts.size() != 1 || Math.abs(bolts.get(0).getX() - (origin.getX() + 0.5)) > 1.0E-6) {
            problems.add(bolts.size() + " lightning bolts in the picked column");
        }
        bolts.forEach(Entity::discard);
        TestSupport.done(helper, problems);
    }

    /** Lux: a lit pylon fails monster spawn checks within its range (not animals, not beyond), and goes dark within 16 ticks of its last fire. */
    @GameTest(batch = "gadomancy_g1", template = "empty", timeoutTicks = 100)
    public static void effects_lux_denies_monster_spawns(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(7, 4, 3));
        Pig witness = mob(level, EntityType.PIG, origin.east());
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"gadomancy:deny_monster_spawns\",\"interval\":4,\"range\":6.0}"));
        Zombie inside = EntityType.ZOMBIE.create(level);
        inside.setPos(origin.getX() + 3, origin.getY(), origin.getZ());
        MobSpawnEvent.PositionCheck check = new MobSpawnEvent.PositionCheck(inside, level, MobSpawnType.NATURAL, null);
        NeoForge.EVENT_BUS.post(check);
        if (check.getResult() != MobSpawnEvent.PositionCheck.Result.FAIL) {
            problems.add("a zombie 3 blocks from a lit pylon may spawn: " + check.getResult());
        }
        inside.setPos(origin.getX() + 9, origin.getY(), origin.getZ());
        check = new MobSpawnEvent.PositionCheck(inside, level, MobSpawnType.NATURAL, null);
        NeoForge.EVENT_BUS.post(check);
        if (check.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL) {
            problems.add("a zombie 9 blocks away is denied at range 6");
        }
        Pig animal = EntityType.PIG.create(level);
        animal.setPos(origin.getX() + 2, origin.getY(), origin.getZ());
        check = new MobSpawnEvent.PositionCheck(animal, level, MobSpawnType.NATURAL, null);
        NeoForge.EVENT_BUS.post(check);
        if (check.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL) {
            problems.add("an animal is denied");
        }
        inside.discard();
        animal.discard();
        witness.discard();
        if (!problems.isEmpty()) {
            TestSupport.done(helper, problems);
            return;
        }
        helper.succeedWhen(() -> helper.assertFalse(DenySpawnsEffect.denies(level, origin.getX() + 3, origin.getY(), origin.getZ()),
                "the pylon is still lit"));
    }

    /** Herba: picked blocks that tick randomly get growth ticks (a budding amethyst grows a bud). */
    @GameTest(batch = "gadomancy_g1", template = "empty", timeoutTicks = 200)
    public static void effects_tick_blocks_grows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(11, 4, 7));
        level.setBlock(origin, Blocks.BUDDING_AMETHYST.defaultBlockState(), 3);
        AuraEffect effect = effect("{\"type\":\"gadomancy:tick_blocks\",\"interval\":1,\"range\":2.0,\"blocks\":20}");
        helper.succeedWhen(() -> {
            AuraEffectHandler.fire(level, origin, effect);
            boolean bud = false;
            for (Direction d : Direction.values()) {
                bud |= level.getBlockState(origin.relative(d)).getBlock() instanceof AmethystClusterBlock;
            }
            helper.assertTrue(bud, "no amethyst bud yet");
            for (Direction d : Direction.values()) {
                level.setBlock(origin.relative(d), Blocks.AIR.defaultBlockState(), 3);
            }
            level.setBlock(origin, Blocks.AIR.defaultBlockState(), 3);
        });
    }

    /** Auram fills a held wand by 4 hundredths per primal; cognitio grants a point of each primal. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_wand_charge_and_insight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(5, 2, 5));
        ServerPlayer player = TestSupport.player(helper, "geffect");
        ItemStack wand = TestSupport.fullWand();
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            WandVisHelper.storeVis(wand, primal, 100);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        AuraEffect charge = bound(level, "auram");
        if (!charge.appliesTo(player) || charge.appliesTo(EntityType.PIG.create(level))) {
            problems.add("auram applies to the wrong entities");
        }
        charge.affectEntity(level, origin, player);
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            if (WandVisHelper.getVis(player.getMainHandItem(), primal) != 104) {
                problems.add(primal.location() + " is " + WandVisHelper.getVis(player.getMainHandItem(), primal) + " after one pass, expected 104");
            }
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        charge.affectEntity(level, origin, player);
        AspectPools.seedIfNew(player);
        Holder<IAspect> ignis = aspect(level, TTAspects.IGNIS.location());
        AspectPools.grant(player, ignis, 1); // a first grant carries the host's discovery bonus
        int before = AspectPools.amount(player, ignis);
        effect("{\"type\":\"gadomancy:insight\",\"chance\":1,\"warp_chance\":100000}").affectEntity(level, origin, player);
        int gained = AspectPools.amount(player, ignis) - before;
        if (gained != 1) {
            problems.add("insight granted " + gained + " ignis, expected 1");
        }
        TestSupport.done(helper, problems);
    }

    /** Alienis: a whitelisted monster climbs the Eldritch effect and becomes a champion above level 4; then it is left alone. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_eldritch_ladder_makes_a_champion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(9, 2, 5));
        Zombie zombie = mob(level, EntityType.ZOMBIE, origin);
        MobTraits.champion(zombie).ifPresent(t -> MobTraits.remove(zombie, t)); // the host's own spawn roll may have won
        EldritchLadderEffect ladder = (EldritchLadderEffect) effect("{\"type\":\"gadomancy:eldritch_ladder\",\"interval\":20,\"chance\":1}");
        if (!ladder.appliesTo(zombie)) {
            problems.add("a zombie is not eligible (champion " + MobTraits.isChampion(zombie) + ")");
        }
        if (ladder.appliesTo(mob(level, EntityType.PIG, origin.above(2)))) {
            problems.add("a pig is eligible");
        }
        for (int rung = 1; rung <= 5; rung++) {
            ladder.affectEntity(level, origin, zombie);
            MobEffectInstance e = zombie.getEffect(GMobEffects.ELDRITCH);
            if (e == null || e.getAmplifier() != rung || e.getDuration() != 1200) {
                problems.add("rung " + rung + ": " + e);
            }
        }
        if (MobTraits.isChampion(zombie)) {
            problems.add("a champion before the top rung");
        }
        ladder.affectEntity(level, origin, zombie);
        if (!MobTraits.isChampion(zombie) || zombie.hasEffect(GMobEffects.ELDRITCH) || ladder.appliesTo(zombie)) {
            problems.add("after the top rung: champion " + MobTraits.isChampion(zombie) + ", effect " + zombie.getEffect(GMobEffects.ELDRITCH));
        }
        level.getEntitiesOfClass(Pig.class, new AABB(origin).inflate(3)).forEach(Entity::discard);
        zombie.discard();
        TestSupport.done(helper, problems);
    }

    /** Mining Luck adds to fortune and looting of the held stack; Vis Affinity 8% per level; Golem Buff's modifiers; Achromatic moves projectiles. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_mob_effects_behave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(5, 2, 9));
        ServerPlayer player = TestSupport.player(helper, "geffect");
        var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        Holder<Enchantment> fortune = enchantments.getHolderOrThrow(Enchantments.FORTUNE);
        Holder<Enchantment> looting = enchantments.getHolderOrThrow(Enchantments.LOOTING);
        Holder<Enchantment> unbreaking = enchantments.getHolderOrThrow(Enchantments.UNBREAKING);
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        pick.enchant(fortune, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, pick);
        ItemStack held = player.getMainHandItem();
        if (held.getEnchantmentLevel(fortune) != 1) {
            problems.add("fortune without the effect is " + held.getEnchantmentLevel(fortune));
        }
        player.addEffect(new MobEffectInstance(GMobEffects.MINING_LUCK, 200, 1));
        if (held.getEnchantmentLevel(fortune) != 3 || held.getEnchantmentLevel(looting) != 2 || held.getEnchantmentLevel(unbreaking) != 0) {
            problems.add("with Mining Luck II: fortune " + held.getEnchantmentLevel(fortune) + " (3), looting " + held.getEnchantmentLevel(looting)
                    + " (2), unbreaking " + held.getEnchantmentLevel(unbreaking) + " (0)");
        }
        if (new ItemStack(Items.IRON_PICKAXE).getEnchantmentLevel(fortune) != 0) {
            problems.add("a stack nobody holds gained fortune");
        }
        player.removeEffect(GMobEffects.MINING_LUCK);
        if (held.getEnchantmentLevel(fortune) != 1) {
            problems.add("fortune after the effect ended is " + held.getEnchantmentLevel(fortune));
        }
        double discount = player.getAttributeValue(TTAttributes.VIS_DISCOUNT);
        player.addEffect(new MobEffectInstance(GMobEffects.VIS_AFFINITY, 200, 1));
        if (Math.abs(player.getAttributeValue(TTAttributes.VIS_DISCOUNT) - discount - 0.16) > 1.0E-6) {
            problems.add("Vis Affinity II changed the discount by " + (player.getAttributeValue(TTAttributes.VIS_DISCOUNT) - discount));
        }
        player.removeEffect(GMobEffects.VIS_AFFINITY);

        Pig pig = mob(level, EntityType.PIG, origin);
        double speed = pig.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double health = pig.getAttributeValue(Attributes.MAX_HEALTH);
        pig.addEffect(new MobEffectInstance(GMobEffects.GOLEM_BUFF, 200, 0));
        double speedUp = pig.getAttributeValue(Attributes.MOVEMENT_SPEED) / speed;
        double healthUp = pig.getAttributeValue(Attributes.MAX_HEALTH) / health;
        if (GMobEffects.GOLEM_BUFF_APPLIES ? Math.abs(speedUp - 1.4) > 1.0E-6 || Math.abs(healthUp - 1.5) > 1.0E-6 : speedUp != 1.0 || healthUp != 1.0) {
            problems.add("Golem Buff: speed x" + speedUp + ", health x" + healthUp);
        }
        if (bound(level, "fabrico").appliesTo(pig)) {
            problems.add("fabrico applies to a pig");
        }

        Arrow arrow = new Arrow(EntityType.ARROW, level);
        arrow.setPos(pig.getX() + 2.0, pig.getY(), pig.getZ());
        arrow.setDeltaMovement(-1.0, 0.0, 0.0);
        arrow.setNoGravity(true);
        level.addFreshEntity(arrow);
        GMobEffects.ACHROMATIC.get().applyEffectTick(pig, 0);
        if (Math.abs(arrow.getX() - (pig.getX() - 2.0)) > 1.0E-6) {
            problems.add("the arrow 2 blocks away flying in should be 2 blocks past: x " + (arrow.getX() - pig.getX()));
        }
        arrow.discard();
        pig.discard();
        TestSupport.done(helper, problems);
    }

    /** The unlock needs Aura Effects and a discovered aspect; it completes the aspect's hidden entry once. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void effects_research_unlocks_in_range(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "geffect");
        Holder<IAspect> aer = aspect(level, TTAspects.AER.location());
        Holder<IAspect> vitreus = aspect(level, id("thaumaturge", "vitreus"));
        ResourceLocation aerKey = id("gadomancy", "aura/aer");
        ResourceLocation vitreusKey = id("gadomancy", "aura/vitreus");
        if (!AuraResearch.keyOf(aer).equals(aerKey)
                || !AuraResearch.keyOf(aspect(level, id("thaumadditions", "ventus"))).equals(id("gadomancy", "aura/thaumadditions/ventus"))) {
            problems.add("research keys: " + AuraResearch.keyOf(aer));
        }
        var entries = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        for (String name : new String[]{"aura_effects", "aura/aer", "aura/vitreus", "aura/desiderium", "aura/thaumadditions/ventus"}) {
            if (!entries.containsKey(id("gadomancy", name))) {
                problems.add("research entry gadomancy:" + name + " is missing");
            }
        }
        AuraResearch.tryUnlock(player, aer);
        if (PlayerResearchAccess.of(player).hasCompleted(aerKey)) {
            problems.add("unlocked without Aura Effects");
        }
        ResearchManager.complete(player, AuraResearch.AURA_EFFECTS);
        if (AspectPools.isDiscovered(player, vitreus)) {
            problems.add("a new player already knows vitreus");
        }
        AuraResearch.tryUnlock(player, vitreus);
        if (PlayerResearchAccess.of(player).hasCompleted(vitreusKey)) {
            problems.add("unlocked an undiscovered aspect");
        }
        AuraResearch.tryUnlock(player, aer);
        if (!PlayerResearchAccess.of(player).hasCompleted(aerKey)) {
            problems.add("a primal with Aura Effects done did not unlock");
        }
        AspectPools.grant(player, vitreus, 1);
        AuraResearch.tryUnlock(player, vitreus);
        if (!PlayerResearchAccess.of(player).hasCompleted(vitreusKey)) {
            problems.add("a discovered aspect did not unlock");
        }
        TestSupport.done(helper, problems);
    }
}
