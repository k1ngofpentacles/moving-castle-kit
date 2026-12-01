package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaList;
import com.leclowndu93150.thaumaturge.content.recipe.workbench.ArcaneCraftingInput;
import com.leclowndu93150.thaumaturge.content.recipe.workbench.ArcaneShapedCraftingRecipe;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.gadomancy.jar.GadoJarBlock;
import dev.movingcastle.gadomancy.jar.GadoJarEntity;
import dev.movingcastle.gadomancy.jar.JarKind;
import dev.movingcastle.gadomancy.jar.JarNames;
import dev.movingcastle.gadomancy.jar.JarOrientation;
import dev.movingcastle.gadomancy.jar.MirrorNetworks;
import dev.movingcastle.gadomancy.jar.MirroredJarItem;
import dev.movingcastle.gadomancy.jar.StickyJarRecipe;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GDataComponents;
import dev.movingcastle.gadomancy.registry.GItems;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G3-1: the sticky jars (faces turned with the jar, the void rules, drops, placement, the recipe) and the mirrored jar (linking,
 * networks that balance and then cost nothing, other aspects left alone, drops keep the network).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyJarTests {
    private static final String NS = "gadomancy";
    private static final String BATCH = "gadomancy_g3";

    private GadomancyJarTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static BlockState sticky(Block block, Direction hungFrom) {
        return block.defaultBlockState().setValue(GadoJarBlock.FACING, hungFrom);
    }

    private static GadoJarEntity jar(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof GadoJarEntity jar ? jar : null;
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    private static void fill(ServerLevel level, GadoJarEntity jar, ResourceKey<IAspect> key, int amount) {
        jar.fill(aspect(level, key), amount);
    }

    private static ItemStack markedJar(Item item, ServerLevel level, ResourceKey<IAspect> key, int amount, ResourceKey<IAspect> label) {
        ItemStack stack = new ItemStack(item, 2);
        stack.set(GDataComponents.STICKY.get(), Unit.INSTANCE);
        if (amount > 0) {
            stack.set(TTDataComponents.ESSENTIA_CONTENTS.get(), new EssentiaList(AspectList.of(new AspectInstance(aspect(level, key), amount))));
        }
        if (label != null) {
            stack.set(TTDataComponents.ASPECT_FILTER.get(), label);
        }
        return stack;
    }

    /** Right-clicks {@code on} (a solid block) from {@code face} with {@code stack} through the real game-mode path; returns the position clicked-into. */
    private static void place(ServerPlayer player, ServerLevel level, ItemStack stack, BlockPos on, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 hitAt = Vec3.atCenterOf(on).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(hitAt, face, on, false));
    }

    /** A workbench input of the 3x3 grid (row by row, up to nine stacks) with the six crystal slots and the wand slot empty, as the host's menu builds it. */
    private static ArcaneCraftingInput grid(ItemStack... stacks) {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            items.add(i < stacks.length ? stacks[i] : ItemStack.EMPTY);
        }
        return ArcaneCraftingInput.of(3, 3, items);
    }

    private static ItemStack dropOf(ServerLevel level, BlockPos pos, Item item) {
        BlockState state = level.getBlockState(pos);
        for (ItemStack drop : Block.getDrops(state, level, pos, level.getBlockEntity(pos))) {
            if (drop.is(item)) {
                return drop;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ sticky jars

    /** The jar's connecting face is the one opposite the face it hangs from, for every face, on every sticky kind. */
    @GameTest(batch = BATCH, template = "empty")
    public static void sticky_faces_follow_the_face_it_hangs_from(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        var aer = aspect(level, TTAspects.AER);
        for (Block block : List.of(GBlocks.STICKY_JAR_NORMAL.get(), GBlocks.STICKY_JAR_VOID.get(), GBlocks.STICKY_JAR_MIRRORED.get())) {
            for (Direction hung : Direction.values()) {
                level.removeBlock(pos, false);   // setBlock of the same block only changes the state and keeps the block entity (and its contents)
                level.setBlock(pos, sticky(block, hung), 3);
                GadoJarEntity be = jar(level, pos);
                if (be == null) {
                    problems.add(block + " has no block entity");
                    continue;
                }
                for (Direction face : Direction.values()) {
                    boolean top = face == hung.getOpposite();
                    if (be.connectsOn(face) != top || be.receivesOn(face) != top || be.releasesOn(face) != top) {
                        problems.add(block + " hung from " + hung + ": connects/receives/releases on " + face + " is not " + top);
                    }
                    boolean cap = level.getCapability(EssentiaCapabilities.CONDUIT, pos, face) != null;
                    if (cap != top) {
                        problems.add(block + " hung from " + hung + ": conduit capability on " + face + " is " + cap + ", expected " + top);
                    }
                    boolean storage = level.getCapability(EssentiaCapabilities.STORAGE, pos, face) != null;
                    if (storage != top) {
                        problems.add(block + " hung from " + hung + ": storage capability on " + face + " is " + storage + ", expected " + top);
                    }
                    int simulated = be.insert(aer, 5, face, true);
                    if ((simulated == 5) != top) {
                        problems.add(block + " hung from " + hung + ": insert on " + face + " accepted " + simulated);
                    }
                }
                if (be.insert(aer, 5, hung, false) != 0 || be.amount() != 0) {
                    problems.add(block + " hung from " + hung + ": took essentia through the face it hangs from");
                }
                if (be.insert(aer, 7, hung.getOpposite(), false) != 7 || be.amount() != 7) {
                    problems.add(block + " hung from " + hung + ": the top refused 7 (holds " + be.amount() + ")");
                }
                if (be.extract(aer, 3, hung, false) != 0 || be.extract(aer, 3, hung.getOpposite(), true) != 3
                        || be.extract(aer, 3, hung.getOpposite(), false) != 3 || be.amount() != 4) {
                    problems.add(block + " hung from " + hung + ": extract faces wrong (holds " + be.amount() + ", wanted 4)");
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /**
     * A filtered jar pulls from the conduit on its top, through the host's self-fill rules (a copy of the host's private method), and
     * not from the conduit on the wall side. Wall: a jar on the north wall, sources at z+1 (top side: a sticky jar hung from the south
     * face, its top facing back) and z-1 (the wall side: a jar hung from the north face, whose top faces the first jar's wall side).
     */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void sticky_wall_jar_pulls_through_its_outer_face_only(GameTestHelper helper) {
        pullTest(helper, Direction.NORTH);
    }

    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void sticky_ceiling_jar_pulls_through_its_outer_face_only(GameTestHelper helper) {
        pullTest(helper, Direction.UP);
    }

    private static void pullTest(GameTestHelper helper, Direction hung) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Block normal = GBlocks.STICKY_JAR_NORMAL.get();
        BlockPos mid = at(helper, 5, 3, 5);
        Direction top = hung.getOpposite();
        BlockPos topSide = mid.relative(top);
        BlockPos wallSide = mid.relative(hung);
        level.setBlock(mid, sticky(normal, hung), 3);
        level.setBlock(topSide, sticky(normal, top), 3);     // hung from the face away from mid: its top points back at mid
        level.setBlock(wallSide, sticky(normal, hung), 3);   // top points at mid's wall side
        GadoJarEntity target = jar(level, mid);
        GadoJarEntity near = jar(level, topSide);
        GadoJarEntity far = jar(level, wallSide);
        target.setAspectFilter(TTAspects.AER);
        fill(level, near, TTAspects.AER, 10);
        fill(level, far, TTAspects.AER, 10);
        helper.runAfterDelay(80, () -> {
            if (target.amount() < 2) {
                problems.add(hung + ": the filtered jar pulled only " + target.amount() + " in 80 ticks from its outer face");
            }
            if (target.amount() + near.amount() != 10) {
                problems.add(hung + ": essentia was not conserved (target " + target.amount() + ", source " + near.amount() + ")");
            }
            if (far.amount() != 10) {
                problems.add(hung + ": the conduit on the wall side gave essentia (" + far.amount() + " left of 10)");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** The void rules, copied from the host's final void jar: unbounded insert, the excess voided; the plain sticky jar caps at 250. */
    @GameTest(batch = BATCH, template = "empty")
    public static void sticky_void_voids_the_excess(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos voidPos = at(helper, 3, 2, 5);
        BlockPos plainPos = at(helper, 6, 2, 5);
        level.setBlock(voidPos, sticky(GBlocks.STICKY_JAR_VOID.get(), Direction.EAST), 3);
        level.setBlock(plainPos, sticky(GBlocks.STICKY_JAR_NORMAL.get(), Direction.EAST), 3);
        var aer = aspect(level, TTAspects.AER);
        GadoJarEntity v = jar(level, voidPos);
        GadoJarEntity p = jar(level, plainPos);
        int viaVoid = v.insert(aer, 300, Direction.WEST, false);
        int viaPlain = p.insert(aer, 300, Direction.WEST, false);
        if (viaVoid != 300 || v.amount() != 250) {
            problems.add("sticky void jar took " + viaVoid + " of 300 and holds " + v.amount() + " (all accepted, 250 kept)");
        }
        if (viaPlain != 250 || p.amount() != 250) {
            problems.add("sticky plain jar took " + viaPlain + " and holds " + p.amount() + " (250 expected)");
        }
        if (v.insert(aer, 50, Direction.WEST, true) != 50) {
            problems.add("a full sticky void jar did not accept a simulated 50");
        }
        if (v.insert(aer, 50, Direction.EAST, false) != 0) {
            problems.add("the void jar took essentia through the face it hangs from");
        }
        TestSupport.done(helper, problems);
    }

    /** Breaking a sticky jar drops the plain jar item with the sticky mark, contents and label; a brace is dropped too. */
    @GameTest(batch = BATCH, template = "empty")
    public static void sticky_drops_keep_the_mark_contents_and_label(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 5, 2, 5);
        record Case(Block block, Item expected) {
        }
        for (Case c : List.of(new Case(GBlocks.STICKY_JAR_NORMAL.get(), TTItems.JAR_NORMAL.get()),
                new Case(GBlocks.STICKY_JAR_VOID.get(), TTItems.JAR_VOID.get()),
                new Case(GBlocks.STICKY_JAR_MIRRORED.get(), GItems.MIRRORED_JAR.get()))) {
            level.setBlock(pos, sticky(c.block(), Direction.NORTH), 3);
            GadoJarEntity be = jar(level, pos);
            be.setAspectFilter(TTAspects.IGNIS);
            fill(level, be, TTAspects.IGNIS, 40);
            UUID id = UUID.randomUUID();
            if (c.block() == GBlocks.STICKY_JAR_MIRRORED.get()) {
                be.setNetworkId(id);
            }
            ItemStack drop = dropOf(level, pos, c.expected());
            if (drop == null) {
                problems.add(c.block() + " dropped no " + c.expected());
                continue;
            }
            if (!drop.has(GDataComponents.STICKY.get())) {
                problems.add(c.block() + " dropped an unmarked jar");
            }
            EssentiaList stored = drop.get(TTDataComponents.ESSENTIA_CONTENTS.get());
            if (stored == null || stored.totalAmount() != 40) {
                problems.add(c.block() + " dropped contents " + (stored == null ? "none" : stored.totalAmount()) + ", expected 40");
            }
            if (!TTAspects.IGNIS.equals(drop.get(TTDataComponents.ASPECT_FILTER.get()))) {
                problems.add(c.block() + " dropped without its label");
            }
            if (c.block() == GBlocks.STICKY_JAR_MIRRORED.get() && !id.equals(drop.get(GDataComponents.NETWORK_ID.get()))) {
                problems.add(c.block() + " dropped without its network id");
            }
        }
        // the brace
        level.setBlock(pos, sticky(GBlocks.STICKY_JAR_NORMAL.get(), Direction.WEST), 3);
        jar(level, pos).setBraced(true);
        ServerPlayer player = TestSupport.player(helper, "g31");
        BlockState state = level.getBlockState(pos);
        state.getBlock().playerWillDestroy(level, pos, state, player);
        boolean brace = !level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.0), e -> e.getItem().is(TTItems.JAR_BRACE.get())).isEmpty();
        if (!brace) {
            problems.add("a braced sticky jar did not drop its brace");
        }
        TestSupport.done(helper, problems);
    }

    /**
     * A marked jar item placed against a face places the sticky twin hanging from that face (FACING = the face opposite the one clicked),
     * with its contents and label; an unmarked jar places the plain host jar.
     */
    @GameTest(batch = BATCH, template = "empty")
    public static void marked_jars_place_the_sticky_twin_on_the_clicked_face(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "g31");
        BlockPos stone = at(helper, 5, 3, 5);
        for (Direction clicked : Direction.values()) {
            level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
            BlockPos target = stone.relative(clicked);
            level.setBlock(target, Blocks.AIR.defaultBlockState(), 3);
            ItemStack stack = markedJar(TTItems.JAR_NORMAL.get(), level, TTAspects.AER, 40, TTAspects.AER);
            place(player, level, stack, stone, clicked);
            BlockState placed = level.getBlockState(target);
            if (!placed.is(GBlocks.STICKY_JAR_NORMAL.get())) {
                problems.add("clicking " + clicked + ": placed " + placed.getBlock() + " instead of the sticky jar");
                continue;
            }
            if (placed.getValue(GadoJarBlock.FACING) != clicked.getOpposite()) {
                problems.add("clicking " + clicked + ": hangs from " + placed.getValue(GadoJarBlock.FACING) + ", expected " + clicked.getOpposite());
            }
            GadoJarEntity be = jar(level, target);
            if (be == null || be.amount() != 40 || !TTAspects.AER.equals(be.aspectFilterKey())) {
                problems.add("clicking " + clicked + ": contents or label lost (" + (be == null ? "no block entity" : be.amount()) + ")");
            }
            if (stack.getCount() != 1) {
                problems.add("clicking " + clicked + ": the stack of 2 is " + stack.getCount() + " after placing one");
            }
        }
        // the other two kinds
        BlockPos target = stone.above();
        level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(target, Blocks.AIR.defaultBlockState(), 3);
        place(player, level, markedJar(TTItems.JAR_VOID.get(), level, TTAspects.AER, 5, null), stone, Direction.UP);
        if (!level.getBlockState(target).is(GBlocks.STICKY_JAR_VOID.get())) {
            problems.add("a marked void jar placed " + level.getBlockState(target).getBlock());
        }
        level.setBlock(target, Blocks.AIR.defaultBlockState(), 3);
        // the mirrored jar, on the wall of a second stone
        UUID id = UUID.randomUUID();
        BlockPos stone2 = at(helper, 8, 3, 5);
        BlockPos target2 = stone2.west();
        level.setBlock(stone2, Blocks.STONE.defaultBlockState(), 3);
        ItemStack mirrored = markedJar(GItems.MIRRORED_JAR.get(), level, TTAspects.AER, 5, null);
        mirrored.set(GDataComponents.NETWORK_ID.get(), id);
        place(player, level, mirrored, stone2, Direction.WEST);
        GadoJarEntity m = jar(level, target2);
        if (!level.getBlockState(target2).is(GBlocks.STICKY_JAR_MIRRORED.get()) || m == null || !id.equals(m.networkId())) {
            problems.add("a marked mirrored jar placed " + level.getBlockState(target2).getBlock() + " (network "
                    + (m == null ? "none" : m.networkId()) + ")");
        } else if (level.getBlockState(target2).getValue(GadoJarBlock.FACING) != Direction.EAST) {
            problems.add("the sticky mirrored jar placed on a west face hangs from " + level.getBlockState(target2).getValue(GadoJarBlock.FACING));
        }
        // unmarked: the host's own jar
        place(player, level, new ItemStack(TTItems.JAR_NORMAL.get()), stone, Direction.UP);
        if (!level.getBlockState(target).is(com.leclowndu93150.thaumaturge.registry.TTBlocks.JAR_NORMAL.get())) {
            problems.add("an unmarked jar placed " + level.getBlockState(target).getBlock() + " instead of the host jar");
        }
        // the block entity joins its network when it loads, a tick after it is set
        helper.runAfterDelay(3, () -> {
            if (m != null && !MirrorNetworks.members(id).contains(m)) {
                problems.add("the placed sticky mirrored jar did not join its network");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** The sticky recipe: jar over slimeball and nothing else; contents and label kept; already sticky refused; all three stickable jars. */
    @GameTest(batch = BATCH, template = "empty")
    public static void sticky_recipe_matches_and_keeps_components(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RecipeHolder<?> holder = level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(NS, "arcane_workbench/sticky_jar")).orElse(null);
        if (holder == null || !(holder.value() instanceof StickyJarRecipe recipe)) {
            helper.fail("the sticky jar recipe did not load as a StickyJarRecipe: " + (holder == null ? "missing" : holder.value().getClass()));
            return;
        }
        ItemStack slime = new ItemStack(Items.SLIME_BALL);
        ItemStack plain = markedJar(TTItems.JAR_NORMAL.get(), level, TTAspects.TERRA, 33, TTAspects.TERRA);
        plain.remove(GDataComponents.STICKY.get());
        plain.setCount(1);
        ItemStack empty = ItemStack.EMPTY;
        ItemStack sticky = plain.copy();
        sticky.set(GDataComponents.STICKY.get(), Unit.INSTANCE);

        ArcaneCraftingInput ok = grid(plain, empty, empty, slime, empty, empty, empty, empty, empty);
        if (!recipe.matches(ok, level)) {
            problems.add("jar over slimeball did not match");
        } else {
            ItemStack out = recipe.assemble(ok, level.registryAccess());
            if (!out.is(TTItems.JAR_NORMAL.get()) || !out.has(GDataComponents.STICKY.get())) {
                problems.add("the output is " + out + " (a marked warded jar expected)");
            }
            EssentiaList stored = out.get(TTDataComponents.ESSENTIA_CONTENTS.get());
            if (stored == null || stored.totalAmount() != 33 || !TTAspects.TERRA.equals(out.get(TTDataComponents.ASPECT_FILTER.get()))) {
                problems.add("the output lost the jar's contents or label");
            }
            if (plain.has(GDataComponents.STICKY.get())) {
                problems.add("the recipe marked its input");
            }
        }
        // positions in the grid do not matter, order does
        if (!recipe.matches(grid(empty, empty, empty, empty, plain, empty, empty, slime, empty), level)) {
            problems.add("jar over slimeball in the middle column did not match");
        }
        if (recipe.matches(grid(slime, empty, empty, plain, empty, empty, empty, empty, empty), level)) {
            problems.add("slimeball above the jar matched");
        }
        if (recipe.matches(grid(plain, empty, empty, empty, empty, empty, empty, empty, empty), level)) {
            problems.add("a jar alone matched");
        }
        if (recipe.matches(grid(plain, empty, empty, slime, empty, empty, new ItemStack(Items.STONE), empty, empty), level)) {
            problems.add("an extra item in the grid still matched");
        }
        if (recipe.matches(grid(plain, slime, empty, empty, empty, empty, empty, empty, empty), level)) {
            problems.add("a slimeball beside the jar matched");
        }
        if (recipe.matches(grid(sticky, empty, empty, slime, empty, empty, empty, empty, empty), level)) {
            problems.add("an already sticky jar was accepted");
        }
        for (Item other : List.of(TTItems.JAR_VOID.get(), GItems.MIRRORED_JAR.get())) {
            ArcaneCraftingInput in = grid(new ItemStack(other), empty, empty, slime, empty, empty, empty, empty, empty);
            if (!recipe.matches(in, level)) {
                problems.add(other + " over a slimeball did not match");
            } else if (!recipe.assemble(in, level.registryAccess()).is(other)) {
                problems.add(other + " did not stay itself in the output");
            }
        }
        if (recipe.matches(grid(new ItemStack(TTItems.JAR_CREATIVE.get()), empty, empty, slime, empty, empty, empty, empty, empty), level)) {
            problems.add("a creative jar was made sticky (Q1 a: the warded jar, the void jar and the mirrored jar only)");
        }
        // gate, cost, display
        if (recipe.researchGate().isEmpty() || !recipe.researchGate().get().entry().equals(ResourceLocation.fromNamespaceAndPath(NS, "sticky_jar"))) {
            problems.add("the recipe is not gated on gadomancy:sticky_jar");
        }
        if (recipe.visCost() != 20 || recipe.crystalCost().entries().size() != 2) {
            problems.add("cost is " + recipe.visCost() + " vis / " + recipe.crystalCost().entries().size() + " crystal kinds (aqua 10 terra 10: 20 and 2)");
        }
        TestSupport.done(helper, problems);
    }

    /** The mirrored jar recipe (GJG / GMG) is the host's plain shaped arcane recipe with the three ingredients. */
    @GameTest(batch = BATCH, template = "empty")
    public static void mirrored_jar_recipe_matches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RecipeHolder<?> holder = level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(NS, "arcane_workbench/mirrored_jar")).orElse(null);
        if (holder == null || !(holder.value() instanceof ArcaneShapedCraftingRecipe recipe)) {
            helper.fail("the mirrored jar recipe did not load as a shaped arcane recipe");
            return;
        }
        ItemStack log = new ItemStack(TTItems.LOG_GREATWOOD.get());
        ItemStack jar = new ItemStack(TTItems.JAR_NORMAL.get());
        ItemStack mirror = new ItemStack(TTItems.MIRROR_ESSENTIA.get());
        ArcaneCraftingInput ok = grid(log, jar, log, log, mirror, log, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        if (!recipe.matches(ok, level) || !recipe.assemble(ok, level.registryAccess()).is(GItems.MIRRORED_JAR.get())) {
            problems.add("GJG / GMG did not make a mirrored jar");
        }
        if (recipe.visCost() != 30 || recipe.crystalCost().entries().size() != 3) {
            problems.add("cost is " + recipe.visCost() + " vis (aqua 10 terra 10 ordo 10: 30)");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ mirrored jars

    private static GadoJarEntity mirrored(ServerLevel level, BlockPos pos, UUID id) {
        level.setBlock(pos, GBlocks.MIRRORED_JAR.get().defaultBlockState(), 3);
        GadoJarEntity be = jar(level, pos);
        be.setNetworkId(id);
        return be;
    }

    /** Three jars: 100 in one, evened out to within 1 of each other, essentia conserved, and then the network costs nothing. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 400)
    public static void mirrored_network_of_three_balances_and_goes_idle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        UUID id = UUID.randomUUID();
        GadoJarEntity a = mirrored(level, at(helper, 3, 2, 5), id);
        GadoJarEntity b = mirrored(level, at(helper, 5, 2, 5), id);
        GadoJarEntity c = mirrored(level, at(helper, 7, 2, 5), id);
        fill(level, a, TTAspects.AER, 100);
        long[] passes = new long[1];
        helper.runAfterDelay(150, () -> {
            int total = a.amount() + b.amount() + c.amount();
            int max = Math.max(a.amount(), Math.max(b.amount(), c.amount()));
            int min = Math.min(a.amount(), Math.min(b.amount(), c.amount()));
            if (total != 100) {
                problems.add("essentia not conserved: " + a.amount() + "/" + b.amount() + "/" + c.amount());
            }
            if (max - min > 1) {
                problems.add("not even after 150 ticks: " + a.amount() + "/" + b.amount() + "/" + c.amount());
            }
            if (!TTAspects.AER.equals(b.aspectKey()) || !TTAspects.AER.equals(c.aspectKey())) {
                problems.add("the receiving jars do not hold aer");
            }
            passes[0] = MirrorNetworks.passCount(id);
            helper.runAfterDelay(60, () -> {
                long now = MirrorNetworks.passCount(id);
                if (now != passes[0]) {
                    problems.add("an even network kept running balancing passes (" + passes[0] + " -> " + now + ")");
                }
                // a change wakes it again, and it evens out again
                fill(level, c, TTAspects.AER, 30);
                helper.runAfterDelay(100, () -> {
                    int t2 = a.amount() + b.amount() + c.amount();
                    int hi = Math.max(a.amount(), Math.max(b.amount(), c.amount()));
                    int lo = Math.min(a.amount(), Math.min(b.amount(), c.amount()));
                    if (t2 != 130 || hi - lo > 1) {
                        problems.add("after adding 30 the network is " + a.amount() + "/" + b.amount() + "/" + c.amount());
                    }
                    TestSupport.done(helper, problems);
                });
            });
        });
    }

    /** The balancing step is 4 essentia per 3 ticks at most, never overshooting (a gap of 2 moves 1). */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void mirrored_balancing_rate_and_no_overshoot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        UUID id = UUID.randomUUID();
        GadoJarEntity a = mirrored(level, at(helper, 3, 2, 3), id);
        GadoJarEntity b = mirrored(level, at(helper, 5, 2, 3), id);
        fill(level, a, TTAspects.IGNIS, 3);
        helper.runAfterDelay(20, () -> {
            if (a.amount() != 2 || b.amount() != 1) {
                problems.add("a gap of 3 should even to 2/1, got " + a.amount() + "/" + b.amount());
            }
            fill(level, a, TTAspects.IGNIS, 97);
            helper.runAfterDelay(2, () -> {
                // 99/1 -> at most one step of 4 within a couple of ticks
                if (b.amount() > 1 + MirrorNetworks.STEP) {
                    problems.add("moved " + (b.amount() - 1) + " essentia in one pass (limit " + MirrorNetworks.STEP + ")");
                }
                helper.runAfterDelay(80, () -> {
                    if (Math.abs(a.amount() - b.amount()) > 1 || a.amount() + b.amount() != 100) {
                        problems.add("two jars end at " + a.amount() + "/" + b.amount());
                    }
                    TestSupport.done(helper, problems);
                });
            });
        });
    }

    /**
     * The original's handling of a jar holding another aspect: balancing looks only at the fullest and the emptiest jar, and moves
     * essentia only if the emptier one takes the fullest's aspect. A foreign jar is never written to or read from; when it is the
     * emptiest (or the fullest) the pair is blocked and nothing moves until contents change (the original did the same). Here the
     * ignis jar (10) becomes the emptiest after the aer jar has given the empty one 10, which stops the network: aer is conserved,
     * ignis untouched, and the network is then idle.
     */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 300)
    public static void mirrored_jar_with_another_aspect_is_never_touched_and_blocks_like_the_original(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        UUID id = UUID.randomUUID();
        GadoJarEntity a = mirrored(level, at(helper, 3, 2, 7), id);
        GadoJarEntity other = mirrored(level, at(helper, 5, 2, 7), id);
        GadoJarEntity c = mirrored(level, at(helper, 7, 2, 7), id);
        fill(level, other, TTAspects.IGNIS, 10);
        fill(level, a, TTAspects.AER, 100);
        helper.runAfterDelay(120, () -> {
            if (other.amount() != 10 || !TTAspects.IGNIS.equals(other.aspectKey())) {
                problems.add("the ignis jar was touched: " + other.amount() + " of " + other.aspectKey());
            }
            if (a.amount() + c.amount() != 100) {
                problems.add("aer not conserved: " + a.amount() + "/" + c.amount());
            }
            if (c.amount() < 10 || c.amount() > 10 + MirrorNetworks.STEP) {
                problems.add("the empty jar took " + c.amount() + " before the ignis jar became the emptiest (10 to 14 expected)");
            }
            long passes = MirrorNetworks.passCount(id);
            helper.runAfterDelay(40, () -> {
                if (MirrorNetworks.passCount(id) != passes) {
                    problems.add("a blocked network kept running passes");
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    /** A jar filtered to one aspect takes only that aspect: with a label on the emptiest jar the pair is blocked, without one it balances. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 300)
    public static void mirrored_jar_with_a_label_takes_only_its_aspect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        UUID id = UUID.randomUUID();
        GadoJarEntity a = mirrored(level, at(helper, 3, 2, 3), id);
        GadoJarEntity labelled = mirrored(level, at(helper, 5, 2, 3), id);
        labelled.setAspectFilter(TTAspects.TERRA);
        fill(level, a, TTAspects.AER, 40);
        helper.runAfterDelay(80, () -> {
            if (labelled.amount() != 0 || a.amount() != 40) {
                problems.add("aer went into a jar labelled terra (" + a.amount() + "/" + labelled.amount() + ")");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Leaving: a removed jar leaves its network and the rest keep balancing. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void mirrored_jar_leaves_the_network_when_removed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        UUID id = UUID.randomUUID();
        BlockPos pa = at(helper, 3, 2, 9);
        GadoJarEntity a = mirrored(level, pa, id);
        GadoJarEntity b = mirrored(level, at(helper, 5, 2, 9), id);
        GadoJarEntity c = mirrored(level, at(helper, 7, 2, 9), id);
        // a block entity's onLoad (where it joins) runs a tick after the block is set
        helper.runAfterDelay(3, () -> {
            if (MirrorNetworks.members(id).size() != 3) {
                problems.add("three jars placed, " + MirrorNetworks.members(id).size() + " members");
            }
            level.removeBlock(pa, false);
            if (MirrorNetworks.members(id).contains(a) || MirrorNetworks.members(id).size() != 2) {
                problems.add("a removed jar is still a member (" + MirrorNetworks.members(id).size() + ")");
            }
            fill(level, b, TTAspects.AQUA, 40);
            helper.runAfterDelay(60, () -> {
                if (b.amount() != 20 || c.amount() != 20) {
                    problems.add("the two left are " + b.amount() + "/" + c.amount());
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    /** Linking with the item, the chat lines' effect, the sneak-clear, and the network surviving the drop and a re-place. */
    @GameTest(batch = BATCH, template = "empty")
    public static void mirrored_linking_and_drops_keep_the_network(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "g31");
        BlockPos pos = at(helper, 5, 2, 5);
        level.setBlock(pos, GBlocks.MIRRORED_JAR.get().defaultBlockState(), 3);
        GadoJarEntity placed = jar(level, pos);
        ItemStack item = new ItemStack(GItems.MIRRORED_JAR.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        MirroredJarItem logic = GItems.MIRRORED_JAR.get();
        logic.onItemUseFirst(item, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        UUID id = placed.networkId();
        if (id == null) {
            problems.add("the first click did not give the placed jar a network");
        } else if (!id.equals(item.get(GDataComponents.NETWORK_ID.get()))) {
            problems.add("the item did not copy the new network id");
        }
        // a second item gets the same id; a sneaking click changes nothing
        ItemStack second = new ItemStack(GItems.MIRRORED_JAR.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, second);
        player.setShiftKeyDown(true);
        logic.onItemUseFirst(second, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        if (second.has(GDataComponents.NETWORK_ID.get())) {
            problems.add("a sneaking click linked the item");
        }
        player.setShiftKeyDown(false);
        logic.onItemUseFirst(second, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        if (id != null && !id.equals(second.get(GDataComponents.NETWORK_ID.get()))) {
            problems.add("the second item did not join the existing network");
        }
        if (id != null && !id.equals(placed.networkId())) {
            problems.add("linking a second item changed the jar's network");
        }
        // drop keeps the network, placing it joins
        fill(level, placed, TTAspects.AER, 12);
        ItemStack drop = dropOf(level, pos, GItems.MIRRORED_JAR.get());
        if (drop == null || id == null || !id.equals(drop.get(GDataComponents.NETWORK_ID.get()))) {
            problems.add("the dropped mirrored jar lost its network id");
        }
        BlockPos stone = at(helper, 7, 2, 5);
        level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
        place(player, level, second, stone, Direction.UP);
        GadoJarEntity joined = jar(level, stone.above());
        if (joined == null || !level.getBlockState(stone.above()).is(GBlocks.MIRRORED_JAR.get())) {
            problems.add("the linked item did not place a mirrored jar");
        } else {
            if (!joined.networkId().equals(id)) {
                problems.add("the placed jar is in network " + joined.networkId());
            }
        }
        // sneak-use in the air clears the item
        player.setShiftKeyDown(true);
        ItemStack held = new ItemStack(GItems.MIRRORED_JAR.get());
        held.set(GDataComponents.NETWORK_ID.get(), UUID.randomUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        logic.use(level, player, InteractionHand.MAIN_HAND);
        if (held.has(GDataComponents.NETWORK_ID.get())) {
            problems.add("sneak-use in the air did not clear the item");
        }
        // the block entities join their network when they load, a tick after they are set
        helper.runAfterDelay(3, () -> {
            if (joined != null && id != null && (!MirrorNetworks.members(id).contains(joined) || !MirrorNetworks.members(id).contains(placed))) {
                problems.add("the network does not list both jars (" + MirrorNetworks.members(id).size() + ")");
            }
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ names, orientation, data

    @GameTest(batch = BATCH, template = "empty")
    public static void network_names_are_two_words_and_stable(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<String> words = List.of("essentia flows between mirrored jars", "thaumaturge alchemy arcane", "wonder lantern vessels bright");
        UUID id = new UUID(1L, 123456789L);
        String name = JarNames.generateName(id, words);
        if (!name.equals(JarNames.generateName(id, words))) {
            problems.add("the same id gave two names");
        }
        if (!name.matches("[A-Z][a-z]{3,7}[A-Z][a-z]{3,7}")) {
            problems.add("name '" + name + "' is not two capitalised 4-8 letter words");
        }
        if (JarNames.generateName(new UUID(2L, 987654321L), words).equals(name) && JarNames.generateName(new UUID(3L, 55555L), words).equals(name)) {
            problems.add("three ids gave the same name");
        }
        String real = JarNames.generateName(id);
        if (real.isEmpty()) {
            problems.add("the real word list gave no name");
        }
        TestSupport.done(helper, problems);
    }

    /** The blockstate JSON turns, the Java rotation table, the shapes and the render helpers all agree. */
    @GameTest(batch = BATCH, template = "empty")
    public static void jar_orientation_table_matches_the_blockstates_and_shapes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String name : List.of("sticky_jar_normal", "sticky_jar_void", "sticky_jar_mirrored", "mirrored_jar")) {
            JsonObject variants;
            java.nio.file.Path file = net.neoforged.fml.ModList.get().getModFileById(NS).getFile().findResource("assets", NS, "blockstates", name + ".json");
            try (var in = java.nio.file.Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                variants = JsonParser.parseReader(in).getAsJsonObject().getAsJsonObject("variants");
            } catch (Exception e) {
                problems.add(name + ": blockstate unreadable (" + e + ")");
                continue;
            }
            for (Direction d : Direction.values()) {
                JsonObject v = variants.getAsJsonObject("facing=" + d.getName());
                int x = v == null || !v.has("x") ? 0 : v.get("x").getAsInt();
                int y = v == null || !v.has("y") ? 0 : v.get("y").getAsInt();
                if (v == null || x != JarOrientation.X_DEG[d.ordinal()] || y != JarOrientation.Y_DEG[d.ordinal()]) {
                    problems.add(name + " facing=" + d + ": blockstate turn " + x + "/" + y + " vs the table "
                            + JarOrientation.X_DEG[d.ordinal()] + "/" + JarOrientation.Y_DEG[d.ordinal()]);
                }
            }
        }
        for (Direction hung : Direction.values()) {
            if (JarOrientation.toWorld(Direction.DOWN, hung) != hung || JarOrientation.toWorld(Direction.UP, hung) != hung.getOpposite()) {
                problems.add(hung + ": the jar's own down/up do not map to the face it hangs from / its opposite");
            }
            for (Direction d : Direction.values()) {
                if (JarOrientation.toLocal(JarOrientation.toWorld(d, hung), hung) != d) {
                    problems.add(hung + ": toLocal(toWorld(" + d + ")) is not the identity");
                }
            }
            VoxelShape shape = JarOrientation.shape(hung);
            AABB box = shape.bounds();
            double base = hung.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(hung.getAxis()) : box.min(hung.getAxis());
            double want = hung.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 : 0.0;
            double reach = hung.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.min(hung.getAxis()) : box.max(hung.getAxis());
            double height = Math.abs(reach - want);
            if (Math.abs(base - want) > 1e-6 || Math.abs(height - 14.0 / 16.0) > 1e-6) {
                problems.add(hung + ": the shape's base is at " + base + " (want " + want + ") and it is " + height + " tall (want 0.875)");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void jar_blocks_and_items_are_wired(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (GBlocks.jarEntities().size() != 4) {
            problems.add("expected four jar block entity types");
        }
        if (GBlocks.STICKY_JAR_NORMAL.get().kind() != JarKind.NORMAL || !GBlocks.STICKY_JAR_NORMAL.get().sticky()
                || GBlocks.MIRRORED_JAR.get().sticky() || GBlocks.STICKY_JAR_MIRRORED.get().kind() != JarKind.MIRRORED) {
            problems.add("a jar block's kind or sticky flag is wrong");
        }
        for (var holder : GBlocks.jarEntities()) {
            if (holder.get() == null) {
                problems.add("a jar block entity type is missing");
            }
        }
        ItemStack stack = new ItemStack(GItems.MIRRORED_JAR.get());
        if (GBlocks.STICKY_JAR_MIRRORED.get().getCloneItemStack(helper.getLevel(), BlockPos.ZERO, GBlocks.STICKY_JAR_MIRRORED.get().defaultBlockState())
                .has(GDataComponents.STICKY.get()) == false) {
            problems.add("pick-block on a sticky jar gave an unmarked item");
        }
        if (stack.has(GDataComponents.STICKY.get())) {
            problems.add("a fresh mirrored jar item is marked sticky");
        }
        // the NBT the render-harness scenes set with /setblock loads (Aspect and Amount), and the network id round-trips through save and load
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 5, 2, 5);
        level.setBlock(pos, sticky(GBlocks.STICKY_JAR_MIRRORED.get(), Direction.SOUTH), 3);
        GadoJarEntity be = jar(level, pos);
        try {
            be.loadWithComponents(net.minecraft.nbt.TagParser.parseTag("{Aspect:\"thaumaturge:ignis\",Amount:32}"), level.registryAccess());
            if (be.amount() != 32 || !TTAspects.IGNIS.equals(be.aspectKey())) {
                problems.add("the scene NBT loaded as " + be.amount() + " of " + be.aspectKey());
            }
            UUID id = UUID.randomUUID();
            be.setNetworkId(id);
            var saved = be.saveWithFullMetadata(level.registryAccess());
            GadoJarEntity copy = new GadoJarEntity(pos, level.getBlockState(pos));
            copy.loadWithComponents(saved, level.registryAccess());
            if (!id.equals(copy.networkId()) || copy.amount() != 32) {
                problems.add("save and load lost the network id or the contents (" + copy.networkId() + ", " + copy.amount() + ")");
            }
        } catch (Exception e) {
            problems.add("scene NBT failed: " + e);
        }
        TestSupport.done(helper, problems);
    }
}
