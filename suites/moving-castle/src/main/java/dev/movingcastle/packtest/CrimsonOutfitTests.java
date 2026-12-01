package dev.movingcastle.packtest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.world.CrimsonOutfits;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 0.16.0: the crimson outfits of our cult mobs (data tables, Armor Series and host armour, host cultists untouched). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class CrimsonOutfitTests {
    private static final String BATCH = "crimson_outfits";
    private static final String[] TABLES = {"crimson_paladin", "crimson_archer", "crimson_ranger", "crimson_cultist"};
    private static final String[] KEYS = {"head", "chest", "legs", "feet"};
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private CrimsonOutfitTests() {
    }

    private static <T extends Mob> T place(ServerLevel level, EntityType<T> type, Vec3 at) {
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        T mob = type.create(level);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null);
        level.addFreshEntity(mob);
        return mob;
    }

    private static String id(Mob mob, EquipmentSlot slot) {
        var stack = mob.getItemBySlot(slot);
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Every item id in the generated tables resolves, and each table's weight is half host, half Armor Series. */
    @GameTest(template = "empty", batch = BATCH)
    public static void outfit_tables_resolve_and_split(GameTestHelper helper) throws Exception {
        List<String> problems = new ArrayList<>();
        var manager = helper.getLevel().getServer().getResourceManager();
        for (String name : TABLES) {
            var res = manager.getResource(ThaumicConcilium.id("crimson_outfits/" + name + ".json"));
            if (res.isEmpty()) {
                problems.add("no table " + name);
                continue;
            }
            int host = 0, series = 0, count = 0;
            try (Reader in = res.get().openAsReader()) {
                for (JsonElement el : JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("outfits")) {
                    var o = el.getAsJsonObject();
                    count++;
                    int weight = o.get("weight").getAsInt();
                    String source = o.get("source").getAsString();
                    if (source.equals("host")) {
                        host += weight;
                    } else if (source.equals("armor_series")) {
                        series += weight;
                    } else {
                        problems.add(name + " has source " + source);
                    }
                    for (String key : KEYS) {
                        String item = o.get(key).getAsString();
                        if (!item.isEmpty() && BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(item)).isEmpty()) {
                            problems.add(name + " " + key + " is unknown: " + item);
                        }
                        if (source.equals("armor_series") && !item.isEmpty() && !item.startsWith("armor_series__crimson_cult_:")) {
                            problems.add(name + " armor_series outfit holds " + item);
                        }
                    }
                }
            }
            if (host != series || host + series != 100) {
                problems.add(name + " weights: host " + host + ", armor series " + series + " (expected 50 and 50)");
            }
            if (CrimsonOutfits.table(name).size() != count) {
                problems.add(name + ": " + CrimsonOutfits.table(name).size() + " of " + count + " outfits loaded");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Our three cult mobs spawn in a whole outfit from their own table, and both sources show up. */
    @GameTest(template = "empty", batch = BATCH)
    public static void our_cult_mobs_wear_table_outfits(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        List<EntityType<? extends Mob>> types = List.of(TCEntities.CRIMSON_PALADIN.get(), TCEntities.CRIMSON_ARCHER.get(), TCEntities.CRIMSON_RANGER.get());
        for (EntityType<? extends Mob> type : types) {
            Mob first = place(level, type, at);
            String name = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
            Set<String> sources = new HashSet<>();
            int n = 0;
            Mob mob = first;
            for (int i = 0; i < 40; i++) {
                if (i > 0) {
                    mob = place(level, type, at);
                }
                Mob m = mob;
                boolean ok = CrimsonOutfits.table(name).stream().anyMatch(o -> {
                    for (int s = 0; s < 4; s++) {
                        String want = o.pieces()[s] == null ? "" : BuiltInRegistries.ITEM.getKey(o.pieces()[s]).toString();
                        if (!want.equals(id(m, SLOTS[s]))) {
                            return false;
                        }
                    }
                    sources.add(o.source());
                    return true;
                });
                if (!ok) {
                    problems.add(name + " spawned in no table outfit: " + id(m, EquipmentSlot.HEAD) + ", " + id(m, EquipmentSlot.CHEST)
                            + ", " + id(m, EquipmentSlot.LEGS) + ", " + id(m, EquipmentSlot.FEET));
                }
                n++;
                if (i % 8 == 7) {
                    org.slf4j.LoggerFactory.getLogger("packtest").info("Pack test: {} {} outfits checked", n, name);
                }
                m.discard();
            }
            if (sources.size() != 2) {
                problems.add(name + " spawns showed sources " + sources + " in 40 spawns, expected host and armor_series");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The Pontifex and the host's own cultists keep their look: no Armor Series piece, nothing of ours. */
    @GameTest(template = "empty", batch = BATCH)
    public static void host_cultists_and_pontifex_unchanged(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        List<EntityType<? extends Mob>> types = List.of(TTEntities.CULTIST_KNIGHT.get(), TTEntities.CULTIST_CLERIC.get(), TTEntities.CULTIST_RANGER.get(),
                TCEntities.CRIMSON_PONTIFEX.get());
        for (EntityType<? extends Mob> type : types) {
            String name = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
            for (int i = 0; i < 12; i++) {
                Mob m = place(level, type, at);
                for (EquipmentSlot slot : SLOTS) {
                    String item = id(m, slot);
                    if (item.startsWith("armor_series__crimson_cult_:") || item.equals("thaumicconcilium:gilded_crimson_helm")) {
                        problems.add(name + " wears " + item);
                    }
                }
                m.discard();
            }
        }
        TestSupport.done(helper, problems);
    }
}
