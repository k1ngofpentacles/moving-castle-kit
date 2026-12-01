package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import dev.movingcastle.thaumichorizons.ThaumicHorizons;
import dev.movingcastle.thaumichorizons.golem.EntityPowderGolem;
import dev.movingcastle.thaumichorizons.planar.cloud.CloudBolt;
import dev.movingcastle.thaumichorizons.planar.cloud.CloudBlock;
import dev.movingcastle.thaumichorizons.planar.cloud.CloudControllers;
import dev.movingcastle.thaumichorizons.planar.cloud.CloudKind;
import dev.movingcastle.thaumichorizons.planar.cloud.CloudPickup;
import dev.movingcastle.thaumichorizons.planar.cloud.CloudRules;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneFeatures;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneMath;
import dev.movingcastle.thaumichorizons.planar.plane.PlanePlan;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneProfile;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneRecord;
import dev.movingcastle.thaumichorizons.planar.plane.Terms;
import dev.movingcastle.thaumichorizons.registry.THPlanarBlocks;
import dev.movingcastle.thaumichorizons.tools.focus.Liquefaction;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H7-3b: the ten planar clouds. Pure-function tests (weights of the three preview recipes, body count and altitude, every block inside
 * the shell, drop timers and tables, the packed column) and placed-in-level behaviour (farmland, cauldron, fire, melting, acid, contact, spore cows and
 * planting, drops, bolts, the animus golem, the wand pick-up and its research gate, the idle controller). No dimension is loaded.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsCloudTests {
    private static final String BATCH = "horizons_h7_3b";

    private HorizonsCloudTests() {
    }

    private static Map<String, Double> terms(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        }
        return m;
    }

    private static PlaneProfile forge() {
        return PlaneProfile.ofAmounts(terms(Terms.FIRE, 16, Terms.METAL, 16, Terms.EARTH, 12, Terms.ENERGY, 8, Terms.TRAP, 6, Terms.MINE, 6));
    }

    private static PlaneProfile storm() {
        return PlaneProfile.ofAmounts(terms(Terms.EARTH, 34, Terms.WEATHER, 20, Terms.PLANT, 16, Terms.AIR, 10, Terms.CRYSTAL, 14, Terms.LIGHT, 8, Terms.LIFE, 10));
    }

    private static PlaneProfile charnel() {
        return PlaneProfile.ofAmounts(terms(Terms.FLESH, 24, Terms.DEATH, 16, Terms.HUNGER, 12, Terms.SENSES, 12, Terms.WEAPON, 10, Terms.BEAST, 8, Terms.ELDRITCH, 8,
                Terms.ENTROPY, 6));
    }

    /** Every term at once: all ten kinds qualify and the weights sum past 1. */
    private static PlaneProfile everything() {
        return PlaneProfile.ofAmounts(terms(Terms.WEATHER, 10, Terms.WATER, 6, Terms.ENERGY, 8, Terms.FIRE, 8, Terms.POISON, 6, Terms.METAL, 8, Terms.FLESH, 8, Terms.AURA, 6,
                Terms.MAGIC, 6, Terms.MIND, 6, Terms.PLANT, 8, Terms.SOUL, 6, Terms.CRAFT, 6, Terms.EARTH, 10));
    }

    private static PlaneRecord record(int id, long seed, PlaneProfile p) {
        int radius = PlaneMath.radius(p.total(), 0.75);
        return new PlaneRecord(id, "Test " + id, 0x336699, radius, seed, p, PlaneMath.effects(p), "minecraft:overworld", new BlockPos(5, 70, 9), List.of());
    }

    private static void want(List<String> problems, String name, Map<CloudKind, Double> w, CloudKind... kinds) {
        for (CloudKind k : kinds) {
            if (!w.containsKey(k)) {
                problems.add(name + ": " + k + " missing though its aspects are there (weights " + w + ")");
            }
        }
    }

    private static void not(List<String> problems, String name, Map<CloudKind, Double> w, CloudKind... kinds) {
        for (CloudKind k : kinds) {
            if (w.containsKey(k)) {
                problems.add(name + ": " + k + " present though its aspects are absent (" + w.get(k) + ")");
            }
        }
    }

    // ================================================================ generation
    @GameTest(template = "empty", batch = BATCH)
    public static void cloud_kinds_follow_the_three_recipes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Map<CloudKind, Double> st = PlaneFeatures.cloudWeights(storm());
        want(problems, "storm", st, CloudKind.MUNDANE, CloudKind.THUNDER, CloudKind.SPORE);
        not(problems, "storm", st, CloudKind.PLASMA, CloudKind.ACID, CloudKind.ALLOY, CloudKind.TUMOROUS, CloudKind.VIS, CloudKind.GLYPH, CloudKind.ANIMUS);
        // forge: the stub names plasma and alloy; its Energy 8/64 also lifts the Thundercloud over the 0.05 line by the formula (Weather 0.5 + Energy 1 + Air 0.25)
        Map<CloudKind, Double> fo = PlaneFeatures.cloudWeights(forge());
        want(problems, "forge", fo, CloudKind.PLASMA, CloudKind.ALLOY);
        not(problems, "forge", fo, CloudKind.MUNDANE, CloudKind.ACID, CloudKind.TUMOROUS, CloudKind.VIS, CloudKind.GLYPH, CloudKind.SPORE, CloudKind.ANIMUS);
        Map<CloudKind, Double> ch = PlaneFeatures.cloudWeights(charnel());
        want(problems, "charnel", ch, CloudKind.TUMOROUS, CloudKind.GLYPH);
        not(problems, "charnel", ch, CloudKind.MUNDANE, CloudKind.THUNDER, CloudKind.PLASMA, CloudKind.ACID, CloudKind.ALLOY, CloudKind.VIS, CloudKind.SPORE, CloudKind.ANIMUS);
        // the planned bodies only use qualifying kinds, and the kinds each recipe names appear over a few seeds
        PlaneProfile[] ps = {storm(), forge(), charnel()};
        for (int i = 0; i < 3; i++) {
            Map<CloudKind, Double> w = PlaneFeatures.cloudWeights(ps[i]);
            EnumMap<CloudKind, Integer> seen = new EnumMap<>(CloudKind.class);
            for (int seed = 0; seed < 8; seed++) {
                for (PlaneFeatures.CloudBody b : PlanePlan.build(record(10 + i, 700L + seed, ps[i])).features().cloudBodies()) {
                    seen.merge(b.kind(), 1, Integer::sum);
                    if (!w.containsKey(b.kind())) {
                        problems.add("recipe " + i + ": a " + b.kind() + " body though it does not qualify");
                    }
                }
            }
            for (CloudKind k : w.keySet()) {
                if (w.get(k) >= 0.2 && !seen.containsKey(k)) {
                    problems.add("recipe " + i + ": " + k + " (weight " + w.get(k) + ") never drawn in 8 planes");
                }
            }
        }
        // no kind qualifies -> no clouds
        PlaneProfile bare = PlaneProfile.ofAmounts(terms(Terms.EARTH, 20, Terms.ORDER, 10));
        if (!PlaneFeatures.cloudWeights(bare).isEmpty() || !PlanePlan.build(record(20, 5L, bare)).features().cloudBodies().isEmpty()) {
            problems.add("a plane without cloud aspects has clouds");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void bodies_count_altitude_and_shell(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // the count formula: clamp(round(R/16 (0.5 + 2W)), 1, 24)
        if (CloudRules.bodyCount(32, 0.05, true) != 1 || CloudRules.bodyCount(32, 1.0, true) != 5 || CloudRules.bodyCount(127, 1.0, true) != 20
                || CloudRules.bodyCount(127, 9.0, true) != 20 || CloudRules.bodyCount(400, 1.0, true) != 24 || CloudRules.bodyCount(90, 0.5, false) != 0) {
            problems.add("body count formula: " + CloudRules.bodyCount(32, 0.05, true) + "/" + CloudRules.bodyCount(32, 1.0, true) + "/" + CloudRules.bodyCount(127, 1.0, true)
                    + "/" + CloudRules.bodyCount(127, 9.0, true) + "/" + CloudRules.bodyCount(400, 1.0, true));
        }
        PlaneProfile[] ps = {storm(), forge(), charnel(), everything()};
        for (int i = 0; i < ps.length; i++) {
            for (int seed = 0; seed < 6; seed++) {
                PlanePlan plan = PlanePlan.build(record(30 + i, 1300L + 17 * seed, ps[i]));
                PlaneFeatures f = plan.features();
                List<PlaneFeatures.CloudBody> bodies = f.cloudBodies();
                if (bodies.size() > CloudRules.MAX_BODIES || bodies.isEmpty()) {
                    problems.add("plane " + i + "/" + seed + ": " + bodies.size() + " bodies");
                }
                double sum = 0;
                for (double w : PlaneFeatures.cloudWeights(ps[i]).values()) {
                    sum += w;
                }
                int want = CloudRules.bodyCount(plan.radius, sum, true);
                if (bodies.size() > want || bodies.size() < want - 1) {
                    problems.add("plane " + i + "/" + seed + ": " + bodies.size() + " bodies, formula " + want + " (R" + plan.radius + ")");
                }
                int lo = CloudRules.altitudeLow(plan.radius);
                int hi = CloudRules.altitudeHigh(plan.radius);
                for (PlaneFeatures.CloudBody b : bodies) {
                    int dy = b.y() - PlanePlan.Y;
                    if (dy < 2 || dy > hi + 0 || dy < Math.min(lo, hi) - 12) {
                        problems.add("plane " + i + "/" + seed + ": body at altitude " + dy + " outside " + lo + ".." + hi);
                    }
                    if (b.blocks() < 8 || b.blocks() > 110) {
                        problems.add("plane " + i + "/" + seed + ": body of " + b.blocks() + " blocks");
                    }
                }
                double lim = plan.radius - 4.0;
                for (PlaneFeatures.Cell c : f.cloudCells()) {
                    double dx = c.x();
                    double dy = c.y() - PlanePlan.Y;
                    double dz = c.z() - plan.cz;
                    if (dx * dx + dy * dy + dz * dz > lim * lim + 0.01) {
                        problems.add("plane " + i + "/" + seed + ": cloud block " + c + " outside the shell");
                        break;
                    }
                    if (!CloudKind.isCloudKey(c.key())) {
                        problems.add("not a cloud key: " + c.key());
                        break;
                    }
                }
                if (f.counts().get("cloud_blocks") != f.cloudCells().size()) {
                    problems.add("plane " + i + "/" + seed + ": counted " + f.counts().get("cloud_blocks") + " cloud blocks, " + f.cloudCells().size() + " listed");
                }
            }
        }
        // determinism
        PlanePlan a = PlanePlan.build(record(40, 99L, storm()));
        PlanePlan b = PlanePlan.build(record(40, 99L, storm()));
        if (!a.features().cloudCells().equals(b.features().cloudCells())) {
            problems.add("cloud generation is not deterministic");
        }
        // the plain average body is near the stub's 30 to 60 blocks
        int n = 0;
        int blocks = 0;
        for (int seed = 0; seed < 20; seed++) {
            for (PlaneFeatures.CloudBody body : PlanePlan.build(record(50, 5000L + seed, storm())).features().cloudBodies()) {
                n++;
                blocks += body.blocks();
            }
        }
        double mean = n == 0 ? 0 : blocks / (double) n;
        if (mean < 28 || mean > 75) {
            problems.add("mean body size " + mean + " blocks, the stub says about 30 to 60");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void clouds_paint_into_air_only_and_are_registered_blocks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        PlanePlan plan = PlanePlan.build(record(60, 4242L, storm()));
        List<PlaneFeatures.Cell> cells = plan.features().cloudCells();
        if (cells.isEmpty()) {
            problems.add("no cloud blocks");
        } else {
            PlaneFeatures.Cell c = cells.get(0);
            net.minecraft.world.level.chunk.ChunkAccess chunk = new net.minecraft.world.level.chunk.ProtoChunk(new net.minecraft.world.level.ChunkPos(c.x() >> 4, c.z() >> 4),
                    net.minecraft.world.level.chunk.UpgradeData.EMPTY, net.minecraft.world.level.LevelHeightAccessor.create(0, 256),
                    level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME), null);
            BlockPos at = new BlockPos(c.x(), c.y(), c.z());
            chunk.setBlockState(at, Blocks.STONE.defaultBlockState(), false);
            plan.paint(chunk);
            if (!chunk.getBlockState(at).is(Blocks.STONE)) {
                problems.add("a cloud block replaced stone at " + at);
            }
            boolean found = false;
            for (PlaneFeatures.Cell o : cells) {
                if ((o.x() >> 4) == (c.x() >> 4) && (o.z() >> 4) == (c.z() >> 4) && !(o.x() == c.x() && o.y() == c.y() && o.z() == c.z())
                        && chunk.getBlockState(new BlockPos(o.x(), o.y(), o.z())).getBlock() instanceof CloudBlock cb && cb.kind().blockName().equals(o.key())) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                problems.add("no cloud block of the plan stands in the painted chunk");
            }
        }
        for (CloudKind k : CloudKind.values()) {
            Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("thaumichorizons", k.blockName()));
            if (!(b instanceof CloudBlock cb) || cb.kind() != k) {
                problems.add("block " + k.blockName() + " missing or of the wrong kind");
            } else {
                if (b.defaultBlockState().getLightEmission() != (k.glow() ? 15 : 0)) {
                    problems.add(k + " light " + b.defaultBlockState().getLightEmission());
                }
                if (b.defaultBlockState().getDestroySpeed(level, BlockPos.ZERO) >= 0.0F) {
                    problems.add(k + " is breakable");
                }
                if (!b.defaultBlockState().getCollisionShape(level, BlockPos.ZERO).isEmpty()) {
                    problems.add(k + " has collision");
                }
                if (b.defaultBlockState().canOcclude()) {
                    problems.add(k + " is opaque");
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ rules
    @GameTest(template = "empty", batch = BATCH)
    public static void drop_timers_tables_and_columns(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int[] timers = {-1, -1, 120, -1, 480, 480, 80, 360, 280, 550};
        Random rnd = new Random(7);
        for (CloudKind k : CloudKind.values()) {
            if (k.dropTimer() != timers[k.meta()]) {
                problems.add(k + " timer " + k.dropTimer());
            }
            for (int i = 0; i < 300; i++) {
                int t = CloudRules.rearm(k, rnd);
                int lo = k.dropTimer() / 2;
                if (k.dropTimer() < 0 ? t != -1 : (t < lo || t >= k.dropTimer())) {
                    problems.add(k + " re-armed to " + t + ", want " + lo + " to " + (k.dropTimer() - 1));
                    break;
                }
            }
        }
        // alloy table over its 75 rolls
        EnumMap<CloudRules.Nugget, Integer> alloy = new EnumMap<>(CloudRules.Nugget.class);
        for (int i = 0; i < 75; i++) {
            alloy.merge(CloudRules.alloy(i), 1, Integer::sum);
        }
        if (alloy.get(CloudRules.Nugget.GOLD) != 6 || alloy.get(CloudRules.Nugget.SILVER) != 6 || alloy.get(CloudRules.Nugget.COPPER) != 8 || alloy.get(CloudRules.Nugget.TIN) != 10
                || alloy.get(CloudRules.Nugget.LEAD) != 10 || alloy.get(CloudRules.Nugget.QUICKSILVER) != 10 || alloy.get(CloudRules.Nugget.IRON) != 25) {
            problems.add("alloy table " + alloy);
        }
        for (CloudRules.Nugget n : CloudRules.Nugget.values()) {
            if (CloudControllers.nugget(n) == null || CloudControllers.nugget(n).getDescriptionId().isEmpty()) {
                problems.add("no nugget item for " + n);
            }
        }
        // tumorous: 0 beef, 1 pork, 2 chicken, 3 a fish, 4-9 the unidentifiable meat
        EnumMap<CloudRules.Meat, Integer> meat = new EnumMap<>(CloudRules.Meat.class);
        for (int r = 0; r < 10; r++) {
            for (int f = 0; f < 3; f++) {
                meat.merge(CloudRules.tumorous(r, f), 1, Integer::sum);
            }
        }
        if (meat.get(CloudRules.Meat.UNIDENTIFIABLE) != 18 || meat.get(CloudRules.Meat.BEEF) != 3 || meat.get(CloudRules.Meat.COD) != 1 || meat.get(CloudRules.Meat.SALMON) != 1
                || meat.get(CloudRules.Meat.TROPICAL_FISH) != 1) {
            problems.add("tumorous table " + meat);
        }
        for (CloudRules.Meat m : CloudRules.Meat.values()) {
            if (CloudControllers.meat(m) == null) {
                problems.add("no meat item for " + m);
            }
        }
        // vis: six primals; glyph xp 0..3
        Set<String> primals = new java.util.HashSet<>();
        for (int i = 0; i < 6; i++) {
            primals.add(CloudRules.visPrimal(i));
        }
        if (primals.size() != 6 || !primals.contains("aqua") || CloudRules.visPrimal(0).equals(CloudRules.visPrimal(1))) {
            problems.add("vis primals " + primals);
        }
        for (int i = 0; i < 4; i++) {
            if (CloudRules.glyphXp(i) != i) {
                problems.add("glyph xp " + i);
            }
        }
        // spore: every table name resolves to a block, each category plants only what it should
        Set<String> names = new java.util.HashSet<>();
        for (String cat : List.of("farmland", "dirt", "stone", "grass", "sand", "soul_sand")) {
            for (int i = 0; i < 4000; i++) {
                CloudRules.Plant p = CloudRules.spore(cat, rnd);
                if (p == null) {
                    problems.add("spore " + cat + " plants nothing");
                    break;
                }
                names.add(cat + ":" + p.block());
            }
        }
        for (String n : names) {
            String block = n.substring(n.indexOf(':') + 1);
            if (CloudControllers.plantBlock(block) == null) {
                problems.add("spore table names unknown block " + block);
            }
        }
        if (CloudRules.spore("rock", rnd) != null || !CloudRules.sporeCategory("minecraft:grass_block").equals("grass") || !CloudRules.sporeCategory("minecraft:red_sand").equals("sand")
                || !CloudRules.sporeCategory("minecraft:bedrock").isEmpty()) {
            problems.add("spore categories");
        }
        if (!names.contains("farmland:minecraft:wheat") || !names.contains("farmland:minecraft:carrots") || !names.contains("farmland:minecraft:potatoes")
                || !names.contains("farmland:minecraft:melon_stem") || !names.contains("grass:tt:silverwood_sapling") || !names.contains("grass:tt:vishroom")
                || !names.contains("grass:tt:shimmerleaf") || !names.contains("grass:tt:greatwood_sapling") || !names.contains("sand:tt:cinderpearl")
                || !names.contains("dirt:minecraft:mycelium") || !names.contains("stone:minecraft:brown_mushroom") || !names.contains("soul_sand:minecraft:nether_wart")) {
            problems.add("spore table is missing entries: " + names);
        }
        // melt rules
        if (CloudRules.plasma(Liquefaction.Kind.WATER, false, false) != CloudRules.Melt.WATER || CloudRules.plasma(Liquefaction.Kind.WATER, false, true) != CloudRules.Melt.AIR
                || CloudRules.plasma(Liquefaction.Kind.DIRT, false, false) != CloudRules.Melt.DIRT || CloudRules.plasma(Liquefaction.Kind.TNT, false, false) != CloudRules.Melt.TNT
                || CloudRules.plasma(Liquefaction.Kind.BURN, false, false) != CloudRules.Melt.FIRE || CloudRules.plasma(Liquefaction.Kind.LAVA, true, false) != CloudRules.Melt.NONE
                || CloudRules.plasma(Liquefaction.Kind.SMELT, true, false) != CloudRules.Melt.FIRE || CloudRules.plasma(Liquefaction.Kind.SMELT, false, false) != CloudRules.Melt.NONE
                || CloudRules.acid(Liquefaction.Kind.BURN, false) != CloudRules.Melt.AIR || CloudRules.acid(Liquefaction.Kind.DIRT, false) != CloudRules.Melt.DIRT
                || CloudRules.acid(Liquefaction.Kind.WATER, true) != CloudRules.Melt.NONE || CloudRules.acid(Liquefaction.Kind.TNT, true) != CloudRules.Melt.NONE) {
            problems.add("melt rules");
        }
        // the packed column
        int v = CloudRules.pack(15, 3, -20, 9, 256);
        if (CloudRules.packedX(v) != 15 || CloudRules.packedZ(v) != 3 || CloudRules.packedY(v) != -20 || CloudRules.packedKind(v) != 9 || CloudRules.packedDown(v) != 256) {
            problems.add("packed column " + Integer.toHexString(v));
        }
        v = CloudRules.pack(0, 12, 255, 0, 2);
        if (CloudRules.packedX(v) != 0 || CloudRules.packedZ(v) != 12 || CloudRules.packedY(v) != 255 || CloudRules.packedKind(v) != 0 || CloudRules.packedDown(v) != 2) {
            problems.add("packed column 2 " + Integer.toHexString(v));
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ placed
    private static final BlockPos GROUND = new BlockPos(1, 0, 1);
    private static final BlockPos CLOUD = new BlockPos(1, 2, 1);

    private static void cloud(GameTestHelper helper, CloudKind k) {
        helper.setBlock(CLOUD, THPlanarBlocks.CLOUDS.get(k).get().defaultBlockState());
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void default_clouds_wet_farmland_fill_cauldrons_and_put_out_fire(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(CLOUD);
        if (level.getBiome(abs).value().coldEnoughToSnow(abs)) {
            problems.add("the test arena is a cold biome, the rain branch cannot be tried here");
        }
        cloud(helper, CloudKind.MUNDANE);
        if (CloudControllers.at(level, abs) == null) {
            problems.add("a placed cloud is not registered with the controller");
        }
        helper.setBlock(GROUND, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 0));
        CloudControllers.scanNow(level, abs);
        BlockState farm = helper.getBlockState(GROUND);
        if (!farm.is(Blocks.FARMLAND) || farm.getValue(FarmBlock.MOISTURE) != 7) {
            problems.add("farmland below a cloud is not wet: " + farm);
        }
        var cc = CloudControllers.at(level, abs);
        if (cc == null || cc.down != 2) {
            problems.add("the column is " + (cc == null ? -1 : cc.down) + " blocks, want 2");
        }
        helper.setBlock(GROUND, Blocks.CAULDRON);
        CloudControllers.scanNow(level, abs);
        BlockState cauldron = helper.getBlockState(GROUND);
        if (!cauldron.is(Blocks.WATER_CAULDRON) || cauldron.getValue(LayeredCauldronBlock.LEVEL) != 3) {
            problems.add("a cauldron below a cloud is not full: " + cauldron);
        }
        helper.setBlock(GROUND, Blocks.DIRT);
        helper.setBlock(GROUND.above(), Blocks.FIRE);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND.above()).isAir()) {
            problems.add("fire above the target stays: " + helper.getBlockState(GROUND.above()));
        }
        // the cloud is gone: nothing is left registered
        helper.setBlock(CLOUD, Blocks.AIR);
        if (CloudControllers.at(level, abs) != null) {
            problems.add("a removed cloud is still registered");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void plasma_and_alloy_melt_acid_dissolves(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(CLOUD);
        cloud(helper, CloudKind.PLASMA);
        helper.setBlock(GROUND, Blocks.OAK_LEAVES);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.FIRE)) {
            problems.add("plasma over leaves: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(GROUND, Blocks.ICE);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.WATER)) {
            problems.add("plasma over ice: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(GROUND, Blocks.GRASS_BLOCK);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.DIRT)) {
            problems.add("plasma over grass: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(GROUND, Blocks.STONE);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.STONE)) {
            problems.add("plasma melted stone: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(GROUND, Blocks.OAK_PLANKS);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.FIRE)) {
            problems.add("plasma over flammable planks: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.ALLOY);
        helper.setBlock(GROUND, Blocks.OAK_LEAVES);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.FIRE)) {
            problems.add("alloy over leaves: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.ACID);
        helper.setBlock(GROUND, Blocks.OAK_LEAVES);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).isAir()) {
            problems.add("acid over leaves: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(GROUND, Blocks.GRASS_BLOCK);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.DIRT)) {
            problems.add("acid over grass: " + helper.getBlockState(GROUND));
        }
        helper.setBlock(GROUND, Blocks.ICE);
        CloudControllers.scanNow(level, abs);
        if (!helper.getBlockState(GROUND).is(Blocks.ICE)) {
            problems.add("acid changed ice: " + helper.getBlockState(GROUND));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void contact_fire_acid_and_spore_cows(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        // standing in a Plasma or Alloy Cloud: fire; in an Acid Cloud: 1 dissolve damage; a Mundane Cloud: nothing
        for (CloudKind k : new CloudKind[] {CloudKind.PLASMA, CloudKind.ALLOY, CloudKind.ACID, CloudKind.MUNDANE}) {
            helper.setBlock(CLOUD, THPlanarBlocks.CLOUDS.get(k).get().defaultBlockState());
            BlockPos abs = helper.absolutePos(CLOUD);
            Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, CLOUD);
            float before = pig.getHealth();
            level.getBlockState(abs).entityInside(level, abs, pig);
            boolean fire = pig.getRemainingFireTicks() > 0;
            boolean hurt = pig.getHealth() < before;
            if (fire != k.setsOnFire() || hurt != (k == CloudKind.ACID)) {
                problems.add(k + ": contact set fire " + fire + ", hurt " + hurt);
            }
            if (k == CloudKind.ACID && Math.abs(before - pig.getHealth() - 1.0F) > 0.01F) {
                problems.add("acid dealt " + (before - pig.getHealth()));
            }
            pig.discard();
        }
        // a cow under a Spore Cloud becomes a mooshroom; under a Mundane Cloud it stays
        helper.setBlock(GROUND, Blocks.AIR);
        cloud(helper, CloudKind.MUNDANE);
        BlockPos abs = helper.absolutePos(CLOUD);
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 1, 1));
        CloudControllers.entitiesNow(level, abs);
        if (cow.isRemoved()) {
            problems.add("a Mundane Cloud changed a cow");
        }
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.SPORE);
        CloudControllers.entitiesNow(level, abs);
        List<MushroomCow> shrooms = level.getEntitiesOfClass(MushroomCow.class, new AABB(helper.absolutePos(new BlockPos(1, 1, 1))).inflate(2));
        if (shrooms.isEmpty() || !cow.isRemoved()) {
            problems.add("a Spore Cloud did not turn the cow into a mooshroom (" + shrooms.size() + ")");
        } else {
            shrooms.forEach(Pig -> Pig.discard());
        }
        // a burning pig under a Mundane Cloud is put out
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.MUNDANE);
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 1, 1));
        pig.igniteForSeconds(5.0F);
        CloudControllers.entitiesNow(level, abs);
        if (pig.isOnFire()) {
            problems.add("a Mundane Cloud did not put the pig out");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void drops_spores_bolts_and_the_animus_golem(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(CLOUD);
        Random rnd = new Random(11);
        helper.setBlock(GROUND, Blocks.STONE);
        AABB zone = new AABB(abs).inflate(3, 6, 3);
        // alloy: an invulnerable nugget
        cloud(helper, CloudKind.ALLOY);
        CloudControllers.dropNow(level, abs, rnd);
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, zone);
        if (items.size() != 1 || !items.get(0).isInvulnerable() || !BuiltInRegistries.ITEM.getKey(items.get(0).getItem().getItem()).getPath().contains("nugget")) {
            problems.add("alloy drop: " + items);
        }
        items.forEach(ItemEntity::discard);
        // tumorous: meat
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.TUMOROUS);
        CloudControllers.dropNow(level, abs, rnd);
        items = level.getEntitiesOfClass(ItemEntity.class, zone);
        if (items.size() != 1 || !items.get(0).isInvulnerable()) {
            problems.add("tumorous drop: " + items);
        }
        items.forEach(ItemEntity::discard);
        // vis: an aspect orb
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.VIS);
        CloudControllers.dropNow(level, abs, rnd);
        if (level.getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb.class, zone).size() != 1) {
            problems.add("vis cloud dropped no aspect orb");
        }
        level.getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb.class, zone).forEach(e -> e.discard());
        // glyph: xp over many rolls (zero rolls spawn nothing)
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.GLYPH);
        for (int i = 0; i < 40; i++) {
            CloudControllers.dropNow(level, abs, rnd);
        }
        List<net.minecraft.world.entity.ExperienceOrb> xp = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, zone);
        if (xp.isEmpty() || xp.size() > 40 || xp.stream().anyMatch(o -> o.getValue() < 1 || o.getValue() > 3)) {
            problems.add("glyph drops: " + xp.size() + " orbs");
        }
        xp.forEach(e -> e.discard());
        // thunder: a bolt as long as the column, striking the first block
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.THUNDER);
        CloudControllers.dropNow(level, abs, rnd);
        List<CloudBolt> bolts = level.getEntitiesOfClass(CloudBolt.class, zone);
        if (bolts.size() != 1 || bolts.get(0).length() != 1 || bolts.get(0).animating()) {
            problems.add("thunder bolt: " + bolts.size() + (bolts.isEmpty() ? "" : " length " + bolts.get(0).length()));
        }
        bolts.forEach(e -> e.discard());
        // animus: an animating bolt, and its strike turns the block into a berserk masterless golem for 60 s
        helper.setBlock(CLOUD, Blocks.AIR);
        cloud(helper, CloudKind.ANIMUS);
        CloudControllers.dropNow(level, abs, rnd);
        bolts = level.getEntitiesOfClass(CloudBolt.class, zone);
        if (bolts.size() != 1 || !bolts.get(0).animating()) {
            problems.add("animus bolt: " + bolts.size());
        }
        bolts.forEach(e -> e.discard());
        BlockPos ground = helper.absolutePos(GROUND);
        if (!CloudControllers.animate(level, ground)) {
            problems.add("the animus strike made no golem");
        }
        List<EntityPowderGolem> golems = level.getEntitiesOfClass(EntityPowderGolem.class, new AABB(ground).inflate(2));
        if (golems.size() != 1 || !golems.get(0).isBerserk() || golems.get(0).ticksLeft() != 1200 || golems.get(0).isPermanent() || !level.getBlockState(ground).isAir()) {
            problems.add("animus golem: " + golems.size() + (golems.isEmpty() ? "" : " berserk " + golems.get(0).isBerserk() + " ticks " + golems.get(0).ticksLeft()));
        }
        golems.forEach(e -> e.discard());
        helper.setBlock(GROUND, Blocks.CHEST);
        if (CloudControllers.animate(level, ground)) {
            problems.add("a chest was animated");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void spore_clouds_plant_the_blocks_below(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(CLOUD);
        BlockPos above = helper.absolutePos(GROUND.above());
        Random rnd = new Random(3);
        cloud(helper, CloudKind.SPORE);
        for (Block ground : new Block[] {Blocks.FARMLAND, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.SOUL_SAND, Blocks.DIRT}) {
            helper.setBlock(GROUND, ground);
            int planted = 0;
            for (int i = 0; i < 400; i++) {
                helper.setBlock(GROUND, ground);
                helper.setBlock(GROUND.above(), Blocks.AIR);
                CloudControllers.dropNow(level, abs, rnd);
                if (!level.getBlockState(above).isAir() || !level.getBlockState(helper.absolutePos(GROUND)).is(ground)) {
                    planted++;
                }
            }
            if (planted < 40) {
                problems.add("spores on " + BuiltInRegistries.BLOCK.getKey(ground) + " planted only " + planted + " times in 400");
            }
        }
        helper.setBlock(GROUND, Blocks.STONE);
        helper.setBlock(GROUND.above(), Blocks.DIRT);
        CloudControllers.dropNow(level, abs, rnd);
        if (!helper.getBlockState(GROUND.above()).is(Blocks.DIRT)) {
            problems.add("a spore cloud planted into a block");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ the wand and the research
    @GameTest(template = "empty", batch = BATCH)
    public static void the_wand_lifts_a_cloud_for_100_aer_once_the_research_is_done(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h7cloud");
        BlockPos abs = helper.absolutePos(CLOUD);
        BlockState sporeState = THPlanarBlocks.CLOUDS.get(CloudKind.SPORE).get().defaultBlockState();
        helper.setBlock(CLOUD, sporeState);
        ItemStack wand = TestSupport.fullWand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), net.minecraft.core.Direction.UP, abs, false);
        // without the research: nothing happens
        PlayerInteractEvent.RightClickBlock early = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, abs, hit);
        CloudPickup.onWand(early);
        if (early.isCanceled() || !level.getBlockState(abs).equals(sporeState)) {
            problems.add("a wand lifted a cloud before the research");
        }
        TestSupport.grantResearch(player);
        if (!PlayerResearchAccess.of(player).hasCompleted(CloudPickup.ENTRY)) {
            problems.add("planar_clouds is not a research entry");
        }
        int before = WandVisHelper.getVis(wand, TTAspects.AER);
        PlayerInteractEvent.RightClickBlock event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, abs, hit);
        CloudPickup.onWand(event);
        int after = WandVisHelper.getVis(wand, TTAspects.AER);
        if (!event.isCanceled() || !level.getBlockState(abs).isAir()) {
            problems.add("the wand did not lift the cloud: " + level.getBlockState(abs));
        }
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, new AABB(abs).inflate(2));
        if (items.size() != 1 || !items.get(0).isInvulnerable() || !items.get(0).getItem().is(sporeState.getBlock().asItem())) {
            problems.add("lifted cloud item: " + items);
        }
        if (before - after < 10000 || before - after > 12000) {
            problems.add("the wand paid " + (before - after) + " centivis of Aer, want 10000 scaled by the cap (at most 12000)");
        }
        if (CloudControllers.at(level, abs) != null) {
            problems.add("a lifted cloud is still registered");
        }
        // a dry wand cannot
        items.forEach(ItemEntity::discard);
        helper.setBlock(CLOUD, sporeState);
        ItemStack dry = com.leclowndu93150.thaumaturge.content.wands.ItemWand.create(com.leclowndu93150.thaumaturge.registry.TTItems.WAND.get(),
                com.leclowndu93150.thaumaturge.registry.TTWandParts.CAP_IRON.get(), com.leclowndu93150.thaumaturge.registry.TTWandParts.STAFF_SILVERWOOD.get(), false);
        player.setItemInHand(InteractionHand.MAIN_HAND, dry);
        if (CloudPickup.pickUp(level, player, dry, abs, sporeState) || level.getBlockState(abs).isAir()) {
            problems.add("a wand without Aer lifted a cloud");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void picking_up_a_cloud_item_unlocks_the_research(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "h7cloudr");
        ResearchManager.complete(player, ThaumicHorizons.id("pocket_plane"));
        if (PlayerResearchAccess.of(player).hasCompleted(CloudPickup.ENTRY)) {
            problems.add("planar_clouds is complete before any cloud");
        }
        if (!CloudPickup.isCloud(new ItemStack(THPlanarBlocks.CLOUDS.get(CloudKind.ACID).get())) || CloudPickup.isCloud(new ItemStack(Blocks.STONE))) {
            problems.add("isCloud is wrong");
        }
        CloudPickup.grant(player);
        if (!PlayerResearchAccess.of(player).hasCompleted(CloudPickup.ENTRY)) {
            problems.add("a cloud item did not complete planar_clouds");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ idle controller
    @GameTest(template = "empty", batch = BATCH)
    public static void the_controller_runs_only_while_it_rains(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(CLOUD);
        helper.setBlock(GROUND, Blocks.DIRT);
        cloud(helper, CloudKind.MUNDANE);
        boolean rainBefore = level.getData(CloudControllers.RAIN.get());
        try {
            level.setData(CloudControllers.RAIN.get(), false);
            var c = CloudControllers.at(level, abs);
            if (c == null) {
                problems.add("no cloud registered");
            } else {
                if (CloudControllers.tickLevel(level) || c.down != -1) {
                    problems.add("the controller worked while the overworld was dry (down " + c.down + ")");
                }
                level.setData(CloudControllers.RAIN.get(), true);
                if (!CloudControllers.tickLevel(level) || c.down != 2) {
                    problems.add("the controller did not scan while it rained (down " + c.down + ")");
                }
            }
        } finally {
            level.setData(CloudControllers.RAIN.get(), rainBefore);
        }
        TestSupport.done(helper, problems);
    }
}
