package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.warp.WarpHelper;
import com.leclowndu93150.thaumaturge.api.warp.WarpType;
import dev.movingcastle.thaumicbases.item.TobaccoItem.Flavour;
import dev.movingcastle.thaumicbases.registry.TBItems;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.integration.thaumicbases.DopeSquid;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumichorizons.vat.CreatureInfusionRecipe;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** U-3: the Dope Squid (entity numbers, taming and orders, the pulse, following, saving, loot, vat recipe, research). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseU3SquidTests {
    private static final String BATCH = "phaseu3_squid";

    private PhaseU3SquidTests() {
    }

    private static ItemStack leaves(int n) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumicbases", "tobacco_leaves")), n);
    }

    private static ItemStack powder(Flavour f) {
        return new ItemStack(TBItems.POWDERS.get(f).get());
    }

    private static DopeSquid squid(GameTestHelper helper, Vec3 rel) {
        ServerLevel level = helper.getLevel();
        DopeSquid s = (DopeSquid) TCEntities.DOPE_SQUID.get().create(level);
        Vec3 at = helper.absoluteVec(rel);
        s.moveTo(at.x, at.y, at.z);
        level.addFreshEntity(s);
        return s;
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer p = TestSupport.player(helper, name);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        p.moveTo(at.x, at.y, at.z);
        return p;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void type_numbers_and_no_breeding(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        DopeSquid s = squid(helper, new Vec3(2.5, 1, 2.5));
        if (s.getMaxHealth() != 30.0F) {
            problems.add("max health " + s.getMaxHealth());
        }
        if (Math.abs(s.getBbWidth() - 0.95F) > 1e-4 || Math.abs(s.getBbHeight() - 0.95F) > 1e-4) {
            problems.add("size " + s.getBbWidth() + " x " + s.getBbHeight());
        }
        if (s.getType().getCategory() != MobCategory.CREATURE) {
            problems.add("category " + s.getType().getCategory());
        }
        if (s.causeFallDamage(20.0F, 1.0F, helper.getLevel().damageSources().fall())) {
            problems.add("takes fall damage");
        }
        if (s.getBreedOffspring(helper.getLevel(), s) != null || s.isFood(new ItemStack(Items.WHEAT))) {
            problems.add("breedable");
        }
        if (TCItems.DOPE_SQUID_SPAWN_EGG == null || !BuiltInRegistries.ITEM.containsKey(ThaumicConcilium.id("dope_squid_spawn_egg"))) {
            problems.add("no spawn egg");
        }
        if (s.goalCount() != 1) {
            problems.add("goals " + s.goalCount());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void leaves_tame_sit_and_heal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        DopeSquid s = squid(helper, new Vec3(2.5, 1, 2.5));
        ServerPlayer p = player(helper, "u3tame");
        p.setItemInHand(InteractionHand.MAIN_HAND, leaves(2));
        s.mobInteract(p, InteractionHand.MAIN_HAND);
        if (!s.isTame() || !p.getUUID().equals(s.getOwnerUUID())) {
            problems.add("not tamed to the player");
        }
        if (!s.isOrderedToSit()) {
            problems.add("not ordered to sit");
        }
        if (p.getMainHandItem().getCount() != 1) {
            problems.add("leaves left " + p.getMainHandItem().getCount());
        }
        s.setHealth(10.0F);
        s.mobInteract(p, InteractionHand.MAIN_HAND);
        if (Math.abs(s.getHealth() - 15.0F) > 1e-4) {
            problems.add("health after a leaf " + s.getHealth());
        }
        // 1:1 quirk: the owner feeding leaves also toggles sitting (the original's interact order).
        if (p.getMainHandItem().getCount() != 0) {
            problems.add("leaves left after second " + p.getMainHandItem().getCount());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void owner_orders_powder_and_sitting(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        DopeSquid s = squid(helper, new Vec3(2.5, 1, 2.5));
        ServerPlayer owner = player(helper, "u3own");
        ServerPlayer other = player(helper, "u3other");
        s.tame(owner);
        other.setItemInHand(InteractionHand.MAIN_HAND, powder(Flavour.FIGHTING));
        s.mobInteract(other, InteractionHand.MAIN_HAND);
        other.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        s.mobInteract(other, InteractionHand.MAIN_HAND);
        if (!s.flavour().isEmpty() || s.isInSittingPose()) {
            problems.add("a non-owner changed the squid");
        }
        owner.setItemInHand(InteractionHand.MAIN_HAND, powder(Flavour.FIGHTING));
        s.mobInteract(owner, InteractionHand.MAIN_HAND);
        if (s.flavour().getItem() != powder(Flavour.FIGHTING).getItem() || s.flavour().getCount() != 1 || s.isInSittingPose()) {
            problems.add("powder did not set the flavour");
        }
        if (owner.getMainHandItem().getCount() != 1) {
            problems.add("powder was consumed");
        }
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        s.mobInteract(owner, InteractionHand.MAIN_HAND);
        if (!s.isInSittingPose() || !s.isOrderedToSit()) {
            problems.add("other item did not sit it");
        }
        s.mobInteract(owner, InteractionHand.MAIN_HAND);
        if (s.isInSittingPose() || s.isOrderedToSit()) {
            problems.add("other item did not stand it");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pulse_smokes_for_ten_warp(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        DopeSquid s = squid(helper, new Vec3(2.5, 1, 2.5));
        ServerPlayer p = player(helper, "u3pulse");
        s.tame(p);
        s.setFlavour(powder(Flavour.FIGHTING));
        WarpHelper.addWarp(p, 9, WarpType.TEMPORARY);
        s.smokeFor(p);
        if (WarpHelper.getWarp(p).get(WarpType.TEMPORARY) != 9 || p.hasEffect(MobEffects.DAMAGE_BOOST)) {
            problems.add("pulse with 9 warp did something");
        }
        WarpHelper.addWarp(p, 1, WarpType.TEMPORARY);
        s.smokeFor(p);
        var boost = p.getEffect(MobEffects.DAMAGE_BOOST);
        if (boost == null || boost.getAmplifier() != 1) {
            problems.add("no Strength II");
        }
        if (WarpHelper.getWarp(p).get(WarpType.TEMPORARY) != 0) {
            problems.add("temp warp left " + WarpHelper.getWarp(p).get(WarpType.TEMPORARY));
        }
        // No flavour: nothing to smoke, the 10 warp still goes (1:1).
        DopeSquid plain = squid(helper, new Vec3(3.5, 1, 3.5));
        WarpHelper.addWarp(p, 12, WarpType.TEMPORARY);
        plain.smokeFor(p);
        if (WarpHelper.getWarp(p).get(WarpType.TEMPORARY) != 2) {
            problems.add("flavourless pulse left " + WarpHelper.getWarp(p).get(WarpType.TEMPORARY));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void sitting_does_not_charge_and_standing_does(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        DopeSquid standing = squid(helper, new Vec3(2.5, 1, 2.5));
        standing.tickCount = DopeSquid.PULSE;
        standing.aiStep();
        if (standing.charge != 9) {
            problems.add("standing charge " + standing.charge);
        }
        DopeSquid sitting = squid(helper, new Vec3(4.5, 1, 4.5));
        sitting.setInSittingPose(true);
        sitting.tickCount = DopeSquid.PULSE;
        sitting.aiStep();
        if (sitting.charge != 0) {
            problems.add("sitting charge " + sitting.charge);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void follows_and_teleports_beyond_fifteen(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        DopeSquid s = squid(helper, new Vec3(2.5, 1, 2.5));
        ServerPlayer p = player(helper, "u3follow");
        p.moveTo(s.getX() + 10.0, s.getY(), s.getZ());
        s.setRandomMotionSpeed(1.0F);
        s.follow(p);
        if (s.getDeltaMovement().x <= 0.0) {
            problems.add("did not steer towards the owner " + s.getDeltaMovement());
        }
        p.moveTo(s.getX() + 20.0, s.getY(), s.getZ());
        s.follow(p);
        if (Math.abs(s.getX() - p.getX()) > 1.0 || Math.abs(s.getY() - p.getY()) > 1.0 || Math.abs(s.getZ() - p.getZ()) > 1.0) {
            problems.add("did not teleport within 1 of the owner: " + s.position() + " vs " + p.position());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void flavour_saves_and_loads_as_tobacco(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        DopeSquid s = squid(helper, new Vec3(2.5, 1, 2.5));
        s.setFlavour(powder(Flavour.WISPY));
        CompoundTag tag = new CompoundTag();
        s.saveWithoutId(tag);
        if (!tag.contains("Tobacco", 10)) {
            problems.add("no Tobacco tag");
        }
        DopeSquid back = (DopeSquid) TCEntities.DOPE_SQUID.get().create(level);
        back.load(tag);
        if (back.flavour().getItem() != powder(Flavour.WISPY).getItem()) {
            problems.add("flavour after load " + back.flavour());
        }
        DopeSquid empty = squid(helper, new Vec3(4.5, 1, 4.5));
        CompoundTag t2 = new CompoundTag();
        empty.saveWithoutId(t2);
        if (t2.contains("Tobacco")) {
            problems.add("an unset flavour was saved");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 400)
    public static void loot_is_ink_one_to_three_plus_looting(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        DopeSquid s = squid(helper, new Vec3(2.5, 1, 2.5));
        if (!s.getType().getDefaultLootTable().location().equals(ThaumicConcilium.id("entities/dope_squid"))) {
            problems.add("loot table " + s.getType().getDefaultLootTable().location());
        }
        LootTable table = level.getServer().reloadableRegistries().getLootTable(s.getType().getDefaultLootTable());
        ServerPlayer killer = TestSupport.player(helper, "u3loot");
        for (int looting : new int[] {0, 2}) {
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            if (looting > 0) {
                sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING), looting);
            }
            killer.setItemSlot(EquipmentSlot.MAINHAND, sword);
            Set<Integer> counts = new HashSet<>();
            Set<String> kinds = new HashSet<>();
            for (int i = 0; i < 1500; i++) {
                LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, s)
                        .withParameter(LootContextParams.ORIGIN, s.position())
                        .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(killer))
                        .withParameter(LootContextParams.ATTACKING_ENTITY, killer)
                        .create(LootContextParamSets.ENTITY);
                int total = 0;
                for (ItemStack st : table.getRandomItems(params)) {
                    kinds.add(BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
                    total += st.getCount();
                }
                counts.add(total);
            }
            Set<Integer> want = looting == 0 ? Set.of(1, 2, 3) : Set.of(3, 4, 5);
            if (!counts.equals(want) || !kinds.equals(Set.of("minecraft:ink_sac"))) {
                problems.add("looting " + looting + ": counts " + counts + ", drops " + kinds + ", want " + want);
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vat_recipe_and_display_load(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(ThaumicConcilium.id("creature_infusion/dope_squid"));
        if (holder.isEmpty() || !(holder.get().value() instanceof CreatureInfusionRecipe recipe)) {
            problems.add("no creature_infusion/dope_squid recipe");
        } else {
            if (recipe.components().size() != 10) {
                problems.add("components " + recipe.components().size());
            }
            if (recipe.instability() != 4) {
                problems.add("instability " + recipe.instability());
            }
            var amounts = new ArrayList<String>();
            recipe.aspects().forEach(a -> amounts.add(a.aspect().getPath() + a.amount()));
            if (!amounts.equals(List.of("herba64", "praecantatio64", "humanus32", "volatus64"))) {
                problems.add("aspects " + amounts);
            }
            if (recipe.species().isEmpty() || !recipe.species().get().input().equals(ResourceLocation.withDefaultNamespace("squid"))
                    || !recipe.species().get().output().equals(ThaumicConcilium.id("dope_squid"))) {
                problems.add("species " + recipe.species());
            }
            Flavour[] order = {null, Flavour.ELDRITCH, Flavour.FIGHTING, Flavour.HUNGER, Flavour.KNOWLEDGE, null, Flavour.MINING,
                    Flavour.SANITY, Flavour.TAINTED, Flavour.WISPY};
            for (int i = 0; i < order.length && i < recipe.components().size(); i++) {
                var ing = recipe.components().get(i);
                if (order[i] == null) {
                    if (ing.getItems().length == 0) {
                        problems.add("component " + i + " is empty");
                    }
                } else if (!ing.test(powder(order[i]))) {
                    problems.add("component " + i + " is not " + order[i]);
                }
            }
        }
        if (level.getRecipeManager().byKey(ThaumicConcilium.id("infusion/display_dope_squid")).isEmpty()) {
            problems.add("no display recipe");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void research_entry_and_lang_exist(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var research = level.registryAccess().registry(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY).orElse(null);
        var entry = research == null ? null : research.get(ThaumicConcilium.id("dope_squid"));
        if (entry == null) {
            problems.add("no research entry dope_squid");
        } else {
            if (entry.column() != 11 || entry.row() != -2 || entry.complexity() != 2) {
                problems.add("cell " + entry.column() + "," + entry.row() + " cx " + entry.complexity());
            }
            if (entry.stages().size() != 2 || entry.stages().get(0).warp() != 1) {
                problems.add("stages " + entry.stages().size() + ", warp " + entry.stages().get(0).warp());
            }
            if (!entry.stages().get(1).recipes().contains(ThaumicConcilium.id("infusion/display_dope_squid"))) {
                problems.add("last stage has no display recipe");
            }
            Set<String> parents = new HashSet<>();
            entry.parents().forEach(pp -> parents.add(pp.id().toString()));
            for (String want : List.of("thaumicconcilium:thaumic_horizons", "thaumichorizons:infusion_vat", "thaumicbases:tobacco_eldritch",
                    "thaumicbases:tobacco_wispy", "thaumicbases:tobacco_angry", "thaumicbases:tobacco_mining", "thaumicbases:tobacco_wisdom",
                    "thaumicbases:tobacco_tainted", "thaumicbases:tobacco_saturating", "thaumicbases:tobacco_sanity")) {
                if (!parents.contains(want)) {
                    problems.add("missing parent " + want);
                }
            }
        }
        for (String key : List.of("research.thaumicconcilium.dope_squid.title", "research.thaumicconcilium.dope_squid.stage_0",
                "research.thaumicconcilium.dope_squid.stage_1", "entity.thaumicconcilium.dope_squid", "item.thaumicconcilium.dope_squid_spawn_egg")) {
            if (!langHas(key)) {
                problems.add("lang key missing: " + key);
            }
        }
        TestSupport.done(helper, problems);
    }

    private static boolean langHas(String key) {
        try {
            var path = net.neoforged.fml.ModList.get().getModFileById("thaumicconcilium").getFile().findResource("assets/thaumicconcilium/lang/en_us.json");
            var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject();
            return json.has(key);
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }
}
