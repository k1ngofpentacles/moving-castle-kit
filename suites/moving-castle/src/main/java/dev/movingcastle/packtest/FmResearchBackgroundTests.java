package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.research.IResearchCategory;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Forbidden Magic 0.2.10: the research tab background is one clamped window of the texture (TC4's way); 0.2.11 hands the drawing to Castle Lib. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmResearchBackgroundTests {
    private static final String BATCH = "fm_bg";

    private FmResearchBackgroundTests() {
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void research_background_is_ours(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var categories = helper.getLevel().registryAccess().lookup(IResearchCategory.REGISTRY_KEY);
        var cat = categories.flatMap(l -> l.get(ResourceKey.create(IResearchCategory.REGISTRY_KEY,
                ResourceLocation.fromNamespaceAndPath("forbiddenmagic", "forbidden"))));
        if (cat.isEmpty()) {
            problems.add("category forbiddenmagic:forbidden missing");
        } else if (!"forbiddenmagic".equals(cat.get().value().background().getNamespace())) {
            problems.add("background not in the forbiddenmagic namespace: " + cat.get().value().background());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void research_background_registered_with_castlelib(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("castlelib")) {
            problems.add("castlelib not loaded");
        }
        String expected = null;
        var categories = helper.getLevel().registryAccess().lookup(IResearchCategory.REGISTRY_KEY);
        var cat = categories.flatMap(l -> l.get(ResourceKey.create(IResearchCategory.REGISTRY_KEY,
                ResourceLocation.fromNamespaceAndPath("forbiddenmagic", "forbidden"))));
        if (cat.isEmpty()) {
            problems.add("category forbiddenmagic:forbidden missing");
        } else {
            expected = cat.get().value().background().toString();
        }
        var file = ModList.get().getModFileById("forbiddenmagic");
        if (file == null) {
            problems.add("mod file forbiddenmagic not found");
        } else {
            var path = file.getFile().findResource("assets", "forbiddenmagic", "castlelib", "research_backgrounds.json");
            try (var in = java.nio.file.Files.newInputStream(path);
                 var reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                var arr = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("textures");
                List<String> got = new ArrayList<>();
                arr.forEach(e -> got.add(e.getAsString()));
                if (expected != null && !got.equals(List.of(expected))) {
                    problems.add("textures " + got + " != [" + expected + "]");
                }
            } catch (Exception e) {
                problems.add("cannot read research_backgrounds.json: " + e);
            }
        }
        TestSupport.done(helper, problems);
    }
}
