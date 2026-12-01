package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.infernalfurnace.InfernalBonus;
import dev.movingcastle.thaumichorizons.registry.THItems;
import dev.movingcastle.thaumichorizons.registry.THPlanarBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H8 step 2: Meat Nugget, Suicide Injection, Alternate Golem Bell research and recipe. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsSmallItemTests {
    private static final String BATCH = "horizons_h8_small";

    private HorizonsSmallItemTests() {
    }

    private static ResourceLocation th(String p) {
        return ResourceLocation.fromNamespaceAndPath("thaumichorizons", p);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void meat_nugget_is_food_a_meat_chunk_and_makes_a_triple_meat_treat(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var level = helper.getLevel();
        Item nugget = THPlanarBlocks.MEAT_NUGGET.get();
        var food = new ItemStack(nugget).get(net.minecraft.core.component.DataComponents.FOOD);
        if (food == null || food.nutrition() != 1 || Math.abs(food.saturation() - 0.2F) > 1e-6F) {
            problems.add("nugget food " + food);
        }
        if (!new ItemStack(nugget).is(TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath("thaumaturge", "meat_chunks")))) {
            problems.add("nugget not in thaumaturge:meat_chunks");
        }
        RecipeHolder<?> holder = level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumaturge", "triple_meat_treat")).orElse(null);
        if (holder == null || !(holder.value() instanceof CraftingRecipe recipe)) {
            problems.add("triple_meat_treat recipe missing");
        } else {
            CraftingInput grid = CraftingInput.of(2, 2, List.of(new ItemStack(nugget), new ItemStack(nugget), new ItemStack(nugget),
                    new ItemStack(Items.SUGAR)));
            if (!recipe.matches(grid, level)) {
                problems.add("three nuggets and sugar do not match the Triple Meat Treat");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void unidentifiable_meat_has_an_infernal_bonus_of_the_nugget(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var list = THPlanarBlocks.UNIDENTIFIABLE_MEAT.get().builtInRegistryHolder().getData(InfernalBonus.DATA_MAP);
        boolean found = list != null && list.stream().anyMatch(b -> Math.abs(b.chance() - 0.33f) < 1e-6f && b.count().getMinValue() == 1 && b.count().getMaxValue() == 1
                && b.items().stream().anyMatch(h -> h.is(th("meat_nugget"))));
        if (!found) {
            problems.add("no 0.33 x1 meat_nugget bonus on unidentifiable_meat: " + list);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void suicide_injection_kills_through_armour_and_keeps_the_stack(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = new net.neoforged.neoforge.common.util.FakePlayer(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("h8s".getBytes()), "h8s")) {
            @Override
            public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) {
                return false;   // FakePlayer is invulnerable by default; the item is what is under test
            }
        };
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.getInventory().armor.set(2, new ItemStack(Items.NETHERITE_CHESTPLATE));
        p.getInventory().armor.set(3, new ItemStack(Items.NETHERITE_HELMET));
        p.setHealth(p.getMaxHealth());
        ItemStack stack = new ItemStack(THItems.SUICIDE_INJECTION.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        try {
            var f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(p, 0);   // a fresh player has 3 s of spawn protection, which the suicide damage type does not bypass
        } catch (ReflectiveOperationException e) {
            problems.add("spawn protection field: " + e);
        }
        stack.use(helper.getLevel(), p, InteractionHand.MAIN_HAND);
        if (p.isAlive() || p.getHealth() > 0.0F) {
            problems.add("player survived, health " + p.getHealth());
        }
        if (stack.getCount() != 1) {
            problems.add("stack consumed: " + stack.getCount());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void alternate_golem_bell_research_and_recipe_exist(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var level = helper.getLevel();
        IResearchEntry e = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY).get(th("alternate_golem_bell"));
        if (e == null) {
            problems.add("research alternate_golem_bell missing");
        }
        RecipeHolder<?> holder = level.getRecipeManager().byKey(th("arcane_workbench/alternate_golem_bell")).orElse(null);
        if (holder == null) {
            problems.add("arcane recipe missing");
        } else {
            ItemStack out = holder.value().getResultItem(level.registryAccess());
            if (!BuiltInRegistries.ITEM.getKey(out.getItem()).equals(ResourceLocation.fromNamespaceAndPath("thaumaturge", "golem_bell"))) {
                problems.add("recipe result " + out);
            }
        }
        TestSupport.done(helper, problems);
    }
}
