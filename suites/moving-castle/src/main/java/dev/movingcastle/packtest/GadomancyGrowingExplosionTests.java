package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.taint.flux.BlockFluxGas;
import com.leclowndu93150.thaumaturge.content.taint.flux.FluxGooFluid;
import com.leclowndu93150.thaumaturge.content.warding.WardHandler;
import dev.movingcastle.gadomancy.emitter.EnervationEmitterBlock;
import dev.movingcastle.gadomancy.growing.GrowingState;
import dev.movingcastle.gadomancy.growing.VortexExplosion;
import dev.movingcastle.gadomancy.registry.GBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G4-3: the vortex explosion, each test alone in its batch (a real burst breaks blocks and hurts entities round it; the batches run one after the other).
 * {@code gadomancy_grow_boom_a}: the phases and the end, with a counting burst. {@code gadomancy_grow_boom_b}: the block removal (wards, hardness, node
 * blocks) and the real bursts inside an Enervation field.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyGrowingExplosionTests {
    private GadomancyGrowingExplosionTests() {
    }

    private record Burst(boolean biome, int chance) {
    }

    /**
     * Driven by hand: 200 ticks of phase 0 hurt a golem within 6 (4 magic damage, 1 in 16 per tick), the burst at its end, phase 1 with its bursts at ticks 200 and
     * 300 and the last one at its end (taint biome, 1 in 3); the end removes a quarter of the base aspects and halves the rest and the stock; the node survives.
     */
    @GameTest(batch = "gadomancy_grow_boom_a", template = "empty", timeoutTicks = 200)
    public static void explosion_phases_and_end(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = GadomancyGrowingTests.at(helper, 5, 3, 5);
        GrowingState s = new GrowingState();
        BlockEntityNode node = GadomancyGrowingTests.growing(level, pos, s,
                GadomancyGrowingTests.list(level, TTAspects.AER, 10, TTAspects.IGNIS, 7, TTAspects.AQUA, 1, TTAspects.TERRA, 6),
                GadomancyGrowingTests.list(level, TTAspects.AER, 10, TTAspects.IGNIS, 7, TTAspects.AQUA, 2, TTAspects.TERRA, 6));
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        golem.setPos(GadomancyGrowingTests.centre(pos).add(3, -1, 0));
        golem.setNoAi(true);
        level.addFreshEntity(golem);
        float health = golem.getHealth();
        List<Burst> bursts = new ArrayList<>();
        VortexExplosion explosion = new VortexExplosion((l, p, biome, chance) -> bursts.add(new Burst(biome, chance)));
        int updates = 0;
        int phaseOneStart = -1;
        float healthAfterPhase0 = health;
        while (!explosion.isFinished() && updates < 1000) {
            explosion.update(level, pos, node);
            updates++;
            if (phaseOneStart < 0 && explosion.phase() == 1) {
                phaseOneStart = updates;
                healthAfterPhase0 = golem.getHealth();
            }
        }
        if (updates < 600 || updates > 604) {
            problems.add("the explosion ran " + updates + " updates, expected about 602 (200 + 400 ticks, 30 s)");
        }
        if (phaseOneStart != 201) {
            problems.add("phase 1 began at update " + phaseOneStart + ", expected 201");
        }
        if (bursts.size() != 4 || !bursts.get(0).equals(new Burst(false, 1)) || !bursts.get(1).equals(new Burst(false, 1)) || !bursts.get(2).equals(new Burst(false, 1))
                || !bursts.get(3).equals(new Burst(true, 3))) {
            problems.add("bursts " + bursts + ", expected three plain ones and a final taint-biome one with chance 3");
        }
        if (healthAfterPhase0 >= health) {
            problems.add("phase 0 hurt nothing in 200 ticks (a golem within 6 should take about twelve hits of 4)");
        }
        if (!(level.getBlockEntity(pos) instanceof BlockEntityNode) || level.getBlockEntity(pos) != node) {
            problems.add("the node did not survive the explosion");
        }
        // the end: every base amount is gone or half (rounded up: amount - amount / 2); the stock halves the same way
        int[][] before = {{10, 10}, {7, 7}, {2, 1}, {6, 6}}; // base, stock
        var keys = List.of(TTAspects.AER, TTAspects.IGNIS, TTAspects.AQUA, TTAspects.TERRA);
        for (int i = 0; i < keys.size(); i++) {
            int base = GadomancyGrowingTests.baseOf(node, level, keys.get(i));
            int stock = GadomancyGrowingTests.stockOf(node, level, keys.get(i));
            int wantBase = before[i][0] - before[i][0] / 2;
            int wantStock = before[i][1] - before[i][1] / 2;
            if (base != 0 && base != wantBase) {
                problems.add(keys.get(i).location().getPath() + " base " + base + ", expected " + wantBase + " or gone");
            }
            if (base == 0 && stock != 0) {
                problems.add(keys.get(i).location().getPath() + " vanished from the base but kept stock " + stock);
            }
            if (base != 0 && stock != Math.min(wantStock, base)) {
                problems.add(keys.get(i).location().getPath() + " stock " + stock + ", expected " + Math.min(wantStock, base));
            }
        }
        golem.discard();
        for (int dx = -9; dx <= 9; dx++) {
            for (int dz = -9; dz <= 9; dz++) {
                for (int dy = -9; dy <= 9; dy++) {
                    // nothing real was blasted, but phase 1 removes blocks: leave the arena as the next test finds it (air)
                    BlockPos p = pos.offset(dx, dy, dz);
                    if (!p.equals(pos) && !level.getBlockState(p).isAir() && level.getBlockState(p).getDestroySpeed(level, p) >= 0.0F
                            && level.getBlockState(p).getBlock() != Blocks.STRUCTURE_BLOCK) {
                        level.removeBlock(p, false);
                    }
                }
            }
        }
        level.removeBlock(pos, false);
        TestSupport.done(helper, problems);
    }

    /**
     * The block removal (phase 1 alone): hard blocks (obsidian) and soft ones go, a warded block, bedrock, a hardness-0 torch and the node's own block stay; and the
     * real bursts inside an Enervation field break no block (and place flux goo below and flux gas above the node), where the same burst outside breaks blocks.
     */
    @GameTest(batch = "gadomancy_grow_boom_b", template = "empty", timeoutTicks = 200)
    public static void removal_spares_wards_and_the_field_stops_the_bursts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos emitter = GadomancyGrowingTests.at(helper, 5, 2, 5);
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                level.setBlock(emitter.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        level.setBlock(emitter, GBlocks.ENERVATION_EMITTER.get().defaultBlockState().setValue(EnervationEmitterBlock.RANGE, 5), 3);
        BlockPos pos = emitter.above(3);
        BlockEntityNode node = GadomancyGrowingTests.putNode(level, pos, NodeType.NORMAL,
                GadomancyGrowingTests.list(level, TTAspects.AER, 4), GadomancyGrowingTests.list(level, TTAspects.AER, 4));
        GrowingState s = new GrowingState();
        node.setData(dev.movingcastle.gadomancy.registry.GAttachments.GROWING.get(), s);
        helper.runAfterDelay(2, () -> {   // the emitter registers its zone when its block entity loads
            BlockPos obsidian = pos.east();
            BlockPos warded = pos.west();
            BlockPos bedrock = pos.above();
            BlockPos torch = pos.south();
            // the real bursts inside the field: no block breaks. (The node's own block is taken away for these: its blast resistance of 3,600,000 stops
            // every ray of an explosion centred on it, so a burst at a standing node breaks no block at all, field or not.)
            level.removeBlock(pos, false);
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos p = pos.offset(dx, dy, dz);
                        if (!p.equals(pos)) {
                            level.setBlock(p, Blocks.DIRT.defaultBlockState(), 3);
                        }
                    }
                }
            }
            // flux left in the shared world by earlier tests (outside their structure boxes, so not cleared; host flux gas rises) would be counted as this
            // burst's: clear the box first, so the counts and the below/above check see only what this burst placed (the 2026-11-28 flake)
            clearFlux(level, pos, null);
            int dirtBefore = dirtIn(level, pos);
            VortexExplosion.taintplosion(level, pos, false, 1);
            int dirtAfter = dirtIn(level, pos);
            if (dirtAfter != dirtBefore) {
                problems.add("a burst inside the field broke " + (dirtBefore - dirtAfter) + " of " + dirtBefore + " dirt blocks");
            }
            int[] flux = clearFlux(level, pos, problems);
            if (flux[0] + flux[1] == 0) {
                problems.add("the burst placed no flux goo or gas");
            }
            // the same burst with the field off breaks blocks
            level.setBlock(emitter, GBlocks.ENERVATION_EMITTER.get().defaultBlockState().setValue(EnervationEmitterBlock.RANGE, 0), 3);
            dirtBefore = dirtIn(level, pos);
            VortexExplosion.taintplosion(level, pos, false, 1);
            if (dirtIn(level, pos) >= dirtBefore) {
                problems.add("a burst with the field off broke nothing (dirt " + dirtBefore + " -> " + dirtIn(level, pos) + ", emitter " + level.getBlockState(emitter) + ")");
            }
            clearFlux(level, pos, problems);
            // the removal (phase 1 alone): the field does not stop it
            BlockEntityNode back = GadomancyGrowingTests.putNode(level, pos, NodeType.NORMAL,
                    GadomancyGrowingTests.list(level, TTAspects.AER, 4), GadomancyGrowingTests.list(level, TTAspects.AER, 4));
            back.setData(dev.movingcastle.gadomancy.registry.GAttachments.GROWING.get(), s);
            level.setBlock(emitter, GBlocks.ENERVATION_EMITTER.get().defaultBlockState().setValue(EnervationEmitterBlock.RANGE, 5), 3);
            BlockPos dirt = pos.north();
            BlockPos soil = pos.below();
            level.setBlock(obsidian, Blocks.OBSIDIAN.defaultBlockState(), 3);
            level.setBlock(warded, Blocks.STONE_BRICKS.defaultBlockState(), 3);
            level.setBlock(bedrock, Blocks.BEDROCK.defaultBlockState(), 3);
            level.setBlock(torch, Blocks.SLIME_BLOCK.defaultBlockState(), 3);
            level.setBlock(dirt, Blocks.DIRT.defaultBlockState(), 3);
            level.setBlock(soil, Blocks.COBBLESTONE.defaultBlockState(), 3);
            if (!WardHandler.ward(level, warded, UUID.randomUUID())) {
                problems.add("could not ward the test block");
            }
            VortexExplosion removal = VortexExplosion.startingAtPhase1((l, p, biome, chance) -> {
            });
            for (int i = 0; i < 405 && !removal.isFinished(); i++) {
                removal.update(level, pos, back);
            }
            if (!level.getBlockState(obsidian).isAir() || !level.getBlockState(dirt).isAir() || !level.getBlockState(soil).isAir()) {
                problems.add("the removal left obsidian " + level.getBlockState(obsidian).getBlock() + ", dirt " + level.getBlockState(dirt).getBlock() + ", cobblestone "
                        + level.getBlockState(soil).getBlock());
            }
            if (level.getBlockState(warded).getBlock() != Blocks.STONE_BRICKS) {
                problems.add("the warded block was removed");
            }
            if (level.getBlockState(bedrock).getBlock() != Blocks.BEDROCK) {
                problems.add("bedrock was removed");
            }
            if (level.getBlockState(torch).getBlock() != Blocks.SLIME_BLOCK) {
                problems.add("a hardness-0 block was removed (the original's test needs hardness above 0)");
            }
            if (level.getBlockEntity(pos) != back) {
                problems.add("the node's own block was removed");
            }
            WardHandler.unward(level, warded, WardHandler.owner(level, warded) == null ? UUID.randomUUID() : WardHandler.owner(level, warded));
            TestSupport.scrubTaint(level, pos, 12);
            TestSupport.done(helper, problems);
        });
    }

    /**
     * Removes every flux goo and gas block within 9 of the node; returns the counts {goo, gas} (goo must lie below the node, gas at or above it: checked
     * when {@code problems} is given, skipped for the clean-up before a burst).
     */
    private static int[] clearFlux(ServerLevel level, BlockPos pos, List<String> problems) {
        int goo = 0;
        int gas = 0;
        for (int dx = -9; dx <= 9; dx++) {
            for (int dy = -9; dy <= 9; dy++) {
                for (int dz = -9; dz <= 9; dz++) {
                    BlockPos p = pos.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(p);
                    if (state.getBlock() instanceof BlockFluxGas) {
                        gas++;
                        if (dy < 0 && problems != null) {
                            problems.add("flux gas below the node");
                        }
                        level.removeBlock(p, false);
                    } else if (state.getBlock() == FluxGooFluid.gooBlockState(8).getBlock()) {
                        goo++;
                        if (dy >= 0 && problems != null) {
                            problems.add("flux goo at or above the node");
                        }
                        level.removeBlock(p, false);
                    }
                }
            }
        }
        return new int[] {goo, gas};
    }

    private static int dirtIn(ServerLevel level, BlockPos centre) {
        int n = 0;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (level.getBlockState(centre.offset(dx, dy, dz)).is(Blocks.DIRT)) {
                        n++;
                    }
                }
            }
        }
        return n;
    }
}
