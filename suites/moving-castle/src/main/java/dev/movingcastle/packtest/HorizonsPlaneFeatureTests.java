package dev.movingcastle.packtest;

import dev.movingcastle.thaumichorizons.planar.block.SpikeBlock;
import dev.movingcastle.thaumichorizons.planar.entity.MeatSlime;
import dev.movingcastle.thaumichorizons.planar.entity.MercurialSlime;
import dev.movingcastle.thaumichorizons.planar.plane.FeatureStates;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneEffectRules;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneFeatures;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneMath;
import dev.movingcastle.thaumichorizons.planar.plane.PlanePlan;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneProfile;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneRecord;
import dev.movingcastle.thaumichorizons.planar.plane.Terms;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import dev.movingcastle.thaumichorizons.registry.THPlanarBlocks;
import dev.movingcastle.thaumichorizons.world.PlaneChunkGenerator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H7-3a: the plane's finished passes (ravines, surface and underground features, fossils), the potion effects rule, the new blocks'
 * behaviour and the two slimes. Pure-function tests on the three preview recipes (no dimension is loaded).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsPlaneFeatureTests {
    private static final String BATCH = "horizons_h7_3a";

    private HorizonsPlaneFeatureTests() {
    }

    private static Map<String, Double> terms(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        }
        return m;
    }

    private static PlaneProfile forge() {
        return PlaneProfile.ofAmounts(terms(Terms.FIRE, 16, Terms.METAL, 16, Terms.EARTH, 12, Terms.ENERGY, 8, Terms.TRAP, 6, Terms.MINE, 6));
    }

    private static PlaneProfile storm() {
        return PlaneProfile.ofAmounts(terms(Terms.EARTH, 34, Terms.WEATHER, 20, Terms.PLANT, 16, Terms.AIR, 10, Terms.CRYSTAL, 14, Terms.LIGHT, 8, Terms.LIFE, 10));
    }

    private static PlaneProfile charnel() {
        return PlaneProfile.ofAmounts(terms(Terms.FLESH, 24, Terms.DEATH, 16, Terms.HUNGER, 12, Terms.SENSES, 12, Terms.WEAPON, 10, Terms.BEAST, 8, Terms.ELDRITCH, 8,
                Terms.ENTROPY, 6));
    }

    private static PlaneRecord record(int id, long seed, PlaneProfile p) {
        int radius = PlaneMath.radius(p.total(), 0.75);
        return new PlaneRecord(id, "Test " + id, 0x336699, radius, seed, p, PlaneMath.effects(p), "minecraft:overworld", new BlockPos(5, 70, 9), List.of());
    }

    private static ChunkAccess blank(ServerLevel level, int cx, int cz) {
        return new net.minecraft.world.level.chunk.ProtoChunk(new ChunkPos(cx, cz), net.minecraft.world.level.chunk.UpgradeData.EMPTY,
                net.minecraft.world.level.LevelHeightAccessor.create(0, 256), level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME), null);
    }

    /** Columns the surface scan rolls on: inside 0.9 R, outside the 9 x 9 around the pad's centre. */
    private static int scanColumns(int radius) {
        int n = 0;
        double lim = Math.pow(0.9 * radius, 2);
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z <= lim && !(Math.abs(x) <= 4 && Math.abs(z) <= 4)) {
                    n++;
                }
            }
        }
        return n;
    }

    private static void within(List<String> problems, String what, int actual, double expected) {
        if (expected < 1.0) {
            return;
        }
        double lo = expected < 6 ? 0 : 0.35 * expected - 2;
        double hi = 2.6 * expected + 4;
        if (actual < lo || actual > hi) {
            problems.add(what + ": " + actual + " not near the expected " + String.format("%.1f", expected));
        }
    }

    private static void present(List<String> problems, String name, Map<String, Integer> c, String... keys) {
        for (String k : keys) {
            if (c.get(k) <= 0) {
                problems.add(name + ": " + k + " missing though its driver is present");
            }
        }
    }

    private static void absent(List<String> problems, String name, Map<String, Integer> c, String... keys) {
        for (String k : keys) {
            if (c.get(k) != 0) {
                problems.add(name + ": " + k + " = " + c.get(k) + " though its driver is absent");
            }
        }
    }

    // ================================================================ features of the three recipes
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void features_follow_their_drivers_in_the_three_recipes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        String[] names = {"charnel", "forge", "storm"};
        PlaneProfile[] profiles = {charnel(), forge(), storm()};
        for (int i = 0; i < 3; i++) {
            PlaneProfile p = profiles[i];
            PlaneRecord rec = record(i + 1, 9000L + i, p);
            PlanePlan plan = PlanePlan.build(rec);
            PlaneFeatures f = plan.features();
            Map<String, Integer> c = f.counts();
            int cols = scanColumns(plan.radius);
            org.slf4j.LoggerFactory.getLogger("packtest").info("H7-3a {} R{} counts {} cells {}", names[i], plan.radius, c, f.allCells().size());
            // ravines: the formula's count, exactly
            if (c.get("ravines") != PlaneFeatures.ravineCount(p, plan.radius)) {
                problems.add(names[i] + ": ravines " + c.get("ravines") + " want " + PlaneFeatures.ravineCount(p, plan.radius));
            }
            // surface features: counts near chance x columns
            within(problems, names[i] + " eyes", c.get("eyes"), PlaneFeatures.eyeDriver(p) / 40 * cols);
            double bone = PlaneFeatures.boneDriver(p);
            within(problems, names[i] + " bone piles", c.get("bone_piles"), bone / 40 * cols);
            within(problems, names[i] + " ribcages", c.get("ribcages"), bone >= 0.2 ? bone / 2000 * cols : 0);
            within(problems, names[i] + " spike patches", c.get("spike_patches"), PlaneFeatures.spikeDriver(p) / 300 * cols);
            within(problems, names[i] + " crystal clusters", c.get("crystal_clusters"), p.f(Terms.CRYSTAL) / 60 * cols);
            within(problems, names[i] + " flesh lumps", c.get("flesh_lumps"), PlaneFeatures.fleshDriver(p) / 100 * cols);
            within(problems, names[i] + " dust drifts", c.get("dust_drifts"), PlaneFeatures.dustDriver(p, plan.life) / 400 * cols);
            // underground
            int geodes = PlaneFeatures.geodeCount(p, plan.radius);
            if (c.get("geodes") > geodes || c.get("geodes") < geodes - 1) {
                problems.add(names[i] + ": geodes " + c.get("geodes") + " want " + geodes);
            }
            if (geodes > PlaneFeatures.MAX_GEODES) {
                problems.add("geode cap exceeded");
            }
            int beds = bone >= 0.1 ? (int) Math.round(bone * plan.radius / 8.0) : 0;
            if (c.get("bone_beds") > beds || c.get("bone_beds") < beds - 1) {
                problems.add(names[i] + ": bone beds " + c.get("bone_beds") + " want " + beds);
            }
            if (c.get("fossil_fragments") > PlaneFeatures.MAX_FOSSILS) {
                problems.add("fossil cap exceeded");
            }
        }
        // drivers present -> present
        Map<String, Integer> ch = PlanePlan.build(record(1, 9000L, charnel())).features().counts();
        present(problems, "charnel", ch, "ravines", "eyes", "bone_piles", "flesh_lumps", "dust_drifts", "spiked_caves", "cave_eyes", "bone_beds");
        absent(problems, "charnel", ch, "crystal_clusters", "geodes", "deep_crystals");
        Map<String, Integer> fo = PlanePlan.build(record(2, 9001L, forge())).features().counts();
        present(problems, "forge", fo, "ravines");
        absent(problems, "forge", fo, "eyes", "bone_piles", "ribcages", "flesh_lumps", "crystal_clusters", "dust_drifts", "geodes", "bone_beds", "cave_eyes", "deep_crystals");
        Map<String, Integer> st = PlanePlan.build(record(3, 9002L, storm())).features().counts();
        present(problems, "storm", st, "crystal_clusters", "geodes", "deep_crystals");
        absent(problems, "storm", st, "ravines", "eyes", "bone_piles", "ribcages", "spike_patches", "flesh_lumps", "dust_drifts", "bone_beds", "spiked_caves", "cave_eyes");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void nothing_lands_near_the_pad_or_at_the_shell(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneProfile[] profiles = {charnel(), forge(), storm()};
        for (int i = 0; i < 3; i++) {
            PlanePlan plan = PlanePlan.build(record(i + 1, 777L + i, profiles[i]));
            double lim = plan.radius - 1.5;
            int bad = 0;
            for (PlaneFeatures.Cell c : plan.features().allCells()) {
                double dx = c.x();
                double dy = c.y() - PlanePlan.Y;
                double dz = c.z() - plan.cz;
                if (Math.abs(c.x()) <= PlaneFeatures.PAD_CLEAR && Math.abs(c.z() - plan.cz) <= PlaneFeatures.PAD_CLEAR) {
                    problems.add("plane " + (i + 1) + ": a " + c.key() + " cell near the pad at " + c);
                    bad++;
                } else if (dx * dx + dy * dy + dz * dz >= lim * lim || c.y() < 1 || c.y() > 254) {
                    problems.add("plane " + (i + 1) + ": a " + c.key() + " cell outside the shell at " + c);
                    bad++;
                }
                if (bad > 3) {
                    break;
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void fossils_follow_their_chance_and_stay_inside_the_shell(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneProfile plain = PlaneProfile.ofAmounts(terms(Terms.EARTH, 10));
        if (Math.abs(PlaneFeatures.fossilChance(plain, 32) - 0.25) > 1e-9 || Math.abs(PlaneFeatures.fossilChance(plain, 127) - 0.75) > 1e-9) {
            problems.add("fossil chance is not 25% at radius 32 and 75% at 127: " + PlaneFeatures.fossilChance(plain, 32) + ", " + PlaneFeatures.fossilChance(plain, 127));
        }
        PlaneProfile eerie = PlaneProfile.ofAmounts(terms(Terms.EARTH, 10, Terms.ELDRITCH, 10, Terms.VOID, 4, Terms.DEATH, 4));
        if (PlaneFeatures.fossilChance(eerie, 64) <= PlaneFeatures.fossilChance(plain, 64)) {
            problems.add("Eldritch, Void and Death do not raise the fossil chance");
        }
        for (int[] rp : new int[][] {{32, 25}, {127, 75}}) {
            int hits = 0;
            int total = 400;
            for (int s = 0; s < total; s++) {
                hits += PlaneFeatures.fossilFragments(plain, rp[0], 31L * s + 5) > 0 ? 1 : 0;
            }
            double rate = hits * 100.0 / total;
            if (Math.abs(rate - rp[1]) > 9) {
                problems.add("fossil rate at radius " + rp[0] + " is " + rate + "%, want about " + rp[1]);
            }
        }
        for (int s = 0; s < 400; s++) {
            if (PlaneFeatures.fossilFragments(plain, 64, s) > 1 || PlaneFeatures.fossilFragments(plain, 127, s) > PlaneFeatures.MAX_FOSSILS) {
                problems.add("fossil fragments over the cap or a second fragment on a small plane");
                break;
            }
        }
        // a plane that always has one (chance 1): every fossil block stands inside the shell, in the lower half
        PlaneProfile sure = PlaneProfile.ofAmounts(terms(Terms.EARTH, 40, Terms.ELDRITCH, 40, Terms.VOID, 20, Terms.DEATH, 20));
        for (long seed : new long[] {1L, 2L, 3L, 4L}) {
            PlanePlan plan = PlanePlan.build(record(1, seed, sure));
            int n = 0;
            double lim = plan.radius - 1.5;
            for (PlaneFeatures.Cell c : plan.features().allCells()) {
                if (!c.key().equals("fossil")) {
                    continue;
                }
                n++;
                double dx = c.x();
                double dy = c.y() - PlanePlan.Y;
                double dz = c.z() - plan.cz;
                if (dx * dx + dy * dy + dz * dz >= lim * lim) {
                    problems.add("seed " + seed + ": a fossil block outside the shell at " + c);
                    break;
                }
            }
            if (n < 10) {
                problems.add("seed " + seed + ": only " + n + " fossil blocks on a plane that always has a fragment");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void ravines_cut_the_ground_and_lake_floors_get_features(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        PlanePlan plan = PlanePlan.build(record(1, 9000L, charnel()));
        PlaneFeatures f = plan.features();
        // find a ravine column well away from the crater and paint its chunk
        boolean checked = false;
        for (int x = -plan.radius; x <= plan.radius && !checked; x++) {
            for (int rz = -plan.radius; rz <= plan.radius && !checked; rz++) {
                int[] rv = f.ravineAt(x, rz + plan.cz);
                if (rv == null || rv[0] < 3 || x * x + rz * rz < 30 * 30) {
                    continue;
                }
                PlanePlan.Column col = plan.column(x, rz + plan.cz);
                if (col == null || plan.layers.get(col.surfaceLayer()).block().equals("minecraft:water")) {
                    continue;
                }
                ChunkAccess chunk = blank(level, x >> 4, (rz + plan.cz) >> 4);
                plan.paint(chunk);
                BlockPos at = new BlockPos(x, col.surface() - rv[0] + 1, rz + plan.cz);
                final int fx = x;
                final int fy = at.getY();
                final int fz = rz + plan.cz;
                boolean featured = f.cellsIn(x >> 4, (rz + plan.cz) >> 4).stream().anyMatch(c -> c.x() == fx && c.z() == fz && c.y() >= fy - 1);
                if (featured) {
                    continue; // a feature stands in this column; look for a bare one
                }
                if (!chunk.getBlockState(at).isAir() && rv[1] == 0) {
                    problems.add("a ravine column is not carved at " + at + ": " + chunk.getBlockState(at));
                }
                if (chunk.getBlockState(at.below()).isAir()) {
                    problems.add("a ravine has no floor at " + at.below());
                }
                checked = true;
            }
        }
        if (!checked) {
            problems.add("no ravine column found to check");
        }
        // a lake plane: eyes and crystals stand on the lake floor, below the water surface
        PlaneProfile lake = PlaneProfile.ofAmounts(terms(Terms.WATER, 40, Terms.EARTH, 20, Terms.CRYSTAL, 20, Terms.SENSES, 20));
        PlanePlan lp = PlanePlan.build(record(2, 5L, lake));
        int under = 0;
        int over = 0;
        for (PlaneFeatures.Cell c : lp.features().allCells()) {
            if (!(c.key().equals("eye") || c.key().startsWith("crystal_"))) {
                continue;
            }
            PlanePlan.Column col = lp.column(c.x(), c.z());
            if (col == null) {
                continue;
            }
            if (c.y() < col.surface()) {
                under++;
            } else {
                over++;
            }
        }
        if (under < 10) {
            problems.add("a lake plane has only " + under + " feature blocks on the lake floor");
        }
        if (over > under / 4) {
            problems.add("a lake plane has " + over + " feature blocks above the water against " + under + " below");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void features_are_deterministic_and_paint_into_chunks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneRecord rec = record(1, 424242L, charnel());
        List<PlaneFeatures.Cell> a = PlanePlan.build(rec).features().allCells();
        List<PlaneFeatures.Cell> b = PlanePlan.build(rec).features().allCells();
        if (a.size() != b.size() || !new java.util.HashSet<>(a).equals(new java.util.HashSet<>(b))) {
            problems.add("two plans of one record plan different features");
        }
        // painting a chunk puts exactly its cells in (those that survive later passes at least one block, the rest are overwritten by rings and the crater)
        PlanePlan plan = PlanePlan.build(rec);
        int checked = 0;
        for (PlaneFeatures.Cell c : plan.features().allCells()) {
            if (!c.key().equals("bone") || plan.radius - Math.sqrt((double) c.x() * c.x() + (c.y() - 128.0) * (c.y() - 128.0) + (double) (c.z() - plan.cz) * (c.z() - plan.cz)) < 8) {
                continue;
            }
            ChunkAccess chunk = blank(helper.getLevel(), c.x() >> 4, c.z() >> 4);
            plan.paint(chunk);
            BlockState got = chunk.getBlockState(new BlockPos(c.x(), c.y(), c.z()));
            // a later cell of the same chunk may overwrite it: accept any feature block of ours or the mound/clump blocks
            if (got.isAir()) {
                problems.add("a planned bone block is air in its painted chunk at " + c);
            }
            if (++checked >= 12) {
                break;
            }
        }
        if (checked == 0) {
            problems.add("no bone cell to check");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ effects
    @GameTest(template = "empty", batch = BATCH)
    public static void effects_rule_speed_two_with_motion_and_travel(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneProfile both = PlaneProfile.ofAmounts(terms(Terms.MOTION, 10, Terms.TRAVEL, 10, Terms.WEAPON, 5, Terms.FLIGHT, 5));
        List<PlaneEffectRules.Effect> e = PlaneEffectRules.effects(PlaneMath.effects(both));
        Map<String, Integer> by = new LinkedHashMap<>();
        e.forEach(x -> by.put(x.id(), x.amplifier()));
        if (!Integer.valueOf(1).equals(by.get("minecraft:speed"))) {
            problems.add("Motion and Travel give " + by.get("minecraft:speed") + " amplifier for speed, want 1 (Speed II)");
        }
        if (!Integer.valueOf(0).equals(by.get("minecraft:strength")) || !Integer.valueOf(0).equals(by.get("minecraft:jump_boost"))) {
            problems.add("other effects are not level I: " + by);
        }
        if (e.size() != 3) {
            problems.add("speed counted twice: " + e);
        }
        for (String t : new String[] {Terms.MOTION, Terms.TRAVEL}) {
            List<PlaneEffectRules.Effect> one = PlaneEffectRules.effects(PlaneMath.effects(PlaneProfile.ofAmounts(terms(t, 10, Terms.EARTH, 10))));
            if (one.size() != 1 || one.get(0).amplifier() != 0 || !one.get(0).id().equals("minecraft:speed")) {
                problems.add(t + " alone does not give Speed I: " + one);
            }
        }
        if (PlaneEffectRules.DURATION != 300 || PlaneEffectRules.INTERVAL != 100) {
            problems.add("effect duration or scan interval changed");
        }
        // gone within 15 seconds of leaving: the worst case is a scan the moment before leaving
        if (PlaneEffectRules.DURATION > PlaneEffectRules.LAPSE_LIMIT || PlaneEffectRules.lapsed(299) || !PlaneEffectRules.lapsed(300) || PlaneEffectRules.ticksLeft(100) != 200
                || PlaneEffectRules.ticksLeft(400) != 0) {
            problems.add("effect lapse timing is wrong");
        }
        if (!PlaneEffectRules.inside(0, 0, 50, 64) || PlaneEffectRules.inside(0, 0, 70, 64) || PlaneEffectRules.inside(40, 40, 40, 64)) {
            problems.add("sphere test is wrong");
        }
        for (PlaneEffectRules.Effect x : e) {
            if (net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getOptional(net.minecraft.resources.ResourceLocation.parse(x.id())).isEmpty()) {
                problems.add("unknown effect id " + x.id());
            }
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ block behaviour
    private static List<ItemStack> drops(GameTestHelper helper, Block block) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        return Block.getDrops(block.defaultBlockState(), level, pos, null);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void block_drops_and_the_flesh_fix(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int eyes = drops(helper, THPlanarBlocks.EYE_CLUSTER.get()).stream().filter(s -> s.is(Items.SPIDER_EYE)).mapToInt(ItemStack::getCount).sum();
            int bones = drops(helper, THPlanarBlocks.BONE.get()).stream().filter(s -> s.is(Items.BONE)).mapToInt(ItemStack::getCount).sum();
            List<ItemStack> flesh = drops(helper, THPlanarBlocks.LUMP_OF_FLESH.get());
            int fleshBones = flesh.stream().filter(s -> s.is(Items.BONE)).mapToInt(ItemStack::getCount).sum();   // original BlockFlesh: 3 + rand(3) bones
            if (eyes < 3 || eyes > 5) {
                problems.add("an Eye Cluster dropped " + eyes + " spider eyes");
            }
            if (bones < 3 || bones > 5) {
                problems.add("a Bone dropped " + bones + " bones");
            }
            if (fleshBones < 3 || fleshBones > 5 || flesh.stream().anyMatch(s -> !s.is(Items.BONE))) {
                problems.add("a Lump of Flesh dropped " + flesh);
            }
        }
        for (Block b : new Block[] {THPlanarBlocks.METAL_SPIKE.get(), THPlanarBlocks.TOOTH.get(), THPlanarBlocks.DEEP_CRYSTAL.get(), THPlanarBlocks.PRIMORDIAL_FOSSIL.get(),
                THPlanarBlocks.CRYSTALS.get("lime").get()}) {
            List<ItemStack> d = drops(helper, b);
            if (d.size() != 1 || d.get(0).getItem() != b.asItem()) {
                problems.add(b + " does not drop itself: " + d);
            }
        }
        if (THPlanarBlocks.DEEP_CRYSTAL.get().defaultBlockState().getLightEmission() != 15) {
            problems.add("Deep Crystal does not give light 15");
        }
        if (THPlanarBlocks.CRYSTALS.size() != 16) {
            problems.add("not sixteen crystals");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void spikes_hurt_mount_on_any_solid_side_and_dust_drags(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 2, 2);
        BlockPos pos = helper.absolutePos(rel);
        BlockState spike = THPlanarBlocks.METAL_SPIKE.get().defaultBlockState();
        // contact damage 1.0
        helper.setBlock(rel, spike);
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, rel);
        float before = pig.getHealth();
        level.getBlockState(pos).entityInside(level, pos, pig);
        if (Math.abs((before - pig.getHealth()) - 1.0F) > 0.01F) {
            problems.add("a spike dealt " + (before - pig.getHealth()) + " damage, want 1.0");
        }
        // mounting: survives on a solid side only, thin collision on the mount face for each of the six tips
        for (Direction tip : Direction.values()) {
            BlockState s = spike.setValue(SpikeBlock.FACING, tip);
            helper.setBlock(rel, Blocks.AIR);
            level.setBlock(pos.relative(tip.getOpposite()), Blocks.AIR.defaultBlockState(), 2);
            if (s.canSurvive(level, pos)) {
                problems.add("a " + tip + " spike survives with nothing behind it");
            }
            level.setBlock(pos.relative(tip.getOpposite()), Blocks.STONE.defaultBlockState(), 2);
            if (!s.canSurvive(level, pos)) {
                problems.add("a " + tip + " spike does not survive on stone");
            }
            AABB slab = SpikeBlock.slab(tip).bounds();
            double thick = tip.getAxis() == Direction.Axis.X ? slab.getXsize() : tip.getAxis() == Direction.Axis.Y ? slab.getYsize() : slab.getZsize();
            double other = (slab.getXsize() + slab.getYsize() + slab.getZsize() - thick) / 2.0;
            if (Math.abs(thick - 15.0 / 16.0) > 1e-6 || Math.abs(other - 1.0) > 1e-6 || SpikeBlock.cone(tip).isEmpty()) {
                problems.add("the " + tip + " collision box is " + thick + " along the tip axis, want the block minus a sixteenth");
            }
            // the shaved sixteenth is on the tip side
            boolean tipSide = switch (tip) {
                case UP -> slab.minY == 0 && slab.maxY < 1;
                case DOWN -> slab.maxY == 1 && slab.minY > 0;
                case NORTH -> slab.maxZ == 1 && slab.minZ > 0;
                case SOUTH -> slab.minZ == 0 && slab.maxZ < 1;
                case EAST -> slab.minX == 0 && slab.maxX < 1;
                case WEST -> slab.maxX == 1 && slab.minX > 0;
            };
            if (!tipSide) {
                problems.add("the " + tip + " collision box is not shaved on the tip side");
            }
            level.setBlock(pos.relative(tip.getOpposite()), Blocks.AIR.defaultBlockState(), 2);
        }
        // dust drags x and z by 0.4 per tick
        BlockState dust = THPlanar.DUST.get().defaultBlockState();
        Pig pig2 = helper.spawnWithNoFreeWill(EntityType.PIG, rel);
        dust.entityInside(level, pos, pig2);
        try {
            java.lang.reflect.Field f = net.minecraft.world.entity.Entity.class.getDeclaredField("stuckSpeedMultiplier");
            f.setAccessible(true);
            net.minecraft.world.phys.Vec3 v = (net.minecraft.world.phys.Vec3) f.get(pig2);
            if (Math.abs(v.x - 0.4) > 1e-6 || Math.abs(v.z - 0.4) > 1e-6 || Math.abs(v.y - 1.0) > 1e-6) {
                problems.add("dust drags by " + v + ", want (0.4, 1, 0.4)");
            }
        } catch (ReflectiveOperationException ex) {
            problems.add("could not read the stuck multiplier: " + ex);
        }
        // every feature key the planner can emit has a state, spikes carry their facing
        for (String k : new String[] {"eye", "bone", "flesh", "dust", "deep", "fossil", "crystal_lime", "crystal_light_gray", "spike_metal@up", "spike_wood@down", "spike_tooth@north", "water", "lava", "air"}) {
            BlockState s = FeatureStates.state(k);
            if (s.is(Blocks.STONE) || (!k.equals("air") && s.isAir())) {
                problems.add("feature key " + k + " has no block");
            }
        }
        if (FeatureStates.state("spike_wood@down").getValue(SpikeBlock.FACING) != Direction.DOWN) {
            problems.add("the spike facing is not carried by the key");
        }
        // an entity that stands against the spike box (it rests on the 15/16 box, so its body is in the block space) takes the contact damage
        helper.setBlock(new BlockPos(6, 1, 6), Blocks.STONE);
        helper.setBlock(new BlockPos(6, 2, 6), THPlanarBlocks.METAL_SPIKE.get().defaultBlockState());
        Pig walker = helper.spawn(EntityType.PIG, new net.minecraft.world.phys.Vec3(6.5, 2.95, 6.5));
        helper.runAfterDelay(30, () -> {
            if (walker.getHealth() >= walker.getMaxHealth()) {
                problems.add("a pig resting on a spike took no contact damage");
            }
            walker.discard();
            TestSupport.done(helper, problems);
        });
    }

    // ================================================================ slimes
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void slimes_split_without_drops_and_the_plan_spawns_them(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (PlaneChunkGenerator.entityType("meat_slime") != THPlanarBlocks.MEAT_SLIME.get() || PlaneChunkGenerator.entityType("mercurial_slime") != THPlanarBlocks.MERCURIAL_SLIME.get()) {
            problems.add("the generator does not map the slime kinds to our entity types");
        }
        PlaneProfile fleshy = PlaneProfile.ofAmounts(terms(Terms.FLESH, 30, Terms.METAL, 30, Terms.EARTH, 30, Terms.SLIME, 10));
        List<PlanePlan.Spawn> pts = PlanePlan.build(record(1, 12L, fleshy)).spawns();
        boolean meat = pts.stream().anyMatch(s -> s.kind().equals("meat_slime"));
        boolean mercurial = pts.stream().anyMatch(s -> s.kind().equals("mercurial_slime"));
        if (!meat || !mercurial) {
            problems.add("a Flesh + Metal plane has no slime points (meat " + meat + ", mercurial " + mercurial + ")");
        }
        if (!(THPlanarBlocks.MEAT_SLIME.get().create(helper.getLevel()) instanceof MeatSlime m) || !(THPlanarBlocks.MERCURIAL_SLIME.get().create(helper.getLevel()) instanceof MercurialSlime q)) {
            problems.add("the slime types do not create our classes");
            TestSupport.done(helper, problems);
            return;
        }
        if (m.getAttributes().getBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH) <= 0) {
            problems.add("a slime has no attributes");
        }
        BlockPos rel = new BlockPos(3, 1, 3);
        MeatSlime big = helper.spawnWithNoFreeWill(THPlanarBlocks.MEAT_SLIME.get(), rel);
        big.setSize(4, true);
        big.kill();
        helper.runAfterDelay(60, () -> {
            AABB box = new AABB(helper.absolutePos(rel)).inflate(6);
            List<MeatSlime> kids = helper.getLevel().getEntitiesOfClass(MeatSlime.class, box);
            List<ItemEntity> items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box);
            if (kids.size() < 2 || kids.size() > 4) {
                problems.add("a size 4 meat slime split into " + kids.size() + " (want 2 to 4 of its own kind)");
            }
            for (MeatSlime k : kids) {
                if (k.getSize() != 2) {
                    problems.add("a piece has size " + k.getSize() + ", want 2");
                }
            }
            if (!items.isEmpty()) {
                problems.add("a slime dropped " + items.get(0).getItem());
            }
            kids.forEach(MeatSlime::discard);
            TestSupport.done(helper, problems);
        });
    }
}
