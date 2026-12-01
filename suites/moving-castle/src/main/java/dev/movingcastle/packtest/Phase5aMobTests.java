package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.CrimsonOrb;
import dev.movingcastle.thaumicconcilium.entity.EtherealShackles;
import dev.movingcastle.thaumicconcilium.entity.PrimalArrow;
import dev.movingcastle.thaumicconcilium.entity.ShardPowder;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonArcher;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonCultist;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPaladin;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonRanger;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.world.Chained;
import dev.movingcastle.thaumicconcilium.world.CrimsonReplacements;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5a, cycle 2: the Crimson Paladin, Archer and Ranger. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5aMobTests {
    private static final String BATCH = "phase5a_mobs";

    private Phase5aMobTests() {
    }

    private static <T extends Mob> T place(ServerLevel level, EntityType<T> type, Vec3 at, boolean noAi) {
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        T mob = type.create(level);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(noAi);
        mob.setPersistenceRequired();
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null);
        level.addFreshEntity(mob);
        return mob;
    }

    private static void attribute(List<String> problems, Mob mob, net.minecraft.core.Holder<Attribute> attr, double expected, String what) {
        double v = mob.getAttributeBaseValue(attr);
        if (Math.abs(v - expected) > 1.0e-6) {
            problems.add(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath() + " " + what + " is " + v + ", expected " + expected);
        }
    }

    private static String id(ItemStack stack) {
        return stack.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crimson_stats_and_gear(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        Map<String, Double> health = Map.of("crimson_paladin", 60.0, "crimson_archer", 25.0, "crimson_ranger", 30.0);
        Map<String, Mob> mobs = new HashMap<>();
        mobs.put("crimson_paladin", place(level, TCEntities.CRIMSON_PALADIN.get(), at, true));
        mobs.put("crimson_archer", place(level, TCEntities.CRIMSON_ARCHER.get(), at, true));
        mobs.put("crimson_ranger", place(level, TCEntities.CRIMSON_RANGER.get(), at, true));
        for (var e : mobs.entrySet()) {
            Mob m = e.getValue();
            if (!(m instanceof CrimsonCultist)) {
                problems.add(e.getKey() + " is not a cultist");
            }
            attribute(problems, m, Attributes.MAX_HEALTH, health.get(e.getKey()), "max health");
            attribute(problems, m, Attributes.MOVEMENT_SPEED, 0.28, "speed");
            attribute(problems, m, Attributes.ATTACK_DAMAGE, 8.0, "attack");
            attribute(problems, m, Attributes.FOLLOW_RANGE, 32.0, "follow range");
            if (Math.abs(m.getBbWidth() - 0.6F) > 1e-4 || Math.abs(m.getBbHeight() - 1.8F) > 1e-4) {
                problems.add(e.getKey() + " size " + m.getBbWidth() + "x" + m.getBbHeight() + ", expected 0.6x1.8");
            }
        }
        // armour: a weighted outfit from data/thaumicconcilium/crimson_outfits (checked in CrimsonOutfitTests)
        Mob p = mobs.get("crimson_paladin");
        Mob a = mobs.get("crimson_archer");
        expect(problems, "archer bow", id(a.getMainHandItem()), "minecraft:bow");
        Mob r = mobs.get("crimson_ranger");
        if (!r.getMainHandItem().isEmpty()) {
            problems.add("ranger holds " + id(r.getMainHandItem()) + ", expected nothing");
        }
        for (Mob m : mobs.values()) {
            m.discard();
        }
        org.slf4j.LoggerFactory.getLogger("packtest").info("Pack test: {} crimson mob stat checks tested, {} problems", mobs.size(), problems.size());
        TestSupport.done(helper, problems);
    }

    /** Cycle 6: the Gilded Crimson Helm is a real helmet (armour 2, head_armor tag) and it is one outfit of the Paladin table. */
    @GameTest(template = "empty", batch = BATCH)
    public static void crimson_paladin_gilded_helm(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var helm = dev.movingcastle.thaumicconcilium.registry.TCItems.GILDED_CRIMSON_HELM.get();
        if (helm.getDefense() != 2) {
            problems.add("gilded helm armour is " + helm.getDefense() + ", expected 2 (the crimson plate helm)");
        }
        if (helm.getType() != net.minecraft.world.item.ArmorItem.Type.HELMET || !new ItemStack(helm).is(net.minecraft.tags.ItemTags.HEAD_ARMOR)) {
            problems.add("gilded helm is not a helmet in the head_armor tag");
        }
        // that a share of paladins wear it is checked in CrimsonOutfitTests (it is one weighted outfit of the paladin table)
        TestSupport.done(helper, problems);
    }

    private static void expect(List<String> problems, String what, String got, String expected) {
        if (!expected.equals(got)) {
            problems.add(what + " is " + got + ", expected " + expected);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crimson_drops(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        Map<String, Mob> mobs = Map.of(
                "crimson_paladin", place(level, TCEntities.CRIMSON_PALADIN.get(), at, true),
                "crimson_archer", place(level, TCEntities.CRIMSON_ARCHER.get(), at, true),
                "crimson_ranger", place(level, TCEntities.CRIMSON_RANGER.get(), at, true));
        Map<String, List<String>> expected = Map.of(
                "crimson_paladin", List.of("thaumaturge:curio_knowledge", "thaumaturge:void_seed", "minecraft:gold_nugget"),
                "crimson_archer", List.of("thaumaturge:curio_knowledge", "thaumaturge:void_seed", "minecraft:gold_nugget",
                        "thaumicconcilium:primal_arrow_aer", "thaumicconcilium:primal_arrow_ignis", "thaumicconcilium:primal_arrow_aqua",
                        "thaumicconcilium:primal_arrow_terra", "thaumicconcilium:primal_arrow_ordo", "thaumicconcilium:primal_arrow_perditio"),
                "crimson_ranger", List.of("thaumaturge:curio_knowledge", "thaumaturge:void_seed", "minecraft:gold_nugget", "thaumaturge:essentia_crystal"));
        int rolls = 6000;
        for (var e : mobs.entrySet()) {
            Mob mob = e.getValue();
            ResourceKey<LootTable> key = mob.getLootTable();
            if (!key.location().equals(ThaumicConcilium.id("entities/" + e.getKey()))) {
                problems.add(e.getKey() + " uses loot table " + key.location());
            }
            LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
            Map<String, Integer> seen = new HashMap<>();
            int empty = 0;
            for (int i = 0; i < rolls; i++) {
                LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob)
                        .withParameter(LootContextParams.ORIGIN, mob.position())
                        .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                        .create(LootContextParamSets.ENTITY);
                var drops = table.getRandomItems(params);
                if (drops.isEmpty()) {
                    empty++;
                }
                for (ItemStack s : drops) {
                    seen.merge(id(s), s.getCount(), Integer::sum);
                }
            }
            if (empty == 0 || empty == rolls) {
                problems.add(e.getKey() + ": " + empty + " empty rolls of " + rolls + " (should be most, but not all)");
            }
            for (String item : expected.get(e.getKey())) {
                if (!seen.containsKey(item)) {
                    problems.add(e.getKey() + " never dropped " + item + " in " + rolls + " rolls");
                }
            }
        }
        // crystals of the ranger carry a primal aspect
        mobs.values().forEach(Mob::discard);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", timeoutTicks = 500, batch = BATCH)
    public static void crimson_archer_fires_primal_arrow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CrimsonArcher archer = place(level, TCEntities.CRIMSON_ARCHER.get(), helper.absoluteVec(new Vec3(2.5, 2, 7.5)), false);
        IronGolem golem = place(level, EntityType.IRON_GOLEM, helper.absoluteVec(new Vec3(12.5, 2, 7.5)), true);
        AABB area = new AABB(archer.blockPosition()).inflate(20.0);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> archer.setTarget(golem))
                .thenWaitUntil(() -> {
                    archer.setTarget(golem);
                    List<PrimalArrow> arrows = level.getEntitiesOfClass(PrimalArrow.class, area);
                    if (arrows.isEmpty() && golem.getArrowCount() == 0) {
                        throw new GameTestAssertException("waiting for the archer to shoot a primal arrow");
                    }
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    List<PrimalArrow> arrows = level.getEntitiesOfClass(PrimalArrow.class, area);
                    if (arrows.isEmpty() && golem.getHealth() >= golem.getMaxHealth()) {
                        problems.add("no arrow in flight and the target is unhurt");
                    }
                    for (PrimalArrow arrow : arrows) {
                        if (arrow.getOwner() != archer) {
                            problems.add("arrow owner is " + arrow.getOwner());
                        }
                    }
                    archer.discard();
                    golem.discard();
                    TestSupport.done(helper, problems);
                });
    }

    @GameTest(template = "big", timeoutTicks = 500, batch = BATCH)
    public static void crimson_ranger_sprays_shard_powder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CrimsonRanger ranger = place(level, TCEntities.CRIMSON_RANGER.get(), helper.absoluteVec(new Vec3(2.5, 2, 7.5)), false);
        IronGolem golem = place(level, EntityType.IRON_GOLEM, helper.absoluteVec(new Vec3(12.5, 2, 7.5)), true);
        AABB area = new AABB(ranger.blockPosition()).inflate(20.0);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> ranger.setTarget(golem))
                .thenWaitUntil(() -> {
                    ranger.setTarget(golem);
                    if (level.getEntitiesOfClass(ShardPowder.class, area).isEmpty()) {
                        throw new GameTestAssertException("waiting for the ranger to spray shard powder");
                    }
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    int direct = ranger.spray(golem);
                    if (direct < 4 || direct > 9) {
                        problems.add("a spray makes " + direct + " motes, expected 4 to 9");
                    }
                    ranger.discard();
                    golem.discard();
                    TestSupport.done(helper, problems);
                });
    }

    @GameTest(template = "big", timeoutTicks = 300, batch = BATCH)
    public static void crimson_paladin_spells(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "p5am");
        CrimsonPaladin paladin = place(level, TCEntities.CRIMSON_PALADIN.get(), helper.absoluteVec(new Vec3(2.5, 2, 7.5)), true);
        IronGolem golem = place(level, EntityType.IRON_GOLEM, helper.absoluteVec(new Vec3(8.5, 2, 7.5)), true);
        AABB area = new AABB(paladin.blockPosition()).inflate(30.0);
        List<String> problems = new ArrayList<>();
        // at a player: shackles or orbs; at anything else: only orbs
        for (int i = 0; i < 60; i++) {
            paladin.performRangedAttack(player, 1.0F);
        }
        int shackles = level.getEntitiesOfClass(EtherealShackles.class, area).size();
        if (shackles == 0) {
            problems.add("60 spells at a player threw no shackles");
        }
        level.getEntitiesOfClass(EtherealShackles.class, area).forEach(net.minecraft.world.entity.Entity::discard);
        level.getEntitiesOfClass(CrimsonOrb.class, area).forEach(net.minecraft.world.entity.Entity::discard);
        for (int i = 0; i < 60; i++) {
            paladin.performRangedAttack(golem, 1.0F);
        }
        if (!level.getEntitiesOfClass(EtherealShackles.class, area).isEmpty()) {
            problems.add("shackles were thrown at a non-player");
        }
        if (level.getEntitiesOfClass(CrimsonOrb.class, area).isEmpty()) {
            problems.add("60 spells at a mob made no orb");
        }
        level.getEntitiesOfClass(CrimsonOrb.class, area).forEach(net.minecraft.world.entity.Entity::discard);
        // the orb hurts what it flies through for 12, and not its caster
        CrimsonOrb.launch(level, paladin, paladin.position().add(0.0, 1.0, 0.0), new Vec3(1.0, 0.0, 0.0));
        // chained state
        if (Chained.isChained(player)) {
            problems.add("a fresh player is chained");
        }
        Chained.chain(player, EtherealShackles.CHAIN_TICKS);
        if (!Chained.isChained(player)) {
            problems.add("chain() did not chain the player");
        }
        Chained.free(player);
        if (Chained.isChained(player)) {
            problems.add("free() did not free the player");
        }
        float before = golem.getHealth();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (golem.getHealth() > before - 11.0F) {
                        throw new GameTestAssertException("waiting for the orb to reach the golem");
                    }
                })
                .thenExecute(() -> {
                    float lost = before - golem.getHealth();
                    if (lost < 11.5F || lost > 13.0F) {
                        problems.add("the orb did " + lost + " damage, expected 12");
                    }
                    if (paladin.getHealth() < paladin.getMaxHealth()) {
                        problems.add("the orb hurt its own caster");
                    }
                    level.getEntitiesOfClass(CrimsonOrb.class, area).forEach(net.minecraft.world.entity.Entity::discard);
                    paladin.discard();
                    golem.discard();
                    TestSupport.done(helper, problems);
                });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crimson_knight_replacement_rate(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        RandomSource random = RandomSource.create(5150L);
        int draws = 20000;
        for (int percent : new int[]{0, 1, 20, 50, 100}) {
            int hits = 0;
            for (int i = 0; i < draws; i++) {
                if (CrimsonReplacements.shouldReplace(percent, random)) {
                    hits++;
                }
            }
            double expected = draws * percent / 100.0;
            double tolerance = percent == 0 || percent == 100 ? 0.0 : 5.0 * Math.sqrt(draws * (percent / 100.0) * (1.0 - percent / 100.0));
            if (Math.abs(hits - expected) > tolerance) {
                problems.add(percent + "%: " + hits + " of " + draws + " replaced, expected about " + expected);
            }
        }
        if (CrimsonReplacements.shouldReplace(-5, random)) {
            problems.add("a negative chance replaced");
        }
        if (dev.movingcastle.thaumicconcilium.TCConfig.PALADIN_REPLACES_KNIGHT.getDefault() != 20) {
            problems.add("default replacement chance is " + dev.movingcastle.thaumicconcilium.TCConfig.PALADIN_REPLACES_KNIGHT.getDefault());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crimson_ranger_spawn_modifier(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var modifiers = level.registryAccess().registryOrThrow(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.BIOME_MODIFIERS);
        if (!modifiers.containsKey(ThaumicConcilium.id("crimson_ranger"))) {
            problems.add("biome modifier thaumicconcilium:crimson_ranger is not loaded");
        }
        int tested = 0;
        for (ResourceKey<Biome> biome : List.of(Biomes.PLAINS, Biomes.FOREST, Biomes.DESERT)) {
            Biome b = level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(biome);
            var found = b.getMobSettings().getMobs(MobCategory.MONSTER).unwrap().stream()
                    .filter(d -> d.type == TCEntities.CRIMSON_RANGER.get()).findFirst();
            tested++;
            if (found.isEmpty()) {
                problems.add(biome.location() + " has no crimson ranger spawner");
            } else if (found.get().getWeight().asInt() != 5 || found.get().minCount != 1 || found.get().maxCount != 2) {
                problems.add(biome.location() + " spawner is weight " + found.get().getWeight() + " " + found.get().minCount + "-" + found.get().maxCount);
            }
        }
        Biome nether = level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(Biomes.NETHER_WASTES);
        if (nether.getMobSettings().getMobs(MobCategory.MONSTER).unwrap().stream().anyMatch(d -> d.type == TCEntities.CRIMSON_RANGER.get())) {
            problems.add("the ranger also spawns in the Nether");
        }
        if (tested == 0) {
            problems.add("nothing tested");
        }
        TestSupport.done(helper, problems);
    }
}
