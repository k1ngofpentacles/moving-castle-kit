package dev.movingcastle.packtest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.slf4j.Logger;

/**
 * Checks every datapack file our mods ship against what the server actually loaded. It reads the files straight from
 * our jars (so it knows what we ship, whatever pack ordering does to them) and looks each reference up in the live
 * registries, recipe manager and merged research data.
 *
 * <p>Errors: a reference to something that doesn't exist, a recipe or research file that failed to load, a file at
 * another mod's data path that would shadow theirs, a recipe gated on research that no research page shows (the
 * player could never find it). Warnings: dangling references inside files that carry load conditions.
 */
public final class PackChecks {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String DEFAULT_NAMESPACES = "forbiddenmagic,thaumicconcilium,aspect_interpreter,thaumichorizons";
    private static final ResourceKey<Registry<Object>> ASPECTS =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("thaumaturge", "aspect"));

    public record Report(List<String> errors, List<String> warnings, List<String> info) {
    }

    private final MinecraftServer server;
    private final ResourceManager resources;
    private final RecipeManager recipes;
    private final Registry<Object> aspects;
    private final Set<ResourceLocation> researchIds;
    private final Set<ResourceLocation> categoryIds;
    /** Keys that thaumaturge/scan files grant. */
    private final Set<ResourceLocation> scanKeys = new HashSet<>();
    private final Set<String> langKeys = new HashSet<>();
    /** Every recipe id any research stage lists, across all mods. */
    private final Set<ResourceLocation> listedRecipes = new HashSet<>();
    /** Recipe id -> research entry that gates it, for our recipes. */
    private final Map<ResourceLocation, String> gatedRecipes = new LinkedHashMap<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final List<String> info = new ArrayList<>();
    private String file;
    private boolean conditional;

    private PackChecks(MinecraftServer server) {
        this.server = server;
        this.resources = server.getResourceManager();
        this.recipes = server.getRecipeManager();
        this.aspects = server.registryAccess().registry(ASPECTS).orElse(null);
        Map<ResourceLocation, JsonObject> research = load("thaumaturge/research_entry");
        this.researchIds = research.keySet();
        this.categoryIds = load("thaumaturge/research_category").keySet();
        for (JsonObject scan : load("thaumaturge/scan").values()) {
            if (isString(scan.get("key"))) {
                ResourceLocation key = ResourceLocation.tryParse(scan.get("key").getAsString());
                if (key != null) {
                    scanKeys.add(key);
                }
            }
        }
        for (JsonObject entry : research.values()) {
            for (JsonElement stage : array(entry, "stages")) {
                if (stage.isJsonObject()) {
                    for (JsonElement r : array(stage.getAsJsonObject(), "recipes")) {
                        ResourceLocation id = ResourceLocation.tryParse(r.getAsString());
                        if (id != null) {
                            listedRecipes.add(id);
                        }
                    }
                }
            }
        }
    }

    public static Report run(MinecraftServer server) {
        PackChecks checks = new PackChecks(server);
        checks.check();
        Report report = new Report(checks.errors, checks.warnings, checks.info);
        checks.write(report);
        return report;
    }

    private void check() {
        if (aspects == null) {
            errors.add("Thaumaturge's aspect registry is missing: is Thaumaturge loaded?");
            return;
        }
        loadLangKeys();
        String[] namespaces = System.getProperty("packtest.namespaces", DEFAULT_NAMESPACES).split(",");
        int files = 0;
        for (String raw : namespaces) {
            String modId = raw.trim();
            IModFileInfo mod = ModList.get().getModFileById(modId);
            if (mod == null) {
                errors.add(modId + ": mod is not loaded");
                continue;
            }
            Path data = mod.getFile().findResource("data");
            if (!Files.isDirectory(data)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(data)) {
                for (Path p : walk.filter(x -> x.toString().endsWith(".json")).toList()) {
                    checkFile(modId, mod, data, p);
                    files++;
                }
            } catch (IOException e) {
                errors.add(modId + ": could not read its data folder: " + e);
            }
        }
        for (Map.Entry<ResourceLocation, String> gated : gatedRecipes.entrySet()) {
            if (!listedRecipes.contains(gated.getKey())) {
                errors.add("recipe " + gated.getKey() + " is gated on " + gated.getValue()
                        + " but no research page lists it, so the book never shows it");
            }
        }
        // The research registry itself: entries whose neoforge:conditions failed are absent here but present above.
        int registered = server.registryAccess()
                .registry(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY)
                .map(Registry::size).orElse(-1);
        info.add(files + " files checked in " + String.join(", ", namespaces) + "; " + researchIds.size()
                + " research entry files (" + registered + " registered), " + recipes.getRecipes().size()
                + " recipes and " + aspects.size() + " aspects loaded on the server");
    }

    private void checkFile(String modId, IModFileInfo mod, Path dataRoot, Path p) {
        String rel = dataRoot.relativize(p).toString().replace('\\', '/');
        int slash = rel.indexOf('/');
        String ns = rel.substring(0, slash);
        String sub = rel.substring(slash + 1, rel.length() - ".json".length());
        file = modId + ": data/" + rel;
        JsonElement json;
        try (Reader reader = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            json = JsonParser.parseReader(reader);
        } catch (Exception e) {
            errors.add(file + ": not valid JSON: " + e.getMessage());
            return;
        }
        conditional = json.isJsonObject() && json.getAsJsonObject().has("neoforge:conditions");

        // A file at another mod's data path replaces theirs (datapacks override by path). Tags, data maps and the global loot modifier
        // list (NeoForge reads every pack's copy) merge.
        if (!ns.equals(modId) && !sub.startsWith("tags/") && !sub.startsWith("data_maps/") && !sub.equals("loot_modifiers/global_loot_modifiers")) {
            for (IModFileInfo other : ModList.get().getModFiles()) {
                if (other != mod && Files.exists(other.getFile().findResource("data", ns, sub + ".json"))) {
                    errors.add(file + ": also shipped by " + other.getMods().get(0).getModId()
                            + "; one copy hides the other (datapacks override by path)");
                }
            }
        }

        scan(json);
        if (!json.isJsonObject()) {
            return;
        }
        JsonObject obj = json.getAsJsonObject();
        if (sub.startsWith("recipe/")) {
            checkRecipe(ResourceLocation.fromNamespaceAndPath(ns, sub.substring("recipe/".length())), obj);
        } else if (sub.startsWith("thaumaturge/research_entry/")) {
            checkResearch(obj);
        } else if (sub.startsWith("thaumaturge/aspect/")) {
            for (JsonElement c : array(obj, "components")) {
                aspect(c.getAsString());
            }
        } else if (sub.startsWith("data_maps/item/")) {
            keys(obj, BuiltInRegistries.ITEM, "item");
        } else if (sub.startsWith("data_maps/entity_type/")) {
            keys(obj, BuiltInRegistries.ENTITY_TYPE, "entity type");
        } else if (sub.startsWith("tags/item/")) {
            tagValues(obj, BuiltInRegistries.ITEM, "item");
        } else if (sub.startsWith("tags/block/")) {
            tagValues(obj, BuiltInRegistries.BLOCK, "block");
        } else if (sub.startsWith("tags/entity_type/")) {
            tagValues(obj, BuiltInRegistries.ENTITY_TYPE, "entity type");
        }
    }

    private void checkRecipe(ResourceLocation id, JsonObject obj) {
        if (recipes.byKey(id).isEmpty()) {
            report("recipe " + id + " did not load" + (conditional ? " (its load conditions failed)" : ""));
        }
        if (obj.has("research") && obj.get("research").isJsonObject()) {
            JsonObject gate = obj.getAsJsonObject("research");
            if (gate.has("entry")) {
                gatedRecipes.put(id, gate.get("entry").getAsString());
            }
        }
    }

    private void checkResearch(JsonObject obj) {
        if (obj.has("category")) {
            exists(categoryIds, obj.get("category").getAsString(), "research category");
        }
        for (JsonElement parent : array(obj, "parents")) {
            String id = parent.getAsString();
            if (id.startsWith("~")) {
                id = id.substring(1);
            }
            int at = id.indexOf('@');
            researchOrFlag(at < 0 ? id : id.substring(0, at), "parent research");
        }
        for (JsonElement sibling : array(obj, "siblings")) {
            exists(researchIds, sibling.getAsString(), "sibling research");
        }
        if (obj.has("name")) {
            lang(obj.get("name").getAsString());
        }
        for (JsonElement stage : array(obj, "stages")) {
            if (!stage.isJsonObject()) {
                continue;
            }
            JsonObject s = stage.getAsJsonObject();
            if (s.has("text")) {
                lang(s.get("text").getAsString());
            }
            for (JsonElement r : array(s, "recipes")) {
                ResourceLocation id = ResourceLocation.tryParse(r.getAsString());
                if (id == null || recipes.byKey(id).isEmpty()) {
                    // A page may list both variants of a recipe that loads with or without an optional mod
                    // (<id> and <id>_no_<modid>, e.g. _no_horizons, _no_thaumadditions); one of the two must load.
                    if (id != null && twinLoaded(id)) {
                        continue;
                    }
                    report("research page lists recipe " + r.getAsString() + ", which is not loaded");
                }
            }
        }
    }

    /**
     * Whether the other half of an optional-mod recipe pair is loaded: for {@code <id>_no_<modid>} the base
     * {@code <id>}, and for a base {@code <id>} any loaded {@code <id>_no_<modid>} in the same namespace.
     */
    private boolean twinLoaded(ResourceLocation id) {
        String path = id.getPath();
        int cut = path.lastIndexOf("_no_");
        if (cut > 0 && cut + 4 < path.length() && recipes.byKey(id.withPath(path.substring(0, cut))).isPresent()) {
            return true;
        }
        String prefix = path + "_no_";
        return recipes.getRecipes().stream().anyMatch(h -> h.id().getNamespace().equals(id.getNamespace())
            && h.id().getPath().startsWith(prefix) && h.id().getPath().length() > prefix.length());
    }

    /** Walk any JSON for references by their usual key names. */
    private void scan(JsonElement e) {
        if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) {
                scan(x);
            }
            return;
        }
        if (!e.isJsonObject()) {
            return;
        }
        // An object with its own load conditions (a data map entry, a conditional sub-value) may name another mod's
        // content inside it: what it names is guarded, so a missing reference is a warning, as for a conditioned file.
        boolean wasConditional = conditional;
        conditional |= e.getAsJsonObject().has("neoforge:conditions");
        try {
            scanObject(e.getAsJsonObject());
        } finally {
            conditional = wasConditional;
        }
    }

    private void scanObject(JsonObject o) {
        for (Map.Entry<String, JsonElement> entry : o.entrySet()) {
            String key = entry.getKey();
            JsonElement v = entry.getValue();
            if (key.equals("neoforge:conditions")) {
                continue;
            }
            switch (key) {
                case "aspect" -> {
                    if (isString(v)) {
                        aspect(v.getAsString());
                    }
                }
                case "item" -> {
                    if (isString(v)) {
                        registered(BuiltInRegistries.ITEM, v.getAsString(), "item");
                    }
                }
                case "items" -> {
                    for (JsonElement i : v.isJsonArray() ? v.getAsJsonArray() : single(v)) {
                        if (isString(i)) {
                            registered(BuiltInRegistries.ITEM, i.getAsString(), "item");
                        }
                    }
                }
                case "result" -> {
                    if (isString(v)) {
                        registered(BuiltInRegistries.ITEM, v.getAsString(), "item");
                    } else if (v.isJsonObject() && isString(v.getAsJsonObject().get("id"))) {
                        registered(BuiltInRegistries.ITEM, v.getAsJsonObject().get("id").getAsString(), "item");
                    }
                }
                case "research" -> {
                    if (v.isJsonObject() && isString(v.getAsJsonObject().get("entry"))) {
                        exists(researchIds, v.getAsJsonObject().get("entry").getAsString(), "research");
                    }
                }
                case "required_research" -> {
                    for (JsonElement r : v.isJsonArray() ? v.getAsJsonArray() : single(v)) {
                        if (isString(r)) {
                            researchOrFlag(r.getAsString(), "research");
                        }
                    }
                }
                case "enchantment" -> {
                    if (isString(v) && v.getAsString().contains(":")) {
                        Registry<?> ench = server.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
                        if (!ench.containsKey(ResourceLocation.parse(v.getAsString()))) {
                            report("unknown enchantment " + v.getAsString());
                        }
                    }
                }
                default -> {
                }
            }
            scan(v);
        }
    }

    private void aspect(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !aspects.containsKey(rl)) {
            report("unknown aspect " + id);
        }
    }

    private void registered(Registry<?> registry, String id, String what) {
        if (id.startsWith("#")) {
            return;
        }
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !registry.containsKey(rl)) {
            report("unknown " + what + " " + id);
        }
    }

    /**
     * A research entry, or an unlock flag Thaumaturge marks complete: a scan key ({@code thaumaturge:scanned/entity/<ns>/<id>}
     * or {@code scanned/item/...}, whose entity or item must exist, or the key of a {@code thaumaturge/scan} file), a
     * prerequisite flask ({@code thaumaturge:f_...}) or an event key ({@code thaumaturge:gotthaumonomicon}).
     */
    private void researchOrFlag(String id, String what) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null && !researchIds.contains(rl)) {
            String path = rl.getPath();
            if (rl.getNamespace().equals("thaumaturge") && path.startsWith("scanned/entity/")) {
                registered(BuiltInRegistries.ENTITY_TYPE, path.substring(15).replaceFirst("/", ":"), "scanned entity");
                return;
            }
            if (rl.getNamespace().equals("thaumaturge") && path.startsWith("scanned/item/")) {
                registered(BuiltInRegistries.ITEM, path.substring(13).replaceFirst("/", ":"), "scanned item");
                return;
            }
            if (scanKeys.contains(rl)
                    || rl.getNamespace().equals("thaumaturge") && (path.startsWith("f_") || path.equals("gotthaumonomicon"))) {
                return;
            }
        }
        exists(researchIds, id, what);
    }

    private void exists(Set<ResourceLocation> ids, String id, String what) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !ids.contains(rl)) {
            report("unknown " + what + " " + id);
        }
    }

    private void lang(String key) {
        if (!langKeys.contains(key)) {
            report("no en_us translation for " + key);
        }
    }

    private void keys(JsonObject dataMap, Registry<?> registry, String what) {
        if (dataMap.has("values") && dataMap.get("values").isJsonObject()) {
            JsonObject values = dataMap.getAsJsonObject("values");
            for (String key : values.keySet()) {
                // NeoForge lets one data map entry carry its own load conditions ({"neoforge:conditions": [...],
                // "value": ...}) and skips the entry when they fail, before it resolves the key. Such a key may be
                // another mod's (an optional integration): a missing one is a warning, as for a conditioned file.
                JsonElement value = values.get(key);
                boolean wasConditional = conditional;
                conditional |= value.isJsonObject() && value.getAsJsonObject().has("neoforge:conditions");
                registered(registry, key, what);
                conditional = wasConditional;
            }
        }
    }

    private void tagValues(JsonObject tag, Registry<?> registry, String what) {
        for (JsonElement v : array(tag, "values")) {
            if (isString(v)) {
                registered(registry, v.getAsString(), what);
            } else if (v.isJsonObject() && isString(v.getAsJsonObject().get("id"))) {
                boolean required = !v.getAsJsonObject().has("required") || v.getAsJsonObject().get("required").getAsBoolean();
                if (required) {
                    registered(registry, v.getAsJsonObject().get("id").getAsString(), what);
                }
            }
        }
    }

    /** A problem in a file: an error, or a warning when the file has load conditions (the reference may be guarded). */
    private void report(String problem) {
        (conditional ? warnings : errors).add(file + ": " + problem);
    }

    private Map<ResourceLocation, JsonObject> load(String dir) {
        Map<ResourceLocation, JsonObject> out = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : resources.listResources(dir, rl -> rl.getPath().endsWith(".json")).entrySet()) {
            String path = e.getKey().getPath();
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(e.getKey().getNamespace(),
                    path.substring(dir.length() + 1, path.length() - ".json".length()));
            try (Reader reader = e.getValue().openAsReader()) {
                JsonElement json = JsonParser.parseReader(reader);
                if (json.isJsonObject()) {
                    out.put(id, json.getAsJsonObject());
                }
            } catch (Exception ex) {
                errors.add("could not read " + e.getKey() + ": " + ex.getMessage());
            }
        }
        return out;
    }

    private void loadLangKeys() {
        for (IModFileInfo mod : ModList.get().getModFiles()) {
            Path assets = mod.getFile().findResource("assets");
            if (!Files.isDirectory(assets)) {
                continue;
            }
            try (Stream<Path> namespaces = Files.list(assets)) {
                for (Path ns : namespaces.toList()) {
                    Path lang = ns.resolve("lang").resolve("en_us.json");
                    if (Files.exists(lang)) {
                        try (Reader reader = Files.newBufferedReader(lang, StandardCharsets.UTF_8)) {
                            langKeys.addAll(JsonParser.parseReader(reader).getAsJsonObject().keySet());
                        } catch (Exception e) {
                            warnings.add("could not read " + lang + ": " + e.getMessage());
                        }
                    }
                }
            } catch (IOException e) {
                warnings.add("could not list " + assets + ": " + e);
            }
        }
    }

    private void write(Report report) {
        StringBuilder out = new StringBuilder();
        section(out, "ERRORS", report.errors());
        section(out, "WARNINGS", report.warnings());
        section(out, "INFO", report.info());
        Path path = FMLPaths.GAMEDIR.get().resolve("packtest-report.txt");
        try {
            Files.writeString(path, out.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.error("Could not write {}", path, e);
        }
        LOG.info("Pack test: {} errors, {} warnings. Report: {}", report.errors().size(), report.warnings().size(), path);
        for (String error : report.errors()) {
            LOG.error("Pack test: {}", error);
        }
    }

    private static void section(StringBuilder out, String title, List<String> lines) {
        out.append("== ").append(title).append(" (").append(lines.size()).append(")\n");
        for (String line : new TreeSet<>(lines)) {
            out.append(line).append('\n');
        }
        out.append('\n');
    }

    private static boolean isString(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString();
    }

    private static JsonArray single(JsonElement e) {
        JsonArray a = new JsonArray();
        a.add(e);
        return a;
    }

    private static JsonArray array(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonArray() ? obj.getAsJsonArray(key) : new JsonArray();
    }
}
