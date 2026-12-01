package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.recipe.crucible.CrucibleRecipe;
import com.leclowndu93150.thaumaturge.content.recipe.crucible.CrucibleRecipeInput;
import com.leclowndu93150.thaumaturge.content.research.ResearchGrants;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandChargingEvents;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.gadomancy.entity.AuraCoreEntity;
import dev.movingcastle.gadomancy.item.AuraCore;
import dev.movingcastle.gadomancy.registry.GItems;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** G1-1: the Aura Core (moved from Phase 6c)'s recipes and its attuning run (a wand struck on a crystal cluster beside a blank core). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyCoreTests {
    private static final String NS = "gadomancy";
    private static int players;

    private GadomancyCoreTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static Holder<IAspect> aspect(ServerLevel level, String name) {
        return Aspects.resolve(level, ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", name)));
    }

    /** The infusion needs the charm, four crystals and eight ingots; each wash takes its own attuned type, never blank or another. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void aura_core_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var manager = level.getRecipeManager();
        ItemStack charm = new ItemStack(TTItems.PRIMAL_CHARM.get());
        List<ItemStack> parts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            // Phase 8-3: the Horizons Balanced Shard (tag c:balanced_shards), not an essentia crystal.
            parts.add(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumichorizons:balanced_shard"))));
        }
        for (int i = 0; i < 8; i++) {
            parts.add(new ItemStack(TTItems.INGOT_THAUMIUM.get()));
        }
        var inf = manager.byKey(id("infusion/aura_core")).orElse(null);
        if (inf == null || !(inf.value() instanceof InfusionJobRecipe recipe)) {
            problems.add("infusion/aura_core is missing");
        } else {
            InfusionInput input = new InfusionInput(charm, parts);
            if (!recipe.matches(input, level)) {
                problems.add("the infusion does not match charm + 4 crystals + 8 ingots");
            }
            ItemStack out = recipe.jobResult(input, net.minecraft.util.RandomSource.create(0L), level.registryAccess());
            if (out.getItem() != GItems.AURA_CORE.get() || !AuraCore.type(out).isBlank()) {
                problems.add("the infusion does not make a blank Aura Core: " + out);
            }
            if (recipe.matches(new InfusionInput(charm, new ArrayList<>(parts.subList(1, 12))), level)) {
                problems.add("the infusion matches with a crystal missing");
            }
            List<ItemStack> plain = new ArrayList<>(parts);
            for (int i = 0; i < 4; i++) {
                plain.set(i, new ItemStack(TTItems.ESSENTIA_CRYSTAL.get()));
            }
            if (recipe.matches(new InfusionInput(charm, plain), level)) {
                problems.add("the infusion still accepts essentia crystals for the balanced shards");
            }
        }
        AspectList bath = AspectList.EMPTY.add(aspect(level, "praecantatio"), 12).add(aspect(level, "aqua"), 12).add(aspect(level, "victus"), 18);
        int washes = 0;
        for (AuraCore.Type type : AuraCore.Type.values()) {
            if (type.isBlank()) {
                continue;
            }
            RecipeHolder<?> holder = manager.byKey(id("crucible/aura_core_clean_" + type.getSerializedName())).orElse(null);
            if (holder == null || !(holder.value() instanceof CrucibleRecipe wash)) {
                problems.add("no wash recipe for " + type);
                continue;
            }
            washes++;
            if (!wash.matches(new CrucibleRecipeInput(AuraCore.stack(type), bath), level)) {
                problems.add(type + " core does not match its own wash");
            }
            if (wash.matches(new CrucibleRecipeInput(AuraCore.stack(AuraCore.Type.BLANK), bath), level)) {
                problems.add(type + " wash accepts a blank core");
            }
            for (AuraCore.Type other : AuraCore.Type.values()) {
                if (other != type && !other.isBlank() && wash.matches(new CrucibleRecipeInput(AuraCore.stack(other), bath), level)) {
                    problems.add(type + " wash accepts a " + other + " core");
                }
            }
            if (wash.matches(new CrucibleRecipeInput(AuraCore.stack(type), AspectList.EMPTY), level)) {
                problems.add(type + " wash needs no aspects");
            }
            ItemStack result = wash.rawResult();
            if (result.getItem() != GItems.AURA_CORE.get() || !AuraCore.type(result).isBlank()) {
                problems.add(type + " wash does not give a blank core: " + result);
            }
        }
        if (washes != 6) {
            problems.add("expected six wash recipes, found " + washes);
        }
        done(helper, problems);
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(("g1-" + players).getBytes()), "g1_" + players++));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        return player;
    }

    /** Strikes the cluster at {@code cluster} with a full wand; the blank core lies at {@code core}. Returns the attuning entity or null. */
    private static AuraCoreEntity start(GameTestHelper helper, ServerPlayer player, BlockPos cluster, Vec3 core, List<String> problems) {
        ServerLevel level = helper.getLevel();
        ResearchGrants.grantAll(player);
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        WandVisHelper.fill(wand);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        level.setBlock(cluster, TTBlocks.CRYSTAL_TERRA.get().defaultBlockState(), 3);
        ItemEntity blank = new ItemEntity(level, core.x, core.y, core.z, AuraCore.stack(AuraCore.Type.BLANK));
        blank.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(blank);
        int before = WandVisHelper.getVis(wand, TTAspects.TERRA);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, cluster,
                new BlockHitResult(cluster.getCenter(), Direction.UP, cluster, false)));
        if (WandVisHelper.getVis(wand, TTAspects.TERRA) >= before) {
            problems.add("the wand paid no terra vis (before " + before + ")");
        }
        int paid = before - WandVisHelper.getVis(wand, TTAspects.TERRA);
        int exact = (int) (8400.0F * WandVisHelper.getConsumptionModifier(wand, player, TTAspects.TERRA, true));
        if (paid != exact) {
            problems.add("attunement paid " + paid + " centivis of terra, the original's arithmetic gives exactly " + exact + " (84 vis x cap modifier)");
        }
        if (!level.getBlockState(cluster).isAir()) {
            problems.add("the cluster was not consumed");
        }
        List<AuraCoreEntity> found = level.getEntitiesOfClass(AuraCoreEntity.class, new AABB(cluster).inflate(10));
        if (found.size() != 1) {
            problems.add("expected one attuning core entity, found " + found.size());
            return null;
        }
        if (!blank.isRemoved()) {
            problems.add("the blank item entity was not replaced");
        }
        return found.get(0);
    }

    private static List<ItemStack> coresAround(ServerLevel level, BlockPos at) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(10))) {
            if (e.getItem().getItem() == GItems.AURA_CORE.get() && !(e instanceof AuraCoreEntity)) {
                out.add(e.getItem());
            }
        }
        return out;
    }

    /** A cluster of earth and 700-odd dirt blocks (terra only) around the core: 500 ticks later it is an earth core. */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 800)
    public static void aura_core_attunes_earth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        AspectList dirt = AspectIndexAccess.of(new ItemStack(Items.DIRT));
        if (WandChargingEvents.reduceToPrimals(dirt).getOrDefault(TTAspects.TERRA, 0) <= 0) {
            problems.add("baseline: dirt has no terra in the aspect index, nothing to compare");
        }
        BlockPos centre = helper.absolutePos(new BlockPos(7, 5, 7));
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-4, -4, -4), centre.offset(4, 4, 4))) {
            level.setBlock(p, Blocks.DIRT.defaultBlockState(), 2);
        }
        level.setBlock(centre, Blocks.AIR.defaultBlockState(), 2);
        BlockPos cluster = centre.east();
        ServerPlayer player = player(helper);
        AuraCoreEntity attuning = start(helper, player, cluster, Vec3.atCenterOf(centre).add(0, -0.3, 0), problems);
        if (attuning == null) {
            done(helper, problems);
            return;
        }
        helper.runAfterDelay(AuraCoreEntity.GATHER + 20, () -> {
            if (attuning.blocksFound() < AuraCoreEntity.REQUIRED_BLOCKS) {
                problems.add("the scan found only " + attuning.blocksFound() + " blocks with aspects");
            }
            List<ItemStack> cores = coresAround(level, centre);
            if (cores.size() != 1) {
                problems.add("expected one finished core, found " + cores.size());
            } else if (AuraCore.type(cores.get(0)) != AuraCore.Type.EARTH) {
                problems.add("expected an earth core, got " + AuraCore.type(cores.get(0)));
            }
            if (!attuning.isRemoved()) {
                problems.add("the attuning entity is still there");
            }
            done(helper, problems);
        });
    }

    /** Almost nothing around the core (a floor, the cluster): too few blocks, so a blank core comes back. */
    @GameTest(batch = "gadomancy_g1", template = "big", timeoutTicks = 800)
    public static void aura_core_fails_on_bare_ground(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = helper.absolutePos(new BlockPos(7, 5, 7));
        level.setBlock(centre.below(), Blocks.DIRT.defaultBlockState(), 2);
        level.setBlock(centre.east().below(), Blocks.DIRT.defaultBlockState(), 2);
        ServerPlayer player = player(helper);
        AuraCoreEntity attuning = start(helper, player, centre.east(), Vec3.atCenterOf(centre).add(0, -0.3, 0), problems);
        if (attuning == null) {
            done(helper, problems);
            return;
        }
        helper.runAfterDelay(AuraCoreEntity.GATHER + 20, () -> {
            if (attuning.blocksFound() >= AuraCoreEntity.REQUIRED_BLOCKS) {
                problems.add("the bare fixture found " + attuning.blocksFound() + " blocks: not a failure case");
            }
            List<ItemStack> cores = coresAround(level, centre);
            if (cores.size() != 1) {
                problems.add("expected one returned core, found " + cores.size());
            } else if (!AuraCore.type(cores.get(0)).isBlank()) {
                problems.add("expected a blank core back, got " + AuraCore.type(cores.get(0)));
            }
            done(helper, problems);
        });
    }

    /** The move left nothing of the old ids registered, and Gadomancy's own are there. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void no_old_core_ids_remain(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ResourceLocation old = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "aura_core");
        ResourceLocation oldComponent = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "core_type");
        if (net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(old)) {
            problems.add("thaumicconcilium:aura_core is still an item");
        }
        if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(old)) {
            problems.add("thaumicconcilium:aura_core is still an entity type");
        }
        if (net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(oldComponent)) {
            problems.add("thaumicconcilium:core_type is still a component");
        }
        if (!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id("aura_core"))
                || !net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(id("aura_core"))
                || !net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id("core_type"))) {
            problems.add("gadomancy:aura_core (item, entity) or gadomancy:core_type is missing");
        }
        done(helper, problems);
    }

    /** The tab, its two entries (places, parents, nine stages with seven constructs and their costs) and the gated recipes parse. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void gadomancy_research_parses(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var access = helper.getLevel().registryAccess();
        var categories = access.registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchCategory.REGISTRY_KEY);
        if (categories.get(id("gadomancy")) == null) {
            problems.add("the gadomancy research category is missing");
        }
        var entries = access.registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var core = entries.get(id("aura_core"));
        if (core == null) {
            problems.add("research gadomancy:aura_core is missing");
        } else {
            if (core.column() != -1 || core.row() != 6) {
                problems.add("Aura Core sits at " + core.column() + "," + core.row() + ", expected -1,6");
            }
            var parents = new ArrayList<ResourceLocation>();
            core.parents().forEach(p -> parents.add(p.id()));
            if (!parents.contains(ResourceLocation.fromNamespaceAndPath("thaumaturge", "infusion"))
                    || !parents.contains(ResourceLocation.fromNamespaceAndPath("thaumaturge", "metallurgy")) || parents.size() != 2) {
                problems.add("Aura Core parents are " + parents);
            }
            if (core.stages().size() != 9) {
                problems.add("Aura Core has " + core.stages().size() + " stages, expected 9");
            }
            int constructs = 0;
            for (int i = 2; i < core.stages().size(); i++) {
                var construct = core.stages().get(i).construct().orElse(null);
                if (construct == null) {
                    problems.add("stage " + i + " has no construct");
                    continue;
                }
                constructs++;
                int total = construct.cost().entries().stream().mapToInt(e -> e.amount()).sum();
                int expected = i < 8 ? 84 : 84;
                if (total != expected) {
                    problems.add("stage " + i + " costs " + total + " in all, expected " + expected);
                }
                if (i < 8 ? construct.cost().entries().size() != 1 : construct.cost().entries().size() != 6) {
                    problems.add("stage " + i + " lists " + construct.cost().entries().size() + " aspects");
                }
            }
            if (constructs != 7) {
                problems.add("expected seven constructs, found " + constructs);
            }
        }
        var cleaning = entries.get(id("core_cleaning"));
        if (cleaning == null) {
            problems.add("research gadomancy:core_cleaning is missing");
        } else {
            if (cleaning.column() != 1 || cleaning.row() != 5) {
                problems.add("Core Cleaning sits at " + cleaning.column() + "," + cleaning.row() + ", expected 1,5");
            }
            var parents = new ArrayList<ResourceLocation>();
            cleaning.parents().forEach(p -> parents.add(p.id()));
            if (!parents.equals(List.of(id("aura_core")))) {
                problems.add("Core Cleaning parents are " + parents);
            }
        }
        done(helper, problems);
    }

    /** The original's "undo" recipes load only without Thaumic Concilium (answer 18); with it (the pack test) they must be absent. Without it: an earth or entropy core in the crafting grid gives a blank core, no other type does. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void aura_core_undo_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var manager = level.getRecipeManager();
        for (AuraCore.Type type : AuraCore.Type.values()) {
            if (type.isBlank()) {
                continue;
            }
            boolean unused = (type == AuraCore.Type.EARTH || type == AuraCore.Type.ENTROPY) && !net.neoforged.fml.ModList.get().isLoaded("thaumicconcilium");
            var holder = manager.byKey(id("crafting/aura_core_undo_" + type.getSerializedName())).orElse(null);
            if (unused != (holder != null)) {
                problems.add("undo recipe for " + type + (unused ? " is missing" : " should not exist"));
            }
            if (holder != null && holder.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe recipe) {
                var input = net.minecraft.world.item.crafting.CraftingInput.of(1, 1, List.of(AuraCore.stack(type)));
                if (!recipe.matches(input, level)) {
                    problems.add(type + " core does not match its undo recipe");
                } else {
                    ItemStack out = recipe.assemble(input, level.registryAccess());
                    if (out.getItem() != GItems.AURA_CORE.get() || !AuraCore.type(out).isBlank()) {
                        problems.add("undo recipe for " + type + " gives " + out);
                    }
                }
                for (AuraCore.Type other : AuraCore.Type.values()) {
                    if (other != type && recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(1, 1, List.of(AuraCore.stack(other))), level)) {
                        problems.add("undo recipe for " + type + " accepts a " + other + " core");
                    }
                }
            }
        }
        done(helper, problems);
    }

    /** The attunement wand event ignores items in gadomancy:no_core_attunement (Concilium's casting bracelets). */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void bracelets_do_not_attune(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var bracelet = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumicbases", "iron_bracelet"));
        if (bracelet == Items.AIR) {
            problems.add("thaumicbases:iron_bracelet is not registered");
        } else if (!new ItemStack(bracelet).is(dev.movingcastle.gadomancy.aura.AuraCores.NO_ATTUNEMENT)) {
            problems.add("the iron bracelet is not in gadomancy:no_core_attunement");
        }
        done(helper, problems);
    }

    /** Strikes {@code at} with a wand (full or empty) and a blank core nearby; returns the wand. */
    private static ItemStack strike(GameTestHelper helper, ServerPlayer player, BlockPos at, boolean fullWand) {
        ServerLevel level = helper.getLevel();
        ResearchGrants.grantAll(player);
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        if (fullWand) {
            WandVisHelper.fill(wand);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        ItemEntity blank = new ItemEntity(level, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 3.5, AuraCore.stack(AuraCore.Type.BLANK));
        blank.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(blank);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, at,
                new BlockHitResult(at.getCenter(), Direction.UP, at, false)));
        return wand;
    }

    /** Horizons' Balanced Crystal Cluster (owner of #c:balanced_crystal_clusters since Horizons 0.11.7). */
    private static net.minecraft.world.level.block.Block balancedCluster() {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse("thaumichorizons:balanced_crystal_cluster"));
    }

    /** A block in #c:balanced_crystal_clusters (the real Horizons block thaumichorizons:balanced_crystal_cluster): 14 of each primal paid, core starts with 10 of each. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void balanced_cluster_attunes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(at, balancedCluster().defaultBlockState(), 3);
        ServerPlayer player = player(helper);
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        WandVisHelper.fill(wand);
        int[] before = new int[6];
        for (int i = 0; i < 6; i++) {
            before[i] = WandVisHelper.getVis(wand, TTAspects.PRIMALS.get(i));
        }
        ItemStack used = strike(helper, player, at, true);
        // the wand struck is a second, equally full one: compare against the base wand's modifier
        for (int i = 0; i < 6; i++) {
            var key = TTAspects.PRIMALS.get(i);
            int paid = before[i] - WandVisHelper.getVis(used, key);
            int exact = (int) (1400.0F * WandVisHelper.getConsumptionModifier(used, player, key, true));
            if (paid != exact) {
                problems.add("primal " + i + ": paid " + paid + " centivis, expected " + exact + " (14 vis x modifier)");
            }
        }
        if (!level.getBlockState(at).isAir()) {
            problems.add("the balanced cluster was not consumed");
        }
        List<AuraCoreEntity> found = level.getEntitiesOfClass(AuraCoreEntity.class, new AABB(at).inflate(10));
        if (found.size() != 1) {
            problems.add("expected one attuning core, found " + found.size());
        } else {
            for (int i = 0; i < 6; i++) {
                if (found.get(0).total(i) != 10) {
                    problems.add("primal " + i + " starts at " + found.get(0).total(i) + ", expected 10");
                }
            }
        }
        done(helper, problems);
    }

    /** An empty wand: nothing is paid, the cluster stays and the blank core is untouched. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void balanced_cluster_needs_vis(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(at, balancedCluster().defaultBlockState(), 3);
        ServerPlayer player = player(helper);
        strike(helper, player, at, false);
        if (!level.getBlockState(at).is(balancedCluster())) {
            problems.add("the cluster was consumed without vis");
        }
        if (!level.getEntitiesOfClass(AuraCoreEntity.class, new AABB(at).inflate(10)).isEmpty()) {
            problems.add("an attuning core started without vis");
        }
        if (coresAround(level, at).size() != 1) {
            problems.add("the blank core is gone");
        }
        done(helper, problems);
    }

    /** The primal case is unchanged: the cluster's primal starts at 60, the others at 0. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void primal_cluster_still_starts_at_60(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        ServerPlayer player = player(helper);
        AuraCoreEntity e = start(helper, player, at, Vec3.atCenterOf(at).add(0, 1, 3), problems);
        if (e != null) {
            for (int i = 0; i < 6; i++) {
                int want = TTAspects.PRIMALS.get(i).equals(TTAspects.TERRA) ? 60 : 0;
                if (e.total(i) != want) {
                    problems.add("primal " + i + " starts at " + e.total(i) + ", expected " + want);
                }
            }
        }
        done(helper, problems);
    }

    /** GP4 Q2: exactly the five items of the original carry the gold Sacred rarity; Bodyguard core lists the two host parents. */
    @GameTest(batch = "gadomancy_g1", template = "empty")
    public static void sacred_rarity_and_bodyguard_parents(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var sacred = new java.util.HashSet<net.minecraft.world.item.Item>(List.of(GItems.ETHEREAL_FAMILIAR.get(), GItems.AURA_CORE.get(),
                GItems.AURA_PYLON.get(), GItems.ESSENTIA_CONDENSER.get(), GItems.KNOWLEDGE_BOOK.get()));
        for (var holder : GItems.ITEMS.getEntries()) {
            var item = holder.get();
            var rarity = new ItemStack(item).getRarity();
            boolean has = rarity.getSerializedName().contains("sacred");
            if (sacred.contains(item)) {
                var color = rarity.getStyleModifier().apply(net.minecraft.network.chat.Style.EMPTY).getColor();
                if (!has) {
                    problems.add(holder.getId() + " has rarity " + rarity.getSerializedName() + ", expected sacred");
                } else if (color == null || color.getValue() != net.minecraft.ChatFormatting.GOLD.getColor()) {
                    problems.add(holder.getId() + " sacred name colour is " + color + ", expected gold");
                }
            } else if (has) {
                problems.add(holder.getId() + " has the sacred rarity but is not one of the five");
            }
        }
        var entries = helper.getLevel().registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var guard = entries.get(id("golem_bodyguard"));
        if (guard == null) {
            problems.add("research gadomancy:golem_bodyguard is missing");
        } else {
            var parents = new ArrayList<ResourceLocation>();
            guard.parents().forEach(p -> parents.add(p.id()));
            for (String need : List.of("elemental_tools", "boots_traveller")) {
                if (!parents.contains(ResourceLocation.fromNamespaceAndPath("thaumaturge", need))) {
                    problems.add("Bodyguard core parents lack thaumaturge:" + need + ": " + parents);
                }
            }
        }
        done(helper, problems);
    }

    private static void done(GameTestHelper helper, List<String> problems) {
        problems.forEach(p -> org.slf4j.LoggerFactory.getLogger("packtest").error("Pack test: {}", p));
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(String.join("; ", problems));
        }
    }
}
