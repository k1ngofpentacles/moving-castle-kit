package dev.movingcastle.packtest;

import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Forbidden Magic's recipes that used Thaumcraft 4's balanced shard (the Taint Shovel infusion and the Crystalwell
 * arcane recipe) come in two variants: the Horizons one names the item tag {@code c:balanced_shards} and loads with
 * Thaumic Horizons, the fallback (id suffix {@code _no_horizons}) takes any essentia crystal and loads without it.
 * Checks the JSON of both variants (the tag may be empty while Horizons has no Balanced Shard yet) and that exactly the
 * variant matching the loaded mods is in the recipe manager. Batch {@code fm_balanced_shard}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmBalancedShardTests {
    private static final String NS = "forbiddenmagic";
    private static final String TAG = "c:balanced_shards";
    private static final List<String> RECIPES = List.of("infusion/taint_shovel", "arcane_workbench/crystalwell");

    private FmBalancedShardTests() {
    }

    private static String json(ServerLevel level, String path) throws Exception {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(NS, "recipe/" + path + ".json");
        var resource = level.getServer().getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return null;
        }
        try (BufferedReader reader = resource.get().openAsReader()) {
            return JsonParser.parseReader(reader).toString();
        }
    }

    @GameTest(template = "empty", batch = "fm_balanced_shard")
    public static void balanced_shard_variants(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        boolean horizons = ModList.get().isLoaded("thaumichorizons");
        List<String> problems = new ArrayList<>();
        for (String path : RECIPES) {
            ResourceLocation base = ResourceLocation.fromNamespaceAndPath(NS, path);
            ResourceLocation alt = ResourceLocation.fromNamespaceAndPath(NS, path + "_no_horizons");
            boolean baseLoaded = level.getRecipeManager().byKey(base).isPresent();
            boolean altLoaded = level.getRecipeManager().byKey(alt).isPresent();
            if (baseLoaded != horizons || altLoaded == horizons) {
                problems.add(path + ": loaded base=" + baseLoaded + " fallback=" + altLoaded + " with horizons=" + horizons);
            }
            try {
                String baseJson = json(level, path);
                String altJson = json(level, path + "_no_horizons");
                if (baseJson != null) {
                    // A condition-failed file is still readable as a resource, so check the content only when loaded.
                    if (horizons && !baseJson.contains(TAG)) {
                        problems.add(path + ": the Horizons variant does not use " + TAG);
                    }
                    if (!baseJson.contains("thaumichorizons")) {
                        problems.add(path + ": the Horizons variant has no thaumichorizons load condition");
                    }
                    if (!horizons && baseLoaded) {
                        problems.add(path + ": the Horizons variant loaded without Horizons");
                    }
                } else if (horizons) {
                    problems.add(path + ": the Horizons variant file is missing");
                }
                if (altJson != null) {
                    if (altJson.contains(TAG)) {
                        problems.add(path + "_no_horizons uses " + TAG);
                    }
                    if (!altJson.contains("essentia_crystal")) {
                        problems.add(path + "_no_horizons does not use an essentia crystal");
                    }
                }
            } catch (Exception e) {
                problems.add(path + ": " + e);
            }
        }
        if (!problems.isEmpty()) {
            helper.fail("balanced shard variants: " + String.join("; ", problems));
            return;
        }
        helper.succeed();
    }
}
