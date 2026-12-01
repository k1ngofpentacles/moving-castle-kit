package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.golem.ai.GolemSpaceNavigation;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.content.world.space.LevelSpaces;
import com.leclowndu93150.thaumaturge.content.world.space.SpaceFrame;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.neoforge.gametest.SableTestHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.movingcastle.thaumichorizons.ThaumicHorizons;
import dev.movingcastle.thaumichorizons.golem.AnimationEffect;
import dev.movingcastle.thaumichorizons.golem.EntityPowderGolem;
import dev.movingcastle.thaumichorizons.golem.GolemConfig;
import dev.movingcastle.thaumichorizons.golem.GolemMaterials;
import dev.movingcastle.thaumichorizons.golem.GolemType;
import dev.movingcastle.thaumichorizons.golem.PowderGolems;
import dev.movingcastle.thaumichorizons.registry.THGolem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Thaumic Horizons H2 cycle 2: the Animation Powder golem and the Animation focus. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsGolemTests {
    private static final String BATCH = "horizons_h2_golem";

    private HorizonsGolemTests() {
    }

    private static BlockPos spot(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(2, 1, 2));
    }

    private static List<EntityPowderGolem> golemsNear(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(EntityPowderGolem.class, new AABB(pos).inflate(4.0));
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    }

    private static EntityPowderGolem make(ServerLevel level, ServerPlayer owner, Block block, boolean permanent, int ticks, boolean berserk,
                                          boolean kaboom, BlockPos pos, boolean noAi) {
        EntityPowderGolem g = THGolem.POWDER_GOLEM.get().create(level);
        g.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        g.setup(block.defaultBlockState(), ticks, berserk, kaboom, permanent, owner);
        g.setNoAi(noAi);
        level.addFreshEntity(g);
        return g;
    }

    private static UseOnContext useOn(ServerLevel level, ServerPlayer player, ItemStack stack, BlockPos clicked) {
        return new UseOnContext(level, player, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(Vec3.atCenterOf(clicked).add(0, 0.5, 0), Direction.UP, clicked, false));
    }

    /** One block per type (and sound-type fallbacks) maps to the original's type; the validity test refuses what it should. */
    @GameTest(template = "empty", batch = BATCH)
    public static void material_table_maps_blocks_to_types(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Map<String, GolemType> expect = new LinkedHashMap<>();
        expect.put("minecraft:grass_block", GolemType.GRASS);
        expect.put("minecraft:dirt", GolemType.DIRT);
        expect.put("minecraft:gravel", GolemType.DIRT);
        expect.put("minecraft:oak_log", GolemType.WOOD);
        expect.put("minecraft:oak_planks", GolemType.WOOD);
        expect.put("minecraft:pumpkin", GolemType.WOOD);
        expect.put("minecraft:oak_leaves", GolemType.PLANT);
        expect.put("minecraft:hay_block", GolemType.PLANT);
        expect.put("minecraft:stone", GolemType.ROCK);
        expect.put("minecraft:obsidian", GolemType.ROCK);
        expect.put("minecraft:glass", GolemType.ROCK);
        expect.put("minecraft:bone_block", GolemType.ROCK);
        expect.put("minecraft:iron_block", GolemType.METAL);
        expect.put("minecraft:waxed_cut_copper", GolemType.METAL);
        expect.put("minecraft:waxed_cut_copper_stairs", GolemType.METAL);   // sound-type fallback (not in the tag)
        expect.put("minecraft:white_wool", GolemType.CLOTH);
        expect.put("minecraft:sand", GolemType.SAND);
        expect.put("minecraft:soul_sand", GolemType.SAND);
        expect.put("minecraft:redstone_block", GolemType.REDSTONE);
        expect.put("minecraft:piston", GolemType.REDSTONE);
        expect.put("minecraft:tnt", GolemType.TNT);
        expect.put("minecraft:ice", GolemType.ICE);
        expect.put("minecraft:packed_ice", GolemType.ICE);
        expect.put("minecraft:snow_block", GolemType.ICE);
        expect.put("minecraft:cactus", GolemType.CACTUS);
        expect.put("minecraft:clay", GolemType.CLAY);
        expect.put("minecraft:terracotta", GolemType.CLAY);
        expect.put("minecraft:cake", GolemType.CAKE);
        expect.put("minecraft:cobweb", GolemType.WEB);
        for (Map.Entry<String, GolemType> e : expect.entrySet()) {
            GolemType got = GolemMaterials.of(block(e.getKey()).defaultBlockState());
            if (got != e.getValue()) {
                problems.add(e.getKey() + " maps to " + got + ", expected " + e.getValue());
            }
        }
        for (GolemType t : GolemType.values()) {
            if (t != GolemType.VOID && !expect.containsValue(t)) {
                problems.add("no test block for " + t);
            }
        }
        // validity: solid cubes and the whitelist pass; tile entities, air, unbreakable, thin blocks do not
        ServerLevel level = helper.getLevel();
        BlockPos p = spot(helper);
        Map<String, Boolean> valid = new LinkedHashMap<>();
        valid.put("minecraft:stone", true);
        valid.put("minecraft:cake", true);
        valid.put("minecraft:cactus", true);
        valid.put("minecraft:glass", true);
        valid.put("minecraft:ice", true);
        valid.put("minecraft:cobweb", true);
        valid.put("minecraft:tnt", true);
        valid.put("minecraft:chest", false);
        valid.put("minecraft:bedrock", false);
        valid.put("minecraft:air", false);
        valid.put("minecraft:torch", false);
        valid.put("minecraft:oak_slab", false);
        valid.put("minecraft:water", false);
        for (Map.Entry<String, Boolean> e : valid.entrySet()) {
            BlockState state = block(e.getKey()).defaultBlockState();
            level.setBlock(p, state, 3);
            boolean got = GolemMaterials.valid(level, p, level.getBlockState(p));
            if (got != e.getValue()) {
                problems.add(e.getKey() + " valid=" + got + ", expected " + e.getValue());
            }
        }
        level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        TestSupport.done(helper, problems);
    }

    /** The powder makes a golem owned by the user, takes the block, is consumed (original bug fixed), and refuses a chest without being used up. */
    @GameTest(template = "empty", batch = BATCH)
    public static void powder_animates_a_block_and_is_consumed(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2p");
        BlockPos pos = spot(helper);
        level.setBlock(pos, Blocks.IRON_BLOCK.defaultBlockState(), 3);
        ItemStack powder = new ItemStack(THGolem.GOLEM_POWDER.get(), 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, powder);
        InteractionResult res = powder.getItem().useOn(useOn(level, player, powder, pos));
        List<EntityPowderGolem> golems = golemsNear(level, pos);
        if (!res.consumesAction()) {
            problems.add("use returned " + res);
        }
        if (powder.getCount() != 1) {
            problems.add("powder count is " + powder.getCount() + ", expected 1 (one consumed per golem)");
        }
        if (!level.getBlockState(pos).isAir()) {
            problems.add("the block was not removed: " + level.getBlockState(pos));
        }
        if (golems.size() != 1) {
            problems.add("expected one golem, found " + golems.size());
        } else {
            EntityPowderGolem g = golems.get(0);
            if (!player.getUUID().equals(g.getOwnerUUID())) {
                problems.add("owner is " + g.getOwnerUUID());
            }
            if (g.getGolemType() != GolemType.METAL || g.getBlockState().getBlock() != Blocks.IRON_BLOCK) {
                problems.add("type/block is " + g.getGolemType() + " / " + g.getBlockState());
            }
            if (g.isPermanent() || g.ticksLeft() != 1200) {
                problems.add("a powder golem is temporary for 1200 ticks: permanent=" + g.isPermanent() + " ticks=" + g.ticksLeft());
            }
            if (g.hasTaskGoals()) {
                problems.add("a temporary golem has task goals");
            }
            // stats per the table (facts 5.2): metal 35 hp, armour 15, speed 0.31, strength 4 (damage 2 + 4)
            if (g.getMaxHealth() != 35.0F || g.getHealth() != 35.0F) {
                problems.add("health " + g.getHealth() + "/" + g.getMaxHealth() + ", expected 35");
            }
            if (g.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR) != 15.0
                    || Math.abs(g.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) - 0.31) > 1.0E-6
                    || g.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) != 6.0) {
                problems.add("armour/speed/damage are off the table for metal");
            }
            if (!g.fireImmune()) {
                problems.add("a metal golem should be fire immune");
            }
        }
        // an invalid block: nothing happens and the powder stays
        BlockPos chest = pos.east();
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        InteractionResult refused = powder.getItem().useOn(useOn(level, player, powder, chest));
        if (refused.consumesAction() || powder.getCount() != 1 || golemsNear(level, pos).size() != 1) {
            problems.add("a chest should be refused without using the powder (" + refused + ", count " + powder.getCount() + ")");
        }
        golems.forEach(g -> g.discard());
        TestSupport.done(helper, problems);
    }

    /** Every type's stats come from the table when set up from a block. */
    @GameTest(template = "empty", batch = BATCH)
    public static void stats_follow_the_type_table(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2s");
        BlockPos pos = spot(helper);
        Map<Block, GolemType> blocks = new LinkedHashMap<>();
        blocks.put(Blocks.DIRT, GolemType.DIRT);
        blocks.put(Blocks.OAK_PLANKS, GolemType.WOOD);
        blocks.put(Blocks.STONE, GolemType.ROCK);
        blocks.put(Blocks.REDSTONE_BLOCK, GolemType.REDSTONE);
        blocks.put(Blocks.CAKE, GolemType.CAKE);
        for (Map.Entry<Block, GolemType> e : blocks.entrySet()) {
            EntityPowderGolem g = make(level, player, e.getKey(), false, 100, false, false, pos, true);
            GolemType t = e.getValue();
            if (g.getGolemType() != t || g.getMaxHealth() != t.health
                    || g.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR) != t.armor
                    || Math.abs(g.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) - t.speed) > 1.0E-6
                    || g.fireImmune() != t.fireproof) {
                problems.add(t + ": hp " + g.getMaxHealth() + " armour " + g.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR)
                        + " speed " + g.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) + " fire " + g.fireImmune());
            }
            g.discard();
        }
        TestSupport.done(helper, problems);
    }

    /** When the timer runs out the golem goes and its block comes back where it stood. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void timer_expiry_returns_the_block(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2t");
        BlockPos pos = spot(helper);
        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
        PowderGolems.Result r = PowderGolems.animate(level, pos, player, 3, false, false);
        EntityPowderGolem g = golemsNear(level, pos).isEmpty() ? null : golemsNear(level, pos).get(0);
        if (r != PowderGolems.Result.OK || g == null) {
            helper.fail("animate returned " + r);
            return;
        }
        g.setNoAi(true);
        helper.runAfterDelay(10, () -> {
            List<String> problems = new ArrayList<>();
            if (!g.isRemoved()) {
                problems.add("the golem is still there after its time");
            }
            int stones = 0;
            for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
                if (level.getBlockState(p).is(Blocks.STONE)) {
                    stones++;
                }
            }
            if (stones != 1 || !level.getBlockState(pos).is(Blocks.STONE)) {
                problems.add("expected the stone back at " + pos + ", found " + stones + " stone blocks nearby, at pos: " + level.getBlockState(pos));
            }
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            TestSupport.done(helper, problems);
        });
    }

    /** A TNT golem explodes instead of returning its block; so does a Detonation golem; ordinary golems do not. */
    @GameTest(template = "empty", batch = BATCH)
    public static void tnt_and_detonation_golems_explode(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2x");
        BlockPos pos = spot(helper);
        Object[][] cases = {{Blocks.TNT, false, "tnt"}, {Blocks.STONE, true, "detonation"}};
        for (Object[] c : cases) {
            BlockPos at = pos.above(2);   // clear air around, a sentinel beside it
            BlockPos sentinel = at.east();
            level.setBlock(sentinel, Blocks.DIRT.defaultBlockState(), 3);
            EntityPowderGolem g = make(level, player, (Block) c[0], false, 500, false, (Boolean) c[1], at, true);
            g.expire();
            if (!g.isRemoved()) {
                problems.add(c[2] + ": the golem is still there");
            }
            if (!level.getBlockState(sentinel).isAir()) {
                problems.add(c[2] + ": nothing exploded (the neighbouring dirt survived)");
            }
            if (level.getBlockState(at).is((Block) c[0]) || level.getBlockState(at.below()).is(Blocks.TNT)) {
                problems.add(c[2] + ": the block came back instead of exploding");
            }
        }
        // an ordinary golem puts its block back and nothing else changes
        BlockPos at = pos.above(2);
        BlockPos sentinel = at.east();
        level.setBlock(sentinel, Blocks.DIRT.defaultBlockState(), 3);
        EntityPowderGolem plain = make(level, player, Blocks.STONE, false, 500, false, false, at, true);
        plain.expire();
        if (!level.getBlockState(sentinel).is(Blocks.DIRT)) {
            problems.add("an ordinary golem broke the neighbouring dirt");
        }
        TestSupport.done(helper, problems);
    }

    /** A golem seal item used on a temporary golem makes it permanent (config on): the item is used up, the golem keeps skin and stats, and now has task goals. */
    @GameTest(template = "empty", batch = BATCH)
    public static void seal_binding_makes_the_golem_permanent(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2b");
        BlockPos pos = spot(helper);
        EntityPowderGolem g = make(level, player, Blocks.OAK_PLANKS, false, 1000, false, false, pos, true);
        float hp = g.getMaxHealth();
        ItemStack seal = new ItemStack(TTItems.SEAL_GUARD.get(), 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, seal);
        if (g.hasTaskGoals()) {
            problems.add("a temporary golem already has task goals");
        }
        InteractionResult res = g.interact(player, InteractionHand.MAIN_HAND);
        if (!res.consumesAction() || !g.isPermanent()) {
            problems.add("the seal did not bind the golem (" + res + ", permanent " + g.isPermanent() + ")");
        }
        if (seal.getCount() != 1) {
            problems.add("seal count " + seal.getCount() + ", expected 1");
        }
        if (!g.hasTaskGoals()) {
            problems.add("a permanent golem has no task goals, so it would claim no seal task");
        }
        if (g.isFollowingOwner()) {
            problems.add("a permanent golem should stay home, not follow");
        }
        if (g.getBlockState().getBlock() != Blocks.OAK_PLANKS || g.getMaxHealth() != hp || g.ticksLeft() != 0) {
            problems.add("skin or stats changed: " + g.getBlockState() + " " + g.getMaxHealth() + " ticks " + g.ticksLeft());
        }
        g.discard();
        // config off: the same click does nothing
        GolemConfig.testOverride = false;
        try {
            EntityPowderGolem h = make(level, player, Blocks.OAK_PLANKS, false, 1000, false, false, pos, true);
            player.setItemInHand(InteractionHand.MAIN_HAND, seal);
            h.interact(player, InteractionHand.MAIN_HAND);
            if (h.isPermanent() || seal.getCount() != 1 || h.hasTaskGoals()) {
                problems.add("with the option off the seal bound the golem anyway");
            }
            h.discard();
        } finally {
            GolemConfig.testOverride = null;
        }
        TestSupport.done(helper, problems);
    }

    /** Sneak-click packs a permanent golem into an Animated Golem item (not the host's), placing it restores it; a temporary one just de-animates. */
    @GameTest(template = "empty", batch = BATCH)
    public static void pickup_item_round_trips(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2k");
        BlockPos pos = spot(helper);
        EntityPowderGolem g = make(level, player, Blocks.IRON_BLOCK, true, 0, true, false, pos, true);
        g.setHealth(7.0F);
        g.setCustomName(net.minecraft.network.chat.Component.literal("Rusty"));
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        g.interact(player, InteractionHand.MAIN_HAND);
        AABB around = new AABB(pos).inflate(4.0);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, around);
        ItemStack packed = ItemStack.EMPTY;
        for (ItemEntity d : drops) {
            if (d.getItem().is(TTItems.GOLEM_PLACER.get())) {
                problems.add("the host's golem item dropped instead of ours");
            }
            if (d.getItem().is(THGolem.ANIMATED_GOLEM.get())) {
                packed = d.getItem().copy();
            }
        }
        if (packed.isEmpty()) {
            problems.add("no Animated Golem item dropped (" + drops.size() + " drops)");
        }
        if (!g.isRemoved()) {
            problems.add("the golem was not picked up");
        }
        drops.forEach(ItemEntity::discard);
        if (!packed.isEmpty()) {
            level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, packed);
            InteractionResult res = packed.getItem().useOn(useOn(level, player, packed, pos.below()));
            List<EntityPowderGolem> back = golemsNear(level, pos);
            if (!res.consumesAction() || back.size() != 1) {
                problems.add("placing gave " + res + " and " + back.size() + " golems");
            } else {
                EntityPowderGolem b = back.get(0);
                if (!b.isPermanent() || !b.isBerserk() || b.getBlockState().getBlock() != Blocks.IRON_BLOCK || b.getHealth() != 7.0F
                        || !player.getUUID().equals(b.getOwnerUUID()) || !b.hasTaskGoals()
                        || !"Rusty".equals(b.getCustomName() == null ? null : b.getCustomName().getString())) {
                    problems.add("restored golem differs: permanent " + b.isPermanent() + " berserk " + b.isBerserk() + " hp " + b.getHealth()
                            + " name " + b.getCustomName());
                }
                b.discard();
            }
        }
        // a temporary golem is never packed: sneak-click puts its block back
        BlockPos spot2 = pos.east(2);
        EntityPowderGolem temp = make(level, player, Blocks.STONE, false, 1000, false, false, spot2.above(2), true);
        player.setShiftKeyDown(true);
        temp.interact(player, InteractionHand.MAIN_HAND);
        if (!temp.isRemoved() || !level.getEntitiesOfClass(ItemEntity.class, new AABB(spot2).inflate(5.0)).isEmpty()
                || !level.getBlockState(spot2.above(2)).is(Blocks.STONE)) {
            problems.add("a temporary golem was not de-animated by a sneak-click");
        }
        level.setBlock(spot2.above(2), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), 3);
        player.setShiftKeyDown(false);
        TestSupport.done(helper, problems);
    }

    /** Berserk golems take any creature but the owner and the owner's golems; ordinary ones leave a cow alone; berserk ones attack it. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void berserk_golem_attacks_everything_but_the_owner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2z");
        BlockPos pos = spot(helper);
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 1.5F, 1.0F, 2.5F);
        Mob bystander = helper.spawnWithNoFreeWill(EntityType.COW, 3.5F, 1.0F, 0.5F);
        EntityPowderGolem berserk = make(level, player, Blocks.STONE, false, 1000, true, false, pos.west(), false);
        EntityPowderGolem calm = make(level, player, Blocks.STONE, false, 1000, false, false, pos.north(), true);
        List<String> problems = new ArrayList<>();
        if (!berserk.berserkTarget(cow) || berserk.berserkTarget(player) || berserk.berserkTarget(calm) || berserk.berserkTarget(berserk)) {
            problems.add("berserk target rule: cow " + berserk.berserkTarget(cow) + ", owner " + berserk.berserkTarget(player)
                    + ", own golem " + berserk.berserkTarget(calm));
        }
        helper.runAfterDelay(120, () -> {
            boolean hit = cow.getHealth() < cow.getMaxHealth() || cow.isRemoved() || cow.isDeadOrDying() || berserk.getTarget() != null
                    || bystander.getHealth() < bystander.getMaxHealth();
            if (!hit) {
                problems.add("the berserk golem never went for a cow in 6 seconds");
            }
            if (calm.getTarget() != null || calm.hasTaskGoals()) {
                problems.add("an ordinary temporary golem targeted something or took tasks");
            }
            berserk.discard();
            calm.discard();
            TestSupport.done(helper, problems);
        });
    }

    /** Material effects: cactus thorns hurt the attacker, a web golem slows what it hits. */
    @GameTest(template = "empty", batch = BATCH)
    public static void cactus_thorns_and_web_slowness(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2m");
        BlockPos pos = spot(helper);
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 1.5F, 1.0F, 2.5F);
        EntityPowderGolem cactus = make(level, player, Blocks.CACTUS, false, 1000, false, false, pos, true);
        float before = cow.getHealth();
        cactus.hurt(level.damageSources().mobAttack(cow), 1.0F);
        if (cow.getHealth() >= before) {
            problems.add("a cactus golem did not hurt its attacker");
        }
        cactus.discard();
        // A fresh target: the first cow is still inside its hurt-invulnerability window from the thorns, so a second hit
        // would be ignored (and no slowness applied).
        Mob target = helper.spawnWithNoFreeWill(EntityType.COW, 2.5F, 1.0F, 1.5F);
        EntityPowderGolem web = make(level, player, Blocks.COBWEB, false, 1000, false, false, pos, true);
        web.doHurtTarget(target);
        if (!target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
            problems.add("a web golem's hit did not slow its target");
        }
        web.discard();
        TestSupport.done(helper, problems);
    }

    /** The focus charges the block's vis cost from the hotbar wand, honours Extend, refuses without vis (spending nothing), and the data loads. */
    @GameTest(template = "empty", batch = BATCH)
    public static void focus_charges_by_material(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "h2f");
        BlockPos pos = spot(helper);
        ItemStack wand = TestSupport.fullWand();
        player.getInventory().setItem(0, wand);
        int before = WandVisHelper.getVis(wand, TTAspects.AER);
        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
        PowderGolems.Result r = AnimationEffect.use(player, pos, 2, false, true);
        List<EntityPowderGolem> golems = golemsNear(level, pos);
        int spent = before - WandVisHelper.getVis(wand, TTAspects.AER);
        if (r != PowderGolems.Result.OK || golems.size() != 1) {
            problems.add("the focus use returned " + r + " with " + golems.size() + " golems");
        } else {
            EntityPowderGolem g = golems.get(0);
            if (g.ticksLeft() != 600 + 2 * 200) {
                problems.add("Extend 2 should give 1000 ticks, got " + g.ticksLeft());
            }
            if (!g.isKaboom() || g.isBerserk()) {
                problems.add("detonation/berserk flags wrong");
            }
            g.discard();
        }
        if (spent < GolemType.ROCK.visCost || spent > GolemType.ROCK.visCost * 3 / 2) {   // the wand's cap modifier scales it a little
            problems.add("expected about 1000 centivis of aer spent for rock, spent " + spent);
        }
        if (AnimationEffect.cost(GolemType.METAL).get(TTAspects.PERDITIO) != 1250 || AnimationEffect.cost(GolemType.DIRT).size() != 6) {
            problems.add("cost table: metal perditio " + AnimationEffect.cost(GolemType.METAL).get(TTAspects.PERDITIO));
        }
        // no vis: nothing happens and the block stays
        player.getInventory().setItem(0, ItemStack.EMPTY);
        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
        PowderGolems.Result none = AnimationEffect.use(player, pos, 0, false, false);
        if (none == PowderGolems.Result.OK || !level.getBlockState(pos).is(Blocks.STONE) || !golemsNear(level, pos).isEmpty()) {
            problems.add("without vis the focus should do nothing, got " + none);
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        // data: part, research, recipes, tags are present
        var access = level.registryAccess();
        if (level.getServer().getRecipeManager().byKey(ThaumicHorizons.id("crucible/golem_powder")).isEmpty()) {
            problems.add("crucible recipe golem_powder missing");
        }
        if (level.getServer().getRecipeManager().byKey(ThaumicHorizons.id("infusion/focus_animation")).isEmpty()) {
            problems.add("infusion recipe focus_animation missing");
        }
        if (access.lookupOrThrow(Registries.BLOCK).get(net.minecraft.tags.TagKey.create(Registries.BLOCK, ThaumicHorizons.id("golem_material/metal")))
                .isEmpty()) {
            problems.add("block tag golem_material/metal missing");
        }
        if (THGolem.ANIMATION.get() == null) {
            problems.add("the animation behaviour is not registered");
        }
        TestSupport.done(helper, problems);
    }

    private static void fill(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            helper.setBlock(p.immutable(), state);
        }
    }

    /** A golem walking home through a closed wooden door (the only way) opens it, gets through and leaves it closed. */
    @GameTest(template = "big", batch = BATCH, timeoutTicks = 600)
    public static void powder_golem_opens_a_door_on_its_path_and_closes_it(GameTestHelper helper) {
        BlockState wall = Blocks.BEDROCK.defaultBlockState();
        fill(helper, 1, 1, 1, 11, 1, 5, wall);      // floor
        fill(helper, 1, 2, 1, 11, 4, 1, wall);      // sides
        fill(helper, 1, 2, 5, 11, 4, 5, wall);
        fill(helper, 1, 2, 2, 1, 4, 4, wall);       // ends
        fill(helper, 11, 2, 2, 11, 4, 4, wall);
        fill(helper, 6, 2, 2, 6, 4, 4, wall);       // partition with the door in it
        ServerLevel level = helper.getLevel();
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        BlockPos lower = helper.absolutePos(new BlockPos(6, 2, 3));
        level.setBlock(lower, door, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(lower.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        BlockPos target = helper.absolutePos(new BlockPos(9, 2, 3));
        EntityPowderGolem g = make(level, null, Blocks.STONE, true, 0, false, false, helper.absolutePos(new BlockPos(3, 2, 3)), false);
        g.restrictTo(target, 32);
        boolean[] opened = new boolean[1];
        int[] ticks = new int[1];
        helper.onEachTick(() -> {
            BlockState state = level.getBlockState(lower);
            opened[0] |= state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.OPEN);
            if (++ticks[0] % 20 == 5 && g.getNavigation().isDone() && g.distanceToSqr(Vec3.atBottomCenterOf(target)) > 1.0) {
                g.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(g.getX() > lower.getX() + 1.5, "the golem has not passed the door; at " + g.position()))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(opened[0], "the door was never open");
                    helper.assertTrue(!level.getBlockState(lower).getValue(DoorBlock.OPEN), "the door was left open");
                    g.discard();
                })
                .thenSucceed();
    }

    /** A closed 1 x 2 x 1 cell around {@code x, z} on the floor at y 1. */
    private static void cell(GameTestHelper helper, int x, int z) {
        fill(helper, x - 1, 2, z - 1, x + 1, 4, z + 1, Blocks.BEDROCK.defaultBlockState());
        fill(helper, x, 2, z, x, 3, z, Blocks.AIR.defaultBlockState());
    }

    private static EntityPowderGolem follower(GameTestHelper helper, int x, int z, Mob owner, boolean voidling) {
        ServerLevel level = helper.getLevel();
        EntityPowderGolem g = THGolem.POWDER_GOLEM.get().create(level);
        Vec3 at = helper.absoluteVec(new Vec3(x + 0.5, 2.0, z + 0.5));
        g.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        if (voidling) {
            g.setupVoid(owner);
        } else {
            g.setup(Blocks.STONE.defaultBlockState(), 1200, false, false, false, owner);
        }
        level.addFreshEntity(g);
        return g;
    }

    /**
     * Original follow rules: a coreless golem with no way to an owner 12 or more blocks off appears beside them; nearer than that it
     * stays where it is, a voidling does not set off under 16 blocks, and a golem with a way there walks.
     */
    @GameTest(template = "big", batch = BATCH, timeoutTicks = 600)
    public static void coreless_golem_teleports_to_an_owner_it_cannot_reach(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        fill(helper, 0, 1, 0, 14, 1, 14, Blocks.BEDROCK.defaultBlockState());
        Mob owner = EntityType.PIG.create(level);   // any living creature can own a golem; this one stays put
        Vec3 at = helper.absoluteVec(new Vec3(12.5, 2.0, 12.5));
        owner.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        owner.setNoAi(true);
        level.addFreshEntity(owner);
        cell(helper, 2, 2);     // 14 blocks off
        cell(helper, 5, 2);     // 12.2 blocks off: past the teleport distance, under a voidling's 16
        cell(helper, 12, 6);    // 6 blocks off
        EntityPowderGolem far = follower(helper, 2, 2, owner, false);
        EntityPowderGolem voidling = follower(helper, 5, 2, owner, true);
        EntityPowderGolem near = follower(helper, 12, 6, owner, false);
        EntityPowderGolem walker = follower(helper, 2, 12, owner, false);   // 10 blocks of open floor
        Vec3 voidStart = voidling.position();
        Vec3 nearStart = near.position();
        double[] longestStep = new double[1];
        Vec3[] last = {walker.position()};
        helper.onEachTick(() -> {
            longestStep[0] = Math.max(longestStep[0], walker.position().distanceTo(last[0]));
            last[0] = walker.position();
        });
        helper.startSequence()
                .thenIdle(20)
                .thenWaitUntil(() -> helper.assertTrue(walker.distanceTo(owner) < 3.0, "the walker is " + walker.distanceTo(owner) + " off"))
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    if (Math.abs(far.getX() - owner.getX()) > 2.6 || Math.abs(far.getZ() - owner.getZ()) > 2.6) {
                        problems.add("the cut-off golem is " + far.distanceTo(owner) + " from its owner, not beside them");
                    }
                    if (near.position().distanceTo(nearStart) > 1.0) {
                        problems.add("a cut-off golem 6 blocks off left its cell for " + near.position());
                    }
                    if (voidling.position().distanceTo(voidStart) > 1.0) {
                        problems.add("a voidling under 16 blocks off moved to " + voidling.position());
                    }
                    if (longestStep[0] > 1.0) {
                        problems.add("the golem with an open way jumped " + longestStep[0] + " blocks");
                    }
                    for (Mob m : List.of(far, voidling, near, walker, owner)) {
                        m.discard();
                    }
                    TestSupport.done(helper, problems);
                });
    }

    /** With Sable: a golem standing on a ship walks across its deck on the host's deck route. */
    @GameTest(template = "big", batch = BATCH, timeoutTicks = 600)
    public static void powder_golem_walks_across_a_sable_deck(GameTestHelper helper) {
        if (!ModList.get().isLoaded("sable")) {
            helper.succeed();
            return;
        }
        SableDeck.walk(helper);
    }

    /** Sable's types, in their own class so this one loads without Sable. */
    private static final class SableDeck {
        static void walk(GameTestHelper helper) {
            ServerLevel level = helper.getLevel();
            var container = SubLevelContainer.getContainer(level);   // the server container: it has the physics system
            Vec3 centre = helper.absoluteVec(new Vec3(7.5, 3.0, 7.5));
            ServerSubLevel ship = SableTestHelper.spawnSubLevel(container, new Vector3d(centre.x, centre.y, centre.z), accessor -> {
                for (int dx = -5; dx <= 5; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        accessor.setBlock(new BlockPos(dx, 0, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            });
            // an airship holding still: pinned to the world where it appeared
            Vector3d at = new Vector3d(ship.logicalPose().position());
            container.physicsSystem().getPipeline().addConstraint(null, ship,
                    new FixedConstraintConfiguration(at, ship.logicalPose().transformPositionInverse(new Vector3d(at)), new Quaterniond()));
            EntityPowderGolem[] g = new EntityPowderGolem[1];
            SpaceFrame[] frame = new SpaceFrame[1];
            Vec3[] goal = new Vec3[1];
            boolean[] deckRoute = new boolean[1];
            int[] ticks = new int[1];
            helper.startSequence()
                    .thenIdle(20)
                    .thenExecute(() -> g[0] = make(level, null, Blocks.STONE, true, 0, false, false,
                            helper.absolutePos(new BlockPos(4, 5, 7)), false))
                    .thenWaitUntil(() -> helper.assertTrue(!LevelSpaces.trackedFrame(g[0]).isWorld() && g[0].onGround(),
                            "the golem is not standing on the ship; at " + g[0].position()))
                    .thenExecute(() -> {
                        frame[0] = LevelSpaces.trackedFrame(g[0]);
                        goal[0] = frame[0].toLocal(g[0].position()).add(6.0, 0.0, 0.0);
                        g[0].restrictTo(BlockPos.containing(goal[0]), 32);
                    })
                    .thenWaitUntil(() -> {
                        // a failed wait above leaves nothing to walk with
                        helper.assertTrue(goal[0] != null, "no goal on the deck");
                        if (++ticks[0] % 10 == 1) {
                            ((GolemSpaceNavigation) g[0].getNavigation()).moveToFrame(frame[0], goal[0], 1.0);
                        }
                        Path path = g[0].getNavigation().getPath();
                        deckRoute[0] |= path != null && path.getClass().getSimpleName().equals("SpacePath");
                        double left = frame[0].toLocal(g[0].position()).distanceTo(goal[0]);
                        helper.assertTrue(left < 1.2, "the golem is " + left + " from the deck goal; the ship has moved "
                                + ship.logicalPose().position().distance(at));
                    })
                    .thenExecute(() -> {
                        helper.assertTrue(deckRoute[0], "no deck route was used");
                        helper.assertTrue(ship.logicalPose().position().distance(at) < 0.5, "the ship did not hold still");
                        g[0].discard();
                        SableTestHelper.removeSubLevel(container, ship);
                    })
                    .thenSucceed();
        }
    }
}
