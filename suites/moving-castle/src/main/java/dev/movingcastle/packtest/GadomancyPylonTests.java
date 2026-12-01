package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCrystalAccess;
import com.leclowndu93150.thaumaturge.api.research.ResearchUnlockConditions;
import com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.gadomancy.aura.AuraEffectDispatch;
import dev.movingcastle.gadomancy.aura.AuraEffectHooks;
import dev.movingcastle.gadomancy.aura.PylonColumn;
import dev.movingcastle.gadomancy.aura.PylonResearch;
import dev.movingcastle.gadomancy.block.AuraPylonBlock;
import dev.movingcastle.gadomancy.block.AuraPylonBlockEntity;
import dev.movingcastle.gadomancy.block.PylonPeakBlock;
import dev.movingcastle.gadomancy.block.PylonPeakBlockEntity;
import dev.movingcastle.gadomancy.block.PylonRole;
import dev.movingcastle.gadomancy.entity.PylonCrystalEntity;
import dev.movingcastle.gadomancy.registry.GBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** G1-2a: the Aura Pylon and Peak: forming, roles, tickers, the crystal pull, the essentia draw, the burn and the effect hook, unforming, data. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyPylonTests {
    private static final String NS = "gadomancy";

    private GadomancyPylonTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    /** Input position of the test column; jar below it, then middle, master and peak above. */
    private static BlockPos input(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(7, 2, 7));
    }

    /** Places three pylons and a peak above {@code input}; returns the peak position. */
    private static BlockPos place(ServerLevel level, BlockPos input) {
        for (int i = 0; i < 3; i++) {
            level.setBlock(input.above(i), GBlocks.AURA_PYLON.get().defaultBlockState().setValue(AuraPylonBlock.BASE, i == 0), 3);
        }
        level.setBlock(input.above(3), GBlocks.PYLON_PEAK.get().defaultBlockState(), 3);
        return input.above(3);
    }

    private static BlockPos placeFormed(ServerLevel level, BlockPos input) {
        BlockPos peak = place(level, input);
        PylonColumn.form(level, peak);
        return peak;
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    private static ItemStack crystal(ServerLevel level, ResourceKey<IAspect> key) {
        return EssentiaCrystalAccess.create(aspect(level, key), 1);
    }

    private static ItemEntity drop(ServerLevel level, Vec3 at, ItemStack stack) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
        item.setDeltaMovement(Vec3.ZERO);
        item.setNoGravity(true);
        item.setPickUpDelay(32767);
        level.addFreshEntity(item);
        return item;
    }

    private static ItemStack wand() {
        ItemStack wand = ItemWand.create(com.leclowndu93150.thaumaturge.registry.TTItems.WAND.get(), TTWandParts.CAP_IRON.get(),
                TTWandParts.STAFF_SILVERWOOD.get(), false);
        WandVisHelper.fill(wand);
        return wand;
    }

    private static boolean strike(ServerPlayer player, BlockPos pos) {
        PlayerInteractEvent.RightClickBlock event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
        NeoForge.EVENT_BUS.post(event);
        return event.isCanceled();
    }

    private static AuraPylonBlockEntity pylon(ServerLevel level, BlockPos pos) {
        return (AuraPylonBlockEntity) level.getBlockEntity(pos);
    }

    private static PylonRole role(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.is(GBlocks.AURA_PYLON.get()) ? s.getValue(AuraPylonBlock.ROLE) : null;
    }

    /** Clicking a pylon forwards to the peak; the research and three pylons and 150 vis of each primal are needed; the click is consumed. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void pylon_forming_needs_research_and_pays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        BlockPos peak = place(level, input);
        ServerPlayer player = TestSupport.player(helper, "g12a");
        ItemStack wand = wand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        int[] before = new int[6];
        for (int i = 0; i < 6; i++) {
            before[i] = WandVisHelper.getVis(wand, TTAspects.PRIMALS.get(i));
        }
        if (strike(player, peak) || level.getBlockState(peak).getValue(PylonPeakBlock.FORMED)) {
            problems.add("formed or consumed the click without the research");
        }
        ResearchManager.complete(player, PylonColumn.RESEARCH);
        if (!strike(player, input.above(1))) {
            problems.add("a click on a pylon under the peak was not consumed");
        }
        if (!level.getBlockState(peak).getValue(PylonPeakBlock.FORMED)) {
            problems.add("the peak did not form");
        }
        if (role(level, peak.below(1)) != PylonRole.MASTER || role(level, peak.below(2)) != PylonRole.MIDDLE
                || role(level, peak.below(3)) != PylonRole.INPUT) {
            problems.add("roles are " + role(level, peak.below(1)) + "/" + role(level, peak.below(2)) + "/" + role(level, peak.below(3))
                    + " (master/middle/input)");
        }
        for (int i = 0; i < 6; i++) {
            int paid = before[i] - WandVisHelper.getVis(wand, TTAspects.PRIMALS.get(i));
            int exact = (int) (15000.0F * WandVisHelper.getConsumptionModifier(wand, player, TTAspects.PRIMALS.get(i), true));
            if (paid != exact) {
                problems.add("paid " + paid + " centivis of " + TTAspects.PRIMALS.get(i).location().getPath() + ", the original's arithmetic gives exactly " + exact
                        + " (150 vis x cap modifier)");
            }
        }
        int after = WandVisHelper.getVis(wand, TTAspects.AER);
        if (!strike(player, peak) && level.getBlockState(peak).getValue(PylonPeakBlock.FORMED) && WandVisHelper.getVis(wand, TTAspects.AER) != after) {
            problems.add("a second click on a formed column paid again");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void pylon_needs_three_pylons(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        level.setBlock(input, GBlocks.AURA_PYLON.get().defaultBlockState(), 3);
        level.setBlock(input.above(), GBlocks.AURA_PYLON.get().defaultBlockState(), 3);
        level.setBlock(input.above(2), GBlocks.PYLON_PEAK.get().defaultBlockState(), 3);
        ServerPlayer player = TestSupport.player(helper, "g12a");
        ItemStack wand = wand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        ResearchManager.complete(player, PylonColumn.RESEARCH);
        int before = WandVisHelper.getVis(wand, TTAspects.AER);
        if (strike(player, input.above(2))) {
            problems.add("the click on an unformable column was consumed (the original is silent and lets it through)");
        }
        if (level.getBlockState(input.above(2)).getValue(PylonPeakBlock.FORMED) || role(level, input) != PylonRole.NONE) {
            problems.add("two pylons formed");
        }
        if (WandVisHelper.getVis(wand, TTAspects.AER) != before) {
            problems.add("vis was paid for a column that did not form");
        }
        TestSupport.done(helper, problems);
    }

    /** A formed master has a server ticker; unformed pylons, the middle, the input and the peak have none. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void pylon_ticker_only_for_the_formed_master(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        BlockPos peak = place(level, input);
        var type = GBlocks.AURA_PYLON_BE.get();
        var peakType = GBlocks.PYLON_PEAK_BE.get();
        for (int i = 0; i < 3; i++) {
            if (GBlocks.AURA_PYLON.get().getTicker(level, level.getBlockState(input.above(i)), type) != null) {
                problems.add("an unformed pylon has a ticker");
            }
        }
        if (GBlocks.PYLON_PEAK.get().getTicker(level, level.getBlockState(peak), peakType) != null) {
            problems.add("the peak has a server ticker");
        }
        PylonColumn.form(level, peak);
        for (int i = 0; i < 3; i++) {
            boolean ticker = GBlocks.AURA_PYLON.get().getTicker(level, level.getBlockState(input.above(i)), type) != null;
            if (ticker != (i == 2)) {
                problems.add("ticker of pylon " + i + " (0 = input, 2 = master) is " + ticker);
            }
        }
        if (GBlocks.PYLON_PEAK.get().getTicker(level, level.getBlockState(peak), peakType) != null) {
            problems.add("the formed peak has a server ticker");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void pylon_peak_places_on_a_pylon_only_and_glows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos at = input(helper);
        BlockState peak = GBlocks.PYLON_PEAK.get().defaultBlockState();
        level.setBlock(at.below(), Blocks.AIR.defaultBlockState(), 3);
        if (peak.canSurvive(level, at)) {
            problems.add("a peak survives on air");
        }
        level.setBlock(at.below(), GBlocks.AURA_PYLON.get().defaultBlockState(), 3);
        if (!peak.canSurvive(level, at)) {
            problems.add("a peak does not survive on a pylon");
        }
        if (peak.getLightEmission() != 10) {
            problems.add("peak light is " + peak.getLightEmission());
        }
        TestSupport.done(helper, problems);
    }

    /** A crystal item 7 blocks away is pulled in and held (aspect set on all four parts); one 9 blocks away is left alone. */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 260)
    public static void pylon_pulls_crystal_within_eight_blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        BlockPos peak = placeFormed(level, input);
        BlockPos master = peak.below();
        Vec3 mid = AuraPylonBlockEntity.columnMiddle(master);
        ItemEntity far = drop(level, mid.add(9.0, 0, 0), crystal(level, TTAspects.AER));
        ItemEntity near = drop(level, mid.add(0, 0, 7.0), crystal(level, TTAspects.IGNIS));
        helper.runAfterDelay(120, () -> {
            AuraPylonBlockEntity m = pylon(level, master);
            if (m.crystal().isEmpty()) {
                problems.add("the crystal 7 blocks away was not caught");
            } else if (m.aspect() != TTAspects.IGNIS || pylon(level, input).aspect() != TTAspects.IGNIS
                    || ((PylonPeakBlockEntity) level.getBlockEntity(peak)).aspect() != TTAspects.IGNIS) {
                problems.add("the held crystal's aspect was not set on the column: " + m.aspect());
            }
            if (!near.isRemoved()) {
                problems.add("the caught item entity is still there");
            }
            List<PylonCrystalEntity> held = level.getEntitiesOfClass(PylonCrystalEntity.class, new AABB(master).inflate(3));
            if (held.size() != 1 || held.get(0).position().distanceTo(AuraPylonBlockEntity.hover(master)) > 0.01
                    || held.get(0).getDeltaMovement().lengthSqr() > 1.0E-6) {
                problems.add("expected one held crystal entity pinned at the hover point, found " + held.size());
            }
            if (far.isRemoved() || far.position().distanceTo(mid.add(9.0, 0, 0)) > 0.01) {
                problems.add("the crystal 9 blocks away was touched");
            }
            TestSupport.done(helper, problems);
        });
    }

    /**
     * Launch audit B1: with no crystal around, the master scans at most every 16th tick; once a crystal drifts into range it scans every tick
     * (the original's timing) until it is caught. Exact assertion: from the first scan that follows the drop (tick d0, count c0) to the catch
     * (tick t1, count s1) every tick ran one scan, so s1 - c0 == t1 - d0 (both observed at the same point of the tick).
     */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 320)
    public static void pylon_idle_scans_slowly_and_pulls_once_a_crystal_is_near(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        BlockPos peak = placeFormed(level, input);
        BlockPos master = peak.below();
        Vec3 mid = AuraPylonBlockEntity.columnMiddle(master);
        int idleTicks = 64;
        int[] startCount = new int[1];
        helper.runAfterDelay(idleTicks, () -> {
            int idleScans = pylon(level, master).scanCount();
            if (idleScans > idleTicks / AuraPylonBlockEntity.IDLE_SCAN_PERIOD + 1) {
                problems.add("an idle pylon scanned " + idleScans + " times in " + idleTicks + " ticks");
            }
            startCount[0] = idleScans;
            drop(level, mid.add(0, 0, 7.0), crystal(level, TTAspects.IGNIS));
            // [first detection tick, scan count before it, last observed count]
            int[] state = {-1, 0, startCount[0]};
            pollPull(helper, level, master, problems, state, 0, 120 + AuraPylonBlockEntity.IDLE_SCAN_PERIOD);
        });
    }

    private static void pollPull(GameTestHelper helper, ServerLevel level, BlockPos master, List<String> problems, int[] state, int tick, int deadline) {
        AuraPylonBlockEntity m = pylon(level, master);
        int count = m.scanCount();
        if (state[0] < 0 && count > state[2]) {
            state[0] = tick;
            state[1] = state[2];
        }
        state[2] = count;
        if (!m.crystal().isEmpty()) {
            if (state[0] < 0) {
                problems.add("caught without any scan being seen");
            } else if (count - state[1] != tick - state[0] + 1) {
                problems.add("scans from detection to catch: " + (count - state[1]) + " over " + (tick - state[0] + 1) + " ticks");
            }
            TestSupport.done(helper, problems);
            return;
        }
        if (tick >= deadline) {
            problems.add("the crystal 7 blocks away was not caught within " + deadline + " ticks");
            TestSupport.done(helper, problems);
            return;
        }
        helper.runAfterDelay(1, () -> pollPull(helper, level, master, problems, state, tick + 1, deadline));
    }

    /** The input draws only the crystal's aspect: a jar of another aspect is left alone. */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 200)
    public static void pylon_draws_only_the_crystals_aspect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        level.setBlock(input.below(), TTBlocks.JAR_NORMAL.get().defaultBlockState(), 3);
        AbstractBlockEntityJar jar = (AbstractBlockEntityJar) level.getBlockEntity(input.below());
        jar.fill(aspect(level, TTAspects.PERDITIO), 10);
        BlockPos peak = placeFormed(level, input);
        BlockPos master = peak.below();
        drop(level, AuraPylonBlockEntity.hover(master).add(1.5, 0, 0), crystal(level, TTAspects.AER));
        helper.runAfterDelay(100, () -> {
            if (pylon(level, master).crystal().isEmpty()) {
                problems.add("the crystal was not caught");
            }
            if (pylon(level, input).amount() != 0 || jar.amount() != 10) {
                problems.add("a perditio jar fed an aer column: input " + pylon(level, input).amount() + ", jar " + jar.amount());
            }
            // now the right aspect
            jar.drain(aspect(level, TTAspects.PERDITIO), 10);
            jar.fill(aspect(level, TTAspects.AER), 10);
            helper.runAfterDelay(40, () -> {
                int amount = pylon(level, input).amount();
                if (amount < 1 || amount > 3 || jar.amount() > 8 || jar.amount() < 7) {
                    problems.add("an aer jar should give 2 or 3 in 40 ticks (one burns), input " + amount + ", jar " + jar.amount());
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    /** The master burns one every 32 ticks and calls the hook every tick the input holds essentia; the input holds 15 at most. */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 260)
    public static void pylon_burns_and_dispatches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        BlockPos peak = placeFormed(level, input);
        BlockPos master = peak.below();
        AtomicInteger calls = new AtomicInteger();
        List<ResourceKey<IAspect>> seen = new ArrayList<>();
        AuraEffectDispatch installed = AuraEffectHooks.dispatch();
        AuraEffectHooks.install((lvl, pos, aspect, middle, tick) -> {
            installed.burn(lvl, pos, aspect, middle, tick);
            if (!pos.equals(master)) {
                return; // another test's column in the same level
            }
            calls.incrementAndGet();
            aspect.unwrapKey().ifPresent(seen::add);
            if (!pos.equals(master) || middle.distanceTo(AuraPylonBlockEntity.columnMiddle(master)) > 1.0E-6) {
                problems.add("the hook got master " + pos + " middle " + middle);
            }
        });
        drop(level, AuraPylonBlockEntity.hover(master).add(1.5, 0, 0), crystal(level, TTAspects.AER));
        helper.runAfterDelay(30, () -> {
            AuraPylonBlockEntity m = pylon(level, master);
            AuraPylonBlockEntity in = pylon(level, input);
            if (m.crystal().isEmpty()) {
                problems.add("the crystal was not caught");
            }
            if (calls.get() != 0) {
                problems.add("the hook was called with no essentia");
            }
            Holder<IAspect> aer = aspect(level, TTAspects.AER);
            if (in.insert(aer, 20, Direction.DOWN, false) != 15 || in.amount() != 15 || in.insert(aer, 1, Direction.DOWN, false) != 0) {
                problems.add("capacity is not 15: amount " + in.amount());
            }
            if (in.roomFor(aspect(level, TTAspects.IGNIS), Direction.DOWN) != 0) {
                problems.add("the input accepts another aspect");
            }
            if (in.releasesOn(Direction.DOWN) || in.pull(Direction.DOWN).strength() != 0) {
                problems.add("a full input releases or pulls");
            }
            // 15 held, nothing below to draw from: a 64-tick window holds exactly two burns
            helper.runAfterDelay(2, () -> {
                int start = pylon(level, input).amount();
                int callsBefore = calls.get();
                helper.runAfterDelay(64, () -> {
                    int burned = start - pylon(level, input).amount();
                    if (burned != 2) {
                        problems.add("burned " + burned + " in 64 ticks (from " + start + "), expected 2");
                    }
                    int hookCalls = calls.get() - callsBefore;
                    if (hookCalls < 63 || hookCalls > 66) {
                        problems.add("the hook was called " + hookCalls + " times in 64 ticks");
                    }
                    if (!seen.stream().allMatch(k -> k == TTAspects.AER)) {
                        problems.add("the hook saw " + seen);
                    }
                    AuraEffectHooks.install(installed);
                    TestSupport.done(helper, problems);
                });
            });
        });
    }

    /** A player taking the held crystal clears the aspect everywhere and empties the input (the master notices within 9 ticks). */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 300)
    public static void pylon_removing_the_crystal_clears_the_column(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        BlockPos peak = placeFormed(level, input);
        BlockPos master = peak.below();
        drop(level, AuraPylonBlockEntity.hover(master).add(1.5, 0, 0), crystal(level, TTAspects.AER));
        helper.runAfterDelay(30, () -> {
            AuraPylonBlockEntity m = pylon(level, master);
            if (m.crystal().isEmpty()) {
                problems.add("the crystal was not caught");
            }
            pylon(level, input).insert(aspect(level, TTAspects.AER), 4, Direction.DOWN, false);
            for (PylonCrystalEntity e : level.getEntitiesOfClass(PylonCrystalEntity.class, new AABB(master).inflate(3))) {
                e.discard();
            }
            helper.runAfterDelay(14, () -> {
                for (BlockPos p : new BlockPos[] {master, master.below(), input}) {
                    if (pylon(level, p).aspect() != null) {
                        problems.add("aspect left on " + p);
                    }
                }
                if (((PylonPeakBlockEntity) level.getBlockEntity(peak)).aspect() != null || pylon(level, input).amount() != 0
                        || !pylon(level, master).crystal().isEmpty()) {
                    problems.add("peak aspect, input amount or crystal not cleared");
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    /** A player walking close takes the held crystal only after its 60 tick pickup delay, and the column clears afterwards. */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 400)
    public static void pylon_held_crystal_is_picked_up_by_proximity_after_60_ticks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        BlockPos peak = placeFormed(level, input);
        BlockPos master = peak.below();
        drop(level, AuraPylonBlockEntity.hover(master).add(1.5, 0, 0), crystal(level, TTAspects.AER));
        ServerPlayer player = TestSupport.player(helper, "g12b");
        helper.runAfterDelay(30, () -> {
            if (pylon(level, master).crystal().isEmpty()) {
                problems.add("the crystal was not caught");
            }
            Vec3 h = AuraPylonBlockEntity.hover(master);
            player.setPos(h.x + 0.5, h.y - 0.9, h.z);
            level.addFreshEntity(player);
            helper.runAfterDelay(25, () -> {
                walk(level, player);
                if (held(player) != 0) {
                    problems.add("the player took the crystal before the 60 tick delay was over");
                }
                helper.runAfterDelay(80, () -> {
                    walk(level, player);
                    if (held(player) != 1) {
                        problems.add("the player holds " + held(player) + " crystals after standing close for 100 ticks");
                    }
                    helper.runAfterDelay(12, () -> {
                        if (!pylon(level, master).crystal().isEmpty() || pylon(level, master).aspect() != null) {
                            problems.add("the column still holds the crystal a player took");
                        }
                        player.discard();
                        TestSupport.done(helper, problems);
                    });
                });
            });
        });
    }

    /** What a ticking player does (a fake one does not tick): touch every item entity within the vanilla pickup box. */
    private static void walk(ServerLevel level, ServerPlayer player) {
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(1.0, 0.5, 1.0))) {
            e.playerTouch(player);
        }
    }

    private static int held(ServerPlayer player) {
        int held = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (EssentiaCrystalAccess.isConfigured(player.getInventory().getItem(i))) {
                held += player.getInventory().getItem(i).getCount();
            }
        }
        return held;
    }

    private static int count(ServerLevel level, BlockPos around, net.minecraft.world.item.Item item) {
        int n = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(6))) {
            if (e.getItem().is(item)) {
                n += e.getItem().getCount();
            }
        }
        return n;
    }

    /** Breaking any part breaks every other part and drops each as its item; the held crystal drops as a plain item and its entity goes. */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 200)
    public static void pylon_breaking_any_part_breaks_the_whole_column(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper);
        var pylonItem = GBlocks.AURA_PYLON.get().asItem();
        var peakItem = GBlocks.PYLON_PEAK.get().asItem();
        for (int part = 0; part < 4; part++) {
            placeFormed(level, input);
            level.setBlock(input.above(part), Blocks.AIR.defaultBlockState(), 3);
            for (int i = 0; i < 4; i++) {
                if (i != part && !level.getBlockState(input.above(i)).isAir()) {
                    problems.add("part " + i + " is still standing after breaking part " + part);
                }
            }
            int pylons = count(level, input, pylonItem);
            int peaks = count(level, input, peakItem);
            int wantPylons = part == 3 ? 3 : 2;
            int wantPeaks = part == 3 ? 0 : 1;
            if (pylons != wantPylons || peaks != wantPeaks) {
                problems.add("breaking part " + part + " dropped " + pylons + " pylons and " + peaks + " peaks, expected " + wantPylons + " and " + wantPeaks);
            }
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(input).inflate(6))) {
                e.discard();
            }
        }
        // crystal held, master broken: it drops as a plain item
        BlockPos peak = placeFormed(level, input);
        BlockPos master = peak.below();
        drop(level, AuraPylonBlockEntity.hover(master).add(1.5, 0, 0), crystal(level, TTAspects.AER));
        helper.runAfterDelay(30, () -> {
            if (pylon(level, master).crystal().isEmpty()) {
                problems.add("the crystal was not caught");
            }
            level.setBlock(master, Blocks.AIR.defaultBlockState(), 3);
            List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, new AABB(master).inflate(4));
            long plain = items.stream().filter(e -> !(e instanceof PylonCrystalEntity) && EssentiaCrystalAccess.isConfigured(e.getItem())).count();
            long held = items.stream().filter(e -> e instanceof PylonCrystalEntity && !e.isRemoved()).count();
            if (plain != 1 || held != 0) {
                problems.add("expected one plain crystal drop and no held entity, found " + plain + " and " + held);
            }
            if (count(level, master, pylonItem) != 2 || count(level, master, peakItem) != 1) {
                problems.add("the other parts did not all drop");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Forming with more pylons below the three: the column forms and the extras break and drop (original marks them, finds no input). */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 100)
    public static void pylon_forms_with_extra_pylons_below_and_drops_them(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos input = input(helper).above(2);
        for (int i = 1; i <= 2; i++) {
            level.setBlock(input.below(i), GBlocks.AURA_PYLON.get().defaultBlockState(), 3);
        }
        BlockPos peak = place(level, input);
        ServerPlayer player = TestSupport.player(helper, "g12b");
        ItemStack wand = wand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        ResearchManager.complete(player, PylonColumn.RESEARCH);
        if (!strike(player, peak)) {
            problems.add("the click was not consumed");
        }
        if (!level.getBlockState(peak).getValue(PylonPeakBlock.FORMED) || role(level, peak.below(1)) != PylonRole.MASTER
                || role(level, peak.below(3)) != PylonRole.INPUT) {
            problems.add("the column did not form over five pylons");
        }
        if (!level.getBlockState(input.below()).isAir() || !level.getBlockState(input.below(2)).isAir()) {
            problems.add("the extra pylons below the input are still standing");
        }
        if (count(level, input, GBlocks.AURA_PYLON.get().asItem()) != 2) {
            problems.add("the extra pylons did not drop as items");
        }
        // a second column over a formed master is refused silently
        TestSupport.done(helper, problems);
    }

    /** The recipes and the research entry (place, parents, hidden, both recipes, the 1 x 4 x 1 construct and its cost) parse. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void pylon_recipes_and_research_parse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String key : new String[] {"aura_pylon", "pylon_peak"}) {
            var holder = level.getRecipeManager().byKey(id("arcane_workbench/" + key)).orElse(null);
            if (holder == null) {
                problems.add("recipe arcane_workbench/" + key + " is missing");
            }
        }
        var entries = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var entry = entries.get(id("aura_pylon"));
        if (entry == null) {
            problems.add("research gadomancy:aura_pylon is missing");
        } else {
            if (entry.column() != 0 || entry.row() != 9 || entry.complexity() != 2
                    || !entry.hasMeta(com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta.HIDDEN)) {
                problems.add("entry is at " + entry.column() + "," + entry.row() + " complexity " + entry.complexity() + " or not hidden");
            }
            List<ResourceLocation> parents = new ArrayList<>();
            entry.parents().forEach(p -> parents.add(p.id()));
            if (parents.size() != 2 || !parents.contains(id("aura_core"))
                    || !parents.contains(ResourceLocation.fromNamespaceAndPath("thaumaturge", "tubes"))) {
                problems.add("parents are " + parents);
            }
            if (entry.stages().size() != 2) {
                problems.add(entry.stages().size() + " stages");
            } else {
                var last = entry.stages().get(1);
                if (last.recipes().size() != 2) {
                    problems.add("stage 1 lists " + last.recipes().size() + " recipes");
                }
                var construct = last.construct().orElse(null);
                if (construct == null) {
                    problems.add("stage 1 has no construct");
                } else {
                    int total = construct.cost().entries().stream().mapToInt(e -> e.amount()).sum();
                    if (construct.cost().entries().size() != 6 || total != 900) {
                        problems.add("construct cost is " + total + " over " + construct.cost().entries().size() + " aspects");
                    }
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The entry waits for the fire-core flag besides its parents. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void pylon_research_waits_for_a_fire_core(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "g12a");
        var research = PlayerResearchAccess.of(player);
        if (ResearchUnlockConditions.passes(player, research, PylonResearch.ENTRY)) {
            problems.add("the entry's condition passes without a fire core");
        }
        PylonResearch.grant(player);
        if (!ResearchUnlockConditions.passes(player, PlayerResearchAccess.of(player), PylonResearch.ENTRY)) {
            problems.add("the entry's condition fails after a fire core was picked up");
        }
        TestSupport.done(helper, problems);
    }
}
