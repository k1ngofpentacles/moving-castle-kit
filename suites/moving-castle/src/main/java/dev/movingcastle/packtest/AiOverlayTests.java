package dev.movingcastle.packtest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps;
import com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.content.aspect.AspectIndex;
import com.leclowndu93150.thaumaturge.content.aspect.AspectIndexBuilder;
import com.leclowndu93150.thaumaturge.content.aspect.AspectIndexHolder;
import com.leclowndu93150.thaumaturge.content.aspect.EntityAspects;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Item;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Aspect Interpreter 1.11.0: Thaumaturge's index holds only Thaumaturge's values and the interpreter's own values are an
 * overlay served on top. Proves, in the pack: hand-written items and mobs come out exactly as their data says; no overlay
 * entry is hand-written; the overlay is what lookups return; a fresh Thaumaturge build with the interpreter off equals the
 * live index (so the index, and the cache file it came from, hold none of our values); guessed mobs sit within their threat
 * tier's hand-written ceilings. Writes {@code <game dir>/ai_dump/} (the overlay, the served values, the mob table, the
 * hand-written items and mob stats) for the determinism script and the evaluation notes.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class AiOverlayTests {
    private static final String BATCH = "ai_overlay";
    private static final Logger LOG = LoggerFactory.getLogger("packtest");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private AiOverlayTests() {
    }

    private static Map<String, Integer> map(AspectList list) {
        Map<String, Integer> out = new TreeMap<>();
        if (list != null) list.entries().forEach(e -> out.merge(e.aspect().unwrapKey().orElseThrow().location().toString(), e.amount(), Integer::sum));
        return out;
    }

    /** The interpreter is not on this project's compile path: its public Overlay class is reached by reflection. */
    private static final class Overlay {
        private static final Class<?> C = load();

        private static Class<?> load() {
            try {
                return Class.forName("dev.movingcastle.aspectinterpreter.Overlay");
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
        }

        private static Object call(String name, Class<?>[] types, Object... args) {
            try {
                return C.getMethod(name, types).invoke(null, args);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Overlay." + name + ": " + e, e);
            }
        }

        static int size() { return (int) call("size", new Class<?>[0]); }
        static String json() { return (String) call("json", new Class<?>[0]); }
        static AspectList get(Item item) { return (AspectList) call("get", new Class<?>[]{Item.class}, item); }
        static AspectList rawOf(com.leclowndu93150.thaumaturge.api.aspect.IAspectIndex index, Item item) {
            return (AspectList) call("rawOf", new Class<?>[]{com.leclowndu93150.thaumaturge.api.aspect.IAspectIndex.class, Item.class}, index, item);
        }
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 2400)
    public static void overlay_serves_ours_and_leaves_hand_written_alone(GameTestHelper helper) {
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (Overlay.size() == 0) throw new GameTestAssertException("waiting for the interpreter's overlay");
                    if (map(EntityAspects.of(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("minecraft:arrow")))).isEmpty())
                        throw new GameTestAssertException("waiting for the interpreter's entity table");
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    try {
                        check(helper, problems);
                    } catch (Exception e) {
                        problems.add("the check itself failed: " + e);
                    }
                    TestSupport.done(helper, problems);
                })
                .thenSucceed();
    }

    private static void check(GameTestHelper helper, List<String> problems) throws Exception {
        Path dir = FMLPaths.GAMEDIR.get().resolve("ai_dump");
        Files.createDirectories(dir);
        AspectIndex live = AspectIndexHolder.getConcrete();

        // 1 + 3. items: hand-written untouched; the overlay is what lookups return and holds no hand-written item
        Map<String, Map<String, Integer>> hand = new TreeMap<>();
        Map<String, Map<String, Integer>> served = new TreeMap<>();
        int handChecked = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            AspectList data = item.builtInRegistryHolder().getData(AspectDataMaps.BASE_ASPECTS);
            boolean isHand = data != null && !data.isEmpty();
            AspectList ours = Overlay.get(item);
            Map<String, Integer> lookup = map(AspectIndexAccess.of(item));
            Map<String, Integer> raw = map(Overlay.rawOf(live, item));
            if (isHand) {
                hand.put(id, map(data));
                handChecked++;
                if (ours != null) problems.add("hand-written item " + id + " is in the overlay");
                if (!lookup.equals(raw)) problems.add("hand-written item " + id + " is served " + lookup + ", not Thaumaturge's " + raw);
            }
            if (ours != null) {
                served.put(id, lookup);
                if (!lookup.equals(map(ours))) problems.add("lookup of " + id + " is " + lookup + ", not the overlay's " + map(ours));
                if (map(ours).equals(raw)) problems.add(id + " is in the overlay with the same value as Thaumaturge's");
            } else if (!isHand && !lookup.equals(raw)) {
                problems.add(id + " is served " + lookup + " but is not in the overlay (Thaumaturge: " + raw + ")");
            }
        }
        if (handChecked < 100) problems.add("only " + handChecked + " hand-written items found");

        // 4. Thaumaturge's own index holds none of our values: a fresh build with the interpreter off equals it
        AspectIndex fresh = AspectIndexBuilder.build(helper.getLevel().getServer().getRecipeManager(), helper.getLevel().registryAccess());
        int differing = 0;
        String firstDiff = null;
        for (Item item : BuiltInRegistries.ITEM) {
            Map<String, Integer> a = map(Overlay.rawOf(fresh, item)), b = map(Overlay.rawOf(live, item));
            if (!a.equals(b)) {
                differing++;
                if (firstDiff == null) firstDiff = BuiltInRegistries.ITEM.getKey(item) + ": index " + b + ", fresh Thaumaturge-only build " + a;
            }
        }
        if (differing > 0) problems.add(differing + " items in Thaumaturge's live index differ from a Thaumaturge-only build (first " + firstDiff
                + "): the index holds values that are not Thaumaturge's (an old cache file from an earlier interpreter?)");

        // 2 + 6. mobs: hand-written exactly as data; guessed mobs inside their tier's ceilings
        Class<?> tiers = Class.forName("dev.movingcastle.aspectinterpreter.MobTiers");
        Method tierOf = tiers.getDeclaredMethod("tierOf", EntityType.class);
        tierOf.setAccessible(true);
        Class<?> tierEnum = Class.forName("dev.movingcastle.aspectinterpreter.MobTiers$Tier");
        Method capsOf = tiers.getDeclaredMethod("capsOf", tierEnum);
        capsOf.setAccessible(true);
        Map<String, Map<String, Object>> mobs = new TreeMap<>();
        Map<String, Map<String, Integer>> mobTable = new TreeMap<>();
        int handMobs = 0, guessedMobs = 0, clampedViolations = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            String id = EntityType.getKey(type).toString();
            AspectList data = type.builtInRegistryHolder().getData(AspectDataMaps.ENTITY_ASPECTS);
            Map<String, Integer> lookup = map(EntityAspects.of(type));
            Object tier = tierOf.invoke(null, type);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("category", type.getCategory().getName());
            m.put("hand_written", data != null);
            m.put("hand", map(data));
            m.put("live", lookup);
            m.put("tier", tier.toString());
            m.put("boss_tag", type.is(Tags.EntityTypes.BOSSES));
            double health = 0, attack = 0;
            try {
                if (DefaultAttributes.hasSupplier(type)) {
                    @SuppressWarnings("unchecked")
                    var sup = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
                    health = sup.getBaseValue(Attributes.MAX_HEALTH);
                    if (sup.hasAttribute(Attributes.ATTACK_DAMAGE)) attack = sup.getBaseValue(Attributes.ATTACK_DAMAGE);
                }
            } catch (Throwable ignored) {
            }
            m.put("health", health);
            m.put("attack", attack);
            mobs.put(id, m);
            if (data != null) {
                handMobs++;
                if (!lookup.equals(map(data))) problems.add("hand-written mob " + id + " is served " + lookup + ", not its data " + map(data));
            } else if (!lookup.isEmpty()) {
                guessedMobs++;
                mobTable.put(id, lookup);
                Object caps = capsOf.invoke(null, tier);
                if (caps != null) {
                    Method total = caps.getClass().getDeclaredMethod("total");
                    Method cap = caps.getClass().getDeclaredMethod("cap", String.class);
                    total.setAccessible(true);
                    cap.setAccessible(true);
                    int sum = lookup.values().stream().mapToInt(Integer::intValue).sum();
                    if (sum > (int) total.invoke(caps)) {
                        clampedViolations++;
                        problems.add("guessed mob " + id + " (" + tier + ") totals " + sum + ", above its tier's " + total.invoke(caps));
                    }
                    for (Map.Entry<String, Integer> e : lookup.entrySet())
                        if (e.getValue() > (int) cap.invoke(caps, e.getKey()))
                            problems.add("guessed mob " + id + " (" + tier + ") carries " + e.getKey() + " " + e.getValue() + ", above its tier's " + cap.invoke(caps, e.getKey()));
                }
            }
        }
        if (handMobs < 50) problems.add("only " + handMobs + " hand-written mobs found");

        Files.writeString(dir.resolve("overlay.json"), Overlay.json(), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("served_overlay_items.json"), GSON.toJson(served), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("entity_table.json"), GSON.toJson(mobTable), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("hand_items.json"), GSON.toJson(hand), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("mobs.json"), GSON.toJson(mobs), StandardCharsets.UTF_8);
        LOG.info("Pack test: overlay of {} items; {} hand-written items and {} hand-written mobs untouched; {} guessed mobs inside their tiers ({} violations); {} items differ from a Thaumaturge-only build",
                Overlay.size(), handChecked, handMobs, guessedMobs, clampedViolations, differing);
    }
}
