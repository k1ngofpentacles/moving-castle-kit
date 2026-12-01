package com.example.packtest;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Sample tests for the template mod (mod id {@code examplemod}). They name the mod only by registry id, so they compile
 * without its jar. Copy this class for your own mod: change {@code MOD}, {@code ITEM} and the batch prefix.
 * Batch names start with the mod id, so {@code run.py --batch examplemod_} runs exactly these.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)   // template "empty" is packtest:empty (data/packtest/structure/empty.nbt)
public final class ExampleModTests {
    private static final String MOD = "examplemod";
    private static final String ITEM = MOD + ":example_item";

    private ExampleModTests() {
    }

    /** The item is registered, and has a name in en_us. */
    @GameTest(template = "empty", batch = "examplemod_registry")
    public static void examplemod_item_registered_and_named(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Item item = TestSupport.itemOrNull(ITEM);
        if (item == null) {
            problems.add(ITEM + " is not registered");
        } else {
            String key = item.getDescriptionId();
            if (!key.equals("item.examplemod.example_item")) {
                problems.add("description id is " + key + ", expected item.examplemod.example_item");
            }
            var keys = TestSupport.langKeys(MOD);
            if (keys.isEmpty()) {
                problems.add("no en_us.json found for " + MOD + " (nothing to compare against)");
            } else if (!keys.contains(key)) {
                problems.add("en_us.json has no key " + key);
            }
        }
        TestSupport.done(helper, problems);
    }

    /** A stack put in a chest block is still there next tick (the world, block entities and items work at all). */
    @GameTest(template = "empty", batch = "examplemod_chest")
    public static void examplemod_item_stays_in_chest(GameTestHelper helper) {
        ItemStack stack = TestSupport.item(ITEM);
        if (stack.isEmpty()) {
            helper.fail(ITEM + " is not registered");
            return;
        }
        stack.setCount(3);
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, Blocks.CHEST);
        if (!(helper.getBlockEntity(pos) instanceof ChestBlockEntity chest)) {
            helper.fail("no chest block entity at " + pos);
            return;
        }
        chest.setItem(0, stack);
        helper.runAfterDelay(1, () -> {
            ItemStack now = ((ChestBlockEntity) helper.getBlockEntity(pos)).getItem(0);
            List<String> problems = new ArrayList<>();
            if (now.isEmpty()) {
                problems.add("slot 0 of the chest is empty one tick after the item was put there");
            } else if (!now.is(stack.getItem()) || now.getCount() != 3) {
                problems.add("slot 0 holds " + now + ", expected 3 x " + ITEM);
            }
            TestSupport.done(helper, problems);
        });
    }
}
