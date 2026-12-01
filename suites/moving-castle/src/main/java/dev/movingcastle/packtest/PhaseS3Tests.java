package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.client.BookPageLayout;
import dev.movingcastle.thaumicconcilium.fx.ArcPath;
import dev.movingcastle.thaumicconcilium.network.ArcFxPayload;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** S3, the restored effects: part 1, the arcs. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseS3Tests {
    private static final String BATCH = "concilium_s3";

    private PhaseS3Tests() {
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void arc_path_ends_and_peak(GameTestHelper helper) {
        Vec3 from = new Vec3(0.0, 64.0, 0.0);
        Vec3 to = new Vec3(8.0, 66.0, 3.0);
        List<Vec3> arc = ArcPath.points(from, to, 2.0, RandomSource.create(42L));
        if (!arc.get(0).equals(from) || !arc.get(arc.size() - 1).equals(to)) {
            helper.fail("ends are not the given points");
            return;
        }
        double top = Double.NEGATIVE_INFINITY;
        for (Vec3 p : arc) {
            top = Math.max(top, p.y);
        }
        if (Math.abs(top - (66.0 + 2.0)) > 0.3) {
            helper.fail("peak " + top + ", wanted about 68");
            return;
        }
        List<Vec3> flat = ArcPath.points(from, to, 0.0, RandomSource.create(7L));
        Vec3 line = to.subtract(from);
        for (Vec3 p : flat) {
            double t = Math.max(0.0, Math.min(1.0, p.subtract(from).dot(line) / line.lengthSqr()));
            if (from.add(line.scale(t)).distanceTo(p) > 0.5) {
                helper.fail("height 0 strays " + from.add(line.scale(t)).distanceTo(p) + " from the line at " + p);
                return;
            }
            if (Math.abs(p.y - (64.0 + 2.0 * t)) > 0.3) {
                helper.fail("height 0 y off the line by " + Math.abs(p.y - (64.0 + 2.0 * t)));
                return;
            }
        }
        List<Vec3> far = ArcPath.points(from, new Vec3(100.0, 64.0, 0.0), 1.0, RandomSource.create(1L));
        if (far.size() > 50 || arc.size() > 50) {
            helper.fail("more than 50 points: " + far.size());
            return;
        }
        if (!ArcPath.points(from, to, 2.0, RandomSource.create(42L)).equals(arc)) {
            helper.fail("same seed gave different points");
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void arc_fx_life_round_trips(GameTestHelper helper) {
        var original = new ArcFxPayload(new Vec3(1.5, 64.25, -3.0), new Vec3(10.0, 65.0, 7.5), 0x336699, 0.2F, 10);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        ArcFxPayload.STREAM_CODEC.encode(buf, original);
        var decoded = ArcFxPayload.STREAM_CODEC.decode(buf);
        if (!original.equals(decoded) || decoded.life() != 10 || buf.isReadable()) {
            helper.fail("round trip changed " + original + " into " + decoded);
            return;
        }
        if (new ArcFxPayload(Vec3.ZERO, Vec3.ZERO, 0, 0.0F).life() != 1 || new ArcFxPayload(Vec3.ZERO, Vec3.ZERO, 0, 0.0F, 0).life() != 1) {
            helper.fail("life below 1 was not raised to 1");
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void taint_burst_payload_registered(GameTestHelper helper) {
        var original = new dev.movingcastle.thaumicconcilium.network.TaintBurstPayload(1.5, 64.25, -3.0);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        dev.movingcastle.thaumicconcilium.network.TaintBurstPayload.STREAM_CODEC.encode(buf, original);
        var decoded = dev.movingcastle.thaumicconcilium.network.TaintBurstPayload.STREAM_CODEC.decode(buf);
        if (!original.equals(decoded) || buf.isReadable()) {
            helper.fail("round trip changed " + original + " into " + decoded);
            return;
        }
        if (!"thaumicconcilium:taint_burst".equals(dev.movingcastle.thaumicconcilium.network.TaintBurstPayload.TYPE.id().toString())) {
            helper.fail("type id " + dev.movingcastle.thaumicconcilium.network.TaintBurstPayload.TYPE.id());
            return;
        }
        helper.succeed();
    }

    /** The Vis Conductor, an auram draw and Dematerialization, let go at a Peeler of Matter: it is gone and taint lies around it. */
    @GameTest(batch = BATCH, template = "big")
    public static void conductor_kills_a_peeler(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("s3-conductor".getBytes()), "s3_conductor"));
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var floor = helper.absolutePos(new net.minecraft.core.BlockPos(2, 1, 2));
        for (int x = -6; x <= 14; x++) {
            for (int z = -6; z <= 14; z++) {
                level.setBlock(floor.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                for (int y = 0; y < 4; y++) {
                    level.setBlock(floor.offset(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        var auram = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumaturge", "auram");
        var crystalPos = floor.offset(-4, 0, -4);
        level.setBlock(crystalPos, dev.movingcastle.thaumicconcilium.registry.TCBlocks.DESTABILIZED_CRYSTAL.get().defaultBlockState(), 3);
        var crystal = (dev.movingcastle.thaumicconcilium.block.DestabilizedCrystalBlockEntity) level.getBlockEntity(crystalPos);
        crystal.charge(auram, 100);
        dev.movingcastle.thaumicconcilium.spell.effect.VisConductorEffect.bind(player.getUUID(), crystalPos, auram, 100, 0,
                dev.movingcastle.thaumicconcilium.spell.effect.VisConductorEffect.DEMATERIALIZATION);
        var peeler = new dev.movingcastle.thaumicconcilium.entity.MaterialPeeler(
                dev.movingcastle.thaumicconcilium.registry.TCEntities.MATERIAL_PEELER.get(), level);
        peeler.moveTo(floor.getX() + 0.5, floor.getY(), floor.getZ() + 5.5, 0.0F, 0.0F);
        level.addFreshEntity(peeler);
        player.moveTo(floor.getX() + 0.5, floor.getY(), floor.getZ() + 0.5, 0.0F, 0.0F);
        player.setYHeadRot(0.0F);
        dev.movingcastle.thaumicconcilium.spell.effect.VisConductorEffect.released(player);
        if (!peeler.isRemoved()) {
            helper.fail("the peeler is still there");
            return;
        }
        int taint = 0;
        for (var p : net.minecraft.core.BlockPos.betweenClosed(peeler.blockPosition().offset(-6, -1, -6), peeler.blockPosition().offset(6, 3, 6))) {
            var b = level.getBlockState(p);
            if (b.is(com.leclowndu93150.thaumaturge.registry.TTBlocks.FLUX_GAS.get()) || b.is(com.leclowndu93150.thaumaturge.registry.TTBlocks.FLUX_GOO.get())) {
                taint++;
            }
        }
        if (taint == 0) {
            helper.fail("no taint within 6 of the peeler (10 tries, half act: about 1 in 1000 by chance)");
            return;
        }
        helper.succeed();
    }

    /** Part 3 (S3-1): each of the five entries lists its rift recipe ids on its last stage, and every id is a RiftRecipe. */
    @GameTest(batch = BATCH, template = "empty")
    public static void book_lists_rift_recipes(GameTestHelper helper) {
        var level = helper.getLevel();
        var entries = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        String[][] wanted = {
                {"astral_monitor", "astral_monitor"}, {"warpdrum", "warped_drum"}, {"rift_gem", "rift_gem"},
                {"terra_cast_gem", "terra_cast_gem"},
                {"pontifex_robe", "pontifex_helm", "pontifex_chest", "pontifex_legs", "pontifex_boots"}};
        for (String[] row : wanted) {
            var entry = entries.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumicconcilium", row[0]));
            if (entry == null) {
                helper.fail("research entry " + row[0] + " is missing");
                return;
            }
            var recipes = entry.stages().get(entry.stages().size() - 1).recipes();
            for (int i = 1; i < row.length; i++) {
                var rid = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "rift/" + row[i]);
                if (!recipes.contains(rid)) {
                    helper.fail(row[0] + " does not list " + rid + " (lists " + recipes + ")");
                    return;
                }
                var holder = level.getRecipeManager().byKey(rid).orElse(null);
                if (holder == null || !(holder.value() instanceof dev.movingcastle.thaumicconcilium.recipe.RiftRecipe)) {
                    helper.fail(rid + " is not a rift recipe in the recipe manager: " + holder);
                    return;
                }
            }
        }
        helper.succeed();
    }

    /** Part 3: the page layout helper keeps the original's formula (rows of five, a short last row shifted right). */
    @GameTest(batch = BATCH, template = "empty")
    public static void polished_page_layout(GameTestHelper helper) {
        int cx = 200;
        int cy = 100;
        if (BookPageLayout.rows(1) != 0 || BookPageLayout.rows(12) != 2 || BookPageLayout.rows(5) != 0 || BookPageLayout.rows(6) != 1) {
            helper.fail("rows are not (n-1)/5");
            return;
        }
        int[] one = BookPageLayout.riftAspectCell(cx, cy, 0, 1);
        if (one[0] != cx - 8 || one[1] != cy + 60) {
            helper.fail("a single aspect sits at " + one[0] + "," + one[1] + ", wanted " + (cx - 8) + "," + (cy + 60));
            return;
        }
        int[][] want = {{0, cx - 48, cy + 40}, {4, cx + 32, cy + 40}, {5, cx - 48, cy + 60}, {9, cx + 32, cy + 60},
                {10, cx - 18, cy + 80}, {11, cx + 2, cy + 80}};
        for (int[] w : want) {
            int[] p = BookPageLayout.riftAspectCell(cx, cy, w[0], 12);
            if (p[0] != w[1] || p[1] != w[2]) {
                helper.fail("of twelve, aspect " + w[0] + " sits at " + p[0] + "," + p[1] + ", wanted " + w[1] + "," + w[2]);
                return;
            }
        }
        int[] tag = BookPageLayout.polishTag(cx, cy);
        int[] crystal = BookPageLayout.crystalPicture(cx, cy);
        if (tag[0] - (cx - 8) != 52 || tag[1] != cy - 85 || crystal[0] != tag[0] - 64 || crystal[1] != tag[1] - 63) {
            helper.fail("polished tag " + tag[0] + "," + tag[1] + " crystal " + crystal[0] + "," + crystal[1]);
            return;
        }
        helper.succeed();
    }

    /** Part 4: the three QA fx commands run (success) for an op player on the GameTest server. */
    @GameTest(batch = BATCH, template = "empty")
    public static void qa_fx_commands_run(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("s3-qa-fx".getBytes()), "s3_qa_fx"));
        var source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        for (String cmd : new String[] {"thaumicconcilium qa fx arc 0.2 40", "thaumicconcilium qa fx taint", "thaumicconcilium qa fx burst"}) {
            try {
                if (server.getCommands().getDispatcher().execute(cmd, source) != 1) {
                    helper.fail(cmd + " did not return 1");
                    return;
                }
            } catch (Exception ex) {
                helper.fail(cmd + " threw " + ex);
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void arc_fx_payload_registered(GameTestHelper helper) {
        var original = new ArcFxPayload(new Vec3(1.5, 64.25, -3.0), new Vec3(10.0, 65.0, 7.5), 0x336699, 0.2F);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        ArcFxPayload.STREAM_CODEC.encode(buf, original);
        var decoded = ArcFxPayload.STREAM_CODEC.decode(buf);
        if (!original.equals(decoded) || buf.isReadable()) {
            helper.fail("round trip changed " + original + " into " + decoded);
            return;
        }
        if (!"thaumicconcilium:arc_fx".equals(ArcFxPayload.TYPE.id().toString())) {
            helper.fail("type id " + ArcFxPayload.TYPE.id());
            return;
        }
        helper.succeed();
    }
}
