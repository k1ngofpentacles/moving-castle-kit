package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.research.ResearchUnlockConditions;
import com.leclowndu93150.thaumaturge.content.crucible.BlockEntityCrucible;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import dev.movingcastle.gadomancy.dropper.ArcaneDropperBlock;
import dev.movingcastle.gadomancy.dropper.ArcaneDropperEntity;
import dev.movingcastle.gadomancy.packager.ArcanePackagerBlock;
import dev.movingcastle.gadomancy.packager.ArcanePackagerEntity;
import dev.movingcastle.gadomancy.packager.PackageContents;
import dev.movingcastle.gadomancy.packager.PackageItem;
import dev.movingcastle.gadomancy.packager.PackagerResearch;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GDataComponents;
import dev.movingcastle.gadomancy.registry.GItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * G3-2: the arcane dropper (the box as an inventory, flat faces, comparator, the crucible hand-over) and the arcane packager (both modes,
 * redstone and auto-start, disguise, overpressure, automation faces) with the packages.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyLogisticsTests {
    private static final String NS = "gadomancy";
    private static final String BATCH = "gadomancy_g32";

    private GadomancyLogisticsTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static void dropper(ServerLevel level, BlockPos pos, Direction facing, boolean flipped) {
        level.removeBlock(pos, false);
        level.setBlock(pos, GBlocks.ARCANE_DROPPER.get().defaultBlockState().setValue(ArcaneDropperBlock.FACING, facing)
                .setValue(ArcaneDropperBlock.FLIPPED, flipped), 3);
    }

    private static ArcaneDropperEntity dropperBe(ServerLevel level, BlockPos pos) {
        return (ArcaneDropperEntity) level.getBlockEntity(pos);
    }

    private static Direction flatFace(BlockState state) {
        for (Direction d : Direction.values()) {
            if (ArcaneDropperBlock.isFlatFace(state, d)) {
                return d;
            }
        }
        throw new IllegalStateException("no flat face");
    }

    private static ItemEntity spawn(ServerLevel level, Vec3 at, ItemStack stack) {
        ItemEntity entity = new ItemEntity(level, at.x, at.y, at.z, stack);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.setNoPickUpDelay();
        level.addFreshEntity(entity);
        return entity;
    }

    private static ArcanePackagerEntity packager(ServerLevel level, BlockPos pos, Direction facing) {
        level.removeBlock(pos, false);
        level.setBlock(pos, GBlocks.ARCANE_PACKAGER.get().defaultBlockState().setValue(ArcanePackagerBlock.FACING, facing), 3);
        return (ArcanePackagerEntity) level.getBlockEntity(pos);
    }

    private static ItemStack stack(net.minecraft.world.item.Item item, int count) {
        return new ItemStack(item, count);
    }

    private static int count(ServerLevel level, BlockPos pos, double r, net.minecraft.world.item.Item item) {
        int n = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(r))) {
            if (e.getItem().is(item)) {
                n += e.getItem().getCount();
            }
        }
        return n;
    }

    /**
     * The overpressure drop happens about 48 ticks after the rising edge (the packager's work time) and throws each stack with up to
     * 0.35 per axis, so at the old 60-tick check the stacks were still flying and some had left the radius-3 count box
     * (cause of the 2026-11-27 flake, packtest notes g-flake-packager). A ring of stone two blocks out keeps them inside the box
     * (walls only: the throw rises under 1.5 blocks), and the check runs after they have landed.
     */
    private static final int OVERPRESSURE_CHECK = 110;

    private static void cage(ServerLevel level, BlockPos pos) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) == 2) {
                    for (int dy = -2; dy <= 3; dy++) {
                        level.setBlock(pos.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), 3);
                    }
                }
            }
        }
    }

    private static void clearItems(ServerLevel level, BlockPos pos, double r) {
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(r))) {
            e.discard();
        }
    }

    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> playerList(GameTestHelper helper) {
        try {
            java.lang.reflect.Field field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
            field.setAccessible(true);
            return (List<ServerPlayer>) field.get(helper.getLevel().getServer().getPlayerList());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ dropper

    /** Inserting into an empty slot spawns the item at the front face: speed 0.1 outward, pickup delay 3; a simulated insert spawns nothing. */
    @GameTest(batch = BATCH, template = "empty")
    public static void dropper_insert_spawns_the_item_in_front(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 3, 5);
        dropper(level, pos, Direction.SOUTH, false);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, flatFace(level.getBlockState(pos)));
        if (handler == null) {
            problems.add("no handler on a flat face");
            TestSupport.done(helper, problems);
            return;
        }
        if (handler.getSlots() != 10) {
            problems.add("an empty box shows " + handler.getSlots() + " slots, expected the 10 empty ones");
        }
        ItemStack left = handler.insertItem(handler.getSlots() - 1, stack(Items.COBBLESTONE, 5), true);
        if (!left.isEmpty() || count(level, pos, 4, Items.COBBLESTONE) != 0) {
            problems.add("a simulated insert changed the world or refused (left " + left + ")");
        }
        left = handler.insertItem(handler.getSlots() - 1, stack(Items.COBBLESTONE, 5), false);
        List<ItemEntity> spawned = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3));
        if (!left.isEmpty() || spawned.size() != 1) {
            problems.add("insert left " + left + " and spawned " + spawned.size() + " entities");
        } else {
            ItemEntity e = spawned.get(0);
            if (e.getItem().getCount() != 5) {
                problems.add("spawned " + e.getItem());
            }
            if (Math.abs(e.getX() - (pos.getX() + 0.5)) > 1e-6 || Math.abs(e.getZ() - (pos.getZ() + 1.0)) > 1e-6 || Math.abs(e.getY() - (pos.getY() + 0.25)) > 1e-6) {
                problems.add("spawned at " + e.position() + ", expected the south face at quarter height");
            }
            Vec3 v = e.getDeltaMovement();
            if (Math.abs(v.z - 0.1) > 1e-6 || Math.abs(v.x) > 1e-6 || Math.abs(v.y) > 1e-6) {
                problems.add("speed " + v + ", expected 0.1 outward");
            }
            if (!e.hasPickUpDelay()) {
                problems.add("the spawned item has no pickup delay");
            }
        }
        if (handler.getSlots() != 11) {
            problems.add("with one item in the box there are " + handler.getSlots() + " slots, expected 11");
        }
        TestSupport.done(helper, problems);
    }

    /** Extract shrinks, then discards the item entity; an item still in its pickup delay is not offered. */
    @GameTest(batch = BATCH, template = "empty")
    public static void dropper_extract_from_the_items_in_the_box(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 3, 5);
        dropper(level, pos, Direction.NORTH, false);
        Vec3 box = Vec3.atCenterOf(pos.relative(Direction.NORTH, 2));
        ItemEntity ready = spawn(level, box, stack(Items.IRON_INGOT, 8));
        ItemEntity edge = spawn(level, box.add(1.4, 1.4, -1.4), stack(Items.GOLD_INGOT, 2));    // inside the box corner
        ItemEntity outside = spawn(level, box.add(2.0, 0, 0), stack(Items.DIAMOND, 1));          // outside it
        ItemEntity waiting = spawn(level, box.add(-1, 0, 0), stack(Items.EMERALD, 1));
        waiting.setPickUpDelay(40);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, flatFace(level.getBlockState(pos)));
        if (handler.getSlots() != 3 + 10) {
            problems.add("the box holds three items (outside one not counted) but there are " + handler.getSlots() + " slots");
        }
        int ironSlot = -1;
        int emeraldSlot = -1;
        for (int i = 0; i < handler.getSlots(); i++) {
            if (handler.getStackInSlot(i).is(Items.IRON_INGOT)) {
                ironSlot = i;
            }
            if (handler.getStackInSlot(i).is(Items.EMERALD)) {
                emeraldSlot = i;
            }
        }
        if (ironSlot < 0 || emeraldSlot < 0) {
            problems.add("slots do not show the items in the box");
        } else {
            if (!handler.extractItem(emeraldSlot, 1, false).isEmpty() || waiting.isRemoved()) {
                problems.add("an item in its pickup delay was extracted");
            }
            ItemStack simulated = handler.extractItem(ironSlot, 3, true);
            if (simulated.getCount() != 3 || ready.getItem().getCount() != 8) {
                problems.add("simulated extract gave " + simulated + " and left " + ready.getItem());
            }
            ItemStack part = handler.extractItem(ironSlot, 3, false);
            if (part.getCount() != 3 || ready.getItem().getCount() != 5) {
                problems.add("extract 3 gave " + part + " and left " + ready.getItem());
            }
            ItemStack rest = handler.extractItem(ironSlot, 64, false);
            if (rest.getCount() != 5 || !ready.isRemoved()) {
                problems.add("extract all gave " + rest + ", entity removed: " + ready.isRemoved());
            }
        }
        if (outside.isRemoved() || edge.isRemoved()) {
            problems.add("extracting touched other entities");
        }
        TestSupport.done(helper, problems);
    }

    /** Capability on exactly the three flat faces, for every facing and flip, and never on the facing face. */
    @GameTest(batch = BATCH, template = "empty")
    public static void dropper_flat_faces_only(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 3, 5);
        for (Direction facing : Direction.values()) {
            for (boolean flipped : new boolean[] {false, true}) {
                dropper(level, pos, facing, flipped);
                int handlers = 0;
                for (Direction face : Direction.values()) {
                    boolean has = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, face) != null;
                    if (has) {
                        handlers++;
                    }
                    if (has && face == facing) {
                        problems.add(facing + "/" + flipped + ": a handler on the open face");
                    }
                }
                if (handlers != 3) {
                    problems.add(facing + "/" + flipped + ": " + handlers + " faces have a handler, expected 3");
                }
                if (level.getCapability(Capabilities.ItemHandler.BLOCK, pos, facing.getOpposite()) == null) {
                    problems.add(facing + "/" + flipped + ": no handler on the back face");
                }
                // the faces of the rotated axis are the windows (no handler): two opposite faces, neither the open nor the back one
                int axisless = 0;
                for (Direction face : Direction.values()) {
                    if (face.getAxis() != facing.getAxis() && level.getCapability(Capabilities.ItemHandler.BLOCK, pos, face) == null) {
                        axisless++;
                    }
                }
                if (axisless != 2) {
                    problems.add(facing + "/" + flipped + ": " + axisless + " side faces without a handler, expected 2");
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The comparator reads the box as an inventory. */
    @GameTest(batch = BATCH, template = "empty")
    public static void dropper_comparator_reads_the_box(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 3, 5);
        dropper(level, pos, Direction.EAST, false);
        BlockState state = level.getBlockState(pos);
        if (!state.hasAnalogOutputSignal()) {
            problems.add("no analog output");
        }
        if (state.getAnalogOutputSignal(level, pos) != 0) {
            problems.add("an empty box reads " + state.getAnalogOutputSignal(level, pos));
        }
        helper.runAfterDelay(2, () -> {
            spawn(level, Vec3.atCenterOf(pos.relative(Direction.EAST, 2)), stack(Items.COBBLESTONE, 64));
            helper.runAfterDelay(2, () -> {
                int signal = level.getBlockState(pos).getAnalogOutputSignal(level, pos);
                if (signal < 1) {
                    problems.add("a full stack in the box reads " + signal);
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    /** The dropper's flip bit follows the original's yaw and pitch rule at a few sample looks. */
    @GameTest(batch = BATCH, template = "empty")
    public static void dropper_flip_rule(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // a vertical dropper: yaw + 180 within 45 degrees of 0/360 or of 180
        if (!ArcaneDropperBlock.flippedFor(Direction.DOWN, 0.0F, 0.0F) || ArcaneDropperBlock.flippedFor(Direction.DOWN, 90.0F, 0.0F)
                || !ArcaneDropperBlock.flippedFor(Direction.UP, 180.0F, 0.0F) || ArcaneDropperBlock.flippedFor(Direction.UP, -90.0F, 0.0F)) {
            problems.add("vertical flip rule differs from BlockArcaneDropper.java:79-104");
        }
        // a wall dropper: flipped when the yaw offset is smaller than the pitch
        if (ArcaneDropperBlock.flippedFor(Direction.NORTH, 0.0F, 0.0F) || !ArcaneDropperBlock.flippedFor(Direction.NORTH, 0.0F, 30.0F)
                || !ArcaneDropperBlock.flippedFor(Direction.EAST, 90.0F, 30.0F) || ArcaneDropperBlock.flippedFor(Direction.WEST, 0.0F, 0.0F)) {
            problems.add("wall flip rule differs from the original");
        }
        TestSupport.done(helper, problems);
    }

    /**
     * Q8 (a): over a filled crucible the owner (online) hands the item in as its owner (it dissolves into aspects); without an owner, or with the
     * owner offline, the item drops as usual.
     */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 600)
    public static void dropper_over_a_crucible_hands_the_item_to_its_owner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (AspectIndexAccess.of(Items.COBBLESTONE).isEmpty()) {
                        throw new GameTestAssertException("waiting for Thaumaturge's aspect index");
                    }
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    ServerPlayer owner = TestSupport.player(helper, "g32");
                    BlockPos crucible = at(helper, 5, 2, 5);
                    BlockPos pos = crucible.above();
                    level.setBlock(crucible, TTBlocks.CRUCIBLE.get().defaultBlockState(), 3);
                    BlockEntityCrucible be = (BlockEntityCrucible) level.getBlockEntity(crucible);
                    be.getTank().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
                    dropper(level, pos, Direction.DOWN, false);
                    IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, flatFace(level.getBlockState(pos)));
                    // no owner: the item drops (into the crucible's space, as a normal drop)
                    handler.insertItem(handler.getSlots() - 1, stack(Items.COBBLESTONE, 1), false);
                    if (count(level, pos, 3, Items.COBBLESTONE) != 1 || be.getAspects().totalAmount() != 0) {
                        problems.add("without an owner the item should drop and the crucible stay empty (dropped "
                                + count(level, pos, 3, Items.COBBLESTONE) + ", aspects " + be.getAspects().totalAmount() + ")");
                    }
                    clearItems(level, pos, 4);
                    // owner set but offline: the same
                    dropperBe(level, pos).setOwner(owner.getUUID());
                    handler.insertItem(handler.getSlots() - 1, stack(Items.COBBLESTONE, 1), false);
                    if (count(level, pos, 3, Items.COBBLESTONE) != 1 || be.getAspects().totalAmount() != 0) {
                        problems.add("with the owner offline the item should drop");
                    }
                    clearItems(level, pos, 4);
                    // owner online: a simulated insert never touches the crucible, a real one dissolves the item
                    List<ServerPlayer> online = playerList(helper);
                    online.add(owner);
                    try {
                        handler.insertItem(handler.getSlots() - 1, stack(Items.COBBLESTONE, 1), true);
                        if (be.getAspects().totalAmount() != 0) {
                            problems.add("a simulated insert changed the crucible");
                        }
                        // a stack of 4: the host's smelt loop takes about half per call, the dropper calls again until all is in
                        ItemStack left = handler.insertItem(handler.getSlots() - 1, stack(Items.COBBLESTONE, 4), false);
                        if (!left.isEmpty()) {
                            problems.add("the insert reported " + left + " left");
                        }
                    } finally {
                        online.remove(owner);
                    }
                    if (be.getAspects().totalAmount() <= 0) {
                        problems.add("the crucible took nothing from its owner's dropper");
                    }
                    if (count(level, pos, 3, Items.COBBLESTONE) != 0) {
                        problems.add("the dissolved cobblestone also dropped (" + count(level, pos, 3, Items.COBBLESTONE) + ")");
                    }
                    TestSupport.done(helper, problems);
                });
    }

    /** The idle ticker queries the box once per 20 ticks and a stale cache is refreshed on the next access. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 100)
    public static void dropper_cache_follows_the_world(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 3, 5);
        dropper(level, pos, Direction.NORTH, false);
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, flatFace(level.getBlockState(pos)));
        int before = handler.getSlots();
        helper.runAfterDelay(2, () -> {
            ItemEntity e = spawn(level, Vec3.atCenterOf(pos.relative(Direction.NORTH, 2)), stack(Items.STICK, 3));
            if (handler.getSlots() != before + 1 && handler.getSlots() != before) {
                problems.add("slot count jumped to " + handler.getSlots());
            }
            helper.runAfterDelay(2, () -> {
                if (handler.getSlots() != before + 1) {
                    problems.add("the next tick's access did not see the new item (" + handler.getSlots() + " slots)");
                }
                e.discard();
                helper.runAfterDelay(2, () -> {
                    if (handler.getSlots() != before) {
                        problems.add("a removed item still shows after a tick (" + handler.getSlots() + " slots)");
                    }
                    TestSupport.done(helper, problems);
                });
            });
        });
    }

    // ------------------------------------------------------------------ packager

    private static void fillNine(ArcanePackagerEntity be) {
        be.setItem(0, stack(Items.COBBLESTONE, 40));
        be.setItem(1, stack(Items.COBBLESTONE, 40));    // merges with slot 0: 64 + 16
        be.setItem(2, stack(Items.STICK, 3));
    }

    /** Leather and string: one of each used, nine stacks merged into the package, output in slot 11, the contents emptied. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void packager_leather_pack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ArcanePackagerEntity be = packager(level, at(helper, 5, 2, 5), Direction.NORTH);
        fillNine(be);
        be.setItem(9, stack(Items.LEATHER, 2));
        be.setItem(10, stack(Items.STRING, 2));
        if (!be.canPack()) {
            problems.add("cannot pack with leather, string and contents");
        }
        be.risingEdge();
        if (be.getProgress() != 0) {
            problems.add("progress " + be.getProgress() + " after the start");
        }
        helper.runAfterDelay(60, () -> {
            ItemStack out = be.getItem(11);
            if (!out.is(GItems.ARCANE_PACKAGE.get())) {
                problems.add("output is " + out);
            } else {
                List<ItemStack> in = PackageItem.contentsOf(out);
                int cobble = in.stream().filter(s -> s.is(Items.COBBLESTONE)).mapToInt(ItemStack::getCount).sum();
                int sticks = in.stream().filter(s -> s.is(Items.STICK)).mapToInt(ItemStack::getCount).sum();
                if (in.size() != 3 || cobble != 80 || sticks != 3 || in.stream().anyMatch(s -> s.getCount() > s.getMaxStackSize())) {
                    problems.add("package holds " + in + " (expected 64 + 16 cobblestone merged, 3 sticks)");
                }
            }
            for (int i = 0; i < 9; i++) {
                if (!be.getItem(i).isEmpty()) {
                    problems.add("slot " + i + " not emptied: " + be.getItem(i));
                }
            }
            if (be.getItem(9).getCount() != 1 || be.getItem(10).getCount() != 1 || be.getProgress() != -1) {
                problems.add("leather " + be.getItem(9) + ", string " + be.getItem(10) + ", progress " + be.getProgress());
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Essentia mode: four of the eight fabrico per package, nothing from leather and string. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void packager_essentia_pack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ArcanePackagerEntity be = packager(level, at(helper, 5, 2, 5), Direction.SOUTH);
        be.applyButton(0);
        be.setItem(0, stack(Items.APPLE, 7));
        be.setItem(9, stack(Items.LEATHER, 1));
        var fabrico = Aspects.resolve(level, TTAspects.FABRICO);
        var aer = Aspects.resolve(level, TTAspects.AER);
        if (be.insert(aer, 3, Direction.UP, false) != 0 || be.amount() != 0) {
            problems.add("took another aspect");
        }
        if (be.insert(fabrico, 20, Direction.UP, false) != 8 || be.amount() != 8) {
            problems.add("fabrico: took " + be.amount() + " of 20 (capacity 8 expected)");
        }
        if (be.insert(fabrico, 1, Direction.NORTH, true) != 0 || level.getCapability(com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities.STORAGE, be.getBlockPos(), Direction.NORTH) != null) {
            problems.add("essentia accepted or exposed on a side face");
        }
        be.risingEdge();
        helper.runAfterDelay(60, () -> {
            if (!be.getItem(11).is(GItems.ARCANE_PACKAGE_ESSENTIA.get())) {
                problems.add("output is " + be.getItem(11));
            }
            if (be.amount() != 4) {
                problems.add("fabrico left " + be.amount() + ", expected 4");
            }
            if (be.getItem(9).getCount() != 1) {
                problems.add("leather was used in essentia mode");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** No package without the cost or without contents; a full output slot blocks. */
    @GameTest(batch = BATCH, template = "empty")
    public static void packager_needs_its_cost(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ArcanePackagerEntity be = packager(level, at(helper, 5, 2, 5), Direction.EAST);
        be.setItem(0, stack(Items.APPLE, 1));
        be.risingEdge();
        if (be.getProgress() != -1) {
            problems.add("started with no leather and no string");
        }
        be.setItem(9, stack(Items.LEATHER, 1));
        be.risingEdge();
        if (be.getProgress() != -1) {
            problems.add("started with leather and no string");
        }
        be.setItem(10, stack(Items.STRING, 1));
        be.setItem(11, stack(Items.STONE, 1));
        be.risingEdge();
        if (be.getProgress() != -1) {
            problems.add("started with the output slot full");
        }
        be.setItem(11, ItemStack.EMPTY);
        be.setItem(0, ItemStack.EMPTY);
        be.risingEdge();
        if (be.getProgress() != -1) {
            problems.add("started with nothing to pack");
        }
        be.setItem(0, stack(Items.APPLE, 1));
        be.applyButton(0);
        be.insert(Aspects.resolve(level, TTAspects.FABRICO), 3, Direction.UP, false);
        be.risingEdge();
        if (be.getProgress() != -1) {
            problems.add("started in essentia mode with 3 fabrico");
        }
        be.insert(Aspects.resolve(level, TTAspects.FABRICO), 1, Direction.UP, false);
        be.risingEdge();
        if (be.getProgress() != 0) {
            problems.add("did not start with 4 fabrico");
        }
        TestSupport.done(helper, problems);
    }

    /** A real redstone signal starts it on the rising edge only, through the block's neighbour update. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 300)
    public static void packager_starts_on_the_rising_edge_only(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        BlockPos power = pos.east();
        ArcanePackagerEntity be = packager(level, pos, Direction.NORTH);
        be.setItem(0, stack(Items.APPLE, 1));
        be.setItem(9, stack(Items.LEATHER, 3));
        be.setItem(10, stack(Items.STRING, 3));
        level.setBlock(power, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        if (be.getProgress() != 0) {
            problems.add("a rising edge did not start it (progress " + be.getProgress() + ")");
        }
        helper.runAfterDelay(60, () -> {
            if (!be.getItem(11).is(GItems.ARCANE_PACKAGE.get())) {
                problems.add("no package after the pack time");
            }
            be.setItem(11, ItemStack.EMPTY);
            be.setItem(0, stack(Items.APPLE, 1));
            helper.runAfterDelay(10, () -> {
                if (be.getProgress() != -1) {
                    problems.add("a held signal started it again without an edge (progress " + be.getProgress() + ")");
                }
                level.setBlock(power, Blocks.AIR.defaultBlockState(), 3);
                if (be.getProgress() != -1) {
                    problems.add("the falling edge started it");
                }
                level.setBlock(power, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                if (be.getProgress() != 0) {
                    problems.add("the next rising edge did not start it");
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    /** Auto-start: ready the moment the last ingredient arrives, with no polling; and again once the output is taken. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 300)
    public static void packager_auto_start_on_insert(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ArcanePackagerEntity be = packager(level, at(helper, 5, 2, 5), Direction.WEST);
        be.applyButton(2);
        be.setItem(0, stack(Items.APPLE, 1));
        be.setItem(9, stack(Items.LEATHER, 3));
        if (be.getProgress() != -1) {
            problems.add("started without string");
        }
        be.setItem(10, stack(Items.STRING, 3));
        if (be.getProgress() != 0) {
            problems.add("did not start when the string arrived (" + be.getProgress() + ")");
        }
        helper.runAfterDelay(60, () -> {
            if (!be.getItem(11).is(GItems.ARCANE_PACKAGE.get()) || be.getProgress() != -1) {
                problems.add("first package missing, progress " + be.getProgress());
            }
            be.setItem(0, stack(Items.APPLE, 2));
            if (be.getProgress() != -1) {
                problems.add("started with the output still in");
            }
            be.removeItem(11, 1);
            if (be.getProgress() != 0) {
                problems.add("did not start when the output was taken (" + be.getProgress() + ")");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** The disguise setting changes the output item, in both modes. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void packager_disguise(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ArcanePackagerEntity leather = packager(level, at(helper, 3, 2, 5), Direction.NORTH);
        ArcanePackagerEntity essentia = packager(level, at(helper, 7, 2, 5), Direction.NORTH);
        for (ArcanePackagerEntity be : List.of(leather, essentia)) {
            be.applyButton(4);
            be.setItem(0, stack(Items.APPLE, 1));
        }
        leather.setItem(9, stack(Items.LEATHER, 1));
        leather.setItem(10, stack(Items.STRING, 1));
        essentia.applyButton(0);
        essentia.insert(Aspects.resolve(level, TTAspects.FABRICO), 8, Direction.UP, false);
        leather.risingEdge();
        essentia.risingEdge();
        helper.runAfterDelay(60, () -> {
            if (!leather.getItem(11).is(GItems.DISGUISED_PACKAGE.get())) {
                problems.add("leather disguise output " + leather.getItem(11));
            }
            if (!essentia.getItem(11).is(GItems.DISGUISED_PACKAGE_ESSENTIA.get())) {
                problems.add("essentia disguise output " + essentia.getItem(11));
            }
            if (PackageItem.contentsOf(leather.getItem(11)).size() != 1) {
                problems.add("the disguised package lost its contents");
            }
            if (!GItems.DISGUISED_PACKAGE.get().getDescriptionId().equals("item.thaumaturge.loot_bag_common")
                    || !GItems.DISGUISED_PACKAGE_ESSENTIA.get().getDescriptionId().equals("item.thaumaturge.loot_bag_uncommon")) {
                problems.add("a disguised package is not named as the host loot bag");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Overpressure, case 1: a package inside a package inside the contents. Explosion without block damage, the nine stacks dropped, cost kept. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void packager_nested_package_drops_and_explodes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        level.setBlock(pos.west(), Blocks.STONE.defaultBlockState(), 3);
        ArcanePackagerEntity be = packager(level, pos, Direction.NORTH);
        ItemStack inner = new ItemStack(GItems.ARCANE_PACKAGE.get());
        inner.set(GDataComponents.PACKAGE_CONTENTS.get(), new PackageContents(List.of(stack(Items.APPLE, 2))));
        ItemStack middle = new ItemStack(GItems.ARCANE_PACKAGE.get());
        middle.set(GDataComponents.PACKAGE_CONTENTS.get(), new PackageContents(List.of(inner)));
        // a package holding a package is fine to pack once ...
        if (PackageItem.build(List.of(inner), level.registryAccess()).isEmpty()) {
            problems.add("a plain package could not be packed");
        }
        // ... but the one that holds a package may not be packed again
        if (PackageItem.build(List.of(middle), level.registryAccess()).isPresent()) {
            problems.add("a package holding a package was packed");
        }
        be.setItem(0, middle);
        be.setItem(1, stack(Items.APPLE, 5));
        be.setItem(9, stack(Items.LEATHER, 1));
        be.setItem(10, stack(Items.STRING, 1));
        cage(level, pos);
        be.risingEdge();
        helper.runAfterDelay(OVERPRESSURE_CHECK, () -> {
            if (!be.getItem(11).isEmpty()) {
                problems.add("an output was made: " + be.getItem(11));
            }
            for (int i = 0; i < 9; i++) {
                if (!be.getItem(i).isEmpty()) {
                    problems.add("slot " + i + " still holds " + be.getItem(i));
                }
            }
            if (count(level, pos, 3, Items.APPLE) != 5 || count(level, pos, 3, GItems.ARCANE_PACKAGE.get()) != 1) {
                problems.add("dropped " + count(level, pos, 3, Items.APPLE) + " apples and " + count(level, pos, 3, GItems.ARCANE_PACKAGE.get()) + " packages");
            }
            if (be.getItem(9).getCount() != 1 || be.getItem(10).getCount() != 1 || be.getProgress() != -1) {
                problems.add("leather/string/progress after the failure: " + be.getItem(9) + " " + be.getItem(10) + " " + be.getProgress());
            }
            if (!level.getBlockState(pos.west()).is(Blocks.STONE) || !level.getBlockState(pos).is(GBlocks.ARCANE_PACKAGER.get())) {
                problems.add("the explosion damaged blocks");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Overpressure, case 2: contents that compress to more than 65 536 bytes. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void packager_oversize_drops_and_explodes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        ArcanePackagerEntity be = packager(level, pos, Direction.NORTH);
        long[] noise = new long[12000];
        Random random = new Random(7);
        for (int i = 0; i < noise.length; i++) {
            noise[i] = random.nextLong();
        }
        CompoundTag tag = new CompoundTag();
        tag.put("noise", new LongArrayTag(noise));
        ItemStack heavy = stack(Items.STICK, 1);
        heavy.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        if (PackageItem.compressedSize(List.of(heavy), level.registryAccess()) <= PackageItem.MAX_PACKAGE_SIZE) {
            problems.add("the test item is not heavy enough: " + PackageItem.compressedSize(List.of(heavy), level.registryAccess()));
        }
        be.setItem(0, heavy);
        be.setItem(1, stack(Items.APPLE, 2));
        be.setItem(9, stack(Items.LEATHER, 1));
        be.setItem(10, stack(Items.STRING, 1));
        cage(level, pos);
        be.risingEdge();
        helper.runAfterDelay(OVERPRESSURE_CHECK, () -> {
            if (!be.getItem(11).isEmpty() || count(level, pos, 3, Items.STICK) != 1 || count(level, pos, 3, Items.APPLE) != 2) {
                problems.add("output " + be.getItem(11) + ", dropped " + count(level, pos, 3, Items.STICK) + " sticks and "
                        + count(level, pos, 3, Items.APPLE) + " apples");
            }
            // just under the limit still packs
            if (PackageItem.build(List.of(stack(Items.APPLE, 1)), level.registryAccess()).isEmpty()) {
                problems.add("a small package was refused");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Automation: the bottom shows only the output, the front the inputs, the other sides nothing; essentia mode refuses leather and string. */
    @GameTest(batch = BATCH, template = "empty")
    public static void packager_automation_faces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        ArcanePackagerEntity be = packager(level, pos, Direction.EAST);
        be.setItem(11, stack(Items.DIAMOND, 1));
        IItemHandler bottom = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.DOWN);
        IItemHandler front = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.EAST);
        IItemHandler side = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
        IItemHandler top = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
        if (bottom == null || bottom.getSlots() != 1 || !bottom.extractItem(0, 1, true).is(Items.DIAMOND)) {
            problems.add("the bottom face is not the output slot");
        }
        if (front == null || front.getSlots() != 11) {
            problems.add("the front face has " + (front == null ? "no handler" : front.getSlots() + " slots") + ", expected 11");
        } else {
            // slot order 9, 10, 0..8: leather first
            if (!front.insertItem(0, stack(Items.STICK, 1), true).is(Items.STICK)) {
                problems.add("a stick went into the leather slot");
            }
            if (!front.insertItem(0, stack(Items.LEATHER, 4), false).isEmpty() || be.getItem(9).getCount() != 4) {
                problems.add("leather did not go into slot 9");
            }
            if (!front.insertItem(2, stack(Items.APPLE, 3), false).isEmpty() || be.getItem(0).getCount() != 3) {
                problems.add("an apple did not go into a content slot");
            }
            be.applyButton(0);
            if (!front.insertItem(0, stack(Items.LEATHER, 1), false).is(Items.LEATHER)) {
                problems.add("leather accepted in essentia mode");
            }
            if (!front.extractItem(2, 3, false).is(Items.APPLE)) {
                problems.add("cannot extract through the front");
            }
        }
        if (side != null && side.getSlots() != 0 || top != null && top.getSlots() != 0) {
            problems.add("a side or the top shows slots");
        }
        TestSupport.done(helper, problems);
    }

    /** Opening a package drops each stack at the player and uses one package. */
    @GameTest(batch = BATCH, template = "empty")
    public static void package_opening_drops_the_stacks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "g32pack");
        BlockPos spot = at(helper, 5, 2, 5);
        player.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        ItemStack pack = new ItemStack(GItems.DISGUISED_PACKAGE_ESSENTIA.get(), 2);
        pack.set(GDataComponents.PACKAGE_CONTENTS.get(), new PackageContents(List.of(stack(Items.EMERALD, 7), stack(Items.APPLE, 3))));
        player.setItemInHand(InteractionHand.MAIN_HAND, pack);
        pack.getItem().use(level, player, InteractionHand.MAIN_HAND);
        if (count(level, spot, 2, Items.EMERALD) != 7 || count(level, spot, 2, Items.APPLE) != 3) {
            problems.add("dropped " + count(level, spot, 2, Items.EMERALD) + " emeralds and " + count(level, spot, 2, Items.APPLE) + " apples");
        }
        if (player.getMainHandItem().getCount() != 1) {
            problems.add("the package was not consumed: " + player.getMainHandItem());
        }
        if (player.getInventory().contains(stack(Items.EMERALD, 1))) {
            problems.add("the contents went into the inventory");
        }
        TestSupport.done(helper, problems);
    }

    /** Breaking the packager drops all twelve slots (the essentia is lost). */
    @GameTest(batch = BATCH, template = "empty")
    public static void packager_breaking_drops_the_slots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        ArcanePackagerEntity be = packager(level, pos, Direction.NORTH);
        be.setItem(0, stack(Items.APPLE, 4));
        be.setItem(8, stack(Items.STICK, 2));
        be.setItem(9, stack(Items.LEATHER, 5));
        be.setItem(10, stack(Items.STRING, 6));
        be.setItem(11, stack(Items.DIAMOND, 1));
        be.insert(Aspects.resolve(level, TTAspects.FABRICO), 8, Direction.UP, false);
        level.destroyBlock(pos, false);
        if (count(level, pos, 2, Items.APPLE) != 4 || count(level, pos, 2, Items.STICK) != 2 || count(level, pos, 2, Items.LEATHER) != 5
                || count(level, pos, 2, Items.STRING) != 6 || count(level, pos, 2, Items.DIAMOND) != 1) {
            problems.add("breaking dropped: apples " + count(level, pos, 2, Items.APPLE) + ", sticks " + count(level, pos, 2, Items.STICK)
                    + ", leather " + count(level, pos, 2, Items.LEATHER) + ", string " + count(level, pos, 2, Items.STRING)
                    + ", diamonds " + count(level, pos, 2, Items.DIAMOND));
        }
        TestSupport.done(helper, problems);
    }

    /** Contents, settings and progress survive saving; the client update tag carries progress and settings, not the items. */
    @GameTest(batch = BATCH, template = "empty")
    public static void packager_saves_and_syncs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ArcanePackagerEntity be = packager(level, at(helper, 5, 2, 5), Direction.NORTH);
        be.setItem(0, stack(Items.APPLE, 4));
        be.applyButton(0);
        be.applyButton(4);
        be.insert(Aspects.resolve(level, TTAspects.FABRICO), 6, Direction.UP, false);
        be.setItem(11, stack(Items.DIAMOND, 1));
        be.setItem(9, stack(Items.LEATHER, 1));
        be.setItem(10, stack(Items.STRING, 1));
        be.applyButton(1);
        CompoundTag saved = be.saveWithoutMetadata(level.registryAccess());
        ArcanePackagerEntity copy = new ArcanePackagerEntity(be.getBlockPos(), be.getBlockState());
        copy.loadWithComponents(saved, level.registryAccess());
        if (!copy.getItem(0).is(Items.APPLE) || copy.getItem(0).getCount() != 4 || copy.useEssentia() || !copy.disguise() || copy.amount() != 6) {
            problems.add("reloaded: " + copy.getItem(0) + ", essentia " + copy.useEssentia() + ", disguise " + copy.disguise() + ", amount " + copy.amount());
        }
        CompoundTag client = be.getUpdateTag(level.registryAccess());
        if (client.contains("Items") || !client.contains("Settings") || !client.contains("Progress")) {
            problems.add("the update tag is " + client);
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ wiring

    /** The packager's research entry waits for an aer core besides its parents. */
    @GameTest(batch = BATCH, template = "empty")
    public static void packager_research_waits_for_an_aer_core(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "g32r");
        if (ResearchUnlockConditions.passes(player, PlayerResearchAccess.of(player), PackagerResearch.ENTRY)) {
            problems.add("the entry's condition passes without an aer core");
        }
        PackagerResearch.grant(player);
        if (!ResearchUnlockConditions.passes(player, PlayerResearchAccess.of(player), PackagerResearch.ENTRY)) {
            problems.add("the entry's condition fails after an aer core was picked up");
        }
        TestSupport.done(helper, problems);
    }

    /** Both recipes load with the host items the brief maps, and both blocks, items and block entities are registered. */
    @GameTest(batch = BATCH, template = "empty")
    public static void logistics_blocks_items_and_recipes_are_wired(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String name : List.of("arcane_dropper", "arcane_packager")) {
            var recipe = level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(NS, "arcane_workbench/" + name));
            if (recipe.isEmpty()) {
                problems.add("recipe " + name + " did not load");
            } else if (!recipe.get().value().getResultItem(level.registryAccess()).is(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(ResourceLocation.fromNamespaceAndPath(NS, name)))) {
                problems.add("recipe " + name + " has the wrong result");
            }
        }
        if (GBlocks.ARCANE_DROPPER_BE.get() == null || GBlocks.ARCANE_PACKAGER_BE.get() == null) {
            problems.add("block entity types missing");
        }
        BlockPos pos = at(helper, 5, 2, 5);
        dropper(level, pos, Direction.UP, true);
        if (!(level.getBlockEntity(pos) instanceof ArcaneDropperEntity)) {
            problems.add("the dropper has no block entity");
        }
        TestSupport.done(helper, problems);
    }
}
