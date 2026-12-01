package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.serialization.JsonOps;
import dev.movingcastle.thaumichorizons.ThaumicHorizons;
import dev.movingcastle.thaumichorizons.planar.RiftBlockEntity;
import dev.movingcastle.thaumichorizons.planar.gate.GatePortalBlock;
import dev.movingcastle.thaumichorizons.planar.gate.GatewayBlock;
import dev.movingcastle.thaumichorizons.planar.gate.GatewayFrame;
import dev.movingcastle.thaumichorizons.planar.gate.GatewayRules;
import dev.movingcastle.thaumichorizons.planar.gate.Gateways;
import dev.movingcastle.thaumichorizons.planar.gate.KeystoneItem;
import dev.movingcastle.thaumichorizons.planar.gate.PlaneKey;
import dev.movingcastle.thaumichorizons.planar.gate.ReceptacleBlock;
import dev.movingcastle.thaumichorizons.planar.gate.ReceptacleBlockEntity;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneMath;
import dev.movingcastle.thaumichorizons.planar.plane.PlanePlan;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneProfile;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneRecord;
import dev.movingcastle.thaumichorizons.planar.plane.Terms;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import dev.movingcastle.thaumichorizons.registry.THPlanarGate;
import io.netty.buffer.Unpooled;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H7-4: keystones, receptacle, gateways. Frame checks on structure fixtures (X and Z aligned), conversion and closing, the
 * dimension ban, slots, the vis cost on a test wand, the component codecs, imprinting, the plane-side geometry and the stale slot. No dimension
 * is loaded, so everything that needs the pocket level is tested as a pure function.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsGateTests {
    private static final String BATCH = "horizons_h7_4";
    private static final BlockPos RX = new BlockPos(2, 5, 0);
    private static final BlockPos RZ = new BlockPos(0, 5, 2);

    private HorizonsGateTests() {
    }

    private static PlaneRecord record(int id) {
        Map<String, Double> t = new LinkedHashMap<>();
        t.put(Terms.EARTH, 34.0);
        t.put(Terms.WEATHER, 20.0);
        t.put(Terms.CRYSTAL, 14.0);
        PlaneProfile p = PlaneProfile.ofAmounts(t);
        return new PlaneRecord(id, "Test " + id, 0x336699, PlaneMath.radius(p.total(), 0.75), 77L * id, p, PlaneMath.effects(p), "minecraft:overworld",
                new BlockPos(5, 70, 9), List.of());
    }

    private static ItemStack primalStaff() {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_VOID.get(), TTWandParts.STAFF_PRIMAL.get(), false);
        WandVisHelper.fill(wand);
        return wand;
    }

    // ================================================================ frame
    @GameTest(template = "gateway_frame_x", batch = BATCH)
    public static void frame_x_aligned_is_recognised_and_one_wrong_block_fails(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos r = helper.absolutePos(RX);
        if (GatewayFrame.alignment(level, r) != 1) {
            StringBuilder dump = new StringBuilder();
            for (int y = 0; y >= -4; y--) {
                for (int x = -2; x <= 2; x++) {
                    dump.append(level.getBlockState(r.offset(x, y, 0)).getBlock().builtInRegistryHolder().key().location().getPath().charAt(0));
                }
                dump.append('/');
            }
            problems.add("X frame not recognised: " + GatewayFrame.alignment(level, r) + " at " + r + " rel " + RX + " dump " + dump + " y-1 " + level.getBlockState(r.below(5)));
        }
        if (GatewayFrame.intact(level, r, false)) {
            problems.add("the X frame also passed as Z aligned");
        }
        // every one of the 15 frame cells matters
        for (GatewayFrame.Cell c : GatewayFrame.FRAME) {
            BlockPos p = GatewayFrame.at(r, true, c.dx(), c.dy());
            BlockState keep = level.getBlockState(p);
            level.setBlock(p, c.corner() ? Blocks.STONE.defaultBlockState() : GatewayFrame.cornerBlock().defaultBlockState(), 3);
            if (GatewayFrame.alignment(level, r) != 0) {
                problems.add("a wrong block at " + c + " still passed");
            }
            level.setBlock(p, keep, 3);
        }
        // a non-air interior cell fails
        for (int[] i : GatewayFrame.INTERIOR) {
            BlockPos p = GatewayFrame.at(r, true, i[0], i[1]);
            level.setBlock(p, Blocks.DIRT.defaultBlockState(), 3);
            if (GatewayFrame.alignment(level, r) != 0) {
                problems.add("a filled interior cell " + i[0] + "," + i[1] + " still passed");
            }
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        if (GatewayFrame.alignment(level, r) != 1) {
            problems.add("the frame was not restored by the test itself");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "gateway_frame_z", batch = BATCH)
    public static void frame_z_aligned_is_recognised(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos r = helper.absolutePos(RZ);
        if (GatewayFrame.alignment(level, r) != 2) {
            problems.add("Z frame not recognised: " + GatewayFrame.alignment(level, r));
        }
        BlockPos corner = GatewayFrame.at(r, false, -2, -4);
        level.setBlock(corner, Blocks.STONE.defaultBlockState(), 3);
        if (GatewayFrame.alignment(level, r) != 0) {
            problems.add("a wrong corner still passed");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "gateway_frame_x", batch = BATCH)
    public static void converting_and_closing_replace_every_cell(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos r = helper.absolutePos(RX);
        Gateways.convert(level, r, true);
        int parts = 0;
        for (GatewayFrame.Cell c : GatewayFrame.FRAME) {
            BlockState s = level.getBlockState(GatewayFrame.at(r, true, c.dx(), c.dy()));
            if (!(s.getBlock() instanceof GatewayBlock) || s.getValue(GatewayBlock.PART) != c.part()) {
                problems.add("frame cell " + c + " is " + s);
            } else {
                parts++;
            }
        }
        if (parts != 15) {
            problems.add(parts + " frame cells converted, want 15");
        }
        for (int[] i : GatewayFrame.INTERIOR) {
            if (!(level.getBlockState(GatewayFrame.at(r, true, i[0], i[1])).getBlock() instanceof GatePortalBlock)) {
                problems.add("interior " + i[0] + "," + i[1] + " not a portal");
            }
        }
        if (!(level.getBlockState(r).getBlock() instanceof ReceptacleBlock)) {
            problems.add("the receptacle was replaced");
        }
        // part numbers follow the original: the first cell is the left top corner, 5 the top edge, 7 the bottom middle
        if (GatewayFrame.cellOfPart(0).dx() != -2 || GatewayFrame.cellOfPart(0).dy() != 0 || GatewayFrame.cellOfPart(7).dx() != 0 || GatewayFrame.cellOfPart(7).dy() != -4
                || GatewayFrame.cellOfPart(8).dx() != 1 || GatewayFrame.cellOfPart(8).dy() != 0) {
            problems.add("part numbering differs from the original");
        }
        Gateways.restore(level, r, true);
        if (GatewayFrame.alignment(level, r) != 1) {
            problems.add("restore did not rebuild the frame");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "gateway_frame_x", batch = BATCH)
    public static void breaking_a_frame_block_closes_the_gateway(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos r = helper.absolutePos(RX);
        ReceptacleBlockEntity be = (ReceptacleBlockEntity) level.getBlockEntity(r);
        be.key = new PlaneKey(1, "Test", 0xFF8800);
        be.open = true;
        be.aligned = true;
        be.which = 0;
        Gateways.convert(level, r, true);
        BlockPos broken = GatewayFrame.at(r, true, 2, -2);
        level.destroyBlock(broken, false);
        if (be.open) {
            problems.add("the gateway stayed open");
        }
        if (!level.getBlockState(broken).isAir()) {
            problems.add("the broken cell came back");
        }
        for (GatewayFrame.Cell c : GatewayFrame.FRAME) {
            BlockPos p = GatewayFrame.at(r, true, c.dx(), c.dy());
            if (!p.equals(broken) && level.getBlockState(p).getBlock() instanceof GatewayBlock) {
                problems.add("frame cell still open: " + c);
            }
        }
        for (int[] i : GatewayFrame.INTERIOR) {
            if (!level.getBlockState(GatewayFrame.at(r, true, i[0], i[1])).isAir()) {
                problems.add("interior not cleared");
                break;
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "gateway_frame_x", batch = BATCH)
    public static void the_keystone_goes_in_comes_out_and_drops_when_the_receptacle_breaks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos r = helper.absolutePos(RX);
        PlaneKey key = new PlaneKey(3, "Wanderer's Plane", 0x22CC88);
        ItemStack blank = new ItemStack(THPlanarGate.KEYSTONE.get());
        if (ReceptacleBlock.insert(level, r, blank)) {
            problems.add("a blank keystone was slotted");
        }
        ItemStack stack = KeystoneItem.imprinted(key);
        if (!ReceptacleBlock.insert(level, r, stack) || !stack.isEmpty() || !level.getBlockState(r).getValue(ReceptacleBlock.KEYSTONE)) {
            problems.add("insert failed: " + stack + " " + level.getBlockState(r));
        }
        if (ReceptacleBlock.insert(level, r, KeystoneItem.imprinted(key))) {
            problems.add("a second keystone was slotted");
        }
        ItemStack back = ReceptacleBlock.remove(level, r);
        if (!key.equals(KeystoneItem.keyOf(back)) || level.getBlockState(r).getValue(ReceptacleBlock.KEYSTONE)) {
            problems.add("remove returned " + back);
        }
        if (!ReceptacleBlock.remove(level, r).isEmpty()) {
            problems.add("remove from an empty receptacle returned an item");
        }
        // remove while open closes the gateway
        ReceptacleBlock.insert(level, r, KeystoneItem.imprinted(key));
        ReceptacleBlockEntity be = (ReceptacleBlockEntity) level.getBlockEntity(r);
        be.open = true;
        be.aligned = true;
        Gateways.convert(level, r, true);
        ReceptacleBlock.remove(level, r);
        if (be.open || GatewayFrame.alignment(level, r) != 1) {
            problems.add("removing the keystone did not close the gateway");
        }
        // breaking the receptacle drops the keystone and closes
        ReceptacleBlock.insert(level, r, KeystoneItem.imprinted(key));
        be.open = true;
        Gateways.convert(level, r, true);
        level.destroyBlock(r, false);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(r).inflate(2));
        if (drops.size() != 1 || !key.equals(KeystoneItem.keyOf(drops.get(0).getItem()))) {
            problems.add("breaking the receptacle dropped " + drops);
        }
        if (be.open || GatewayFrame.cellOfPart(0) == null || level.getBlockState(GatewayFrame.at(r, true, -2, 0)).getBlock() instanceof GatewayBlock) {
            problems.add("breaking the receptacle did not close the gateway");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "gateway_frame_x", batch = BATCH)
    public static void a_gateway_with_no_plane_loaded_changes_nothing_and_costs_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos r = helper.absolutePos(RX);
        ReceptacleBlockEntity be = (ReceptacleBlockEntity) level.getBlockEntity(r);
        ServerPlayer player = TestSupport.player(helper, "h7gate");
        ItemStack wand = primalStaff();
        int before = WandVisHelper.getVis(wand, TTAspects.AER);
        if (Gateways.open(level, r, be, wand, player) != Gateways.Result.NO_KEY) {
            problems.add("opened without a keystone");
        }
        be.key = new PlaneKey(999, "Nowhere", 0xFFFFFF);
        Gateways.Result res = Gateways.open(level, r, be, wand, player);
        if (res != Gateways.Result.NO_PLANE || be.open || GatewayFrame.alignment(level, r) != 1 || WandVisHelper.getVis(wand, TTAspects.AER) != before) {
            problems.add("open with no such plane: " + res + " open=" + be.open + " vis " + WandVisHelper.getVis(wand, TTAspects.AER) + "/" + before);
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ rules
    @GameTest(template = "empty", batch = BATCH)
    public static void the_ban_covers_the_plane_and_the_outer_lands_only(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!GatewayRules.banned(RiftBlockEntity.POCKET)) {
            problems.add("the pocket plane is not banned");
        }
        if (!GatewayRules.banned(com.leclowndu93150.thaumaturge.content.eldritch.OuterLands.DIMENSION)) {
            problems.add("the Outer Lands are not banned");
        }
        for (ResourceKey<Level> k : List.of(Level.OVERWORLD, Level.NETHER, Level.END)) {
            if (GatewayRules.banned(k)) {
                problems.add(k + " is banned");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void four_slots_open_and_the_fifth_is_refused(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneRecord rec = record(1);
        for (int n = 0; n < 4; n++) {
            int slot = GatewayRules.firstFree(rec.portals());
            if (slot != n) {
                problems.add("opening " + (n + 1) + " got slot " + slot);
                break;
            }
            rec = rec.withPortal(slot, new PlaneRecord.Portal("minecraft:overworld", new BlockPos(n, 70, n)));
        }
        if (GatewayRules.firstFree(rec.portals()) != -1) {
            problems.add("a fifth slot was offered");
        }
        rec = rec.withPortal(1, PlaneRecord.Portal.FREE);
        if (GatewayRules.firstFree(rec.portals()) != 1) {
            problems.add("a freed slot was not offered first");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void the_cost_is_250_of_every_primal_and_a_short_wand_loses_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "h7gatecost");
        Map<?, Integer> cost = GatewayRules.cost();
        if (cost.size() != 6 || cost.values().stream().anyMatch(v -> v != 25000)) {
            problems.add("cost " + cost);
        }
        // a short wand (a 100 vis rod): nothing changes
        ItemStack small = TestSupport.fullWand();
        int aer = WandVisHelper.getVis(small, TTAspects.AER);
        if (WandVisHelper.payCosts(small, player, GatewayRules.cost(), false, true) || WandVisHelper.payCosts(small, player, GatewayRules.cost(), true, true)
                || WandVisHelper.getVis(small, TTAspects.AER) != aer) {
            problems.add("a 100 vis wand paid 250 of each primal");
        }
        ItemStack staff = primalStaff();
        int[] before = TTAspects.PRIMALS.stream().mapToInt(a -> WandVisHelper.getVis(staff, a)).toArray();
        if (!WandVisHelper.payCosts(staff, player, GatewayRules.cost(), false, true)) {
            problems.add("the primal staff cannot pay (vis " + java.util.Arrays.toString(before) + ")");
        } else {
            int[] mid = TTAspects.PRIMALS.stream().mapToInt(a -> WandVisHelper.getVis(staff, a)).toArray();
            if (!java.util.Arrays.equals(before, mid)) {
                problems.add("the simulated payment changed the wand");
            }
            WandVisHelper.payCosts(staff, player, GatewayRules.cost(), true, true);
            int[] after = TTAspects.PRIMALS.stream().mapToInt(a -> WandVisHelper.getVis(staff, a)).toArray();
            for (int i = 0; i < 6; i++) {
                int paid = before[i] - after[i];
                if (paid < 20000 || paid > 27500) {
                    problems.add("primal " + i + " paid " + paid + " centivis");
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ component, imprint
    @GameTest(template = "empty", batch = BATCH)
    public static void the_plane_key_round_trips_and_names_the_stack(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneKey key = new PlaneKey(4, "Deep é Plane", 0xAA3366);
        var json = PlaneKey.CODEC.encodeStart(JsonOps.INSTANCE, key).getOrThrow();
        if (!key.equals(PlaneKey.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow())) {
            problems.add("codec round trip: " + json);
        }
        var buf = Unpooled.buffer();
        PlaneKey.STREAM_CODEC.encode(buf, key);
        if (!key.equals(PlaneKey.STREAM_CODEC.decode(buf))) {
            problems.add("stream codec round trip");
        }
        JsonObject zero = new JsonObject();
        zero.addProperty("plane", 0);
        zero.addProperty("name", "x");
        zero.addProperty("colour", 1);
        if (PlaneKey.CODEC.parse(JsonOps.INSTANCE, zero).result().isPresent()) {
            problems.add("plane 0 parsed (ids are 1-based)");
        }
        ItemStack blank = new ItemStack(THPlanarGate.KEYSTONE.get());
        ItemStack keyed = KeystoneItem.imprinted(key);
        if (!blank.getDescriptionId().endsWith("planar_keystone.blank") || keyed.getDescriptionId().endsWith(".blank") || keyed.getMaxStackSize() != 1
                || !keyed.has(THDataComponents.PLANE_KEY.get()) || blank.has(THDataComponents.PLANE_KEY.get())) {
            problems.add("names: " + blank.getDescriptionId() + " / " + keyed.getDescriptionId());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void imprint_accepts_only_a_planes_exit_vortex(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneRecord rec = record(2);
        BlockPos exit = PlanePlan.of(rec).exitPos();
        BlockState vortex = THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState();
        java.util.function.IntFunction<PlaneRecord> planes = id -> id == 2 ? rec : null;
        var ok = KeystoneItem.exitPlane(RiftBlockEntity.POCKET, vortex, exit, planes);
        if (ok.isEmpty() || ok.getAsInt() != 2) {
            problems.add("the exit vortex was rejected: " + ok);
        }
        if (KeystoneItem.exitPlane(RiftBlockEntity.POCKET, Blocks.STONE.defaultBlockState(), exit, planes).isPresent()) {
            problems.add("stone at the exit position accepted");
        }
        if (KeystoneItem.exitPlane(RiftBlockEntity.POCKET, vortex, exit.above(3), planes).isPresent()) {
            problems.add("a vortex away from the exit accepted");
        }
        if (KeystoneItem.exitPlane(Level.OVERWORLD, vortex, exit, planes).isPresent()) {
            problems.add("a vortex outside the pocket dimension accepted");
        }
        if (KeystoneItem.exitPlane(RiftBlockEntity.POCKET, vortex, exit, id -> null).isPresent()) {
            problems.add("a vortex of no plane accepted");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ plane-side geometry
    @GameTest(template = "empty", batch = BATCH)
    public static void plane_side_portals_sit_on_the_matching_side_with_boundary_behind(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneRecord rec = record(3);
        int zc = PlaneRecord.zCentre(3);
        int r = rec.radius();
        for (int which = 1; which <= 4; which++) {
            List<BlockPos> cells = GatewayRules.portalCells(which, r, zc);
            if (cells.size() != 9 || cells.stream().anyMatch(p -> p.getY() < 126 || p.getY() > 128)) {
                problems.add("side " + which + " cells: " + cells);
                continue;
            }
            for (BlockPos p : cells) {
                if (GatewayRules.whichAt(p, 3) != which) {
                    problems.add("whichAt " + p + " = " + GatewayRules.whichAt(p, 3) + " want " + which);
                }
                int along = which <= 2 ? Math.abs(p.getX()) : Math.abs(p.getZ() - zc);
                int out = which <= 2 ? Math.abs(p.getZ() - zc) : Math.abs(p.getX());
                if (along > 1 || out != r) {
                    problems.add("side " + which + " cell off the shell: " + p);
                }
            }
            List<BlockPos> back = GatewayRules.backCells(which, r, zc);
            for (int i = 0; i < 9; i++) {
                if (back.get(i).distManhattan(cells.get(i)) != 1) {
                    problems.add("back cell not adjacent");
                    break;
                }
            }
            Vec3 a = GatewayRules.arrival(which, r, zc);
            BlockPos ab = BlockPos.containing(a);
            if (!cells.contains(ab)) {
                problems.add("arrival " + a + " not inside the portal column of side " + which);
            }
            if (GatewayRules.portalAxis(which) != (which <= 2 ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z)) {
                problems.add("axis of side " + which);
            }
        }
        float[] yaw = {180.0F, 0.0F, 90.0F, 270.0F};
        for (int i = 0; i < 4; i++) {
            if (GatewayRules.arrivalYaw(i + 1) != yaw[i]) {
                problems.add("yaw of side " + (i + 1) + " = " + GatewayRules.arrivalYaw(i + 1));
            }
        }
        if (GatewayRules.exitYaw(true) != 0.0F || GatewayRules.exitYaw(false) != 270.0F) {
            problems.add("exit yaw");
        }
        // the alcove stays inside the plane: strictly inward of the portal, 3 wide
        for (BlockPos p : GatewayRules.alcoveCells(1, r, zc, 3)) {
            if (p.getZ() >= zc + r || Math.abs(p.getX()) > 1) {
                problems.add("alcove cell " + p);
                break;
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "gateway_frame_x", batch = BATCH)
    public static void a_stale_slot_is_not_live(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos r = helper.absolutePos(RX);
        String dim = level.dimension().location().toString();
        PlaneRecord.Portal slot = new PlaneRecord.Portal(dim, r);
        if (Gateways.slotLive(level, PlaneRecord.Portal.FREE, 1)) {
            problems.add("a free slot is live");
        }
        if (Gateways.slotLive(null, slot, 1)) {
            problems.add("a slot in a missing dimension is live");
        }
        if (Gateways.slotLive(level, slot, 1)) {
            problems.add("a closed receptacle's slot is live");
        }
        ReceptacleBlockEntity be = (ReceptacleBlockEntity) level.getBlockEntity(r);
        be.open = true;
        be.which = 1;
        if (!Gateways.slotLive(level, slot, 1) || Gateways.slotLive(level, slot, 2)) {
            problems.add("an open receptacle's slot is not live for its own side only");
        }
        level.setBlock(r, Blocks.AIR.defaultBlockState(), 3);
        if (Gateways.slotLive(level, slot, 1)) {
            problems.add("a slot whose receptacle is gone is live");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void the_research_entry_and_recipes_are_in_the_jar(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        String base = "/data/" + ThaumicHorizons.MODID + "/";
        JsonObject entry = read(base + "thaumaturge/research_entry/planar_keystone.json", problems);
        if (entry != null) {
            if (entry.getAsJsonArray("parents").size() != 1 || !entry.getAsJsonArray("parents").get(0).getAsString().equals("thaumichorizons:pocket_plane")
                    || entry.get("column").getAsInt() != 20 || entry.get("row").getAsInt() != 8) {
                problems.add("entry parents or cell: " + entry);
            }
            JsonObject last = entry.getAsJsonArray("stages").get(entry.getAsJsonArray("stages").size() - 1).getAsJsonObject();
            if (entry.getAsJsonArray("stages").get(0).getAsJsonObject().get("warp").getAsInt() != 5 || last.getAsJsonArray("recipes").size() != 2
                    || last.getAsJsonObject("construct").getAsJsonArray("cells").size() != 25) {
                problems.add("entry warp, recipes or construct: " + last);
            }
        }
        for (String r : List.of("infusion/planar_keystone", "infusion/planar_keystone_from_pocket_plane", "infusion/keystone_receptacle")) {
            JsonObject o = read(base + "recipe/" + r + ".json", problems);
            if (o != null && !o.getAsJsonObject("result").get("id").getAsString().startsWith("thaumichorizons:")) {
                problems.add(r + " result " + o.get("result"));
            }
        }
        JsonObject pocket = read(base + "thaumaturge/research_entry/pocket_plane.json", problems);
        if (pocket != null && !pocket.toString().contains("planar_keystone_from_pocket_plane")) {
            problems.add("pocket_plane lacks the blank keystone page");
        }
        TestSupport.done(helper, problems);
    }

    private static JsonObject read(String path, List<String> problems) {
        try (var in = ThaumicHorizons.class.getResourceAsStream(path)) {
            if (in == null) {
                problems.add("missing " + path);
                return null;
            }
            return JsonParser.parseReader(new InputStreamReader(in)).getAsJsonObject();
        } catch (Exception e) {
            problems.add(path + ": " + e);
            return null;
        }
    }
}
