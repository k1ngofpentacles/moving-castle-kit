package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.TCConfig;
import dev.movingcastle.thaumicconcilium.compat.witchery.NetherPair;
import dev.movingcastle.thaumicconcilium.compat.witchery.WitchBrews;
import dev.movingcastle.thaumicconcilium.entity.mob.BurnedWitch;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 10-2: the Burned Witch (only with Just Another Witchery Remake; every test skips cleanly without it, run with
 * {@code PACKTEST_EXTRA_ROOTS=witchery,witchery_forbidden_magic,witchery_dynamic_trees}). Batch {@code phase10_witch}. The peaceful
 * test is its own batch (it changes the server difficulty). Afflictions are set by reflection (the pack test does not compile
 * against witchery).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase10WitchTests {
    private static final String BATCH = "phase10_witch";
    private static final String BATCH_PEACE = "phase10_witch_peace";

    private Phase10WitchTests() {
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

    private static ResourceLocation wc(String path) {
        return ResourceLocation.fromNamespaceAndPath("witchery", path);
    }

    private static BurnedWitch witch(GameTestHelper helper, double x, double y, double z) {
        BurnedWitch witch = NetherPair.BURNED_WITCH.get().create(helper.getLevel());
        Vec3 p = helper.absoluteVec(new Vec3(x, y, z));
        witch.moveTo(p.x, p.y, p.z, 0.0F, 0.0F);
        return witch;
    }

    private static String id(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
    }

    private static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    private static void near(String what, double actual, double expected, double tol, List<String> problems) {
        if (Math.abs(actual - expected) > tol) {
            problems.add(what + " is " + actual + " (expected " + expected + ")");
        }
    }

    private static Object field(Object o, String name) throws ReflectiveOperationException {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void setField(Object o, String name, Object value) throws ReflectiveOperationException {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, value);
    }

    /** Sets the remake's affliction attachments by reflection: vampire level and werewolf level (0 = none). */
    private static void afflict(ServerPlayer player, int vampireLevel, int werewolfLevel) throws ReflectiveOperationException {
        Class<?> vAtt = Class.forName("dev.sterner.witchery.feature.affliction.vampire.VampirePlayerAttachment");
        Class<?> vData = Class.forName("dev.sterner.witchery.feature.affliction.vampire.VampirePlayerAttachment$Data");
        Object v = vData.getConstructor(int.class, boolean.class, boolean.class, int.class, int.class, long.class, List.class, int.class,
                int.class, int.class, boolean.class, List.class, List.class, boolean.class)
                .newInstance(vampireLevel, false, false, 0, 0, 0L, List.of(), 0, 0, 0, false, List.of(), List.of(), false);
        vAtt.getMethod("setData", net.minecraft.world.entity.player.Player.class, vData).invoke(null, player, v);
        Class<?> wAtt = Class.forName("dev.sterner.witchery.feature.affliction.werewolf.WerewolfPlayerAttachment");
        Class<?> wData = Class.forName("dev.sterner.witchery.feature.affliction.werewolf.WerewolfPlayerAttachment$Data");
        Constructor<?> wCtor = wData.getConstructor(int.class, Optional.class, boolean.class, int.class, boolean.class, int.class,
                boolean.class, boolean.class, int.class, Set.class, int.class, int.class, boolean.class, boolean.class);
        Object w = wCtor.newInstance(werewolfLevel, Optional.empty(), false, 0, false, 0, false, false, 0, Set.of(), 0, 0, false, false);
        wAtt.getMethod("setData", net.minecraft.world.entity.player.Player.class, wData).invoke(null, player, w);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void attributes_and_flags(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        BurnedWitch witch = witch(helper, 2, 2, 2);
        near("health", witch.getAttributeValue(Attributes.MAX_HEALTH), 30.0, 0.001, problems);
        near("voice pitch", witch.getVoicePitch(), 1.5, 0.0001, problems);
        near("width", witch.getDimensions(witch.getPose()).width(), 1.0, 0.001, problems);
        near("height", witch.getDimensions(witch.getPose()).height(), 2.0, 0.001, problems);
        if (!witch.getType().fireImmune() || witch.getType().getCategory() != MobCategory.MONSTER) {
            problems.add("she should be a fire-immune monster");
        }
        if (!(witch instanceof net.minecraft.world.entity.monster.Enemy)) {
            problems.add("she is not an Enemy (IMob)");
        }
        if (!(witch instanceof net.minecraft.world.entity.FlyingMob)) {
            problems.add("she is not a FlyingMob");
        }
        int xp = witch.getExperienceReward(helper.getLevel(), null);
        if (xp != 10) {
            problems.add("experience " + xp + " (expected 10)");
        }
        if (witch.getMaxSpawnClusterSize() != 1) {
            problems.add("cluster size " + witch.getMaxSpawnClusterSize());
        }
        // no fall damage (original updateFallState is empty): falling 5 blocks adds nothing to her fall distance
        try {
            Method check = net.minecraft.world.entity.FlyingMob.class.getDeclaredMethod("checkFallDamage", double.class, boolean.class,
                    net.minecraft.world.level.block.state.BlockState.class, net.minecraft.core.BlockPos.class);
            check.setAccessible(true);
            witch.fallDistance = 0.0F;
            check.invoke(witch, -5.0, false, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.core.BlockPos.ZERO);
            if (witch.fallDistance != 0.0F) {
                problems.add("her fall distance grew to " + witch.fallDistance);
            }
        } catch (ReflectiveOperationException e) {
            problems.add(e.toString());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH_PEACE)
    public static void removed_on_peaceful(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        ServerLevel level = helper.getLevel();
        Difficulty before = level.getDifficulty();
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        BurnedWitch witch = witch(helper, 2, 2, 2);
        level.addFreshEntity(witch);
        helper.runAfterDelay(3, () -> {
            List<String> problems = new ArrayList<>();
            if (!witch.isRemoved()) {
                problems.add("she stayed on Peaceful");
            }
            level.getServer().setDifficulty(before == Difficulty.PEACEFUL ? Difficulty.NORMAL : before, true);
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void brew_choice(GameTestHelper helper) throws ReflectiveOperationException {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerPlayer plain = TestSupport.player(helper, "p10w");
        ServerPlayer vampire = TestSupport.player(helper, "p10w");
        ServerPlayer wolf = TestSupport.player(helper, "p10w");
        afflict(vampire, 2, 0);
        afflict(wolf, 0, 2);
        WitchBrews.Kind[][] expected = {
                {WitchBrews.Kind.WEBS, WitchBrews.Kind.WASTING, WitchBrews.Kind.WASTING},       // plain
                {WitchBrews.Kind.WEBS, WitchBrews.Kind.SUN_GRENADE, WitchBrews.Kind.WASTING},   // vampire
                {WitchBrews.Kind.WEBS, WitchBrews.Kind.WOLFSBANE_SPLASH, WitchBrews.Kind.WASTING}}; // werewolf
        ServerPlayer[] who = {plain, vampire, wolf};
        String[] names = {"plain", "vampire", "werewolf"};
        for (int p = 0; p < 3; p++) {
            for (int roll = 0; roll < 3; roll++) {
                WitchBrews.Kind got = WitchBrews.choose(who[p], roll);
                if (got != expected[p][roll]) {
                    problems.add(names[p] + " roll " + roll + " chose " + got + " (expected " + expected[p][roll] + ")");
                }
            }
        }
        afflict(vampire, 0, 0);
        afflict(wolf, 0, 0);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void projectiles_and_items(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        BurnedWitch witch = witch(helper, 2, 2, 2);
        helper.getLevel().addFreshEntity(witch);
        Projectile webs = WitchBrews.make(witch, WitchBrews.Kind.WEBS);
        Projectile wasting = WitchBrews.make(witch, WitchBrews.Kind.WASTING);
        Projectile sun = WitchBrews.make(witch, WitchBrews.Kind.SUN_GRENADE);
        Projectile splash = WitchBrews.make(witch, WitchBrews.Kind.WOLFSBANE_SPLASH);
        if (!id(webs).equals("witchery:thrown_brew") || !id(((ThrowableItemProjectile) webs).getItem()).equals("witchery:brew_of_webs")) {
            problems.add("ill-fitting brew is " + id(webs) + " carrying " + ((ThrowableItemProjectile) webs).getItem());
        }
        if (!id(wasting).equals("witchery:thrown_brew") || !id(((ThrowableItemProjectile) wasting).getItem()).equals("witchery:brew_of_wasting")) {
            problems.add("attack brew is " + id(wasting) + " carrying " + ((ThrowableItemProjectile) wasting).getItem());
        }
        if (!id(sun).equals("witchery:sun_grenade")) {
            problems.add("vampire projectile is " + id(sun));
        }
        if (!(splash instanceof ThrownPotion potion)) {
            problems.add("werewolf projectile is " + id(splash));
        } else {
            PotionContents contents = potion.getItem().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            boolean bound = false;
            boolean harm = false;
            for (MobEffectInstance e : contents.getAllEffects()) {
                if (e.getEffect().is(WitchBrews.WEREWOLF_BOUND) && e.getDuration() == 600 && e.getAmplifier() == 0) {
                    bound = true;
                }
                if (e.getEffect().is(MobEffects.HARM) && e.getAmplifier() == 0) {
                    harm = true;
                }
            }
            if (!bound || !harm || !potion.getItem().is(Items.SPLASH_POTION)) {
                problems.add("the werewolf flask: wolfsbane " + bound + ", instant damage " + harm + ", item " + potion.getItem());
            }
        }
        for (Projectile p : List.of(webs, wasting, sun, splash)) {
            if (p.getOwner() != witch) {
                problems.add(id(p) + " is not owned by the witch");
            }
        }
        // throwAt: shot at the player at speed 0.75 +- inaccuracy, towards them
        ServerPlayer player = TestSupport.player(helper, "p10w");
        Vec3 pp = helper.absoluteVec(new Vec3(10, 2, 2));
        player.moveTo(pp.x, pp.y, pp.z);
        int before = helper.getLevel().getEntitiesOfClass(Projectile.class, witch.getBoundingBox().inflate(6)).size();
        WitchBrews.throwAt(witch, player, 2);
        List<Projectile> now = helper.getLevel().getEntitiesOfClass(Projectile.class, witch.getBoundingBox().inflate(6));
        if (now.size() != before + 1) {
            problems.add("throwAt added " + (now.size() - before) + " projectiles");
        } else {
            Projectile thrown = now.stream().filter(p -> p.getOwner() == witch).findFirst().orElseThrow();
            Vec3 v = thrown.getDeltaMovement();
            double speed = v.length();
            if (speed < 0.5 || speed > 1.1) {
                problems.add("brew speed " + speed + " (expected about 0.75)");
            }
            if (v.x <= 0.2) {
                problems.add("the brew did not fly towards the player: " + v);
            }
            // aimed at chest height minus 1.1 plus 0.2 per block of distance, normalised to 0.75 (inaccuracy 8 blurs it by about 0.15)
            double dy = player.getY() + player.getEyeHeight() - 1.1 - thrown.getY() + 0.2 * 8.0;
            double want = dy / Math.sqrt(64.0 + dy * dy) * 0.75;
            if (Math.abs(v.y - want) > 0.3) {
                problems.add("brew arc: vertical speed " + v.y + " (expected about " + want + ")");
            }
            thrown.discard();
        }
        for (Projectile p : List.of(webs, wasting, sun, splash)) {
            p.discard();
        }
        witch.discard();
        TestSupport.done(helper, problems);
    }

    /** The orbit formulas and the throw cycle: a player target is injected (a fake player is not in the level's player list). */
    @GameTest(template = "empty", batch = BATCH)
    public static void orbit_and_throw_cycle(GameTestHelper helper) throws ReflectiveOperationException {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        ServerPlayer player = TestSupport.player(helper, "p10w");
        // both inside the 3 x 3 x 3 test box (its outline is barrier blocks, which would block the line of sight)
        Vec3 pp = helper.absoluteVec(new Vec3(0.5, 0.5, 0.5));
        player.moveTo(pp.x, pp.y, pp.z);
        BurnedWitch witch = witch(helper, 2.5, 0.5, 2.5);
        level.addFreshEntity(witch);
        setField(witch, "targeted", player);
        setField(witch, "aggroCooldown", 100);
        witch.orbitRadius = 6.0;
        witch.orbitAngle = 0.0;
        List<Entity> thrown = new ArrayList<>();
        // the orbit formulas, on a second witch high above the box (the box's barrier ceiling would reset a blocked course)
        BurnedWitch high = witch(helper, 2.5, 12, 2.5);
        level.addFreshEntity(high);
        setField(high, "targeted", player);
        setField(high, "aggroCooldown", 100);
        high.orbitRadius = 6.0;
        high.orbitAngle = 0.0;
        helper.runAfterDelay(1, () -> {
            try {
                // after one tick the waypoint is the orbit point at angle 0.06
                near("waypoint x", (double) field(high, "waypointX"), pp.x + Math.cos(0.06) * 6.0, 0.001, problems);
                near("waypoint z", (double) field(high, "waypointZ"), pp.z + Math.sin(0.06) * 6.0, 0.001, problems);
                near("waypoint y", (double) field(high, "waypointY"), pp.y + 8.0 + Math.sin(0.12) * 0.6, 0.001, problems);
                near("orbit angle", high.orbitAngle, 0.06, 0.0001, problems);
            } catch (ReflectiveOperationException e) {
                problems.add(e.toString());
            }
            high.discard();
        });
        helper.runAfterDelay(14, () -> {
            // sight from 10 ticks on: the counter reached 10, a brew left her hand and the counter went to -20 (then counts up)
            thrown.addAll(level.getEntitiesOfClass(Projectile.class, witch.getBoundingBox().inflate(40)).stream()
                    .filter(p -> p.getOwner() == witch).toList());
            if (thrown.size() != 1) {
                problems.add("brews thrown in 14 ticks: " + thrown.size() + " (expected 1); witch removed " + witch.isRemoved()
                        + " at " + witch.position() + " player at " + player.position() + " sight " + witch.hasLineOfSight(player)
                        + " target " + witch.orbitTarget() + " counter " + witch.attackCounter);
            } else if (!id(thrown.get(0)).equals("witchery:thrown_brew")) {
                problems.add("a plain player was thrown " + id(thrown.get(0)));
            }
            if (witch.attackCounter >= 0 || witch.attackCounter < -20) {
                problems.add("attack counter after the throw: " + witch.attackCounter);
            }
            // she faces the player: yaw = -atan2(dx, dz)
            double dx = pp.x - witch.getX();
            double dz = pp.z - witch.getZ();
            float want = (float) (-Math.atan2(dx, dz) * 180.0 / Math.PI);
            if (Math.abs(net.minecraft.util.Mth.wrapDegrees(witch.getYRot() - want)) > 2.0F) {
                problems.add("yaw " + witch.getYRot() + " (expected " + want + ")");
            }
            thrown.forEach(Entity::discard);
            witch.discard();
            TestSupport.done(helper, problems);
        });
    }

    /** A brew splash applies nothing to her (effect, damage), where a control animal beside her is affected. */
    @GameTest(template = "empty", batch = BATCH)
    public static void immune_to_brews(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BurnedWitch witch = witch(helper, 2, 2, 2);
        level.addFreshEntity(witch);
        // wolfsbane flask (hers or anyone's) and a plain poison flask as the control
        ThrownPotion wolfsbane = new ThrownPotion(level, TestSupport.player(helper, "p10w"));
        wolfsbane.setItem(WitchBrews.wolfsbaneFlask());
        wolfsbane.moveTo(witch.position());
        ThrownPotion poison = new ThrownPotion(level, TestSupport.player(helper, "p10w"));
        ItemStack flask = new ItemStack(Items.SPLASH_POTION);
        flask.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.empty(),
                List.of(new MobEffectInstance(MobEffects.POISON, 200, 0))));
        poison.setItem(flask);
        poison.moveTo(witch.position());
        if (!WitchBrews.isBrewProjectile(wolfsbane) || WitchBrews.isBrewProjectile(poison)) {
            problems.add("isBrewProjectile: wolfsbane " + WitchBrews.isBrewProjectile(wolfsbane) + ", poison " + WitchBrews.isBrewProjectile(poison));
        }
        // the poison flask does not shield her
        NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(poison, new EntityHitResult(witch)));
        if (witch.brewShielded()) {
            problems.add("a plain poison flask shielded her");
        }
        if (!witch.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0))) {
            problems.add("a plain effect was refused with no brew splash");
        }
        witch.removeAllEffects();
        // a wolfsbane splash does: effect and the flask's damage are refused in that tick
        NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(wolfsbane, new EntityHitResult(witch)));
        if (!witch.brewShielded()) {
            problems.add("the wolfsbane splash did not shield her");
        }
        if (witch.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 0)) || !witch.getActiveEffects().isEmpty()) {
            problems.add("an effect was applied during a brew splash: " + witch.getActiveEffects());
        }
        float health = witch.getHealth();
        witch.hurt(level.damageSources().indirectMagic(wolfsbane, null), 6.0F);
        if (witch.getHealth() != health) {
            problems.add("the flask's damage hurt her: " + witch.getHealth());
        }
        // a thrown_brew (remake) shields her the same way, through its own hit
        Projectile brew = WitchBrews.make(witch, WitchBrews.Kind.WASTING);
        brew.moveTo(witch.position());
        helper.runAfterDelay(2, () -> {
            if (witch.brewShielded()) {
                problems.add("the shield outlived its tick");
            }
            if (!witch.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0))) {
                problems.add("her effects stayed blocked after the splash");
            }
            witch.removeAllEffects();
            NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(brew, new EntityHitResult(witch)));
            if (!witch.brewShielded()) {
                problems.add("a thrown_brew did not shield her");
            }
            // a real flight: the Brew of Wasting hits her and a control pig beside her
            helper.runAfterDelay(2, () -> {
                Pig pig = EntityType.PIG.create(level);
                pig.moveTo(witch.position());
                level.addFreshEntity(pig);
                Projectile real = WitchBrews.make(witch, WitchBrews.Kind.WASTING);
                ((ThrowableItemProjectile) real).setOwner(null);
                real.moveTo(witch.getX(), witch.getY() + 2.4, witch.getZ());
                real.setDeltaMovement(0.0, -0.5, 0.0);
                level.addFreshEntity(real);
                helper.runAfterDelay(3, () -> {
                    if (!witch.getActiveEffects().isEmpty() || witch.getHealth() < witch.getMaxHealth()) {
                        problems.add("the Brew of Wasting reached her: " + witch.getActiveEffects() + " health " + witch.getHealth());
                    }
                    if (pig.getActiveEffects().isEmpty() && pig.getHealth() >= pig.getMaxHealth()) {
                        problems.add("the control pig was not affected either: the flask did not splash (removed " + real.isRemoved() + ")");
                    }
                    pig.discard();
                    real.discard();
                    brew.discard();
                    witch.discard();
                    TestSupport.done(helper, problems);
                });
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void loot_as_the_originals_roll(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, tc("entities/burned_witch")));
        if (table == LootTable.EMPTY) {
            problems.add("thaumicconcilium:entities/burned_witch did not load");
            TestSupport.done(helper, problems);
            return;
        }
        BurnedWitch witch = witch(helper, 2, 2, 2);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, witch)
                .withParameter(LootContextParams.ORIGIN, witch.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        Set<String> seen = new java.util.TreeSet<>();
        int kills = 600;
        int stacks = 0;
        int items = 0;
        for (int i = 0; i < kills; i++) {
            int stacksThisKill = 0;
            for (ItemStack s : table.getRandomItems(params)) {
                if (s.isEmpty()) {
                    continue;   // a count rolled 0 (the original's nextInt(3) can be 0)
                }
                stacksThisKill++;
                items += s.getCount();
                seen.add(id(s));
                if (s.getCount() > 2) {
                    problems.add(id(s) + " count " + s.getCount() + " without looting");
                }
            }
            if (stacksThisKill > 3) {
                problems.add("a kill dropped " + stacksThisKill + " stacks (at most 3 rolls)");
            }
            stacks += stacksThisKill;
        }
        Set<String> want = Set.of("minecraft:blaze_powder", "minecraft:ghast_tear", "witchery:foul_fume", "witchery:oil_of_vitriol",
                "witchery:reek_of_misfortune");
        if (!seen.equals(want)) {
            problems.add("she dropped " + seen);
        }
        // 2 rolls on average, each (0+1+2)/3 = 1 item on average
        double perKill = items / (double) kills;
        if (perKill < 1.6 || perKill > 2.4) {
            problems.add("items per kill " + perKill + " (expected about 2)");
        }
        TestSupport.done(helper, problems);
    }

    /**
     * The original adds nextInt(looting + 1) to each stack's nextInt(3) (BurnedWitch.java func_70628_a), so a stack's count is
     * the sum of U{0..2} and U{0..L}. Vanilla's enchanted_count_increase (round(L * uniform(0, 1))) has the same range and mean
     * but not the same spread at II and III (at III it gives count 5 1/18 of the time, the original 1/12), so the test checks
     * the range and every count's share at Looting 0 to III.
     */
    @GameTest(template = "empty", batch = BATCH)
    public static void loot_looting_bonus_as_the_original(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, tc("entities/burned_witch")));
        if (table == LootTable.EMPTY) {
            problems.add("thaumicconcilium:entities/burned_witch did not load");
            TestSupport.done(helper, problems);
            return;
        }
        var looting = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING);
        BurnedWitch witch = witch(helper, 2, 2, 2);
        int kills = 8000;
        for (int lvl = 0; lvl <= 3; lvl++) {
            net.minecraft.world.entity.monster.Zombie killer = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            ItemStack sword = new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
            if (lvl > 0) {
                sword.enchant(looting, lvl);
            }
            killer.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, sword);
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, witch)
                    .withParameter(LootContextParams.ORIGIN, witch.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().mobAttack(killer))
                    .withParameter(LootContextParams.ATTACKING_ENTITY, killer)
                    .withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, killer)
                    .create(LootContextParamSets.ENTITY);
            int max = 2 + lvl;
            int[] seen = new int[max + 2];
            int nonEmpty = 0;
            for (int i = 0; i < kills; i++) {
                for (ItemStack s : table.getRandomItems(params)) {
                    if (s.isEmpty()) {
                        continue;
                    }
                    if (s.getCount() > max) {
                        problems.add("Looting " + lvl + ": " + id(s) + " count " + s.getCount() + " (at most " + max + ")");
                        seen[max + 1]++;
                    } else {
                        seen[s.getCount()]++;
                    }
                    nonEmpty++;
                }
            }
            // share of count k among non-empty stacks: (ways to make k from 0..2 plus 0..lvl) / (3 * (lvl + 1) - 1)
            int total = 3 * (lvl + 1) - 1;   // all pairs but (0, 0)
            for (int k = 1; k <= max; k++) {
                int ways = 0;
                for (int a = 0; a <= 2; a++) {
                    int b = k - a;
                    if (b >= 0 && b <= lvl) {
                        ways++;
                    }
                }
                double want = ways / (double) total;
                double got = seen[k] / (double) nonEmpty;
                if (Math.abs(got - want) > 0.015) {
                    problems.add(String.format("Looting %d: count %d is %.3f of stacks (the original %.3f)", lvl, k, got, want));
                }
            }
            killer.discard();
        }
        witch.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void data_resolves(GameTestHelper helper) {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        for (ResourceLocation item : List.of(wc("brew_of_webs"), wc("brew_of_wasting"), wc("quartz_sphere"), wc("foul_fume"),
                wc("oil_of_vitriol"), wc("reek_of_misfortune"), tc("burned_witch_spawn_egg"))) {
            if (!BuiltInRegistries.ITEM.containsKey(item)) {
                problems.add("missing item " + item);
            }
        }
        for (ResourceLocation type : List.of(wc("thrown_brew"), wc("sun_grenade"), tc("burned_witch"))) {
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(type)) {
                problems.add("missing entity type " + type);
            }
        }
        if (!BuiltInRegistries.MOB_EFFECT.containsKey(WitchBrews.WEREWOLF_BOUND)) {
            problems.add("missing effect witchery:werewolf_bound");
        }
        // spawn: Nether monster list, weight from the config (5), group 1-1; not in plains
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Biome nether = biomes.get(ResourceLocation.withDefaultNamespace("nether_wastes"));
        Biome plains = biomes.get(ResourceLocation.withDefaultNamespace("plains"));
        var mine = nether.getMobSettings().getMobs(MobCategory.MONSTER).unwrap().stream().filter(e -> e.type == NetherPair.BURNED_WITCH.get()).toList();
        if (mine.size() != 1 || mine.get(0).getWeight().asInt() != TCConfig.burnedWitchSpawnWeight() || mine.get(0).minCount != 1
                || mine.get(0).maxCount != 1) {
            problems.add("Nether spawner entries: " + mine.stream().map(e -> e.getWeight() + " " + e.minCount + "-" + e.maxCount).toList());
        }
        if (TCConfig.burnedWitchSpawnWeight() != 5) {
            problems.add("spawn weight default " + TCConfig.burnedWitchSpawnWeight());
        }
        if (plains.getMobSettings().getMobs(MobCategory.MONSTER).unwrap().stream().anyMatch(e -> e.type == NetherPair.BURNED_WITCH.get())) {
            problems.add("she spawns in plains");
        }
        // scan aspects: man 4, magic 4, death 4, nether 4 (x2.5)
        var list = NetherPair.BURNED_WITCH.get().builtInRegistryHolder().getData(com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps.ENTITY_ASPECTS);
        if (list == null || list.size() != 4) {
            problems.add("scan aspects: " + list);
        }
        TestSupport.done(helper, problems);
    }

    /** The hidden bestiary entry loads with Witchery (child of 'fallen') and is absent without it. */
    @GameTest(template = "empty", batch = BATCH)
    public static void burned_witch_research_entry(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var research = helper.getLevel().registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var entry = research.get(tc("burned_witch"));
        if (ModList.get().isLoaded("witchery")) {
            if (entry == null) {
                problems.add("research burned_witch missing with witchery");
            } else if (!entry.hasMeta(com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta.HIDDEN)) {
                problems.add("research burned_witch is not hidden");
            }
        } else if (entry != null) {
            problems.add("research burned_witch present without witchery");
        }
        TestSupport.done(helper, problems);
    }

    /** Without Witchery nothing of hers exists. */
    @GameTest(template = "empty", batch = BATCH)
    public static void absent_without_witchery(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("witchery")) {
            for (String name : List.of("burned_witch", "burned_witch_spawn_egg")) {
                if (BuiltInRegistries.ENTITY_TYPE.containsKey(tc(name)) || BuiltInRegistries.ITEM.containsKey(tc(name))) {
                    problems.add(name + " registered without witchery");
                }
            }
            var table = helper.getLevel().getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, tc("entities/burned_witch")));
            if (table != LootTable.EMPTY) {
                problems.add("her loot table loaded without witchery");
            }
        }
        TestSupport.done(helper, problems);
    }
}
