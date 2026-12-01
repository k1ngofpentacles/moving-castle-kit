package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.research.scan.ScanTarget;
import com.leclowndu93150.thaumaturge.api.research.scan.ScanningManager;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.ThaumicHorizons;
import dev.movingcastle.thaumichorizons.boat.ArcaneBoatItem;
import dev.movingcastle.thaumichorizons.boat.GreatwoodBoat;
import dev.movingcastle.thaumichorizons.boat.ThaumiumBoat;
import dev.movingcastle.thaumichorizons.lens.EvanescentBlock;
import dev.movingcastle.thaumichorizons.lens.LensCaseMenu;
import dev.movingcastle.thaumichorizons.lens.LensCases;
import dev.movingcastle.thaumichorizons.lens.LensEvents;
import dev.movingcastle.thaumichorizons.lens.LensManager;
import dev.movingcastle.thaumichorizons.lens.LensScan;
import dev.movingcastle.thaumichorizons.lens.LensType;
import dev.movingcastle.thaumichorizons.registry.THLens;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

/** Thaumic Horizons H5 cycle 2: lens storage and swap, the night-vision rules, the Scholar's scan, the Lens Case, the Evanescent block, the boats. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsLensTests {
    private static final String BATCH = "horizons_h5_lenses";

    private HorizonsLensTests() {
    }

    private static ServerPlayer player(GameTestHelper helper, String prefix) {
        ServerPlayer player = TestSupport.player(helper, prefix);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        return player;
    }

    private static ItemStack goggles(ServerPlayer player) {
        ItemStack goggles = new ItemStack(TTItems.GOGGLES_REVEALING.get());
        player.setItemSlot(EquipmentSlot.HEAD, goggles);
        return goggles;
    }

    private static ItemStack lens(LensType type) {
        return new ItemStack(type.item());
    }

    private static ItemStack caseWith(LensType... types) {
        ItemStack lensCase = new ItemStack(THLens.LENS_CASE.get());
        NonNullList<ItemStack> slots = NonNullList.withSize(LensCases.SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < types.length; i++) {
            slots.set(i, lens(types[i]));
        }
        LensCases.write(lensCase, slots);
        return lensCase;
    }

    private static int lensCount(ServerPlayer player, LensType type) {
        int n = 0;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(type.item())) {
                n += s.getCount();
            } else if (s.getItem() instanceof dev.movingcastle.thaumichorizons.lens.LensCaseItem) {
                for (ItemStack c : LensCases.read(s)) {
                    if (c.is(type.item())) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    /** Swapping: a lens leaves its slot for the goggles, the old lens goes into a case, remove returns it, one of each kind; goggles keep other components. */
    @GameTest(template = "empty", batch = BATCH)
    public static void lens_storage_and_swap(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "h52a");
        ItemStack goggles = goggles(player);
        goggles.setDamageValue(7);
        ItemStack loose = lens(LensType.ILLUMINE);
        loose.setCount(3);
        player.getInventory().items.set(0, loose);
        player.getInventory().items.set(1, caseWith(LensType.KIRLIAN, LensType.ECHO));
        if (LensManager.available(player).size() != 3) {
            problems.add("expected 3 lenses reachable, got " + LensManager.available(player));
        }
        if (!LensManager.change(player, "illumine") || LensManager.lensOf(goggles) != LensType.ILLUMINE) {
            problems.add("illumine did not go into the goggles");
        }
        if (loose.getCount() != 2) {
            problems.add("one loose lens should have been taken, stack is " + loose.getCount());
        }
        if (!LensManager.change(player, "kirlian") || LensManager.lensOf(goggles) != LensType.KIRLIAN) {
            problems.add("kirlian did not replace illumine");
        }
        if (lensCount(player, LensType.ILLUMINE) != 3) {
            problems.add("illumine count after the swap: " + lensCount(player, LensType.ILLUMINE) + ", expected 3 (the worn one went back)");
        }
        if (LensManager.change(player, "kirlian")) {
            problems.add("choosing the worn lens should do nothing");
        }
        if (LensManager.change(player, "bogus") || LensManager.change(player, "scholar")) {
            problems.add("an unknown or missing lens was accepted");
        }
        if (!LensManager.change(player, LensManager.REMOVE) || LensManager.lensOf(goggles) != null) {
            problems.add("remove did not clear the lens");
        }
        if (lensCount(player, LensType.KIRLIAN) != 1) {
            problems.add("the removed kirlian lens was lost");
        }
        if (goggles.getDamageValue() != 7) {
            problems.add("the goggles lost another component");
        }
        TestSupport.done(helper, problems);
    }

    /** A lens in a Lens Case on the belt (Curios) is on the wheel and swaps like any other. */
    @GameTest(template = "empty", batch = BATCH)
    public static void lens_case_on_the_belt_is_used(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "h52b");
        ItemStack goggles = goggles(player);
        boolean placed = CuriosApi.getCuriosInventory(player).map(inv -> inv.getStacksHandler("belt").map(h -> {
            h.getStacks().setStackInSlot(0, caseWith(LensType.SCHOLAR));
            return true;
        }).orElse(false)).orElse(false);
        if (!placed) {
            problems.add("could not put a case in the belt slot");
        } else {
            if (!LensManager.available(player).contains(LensType.SCHOLAR)) {
                problems.add("the belt case's lens is not offered");
            }
            if (!LensManager.change(player, "scholar") || LensManager.lensOf(goggles) != LensType.SCHOLAR) {
                problems.add("belt lens did not reach the goggles");
            }
            ItemStack beltCase = CuriosApi.getCuriosInventory(player).get().getStacksHandler("belt").get().getStacks().getStackInSlot(0);
            if (!LensCases.read(beltCase).get(0).isEmpty()) {
                problems.add("the lens is still in the belt case");
            }
            LensManager.change(player, LensManager.REMOVE);
            if (!LensCases.read(beltCase).get(0).is(LensType.SCHOLAR.item())) {
                problems.add("the removed lens did not return to the belt case");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** With goggles in a Curios slot instead of the head the lens still works; without goggles nothing happens. */
    @GameTest(template = "empty", batch = BATCH)
    public static void goggles_in_curios_and_without_goggles(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "h52c");
        player.getInventory().items.set(0, lens(LensType.ECHO));
        if (LensManager.change(player, "echo")) {
            problems.add("a lens was socketed with no goggles");
        }
        ItemStack goggles = new ItemStack(TTItems.GOGGLES_REVEALING.get());
        boolean placed = CuriosApi.getCuriosInventory(player).map(inv -> inv.getCurios().values().stream().anyMatch(h -> {
            for (int i = 0; i < h.getStacks().getSlots(); i++) {
                if (h.getStacks().isItemValid(i, goggles)) {
                    h.getStacks().setStackInSlot(i, goggles);
                    return true;
                }
            }
            return false;
        })).orElse(false);
        if (placed) {
            if (!LensManager.change(player, "echo") || LensManager.current(player) != LensType.ECHO) {
                problems.add("curio goggles did not take the lens");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Night vision: Illumine gives a hidden, marked effect out of water; Echo does not; a real potion is never removed or shortened. */
    @GameTest(template = "empty", batch = BATCH)
    public static void night_vision_rules(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "h52d");
        ItemStack goggles = goggles(player);
        if (!LensEvents.wanted(LensType.ECHO, true) || LensEvents.wanted(LensType.ECHO, false) || LensEvents.wanted(LensType.ILLUMINE, true)
                || !LensEvents.wanted(LensType.ILLUMINE, false) || LensEvents.wanted(LensType.KIRLIAN, false)) {
            problems.add("the water rule is wrong");
        }
        LensManager.setLens(goggles, LensType.ILLUMINE);
        LensEvents.refresh(player);
        MobEffectInstance ours = player.getEffect(MobEffects.NIGHT_VISION);
        if (ours == null || !ours.isAmbient() || ours.isVisible() || ours.showIcon() || ours.getDuration() < 240) {
            problems.add("illumine gave no hidden night vision: " + ours);
        }
        if (!player.getData(THLens.NV_OURS)) {
            problems.add("our effect is not marked");
        }
        LensManager.setLens(goggles, LensType.ECHO);
        LensEvents.refresh(player);
        if (player.hasEffect(MobEffects.NIGHT_VISION) || player.getData(THLens.NV_OURS)) {
            problems.add("our night vision stayed after switching to echo out of water");
        }
        // a real potion survives every refresh, with either lens
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 6000));
        LensEvents.refresh(player);
        LensManager.setLens(goggles, LensType.ILLUMINE);
        LensEvents.refresh(player);
        LensManager.setLens(goggles, LensType.ECHO);
        LensEvents.refresh(player);
        MobEffectInstance real = player.getEffect(MobEffects.NIGHT_VISION);
        if (real == null || real.getDuration() < 5000 || !real.isVisible()) {
            problems.add("the real potion was removed or shortened: " + real);
        }
        // a real potion drunk while ours is running replaces it and is then left alone
        player.removeEffect(MobEffects.NIGHT_VISION);
        LensManager.setLens(goggles, LensType.ILLUMINE);
        LensEvents.refresh(player);
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 6000));
        LensEvents.refresh(player);
        LensManager.setLens(goggles, null);
        LensEvents.refresh(player);
        real = player.getEffect(MobEffects.NIGHT_VISION);
        if (real == null || real.getDuration() < 5000) {
            problems.add("a potion drunk over our effect was removed when the lens left: " + real);
        }
        // no goggles: ours goes
        player.removeEffect(MobEffects.NIGHT_VISION);
        LensManager.setLens(goggles, LensType.ILLUMINE);
        LensEvents.refresh(player);
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        LensEvents.refresh(player);
        if (player.hasEffect(MobEffects.NIGHT_VISION)) {
            problems.add("night vision stayed after the goggles came off");
        }
        TestSupport.done(helper, problems);
    }

    /** The Scholar's scan request grants the scan on the server and is refused without the lens or out of reach. */
    @GameTest(template = "empty", batch = BATCH)
    public static void scholar_scan_payload_grants_the_scan(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "h52e");
        TestSupport.grantAspects(player, 10);
        ItemStack goggles = goggles(player);
        BlockPos pos = helper.absolutePos(new BlockPos(2, 1, 4));
        helper.setBlock(new BlockPos(2, 1, 4), Blocks.CRAFTING_TABLE);
        ScanTarget target = ScanTarget.block(pos);
        if (!ScanningManager.isStillScannable(player, target)) {
            problems.add("setup: the block is not scannable");
        }
        if (LensScan.scan(player, LensScan.BLOCK, pos, 0)) {
            problems.add("a scan ran without the Scholar's lens");
        }
        LensManager.setLens(goggles, LensType.SCHOLAR);
        if (LensScan.scan(player, LensScan.BLOCK, pos.offset(0, 0, 40), 0)) {
            problems.add("a scan ran out of reach");
        }
        if (!LensScan.scan(player, LensScan.BLOCK, pos, 0)) {
            problems.add("the scan was refused");
        }
        if (ScanningManager.isStillScannable(player, target)) {
            problems.add("the block is still scannable: the scan was not granted");
        }
        TestSupport.done(helper, problems);
    }

    /** The case's menu takes lenses only, one a slot, writes only its own component and keeps other components. */
    @GameTest(template = "empty", batch = BATCH)
    public static void lens_case_menu_storage(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "h52f");
        ItemStack lensCase = new ItemStack(THLens.LENS_CASE.get());
        lensCase.setDamageValue(0);
        lensCase.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"));
        player.setItemInHand(InteractionHand.MAIN_HAND, lensCase);
        LensCaseMenu menu = new LensCaseMenu(1, player.getInventory(), InteractionHand.MAIN_HAND);
        if (menu.getSlot(0).mayPlace(new ItemStack(Items.STONE)) || !menu.getSlot(0).mayPlace(lens(LensType.KIRLIAN))) {
            problems.add("slot filter is wrong");
        }
        if (menu.getSlot(0).getMaxStackSize() != 1) {
            problems.add("a slot takes more than one lens");
        }
        menu.lenses().setItem(3, lens(LensType.EVANESCENT));
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!LensCases.read(held).get(3).is(LensType.EVANESCENT.item())) {
            problems.add("the lens was not written to the case");
        }
        if (!held.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) {
            problems.add("the case lost its name");
        }
        int lockedClicks = menu.slots.size();
        if (lockedClicks != LensCases.SLOTS + 36) {
            problems.add("slot count " + lockedClicks);
        }
        TestSupport.done(helper, problems);
    }

    /** The Evanescent block hides a real block: digging goes by the real block's hardness, and its shape is a full cube. */
    @GameTest(template = "empty", batch = BATCH)
    public static void evanescent_answers_with_the_real_blocks_hardness(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = player(helper, "h52g");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockState real = Blocks.STONE.defaultBlockState();
        BlockState ev = THLens.EVANESCENT.get().defaultBlockState();
        float plain = ev.getDestroyProgress(player, helper.getLevel(), pos);
        EvanescentBlock.REAL.put(pos.asLong(), real);
        float hidden = ev.getDestroyProgress(player, helper.getLevel(), pos);
        EvanescentBlock.REAL.remove(pos.asLong());
        if (plain != 0.0F) {
            problems.add("an unmapped evanescent cell can be dug: " + plain);
        }
        if (Math.abs(hidden - real.getDestroyProgress(player, helper.getLevel(), pos)) > 1e-6 || hidden <= 0.0F) {
            problems.add("dig progress does not follow the real block: " + hidden);
        }
        if (!ev.isCollisionShapeFullBlock(helper.getLevel(), pos) || ev.hasBlockEntity()) {
            problems.add("shape or light properties wrong");
        }
        TestSupport.done(helper, problems);
    }

    /** Boats: speeds, lava for the Thaumium boat only, the unburnable drop, the rider's protection and the dispenser registrations. */
    @GameTest(template = "empty", batch = BATCH)
    public static void boats_speed_lava_and_riders(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        GreatwoodBoat greatwood = THLens.GREATWOOD_BOAT.get().create(level);
        ThaumiumBoat thaumium = THLens.THAUMIUM_BOAT.get().create(level);
        if (Math.abs(greatwood.speedFactor() - 0.45 / 0.35) > 1e-9 || Math.abs(thaumium.speedFactor() - 0.50 / 0.35) > 1e-9) {
            problems.add("speed factors " + greatwood.speedFactor() + " / " + thaumium.speedFactor());
        }
        var lava = Fluids.LAVA.defaultFluidState();
        var water = Fluids.WATER.defaultFluidState();
        if (greatwood.canBoatInFluid(lava) || !greatwood.canBoatInFluid(water)) {
            problems.add("greatwood boat fluid rule");
        }
        if (!thaumium.canBoatInFluid(lava) || !thaumium.canBoatInFluid(water)) {
            problems.add("thaumium boat fluid rule");
        }
        if (!thaumium.getType().fireImmune() || greatwood.getType().fireImmune()) {
            problems.add("fire immunity");
        }
        if (greatwood.getDropItem() != THLens.GREATWOOD_BOAT_ITEM.get() || thaumium.getDropItem() != THLens.THAUMIUM_BOAT_ITEM.get()) {
            problems.add("drop items");
        }
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1.0, 2.5));
        thaumium.setPos(at.x, at.y, at.z);
        level.addFreshEntity(thaumium);
        var drop = thaumium.spawnAtLocation(new ItemStack(Items.STICK), 0.0F);
        if (drop == null || !drop.isInvulnerable()) {
            problems.add("the thaumium drop can burn");
        }
        var drop2 = greatwood.spawnAtLocation(new ItemStack(Items.STICK), 0.0F);
        if (drop2 != null && drop2.isInvulnerable()) {
            problems.add("the greatwood drop is invulnerable");
        }
        Mob rider = helper.spawnWithNoFreeWill(EntityType.COW, 2.5F, 1.0F, 2.5F);
        rider.startRiding(thaumium, true);
        rider.setRemainingFireTicks(100);
        for (int i = 0; i < 6; i++) {
            thaumium.tick();
        }
        if (rider.isOnFire()) {
            problems.add("the rider is still on fire");
        }
        if (!rider.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            problems.add("the rider has no fire resistance");
        }
        if (!(DispenserBlock.DISPENSER_REGISTRY.get(THLens.GREATWOOD_BOAT_ITEM.get()) instanceof ArcaneBoatItem.Dispense)
                || !(DispenserBlock.DISPENSER_REGISTRY.get(THLens.THAUMIUM_BOAT_ITEM.get()) instanceof ArcaneBoatItem.Dispense)) {
            problems.add("dispenser behaviours not registered");
        }
        TestSupport.done(helper, problems);
    }

    /** The Thaumium boat rests on lava at the height a vanilla boat rests on water. */
    @GameTest(template = "empty", batch = BATCH)
    public static void thaumium_boat_rests_on_lava_like_vanilla_on_water(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1));
        for (int pool = 0; pool < 2; pool++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    BlockPos base = origin.offset(pool * 5 + dx, 0, dz);
                    level.setBlock(base, Blocks.STONE.defaultBlockState(), 3);
                    level.setBlock(base.above(), (pool == 0 ? Blocks.WATER : Blocks.LAVA).defaultBlockState(), 3);
                    level.setBlock(base.above(2), (pool == 0 ? Blocks.WATER : Blocks.LAVA).defaultBlockState(), 3);
                }
            }
        }
        net.minecraft.world.entity.vehicle.Boat vanilla = EntityType.BOAT.create(level);
        ThaumiumBoat thaumium = THLens.THAUMIUM_BOAT.get().create(level);
        vanilla.setPos(origin.getX() + 1.5, origin.getY() + 2.4, origin.getZ() + 1.5);
        thaumium.setPos(origin.getX() + 6.5, origin.getY() + 2.4, origin.getZ() + 1.5);
        level.addFreshEntity(vanilla);
        level.addFreshEntity(thaumium);
        for (int i = 0; i < 160; i++) {
            vanilla.tick();
            thaumium.tick();
        }
        double dy = thaumium.getY() - vanilla.getY();
        if (Math.abs(dy) > 0.1 || vanilla.getY() < origin.getY() + 1.5) {
            problems.add("resting height differs by " + dy + " (vanilla " + vanilla.getY() + ", thaumium " + thaumium.getY() + ")");
        }
        TestSupport.done(helper, problems);
    }

    /** Recipes and tags exist: every lens, the case and both boats craft; the lens tag lists the five lenses. */
    @GameTest(template = "empty", batch = BATCH)
    public static void lens_recipes_and_tags_exist(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        for (String id : List.of("infusion/lens_illumine", "infusion/lens_echo", "infusion/lens_evanescent", "infusion/lens_kirlian",
                "infusion/lens_scholar", "arcane_workbench/lens_case", "arcane_workbench/greatwood_boat", "arcane_workbench/thaumium_boat")) {
            if (level.getRecipeManager().byKey(ThaumicHorizons.id(id)).isEmpty()) {
                problems.add("missing recipe " + id);
            }
        }
        for (LensType type : LensType.values()) {
            if (!new ItemStack(type.item()).is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, ThaumicHorizons.id("lenses")))) {
                problems.add("lens not in the lenses tag: " + type);
            }
        }
        TestSupport.done(helper, problems);
    }
}
