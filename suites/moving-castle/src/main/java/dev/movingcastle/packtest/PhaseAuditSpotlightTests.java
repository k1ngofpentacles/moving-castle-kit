package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.spell.delivery.RayDelivery;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.spell.FocusPresets;
import dev.movingcastle.thaumicconcilium.spell.SpellTrees;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Audit fix 0.26.4: the Spotlight reaches 50 blocks like the original. A real cast at 40 and 55 blocks is not practical in
 * a GameTest structure, so these assert the resolved part: hidden, a ray delivery with range 50 and no range setting
 * (which makes {@code RayDelivery.distance} use the codec range), the preset tree using it, and the recipe output.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseAuditSpotlightTests {
    private PhaseAuditSpotlightTests() {
    }

    @GameTest(batch = "concilium_audit_spotlight", template = "empty")
    public static void spotlight_beam_range_50(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var part = Spells.part(level.registryAccess(), SpellTrees.part("spotlight_beam")).orElse(null);
        if (part == null) {
            problems.add("thaumicconcilium:spotlight_beam did not load");
        } else {
            if (!part.hidden()) problems.add("spotlight_beam is not hidden");
            if (!part.settings().isEmpty()) problems.add("spotlight_beam has settings " + part.settings());
            if (!(part.behavior() instanceof RayDelivery ray)) {
                problems.add("spotlight_beam behaviour is " + part.behavior());
            } else if (ray.range() != 50.0) {
                problems.add("spotlight_beam range is " + ray.range());
            }
        }
        Spell spell = FocusPresets.SPOTLIGHT.spell();
        SpellNode origin = spell.root();
        if (origin.children().size() != 1 || !origin.children().get(0).part().equals(SpellTrees.part("spotlight_beam"))) {
            problems.add("Spotlight preset does not use spotlight_beam: " + origin.children());
        } else if (origin.children().get(0).children().size() != 1
                || !origin.children().get(0).children().get(0).part().equals(SpellTrees.part("spotlight"))) {
            problems.add("spotlight_beam does not carry the spotlight effect");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = "concilium_audit_spotlight", template = "empty")
    public static void spotlight_recipe_matches_preset(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var holder = level.getRecipeManager().byKey(ThaumicConcilium.id("infusion/spotlight_focus")).orElse(null);
        if (holder == null || !(holder.value() instanceof InfusionJobRecipe recipe)) {
            problems.add("spotlight infusion recipe is missing");
        } else {
            ItemStack out = recipe.getResultItem(level.registryAccess());
            Spell got = Spells.spellOf(out);
            if (got == null || !got.equals(FocusPresets.SPOTLIGHT.spell())) {
                problems.add("recipe spell " + got + " != preset " + FocusPresets.SPOTLIGHT.spell());
            }
        }
        TestSupport.done(helper, problems);
    }
}
