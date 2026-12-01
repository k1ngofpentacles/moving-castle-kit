package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import dev.movingcastle.thaumichorizons.vat.CreatureInfusionRecipe;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * TC4 WEATHER -> thaumadditions:ventus (user, 2026-11-27; BUILDER_START rule 8): with Thaumic Additions the Shock Skin infusion
 * asks ventus 4 and the ten planar clouds carry ventus 2; without it the twins load instead, aer 6 and aer 3 (x1.5 rounded up).
 * Exactly one branch must be loaded, whichever way the run is set up.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsVentusTests {
    private static final String BATCH = "horizons_ventus";
    private static final String NS = "thaumichorizons";
    private static final String[] CLOUDS = {"cloud", "plasma_cloud", "thundercloud", "acid_cloud", "alloy_cloud", "tumorous_cloud",
            "vis_cloud", "glyph_cloud", "spore_cloud", "animus_cloud"};

    private HorizonsVentusTests() {
    }

    private static ResourceLocation id(String ns, String path) {
        return ResourceLocation.fromNamespaceAndPath(ns, path);
    }

    private static Map<ResourceLocation, Integer> byId(List<AspectInstance> entries) {
        Map<ResourceLocation, Integer> m = new LinkedHashMap<>();
        for (AspectInstance e : entries) {
            e.aspect().unwrapKey().ifPresent(k -> m.merge(k.location(), e.amount(), Integer::sum));
        }
        return m;
    }

    private static Map<ResourceLocation, Integer> byKey(Map<ResourceKey<IAspect>, Integer> in) {
        Map<ResourceLocation, Integer> m = new LinkedHashMap<>();
        in.forEach((k, v) -> m.put(k.location(), v));
        return m;
    }

    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 20)
    public static void horizons_ventus_or_aer_fallback(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        boolean additions = ModList.get().isLoaded("thaumadditions");
        ResourceLocation weather = additions ? id("thaumadditions", "ventus") : id("thaumaturge", "aer");
        RecipeManager rm = helper.getLevel().getRecipeManager();

        // Shock Skin: the vat recipe and the research display recipe, one branch loaded
        String live = additions ? "shockskin" : "shockskin_no_thaumadditions";
        String dead = additions ? "shockskin_no_thaumadditions" : "shockskin";
        rm.byKey(id(NS, "creature_infusion/" + live)).ifPresentOrElse(h -> {
            if (!(h.value() instanceof CreatureInfusionRecipe r)) {
                problems.add(live + " is not a creature infusion");
                return;
            }
            Map<ResourceLocation, Integer> want = new LinkedHashMap<>();
            want.put(id("thaumaturge", "potentia"), 16);
            want.put(id("thaumaturge", "aversio"), 12);
            want.put(weather, additions ? 4 : 6);
            if (!byKey(r.aspectMap()).equals(want)) {
                problems.add("creature_infusion/" + live + " aspects " + byKey(r.aspectMap()) + ", expected " + want);
            }
        }, () -> problems.add("creature_infusion/" + live + " did not load"));
        if (rm.byKey(id(NS, "infusion/display_" + live)).isEmpty()) {
            problems.add("infusion/display_" + live + " did not load");
        }
        if (rm.byKey(id(NS, "creature_infusion/" + dead)).isPresent() || rm.byKey(id(NS, "infusion/display_" + dead)).isPresent()) {
            problems.add(dead + " loaded although its condition is false");
        }

        // the ten planar clouds' base aspects
        Map<ResourceLocation, Integer> cloudWant = Map.of(weather, additions ? 2 : 3);
        for (String c : CLOUDS) {
            Item item = BuiltInRegistries.ITEM.get(id(NS, c));
            AspectList list = BuiltInRegistries.ITEM.wrapAsHolder(item).getData(AspectDataMaps.BASE_ASPECTS);
            Map<ResourceLocation, Integer> got = list == null ? Map.of() : byId(list.entries());
            if (!got.equals(cloudWant)) {
                problems.add(c + " base aspects " + got + ", expected " + cloudWant);
            }
        }
        TestSupport.done(helper, problems);
    }
}
