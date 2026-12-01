package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.entity.EntityFluxRift;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.movingcastle.thaumicconcilium.block.DestabilizedCrystalBlockEntity;
import dev.movingcastle.thaumicconcilium.block.HexBlockEntity;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.rift.ConciliumRifts;
import dev.movingcastle.thaumicconcilium.rift.Hexes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * Phase 6a: spatial rifts on Thaumaturge's flux rifts, the Hex and lesser hex, transmutation, the Vis Condenser and the
 * destabilized crystal, run through the mod's own code. Uses the test-only rift recipe {@code packtest:rift_test}
 * (a stick and 5 aer becomes a diamond).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class RiftTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation AER = ResourceLocation.fromNamespaceAndPath("thaumaturge", "aer");
    private static int players;

    private RiftTests() {
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(("rift-" + players).getBytes()), "rift_" + players++));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        return player;
    }

    private static void finish(GameTestHelper helper, String what, int tested, List<String> problems) {
        problems.forEach(p -> LOG.error("Pack test: {}", p));
        LOG.info("Pack test: {} {} tested, {} problems", tested, what, problems.size());
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(problems.size() + " " + what + " problems (see log)");
        }
    }

    private static void ring(ServerLevel level, BlockPos centre, boolean bedrock) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlock(centre.offset(dx, 0, dz), (dx == 0 && dz == 0)
                        ? (bedrock ? Blocks.BEDROCK : TTBlocks.PAVING_STONE_BARRIER.get()).defaultBlockState()
                        : TTBlocks.STONE_ANCIENT.get().defaultBlockState(), 3);
            }
        }
    }

    /** A spatial rift grows towards its node-given size, holds stability at 0 and keeps its tag. */
    @GameTest(template = "big", timeoutTicks = 400)
    public static void spatial_rift(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 6, 7)));
        EntityFluxRift rift = ConciliumRifts.openSpatial(level, at, 60);
        if (rift == null) {
            helper.fail("no spatial rift opened for a node of 60 vis");
            return;
        }
        if (ConciliumRifts.openSpatial(level, at, 8) != null) {
            helper.fail("a node of 8 vis (under 5 after halving) opened a rift");
            return;
        }
        helper.runAfterDelay(200, () -> {
            List<String> problems = new ArrayList<>();
            if (ConciliumRifts.kind(rift) != ConciliumRifts.Kind.SPATIAL) {
                problems.add("the rift lost its spatial tag");
            }
            if (rift.currentSize() <= 5 || rift.currentSize() > 30) {
                problems.add("after 200 ticks the rift is size " + rift.currentSize() + " (expected growing towards 30)");
            }
            if (rift.stabilityValue() != 0.0F) {
                problems.add("stability " + rift.stabilityValue() + ", expected held at 0");
            }
            ConciliumRifts.dematerialize(rift, 0);
            if (!rift.isCollapsing()) {
                problems.add("dematerializing past nothing didn't collapse it");
            }
            rift.discard();
            finish(helper, "spatial rift checks", 4, problems);
        });
    }

    /** The full Hex chains a rift from a jarred node and transmutes a thrown stick with 5 aer; the item isn't eaten. */
    @GameTest(template = "big", timeoutTicks = 1200)
    public static void hex_transmutation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(7, 1, 7));
        ring(level, centre, true);
        Hexes.form(level, centre, false);
        if (!(level.getBlockEntity(centre) instanceof HexBlockEntity hex) || !hex.isMaster() || hex.isLesser()) {
            helper.fail("the full hex didn't form a master at the centre");
            return;
        }
        level.setBlock(centre.above(), TTBlocks.JAR_NODE.get().defaultBlockState(), 3);
        Hexes.chain(level, centre.above(), centre);
        ServerPlayer player = player(helper);
        helper.runAfterDelay(80, () -> {
            if (!hex.hasRift()) {
                helper.fail("the hex doesn't hold its chained rift after 80 ticks");
                return;
            }
            hex.addEssentia(AER, 5);
            ItemEntity stick = new ItemEntity(level, centre.getX() + 0.5, centre.getY() + 1.1, centre.getZ() + 0.5, new ItemStack(Items.STICK));
            stick.setDeltaMovement(Vec3.ZERO);
            stick.setThrower(player);
            level.addFreshEntity(stick);
        });
        helper.runAfterDelay(400, () -> {
            List<String> problems = new ArrayList<>();
            AABB box = new AABB(centre).inflate(8.0);
            boolean diamond = !level.getEntitiesOfClass(ItemEntity.class, box, e -> e.getItem().is(Items.DIAMOND)).isEmpty();
            boolean stickLeft = !level.getEntitiesOfClass(ItemEntity.class, box, e -> e.getItem().is(Items.STICK)).isEmpty();
            if (!diamond) {
                List<String> seen = level.getEntitiesOfClass(ItemEntity.class, box.inflate(12.0)).stream()
                        .map(e -> e.getItem() + "@" + e.blockPosition().subtract(centre)).toList();
                problems.add("no diamond (stick still there: " + stickLeft + ", essentia " + hex.essentia() + ", heat " + hex.heat()
                        + ", items within 16: " + seen + ")");
            }
            if (!hex.essentia().isEmpty()) {
                problems.add("the essentia wasn't spent: " + hex.essentia());
            }
            List<EntityFluxRift> rifts = level.getEntitiesOfClass(EntityFluxRift.class, box.inflate(4.0));
            if (rifts.isEmpty() || ConciliumRifts.kind(rifts.get(0)) != ConciliumRifts.Kind.CHAINED || rifts.get(0).stabilityValue() < 100.0F) {
                problems.add("the chained rift is missing, untagged or not pinned very stable");
            }
            rifts.forEach(EntityFluxRift::discard);
            level.setBlock(centre.offset(1, 0, 0), Blocks.AIR.defaultBlockState(), 3);
            if (level.getBlockState(centre.offset(-1, 0, 0)).is(TCBlocks.HEX.get())) {
                problems.add("breaking a ring block didn't unmake the hex");
            }
            finish(helper, "hex checks", 4, problems);
        });
    }

    /** A lesser hex tames a native flux rift (pinned, tagged) and transmutes only with twice the essentia. */
    @GameTest(template = "big", timeoutTicks = 1200)
    public static void lesser_hex(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(7, 1, 7));
        ring(level, centre, false);
        Hexes.form(level, centre, true);
        EntityFluxRift rift = TTEntities.FLUX_RIFT.get().create(level);
        rift.moveTo(centre.getX() + 0.5, centre.getY() + 5.0, centre.getZ() + 0.5, 0.0F, 0.0F);
        rift.resize(10);
        level.addFreshEntity(rift);
        ServerPlayer player = player(helper);
        helper.runAfterDelay(80, () -> {
            HexBlockEntity hex = (HexBlockEntity) level.getBlockEntity(centre);
            if (hex == null || !hex.hasRift() || ConciliumRifts.kind(rift) != ConciliumRifts.Kind.TAMED) {
                helper.fail("the lesser hex didn't tame the native rift above it");
                return;
            }
            hex.addEssentia(AER, 5);
            ItemEntity stick = new ItemEntity(level, centre.getX() + 0.5, centre.getY() + 1.1, centre.getZ() + 0.5, new ItemStack(Items.STICK));
            stick.setDeltaMovement(Vec3.ZERO);
            stick.setThrower(player);
            level.addFreshEntity(stick);
        });
        helper.runAfterDelay(300, () -> {
            HexBlockEntity hex = (HexBlockEntity) level.getBlockEntity(centre);
            List<String> problems = new ArrayList<>();
            AABB box = new AABB(centre).inflate(8.0);
            if (!level.getEntitiesOfClass(ItemEntity.class, box, e -> e.getItem().is(Items.DIAMOND)).isEmpty()) {
                problems.add("5 aer transmuted on a tame native rift (needs 10)");
            }
            if (rift.stabilityValue() < 100.0F) {
                problems.add("the tamed rift isn't pinned very stable (" + rift.stabilityValue() + ")");
            }
            hex.addEssentia(AER, 5);
            hex.setHeat(0);
            helper.runAfterDelay(20, () -> {
                if (level.getEntitiesOfClass(ItemEntity.class, box, e -> e.getItem().is(Items.DIAMOND)).isEmpty()) {
                    problems.add("10 aer didn't transmute on the tame native rift; essentia " + hex.essentia() + ", heat " + hex.heat()
                            + ", rift " + ConciliumRifts.kind(rift) + " size " + rift.currentSize() + " removed " + rift.isRemoved()
                            + ", items: " + level.getEntitiesOfClass(ItemEntity.class, box.inflate(12.0)).stream()
                            .map(e -> e.getItem() + "@" + e.blockPosition().subtract(centre)).toList());
                }
                rift.discard();
                finish(helper, "lesser hex checks", 3, problems);
            });
        });
    }

    /** A crystal takes essentia crystals of its aspect; a condenser powered from below sends it into a hex with a rift. */
    @GameTest(template = "big", timeoutTicks = 600)
    public static void condenser_and_crystal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = helper.absolutePos(new BlockPos(4, 1, 4));
        ring(level, centre, true);
        Hexes.form(level, centre, false);
        level.setBlock(centre.above(), TTBlocks.JAR_NODE.get().defaultBlockState(), 3);
        Hexes.chain(level, centre.above(), centre);
        BlockPos condenser = helper.absolutePos(new BlockPos(9, 2, 9));
        level.setBlock(condenser, TCBlocks.VIS_CONDENSER.get().defaultBlockState(), 3);
        level.setBlock(condenser.above(), TCBlocks.DESTABILIZED_CRYSTAL.get().defaultBlockState(), 3);
        DestabilizedCrystalBlockEntity crystal = (DestabilizedCrystalBlockEntity) level.getBlockEntity(condenser.above());
        ServerPlayer player = player(helper);
        ItemStack aer = new ItemStack(TTItems.ESSENTIA_CRYSTAL.get(), 4);
        level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY).getHolder(ResourceKey.create(IAspect.REGISTRY_KEY, AER))
                .ifPresent(h -> aer.set(TTDataComponents.CRYSTAL_ASPECT.get(), new AspectInstance(h, 1)));
        for (int i = 0; i < 4; i++) {
            crystal.feed(player, aer);
        }
        if (!AER.equals(crystal.aspect()) || crystal.capacity() != 4) {
            problems.add("four aer crystals left the cluster at " + crystal.aspect() + " x" + crystal.capacity() + " (expected aer x4)");
        }
        helper.runAfterDelay(80, () -> {
            HexBlockEntity hex = (HexBlockEntity) level.getBlockEntity(centre);
            level.setBlock(condenser.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            helper.runAfterDelay(5, () -> {
                if (hex.essentia().getOrDefault(AER, 0) != 4 || crystal.capacity() != 0 || hex.heat() != 1200) {
                    problems.add("powering the condenser from below sent " + hex.essentia() + " (crystal left " + crystal.capacity()
                            + ", heat " + hex.heat() + "), expected aer 4, an empty crystal, heat 1200");
                }
                level.getEntitiesOfClass(EntityFluxRift.class, new AABB(centre).inflate(8.0)).forEach(EntityFluxRift::discard);
                finish(helper, "condenser checks", 2, problems);
            });
        });
    }
}
