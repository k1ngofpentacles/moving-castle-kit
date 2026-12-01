package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.damagesource.TTDamageTypes;
import com.leclowndu93150.thaumaturge.api.warp.WarpHelper;
import com.leclowndu93150.thaumaturge.api.warp.WarpType;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.mojang.serialization.JsonOps;
import dev.movingcastle.thaumichorizons.registry.THBlocks;
import dev.movingcastle.thaumichorizons.registry.THInfusion;
import dev.movingcastle.thaumichorizons.self.FingersMenu;
import dev.movingcastle.thaumichorizons.self.SelfConfig;
import dev.movingcastle.thaumichorizons.self.SelfData;
import dev.movingcastle.thaumichorizons.self.SelfInfusions;
import dev.movingcastle.thaumichorizons.soul.SoulBinding;
import dev.movingcastle.thaumichorizons.vat.SelfInfusionRecipe;
import dev.movingcastle.thaumichorizons.vat.VatBlockEntity;
import dev.movingcastle.thaumichorizons.vat.VatRitual;
import dev.movingcastle.thaumichorizons.vat.VatStructure;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H4-1: self-infusion. The ritual on the standby effigy (recipes, damage, failure), the Soul Beacon rebirth that
 * carries the infusions into the player, the ordinary death that clears them and returns the tumor's warp, each infusion's effect,
 * the key payloads (refused without the infusion), the Morphic Fingers workbench, persistence and sync.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsSelfTests {
    private static final String BATCH = "horizons_h4_self";

    private HorizonsSelfTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static BlockPos vat(GameTestHelper helper, boolean matrix) {
        BlockPos o = helper.absolutePos(new BlockPos(5, 1, 5));
        for (int dy = 0; dy < 4; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    boolean centre = dx == 1 && dz == 1;
                    BlockState s;
                    if (dy == 0 || dy == 3) {
                        s = centre ? TTBlocks.ALCHEMICAL_CONSTRUCT.get().defaultBlockState() : TTBlocks.PLANK_GREATWOOD.get().defaultBlockState();
                    } else {
                        s = centre ? Blocks.WATER.defaultBlockState() : Blocks.GLASS.defaultBlockState();
                    }
                    helper.getLevel().setBlock(o.offset(dx, dy, dz), s, 3);
                }
            }
        }
        VatStructure.form(helper.getLevel(), o);
        BlockPos c = o.offset(1, 3, 1);
        if (matrix) {
            helper.getLevel().setBlock(c.above(), THInfusion.VAT_MATRIX.get().defaultBlockState(), 3);
        }
        return c;
    }

    private static VatBlockEntity be(GameTestHelper helper, BlockPos c) {
        return (VatBlockEntity) helper.getLevel().getBlockEntity(c);
    }

    private static void tick(GameTestHelper helper, BlockPos c, int n) {
        for (int i = 0; i < n; i++) {
            VatBlockEntity.serverTick(helper.getLevel(), c, helper.getLevel().getBlockState(c), be(helper, c));
        }
    }

    private static void pedestal(GameTestHelper helper, BlockPos c, int dx, int dz, ItemStack item) {
        BlockPos p = c.offset(dx, -3, dz);
        helper.getLevel().setBlock(p, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        if (helper.getLevel().getBlockEntity(p) instanceof BlockEntityPedestal ped) {
            ped.setItem(item);
        }
    }

    private static ItemStack t(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", id)));
    }

    /** Self Quicksilver Limbs: two Swiftness II, two quicksilver, two void ingots. */
    private static void quicksilverLayout(GameTestHelper helper, BlockPos c) {
        ItemStack swift = PotionContents.createItemStack(Items.POTION, Potions.STRONG_SWIFTNESS);
        pedestal(helper, c, -4, 0, swift);
        pedestal(helper, c, 4, 0, swift.copy());
        pedestal(helper, c, 0, -4, t("quicksilver"));
        pedestal(helper, c, 0, 4, t("quicksilver"));
        pedestal(helper, c, -4, -4, t("ingot_void"));
        pedestal(helper, c, 4, 4, t("ingot_void"));
    }

    private static ServerPlayer player(GameTestHelper helper, boolean research) {
        ServerPlayer p = TestSupport.player(helper, "self");
        if (research) {
            TestSupport.grantResearch(p);
        }
        return p;
    }

    private static void give(ServerPlayer p, int... ids) {
        SelfData d = SelfData.EMPTY;
        for (int id : ids) {
            d = d.with(id);
        }
        SelfInfusions.set(p, d);
    }

    private static MobEffectInstance effect(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> e) {
        return p.getEffect(e);
    }

    private static void post(ServerPlayer p) {
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
    }

    // ------------------------------------------------------------------ data

    @GameTest(template = "empty", batch = BATCH)
    public static void recipes_and_items_exist(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var recipes = level.getRecipeManager().getAllRecipesFor(THInfusion.SELF_INFUSION_TYPE.get());
        if (recipes.size() != 10) {
            problems.add("self_infusion recipes: " + recipes.size());
        }
        boolean[] ids = new boolean[11];
        for (var h : recipes) {
            ids[h.value().infusion()] = true;
        }
        for (int i = 1; i <= 10; i++) {
            if (!ids[i]) {
                problems.add("no recipe for infusion id " + i);
            }
        }
        for (String n : SelfData.NAMES) {
            if (!level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "infusion/display_self_" + n)).isPresent()) {
                problems.add("no display infusion " + n);
            }
            if (THInfusion.SELF_DISPLAY.get(n) == null) {
                problems.add("no display item " + n);
            }
        }
        SelfInfusionRecipe q = (SelfInfusionRecipe) level.getRecipeManager()
                .byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "self_infusion/quicksilver")).get().value();
        if (q.infusion() != 1 || q.instability() != 4 || q.components().size() != 6 || q.aspectMap().size() != 3
                || q.aspectMap().get(TTAspects.MOTUS) != 64 || q.aspectMap().get(TTAspects.MACHINA) != 32 || q.aspectMap().get(TTAspects.VOLATUS) != 32) {
            problems.add("quicksilver recipe numbers: " + q.aspectMap() + " inst " + q.instability());
        }
        SelfInfusionRecipe tumor = (SelfInfusionRecipe) level.getRecipeManager()
                .byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "self_infusion/warped_tumor")).get().value();
        if (tumor.infusion() != 8 || tumor.instability() != 12 || tumor.components().size() != 6) {
            problems.add("warped tumor recipe: inst " + tumor.instability());
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the ritual on the effigy

    @GameTest(template = "big", batch = BATCH)
    public static void ritual_stores_the_infusion_in_standby(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        be.enterStandby();
        quicksilverLayout(helper, c);
        ServerPlayer naive = player(helper, false);
        if (be.startInfusion(level, naive)) {
            problems.add("started without the research");
        }
        ServerPlayer p = player(helper, true);
        boolean events = VatRitual.eventsEnabled;
        VatRitual.eventsEnabled = false;
        try {
            if (!be.startInfusion(level, p) || be.mode() != VatBlockEntity.MODE_INFUSION || be.ritual() == null || !be.ritual().self) {
                problems.add("a self-infusion did not start on the effigy");
                TestSupport.done(helper, problems);
                return;
            }
            if (be.ritual().recipeInstability != 4 || be.ritual().instability < 4) {
                problems.add("instability " + be.ritual().instability + " / recipe " + be.ritual().recipeInstability);
            }
            be.ritual().instability = 0;
            tick(helper, c, 1);
            if (be.accept(TTAspects.MOTUS, 999, true) != 64 || be.accept(TTAspects.MACHINA, 999, true) != 32
                    || be.accept(TTAspects.VOLATUS, 999, true) != 32 || be.accept(TTAspects.VICTUS, 1, true) != 0) {
                problems.add("the vat should demand motus 64, machina 32, volatus 32 only");
            }
            be.accept(TTAspects.MOTUS, 64, false);
            be.accept(TTAspects.MACHINA, 32, false);
            be.accept(TTAspects.VOLATUS, 32, false);
            int ticks = 0;
            while (be.mode() == VatBlockEntity.MODE_INFUSION && ticks < 700) {
                tick(helper, c, 1);
                ticks++;
            }
            if (be.mode() != VatBlockEntity.MODE_STANDBY || be.ritual() != null) {
                problems.add("did not return to standby in " + ticks + " ticks (mode " + be.mode() + ")");
            }
            if (ticks < 350 || ticks > 400) {
                problems.add("took " + ticks + " ticks (want about 370: 6 items x 60 ticks)");
            }
            if (be.selfInfusions()[0] != 1 || be.selfInfusionHealth() != 20.0F) {
                problems.add("stored " + java.util.Arrays.toString(be.selfInfusions()) + ", health " + be.selfInfusionHealth());
            }
            if (!be.tank().isEmpty()) {
                problems.add("tank not emptied: " + be.tank());
            }
            quicksilverLayout(helper, c);
            if (be.startInfusion(level, p)) {
                problems.add("the same self-infusion started twice");
            }
            if ((be.menuData().get(4) & VatBlockEntity.SELF_STRIP) == 0 || (be.menuData().get(4) & 1) == 0) {
                problems.add("the menu mask does not flag the self strip");
            }
        } finally {
            VatRitual.eventsEnabled = events;
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void ritual_damages_the_effigy_and_can_kill_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        be.enterStandby();
        be.addSelfInfusion(3);
        quicksilverLayout(helper, c);
        ServerPlayer p = player(helper, true);
        boolean events = VatRitual.eventsEnabled;
        VatRitual.eventsEnabled = false;
        try {
            be.startInfusion(level, p);
            AuraHelper.drainVis(level, c.above(), 1.0e6F, false);
            be.ritual().instability = 10;
            tick(helper, c, 50);   // five cycles: instability / 10 / 5 each
            float lost = 20.0F - be.selfInfusionHealth();
            if (Math.abs(lost - 5 * 10 / 10.0F / 5.0F) > 0.01F) {
                problems.add("effigy lost " + lost + " health in 5 cycles, expected 1.0");
            }
            be.ritual().instability = 25;
            AuraHelper.drainVis(level, c.above(), 1.0e6F, false);
            for (int i = 0; i < 400 && be.mode() == VatBlockEntity.MODE_INFUSION; i++) {
                tick(helper, c, 10);
            }
            if (be.mode() != VatBlockEntity.MODE_CURATIVE || be.ritual() != null || be.selfInfusions()[0] != 0 || be.hasOccupant()) {
                problems.add("the effigy was not destroyed: mode " + be.mode() + ", infusions " + java.util.Arrays.toString(be.selfInfusions()));
            }
        } finally {
            VatRitual.eventsEnabled = events;
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void breaking_the_matrix_destroys_the_effigy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        be.enterStandby();
        quicksilverLayout(helper, c);
        be.startInfusion(level, player(helper, true));
        level.setBlock(c.above(), Blocks.AIR.defaultBlockState(), 3);
        if (be.mode() != VatBlockEntity.MODE_CURATIVE || be.ritual() != null) {
            problems.add("the ritual went on without its matrix: mode " + be.mode());
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ rebirth and death

    @GameTest(template = "big", batch = BATCH)
    public static void rebirth_applies_and_an_ordinary_death_clears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, false);
        VatBlockEntity be = be(helper, c);
        BlockPos beacon = c.above();
        level.setBlock(beacon, THBlocks.SOUL_BEACON.get().defaultBlockState(), 3);
        ServerPlayer p = player(helper, true);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
        p.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        SoulBinding.set(p, GlobalPos.of(level.dimension(), beacon));
        be.enterStandby();
        be.addSelfInfusion(SelfInfusions.QUICKSILVER);
        be.addSelfInfusion(SelfInfusions.TUMOR);
        be.addSelfInfusion(SelfInfusions.CHAMELEON);
        // an older body's tumor warp comes back at the rebirth
        SelfInfusions.set(p, SelfData.EMPTY.with(SelfInfusions.TUMOR).withTumor(6, 0, 0));
        int stickyBefore = WarpHelper.getWarp(p).get(WarpType.NORMAL);
        var event = new LivingDeathEvent(p, level.damageSources().genericKill());
        NeoForge.EVENT_BUS.post(event);
        if (!event.isCanceled()) {
            problems.add("the beacon death was not cancelled");
        }
        SelfData d = SelfInfusions.data(p);
        if (!d.has(SelfInfusions.QUICKSILVER) || !d.has(SelfInfusions.TUMOR) || !d.has(SelfInfusions.CHAMELEON) || d.has(SelfInfusions.SILVER)) {
            problems.add("stored infusions did not take hold: " + d.ids());
        }
        // the old body's 6 came back and the new tumor took it in again, with whatever the player carried
        if (d.tumorWarp() != stickyBefore + 6 || WarpHelper.getWarp(p).get(WarpType.NORMAL) != 0) {
            problems.add("tumor warp after rebirth: " + d.tumorWarp() + " (want " + (stickyBefore + 6) + "), player's " + WarpHelper.getWarp(p).get(WarpType.NORMAL));
        }
        if (effect(p, MobEffects.MOVEMENT_SPEED) == null || effect(p, MobEffects.JUMP) == null || effect(p, MobEffects.INVISIBILITY) == null) {
            problems.add("quicksilver or chameleon effects missing after rebirth");
        }
        // an ordinary death: the beacon binding was spent, so nothing cancels it; the tumor's warp returns and the infusions go
        SelfInfusions.set(p, SelfInfusions.data(p).withTumor(5, 3, 2));
        int perm = WarpHelper.getWarp(p).get(WarpType.PERMANENT);
        int sticky = WarpHelper.getWarp(p).get(WarpType.NORMAL);
        int temp = WarpHelper.getWarp(p).get(WarpType.TEMPORARY);
        var death = new LivingDeathEvent(p, level.damageSources().genericKill());
        NeoForge.EVENT_BUS.post(death);
        if (death.isCanceled()) {
            problems.add("an ordinary death was cancelled");
        }
        SelfData after = SelfInfusions.data(p);
        if (after.any() || after.tumorWarp() != 0 || after.tumorWarpTemp() != 0 || after.tumorWarpPermanent() != 0) {
            problems.add("the infusions survived the death: " + after);
        }
        if (WarpHelper.getWarp(p).get(WarpType.PERMANENT) != perm + 2 || WarpHelper.getWarp(p).get(WarpType.NORMAL) != sticky + 5
                || WarpHelper.getWarp(p).get(WarpType.TEMPORARY) != temp + 3) {
            problems.add("the tumor's warp did not return: perm " + WarpHelper.getWarp(p).get(WarpType.PERMANENT) + " (was " + perm
                    + "), sticky " + WarpHelper.getWarp(p).get(WarpType.NORMAL) + " (was " + sticky + "), temp "
                    + WarpHelper.getWarp(p).get(WarpType.TEMPORARY) + " (was " + temp + ")");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ effects

    @GameTest(template = "empty", batch = BATCH)
    public static void potion_infusions(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        give(p, SelfInfusions.QUICKSILVER, SelfInfusions.AWAKENED, SelfInfusions.DIAMOND, SelfInfusions.CHAMELEON);
        SelfInfusions.applyEffects(p);
        for (var e : List.of(MobEffects.JUMP, MobEffects.MOVEMENT_SPEED, MobEffects.REGENERATION, MobEffects.DAMAGE_RESISTANCE, MobEffects.INVISIBILITY)) {
            MobEffectInstance i = effect(p, e);
            if (i == null || !i.isInfiniteDuration() || i.getAmplifier() != 0 || !i.isAmbient() || i.isVisible() || !i.getCures().isEmpty()) {
                problems.add(e.getRegisteredName() + ": " + i);
            }
        }
        // switched off, the chameleon's invisibility goes and stays gone
        if (!SelfInfusions.handleKey(p, SelfInfusions.KEY_CHAMELEON) || effect(p, MobEffects.INVISIBILITY) != null) {
            problems.add("the X toggle did not remove the invisibility");
        }
        post(p);
        if (effect(p, MobEffects.INVISIBILITY) != null) {
            problems.add("the invisibility came back while toggled off");
        }
        SelfInfusions.handleKey(p, SelfInfusions.KEY_CHAMELEON);
        if (effect(p, MobEffects.INVISIBILITY) == null) {
            problems.add("the X toggle did not bring the invisibility back");
        }
        // a removed effect comes back with the 30-tick check (tickCount 0 counts)
        p.removeEffect(MobEffects.REGENERATION);
        post(p);
        if (effect(p, MobEffects.REGENERATION) == null) {
            problems.add("a removed effect was not restored");
        }
        TestSupport.done(helper, problems);
    }

    /** Launch audit horizons-A4: forged key packets stay refused, and the refusal WARN is limited to one a minute per player. */
    @GameTest(template = "empty", batch = BATCH)
    public static void forged_self_keys_are_refused_and_the_warning_is_rate_limited(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        for (int action : new int[] {SelfInfusions.KEY_FINGERS, SelfInfusions.KEY_CLIMB, SelfInfusions.KEY_CHAMELEON, 99, -5}) {
            if (SelfInfusions.handleKey(p, action)) {
                problems.add("key " + action + " accepted without the infusion");
            }
        }
        java.util.UUID id = java.util.UUID.randomUUID();
        long t = 1_000_000_000_000L;
        if (!SelfInfusions.shouldWarnRefusal(id, t)) {
            problems.add("the first refusal was not warned");
        }
        if (SelfInfusions.shouldWarnRefusal(id, t + 30_000_000_000L)) {
            problems.add("a second refusal within a minute was warned");
        }
        if (!SelfInfusions.shouldWarnRefusal(id, t + 61_000_000_000L)) {
            problems.add("a refusal after a minute was not warned");
        }
        if (!SelfInfusions.shouldWarnRefusal(java.util.UUID.randomUUID(), t + 1L)) {
            problems.add("another player's first refusal was not warned");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void silverwood_heart_filters_toxins_and_taint(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        give(p, SelfInfusions.SILVER);
        p.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 2));
        post(p);
        MobEffectInstance w = effect(p, MobEffects.WITHER);
        if (w == null || w.getAmplifier() != 0 || w.getDuration() != 99) {
            problems.add("wither after one tick: " + w);
        }
        var hurt = new LivingIncomingDamageEvent(p, new net.neoforged.neoforge.common.damagesource.DamageContainer(level.damageSources().source(TTDamageTypes.TAINT), 5.0F));
        NeoForge.EVENT_BUS.post(hurt);
        if (!hurt.isCanceled()) {
            problems.add("taint damage was not cancelled");
        }
        var other = new LivingIncomingDamageEvent(p, new net.neoforged.neoforge.common.damagesource.DamageContainer(level.damageSources().generic(), 5.0F));
        NeoForge.EVENT_BUS.post(other);
        if (other.isCanceled()) {
            problems.add("ordinary damage was cancelled");
        }
        give(p);
        var plain = new LivingIncomingDamageEvent(p, new net.neoforged.neoforge.common.damagesource.DamageContainer(level.damageSources().source(TTDamageTypes.TAINT), 5.0F));
        NeoForge.EVENT_BUS.post(plain);
        if (plain.isCanceled()) {
            problems.add("taint damage was cancelled without the infusion");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void amphibious_and_synthskin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        give(p, SelfInfusions.AMPHIBIOUS);
        BlockPos water = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlock(water, Blocks.WATER.defaultBlockState(), 3);
        p.moveTo(water.getX() + 0.5, water.getY(), water.getZ() + 0.5);
        p.setAirSupply(40);
        p.baseTick();
        if (!p.isInWater()) {
            problems.add("(test) the fake player is not in the water");
        } else {
            p.setAirSupply(40);
            post(p);
            if (p.getAirSupply() != p.getMaxAirSupply()) {
                problems.add("air supply " + p.getAirSupply() + " in water");
            }
        }
        give(p);
        p.setAirSupply(40);
        post(p);
        if (p.getAirSupply() != 40) {
            problems.add("air refilled without the infusion");
        }
        // synthskin: one hunger point, no saturation, every 200 ticks (tickCount 0 counts), in daylight under the sky
        give(p, SelfInfusions.SYNTH);
        p.moveTo(helper.absoluteVec(new Vec3(8.5, 6.0, 8.5)));
        p.getFoodData().setFoodLevel(10);
        p.getFoodData().setSaturation(0.0F);
        boolean daySky = level.isDay() && level.canSeeSky(p.blockPosition());
        post(p);
        int expected = daySky ? 11 : 10;
        if (p.getFoodData().getFoodLevel() != expected || p.getFoodData().getSaturationLevel() != 0.0F) {
            problems.add("food " + p.getFoodData().getFoodLevel() + ", saturation " + p.getFoodData().getSaturationLevel() + " (day and sky: " + daySky + ")");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void spider_climb(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        give(p, SelfInfusions.SPIDER);
        p.moveTo(helper.absoluteVec(new Vec3(4.5, 3.0, 4.5)));
        p.horizontalCollision = true;
        p.setDeltaMovement(0.0, -0.5, 0.0);
        p.fallDistance = 5.0F;
        SelfInfusions.climb(p);
        if (p.getDeltaMovement().y != 0.2 || p.fallDistance != 0.0F) {
            problems.add("climbing: dy " + p.getDeltaMovement().y + ", fall " + p.fallDistance);
        }
        p.setShiftKeyDown(true);
        SelfInfusions.climb(p);
        if (p.getDeltaMovement().y != 0.0) {
            problems.add("sneaking against the wall: dy " + p.getDeltaMovement().y);
        }
        p.setShiftKeyDown(false);
        // toggled off (key C): nothing happens
        if (!SelfInfusions.handleKey(p, SelfInfusions.KEY_CLIMB) || !SelfInfusions.data(p).climbOff()) {
            problems.add("the C toggle did not switch the climb off");
        }
        p.setDeltaMovement(0.0, -0.5, 0.0);
        SelfInfusions.climb(p);
        if (p.getDeltaMovement().y != -0.5) {
            problems.add("climbing while toggled off: dy " + p.getDeltaMovement().y);
        }
        SelfInfusions.handleKey(p, SelfInfusions.KEY_CLIMB);
        if (SelfInfusions.data(p).climbOff()) {
            problems.add("the C toggle did not switch the climb back on");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void warped_tumor_absorbs_and_returns_warp(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        int old = SelfConfig.testTumor;
        SelfConfig.testTumor = 10;
        try {
            for (WarpType type : WarpType.values()) {
                WarpHelper.getWarp(p).set(type, 0);
            }
            int p0 = WarpHelper.getWarp(p).get(WarpType.PERMANENT);
            int n0 = WarpHelper.getWarp(p).get(WarpType.NORMAL);
            int t0 = WarpHelper.getWarp(p).get(WarpType.TEMPORARY);
            WarpHelper.addWarp(p, 6, WarpType.PERMANENT);
            WarpHelper.addWarp(p, 8, WarpType.NORMAL);
            WarpHelper.addWarp(p, 4, WarpType.TEMPORARY);
            give(p, SelfInfusions.TUMOR);
            SelfInfusions.warpTumor(p);
            SelfData d = SelfInfusions.data(p);
            // capacity 10: permanent first (6), then sticky (4 of 8), temporary last (none)
            if (d.tumorWarpPermanent() != 6 || d.tumorWarp() != 4 || d.tumorWarpTemp() != 0) {
                problems.add("tumor holds perm " + d.tumorWarpPermanent() + ", sticky " + d.tumorWarp() + ", temp " + d.tumorWarpTemp());
            }
            if (WarpHelper.getWarp(p).get(WarpType.PERMANENT) != p0 || WarpHelper.getWarp(p).get(WarpType.NORMAL) != n0 + 4
                    || WarpHelper.getWarp(p).get(WarpType.TEMPORARY) != t0 + 4) {
                problems.add("the player's warp after absorbing: " + WarpHelper.getWarp(p).get(WarpType.PERMANENT) + "/"
                        + WarpHelper.getWarp(p).get(WarpType.NORMAL) + "/" + WarpHelper.getWarp(p).get(WarpType.TEMPORARY));
            }
            SelfInfusions.warpTumor(p);   // full: nothing more moves
            if (SelfInfusions.data(p).tumorWarp() != 4) {
                problems.add("a full tumor took more warp");
            }
            SelfInfusions.returnWarp(p);
            if (WarpHelper.getWarp(p).get(WarpType.PERMANENT) != p0 + 6 || WarpHelper.getWarp(p).get(WarpType.NORMAL) != n0 + 8) {
                problems.add("returnWarp did not give the warp back");
            }
        } finally {
            SelfConfig.testTumor = old;
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ keys, workbench, persistence

    @GameTest(template = "empty", batch = BATCH)
    public static void key_payloads_are_refused_without_the_infusion(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        for (int action : new int[]{SelfInfusions.KEY_FINGERS, SelfInfusions.KEY_CLIMB, SelfInfusions.KEY_CHAMELEON, 7}) {
            if (SelfInfusions.handleKey(p, action)) {
                problems.add("action " + action + " accepted without an infusion");
            }
        }
        if (p.containerMenu instanceof FingersMenu || SelfInfusions.data(p).climbOff() || SelfInfusions.data(p).invisibleOff()) {
            problems.add("a refused key still changed something");
        }
        // holding the infusion of another key does not open this one
        give(p, SelfInfusions.SPIDER);
        if (SelfInfusions.handleKey(p, SelfInfusions.KEY_FINGERS) || SelfInfusions.handleKey(p, SelfInfusions.KEY_CHAMELEON)) {
            problems.add("a key was accepted with the wrong infusion");
        }
        if (!SelfInfusions.handleKey(p, SelfInfusions.KEY_CLIMB)) {
            problems.add("the climb key was refused with Spider Climb");
        }
        give(p, SelfInfusions.MORPHIC);
        // (the fake player's connection may not open screens, so only the acceptance is checked; the menu itself has its own test)
        if (!SelfInfusions.handleKey(p, SelfInfusions.KEY_FINGERS)) {
            problems.add("the M key was refused with Morphic Fingers");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void morphic_fingers_crafts_and_keeps_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, true);
        give(p, SelfInfusions.MORPHIC);
        FingersMenu menu = new FingersMenu(5, p.getInventory());
        if (!menu.stillValid(p)) {
            problems.add("the menu is not valid for a player with the infusion");
        }
        for (int i = 0; i < 4; i++) {
            int slot = new int[]{0, 1, 3, 4}[i];
            menu.grid().setItem(slot, new ItemStack(Items.OAK_PLANKS));
        }
        if (!menu.resultStack().is(Items.CRAFTING_TABLE)) {
            problems.add("result " + menu.resultStack() + " (want a crafting table from 2x2 planks)");
        } else {
            ItemStack out = menu.getSlot(FingersMenu.RESULT_SLOT).remove(1);
            if (!out.is(Items.CRAFTING_TABLE)) {
                problems.add("taking the result gave " + out);
            }
            for (int i = 0; i < 9; i++) {
                if (!menu.grid().getItem(i).isEmpty()) {
                    problems.add("grid slot " + i + " still holds " + menu.grid().getItem(i));
                }
            }
        }
        menu.grid().setItem(0, new ItemStack(Items.STICK, 3));
        menu.removed(p);
        boolean back = false;
        for (ItemStack s : p.getInventory().items) {
            back |= s.is(Items.STICK) && s.getCount() == 3;
        }
        if (!back || !menu.grid().isEmpty()) {
            problems.add("the fingers kept the items (back in inventory: " + back + ")");
        }
        give(p);
        if (menu.stillValid(p)) {
            problems.add("the menu stayed valid after losing the infusion");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void data_round_trips_through_save_and_sync(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        SelfData d = SelfData.EMPTY.with(SelfInfusions.QUICKSILVER).with(SelfInfusions.TUMOR).withTumor(3, 2, 1).withToggles(true, false);
        var json = SelfData.CODEC.encodeStart(JsonOps.INSTANCE, d).getOrThrow();
        SelfData back = SelfData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        if (!back.equals(d)) {
            problems.add("save round trip: " + back + " vs " + d);
        }
        if (!SelfData.EMPTY.isEmpty() || d.isEmpty()) {
            problems.add("isEmpty");
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        SelfData.SYNC_CODEC.encode(buf, d);
        SelfData synced = SelfData.SYNC_CODEC.decode(buf);
        if (!synced.ids().equals(d.ids()) || !synced.climbOff() || synced.invisibleOff()) {
            problems.add("sync round trip: " + synced);
        }
        // the old short array is padded to twelve
        SelfData padded = new SelfData(List.of(1, 2), 0, 0, 0, false, false);
        if (padded.ids().size() != 12 || !padded.has(2)) {
            problems.add("padding: " + padded.ids());
        }
        // twelve is the cap
        SelfData full = SelfData.EMPTY;
        for (int i = 1; i <= 13; i++) {
            full = full.with(1 + (i % 10));
        }
        if (full.ids().stream().filter(i -> i != 0).count() != 12) {
            problems.add("slot cap: " + full.ids());
        }
        TestSupport.done(helper, problems);
    }
}
