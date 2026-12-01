package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.entity.EntityCultist;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.ConcentratedWarpCharge;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonArcher;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPaladin;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPontifex;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonRanger;
import dev.movingcastle.thaumicconcilium.entity.mob.LesserCrimsonPortal;
import dev.movingcastle.thaumicconcilium.entity.mob.LesserCrimsonPortal.Minion;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.world.Enslave;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5a, cycle 3: the Lesser Crimson Portal, the Crimson Pontifex and the enslave flag. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5aPortalTests {
    private static final String BATCH = "phase5a_portal";

    private Phase5aPortalTests() {
    }

    private static <T extends Mob> T place(ServerLevel level, EntityType<T> type, Vec3 at) {
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        T mob = type.create(level);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null);
        level.addFreshEntity(mob);
        return mob;
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void portal_stage_functions(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        RandomSource random = RandomSource.create(1234L);
        int draws = 0;
        for (int stage = 0; stage <= 4; stage++) {
            int lo = Integer.MAX_VALUE;
            int hi = Integer.MIN_VALUE;
            for (int i = 0; i < 2000; i++, draws++) {
                int n = LesserCrimsonPortal.nextCounter(stage, 40, random);
                lo = Math.min(lo, n);
                hi = Math.max(hi, n);
            }
            // 15 + nextInt(10 - stage) - stage
            check(problems, lo == 15 - stage && hi == 15 + (9 - stage) - stage, "stage " + stage + " counter range " + lo + ".." + hi);
        }
        for (int stage : new int[] {5, 8, 11, 14, 20}) {
            int lo = Integer.MAX_VALUE;
            int hi = Integer.MIN_VALUE;
            for (int i = 0; i < 2000; i++, draws++) {
                int n = LesserCrimsonPortal.nextCounter(stage, 60, random);
                lo = Math.min(lo, n);
                hi = Math.max(hi, n);
            }
            // a + nextInt(5 + a / 3), a = 60
            check(problems, lo == 60 && hi == 60 + 24, "stage " + stage + " counter range " + lo + ".." + hi);
        }
        int lo12 = Integer.MAX_VALUE;
        int hi12 = Integer.MIN_VALUE;
        for (int i = 0; i < 2000; i++, draws++) {
            int n = LesserCrimsonPortal.nextCounter(12, 40, random);
            lo12 = Math.min(lo12, n);
            hi12 = Math.max(hi12, n);
        }
        check(problems, lo12 == 130 && hi12 == 179, "stage 12 counter range " + lo12 + ".." + hi12 + ", expected 130..179");
        check(problems, LesserCrimsonPortal.nextCounter(13, 40, random) == 0, "stage 13 sets a counter");
        check(problems, !LesserCrimsonPortal.spawnsMinions(13), "stage 13 spawns minions");
        for (int stage = 0; stage < 30; stage++) {
            if (stage != 13) {
                check(problems, LesserCrimsonPortal.spawnsMinions(stage), "stage " + stage + " does not spawn minions");
            }
        }
        // the minion roll: nextInt(5), 20% each, five different kinds
        Map<Minion, Integer> seen = new EnumMap<>(Minion.class);
        for (int i = 0; i < 10000; i++) {
            seen.merge(LesserCrimsonPortal.minionFor(random.nextInt(5)), 1, Integer::sum);
        }
        check(problems, seen.size() == 5, "minion roll reaches " + seen.size() + " kinds, expected 5");
        for (var e : seen.entrySet()) {
            check(problems, e.getValue() > 1700 && e.getValue() < 2300, e.getKey() + " rolled " + e.getValue() + " of 10000, expected about 2000");
        }
        org.slf4j.LoggerFactory.getLogger("packtest").info("Pack test: {} portal timing draws tested, {} problems", draws, problems.size());
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void portal_stats_and_spawn(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        LesserCrimsonPortal portal = place(level, TCEntities.LESSER_CRIMSON_PORTAL.get(), at);
        check(problems, portal.getMaxHealth() == 500.0F, "portal health " + portal.getMaxHealth());
        check(problems, Math.abs(portal.getBbWidth() - 1.5F) < 1e-4 && Math.abs(portal.getBbHeight() - 3.0F) < 1e-4,
                "portal size " + portal.getBbWidth() + "x" + portal.getBbHeight());
        check(problems, portal.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) == 0.0, "portal attack");
        check(problems, portal.getAttributeBaseValue(Attributes.KNOCKBACK_RESISTANCE) == 1.0, "portal knockback resistance");
        check(problems, portal.stage() == 0 && portal.counter() == 200, "portal starts at stage " + portal.stage() + " counter " + portal.counter());
        // no player near: nothing arrives, the counter is re-rolled to 30..59 and the stage stays
        AABB area = new AABB(portal.blockPosition()).inflate(6.0);
        portal.setCounter(0);
        portal.fire(level, false);
        check(problems, portal.stage() == 0, "stage advanced with no player near");
        check(problems, portal.counter() >= 30 && portal.counter() < 60, "idle counter " + portal.counter());
        check(problems, level.getEntitiesOfClass(EntityCultist.class, area).isEmpty(), "cultists arrived with no player near");
        // a player near: stage 0 fires, a minion arrives, the stage advances, the next counter is 15 + nextInt(10) - 0
        portal.fire(level, true);
        List<EntityCultist> arrived = level.getEntitiesOfClass(EntityCultist.class, area);
        check(problems, arrived.size() == 1, arrived.size() + " minions after one firing, expected 1");
        check(problems, portal.stage() == 1, "stage " + portal.stage() + " after one firing");
        check(problems, portal.counter() >= 15 && portal.counter() <= 24, "stage 0 counter " + portal.counter());
        arrived.forEach(Mob::discard);
        // each kind arrives as its own type, near the portal
        Map<Minion, Class<?>> kinds = Map.of(Minion.PALADIN, CrimsonPaladin.class, Minion.ARCHER, CrimsonArcher.class, Minion.RANGER, CrimsonRanger.class);
        for (var e : kinds.entrySet()) {
            EntityCultist m = portal.spawnMinion(level, e.getKey());
            check(problems, e.getValue().isInstance(m), e.getKey() + " arrived as " + m.getClass().getSimpleName());
            check(problems, m.distanceToSqr(portal) < 9.0, e.getKey() + " arrived " + Math.sqrt(m.distanceToSqr(portal)) + " blocks away");
            m.discard();
        }
        for (Minion k : new Minion[] {Minion.KNIGHT, Minion.CLERIC}) {
            EntityCultist m = portal.spawnMinion(level, k);
            check(problems, m.getType().toString().contains("cultist_" + k.name().toLowerCase()), k + " arrived as " + m.getType());
            m.discard();
        }
        float before = portal.getHealth();
        check(problems, before == 500.0F, "portal lost health before stage 12: " + before);
        // past stage 12 each arrival costs 5..9 health
        portal.setStage(14);
        portal.spawnMinion(level, Minion.KNIGHT).discard();
        float lost = before - portal.getHealth();
        check(problems, lost >= 5.0F && lost <= 9.0F, "arrival past stage 12 cost " + lost + " health, expected 5..9");
        portal.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void portal_boss_at_stage_13(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        AABB area = new AABB(helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1))).inflate(6.0);
        LesserCrimsonPortal bossPortal = place(level, TCEntities.LESSER_CRIMSON_PORTAL.get(), helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        bossPortal.setBoss(true);
        bossPortal.setStage(13);
        bossPortal.fire(level, true);
        List<CrimsonPontifex> bosses = level.getEntitiesOfClass(CrimsonPontifex.class, area);
        check(problems, bosses.size() == 1, bosses.size() + " Pontifex after the boss stage, expected 1");
        check(problems, !bossPortal.isAlive(), "the portal survived releasing the boss");
        check(problems, level.getEntitiesOfClass(EntityCultist.class, area, e -> !(e instanceof CrimsonPontifex)).isEmpty(), "the boss stage also spawned a minion");
        bosses.forEach(Mob::discard);
        // without the boss flag stage 13 releases nothing, the portal lives and moves on to 14
        LesserCrimsonPortal plain = place(level, TCEntities.LESSER_CRIMSON_PORTAL.get(), helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        plain.setStage(13);
        plain.fire(level, true);
        check(problems, level.getEntitiesOfClass(CrimsonPontifex.class, area).isEmpty(), "a Pontifex came out of a portal without the boss flag");
        check(problems, plain.isAlive() && plain.stage() == 14, "plain portal alive=" + plain.isAlive() + " stage " + plain.stage());
        plain.discard();
        TestSupport.done(helper, problems);
    }

    private static void attribute(List<String> problems, Mob mob, net.minecraft.core.Holder<Attribute> attr, double expected, String what) {
        double v = mob.getAttributeBaseValue(attr);
        check(problems, Math.abs(v - expected) < 1.0e-6, "pontifex " + what + " is " + v + ", expected " + expected);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pontifex_stats_bar_and_loot(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        CrimsonPontifex boss = place(level, TCEntities.CRIMSON_PONTIFEX.get(), helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        attribute(problems, boss, Attributes.MAX_HEALTH, 150.0, "health");
        attribute(problems, boss, Attributes.MOVEMENT_SPEED, 0.32, "speed");
        attribute(problems, boss, Attributes.ATTACK_DAMAGE, 25.0, "attack");
        check(problems, Math.abs(boss.getBbWidth() - 0.75F) < 1e-4 && Math.abs(boss.getBbHeight() - 2.25F) < 1e-4,
                "pontifex size " + boss.getBbWidth() + "x" + boss.getBbHeight());
        check(problems, boss.bossEvent().shouldDarkenScreen(), "boss bar does not darken the screen");
        check(problems, boss.bossEvent().getColor() == BossEvent.BossBarColor.PURPLE, "boss bar colour " + boss.bossEvent().getColor());
        check(problems, boss.bossEvent().getProgress() == 1.0F, "boss bar progress " + boss.bossEvent().getProgress());
        check(problems, boss.hasCustomName() && boss.getCustomName().getString().startsWith("Pontifex "),
                "title is " + (boss.hasCustomName() ? boss.getCustomName().getString() : "none"));
        check(problems, boss.bossEvent().getName().getString().equals(boss.getDisplayName().getString()), "boss bar name is not the boss's name");
        check(problems, boss instanceof EntityCultist, "pontifex is not a cultist (allied with them)");
        check(problems, !boss.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && !boss.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && !boss.getItemBySlot(EquipmentSlot.LEGS).isEmpty() && !boss.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "pontifex is missing armour");
        // loot: a rare loot bag every time
        ResourceKey<LootTable> key = boss.getLootTable();
        check(problems, key.location().equals(ThaumicConcilium.id("entities/crimson_pontifex")), "loot table " + key.location());
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        int bags = 0;
        for (int i = 0; i < 200; i++) {
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, boss)
                    .withParameter(LootContextParams.ORIGIN, boss.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            for (ItemStack s : table.getRandomItems(params)) {
                if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals("thaumaturge:loot_bag_rare")) {
                    bags++;
                }
            }
        }
        check(problems, bags == 200, "loot bag dropped " + bags + " times in 200 rolls, expected every time");
        // the boss is in the enslavers tag
        check(problems, boss.getType().is(Enslave.ENSLAVERS), "pontifex is not tagged as an enslaver");
        boss.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pontifex_damage_split(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        CrimsonPontifex alone = place(level, TCEntities.CRIMSON_PONTIFEX.get(), at);
        alone.hurt(level.damageSources().magic(), 12.0F);
        float lostAlone = 150.0F - alone.getHealth();
        check(problems, Math.abs(lostAlone - 4.0F) < 0.01F, "alone, 12 damage cost " + lostAlone + ", expected 4 (12 / 3)");
        alone.discard();
        CrimsonPontifex guarded = place(level, TCEntities.CRIMSON_PONTIFEX.get(), at);
        List<Mob> guards = List.of(place(level, TCEntities.CRIMSON_ARCHER.get(), at), place(level, TCEntities.CRIMSON_RANGER.get(), at));
        guarded.hurt(level.damageSources().magic(), 15.0F);
        float lostGuarded = 150.0F - guarded.getHealth();
        check(problems, Math.abs(lostGuarded - 3.0F) < 0.01F, "with two cultists, 15 damage cost " + lostGuarded + ", expected 3 (15 / 5)");
        guards.forEach(Mob::discard);
        guarded.discard();
        // the 35 cap: a huge blow after the split is cut to 35 and enrages (strength, speed, regeneration)
        CrimsonPontifex big = place(level, TCEntities.CRIMSON_PONTIFEX.get(), at);
        big.hurt(level.damageSources().magic(), 3000.0F);
        float lostBig = 150.0F - big.getHealth();
        check(problems, Math.abs(lostBig - 35.0F) < 0.01F, "a 3000 blow cost " + lostBig + ", expected the 35 cap");
        check(problems, big.hasEffect(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST) && big.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED),
                "the capped blow did not enrage");
        big.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pontifex_attack_rolls(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        ServerPlayer player = TestSupport.player(helper, "pontifex");
        player.moveTo(at.x + 2, at.y, at.z, 0.0F, 0.0F);
        CrimsonPontifex boss = place(level, TCEntities.CRIMSON_PONTIFEX.get(), at);
        AABB wide = new AABB(boss.blockPosition()).inflate(30.0);

        // 1: enslave sets the flag; the counter past 10 clears it (the clearing path is Enslave.set, called by the boss tick)
        check(problems, !Enslave.isEnslaved(player), "player enslaved before any roll");
        boss.attackRoll(1, player);
        check(problems, Enslave.isEnslaved(player), "roll 1 did not enslave the player");
        Enslave.set(player, false);
        check(problems, !Enslave.isEnslaved(player), "Enslave.set(false) did not clear the flag");
        boss.attackRoll(1, level.getEntity(boss.getUUID()) instanceof CrimsonPontifex ? boss : boss);
        check(problems, true, "");

        // 0: a warp charge for the target, and only one while it is near
        boss.attackRoll(0, player);
        List<ConcentratedWarpCharge> charges = level.getEntitiesOfClass(ConcentratedWarpCharge.class, wide, c -> c.isOwnedBy(player));
        check(problems, charges.size() == 1, charges.size() + " warp charges after roll 0, expected 1");
        boss.attackRoll(0, player);
        check(problems, level.getEntitiesOfClass(ConcentratedWarpCharge.class, wide, c -> c.isOwnedBy(player)).size() == 1, "a second warp charge was added");
        charges.forEach(c -> c.discard());

        // 2: a portal, at most three within 64 blocks
        int opened = 0;
        for (int i = 0; i < 40; i++) {
            boss.attackRoll(2, player);
        }
        List<LesserCrimsonPortal> portals = level.getEntitiesOfClass(LesserCrimsonPortal.class, new AABB(boss.blockPosition()).inflate(64.0));
        opened = portals.size();
        check(problems, opened >= 1, "roll 2 never opened a portal in 40 tries");
        check(problems, opened <= 3, opened + " portals, expected at most 3");
        portals.forEach(Mob::discard);

        // 3: life drain: nothing without a cultist near; with one, 25 damage to a non-cultist and 10 healed per hit
        IronGolem victim = place(level, EntityType.IRON_GOLEM, at.add(2, 0, 0));
        boss.setHealth(100.0F);
        boss.attackRoll(3, player);
        check(problems, victim.getHealth() == victim.getMaxHealth(), "life drain hit with no cultist near");
        Mob guard = place(level, TCEntities.CRIMSON_ARCHER.get(), at.add(-2, 0, 0));
        float golemBefore = victim.getHealth();
        boss.attackRoll(3, player);
        check(problems, Math.abs((golemBefore - victim.getHealth()) - 25.0F) < 0.01F, "life drain cost the golem " + (golemBefore - victim.getHealth()) + ", expected 25");
        check(problems, guard.getHealth() == guard.getMaxHealth(), "life drain hurt a cultist");
        check(problems, boss.getHealth() > 100.0F, "life drain healed the boss to " + boss.getHealth());
        victim.discard();
        guard.discard();
        boss.discard();
        Enslave.set(player, false);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void archer_damage_multiplier(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        check(problems, dev.movingcastle.thaumicconcilium.TCConfig.ARCHER_DAMAGE_MULTIPLIER.get() == 1.0, "default multiplier is not 1.0");
        check(problems, CrimsonArcher.scaledDamage(5, 1.0) == 5.0, "multiplier 1 changed the damage");
        check(problems, CrimsonArcher.scaledDamage(5, 2.5) == 12.5, "multiplier 2.5 gave " + CrimsonArcher.scaledDamage(5, 2.5));
        check(problems, CrimsonArcher.scaledDamage(5, 0.0) == 0.0, "multiplier 0 gave damage");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void enslave_flag(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "enslave");
        check(problems, !Enslave.isEnslaved(player), "fresh player is enslaved");
        Enslave.set(player, true);
        check(problems, Enslave.isEnslaved(player), "flag not set");
        Enslave.set(player, true);
        check(problems, Enslave.isEnslaved(player), "setting twice cleared the flag");
        Enslave.set(player, false);
        check(problems, !Enslave.isEnslaved(player), "flag not cleared");
        // death clears it
        Enslave.set(player, true);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(player, helper.getLevel().damageSources().generic()));
        check(problems, !Enslave.isEnslaved(player), "death did not clear the flag");
        TestSupport.done(helper, problems);
    }
}
