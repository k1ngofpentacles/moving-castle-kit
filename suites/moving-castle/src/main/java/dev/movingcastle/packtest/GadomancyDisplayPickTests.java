package dev.movingcastle.packtest;

import dev.movingcastle.gadomancy.DisplayHooks;
import dev.movingcastle.gadomancy.Gadomancy;
import dev.movingcastle.gadomancy.disguise.ArmorDisguiseRecipe;
import dev.movingcastle.gadomancy.disguise.Disguise;
import dev.movingcastle.gadomancy.disguise.DisguisePicks;
import dev.movingcastle.gadomancy.jar.StickyJarRecipe;
import dev.movingcastle.gadomancy.registry.GDataComponents;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Gadomancy GP4 (visual recipes): the book pages' pure picks (sticky jar twin by index, armour disguise pick, the four potions) and the
 * recipes' gate (display values only while the render-thread switch is on). Batch {@code gadomancy_g3} (jar) and {@code gadomancy_gear} (disguise)
 * as the two groups it extends.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyDisplayPickTests {
    private GadomancyDisplayPickTests() {
    }

    private static List<ItemStack> armour() {
        return List.of(new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.GOLDEN_CHESTPLATE), new ItemStack(Items.DIAMOND_CHESTPLATE),
                new ItemStack(Items.IRON_HELMET), new ItemStack(Items.GOLDEN_HELMET), new ItemStack(Items.LEATHER_BOOTS));
    }

    private static boolean seen(ItemStack s) {
        return !s.is(Items.DIAMOND_CHESTPLATE); // the one piece the "player" has not researched
    }

    @GameTest(batch = "gadomancy_g3", template = "empty")
    public static void sticky_page_output_follows_the_jar_shown(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(Gadomancy.id("arcane_workbench/sticky_jar")).orElse(null);
        if (holder == null || !(holder.value() instanceof StickyJarRecipe recipe)) {
            helper.fail("sticky jar recipe missing");
            return;
        }
        List<ItemStack> jars = List.of(recipe.getIngredients().get(0).getItems());
        if (jars.size() != 3) {
            problems.add("jar cell holds " + jars.size() + " jars");
        }
        for (long s = 0; s < 9 && jars.size() == 3; s++) {
            ItemStack out = StickyJarRecipe.displayOutput(jars, s);
            ItemStack want = jars.get((int) (s % 3));
            if (!out.is(want.getItem()) || !out.has(GDataComponents.STICKY.get()) || out.getCount() != 1) {
                problems.add("second " + s + ": " + out + " for " + want);
            }
        }
        // the gate: off the render thread the answer is the fixed result; on it, a sticky twin of one of the three jars
        ItemStack fixed = recipe.getResultItem(level.registryAccess());
        if (!fixed.is(net.minecraft.world.item.Items.AIR) && !fixed.has(GDataComponents.STICKY.get())) {
            problems.add("fixed result lost the mark: " + fixed);
        }
        DisplayHooks.setRenderThreadTest(() -> true);
        try {
            ItemStack shown = recipe.getResultItem(level.registryAccess());
            boolean oneOfJars = jars.stream().anyMatch(j -> shown.is(j.getItem()));
            if (!oneOfJars || !shown.has(GDataComponents.STICKY.get())) {
                problems.add("display result " + shown);
            }
        } finally {
            DisplayHooks.setRenderThreadTest(null);
        }
        ItemStack after = recipe.getResultItem(level.registryAccess());
        if (!ItemStack.isSameItemSameComponents(after, fixed)) {
            problems.add("the switch leaked: " + after + " vs " + fixed);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "gadomancy_gear", template = "empty")
    public static void gear_disguise_page_pick_same_slot_and_only_seen(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (long s = 0; s < 300; s++) {
            var p = DisguisePicks.pick(s, armour(), GadomancyDisplayPickTests::seen, false);
            if (p == null) {
                problems.add("no pick at " + s);
                break;
            }
            if (Disguise.armourSlot(p.centre()) != Disguise.armourSlot(p.disguise()) || ItemStack.isSameItemSameComponents(p.centre(), p.disguise())
                    || !seen(p.centre()) || !seen(p.disguise())) {
                problems.add("second " + s + ": " + p.centre() + " / " + p.disguise());
                break;
            }
            var again = DisguisePicks.pick(s, armour(), GadomancyDisplayPickTests::seen, false);
            if (again == null || !ItemStack.isSameItemSameComponents(again.centre(), p.centre()) || !ItemStack.isSameItemSameComponents(again.disguise(), p.disguise())) {
                problems.add("second " + s + " is not stable");
                break;
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "gadomancy_gear", template = "empty")
    public static void gear_disguise_transparent_page_cycles_the_four_potions(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<ItemStack> seenPotions = new ArrayList<>();
        for (long s = 0; s < 8; s++) {
            var p = DisguisePicks.pick(s, armour(), GadomancyDisplayPickTests::seen, true);
            if (p == null || !Disguise.isInvisibilityPotion(p.disguise()) || !seen(p.centre()) || Disguise.armourSlot(p.centre()) == null) {
                problems.add("second " + s + ": " + p);
                break;
            }
            if (s < 4) {
                seenPotions.add(p.disguise());
            } else if (!ItemStack.isSameItemSameComponents(p.disguise(), seenPotions.get((int) (s - 4)))) {
                problems.add("the cycle does not repeat at " + s);
            }
        }
        long distinct = seenPotions.stream().filter(a -> seenPotions.stream().filter(b -> ItemStack.isSameItemSameComponents(a, b)).count() == 1).count();
        boolean plainAndSplash = seenPotions.stream().anyMatch(s -> s.is(Items.POTION)) && seenPotions.stream().anyMatch(s -> s.is(Items.SPLASH_POTION));
        if (seenPotions.size() != 4 || distinct != 4 || !plainAndSplash) {
            problems.add("the four potions are " + seenPotions);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "gadomancy_gear", template = "empty")
    public static void gear_disguise_page_shows_the_pick_only_on_the_render_thread(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(Gadomancy.id("infusion/armor_disguise")).orElse(null);
        if (holder == null || !(holder.value() instanceof ArmorDisguiseRecipe recipe)) {
            helper.fail("armour disguise recipe missing");
            return;
        }
        ItemStack fixedCentre = recipe.resultItem();
        DisguisePicks.Pick fixed = new DisguisePicks.Pick(new ItemStack(Items.IRON_BOOTS), new ItemStack(Items.LEATHER_BOOTS));
        DisguisePicks.setPicker(t -> fixed);
        try {
            // switch off (server thread): the fixed example
            if (!recipe.resultItem().is(fixedCentre.getItem()) || recipe.catalyst().test(new ItemStack(Items.IRON_BOOTS))) {
                problems.add("the server thread saw the display pick");
            }
            DisplayHooks.setRenderThreadTest(() -> true);
            ItemStack shown = recipe.resultItem();
            var comp = recipe.components();
            ItemStack fifth = comp.size() == 5 && comp.get(4).getItems().length > 0 ? comp.get(4).getItems()[0] : ItemStack.EMPTY;
            var d = Disguise.of(shown);
            if (!shown.is(Items.IRON_BOOTS) || d == null || d.transparent() || !d.piece().is(Items.LEATHER_BOOTS)) {
                problems.add("result " + shown + " " + d);
            }
            if (!fifth.is(Items.LEATHER_BOOTS) || !recipe.catalyst().test(new ItemStack(Items.IRON_BOOTS))) {
                problems.add("fifth component " + fifth + " or catalyst disagree with the pick");
            }
        } finally {
            DisplayHooks.setRenderThreadTest(null);
            DisguisePicks.setPicker(null);
        }
        TestSupport.done(helper, problems);
    }
}
