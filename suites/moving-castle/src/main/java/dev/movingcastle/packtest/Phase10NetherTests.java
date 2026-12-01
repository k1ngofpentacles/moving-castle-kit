package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.TCConfig;
import dev.movingcastle.thaumicconcilium.compat.witchery.NetherPair;
import dev.movingcastle.thaumicconcilium.entity.ChortSpit;
import dev.movingcastle.thaumicconcilium.entity.mob.Chort;
import dev.movingcastle.thaumicconcilium.entity.mob.ChortAttackGoal;
import dev.movingcastle.thaumicconcilium.entity.mob.ImpDealTargetGoal;
import dev.movingcastle.thaumicconcilium.entity.mob.SloppyAlchemist;
import dev.movingcastle.thaumicconcilium.entity.mob.SloppyAlchemistChargeGoal;
import java.lang.reflect.Constructor;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 10-1: the Chort, the Sloppy Alchemist and the imp pact (only with Just Another Witchery Remake). Every test skips cleanly
 * when {@code witchery} is not loaded (run it with {@code PACKTEST_EXTRA_ROOTS=witchery,witchery_forbidden_magic,witchery_dynamic_trees}
 * to exercise them). Batch {@code phase10_nether}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase10NetherTests {
    private static final String BATCH = "phase10_nether";

    private Phase10NetherTests() {
    }

    private static boolean skip(GameTestHelper helper) {
        if (ModList.get().isLoaded("witchery")) {
            return false;
        }
        System.out.println("[" + BATCH + "] witchery not loaded: skipped");
        helper.succeed();
        return true;
    }

    private static ResourceLocation tc(String path) {
        return ResourceLocation.fromNamespaceAndPath("thaumicconcilium", path);
    }

    private static Chort chort(GameTestHelper helper) {
        return NetherPair.CHORT.get().create(helper.getLevel());
    }

    private static SloppyAlchemist alchemist(GameTestHelper helper) {
        return NetherPair.SLOPPY_ALCHEMIST.get().create(helper.getLevel());
    }

    private static void at(Entity e, GameTestHelper helper, double x, double y, double z) {
        Vec3 p = helper.absoluteVec(new Vec3(x, y, z));
        e.moveTo(p.x, p.y, p.z, 0.0F, 0.0F);
    }

    private static void near(String what, double actual, double expected, double tol, List<String> problems) {
        if (Math.abs(actual - expected) > tol) {
            problems.add(what + " is " + actual + " (expected " + expected + ")");
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void attributes_and_sizes(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        Chort chort = chort(helper);
        SloppyAlchemist alchemist = alchemist(helper);
        for (var mob : new net.minecraft.world.entity.LivingEntity[] {chort, alchemist}) {
            near(mob.getType() + " follow range", mob.getAttributeValue(Attributes.FOLLOW_RANGE), 32.0, 0.001, problems);
            near(mob.getType() + " speed", mob.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.28, 0.001, problems);
            near(mob.getType() + " health", mob.getAttributeValue(Attributes.MAX_HEALTH), 25.0, 0.001, problems);
            near(mob.getType() + " attack", mob.getAttributeValue(Attributes.ATTACK_DAMAGE), 8.0, 0.001, problems);
            if (!mob.getType().fireImmune() || mob.getType().getCategory() != MobCategory.MONSTER) {
                problems.add(mob.getType() + " should be a fire-immune monster");
            }
        }
        near("chort voice pitch", chort.getVoicePitch(), 0.5, 0.0001, problems);
        near("alchemist step height", alchemist.getAttributeValue(Attributes.STEP_HEIGHT), 1.0, 0.001, problems);
        near("alone width", alchemist.getDimensions(alchemist.getPose()).width(), 0.5, 0.001, problems);
        near("alone height", alchemist.getDimensions(alchemist.getPose()).height(), 1.8, 0.001, problems);
        chort.startRiding(alchemist, true);
        alchemist.refreshDimensions();
        near("ridden width", alchemist.getDimensions(alchemist.getPose()).width(), 1.0, 0.001, problems);
        near("ridden height", alchemist.getDimensions(alchemist.getPose()).height(), 0.8, 0.001, problems);
        near("ride height", SloppyAlchemist.RIDE_HEIGHT, 0.3, 0.001, problems);        chort.stopRiding();
        near("size after the rider leaves", alchemist.getDimensions(alchemist.getPose()).height(), 1.8, 0.001, problems);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void spawn_hook_mounts_a_chort(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        SloppyAlchemist alchemist = alchemist(helper);
        at(alchemist, helper, 2, 2, 2);
        // In a full run other tests' fake players stand far away: a despawnable monster more than 128 blocks from the nearest
        // player is removed on its first tick (Mob.checkDespawn), before aiStep can set wasFreed. Alone there is no player at all.
        alchemist.setPersistenceRequired();
        alchemist.finalizeSpawn(level, level.getCurrentDifficultyAt(alchemist.blockPosition()), MobSpawnType.NATURAL, null);
        if (alchemist.getFirstPassenger() instanceof Chort rider) {
            rider.setPersistenceRequired();
        }
        // as /summon, spawn eggs and spawners do: fails on a duplicate UUID if the hook added the Chort itself
        if (!level.tryAddFreshEntityWithPassengers(alchemist)) {
            problems.add("the alchemist and its Chort could not be added together (duplicate UUID)");
        }
        if (!(alchemist.getFirstPassenger() instanceof Chort chort)) {
            problems.add("no Chort on the alchemist's back after finalizeSpawn");
        } else {
            if (chort.level() != level || chort.isRemoved()) {
                problems.add("the Chort is not in the world");
            }
            if (alchemist.getBbHeight() > 0.81F || alchemist.getBbWidth() < 0.99F) {
                problems.add("the ridden alchemist's box is " + alchemist.getBbWidth() + " x " + alchemist.getBbHeight());
            }
        }
        awaitFreed(helper, alchemist, problems, 0);
    }

    /** wasFreed is set in SloppyAlchemist.aiStep, which a busy server may not have run by a fixed delay: poll each tick, up to 40. */
    private static void awaitFreed(GameTestHelper helper, SloppyAlchemist alchemist, List<String> problems, int waited) {
        if (alchemist.wasFreed || waited >= 40) {
            if (!alchemist.wasFreed) {
                problems.add("wasFreed was not set while ridden");
            }
            alchemist.discard();
            if (alchemist.getFirstPassenger() != null) {
                alchemist.getFirstPassenger().discard();
            }
            TestSupport.done(helper, problems);
            return;
        }
        helper.runAfterDelay(1, () -> awaitFreed(helper, alchemist, problems, waited + 1));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void freed_and_unfreed_interaction(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "p10n");
        // not freed: he vanishes, nothing is given
        SloppyAlchemist alchemist = alchemist(helper);
        at(alchemist, helper, 2, 2, 2);
        helper.getLevel().addFreshEntity(alchemist);
        alchemist.interact(player, InteractionHand.MAIN_HAND);
        if (!alchemist.isRemoved()) {
            problems.add("the unfreed alchemist stayed");
        }
        if (!player.getInventory().isEmpty()) {
            problems.add("the unfreed alchemist gave something: " + player.getInventory().items);
        }
        // freed: a reward of 1-3 demon's blood or bottles of blood, then he vanishes
        for (int round = 0; round < 12; round++) {
            player.getInventory().clearContent();
            SloppyAlchemist freed = alchemist(helper);
            at(freed, helper, 2, 2, 2);
            freed.wasFreed = true;
            helper.getLevel().addFreshEntity(freed);
            freed.interact(player, InteractionHand.MAIN_HAND);
            if (!freed.isRemoved()) {
                problems.add("the freed alchemist stayed");
            }
            ItemStack got = ItemStack.EMPTY;
            for (ItemStack s : player.getInventory().items) {
                if (!s.isEmpty()) {
                    got = s;
                }
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(got.getItem());
            boolean idOk = id.equals(SloppyAlchemist.DEMONS_BLOOD) || id.equals(SloppyAlchemist.BOTTLE_OF_BLOOD);
            if (got.isEmpty() || !idOk || got.getCount() < 1 || got.getCount() > 3) {
                problems.add("freed reward is " + got + " (expected 1-3 witchery:demons_blood or bottle_of_blood)");
            }
        }
        // a full inventory: the reward drops with a pickup delay
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            player.getInventory().items.set(i, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE_WALL, 1));
        }
        SloppyAlchemist full = alchemist(helper);
        at(full, helper, 2, 2, 2);
        full.wasFreed = true;
        helper.getLevel().addFreshEntity(full);
        full.interact(player, InteractionHand.MAIN_HAND);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, full.getBoundingBox().inflate(3.0));
        if (drops.isEmpty()) {
            problems.add("with a full inventory the reward was not dropped");
        } else if (!drops.get(0).hasPickUpDelay()) {
            problems.add("the dropped reward has no pickup delay");
        }
        drops.forEach(Entity::discard);
        // ridden: the click does nothing
        SloppyAlchemist ridden = alchemist(helper);
        at(ridden, helper, 2, 2, 2);
        Chort rider = chort(helper);
        helper.getLevel().addFreshEntity(rider);
        rider.startRiding(ridden, true);
        helper.getLevel().addFreshEntity(ridden);
        ridden.interact(player, InteractionHand.MAIN_HAND);
        if (ridden.isRemoved()) {
            problems.add("a ridden alchemist vanished on a click");
        }
        ridden.discard();
        rider.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void spit_volley(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer target = TestSupport.player(helper, "p10s");
        Chort chort = chort(helper);
        at(chort, helper, 2, 2, 2);
        at(target, helper, 8, 2, 2);
        level.addFreshEntity(chort);
        chort.setTarget(target);
        ChortAttackGoal goal = new ChortAttackGoal(chort);
        if (!goal.canUse()) {
            problems.add("the goal does not start with a target at 6 blocks");
        }
        goal.start();
        java.util.function.Supplier<List<ChortSpit>> spits = () -> level.getEntitiesOfClass(ChortSpit.class, chort.getBoundingBox().inflate(64.0));
        goal.tick();
        List<ChortSpit> first = spits.get();
        if (first.size() != 3) {
            problems.add("the first volley is " + first.size() + " spits (expected 3)");
        }
        for (ChortSpit s : first) {
            near("spit speed", s.getDeltaMovement().length(), 1.8, 0.1, problems);
            if (s.getOwner() != chort) {
                problems.add("a spit's owner is " + s.getOwner());
            }
        }
        first.forEach(Entity::discard);
        for (int i = 0; i < 40; i++) {
            goal.tick();
        }
        if (!spits.get().isEmpty()) {
            problems.add("spat again within the 40 ticks");
        }
        goal.tick();
        if (spits.get().size() != 3) {
            problems.add("the second volley is " + spits.get().size() + " spits (expected 3, 41 ticks after the first)");
        }
        spits.get().forEach(Entity::discard);
        // out of range: 20 blocks
        at(target, helper, 22, 2, 2);
        if (goal.canUse() && chort.distanceToSqr(target) > 256.0) {
            problems.add("the goal starts beyond 16 blocks");
        }
        chort.discard();
        TestSupport.done(helper, problems);
    }

    /** Posts a witchery ImpEvents.Interact for the player (built by reflection: the pack test does not compile against witchery). */
    private static Event interact(GameTestHelper helper, ServerPlayer player, boolean cancelled) throws ReflectiveOperationException {
        Class<?> cls = Class.forName("dev.sterner.witchery.core.api.event.ImpEvents$Interact");
        Constructor<?> ctor = cls.getConstructors()[0];
        EntityType<?> imp = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("witchery", "imp"));
        Entity impEntity = imp.create(helper.getLevel());
        Event event = (Event) ctor.newInstance(impEntity, player, InteractionHand.MAIN_HAND);
        if (cancelled) {
            ((ICancellableEvent) event).setCanceled(true);
        }
        NeoForge.EVENT_BUS.post(event);
        return event;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void imp_pact_starts_and_never_cancels(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "p10p");
        var ticks = dev.movingcastle.thaumicconcilium.compat.witchery.ImpPact.TICKS.get();
        try {
            if (player.hasData(ticks)) {
                problems.add("a fresh player already has a pact");
            }
            // (not asserted: the Forbidden Magic add-on cancels the event itself to open its soul trading; ours is just
            // start(player) and never calls setCanceled)
            interact(helper, player, false);
            int expected = TCConfig.impPactTime();
            if (!player.hasData(ticks) || player.getData(ticks) != expected) {
                problems.add("the pact is " + (player.hasData(ticks) ? player.getData(ticks) : "absent") + " (expected the config's " + expected + ")");
            }
            if (expected != 72000) {
                problems.add("the config default is " + expected + " (expected 72000)");
            }
            // a cancelled interaction (the soul trading add-on's) still starts it; we do not un-cancel it
            player.removeData(ticks);
            Event cancelled = interact(helper, player, true);
            if (!((ICancellableEvent) cancelled).isCanceled()) {
                problems.add("our listener un-cancelled the event");
            }
            if (!player.hasData(ticks) || player.getData(ticks) != expected) {
                problems.add("a cancelled interaction did not start the pact");
            }
            // the countdown: one per tick, the data goes away at 0
            player.setData(ticks, 2);
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            if (player.getData(ticks) != 1) {
                problems.add("one tick left " + player.getData(ticks) + " (expected 1)");
            }
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            if (player.hasData(ticks)) {
                problems.add("the pact data is still there at 0");
            }
        } catch (ReflectiveOperationException e) {
            problems.add("could not post ImpEvents.Interact: " + e);
        }
        TestSupport.done(helper, problems);
    }

    /** 10-1b: the alchemist's research entry loads with Witchery (hidden, child of 'fallen') and is absent without it. */
    @GameTest(template = "empty", batch = BATCH)
    public static void alchemist_research_entry(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var research = helper.getLevel().registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var entry = research.get(tc("sloppy_alchemist"));
        if (ModList.get().isLoaded("witchery")) {
            if (entry == null) {
                problems.add("research sloppy_alchemist missing with witchery");
            } else if (!entry.hasMeta(com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta.HIDDEN)) {
                problems.add("research sloppy_alchemist is not hidden");
            }
            if (research.get(tc("fallen")) == null) {
                problems.add("research fallen missing");
            }
        } else if (entry != null) {
            problems.add("research sloppy_alchemist present without witchery");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pact_players_are_not_targeted(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "p10t");
        var ticks = dev.movingcastle.thaumicconcilium.compat.witchery.ImpPact.TICKS.get();
        Chort chort = chort(helper);
        SloppyAlchemist alchemist = alchemist(helper);
        at(chort, helper, 2, 2, 2);
        at(alchemist, helper, 2, 2, 3);
        at(player, helper, 5, 2, 2);
        helper.getLevel().addFreshEntity(chort);
        helper.getLevel().addFreshEntity(alchemist);
        ImpDealTargetGoal chortGoal = new ImpDealTargetGoal(chort);
        ImpDealTargetGoal alchemistGoal = new ImpDealTargetGoal(alchemist);
        if (!chortGoal.allows(player) || !alchemistGoal.allows(player)) {
            problems.add("a player without a pact is not a target");
        }
        if (chort.chatCooldown != 0) {
            problems.add("the pact line was said to a player without a pact");
        }
        player.setData(ticks, 100);
        if (chortGoal.allows(player) || alchemistGoal.allows(player)) {
            problems.add("a player with a pact is a target");
        }
        if (chort.chatCooldown != Chort.PACT_LINE_COOLDOWN || Chort.PACT_LINE_COOLDOWN != 1200) {
            problems.add("the pact line did not set the 1200-tick cooldown: " + chort.chatCooldown);
        }
        chort.chatCooldown = 77;
        chortGoal.allows(player);
        if (chort.chatCooldown != 77) {
            problems.add("the line was said again during its cooldown");
        }
        // a player who hit the mob is let alone as well, pact or none (the original's rule)
        player.removeData(ticks);
        chort.setLastHurtByMob(player);
        if (chortGoal.allows(player)) {
            problems.add("the player who hit the Chort is a target");
        }
        // beyond the follow range nothing happens (no line to a far player)
        chort.setLastHurtByMob(null);
        player.setData(ticks, 100);
        chort.chatCooldown = 0;
        at(player, helper, 60, 2, 2);
        if (chortGoal.allows(player) || chort.chatCooldown != 0) {
            problems.add("a far player was considered or told the line");
        }
        // the Chort's tick counts the cooldown down
        chort.chatCooldown = 3;
        chort.aiStep();
        if (chort.chatCooldown != 2) {
            problems.add("aiStep left the cooldown at " + chort.chatCooldown);
        }
        chort.discard();
        alchemist.discard();
        player.removeData(ticks);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void alchemist_charge(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        net.minecraft.world.entity.monster.Zombie target = EntityType.ZOMBIE.create(level);
        target.setNoAi(true);
        SloppyAlchemist alchemist = alchemist(helper);
        Chort rider = chort(helper);
        at(alchemist, helper, 2, 2, 2);
        at(rider, helper, 2, 2, 2);
        at(target, helper, 3, 2, 2);   // one block away: in reach of the ram
        level.addFreshEntity(target);
        level.addFreshEntity(alchemist);
        level.addFreshEntity(rider);
        rider.startRiding(alchemist, true);
        alchemist.setTarget(target);
        SloppyAlchemistChargeGoal goal = new SloppyAlchemistChargeGoal(alchemist, 0.22, 1.1, 60, 16.0F);
        if (!goal.canUse()) {
            problems.add("the charge goal does not start while ridden with a target");
        }
        goal.start();
        goal.tick();
        Vec3 evade = alchemist.getDeltaMovement();
        near("evade speed", Math.hypot(evade.x, evade.z), 0.22, 0.12, problems);
        if (evade.x > 0.0) {
            problems.add("he evades towards the target (x " + evade.x + ")");
        }
        for (int i = 1; i < 60; i++) {
            goal.tick();
        }
        goal.tick();   // the 61st tick: wind-up has begun, standing still
        near("wind-up speed", Math.hypot(alchemist.getDeltaMovement().x, alchemist.getDeltaMovement().z), 0.0, 0.0001, problems);
        float before = target.getHealth();
        for (int i = 1; i < SloppyAlchemistChargeGoal.WINDUP_TICKS; i++) {
            goal.tick();
        }
        goal.tick();   // the ram tick: moves at 1.1 and, one block away, hits
        near("ram speed", Math.hypot(alchemist.getDeltaMovement().x, alchemist.getDeltaMovement().z), 1.1, 0.01, problems);
        if (target.getHealth() >= before) {
            problems.add("the ram did not hurt the target (" + before + " -> " + target.getHealth() + ")");
        }
        Vec3 kb = target.getDeltaMovement();
        if (kb.y < 0.6 || Math.hypot(kb.x, kb.z) < 2.0) {
            problems.add("the ram's knockback is " + kb + " (expected about 2.5 sideways, 0.65 up)");
        }
        goal.stop();
        // without the rider the goal does not start
        rider.stopRiding();
        if (goal.canUse()) {
            problems.add("the charge goal starts without a rider");
        }
        rider.discard();
        alchemist.discard();
        target.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void data_resolves(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        // loot: the Chort's table as the original's roll (foul fume / exhale x0-3, else one mandrake root)
        LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, tc("entities/chort")));
        if (table == LootTable.EMPTY) {
            problems.add("thaumicconcilium:entities/chort did not load");
        } else {
            Chort chort = chort(helper);
            at(chort, helper, 2, 2, 2);
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, chort)
                    .withParameter(LootContextParams.ORIGIN, chort.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            java.util.Set<String> seen = new java.util.TreeSet<>();
            int roots = 0;
            for (int i = 0; i < 400; i++) {
                for (ItemStack s : table.getRandomItems(params)) {
                    if (s.isEmpty()) {
                        continue;   // a count rolled 0 (the original's nextInt(4) can be 0)
                    }
                    String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
                    seen.add(id);
                    if (id.equals("witchery:mandrake_root")) {
                        roots++;
                        if (s.getCount() != 1) {
                            problems.add("mandrake root count " + s.getCount());
                        }
                    } else if (s.getCount() < 1 || s.getCount() > 3) {
                        problems.add(id + " count " + s.getCount());
                    }
                }
            }
            if (!seen.equals(java.util.Set.of("witchery:foul_fume", "witchery:exhale_of_the_horned_one", "witchery:mandrake_root"))) {
                problems.add("the Chort dropped " + seen);
            }
            if (roots < 80 || roots > 240) {   // 40 percent of 400, loosely
                problems.add("mandrake roots in 400 kills: " + roots + " (expected about 160)");
            }
            chort.discard();
        }
        // the reward and drop items exist
        for (ResourceLocation id : List.of(SloppyAlchemist.DEMONS_BLOOD, SloppyAlchemist.BOTTLE_OF_BLOOD,
                ResourceLocation.fromNamespaceAndPath("witchery", "foul_fume"),
                ResourceLocation.fromNamespaceAndPath("witchery", "exhale_of_the_horned_one"),
                ResourceLocation.fromNamespaceAndPath("witchery", "mandrake_root"))) {
            if (!BuiltInRegistries.ITEM.containsKey(id)) {
                problems.add("missing item " + id);
            }
        }
        // spawn: the alchemist is in the Nether biomes' monster list (weight 5, group 1-1), not in the overworld's; the Chort is not
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Biome nether = biomes.get(ResourceLocation.withDefaultNamespace("nether_wastes"));
        Biome plains = biomes.get(ResourceLocation.withDefaultNamespace("plains"));
        var entries = nether.getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        var mine = entries.stream().filter(e -> e.type == NetherPair.SLOPPY_ALCHEMIST.get()).toList();
        if (mine.size() != 1 || mine.get(0).getWeight().asInt() != TCConfig.sloppyAlchemistSpawnWeight() || mine.get(0).minCount != 1 || mine.get(0).maxCount != 1) {
            problems.add("Nether spawner entries: " + mine.stream().map(e -> e.getWeight() + " " + e.minCount + "-" + e.maxCount).toList());
        }
        if (TCConfig.sloppyAlchemistSpawnWeight() != 5) {
            problems.add("spawn weight default " + TCConfig.sloppyAlchemistSpawnWeight());
        }
        if (entries.stream().anyMatch(e -> e.type == NetherPair.CHORT.get())) {
            problems.add("the Chort spawns on its own");
        }
        if (plains.getMobSettings().getMobs(MobCategory.MONSTER).unwrap().stream().anyMatch(e -> e.type == NetherPair.SLOPPY_ALCHEMIST.get())) {
            problems.add("the alchemist spawns in plains");
        }
        // scan aspects
        for (String mob : List.of("chort", "sloppy_alchemist")) {
            var holder = NetherPair.CHORT.get().builtInRegistryHolder();
            var type = BuiltInRegistries.ENTITY_TYPE.get(tc(mob));
            var list = type.builtInRegistryHolder().getData(com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps.ENTITY_ASPECTS);
            if (list == null || list.isEmpty()) {
                problems.add(mob + " has no scan aspects");
            }
        }
        // eggs
        for (String egg : List.of("chort_spawn_egg", "sloppy_alchemist_spawn_egg")) {
            if (!BuiltInRegistries.ITEM.containsKey(tc(egg))) {
                problems.add("missing " + egg);
            }
        }
        TestSupport.done(helper, problems);
    }
}
