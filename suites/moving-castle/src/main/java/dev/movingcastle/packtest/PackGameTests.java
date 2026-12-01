package dev.movingcastle.packtest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * GameTests run by {@code runGameTestServer}. Reaching them at all means every mod constructed and the world's
 * datapacks and registries loaded; the tests then check our mods' data against what the server actually loaded.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PackGameTests {
    private PackGameTests() {
    }

    /** Every id our mods' datapack files point at (aspects, items, research, recipes, lang keys) exists. */
    @GameTest(template = "empty")
    public static void datapack_references(GameTestHelper helper) {
        PackChecks.Report report = PackChecks.run(helper.getLevel().getServer());
        if (report.errors().isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(report.errors().size() + " datapack reference errors; see run/packtest-report.txt");
        }
    }

    /**
     * What {@link TestChunkMargin} promises, on a test's first tick: every chunk within the margin of the plot ticks entities, and an
     * entity added there is found at once. Tests whose arena is bigger than their template rely on it (docs/design/5d-rite-flake.md).
     * A batch of its own, so the plot's chunks are newly forced.
     */
    @GameTest(template = "empty", batch = "margin_ring")
    public static void margin_ring_is_live_on_the_first_tick(GameTestHelper helper) {
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        net.minecraft.world.level.ChunkPos origin = new net.minecraft.world.level.ChunkPos(helper.absolutePos(net.minecraft.core.BlockPos.ZERO));
        int m = TestChunkMargin.margin();
        java.util.List<String> problems = new java.util.ArrayList<>();
        for (int dx = -m; dx <= m; dx++) {
            for (int dz = -m; dz <= m; dz++) {
                net.minecraft.world.level.ChunkPos c = new net.minecraft.world.level.ChunkPos(origin.x + dx, origin.z + dz);
                net.minecraft.core.BlockPos at = c.getMiddleBlockPosition(helper.absolutePos(net.minecraft.core.BlockPos.ZERO).getY() + 2);
                boolean ticking = level.isPositionEntityTicking(at);
                net.minecraft.world.entity.decoration.ArmorStand stand = net.minecraft.world.entity.EntityType.ARMOR_STAND.create(level);
                stand.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
                level.addFreshEntity(stand);
                boolean found = level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class, new net.minecraft.world.phys.AABB(at).inflate(2.0)).contains(stand);
                stand.discard();
                if (!ticking || !found) {
                    problems.add("chunk " + dx + "," + dz + " from the plot: entity-ticking " + ticking + ", a new entity found " + found);
                }
            }
        }
        TestSupport.done(helper, problems);
    }
}
