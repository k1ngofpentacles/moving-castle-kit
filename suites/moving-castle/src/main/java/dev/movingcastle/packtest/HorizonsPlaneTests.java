package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.planar.RiftBlockEntity;
import dev.movingcastle.thaumichorizons.planar.plane.AspectTerms;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneCreation;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneData;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneMath;
import dev.movingcastle.thaumichorizons.planar.plane.PlanePlan;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneProfile;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneRecord;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneTransfer;
import dev.movingcastle.thaumichorizons.planar.plane.PlaneBlocks;
import dev.movingcastle.thaumichorizons.planar.plane.Terms;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import dev.movingcastle.thaumichorizons.world.PlaneBiomeSource;
import dev.movingcastle.thaumichorizons.world.PlaneChunkGenerator;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H7-2: the pocket plane. Pure-function tests of the generator on ProtoChunks (no dimension is loaded: the GameTest server has
 * only three), the record and its codec, the transfer targets, the dimension JSONs against the registries, and the pearl handler.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsPlaneTests {
    private static final String BATCH = "horizons_h7_2_plane";

    private HorizonsPlaneTests() {
    }

    private static Map<String, Double> terms(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        }
        return m;
    }

    /** The three preview recipes of docs/design/h7-previews (term amounts as the preview sheets list them). */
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

    private static PlaneRecord record(int id, long seed, PlaneProfile p, double scale) {
        int radius = PlaneMath.radius(p.total(), scale);
        return new PlaneRecord(id, "Test " + id, 0x336699, radius, seed, p, PlaneMath.effects(p), "minecraft:overworld", new BlockPos(5, 70, 9), List.of());
    }

    private static ChunkAccess blank(ServerLevel level, int cx, int cz) {
        return new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, LevelHeightAccessor.create(0, 256), level.registryAccess().registryOrThrow(Registries.BIOME), null);
    }

    /** Paints every chunk that can hold the plane; keyed by chunk position. */
    private static Map<Long, ChunkAccess> paintAll(ServerLevel level, PlanePlan plan) {
        Map<Long, ChunkAccess> out = new LinkedHashMap<>();
        int r = plan.radius / 16 + 1;
        int ccz = plan.cz / 16;
        for (int cx = -r; cx <= r; cx++) {
            for (int cz = ccz - r; cz <= ccz + r; cz++) {
                ChunkAccess c = blank(level, cx, cz);
                plan.paint(c);
                out.put(ChunkPos.asLong(cx, cz), c);
            }
        }
        return out;
    }

    private static BlockState at(Map<Long, ChunkAccess> chunks, int x, int y, int z) {
        ChunkAccess c = chunks.get(ChunkPos.asLong(x >> 4, z >> 4));
        return c == null ? Blocks.AIR.defaultBlockState() : c.getBlockState(new BlockPos(x, y, z));
    }

    private static long fingerprint(ChunkAccess c) {
        long h = 1125899906842597L;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 256; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    h = 31 * h + System.identityHashCode(c.getBlockState(mp.set(c.getPos().getMinBlockX() + x, y, c.getPos().getMinBlockZ() + z)).getBlock());
                }
            }
        }
        return h;
    }

    // ================================================================ golden vectors
    @GameTest(template = "empty", batch = BATCH)
    public static void radius_colour_noise_life_biome_are_the_originals(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // radius: max(32, 0.75 S) below 128, else 127
        if (PlaneMath.radius(40, 0.75) != 32 || PlaneMath.radius(64, 0.75) != 48 || PlaneMath.radius(100, 0.75) != 75 || PlaneMath.radius(171, 0.75) != 127
                || PlaneMath.radius(500, 0.75) != 127) {
            problems.add("radius formula off");
        }
        // colour: channels truncated per aspect and summed
        int colour = PlaneMath.colour(List.of(new int[] {0xFF0000, 10}, new int[] {0x0000FF, 30}), 40);
        if (colour != 0x3F00BF) {
            problems.add("colour " + Integer.toHexString(colour) + ", want 3f00bf");
        }
        PlaneProfile forge = forge();
        if (forge.total() != 64 || PlaneMath.noise(forge) != 50 || PlaneMath.life(forge) != 0 || !PlaneMath.biome(forge).equals("minecraft:desert")
                || PlaneMath.radius(forge.total(), 0.75) != 48 || PlaneMath.caveCount(48, PlaneMath.solidity(forge)) != 6) {
            problems.add("forge vector: total " + forge.total() + " noise " + PlaneMath.noise(forge) + " life " + PlaneMath.life(forge) + " biome " + PlaneMath.biome(forge)
                    + " caves " + PlaneMath.caveCount(48, PlaneMath.solidity(forge)));
        }
        PlaneProfile storm = storm();
        if (storm.total() != 112 || PlaneMath.life(storm) != 33 || PlaneMath.noise(storm) != 50 || !PlaneMath.biome(storm).equals("minecraft:taiga")
                || PlaneMath.radius(storm.total(), 0.75) != 84) {
            problems.add("storm vector: total " + storm.total() + " life " + PlaneMath.life(storm) + " biome " + PlaneMath.biome(storm));
        }
        PlaneProfile charnel = charnel();
        if (charnel.total() != 96 || PlaneMath.noise(charnel) != 56 || PlaneMath.life(charnel) != 1 || !PlaneMath.biome(charnel).equals("thaumaturge:eerie")
                || !PlaneMath.effects(charnel).equals(List.of("minecraft:strength")) || !PlaneMath.rings(charnel).equals(List.of("thaumaturge:stone_ancient", "thaumaturge:stone_ancient"))) {
            problems.add("charnel vector: noise " + PlaneMath.noise(charnel) + " life " + PlaneMath.life(charnel) + " biome " + PlaneMath.biome(charnel));
        }
        // the original's biome precedence: Taint beats Eldritch beats Magic
        if (!PlaneMath.biome(PlaneProfile.ofAmounts(terms(Terms.TAINT, 1, Terms.ELDRITCH, 9))).equals("thaumaturge:tainted_lands")
                || !PlaneMath.biome(PlaneProfile.ofAmounts(terms(Terms.MAGIC, 5, Terms.WATER, 5))).equals("thaumaturge:magical_forest")
                || !PlaneMath.biome(PlaneProfile.ofAmounts(terms(Terms.COLD, 5, Terms.WATER, 5))).equals("minecraft:snowy_plains")) {
            problems.add("biome precedence");
        }
        // effects: original order, duplicates kept (Motion and Travel both give Speed)
        List<String> eff = PlaneMath.effects(PlaneProfile.ofAmounts(terms(Terms.MOTION, 1, Terms.FLIGHT, 1, Terms.HEAL, 1, Terms.TRAVEL, 1, Terms.TOOL, 1, Terms.WEAPON, 1,
                Terms.ARMOR, 1)));
        if (!eff.equals(List.of("minecraft:speed", "minecraft:jump_boost", "minecraft:regeneration", "minecraft:speed", "minecraft:haste", "minecraft:strength",
                "minecraft:resistance"))) {
            problems.add("effects list " + eff);
        }
        // radius scale: ordinary host node totals 50 to 100 land at the original's usual sizes, a big one at the cap
        double s = dev.movingcastle.thaumichorizons.planar.plane.PlaneConfig.DEFAULT_SCALE;
        if (PlaneMath.radius(50, s) != 32 || PlaneMath.radius(75, s) != 48 || PlaneMath.radius(100, s) != 65 || PlaneMath.radius(225, s) != 127) {
            problems.add("default radius scale: " + PlaneMath.radius(50, s) + "/" + PlaneMath.radius(75, s) + "/" + PlaneMath.radius(100, s) + "/" + PlaneMath.radius(225, s));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void layer_stack_of_the_three_recipes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        expectLayers(problems, "forge", forge(), 48, List.of("minecraft:sand@128", "minecraft:stone@123", "minecraft:netherrack@119"));
        expectLayers(problems, "storm", storm(), 84, List.of("minecraft:dirt@128", "minecraft:stone@123"));
        // charnel: flesh at 128; the stack drops by Flesh's 24/96 of 72 = 18
        expectLayers(problems, "charnel", charnel(), 72, List.of("thaumaturge:flesh_block@128"));
        // nothing drawn: a bowl of Dust; Cold then Water: ice at 128, water below it
        expectLayers(problems, "dust", PlaneProfile.ofAmounts(terms(Terms.VOID, 10)), 32, List.of("thaumichorizons:dust@128"));
        expectLayers(problems, "cold-water", PlaneProfile.ofAmounts(terms(Terms.COLD, 20, Terms.WATER, 20)), 60,
                List.of("minecraft:packed_ice@128", "minecraft:water@" + (128 - PlaneMath.floor(0.5 * 60))));
        TestSupport.done(helper, problems);
    }

    private static void expectLayers(List<String> problems, String name, PlaneProfile p, int radius, List<String> want) {
        List<String> got = new ArrayList<>();
        for (PlaneMath.Layer l : PlaneMath.layers(p, radius, PlaneMath.biome(p))) {
            got.add(l.block() + "@" + l.level());
        }
        if (!got.equals(want)) {
            problems.add(name + " layers " + got + ", want " + want);
        }
    }

    // ================================================================ the weight table
    @GameTest(template = "empty", batch = BATCH)
    public static void weight_table_is_valid_and_feeds_the_formulas(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var aspects = level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY);
        Set<String> covered = new HashSet<>();
        for (Map.Entry<String, Map<String, Double>> e : AspectTerms.table().entrySet()) {
            // the table is keyed by aspect path; corpus is Forbidden Magic's (or the Horizons fallback pack's)
            if (!aspects.containsKey(ResourceLocation.fromNamespaceAndPath(e.getKey().equals("corpus") ? "forbiddenmagic" : "thaumaturge", e.getKey()))) {
                problems.add("table names an unknown host aspect " + e.getKey());
            }
            double sum = e.getValue().values().stream().mapToDouble(Double::doubleValue).sum();
            if (Math.abs(sum - 1.0) > 1e-9) {
                problems.add(e.getKey() + " weights sum to " + sum);
            }
            covered.addAll(e.getValue().keySet());
        }
        try {
            for (var f : Terms.class.getFields()) {
                String term = (String) f.get(null);
                if (!covered.contains(term)) {
                    problems.add("no host aspect carries the term " + term);
                }
            }
        } catch (IllegalAccessException ex) {
            problems.add(ex.toString());
        }
        // motus 100 = Motion 0.6 + Travel 0.4: noise 50 + 30 - 40 = 40, effects Speed twice
        PlaneProfile motus = AspectTerms.profile(Map.of("motus", 100));
        if (motus.total() != 100 || PlaneMath.noise(motus) != 40 || PlaneMath.effects(motus).size() != 2) {
            problems.add("motus profile: noise " + PlaneMath.noise(motus) + " effects " + PlaneMath.effects(motus));
        }
        // victus 100 = Life 0.65 + Heal 0.35: life 97.5 + 52.5 = 150 -> 100, and no Flesh layer (Flesh comes only from Forbidden Magic's corpus)
        PlaneProfile victus = AspectTerms.profile(Map.of("victus", 100));
        if (PlaneMath.life(victus) != 100 || PlaneMath.layers(victus, 50, PlaneMath.biome(victus)).stream().anyMatch(l -> l.block().equals("thaumaturge:flesh_block"))) {
            problems.add("victus profile");
        }
        // user 2026-11-24: no weight shares; bestia 100 = Beast 1.0 and mortuus 100 = Death 0.8 + Poison 0.2 make no Flesh layer,
        // Forbidden Magic's corpus 100 = Flesh 1.0 does
        for (String host : new String[] {"bestia", "mortuus"}) {
            PlaneProfile p = AspectTerms.profile(Map.of(host, 100));
            if (PlaneMath.layers(p, 50, PlaneMath.biome(p)).stream().anyMatch(l -> l.block().equals("thaumaturge:flesh_block"))) {
                problems.add(host + " profile: a Flesh layer without corpus");
            }
        }
        PlaneProfile corpus = AspectTerms.profile(Map.of("forbiddenmagic:corpus", 100));
        if (PlaneMath.layers(corpus, 50, PlaneMath.biome(corpus)).stream().noneMatch(l -> l.block().equals("thaumaturge:flesh_block"))) {
            problems.add("corpus profile: no Flesh layer");
        }
        // an aspect the table lacks counts toward the total only; the total never drops below 1
        PlaneProfile odd = AspectTerms.profile(Map.of("forbiddenmagic:ira", 30, "terra", 10));
        if (odd.total() != 40 || Math.abs(odd.f(Terms.EARTH) - 0.25) > 1e-9) {
            problems.add("unknown aspect handling: total " + odd.total() + " earth " + odd.f(Terms.EARTH));
        }
        if (AspectTerms.profile(Map.of()).total() != 1) {
            problems.add("empty profile total");
        }
        if (AspectTerms.table().size() < 36) {
            problems.add("the shipped table has only " + AspectTerms.table().size() + " host aspects");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ painting
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void paint_shell_pad_and_nothing_outside_the_radius(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        for (int id : new int[] {1, 3}) {
            PlaneProfile p = id == 1 ? forge() : charnel();
            PlaneRecord rec = record(id, 4242L + id, p, 0.75);
            PlanePlan plan = PlanePlan.of(rec);
            Map<Long, ChunkAccess> chunks = paintAll(level, plan);
            int cz = plan.cz;
            int r = plan.radius;
            BlockState boundary = PlaneBlocks.state("thaumichorizons:planar_boundary");
            // shell: along each axis from the centre exactly one boundary block, at radius R (the charnel plane has an Eldritch ring just inside it)
            int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] d : dirs) {
                int count = 0;
                int where = -1;
                for (int k = 0; k <= r + 3; k++) {
                    int x = d[0] * k;
                    int y = 128 + d[1] * k;
                    int z = cz + d[2] * k;
                    if (y < 0 || y > 255) {
                        continue;
                    }
                    if (at(chunks, x, y, z) == boundary) {
                        count++;
                        where = k;
                    }
                }
                if (count != 1 || where != r) {
                    problems.add("plane " + id + " axis " + java.util.Arrays.toString(d) + ": " + count + " boundary blocks, last at " + where + ", want 1 at " + r);
                }
            }
            // pad: 5x5 arcane stone at the plan's pad level (ref - cut at the centre, ref = the terrain surface at the centre + 1), two blocks of air above,
            // the exit vortex one above the pad's middle
            int padY = plan.padY;
            if (padY != plan.ref - plan.cut(0, 0) || plan.cut(0, 0) != 4 || padY < 100 || padY > 150) {
                problems.add("plane " + id + " pad level " + padY + " ref " + plan.ref + " cut " + plan.cut(0, 0));
            }
            BlockState arcane = PlaneBlocks.state("thaumaturge:stone_arcane");
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (at(chunks, dx, padY, cz + dz) != arcane) {
                        problems.add("plane " + id + " pad floor missing at " + dx + "," + dz);
                    }
                    boolean centre = dx == 0 && dz == 0;
                    BlockState a1 = at(chunks, dx, padY + 1, cz + dz);
                    if (centre ? !(a1.getBlock() instanceof dev.movingcastle.thaumichorizons.planar.RiftBlock) : !a1.isAir()) {
                        problems.add("plane " + id + " pad air/vortex wrong at " + dx + "," + dz + ": " + a1);
                    }
                    if (!at(chunks, dx, padY + 2, cz + dz).isAir()) {
                        problems.add("plane " + id + " pad ceiling not air at " + dx + "," + dz);
                    }
                }
            }
            // crater (Vessel geometry): inside the bowl nothing is solid above the floor top (ref - cut) up to ref + CLEAR; the floor is at most 4 below ref
            int cleared = 0;
            int bowl = 0;
            int lowest = 0;
            for (int dx = -19; dx <= 19; dx++) {
                for (int dz = -19; dz <= 19; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist < PlanePlan.CRATER_RADIUS - 0.5 && !plan.inBowl(dx, dz)) {
                        problems.add("plane " + id + ": a column inside the nominal radius is outside the bowl " + dx + "," + dz);
                    }
                    if (!plan.inBowl(dx, dz)) {
                        continue;
                    }
                    bowl++;
                    int cut = plan.cut(dx, dz);
                    lowest = Math.max(lowest, cut);
                    if (cut < 0 || cut > 4 || dist > PlanePlan.CRATER_RADIUS * 1.12 + 0.01) {
                        problems.add("plane " + id + " crater column out of bounds " + dx + "," + dz + " cut " + cut);
                    }
                    for (int y = plan.ref - cut + 1; y <= plan.ref + PlanePlan.CLEAR; y++) {
                        BlockState s = at(chunks, dx, y, cz + dz);
                        boolean vortex = dx == 0 && dz == 0 && y == padY + 1;
                        if (!s.isAir() && !vortex) {
                            problems.add("plane " + id + " crater not open at " + dx + "," + y + "," + dz + ": " + s);
                            dz = 99;
                            dx = 99;
                            break;
                        }
                        cleared++;
                    }
                }
            }
            if (plan.cut(0, 0) != 4 || bowl < 500 || lowest != 4 || cleared < 3000) {
                problems.add("plane " + id + " crater shape: centre cut " + plan.cut(0, 0) + " bowl columns " + bowl + " deepest " + lowest);
            }
            ChunkAccess exitChunk = chunks.get(ChunkPos.asLong(0, cz >> 4));
            if (exitChunk.getBlockEntity(plan.exitPos()) == null) {
                problems.add("plane " + id + ": the exit vortex has no block entity");
            }
            // nothing outside the sphere (shell included at R + 0.5)
            int outside = 0;
            int solid = 0;
            for (ChunkAccess c : chunks.values()) {
                BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
                for (int y = 0; y < 256; y++) {
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int x = c.getPos().getMinBlockX() + lx;
                            int z = c.getPos().getMinBlockZ() + lz;
                            if (c.getBlockState(mp.set(x, y, z)).isAir()) {
                                continue;
                            }
                            solid++;
                            double d = Math.sqrt((double) x * x + (double) (y - 128) * (y - 128) + (double) (z - cz) * (z - cz));
                            if (d > r + 0.51) {
                                outside++;
                            }
                        }
                    }
                }
            }
            if (outside != 0 || solid < 1000) {
                problems.add("plane " + id + ": " + outside + " blocks outside the radius, " + solid + " blocks in all");
            }
            // a chunk far from any plane stays empty
            ChunkAccess far = blank(level, 40, 40);
            plan.paint(far);
            if (fingerprint(far) != fingerprint(blank(level, 40, 40))) {
                problems.add("a far chunk was painted");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 400)
    public static void paint_is_deterministic_by_seed_and_independent_of_order(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        PlaneProfile p = PlaneProfile.ofAmounts(terms(Terms.EARTH, 20, Terms.WATER, 8, Terms.METAL, 10, Terms.ENTROPY, 8, Terms.PLANT, 10, Terms.CRYSTAL, 6, Terms.MIND, 4));
        PlaneRecord a = record(2, 111L, p, 0.75);
        PlaneRecord b = record(2, 222L, p, 0.75);
        int cz = PlaneRecord.zCentre(2) / 16;
        long[] first = new long[9];
        long[] other = new long[9];
        boolean differs = false;
        for (int i = 0; i < 9; i++) {
            int cx = i % 3 - 1;
            int z = cz + i / 3 - 1;
            ChunkAccess c1 = blank(level, cx, z);
            PlanePlan.of(a).paint(c1);
            first[i] = fingerprint(c1);
        }
        // the same chunks again in reverse order, from a fresh plan of an equal record: identical
        for (int i = 8; i >= 0; i--) {
            int cx = i % 3 - 1;
            int z = cz + i / 3 - 1;
            ChunkAccess c2 = blank(level, cx, z);
            PlanePlan.build(record(2, 111L, p, 0.75)).paint(c2);
            if (fingerprint(c2) != first[i]) {
                problems.add("chunk " + i + " differs between two paints of the same record");
            }
            ChunkAccess c3 = blank(level, cx, z);
            PlanePlan.of(b).paint(c3);
            other[i] = fingerprint(c3);
            differs |= other[i] != first[i];
        }
        if (!differs) {
            problems.add("a different seed painted the same nine chunks");
        }
        if (!PlanePlan.of(a).spawns().equals(PlanePlan.build(record(2, 111L, p, 0.75)).spawns())) {
            problems.add("creature points are not deterministic");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void creature_points_are_capped_and_inside_the_plane(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneProfile lively = PlaneProfile.ofAmounts(terms(Terms.LIFE, 30, Terms.BEAST, 30, Terms.EARTH, 30, Terms.SLIME, 10, Terms.TAINT, 10, Terms.METAL, 10));
        PlaneRecord rec = record(1, 77L, lively, 0.75);
        PlanePlan plan = PlanePlan.of(rec);
        List<PlanePlan.Spawn> spawns = plan.spawns();
        if (spawns.size() != PlaneMath.MAX_CREATURES) {
            problems.add("a lively plane has " + spawns.size() + " creature points, want the cap " + PlaneMath.MAX_CREATURES);
        }
        Set<String> kinds = new HashSet<>();
        for (PlanePlan.Spawn s : spawns) {
            kinds.add(s.kind());
            double d = Math.sqrt((double) s.x() * s.x() + (double) (s.z() - plan.cz) * (s.z() - plan.cz));
            if (d > plan.radius) {
                problems.add("a creature point outside the circle: " + s);
            }
            if (s.y() < 2 || s.y() > 200) {
                problems.add("a creature point at an odd height: " + s);
            }
        }
        if (kinds.size() < 3) {
            problems.add("creature kinds look too few: " + kinds);
        }
        // an Order-only plane has no life: no points at all
        if (!PlanePlan.of(record(1, 77L, PlaneProfile.ofAmounts(terms(Terms.ORDER, 40)), 0.75)).spawns().isEmpty()) {
            problems.add("an Order plane has creature points");
        }
        // columns taken in a scattered order, so the first hundred are not all on one edge
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        for (PlanePlan.Spawn s : spawns) {
            minX = Math.min(minX, s.x());
            maxX = Math.max(maxX, s.x());
        }
        if (maxX - minX < plan.radius) {
            problems.add("creature points are clustered: x from " + minX + " to " + maxX);
        }
        // the kinds that have an entity type resolve (Meat and Mercurial Slime wait for H7-3)
        for (String k : kinds) {
            if (PlaneChunkGenerator.entityType(k) == null && !k.equals("mercurial_slime") && !k.equals("meat_slime")) {
                problems.add("no entity type for " + k);
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void every_block_the_generator_can_place_exists(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Map<String, Double> all = new LinkedHashMap<>();
        try {
            for (var f : Terms.class.getFields()) {
                all.put((String) f.get(null), 5.0);
            }
        } catch (IllegalAccessException ex) {
            problems.add(ex.toString());
        }
        PlaneProfile everything = PlaneProfile.ofAmounts(all);
        PlanePlan plan = PlanePlan.of(record(1, 5L, everything, 0.75));
        Set<String> ids = new HashSet<>();
        plan.pockets.forEach(p -> ids.add(p.block()));
        plan.layers.forEach(l -> ids.add(l.block()));
        ids.addAll(plan.rings);
        for (String term : new String[] {Terms.COLD, Terms.CLOTH, Terms.FLESH, Terms.TAINT, Terms.FIRE, Terms.ARMOR, Terms.EARTH, Terms.WATER}) {
            PlaneMath.layers(PlaneProfile.ofAmounts(terms(term, 10)), 50, "minecraft:desert").forEach(l -> ids.add(l.block()));
        }
        ids.addAll(List.of("thaumaturge:crystal_terra", "thaumaturge:crystal_aer", "thaumaturge:crystal_aqua", "thaumaturge:crystal_ignis", "thaumaturge:crystal_ordo",
                "thaumaturge:crystal_perditio", "thaumaturge:pedestal_arcane", "thaumaturge:stone_eldritch_pillar", "thaumaturge:taint_fibre", "thaumaturge:stone_arcane",
                "thaumichorizons:planar_boundary", "thaumichorizons:planar_vortex_creative", "thaumichorizons:brain", "thaumichorizons:dust", "minecraft:minecraft_none_check"));
        ids.remove("minecraft:minecraft_none_check");
        for (String id : ids) {
            if (!PlaneBlocks.exists(id)) {
                problems.add("the generator can place an unregistered block: " + id);
            }
        }
        if (plan.pockets.size() < 1000) {
            problems.add("an every-aspect plane has only " + plan.pockets.size() + " pockets");
        }
        // the six Infused Stones are in the pocket materials
        for (String p : THPlanar.PRIMAL_STONES) {
            if (!ids.contains("thaumichorizons:infused_stone_" + p)) {
                problems.add("no pocket uses the Infused Stone of " + p);
            }
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ record, transfer, dimension, pearl
    @GameTest(template = "empty", batch = BATCH)
    public static void record_codec_and_saved_data_round_trip(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        PlaneRecord rec = record(2, -9876543210L, charnel(), 0.75).withPortal(1, new PlaneRecord.Portal("minecraft:the_nether", new BlockPos(-4, 80, 12)));
        var enc = PlaneRecord.CODEC.encodeStart(NbtOps.INSTANCE, rec);
        PlaneRecord back = enc.result().flatMap(t -> PlaneRecord.CODEC.parse(NbtOps.INSTANCE, t).result()).orElse(null);
        if (!rec.equals(back)) {
            problems.add("record codec round trip: " + back);
        }
        if (rec.portals().size() != PlaneRecord.SLOTS || !rec.portals().get(0).free() || rec.portals().get(1).free() || !rec.portals().get(3).free()) {
            problems.add("portal slots wrong: " + rec.portals());
        }
        if (!rec.centre().equals(new BlockPos(0, 128, 256)) || PlaneRecord.idAtZ(256) != 2 || PlaneRecord.idAtZ(0) != 1 || PlaneRecord.idAtZ(-127) != 1
                || PlaneRecord.idAtZ(129) != 2 || PlaneRecord.idAtZ(256 + 127) != 2 || PlaneRecord.idAtZ(256 * 3 + 127) != 4 || PlaneRecord.idAtZ(256 * 3 + 129) != 5) {
            problems.add("plane cells: centre " + rec.centre() + ", ids " + PlaneRecord.idAtZ(0) + "/" + PlaneRecord.idAtZ(256) + "/" + PlaneRecord.idAtZ(129));
        }
        // a record whose name changes keeps the same generator key; a changed seed does not
        if (!rec.genKey().equals(new PlaneRecord(2, "Other", 1, rec.radius(), rec.seed(), rec.profile(), List.of(), "x", BlockPos.ZERO, List.of()).genKey())
                || rec.genKey().equals(record(2, 1L, charnel(), 0.75).genKey())) {
            problems.add("generator key");
        }
        // saved data: write and read back through the real SavedData code
        PlaneData data = new PlaneData();
        data.put(record(1, 1L, forge(), 0.75));
        data.put(rec);
        CompoundTag tag = data.save(new CompoundTag(), level.registryAccess());
        PlaneData loaded = PlaneData.load(tag, level.registryAccess());
        if (loaded.count() != 2 || !rec.equals(loaded.get(2)) || loaded.nextId() != 3 || loaded.get(1) == null || loaded.get(3) != null) {
            problems.add("saved data round trip: " + loaded.count());
        }
        // a rift remembers its plane
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlock(pos, THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        rift.setPlaneId(7);
        rift.setCreatedDimension(true);
        CompoundTag riftTag = rift.saveWithoutMetadata(level.registryAccess());
        RiftBlockEntity copy = new RiftBlockEntity(pos, level.getBlockState(pos));
        copy.loadWithComponents(riftTag, level.registryAccess());
        if (copy.planeId() != 7 || !copy.createdDimension()) {
            problems.add("the rift lost its plane id on save/load");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void transfer_targets_and_safe_exit(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        PlaneRecord rec = record(2, 1L, forge(), 0.75);
        Vec3 arrival = PlaneTransfer.arrival(rec);
        BlockPos exitAt = PlanePlan.of(rec).exitPos();
        if (arrival.x != 1.5 || arrival.y != exitAt.getY() || arrival.z != 256.5 || exitAt.getX() != 0 || exitAt.getZ() != 256) {
            problems.add("arrival " + arrival);
        }
        // the arrival cell is on the pad, beside the vortex (x 1), never inside it
        if (Math.abs(arrival.x - 0.5) < 0.9) {
            problems.add("arrival is inside the vortex cell");
        }
        PlaneTransfer.Exit home = PlaneTransfer.exitTarget(rec, true);
        if (home.respawn() || !home.dim().location().toString().equals("minecraft:overworld") || !home.pos().equals(new Vec3(5.5, 70, 9.5))) {
            problems.add("exit to the origin: " + home);
        }
        PlaneTransfer.Exit gone = PlaneTransfer.exitTarget(rec, false);
        if (!gone.respawn() || gone.dim() != null) {
            problems.add("exit with the origin gone must fall back to the respawn point: " + gone);
        }
        if (PlaneTransfer.COOLDOWN != 200) {
            problems.add("cooldown");
        }
        // creation consumes the pearl whole and the record keeps the rift's place
        PlaneRecord made = PlaneCreation.build(3, "A Plane", 5L, Map.of("motus", 30, "terra", 30), List.of(new int[] {0xFF0000, 30}, new int[] {0x00FF00, 30}), 0.75,
                "minecraft:overworld", new BlockPos(1, 2, 3));
        if (made.id() != 3 || made.radius() != 45 || made.effects().size() != 2 || !made.returnPos().equals(new BlockPos(1, 2, 3)) || made.colour() != 0x7F7F00) {
            problems.add("built record: radius " + made.radius() + " effects " + made.effects() + " colour " + Integer.toHexString(made.colour()));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void dimension_jsons_parse_against_the_registries(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("thaumichorizons", "pocket_plane");
        var types = level.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE);
        var type = types.get(id);
        if (type == null) {
            problems.add("dimension type missing");
        } else if (type.hasSkyLight() || type.minY() != 0 || type.height() != 256 || type.ambientLight() != 0.3F
                || !type.effectsLocation().equals(id)) {
            problems.add("dimension type values: sky " + type.hasSkyLight() + " minY " + type.minY() + " height " + type.height() + " ambient " + type.ambientLight());
        }
        // the test server's dimension registry holds only its three; the stem JSON is parsed with the real codec and registries instead
        LevelStem stem = null;
        try (var in = dev.movingcastle.thaumichorizons.planar.plane.AspectTerms.class.getResourceAsStream("/data/thaumichorizons/dimension/pocket_plane.json")) {
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in)).getAsJsonObject();
            var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, level.registryAccess());
            stem = LevelStem.CODEC.parse(ops, json).getOrThrow(msg -> new IllegalStateException("dimension JSON: " + msg));
        } catch (Exception ex) {
            problems.add("level stem: " + ex);
        }
        if (stem == null) {
            problems.add("level stem missing");
        } else if (!(stem.generator() instanceof PlaneChunkGenerator gen)) {
            problems.add("the stem's generator is " + stem.generator());
        } else {
            PlaneBiomeSource source = (PlaneBiomeSource) gen.getBiomeSource();
            for (String b : new String[] {"minecraft:the_void", "minecraft:plains", "minecraft:savanna", "minecraft:jungle", "minecraft:desert", "minecraft:taiga",
                    "minecraft:snowy_plains", "thaumaturge:tainted_lands", "thaumaturge:eerie", "thaumaturge:magical_forest"}) {
                if (!source.hasBiome(b)) {
                    problems.add("the palette lacks " + b);
                }
            }
            if (gen.getMinY() != 0 || gen.getGenDepth() != 256) {
                problems.add("generator height");
            }
        }
        if (!BuiltInRegistries.CHUNK_GENERATOR.containsKey(id)) {
            problems.add("generator codec not registered");
        }
        ResourceKey<net.minecraft.world.level.Level> key = RiftBlockEntity.POCKET;
        if (!key.location().equals(id)) {
            problems.add("the rift's POCKET key differs from the dimension id");
        }
        // our blocks and items exist, the infused stones drop crystals of their primal (loot table parses with the registry data)
        for (String p : THPlanar.PRIMAL_STONES) {
            ResourceLocation block = ResourceLocation.fromNamespaceAndPath("thaumichorizons", "infused_stone_" + p);
            if (!BuiltInRegistries.BLOCK.containsKey(block) || !BuiltInRegistries.ITEM.containsKey(block)) {
                problems.add("missing infused stone " + p);
            }
            var table = level.getServer().reloadableRegistries().getKeys(Registries.LOOT_TABLE);
            if (!table.contains(ResourceLocation.fromNamespaceAndPath("thaumichorizons", "blocks/infused_stone_" + p))) {
                problems.add("no loot table for infused stone " + p);
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void qa_presets_make_ordinary_planes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String name : new String[] {"forge", "storm", "charnel"}) {
            Map<String, Integer> host = dev.movingcastle.thaumichorizons.planar.plane.PlaneCommands.preset(name);
            if (host == null) {
                problems.add("no preset " + name);
                continue;
            }
            PlaneRecord rec = PlaneCreation.build(1, "QA " + name, 1L, host, List.of(new int[] {0x8040C0, 100}), 0.65, "minecraft:overworld", BlockPos.ZERO);
            if (rec.radius() < 32 || rec.radius() > 127 || rec.profile().total() < 50) {
                problems.add(name + " preset: radius " + rec.radius() + " total " + rec.profile().total());
            }
            if (PlanePlan.of(rec).layers.isEmpty()) {
                problems.add(name + " has no layers");
            }
        }
        // the charnel preset is an eerie flesh plane, the storm one has life
        PlaneRecord charnel = PlaneCreation.build(1, "c", 1L, dev.movingcastle.thaumichorizons.planar.plane.PlaneCommands.preset("charnel"), List.of(), 0.65, "x", BlockPos.ZERO);
        if (!PlanePlan.of(charnel).biome.equals("thaumaturge:eerie") || PlanePlan.of(charnel).layers.stream().noneMatch(l -> l.block().equals("thaumaturge:flesh_block"))) {
            problems.add("charnel preset: " + PlanePlan.of(charnel).biome);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void flesh_mounds_clumps_mycelium_and_halo(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        // the mound plan scales with the Flesh fraction and keeps out of the crater
        PlaneProfile heavy = charnel();
        PlaneProfile light = PlaneProfile.ofAmounts(terms(Terms.FLESH, 6, Terms.DEATH, 16, Terms.HUNGER, 12, Terms.SENSES, 12, Terms.WEAPON, 10, Terms.BEAST, 8, Terms.ELDRITCH, 8,
                Terms.ENTROPY, 6, Terms.EARTH, 18));
        PlanePlan plan = PlanePlan.of(record(3, 99L, heavy, 0.75));
        PlanePlan lightPlan = PlanePlan.of(record(3, 99L, light, 0.75));
        if (plan.mounds.size() < 5 || plan.mounds.size() <= lightPlan.mounds.size()) {
            problems.add("mound counts do not scale with Flesh: " + plan.mounds.size() + " vs " + lightPlan.mounds.size());
        }
        if (!PlanePlan.of(record(3, 99L, PlaneProfile.ofAmounts(terms(Terms.EARTH, 30)), 0.75)).mounds.isEmpty()) {
            problems.add("a plane with no Flesh has mounds");
        }
        for (PlanePlan.Mound m : plan.mounds) {
            double d = Math.sqrt((double) m.cx() * m.cx() + (double) (m.cz() - plan.cz) * (m.cz() - plan.cz));
            if (d < PlanePlan.CRATER_RADIUS * 1.12 + PlanePlan.MOUND_OUT + m.r() || m.r() < 3 || m.r() > 6 || m.h() < 2 || m.h() > 5) {
                problems.add("a mound is inside the crater or out of size: " + m);
            }
        }
        if (!plan.mounds.equals(PlanePlan.build(record(3, 99L, heavy, 0.75)).mounds)) {
            problems.add("mounds are not deterministic");
        }
        Map<Long, ChunkAccess> chunks = paintAll(level, plan);
        BlockState brain = PlaneBlocks.state("thaumichorizons:brain");
        BlockState flesh = PlaneBlocks.state("thaumaturge:flesh_block");
        BlockState mycelium = Blocks.MYCELIUM.defaultBlockState();
        int moundBrain = 0;
        int clumpBrain = 0;
        int midBrain = 0;
        int midTop = 0;
        double craterReach = PlanePlan.CRATER_RADIUS * 1.12 + PlanePlan.MOUND_OUT;
        for (ChunkAccess c : chunks.values()) {
            for (int y = 1; y < 255; y++) {
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int x = c.getPos().getMinBlockX() + lx;
                        int z = c.getPos().getMinBlockZ() + lz;
                        if (c.getBlockState(new BlockPos(x, y, z)) != brain) {
                            continue;
                        }
                        PlanePlan.Mound inMound = null;
                        for (PlanePlan.Mound m : plan.mounds) {
                            if (plan.domeTop(m, x, z) != Integer.MIN_VALUE) {
                                inMound = m;
                            }
                        }
                        PlanePlan.Mound inMid = null;
                        for (PlanePlan.Mound m : plan.midMounds) {
                            if (plan.domeTop(m, x, z) != Integer.MIN_VALUE) {
                                inMid = m;
                            }
                        }
                        if (inMound == null && inMid != null) {
                            // middle stage: wrapped in flesh round the sides and base, the top bare to the air
                            midBrain++;
                            midTop += at(chunks, x, y + 1, z).isAir() ? 1 : 0;
                            int[][] nb4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                            for (int[] d : nb4) {
                                BlockState n = at(chunks, x + d[0], y, z + d[1]);
                                if (n != brain && n != flesh) {
                                    problems.add("middle-stage brain unwrapped at " + x + "," + y + "," + z + " to " + n);
                                    break;
                                }
                            }
                            BlockState under = at(chunks, x, y - 1, z);
                            if (under != brain && under != flesh) {
                                problems.add("middle-stage brain with no flesh base at " + x + "," + y + "," + z + ": " + under);
                            }
                            continue;
                        }
                        if (inMound != null) {
                            moundBrain++;
                            int[][] nb = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                            for (int[] d : nb) {
                                BlockState n = at(chunks, x + d[0], y + d[1], z + d[2]);
                                if (n != brain && n != flesh) {
                                    problems.add("brain core exposed at " + x + "," + y + "," + z + " to " + n);
                                    break;
                                }
                            }
                        } else {
                            clumpBrain++;
                            double dc = Math.sqrt((double) x * x + (double) (z - plan.cz) * (z - plan.cz));
                            BlockState below = at(chunks, x, y - 1, z);
                            if (dc <= craterReach || plan.inHalo(x, z) || (below != mycelium && below != brain)) {
                                problems.add("a brain clump off the mycelium at " + x + "," + y + "," + z + " (below " + below + ", crater distance " + dc + ")");
                            }
                            // young clusters are bare brain: no flesh touches them
                            int[][] nb6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                            for (int[] d : nb6) {
                                if (at(chunks, x + d[0], y + d[1], z + d[2]) == flesh) {
                                    problems.add("flesh touches a young brain cluster at " + x + "," + y + "," + z);
                                    break;
                                }
                            }
                        }
                        if (problems.size() > 8) {
                            TestSupport.done(helper, problems);
                            return;
                        }
                    }
                }
            }
        }
        if (plan.midMounds.size() < 2 || moundBrain < 20 || clumpBrain < 4 || midBrain < 4 || midTop < 2) {
            problems.add("too few brain blocks: mounds " + moundBrain + ", clumps " + clumpBrain + ", middle " + midBrain + " (" + midTop + " bare on top), middle stage plans " + plan.midMounds.size());
        }
        // the Flesh layer's surface: mycelium outside halos, flesh inside them (a few columns differ: clump skirts, caves, pockets)
        int fl = -1;
        for (int i = 0; i < plan.layers.size(); i++) {
            if (plan.layers.get(i).block().equals("thaumaturge:flesh_block")) {
                fl = i;
            }
        }
        int total = 0;
        int right = 0;
        int haloCols = 0;
        int rightHalo = 0;
        Map<String, Integer> misses = new LinkedHashMap<>();
        int myceliumCols = 0;
        Set<Long> featureColumns = new HashSet<>();
        for (var c : plan.features().allCells()) {
            featureColumns.add(((long) c.x() << 32) ^ (c.z() & 0xFFFFFFFFL));
        }
        for (int x = -plan.radius; x <= plan.radius; x++) {
            for (int z = plan.cz - plan.radius; z <= plan.cz + plan.radius; z++) {
                PlanePlan.Column col = plan.column(x, z);
                if (col == null || col.surfaceLayer() != fl || (double) x * x + (double) (z - plan.cz) * (z - plan.cz) <= (craterReach + 1) * (craterReach + 1)
                        || (double) x * x + (double) (z - plan.cz) * (z - plan.cz) >= (plan.radius - 5.0) * (plan.radius - 5.0)) {
                    continue;
                }
                boolean halo = plan.inHalo(x, z);
                boolean cave = false;
                for (PlanePlan.Cave cv : plan.caves) {
                    cave |= x >= cv.x0() - 1 && x <= cv.x0() + cv.xs() && z >= cv.z0() - 1 && z <= cv.z0() + cv.zs();
                }
                if (cave || featureColumns.contains(((long) x << 32) ^ (z & 0xFFFFFFFFL)) || plan.features().ravineAt(x, z) != null) {
                    continue; // H7-3a feature blocks (bones, dust drifts, eyes, ravines) stand on some of these columns
                }
                BlockState b = at(chunks, x, col.surface(), z);
                total++;
                haloCols += halo ? 1 : 0;
                myceliumCols += halo ? 0 : 1;
                if (b == (halo ? flesh : mycelium)) {
                    right++;
                    rightHalo += halo ? 1 : 0;
                } else {
                    misses.merge((halo ? "halo:" : "myc:") + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath(), 1, Integer::sum);
                }
            }
        }
        if (total < 1000 || haloCols < 50 || myceliumCols < 500 || right < total * 0.93 || rightHalo < haloCols * 0.85) {
            problems.add("flesh layer surface: " + right + " of " + total + " columns right (halo " + haloCols + ", mycelium " + myceliumCols + ") misses " + misses);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void pearl_handler_claims_only_the_pearl_and_waits_for_the_dimension(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        PlaneCreation handler = PlaneCreation.INSTANCE;
        if (!handler.claims(new ItemStack(TTItems.PRIMORDIAL_PEARL.get())) || handler.claims(new ItemStack(Items.ENDER_PEARL)) || handler.claims(new ItemStack(Items.DIRT))) {
            problems.add("the handler must claim the primordial pearl and nothing else");
        }
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlock(pos, THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        ItemEntity pearl = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, new ItemStack(TTItems.PRIMORDIAL_PEARL.get()));
        level.addFreshEntity(pearl);
        int before = PlaneData.get(level.getServer()).count();
        // the test server has no pocket dimension: the pearl is kept and nothing is made
        if (level.getServer().getLevel(RiftBlockEntity.POCKET) == null) {
            handler.handle(level, rift, pearl);
            if (!pearl.isAlive() || PlaneData.get(level.getServer()).count() != before || rift.createdDimension()) {
                problems.add("without the pocket dimension the pearl must be kept and no plane made");
            }
        }
        pearl.discard();
        TestSupport.done(helper, problems);
    }

    /**
     * Pearl path, first half: with the pocket dimension loaded the handler sets createdDimension and a plane id. The GameTest server has no pocket
     * dimension (the handler returns early, see the test above), so this half only runs where it exists.
     */
    @GameTest(template = "empty", batch = BATCH)
    public static void pearl_in_a_creative_rift_sets_the_plane_or_waits_for_the_pocket(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(pos, THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        ItemEntity pearl = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, new ItemStack(TTItems.PRIMORDIAL_PEARL.get()));
        level.addFreshEntity(pearl);
        if (!PlaneCreation.INSTANCE.claims(pearl.getItem())) {
            problems.add("the pearl handler does not claim a Primordial Pearl");
        }
        PlaneCreation.INSTANCE.handle(level, rift, pearl);
        if (level.getServer().getLevel(RiftBlockEntity.POCKET) != null) {
            if (!rift.createdDimension() || rift.planeId() <= 0 || !pearl.isRemoved()) {
                problems.add("pearl handler: createdDimension " + rift.createdDimension() + ", planeId " + rift.planeId() + ", pearl removed " + pearl.isRemoved());
            }
        } else if (rift.createdDimension() || rift.planeId() > 0 || pearl.isRemoved()) {
            // the GameTest server has no pocket level: the guard must leave the rift and the pearl untouched
            problems.add("no pocket level, yet the handler acted: createdDimension " + rift.createdDimension() + ", planeId " + rift.planeId());
        }
        pearl.discard();
        TestSupport.done(helper, problems);
    }

    /** A FakePlayer added to the level's player list (the mock player joins and trips the book sync payload); removed by the caller. */
    private static net.minecraft.server.level.ServerPlayer riftPlayer(ServerLevel level) {
        net.neoforged.neoforge.common.util.FakePlayer p = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("rift-touch".getBytes()), "rift_touch"));
        level.addNewPlayer(p);
        return p;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void touch_choice_is_enter_leave_cooldown_or_none(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (PlaneTransfer.choose(false, 0, false) != PlaneTransfer.Action.ENTER || PlaneTransfer.choose(false, 0, true) != PlaneTransfer.Action.LEAVE
                || PlaneTransfer.choose(false, 5, false) != PlaneTransfer.Action.COOLDOWN || PlaneTransfer.choose(false, 5, true) != PlaneTransfer.Action.COOLDOWN
                || PlaneTransfer.choose(true, 0, false) != PlaneTransfer.Action.NONE || PlaneTransfer.choose(true, 5, true) != PlaneTransfer.Action.NONE) {
            problems.add("choose() table is wrong");
        }
        TestSupport.done(helper, problems);
    }

    /** touch() on a player standing in the rift: enter is chosen (no pocket here, so enter's visible effect is the 200 cooldown), cooldown is topped up to 10. */
    @GameTest(template = "empty", batch = BATCH)
    public static void touch_enters_for_a_free_player_and_only_tops_up_a_cooldown(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(pos, THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState(), 3);
        net.minecraft.server.level.ServerPlayer player = riftPlayer(level);
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        player.setPortalCooldown(0);
        PlaneTransfer.touch(level, pos, false, 1);
        if (player.getPortalCooldown() != PlaneTransfer.COOLDOWN) {
            problems.add("free player: cooldown " + player.getPortalCooldown() + ", want " + PlaneTransfer.COOLDOWN + " (enter chosen)");
        }
        player.setPortalCooldown(50);
        PlaneTransfer.touch(level, pos, false, 1);
        if (player.getPortalCooldown() != 10) {
            problems.add("player on cooldown: cooldown " + player.getPortalCooldown() + ", want 10 (topped up, enter not chosen)");
        }
        level.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        TestSupport.done(helper, problems);
    }

    /** A stable (creative) rift with no plane never reaches touch: a free player inside keeps cooldown 0; with a plane id and the flag it is touched. */
    @GameTest(template = "empty", batch = BATCH)
    public static void stable_rift_without_a_plane_never_touches(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(pos, THPlanar.PLANAR_VORTEX_CREATIVE.get().defaultBlockState(), 3);
        RiftBlockEntity rift = (RiftBlockEntity) level.getBlockEntity(pos);
        rift.setCount(dev.movingcastle.thaumichorizons.planar.PlanarMath.GROWN);
        net.minecraft.server.level.ServerPlayer player = riftPlayer(level);
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        player.setPortalCooldown(0);
        rift.tick(level, pos, 1L, true);
        if (player.getPortalCooldown() != 0) {
            problems.add("rift without a plane touched the player (cooldown " + player.getPortalCooldown() + ")");
        }
        rift.setCreatedDimension(true);
        rift.setPlaneId(1);
        rift.tick(level, pos, 1L, true);
        if (player.getPortalCooldown() != PlaneTransfer.COOLDOWN) {
            problems.add("rift with a plane did not touch the player (cooldown " + player.getPortalCooldown() + ")");
        }
        level.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        TestSupport.done(helper, problems);
    }
}
