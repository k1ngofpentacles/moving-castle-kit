package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta;
import com.leclowndu93150.thaumaturge.api.warp.ItemWarp;
import com.leclowndu93150.thaumaturge.api.warp.WarpHelper;
import com.leclowndu93150.thaumaturge.api.warp.WarpType;
import com.leclowndu93150.thaumaturge.content.entity.WispEntity;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.research.pool.AspectPools;
import com.leclowndu93150.thaumaturge.registry.TTDataMaps;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import dev.movingcastle.thaumicbases.api.ITobacco;
import dev.movingcastle.thaumicbases.api.TobaccoApi;
import dev.movingcastle.thaumicbases.item.SmokingPipeItem;
import dev.movingcastle.thaumicbases.item.TobaccoItem;
import dev.movingcastle.thaumicbases.item.TobaccoItem.Flavour;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import dev.movingcastle.thaumicbases.registry.TBItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Bases B1: recipes and their gates, research, the crop, the mortar, the pipes and the nine flavours. Batch {@code bases_}. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB1Tests {
    private static final String NS = "thaumicbases";

    private BasesB1Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    /** A random source with forced answers: every float is {@code f}, every bounded int is {@code i} (clamped), and the last bound is kept. */
    static final class Rolls extends LegacyRandomSource {
        final float f;
        final int i;
        int lastBound = -1;

        Rolls(float f, int i) {
            super(0L);
            this.f = f;
            this.i = i;
        }

        @Override
        public float nextFloat() {
            return this.f;
        }

        @Override
        public int nextInt(int bound) {
            this.lastBound = bound;
            return Math.min(this.i, bound - 1);
        }
    }

    private static ServerPlayer smoker(GameTestHelper helper, String tag) {
        ServerPlayer p = TestSupport.player(helper, "bases" + tag);
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        p.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return p;
    }

    private static TobaccoItem powder(Flavour f) {
        return TBItems.POWDERS.get(f).get();
    }

    private static int warp(ServerPlayer p, WarpType t) {
        return WarpHelper.getWarp(p).get(t);
    }

    private static void setWarp(ServerPlayer p, int temporary, int sticky) {
        WarpHelper.getWarp(p).set(WarpType.TEMPORARY, temporary);
        WarpHelper.getWarp(p).set(WarpType.NORMAL, sticky);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static void expectEffect(List<String> problems, ServerPlayer p, Holder<MobEffect> effect, int duration, int amp, boolean present, String what) {
        MobEffectInstance e = p.getEffect(effect);
        if (!present) {
            expect(problems, e == null, what + ": effect should be absent");
            return;
        }
        if (e == null) {
            problems.add(what + ": effect is missing");
            return;
        }
        expect(problems, e.getDuration() == duration && e.getAmplifier() == amp && e.isAmbient() && e.isVisible(),
                what + ": got duration " + e.getDuration() + " amplifier " + e.getAmplifier() + " ambient " + e.isAmbient() + " visible " + e.isVisible());
    }

    // ---------------------------------------------------------------- recipes and research

    /** Every recipe resolves, is gated on its own entry (stage 1) and the entry exists. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_recipes_gated(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Map<String, String> gates = Map.ofEntries(
                Map.entry("arcane_workbench/mortar", "tobacco"), Map.entry("arcane_workbench/greatwood_pipe", "tobacco"),
                Map.entry("arcane_workbench/tobacco_pile", "tobacco"), Map.entry("crucible/tobacco_seeds", "tobacco"),
                Map.entry("crucible/tobacco_fighting", "tobacco_angry"), Map.entry("crucible/tobacco_mining", "tobacco_mining"),
                Map.entry("crucible/tobacco_knowledge", "tobacco_wisdom"), Map.entry("crucible/tobacco_tainted", "tobacco_tainted"),
                Map.entry("arcane_workbench/tobacco_sanity", "tobacco_sanity"),
                Map.entry("arcane_workbench/tobacco_hunger_pumpkin", "tobacco_saturating"),
                Map.entry("arcane_workbench/tobacco_hunger_melon", "tobacco_saturating"),
                Map.entry("infusion/tobacco_eldritch", "tobacco_eldritch"), Map.entry("infusion/tobacco_wispy", "tobacco_wispy"),
                Map.entry("infusion/silverwood_pipe", "silverwood_pipe"));
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        gates.forEach((recipe, entry) -> {
            var holder = level.getRecipeManager().byKey(id(recipe)).orElse(null);
            if (holder == null) {
                problems.add("recipe " + recipe + " is missing");
                return;
            }
            if (!(holder.value() instanceof ResearchGated gated) || gated.researchGate().isEmpty()) {
                problems.add("recipe " + recipe + " is not research gated");
                return;
            }
            ResearchGate gate = gated.researchGate().get();
            expect(problems, gate.entry().equals(id(entry)) && gate.stage().orElse(-1) == 1, "recipe " + recipe + " is gated on " + gate);
            expect(problems, entries.containsKey(id(entry)), "entry " + entry + " does not exist");
        });
        TestSupport.done(helper, problems);
    }

    /** The three infusions match their ingredients and make their results. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_infusions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ItemStack salis = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:salis_mundus")));
        ItemStack pile = new ItemStack(TBItems.POWDERS.get(Flavour.PILE).get());
        List<ItemStack> eldritch = List.of(new ItemStack(Items.ENDER_EYE), new ItemStack(Items.ARROW));
        List<ItemStack> wispy = List.of(salis.copy(), new ItemStack(TTItems.ESSENTIA_CRYSTAL.get()));
        ItemStack silverPlank = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:plank_silverwood")));
        ItemStack shimmer = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:shimmerleaf")));
        List<ItemStack> silver = new ArrayList<>(List.of(salis.copy(), salis.copy(), salis.copy(), silverPlank.copy(), silverPlank.copy(),
                silverPlank.copy(), silverPlank.copy(), shimmer));
        Object[][] cases = {{"infusion/tobacco_eldritch", pile, eldritch, "tobacco_eldritch"},
                {"infusion/tobacco_wispy", pile, wispy, "tobacco_wispy"},
                {"infusion/silverwood_pipe", new ItemStack(TBItems.GREATWOOD_PIPE.get()), silver, "silverwood_pipe"}};
        for (Object[] c : cases) {
            var holder = level.getRecipeManager().byKey(id((String) c[0])).orElse(null);
            if (holder == null || !(holder.value() instanceof InfusionJobRecipe recipe)) {
                problems.add(c[0] + " is missing");
                continue;
            }
            @SuppressWarnings("unchecked")
            InfusionInput input = new InfusionInput((ItemStack) c[1], new ArrayList<>((List<ItemStack>) c[2]));
            expect(problems, recipe.matches(input, level), c[0] + " does not match its ingredients");
            ItemStack out = recipe.jobResult(input, net.minecraft.util.RandomSource.create(0L), level.registryAccess());
            expect(problems, out.getItem() == BuiltInRegistries.ITEM.get(id((String) c[3])), c[0] + " makes " + out);
        }
        TestSupport.done(helper, problems);
    }

    /** The ten entries: tab, grid cell, complexity, hidden, parents and the research warp of two of them. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {
                {"tobacco", 1, -13, 3, 0}, {"tobacco_eldritch", 1, -16, 1, 2}, {"tobacco_wispy", 2, -16, 1, 0},
                {"tobacco_angry", 3, -16, 1, 0}, {"tobacco_saturating", 2, -15, 1, 0}, {"tobacco_mining", 4, -15, 1, 0},
                {"tobacco_sanity", 3, -14, 1, 0}, {"tobacco_wisdom", 4, -14, 1, 0}, {"tobacco_tainted", 4, -13, 1, 3},
                {"silverwood_pipe", 5, -17, 1, 0}};
        for (Object[] r : table) {
            IResearchEntry e = entries.get(id((String) r[0]));
            if (e == null) {
                problems.add("entry " + r[0] + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) r[1] && e.row() == (int) r[2], r[0] + " is at " + e.column() + "," + e.row());
            expect(problems, e.complexity() == (int) r[3], r[0] + " complexity " + e.complexity());
            expect(problems, e.hasMeta(ResearchEntryMeta.HIDDEN), r[0] + " is not hidden");
            expect(problems, e.stages().get(0).warp() == (int) r[4], r[0] + " research warp " + e.stages().get(0).warp());
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), r[0] + " is not in the tab");
            expect(problems, e.parents().stream().anyMatch(p -> p.toString().contains(r[0].equals("tobacco") ? "base_alchemy" : "tobacco")),
                    r[0] + " parents " + e.parents());
        }
        TestSupport.done(helper, problems);
    }

    /** The eldritch powder carries item warp 1 and nothing else of ours does. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_item_warp(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (Flavour f : Flavour.values()) {
            ItemWarp w = powder(f).builtInRegistryHolder().getData(TTDataMaps.ITEM_WARP);
            int want = f == Flavour.ELDRITCH ? 1 : 0;
            expect(problems, (w == null ? 0 : w.amount()) == want, f + " item warp " + (w == null ? 0 : w.amount()));
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the crop

    /** Seeds plant the crop; ages 0..7; growth uses 16 as the delay (bound (int)(16 / speed) + 1) and a roll of 0 grows it; bonemeal gives +1 to +3. */
    @GameTest(batch = "bases_", template = "empty", timeoutTicks = 400)
    public static void bases_crop_grows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        expect(problems, TBItems.TOBACCO_SEEDS.get() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() == TBBlocks.TOBACCO.get(),
                "the seeds do not plant the crop");
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlock(origin.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        level.setBlock(origin.below(), Blocks.FARMLAND.defaultBlockState(), 3);
        level.setBlock(origin, TBBlocks.TOBACCO.get().defaultBlockState(), 3);
        level.setBlock(origin.above(), Blocks.LIGHT.defaultBlockState(), 3);
        // Deterministic (was FLAKY in B7/B8 full runs): wait until the light has really reached the crop (the light engine lags
        // under load, and CropBlock.randomTick needs raw brightness >= 9), then reset farmland and crop, since the world's own
        // random ticks may have dried the farmland to dirt (popping the crop) or grown the crop while we waited.
        awaitLight(helper, level, origin, 0, () -> {
            level.setBlock(origin.below(), Blocks.FARMLAND.defaultBlockState(), 2);
            level.setBlock(origin, TBBlocks.TOBACCO.get().defaultBlockState(), 2);
            BlockState state = level.getBlockState(origin);
            Rolls zero = new Rolls(0F, 0);
            state.randomTick(level, origin, zero);
            // isolated crop on dry farmland: speed 2.0, so bound (int)(16 / 2) + 1 = 9 (vanilla's 25 would give 13)
            expect(problems, zero.lastBound == 9, "the growth bound is " + zero.lastBound + " (expected 9: delay 16, speed 2)");
            expect(problems, level.getBlockState(origin).getValue(net.minecraft.world.level.block.CropBlock.AGE) == 1, "a roll of 0 did not grow the crop");
            Rolls never = new Rolls(0F, 1000);
            for (int i = 0; i < 5; i++) {
                level.getBlockState(origin).randomTick(level, origin, never);
            }
            expect(problems, level.getBlockState(origin).getValue(net.minecraft.world.level.block.CropBlock.AGE) == 1, "a failed roll grew the crop");
            for (int i = 0; i < 12; i++) {
                level.getBlockState(origin).randomTick(level, origin, zero);
            }
            expect(problems, level.getBlockState(origin).getValue(net.minecraft.world.level.block.CropBlock.AGE) == 7, "the crop does not stop at age 7");
            // bonemeal
            boolean[] seen = new boolean[4];
            var meal = (net.minecraft.world.level.block.BonemealableBlock) TBBlocks.TOBACCO.get();
            for (int i = 0; i < 80; i++) {
                level.setBlock(origin, TBBlocks.TOBACCO.get().defaultBlockState(), 3);
                meal.performBonemeal(level, level.random, origin, level.getBlockState(origin));
                int age = level.getBlockState(origin).getValue(net.minecraft.world.level.block.CropBlock.AGE);
                if (age < 1 || age > 3) {
                    problems.add("bonemeal moved the age to " + age);
                    break;
                }
                seen[age] = true;
            }
            expect(problems, seen[1] && seen[2] && seen[3], "bonemeal did not give all of +1, +2 and +3 in 80 tries");
            level.setBlock(origin.above(), Blocks.AIR.defaultBlockState(), 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Runs {@code then} once the raw brightness at {@code pos} is at least 9 (polled each tick; fails after 300 ticks). */
    private static void awaitLight(GameTestHelper helper, ServerLevel level, BlockPos pos, int waited, Runnable then) {
        if (level.getRawBrightness(pos, 0) >= 9) {
            then.run();
        } else if (waited >= 300) {
            helper.fail("light never reached the crop (raw brightness " + level.getRawBrightness(pos, 0) + ")");
        } else {
            helper.runAfterDelay(1, () -> awaitLight(helper, level, pos, waited + 1, then));
        }
    }

    private static List<ItemStack> drops(ServerLevel level, BlockPos pos, int age, int fortune) {
        BlockState state = TBBlocks.TOBACCO.get().defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, age);
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        if (fortune > 0) {
            tool.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE), fortune);
        }
        return Block.getDrops(state, level, pos, null, null, tool);
    }

    private static int count(List<ItemStack> stacks, Object item) {
        return stacks.stream().filter(s -> s.getItem() == item).mapToInt(ItemStack::getCount).sum();
    }

    /** Immature: one seed. Mature: one seed and one leaf without fortune; with fortune III the original's means (seeds 1.75, leaves 2.22). */
    @GameTest(batch = "bases_", template = "empty", timeoutTicks = 200)
    public static void bases_crop_drops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
        for (int age = 0; age < 7; age++) {
            var d = drops(level, pos, age, 0);
            expect(problems, count(d, TBItems.TOBACCO_SEEDS.get()) == 1 && count(d, TBItems.TOBACCO_LEAVES.get()) == 0, "age " + age + " drops " + d);
        }
        for (int i = 0; i < 20; i++) {
            var d = drops(level, pos, 7, 0);
            expect(problems, count(d, TBItems.TOBACCO_SEEDS.get()) == 1 && count(d, TBItems.TOBACCO_LEAVES.get()) == 1, "mature without fortune drops " + d);
        }
        int n = 3000;
        double seeds = 0;
        double leaves = 0;
        for (int i = 0; i < n; i++) {
            var d = drops(level, pos, 7, 3);
            int s = count(d, TBItems.TOBACCO_SEEDS.get());
            int l = count(d, TBItems.TOBACCO_LEAVES.get());
            if (s < 1 || s > 2 || l < 1 || l > 4) {
                problems.add("fortune III drops out of range: " + d);
                break;
            }
            seeds += s;
            leaves += l;
        }
        // original at fortune 3: P(second seed) = 1 - 0.75 / 3 = 0.75; leaves reach 1, 3/4, 3/8, 3/32 -> mean 2.21875
        expect(problems, Math.abs(seeds / n - 1.75) < 0.1, "fortune III seeds mean " + seeds / n + " (expected 1.75)");
        expect(problems, Math.abs(leaves / n - 2.21875) < 0.12, "fortune III leaves mean " + leaves / n + " (expected 2.22)");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the mortar

    /** The mortar comes back from crafting one damage worse and is gone when that would break it; it has 256 durability and cannot be repaired. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_mortar_remainder(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var item = TBItems.MORTAR.get();
        ItemStack fresh = new ItemStack(item);
        expect(problems, fresh.getMaxDamage() == 256 && fresh.getMaxStackSize() == 1, "mortar durability " + fresh.getMaxDamage());
        expect(problems, item.hasCraftingRemainingItem(fresh), "a fresh mortar has no remainder");
        ItemStack next = item.getCraftingRemainingItem(fresh);
        expect(problems, next.getItem() == item && next.getDamageValue() == 1, "remainder of a fresh mortar: " + next);
        ItemStack last = new ItemStack(item);
        last.setDamageValue(254);
        expect(problems, item.getCraftingRemainingItem(last).getDamageValue() == 255, "remainder at damage 254 should be damage 255");
        last.setDamageValue(255);
        expect(problems, !item.hasCraftingRemainingItem(last) && item.getCraftingRemainingItem(last).isEmpty(), "a mortar at damage 255 should be gone");
        expect(problems, !item.isRepairable(fresh), "the mortar is repairable");
        expect(problems, fresh.is(net.minecraft.tags.TagKey.create(Registries.ITEM, id("pestle_and_mortar"))), "the mortar is not in thaumicbases:pestle_and_mortar");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the pipes

    private static ItemStack giveTobacco(ServerPlayer p, int slot, Flavour f) {
        ItemStack t = new ItemStack(powder(f), 2);
        p.getInventory().setItem(slot, t);
        return t;
    }

    /** Use is refused without tobacco, starts the 64-tick bow use with it; every powder is an ITobacco and in the tag. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_pipe_use(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "use");
        for (SmokingPipeItem pipe : new SmokingPipeItem[] {TBItems.GREATWOOD_PIPE.get(), TBItems.SILVERWOOD_PIPE.get()}) {
            p.getInventory().clearContent();
            ItemStack stack = new ItemStack(pipe);
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            InteractionResultHolder<ItemStack> refused = pipe.use(level, p, InteractionHand.MAIN_HAND);
            expect(problems, refused.getResult() == net.minecraft.world.InteractionResult.FAIL && !p.isUsingItem(), "use without tobacco was not refused");
            giveTobacco(p, 5, Flavour.PILE);
            InteractionResultHolder<ItemStack> ok = pipe.use(level, p, InteractionHand.MAIN_HAND);
            expect(problems, ok.getResult().consumesAction() && p.isUsingItem(), "use with tobacco did not start");
            expect(problems, pipe.getUseDuration(stack, p) == 64 && pipe.getUseAnimation(stack) == net.minecraft.world.item.UseAnim.BOW, "use duration or animation");
            p.stopUsingItem();
        }
        for (Flavour f : Flavour.values()) {
            ItemStack s = new ItemStack(powder(f));
            expect(problems, s.getItem() instanceof ITobacco && s.is(net.minecraft.tags.TagKey.create(Registries.ITEM, id("tobacco"))), f + " is not an ITobacco in the tag");
        }
        p.getInventory().clearContent();
        giveTobacco(p, 9, Flavour.MINING);
        giveTobacco(p, 4, Flavour.WISPY);
        expect(problems, TobaccoApi.findTobacco(p) == p.getInventory().getItem(4), "findTobacco does not return the first slot by index");
        TestSupport.done(helper, problems);
    }

    /** Finish burns the first tobacco by slot, consumes one of it and applies the flavour; the stack in hand stays. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_pipe_finish(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "finish");
        for (SmokingPipeItem pipe : new SmokingPipeItem[] {TBItems.GREATWOOD_PIPE.get(), TBItems.SILVERWOOD_PIPE.get()}) {
            p.getInventory().clearContent();
            p.removeAllEffects();
            ItemStack stack = new ItemStack(pipe);
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            ItemStack pile = giveTobacco(p, 7, Flavour.PILE);
            ItemStack eldritch = giveTobacco(p, 2, Flavour.ELDRITCH);
            ItemStack out = pipe.finishUsingItem(stack, level, p);
            expect(problems, out == stack && !out.isEmpty(), "finish changed the pipe stack");
            expect(problems, eldritch.getCount() == 1 && pile.getCount() == 2, "finish did not consume one of the first tobacco (slot 2): " + eldritch.getCount() + "/" + pile.getCount());
            expect(problems, p.hasEffect(TTMobEffects.DEATH_GAZE), "the first tobacco's effect (Death Gaze) was not applied");
        }
        TestSupport.done(helper, problems);
    }

    /** The tobacco leaves the inventory during the draw: finish returns the pipe and throws nothing (the 1.8.9 fix). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_pipe_finish_without_tobacco(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "nothing");
        for (SmokingPipeItem pipe : new SmokingPipeItem[] {TBItems.GREATWOOD_PIPE.get(), TBItems.SILVERWOOD_PIPE.get()}) {
            p.getInventory().clearContent();
            ItemStack stack = new ItemStack(pipe);
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            giveTobacco(p, 3, Flavour.FIGHTING);
            pipe.use(level, p, InteractionHand.MAIN_HAND);
            p.getInventory().setItem(3, ItemStack.EMPTY);
            try {
                ItemStack out = pipe.finishUsingItem(stack, level, p);
                expect(problems, out == stack, "finish without tobacco did not return the pipe");
                expect(problems, p.getActiveEffects().isEmpty(), "finish without tobacco applied an effect");
            } catch (RuntimeException e) {
                problems.add("finish without tobacco threw " + e);
            }
            p.stopUsingItem();
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the flavours (forced rolls)

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_pile(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "pile");
        TobaccoItem pile = powder(Flavour.PILE);
        // greatwood: 10% (roll 0.05 yes, 0.2 no); silverwood: 30% (0.2 yes, 0.5 no); temporary warp -1
        Object[][] cases = {{false, 0.05F, 4}, {false, 0.2F, 5}, {true, 0.2F, 4}, {true, 0.5F, 5}};
        for (Object[] c : cases) {
            setWarp(p, 5, 0);
            pile.perform(p, (boolean) c[0], new Rolls((float) c[1], 0));
            expect(problems, warp(p, WarpType.TEMPORARY) == (int) c[2], "pile silver=" + c[0] + " roll " + c[1] + " temp warp " + warp(p, WarpType.TEMPORARY));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_eldritch(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "eldritch");
        TobaccoItem t = powder(Flavour.ELDRITCH);
        for (boolean silver : new boolean[] {false, true}) {
            p.removeAllEffects();
            setWarp(p, 0, 0);
            t.perform(p, silver, new Rolls(0F, 0));
            expectEffect(problems, p, TTMobEffects.DEATH_GAZE, 2000, 0, true, "eldritch silver=" + silver);
            expect(problems, warp(p, WarpType.TEMPORARY) == (silver ? 0 : 3) && warp(p, WarpType.NORMAL) == 0, "eldritch silver=" + silver + " warp " + warp(p, WarpType.TEMPORARY));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_fighting(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "fighting");
        TobaccoItem t = powder(Flavour.FIGHTING);
        Object[][] cases = {{false, 0.0F, false}, {true, 0.05F, true}, {true, 0.5F, false}};
        for (Object[] c : cases) {
            p.removeAllEffects();
            t.perform(p, (boolean) c[0], new Rolls((float) c[1], 0));
            expectEffect(problems, p, MobEffects.DAMAGE_BOOST, 8000, 1, true, "fighting " + c[0] + "/" + c[1] + " strength");
            expectEffect(problems, p, MobEffects.DAMAGE_RESISTANCE, 8000, 0, (boolean) c[2], "fighting " + c[0] + "/" + c[1] + " resistance");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_hunger(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "hunger");
        TobaccoItem t = powder(Flavour.HUNGER);
        Object[][] cases = {{false, 0.3F, true}, {false, 0.5F, false}, {true, 0.0F, false}};
        for (Object[] c : cases) {
            p.removeAllEffects();
            p.getFoodData().setFoodLevel(5);
            p.getFoodData().setSaturation(0F);
            t.perform(p, (boolean) c[0], new Rolls((float) c[1], 0));
            expect(problems, p.getFoodData().getFoodLevel() == 8, "hunger food level " + p.getFoodData().getFoodLevel());
            expect(problems, p.getFoodData().getSaturationLevel() == 8F, "hunger saturation " + p.getFoodData().getSaturationLevel());
            expectEffect(problems, p, MobEffects.HUNGER, 200, 0, (boolean) c[2], "hunger " + c[0] + "/" + c[1]);
        }
        p.getFoodData().setFoodLevel(19);
        t.perform(p, true, new Rolls(0.9F, 0));
        expect(problems, p.getFoodData().getFoodLevel() == 20, "hunger food level did not cap at 20");
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_mining(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "mining");
        TobaccoItem t = powder(Flavour.MINING);
        Object[][] cases = {{false, 0.0F, false}, {true, 0.2F, true}, {true, 0.5F, false}};
        for (Object[] c : cases) {
            p.removeAllEffects();
            t.perform(p, (boolean) c[0], new Rolls((float) c[1], 0));
            expectEffect(problems, p, MobEffects.DIG_SPEED, 8000, 1, true, "mining " + c[0] + "/" + c[1] + " haste");
            expectEffect(problems, p, MobEffects.NIGHT_VISION, 8000, 0, (boolean) c[2], "mining " + c[0] + "/" + c[1] + " night vision");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_sanity(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "sanity");
        TobaccoItem t = powder(Flavour.SANITY);
        // {silverwood, roll, expected temporary, expected sticky} from temporary 5 and sticky 5
        Object[][] cases = {{false, 0.3F, 4, 5}, {false, 0.5F, 5, 5}, {true, 0.05F, 4, 4}, {true, 0.5F, 4, 5}, {true, 0.7F, 5, 5}};
        for (Object[] c : cases) {
            setWarp(p, 5, 5);
            t.perform(p, (boolean) c[0], new Rolls((float) c[1], 0));
            expect(problems, warp(p, WarpType.TEMPORARY) == (int) c[2] && warp(p, WarpType.NORMAL) == (int) c[3],
                    "sanity " + c[0] + "/" + c[1] + " warp " + warp(p, WarpType.TEMPORARY) + "/" + warp(p, WarpType.NORMAL));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_tainted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "tainted");
        TobaccoItem t = powder(Flavour.TAINTED);
        // greatwood: temporary +1..3 (nextInt(3) = 2 gives 3), sticky +1 on 40%
        setWarp(p, 0, 0);
        t.perform(p, false, new Rolls(0.3F, 2));
        expect(problems, warp(p, WarpType.TEMPORARY) == 3 && warp(p, WarpType.NORMAL) == 1, "tainted greatwood roll 0.3: " + warp(p, WarpType.TEMPORARY) + "/" + warp(p, WarpType.NORMAL));
        setWarp(p, 0, 0);
        t.perform(p, false, new Rolls(0.5F, 0));
        expect(problems, warp(p, WarpType.TEMPORARY) == 1 && warp(p, WarpType.NORMAL) == 0, "tainted greatwood roll 0.5: " + warp(p, WarpType.TEMPORARY) + "/" + warp(p, WarpType.NORMAL));
        // silverwood through the pipe: the stack in the hand is destroyed, the finish returns empty, the tobacco is still consumed, no warp
        setWarp(p, 0, 0);
        p.getInventory().clearContent();
        SmokingPipeItem pipe = TBItems.SILVERWOOD_PIPE.get();
        ItemStack stack = new ItemStack(pipe);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        ItemStack tobacco = giveTobacco(p, 6, Flavour.TAINTED);
        ItemStack out = pipe.finishUsingItem(stack, level, p);
        expect(problems, out.isEmpty() && p.getMainHandItem().isEmpty(), "silverwood + tainted left the pipe in hand: " + out);
        expect(problems, tobacco.getCount() == 1, "the tainted tobacco was not consumed");
        expect(problems, warp(p, WarpType.TEMPORARY) == 0 && warp(p, WarpType.NORMAL) == 0, "silverwood + tainted gave warp");
        List<ItemEntity> dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(4));
        expect(problems, dropped.stream().noneMatch(e -> e.getItem().getItem() == pipe), "the pipe was dropped, not destroyed");
        TestSupport.done(helper, problems);
    }

    /** Wisdom: points into the research pool; the greatwood pipe's vitium draw adds temporary warp, the silverwood pipe's does not. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_knowledge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "wisdom");
        TobaccoItem t = powder(Flavour.KNOWLEDGE);
        var registry = level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY);
        // fresh player: primals only; the draws may discover compounds (+2 each), so the gain is at least draws x points
        AspectPools.seedIfNew(p);
        int before = total(p, registry);
        t.perform(p, false, new Rolls(0F, 0));
        expect(problems, total(p, registry) - before >= 10, "wisdom (greatwood) gained " + (total(p, registry) - before));
        before = total(p, registry);
        t.perform(p, true, new net.minecraft.world.level.levelgen.LegacyRandomSource(7L) {
        });
        expect(problems, total(p, registry) - before >= 40, "wisdom (silverwood) gained " + (total(p, registry) - before));
        // every aspect discovered: the pool is all aspects sorted by id, so a forced index draws vitium every time
        TestSupport.grantAspects(p, 1);
        List<ResourceLocation> ids = registry.keySet().stream().sorted().toList();
        int vitium = ids.indexOf(ResourceLocation.parse("thaumaturge:vitium"));
        setWarp(p, 0, 0);
        t.perform(p, false, new Rolls(0F, vitium));
        expect(problems, warp(p, WarpType.TEMPORARY) == 10, "ten vitium draws gave temporary warp " + warp(p, WarpType.TEMPORARY));
        setWarp(p, 0, 0);
        t.perform(p, true, new Rolls(0F, vitium));
        expect(problems, warp(p, WarpType.TEMPORARY) == 0, "the silverwood pipe's vitium draws gave warp");
        TestSupport.done(helper, problems);
    }

    private static int total(ServerPlayer p, net.minecraft.core.Registry<IAspect> registry) {
        int sum = 0;
        for (Holder.Reference<IAspect> h : registry.holders().toList()) {
            sum += AspectPools.amount(p, h);
        }
        return sum;
    }

    /** Wispy: a wisp of a random aspect appears at the smoker; the silverwood pipe never draws vitium. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_flavour_wispy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = smoker(helper, "wispy");
        TobaccoItem t = powder(Flavour.WISPY);
        var registry = level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY);
        List<ResourceLocation> ids = registry.keySet().stream().sorted().toList();
        int vitium = ids.indexOf(ResourceLocation.parse("thaumaturge:vitium"));
        AABB box = new AABB(p.blockPosition()).inflate(3);
        t.perform(p, false, new Rolls(0F, vitium));
        List<WispEntity> wisps = level.getEntitiesOfClass(WispEntity.class, box);
        expect(problems, wisps.size() == 1, "greatwood wispy made " + wisps.size() + " wisps");
        if (wisps.size() == 1) {
            var a = wisps.get(0).aspect();
            expect(problems, a != null && a.unwrapKey().map(k -> k.location().getPath().equals("vitium")).orElse(false), "forced draw was not vitium: " + a);
        }
        wisps.forEach(WispEntity::discard);
        t.perform(p, true, new Rolls(0F, vitium));
        wisps = level.getEntitiesOfClass(WispEntity.class, box);
        expect(problems, wisps.size() == 1, "silverwood wispy made " + wisps.size() + " wisps");
        if (wisps.size() == 1) {
            var a = wisps.get(0).aspect();
            expect(problems, a != null && a.unwrapKey().map(k -> !k.location().getPath().equals("vitium")).orElse(false), "silverwood wisp was vitium");
        }
        wisps.forEach(WispEntity::discard);
        TestSupport.done(helper, problems);
    }

    /** The research background is drawn by Castle Lib: the module lists its texture in a client data file and castlelib is loaded. */
    @GameTest(batch = "bases_", template = "empty")
    public static void research_background_registered_with_castlelib(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!net.neoforged.fml.ModList.get().isLoaded("castlelib")) {
            problems.add("castlelib is not loaded");
        }
        var categories = helper.getLevel().registryAccess().lookup(com.leclowndu93150.thaumaturge.api.research.IResearchCategory.REGISTRY_KEY);
        var cat = categories.flatMap(l -> l.get(ResourceKey.create(com.leclowndu93150.thaumaturge.api.research.IResearchCategory.REGISTRY_KEY,
                ResourceLocation.parse("thaumicbases:thaumicbases"))));
        if (cat.isEmpty()) {
            problems.add("category thaumicbases:thaumicbases missing");
        } else {
            String background = cat.get().value().background().toString();
            try (var in = dev.movingcastle.thaumicbases.ThaumicBases.class.getClassLoader()
                    .getResourceAsStream("assets/thaumicbases/castlelib/research_backgrounds.json")) {
                if (in == null) {
                    problems.add("research_backgrounds.json missing from the module jar");
                } else {
                    var root = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    List<String> textures = new ArrayList<>();
                    root.getAsJsonArray("textures").forEach(e -> textures.add(e.getAsString()));
                    if (!textures.equals(List.of(background))) {
                        problems.add("textures " + textures + " != [" + background + "]");
                    }
                }
            } catch (Exception e) {
                problems.add("reading research_backgrounds.json failed: " + e);
            }
        }
        TestSupport.done(helper, problems);
    }
}
