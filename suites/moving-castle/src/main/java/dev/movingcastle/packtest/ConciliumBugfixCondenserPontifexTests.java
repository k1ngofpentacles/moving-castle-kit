package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.warp.WarpHelper;
import com.leclowndu93150.thaumaturge.api.warp.WarpType;
import com.leclowndu93150.thaumaturge.content.entity.EntityFluxRift;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicconcilium.block.DestabilizedCrystalBlockEntity;
import dev.movingcastle.thaumicconcilium.block.HexBlockEntity;
import dev.movingcastle.thaumicconcilium.block.VisCondenserBlock;
import dev.movingcastle.thaumicconcilium.entity.ConcentratedWarpCharge;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPontifex;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.rift.Hexes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Concilium bug fixes: the Vis Condenser's wait after a side shot, and the warp charge sparing the Crimson Pontifex. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class ConciliumBugfixCondenserPontifexTests {
    private static final String BATCH = "concilium_bugfix_condenser_pontifex";
    private static final ResourceKey<IAspect> AER = ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.parse("thaumaturge:aer"));
    private static final ResourceLocation AER_ID = ResourceLocation.parse("thaumaturge:aer");

    private ConciliumBugfixCondenserPontifexTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static DestabilizedCrystalBlockEntity crystalOn(ServerLevel level, BlockPos condenser, ServerPlayer player, int capacity) {
        level.setBlock(condenser, TCBlocks.VIS_CONDENSER.get().defaultBlockState(), 3);
        level.setBlock(condenser.above(), TCBlocks.DESTABILIZED_CRYSTAL.get().defaultBlockState(), 3);
        DestabilizedCrystalBlockEntity crystal = (DestabilizedCrystalBlockEntity) level.getBlockEntity(condenser.above());
        ItemStack aer = new ItemStack(TTItems.ESSENTIA_CRYSTAL.get(), 1);
        level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY).getHolder(AER)
                .ifPresent(h -> aer.set(TTDataComponents.CRYSTAL_ASPECT.get(), new AspectInstance(h, 1)));
        crystal.feed(player, aer);
        crystal.setCapacity(capacity);
        return crystal;
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 600)
    public static void vis_condenser_side_wait(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "condwait");
        BlockPos centre = helper.absolutePos(new BlockPos(4, 1, 4));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlock(centre.offset(dx, 0, dz), (dx == 0 && dz == 0) ? Blocks.BEDROCK.defaultBlockState()
                        : TTBlocks.STONE_ANCIENT.get().defaultBlockState(), 3);
            }
        }
        Hexes.form(level, centre, false);
        level.setBlock(centre.above(), TTBlocks.JAR_NODE.get().defaultBlockState(), 3);
        Hexes.chain(level, centre.above(), centre);
        BlockPos condenser = helper.absolutePos(new BlockPos(9, 2, 9));
        DestabilizedCrystalBlockEntity crystal = crystalOn(level, condenser, player, 100);
        BlockPos east = condenser.east();
        helper.runAfterDelay(80, () -> {
            HexBlockEntity hex = (HexBlockEntity) level.getBlockEntity(centre);
            level.setBlock(east, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            check(problems, crystal.capacity() == 84, "first side signal: capacity " + crystal.capacity() + ", expected 84 (one shot)");
            check(problems, level.getBlockState(condenser).getValue(VisCondenserBlock.COOLING), "no cooling state after a side shot");
            level.setBlock(east, Blocks.AIR.defaultBlockState(), 3);
            helper.runAfterDelay(3, () -> {
                level.setBlock(east, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                check(problems, crystal.capacity() == 84, "side signal during the wait: capacity " + crystal.capacity() + ", expected 84 (no shot)");
                // The signal from below is not gated.
                level.setBlock(condenser.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                check(problems, crystal.capacity() == 0 && hex.essentia().getOrDefault(AER_ID, 0) == 84,
                        "signal from below during the wait: crystal " + crystal.capacity() + ", hex " + hex.essentia() + ", expected 0 and aer 84");
                level.setBlock(condenser.below(), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(east, Blocks.AIR.defaultBlockState(), 3);
                crystal.setCapacity(50);
                helper.runAfterDelay(30, () -> {
                    // 33 ticks since the shot: still waiting
                    level.setBlock(east, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                    check(problems, crystal.capacity() == 50, "side signal at 33 ticks: capacity " + crystal.capacity() + ", expected 50");
                    level.setBlock(east, Blocks.AIR.defaultBlockState(), 3);
                    helper.runAfterDelay(12, () -> {
                        check(problems, !level.getBlockState(condenser).getValue(VisCondenserBlock.COOLING), "still cooling after 45 ticks");
                        level.setBlock(east, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                        check(problems, crystal.capacity() == 34, "side signal after the wait: capacity " + crystal.capacity() + ", expected 34");
                        level.getEntitiesOfClass(EntityFluxRift.class, new AABB(centre).inflate(8.0)).forEach(EntityFluxRift::discard);
                        TestSupport.done(helper, problems);
                    });
                });
            });
        });
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 100)
    public static void vis_condenser_one_side_per_shot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "condone");
        BlockPos condenser = helper.absolutePos(new BlockPos(9, 2, 9));
        DestabilizedCrystalBlockEntity crystal = crystalOn(level, condenser, player, 100);
        // Both sides powered without neighbour updates, then one update: the condenser sees two powered sides at once.
        level.setBlock(condenser.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 2);
        level.setBlock(condenser.west(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 2);
        check(problems, crystal.capacity() == 100, "a shot fired before the update: capacity " + crystal.capacity());
        level.neighborChanged(condenser, Blocks.REDSTONE_BLOCK, condenser.east());
        check(problems, crystal.capacity() == 84, "two powered sides: capacity " + crystal.capacity() + ", expected 84 (one shot)");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void warp_charge_spares_pontifex(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        ServerPlayer player = TestSupport.player(helper, "warpsparing");
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 1, 2.5));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        level.players().add(player);
        WarpHelper.getWarp(player).set(WarpType.PERMANENT, 40);
        WarpHelper.getWarp(player).set(WarpType.TEMPORARY, 10);
        ConcentratedWarpCharge charge = ConcentratedWarpCharge.summon(level, player, 2, 0, ConcentratedWarpCharge.MODE_NONE);
        charge.setNoGravity(true);
        Mob pontifex = place(level, TCEntities.CRIMSON_PONTIFEX.get(), charge.position());
        Mob zombie = place(level, EntityType.ZOMBIE, charge.position());
        float pontifexHealth = pontifex.getHealth();
        float zombieHealth = zombie.getHealth();
        charge.tick();
        int temporary = WarpHelper.getWarp(player).get(WarpType.TEMPORARY);
        check(problems, pontifex.getHealth() == pontifexHealth, "the Pontifex took harm: " + pontifexHealth + " -> " + pontifex.getHealth());
        check(problems, zombie.getHealth() < zombieHealth, "the zombie took no harm: " + zombieHealth + " -> " + zombie.getHealth());
        check(problems, temporary == 9, "temporary warp 10 -> " + temporary + ", expected 9 (the zombie only)");
        level.players().remove(player);
        charge.discard();
        pontifex.discard();
        zombie.discard();
        TestSupport.done(helper, problems);
    }

    private static <T extends Mob> T place(ServerLevel level, EntityType<T> type, Vec3 at) {
        T mob = type.create(level);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null);
        level.addFreshEntity(mob);
        return mob;
    }
}
