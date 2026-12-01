package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.research.ResearchGrants;
import com.leclowndu93150.thaumaturge.content.research.pool.AspectPools;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * Shared helpers for GameTest classes (lifted from Phase6b/6c tests, same API calls). Existing classes keep their own copies.
 * Use: {@code ServerPlayer p = TestSupport.player(helper, "p7");} ... {@code TestSupport.done(helper, problems);}
 */
public final class TestSupport {
    private static int players;

    private TestSupport() {
    }

    /** A fake survival player with an empty inventory; {@code prefix} keeps profile names unique per test class. */
    public static ServerPlayer player(GameTestHelper helper, String prefix) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes((prefix + "-" + players).getBytes()), prefix + "_" + players++));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        return player;
    }

    /** Logs every problem as {@code Pack test: <problem>} (read by run.py), then succeeds or fails the test. */
    public static void done(GameTestHelper helper, List<String> problems) {
        problems.forEach(p -> org.slf4j.LoggerFactory.getLogger("packtest").error("Pack test: {}", p));
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(String.join("; ", problems));
        }
    }

    /** Completes every research entry for the player (Thaumaturge refuses gated recipes and spells otherwise). */
    public static void grantResearch(ServerPlayer player) {
        ResearchGrants.grantAll(player);
    }

    /** Gives the player {@code amount} of every aspect in the pools (same call as the grant command). */
    public static void grantAspects(ServerPlayer player, int amount) {
        AspectPools.grantAllForCommand(player, amount);
    }

    /** An iron-capped silverwood wand with full vis. */
    public static ItemStack fullWand() {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        WandVisHelper.fill(wand);
        return wand;
    }

    /** One of our items by registry name, e.g. {@code item("destabilized_crystal")}. */
    public static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", id)));
    }

    /**
     * Removes the taint a test left behind (every taint block within {@code r} blocks of {@code centre} on the loaded ground, seeds in the box, and
     * the tainted biome of the columns), so the next batch to use the same arena starts clean. Taint spreads up to Thaumaturge's reach (32), so a
     * test that grows taint calls this with its reach plus margin before it finishes.
     */
    public static void scrubTaint(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos centre, int r) {
        for (com.leclowndu93150.thaumaturge.content.entity.AbstractTaintSeed seed : level.getEntitiesOfClass(
                com.leclowndu93150.thaumaturge.content.entity.AbstractTaintSeed.class, new net.minecraft.world.phys.AABB(centre).inflate(r))) {
            seed.discard();
        }
        net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int x = centre.getX() - r; x <= centre.getX() + r; x++) {
            for (int z = centre.getZ() - r; z <= centre.getZ() + r; z++) {
                net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) {
                    continue;
                }
                for (int y = centre.getY() - 14; y <= centre.getY() + 24; y++) {
                    net.minecraft.world.level.block.state.BlockState state = chunk.getBlockState(p.set(x, y, z));
                    if (state.getBlock() instanceof com.leclowndu93150.thaumaturge.api.taint.ITaintBlock taint) {
                        taint.decay(level, p.immutable(), state);
                        if (level.getBlockState(p).getBlock() instanceof com.leclowndu93150.thaumaturge.api.taint.ITaintBlock) {
                            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18);
                        }
                    }
                }
                if ((x & 3) == 0 && (z & 3) == 0
                        && com.leclowndu93150.thaumaturge.content.taint.ecology.TaintBiomeManager.isTainted(level, new net.minecraft.core.BlockPos(x, centre.getY(), z))) {
                    com.leclowndu93150.thaumaturge.content.taint.ecology.TaintBiomeManager.replaceColumn(level, new net.minecraft.core.BlockPos(x, centre.getY(), z),
                            net.minecraft.world.level.biome.Biomes.PLAINS);
                }
            }
        }
    }
}
