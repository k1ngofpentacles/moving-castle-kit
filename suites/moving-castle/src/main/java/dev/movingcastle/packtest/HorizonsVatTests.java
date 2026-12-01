package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THItems;
import dev.movingcastle.thaumichorizons.registry.THVat;
import dev.movingcastle.thaumichorizons.vat.VatBlockEntity;
import dev.movingcastle.thaumichorizons.vat.VatInteriorBlock;
import dev.movingcastle.thaumichorizons.vat.VatRole;
import dev.movingcastle.thaumichorizons.vat.VatSolidBlock;
import dev.movingcastle.thaumichorizons.vat.VatStructure;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/** Thaumic Horizons H1-3: the Curative Vat (formation, breaking, curative numbers, incarnation, persistence). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsVatTests {
    private static final String BATCH = "horizons_h1_vat";
    private static final ResourceLocation HEALING = ResourceLocation.fromNamespaceAndPath("thaumichorizons", "healing_vat");

    private HorizonsVatTests() {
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

    private static ItemStack wand(boolean full) {
        ItemStack w = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        if (full) {
            WandVisHelper.fill(w);
        }
        return w;
    }

    private static ServerPlayer player(GameTestHelper helper, boolean research) {
        ServerPlayer p = TestSupport.player(helper, "vat");
        TestSupport.grantResearch(p);
        if (!research) {
            PlayerResearchAccess.of(p).forget(HEALING);
        }
        return p;
    }

    private static boolean click(ServerLevel level, ServerPlayer p, BlockPos pos) {
        PlayerInteractEvent.RightClickBlock e = new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        VatStructure.onWand(e);
        return e.isCanceled();
    }

    /** A formed vat with its minimum corner at relative (5,1,5): returns the controller. */
    private static BlockPos formed(GameTestHelper helper) {
        BlockPos o = helper.absolutePos(new BlockPos(5, 1, 5));
        raw(helper, o);
        VatStructure.form(helper.getLevel(), o);
        return o.offset(1, 3, 1);
    }

    private static VatBlockEntity be(GameTestHelper helper, BlockPos controller) {
        return (VatBlockEntity) helper.getLevel().getBlockEntity(controller);
    }

    private static void tick(GameTestHelper helper, BlockPos c, int n) {
        for (int i = 0; i < n; i++) {
            VatBlockEntity.serverTick(helper.getLevel(), c, helper.getLevel().getBlockState(c), be(helper, c));
        }
    }

    private static CompoundTag creature(ServerLevel level, EntityType<?> type, float health, MobEffectInstance effect) {
        LivingEntity e = (LivingEntity) type.create(level);
        e.setHealth(health);
        if (effect != null) {
            e.addEffect(effect);
        }
        CompoundTag t = new CompoundTag();
        e.save(t);
        return t;
    }

    private static Holder<IAspect> holder(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    /** Ticks once so the vat has worked out what it demands, then gives it the essentia. */
    private static void feed(GameTestHelper helper, BlockPos c, int ticksBefore, ResourceKey<IAspect> aspect, int n) {
        tick(helper, c, ticksBefore);
        int took = be(helper, c).accept(aspect, n, false);
        if (took != n) {
            throw new AssertionError("vat took " + took + " of " + n + " " + aspect.location());
        }
    }

    // ------------------------------------------------------------------ formation

    @GameTest(template = "big", batch = BATCH)
    public static void vat_forms_with_wand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos o = helper.absolutePos(new BlockPos(5, 1, 5));
        BlockPos c = o.offset(1, 3, 1);
        ServerPlayer p = player(helper, false);
        ItemStack w = wand(true);
        p.setItemInHand(InteractionHand.MAIN_HAND, w);
        int aqua = WandVisHelper.getVis(w, TTAspects.AQUA);
        if (aqua < 5000) {
            problems.add("baseline wand has only " + aqua + " centivis aqua: nothing to pay with");
        }
        raw(helper, o);
        if (click(level, p, o.offset(1, 1, 0)) || !level.getBlockState(o.offset(1, 1, 0)).is(Tags.Blocks.GLASS_BLOCKS_COLORLESS)) {
            problems.add("formed without the research healing_vat");
        }
        PlayerResearchAccess.of(p).learn(HEALING);
        TestSupport.grantResearch(p);
        // an incomplete shape (a glass missing) must not form
        level.setBlock(o.offset(0, 2, 0), Blocks.AIR.defaultBlockState(), 3);
        if (click(level, p, o.offset(1, 1, 0))) {
            problems.add("formed from an incomplete shape");
        }
        level.setBlock(o.offset(0, 2, 0), Blocks.GLASS.defaultBlockState(), 3);
        // an empty wand cannot pay
        p.setItemInHand(InteractionHand.MAIN_HAND, wand(false));
        if (click(level, p, o.offset(1, 1, 0)) && level.getBlockState(c).is(THVat.VAT_SOLID.get())) {
            problems.add("formed with an empty wand");
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, w);
        if (!click(level, p, o.offset(2, 2, 1))) {
            problems.add("the wand click on glass was not taken");
        }
        int connectors = 0;
        int shells = 0;
        for (int dy = 0; dy < 4; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    BlockState s = level.getBlockState(o.offset(dx, dy, dz));
                    boolean centre = dx == 1 && dz == 1;
                    if (dy == 1 || dy == 2) {
                        if (centre ? !s.is(THVat.VAT_INTERIOR.get()) : !s.is(THVat.VAT.get())) {
                            problems.add("layer " + dy + " cell " + dx + "," + dz + " is " + s);
                        }
                    } else if (!s.is(THVat.VAT_SOLID.get())) {
                        problems.add("layer " + dy + " cell " + dx + "," + dz + " is " + s);
                    } else {
                        VatRole r = s.getValue(VatSolidBlock.ROLE);
                        if (r == VatRole.CONNECTOR) {
                            connectors++;
                            if (dy != 0 || (dx == 1) == (dz == 1)) {
                                problems.add("connector at the wrong cell " + dx + "," + dy + "," + dz);
                            }
                        } else if (r == VatRole.SHELL) {
                            shells++;
                        }
                        if (r == VatRole.CONTROLLER != (dy == 3 && centre)) {
                            problems.add("controller role wrong at " + dx + "," + dy + "," + dz);
                        }
                        if (r == VatRole.BASE_CENTRE != (dy == 0 && centre)) {
                            problems.add("base centre role wrong at " + dx + "," + dy + "," + dz);
                        }
                    }
                }
            }
        }
        if (connectors != 4 || shells != 12) {
            problems.add("connectors " + connectors + " (want 4), shells " + shells + " (want 12)");
        }
        if (!(level.getBlockEntity(c) instanceof VatBlockEntity)) {
            problems.add("no controller block entity at the top centre");
        }
        for (BlockPos in : VatStructure.inlets(c)) {
            IEssentiaConduit conduit = level.getCapability(EssentiaCapabilities.CONDUIT, in, Direction.DOWN);
            if (conduit == null) {
                problems.add("inlet " + in + " exposes no essentia conduit");
            }
        }
        // the wand's cap scales the price (iron: x1.1); the three primals must be paid alike, from 5000 up to 5500 centivis
        ItemStack fresh = wand(true);
        int pAqua = aqua - WandVisHelper.getVis(w, TTAspects.AQUA);
        int pTerra = WandVisHelper.getVis(fresh, TTAspects.TERRA) - WandVisHelper.getVis(w, TTAspects.TERRA);
        int pOrdo = WandVisHelper.getVis(fresh, TTAspects.ORDO) - WandVisHelper.getVis(w, TTAspects.ORDO);
        if (pAqua < 5000 || pAqua > 5500 || pAqua != pTerra || pAqua != pOrdo) {
            problems.add("vis paid: aqua " + pAqua + " terra " + pTerra + " ordo " + pOrdo + " (want equal, 5000-5500 centivis)");
        }
        int other = WandVisHelper.getVis(fresh, TTAspects.IGNIS) - WandVisHelper.getVis(w, TTAspects.IGNIS);
        if (other != 0) {
            problems.add("ignis was charged too: " + other);
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ breaking

    @GameTest(template = "big", batch = BATCH)
    public static void vat_break_reverts_and_kills(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        BlockPos o = c.offset(-1, -3, -1);
        VatBlockEntity be = be(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 5.0F, null));
        be.inventory().setItem(0, new ItemStack(Items.BEEF, 3));
        be.inventory().setItem(1, new ItemStack(THItems.NUTRIENTS.get(), 2));
        // break a glass block, as a player would
        level.setBlock(o.offset(0, 2, 1), Blocks.AIR.defaultBlockState(), 3);
        for (int dy = 0; dy < 4; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    BlockState s = level.getBlockState(o.offset(dx, dy, dz));
                    boolean centre = dx == 1 && dz == 1;
                    boolean ok;
                    if (dy == 0 || dy == 3) {
                        ok = centre ? s.is(TTBlocks.ALCHEMICAL_CONSTRUCT.get()) : s.is(TTBlocks.PLANK_GREATWOOD.get());
                    } else if (centre) {
                        ok = s.is(Blocks.WATER) && s.getFluidState().isSource();
                    } else {
                        ok = s.is(Blocks.GLASS);
                    }
                    if (!ok) {
                        problems.add("not reverted at " + dx + "," + dy + "," + dz + ": " + s);
                    }
                }
            }
        }
        if (VatStructure.findFit(level, o.offset(1, 0, 1)) == null) {
            problems.add("the reverted blocks do not form a fitting vat again");
        }
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(c).inflate(4.0));
        int beef = 0;
        int nutrients = 0;
        for (ItemEntity d : drops) {
            if (d.getItem().is(Items.BEEF)) {
                beef += d.getItem().getCount();
            }
            if (d.getItem().is(THItems.NUTRIENTS.get())) {
                nutrients += d.getItem().getCount();
            }
        }
        if (beef != 3 || nutrients != 2) {
            problems.add("reagents dropped: beef " + beef + ", nutrients " + nutrients + " (want 3 and 2)");
        }
        int flux = 0;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-8, -4, -8), c.offset(8, 2, 8))) {
            if (PhysicalFlux.isPhysicalFlux(level.getBlockState(p))) {
                flux++;
            }
        }
        if (flux == 0) {
            problems.add("no flux goo or gas spilled when the occupied vat broke");
        }
        // an empty vat breaks without flux
        BlockPos c2 = c.above(5);
        BlockPos o2 = c2.offset(-1, -3, -1);
        raw(helper, o2);
        VatStructure.form(level, o2);
        level.setBlock(c2, Blocks.AIR.defaultBlockState(), 3);
        if (!level.getBlockState(c2).is(TTBlocks.ALCHEMICAL_CONSTRUCT.get())) {
            problems.add("breaking the controller itself did not revert it (" + level.getBlockState(c2) + ")");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ curative

    @GameTest(template = "big", batch = BATCH)
    public static void curative_victus_alone_heals_two_hearts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 2.0F, null));
        feed(helper, c, 1, TTAspects.VICTUS, 1);
        if (be.accept(TTAspects.EXANIMIS, 1, true) != 0 || be.accept(TTAspects.MORTUUS, 1, true) != 0) {
            problems.add("a living creature accepts undead aspects");
        }
        tick(helper, c, 14);
        float hp = be.occupant(level).getHealth();
        if (hp != 6.0F) {
            problems.add("Victus alone: health " + hp + ", want 6.0 (+4 = 2 hearts)");
        }
        if (be.tankAmount(TTAspects.VICTUS) != 0) {
            problems.add("the Victus was not consumed");
        }
        if (be.progress() < 35 || be.progress() > 50) {
            problems.add("cooldown after Victus is " + be.progress() + ", want about 50 minus the ticks since");
        }
        float saved = ((net.minecraft.nbt.CompoundTag) be.occupantData()).getFloat("Health");
        if (saved != 6.0F) {
            problems.add("the healed health is not saved into the occupant data: " + saved);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void curative_victus_with_alkimia_heals_four_hearts_and_cures(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        be.setOccupant(creature(level, EntityType.COW, 1.0F, new MobEffectInstance(MobEffects.POISON, 2000)));
        feed(helper, c, 1, TTAspects.VICTUS, 1);
        be.accept(TTAspects.ALKIMIA, 1, false);
        tick(helper, c, 1);
        LivingEntity cow = be.occupant(level);
        if (cow.getHealth() != 9.0F) {
            problems.add("Victus + Alkimia: health " + cow.getHealth() + ", want 9.0 (+8 = 4 hearts)");
        }
        if (cow.hasEffect(MobEffects.POISON)) {
            problems.add("poison was not cured");
        }
        if (be.tankAmount(TTAspects.VICTUS) + be.tankAmount(TTAspects.ALKIMIA) != 0) {
            problems.add("one unit of each aspect should be consumed");
        }
        if (be.progress() < 38 || be.progress() > 40) {
            problems.add("cooldown " + be.progress() + ", want 40 (less the ticks since)");
        }
        // cure only: full health, a negative effect
        BlockPos c2 = c.above(5);
        BlockPos o2 = c2.offset(-1, -3, -1);
        raw(helper, o2);
        VatStructure.form(level, o2);
        VatBlockEntity be2 = be(helper, c2);
        be2.setOccupant(creature(level, EntityType.PIG, 10.0F, new MobEffectInstance(MobEffects.WEAKNESS, 2000)));
        feed(helper, c2, 1, TTAspects.VICTUS, 1);
        be2.accept(TTAspects.ALKIMIA, 1, false);
        tick(helper, c2, 1);
        if (be2.occupant(level).hasEffect(MobEffects.WEAKNESS) || be2.progress() < 48) {
            problems.add("cure-only step: weakness still there or cooldown " + be2.progress() + " (want 50)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void curative_undead_exanimis_and_mortuus(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        be.setOccupant(creature(level, EntityType.SKELETON, 1.0F, new MobEffectInstance(MobEffects.POISON, 2000)));
        tick(helper, c, 1);
        if (be.accept(TTAspects.VICTUS, 1, true) != 0 || be.accept(TTAspects.ALKIMIA, 1, true) != 0) {
            problems.add("an undead accepts Victus or Alkimia");
        }
        be.accept(TTAspects.EXANIMIS, 1, false);
        tick(helper, c, 1);
        LivingEntity sk = be.occupant(level);
        if (sk.getHealth() != 9.0F || sk.hasEffect(MobEffects.POISON)) {
            problems.add("Exanimis: health " + sk.getHealth() + " (want 9.0) poison " + sk.hasEffect(MobEffects.POISON));
        }
        tick(helper, c, 45);
        be.accept(TTAspects.MORTUUS, 1, false);
        tick(helper, c, 1);
        if (sk.getHealth() != 13.0F) {
            problems.add("Mortuus: health " + sk.getHealth() + ", want 13.0 (+4)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void curative_desiderium_feeds_a_player_and_is_consumed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        ServerPlayer p = player(helper, true);
        p.setPos(Vec3.atBottomCenterOf(c.above(2)));
        p.getFoodData().setFoodLevel(8);
        if (be.activate(p, true) != net.minecraft.world.InteractionResult.SUCCESS || !p.getUUID().equals(be.occupantPlayer())) {
            problems.add("an empty-handed click on the controller did not seat the player");
        }
        p.setPos(Vec3.atBottomCenterOf(c.below(2)));
        tick(helper, c, 1);
        be.accept(TTAspects.DESIDERIUM, 1, false);
        tick(helper, c, 1);
        if (p.getFoodData().getFoodLevel() != 12) {
            problems.add("Desiderium: food " + p.getFoodData().getFoodLevel() + ", want 12 (+4)");
        }
        if (be.tankAmount(TTAspects.DESIDERIUM) != 0) {
            problems.add("the Desiderium was not consumed (decision J2)");
        }
        if (be.progress() < 48) {
            problems.add("cooldown " + be.progress() + ", want 50");
        }
        tick(helper, c, 60);
        if (p.getFoodData().getFoodLevel() != 12) {
            problems.add("the vat kept feeding without essentia: " + p.getFoodData().getFoodLevel());
        }
        // a full player is not offered Desiderium
        p.getFoodData().setFoodLevel(20);
        tick(helper, c, 6);
        if (be.accept(TTAspects.DESIDERIUM, 1, true) != 0) {
            problems.add("a full player is still asked for Desiderium");
        }
        if (be.activate(p, true) != net.minecraft.world.InteractionResult.SUCCESS || be.occupantPlayer() != null) {
            problems.add("clicking again as the occupant did not let the player out");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void occupant_fire_is_put_out_and_air_refilled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        CompoundTag t = creature(level, EntityType.COW, 10.0F, null);
        t.putShort("Fire", (short) 200);
        be.setOccupant(t);
        tick(helper, c, 1);
        if (be.occupant(level).isOnFire()) {
            problems.add("the occupant still burns in the vat");
        }
        LivingEntity cow = (LivingEntity) EntityType.COW.create(level);
        cow.setAirSupply(0);
        VatInteriorBlock.refillAir(cow);
        if (cow.getAirSupply() != cow.getMaxAirSupply()) {
            problems.add("air not refilled in the interior: " + cow.getAirSupply());
        }
        if (!level.getFluidState(c.below(2)).isSource() || !level.getFluidState(c.below(1)).isSource()) {
            problems.add("the interior cells do not report a water source");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ incarnation

    private static BlockPos startIncarnation(GameTestHelper helper, ItemStack sample) {
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        be.inventory().setItem(0, sample);
        be.inventory().setItem(1, new ItemStack(THItems.NUTRIENTS.get(), 2));
        tick(helper, c, 1);
        return c;
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 400)
    public static void incarnation_from_raw_beef(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = startIncarnation(helper, new ItemStack(Items.BEEF, 2));
        VatBlockEntity be = be(helper, c);
        if (be.mode() != VatBlockEntity.MODE_INCARNATION) {
            problems.add("mode " + be.mode() + " after the sample and nutrients went in, want 1");
        }
        tick(helper, c, 1);
        if (be.accept(TTAspects.IGNIS, 1, true) != 0 || be.accept(TTAspects.VICTUS, 9, true) != 4) {
            problems.add("raw beef should demand exactly 4 Victus");
        }
        // the essentia arrives through an inlet, as a pipe pushes it
        IEssentiaConduit inlet = level.getCapability(EssentiaCapabilities.CONDUIT, VatStructure.inlets(c)[0], Direction.DOWN);
        int pushed = inlet == null ? -1 : inlet.insert(holder(level, TTAspects.VICTUS), 3, Direction.DOWN, false);
        if (pushed != 3 || inlet.pull(Direction.DOWN).strength() != 128) {
            problems.add("inlet took " + pushed + " of 3 Victus or does not pull 128");
        }
        tick(helper, c, 45);
        if (be.hasOccupant()) {
            problems.add("cloned with 3 of 4 Victus");
        }
        be.accept(TTAspects.VICTUS, 1, false);
        tick(helper, c, 2);
        if (!be.hasOccupant() || !"minecraft:cow".equals(be.occupantData().getString("id"))) {
            problems.add("no cow after 4 Victus from raw beef: " + be.occupantData());
        }
        if (be.progress() < 790 || be.progress() > 800 || be.mode() != VatBlockEntity.MODE_INCARNATION) {
            problems.add("fade-in progress " + be.progress() + " mode " + be.mode() + " (want ~800, mode 1)");
        }
        if (be.inventory().getItem(0).getCount() != 1 || be.inventory().getItem(1).getCount() != 1) {
            problems.add("one beef and one nutrients should be used: " + be.inventory().getItem(0) + ", " + be.inventory().getItem(1));
        }
        if (be.tankAmount(TTAspects.VICTUS) != 0) {
            problems.add("the tank is not cleared");
        }
        tick(helper, c, 805);
        if (be.mode() != VatBlockEntity.MODE_CURATIVE || !be.hasOccupant()) {
            problems.add("after the fade the vat is in mode " + be.mode() + " (want 0 with the cow)");
        }
        // pork and chicken
        for (var pair : List.of(java.util.Map.entry(Items.PORKCHOP, "minecraft:pig"), java.util.Map.entry(Items.CHICKEN, "minecraft:chicken"))) {
            BlockPos c2 = c.above(pair.getKey() == Items.PORKCHOP ? 5 : 10);
            BlockPos o2 = c2.offset(-1, -3, -1);
            raw(helper, o2);
            VatStructure.form(level, o2);
            VatBlockEntity b2 = be(helper, c2);
            b2.inventory().setItem(0, new ItemStack(pair.getKey()));
            b2.inventory().setItem(1, new ItemStack(THItems.NUTRIENTS.get()));
            tick(helper, c2, 2);
            b2.accept(TTAspects.VICTUS, 4, false);
            tick(helper, c2, 45);
            if (!pair.getValue().equals(b2.hasOccupant() ? b2.occupantData().getString("id") : "")) {
                problems.add(pair.getKey() + " did not become " + pair.getValue());
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 400)
    public static void incarnation_from_a_sample_demands_the_infusion_costs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        CompoundTag data = creature(level, EntityType.PIG, 10.0F, null);
        data.putString("th_name", "Test pig");
        ListTag costs = new ListTag();
        CompoundTag cost = new CompoundTag();
        cost.putString("aspect", "thaumaturge:ignis");
        cost.putInt("amount", 3);
        costs.add(cost);
        data.put("th_costs", costs);
        data.putUUID("Owner", java.util.UUID.randomUUID());
        ItemStack sample = new ItemStack(Items.PAPER);
        sample.set(THDataComponents.CRITTER.get(), CustomData.of(data));
        BlockPos c = startIncarnation(helper, sample);
        VatBlockEntity be = be(helper, c);
        tick(helper, c, 1);
        if (be.accept(TTAspects.VICTUS, 9, true) != 4 || be.accept(TTAspects.IGNIS, 9, true) != 3 || be.accept(TTAspects.AQUA, 1, true) != 0) {
            problems.add("a sample with costs should demand Victus 4 and Ignis 3 and nothing else");
        }
        be.accept(TTAspects.VICTUS, 4, false);
        be.accept(TTAspects.IGNIS, 2, false);
        tick(helper, c, 50);
        if (be.hasOccupant()) {
            problems.add("cloned with the Ignis cost unpaid (2 of 3)");
        }
        be.accept(TTAspects.IGNIS, 1, false);
        tick(helper, c, 2);
        if (!be.hasOccupant() || !"minecraft:pig".equals(be.occupantData().getString("id"))) {
            problems.add("no pig from the sample once all costs were paid: " + be.occupantData());
        } else {
            if (be.occupantData().hasUUID("Owner") || be.occupantData().contains("th_costs")) {
                problems.add("the clone kept its owner or the cost list");
            }
        }
        if (!be.inventory().getItem(0).isEmpty() || be.inventory().getItem(1).getCount() != 1) {
            problems.add("sample or nutrients not consumed correctly");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ inventory, jars, persistence

    @GameTest(template = "big", batch = BATCH)
    public static void inlet_item_proxy_is_insert_only(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, VatStructure.inlets(c)[1], Direction.DOWN);
        if (h == null) {
            problems.add("no item handler on an inlet");
            TestSupport.done(helper, problems);
            return;
        }
        if (!h.insertItem(0, new ItemStack(Items.STONE), false).is(Items.STONE)) {
            problems.add("stone was accepted as a sample");
        }
        if (!h.insertItem(1, new ItemStack(Items.BEEF), false).is(Items.BEEF)) {
            problems.add("beef was accepted in the nutrient slot");
        }
        if (!h.insertItem(0, new ItemStack(Items.BEEF, 2), false).isEmpty() || !h.insertItem(1, new ItemStack(THItems.NUTRIENTS.get()), false).isEmpty()) {
            problems.add("beef or nutrients refused in its own slot");
        }
        if (!h.extractItem(0, 1, false).isEmpty() || be(helper, c).inventory().getItem(0).getCount() != 2) {
            problems.add("a hopper could extract from the vat");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void jar_logic_loads_and_takes_out_a_creature(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        ServerPlayer p = player(helper, true);
        ItemStack jar = new ItemStack(Items.GLASS_BOTTLE);
        jar.set(THDataComponents.CRITTER.get(), CustomData.of(creature(level, EntityType.PIG, 7.0F, null)));
        p.setItemInHand(InteractionHand.MAIN_HAND, jar);
        if (!be.useJar(p, InteractionHand.MAIN_HAND, jar) || !be.hasOccupant() || be.occupant(level).getHealth() != 7.0F) {
            problems.add("a full jar did not load its creature");
        }
        if (p.getMainHandItem().has(THDataComponents.CRITTER.get())) {
            problems.add("the jar still holds the creature after loading");
        }
        ItemStack empty = p.getMainHandItem();
        if (!be.useJar(p, InteractionHand.MAIN_HAND, empty) || be.hasOccupant()) {
            problems.add("an empty jar did not take the creature out");
        }
        CustomData taken = p.getMainHandItem().get(THDataComponents.CRITTER.get());
        if (taken == null || !"minecraft:pig".equals(taken.copyTag().getString("id")) || !taken.copyTag().contains("th_name")) {
            problems.add("the jar did not receive the creature data with a name");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void vat_state_survives_save_and_load(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = startIncarnation(helper, new ItemStack(Items.BEEF, 2));
        VatBlockEntity be = be(helper, c);
        tick(helper, c, 1);
        be.accept(TTAspects.VICTUS, 3, false);
        be.setOccupant(creature(level, EntityType.COW, 4.0F, new MobEffectInstance(MobEffects.POISON, 500)));
        CompoundTag saved = be.saveWithoutMetadata(level.registryAccess());
        VatBlockEntity copy = new VatBlockEntity(c, level.getBlockState(c));
        copy.loadWithComponents(saved, level.registryAccess());
        if (copy.mode() != be.mode() || copy.progress() != be.progress()) {
            problems.add("mode/progress: " + copy.mode() + "/" + copy.progress() + " vs " + be.mode() + "/" + be.progress());
        }
        if (copy.tankAmount(TTAspects.VICTUS) != 3) {
            problems.add("tank lost: " + copy.tankAmount(TTAspects.VICTUS));
        }
        if (copy.inventory().getItem(0).getCount() != 2 || copy.inventory().getItem(1).getCount() != 2) {
            problems.add("inventory lost");
        }
        if (!copy.hasOccupant() || level.getBlockEntity(c) == null) {
            problems.add("occupant lost");
        } else {
            copy.setLevel(level);
            LivingEntity cow = copy.occupant(level);
            if (cow == null || cow.getHealth() != 4.0F || !cow.hasEffect(MobEffects.POISON)) {
                problems.add("the occupant rebuilt from the saved data differs: " + cow);
            }
        }
        // the sync tag is the same data
        if (!be.getUpdateTag(level.registryAccess()).equals(saved)) {
            problems.add("the update tag differs from the saved data");
        }
        TestSupport.done(helper, problems);
    }
}
