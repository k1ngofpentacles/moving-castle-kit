package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.aura.node.NodeData;
import com.leclowndu93150.thaumaturge.content.entity.WispEntity;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import dev.movingcastle.thaumicbases.block.LinkerWand;
import dev.movingcastle.thaumicbases.block.TBLinkerBlock;
import dev.movingcastle.thaumicbases.block.entity.AbstractLinkerBlockEntity;
import dev.movingcastle.thaumicbases.block.entity.AuraLinkerBlockEntity;
import dev.movingcastle.thaumicbases.block.entity.NodeLinkerBlockEntity;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import dev.movingcastle.thaumicbases.registry.TBDataComponents;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B11 part B: the Node Linking Device and the Aura Linking Device. The transfer is stepped by hand ({@code linkTick}) inside one test step with
 * {@code instability} set to 0 first, so a step is deterministic (the check never rolls at 0). Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB11bTests {
    private BasesB11bTests() {
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static void clean(ServerLevel level, BlockPos pos) {
        for (int dy = -1; dy <= 3; dy++) {
            level.setBlock(pos.offset(0, dy, 0), Blocks.AIR.defaultBlockState(), 18);
        }
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(pos).inflate(7), x -> !(x instanceof net.minecraft.world.entity.player.Player))) {
            e.discard();
        }
    }

    private static Holder<IAspect> asp(ServerLevel level, net.minecraft.resources.ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    private static AspectList list(ServerLevel level, int aer, int ignis) {
        AspectList l = AspectList.EMPTY;
        if (aer > 0) {
            l = l.add(asp(level, TTAspects.AER), aer);
        }
        if (ignis > 0) {
            l = l.add(asp(level, TTAspects.IGNIS), ignis);
        }
        return l;
    }

    private static BlockEntityNode node(ServerLevel level, BlockPos nodePos) {
        return (BlockEntityNode) level.getBlockEntity(nodePos);
    }

    /** A node at {@code nodePos} and a node linker above it. */
    private static NodeLinkerBlockEntity nodeLinker(ServerLevel level, BlockPos nodePos, AspectList stock, AspectList base) {
        clean(level, nodePos);
        level.setBlock(nodePos, TTBlocks.NODE.get().defaultBlockState(), 3);
        node(level, nodePos).applyNodeData(new NodeData(NodeType.NORMAL, Optional.empty(), stock, base));
        level.setBlock(nodePos.above(), TBBlocks.NODE_LINKER.get().defaultBlockState(), 3);
        return (NodeLinkerBlockEntity) level.getBlockEntity(nodePos.above());
    }

    private static AuraLinkerBlockEntity auraLinker(ServerLevel level, BlockPos pos) {
        clean(level, pos);
        level.setBlock(pos, TBBlocks.AURA_LINKER.get().defaultBlockState(), 3);
        return (AuraLinkerBlockEntity) level.getBlockEntity(pos);
    }

    /** Link flow: first click stores the receiver on the wand, the second makes the link and clears it; a wrong second click does nothing. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_linker_link_flow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b11l");
        BlockPos a = helper.absolutePos(new BlockPos(2, 151, 2));
        BlockPos b = a.offset(4, 0, 0);
        NodeLinkerBlockEntity receiver = nodeLinker(level, a, list(level, 3, 0), list(level, 5, 0));
        NodeLinkerBlockEntity transmitter = nodeLinker(level, b, list(level, 3, 0), list(level, 5, 0));
        ItemStack wand = TestSupport.fullWand();
        expect(problems, !LinkerWand.click(level, receiver.getBlockPos(), wand, player), "the first click made a link");
        expect(problems, wand.get(TBDataComponents.LINK_PENDING.get()) != null && wand.get(TBDataComponents.LINK_PENDING.get()).pos().equals(receiver.getBlockPos()),
                "the first click did not store the receiver on the wand");
        expect(problems, receiver.getLink() == null, "the receiver has a link after one click");
        // a second click on a device of another kind does nothing (and keeps the stored position)
        level.setBlock(b.above(3), TBBlocks.AURA_LINKER.get().defaultBlockState(), 3);
        expect(problems, !LinkerWand.click(level, b.above(3), wand, player) && receiver.getLink() == null && wand.get(TBDataComponents.LINK_PENDING.get()) != null,
                "a click on another kind of device linked or cleared the wand");
        level.setBlock(b.above(3), Blocks.AIR.defaultBlockState(), 3);
        expect(problems, LinkerWand.click(level, transmitter.getBlockPos(), wand, player), "the second click made no link");
        // D3 fix: a stored receiver that is gone restarts the link at the clicked device (the original left the wand stuck)
        ItemStack stale = TestSupport.fullWand();
        stale.set(TBDataComponents.LINK_PENDING.get(), net.minecraft.core.GlobalPos.of(level.dimension(), a.offset(0, 6, 0)));
        expect(problems, !LinkerWand.click(level, transmitter.getBlockPos(), stale, player)
                && transmitter.getBlockPos().equals(stale.get(TBDataComponents.LINK_PENDING.get()).pos()), "a stale stored receiver did not restart the link");
        expect(problems, b.above().equals(receiver.getLink()), "the receiver's link is " + receiver.getLink() + ", expected " + b.above());
        expect(problems, wand.get(TBDataComponents.LINK_PENDING.get()) == null, "the wand still holds the pending receiver");
        expect(problems, level.getBlockState(a.above()).getValue(TBLinkerBlock.LINKED) && !level.getBlockState(b.above()).getValue(TBLinkerBlock.LINKED),
                "the linked state is wrong (receiver true, transmitter false)");
        expect(problems, receiver.linkValid(level), "the link is not valid");
        // dropped when the transmitter is itself linked
        transmitter.setLink(receiver.getBlockPos());
        receiver.linkTick(level);
        expect(problems, receiver.getLink() == null && !level.getBlockState(a.above()).getValue(TBLinkerBlock.LINKED), "a link to a linked transmitter was kept");
        transmitter.setLink(null);
        // dropped when the transmitter is gone
        receiver.setLink(transmitter.getBlockPos());
        level.setBlock(b.above(), Blocks.AIR.defaultBlockState(), 3);
        receiver.linkTick(level);
        expect(problems, receiver.getLink() == null, "a link to a missing transmitter was kept");
        clean(level, a);
        clean(level, b);
        TestSupport.done(helper, problems);
    }

    /** K1: stock steps first (the receiver's stock is capped at its base), then capacity steps, then the transmitter node fades. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_linker_order_cap_fade(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos a = helper.absolutePos(new BlockPos(2, 151, 2));
        BlockPos b = a.offset(4, 0, 0);
        // transmitter: stock aer 3, base aer 5 + ignis 2 (7); receiver: stock aer 4 of base aer 5
        NodeLinkerBlockEntity receiver = nodeLinker(level, a, list(level, 4, 0), list(level, 5, 0));
        NodeLinkerBlockEntity transmitter = nodeLinker(level, b, list(level, 3, 0), list(level, 5, 2));
        receiver.setLink(transmitter.getBlockPos());
        Holder<IAspect> aer = asp(level, TTAspects.AER);
        for (int i = 1; i <= 3; i++) {
            receiver.instability = 0;
            receiver.linkTick(level);
            expect(problems, node(level, b).getAspects().totalAmount() == 3 - i, "stock step " + i + ": transmitter stock is " + node(level, b).getAspects().totalAmount());
            expect(problems, node(level, b).getAspectsBase().totalAmount() == 7, "stock step " + i + ": the base changed to " + node(level, b).getAspectsBase().totalAmount());
        }
        expect(problems, node(level, a).getAspects().amountOf(aer) == 5, "receiver stock after three stock steps is " + node(level, a).getAspects().amountOf(aer)
                + ", expected 5 (the base; the original let it pass by one)");
        int baseGain = 0;
        int stockBefore = node(level, a).getAspects().totalAmount();
        int baseBefore = node(level, a).getAspectsBase().totalAmount();
        for (int i = 1; i <= 7; i++) {
            receiver.instability = 0;
            receiver.linkTick(level);
            expect(problems, node(level, b).getAspectsBase().totalAmount() == 7 - i, "capacity step " + i + ": transmitter base is " + node(level, b).getAspectsBase().totalAmount());
        }
        baseGain = node(level, a).getAspectsBase().totalAmount() - baseBefore;
        int stockGain = node(level, a).getAspects().totalAmount() - stockBefore;
        expect(problems, baseGain >= 0 && baseGain <= 7 && baseGain == stockGain, "receiver gained base " + baseGain + " and stock " + stockGain + " over 7 capacity steps");
        expect(problems, level.getBlockState(b).is(TTBlocks.NODE.get()), "the transmitter node faded before its base was empty");
        receiver.instability = 0;
        receiver.linkTick(level);
        expect(problems, !level.getBlockState(b).is(TTBlocks.NODE.get()), "the transmitter node did not fade away with no stock and no base");
        expect(problems, level.getBlockState(a).is(TTBlocks.NODE.get()), "the receiver node was harmed");
        clean(level, a);
        clean(level, b);
        TestSupport.done(helper, problems);
    }

    /** Instability 0 (and below) never crashes or fires; the effects each work and cost; the receiver is never harmed. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_linker_instability(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b11i");
        BlockPos a = helper.absolutePos(new BlockPos(2, 151, 2));
        BlockPos b = a.offset(6, 0, 0);
        NodeLinkerBlockEntity receiver = nodeLinker(level, a, list(level, 4, 2), list(level, 6, 3));
        NodeLinkerBlockEntity transmitter = nodeLinker(level, b, list(level, 40, 30), list(level, 50, 40));
        receiver.setLink(transmitter.getBlockPos());
        int passes = 0;
        for (int i = 0; i < 3000; i++) {
            receiver.instability = i % 2 == 0 ? 0 : -(i % 7);
            if (receiver.instabilityCheck(level)) {
                passes++;
            }
        }
        expect(problems, passes == 3000, "the check failed at instability 0 or below: " + passes + "/3000 passed");
        // the receiver is never harmed: many checks at 40 (wisp, zap, flux; no harm or explosion below 45)
        AspectList recStock = node(level, a).getAspects();
        AspectList recBase = node(level, a).getAspectsBase();
        int failed = 0;
        for (int i = 0; i < 300; i++) {
            receiver.instability = 40;
            if (!receiver.instabilityCheck(level)) {
                failed++;
            }
        }
        expect(problems, failed > 0, "no effect fired in 300 checks at instability 40");
        expect(problems, level.getBlockState(a).is(TTBlocks.NODE.get()) && node(level, a).getAspects().equals(recStock) && node(level, a).getAspectsBase().equals(recBase),
                "the receiver node was changed by the effects");
        // each effect, directly (the player stands between the two devices, in range of both)
        player.setPos(a.getX() + 3.5, a.getY() + 1.0, a.getZ() + 0.5);
        level.addFreshEntity(player);   // a fake player is not in the level's entity lookup until it is added
        for (Entity e : level.getEntitiesOfClass(WispEntity.class, new AABB(a).inflate(12))) {
            e.discard();
        }
        expect(problems, receiver.wisp(level) == 9 && !level.getEntitiesOfClass(WispEntity.class, new AABB(a).inflate(12)).isEmpty(), "wisp: no wisp or wrong cost");
        player.setHealth(20.0F);
        int zapCost = receiver.zap(level);
        expect(problems, zapCost == 5, "zap: cost " + zapCost + ", expected 5 (player in the level: " + level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, new AABB(a).inflate(12)).size() + ")");
        int before = node(level, b).getAspects().totalAmount() + node(level, b).getAspectsBase().totalAmount();
        int cost = receiver.harmTransmitter(level);
        int after = node(level, b).getAspects().totalAmount() + node(level, b).getAspectsBase().totalAmount();
        expect(problems, (cost == 25 || cost == 6) && after < before, "harm: cost " + cost + ", total " + before + " to " + after);
        int c1 = receiver.fluxNode(level);
        int c2 = receiver.fluxTransmission(level);
        expect(problems, c1 == 5 && c2 == 3, "flux costs " + c1 + ", " + c2);
        // K4: flux never replaces a solid block, but fills air
        BlockPos solid = a.offset(0, 8, 0);
        level.setBlock(solid, Blocks.CHEST.defaultBlockState(), 3);
        expect(problems, !NodeLinkerBlockEntity.placeFlux(level, solid, TTBlocks.FLUX_GOO.get().defaultBlockState()) && level.getBlockState(solid).is(Blocks.CHEST),
                "K4: flux goo replaced a chest");
        expect(problems, NodeLinkerBlockEntity.placeFlux(level, solid.above(), TTBlocks.FLUX_GAS.get().defaultBlockState()), "K4: flux gas not placed in air");
        level.setBlock(solid, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(solid.above(), Blocks.AIR.defaultBlockState(), 3);
        receiver.instability = 12;
        expect(problems, receiver.explodeTransmitter(level) == 12 && !level.getBlockState(b).is(TTBlocks.NODE.get()), "explosion: node still there or wrong cost");
        player.discard();
        clean(level, a);
        clean(level, b);
        TestSupport.done(helper, problems);
    }

    /** A free chunk-pair vis setup: source chunk holds vis, receiver chunk is emptied. Returns false when the chunks are not loaded. */
    private static boolean seed(ServerLevel level, BlockPos receiver, BlockPos source, float sourceVis) {
        if (!level.isLoaded(receiver) || !level.isLoaded(source)) {
            return false;
        }
        AuraHelper.drainVis(level, source, 100000.0F, false);
        AuraHelper.drainVis(level, receiver, 100000.0F, false);
        AuraHelper.addVis(level, source, sourceVis);
        return true;
    }

    /** The aura device: only different chunks, redstone on either device (or the block below it) stops it, one vis per due wake-up, nothing drained when the receiver is full. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b11_aura_linker(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos base = helper.absolutePos(new BlockPos(2, 151, 2));
        BlockPos recPos = base;
        BlockPos srcPos = base.offset(16, 0, 0);
        if (!seed(level, recPos, srcPos, 30.0F)) {
            problems.add("the two chunks are not loaded");
            TestSupport.done(helper, problems);
            return;
        }
        float src0 = AuraHelper.getVis(level, srcPos);
        expect(problems, src0 >= 5.0F, "the source chunk holds only " + src0 + " vis: nothing to compare");
        AuraLinkerBlockEntity receiver = auraLinker(level, recPos);
        AuraLinkerBlockEntity transmitter = auraLinker(level, srcPos);
        receiver.setLink(srcPos);
        expect(problems, !AuraLinkerBlockEntity.sameChunk(recPos, srcPos), "the test positions share a chunk");
        float rec0 = AuraHelper.getVis(level, recPos);

        // one due wake-up moves one vis
        receiver.instability = 0;
        receiver.linkTick(level);
        expect(problems, Math.abs(AuraHelper.getVis(level, srcPos) - (src0 - 1.0F)) < 0.01F, "source vis " + src0 + " to " + AuraHelper.getVis(level, srcPos) + ", expected -1");
        expect(problems, Math.abs(AuraHelper.getVis(level, recPos) - (rec0 + 1.0F)) < 0.01F, "receiver vis " + rec0 + " to " + AuraHelper.getVis(level, recPos) + ", expected +1");

        // redstone: beside the receiver, then beside the block below the transmitter
        float s1 = AuraHelper.getVis(level, srcPos);
        level.setBlock(recPos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        receiver.instability = 0;
        receiver.linkTick(level);
        expect(problems, AuraHelper.getVis(level, srcPos) == s1, "moved vis with the receiver powered");
        level.setBlock(recPos.east(), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(srcPos.below().east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        receiver.linkTick(level);
        expect(problems, AuraHelper.getVis(level, srcPos) == s1, "moved vis with the block below the transmitter powered");
        level.setBlock(srcPos.below().east(), Blocks.AIR.defaultBlockState(), 3);
        receiver.instability = 0;
        receiver.linkTick(level);
        expect(problems, Math.abs(AuraHelper.getVis(level, srcPos) - (s1 - 1.0F)) < 0.01F, "no transfer again once the power was gone");

        // the wake-up timing: one position in ten is due at this game time
        long time = level.getGameTime();
        int dueY = -1;
        int idleY = -1;
        for (int y = 140; y < 150 && (dueY < 0 || idleY < 0); y++) {
            boolean due = Math.floorMod(time + new BlockPos(recPos.getX(), y, recPos.getZ()).asLong(), 10L) == 0;
            if (due && dueY < 0) {
                dueY = y;
            }
            if (!due && idleY < 0) {
                idleY = y;
            }
        }
        for (int[] yy : new int[][] {{idleY, 0}, {dueY, 1}}) {
            BlockPos at = new BlockPos(recPos.getX(), yy[0], recPos.getZ());
            BlockPos from = new BlockPos(srcPos.getX(), yy[0], srcPos.getZ());
            clean(level, at);
            clean(level, from);
            level.setBlock(at, TBBlocks.AURA_LINKER.get().defaultBlockState(), 3);
            level.setBlock(from, TBBlocks.AURA_LINKER.get().defaultBlockState(), 3);
            AuraLinkerBlockEntity r = (AuraLinkerBlockEntity) level.getBlockEntity(at);
            r.setLink(from);
            r.instability = 0;
            float before = AuraHelper.getVis(level, srcPos);
            AbstractLinkerBlockEntity.serverTick(level, at, level.getBlockState(at), r);
            float moved = before - AuraHelper.getVis(level, srcPos);
            expect(problems, Math.abs(moved - yy[1]) < 0.01F, (yy[1] == 1 ? "due" : "idle") + " wake-up moved " + moved + " vis, expected " + yy[1]);
            clean(level, at);
            clean(level, from);
        }

        // a full receiver chunk: nothing is drained
        AuraHelper.addVis(level, recPos, AuraHelper.capacityRemaining(level, recPos) + 5.0F);
        expect(problems, !AuraHelper.canAcceptVis(level, recPos, 1.0F), "could not fill the receiver chunk: nothing to compare");
        float s2 = AuraHelper.getVis(level, srcPos);
        receiver.instability = 0;
        receiver.linkTick(level);
        expect(problems, AuraHelper.getVis(level, srcPos) == s2, "drained " + (s2 - AuraHelper.getVis(level, srcPos)) + " vis with a full receiver");

        // the same chunk: nothing moves, red beam
        BlockPos near = recPos.offset((recPos.getX() & 15) < 8 ? 2 : -2, 0, 0);
        AuraHelper.drainVis(level, recPos, 100000.0F, false);
        AuraLinkerBlockEntity neighbour = auraLinker(level, near);
        expect(problems, AuraLinkerBlockEntity.sameChunk(recPos, near), "the neighbour is in another chunk");
        receiver.setLink(near);
        float s3 = AuraHelper.getVis(level, recPos);
        receiver.instability = 0;
        receiver.linkTick(level);
        expect(problems, AuraHelper.getVis(level, recPos) == s3, "vis moved inside one chunk");
        expect(problems, receiver.beamColour(level) == AuraLinkerBlockEntity.RED, "the same-chunk beam is not red");
        receiver.setLink(srcPos);
        expect(problems, receiver.beamColour(level) == AuraLinkerBlockEntity.WHITE, "the different-chunk beam is not white");
        expect(problems, transmitter.getLink() == null, "the transmitter acquired a link");
        clean(level, recPos);
        clean(level, srcPos);
        clean(level, near);
        TestSupport.done(helper, problems);
    }
}
