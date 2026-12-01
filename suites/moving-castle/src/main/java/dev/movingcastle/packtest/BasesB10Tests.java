package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import dev.movingcastle.thaumicbases.block.RelocatorWand;
import dev.movingcastle.thaumicbases.block.TBRelocatorBlock;
import dev.movingcastle.thaumicbases.block.entity.OverchanterBlockEntity;
import dev.movingcastle.thaumicbases.block.entity.RelocatorBlockEntity;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B10 part A: the Thaumic Relocator. Push moves an entity along the facing, pull towards the block, sneaking reverses, redstone and a
 * solid block in front stop it, the range is 10 per chained relocator and ends at the first solid cube, no charge and no vis mean no motion, the
 * vis draw and cost follow the host Levitator's rule, an empty beam is searched again only every 10 ticks, a wand turns the facing, placement
 * orientation, recipes and research. The block entity is ticked by hand ({@link RelocatorBlockEntity#tick}) inside one test step, so no other tick
 * touches the entities. Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB10Tests {
    private static final String NS = "thaumicbases";

    private BasesB10Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    /** Loads every chunk along the column of blocks {@code from} .. {@code to} (the range walk stops at an unloaded block). */
    private static void load(ServerLevel level, BlockPos from, BlockPos to) {
        for (int i = 0; i <= 8; i++) {
            level.getChunkAt(from.offset((to.getX() - from.getX()) * i / 8, 0, (to.getZ() - from.getZ()) * i / 8));
        }
    }

    /** A stone floor 61 wide along z, then air above it, with a stone wall 12 blocks north of the centre: returns the centre (floor level). */
    private static BlockPos arena(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(2, 151, 2));
        load(level, centre.offset(0, 0, -40), centre.offset(0, 0, 40));
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -40; dz <= 40; dz++) {
                level.setBlock(centre.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), 18);
                for (int dy = 1; dy <= 5; dy++) {
                    level.setBlock(centre.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 18);
                }
            }
        }
        return centre;
    }

    private static void clear(ServerLevel level, BlockPos centre) {
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-3, 1, -40), centre.offset(3, 6, 40))) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 18);
            }
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(centre).inflate(8, 14, 45))) {
            m.discard();
        }
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 45))) {
            e.discard();
        }
    }

    private static BlockState relocator(boolean pull, Direction facing) {
        Block block = (pull ? TBBlocks.RELOCATOR_PULL : TBBlocks.RELOCATOR_PUSH).get();
        return block.defaultBlockState().setValue(TBRelocatorBlock.FACING, facing);
    }

    private static RelocatorBlockEntity place(ServerLevel level, BlockPos pos, boolean pull, Direction facing) {
        level.setBlock(pos, relocator(pull, facing), 18);
        return (RelocatorBlockEntity) level.getBlockEntity(pos);
    }

    private static void tick(ServerLevel level, BlockPos pos) {
        RelocatorBlockEntity.tick(level, pos, level.getBlockState(pos), (RelocatorBlockEntity) level.getBlockEntity(pos));
    }

    private static Cow cow(ServerLevel level, BlockPos pos) {
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
        cow.setPersistenceRequired();
        cow.setNoAi(true);
        level.addFreshEntity(cow);
        cow.setDeltaMovement(Vec3.ZERO);
        return cow;
    }

    /** One relocator at {@code centre.above()} facing north with a wall 12 blocks away (range 10: one relocator), a cow 3 blocks in front: the motion after one tick. */
    private static Vec3 oneTick(GameTestHelper helper, boolean pull, boolean sneaking, boolean powered, boolean blockedFront, int charge, Vec3 start) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        level.setBlock(pos.north(12), Blocks.STONE.defaultBlockState(), 18);
        RelocatorBlockEntity be = place(level, pos, pull, Direction.NORTH);
        be.setCharge(charge);
        if (powered) {
            level.setBlock(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        }
        if (blockedFront) {
            level.setBlock(pos.north(), Blocks.STONE.defaultBlockState(), 3);
        }
        Cow cow = cow(level, pos.north(3));
        cow.setShiftKeyDown(sneaking);
        cow.setDeltaMovement(start);
        cow.fallDistance = 5.0F;
        tick(level, pos);
        Vec3 motion = cow.getDeltaMovement();
        float fall = cow.fallDistance;
        clear(level, centre);
        level.setBlock(pos.north(12), Blocks.AIR.defaultBlockState(), 18);
        last = fall;
        return motion;
    }

    private static float last;

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_push(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Vec3 m = oneTick(helper, false, false, false, false, 100000, Vec3.ZERO);
        expect(problems, Math.abs(m.z + 0.1D) < 1.0E-6D && m.x == 0.0D && m.y == 0.0D, "push facing north gave motion " + m + ", expected (0, 0, -0.1)");
        expect(problems, last == 0.0F, "the fall distance was not reset: " + last);
        Vec3 fast = oneTick(helper, false, false, false, false, 100000, new Vec3(0.0D, 0.0D, -0.34D));
        expect(problems, Math.abs(fast.z + 0.35D) < 1.0E-6D, "the speed was not clamped to 0.35: " + fast.z);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_pull(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Vec3 m = oneTick(helper, true, false, false, false, 100000, Vec3.ZERO);
        expect(problems, Math.abs(m.z - 0.1D) < 1.0E-6D && m.x == 0.0D && m.y == 0.0D, "pull facing north gave motion " + m + ", expected (0, 0, +0.1)");
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_sneaking(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Vec3 push = oneTick(helper, false, true, false, false, 100000, Vec3.ZERO);
        expect(problems, Math.abs(push.z - 0.1D) < 1.0E-6D, "a sneaking entity in a push beam got " + push + ", expected +0.1 (towards the block)");
        Vec3 pull = oneTick(helper, true, true, false, false, 100000, Vec3.ZERO);
        expect(problems, Math.abs(pull.z + 0.1D) < 1.0E-6D, "a sneaking entity in a pull beam got " + pull + ", expected -0.1 (away)");
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_stops(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Vec3 powered = oneTick(helper, false, false, true, false, 100000, Vec3.ZERO);
        expect(problems, powered.equals(Vec3.ZERO), "a redstone-powered relocator moved the entity: " + powered);
        Vec3 blocked = oneTick(helper, false, false, false, true, 100000, Vec3.ZERO);
        expect(problems, blocked.equals(Vec3.ZERO), "a relocator with a solid block in front moved the entity: " + blocked);
        // the powered relocator also has no ticker at all (idle content costs nothing)
        ServerLevel level = helper.getLevel();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        place(level, pos, false, Direction.NORTH);
        level.setBlock(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        BlockState state = level.getBlockState(pos);
        expect(problems, state.getValue(TBRelocatorBlock.POWERED), "the redstone block did not power the relocator");
        expect(problems, ((TBRelocatorBlock) state.getBlock()).getTicker(level, state, dev.movingcastle.thaumicbases.registry.TBBlockEntities.RELOCATOR.get()) == null,
                "a powered relocator still has a ticker");
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_range(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos front = centre.above();
        Direction north = Direction.NORTH;
        level.setBlock(front.north(25), Blocks.STONE.defaultBlockState(), 18);
        place(level, front, false, north);
        expect(problems, RelocatorBlockEntity.rangeAt(level, front, north) == 10, "one relocator reaches " + RelocatorBlockEntity.rangeAt(level, front, north) + ", expected 10");
        place(level, front.south(), true, north);   // a pull relocator behind counts too (the original counts every relocator)
        expect(problems, RelocatorBlockEntity.rangeAt(level, front, north) == 20, "two chained relocators reach " + RelocatorBlockEntity.rangeAt(level, front, north) + ", expected 20");
        place(level, front.south(2), false, north);
        expect(problems, RelocatorBlockEntity.rangeAt(level, front, north) == 24, "three chained relocators reach " + RelocatorBlockEntity.rangeAt(level, front, north)
                + ", expected 24 (a wall 25 blocks away stops the 30)");
        expect(problems, RelocatorBlockEntity.rangeAt(level, front.south(), north) == 20, "the middle relocator (two in its chain) reaches "
                + RelocatorBlockEntity.rangeAt(level, front.south(), north) + ", expected 20 (it sees the front one as free)");
        // a glass pane or a slab does not stop the beam; a full solid cube does, and the free blocks before it count
        level.setBlock(front.north(3), Blocks.GLASS.defaultBlockState(), 18);
        expect(problems, RelocatorBlockEntity.rangeAt(level, front, north) == 24, "glass stopped the beam: " + RelocatorBlockEntity.rangeAt(level, front, north));
        level.setBlock(front.north(5), Blocks.STONE.defaultBlockState(), 18);
        expect(problems, RelocatorBlockEntity.rangeAt(level, front, north) == 4, "a stone block 5 away left a range of " + RelocatorBlockEntity.rangeAt(level, front, north) + ", expected 4");
        level.setBlock(front.north(5), Blocks.AIR.defaultBlockState(), 18);
        // the cost per carried entity per tick: the host Levitator's rule (2 charge per block of reach), for 10, 20 and 40
        expect(problems, RelocatorBlockEntity.costPerEntity(10) == 20 && RelocatorBlockEntity.costPerEntity(20) == 40 && RelocatorBlockEntity.costPerEntity(40) == 80,
                "the cost rule is not 2 per block of reach");
        level.setBlock(front.north(25), Blocks.AIR.defaultBlockState(), 18);
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_vis(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        AuraHelper.drainVis(level, pos, 100000.0F, false);   // an empty aura, no charge
        level.setBlock(pos.north(12), Blocks.STONE.defaultBlockState(), 18);
        RelocatorBlockEntity be = place(level, pos, false, Direction.NORTH);
        Cow cow = cow(level, pos.north(3));
        tick(level, pos);
        expect(problems, cow.getDeltaMovement().equals(Vec3.ZERO), "an empty aura and no charge still moved the entity: " + cow.getDeltaMovement());
        expect(problems, be.charge() == 0, "the charge is " + be.charge());
        AuraHelper.addVis(level, pos, 50.0F);
        float before = AuraHelper.getVis(level, pos);
        tick(level, pos);
        float taken = before - AuraHelper.getVis(level, pos);
        int range = be.range();
        expect(problems, range == 10, "the range was " + range + ", expected 10 (one relocator)");
        expect(problems, Math.abs(cow.getDeltaMovement().z + 0.1D) < 1.0E-6D, "with vis the entity got " + cow.getDeltaMovement());
        expect(problems, Math.abs(taken - 1.0F) < 0.05F, "the aura lost " + taken + " vis, expected 1");
        expect(problems, be.charge() == RelocatorBlockEntity.CHARGE_PER_VIS - RelocatorBlockEntity.costPerEntity(range),
                "the charge is " + be.charge() + ", expected " + (RelocatorBlockEntity.CHARGE_PER_VIS - RelocatorBlockEntity.costPerEntity(range)));
        // two entities carry for twice the price
        Cow second = cow(level, pos.north(4));
        int charge = be.charge();
        tick(level, pos);
        expect(problems, charge - be.charge() == 2 * RelocatorBlockEntity.costPerEntity(range), "two entities cost " + (charge - be.charge()) + " charge, expected "
                + 2 * RelocatorBlockEntity.costPerEntity(range));
        AuraHelper.drainVis(level, pos, 100000.0F, false);
        level.setBlock(pos.north(12), Blocks.AIR.defaultBlockState(), 18);
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    /** An empty beam is searched again only every 10 ticks: an entity that steps in is moved at the 10th tick after the empty one, not before. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_idle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        level.setBlock(pos.north(12), Blocks.STONE.defaultBlockState(), 18);
        RelocatorBlockEntity be = place(level, pos, false, Direction.NORTH);
        be.setCharge(100000);
        tick(level, pos);   // empty beam: the next search is 10 ticks away
        Cow cow = cow(level, pos.north(3));
        int firstMoved = -1;
        for (int t = 1; t <= 12 && firstMoved < 0; t++) {
            tick(level, pos);
            if (!cow.getDeltaMovement().equals(Vec3.ZERO)) {
                firstMoved = t;
            }
        }
        expect(problems, firstMoved == RelocatorBlockEntity.IDLE_RESCAN, "the entity was first moved on tick " + firstMoved + " after the empty search, expected "
                + RelocatorBlockEntity.IDLE_RESCAN);
        // a neighbour change marks the cache stale and ends the wait at once
        be.setCharge(100000);
        cow.setDeltaMovement(Vec3.ZERO);
        tick(level, pos);   // moves it (the beam is busy)
        cow.discard();
        tick(level, pos);   // empty again
        Cow other = cow(level, pos.north(2));
        be.markStale();
        tick(level, pos);
        expect(problems, !other.getDeltaMovement().equals(Vec3.ZERO), "a neighbour change did not end the idle wait");
        level.setBlock(pos.north(12), Blocks.AIR.defaultBlockState(), 18);
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_wand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        place(level, pos, true, Direction.NORTH);
        ServerPlayer player = TestSupport.player(helper, "basesb10");
        player.setItemInHand(InteractionHand.MAIN_HAND, TestSupport.fullWand());
        click(player, pos, Direction.EAST);
        BlockState state = level.getBlockState(pos);
        expect(problems, state.getValue(TBRelocatorBlock.FACING) == Direction.EAST, "a wand click on the east side gave facing " + state.getValue(TBRelocatorBlock.FACING));
        expect(problems, state.getBlock() == TBBlocks.RELOCATOR_PULL.get(), "the click changed the variant");
        player.setShiftKeyDown(true);
        click(player, pos, Direction.EAST);
        expect(problems, level.getBlockState(pos).getValue(TBRelocatorBlock.FACING) == Direction.WEST, "a sneaking wand click on the east side gave facing "
                + level.getBlockState(pos).getValue(TBRelocatorBlock.FACING) + ", expected west");
        player.setShiftKeyDown(false);
        click(player, pos, Direction.UP);
        expect(problems, level.getBlockState(pos).getValue(TBRelocatorBlock.FACING) == Direction.UP, "a wand click on the top gave " + level.getBlockState(pos).getValue(TBRelocatorBlock.FACING));
        // without a wand nothing turns it
        player.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        click(player, pos, Direction.SOUTH);
        expect(problems, level.getBlockState(pos).getValue(TBRelocatorBlock.FACING) == Direction.UP, "an empty hand turned the relocator");
        // placement: the device faces the placer
        player.setYRot(180.0F);   // looking north
        player.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 5.5D);
        expect(problems, TBRelocatorBlock.orientation(pos, player) == Direction.SOUTH, "placed by a player looking north (four blocks away) it faces "
                + TBRelocatorBlock.orientation(pos, player) + ", expected south (towards the player)");
        player.setPos(pos.getX() + 0.5D, pos.getY() + 1.5D, pos.getZ() + 0.5D);
        expect(problems, TBRelocatorBlock.orientation(pos, player) == Direction.UP, "placed from above it faces " + TBRelocatorBlock.orientation(pos, player) + ", expected up");
        player.setPos(pos.getX() + 0.5D, pos.getY() - 2.5D, pos.getZ() + 0.5D);
        expect(problems, TBRelocatorBlock.orientation(pos, player) == Direction.DOWN, "placed from below it faces " + TBRelocatorBlock.orientation(pos, player) + ", expected down");
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    // ================================================================ part B: the Overchanting Table and the Entity Deconstructor

    private static final List<ServerPlayer> IN_LEVEL = new ArrayList<>();

    private static ServerPlayer playerAt(GameTestHelper helper, BlockPos at) {
        ServerPlayer player = TestSupport.player(helper, "basesb10b");
        player.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 0.0F, 0.0F);
        player.setHealth(player.getMaxHealth());
        helper.getLevel().addFreshEntity(player);
        IN_LEVEL.add(player);
        return player;
    }

    private static void finish(GameTestHelper helper, List<String> problems) {
        IN_LEVEL.forEach(net.minecraft.world.entity.Entity::discard);
        IN_LEVEL.clear();
        TestSupport.done(helper, problems);
    }

    private static net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> ench(ServerLevel level,
            net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key) {
        return level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(key);
    }

    private static net.minecraft.world.item.ItemStack enchantedSword(ServerLevel level) {
        net.minecraft.world.item.ItemStack sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
        sword.enchant(ench(level, net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 3);
        sword.enchant(ench(level, net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 2);
        return sword;
    }

    private static OverchanterBlockEntity table(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, TBBlocks.OVERCHANTER.get().defaultBlockState(), 3);
        return (OverchanterBlockEntity) level.getBlockEntity(pos);
    }

    private static void jar(ServerLevel level, BlockPos pos, int praecantatio) {
        level.setBlock(pos, com.leclowndu93150.thaumaturge.registry.TTBlocks.JAR_NORMAL.get().defaultBlockState(), 3);
        var jar = (com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar) level.getBlockEntity(pos);
        jar.fill(com.leclowndu93150.thaumaturge.api.aspect.Aspects.resolve(level, com.leclowndu93150.thaumaturge.api.aspect.TTAspects.PRAECANTATIO), praecantatio);
    }

    /** The whole overchanting: 32 draws, the levels at 16, the first enchantment in tooltip order +1 beyond its maximum, once each; no player means no finish. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_overchanter_work(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        OverchanterBlockEntity be = table(level, pos);
        be.container.setItem(0, enchantedSword(level));
        jar(level, pos.east(3), 100);
        ServerPlayer player = playerAt(helper, pos.east());
        player.giveExperienceLevels(40);
        expect(problems, be.canStart(), "a table with an enchanted sword cannot start");
        expect(problems, be.start() && be.started(), "start() did not start it");
        var order = dev.movingcastle.thaumicbases.machine.Overchanting.tooltipOrder(be.stack(), level.registryAccess());
        var first = order.get(0);
        int firstLevel = dev.movingcastle.thaumicbases.machine.Overchanting.enchantments(be.stack()).getLevel(first);
        for (int i = 0; i < 15; i++) {
            be.work(level);
        }
        expect(problems, be.time == 15 && !be.xpTaken && player.experienceLevel == 40, "after 15 draws: time " + be.time + ", levels " + player.experienceLevel);
        be.work(level);
        expect(problems, be.time == 16 && be.xpTaken && player.experienceLevel == 10, "after 16 draws: time " + be.time + ", xp " + be.xpTaken + ", levels " + player.experienceLevel);
        // (the 8 magic damage cannot be read here: Forge's fake players are invulnerable)
        for (int i = 0; i < 16; i++) {
            be.work(level);
        }
        var ench = dev.movingcastle.thaumicbases.machine.Overchanting.enchantments(be.stack());
        expect(problems, ench.getLevel(first) == firstLevel + 1, "the first enchantment in tooltip order went from " + firstLevel + " to " + ench.getLevel(first));
        expect(problems, dev.movingcastle.thaumicbases.machine.Overchanting.overchanted(be.stack()).size() == 1, "the overchanted list is "
                + dev.movingcastle.thaumicbases.machine.Overchanting.overchanted(be.stack()));
        expect(problems, !be.started() && be.time == 0 && !be.xpTaken, "the table did not reset");
        // the second round raises the other enchantment, the third cannot start
        player.giveExperienceLevels(30);
        be.start();
        for (int i = 0; i < 32; i++) {
            be.work(level);
        }
        var ench2 = dev.movingcastle.thaumicbases.machine.Overchanting.enchantments(be.stack());
        expect(problems, dev.movingcastle.thaumicbases.machine.Overchanting.overchanted(be.stack()).size() == 2, "after round two: "
                + dev.movingcastle.thaumicbases.machine.Overchanting.overchanted(be.stack()));
        expect(problems, order.stream().skip(1).anyMatch(h -> ench2.getLevel(h) > dev.movingcastle.thaumicbases.machine.Overchanting.enchantments(enchantedSword(level)).getLevel(h)),
                "round two raised no second enchantment");
        expect(problems, !be.canStart(), "a fully overchanted item can start again");
        // no player in range: the draws pass 16 and 32 and nothing finishes
        be.container.setItem(0, enchantedSword(level));
        player.giveExperienceLevels(-player.experienceLevel);
        be.start();
        for (int i = 0; i < 40; i++) {
            be.work(level);
        }
        expect(problems, be.started() && !be.xpTaken && dev.movingcastle.thaumicbases.machine.Overchanting.overchanted(be.stack()).isEmpty(),
                "without a 30-level player the table still finished (xp " + be.xpTaken + ")");
        // taking the item out cancels
        be.container.removeItem(0, 1);
        expect(problems, !be.started() && be.time == 0 && !be.xpTaken, "taking the item out did not cancel: started " + be.started() + ", time " + be.time);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos.east(3), Blocks.AIR.defaultBlockState(), 3);
        clear(level, centre);
        finish(helper, problems);
    }

    /** A failed draw counts -1; an unenchanted item, or one already overchanted, cannot start; the wand starts it with one click; there is no ticker while idle. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_overchanter_start(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        OverchanterBlockEntity be = table(level, pos);
        expect(problems, !be.canStart(), "an empty table can start");
        be.container.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
        expect(problems, !be.canStart(), "an unenchanted sword can start");
        be.container.setItem(0, enchantedSword(level));
        BlockState idle = level.getBlockState(pos);
        expect(problems, ((dev.movingcastle.thaumicbases.block.TBOverchanterBlock) idle.getBlock()).getTicker(level, idle,
                dev.movingcastle.thaumicbases.registry.TBBlockEntities.OVERCHANTER.get()) == null, "an idle table has a ticker");
        ServerPlayer player = playerAt(helper, pos.south(2));
        player.setItemInHand(InteractionHand.MAIN_HAND, TestSupport.fullWand());
        click(player, pos, Direction.UP);
        expect(problems, be.started(), "one wand click did not start the table");
        be.work(level);   // no source in reach
        expect(problems, be.time == -1, "a failed draw left the counter at " + be.time + ", expected -1");
        be.container.removeItem(0, 1);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        clear(level, centre);
        finish(helper, problems);
    }

    private static Cow deconCow(ServerLevel level, BlockPos pos) {
        Cow cow = cow(level, pos);
        cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100.0D);
        cow.setHealth(100.0F);
        return cow;
    }

    private static BlockState deconState(int crystals) {
        BlockState state = TBBlocks.ENTITY_DECONSTRUCTOR.get().defaultBlockState();
        for (int i = 0; i < crystals; i++) {
            state = state.setValue(dev.movingcastle.thaumicbases.block.TBEntityDeconstructorBlock.CRYSTALS.get(i), true);
        }
        return state;
    }

    /** The counter's pace: 1 + stability / 2 per tick to 40, in 5-tick steps (8, 8, 4, 4, 3, 3, 2 steps for 0 to 6 crystals); 4 and 5 crystals fire (the original skipped 40). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_decon_pace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        int[] expected = {8, 8, 4, 4, 3, 3, 2};
        for (int crystals = 0; crystals <= 6; crystals++) {
            level.setBlock(pos, deconState(crystals), 3);
            var be = (dev.movingcastle.thaumicbases.block.entity.DeconstructorBlockEntity) level.getBlockEntity(pos);
            Cow cow = deconCow(level, pos);
            int steps = 0;
            while (cow.getHealth() >= 100.0F && steps < 20) {
                be.step(level, pos, crystals, null);
                steps++;
            }
            expect(problems, steps == expected[crystals], crystals + " crystals fired after " + steps + " steps, expected " + expected[crystals]);
            expect(problems, Math.abs(cow.getHealth() - 99.0F) < 0.01F, crystals + " crystals did " + (100.0F - cow.getHealth()) + " damage, expected 1");
            cow.discard();
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    /** The owner gets an aspect at any distance; the warp roll is 1 in floor(max(1, 128 + 10 x crystals - distance)) and falls on the owner, never at six crystals. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_decon_owner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        expect(problems, dev.movingcastle.thaumicbases.block.entity.DeconstructorBlockEntity.warpRange(0, 0.0) == 128, "range 0 crystals at 0 blocks is not 128");
        expect(problems, dev.movingcastle.thaumicbases.block.entity.DeconstructorBlockEntity.warpRange(3, 10.0) == 148, "range 3 crystals at 10 blocks is not 148");
        expect(problems, dev.movingcastle.thaumicbases.block.entity.DeconstructorBlockEntity.warpRange(0, 500.0) == 1, "range far away is not 1");
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        for (int crystals : new int[] {0, 6}) {
            level.setBlock(pos, deconState(crystals), 3);
            var be = (dev.movingcastle.thaumicbases.block.entity.DeconstructorBlockEntity) level.getBlockEntity(pos);
            Cow cow = deconCow(level, pos);
            var aspects = com.leclowndu93150.thaumaturge.content.aspect.EntityAspects.of(cow);
            expect(problems, !aspects.isEmpty(), "a cow has no entity aspects");
            ServerPlayer owner = TestSupport.player(helper, "basesb10o");
            owner.moveTo(pos.getX() + 300.0D, pos.getY(), pos.getZ(), 0.0F, 0.0F);   // far away: the roll's range is 1 (always warp below six crystals)
            int warpBefore = com.leclowndu93150.thaumaturge.api.warp.WarpHelper.getWarp(owner).get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY);
            int before = aspects.entries().stream().mapToInt(e -> com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(owner, e.aspect())).sum();
            for (int i = 0; i < 20 && cow.getHealth() >= 100.0F; i++) {
                be.step(level, pos, crystals, owner);
            }
            int after = aspects.entries().stream().mapToInt(e -> com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(owner, e.aspect())).sum();
            int warp = com.leclowndu93150.thaumaturge.api.warp.WarpHelper.getWarp(owner).get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY) - warpBefore;
            expect(problems, after > before, crystals + " crystals: the far owner got no aspect (" + before + " to " + after + ")");
            expect(problems, warp == (crystals < 6 ? 1 : 0), crystals + " crystals: the far owner gained " + warp + " warp, expected " + (crystals < 6 ? 1 : 0));
            cow.discard();
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    /** Six crystals eat one dropped item per 40 ticks; five do not. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_decon_items(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        for (int crystals : new int[] {5, 6}) {
            level.setBlock(pos, deconState(crystals), 3);
            var be = (dev.movingcastle.thaumicbases.block.entity.DeconstructorBlockEntity) level.getBlockEntity(pos);
            ItemEntity item = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.2D, pos.getZ() + 0.5D, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 3));
            item.setNoGravity(true);
            level.addFreshEntity(item);
            expect(problems, !com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess.of(item.getItem()).isEmpty(), "an iron ingot has no aspects");
            for (int i = 0; i < 7; i++) {
                be.step(level, pos, crystals, null);
            }
            expect(problems, item.getItem().getCount() == 3, crystals + " crystals: the item was eaten early (" + item.getItem().getCount() + ")");
            be.step(level, pos, crystals, null);
            expect(problems, item.getItem().getCount() == (crystals == 6 ? 2 : 3), crystals + " crystals: " + item.getItem().getCount() + " left after 40 ticks");
            item.discard();
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    /** Crystals install by right click only with the advanced research, one of each kind, consumed; a click makes the owner; breaking drops them (J3). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_decon_crystals(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        level.setBlock(pos, deconState(0), 3);
        BlockState idle = level.getBlockState(pos);
        expect(problems, ((dev.movingcastle.thaumicbases.block.TBEntityDeconstructorBlock) idle.getBlock()).getTicker(level, idle,
                dev.movingcastle.thaumicbases.registry.TBBlockEntities.DECONSTRUCTOR.get()) == null, "an unowned deconstructor has a ticker");
        ServerPlayer player = TestSupport.player(helper, "basesb10c");
        net.minecraft.world.item.ItemStack air = new net.minecraft.world.item.ItemStack(BuiltInRegistriesItem("air_crystal_block"), 3);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        level.getBlockState(pos).useItemOn(air, level, player, InteractionHand.MAIN_HAND, hit);
        expect(problems, level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.TBEntityDeconstructorBlock.CRYSTALS.get(0)) == false && air.getCount() == 3,
                "a crystal was installed without the research");
        expect(problems, level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.TBEntityDeconstructorBlock.OWNED), "the click did not make an owner");
        TestSupport.grantResearch(player);
        level.getBlockState(pos).useItemOn(air, level, player, InteractionHand.MAIN_HAND, hit);
        expect(problems, level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.TBEntityDeconstructorBlock.CRYSTALS.get(0)) && air.getCount() == 2,
                "the air crystal was not installed and consumed (" + air.getCount() + " left)");
        level.getBlockState(pos).useItemOn(air, level, player, InteractionHand.MAIN_HAND, hit);
        expect(problems, air.getCount() == 2, "a second air crystal was consumed");
        var fire = new net.minecraft.world.item.ItemStack(BuiltInRegistriesItem("fire_crystal_block"));
        level.getBlockState(pos).useItemOn(fire, level, player, InteractionHand.MAIN_HAND, hit);
        expect(problems, dev.movingcastle.thaumicbases.block.TBEntityDeconstructorBlock.stability(level.getBlockState(pos)) == 2, "stability is "
                + dev.movingcastle.thaumicbases.block.TBEntityDeconstructorBlock.stability(level.getBlockState(pos)) + ", expected 2");
        var be = (dev.movingcastle.thaumicbases.block.entity.DeconstructorBlockEntity) level.getBlockEntity(pos);
        expect(problems, player.getUUID().equals(be.owner), "the owner is " + be.owner);
        // J3: breaking it drops the two installed crystals
        level.destroyBlock(pos, false);
        long drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0)).stream().filter(e -> e.getItem().getItem() instanceof net.minecraft.world.item.BlockItem).count();
        expect(problems, drops == 2, "breaking the deconstructor dropped " + drops + " crystal blocks, expected 2");
        clear(level, centre);
        TestSupport.done(helper, problems);
    }

    private static net.minecraft.world.item.Item BuiltInRegistriesItem(String path) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id(path));
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_machines_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String name : new String[] {"overchanter", "entity_deconstructor"}) {
            var holder = level.getRecipeManager().byKey(id("infusion/" + name)).orElse(null);
            expect(problems, holder != null && holder.value().getResultItem(level.registryAccess()).is(BuiltInRegistriesItem(name)), "infusion " + name + " is missing or wrong");
            expect(problems, holder != null && holder.value() instanceof ResearchGated g && g.researchGate().map(ResearchGate::entry).filter(id(name)::equals).isPresent(),
                    name + " recipe is not gated on its entry");
        }
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {{"overchanter", 6, -20, 0}, {"entity_deconstructor", 7, -19, 2}, {"entity_deconstructor_adv", 9, -19, 0}};
        for (Object[] row : table) {
            IResearchEntry e = entries.get(id((String) row[0]));
            if (e == null) {
                problems.add("entry " + row[0] + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], row[0] + " is at " + e.column() + "," + e.row());
            expect(problems, e.stages().get(0).warp() == (int) row[3], row[0] + " has warp " + e.stages().get(0).warp());
        }
        TestSupport.done(helper, problems);
    }

    private static void click(ServerPlayer player, BlockPos pos, Direction face) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit));
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b10_relocator_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String name : new String[] {"relocator_push", "relocator_pull"}) {
            var holder = level.getRecipeManager().byKey(id("arcane_workbench/" + name)).orElse(null);
            if (holder == null) {
                problems.add("recipe " + name + " is missing");
                continue;
            }
            expect(problems, holder.value().getResultItem(level.registryAccess()).is(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id(name))), name + " recipe makes the wrong item");
            expect(problems, holder.value() instanceof ResearchGated g && g.researchGate().map(ResearchGate::entry).filter(id("relocator")::equals).isPresent(),
                    name + " recipe is not gated on the relocator entry");
        }
        IResearchEntry e = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY).get(id("relocator"));
        if (e == null) {
            problems.add("research entry relocator is missing");
        } else {
            expect(problems, e.column() == 0 && e.row() == 8, "relocator is at " + e.column() + "," + e.row() + ", expected 0,8");
            expect(problems, e.stages().size() == 2 && e.stages().get(1).recipes().size() == 2, "the recipe page does not list both recipes");
            expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath("thaumaturge", "levitator")) && p.inherit()),
                    "relocator parents " + e.parents() + " lack the hidden host levitator");
        }
        TestSupport.done(helper, problems);
    }
}
