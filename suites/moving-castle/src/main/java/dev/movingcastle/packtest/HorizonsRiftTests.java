package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.planar.NodeHolds;
import dev.movingcastle.thaumichorizons.planar.PlanarMath;
import dev.movingcastle.thaumichorizons.planar.RiftBlockEntity;
import dev.movingcastle.thaumichorizons.planar.TransductionAmplifierBlock;
import dev.movingcastle.thaumichorizons.planar.TransductionAmplifierBlockEntity;
import dev.movingcastle.thaumichorizons.planar.VoidCraft;
import dev.movingcastle.thaumichorizons.planar.VortexAttenuatorBlock;
import dev.movingcastle.thaumichorizons.planar.VortexAttenuatorBlockEntity;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H7-1: the rift core (Planar Conduit, Transduction Amplifier, Planar Vortex, Vortex Attenuator, the void-craft dispatcher). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsRiftTests {
    private static final String BATCH = "horizons_h7_1_rift";

    private HorizonsRiftTests() {
    }

    private static ResourceLocation th(String path) {
        return ResourceLocation.fromNamespaceAndPath("thaumichorizons", path);
    }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static Holder<IAspect> aspect(ServerLevel level, String id) {
        return Aspects.resolve(level, ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", id)));
    }

    /** A node block with the given base, energized (the base becomes primals, the list with compounds is kept as the original). */
    private static BlockEntityNode energizedNode(ServerLevel level, BlockPos pos, AspectList base) {
        level.setBlock(pos, TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode node = (BlockEntityNode) level.getBlockEntity(pos);
        node.setAspects(base);
        node.setEnergized(true);
        return node;
    }

    private static BlockState amplifier(Direction toward, boolean powered) {
        return THPlanar.TRANSDUCTION_AMPLIFIER.get().defaultBlockState().setValue(TransductionAmplifierBlock.FACING, toward)
                .setValue(TransductionAmplifierBlock.POWERED, powered);
    }

    private static BlockState attenuator(Direction facing, boolean powered) {
        return THPlanar.VORTEX_ATTENUATOR.get().defaultBlockState().setValue(VortexAttenuatorBlock.FACING, facing)
                .setValue(VortexAttenuatorBlock.POWERED, powered);
    }

    /** Places a rift and runs its growth and its first full tick (the devices are eaten) without breaking blocks. */
    private static RiftBlockEntity grownRift(ServerLevel level, BlockPos pos, boolean creative) {
        level.setBlock(pos, (creative ? THPlanar.PLANAR_VORTEX_CREATIVE : THPlanar.PLANAR_VORTEX).get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        rift.setSettle(1000);
        for (int i = 0; i <= PlanarMath.GROWN; i++) {
            rift.tick(level, pos, 1 + i, false);
        }
        return rift;
    }

    private static void runAttenuator(ServerLevel level, BlockPos pos) {
        VortexAttenuatorBlockEntity.serverTick(level, pos, level.getBlockState(pos), (VortexAttenuatorBlockEntity) level.getBlockEntity(pos));
    }

    // ================================================================ pure functions
    @GameTest(template = "empty", batch = BATCH)
    public static void rift_numbers_are_the_originals(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (int beams = 0; beams <= 8; beams++) {
            int want = Math.max(0, 6 - beams);
            if (PlanarMath.hungerStep(beams) != want) {
                problems.add("hunger step at " + beams + " beams is " + PlanarMath.hungerStep(beams) + ", want " + want);
            }
        }
        if (PlanarMath.hungerStep(0) != 6 || PlanarMath.hungerStep(6) != 0) {
            problems.add("baseline: 0 beams must add 6 and 6 beams 0");
        }
        // collapse after 2400: simulate the count tick by tick and compare with the formula and the original's 392 ticks for no beam
        int[] beamCases = {0, 1, 3, 5};
        int[] want = {392, 471, 784, 2351};
        for (int i = 0; i < beamCases.length; i++) {
            int count = PlanarMath.GROWN;
            int ticks = 0;
            while (!PlanarMath.collapses(count) && ticks < 100000) {
                count += PlanarMath.hungerStep(beamCases[i]);
                ticks++;
            }
            if (ticks != want[i] || PlanarMath.ticksToCollapse(beamCases[i]) != want[i]) {
                problems.add(beamCases[i] + " beams: collapse after " + ticks + " ticks (formula " + PlanarMath.ticksToCollapse(beamCases[i]) + "), want " + want[i]);
            }
        }
        if (PlanarMath.ticksToCollapse(6) != -1 || PlanarMath.collapses(2400) || !PlanarMath.collapses(2401)) {
            problems.add("6 beams must never collapse; the count must pass 2400");
        }
        if (Math.abs(PlanarMath.pullStrength(0.0) - 1.0) > 1e-9 || PlanarMath.pullStrength(15.0) != 0.0 || Math.abs(PlanarMath.pullStrength(7.5) - 0.25) > 1e-9) {
            problems.add("pull strength is not (1 - d/15)^2");
        }
        if (Math.abs(PlanarMath.pullMultiplier(0) - 2.0) > 1e-9 || Math.abs(PlanarMath.pullMultiplier(3) - 1.0) > 1e-9 || PlanarMath.contactDamage(0) != 3.0F
                || PlanarMath.contactDamage(4) != 1.0F) {
            problems.add("pull multiplier or contact damage wrong");
        }
        if (PlanarMath.eatOneIn(0) != 1 || PlanarMath.eatOneIn(4) != 4) {
            problems.add("block eating chance is 1 in max(1, beams)");
        }
        // the attenuator ray: first thing within 10 cells wins; a blocker before the target hides it; nothing beyond range
        var target5 = PlanarMath.firstTarget(10, i -> i == 5 ? PlanarMath.Cell.TARGET : PlanarMath.Cell.EMPTY);
        var blocked = PlanarMath.firstTarget(10, i -> i == 3 ? PlanarMath.Cell.BLOCKER : i == 5 ? PlanarMath.Cell.TARGET : PlanarMath.Cell.EMPTY);
        var far = PlanarMath.firstTarget(10, i -> i == 11 ? PlanarMath.Cell.TARGET : PlanarMath.Cell.EMPTY);
        var edge = PlanarMath.firstTarget(10, i -> i == 10 ? PlanarMath.Cell.TARGET : PlanarMath.Cell.EMPTY);
        var adjacent = PlanarMath.firstTarget(10, i -> i == 1 ? PlanarMath.Cell.TARGET : PlanarMath.Cell.BLOCKER);
        if (target5 != 5 || blocked != 0 || far != 0 || edge != 10 || adjacent != 1) {
            problems.add("attenuator ray: target " + target5 + ", blocked " + blocked + ", beyond range " + far + ", at the edge " + edge + ", adjacent " + adjacent);
        }
        if (!PlanarMath.makesRift(4) || PlanarMath.makesRift(3) || !PlanarMath.leaksFlux(3) || PlanarMath.leaksFlux(2) || !PlanarMath.zapsNearby(2)
                || PlanarMath.zapsNearby(1)) {
            problems.add("amplifier thresholds: 2 zap, 3 flux, 4 rift");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ the Transduction Amplifier
    @GameTest(template = "big", batch = BATCH)
    public static void amplifier_boost_follows_the_signal_and_the_block(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos nodePos = at(helper, 7, 3, 7);
        BlockPos ampPos = nodePos.east();
        Holder<IAspect> aer = aspect(level, "aer");
        Holder<IAspect> ignis = aspect(level, "ignis");
        BlockEntityNode node = energizedNode(level, nodePos, AspectList.of(new AspectInstance(aer, 5), new AspectInstance(ignis, 4)));
        if (node.getAspectsBase().amountOf(aer) != 5 || node.getAspects().amountOf(aer) != 5) {
            problems.add("baseline: the node starts with " + node.getAspectsBase().amountOf(aer) + " base air");
        }
        if (!amplifier(Direction.WEST, false).canSurvive(level, ampPos) || amplifier(Direction.EAST, false).canSurvive(level, ampPos)) {
            problems.add("an amplifier survives only with its face on the node");
        }
        BlockPos plainNode = at(helper, 3, 3, 3);
        level.setBlock(plainNode, TTBlocks.NODE.get().defaultBlockState(), 3);
        if (amplifier(Direction.WEST, false).canSurvive(level, plainNode.east())) {
            problems.add("an amplifier survives against a node that is not energized");
        }
        // unpowered: nothing
        level.setBlock(ampPos, amplifier(Direction.WEST, false), 3);
        TransductionAmplifierBlockEntity amp = (TransductionAmplifierBlockEntity) level.getBlockEntity(ampPos);
        if (amp.isActivated() || node.getAspectsBase().amountOf(aer) != 5) {
            problems.add("an unpowered amplifier changed the node");
        }
        // the signal: +10 base per aspect, the stock follows
        level.setBlock(ampPos, amplifier(Direction.WEST, true), 3);
        amp.refresh();
        if (!amp.isActivated() || node.getAspectsBase().amountOf(aer) != 15 || node.getAspectsBase().amountOf(ignis) != 14
                || node.getAspects().amountOf(aer) != 15) {
            problems.add("powered: active " + amp.isActivated() + ", base air " + node.getAspectsBase().amountOf(aer) + ", ignis " + node.getAspectsBase().amountOf(ignis)
                    + ", stock air " + node.getAspects().amountOf(aer) + " (want 15, 14, 15)");
        }
        amp.refresh();
        if (node.getAspectsBase().amountOf(aer) != 15) {
            problems.add("a second refresh boosted again: " + node.getAspectsBase().amountOf(aer));
        }
        // the signal goes: the boost goes
        level.setBlock(ampPos, amplifier(Direction.WEST, false), 3);
        amp.refresh();
        if (amp.isActivated() || node.getAspectsBase().amountOf(aer) != 5 || node.getAspectsBase().amountOf(ignis) != 4 || node.getAspects().amountOf(aer) != 5) {
            problems.add("unpowered: base air " + node.getAspectsBase().amountOf(aer) + ", stock " + node.getAspects().amountOf(aer) + " (want 5)");
        }
        // a powered amplifier placed fresh starts by itself, and breaking it takes its 10 back
        level.removeBlock(ampPos, false);
        level.setBlock(ampPos, amplifier(Direction.WEST, true), 3);
        level.getBlockState(ampPos).tick(level, ampPos, level.random);   // the tick the placement schedules
        if (node.getAspectsBase().amountOf(aer) != 15) {
            problems.add("a powered amplifier placed fresh did not start: " + node.getAspectsBase().amountOf(aer));
        }
        level.removeBlock(ampPos, false);
        if (node.getAspectsBase().amountOf(aer) != 5 || node.getAspectsBase().amountOf(ignis) != 4) {
            problems.add("breaking it left base air " + node.getAspectsBase().amountOf(aer));
        }
        // the energized node going takes a fresh amplifier with it
        level.setBlock(ampPos, amplifier(Direction.WEST, false), 3);
        level.setBlock(nodePos, Blocks.AIR.defaultBlockState(), 3);
        if (!level.getBlockState(ampPos).isAir()) {
            problems.add("the amplifier stayed after its node was removed");
        }
        level.setBlock(plainNode, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void fourth_amplifier_makes_the_rift_with_the_compound_aspects(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos nodePos = at(helper, 7, 4, 7);
        Holder<IAspect> humanus = aspect(level, "humanus");
        Holder<IAspect> aer = aspect(level, "aer");
        BlockEntityNode node = energizedNode(level, nodePos, AspectList.of(new AspectInstance(humanus, 20), new AspectInstance(aer, 10)));
        if (node.getAspectsBase().amountOf(humanus) != 0) {
            problems.add("baseline: the energized base still holds the compound (" + node.getAspectsBase().amountOf(humanus) + "), the test cannot tell the lists apart");
        }
        if (node.getAspectsBaseOriginal() == null || node.getAspectsBaseOriginal().amountOf(humanus) != 20) {
            problems.add("the original base list is not there");
        }
        Direction[] sides = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        List<TransductionAmplifierBlockEntity> amps = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            BlockPos p = nodePos.relative(sides[i]);
            level.setBlock(p, amplifier(sides[i].getOpposite(), true), 3);
            amps.add((TransductionAmplifierBlockEntity) level.getBlockEntity(p));
            amps.get(i).refresh();
            int active = TransductionAmplifierBlockEntity.activeSides(level, nodePos);
            if (active != i + 1) {
                problems.add("after " + (i + 1) + " amplifiers " + active + " count as active");
            }
            if (i < 3 && !level.getBlockState(nodePos).is(TTBlocks.NODE.get())) {
                problems.add("the node turned into something after only " + (i + 1) + " amplifiers");
            }
        }
        amps.get(3).effects(level, nodePos.relative(sides[3]));
        if (!level.getBlockState(nodePos).is(THPlanar.PLANAR_VORTEX.get()) || !(level.getBlockEntity(nodePos) instanceof RiftBlockEntity rift)) {
            problems.add("the fourth amplifier did not replace the node: " + level.getBlockState(nodePos));
        } else {
            if (rift.aspects().amountOf(humanus) != 20 || rift.aspects().amountOf(aer) != 10) {
                problems.add("the rift holds " + rift.aspects() + ", want humanus 20 and aer 10 (the node's original list)");
            }
            // the amplifiers stay until the cube is eaten (50 ticks later), not when the node is replaced
            for (int i = 0; i < 4; i++) {
                if (!level.getBlockState(nodePos.relative(sides[i])).is(THPlanar.TRANSDUCTION_AMPLIFIER.get())) {
                    problems.add("amplifier " + i + " vanished with the node instead of with the cube");
                }
            }
            // the cube: everything around it goes when it opens, unbreakable blocks included
            BlockPos far = nodePos.offset(2, 2, -2);
            BlockPos keep = nodePos.offset(-2, -2, 2);
            level.setBlock(far, Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(keep, Blocks.BEDROCK.defaultBlockState(), 3);
            level.setBlock(nodePos.offset(3, 0, 0), Blocks.STONE.defaultBlockState(), 3);
            // the original's behaviour (unbreakable blocks included) is the unrestricted switch since the launch audit (HorizonsRiftClaimTests covers the default)
            boolean wasOn = dev.movingcastle.thaumichorizons.planar.RiftConfig.unrestrictedEating();
            int eaten;
            try {
                dev.movingcastle.thaumichorizons.planar.RiftConfig.setUnrestrictedEating(true);
                eaten = rift.eatDevices(level, nodePos);
            } finally {
                dev.movingcastle.thaumichorizons.planar.RiftConfig.setUnrestrictedEating(wasOn);
            }
            if (eaten < 5 || !level.getBlockState(far).isAir() || !level.getBlockState(keep).isAir() || !level.getBlockState(nodePos.offset(3, 0, 0)).is(Blocks.STONE)
                    || !level.getBlockState(nodePos.relative(sides[0])).isAir()
                    || !level.getBlockState(nodePos).is(THPlanar.PLANAR_VORTEX.get())) {
                problems.add("eating the cube: ate " + eaten + ", corner " + level.getBlockState(far) + ", bedrock " + level.getBlockState(keep) + ", beyond "
                        + level.getBlockState(nodePos.offset(3, 0, 0)));
            }
        }
        if (node.getAspectsBase().amountOf(aer) > 10) {
            problems.add("the node was left boosted");
        }
        level.setBlock(nodePos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(nodePos.offset(3, 0, 0), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(nodePos.offset(-2, -2, 2), Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    // ================================================================ the rift
    @GameTest(template = "big", batch = BATCH, timeoutTicks = 200)
    public static void rift_grows_eats_and_collapses_on_time(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 7, 4, 7);
        BlockPos stone = pos.offset(1, 1, 1);
        level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pos, THPlanar.PLANAR_VORTEX.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        if (rift.count() != 0 || rift.isStable() || rift.settle() <= 0) {
            problems.add("a new rift: count " + rift.count() + ", stable " + rift.isStable() + ", settle " + rift.settle());
        }
        rift.setSettle(1000);
        for (int i = 1; i <= PlanarMath.GROWN; i++) {
            rift.tick(level, pos, i, false);
        }
        if (rift.count() != PlanarMath.GROWN || rift.hasAte() || !level.getBlockState(stone).is(Blocks.STONE)) {
            problems.add("grown after 50 ticks: count " + rift.count() + ", ate " + rift.hasAte());
        }
        rift.tick(level, pos, 51, false);
        if (!rift.hasAte() || !level.getBlockState(stone).isAir()) {
            problems.add("at full size it did not eat the device next to it");
        }
        rift.setSettle(0);
        int ticks = 0;
        while (!rift.isCollapsing() && ticks < 5000) {
            rift.tick(level, pos, 1000 + ticks, false);
            ticks++;
        }
        if (ticks != 392) {
            problems.add("with no beam it began collapsing after " + ticks + " ticks, want 392 (count += 6 until it passes 2400)");
        }
        for (int i = 0; i < PlanarMath.COLLAPSE_TICKS; i++) {
            rift.tick(level, pos, 5000 + i, false);
        }
        if (!level.getBlockState(pos).is(THPlanar.PLANAR_VORTEX.get())) {
            problems.add("the rift was gone after 25 collapse ticks (it goes after 26)");
        }
        rift.tick(level, pos, 6000, false);
        if (!level.getBlockState(pos).isAir()) {
            problems.add("the rift is still there after its collapse");
        }
        // three beams stretch it to 784 ticks
        RiftBlockEntity held = grownRift(level, pos, false);
        held.setSettle(0);
        for (int i = 0; i < 3; i++) {
            held.addBeamer(pos.offset(3 + i, 0, 0));
        }
        int t3 = 0;
        while (!held.isCollapsing() && t3 < 5000) {
            held.tick(level, pos, 1000 + t3, false);
            t3++;
        }
        if (t3 != 784) {
            problems.add("with 3 beams it began collapsing after " + t3 + " ticks, want 784");
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        // six beams: stable, the count never moves; a beam lost: hungry again
        RiftBlockEntity stable = grownRift(level, pos, false);
        stable.setSettle(0);
        for (int i = 0; i < 6; i++) {
            stable.addBeamer(pos.offset(3 + i, 0, 0));
        }
        for (int i = 0; i < 3000; i++) {
            stable.tick(level, pos, 20 + i, false);
        }
        if (!stable.isStable() || stable.count() != PlanarMath.GROWN || stable.isCollapsing()) {
            problems.add("six beams: stable " + stable.isStable() + ", count " + stable.count() + ", collapsing " + stable.isCollapsing());
        }
        stable.removeBeamer(pos.offset(3, 0, 0));
        stable.tick(level, pos, 4000, false);
        if (stable.isStable() || stable.count() != PlanarMath.GROWN + 1) {
            problems.add("five beams: stable " + stable.isStable() + ", count " + stable.count() + " (want 51 after one tick)");
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        // the creative rift never hungers, never eats
        BlockPos creativeStone = pos.offset(1, 0, 0);
        level.setBlock(creativeStone, Blocks.STONE.defaultBlockState(), 3);
        RiftBlockEntity cheat = grownRift(level, pos, true);
        cheat.setSettle(0);
        for (int i = 0; i < 3000; i++) {
            cheat.tick(level, pos, 20 + i, false);
        }
        if (cheat.count() != PlanarMath.GROWN || cheat.isCollapsing() || !cheat.isStable() || !level.getBlockState(creativeStone).is(Blocks.STONE)) {
            problems.add("creative rift: count " + cheat.count() + ", collapsing " + cheat.isCollapsing() + ", stone " + level.getBlockState(creativeStone));
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(creativeStone, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void hungry_rift_pulls_hurts_and_spares_creative_players(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 7, 3, 7);
        RiftBlockEntity rift = grownRift(level, pos, false);
        rift.setSettle(0);
        Mob far0 = helper.spawnWithNoFreeWill(EntityType.COW, 12, 3, 7);
        far0.setNoGravity(true);
        far0.setDeltaMovement(Vec3.ZERO);
        rift.tick(level, pos, 100, false);
        double pull0 = -far0.getDeltaMovement().x;
        if (pull0 <= 0.0) {
            problems.add("a cow 5 blocks away was not pulled toward the rift (dx " + far0.getDeltaMovement().x + ")");
        }
        // five beams pull far less than none
        for (int i = 0; i < 5; i++) {
            rift.addBeamer(pos.offset(3 + i, 0, 0));
        }
        far0.setDeltaMovement(Vec3.ZERO);
        rift.tick(level, pos, 101, false);
        double pull5 = -far0.getDeltaMovement().x;
        if (!(pull5 > 0.0) || !(pull0 > pull5 * 2.0)) {
            problems.add("pull with no beam " + pull0 + " versus five beams " + pull5 + " (want at least twice as much)");
        }
        for (int i = 0; i < 5; i++) {
            rift.removeBeamer(pos.offset(3 + i, 0, 0));
        }
        // contact: 3 damage with no beam
        Mob near = helper.spawnWithNoFreeWill(EntityType.COW, 8, 3, 7);
        near.setNoGravity(true);
        near.setPos(Vec3.atCenterOf(pos).add(0.5, -0.4, 0.0));
        float before = near.getHealth();
        rift.tick(level, pos, 102, false);
        if (near.getHealth() >= before || near.getHealth() < before - 3.5F) {
            problems.add("contact damage: " + before + " -> " + near.getHealth() + " (want 3 less)");
        }
        // a creative player is left alone
        ServerPlayer p = TestSupport.player(helper, "h71");
        p.setGameMode(GameType.CREATIVE);
        p.setPos(Vec3.atCenterOf(pos).add(5.0, -0.5, 0.0));
        p.setDeltaMovement(Vec3.ZERO);
        rift.tick(level, pos, 103, false);
        if (p.getDeltaMovement().x != 0.0) {
            problems.add("a creative player was pulled: " + p.getDeltaMovement().x);
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    // ================================================================ the dispatcher and the wand
    @GameTest(template = "big", batch = BATCH)
    public static void dispatcher_claims_items_only_when_stable(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 7, 3, 7);
        int[] claimed = {0};
        VoidCraft.Handler handler = new VoidCraft.Handler() {
            @Override
            public boolean claims(ItemStack stack) {
                return stack.is(Items.DEBUG_STICK);
            }

            @Override
            public void handle(ServerLevel l, RiftBlockEntity rift, ItemEntity item) {
                claimed[0]++;
                item.discard();
                rift.store(new ItemStack(Items.EMERALD));
            }
        };
        if (VoidCraft.handlerCount() != 5) {
            problems.add("H7-5 ships five handlers (pearl, putty, wisps, crystal wand, voidling), found " + VoidCraft.handlerCount());
        }
        VoidCraft.register(handler);
        try {
            RiftBlockEntity rift = grownRift(level, pos, false);
            ItemEntity stick = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Items.DEBUG_STICK));
            stick.setNoGravity(true);
            stick.setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(stick);
            rift.tick(level, pos, 20, false);
            if (claimed[0] != 0 || !stick.isAlive()) {
                problems.add("a hungry rift claimed an item");
            }
            for (int i = 0; i < 6; i++) {
                rift.addBeamer(pos.offset(3 + i, 0, 0));
            }
            rift.setSettle(0);
            rift.tick(level, pos, 21, false);
            if (claimed[0] != 0) {
                problems.add("a stable rift claimed an item off the 10 tick beat");
            }
            rift.tick(level, pos, 30, false);
            if (claimed[0] != 1 || stick.isAlive() || rift.items().size() != 1 || !rift.items().get(0).is(Items.EMERALD)) {
                problems.add("a stable rift on the beat: claimed " + claimed[0] + ", item alive " + stick.isAlive() + ", stored " + rift.items());
            }
            // a plane already made: nothing more is claimed
            rift.setCreatedDimension(true);
            ItemEntity second = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Items.DEBUG_STICK));
            second.setNoGravity(true);
            level.addFreshEntity(second);
            rift.tick(level, pos, 40, false);
            if (claimed[0] != 1 || !second.isAlive()) {
                problems.add("a rift that made its plane still claimed an item");
            }
            second.discard();
            // an item outside the 3x3x3 is left alone
            rift.setCreatedDimension(false);
            ItemEntity outside = new ItemEntity(level, pos.getX() + 3.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Items.DEBUG_STICK));
            outside.setNoGravity(true);
            level.addFreshEntity(outside);
            rift.tick(level, pos, 50, false);
            if (claimed[0] != 1 || !outside.isAlive()) {
                problems.add("an item 3 blocks away was claimed");
            }
            outside.discard();
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        } finally {
            VoidCraft.unregister(handler);
        }
        if (VoidCraft.handlerCount() != 5) {
            problems.add("the test handler was not removed");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void wand_click_pops_stored_items_one_at_a_time(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        level.setBlock(pos, THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        rift.store(new ItemStack(Items.EMERALD));
        rift.store(new ItemStack(Items.DIAMOND));
        ServerPlayer p = TestSupport.player(helper, "h72");
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5, 0.0F, 0.0F);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        ItemStack dirt = new ItemStack(Items.DIRT);
        level.getBlockState(pos).useItemOn(dirt, level, p, InteractionHand.MAIN_HAND, hit);
        if (rift.items().size() != 2) {
            problems.add("a click with dirt popped something");
        }
        ItemStack wand = TestSupport.fullWand();
        level.getBlockState(pos).useItemOn(wand, level, p, InteractionHand.MAIN_HAND, hit);
        List<ItemEntity> first = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0));
        if (rift.items().size() != 1 || first.size() != 1 || !first.get(0).getItem().is(Items.EMERALD)) {
            problems.add("first wand click: stored " + rift.items().size() + ", popped " + first.size());
        }
        level.getBlockState(pos).useItemOn(wand, level, p, InteractionHand.MAIN_HAND, hit);
        level.getBlockState(pos).useItemOn(wand, level, p, InteractionHand.MAIN_HAND, hit);
        List<ItemEntity> all = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0));
        if (!rift.items().isEmpty() || all.size() != 2) {
            problems.add("after three wand clicks: stored " + rift.items().size() + ", popped " + all.size() + " (want 0 and 2)");
        }
        all.forEach(ItemEntity::discard);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void hand_placed_rift_holds_one_to_four_random_aspects(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        int nonEmpty = 0;
        for (int i = 0; i < 200; i++) {
            AspectList list = dev.movingcastle.thaumichorizons.planar.RiftBlock.randomAspects(level, level.random);
            if (list.size() > 4) {
                problems.add("a hand-placed rift got " + list.size() + " aspects");
            }
            for (AspectInstance e : list.entries()) {
                if (e.amount() < 1 || e.amount() > 4 * 29) {
                    problems.add("amount " + e.amount() + " is outside 1-116 (up to 29 per roll, four rolls that may repeat an aspect)");
                }
            }
            if (!list.isEmpty()) {
                nonEmpty++;
            }
        }
        if (nonEmpty < 100) {
            problems.add("only " + nonEmpty + " of 200 rolls gave any aspect");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ the Vortex Attenuator
    @GameTest(template = "big", batch = BATCH)
    public static void attenuator_holds_a_hungry_node_normal_and_gives_it_back(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        NodeHolds.clear();
        BlockPos nodePos = at(helper, 9, 3, 7);
        BlockPos attPos = nodePos.west(4);
        BlockPos att2Pos = nodePos.north(3);
        level.setBlock(nodePos, TTBlocks.NODE.get().defaultBlockState(), 3);
        BlockEntityNode node = (BlockEntityNode) level.getBlockEntity(nodePos);
        node.setNodeType(NodeType.HUNGRY);
        // nothing runs between these lines: the node never gets a tick of being hungry
        level.setBlock(attPos, attenuator(Direction.EAST, false), 3);
        runAttenuator(level, attPos);
        if (node.getNodeType() != NodeType.HUNGRY || NodeHolds.size() != 0) {
            problems.add("an unpowered attenuator held the node: " + node.getNodeType());
        }
        // a stone in the way hides it
        BlockPos block = attPos.east(2);
        level.setBlock(block, Blocks.STONE.defaultBlockState(), 3);
        if (VortexAttenuatorBlockEntity.findTarget(level, attPos, attenuator(Direction.EAST, true), null) != null) {
            problems.add("the beam saw through a stone block");
        }
        level.setBlock(block, Blocks.AIR.defaultBlockState(), 3);
        if (!nodePos.equals(VortexAttenuatorBlockEntity.findTarget(level, attPos, attenuator(Direction.EAST, true), null))) {
            problems.add("the beam did not find the hungry node 4 blocks away");
        }
        // aimed away: nothing
        if (VortexAttenuatorBlockEntity.findTarget(level, attPos, attenuator(Direction.WEST, true), null) != null) {
            problems.add("an attenuator aimed away found a target");
        }
        // powered: held at NORMAL
        level.setBlock(attPos, attenuator(Direction.EAST, true), 3);
        runAttenuator(level, attPos);
        if (node.getNodeType() != NodeType.NORMAL || !NodeHolds.isHeld(level, nodePos)) {
            problems.add("a powered attenuator did not hold the node: " + node.getNodeType());
        }
        // a second attenuator joins; the node stays held until both are gone
        level.setBlock(att2Pos, attenuator(Direction.SOUTH, true), 3);
        runAttenuator(level, att2Pos);
        if (node.getNodeType() != NodeType.NORMAL) {
            problems.add("two attenuators: " + node.getNodeType());
        }
        level.setBlock(attPos, attenuator(Direction.EAST, false), 3);
        ((VortexAttenuatorBlockEntity) level.getBlockEntity(attPos)).wake();
        runAttenuator(level, attPos);
        if (node.getNodeType() != NodeType.NORMAL) {
            problems.add("switching one of two off released the node: " + node.getNodeType());
        }
        // the last one is removed: the hunger comes back
        level.removeBlock(att2Pos, false);
        if (node.getNodeType() != NodeType.HUNGRY || NodeHolds.size() != 0) {
            problems.add("removing the last attenuator: " + node.getNodeType() + ", holds " + NodeHolds.size());
        }
        // powered off restores it too
        level.setBlock(attPos, attenuator(Direction.EAST, true), 3);
        ((VortexAttenuatorBlockEntity) level.getBlockEntity(attPos)).wake();
        runAttenuator(level, attPos);
        if (node.getNodeType() != NodeType.NORMAL) {
            problems.add("re-powering did not hold the node again");
        }
        level.setBlock(attPos, attenuator(Direction.EAST, false), 3);
        ((VortexAttenuatorBlockEntity) level.getBlockEntity(attPos)).wake();
        runAttenuator(level, attPos);
        if (node.getNodeType() != NodeType.HUNGRY) {
            problems.add("cutting the signal did not restore the hunger: " + node.getNodeType());
        }
        // an unload (the block entity is removed from the world) restores it
        level.setBlock(attPos, attenuator(Direction.EAST, true), 3);
        ((VortexAttenuatorBlockEntity) level.getBlockEntity(attPos)).wake();
        runAttenuator(level, attPos);
        VortexAttenuatorBlockEntity be = (VortexAttenuatorBlockEntity) level.getBlockEntity(attPos);
        be.setRemoved();
        if (node.getNodeType() != NodeType.HUNGRY) {
            problems.add("unloading the attenuator left the node " + node.getNodeType());
        }
        level.removeBlock(attPos, false);
        // a node the host re-typed while it was held keeps the host's type
        level.setBlock(attPos, attenuator(Direction.EAST, true), 3);
        ((VortexAttenuatorBlockEntity) level.getBlockEntity(attPos)).wake();
        runAttenuator(level, attPos);
        node.setNodeType(NodeType.TAINTED);
        level.removeBlock(attPos, false);
        if (node.getNodeType() != NodeType.TAINTED) {
            problems.add("a re-typed node was overwritten: " + node.getNodeType());
        }
        // a node that is not hungry is not a target: the beam stops at it
        node.setNodeType(NodeType.NORMAL);
        level.setBlock(attPos, attenuator(Direction.EAST, true), 3);
        runAttenuator(level, attPos);
        if (NodeHolds.size() != 0 || ((VortexAttenuatorBlockEntity) level.getBlockEntity(attPos)).target() != null) {
            problems.add("a normal node was held");
        }
        level.setBlock(attPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(nodePos, Blocks.AIR.defaultBlockState(), 3);
        NodeHolds.clear();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void six_attenuators_hold_a_rift_stable(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 7, 4, 7);
        RiftBlockEntity rift = grownRift(level, pos, false);
        rift.setSettle(0);
        Direction[] dirs = Direction.values();
        List<BlockPos> attenuators = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            BlockPos p = pos.relative(dirs[i], 3);
            attenuators.add(p);
            level.setBlock(p, attenuator(dirs[i].getOpposite(), true), 3);
            runAttenuator(level, p);
            if (rift.beams() != i + 1) {
                problems.add("after " + (i + 1) + " attenuators the rift counts " + rift.beams() + " beams");
            }
        }
        if (!rift.isStable()) {
            problems.add("six attenuators did not hold the rift");
        }
        // scanning again does not count a beam twice
        for (BlockPos p : attenuators) {
            ((VortexAttenuatorBlockEntity) level.getBlockEntity(p)).wake();
            runAttenuator(level, p);
        }
        if (rift.beams() != 6) {
            problems.add("a rescan changed the beam count to " + rift.beams());
        }
        // an unpowered attenuator is not a beam
        level.setBlock(attenuators.get(0), attenuator(dirs[0].getOpposite(), false), 3);
        ((VortexAttenuatorBlockEntity) level.getBlockEntity(attenuators.get(0))).wake();
        runAttenuator(level, attenuators.get(0));
        if (rift.beams() != 5 || rift.isStable()) {
            problems.add("one attenuator switched off: " + rift.beams() + " beams, stable " + rift.isStable());
        }
        level.setBlock(attenuators.get(1), Blocks.AIR.defaultBlockState(), 3);
        if (rift.beams() != 4) {
            problems.add("one attenuator removed: " + rift.beams() + " beams");
        }
        for (BlockPos p : attenuators) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    // ================================================================ wisp essence (H7-1b)
    @GameTest(template = "big", batch = BATCH)
    public static void a_wisp_drops_wisp_essence_of_its_aspect(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Holder<IAspect> ignis = aspect(level, "ignis");
        BlockPos at = at(helper, 7, 2, 7);
        var wisp = com.leclowndu93150.thaumaturge.registry.TTEntities.WISP.get().create(level);
        wisp.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        wisp.setAspect(ResourceLocation.fromNamespaceAndPath("thaumaturge", "ignis"));
        level.addFreshEntity(wisp);
        wisp.die(level.damageSources().generic());
        int essence = 0;
        int crystals = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3.0))) {
            if (e.getItem().is(THPlanar.WISP_ESSENCE.get())) {
                var a = dev.movingcastle.thaumichorizons.item.WispEssenceItem.aspectOf(e.getItem());
                if (a == null || !a.equals(ignis)) {
                    problems.add("the essence holds " + a + ", want ignis");
                }
                var held = e.getItem().get(dev.movingcastle.thaumichorizons.registry.THDataComponents.WISP_ASPECT.get());
                if (held == null || held.amount() != 2) {
                    problems.add("the essence holds amount " + (held == null ? "none" : held.amount()) + ", want 2");
                }
                var looked = com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess.of(e.getItem());
                if (looked.size() != 2 || looked.amountOf(ignis) != 2 || looked.amountOf(aspect(level, "auram")) != 2) {
                    problems.add("the essence reads " + looked + ", want ignis 2, auram 2");
                }
                var auramStack = dev.movingcastle.thaumichorizons.item.WispEssenceItem.of(aspect(level, "auram"), 1);
                var auramLook = com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess.of(auramStack);
                if (auramLook.size() != 1 || auramLook.amountOf(aspect(level, "auram")) != 4) {
                    problems.add("an auram essence reads " + auramLook + ", want auram 4");
                }
                essence += e.getItem().getCount();
            } else if (e.getItem().is(TTItems.ESSENTIA_CRYSTAL.get())) {
                crystals += e.getItem().getCount();
            }
            e.discard();
        }
        if (essence != 1 || crystals != 0) {
            problems.add("the wisp dropped " + essence + " wisp essence and " + crystals + " crystals, want 1 and 0");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void wisp_essence_is_tagged_and_the_conduit_and_shard_take_it(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ItemStack aer = dev.movingcastle.thaumichorizons.item.WispEssenceItem.of(aspect(level, "aer"), 1);
        if (!aer.is(net.minecraft.tags.ItemTags.create(ResourceLocation.fromNamespaceAndPath("c", "wisp_essences")))) {
            problems.add("wisp essence is not in c:wisp_essences");
        }
        var recipe = level.getRecipeManager().byKey(th("arcane_workbench/planar_conduit"));
        if (recipe.isEmpty()) {
            problems.add("the conduit recipe is missing");
        } else {
            boolean takesEssence = recipe.get().value().getIngredients().stream().anyMatch(i -> i.test(aer));
            boolean takesCrystal = recipe.get().value().getIngredients().stream()
                    .anyMatch(i -> i.test(com.leclowndu93150.thaumaturge.content.taint.item.EssentiaCrystalFactory.of(aspect(level, "aer"), 1)));
            if (!takesEssence || takesCrystal) {
                problems.add("the conduit recipe takes essence " + takesEssence + " and crystal " + takesCrystal + ", want true and false");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Part 3 retrofit: Forbidden Magic's Euclidaisy drop and Concilium's four wisp recipes pick wisp essence when Horizons is loaded (it is, here). */
    @GameTest(template = "empty", batch = BATCH)
    public static void other_mods_use_wisp_essence_when_horizons_is_loaded(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ItemStack drop = dev.visfox.forbiddenreforged.integration.thaumaturge.WispEssenceDrop.of(aspect(level, "ignis"));
        var aspect = dev.movingcastle.thaumichorizons.item.WispEssenceItem.aspectOf(drop);
        if (!drop.is(THPlanar.WISP_ESSENCE.get()) || aspect == null || !aspect.equals(aspect(level, "ignis")) || drop.getCount() != 1) {
            problems.add("the Euclidaisy drop is " + drop);
        }
        for (String key : List.of("taint_animation_focus", "ring_of_blustering_light", "thaumaturge_drum", "ethereal_manipulator_focus")) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "infusion/" + key);
            ResourceLocation fallback = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "infusion/" + key + "_no_horizons");
            if (level.getRecipeManager().byKey(id).isEmpty()) {
                problems.add(key + ": the wisp variant did not load");
            } else {
                String text = "";
                var res = level.getServer().getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "recipe/infusion/" + key + ".json"));
                try (var in = new InputStreamReader(res.orElseThrow().open())) {
                    text = JsonParser.parseReader(in).toString();
                } catch (java.io.IOException ex) {
                    problems.add(key + ": " + ex);
                }
                if (!text.contains("thaumichorizons:wisp_essence") || text.contains("thaumaturge:essentia_crystal")) {
                    problems.add(key + ": the loaded recipe does not use wisp essence only");
                }
            }
            if (level.getRecipeManager().byKey(fallback).isPresent()) {
                problems.add(key + ": the crystal fallback loaded although Horizons is present");
            }
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ data
    @GameTest(template = "empty", batch = BATCH)
    public static void recipes_and_research_are_loaded(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        for (String id : List.of("arcane_workbench/planar_conduit", "arcane_workbench/transduction_amplifier", "infusion/vortex_attenuator")) {
            if (level.getRecipeManager().byKey(th(id)).isEmpty()) {
                problems.add("recipe " + id + " is not loaded");
            }
        }
        var resources = level.getServer().getResourceManager();
        Object[][] entries = {{"planar_theory", 10, 8, 0}, {"transduction_amplifier", 12, 6, 0}, {"vortex_stabilizer", 12, 10, 0}, {"planar_rift", 14, 8, 3}};
        for (Object[] e : entries) {
            var res = resources.getResource(th("thaumaturge/research_entry/" + e[0] + ".json"));
            if (res.isEmpty()) {
                problems.add("research entry " + e[0] + " is not loaded");
                continue;
            }
            try (var in = new InputStreamReader(res.get().open())) {
                JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
                if (json.get("column").getAsInt() != (int) e[1] || json.get("row").getAsInt() != (int) e[2]) {
                    problems.add(e[0] + " is at " + json.get("column") + "," + json.get("row") + ", want " + e[1] + "," + e[2]);
                }
                int warp = json.getAsJsonArray("stages").get(0).getAsJsonObject().has("warp")
                        ? json.getAsJsonArray("stages").get(0).getAsJsonObject().get("warp").getAsInt() : 0;
                if (warp != (int) e[3]) {
                    problems.add(e[0] + " warp " + warp + ", want " + e[3]);
                }
            } catch (java.io.IOException ex) {
                problems.add(e[0] + ": " + ex);
            }
        }
        for (String block : List.of("planar_vortex", "planar_vortex_creative", "transduction_amplifier", "vortex_attenuator")) {
            if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(th(block))) {
                problems.add("block " + block + " is not registered");
            }
        }
        if (!net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(th("planar_vortex_hum"))) {
            problems.add("the vortex hum is not registered");
        }
        TestSupport.done(helper, problems);
    }
}
