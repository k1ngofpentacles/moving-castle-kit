package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.nodes.NodeModifier;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityJarNode;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.aura.node.NodeData;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.gadomancy.manipulator.ManipulationResults;
import dev.movingcastle.gadomancy.manipulator.ManipulatorForming;
import dev.movingcastle.gadomancy.manipulator.ManipulatorPattern;
import dev.movingcastle.gadomancy.manipulator.ManipulatorPillarBlock;
import dev.movingcastle.gadomancy.manipulator.NodeManipulatorBlock;
import dev.movingcastle.gadomancy.manipulator.NodeManipulatorEntity;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * G4-2: the Node Manipulator. Forming (research, pattern, free node, payment, the swap and its facings), unforming (every way the pattern can break),
 * the wand slot, the drain, the 300-tick run, the seven results each on a fixed node, the quality rule, saving, the recipes and the research entry.
 * Runs are driven by hand through {@link NodeManipulatorEntity#serverTick}; one test lets the real ticker run. Batch {@code gadomancy_manip}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyManipulatorTests {
    private static final String NS = "gadomancy";
    private static final String BATCH = "gadomancy_manip";
    private static final List<ResourceKey<IAspect>> PRIMALS = TTAspects.PRIMALS;

    private GadomancyManipulatorTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    /** An aspect list from alternating keys and amounts: {@code list(level, AER, 3, VICTUS, 2)}. */
    @SuppressWarnings("unchecked")
    private static AspectList list(ServerLevel level, Object... pairs) {
        AspectList list = AspectList.EMPTY;
        for (int i = 0; i < pairs.length; i += 2) {
            list = list.add(new AspectInstance(aspect(level, (ResourceKey<IAspect>) pairs[i]), (Integer) pairs[i + 1]));
        }
        return list;
    }

    private static BlockEntityNode putNode(ServerLevel level, BlockPos pos, NodeType type, NodeModifier modifier, AspectList stock, AspectList base) {
        level.setBlock(pos, TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode node = (BlockEntityNode) level.getBlockEntity(pos);
        node.applyNodeData(new NodeData(type, Optional.ofNullable(modifier), stock, base));
        return node;
    }

    private record Rig(ServerLevel level, BlockPos m, NodeManipulatorEntity be, BlockEntityNode node) {
    }

    /** The unformed pattern: manipulator, focus, a node (normal, base aer 4 and victus 6, stock the same), ancient pedestals and stones. */
    private static Rig rig(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos m = at(helper, 5, 2, 5);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlock(m.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        level.setBlock(m, GBlocks.NODE_MANIPULATOR.get().defaultBlockState(), 3);
        level.setBlock(ManipulatorPattern.focus(m), GBlocks.RANDOMIZATION_FOCUS.get().defaultBlockState(), 3);
        AspectList nodeList = list(level, TTAspects.AER, 4, TTAspects.VICTUS, 6);
        BlockEntityNode node = putNode(level, ManipulatorPattern.node(m), NodeType.NORMAL, null, nodeList, nodeList);
        for (int i = 0; i < 4; i++) {
            level.setBlock(ManipulatorPattern.pillar(m, i), TTBlocks.PEDESTAL_ANCIENT.get().defaultBlockState(), 3);
            level.setBlock(ManipulatorPattern.pillarTop(m, i), TTBlocks.STONE_ANCIENT.get().defaultBlockState(), 3);
        }
        return new Rig(level, m, (NodeManipulatorEntity) level.getBlockEntity(m), node);
    }

    private static Rig formedRig(GameTestHelper helper) {
        Rig rig = rig(helper);
        rig.be.form(rig.level);
        return rig;
    }

    private static ItemStack wand() {
        return TestSupport.fullWand();
    }

    /** A wand holding exactly {@code centivis} of every primal. */
    private static ItemStack wand(int centivis) {
        ItemStack wand = wand();
        for (ResourceKey<IAspect> primal : PRIMALS) {
            WandVisHelper.storeVis(wand, primal, centivis);
        }
        return wand;
    }

    private static ServerPlayer player(GameTestHelper helper, boolean research) {
        ServerPlayer player = TestSupport.player(helper, "g42");
        if (research) {
            ResearchManager.complete(player, ManipulatorForming.RESEARCH);
        }
        return player;
    }

    private static boolean strike(ServerPlayer player, BlockPos pos) {
        PlayerInteractEvent.RightClickBlock event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
        NeoForge.EVENT_BUS.post(event);
        return event.isCanceled();
    }

    private static boolean formed(Rig rig) {
        return rig.level.getBlockState(rig.m).getValue(NodeManipulatorBlock.FORMED);
    }

    private static int totalWork(NodeManipulatorEntity be) {
        int sum = 0;
        for (int i = 0; i < PRIMALS.size(); i++) {
            sum += be.work(i);
        }
        return sum;
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    private static boolean wandDropped(ServerLevel level, BlockPos m) {
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(m).inflate(4.0))) {
            if (item.getItem().getItem() instanceof ItemWand) {
                return true;
            }
        }
        return false;
    }

    private static boolean standIns(ServerLevel level, BlockPos m, List<String> problems, String when) {
        boolean ok = true;
        for (int i = 0; i < 4; i++) {
            if (!level.getBlockState(ManipulatorPattern.pillar(m, i)).is(TTBlocks.PEDESTAL_ANCIENT.get())
                    || !level.getBlockState(ManipulatorPattern.pillarTop(m, i)).is(TTBlocks.STONE_ANCIENT.get())) {
                problems.add(when + ": corner " + i + " is " + level.getBlockState(ManipulatorPattern.pillar(m, i)).getBlock().getDescriptionId() + " / "
                        + level.getBlockState(ManipulatorPattern.pillarTop(m, i)).getBlock().getDescriptionId() + ", not the ancient pedestal and stone");
                ok = false;
            }
        }
        return ok;
    }

    /** A random source whose {@code nextInt(bound)} answers from a script (then 0), for fixed-roll tests. */
    private static final class Scripted extends LegacyRandomSource {
        private final int[] script;
        private int next;

        Scripted(int... script) {
            super(1L);
            this.script = script;
        }

        @Override
        public int nextInt(int bound) {
            int v = this.next < this.script.length ? this.script[this.next++] : 0;
            return Math.min(v, bound - 1);
        }
    }

    private static int amount(AspectList list, ServerLevel level, ResourceKey<IAspect> key) {
        return list.amountOf(aspect(level, key));
    }

    /** The host's invariants: no zero entries, and the stock never above the base. */
    private static void invariants(ServerLevel level, BlockEntityNode node, List<String> problems, String when) {
        for (AspectInstance entry : node.getAspects().entries()) {
            if (entry.amount() <= 0) {
                problems.add(when + ": a zero entry in the stock");
            }
            if (entry.amount() > node.getAspectsBase().amountOf(entry.aspect())) {
                problems.add(when + ": stock " + entry.amount() + " above base " + node.getAspectsBase().amountOf(entry.aspect()) + " of "
                        + entry.aspect().getRegisteredName());
            }
        }
        for (AspectInstance entry : node.getAspectsBase().entries()) {
            if (entry.amount() <= 0) {
                problems.add(when + ": a zero entry in the base");
            }
        }
    }

    // ------------------------------------------------------------------ forming

    /** No research: nothing and the click is not consumed; no pattern: nothing; a wand too weak: refused and the message; the full wand forms. */
    @GameTest(batch = BATCH, template = "empty")
    public static void forming_refused_without_research_pattern_or_vis(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerPlayer noResearch = player(helper, false);
        noResearch.setItemInHand(InteractionHand.MAIN_HAND, wand());
        if (strike(noResearch, rig.m) || formed(rig)) {
            problems.add("formed, or consumed the click, without the research");
        }
        ServerPlayer player = player(helper, true);
        // pattern broken: the node missing
        rig.level.removeBlock(ManipulatorPattern.node(rig.m), false);
        ItemStack wand = wand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        int before = totalVis(wand);
        if (strike(player, rig.m) || formed(rig) || totalVis(wand) != before) {
            problems.add("without a node: formed, consumed the click or paid");
        }
        putNode(rig.level, ManipulatorPattern.node(rig.m), NodeType.NORMAL, null, list(rig.level, TTAspects.AER, 4), list(rig.level, TTAspects.AER, 4));
        // a corner stone missing
        rig.level.setBlock(ManipulatorPattern.pillarTop(rig.m, 2), Blocks.AIR.defaultBlockState(), 3);
        if (strike(player, rig.m) || formed(rig)) {
            problems.add("with a corner stone missing: formed or consumed the click");
        }
        rig.level.setBlock(ManipulatorPattern.pillarTop(rig.m, 2), TTBlocks.STONE_ANCIENT.get().defaultBlockState(), 3);
        // the focus is missing: clicking the manipulator does nothing
        rig.level.setBlock(ManipulatorPattern.focus(rig.m), Blocks.AIR.defaultBlockState(), 3);
        if (strike(player, rig.m) || formed(rig)) {
            problems.add("without the focus: formed or consumed the click");
        }
        rig.level.setBlock(ManipulatorPattern.focus(rig.m), GBlocks.RANDOMIZATION_FOCUS.get().defaultBlockState(), 3);
        // not enough vis: 99 vis of one primal
        ItemStack weak = wand();
        WandVisHelper.storeVis(weak, TTAspects.AQUA, 5000);
        player.setItemInHand(InteractionHand.MAIN_HAND, weak);
        int weakBefore = totalVis(weak);
        if (!strike(player, rig.m)) {
            problems.add("a wand that could not pay: the click was not consumed (the message needs it)");
        }
        if (formed(rig) || totalVis(weak) != weakBefore) {
            problems.add("a wand that could not pay formed the manipulator or was charged");
        }
        // the full wand forms, clicking the focus as well as the manipulator
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        if (!strike(player, ManipulatorPattern.focus(rig.m)) || !formed(rig)) {
            problems.add("a click on the focus with a full wand did not form the manipulator");
        }
        TestSupport.done(helper, problems);
    }

    /** An energized node, a jarred node (the jar block, and a node being jarred) are not free: no forming; a plain node is. */
    @GameTest(batch = BATCH, template = "empty")
    public static void forming_refuses_energized_and_jarred_nodes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerPlayer player = player(helper, true);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand());
        BlockPos nodePos = ManipulatorPattern.node(rig.m);
        if (ManipulatorPattern.freeNode(rig.level, nodePos) == null) {
            problems.add("a plain node is not free");
        }
        rig.node.setEnergized(true);
        if (ManipulatorPattern.freeNode(rig.level, nodePos) != null || ManipulatorPattern.unformedPresent(rig.level, rig.m)
                || ManipulatorForming.tryForm(rig.level, player, player.getMainHandItem(), rig.m) != ManipulatorForming.Result.NOT_APPLICABLE) {
            problems.add("an energized node counted as free");
        }
        rig.node.setEnergized(false);
        rig.node.beginJarring(100);
        if (ManipulatorPattern.freeNode(rig.level, nodePos) != null || ManipulatorForming.tryForm(rig.level, player, player.getMainHandItem(), rig.m)
                != ManipulatorForming.Result.NOT_APPLICABLE) {
            problems.add("a node being jarred counted as free");
        }
        rig.level.removeBlock(nodePos, false);
        rig.level.setBlock(nodePos, TTBlocks.JAR_NODE.get().defaultBlockState(), 3);
        if (!(rig.level.getBlockEntity(nodePos) instanceof BlockEntityJarNode) || ManipulatorPattern.freeNode(rig.level, nodePos) != null) {
            problems.add("a jar node counted as free (or is not a jar node entity)");
        }
        rig.level.setBlock(nodePos, Blocks.STONE.defaultBlockState(), 3);
        if (ManipulatorPattern.freeNode(rig.level, nodePos) != null) {
            problems.add("stone counted as a node");
        }
        TestSupport.done(helper, problems);
    }

    /** Forming pays exactly 100 vis of each primal (the original's float arithmetic), swaps the eight corners, leans the pillars inward, drops a held item. */
    @GameTest(batch = BATCH, template = "empty")
    public static void forming_pays_exactly_and_swaps_corners(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerPlayer player = player(helper, true);
        ItemStack wand = wand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        BlockPos pedestalPos = ManipulatorPattern.pillar(rig.m, 1);
        ((BlockEntityPedestal) rig.level.getBlockEntity(pedestalPos)).setItem(new ItemStack(Items.DIAMOND));
        int[] before = new int[6];
        for (int i = 0; i < 6; i++) {
            before[i] = WandVisHelper.getVis(wand, PRIMALS.get(i));
        }
        if (!strike(player, rig.m)) {
            problems.add("the click was not consumed");
        }
        if (!formed(rig)) {
            problems.add("did not form");
        }
        for (int i = 0; i < 6; i++) {
            int paid = before[i] - WandVisHelper.getVis(wand, PRIMALS.get(i));
            int exact = (int) (10000.0F * WandVisHelper.getConsumptionModifier(wand, player, PRIMALS.get(i), true));
            if (paid != exact) {
                problems.add("paid " + paid + " centivis of " + PRIMALS.get(i).location().getPath() + ", exactly " + exact + " (100 vis x cap modifier)");
            }
        }
        Direction[] facing = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        for (int i = 0; i < 4; i++) {
            BlockState bottom = rig.level.getBlockState(ManipulatorPattern.pillar(rig.m, i));
            if (!bottom.is(GBlocks.MANIPULATOR_PILLAR.get()) || bottom.getValue(ManipulatorPillarBlock.FACING) != facing[i]) {
                problems.add("corner " + i + " is " + bottom + ", expected a pillar facing " + facing[i]);
            }
            if (!rig.level.getBlockState(ManipulatorPattern.pillarTop(rig.m, i)).is(GBlocks.MANIPULATOR_PILLAR_TOP.get())) {
                problems.add("corner " + i + " has no pillar top");
            }
        }
        boolean diamond = false;
        for (ItemEntity item : rig.level.getEntitiesOfClass(ItemEntity.class, new AABB(pedestalPos).inflate(2.0))) {
            diamond |= item.getItem().is(Items.DIAMOND);
        }
        if (!diamond) {
            problems.add("the item on the ancient pedestal was not dropped");
        }
        if (!ManipulatorPattern.formedPresent(rig.level, rig.m)) {
            problems.add("formedPresent is false right after forming");
        }
        // a second click on a formed manipulator does not pay again (the wand goes into the slot instead)
        int vis = totalVis(wand);
        strike(player, rig.m);
        if (totalVis(wand) != vis) {
            problems.add("a second click paid again");
        }
        TestSupport.done(helper, problems);
    }

    /** An unformed manipulator has no ticker; a formed one has. */
    @GameTest(batch = BATCH, template = "empty")
    public static void only_a_formed_manipulator_ticks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        BlockEntityType<NodeManipulatorEntity> type = GBlocks.NODE_MANIPULATOR_BE.get();
        EntityBlock block = (EntityBlock) GBlocks.NODE_MANIPULATOR.get();
        if (block.getTicker(rig.level, rig.level.getBlockState(rig.m), type) != null) {
            problems.add("an unformed manipulator has a ticker");
        }
        rig.be.form(rig.level);
        if (block.getTicker(rig.level, rig.level.getBlockState(rig.m), type) == null) {
            problems.add("a formed manipulator has no ticker");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ unforming

    /** A formed manipulator holding a wand with work in progress. */
    private static Rig loaded(GameTestHelper helper) {
        Rig rig = formedRig(helper);
        rig.be.setWand(wand());
        rig.be.setWork(0, 5);
        return rig;
    }

    private static void checkUnformed(Rig rig, List<String> problems, String when, int brokenCorner) {
        if (rig.level.getBlockState(rig.m).is(GBlocks.NODE_MANIPULATOR.get()) && formed(rig)) {
            problems.add(when + ": still formed");
        }
        for (int i = 0; i < 4; i++) {
            if (i == brokenCorner) {
                continue;
            }
            if (!rig.level.getBlockState(ManipulatorPattern.pillar(rig.m, i)).is(TTBlocks.PEDESTAL_ANCIENT.get())
                    || !rig.level.getBlockState(ManipulatorPattern.pillarTop(rig.m, i)).is(TTBlocks.STONE_ANCIENT.get())) {
                problems.add(when + ": corner " + i + " was not restored");
            }
        }
        if (!wandDropped(rig.level, rig.m)) {
            problems.add(when + ": the wand was not dropped");
        }
        if (rig.be.getWand().isEmpty() == false || totalWork(rig.be) != 0 || rig.be.isWorking() || rig.be.workTick() != 0) {
            problems.add(when + ": the work state or the wand slot was not cleared");
        }
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void unforms_when_a_pillar_breaks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = loaded(helper);
        rig.level.destroyBlock(ManipulatorPattern.pillar(rig.m, 3), false);
        // the top above it goes with it (neighbour change), as the original
        if (!rig.level.getBlockState(ManipulatorPattern.pillarTop(rig.m, 3)).isAir()) {
            problems.add("the pillar top stayed after its pillar broke");
        }
        rig.be.serverTick(rig.level);
        checkUnformed(rig, problems, "pillar broken", 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void unforms_when_a_pillar_top_breaks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = loaded(helper);
        rig.level.destroyBlock(ManipulatorPattern.pillarTop(rig.m, 0), false);
        if (!rig.level.getBlockState(ManipulatorPattern.pillar(rig.m, 0)).isAir()) {
            problems.add("the pillar stayed after its top broke");
        }
        rig.be.serverTick(rig.level);
        checkUnformed(rig, problems, "pillar top broken", 0);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void unforms_when_the_manipulator_breaks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = loaded(helper);
        NodeManipulatorEntity be = rig.be;
        rig.level.destroyBlock(rig.m, false);
        checkUnformed(rig, problems, "manipulator broken", -1);
        if (!rig.level.getBlockState(ManipulatorPattern.focus(rig.m)).isAir()) {
            problems.add("the focus stayed over a broken manipulator");
        }
        if (rig.level.getBlockState(rig.m).is(GBlocks.NODE_MANIPULATOR.get()) || be.getWand().isEmpty() == false) {
            problems.add("the manipulator or its wand is still there");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void unforms_when_the_node_goes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = loaded(helper);
        rig.level.removeBlock(ManipulatorPattern.node(rig.m), false);
        rig.be.serverTick(rig.level);
        checkUnformed(rig, problems, "node removed", -1);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void unforms_when_the_node_is_energized_or_jarred(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = loaded(helper);
        rig.node.setEnergized(true);
        rig.be.serverTick(rig.level);
        checkUnformed(rig, problems, "node energized", -1);
        Rig other = loaded(helper);
        other.node.beginJarring(100);
        other.be.serverTick(other.level);
        checkUnformed(other, problems, "node being jarred", -1);
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the wand slot

    @GameTest(batch = BATCH, template = "empty")
    public static void wand_goes_in_only_when_formed(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerPlayer player = player(helper, true);
        ItemStack wand = wand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        IItemHandler handler = rig.be.handler(Direction.NORTH);
        if (NodeManipulatorBlock.interact(rig.level, rig.m, rig.level.getBlockState(rig.m), player, InteractionHand.MAIN_HAND) != InteractionResult.PASS
                || !rig.be.getWand().isEmpty()) {
            problems.add("an unformed manipulator took a wand from a click");
        }
        if (!handler.insertItem(0, wand(), false).isEmpty() == false || !rig.be.getWand().isEmpty()) {
            problems.add("an unformed manipulator took a wand from a hopper");
        }
        rig.be.form(rig.level);
        // a non-wand is refused, hand and hopper
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        if (NodeManipulatorBlock.interact(rig.level, rig.m, rig.level.getBlockState(rig.m), player, InteractionHand.MAIN_HAND) != InteractionResult.PASS
                || handler.insertItem(0, new ItemStack(Items.STICK), false).isEmpty()) {
            problems.add("a stick went in");
        }
        // the wand by hand
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        if (!NodeManipulatorBlock.interact(rig.level, rig.m, rig.level.getBlockState(rig.m), player, InteractionHand.MAIN_HAND).consumesAction()
                || rig.be.getWand().isEmpty() || !player.getMainHandItem().isEmpty()) {
            problems.add("the wand did not go in from the player's hand");
        }
        // empty hand takes it out
        if (!NodeManipulatorBlock.interact(rig.level, rig.m, rig.level.getBlockState(rig.m), player, InteractionHand.MAIN_HAND).consumesAction()
                || !rig.be.getWand().isEmpty() || !player.getInventory().contains(s -> s.getItem() instanceof ItemWand)) {
            problems.add("an empty hand did not take the wand out");
        }
        // the focus forwards the click
        player.setItemInHand(InteractionHand.MAIN_HAND, wand());
        BlockPos focus = ManipulatorPattern.focus(rig.m);
        BlockState focusState = rig.level.getBlockState(focus);
        if (!rig.level.getBlockState(focus).useItemOn(player.getMainHandItem(), rig.level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(focus.getCenter(), Direction.UP, focus, false)).consumesAction() || rig.be.getWand().isEmpty()) {
            problems.add("a click on the focus did not put the wand in the manipulator below (" + focusState + ")");
        }
        rig.be.setWand(ItemStack.EMPTY);
        // hopper: in on any face, one at a time, out on any face
        ItemStack stack = wand();
        if (!handler.insertItem(0, stack, true).isEmpty() || !handler.insertItem(0, stack, false).isEmpty() || rig.be.getWand().isEmpty()) {
            problems.add("the hopper handler did not take a wand");
        }
        if (!handler.insertItem(0, wand(), false).isEmpty() == false) {
            problems.add("a second wand went into a full slot");
        }
        if (handler.extractItem(0, 1, false).isEmpty() || !rig.be.getWand().isEmpty()) {
            problems.add("the hopper handler did not give the wand back");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the drain and the start

    /** One step per tick: exactly 100 centivis out of the wand and 1 work in; a primal stops at 120; nothing below 100 centivis is taken. */
    @GameTest(batch = BATCH, template = "empty")
    public static void drain_takes_100_per_tick_and_stops_at_the_cap(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedRig(helper);
        ItemStack wand = wand(13050);
        rig.be.setWand(wand);
        int wandBefore = totalVis(wand);
        for (int tick = 1; tick <= 720; tick++) {
            int vis = totalVis(wand);
            int work = totalWork(rig.be);
            rig.be.serverTick(rig.level);
            if (totalVis(wand) != vis - 100 || totalWork(rig.be) != work + 1) {
                problems.add("tick " + tick + ": wand " + vis + " -> " + totalVis(wand) + ", work " + work + " -> " + totalWork(rig.be) + " (expected -100 and +1)");
                break;
            }
        }
        for (int i = 0; i < 6; i++) {
            if (rig.be.work(i) != 120) {
                problems.add("primal " + i + " has work " + rig.be.work(i) + " after 720 steps, expected the cap 120");
            }
            if (WandVisHelper.getVis(wand, PRIMALS.get(i)) != 13050 - 12000) {
                problems.add("primal " + i + " left " + WandVisHelper.getVis(wand, PRIMALS.get(i)) + " centivis, expected 1050");
            }
        }
        if (rig.be.isWorking()) {
            problems.add("working before the extra tick");
        }
        rig.be.serverTick(rig.level);
        if (!rig.be.isWorking() || totalVis(wand) != wandBefore - 72000) {
            problems.add("did not start working at the cap (working " + rig.be.isWorking() + ", wand " + totalVis(wand) + ")");
        }
        TestSupport.done(helper, problems);
    }

    /** Work starts at 70 of every primal and not below; 99 centivis left over is not taken. */
    @GameTest(batch = BATCH, template = "empty")
    public static void work_starts_at_70_of_each_and_not_below(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig exact = formedRig(helper);
        ItemStack wand = wand(7099);
        exact.be.setWand(wand);
        for (int i = 0; i < 420; i++) {
            exact.be.serverTick(exact.level);
        }
        if (exact.be.isWorking() || totalWork(exact.be) != 420) {
            problems.add("with 70.99 vis of each: working " + exact.be.isWorking() + ", work " + totalWork(exact.be) + " (420 steps, not yet working)");
        }
        for (int i = 0; i < 6; i++) {
            if (WandVisHelper.getVis(wand, PRIMALS.get(i)) != 99) {
                problems.add("primal " + i + " keeps " + WandVisHelper.getVis(wand, PRIMALS.get(i)) + " centivis, expected 99 (below 100 is not taken)");
            }
        }
        exact.be.serverTick(exact.level);
        if (!exact.be.isWorking()) {
            problems.add("did not start working at 70 of each");
        }
        Rig short1 = formedRig(helper);
        ItemStack weak = wand(7000);
        WandVisHelper.storeVis(weak, TTAspects.IGNIS, 6900);
        short1.be.setWand(weak);
        for (int i = 0; i < 450; i++) {
            short1.be.serverTick(short1.level);
        }
        if (short1.be.isWorking() || short1.be.work(1) != 69) {
            problems.add("with one primal at 69: working " + short1.be.isWorking() + ", fire work " + short1.be.work(1));
        }
        TestSupport.done(helper, problems);
    }

    /** The real ticker drains a wand set in a formed manipulator, and the pattern check runs under it. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 60)
    public static void the_real_ticker_drains(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedRig(helper);
        ItemStack wand = wand(20000);
        rig.be.setWand(wand);
        helper.runAfterDelay(10, () -> {
            int work = totalWork(rig.be);
            if (work < 8 || work > 11 || totalVis(wand) != 120000 - 100 * work) {
                problems.add("after 10 ticks: work " + work + ", wand " + totalVis(wand) + " (expected about 10 steps of 100)");
            }
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ the run

    /** Work 70 of each: 299 quiet ticks, then on the 300th exactly one result lands, the work state clears and the drain resumes. */
    @GameTest(batch = BATCH, template = "empty")
    public static void a_run_takes_300_ticks_and_applies_one_result(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedRig(helper);
        for (int i = 0; i < 6; i++) {
            rig.be.setWork(i, 70);
        }
        rig.be.serverTick(rig.level); // nothing to drain: starts working
        if (!rig.be.isWorking()) {
            problems.add("did not start");
        }
        BlockEntityNode node = rig.node;
        NodeType type = node.getNodeType();
        NodeModifier modifier = node.getNodeModifier();
        AspectList base = node.getAspectsBase();
        for (int tick = 1; tick < 300; tick++) {
            rig.be.serverTick(rig.level);
            if (node.getNodeType() != type || node.getNodeModifier() != modifier || !node.getAspectsBase().equals(base)) {
                problems.add("the node changed on work tick " + tick);
                break;
            }
        }
        if (rig.be.workTick() != 299 || !rig.be.isWorking()) {
            problems.add("after 299 ticks: tick " + rig.be.workTick() + ", working " + rig.be.isWorking());
        }
        rig.be.serverTick(rig.level);
        int changes = (node.getNodeType() != type ? 1 : 0) + (node.getNodeModifier() != modifier ? 1 : 0) + (!node.getAspectsBase().equals(base) ? 1 : 0);
        if (changes != 1) {
            problems.add("after tick 300 the node differs in " + changes + " ways (type, modifier, base): exactly one result is expected");
        }
        invariants(rig.level, node, problems, "after the run");
        if (rig.be.isWorking() || rig.be.workTick() != 0 || totalWork(rig.be) != 0) {
            problems.add("the work state did not clear");
        }
        // the cycle repeats while the wand has vis
        ItemStack wand = wand(5000);
        rig.be.setWand(wand);
        rig.be.serverTick(rig.level);
        if (totalWork(rig.be) != 1 || totalVis(wand) != 30000 - 100) {
            problems.add("the drain did not resume after the run");
        }
        TestSupport.done(helper, problems);
    }

    /** With no free node at the end of a run the vis is lost: the work clears, nothing else happens. */
    @GameTest(batch = BATCH, template = "empty")
    public static void without_a_node_the_vis_is_lost(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedRig(helper);
        for (int i = 0; i < 6; i++) {
            rig.be.setWork(i, 100);
        }
        rig.level.removeBlock(ManipulatorPattern.node(rig.m), false);
        rig.be.finishRun(rig.level);
        if (totalWork(rig.be) != 0 || rig.be.isWorking() || rig.be.workTick() != 0) {
            problems.add("the work state did not clear");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the quality rule

    /** (int)(overSized / 50 * 100): all 70 is 0, all 120 is 100, 95 each is 50; and the kept-negative rule nextInt(100) >= round(chance / 5). */
    @GameTest(batch = BATCH, template = "empty")
    public static void quality_rule_follows_the_formula(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedRig(helper);
        int[][] cases = {{70, 0}, {120, 100}, {95, 50}, {100, 60}};
        for (int[] c : cases) {
            for (int i = 0; i < 6; i++) {
                rig.be.setWork(i, c[0]);
            }
            int chance = NodeManipulatorEntity.percChance(rig.be.overSize(70));
            if (chance != c[1]) {
                problems.add("work " + c[0] + " each gives a chance of " + chance + ", expected " + c[1]);
            }
        }
        // a full charge: chance 100, so a negative result needs a roll of 20 or more out of 100: 19 removes it, 20 keeps it
        BlockEntityNode node = rig.node; // modifier null: every result can affect
        // the order of the original's list: break (negative), combine, increase, decrease (negative), switch, growing, gain; weights 4 5 4 5 2 1 3
        ManipulationResults.Result keptBoth = ManipulationResults.draw(new Scripted(20, 20, 0), node, 100);
        if (keptBoth != ManipulationResults.BREAK_COMPOUNDS) {
            problems.add("rolls 20 and 20 should keep both negatives, first draw is break compounds: " + (keptBoth == null ? null : keptBoth.name()));
        }
        ManipulationResults.Result droppedBoth = ManipulationResults.draw(new Scripted(19, 19, 0), node, 100);
        if (droppedBoth != ManipulationResults.COMBINE_ASPECTS) {
            problems.add("rolls 19 and 19 should drop both negatives, first draw is combine: " + (droppedBoth == null ? null : droppedBoth.name()));
        }
        // draw 14 of 15 after dropping both: the last in line is gain primal
        ManipulationResults.Result last = ManipulationResults.draw(new Scripted(19, 19, 14), node, 100);
        if (last != ManipulationResults.GAIN_PRIMAL) {
            problems.add("rolls 19 19 14 should end on gain primal: " + (last == null ? null : last.name()));
        }
        // chance 0: a roll of 0 still keeps (nextInt(100) >= 0)
        ManipulationResults.Result zero = ManipulationResults.draw(new Scripted(0, 0, 0), node, 0);
        if (zero != ManipulationResults.BREAK_COMPOUNDS) {
            problems.add("chance 0 dropped a negative");
        }
        // the share of negatives over many draws: 9/24 at chance 0, about 32 % at a full charge
        RandomSource random = RandomSource.create(42L);
        int negatives0 = 0;
        int negatives100 = 0;
        for (int i = 0; i < 24000; i++) {
            if (ManipulationResults.draw(random, node, 0).kind() == ManipulationResults.Kind.NEGATIVE) {
                negatives0++;
            }
            if (ManipulationResults.draw(random, node, 100).kind() == ManipulationResults.Kind.NEGATIVE) {
                negatives100++;
            }
        }
        if (Math.abs(negatives0 / 24000.0 - 9.0 / 24.0) > 0.02) {
            problems.add("at chance 0 the negatives are " + negatives0 / 240.0 + " % of draws, expected 37.5");
        }
        double expected = 0.8 * 9 / (15 + 0.8 * 9);
        if (Math.abs(negatives100 / 24000.0 - expected) > 0.02) {
            problems.add("at a full charge the negatives are " + negatives100 / 240.0 + " % of draws, expected " + expected * 100);
        }
        TestSupport.done(helper, problems);
    }

    /** The draw is by weight (4 5 4 5 2 1 3 of 24, growing is weight 1). */
    @GameTest(batch = BATCH, template = "empty")
    public static void draw_weights_are_the_originals(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        int total = 0;
        for (ManipulationResults.Result result : ManipulationResults.ALL) {
            total += result.weight();
        }
        if (total != 24) {
            problems.add("the weights add up to " + total + ", expected 24");
        }
        Map<String, Integer> counts = new HashMap<>();
        RandomSource random = RandomSource.create(7L);
        for (int i = 0; i < 48000; i++) {
            counts.merge(ManipulationResults.draw(random, rig.node, 0).name(), 1, Integer::sum);
        }
        for (ManipulationResults.Result result : ManipulationResults.ALL) {
            double share = counts.getOrDefault(result.name(), 0) / 48000.0;
            if (Math.abs(share - result.weight() / 24.0) > 0.012) {
                problems.add(result.name() + " drawn " + share * 100 + " % of the time, expected " + result.weight() / 24.0 * 100);
            }
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the seven results

    private static boolean run(ManipulationResults.Result result, ServerLevel level, RandomSource random, BlockEntityNode node) {
        return result.affect().apply(level, random, node);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void result_break_compounds_splits_the_first_compound(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerLevel level = rig.level;
        BlockEntityNode node = putNode(level, ManipulatorPattern.node(rig.m), NodeType.NORMAL, null, list(level, TTAspects.AER, 2, TTAspects.VICTUS, 3),
                list(level, TTAspects.AER, 2, TTAspects.VICTUS, 5));
        if (!run(ManipulationResults.BREAK_COMPOUNDS, level, RandomSource.create(1L), node)) {
            problems.add("did not apply to a node with a compound");
        }
        AspectList base = node.getAspectsBase();
        AspectList stock = node.getAspects();
        if (amount(base, level, TTAspects.VICTUS) != 0 || amount(base, level, TTAspects.TERRA) != 5 || amount(base, level, TTAspects.AQUA) != 5
                || amount(base, level, TTAspects.AER) != 2) {
            problems.add("base after the split: victus " + amount(base, level, TTAspects.VICTUS) + ", terra " + amount(base, level, TTAspects.TERRA)
                    + ", aqua " + amount(base, level, TTAspects.AQUA) + " (expected 0, 5, 5)");
        }
        // the original gives the stock the compound's base amount in each component
        if (amount(stock, level, TTAspects.VICTUS) != 0 || amount(stock, level, TTAspects.TERRA) != 5 || amount(stock, level, TTAspects.AQUA) != 5) {
            problems.add("stock after the split: terra " + amount(stock, level, TTAspects.TERRA) + ", aqua " + amount(stock, level, TTAspects.AQUA));
        }
        invariants(level, node, problems, "split");
        // only primals: nothing to split, nothing changes
        BlockEntityNode primals = putNode(level, ManipulatorPattern.node(rig.m), NodeType.NORMAL, null, list(level, TTAspects.AER, 2, TTAspects.TERRA, 3),
                list(level, TTAspects.AER, 2, TTAspects.TERRA, 3));
        AspectList before = primals.getAspectsBase();
        if (run(ManipulationResults.BREAK_COMPOUNDS, level, RandomSource.create(1L), primals) || !primals.getAspectsBase().equals(before)) {
            problems.add("a node of primals applied or changed");
        }
        // every non-primal aspect has exactly two components, and no pair has two compounds
        var all = level.registryAccess().lookupOrThrow(IAspect.REGISTRY_KEY).listElements().toList();
        Map<String, String> pairs = new HashMap<>();
        for (var holder : all) {
            var parts = holder.value().components();
            if (parts.isEmpty()) {
                continue;
            }
            if (parts.size() != 2) {
                problems.add(holder.getRegisteredName() + " has " + parts.size() + " components");
                continue;
            }
            String a = parts.get(0).getRegisteredName();
            String b = parts.get(1).getRegisteredName();
            String key = a.compareTo(b) < 0 ? a + "+" + b : b + "+" + a;
            String old = pairs.put(key, holder.getRegisteredName());
            if (old != null) {
                problems.add(key + " makes both " + old + " and " + holder.getRegisteredName());
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void result_combine_aspects(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerLevel level = rig.level;
        BlockPos nodePos = ManipulatorPattern.node(rig.m);
        // two aspects, a compound for the pair: both lose the lower amount, the compound gains it plus 0 to 3, base and stock with the same addition
        for (int seed = 0; seed < 8; seed++) {
            BlockEntityNode node = putNode(level, nodePos, NodeType.NORMAL, null, list(level, TTAspects.TERRA, 2, TTAspects.AQUA, 6),
                    list(level, TTAspects.TERRA, 4, TTAspects.AQUA, 6));
            if (!run(ManipulationResults.COMBINE_ASPECTS, level, RandomSource.create(seed), node)) {
                problems.add("seed " + seed + ": did not apply to terra + aqua");
                continue;
            }
            int victusBase = amount(node.getAspectsBase(), level, TTAspects.VICTUS);
            int victusStock = amount(node.getAspects(), level, TTAspects.VICTUS);
            int addition = victusBase - 4;
            if (addition < 0 || addition > 3 || victusStock != 2 + addition || amount(node.getAspectsBase(), level, TTAspects.TERRA) != 0
                    || amount(node.getAspectsBase(), level, TTAspects.AQUA) != 2 || amount(node.getAspects(), level, TTAspects.TERRA) != 0
                    || amount(node.getAspects(), level, TTAspects.AQUA) != 2) { // 6 - 2 = 4 in the original, cut to the base's 2 (invariant)
                problems.add("seed " + seed + ": base victus " + victusBase + ", stock victus " + victusStock + ", base aqua "
                        + amount(node.getAspectsBase(), level, TTAspects.AQUA) + ", stock aqua " + amount(node.getAspects(), level, TTAspects.AQUA));
            }
            invariants(level, node, problems, "combine seed " + seed);
        }
        // three aspects: exactly one pair is combined
        BlockEntityNode three = putNode(level, nodePos, NodeType.NORMAL, null, list(level, TTAspects.TERRA, 4, TTAspects.AQUA, 4, TTAspects.AER, 4),
                list(level, TTAspects.TERRA, 4, TTAspects.AQUA, 4, TTAspects.AER, 4));
        if (!run(ManipulationResults.COMBINE_ASPECTS, level, RandomSource.create(3L), three)) {
            problems.add("three aspects: did not apply");
        } else {
            int compounds = 0;
            for (AspectInstance e : three.getAspectsBase().entries()) {
                if (!e.aspect().value().isPrimal()) {
                    compounds++;
                }
            }
            if (compounds != 1 || three.getAspectsBase().size() != 2) {
                problems.add("three aspects: " + compounds + " compounds and " + three.getAspectsBase().size() + " aspects after (expected 1 and 2)");
            }
            invariants(level, three, problems, "combine of three");
        }
        // nothing to combine: one aspect, and two aspects with no compound
        BlockEntityNode one = putNode(level, nodePos, NodeType.NORMAL, null, list(level, TTAspects.AER, 4), list(level, TTAspects.AER, 4));
        if (run(ManipulationResults.COMBINE_ASPECTS, level, RandomSource.create(3L), one)) {
            problems.add("one aspect applied");
        }
        ResourceKey<IAspect> a = null;
        ResourceKey<IAspect> b = null;
        for (ResourceKey<IAspect> x : PRIMALS) {
            for (ResourceKey<IAspect> y : PRIMALS) {
                if (a == null && !x.equals(y) && ManipulationResults.combination(level, aspect(level, x), aspect(level, y)) == null) {
                    a = x;
                    b = y;
                }
            }
        }
        if (a != null) {
            BlockEntityNode none = putNode(level, nodePos, NodeType.NORMAL, null, list(level, a, 4, b, 4), list(level, a, 4, b, 4));
            AspectList before = none.getAspectsBase();
            if (run(ManipulationResults.COMBINE_ASPECTS, level, RandomSource.create(3L), none) || !none.getAspectsBase().equals(before)) {
                problems.add(a.location().getPath() + " + " + b.location().getPath() + " has no compound but applied");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void result_modifiers_step_and_stop_at_the_ends(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerLevel level = rig.level;
        BlockPos nodePos = ManipulatorPattern.node(rig.m);
        AspectList list = list(level, TTAspects.AER, 4);
        // increase: FADING -> PALE -> none -> BRIGHT, BRIGHT stays and is not offered
        NodeModifier[] up = {NodeModifier.FADING, NodeModifier.PALE, null, NodeModifier.BRIGHT};
        for (int i = 0; i < 3; i++) {
            BlockEntityNode node = putNode(level, nodePos, NodeType.NORMAL, up[i], list, list);
            if (!ManipulationResults.INCREASE_MODIFIER.canAffect().test(node) || !run(ManipulationResults.INCREASE_MODIFIER, level, RandomSource.create(1L), node)
                    || node.getNodeModifier() != up[i + 1]) {
                problems.add("increase from " + up[i] + " gave " + node.getNodeModifier() + ", expected " + up[i + 1]);
            }
        }
        BlockEntityNode bright = putNode(level, nodePos, NodeType.NORMAL, NodeModifier.BRIGHT, list, list);
        if (ManipulationResults.INCREASE_MODIFIER.canAffect().test(bright) || run(ManipulationResults.INCREASE_MODIFIER, level, RandomSource.create(1L), bright)
                || bright.getNodeModifier() != NodeModifier.BRIGHT) {
            problems.add("increase on a BRIGHT node was offered or applied");
        }
        // decrease: BRIGHT -> none -> PALE -> FADING
        NodeModifier[] down = {NodeModifier.BRIGHT, null, NodeModifier.PALE, NodeModifier.FADING};
        for (int i = 0; i < 3; i++) {
            BlockEntityNode node = putNode(level, nodePos, NodeType.NORMAL, down[i], list, list);
            if (!ManipulationResults.DECREASE_MODIFIER.canAffect().test(node) || !run(ManipulationResults.DECREASE_MODIFIER, level, RandomSource.create(1L), node)
                    || node.getNodeModifier() != down[i + 1]) {
                problems.add("decrease from " + down[i] + " gave " + node.getNodeModifier() + ", expected " + down[i + 1]);
            }
        }
        BlockEntityNode fading = putNode(level, nodePos, NodeType.NORMAL, NodeModifier.FADING, list, list);
        if (ManipulationResults.DECREASE_MODIFIER.canAffect().test(fading) || run(ManipulationResults.DECREASE_MODIFIER, level, RandomSource.create(1L), fading)
                || fading.getNodeModifier() != NodeModifier.FADING) {
            problems.add("decrease on a FADING node was offered or applied");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void result_gain_primal_adds_a_missing_primal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerLevel level = rig.level;
        BlockPos nodePos = ManipulatorPattern.node(rig.m);
        // visSize 10 over 2 aspects: a gain of 10 / (2 * 2) = 2 in the base and the stock
        for (int seed = 0; seed < 6; seed++) {
            BlockEntityNode node = putNode(level, nodePos, NodeType.NORMAL, null, list(level, TTAspects.AER, 3, TTAspects.IGNIS, 1),
                    list(level, TTAspects.AER, 6, TTAspects.IGNIS, 4));
            if (!run(ManipulationResults.GAIN_PRIMAL, level, RandomSource.create(seed), node)) {
                problems.add("seed " + seed + ": did not apply");
                continue;
            }
            int gained = 0;
            for (ResourceKey<IAspect> primal : PRIMALS) {
                if (!primal.equals(TTAspects.AER) && !primal.equals(TTAspects.IGNIS)) {
                    int b = amount(node.getAspectsBase(), level, primal);
                    int s = amount(node.getAspects(), level, primal);
                    if (b != 0) {
                        gained++;
                        if (b != 2 || s != 2) {
                            problems.add("seed " + seed + ": " + primal.location().getPath() + " gained base " + b + " stock " + s + ", expected 2 and 2");
                        }
                    }
                }
            }
            if (gained != 1) {
                problems.add("seed " + seed + ": " + gained + " primals gained");
            }
            invariants(level, node, problems, "gain seed " + seed);
        }
        // all six primals present: nothing; a gain of 0 (visSize / (size * 2) = 0): nothing
        AspectList six = list(level, TTAspects.AER, 1, TTAspects.IGNIS, 1, TTAspects.AQUA, 1, TTAspects.TERRA, 1, TTAspects.ORDO, 1, TTAspects.PERDITIO, 1);
        BlockEntityNode full = putNode(level, nodePos, NodeType.NORMAL, null, six, six);
        if (run(ManipulationResults.GAIN_PRIMAL, level, RandomSource.create(1L), full)) {
            problems.add("a node with every primal gained one");
        }
        BlockEntityNode tiny = putNode(level, nodePos, NodeType.NORMAL, null, list(level, TTAspects.AER, 1), list(level, TTAspects.AER, 1));
        if (run(ManipulationResults.GAIN_PRIMAL, level, RandomSource.create(1L), tiny) || tiny.getAspectsBase().size() != 1) {
            problems.add("a gain of 0 applied");
        }
        TestSupport.done(helper, problems);
    }

    /** nextInt(40): 39 hungry, 38 tainted, 35-37 unstable, 30-34 dark, 25-29 pure, 15-24 normal, 0-14 unchanged (and false). */
    @GameTest(batch = BATCH, template = "empty")
    public static void result_switch_type_table(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerLevel level = rig.level;
        BlockPos nodePos = ManipulatorPattern.node(rig.m);
        AspectList list = list(level, TTAspects.AER, 4);
        for (int roll = 0; roll < 40; roll++) {
            NodeType expected = roll > 38 ? NodeType.HUNGRY : roll > 37 ? NodeType.TAINTED : roll > 34 ? NodeType.UNSTABLE : roll > 29 ? NodeType.DARK
                    : roll > 24 ? NodeType.PURE : roll > 14 ? NodeType.NORMAL : NodeType.DARK;
            BlockEntityNode node = putNode(level, nodePos, NodeType.DARK, null, list, list);
            boolean applied = run(ManipulationResults.SWITCH_TYPE, level, new Scripted(roll), node);
            if (node.getNodeType() != expected) {
                problems.add("roll " + roll + " made a " + node.getNodeType() + " node, expected " + expected);
            }
            if (applied != (expected != NodeType.DARK)) {
                problems.add("roll " + roll + " returned " + applied + " (true only when the type changes)");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void a_result_survives_save_and_reload(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper);
        ServerLevel level = rig.level;
        BlockEntityNode node = rig.node;
        run(ManipulationResults.BREAK_COMPOUNDS, level, RandomSource.create(1L), node);
        run(ManipulationResults.INCREASE_MODIFIER, level, RandomSource.create(1L), node);
        AspectList base = node.getAspectsBase();
        NodeModifier modifier = node.getNodeModifier();
        CompoundTag tag = node.saveWithFullMetadata(level.registryAccess());
        level.removeBlock(ManipulatorPattern.node(rig.m), false);
        level.setBlock(ManipulatorPattern.node(rig.m), TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode fresh = (BlockEntityNode) level.getBlockEntity(ManipulatorPattern.node(rig.m));
        fresh.loadWithComponents(tag, level.registryAccess());
        if (!fresh.getAspectsBase().equals(base) || fresh.getNodeModifier() != modifier) {
            problems.add("the node came back with base " + fresh.getAspectsBase().entries().size() + " entries and modifier " + fresh.getNodeModifier());
        }
        invariants(level, fresh, problems, "after reload");
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ saving

    /** Mid-run state (work, working, tick, wand, mode) is written to the save and read back; the client data holds only the wand. */
    @GameTest(batch = BATCH, template = "empty")
    public static void the_run_survives_save_and_reload(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedRig(helper);
        for (int i = 0; i < 6; i++) {
            rig.be.setWork(i, 70 + i);
        }
        ItemStack wand = wand(500);
        rig.be.setWand(wand);
        for (int i = 0; i < 10; i++) {
            rig.be.serverTick(rig.level); // drains (work stays under the cap), no start yet
        }
        int tickBefore = rig.be.workTick();
        CompoundTag tag = rig.be.saveWithFullMetadata(rig.level.registryAccess());
        NodeManipulatorEntity fresh = new NodeManipulatorEntity(rig.m, rig.level.getBlockState(rig.m));
        fresh.loadWithComponents(tag, rig.level.registryAccess());
        for (int i = 0; i < 6; i++) {
            if (fresh.work(i) != rig.be.work(i)) {
                problems.add("work " + i + " came back as " + fresh.work(i) + ", was " + rig.be.work(i));
            }
        }
        if (fresh.isWorking() != rig.be.isWorking() || fresh.workTick() != tickBefore || fresh.getWand().isEmpty()
                || totalVis(fresh.getWand()) != totalVis(rig.be.getWand()) || fresh.mode() != rig.be.mode()) {
            problems.add("working / tick / wand / mode differ after the reload");
        }
        // a run in progress
        for (int i = 0; i < 6; i++) {
            rig.be.setWork(i, 70);
        }
        rig.be.setWand(ItemStack.EMPTY);
        rig.be.serverTick(rig.level);
        for (int i = 0; i < 120; i++) {
            rig.be.serverTick(rig.level);
        }
        CompoundTag mid = rig.be.saveWithFullMetadata(rig.level.registryAccess());
        NodeManipulatorEntity second = new NodeManipulatorEntity(rig.m, rig.level.getBlockState(rig.m));
        second.loadWithComponents(mid, rig.level.registryAccess());
        if (!second.isWorking() || second.workTick() != 120) {
            problems.add("a run at tick 120 came back as working " + second.isWorking() + " tick " + second.workTick());
        }
        CompoundTag client = rig.be.getUpdateTag(rig.level.registryAccess());
        if (client.contains("Work") || client.contains("WorkTick")) {
            problems.add("the update tag carries the run's numbers");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ data

    /** Both infusion recipes and the research entry load; the entry's position, parents, stages and construct are as designed. */
    @GameTest(batch = BATCH, template = "empty")
    public static void recipes_and_entry_load(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String key : new String[] {"infusion/node_manipulator", "infusion/randomization_focus"}) {
            if (level.getRecipeManager().byKey(id(key)).isEmpty()) {
                problems.add("recipe " + key + " is missing");
            }
        }
        var entries = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var entry = entries.get(id("node_manipulator"));
        if (entry == null) {
            problems.add("research gadomancy:node_manipulator is missing");
        } else {
            if (entry.column() != -9 || entry.row() != -4 || entry.complexity() != 2
                    || !entry.hasMeta(com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta.HIDDEN)) {
                problems.add("entry is at " + entry.column() + "," + entry.row() + " complexity " + entry.complexity() + " or not hidden");
            }
            List<ResourceLocation> parents = new ArrayList<>();
            entry.parents().forEach(p -> parents.add(p.id()));
            if (parents.size() != 4) {
                problems.add("parents are " + parents);
            }
            if (entry.stages().size() != 3) {
                problems.add(entry.stages().size() + " stages, expected 3");
            } else {
                if (entry.stages().get(1).recipes().size() != 2) {
                    problems.add("stage 1 lists " + entry.stages().get(1).recipes().size() + " recipes");
                }
                var construct = entry.stages().get(2).construct().orElse(null);
                if (construct == null) {
                    problems.add("stage 2 has no construct");
                } else if (construct.cost().entries().size() != 6 || construct.cost().totalAmount() != 600) {
                    problems.add("construct cost is " + construct.cost().totalAmount() + " over " + construct.cost().entries().size() + " aspects");
                }
            }
        }
        if (!new ItemStack(GItems.NODE_MANIPULATOR.get()).is(GItems.NODE_MANIPULATOR.get()) || !new ItemStack(GItems.RANDOMIZATION_FOCUS.get()).is(
                GItems.RANDOMIZATION_FOCUS.get())) {
            problems.add("items");
        }
        // the focus only sets on a manipulator, and breaks with it
        TestSupport.done(helper, problems);
    }

    /** The focus survives only on a manipulator and drops itself when it goes; the pillar parts drop the pedestal and the stone. */
    @GameTest(batch = BATCH, template = "empty")
    public static void focus_needs_a_manipulator_and_pillars_drop_their_stand_ins(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedRig(helper);
        ServerLevel level = rig.level;
        BlockPos lone = at(helper, 1, 2, 1);
        level.setBlock(lone.below(), Blocks.STONE.defaultBlockState(), 3);
        if (GBlocks.RANDOMIZATION_FOCUS.get().defaultBlockState().canSurvive(level, lone)) {
            problems.add("the focus can stand on stone");
        }
        if (!GBlocks.RANDOMIZATION_FOCUS.get().defaultBlockState().canSurvive(level, ManipulatorPattern.focus(rig.m))) {
            problems.add("the focus cannot stand on the manipulator");
        }
        List<ItemStack> bottom = Block.getDrops(level.getBlockState(ManipulatorPattern.pillar(rig.m, 0)), level, ManipulatorPattern.pillar(rig.m, 0), null,
                null, new ItemStack(Items.IRON_PICKAXE));
        List<ItemStack> top = Block.getDrops(level.getBlockState(ManipulatorPattern.pillarTop(rig.m, 0)), level, ManipulatorPattern.pillarTop(rig.m, 0), null,
                null, new ItemStack(Items.IRON_PICKAXE));
        if (bottom.size() != 1 || !bottom.get(0).is(TTItems.PEDESTAL_ANCIENT.get()) || top.size() != 1 || !top.get(0).is(TTItems.STONE_ANCIENT.get())) {
            problems.add("pillar drops are " + bottom + " and " + top + ", expected an ancient pedestal and an ancient stone");
        }
        TestSupport.done(helper, problems);
    }
}
