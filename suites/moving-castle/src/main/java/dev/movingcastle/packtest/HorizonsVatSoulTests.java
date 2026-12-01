package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import dev.movingcastle.thaumichorizons.ThaumicHorizonsApi;
import dev.movingcastle.thaumichorizons.registry.THBlocks;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THItems;
import dev.movingcastle.thaumichorizons.soul.SoulBinding;
import dev.movingcastle.thaumichorizons.soul.Souls;
import dev.movingcastle.thaumichorizons.vat.CreatureInfusionRecipe;
import dev.movingcastle.thaumichorizons.vat.VatBlockEntity;
import dev.movingcastle.thaumichorizons.vat.VatRitual;
import dev.movingcastle.thaumichorizons.vat.VatStructure;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H2-3: vat modes 3 (effigy revival) and 4 (standing by), the Soul Beacon seam into the vat, and the Concilium API. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsVatSoulTests {
    private static final String BATCH = "horizons_h2_vatsouls";

    private HorizonsVatSoulTests() {
    }

    private static BlockPos formed(GameTestHelper helper) {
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
        return o.offset(1, 3, 1);
    }

    private static VatBlockEntity be(GameTestHelper helper, BlockPos c) {
        return (VatBlockEntity) helper.getLevel().getBlockEntity(c);
    }

    private static void tick(GameTestHelper helper, BlockPos c, int n) {
        for (int i = 0; i < n; i++) {
            VatBlockEntity.serverTick(helper.getLevel(), c, helper.getLevel().getBlockState(c), be(helper, c));
        }
    }

    private static ItemStack effigy() {
        return new ItemStack(THItems.CORPSE_EFFIGY.get());
    }

    /** An effigy in the sample slot starts mode 3 with no nutrients; 80 ticks and 16 Victus later it is mode 4 and the effigy is gone. */
    @GameTest(template = "big", batch = BATCH)
    public static void effigy_revival(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        be.inventory().setItem(0, effigy());
        tick(helper, c, 1);
        if (be.mode() != VatBlockEntity.MODE_REVIVAL) {
            problems.add("mode after the effigy went in: " + be.mode());
        }
        be.accept(TTAspects.VICTUS, 15, false);
        tick(helper, c, 100);
        if (be.mode() != VatBlockEntity.MODE_REVIVAL) {
            problems.add("revived with 15 Victus (mode " + be.mode() + ")");
        }
        int taken = be.accept(TTAspects.VICTUS, 5, false);
        if (taken != 1) {
            problems.add("the vat took " + taken + " of 5 more Victus (wanted exactly 1)");
        }
        tick(helper, c, 1);
        if (be.mode() != VatBlockEntity.MODE_STANDBY || !be.inventory().getItem(0).isEmpty()) {
            problems.add("not standing by with the effigy used up: mode " + be.mode() + ", sample " + be.inventory().getItem(0));
        }
        if (be.selfInfusionHealth() != 20.0F || be.tankAmount(TTAspects.VICTUS) != 0 || !be.ready()) {
            problems.add("standby state: health " + be.selfInfusionHealth() + ", tank " + be.tankAmount(TTAspects.VICTUS) + ", ready " + be.ready());
        }
        TestSupport.done(helper, problems);
    }

    /** Revival needs 80 ticks even with the essentia ready, and taking the effigy out aborts it. */
    @GameTest(template = "big", batch = BATCH)
    public static void effigy_revival_waits_and_aborts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        be.inventory().setItem(0, effigy());
        tick(helper, c, 1);
        be.accept(TTAspects.VICTUS, 16, false);
        tick(helper, c, 70);
        if (be.mode() != VatBlockEntity.MODE_REVIVAL) {
            problems.add("revived after only 71 ticks");
        }
        be.inventory().setItem(0, ItemStack.EMPTY);
        tick(helper, c, 1);
        if (be.mode() != VatBlockEntity.MODE_CURATIVE || be.tankAmount(TTAspects.VICTUS) != 0) {
            problems.add("not aborted: mode " + be.mode() + ", tank " + be.tankAmount(TTAspects.VICTUS));
        }
        TestSupport.done(helper, problems);
    }

    /** Mode 4 enters, stays through ticks, saves and loads, and leaves by a soul jar (villager, empty jar back) or by breaking. */
    @GameTest(template = "big", batch = BATCH)
    public static void standby_enters_and_leaves(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        be.enterStandby();
        tick(helper, c, 50);
        if (be.mode() != VatBlockEntity.MODE_STANDBY) {
            problems.add("standby did not hold: " + be.mode());
        }
        VatBlockEntity copy = new VatBlockEntity(c, level.getBlockState(c));
        copy.loadWithComponents(be.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        if (copy.mode() != VatBlockEntity.MODE_STANDBY || copy.selfInfusionHealth() != 20.0F || copy.selfInfusions().length != 12) {
            problems.add("standby did not save and load");
        }
        // a bare soul (Lost Soul) makes a farmer
        ServerPlayer p = TestSupport.player(helper, "vs1");
        ItemStack jar = Souls.soulJar(null);
        p.setItemInHand(InteractionHand.MAIN_HAND, jar);
        if (!be.useJar(p, InteractionHand.MAIN_HAND, jar)) {
            problems.add("the bare soul jar was refused");
        }
        if (be.mode() != VatBlockEntity.MODE_CURATIVE || !(be.occupant(level) instanceof Villager v)
                || v.getVillagerData().getProfession() != VillagerProfession.FARMER) {
            problems.add("no farmer in the vat after a bare soul: " + be.occupant(level));
        }
        ItemStack back = p.getMainHandItem();
        if (!back.is(THItems.SOUL_JAR.get()) || back.has(THDataComponents.CRITTER.get())) {
            problems.add("the jar did not come back empty: " + back);
        }
        // a forged soul keeps its profession
        be.enterStandby();
        be.useJar(p, InteractionHand.MAIN_HAND, back);   // an empty jar on a standing-by vat does nothing
        if (be.mode() != VatBlockEntity.MODE_STANDBY) {
            problems.add("an empty jar left standby");
        }
        ItemStack librarian = Souls.soulJar(ResourceLocation.withDefaultNamespace("librarian"));
        p.setItemInHand(InteractionHand.MAIN_HAND, librarian);
        be.useJar(p, InteractionHand.MAIN_HAND, librarian);
        if (!(be.occupant(level) instanceof Villager lib) || lib.getVillagerData().getProfession() != VillagerProfession.LIBRARIAN) {
            problems.add("the librarian soul did not make a librarian");
        }
        // a stored self-infusion refuses a villager soul (original bug fixed: slot 0, not 1)
        be.enterStandby();
        be.addSelfInfusion(3);
        ItemStack again = Souls.soulJar(null);
        p.setItemInHand(InteractionHand.MAIN_HAND, again);
        if (be.useJar(p, InteractionHand.MAIN_HAND, again) || be.mode() != VatBlockEntity.MODE_STANDBY) {
            problems.add("a soul went into an infused body");
        }
        // breaking the vat leaves standby cleanly
        be.killSubject(level);
        if (be.mode() != VatBlockEntity.MODE_CURATIVE || be.selfInfusions()[0] != 0) {
            problems.add("killSubject did not leave standby");
        }
        TestSupport.done(helper, problems);
    }

    /** A Soul Beacon on the vat: the dying player's death is cancelled, they land in the vat as occupant, the vat returns to mode 0. */
    @GameTest(template = "big", batch = BATCH)
    public static void beacon_reincarnates_into_the_vat(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos c = formed(helper);
        VatBlockEntity be = be(helper, c);
        BlockPos beacon = c.above();
        level.setBlock(beacon, THBlocks.SOUL_BEACON.get().defaultBlockState(), 3);
        ServerPlayer player = TestSupport.player(helper, "vs2");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        SoulBinding.set(player, GlobalPos.of(level.dimension(), beacon));
        List<int[]> seen = new ArrayList<>();
        java.util.function.BiConsumer<ServerPlayer, int[]> hook = (pl, ids) -> seen.add(ids);
        VatBlockEntity.SELF_INFUSION_HOOKS.add(hook);
        try {
            // not standing by: the death goes ahead
            var first = new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(player, level.damageSources().genericKill());
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(first);
            if (first.isCanceled()) {
                problems.add("the death was cancelled with the vat idle");
            }
            be.enterStandby();
            be.addSelfInfusion(7);
            var event = new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(player, level.damageSources().genericKill());
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
            if (!event.isCanceled()) {
                problems.add("the death was not cancelled");
            }
            if (be.mode() != VatBlockEntity.MODE_CURATIVE || !player.getUUID().equals(be.occupantPlayer())) {
                problems.add("the player is not the vat's occupant: mode " + be.mode() + ", occupant " + be.occupantPlayer());
            }
            Vec3 landing = be.landing();
            // the FakePlayer's connection cannot move it (teleportTo is a no-op there), so the landing point is checked, not the position
            if (landing.distanceToSqr(Vec3.atBottomCenterOf(c).add(0.0, -1.5, 0.0)) > 0.001) {
                problems.add("the vat's landing point is " + landing);
            }
            if (player.getHealth() < player.getMaxHealth() - 0.01F) {
                problems.add("health " + player.getHealth());
            }
            if (seen.size() != 1 || seen.get(0)[0] != 7) {
                problems.add("the self-infusion hook got " + seen.size() + " calls");
            }
            if (be.selfInfusions()[0] != 0 || be.ready()) {
                problems.add("the vat still holds the infusions or stands by");
            }
        } finally {
            VatBlockEntity.SELF_INFUSION_HOOKS.remove(hook);
        }
        TestSupport.done(helper, problems);
    }

    /** The Concilium API: bans (type, predicate) reach the vat's target rule; a code-registered recipe is found like a datapack one. */
    @GameTest(template = "empty", batch = BATCH)
    public static void api_ban_and_recipe(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        LivingEntity cow = (LivingEntity) EntityType.COW.create(level);
        LivingEntity pig = (LivingEntity) EntityType.PIG.create(level);
        if (!VatBlockEntity.validTarget(cow)) {
            problems.add("a cow is not a valid target to begin with");
        }
        ThaumicHorizonsApi.banEntityType(EntityType.COW);
        java.util.function.Predicate<LivingEntity> pred = e -> e.getType() == EntityType.PIG;
        ThaumicHorizonsApi.banPredicate(pred);
        if (VatBlockEntity.validTarget(cow) || VatBlockEntity.validTarget(pig)) {
            problems.add("a banned type or predicate was still a target");
        }
        ThaumicHorizonsApi.unbanEntityType(EntityType.COW);
        ThaumicHorizonsApi.unbanPredicate(pred);
        if (!VatBlockEntity.validTarget(cow) || !VatBlockEntity.validTarget(pig)) {
            problems.add("unbanning did not restore the targets");
        }
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("packtest", "api_recipe");
        CreatureInfusionRecipe recipe = new CreatureInfusionRecipe(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "claws"),
                List.of(Ingredient.of(Items.DIAMOND)), List.of(new CreatureInfusionRecipe.AspectAmount(
                        ResourceLocation.fromNamespaceAndPath("thaumaturge", "victus"), 4)), 3, Optional.empty());
        ThaumicHorizonsApi.registerCreatureInfusion(id, recipe);
        try {
            if (ThaumicHorizonsApi.allInfusions(level).stream().noneMatch(h -> h.id().equals(id))) {
                problems.add("the code recipe is not in allInfusions");
            }
            if (new VatRitual(id).recipe(level) != recipe) {
                problems.add("a ritual cannot find the code recipe by id");
            }
        } finally {
            ThaumicHorizonsApi.unregisterCreatureInfusion(id);
        }
        if (ThaumicHorizonsApi.allInfusions(level).stream().anyMatch(h -> h.id().equals(id))) {
            problems.add("the recipe stayed after unregistering");
        }
        TestSupport.done(helper, problems);
    }
}
