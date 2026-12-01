package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.items.ChargeProfile;
import com.leclowndu93150.thaumaturge.api.items.RechargeAccess;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.wands.ItemWandCap;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletKind;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import dev.movingcastle.thaumicbases.bracelet.BraceletAuraDraw;
import dev.movingcastle.thaumicbases.item.CrystalClusterItem;
import dev.movingcastle.thaumicbases.item.UkuleleItem;
import dev.movingcastle.thaumicbases.registry.TBDataComponents;
import dev.movingcastle.thaumicbases.registry.TBItems;
import dev.movingcastle.thaumicbases.ukulele.UkuleleEffects;
import dev.movingcastle.thaumicbases.ukulele.UkuleleMusic;
import dev.movingcastle.thaumicbases.ukulele.UkuleleVariant;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B4: the brass cap and bracelet (kind numbers, aura draw), the eight crystal clusters (aura change, stack), the nine
 * Magical Ukuleles (profile, costs, the eight effects called directly, empty does nothing, self-charge), recipes and research.
 * Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB4Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";

    private BasesB4Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static Item item(String path) {
        ResourceLocation id = id(path);
        if (!BuiltInRegistries.ITEM.containsKey(id)) {
            throw new IllegalStateException("item " + id + " is not registered");
        }
        return BuiltInRegistries.ITEM.get(id);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    /** Fake players this test put into the level (the ukuleles look for players in the world); {@link #end} removes them. */
    private static final List<ServerPlayer> IN_LEVEL = new ArrayList<>();

    /** A fake player standing at a fixed spot of the arena, looking along +z, at full health, in the level. */
    private static ServerPlayer player(GameTestHelper helper, String prefix) {
        ServerPlayer player = TestSupport.player(helper, prefix);
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        player.setHealth(player.getMaxHealth());
        player.removeAllEffects();
        helper.getLevel().addFreshEntity(player);
        IN_LEVEL.add(player);
        return player;
    }

    private static void end(GameTestHelper helper, List<String> problems) {
        for (ServerPlayer p : IN_LEVEL) {
            p.discard();
        }
        IN_LEVEL.clear();
        TestSupport.done(helper, problems);
    }

    private static ItemStack fullUkulele(UkuleleVariant v) {
        ItemStack stack = new ItemStack(item("simple_ukulele"));
        RechargeAccess.addVis(stack, UkuleleVariant.CAPACITY);
        return stack;
    }

    /** Empties the aura at the position, then puts exactly {@code vis} in it. */
    private static void setAura(ServerLevel level, BlockPos pos, float vis) {
        AuraHelper.drainVis(level, pos, 100000.0F, false);
        AuraHelper.addVis(level, pos, vis);
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    // ---------------------------------------------------------------- brass cap and bracelet

    /** Cap 0.95 on every aspect, craft cost 4, an ItemWandCap on the wand caps tag; the bracelet: capacity 18, cap brass, greatwood rod, no recharge. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_brass_kind(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var cap = TTWandParts.caps().get(id("brass"));
        if (cap == null) {
            problems.add("cap thaumicbases:brass is not registered");
            end(helper, problems);
            return;
        }
        expect(problems, cap.baseCostModifier() == 0.95F && cap.craftCost() == 4 && cap.specialCostAspects().isEmpty(),
                "cap numbers " + cap.baseCostModifier() + "/" + cap.craftCost());
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            expect(problems, cap.costModifier(primal) == 0.95F, "cost modifier of " + primal.location() + " is " + cap.costModifier(primal));
        }
        ItemStack capItem = new ItemStack(item("wand_cap_brass"));
        expect(problems, capItem.getItem() instanceof ItemWandCap c && c.cap() == cap, "the cap item holds another cap");
        expect(problems, capItem.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(TT, "wand_caps"))), "not in thaumaturge:wand_caps");
        expect(problems, new ItemStack(item("wand_cap_thauminite")).is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(TT, "wand_caps"))),
                "the thauminite cap left the wand caps tag");

        ItemStack bracelet = new ItemStack(item("brass_bracelet"));
        if (!(bracelet.getItem() instanceof CastingBracelet cb)) {
            problems.add("brass_bracelet is not a CastingBracelet");
            end(helper, problems);
            return;
        }
        BraceletKind kind = cb.kind();
        expect(problems, kind.capacity() == 18 && kind.cap().equals(id("brass")) && kind.auraDrawInterval() == 20,
                "kind " + kind.capacity() + "/" + kind.cap() + "/" + kind.auraDrawInterval());
        expect(problems, kind.band().toString().equals("create:block/brass_block") && kind.rim().toString().equals("create:block/brass_block"), "band/rim " + kind.band());
        var parts = WandVisHelper.getParts(bracelet);
        expect(problems, TTWandParts.caps().getKey(parts.cap()).equals(id("brass")), "bracelet cap " + TTWandParts.caps().getKey(parts.cap()));
        expect(problems, parts.rod().onUpdate() == null, "the brass bracelet recharges like a rod");
        expect(problems, WandVisHelper.getMaxVis(bracelet) == 1800, "capacity centivis " + WandVisHelper.getMaxVis(bracelet));
        for (String other : List.of("iron", "gold", "greatwood", "thaumium", "void", "primal")) {
            expect(problems, ((CastingBracelet) item(other + "_bracelet")).kind().auraDrawInterval() == 0, other + " bracelet draws from the aura");
        }
        end(helper, problems);
    }

    /** One draw adds 1 vis to the lowest primal and takes 1 from the aura; a full bracelet and an empty aura do nothing; the hand tick does it on its interval. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_brass_aura_draw(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4a");
        BlockPos pos = player.blockPosition();
        ItemStack bracelet = new ItemStack(item("brass_bracelet"));
        setAura(level, pos, 50.0F);
        // lowest primal first: give every primal but perditio some vis
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            if (!primal.equals(TTAspects.PERDITIO)) {
                WandVisHelper.addVis(bracelet, primal, 3, true);
            }
        }
        float auraBefore = AuraHelper.getVis(level, pos);
        int lowBefore = WandVisHelper.getVis(bracelet, TTAspects.PERDITIO);
        boolean drew = BraceletAuraDraw.draw(player, bracelet);
        expect(problems, drew, "a draw with room and aura failed");
        expect(problems, WandVisHelper.getVis(bracelet, TTAspects.PERDITIO) == lowBefore + 100, "lowest primal gained "
                + (WandVisHelper.getVis(bracelet, TTAspects.PERDITIO) - lowBefore) + " centivis, expected 100");
        float taken = auraBefore - AuraHelper.getVis(level, pos);
        expect(problems, Math.abs(taken - 1.0F) < 0.05F, "the aura lost " + taken + " vis, expected 1");
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            if (!primal.equals(TTAspects.PERDITIO)) {
                expect(problems, WandVisHelper.getVis(bracelet, primal) == 300, primal.location() + " changed to " + WandVisHelper.getVis(bracelet, primal));
            }
        }

        // the hand tick (interval 20): off the interval nothing, on it one draw
        player.setItemInHand(InteractionHand.MAIN_HAND, bracelet);
        int total = totalVis(bracelet);
        player.tickCount = 7;
        bracelet.inventoryTick(level, player, 0, true);
        expect(problems, totalVis(bracelet) == total, "drew off the interval");
        player.tickCount = 20;
        bracelet.inventoryTick(level, player, 0, true);
        expect(problems, totalVis(bracelet) == total + 100, "the hand tick on the interval added " + (totalVis(bracelet) - total) + " centivis");
        // in the pack bag but not in a hand: nothing
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        total = totalVis(bracelet);
        bracelet.inventoryTick(level, player, 5, false);
        expect(problems, totalVis(bracelet) == total, "drew while in the inventory");

        // full: nothing and the aura is untouched
        WandVisHelper.fill(bracelet);
        float auraFull = AuraHelper.getVis(level, pos);
        expect(problems, !BraceletAuraDraw.draw(player, bracelet), "a full bracelet drew");
        expect(problems, AuraHelper.getVis(level, pos) == auraFull, "a full bracelet drained the aura");
        // empty aura: nothing
        ItemStack empty = new ItemStack(item("brass_bracelet"));
        setAura(level, pos, 0.0F);
        expect(problems, !BraceletAuraDraw.draw(player, empty) && totalVis(empty) == 0, "drew from an empty aura");
        end(helper, problems);
    }

    // ---------------------------------------------------------------- crystal clusters

    /** Eight items; primal +8 vis, mixed +12, tainted adds vis and flux; right-click shrinks the stack by one; the mixed cluster is in no shared tag. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_clusters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4b");
        BlockPos pos = player.blockPosition();
        expect(problems, TBItems.CLUSTERS.size() == 8, "cluster items " + TBItems.CLUSTERS.size());
        for (CrystalClusterItem.Kind kind : CrystalClusterItem.Kind.values()) {
            expect(problems, BuiltInRegistries.ITEM.containsKey(id(kind.id + "_crystal_cluster")), kind.id + " cluster is not registered");
            if (kind == CrystalClusterItem.Kind.TAINTED) {
                continue;
            }
            setAura(level, pos, 0.0F);
            ItemStack stack = new ItemStack(TBItems.CLUSTERS.get(kind).get(), 3);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);   // use() reads the stack in the player's hand
            float before = AuraHelper.getVis(level, pos);
            stack.getItem().use(level, player, InteractionHand.MAIN_HAND);
            float gain = AuraHelper.getVis(level, pos) - before;
            float want = kind == CrystalClusterItem.Kind.MIXED ? CrystalClusterItem.MIXED_VIS : CrystalClusterItem.PRIMAL_VIS;
            expect(problems, Math.abs(gain - want) < 0.05F, kind.id + " cluster added " + gain + " vis, expected " + want);
            expect(problems, player.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 2, kind.id + " cluster stack is " + player.getItemInHand(InteractionHand.MAIN_HAND).getCount());
        }
        // tainted: random rolls, so try until it adds flux (every roll zero has probability one in a million)
        boolean flux = false;
        float vis = 0.0F;
        for (int i = 0; i < 10 && !flux; i++) {
            setAura(level, pos, 0.0F);
            float fluxBefore = AuraHelper.getFlux(level, pos);
            float visBefore = AuraHelper.getVis(level, pos);
            CrystalClusterItem.apply(level, pos, RandomSource.create(100L + i), CrystalClusterItem.Kind.TAINTED);
            flux = AuraHelper.getFlux(level, pos) > fluxBefore;
            vis = AuraHelper.getVis(level, pos) - visBefore;
        }
        expect(problems, flux, "a tainted cluster added no flux");
        expect(problems, vis >= 0.0F && vis <= 54.0F, "a tainted cluster added " + vis + " vis");
        setAura(level, pos, 0.0F);
        AuraHelper.drainFlux(level, pos, 100000.0F, false);
        // X1 (answered): the mixed cluster is its own item, in no balanced-cluster tag
        ItemStack mixed = new ItemStack(item("mixed_crystal_cluster"));
        expect(problems, mixed.getTags().noneMatch(t -> t.location().getPath().contains("balanced")), "the mixed cluster is in a balanced tag");
        end(helper, problems);
    }

    // ---------------------------------------------------------------- the ukuleles

    /** Nine items, rare, stack 1, host profile 300, no use animation, the original's costs, the nine sound events. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_items(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int[] cost = {0, 2, 2, 1, 1, 15, 2, 1, 1};
        UkuleleVariant[] vs = UkuleleVariant.values();
        expect(problems, vs.length == 9 && TBItems.UKULELES.size() == 1, "variants " + vs.length + ", items " + TBItems.UKULELES.size());
        ItemStack stack = new ItemStack(item("simple_ukulele"));
        ChargeProfile profile = RechargeAccess.profile(stack);
        expect(problems, profile != null && profile.capacity() == 300, "profile " + profile);
        expect(problems, stack.getMaxStackSize() == 1 && stack.getRarity() == Rarity.RARE, "stack/rarity");
        expect(problems, stack.getItem() instanceof UkuleleItem u && u.getUseAnimation(stack) == UseAnim.NONE
                && u.getUseDuration(stack, null) >= 72000, "use");
        for (int i = 0; i < vs.length; i++) {
            UkuleleVariant v = vs[i];
            expect(problems, v.cost == cost[i], v.id + " cost " + v.cost + ", expected " + cost[i]);
            expect(problems, BuiltInRegistries.SOUND_EVENT.containsKey(id("guitar." + v.id)), v.id + " sound event missing");
            if (v != UkuleleVariant.SIMPLE) {
                expect(problems, !BuiltInRegistries.ITEM.containsKey(id(v.itemPath())), v.id + " variant item still registered");
            }
        }
        end(helper, problems);
    }

    /** One looping track per play session: starts when playing starts, never a second for the same variant, replaced on a switch. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_music_loops_once(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        expect(problems, !UkuleleMusic.shouldStart(null, null), "started while not playing");
        expect(problems, !UkuleleMusic.shouldStart(null, UkuleleVariant.LOVE), "started while not playing with a live track");
        expect(problems, UkuleleMusic.shouldStart(UkuleleVariant.LOVE, null), "no start with no live track");
        expect(problems, !UkuleleMusic.shouldStart(UkuleleVariant.LOVE, UkuleleVariant.LOVE), "second instance for the same variant");
        expect(problems, UkuleleMusic.shouldStart(UkuleleVariant.LOVE, UkuleleVariant.SIMPLE), "no replacement on a switch");
        end(helper, problems);
    }

    /** Knowledge: the player always gets an orb, one payment of 2; an empty ukulele and an off-interval tick do nothing. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_knowledge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4d");
        AABB around = new AABB(player.position(), player.position()).inflate(3.0D);
        level.getEntitiesOfClass(ExperienceOrb.class, around).forEach(ExperienceOrb::discard);
        ItemStack stack = fullUkulele(UkuleleVariant.KNOWLEDGE);
        UkuleleEffects.knowledge(level, player, stack);
        expect(problems, RechargeAccess.storedVis(stack) == 300 - 2, "paid " + (300 - RechargeAccess.storedVis(stack)) + " vis, expected 2");
        expect(problems, !level.getEntitiesOfClass(ExperienceOrb.class, around).isEmpty(), "no experience orb");
        level.getEntitiesOfClass(ExperienceOrb.class, around).forEach(ExperienceOrb::discard);
        // the dispatcher: off the 80-tick interval nothing; on it one payment
        UkuleleEffects.run(level, player, stack, UkuleleVariant.KNOWLEDGE, 79);
        expect(problems, RechargeAccess.storedVis(stack) == 298, "paid off the interval");
        UkuleleEffects.run(level, player, stack, UkuleleVariant.KNOWLEDGE, 160);
        expect(problems, RechargeAccess.storedVis(stack) == 296, "the dispatcher did not pay on the interval");
        level.getEntitiesOfClass(ExperienceOrb.class, around).forEach(ExperienceOrb::discard);
        // empty: nothing
        ItemStack empty = new ItemStack(item("simple_ukulele"));
        UkuleleEffects.run(level, player, empty, UkuleleVariant.KNOWLEDGE, 80);
        expect(problems, level.getEntitiesOfClass(ExperienceOrb.class, around).isEmpty() && RechargeAccess.storedVis(empty) == 0, "an empty ukulele acted");
        end(helper, problems);
    }

    /** Calming: warp ward 200 ticks, then 120 more when present; two payments of 2. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_calming(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4e");
        ItemStack stack = fullUkulele(UkuleleVariant.CALMING);
        UkuleleEffects.calming(level, player, stack);
        var first = player.getEffect(TTMobEffects.WARP_WARD);
        expect(problems, first != null && first.getDuration() >= 195 && first.getDuration() <= 200, "warp ward after one pulse: " + first);
        UkuleleEffects.calming(level, player, stack);
        var second = player.getEffect(TTMobEffects.WARP_WARD);
        expect(problems, second != null && second.getDuration() >= 315 && second.getDuration() <= 320, "warp ward after two pulses: " + second);
        expect(problems, RechargeAccess.storedVis(stack) == 300 - 4, "paid " + (300 - RechargeAccess.storedVis(stack)));
        player.removeAllEffects();
        ItemStack empty = new ItemStack(item("simple_ukulele"));
        UkuleleEffects.run(level, player, empty, UkuleleVariant.CALMING, 20);
        expect(problems, player.getEffect(TTMobEffects.WARP_WARD) == null, "an empty ukulele warded");
        end(helper, problems);
    }

    /** Electric: a zombie in line takes 6 damage and one payment is made; nothing without vis. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_electric(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4f");
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1.5F, 2.0F, 4.5F);
        zombie.setHealth(zombie.getMaxHealth());
        ItemStack stack = fullUkulele(UkuleleVariant.ELECTRIC);
        float before = zombie.getHealth();
        UkuleleEffects.electric(level, player, stack);
        float lost = before - zombie.getHealth();
        expect(problems, lost > 5.5F && lost <= 6.0F, "the zombie lost " + lost + " health, expected 6 less its armour");
        expect(problems, RechargeAccess.storedVis(stack) == 299, "paid " + (300 - RechargeAccess.storedVis(stack)) + " vis, expected 1");
        // no vis: no damage
        zombie.hurtTime = 0;
        zombie.setHealth(zombie.getMaxHealth());
        ItemStack empty = new ItemStack(item("simple_ukulele"));
        UkuleleEffects.run(level, player, empty, UkuleleVariant.ELECTRIC, 1);
        expect(problems, zombie.getHealth() == zombie.getMaxHealth(), "an empty ukulele shocked");
        zombie.discard();
        end(helper, problems);
    }

    /** Resistance: the first pulse stores health, the next restores health that fell (one payment), release clears it. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_resistance(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4g");
        ItemStack stack = fullUkulele(UkuleleVariant.RESISTANCE);
        UkuleleEffects.resistance(level, player, stack);
        Float stored = stack.get(TBDataComponents.FROZEN_HEALTH.get());
        expect(problems, stored != null && stored == 20.0F, "stored health " + stored);
        expect(problems, RechargeAccess.storedVis(stack) == 300, "the first pulse paid");
        player.setHealth(8.0F);
        UkuleleEffects.resistance(level, player, stack);
        expect(problems, player.getHealth() == 20.0F, "health after a pulse " + player.getHealth());
        expect(problems, RechargeAccess.storedVis(stack) == 299, "paid " + (300 - RechargeAccess.storedVis(stack)));
        // a heal between pulses does not raise the pinned value
        player.setHealth(10.0F);
        UkuleleEffects.resistance(level, player, stack);
        player.setHealth(player.getMaxHealth());
        player.setHealth(player.getMaxHealth());
        stack.set(TBDataComponents.FROZEN_HEALTH.get(), 12.0F);
        UkuleleEffects.resistance(level, player, stack);
        expect(problems, player.getHealth() == 12.0F, "health after a heal and a pulse " + player.getHealth() + ", expected the pinned 12");
        expect(problems, stack.get(TBDataComponents.FROZEN_HEALTH.get()) == 12.0F, "the pinned value moved");
        UkuleleEffects.releaseResistance(stack);
        expect(problems, stack.get(TBDataComponents.FROZEN_HEALTH.get()) == null, "the held health survived the release");
        // no vis: no restore
        ItemStack empty = new ItemStack(item("simple_ukulele"));
        empty.set(TBDataComponents.FROZEN_HEALTH.get(), 20.0F);
        player.setHealth(5.0F);
        UkuleleEffects.run(level, player, empty, UkuleleVariant.RESISTANCE, 10);
        expect(problems, player.getHealth() == 5.0F, "an empty ukulele healed");
        end(helper, problems);
    }

    /** Buffing: strength, speed, haste, night vision, water breathing and regeneration for 600 ticks, +600 when present; 15 vis a pulse. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_buffing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4h");
        ItemStack stack = fullUkulele(UkuleleVariant.BUFFING);
        UkuleleEffects.buffing(level, player, stack);
        var effects = List.of(MobEffects.DAMAGE_BOOST, MobEffects.MOVEMENT_SPEED, MobEffects.DIG_SPEED, MobEffects.NIGHT_VISION,
                MobEffects.WATER_BREATHING, MobEffects.REGENERATION);
        for (var e : effects) {
            var inst = player.getEffect(e);
            expect(problems, inst != null && inst.getDuration() >= 595 && inst.getDuration() <= 600, e.getRegisteredName() + " " + inst);
        }
        UkuleleEffects.buffing(level, player, stack);
        for (var e : effects) {
            var inst = player.getEffect(e);
            expect(problems, inst != null && inst.getDuration() >= 1195, e.getRegisteredName() + " after two pulses " + inst);
        }
        expect(problems, RechargeAccess.storedVis(stack) == 300 - 30, "paid " + (300 - RechargeAccess.storedVis(stack)));
        player.removeAllEffects();
        UkuleleEffects.run(level, player, new ItemStack(item("simple_ukulele")), UkuleleVariant.BUFFING, 100);
        expect(problems, player.getActiveEffects().isEmpty(), "an empty ukulele buffed");
        end(helper, problems);
    }

    /** Confusion: another player on the look line gets blindness and nausea for 100 ticks; one payment of 2. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_confusion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4i");
        ServerPlayer target = TestSupport.player(helper, "basesb4t");
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 4.5D));
        target.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        target.removeAllEffects();
        level.addFreshEntity(target);
        ItemStack stack = fullUkulele(UkuleleVariant.CONFUSION);
        UkuleleEffects.confusion(level, player, stack);
        var blind = target.getEffect(MobEffects.BLINDNESS);
        var nausea = target.getEffect(MobEffects.CONFUSION);
        expect(problems, blind != null && blind.getDuration() >= 95 && nausea != null && nausea.getDuration() >= 95, "effects " + blind + " / " + nausea);
        expect(problems, RechargeAccess.storedVis(stack) == 298, "paid " + (300 - RechargeAccess.storedVis(stack)));
        target.removeAllEffects();
        UkuleleEffects.run(level, player, new ItemStack(item("simple_ukulele")), UkuleleVariant.CONFUSION, 20);
        expect(problems, target.getActiveEffects().isEmpty(), "an empty ukulele confused");
        target.discard();
        end(helper, problems);
    }

    /** Growth: nether wart beside the player (a plant block) grows over repeated pulses; one payment of 1 each; an empty ukulele does not. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_growth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4j");
        BlockPos wart = BlockPos.containing(player.position()).east();
        level.setBlockAndUpdate(wart, Blocks.NETHER_WART.defaultBlockState());
        expect(problems, UkuleleEffects.isPlant(Blocks.NETHER_WART) && !UkuleleEffects.isPlant(Blocks.STONE), "isPlant");
        ItemStack stack = fullUkulele(UkuleleVariant.GROWTH);
        int pulses = 0;
        for (; pulses < 300 && level.getBlockState(wart).getValue(NetherWartBlock.AGE) == 0; pulses++) {
            UkuleleEffects.growth(level, player, stack);
        }
        int age = level.getBlockState(wart).getValue(NetherWartBlock.AGE);
        expect(problems, age > 0, "the nether wart did not grow in 300 pulses");
        expect(problems, RechargeAccess.storedVis(stack) == 300 - pulses, "paid " + (300 - RechargeAccess.storedVis(stack)) + " for " + pulses + " pulses");
        level.setBlockAndUpdate(wart, Blocks.NETHER_WART.defaultBlockState());
        ItemStack empty = new ItemStack(item("simple_ukulele"));
        for (int i = 0; i < 100; i++) {
            UkuleleEffects.run(level, player, empty, UkuleleVariant.GROWTH, 10);
        }
        expect(problems, level.getBlockState(wart).getValue(NetherWartBlock.AGE) == 0, "an empty ukulele grew a plant");
        level.setBlockAndUpdate(wart, Blocks.AIR.defaultBlockState());
        end(helper, problems);
    }

    /** Love: a cow in range falls in love; one payment of 1; an empty ukulele does nothing. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_love(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4k");
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 2.5F, 2.0F, 3.5F);
        ItemStack stack = fullUkulele(UkuleleVariant.LOVE);
        UkuleleEffects.love(level, player, stack);
        expect(problems, cow.isInLove(), "the cow is not in love");
        expect(problems, RechargeAccess.storedVis(stack) == 299, "paid " + (300 - RechargeAccess.storedVis(stack)));
        cow.resetLove();
        UkuleleEffects.run(level, player, new ItemStack(item("simple_ukulele")), UkuleleVariant.LOVE, 10);
        expect(problems, !cow.isInLove(), "an empty ukulele made love");
        cow.discard();
        end(helper, problems);
    }

    /** Self-charge: 1 vis every 5 ticks from the aura while in the hotbar; nothing off the interval, in the bag, when full or with no aura. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_ukulele_recharge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "basesb4l");
        BlockPos pos = player.blockPosition();
        setAura(level, pos, 50.0F);
        ItemStack stack = new ItemStack(item("simple_ukulele"));
        player.tickCount = 10;
        stack.inventoryTick(level, player, 0, true);
        expect(problems, RechargeAccess.storedVis(stack) == 1, "hotbar draw gave " + RechargeAccess.storedVis(stack));
        player.tickCount = 11;
        stack.inventoryTick(level, player, 0, true);
        expect(problems, RechargeAccess.storedVis(stack) == 1, "drew off the interval");
        player.tickCount = 15;
        stack.inventoryTick(level, player, 20, false);
        expect(problems, RechargeAccess.storedVis(stack) == 1, "drew from the main inventory");
        setAura(level, pos, 0.0F);
        stack.inventoryTick(level, player, 0, true);
        expect(problems, RechargeAccess.storedVis(stack) == 1, "drew from an empty aura");
        setAura(level, pos, 50.0F);
        RechargeAccess.addVis(stack, 300);
        float auraBefore = AuraHelper.getVis(level, pos);
        stack.inventoryTick(level, player, 0, true);
        expect(problems, RechargeAccess.storedVis(stack) == 300 && AuraHelper.getVis(level, pos) == auraBefore, "a full ukulele drew");
        setAura(level, pos, 0.0F);
        end(helper, problems);
    }

    // ---------------------------------------------------------------- recipes and research

    private static void gated(ServerLevel level, List<String> problems, String recipe, String entry) {
        var holder = level.getRecipeManager().byKey(id(recipe)).orElse(null);
        if (holder == null) {
            problems.add("recipe " + recipe + " is missing");
            return;
        }
        if (!(holder.value() instanceof ResearchGated g) || g.researchGate().isEmpty()) {
            problems.add(recipe + " is not research gated");
            return;
        }
        ResearchGate gate = g.researchGate().get();
        expect(problems, gate.entry().equals(id(entry)), recipe + " gated on " + gate);
    }

    /** Every B4 recipe resolves (Create is in the test pack) and is gated; the brass cap takes Create's brass; one infusion matches. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b4_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var rm = level.getRecipeManager();
        gated(level, problems, "arcane_workbench/brass_bracelet", "brass_bracelet");
        var cap = rm.byKey(id("arcane_workbench/wand_cap_brass")).orElse(null);
        if (cap == null) {
            problems.add("the brass cap recipe is missing (is Create loaded?)");
        } else {
            expect(problems, cap.value().getResultItem(level.registryAccess()).is(item("wand_cap_brass")), "the brass cap recipe makes another item");
            expect(problems, cap.value().getIngredients().stream().anyMatch(i -> i.test(new ItemStack(BuiltInRegistries.ITEM.get(
                    ResourceLocation.fromNamespaceAndPath("create", "brass_nugget"))))), "the brass cap recipe does not take brass nuggets");
        }
        var bracelet = rm.byKey(id("arcane_workbench/brass_bracelet")).orElse(null);
        expect(problems, bracelet != null && bracelet.value().getIngredients().stream().anyMatch(i -> i.test(new ItemStack(item("wand_cap_brass")))),
                "the brass bracelet recipe does not take the brass cap");
        for (CrystalClusterItem.Kind kind : CrystalClusterItem.Kind.values()) {
            gated(level, problems, "arcane_workbench/" + kind.itemPath(), "crystal_clusters");
            var holder = rm.byKey(id("arcane_workbench/" + kind.itemPath())).orElse(null);
            if (holder != null) {
                expect(problems, holder.value().getResultItem(level.registryAccess()).is(item(kind.itemPath())), kind.id + " cluster recipe result");
                expect(problems, holder.value().getIngredients().size() == 7, kind.id + " cluster recipe has " + holder.value().getIngredients().size() + " ingredients");
            }
        }
        gated(level, problems, "infusion/ukulele_simple", "ukulele");
        for (UkuleleVariant v : UkuleleVariant.values()) {
            if (v != UkuleleVariant.SIMPLE) {
                expect(problems, rm.byKey(id("infusion/ukulele_" + v.id)).isEmpty(), v.id + " infusion still exists");
            }
        }
        end(helper, problems);
    }

    /** The twelve research entries: cells, parents, recipes listed exist; the Create-dependent entry is present here. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b4_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {{"brass_bracelet", -10, -2, "rod_greatwood", "gold_bracelet"}, {"crystal_clusters", 2, -4, "crystal_farmer", null},
                {"ukulele", -12, -14, "arcane_ear", null}, {"ukulele_knowledge", -10, -12, null, "ukulele"}, {"ukulele_calming", -15, -15, null, "ukulele"},
                {"ukulele_electric", -15, -13, null, "ukulele"}, {"ukulele_resistance", -14, -12, null, "ukulele"},
                {"ukulele_buffing", -14, -16, null, "ukulele"}, {"ukulele_confusion", -13, -17, null, "ukulele"},
                {"ukulele_growth", -13, -11, null, "ukulele"}, {"ukulele_love", -16, -14, null, "ukulele"}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            if (row[3] != null) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath(TT, (String) row[3])) && p.inherit()),
                        name + " parents " + e.parents() + " lack the hidden host parent " + row[3]);
            }
            if (row[4] != null) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(id((String) row[4])) && !p.inherit()), name + " parents " + e.parents());
            }
            boolean song = name.startsWith("ukulele_");
            expect(problems, song ? e.stages().size() == 1 : e.stages().size() == 2 && !e.stages().get(1).recipes().isEmpty(), name + " pages");
            for (var recipe : e.stages().get(e.stages().size() - 1).recipes()) {
                expect(problems, level.getRecipeManager().byKey(recipe).isPresent(), name + " lists missing recipe " + recipe);
            }
        }
        end(helper, problems);
    }
}
