package dev.movingcastle.packtest;

import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.mojang.serialization.JsonOps;
import dev.movingcastle.gadomancy.aura.AuraEffectHandler;
import dev.movingcastle.gadomancy.aura.effect.AuraEffect;
import dev.movingcastle.thaumicconcilium.aura.DisarmEffect;
import dev.movingcastle.thaumicconcilium.aura.FeedPlayersEffect;
import dev.movingcastle.thaumicconcilium.aura.MeteorShowerEffect;
import dev.movingcastle.thaumicconcilium.aura.ProlongEffectsEffect;
import dev.movingcastle.thaumicconcilium.aura.ProvokeEffect;
import dev.movingcastle.thaumicconcilium.aura.RepelEffect;
import dev.movingcastle.thaumicconcilium.aura.ResetBreedingEffect;
import dev.movingcastle.thaumicconcilium.aura.SmeltItemsEffect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 8-5: the seven sin pylon effects (Concilium's aura effect types, bound in Gadomancy's data map). Each type fired by hand with a
 * short range, as in {@link GadomancyEffectTests}; the shipped table and research entries are checked against the loaded registries.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase85SinAuraTests {
    private static final String BATCH = "phase85_sin_aura";

    private Phase85SinAuraTests() {
    }

    private static AuraEffect effect(String json) {
        return AuraEffect.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static AuraEffect bound(ServerLevel level, String aspect) {
        Holder<IAspect> holder = level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY)
                .getHolder(ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.parse(aspect))).orElse(null);
        return holder == null ? null : AuraEffectHandler.bound(holder);
    }

    private static <T extends Mob> T mob(ServerLevel level, EntityType<T> type, BlockPos at) {
        T mob = type.create(level);
        mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void sin_table_binds_and_research_loads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        String[][] expected = {{"forbiddenmagic:desidia", "prolong_effects"}, {"forbiddenmagic:gula", "feed_players"},
                {"thaumadditions:infernum", "smelt_items"}, {"forbiddenmagic:invidia", "disarm"}, {"forbiddenmagic:ira", "provoke"},
                {"forbiddenmagic:luxuria", "reset_breeding"}, {"forbiddenmagic:superbia", "repel"}};
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        for (String[] e : expected) {
            AuraEffect bound = bound(level, e[0]);
            if (bound == null || dev.movingcastle.thaumicconcilium.registry.TCAuraEffects.TYPES.getEntries().stream()
                    .noneMatch(h -> h.getId().getPath().equals(e[1]) && h.get() == bound.type())) {
                problems.add(e[0] + " is not bound to thaumicconcilium:" + e[1] + ": " + bound);
            }
            ResourceLocation key = ResourceLocation.parse("gadomancy:aura/" + e[0].replace(':', '/'));
            if (!entries.containsKey(key)) {
                problems.add("research entry missing: " + key);
            }
        }
        AuraEffect superbia = bound(level, "forbiddenmagic:superbia");
        if (superbia == null || superbia.timing().range() != 32.0 || superbia.timing().interval() != 8) {
            problems.add("superbia timing is off: " + superbia);
        }
        for (String a : new String[]{"terminus"}) {
            if (bound(level, "thaumaturge:" + a) != null) {
                problems.add(a + " is bound");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void smelt_keeps_the_count(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        ItemEntity raw = new ItemEntity(level, origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, new ItemStack(Items.RAW_IRON, 5));
        ItemEntity plain = new ItemEntity(level, origin.getX() + 1.5, origin.getY(), origin.getZ() + 0.5, new ItemStack(Items.STICK, 3));
        level.addFreshEntity(raw);
        level.addFreshEntity(plain);
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"thaumicconcilium:smelt_items\",\"range\":4.0}"));
        if (!raw.getItem().is(Items.IRON_INGOT) || raw.getItem().getCount() != 5) {
            problems.add("raw iron x5 became " + raw.getItem());
        }
        if (!plain.getItem().is(Items.STICK) || plain.getItem().getCount() != 3) {
            problems.add("sticks changed to " + plain.getItem());
        }
        raw.discard();
        plain.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void luxuria_resets_cooldown_not_babies(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        Cow adult = mob(level, EntityType.COW, origin.east());
        Cow baby = mob(level, EntityType.COW, origin.west());
        adult.setAge(6000);
        baby.setAge(-1200);
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"thaumicconcilium:reset_breeding\",\"range\":4.0}"));
        if (adult.getAge() != 0) {
            problems.add("cooling cow age " + adult.getAge());
        }
        if (baby.getAge() != -1200) {
            problems.add("baby age changed to " + baby.getAge());
        }
        adult.discard();
        baby.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void gula_feeds_players(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = TestSupport.player(helper, "gula");
        player.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        player.getFoodData().setFoodLevel(5);
        // a fake player is not in the level's entity lookup, so the entity pass cannot find it: hand it to the effect directly
        AuraEffect feed = effect("{\"type\":\"thaumicconcilium:feed_players\",\"range\":4.0}");
        if (!feed.appliesTo(player)) {
            problems.add("gula does not apply to a player");
        } else {
            feed.affectEntity(level, origin, player);
        }
        if (player.getFoodData().getFoodLevel() != 6) {
            problems.add("food level " + player.getFoodData().getFoodLevel() + ", expected 6");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void ira_gives_a_zombie_a_target(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        Zombie zombie = mob(level, EntityType.ZOMBIE, origin.east());
        Cow cow = mob(level, EntityType.COW, origin.east(3));
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"thaumicconcilium:provoke\",\"range\":4.0}"));
        if (zombie.getLastHurtByMob() != cow) {
            problems.add("zombie's revenge target is " + zombie.getLastHurtByMob());
        }
        zombie.discard();
        cow.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void invidia_disarms_mobs_not_players(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        Zombie zombie = mob(level, EntityType.ZOMBIE, origin.east());
        zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        ServerPlayer player = TestSupport.player(helper, "invidia");
        player.setPos(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        AuraEffect disarm = effect("{\"type\":\"thaumicconcilium:disarm\",\"range\":4.0}");
        AuraEffectHandler.fire(level, origin, disarm);
        if (disarm.appliesTo(player)) {
            problems.add("invidia applies to a player");
        }
        if (!zombie.getMainHandItem().isEmpty()) {
            problems.add("zombie still holds " + zombie.getMainHandItem());
        }
        boolean dropped = !level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(5), i -> i.getItem().is(Items.IRON_SWORD)).isEmpty();
        if (!dropped) {
            problems.add("no sword dropped");
        }
        if (!player.getMainHandItem().is(Items.DIAMOND_SWORD)) {
            problems.add("the player was disarmed");
        }
        level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(5)).forEach(ItemEntity::discard);
        zombie.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void desidia_prolongs_but_keeps_infinite(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        Cow cow = mob(level, EntityType.COW, origin.east());
        cow.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 100, 1));
        cow.addEffect(new MobEffectInstance(MobEffects.GLOWING, MobEffectInstance.INFINITE_DURATION, 0));
        AuraEffectHandler.fire(level, origin, effect("{\"type\":\"thaumicconcilium:prolong_effects\",\"range\":4.0}"));
        MobEffectInstance haste = cow.getEffect(MobEffects.DIG_SPEED);
        if (haste == null || haste.getDuration() != 120 || haste.getAmplifier() != 1) {
            problems.add("haste is " + haste);
        }
        MobEffectInstance glow = cow.getEffect(MobEffects.GLOWING);
        if (glow == null || !glow.isInfiniteDuration()) {
            problems.add("glowing is " + glow);
        }
        cow.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void superbia_pushes_as_the_original_within_32(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        Zombie near = mob(level, EntityType.ZOMBIE, origin.east(3));
        Zombie far = mob(level, EntityType.ZOMBIE, origin.east(40));
        // user decision S1 (2026-11-27): the original's vector, ((x - ox) * 2, y, (z - oz) * 2) minus the centre, normalised above 1
        Vec3 expected = new Vec3((near.getX() - origin.getX()) * 2.0, near.getY(), (near.getZ() - origin.getZ()) * 2.0)
                .subtract(near.getBoundingBox().getCenter());
        if (expected.length() > 1.0) {
            expected = expected.normalize();
        }
        AuraEffect repel = effect("{\"type\":\"thaumicconcilium:repel\",\"range\":64.0}");
        AuraEffectHandler.fire(level, origin, repel);
        Vec3 push = near.getDeltaMovement();
        if (!RepelEffect.FAITHFUL_VECTOR) {
            problems.add("FAITHFUL_VECTOR is false: decision S1 is the original's vector");
        } else if (push.distanceTo(expected) > 1.0E-3) {
            problems.add("near zombie push is " + push + ", expected " + expected);
        }
        if (far.getDeltaMovement().horizontalDistanceSqr() > 1.0E-6) {
            problems.add("far zombie moved: " + far.getDeltaMovement());
        }
        near.discard();
        far.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void meteor_shower_spawns_ten_orbs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(3, 2, 3));
        AuraEffect meteor = effect("{\"type\":\"thaumicconcilium:meteor_shower\",\"range\":4.0}");
        AABB sky = new AABB(origin.getX() - 8, level.getMaxBuildHeight() - 2, origin.getZ() - 8, origin.getX() + 8, level.getMaxBuildHeight() + 2, origin.getZ() + 8);
        // the effect picks the stone shower or (with Horizons) the Brethren Moon at random: this checks the shower, U1 tests the moon
        MeteorShowerEffect.stoneShower(level, origin);
        List<LargeFireball> orbs = level.getEntitiesOfClass(LargeFireball.class, sky);
        if (orbs.size() != 10) {
            problems.add(orbs.size() + " orbs, expected 10");
        }
        for (LargeFireball orb : orbs) {
            if (!(orb instanceof MeteorShowerEffect.MeteorOrb m) || m.strength() != 20 || orb.getDeltaMovement().y > -0.05) {
                problems.add("orb is off: " + orb);
                break;
            }
        }
        orbs.forEach(LargeFireball::discard);
        if (bound(level, "thaumaturge:terminus") != null) {
            problems.add("terminus is bound");
        }
        TestSupport.done(helper, problems);
    }
}
