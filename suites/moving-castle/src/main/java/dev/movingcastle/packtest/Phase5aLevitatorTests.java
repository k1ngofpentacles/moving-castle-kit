package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.block.ArcaneLevitatorBlockEntity;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5a, cycle 5: the Arcane Levitator. The lifter sits at (7, 1, 7) of the big template; its top face is y 2. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5aLevitatorTests {
    private static final String BATCH = "phase5a_levitator";
    private static final BlockPos LIFTER = new BlockPos(7, 1, 7);

    private Phase5aLevitatorTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static ArcaneLevitatorBlockEntity lifter(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, TCBlocks.ARCANE_LEVITATOR.get());
        ArcaneLevitatorBlockEntity be = (ArcaneLevitatorBlockEntity) helper.getBlockEntity(pos);
        be.refresh();
        return be;
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 300)
    public static void levitator_lifts_and_stops(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ArcaneLevitatorBlockEntity be = lifter(helper, LIFTER);
        check(problems, be.height() == 10 && !be.isOff(), "a lone lifter in open air has height " + be.height() + " off " + be.isOff() + ", expected 10 and on");
        Pig pig = helper.spawn(EntityType.PIG, new Vec3(7.5, 2, 7.5));
        ItemEntity item = helper.spawnItem(Items.STICK, 7.5F, 2.2F, 7.5F);
        double pigStart = pig.getY();
        double itemStart = item.getY();
        ItemEntity[] second = new ItemEntity[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(pig.getY() > pigStart + 3.0, "the pig has not risen: " + pig.getY());
            helper.assertTrue(item.getY() > itemStart + 3.0, "the item has not risen: " + item.getY());
        }).thenExecute(() -> {
            pig.discard();
            item.discard();
            // a full block five above the top face: refresh (a far block sends no neighbour update) and the column ends there
            helper.setBlock(new BlockPos(7, 7, 7), Blocks.STONE);
            be.refresh();
            check(problems, be.height() == 5, "with stone 6 above the lifter the height is " + be.height() + ", expected 5");
            second[0] = helper.spawnItem(Items.STICK, 7.5F, 2.2F, 7.5F);
        }).thenIdle(60).thenExecute(() -> {
            double ceiling = helper.absolutePos(new BlockPos(7, 7, 7)).getY();
            check(problems, second[0].getBoundingBox().maxY <= ceiling + 1.0E-6, "the item rose into the stone: top " + second[0].getBoundingBox().maxY + " ceiling " + ceiling);
            check(problems, second[0].getY() > helper.absolutePos(new BlockPos(7, 4, 7)).getY(), "the item did not rise to the end of the column: y " + second[0].getY());
            second[0].discard();
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", batch = BATCH)
    public static void levitator_stack_height(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (int y = 3; y <= 30; y++) {   // the template has a barrier ceiling at y 13: open a shaft above the stack
            helper.setBlock(new BlockPos(7, y, 7), Blocks.AIR);
        }
        ArcaneLevitatorBlockEntity bottom = lifter(helper, LIFTER);
        ArcaneLevitatorBlockEntity top = lifter(helper, LIFTER.above());
        bottom.refresh();
        top.refresh();
        check(problems, top.height() == 20, "a stack of two has height " + top.height() + ", expected 20 (bottom " + bottom.height()
                + ", block at +11: " + helper.getBlockState(LIFTER.above().above(11)) + ", at +12: " + helper.getBlockState(LIFTER.above().above(12)) + ")");
        check(problems, bottom.height() == 0, "the buried lifter has height " + bottom.height() + ", expected 0");
        // negative: a powered lifter below does not count
        helper.setBlock(new BlockPos(8, 1, 7), Blocks.REDSTONE_BLOCK);
        bottom.refresh();
        top.refresh();
        check(problems, bottom.isOff(), "the powered lifter is not off");
        check(problems, top.height() == 10, "a powered lifter below still adds height: " + top.height() + ", expected 10");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 300)
    public static void levitator_redstone_off(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ArcaneLevitatorBlockEntity be = lifter(helper, LIFTER);
        check(problems, !be.isOff(), "starts off");
        // redstone on the block above the lifter counts too
        helper.setBlock(new BlockPos(7, 3, 7), Blocks.REDSTONE_BLOCK);
        be.refresh();
        check(problems, be.isOff(), "redstone above the lifter did not turn it off");
        helper.setBlock(new BlockPos(7, 3, 7), Blocks.AIR);
        be.refresh();
        check(problems, !be.isOff(), "removing the redstone above did not turn it on");
        helper.setBlock(new BlockPos(8, 1, 7), Blocks.REDSTONE_BLOCK);
        be.refresh();
        check(problems, be.isOff(), "redstone beside the lifter did not turn it off");
        ItemEntity item = helper.spawnItem(Items.STICK, 7.5F, 2.2F, 7.5F);
        double start = item.getY();
        helper.startSequence().thenIdle(30).thenExecute(() -> {
            check(problems, item.getY() < start + 0.5, "an item rose from an off lifter: " + (item.getY() - start));
            helper.setBlock(new BlockPos(8, 1, 7), Blocks.AIR);
        }).thenWaitUntil(() -> helper.assertTrue(item.getY() > start + 2.0, "the item did not rise once the lifter was on again: " + (item.getY() - start)))
                .thenExecute(() -> {
                    item.discard();
                    TestSupport.done(helper, problems);
                });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void levitator_sneak_damps_fall(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = TestSupport.player(helper, "levsneak");
        p.setShiftKeyDown(true);
        p.setDeltaMovement(0.0, -1.0, 0.0);
        p.fallDistance = 5.0F;
        ArcaneLevitatorBlockEntity.lift(p);
        check(problems, Math.abs(p.getDeltaMovement().y + 0.9) < 1.0E-6, "a sneaking fall of -1.0 became " + p.getDeltaMovement().y + ", expected -0.9");
        check(problems, p.fallDistance == 0.0F, "fall distance was not reset");
        p.setDeltaMovement(0.0, 0.0, 0.0);
        ArcaneLevitatorBlockEntity.lift(p);
        check(problems, p.getDeltaMovement().y == 0.0, "a sneaking rider at rest was lifted: " + p.getDeltaMovement().y);
        // baseline: not sneaking, lifted 0.1 a tick up to 0.35
        p.setShiftKeyDown(false);
        ArcaneLevitatorBlockEntity.lift(p);
        check(problems, Math.abs(p.getDeltaMovement().y - 0.1) < 1.0E-6, "an upright rider at rest was lifted to " + p.getDeltaMovement().y + ", expected 0.1");
        for (int i = 0; i < 10; i++) {
            ArcaneLevitatorBlockEntity.lift(p);
        }
        check(problems, Math.abs(p.getDeltaMovement().y - 0.35) < 1.0E-6, "the lift speed ended at " + p.getDeltaMovement().y + ", expected 0.35");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void levitator_recipe_output(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(ResourceLocation.parse("thaumicconcilium:arcane_workbench/arcane_levitator"));
        check(problems, holder.isPresent(), "the arcane recipe is missing");
        if (holder.isPresent()) {
            var result = holder.get().value().getResultItem(level.registryAccess());
            check(problems, result.is(TCItems.ARCANE_LEVITATOR.get()) && result.getCount() == 1, "the recipe makes " + result);
        }
        check(problems, new net.minecraft.world.item.ItemStack(TCItems.ARCANE_LEVITATOR.get()).getItem() instanceof net.minecraft.world.item.BlockItem,
                "the item is not a block item");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 100)
    public static void levitator_cache_follows_neighbours(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ArcaneLevitatorBlockEntity be = lifter(helper, LIFTER);
        // no manual refresh from here on: the block's own neighbour update must do it
        helper.startSequence().thenIdle(2).thenExecute(() -> {
            check(problems, be.height() == 10, "start height " + be.height());
            helper.setBlock(new BlockPos(7, 2, 7), Blocks.STONE);
        }).thenExecute(() -> {
            check(problems, be.height() == 0, "a block placed on top left the cached height " + be.height() + ", expected 0");
            helper.setBlock(new BlockPos(7, 2, 7), Blocks.AIR);
        }).thenExecute(() -> {
            check(problems, be.height() == 10, "removing the block left the cached height " + be.height() + ", expected 10");
            TestSupport.done(helper, problems);
        });
    }
}
