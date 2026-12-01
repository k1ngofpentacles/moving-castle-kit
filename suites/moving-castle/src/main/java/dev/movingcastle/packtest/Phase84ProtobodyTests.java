package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.api.research.ResearchEvent;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.block.SolidVoidBlockEntity;
import dev.movingcastle.thaumicconcilium.entity.ProtobodyItemEntity;
import dev.movingcastle.thaumicconcilium.entity.mob.Protolimb;
import dev.movingcastle.thaumicconcilium.polishment.Polishment;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.world.CrimsonState;
import dev.movingcastle.thaumicconcilium.world.Protolimbs;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 8-4: the Protobody chain. The infusion and its polishment load; a Protobody item entity breaks into six Protolimbs only below
 * the void line (minBuildHeight - 16); a Protolimb touching a player is counted and the sixth grants Solid Void research once; the wand
 * trick gives the block only low enough with six limbs; Solid Void's numbers and drop; the Protolimb's ban tag, peaceful behaviour and flight.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase84ProtobodyTests {
    private static final String BATCH = "phase84_protobody";
    private static final ResourceLocation RECIPE = ThaumicConcilium.id("infusion/protobody");
    private static int solidVoidCompletions;
    private static boolean listening;

    private Phase84ProtobodyTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static List<Protolimb> limbs(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(Protolimb.class, box);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void protobody_recipe_and_polishment_load(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        RecipeHolder<?> holder = level.getRecipeManager().byKey(RECIPE).orElse(null);
        check(problems, holder != null, "recipe " + RECIPE + " is not loaded");
        if (holder != null) {
            check(problems, holder.value() instanceof InfusionJobRecipe, "not an infusion recipe: " + holder.value().getClass());
            if (holder.value() instanceof InfusionJobRecipe recipe) {
                check(problems, recipe.components().size() == 8, "components: " + recipe.components().size() + ", wanted 8");
                int putty = 0;
                for (var ing : recipe.components()) {
                    ItemStack[] items = ing.getItems();
                    check(problems, items.length > 0, "a component matches no item");
                    if (items.length > 0 && BuiltInRegistries.ITEM.getKey(items[0].getItem()).toString().equals("thaumichorizons:void_putty")) {
                        putty++;
                    }
                }
                check(problems, putty == 4, "void putty count: " + putty + ", wanted 4");
                ItemStack[] catalyst = recipe.catalyst().getItems();
                check(problems, catalyst.length > 0 && BuiltInRegistries.ITEM.getKey(catalyst[0].getItem()).toString().equals("thaumichorizons:corpse_effigy"),
                        "catalyst is not the corpse effigy");
                ItemStack result = recipe.getResultItem(level.registryAccess());
                check(problems, result.is(TCItems.PROTOBODY.get()), "result is " + result);
            }
        }
        Polishment p = Polishment.find(level.registryAccess(), new ItemStack(TCItems.PROTOBODY.get()));
        check(problems, p != null, "no polishment entry for the Protobody");
        if (p != null) {
            check(problems, p.amount() == 64 && p.aspect().toString().equals("forbiddenmagic:corpus"), "polishment is " + p.aspect() + " " + p.amount());
        }
        check(problems, Polishment.find(level.registryAccess(), new ItemStack(Items.STONE)) == null, "a stone needs polishing");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void protobody_drop_becomes_custom_entity(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ItemStack stack = new ItemStack(TCItems.PROTOBODY.get());
        check(problems, stack.getMaxStackSize() == 1, "stack size " + stack.getMaxStackSize());
        check(problems, stack.getRarity() == net.minecraft.world.item.Rarity.RARE, "rarity " + stack.getRarity());
        check(problems, stack.getItem().hasCustomEntity(stack), "no custom entity");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        ItemEntity dropped = new ItemEntity(level, at.x, at.y, at.z, stack);
        dropped.setDeltaMovement(0.1, 0.2, 0.3);
        var made = stack.getItem().createEntity(level, dropped, stack);
        check(problems, made instanceof ProtobodyItemEntity, "createEntity gave " + made);
        if (made instanceof ProtobodyItemEntity item) {
            check(problems, item.position().distanceTo(at) < 1.0E-6, "position " + item.position());
            check(problems, item.getDeltaMovement().distanceTo(new Vec3(0.1, 0.2, 0.3)) < 1.0E-6, "motion " + item.getDeltaMovement());
            check(problems, item.hasPickUpDelay(), "pickup delay not set");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void protobody_item_shatters_only_below_the_void_line(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        double line = Protolimbs.itemThreshold(level);
        check(problems, line == level.getMinBuildHeight() - 16, "threshold " + line);
        // Above the line: stays an item through several ticks.
        Vec3 here = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        ProtobodyItemEntity above = new ProtobodyItemEntity(level, here.x, here.y, here.z, new ItemStack(TCItems.PROTOBODY.get()));
        above.setNoGravity(true);
        level.addFreshEntity(above);
        // Below the line: breaks on its first tick.
        double low = line - 3.0;
        ProtobodyItemEntity below = new ProtobodyItemEntity(level, here.x, low, here.z, new ItemStack(TCItems.PROTOBODY.get()));
        below.setNoGravity(true);
        level.addFreshEntity(below);
        AABB lowBox = new AABB(here.x - 6, low - 4, here.z - 6, here.x + 6, low + 8, here.z + 6);
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            check(problems, !above.isRemoved() && above.getItem().is(TCItems.PROTOBODY.get()), "the item above the line did not stay an item");
            check(problems, limbs(level, above.getBoundingBox().inflate(8)).isEmpty(), "limbs appeared above the line");
            check(problems, below.isRemoved(), "the item below the line was not removed");
            List<Protolimb> made = limbs(level, lowBox);
            check(problems, made.size() == 6, "limbs below: " + made.size() + ", wanted 6");
            Set<Integer> types = new HashSet<>();
            double speed = 0.0;
            for (Protolimb l : made) {
                types.add(l.limbType());
                speed = Math.max(speed, l.getDeltaMovement().length());
            }
            check(problems, types.equals(Set.of(0, 1, 2, 3, 4, 5)), "limb types " + types);
            check(problems, speed > 0.05, "no limb was thrown (fastest " + speed + ")");
            above.discard();
            made.forEach(Protolimb::discard);
        }).thenExecute(() -> TestSupport.done(helper, problems));
    }

    private static void listen() {
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener((ResearchEvent.Completed e) -> {
                if (e.research().equals(Protolimbs.SOLID_VOID)) {
                    solidVoidCompletions++;
                }
            });
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void protolimb_touch_counts_and_grants_solid_void_once(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        solidVoidCompletions = 0;
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p84touch");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        for (int i = 1; i <= 7; i++) {
            Protolimb limb = new Protolimb(level, (i - 1) % 6);
            limb.moveTo(at.x, at.y, at.z);
            level.addFreshEntity(limb);
            limb.playerTouch(p);
            check(problems, limb.isRemoved(), "limb " + i + " was not absorbed");
            check(problems, Protolimbs.count(p) == i, "after " + i + " touches the count is " + Protolimbs.count(p));
            boolean has = PlayerResearchAccess.of(p).hasCompleted(Protolimbs.SOLID_VOID);
            if (i < 6) {
                check(problems, !has && solidVoidCompletions == 0, "Solid Void research granted at " + i);
            } else {
                check(problems, has, "Solid Void research not granted at " + i);
                check(problems, solidVoidCompletions == 1, "completions after " + i + ": " + solidVoidCompletions);
            }
        }
        // A fresh set after a respawn reset: the count goes round again but the research is not completed twice.
        CrimsonState.set(p, CrimsonState.get(p).withProtolimbs(0));
        for (int i = 0; i < 6; i++) {
            Protolimb limb = new Protolimb(level, i);
            limb.moveTo(at.x, at.y, at.z);
            level.addFreshEntity(limb);
            limb.playerTouch(p);
        }
        check(problems, solidVoidCompletions == 1, "completed again after a reset: " + solidVoidCompletions);
        // The respawn rule empties the count.
        check(problems, CrimsonState.respawnRule(CrimsonState.get(p), 20.0).protolimbs() == 0, "the respawn rule keeps limbs");
        TestSupport.done(helper, problems);
    }

    private static boolean wandClick(ServerPlayer p, InteractionHand hand) {
        int before = count(p);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p, hand));
        return count(p) > before;
    }

    private static int count(ServerPlayer p) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) {
            if (s.is(TCItems.SOLID_VOID.get())) {
                n += s.getCount();
            }
        }
        return n;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void wand_trick_needs_depth_and_six_limbs(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p84wand");
        double line = Protolimbs.wandThreshold(level);
        check(problems, line == level.getMinBuildHeight() - 1, "wand threshold " + line);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        p.getInventory().setItem(0, TestSupport.fullWand());
        p.getInventory().selected = 0;
        // Low but only five limbs.
        p.setPos(at.x, line - 4.0, at.z);
        CrimsonState.set(p, CrimsonState.get(p).withProtolimbs(5));
        check(problems, !wandClick(p, InteractionHand.MAIN_HAND), "five limbs gave a block");
        // Six limbs but not low enough.
        CrimsonState.set(p, CrimsonState.get(p).withProtolimbs(6));
        p.setPos(at.x, at.y, at.z);
        check(problems, !wandClick(p, InteractionHand.MAIN_HAND), "six limbs above the line gave a block");
        p.setPos(at.x, line + 0.5, at.z);
        check(problems, !wandClick(p, InteractionHand.MAIN_HAND), "a click just above the line gave a block");
        // Low with six limbs: a block. Off hand and non-wand do nothing.
        p.setPos(at.x, line - 4.0, at.z);
        check(problems, !wandClick(p, InteractionHand.OFF_HAND), "the off hand gave a block");
        p.getInventory().setItem(0, new ItemStack(Items.STICK));
        check(problems, !wandClick(p, InteractionHand.MAIN_HAND), "a stick gave a block");
        p.getInventory().setItem(0, TestSupport.fullWand());
        check(problems, wandClick(p, InteractionHand.MAIN_HAND), "six limbs below the line gave no block");
        check(problems, count(p) == 1, "block count " + count(p));
        // A full inventory drops it at the player's feet.
        for (int i = 1; i < p.getInventory().items.size(); i++) {
            p.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        }
        int dropsBefore = level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4)).size();
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND));
        int dropsAfter = level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4)).size();
        check(problems, dropsAfter == dropsBefore + 1, "the block was not dropped with a full inventory");
        level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4)).forEach(ItemEntity::discard);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void solid_void_block_numbers_and_drop(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, TCBlocks.SOLID_VOID.get());
        BlockState state = helper.getBlockState(pos);
        BlockPos abs = helper.absolutePos(pos);
        check(problems, state.getDestroySpeed(level, abs) == 0.0F, "hardness " + state.getDestroySpeed(level, abs));
        check(problems, TCBlocks.SOLID_VOID.get().getExplosionResistance() == 6000.0F, "resistance " + TCBlocks.SOLID_VOID.get().getExplosionResistance());
        check(problems, helper.getBlockEntity(pos) instanceof SolidVoidBlockEntity, "no block entity: " + helper.getBlockEntity(pos));
        check(problems, state.getRenderShape() == net.minecraft.world.level.block.RenderShape.ENTITYBLOCK_ANIMATED, "render shape " + state.getRenderShape());
        List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(state, level, abs, helper.getBlockEntity(pos));
        check(problems, drops.size() == 1 && drops.get(0).is(TCItems.SOLID_VOID.get()), "drops " + drops);
        check(problems, new ItemStack(TCItems.SOLID_VOID.get()).getItem() instanceof net.minecraft.world.item.BlockItem, "no block item");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void protolimb_is_banned_from_creature_infusion_and_not_hostile(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        EntityType<?> type = TCEntities.PROTOLIMB.get();
        TagKey<EntityType<?>> banned = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("thaumichorizons", "creature_infusion_banned"));
        check(problems, type.is(banned), "protolimb is not in thaumichorizons:creature_infusion_banned");
        check(problems, type.getCategory() == net.minecraft.world.entity.MobCategory.MISC, "category " + type.getCategory());
        check(problems, type.fireImmune(), "not fire immune");
        check(problems, type.getWidth() == 0.6F && type.getHeight() == 0.5F, "size " + type.getWidth() + " x " + type.getHeight());
        Protolimb limb = new Protolimb(level, 3);
        check(problems, !(limb instanceof Enemy), "a Protolimb is an Enemy");
        check(problems, limb.getMaxHealth() == 1.0F, "max health " + limb.getMaxHealth());
        check(problems, !limb.removeWhenFarAway(1.0E6), "it despawns when far away");
        check(problems, !limb.isPushedByFluid(), "pushed by fluids");
        check(problems, limb.limbType() == 3, "type " + limb.limbType());
        // Save and load keeps the type.
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        limb.addAdditionalSaveData(tag);
        Protolimb loaded = new Protolimb(level, 0);
        loaded.readAdditionalSaveData(tag);
        check(problems, loaded.limbType() == 3, "loaded type " + loaded.limbType());
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void peaceful_does_not_remove_a_protolimb(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Difficulty old = level.getDifficulty();
        try {
            level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
            check(problems, level.getDifficulty() == Difficulty.PEACEFUL, "could not set peaceful");
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
            Protolimb limb = new Protolimb(level, 1);
            limb.moveTo(at.x, at.y, at.z);
            level.addFreshEntity(limb);
            for (int i = 0; i < 5; i++) {
                limb.checkDespawn();
                limb.tick();
            }
            check(problems, !limb.isRemoved(), "peaceful removed the limb");
            limb.discard();
        } finally {
            level.getServer().setDifficulty(old, true);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 400)
    public static void protolimb_drifts_and_keeps_away_from_a_player(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p84drift");
        Vec3 centre = helper.absoluteVec(new Vec3(7.5, 6.0, 7.5));
        p.setPos(centre.x, centre.y, centre.z);
        Protolimb limb = new Protolimb(level, 0);
        limb.moveTo(centre.x + 1.0, centre.y, centre.z);
        level.addFreshEntity(limb);
        Vec3[] start = {limb.position()};
        helper.startSequence().thenIdle(2).thenExecute(() -> start[0] = limb.position())
                .thenIdle(60).thenExecute(() -> {
            double moved = limb.position().distanceTo(start[0]);
            check(problems, moved > 0.5, "the limb moved only " + moved + " blocks in 60 ticks");
            check(problems, !limb.isRemoved(), "the limb vanished");
            limb.discard();
        }).thenExecute(() -> TestSupport.done(helper, problems));
    }
}
