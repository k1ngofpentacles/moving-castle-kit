package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.visfox.forbiddenreforged.integration.thaumaturge.TtItems;
import dev.visfox.forbiddenreforged.integration.thaumaturge.TtWands;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.SlotContext;

/** Forbidden Magic against Thaumaturge 1.1.1: the host's {@code addVis} takes whole vis only. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmHost111Tests {
    private static final String BATCH = "fm_host111";

    private FmHost111Tests() {
    }

    private static ItemStack wandShortOf(int centivis) {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(),
                TTWandParts.caps().get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "iron")),
                TTWandParts.rods().get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "greatwood")), false);
        WandVisHelper.fill(wand);
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            WandVisHelper.addRealVis(wand, primal, -centivis, true);
        }
        return wand;
    }

    /** Forbidden Magic's whole-vis recharge and the Collar of Pain's bank both fill a wand's last partial vis. */
    @GameTest(template = "empty", batch = BATCH)
    public static void recharge_and_collar_top_up_the_last_partial_vis(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack wand = wandShortOf(50);
        TtWands tt = TtWands.INSTANCE;
        for (var aspect : tt.primalAspects()) {
            tt.addVis(wand, aspect, 1, true);   // what the rods, the enchantment and the creative wands call
        }
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            if (WandVisHelper.getVis(wand, primal) != WandVisHelper.getMaxVis(wand)) {
                problems.add("addVis left " + primal.location().getPath() + " at " + WandVisHelper.getVis(wand, primal)
                        + " of " + WandVisHelper.getMaxVis(wand));
            }
        }
        ServerPlayer player = TestSupport.player(helper, "fm111collar");
        ItemStack held = wandShortOf(50);
        player.getInventory().setItem(0, held);
        Item collar = BuiltInRegistries.ITEM.stream().filter(i -> i instanceof TtItems.SubCollar).findFirst().orElseThrow();
        ItemStack worn = new ItemStack(collar);
        CustomData.update(DataComponents.CUSTOM_DATA, worn, tag -> {
            CompoundTag bank = new CompoundTag();
            bank.putInt(TTAspects.AER.location().toString(), 300);
            tag.put("forbiddenmagic_collar_vis", bank);
        });
        player.tickCount = 10;
        ((TtItems.SubCollar) collar).curioTick(new SlotContext("necklace", player, 0, false, true), worn);
        int left = worn.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()
                .getCompound("forbiddenmagic_collar_vis").getInt(TTAspects.AER.location().toString());
        if (WandVisHelper.getVis(held, TTAspects.AER) != WandVisHelper.getMaxVis(held) || left != 250) {
            problems.add("the collar left the wand at " + WandVisHelper.getVis(held, TTAspects.AER) + " of "
                    + WandVisHelper.getMaxVis(held) + " with " + left + " banked, expected full and 250");
        }
        TestSupport.done(helper, problems);
    }
}
