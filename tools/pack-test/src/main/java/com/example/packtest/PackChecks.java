package com.example.packtest;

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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.slf4j.Logger;

/**
 * Checks every datapack file your mods ship against what the server actually loaded. It reads the files straight from
 * your mods' jars (so it knows what you ship, whatever pack ordering does to them) and looks each reference up in the
 * live registries, tags and recipe manager. Which mods count as "yours" is the {@code packtest.namespaces} system property
 * (run.py passes the mod ids it assembled, or {@code packTest.namespaces} from workspace.config.json).
 *
 * <p>Errors: a reference to an item, block, entity type, enchantment or tag that does not exist; a recipe file that
 * failed to load; a file at another mod's data path that would shadow theirs; a registered item or block with no
 * {@code en_us} name. Warnings: the same dangling references inside files that carry {@code neoforge:conditions}
 * (the reference may be guarded).
 */
public final class PackChecks {
    private static final Logger LOG = LogUtils.getLogger();

    public record Report(List<String> errors, List<String> warnings, List<String> info) {
    }

    private final MinecraftServer server;
    private final RecipeManager recipes;
    private final Set<String> langKeys = new HashSet<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final List<String> info = new ArrayList<>();
    private String file;
    private boolean conditional;
    /** The kind of file being scanned, so that a bare {@code tag} key can be read as an item tag in recipes only. */
    private boolean inRecipe;

    private PackChecks(MinecraftServer server) {
        this.server = server;
        this.recipes = server.getRecipeManager();
    }

    public static Report run(MinecraftServer server) {
        PackChecks checks = new PackChecks(server);
        checks.check();
        Report report = new Report(checks.errors, checks.warnings, checks.info);
        checks.write(report);
        return report;
    }

    private void check() {
        loadLangKeys();
        String raw = System.getProperty("packtest.namespaces", "").trim();
        List<String> namespaces = new ArrayList<>();
        for (String s : raw.split(",")) {
            if (!s.isBlank() && !s.trim().equals(PackTest.MODID)) {
                namespaces.add(s.trim());
            }
        }
        if (namespaces.isEmpty()) {
            errors.add("no mod ids to check: run.py passes packtest.namespaces; is the property set?");
            return;
        }
        int files = 0;
        int named = 0;
        for (String modId : namespaces) {
            IModFileInfo mod = ModList.get().getModFileById(modId);
            if (mod == null) {
                errors.add(modId + ": mod is not loaded");
                continue;
            }
            Path data = mod.getFile().findResource("data");
            if (Files.isDirectory(data)) {
                try (Stream<Path> walk = Files.walk(data)) {
                    for (Path p : walk.filter(x -> x.toString().endsWith(".json")).toList()) {
                        checkFile(modId, mod, data, p);
                        files++;
                    }
                } catch (IOException e) {
                    errors.add(modId + ": could not read its data folder: " + e);
                }
            }
            named += checkNames(modId);
        }
        info.add(files + " datapack files and " + named + " registered items and blocks checked in " + String.join(", ", namespaces)
                + "; " + recipes.getRecipes().size() + " recipes loaded on the server");
    }

    /** Every item and block registered under the mod's namespace has an en_us name. Returns how many were checked. */
    private int checkNames(String ns) {
        int count = 0;
        for (Map.Entry<net.minecraft.resources.ResourceKey<Item>, Item> e : BuiltInRegistries.ITEM.entrySet()) {
            if (e.getKey().location().getNamespace().equals(ns)) {
                count++;
                String key = e.getValue().getDescriptionId();
                if (!langKeys.contains(key)) {
                    errors.add(ns + ": item " + e.getKey().location() + " has no en_us name (missing key " + key + ")");
                }
            }
        }
        for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> e : BuiltInRegistries.BLOCK.entrySet()) {
            if (e.getKey().location().getNamespace().equals(ns)) {
                count++;
                String key = e.getValue().getDescriptionId();
                if (!langKeys.contains(key)) {
                    errors.add(ns + ": block " + e.getKey().location() + " has no en_us name (missing key " + key + ")");
                }
            }
        }
        return count;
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
        inRecipe = sub.startsWith("recipe/");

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
        if (inRecipe) {
            checkRecipe(ResourceLocation.fromNamespaceAndPath(ns, sub.substring("recipe/".length())));
        } else if (sub.startsWith("data_maps/item/")) {
            keys(obj, BuiltInRegistries.ITEM, "item");
        } else if (sub.startsWith("data_maps/block/")) {
            keys(obj, BuiltInRegistries.BLOCK, "block");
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

    private void checkRecipe(ResourceLocation id) {
        if (recipes.byKey(id).isEmpty()) {
            report("recipe " + id + " did not load" + (conditional ? " (its load conditions failed)" : ""));
        }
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
                case "block" -> {
                    if (isString(v) && v.getAsString().contains(":")) {
                        registered(BuiltInRegistries.BLOCK, v.getAsString(), "block");
                    }
                }
                case "entity_type" -> {
                    if (isString(v)) {
                        registered(BuiltInRegistries.ENTITY_TYPE, v.getAsString(), "entity type");
                    }
                }
                case "tag" -> {
                    if (inRecipe && isString(v)) {
                        tagExists(BuiltInRegistries.ITEM, v.getAsString(), "item tag");
                    }
                }
                case "enchantment" -> {
                    if (isString(v) && v.getAsString().contains(":")) {
                        registered(server.registryAccess().registryOrThrow(Registries.ENCHANTMENT), v.getAsString(), "enchantment");
                    }
                }
                default -> {
                }
            }
            scan(v);
        }
    }

    private void registered(Registry<?> registry, String id, String what) {
        if (id.startsWith("#")) {
            tagExists(registry, id.substring(1), what + " tag");
            return;
        }
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !registry.containsKey(rl)) {
            report("unknown " + what + " " + id);
        }
    }

    private <T> void tagExists(Registry<T> registry, String id, String what) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || registry.getTag(TagKey.create(registry.key(), rl)).isEmpty()) {
            report("unknown " + what + " " + id);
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
