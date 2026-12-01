package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.recipe.Blueprint;
import com.leclowndu93150.thaumaturge.api.recipe.BlueprintSource;
import com.leclowndu93150.thaumaturge.api.recipe.BlueprintTarget;
import com.leclowndu93150.thaumaturge.api.recipe.DustTriggerInput;
import com.leclowndu93150.thaumaturge.content.recipe.dust.BlueprintCell;
import com.leclowndu93150.thaumaturge.content.recipe.dust.DustTriggerMultiblockRecipe;
import com.leclowndu93150.thaumaturge.content.recipe.dust.RotatedBlueprint;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * Every Salis Mundus multiblock in the pack (Thaumaturge's, its add-ons', ours), built from its own blueprint and
 * triggered the way a player would: the recipe must recognise the structure, and after triggering, every cell with a
 * target must hold it (air, a block, a state). The template is {@code packtest:big}, a 15x12x15 air box.
 * <p>
 * A failure means a blueprint its own recipe can't match (a broken key or pattern) or a formation that leaves the wrong
 * blocks. It doesn't cover what the formed machine then does: add a behaviour test for that.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class MultiblockTests {
    private static final Logger LOG = LogUtils.getLogger();

    private MultiblockTests() {
    }

    private static BlockState sourceState(BlueprintSource source) {
        if (source instanceof BlueprintSource.BlockSource b) {
            return b.block().defaultBlockState();
        }
        if (source instanceof BlueprintSource.StateSource s) {
            return s.state();
        }
        if (source instanceof BlueprintSource.TagSource t) {
            return BuiltInRegistries.BLOCK.getTag(t.tag()).flatMap(set -> set.stream().findFirst())
                    .map(h -> h.value().defaultBlockState()).orElse(Blocks.BARRIER.defaultBlockState());
        }
        return Blocks.BARRIER.defaultBlockState();
    }

    @GameTest(template = "big", timeoutTicks = 6000)
    public static void multiblocks_form(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        List<RecipeHolder<?>> recipes = level.getRecipeManager().getRecipes().stream()
                .filter(h -> h.value() instanceof DustTriggerMultiblockRecipe).toList();
        var blueprints = level.registryAccess().registryOrThrow(Blueprint.REGISTRY_KEY);
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes("packtest-dust".getBytes()), "packtest-dust"));
        com.leclowndu93150.thaumaturge.content.research.ResearchGrants.grantAll(player);
        // One at a time, in the same box: build, trigger, check, clear.
        List<Runnable> steps = new ArrayList<>();
        List<Integer> settle = new ArrayList<>();   // per multiblock: its longest swap delay (part priority) + margin
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        for (RecipeHolder<?> holder : recipes) {
            DustTriggerMultiblockRecipe recipe = (DustTriggerMultiblockRecipe) holder.value();
            Blueprint blueprint = blueprints.get(recipe.blueprintId());
            if (blueprint == null) {
                problems.add(holder.id() + ": blueprint " + recipe.blueprintId() + " is not registered");
                continue;
            }
            if (blueprint.xSize() > 13 || blueprint.ySize() > 10 || blueprint.zSize() > 13) {
                problems.add(holder.id() + ": blueprint larger than the test box; enlarge packtest:big");
                continue;
            }
            List<BlueprintCell> cells = new RotatedBlueprint(blueprint, 0).cells();
            settle.add(cells.stream().mapToInt(c -> c.part().priority()).max().orElse(50) + 20);
            steps.add(() -> {
                // A floor first: falling blocks (anvils) and blocks needing support would otherwise drop.
                for (BlueprintCell cell : cells) {
                    level.setBlock(base.offset(cell.offset().getX(), -1, cell.offset().getZ()), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                for (BlueprintCell cell : cells) {
                    level.setBlock(base.offset(cell.offset()), sourceState(cell.part().source()), Block.UPDATE_CLIENTS);
                }
                BlockPos clicked = cells.stream().filter(c -> !c.part().source().matches(Blocks.AIR.defaultBlockState()))
                        .map(c -> base.offset(c.offset())).findFirst().orElse(base);
                DustTriggerInput input = new DustTriggerInput(new ItemStack(TTItems.SALIS_MUNDUS.get()), level, clicked,
                        level.getBlockState(clicked));
                var placement = recipe.findPlacement(input);
                if (placement == null) {
                    problems.add(holder.id() + ": its own blueprint " + recipe.blueprintId() + " doesn't match when built");
                    return;
                }
                try {
                    recipe.execute(input, player, placement, Direction.UP);
                } catch (Exception e) {
                    problems.add(holder.id() + ": triggering threw " + e);
                }
            });
            steps.add(() -> {
                int wrong = 0;
                String example = null;
                for (BlueprintCell cell : cells) {
                    BlueprintTarget target = cell.part().target();
                    BlockState now = level.getBlockState(base.offset(cell.offset()));
                    boolean ok = switch (target) {
                        case BlueprintTarget.Air a -> now.isAir();
                        case BlueprintTarget.StateTarget s -> now.getBlock() == s.state().getBlock();
                        case BlueprintTarget.BlockTarget b -> now.getBlock() == b.block();
                        default -> true;   // Keep, or an item drop
                    };
                    if (!ok) {
                        wrong++;
                        example = cell.offset() + " is " + now + ", expected " + target;
                    }
                }
                if (wrong > 0) {
                    problems.add(holder.id() + ": after forming, " + wrong + " cells are wrong, e.g. " + example);
                }
                for (BlueprintCell cell : cells) {
                    level.setBlock(base.offset(cell.offset()), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(base.offset(cell.offset().getX(), -1, cell.offset().getZ()), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            });
        }
        int tested = steps.size() / 2;
        int at = 1;
        for (int i = 0; i < tested; i++) {
            helper.runAtTickTime(at, steps.get(2 * i));
            at += settle.get(i);
            helper.runAtTickTime(at, steps.get(2 * i + 1));
            at += 5;
        }
        final int end = at + 1;
        helper.runAtTickTime(end, () -> {
            problems.forEach(p -> LOG.error("Pack test: {}", p));
            LOG.info("Pack test: {} multiblocks tested, {} problems", tested, problems.size());
            if (problems.isEmpty()) {
                helper.succeed();
            } else {
                helper.fail(problems.size() + " multiblock problems (see log)");
            }
        });
    }
}
