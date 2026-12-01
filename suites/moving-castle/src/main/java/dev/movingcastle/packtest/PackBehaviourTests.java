package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.recipe.crucible.CrucibleRecipe;
import com.leclowndu93150.thaumaturge.content.recipe.crucible.CrucibleRecipeInput;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * Behaviour tests: our recipes and blocks run through Thaumaturge's own code paths (the same matching the infusion
 * altar and crucible use, the capability essentia tubes look up). Every problem is logged as "Pack test: ..." and the
 * test fails with a count, so one run lists all of them.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PackBehaviourTests {
    private static final Logger LOG = LogUtils.getLogger();
    /** Mods whose recipes and items are tested. Aspect Interpreter adds no recipes or items of its own. */
    private static final Set<String> OURS = Set.of("forbiddenmagic", "thaumicconcilium", "thaumichorizons");

    private PackBehaviourTests() {
    }

    /** Every infusion recipe of ours matches its own ingredients (components given in reverse) and gives its result. */
    @GameTest(template = "empty")
    public static void infusion_recipes_match(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        int tested = 0;
        for (RecipeHolder<?> holder : ours(level)) {
            if (!(holder.value() instanceof InfusionJobRecipe recipe) || !recipe.exactResult()) {
                continue;   // non-exact results are the enchantment infusions, tested below
            }
            tested++;
            ItemStack catalyst = first(recipe.catalyst());
            List<ItemStack> components = new ArrayList<>(recipe.components().stream().map(PackBehaviourTests::first).toList());
            if (catalyst.isEmpty() || components.contains(ItemStack.EMPTY)) {
                problems.add(holder.id() + ": an ingredient matches no item");
                continue;
            }
            java.util.Collections.reverse(components);
            InfusionInput input = new InfusionInput(catalyst, components);
            if (!recipe.matches(input, level)) {
                problems.add(holder.id() + ": does not match its own ingredients");
                continue;
            }
            ItemStack result = recipe.jobResult(input, RandomSource.create(0L), level.registryAccess());
            if (result.isEmpty()) {
                problems.add(holder.id() + ": produces nothing");
            }
            if (recipe.jobEssentia(input).isEmpty()) {
                problems.add(holder.id() + ": costs no essentia");
            }
            List<ItemStack> oneShort = components.subList(1, components.size());
            if (!components.isEmpty() && recipe.matches(new InfusionInput(catalyst, new ArrayList<>(oneShort)), level)) {
                problems.add(holder.id() + ": still matches with a component missing");
            }
        }
        finish(helper, "infusion recipes", tested, problems);
    }

    /**
     * Each Forbidden enchantment infusion enchants its display tool to level 1, costs more essentia when the tool
     * already carries another enchantment, and refuses a tool at the enchantment's max level.
     */
    @GameTest(template = "empty")
    public static void enchantment_infusions_work(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Registry<Enchantment> enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        Holder<Enchantment> unbreaking = enchantments.getHolderOrThrow(Enchantments.UNBREAKING);
        int tested = 0;
        for (RecipeHolder<?> holder : ours(level)) {
            if (!(holder.value() instanceof InfusionJobRecipe recipe) || recipe.exactResult()) {
                continue;
            }
            tested++;
            ItemStack tool = first(recipe.catalyst());
            List<ItemStack> components = recipe.components().stream().map(PackBehaviourTests::first).toList();
            if (tool.isEmpty() || components.contains(ItemStack.EMPTY)) {
                problems.add(holder.id() + ": an ingredient matches no item");
                continue;
            }
            InfusionInput plain = new InfusionInput(tool, components);
            if (!recipe.matches(plain, level)) {
                problems.add(holder.id() + ": does not accept its own display tool " + key(tool.getItem()));
                continue;
            }
            ItemStack result = recipe.jobResult(plain, RandomSource.create(0L), level.registryAccess());
            Holder<Enchantment> added = null;
            for (Holder<Enchantment> e : enchantments(result).keySet()) {
                added = e;
            }
            if (added == null || enchantments(result).getLevel(added) != 1) {
                problems.add(holder.id() + ": the result is not enchanted at level 1");
                continue;
            }

            if (!added.is(Enchantments.UNBREAKING)
                    && EnchantmentHelper.isEnchantmentCompatible(Set.of(added), unbreaking) && tool.supportsEnchantment(unbreaking)) {
                ItemStack withOther = tool.copy();
                withOther.enchant(unbreaking, 1);
                InfusionInput other = new InfusionInput(withOther, components);
                if (recipe.matches(other, level)
                        && recipe.jobEssentia(other).totalAmount() <= recipe.jobEssentia(plain).totalAmount()) {
                    problems.add(holder.id() + ": costs no more on a tool that already has another enchantment");
                }
            }

            ItemStack maxed = tool.copy();
            maxed.enchant(added, added.value().getMaxLevel());
            if (recipe.matches(new InfusionInput(maxed, components), level)) {
                problems.add(holder.id() + ": accepts a tool already at max level " + added.value().getMaxLevel());
            }
        }
        finish(helper, "enchantment infusions", tested, problems);
    }

    /** Every crucible recipe of ours matches with exactly its aspects and is refused when one aspect is short. */
    @GameTest(template = "empty")
    public static void crucible_recipes_match(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        int tested = 0;
        for (RecipeHolder<?> holder : ours(level)) {
            if (!(holder.value() instanceof CrucibleRecipe recipe)) {
                continue;
            }
            tested++;
            ItemStack catalyst = first(recipe.catalyst());
            if (catalyst.isEmpty()) {
                problems.add(holder.id() + ": the catalyst matches no item");
                continue;
            }
            if (!recipe.matches(new CrucibleRecipeInput(catalyst, recipe.aspects()), level)) {
                problems.add(holder.id() + ": does not match with its own aspects");
            }
            if (recipe.rawResult().isEmpty()) {
                problems.add(holder.id() + ": produces nothing");
            }
            AspectInstance firstAspect = recipe.aspects().entries().get(0);
            AspectList short1 = recipe.aspects().remove(firstAspect.aspect(), 1);
            if (recipe.matches(new CrucibleRecipeInput(catalyst, short1), level)) {
                problems.add(holder.id() + ": still matches with one point of " + firstAspect.aspect().getRegisteredName() + " missing");
            }
        }
        finish(helper, "crucible recipes", tested, problems);
    }

    /** Every ingredient of every recipe of ours (vanilla, arcane, infusion, crucible) matches at least one item. */
    @GameTest(template = "empty")
    public static void recipe_ingredients_resolve(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int tested = 0;
        for (RecipeHolder<?> holder : ours(helper.getLevel())) {
            tested++;
            List<Ingredient> ingredients = new ArrayList<>(holder.value().getIngredients());
            if (holder.value() instanceof InfusionJobRecipe infusion) {
                ingredients.add(infusion.catalyst());
                ingredients.addAll(infusion.components());
            } else if (holder.value() instanceof CrucibleRecipe crucible) {
                ingredients.add(crucible.catalyst());
            }
            for (Ingredient ingredient : ingredients) {
                if (!ingredient.isEmpty() && ingredient.getItems().length == 0) {
                    problems.add(holder.id() + ": an ingredient matches no item (empty tag?)");
                }
            }
        }
        finish(helper, "recipes", tested, problems);
    }

    /**
     * A placed Wrath Cage exposes Thaumaturge's essentia conduit capability (what tubes look up), takes Ira on its
     * wrath channel and refuses an aspect it has no channel for.
     */
    @GameTest(template = "empty")
    public static void wrath_cage_takes_essentia(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Optional<Block> cage = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("forbiddenmagic", "wrath_cage"));
        if (cage.isEmpty()) {
            helper.fail("forbiddenmagic:wrath_cage is not registered");
            return;
        }
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(rel, cage.get());
        BlockPos pos = helper.absolutePos(rel);
        IEssentiaConduit conduit = helper.getLevel().getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.UP);
        if (conduit == null) {
            helper.fail("the Wrath Cage has no essentia conduit capability, so tubes can't feed it");
            return;
        }
        Holder<IAspect> ira = aspect(helper, "forbiddenmagic", "ira");
        Holder<IAspect> aqua = aspect(helper, "thaumaturge", "aqua");
        if (!conduit.receivesOn(Direction.UP) || !conduit.connectsOn(Direction.UP)) {
            problems.add("Wrath Cage: tubes can't connect or push from above");
        }
        if (conduit.insert(ira, 5, Direction.UP, true) <= 0) {
            problems.add("Wrath Cage: refuses Ira (simulated)");
        }
        if (conduit.insert(ira, 5, Direction.UP, false) <= 0) {
            problems.add("Wrath Cage: refuses Ira");
        }
        if (conduit.insert(aqua, 5, Direction.UP, false) != 0) {
            problems.add("Wrath Cage: accepted Aqua, which has no channel");
        }
        if (conduit.extract(ira, 5, Direction.UP, false) != 0) {
            problems.add("Wrath Cage: gave essentia back out; it should be a sink");
        }
        finish(helper, "Wrath Cage checks", 1, problems);
    }

    /**
     * Every Forbidden Magic and Concilium item has aspects once Thaumaturge's aspect index is built (on the first
     * server tick; Aspect Interpreter fills the items nobody wrote aspects for). This is what scanning shows.
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void items_have_aspects(GameTestHelper helper) {
        Item stone = BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace("stone"));
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (AspectIndexAccess.of(stone).isEmpty()) {
                        throw new GameTestAssertException("waiting for Thaumaturge's aspect index");
                    }
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    int tested = 0;
                    for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                        if (OURS.contains(id.getNamespace())) {
                            tested++;
                            if (AspectIndexAccess.of(BuiltInRegistries.ITEM.get(id)).isEmpty()) {
                                problems.add(id + ": has no aspects");
                            }
                        }
                    }
                    report("items", tested, problems);
                    if (!problems.isEmpty()) {
                        throw new GameTestAssertException(problems.size() + " items without aspects (see the log)");
                    }
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ helpers

    private static List<RecipeHolder<?>> ours(ServerLevel level) {
        return level.getServer().getRecipeManager().getRecipes().stream()
                .filter(h -> OURS.contains(h.id().getNamespace()))
                .sorted((a, b) -> a.id().compareTo(b.id()))
                .toList();
    }

    private static ItemStack first(Ingredient ingredient) {
        return Arrays.stream(ingredient.getItems()).findFirst().map(ItemStack::copy).orElse(ItemStack.EMPTY);
    }

    private static ItemEnchantments enchantments(ItemStack stack) {
        return stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
    }

    private static String key(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    private static Holder<IAspect> aspect(GameTestHelper helper, String ns, String path) {
        return helper.getLevel().registryAccess().registryOrThrow(IAspect.REGISTRY_KEY)
                .getHolder(ResourceLocation.fromNamespaceAndPath(ns, path))
                .orElseThrow(() -> new GameTestAssertException("aspect " + ns + ":" + path + " is not registered"));
    }

    private static void report(String what, int tested, List<String> problems) {
        LOG.info("Pack test: {} {} tested, {} problems", tested, what, problems.size());
        for (String problem : problems) {
            LOG.error("Pack test: {}", problem);
        }
    }

    private static void finish(GameTestHelper helper, String what, int tested, List<String> problems) {
        report(what, tested, problems);
        if (tested == 0) {
            helper.fail("no " + what + " found to test");
        } else if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(problems.size() + " problems in " + what + " (see the log)");
        }
    }
}
