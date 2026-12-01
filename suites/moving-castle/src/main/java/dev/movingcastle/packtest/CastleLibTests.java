package dev.movingcastle.packtest;

import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Castle Lib L-1 part B: the creature-cell parser ({@code dev.movingcastle.castlelib.construct.EntityCellSpec}, common code).
 * The mod is reached by reflection so this module compiles without the castlelib jar on its classpath (the shared build.gradle
 * lists no castlelib jar); the record accessors are read the same way.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class CastleLibTests {
    private static final String BATCH = "castlelib_";
    private static final String CLS = "dev.movingcastle.castlelib.construct.EntityCellSpec";

    @SuppressWarnings("unchecked")
    private static Optional<Object> parse(String s) throws Exception {
        Method m = Class.forName(CLS).getMethod("parse", String.class);
        return (Optional<Object>) m.invoke(null, s);
    }

    private static Object get(Object spec, String accessor) throws Exception {
        return spec.getClass().getMethod(accessor).invoke(spec);
    }

    private static void check(GameTestHelper helper, boolean ok, String what) {
        if (!ok) helper.fail(what);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_parses_plain_entity(GameTestHelper helper) throws Exception {
        Optional<Object> o = parse("entity:minecraft:zombie");
        check(helper, o.isPresent(), "plain entity cell did not parse");
        Object s = o.get();
        check(helper, ResourceLocation.parse("minecraft:zombie").equals(get(s, "id")), "id " + get(s, "id"));
        check(helper, (Float) get(s, "scale") == 1.0F, "default scale " + get(s, "scale"));
        check(helper, (Float) get(s, "yaw") == 0.0F, "default yaw " + get(s, "yaw"));
        check(helper, get(s, "nbt") == null, "default nbt not null");
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_parses_settings(GameTestHelper helper) throws Exception {
        Optional<Object> o = parse("entity:minecraft:pig|scale=0.8|yaw=45");
        check(helper, o.isPresent(), "settings cell did not parse");
        check(helper, (Float) get(o.get(), "scale") == 0.8F, "scale " + get(o.get(), "scale"));
        check(helper, (Float) get(o.get(), "yaw") == 45.0F, "yaw " + get(o.get(), "yaw"));
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_parses_nbt_last(GameTestHelper helper) throws Exception {
        Optional<Object> o = parse("entity:minecraft:pig|scale=2|nbt={Saddle:1b,CustomName:'\"a|b\"'}");
        check(helper, o.isPresent(), "nbt cell did not parse");
        check(helper, (Float) get(o.get(), "scale") == 2.0F, "scale before nbt " + get(o.get(), "scale"));
        CompoundTag tag = (CompoundTag) get(o.get(), "nbt");
        check(helper, tag != null && tag.getBoolean("Saddle"), "Saddle missing: " + tag);
        check(helper, tag.getString("CustomName").contains("a|b"), "bar inside string lost: " + tag);
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_rejects_bad_specs(GameTestHelper helper) throws Exception {
        String[] bad = {
                "entity:notanid",
                "entity:Bad Id:x",
                "entity:minecraft:pig|scale=abc",
                "entity:minecraft:pig|scale=NaN",
                "entity:minecraft:pig|color=red",
                "entity:minecraft:pig|scale",
                "entity:minecraft:pig|nbt={Saddle:",
        };
        for (String s : bad) check(helper, parse(s).isEmpty(), "should be rejected: " + s);
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_items_are_not_entity_cells(GameTestHelper helper) throws Exception {
        Method is = Class.forName(CLS).getMethod("isEntityCell", String.class);
        for (String s : new String[] {"minecraft:stone", "#minecraft:logs", ""}) {
            check(helper, !(Boolean) is.invoke(null, s), "item cell taken as entity: '" + s + "'");
            check(helper, parse(s).isEmpty(), "item cell parsed as entity: '" + s + "'");
        }
        check(helper, (Boolean) is.invoke(null, "entity:minecraft:zombie"), "entity cell not recognised");
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_entity_ids_resolve(GameTestHelper helper) throws Exception {
        Optional<Object> o = parse("entity:minecraft:zombie");
        check(helper, o.isPresent(), "zombie did not parse");
        ResourceLocation id = (ResourceLocation) get(o.get(), "id");
        check(helper, BuiltInRegistries.ENTITY_TYPE.containsKey(id), id + " is not an entity type");
        check(helper, !BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse("minecraft:not_a_mob")), "baseline: not_a_mob exists");
        helper.succeed();
    }

    private static final String BACKDROP = "dev.movingcastle.castlelib.background.ResearchBackdrop";
    private static final String BACKGROUNDS = "dev.movingcastle.castlelib.background.ResearchBackgrounds";

    private static Method method(GameTestHelper helper, String cls, String name, Class<?>... args) {
        try {
            return Class.forName(cls).getMethod(name, args);
        } catch (ReflectiveOperationException e) {
            helper.fail("missing " + cls + "." + name + ": " + e);
            throw new IllegalStateException(e);
        }
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_research_backdrop_shows_one_clamped_copy(GameTestHelper helper) throws Exception {
        Method span = method(helper, BACKDROP, "span", int.class, int.class, int.class);
        Method pan = method(helper, BACKDROP, "pan", int.class, int.class, int.class, float.class);
        Method start = method(helper, BACKDROP, "start", float.class, float.class);
        java.util.List<String> problems = new java.util.ArrayList<>();
        int[][] rects = {{452, 252}, {612, 352}, {1224, 704}};
        float[] zooms = {0.5F, 1.0F, 2.0F};
        int left = -300;
        int right = 500;
        for (int i = 0; i < rects.length; i++) {
            int w = rects[i][0];
            int h = rects[i][1];
            float z = zooms[i];
            float fw = (Float) span.invoke(null, w, w, h);
            float fh = (Float) span.invoke(null, h, w, h);
            if (fw <= 0 || fw > 1 || fh <= 0 || fh > 1 || Math.abs(fw / fh - (float) w / h) > 1.0e-4F) {
                problems.add("span wrong for " + w + "x" + h + ": " + fw + ", " + fh);
            }
            int lo = (int) (left * z);
            int hi = (int) (right * z - 1.0F);
            int[] locs = {lo, hi, (lo + hi) / 2, lo - 500, hi + 500};
            for (int loc : locs) {
                float t = (Float) pan.invoke(null, loc, left, right, z);
                float u0 = (Float) start.invoke(null, t, fw);
                float v0 = (Float) start.invoke(null, t, fh);
                if (u0 < 0 || u0 + fw > 1.0001F || v0 < 0 || v0 + fh > 1.0001F) {
                    problems.add("window outside the texture at " + w + "x" + h + " zoom " + z + " loc " + loc);
                }
                if (loc <= lo && u0 != 0.0F) problems.add("not at the left edge at lo, " + w + "x" + h);
                if (loc >= hi && Math.abs(u0 + fw - 1.0F) > 1.0e-4F) problems.add("not at the right edge at hi, " + w + "x" + h);
            }
            if ((Float) pan.invoke(null, 5, 10, 10, z) != 0.5F) problems.add("degenerate range is not centred, zoom " + z);
        }
        check(helper, problems.isEmpty(), String.join("; ", problems));
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static java.util.List<ResourceLocation> parseReg(GameTestHelper helper, String json) throws Exception {
        Method m = method(helper, BACKGROUNDS, "parse", com.google.gson.JsonElement.class, String.class);
        return (java.util.List<ResourceLocation>) m.invoke(null, com.google.gson.JsonParser.parseString(json), "castlelib_test");
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_registration_file_parses_good_ids_and_skips_bad_ones(GameTestHelper helper) throws Exception {
        var both = parseReg(helper, "{\"textures\":[\"a:b.png\",\"c:textures/d.png\"]}");
        check(helper, both.equals(java.util.List.of(ResourceLocation.parse("a:b.png"), ResourceLocation.parse("c:textures/d.png"))),
                "good list: " + both);
        var mixed = parseReg(helper, "{\"textures\":[\"Not Valid!\",\"a:b.png\"]}");
        check(helper, mixed.equals(java.util.List.of(ResourceLocation.parse("a:b.png"))), "bad id not skipped: " + mixed);
        check(helper, parseReg(helper, "{}").isEmpty(), "{} not empty");
        check(helper, parseReg(helper, "{\"textures\":\"x\"}").isEmpty(), "string textures not empty");
        check(helper, parseReg(helper, "[\"a:b.png\"]").isEmpty(), "array root not empty");
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_runtime_registration_survives_a_rebuild(GameTestHelper helper) throws Exception {
        Method register = method(helper, BACKGROUNDS, "register", ResourceLocation.class);
        Method rebuild = method(helper, BACKGROUNDS, "rebuild", java.util.Collection.class);
        Method is = method(helper, BACKGROUNDS, "isRegistered", ResourceLocation.class);
        ResourceLocation x = ResourceLocation.parse("castlelib_test:textures/none.png");
        ResourceLocation never = ResourceLocation.parse("castlelib_test:textures/never.png");
        register.invoke(null, x);
        rebuild.invoke(null, java.util.List.<ResourceLocation>of());
        check(helper, (Boolean) is.invoke(null, x), "runtime registration lost on rebuild");
        check(helper, !(Boolean) is.invoke(null, never), "unregistered texture reported registered");
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void castlelib_loaded_and_required_config(GameTestHelper helper) {
        check(helper, ModList.get().isLoaded("castlelib"), "castlelib not loaded");
        helper.succeed();
    }
}
