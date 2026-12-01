package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonArcher;
import dev.movingcastle.thaumicconcilium.world.AvanpostGround;
import dev.movingcastle.thaumicconcilium.world.CrimsonAvanpostPiece;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5a cycle 5b: the Crimson Avanpost (cultist tower): template, ground rule, loot, placement with persistent archers. */
@GameTestHolder(PackTest.MODID) @PrefixGameTestTemplate(false)
public final class Phase5aTowerTests {
    private static final ResourceLocation TOWER = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "cultist_tower");
    private static final ResourceLocation WALL_BANNER = ResourceLocation.fromNamespaceAndPath("thaumaturge", "wall_banner_crimson_cult");
    private static final ResourceLocation LEVITATOR = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "arcane_levitator");

    private static int count(StructureTemplate t, Block b) {
        return t.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), b).size();
    }

    @GameTest(template = "empty")
    public static void tower_template_contents(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        StructureTemplate t = helper.getLevel().getStructureManager().get(TOWER).orElse(null);
        if (t == null) {
            problems.add("template thaumicconcilium:cultist_tower did not load");
            TestSupport.done(helper, problems);
            return;
        }
        Block banner = BuiltInRegistries.BLOCK.get(WALL_BANNER), lev = BuiltInRegistries.BLOCK.get(LEVITATOR);
        if (banner == Blocks.AIR || lev == Blocks.AIR) {
            problems.add("banner or levitator block is not registered");
        } else {
            if (count(t, banner) != 4) problems.add("wall banners: " + count(t, banner) + " (want 4)");
            if (count(t, lev) != 1) problems.add("levitators: " + count(t, lev) + " (want 1)");
        }
        List<StructureTemplate.StructureBlockInfo> chests = t.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.CHEST);
        if (chests.size() != 1) {
            problems.add("chests: " + chests.size() + " (want 1)");
        } else if (chests.get(0).nbt() == null || !"thaumicconcilium:chests/cultist_tower".equals(chests.get(0).nbt().getString("LootTable"))) {
            problems.add("chest has no cultist_tower loot table: " + chests.get(0).nbt());
        }
        ListTag ents = t.save(new CompoundTag()).getList("entities", 10);
        int archers = 0;
        for (int i = 0; i < ents.size(); i++) {
            CompoundTag n = ents.getCompound(i).getCompound("nbt");
            if ("thaumicconcilium:crimson_archer".equals(n.getString("id")) && n.getBoolean("PersistenceRequired")) archers++;
        }
        if (archers != 3) problems.add("persistent archers in the template: " + archers + " (want 3)");
        if (t.getSize().getX() != 11 || t.getSize().getY() != 12 || t.getSize().getZ() != 11) problems.add("size " + t.getSize());
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty")
    public static void tower_ground_rule(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (Block ok : new Block[]{Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.STONE}) {
            if (!AvanpostGround.allowed(ok.defaultBlockState())) problems.add(ok + " should be allowed");
        }
        for (Block no : new Block[]{Blocks.WATER, Blocks.AIR, Blocks.NETHERRACK, Blocks.OAK_LEAVES, Blocks.LAVA}) {
            if (AvanpostGround.allowed(no.defaultBlockState())) problems.add(no + " should be refused");
        }
        for (Rotation rot : Rotation.values()) {
            BlockPos zero = new BlockPos(100, 64, 100);
            if (!AvanpostGround.footprintOk(rot, zero, p -> Blocks.GRASS_BLOCK.defaultBlockState())) problems.add(rot + ": flat dirt refused");
            if (AvanpostGround.footprintOk(rot, zero, p -> Blocks.WATER.defaultBlockState())) problems.add(rot + ": water accepted");
            // one bad cell at the footprint's far corner, whatever the rotation
            BlockPos bad = net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.transform(
                    new BlockPos(AvanpostGround.X_MAX, 0, AvanpostGround.Z_MAX), net.minecraft.world.level.block.Mirror.NONE, rot, BlockPos.ZERO).offset(zero);
            if (AvanpostGround.footprintOk(rot, zero, p -> p.getX() == bad.getX() && p.getZ() == bad.getZ()
                    ? Blocks.WATER.defaultBlockState() : Blocks.DIRT.defaultBlockState())) problems.add(rot + ": one water cell accepted");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty")
    public static void tower_loot_table(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "chests/cultist_tower"));
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST);
        Set<String> want = Set.of("thaumaturge:nugget_void", "thaumaturge:curio_rites", "minecraft:bow", "minecraft:arrow",
                "thaumaturge:triple_meat_treat", "thaumaturge:curio_knowledge");
        Set<String> seen = new HashSet<>();
        int min = 99, max = 0;
        for (int i = 0; i < 400; i++) {
            List<ItemStack> items = table.getRandomItems(params);
            min = Math.min(min, items.size());
            max = Math.max(max, items.size());
            for (ItemStack s : items) {
                String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
                seen.add(id);
                if (!want.contains(id)) problems.add("unexpected loot " + id);
                if (id.equals("minecraft:arrow") && (s.getCount() < 1 || s.getCount() > 16)) problems.add("arrow count " + s.getCount());
            }
        }
        if (!seen.equals(want)) problems.add("loot seen " + seen + ", want " + want + " (an empty table passes nothing)");
        if (min < 2 || max > 8) problems.add("rolls per chest " + min + ".." + max + " (want within 2..8)");
        if (max < 7) problems.add("max rolls only " + max + " in 400 chests");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", timeoutTicks = 200)
    public static void tower_placement_spawns_persistent_archers(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 0, 1));
        CrimsonAvanpostPiece piece = new CrimsonAvanpostPiece(level.getStructureManager(), origin, Rotation.NONE);
        piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(7),
                BoundingBox.infinite(), new ChunkPos(origin), origin);
        Block lev = BuiltInRegistries.BLOCK.get(LEVITATOR);
        if (!level.getBlockState(origin.offset(5, 0, 5)).is(lev)) problems.add("no levitator at the tower base: " + level.getBlockState(origin.offset(5, 0, 5)));
        BlockEntity chest = level.getBlockEntity(origin.offset(7, 10, 5));
        if (chest == null || !chest.saveWithFullMetadata(level.registryAccess()).getString("LootTable").equals("thaumicconcilium:chests/cultist_tower")) {
            problems.add("chest block entity missing or without the loot table: " + chest);
        }
        List<CrimsonArcher> archers = level.getEntitiesOfClass(CrimsonArcher.class, new AABB(origin).inflate(30));
        if (archers.size() < 3) problems.add("archers after placement: " + archers.size() + " (want at least 3)");
        int fixed = 0;
        for (CrimsonArcher a : archers) {
            if (!a.isPersistenceRequired()) problems.add("archer not persistent at " + a.blockPosition());
            if (a.getMainHandItem().isEmpty()) problems.add("archer not equipped (not finalised) at " + a.blockPosition());
            if (a.blockPosition().equals(origin.offset(5, 11, 4)) || a.blockPosition().equals(origin.offset(7, 11, 4)) || a.blockPosition().equals(origin.offset(5, 11, 7))) fixed++;
        }
        if (fixed != 3) problems.add("archers on the 3 guard cells: " + fixed + " (want 3)");
        archers.forEach(a -> a.discard());
        TestSupport.done(helper, problems);
    }
}
