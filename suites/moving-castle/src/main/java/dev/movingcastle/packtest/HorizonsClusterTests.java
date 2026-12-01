package dev.movingcastle.packtest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.ThaumicHorizons;
import dev.movingcastle.thaumichorizons.registry.THPlanarBlocks;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The Balanced Crystal Cluster (TC4 mixed cluster): block, item, tags, drops, light, the host-style infusion and the crystal wand's recipe tag. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsClusterTests {
    private static final String BATCH = "horizons_h7_cluster";
    private static final String BASE = "/data/" + ThaumicHorizons.MODID + "/";
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(ThaumicHorizons.MODID, "balanced_crystal_cluster");

    @GameTest(template = "empty", batch = BATCH)
    public static void balanced_cluster_block_item_tags_light_and_drops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Block block = THPlanarBlocks.BALANCED_CRYSTAL_CLUSTER.get();
        BlockState state = block.defaultBlockState();
        if (state.getLightEmission() != 7) {
            problems.add("light " + state.getLightEmission());
        }
        if (!block.asItem().builtInRegistryHolder().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath("c", "balanced_crystal_clusters")))) {
            problems.add("the item is not in c:balanced_crystal_clusters");
        }
        if (!state.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "balanced_crystal_clusters")))) {
            problems.add("the block is not in c:balanced_crystal_clusters");
        }
        // a negative case: a host cluster is not in the tag
        if (net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "crystal_aer")).builtInRegistryHolder().is(
                net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "balanced_crystal_clusters")))) {
            problems.add("a primal cluster is in the balanced tag");
        }
        // breaking it drops one essentia crystal of each primal
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        List<ItemStack> drops = Block.getDrops(state, level, pos, null);
        Set<String> seen = new HashSet<>();
        for (ItemStack s : drops) {
            AspectInstance a = s.get(TTDataComponents.CRYSTAL_ASPECT.get());
            if (!s.is(TTItems.ESSENTIA_CRYSTAL.get()) || a == null || s.getCount() != 1) {
                problems.add("odd drop " + s);
            } else {
                seen.add(a.aspect().getRegisteredName());
            }
        }
        Set<String> want = Set.of("thaumaturge:aer", "thaumaturge:terra", "thaumaturge:ignis", "thaumaturge:aqua", "thaumaturge:ordo", "thaumaturge:perditio");
        if (drops.size() != 6 || !seen.equals(want)) {
            problems.add("drops " + drops.size() + " " + seen);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void balanced_cluster_infusion_recipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        if (level.getServer().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(ThaumicHorizons.MODID, "infusion/balanced_crystal_cluster")).isEmpty()) {
            problems.add("the infusion recipe did not load");
        }
        JsonObject r = read(BASE + "recipe/infusion/balanced_crystal_cluster.json", problems);
        if (r != null) {
            if (!r.getAsJsonObject("catalyst").get("tag").getAsString().equals("c:balanced_shards")) {
                problems.add("centre " + r.get("catalyst"));
            }
            String comps = r.getAsJsonArray("components").toString();
            if (!comps.contains("c:seeds/wheat") || !comps.contains("thaumaturge:salis_mundus")) {
                problems.add("components " + comps);
            }
            Set<String> got = new HashSet<>();
            int total = 0;
            for (JsonElement e : r.getAsJsonArray("aspects")) {
                JsonObject o = e.getAsJsonObject();
                got.add(o.get("aspect").getAsString() + ":" + o.get("amount").getAsInt());
                total += o.get("amount").getAsInt();
            }
            Set<String> want = new HashSet<>(List.of("thaumaturge:aer:10", "thaumaturge:terra:10", "thaumaturge:ignis:10", "thaumaturge:aqua:10",
                    "thaumaturge:ordo:10", "thaumaturge:perditio:10", "thaumaturge:vitreus:10", "thaumaturge:vinculum:5"));
            if (!got.equals(want) || total != 75) {
                problems.add("essentia " + got);
            }
            if (!r.getAsJsonObject("research").get("entry").getAsString().equals("thaumaturge:crystal_farmer")) {
                problems.add("gate " + r.get("research"));
            }
            if (!r.getAsJsonObject("result").get("id").getAsString().equals(ID.toString())) {
                problems.add("result " + r.get("result"));
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crystal_wand_recipe_takes_the_balanced_cluster_tag(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        JsonObject r = read(BASE + "recipe/arcane_workbench/inert_crystal_wand.json", problems);
        if (r != null && !r.getAsJsonObject("key").getAsJsonObject("C").get("tag").getAsString().equals("c:balanced_crystal_clusters")) {
            problems.add("wand centre " + r.getAsJsonObject("key").get("C"));
        }
        if (ThaumicHorizons.class.getResource(BASE + "tags/item/mixed_crystal_clusters.json") != null) {
            problems.add("the stand-in mixed_crystal_clusters tag is still shipped");
        }
        for (String kind : List.of("block", "item")) {
            JsonObject t = read("/data/c/tags/" + kind + "/balanced_crystal_clusters.json", problems);
            if (t != null) {
                JsonArray v = t.getAsJsonArray("values");
                if (v.size() != 1 || !v.get(0).getAsString().equals(ID.toString())) {
                    problems.add(kind + " tag " + v);
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    private static JsonObject read(String path, List<String> problems) {
        try (var in = ThaumicHorizons.class.getResourceAsStream(path)) {
            if (in == null) {
                problems.add("missing " + path);
                return null;
            }
            return JsonParser.parseReader(new InputStreamReader(in)).getAsJsonObject();
        } catch (Exception e) {
            problems.add(path + ": " + e);
            return null;
        }
    }
}
