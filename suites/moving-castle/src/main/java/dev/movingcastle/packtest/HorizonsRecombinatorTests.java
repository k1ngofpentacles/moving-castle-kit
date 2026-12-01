package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import dev.movingcastle.thaumichorizons.planar.recombinator.RecombinatorBlock;
import dev.movingcastle.thaumichorizons.planar.recombinator.RecombinatorBlockEntity;
import dev.movingcastle.thaumichorizons.planar.recombinator.RecombinatorLogic;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H7-6: the Teleological Recombinator (candidate passes, merge arithmetic, offsets, the block entity's rules, research JSON). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsRecombinatorTests {
    private static final String BATCH = "horizons_h7_6_recombinator";

    private HorizonsRecombinatorTests() {
    }

    private static Holder<IAspect> aspect(ServerLevel level, String id) {
        return Aspects.resolve(level, ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", id)));
    }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    // ================================================================ pure rules
    private static final Map<String, String> COMBOS = Map.of("a+b", "ab", "a+y", "ay", "x+b", "xb", "x+y", "xy", "a+c", "a", "b+c", "bc");

    private static String combine(String p, String q) {
        String r = COMBOS.get(p + "+" + q);
        return r != null ? r : COMBOS.get(q + "+" + p);
    }

    private static boolean primal(String s) {
        return s.length() == 1 && "abc".contains(s);
    }

    private static List<String> cand(List<String> own, List<String> other) {
        return RecombinatorLogic.candidates(own, other, HorizonsRecombinatorTests::primal, HorizonsRecombinatorTests::combine);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void recombinator_candidate_passes_prefer_primals(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // pass 1: own primal x other primal wins even though the later passes would add products
        List<String> p1 = cand(List.of("a", "x"), List.of("b", "y"));
        if (!p1.equals(List.of("ab"))) {
            problems.add("pass 1 (primal x primal) gave " + p1);
        }
        // pass 2: no primal on the other side: own primal x any other
        List<String> p2 = cand(List.of("a", "x"), List.of("y"));
        if (!p2.equals(List.of("ay"))) {
            problems.add("pass 2 (own primal x any) gave " + p2);
        }
        // pass 3: own has no primal: any own x other primal
        List<String> p3 = cand(List.of("x"), List.of("b", "y"));
        if (!p3.equals(List.of("xb"))) {
            problems.add("pass 3 (any x other primal) gave " + p3);
        }
        // pass 4: neither side has a primal
        List<String> p4 = cand(List.of("x"), List.of("y"));
        if (!p4.equals(List.of("xy"))) {
            problems.add("pass 4 (any x any) gave " + p4);
        }
        // nothing combines
        if (!cand(List.of("q"), List.of("r")).isEmpty() || !cand(List.of(), List.of("b")).isEmpty()) {
            problems.add("candidates where nothing combines");
        }
        // a product that is primal itself is skipped (a+c gives the primal a); the other product of the pass stays
        List<String> skip = cand(List.of("a", "b"), List.of("c"));
        if (!skip.equals(List.of("bc"))) {
            problems.add("a primal product must be skipped: " + skip);
        }
        // the same product from two pairs appears once
        List<String> dup = RecombinatorLogic.candidates(List.of("a", "a2"), List.of("b"), HorizonsRecombinatorTests::primal, (p, q) -> "same");
        if (!dup.equals(List.of("same"))) {
            problems.add("duplicates were not merged: " + dup);
        }
        TestSupport.done(helper, problems);
    }

    private static Map<String, Integer> m(Object... kv) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            out.put((String) kv[i], (Integer) kv[i + 1]);
        }
        return out;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void recombinator_merge_arithmetic(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var r = RecombinatorLogic.merge(m("a", 3, "x", 2), m("a", 2, "x", 2), m("b", 4), m("b", 3), "ab", "a", "b", false);
        if (!r.ownBase().equals(m("a", 2, "x", 2, "ab", 1)) || !r.ownCurrent().equals(m("a", 1, "x", 2, "ab", 1)) || !r.otherCurrent().equals(m("b", 2))
                || !r.otherBase().equals(m("b", 4))) {
            problems.add("plain merge: " + r);
        }
        var r3 = RecombinatorLogic.merge(m("a", 3), m("a", 2), m("b", 4), m("b", 3), "ab", "a", "b", true);
        if (!r3.otherBase().equals(m("b", 3)) || !r3.otherCurrent().equals(m("b", 2))) {
            problems.add("the one-in-three branch must take 1 base of the other node: " + r3);
        }
        // the own node holds only the second component: that one is taken, the first is drained from the other
        var r2 = RecombinatorLogic.merge(m("b", 2), m("b", 2), m("a", 2), m("a", 2), "ab", "a", "b", false);
        if (!r2.ownBase().equals(m("b", 1, "ab", 1)) || !r2.otherCurrent().equals(m("a", 1))) {
            problems.add("second component: " + r2);
        }
        // the own node holds both and the other only the first: the literal pick (first component) would drain nothing, so the second is taken
        var rg = RecombinatorLogic.merge(m("a", 1, "b", 1), m("a", 1, "b", 1), m("a", 2), m("a", 2), "ab", "a", "b", false);
        if (!rg.ownBase().equals(m("a", 1, "ab", 1)) || !rg.otherCurrent().equals(m("a", 1))) {
            problems.add("guard: " + rg);
        }
        // amounts of 1 vanish, and nothing goes below zero (the other node's current already empty)
        var rz = RecombinatorLogic.merge(m("a", 1), m("a", 1), m("b", 1), m(), "ab", "a", "b", true);
        if (!rz.ownBase().equals(m("ab", 1)) || !rz.ownCurrent().equals(m("ab", 1)) || !rz.otherBase().isEmpty() || !rz.otherCurrent().isEmpty()) {
            problems.add("zero entries: " + rz);
        }
        // the base branch frequency with a seeded random is one in three
        RandomSource rnd = RandomSource.create(42L);
        int hits = 0;
        for (int i = 0; i < 6000; i++) {
            if (RecombinatorLogic.drainsOtherBase(rnd)) {
                hits++;
            }
        }
        if (hits < 1800 || hits > 2200) {
            problems.add("base branch fired " + hits + " of 6000 (want about 2000)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void recombinator_offsets_stay_in_range(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        RandomSource rnd = RandomSource.create(7L);
        int selfs = 0;
        long sumX = 0;
        long sumY = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) {
            int[] o = RecombinatorLogic.offset(rnd);
            if (Math.abs(o[0]) > 4 || Math.abs(o[2]) > 4 || o[1] < -5 || o[1] > 3) {
                problems.add("offset out of range: " + o[0] + "," + o[1] + "," + o[2]);
                break;
            }
            if (RecombinatorLogic.isSelf(o)) {
                selfs++;
            }
            sumX += o[0];
            sumY += o[1];
        }
        if (Math.abs(sumX / (double) n) > 0.1 || Math.abs(sumY / (double) n + 1.0) > 0.1) {
            problems.add("offset means " + sumX / (double) n + ", " + sumY / (double) n + " (want 0, -1)");
        }
        // P(self) = 0.2 * 0.2 * 0.2 = 0.008 (each triangular term is zero one time in five)
        if (selfs < 80 || selfs > 260) {
            problems.add("the own node came up " + selfs + " of " + n + " times (want about 160)");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ the block entity
    private static BlockEntityNode node(ServerLevel level, BlockPos pos, AspectList base) {
        level.setBlock(pos, TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode node = (BlockEntityNode) level.getBlockEntity(pos);
        node.setAspects(base);
        return node;
    }

    private static void tick(ServerLevel level, BlockPos pos, int times) {
        RecombinatorBlockEntity be = (RecombinatorBlockEntity) level.getBlockEntity(pos);
        for (int i = 0; i < times; i++) {
            RecombinatorBlockEntity.tick(level, pos, level.getBlockState(pos), be);
        }
    }

    private static RecombinatorBlockEntity place(ServerLevel level, BlockPos pos, boolean powered) {
        level.setBlock(pos, THPlanar.RECOMBINATOR.get().defaultBlockState(), 3);
        if (powered) {
            level.setBlock(pos.west(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        }
        return (RecombinatorBlockEntity) level.getBlockEntity(pos);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void recombinator_warms_up_then_attempts_at_the_interval(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 7, 5, 7);
        node(level, pos.below(), AspectList.of(new AspectInstance(aspect(level, "ordo"), 4)));
        RecombinatorBlockEntity be = place(level, pos, true);
        if (!level.getBlockState(pos).getValue(RecombinatorBlock.POWERED)) {
            problems.add("a redstone block beside it did not power it");
        }
        tick(level, pos, 50);
        if (be.attempts() != 0 || be.count() != 50) {
            problems.add("after 50 ticks: attempts " + be.attempts() + ", count " + be.count() + " (want 0, 50)");
        }
        tick(level, pos, 101);   // tick 51 is the first with count > 50; the 20th eligible tick is the first attempt
        if (be.attempts() != 5) {
            problems.add("151 ticks gave " + be.attempts() + " attempts (want 5 at the default interval of 20)");
        }
        // the signal goes: the count falls from 50 and nothing more is attempted
        level.removeBlock(pos.west(), false);
        int before = be.attempts();
        tick(level, pos, 60);
        if (level.getBlockState(pos).getValue(RecombinatorBlock.POWERED) || be.count() != 0 || be.attempts() != before) {
            problems.add("unpowered: powered " + level.getBlockState(pos).getValue(RecombinatorBlock.POWERED) + ", count " + be.count() + ", attempts "
                    + (be.attempts() - before) + " more");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void recombinator_idle_cases_do_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Holder<IAspect> ordo = aspect(level, "ordo");
        // unpowered over a node: nothing, count stays 0
        BlockPos a = at(helper, 3, 5, 3);
        node(level, a.below(), AspectList.of(new AspectInstance(ordo, 4)));
        RecombinatorBlockEntity unpowered = place(level, a, false);
        tick(level, a, 100);
        if (unpowered.attempts() != 0 || unpowered.count() != 0) {
            problems.add("unpowered: attempts " + unpowered.attempts() + ", count " + unpowered.count());
        }
        // powered over an energized node: warms up, never attempts
        BlockPos b = at(helper, 10, 5, 3);
        BlockEntityNode energized = node(level, b.below(), AspectList.of(new AspectInstance(ordo, 4)));
        energized.setEnergized(true);
        RecombinatorBlockEntity onEnergized = place(level, b, true);
        tick(level, b, 120);
        if (onEnergized.attempts() != 0) {
            problems.add("an energized node below was worked on: " + onEnergized.attempts() + " attempts");
        }
        // powered with no node below: nothing
        BlockPos c = at(helper, 3, 5, 10);
        RecombinatorBlockEntity noNode = place(level, c, true);
        tick(level, c, 120);
        if (noNode.attempts() != 0) {
            problems.add("no node below: " + noNode.attempts() + " attempts");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void recombinator_merges_and_respects_the_lock(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Holder<IAspect> ordo = aspect(level, "ordo");
        Holder<IAspect> ignis = aspect(level, "ignis");
        Holder<IAspect> potentia = aspect(level, "potentia");
        BlockPos pos = at(helper, 7, 5, 7);
        BlockEntityNode own = node(level, pos.below(), AspectList.of(new AspectInstance(ordo, 4)));
        BlockPos otherPos = at(helper, 9, 4, 7);
        BlockEntityNode other = node(level, otherPos, AspectList.of(new AspectInstance(ignis, 4)));
        RecombinatorBlockEntity be = place(level, pos, false);
        // a locked neighbour (stabilizer below, no signal) is never drained
        level.setBlock(otherPos.below(), TTBlocks.NODE_STABILIZER.get().defaultBlockState(), 3);
        if (!RecombinatorBlockEntity.isLocked(level, otherPos) || be.attemptAt(level, pos, otherPos, own)) {
            problems.add("a locked neighbour was drained");
        }
        if (other.getAspects().amountOf(ignis) != 4 || own.getAspects().amountOf(potentia) != 0) {
            problems.add("the locked attempt changed the nodes: ignis " + other.getAspects().amountOf(ignis) + ", potentia " + own.getAspects().amountOf(potentia));
        }
        // a redstone signal on the stabilizer unlocks it
        level.setBlock(otherPos.below().east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        if (RecombinatorBlockEntity.isLocked(level, otherPos)) {
            problems.add("a powered stabilizer must not lock");
        }
        if (!be.attemptAt(level, pos, otherPos, own)) {
            problems.add("an unlocked neighbour with ordo x ignis did not merge");
        }
        if (own.getAspectsBase().amountOf(potentia) != 1 || own.getAspects().amountOf(potentia) != 1 || own.getAspectsBase().amountOf(ordo) != 3
                || own.getAspects().amountOf(ordo) != 3) {
            problems.add("own node: potentia " + own.getAspectsBase().amountOf(potentia) + "/" + own.getAspects().amountOf(potentia) + ", ordo "
                    + own.getAspectsBase().amountOf(ordo) + "/" + own.getAspects().amountOf(ordo) + " (want 1/1 and 3/3)");
        }
        int baseIgnis = other.getAspectsBase().amountOf(ignis);
        if (other.getAspects().amountOf(ignis) != 3 || (baseIgnis != 4 && baseIgnis != 3)) {
            problems.add("other node: ignis current " + other.getAspects().amountOf(ignis) + ", base " + baseIgnis + " (want 3 and 4 or 3)");
        }
        // a node with nothing in it is never drawn on, and a non-node block is ignored
        if (be.attemptAt(level, pos, otherPos.above(), own) || be.attemptAt(level, pos, pos.north(), own)) {
            problems.add("attempted on something that is not a node");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ data
    @GameTest(template = "empty", batch = BATCH)
    public static void recombinator_research_and_recipe_parse(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var resources = helper.getLevel().getServer().getResourceManager();
        var research = resources.getResource(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "thaumaturge/research_entry/recombinator.json"));
        if (research.isEmpty()) {
            problems.add("research entry recombinator is not loaded");
        } else {
            try (var in = new InputStreamReader(research.get().open())) {
                JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
                if (o.getAsJsonArray("stages").size() != 3 || o.get("column").getAsInt() != 12 || o.get("row").getAsInt() != 8) {
                    problems.add("research entry: stages, column or row wrong");
                }
                String parents = o.getAsJsonArray("parents").toString();
                if (!parents.contains("thaumichorizons:planar_theory") || !parents.contains("thaumaturge:primordial_pearl")) {
                    problems.add("research parents: " + parents);
                }
            } catch (java.io.IOException | RuntimeException e) {
                problems.add("research entry unreadable: " + e);
            }
        }
        var recipe = resources.getResource(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "recipe/infusion/recombinator.json"));
        if (recipe.isEmpty()) {
            problems.add("infusion recipe recombinator is not loaded");
        } else {
            try (var in = new InputStreamReader(recipe.get().open())) {
                JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
                if (o.getAsJsonArray("components").size() != 8 || !o.getAsJsonObject("catalyst").get("item").getAsString().equals("thaumaturge:primordial_pearl")) {
                    problems.add("infusion: eight ring items around a primordial pearl");
                }
            } catch (java.io.IOException | RuntimeException e) {
                problems.add("infusion recipe unreadable: " + e);
            }
        }
        if (helper.getLevel().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "infusion/recombinator")).isEmpty()) {
            problems.add("the infusion recipe did not load as a recipe");
        }
        TestSupport.done(helper, problems);
    }
}
