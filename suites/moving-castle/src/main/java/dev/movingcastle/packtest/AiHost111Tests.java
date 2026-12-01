package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Aspect Interpreter against Thaumaturge 1.1.1's new hand-written entries (cobblestone, obsidian tile and totem, Dynamic Trees
 * branches): the interpreter leaves them exactly as written and still covers the items around them.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class AiHost111Tests {
    private static final String BATCH = "ai_host111";
    private static final Logger LOG = LoggerFactory.getLogger("packtest");

    private AiHost111Tests() {
    }

    private static Map<String, Integer> aspects(String id) {
        Map<String, Integer> out = new TreeMap<>();
        AspectList list = AspectIndexAccess.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
        list.entries().forEach(e -> out.put(e.aspect().unwrapKey().orElseThrow().location().getPath(), e.amount()));
        return out;
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void new_host_entries_come_through_as_written(GameTestHelper helper) {
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (aspects("minecraft:stone").isEmpty()) {
                        throw new GameTestAssertException("waiting for Thaumaturge's aspect index");
                    }
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    Map<String, Integer> obsidian = Map.of("terra", 5, "ignis", 5, "tenebrae", 5);
                    Map<String, Map<String, Integer>> written = Map.of(
                            "minecraft:cobblestone", Map.of("terra", 5, "perditio", 1),
                            "thaumaturge:obsidian_tile", obsidian,
                            "thaumaturge:obsidian_totem", obsidian,
                            "dynamictrees:oak_branch", Map.of("herba", 20, "victus", 5));
                    written.forEach((id, expected) -> {
                        if (!aspects(id).equals(expected)) {
                            problems.add(id + " is " + aspects(id) + ", the host writes " + expected);
                        }
                    });
                    for (String id : List.of("minecraft:cobblestone_stairs", "minecraft:mossy_cobblestone", "minecraft:furnace",
                            "dynamictrees:oak_seed", "dynamictrees:dendro_potion", "dynamictrees:staff")) {
                        Map<String, Integer> got = aspects(id);
                        LOG.info("Pack test: aspects of {}: {}", id, got);
                        int total = got.values().stream().mapToInt(Integer::intValue).sum();
                        if (got.isEmpty() || total > 100) {
                            problems.add(id + " has " + got + " (total " + total + ")");
                        }
                    }
                    TestSupport.done(helper, problems);
                })
                .thenSucceed();
    }
}
