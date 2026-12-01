package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.research.IResearchCategory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The Concilium research tab background is drawn by Castle Lib from our data file (0.32.1). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class ConciliumResearchBackdropTests {
    private static final String BATCH = "concilium_research_bg";
    private static final String NS = "thaumicconcilium";

    private ConciliumResearchBackdropTests() {
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void research_background_registered_with_castlelib(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("castlelib")) {
            problems.add("castlelib is not loaded");
        }
        try {
            var categories = helper.getLevel().registryAccess().lookup(IResearchCategory.REGISTRY_KEY);
            var cat = categories.flatMap(l -> l.get(ResourceKey.create(IResearchCategory.REGISTRY_KEY,
                    ResourceLocation.parse(NS + ":concilium"))));
            if (cat.isEmpty()) {
                problems.add("category thaumicconcilium:concilium missing");
            } else {
                String background = cat.get().value().background().toString();
                JsonObject file = JsonParser.parseString(Files.readString(
                        ModList.get().getModFileById(NS).getFile().findResource("assets", NS, "castlelib", "research_backgrounds.json"),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                List<String> textures = new ArrayList<>();
                file.getAsJsonArray("textures").forEach(e -> textures.add(e.getAsString()));
                if (!textures.equals(List.of(background))) {
                    problems.add("castlelib textures " + textures + " differ from the category background " + background);
                }
            }
        } catch (Exception e) {
            problems.add("research background registration read failed: " + e);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void concilium_category_background_is_ours(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var categories = helper.getLevel().registryAccess().lookup(IResearchCategory.REGISTRY_KEY);
        var cat = categories.flatMap(l -> l.get(ResourceKey.create(IResearchCategory.REGISTRY_KEY,
                ResourceLocation.parse("thaumicconcilium:concilium"))));
        if (cat.isEmpty()) {
            problems.add("category thaumicconcilium:concilium missing");
        } else if (!"thaumicconcilium".equals(cat.get().value().background().getNamespace())) {
            problems.add("background not in the thaumicconcilium namespace: " + cat.get().value().background());
        }
        TestSupport.done(helper, problems);
    }
}
