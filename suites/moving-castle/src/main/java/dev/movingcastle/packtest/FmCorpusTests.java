package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Forbidden Magic's Corpus aspect (TC4's flesh: death + beast): it loads with its two components, rotten flesh, bone
 * and raw pork carry it in the base aspect data map (a direct item entry must beat the host's {@code #c:bones} tag
 * entry), and Luxuria is built from it. Batch {@code fm_corpus}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmCorpusTests {
    private FmCorpusTests() {
    }

    private static ResourceKey<IAspect> key(String ns, String path) {
        return ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    private static int amount(GameTestHelper helper, Item item, ResourceKey<IAspect> aspect) {
        AspectList list = item.builtInRegistryHolder().getData(AspectDataMaps.BASE_ASPECTS);
        return list == null ? 0 : list.amountOf(aspect, helper.getLevel().registryAccess());
    }

    @GameTest(template = "empty", batch = "fm_corpus")
    public static void corpus_aspect_and_items(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var registry = helper.getLevel().registryAccess().registryOrThrow(IAspect.REGISTRY_KEY);
        var corpus = registry.get(key("forbiddenmagic", "corpus").location());
        var luxuria = registry.get(key("forbiddenmagic", "luxuria").location());
        if (corpus == null) {
            problems.add("forbiddenmagic:corpus is not registered");
        } else {
            List<String> parts = corpus.components().stream()
                    .map(h -> h.unwrapKey().map(k -> k.location().toString()).orElse("?")).sorted().toList();
            if (!parts.equals(List.of("thaumaturge:bestia", "thaumaturge:mortuus"))) {
                problems.add("corpus components " + parts);
            }
            if (corpus.color() != 15615885) {
                problems.add("corpus colour " + corpus.color());
            }
        }
        if (luxuria != null) {
            List<String> parts = luxuria.components().stream()
                    .map(h -> h.unwrapKey().map(k -> k.location().toString()).orElse("?")).sorted().toList();
            if (!parts.equals(List.of("forbiddenmagic:corpus", "thaumaturge:desiderium"))) {
                problems.add("luxuria components " + parts);
            }
        }
        ResourceKey<IAspect> corpusKey = key("forbiddenmagic", "corpus");
        if (amount(helper, Items.ROTTEN_FLESH, corpusKey) != 5) {
            problems.add("rotten flesh corpus " + amount(helper, Items.ROTTEN_FLESH, corpusKey));
        }
        if (amount(helper, Items.ROTTEN_FLESH, key("thaumaturge", "victus")) != 0) {
            problems.add("rotten flesh still has victus");
        }
        if (amount(helper, Items.BONE, corpusKey) != 3) {
            problems.add("bone corpus " + amount(helper, Items.BONE, corpusKey));
        }
        if (amount(helper, Items.PORKCHOP, corpusKey) != 8 || amount(helper, Items.PORKCHOP, key("thaumaturge", "victus")) != 5) {
            problems.add("raw porkchop corpus " + amount(helper, Items.PORKCHOP, corpusKey) + " victus "
                    + amount(helper, Items.PORKCHOP, key("thaumaturge", "victus")));
        }
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(String.join("; ", problems));
        }
    }
}
