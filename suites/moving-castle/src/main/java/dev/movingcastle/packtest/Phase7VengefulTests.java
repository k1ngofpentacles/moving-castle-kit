package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.mob.VengefulGolem;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.world.Enslave;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Phase 7, cycle 2: the Vengeful Golem (design section 4). The golem is not added to the level: only its rules are exercised. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase7VengefulTests {
    private static final String BATCH = "phase7_vengeful";

    private Phase7VengefulTests() {
    }

    private static VengefulGolem golem(ServerLevel level, Vec3 at) {
        VengefulGolem g = TCEntities.VENGEFUL_GOLEM.get().create(level);
        g.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return g;
    }

    private static boolean rollPasses(VengefulGolem g, long seed) {
        g.getRandom().setSeed(seed);
        return g.getRandom().nextInt(10) >= 2;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vengeful_golem_attributes_bell_and_egg(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        VengefulGolem g = golem(level, helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        double[][] want = {{0, 32.0}, {1, 0.5}, {2, 20.0}, {3, 5.0}};
        var attrs = List.of(Attributes.FOLLOW_RANGE, Attributes.MOVEMENT_SPEED, Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE);
        for (double[] w : want) {
            double got = g.getAttributeBaseValue(attrs.get((int) w[0]));
            if (Math.abs(got - w[1]) > 1e-6) {
                problems.add(attrs.get((int) w[0]).getRegisteredName() + " is " + got + ", want " + w[1]);
            }
        }
        if (TCEntities.VENGEFUL_GOLEM.get().getCategory() != MobCategory.MONSTER) {
            problems.add("category is " + TCEntities.VENGEFUL_GOLEM.get().getCategory());
        }
        if (TCItems.VENGEFUL_GOLEM_SPAWN_EGG == null || !BuiltInRegistries.ITEM.containsKey(ThaumicConcilium.id("vengeful_golem_spawn_egg"))) {
            problems.add("no spawn egg");
        }
        g.finalizeSpawn(level, level.getCurrentDifficultyAt(g.blockPosition()), MobSpawnType.COMMAND, null);
        ItemStack held = g.getItemBySlot(EquipmentSlot.MAINHAND);
        if (!BuiltInRegistries.ITEM.getKey(held.getItem()).toString().equals("thaumaturge:golem_bell")) {
            problems.add("main hand holds " + held);
        }
        if (g.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getList("HandDropChances", 5).getFloat(0) != 0.0F) {
            problems.add("the bell drop chance is not 0");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vengeful_golem_ranged_goal_refuses_inside_one_block(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        ServerPlayer p = TestSupport.player(helper, "p7vgoal");
        VengefulGolem g = golem(level, at);
        RangedAttackGoal goal = g.goalSelector.getAvailableGoals().stream().map(w -> w.getGoal())
                .filter(x -> x instanceof RangedAttackGoal).map(x -> (RangedAttackGoal) x).findFirst().orElse(null);
        if (goal == null) {
            problems.add("no ranged attack goal");
        } else {
            g.setTarget(p);
            p.moveTo(at.x + 0.5, at.y, at.z);
            if (goal.canUse()) {
                problems.add("the goal takes a target half a block away");
            }
            p.moveTo(at.x + 5.0, at.y, at.z);
            if (!goal.canUse()) {
                problems.add("the goal refuses a target five blocks away");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void vengeful_golem_enslaves_in_sight_and_releases_otherwise(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        ServerPlayer p = TestSupport.player(helper, "p7venslave");
        VengefulGolem g = golem(level, at);
        p.moveTo(at.x + 5.0, at.y, at.z);
        BlockPos wall = helper.absolutePos(new BlockPos(3, 1, 1));
        int enslaved = 0, released = 0;
        for (long seed = 0; seed < 60; seed++) {
            boolean passes = rollPasses(g, seed);
            Enslave.set(p, !passes);                      // start from the opposite state so a change is visible
            g.getRandom().setSeed(seed);
            g.performRangedAttack(p, 1.0F);
            if (Enslave.isEnslaved(p) != passes) {
                problems.add("seed " + seed + " (roll " + (passes ? "passes" : "fails") + ", in sight): enslaved is " + Enslave.isEnslaved(p)
                        + " los=" + g.hasLineOfSight(p) + " golem=" + g.position() + " player=" + p.position() + " level=" + (g.level() == p.level()));
            }
            if (passes) {
                enslaved++;
            } else {
                released++;
            }
        }
        if (enslaved == 0 || released == 0) {
            problems.add("the seeds never covered both outcomes: " + enslaved + " enslaved, " + released + " released");
        }
        // out of sight: always released, whatever the roll
        for (int y = 0; y < 3; y++) {
            for (int z = -1; z <= 1; z++) {
                level.setBlock(wall.offset(0, y, z), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        for (long seed = 0; seed < 20; seed++) {
            Enslave.set(p, true);
            g.getRandom().setSeed(seed);
            g.performRangedAttack(p, 1.0F);
            if (Enslave.isEnslaved(p)) {
                problems.add("seed " + seed + ": enslaved through a wall");
            }
        }
        Enslave.set(p, false);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void vengeful_golem_never_enslaves_with_earmuffs(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // R6 A (phase 10-5): thaumicconcilium:muffles_bells holds our Earmuffs and nothing else by default.
        ServerPlayer p = TestSupport.player(helper, "p7vmuff");
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(TCItems.EARMUFFS.get()));
        if (!VengefulGolem.muffed(p)) {
            problems.add("muffed() is false with our Earmuffs on");
        }
        for (ItemStack head : new ItemStack[] {new ItemStack(net.minecraft.world.item.Items.IRON_HELMET),
                new ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET),
                new ItemStack(net.minecraft.world.item.Items.CARVED_PUMPKIN), ItemStack.EMPTY}) {
            p.setItemSlot(EquipmentSlot.HEAD, head);
            if (VengefulGolem.muffed(p)) {
                problems.add("muffed() is true for " + head);
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void vengeful_golem_sends_mobs_wandering(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        VengefulGolem g = golem(level, at);
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(6, 1, 6));
        helper.runAfterDelay(10, () -> {
            List<String> problems = new ArrayList<>();
            int sent = 0;
            for (int i = 0; i < 40; i++) {
                z.getNavigation().stop();
                g.performRangedAttack(z, 1.0F);
                if (z.getNavigation().getTargetPos() != null) {
                    sent++;
                }
            }
            z.discard();
            if (sent == 0) {
                problems.add("a mob target was never sent anywhere in 40 attacks");
            }
            if (sent < 20) {
                problems.add("only " + sent + " of 40 attacks sent the mob anywhere (original: nine in ten)");
            }
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vengeful_golem_data_tag_loot_spawn_and_bestiary(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        EntityType<VengefulGolem> type = TCEntities.VENGEFUL_GOLEM.get();
        if (!type.is(Enslave.ENSLAVERS)) {
            problems.add("thaumicconcilium:enslavers does not contain the golem");
        }
        // loot: 0 or 1 fragments, +1 per looting level
        VengefulGolem g = golem(level, at);
        if (!g.getLootTable().location().equals(ThaumicConcilium.id("entities/vengeful_golem"))) {
            problems.add("loot table " + g.getLootTable().location());
        }
        LootTable table = level.getServer().reloadableRegistries().getLootTable(g.getLootTable());
        Set<Integer> plain = new HashSet<>();
        for (int i = 0; i < 400; i++) {
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, g)
                    .withParameter(LootContextParams.ORIGIN, g.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            int n = 0;
            for (ItemStack s : table.getRandomItems(params)) {
                if (s.isEmpty()) {
                    continue;
                }
                if (BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals("thaumaturge:curio_knowledge")) {
                    n += s.getCount();
                } else {
                    problems.add("unexpected drop " + s);
                }
            }
            plain.add(n);
        }
        if (!plain.equals(Set.of(0, 1))) {
            problems.add("counts without looting were " + plain + ", want exactly {0, 1}");
        }
        ServerPlayer killer = TestSupport.player(helper, "p7vloot");
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING), 3);
        killer.setItemSlot(EquipmentSlot.MAINHAND, sword);
        Set<Integer> looted = new HashSet<>();
        for (int i = 0; i < 400; i++) {
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, g)
                    .withParameter(LootContextParams.ORIGIN, g.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(killer))
                    .withParameter(LootContextParams.ATTACKING_ENTITY, killer)
                    .create(LootContextParamSets.ENTITY);
            int n = 0;
            for (ItemStack s : table.getRandomItems(params)) {
                n += s.getCount();
            }
            looted.add(n);
        }
        if (!looted.equals(Set.of(3, 4))) {
            problems.add("counts with looting III were " + looted + ", want exactly {3, 4}");
        }
        // spawning: the modifier exists and the biomes carry the spawn at the configured weight
        var modifiers = level.registryAccess().registryOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS);
        if (modifiers.get(ThaumicConcilium.id("vengeful_golem")) == null) {
            problems.add("no biome modifier thaumicconcilium:vengeful_golem");
        }
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        for (ResourceKey<net.minecraft.world.level.biome.Biome> key : List.of(Biomes.PLAINS, Biomes.NETHER_WASTES, Biomes.THE_END)) {
            var spawns = biomes.getHolderOrThrow(key).value().getMobSettings().getMobs(MobCategory.MONSTER);
            var entry = spawns.unwrap().stream().filter(s -> s.type == type).findFirst().orElse(null);
            if (entry == null) {
                problems.add(key.location() + " has no Vengeful Golem spawn");
            } else if (entry.getWeight().asInt() != dev.movingcastle.thaumicconcilium.TCConfig.vengefulGolemSpawnWeight()
                    || entry.minCount != 1 || entry.maxCount != 2) {
                problems.add(key.location() + ": weight " + entry.getWeight().asInt() + " group " + entry.minCount + "-" + entry.maxCount);
            }
        }
        // bestiary: the scan lists the golem and the entry has its addendum
        problems.addAll(resourceMentions("thaumaturge/scan/fallen.json", helper, "thaumicconcilium:vengeful_golem"));
        problems.addAll(resourceMentions("thaumaturge/research_entry/fallen.json", helper,
                "research.thaumicconcilium.fallen.vengeful", "scanned/entity/thaumicconcilium/vengeful_golem"));
        // spawn placement: the monster rule
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            problems.add("test world is peaceful");
        }
        TestSupport.done(helper, problems);
    }

    private static List<String> resourceMentions(String path, GameTestHelper helper, String... needles) {
        List<String> out = new ArrayList<>();
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", path);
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
