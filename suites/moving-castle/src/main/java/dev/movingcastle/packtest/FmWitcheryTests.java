package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The original Forbidden Magic's one Witchery hook (DarkAspects.java:180): the mob witchery.demon carries NETHER 8, which
 * is infernus 20 here. With the Witchery remake absent the entry is skipped by its mod_loaded condition. Batch
 * {@code fm_witchery}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmWitcheryTests {
    private FmWitcheryTests() {
    }

    @GameTest(template = "empty", batch = "fm_witchery")
    public static void demon_has_infernus(GameTestHelper helper) {
        if (!ModList.get().isLoaded("witchery")) {
            System.out.println("[fm_witchery] witchery not loaded: demon aspect check skipped");
            helper.succeed();
            return;
        }
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("witchery", "demon"));
        if (type.isEmpty()) {
            helper.fail("witchery:demon is not a registered entity type");
            return;
        }
        AspectList list = type.get().builtInRegistryHolder().getData(AspectDataMaps.ENTITY_ASPECTS);
        // infernus maps to thaumadditions:infernum on the host (see TtAspects); the data map uses the mapped id.
        ResourceKey<IAspect> key = ResourceKey.create(IAspect.REGISTRY_KEY,
                ResourceLocation.fromNamespaceAndPath("thaumadditions", "infernum"));
        int amount = list == null ? 0 : list.amountOf(key, helper.getLevel().registryAccess());
        if (amount != 20) {
            helper.fail("witchery:demon infernus/infernum amount " + amount + " (expected 20), list " + list);
        } else {
            helper.succeed();
        }
    }
}
