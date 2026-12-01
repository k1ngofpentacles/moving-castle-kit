package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionStabilitySurvey;
import com.leclowndu93150.thaumaturge.content.recipe.ThaumaturgeCraftingManager;
import com.leclowndu93150.thaumaturge.content.recipe.crucible.CrucibleRecipe;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTSoundTypes;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import dev.movingcastle.thaumicbases.registry.TBItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B5a: the decor blocks (numbers, light, sound, slabs, the falling ancient gravel, the infusion stabilisers), the crucible recipes
 * and the research entries of the alchemy group. Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB5Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";
    private static final List<String> KINDS = List.of("air", "fire", "water", "earth", "order", "entropy", "mixed", "tainted");

    /** Block id, hardness, explosion resistance (1.21 scale), full cube. The original's numbers: TBBlocks.java:56-180, BlockCrystalBlock. */
    private static final Object[][] CUBES = {
            {"quicksilver_block", 0.5F, 0.5F}, {"quicksilver_brick", 0.5F, 0.5F}, {"salis_mundus_block", 1.0F, 1.0F},
            {"gold_etched_obsidian", 3.0F, 3.0F}, {"iron_framed_greatwood", 1.0F, 1.0F}, {"ancient_cobblestone", 1.0F, 0.6F},
            {"ancient_mossy_cobblestone", 1.0F, 0.6F}, {"ancient_gravel", 0.6F, 0.0F}, {"ancient_bricks", 1.0F, 0.6F},
            {"ancient_lapis_block", 1.0F, 0.6F}, {"ancient_iron_block", 1.0F, 0.6F}, {"ancient_gold_block", 1.0F, 0.6F},
            {"ancient_diamond_block", 1.0F, 0.6F}};
    private static final List<String> OLD_SLABS = List.of("gold_etched_obsidian_slab", "ancient_brick_slab", "ancient_cobblestone_slab",
            "ancient_mossy_cobblestone_slab", "ancient_diamond_slab", "ancient_gold_slab", "ancient_iron_slab", "ancient_lapis_slab");
    private static final List<String> STABILISERS = List.of("thauminite_block", "quicksilver_block", "quicksilver_brick", "salis_mundus_block");

    private BasesB5Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static Block block(String path) {
        ResourceLocation id = id(path);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            throw new IllegalStateException("block " + id + " is not registered");
        }
        return BuiltInRegistries.BLOCK.get(id);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    /** Every decor block id the module must have, by the original's list (37 blocks). */
    private static List<String> allDecor() {
        List<String> all = new ArrayList<>();
        for (Object[] c : CUBES) {
            all.add((String) c[0]);
        }
        for (String k : KINDS) {
            all.add(k + "_crystal_block");
        }
        for (String k : KINDS) {
            all.add(k + "_crystal_slab");
        }
        all.addAll(OLD_SLABS);
        return all;
    }

    // ---------------------------------------------------------------- registration and numbers

    /** Every block has a block item, hardness and resistance as the original, the right tool tag, and the registry holds exactly these 37. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_blocks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<String> all = allDecor();
        expect(problems, all.size() == 37, "the expected list has " + all.size() + " blocks");
        expect(problems, TBBlocks.DECOR.size() == 37 && TBItems.DECOR.size() == 37, "DECOR has " + TBBlocks.DECOR.size() + " blocks, " + TBItems.DECOR.size() + " items");
        for (String name : all) {
            if (!BuiltInRegistries.BLOCK.containsKey(id(name))) {
                problems.add("block " + name + " missing");
                continue;
            }
            expect(problems, BuiltInRegistries.ITEM.get(id(name)) instanceof BlockItem, "item " + name + " is not a block item");
            expect(problems, TBBlocks.DECOR.containsKey(name), name + " is not in TBBlocks.DECOR");
        }
        for (Object[] c : CUBES) {
            Block b = block((String) c[0]);
            expect(problems, b.defaultDestroyTime() == (float) c[1], c[0] + " hardness " + b.defaultDestroyTime());
            expect(problems, b.getExplosionResistance() == (float) c[2], c[0] + " resistance " + b.getExplosionResistance());
        }
        for (String name : OLD_SLABS) {
            Block b = block(name);
            expect(problems, b instanceof SlabBlock, name + " is not a slab");
            expect(problems, b.defaultDestroyTime() == 1.0F && b.getExplosionResistance() == 6.0F, name + " numbers " + b.defaultDestroyTime() + "/"
                    + b.getExplosionResistance());
        }
        for (String k : KINDS) {
            Block b = block(k + "_crystal_block");
            expect(problems, b.defaultDestroyTime() == 0.7F && b.getExplosionResistance() == 0.6F, k + " crystal block numbers " + b.defaultDestroyTime()
                    + "/" + b.getExplosionResistance());
            Block s = block(k + "_crystal_slab");
            expect(problems, s instanceof SlabBlock && s.defaultDestroyTime() == 0.7F, k + " crystal slab");
        }
        expect(problems, block("ancient_gravel") instanceof FallingBlock, "ancient gravel does not fall");
        expect(problems, !(block("ancient_cobblestone") instanceof FallingBlock), "ancient cobblestone falls");
        // tool tags
        for (String name : List.of("quicksilver_block", "gold_etched_obsidian", "ancient_iron_block", "ancient_brick_slab", "air_crystal_block")) {
            expect(problems, block(name).defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE), name + " is not mineable with a pickaxe");
        }
        expect(problems, block("ancient_gravel").defaultBlockState().is(BlockTags.MINEABLE_WITH_SHOVEL), "ancient gravel: shovel");
        expect(problems, block("salis_mundus_block").defaultBlockState().is(BlockTags.MINEABLE_WITH_SHOVEL), "salis mundus block: shovel");
        expect(problems, block("iron_framed_greatwood").defaultBlockState().is(BlockTags.MINEABLE_WITH_AXE), "iron framed greatwood: axe");
        expect(problems, block("thauminite_block").defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE), "the B3 thauminite block lost its pickaxe tag");
        for (String name : all.stream().filter(n -> n.endsWith("_slab")).toList()) {
            expect(problems, block(name).defaultBlockState().is(BlockTags.SLABS), name + " is not in the slabs tag");
        }
        TestSupport.done(helper, problems);
    }

    /** Light level 7 for the eight crystal blocks and eight slabs, 0 for the rest; the host's crystal step sound; opaque cubes, the brick see-through. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_crystal_light(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String k : KINDS) {
            for (String name : List.of(k + "_crystal_block", k + "_crystal_slab")) {
                BlockState state = block(name).defaultBlockState();
                expect(problems, state.getLightEmission() == 7, name + " light " + state.getLightEmission());
                expect(problems, state.getSoundType() == TTSoundTypes.CRYSTAL, name + " sound is not the host's crystal sound");
            }
        }
        for (String name : allDecor()) {
            if (!name.contains("crystal")) {
                expect(problems, block(name).defaultBlockState().getLightEmission() == 0, name + " emits light");
            }
        }
        BlockState brick = block("quicksilver_brick").defaultBlockState();
        expect(problems, !brick.canOcclude(), "the quicksilver brick occludes (the original's isGlass block does not)");
        expect(problems, block("air_crystal_block").defaultBlockState().canOcclude(), "the crystal block is not an opaque cube (the original's is)");
        TestSupport.done(helper, problems);
    }

    /** Every block places, reads back, and drops itself (a slab two when double) with a pickaxe, a shovel or an axe as the original. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_place_and_drops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos floor = pos.below();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        try {
            for (String name : allDecor()) {
                Block b = block(name);
                BlockState state = b.defaultBlockState();
                level.setBlock(pos, state, 18);
                expect(problems, level.getBlockState(pos).is(b), name + " did not place");
                for (BlockState s : b instanceof SlabBlock ? List.of(state, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE)) : List.of(state)) {
                    LootParams.Builder builder = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                            .withParameter(LootContextParams.TOOL, new ItemStack(Items.NETHERITE_PICKAXE));
                    List<ItemStack> drops = s.getDrops(builder);
                    int count = drops.stream().filter(d -> d.is(b.asItem())).mapToInt(ItemStack::getCount).sum();
                    int want = b instanceof SlabBlock && s.getValue(SlabBlock.TYPE) == SlabType.DOUBLE ? 2 : 1;
                    expect(problems, count == want && drops.size() == 1, name + (want == 2 ? " (double)" : "") + " drops " + drops);
                }
            }
        } finally {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
        }
        TestSupport.done(helper, problems);
    }

    /** Two slabs of the same kind make a double slab when the second is placed on the first; a slab of another kind does not. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_slabs_double(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "basesb5");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        try {
            for (String name : List.of("ancient_cobblestone_slab", "gold_etched_obsidian_slab", "ancient_iron_slab", "fire_crystal_slab", "tainted_crystal_slab")) {
                SlabBlock slab = (SlabBlock) block(name);
                level.setBlockAndUpdate(pos, slab.defaultBlockState());
                expect(problems, level.getBlockState(pos).getValue(SlabBlock.TYPE) == SlabType.BOTTOM, name + " does not default to a bottom slab");
                ItemStack stack = new ItemStack(slab);
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                BlockHitResult hit = new BlockHitResult(new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5), Direction.UP, pos, false);
                BlockPlaceContext ctx = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
                expect(problems, level.getBlockState(pos).canBeReplaced(ctx), name + " cannot take a second slab");
                BlockState placed = slab.getStateForPlacement(ctx);
                expect(problems, placed != null && placed.getValue(SlabBlock.TYPE) == SlabType.DOUBLE, name + " does not double up: " + placed);
                // another kind does not merge
                ItemStack other = new ItemStack(block(name.equals("ancient_cobblestone_slab") ? "ancient_iron_slab" : "ancient_cobblestone_slab"));
                BlockPlaceContext ctx2 = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, other, hit);
                expect(problems, !level.getBlockState(pos).canBeReplaced(ctx2), name + " takes a slab of another kind");
            }
        } finally {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        TestSupport.done(helper, problems);
    }

    /** Ancient gravel with air under it falls to the floor and lands as ancient gravel. */
    @GameTest(batch = "bases_", template = "empty", timeoutTicks = 100)
    public static void bases_b5_gravel_falls(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.AIR);
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(new BlockPos(1, 2, 1)), TBBlocks.ANCIENT_GRAVEL.get().defaultBlockState());
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(TBBlocks.ANCIENT_GRAVEL.get(), 1, 1, 1);
            helper.assertBlockPresent(Blocks.AIR, 1, 2, 1);
        });
    }

    /** The host's stabiliser check counts exactly the blocks the original lets stabilise: quicksilver, salis mundus, thauminite, the crystal blocks and slabs. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_stabilisers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        List<String> yes = new ArrayList<>(STABILISERS);
        for (String k : KINDS) {
            yes.add(k + "_crystal_block");
            yes.add(k + "_crystal_slab");
        }
        try {
            for (String name : yes) {
                level.setBlockAndUpdate(pos, block(name).defaultBlockState());
                expect(problems, InfusionStabilitySurvey.isStabiliser(level, pos), name + " is not counted as a stabiliser");
            }
            for (String name : allDecor()) {
                if (yes.contains(name)) {
                    continue;
                }
                level.setBlockAndUpdate(pos, block(name).defaultBlockState());
                expect(problems, !InfusionStabilitySurvey.isStabiliser(level, pos), name + " is counted as a stabiliser (the original's is not)");
            }
        } finally {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- recipes

    private static ResearchGate gateOf(ServerLevel level, List<String> problems, String recipe) {
        var holder = level.getRecipeManager().byKey(id(recipe)).orElse(null);
        if (holder == null) {
            problems.add("recipe " + recipe + " is missing");
            return null;
        }
        if (!(holder.value() instanceof ResearchGated g) || g.researchGate().isEmpty()) {
            problems.add(recipe + " is not research gated");
            return null;
        }
        return g.researchGate().get();
    }

    private static void check(ServerLevel level, List<String> problems, String recipe, String result, int count, String entry, int stage) {
        ResearchGate gate = gateOf(level, problems, recipe);
        if (gate == null) {
            return;
        }
        expect(problems, gate.entry().equals(id(entry)) && gate.stage().orElse(-1) == stage, recipe + " gated on " + gate + ", expected " + entry + "/" + stage);
        ItemStack out = level.getRecipeManager().byKey(id(recipe)).get().value().getResultItem(level.registryAccess());
        ResourceLocation want = result.contains(":") ? ResourceLocation.parse(result) : id(result);
        expect(problems, BuiltInRegistries.ITEM.getKey(out.getItem()).equals(want) && out.getCount() == count, recipe + " makes " + out + ", expected " + count + " " + want);
    }

    /** Every new recipe is present, gated on the original's research, and makes the original's result and count. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String w : List.of("wool", "sandstone", "blaze_rod")) {
            String result = w.equals("wool") ? "minecraft:string" : w.equals("sandstone") ? "minecraft:sand" : "minecraft:blaze_powder";
            check(level, problems, "crucible/advanced_entropy_" + w, result, 3, "advanced_entropy", 1);
            check(level, problems, "crucible/master_entropy_" + w, result, 4, "master_entropy", 1);
        }
        check(level, problems, "crucible/strong_entropy_glass", "minecraft:sand", 1, "strong_entropy", 1);
        check(level, problems, "crucible/strong_entropy_gravel", "minecraft:sand", 1, "strong_entropy", 1);
        check(level, problems, "crucible/strong_entropy_iron_bars", "minecraft:iron_nugget", 3, "strong_entropy", 1);
        check(level, problems, "crucible/simple_duplication_arrow", "minecraft:arrow", 2, "simple_duplication", 1);
        check(level, problems, "crucible/simple_duplication_snowball", "minecraft:snowball", 2, "simple_duplication", 1);
        check(level, problems, "crucible/simple_duplication_redstone", "minecraft:redstone", 2, "simple_duplication", 1);
        check(level, problems, "crucible/amber", TT + ":amber", 1, "amber", 1);
        check(level, problems, "crucible/quicksilver", TT + ":quicksilver", 3, "quicksilver", 1);
        check(level, problems, "crucible/salis_mundus_duplication", TT + ":salis_mundus", 2, "salis_duplication", 1);
        check(level, problems, "crucible/chiseled_stone_bricks", "minecraft:chiseled_stone_bricks", 1, "alchemy_restoration", 1);
        check(level, problems, "crucible/gravel_to_cobblestone", "minecraft:cobblestone", 1, "alchemy_restoration", 1);
        check(level, problems, "crucible/ice_to_packed_ice", "minecraft:packed_ice", 1, "alchemy_restoration", 1);
        check(level, problems, "crucible/blaze_rod_restoration", "minecraft:blaze_rod", 1, "backprocessing", 1);
        check(level, problems, "crucible/bone_restoration", "minecraft:bone", 1, "backprocessing", 1);
        check(level, problems, "crucible/sugar_cane_restoration", "minecraft:sugar_cane", 1, "backprocessing", 1);
        check(level, problems, "crucible/cactus_restoration", "minecraft:cactus", 1, "backprocessing", 1);
        for (String k : List.of("air", "fire", "water", "earth", "order", "entropy")) {
            check(level, problems, "crucible/ore_destruction_" + k, TT + ":essentia_crystal", 8, "ore_destruction", 1);
        }
        for (String k : KINDS.subList(0, 7)) {
            check(level, problems, "crucible/" + k + "_crystal_block", NS + ":" + k + "_crystal_block", 1, "crystal_blocks", 1);
            check(level, problems, "crucible/tainted_crystal_block_from_" + k, NS + ":tainted_crystal_block", 1, "crystal_blocks", 1);
        }
        check(level, problems, "arcane_workbench/salis_mundus_block", NS + ":salis_mundus_block", 1, "salis_block", 1);
        for (String name : List.of("ancient_cobblestone", "ancient_gravel", "ancient_mossy_cobblestone", "ancient_iron_block", "ancient_diamond_block",
                "ancient_lapis_block", "ancient_gold_block", "ancient_bricks")) {
            ResearchGate gate = gateOf(level, problems, "arcane_workbench/" + name);
            if (gate != null) {
                expect(problems, gate.entry().equals(id("deco_blocks")) && gate.stage().isEmpty(), name + " gated on " + gate);
                ItemStack out = level.getRecipeManager().byKey(id("arcane_workbench/" + name)).get().value().getResultItem(level.registryAccess());
                expect(problems, out.is(block(name).asItem()) && out.getCount() == 6, name + " makes " + out);
            }
        }
        // the crafting-grid recipes
        Object[][] grid = {{"quicksilver_block", "quicksilver_block", 1, 9}, {"quicksilver_from_block", TT + ":quicksilver", 9, 1},
                {"quicksilver_brick", "quicksilver_brick", 4, 4}, {"salis_mundus_from_block", TT + ":salis_mundus", 9, 1},
                {"gold_etched_obsidian", "gold_etched_obsidian", 5, 9}, {"iron_framed_greatwood", "iron_framed_greatwood", 5, 9}};
        for (Object[] row : grid) {
            var holder = level.getRecipeManager().byKey(id((String) row[0])).orElse(null);
            if (holder == null) {
                problems.add("recipe " + row[0] + " is missing");
                continue;
            }
            ItemStack out = holder.value().getResultItem(level.registryAccess());
            String want = ((String) row[1]).contains(":") ? (String) row[1] : NS + ":" + row[1];
            expect(problems, BuiltInRegistries.ITEM.getKey(out.getItem()).toString().equals(want) && out.getCount() == (int) row[2]
                    && holder.value().getIngredients().stream().filter(i -> !i.isEmpty()).count() == (int) row[3], row[0] + ": " + out + ", "
                    + holder.value().getIngredients().size() + " ingredients");
        }
        for (String name : allDecor().stream().filter(n -> n.endsWith("_slab")).toList()) {
            var holder = level.getRecipeManager().byKey(id(name)).orElse(null);
            if (holder == null) {
                problems.add("slab recipe " + name + " is missing");
                continue;
            }
            ItemStack out = holder.value().getResultItem(level.registryAccess());
            expect(problems, out.is(block(name).asItem()) && out.getCount() == 6, name + " recipe makes " + out);
        }
        TestSupport.done(helper, problems);
    }

    private static AspectList list(ServerLevel level, Object... pairs) {
        var registry = level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY);
        AspectList out = AspectList.EMPTY;
        for (int i = 0; i < pairs.length; i += 2) {
            @SuppressWarnings("unchecked")
            Holder<IAspect> aspect = registry.getHolderOrThrow((ResourceKey<IAspect>) pairs[i]);
            out = out.add(aspect, (int) pairs[i + 1]);
        }
        return out;
    }

    private static AspectList primals(ServerLevel level, int each, Object... more) {
        List<Object> all = new ArrayList<>();
        for (ResourceKey<IAspect> p : TTAspects.PRIMALS) {
            all.add(p);
            all.add(each);
        }
        all.addAll(List.of(more));
        return list(level, all.toArray());
    }

    private static CrucibleRecipe find(ServerLevel level, ServerPlayer player, AspectList aspects, ItemStack catalyst) {
        return ThaumaturgeCraftingManager.findMatchingCrucibleRecipe(level, player, aspects, catalyst);
    }

    /** Crucible matching as the original: the richer recipe wins, a missing aspect or a wrong catalyst matches nothing, crystal blocks and shards. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_crucible_matching(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "basesb5");
        TestSupport.grantResearch(player);
        ItemStack wool = new ItemStack(Items.RED_WOOL);
        CrucibleRecipe r = find(level, player, list(level, TTAspects.PERDITIO, 1), wool);
        expect(problems, r != null && r.rawResult().is(Items.STRING) && r.rawResult().getCount() == 3, "wool + 1 perditio: " + (r == null ? null : r.rawResult()));
        r = find(level, player, list(level, TTAspects.PERDITIO, 1, TTAspects.FABRICO, 1), wool);
        expect(problems, r != null && r.rawResult().is(Items.STRING) && r.rawResult().getCount() == 4, "wool + perditio + fabrico: " + (r == null ? null : r.rawResult()));
        expect(problems, find(level, player, list(level, TTAspects.AER, 1), wool) == null, "wool matched with no perditio");
        expect(problems, find(level, player, list(level, TTAspects.PERDITIO, 1), new ItemStack(Items.STONE)) == null, "stone matched an entropy recipe");
        r = find(level, player, list(level, TTAspects.PERDITIO, 1), new ItemStack(Items.CUT_SANDSTONE));
        expect(problems, r != null && r.rawResult().is(Items.SAND) && r.rawResult().getCount() == 3, "cut sandstone: " + (r == null ? null : r.rawResult()));
        r = find(level, player, list(level, TTAspects.PERDITIO, 1), new ItemStack(Items.TINTED_GLASS));
        expect(problems, r == null || !r.rawResult().is(Items.SAND), "tinted glass is not in the original's blockGlass");
        r = find(level, player, list(level, TTAspects.PERDITIO, 1), new ItemStack(Items.GLASS));
        expect(problems, r != null && r.rawResult().is(Items.SAND), "glass + perditio: " + (r == null ? null : r.rawResult()));
        // crystal blocks: the cluster's own primal 3, every other 1, fabrico 2
        ItemStack cluster = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "crystal_ignis")));
        r = find(level, player, primals(level, 1, TTAspects.FABRICO, 2, TTAspects.IGNIS, 2), cluster);
        expect(problems, r != null && r.rawResult().is(BuiltInRegistries.ITEM.get(id("fire_crystal_block"))), "fire cluster: " + (r == null ? null : r.rawResult()));
        r = find(level, player, primals(level, 1, TTAspects.FABRICO, 2, TTAspects.IGNIS, 2, TTAspects.VITIUM, 2), cluster);
        expect(problems, r != null && r.rawResult().is(BuiltInRegistries.ITEM.get(id("tainted_crystal_block"))), "fire cluster + vitium: " + (r == null ? null : r.rawResult()));
        ItemStack mixed = new ItemStack(BuiltInRegistries.ITEM.get(id("mixed_crystal_cluster")));
        r = find(level, player, primals(level, 2, TTAspects.FABRICO, 2), mixed);
        expect(problems, r != null && r.rawResult().is(BuiltInRegistries.ITEM.get(id("mixed_crystal_block"))), "mixed cluster: " + (r == null ? null : r.rawResult()));
        // ore destruction: eight shards of the primal
        r = find(level, player, list(level, TTAspects.PERDITIO, 2, TTAspects.PRAECANTATIO, 1, TTAspects.IGNIS, 3), cluster);
        if (r == null || !r.rawResult().is(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "essentia_crystal")))) {
            problems.add("fire cluster in the ore destruction mix: " + (r == null ? null : r.rawResult()));
        } else {
            AspectInstance a = r.rawResult().get(TTDataComponents.CRYSTAL_ASPECT.get());
            expect(problems, r.rawResult().getCount() == 8 && a != null && a.aspect().is(TTAspects.IGNIS), "ore destruction makes " + r.rawResult());
        }
        // salis mundus, amber, quicksilver, and a backprocessing recipe
        r = find(level, player, primals(level, 2, TTAspects.PRAECANTATIO, 3), new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "salis_mundus"))));
        expect(problems, r != null && r.rawResult().getCount() == 2, "salis duplication: " + (r == null ? null : r.rawResult()));
        r = find(level, player, list(level, TTAspects.VINCULUM, 2), new ItemStack(Items.SPRUCE_SAPLING));
        expect(problems, r != null && r.rawResult().is(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "amber"))), "amber: " + (r == null ? null : r.rawResult()));
        r = find(level, player, list(level, TTAspects.ORDO, 6, TTAspects.IGNIS, 3, TTAspects.PRAECANTATIO, 2, TTAspects.FABRICO, 8, TTAspects.PERMUTATIO, 6,
                TTAspects.POTENTIA, 3), new ItemStack(Items.BLAZE_POWDER));
        expect(problems, r != null && r.rawResult().is(Items.BLAZE_ROD), "blaze powder restoration: " + (r == null ? null : r.rawResult()));
        TestSupport.done(helper, problems);
    }

    /** One salis mundus block makes nine Salis Mundus, and nine of them (the arcane recipe's shape) take back exactly one block. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_salis_round_trip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var back = level.getRecipeManager().byKey(id("salis_mundus_from_block")).orElse(null);
        var forth = level.getRecipeManager().byKey(id("arcane_workbench/salis_mundus_block")).orElse(null);
        expect(problems, back != null && forth != null, "a salis mundus block recipe is missing");
        if (back != null && forth != null) {
            ItemStack salis = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "salis_mundus")));
            ItemStack blockStack = new ItemStack(TBBlocks.SALIS_MUNDUS_BLOCK.get());
            ItemStack nine = back.value().getResultItem(level.registryAccess());
            expect(problems, nine.is(salis.getItem()) && nine.getCount() == 9, "the block makes " + nine);
            expect(problems, back.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe cr
                    && cr.matches(net.minecraft.world.item.crafting.CraftingInput.of(1, 1, List.of(blockStack)), level), "the block recipe does not match one block");
            var ingredients = forth.value().getIngredients();
            expect(problems, ingredients.size() == 9 && ingredients.stream().allMatch(i -> i.test(salis)), "the arcane recipe wants " + ingredients.size() + " salis mundus");
            ItemStack made = forth.value().getResultItem(level.registryAccess());
            expect(problems, made.is(blockStack.getItem()) && made.getCount() == 1, "nine salis make " + made);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- research

    /** The 13 entries: the original's cells, parents, complexity, metas, a page of recipes that all exist. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        // name, column, row, complexity, hidden, parents (ours, shown), recipes on the last stage
        Object[][] table = {
                {"deco_blocks", -1, 0, 1, false, List.of(), 29},
                {"advanced_entropy", -1, -2, 1, false, List.of(), 3},
                {"alchemy_restoration", 1, -2, 1, false, List.of(), 3},
                {"crystal_blocks", 3, -6, 1, false, List.of("crystal_clusters", "alchemy_restoration"), 14},
                {"backprocessing", 0, -3, 1, true, List.of("alchemy_restoration", "advanced_entropy"), 4},
                {"master_entropy", -2, -3, 3, false, List.of("advanced_entropy"), 3},
                {"strong_entropy", -1, -4, 3, false, List.of("advanced_entropy"), 3},
                {"simple_duplication", 2, 0, 1, false, List.of(), 3},
                {"amber", 1, 1, 1, false, List.of(), 1},
                {"quicksilver", -1, 1, 1, false, List.of(), 1},
                {"salis_duplication", 0, 2, 1, true, List.of("quicksilver", "amber"), 1},
                {"salis_block", 0, 3, 1, true, List.of("salis_duplication"), 2},
                {"ore_destruction", -4, -4, 3, false, List.of("master_entropy"), 6}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.complexity() == (int) row[3], name + " complexity " + e.complexity());
            expect(problems, e.hasMeta(ResearchEntryMeta.HIDDEN) == (boolean) row[4], name + " hidden " + e.hasMeta(ResearchEntryMeta.HIDDEN));
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            @SuppressWarnings("unchecked")
            List<String> parents = (List<String>) row[5];
            for (String p : parents) {
                expect(problems, e.parents().stream().anyMatch(q -> q.id().equals(id(p))), name + " parents " + e.parents() + " lack " + p);
            }
            var last = e.stages().get(e.stages().size() - 1);
            expect(problems, last.recipes().size() == (int) row[6], name + " lists " + last.recipes().size() + " recipes, expected " + row[6]);
            for (var recipe : last.recipes()) {
                expect(problems, level.getRecipeManager().byKey(recipe).isPresent(), name + " lists missing recipe " + recipe);
            }
        }
        IResearchEntry deco = entries.get(id("deco_blocks"));
        expect(problems, deco != null && deco.hasMeta(ResearchEntryMeta.AUTOUNLOCK) && deco.hasMeta(ResearchEntryMeta.ROUND), "deco_blocks is not round and auto-unlocked");
        // no two of our entries share a cell
        Map<String, String> cells = new java.util.HashMap<>();
        entries.keySet().stream().filter(k -> k.getNamespace().equals(NS)).forEach(k -> {
            IResearchEntry e = entries.get(k);
            String cell = e.column() + "," + e.row();
            String other = cells.put(cell, k.getPath());
            if (other != null) {
                problems.add("entries " + other + " and " + k.getPath() + " share the cell " + cell);
            }
        });
        TestSupport.done(helper, problems);
    }

    /** The tab entries gate nothing in tags: the stabiliser tag names every block of the original's list and the quicksilver storage tag holds the block. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5_tags(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        TagKey<Block> stab = TagKey.create(net.minecraft.core.registries.Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(TT, "infusion_stabilisers"));
        for (String name : List.of("quicksilver_block", "quicksilver_brick", "salis_mundus_block", "thauminite_block", "air_crystal_block", "tainted_crystal_slab")) {
            expect(problems, block(name).defaultBlockState().is(stab), name + " is not in thaumaturge:infusion_stabilisers");
        }
        expect(problems, block("ancient_cobblestone").defaultBlockState().is(stab) == false, "ancient cobblestone is in the stabiliser tag");
        expect(problems, block("quicksilver_block").defaultBlockState().is(TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
                ResourceLocation.fromNamespaceAndPath("c", "storage_blocks/quicksilver"))), "c:storage_blocks/quicksilver");
        TestSupport.done(helper, problems);
    }

    // ================================================================ B5b: plants, fragments, syrup, pyrofluid

    private static final List<String> SEEDS = List.of("plax_seeds", "metalleat_seeds", "lucrite_seeds", "knose_sprout", "sweed_seeds", "lazullia_seeds",
            "redlon_seeds", "glieonia_seeds", "void_seeds");

    private static net.minecraft.world.item.Item item(String path) {
        return BuiltInRegistries.ITEM.get(id(path));
    }

    private static List<ItemStack> drops(ServerLevel level, BlockState state, BlockPos pos) {
        return state.getDrops(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.TOOL, new ItemStack(Items.NETHERITE_HOE)));
    }

    private static int count(List<ItemStack> drops, net.minecraft.world.item.Item item) {
        return drops.stream().filter(d -> d.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** Every plant block, seed and fragment is registered; every TBCropBlock is a vanilla CropBlock (golems harvest it); ages, delays as the original. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_registry(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String s : SEEDS) {
            expect(problems, BuiltInRegistries.ITEM.containsKey(id(s)), "seed " + s + " missing");
        }
        for (String s : List.of("briar", "briar_seedbag", "aurelia", "aurelia_petal", "flaxium", "rainbow_cactus", "primal_shroom", "rosehip_syrup", "pyrofluid_bucket")) {
            expect(problems, BuiltInRegistries.ITEM.containsKey(id(s)), "item " + s + " missing");
        }
        for (String k : List.of("air", "fire", "water", "earth", "order", "entropy", "mixed", "tainted")) {
            expect(problems, BuiltInRegistries.ITEM.get(id(k + "_fragment")) instanceof dev.movingcastle.thaumicbases.item.FragmentItem, k + " fragment");
        }
        Object[][] table = {{"plax", 7, 4}, {"metalleat", 7, 8}, {"lazullia", 7, 16}, {"lucrite", 7, 16}, {"void_crop", 3, 32}, {"sweed", 3, 4},
                {"glieonia", 3, 12}, {"primal_shroom", 3, 8}, {"knose", 3, 16}};
        for (Object[] row : table) {
            Block b = block((String) row[0]);
            if (b instanceof dev.movingcastle.thaumicbases.block.TBCropBlock crop) {
                expect(problems, crop.getMaxAge() == (int) row[1] && crop.plant.delay == (int) row[2], row[0] + " max age " + crop.getMaxAge() + ", delay " + crop.plant.delay);
                expect(problems, BuiltInRegistries.ITEM.containsKey(id(crop.plant.seedId())), row[0] + " has no seed item");
            } else {
                problems.add(row[0] + " is not a TBCropBlock");
            }
        }
        expect(problems, dev.movingcastle.thaumicbases.block.RedlonStemBlock.GROWTH_DELAY > 25, "redlon is not slower than a melon (text wins, D3)");
        expect(problems, block("pyrofluid").defaultBlockState().getLightEmission() == 15, "pyrofluid light");
        expect(problems, block("aurelia").defaultBlockState().getLightEmission() == 7 && block("aurelia_petal").defaultBlockState().getLightEmission() == 4, "aurelia light");
        TestSupport.done(helper, problems);
    }

    private static BlockPos soilFor(ServerLevel level, BlockPos pos, String plant) {
        BlockPos below = pos.below();
        switch (plant) {
            case "sweed", "glieonia" -> level.setBlockAndUpdate(below, Blocks.GRASS_BLOCK.defaultBlockState());
            case "primal_shroom" -> level.setBlockAndUpdate(below, Blocks.DIRT.defaultBlockState());
            case "knose" -> level.setBlockAndUpdate(below, block("fire_crystal_block").defaultBlockState());
            case "lucrite" -> {
                level.setBlockAndUpdate(below.below(), block("salis_mundus_block").defaultBlockState());
                level.setBlockAndUpdate(below, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
            }
            default -> level.setBlockAndUpdate(below, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
        }
        return below;
    }

    /** Each crop grows to its last age under random ticks (light above), then drops its loot; younger ones drop the seed only. */
    @GameTest(batch = "bases_", template = "empty", timeoutTicks = 200)
    public static void bases_b5b_crops_grow_and_drop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        // plant -> item the mature crop must drop
        Object[][] table = {{"plax", "minecraft:string", 3}, {"metalleat", "minecraft:iron_nugget", 2}, {"lazullia", "minecraft:lapis_lazuli", 1},
                {"lucrite", "minecraft:gold_nugget", 3}, {"void_crop", "thaumaturge:void_seed", 1}, {"sweed", "thaumicbases:sweed_seeds", 1},
                {"glieonia", "minecraft:glowstone_dust", 2}, {"primal_shroom", "thaumicbases:primal_shroom", 1}, {"knose", "thaumicbases:fire_fragment", 1}};
        try {
            for (Object[] row : table) {
                String name = (String) row[0];
                level.setBlockAndUpdate(pos.above(), Blocks.LIGHT.defaultBlockState());
                soilFor(level, pos, name);
                dev.movingcastle.thaumicbases.block.TBCropBlock crop = (dev.movingcastle.thaumicbases.block.TBCropBlock) block(name);
                level.setBlockAndUpdate(pos, crop.defaultBlockState());
                expect(problems, level.getBlockState(pos).is(crop), name + " does not stay on its soil");
                BlockState young = level.getBlockState(pos);
                List<ItemStack> young_drops = drops(level, young, pos);
                expect(problems, count(young_drops, item(crop.seedId())) == 1 && young_drops.size() == 1, name + " young drops " + young_drops);
                int ticks = 0;
                while (!crop.isMaxAge(level.getBlockState(pos)) && ticks++ < 60000) {
                    BlockState s = level.getBlockState(pos);
                    if (s.isAir()) {
                        break;
                    }
                    s.randomTick(level, pos, level.random);
                }
                expect(problems, crop.isMaxAge(level.getBlockState(pos)), name + " did not reach its last age in " + ticks + " random ticks");
                if (name.equals("primal_shroom")) {
                    continue;   // its drops spawn orbs: tested on its own
                }
                List<ItemStack> mature = drops(level, level.getBlockState(pos), pos);
                net.minecraft.world.item.Item want = BuiltInRegistries.ITEM.get(ResourceLocation.parse((String) row[1]));
                expect(problems, count(mature, want) >= (int) row[2], name + " mature drops " + mature + ", expected " + row[1] + " x" + row[2]);
                expect(problems, count(mature, item(crop.seedId())) >= 1, name + " mature drops no seed: " + mature);
            }
        } finally {
            for (int dy = -3; dy <= 2; dy++) {
                level.setBlockAndUpdate(pos.offset(0, dy, 0), Blocks.AIR.defaultBlockState());
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Soil rules: lucrite needs the salis mundus block two below, knose a crystal block, glieonia and sweed grass or dirt, plax farmland. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_soil_rules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        try {
            level.setBlockAndUpdate(pos.above(), Blocks.LIGHT.defaultBlockState());
            BlockState farmland = Blocks.FARMLAND.defaultBlockState();
            level.setBlockAndUpdate(pos.below(), farmland);
            level.setBlockAndUpdate(pos.below(2), Blocks.STONE.defaultBlockState());
            BlockState lucrite = block("lucrite").defaultBlockState();
            expect(problems, !lucrite.canSurvive(level, pos), "lucrite survives over stone");
            level.setBlockAndUpdate(pos.below(2), block("salis_mundus_block").defaultBlockState());
            expect(problems, lucrite.canSurvive(level, pos), "lucrite does not survive over the salis mundus block");
            expect(problems, block("plax").defaultBlockState().canSurvive(level, pos), "plax does not survive on farmland");
            expect(problems, !block("glieonia").defaultBlockState().canSurvive(level, pos), "glieonia survives on farmland");
            level.setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
            expect(problems, block("glieonia").defaultBlockState().canSurvive(level, pos) && block("sweed").defaultBlockState().canSurvive(level, pos),
                    "glieonia or sweed does not survive on grass");
            expect(problems, !block("plax").defaultBlockState().canSurvive(level, pos), "plax survives on grass");
            expect(problems, !block("knose").defaultBlockState().canSurvive(level, pos), "knose survives on grass");
            for (String kind : List.of("air", "tainted", "mixed")) {
                level.setBlockAndUpdate(pos.below(), block(kind + "_crystal_block").defaultBlockState());
                expect(problems, block("knose").defaultBlockState().canSurvive(level, pos), "knose does not survive on the " + kind + " crystal block");
            }
            level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
            expect(problems, block("primal_shroom").defaultBlockState().canSurvive(level, pos), "the shroom does not survive on dirt");
        } finally {
            for (int dy = -2; dy <= 1; dy++) {
                level.setBlockAndUpdate(pos.offset(0, dy, 0), Blocks.AIR.defaultBlockState());
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Knose: the fragment follows the crystal block below. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_knose_fragments(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        try {
            for (String kind : List.of("air", "fire", "water", "earth", "order", "entropy", "mixed", "tainted")) {
                level.setBlockAndUpdate(pos.below(), block(kind + "_crystal_block").defaultBlockState());
                BlockState mature = ((dev.movingcastle.thaumicbases.block.TBCropBlock.Short) block("knose")).getStateForAge(3);
                List<ItemStack> drops = drops(level, mature, pos);
                expect(problems, count(drops, item(kind + "_fragment")) == 1 && count(drops, item("knose_sprout")) >= 1, kind + " knose drops " + drops);
            }
        } finally {
            level.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
        }
        TestSupport.done(helper, problems);
    }

    /** A mature primal shroom, broken, spawns 8 to 39 aspect orbs; a young one none. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_shroom_orbs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        var box = new net.minecraft.world.phys.AABB(pos).inflate(4);
        var shroom = (dev.movingcastle.thaumicbases.block.TBCropBlock.Short) block("primal_shroom");
        drops(level, shroom.getStateForAge(1), pos);
        expect(problems, level.getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb.class, box).isEmpty(), "a young shroom spawned orbs");
        List<ItemStack> drops = drops(level, shroom.getStateForAge(3), pos);
        var orbs = level.getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb.class, box);
        expect(problems, orbs.size() >= 8 && orbs.size() <= 39, "a mature shroom spawned " + orbs.size() + " orbs");
        expect(problems, count(drops, item("primal_shroom")) == 1, "the shroom drops " + drops);
        orbs.forEach(net.minecraft.world.entity.Entity::discard);
        TestSupport.done(helper, problems);
    }

    /** Aurelia opens under the full moon at night with the sky above, and only then; an open one scatters petals within 7 blocks. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_aurelia_moon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        long saved = level.getDayTime();
        try {
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    level.setBlock(pos.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    level.setBlock(pos.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), 2);
                }
            }
            level.setBlockAndUpdate(pos, block("aurelia").defaultBlockState());
            expect(problems, level.canSeeSky(pos.above()), "the test spot has no sky (the aurelia test needs it)");
            level.setDayTime(18000L);   // night of day 0: moon phase 0
            expect(problems, dev.movingcastle.thaumicbases.block.AureliaBlock.shouldBeOpen(level, pos), "closed at the full moon at night");
            level.setDayTime(18000L + 24000L);   // phase 1
            expect(problems, !dev.movingcastle.thaumicbases.block.AureliaBlock.shouldBeOpen(level, pos), "open at a waning moon");
            level.setDayTime(6000L);
            expect(problems, !dev.movingcastle.thaumicbases.block.AureliaBlock.shouldBeOpen(level, pos), "open by day");
            level.setDayTime(18000L);
            level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
            expect(problems, !dev.movingcastle.thaumicbases.block.AureliaBlock.shouldBeOpen(level, pos), "open with a roof over it");
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            // a random tick opens it, and scatters petals while open
            level.getBlockState(pos).randomTick(level, pos, level.random);
            expect(problems, level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.AureliaBlock.OPEN), "a random tick at the full moon does not open it");
            int placed = 0;
            for (int i = 0; i < 400; i++) {
                level.getBlockState(pos).randomTick(level, pos, level.random);
            }
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    if (level.getBlockState(pos.offset(dx, 0, dz)).is(block("aurelia_petal"))) {
                        placed++;
                        expect(problems, Math.abs(dx) <= 7 && Math.abs(dz) <= 7, "a petal at " + dx + "," + dz);
                    }
                }
            }
            expect(problems, placed > 0, "no petal was scattered");
            level.setDayTime(6000L);
            level.getBlockState(pos).randomTick(level, pos, level.random);
            expect(problems, !level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.AureliaBlock.OPEN), "a random tick by day leaves it open");
        } finally {
            level.setDayTime(saved);
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    level.setBlock(pos.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), 2);
                    level.setBlock(pos.offset(dx, -1, dz), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /** A mature sweed spreads to a side neighbour on grass. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_sweed_spreads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        var sweed = (dev.movingcastle.thaumicbases.block.TBCropBlock.Short) block("sweed");
        try {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlock(pos.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    level.setBlock(pos.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), 2);
                    level.setBlock(pos.offset(dx, 1, dz), Blocks.LIGHT.defaultBlockState(), 2);
                }
            }
            level.setBlockAndUpdate(pos, sweed.getStateForAge(3));
            for (int i = 0; i < 400; i++) {
                level.getBlockState(pos).randomTick(level, pos, level.random);
            }
            int found = 0;
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                if (level.getBlockState(pos.relative(d)).is(sweed)) {
                    found++;
                    expect(problems, level.getBlockState(pos.relative(d)).getValue(sweed.getAgeProperty()) == 0, "a spread sweed is not a seedling");
                }
            }
            expect(problems, found > 0, "the mature sweed did not spread");
            // it keeps spreading while mature: several neighbours over many ticks, and the game still schedules random ticks for it
            expect(problems, found >= 2, "the mature sweed spread at most once (" + found + " neighbours)");
            expect(problems, sweed.getStateForAge(3).isRandomlyTicking(), "a mature sweed no longer receives random ticks");
            expect(problems, !((dev.movingcastle.thaumicbases.block.TBCropBlock) block("plax")).getStateForAge(7).isRandomlyTicking(),
                    "a mature plax still receives random ticks");
            // an immature one does not
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                level.setBlockAndUpdate(pos.relative(d), Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(pos, sweed.getStateForAge(0));
            level.getBlockState(pos).randomTick(level, pos, level.random);
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                expect(problems, !level.getBlockState(pos.relative(d)).is(sweed), "a seedling spread");
            }
        } finally {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        level.setBlock(pos.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Pyrofluid: eight random ticks harden it; liquid cannot be broken and drops nothing, hardened it drops 5 to 36 blaze powder. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_pyrofluid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "basesb5b");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        try {
            level.setBlockAndUpdate(pos, TBBlocks_PYRO());
            expect(problems, drops(level, level.getBlockState(pos), pos).isEmpty(), "liquid pyrofluid drops something");
            expect(problems, level.getBlockState(pos).getDestroyProgress(player, level, pos) == 0.0F, "liquid pyrofluid can be broken");
            expect(problems, level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(), "liquid pyrofluid has collision");
            for (int i = 0; i < 8; i++) {
                expect(problems, level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.PyrofluidBlock.STAGE) == i, "stage before tick " + i);
                level.getBlockState(pos).randomTick(level, pos, level.random);
            }
            BlockState hard = level.getBlockState(pos);
            expect(problems, hard.getValue(dev.movingcastle.thaumicbases.block.PyrofluidBlock.STAGE) == 8, "not hardened after eight ticks");
            expect(problems, !hard.isRandomlyTicking(), "a hardened block still ticks");
            expect(problems, hard.getDestroyProgress(player, level, pos) > 0.0F, "hardened pyrofluid cannot be broken");
            int min = 99, max = 0;
            for (int i = 0; i < 300; i++) {
                int n = count(drops(level, hard, pos), Items.BLAZE_POWDER);
                min = Math.min(min, n);
                max = Math.max(max, n);
            }
            expect(problems, min >= 5 && max <= 36 && max - min > 10, "blaze powder drops ranged " + min + " to " + max);
            // the bucket
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("pyrofluid_bucket")));
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            var hit = new BlockHitResult(Vec3.atCenterOf(pos.below()).add(0, 0.5, 0), Direction.UP, pos.below(), false);
            item("pyrofluid_bucket").useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            expect(problems, level.getBlockState(pos).is(block("pyrofluid")), "the bucket did not place pyrofluid");
            expect(problems, player.getItemInHand(InteractionHand.MAIN_HAND).is(Items.BUCKET), "the bucket is not returned empty");
        } finally {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
        }
        TestSupport.done(helper, problems);
    }

    private static BlockState TBBlocks_PYRO() {
        return block("pyrofluid").defaultBlockState();
    }

    /** Rosehip syrup removes the harmful effects and lowers a Thaumaturge effect one level (removing it at level one). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_rosehip_syrup(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "basesb5b");
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 600, 0));
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 600, 1));
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 600, 0));
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.leclowndu93150.thaumaturge.registry.TTMobEffects.VIS_EXHAUST, 600, 2));
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.leclowndu93150.thaumaturge.registry.TTMobEffects.THAUMARHIA, 600, 0));
        ItemStack syrup = new ItemStack(item("rosehip_syrup"), 2);
        expect(problems, syrup.getMaxStackSize() == 16 && syrup.getUseDuration(player) == 32, "stack " + syrup.getMaxStackSize() + ", drink " + syrup.getUseDuration(player));
        ItemStack left = syrup.getItem().finishUsingItem(syrup, player.level(), player);
        expect(problems, !player.hasEffect(net.minecraft.world.effect.MobEffects.POISON) && !player.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS),
                "a harmful effect is still there");
        expect(problems, player.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION), "a good effect was removed");
        var vis = player.getEffect(com.leclowndu93150.thaumaturge.registry.TTMobEffects.VIS_EXHAUST);
        expect(problems, vis != null && vis.getAmplifier() == 1, "vis exhaust level " + (vis == null ? "gone" : vis.getAmplifier()));
        expect(problems, !player.hasEffect(com.leclowndu93150.thaumaturge.registry.TTMobEffects.THAUMARHIA), "thaumarhia level one is not removed");
        expect(problems, left.getCount() == 1 && player.getInventory().contains(new ItemStack(com.leclowndu93150.thaumaturge.registry.TTItems.PHIAL.get())),
                "one syrup left and a phial returned: " + left + ", inventory phial " + player.getInventory().contains(new ItemStack(com.leclowndu93150.thaumaturge.registry.TTItems.PHIAL.get())));
        TestSupport.done(helper, problems);
    }

    /** A fragment gives its pool points: 8 of the primal; mixed 2 of each; tainted 8 vitium and warp; the fragment is spent. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_fragments(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "basesb5b");
        var registry = level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY);
        var fire = registry.getHolderOrThrow(TTAspects.IGNIS);
        var vitium = registry.getHolderOrThrow(TTAspects.VITIUM);
        var aer = registry.getHolderOrThrow(TTAspects.AER);
        int before = com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(player, fire);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("fire_fragment"), 2));
        item("fire_fragment").use(level, player, InteractionHand.MAIN_HAND);
        int after = com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(player, fire);
        expect(problems, after - before >= 8, "a fire fragment gave " + (after - before));
        expect(problems, player.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 1, "the fragment was not spent");
        int aerBefore = com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(player, aer);
        dev.movingcastle.thaumicbases.item.FragmentItem.apply(player, "mixed", level.random);
        expect(problems, com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(player, aer) - aerBefore >= 2, "the mixed fragment gave no aer");
        int vBefore = com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(player, vitium);
        int tempBefore = com.leclowndu93150.thaumaturge.api.warp.WarpHelper.getWarp(player).get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY);
        dev.movingcastle.thaumicbases.item.FragmentItem.apply(player, "tainted", level.random);
        expect(problems, com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.amount(player, vitium) - vBefore >= 8, "the tainted fragment gave no vitium");
        expect(problems, com.leclowndu93150.thaumaturge.api.warp.WarpHelper.getWarp(player).get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY)
                - tempBefore >= 2, "the tainted fragment gave no warp");
        TestSupport.done(helper, problems);
    }

    /** Rainbow cactus: the lowest block drops itself, a higher one 3-10 dyes; Fluxium releases a gas block above only with flux to take. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_cactus_briar_flaxium_redlon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        try {
            // rainbow cactus
            level.setBlockAndUpdate(pos.below(), Blocks.SAND.defaultBlockState());
            level.setBlockAndUpdate(pos, block("rainbow_cactus").defaultBlockState());
            level.setBlockAndUpdate(pos.above(), block("rainbow_cactus").defaultBlockState());
            expect(problems, count(drops(level, level.getBlockState(pos), pos), item("rainbow_cactus")) == 1, "the lowest cactus does not drop itself");
            for (int i = 0; i < 50; i++) {
                List<ItemStack> up = drops(level, level.getBlockState(pos.above()), pos.above());
                int dyes = up.stream().filter(d -> d.getItem() != item("rainbow_cactus")).mapToInt(ItemStack::getCount).sum();
                expect(problems, dyes >= 3 && dyes <= 10 && count(up, item("rainbow_cactus")) == 0, "an upper cactus drops " + up);
            }
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            float health = zombie.getHealth();
            level.getBlockState(pos).entityInside(level, pos, zombie);
            expect(problems, zombie.getHealth() == health, "the rainbow cactus hurts");
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());

            // briar
            level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
            var briar = (dev.movingcastle.thaumicbases.block.BriarBlock) block("briar");
            level.setBlockAndUpdate(pos, briar.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), briar.defaultBlockState().setValue(dev.movingcastle.thaumicbases.block.BriarBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            for (int i = 0; i < 400 && level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.BriarBlock.AGE) < 7; i++) {
                level.getBlockState(pos).randomTick(level, pos, level.random);
            }
            expect(problems, level.getBlockState(pos).getValue(dev.movingcastle.thaumicbases.block.BriarBlock.AGE) == 7
                    && level.getBlockState(pos.above()).getValue(dev.movingcastle.thaumicbases.block.BriarBlock.AGE) == 7, "the briar did not grow in both halves");
            int bags = count(drops(level, level.getBlockState(pos.above()), pos.above()), item("briar_seedbag"));
            expect(problems, bags >= 1 && bags <= 4, "the mature top drops " + bags + " seed bags");
            expect(problems, count(drops(level, level.getBlockState(pos), pos), item("briar")) == 1, "the bottom does not drop the briar");
            // golems: the host takes any CropBlock at max age (CropUtils.isGrownCrop); the original's golem crop is the mature lower block
            expect(problems, com.leclowndu93150.thaumaturge.content.golem.CropUtils.isGrownCrop(level, pos), "a golem would not harvest the mature briar");
            expect(problems, !com.leclowndu93150.thaumaturge.content.golem.CropUtils.isGrownCrop(level, pos.above()), "a golem would target the briar's top half too");
            level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(dev.movingcastle.thaumicbases.block.BriarBlock.AGE, 3));
            expect(problems, !com.leclowndu93150.thaumaturge.content.golem.CropUtils.isGrownCrop(level, pos), "a golem would harvest a young briar");
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());

            // fluxium
            level.setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(pos, block("flaxium").defaultBlockState());
            com.leclowndu93150.thaumaturge.api.aura.AuraHelper.drainFlux(level, pos, 1.0E6F, false);
            expect(problems, !dev.movingcastle.thaumicbases.block.FlaxiumBlock.release(level, pos), "fluxium released a gas with no flux to take");
            com.leclowndu93150.thaumaturge.api.aura.AuraHelper.addFlux(level, pos, 5.0F);
            float flux = com.leclowndu93150.thaumaturge.api.aura.AuraHelper.getFlux(level, pos);
            expect(problems, dev.movingcastle.thaumicbases.block.FlaxiumBlock.release(level, pos)
                    && level.getBlockState(pos.above()).is(com.leclowndu93150.thaumaturge.registry.TTBlocks.FLUX_GAS.get()), "fluxium did not place the gas");
            expect(problems, com.leclowndu93150.thaumaturge.api.aura.AuraHelper.getFlux(level, pos) < flux, "fluxium took no flux");
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());

            // redlon: grows to age 7 on farmland, then puts a redstone block beside it
            level.setBlockAndUpdate(pos.below(), Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
            level.setBlockAndUpdate(pos.above(), Blocks.LIGHT.defaultBlockState());
            level.setBlockAndUpdate(pos, block("redlon_stem").defaultBlockState());
            boolean fruit = false;
            for (int i = 0; i < 40000 && !fruit; i++) {
                BlockState s = level.getBlockState(pos);
                if (!s.is(block("redlon_stem"))) {
                    break;
                }
                s.randomTick(level, pos, level.random);
                for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    fruit |= level.getBlockState(pos.relative(d)).is(Blocks.REDSTONE_BLOCK);
                }
            }
            expect(problems, fruit, "redlon grew no block of redstone");
            // the stem turns to the connected (attached) state, facing its fruit
            BlockState attached = level.getBlockState(pos);
            expect(problems, attached.is(block("redlon_stem_attached")), "the stem did not become the attached stem: " + attached);
            if (attached.is(block("redlon_stem_attached"))) {
                var facing = attached.getValue(net.minecraft.world.level.block.AttachedStemBlock.FACING);
                expect(problems, level.getBlockState(pos.relative(facing)).is(Blocks.REDSTONE_BLOCK), "the attached stem does not face the fruit");
                // it stays attached while the fruit stands, and goes back to a mature stem when the fruit is gone
                level.setBlockAndUpdate(pos.relative(facing), Blocks.AIR.defaultBlockState());
                BlockState back = level.getBlockState(pos);
                expect(problems, back.is(block("redlon_stem")) && back.getValue(dev.movingcastle.thaumicbases.block.RedlonStemBlock.AGE) == 7,
                        "the stem did not return to a mature stem when the fruit was gone: " + back);
                expect(problems, drops(level, attached, pos).stream().allMatch(s -> s.is(item("redlon_seeds"))), "the attached stem drops more than seeds");
            }
        } finally {
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                level.setBlockAndUpdate(pos.relative(d), Blocks.AIR.defaultBlockState());
            }
            for (int dy = -2; dy <= 2; dy++) {
                level.setBlockAndUpdate(pos.offset(0, dy, 0), Blocks.AIR.defaultBlockState());
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The plant research entries and recipes: the original's cells, every listed recipe exists and is gated on its entry. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b5b_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {{"basic_plants", 0, -8, 1, false, 1}, {"plax", 0, -10, 1, false, 1}, {"briar", -1, -13, 1, true, 2},
                {"aurelia", 3, -9, 1, false, 1}, {"knose", 2, -11, 1, true, 2}, {"primal_shroom", 4, -11, 2, true, 1}, {"glieonia", 5, -10, 2, true, 1},
                {"flaxium", 3, -12, 2, true, 1}, {"metalleat", -3, -9, 1, false, 1}, {"lazullia", -5, -10, 2, true, 1}, {"rainbow_cacti", -4, -11, 2, true, 1},
                {"lucrite", -2, -11, 1, true, 1}, {"redlon", -3, -12, 3, true, 1}, {"void_seed", 13, -3, 1, true, 1}, {"pyrofluid", 3, -2, 3, false, 1}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.complexity() == (int) row[3], name + " complexity " + e.complexity());
            expect(problems, e.hasMeta(ResearchEntryMeta.HIDDEN) == (boolean) row[4], name + " hidden " + e.hasMeta(ResearchEntryMeta.HIDDEN));
            var last = e.stages().get(e.stages().size() - 1);
            expect(problems, last.recipes().size() == (int) row[5], name + " lists " + last.recipes().size() + " recipes");
            for (var recipe : last.recipes()) {
                var holder = level.getRecipeManager().byKey(recipe).orElse(null);
                expect(problems, holder != null, name + " lists missing recipe " + recipe);
                if (holder != null && holder.value() instanceof ResearchGated g && g.researchGate().isPresent()) {
                    expect(problems, g.researchGate().get().entry().equals(id(name)) || name.equals("briar") || name.equals("knose"),
                            recipe + " is gated on " + g.researchGate().get().entry());
                }
            }
        }
        var knose = entries.get(id("knose"));
        expect(problems, knose != null && knose.parents().stream().anyMatch(p -> p.id().equals(id("crystal_blocks"))), "knose does not need the crystal blocks");
        var lucrite = entries.get(id("lucrite"));
        expect(problems, lucrite != null && lucrite.parents().stream().anyMatch(p -> p.id().equals(id("salis_block"))), "lucrite does not need the salis block");
        // the wash, the void seed infusion, the syrup
        expect(problems, level.getRecipeManager().byKey(id("crucible/knowledge_fragment_wash")).isPresent(), "wash missing");
        expect(problems, level.getRecipeManager().byKey(id("infusion/void_seeds")).isPresent(), "void seed infusion missing");
        expect(problems, level.getRecipeManager().byKey(id("arcane_workbench/rosehip_syrup")).isPresent(), "rosehip syrup recipe missing");
        TestSupport.done(helper, problems);
    }
}
