package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import dev.movingcastle.thaumicbases.registry.TBItems;
import dev.movingcastle.thaumicbases.tree.TBTree;
import dev.movingcastle.thaumicbases.tree.TBTreeGrowers;
import dev.movingcastle.thaumicbases.tree.TreeAura;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B6: the four trees and their wood (golden oak, peaceful, nether, ender). Blocks and numbers, fire rules, drops (the leaves loot,
 * the golden apple, shears), recipes (planks, slabs, charcoal, the four infusions), research, the tree aura (ground conversion ratios, the E2
 * mob cap, peaceful spawning, the vanilla leaf-tick fallback), the vanilla fallback trees, and with Dynamic Trees the species data, a sapling
 * that grows into a Dynamic Trees tree and the aura running from the gen feature. Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB6Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";

    private BasesB6Tests() {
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

    private static net.minecraft.world.item.Item item(String path) {
        return BuiltInRegistries.ITEM.get(id(path));
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static TagKey<Block> btag(String ns, String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    private static boolean dtLoaded() {
        return ModList.get().isLoaded("dynamictrees");
    }

    private static void clear(ServerLevel level, BlockPos centre, int radius, int height) {
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-radius, -2, -radius), centre.offset(radius, height, radius))) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 18);
            }
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(centre).inflate(radius + 4, height, radius + 4))) {
            m.discard();
        }
    }

    // ---------------------------------------------------------------- registration, numbers, tags

    /** Four of each block with its item; the original's numbers (log 2, leaves 0.2, planks 2 / 45 in 1.7.10 units = 27, slab 2 / 1.0 = 0.6); ender leaves light 11; tags. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b6_blocks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        expect(problems, TBBlocks.LOGS.size() == 4 && TBBlocks.LEAVES.size() == 4 && TBBlocks.SAPLINGS.size() == 4 && TBBlocks.PLANKS.size() == 4
                && TBBlocks.SLABS.size() == 4, "the registry does not hold four of each");
        for (TBTree t : TBTree.values()) {
            for (String name : List.of(t.log(), t.leaves(), t.sapling(), t.planks(), t.slab())) {
                expect(problems, BuiltInRegistries.BLOCK.containsKey(id(name)), "block " + name + " missing");
                expect(problems, BuiltInRegistries.ITEM.get(id(name)) instanceof BlockItem, "item " + name + " is not a block item");
            }
            Block log = block(t.log());
            Block leaves = block(t.leaves());
            Block planks = block(t.planks());
            Block slab = block(t.slab());
            expect(problems, log.defaultDestroyTime() == 2.0F && log.getExplosionResistance() == 2.0F, t.id + " log " + log.defaultDestroyTime() + "/" + log.getExplosionResistance());
            expect(problems, leaves.defaultDestroyTime() == 0.2F && leaves instanceof LeavesBlock, t.id + " leaves " + leaves.defaultDestroyTime());
            expect(problems, planks.defaultDestroyTime() == 2.0F && planks.getExplosionResistance() == 27.0F, t.id + " planks " + planks.defaultDestroyTime() + "/" + planks.getExplosionResistance());
            expect(problems, slab instanceof SlabBlock && slab.defaultDestroyTime() == 2.0F && slab.getExplosionResistance() == 0.6F, t.id + " slab numbers");
            expect(problems, block(t.sapling()) instanceof SaplingBlock, t.id + " sapling is not a sapling");
            int light = leaves.defaultBlockState().getLightEmission();
            expect(problems, light == (t == TBTree.ENDER ? 11 : 0), t.id + " leaves light " + light);
            BlockState l = leaves.defaultBlockState();
            for (var tag : List.of(btag("minecraft", "logs"), btag("minecraft", "mineable/axe"))) {
                expect(problems, log.defaultBlockState().is(tag), t.id + " log is not in " + tag.location());
            }
            expect(problems, log.defaultBlockState().is(BlockTags.LOGS_THAT_BURN) == (t == TBTree.GOLDEN_OAK || t == TBTree.PEACEFUL), t.id + " logs_that_burn");
            expect(problems, l.is(BlockTags.LEAVES) && l.is(BlockTags.MINEABLE_WITH_HOE), t.id + " leaves tags");
            expect(problems, block(t.sapling()).defaultBlockState().is(BlockTags.SAPLINGS), t.id + " sapling tag");
            expect(problems, planks.defaultBlockState().is(BlockTags.PLANKS) && planks.defaultBlockState().is(BlockTags.MINEABLE_WITH_AXE), t.id + " planks tags");
            expect(problems, slab.defaultBlockState().is(BlockTags.WOODEN_SLABS) && slab.defaultBlockState().is(BlockTags.SLABS), t.id + " slab tags");
            expect(problems, log.defaultBlockState().is(BlockTags.ENDERMAN_HOLDABLE), t.id + " log is not enderman-holdable");
            boolean ender = t == TBTree.ENDER;
            expect(problems, log.defaultBlockState().is(BlockTags.DRAGON_IMMUNE) == ender && l.is(BlockTags.DRAGON_IMMUNE) == ender
                    && planks.defaultBlockState().is(BlockTags.DRAGON_IMMUNE) == ender, t.id + " dragon_immune");
            expect(problems, !slab.defaultBlockState().is(BlockTags.DRAGON_IMMUNE), t.id + " slab is dragon-immune (the original's is not)");
        }
        TestSupport.done(helper, problems);
    }

    /** Fire rules: logs 5/5, leaves 30/60, planks 5/20; the nether wood, leaves and planks never burn and are fire sources; the slabs are inert (the original sets none). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b6_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        for (TBTree t : TBTree.values()) {
            boolean nether = t == TBTree.NETHER;
            Object[][] rows = {{t.log(), 5, 5}, {t.leaves(), 30, 60}, {t.planks(), 5, 20}};
            for (Object[] row : rows) {
                BlockState s = block((String) row[0]).defaultBlockState();
                int ignite = nether ? 0 : (int) row[1];
                int burn = nether ? 0 : (int) row[2];
                expect(problems, s.getFireSpreadSpeed(level, pos, Direction.UP) == ignite, row[0] + " ignite odds " + s.getFireSpreadSpeed(level, pos, Direction.UP));
                expect(problems, s.getFlammability(level, pos, Direction.UP) == burn, row[0] + " burn odds " + s.getFlammability(level, pos, Direction.UP));
                expect(problems, s.isFireSource(level, pos, Direction.UP) == nether, row[0] + " fire source " + s.isFireSource(level, pos, Direction.UP));
            }
            BlockState slab = block(t.slab()).defaultBlockState();
            expect(problems, slab.getFlammability(level, pos, Direction.UP) == 0 && slab.getFireSpreadSpeed(level, pos, Direction.UP) == 0, t.id + " slab is flammable");
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- loot

    private static List<ItemStack> leafDrops(ServerLevel level, BlockState state, BlockPos pos, ItemStack tool) {
        return state.getDrops(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.TOOL, tool));
    }

    /** Logs, planks, saplings and slabs drop themselves; every leaves block gives itself to shears and silk touch (the peaceful leaves too, the original's slip). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b6_drops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        ItemStack silk = new ItemStack(Items.DIAMOND_PICKAXE);
        silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        for (TBTree t : TBTree.values()) {
            for (String name : List.of(t.log(), t.planks(), t.sapling())) {
                List<ItemStack> d = leafDrops(level, block(name).defaultBlockState(), pos, new ItemStack(Items.IRON_AXE));
                expect(problems, d.size() == 1 && d.get(0).is(item(name)), name + " drops " + d);
            }
            BlockState double_ = block(t.slab()).defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
            List<ItemStack> dd = leafDrops(level, double_, pos, new ItemStack(Items.IRON_AXE));
            expect(problems, dd.size() == 1 && dd.get(0).is(item(t.slab())) && dd.get(0).getCount() == 2, t.slab() + " (double) drops " + dd);
            BlockState leaves = block(t.leaves()).defaultBlockState();
            for (ItemStack tool : List.of(new ItemStack(Items.SHEARS), silk)) {
                List<ItemStack> d = leafDrops(level, leaves, pos, tool);
                expect(problems, d.size() == 1 && d.get(0).is(item(t.leaves())), t.leaves() + " with " + tool.getItem() + " drops " + d);
            }
        }
        TestSupport.done(helper, problems);
    }

    private static int[] sample(ServerLevel level, BlockState leaves, BlockPos pos, int tries, ItemStack tool, net.minecraft.world.item.Item a,
            net.minecraft.world.item.Item b) {
        int[] counts = new int[2];
        for (int i = 0; i < tries; i++) {
            for (ItemStack s : leafDrops(level, leaves, pos, tool)) {
                if (s.is(a)) {
                    counts[0] += s.getCount();
                }
                if (b != null && s.is(b)) {
                    counts[1] += s.getCount();
                }
            }
        }
        return counts;
    }

    /**
     * The leaves loot by sampling: sapling 1 in 50 (golden oak) and 1 in 30 (the rest), with fortune 3 1 in 34 and 1 in 14; the golden oak adds a golden
     * apple at 1 in 200 and no plain apple (E1), the others no apple; sticks for all.
     */
    @GameTest(batch = "bases_", template = "empty", timeoutTicks = 400)
    public static void bases_b6_leaves_loot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        int tries = 30000;
        ItemStack fortune3 = new ItemStack(Items.DIAMOND_PICKAXE);
        fortune3.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE), 3);
        for (TBTree t : TBTree.values()) {
            BlockState leaves = block(t.leaves()).defaultBlockState();
            int base = t == TBTree.GOLDEN_OAK ? 50 : 30;
            int[] plain = sample(level, leaves, pos, tries, new ItemStack(Items.IRON_AXE), item(t.sapling()), Items.GOLDEN_APPLE);
            double expected = tries / (double) base;
            org.slf4j.LoggerFactory.getLogger("packtest").info("bases_b6_leaves_loot {}: {} saplings, {} golden apples in {} tries", t.id, plain[0], plain[1], tries);
            expect(problems, plain[0] > expected * 0.75 && plain[0] < expected * 1.25, t.id + " saplings " + plain[0] + " of " + tries + ", expected about " + (int) expected);
            if (t == TBTree.GOLDEN_OAK) {
                double apples = tries / 200.0;
                expect(problems, plain[1] > apples * 0.55 && plain[1] < apples * 1.55, "golden apples " + plain[1] + " of " + tries + ", expected about " + (int) apples);
            } else {
                expect(problems, plain[1] == 0, t.id + " leaves drop golden apples");
            }
            int[] fort = sample(level, leaves, pos, tries, fortune3, item(t.sapling()), null);
            double expectedFortune = tries / (double) (t == TBTree.GOLDEN_OAK ? 34 : 14);
            expect(problems, fort[0] > expectedFortune * 0.75 && fort[0] < expectedFortune * 1.25, t.id + " saplings with fortune 3 " + fort[0] + ", expected about " + (int) expectedFortune);
            int[] sticks = sample(level, leaves, pos, 2000, new ItemStack(Items.IRON_AXE), Items.STICK, Items.APPLE);
            expect(problems, sticks[0] > 0, t.id + " leaves drop no sticks");
            expect(problems, sticks[1] == 0, t.id + " leaves drop a plain apple (E1)");
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- recipes and research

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

    private static Holder<IAspect> aspectHolder(ServerLevel level, ResourceKey<IAspect> key) {
        return level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY).getHolderOrThrow(key);
    }

    private static ItemStack crystal(ServerLevel level, ResourceKey<IAspect> aspect) {
        ItemStack c = new ItemStack(TTItems.ESSENTIA_CRYSTAL.get());
        c.set(TTDataComponents.CRYSTAL_ASPECT.get(), new AspectInstance(aspectHolder(level, aspect), 1));
        return c;
    }

    private static ItemStack tt(String path) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, path)));
    }

    private static void infusionCase(ServerLevel level, List<String> problems, String recipe, ItemStack catalyst, List<ItemStack> components,
            ItemStack result, int instability, Object... aspects) {
        var holder = level.getRecipeManager().byKey(id(recipe)).orElse(null);
        if (holder == null || !(holder.value() instanceof InfusionJobRecipe r)) {
            problems.add("infusion " + recipe + " is missing");
            return;
        }
        InfusionInput input = new InfusionInput(catalyst, new ArrayList<>(components));
        expect(problems, r.matches(input, level), recipe + " does not match the original's components");
        expect(problems, !r.matches(new InfusionInput(new ItemStack(Items.STICK), input.components()), level), recipe + " takes any catalyst");
        List<ItemStack> short_ = new ArrayList<>(components);
        short_.remove(short_.size() - 1);
        expect(problems, !r.matches(new InfusionInput(catalyst, short_), level), recipe + " matches with a component missing");
        expect(problems, r.jobResult(input, RandomSource.create(0L), level.registryAccess()).is(result.getItem()), recipe + " result");
        expect(problems, r.jobInstability(input) == instability, recipe + " instability " + r.jobInstability(input) + ", expected " + instability);
        AspectList essentia = r.jobEssentia(input);
        int total = 0;
        for (int i = 0; i < aspects.length; i += 2) {
            @SuppressWarnings("unchecked")
            ResourceKey<IAspect> key = (ResourceKey<IAspect>) aspects[i];
            int want = (int) aspects[i + 1];
            total += want;
            expect(problems, essentia.amountOf(key, level.registryAccess()) == want, recipe + " " + key.location() + " " + essentia.amountOf(key, level.registryAccess()) + ", expected " + want);
        }
        expect(problems, essentia.totalAmount() == total, recipe + " essentia total " + essentia.totalAmount() + ", expected " + total);
    }

    /** Planks (1 log -> 4), slabs (3 planks -> 6), charcoal from every log (0.15 xp), and the four infusions with the original's components, aspects and instability. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b6_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var rm = level.getRecipeManager();
        for (TBTree t : TBTree.values()) {
            var p = rm.byKey(id(t.planks())).orElse(null);
            expect(problems, p != null && p.value().getResultItem(level.registryAccess()).is(item(t.planks()))
                    && p.value().getResultItem(level.registryAccess()).getCount() == 4 && p.value().getIngredients().size() == 1
                    && p.value().getIngredients().get(0).test(new ItemStack(item(t.log()))), t.id + " planks recipe");
            var s = rm.byKey(id(t.slab())).orElse(null);
            expect(problems, s != null && s.value().getResultItem(level.registryAccess()).is(item(t.slab()))
                    && s.value().getResultItem(level.registryAccess()).getCount() == 6 && s.value().getIngredients().size() == 3
                    && s.value().getIngredients().get(0).test(new ItemStack(item(t.planks()))), t.id + " slab recipe");
            var c = rm.byKey(id(t.log() + (t == TBTree.GOLDEN_OAK ? "_gold_nugget" : "_charcoal"))).orElse(null);
            expect(problems, c != null && c.value() instanceof net.minecraft.world.item.crafting.SmeltingRecipe sm
                    && sm.getResultItem(level.registryAccess()).is(t == TBTree.GOLDEN_OAK ? Items.GOLD_NUGGET : Items.CHARCOAL) && sm.getResultItem(level.registryAccess()).getCount() == 1 && sm.getExperience() == 0.15F
                    && sm.getIngredients().get(0).test(new ItemStack(item(t.log()))), t.id + " charcoal recipe");
        }
        gateOf(level, problems, "infusion/golden_oak_sapling");
        infusionCase(level, problems, "infusion/golden_oak_sapling", new ItemStack(Items.OAK_SAPLING),
                List.of(new ItemStack(Items.APPLE), new ItemStack(Items.APPLE), new ItemStack(Items.GOLDEN_APPLE), new ItemStack(Items.GOLDEN_APPLE)),
                new ItemStack(item("golden_oak_sapling")), 1, TTAspects.HERBA, 16, TTAspects.DESIDERIUM, 64);
        infusionCase(level, problems, "infusion/peaceful_sapling", new ItemStack(Items.BIRCH_SAPLING),
                List.of(new ItemStack(Items.SLIME_BALL), tt("salis_mundus"), new ItemStack(Items.SLIME_BALL), tt("shimmerleaf"), tt("salis_mundus"),
                        tt("lamp_fertility"), tt("salis_mundus"), tt("shimmerleaf")),
                new ItemStack(item("peaceful_sapling")), 1, TTAspects.HERBA, 16, TTAspects.VICTUS, 18);
        List<ItemStack> netherParts = List.of(tt("cinderpearl"), crystal(level, TTAspects.IGNIS), tt("cinderpearl"), tt("ethereal_bloom"), tt("cinderpearl"),
                tt("cinderpearl"), crystal(level, TTAspects.IGNIS), new ItemStack(Items.LAVA_BUCKET), crystal(level, TTAspects.IGNIS), tt("ethereal_bloom"));
        boolean additions = ModList.get().isLoaded("thaumadditions") || ModList.get().isLoaded("forbiddenmagic");
        ResourceKey<IAspect> infernum = ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumadditions", "infernum"));
        if (additions) {
            infusionCase(level, problems, "infusion/nether_sapling", tt("sapling_greatwood"), netherParts, new ItemStack(item("nether_sapling")), 2,
                    TTAspects.HERBA, 32, infernum, 32, TTAspects.DESIDERIUM, 16);
            expect(problems, level.getRecipeManager().byKey(id("infusion/nether_sapling_no_infernum")).isEmpty(), "the no-additions nether infusion loaded with Thaumic Additions");
        } else {
            infusionCase(level, problems, "infusion/nether_sapling_no_infernum", tt("sapling_greatwood"), netherParts, new ItemStack(item("nether_sapling")),
                    2, TTAspects.HERBA, 32, TTAspects.IGNIS, 32, TTAspects.DESIDERIUM, 16);
        }
        ItemStack balanced = new ItemStack(Items.NETHER_STAR);   // replaced below by a member of c:balanced_shards, if the pack has one
        var shards = BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "balanced_shards")));
        if (shards.isPresent() && shards.get().size() > 0) {
            balanced = new ItemStack(shards.get().get(0));
            ItemStack pearl = new ItemStack(Items.ENDER_PEARL);
            ItemStack nitor = tt("nitor_yellow");
            infusionCase(level, problems, "infusion/ender_sapling", tt("sapling_silverwood"),
                    List.of(balanced, pearl, balanced.copy(), nitor, pearl.copy(), pearl.copy(), tt("ethereal_bloom"), balanced.copy(), pearl.copy(), balanced.copy(), nitor.copy()),
                    new ItemStack(item("ender_sapling")), 3, TTAspects.HERBA, 64, TTAspects.ALIENIS, 24, TTAspects.VACUOS, 16, TTAspects.TENEBRAE, 8);
        } else {
            problems.add("no member of c:balanced_shards in this pack, the ender infusion cannot be matched");
        }
        TestSupport.done(helper, problems);
    }

    /** The four research entries on the original's cells, hidden, under the original's parents, listing recipes that exist. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b6_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {
                {"golden_oak", -4, -16, List.of("briar"), 1},
                {"peaceful_tree", -7, -16, List.of("golden_oak"), 1},
                {"nether_tree", -6, -15, List.of("golden_oak"), ModList.get().isLoaded("thaumadditions") ? 1 : 1},
                {"ender_tree", -6, -17, List.of("golden_oak"), 1}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.hasMeta(ResearchEntryMeta.HIDDEN), name + " is not hidden (the original's is concealed)");
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            @SuppressWarnings("unchecked")
            List<String> parents = (List<String>) row[3];
            for (String p : parents) {
                expect(problems, e.parents().stream().anyMatch(q -> q.id().equals(id(p))), name + " parents " + e.parents() + " lack " + p);
            }
            var last = e.stages().get(e.stages().size() - 1);
            int present = (int) last.recipes().stream().filter(r -> level.getRecipeManager().byKey(r).isPresent()).count();
            expect(problems, present == 1, name + " lists " + last.recipes() + " of which " + present + " exist, expected exactly one");
        }
        expect(problems, entries.get(id("golden_oak")).parents().stream().anyMatch(q -> q.id().equals(ResourceLocation.fromNamespaceAndPath(TT, "infusion"))),
                "golden_oak does not follow the host infusion entry");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the tree aura

    private static long CONVERT_SEED = 20261128L;

    /** Convertible ground under a nether and an ender tree becomes the original's blocks in the original's ratios (60/30/10 and 90/10); other ground, rooty soil and block entities stay. */
    @GameTest(batch = "bases_b6_conv", template = "empty", timeoutTicks = 400)
    public static void bases_b6_aura_conversion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RandomSource random = RandomSource.create(CONVERT_SEED);
        BlockPos ground = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos from = ground.above(4);   // a leaf 3 air blocks over the ground: within every scan depth
        int n = 4000;
        try {
            for (TreeAura.Kind kind : List.of(TreeAura.Kind.NETHER, TreeAura.Kind.ENDER)) {
                Map<Block, Integer> seen = new java.util.HashMap<>();
                for (int i = 0; i < n; i++) {
                    level.setBlock(ground, (i % 2 == 0 ? Blocks.DIRT : Blocks.GRASS_BLOCK).defaultBlockState(), 18);
                    boolean changed = TreeAura.roll(level, from, kind, random, 1.0);
                    expect(problems, changed, kind.id + " roll " + i + " did not convert dirt");
                    seen.merge(level.getBlockState(ground).getBlock(), 1, Integer::sum);
                }
                org.slf4j.LoggerFactory.getLogger("packtest").info("bases_b6_aura_conversion {}: {}", kind.id, seen);
                if (kind == TreeAura.Kind.NETHER) {
                    check(problems, seen, Blocks.NETHERRACK, n, 0.6, "nether");
                    check(problems, seen, Blocks.SOUL_SAND, n, 0.3, "nether");
                    check(problems, seen, Blocks.NETHER_QUARTZ_ORE, n, 0.1, "nether");
                } else {
                    check(problems, seen, Blocks.END_STONE, n, 0.9, "ender");
                    check(problems, seen, Blocks.OBSIDIAN, n, 0.1, "ender");
                }
                expect(problems, seen.size() == (kind == TreeAura.Kind.NETHER ? 3 : 2), kind.id + " produced " + seen.keySet());
            }
            // ground the trees leave alone: bedrock, a block entity (a chest), sand and gravel and stone convert, the ender tree leaves obsidian and end stone
            for (Block untouched : List.of(Blocks.BEDROCK, Blocks.CHEST, Blocks.NETHERRACK, Blocks.GLASS)) {
                level.setBlock(ground, untouched.defaultBlockState(), 18);
                TreeAura.roll(level, from, TreeAura.Kind.ENDER, random, 1.0);
                expect(problems, level.getBlockState(ground).is(untouched), "the ender aura changed " + untouched);
            }
            for (Block converts : List.of(Blocks.SAND, Blocks.GRAVEL, Blocks.STONE, Blocks.COBBLESTONE, Blocks.COARSE_DIRT)) {
                level.setBlock(ground, converts.defaultBlockState(), 18);
                TreeAura.roll(level, from, TreeAura.Kind.NETHER, random, 1.0);
                expect(problems, !level.getBlockState(ground).is(converts), "the nether aura left " + converts);
            }
            level.setBlock(ground, Blocks.END_STONE.defaultBlockState(), 18);
            expect(problems, !TreeAura.isConvertible(TreeAura.Kind.ENDER, Blocks.END_STONE.defaultBlockState())
                    && !TreeAura.isConvertible(TreeAura.Kind.ENDER, Blocks.OBSIDIAN.defaultBlockState()), "end stone or obsidian is convertible");
            // a tall tree: a 25-block trunk of nether logs with leaves round its top; the reach counts from the lowest tree block, so the dirt under it converts
            for (int dy = 1; dy <= 25; dy++) {
                level.setBlock(ground.above(dy), block(TBTree.NETHER.log()).defaultBlockState(), 18);
            }
            level.setBlock(ground.above(26), block(TBTree.NETHER.leaves()).defaultBlockState(), 18);
            level.setBlock(ground, Blocks.DIRT.defaultBlockState(), 18);
            expect(problems, TreeAura.canopyFloor(level, ground.above(26)).equals(ground.above(1)), "canopy floor " + TreeAura.canopyFloor(level, ground.above(26)));
            expect(problems, TreeAura.roll(level, ground.above(26), TreeAura.Kind.NETHER, random, 1.0) && !level.getBlockState(ground).is(Blocks.DIRT),
                    "the nether aura did not reach the ground from the top of a 26-block tree");
            for (int dy = 1; dy <= 26; dy++) {
                level.setBlock(ground.above(dy), Blocks.AIR.defaultBlockState(), 18);
            }
            // scan depth: ground 9 blocks under the leaf is out of the nether reach (8), 8 blocks is in it
            level.setBlock(ground, Blocks.DIRT.defaultBlockState(), 18);
            expect(problems, !TreeAura.roll(level, ground.above(9), TreeAura.Kind.NETHER, random, 1.0), "the nether aura reached 9 blocks down");
            expect(problems, TreeAura.roll(level, ground.above(8), TreeAura.Kind.NETHER, random, 1.0), "the nether aura did not reach 8 blocks down");
            level.setBlock(ground, Blocks.DIRT.defaultBlockState(), 18);
            expect(problems, !TreeAura.roll(level, ground.above(12), TreeAura.Kind.ENDER, random, 1.0), "the ender aura reached 12 blocks down");
            expect(problems, TreeAura.roll(level, ground.above(11), TreeAura.Kind.ENDER, random, 1.0), "the ender aura did not reach 11 blocks down");
        } finally {
            level.setBlock(ground, Blocks.AIR.defaultBlockState(), 18);
        }
        TestSupport.done(helper, problems);
    }

    private static void check(List<String> problems, Map<Block, Integer> seen, Block block, int n, double share, String what) {
        double got = seen.getOrDefault(block, 0) / (double) n;
        expect(problems, Math.abs(got - share) < 0.04, what + ": " + block.getName().getString() + " " + String.format("%.3f", got) + ", expected " + share);
    }

    /**
     * E2: at most 6 mobs of the spawned mob's category within 16 blocks; the spawn honours the entry's spawn rules (zombified piglins on netherrack).
     * Polled over ticks: another lane's spawn veto (Gadomancy's deny-spawns zones, lit for 16 ticks at a time in a full run) can refuse a spawn for a few
     * ticks, so each tick tries every spot until six piglins stand, then checks that further tries are refused. The cap check itself is unchanged.
     */
    @GameTest(batch = "bases_b6_cap", template = "empty", timeoutTicks = 400)
    public static void bases_b6_aura_cap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RandomSource random = RandomSource.create(7L);
        // 150 blocks above the test slot: out of range of any leftover Gadomancy pylon (its deny-spawns veto is a 3D range) that a full run leaves near the slots
        BlockPos centre = helper.absolutePos(new BlockPos(2, 151, 2));
        net.minecraft.world.Difficulty oldDifficulty = level.getServer().getWorldData().getDifficulty();
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                level.setBlock(centre.offset(dx, 0, dz), Blocks.NETHERRACK.defaultBlockState(), 18);
            }
        }
        // Monsters refuse bright spots (Monster.getWalkTargetValue reads the light level), and a full run's sky light differs from a lone run's: roof and wall the
        // platform so it is dark, and poll while the light engine settles.
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                level.setBlock(centre.offset(dx, 4, dz), Blocks.NETHERRACK.defaultBlockState(), 18);
                if (Math.abs(dx) == 5 || Math.abs(dz) == 5) {
                    for (int dy = 1; dy <= 3; dy++) {
                        level.setBlock(centre.offset(dx, dy, dz), Blocks.NETHERRACK.defaultBlockState(), 18);
                    }
                }
            }
        }
        int[] spawned = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (int dx = -3; dx <= 3; dx += 2) {
                        for (int dz = -3; dz <= 3; dz += 2) {
                            if (TreeAura.spawn(level, EntityType.ZOMBIFIED_PIGLIN, centre.offset(dx, 1, dz), random, 0)) {
                                spawned[0]++;
                            }
                        }
                    }
                    helper.assertTrue(TreeAura.mobsNear(level, centre, MobCategory.MONSTER) >= TreeAura.MOB_CAP,
                            "only " + TreeAura.mobsNear(level, centre, MobCategory.MONSTER) + " zombified piglins so far (a spawn veto may be lit)" + " [gadomancy deny at the site: " + dev.movingcastle.gadomancy.aura.effect.DenySpawnsEffect.denies(level, centre.getX(), centre.getY(), centre.getZ()) + "]");
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    try {
                        for (int dx = -3; dx <= 3; dx += 2) {
                            for (int dz = -3; dz <= 3; dz += 2) {
                                expect(problems, !TreeAura.spawn(level, EntityType.ZOMBIFIED_PIGLIN, centre.offset(dx, 1, dz), random, 0), "spawned past the cap");
                            }
                        }
                        int near = TreeAura.mobsNear(level, centre, MobCategory.MONSTER);
                        expect(problems, spawned[0] == TreeAura.MOB_CAP, "spawned " + spawned[0] + " zombified piglins, expected exactly the cap " + TreeAura.MOB_CAP);
                        expect(problems, near == TreeAura.MOB_CAP, "mobsNear " + near);
                        expect(problems, !TreeAura.spawn(level, EntityType.ZOMBIFIED_PIGLIN, centre.above(12), random, 0), "spawned in mid-air");
                        expect(problems, TreeAura.mobsNear(level, centre, MobCategory.CREATURE) == 0, "creature count");
                    } finally {
                        level.getServer().setDifficulty(oldDifficulty, true);
                        clear(level, centre, 9, 5);
                    }
                    TestSupport.done(helper, problems);
                });
    }

    /** The peaceful tree spawns a creature of the biome under its leaves, and (E2) stops at the cap. Spawn rules (light, floor) are honoured, so a refusing spot spawns nothing. */
    @GameTest(batch = "bases_b6_peace", template = "empty", timeoutTicks = 600)
    public static void bases_b6_aura_peaceful(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RandomSource random = RandomSource.create(11L);
        BlockPos centre = helper.absolutePos(new BlockPos(2, 1, 2));
        try {
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    level.setBlock(centre.offset(dx, 0, dz), Blocks.GRASS_BLOCK.defaultBlockState(), 18);
                }
            }
            boolean canSpawn = net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(EntityType.COW, level, MobSpawnType.NATURAL, centre.above(), random);
            int rolls = 6000;
            int changed = 0;
            for (int i = 0; i < rolls; i++) {
                if (TreeAura.roll(level, centre.above(4), TreeAura.Kind.PEACEFUL, random, 1.0)) {
                    changed++;
                }
            }
            int creatures = TreeAura.mobsNear(level, centre, MobCategory.CREATURE);
            org.slf4j.LoggerFactory.getLogger("packtest").info("bases_b6_aura_peaceful: cows may spawn here: {}; {} creatures after {} rolls, {} changed the world", canSpawn, creatures, rolls, changed);
            expect(problems, creatures <= TreeAura.MOB_CAP, "more than the cap of creatures: " + creatures);
            if (canSpawn) {   // when the test world refuses cow spawns (light), only the cap above is checked
                expect(problems, creatures > 0 && changed > 0, "no creature spawned in " + rolls + " rolls (3 % each) on grass in daylight");
            }
        } finally {
            clear(level, centre, 7, 4);
        }
        TestSupport.done(helper, problems);
    }

    /** The fallback without Dynamic Trees: a nether leaf block's random tick rolls 1/60 of the aura, so over many ticks the dirt under it converts. */
    @GameTest(batch = "bases_b6_leaf", template = "empty", timeoutTicks = 400)
    public static void bases_b6_leaf_fallback(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RandomSource random = RandomSource.create(3L);
        BlockPos ground = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos leaf = ground.above(3);
        try {
            for (TBTree t : List.of(TBTree.NETHER, TBTree.ENDER)) {
                level.setBlock(ground, Blocks.DIRT.defaultBlockState(), 18);
                BlockState state = block(t.leaves()).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                level.setBlock(leaf, state, 18);
                expect(problems, state.isRandomlyTicking(), t.id + " leaves do not random tick (the original's did)");
                for (int i = 0; i < 6000 && level.getBlockState(ground).is(Blocks.DIRT); i++) {
                    level.getBlockState(leaf).randomTick(level, leaf, random);
                }
                expect(problems, !level.getBlockState(ground).is(Blocks.DIRT), t.id + " leaves did not convert the ground in 6000 random ticks");
                level.setBlock(leaf, Blocks.AIR.defaultBlockState(), 18);
            }
            BlockState golden = block(TBTree.GOLDEN_OAK.leaves()).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            expect(problems, !golden.isRandomlyTicking(), "persistent golden oak leaves random tick");
        } finally {
            level.setBlock(ground, Blocks.AIR.defaultBlockState(), 18);
            level.setBlock(leaf, Blocks.AIR.defaultBlockState(), 18);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the vanilla fallback trees

    /** The configured features place our logs and leaves (the vanilla path the optional feature takes without Dynamic Trees). */
    @GameTest(batch = "bases_b6_trees", template = "empty", timeoutTicks = 400)
    public static void bases_b6_fallback_trees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        var registry = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        try {
            for (TBTree t : TBTree.values()) {
                ConfiguredFeature<?, ?> cf = registry.get(TBTreeGrowers.featureKey(t));
                if (cf == null || !(cf.config() instanceof TreeConfiguration config)) {
                    problems.add(t.id + " has no tree configured feature " + TBTreeGrowers.featureKey(t).location());
                    continue;
                }
                expect(problems, BuiltInRegistries.FEATURE.getKey(cf.feature()).equals(id("optional_tree")), t.id + " feature type " + BuiltInRegistries.FEATURE.getKey(cf.feature()));
                clear(level, origin, 8, 20);
                level.setBlock(origin.below(), Blocks.DIRT.defaultBlockState(), 18);
                RandomSource random = RandomSource.create(5L + t.ordinal());
                boolean placed = false;
                for (int i = 0; i < 20 && !placed; i++) {
                    placed = Feature.TREE.place(config, level, level.getChunkSource().getGenerator(), random, origin);
                }
                expect(problems, placed, t.id + " vanilla fallback tree did not place");
                int logs = 0;
                int leaves = 0;
                for (BlockPos p : BlockPos.betweenClosed(origin.offset(-8, 0, -8), origin.offset(8, 20, 8))) {
                    BlockState s = level.getBlockState(p);
                    logs += s.is(block(t.log())) ? 1 : 0;
                    leaves += s.is(block(t.leaves())) ? 1 : 0;
                }
                expect(problems, logs >= 5 && leaves >= 10, t.id + " fallback tree has " + logs + " logs and " + leaves + " leaves");
                if (t == TBTree.PEACEFUL) {   // E10: the heart on exactly one log, the second trunk block; a placed log has none
                    int hearts = 0;
                    for (BlockPos p : BlockPos.betweenClosed(origin.offset(-8, 0, -8), origin.offset(8, 20, 8))) {
                        BlockState s = level.getBlockState(p);
                        if (s.is(block(t.log())) && s.getValue(dev.movingcastle.thaumicbases.block.PeacefulLogBlock.HEART)) {
                            hearts++;
                            expect(problems, p.equals(origin.above()), "the heart is at " + p + ", not at the second trunk block");
                        }
                    }
                    expect(problems, hearts == 1, "the peaceful fallback tree has " + hearts + " heart logs");
                    expect(problems, !block(t.log()).defaultBlockState().getValue(dev.movingcastle.thaumicbases.block.PeacefulLogBlock.HEART), "a placed peaceful log has a heart");
                }
                expect(problems, level.getBlockState(origin).is(block(t.log())), t.id + " has no trunk at the origin");
            }
        } finally {
            clear(level, origin, 8, 20);
        }
        TestSupport.done(helper, problems);
    }

    /** Saplings: vanilla stages, a 25 % bonemeal chance as the host's, a registered grower named after the tree. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b6_saplings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        RandomSource random = RandomSource.create(1L);
        for (TBTree t : TBTree.values()) {
            SaplingBlock sap = (SaplingBlock) block(t.sapling());
            int ok = 0;
            for (int i = 0; i < 4000; i++) {
                if (sap.isBonemealSuccess(level, random, pos, sap.defaultBlockState())) {
                    ok++;
                }
            }
            expect(problems, ok > 800 && ok < 1200, t.id + " bonemeal success " + ok + " of 4000, expected about 1000");
            expect(problems, sap.defaultBlockState().hasProperty(SaplingBlock.STAGE), t.id + " sapling has no stage");
            expect(problems, TBTreeGrowers.of(t) != null, t.id + " has no grower");
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- Dynamic Trees (the pack test server loads it through the Witchery add-on)

    /** The four species, families and leaves properties load, with our branch, leaves and sapling blocks in the dynamictrees namespace and the aura feature on the three behaviour trees. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b6_dt_data(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!dtLoaded()) {
            problems.add("Dynamic Trees is not loaded in the pack test server; the DT checks cannot run");
            TestSupport.done(helper, problems);
            return;
        }
        Dt.checkData(problems);
        TestSupport.done(helper, problems);
    }

    /** A sapling grows into a Dynamic Trees tree of our family (our branch above a rooty soil, a leaf above it) that then grows taller; the nether and ender trees convert the ground under them through the gen feature. */
    @GameTest(batch = "bases_b6_grow", template = "empty", timeoutTicks = 1200)
    public static void bases_b6_dt_grow(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!dtLoaded()) {
            problems.add("Dynamic Trees is not loaded in the pack test server; the DT checks cannot run");
            TestSupport.done(helper, problems);
            return;
        }
        BlockPos o = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos origin = new BlockPos((o.getX() >> 4 << 4) + 8, o.getY(), (o.getZ() >> 4 << 4) + 8);   // the middle of the chunk: Dynamic Trees wants loaded neighbours
        ServerLevel level = helper.getLevel();
        List<long[]> forced = forceAround(level, origin);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(Dt.surroundedByTicking(level, origin.below()) && Dt.surroundedByTicking(level, origin),
                        "the chunks around " + origin + " never became entity-ticking (Dynamic Trees only grows a tree whose soil is surrounded by ticking chunks)"))
                .thenExecute(() -> {
                    try {
                        Dt.checkGrowth(level, origin, problems);
                    } finally {
                        release(level, forced);
                    }
                    TestSupport.done(helper, problems);
                });
    }

    /** Forces the 3x3 chunks around a position and returns the ones that were not forced before (as {x, z}), for {@link #release}. */
    static List<long[]> forceAround(ServerLevel level, BlockPos origin) {
        List<long[]> added = new ArrayList<>();
        int cx = origin.getX() >> 4;
        int cz = origin.getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!level.getForcedChunks().contains(net.minecraft.world.level.ChunkPos.asLong(cx + dx, cz + dz))) {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    added.add(new long[] {cx + dx, cz + dz});
                }
            }
        }
        return added;
    }

    static void release(ServerLevel level, List<long[]> added) {
        for (long[] c : added) {
            level.setChunkForced((int) c[0], (int) c[1], false);
        }
    }

    /**
     * Sable Trees felling (needs {@code sabletrees} and {@code sabletrees_dtcompat} in run/mods: PACKTEST_EXTRA_ROOTS=sabletrees,sabletrees_dtcompat;
     * without them the test reports that it was skipped and passes). What Sable Trees' Dynamic Trees compat does, read from its decompiled source: a
     * break of a branch whose radius is under 6 takes the {@code INSTANT_NOTCH} path of {@code SableTrees.onBlockBreak}, which notches the base and
     * calls {@code TreeFeller.fell}; that turns the tree into a Sable body flagged {@code sabletrees_tree} in its user data. The test grows a
     * nether tree, breaks its base with an axe as a player and expects such a body, the base notched and the branches gone from the world.
     */
    @GameTest(batch = "bases_b6_fell", template = "empty", timeoutTicks = 800)
    public static void bases_b6_sable_felling(GameTestHelper helper) {
        ModList mods = ModList.get();
        if (!dtLoaded() || !mods.isLoaded("sabletrees") || !mods.isLoaded("sabletrees_dtcompat") || !mods.isLoaded("sable")) {
            org.slf4j.LoggerFactory.getLogger("packtest").info("bases_b6_sable_felling skipped: Dynamic Trees, Sable, Sable Trees and its Dynamic Trees compat are not all in run/mods");
            helper.succeed();
            return;
        }
        SableFelling.run(helper);
    }

    /** Sable's and Dynamic Trees' types, in their own class so the test above loads without them. */
    private static final class SableFelling {
        private SableFelling() {
        }

        static void run(GameTestHelper helper) {
            ServerLevel level = helper.getLevel();
            BlockPos o = helper.absolutePos(new BlockPos(0, 2, 0));
            BlockPos origin = new BlockPos((o.getX() >> 4 << 4) + 8, o.getY(), (o.getZ() >> 4 << 4) + 8);
            BlockPos root = origin.below();
            var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
            RandomSource random = RandomSource.create(42L);
            List<String> problems = new ArrayList<>();
            int[] before = new int[1];
            List<long[]> forced = forceAround(level, origin);
            helper.startSequence()
                    .thenWaitUntil(() -> helper.assertTrue(Dt.surroundedByTicking(level, root) && Dt.surroundedByTicking(level, origin),
                            "the chunks around " + origin + " never became entity-ticking"))
                    .thenExecute(() -> {
                        Dt.clearAndPlant(level, origin, TBTree.NETHER, random);
                        for (int i = 0; i < 400; i++) {   // grow until the base is 3 thick: the compat's instant notch takes radius 1 to 5
                            BlockState rs = level.getBlockState(root);
                            if (!com.dtteam.dynamictrees.tree.TreeHelper.isRooty(rs)) {
                                break;
                            }
                            ((com.dtteam.dynamictrees.block.soil.SoilBlock) rs.getBlock()).updateTree(rs, level, root, random, false);
                            BlockState base = level.getBlockState(origin);
                            var b = com.dtteam.dynamictrees.tree.TreeHelper.getBranch(base);
                            if (i >= 12 && b != null && b.getRadius(base) >= 3) {
                                break;
                            }
                        }
                        BlockState trunk = level.getBlockState(origin);
                        var branch = com.dtteam.dynamictrees.tree.TreeHelper.getBranch(trunk);
                        expect(problems, branch != null, "no trunk before felling");
                        int radius = branch == null ? 0 : branch.getRadius(trunk);
                        int branches = 0;
                        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-10, 0, -10), origin.offset(10, 30, 10))) {
                            branches += com.dtteam.dynamictrees.tree.TreeHelper.isBranch(level.getBlockState(p)) ? 1 : 0;
                        }
                        org.slf4j.LoggerFactory.getLogger("packtest").info("bases_b6_sable_felling: nether tree with {} branches, base radius {}", branches, radius);
                        expect(problems, radius >= 1 && radius < 6, "the base radius is " + radius + ", the instant-notch path wants 1 to 5");
                        expect(problems, branches >= 4, "the tree has only " + branches + " branches");
                        for (var s : container.getAllSubLevels()) {
                            before[0]++;
                        }
                        net.minecraft.server.level.ServerPlayer player = TestSupport.player(helper, "basesb6felling");
                        player.setPos(origin.getX() + 2.5, origin.getY(), origin.getZ() + 0.5);
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
                        boolean broke = player.gameMode.destroyBlock(origin);
                        org.slf4j.LoggerFactory.getLogger("packtest").info("bases_b6_sable_felling: destroyBlock returned {}; base is now {}", broke, level.getBlockState(origin));
                    })
                    .thenIdle(10)
                    .thenExecute(() -> {
                        ResourceLocation baseId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(origin).getBlock());
                        expect(problems, baseId.getNamespace().startsWith("sabletrees"), "the base block is " + baseId + ", not a Sable Trees notch (the break was not taken over)");
                        int treeBodies = 0;
                        for (var body : container.getAllSubLevels()) {
                            var tag = body.getUserDataTag();
                            treeBodies += tag != null && tag.getBoolean("sabletrees_tree") ? 1 : 0;
                        }
                        expect(problems, treeBodies >= 1, "no Sable body flagged sabletrees_tree after the break (bodies before " + before[0] + ")");
                        int left = 0;
                        for (BlockPos p : BlockPos.betweenClosed(origin.above(), origin.offset(10, 30, 10))) {
                            left += com.dtteam.dynamictrees.tree.TreeHelper.isBranch(level.getBlockState(p)) ? 1 : 0;
                        }
                        expect(problems, left == 0, left + " branches are still standing above the notch");
                        for (var body : new ArrayList<>(container.getAllSubLevels())) {
                            if (body.getUserDataTag() != null && body.getUserDataTag().getBoolean("sabletrees_tree")) {
                                dev.ryanhcode.sable.neoforge.gametest.SableTestHelper.removeSubLevel(container, body);
                            }
                        }
                        clear(level, origin, 10, 30);
                        release(level, forced);
                        TestSupport.done(helper, problems);
                    });
        }
    }

    /** Everything that names a Dynamic Trees type: nested so the class is only loaded when the mod is (the tests above check first). */
    private static final class Dt {
        private Dt() {
        }

        static void checkData(List<String> problems) {
            for (TBTree t : TBTree.values()) {
                ResourceLocation tree = id(t.dtName());
                com.dtteam.dynamictrees.tree.species.Species species = com.dtteam.dynamictrees.tree.species.Species.REGISTRY.get(tree);
                com.dtteam.dynamictrees.tree.family.Family family = com.dtteam.dynamictrees.tree.family.Family.REGISTRY.get(tree);
                if (!species.isValid() || !family.isValid()) {
                    problems.add(t.id + ": species " + tree + " valid=" + species.isValid() + ", family valid=" + family.isValid());
                    continue;
                }
                expect(problems, species.getFamily() == family && species.isCommonSpecies(), t.id + " species is not the family's common species");
                expect(problems, family.getPrimitiveLog().map(b -> b == block(t.log())).orElse(false), t.id + " family primitive log");
                expect(problems, !family.hasStrippedBranch() && family.getStrippedBranch().isEmpty(), t.id + " family has a stripped branch (the originals have none)");
                if (t == TBTree.NETHER || t == TBTree.ENDER) {
                    expect(problems, family.getBranch().map(b -> !b.defaultBlockState().is(btag("dynamictrees", "branches_that_burn"))).orElse(false),
                            t.id + " branch is in dynamictrees:branches_that_burn");
                }
                var leaves = species.getLeavesProperties();
                expect(problems, leaves.getPrimitiveLeavesBlock().map(b -> b == block(t.leaves())).orElse(false), t.id + " primitive leaves");
                expectBlock(problems, family.getBranch().orElse(null), "dynamictrees:tb_" + t.id + "_branch");
                expect(problems, family.getBranch().map(b -> b.defaultBlockState().is(BlockTags.LOGS)).orElse(false),
                        t.id + " branch is not in minecraft:logs (Sable Trees and tools read that chain: dynamictrees:branches and branches_that_burn)");
                expectBlock(problems, leaves.getDynamicLeavesBlock().orElse(null), "dynamictrees:tb_" + t.id + "_leaves");
                expect(problems, leaves.getDynamicLeavesBlock().map(b -> b.defaultBlockState().getLightEmission()).orElse(-1) == (t == TBTree.ENDER ? 11 : 0),
                        t.id + " dynamic leaves light " + leaves.getDynamicLeavesBlock().map(b -> b.defaultBlockState().getLightEmission()).orElse(-1));
                expectBlock(problems, species.getSapling().orElse(null), "dynamictrees:tb_" + t.id + "_sapling");
                expect(problems, species.getSeed().isPresent() && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("dynamictrees:tb_" + t.id + "_seed")),
                        t.id + " has no seed item");
                var features = species.getGenFeatures();
                if (t.aura == null) {
                    expect(problems, features.isEmpty(), t.id + " has gen features " + features.size());
                } else {
                    boolean found = false;
                    for (var f : features) {
                        if (f.getGenFeature().getRegistryName().equals(id("tree_aura"))) {
                            found = f.get(dev.movingcastle.thaumicbases.compat.dynamictrees.TreeAuraGenFeature.KIND).equals(t.aura.id);
                        }
                    }
                    expect(problems, found, t.id + " lacks the tree_aura feature of kind " + t.aura.id);
                }
                expect(problems, family.getPrimaryThickness() >= 1, t.id + " primary thickness");
            }
            expect(problems, com.dtteam.dynamictrees.systems.genfeature.GenFeature.REGISTRY.get(id("tree_aura")).isValid(), "the tree_aura gen feature is not registered");
        }

        private static void expectBlock(List<String> problems, Block block, String id) {
            if (block == null) {
                problems.add("no generated block, expected " + id);
                return;
            }
            expect(problems, BuiltInRegistries.BLOCK.getKey(block).toString().equals(id), "generated block is " + BuiltInRegistries.BLOCK.getKey(block) + ", expected " + id);
        }

        /** Clears the area, lays a 3x3 dirt floor four deep and plants the tree's sapling, grown by its grower; returns whether it grew. */
        static boolean clearAndPlant(ServerLevel level, BlockPos origin, TBTree t, RandomSource random) {
            clear(level, origin, 10, 30);
            BlockPos root = origin.below();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 1; dy <= 4; dy++) {
                        level.setBlock(root.offset(dx, 1 - dy, dz), Blocks.DIRT.defaultBlockState(), 18);
                    }
                }
            }
            BlockState sapling = block(t.sapling()).defaultBlockState();
            level.setBlock(origin, sapling, 18);
            return TBTreeGrowers.of(t).growTree(level, level.getChunkSource().getGenerator(), origin, sapling, random);
        }

        /** What Dynamic Trees' ChunkTreeHelper.isSurroundedByLoadedChunks asks: every surround offset of the position is entity-ticking. */
        static boolean surroundedByTicking(ServerLevel level, BlockPos pos) {
            for (com.dtteam.dynamictrees.utility.CoordUtils.Surround s : com.dtteam.dynamictrees.utility.CoordUtils.Surround.values()) {
                if (!level.isPositionEntityTicking(pos.offset(s.getOffset()))) {
                    return false;
                }
            }
            return true;
        }

        static void checkGrowth(ServerLevel level, BlockPos origin, List<String> problems) {
            for (TBTree t : TBTree.values()) {
                BlockPos root = origin.below();
                RandomSource random = RandomSource.create(99L + t.ordinal());
                boolean grew = clearAndPlant(level, origin, t, random);
                expect(problems, grew, t.id + ": the sapling did not grow");
                BlockState trunk = level.getBlockState(origin);
                var branch = com.dtteam.dynamictrees.tree.TreeHelper.getBranch(trunk);
                if (t == TBTree.NETHER) {
                    expect(problems, trunk.getFlammability(level, origin, Direction.UP) == 0, "the nether branch is flammable: " + trunk.getFlammability(level, origin, Direction.UP));
                }
                expect(problems, branch != null && branch.getFamily() == com.dtteam.dynamictrees.tree.family.Family.REGISTRY.get(id(t.dtName())),
                        t.id + ": the trunk block is " + trunk + ", not our branch");
                expect(problems, com.dtteam.dynamictrees.tree.TreeHelper.isRooty(level.getBlockState(root)), t.id + ": no rooty soil under the trunk");
                expect(problems, com.dtteam.dynamictrees.tree.TreeHelper.isLeaves(level.getBlockState(origin.above()))
                        && BuiltInRegistries.BLOCK.getKey(level.getBlockState(origin.above()).getBlock()).getPath().equals("tb_" + t.id + "_leaves"),
                        t.id + ": the block above the trunk is " + level.getBlockState(origin.above()));
                for (int i = 0; i < 600; i++) {
                    BlockState rs = level.getBlockState(root);
                    if (!com.dtteam.dynamictrees.tree.TreeHelper.isRooty(rs)) {
                        break;
                    }
                    ((com.dtteam.dynamictrees.block.soil.SoilBlock) rs.getBlock()).updateTree(rs, level, root, random, false);
                }
                int branches = 0;
                int top = 0;
                int ourLeaves = 0;
                for (BlockPos p : BlockPos.betweenClosed(origin.offset(-10, 0, -10), origin.offset(10, 30, 10))) {
                    BlockState s = level.getBlockState(p);
                    if (com.dtteam.dynamictrees.tree.TreeHelper.isBranch(s)) {
                        branches++;
                        top = Math.max(top, p.getY() - origin.getY());
                    }
                    if (com.dtteam.dynamictrees.tree.TreeHelper.isLeaves(s)) {
                        ourLeaves++;
                    }
                }
                org.slf4j.LoggerFactory.getLogger("packtest").info("bases_b6_dt_grow {}: {} branches, height {}, {} leaves after 600 updates", t.id, branches, top, ourLeaves);
                expect(problems, branches >= 4 && top >= 3 && ourLeaves >= 4, t.id + ": after 600 updates the tree has " + branches + " branches, height " + top + ", " + ourLeaves + " leaves");
                expect(problems, com.dtteam.dynamictrees.tree.TreeHelper.isRooty(level.getBlockState(root)), t.id + ": the tree's own soil was converted or lost");
                if (t.aura != null && t.aura != TreeAura.Kind.PEACEFUL) {
                    boolean converted = false;
                    for (int dy = 1; dy <= 4 && !converted; dy++) {
                        converted = TreeAura.isConverted(t.aura, level.getBlockState(root.below(dy)));
                    }
                    expect(problems, converted, t.id + ": the gen feature converted nothing under the tree in 600 updates");
                }
                clear(level, origin, 10, 30);
            }
        }
    }
}
