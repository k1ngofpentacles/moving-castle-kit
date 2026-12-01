package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.wands.WandVis;
import com.leclowndu93150.thaumaturge.content.entity.WispEntity;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumichorizons.ThaumicHorizons;
import dev.movingcastle.thaumichorizons.golem.EntityPowderGolem;
import dev.movingcastle.thaumichorizons.golem.GolemType;
import dev.movingcastle.thaumichorizons.planar.RiftBlockEntity;
import dev.movingcastle.thaumichorizons.planar.VoidCraft;
import dev.movingcastle.thaumichorizons.planar.craft.CrystalWand;
import dev.movingcastle.thaumichorizons.planar.craft.PuttyRepairRecipe;
import dev.movingcastle.thaumichorizons.planar.craft.Voidling;
import dev.movingcastle.thaumichorizons.planar.craft.VoidlingCraft;
import dev.movingcastle.thaumichorizons.planar.craft.WispCraft;
import dev.movingcastle.thaumichorizons.registry.THCraft;
import dev.movingcastle.thaumichorizons.registry.THGolem;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H7-5: the void-craft products (putty, wisps, Crystalline Wand, voidling), the wand's decrease-only store, the putty repair
 * matcher, the voidling counter and its turn into a guardian, and the research and recipe data.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsCraftTests {
    private static final String BATCH = "horizons_h7_5";

    private HorizonsCraftTests() {
    }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static Holder<IAspect> aspect(ServerLevel level, String id) {
        return Aspects.resolve(level, ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", id)));
    }

    /** A stable (creative) rift, grown, ready to scan on the 10 tick beat. */
    private static RiftBlockEntity stableRift(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        rift.setSettle(1000);
        for (int i = 0; i <= dev.movingcastle.thaumichorizons.planar.PlanarMath.GROWN; i++) {
            rift.tick(level, pos, 1 + i, false);
        }
        return rift;
    }

    private static ItemEntity drop(ServerLevel level, BlockPos pos, ItemStack stack) {
        ItemEntity e = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, stack);
        e.setNoGravity(true);
        e.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(e);
        return e;
    }

    private static void scan(ServerLevel level, BlockPos pos, RiftBlockEntity rift, long time) {
        rift.tick(level, pos, time, false);
    }

    // ================================================================ handlers
    @GameTest(template = "empty", batch = BATCH)
    public static void four_more_handlers_after_the_pearl(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (VoidCraft.handlerCount() != 5) {
            problems.add("handler count " + VoidCraft.handlerCount() + ", want 5 (pearl, putty, wisps, crystal wand, voidling)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void void_ingots_become_stored_putty_popped_one_stack_per_click(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        RiftBlockEntity rift = stableRift(level, pos);
        ItemEntity a = drop(level, pos, new ItemStack(TTItems.INGOT_VOID.get(), 5));
        ItemEntity b = drop(level, pos, new ItemStack(TTItems.INGOT_VOID.get(), 2));
        scan(level, pos, rift, 50);
        if (a.isAlive() || b.isAlive()) {
            problems.add("ingots were not consumed");
        }
        if (rift.items().size() != 2 || rift.items().stream().mapToInt(ItemStack::getCount).sum() != 7
                || !rift.items().stream().allMatch(s -> s.is(THCraft.VOID_PUTTY.get()))) {
            problems.add("stored " + rift.items());
        } else if (rift.items().get(0).getCount() + rift.items().get(1).getCount() != 7) {
            problems.add("putty count is not the stack sizes");
        }
        int stored = rift.items().size();
        rift.popItem(level);
        if (rift.items().size() != stored - 1) {
            problems.add("a pop did not take exactly one stored stack");
        }
        level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).forEach(ItemEntity::discard);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void salis_mundus_makes_one_to_four_wisps_per_grain_of_the_rifts_aspects(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        RiftBlockEntity rift = stableRift(level, pos);
        rift.setAspects(AspectList.EMPTY.add(aspect(level, "aer"), 10).add(aspect(level, "ignis"), 5));
        AABB box = new AABB(pos).inflate(4);
        for (int g = 0; g < 20; g++) {
            int n = WispCraft.wispsPerGrain(level.random);
            if (n < 1 || n > 4) {
                problems.add("a grain made " + n + " wisps");
            }
        }
        ItemEntity salt = drop(level, pos, new ItemStack(TTItems.SALIS_MUNDUS.get(), 3));
        scan(level, pos, rift, 50);
        if (!salt.isAlive() || salt.getItem().getCount() != 2) {
            problems.add("one scan did not take exactly one grain: " + salt.getItem());
        }
        scan(level, pos, rift, 60);
        scan(level, pos, rift, 70);
        List<WispEntity> wisps = level.getEntitiesOfClass(WispEntity.class, box);
        if (salt.isAlive()) {
            problems.add("salis mundus was not consumed after three scans");
        }
        if (wisps.size() < 3 || wisps.size() > 12) {
            problems.add("3 grains made " + wisps.size() + " wisps, want 3 to 12");
        }
        for (WispEntity w : wisps) {
            String a = w.aspect() == null ? "none" : w.aspect().unwrapKey().get().location().getPath();
            if (!a.equals("aer") && !a.equals("ignis")) {
                problems.add("a wisp of aspect " + a + ", the rift has aer and ignis");
            }
            w.discard();
        }
        // an empty list: the wisp is left to the host's own pick (no aspect set at spawn)
        rift.setAspects(AspectList.EMPTY);
        List<WispEntity> plain = WispCraft.spawn(level, rift, 2);
        for (WispEntity w : plain) {
            if (w.aspect() != null) {
                problems.add("a wisp from an empty rift had an aspect at spawn");
            }
            w.discard();
        }
        if (WispCraft.pickAspect(AspectList.EMPTY, RandomSource.create(1)) != null) {
            problems.add("pickAspect of an empty list");
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void an_inert_wand_comes_back_as_a_crystalline_wand_with_250_of_each_primal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        RiftBlockEntity rift = stableRift(level, pos);
        ItemEntity inert = drop(level, pos, new ItemStack(THCraft.INERT_CRYSTAL_WAND.get()));
        scan(level, pos, rift, 50);
        if (inert.isAlive() || rift.items().size() != 1) {
            problems.add("inert wand alive " + inert.isAlive() + ", stored " + rift.items().size());
        } else {
            ItemStack wand = rift.items().get(0);
            if (!wand.is(TTItems.WAND.get()) || WandVisHelper.getParts(wand).rod() != THCraft.CRYSTAL_ROD.get()
                    || WandVisHelper.getParts(wand).cap() != THCraft.CRYSTAL_CAP.get()) {
                problems.add("the stored item is not a crystal-parted wand: " + wand);
            }
            for (var primal : TTAspects.PRIMALS) {
                if (WandVisHelper.getVis(wand, primal) != 25000) {
                    problems.add(primal + " holds " + WandVisHelper.getVis(wand, primal) + " cV, want 25000");
                }
            }
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void golem_powder_makes_a_voidling_for_its_thrower_and_a_stranger_powder_is_left(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        RiftBlockEntity rift = stableRift(level, pos);
        ServerPlayer owner = TestSupport.player(helper, "h75");
        owner.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 3.5, 0.0F, 0.0F);
        ItemEntity thrown = drop(level, pos, new ItemStack(THGolem.GOLEM_POWDER.get()));
        thrown.setThrower(owner);
        ItemEntity stranger = drop(level, pos, new ItemStack(THGolem.GOLEM_POWDER.get()));
        scan(level, pos, rift, 50);
        AABB box = new AABB(pos).inflate(4);
        List<EntityPowderGolem> golems = level.getEntitiesOfClass(EntityPowderGolem.class, box);
        if (thrown.isAlive() || golems.size() != 1) {
            problems.add("thrown powder alive " + thrown.isAlive() + ", voidlings " + golems.size());
        } else {
            EntityPowderGolem g = golems.get(0);
            if (!g.isVoid() || g.getGolemType() != GolemType.VOID || !owner.getUUID().equals(g.getOwnerUUID()) || g.isPermanent() || g.ticksLeft() != 0) {
                problems.add("voidling: void " + g.isVoid() + ", owner " + g.getOwnerUUID() + ", permanent " + g.isPermanent() + ", ticks " + g.ticksLeft());
            }
            if (!g.isFollowingOwner() || g.voidCount() != 0) {
                problems.add("voidling follows " + g.isFollowingOwner() + ", count " + g.voidCount());
            }
            g.discard();
        }
        if (!stranger.isAlive()) {
            problems.add("powder with no thrower was consumed");
        }
        stranger.discard();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void a_rift_that_is_not_stable_claims_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        level.setBlock(pos, THPlanar.PLANAR_VORTEX.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        rift.setSettle(1000);
        for (int i = 0; i <= dev.movingcastle.thaumichorizons.planar.PlanarMath.GROWN; i++) {
            rift.tick(level, pos, 1 + i, false);
        }
        ItemEntity ingot = drop(level, pos, new ItemStack(TTItems.INGOT_VOID.get(), 3));
        ItemEntity salt = drop(level, pos, new ItemStack(TTItems.SALIS_MUNDUS.get()));
        scan(level, pos, rift, 50);
        if (!ingot.isAlive() || !salt.isAlive() || !rift.items().isEmpty()) {
            problems.add("a hungry rift took " + (ingot.isAlive() ? "" : "the ingots ") + (salt.isAlive() ? "" : "the salt ") + rift.items());
        }
        ingot.discard();
        salt.discard();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void the_wisp_cap_pauses_the_salt(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        RiftBlockEntity rift = stableRift(level, pos);
        if (!WispCraft.capped(32, 32) || WispCraft.capped(31, 32) || WispCraft.capped(0, 1)) {
            problems.add("capped() boundary");
        }
        List<WispEntity> crowd = WispCraft.spawn(level, rift, dev.movingcastle.thaumichorizons.planar.plane.PlaneConfig.wispCap());
        ItemEntity salt = drop(level, pos, new ItemStack(TTItems.SALIS_MUNDUS.get(), 4));
        scan(level, pos, rift, 50);
        if (!salt.isAlive() || salt.getItem().getCount() != 4) {
            problems.add("grain taken at the cap: " + salt.getItem());
        }
        crowd.get(0).discard();
        scan(level, pos, rift, 60);
        if (!salt.isAlive() || salt.getItem().getCount() != 3) {
            problems.add("no grain taken one wisp under the cap: " + salt.getItem());
        }
        level.getEntitiesOfClass(WispEntity.class, new AABB(pos).inflate(40)).forEach(WispEntity::discard);
        salt.discard();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void a_hungry_rift_leaves_a_voidling_alone_and_pulls_a_normal_golem(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        level.setBlock(pos, THPlanar.PLANAR_VORTEX.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        for (int i = 0; i <= dev.movingcastle.thaumichorizons.planar.PlanarMath.GROWN; i++) {
            rift.tick(level, pos, 1 + i, false);
        }
        rift.setSettle(0);
        ServerPlayer owner = TestSupport.player(helper, "h75c");
        owner.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 30.5, 0.0F, 0.0F);
        EntityPowderGolem voidling = VoidlingCraft.spawn(level, pos.offset(4, 0, 0), owner);
        EntityPowderGolem plain = THGolem.POWDER_GOLEM.get().create(level);
        plain.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 4.5, 0.0F, 0.0F);
        plain.setup(Blocks.STONE.defaultBlockState(), 1200, false, false, false, owner);
        level.addFreshEntity(plain);
        voidling.setDeltaMovement(Vec3.ZERO);
        plain.setDeltaMovement(Vec3.ZERO);
        float hp = voidling.getHealth();
        rift.tick(level, pos, 100, false);
        if (!voidling.ignoredByRift() || plain.ignoredByRift()) {
            problems.add("ignoredByRift: void " + voidling.ignoredByRift() + ", plain " + plain.ignoredByRift());
        }
        if (voidling.getDeltaMovement().lengthSqr() > 1.0E-9 || voidling.getHealth() != hp) {
            problems.add("the voidling was pulled or hurt: " + voidling.getDeltaMovement());
        }
        if (plain.getDeltaMovement().lengthSqr() < 1.0E-9) {
            problems.add("an ordinary powder golem was not pulled");
        }
        voidling.discard();
        plain.discard();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void a_voidling_follows_from_sixteen_blocks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = TestSupport.player(helper, "h75d");
        EntityPowderGolem g = VoidlingCraft.spawn(level, at(helper, 1, 1, 1), owner);
        if (Voidling.FOLLOW_DISTANCE != 16.0F) {
            problems.add("follow distance " + Voidling.FOLLOW_DISTANCE);
        }
        if (g.followGoalCount() != 1) {
            problems.add("voidling follow goals: " + g.followGoalCount());
        }
        g.discard();
        EntityPowderGolem plain = THGolem.POWDER_GOLEM.get().create(level);
        plain.setup(Blocks.STONE.defaultBlockState(), 1200, false, false, false, owner);
        if (plain.followGoalCount() != 1) {
            problems.add("plain golem follow goals: " + plain.followGoalCount());
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ the wand's store
    @GameTest(template = "empty", batch = BATCH)
    public static void crystal_wand_store_ignores_increases_and_applies_decreases(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack wand = CrystalWand.full();
        var aer = TTAspects.AER;
        WandVisHelper.setAllVis(wand, WandVisHelper.getAllVis(wand).with(aer, 5000));
        if (WandVisHelper.getVis(wand, aer) != 5000 || WandVisHelper.getVis(wand, TTAspects.TERRA) != 25000) {
            problems.add("a decrease: aer " + WandVisHelper.getVis(wand, aer) + ", terra " + WandVisHelper.getVis(wand, TTAspects.TERRA));
        }
        WandVisHelper.setAllVis(wand, WandVisHelper.getAllVis(wand).with(aer, 20000));
        if (WandVisHelper.getVis(wand, aer) != 5000) {
            problems.add("an increase got through: " + WandVisHelper.getVis(wand, aer));
        }
        WandVisHelper.addRealVis(wand, aer, 1000, true);
        WandVisHelper.fill(wand);
        if (WandVisHelper.getVis(wand, aer) != 5000) {
            problems.add("addRealVis or fill refilled the wand: " + WandVisHelper.getVis(wand, aer));
        }
        ItemStack empty = CrystalWand.empty();
        WandVisHelper.fill(empty);
        if (!WandVisHelper.getAllVis(empty).isEmpty()) {
            problems.add("an empty crystal wand was filled");
        }
        if (WandVisHelper.getMaxVis(wand) != 25000) {
            problems.add("max vis " + WandVisHelper.getMaxVis(wand));
        }
        WandVis cur = new WandVis(java.util.Map.of(TTAspects.AER, 100, TTAspects.IGNIS, 50));
        WandVis wanted = new WandVis(java.util.Map.of(TTAspects.AER, 300, TTAspects.IGNIS, 20, TTAspects.AQUA, 10));
        WandVis got = CrystalWand.decreaseOnly(cur, wanted);
        if (got.amount(TTAspects.AER) != 100 || got.amount(TTAspects.IGNIS) != 20 || got.amount(TTAspects.AQUA) != 0) {
            problems.add("decreaseOnly " + got);
        }
        ItemStack normal = ItemStackWandHelper.normal();
        WandVisHelper.fill(normal);
        if (WandVisHelper.getVis(normal, aer) == 0) {
            problems.add("a normal wand no longer fills");
        }
        TestSupport.done(helper, problems);
    }

    /** Local helper so the normal-wand line reads on its own. */
    private static final class ItemStackWandHelper {
        static ItemStack normal() {
            return TestSupport.fullWand();
        }
    }

    // ================================================================ putty repair
    private static ItemStack damaged(ItemStack stack, int damage) {
        stack.setDamageValue(damage);
        return stack;
    }

    private static CraftingInput grid(ItemStack... stacks) {
        List<ItemStack> list = new ArrayList<>(List.of(stacks));
        while (list.size() < 9) {
            list.add(ItemStack.EMPTY);
        }
        return CraftingInput.of(3, 3, list);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void putty_repair_matches_one_damaged_item_plus_putty_only(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        PuttyRepairRecipe recipe = new PuttyRepairRecipe(net.minecraft.world.item.crafting.CraftingBookCategory.MISC);
        ItemStack putty = new ItemStack(THCraft.VOID_PUTTY.get(), 2);
        ItemStack sword = damaged(new ItemStack(Items.DIAMOND_SWORD), 100);
        sword.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Keeper"));
        ItemEnchantments.Mutable ench = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        ench.set(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 3);
        sword.set(DataComponents.ENCHANTMENTS, ench.toImmutable());
        if (!recipe.matches(grid(sword, putty), level)) {
            problems.add("one damaged item and putty did not match");
        } else {
            ItemStack out = recipe.assemble(grid(sword, putty), level.registryAccess());
            if (out.getItem() != Items.DIAMOND_SWORD || out.getDamageValue() != 0 || out.getCount() != 1
                    || !out.getHoverName().getString().equals("Keeper") || out.get(DataComponents.ENCHANTMENTS).isEmpty()) {
                problems.add("result " + out + " damage " + out.getDamageValue() + " name " + out.getHoverName().getString());
            }
            if (sword.getDamageValue() != 100) {
                problems.add("the input was changed");
            }
        }
        if (recipe.matches(grid(new ItemStack(Items.DIAMOND_SWORD), putty), level)) {
            problems.add("an undamaged item matched");
        }
        if (recipe.matches(grid(sword, damaged(new ItemStack(Items.IRON_PICKAXE), 5), putty), level)) {
            problems.add("two damaged items matched");
        }
        if (recipe.matches(grid(sword, putty, new ItemStack(Items.STICK)), level)) {
            problems.add("a stranger in the grid matched");
        }
        if (recipe.matches(grid(sword), level) || recipe.matches(grid(putty), level) || recipe.matches(grid(), level)) {
            problems.add("sword alone, putty alone or an empty grid matched");
        }
        if (recipe.matches(grid(damaged(new ItemStack(Items.STICK), 0), putty), level)) {
            problems.add("a non damageable item matched");
        }
        if (level.getServer().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(ThaumicHorizons.MODID, "crafting/void_putty_repair")).isEmpty()) {
            problems.add("the repair recipe is not loaded from the datapack");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ the voidling's counter
    @GameTest(template = "empty", batch = BATCH)
    public static void voidling_counter_is_a_step_function_of_age_and_roll(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (Voidling.advance(0, 10, 0) != 1 || Voidling.advance(2, 4000, 0) != 3) {
            problems.add("a roll of 0 on the beat did not step");
        }
        if (Voidling.advance(1, 10, 1) != 1 || Voidling.advance(1, 10, 499) != 1) {
            problems.add("a nonzero roll stepped");
        }
        if (Voidling.advance(1, 11, 0) != 1 || Voidling.advance(1, 5, 0) != 1) {
            problems.add("a step off the 10 tick beat");
        }
        if (Voidling.INTERVAL != 10 || Voidling.ONE_IN != 500 || Voidling.TURN != 3) {
            problems.add("constants");
        }
        for (int i = 0; i < 3; i++) {
            if (!Voidling.warningKey(i).endsWith("golem_warning_" + (i + 1))) {
                problems.add("warning key " + Voidling.warningKey(i));
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void voidling_turns_into_a_guardian_on_the_fourth_step_and_saves_its_count(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        ServerPlayer owner = TestSupport.player(helper, "h75b");
        EntityPowderGolem g = VoidlingCraft.spawn(level, pos, owner);
        for (int i = 1; i <= 3; i++) {
            g.stepVoid(level);
            if (g.voidCount() != i || g.isRemoved()) {
                problems.add("after step " + i + ": count " + g.voidCount() + ", removed " + g.isRemoved());
            }
        }
        CompoundTag tag = new CompoundTag();
        g.addAdditionalSaveData(tag);
        EntityPowderGolem copy = THGolem.POWDER_GOLEM.get().create(level);
        copy.readAdditionalSaveData(tag);
        if (!copy.isVoid() || copy.voidCount() != 3 || copy.isPermanent()) {
            problems.add("saved voidling: void " + copy.isVoid() + ", count " + copy.voidCount());
        }
        for (int i = 0; i < 5; i++) {
            g.tick();
        }
        if (g.isRemoved()) {
            problems.add("the voidling expired or turned in 5 ticks");
        }
        g.stepVoid(level);
        if (!g.isRemoved()) {
            problems.add("the golem was not removed at the turn");
        }
        List<Mob> guardians = level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(3), m -> m.getType() == TTEntities.ELDRITCH_GUARDIAN.get());
        if (guardians.size() != 1) {
            problems.add("guardians after the turn: " + guardians.size());
        } else {
            Mob guardian = guardians.get(0);
            if (!guardian.hasRestriction() || guardian.getRestrictRadius() != 32.0F) {
                problems.add("guardian home " + guardian.hasRestriction() + " radius " + guardian.getRestrictRadius());
            }
            guardian.discard();
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ data
    @GameTest(template = "empty", batch = BATCH)
    public static void research_recipes_and_tag_are_in_the_jar(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        String base = "/data/" + ThaumicHorizons.MODID + "/";
        Object[][] cells = {{"wisp_spawn", 15, 6, 0}, {"crystal_wand", 15, 10, 0}, {"void_putty", 16, 9, 0}, {"void_golem", 16, 7, 1}};
        for (Object[] c : cells) {
            JsonObject e = read(base + "thaumaturge/research_entry/" + c[0] + ".json", problems);
            if (e == null) {
                continue;
            }
            if (e.get("column").getAsInt() != (int) c[1] || e.get("row").getAsInt() != (int) c[2]) {
                problems.add(c[0] + " cell " + e.get("column") + "," + e.get("row"));
            }
            if (!e.getAsJsonArray("parents").toString().contains("thaumichorizons:planar_rift")) {
                problems.add(c[0] + " parents " + e.get("parents"));
            }
            JsonObject s0 = e.getAsJsonArray("stages").get(0).getAsJsonObject();
            int warp = s0.has("warp") ? s0.get("warp").getAsInt() : 0;
            if (warp != (int) c[3]) {
                problems.add(c[0] + " warp " + warp + ", want " + c[3]);
            }
        }
        JsonObject vg = read(base + "thaumaturge/research_entry/void_golem.json", problems);
        if (vg != null && !vg.getAsJsonArray("parents").toString().contains("~thaumichorizons:golem_powder")) {
            problems.add("void_golem lacks the hidden golem powder parent");
        }
        JsonObject recipe = read(base + "recipe/arcane_workbench/inert_crystal_wand.json", problems);
        if (recipe != null) {
            String r = recipe.toString();
            if (!r.contains("c:balanced_crystal_clusters") || r.contains("mixed_crystal_clusters") || !r.contains("c:balanced_shards") || recipe.get("vis").getAsInt() != 150
                    || recipe.getAsJsonArray("pattern").size() != 3) {
                problems.add("inert wand recipe " + r);
            }
        }
        JsonObject rep = read(base + "recipe/crafting/void_putty_repair.json", problems);
        if (rep != null && !rep.get("type").getAsString().equals("thaumichorizons:void_putty_repair")) {
            problems.add("repair recipe type " + rep);
        }
        TestSupport.done(helper, problems);
    }

    private static JsonObject read(String path, List<String> problems) {
        try (var in = ThaumicHorizons.class.getResourceAsStream(path)) {
            if (in == null) {
                problems.add("missing " + path);
                return null;
            }
            return JsonParser.parseReader(new InputStreamReader(in)).getAsJsonObject();
        } catch (Exception e) {
            problems.add(path + ": " + e);
            return null;
        }
    }
}
