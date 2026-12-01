package dev.movingcastle.packtest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.movingcastle.thaumicbases.ThaumicBases;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases audio hygiene (launch sweep step 3): every {@code sounds.json} event has a subtitle whose key is in
 * {@code en_us.json}, every sound file it names is in the jar, every event is registered, and every registered
 * {@code thaumicbases} sound event has a {@code sounds.json} entry. Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesAudioTests {
    private static final String NS = "thaumicbases";

    private BasesAudioTests() {
    }

    private static String read(String path) throws Exception {
        try (InputStream in = ThaumicBases.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException(path + " is not in the jar");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static boolean exists(String path) throws Exception {
        try (InputStream in = ThaumicBases.class.getResourceAsStream(path)) {
            return in != null;
        }
    }

    /** U-2 part 4: the 18 cast accent and channel bed events are registered, non-streamed, resolve to jar files, and have subtitle lang. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_u2_cast_sounds_registered(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        try {
            JsonObject sounds = JsonParser.parseString(read("/assets/" + NS + "/sounds.json")).getAsJsonObject();
            JsonObject lang = JsonParser.parseString(read("/assets/" + NS + "/lang/en_us.json")).getAsJsonObject();
            String[] tunes = {"simple", "knowledge", "calming", "electric", "resistance", "buffing", "confusion", "growth", "love"};
            for (String kind : new String[] {"cast", "channel"}) {
                for (String tune : tunes) {
                    String event = "guitar." + kind + "." + tune;
                    if (!BuiltInRegistries.SOUND_EVENT.containsKey(ResourceLocation.fromNamespaceAndPath(NS, event))) {
                        problems.add(event + " is not registered");
                    }
                    if (!sounds.has(event)) {
                        problems.add(event + " is not in sounds.json");
                        continue;
                    }
                    JsonObject def = sounds.getAsJsonObject(event);
                    JsonObject s = def.getAsJsonArray("sounds").get(0).getAsJsonObject();
                    if (!s.get("name").getAsString().equals(NS + ":guitar/" + kind + "/" + tune)) {
                        problems.add(event + " names " + s.get("name").getAsString());
                    }
                    if (s.has("stream") && s.get("stream").getAsBoolean()) {
                        problems.add(event + " is streamed");
                    }
                    if (!exists("/assets/" + NS + "/sounds/guitar/" + kind + "/" + tune + ".ogg")) {
                        problems.add(event + ": file is not in the jar");
                    }
                    String key = def.has("subtitle") ? def.get("subtitle").getAsString() : "";
                    if (!lang.has(key) || lang.get(key).getAsString().isBlank()) {
                        problems.add(event + ": subtitle lang " + key + " missing");
                    }
                }
            }
        } catch (Exception ex) {
            problems.add("could not read: " + ex);
        }
        if (!problems.isEmpty()) {
            helper.fail(String.join("; ", problems));
        }
        helper.succeed();
    }

    @GameTest(batch = "bases_", template = "empty")
    public static void bases_sounds_have_subtitles(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        try {
            JsonObject sounds = JsonParser.parseString(read("/assets/" + NS + "/sounds.json")).getAsJsonObject();
            JsonObject lang = JsonParser.parseString(read("/assets/" + NS + "/lang/en_us.json")).getAsJsonObject();
            if (sounds.isEmpty()) {
                problems.add("sounds.json has no events");
            }
            for (Map.Entry<String, JsonElement> e : sounds.entrySet()) {
                String event = e.getKey();
                JsonObject def = e.getValue().getAsJsonObject();
                if (!def.has("subtitle")) {
                    problems.add(event + " has no subtitle");
                } else {
                    String key = def.get("subtitle").getAsString();
                    if (!key.startsWith("subtitles." + NS + ".")) {
                        problems.add(event + ": subtitle key " + key + " is not under subtitles." + NS + ".");
                    }
                    if (!lang.has(key) || lang.get(key).getAsString().isBlank()) {
                        problems.add(event + ": subtitle key " + key + " is missing from en_us.json");
                    }
                }
                for (JsonElement s : def.getAsJsonArray("sounds")) {
                    String name = s.isJsonObject() ? s.getAsJsonObject().get("name").getAsString() : s.getAsString();
                    boolean isEvent = s.isJsonObject() && s.getAsJsonObject().has("type")
                            && "event".equals(s.getAsJsonObject().get("type").getAsString());
                    if (isEvent) {
                        continue;
                    }
                    ResourceLocation file = ResourceLocation.parse(name);
                    if (!exists("/assets/" + file.getNamespace() + "/sounds/" + file.getPath() + ".ogg")) {
                        problems.add(event + ": sound file " + name + ".ogg is not in the jar");
                    }
                }
                if (!BuiltInRegistries.SOUND_EVENT.containsKey(ResourceLocation.fromNamespaceAndPath(NS, event))) {
                    problems.add(event + " is in sounds.json but not registered");
                }
            }
            for (ResourceLocation id : BuiltInRegistries.SOUND_EVENT.keySet()) {
                if (NS.equals(id.getNamespace()) && !sounds.has(id.getPath())) {
                    problems.add(id + " is registered but has no sounds.json entry");
                }
            }
        } catch (Exception ex) {
            problems.add("could not read the sound or lang files: " + ex);
        }
        if (!problems.isEmpty()) {
            helper.fail(String.join("; ", problems));
        }
        helper.succeed();
    }
}
