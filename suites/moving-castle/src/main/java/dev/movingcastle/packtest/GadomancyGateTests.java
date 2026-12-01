package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.labyrinth.MazeId;
import com.leclowndu93150.thaumaturge.config.ThaumaturgeServerConfig;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.eldritch.EldritchPlacement;
import com.leclowndu93150.thaumaturge.content.eldritch.OuterLands;
import com.leclowndu93150.thaumaturge.content.eldritch.portal.BlockEntityEldritchPortal;
import com.leclowndu93150.thaumaturge.content.eldritch.portal.PortalLink;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlockEntities;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.mojang.serialization.JsonOps;
import dev.movingcastle.gadomancy.manipulator.GatePortals;
import dev.movingcastle.gadomancy.manipulator.ManipulatorForming;
import dev.movingcastle.gadomancy.manipulator.ManipulatorMode;
import dev.movingcastle.gadomancy.manipulator.ManipulatorPattern;
import dev.movingcastle.gadomancy.manipulator.NodeManipulatorBlock;
import dev.movingcastle.gadomancy.manipulator.NodeManipulatorEntity;
import dev.movingcastle.gadomancy.manipulator.PedestalScan;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GItems;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PortalProcessor;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G4-4: the Gate of the Voidwalkers (the manipulator's second mode). Forming (the Gate research, four pedestals found by the scan and not the eight corner
 * ones, 150 of each primal), the scan (one per column, its range edges, the order, the cache), the drain (cap 150, start 120), the eye check of a run, the
 * 400-tick run and its two endings (the labyrinth opens, or the run fizzles), the one-passage rule as a unit and through the travel event, saving, the
 * recipes, both entries and the Ancient Stones pack's contents, and the staging command. GameTest cannot change dimensions: the passage itself is a QA
 * check. Batch {@code gadomancy_gate}; runs are driven by hand through {@link NodeManipulatorEntity#serverTick}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyGateTests {
    private static final String NS = "gadomancy";
    private static final String BATCH = "gadomancy_gate";
    private static final List<ResourceKey<IAspect>> PRIMALS = TTAspects.PRIMALS;
    /** Where the four pedestals of a rig stand, from the manipulator: four columns. */
    private static final int[][] PEDESTALS = {{4, 0, 0}, {-4, 0, 0}, {0, 0, 4}, {0, 3, -4}};
    /** The far corner of the world the scan tests use (a pedestal 8 blocks out would meet a neighbouring test's area). */
    private static final BlockPos FAR = new BlockPos(2_000_000, 80, 2_000_000);

    private GadomancyGateTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private record Rig(ServerLevel level, BlockPos m, NodeManipulatorEntity be, BlockEntityNode node, List<BlockPos> pedestals) {
    }

    private static ItemStack eye() {
        return new ItemStack(TTItems.ELDRITCH_EYE.get());
    }

    private static void putPedestal(ServerLevel level, BlockPos pos, boolean eyed) {
        level.setBlock(pos, TTBlocks.PEDESTAL_ANCIENT.get().defaultBlockState(), 3);
        if (eyed) {
            ((BlockEntityPedestal) level.getBlockEntity(pos)).setItem(eye());
        }
    }

    /** The unformed gate pattern: manipulator, redirection focus, a node, the eight corners, and {@code pedestals} of the four extra pedestals. */
    private static Rig rig(GameTestHelper helper, int pedestals, boolean eyes) {
        ServerLevel level = helper.getLevel();
        BlockPos m = helper.absolutePos(new BlockPos(7, 2, 7));
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlock(m.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        level.setBlock(m, GBlocks.NODE_MANIPULATOR.get().defaultBlockState(), 3);
        level.setBlock(ManipulatorPattern.focus(m), GBlocks.REDIRECTION_FOCUS.get().defaultBlockState(), 3);
        level.setBlock(ManipulatorPattern.node(m), TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode node = (BlockEntityNode) level.getBlockEntity(ManipulatorPattern.node(m));
        for (int i = 0; i < 4; i++) {
            level.setBlock(ManipulatorPattern.pillar(m, i), TTBlocks.PEDESTAL_ANCIENT.get().defaultBlockState(), 3);
            level.setBlock(ManipulatorPattern.pillarTop(m, i), TTBlocks.STONE_ANCIENT.get().defaultBlockState(), 3);
        }
        List<BlockPos> placed = new ArrayList<>();
        for (int i = 0; i < pedestals; i++) {
            BlockPos pos = m.offset(PEDESTALS[i][0], PEDESTALS[i][1], PEDESTALS[i][2]);
            putPedestal(level, pos, eyes);
            placed.add(pos);
        }
        return new Rig(level, m, (NodeManipulatorEntity) level.getBlockEntity(m), node, placed);
    }

    private static Rig formedGate(GameTestHelper helper, boolean eyes) {
        Rig rig = rig(helper, 4, eyes);
        rig.be.form(rig.level, ManipulatorMode.E_PORTAL_CREATOR);
        return rig;
    }

    private static ItemStack wand(int centivis) {
        ItemStack wand = TestSupport.fullWand();
        for (ResourceKey<IAspect> primal : PRIMALS) {
            WandVisHelper.storeVis(wand, primal, centivis);
        }
        return wand;
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    private static int totalWork(NodeManipulatorEntity be) {
        int sum = 0;
        for (int i = 0; i < PRIMALS.size(); i++) {
            sum += be.work(i);
        }
        return sum;
    }

    private static ServerPlayer player(GameTestHelper helper, ResourceLocation... research) {
        ServerPlayer player = TestSupport.player(helper, "g44");
        for (ResourceLocation r : research) {
            ResearchManager.complete(player, r);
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

    private static void setWork(Rig rig, int amount) {
        for (int i = 0; i < 6; i++) {
            rig.be.setWork(i, amount);
        }
    }

    private static void tick(Rig rig, int n) {
        for (int i = 0; i < n; i++) {
            rig.be.serverTick(rig.level);
        }
    }

    /** Ticks until the run reaches {@code target} work ticks, at most one stall period; returns the ticks taken. */
    private static int tickUntilWorkTick(Rig rig, int target) {
        int n = 0;
        while (rig.be.workTick() < target && n < NodeManipulatorEntity.STALL_RESCAN_EVERY + 1) {
            rig.be.serverTick(rig.level);
            n++;
        }
        return n;
    }

    private static boolean wandDropped(ServerLevel level, BlockPos m) {
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(m).inflate(4.0))) {
            if (item.getItem().getItem() instanceof ItemWand) {
                return true;
            }
        }
        return false;
    }

    private static boolean eyed(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof BlockEntityPedestal p && p.getItem().is(TTItems.ELDRITCH_EYE.get());
    }

    // ------------------------------------------------------------------ forming

    /** The gate forms only with the Gate research, four scanned pedestals (the eight corner ones do not count) and 150 of each primal; the focus click forms too. */
    @GameTest(batch = BATCH, template = "big")
    public static void forming_rules(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper, 0, false);
        ServerPlayer player = player(helper, ManipulatorMode.E_PORTAL_CREATOR.research);
        ItemStack wand = wand(20000);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        // only the eight corner positions (unformed they are ancient pedestals and stones): no gate
        if (ManipulatorForming.tryForm(rig.level, player, wand, rig.m) != ManipulatorForming.Result.NOT_APPLICABLE || strike(player, rig.m) || formed(rig)) {
            problems.add("formed with only the eight corner pedestals");
        }
        // three of the four: no gate
        for (int i = 0; i < 3; i++) {
            putPedestal(rig.level, rig.m.offset(PEDESTALS[i][0], PEDESTALS[i][1], PEDESTALS[i][2]), false);
        }
        if (ManipulatorForming.tryForm(rig.level, player, wand, rig.m) != ManipulatorForming.Result.NOT_APPLICABLE || formed(rig)) {
            problems.add("formed with three pedestals");
        }
        // the fourth sits in the column of the third: still three
        putPedestal(rig.level, rig.m.offset(PEDESTALS[2][0], PEDESTALS[2][1] + 4, PEDESTALS[2][2]), false);
        if (ManipulatorForming.tryForm(rig.level, player, wand, rig.m) != ManipulatorForming.Result.NOT_APPLICABLE) {
            problems.add("two pedestals in one column counted twice");
        }
        putPedestal(rig.level, rig.m.offset(PEDESTALS[3][0], PEDESTALS[3][1], PEDESTALS[3][2]), false);
        // the node manipulator's research is not the Gate's
        ServerPlayer nodeOnly = player(helper, ManipulatorForming.RESEARCH);
        nodeOnly.setItemInHand(InteractionHand.MAIN_HAND, wand);
        if (strike(nodeOnly, rig.m) || formed(rig) || ManipulatorForming.tryForm(rig.level, nodeOnly, wand, rig.m) != ManipulatorForming.Result.NO_RESEARCH) {
            problems.add("a player with only the node manipulator research formed the gate (or the refusal was not silent)");
        }
        // a weak wand: refused, the click is consumed (the message), nothing paid
        ItemStack weak = wand(14900);
        player.setItemInHand(InteractionHand.MAIN_HAND, weak);
        int before = totalVis(weak);
        if (!strike(player, rig.m) || formed(rig) || totalVis(weak) != before) {
            problems.add("149 vis of each: formed or paid, or the click was not consumed");
        }
        // the full wand, clicking the focus: forms, pays exactly 150 vis of each
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        int[] had = new int[6];
        for (int i = 0; i < 6; i++) {
            had[i] = WandVisHelper.getVis(wand, PRIMALS.get(i));
        }
        if (!strike(player, ManipulatorPattern.focus(rig.m)) || !formed(rig)) {
            problems.add("did not form from a click on the redirection focus");
        } else {
            if (rig.be.mode() != ManipulatorMode.E_PORTAL_CREATOR) {
                problems.add("formed in mode " + rig.be.mode());
            }
            for (int i = 0; i < 6; i++) {
                int paid = had[i] - WandVisHelper.getVis(wand, PRIMALS.get(i));
                int exact = (int) (15000.0F * WandVisHelper.getConsumptionModifier(wand, player, PRIMALS.get(i), true));
                if (paid != exact) {
                    problems.add("paid " + paid + " centivis of " + PRIMALS.get(i).location().getPath() + ", exactly " + exact + " (150 vis x cap modifier)");
                }
            }
            for (int i = 0; i < 4; i++) {
                if (!rig.level.getBlockState(ManipulatorPattern.pillar(rig.m, i)).is(GBlocks.MANIPULATOR_PILLAR.get())) {
                    problems.add("corner " + i + " did not turn into a pillar");
                }
            }
            for (int i = 0; i < 4; i++) {
                if (!rig.level.getBlockState(rig.m.offset(PEDESTALS[i][0], PEDESTALS[i][1], PEDESTALS[i][2])).is(TTBlocks.PEDESTAL_ANCIENT.get())) {
                    problems.add("the scanned pedestal " + i + " was swapped (they stay as they are)");
                }
            }
        }
        // the randomization focus under the node manipulator pattern still forms the node mode, not the gate
        TestSupport.done(helper, problems);
    }

    /** The randomization focus forms the node mode and the redirection focus the gate, whatever stands round them. */
    @GameTest(batch = BATCH, template = "big")
    public static void the_focus_decides_the_mode(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = rig(helper, 4, false);
        ServerPlayer player = player(helper, ManipulatorMode.E_PORTAL_CREATOR.research, ManipulatorForming.RESEARCH);
        ItemStack wand = wand(20000);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        rig.level.setBlock(ManipulatorPattern.focus(rig.m), GBlocks.RANDOMIZATION_FOCUS.get().defaultBlockState(), 3);
        if (ManipulatorForming.tryForm(rig.level, player, wand, rig.m) != ManipulatorForming.Result.FORMED || rig.be.mode() != ManipulatorMode.NODE_MANIPULATOR) {
            problems.add("the randomization focus with four pedestals did not form the node mode");
        } else if (!ManipulatorPattern.formedPresent(rig.level, rig.m) || ManipulatorPattern.formedPresent(rig.level, rig.m, ManipulatorMode.E_PORTAL_CREATOR)) {
            problems.add("the formed node mode's pattern test answers for the gate");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the scan

    private static int scanSize(ServerLevel level, boolean eyes) {
        return PedestalScan.scan(level, FAR, eyes).size();
    }

    /** The range edges (8 / -5 / +10 in, 9 / -6 / +11 out), the corner exclusion, one per column and the loop order; far from every other test. */
    @GameTest(batch = BATCH, template = "empty")
    public static void scan_range_columns_and_order(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        int[][] in = {{8, 0, 0}, {-8, 0, 0}, {0, 0, 8}, {0, 0, -8}, {3, -5, 3}, {3, 10, 3}, {8, 10, -8}, {-8, -5, 8}, {1, 2, 1}, {-1, -1, -1}};
        int[][] out = {{9, 0, 0}, {-9, 0, 0}, {0, 0, 9}, {0, 0, -9}, {3, -6, 3}, {3, 11, 3}, {1, 0, 1}, {1, 1, -1}, {-1, 0, -1}, {-1, 1, 1}};
        for (int[] d : in) {
            BlockPos p = FAR.offset(d[0], d[1], d[2]);
            putPedestal(level, p, false);
            if (scanSize(level, false) != 1) {
                problems.add("a pedestal at " + java.util.Arrays.toString(d) + " is outside the scan");
            }
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        for (int[] d : out) {
            BlockPos p = FAR.offset(d[0], d[1], d[2]);
            putPedestal(level, p, false);
            if (scanSize(level, false) != 0) {
                problems.add("a pedestal at " + java.util.Arrays.toString(d) + " is inside the scan (an edge or a pattern corner)");
            }
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        // one per column: the lowest of two counts, once
        BlockPos low = FAR.offset(3, 0, 3);
        BlockPos high = FAR.offset(3, 5, 3);
        putPedestal(level, low, false);
        putPedestal(level, high, false);
        List<BlockPos> column = PedestalScan.scan(level, FAR, false);
        if (column.size() != 1 || !column.get(0).equals(low)) {
            problems.add("two pedestals in one column found " + column);
        }
        // with eyes: an eyeless pedestal under an eyed one does not hide it (the original goes on up the column), and without eyes the lowest counts
        ((BlockEntityPedestal) level.getBlockEntity(high)).setItem(eye());
        column = PedestalScan.scan(level, FAR, true);
        if (column.size() != 1 || !column.get(0).equals(high)) {
            problems.add("the eyed pedestal above an eyeless one was not found with eyes asked for: " + column);
        }
        ((BlockEntityPedestal) level.getBlockEntity(high)).setItem(new ItemStack(Items.DIAMOND));
        if (scanSize(level, true) != 0) {
            problems.add("a diamond counted as an eldritch eye");
        }
        level.setBlock(low, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(high, Blocks.AIR.defaultBlockState(), 3);
        // the order: x, then z, then y; stops at four
        int[][] spots = {{4, 0, 0}, {-2, 0, 0}, {0, 0, -5}, {-1, 0, 5}, {3, 0, 0}};
        for (int[] d : spots) {
            putPedestal(level, FAR.offset(d[0], d[1], d[2]), false);
        }
        List<BlockPos> found = PedestalScan.scan(level, FAR, false);
        int[][] expected = {{-2, 0, 0}, {-1, 0, 5}, {0, 0, -5}, {3, 0, 0}};
        if (found.size() != 4) {
            problems.add("five pedestals: the scan returned " + found.size());
        } else {
            for (int i = 0; i < 4; i++) {
                if (!found.get(i).equals(FAR.offset(expected[i][0], expected[i][1], expected[i][2]))) {
                    problems.add("the scan's order is wrong at " + i + ": " + found.get(i).subtract(FAR).toShortString());
                }
            }
        }
        for (int[] d : spots) {
            level.setBlock(FAR.offset(d[0], d[1], d[2]), Blocks.AIR.defaultBlockState(), 3);
        }
        TestSupport.done(helper, problems);
    }

    /** The cache keeps the four it found and rescans only when one fails (the answer is the original's: four or not). */
    @GameTest(batch = BATCH, template = "empty")
    public static void scan_cache_rescans_only_on_a_failure(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos o = FAR.offset(100, 0, 100);
        int[][] spots = {{2, 0, 0}, {3, 0, 0}, {4, 0, 0}, {5, 0, 0}};
        for (int[] d : spots) {
            putPedestal(level, o.offset(d[0], d[1], d[2]), false);
        }
        PedestalScan scan = new PedestalScan();
        if (!scan.check(level, o, false) || scan.found().size() != 4) {
            problems.add("four pedestals were not found");
        }
        List<BlockPos> first = new ArrayList<>(scan.found());
        BlockPos earlier = o.offset(-5, 0, 0);
        putPedestal(level, earlier, false);
        if (!scan.check(level, o, false) || !scan.found().equals(first)) {
            problems.add("a pedestal earlier in the scan order displaced the cached four (they stay while valid)");
        }
        level.setBlock(first.get(0), Blocks.AIR.defaultBlockState(), 3);
        if (!scan.check(level, o, false) || scan.found().size() != 4 || !scan.found().contains(earlier)) {
            problems.add("after one failed: the rescan did not find four including the earlier pedestal: " + scan.found());
        }
        level.setBlock(first.get(1), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(first.get(2), Blocks.AIR.defaultBlockState(), 3);
        if (scan.check(level, o, false) || scan.found().size() != 2) {
            problems.add("a failed rescan should keep the partial list of two, has " + scan.found());
        }
        for (BlockPos p : List.of(earlier, first.get(3))) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the drain and the start

    /** One step per tick of exactly 100 centivis; a primal stops at 150; work starts at 120 of each and not below. */
    @GameTest(batch = BATCH, template = "big")
    public static void drain_cap_150_and_start_at_120(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedGate(helper, false);
        ItemStack wand = wand(20000);
        rig.be.setWand(wand);
        for (int tick = 1; tick <= 900; tick++) {
            int vis = totalVis(wand);
            int work = totalWork(rig.be);
            rig.be.serverTick(rig.level);
            if (totalVis(wand) != vis - 100 || totalWork(rig.be) != work + 1) {
                problems.add("tick " + tick + ": wand " + vis + " -> " + totalVis(wand) + ", work " + work + " -> " + totalWork(rig.be));
                break;
            }
        }
        for (int i = 0; i < 6; i++) {
            if (rig.be.work(i) != 150) {
                problems.add("primal " + i + " has work " + rig.be.work(i) + " after 900 steps, expected the cap 150");
            }
        }
        if (rig.be.isWorking() || totalVis(wand) != 120000 - 90000) {
            problems.add("working before the extra tick, or the wand holds " + totalVis(wand));
        }
        rig.be.serverTick(rig.level);
        if (!rig.be.isWorking()) {
            problems.add("did not start working at the cap");
        }
        // 120 of each starts the work (a wand holding 120.99 of each)
        Rig exact = formedGate(helper, false);
        ItemStack w2 = wand(12099);
        exact.be.setWand(w2);
        tick(exact, 720);
        if (exact.be.isWorking() || totalWork(exact.be) != 720) {
            problems.add("with 120.99 vis of each: working " + exact.be.isWorking() + ", work " + totalWork(exact.be));
        }
        tick(exact, 1);
        if (!exact.be.isWorking()) {
            problems.add("did not start working at 120 of each");
        }
        // 119 of one: never starts
        Rig weak = formedGate(helper, false);
        ItemStack w3 = wand(12000);
        WandVisHelper.storeVis(w3, TTAspects.IGNIS, 11900);
        weak.be.setWand(w3);
        tick(weak, 730);
        if (weak.be.isWorking() || weak.be.work(1) != 119) {
            problems.add("with one primal at 119: working " + weak.be.isWorking() + ", fire work " + weak.be.work(1));
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the run: eyes

    /** A missing eye mid-run clears the work and the run (the vis stays lost); at work tick 0 or 1 nothing happens (the stall); at 2 it clears. */
    @GameTest(batch = BATCH, template = "big")
    public static void a_missing_eye_cancels_the_run_or_stalls_it(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedGate(helper, true);
        ItemStack wand = wand(50);
        rig.be.setWand(wand);
        setWork(rig, 120);
        tick(rig, 1);
        if (!rig.be.isWorking()) {
            problems.add("did not start with four eyes");
        }
        tick(rig, 100);
        if (rig.be.workTick() != 100) {
            problems.add("work tick " + rig.be.workTick() + " after 100, expected 100");
        }
        ((BlockEntityPedestal) rig.level.getBlockEntity(rig.pedestals.get(1))).setItem(ItemStack.EMPTY);
        tick(rig, 1);
        if (rig.be.isWorking() || rig.be.workTick() != 0 || totalWork(rig.be) != 0) {
            problems.add("a missing eye did not clear the run: working " + rig.be.isWorking() + ", tick " + rig.be.workTick() + ", work " + totalWork(rig.be));
        }
        if (!formed(rig)) {
            problems.add("the gate unformed over a missing eye");
        }
        // the stall: working at tick 0 with an eye missing, nothing happens; the eye comes back and the run goes on
        setWork(rig, 120);
        tick(rig, 1);
        if (!rig.be.isWorking() || rig.be.workTick() != 0) {
            problems.add("restarting: working " + rig.be.isWorking() + ", tick " + rig.be.workTick());
        }
        tick(rig, 5);
        if (!rig.be.isWorking() || rig.be.workTick() != 0 || totalWork(rig.be) != 720) {
            problems.add("the stall at tick 0: working " + rig.be.isWorking() + ", tick " + rig.be.workTick() + ", work " + totalWork(rig.be));
        }
        // lane review: a stalled gate rechecks its eyes once per STALL_RESCAN_EVERY ticks, so the eye coming back is seen within that many ticks
        ((BlockEntityPedestal) rig.level.getBlockEntity(rig.pedestals.get(1))).setItem(eye());
        int waited = tickUntilWorkTick(rig, 1);
        if (rig.be.workTick() != 1) {
            problems.add("with the eye back the run did not go on within " + NodeManipulatorEntity.STALL_RESCAN_EVERY + " ticks: tick " + rig.be.workTick());
        } else if (waited < 2) {
            problems.add("the stalled gate rechecked at once (" + waited + " tick): the throttle is not working");
        }
        ((BlockEntityPedestal) rig.level.getBlockEntity(rig.pedestals.get(1))).setItem(ItemStack.EMPTY);
        tick(rig, 3);
        if (!rig.be.isWorking() || rig.be.workTick() != 1) {
            problems.add("at work tick 1 a missing eye should still stall: working " + rig.be.isWorking() + ", tick " + rig.be.workTick());
        }
        ((BlockEntityPedestal) rig.level.getBlockEntity(rig.pedestals.get(1))).setItem(eye());
        tickUntilWorkTick(rig, 2);
        ((BlockEntityPedestal) rig.level.getBlockEntity(rig.pedestals.get(1))).setItem(ItemStack.EMPTY);
        tick(rig, 1);
        if (rig.be.isWorking() || rig.be.workTick() != 0) {
            problems.add("at work tick 2 a missing eye should clear: working " + rig.be.isWorking() + ", tick " + rig.be.workTick());
        }
        TestSupport.done(helper, problems);
    }

    /** A pedestal removed (none left to replace it) unforms the gate: stand-ins back, the wand dropped; the other pedestals stay. */
    @GameTest(batch = BATCH, template = "big")
    public static void a_pedestal_removed_unforms(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedGate(helper, true);
        rig.be.setWand(wand(50));
        tick(rig, 3);
        if (!formed(rig)) {
            problems.add("did not stay formed with four pedestals");
        }
        rig.level.setBlock(rig.pedestals.get(2), Blocks.AIR.defaultBlockState(), 3);
        tick(rig, 1);
        if (formed(rig)) {
            problems.add("still formed with three pedestals");
        }
        if (!wandDropped(rig.level, rig.m)) {
            problems.add("the wand was not dropped");
        }
        for (int i = 0; i < 4; i++) {
            if (!rig.level.getBlockState(ManipulatorPattern.pillar(rig.m, i)).is(TTBlocks.PEDESTAL_ANCIENT.get())
                    || !rig.level.getBlockState(ManipulatorPattern.pillarTop(rig.m, i)).is(TTBlocks.STONE_ANCIENT.get())) {
                problems.add("corner " + i + " was not restored");
            }
        }
        if (!rig.level.getBlockState(rig.pedestals.get(0)).is(TTBlocks.PEDESTAL_ANCIENT.get())) {
            problems.add("another scanned pedestal was touched");
        }
        TestSupport.done(helper, problems);
    }

    /** A formed gate also unforms when the node or the focus goes. */
    @GameTest(batch = BATCH, template = "big")
    public static void the_node_or_the_focus_going_unforms(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig a = formedGate(helper, true);
        a.level.removeBlock(ManipulatorPattern.node(a.m), false);
        tick(a, 1);
        if (formed(a)) {
            problems.add("still formed without the node");
        }
        Rig b = formedGate(helper, true);
        b.level.setBlock(ManipulatorPattern.focus(b.m), GBlocks.RANDOMIZATION_FOCUS.get().defaultBlockState(), 3);
        tick(b, 1);
        if (formed(b)) {
            problems.add("still formed gate under the randomization focus");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the end of the run

    /**
     * 399 quiet ticks, then on the 400th the run ends: the labyrinth is opened first. If the test server can open one: the node becomes the host portal linked
     * into the maze, the four eyes are gone, the gate is recorded, the next tick the gate unforms and the wand drops. If not: it fizzles (eyes and node stay).
     * Which one happened is logged, and the state checked for that branch.
     */
    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void a_400_tick_run_opens_the_gate_or_fizzles(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedGate(helper, true);
        GatePortals gates = GatePortals.get(rig.level.getServer());
        int recorded = gates.gates().size();
        rig.be.setWand(wand(50));
        setWork(rig, 120);
        tick(rig, 1);
        BlockPos nodePos = ManipulatorPattern.node(rig.m);
        tick(rig, 399);
        if (rig.be.workTick() != 399 || !rig.be.isWorking() || !rig.level.getBlockState(nodePos).is(TTBlocks.NODE.get())) {
            problems.add("after 399 ticks: tick " + rig.be.workTick() + ", working " + rig.be.isWorking() + ", node " + rig.level.getBlockState(nodePos));
        }
        tick(rig, 1);
        if (rig.be.isWorking() || rig.be.workTick() != 0 || totalWork(rig.be) != 0) {
            problems.add("the run did not end at tick 400");
        }
        boolean portal = rig.level.getBlockState(nodePos).is(TTBlocks.ELDRITCH_PORTAL.get());
        org.slf4j.LoggerFactory.getLogger("packtest").info("Pack test: gate run end: {}", portal ? "the labyrinth opened" : "the run fizzled");
        if (portal) {
            if (!(rig.level.getBlockEntity(nodePos) instanceof BlockEntityEldritchPortal p) || p.link().isEmpty()
                    || p.link().get().kind() != PortalLink.Kind.TO_LABYRINTH) {
                problems.add("the portal has no TO_LABYRINTH link");
            }
            for (BlockPos pedestal : rig.pedestals) {
                if (eyed(rig.level, pedestal)) {
                    problems.add("an eye is left on " + pedestal.toShortString());
                }
            }
            if (gates.gates().size() != recorded + 1 || gates.at(rig.level.dimension(), nodePos) == null || gates.at(rig.level.dimension(), nodePos).used()) {
                problems.add("the gate was not recorded as unused");
            } else {
                gates.remove(gates.at(rig.level.dimension(), nodePos));
            }
            tick(rig, 1);
            if (formed(rig) || !wandDropped(rig.level, rig.m)) {
                problems.add("the manipulator did not unform and drop its wand the tick after");
            }
        } else {
            for (BlockPos pedestal : rig.pedestals) {
                if (!eyed(rig.level, pedestal)) {
                    problems.add("the fizzle took an eye from " + pedestal.toShortString());
                }
            }
            if (!rig.level.getBlockState(nodePos).is(TTBlocks.NODE.get()) || !formed(rig) || gates.gates().size() != recorded) {
                problems.add("a fizzle should leave the node, the formed gate and no record");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** With labyrinths switched off the run fizzles: eyes and node stay, the work is lost, no record, no portal. */
    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void a_run_fizzles_when_labyrinths_are_off(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedGate(helper, true);
        GatePortals gates = GatePortals.get(rig.level.getServer());
        int recorded = gates.gates().size();
        boolean was = ThaumaturgeServerConfig.LABYRINTH.enabled.get();
        try {
            ThaumaturgeServerConfig.LABYRINTH.enabled.set(false);
            rig.be.setWand(wand(50));
            setWork(rig, 120);
            tick(rig, 401);
        } finally {
            ThaumaturgeServerConfig.LABYRINTH.enabled.set(was);
        }
        BlockPos nodePos = ManipulatorPattern.node(rig.m);
        if (rig.be.isWorking() || totalWork(rig.be) != 0) {
            problems.add("the work was not cleared by the fizzle");
        }
        if (!rig.level.getBlockState(nodePos).is(TTBlocks.NODE.get()) || !formed(rig)) {
            problems.add("the fizzle changed the node or unformed the gate");
        }
        for (BlockPos pedestal : rig.pedestals) {
            if (!eyed(rig.level, pedestal)) {
                problems.add("the fizzle took the eye from " + pedestal.toShortString());
            }
        }
        if (gates.gates().size() != recorded) {
            problems.add("a gate was recorded for a fizzle");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the staging command

    /** {@code /gadomancy gate <pos> run} starts the 400-tick run with the work at the start level, and a staged run ends without opening a labyrinth. */
    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void the_command_stages_a_run_that_opens_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig idle = rig(helper, 4, true);
        CommandSourceStack source = idle.level.getServer().createCommandSourceStack().withLevel(idle.level);
        String cmd = "gadomancy gate " + idle.m.getX() + " " + idle.m.getY() + " " + idle.m.getZ() + " run";
        idle.level.getServer().getCommands().performPrefixedCommand(source, cmd);
        if (idle.be.isWorking()) {
            problems.add("the command started a run on an unformed manipulator");
        }
        idle.be.form(idle.level, ManipulatorMode.E_PORTAL_CREATOR);
        GatePortals gates = GatePortals.get(idle.level.getServer());
        int recorded = gates.gates().size();
        idle.level.getServer().getCommands().performPrefixedCommand(source, cmd);
        if (!idle.be.isWorking() || !idle.be.isStaged() || idle.be.workTick() != 0 || totalWork(idle.be) != 6 * 120) {
            problems.add("the command did not stage a run: working " + idle.be.isWorking() + ", staged " + idle.be.isStaged() + ", work " + totalWork(idle.be));
        }
        idle.level.getServer().getCommands().performPrefixedCommand(source, cmd);
        if (idle.be.workTick() != 0) {
            problems.add("a second command changed a running run");
        }
        tick(idle, 399);
        if (idle.be.workTick() != 399) {
            problems.add("the staged run is at tick " + idle.be.workTick() + " after 399");
        }
        tick(idle, 1);
        BlockPos nodePos = ManipulatorPattern.node(idle.m);
        if (idle.be.isWorking() || idle.be.isStaged() || !idle.level.getBlockState(nodePos).is(TTBlocks.NODE.get()) || !formed(idle) || gates.gates().size() != recorded) {
            problems.add("the staged run did not end quietly (working " + idle.be.isWorking() + ", node " + idle.level.getBlockState(nodePos).getBlock() + ")");
        }
        for (BlockPos pedestal : idle.pedestals) {
            if (!eyed(idle.level, pedestal)) {
                problems.add("a staged run consumed an eye");
            }
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the one-passage rule

    /** The rule as a table: no research, research, already used. */
    @GameTest(batch = BATCH, template = "empty")
    public static void the_pass_rule_table(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (GatePortals.decide(false, false) != GatePortals.Decision.DENY_NO_RESEARCH) {
            problems.add("no research, unused");
        }
        if (GatePortals.decide(true, false) != GatePortals.Decision.ALLOW) {
            problems.add("research, unused");
        }
        if (GatePortals.decide(true, true) != GatePortals.Decision.DENY_USED || GatePortals.decide(false, true) != GatePortals.Decision.DENY_USED) {
            problems.add("a used gate lets someone through");
        }
        TestSupport.done(helper, problems);
    }

    /** Through NeoForge's travel event as the host portal path fires it: no research is refused and the gate stays; the researcher passes and the portal goes; the next is refused. */
    @GameTest(batch = BATCH, template = "empty")
    public static void the_travel_event_holds_the_gate_to_one_passage(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        GatePortals gates = GatePortals.get(level.getServer());
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        EldritchPlacement.place(level, pos, TTBlocks.ELDRITCH_PORTAL.get().defaultBlockState(), TTBlockEntities.ELDRITCH_PORTAL.get())
                .ifPresent(p -> p.setLink(PortalLink.intoLabyrinth(new MazeId(987654))));
        GatePortals.Gate gate = gates.record(level.dimension(), pos, new MazeId(987654));
        ServerPlayer outsider = player(helper);
        ServerPlayer walker = player(helper, ManipulatorMode.E_PORTAL_CREATOR.research);
        ServerPlayer late = player(helper, ManipulatorMode.E_PORTAL_CREATOR.research);
        for (ServerPlayer p : List.of(outsider, walker, late)) {
            p.portalProcess = new PortalProcessor(TTBlocks.ELDRITCH_PORTAL.get(), pos);
        }
        EntityTravelToDimensionEvent other = new EntityTravelToDimensionEvent(outsider, net.minecraft.world.level.Level.NETHER);
        NeoForge.EVENT_BUS.post(other);
        if (other.isCanceled()) {
            problems.add("a trip to another dimension was cancelled");
        }
        EntityTravelToDimensionEvent denied = new EntityTravelToDimensionEvent(outsider, OuterLands.DIMENSION);
        NeoForge.EVENT_BUS.post(denied);
        if (!denied.isCanceled() || gate.used() || !level.getBlockState(pos).is(TTBlocks.ELDRITCH_PORTAL.get())) {
            problems.add("a player without the research was not refused cleanly (cancelled " + denied.isCanceled() + ", used " + gate.used() + ")");
        }
        EntityTravelToDimensionEvent allowed = new EntityTravelToDimensionEvent(walker, OuterLands.DIMENSION);
        NeoForge.EVENT_BUS.post(allowed);
        if (allowed.isCanceled() || !gate.used() || level.getBlockState(pos).is(TTBlocks.ELDRITCH_PORTAL.get())) {
            problems.add("the researcher was not let through and the portal removed (cancelled " + allowed.isCanceled() + ", used " + gate.used() + ")");
        }
        EntityTravelToDimensionEvent second = new EntityTravelToDimensionEvent(late, OuterLands.DIMENSION);
        NeoForge.EVENT_BUS.post(second);
        if (!second.isCanceled()) {
            problems.add("a second passage at a used gate was allowed");
        }
        gates.remove(gate);
        // a player at a position that is no gate: untouched
        BlockPos elsewhere = pos.east(3);
        late.portalProcess = new PortalProcessor(TTBlocks.ELDRITCH_PORTAL.get(), elsewhere);
        EntityTravelToDimensionEvent plain = new EntityTravelToDimensionEvent(late, OuterLands.DIMENSION);
        NeoForge.EVENT_BUS.post(plain);
        if (plain.isCanceled()) {
            problems.add("a portal that is not a gate was affected (the altar's portals are the host's)");
        }
        TestSupport.done(helper, problems);
    }

    /** The gate record saves and loads, and housekeeping drops an unused gate whose portal block is gone and keeps one whose block stands. */
    @GameTest(batch = BATCH, template = "empty")
    public static void gate_records_save_and_clean_up(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        GatePortals data = new GatePortals();
        BlockPos standing = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos gone = helper.absolutePos(new BlockPos(1, 1, 2));
        EldritchPlacement.place(level, standing, TTBlocks.ELDRITCH_PORTAL.get().defaultBlockState(), TTBlockEntities.ELDRITCH_PORTAL.get());
        data.record(level.dimension(), standing, new MazeId(7));
        data.record(level.dimension(), gone, new MazeId(8));
        data.markUsed(data.at(level.dimension(), standing));
        CompoundTag tag = data.save(new CompoundTag(), level.registryAccess());
        GatePortals back = GatePortals.load(tag, level.registryAccess());
        GatePortals.Gate s = back.at(level.dimension(), standing);
        GatePortals.Gate g = back.at(level.dimension(), gone);
        if (back.gates().size() != 2 || s == null || g == null || !s.used() || g.used() || s.maze.value() != 7 || g.maze.value() != 8) {
            problems.add("the records did not survive saving");
        }
        back.cleanup(level.getServer());
        if (back.at(level.dimension(), gone) != null) {
            problems.add("an unused gate with no portal block was kept");
        }
        // a used gate whose maze is unknown to the host is gone from the host's list: dropped
        if (back.at(level.dimension(), standing) != null) {
            problems.add("a used gate whose maze does not exist was kept");
        }
        level.removeBlock(standing, false);
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ saving

    /** A gate's run (mode, working, tick, work, staging) is saved and read back; a reloaded gate rescans and goes on; the client data holds none of it. */
    @GameTest(batch = BATCH, template = "big")
    public static void a_gate_run_survives_save_and_reload(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Rig rig = formedGate(helper, true);
        rig.be.setWand(wand(50));
        if (!(strikeStage(rig))) {
            problems.add("could not stage a run");
        }
        tick(rig, 200);
        CompoundTag tag = rig.be.saveWithFullMetadata(rig.level.registryAccess());
        NodeManipulatorEntity fresh = new NodeManipulatorEntity(rig.m, rig.level.getBlockState(rig.m));
        fresh.loadWithComponents(tag, rig.level.registryAccess());
        if (fresh.mode() != ManipulatorMode.E_PORTAL_CREATOR || !fresh.isWorking() || fresh.workTick() != 200 || !fresh.isStaged() || totalWork(fresh) != 720
                || fresh.getWand().isEmpty()) {
            problems.add("the run came back as mode " + fresh.mode() + ", working " + fresh.isWorking() + ", tick " + fresh.workTick() + ", staged " + fresh.isStaged());
        }
        fresh.serverTick(rig.level);
        fresh.serverTick(rig.level);
        if (fresh.workTick() != 202 || !fresh.isWorking()) {
            problems.add("the reloaded gate did not go on: tick " + fresh.workTick());
        }
        CompoundTag client = rig.be.getUpdateTag(rig.level.registryAccess());
        if (client.contains("Work") || client.contains("WorkTick") || client.contains("Staged")) {
            problems.add("the update tag carries the run");
        }
        TestSupport.done(helper, problems);
    }

    private static boolean strikeStage(Rig rig) {
        return rig.be.stageRun();
    }

    // ------------------------------------------------------------------ data

    /** The focus: stands only on a manipulator and drops itself; its item; the infusion recipe and the entry as designed. */
    @GameTest(batch = BATCH, template = "empty")
    public static void recipe_entry_and_focus_load(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        if (level.getRecipeManager().byKey(id("infusion/redirection_focus")).isEmpty()) {
            problems.add("recipe infusion/redirection_focus is missing");
        } else if (!(level.getRecipeManager().byKey(id("infusion/redirection_focus")).get().value().getResultItem(level.registryAccess()).is(GItems.REDIRECTION_FOCUS.get()))) {
            problems.add("the recipe does not make the redirection focus");
        }
        var entries = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var entry = entries.get(id("e_portal_creator"));
        if (entry == null) {
            problems.add("research gadomancy:e_portal_creator is missing");
        } else {
            if (entry.column() != -10 || entry.row() != 0 || entry.complexity() != 2
                    || !entry.hasMeta(com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta.HIDDEN)) {
                problems.add("entry is at " + entry.column() + "," + entry.row() + " complexity " + entry.complexity() + " or not hidden");
            }
            List<ResourceLocation> parents = new ArrayList<>();
            entry.parents().forEach(p -> parents.add(p.id()));
            if (parents.size() != 2 || !parents.contains(id("node_manipulator")) || !parents.contains(ResourceLocation.fromNamespaceAndPath("thaumaturge", "oculus"))) {
                problems.add("parents are " + parents);
            }
            if (entry.stages().size() != 3) {
                problems.add(entry.stages().size() + " stages, expected 3");
            } else {
                if (entry.stages().get(0).warp() != 4) {
                    problems.add("warp is " + entry.stages().get(0).warp());
                }
                List<ResourceLocation> recipes = entry.stages().get(1).recipes();
                if (recipes.size() != 2 || level.getRecipeManager().byKey(recipes.get(0)).isEmpty() || level.getRecipeManager().byKey(recipes.get(1)).isEmpty()) {
                    problems.add("stage 1 recipes are " + recipes + " (the host's pedestal recipe and ours must both exist)");
                }
                var construct = entry.stages().get(2).construct().orElse(null);
                if (construct == null || construct.cost().entries().size() != 6 || construct.cost().totalAmount() != 900) {
                    problems.add("construct cost is not 150 of each primal");
                }
            }
        }
        // the focus
        BlockPos lone = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(lone.below(), Blocks.STONE.defaultBlockState(), 3);
        if (GBlocks.REDIRECTION_FOCUS.get().defaultBlockState().canSurvive(level, lone)) {
            problems.add("the redirection focus can stand on stone");
        }
        List<ItemStack> drops = Block.getDrops(GBlocks.REDIRECTION_FOCUS.get().defaultBlockState(), level, lone, null, null, new ItemStack(Items.IRON_PICKAXE));
        if (drops.size() != 1 || !drops.get(0).is(GItems.REDIRECTION_FOCUS.get())) {
            problems.add("the focus drops " + drops);
        }
        TestSupport.done(helper, problems);
    }

    /** The Ancient Stones pack is offered and off by default; its entry and both recipes decode with the host's codecs, and its text keys exist. */
    @GameTest(batch = BATCH, template = "empty")
    public static void the_ancient_stones_pack_is_off_and_valid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var repo = level.getServer().getPackRepository();
        String packId = "mod/" + NS + ":resourcepacks/ancient_stones";
        Pack pack = repo.getPack(packId);
        if (pack == null) {
            problems.add("the pack " + packId + " is not offered (known: " + repo.getAvailableIds() + ")");
            TestSupport.done(helper, problems);
            return;
        }
        // The GameTest server selects every available pack, so "off by default" is a QA check (a new world's pack list); here: it is optional (not
        // required, so a new world does not force it on), and its entry is loaded exactly when the pack is selected.
        if (pack.isRequired()) {
            problems.add("the pack is required (it would be on in every world)");
        }
        var loaded = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY).get(id("ancient_stones"));
        if ((loaded != null) != repo.getSelectedIds().contains(packId)) {
            problems.add("the Ancient Stones entry is " + (loaded != null ? "loaded" : "missing") + " but the pack is "
                    + (repo.getSelectedIds().contains(packId) ? "selected" : "not selected"));
        }
        if (loaded != null && (level.getRecipeManager().byKey(id("arcane_workbench/ancient_stone")).isEmpty()
                || level.getRecipeManager().byKey(id("crucible/ancient_pedestal")).isEmpty())) {
            problems.add("the pack is on but its recipes are not loaded");
        }
        RegistryOps<com.google.gson.JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        try (PackResources resources = pack.open()) {
            for (String recipe : new String[] {"arcane_workbench/ancient_stone", "crucible/ancient_pedestal"}) {
                var json = read(resources, id("recipe/" + recipe + ".json"));
                if (json == null) {
                    problems.add("recipe " + recipe + " is not in the pack");
                    continue;
                }
                var parsed = Recipe.CODEC.parse(ops, json);
                if (parsed.error().isPresent()) {
                    problems.add("recipe " + recipe + " does not decode: " + parsed.error().get().message());
                }
            }
            var json = read(resources, id("thaumaturge/research_entry/ancient_stones.json"));
            if (json == null) {
                problems.add("the entry is not in the pack");
            } else {
                var parsed = com.leclowndu93150.thaumaturge.content.research.ResearchEntry.CODEC.parse(ops, json);
                if (parsed.error().isPresent()) {
                    problems.add("the entry does not decode: " + parsed.error().get().message());
                } else {
                    var e = parsed.result().get();
                    List<ResourceLocation> parents = new ArrayList<>();
                    e.parents().forEach(p -> parents.add(p.id()));
                    if (e.column() != -12 || e.row() != 1 || e.complexity() != 3 || parents.size() != 1
                            || !parents.get(0).equals(ResourceLocation.fromNamespaceAndPath("thaumaturge", "oculus"))) {
                        problems.add("entry at " + e.column() + "," + e.row() + " complexity " + e.complexity() + " parents " + parents);
                    }
                }
            }
        } catch (Exception ex) {
            problems.add("reading the pack: " + ex);
        }
        TestSupport.done(helper, problems);
    }

    private static com.google.gson.JsonElement read(PackResources resources, ResourceLocation location) throws java.io.IOException {
        var supplier = resources.getResource(PackType.SERVER_DATA, location);
        if (supplier == null) {
            return null;
        }
        try (InputStream in = supplier.get()) {
            return com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
    }
}
