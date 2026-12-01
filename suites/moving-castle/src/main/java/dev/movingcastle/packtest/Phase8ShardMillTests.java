package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.item.ShardKind;
import dev.movingcastle.thaumicconcilium.item.ShardMill;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 8-3: the Balanced Shard (Thaumic Horizons, tag c:balanced_shards) is a Greatwood Shard Mill choice again. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase8ShardMillTests {
    private Phase8ShardMillTests() {
    }

    /** The shard is on the Greatwood list (not the Silverwood one), matches by tag only, and loads into the mill; gluttony stays out. */
    @GameTest(template = "empty")
    public static void shard_mill_balanced(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Item shardItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumichorizons:balanced_shard"));
        if (shardItem == net.minecraft.world.item.Items.AIR) {
            problems.add("thaumichorizons:balanced_shard is not registered");
        } else {
            ItemStack shard = new ItemStack(shardItem);
            if (!shard.is(ShardKind.BALANCED_TAG)) {
                problems.add("the balanced shard is not in c:balanced_shards");
            }
            if (!ShardKind.BALANCED.matches(shard)) {
                problems.add("ShardKind.BALANCED does not match the balanced shard");
            }
            if (ShardKind.BALANCED.matches(new ItemStack(net.minecraft.world.item.Items.DIAMOND))) {
                problems.add("ShardKind.BALANCED matches a diamond");
            }
            for (ShardKind other : ShardKind.values()) {
                if (other != ShardKind.BALANCED && other.matches(shard)) {
                    problems.add(other + " matches the balanced shard");
                }
            }
            if (!ShardKind.GREATWOOD.contains(ShardKind.BALANCED) || ShardKind.SILVERWOOD.contains(ShardKind.BALANCED)) {
                problems.add("the balanced shard belongs on the Greatwood mill only");
            }
            // Load it: open lid, empty, the balanced shard selected, shard in the inventory.
            ServerPlayer player = TestSupport.player(helper, "p83");
            ShardMill mill = TCItems.SHARD_MILL.get();
            int index = ShardKind.GREATWOOD.indexOf(ShardKind.BALANCED);
            ItemStack stack = new ItemStack(mill);
            stack.set(dev.movingcastle.thaumicconcilium.registry.TCDataComponents.MILL_STATE.get(),
                    new ShardMill.State(true, index, -1, 0));
            player.getInventory().items.set(0, shard.copy());
            mill.finishUsingItem(stack, helper.getLevel(), player);
            ShardMill.State s = ShardMill.state(stack);
            if (s.loaded() != ShardKind.BALANCED.ordinal() || s.amount() != ShardMill.LOAD) {
                problems.add("the mill did not load the balanced shard: " + s);
            }
            if (!player.getInventory().items.get(0).isEmpty()) {
                problems.add("loading did not consume the shard");
            }
        }
        if (ShardKind.SILVERWOOD.size() != 7 || ShardKind.GREATWOOD.size() != 7) {
            problems.add("mill lists should hold 7 shards each (gluttony stays out)");
        }
        TestSupport.done(helper, problems);
    }
}
