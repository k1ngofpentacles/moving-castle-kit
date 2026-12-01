package dev.movingcastle.packtest;

import dev.visfox.forbiddenreforged.FmBlocks;
import dev.visfox.forbiddenreforged.FmEnchantments;
import dev.visfox.forbiddenreforged.FmItems;
import dev.visfox.forbiddenreforged.integration.thaumaturge.TtWrathCage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Forbidden Magic 0.2.8, the Oculifelis port audit's findings (docs/audits/oculifelis-comparison.md): Impact charges every
 * 3x3 block as the original did, Corrupting rolls once per block and converts shards only, the empty Wrath Cage sleeps
 * (the attuned cage still spawns, and still only with a player within 16 blocks: user's call, kept). Batch {@code fm_audit}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmAuditFixTests {
    private static final String BATCH = "fm_audit";
    private static final TagKey<Item> SINS = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("forbiddenmagic", "shards"));

    private FmAuditFixTests() {
    }

    private static ItemStack enchanted(ServerLevel level, ItemStack stack, ResourceKey<Enchantment> key, int lvl) {
        stack.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key), lvl);
        return stack;
    }

    private static ServerPlayer realPlayer(ServerLevel level, String name) {
        ServerPlayer p = new ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes()), name),
                net.minecraft.server.level.ClientInformation.createDefault());
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        return p;
    }

    private static void plane(GameTestHelper helper) {
        for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 2; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
    }

    /** A survival player standing over the plane's centre, looking straight down at it. */
    private static ServerPlayer miner(GameTestHelper helper, ItemStack tool) {
        ServerPlayer player = TestSupport.player(helper, "fmaudit_impact");
        BlockPos centre = helper.absolutePos(new BlockPos(1, 1, 1));
        player.moveTo(centre.getX() + 0.5, centre.getY() + 1.0, centre.getZ() + 0.5, 0.0F, 90.0F);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        return player;
    }

    private static int stoneLeft(GameTestHelper helper) {
        int n = 0;
        for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 2; z++) {
                if (helper.getBlockState(new BlockPos(x, 1, z)).is(Blocks.STONE)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Original ItemMorphPickaxe: 1 per block of the 3x3 (centre included) + the centre's normal 1 = 10 for a full plane. */
    @GameTest(template = "empty", batch = BATCH)
    public static void impact_charges_every_block_of_the_area(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        plane(helper);
        ItemStack tool = enchanted(level, new ItemStack(FmItems.MORPH_PICKAXE.get()), FmEnchantments.IMPACT, 1);
        ServerPlayer player = miner(helper, tool);
        player.gameMode.destroyBlock(helper.absolutePos(new BlockPos(1, 1, 1)));
        if (stoneLeft(helper) != 0) {
            problems.add(stoneLeft(helper) + " of 9 stone left after an Impact break (expected 0)");
        }
        if (tool.getDamageValue() != 10) {
            problems.add("Impact 3x3 cost " + tool.getDamageValue() + " durability (expected 10, as the original)");
        }
        TestSupport.done(helper, problems);
    }

    /** With 3 points left the tool breaks on the third block of the loop; the loop stops there, nothing throws. */
    @GameTest(template = "empty", batch = BATCH)
    public static void impact_stops_when_the_tool_breaks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        plane(helper);
        ItemStack tool = enchanted(level, new ItemStack(FmItems.MORPH_PICKAXE.get()), FmEnchantments.IMPACT, 1);
        tool.setDamageValue(tool.getMaxDamage() - 3);
        ServerPlayer player = miner(helper, tool);
        try {
            player.gameMode.destroyBlock(helper.absolutePos(new BlockPos(1, 1, 1)));
        } catch (RuntimeException e) {
            problems.add("break threw " + e);
        }
        if (!player.getMainHandItem().isEmpty()) {
            problems.add("tool survived with damage " + player.getMainHandItem().getDamageValue() + " of " + tool.getMaxDamage());
        }
        // Loop order a=-1..1, b=-1..1: the first three neighbours fall, the tool breaks, the centre is the vanilla break.
        int left = stoneLeft(helper);
        if (left != 5) {
            problems.add(left + " stone left (expected 5: three neighbours and the centre broken)");
        }
        if (helper.getBlockState(new BlockPos(1, 1, 1)).is(Blocks.STONE)) {
            problems.add("the centre block was not broken");
        }
        TestSupport.done(helper, problems);
    }

    /** Original FMEventHandler: one 1-in-3 roll per block, then every shard drop converts (per unit); other drops stay. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void corrupting_rolls_once_per_block_and_converts_shards_only(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = realPlayer(level, "fmaudit_corrupt");
        ItemStack tool = enchanted(level, new ItemStack(Items.DIAMOND_PICKAXE), FmEnchantments.CORRUPTING, 1);
        Item shard = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "essentia_crystal"));
        Item placeable = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "crystal_aer"));
        BlockState cluster = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "crystal_aer")).defaultBlockState();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        int converted = 0;
        int trials = 90;
        for (int t = 0; t < trials; t++) {
            List<ItemEntity> drops = new ArrayList<>();
            for (ItemStack s : new ItemStack[] {new ItemStack(shard, 3), new ItemStack(shard, 2), new ItemStack(placeable), new ItemStack(Items.COBBLESTONE)}) {
                drops.add(new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s));
            }
            NeoForge.EVENT_BUS.post(new BlockDropsEvent(level, pos, cluster, null, drops, player, tool));
            int shards = 0;
            int sins = 0;
            int placeables = 0;
            int cobble = 0;
            for (ItemEntity e : drops) {
                ItemStack s = e.getItem();
                if (s.is(shard)) {
                    shards += s.getCount();
                } else if (s.is(SINS) || BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("forbiddenmagic")) {
                    sins += s.getCount();
                } else if (s.is(placeable)) {
                    placeables += s.getCount();
                } else if (s.is(Items.COBBLESTONE)) {
                    cobble += s.getCount();
                }
            }
            if (placeables != 1 || cobble != 1) {
                problems.add("trial " + t + ": non-shard drops changed (crystal_aer " + placeables + ", cobblestone " + cobble + ")");
                break;
            }
            if (shards == 5 && sins == 0) {
                continue;
            }
            if (shards == 0 && sins == 5) {
                converted++;
                continue;
            }
            problems.add("trial " + t + ": " + shards + " shards and " + sins + " sin shards (one roll per block: all 5 or none)");
            break;
        }
        // p = 1/3 over 90 trials: mean 30, sd 4.5.
        if (problems.isEmpty() && (converted < 12 || converted > 50)) {
            problems.add("converted " + converted + " of " + trials + " blocks (expected about a third)");
        }
        TestSupport.done(helper, problems);
    }

    private static CompoundTag cageTag(String mob, int fuel, int delay) {
        CompoundTag tag = new CompoundTag();
        if (mob != null) {
            tag.putString("MobId", mob);
        }
        tag.putInt("Fuel", fuel);
        tag.putInt("Delay", delay);
        return tag;
    }

    /**
     * The empty cage sleeps (its state does not move); an attuned, fuelled cage on the same ticker spawns its mob while a
     * player is within 16 blocks, and not without one (the gate is kept, user 2026-11-28).
     */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
    public static void empty_cage_sleeps_attuned_cage_spawns(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        BlockPos empty = new BlockPos(0, 1, 0);
        BlockPos lonely = new BlockPos(2, 1, 2);
        helper.setBlock(empty, FmBlocks.WRATH_CAGE.get());
        helper.setBlock(lonely, FmBlocks.WRATH_CAGE.get());
        TtWrathCage emptyCage = (TtWrathCage) helper.getBlockEntity(empty);
        TtWrathCage lonelyCage = (TtWrathCage) helper.getBlockEntity(lonely);
        emptyCage.loadWithComponents(cageTag(null, 4, 3), level.registryAccess());
        // Unattended (no player in range yet): an attuned cage must not spend fuel.
        lonelyCage.loadWithComponents(cageTag("minecraft:pig", 4, 0), level.registryAccess());
        helper.runAfterDelay(20, () -> {
            CompoundTag e = emptyCage.saveWithoutMetadata(level.registryAccess());
            if (e.getInt("Delay") != 3 || e.getInt("Fuel") != 4 || emptyCage.getMobId() != null) {
                problems.add("empty cage moved: delay " + e.getInt("Delay") + ", fuel " + e.getInt("Fuel"));
            }
            if (lonelyCage.saveWithoutMetadata(level.registryAccess()).getInt("Fuel") != 4) {
                problems.add("attuned cage spent fuel with no player within 16 blocks");
            }
            BlockPos abs = helper.absolutePos(lonely);
            ServerPlayer near = realPlayer(level, "fmaudit_cage");
            near.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 6.5);
            // The connectionless player may only sit in the list within this tick (pack mods tick players and need a
            // connection), so the cage's own ticker is driven here directly.
            // A spawn round tries random spots (some land in the floor or the cage itself) and then waits out a fresh
            // delay, so one round can spawn nothing: re-arm the cage (fuel 4, delay 0) between rounds, up to 20 rounds.
            // Two full runs failed here on that chance alone (2026-11-30).
            net.minecraft.world.phys.AABB around = new net.minecraft.world.phys.AABB(abs).inflate(6);
            level.players().add(near);
            try {
                for (int round = 0; round < 20 && level.getEntitiesOfClass(Pig.class, around).isEmpty(); round++) {
                    lonelyCage.loadWithComponents(cageTag("minecraft:pig", 4, 0), level.registryAccess());
                    TtWrathCage.tick(level, abs, lonelyCage.getBlockState(), lonelyCage);
                }
            } finally {
                level.players().remove(near);
            }
            {
                List<Pig> pigs = level.getEntitiesOfClass(Pig.class, around);
                if (pigs.isEmpty()) {
                    problems.add("attuned, fuelled cage with a player near spawned no pig");
                }
                pigs.forEach(Entity::discard);
                TestSupport.done(helper, problems);
            }
        });
    }
}
