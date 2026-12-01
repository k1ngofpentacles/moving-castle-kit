package dev.movingcastle.packtest;

import com.breakinblocks.neovitae.api.NeoVitaeAPI;
import com.breakinblocks.neovitae.api.soul.AnimaTicket;
import com.breakinblocks.neovitae.api.soul.IAnima;
import com.breakinblocks.neovitae.common.datacomponent.Binding;
import com.breakinblocks.neovitae.common.datacomponent.NVDataComponents;
import com.breakinblocks.neovitae.common.datamap.BloodOrb;
import com.breakinblocks.neovitae.common.datamap.NVDataMaps;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.visfox.forbiddenreforged.integration.neovitae.BloodRods;
import dev.visfox.forbiddenreforged.integration.neovitae.NeoVitaeContent;
import dev.visfox.forbiddenreforged.integration.neovitae.NeoVitaeEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Forbidden Magic on Neo Vitae (the Blood Magic family): recipes, research and items are present, the blood rod drains
 * and recharges through the soul network, the Blood Seal caps it, and the rapier does its work. Skipped
 * (and passing) without Neo Vitae. Batch {@code fm_bloodmagic}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmBloodMagicTests {
    private static final String NS = "forbiddenmagic";

    private FmBloodMagicTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static IAnima network(UUID owner) {
        return NeoVitaeAPI.getInstance().getAnima(owner);
    }

    private static void setLp(UUID owner, int amount) {
        network(owner).set(AnimaTicket.create(amount), Integer.MAX_VALUE);
    }

    private static ItemStack bloodWand(String rod, UUID owner, String cap) {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.caps().get(ResourceLocation.parse(cap)),
                TTWandParts.rods().get(id(rod)), false);
        wand.set(NVDataComponents.BINDING.get(), new Binding(owner, "owner"));
        return wand;
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (var primal : TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    /** The items, effects, ritual, orb stats, recipes and research entries exist. */
    @GameTest(template = "empty", batch = "fm_bloodmagic")
    public static void content_present(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        for (String item : new String[]{"bloodwell", "boundwell", "eldritch_blood_orb", "blood_rapier",
                "blood_rod", "blood_inert_rod", "blood_staff_rod", "alchemical_cap"}) {
            if (!BuiltInRegistries.ITEM.containsKey(id(item))) {
                problems.add("item " + item + " missing");
            }
        }
        for (String effect : new String[]{"blood_seal"}) {
            if (!BuiltInRegistries.MOB_EFFECT.containsKey(id(effect))) {
                problems.add("effect " + effect + " missing");
            }
        }
        var rituals = com.breakinblocks.neovitae.ritual.RitualRegistry.getRitualRegistry();
        if (!rituals.containsKey(id("sanity"))) {
            problems.add("ritual sanity missing");
        }
        BloodOrb orb = BuiltInRegistries.ITEM.wrapAsHolder(NeoVitaeContent.ELDRITCH_BLOOD_ORB.get()).getData(NVDataMaps.BLOOD_ORB_STATS);
        if (orb == null || orb.tier() != 6 || orb.animaCapacity() != 80000000) {
            problems.add("eldritch orb stats wrong: " + orb);
        }
        var recipes = helper.getLevel().getServer().getRecipeManager();
        for (String r : new String[]{"infusion/blood_inert_rod", "infusion/alchemical_cap", "infusion/blood_rapier",
                "infusion/eldritch_blood_orb", "arcane_workbench/blood_staff_rod", "arcane_workbench/bloodwell",
                "ara_vitae/blood_rod", "array/boundwell"}) {
            if (recipes.byKey(id(r)).isEmpty()) {
                problems.add("recipe " + r + " not loaded");
            }
        }
        var research = helper.getLevel().registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        for (String e : new String[]{"bloodmagic", "rod_blood", "rod_blood_staff", "cap_alchemical", "bloodwell", "bloodrapier", "eldritchorb"}) {
            if (research.get(id(e)) == null) {
                problems.add("research " + e + " missing");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The blood wand pays the owner's network 5 LP per centivis (4 with the alchemical cap) and gains vis; with no LP it takes the carrier's health. */
    @GameTest(template = "empty", batch = "fm_bloodmagic")
    public static void blood_rod_drain_and_recharge(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer carrier = TestSupport.player(helper, "blood");
        UUID owner = UUID.nameUUIDFromBytes("blood-owner".getBytes());
        ItemStack wand = bloodWand("blood", owner, "thaumaturge:iron");
        setLp(owner, 100000);
        int vis0 = totalVis(wand);
        BloodRods.refill(wand, carrier, false);
        int gained = totalVis(wand) - vis0;
        int paid = 100000 - network(owner).getCurrentEV();
        if (gained != 600) {
            problems.add("wand gained " + gained + " centivis, expected 600");
        }
        if (paid != 6 * 100 * 5) {
            problems.add("wand paid " + paid + " LP, expected 3000");
        }
        // alchemical cap: 4 LP per centivis
        ItemStack capped = bloodWand("blood", owner, "forbiddenmagic:alchemical");
        setLp(owner, 100000);
        BloodRods.refill(capped, carrier, false);
        int cappedPaid = 100000 - network(owner).getCurrentEV();
        if (cappedPaid != 6 * 100 * 4) {
            problems.add("capped wand paid " + cappedPaid + " LP, expected 2400");
        }
        // no LP: health pays, 3 points for the first primal, then it stops
        ItemStack hungry = bloodWand("blood", owner, "thaumaturge:iron");
        setLp(owner, 0);
        carrier.setHealth(20.0F);
        int before = totalVis(hungry);
        BloodRods.refill(hungry, carrier, false);
        if (totalVis(hungry) - before != 100 || Math.abs(carrier.getHealth() - 17.0F) > 0.01F) {
            problems.add("health fallback: vis +" + (totalVis(hungry) - before) + ", health " + carrier.getHealth());
        }
        // at 6 hearts-or-less (6 points) the wand stops
        carrier.setHealth(6.0F);
        int before2 = totalVis(hungry);
        BloodRods.refill(hungry, carrier, false);
        if (totalVis(hungry) != before2 || carrier.getHealth() != 6.0F) {
            problems.add("wand should have stopped at 6 health");
        }
        // staff: full vis capacity is 50, refills the same way
        ItemStack staff = bloodWand("blood_staff", owner, "thaumaturge:iron");
        setLp(owner, 100000);
        BloodRods.refill(staff, carrier, true);
        if (totalVis(staff) != 600) {
            problems.add("staff gained " + totalVis(staff));
        }
        TestSupport.done(helper, problems);
    }

    /** With Blood Seal a network can only fall; without it the cap releases. */
    @GameTest(template = "empty", batch = "fm_bloodmagic")
    public static void blood_seal_caps_the_network(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        UUID owner = UUID.nameUUIDFromBytes("seal-owner".getBytes());
        setLp(owner, 1000);
        NeoVitaeEvents.clearSeal(owner);
        NeoVitaeEvents.blockGain(owner);                       // records 1000
        network(owner).add(AnimaTicket.create(500), Integer.MAX_VALUE);
        NeoVitaeEvents.blockGain(owner);
        if (network(owner).getCurrentEV() != 1000) {
            problems.add("gain not blocked: " + network(owner).getCurrentEV());
        }
        network(owner).syphon(AnimaTicket.create(300));
        NeoVitaeEvents.blockGain(owner);                       // records 700
        network(owner).add(AnimaTicket.create(50), Integer.MAX_VALUE);
        NeoVitaeEvents.blockGain(owner);
        if (network(owner).getCurrentEV() != 700) {
            problems.add("cap didn't follow the fall: " + network(owner).getCurrentEV());
        }
        NeoVitaeEvents.clearSeal(owner);
        TestSupport.done(helper, problems);
    }

    /** The Bloodthorn (Botania and Neo Vitae): recipe loaded, and a 360-mana flower weakens a nearby zombie for 40 mana, not a player. */
    @GameTest(template = "empty", batch = "fm_bloodmagic")
    public static void bloodthorn(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("neovitae") || !ModList.get().isLoaded("botania")) {
            TestSupport.done(helper, problems);
            return;
        }
        if (helper.getLevel().getServer().getRecipeManager().byKey(id("ara_vitae/bloodthorn")).isEmpty()) {
            problems.add("recipe ara_vitae/bloodthorn not loaded");
        }
        var pos = new net.minecraft.core.BlockPos(2, 1, 2);
        helper.setBlock(pos, dev.visfox.forbiddenreforged.integration.botania.BloodthornFlower.BLOCK.get().defaultBlockState());
        var be = (dev.visfox.forbiddenreforged.integration.botania.BloodthornFlower.BloodthornBlockEntity) helper.getBlockEntity(pos);
        if (be == null) {
            problems.add("no block entity");
            TestSupport.done(helper, problems);
            return;
        }
        be.addMana(360);
        Mob zombie = EntityType.ZOMBIE.create(helper.getLevel());
        zombie.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
        helper.getLevel().addFreshEntity(zombie);
        for (int i = 0; i < 10; i++) {
            be.tickFlower();
        }
        var weak = zombie.getEffect(net.minecraft.world.effect.MobEffects.WEAKNESS);
        if (weak == null || weak.getAmplifier() != 2) {
            problems.add("zombie not weakened III: " + weak);
        }
        if (be.getMana() != 320) {
            problems.add("mana " + be.getMana() + ", expected 320");
        }
        TestSupport.done(helper, problems);
    }

    /** The rapier takes a quarter of a player's network (at least 4000) and seals it. */
    @GameTest(template = "empty", batch = "fm_bloodmagic")
    public static void rapier_drains_and_seals(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer attacker = TestSupport.player(helper, "rapier");
        ServerPlayer victim = TestSupport.player(helper, "victim");
        ItemStack rapier = new ItemStack(NeoVitaeContent.BLOOD_RAPIER.get());
        setLp(victim.getUUID(), 40000);
        rapier.getItem().hurtEnemy(rapier, victim, attacker);
        if (network(victim.getUUID()).getCurrentEV() != 30000) {
            problems.add("rapier left " + network(victim.getUUID()).getCurrentEV() + " LP, expected 30000");
        }
        if (!victim.hasEffect(NeoVitaeContent.BLOOD_SEAL)) {
            problems.add("rapier didn't apply Blood Seal");
        }
        setLp(victim.getUUID(), 8000);
        rapier.getItem().hurtEnemy(rapier, victim, attacker);
        if (network(victim.getUUID()).getCurrentEV() != 4000) {
            problems.add("rapier minimum drain: " + network(victim.getUUID()).getCurrentEV());
        }
        NeoVitaeEvents.clearSeal(victim.getUUID());
        TestSupport.done(helper, problems);
    }
}
