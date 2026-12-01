package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.block.FleshCrucibleBlockEntity;
import dev.movingcastle.thaumicconcilium.entity.mob.MadThaumaturge;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.world.CrimsonState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5b cycle 3: the Flesh Crucible (sip, smelt, burn, the 64 cap, the 10 tick rate limit, the recipe). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5bCrucibleTests {
    private static final String BATCH = "phase5b_crucible";

    private Phase5bCrucibleTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static FleshCrucibleBlockEntity place(GameTestHelper helper, BlockPos rel, int amount) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(rel);
        level.setBlock(pos, TCBlocks.FLESH_CRUCIBLE.get().defaultBlockState(), 3);
        FleshCrucibleBlockEntity be = (FleshCrucibleBlockEntity) level.getBlockEntity(pos);
        be.setAmount(amount);
        return be;
    }

    /** Goes through the block's own hook, as a creature standing in it does. */
    private static void stand(GameTestHelper helper, FleshCrucibleBlockEntity be, Entity entity) {
        ServerLevel level = helper.getLevel();
        level.getBlockState(be.getBlockPos()).entityInside(level, be.getBlockPos(), entity);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crucible_sip(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        FleshCrucibleBlockEntity be = place(helper, new BlockPos(1, 1, 1), 5);
        ServerPlayer p = TestSupport.player(helper, "sip");
        CrimsonState.addFlesh(p, 3);
        stand(helper, be, p);
        check(problems, CrimsonState.get(p).fleshAmount() == 2, "sip left flesh " + CrimsonState.get(p).fleshAmount() + ", expected 2");
        check(problems, be.amount() == 4, "sip left aspect " + be.amount() + ", expected 4");
        stand(helper, be, p);   // trunk T1: a sip is every tick, no cooldown
        check(problems, CrimsonState.get(p).fleshAmount() == 1 && be.amount() == 3,
                "a second sip in the same tick gave flesh " + CrimsonState.get(p).fleshAmount() + " aspect " + be.amount() + ", expected 1 and 3");
        CrimsonState.addFlesh(p, 1);
        be.setAmount(4);
        ServerPlayer clean = TestSupport.player(helper, "sipclean");
        stand(helper, be, clean);
        check(problems, be.amount() == 4 && clean.getHealth() == clean.getMaxHealth(), "a player without flesh sipped or was hurt");
        FleshCrucibleBlockEntity empty = place(helper, new BlockPos(3, 1, 1), 0);
        stand(helper, empty, p);
        check(problems, CrimsonState.get(p).fleshAmount() == 2, "sipping from an empty crucible still cost flesh");
        helper.runAfterDelay(1, () -> {
            stand(helper, be, p);
            check(problems, CrimsonState.get(p).fleshAmount() == 1 && be.amount() == 3,
                    "the next tick's sip gave flesh " + CrimsonState.get(p).fleshAmount() + " aspect " + be.amount());
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crucible_smelt_and_cap(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        FleshCrucibleBlockEntity be = place(helper, new BlockPos(1, 1, 1), 10);
        MadThaumaturge mad = TCEntities.MAD_THAUMATURGE.get().create(level);
        mad.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1.2, 1.5)));
        level.addFreshEntity(mad);
        stand(helper, be, mad);
        check(problems, mad.isRemoved(), "the Mad Thaumaturge was not smelted");
        check(problems, be.amount() == 12, "smelting gave aspect " + be.amount() + ", expected 12");
        check(problems, level.getBlockState(be.getBlockPos()).is(TCBlocks.FLESH_CRUCIBLE.get()), "the smelt changed the block to " + level.getBlockState(be.getBlockPos()));
        FleshCrucibleBlockEntity near = place(helper, new BlockPos(3, 1, 1), 63);
        MadThaumaturge mad2 = TCEntities.MAD_THAUMATURGE.get().create(level);
        mad2.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1.2, 1.5)));
        level.addFreshEntity(mad2);
        stand(helper, near, mad2);
        check(problems, near.amount() == 64, "smelting at 63 gave " + near.amount() + ", expected the cap 64");
        near.setAmount(500);
        check(problems, near.amount() == 64, "the store accepted " + near.amount() + " above the cap");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crucible_burns_others(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        FleshCrucibleBlockEntity be = place(helper, new BlockPos(1, 1, 1), 5);
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1.2, 1.5)));
        level.addFreshEntity(zombie);
        float before = zombie.getHealth();
        stand(helper, be, zombie);
        float after = zombie.getHealth();
        // The burn is 1 damage, less the zombie's armour (its own damage reduction, so the exact figure is not the block's).
        check(problems, after < before && after >= before - 1.0F, "a zombie took " + (before - after) + " damage, expected about 1");
        check(problems, be.amount() == 5, "a zombie changed the aspect to " + be.amount());
        zombie.invulnerableTime = 0;
        zombie.hurtTime = 0;
        stand(helper, be, zombie);
        check(problems, zombie.getHealth() == after, "a second burn in the same tick was not rate limited");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crucible_recipe_present(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var recipes = helper.getLevel().getServer().getRecipeManager();
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "infusion/flesh_crucible");
        check(problems, recipes.byKey(id).isPresent(), "the Flesh Crucible infusion recipe is not loaded");
        TestSupport.done(helper, problems);
    }

    /** Park decision P2a: one arcane recipe, any wear of Thaumaturge's Primordial Pearl -> 3 motes; the pearl's own remainder (one wear on) comes back. */
    @GameTest(template = "empty", batch = BATCH)
    public static void pearl_breaks_into_motes_and_comes_back_worn(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var level = helper.getLevel();
        var holder = level.getServer().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "arcane_workbench/primordial_mote")).orElse(null);
        check(problems, holder != null, "the pearl recipe is not loaded");
        if (holder != null) {
            var out = holder.value().getResultItem(level.registryAccess());
            check(problems, out.getCount() == 3 && out.is(dev.movingcastle.thaumicconcilium.registry.TCItems.PRIMORDIAL_MOTE.get()), "the recipe gives " + out);
            check(problems, holder.value() instanceof com.leclowndu93150.thaumaturge.api.recipe.ResearchGated gated
                    && gated.researchGate().isPresent()
                    && gated.researchGate().get().entry().equals(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "flesh_crucible")),
                    "the recipe is not gated on the flesh_crucible entry");
            for (int wear : new int[] {0, 5, 7}) {
                var pearl = new net.minecraft.world.item.ItemStack(com.leclowndu93150.thaumaturge.registry.TTItems.PRIMORDIAL_PEARL.get());
                pearl.setDamageValue(wear);
                check(problems, holder.value().getIngredients().size() == 1 && holder.value().getIngredients().get(0).test(pearl),
                        "a pearl with wear " + wear + " does not match the ingredient");
                var back = pearl.getCraftingRemainingItem();
                if (wear < 7) {
                    check(problems, back.is(pearl.getItem()) && back.getDamageValue() == wear + 1, "the remainder of wear " + wear + " is " + back + " (" + back.getDamageValue() + ")");
                } else {
                    check(problems, back.isEmpty(), "a fully worn pearl leaves " + back);
                }
            }
            // the recipe class hands remainders through the input items' own (ArcaneCraftingRecipe.getRemainingItems)
            check(problems, holder.value() instanceof com.leclowndu93150.thaumaturge.content.recipe.workbench.ArcaneCraftingRecipe,
                    "the recipe is not an ArcaneCraftingRecipe: " + holder.value().getClass());
        }
        TestSupport.done(helper, problems);
    }

    /** The infusion needs the three motes and its own research, and nothing else (moved here from the parked Vessel tests, 0.26.0). */
    @GameTest(template = "empty", batch = BATCH)
    public static void flesh_crucible_needs_only_motes_and_its_research(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "recipe/infusion/flesh_crucible.json");
        try (var in = helper.getLevel().getServer().getResourceManager().getResource(id).orElseThrow().open()) {
            com.google.gson.JsonObject json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject();
            int motes = 0;
            for (var e : json.getAsJsonArray("components")) {
                if (e.getAsJsonObject().has("item") && e.getAsJsonObject().get("item").getAsString().equals("thaumicconcilium:primordial_mote")) {
                    motes++;
                }
            }
            check(problems, motes == 3, "components hold " + motes + " motes, want 3");
            check(problems, json.getAsJsonObject("research").get("entry").getAsString().equals("thaumicconcilium:flesh_crucible"), "the recipe is gated on " + json.get("research"));
            for (String key : json.keySet()) {
                check(problems, List.of("type", "catalyst", "components", "aspects", "instability", "research", "result", "neoforge:conditions").contains(key), "unexpected recipe key " + key);
            }
        } catch (Exception e) {
            problems.add("could not read the Flesh Crucible recipe: " + e);
        }
        TestSupport.done(helper, problems);
    }
}
