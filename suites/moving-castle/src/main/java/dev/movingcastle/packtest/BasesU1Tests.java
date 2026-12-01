package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.cast.SpellTarget;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPartKind;
import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import dev.movingcastle.thaumicbases.ThaumicBases;
import dev.movingcastle.thaumicbases.registry.TBAttachments;
import dev.movingcastle.thaumicbases.ukulele.HealthPin;
import dev.movingcastle.thaumicbases.ukulele.UkuleleEffects;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases U-1 part 2: the eight song spell parts (registry, the targeted cores, two casts end to end through {@code Spells.cast}, the
 * resistance health pin, the lang keys). Batch {@code bases_u1_}. The parts are registered by {@code @GameTestHolder} alone.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesU1Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";
    private static final String[] VARIANTS = {"knowledge", "calming", "electric", "resistance", "buffing", "confusion", "growth", "love"};

    private BasesU1Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    /** A 7x7 stone floor with six blocks of air above, 150 blocks over the test slot; returns its centre block. */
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
        clearEntities(level, centre);
        return centre;
    }

    private static void clearEntities(ServerLevel level, BlockPos centre) {
        String tag = tag(centre);
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(centre).inflate(10, 14, 10))) {
            if (m.getTags().contains(tag)) {
                m.discard();
            }
        }
        for (ExperienceOrb o : level.getEntitiesOfClass(ExperienceOrb.class, new AABB(centre).inflate(2, 4, 2))) {
            o.discard();
        }
    }

    private static <T extends net.minecraft.world.entity.Entity> T spawn(BlockPos c, ServerLevel level, EntityType<T> type, Vec3 at) {
        return spawnTagged(tag(c), level, type, at);
    }

    private static String tag(BlockPos c) {
        return "u1_" + c.asLong();
    }

    private static <T extends net.minecraft.world.entity.Entity> T spawnTagged(String tag, ServerLevel level, EntityType<T> type, Vec3 at) {
        T e = type.create(level);
        e.setPos(at.x, at.y, at.z);
        e.addTag(tag);
        if (e instanceof Mob mob) {
            mob.setNoAi(true);
        }
        level.addFreshEntity(e);
        return e;
    }

    private static ServerPlayer playerAt(GameTestHelper helper, String prefix, BlockPos centre) {
        ServerPlayer p = TestSupport.player(helper, prefix);
        p.setPos(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 0.5);
        // U-2 song gate: a song spell is cast only while its caster plays the ukulele
        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,
                new ItemStack(dev.movingcastle.thaumicbases.registry.TBItems.UKULELE.get()));
        p.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
        return p;
    }

    private static SpellNode node(String ns, String part, SpellNode... children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of(children));
    }

    private static Spell spell(SpellNode... children) {
        return new Spell(CastStyle.INSTANT, new SpellNode(Spell.ORIGIN, Optional.empty(), java.util.Map.of(), List.of(children)));
    }

    private static double orbValue(ServerLevel level, Vec3 at) {
        int sum = 0;
        for (ExperienceOrb o : level.getEntitiesOfClass(ExperienceOrb.class, new AABB(at, at).inflate(2))) {
            sum += o.getValue();
        }
        return sum;
    }

    // ---------------------------------------------------------------- registry

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_parts_registered(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var parts = level.registryAccess().registryOrThrow(SpellPart.REGISTRY_KEY);
        for (String v : VARIANTS) {
            SpellPart p = parts.get(id("song_" + v));
            if (p == null) {
                problems.add("spell part song_" + v + " is missing");
                continue;
            }
            expect(problems, p.behavior().type().kind() == SpellPartKind.EFFECT, "song_" + v + " is not an effect");
            expect(problems, p.research().isPresent() && p.research().get().entry().equals(id("ukulele_" + v)), "song_" + v + " research gate " + p.research());
            expect(problems, p.icon().equals(id("textures/foci/song_" + v + ".png")), "song_" + v + " icon " + p.icon());
            boolean hasDuration = p.settings().stream().anyMatch(s -> s.key().equals("duration"));
            expect(problems, hasDuration == v.equals("resistance"), "song_" + v + " duration setting present: " + hasDuration);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the cores

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_knowledge_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1k", c);
        UkuleleEffects.knowledgeAt(level, null, p);
        double got = orbValue(level, p.position()) + p.totalExperience;
        expect(problems, got >= 1 && got <= 3, "knowledge gave " + got + " experience, expected 1-3");
        Zombie z = spawn(c, level, EntityType.ZOMBIE, Vec3.atBottomCenterOf(c.above()));
        double before = orbValue(level, z.position());
        UkuleleEffects.knowledgeAt(level, p, z);
        expect(problems, orbValue(level, z.position()) == before, "knowledge gave orbs for a zombie");
        clearEntities(level, c);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_calming_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1c", c);
        UkuleleEffects.calmingAt(level, null, p);
        MobEffectInstance first = p.getEffect(TTMobEffects.WARP_WARD);
        expect(problems, first != null && first.getDuration() == 200, "first calming gave " + (first == null ? "nothing" : first.getDuration()) + " ticks, expected 200");
        UkuleleEffects.calmingAt(level, null, p);
        MobEffectInstance second = p.getEffect(TTMobEffects.WARP_WARD);
        expect(problems, second != null && second.getDuration() == 320, "second calming gave " + (second == null ? "nothing" : second.getDuration()) + " ticks, expected 320");
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_electric_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1e", c);
        Zombie z = spawn(c, level, EntityType.ZOMBIE, Vec3.atBottomCenterOf(c.above(1).east(2)));
        z.setHealth(20.0F);
        float before = z.getHealth();
        UkuleleEffects.electricAt(level, p, z, 2.0F);
        // the zombie's own armour (2) trims about 1.6 percent, so the tolerance is 0.5
        expect(problems, Math.abs((before - z.getHealth()) - 12.0F) < 0.5F, "electric at power 2 took " + (before - z.getHealth()) + ", expected 12");
        clearEntities(level, c);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_buffing_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1b", c);
        UkuleleEffects.buffingAt(level, null, p);
        for (Holder<MobEffect> e : List.of(MobEffects.DAMAGE_BOOST, MobEffects.MOVEMENT_SPEED, MobEffects.DIG_SPEED, MobEffects.NIGHT_VISION,
                MobEffects.WATER_BREATHING, MobEffects.REGENERATION)) {
            MobEffectInstance i = p.getEffect(e);
            expect(problems, i != null && i.getDuration() == 600, e.getRegisteredName() + " " + (i == null ? "missing" : i.getDuration() + " ticks"));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_confusion_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1f", c);
        UkuleleEffects.confusionAt(level, null, p);
        MobEffectInstance blind = p.getEffect(MobEffects.BLINDNESS);
        MobEffectInstance nausea = p.getEffect(MobEffects.CONFUSION);
        expect(problems, blind != null && blind.getDuration() == 100, "blindness " + (blind == null ? "missing" : blind.getDuration()));
        expect(problems, nausea != null && nausea.getDuration() == 100, "nausea " + (nausea == null ? "missing" : nausea.getDuration()));
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_growth_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        // moist farmland under wheat across the floor (replacing the stone), so each random tick has a fair chance to grow it
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlock(c.offset(dx, 0, dz), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7), 18);
                level.setBlock(c.offset(dx, 1, dz), Blocks.WHEAT.defaultBlockState(), 18);
            }
        }
        UkuleleEffects.growthAt(level, new Vec3(c.getX() + 0.5, c.getY() + 1.5, c.getZ() + 0.5));
        int grown = 0;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                grown += level.getBlockState(c.offset(dx, 1, dz)).getValue(CropBlock.AGE) > 0 ? 1 : 0;
            }
        }
        expect(problems, grown > 0, "no wheat grew in 64 random ticks around the point");
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_love_core(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1l", c);
        Vec3 point = Vec3.atBottomCenterOf(c.above());
        Cow hit = spawn(c, level, EntityType.COW, point.add(3, 0, 0));
        UkuleleEffects.loveAt(level, p, hit, hit.position());
        expect(problems, hit.isInLove(), "a cow hit did not fall in love");
        Cow near = spawn(c, level, EntityType.COW, point.add(-2, 0, 0));
        Cow nearer = spawn(c, level, EntityType.COW, point.add(0, 0, 1));
        Cow far = spawn(c, level, EntityType.COW, point.add(0, 0, -5));
        hit.setInLoveTime(0);
        UkuleleEffects.loveAt(level, p, null, point);
        expect(problems, nearer.isInLove(), "the nearest cow (1 block) did not fall in love at a stone point");
        expect(problems, !near.isInLove() && !far.isInLove() && !hit.isInLove(), "a cow other than the nearest fell in love: near " + near.isInLove() + ", far " + far.isInLove());
        clearEntities(level, c);
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- end to end through Spells.cast

    /** Origin -> self -> song_knowledge, cast by a mock player: the caster is struck, so it gains experience. */
    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_cast_knowledge_self(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1ks", c);
        Spells.cast(p, ItemStack.EMPTY, spell(node(TT, "self", node(NS, "song_knowledge"))), List.of(SpellTarget.origin(p)), 1.0F);
        double got = orbValue(level, p.position()) + p.totalExperience;
        expect(problems, got >= 1 && got <= 3, "the cast gave " + got + " experience, expected 1-3");
        clearEntities(level, c);
        TestSupport.done(helper, problems);
    }

    /** Origin -> song_electric with a zombie as the origin target: 6 x power damage reaches it through the part. */
    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_cast_electric_target(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1et", c);
        Zombie z = spawn(c, level, EntityType.ZOMBIE, Vec3.atBottomCenterOf(c.above(1).east(2)));
        z.setHealth(20.0F);
        Spells.cast(p, ItemStack.EMPTY, spell(node(NS, "song_electric")), List.of(SpellTarget.entity(z, new Vec3(1, 0, 0))), 1.0F);
        expect(problems, Math.abs(z.getHealth() - 14.0F) < 0.5F, "the zombie has " + z.getHealth() + " health, expected about 14");
        clearEntities(level, c);
        TestSupport.done(helper, problems);
    }

    /** Origin -> touch -> song_electric, the caster facing a zombie one block away. */
    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_cast_electric_touch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1ec", c);
        p.setYRot(0.0F);
        p.setXRot(0.0F);
        Zombie z = spawn(c, level, EntityType.ZOMBIE, p.position().add(0, 0, 1.2));
        z.setHealth(20.0F);
        Spells.cast(p, ItemStack.EMPTY, spell(node(TT, "touch", node(NS, "song_electric"))), List.of(SpellTarget.origin(p)), 1.0F);
        expect(problems, Math.abs(z.getHealth() - 14.0F) < 0.5F, "the zombie has " + z.getHealth() + " health, expected about 14");
        clearEntities(level, c);
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the health pin

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_pin_zombie(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        Zombie z = spawn(c, level, EntityType.ZOMBIE, Vec3.atBottomCenterOf(c.above()));
        z.setHealth(12.0F);
        UkuleleEffects.resistanceAt(level, null, z, 200);
        z.hurt(level.damageSources().generic(), 4.0F);
        expect(problems, z.getHealth() == 12.0F, "a pinned zombie hit for 4 has " + z.getHealth() + " health, expected 12");
        z.invulnerableTime = 0;
        z.heal(5.0F);
        expect(problems, z.getHealth() == 12.0F, "a pinned zombie healed to " + z.getHealth());
        z.invulnerableTime = 0;
        z.hurt(level.damageSources().generic(), 500.0F);
        expect(problems, z.isAlive() && z.getHealth() == 12.0F, "a pinned zombie hit for 500: alive " + z.isAlive() + ", health " + z.getHealth());
        clearEntities(level, c);
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_pin_player(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = arena(helper);
        ServerPlayer p = playerAt(helper, "u1p", c);
        p.setHealth(10.0F);
        UkuleleEffects.resistanceAt(level, null, p, 200);
        p.heal(5.0F);
        expect(problems, p.getHealth() == 10.0F, "a pinned player healed to " + p.getHealth());
        p.hurt(level.damageSources().generic(), 4.0F);
        expect(problems, p.getHealth() == 10.0F, "a pinned player hit for 4 has " + p.getHealth());
        TestSupport.done(helper, problems);
    }

    /** A pin of 2 ticks, then 6 ticks later damage applies again and the attachment is cleared (a cow: the test world's zombies despawn in a few ticks). */
    @GameTest(batch = "bases_u1_", template = "empty", timeoutTicks = 100)
    public static void bases_u1_pin_expires(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = arena(helper);
        Cow z = spawn(c, level, EntityType.COW, Vec3.atBottomCenterOf(c.above()));
        z.setHealth(10.0F);
        UkuleleEffects.resistanceAt(level, null, z, 2);
        helper.runAfterDelay(6, () -> {
            List<String> problems = new ArrayList<>();
            z.invulnerableTime = 0;
            z.hurt(level.damageSources().generic(), 4.0F);
            expect(problems, z.getHealth() <= 6.5F, "after the pin ran out the zombie still has " + z.getHealth() + " health");
            expect(problems, z.getExistingData(TBAttachments.HEALTH_PIN.get()).isEmpty(), "the expired pin was not cleared");
            clearEntities(level, c);
            TestSupport.done(helper, problems);
        });
    }

    // ---------------------------------------------------------------- lang

    @GameTest(batch = "bases_u1_", template = "empty")
    public static void bases_u1_lang(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        try (InputStream in = ThaumicBases.class.getResourceAsStream("/assets/" + NS + "/lang/en_us.json")) {
            JsonObject lang = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            for (String v : VARIANTS) {
                for (String suffix : new String[]{".name", ".desc"}) {
                    String key = "spell." + NS + ".song_" + v + suffix;
                    expect(problems, lang.has(key) && !lang.get(key).getAsString().isBlank(), "missing lang key " + key);
                }
                String research = "research." + NS + ".ukulele_" + v + ".stage_0";
                expect(problems, lang.has(research) && lang.get(research).getAsString().contains("You have learned to put this song into a focus"),
                        research + " lacks the spell-part paragraph");
            }
        } catch (Exception e) {
            problems.add("could not read en_us.json: " + e);
        }
        TestSupport.done(helper, problems);
    }
}
