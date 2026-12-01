package dev.movingcastle.packtest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import velrondevs.botania.api.BotaniaCapabilities;
import velrondevs.botania.api.mana.ManaItem;

/**
 * Every Botania (Revived) type the tests touch, kept out of the test classes so they still load without Botania.
 * Only call it after checking {@code ModList.get().isLoaded("botania")}.
 */
final class BotaniaAccess {
    private BotaniaAccess() {
    }

    /** A Mana Tablet filled to its maximum. */
    static ItemStack fullTablet() {
        ItemStack tablet = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("botania", "mana_tablet")));
        ManaItem mana = tablet.getCapability(BotaniaCapabilities.MANA_ITEM);
        if (mana != null) {
            mana.addMana(mana.getMaxMana());
        }
        return tablet;
    }

    static int mana(ItemStack stack) {
        ManaItem mana = stack.getCapability(BotaniaCapabilities.MANA_ITEM);
        return mana == null ? -1 : mana.getMana();
    }
}
