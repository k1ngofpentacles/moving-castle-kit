package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.compat.sable.BashSable;
import dev.movingcastle.thaumicconcilium.spell.BashDash;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.neoforge.gametest.SableTestHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

/**
 * S5b part 2, Bash meets Sable: a dash into a natural tree fells it (a Sable body flagged {@code sabletrees_tree}), a dash into an
 * assembled sublevel gives it velocity along the dash, and without Sable the contact does nothing. Run with Sable and Sable Trees in
 * run/mods (the pack-test loads both by default); each test reports a skip and passes when its mod is absent. Batch {@code concilium_s5_sable}.
 * The player stands at (2.5, 2, 2.5) facing +z; the dash moves it three blocks.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseS5bSableTests {
    private static final String BATCH = "concilium_s5_sable";

    private PhaseS5bSableTests() {
    }

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 300)
    public static void bash_dash_fells_a_natural_tree(GameTestHelper helper) {
        if (!BashSable.treesLoaded()) {
            org.slf4j.LoggerFactory.getLogger("packtest").info("bash_dash_fells_a_natural_tree skipped: Sable Trees is not loaded");
            helper.succeed();
            return;
        }
        Trees.run(helper);
    }

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 300)
    public static void bash_dash_shoves_a_sublevel(GameTestHelper helper) {
        if (!BashSable.sableLoaded()) {
            org.slf4j.LoggerFactory.getLogger("packtest").info("bash_dash_shoves_a_sublevel skipped: Sable is not loaded");
            helper.succeed();
            return;
        }
        Ships.run(helper);
    }

    /** Without Sable the contact does nothing and no Sable class is touched: the holder flag says which side this run is on. */
    @GameTest(batch = BATCH, template = "big")
    public static void bash_sable_contact_is_inert_without_sable(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        boolean loaded = ModList.get().isLoaded("sable");
        if (BashSable.sableLoaded() != loaded) {
            problems.add("the holder flag says Sable loaded = " + BashSable.sableLoaded() + ", the mod list says " + loaded);
        }
        if (BashSable.treesLoaded() != (loaded && ModList.get().isLoaded("sabletrees"))) {
            problems.add("the holder flag for Sable Trees disagrees with the mod list");
        }
        // an empty dash step with nothing around it never stops the dash, loaded or not
        ServerPlayer p = PhaseS5Tests.shielded(helper, PhaseS5Tests.bracelet("thaumicbases:void", PhaseS5Tests.bashFocus()), true);
        if (BashSable.step(p, new Vec3(0.0, 0.0, 1.0), BashDash.STEP, 0L)) {
            problems.add("a dash step in an empty field asked the dash to stop");
        }
        PhaseS5Tests.finish(helper, "bash sable inert", 3, problems);
    }

    /** Sable Trees types stay out of this class's loading. */
    private static final class Trees {
        static void run(GameTestHelper helper) {
            ServerLevel level = helper.getLevel();
            List<String> problems = new ArrayList<>();
            var container = SubLevelContainer.getContainer(level);
            int[] before = new int[1];
            helper.startSequence()
                    .thenExecute(() -> {
                        for (int y = 2; y <= 7; y++) {
                            helper.setBlock(new BlockPos(2, y, 6), Blocks.OAK_LOG);
                        }
                        for (int x = 0; x <= 4; x++) {
                            for (int z = 4; z <= 8; z++) {
                                for (int y = 6; y <= 8; y++) {
                                    if (helper.getBlockState(new BlockPos(x, y, z)).isAir()) {
                                        helper.setBlock(new BlockPos(x, y, z),
                                                Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false));
                                    }
                                }
                            }
                        }
                        for (var s : container.getAllSubLevels()) {
                            before[0]++;
                        }
                        // the trunk is 3 blocks ahead of the player (z 6.0 to 7.0 against the player at 2.5); dash toward it
                        ServerPlayer p = PhaseS5Tests.shielded(helper,
                                PhaseS5Tests.bracelet("thaumicbases:void", PhaseS5Tests.bashFocus()), true);
                        p.moveTo(helper.absoluteVec(new Vec3(2.5, 2.0, 3.8)).x, helper.absoluteVec(new Vec3(2.5, 2.0, 3.8)).y,
                                helper.absoluteVec(new Vec3(2.5, 2.0, 3.8)).z, 0.0F, 0.0F);
                        long t0 = level.getGameTime();
                        dev.movingcastle.thaumicbases.api.bracelet.BraceletApi.press(p);
                        PhaseS5Tests.runDash(p, t0);
                    })
                    .thenIdle(10)
                    .thenExecute(() -> {
                        int bodies = 0;
                        for (var body : container.getAllSubLevels()) {
                            var tag = body.getUserDataTag();
                            bodies += tag != null && tag.getBoolean("sabletrees_tree") ? 1 : 0;
                        }
                        if (bodies < 1) {
                            problems.add("no Sable body flagged sabletrees_tree after the dash (bodies before " + before[0] + ")");
                        }
                        for (var body : new ArrayList<>(java.util.stream.StreamSupport.stream(container.getAllSubLevels().spliterator(), false).toList())) {
                            SableTestHelper.removeSubLevel(container, body);
                        }
                        PhaseS5Tests.finish(helper, "bash fells a tree", 1, problems);
                    });
        }
    }

    /** Sable types only. */
    private static final class Ships {
        static void run(GameTestHelper helper) {
            ServerLevel level = helper.getLevel();
            var container = SubLevelContainer.getContainer(level);
            Vec3 centre = helper.absoluteVec(new Vec3(2.5, 3.5, 6.0));
            ServerSubLevel ship = SableTestHelper.spawnSubLevel(container, new Vector3d(centre.x, centre.y, centre.z), accessor -> {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            accessor.setBlock(new BlockPos(dx, dy, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                        }
                    }
                }
            });
            List<String> problems = new ArrayList<>();
            double[] vz = new double[1];
            helper.startSequence()
                    .thenIdle(2)
                    .thenExecute(() -> {
                        ServerPlayer p = PhaseS5Tests.shielded(helper,
                                PhaseS5Tests.bracelet("thaumicbases:void", PhaseS5Tests.bashFocus()), true);
                        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
                        p.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
                        long t0 = level.getGameTime();
                        dev.movingcastle.thaumicbases.api.bracelet.BraceletApi.press(p);
                        PhaseS5Tests.runDash(p, t0);
                    })
                    .thenIdle(4)
                    .thenExecute(() -> {
                        RigidBodyHandle handle = RigidBodyHandle.of(ship);
                        if (handle == null) {
                            problems.add("no physics handle for the test ship");
                        } else {
                            vz[0] = handle.getLinearVelocity(new Vector3d()).z();
                        }
                        if (vz[0] < 0.05) {
                            problems.add("the ship's velocity along the dash is " + vz[0] + ", expected it pushed forward (+z)");
                        }
                        SableTestHelper.removeSubLevel(container, ship);
                        PhaseS5Tests.finish(helper, "bash shoves a sublevel", 1, problems);
                    });
        }
    }
}
