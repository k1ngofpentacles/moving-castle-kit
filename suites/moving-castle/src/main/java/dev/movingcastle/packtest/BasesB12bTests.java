package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.essentia.smeltery.BlockEntitySmelter;
import com.leclowndu93150.thaumaturge.content.essentia.smeltery.BlockSmelter;
import com.leclowndu93150.thaumaturge.content.essentia.smeltery.SmelterDataMaps;
import com.leclowndu93150.thaumaturge.content.essentia.smeltery.SmelterStats;
import dev.movingcastle.thaumicbases.block.entity.AlumentumFurnaceBlockEntity;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionRecipe;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionStabilitySurvey;
import dev.movingcastle.thaumicbases.registry.TBItems;
import dev.movingcastle.thaumicbases.revolver.BulletTrace;
import dev.movingcastle.thaumicbases.revolver.RevolverUpgrade;
import dev.movingcastle.thaumicbases.revolver.RevolverUpgradeRecipe;
import dev.movingcastle.thaumicbases.revolver.Revolvers;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B12b part 1: the Alumentum Alchemical Furnace. The block entity is a host smelter, the data map entry is the basic (15, 0.8), the hand-off
 * interval is 6 with alumentum fuel and 15 without (read from the host's private {@code handOverInterval()} by reflection, with the mixin applied; the
 * host's own basic smelter stays at 15 and 12), recipe and research. Batch {@code bases_b12b_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB12bTests {
    private static final String NS = "thaumicbases";

    private BasesB12bTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static int interval(BlockEntitySmelter smelter, boolean alumentum) throws ReflectiveOperationException {
        Field boost = BlockEntitySmelter.class.getDeclaredField("speedBoost");
        boost.setAccessible(true);
        boost.setBoolean(smelter, alumentum);
        Method m = BlockEntitySmelter.class.getDeclaredMethod("handOverInterval");
        m.setAccessible(true);
        return (Integer) m.invoke(smelter);
    }

    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_furnace_rate(GameTestHelper helper) throws ReflectiveOperationException {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Block block = TBBlocks.ALUMENTUM_FURNACE.get();
        BlockPos pos = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos hostPos = helper.absolutePos(new BlockPos(2, 1, 0));
        level.setBlock(pos, block.defaultBlockState(), 3);
        level.setBlock(hostPos, BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "smelter_basic")).defaultBlockState(), 3);
        expect(problems, block instanceof BlockSmelter, "the furnace block is not a host BlockSmelter");
        BlockEntity be = level.getBlockEntity(pos);
        expect(problems, be instanceof BlockEntitySmelter && be instanceof AlumentumFurnaceBlockEntity, "the block entity is " + be + ", not our host-smelter subclass");

        SmelterStats stats = block.builtInRegistryHolder().getData(SmelterDataMaps.SMELTER_STATS);
        expect(problems, stats != null && stats.smeltInterval() == 15 && Math.abs(stats.efficiency() - 0.8F) < 1e-6F, "data map entry is " + stats + ", expected (15, 0.8)");

        if (be instanceof BlockEntitySmelter smelter) {
            int plain = interval(smelter, false);
            int boosted = interval(smelter, true);
            expect(problems, plain == 15, "hand-off interval without alumentum is " + plain + ", expected 15");
            expect(problems, boosted == 6, "hand-off interval on alumentum is " + boosted + ", expected 6");
        }
        // negative case: the host's own basic smelter is untouched by the mixin (alumentum 12, none 15)
        if (level.getBlockEntity(hostPos) instanceof BlockEntitySmelter host) {
            expect(problems, !(host instanceof AlumentumFurnaceBlockEntity), "the host smelter became our block entity");
            int plain = interval(host, false);
            int boosted = interval(host, true);
            expect(problems, plain == 15 && boosted == 12, "host smelter intervals are " + plain + " / " + boosted + ", expected 15 / 12");
        } else {
            problems.add("no host smelter block entity to compare with");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_furnace_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var holder = level.getRecipeManager().byKey(id("arcane_workbench/alumentum_alchemical_furnace")).orElse(null);
        if (holder == null) {
            problems.add("recipe alumentum_alchemical_furnace is missing");
        } else {
            expect(problems, holder.value().getResultItem(level.registryAccess()).is(BuiltInRegistries.ITEM.get(id("alumentum_alchemical_furnace"))), "recipe makes the wrong item");
            expect(problems, holder.value() instanceof ResearchGated g && g.researchGate().map(ResearchGate::entry).filter(id("advanced_alchemical_furnace")::equals).isPresent(),
                    "recipe is not gated on advanced_alchemical_furnace");
            expect(problems, holder.value().getIngredients().stream().filter(i -> !i.isEmpty()).count() == 8, "recipe does not have 8 ingredients (4 ingots, smelter, 3 bellows)");
        }
        IResearchEntry e = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY).get(id("advanced_alchemical_furnace"));
        if (e == null) {
            problems.add("research entry advanced_alchemical_furnace is missing");
        } else {
            for (String parent : new String[] {"metallurgy", "essentia_smelter", "bellows"}) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath("thaumaturge", parent))), "parent " + parent + " missing");
            }
            expect(problems, e.stages().size() == 2 && e.stages().get(1).recipes().size() == 1, "the recipe page does not list the recipe");
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- part 2: the Void Block (Q5 A) and Poisoned (Q6 A)

    private static ItemStack stack(String path) {
        return new ItemStack(BuiltInRegistries.ITEM.get(id(path)));
    }

    /** The void block counts as a host stabiliser, resists a blast (bedrock's value), and a TNT-sized explosion leaves it standing; the host's metal_void is not ours. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_void_block(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Block block = TBBlocks.VOID_BLOCK.get();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        expect(problems, InfusionStabilitySurvey.isStabiliser(level, pos), "the void block is not counted as a stabiliser by the host's check");
        expect(problems, block.defaultBlockState().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("thaumaturge", "infusion_stabilisers"))),
                "the void block is not in thaumaturge:infusion_stabilisers");
        expect(problems, block.getExplosionResistance() == 3600000.0F, "explosion resistance " + block.getExplosionResistance());
        expect(problems, block.defaultBlockState().getDestroySpeed(level, pos) == 5.0F, "hardness " + block.defaultBlockState().getDestroySpeed(level, pos));
        expect(problems, block.defaultBlockState().requiresCorrectToolForDrops(), "the void block drops without a tool");
        expect(problems, block.defaultBlockState().is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE) && block.defaultBlockState().is(net.minecraft.tags.BlockTags.NEEDS_DIAMOND_TOOL),
                "the void block is not pickaxe / diamond tier");
        expect(problems, !block.defaultBlockState().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "storage_blocks/void_metal"))),
                "the void block is in c:storage_blocks/void_metal (the host's recipe must stay the only 3x3)");
        expect(problems, !(block instanceof net.minecraft.world.level.block.EntityBlock), "the void block has a block entity");
        // an explosion does not break it; a stone block beside it does (the baseline: the blast is strong enough to break something)
        BlockPos stone = pos.east(2);
        level.setBlockAndUpdate(stone, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
        level.explode(null, pos.getX() + 1.0, pos.getY() + 0.5, pos.getZ() + 0.5, 4.0F, Level.ExplosionInteraction.TNT);
        expect(problems, level.getBlockState(stone).isAir(), "baseline: the explosion did not break the dirt beside the block");
        expect(problems, level.getBlockState(pos).is(block), "the explosion broke the void block");
        TestSupport.done(helper, problems);
    }

    /** Both swaps resolve (one host metal_void <-> one void block), and the void anvil's five components take a void block and not the host's block. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_void_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ItemStack host = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "metal_void")));
        ItemStack ours = stack("void_block");
        expect(problems, !host.isEmpty() && !ours.isEmpty(), "metal_void or void_block item is missing");
        var toOurs = level.getRecipeManager().byKey(id("void_block")).orElse(null);
        var toHost = level.getRecipeManager().byKey(id("metal_void_from_void_block")).orElse(null);
        if (toOurs == null || toHost == null) {
            problems.add("a swap recipe is missing: " + toOurs + " / " + toHost);
        } else {
            expect(problems, toOurs.value().getResultItem(level.registryAccess()).is(ours.getItem()) && toOurs.value().getResultItem(level.registryAccess()).getCount() == 1, "metal_void -> void_block gives the wrong result");
            expect(problems, toHost.value().getResultItem(level.registryAccess()).is(host.getItem()) && toHost.value().getResultItem(level.registryAccess()).getCount() == 1, "void_block -> metal_void gives the wrong result");
            expect(problems, toOurs.value().getIngredients().size() == 1 && toOurs.value().getIngredients().get(0).test(host) && !toOurs.value().getIngredients().get(0).test(ours), "metal_void -> void_block takes the wrong ingredient");
            expect(problems, toHost.value().getIngredients().size() == 1 && toHost.value().getIngredients().get(0).test(ours) && !toHost.value().getIngredients().get(0).test(host), "void_block -> metal_void takes the wrong ingredient");
        }
        var anvil = level.getRecipeManager().byKey(id("infusion/void_anvil")).orElse(null);
        if (anvil == null || !(anvil.value() instanceof InfusionRecipe r)) {
            problems.add("the void anvil recipe is missing");
        } else {
            expect(problems, r.components().size() == 5, "the void anvil has " + r.components().size() + " components");
            for (Ingredient i : r.components()) {
                expect(problems, i.test(ours) && !i.test(host), "a void anvil component does not take exactly the void block");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Poisoned: max 3, instability 1, conflicts both ways with primal, tainted, knowledge (and no one else), a hit gives Poison amplifier 1 for 200 ticks at every level. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_poisoned(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RevolverUpgrade p = RevolverUpgrade.POISONED;
        expect(problems, p.maxLevel == 3 && p.instabilityPerLevel == 1, "poisoned max " + p.maxLevel + " instability " + p.instabilityPerLevel);
        expect(problems, RevolverUpgrade.byId("poisoned") == p && p.id.equals("poisoned"), "byId(poisoned)");
        int conflicting = 0;
        for (RevolverUpgrade other : RevolverUpgrade.values()) {
            boolean want = other == RevolverUpgrade.PRIMAL || other == RevolverUpgrade.TAINTED || other == RevolverUpgrade.KNOWLEDGE;
            expect(problems, p.conflictsWith(other) == want && other.conflictsWith(p) == want, "poisoned x " + other + " conflict " + p.conflictsWith(other) + "/" + other.conflictsWith(p) + " (want " + want + ")");
            conflicting += p.conflictsWith(other) ? 1 : 0;
        }
        expect(problems, conflicting == 3, "poisoned conflicts with " + conflicting + " upgrades");
        ServerPlayer player = TestSupport.player(helper, "b12p");
        for (int lvl = 1; lvl <= 3; lvl++) {
            LivingEntity pig = EntityType.PIG.create(level);
            pig.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1.0, 1.5)));
            level.addFreshEntity(pig);
            Map<RevolverUpgrade, Integer> ups = new EnumMap<>(RevolverUpgrade.class);
            expect(problems, !pig.hasEffect(MobEffects.POISON), "baseline: a fresh pig is already poisoned");
            BulletTrace.afterHit(level, player, ups, pig);
            expect(problems, !pig.hasEffect(MobEffects.POISON), "poison without the upgrade");
            ups.put(p, lvl);
            BulletTrace.afterHit(level, player, ups, pig);
            var effect = pig.getEffect(MobEffects.POISON);
            expect(problems, effect != null && effect.getAmplifier() == 1 && effect.getDuration() == 200, "level " + lvl + " poison: " + effect);
        }
        TestSupport.done(helper, problems);
    }

    /** The upgrade infusion resolves: type, research gate, ingredients, aspects and instability; it matches a bare revolver and refuses one with Primal. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_poisoned_recipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var holder = level.getRecipeManager().byKey(id("revolver_upgrade/poisoned")).orElse(null);
        if (holder == null || !(holder.value() instanceof RevolverUpgradeRecipe recipe)) {
            problems.add("revolver_upgrade/poisoned is missing or of another class: " + holder);
            TestSupport.done(helper, problems);
            return;
        }
        expect(problems, recipe.upgrade() == RevolverUpgrade.POISONED, "upgrades " + recipe.upgrade());
        expect(problems, recipe.researchGate().isPresent() && recipe.researchGate().get().entry().equals(id("revolver_poisoned")), "gate " + recipe.researchGate());
        expect(problems, level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY).get(id("revolver_poisoned")) != null, "research entry revolver_poisoned is missing");
        expect(problems, recipe.aspects().amountOf(Aspects.resolve(level, TTAspects.MORTUUS)) == 16 && recipe.aspects().amountOf(Aspects.resolve(level, TTAspects.VITIUM)) == 8,
                "aspects " + recipe.aspects());
        List<ItemStack> comps = new ArrayList<>(List.of(new ItemStack(net.minecraft.world.item.Items.SPIDER_EYE, 1), new ItemStack(net.minecraft.world.item.Items.SPIDER_EYE, 1),
                new ItemStack(net.minecraft.world.item.Items.FERMENTED_SPIDER_EYE, 1), new ItemStack(net.minecraft.world.item.Items.FERMENTED_SPIDER_EYE, 1),
                new ItemStack(net.minecraft.world.item.Items.POISONOUS_POTATO, 1)));
        ItemStack gun = new ItemStack(TBItems.REVOLVER.get());
        expect(problems, recipe.matches(new InfusionInput(gun, new ArrayList<>(comps)), level), "does not match a bare revolver");
        comps.remove(4);
        expect(problems, !recipe.matches(new InfusionInput(gun, new ArrayList<>(comps)), level), "matches without the poisonous potato");
        ItemStack primal = new ItemStack(TBItems.REVOLVER.get());
        Revolvers.setLevel(primal, RevolverUpgrade.PRIMAL, 1);
        comps.add(new ItemStack(net.minecraft.world.item.Items.POISONOUS_POTATO, 1));
        expect(problems, !recipe.matches(new InfusionInput(primal, new ArrayList<>(comps)), level), "matches a revolver with Primal");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- part 3: Concentrated Taint, taint_minor, taint_progress

    private static ItemStack flask() {
        return new ItemStack(TBItems.CONCENTRATED_TAINT.get());
    }

    private static boolean tainted(ServerLevel level, BlockPos p) {
        return level.getNoiseBiome(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2).is(com.leclowndu93150.thaumaturge.data.worldgen.biome.TTBiomes.TAINTED_LANDS);   // the stored quart, not the fuzzed BiomeManager lookup
    }

    /** Block use: one flask consumed, biome columns and fibres only inside the 16x16 square at +0..15 from the clicked block, fibres only over solid ground. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_taint_block(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b12t1");
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1));
        int y = origin.getY();
        // stone floor under the square and a margin of 2 on the west and north sides, air above
        for (int x = -6; x < 22; x++) {
            for (int z = -6; z < 22; z++) {
                BlockPos floor = new BlockPos(origin.getX() + x, y - 1, origin.getZ() + z);
                level.setBlock(floor, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                for (int dy = 0; dy <= 2; dy++) {
                    level.setBlock(floor.above(1 + dy), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        level.setBlock(origin.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
        // the margin must start untainted (baseline) or the "outside" check proves nothing
        for (int i : new int[] {-5, 20}) {
            expect(problems, !tainted(level, origin.offset(i, 0, 3)) && !tainted(level, origin.offset(3, 0, i)), "baseline: the margin is already tainted lands at " + i);
        }
        ItemStack stack = new ItemStack(TBItems.CONCENTRATED_TAINT.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(origin.below()), net.minecraft.core.Direction.UP, origin.below(), false);
        var result = stack.useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        expect(problems, result.consumesAction(), "useOn did not report success: " + result);
        expect(problems, stack.isEmpty(), "the flask was not consumed (count " + stack.getCount() + ")");

        int fibres = 0;
        int fibreOutside = 0;
        int taintedInside = 0;
        for (int x = -6; x < 22; x++) {
            for (int z = -6; z < 22; z++) {
                boolean inside = x >= 0 && x < 16 && z >= 0 && z < 16;
                for (int dy = -1; dy <= 2; dy++) {
                    BlockPos p = origin.offset(x, dy, z);
                    if (level.getBlockState(p).is(com.leclowndu93150.thaumaturge.registry.TTBlocks.TAINT_FIBRE.get())) {
                        fibres++;
                        fibreOutside += inside ? 0 : 1;
                        // never on air-supported spots: the block below must be solid
                        expect(problems, level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP) || level.getBlockState(p.below()).is(com.leclowndu93150.thaumaturge.registry.TTBlocks.TAINT_FIBRE.get()),
                                "a fibre at " + p + " sits on a non-solid block");
                    }
                }
                if (inside && tainted(level, origin.offset(x, 0, z))) {
                    taintedInside++;
                }
                if (x < -3 || x >= 19 || z < -3 || z >= 19) {   // biomes are stored per 4x4 columns, so up to 3 blocks beyond the square may follow
                    expect(problems, !tainted(level, origin.offset(x, 0, z)), "tainted lands outside the square at offset " + x + "," + z);
                }
            }
        }
        expect(problems, fibres > 0, "no taint fibre was placed (baseline: 100 tries on flat stone must place some)");
        expect(problems, fibreOutside == 0, fibreOutside + " fibres outside the positive 16x16 square");
        expect(problems, taintedInside > 0, "no column inside the square became tainted lands");
        LOGGER_INFO(fibres, taintedInside);
        TestSupport.done(helper, problems);
    }

    private static void LOGGER_INFO(int fibres, int tainted) {
        com.mojang.logging.LogUtils.getLogger().info("Pack test: taint flask: {} fibres, {} tainted columns sampled", fibres, tainted);
    }

    /** On a host aura node the flask only turns the node TAINTED (no spread). */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_taint_node(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos nodePos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(nodePos, com.leclowndu93150.thaumaturge.registry.TTBlocks.NODE.get().defaultBlockState(), 3);
        var node = (com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode) level.getBlockEntity(nodePos);
        if (node == null) {
            problems.add("no node block entity");
            TestSupport.done(helper, problems);
            return;
        }
        node.setNodeType(com.leclowndu93150.thaumaturge.api.nodes.NodeType.NORMAL);
        expect(problems, node.getNodeType() == com.leclowndu93150.thaumaturge.api.nodes.NodeType.NORMAL, "baseline: node is not NORMAL");
        BlockPos floor = nodePos.east(3);
        level.setBlock(floor.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
        dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.spread(level, nodePos, level.random);
        expect(problems, node.getNodeType() == com.leclowndu93150.thaumaturge.api.nodes.NodeType.TAINTED, "node is " + node.getNodeType() + ", not TAINTED");
        expect(problems, !level.getBlockState(floor).is(com.leclowndu93150.thaumaturge.registry.TTBlocks.TAINT_FIBRE.get()), "a node click also spread fibres");
        TestSupport.done(helper, problems);
    }

    /** Mob use: Flux Taint 200 ticks amplifier 1; a player drops worn armour with a 1200 tick pickup delay and gets Blindness and Night Vision; taint mobs are refused. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_taint_mob(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer user = TestSupport.player(helper, "b12t2");
        LivingEntity pig = EntityType.PIG.create(level);
        pig.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1.0, 1.5)));
        level.addFreshEntity(pig);
        expect(problems, !pig.hasEffect(com.leclowndu93150.thaumaturge.registry.TTMobEffects.FLUX_TAINT), "baseline: the pig already has Flux Taint");
        ItemStack stack = flask();
        user.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        var result = stack.getItem().interactLivingEntity(stack, user, pig, net.minecraft.world.InteractionHand.MAIN_HAND);
        expect(problems, result.consumesAction(), "interaction refused on a pig: " + result);
        var fx = pig.getEffect(com.leclowndu93150.thaumaturge.registry.TTMobEffects.FLUX_TAINT);
        expect(problems, fx != null && fx.getAmplifier() == 1 && fx.getDuration() == 200, "pig effect " + fx);
        expect(problems, stack.isEmpty(), "the flask was not consumed (" + stack.getCount() + ")");
        // a taint mob is refused (a mob type of the host's tainted tag, or one carrying the taint trait)
        var tag = BuiltInRegistries.ENTITY_TYPE.getTag(com.leclowndu93150.thaumaturge.api.entity.ThaumaturgeEntityTypeTags.TAINTED);
        EntityType<?> taintType = tag.flatMap(t -> t.stream().findFirst()).map(h -> h.value()).orElse(null);
        if (taintType == null) {
            problems.add("the host's thaumaturge:tainted entity tag is empty: nothing to test the refusal on");
        } else if (taintType.create(level) instanceof LivingEntity taintMob) {
            expect(problems, dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.isTaintMob(taintMob), "a mob of the tainted tag is not treated as a taint mob");
            ItemStack second = flask();
            expect(problems, !second.getItem().interactLivingEntity(second, user, taintMob, net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction() && second.getCount() == 1,
                    "a taint mob was accepted or the flask consumed");
        }
        // a player victim
        ServerPlayer victim = TestSupport.player(helper, "b12t3");
        victim.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        victim.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new ItemStack(net.minecraft.world.item.Items.IRON_BOOTS));
        victim.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1.0, 1.5)));
        ItemStack third = flask();
        third.getItem().interactLivingEntity(third, user, victim, net.minecraft.world.InteractionHand.MAIN_HAND);
        expect(problems, victim.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty() && victim.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET).isEmpty(), "armour still worn");
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(victim.blockPosition()).inflate(3.0),
                e -> e.getItem().getItem() instanceof net.minecraft.world.item.ArmorItem);
        expect(problems, drops.size() == 2, "dropped armour pieces: " + drops.size());
        for (var d : drops) {
            expect(problems, d.hasPickUpDelay(), "a dropped piece has no pickup delay");
        }
        expect(problems, victim.hasEffect(MobEffects.BLINDNESS) && victim.hasEffect(MobEffects.NIGHT_VISION), "victim lacks Blindness or Night Vision");
        expect(problems, victim.hasEffect(com.leclowndu93150.thaumaturge.registry.TTMobEffects.FLUX_TAINT), "victim lacks Flux Taint");
        TestSupport.done(helper, problems);
    }

    /** Drinking needs the research: refused without it, starts with it (32 ticks, drink animation). */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_taint_gate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b12t4");
        ItemStack stack = flask();
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        expect(problems, stack.getUseAnimation() == net.minecraft.world.item.UseAnim.DRINK && stack.getUseDuration(player) == 32, "animation or duration wrong");
        expect(problems, stack.getMaxStackSize() == 1, "stack size " + stack.getMaxStackSize());
        var refused = stack.getItem().use(level, player, net.minecraft.world.InteractionHand.MAIN_HAND);
        expect(problems, !refused.getResult().consumesAction() && !player.isUsingItem(), "drinking started without the research: " + refused.getResult());
        com.leclowndu93150.thaumaturge.content.research.ResearchManager.complete(player, id("taint_minor"));
        expect(problems, com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess.of(player).hasCompleted(id("taint_minor")), "baseline: the research did not complete");
        var started = stack.getItem().use(level, player, net.minecraft.world.InteractionHand.MAIN_HAND);
        expect(problems, started.getResult().consumesAction() && player.isUsingItem(), "drinking did not start with the research: " + started.getResult());
        TestSupport.done(helper, problems);
    }

    private static int warp(ServerPlayer p, com.leclowndu93150.thaumaturge.api.warp.WarpType t) {
        return com.leclowndu93150.thaumaturge.api.warp.WarpHelper.getWarp(p).get(t);
    }

    /** Full health in the overworld above minY+6: 1 HP, the five effects, 6 permanent warp, the message, no marker, a phial back. Below max health it kills. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_taint_drink(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = TestSupport.player(helper, "b12t5");
        p.setPos(p.getX(), level.getMinBuildHeight() + 20, p.getZ());
        p.setHealth(p.getMaxHealth());
        int before = warp(p, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT);
        ItemStack stack = flask();
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        ItemStack rest = stack.getItem().finishUsingItem(stack, level, p);
        expect(problems, p.getHealth() == 1.0F, "health " + p.getHealth());
        expect(problems, hasEffect(p, MobEffects.BLINDNESS, 600, 0) && hasEffect(p, MobEffects.NIGHT_VISION, 600, 0) && hasEffect(p, MobEffects.MOVEMENT_SLOWDOWN, 600, 4)
                && hasEffect(p, MobEffects.WEAKNESS, 600, 4) && hasEffect(p, MobEffects.CONFUSION, 100, 0), "effects are not 600/600/600 amp4/600 amp4/100");
        expect(problems, warp(p, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT) == before + 6, "permanent warp " + before + " -> " + warp(p, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT));
        expect(problems, !p.getData(dev.movingcastle.thaumicbases.registry.TBAttachments.TAINT_PROGRESS.get()), "the marker was set above the depth line");
        expect(problems, rest.is(com.leclowndu93150.thaumaturge.registry.TTItems.PHIAL.get()), "the empty flask is " + rest);
        // below max health: killed by the taint damage type
        // below max health: the drink takes the kill branch (FakePlayers are invulnerable, so the hit itself is checked on a pig through slay(), which drink calls)
        ServerPlayer q = TestSupport.player(helper, "b12t6");
        q.setPos(q.getX(), level.getMinBuildHeight() + 20, q.getZ());
        q.setHealth(q.getMaxHealth() - 1.0F);
        int permBefore = warp(q, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT);
        ItemStack s2 = flask();
        s2.getItem().finishUsingItem(s2, level, q);
        expect(problems, warp(q, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT) == permBefore && !q.hasEffect(MobEffects.BLINDNESS), "a hurt player got the full-health outcome");
        LivingEntity pig = EntityType.PIG.create(level);
        pig.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1.0, 1.5)));
        level.addFreshEntity(pig);
        expect(problems, pig.isAlive() && pig.getHealth() > 0, "baseline: the pig is not alive");
        dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.slay(pig);
        expect(problems, !pig.isAlive() || pig.getHealth() <= 0.0F, "the taint hit did not kill (health " + pig.getHealth() + ")");
        TestSupport.done(helper, problems);
    }

    private static boolean hasEffect(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> fx, int duration, int amp) {
        var i = e.getEffect(fx);
        return i != null && i.getAmplifier() == amp && i.getDuration() <= duration && i.getDuration() >= duration - 2;
    }

    /** The depth branches: the pure function, and the drink itself for a fake player standing in the Nether at y 5 (18 permanent, 6 normal, 1 temporary, the marker). */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_taint_depth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var D = dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.Depth.class;
        expect(problems, dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.depth(7.0, 0, true) == D.getEnumConstants()[0], "y 7 nether is not ABOVE");
        expect(problems, dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.depth(6.0, 0, true) == D.getEnumConstants()[1], "y 6 nether is not NETHER_DEEP");
        expect(problems, dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.depth(6.0, 0, false) == D.getEnumConstants()[2], "y 6 overworld is not DEEP_ELSEWHERE");
        expect(problems, dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.depth(-58.0, -64, false) == D.getEnumConstants()[2], "y -58 (min -64) is not DEEP_ELSEWHERE");
        expect(problems, dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.depth(-57.0, -64, false) == D.getEnumConstants()[0], "y -57 (min -64) is not ABOVE");

        ServerPlayer p = TestSupport.player(helper, "b12t7");
        p.setHealth(p.getMaxHealth());
        p.setPos(p.getX(), level.getMinBuildHeight() + 3, p.getZ());   // overworld, deep: 12 permanent
        int perm = warp(p, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT);
        dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.drink(p);
        expect(problems, warp(p, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT) == perm + 12, "deep overworld permanent warp +" + (warp(p, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT) - perm));
        expect(problems, !p.getData(dev.movingcastle.thaumicbases.registry.TBAttachments.TAINT_PROGRESS.get()), "the marker was set outside the Nether");

        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        if (nether == null) {
            problems.add("the Nether is not loaded in the test server: the Nether branch is covered only by the pure depth() check above");
        } else {
            ServerPlayer n = TestSupport.player(helper, "b12t8");
            try {
                java.lang.reflect.Method setLevel = net.minecraft.world.entity.Entity.class.getDeclaredMethod("setLevel", Level.class);
                setLevel.setAccessible(true);
                setLevel.invoke(n, nether);
            } catch (ReflectiveOperationException ex) {
                problems.add("cannot move the fake player to the Nether: " + ex);
            }
            n.setPos(0.5, 5.0, 0.5);
            n.setHealth(n.getMaxHealth());
            int pb = warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT);
            int nb = warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.NORMAL);
            int tb = warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY);
            dev.movingcastle.thaumicbases.item.ConcentratedTaintItem.drink(n);
            expect(problems, warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT) == pb + 18, "nether permanent +" + (warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.PERMANENT) - pb));
            expect(problems, warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.NORMAL) == nb + 6, "nether normal +" + (warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.NORMAL) - nb));
            expect(problems, warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY) == tb + 1, "nether temporary +" + (warp(n, com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY) - tb));
            expect(problems, n.getData(dev.movingcastle.thaumicbases.registry.TBAttachments.TAINT_PROGRESS.get()), "the taint-progress marker was not set in the Nether");
        }
        TestSupport.done(helper, problems);
    }

    /** The crucible recipe and the research resolve: parent, aspects, warp 4, the recipe page, the gate. */
    @GameTest(batch = "bases_b12b_", template = "empty")
    public static void bases_b12b_taint_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var holder = level.getRecipeManager().byKey(id("crucible/concentrated_taint")).orElse(null);
        if (holder == null) {
            problems.add("recipe crucible/concentrated_taint is missing");
        } else {
            expect(problems, holder.value().getResultItem(level.registryAccess()).is(TBItems.CONCENTRATED_TAINT.get()), "recipe makes the wrong item");
            expect(problems, holder.value() instanceof ResearchGated g && g.researchGate().map(ResearchGate::entry).filter(id("taint_minor")::equals).isPresent(), "recipe is not gated on taint_minor");
        }
        IResearchEntry e = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY).get(id("taint_minor"));
        if (e == null) {
            problems.add("research entry taint_minor is missing");
        } else {
            expect(problems, e.parents().stream().anyMatch(pr -> pr.id().equals(ResourceLocation.fromNamespaceAndPath("thaumaturge", "bottle_taint"))), "parent bottle_taint missing");
            expect(problems, e.stages().size() == 2 && e.stages().get(1).recipes().size() == 1, "the recipe page does not list the recipe");
            expect(problems, e.stages().get(0).warp() == 4, "warp " + e.stages().get(0).warp());
        }
        TestSupport.done(helper, problems);
    }
}
