package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityJarNode;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.aura.node.NodeData;
import com.leclowndu93150.thaumaturge.content.aura.node.NodeJarRitual;
import com.leclowndu93150.thaumaturge.content.entity.WispEntity;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.gadomancy.growing.GrowingBehavior;
import dev.movingcastle.gadomancy.growing.GrowingNodes;
import dev.movingcastle.gadomancy.growing.GrowingResearch;
import dev.movingcastle.gadomancy.growing.GrowingState;
import dev.movingcastle.gadomancy.manipulator.ManipulationResults;
import dev.movingcastle.gadomancy.registry.GAttachments;
import dev.movingcastle.gadomancy.registry.GDataComponents;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G4-3: growing nodes. The state (save and reload, the last-fed fix), the idle ticker, the vortex (food of any aspect pulled and eaten, refill before
 * growth, the original gains, saturation for good, the happiness cap), predation (what it locks on, the drain, the removal), the zaps, the witnessed research, the
 * manipulator's result and the jar. The vortex explosion is in {@link GadomancyGrowingExplosionTests}. Behaviour is driven by hand through
 * {@link GrowingNodes#tickNode}; nodes made by hand are not in the level's list (the real ticker would act on them too), and the few that are say so.
 * Batch {@code gadomancy_grow}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyGrowingTests {
    private static final String BATCH = "gadomancy_grow";
    private static final double EPS = 1.0E-9;

    private GadomancyGrowingTests() {
    }

    // ------------------------------------------------------------------ helpers

    static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    @SuppressWarnings("unchecked")
    static AspectList list(ServerLevel level, Object... pairs) {
        AspectList list = AspectList.EMPTY;
        for (int i = 0; i < pairs.length; i += 2) {
            list = list.add(new AspectInstance(aspect(level, (ResourceKey<IAspect>) pairs[i]), (Integer) pairs[i + 1]));
        }
        return list;
    }

    /** A fresh node block (the old block entity and its attachment are gone first). */
    static BlockEntityNode putNode(ServerLevel level, BlockPos pos, NodeType type, AspectList stock, AspectList base) {
        level.removeBlock(pos, false);
        level.setBlock(pos, TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode node = (BlockEntityNode) level.getBlockEntity(pos);
        node.applyNodeData(new NodeData(type, Optional.empty(), stock, base));
        return node;
    }

    /** A growing node that is not in the level's list. */
    static BlockEntityNode growing(ServerLevel level, BlockPos pos, GrowingState state, AspectList stock, AspectList base) {
        BlockEntityNode node = putNode(level, pos, NodeType.NORMAL, stock, base);
        node.setData(GAttachments.GROWING.get(), state);
        return node;
    }

    static BlockEntityNode growingAer(ServerLevel level, BlockPos pos, GrowingState state) {
        AspectList aer = list(level, TTAspects.AER, 4);
        return growing(level, pos, state, aer, aer);
    }

    static Vec3 centre(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    static EntityAspectOrb orb(ServerLevel level, Vec3 at, ResourceKey<IAspect> key) {
        EntityAspectOrb orb = new EntityAspectOrb(level, at.x, at.y, at.z, key, 1);
        orb.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(orb);
        return orb;
    }

    static WispEntity wisp(ServerLevel level, Vec3 at, ResourceKey<IAspect> key) {
        WispEntity wisp = TTEntities.WISP.get().create(level);
        wisp.setPos(at);
        wisp.setNoAi(true);
        wisp.setAspect(key.location());
        level.addFreshEntity(wisp);
        return wisp;
    }

    static ItemEntity item(ServerLevel level, Vec3 at, ItemStack stack) {
        ItemEntity entity = new ItemEntity(level, at.x, at.y, at.z, stack);
        entity.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(entity);
        return entity;
    }

    static ItemStack crystalItem(ServerLevel level, Item item, ResourceKey<IAspect> key) {
        ItemStack stack = new ItemStack(item);
        stack.set(TTDataComponents.CRYSTAL_ASPECT.get(), new AspectInstance(aspect(level, key), 1));
        return stack;
    }

    static int baseOf(BlockEntityNode node, ServerLevel level, ResourceKey<IAspect> key) {
        return node.getAspectsBase().amountOf(aspect(level, key));
    }

    static int stockOf(BlockEntityNode node, ServerLevel level, ResourceKey<IAspect> key) {
        return node.getAspects().amountOf(aspect(level, key));
    }

    static void tick(ServerLevel level, BlockPos pos, BlockEntityNode node) {
        GrowingNodes.tickNode(level, pos, node, GrowingNodes.state(node));
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1.0E-6;
    }

    // ------------------------------------------------------------------ state

    /** Everything saved comes back from the block entity's save, the last-fed aspect and the streak included (the original lost them: the save-bug fix). */
    @GameTest(batch = BATCH, template = "empty")
    public static void state_survives_save_and_reload(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        GrowingState s = new GrowingState();
        s.saturated = true;
        s.happiness = 123.5;
        s.lastFed = TTAspects.IGNIS.location();
        s.lastFedRow = 3;
        s.saturation.put(TTAspects.AER.location(), 12.25);
        s.saturation.put(TTAspects.IGNIS.location(), 40.5);
        BlockEntityNode node = growingAer(level, pos, s);
        CompoundTag tag = node.saveWithFullMetadata(level.registryAccess());
        level.removeBlock(pos, false);
        level.setBlock(pos, TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode fresh = (BlockEntityNode) level.getBlockEntity(pos);
        if (GrowingNodes.isGrowing(fresh)) {
            problems.add("a new node block is growing");
        }
        fresh.loadWithComponents(tag, level.registryAccess());
        GrowingState back = GrowingNodes.state(fresh);
        if (back == null) {
            problems.add("the growing state did not come back from the save");
        } else {
            if (!back.saturated || !near(back.happiness, 123.5) || back.lastFedRow != 3) {
                problems.add("saturated " + back.saturated + ", happiness " + back.happiness + ", streak " + back.lastFedRow);
            }
            if (!TTAspects.IGNIS.location().equals(back.lastFed)) {
                problems.add("the last fed aspect came back as " + back.lastFed + " (the original's save bug: it must be ignis)");
            }
            if (back.saturation.size() != 2 || !near(back.saturation.get(TTAspects.AER.location()), 12.25) || !near(back.saturation.get(TTAspects.IGNIS.location()), 40.5)) {
                problems.add("saturation came back as " + back.saturation);
            }
            if (back.explosion != null || back.prey != null) {
                problems.add("transient state came back");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** A level with no growing node lists nothing (a plain node is never listed); a listed node whose block is gone drops off the list at the next tick. */
    @GameTest(batch = BATCH, template = "empty")
    public static void idle_ticker_and_stale_entries(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos plain = at(helper, 3, 2, 3);
        BlockPos pos = at(helper, 7, 2, 7);
        putNode(level, plain, NodeType.NORMAL, list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        if (GrowingNodes.isListed(level, plain) || GrowingNodes.isGrowing((BlockEntityNode) level.getBlockEntity(plain))) {
            problems.add("a plain node is growing or listed");
        }
        BlockEntityNode node = putNode(level, pos, NodeType.NORMAL, list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        GrowingNodes.makeGrowing(level, node);
        if (!GrowingNodes.isListed(level, pos)) {
            problems.add("makeGrowing did not list the node");
        }
        helper.runAfterDelay(2, () -> {
            if (!GrowingNodes.isListed(level, pos)) {
                problems.add("a growing node fell off the list while it stands");
            }
            level.removeBlock(pos, false);
            helper.runAfterDelay(2, () -> {
                if (GrowingNodes.isListed(level, pos)) {
                    problems.add("a stale entry stayed on the list");
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    /** The real ticker (the level's tick event) runs a listed growing node: an orb beside it is eaten without the test calling the tick. */
    @GameTest(batch = BATCH, template = "empty")
    public static void level_ticker_runs_listed_nodes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        BlockEntityNode node = putNode(level, pos, NodeType.NORMAL, list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        GrowingNodes.makeGrowing(level, node);
        EntityAspectOrb orb = orb(level, centre(pos).add(0.1, 0, 0), TTAspects.AER);
        helper.runAfterDelay(3, () -> {
            if (!orb.isRemoved()) {
                problems.add("the level ticker did not eat the orb");
            }
            if (baseOf(node, level, TTAspects.AER) != 5) {
                problems.add("the base is " + baseOf(node, level, TTAspects.AER) + ", expected 5");
            }
            GrowingNodes.clearGrowing(level, node);
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ the vortex

    /** An orb, a wisp, a mana bean, a vis crystal and an essentia crystal of a primal are each eaten and each grows the base of that aspect by 1. */
    @GameTest(batch = BATCH, template = "empty")
    public static void primal_foods_are_eaten_and_grow_the_base(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        Vec3 c = centre(pos).add(0.1, 0, 0);
        String[] names = {"orb", "wisp", "mana bean", "vis crystal", "essentia crystal"};
        for (int i = 0; i < names.length; i++) {
            GrowingState s = new GrowingState();
            BlockEntityNode node = growingAer(level, pos, s);
            net.minecraft.world.entity.Entity food = switch (i) {
                case 0 -> orb(level, c, TTAspects.AER);
                case 1 -> wisp(level, c, TTAspects.AER);
                case 2 -> item(level, c, crystalItem(level, TTItems.MANA_BEAN.get(), TTAspects.AER));
                case 3 -> item(level, c, new ItemStack(TTItems.CRYSTAL_AER.get(), 5));
                default -> item(level, c, crystalItem(level, TTItems.ESSENTIA_CRYSTAL.get(), TTAspects.AER));
            };
            tick(level, pos, node);
            if (!food.isRemoved()) {
                problems.add(names[i] + " was not eaten");
            }
            if (baseOf(node, level, TTAspects.AER) != 5) {
                problems.add(names[i] + ": the base is " + baseOf(node, level, TTAspects.AER) + ", expected 5");
            }
            if (baseOf(node, level, TTAspects.AER) < stockOf(node, level, TTAspects.AER)) {
                problems.add(names[i] + ": the stock is above the base");
            }
            if (!s.saturation.containsKey(TTAspects.AER.location()) || !TTAspects.AER.location().equals(s.lastFed)) {
                problems.add(names[i] + ": no saturation or last fed recorded");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** An aspect the base does not hold yet is added with base 1 (growth into a new aspect); a primal food is pulled when it is beyond the eating distance. */
    @GameTest(batch = BATCH, template = "empty")
    public static void a_new_aspect_enters_the_base_and_far_food_is_pulled(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        BlockEntityNode node = growingAer(level, pos, new GrowingState());
        orb(level, centre(pos).add(0.2, 0, 0), TTAspects.IGNIS);
        tick(level, pos, node);
        if (baseOf(node, level, TTAspects.IGNIS) != 1 || stockOf(node, level, TTAspects.IGNIS) != 0) {
            problems.add("ignis base " + baseOf(node, level, TTAspects.IGNIS) + " stock " + stockOf(node, level, TTAspects.IGNIS) + ", expected 1 and 0");
        }
        EntityAspectOrb far = orb(level, centre(pos).add(6, 2, 0), TTAspects.AER);
        Vec3 before = far.getDeltaMovement();
        tick(level, pos, node);
        Vec3 after = far.getDeltaMovement();
        if (far.isRemoved() || after.x >= before.x - 1.0E-6 || after.y >= before.y - 1.0E-6) {
            problems.add("a primal orb 6 blocks away was not pulled toward the node: " + before + " -> " + after);
        }
        double expectedX = -6.0 / 15.0;
        double d = Math.sqrt(36 + 4) / 15.0;
        double force = (1 - d) * (1 - d);
        if (Math.abs(after.x - (expectedX / d) * force * 0.15) > 1.0E-6 || Math.abs(after.y - (-2.0 / 15.0 / d) * force * 0.25) > 1.0E-6) {
            problems.add("the pull is not the original's: " + after);
        }
        far.discard();
        TestSupport.done(helper, problems);
    }

    /** A depleted entry is refilled first: the stock goes up by 1 and the base does not grow. */
    @GameTest(batch = BATCH, template = "empty")
    public static void depleted_entries_refill_before_growth(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        GrowingState s = new GrowingState();
        BlockEntityNode node = growing(level, pos, s, list(level, TTAspects.AER, 2), list(level, TTAspects.AER, 4));
        orb(level, centre(pos).add(0.1, 0, 0), TTAspects.AER);
        tick(level, pos, node);
        if (stockOf(node, level, TTAspects.AER) != 3 || baseOf(node, level, TTAspects.AER) != 4) {
            problems.add("stock " + stockOf(node, level, TTAspects.AER) + " base " + baseOf(node, level, TTAspects.AER) + ", expected 3 and 4");
        }
        if (!s.saturation.isEmpty()) {
            problems.add("a refill counted as a feed");
        }
        TestSupport.done(helper, problems);
    }

    /** Food carrying a compound aspect (victus) is pulled and eaten like any other, and grows the base of victus where the node accepts it (g4 Q2 c, the original). */
    @GameTest(batch = BATCH, template = "empty")
    public static void compound_food_is_eaten_and_grows_the_base(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        String[] names = {"orb", "wisp", "mana bean", "essentia crystal"};
        for (int i = 0; i < names.length; i++) {
            GrowingState s = new GrowingState();
            BlockEntityNode node = growingAer(level, pos, s);
            Vec3 near = centre(pos).add(0.1, 0, 0);
            net.minecraft.world.entity.Entity food = switch (i) {
                case 0 -> orb(level, near, TTAspects.VICTUS);
                case 1 -> wisp(level, near, TTAspects.VICTUS);
                case 2 -> item(level, near, crystalItem(level, TTItems.MANA_BEAN.get(), TTAspects.VICTUS));
                default -> item(level, near, crystalItem(level, TTItems.ESSENTIA_CRYSTAL.get(), TTAspects.VICTUS));
            };
            tick(level, pos, node);
            if (!food.isRemoved()) {
                problems.add("a compound " + names[i] + " was not eaten");
                food.discard();
            }
            if (baseOf(node, level, TTAspects.VICTUS) != 1) {
                problems.add("a compound " + names[i] + ": victus base " + baseOf(node, level, TTAspects.VICTUS) + ", expected 1");
            }
        }
        GrowingState s = new GrowingState();
        BlockEntityNode node = growingAer(level, pos, s);
        EntityAspectOrb far = orb(level, centre(pos).add(5, 0, 0), TTAspects.VICTUS);
        tick(level, pos, node);
        if (far.getDeltaMovement().lengthSqr() < 1.0E-12) {
            problems.add("a compound orb 5 blocks away was not pulled");
        }
        far.discard();
        TestSupport.done(helper, problems);
    }

    /** Food with no aspect yet (a mana bean that carries none) is neither pulled nor eaten (a host gap). */
    @GameTest(batch = BATCH, template = "empty")
    public static void aspectless_food_is_left_alone(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        GrowingState s = new GrowingState();
        BlockEntityNode node = growingAer(level, pos, s);
        net.minecraft.world.entity.Entity near = item(level, centre(pos).add(0.1, 0, 0), new ItemStack(TTItems.MANA_BEAN.get()));
        net.minecraft.world.entity.Entity far = item(level, centre(pos).add(5, 0, 0), new ItemStack(TTItems.MANA_BEAN.get()));
        net.minecraft.world.entity.Entity stone = item(level, centre(pos).add(5, 0, 1), new ItemStack(net.minecraft.world.item.Items.STONE));
        tick(level, pos, node);
        if (near.isRemoved()) {
            problems.add("an aspectless mana bean was eaten");
        }
        if (far.getDeltaMovement().lengthSqr() > 1.0E-12 || stone.getDeltaMovement().lengthSqr() > 1.0E-12) {
            problems.add("an aspectless bean or a stone was pulled");
        }
        near.discard();
        far.discard();
        stone.discard();
        if (baseOf(node, level, TTAspects.AER) != 4 || node.getAspectsBase().size() != 1 || !s.saturation.isEmpty()) {
            problems.add("the node changed: base " + node.getAspectsBase());
        }
        TestSupport.done(helper, problems);
    }

    /** The original gains: orb 0.7, wisp 0.8, mana bean, vis crystal and essentia crystal 1.4; x1.4 for a primal, x1.0 for a compound; +0.4 before the factor for the same aspect again. */
    @GameTest(batch = BATCH, template = "empty")
    public static void gains_match_the_original(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Holder<IAspect> aer = aspect(level, TTAspects.AER);
        Holder<IAspect> ignis = aspect(level, TTAspects.IGNIS);
        double[] gains = {0.7, 0.8, 1.4, 1.4, 1.4};
        GrowingBehavior.Food[] foods = GrowingBehavior.Food.values();
        if (foods.length != 5) {
            problems.add("expected five foods, found " + foods.length);
        }
        for (int i = 0; i < foods.length; i++) {
            if (!near(foods[i].gain, gains[i])) {
                problems.add(foods[i] + " gain is " + foods[i].gain + ", expected " + gains[i]);
            }
            GrowingState s = new GrowingState();
            double first = GrowingBehavior.saturationOf(s, foods[i], aer);
            if (!near(first, gains[i] * 1.4)) {
                problems.add(foods[i] + " first feed " + first + ", expected " + gains[i] * 1.4);
            }
            double again = GrowingBehavior.saturationOf(s, foods[i], aer);
            if (!near(again, (gains[i] + 0.4) * 1.4) || s.lastFedRow != 1) {
                problems.add(foods[i] + " second feed of the same " + again + " row " + s.lastFedRow + ", expected " + (gains[i] + 0.4) * 1.4 + " and 1");
            }
            double other = GrowingBehavior.saturationOf(s, foods[i], ignis);
            if (!near(other, gains[i] * 1.4) || !TTAspects.IGNIS.location().equals(s.lastFed)) {
                problems.add(foods[i] + " a different aspect gave " + other);
            }
        }
        // a compound (victus): x1.0, a second feed of it adds the streak bonus
        Holder<IAspect> victus = aspect(level, TTAspects.VICTUS);
        GrowingState cs = new GrowingState();
        double c1 = GrowingBehavior.saturationOf(cs, GrowingBehavior.Food.ESSENTIA_CRYSTAL, victus);
        double c2 = GrowingBehavior.saturationOf(cs, GrowingBehavior.Food.ESSENTIA_CRYSTAL, victus);
        if (!near(c1, 1.4) || !near(c2, 1.8)) {
            problems.add("victus essentia crystal feeds gave " + c1 + " and " + c2 + ", expected 1.4 and 1.8");
        }
        // every other aspect loses a fifteenth of a point per feed, not below 0, and the fed aspect gains
        GrowingState s = new GrowingState();
        BlockPos pos = at(helper, 5, 2, 5);
        BlockEntityNode node = growingAer(level, pos, s);
        s.saturation.put(TTAspects.IGNIS.location(), 1.0);
        s.saturation.put(TTAspects.AQUA.location(), 0.01);
        GrowingBehavior.addAspect(s, node, GrowingBehavior.Food.ORB, aer);
        if (!near(s.saturation.get(TTAspects.IGNIS.location()), 1.0 - 0.06666666666666667) || s.saturation.get(TTAspects.AQUA.location()) != 0.0
                || !near(s.saturation.get(TTAspects.AER.location()), 0.98)) {
            problems.add("saturation after a feed: " + s.saturation);
        }
        TestSupport.done(helper, problems);
    }

    /** The acceptance chance is 1 - saturation / 110, and a node saturated for good accepts nothing but still eats (and still refills). */
    @GameTest(batch = BATCH, template = "empty")
    public static void saturation_decides_acceptance(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        Holder<IAspect> aer = aspect(level, TTAspects.AER);
        RandomSource random = RandomSource.create(11L);
        GrowingState half = new GrowingState();
        half.saturation.put(TTAspects.AER.location(), 55.0);
        int taken = 0;
        for (int i = 0; i < 4000; i++) {
            if (GrowingBehavior.accepts(half, random, aer)) {
                taken++;
            }
        }
        if (Math.abs(taken / 4000.0 - 0.5) > 0.04) {
            problems.add("at saturation 55 the node took " + taken / 40.0 + " % of the feeds, expected about 50");
        }
        GrowingState full = new GrowingState();
        full.saturation.put(TTAspects.AER.location(), 109.9999);
        int fullTaken = 0;
        for (int i = 0; i < 2000; i++) {
            if (GrowingBehavior.accepts(full, random, aer)) {
                fullTaken++;
            }
        }
        if (fullTaken > 4) {
            problems.add("a node at saturation 109.9999 took " + fullTaken + " of 2000 feeds");
        }
        // saturated for good: the mean over the aspects passes 93.5 after a feed
        GrowingState near = new GrowingState();
        near.saturation.put(TTAspects.AER.location(), 93.0);
        BlockEntityNode node = growingAer(level, pos, near);
        GrowingBehavior.addAspect(near, node, GrowingBehavior.Food.ORB, aer);
        if (!near.saturated) {
            problems.add("a mean saturation of " + near.saturation + " did not saturate the node for good");
        }
        // saturated: eats but does not grow, refills a depleted entry
        GrowingState sat = new GrowingState();
        sat.saturated = true;
        BlockEntityNode grown = growing(level, pos.east(), sat, list(level, TTAspects.AER, 2), list(level, TTAspects.AER, 4));
        EntityAspectOrb refillOrb = orb(level, centre(pos.east()).add(0.1, 0, 0), TTAspects.AER);
        tick(level, pos.east(), grown);
        if (!refillOrb.isRemoved() || stockOf(grown, level, TTAspects.AER) != 3) {
            problems.add("a saturated node did not eat and refill: stock " + stockOf(grown, level, TTAspects.AER));
        }
        EntityAspectOrb extra = orb(level, centre(pos.east()).add(0.1, 0, 0), TTAspects.AER);
        grown.applyNodeData(new NodeData(NodeType.NORMAL, Optional.empty(), list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4)));
        tick(level, pos.east(), grown);
        if (!extra.isRemoved() || baseOf(grown, level, TTAspects.AER) != 4) {
            problems.add("a saturated node ate " + (extra.isRemoved() ? "" : "nothing and ") + "grew to " + baseOf(grown, level, TTAspects.AER));
        }
        TestSupport.done(helper, problems);
    }

    /** Happiness above 400 starts the vortex explosion and drops to a tenth; an unknown aspect divides it by 15; a switch of aspect takes it down ten times over. */
    @GameTest(batch = BATCH, template = "empty")
    public static void happiness_rules(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        Holder<IAspect> aer = aspect(level, TTAspects.AER);
        RandomSource random = RandomSource.create(3L);
        GrowingState s = new GrowingState();
        s.happiness = 150.0;
        GrowingBehavior.accepts(s, random, aer); // aer unknown: /15
        if (!near(s.happiness, 10.0)) {
            problems.add("an unknown aspect left happiness " + s.happiness + ", expected 10");
        }
        s.saturation.put(TTAspects.AER.location(), 0.0);
        s.lastFed = TTAspects.IGNIS.location();
        s.happiness = 50.0;
        GrowingBehavior.accepts(s, random, aer); // a switch: += 1 * -10
        if (!near(s.happiness, 40.0) || s.lastFedRow != 0) {
            problems.add("a switch left happiness " + s.happiness + " row " + s.lastFedRow + ", expected 40 and 0");
        }
        s.happiness = 3.0;
        GrowingBehavior.accepts(s, random, aer);
        if (s.happiness != 0.0) {
            problems.add("happiness went below 0: " + s.happiness);
        }
        // a streak: the increment is multiplied by log(row) / 6 + 1
        s.lastFed = TTAspects.AER.location();
        s.lastFedRow = 3;
        s.happiness = 10.0;
        GrowingBehavior.accepts(s, random, aer);
        if (!near(s.happiness, 10.0 + (Math.log(3) / 6.0 + 1.0))) {
            problems.add("a streak of 3 added " + (s.happiness - 10.0));
        }
        // over the cap through a real feed
        GrowingState hot = new GrowingState();
        hot.saturation.put(TTAspects.AER.location(), 0.0);
        hot.lastFed = TTAspects.AER.location();
        hot.lastFedRow = 1;
        hot.happiness = 401.0;
        BlockEntityNode node = growingAer(level, pos, hot);
        orb(level, centre(pos).add(0.1, 0, 0), TTAspects.AER);
        tick(level, pos, node);
        if (hot.explosion == null) {
            problems.add("happiness 401 did not start the vortex explosion");
        }
        if (hot.happiness > 41.0 || hot.happiness < 39.0) {
            problems.add("happiness after the explosion started: " + hot.happiness + ", expected about 40");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ predation

    /** A probe locks on to a free node no larger than the growing one and ignores a larger one, an energized one, one being jarred and a jar node. */
    @GameTest(batch = BATCH, template = "empty")
    public static void predation_chooses_free_smaller_nodes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        GrowingState s = new GrowingState();
        AspectList ten = list(level, TTAspects.AER, 10);
        BlockEntityNode node = growing(level, pos, s, ten, ten);
        BlockPos prey = pos.east(3);
        putNode(level, prey, NodeType.NORMAL, list(level, TTAspects.AER, 3), list(level, TTAspects.AER, 3));
        if (!GrowingNodes.tryLock(level, pos, node, s, prey) || !prey.equals(s.prey)) {
            problems.add("did not lock on to a smaller free node");
        }
        s.prey = null;
        putNode(level, prey, NodeType.NORMAL, list(level, TTAspects.AER, 10), list(level, TTAspects.AER, 10));
        if (!GrowingNodes.tryLock(level, pos, node, s, prey)) {
            problems.add("did not lock on to a node of the same size");
        }
        s.prey = null;
        putNode(level, prey, NodeType.NORMAL, list(level, TTAspects.AER, 11), list(level, TTAspects.AER, 11));
        if (GrowingNodes.tryLock(level, pos, node, s, prey) || s.prey != null) {
            problems.add("locked on to a larger node");
        }
        BlockEntityNode energized = putNode(level, prey, NodeType.NORMAL, list(level, TTAspects.AER, 3), list(level, TTAspects.AER, 3));
        energized.setEnergized(true);
        if (GrowingNodes.tryLock(level, pos, node, s, prey)) {
            problems.add("locked on to an energized node");
        }
        BlockEntityNode jarring = putNode(level, prey, NodeType.NORMAL, list(level, TTAspects.AER, 3), list(level, TTAspects.AER, 3));
        jarring.beginJarring(500);
        if (GrowingNodes.tryLock(level, pos, node, s, prey)) {
            problems.add("locked on to a node being jarred");
        }
        level.removeBlock(prey, false);
        level.setBlock(prey, TTBlocks.JAR_NODE.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(prey) instanceof BlockEntityJarNode jar)) {
            problems.add("no jar node entity");
        } else {
            jar.applyNodeData(new NodeData(NodeType.NORMAL, Optional.empty(), list(level, TTAspects.AER, 3), list(level, TTAspects.AER, 3)));
            if (GrowingNodes.tryLock(level, pos, node, s, prey)) {
                problems.add("locked on to a jar node");
            }
        }
        if (GrowingNodes.tryLock(level, pos, node, s, pos)) {
            problems.add("locked on to itself");
        }
        level.removeBlock(prey, false);
        TestSupport.done(helper, problems);
    }

    /** Every third tick the prey loses 1 of a random aspect (base and stock) as an orb that flies to the growing node; an emptied node is removed. */
    @GameTest(batch = BATCH, template = "empty")
    public static void predation_drains_and_removes_the_prey(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 3, 2, 5);
        BlockPos preyPos = at(helper, 8, 2, 5);
        GrowingState s = new GrowingState();
        AspectList ten = list(level, TTAspects.AER, 10);
        BlockEntityNode node = growing(level, pos, s, ten, ten);
        BlockEntityNode prey = putNode(level, preyPos, NodeType.NORMAL, list(level, TTAspects.IGNIS, 2), list(level, TTAspects.IGNIS, 2));
        s.prey = preyPos;
        s.ticks = 1;
        tick(level, pos, node); // tick 2: no drain
        if (baseOf(prey, level, TTAspects.IGNIS) != 2) {
            problems.add("drained on tick 2");
        }
        tick(level, pos, node); // tick 3
        if (baseOf(prey, level, TTAspects.IGNIS) != 1 || stockOf(prey, level, TTAspects.IGNIS) != 1) {
            problems.add("after the first drain base " + baseOf(prey, level, TTAspects.IGNIS) + " stock " + stockOf(prey, level, TTAspects.IGNIS) + ", expected 1 and 1");
        }
        List<EntityAspectOrb> orbs = level.getEntitiesOfClass(EntityAspectOrb.class, new AABB(preyPos).inflate(1.5));
        if (orbs.size() != 1) {
            problems.add(orbs.size() + " orbs at the prey, expected 1");
        } else {
            EntityAspectOrb orb = orbs.get(0);
            if (orb.getAspect() == null || !TTAspects.IGNIS.location().equals(orb.getAspect().location())) {
                problems.add("the orb carries " + orb.getAspect());
            }
            if (orb.getDeltaMovement().x > -0.5) {
                problems.add("the orb does not fly toward the growing node: " + orb.getDeltaMovement());
            }
            orb.discard();
        }
        s.ticks = 5;
        tick(level, pos, node); // tick 6: base empties
        if (!prey.getAspectsBase().isEmpty() || !(level.getBlockEntity(preyPos) instanceof BlockEntityNode)) {
            problems.add("after the second drain the prey base is " + prey.getAspectsBase() + " (the node stays until the next drain)");
        }
        for (EntityAspectOrb orb : level.getEntitiesOfClass(EntityAspectOrb.class, new AABB(preyPos).inflate(1.5))) {
            orb.discard();
        }
        s.ticks = 8;
        tick(level, pos, node); // tick 9: the empty node is removed
        if (!level.getBlockState(preyPos).isAir() || s.prey != null) {
            problems.add("the emptied node was not removed (block " + level.getBlockState(preyPos).getBlock() + ", prey " + s.prey + ")");
        }
        // a prey that stopped being free is let go
        BlockEntityNode energized = putNode(level, preyPos, NodeType.NORMAL, list(level, TTAspects.IGNIS, 2), list(level, TTAspects.IGNIS, 2));
        s.prey = preyPos;
        energized.setEnergized(true);
        s.ticks = 11;
        tick(level, pos, node);
        if (s.prey != null) {
            problems.add("an energized prey was kept");
        }
        level.removeBlock(preyPos, false);
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ zaps

    /** Every 8th tick an entity within 6 is struck at the happiness band's damage; creative players, far entities and peaceful worlds are not. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 60)
    public static void zaps_hurt_within_six(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        GrowingState s = new GrowingState();
        s.happiness = 1.0E7; // above every roll of nextInt(160000)
        BlockEntityNode node = growingAer(level, pos, s);
        Zombie near = spawnZombie(level, centre(pos).add(3, -1, 0));
        Zombie far = spawnZombie(level, centre(pos).add(8, -1, 0));
        ServerPlayer creative = TestSupport.player(helper, "growzap");
        creative.setGameMode(GameType.CREATIVE);
        creative.setPos(centre(pos).add(0, -1, 3));
        float creativeHealth = creative.getHealth();
        float nearHealth = near.getHealth();
        Difficulty difficulty = level.getDifficulty();
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        try {
            s.ticks = 7;
            tick(level, pos, node);
            if (near.getHealth() != nearHealth) {
                problems.add("a peaceful world was zapped");
            }
        } finally {
            level.getServer().setDifficulty(Difficulty.NORMAL, true);
        }
        s.ticks = 6;
        tick(level, pos, node); // tick 7: not a zap tick
        if (near.getHealth() != nearHealth) {
            problems.add("zapped on tick 7");
        }
        tick(level, pos, node); // tick 8
        if (nearHealth - near.getHealth() < 11.99F) {
            problems.add("the zombie within 6 took " + (nearHealth - near.getHealth()) + " damage, expected the top band (12)");
        }
        if (far.getHealth() != far.getMaxHealth()) {
            problems.add("a zombie 8 blocks away was zapped");
        }
        if (creative.getHealth() != creativeHealth) {
            problems.add("a creative player was zapped");
        }
        level.getServer().setDifficulty(difficulty, true);
        near.discard();
        far.discard();
        TestSupport.done(helper, problems);
    }

    private static Zombie spawnZombie(ServerLevel level, Vec3 at) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.setPos(at);
        zombie.setNoAi(true);
        zombie.setHealth(zombie.getMaxHealth());
        level.addFreshEntity(zombie);
        return zombie;
    }

    /** Damage 2 up to 30 % of the cap (120), then 5, 8 above 60 % (240) and 12 above 90 % (360). */
    @GameTest(batch = BATCH, template = "empty")
    public static void zap_damage_bands(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        double[] happiness = {0, 100, 119, 130, 230, 250, 350, 370, 399};
        float[] damage = {2, 2, 2, 5, 5, 8, 8, 12, 12};
        for (int i = 0; i < happiness.length; i++) {
            GrowingState s = new GrowingState();
            s.happiness = happiness[i];
            if (GrowingBehavior.zapDamage(s) != damage[i]) {
                problems.add("happiness " + happiness[i] + " gives " + GrowingBehavior.zapDamage(s) + ", expected " + damage[i]);
            }
        }
        RandomSource random = RandomSource.create(5L);
        GrowingState none = new GrowingState();
        int hits = 0;
        for (int i = 0; i < 1000; i++) {
            if (GrowingBehavior.mayZapNow(none, random)) {
                hits++;
            }
        }
        if (hits != 0) {
            problems.add("a node with no happiness zapped " + hits + " times");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ research

    /** Each witnessed entry is given within its radius to a player who has the parent, is not given without the parent or beyond the radius, and cannot be bought. */
    @GameTest(batch = BATCH, template = "empty")
    public static void witnessed_research_is_granted_not_bought(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        ResourceLocation manipulator = ResourceLocation.fromNamespaceAndPath("gadomancy", "node_manipulator");
        ServerPlayer p = TestSupport.player(helper, "growres");
        ServerPlayer faraway = TestSupport.player(helper, "growres");
        ServerPlayer without = TestSupport.player(helper, "growres");
        p.setPos(centre(pos).add(2, -1, 0));
        faraway.setPos(centre(pos).add(20, -1, 0));
        without.setPos(centre(pos).add(0, -1, 2));
        ResearchManager.complete(p, manipulator);
        ResearchManager.complete(faraway, manipulator);
        // fake players are not in the level's entity lists, so the radius is tested on the given set
        List<ServerPlayer> all = List.of(p, faraway, without);
        for (ResourceLocation child : new ResourceLocation[] {GrowingResearch.GROWTH, GrowingResearch.ATTACK, GrowingResearch.AGGRESSION}) {
            GrowingResearch.witness(all, pos, child, 16.0);
            if (ResearchManager.of(p).hasCompleted(child)) {
                problems.add(child + " was given before growing");
            }
            if (ResearchManager.unlock(p, child)) {
                problems.add(child + " could be unlocked from the book");
            }
        }
        GrowingResearch.witness(all, pos, GrowingResearch.GROWING, GrowingResearch.R_GROWING);
        if (!ResearchManager.of(p).hasCompleted(GrowingResearch.GROWING)) {
            problems.add("growing was not given within 12");
        }
        if (ResearchManager.of(faraway).hasCompleted(GrowingResearch.GROWING) || ResearchManager.of(without).hasCompleted(GrowingResearch.GROWING)) {
            problems.add("growing was given beyond 12 or without the manipulator");
        }
        // radius 6: a player 7 away does not get growth; one at 2 does
        faraway.setPos(centre(pos).add(7, -1, 0));
        ResearchManager.complete(faraway, GrowingResearch.GROWING);
        GrowingResearch.witness(all, pos, GrowingResearch.GROWTH, GrowingResearch.R_GROWTH);
        if (!ResearchManager.of(p).hasCompleted(GrowingResearch.GROWTH) || ResearchManager.of(faraway).hasCompleted(GrowingResearch.GROWTH)) {
            problems.add("growth radius wrong: near " + ResearchManager.of(p).hasCompleted(GrowingResearch.GROWTH) + ", 7 away "
                    + ResearchManager.of(faraway).hasCompleted(GrowingResearch.GROWTH));
        }
        GrowingResearch.witness(all, pos, GrowingResearch.ATTACK, GrowingResearch.R_ATTACK);
        GrowingResearch.witness(all, pos, GrowingResearch.AGGRESSION, GrowingResearch.R_AGGRESSION);
        for (ResourceLocation done : new ResourceLocation[] {GrowingResearch.ATTACK, GrowingResearch.AGGRESSION}) {
            if (!ResearchManager.of(p).hasCompleted(done)) {
                problems.add(done + " was not given");
            }
        }
        // the clue loads, has the three as parents, and is bought normally once they are done
        IResearchEntry clue = level.registryAccess().lookup(IResearchEntry.REGISTRY_KEY)
                .flatMap(l -> l.get(ResourceKey.create(IResearchEntry.REGISTRY_KEY, GrowingResearch.CLUE))).map(Holder::value).orElse(null);
        if (clue == null || clue.parents().size() != 3) {
            problems.add("the clue entry is missing or does not have three parents");
        }
        if (!ResearchManager.unlock(p, GrowingResearch.CLUE)) {
            problems.add("the clue cannot be unlocked after the three are done");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the manipulator's result

    /** Apply growing makes a node growing and reports false (the original returns "was growing already"), so the draw goes on; a growing node reports true and keeps its state. */
    @GameTest(batch = BATCH, template = "empty")
    public static void manipulator_growing_result(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        BlockEntityNode node = putNode(level, pos, NodeType.NORMAL, list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        ServerPlayer p = TestSupport.player(helper, "growman");
        p.setPos(centre(pos).add(2, -1, 0));
        ResearchManager.complete(p, ResourceLocation.fromNamespaceAndPath("gadomancy", "node_manipulator"));
        if (ManipulationResults.APPLY_GROWING.affect().apply(level, RandomSource.create(1L), node)) {
            problems.add("applying growing to a plain node reported true");
        }
        GrowingState state = GrowingNodes.state(node);
        if (state == null) {
            problems.add("the node did not become growing");
        } else {
            state.happiness = 7.0;
        }
        if (!ManipulationResults.APPLY_GROWING.affect().apply(level, RandomSource.create(1L), node) || GrowingNodes.state(node) != state
                || state == null || state.happiness != 7.0) {
            problems.add("applying growing to a growing node did not report true and leave it alone");
        }
        // a growing node that is hungry is made growing again (the original resets it)
        node.setNodeType(NodeType.HUNGRY);
        if (ManipulationResults.APPLY_GROWING.affect().apply(level, RandomSource.create(1L), node)) {
            problems.add("applying growing to a hungry growing node reported true");
        }
        GrowingNodes.clearGrowing(level, node);
        // switch type never gives HUNGRY to a growing node (a roll of 39 changes nothing and the draw goes on)
        BlockEntityNode plain = putNode(level, pos, NodeType.NORMAL, list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        boolean plainChanged = ManipulationResults.SWITCH_TYPE.affect().apply(level, new Fixed(39), plain);
        if (!plainChanged || plain.getNodeType() != NodeType.HUNGRY) {
            problems.add("a plain node did not turn hungry on a roll of 39");
        }
        BlockEntityNode growingNode = growing(level, pos, new GrowingState(), list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        boolean changed = ManipulationResults.SWITCH_TYPE.affect().apply(level, new Fixed(39), growingNode);
        if (changed || growingNode.getNodeType() == NodeType.HUNGRY) {
            problems.add("a growing node turned hungry (changed " + changed + ", type " + growingNode.getNodeType() + ")");
        }
        // whole draws: over many nodes some become growing and every run ends on an applied result
        int becameGrowing = 0;
        for (int seed = 0; seed < 300; seed++) {
            BlockEntityNode fresh = putNode(level, pos, NodeType.NORMAL, list(level, TTAspects.AER, 4, TTAspects.VICTUS, 6),
                    list(level, TTAspects.AER, 4, TTAspects.VICTUS, 6));
            ManipulationResults.Result result = ManipulationResults.applyOne(level, RandomSource.create(seed), fresh, 0);
            if (result == null) {
                problems.add("seed " + seed + ": the run ended on nothing");
                break;
            }
            if (GrowingNodes.isGrowing(fresh)) {
                becameGrowing++;
                if (fresh.getNodeType() == NodeType.HUNGRY) {
                    problems.add("seed " + seed + ": a growing node is hungry");
                }
            }
        }
        if (becameGrowing == 0) {
            problems.add("300 whole draws made no growing node");
        }
        level.removeBlock(pos, false);
        TestSupport.done(helper, problems);
    }

    private static final class Fixed extends LegacyRandomSource {
        private final int value;

        Fixed(int value) {
            super(1L);
            this.value = value;
        }

        @Override
        public int nextInt(int bound) {
            return Math.min(value, bound - 1);
        }
    }

    // ------------------------------------------------------------------ the jar

    /**
     * The host's ritual makes a jar of a growing node: the state moves to the jar's block entity (and the node leaves the list); breaking the jar drops the
     * item with the state beside the host's node data; placing the item puts the state back on the jar; a wand click releases a growing node with the state.
     */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 100)
    public static void jar_keeps_the_growing_state(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 3, 5);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlock(pos.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        BlockEntityNode node = putNode(level, pos, NodeType.NORMAL, list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        GrowingState s = GrowingNodes.makeGrowing(level, node);
        s.happiness = 55.5;
        s.lastFed = TTAspects.AQUA.location();
        s.lastFedRow = 2;
        s.saturation.put(TTAspects.AQUA.location(), 3.5);
        ServerPlayer player = TestSupport.player(helper, "growjar");
        player.setGameMode(GameType.SURVIVAL);
        helper.runAfterDelay(3, () -> {
            NodeJarRitual.completeJar(level, pos, (BlockEntityNode) level.getBlockEntity(pos));
            helper.runAfterDelay(3, () -> {
                if (!(level.getBlockEntity(pos) instanceof BlockEntityJarNode jar)) {
                    problems.add("the ritual left no jar node");
                    TestSupport.done(helper, problems);
                    return;
                }
                GrowingState held = GrowingNodes.state(jar);
                checkSame(held, s, problems, "the jar");
                if (GrowingNodes.isListed(level, pos)) {
                    problems.add("a jarred node is still on the ticking list");
                }
                // break it: the item carries the state beside the node data
                player.setPos(centre(pos).add(0, 0, 3));
                player.gameMode.destroyBlock(pos);
                ItemEntity drop = null;
                for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0))) {
                    if (e.getItem().getItem() == TTItems.JAR_NODE.get()) {
                        drop = e;
                    }
                }
                if (drop == null) {
                    problems.add("breaking the jar dropped no jar item");
                    TestSupport.done(helper, problems);
                    return;
                }
                ItemStack stack = drop.getItem().copy();
                drop.discard();
                CompoundTag tag = stack.get(GDataComponents.GROWING_NODE.get());
                if (tag == null) {
                    problems.add("the dropped jar has no growing_node component");
                    TestSupport.done(helper, problems);
                    return;
                }
                checkSame(GrowingState.fromTag(tag), s, problems, "the item");
                if (stack.get(TTDataComponents.NODE_DATA.get()) == null) {
                    problems.add("the dropped jar lost the host's node data");
                }
                // place it
                BlockPos floor = pos.below();
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atBottomCenterOf(floor).add(0, 1, 0), Direction.UP, floor, false));
                helper.runAfterDelay(3, () -> {
                    if (!(level.getBlockEntity(pos) instanceof BlockEntityJarNode placed)) {
                        problems.add("placing the item made no jar node at " + pos + " (block " + level.getBlockState(pos).getBlock() + ")");
                        TestSupport.done(helper, problems);
                        return;
                    }
                    checkSame(GrowingNodes.state(placed), s, problems, "the placed jar");
                    // release it with a wand click
                    ItemStack wand = TestSupport.fullWand();
                    player.setItemInHand(InteractionHand.MAIN_HAND, wand);
                    player.gameMode.useItemOn(player, level, wand, InteractionHand.MAIN_HAND,
                            new BlockHitResult(centre(pos), Direction.UP, pos, false));
                    helper.runAfterDelay(3, () -> {
                        if (level.getBlockEntity(pos) instanceof BlockEntityJarNode || !(level.getBlockEntity(pos) instanceof BlockEntityNode released)) {
                            problems.add("the wand click did not release the node (block " + level.getBlockState(pos).getBlock() + ")");
                        } else {
                            checkSame(GrowingNodes.state(released), s, problems, "the released node");
                            if (!GrowingNodes.isListed(level, pos)) {
                                problems.add("the released growing node is not on the ticking list");
                            }
                            GrowingNodes.clearGrowing(level, released);
                        }
                        level.removeBlock(pos, false);
                        TestSupport.done(helper, problems);
                    });
                });
            });
        });
    }

    private static void checkSame(GrowingState got, GrowingState want, List<String> problems, String where) {
        if (got == null) {
            problems.add(where + " has no growing state");
        } else if (!near(got.happiness, want.happiness) || !TTAspects.AQUA.location().equals(got.lastFed) || got.lastFedRow != 2
                || !near(got.saturation.getOrDefault(TTAspects.AQUA.location(), -1.0), 3.5)) {
            problems.add(where + " has the wrong state: happiness " + got.happiness + ", last fed " + got.lastFed + " x" + got.lastFedRow + ", " + got.saturation);
        }
    }
}
