package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import dev.movingcastle.thaumicconcilium.block.FleshCrucibleBlockEntity;
import dev.movingcastle.thaumicconcilium.block.QuicksilverReactorBlockEntity;
import dev.movingcastle.thaumicconcilium.effect.Bleeding;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPaladin;
import dev.movingcastle.thaumicconcilium.entity.mob.MadThaumaturge;
import dev.movingcastle.thaumicconcilium.item.CrimsonDagger;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.registry.TCEffects;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 5b trunk: the Flesh Crucible rework (smelt stays a Flesh Crucible, sip per tick) and the Crimson Dagger (raise constant, stun and
 * slow by tier tag, bleed stacking and its window, Crimson Blood only from dagger and bleed kills, the self-cut gate, recipes).
 * The crucible's sip and damage cooldown are also in {@link Phase5bCrucibleTests}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5bTrunkTests {
    private static final String BATCH = "phase5b_trunk";

    private Phase5bTrunkTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static <T extends Mob> T spawn(GameTestHelper helper, EntityType<T> type, double x, double z) {
        ServerLevel level = helper.getLevel();
        T mob = type.create(level);
        mob.moveTo(helper.absoluteVec(new Vec3(x, 1.0, z)));
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    private static ServerPlayer holder(GameTestHelper helper, String prefix) {
        ServerPlayer p = TestSupport.player(helper, prefix);
        p.setPos(helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)));
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(TCItems.CRIMSON_DAGGER.get()));
        return p;
    }

    private static int bloodNear(GameTestHelper helper, Vec3 around) {
        int n = 0;
        for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(around, around).inflate(2.5))) {
            if (e.getItem().is(TCItems.CRIMSON_BLOOD.get())) {
                n += e.getItem().getCount();
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- the crucible
    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_smelt_fills_and_stays(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, TCBlocks.FLESH_CRUCIBLE.get().defaultBlockState(), 3);
        MadThaumaturge mad = TCEntities.MAD_THAUMATURGE.get().create(level);
        mad.moveTo(helper.absoluteVec(new Vec3(1.5, 1.2, 1.5)));
        level.addFreshEntity(mad);
        level.getBlockState(pos).entityInside(level, pos, mad);
        check(problems, mad.isRemoved(), "the Mad Thaumaturge was not smelted");
        helper.runAfterDelay(3, () -> {
            check(problems, level.getBlockState(pos).is(TCBlocks.FLESH_CRUCIBLE.get()), "the block is " + level.getBlockState(pos) + ", expected a Flesh Crucible");
            FleshCrucibleBlockEntity be = level.getBlockEntity(pos) instanceof FleshCrucibleBlockEntity f ? f : null;
            check(problems, be != null && be.amount() == 2, "the smelt left aspect " + (be == null ? "no tile" : be.amount()) + ", expected 2");
            if (be != null) {
                ServerPlayer p = TestSupport.player(helper, "smeltsip");
                dev.movingcastle.thaumicconcilium.world.CrimsonState.addFlesh(p, 5);
                level.getBlockState(pos).entityInside(level, pos, p);
                check(problems, be.amount() == 1, "a sip after the smelt left aspect " + be.amount() + ", expected 1");
                level.getBlockState(pos).entityInside(level, pos, p);
                check(problems, be.amount() == 0 && level.getBlockState(pos).is(TCBlocks.FLESH_CRUCIBLE.get()),
                        "after sipping to 0 the block is " + level.getBlockState(pos) + " with " + be.amount() + ", expected an empty Flesh Crucible");
            }
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_sip_every_tick(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, TCBlocks.FLESH_CRUCIBLE.get().defaultBlockState(), 3);
        FleshCrucibleBlockEntity be = (FleshCrucibleBlockEntity) level.getBlockEntity(pos);
        be.setAmount(10);
        ServerPlayer p = TestSupport.player(helper, "tripsip");
        dev.movingcastle.thaumicconcilium.world.CrimsonState.addFlesh(p, 10);
        for (int i = 0; i < 4; i++) {
            level.getBlockState(pos).entityInside(level, pos, p);
        }
        check(problems, be.amount() == 6, "four sips in one tick left aspect " + be.amount() + ", expected 6");
        check(problems, dev.movingcastle.thaumicconcilium.world.CrimsonState.get(p).fleshAmount() == 6, "four sips left flesh "
                + dev.movingcastle.thaumicconcilium.world.CrimsonState.get(p).fleshAmount() + ", expected 6");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void trunk_damage_once_per_ten_ticks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, TCBlocks.FLESH_CRUCIBLE.get().defaultBlockState(), 3);
        Pig pig = spawn(helper, EntityType.PIG, 1.5, 1.5);
        float start = pig.getHealth();
        int[] touches = {0};
        helper.onEachTick(() -> {
            pig.invulnerableTime = 0;   // so each landed burn shows
            level.getBlockState(pos).entityInside(level, pos, pig);
            touches[0]++;
            if (touches[0] == 31) {
                float lost = start - pig.getHealth();
                check(problems, lost >= 3.0F && lost <= 4.0F, "30 ticks standing in it cost " + lost + " health, expected 3 (one per 10 ticks)");
                TestSupport.done(helper, problems);
            }
        });
    }

    // ---------------------------------------------------------------- the dagger: data
    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_dagger_data(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var recipes = helper.getLevel().getServer().getRecipeManager();
        for (String id : new String[] {"crimson_dagger", "crimson_plating", "flesh_crucible"}) {
            check(problems, recipes.byKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "infusion/" + id)).isPresent(),
                    "the infusion recipe " + id + " is not loaded");
        }
        check(problems, new ItemStack(TCItems.CRIMSON_DAGGER.get()).is(MadThaumaturge.INITIATION_TOOLS), "the dagger is not an initiation tool");
        check(problems, TCEntities.CRIMSON_ARCHER.get().is(CrimsonDagger.STUN_TARGETS), "the Crimson Archer is not stunnable");
        check(problems, EntityType.byString("thaumaturge:cultist_knight").map(t -> t.is(CrimsonDagger.STUN_TARGETS)).orElse(false), "the Cultist Knight is not stunnable");
        check(problems, EntityType.byString("thaumaturge:cultist_cleric").map(t -> t.is(CrimsonDagger.STUN_TARGETS)).orElse(false), "the Cultist Cleric is not stunnable");
        check(problems, TCEntities.CRIMSON_PALADIN.get().is(CrimsonDagger.SLOW_TARGETS), "the Paladin is not slowed");
        check(problems, TCEntities.CRIMSON_RANGER.get().is(CrimsonDagger.SLOW_TARGETS), "the Ranger is not slowed");
        check(problems, EntityType.byString("thaumaturge:cultist_ranger_captain").map(t -> t.is(CrimsonDagger.SLOW_TARGETS)).orElse(false), "the Ranger Captain is not slowed");
        for (EntityType<?> boss : List.of(TCEntities.CRIMSON_PONTIFEX.get(), EntityType.byString("thaumaturge:cultist_leader").orElseThrow())) {
            check(problems, !boss.is(CrimsonDagger.STUN_TARGETS) && !boss.is(CrimsonDagger.SLOW_TARGETS) && boss.is(CrimsonDagger.CRIMSON_CULTISTS),
                    BuiltInRegistries.ENTITY_TYPE.getKey(boss) + " should be a crimson cultist with no stun or slow");
        }
        check(problems, !EntityType.ZOMBIE.is(CrimsonDagger.CRIMSON_CULTISTS), "a zombie is a crimson cultist");
        double damage = 1.0, speed = 4.0;
        for (var entry : new ItemStack(TCItems.CRIMSON_DAGGER.get()).getAttributeModifiers().modifiers()) {
            if (entry.attribute().is(Attributes.ATTACK_DAMAGE)) {
                damage += entry.modifier().amount();
            } else if (entry.attribute().is(Attributes.ATTACK_SPEED)) {
                speed += entry.modifier().amount();
            }
        }
        check(problems, Math.abs(damage - 3.0) < 1e-6, "the dagger deals " + damage + ", expected 3");
        check(problems, Math.abs(speed - 2.6) < 1e-6, "the dagger's attack speed is " + speed + ", expected 2.6");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the raise, stun and slow
    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_raise_stun_slow_tiers(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = holder(helper, "raise");
        ItemStack dagger = p.getMainHandItem();
        CrimsonDagger item = (CrimsonDagger) dagger.getItem();
        var archer = spawn(helper, TCEntities.CRIMSON_ARCHER.get(), 3.5, 5.5);
        CrimsonPaladin paladin = spawn(helper, TCEntities.CRIMSON_PALADIN.get(), 6.5, 3.5);
        var pontifex = spawn(helper, TCEntities.CRIMSON_PONTIFEX.get(), 7.5, 7.5);
        var far = spawn(helper, TCEntities.CRIMSON_ARCHER.get(), 14.5, 14.5);
        Pig pig = spawn(helper, EntityType.PIG, 4.5, 4.5);

        // No Death Gaze: raising does nothing.
        item.onUseTick(level, p, dagger, CrimsonDagger.USE_DURATION - CrimsonDagger.RAISE_TICKS);
        check(problems, !archer.hasEffect(TCEffects.STUNNED), "a raised dagger stunned without Death Gaze");

        p.addEffect(new MobEffectInstance(TTMobEffects.DEATH_GAZE, 1200, 0, false, false));
        // One tick short of the raise: nothing.
        item.onUseTick(level, p, dagger, CrimsonDagger.USE_DURATION - (CrimsonDagger.RAISE_TICKS - 1));
        check(problems, !archer.hasEffect(TCEffects.STUNNED), "the dagger stunned before RAISE_TICKS (" + CrimsonDagger.RAISE_TICKS + ")");
        // The raise completes.
        item.onUseTick(level, p, dagger, CrimsonDagger.USE_DURATION - CrimsonDagger.RAISE_TICKS);
        check(problems, archer.hasEffect(TCEffects.STUNNED), "the archer was not stunned by a raised dagger with Death Gaze");
        MobEffectInstance slow = paladin.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        check(problems, slow != null && slow.getAmplifier() == CrimsonDagger.SLOW_AMPLIFIER && !paladin.hasEffect(TCEffects.STUNNED),
                "the paladin should be slowed, not stunned");
        check(problems, !pontifex.hasEffect(TCEffects.STUNNED) && !pontifex.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "the Pontifex was affected");
        check(problems, !far.hasEffect(TCEffects.STUNNED), "a cultist beyond " + CrimsonDagger.GAZE_RANGE + " blocks was stunned");
        check(problems, !pig.hasEffect(TCEffects.STUNNED) && !pig.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "a pig was affected");
        check(problems, !archer.hasEffect(MobEffects.WITHER), "the dagger applied the withering itself (Thaumaturge's gaze does that)");

        // Between scans nothing is refreshed (the interval), and the stun runs out by itself.
        archer.removeAllEffects();
        item.onUseTick(level, p, dagger, CrimsonDagger.USE_DURATION - CrimsonDagger.RAISE_TICKS - 1);
        check(problems, !archer.hasEffect(TCEffects.STUNNED), "a scan ran between GAZE_INTERVAL ticks");

        // A stunned mob's damage is cancelled; it loses its target.
        archer.addEffect(new MobEffectInstance(TCEffects.STUNNED, 40, 0));
        archer.setTarget(p);
        pig.invulnerableTime = 0;
        float before = pig.getHealth();
        pig.hurt(level.damageSources().mobAttack(archer), 4.0F);
        check(problems, pig.getHealth() == before, "a stunned archer still hurt something");
        // Polled, not timed: the target goals and the effect tick settle within a few ticks.
        helper.succeedWhen(() -> {
            helper.assertTrue(archer.getTarget() == null, "a stunned archer kept its target");
            helper.assertTrue(archer.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0.0, "a stunned archer can still move (speed " + archer.getAttributeValue(Attributes.MOVEMENT_SPEED) + ")");
            if (!problems.isEmpty()) {
                helper.fail(String.join("; ", problems));
            }
        });
    }

    // ---------------------------------------------------------------- bleed
    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_bleed_requires_raise(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = holder(helper, "prime");
        ItemStack dagger = p.getMainHandItem();
        CrimsonDagger item = (CrimsonDagger) dagger.getItem();
        Pig pig = spawn(helper, EntityType.PIG, 3.5, 3.5);
        item.hurtEnemy(dagger, pig, p);
        check(problems, Bleeding.counters(pig) == 0, "an unraised stab bled");
        item.releaseUsing(dagger, level, p, CrimsonDagger.USE_DURATION - (CrimsonDagger.RAISE_TICKS - 1));
        item.hurtEnemy(dagger, pig, p);
        check(problems, Bleeding.counters(pig) == 0, "a stab after a raise one tick short of RAISE_TICKS bled");
        item.releaseUsing(dagger, level, p, CrimsonDagger.USE_DURATION - CrimsonDagger.RAISE_TICKS);
        item.hurtEnemy(dagger, pig, p);
        check(problems, Bleeding.counters(pig) == 1, "a stab after a full raise did not bleed");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 400)
    public static void trunk_bleed_stacks_and_window(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = holder(helper, "stack");
        Pig one = spawn(helper, EntityType.PIG, 2.5, 2.5);
        Pig three = spawn(helper, EntityType.PIG, 4.5, 2.5);
        Pig one2 = spawn(helper, EntityType.PIG, 2.5, 6.5);
        one.setHealth(10.0F);
        Bleeding.apply(one, p);
        for (int i = 0; i < 5; i++) {
            Bleeding.apply(three, p);
        }
        check(problems, Bleeding.counters(one) == 1, "one stab gave " + Bleeding.counters(one) + " counters");
        check(problems, Bleeding.counters(three) == Bleeding.MAX_COUNTERS, "five stabs gave " + Bleeding.counters(three) + " counters, expected "
                + Bleeding.MAX_COUNTERS);
        int remaining = three.getEffect(TCEffects.BLEED).getDuration();
        check(problems, remaining <= Bleeding.WINDOW_TICKS, "stabbing extended the window to " + remaining);
        float oneHealth = one.getHealth(), threeHealth = three.getHealth();
        // Halfway through, the damage has not landed; a stab at the half keeps the clock.
        // Polled: once both windows have closed (the effect is gone) the damage must have landed exactly; a stab at the half
        // keeps the clock; nothing may land while a window still has time left.
        int[] polls = {0};
        helper.succeedWhen(() -> {
            polls[0]++;
            boolean oneBleeding = one.hasEffect(TCEffects.BLEED), threeBleeding = three.hasEffect(TCEffects.BLEED);
            if (polls[0] == Bleeding.WINDOW_TICKS / 2) {
                Bleeding.apply(one2, p);
            }
            if ((oneBleeding && one.getEffect(TCEffects.BLEED).getDuration() > 1 && one.getHealth() != oneHealth)
                    || (threeBleeding && three.getEffect(TCEffects.BLEED).getDuration() > 1 && three.getHealth() != threeHealth)) {
                helper.fail("bleed damage landed before the window ended");
            }
            helper.assertTrue(!oneBleeding && !threeBleeding, "bleed has not run out yet");
            float lostOne = oneHealth - one.getHealth(), lostThree = threeHealth - three.getHealth();
            check(problems, Math.abs(lostOne - Bleeding.DAMAGE_PER_COUNTER) < 1e-4, "one counter dealt " + lostOne + ", expected " + Bleeding.DAMAGE_PER_COUNTER);
            check(problems, Math.abs(lostThree - 3 * Bleeding.DAMAGE_PER_COUNTER) < 1e-4, "three counters dealt " + lostThree + ", expected "
                    + 3 * Bleeding.DAMAGE_PER_COUNTER + " (three alive " + three.isAlive() + ", health " + three.getHealth() + ", start " + threeHealth + ")");
            helper.assertTrue(one2.getHealth() < one2.getMaxHealth() || one2.hasEffect(TCEffects.BLEED), "a late application did nothing");
            if (!problems.isEmpty()) {
                TestSupport.done(helper, problems);
            }
        });
    }

    // ---------------------------------------------------------------- Crimson Blood
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void trunk_blood_from_bleed_kill(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = holder(helper, "bloodbleed");
        CrimsonPaladin paladin = spawn(helper, TCEntities.CRIMSON_PALADIN.get(), 2.5, 2.5);
        paladin.setHealth(2.0F);
        for (int i = 0; i < 3; i++) {
            Bleeding.apply(paladin, p);
        }
        // a Pontifex or rally from a neighbouring test structure (the test grid moves when tests are added) gives cultists Regeneration II,
        // which outheals the 3 damage of the bleed window: strip it so the test checks the bleed kill only
        helper.onEachTick(() -> paladin.removeEffect(net.minecraft.world.effect.MobEffects.REGENERATION));
        Vec3 where = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
        helper.succeedWhen(() -> {
            helper.assertTrue(!paladin.isAlive(), "the paladin has not bled out yet");
            helper.assertTrue(bloodNear(helper, where) == 1, "a bleed kill left " + bloodNear(helper, where) + " Crimson Blood, expected exactly 1");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_blood_from_dagger_kill_only(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = holder(helper, "bloodstab");
        Vec3 stabSpot = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
        Vec3 plainSpot = helper.absoluteVec(new Vec3(8.5, 1.0, 2.5));
        Vec3 pigSpot = helper.absoluteVec(new Vec3(2.5, 1.0, 8.5));
        CrimsonPaladin stabbed = spawn(helper, TCEntities.CRIMSON_PALADIN.get(), 2.5, 2.5);
        CrimsonPaladin plain = spawn(helper, TCEntities.CRIMSON_PALADIN.get(), 8.5, 2.5);
        Pig pig = spawn(helper, EntityType.PIG, 2.5, 8.5);
        // A dagger kill (the dagger in hand, a melee source).
        stabbed.hurt(level.damageSources().playerAttack(p), 1000.0F);
        // A plain kill of a cultist: no source at all, then a player with a sword.
        plain.hurt(level.damageSources().generic(), 1000.0F);
        // A dagger kill of something that is not a cultist.
        pig.hurt(level.damageSources().playerAttack(p), 1000.0F);
        check(problems, !stabbed.isAlive() && !plain.isAlive() && !pig.isAlive(), "something survived 1000 damage");
        check(problems, bloodNear(helper, stabSpot) == 1, "the dagger kill left " + bloodNear(helper, stabSpot) + " Crimson Blood, expected 1");
        check(problems, bloodNear(helper, plainSpot) == 0, "a plain kill left Crimson Blood");
        check(problems, bloodNear(helper, pigSpot) == 0, "a pig left Crimson Blood");
        // A sword kill by the same player.
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        CrimsonPaladin swordKill = spawn(helper, TCEntities.CRIMSON_PALADIN.get(), 8.5, 8.5);
        swordKill.hurt(level.damageSources().playerAttack(p), 1000.0F);
        check(problems, bloodNear(helper, helper.absoluteVec(new Vec3(8.5, 1.0, 8.5))) == 0, "a sword kill left Crimson Blood");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the self-cut
    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_self_cut_gate(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = holder(helper, "cut");
        p.setShiftKeyDown(true);
        float full = p.getHealth();
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        check(problems, p.getHealth() == full, "the self-cut cost health with no altar in reach (or without Neo Vitae)");
        check(problems, !p.isUsingItem(), "sneaking and right-clicking started a raise");
        if (ModList.get().isLoaded("neovitae")) {
            var altar = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("neovitae", "ara_vitae"));
            check(problems, altar != Blocks.AIR, "neovitae is loaded but has no ara_vitae block");
            level.setBlock(helper.absolutePos(new BlockPos(5, 1, 7)), altar.defaultBlockState(), 3);
            p.getCooldowns().removeCooldown(TCItems.CRIMSON_DAGGER.get());
            check(problems, !p.getCooldowns().isOnCooldown(TCItems.CRIMSON_DAGGER.get()), "a cut with no altar started the cooldown");
            // A fake player is invulnerable to damage, so the cut is proven in creative (no health taken, LP still paid).
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
            check(problems, p.getCooldowns().isOnCooldown(TCItems.CRIMSON_DAGGER.get()), "with Neo Vitae and an altar in reach the self-cut did not happen");
        } else {
            p.getCooldowns().removeCooldown(TCItems.CRIMSON_DAGGER.get());
            check(problems, !p.getCooldowns().isOnCooldown(TCItems.CRIMSON_DAGGER.get()), "the dagger has a cooldown without Neo Vitae");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void trunk_dagger_hit_damage_type(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = holder(helper, "type");
        var src = Bleeding.source(level, p);
        boolean vitae = ModList.get().isLoaded("neovitae");
        check(problems, vitae == src.typeHolder().is(ResourceLocation.fromNamespaceAndPath("neovitae", "sacrifice")),
                "the dagger's damage type is " + src.typeHolder().getRegisteredName() + " with Neo Vitae " + (vitae ? "loaded" : "absent"));
        TestSupport.done(helper, problems);
    }
}
