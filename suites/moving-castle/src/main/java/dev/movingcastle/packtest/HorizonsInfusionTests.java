package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.entity.trait.MobTrait;
import com.leclowndu93150.thaumaturge.api.entity.trait.MobTraits;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal;
import com.leclowndu93150.thaumaturge.mixin.world.entity.MobAccessor;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.item.SyringeUtil;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THInfusion;
import dev.movingcastle.thaumichorizons.registry.THItems;
import dev.movingcastle.thaumichorizons.vat.CreatureInfusionRecipe;
import dev.movingcastle.thaumichorizons.vat.InfusionData;
import dev.movingcastle.thaumichorizons.vat.VatBlockEntity;
import dev.movingcastle.thaumichorizons.vat.VatMatrixBlock;
import dev.movingcastle.thaumichorizons.vat.VatRitual;
import dev.movingcastle.thaumichorizons.vat.VatStructure;
import dev.movingcastle.thaumichorizons.vat.trait.InfusionTraits;
import dev.movingcastle.thaumichorizons.vat.trait.TraitEvents;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H1-4: the creature infusion ritual in the Vat and the ten traits (start rules, a full run, damage and
 * events, break kills, each trait's effect, costs through a blood sample into a clone, persistence).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsInfusionTests {
    private static final String BATCH = "horizons_h1_infusion";

    private HorizonsInfusionTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static void raw(GameTestHelper helper, BlockPos o) {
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
    }

    /** A formed vat at relative (5,1,5) with the matrix on its lid: returns the controller (relative (6,4,6)). */
    private static BlockPos vat(GameTestHelper helper, boolean matrix) {
        BlockPos o = helper.absolutePos(new BlockPos(5, 1, 5));
        raw(helper, o);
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

    /** A pedestal at the controller's x/z offset and 3 below it (the vat's own bottom layer). */
    private static void pedestal(GameTestHelper helper, BlockPos c, int dx, int dz, ItemStack item) {
        BlockPos p = c.offset(dx, -3, dz);
        helper.getLevel().setBlock(p, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        if (!item.isEmpty() && helper.getLevel().getBlockEntity(p) instanceof BlockEntityPedestal ped) {
            ped.setItem(item);
        }
    }

    private static ItemStack swift2() {
        return PotionContents.createItemStack(Items.POTION, Potions.STRONG_SWIFTNESS);
    }

    private static ItemStack t(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", id)));
    }

    /** Quicksilver Limbs: potion and two quicksilver on three pedestals, one mirror pedestal empty (symmetry score 1). */
    private static void quicksilverLayout(GameTestHelper helper, BlockPos c) {
        pedestal(helper, c, -4, 0, swift2());
        pedestal(helper, c, 4, 0, t("quicksilver"));
        pedestal(helper, c, 0, -4, t("quicksilver"));
        pedestal(helper, c, 0, 4, ItemStack.EMPTY);
    }

    private static ServerPlayer player(GameTestHelper helper, boolean research) {
        ServerPlayer p = TestSupport.player(helper, "infuse");
        if (research) {
            TestSupport.grantResearch(p);
        }
        return p;
    }

    private static CompoundTag creature(ServerLevel level, EntityType<?> type, float health) {
        LivingEntity e = (LivingEntity) type.create(level);
        e.setHealth(health);
        CompoundTag t = new CompoundTag();
        e.save(t);
        return t;
    }

    private static ResourceKey<MobTrait> key(String name) {
        return InfusionTraits.key(name);
    }

    private static Map<ResourceKey<IAspect>, Integer> aspects(Object... kv) {
        Map<ResourceKey<IAspect>, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", (String) kv[i])), (Integer) kv[i + 1]);
        }
        return m;
    }

    private static final Map<ResourceKey<IAspect>, Integer> QUICKSILVER = aspects("motus", 16, "machina", 8, "volatus", 4);

    /** Feeds the demand and ticks until the vat is back in curative mode (or {@code max} ticks). Returns the ticks used. */
    private static int run(GameTestHelper helper, BlockPos c, Map<ResourceKey<IAspect>, Integer> feed, int max) {
        VatBlockEntity be = be(helper, c);
        tick(helper, c, 1);
        feed.forEach((a, n) -> be.accept(a, n, false));
        int ticks = 1;
        while (be.mode() == VatBlockEntity.MODE_INFUSION && ticks < max) {
            tick(helper, c, 1);
            ticks++;
        }
        return ticks;
    }

    // ------------------------------------------------------------------ data

    @GameTest(template = "big", batch = BATCH)
    public static void matrix_recipe_traits_and_data_exist(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String n : InfusionTraits.NAMES) {
            if (!level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "creature_infusion/" + n)).isPresent()) {
                problems.add("no creature_infusion recipe " + n);
            }
            if (!level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "infusion/display_" + n)).isPresent()) {
                problems.add("no display infusion " + n);
            }
            if (!com.leclowndu93150.thaumaturge.registry.TTMobTraits.registry().containsKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", n))) {
                problems.add("trait not registered: " + n);
            }
        }
        if (!level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "infusion/modified_matrix")).isPresent()) {
            problems.add("no matrix infusion recipe");
        }
        // the ten trait recipes (other phases add recipes of the same type under other names)
        long traitRecipes = level.getRecipeManager().getAllRecipesFor(THInfusion.CREATURE_INFUSION_TYPE.get()).stream()
                .filter(h -> InfusionTraits.NAMES.contains(h.id().getPath().replace("creature_infusion/", ""))).count();
        if (traitRecipes != 10) {
            problems.add("creature trait recipes: " + traitRecipes);
        }
        // the numbers of the original table
        CreatureInfusionRecipe q = (CreatureInfusionRecipe) level.getRecipeManager()
                .byKey(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "creature_infusion/quicksilver_limbs")).get().value();
        if (!q.aspectMap().equals(QUICKSILVER) || q.instability() != 3 || q.components().size() != 3) {
            problems.add("quicksilver recipe: " + q.aspectMap() + " inst " + q.instability());
        }
        // the matrix only sits on a controller
        BlockPos c = vat(helper, false);
        if (!VatMatrixBlock.onController(level, c.above()) || VatMatrixBlock.onController(level, c.above(3))) {
            problems.add("matrix placement rule");
        }
        if (THInfusion.VAT_MATRIX.get().defaultBlockState().canSurvive(level, c.above(3))) {
            problems.add("the matrix survives in mid-air");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ start rules

    @GameTest(template = "big", batch = BATCH)
    public static void start_rules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        quicksilverLayout(helper, c);
        ServerPlayer p = player(helper, true);
        // no occupant
        if (be.startInfusion(level, p)) {
            problems.add("started with an empty vat");
        }
        be.setOccupant(creature(level, EntityType.COW, 10.0F));
        // no research
        ServerPlayer naive = player(helper, false);
        if (be.startInfusion(level, naive)) {
            problems.add("started without the research");
        }
        // no matrix
        level.setBlock(c.above(), Blocks.AIR.defaultBlockState(), 3);
        if (be.startInfusion(level, p)) {
            problems.add("started without a matrix");
        }
        level.setBlock(c.above(), THInfusion.VAT_MATRIX.get().defaultBlockState(), 3);
        // an extra item
        pedestal(helper, c, 4, 4, new ItemStack(Items.STICK));
        if (be.startInfusion(level, p)) {
            problems.add("started with an extra item on a pedestal");
        }
        level.setBlock(c.offset(4, -3, 4), Blocks.AIR.defaultBlockState(), 3);
        // a missing item
        BlockPos missing = c.offset(0, -3, -4);
        BlockEntityPedestal ped = (BlockEntityPedestal) level.getBlockEntity(missing);
        ItemStack keep = ped.getItem();
        ped.setItem(ItemStack.EMPTY);
        if (be.startInfusion(level, p)) {
            problems.add("started with an ingredient missing");
        }
        ped.setItem(keep);
        // the right items start it, with symmetry 1 + recipe instability 3
        if (!be.startInfusion(level, p) || be.mode() != VatBlockEntity.MODE_INFUSION || be.ritual() == null) {
            problems.add("did not start with the right items");
        } else if (be.ritual().instability != 4 || be.ritual().recipeInstability != 3) {
            problems.add("instability " + be.ritual().instability + " (want symmetry 1 + 3)");
        }
        if (be.startInfusion(level, p)) {
            problems.add("started twice");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void valid_targets_and_ban_list(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        if (!VatBlockEntity.validTarget((LivingEntity) EntityType.COW.create(level)) || !VatBlockEntity.validTarget((LivingEntity) EntityType.WOLF.create(level))
                || !VatBlockEntity.validTarget((LivingEntity) EntityType.CREEPER.create(level))) {
            problems.add("cow, wolf or creeper refused");
        }
        EntityType<?>[] banned = {EntityType.GHAST, EntityType.ENDERMAN, EntityType.WITCH, EntityType.BLAZE, EntityType.MAGMA_CUBE,
                EntityType.ZOMBIE, EntityType.SKELETON, EntityType.IRON_GOLEM, EntityType.SNOW_GOLEM, EntityType.VILLAGER, EntityType.WANDERING_TRADER,
                EntityType.WITHER_SKELETON, EntityType.PHANTOM};
        for (EntityType<?> type : banned) {
            if (VatBlockEntity.validTarget((LivingEntity) type.create(level))) {
                problems.add(type + " accepted");
            }
        }
        // decision J2: a subclass of a banned class is banned too
        EnderMan sub = new EnderMan(EntityType.ENDERMAN, level) {
        };
        if (VatBlockEntity.validTarget(sub)) {
            problems.add("a subclass of Enderman was accepted");
        }
        if (VatBlockEntity.validTarget(player(helper, true))) {
            problems.add("a player was accepted");
        }
        // thaumaturge's own: pech, wisp, tainted
        for (String id : new String[]{"pech", "wisp", "taint_crawler", "taintacle"}) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", id));
            Entity e = type.create(level);
            if (e instanceof LivingEntity l && VatBlockEntity.validTarget(l)) {
                problems.add(id + " accepted");
            }
        }
        // instilled loyalty needs a mind: no spider, squid or slime
        if (VatBlockEntity.hasMind((LivingEntity) EntityType.SPIDER.create(level)) || VatBlockEntity.hasMind((LivingEntity) EntityType.SQUID.create(level))
                || VatBlockEntity.hasMind((LivingEntity) EntityType.SLIME.create(level)) || !VatBlockEntity.hasMind((LivingEntity) EntityType.COW.create(level))) {
            problems.add("hasMind rule");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the ritual

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 200)
    public static void full_run_quicksilver_limbs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        quicksilverLayout(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 10.0F));
        ServerPlayer p = player(helper, true);
        if (!be.startInfusion(level, p)) {
            problems.add("did not start");
            TestSupport.done(helper, problems);
            return;
        }
        be.ritual().instability = 0;
        tick(helper, c, 1);
        if (be.accept(TTAspects.MOTUS, 99, true) != 16 || be.accept(TTAspects.MACHINA, 99, true) != 8 || be.accept(TTAspects.VOLATUS, 99, true) != 4
                || be.accept(TTAspects.VICTUS, 1, true) != 0) {
            problems.add("the vat should demand motus 16, machina 8, volatus 4 only");
        }
        // items are not pulled while essentia is still missing
        be.accept(TTAspects.MOTUS, 16, false);
        be.accept(TTAspects.MACHINA, 8, false);
        tick(helper, c, 100);
        if (be.ritual() == null || be.ritual().remaining.size() != 3) {
            problems.add("items were pulled before the essentia was in");
        }
        be.accept(TTAspects.VOLATUS, 4, false);
        int ticks = run(helper, c, Map.of(), 400);
        // 3 items x 6 cycles of 10 ticks, then the finishing cycle
        if (be.mode() != VatBlockEntity.MODE_CURATIVE || be.ritual() != null) {
            problems.add("did not finish in " + ticks + " ticks");
        }
        if (ticks < 170 || ticks > 200) {
            problems.add("took " + ticks + " ticks (want about 180: 3 items x 60 ticks)");
        }
        LivingEntity occ = be.occupant(level);
        if (occ == null || !MobTraits.has(occ, key("quicksilver_limbs"))) {
            problems.add("the occupant has no Quicksilver Limbs");
        } else {
            double speed = occ.getAttributeValue(Attributes.MOVEMENT_SPEED) / occ.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue();
            if (Math.abs(speed - 1.3) > 1.0e-6) {
                problems.add("speed factor " + speed);
            }
            if (Math.abs(occ.getAttributeValue(Attributes.JUMP_STRENGTH) - (occ.getAttribute(Attributes.JUMP_STRENGTH).getBaseValue() + 0.1)) > 1.0e-6) {
                problems.add("jump strength " + occ.getAttributeValue(Attributes.JUMP_STRENGTH));
            }
            if (!InfusionData.of(occ).costKeys().equals(QUICKSILVER)) {
                problems.add("costs " + InfusionData.of(occ).costKeys());
            }
        }
        for (int[] d : new int[][]{{-4, 0}, {4, 0}, {0, -4}}) {
            if (!((BlockEntityPedestal) level.getBlockEntity(c.offset(d[0], -3, d[1]))).getItem().isEmpty()) {
                problems.add("pedestal " + d[0] + "," + d[1] + " still holds its item");
            }
        }
        if (!be.tank().isEmpty()) {
            problems.add("the tank was not emptied: " + be.tank());
        }
        // the data a sample or a jar would copy carries the trait and the costs, and survives a round trip
        CompoundTag data = be.occupantData();
        if (!InfusionData.readCosts(data).equals(QUICKSILVER)) {
            problems.add("costs missing from the saved creature data: " + InfusionData.readCosts(data));
        }
        LivingEntity again = (LivingEntity) EntityType.create(data, level).orElse(null);
        if (again == null || !MobTraits.has(again, key("quicksilver_limbs")) || !InfusionData.of(again).costKeys().equals(QUICKSILVER)) {
            problems.add("trait or costs lost when the creature is rebuilt from its data");
        }
        // a second Quicksilver Limbs is refused (each infusion once)
        quicksilverLayout(helper, c);
        if (be.startInfusion(level, p)) {
            problems.add("a second Quicksilver Limbs started");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void subject_damage_follows_the_original_formula(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        quicksilverLayout(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 10.0F));
        ServerPlayer p = player(helper, true);
        be.startInfusion(level, p);
        boolean events = VatRitual.eventsEnabled;
        VatRitual.eventsEnabled = false;
        try {
            // an empty aura gives no vis: damage per cycle = instability / 10 / 5
            AuraHelper.drainVis(level, c.above(), 1.0e6F, false);
            be.ritual().instability = 10;
            float before = be.occupant(level).getHealth();
            tick(helper, c, 10 * 5);
            float lost = before - be.occupant(level).getHealth();
            float expected = 5 * 10 / 10.0F / 5.0F;
            if (Math.abs(lost - expected) > 0.01F) {
                problems.add("lost " + lost + " health in 5 cycles, expected " + expected);
            }
            // lethal instability kills: the subject dies, flux spills, the ritual ends
            be.ritual().instability = 25;
            be.occupant(level).setHealth(0.5F);
            AuraHelper.drainVis(level, c.above(), 1.0e6F, false);
            tick(helper, c, 10);
            if (be.hasOccupant() || be.mode() != VatBlockEntity.MODE_CURATIVE || be.ritual() != null) {
                problems.add("the subject survived lethal damage");
            }
        } finally {
            VatRitual.eventsEnabled = events;
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void instability_events_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        quicksilverLayout(helper, c);
        be.setOccupant(creature(level, EntityType.RAVAGER, 100.0F));
        be.startInfusion(level, player(helper, true));
        if (be.ritual() == null) {
            problems.add("did not start (a ravager is a valid subject)");
            TestSupport.done(helper, problems);
            return;
        }
        be.ritual().instability = 25;
        int before = VatRitual.eventsTriggered;
        // 25 / 501 per cycle: 150 cycles without one is about 5e-4; 150 cycles cost the ravager at most 75 of its 100 health
        for (int i = 0; i < 150 * 10 && VatRitual.eventsTriggered == before && be.mode() == VatBlockEntity.MODE_INFUSION; i++) {
            tick(helper, c, 1);
        }
        if (VatRitual.eventsTriggered == before) {
            problems.add("no instability event in 150 cycles at instability 25");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void breaking_the_matrix_kills_the_subject(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        quicksilverLayout(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 10.0F));
        be.startInfusion(level, player(helper, true));
        be.ritual().instability = 0;
        tick(helper, c, 25);
        level.setBlock(c.above(), Blocks.AIR.defaultBlockState(), 3);
        if (be.hasOccupant() || be.mode() != VatBlockEntity.MODE_CURATIVE || be.ritual() != null) {
            problems.add("the subject lived after the matrix was broken: mode " + be.mode());
        }
        int flux = 0;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-8, -4, -8), c.offset(8, 2, 8))) {
            if (com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux.isPhysicalFlux(level.getBlockState(q))) {
                flux++;
            }
        }
        if (flux == 0) {
            problems.add("no flux spilled");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void ritual_state_survives_save_and_load(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        quicksilverLayout(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 10.0F));
        be.startInfusion(level, player(helper, true));
        be.ritual().instability = 7;
        tick(helper, c, 1);
        be.accept(TTAspects.MOTUS, 5, false);
        CompoundTag saved = be.saveWithoutMetadata(level.registryAccess());
        VatBlockEntity copy = new VatBlockEntity(c, level.getBlockState(c));
        copy.loadWithComponents(saved, level.registryAccess());
        copy.setLevel(level);
        VatRitual r = copy.ritual();
        if (copy.mode() != VatBlockEntity.MODE_INFUSION || r == null || r.instability != 7 || r.remaining.size() != 3 || r.recipeInstability != 3
                || !r.aspects.equals(QUICKSILVER) || r.starter == null) {
            problems.add("ritual lost: " + r);
        }
        if (copy.tankAmount(TTAspects.MOTUS) != 5) {
            problems.add("tank lost");
        }
        if (be.ritualInstability() != 7 || copy.ritualInstability() != 7) {
            problems.add("instability accessor");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the traits

    private static LivingEntity with(GameTestHelper helper, EntityType<?> type, String trait) {
        LivingEntity e = (LivingEntity) type.create(helper.getLevel());
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        MobTraits.add(e, com.leclowndu93150.thaumaturge.registry.TTMobTraits.registry().getHolderOrThrow(key(trait)));
        return e;
    }

    @GameTest(template = "big", batch = BATCH)
    public static void traits_claws_awakened_blood_diamondflesh(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        LivingEntity wolf = with(helper, EntityType.WOLF, "thaumium_claws");
        double base = wolf.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue();
        if (Math.abs(wolf.getAttributeValue(Attributes.ATTACK_DAMAGE) - base * 3.0) > 1.0e-6) {
            problems.add("claws: " + wolf.getAttributeValue(Attributes.ATTACK_DAMAGE) + " from base " + base);
        }
        LivingEntity cow = with(helper, EntityType.COW, "awakened_blood");
        cow.setHealth(5.0F);
        cow.tickCount = 49;
        InfusionTraits.AWAKENED_BLOOD.get().tick(cow);
        if (cow.getHealth() != 5.0F) {
            problems.add("healed off the 50-tick beat");
        }
        cow.tickCount = 50;
        InfusionTraits.AWAKENED_BLOOD.get().tick(cow);
        if (cow.getHealth() != 6.0F) {
            problems.add("awakened blood did not heal 1 at tick 50: " + cow.getHealth());
        }
        LivingEntity pig = with(helper, EntityType.PIG, "diamondflesh");
        DamageSource generic = level.damageSources().generic();
        DamageSource voidDamage = level.damageSources().fellOutOfWorld();
        if (Math.abs(InfusionTraits.DIAMONDFLESH.get().onHurt(pig, null, generic, 10.0F) - 8.0F) > 1.0e-6F
                || InfusionTraits.DIAMONDFLESH.get().onHurt(pig, null, voidDamage, 10.0F) != 10.0F) {
            problems.add("diamondflesh: a fifth off ordinary damage, none off the void");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void trait_enderheart_blinks_from_projectiles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        // a floor wide enough for the random target (the blink looks down for ground)
        BlockPos floor = helper.absolutePos(new BlockPos(0, 0, 0));
        for (int x = -34; x <= 48; x += 1) {
            for (int z = -34; z <= 48; z += 1) {
                BlockPos q = floor.offset(x, -1, z);
                if (level.hasChunkAt(q) && level.getBlockState(q).isAir()) {
                    level.setBlock(q, Blocks.STONE.defaultBlockState(), 2);
                }
            }
        }
        LivingEntity cow = with(helper, EntityType.COW, "enderheart");
        BlockPos at = helper.absolutePos(new BlockPos(7, 1, 7));
        cow.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(cow);
        Vec3 before = cow.position();
        Arrow arrow = EntityType.ARROW.create(level);
        boolean took = cow.hurt(level.damageSources().arrow(arrow, null), 6.0F);
        if (took || cow.getHealth() != cow.getMaxHealth()) {
            problems.add("the arrow hurt an Enderheart creature (health " + cow.getHealth() + ")");
        }
        if (cow.position().distanceTo(before) < 0.5) {
            problems.add("the creature did not blink away");
        }
        // other damage is not touched
        if (!cow.hurt(level.damageSources().generic(), 2.0F)) {
            problems.add("ordinary damage was cancelled");
        }
        cow.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void trait_shockskin_zaps_its_attacker(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        LivingEntity cow = with(helper, EntityType.COW, "shockskin");
        LivingEntity p = (LivingEntity) EntityType.PIG.create(level);
        BlockPos at = helper.absolutePos(new BlockPos(5, 1, 3));
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.addFreshEntity(p);
        cow.setLastHurtByMob(p);
        float before = p.getHealth();
        cow.tickCount = 29;
        InfusionTraits.SHOCKSKIN.get().tick(cow);
        if (p.getHealth() != before) {
            problems.add("zapped off the 30-tick beat");
        }
        cow.tickCount = 30;
        InfusionTraits.SHOCKSKIN.get().tick(cow);
        if (Math.abs(before - p.getHealth() - 1.0F) > 0.01F) {
            problems.add("the zap did " + (before - p.getHealth()) + " damage (want 1)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void trait_runic_hide_absorbs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        LivingEntity cow = with(helper, EntityType.COW, "runic_hide");
        DamageSource generic = level.damageSources().generic();
        if (InfusionData.of(cow).runic() != 6) {
            problems.add("charge " + InfusionData.of(cow).runic() + " (want 6)");
        }
        float a = InfusionTraits.RUNIC_HIDE.get().onHurt(cow, null, generic, 4.0F);
        if (a != 0.0F || InfusionData.of(cow).runic() != 2) {
            problems.add("4 damage: through " + a + ", charge " + InfusionData.of(cow).runic() + " (want 0 and 2)");
        }
        a = InfusionTraits.RUNIC_HIDE.get().onHurt(cow, null, generic, 5.0F);
        if (Math.abs(a - 3.0F) > 1.0e-6F || InfusionData.of(cow).runic() != 0) {
            problems.add("5 damage on 2 charge: through " + a + ", charge " + InfusionData.of(cow).runic() + " (want 3 and 0)");
        }
        a = InfusionTraits.RUNIC_HIDE.get().onHurt(cow, null, generic, 2.0F);
        if (a != 2.0F) {
            problems.add("an empty shield absorbed");
        }
        for (DamageSource exempt : new DamageSource[]{level.damageSources().drown(), level.damageSources().wither(), level.damageSources().fellOutOfWorld(),
                level.damageSources().starve()}) {
            InfusionData.set(cow, InfusionData.of(cow).withRunic(6));
            if (InfusionTraits.RUNIC_HIDE.get().onHurt(cow, null, exempt, 3.0F) != 3.0F || InfusionData.of(cow).runic() != 6) {
                problems.add("the shield took " + exempt.type().msgId());
            }
        }
        InfusionData.set(cow, InfusionData.of(cow).withRunic(2));
        cow.tickCount = 99;
        InfusionTraits.RUNIC_HIDE.get().tick(cow);
        cow.tickCount = 100;
        InfusionTraits.RUNIC_HIDE.get().tick(cow);
        if (InfusionData.of(cow).runic() != 3) {
            problems.add("refill " + InfusionData.of(cow).runic() + " (want 3)");
        }
        InfusionData.set(cow, InfusionData.of(cow).withRunic(6));
        InfusionTraits.RUNIC_HIDE.get().tick(cow);
        if (InfusionData.of(cow).runic() != 6) {
            problems.add("refilled past 6");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void trait_eldritch_fangs_poison_the_target(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        LivingEntity wolf = with(helper, EntityType.WOLF, "eldritch_fangs");
        LivingEntity pig = (LivingEntity) EntityType.PIG.create(level);
        BlockPos pigAt = helper.absolutePos(new BlockPos(5, 1, 3));
        pig.moveTo(pigAt.getX() + 0.5, pigAt.getY(), pigAt.getZ() + 0.5);
        level.addFreshEntity(pig);
        double base = wolf.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue();
        if (Math.abs(wolf.getAttributeValue(Attributes.ATTACK_DAMAGE) - base * 2.0) > 1.0e-6) {
            problems.add("fang damage " + wolf.getAttributeValue(Attributes.ATTACK_DAMAGE) + " from base " + base);
        }
        pig.hurt(wolf.damageSources().mobAttack(wolf), 1.0F);
        var poison = pig.getEffect(MobEffects.POISON);
        if (poison == null || poison.getDuration() > 40 || poison.getDuration() < 38 || poison.getAmplifier() != 0) {
            problems.add("the target is not poisoned for 40 ticks: " + poison);
        }
        if (wolf.hasEffect(MobEffects.POISON)) {
            problems.add("the biter was poisoned (the original's bug)");
        }
        pig.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void trait_instilled_loyalty_replaces_the_ai_and_sits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer owner = player(helper, false);
        Mob cow = (Mob) EntityType.COW.create(level);
        cow.moveTo(helper.absolutePos(new BlockPos(7, 1, 7)).getX() + 0.5, helper.absolutePos(new BlockPos(7, 1, 7)).getY(), helper.absolutePos(new BlockPos(7, 1, 7)).getZ() + 0.5);
        level.addFreshEntity(cow);
        int before = ((MobAccessor) cow).thaumaturge$getGoalSelector().getAvailableGoals().size();
        MobTraits.add(cow, com.leclowndu93150.thaumaturge.registry.TTMobTraits.registry().getHolderOrThrow(key("instilled_loyalty")));
        InfusionData.set(cow, InfusionData.of(cow).withOwner(owner.getUUID()));
        var goals = ((MobAccessor) cow).thaumaturge$getGoalSelector().getAvailableGoals();
        boolean own = goals.stream().anyMatch(g -> g.getGoal().getClass().getName().contains("LoyaltyGoals$FollowOwnerGoal"));
        boolean sit = goals.stream().anyMatch(g -> g.getGoal().getClass().getName().contains("LoyaltyGoals$SitGoal"));
        boolean vanilla = goals.stream().anyMatch(g -> g.getGoal() instanceof net.minecraft.world.entity.ai.goal.PanicGoal
                || g.getGoal() instanceof net.minecraft.world.entity.ai.goal.TemptGoal);
        if (!own || !sit || vanilla) {
            problems.add("goals: follow " + own + " sit " + sit + " vanilla panic/tempt " + vanilla + " (was " + before + " goals, now " + goals.size() + ")");
        }
        var targets = ((MobAccessor) cow).thaumaturge$getTargetSelector().getAvailableGoals();
        if (targets.stream().noneMatch(g -> g.getGoal().getClass().getName().contains("OwnerHurtByTargetGoal"))) {
            problems.add("no defend-the-owner target goal");
        }
        // sit toggle: only the owner
        ServerPlayer stranger = player(helper, false);
        PlayerInteractEvent.EntityInteract e1 = new PlayerInteractEvent.EntityInteract(stranger, InteractionHand.MAIN_HAND, cow);
        TraitEvents.onInteract(e1);
        if (InfusionData.of(cow).sitting() || e1.isCanceled()) {
            problems.add("a stranger made it sit");
        }
        PlayerInteractEvent.EntityInteract e2 = new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, cow);
        TraitEvents.onInteract(e2);
        if (!InfusionData.of(cow).sitting() || !e2.isCanceled()) {
            problems.add("the owner could not make it sit");
        }
        TraitEvents.onInteract(new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, cow));
        if (InfusionData.of(cow).sitting()) {
            problems.add("the owner could not make it follow again");
        }
        // the AI replacement survives a save and a reload
        CompoundTag saved = new CompoundTag();
        cow.save(saved);
        Mob again = (Mob) EntityType.create(saved, level).orElse(null);
        if (again == null || !InfusionData.of(again).owner().map(owner.getUUID()::equals).orElse(false)) {
            problems.add("owner lost on save/load");
        }
        cow.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void trait_portability_jars_the_creature(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, false);
        LivingEntity cow = with(helper, EntityType.COW, "portability");
        cow.moveTo(helper.absolutePos(new BlockPos(3, 1, 3)).getX() + 0.5, helper.absolutePos(new BlockPos(3, 1, 3)).getY(), helper.absolutePos(new BlockPos(3, 1, 3)).getZ() + 0.5);
        level.addFreshEntity(cow);
        // without the jar item (lane A's, absent in lane B) nothing happens
        if (BuiltInRegistries.ITEM.getOptional(TraitEvents.JAR).isEmpty()) {
            if (TraitEvents.jar(p, cow) || cow.isRemoved()) {
                problems.add("jarred without a jar item");
            }
        }
        // with a stand-in jar item
        if (!TraitEvents.jar(p, cow, Items.GLASS_BOTTLE) || !cow.isRemoved()) {
            problems.add("the stand-in jar did not take the creature");
        }
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, cow.getBoundingBox().inflate(3.0));
        CustomData data = drops.stream().map(d -> d.getItem().get(THDataComponents.CRITTER.get())).filter(d -> d != null).findFirst().orElse(null);
        if (data == null || !"minecraft:cow".equals(data.copyTag().getString("id"))) {
            problems.add("no jar with the cow's data dropped");
        } else {
            LivingEntity back = (LivingEntity) EntityType.create(data.copyTag(), level).orElse(null);
            if (back == null || !MobTraits.has(back, key("portability"))) {
                problems.add("the portability trait is not in the jar data");
            }
        }
        drops.forEach(Entity::discard);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void max_twelve_each_once(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        LivingEntity cow = (LivingEntity) EntityType.COW.create(level);
        for (String n : InfusionTraits.NAMES) {
            MobTraits.add(cow, com.leclowndu93150.thaumaturge.registry.TTMobTraits.registry().getHolderOrThrow(key(n)));
        }
        if (InfusionTraits.count(cow) != 10) {
            problems.add("count " + InfusionTraits.count(cow));
        }
        if (MobTraits.add(cow, com.leclowndu93150.thaumaturge.registry.TTMobTraits.registry().getHolderOrThrow(key("runic_hide")))) {
            problems.add("a trait was added twice");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ costs through a sample into a clone

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 300)
    public static void infused_clone_demands_its_costs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        quicksilverLayout(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 10.0F));
        ServerPlayer p = player(helper, true);
        be.startInfusion(level, p);
        be.ritual().instability = 0;
        run(helper, c, QUICKSILVER, 400);
        if (be.mode() != VatBlockEntity.MODE_CURATIVE || !MobTraits.has(be.occupant(level), key("quicksilver_limbs"))) {
            problems.add("setup: the infusion did not finish");
            TestSupport.done(helper, problems);
            return;
        }
        // the infused creature is released and sampled with the Warded Syringe (lane A's item), as a player would
        Entity live = EntityType.create(be.occupantData(), level).orElseThrow();
        BlockPos spot = helper.absolutePos(new BlockPos(2, 1, 8));
        live.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(live);
        p.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() - 0.4, 0.0F, 0.0F);
        ItemStack syringe = new ItemStack(THItems.WARDED_SYRINGE.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, syringe);
        syringe.getItem().use(level, p, InteractionHand.MAIN_HAND);
        ItemStack sample = ItemStack.EMPTY;
        for (ItemStack s : p.getInventory().items) {
            if (s.is(THItems.BLOOD_SAMPLE.get())) {
                sample = s;
            }
        }
        live.discard();
        if (sample.isEmpty()) {
            problems.add("the Warded Syringe gave no blood sample");
            sample = SyringeUtil.makeSample((LivingEntity) live, THItems.BLOOD_SAMPLE.get());
        }
        CompoundTag tag = sample.get(THDataComponents.CRITTER.get()).copyTag();
        if (!InfusionData.readCosts(tag).equals(QUICKSILVER)) {
            problems.add("the sample does not carry the costs: " + InfusionData.readCosts(tag));
        }
        // incarnate it in a second vat
        BlockPos c2 = c.above(6);
        BlockPos base2 = c2.offset(-1, -3, -1);
        raw(helper, base2);
        VatStructure.form(level, base2);
        VatBlockEntity be2 = be(helper, c2);
        be2.inventory().setItem(0, sample.copyWithCount(1));
        be2.inventory().setItem(1, new ItemStack(THItems.NUTRIENTS.get()));
        tick(helper, c2, 1);
        if (be2.accept(TTAspects.VICTUS, 99, true) != 4 || be2.accept(TTAspects.MOTUS, 99, true) != 16 || be2.accept(TTAspects.MACHINA, 99, true) != 8
                || be2.accept(TTAspects.VOLATUS, 99, true) != 4) {
            problems.add("the clone's demand is not Victus 4 + the infusion costs");
        }
        be2.accept(TTAspects.VICTUS, 4, false);
        be2.accept(TTAspects.MOTUS, 16, false);
        be2.accept(TTAspects.MACHINA, 8, false);
        tick(helper, c2, 60);
        if (be2.hasOccupant()) {
            problems.add("cloned with the volatus cost unpaid");
        }
        be2.accept(TTAspects.VOLATUS, 4, false);
        tick(helper, c2, 3);
        LivingEntity clone = be2.hasOccupant() ? be2.occupant(level) : null;
        if (clone == null || !MobTraits.has(clone, key("quicksilver_limbs")) || !InfusionData.of(clone).costKeys().equals(QUICKSILVER)) {
            problems.add("the clone lacks the trait or the costs");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 200)
    public static void loyalty_ritual_sets_the_owner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        pedestal(helper, c, -4, 0, new ItemStack(Items.SADDLE));
        pedestal(helper, c, 4, 0, t("brain"));
        pedestal(helper, c, 0, -4, new ItemStack(Items.GOLDEN_APPLE));
        ServerPlayer p = player(helper, true);
        be.setOccupant(creature(level, EntityType.SPIDER, 10.0F));
        if (be.startInfusion(level, p)) {
            problems.add("a spider was made loyal");
        }
        be.setOccupant(creature(level, EntityType.COW, 10.0F));
        if (!be.startInfusion(level, p)) {
            problems.add("loyalty did not start on a cow");
            TestSupport.done(helper, problems);
            return;
        }
        be.ritual().instability = 0;
        run(helper, c, aspects("cognitio", 4, "bestia", 3, "permutatio", 3), 400);
        LivingEntity cow = be.occupant(level);
        if (cow == null || !MobTraits.has(cow, key("instilled_loyalty")) || !InfusionData.of(cow).owner().map(p.getUUID()::equals).orElse(false)) {
            problems.add("the starter is not the owner");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 200)
    public static void eldritch_fangs_needs_its_own_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper, true);
        VatBlockEntity be = be(helper, c);
        pedestal(helper, c, -4, 0, t("ingot_void"));
        pedestal(helper, c, 4, 0, t("ingot_void"));
        pedestal(helper, c, 0, -4, t("vishroom"));
        pedestal(helper, c, 0, 4, t("vishroom"));
        be.setOccupant(creature(level, EntityType.WOLF, 10.0F));
        ServerPlayer p = player(helper, true);
        com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess.of(p).forget(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "eldritch_fangs"));
        if (be.startInfusion(level, p)) {
            problems.add("Eldritch Fangs started without its research");
        }
        TestSupport.grantResearch(p);
        if (!be.startInfusion(level, p)) {
            problems.add("Eldritch Fangs did not start with its research");
        } else {
            be.ritual().instability = 0;
            run(helper, c, aspects("alienis", 8, "aversio", 16, "metallum", 16, "mortuus", 16, "alkimia", 16), 600);
            if (!MobTraits.has(be.occupant(level), key("eldritch_fangs"))) {
                problems.add("no fangs after the run");
            }
        }
        TestSupport.done(helper, problems);
    }
}
