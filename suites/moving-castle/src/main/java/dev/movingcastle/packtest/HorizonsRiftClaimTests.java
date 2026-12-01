package dev.movingcastle.packtest;

import dev.movingcastle.thaumichorizons.planar.RiftBlockEntity;
import dev.movingcastle.thaumichorizons.planar.RiftConfig;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Launch audit D3: the hungry rift's opening bite respects block-break vetoes and unbreakable blocks, unless the server switch is on. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsRiftClaimTests {
    private static final String BATCH = "horizons_rift_claim";
    /** Positions the test listener vetoes (a claim mod's stand-in); empty outside a test. */
    private static final Set<BlockPos> VETOED = new HashSet<>();
    private static final List<Object> PLAYERS_SEEN = new ArrayList<>();

    static {
        NeoForge.EVENT_BUS.addListener(HorizonsRiftClaimTests::onBreak);
    }

    private HorizonsRiftClaimTests() {
    }

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (VETOED.contains(event.getPos())) {
            PLAYERS_SEEN.add(event.getPlayer());
            event.setCanceled(true);
        }
    }

    /** A rift at the middle of the big template with the 5x5x5 cube around it filled with stone; returns the rift position. */
    private static BlockPos setup(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rift = helper.absolutePos(new BlockPos(7, 5, 7));
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlock(rift.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), 3);
                }
            }
        }
        level.setBlock(rift, THPlanar.PLANAR_VORTEX.get().defaultBlockState(), 3);
        return rift;
    }

    private static boolean is(ServerLevel level, BlockPos p, Block block) {
        return level.getBlockState(p).is(block);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void vetoed_break_is_spared(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos rift = setup(helper);
        BlockPos vetoed = rift.offset(1, 0, 0);
        BlockPos plain = rift.offset(-1, 0, 0);
        boolean wasOn = RiftConfig.unrestrictedEating();
        try {
            RiftConfig.setUnrestrictedEating(false);
            VETOED.add(vetoed);
            PLAYERS_SEEN.clear();
            RiftBlockEntity be = (RiftBlockEntity) level.getBlockEntity(rift);
            int eaten = be.eatDevices(level, rift);
            if (!is(level, vetoed, Blocks.STONE)) {
                problems.add("the vetoed block was eaten");
            }
            if (!level.getBlockState(plain).isAir()) {
                problems.add("a neighbour that was not vetoed survived (baseline: the rift must still eat), eaten=" + eaten);
            }
            if (eaten < 100) {
                problems.add("expected most of the 124-block cube eaten, got " + eaten);
            }
            if (PLAYERS_SEEN.isEmpty()) {
                problems.add("the break event never reached the listener");
            }
            for (Object o : PLAYERS_SEEN) {
                if (!(o instanceof FakePlayer)) {
                    problems.add("the break event's player was not a FakePlayer: " + o);
                }
            }
        } catch (RuntimeException e) {
            problems.add("config switch not usable in GameTest: " + e);
        } finally {
            VETOED.clear();
            try {
                RiftConfig.setUnrestrictedEating(wasOn);
            } catch (RuntimeException ignored) {
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void bedrock_is_spared(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos rift = setup(helper);
        BlockPos bedrock = rift.offset(0, 1, 0);
        level.setBlock(bedrock, Blocks.BEDROCK.defaultBlockState(), 3);
        boolean wasOn = RiftConfig.unrestrictedEating();
        try {
            RiftConfig.setUnrestrictedEating(false);
            RiftBlockEntity be = (RiftBlockEntity) level.getBlockEntity(rift);
            be.eatDevices(level, rift);
            if (!is(level, bedrock, Blocks.BEDROCK)) {
                problems.add("bedrock was eaten with the switch off");
            }
            if (!level.getBlockState(rift.offset(0, -1, 0)).isAir()) {
                problems.add("stone beside the bedrock was not eaten (baseline)");
            }
        } catch (RuntimeException e) {
            problems.add("config switch not usable in GameTest: " + e);
        } finally {
            try {
                RiftConfig.setUnrestrictedEating(wasOn);
            } catch (RuntimeException ignored) {
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void switch_restores_original_eating(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos rift = setup(helper);
        BlockPos bedrock = rift.offset(0, 1, 0);
        BlockPos vetoed = rift.offset(1, 0, 0);
        level.setBlock(bedrock, Blocks.BEDROCK.defaultBlockState(), 3);
        boolean wasOn = RiftConfig.unrestrictedEating();
        try {
            RiftConfig.setUnrestrictedEating(true);
            if (!RiftConfig.unrestrictedEating()) {
                problems.add("the switch did not read back as true after set(true)");
            }
            VETOED.add(vetoed);
            PLAYERS_SEEN.clear();
            RiftBlockEntity be = (RiftBlockEntity) level.getBlockEntity(rift);
            be.eatDevices(level, rift);
            if (!level.getBlockState(bedrock).isAir()) {
                problems.add("bedrock survived with the switch on");
            }
            if (!level.getBlockState(vetoed).isAir()) {
                problems.add("the vetoed block survived with the switch on");
            }
            if (!PLAYERS_SEEN.isEmpty()) {
                problems.add("a break event was posted with the switch on");
            }
        } catch (RuntimeException e) {
            problems.add("config switch not usable in GameTest: " + e);
        } finally {
            VETOED.clear();
            try {
                RiftConfig.setUnrestrictedEating(wasOn);
            } catch (RuntimeException ignored) {
            }
        }
        TestSupport.done(helper, problems);
    }
}
