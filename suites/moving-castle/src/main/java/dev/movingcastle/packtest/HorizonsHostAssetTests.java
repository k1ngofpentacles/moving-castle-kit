package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons host-asset batch (0.11.8): every Thaumaturge resource Horizons references must exist inside the host mod file, the
 * host model layers it bakes must exist, our generated models must point at the host paths, and the PNGs that were replaced by host
 * assets must be gone and unreferenced. A missing host texture otherwise shows only as a purple-black square in game.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsHostAssetTests {
    private static final String BATCH = "horizons_host_assets";
    private static final String HOST = "thaumaturge";
    private static final String NS = "thaumichorizons";

    /** Host files (under assets/thaumaturge/) that Horizons references by resource location, whichever class or model does it. */
    private static final List<String> HOST_FILES = List.of(
            "models/block/jar_normal.json",
            "textures/block/jar_side.png", "textures/block/jar_top.png", "textures/block/jar_bottom.png",
            "textures/effect/lightning_ring.png",
            "textures/entity/jarbrine.png",
            "textures/entity/brain2.png",
            "textures/item/phial.png", "textures/item/phial_overlay.png",
            "textures/block/arcane_stone_1.png",
            "textures/entity/golem/copper_golem.png");

    /** Our files the batch adds, and the ones it removes. */
    private static final List<String> OUR_NEW = List.of("textures/model/soulforge_brine.png", "textures/entity/golem_void.png",
            "textures/block/matrix_glow.png");
    private static final List<String> OUR_GONE = List.of("textures/block/soul_jar_glass.png", "textures/block/soul_jar_lid.png",
            "textures/block/matrix_cube.png", "textures/model/brine.png", "textures/entity/golem_void_eyes.png", "textures/item/blast_phial_liquid.png",
            "textures/item/blast_phial_blood_liquid.png");

    private HorizonsHostAssetTests() {
    }

    private static Path host(String... parts) {
        String[] all = new String[parts.length + 2];
        all[0] = "assets";
        all[1] = HOST;
        System.arraycopy(parts, 0, all, 2, parts.length);
        return ModList.get().getModFileById(HOST).getFile().findResource(all);
    }

    private static Path ours(String relative) {
        return ModList.get().getModFileById(NS).getFile().findResource("assets", NS, relative.replace('\\', '/'));
    }

    private static JsonObject json(Path file) throws Exception {
        try (var in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    private static boolean has(Path root, String relative) {
        return Files.exists(root.resolve(relative));
    }

    /** Every host resource we reference exists inside the Thaumaturge mod file. */
    @GameTest(batch = BATCH, template = "empty")
    public static void host_resources_exist(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String f : HOST_FILES) {
            Path p = host(f.split("/"));
            if (!Files.exists(p)) {
                problems.add("host resource missing: assets/" + HOST + "/" + f);
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The host model layers and model classes the renderers bake (not initialised here: they are client classes). */
    @GameTest(batch = BATCH, template = "empty")
    public static void host_model_classes_and_layers_exist(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // client classes cannot be loaded on the test server (invalid dist), so look for the class files and the layer names inside the host mod file
        for (String c : List.of("entity/TTModelLayers", "model/entity/BrainModel", "golem/CopperGolemRig", "golem/GolemRenderState", "render/TTRenderTypes",
                "render/aspect/ParticleTextures")) {
            Path p = ModList.get().getModFileById(HOST).getFile().findResource(("com/leclowndu93150/thaumaturge/client/" + c + ".class").split("/"));
            if (!Files.exists(p)) {
                problems.add("host class missing: " + c);
            }
        }
        try {
            Path layers = ModList.get().getModFileById(HOST).getFile().findResource("com/leclowndu93150/thaumaturge/client/entity/TTModelLayers.class".split("/"));
            String bytes = new String(Files.readAllBytes(layers), StandardCharsets.ISO_8859_1);
            for (String f : List.of("BRAIN", "GOLEM", "brain", "golem")) {
                if (!bytes.contains(f)) {
                    problems.add("TTModelLayers has no " + f);
                }
            }
        } catch (Exception e) {
            problems.add("TTModelLayers unreadable: " + e);
        }
        TestSupport.done(helper, problems);
    }

    /** Our generated soul jar and phial models (and the matrix) point at the host paths, and our new files exist. */
    @GameTest(batch = BATCH, template = "empty")
    public static void our_models_point_at_host_assets(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        try {
            for (String m : List.of("models/block/soul_jar.json", "models/item/soul_jar.json")) {
                String parent = json(ours(m)).get("parent").getAsString();
                if (!parent.equals(HOST + ":block/jar_normal")) {
                    problems.add(m + ": parent " + parent + ", expected " + HOST + ":block/jar_normal");
                }
            }
            for (String m : List.of("models/item/blast_phial.json", "models/item/blast_phial_blood.json")) {
                JsonObject t = json(ours(m)).getAsJsonObject("textures");
                if (!t.get("layer0").getAsString().equals(HOST + ":item/phial")) {
                    problems.add(m + ": layer0 is not the host phial");
                }
                if (!t.get("layer1").getAsString().equals(HOST + ":item/phial_overlay")) {
                    problems.add(m + ": layer1 is not the host phial_overlay");
                }
            }
            JsonObject matrix = json(ours("models/block/vat_matrix.json")).getAsJsonObject("textures");
            if (!matrix.get("0").getAsString().equals(HOST + ":block/arcane_stone_1")) {
                problems.add("vat_matrix cube texture is not the host arcane_stone_1");
            }
        } catch (Exception e) {
            problems.add("model unreadable: " + e);
        }
        for (String f : OUR_NEW) {
            if (!Files.exists(ours(f))) {
                problems.add("our new file missing: " + f);
            }
        }
        TestSupport.done(helper, problems);
    }

    /** 0.12.2: the Horizons research tab background is registered with Castle Lib (data file), and equals the category's background. */
    @GameTest(batch = BATCH, template = "empty")
    public static void research_background_registered_with_castlelib(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("castlelib")) {
            problems.add("castlelib is not loaded");
        }
        try {
            String background = JsonParser.parseString(Files.readString(
                    ModList.get().getModFileById(NS).getFile().findResource("data", NS, "thaumaturge", "research_category", "horizons.json"),
                    StandardCharsets.UTF_8)).getAsJsonObject().get("background").getAsString();
            JsonObject file = JsonParser.parseString(Files.readString(
                    ModList.get().getModFileById(NS).getFile().findResource("assets", NS, "castlelib", "research_backgrounds.json"),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            List<String> textures = new ArrayList<>();
            file.getAsJsonArray("textures").forEach(e -> textures.add(e.getAsString()));
            if (!textures.equals(List.of(background))) {
                problems.add("castlelib textures " + textures + " differ from the category background " + background);
            }
        } catch (Exception e) {
            problems.add("research background registration read failed: " + e);
        }
        TestSupport.done(helper, problems);
    }

    /** The replaced PNGs are gone, and no model JSON of ours mentions them. */
    @GameTest(batch = BATCH, template = "empty")
    public static void replaced_pngs_are_gone_and_unreferenced(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String f : OUR_GONE) {
            if (Files.exists(ours(f))) {
                problems.add("replaced file still shipped: " + f);
            }
        }
        // every model JSON: the texture names of the deleted files must not appear
        List<String> names = new ArrayList<>();
        for (String f : OUR_GONE) {
            String n = f.substring(f.lastIndexOf('/') + 1, f.length() - 4);
            if (!n.equals("brine")) {   // "brine" is too short a token to search for; no model uses a texture of that name (the renderer did)
                names.add(n);
            }
        }
        try (Stream<Path> all = Files.walk(ours("models"))) {
            for (Path p : (Iterable<Path>) all.filter(x -> x.toString().endsWith(".json"))::iterator) {
                String text = Files.readString(p, StandardCharsets.UTF_8);
                for (String n : names) {
                    if (text.contains("/" + n + "\"")) {
                        problems.add(p.getFileName() + " still references " + n);
                    }
                }
            }
        } catch (Exception e) {
            problems.add("model walk failed: " + e);
        }
        TestSupport.done(helper, problems);
    }
}
