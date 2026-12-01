package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import dev.movingcastle.thaumicconcilium.entity.EtherealShackles;
import dev.movingcastle.thaumicconcilium.entity.ShardPowder;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPontifex;
import dev.movingcastle.thaumicconcilium.item.ResearchHint;
import dev.movingcastle.thaumicconcilium.item.ShardKind;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 10-3: the Crimson Spells (only with Just Another Witchery Remake; with it absent every spell test skips and the note and entry
 * checks run for the no-remake side). Run both ways: with {@code PACKTEST_EXTRA_ROOTS=witchery,witchery_forbidden_magic,witchery_dynamic_trees}
 * and without. Batch {@code phase10_spells}. The remake is Kotlin and not on the test's compile path, so everything of it goes by reflection.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase10SpellTests {
    private static final String BATCH = "phase10_spells";
    private static final String[] NAMES = {"crimson_incarcerous", "crimson_arrow", "crimson_spider", "crimson_undead", "crimson_undead_greater", "crimson_blind"};
    private static final String[][] PATHS = {{"R", "R", "R", "U", "L", "L", "D"}, {"D", "D", "D", "L"}, {"U", "U", "U", "R", "D", "D", "U", "U"},
            {"D", "D", "D", "U", "L", "R", "R"}, {"D", "D", "D", "D", "D", "U", "U", "L", "L", "R", "R", "R", "R"}, {"U", "U", "L", "L", "D", "D", "R", "R"}};

    private Phase10SpellTests() {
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

    // ------------------------------------------------------------------------------------------------ reflection on the remake

    private static Object staticField(String cls, String field) throws Exception {
        return Class.forName(cls).getField(field).get(null);
    }

    /** The spell object registered as {@code thaumicconcilium:<name>}. */
    private static Object spell(String name) throws Exception {
        Object reg = Class.forName("dev.sterner.witchery.core.registry.WitcherySymbologies").getMethod("getSYMBOLOGY_REGISTRY")
                .invoke(staticField("dev.sterner.witchery.core.registry.WitcherySymbologies", "INSTANCE"));
        Object got = ((Registry<?>) reg).get(tc(name));
        if (got == null) {
            throw new IllegalStateException("spell " + name + " is not registered");
        }
        return got;
    }

    private static void cast(String name, ServerLevel level, ServerPlayer player, int spellLevel) throws Exception {
        Object spell = spell(name);
        Method onUse = Class.forName("dev.sterner.witchery.core.api.SymbologySpell")
                .getMethod("onUse", ServerLevel.class, ServerPlayer.class, Vec3.class, int.class);
        onUse.invoke(spell, level, player, player.getLookAngle(), spellLevel);
    }

    /** Sets the player's infusion: one of NONE, LIGHT, OVERWORLD, INFERNAL, OTHERWHERE. */
    private static void infuse(ServerPlayer player, String type) throws Exception {
        Object infusions = staticField("dev.sterner.witchery.core.registry.WitcheryInfusions", "INSTANCE");
        Object holder = Class.forName("dev.sterner.witchery.core.registry.WitcheryInfusions").getMethod("get" + type).invoke(infusions);
        Object t = ((Supplier<?>) holder).get();
        Class<?> typeCls = Class.forName("dev.sterner.witchery.feature.infusion.InfusionType");
        Class<?> data = Class.forName("dev.sterner.witchery.feature.infusion.InfusionPlayerAttachment$Data");
        Constructor<?> ctor = data.getConstructor(typeCls, int.class);
        Class.forName("dev.sterner.witchery.feature.infusion.InfusionPlayerAttachment")
                .getMethod("setData", net.minecraft.world.entity.player.Player.class, data).invoke(null, player, ctor.newInstance(t, 6000));
    }

    private static boolean learned(ServerPlayer player, String name) throws Exception {
        Object inst = staticField("dev.sterner.witchery.feature.symbology.SymbologyPlayerAttachment", "INSTANCE");
        return (Boolean) Class.forName("dev.sterner.witchery.feature.symbology.SymbologyPlayerAttachment")
                .getMethod("hasLearnedSpell", net.minecraft.world.entity.player.Player.class, ResourceLocation.class).invoke(inst, player, tc(name));
    }

    // ------------------------------------------------------------------------------------------------ scene

    private static ServerPlayer caster(GameTestHelper helper, ServerLevel level) {
        ServerPlayer player = TestSupport.player(helper, "spells");
        Vec3 p = helper.absoluteVec(new Vec3(1.5, 2.0, 0.5));
        player.moveTo(p.x, p.y, p.z, 0.0F, 0.0F);   // facing +z
        return player;
    }

    /** A tough target 2 blocks ahead (the arena is only 3 wide, walled by barriers) of the caster. */
    private static LivingEntity target(GameTestHelper helper, ServerLevel level, EntityType<? extends LivingEntity> type) {
        LivingEntity e = type.create(level);
        Vec3 p = helper.absoluteVec(new Vec3(1.5, 2.0, 2.5));
        e.moveTo(p.x, p.y, p.z, 180.0F, 0.0F);
        e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500.0);
        e.setHealth(500.0F);
        level.addFreshEntity(e);
        return e;
    }

    private static <T extends net.minecraft.world.entity.Entity> List<T> around(ServerLevel level, ServerPlayer player, Class<T> cls) {
        return level.getEntitiesOfClass(cls, new AABB(player.blockPosition()).inflate(40.0));
    }

    private static void near(String what, double actual, double expected, double tol, List<String> problems) {
        if (Math.abs(actual - expected) > tol) {
            problems.add(what + " is " + actual + " (expected " + expected + ")");
        }
    }

    // ------------------------------------------------------------------------------------------------ tests

    @GameTest(template = "empty", batch = BATCH)
    public static void registered_with_paths(GameTestHelper helper) throws Exception {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        Class<?> spellCls = Class.forName("dev.sterner.witchery.core.api.SymbologySpell");
        Object reg = Class.forName("dev.sterner.witchery.core.registry.WitcherySymbologies").getMethod("getSYMBOLOGY_REGISTRY")
                .invoke(staticField("dev.sterner.witchery.core.registry.WitcherySymbologies", "INSTANCE"));
        List<String> seen = new ArrayList<>();
        for (Object s : (Iterable<?>) reg) {
            seen.add(String.valueOf(spellCls.getMethod("getGridPath").invoke(s)) + " " + spellCls.getMethod("getId").invoke(s));
        }
        for (int i = 0; i < NAMES.length; i++) {
            Object s = spell(NAMES[i]);
            List<?> path = (List<?>) spellCls.getMethod("getGridPath").invoke(s);
            List<String> want = new ArrayList<>();
            for (String d : PATHS[i]) {
                want.add(switch (d) {
                    case "U" -> "UP";
                    case "D" -> "DOWN";
                    case "L" -> "LEFT";
                    default -> "RIGHT";
                });
            }
            List<String> got = new ArrayList<>();
            path.forEach(d -> got.add(d.toString()));
            if (!got.equals(want)) {
                problems.add(NAMES[i] + " path " + got + " (expected " + want + ")");
            }
            int wantCost = NAMES[i].equals("crimson_undead_greater") ? 1200 : 600;
            if ((Integer) spellCls.getMethod("getCost").invoke(s) != wantCost) {
                problems.add(NAMES[i] + " cost is not " + wantCost);
            }
            if ((Integer) spellCls.getMethod("getMaxLevel").invoke(s) != 1) {
                problems.add(NAMES[i] + " max level is not 1");
            }
            if (!tc(NAMES[i]).equals(spellCls.getMethod("getId").invoke(s))) {
                problems.add(NAMES[i] + " id differs from its registry name");
            }
            for (Object other : (Iterable<?>) reg) {
                if (other == s) {
                    continue;
                }
                // The screen locks on the first match, so neither path may equal or begin the other (only pairs with one of ours: the remake's own
                // Clear Skies and Light Eater already begin Earth Bore).
                List<?> o = (List<?>) spellCls.getMethod("getGridPath").invoke(other);
                int n = Math.min(o.size(), path.size());
                if (o.subList(0, n).equals(path.subList(0, n))) {
                    problems.add(NAMES[i] + " equals or is a prefix pair with " + spellCls.getMethod("getId").invoke(other));
                }
            }
        }
        if (seen.size() < 15 + 6) {
            problems.add("registry holds " + seen.size() + " spells (expected the remake's 15 plus six)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void research_teaches_all_five(GameTestHelper helper) throws Exception {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerPlayer player = caster(helper, helper.getLevel());
        for (String n : NAMES) {
            if (learned(player, n)) {
                problems.add(n + " known before the research");
            }
        }
        NeoForge.EVENT_BUS.post(new com.leclowndu93150.thaumaturge.api.research.ResearchEvent.Completed(player, tc("crimson_spells")));
        for (String n : NAMES) {
            if (!learned(player, n)) {
                problems.add(n + " not learned by finishing crimson_spells");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void incarcerous_by_infusion(GameTestHelper helper) throws Exception {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = caster(helper, level);
        infuse(player, "INFERNAL");
        cast("crimson_incarcerous", level, player, 1);
        if (around(level, player, EtherealShackles.class).size() != 1) {
            problems.add("infernal Incarcerous should throw one shackle, found " + around(level, player, EtherealShackles.class).size());
        }
        if (!around(level, player, ShardPowder.class).isEmpty()) {
            problems.add("infernal Incarcerous spawned orbs");
        }
        around(level, player, EtherealShackles.class).forEach(e -> e.discard());
        infuse(player, "LIGHT");
        cast("crimson_incarcerous", level, player, 1);
        List<ShardPowder> orbs = around(level, player, ShardPowder.class);
        if (orbs.size() < 2 || orbs.size() > 4) {
            problems.add("other infusions should give 2-4 orbs, found " + orbs.size());
        }
        for (ShardPowder o : orbs) {
            if (o.kind() != ShardKind.SLOTH) {
                problems.add("an orb is " + o.kind() + " (expected SLOTH)");
            }
            double speed = o.getDeltaMovement().length();
            if (speed < 0.6 || speed > 1.4) {
                problems.add("orb launch speed is " + speed + " (expected about 1.0 from the original's normalised motion)");
            }
        }
        if (!around(level, player, EtherealShackles.class).isEmpty()) {
            problems.add("non-infernal Incarcerous threw a shackle");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void arrow_damage_by_infusion(GameTestHelper helper) throws Exception {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = caster(helper, level);
        TestSupport.grantAspects(player, 100);
        infuse(player, "OVERWORLD");
        cast("crimson_arrow", level, player, 1);
        List<AbstractArrow> arrows = around(level, player, AbstractArrow.class);
        if (arrows.size() != 1) {
            problems.add("expected one arrow, found " + arrows.size());
        } else {
            AbstractArrow a = arrows.get(0);
            near("overworld arrow damage (1 + sqrt(100) * 1.5)", a.getBaseDamage(), 16.0, 0.001, problems);
            if (!a.isCritArrow()) {
                problems.add("arrow is not critical");
            }
            if (a.pickup != AbstractArrow.Pickup.CREATIVE_ONLY) {
                problems.add("arrow pickup is " + a.pickup);
            }
            near("arrow speed", a.getDeltaMovement().length(), 3.0, 0.5, problems);
            a.discard();
        }
        infuse(player, "NONE");
        cast("crimson_arrow", level, player, 1);
        arrows = around(level, player, AbstractArrow.class);
        if (arrows.size() != 1) {
            problems.add("expected one plain arrow, found " + arrows.size());
        } else {
            near("plain arrow damage (2 + 5)", arrows.get(0).getBaseDamage(), 7.0, 0.001, problems);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bolts_hit_only_their_kind(GameTestHelper helper) throws Exception {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = caster(helper, level);
        TestSupport.grantAspects(player, 100);

        LivingEntity spider = target(helper, level, EntityType.SPIDER);
        // wrong spell: the undead bolt does nothing to a spider
        infuse(player, "LIGHT");
        cast("crimson_undead", level, player, 1);
        near("spider after the undead bolt", 500.0 - spider.getHealth(), 0.0, 0.001, problems);
        cast("crimson_spider", level, player, 1);
        near("spider, light infusion (1 + sqrt(100) * 2.5)", 500.0 - spider.getHealth(), 26.0, 0.01, problems);
        spider.setHealth(500.0F);
        spider.invulnerableTime = 0;
        infuse(player, "NONE");
        cast("crimson_spider", level, player, 1);
        double plain = 500.0 - spider.getHealth();
        if (plain < 2.0 || plain > 31.0) {
            problems.add("spider, other infusion took " + plain + " (expected nextInt(30) + 2: 2 to 31)");
        }
        spider.discard();

        LivingEntity zombie = target(helper, level, EntityType.ZOMBIE);
        cast("crimson_spider", level, player, 1);
        near("zombie after the spider bolt", 500.0 - zombie.getHealth(), 0.0, 0.001, problems);
        infuse(player, "LIGHT");
        cast("crimson_undead", level, player, 1);
        near("zombie, light infusion", 500.0 - zombie.getHealth(), 26.0, 0.01, problems);
        // the long stroke: always level 2 whatever level the remake passes (nextInt(30) + 4), light infusion as the short one
        zombie.setHealth(500.0F);
        zombie.invulnerableTime = 0;
        cast("crimson_undead_greater", level, player, 1);
        near("zombie, greater bolt, light infusion", 500.0 - zombie.getHealth(), 26.0, 0.01, problems);
        infuse(player, "NONE");
        for (int i = 0; i < 6; i++) {
            zombie.setHealth(500.0F);
            zombie.invulnerableTime = 0;
            cast("crimson_undead_greater", level, player, 1);
            double d = 500.0 - zombie.getHealth();
            if (d < 4.0 || d > 33.0) {
                problems.add("zombie, greater bolt took " + d + " (expected nextInt(30) + 4: 4 to 33)");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void blind_by_infusion(GameTestHelper helper) throws Exception {
        if (skip(helper)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = caster(helper, level);
        TestSupport.grantAspects(player, 100);
        LivingEntity zombie = target(helper, level, EntityType.ZOMBIE);
        infuse(player, "LIGHT");
        cast("crimson_blind", level, player, 1);
        MobEffectInstance blurred = zombie.getEffect(TTMobEffects.BLURRED_VISION);
        if (blurred == null) {
            problems.add("no blurred vision");
        } else {
            if (blurred.getAmplifier() != 60 || blurred.getDuration() > 400 || blurred.getDuration() < 395) {
                problems.add("blurred is amp " + blurred.getAmplifier() + " for " + blurred.getDuration() + " (expected 60 for 400)");
            }
            if (!blurred.getCures().isEmpty()) {
                problems.add("blurred can still be cured");
            }
        }
        if (zombie.hasEffect(MobEffects.BLINDNESS)) {
            problems.add("blindness without the infernal infusion");
        }
        zombie.removeAllEffects();
        infuse(player, "INFERNAL");
        cast("crimson_blind", level, player, 1);
        blurred = zombie.getEffect(TTMobEffects.BLURRED_VISION);
        MobEffectInstance blind = zombie.getEffect(MobEffects.BLINDNESS);
        if (blurred == null || blurred.getDuration() < 495 || blurred.getDuration() > 500) {
            problems.add("infernal blurred lasts " + (blurred == null ? "none" : blurred.getDuration()) + " (expected 200 + 100 + 200 = 500)");
        }
        if (blind == null || blind.getAmplifier() != 60 || blind.getDuration() < 295 || blind.getDuration() > 300) {
            problems.add("infernal blindness is " + (blind == null ? "missing" : blind.getAmplifier() + " for " + blind.getDuration()) + " (expected 60 for 300)");
        } else if (!blind.getCures().isEmpty()) {
            problems.add("blindness can still be cured");
        }
        TestSupport.done(helper, problems);
    }

    /** Both sides: the note roll, and whether the entry is in the pack. */
    @GameTest(template = "empty", batch = BATCH)
    public static void note_and_entry(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        boolean remake = ModList.get().isLoaded("witchery");
        for (int roll = 0; roll <= 3; roll++) {
            ResourceLocation withRemake = CrimsonPontifex.noteFor(roll, true);
            ResourceLocation without = CrimsonPontifex.noteFor(roll, false);
            if (!withRemake.equals(tc("crimson_spells"))) {
                problems.add("roll " + roll + " with the remake gives " + withRemake);
            }
            if (!without.equals(ResearchHint.MATERIAL_PEELER)) {
                problems.add("roll " + roll + " without the remake gives " + without);
            }
        }
        boolean exists = ResearchHint.exists(helper.getLevel().registryAccess(), tc("crimson_spells"));
        if (exists != remake) {
            problems.add("research entry crimson_spells exists = " + exists + " with the remake " + (remake ? "loaded" : "absent"));
        }
        TestSupport.done(helper, problems);
    }
}
