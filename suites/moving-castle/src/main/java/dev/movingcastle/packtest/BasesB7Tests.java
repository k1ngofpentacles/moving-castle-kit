package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.items.IVisDiscountGear;
import com.leclowndu93150.thaumaturge.api.items.IWarpingGear;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicbases.block.CryingObeliskBlock;
import dev.movingcastle.thaumicbases.block.SpikeBlock;
import com.leclowndu93150.thaumaturge.api.wands.WandRod;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumicbases.block.TBAnvilBlock;
import dev.movingcastle.thaumicbases.item.HerobrinesScytheItem;
import dev.movingcastle.thaumicbases.menu.TBAnvilMenu;
import dev.movingcastle.thaumicbases.registry.TBMenus;
import dev.movingcastle.thaumicbases.block.TBBrazierBlock;
import dev.movingcastle.thaumicbases.block.TBCampfireBlock;
import dev.movingcastle.thaumicbases.block.entity.BrazierBlockEntity;
import dev.movingcastle.thaumicbases.block.entity.CampfireBlockEntity;
import dev.movingcastle.thaumicbases.fire.AvoidFireGoal;
import dev.movingcastle.thaumicbases.fire.FireScare;
import dev.movingcastle.thaumicbases.item.BloodyArmorItem;
import dev.movingcastle.thaumicbases.registry.TBBlockEntities;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import dev.movingcastle.thaumicbases.registry.TBItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B7 part A: the campfire and brazier (log, fuel, stages, timer arithmetic, the scare goal, no ticker while idle, the Ignis drain
 * at 6 blocks and not 7), the three spikes (damage, items, power, blood, wash, void boots), the bloody robes (attributes, defence, vis discount),
 * the void shears and flint and steel (self-repair, warp, rarity), the Crying Obelisk (part states, spawn point, respawn hook), recipes and research.
 * Batch {@code bases_} (the ticking ones in {@code bases_b7_scare}).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB7Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";

    private BasesB7Tests() {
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

    /** A 7x7 stone floor with six blocks of air above, 150 blocks over the test slot (out of reach of other lanes' leftovers); returns its centre block. */
    private static BlockPos arena(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(2, 151, 2));
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlock(centre.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), 18);
                for (int dy = 1; dy <= 6; dy++) {
                    level.setBlock(centre.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 18);
                }
            }
        }
        return centre;
    }

    private static void clear(ServerLevel level, BlockPos centre) {
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-3, -1, -3), centre.offset(3, 12, 3))) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 18);
            }
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(centre).inflate(8, 14, 8))) {
            m.discard();
        }
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8))) {
            e.discard();
        }
    }

    // ---------------------------------------------------------------- the campfire

    /** A greatwood log lays 6400 ticks, any other log 1600, a second log is refused, fuel needs a log, the stages follow, and the timers count as the original's. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_campfire_stages(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        try {
            level.setBlock(pos, TBBlocks.CAMPFIRE.get().defaultBlockState(), 3);
            CampfireBlockEntity fire = (CampfireBlockEntity) level.getBlockEntity(pos);
            expect(problems, level.getBlockState(pos).getValue(TBCampfireBlock.STAGE) == 0, "a new campfire is not at stage 0");
            expect(problems, TBBlocks.CAMPFIRE.get().defaultBlockState().getLightEmission() == 15, "the campfire is not light 15 unlit");
            expect(problems, !fire.addFuel(new ItemStack(Items.COAL)), "fuel was taken without a log");
            expect(problems, !fire.addLog(new ItemStack(Items.STICK)), "a stick was taken as a log");
            expect(problems, fire.addLog(new ItemStack(Items.OAK_LOG)) && fire.logTime == 1600, "an oak log did not lay 1600 ticks: " + fire.logTime);
            expect(problems, level.getBlockState(pos).getValue(TBCampfireBlock.STAGE) == 1, "a log did not make stage 1");
            expect(problems, !fire.addLog(new ItemStack(TTItems.LOG_GREATWOOD.get())), "a second log was taken while one lasts");
            expect(problems, !fire.addFuel(new ItemStack(Items.STONE)), "stone was taken as fuel");
            expect(problems, fire.addFuel(new ItemStack(Items.COAL)) && fire.burnTime == 1600, "coal did not burn 1600 ticks: " + fire.burnTime);
            BlockState lit = level.getBlockState(pos);
            expect(problems, lit.getValue(TBCampfireBlock.STAGE) == 2 && lit.getValue(TBCampfireBlock.BURNING), "fuel did not light the fire: " + lit);
            expect(problems, !fire.addFuel(new ItemStack(Items.COAL)), "fuel was taken while burning");
            for (int i = 0; i < 10; i++) {
                CampfireBlockEntity.serverTick(level, pos, level.getBlockState(pos), fire);
            }
            expect(problems, fire.burnTime == 1590 && fire.logTime == 1590, "after 10 ticks: burn " + fire.burnTime + " log " + fire.logTime + " (want 1590 each)");
            // the fuel runs out first: stage 2 -> 1, the log stays
            fire.burnTime = 2;
            fire.logTime = 50;
            CampfireBlockEntity.serverTick(level, pos, level.getBlockState(pos), fire);
            expect(problems, level.getBlockState(pos).getValue(TBCampfireBlock.STAGE) == 2, "stage dropped a tick early");
            CampfireBlockEntity.serverTick(level, pos, level.getBlockState(pos), fire);
            BlockState out = level.getBlockState(pos);
            expect(problems, out.getValue(TBCampfireBlock.STAGE) == 1 && !out.getValue(TBCampfireBlock.BURNING) && fire.logTime == 48,
                    "when the fuel ran out: " + out + " log " + fire.logTime);
            // the log runs out first: stage 0, the fuel goes on burning unseen (the original) and the ticker stays
            fire.logTime = 0;
            fire.addLog(new ItemStack(TTItems.LOG_GREATWOOD.get()));
            expect(problems, fire.logTime == 6400, "a greatwood log did not lay 6400 ticks: " + fire.logTime);
            fire.logTime = 3;
            fire.burnTime = 100;
            level.setBlock(pos, level.getBlockState(pos).setValue(TBCampfireBlock.STAGE, 2).setValue(TBCampfireBlock.BURNING, true), 3);
            for (int i = 0; i < 3; i++) {
                CampfireBlockEntity.serverTick(level, pos, level.getBlockState(pos), fire);
            }
            BlockState dark = level.getBlockState(pos);
            expect(problems, dark.getValue(TBCampfireBlock.STAGE) == 0 && dark.getValue(TBCampfireBlock.BURNING) && fire.burnTime == 97,
                    "when the log ran out: " + dark + " burn " + fire.burnTime);
            // the saved tag keeps both timers
            var tag = fire.saveWithoutMetadata(level.registryAccess());
            expect(problems, tag.getInt("burnTime") == 97 && tag.getInt("logTime") == 0, "saved timers " + tag);
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** No ticker while idle: the campfire has none unless the fuel burns, the brazier none unless lit, and the client never has one. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_fire_idle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockState camp = TBBlocks.CAMPFIRE.get().defaultBlockState();
        BlockState brazier = TBBlocks.BRAZIER.get().defaultBlockState();
        expect(problems, camp.getTicker(level, TBBlockEntities.CAMPFIRE.get()) == null, "an empty campfire has a ticker");
        expect(problems, camp.setValue(TBCampfireBlock.STAGE, 1).getTicker(level, TBBlockEntities.CAMPFIRE.get()) == null, "a laid campfire has a ticker");
        expect(problems, camp.setValue(TBCampfireBlock.STAGE, 2).setValue(TBCampfireBlock.BURNING, true).getTicker(level, TBBlockEntities.CAMPFIRE.get()) != null,
                "a burning campfire has no ticker");
        expect(problems, brazier.getTicker(level, TBBlockEntities.BRAZIER.get()) == null, "an unlit brazier has a ticker");
        expect(problems, brazier.setValue(TBBrazierBlock.LIT, true).getTicker(level, TBBlockEntities.BRAZIER.get()) != null, "a lit brazier has no ticker");
        expect(problems, brazier.getLightEmission() == 15, "the brazier is not light 15 unlit");
        TestSupport.done(helper, problems);
    }

    /**
     * The scare: a burning campfire scares an enemy inside its box (12/6/12) with the avoid goal, not one above it, and rescans every 10 ticks (a goal
     * whose timer was cut to 5 is back above 50 eleven ticks later). Creepers: enemies and path-finders that do not burn in daylight.
     */
    @GameTest(batch = "bases_b7_scare", template = "empty", timeoutTicks = 400)
    public static void bases_b7_campfire_scare(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        Difficulty oldDifficulty = level.getServer().getWorldData().getDifficulty();
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        BlockPos high = centre.offset(3, 8, 0);
        level.setBlock(high, Blocks.STONE.defaultBlockState(), 18);
        // placed unlit and lit through the item path, so the ticker has to switch on with the state change
        level.setBlock(pos, TBBlocks.CAMPFIRE.get().defaultBlockState(), 3);
        CampfireBlockEntity fire = (CampfireBlockEntity) level.getBlockEntity(pos);
        if (!fire.addLog(new ItemStack(Items.OAK_LOG)) || !fire.addFuel(new ItemStack(Items.COAL))) {
            helper.fail("could not light the campfire through addLog and addFuel");
            return;
        }
        fire.logTime = 600;
        fire.burnTime = 600;
        Creeper near = EntityType.CREEPER.create(level);
        near.moveTo(centre.getX() + 3.5D, centre.getY() + 1.0D, centre.getZ() + 0.5D, 0.0F, 0.0F);
        near.setPersistenceRequired();
        level.addFreshEntity(near);
        Creeper above = EntityType.CREEPER.create(level);
        above.moveTo(high.getX() + 0.5D, high.getY() + 1.0D, high.getZ() + 0.5D, 0.0F, 0.0F);
        above.setPersistenceRequired();
        level.addFreshEntity(above);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(FireScare.find(near) != null, "the creeper inside the box was not scared within the wait"))
                .thenExecute(() -> {
                    FireScare.find(near).scareTimer = 5;
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    try {
                        AvoidFireGoal goal = FireScare.find(near);
                        expect(problems, goal != null && goal.fire.equals(pos), "the avoid goal does not flee the campfire: " + (goal == null ? null : goal.fire));
                        expect(problems, goal != null && goal.scareTimer > 50, "the scan did not re-arm the goal: timer " + (goal == null ? "none" : goal.scareTimer));
                        expect(problems, FireScare.find(above) == null, "a creeper above the box was scared");
                        long goals = near.goalSelector.getAvailableGoals().stream().filter(g -> g.getGoal() instanceof AvoidFireGoal).count();
                        expect(problems, goals == 1, "the creeper has " + goals + " avoid goals");
                        expect(problems, near.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof AvoidFireGoal && g.getPriority() == 1),
                                "the avoid goal is not at priority 1");
                        expect(problems, AvoidFireGoal.WITHIN_SPEED == 4.0D && AvoidFireGoal.BEYOND_SPEED == 2.0D && AvoidFireGoal.NEAR_DISTANCE_SQR == 49.0D,
                                "the F1 speeds are not 4.0 within 7 blocks and 2.0 beyond");
                    } finally {
                        level.getServer().setDifficulty(oldDifficulty, true);
                        clear(level, centre);
                        level.setBlock(high, Blocks.AIR.defaultBlockState(), 18);
                        above.discard();
                    }
                    TestSupport.done(helper, problems);
                });
    }

    // ---------------------------------------------------------------- the brazier

    private static AbstractBlockEntityJar jar(ServerLevel level, BlockPos pos, int ignis) {
        level.setBlock(pos, TTBlocks.JAR_NORMAL.get().defaultBlockState(), 3);
        AbstractBlockEntityJar jar = (AbstractBlockEntityJar) level.getBlockEntity(pos);
        jar.fill(Aspects.resolve(level, TTAspects.IGNIS), ignis);
        return jar;
    }

    /** An unlit brazier takes 1 Ignis from a jar 6 blocks away (burns 1600 ticks, lit) and none from one 7 away (stays unlit, asks again in 200 ticks). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_brazier_drain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        // brazier A (30 above the floor) with a jar 7 blocks above it; brazier B (8 above) with a jar 6 below it; 28 blocks apart, so neither sees the other's jar
        BlockPos a = centre.above(30);
        BlockPos farJar = a.above(7);
        BlockPos b = centre.above(8);
        BlockPos nearJar = b.below(6);
        try {
            level.setBlock(a, TBBlocks.BRAZIER.get().defaultBlockState(), 3);
            BrazierBlockEntity brazierA = (BrazierBlockEntity) level.getBlockEntity(a);
            AbstractBlockEntityJar tooFar = jar(level, farJar, 3);
            brazierA.retry(level);
            expect(problems, !level.getBlockState(a).getValue(TBBrazierBlock.LIT) && brazierA.burnTime == 0, "the brazier took Ignis from a jar 7 blocks away");
            expect(problems, tooFar.amount() == 3, "the far jar lost essentia: " + tooFar.amount());
            expect(problems, level.getBlockTicks().hasScheduledTick(a, TBBlocks.BRAZIER.get()), "no retry was scheduled after a failed refill");
            level.setBlock(b, TBBlocks.BRAZIER.get().defaultBlockState(), 3);
            BrazierBlockEntity brazier = (BrazierBlockEntity) level.getBlockEntity(b);
            AbstractBlockEntityJar close = jar(level, nearJar, 3);
            brazier.retry(level);
            expect(problems, level.getBlockState(b).getValue(TBBrazierBlock.LIT) && brazier.burnTime == 1600, "the brazier did not light from a jar 6 blocks away: burn " + brazier.burnTime);
            expect(problems, close.amount() == 2, "the near jar holds " + close.amount() + ", want 2 (one Ignis taken)");
            // lit: one tick burns one, the saved tag keeps it
            BrazierBlockEntity.serverTick(level, b, level.getBlockState(b), brazier);
            expect(problems, brazier.burnTime == 1599, "a lit tick left burn " + brazier.burnTime);
            expect(problems, brazier.saveWithoutMetadata(level.registryAccess()).getInt("burnTime") == 1599, "the burn time is not saved");
            // the jar is gone when the burn ends: it goes out and schedules the 200-tick retry
            level.setBlock(nearJar, Blocks.AIR.defaultBlockState(), 3);
            brazier.burnTime = 1;
            BrazierBlockEntity.serverTick(level, b, level.getBlockState(b), brazier);
            expect(problems, !level.getBlockState(b).getValue(TBBrazierBlock.LIT), "the brazier stayed lit with no Ignis to draw");
            expect(problems, level.getBlockTicks().hasScheduledTick(b, TBBlocks.BRAZIER.get()), "no retry was scheduled when the brazier went out");
        } finally {
            level.setBlock(farJar, Blocks.AIR.defaultBlockState(), 18);
            level.setBlock(nearJar, Blocks.AIR.defaultBlockState(), 18);
            level.setBlock(a, Blocks.AIR.defaultBlockState(), 18);
            level.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the spikes

    private static Cow cow(ServerLevel level, BlockPos pos) {
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
        level.addFreshEntity(cow);
        return cow;
    }

    private static BlockState spike(SpikeBlock.Kind kind) {
        return TBBlocks.SPIKES.get(kind).get().defaultBlockState();
    }

    /** Contact: iron 8 and thaumic 14 (cactus), void 20 as a fake player (a kill drops experience); items break only on iron; power switches thaumic and void off. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_spikes_damage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        try {
            // iron: 8 damage to a cow (10 health), items are torn apart
            level.setBlock(pos, spike(SpikeBlock.Kind.IRON), 3);
            Cow cow = cow(level, pos);
            level.getBlockState(pos).entityInside(level, pos, cow);
            expect(problems, Math.abs(cow.getHealth() - 2.0F) < 0.01F, "iron spikes left the cow at " + cow.getHealth() + ", want 2");
            expect(problems, !level.getBlockState(pos).getValue(SpikeBlock.BLOODY), "a hit that did not kill made the iron spike bloody");
            cow.invulnerableTime = 0;
            level.getBlockState(pos).entityInside(level, pos, cow);
            expect(problems, !cow.isAlive() && level.getBlockState(pos).getValue(SpikeBlock.BLOODY), "the killing hit did not make the iron spike bloody");
            expect(problems, level.getEntitiesOfClass(ExperienceOrb.class, new AABB(pos).inflate(6)).isEmpty(), "iron spikes dropped experience (no player kill)");
            ItemEntity stack = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.2D, pos.getZ() + 0.5D, new ItemStack(Items.DIRT));
            level.addFreshEntity(stack);
            level.getBlockState(pos).entityInside(level, pos, stack);
            expect(problems, stack.isRemoved(), "iron spikes did not break a dropped item");
            // thaumic: 14 kills the cow outright; an item is spared; power switches it off
            level.setBlock(pos, spike(SpikeBlock.Kind.THAUMIC), 3);
            ItemEntity safe = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.2D, pos.getZ() + 0.5D, new ItemStack(Items.DIRT));
            level.addFreshEntity(safe);
            level.getBlockState(pos).entityInside(level, pos, safe);
            expect(problems, !safe.isRemoved(), "thaumic spikes broke a dropped item");
            level.setBlock(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            Cow second = cow(level, pos);
            level.getBlockState(pos).entityInside(level, pos, second);
            expect(problems, second.getHealth() == second.getMaxHealth(), "powered thaumic spikes hurt the cow: " + second.getHealth());
            level.setBlock(pos.east(), Blocks.AIR.defaultBlockState(), 3);
            level.getBlockState(pos).entityInside(level, pos, second);
            expect(problems, !second.isAlive(), "thaumic spikes did not kill a cow (14 of 10)");
            expect(problems, level.getBlockState(pos).getValue(SpikeBlock.BLOODY), "the kill did not make the thaumic spike bloody");
            expect(problems, level.getEntitiesOfClass(ExperienceOrb.class, new AABB(pos).inflate(6)).isEmpty(), "thaumic spikes dropped experience");
            // void: the fake player kills and the cow drops experience; power switches it off; items and orbs are spared; void boots spare a player
            level.setBlock(pos, spike(SpikeBlock.Kind.VOID), 3);
            level.setBlock(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            Cow third = cow(level, pos);
            level.getBlockState(pos).entityInside(level, pos, third);
            expect(problems, third.getHealth() == third.getMaxHealth(), "powered void spikes hurt the cow");
            level.setBlock(pos.east(), Blocks.AIR.defaultBlockState(), 3);
            level.getBlockState(pos).entityInside(level, pos, third);
            expect(problems, !third.isAlive(), "void spikes did not kill a cow (20 of 10)");
            expect(problems, level.getBlockState(pos).getValue(SpikeBlock.BLOODY), "the kill did not make the void spike bloody");
            expect(problems, !level.getEntitiesOfClass(ExperienceOrb.class, new AABB(pos).inflate(6)).isEmpty(), "a void spike kill dropped no experience (not a player kill)");
            ItemEntity spared = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.2D, pos.getZ() + 0.5D, new ItemStack(Items.DIRT));
            level.addFreshEntity(spared);
            level.getBlockState(pos).entityInside(level, pos, spared);
            expect(problems, !spared.isRemoved(), "void spikes broke a dropped item");
            // F3: a player in the host's void boots is spared by the void spikes only (a fake player is always invulnerable, so the rule is asked directly)
            ServerPlayer booted = TestSupport.player(helper, "b7v");
            expect(problems, !SpikeBlock.spares(SpikeBlock.Kind.VOID, booted), "void spikes spare a player without boots");
            booted.setItemSlot(EquipmentSlot.FEET, new ItemStack(TTItems.VOID_BOOTS.get()));
            expect(problems, SpikeBlock.spares(SpikeBlock.Kind.VOID, booted), "void spikes do not spare void boots");
            expect(problems, !SpikeBlock.spares(SpikeBlock.Kind.IRON, booted) && !SpikeBlock.spares(SpikeBlock.Kind.THAUMIC, booted), "iron or thaumic spikes spare void boots");
            booted.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
            expect(problems, !SpikeBlock.spares(SpikeBlock.Kind.VOID, booted), "void spikes spare iron boots");
            level.setBlock(pos, spike(SpikeBlock.Kind.VOID), 3);
            level.getBlockState(pos).entityInside(level, pos, booted);   // must not throw for a player (the fake player's hit is the same call)
            // shape and survival
            expect(problems, spike(SpikeBlock.Kind.IRON).getCollisionShape(level, pos).max(Direction.Axis.Y) == 15.0D / 16.0D, "the spike is not 15/16 high");
            level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), 3);
            expect(problems, level.getBlockState(pos).isAir(), "a spike over air did not break");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** A bloody spike used with the host's enchanted fabric gives bloody fabric and is clean; a clean one does nothing; the crucible washes the fabric back. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_spikes_wash(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        try {
            ServerPlayer player = TestSupport.player(helper, "b7w");
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            for (SpikeBlock.Kind kind : SpikeBlock.Kind.values()) {
                level.setBlock(pos, spike(kind), 3);
                ItemStack fabric = new ItemStack(TTItems.FABRIC.get(), 2);
                ItemInteractionResult clean = level.getBlockState(pos).useItemOn(fabric, level, player, InteractionHand.MAIN_HAND, hit);
                expect(problems, clean == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION && fabric.getCount() == 2, kind + ": a clean spike took the fabric");
                level.setBlock(pos, spike(kind).setValue(SpikeBlock.BLOODY, true), 3);
                player.getInventory().clearContent();
                level.getBlockState(pos).useItemOn(fabric, level, player, InteractionHand.MAIN_HAND, hit);
                expect(problems, fabric.getCount() == 1, kind + ": the wash used " + (2 - fabric.getCount()) + " fabric");
                expect(problems, player.getInventory().countItem(TBItems.BLOODY_FABRIC.get()) == 1, kind + ": no bloody fabric was handed over");
                expect(problems, !level.getBlockState(pos).getValue(SpikeBlock.BLOODY), kind + ": the spike is still bloody");
                ItemStack other = new ItemStack(Items.PAPER);
                level.setBlock(pos, spike(kind).setValue(SpikeBlock.BLOODY, true), 3);
                level.getBlockState(pos).useItemOn(other, level, player, InteractionHand.MAIN_HAND, hit);
                expect(problems, other.getCount() == 1 && level.getBlockState(pos).getValue(SpikeBlock.BLOODY), kind + ": paper washed a spike");
            }
            var wash = level.getRecipeManager().byKey(id("crucible/bloody_fabric")).orElse(null);
            expect(problems, wash != null && wash.value().getResultItem(level.registryAccess()).is(TTItems.FABRIC.get()), "the crucible does not turn bloody fabric into enchanted fabric");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the bloody robes, the void tools

    private static double modifierValue(ItemStack stack, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
            AttributeModifier.Operation operation) {
        ItemAttributeModifiers mods = stack.getAttributeModifiers();
        double sum = 0.0D;
        for (ItemAttributeModifiers.Entry e : mods.modifiers()) {
            if (e.attribute().equals(attribute) && e.modifier().operation() == operation) {
                sum += e.modifier().amount();
            }
        }
        return sum;
    }

    /** Defence 6/5/2, durability factor 21, vis discount 4/3/2, and one attribute each (+20% health, +0.5 knockback resistance, +10% speed); no helmet. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_robes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack robe = new ItemStack(item("bloody_robe"));
        ItemStack legs = new ItemStack(item("bloody_leggings"));
        ItemStack boots = new ItemStack(item("bloody_boots"));
        expect(problems, ((ArmorItem) robe.getItem()).getDefense() == 6 && ((ArmorItem) legs.getItem()).getDefense() == 5
                && ((ArmorItem) boots.getItem()).getDefense() == 2, "defence is not 6/5/2");
        expect(problems, robe.getMaxDamage() == ArmorItem.Type.CHESTPLATE.getDurability(21) && legs.getMaxDamage() == ArmorItem.Type.LEGGINGS.getDurability(21)
                && boots.getMaxDamage() == ArmorItem.Type.BOOTS.getDurability(21), "durability is not factor 21: " + robe.getMaxDamage());
        expect(problems, ((ArmorItem) robe.getItem()).getEnchantmentValue() == 21, "enchantability is not 21");
        expect(problems, ((IVisDiscountGear) robe.getItem()).getVisDiscount(robe) == 4 && ((IVisDiscountGear) legs.getItem()).getVisDiscount(legs) == 3
                && ((IVisDiscountGear) boots.getItem()).getVisDiscount(boots) == 2, "vis discount is not 4/3/2");
        expect(problems, Math.abs(modifierValue(robe, Attributes.MAX_HEALTH, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) - 0.2D) < 1e-6, "the robe's max health is not x1.2");
        expect(problems, Math.abs(modifierValue(legs, Attributes.KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADD_VALUE) - 0.5D) < 1e-6,
                "the leggings' knockback resistance is not +0.5");
        expect(problems, Math.abs(modifierValue(boots, Attributes.MOVEMENT_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) - 0.1D) < 1e-6, "the boots' speed is not x1.1");
        expect(problems, modifierValue(robe, Attributes.ARMOR, AttributeModifier.Operation.ADD_VALUE) == 6.0D, "the robe lost its armour attribute");
        expect(problems, ((ArmorItem) robe.getItem()).isValidRepairItem(robe, new ItemStack(TBItems.BLOODY_FABRIC.get())), "bloody fabric does not repair the robe");
        expect(problems, robe.getItem() instanceof BloodyArmorItem && !BuiltInRegistries.ITEM.containsKey(id("bloody_helmet")), "the bloody set has a helmet");
        TestSupport.done(helper, problems);
    }

    /** Both void tools: 184 uses, uncommon, warp 1, one use mended per 20 ticks of the holder (not on other ticks), shears that shear. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_void_tools(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b7t");
        for (String name : List.of("void_shears", "void_flint_and_steel")) {
            ItemStack stack = new ItemStack(item(name));
            expect(problems, stack.getMaxDamage() == 184 && stack.getMaxStackSize() == 1, name + " is not 184 uses and stack 1");
            expect(problems, stack.getRarity() == Rarity.UNCOMMON, name + " is not uncommon");
            expect(problems, stack.getItem() instanceof IWarpingGear gear && gear.warp(stack, player) == 1, name + " does not carry warp 1");
            stack.setDamageValue(10);
            player.tickCount = 41;
            stack.getItem().inventoryTick(stack, level, player, 0, false);
            expect(problems, stack.getDamageValue() == 10, name + " mended off the 20-tick beat");
            player.tickCount = 40;
            stack.getItem().inventoryTick(stack, level, player, 0, false);
            expect(problems, stack.getDamageValue() == 9, name + " did not mend one use on the beat: " + stack.getDamageValue());
        }
        expect(problems, new ItemStack(item("void_shears")).has(net.minecraft.core.component.DataComponents.TOOL), "the void shears have no tool component");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the Crying Obelisk

    private static CryingObeliskBlock.Part part(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.is(TBBlocks.CRYING_OBELISK.get()) ? s.getValue(CryingObeliskBlock.PART) : null;
    }

    /** Exactly two stacked make an obelisk (bottom and top); one or three do not; the states follow placing and breaking. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_obelisk_parts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos a = centre.above();
        Block block = TBBlocks.CRYING_OBELISK.get();
        try {
            level.setBlock(a, block.defaultBlockState(), 3);
            expect(problems, part(level, a) == CryingObeliskBlock.Part.SINGLE, "one block is " + part(level, a));
            level.setBlock(a.above(), block.defaultBlockState(), 3);
            expect(problems, part(level, a) == CryingObeliskBlock.Part.BOTTOM && part(level, a.above()) == CryingObeliskBlock.Part.TOP,
                    "two blocks are " + part(level, a) + " and " + part(level, a.above()));
            level.setBlock(a.above(2), block.defaultBlockState(), 3);
            expect(problems, part(level, a) == CryingObeliskBlock.Part.SINGLE && part(level, a.above()) == CryingObeliskBlock.Part.SINGLE
                    && part(level, a.above(2)) == CryingObeliskBlock.Part.SINGLE, "three blocks are not all single: " + part(level, a) + part(level, a.above()) + part(level, a.above(2)));
            level.setBlock(a.above(2), Blocks.AIR.defaultBlockState(), 3);
            expect(problems, part(level, a) == CryingObeliskBlock.Part.BOTTOM && part(level, a.above()) == CryingObeliskBlock.Part.TOP, "removing the third did not restore the pair");
            level.setBlock(a, Blocks.AIR.defaultBlockState(), 3);
            expect(problems, part(level, a.above()) == CryingObeliskBlock.Part.SINGLE, "the lone top is " + part(level, a.above()));
            expect(problems, block.defaultBlockState().is(net.minecraft.tags.BlockTags.NEEDS_DIAMOND_TOOL) && block.defaultBlockState().is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE),
                    "the obelisk does not need a diamond pickaxe");
            expect(problems, block.defaultBlockState().getDestroySpeed(level, a) == 10.0F, "the obelisk's hardness is not 10");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /**
     * Using a half sets the spawn point (not forced) and plays the chat line; a single block does nothing. Respawn: NeoForge 21.1.265's
     * {@code ServerPlayer.findRespawnPositionAndUseSpawnBlock} falls back to {@code BlockState.getRespawnPosition} (the {@code IBlockExtension} hook the block
     * overrides): a free spot within 2 of the half, ground below and two clear blocks above, and none once the obelisk is broken.
     */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_obelisk_spawn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos a = centre.above();
        Block block = TBBlocks.CRYING_OBELISK.get();
        try {
            ServerPlayer player = TestSupport.player(helper, "b7o");
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(a), Direction.UP, a, false);
            level.setBlock(a, block.defaultBlockState(), 3);
            level.getBlockState(a).useWithoutItem(level, player, hit);
            expect(problems, player.getRespawnPosition() == null, "a single block set the spawn point");
            expect(problems, level.getBlockState(a).getRespawnPosition(EntityType.PLAYER, level, a, 0.0F).isEmpty(), "a single block offers a respawn position");
            level.setBlock(a.above(), block.defaultBlockState(), 3);
            level.getBlockState(a.above()).useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(a.above()), Direction.UP, a.above(), false));
            expect(problems, a.above().equals(player.getRespawnPosition()) && !player.isRespawnForced() && player.getRespawnDimension().equals(level.dimension()),
                    "using the top half set the spawn point to " + player.getRespawnPosition());
            Optional<ServerPlayer.RespawnPosAngle> spot = level.getBlockState(a.above()).getRespawnPosition(EntityType.PLAYER, level, a.above(), 0.0F);
            expect(problems, spot.isPresent(), "a full obelisk offers no respawn position");
            if (spot.isPresent()) {
                Vec3 v = spot.get().position();
                BlockPos feet = BlockPos.containing(v);
                expect(problems, Math.abs(feet.getX() - a.getX()) <= 2 && Math.abs(feet.getZ() - a.getZ()) <= 2 && feet.getY() <= a.getY() + 1 && feet.getY() >= a.getY() - 1,
                        "the respawn spot " + feet + " is out of the 5x3x5 search around " + a.above());
                expect(problems, level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP) && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                        && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty(), "the respawn spot is not ground with two clear blocks");
            }
            // the vanilla path: the player's respawn lookup reaches the block (a fake player has no connection, so the missing-block message may throw)
            try {
                var transition = player.findRespawnPositionAndUseSpawnBlock(true, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING);
                expect(problems, !transition.missingRespawnBlock(), "the vanilla respawn lookup did not find the obelisk");
                expect(problems, transition.pos().distanceToSqr(Vec3.atCenterOf(a.above())) < 40.0D, "the vanilla respawn lookup sent the player to " + transition.pos());
            } catch (RuntimeException e) {
                problems.add("the vanilla respawn lookup failed: " + e);
            }
            // broken: no position
            level.setBlock(a, Blocks.AIR.defaultBlockState(), 3);
            expect(problems, level.getBlockState(a.above()).getRespawnPosition(EntityType.PLAYER, level, a.above(), 0.0F).isEmpty(), "a broken obelisk still offers a respawn position");
            // blocked ground: no free spot gives an empty result
            level.setBlock(a, block.defaultBlockState(), 3);
            for (BlockPos p : BlockPos.betweenClosed(a.offset(-2, 0, -2), a.offset(2, 2, 2))) {
                if (p.getX() != a.getX() || p.getZ() != a.getZ()) {
                    level.setBlock(p, Blocks.STONE.defaultBlockState(), 18);
                }
            }
            expect(problems, level.getBlockState(a.above()).getRespawnPosition(EntityType.PLAYER, level, a.above(), 0.0F).isEmpty(), "a walled-in obelisk offers a respawn position");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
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

    private static void makes(ServerLevel level, List<String> problems, String recipe, Item result) {
        var holder = level.getRecipeManager().byKey(id(recipe)).orElse(null);
        expect(problems, holder != null && holder.value().getResultItem(level.registryAccess()).is(result), "recipe " + recipe + " does not make " + result);
    }

    /** Every part A recipe resolves, makes its item and is gated on its research (the two void tool recipes are plain crafting, as the original). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_recipes_a(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        String[][] arcane = {{"campfire", "campfire"}, {"brazier", "brazier"}, {"iron_spikes", "iron_spikes"}, {"thaumic_spikes", "thaumic_spikes"},
                {"void_spikes", "void_spikes"}, {"bloody_robe", "bloody_robes"}, {"bloody_leggings", "bloody_robes"}, {"bloody_boots", "bloody_robes"}};
        for (String[] row : arcane) {
            gated(level, problems, "arcane_workbench/" + row[0], row[1]);
            makes(level, problems, "arcane_workbench/" + row[0], item(row[0]));
        }
        gated(level, problems, "crucible/bloody_fabric", "iron_spikes");
        gated(level, problems, "infusion/crying_obelisk", "crying_obelisk");
        makes(level, problems, "infusion/crying_obelisk", item("crying_obelisk"));
        makes(level, problems, "void_shears", item("void_shears"));
        makes(level, problems, "void_flint_and_steel", item("void_flint_and_steel"));
        var shears = level.getRecipeManager().byKey(id("void_shears")).orElse(null);
        expect(problems, shears != null && shears.value().getIngredients().stream().filter(i -> !i.isEmpty()).count() == 2
                && shears.value().getIngredients().stream().filter(i -> !i.isEmpty()).allMatch(i -> i.test(new ItemStack(BuiltInRegistries.ITEM.get(
                ResourceLocation.fromNamespaceAndPath(TT, "ingot_void"))))), "the void shears do not take two void ingots");
        var flint = level.getRecipeManager().byKey(id("void_flint_and_steel")).orElse(null);
        expect(problems, flint != null && flint.value().getIngredients().stream().filter(i -> !i.isEmpty()).count() == 2
                && flint.value().getIngredients().stream().anyMatch(i -> i.test(new ItemStack(Items.FLINT))), "the void flint and steel does not take a void ingot and flint");
        // the spike chain: the thaumic recipe takes the iron spikes, the void recipe the thaumic ones
        var thaumic = level.getRecipeManager().byKey(id("arcane_workbench/thaumic_spikes")).orElse(null);
        expect(problems, thaumic != null && thaumic.value().getIngredients().stream().anyMatch(i -> i.test(new ItemStack(item("iron_spikes")))), "thaumic spikes do not take iron spikes");
        var voidRecipe = level.getRecipeManager().byKey(id("arcane_workbench/void_spikes")).orElse(null);
        expect(problems, voidRecipe != null && voidRecipe.value().getIngredients().stream().anyMatch(i -> i.test(new ItemStack(item("thaumic_spikes")))), "void spikes do not take thaumic spikes");
        TestSupport.done(helper, problems);
    }

    /** The eight part A research entries: cells, parents, a recipe page whose recipes exist. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_research_a(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        // name, column, row, hidden host parent (or null), our parent (or null)
        Object[][] table = {{"campfire", 3, 6, null, null}, {"brazier", 3, 8, null, "campfire"}, {"iron_spikes", 7, -6, "unlock_infusion", null},
                {"thaumic_spikes", 9, -6, "metallurgy", "iron_spikes"}, {"void_spikes", 11, -6, "base_eldritch", "thaumic_spikes"},
                {"bloody_robes", 8, -8, null, "iron_spikes"}, {"void_tools", 14, 3, "base_eldritch", null}, {"crying_obelisk", 6, -18, "infusion", null}};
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
            expect(problems, e.stages().size() == 2 && !e.stages().get(1).recipes().isEmpty(), name + " has no recipe page");
            for (var recipe : e.stages().get(1).recipes()) {
                expect(problems, level.getRecipeManager().byKey(recipe).isPresent(), name + " lists missing recipe " + recipe);
            }
        }
        IResearchEntry robes = entries.get(id("bloody_robes"));
        expect(problems, robes != null && robes.stages().get(0).warp() == 2, "bloody_robes has no warp 2");
        IResearchEntry obelisk = entries.get(id("crying_obelisk"));
        expect(problems, obelisk != null && obelisk.stages().get(0).warp() == 1, "crying_obelisk has no warp 1");
        TestSupport.done(helper, problems);
    }

    // ================================================================ part B: anvils, rods and staffs, the scythe

    private static final String[] DAMAGE_PREFIX = {"", "chipped_", "damaged_"};

    private static TBAnvilBlock anvil(TBAnvilBlock.Kind kind, int damage) {
        return TBBlocks.ANVILS.get(kind).get(damage).get();
    }

    /** Six anvil blocks with items, none in minecraft:anvil, all infusion stabilisers counting as the intact block, wear chain intact-chipped-damaged-gone. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_anvil_blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (TBAnvilBlock.Kind kind : TBAnvilBlock.Kind.values()) {
            for (int d = 0; d < 3; d++) {
                String name = DAMAGE_PREFIX[d] + kind.id + "_anvil";
                TBAnvilBlock block = anvil(kind, d);
                BlockState state = block.defaultBlockState();
                expect(problems, BuiltInRegistries.BLOCK.getKey(block).equals(id(name)) && BuiltInRegistries.ITEM.containsKey(id(name)), name + " is not registered with an item");
                expect(problems, !state.is(net.minecraft.tags.BlockTags.ANVIL), name + " is in minecraft:anvil");
                expect(problems, state.is(com.leclowndu93150.thaumaturge.registry.TTBlockTags.INFUSION_STABILISERS), name + " is not an infusion stabiliser");
                expect(problems, state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE), name + " is not mineable with a pickaxe");
                expect(problems, state.is(net.minecraft.tags.BlockTags.NEEDS_DIAMOND_TOOL) == (kind == TBAnvilBlock.Kind.VOID), name + " diamond-tool tag is wrong");
                expect(problems, kind == TBAnvilBlock.Kind.THAUMIUM ? (state.getDestroySpeed(level, BlockPos.ZERO) == 6.0F && Math.abs(block.getExplosionResistance() - 9.6F) < 0.01F)
                        : (state.getDestroySpeed(level, BlockPos.ZERO) == 12.0F && block.getExplosionResistance() == 3600000.0F), name + " hardness or resistance is wrong");
                expect(problems, state.isRandomlyTicking() == (kind == TBAnvilBlock.Kind.VOID), name + " random ticking is " + state.isRandomlyTicking());
                expect(problems, ((com.leclowndu93150.thaumaturge.api.infusion.AltarStabiliser) block).stabilisesNow(level, BlockPos.ZERO)
                        && ((com.leclowndu93150.thaumaturge.api.infusion.AltarStabiliser) block).countsAs(level, BlockPos.ZERO) == anvil(kind, 0), name + " stabiliser");
                BlockState worn = block.worn(state);
                expect(problems, d < 2 ? worn != null && worn.is(anvil(kind, d + 1)) : worn == null, name + " wears to " + worn);
            }
        }
        expect(problems, new ItemStack(anvil(TBAnvilBlock.Kind.VOID, 0)).getItem() != null && TBMenus.TYPES.size() == 2, "the menu types are not registered per kind");
        TestSupport.done(helper, problems);
    }

    private static ServerPlayer anvilPlayer(GameTestHelper helper, BlockPos at) {
        ServerPlayer player = TestSupport.player(helper, "b7a");
        player.setPos(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
        return player;
    }

    private static TBAnvilMenu menu(ServerLevel level, ServerPlayer player, BlockPos pos, TBAnvilBlock.Kind kind) {
        return new TBAnvilMenu(0, player.getInventory(), net.minecraft.world.inventory.ContainerLevelAccess.create(level, pos), kind);
    }

    private static ItemStack pickaxeWithPenalty(int penalty, int damage) {
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.set(net.minecraft.core.component.DataComponents.REPAIR_COST, penalty);
        pick.setDamageValue(damage);
        return pick;
    }

    /** The thaumium anvil: cap 60 (vanilla stops at 40), an exact repair at the cap clamps to 59, creative is never refused, the penalty never grows. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_anvil_thaumium(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        try {
            level.setBlock(pos, anvil(TBAnvilBlock.Kind.THAUMIUM, 0).defaultBlockState(), 3);
            ServerPlayer player = anvilPlayer(helper, pos);
            // the type the server tells the client to open is ours, and the client-side factory builds our menu
            TBAnvilMenu menu = menu(level, player, pos, TBAnvilBlock.Kind.THAUMIUM);
            expect(problems, menu.getType() == TBMenus.TYPES.get(TBAnvilBlock.Kind.THAUMIUM).get(), "the menu's type is not the thaumium anvil's");
            expect(problems, TBMenus.TYPES.get(TBAnvilBlock.Kind.VOID).get().create(1, player.getInventory()) instanceof TBAnvilMenu client && client.kind() == TBAnvilBlock.Kind.VOID,
                    "the client factory does not build the void menu");
            expect(problems, menu.stillValid(player), "the thaumium menu is not valid at its own anvil");
            expect(problems, !menu(level, player, pos, TBAnvilBlock.Kind.VOID).stillValid(player), "the void menu is valid at a thaumium anvil");
            // cost 46 (penalty 45 + 1 repair step): vanilla refuses at 40 and above, this anvil allows up to 59
            menu.getSlot(0).set(pickaxeWithPenalty(45, 500));
            menu.getSlot(1).set(new ItemStack(Items.DIAMOND));
            ItemStack out = menu.getSlot(2).getItem();
            expect(problems, !out.isEmpty() && menu.getCost() == 46, "a job costing 46 was refused or mispriced: cost " + menu.getCost() + ", result " + out);
            expect(problems, !out.isEmpty() && out.getOrDefault(net.minecraft.core.component.DataComponents.REPAIR_COST, 0) == 45, "the repair penalty grew to "
                    + out.getOrDefault(net.minecraft.core.component.DataComponents.REPAIR_COST, 0));
            expect(problems, !out.isEmpty() && out.getDamageValue() < 500, "the pickaxe was not repaired");
            // cost 61: refused for a survival player, allowed for creative
            menu.getSlot(0).set(pickaxeWithPenalty(60, 500));
            expect(problems, menu.getSlot(2).getItem().isEmpty(), "a job costing 61 was allowed for a survival player");
            player.getAbilities().instabuild = true;
            menu.getSlot(0).set(pickaxeWithPenalty(60, 500));
            expect(problems, !menu.getSlot(2).getItem().isEmpty() && menu.getCost() == 61, "a creative player was refused a job costing 61: cost " + menu.getCost());
            player.getAbilities().instabuild = false;
            // a rename alone at the cap clamps to 59 (vanilla's 39)
            menu.getSlot(1).set(ItemStack.EMPTY);
            menu.setItemName("Dig");
            menu.getSlot(0).set(pickaxeWithPenalty(70, 0));
            expect(problems, !menu.getSlot(2).getItem().isEmpty() && menu.getCost() == 59, "a rename at the cap is not clamped to 59: cost " + menu.getCost() + " " + menu.getSlot(2).getItem());
            // break chance: vanilla / 3 (0.04), and the block steps down by itself through the three blocks
            expect(problems, Math.abs(TBAnvilMenu.breakChance(TBAnvilBlock.Kind.THAUMIUM, TBAnvilBlock.VANILLA_BREAK_CHANCE) - 0.04F) < 1e-6F, "the thaumium break chance is not 0.04");
            wearOut(level, player, pos, TBAnvilBlock.Kind.THAUMIUM, problems);
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** Takes jobs out of the anvil until it has worn through all three blocks (the chance is small, so many takes; a cap keeps a freak run from hanging). */
    private static void wearOut(ServerLevel level, ServerPlayer player, BlockPos pos, TBAnvilBlock.Kind kind, List<String> problems) {
        for (int stage = 1; stage <= 3; stage++) {
            Block want = stage < 3 ? anvil(kind, stage) : Blocks.AIR;
            int takes = 0;
            while (level.getBlockState(pos).getBlock() == anvil(kind, stage - 1) && takes < 4000) {
                TBAnvilMenu menu = menu(level, player, pos, kind);
                player.giveExperienceLevels(100 - player.experienceLevel);
                menu.getSlot(0).set(pickaxeWithPenalty(0, 500));
                menu.getSlot(1).set(new ItemStack(Items.DIAMOND));
                ItemStack result = menu.getSlot(2).getItem();
                if (result.isEmpty()) {
                    problems.add(kind.id + " anvil: no result while wearing out");
                    return;
                }
                menu.getSlot(2).onTake(player, result);
                takes++;
            }
            expect(problems, level.getBlockState(pos).getBlock() == want, kind.id + " anvil did not reach " + want + " after " + takes + " takes, it is " + level.getBlockState(pos).getBlock());
            if (level.getBlockState(pos).getBlock() != want) {
                return;
            }
            expect(problems, takes > 0 && takes < 4000, kind.id + " anvil stage " + stage + " after " + takes + " takes");
            if (stage < 3) {
                expect(problems, level.getBlockState(pos).getValue(net.minecraft.world.level.block.AnvilBlock.FACING) != null, "the wear lost the facing");
            }
        }
    }

    /** The void anvil: every job costs 7 whatever the penalty, no cap, the penalty never grows, break chance 0.192. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_anvil_void(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        try {
            level.setBlock(pos, anvil(TBAnvilBlock.Kind.VOID, 0).defaultBlockState(), 3);
            ServerPlayer player = anvilPlayer(helper, pos);
            TBAnvilMenu menu = menu(level, player, pos, TBAnvilBlock.Kind.VOID);
            menu.getSlot(0).set(pickaxeWithPenalty(100, 500));
            menu.getSlot(1).set(new ItemStack(Items.DIAMOND));
            ItemStack out = menu.getSlot(2).getItem();
            expect(problems, !out.isEmpty() && menu.getCost() == 7, "a repair with penalty 100 does not cost a flat 7: cost " + menu.getCost() + ", result " + out);
            expect(problems, !out.isEmpty() && out.getOrDefault(net.minecraft.core.component.DataComponents.REPAIR_COST, 0) == 100, "the repair penalty changed");
            menu.getSlot(1).set(ItemStack.EMPTY);
            menu.setItemName("Void");
            menu.getSlot(0).set(new ItemStack(Items.IRON_SWORD));
            expect(problems, !menu.getSlot(2).getItem().isEmpty() && menu.getCost() == 7, "a rename does not cost a flat 7: cost " + menu.getCost());
            menu.getSlot(0).set(ItemStack.EMPTY);
            expect(problems, menu.getSlot(2).getItem().isEmpty() && menu.getCost() == 0, "an empty anvil shows a cost");
            expect(problems, Math.abs(TBAnvilMenu.breakChance(TBAnvilBlock.Kind.VOID, TBAnvilBlock.VANILLA_BREAK_CHANCE) - 0.192F) < 1e-6F, "the void break chance is not 0.192");
            wearOut(level, player, pos, TBAnvilBlock.Kind.VOID, problems);
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** D3: the void anvil steps one damage state back on a random tick, keeps its facing, an intact one stays, a thaumium one does not mend. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_anvil_void_repair(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above();
        try {
            level.setBlock(pos, anvil(TBAnvilBlock.Kind.VOID, 2).defaultBlockState().setValue(net.minecraft.world.level.block.AnvilBlock.FACING, Direction.EAST), 3);
            level.getBlockState(pos).randomTick(level, pos, level.getRandom());
            expect(problems, level.getBlockState(pos).is(anvil(TBAnvilBlock.Kind.VOID, 1)), "a damaged void anvil did not become chipped: " + level.getBlockState(pos));
            expect(problems, level.getBlockState(pos).getValue(net.minecraft.world.level.block.AnvilBlock.FACING) == Direction.EAST, "the repair lost the facing");
            level.getBlockState(pos).randomTick(level, pos, level.getRandom());
            expect(problems, level.getBlockState(pos).is(anvil(TBAnvilBlock.Kind.VOID, 0)), "a chipped void anvil did not become intact");
            level.getBlockState(pos).randomTick(level, pos, level.getRandom());
            expect(problems, level.getBlockState(pos).is(anvil(TBAnvilBlock.Kind.VOID, 0)), "an intact void anvil changed");
            level.setBlock(pos, anvil(TBAnvilBlock.Kind.THAUMIUM, 1).defaultBlockState(), 3);
            level.getBlockState(pos).randomTick(level, pos, level.getRandom());
            expect(problems, level.getBlockState(pos).is(anvil(TBAnvilBlock.Kind.THAUMIUM, 1)), "a chipped thaumium anvil mended itself");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the wand rods and staffs

    /** The four rods and their items: capacity, craft cost, staff flag, recharge, research gate; a wand or staff built on each holds 80/160/200/400, and the assembly recipes exist. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_rods(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Object[][] table = {{"thaumium_wand_rod", "thaumium", 80, 6, false, "rod_thaumium"}, {"void_wand_rod", "void", 160, 16, false, "rod_void"},
                {"thaumium_staff_rod", "thaumium_staff", 200, 15, true, null}, {"void_staff_rod", "void_staff", 400, 40, true, null}};
        for (Object[] row : table) {
            String itemName = (String) row[0];
            ResourceLocation rodId = id((String) row[1]);
            WandRod rod = TTWandParts.rods().get(rodId);
            if (rod == null) {
                problems.add("rod " + rodId + " is not registered on the wand rod registry");
                continue;
            }
            expect(problems, rod.capacity() == (int) row[2] && rod.craftCost() == (int) row[3], rodId + " capacity " + rod.capacity() + " cost " + rod.craftCost());
            expect(problems, rod.staff() == (boolean) row[4] && !rod.runes() && !rod.glow(), rodId + " staff/runes/glow flags");
            expect(problems, rod.onUpdate() instanceof com.leclowndu93150.thaumaturge.content.wands.WandRodPrimalOnUpdate, rodId + " does not recharge every primal");
            ResourceLocation gate = rod.assemblyResearch();
            ResourceLocation want = row[5] == null ? ResourceLocation.fromNamespaceAndPath(TT, "staves") : id((String) row[5]);
            expect(problems, want.equals(gate), rodId + " is gated on " + gate + ", expected " + want);
            Item item = item(itemName);
            expect(problems, item instanceof com.leclowndu93150.thaumaturge.content.wands.ItemWandRod r && r.rod() == rod, itemName + " is not the item of " + rodId);
            ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), rod, false);
            WandVisHelper.fill(wand);
            expect(problems, WandVisHelper.getMaxVis(wand) == (int) row[2] * 100, rodId + " wand holds " + WandVisHelper.getMaxVis(wand) / 100 + " vis");
            expect(problems, ((ItemWand) wand.getItem()).isStaff(wand) == (boolean) row[4], rodId + " wand isStaff is wrong");
            final String key = rodId.getNamespace() + "_" + rodId.getPath();
            boolean assembly = level.getRecipeManager().getRecipes().stream().anyMatch(h -> h.id().getPath().startsWith("wand/assembly/") && h.id().getPath().endsWith(key));
            expect(problems, assembly, "no wand assembly recipe for " + rodId + " was generated");
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the scythe

    private static Creeper floater(ServerLevel level, double x, double y, double z) {
        Creeper creeper = EntityType.CREEPER.create(level);
        creeper.moveTo(x, y, z, 0.0F, 0.0F);
        creeper.setNoAi(true);
        creeper.setNoGravity(true);
        creeper.setPersistenceRequired();
        level.addFreshEntity(creeper);
        return creeper;
    }

    /** Attributes, uses, rarity, warp, mending, enchantability, and the pulse chain: every mob of a cluster once, none out of reach, no non-enemy, no player. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_scythe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            ItemStack scythe = new ItemStack(item("herobrines_scythe"));
            expect(problems, scythe.getMaxDamage() == 1561 && scythe.getMaxStackSize() == 1, "the scythe is not 1561 uses, stack 1");
            expect(problems, scythe.getRarity() == Rarity.UNCOMMON, "the scythe is not uncommon");
            expect(problems, scythe.getItem() instanceof net.minecraft.world.item.SwordItem, "the scythe is not a sword");
            expect(problems, modifierValue(scythe, Attributes.ATTACK_DAMAGE, AttributeModifier.Operation.ADD_VALUE) == 14.5D, "the attack damage modifier is not +14.5");
            expect(problems, Math.abs(modifierValue(scythe, Attributes.ATTACK_SPEED, AttributeModifier.Operation.ADD_VALUE) - dev.movingcastle.thaumicbases.item.HerobrinesScytheItem.ATTACK_SPEED) < 1e-6 && Math.abs(4.0D + dev.movingcastle.thaumicbases.item.HerobrinesScytheItem.ATTACK_SPEED - 0.8D) < 1e-6, "the attack speed is not 0.8 a second (user, 2026-11-29)");
            expect(problems, Math.abs(modifierValue(scythe, Attributes.MOVEMENT_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) - 0.5D) < 1e-6, "the movement speed is not x1.5");
            ServerPlayer player = TestSupport.player(helper, "b7s");
            expect(problems, scythe.getItem() instanceof IWarpingGear gear && gear.warp(scythe, player) == 3, "the scythe does not carry warp 3");
            var enchants = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            expect(problems, scythe.supportsEnchantment(enchants.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS))
                    && scythe.supportsEnchantment(enchants.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.FIRE_ASPECT))
                    && scythe.supportsEnchantment(enchants.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING)), "the scythe does not take sharpness, fire aspect and mending");
            scythe.setDamageValue(10);
            player.tickCount = 41;
            scythe.getItem().inventoryTick(scythe, level, player, 0, false);
            expect(problems, scythe.getDamageValue() == 10, "the scythe mended off the 20-tick beat");
            player.tickCount = 40;
            scythe.getItem().inventoryTick(scythe, level, player, 0, false);
            expect(problems, scythe.getDamageValue() == 9, "the scythe did not mend one use on the beat");
            // the chain: five creepers 2 blocks apart (each within 7 of the next), one 10 blocks above all, a cow among them, a second player
            double y = centre.getY() + 2.0D;
            List<Creeper> cluster = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                cluster.add(floater(level, centre.getX() - 3 + 2 * i + 0.5D, y, centre.getZ() + 0.5D));
            }
            Creeper far = floater(level, centre.getX() + 0.5D, y + 10.0D, centre.getZ() + 0.5D);
            Cow cow = cow(level, centre.above());
            cow.setNoAi(true);
            ServerPlayer bystander = TestSupport.player(helper, "b7b");
            bystander.setPos(centre.getX() + 0.5D, y, centre.getZ() + 1.5D);
            float bystanderHealth = bystander.getHealth();
            int pulses = HerobrinesScytheItem.chain(player, cluster.get(0), 1.0F);
            expect(problems, pulses >= 1 && pulses <= 5, "the chain landed " + pulses + " pulses on a cluster of five (it may hop back to the first and end early, as the original)");
            for (int i = 1; i < 5; i++) {
                float taken = cluster.get(i).getMaxHealth() - cluster.get(i).getHealth();
                expect(problems, Math.abs(taken) < 0.01F || Math.abs(taken - 1.0F) < 0.01F, "cluster mob " + i + " took " + taken + ", want none or one pulse of 1");
            }
            expect(problems, far.getHealth() == far.getMaxHealth(), "a creeper out of reach was hit");
            expect(problems, cow.getHealth() == cow.getMaxHealth(), "the chain hit a cow (not an enemy)");
            expect(problems, bystander.getHealth() == bystanderHealth, "the chain hit a player");
            // the whole route: a hit with the scythe in hand starts the chain and every pulse deals the main hit's damage
            for (Creeper c : cluster) {
                c.setHealth(c.getMaxHealth());
                c.invulnerableTime = 0;
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("herobrines_scythe")));
            player.setPos(centre.getX() - 3 + 0.5D, y, centre.getZ() - 1.5D);
            player.attack(cluster.get(0));
            float lost = cluster.get(0).getMaxHealth() - cluster.get(0).getHealth();
            expect(problems, lost > 0.0F, "the main hit did no damage");
            for (int i = 1; i < 5; i++) {
                float got = cluster.get(i).getMaxHealth() - cluster.get(i).getHealth();
                expect(problems, got < 0.01F || Math.abs(got - lost) < 0.01F,
                        "pulse " + i + " dealt " + (cluster.get(i).getMaxHealth() - cluster.get(i).getHealth()) + ", the main hit " + lost);
            }
            expect(problems, far.getHealth() == far.getMaxHealth() && cow.getHealth() == cow.getMaxHealth(), "the route hit a creeper out of reach or the cow");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- recipes and research (part B)

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_recipes_b(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        gated(level, problems, "arcane_workbench/thaumium_wand_rod", "rod_thaumium");
        makes(level, problems, "arcane_workbench/thaumium_wand_rod", item("thaumium_wand_rod"));
        gated(level, problems, "infusion/void_wand_rod", "rod_void");
        makes(level, problems, "infusion/void_wand_rod", item("void_wand_rod"));
        gated(level, problems, "arcane_workbench/thaumium_anvil", "thaumium_anvil");
        makes(level, problems, "arcane_workbench/thaumium_anvil", item("thaumium_anvil"));
        gated(level, problems, "infusion/void_anvil", "void_anvil");
        makes(level, problems, "infusion/void_anvil", item("void_anvil"));
        gated(level, problems, "infusion/herobrines_scythe", "herobrines_scythe");
        makes(level, problems, "infusion/herobrines_scythe", item("herobrines_scythe"));
        for (String staff : List.of("thaumium_staff_rod", "void_staff_rod")) {
            var holder = level.getRecipeManager().byKey(id("arcane_workbench/" + staff)).orElse(null);
            expect(problems, holder != null && holder.value().getResultItem(level.registryAccess()).is(item(staff)), staff + " recipe is missing or makes the wrong item");
            if (holder != null && holder.value() instanceof ResearchGated g && g.researchGate().isPresent()) {
                expect(problems, g.researchGate().get().entry().equals(ResourceLocation.fromNamespaceAndPath(TT, "staves")), staff + " is not gated on the host's staves entry");
            } else {
                problems.add(staff + " recipe is not research gated");
            }
        }
        var voidAnvil = level.getRecipeManager().byKey(id("infusion/void_anvil")).orElse(null);
        expect(problems, voidAnvil != null && voidAnvil.value() instanceof com.leclowndu93150.thaumaturge.content.infusion.InfusionRecipe r && r.catalyst().test(new ItemStack(anvil(TBAnvilBlock.Kind.THAUMIUM, 2)))
                && r.components().size() == 5,
                "the void anvil's catalyst does not take a damaged thaumium anvil");
        var scythe = level.getRecipeManager().byKey(id("infusion/herobrines_scythe")).orElse(null);
        expect(problems, scythe != null && scythe.value() instanceof com.leclowndu93150.thaumaturge.content.infusion.InfusionRecipe r2
                && r2.catalyst().test(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "void_hoe")))) && r2.components().size() == 4,
                "the scythe's catalyst is not the void hoe");
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b7_research_b(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {{"rod_thaumium", 9, 2, "metallurgy", null}, {"rod_void", 12, 2, "base_eldritch", "rod_thaumium"},
                {"thaumium_anvil", 9, 4, "metallurgy", null}, {"void_anvil", 12, 4, "base_eldritch", "thaumium_anvil"}, {"herobrines_scythe", 15, 1, "base_eldritch", null}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath(TT, (String) row[3])) && p.inherit()),
                    name + " parents " + e.parents() + " lack the hidden host parent " + row[3]);
            if (row[4] != null) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(id((String) row[4])) && !p.inherit()), name + " parents " + e.parents());
            }
            expect(problems, e.stages().size() == 2 && !e.stages().get(1).recipes().isEmpty(), name + " has no recipe page");
            for (var recipe : e.stages().get(1).recipes()) {
                expect(problems, level.getRecipeManager().byKey(recipe).isPresent(), name + " lists missing recipe " + recipe);
            }
        }
        // the rod entries carry the staff recipe too (F6)
        for (String[] row : new String[][]{{"rod_thaumium", "arcane_workbench/thaumium_staff_rod"}, {"rod_void", "arcane_workbench/void_staff_rod"}}) {
            IResearchEntry e = entries.get(id(row[0]));
            expect(problems, e != null && e.stages().get(1).recipes().contains(id(row[1])), row[0] + " has no staff recipe page");
        }
        expect(problems, entries.get(id("void_anvil")).stages().get(0).warp() == 2, "void_anvil has no warp 2");
        expect(problems, entries.get(id("herobrines_scythe")).stages().get(0).warp() == 4, "herobrines_scythe has no warp 4");
        TestSupport.done(helper, problems);
    }
}
