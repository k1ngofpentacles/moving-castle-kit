package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaList;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.aspect.EntityAspects;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.research.pool.AspectPools;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTRecipeTypes;
import dev.movingcastle.thaumicbases.entity.RevolverBullet;
import dev.movingcastle.thaumicbases.item.RevolverItem;
import dev.movingcastle.thaumicbases.menu.RevolverMenu;
import dev.movingcastle.thaumicbases.registry.TBEntities;
import dev.movingcastle.thaumicbases.registry.TBItems;
import dev.movingcastle.thaumicbases.registry.TBMenus;
import dev.movingcastle.thaumicbases.registry.TBSounds;
import dev.movingcastle.thaumicbases.revolver.BulletTrace;
import dev.movingcastle.thaumicbases.revolver.RevolverAmmo;
import dev.movingcastle.thaumicbases.revolver.RevolverDamage;
import dev.movingcastle.thaumicbases.revolver.RevolverUpgrade;
import dev.movingcastle.thaumicbases.revolver.RevolverUpgradeRecipe;
import dev.movingcastle.thaumicbases.revolver.Revolvers;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B9 part A: Thaumaturge's Revolver (registration and the item's numbers, the upgrade table and its conflicts, the damage table, the ammo rule in
 * both install orders, reloading from a host jar, a shot, the bullet's flight (glass shatters, stone stops, a cancelled break stops it), Primal through a wall,
 * Piercing, Knowledge, Void, the jar menu, the revolver's infusion and the 15 upgrade recipes, the research). Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB9Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";

    private BasesB9Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.01D;
    }

    private static ItemStack revolver(Object... upgradeLevels) {
        ItemStack stack = new ItemStack(TBItems.REVOLVER.get());
        for (int i = 0; i < upgradeLevels.length; i += 2) {
            Revolvers.setLevel(stack, (RevolverUpgrade) upgradeLevels[i], (int) upgradeLevels[i + 1]);
        }
        return stack;
    }

    private static Map<RevolverUpgrade, Integer> ups(Object... upgradeLevels) {
        return Revolvers.upgrades(revolver(upgradeLevels));
    }

    private static LivingEntity mob(ServerLevel level, EntityType<?> type, BlockPos at, double dx) {
        LivingEntity e = (LivingEntity) type.create(level);
        e.setPos(at.getX() + 0.5 + dx, at.getY(), at.getZ() + 0.5);
        if (e instanceof Mob m) {
            m.setNoAi(true);
            m.setPersistenceRequired();
        }
        return e;
    }

    /** A 7x7 stone floor with air above (the same slot layout as B8's arena); the floor blocks are at the returned height, so things stand at {@code above()}. */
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

    private static void clean(ServerLevel level, BlockPos centre) {
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-3, -1, -3), centre.offset(4, 8, 3))) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 18);
            }
        }
        for (net.minecraft.world.entity.Entity e : level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(centre).inflate(8, 8, 8), x -> !(x instanceof ServerPlayer))) {
            e.discard();
        }
    }

    /** A fake player at {@code centre} (three blocks west of its middle), looking east, eyes at the height of a pig on the floor. */
    private static ServerPlayer shooter(GameTestHelper helper, BlockPos centre, String prefix) {
        ServerPlayer player = TestSupport.player(helper, prefix);
        player.setPos(centre.getX() - 2.5D, centre.getY() - 0.2D, centre.getZ() + 0.5D);
        player.setYRot(-90.0F);
        player.setXRot(0.0F);
        return player;
    }

    private static ItemStack ammoJar(ServerLevel level, net.minecraft.world.item.Item kind, int aversio) {
        ItemStack jar = new ItemStack(kind);
        Holder<IAspect> av = Aspects.resolve(level, TTAspects.AVERSIO);
        jar.set(TTDataComponents.ESSENTIA_CONTENTS.get(), new EssentiaList(AspectList.EMPTY.add(av, aversio)));
        return jar;
    }

    private static int aversioIn(ServerLevel level, ItemStack jar) {
        EssentiaList list = jar.get(TTDataComponents.ESSENTIA_CONTENTS.get());
        return list == null ? 0 : list.contents().amountOf(Aspects.resolve(level, TTAspects.AVERSIO));
    }

    // ---------------------------------------------------------------- registration and the item's numbers

    /** The item, entity, menu, components and sounds exist; the item has the original's durability and rarity, melee 5 plus 2 per Heavy, warp from Void. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_registered(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack stack = revolver();
        expect(problems, stack.getMaxDamage() == 1561, "durability " + stack.getMaxDamage());
        expect(problems, stack.getMaxStackSize() == 1, "stack size " + stack.getMaxStackSize());
        expect(problems, stack.getRarity() == Rarity.RARE, "rarity " + stack.getRarity());
        expect(problems, BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id("revolver")), "item id");
        expect(problems, BuiltInRegistries.ENTITY_TYPE.getKey(TBEntities.REVOLVER_BULLET.get()).equals(id("revolver_bullet")), "bullet type id");
        expect(problems, BuiltInRegistries.MENU.getKey(TBMenus.REVOLVER.get()).equals(id("revolver")), "menu type id");
        for (var sound : List.of(TBSounds.REVOLVER_SHOT, TBSounds.REVOLVER_CLICK, TBSounds.REVOLVER_RELOAD)) {
            expect(problems, sound.get() != null, "a revolver sound is missing");
        }
        double base = stack.getAttributeModifiers().modifiers().stream().filter(e -> e.attribute().equals(Attributes.ATTACK_DAMAGE))
                .mapToDouble(e -> e.modifier().amount()).sum();
        expect(problems, near(base, 5.0), "melee modifier " + base);
        for (int heavy = 1; heavy <= 5; heavy++) {
            ItemStack h = revolver(RevolverUpgrade.HEAVY, heavy);
            double dmg = h.getAttributeModifiers().modifiers().stream().filter(e -> e.attribute().equals(Attributes.ATTACK_DAMAGE))
                    .mapToDouble(e -> e.modifier().amount()).sum();
            expect(problems, near(dmg, 5.0 + 2 * heavy), "heavy " + heavy + " melee modifier " + dmg);
        }
        TestSupport.done(helper, problems);
    }

    /** Each upgrade's maximum and instability per level are the original's; the conflicts are the original's table (with Poisoned since B12b), symmetric. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_upgrades_and_conflicts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Object[][] table = {{RevolverUpgrade.POWER, 5, 2}, {RevolverUpgrade.ACCURACY, 3, 1}, {RevolverUpgrade.SILVER, 5, 3}, {RevolverUpgrade.POISONED, 3, 1},
                {RevolverUpgrade.BANE_OF_ARTHROPODS, 5, 3}, {RevolverUpgrade.BANE_OF_ELDRITCH, 5, 3}, {RevolverUpgrade.PIERCING, 1, 12},
                {RevolverUpgrade.DUELING, 5, 3}, {RevolverUpgrade.TAINTED, 3, 5}, {RevolverUpgrade.PRIMAL, 1, 12}, {RevolverUpgrade.SPEED, 5, 2},
                {RevolverUpgrade.EFFICIENCY, 5, 4}, {RevolverUpgrade.ELDRITCH, 2, 7}, {RevolverUpgrade.VOID, 3, 4}, {RevolverUpgrade.KNOWLEDGE, 5, 1},
                {RevolverUpgrade.HEAVY, 5, 1}};
        expect(problems, RevolverUpgrade.values().length == 16 && table.length == 16, "upgrade count " + RevolverUpgrade.values().length);
        for (Object[] row : table) {
            RevolverUpgrade u = (RevolverUpgrade) row[0];
            expect(problems, u.maxLevel == (int) row[1] && u.instabilityPerLevel == (int) row[2], u + " max " + u.maxLevel + " instability " + u.instabilityPerLevel);
        }
        RevolverUpgrade[][] groups = {
                {RevolverUpgrade.POWER, RevolverUpgrade.SILVER, RevolverUpgrade.BANE_OF_ARTHROPODS, RevolverUpgrade.BANE_OF_ELDRITCH, RevolverUpgrade.DUELING,
                        RevolverUpgrade.ELDRITCH},
                {RevolverUpgrade.ACCURACY, RevolverUpgrade.SPEED, RevolverUpgrade.EFFICIENCY},
                {RevolverUpgrade.PRIMAL, RevolverUpgrade.TAINTED, RevolverUpgrade.KNOWLEDGE, RevolverUpgrade.POISONED}};
        int conflicts = 0;
        for (RevolverUpgrade a : RevolverUpgrade.values()) {
            for (RevolverUpgrade b : RevolverUpgrade.values()) {
                boolean want = false;
                for (RevolverUpgrade[] group : groups) {
                    want |= a != b && List.of(group).contains(a) && List.of(group).contains(b);
                }
                expect(problems, a.conflictsWith(b) == want, a + " x " + b + " conflict " + a.conflictsWith(b) + " (want " + want + ")");
                expect(problems, a.conflictsWith(b) == b.conflictsWith(a), a + " x " + b + " is not symmetric");
                conflicts += a.conflictsWith(b) ? 1 : 0;
            }
        }
        expect(problems, conflicts == 2 * (15 + 3 + 6), "ordered conflict pairs " + conflicts + " (want 48)");
        expect(problems, Revolvers.conflict(revolver(RevolverUpgrade.POWER, 1), RevolverUpgrade.SILVER) == RevolverUpgrade.POWER, "conflict on a stack");
        expect(problems, Revolvers.conflict(revolver(RevolverUpgrade.POWER, 1), RevolverUpgrade.HEAVY) == null, "heavy conflicts with nothing");
        ItemStack s = revolver();
        Revolvers.setLevel(s, RevolverUpgrade.PIERCING, 9);
        expect(problems, Revolvers.level(s, RevolverUpgrade.PIERCING) == 1, "a level past the maximum is clamped");
        Revolvers.setLevel(s, RevolverUpgrade.PIERCING, 0);
        expect(problems, Revolvers.upgrades(s).isEmpty() && s.get(com.leclowndu93150.thaumaturge.registry.TTDataComponents.ASPECTS.get()) == null, "level 0 removes the upgrade");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- damage

    /** 14 base; every upgrade against the targets it names, and not against the others; Primal doubles at the end; bosses, tainted mobs, players. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_damage_table(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(2, 151, 2));
        LivingEntity zombie = mob(level, EntityType.ZOMBIE, at, 0);
        LivingEntity skeleton = mob(level, EntityType.SKELETON, at, 0);
        LivingEntity spider = mob(level, EntityType.SPIDER, at, 0);
        LivingEntity enderman = mob(level, EntityType.ENDERMAN, at, 0);
        LivingEntity pig = mob(level, EntityType.PIG, at, 0);
        LivingEntity wither = mob(level, EntityType.WITHER, at, 0);
        LivingEntity crawler = mob(level, BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(TT, "taint_crawler")), at, 0);
        ServerPlayer player = TestSupport.player(helper, "b9d");
        float f = 1.1F;
        float g = 1.2F;
        expect(problems, near(RevolverDamage.damage(ups(), zombie), 14.0), "plain damage");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.POWER, 3), pig), 14 * Math.pow(f, 3)), "power 3 on a pig " + RevolverDamage.damage(ups(RevolverUpgrade.POWER, 3), pig));
        for (LivingEntity undead : List.of(zombie, skeleton)) {
            expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.SILVER, 2), undead), 14 * Math.pow(g, 2)), "silver 2 on " + undead.getType());
        }
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.SILVER, 2), spider), 14.0), "silver on a spider");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.SILVER, 5), pig), 14.0), "silver on a pig");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.BANE_OF_ARTHROPODS, 2), spider), 14 * Math.pow(g, 2)), "arthropods 2 on a spider");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.BANE_OF_ARTHROPODS, 2), zombie), 14.0), "arthropods on a zombie");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.BANE_OF_ELDRITCH, 2), enderman), 14 * Math.pow(g, 2)), "eldritch bane 2 on an enderman");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.BANE_OF_ELDRITCH, 2), zombie), 14.0), "eldritch bane on a zombie");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.DUELING, 2), player), 14 * Math.pow(g, 2)), "dueling 2 on a player");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.DUELING, 2), zombie), 14.0), "dueling on a zombie");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.ELDRITCH, 2), wither), 14 * Math.pow(1.3F, 2)), "eldritch 2 on the wither " + RevolverDamage.damage(ups(RevolverUpgrade.ELDRITCH, 2), wither));
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.ELDRITCH, 1), zombie), 14 / 1.2F), "eldritch on a zombie");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.TAINTED, 2), zombie), 14 * Math.pow(g, 2)), "tainted 2 on a zombie");
        expect(problems, RevolverDamage.isTainted(crawler) && near(RevolverDamage.damage(ups(RevolverUpgrade.TAINTED, 2), crawler), 14 / 1.6F),
                "tainted on a tainted mob " + RevolverDamage.damage(ups(RevolverUpgrade.TAINTED, 2), crawler));
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.PIERCING, 1), zombie), 14 * 1.1F), "piercing");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.PRIMAL, 1), zombie), 28.0), "primal doubles");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.PRIMAL, 1, RevolverUpgrade.PIERCING, 1), zombie), 14 * 1.1F * 2), "primal and piercing");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.SPEED, 5, RevolverUpgrade.HEAVY, 5), zombie), 14.0), "speed and heavy change nothing");
        expect(problems, RevolverDamage.isSilverTarget(zombie) && !RevolverDamage.isSilverTarget(pig), "isSilverTarget hook");
        // the bullet's speed: 4.5, times 1.09 per Speed level
        expect(problems, near(RevolverDamage.speed(ups()), 4.5) && near(RevolverDamage.speed(ups(RevolverUpgrade.SPEED, 3)), 4.5 * Math.pow(1.09F, 3)), "bullet speed");
        // the damage type and the tag are datapack entries
        expect(problems, level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).containsKey(RevolverDamage.DAMAGE_TYPE.location()), "damage type revolver is missing");
        TestSupport.done(helper, problems);
    }

    /** Werewolf players (Witchery): an ordinary player is no silver target, with or without Witchery loaded; the tag and the hook still answer for mobs. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_werewolf_hook(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b9w");
        BlockPos at = helper.absolutePos(new BlockPos(2, 151, 2));
        expect(problems, !dev.movingcastle.thaumicbases.compat.witchery.WitcheryWerewolves.isWerewolf(player), "a plain player is a werewolf");
        expect(problems, !RevolverDamage.isSilverTarget(player), "a plain player is a silver target");
        expect(problems, RevolverDamage.isSilverTarget(mob(level, EntityType.ZOMBIE, at, 0)) && !RevolverDamage.isSilverTarget(mob(level, EntityType.PIG, at, 0)),
                "the tag stopped working");
        expect(problems, near(RevolverDamage.damage(ups(RevolverUpgrade.SILVER, 2), player), 14.0), "silver hurt a plain player more");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- ammo

    /** One point of aversio gives 2 + Efficiency shots; Primal 1 shot for 2 points, or 1 point at Efficiency 5; the same in both install orders. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_ammo_rule(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int[][] cases = {{0, 0, 1, 2}, {0, 1, 1, 3}, {0, 3, 1, 5}, {0, 5, 1, 7}, {1, 0, 2, 1}, {1, 1, 2, 1}, {1, 4, 2, 1}, {1, 5, 1, 1}};   // primal, efficiency, points, shots
        for (int[] c : cases) {
            ItemStack a = revolver();
            ItemStack b = revolver();
            if (c[0] == 1) {
                Revolvers.setLevel(a, RevolverUpgrade.PRIMAL, 1);
            }
            if (c[1] > 0) {
                Revolvers.setLevel(a, RevolverUpgrade.EFFICIENCY, c[1]);
            }
            if (c[1] > 0) {
                Revolvers.setLevel(b, RevolverUpgrade.EFFICIENCY, c[1]);
            }
            if (c[0] == 1) {
                Revolvers.setLevel(b, RevolverUpgrade.PRIMAL, 1);
            }
            for (ItemStack s : List.of(a, b)) {
                RevolverAmmo.Reload r = RevolverAmmo.reload(Revolvers.upgrades(s));
                expect(problems, r.points() == c[2] && r.shots() == c[3],
                        "primal " + c[0] + " efficiency " + c[1] + " gave " + r.points() + " points for " + r.shots() + " shots (want " + c[2] + " for " + c[3] + ")");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Reloading from a host jar: takes the points, loads the shots, empties the jar into an empty jar of the same kind, refuses what it cannot pay. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_reload_from_jar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b9r");
        // the jar rule
        expect(problems, RevolverItem.isAmmoJar(ammoJar(level, TTItems.JAR_NORMAL.get(), 3)) && RevolverItem.isAmmoJar(ammoJar(level, TTItems.JAR_VOID.get(), 1)), "a jar of aversio is not ammo");
        expect(problems, !RevolverItem.isAmmoJar(new ItemStack(TTItems.JAR_NORMAL.get())) && !RevolverItem.isAmmoJar(new ItemStack(Items.GLASS_BOTTLE)), "an empty jar or a bottle is ammo");
        ItemStack ignis = new ItemStack(TTItems.JAR_NORMAL.get());
        ignis.set(TTDataComponents.ESSENTIA_CONTENTS.get(), new EssentiaList(AspectList.EMPTY.add(Aspects.resolve(level, TTAspects.IGNIS), 5)));
        expect(problems, !RevolverItem.isAmmoJar(ignis), "a jar of ignis is ammo");
        // plain: 3 points, 2 shots each
        ItemStack gun = revolver();
        Revolvers.setJar(gun, ammoJar(level, TTItems.JAR_NORMAL.get(), 3));
        expect(problems, RevolverItem.reload(level, player, gun), "the first reload failed");
        expect(problems, Revolvers.shots(gun) == 2 && aversioIn(level, Revolvers.jar(gun)) == 2, "after one reload: shots " + Revolvers.shots(gun) + ", jar " + aversioIn(level, Revolvers.jar(gun)));
        RevolverItem.reload(level, player, gun);
        RevolverItem.reload(level, player, gun);
        ItemStack drained = Revolvers.jar(gun);
        expect(problems, drained.is(TTItems.JAR_NORMAL.get()) && drained.get(TTDataComponents.ESSENTIA_CONTENTS.get()) == null,
                "a drained normal jar is not an empty normal jar: " + drained);
        expect(problems, !RevolverItem.reload(level, player, gun), "an empty jar reloaded");
        // the void jar stays a void jar
        ItemStack voidGun = revolver(RevolverUpgrade.EFFICIENCY, 3);
        Revolvers.setJar(voidGun, ammoJar(level, TTItems.JAR_VOID.get(), 1));
        expect(problems, RevolverItem.reload(level, player, voidGun) && Revolvers.shots(voidGun) == 5, "efficiency 3 gives " + Revolvers.shots(voidGun) + " shots");
        expect(problems, Revolvers.jar(voidGun).is(TTItems.JAR_VOID.get()) && aversioIn(level, Revolvers.jar(voidGun)) == 0, "the void jar did not stay a void jar");
        // primal: two points a shot, refused with one
        ItemStack primal = revolver(RevolverUpgrade.PRIMAL, 1);
        Revolvers.setJar(primal, ammoJar(level, TTItems.JAR_NORMAL.get(), 1));
        expect(problems, !RevolverItem.reload(level, player, primal) && Revolvers.shots(primal) == 0, "primal reloaded for one point");
        Revolvers.setJar(primal, ammoJar(level, TTItems.JAR_NORMAL.get(), 3));
        expect(problems, RevolverItem.reload(level, player, primal) && Revolvers.shots(primal) == 1 && aversioIn(level, Revolvers.jar(primal)) == 1, "primal reload");
        // no jar
        expect(problems, !RevolverItem.reload(level, player, revolver()), "a revolver with no jar reloaded");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- shooting

    /** Right-click: with shots, a bullet, one use of durability, the barrel a step, one shot fewer; with none and a jar, a reload; the result swings the arm. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_use(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9u");
        ItemStack gun = revolver();
        Revolvers.setShots(gun, 2);
        Revolvers.setJar(gun, ammoJar(level, TTItems.JAR_NORMAL.get(), 4));
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        var result = gun.use(level, player, InteractionHand.MAIN_HAND);
        // sidedSuccess: SUCCESS on the client (which swings the arm), CONSUME on the server
        expect(problems, result.getResult().consumesAction() && result.getResult() == net.minecraft.world.InteractionResult.CONSUME, "use result on the server: " + result.getResult());        expect(problems, Revolvers.shots(gun) == 1 && gun.getDamageValue() == 1 && Revolvers.barrel(gun) == 45, "after a shot: shots " + Revolvers.shots(gun)
                + ", damage " + gun.getDamageValue() + ", barrel " + Revolvers.barrel(gun));
        List<RevolverBullet> bullets = level.getEntitiesOfClass(RevolverBullet.class, new AABB(centre).inflate(10));
        expect(problems, bullets.size() == 1 && bullets.get(0).getOwner() == player, "bullets " + bullets.size());
        bullets.forEach(b -> b.discard());
        gun.use(level, player, InteractionHand.MAIN_HAND);
        expect(problems, Revolvers.shots(gun) == 0 && gun.getDamageValue() == 2 && Revolvers.barrel(gun) == 90, "after the second shot");
        level.getEntitiesOfClass(RevolverBullet.class, new AABB(centre).inflate(10)).forEach(b -> b.discard());
        // empty: reloads (no bullet, no wear)
        gun.use(level, player, InteractionHand.MAIN_HAND);
        expect(problems, Revolvers.shots(gun) == 2 && gun.getDamageValue() == 2 && aversioIn(level, Revolvers.jar(gun)) == 3, "reload through use: shots " + Revolvers.shots(gun));
        expect(problems, level.getEntitiesOfClass(RevolverBullet.class, new AABB(centre).inflate(10)).isEmpty(), "a bullet appeared on a reload");
        // a melee hit costs 2
        ItemStack club = revolver();
        LivingEntity pig = mob(level, EntityType.PIG, centre.above(), 0);
        TBItems.REVOLVER.get().hurtEnemy(club, pig, player);
        expect(problems, club.getDamageValue() == 2, "a melee hit cost " + club.getDamageValue());
        // the gun breaks on its last use and gives no shot
        ItemStack worn = revolver();
        worn.setDamageValue(1560);
        Revolvers.setShots(worn, 3);
        player.setItemInHand(InteractionHand.MAIN_HAND, worn);
        RevolverItem.fire(level, player, InteractionHand.MAIN_HAND, worn);
        expect(problems, worn.isEmpty(), "a revolver at its last use did not break");
        level.getEntitiesOfClass(RevolverBullet.class, new AABB(centre).inflate(10)).forEach(b -> b.discard());
        clean(level, centre);
        TestSupport.done(helper, problems);
    }

    /** The entity bullet flies 4.5 blocks a tick and kills a pig 7 blocks away; a Speed upgrade is faster; it dies at 200 ticks. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_bullet_flight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9f");
        LivingEntity pig = mob(level, EntityType.PIG, centre.above(), 3.0);
        level.addFreshEntity(pig);
        RevolverBullet bullet = new RevolverBullet(level, player, ups());
        level.addFreshEntity(bullet);
        double x0 = bullet.getX();
        bullet.tick();
        double step = bullet.getX() - x0;
        expect(problems, step > 4.2 && step < 4.8, "one tick moved " + step);
        for (int i = 0; i < 3 && !bullet.isRemoved(); i++) {
            bullet.tick();
        }
        expect(problems, bullet.isRemoved(), "the bullet did not end at the pig");
        expect(problems, pig.isDeadOrDying() || pig.getHealth() <= 0, "the pig took no fatal damage: " + pig.getHealth());
        RevolverBullet fast = new RevolverBullet(level, player, ups(RevolverUpgrade.SPEED, 5));
        level.addFreshEntity(fast);
        double fx = fast.getX();
        fast.tick();
        expect(problems, fast.getX() - fx > 6.5, "speed 5 moved " + (fast.getX() - fx));
        fast.discard();
        // age
        RevolverBullet old = new RevolverBullet(level, player, ups());
        level.addFreshEntity(old);
        old.tickCount = RevolverBullet.MAX_AGE;
        old.tick();
        expect(problems, old.isRemoved(), "a bullet of age 200 lives on");
        // the bullet keeps its upgrades through a save
        RevolverBullet saved = new RevolverBullet(level, player, ups(RevolverUpgrade.POWER, 2, RevolverUpgrade.PIERCING, 1));
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        saved.saveWithoutId(tag);
        RevolverBullet loaded = new RevolverBullet(TBEntities.REVOLVER_BULLET.get(), level);
        loaded.load(tag);
        expect(problems, loaded.upgrades().equals(saved.upgrades()), "upgrades after a save: " + loaded.upgrades());
        clean(level, centre);
        TestSupport.done(helper, problems);
    }

    /** Glass and a pane shatter and the bullet flies on; stone stops it and stays; bedrock stops it and stays; a cancelled break stops it and leaves the glass. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_bullet_blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9b");
        BlockPos row = centre.above();   // the blocks the ray runs through, at the height of its line
        Vec3 from = new Vec3(row.getX() - 2.5, row.getY() + 0.4, row.getZ() + 0.5);
        Vec3 to = new Vec3(row.getX() + 3.9, row.getY() + 0.4, row.getZ() + 0.5);
        level.setBlock(row.east(1), Blocks.GLASS.defaultBlockState(), 18);
        level.setBlock(row.east(2), Blocks.GLASS_PANE.defaultBlockState(), 18);
        level.setBlock(row.east(3), Blocks.STONE.defaultBlockState(), 18);
        BulletTrace.Outcome out = BulletTrace.sweep(level, null, player, ups(), from, to, false, new HashSet<>());
        expect(problems, level.getBlockState(row.east(1)).isAir() && level.getBlockState(row.east(2)).isAir(), "glass or the pane survived");
        expect(problems, level.getBlockState(row.east(3)).is(Blocks.STONE), "the stone was broken");
        expect(problems, out.died() && near(out.end().x, row.getX() + 3.0), "the bullet ended at x " + out.end().x + " (want the stone's face at " + (row.getX() + 3.0) + ")");
        // plants shatter too (the original's "anything that is not a normal cube")
        level.setBlock(row.east(1), Blocks.SHORT_GRASS.defaultBlockState(), 18);
        level.setBlock(row.east(2), Blocks.OAK_LEAVES.defaultBlockState(), 18);
        BulletTrace.sweep(level, null, player, ups(), from, to, false, new HashSet<>());
        expect(problems, level.getBlockState(row.east(1)).isAir() && level.getBlockState(row.east(2)).isAir(), "grass or leaves survived");
        // with no obstacle the bullet is alive at the end
        level.setBlock(row.east(3), Blocks.AIR.defaultBlockState(), 18);
        BulletTrace.Outcome clear = BulletTrace.sweep(level, null, player, ups(), from, to, false, new HashSet<>());
        expect(problems, !clear.died() && near(clear.end().x, to.x), "a clear path ended the bullet");
        // bedrock is not broken
        level.setBlock(row.east(1), Blocks.GLASS.defaultBlockState(), 18);
        level.setBlock(row.east(2), Blocks.BEDROCK.defaultBlockState(), 18);
        BulletTrace.Outcome rock = BulletTrace.sweep(level, null, player, ups(), from, to, false, new HashSet<>());
        expect(problems, level.getBlockState(row.east(1)).isAir() && level.getBlockState(row.east(2)).is(Blocks.BEDROCK) && rock.died(), "bedrock");
        // a claim cancels the break: the glass stays and the bullet ends at it
        level.setBlock(row.east(2), Blocks.AIR.defaultBlockState(), 18);
        level.setBlock(row.east(1), Blocks.GLASS.defaultBlockState(), 18);
        List<BlockPos> asked = new ArrayList<>();
        Consumer<BlockEvent.BreakEvent> deny = e -> {
            asked.add(e.getPos().immutable());
            e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(deny);
        BulletTrace.Outcome claimed;
        try {
            claimed = BulletTrace.sweep(level, null, player, ups(), from, to, false, new HashSet<>());
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        expect(problems, asked.equals(List.of(row.east(1))), "the break event was posted for " + asked);
        expect(problems, level.getBlockState(row.east(1)).is(Blocks.GLASS) && claimed.died(), "a cancelled break did not stop the bullet or the glass broke");
        clean(level, centre);
        TestSupport.done(helper, problems);
    }

    /** Primal: through a wall to the creature behind it, all of the creatures on the ray with Piercing; the ray ends in the first unloaded chunk. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_primal_and_piercing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9p");
        Vec3 eye = new Vec3(centre.getX() - 2.5, centre.getY() + 1.4, centre.getZ() + 0.5);
        Vec3 look = new Vec3(1, 0, 0);
        level.setBlock(centre.above().west(1), Blocks.STONE.defaultBlockState(), 18);
        LivingEntity first = mob(level, EntityType.COW, centre.above(), 1.0);
        LivingEntity second = mob(level, EntityType.COW, centre.above(), 2.0);
        level.addFreshEntity(first);
        level.addFreshEntity(second);
        // a plain bullet cannot get past the stone
        BulletTrace.Outcome plain = BulletTrace.sweep(level, null, player, ups(), eye, eye.add(look.scale(7)), false, new HashSet<>());
        expect(problems, plain.died() && plain.hits() == 0 && first.getHealth() == first.getMaxHealth(), "a plain bullet got through the stone");
        // Primal does, and stops at the first cow
        BulletTrace.Outcome primal = BulletTrace.primal(level, player, ups(RevolverUpgrade.PRIMAL, 1), eye, look);
        expect(problems, primal.died() && primal.hits() == 1, "primal hits " + primal.hits());
        expect(problems, first.isDeadOrDying() && !second.isDeadOrDying(), "primal killed the wrong ones: " + first.getHealth() + " " + second.getHealth());
        expect(problems, level.getBlockState(centre.above().west(1)).is(Blocks.STONE), "primal broke the wall");
        // Primal and Piercing: both
        LivingEntity third = mob(level, EntityType.COW, centre.above(), 1.0);
        level.addFreshEntity(third);
        BulletTrace.Outcome both = BulletTrace.primal(level, player, ups(RevolverUpgrade.PRIMAL, 1, RevolverUpgrade.PIERCING, 1), eye, look);
        expect(problems, both.hits() == 2 && !both.died(), "primal with piercing hit " + both.hits() + " died " + both.died());
        expect(problems, third.isDeadOrDying() && second.isDeadOrDying(), "primal with piercing left one alive");
        // reach: 900 blocks, more with Speed; the ray stops in unloaded chunks
        expect(problems, near(BulletTrace.primalRange(ups(RevolverUpgrade.PRIMAL, 1)), 900.0), "primal range " + BulletTrace.primalRange(ups(RevolverUpgrade.PRIMAL, 1)));
        expect(problems, BulletTrace.primalRange(ups(RevolverUpgrade.PRIMAL, 1, RevolverUpgrade.SPEED, 5)) > 1300.0, "speed does not extend the range");
        Vec3 far = new Vec3(centre.getX() + 0.5, centre.getY() + 60.0, centre.getZ() + 0.5);
        BulletTrace.Outcome longShot = BulletTrace.primal(level, player, ups(RevolverUpgrade.PRIMAL, 1), far, new Vec3(0, 0, 1));
        expect(problems, !longShot.died() && longShot.end().distanceTo(far) < 899.0, "the ray went " + longShot.end().distanceTo(far) + " blocks and did not stop at unloaded chunks");
        clean(level, centre);
        TestSupport.done(helper, problems);
    }

    /** Piercing with an entity bullet: it strikes two animals in one flight, each once. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_piercing_bullet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9q");
        Vec3 from = new Vec3(centre.getX() - 2.5, centre.getY() + 1.4, centre.getZ() + 0.5);
        LivingEntity a = mob(level, EntityType.IRON_GOLEM, centre.above(), 0.0);   // 100 health: the damage can be read off
        LivingEntity b = mob(level, EntityType.IRON_GOLEM, centre.above(), 3.0);
        level.addFreshEntity(a);
        level.addFreshEntity(b);
        HashSet<Integer> struck = new HashSet<>();
        BulletTrace.Outcome out = BulletTrace.sweep(level, null, player, ups(RevolverUpgrade.PIERCING, 1), from, from.add(7, 0, 0), false, struck);
        expect(problems, out.hits() == 2 && !out.died() && struck.size() == 2, "piercing struck " + out.hits());
        expect(problems, near(a.getMaxHealth() - a.getHealth(), 14 * 1.1F) && near(b.getMaxHealth() - b.getHealth(), 14 * 1.1F),
                "damage " + (a.getMaxHealth() - a.getHealth()) + " and " + (b.getMaxHealth() - b.getHealth()));
        a.invulnerableTime = 0;
        BulletTrace.sweep(level, null, player, ups(RevolverUpgrade.PIERCING, 1), from, from.add(7, 0, 0), false, struck);
        expect(problems, near(a.getMaxHealth() - a.getHealth(), 14 * 1.1F), "a struck creature was struck again by the same bullet");
        clean(level, centre);
        TestSupport.done(helper, problems);
    }

    /** The damage source: the revolver's own type, caused by the shooter, armour applies (it is not a magic source). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_strike_source(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9s");
        var source = BulletTrace.source(level, null, player);
        expect(problems, source.is(RevolverDamage.DAMAGE_TYPE) && source.getEntity() == player, "source " + source);
        expect(problems, !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR) && !source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE), "the source bypasses armour or is a projectile");
        LivingEntity pig = mob(level, EntityType.PIG, centre.above(), 0.0);
        level.addFreshEntity(pig);
        BulletTrace.strike(level, null, player, ups(), pig);
        expect(problems, near(pig.getMaxHealth() - Math.max(0, pig.getHealth()), 10.0) || pig.isDeadOrDying(), "the pig took " + pig.getHealth());
        expect(problems, source.getLocalizedDeathMessage(pig).getString().length() > 0, "no death message");
        clean(level, centre);
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- upgrades with effects

    /** Knowledge: a kill sometimes gives a pool point for the mob's aspects; the chance is 1 in max(1, 7 - level); nothing without the upgrade. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_knowledge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9k");
        LivingEntity sample = mob(level, EntityType.PIG, centre.above(), 0.0);
        AspectList aspects = EntityAspects.of(sample);
        expect(problems, !aspects.isEmpty(), "a pig has no aspects in the host's data");
        if (!aspects.isEmpty()) {
            Holder<IAspect> first = aspects.entries().get(0).aspect();
            int before = AspectPools.amount(player, first);
            for (int i = 0; i < 40; i++) {
                LivingEntity dead = mob(level, EntityType.PIG, centre.above(), 0.0);
                dead.kill();
                BulletTrace.afterHit(level, player, ups(), dead);
            }
            expect(problems, AspectPools.amount(player, first) == before, "points without the upgrade");
            for (int i = 0; i < 60 && AspectPools.amount(player, first) == before; i++) {
                LivingEntity dead = mob(level, EntityType.PIG, centre.above(), 0.0);
                dead.kill();
                BulletTrace.afterHit(level, player, ups(RevolverUpgrade.KNOWLEDGE, 5), dead);
            }
            expect(problems, AspectPools.amount(player, first) > before, "sixty kills at level 5 gave no point");
            int mid = AspectPools.amount(player, first);
            for (int i = 0; i < 40; i++) {
                LivingEntity alive = mob(level, EntityType.PIG, centre.above(), 0.0);
                BulletTrace.afterHit(level, player, ups(RevolverUpgrade.KNOWLEDGE, 5), alive);
            }
            expect(problems, AspectPools.amount(player, first) == mid, "points for a creature that is alive");
        }
        TestSupport.done(helper, problems);
    }

    /** Tainted: 10% Taint Poison II for 200 ticks after a hit. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_tainted_poison(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        ServerPlayer player = shooter(helper, centre, "b9t");
        int poisoned = 0;
        for (int i = 0; i < 300; i++) {
            LivingEntity pig = mob(level, EntityType.PIG, centre.above(), 0.0);
            BulletTrace.afterHit(level, player, ups(RevolverUpgrade.TAINTED, 1), pig);
            var effect = pig.getEffect(com.leclowndu93150.thaumaturge.registry.TTMobEffects.FLUX_TAINT);
            if (effect != null) {
                poisoned++;
                expect(problems, effect.getAmplifier() == 1 && effect.getDuration() > 190 && effect.getDuration() <= 200, "poison " + effect.getAmplifier() + " for " + effect.getDuration());
            }
        }
        expect(problems, poisoned > 10 && poisoned < 60, "poisoned " + poisoned + " of 300 (want about 30, one in ten)");
        LivingEntity clean = mob(level, EntityType.PIG, centre.above(), 0.0);
        BulletTrace.afterHit(level, player, ups(), clean);
        expect(problems, !clean.hasEffect(com.leclowndu93150.thaumaturge.registry.TTMobEffects.FLUX_TAINT), "poison without the upgrade");
        TestSupport.done(helper, problems);
    }

    /** Void: Level uses back in the first Level ticks of every 100 (1, 2 or 3 a hundred ticks), only while damaged; warp equals the level. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_void(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b9v");
        RevolverItem item = (RevolverItem) TBItems.REVOLVER.get();
        for (int lvl = 0; lvl <= 3; lvl++) {
            ItemStack gun = lvl == 0 ? revolver() : revolver(RevolverUpgrade.VOID, lvl);
            gun.setDamageValue(50);
            for (int tick = 0; tick < 100; tick++) {
                player.tickCount = 1000 + tick;
                item.inventoryTick(gun, level, player, 0, false);
            }
            int repaired = 50 - gun.getDamageValue();
            expect(problems, repaired == lvl, "void " + lvl + " repaired " + repaired + " in 100 ticks");
            expect(problems, item.warp(gun, player) == lvl, "void " + lvl + " warp " + item.warp(gun, player));
        }
        ItemStack whole = revolver(RevolverUpgrade.VOID, 3);
        player.tickCount = 1000;
        item.inventoryTick(whole, level, player, 0, false);
        expect(problems, whole.getDamageValue() == 0, "an undamaged revolver went below zero");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the jar menu

    /** The menu: the jar slot takes only a jar of aversio, the revolver's own slot is locked, shift-click and closing put the jar into and back from the component. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_menu(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b9m");
        ItemStack gun = revolver();
        Revolvers.setJar(gun, ammoJar(level, TTItems.JAR_NORMAL.get(), 2));
        player.getInventory().setItem(0, gun);
        player.getInventory().selected = 0;
        player.getInventory().setItem(9, ammoJar(level, TTItems.JAR_VOID.get(), 5));
        player.getInventory().setItem(10, new ItemStack(Items.DIRT));
        RevolverMenu menu = new RevolverMenu(7, player.getInventory(), 0);
        expect(problems, menu.slots.size() == 37, "slots " + menu.slots.size());
        expect(problems, aversioIn(level, menu.getSlot(0).getItem()) == 2, "the jar was not in the slot");
        expect(problems, menu.stillValid(player), "the menu is not valid with the revolver in hand");
        expect(problems, !menu.getSlot(RevolverMenu.HOTBAR_START).mayPickup(player) && !menu.getSlot(RevolverMenu.HOTBAR_START).mayPlace(new ItemStack(Items.DIRT)),
                "the revolver's slot is not locked");
        expect(problems, menu.getSlot(RevolverMenu.HOTBAR_START + 1).mayPickup(player), "another hotbar slot is locked");
        expect(problems, menu.quickMoveStack(player, menu.blockedSlot()).isEmpty(), "the locked slot was shift-clicked out");
        expect(problems, !menu.getSlot(0).mayPlace(new ItemStack(Items.DIRT)) && !menu.getSlot(0).mayPlace(new ItemStack(TTItems.JAR_NORMAL.get()))
                && menu.getSlot(0).mayPlace(ammoJar(level, TTItems.JAR_VOID.get(), 1)), "the jar slot's rule");
        expect(problems, menu.getSlot(0).getMaxStackSize() == 1, "the jar slot holds more than one");
        // take the jar out with shift, then put the void jar in with shift (inventory slot 9 is menu slot 1)
        expect(problems, !menu.quickMoveStack(player, 0).isEmpty() && menu.getSlot(0).getItem().isEmpty(), "shift-click out of the jar slot");
        expect(problems, menu.quickMoveStack(player, 10).isEmpty(), "dirt was shift-clicked into the jar slot");
        int voidJarSlot = -1;
        for (int i = 1; i < 37; i++) {
            if (menu.getSlot(i).getItem().is(TTItems.JAR_VOID.get())) {
                voidJarSlot = i;
            }
        }
        expect(problems, voidJarSlot > 0, "the void jar is not in the menu");
        if (voidJarSlot > 0) {
            menu.quickMoveStack(player, voidJarSlot);
            expect(problems, menu.getSlot(0).getItem().is(TTItems.JAR_VOID.get()), "shift-click into the jar slot");
        }
        // closing writes the jar into the revolver
        menu.removed(player);
        ItemStack stored = Revolvers.jar(player.getInventory().getItem(0));
        expect(problems, stored.is(TTItems.JAR_VOID.get()) && aversioIn(level, stored) == 5, "the closed menu left " + stored);
        // an empty slot removes the component; a revolver that left the hand is no longer valid
        RevolverMenu again = new RevolverMenu(8, player.getInventory(), 0);
        again.getSlot(0).set(ItemStack.EMPTY);
        again.removed(player);
        expect(problems, Revolvers.jar(player.getInventory().getItem(0)).isEmpty(), "an emptied slot left a jar in the revolver");
        player.getInventory().setItem(0, ItemStack.EMPTY);
        expect(problems, !again.stillValid(player), "the menu stays valid with no revolver");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- recipes and research

    private static List<ItemStack> componentsOf(RevolverUpgradeRecipe recipe) {
        List<ItemStack> out = new ArrayList<>();
        for (Ingredient ing : recipe.components()) {
            out.add(ing.getItems()[0]);
        }
        return out;
    }

    /** The revolver itself: an infusion of the host, gated on its entry, giving the revolver. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_revolver_recipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        RecipeHolder<?> holder = level.getRecipeManager().byKey(id("infusion/revolver")).orElse(null);
        expect(problems, holder != null, "infusion/revolver is missing");
        if (holder != null) {
            expect(problems, holder.value() instanceof com.leclowndu93150.thaumaturge.content.infusion.InfusionRecipe, "not a host infusion recipe: " + holder.value().getClass());
            expect(problems, holder.value() instanceof ResearchGated g && g.researchGate().isPresent() && g.researchGate().get().entry().equals(id("revolver")),
                    "not gated on the revolver entry");
            expect(problems, holder.value().getResultItem(level.registryAccess()).is(TBItems.REVOLVER.get()), "the result is not the revolver");
            if (holder.value() instanceof com.leclowndu93150.thaumaturge.api.recipe.IInfusionRecipe r) {
                expect(problems, r.components().size() == 12 && r.catalyst().test(new ItemStack(Items.IRON_BLOCK)), "components " + r.components().size());
                expect(problems, r.aspects().amountOf(Aspects.resolve(level, TTAspects.AVERSIO)) == 256 && r.aspects().size() == 8, "aspects " + r.aspects());
                expect(problems, r.instability() == 2, "instability " + r.instability());
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The 15 upgrade recipes: type, gate, match, the cost doubling per level, instability per level, conflicts, the maximum, the stack that comes out. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_upgrade_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        boolean concilium = ModList.get().isLoaded("thaumicconcilium");
        int found = 0;
        for (RevolverUpgrade up : RevolverUpgrade.values()) {
            List<String> names = new ArrayList<>(List.of(up.id));
            int loaded = 0;
            for (String name : names) {
                RecipeHolder<?> holder = level.getRecipeManager().byKey(id("revolver_upgrade/" + name)).orElse(null);
                if (holder == null) {
                    continue;
                }
                loaded++;
                if (!(holder.value() instanceof RevolverUpgradeRecipe recipe)) {
                    problems.add(name + " is of another class");
                    continue;
                }
                expect(problems, recipe.upgrade() == up, name + " upgrades " + recipe.upgrade());
                expect(problems, recipe.getType() == TTRecipeTypes.INFUSION_ENCHANTMENT.get(), name + " is not of the host's infusion enchantment type");
                expect(problems, BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer()).equals(id("revolver_upgrade")), name + " serializer");
                expect(problems, recipe.researchGate().isPresent() && recipe.researchGate().get().entry().equals(id("revolver_" + up.id)), name + " gate " + recipe.researchGate());
                List<ItemStack> comps = componentsOf(recipe);
                expect(problems, recipe.matches(new InfusionInput(revolver(), new ArrayList<>(comps)), level), name + " does not match a bare revolver");
                expect(problems, !recipe.matches(new InfusionInput(new ItemStack(Items.IRON_SWORD), new ArrayList<>(comps)), level), name + " matches a sword");
                expect(problems, !recipe.matches(new InfusionInput(revolver(), new ArrayList<>()), level), name + " matches with no components");
                // levels: cost doubles, instability grows, the result has one more level, the last level is refused
                int base = recipe.aspects().entries().get(0).amount();
                Holder<IAspect> aspect = recipe.aspects().entries().get(0).aspect();
                for (int lvl = 0; lvl < up.maxLevel; lvl++) {
                    ItemStack gun = revolver();
                    if (lvl > 0) {
                        Revolvers.setLevel(gun, up, lvl);
                    }
                    InfusionInput input = new InfusionInput(gun, new ArrayList<>(comps));
                    expect(problems, recipe.matches(input, level), name + " does not match at level " + lvl);
                    expect(problems, recipe.jobEssentia(input).amountOf(aspect) == base * (1 << lvl), name + " level " + lvl + " costs " + recipe.jobEssentia(input).amountOf(aspect)
                            + " (want " + base * (1 << lvl) + ")");
                    expect(problems, recipe.jobInstability(input) == recipe.instability() + RevolverUpgradeRecipe.hostInstability(up, lvl), name + " instability at level " + lvl);
                    expect(problems, lvl == 0 || recipe.jobInstability(input) > recipe.instability(), name + " instability did not rise at level " + lvl);
                    ItemStack made = recipe.jobResult(input, net.minecraft.util.RandomSource.create(1L), level.registryAccess());
                    expect(problems, Revolvers.level(made, up) == lvl + 1 && made.getCount() == 1, name + " result level " + Revolvers.level(made, up));
                }
                ItemStack top = revolver(up, up.maxLevel);
                expect(problems, !recipe.matches(new InfusionInput(top, new ArrayList<>(comps)), level), name + " matches a revolver at the top level");
                // a conflicting upgrade refuses it; a harmless one does not
                for (RevolverUpgrade other : RevolverUpgrade.values()) {
                    if (other == up) {
                        continue;
                    }
                    boolean fits = recipe.matches(new InfusionInput(revolver(other, 1), new ArrayList<>(comps)), level);
                    expect(problems, fits == !up.conflictsWith(other), name + " with " + other + " on the revolver: matches " + fits);
                }
                expect(problems, recipe.resultItem().is(TBItems.REVOLVER.get()) && Revolvers.level(recipe.resultItem(), up) == 1, name + " display stack");
            }
            boolean wanted = up == RevolverUpgrade.PIERCING ? concilium : true;
            expect(problems, wanted ? loaded >= 1 : loaded == 0, up + ": " + loaded + " recipe(s) loaded (Concilium " + concilium + ")");
            if (up == RevolverUpgrade.SILVER) {
                // one recipe that takes a silver ingot or a primal charm in the middle slot
                RecipeHolder<?> holder = level.getRecipeManager().byKey(id("revolver_upgrade/silver")).orElse(null);
                if (holder != null && holder.value() instanceof RevolverUpgradeRecipe recipe) {
                    List<ItemStack> withCharm = componentsOf(recipe);
                    withCharm.set(2, new ItemStack(TTItems.PRIMAL_CHARM.get()));
                    expect(problems, recipe.matches(new InfusionInput(revolver(), withCharm), level), "silver does not take a primal charm");
                }
            }
            found += loaded;
        }
        expect(problems, found == (concilium ? 16 : 15), "recipes found " + found);
        TestSupport.done(helper, problems);
    }

    /** The research: the revolver's entry and one per upgrade on the original's cells, the host's hidden parent, warp on research, a recipe page that exists. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b9_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        boolean concilium = ModList.get().isLoaded("thaumicconcilium");
        Object[][] cells = {{"revolver", -6, -21, 0}, {"revolver_accuracy", -9, -19, 0}, {"revolver_bane_of_arthropods", -9, -20, 0}, {"revolver_bane_of_eldritch", -10, -20, 0},
                {"revolver_dueling", -9, -21, 0}, {"revolver_efficiency", -9, -22, 0}, {"revolver_eldritch", -10, -22, 2}, {"revolver_heavy", -9, -23, 0},
                {"revolver_knowledge", -8, -24, 0}, {"revolver_piercing", -7, -25, 0}, {"revolver_power", -7, -24, 0}, {"revolver_primal", -10, -25, 4},
                {"revolver_silver", -6, -24, 0}, {"revolver_speed", -5, -24, 0}, {"revolver_tainted", -4, -24, 3}, {"revolver_void", -5, -25, 2}};
        for (Object[] row : cells) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                expect(problems, name.equals("revolver_piercing") && !concilium, "entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            expect(problems, e.stages().size() == 2 && !e.stages().get(1).recipes().isEmpty(), name + " has no recipe page");
            expect(problems, e.stages().get(0).warp() == (int) row[3], name + " warp " + e.stages().get(0).warp());
            if (name.equals("revolver")) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath(TT, "infusion")) && p.inherit()), "revolver parents " + e.parents());
                expect(problems, e.complexity() == 3, "revolver complexity " + e.complexity());
            } else {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(id("revolver")) && !p.inherit()), name + " parents " + e.parents());
            }
            for (var recipe : e.stages().get(1).recipes()) {
                boolean present = level.getRecipeManager().byKey(recipe).isPresent();
                expect(problems, present,
                        name + " lists a recipe that does not exist: " + recipe);
            }
        }
        TestSupport.done(helper, problems);
    }
}
