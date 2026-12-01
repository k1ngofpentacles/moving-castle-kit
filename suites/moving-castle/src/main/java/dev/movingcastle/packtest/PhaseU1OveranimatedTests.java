package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.entity.EntityCultist;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.mob.AliveLimb;
import dev.movingcastle.thaumicconcilium.entity.mob.Overanimated;
import dev.movingcastle.thaumicconcilium.entity.mob.ThaumaturgeEntity;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** U-1: the Overanimated and its Alive Limbs (attributes, targets, the burst on death, the limb's loot, spawn data, bestiary data). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseU1OveranimatedTests {
    private static final String BATCH = "phaseu1_overanimated";

    private PhaseU1OveranimatedTests() {
    }

    private static <T extends Mob> T place(ServerLevel level, EntityType<T> type, Vec3 at) {
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        T mob = type.create(level);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    private static void attribute(List<String> problems, Mob mob, Holder<Attribute> attr, double expected, String what) {
        double v = mob.getAttributeBaseValue(attr);
        if (Math.abs(v - expected) > 1.0e-6) {
            problems.add(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath() + " " + what + " is " + v + ", expected " + expected);
        }
    }

    /** The classes of every nearest-attackable target goal of the mob, by priority. */
    private static Map<Integer, Class<?>> targets(Mob mob) throws ReflectiveOperationException {
        Map<Integer, Class<?>> out = new HashMap<>();
        var field = NearestAttackableTargetGoal.class.getDeclaredField("targetType");
        field.setAccessible(true);
        for (WrappedGoal wrapped : mob.targetSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof NearestAttackableTargetGoal<?> goal) {
                out.put(wrapped.getPriority(), (Class<?>) field.get(goal));
            }
        }
        return out;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void attributes_and_target_goals(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        Overanimated over = place(level, TCEntities.OVERANIMATED.get(), at);
        AliveLimb limb = place(level, TCEntities.ALIVE_LIMB.get(), at.add(2, 0, 0));
        attribute(problems, over, Attributes.FOLLOW_RANGE, 32.0, "follow range");
        attribute(problems, over, Attributes.MOVEMENT_SPEED, 0.5, "movement speed");
        attribute(problems, over, Attributes.MAX_HEALTH, 20.0, "max health");
        attribute(problems, over, Attributes.ATTACK_DAMAGE, 5.0, "attack damage");
        attribute(problems, limb, Attributes.FOLLOW_RANGE, 32.0, "follow range");
        attribute(problems, limb, Attributes.MOVEMENT_SPEED, 0.85, "movement speed");
        attribute(problems, limb, Attributes.MAX_HEALTH, 20.0, "max health");
        attribute(problems, limb, Attributes.ATTACK_DAMAGE, 3.0, "attack damage");
        if (over.getBbWidth() != 0.6F || over.getBbHeight() != 1.95F) {
            problems.add("overanimated box " + over.getBbWidth() + " x " + over.getBbHeight());
        }
        if (limb.getBbWidth() != 0.6F || limb.getBbHeight() != 0.5F) {
            problems.add("alive limb box " + limb.getBbWidth() + " x " + limb.getBbHeight());
        }
        try {
            Map<Integer, Class<?>> o = targets(over);
            if (o.get(2) != Player.class || o.get(3) != ThaumaturgeEntity.class || o.get(4) != EntityCultist.class) {
                problems.add("overanimated nearest-target goals " + o);
            }
            Map<Integer, Class<?>> l = targets(limb);
            // legacy path: only the nearest visible player (within 16), no Thaumaturge or cultist target, no leap goal
            if (!l.equals(Map.of(2, Player.class))) {
                problems.add("alive limb nearest-target goals " + l);
            }
            for (WrappedGoal wrapped : limb.goalSelector.getAvailableGoals()) {
                if (wrapped.getGoal() instanceof net.minecraft.world.entity.ai.goal.LeapAtTargetGoal) {
                    problems.add("alive limb has a leap goal");
                }
            }
            if (Math.abs(AliveLimb.LEGACY_SPEED - Math.sqrt(0.085) / 0.85) > 1.0e-9 || Math.abs(AliveLimb.LEGACY_SPEED - 0.343) > 0.001) {
                problems.add("chase modifier " + AliveLimb.LEGACY_SPEED);
            }
        } catch (ReflectiveOperationException e) {
            problems.add("could not read the target goals: " + e);
        }
        if (over.canPickUpLoot() || over.getType().getCategory() != MobCategory.MONSTER) {
            problems.add("overanimated picks up loot or is not a monster");
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!over.getItemBySlot(slot).isEmpty()) {
                problems.add("overanimated carries " + over.getItemBySlot(slot) + " in " + slot);
            }
        }
        over.discard();
        limb.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void death_bursts_into_six_limbs_and_drops_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 1, 2.5));
        Overanimated over = place(level, TCEntities.OVERANIMATED.get(), at);
        double minY = over.getBoundingBox().minY;
        over.hurt(level.damageSources().generic(), 1000.0F);
        if (!over.isRemoved()) {
            problems.add("the body was not removed on the death tick");
        }
        AABB around = new AABB(at, at).inflate(4.0, 4.0, 4.0);
        List<AliveLimb> limbs = level.getEntitiesOfClass(AliveLimb.class, around);
        Set<Integer> types = new HashSet<>();
        for (AliveLimb l : limbs) {
            int t = l.limbType();
            types.add(t);
            double lift = t == 0 ? 1.5 : t <= 3 ? 1.0 : 0.0;
            if (Math.abs(l.getBoundingBox().minY - (minY + lift)) > 1.0e-6 || Math.abs(l.getX() - at.x) > 1.0e-6 || Math.abs(l.getZ() - at.z) > 1.0e-6) {
                problems.add("limb type " + t + " at " + l.position() + ", expected y " + (minY + lift));
            }
            double speed = l.getDeltaMovement().horizontalDistance();
            if (speed > 0.5 + 1.0e-6) {
                problems.add("limb " + t + " thrown at " + speed);
            }
        }
        if (limbs.size() != 6 || !types.equals(Set.of(0, 1, 2, 3, 4, 5))) {
            problems.add("expected six limbs of types 0..5, found " + limbs.size() + " of types " + types);
        }
        helper.runAfterDelay(5, () -> {
            if (!level.getEntitiesOfClass(ItemEntity.class, around).isEmpty()) {
                problems.add("the body dropped an item");
            }
            if (!level.getEntitiesOfClass(ExperienceOrb.class, around).isEmpty()) {
                problems.add("the body gave experience");
            }
            for (AliveLimb l : level.getEntitiesOfClass(AliveLimb.class, around)) {
                l.discard();
            }
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void limb_melee_reach_and_cooldown(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 1, 2.5));
        AliveLimb limb = place(level, TCEntities.ALIVE_LIMB.get(), at);
        net.minecraft.world.entity.monster.Zombie target = place(level, EntityType.ZOMBIE, at.add(1.0, 0, 0));
        target.setHealth(20.0F);
        // out of reach (2.5 blocks, the lunge roll aside): no hit and no cooldown
        if (limb.legacyAttack(target, 2.5F) || limb.meleeCooldown() != 0 || target.getHealth() < 20.0F) {
            problems.add("hit from 2.5 blocks");
        }
        if (!limb.legacyAttack(target, 1.0F) || limb.meleeCooldown() != AliveLimb.MELEE_COOLDOWN || target.getHealth() >= 20.0F) {
            problems.add("no hit from 1 block (cooldown " + limb.meleeCooldown() + ")");
        }
        float after = target.getHealth();
        target.invulnerableTime = 0;
        if (limb.legacyAttack(target, 1.0F) || target.getHealth() != after) {
            problems.add("hit again inside the 20-tick cooldown");
        }
        if (AliveLimb.MELEE_COOLDOWN != 20) {
            problems.add("cooldown constant " + AliveLimb.MELEE_COOLDOWN);
        }
        // no vertical overlap: a target far above cannot be hit even next to it
        limb.meleeCooldownReset();
        target.moveTo(at.x + 1.0, at.y + 5.0, at.z);
        target.setHealth(20.0F);
        if (limb.legacyAttack(target, 1.0F) || target.getHealth() < 20.0F) {
            problems.add("hit a target five blocks above");
        }
        limb.discard();
        target.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void brethren_moon_spawns_five_persistent_overanimated(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        net.minecraft.core.BlockPos block = helper.absolutePos(new net.minecraft.core.BlockPos(3, 2, 3));
        AABB all = new AABB(block.getX() - 60, level.getMaxBuildHeight() - 3, block.getZ() - 60, block.getX() + 60, level.getMaxBuildHeight() + 3, block.getZ() + 60);
        dev.movingcastle.thaumicconcilium.aura.MeteorShowerEffect.brethrenMoon(level, block);
        List<Overanimated> moons = level.getEntitiesOfClass(Overanimated.class, all);
        if (moons.size() != 5) {
            problems.add(moons.size() + " Overanimated, expected 5");
        }
        for (Overanimated m : moons) {
            if (!m.isPersistenceRequired() || Math.abs(m.getY() - level.getMaxBuildHeight()) > 1.0e-6 || m.getYRot() != 0.0F
                    || Math.abs(m.getX() - (block.getX() - 2.0)) > 30 || Math.abs(m.getZ() - (block.getZ() - 2.0)) > 30) {
                problems.add("moon mob off: persistent " + m.isPersistenceRequired() + " at " + m.position());
            }
            m.discard();
        }
        int want = ModList.get().isLoaded("thaumichorizons") ? 2 : 1;
        if (dev.movingcastle.thaumicconcilium.aura.MeteorShowerEffect.kindCount() != want) {
            problems.add("meteor kinds " + dev.movingcastle.thaumicconcilium.aura.MeteorShowerEffect.kindCount() + ", expected " + want);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void limb_type_survives_save_and_load(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        for (int type = 0; type < 6; type++) {
            AliveLimb limb = place(level, TCEntities.ALIVE_LIMB.get(), at);
            limb.setLimbType(type);
            CompoundTag tag = new CompoundTag();
            limb.addAdditionalSaveData(tag);
            if (!tag.contains("Type") || tag.getByte("Type") != type) {
                problems.add("saved Type " + tag.get("Type") + " for " + type);
            }
            AliveLimb copy = TCEntities.ALIVE_LIMB.get().create(level);
            copy.readAdditionalSaveData(tag);
            if (copy.limbType() != type) {
                problems.add("type " + type + " loaded as " + copy.limbType());
            }
            limb.discard();
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 400)
    public static void limb_loot_shares_and_exact_looting(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        AliveLimb limb = place(level, TCEntities.ALIVE_LIMB.get(), at);
        if (!limb.getType().getDefaultLootTable().location().equals(ThaumicConcilium.id("entities/alive_limb"))) {
            problems.add("loot table " + limb.getType().getDefaultLootTable().location());
        }
        LootTable table = level.getServer().reloadableRegistries().getLootTable(limb.getType().getDefaultLootTable());
        ServerPlayer killer = TestSupport.player(helper, "u1loot");
        for (int looting = 0; looting <= 3; looting++) {
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            if (looting > 0) {
                sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING), looting);
            }
            killer.setItemSlot(EquipmentSlot.MAINHAND, sword);
            Map<String, Integer> kinds = new HashMap<>();
            Set<Integer> counts = new HashSet<>();
            int stacks = 0;
            final int rolls = 3000;
            for (int i = 0; i < rolls; i++) {
                LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, limb)
                        .withParameter(LootContextParams.ORIGIN, limb.position())
                        .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(killer))
                        .withParameter(LootContextParams.ATTACKING_ENTITY, killer)
                        .create(LootContextParamSets.ENTITY);
                int total = 0;
                for (ItemStack s : table.getRandomItems(params)) {
                    if (s.isEmpty()) {
                        continue;
                    }
                    kinds.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), 1, Integer::sum);
                    stacks++;
                    total += s.getCount();
                }
                counts.add(total);
            }
            Set<Integer> want = looting == 0 ? Set.of(0, 1) : Set.of(looting, looting + 1);
            if (!counts.equals(want)) {
                problems.add("looting " + looting + ": counts " + counts + ", want exactly " + want);
            }
            if (!kinds.keySet().equals(Set.of("thaumaturge:chunk_beef", "thaumaturge:chunk_chicken", "thaumaturge:chunk_pork"))) {
                problems.add("looting " + looting + ": drops " + kinds.keySet());
            } else {
                double beef = kinds.get("thaumaturge:chunk_beef") / (double) stacks;
                double chicken = kinds.get("thaumaturge:chunk_chicken") / (double) stacks;
                double pork = kinds.get("thaumaturge:chunk_pork") / (double) stacks;
                if (Math.abs(beef - 0.4) > 0.05 || Math.abs(chicken - 0.3) > 0.05 || Math.abs(pork - 0.3) > 0.05) {
                    problems.add("looting " + looting + ": shares beef " + beef + " chicken " + chicken + " pork " + pork);
                }
            }
        }
        // the Overanimated itself rolls nothing
        Overanimated over = place(level, TCEntities.OVERANIMATED.get(), at);
        LootTable none = level.getServer().reloadableRegistries().getLootTable(over.getType().getDefaultLootTable());
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, over)
                .withParameter(LootContextParams.ORIGIN, over.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        for (int i = 0; i < 50; i++) {
            if (!none.getRandomItems(params).isEmpty()) {
                problems.add("the Overanimated's loot table is not empty");
                break;
            }
        }
        over.discard();
        limb.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void spawn_modifier_and_placement(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        EntityType<Overanimated> type = TCEntities.OVERANIMATED.get();
        var modifiers = level.registryAccess().registryOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS);
        boolean horizons = ModList.get().isLoaded("thaumichorizons");
        boolean has = modifiers.get(ThaumicConcilium.id("overanimated")) != null;
        if (horizons != has) {
            problems.add("Horizons loaded " + horizons + " but the biome modifier is present: " + has);
        }
        if (horizons) {
            var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            for (ResourceKey<net.minecraft.world.level.biome.Biome> key : List.of(Biomes.PLAINS, Biomes.DESERT, Biomes.DARK_FOREST)) {
                var spawns = biomes.getHolderOrThrow(key).value().getMobSettings().getMobs(MobCategory.MONSTER);
                var entry = spawns.unwrap().stream().filter(s -> s.type == type).findFirst().orElse(null);
                if (entry == null) {
                    problems.add(key.location() + " has no Overanimated spawn");
                } else if (entry.getWeight().asInt() != 5 || entry.minCount != 1 || entry.maxCount != 2) {
                    problems.add(key.location() + ": weight " + entry.getWeight().asInt() + " group " + entry.minCount + "-" + entry.maxCount);
                }
            }
        }
        // placement: on the ground, with the monster rules
        if (SpawnPlacements.getPlacementType(type) != net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND) {
            problems.add("placement type " + SpawnPlacements.getPlacementType(type));
        }
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
        for (MobSpawnType reason : List.of(MobSpawnType.NATURAL, MobSpawnType.SPAWNER, MobSpawnType.COMMAND)) {
            boolean ours = SpawnPlacements.checkSpawnRules(type, level, reason, pos, level.random);
            boolean vanilla = Monster.checkMonsterSpawnRules(type, level, reason, pos, level.random);
            if (ours != vanilla) {
                problems.add(reason + ": placement says " + ours + ", the monster rule " + vanilla);
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bestiary_pages_and_lang(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        try (var in = ThaumicConcilium.class.getResourceAsStream("/assets/thaumicconcilium/lang/en_us.json")) {
            String lang = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            for (String key : List.of("entity.thaumicconcilium.overanimated", "entity.thaumicconcilium.alive_limb",
                    "item.thaumicconcilium.overanimated_spawn_egg", "research.thaumicconcilium.overanimated.title",
                    "research.thaumicconcilium.overanimated.stage_0")) {
                if (!lang.contains("\"" + key + "\"")) {
                    problems.add("lang key " + key + " is missing");
                }
            }
            if (!lang.contains("Few people want to die") || !lang.contains("Alive Limb")
                    || !lang.contains("<IMG>thaumicconcilium:textures/gui/overanimated.png:0:0:255:255:.5</IMG>")) {
                problems.add("the bestiary text or its image page is missing from the lang");
            }
        } catch (Exception e) {
            problems.add("lang unreadable: " + e);
        }
        for (String path : List.of("/assets/thaumicconcilium/textures/gui/overanimated.png",
                "/assets/thaumicconcilium/textures/entity/overanimated.png", "/assets/thaumicconcilium/textures/entity/thaumaturge.png")) {
            if (ThaumicConcilium.class.getResource(path) == null) {
                problems.add(path + " does not exist");
            }
        }
        problems.addAll(resourceMentions("thaumaturge/research_entry/overanimated.json", helper,
                "thaumichorizons", "scanned/entity/thaumicconcilium/overanimated", "research.thaumicconcilium.overanimated.stage_0"));
        problems.addAll(resourceMentions("thaumaturge/scan/fallen.json", helper, "thaumicconcilium:overanimated"));
        TestSupport.done(helper, problems);
    }

    private static List<String> resourceMentions(String path, GameTestHelper helper, String... needles) {
        List<String> out = new ArrayList<>();
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumicconcilium", path);
        try (var in = helper.getLevel().getServer().getResourceManager().getResource(id).orElseThrow().open()) {
            String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            for (String n : needles) {
                if (!text.contains(n)) {
                    out.add(path + " does not mention " + n);
                }
            }
        } catch (Exception e) {
            out.add(path + " unreadable: " + e);
        }
        return out;
    }
}
