package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar;
import com.leclowndu93150.thaumaturge.content.recipe.workbench.ArcaneCraftingInput;
import com.leclowndu93150.thaumaturge.content.recipe.workbench.ArcaneShapedCraftingRecipe;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.gadomancy.emitter.EmitterZones;
import dev.movingcastle.gadomancy.emitter.EnervationEmitterBlock;
import dev.movingcastle.gadomancy.emitter.EnervationEmitterEntity;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G4-1: the Enervation Field Emitter. The range logic (the original's 15-tick step, run by hand through {@link EnervationEmitterEntity#cycle}
 * and once by the real ticker), the ordo store and its one face, the comparator, light and (absent) redstone output, the guards (explosions, creepers,
 * ender teleports, mob griefing) and the recipe. Zone-sensitive tests have a batch each (zones of tests in one batch are all live at once).
 * Batches: {@code gadomancy_emitter} (logic), {@code gadomancy_emitter_explosion}, {@code gadomancy_emitter_creeper}, {@code gadomancy_emitter_events}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyEmitterTests {
    private static final String NS = "gadomancy";
    private static final String LOGIC = "gadomancy_emitter";

    private GadomancyEmitterTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    /** A stone floor 9 x 9 around the position, one block below it. */
    private static void floor(ServerLevel level, BlockPos pos) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                level.setBlock(pos.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
    }

    private static EnervationEmitterEntity emitter(ServerLevel level, BlockPos pos, int range) {
        level.setBlock(pos, GBlocks.ENERVATION_EMITTER.get().defaultBlockState().setValue(EnervationEmitterBlock.RANGE, range), 3);
        return (EnervationEmitterEntity) level.getBlockEntity(pos);
    }

    private static void setRange(ServerLevel level, BlockPos pos, int range) {
        level.setBlock(pos, level.getBlockState(pos).setValue(EnervationEmitterBlock.RANGE, range), 3);
    }

    private static void ordo(ServerLevel level, EnervationEmitterEntity be, int amount) {
        be.insert(Aspects.resolve(level, TTAspects.ORDO), amount, Direction.DOWN, false);
    }

    /**
     * A redstone signal of exactly {@code signal} into the emitter from its west side: a barrel of cobblestone two blocks away read by a comparator
     * beside it (the comparator's output is the barrel's fill signal). The signal needs a few ticks to settle. Signal 0 removes the comparator.
     */
    private static void power(ServerLevel level, BlockPos emitterPos, int signal) {
        BlockPos comparator = emitterPos.west();
        BlockPos barrel = comparator.west();
        if (signal <= 0) {
            level.removeBlock(comparator, false);
            return;
        }
        level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 3);
        Container container = (Container) level.getBlockEntity(barrel);
        int items = signal == 1 ? 1 : Mth.ceil((signal - 1) * 1728.0 / 14.0);
        for (int slot = 0; slot < container.getContainerSize() && items > 0; slot++) {
            int n = Math.min(64, items);
            container.setItem(slot, new ItemStack(Items.COBBLESTONE, n));
            items -= n;
        }
        level.setBlock(comparator.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(comparator, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.WEST), 3);
    }

    private static <T extends Entity> T spawn(ServerLevel level, EntityType<T> type, double x, double y, double z) {
        T entity = type.create(level);
        entity.moveTo(x, y, z, 0.0F, 0.0F);
        if (entity instanceof Mob mob) {
            mob.setPersistenceRequired();
            mob.setNoAi(true);
        }
        level.addFreshEntity(entity);
        return entity;
    }

    private static void state(List<String> problems, String what, EnervationEmitterEntity be, int range, int amount, int saturation) {
        if (be.range() != range || be.amount() != amount || be.saturation() != saturation) {
            problems.add(what + ": range " + be.range() + " ordo " + be.amount() + " saturation " + be.saturation() + ", expected " + range + " / "
                    + amount + " / " + saturation);
        }
    }

    // ------------------------------------------------------------------ range logic

    /**
     * Power 3 and 8 ordo: the range steps up by one per growing cycle and spends 1 ordo each time, then rests 16 - range cycles (15, 14, 13), then
     * holds at the power, spending 1 ordo per cycle (original {@code TileBlockProtector.java:70-111}).
     */
    @GameTest(batch = LOGIC, template = "empty", timeoutTicks = 100)
    public static void emitter_ramps_to_the_power_and_holds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        EnervationEmitterEntity be = emitter(level, pos, 0);
        ordo(level, be, 8);
        power(level, pos, 3);
        helper.runAfterDelay(8, () -> {
            int power = level.getBestNeighborSignal(pos);
            if (power != 3) {
                problems.add("the test power is " + power + ", expected 3");
                level.removeBlock(pos, false);
                TestSupport.done(helper, problems);
                return;
            }
            be.cycle();
            state(problems, "first cycle", be, 1, 7, 15);
            for (int i = 1; i <= 15; i++) {
                be.cycle();
                state(problems, "rest 1, cycle " + i, be, 1, 7, 15 - i);
            }
            be.cycle();
            state(problems, "second step", be, 2, 6, 14);
            for (int i = 1; i <= 14; i++) {
                be.cycle();
            }
            state(problems, "after 14 rests", be, 2, 6, 0);
            be.cycle();
            state(problems, "third step", be, 3, 5, 13);
            for (int i = 1; i <= 13; i++) {
                be.cycle();
            }
            state(problems, "after 13 rests", be, 3, 5, 0);
            be.cycle();
            state(problems, "hold 1", be, 3, 4, 0);
            be.cycle();
            be.cycle();
            state(problems, "hold 3", be, 3, 2, 0);
            level.removeBlock(pos, false);
            TestSupport.done(helper, problems);
        });
    }

    /** Without power the range falls by 1 per cycle and spends nothing; above the power it falls; without ordo it falls; at the power it holds. */
    @GameTest(batch = LOGIC, template = "empty", timeoutTicks = 100)
    public static void emitter_decays_without_power_or_ordo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos a = at(helper, 5, 2, 5);
        BlockPos b = at(helper, 5, 2, 7);
        BlockPos c = at(helper, 5, 2, 9);
        BlockPos d = at(helper, 5, 2, 11);
        for (BlockPos p : List.of(a, b, c, d)) {
            floor(level, p);
        }
        EnervationEmitterEntity noPower = emitter(level, a, 3);
        ordo(level, noPower, 8);
        EnervationEmitterEntity noOrdo = emitter(level, b, 2);
        power(level, b, 15);
        EnervationEmitterEntity above = emitter(level, c, 5);
        ordo(level, above, 8);
        power(level, c, 3);
        EnervationEmitterEntity holds = emitter(level, d, 3);
        ordo(level, holds, 8);
        power(level, d, 3);
        helper.runAfterDelay(8, () -> {
            for (int i = 2; i >= 0; i--) {
                noPower.cycle();
                state(problems, "no power", noPower, i, 8, 0);
            }
            noPower.cycle();
            state(problems, "no power at 0", noPower, 0, 8, 0);
            noOrdo.cycle();
            state(problems, "no ordo", noOrdo, 1, 0, 0);
            noOrdo.cycle();
            noOrdo.cycle();
            state(problems, "no ordo at 0", noOrdo, 0, 0, 0);
            above.cycle();
            state(problems, "range above the power", above, 4, 8, 0);
            holds.cycle();
            state(problems, "range at the power", holds, 3, 7, 0);
            for (BlockPos p : List.of(a, b, c, d)) {
                level.removeBlock(p, false);
            }
            TestSupport.done(helper, problems);
        });
    }

    /** The real ticker runs the cycle every 15 ticks; light and the comparator are the range; the block gives no redstone signal. */
    @GameTest(batch = LOGIC, template = "empty", timeoutTicks = 100)
    public static void emitter_ticker_light_comparator_and_no_redstone_output(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        EnervationEmitterEntity be = emitter(level, pos, 0);
        ordo(level, be, 8);
        level.setBlock(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        helper.runAfterDelay(40, () -> {
            // cycles at ticks 15 and 30: the first grows to 1 (rests 15), the second counts the rest down
            state(problems, "after 40 ticks", be, 1, 7, 14);
            BlockState state = level.getBlockState(pos);
            if (level.getLightEmission(pos) != 1) {
                problems.add("light " + level.getLightEmission(pos) + ", expected the range 1");
            }
            if (state.getAnalogOutputSignal(level, pos) != 1) {
                problems.add("comparator " + state.getAnalogOutputSignal(level, pos) + ", expected the range 1");
            }
            if (!state.getValue(EnervationEmitterBlock.POWERED)) {
                problems.add("not marked powered beside a redstone block");
            }
            setRange(level, pos, 9);
            BlockState nine = level.getBlockState(pos);
            if (nine.getLightEmission(level, pos) != 9 || nine.getAnalogOutputSignal(level, pos) != 9) {
                problems.add("range 9 gave light " + nine.getLightEmission(level, pos) + " comparator " + nine.getAnalogOutputSignal(level, pos));
            }
            if (nine.isSignalSource()) {
                problems.add("the emitter is a signal source (the original has no redstone output)");
            }
            for (Direction dir : Direction.values()) {
                if (nine.getSignal(level, pos, dir) != 0 || nine.getDirectSignal(level, pos, dir) != 0) {
                    problems.add("redstone output toward " + dir);
                }
            }
            level.removeBlock(pos.east(), false);
            level.removeBlock(pos, false);
            TestSupport.done(helper, problems);
        });
    }

    /** Range and saturation survive saving; the ordo store too. */
    @GameTest(batch = LOGIC, template = "empty")
    public static void emitter_saves_range_saturation_and_ordo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        level.setBlock(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        EnervationEmitterEntity be = emitter(level, pos, 0);
        ordo(level, be, 6);
        be.cycle();
        CompoundTag saved = be.saveWithoutMetadata(level.registryAccess());
        EnervationEmitterEntity copy = new EnervationEmitterEntity(pos, level.getBlockState(pos));
        copy.loadWithComponents(saved, level.registryAccess());
        state(problems, "reloaded", copy, 1, 5, 15);
        level.removeBlock(pos.east(), false);
        level.removeBlock(pos, false);
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ essentia

    private static AbstractBlockEntityJar jar(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, TTBlocks.JAR_NORMAL.get().defaultBlockState(), 3);
        return (AbstractBlockEntityJar) level.getBlockEntity(pos);
    }

    /** Ordo comes from a host jar below, one per 5 ticks, to 8; another aspect, a jar above and a jar at the side give nothing. */
    @GameTest(batch = LOGIC, template = "empty", timeoutTicks = 150)
    public static void emitter_fills_from_below_only(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos good = at(helper, 3, 3, 3);
        BlockPos wrong = at(helper, 3, 3, 6);
        BlockPos above = at(helper, 3, 3, 9);
        BlockPos side = at(helper, 3, 3, 12);
        EnervationEmitterEntity fed = emitter(level, good, 0);
        EnervationEmitterEntity aer = emitter(level, wrong, 0);
        EnervationEmitterEntity top = emitter(level, above, 0);
        EnervationEmitterEntity beside = emitter(level, side, 0);
        AbstractBlockEntityJar below = jar(level, good.below());
        below.fill(Aspects.resolve(level, TTAspects.ORDO), 20);
        AbstractBlockEntityJar belowWrong = jar(level, wrong.below());
        belowWrong.fill(Aspects.resolve(level, TTAspects.AER), 20);
        AbstractBlockEntityJar overhead = jar(level, above.above());
        overhead.fill(Aspects.resolve(level, TTAspects.ORDO), 20);
        AbstractBlockEntityJar sideJar = jar(level, side.east());
        sideJar.fill(Aspects.resolve(level, TTAspects.ORDO), 20);
        helper.runAfterDelay(22, () -> {
            if (fed.amount() < 3 || fed.amount() > 5) {
                problems.add("after 22 ticks the fed emitter holds " + fed.amount() + " (one per 5 ticks: about 4)");
            }
        });
        helper.runAfterDelay(80, () -> {
            if (fed.amount() != 8) {
                problems.add("the fed emitter holds " + fed.amount() + ", expected its full 8");
            }
            if (below.amount() != 12) {
                problems.add("the jar below gave " + (20 - below.amount()) + ", expected 8");
            }
            for (var e : List.of(java.util.Map.entry("ordo jar above it", top), java.util.Map.entry("ordo jar at its side", beside),
                    java.util.Map.entry("aer jar below it", aer))) {
                if (e.getValue().amount() != 0) {
                    problems.add(e.getKey() + " still filled it: " + e.getValue().amount());
                }
            }
            Holder<com.leclowndu93150.thaumaturge.api.aspect.IAspect> ordo = Aspects.resolve(level, TTAspects.ORDO);
            Holder<com.leclowndu93150.thaumaturge.api.aspect.IAspect> aerAspect = Aspects.resolve(level, TTAspects.AER);
            if (top.insert(ordo, 1, Direction.UP, true) != 0 || top.insert(ordo, 1, Direction.NORTH, true) != 0) {
                problems.add("ordo accepted on the top or a side face");
            }
            if (top.insert(aerAspect, 1, Direction.DOWN, true) != 0) {
                problems.add("aer accepted on the bottom face");
            }
            if (top.insert(ordo, 20, Direction.DOWN, false) != 8 || top.amount() != 8) {
                problems.add("the bottom face took " + top.amount() + " of 20 ordo (8 expected)");
            }
            if (top.extract(ordo, 1, Direction.DOWN, false) != 0 || top.extract(ordo, 1, Direction.UP, false) != 0 || top.amount() != 8) {
                problems.add("essentia left the emitter");
            }
            for (Direction dir : Direction.values()) {
                if (top.releasesOn(dir)) {
                    problems.add("releases on " + dir);
                }
                boolean bottom = dir == Direction.DOWN;
                boolean conduit = level.getCapability(EssentiaCapabilities.CONDUIT, above, dir) != null;
                boolean storage = level.getCapability(EssentiaCapabilities.STORAGE, above, dir) != null;
                if (conduit != bottom || storage != bottom) {
                    problems.add("face " + dir + ": conduit " + conduit + ", storage " + storage + " (only the bottom face connects)");
                }
            }
            if (top.pull(Direction.DOWN).strength() != 0 || top.pull(Direction.UP).strength() != 0) {
                problems.add("a full emitter still pulls");
            }
            if (aer.pull(Direction.DOWN).strength() <= 0 || aer.pull(Direction.UP).strength() != 0) {
                problems.add("an empty emitter's pull is " + aer.pull(Direction.DOWN).strength() + " below and " + aer.pull(Direction.UP).strength() + " above");
            }
            for (BlockPos p : List.of(good, wrong, above, side, good.below(), wrong.below(), above.above(), side.east())) {
                level.removeBlock(p, false);
            }
            TestSupport.done(helper, problems);
        });
    }

    /** The emitter's registry entry follows the block: present in the level's zone lookup while it stands with a range, gone when it is removed. */
    @GameTest(batch = LOGIC, template = "empty")
    public static void emitter_zone_follows_the_block(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        EnervationEmitterEntity be = emitter(level, pos, 0);
        net.minecraft.world.phys.Vec3 inside = net.minecraft.world.phys.Vec3.atCenterOf(pos.east(2));
        // the level calls onLoad on a new block entity at its next block entity tick
        helper.runAfterDelay(2, () -> {
            if (be.zone() != null || EmitterZones.contains(level, inside)) {
                problems.add("range 0 protects something");
            }
            setRange(level, pos, 3);
            if (!EmitterZones.contains(level, inside) || EmitterZones.contains(level, net.minecraft.world.phys.Vec3.atCenterOf(pos.east(6)))) {
                problems.add("range 3 zone wrong (2 east inside, 6 east outside): " + be.zone());
            }
            if (be.zone() == null || be.zone().getXsize() != 6.0 || be.zone().minX != pos.getX() - 3) {
                problems.add("zone box is " + be.zone() + " (the original's x - range .. x + range)");
            }
            level.removeBlock(pos, false);
            if (EmitterZones.contains(level, inside)) {
                problems.add("a removed emitter still protects");
            }
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ recipe

    private static ArcaneCraftingInput grid(ItemStack... stacks) {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            items.add(i < stacks.length ? stacks[i] : ItemStack.EMPTY);
        }
        return ArcaneCraftingInput.of(3, 3, items);
    }

    /** WNW / PJP / GRG: weakness or its longer form in each potion slot, ordo 120 and terra 120 (240 vis). */
    @GameTest(batch = LOGIC, template = "empty")
    public static void emitter_recipe_matches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RecipeHolder<?> holder = level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(NS, "arcane_workbench/enervation_emitter")).orElse(null);
        if (holder == null || !(holder.value() instanceof ArcaneShapedCraftingRecipe recipe)) {
            helper.fail("the emitter recipe did not load as a shaped arcane recipe");
            return;
        }
        ItemStack weak = PotionContents.createItemStack(Items.POTION, Potions.WEAKNESS);
        ItemStack longWeak = PotionContents.createItemStack(Items.POTION, Potions.LONG_WEAKNESS);
        ItemStack strong = PotionContents.createItemStack(Items.POTION, Potions.STRENGTH);
        ItemStack nitor = new ItemStack(TTItems.NITORS.get(net.minecraft.world.item.DyeColor.YELLOW).get());
        ItemStack tube = new ItemStack(TTItems.TUBE.get());
        ItemStack jar = new ItemStack(TTItems.JAR_NORMAL.get());
        ItemStack planks = new ItemStack(TTItems.PLANK_GREATWOOD.get());
        ItemStack redstone = new ItemStack(Items.REDSTONE);
        for (ItemStack[] corners : new ItemStack[][] {{weak, weak}, {longWeak, longWeak}, {weak, longWeak}}) {
            ArcaneCraftingInput grid = grid(corners[0], nitor, corners[1], tube, jar, tube, planks, redstone, planks);
            if (!recipe.matches(grid, level) || !recipe.assemble(grid, level.registryAccess()).is(GItems.ENERVATION_EMITTER.get())) {
                problems.add("did not match with potions " + corners[0].getComponents().get(net.minecraft.core.component.DataComponents.POTION_CONTENTS) + " and "
                        + corners[1].getComponents().get(net.minecraft.core.component.DataComponents.POTION_CONTENTS));
            }
        }
        if (recipe.matches(grid(strong, nitor, weak, tube, jar, tube, planks, redstone, planks), level)) {
            problems.add("matched with a potion of strength");
        }
        if (recipe.visCost() != 240 || recipe.crystalCost().entries().size() != 2) {
            problems.add("cost is " + recipe.visCost() + " vis with " + recipe.crystalCost().entries().size() + " crystal kinds (ordo 120 terra 120: 240 and 2)");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ guards: explosions

    private static void dirtCube(ServerLevel level, BlockPos centre, int half) {
        for (int x = -half; x <= half; x++) {
            for (int y = -half; y <= half; y++) {
                for (int z = -half; z <= half; z++) {
                    level.setBlock(centre.offset(x, y, z), Blocks.DIRT.defaultBlockState(), 2);
                }
            }
        }
    }

    private static int dirtLeft(ServerLevel level, BlockPos centre, int half) {
        int n = 0;
        for (int x = -half; x <= half; x++) {
            for (int y = -half; y <= half; y++) {
                for (int z = -half; z <= half; z++) {
                    if (level.getBlockState(centre.offset(x, y, z)).is(Blocks.DIRT)) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    /**
     * An explosion centred in the field damages the sheep beside it but breaks no block; the same explosion with the field at range 0 breaks the
     * dirt; one centred outside the field with an entity of the field as its source breaks none (the entity's box), and a plain outside one does.
     */
    @GameTest(batch = "gadomancy_emitter_explosion", template = "empty", timeoutTicks = 60)
    public static void emitter_explosions_break_no_blocks_inside(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        emitter(level, pos, 5);
        BlockPos centre = pos.above(3);
        helper.runAfterDelay(2, () -> {   // the level calls onLoad on a new block entity at its next block entity tick
        dirtCube(level, centre, 2);
        // the sheep stands on the floor beside the cube, inside the blast's reach (6 for power 3)
        Sheep sheep = spawn(level, EntityType.SHEEP, centre.getX() + 0.5, pos.getY(), centre.getZ() + 4.5);
        float health = sheep.getHealth();
        level.explode(null, centre.getX() + 0.5, centre.getY() + 0.5, centre.getZ() + 0.5, 3.0F, Level.ExplosionInteraction.TNT);
        if (dirtLeft(level, centre, 2) != 125) {
            problems.add("inside the field " + (125 - dirtLeft(level, centre, 2)) + " of 125 dirt blocks broke");
        }
        if (sheep.getHealth() >= health) {
            problems.add("the explosion did no damage inside the field (health " + sheep.getHealth() + " of " + health + ")");
        }
        setRange(level, pos, 0);
        level.explode(null, centre.getX() + 0.5, centre.getY() + 0.5, centre.getZ() + 0.5, 3.0F, Level.ExplosionInteraction.TNT);
        if (dirtLeft(level, centre, 2) > 100) {
            problems.add("range 0 protected the dirt: " + dirtLeft(level, centre, 2) + " of 125 left");
        }
        // an explosion far outside, caused by an entity inside the field
        setRange(level, pos, 5);
        BlockPos far = pos.east(14).above(3);
        dirtCube(level, far, 2);
        Sheep cause = spawn(level, EntityType.SHEEP, pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        level.explode(cause, far.getX() + 0.5, far.getY() + 0.5, far.getZ() + 0.5, 3.0F, Level.ExplosionInteraction.TNT);
        if (dirtLeft(level, far, 2) != 125) {
            problems.add("an explosion caused by an entity inside the field broke " + (125 - dirtLeft(level, far, 2)) + " blocks");
        }
        level.explode(null, far.getX() + 0.5, far.getY() + 0.5, far.getZ() + 0.5, 3.0F, Level.ExplosionInteraction.TNT);
        if (dirtLeft(level, far, 2) > 100) {
            problems.add("an explosion outside the field broke nothing (" + dirtLeft(level, far, 2) + " of 125 left)");
        }
        sheep.discard();
        cause.discard();
        level.removeBlock(pos, false);
        TestSupport.done(helper, problems);
        });
    }

    /** A fire-making explosion in the field still sets fires (the original's second explosion kept its fire flag) but breaks no block. */
    @GameTest(batch = "gadomancy_emitter_explosion_fire", template = "empty", timeoutTicks = 60)
    public static void emitter_fiery_explosion_sets_fire_but_breaks_nothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        emitter(level, pos, 6);
        helper.runAfterDelay(2, () -> {
            BlockPos centre = pos.above(1).east(2);
            level.explode(null, centre.getX() + 0.5, centre.getY() + 0.5, centre.getZ() + 0.5, 4.0F, true, Level.ExplosionInteraction.TNT);
            int fires = 0;
            int stone = 0;
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (level.getBlockState(pos.offset(dx, -1, dz)).is(Blocks.STONE)) {
                        stone++;
                    }
                }
            }
            for (BlockPos p : BlockPos.betweenClosed(pos.offset(-5, 0, -5), pos.offset(5, 3, 5))) {
                if (level.getBlockState(p).is(Blocks.FIRE)) {
                    fires++;
                }
            }
            if (stone != 81) {
                problems.add((81 - stone) + " floor blocks broke inside the field");
            }
            if (fires == 0) {
                problems.add("the fiery explosion lit no fire");
            }
            level.removeBlock(pos, false);
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ guards: creepers

    /** A lit creeper in the field never reaches its fuse; once the field is gone it explodes. */
    @GameTest(batch = "gadomancy_emitter_creeper", template = "empty", timeoutTicks = 200)
    public static void emitter_keeps_a_creeper_from_exploding(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        EnervationEmitterEntity emitter = emitter(level, pos, 4);
        // powered and fed, or the field would shrink away within 60 ticks (the range falls 1 per 15 ticks without power)
        ordo(level, emitter, 8);
        level.setBlock(pos.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        Creeper creeper = spawn(level, EntityType.CREEPER, pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        creeper.ignite();
        helper.runAfterDelay(80, () -> {
            if (!creeper.isAlive()) {
                problems.add("the creeper exploded inside the field (removed " + creeper.isRemoved() + ", health " + creeper.getHealth() + ", reason "
                        + creeper.getRemovalReason() + ", box " + creeper.getBoundingBox() + ", zone " + ((EnervationEmitterEntity) level.getBlockEntity(pos)).zone() + ")");
                TestSupport.done(helper, problems);
                return;
            }
            level.removeBlock(pos, false);   // the field is gone: the same creeper, still lit, now blows up
            helper.runAfterDelay(60, () -> {
                if (creeper.isAlive()) {
                    problems.add("the creeper never exploded after the field closed (the control)");
                    creeper.discard();
                }
                level.removeBlock(pos.north(), false);
                TestSupport.done(helper, problems);
            });
        });
    }

    // ------------------------------------------------------------------ guards: ender teleport and mob griefing

    /** Ender teleports are cancelled for any non-player, non-boss entity in the field, and only there. */
    @GameTest(batch = "gadomancy_emitter_events", template = "empty")
    public static void emitter_stops_ender_teleports_but_not_players_or_bosses(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        emitter(level, pos, 4);
        helper.runAfterDelay(2, () -> {   // the level calls onLoad on a new block entity at its next block entity tick
        EnderMan enderman = EntityType.ENDERMAN.create(level);
        enderman.moveTo(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        EnderMan outside = EntityType.ENDERMAN.create(level);
        outside.moveTo(pos.getX() + 12.5, pos.getY(), pos.getZ() + 0.5);
        LivingEntity wither = EntityType.WITHER.create(level);
        wither.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5);
        ServerPlayer player = TestSupport.player(helper, "emitter");
        player.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() - 1.5);
        if (!EventHooks.onEnderTeleport(enderman, enderman.getX(), enderman.getY(), enderman.getZ() + 3).isCanceled()) {
            problems.add("an enderman inside the field teleported");
        }
        if (EventHooks.onEnderTeleport(outside, outside.getX(), outside.getY(), outside.getZ() + 3).isCanceled()) {
            problems.add("an enderman outside the field was stopped");
        }
        if (EventHooks.onEnderTeleport(wither, wither.getX(), wither.getY(), wither.getZ() + 3).isCanceled()) {
            problems.add("a boss inside the field was stopped");
        }
        if (EventHooks.onEnderTeleport(player, player.getX(), player.getY(), player.getZ() + 3).isCanceled()) {
            problems.add("a player inside the field was stopped");
        }
        setRange(level, pos, 0);
        if (EventHooks.onEnderTeleport(enderman, enderman.getX(), enderman.getY(), enderman.getZ() + 3).isCanceled()) {
            problems.add("an enderman teleport was stopped at range 0");
        }
        level.removeBlock(pos, false);
        TestSupport.done(helper, problems);
        });
    }

    /** Mob griefing (an enderman taking a block, a creeper's or ghast's block damage) is off for non-player entities in the field and on outside it. */
    @GameTest(batch = "gadomancy_emitter_events", template = "empty")
    public static void emitter_denies_mob_griefing_inside(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true, level.getServer());
        BlockPos pos = at(helper, 5, 2, 5);
        floor(level, pos);
        emitter(level, pos, 4);
        helper.runAfterDelay(2, () -> {   // the level calls onLoad on a new block entity at its next block entity tick
        EnderMan inside = EntityType.ENDERMAN.create(level);
        inside.moveTo(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        EnderMan outside = EntityType.ENDERMAN.create(level);
        outside.moveTo(pos.getX() + 12.5, pos.getY(), pos.getZ() + 0.5);
        Player player = TestSupport.player(helper, "emitter");
        player.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() - 1.5);
        if (EventHooks.canEntityGrief(level, inside)) {
            problems.add("an enderman inside the field may grief");
        }
        if (!EventHooks.canEntityGrief(level, outside)) {
            problems.add("an enderman outside the field may not grief");
        }
        if (!EventHooks.canEntityGrief(level, player)) {
            problems.add("a player inside the field lost the game rule's answer");
        }
        setRange(level, pos, 0);
        if (!EventHooks.canEntityGrief(level, inside)) {
            problems.add("griefing is still denied at range 0");
        }
        level.removeBlock(pos, false);
        TestSupport.done(helper, problems);
        });
    }
}
