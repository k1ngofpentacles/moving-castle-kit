package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.research.ResearchRequirement;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPaladin;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPontifex;
import dev.movingcastle.thaumicconcilium.item.PontifexHammer;
import dev.movingcastle.thaumicconcilium.item.PontifexRobe;
import dev.movingcastle.thaumicconcilium.item.ResearchHint;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.world.Chained;
import dev.movingcastle.thaumicconcilium.world.PontifexToggle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5a, cycle 4b: the Pontifex's hammer and robe, the toggle, the dye, the drop table and the research notes. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5aGearTests {
    private static final String BATCH = "phase5a_gear";

    private Phase5aGearTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static void wearSet(ServerPlayer player, int pieces) {
        List<ItemStack> set = List.of(new ItemStack(TCItems.PONTIFEX_HELM.get()), new ItemStack(TCItems.PONTIFEX_CHEST.get()),
                new ItemStack(TCItems.PONTIFEX_LEGS.get()), new ItemStack(TCItems.PONTIFEX_BOOTS.get()));
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            player.setItemSlot(slots[i], i < pieces ? set.get(i) : ItemStack.EMPTY);
        }
    }

    @GameTest(template = "big", batch = BATCH)
    public static void hammer_life_steal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "hammer");
        Vec3 at = helper.absoluteVec(new Vec3(5.5, 2, 5.5));
        player.moveTo(at.x, at.y, at.z);
        ItemStack hammer = new ItemStack(TCItems.PONTIFEX_HAMMER.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, hammer);
        player.setHealth(10.0F);
        Zombie near = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new Vec3(7.5, 2, 5.5));
        Zombie far = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new Vec3(12.5, 2, 5.5));
        float nearBefore = near.getHealth();
        float farBefore = far.getHealth();
        near.invulnerableTime = 0;
        int hurt = PontifexHammer.drain(helper.getLevel(), player, hammer);
        check(problems, hurt == 1, "the drain hurt " + hurt + " things, expected 1 (the zombie in range)");
        check(problems, near.getHealth() < nearBefore, "the zombie in range kept its health " + near.getHealth());
        check(problems, far.getHealth() == farBefore, "the zombie out of range lost health");
        check(problems, player.getHealth() == 12.0F, "the wielder has " + player.getHealth() + " health, expected 12 (healed 2)");
        check(problems, hammer.getDamageValue() == 2, "the hammer lost " + hammer.getDamageValue() + " durability, expected 2");
        check(problems, hammer.getMaxDamage() == 1000, "the hammer has " + hammer.getMaxDamage() + " uses, expected 1000");
        // negative: nothing near, nothing happens
        near.discard();
        int none = PontifexHammer.drain(helper.getLevel(), player, hammer);
        check(problems, none == 0 && player.getHealth() == 12.0F, "a drain with no victims healed the wielder");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void robe_drops_cultist_aggro(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "robeaggro");
        CrimsonPaladin cultist = helper.spawn(TCEntities.CRIMSON_PALADIN.get(), new Vec3(5.5, 2, 5.5));
        // baseline: a player without the set is taken as a target
        wearSet(player, 3);
        cultist.setTarget(player);
        check(problems, cultist.getTarget() == player, "a cultist would not target a player wearing only three pieces");
        cultist.setTarget(null);
        // the full set: the target is dropped
        wearSet(player, 4);
        cultist.setTarget(player);
        check(problems, cultist.getTarget() == null, "a cultist targeted a player in the full Pontifex set");
        // the Pontifex himself is not a plain cultist and still hunts
        CrimsonPontifex pontifex = helper.spawn(TCEntities.CRIMSON_PONTIFEX.get(), new Vec3(8.5, 2, 5.5));
        pontifex.setTarget(player);
        check(problems, pontifex.getTarget() == player, "the Pontifex stopped hunting a wearer of his robe");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void robe_toggle_state(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "robetoggle");
        wearSet(player, 3);
        check(problems, !PontifexToggle.toggle(player) && !PontifexToggle.isOn(player), "the toggle worked without the full set");
        wearSet(player, 4);
        check(problems, !PontifexToggle.isOn(player), "the toggle starts on");
        check(problems, PontifexToggle.toggle(player) && PontifexToggle.isOn(player), "the toggle did not switch on with the full set");
        check(problems, Chained.isChained(player), "switching on did not chain the wearer");
        check(problems, PontifexToggle.toggle(player) && !PontifexToggle.isOn(player), "the second press did not switch it off");
        // taking a piece off while on: the state is cleared by the tick check (modelled by set(false) as the tick would)
        PontifexToggle.toggle(player);
        wearSet(player, 2);
        check(problems, PontifexToggle.isOn(player) && !PontifexRobe.isFullSet(player), "test setup: state off after removing a piece");
        PontifexToggle.set(player, false);
        check(problems, !PontifexToggle.isOn(player), "set(false) left it on");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void robe_dye_result(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var level = helper.getLevel();
        ItemStack robe = new ItemStack(TCItems.PONTIFEX_CHEST.get());
        check(problems, robe.is(ItemTags.DYEABLE), "the robe is not in the dyeable tag");
        int base = DyedItemColor.getOrDefault(robe, 0);
        check(problems, (base & 0xFFFFFF) == PontifexRobe.DEFAULT_COLOR, "default colour " + Integer.toHexString(base));
        // the real crafting recipe: robe + a blue dye
        CraftingInput input = CraftingInput.of(2, 1, List.of(robe, new ItemStack(net.minecraft.world.item.Items.BLUE_DYE)));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        check(problems, recipe.isPresent(), "no crafting recipe dyes the robe");
        if (recipe.isPresent()) {
            ItemStack out = recipe.get().value().assemble(input, level.registryAccess());
            check(problems, out.is(TCItems.PONTIFEX_CHEST.get()), "the dye result is " + out);
            int colour = out.has(DataComponents.DYED_COLOR) ? out.get(DataComponents.DYED_COLOR).rgb() : -1;
            check(problems, colour != -1 && colour != base, "the dyed robe's colour is " + Integer.toHexString(colour));
            check(problems, (colour & 0xFF) > (base & 0xFF) + 40, "a blue-dyed robe gained no blue: " + Integer.toHexString(colour));
        }
        // negative: a hammer is not dyeable, a robe plus a non-dye is no recipe
        check(problems, !new ItemStack(TCItems.PONTIFEX_HAMMER.get()).is(ItemTags.DYEABLE), "the hammer is dyeable");
        check(problems, level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,
                CraftingInput.of(2, 1, List.of(robe, new ItemStack(net.minecraft.world.item.Items.STICK))), level).isEmpty(), "a stick dyes the robe");
        check(problems, DyeItem.byColor(DyeColor.BLUE) != null, "no blue dye item");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pontifex_drop_odds(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        java.util.Map<ResourceLocation, Integer> without = new java.util.HashMap<>();
        java.util.Map<ResourceLocation, Integer> with = new java.util.HashMap<>();
        for (int roll = 0; roll < 10; roll++) {
            without.merge(CrimsonPontifex.noteFor(roll, false), 1, Integer::sum);
            with.merge(CrimsonPontifex.noteFor(roll, true), 1, Integer::sum);
        }
        check(problems, without.getOrDefault(ResearchHint.MATERIAL_PEELER, 0) == 7, "without Witchery the Peeler note is " + without + ", expected 7 in 10");
        check(problems, without.getOrDefault(ResearchHint.PONTIFEX_HAMMER, 0) == 2, "hammer note " + without + ", expected 2 in 10");
        check(problems, without.getOrDefault(ResearchHint.PONTIFEX_ROBE, 0) == 1, "robe note " + without + ", expected 1 in 10");
        check(problems, without.size() == 3, "without Witchery there are " + without.size() + " kinds of note, expected 3");
        check(problems, with.getOrDefault(ResearchHint.MATERIAL_PEELER, 0) == 3 && with.size() == 4, "with Witchery " + with + ", expected the Peeler 3 and the spells note 4");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void notes_unlock_research(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var entries = helper.getLevel().registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        int tested = 0;
        for (ResourceLocation id : List.of(ResearchHint.PONTIFEX_HAMMER, ResearchHint.PONTIFEX_ROBE)) {
            IResearchEntry entry = entries.get(id);
            if (entry == null) {
                problems.add(id + ": entry missing");
                continue;
            }
            List<ResearchRequirement> obtain = entry.stages().get(0).obtain();
            check(problems, obtain.size() == 1, id + ": first stage has " + obtain.size() + " obtain requirements, expected the note");
            if (obtain.size() == 1) {
                check(problems, obtain.get(0).matches(ResearchHint.stack(id)), id + ": its own note does not satisfy the gate");
                ResourceLocation other = id.equals(ResearchHint.PONTIFEX_HAMMER) ? ResearchHint.PONTIFEX_ROBE : ResearchHint.PONTIFEX_HAMMER;
                check(problems, !obtain.get(0).matches(ResearchHint.stack(other)), id + ": the other note satisfies the gate");
                check(problems, !obtain.get(0).matches(new ItemStack(TCItems.RESEARCH_HINT.get())), id + ": a blank note satisfies the gate");
            }
            tested++;
        }
        check(problems, ResearchHint.exists(helper.getLevel().registryAccess(), ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "crimson_initiation")), "crimson_initiation entry missing");
        check(problems, tested == 2, "tested " + tested + " gated entries, expected 2");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pontifex_wears_his_gear(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        CrimsonPontifex pontifex = helper.spawn(TCEntities.CRIMSON_PONTIFEX.get(), new Vec3(1.5, 2, 1.5));
        pontifex.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(pontifex.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.COMMAND, null);
        check(problems, pontifex.getMainHandItem().is(TCItems.PONTIFEX_HAMMER.get()), "the Pontifex holds " + pontifex.getMainHandItem());
        check(problems, PontifexRobe.isFullSet(pontifex), "the Pontifex does not wear the full robe");
        TestSupport.done(helper, problems);
    }
}
