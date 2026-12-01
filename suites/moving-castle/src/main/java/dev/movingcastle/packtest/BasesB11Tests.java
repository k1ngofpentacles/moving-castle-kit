package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.nodes.NodeModifier;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.aura.node.NodeData;
import com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import dev.movingcastle.thaumicbases.block.TBNodeManipulatorBlock;
import dev.movingcastle.thaumicbases.block.entity.NodeManipulatorBlockEntity;
import dev.movingcastle.thaumicbases.node.NodeFocus;
import dev.movingcastle.thaumicbases.registry.TBBlockEntities;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import dev.movingcastle.thaumicbases.registry.TBItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B11 part A: the Node Focus Manipulator and its ten foci. The work is driven by hand ({@link NodeManipulatorBlockEntity#work}, with the ticks to
 * jump ahead), inside one test step so the host node's own tick does not run between the calls. Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB11Tests {
    private static final String NS = "thaumicbases";

    private BasesB11Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static BlockPos spot(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(2, 151, 2));
        ServerLevel level = helper.getLevel();
        for (int dy = -1; dy <= 3; dy++) {
            level.setBlock(pos.offset(0, dy, 0), Blocks.AIR.defaultBlockState(), 18);
        }
        for (EntityAspectOrb orb : level.getEntitiesOfClass(EntityAspectOrb.class, new AABB(pos).inflate(6))) {
            orb.discard();
        }
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(6))) {
            item.discard();
        }
        return pos;
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    private static AspectList list(ServerLevel level, int aer, int ignis) {
        AspectList l = AspectList.EMPTY;
        if (aer > 0) {
            l = l.add(aspect(level, TTAspects.AER), aer);
        }
        if (ignis > 0) {
            l = l.add(aspect(level, TTAspects.IGNIS), ignis);
        }
        return l;
    }

    /** A host node at {@code pos} (stock = base) and a manipulator with {@code focus} above it. */
    private static NodeManipulatorBlockEntity rig(ServerLevel level, BlockPos nodePos, NodeType type, NodeModifier modifier, AspectList stock, AspectList base, NodeFocus focus) {
        level.setBlock(nodePos, TTBlocks.NODE.get().defaultBlockState(), 3);
        ((BlockEntityNode) level.getBlockEntity(nodePos)).applyNodeData(new NodeData(type, Optional.ofNullable(modifier), stock, base));
        level.setBlock(nodePos.above(), TBBlocks.NODE_MANIPULATOR.get().defaultBlockState().setValue(TBNodeManipulatorBlock.FOCUS, focus == null ? 0 : focus.state()), 3);
        return (NodeManipulatorBlockEntity) level.getBlockEntity(nodePos.above());
    }

    private static BlockEntityNode node(ServerLevel level, BlockPos pos) {
        return (BlockEntityNode) level.getBlockEntity(pos);
    }

    private static void clear(ServerLevel level, BlockPos pos) {
        level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 18);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
    }

    /** The five type foci turn a NORMAL node after their time (and not 20 ticks earlier) and refuse any other type; Brightness likewise on a node with no modifier. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_type_foci(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = spot(helper);
        Object[][] table = {{NodeFocus.HUNGER, NodeType.HUNGRY, 6000}, {NodeFocus.INSTABILITY, NodeType.UNSTABLE, 8400}, {NodeFocus.PURITY, NodeType.PURE, 3600},
                {NodeFocus.SINISTER, NodeType.DARK, 7200}, {NodeFocus.TAINT, NodeType.TAINTED, 7200}};
        for (Object[] row : table) {
            NodeFocus focus = (NodeFocus) row[0];
            int time = (int) row[2];
            AspectList stock = list(level, 4, 0);
            var be = rig(level, pos, NodeType.NORMAL, null, stock, stock, focus);
            be.work(level, pos.above(), focus, time - 20);
            expect(problems, node(level, pos).getNodeType() == NodeType.NORMAL, focus + ": changed after " + (time - 20) + " ticks");
            be.work(level, pos.above(), focus, 20);
            expect(problems, node(level, pos).getNodeType() == row[1], focus + ": type is " + node(level, pos).getNodeType() + " after " + time + " ticks, expected " + row[1]);
            expect(problems, be.workTime == 0, focus + ": the counter is " + be.workTime + " after the change");
            // a node that is not NORMAL is refused, and the counter does not move
            be = rig(level, pos, NodeType.DARK, null, stock, stock, focus);
            be.work(level, pos.above(), focus, time * 2);
            expect(problems, node(level, pos).getNodeType() == NodeType.DARK && be.workTime == 0, focus + ": worked on a DARK node");
            clear(level, pos);
        }
        AspectList stock = list(level, 4, 0);
        var be = rig(level, pos, NodeType.NORMAL, null, stock, stock, NodeFocus.BRIGHTNESS);
        be.work(level, pos.above(), NodeFocus.BRIGHTNESS, 23980);
        expect(problems, node(level, pos).getNodeModifier() == null, "Brightness changed early");
        be.work(level, pos.above(), NodeFocus.BRIGHTNESS, 20);
        expect(problems, node(level, pos).getNodeModifier() == NodeModifier.BRIGHT, "Brightness did not brighten after 24000 ticks");
        be = rig(level, pos, NodeType.NORMAL, NodeModifier.PALE, stock, stock, NodeFocus.BRIGHTNESS);
        be.work(level, pos.above(), NodeFocus.BRIGHTNESS, 48000);
        expect(problems, node(level, pos).getNodeModifier() == NodeModifier.PALE, "Brightness worked on a pale node");
        clear(level, pos);
        TestSupport.done(helper, problems);
    }

    /** Stability: the longest applicable time wins; FADING to PALE, PALE to none, then DARK, HUNGRY and UNSTABLE back to NORMAL; nothing to do means no counting. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_stability(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = spot(helper);
        AspectList stock = list(level, 4, 0);
        NodeFocus f = NodeFocus.STABILITY;
        var be = rig(level, pos, NodeType.NORMAL, NodeModifier.FADING, stock, stock, f);
        be.work(level, pos.above(), f, 6000);
        expect(problems, node(level, pos).getNodeModifier() == NodeModifier.PALE, "FADING did not become PALE in 6000 ticks");
        be.work(level, pos.above(), f, 12000);
        expect(problems, node(level, pos).getNodeModifier() == null, "PALE did not clear in 12000 ticks");
        be.work(level, pos.above(), f, 99999);
        expect(problems, be.workTime == 0, "a healthy node made the counter run: " + be.workTime);
        int[] times = {2400, 600, 8400};
        NodeType[] types = {NodeType.DARK, NodeType.HUNGRY, NodeType.UNSTABLE};
        for (int i = 0; i < 3; i++) {
            be = rig(level, pos, types[i], null, stock, stock, f);
            be.work(level, pos.above(), f, times[i] - 20);
            expect(problems, node(level, pos).getNodeType() == types[i], types[i] + " healed early");
            be.work(level, pos.above(), f, 20);
            expect(problems, node(level, pos).getNodeType() == NodeType.NORMAL, types[i] + " is " + node(level, pos).getNodeType() + " after " + times[i] + " ticks");
        }
        // FADING and DARK together wait the shorter DARK time (the original's priority chain) and heal the modifier first
        be = rig(level, pos, NodeType.DARK, NodeModifier.FADING, stock, stock, f);
        be.work(level, pos.above(), f, 2400);
        expect(problems, node(level, pos).getNodeModifier() == NodeModifier.PALE && node(level, pos).getNodeType() == NodeType.DARK,
                "FADING + DARK: modifier " + node(level, pos).getNodeModifier() + ", type " + node(level, pos).getNodeType());
        clear(level, pos);
        TestSupport.done(helper, problems);
    }

    /** Destruction: two 1-point orbs per 20 ticks, each drained from the node; the modifier steps at 1200, 2400, 3600; at 7200 on FADING the node goes, not the manipulator. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_destruction(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = spot(helper);
        NodeFocus f = NodeFocus.DESTRUCTION;
        AspectList stock = list(level, 3, 0);
        var be = rig(level, pos, NodeType.NORMAL, NodeModifier.BRIGHT, stock, stock, f);
        be.work(level, pos.above(), f, 20);
        int left = node(level, pos).getAspects().totalAmount();
        expect(problems, left == 1, "one step left " + left + " points in the node, expected 1 (two orbs drained from 3)");
        long orbs = level.getEntitiesOfClass(EntityAspectOrb.class, new AABB(pos).inflate(4)).size();
        expect(problems, orbs == 2, orbs + " orbs, expected 2");
        be.work(level, pos.above(), f, 20);
        be.work(level, pos.above(), f, 20);
        expect(problems, node(level, pos).getAspects().totalAmount() == 0, "the stock did not run out");
        long orbs2 = level.getEntitiesOfClass(EntityAspectOrb.class, new AABB(pos).inflate(4)).size();
        expect(problems, orbs2 == 3, orbs2 + " orbs after the stock ran out, expected 3 (an empty node gives none)");
        // the steps
        be.workTime = 1200;
        be.work(level, pos.above(), f, 20);
        expect(problems, node(level, pos).getNodeModifier() == null && be.workTime == 0, "BRIGHT did not clear at 1200: " + node(level, pos).getNodeModifier());
        be.workTime = 2400;
        be.work(level, pos.above(), f, 20);
        expect(problems, node(level, pos).getNodeModifier() == NodeModifier.PALE, "no modifier did not become PALE at 2400");
        be.workTime = 3599;
        be.work(level, pos.above(), f, 20);
        expect(problems, node(level, pos).getNodeModifier() == NodeModifier.PALE, "PALE stepped before 3600");
        be.workTime = 3600;
        be.work(level, pos.above(), f, 20);
        expect(problems, node(level, pos).getNodeModifier() == NodeModifier.FADING, "PALE did not become FADING at 3600");
        be.workTime = 7200;
        be.work(level, pos.above(), f, 20);
        expect(problems, !(level.getBlockEntity(pos) instanceof BlockEntityNode), "the FADING node was not removed");
        expect(problems, level.getBlockState(pos.above()).is(TBBlocks.NODE_MANIPULATOR.get()), "the manipulator was removed (the original's bug)");
        clear(level, pos);
        for (EntityAspectOrb orb : level.getEntitiesOfClass(EntityAspectOrb.class, new AABB(pos).inflate(6))) {
            orb.discard();
        }
        TestSupport.done(helper, problems);
    }

    /** Efficiency gives about half of the drained points back. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_efficiency(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = spot(helper);
        NodeFocus f = NodeFocus.EFFICIENCY;
        AspectList stock = list(level, 200, 0);
        var be = rig(level, pos, NodeType.NORMAL, null, stock, stock, f);
        be.work(level, pos.above(), f, 20);   // records the stock
        node(level, pos).drain(aspect(level, TTAspects.AER), 100);
        be.work(level, pos.above(), f, 20);
        int now = node(level, pos).getAspects().amountOf(aspect(level, TTAspects.AER));
        int refunded = now - 100;
        expect(problems, refunded >= 30 && refunded <= 70, "refunded " + refunded + " of 100 drained points (about 50 expected)");
        // no drain, no refund
        be.work(level, pos.above(), f, 20);
        expect(problems, node(level, pos).getAspects().amountOf(aspect(level, TTAspects.AER)) == now, "points appeared without a drain");
        clear(level, pos);
        TestSupport.done(helper, problems);
    }

    /** Speed adds four host refills per host refill interval (600, bright 400, pale 900; fading has none), three vis each, one point each. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_speed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = spot(helper);
        NodeFocus f = NodeFocus.SPEED;
        Object[][] table = {{null, 600, 4}, {NodeModifier.BRIGHT, 600, 6}, {NodeModifier.PALE, 900, 4}, {NodeModifier.FADING, 600, 0}};
        for (Object[] row : table) {
            AspectList base = list(level, 100, 0);
            var be = rig(level, pos, NodeType.NORMAL, (NodeModifier) row[0], list(level, 1, 0), base, f);
            AuraHelper.drainVis(level, pos, 100000.0F, false);
            AuraHelper.addVis(level, pos, 200.0F);
            for (int i = 0; i < (int) row[1] / 20; i++) {
                be.work(level, pos.above(), f, 20);
            }
            int gained = node(level, pos).getAspects().amountOf(aspect(level, TTAspects.AER)) - 1;   // one point seeded: the host refills only listed aspects
            expect(problems, gained == (int) row[2], row[0] + ": " + gained + " refills in " + row[1] + " ticks, expected " + row[2]);
            float spent = 200.0F - AuraHelper.getVis(level, pos);
            expect(problems, Math.abs(spent - 3.0F * gained) < 0.1F, row[0] + ": " + spent + " vis spent for " + gained + " points");
            clear(level, pos);
        }
        // an empty aura refills nothing
        AspectList base = list(level, 100, 0);
        var be = rig(level, pos, NodeType.NORMAL, null, list(level, 1, 0), base, f);
        AuraHelper.drainVis(level, pos, 100000.0F, false);
        be.work(level, pos.above(), f, 600);
        expect(problems, node(level, pos).getAspects().totalAmount() == 1, "refilled from an empty aura");
        clear(level, pos);
        TestSupport.done(helper, problems);
    }

    /** Insert, swap (old one dropped, counter kept), eject with an empty hand, drop on break; no ticker without a focus; an energized node is refused. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_focus_slot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = spot(helper);
        AspectList stock = list(level, 4, 0);
        var be = rig(level, pos, NodeType.NORMAL, null, stock, stock, null);
        BlockPos at = pos.above();
        var block = (TBNodeManipulatorBlock) level.getBlockState(at).getBlock();
        expect(problems, block.getTicker(level, level.getBlockState(at), TBBlockEntities.NODE_MANIPULATOR.get()) == null, "a manipulator without a focus has a ticker");
        ServerPlayer player = TestSupport.player(helper, "basesb11");
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
        ItemStack hunger = new ItemStack(TBItems.NODE_FOCI.get(NodeFocus.HUNGER).get());
        level.getBlockState(at).useItemOn(hunger, level, player, InteractionHand.MAIN_HAND, hit);
        expect(problems, level.getBlockState(at).getValue(TBNodeManipulatorBlock.FOCUS) == NodeFocus.HUNGER.state() && hunger.isEmpty(), "the hunger focus was not inserted and consumed");
        expect(problems, block.getTicker(level, level.getBlockState(at), TBBlockEntities.NODE_MANIPULATOR.get()) != null, "a manipulator with a focus has no ticker");
        be = (NodeManipulatorBlockEntity) level.getBlockEntity(at);
        be.workTime = 500;
        ItemStack speed = new ItemStack(TBItems.NODE_FOCI.get(NodeFocus.SPEED).get());
        level.getBlockState(at).useItemOn(speed, level, player, InteractionHand.MAIN_HAND, hit);
        be = (NodeManipulatorBlockEntity) level.getBlockEntity(at);
        expect(problems, level.getBlockState(at).getValue(TBNodeManipulatorBlock.FOCUS) == NodeFocus.SPEED.state(), "the swap did not install the speed focus");
        expect(problems, be.workTime == 500, "the swap lost the counter: " + be.workTime);
        List<ItemEntity> dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(2));
        expect(problems, dropped.size() == 1 && dropped.get(0).getItem().is(TBItems.NODE_FOCI.get(NodeFocus.HUNGER).get()), "the old focus was not dropped: " + dropped);
        dropped.forEach(ItemEntity::discard);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        level.getBlockState(at).useWithoutItem(level, player, hit);
        expect(problems, level.getBlockState(at).getValue(TBNodeManipulatorBlock.FOCUS) == 0, "an empty hand did not eject the focus");
        dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(2));
        expect(problems, dropped.size() == 1 && dropped.get(0).getItem().is(TBItems.NODE_FOCI.get(NodeFocus.SPEED).get()), "the ejected focus is not on the ground");
        dropped.forEach(ItemEntity::discard);
        // another item in hand does nothing
        level.getBlockState(at).useItemOn(new ItemStack(TBItems.NODE_FOCI.get(NodeFocus.TAINT).get()), level, player, InteractionHand.MAIN_HAND, hit);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.STICK));
        level.getBlockState(at).useWithoutItem(level, player, hit);
        expect(problems, level.getBlockState(at).getValue(TBNodeManipulatorBlock.FOCUS) == NodeFocus.TAINT.state(), "a stick in hand ejected the focus");
        level.destroyBlock(at, false);
        dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(2));
        expect(problems, dropped.size() == 1 && dropped.get(0).getItem().is(TBItems.NODE_FOCI.get(NodeFocus.TAINT).get()), "breaking the block did not drop the focus");
        dropped.forEach(ItemEntity::discard);
        // an energized node is refused
        be = rig(level, pos, NodeType.NORMAL, null, stock, stock, NodeFocus.HUNGER);
        node(level, pos).setEnergized(true);
        if (node(level, pos).isEnergized()) {
            be.work(level, at, NodeFocus.HUNGER, 99999);
            expect(problems, node(level, pos).getNodeType() == NodeType.NORMAL && be.workTime == 0, "worked on an energized node");
        } else {
            problems.add("could not energize the node for the test");
        }
        // no node below: nothing
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
        be.work(level, at, NodeFocus.HUNGER, 99999);
        expect(problems, be.workTime == 0, "counted without a node");
        clear(level, pos);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_manipulator_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        List<String> names = new ArrayList<>(List.of("node_manipulator"));
        for (NodeFocus focus : NodeFocus.values()) {
            names.add("node_focus_" + focus.id());
        }
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        for (String name : names) {
            var holder = level.getRecipeManager().byKey(id("infusion/" + name)).orElse(null);
            expect(problems, holder != null && holder.value().getResultItem(level.registryAccess()).is(BuiltInRegistries.ITEM.get(id(name))), "infusion " + name + " is missing or wrong");
            expect(problems, holder != null && holder.value() instanceof ResearchGated g && g.researchGate().map(ResearchGate::entry).filter(id(name)::equals).isPresent(),
                    name + " recipe is not gated on its entry");
            IResearchEntry e = entries.get(id(name));
            expect(problems, e != null && e.stages().get(1).recipes().size() == 1, "research entry " + name + " is missing or has no recipe page");
        }
        IResearchEntry man = entries.get(id("node_manipulator"));
        expect(problems, man != null && man.column() == 0 && man.row() == -25 && man.stages().get(0).warp() == 1, "node_manipulator: cell or warp is wrong");
        int[][] cells = {{2, -28}, {1, -28}, {-1, -28}, {0, -29}, {-2, -28}, {3, -27}, {-3, -27}, {-4, -26}, {4, -26}, {0, -31}};
        for (int i = 0; i < cells.length; i++) {
            IResearchEntry e = entries.get(id("node_focus_" + NodeFocus.values()[i].id()));
            expect(problems, e != null && e.column() == cells[i][0] && e.row() == cells[i][1], NodeFocus.values()[i] + " is at the wrong cell");
        }
        // the warp the items carry
        expect(problems, ((dev.movingcastle.thaumicbases.item.NodeFocusItem) TBItems.NODE_FOCI.get(NodeFocus.DESTRUCTION).get()).warp(ItemStack.EMPTY, null) == 1
                && ((dev.movingcastle.thaumicbases.item.NodeFocusItem) TBItems.NODE_FOCI.get(NodeFocus.TAINT).get()).warp(ItemStack.EMPTY, null) == 2
                && ((dev.movingcastle.thaumicbases.item.NodeFocusItem) TBItems.NODE_FOCI.get(NodeFocus.SPEED).get()).warp(ItemStack.EMPTY, null) == 0, "item warp is wrong");
        TestSupport.done(helper, problems);
    }
}
