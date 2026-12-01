package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.infernalfurnace.InfernalBonus;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Forbidden Magic 0.2.9 port finish: the SCHOOLS research stub and the emerald ore infernal bonus. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmFinishTests {
    private static final String BATCH = "fm_finish";

    private static ResourceLocation fm(String path) {
        return ResourceLocation.fromNamespaceAndPath("forbiddenmagic", path);
    }

    /** SCHOOLS is loaded and is a parent of BOTANY and BLOODMAGIC (each only where its mod is loaded). */
    @GameTest(template = "empty", batch = BATCH)
    public static void schools_is_parent_of_botany_and_bloodmagic(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var research = helper.getLevel().registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        if (research.get(fm("schools")) == null) {
            problems.add("research forbiddenmagic:schools not loaded");
        }
        int checked = 0;
        for (String[] pair : new String[][]{{"botany", "botania"}, {"bloodmagic", "neovitae"}}) {
            if (!ModList.get().isLoaded(pair[1])) {
                continue;
            }
            IResearchEntry e = research.get(fm(pair[0]));
            if (e == null) {
                problems.add("research " + pair[0] + " missing although " + pair[1] + " is loaded");
                continue;
            }
            checked++;
            if (e.parents().stream().noneMatch(p -> p.id().equals(fm("schools")))) {
                problems.add(pair[0] + " lacks parent forbiddenmagic:schools: " + e.parents());
            }
        }
        if (checked == 0) {
            problems.add("neither Botania nor Neo Vitae is loaded: nothing compared");
        }
        TestSupport.done(helper, problems);
    }

    /** Emerald ore has an infernal bonus of emerald fragments at 0.25; a plain stone has none. */
    @GameTest(template = "empty", batch = BATCH)
    public static void emerald_ore_infernal_bonus(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var list = Items.EMERALD_ORE.builtInRegistryHolder().getData(InfernalBonus.DATA_MAP);
        if (list == null || list.isEmpty()) {
            problems.add("emerald_ore has no infernal bonus");
        } else {
            boolean found = false;
            for (InfernalBonus b : list) {
                boolean names = b.items().stream().anyMatch(h -> h.is(fm("emerald_fragment")));
                if (names && Math.abs(b.chance() - 0.25f) < 1e-6f) {
                    found = true;
                }
            }
            if (!found) {
                problems.add("no bonus naming forbiddenmagic:emerald_fragment at chance 0.25: " + list);
            }
        }
        if (BuiltInRegistries.ITEM.get(fm("emerald_fragment")) == Items.AIR) {
            problems.add("forbiddenmagic:emerald_fragment is not registered");
        }
        var stone = Items.STONE.builtInRegistryHolder().getData(InfernalBonus.DATA_MAP);
        if (stone != null && stone.stream().anyMatch(b -> b.items().stream().anyMatch(h -> h.is(fm("emerald_fragment"))))) {
            problems.add("stone wrongly yields emerald fragments");
        }
        TestSupport.done(helper, problems);
    }
}
