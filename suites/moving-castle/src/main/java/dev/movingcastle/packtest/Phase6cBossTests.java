package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.entity.EntityFluxRift;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.thaumicconcilium.entity.BossEmber;
import dev.movingcastle.thaumicconcilium.entity.ChargedWisp;
import dev.movingcastle.thaumicconcilium.entity.Shadowbeam;
import dev.movingcastle.thaumicconcilium.entity.mob.BrightestOne;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.rift.ConciliumRifts;
import dev.movingcastle.thaumicconcilium.rift.Subspace;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 6c, cycle 3: the Brightest One. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase6cBossTests {
    /** Own batch (as the 5a classes): the boss tests change the server difficulty and tick entities, so they run apart from the rest. */
    private static final String BATCH = "phase6c_boss";
    private static final List<String> FOUR =List.of("thaumaturge:ignis", "thaumaturge:aer", "thaumaturge:vacuos", "thaumaturge:tenebrae");
    private static int players;

    private Phase6cBossTests() {
    }

    private static ServerPlayer player(GameTestHelper helper) {
        return TestSupport.player(helper, "p6cb");
    }

    private static BrightestOne boss(ServerLevel level, Vec3 at, String type, boolean noAi) {
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        BrightestOne boss = TCEntities.BRIGHTEST_ONE.get().create(level);
        boss.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        boss.setAspectId(type);
        boss.setNoAi(noAi);
        level.addFreshEntity(boss);
        return boss;
    }

    private static void spawnWisp(ServerLevel level, Vec3 at) {
        level.addFreshEntity(ChargedWisp.thrown(level, at, Vec3.ZERO, "thaumaturge:aer"));
    }

    private static void done(GameTestHelper helper, List<String> problems) {
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void brightest_ignores_damage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper);
        BrightestOne boss = boss(level, helper.absoluteVec(new Vec3(7, 4, 7)), "thaumaturge:aer", true);
        boolean hurt = boss.hurt(level.damageSources().playerAttack(p), 100.0F);
        hurt |= boss.hurt(level.damageSources().magic(), 100.0F);
        hurt |= boss.hurt(level.damageSources().explosion(null), 100.0F);
        if (hurt) {
            problems.add("hurt() reported damage taken");
        }
        if (boss.getHealth() != 15.0F || boss.isDeadOrDying()) {
            problems.add("health changed to " + boss.getHealth());
        }
        if (boss.getTarget() != p) {
            problems.add("the attacker did not become the target");
        }
        if (boss.getMaxHealth() != 15.0F || boss.getBbWidth() != 3.0F || boss.getBbHeight() != 3.0F) {
            problems.add("size/health wrong: " + boss.getMaxHealth() + " " + boss.getBbWidth() + "x" + boss.getBbHeight());
        }
        boss.discard();
        done(helper, problems);
    }

    @GameTest(template = "big", timeoutTicks = 1200, batch = BATCH)
    public static void brightest_short_circuit_and_death(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Vec3 at = helper.absoluteVec(new Vec3(7, 4, 7));
        BrightestOne boss = boss(level, at, "", true);
        boss.tickCount = 30;
        spawnWisp(level, at.add(0.0, 1.5, 0.0));
        // Each stage polls until its state holds (the timeout is the only clock), then the next begins.
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(boss.getHealth() == 14.0F, "one wisp left health " + boss.getHealth() + ", expected 14");
            helper.assertTrue(level.getEntitiesOfClass(ChargedWisp.class, boss.getBoundingBox().inflate(6)).isEmpty(), "the spent wisp is still there");
        }).thenExecute(() -> {
            if (!FOUR.contains(boss.aspectId())) {
                problems.add("type after a short circuit is '" + boss.aspectId() + "'");
            }
            for (int i = 0; i < 14; i++) {
                spawnWisp(level, at.add(0.0, 1.5, 0.0));
            }
            spawnWisp(level, at.add(0.0, 1.5, 0.0)); // one too many: must not be consumed by a dead boss
        }).thenWaitUntil(() -> {
            helper.assertTrue(boss.isDeadOrDying() && boss.getHealth() == 0.0F, "not dead after 15 wisps, health " + boss.getHealth());
            int life = 0;
            int crystals = 0;
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, boss.getBoundingBox().inflate(4))) {
                if (e.getItem().is(TCItems.PRIMORDIAL_LIFE.get())) {
                    life += e.getItem().getCount();
                } else if (e.getItem().is(com.leclowndu93150.thaumaturge.registry.TTItems.ESSENTIA_CRYSTAL.get())) {
                    crystals += e.getItem().getCount();
                }
            }
            helper.assertTrue(life == 1, "Primordial Life drops: " + life);
            helper.assertTrue(crystals == 2, "essentia crystal drops: " + crystals);
        }).thenExecute(() -> done(helper, problems));
    }

    @GameTest(template = "big", timeoutTicks = 600, batch = BATCH)
    public static void brightest_chained_rift_summon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        Vec3 spot = helper.absoluteVec(new Vec3(4, 5, 4));
        Vec3 spot2 = helper.absoluteVec(new Vec3(11, 5, 11));
        ServerPlayer allowed = player(helper);
        com.leclowndu93150.thaumaturge.content.research.ResearchGrants.grantAll(allowed);
        ServerPlayer plain = player(helper);
        if (!com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess.of(allowed).hasCompleted(Subspace.BOSS_RESEARCH)) {
            problems.add("grantAll did not complete brightest_one");
        }
        if (com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess.of(plain).hasCompleted(Subspace.BOSS_RESEARCH)) {
            problems.add("the plain player has the research");
        }

        EntityFluxRift good = chained(level, spot);
        EntityFluxRift bad = chained(level, spot2);
        if (good == null || bad == null) {
            problems.add("could not make chained rifts");
            done(helper, problems);
            return;
        }
        level.addFreshEntity(ChargedWisp.launched(level, spot, plain, "thaumaturge:aer", 0, 2));
        level.addFreshEntity(ChargedWisp.launched(level, spot, allowed, "thaumaturge:aer", 0, 2));
        // The unauthorised wisp is aimed at the second rift
        level.addFreshEntity(ChargedWisp.launched(level, spot2, plain, "thaumaturge:aer", 0, 2));
        AABB around = new AABB(spot, spot).inflate(6);
        helper.startSequence().thenWaitUntil(() -> {
            // the rift may collapse and vanish before this poll sees it, so either state counts as "turned"
            helper.assertTrue(good.isRemoved() || (ConciliumRifts.kind(good) == ConciliumRifts.Kind.INTERDIMENSIONAL && good.isCollapsing()),
                    "the authorised wisp did not turn the chained rift interdimensional and collapsing");
        }).thenWaitUntil(() -> {
            helper.assertTrue(!level.getEntitiesOfClass(BrightestOne.class, around).isEmpty() && good.isRemoved(),
                    "no Brightest One at the collapsed rift yet (rift removed: " + good.isRemoved() + ")");
        }).thenExecute(() -> {
            if (level.getEntitiesOfClass(BrightestOne.class, around).size() != 1) {
                problems.add("expected exactly one Brightest One at the collapsed rift, found "
                        + level.getEntitiesOfClass(BrightestOne.class, around).size());
            }
            if (ConciliumRifts.kind(bad) != ConciliumRifts.Kind.CHAINED || bad.isCollapsing()) {
                problems.add("a wisp from a player without the research changed a chained rift");
            }
            if (!level.getEntitiesOfClass(BrightestOne.class, new AABB(spot2, spot2).inflate(1)).isEmpty()) {
                problems.add("a boss appeared at the rift that was not hit by an authorised wisp");
            }
            level.getEntitiesOfClass(BrightestOne.class, around.inflate(20)).forEach(b -> b.discard());
            bad.discard();
            done(helper, problems);
        });
    }

    private static EntityFluxRift chained(ServerLevel level, Vec3 at) {
        EntityFluxRift rift = Subspace.summon(level, at);
        if (rift == null) {
            return null;
        }
        ConciliumRifts.mark(rift, ConciliumRifts.Kind.CHAINED, null);
        ConciliumRifts.growTo(rift, 12);
        rift.resize(12);
        return rift;
    }

    /** Alone in its batch: it switches the whole server to peaceful for a moment, which would despawn the other tests' bosses. */
    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH + "_peaceful")
    public static void brightest_peaceful_despawn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BrightestOne boss = boss(level, helper.absoluteVec(new Vec3(7, 4, 7)), "thaumaturge:ignis", false);
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            if (boss.isRemoved()) {
                problems.add("despawned on normal difficulty");
            }
            level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        }).thenWaitUntil(() -> helper.assertTrue(boss.isRemoved(), "still there on peaceful")).thenExecute(() -> {
            level.getServer().setDifficulty(Difficulty.NORMAL, true);
            boss.discard();
            done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void brightest_save_load(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BrightestOne boss = boss(level, helper.absoluteVec(new Vec3(1, 1, 1)), "thaumaturge:vacuos", true);
        boss.setHealth(7.0F);
        CompoundTag tag = new CompoundTag();
        boss.saveWithoutId(tag);
        BrightestOne copy = TCEntities.BRIGHTEST_ONE.get().create(level);
        copy.load(tag);
        if (!"thaumaturge:vacuos".equals(copy.aspectId())) {
            problems.add("type not restored: '" + copy.aspectId() + "'");
        }
        if (copy.getHealth() != 7.0F) {
            problems.add("health not restored: " + copy.getHealth());
        }
        boss.discard();
        done(helper, problems);
    }

    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void brightest_shadowbeam_and_ember(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Vec3 at = helper.absoluteVec(new Vec3(2, 4, 7));
        Cow shooter = EntityType.COW.create(level);
        shooter.moveTo(at.x, at.y, at.z, -90.0F, 0.0F); // yaw -90 looks along +x
        shooter.setNoAi(true);
        level.addFreshEntity(shooter);
        Cow victim = EntityType.COW.create(level);
        victim.moveTo(at.x + 5.0, at.y, at.z, 90.0F, 0.0F);
        victim.setNoAi(true);
        level.addFreshEntity(victim);
        Cow bystander = EntityType.COW.create(level);
        bystander.moveTo(at.x + 5.0, at.y, at.z + 6.0, 0.0F, 0.0F);
        bystander.setNoAi(true);
        level.addFreshEntity(bystander);
        float before = victim.getHealth();
        List<LivingEntity> hit = Shadowbeam.fire(level, shooter, 20);
        if (!hit.contains(victim) || victim.getHealth() >= before) {
            problems.add("the shadow beam missed a cow five blocks ahead (hit " + hit.size() + ")");
        }
        if (hit.contains(bystander) || hit.contains(shooter)) {
            problems.add("the shadow beam hit the shooter or a bystander");
        }
        BossEmber ember = BossEmber.create(level, shooter, at.x + 1.0, at.y + 1.0, at.z, 0.5, 0.0, 0.0, 25.0F);
        bystander.moveTo(at.x + 4.0, at.y, at.z, 0.0F, 0.0F);
        float before2 = bystander.getHealth();
        level.addFreshEntity(ember);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bystander.getHealth() < before2 || bystander.isDeadOrDying(),
                "the ember did not hurt what it met")).thenExecute(() -> {
            if (bystander.isOnFire()) {
                problems.add("the ember set a creature alight");
            }
            victim.discard();
            shooter.discard();
            bystander.discard();
            done(helper, problems);
        });
    }

    /** Runs the brain for a while with a player in range and line of sight: the attack counter must cycle for every aspect. */
    private static void attackRuns(GameTestHelper helper, String type) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = player(helper);
        Vec3 at = helper.absoluteVec(new Vec3(7, 4, 7));
        p.moveTo(at.x + 8.0, at.y, at.z, 0.0F, 0.0F);
        BrightestOne boss = boss(level, at, type, false);
        boolean[] cycled = {false};
        boss.hurt(level.damageSources().playerAttack(p), 1.0F);
        helper.startSequence().thenWaitUntil(() -> {
            // The boss drops its target after ~100 ticks (fake players are not in the level's player list, so its own
            // search finds nobody); a hit from the player renews the grudge, so provoke again whenever it has let go.
            if (boss.getTarget() == null) {
                boss.hurt(level.damageSources().playerAttack(p), 1.0F);
            }
            // the boss wanders; keep the player about six blocks from it at its height, on a side with a clear line of sight
            double[][] sides = {{6, 0}, {-6, 0}, {0, 6}, {0, -6}, {3, 3}, {-3, -3}, {3, -3}, {-3, 3}};
            for (double[] side : sides) {
                p.moveTo(boss.getX() + side[0], boss.getY(), boss.getZ() + side[1], 0.0F, 0.0F);
                if (boss.hasLineOfSight(p)) {
                    break;
                }
            }
            if (boss.attackCounter < 0) {
                cycled[0] = true;
            }
            helper.assertTrue(cycled[0], "the attack counter has not cycled yet");
        }).thenExecute(() -> {
            boss.discard();
        }).thenSucceed();
    }

    /** Each attack test has a batch of its own: the bosses' volleys (embers, beams, holes, wisps) reach into the neighbouring test arenas. */
    @GameTest(template = "big", timeoutTicks = 1200, batch = BATCH + "_ignis")
    public static void brightest_attacks_ignis(GameTestHelper helper) {
        attackRuns(helper, "thaumaturge:ignis");
    }

    @GameTest(template = "big", timeoutTicks = 1200, batch = BATCH + "_aer")
    public static void brightest_attacks_aer(GameTestHelper helper) {
        attackRuns(helper, "thaumaturge:aer");
    }

    @GameTest(template = "big", timeoutTicks = 1200, batch = BATCH + "_vacuos")
    public static void brightest_attacks_vacuos(GameTestHelper helper) {
        attackRuns(helper, "thaumaturge:vacuos");
    }

    @GameTest(template = "big", timeoutTicks = 1200, batch = BATCH + "_tenebrae")
    public static void brightest_attacks_tenebrae(GameTestHelper helper) {
        attackRuns(helper, "thaumaturge:tenebrae");
    }
}
