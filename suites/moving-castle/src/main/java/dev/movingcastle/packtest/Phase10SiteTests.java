package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.block.BurningStakeBlock;
import dev.movingcastle.thaumicconcilium.block.StockadeBlock;
import dev.movingcastle.thaumicconcilium.compat.witchery.BurningSites;
import dev.movingcastle.thaumicconcilium.compat.witchery.SiteHunter;
import dev.movingcastle.thaumicconcilium.world.BurningSiteElement;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 10-4: the Burning Site (batch {@code phase10_site}). Runs with and without the remake: the checks that need it skip cleanly
 * (run with {@code PACKTEST_EXTRA_ROOTS=witchery,witchery_forbidden_magic,witchery_dynamic_trees} for the full set). The element is placed
 * directly with the test level as the {@code WorldGenLevel}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase10SiteTests {
    private static final String BATCH = "phase10_site";
    private static final ResourceLocation PLAIN = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "village/burning_site");
    private static final ResourceLocation STOCKADE = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "stockade");
    private static final ResourceLocation STAKE = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "burning_stake");
    private static final ResourceLocation DESERT = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "village/burning_site_desert");

    private Phase10SiteTests() {
    }

    private static boolean remake() {
        return ModList.get().isLoaded("witchery");
    }

    private static boolean skipRemake(GameTestHelper helper) {
        if (remake()) {
            return false;
        }
        System.out.println("[" + BATCH + "] witchery not loaded: skipped");
        helper.succeed();
        return true;
    }

    private static boolean place(GameTestHelper helper, BurningSiteElement element, BlockPos origin, Rotation rotation, BoundingBox box) {
        ServerLevel level = helper.getLevel();
        return element.place(level.getServer().getStructureManager(), level, level.structureManager(), level.getChunkSource().getGenerator(),
                origin, origin, rotation, box, RandomSource.create(7L), LiquidSettings.APPLY_WATERLOGGING, false);
    }

    private static BlockPos at(BlockPos origin, Rotation rotation, int x, int y, int z) {
        return StructureTemplate.calculateRelativePosition(new StructurePlaceSettings().setRotation(rotation), new BlockPos(x, y, z)).offset(origin);
    }

    private static String id(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).toString();
    }

    private static List<Mob> hunters(GameTestHelper helper, BlockPos origin) {
        ServerLevel level = helper.getLevel();
        return level.getEntitiesOfClass(Mob.class, new AABB(origin).inflate(12.0),
                m -> BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).equals(BurningSiteElement.HUNTER_TYPE));
    }

    /** Checks the site's blocks; returns the problems. */
    private static void checkBlocks(GameTestHelper helper, BlockPos o, Rotation rot, boolean desert, List<String> problems) {
        ServerLevel level = helper.getLevel();
        Block floor = desert ? Blocks.SANDSTONE : Blocks.GRAVEL;
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                if (level.getBlockState(at(o, rot, x, 0, z)).getBlock() != Blocks.DIRT) {
                    problems.add("dirt missing at " + x + "," + z);
                }
                boolean pyre = x >= 3 && x <= 5 && z >= 3 && z <= 5;
                Block b = level.getBlockState(at(o, rot, x, 1, z)).getBlock();
                if (!pyre && b != floor) {
                    problems.add("floor at " + x + "," + z + " is " + id(b));
                }
                if (pyre && b != Blocks.COAL_BLOCK && b != Blocks.HAY_BLOCK && b != (desert ? Blocks.SANDSTONE : Blocks.OAK_LOG)) {
                    problems.add("pyre tile " + x + "," + z + " is " + id(b));
                }
                boolean ring = x == 0 || x == 8 || z == 0 || z == 8;
                Block w = level.getBlockState(at(o, rot, x, 2, z)).getBlock();
                boolean stake = x == 4 && z == 4;
                if (ring && w != Blocks.COBBLESTONE_WALL) {
                    problems.add("wall ring missing at " + x + "," + z + " (" + id(w) + ")");
                }
                if (!ring && !stake && !level.getBlockState(at(o, rot, x, 2, z)).isAir()) {
                    problems.add("not air inside the ring at " + x + "," + z);
                }
            }
        }
        // the Burning Stake: foot, shackle, shaft, top (stored in the template); without the remake the block does not exist and the stake reads as air
        Block stake = BuiltInRegistries.BLOCK.get(STAKE);
        BurningStakeBlock.Part[] parts = {BurningStakeBlock.Part.FOOT, BurningStakeBlock.Part.SHACKLE, BurningStakeBlock.Part.SHAFT, BurningStakeBlock.Part.TOP};
        for (int y = 2; y <= 5; y++) {
            BlockState s = level.getBlockState(at(o, rot, 4, y, 4));
            if (remake()) {
                if (s.getBlock() != stake || stake == Blocks.AIR) {
                    problems.add("stake missing at y" + y);
                } else if (s.getValue(BurningStakeBlock.PART) != parts[y - 2]) {
                    problems.add("stake part at y" + y + " is " + s.getValue(BurningStakeBlock.PART));
                }
            } else if (!s.isAir()) {
                problems.add("stake block without the remake at y" + y + ": " + id(s.getBlock()));
            }
        }
        if (remake() && level.getBlockState(at(o, rot, 4, 6, 4)).getBlock() == stake) {
            problems.add("stake too tall");
        }
        BlockState gate = level.getBlockState(at(o, rot, 0, 2, 4));
        if (gate.getBlock() != Blocks.COBBLESTONE_WALL) {
            problems.add("gate cell is " + id(gate.getBlock()) + " (jigsaw not replaced?)");
        } else {
            // the local north/south (z) connections, rotated
            BlockState expect = Blocks.COBBLESTONE_WALL.defaultBlockState().setValue(WallBlock.UP, false)
                    .setValue(WallBlock.NORTH_WALL, WallSide.LOW).setValue(WallBlock.SOUTH_WALL, WallSide.LOW).rotate(rot);
            for (var p : List.of(WallBlock.NORTH_WALL, WallBlock.SOUTH_WALL, WallBlock.EAST_WALL, WallBlock.WEST_WALL)) {
                if (gate.getValue(p) != expect.getValue(p)) {
                    problems.add("gate wall connection " + p.getName() + " is " + gate.getValue(p));
                }
            }
        }
    }

    private static void checkHunter(GameTestHelper helper, BlockPos o, Rotation rot, List<String> problems) {
        List<Mob> found = hunters(helper, o);
        if (found.size() != 1) {
            problems.add("expected exactly one hunter, found " + found.size());
            return;
        }
        Mob h = found.get(0);
        BlockPos spot = at(o, rot, 2, 2, 2);
        if (Math.abs(h.getX() - (spot.getX() + 0.5)) > 0.01 || Math.abs(h.getY() - spot.getY()) > 0.01 || Math.abs(h.getZ() - (spot.getZ() + 0.5)) > 0.01) {
            problems.add("hunter at " + h.position() + " (expected " + spot + " centred)");
        }
        if (!h.isPersistenceRequired()) {
            problems.add("hunter is not persistent");
        }
        if (!h.getTags().contains(BurningSiteElement.HUNTER_TAG)) {
            problems.add("hunter has no site tag");
        }
        // the remake equips its hunter only through FinalizeSpawnEvent: a bare hunter means the event was skipped
        if (!h.getMainHandItem().is(net.minecraft.world.item.Items.CROSSBOW)
                || h.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) {
            problems.add("hunter has no crossbow or hunter armour (spawned without FinalizeSpawnEvent)");
        }
        goals(h, problems);
    }

    private static void goals(Mob h, List<String> problems) {
        boolean swapped = false;
        for (WrappedGoal g : h.targetSelector.getAvailableGoals()) {
            String n = g.getGoal().getClass().getSimpleName();
            if (n.contains("HuntSupernatural")) {
                problems.add("the remake's hunt goal is still there");
            }
            if (g.getGoal().getClass() == NearestAttackableTargetGoal.class && g.getPriority() == SiteHunter.PRIORITY) {
                swapped = true;
            }
        }
        if (!swapped) {
            problems.add("the original-rule goal is not on the target selector");
        }
    }

    @GameTest(template = "big", batch = BATCH)
    public static void places_plain(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
        if (!place(helper, BurningSiteElement.of(PLAIN), o, Rotation.NONE, BoundingBox.infinite())) {
            problems.add("place returned false");
        }
        checkBlocks(helper, o, Rotation.NONE, false, problems);
        if (remake()) {
            checkHunter(helper, o, Rotation.NONE, problems);
        } else if (!hunters(helper, o).isEmpty()) {
            problems.add("a hunter without the remake");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void places_desert_rotated(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos o = helper.absolutePos(new BlockPos(8, 1, 2));
        BurningSiteElement element = BurningSiteElement.of(DESERT);
        if (!element.isDesert()) {
            problems.add("desert template not recognised");
        }
        if (!place(helper, element, o, Rotation.CLOCKWISE_90, BoundingBox.infinite())) {
            problems.add("place returned false");
        }
        checkBlocks(helper, o, Rotation.CLOCKWISE_90, true, problems);
        if (remake()) {
            checkHunter(helper, o, Rotation.CLOCKWISE_90, problems);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void second_chunk_pass_spawns_no_second_hunter(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos o = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos spot = at(o, Rotation.NONE, 2, 2, 2);
        BurningSiteElement element = BurningSiteElement.of(PLAIN);
        // the pass whose chunk box does not hold the spot (x beyond it), twice: nothing spawns
        BoundingBox other = new BoundingBox(spot.getX() + 1, o.getY() - 5, o.getZ() - 5, o.getX() + 20, o.getY() + 20, o.getZ() + 20);
        place(helper, element, o, Rotation.NONE, other);
        place(helper, element, o, Rotation.NONE, other);
        if (!hunters(helper, o).isEmpty()) {
            problems.add("a pass without the spot spawned a hunter");
        }
        // the pass that holds it: exactly one, and a repeat of it is the same chunk generated again, which never happens: just once
        BoundingBox holds = new BoundingBox(o.getX() - 5, o.getY() - 5, o.getZ() - 5, spot.getX(), o.getY() + 20, o.getZ() + 20);
        place(helper, element, o, Rotation.NONE, holds);
        int expected = remake() ? 1 : 0;
        if (hunters(helper, o).size() != expected) {
            problems.add("after the holding pass: " + hunters(helper, o).size() + " hunters (expected " + expected + ")");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void one_per_village_picks_the_first_site(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var manager = level.getServer().getStructureManager();
        StructurePoolElement other = net.minecraft.world.level.levelgen.structure.pools.EmptyPoolElement.INSTANCE;
        BurningSiteElement site = BurningSiteElement.of(PLAIN);
        BlockPos a = new BlockPos(0, 64, 0);
        BlockPos b = new BlockPos(40, 64, 0);
        BoundingBox box = new BoundingBox(0, 60, 0, 8, 70, 8);
        List<StructurePiece> pieces = List.of(
                new PoolElementStructurePiece(manager, other, new BlockPos(-20, 64, 0), 0, Rotation.NONE, box, LiquidSettings.APPLY_WATERLOGGING),
                new PoolElementStructurePiece(manager, site, a, 0, Rotation.NONE, box, LiquidSettings.APPLY_WATERLOGGING),
                new PoolElementStructurePiece(manager, site, b, 0, Rotation.NONE, box, LiquidSettings.APPLY_WATERLOGGING));
        if (!BurningSiteElement.isFirstSite(pieces, a)) {
            problems.add("the first site piece does not place");
        }
        if (BurningSiteElement.isFirstSite(pieces, b)) {
            problems.add("the second site piece places");
        }
        if (!BurningSiteElement.isFirstSite(List.of(), a)) {
            problems.add("no village must place");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void injection(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Registry<StructureTemplatePool> pools = level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
        boolean on = remake();
        int total = 0;
        for (String type : BurningSites.TYPES) {
            for (boolean zombie : new boolean[]{false, true}) {
                ResourceLocation id = BurningSites.poolId(type, zombie);
                StructureTemplatePool pool = pools.get(id);
                if (pool == null) {
                    problems.add("no pool " + id);
                    continue;
                }
                int sites = 0;
                boolean desert = false;
                for (StructurePoolElement e : pool.getShuffledTemplates(RandomSource.create(1L))) {
                    if (e instanceof BurningSiteElement s) {
                        sites++;
                        desert = s.isDesert();
                    }
                }
                if (!on) {
                    if (sites != 0 || BurningSites.contains(pool)) {
                        problems.add(id + " holds the site without the remake");
                    }
                    continue;
                }
                total++;
                // other mods may add houses after the injection: compare with the total the injection saw
                int[] seen = BurningSites.LAST.get(id);
                if (seen == null) {
                    problems.add(id + " was not injected");
                } else {
                    if (sites != seen[1] || seen[1] != BurningSites.weightFor(seen[0], 10)) {
                        problems.add(id + " holds the site " + sites + " times (injected " + seen[1] + " of " + seen[0] + ", expected "
                                + BurningSites.weightFor(seen[0], 10) + ")");
                    }
                    if (pool.size() < seen[0] + seen[1]) {
                        problems.add(id + " lost elements");
                    }
                }
                if (desert != type.equals("desert")) {
                    problems.add(id + " has the wrong template (desert=" + desert + ")");
                }
                if (!BurningSites.contains(pool)) {
                    problems.add(id + " raw list lacks the element");
                }
            }
        }
        if (on) {
            if (total != 10) {
                problems.add("checked " + total + " pools, expected 10");
            }
            if (BurningSites.inject(level.getServer(), 10) != 0) {
                problems.add("a second injection changed pools");
            }
            if (pools.get(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "village/burning_site")) == null) {
                problems.add("no test pool thaumicconcilium:village/burning_site");
            }
        } else if (pools.get(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "village/burning_site")) != null) {
            problems.add("the test pool loaded without the remake");
        }
        TestSupport.done(helper, problems);
    }

    /** The vampire level is set through the remake's attachment by reflection (the pack test does not compile against it). */
    private static void vampire(ServerPlayer player, int level) throws ReflectiveOperationException {
        Class<?> att = Class.forName("dev.sterner.witchery.feature.affliction.vampire.VampirePlayerAttachment");
        Class<?> data = Class.forName("dev.sterner.witchery.feature.affliction.vampire.VampirePlayerAttachment$Data");
        Constructor<?> c = data.getConstructor(int.class, boolean.class, boolean.class, int.class, int.class, long.class, List.class, int.class,
                int.class, int.class, boolean.class, List.class, List.class, boolean.class);
        Object d = c.newInstance(level, false, false, 0, 0, 0L, List.of(), 0, 0, 0, false, List.of(), List.of(), false);
        att.getMethod("setData", net.minecraft.world.entity.player.Player.class, data).invoke(null, player, d);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void targeting_rule(GameTestHelper helper) throws ReflectiveOperationException {
        if (skipRemake(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        if (!SiteHunter.isTarget(new Zombie(level))) {
            problems.add("a zombie is not a target");
        }
        if (!SiteHunter.isTarget(new Witch(EntityType.WITCH, level))) {
            problems.add("a witch is not a target");
        }
        if (SiteHunter.isTarget(new Cow(EntityType.COW, level))) {
            problems.add("a cow is a target");
        }
        if (SiteHunter.isTarget(new Villager(EntityType.VILLAGER, level))) {
            problems.add("a villager is a target");
        }
        Optional<EntityType<?>> demon = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("witchery", "demon"));
        if (demon.isPresent() && demon.get().create(level) instanceof net.minecraft.world.entity.LivingEntity le && !SiteHunter.isTarget(le)) {
            problems.add("a demon is not a target");
        }
        ServerPlayer plain = TestSupport.player(helper, "site1");
        if (SiteHunter.isTarget(plain)) {
            problems.add("a plain player is a target");
        }
        ServerPlayer witch = TestSupport.player(helper, "site2");
        ItemStack poppet = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("witchery", "voodoo_poppet")));
        if (poppet.isEmpty()) {
            problems.add("no voodoo poppet item");
        }
        witch.getInventory().setItem(5, poppet);
        if (!SiteHunter.isTarget(witch)) {
            problems.add("a player with a voodoo poppet is not a target");
        }
        ServerPlayer bat = TestSupport.player(helper, "site3");
        bat.getInventory().setItem(2, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("witchery", "vampiric_poppet"))));
        if (!SiteHunter.isTarget(bat)) {
            problems.add("a player with a vampiric poppet is not a target");
        }
        ServerPlayer vamp = TestSupport.player(helper, "site4");
        vampire(vamp, 1);
        if (!SiteHunter.isTarget(vamp)) {
            problems.add("a vampire player is not a target");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void reload_swaps_again(GameTestHelper helper) {
        if (skipRemake(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos spot = helper.absolutePos(new BlockPos(3, 1, 3));
        Mob first = BurningSiteElement.spawnHunter(level, spot);
        if (first == null) {
            helper.fail("no hunter spawned");
            return;
        }
        goals(first, problems);
        CompoundTag tag = new CompoundTag();
        first.save(tag);
        first.discard();
        Entity again = EntityType.loadEntityRecursive(tag, level, e -> e);
        if (!(again instanceof Mob reloaded)) {
            helper.fail("the hunter did not reload");
            return;
        }
        level.addFreshEntity(reloaded);
        if (!reloaded.getTags().contains(BurningSiteElement.HUNTER_TAG)) {
            problems.add("the tag did not survive the save");
        }
        goals(reloaded, problems);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void stockade_exists_only_with_the_remake(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        boolean has = BuiltInRegistries.BLOCK.containsKey(STOCKADE);
        if (has != remake()) {
            problems.add("stockade registered=" + has + " but remake loaded=" + remake());
        }
        if (BuiltInRegistries.ITEM.containsKey(STOCKADE) != remake()) {
            problems.add("stockade item registration does not follow the remake");
        }
        if (BuiltInRegistries.BLOCK.containsKey(STAKE) != remake() || BuiltInRegistries.ITEM.containsKey(STAKE) != remake()) {
            problems.add("burning stake registration does not follow the remake");
        }
        TestSupport.done(helper, problems);
    }

    /** The part function (no world: runs both ways) and a four-high stack set by hand: foot, shackle, shaft, top. */
    @GameTest(template = "big", batch = BATCH)
    public static void stake_parts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // (below is a stake, below is a foot, above is a stake)
        Object[][] table = {
                {false, false, false, BurningStakeBlock.Part.FOOT}, {false, false, true, BurningStakeBlock.Part.FOOT},
                {true, true, false, BurningStakeBlock.Part.TOP}, {true, false, false, BurningStakeBlock.Part.TOP},
                {true, true, true, BurningStakeBlock.Part.SHACKLE}, {true, false, true, BurningStakeBlock.Part.SHAFT}};
        for (Object[] row : table) {
            var got = BurningStakeBlock.partFor((boolean) row[0], (boolean) row[1], (boolean) row[2]);
            if (got != row[3]) {
                problems.add("partFor" + java.util.Arrays.toString(java.util.Arrays.copyOf(row, 3)) + " = " + got + " (expected " + row[3] + ")");
            }
        }
        if (remake()) {
            ServerLevel level = helper.getLevel();
            Block stake = BuiltInRegistries.BLOCK.get(STAKE);
            BlockPos a = helper.absolutePos(new BlockPos(3, 1, 3));
            for (int i = 0; i < 4; i++) {
                level.setBlock(a.above(i), stake.defaultBlockState(), 3);
            }
            BurningStakeBlock.Part[] want = {BurningStakeBlock.Part.FOOT, BurningStakeBlock.Part.SHACKLE, BurningStakeBlock.Part.SHAFT, BurningStakeBlock.Part.TOP};
            for (int i = 0; i < 4; i++) {
                var part = level.getBlockState(a.above(i)).getValue(BurningStakeBlock.PART);
                if (part != want[i]) {
                    problems.add("stack part " + i + " is " + part + " (expected " + want[i] + ")");
                }
            }
            // take the top away: the shaft below becomes the top; take the foot away: the shackle becomes a foot
            level.setBlock(a.above(3), Blocks.AIR.defaultBlockState(), 3);
            if (level.getBlockState(a.above(2)).getValue(BurningStakeBlock.PART) != BurningStakeBlock.Part.TOP) {
                problems.add("the post under a removed top is not the top");
            }
            level.setBlock(a, Blocks.AIR.defaultBlockState(), 3);
            if (level.getBlockState(a.above(1)).getValue(BurningStakeBlock.PART) != BurningStakeBlock.Part.FOOT) {
                problems.add("the post over a removed foot is not the foot");
            }
            // shape x/z 5..11 of 16, full height; no damage when stepped on; drops itself; axe; not pathfindable
            BlockState s = level.getBlockState(a.above(1));
            var sh = s.getShape(level, a);
            if (Math.abs(sh.min(net.minecraft.core.Direction.Axis.X) - 0.3125) > 1e-6 || Math.abs(sh.max(net.minecraft.core.Direction.Axis.Z) - 0.6875) > 1e-6
                    || Math.abs(sh.max(net.minecraft.core.Direction.Axis.Y) - 1.0) > 1e-6) {
                problems.add("the stake's shape is " + sh.bounds());
            }
            net.minecraft.world.entity.animal.Pig pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.moveTo(a.getX() + 0.5, a.getY() + 2, a.getZ() + 0.5, 0, 0);
            level.addFreshEntity(pig);
            float before = pig.getHealth();
            stake.stepOn(level, a.above(1), s, pig);
            if (pig.getHealth() != before) {
                problems.add("stepping on the stake hurt");
            }
            var drops = Block.getDrops(s, level, a.above(1), null);
            if (drops.size() != 1 || !drops.get(0).is(stake.asItem()) || stake.asItem() == net.minecraft.world.item.Items.AIR) {
                problems.add("drops: " + drops);
            }
            if (!s.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)) {
                problems.add("the stake is not in the axe-mineable tag");
            }
            if (s.isPathfindable(net.minecraft.world.level.pathfinder.PathComputationType.LAND)) {
                problems.add("the stake is pathfindable");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void stockade_behaviour(GameTestHelper helper) {
        if (skipRemake(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Block block = BuiltInRegistries.BLOCK.get(STOCKADE);
        BlockState base = block.defaultBlockState();
        BlockPos a = helper.absolutePos(new BlockPos(3, 1, 3));
        // tip: the block above is not a stockade -> the point; a stockade above -> none; removed again -> the point returns
        level.setBlock(a, base, 3);
        level.setBlock(a.above(), base, 3);
        if (level.getBlockState(a).getValue(StockadeBlock.TIP)) {
            problems.add("the lower post of a stack shows a point");
        }
        if (!level.getBlockState(a.above()).getValue(StockadeBlock.TIP)) {
            problems.add("the top post of a stack shows no point");
        }
        level.setBlock(a.above(), Blocks.AIR.defaultBlockState(), 3);
        if (!level.getBlockState(a).getValue(StockadeBlock.TIP)) {
            problems.add("the point did not return when the post above went");
        }
        // sides: a neighbour stockade joins on that side, on both; a vanilla fence gate joins; a fence post does not
        level.setBlock(a.east(), base, 3);
        if (!level.getBlockState(a).getValue(StockadeBlock.EAST) || !level.getBlockState(a.east()).getValue(StockadeBlock.WEST)) {
            problems.add("two neighbouring stockades did not join");
        }
        if (level.getBlockState(a).getValue(StockadeBlock.NORTH) || level.getBlockState(a).getValue(StockadeBlock.WEST)) {
            problems.add("a side joined with nothing there");
        }
        level.setBlock(a.north(), Blocks.OAK_FENCE_GATE.defaultBlockState(), 3);
        if (!level.getBlockState(a).getValue(StockadeBlock.NORTH)) {
            problems.add("a fence gate did not join");
        }
        level.setBlock(a.south(), Blocks.OAK_FENCE.defaultBlockState(), 3);
        if (level.getBlockState(a).getValue(StockadeBlock.SOUTH)) {
            problems.add("a fence post joined");
        }
        // shapes (user decision): the lone post 0.25..0.75 and full height, collision too; joined on an axis 0..1 and 0.25..0.75 across
        BlockState lone = base.setValue(StockadeBlock.TIP, true);
        for (var sh : List.of(lone.getCollisionShape(level, a), lone.getShape(level, a))) {
            if (Math.abs(sh.max(net.minecraft.core.Direction.Axis.Y) - 1.0) > 1e-6 || Math.abs(sh.min(net.minecraft.core.Direction.Axis.X) - 0.25) > 1e-6
                    || Math.abs(sh.max(net.minecraft.core.Direction.Axis.X) - 0.75) > 1e-6 || Math.abs(sh.min(net.minecraft.core.Direction.Axis.Z) - 0.25) > 1e-6
                    || Math.abs(sh.max(net.minecraft.core.Direction.Axis.Z) - 0.75) > 1e-6) {
                problems.add("the lone post's shape is " + sh.bounds());
            }
        }
        var ns = lone.setValue(StockadeBlock.NORTH, true).getCollisionShape(level, a);
        if (Math.abs(ns.min(net.minecraft.core.Direction.Axis.Z)) > 1e-6 || Math.abs(ns.max(net.minecraft.core.Direction.Axis.Z) - 1.0) > 1e-6
                || Math.abs(ns.min(net.minecraft.core.Direction.Axis.X) - 0.25) > 1e-6 || Math.abs(ns.max(net.minecraft.core.Direction.Axis.X) - 0.75) > 1e-6) {
            problems.add("the north-joined post's collision runs " + ns.bounds());
        }
        var ew = lone.setValue(StockadeBlock.WEST, true).getShape(level, a);
        if (Math.abs(ew.min(net.minecraft.core.Direction.Axis.X)) > 1e-6 || Math.abs(ew.max(net.minecraft.core.Direction.Axis.X) - 1.0) > 1e-6
                || Math.abs(ew.min(net.minecraft.core.Direction.Axis.Z) - 0.25) > 1e-6 || Math.abs(ew.max(net.minecraft.core.Direction.Axis.Z) - 0.75) > 1e-6) {
            problems.add("the west-joined post's outline runs " + ew.bounds());
        }
        // stepping on it: 3 damage of the cactus type, server side, to a living entity only
        net.minecraft.world.entity.animal.Pig pig = net.minecraft.world.entity.EntityType.PIG.create(level);
        pig.moveTo(a.getX() + 0.5, a.getY() + 1, a.getZ() + 0.5, 0, 0);
        level.addFreshEntity(pig);
        float before = pig.getHealth();
        block.stepOn(level, a, level.getBlockState(a), pig);
        if (Math.abs(before - pig.getHealth() - 3.0F) > 1e-4) {
            problems.add("stepping on it cost " + (before - pig.getHealth()) + " health (expected 3)");
        }
        // pathfinding and light
        if (level.getBlockState(a).isPathfindable(net.minecraft.world.level.pathfinder.PathComputationType.LAND)) {
            problems.add("a stockade is pathfindable");
        }
        if (level.getBlockState(a).isSolidRender(level, a) || level.getBlockState(a).canOcclude()) {
            problems.add("a stockade is opaque");
        }
        // drops itself
        var drops = Block.getDrops(level.getBlockState(a), level, a, null);
        if (drops.size() != 1 || !drops.get(0).is(block.asItem()) || block.asItem() == net.minecraft.world.item.Items.AIR) {
            problems.add("drops: " + drops);
        }
        // and the axe mines it
        if (!level.getBlockState(a).is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)) {
            problems.add("not in the axe-mineable tag");
        }
        TestSupport.done(helper, problems);
    }
}
