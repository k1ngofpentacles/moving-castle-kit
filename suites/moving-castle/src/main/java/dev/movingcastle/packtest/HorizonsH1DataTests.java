package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.movingcastle.thaumichorizons.entity.IncubatedEgg;
import dev.movingcastle.thaumichorizons.registry.THItems;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H1 cycle 1: research tab entries, crucible recipes and the Incubated Egg. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsH1DataTests {
    private static final String NS = "thaumichorizons";
    private static final String BATCH = "horizons_h1_data";

    private HorizonsH1DataTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    /** entry -> parent ids as shipped. */
    private static final Map<String, List<String>> ENTRIES = new LinkedHashMap<>();

    static {
        ENTRIES.put("alcheponics", List.of("thaumaturge:base_alchemy"));
        ENTRIES.put("alch_incubation", List.of("thaumichorizons:alcheponics"));
        ENTRIES.put("meat_growth", List.of("thaumichorizons:alch_incubation"));
        ENTRIES.put("flesh_leather", List.of("thaumichorizons:meat_growth"));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void research_entries_load_with_parents(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var resources = helper.getLevel().getServer().getResourceManager();
        for (var e : ENTRIES.entrySet()) {
            var res = resources.getResource(id("thaumaturge/research_entry/" + e.getKey() + ".json"));
            if (res.isEmpty()) {
                problems.add("research entry " + e.getKey() + " is not loaded");
                continue;
            }
            try (var in = new InputStreamReader(res.get().open())) {
                JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
                if (!json.get("category").getAsString().equals("thaumichorizons:horizons")) {
                    problems.add(e.getKey() + " is not in the horizons tab");
                }
                List<String> parents = new ArrayList<>();
                json.getAsJsonArray("parents").forEach(p -> parents.add(p.getAsString()));
                if (!parents.equals(e.getValue())) {
                    problems.add(e.getKey() + " parents " + parents + ", want " + e.getValue());
                }
                if (ENTRIES.containsKey(e.getKey()) && e.getValue().get(0).startsWith("thaumichorizons:")) {
                    String parent = e.getValue().get(0).substring(NS.length() + 1);
                    if (!ENTRIES.containsKey(parent)) {
                        problems.add(e.getKey() + " has an unknown parent " + parent);
                    }
                }
            } catch (Exception ex) {
                problems.add(e.getKey() + ": " + ex);
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void crucible_recipes_exist_with_right_outputs(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var server = helper.getLevel().getServer();
        Map<String, String> want = new LinkedHashMap<>();
        want.put("alcheponics_wheat", "minecraft:wheat x2");
        want.put("alcheponics_carrot", "minecraft:carrot x2");
        want.put("alcheponics_potato", "minecraft:potato x2");
        want.put("alcheponics_melon", "minecraft:melon x1");
        want.put("alcheponics_pumpkin", "minecraft:pumpkin x1");
        want.put("egg_incubated", "thaumichorizons:egg_incubated x1");
        want.put("meat_growth_porkchop", "minecraft:porkchop x2");
        want.put("meat_growth_beef", "minecraft:beef x2");
        want.put("meat_growth_chicken", "minecraft:chicken x2");
        want.put("flesh_leather_beef", "minecraft:leather x1");
        want.put("flesh_leather_porkchop", "minecraft:leather x1");
        want.put("flesh_leather_rotten_flesh", "minecraft:leather x1");
        want.put("nutrients", "thaumichorizons:nutrients x1");
        for (var e : want.entrySet()) {
            var holder = server.getRecipeManager().byKey(id("crucible/" + e.getKey()));
            if (holder.isEmpty()) {
                problems.add("crucible recipe " + e.getKey() + " is not loaded");
                continue;
            }
            ItemStack out = holder.get().value().getResultItem(server.registryAccess());
            String got = BuiltInRegistries.ITEM.getKey(out.getItem()) + " x" + out.getCount();
            if (!got.equals(e.getValue())) {
                problems.add(e.getKey() + " outputs " + got + ", want " + e.getValue());
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void incubated_egg_hatches_a_baby_chicken(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var level = helper.getLevel();
        ItemStack stack = new ItemStack(THItems.EGG_INCUBATED.get());
        if (stack.getMaxStackSize() != 16) {
            problems.add("stack size " + stack.getMaxStackSize() + ", want 16");
        }
        if (!(stack.getItem() instanceof ProjectileItem)) {
            problems.add("the egg is not a ProjectileItem (dispensers cannot throw it)");
        }
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        IncubatedEgg egg = new IncubatedEgg(level, at.x, at.y, at.z);
        Chicken chick = egg.hatch();
        if (chick == null) {
            problems.add("no chicken was created");
        } else {
            if (!chick.isBaby() || chick.getAge() != -24000) {
                problems.add("chick age " + chick.getAge() + ", want baby at -24000");
            }
            if (chick.isRemoved() || level.getEntity(chick.getUUID()) != chick) {
                problems.add("the chick was not added to the level");
            }
            chick.discard();
        }
        TestSupport.done(helper, problems);
    }
}
