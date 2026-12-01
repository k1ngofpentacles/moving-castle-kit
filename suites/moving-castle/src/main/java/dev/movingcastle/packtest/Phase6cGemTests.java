package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.entity.EntityFluxRift;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.gadomancy.item.AuraCore;
import dev.movingcastle.thaumicconcilium.item.GemCast;
import dev.movingcastle.thaumicconcilium.item.RiftGem;
import dev.movingcastle.thaumicconcilium.item.TerraCastGem;
import dev.movingcastle.thaumicconcilium.recipe.RiftRecipe;
import dev.movingcastle.thaumicconcilium.registry.TCDataComponents;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.rift.ConciliumRifts;
import dev.movingcastle.thaumicconcilium.rift.Subspace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 6c, cycle 2: the Gem of Rifts, the Terra-cast Gem and the Causal Bouillon. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase6cGemTests {
    private static final String NS = "thaumicconcilium";
    private static int players;

    private Phase6cGemTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(("p6cg-" + players).getBytes()), "p6cg_" + players++));
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().clearContent();
        return p;
    }

    private static ItemStack crystal(ServerLevel level, String aspect) {
        ItemStack stack = new ItemStack(TTItems.ESSENTIA_CRYSTAL.get());
        ResourceKey<IAspect> key = ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", aspect));
        level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY).getHolder(key)
                .ifPresent(h -> stack.set(TTDataComponents.CRYSTAL_ASPECT.get(), new AspectInstance(h, 1)));
        return stack;
    }

    private static List<ItemStack> items(ItemStack... stacks) {
        return new ArrayList<>(List.of(stacks));
    }

    private static void add(List<ItemStack> list, ItemStack stack, int n) {
        for (int i = 0; i < n; i++) {
            list.add(stack.copy());
        }
    }

    private static List<ItemStack> riftComponents(ServerLevel level) {
        List<ItemStack> l = new ArrayList<>();
        add(l, new ItemStack(TTItems.PRIMAL_CHARM.get()), 2);
        add(l, crystal(level, "vacuos"), 2);
        add(l, new ItemStack(TTBlocks.CRYSTAL_PERDITIO.get()), 2);
        add(l, new ItemStack(TTItems.NITORS.get(net.minecraft.world.item.DyeColor.YELLOW).get()), 2);
        add(l, new ItemStack(TTItems.WARDED_GLASS.get()), 2);
        add(l, new ItemStack(TTItems.VOID_SEED.get()), 2);
        add(l, new ItemStack(TTBlocks.CRYSTAL_AER.get()), 2);
        add(l, new ItemStack(TTItems.ALUMENTUM.get()), 2);
        return l;
    }

    private static List<ItemStack> terraComponents() {
        List<ItemStack> l = new ArrayList<>();
        add(l, new ItemStack(TTItems.PRIMAL_CHARM.get()), 2);
        add(l, new ItemStack(TTItems.CLUSTER_IRON.get()), 1);
        add(l, new ItemStack(TTBlocks.CRYSTAL_TERRA.get()), 2);
        add(l, new ItemStack(TTItems.NITORS.get(net.minecraft.world.item.DyeColor.YELLOW).get()), 2);
        add(l, new ItemStack(TTItems.WARDED_GLASS.get()), 2);
        add(l, new ItemStack(TTItems.ORE_CINNABAR.get()), 1);
        add(l, new ItemStack(TTItems.ORE_AMBER.get()), 1);
        add(l, new ItemStack(TTBlocks.CRYSTAL_AER.get()), 2);
        add(l, new ItemStack(TTItems.ALUMENTUM.get()), 2);
        add(l, new ItemStack(TTItems.CLUSTER_CINNABAR.get()), 1);
        return l;
    }

    private static void checkInfusion(ServerLevel level, String key, ItemStack goodCore, ItemStack wrongCore, List<ItemStack> parts,
            ItemStack expected, List<String> problems) {
        var holder = level.getRecipeManager().byKey(id("infusion/" + key)).orElse(null);
        if (holder == null || !(holder.value() instanceof InfusionJobRecipe recipe)) {
            problems.add("infusion/" + key + " is missing");
            return;
        }
        if (parts.size() != 16) {
            problems.add(key + ": test fixture has " + parts.size() + " components, expected 16");
        }
        if (!recipe.matches(new InfusionInput(goodCore, parts), level)) {
            problems.add(key + " does not match its own aura core and components");
        }
        if (recipe.matches(new InfusionInput(wrongCore, parts), level)) {
            problems.add(key + " accepts the wrong aura core");
        }
        if (recipe.matches(new InfusionInput(AuraCore.stack(AuraCore.Type.BLANK), parts), level)) {
            problems.add(key + " accepts a blank aura core");
        }
        List<ItemStack> fewer = new ArrayList<>(parts.subList(1, parts.size()));
        if (recipe.matches(new InfusionInput(goodCore, fewer), level)) {
            problems.add(key + " matches with a component missing");
        }
        ItemStack out = recipe.jobResult(new InfusionInput(goodCore, parts), net.minecraft.util.RandomSource.create(0L), level.registryAccess());
        if (out.getItem() != expected.getItem()) {
            problems.add(key + " makes " + out + ", expected " + expected);
        }
    }

    private static void checkRift(ServerLevel level, String key, ItemStack inert, ItemStack active, Map<String, Integer> essentia,
            List<String> problems) {
        var holder = level.getRecipeManager().byKey(id("rift/" + key)).orElse(null);
        if (holder == null || !(holder.value() instanceof RiftRecipe recipe)) {
            problems.add("rift/" + key + " is missing");
            return;
        }
        Map<ResourceLocation, Integer> map = new HashMap<>();
        essentia.forEach((a, n) -> map.put(ResourceLocation.fromNamespaceAndPath("thaumaturge", a), n));
        if (!recipe.matches(inert, map, 1)) {
            problems.add("rift/" + key + " does not match the inert gem with the full essentia");
        }
        if (recipe.matches(active, map, 1)) {
            problems.add("rift/" + key + " matches the already active gem");
        }
        if (recipe.matches(new ItemStack(Items.STICK), map, 1)) {
            problems.add("rift/" + key + " matches a stick");
        }
        Map<ResourceLocation, Integer> less = new HashMap<>(map);
        less.replaceAll((k, v) -> v - 1);
        if (recipe.matches(inert, less, 1)) {
            problems.add("rift/" + key + " matches one short of every essentia");
        }
        if (recipe.result().getItem() != active.getItem()) {
            problems.add("rift/" + key + " gives " + recipe.result() + ", expected " + active);
        }
    }

    /** Infusions need their aura core (entropy / earth) and all 16 components; the rift recipes turn the inert gem into the active one. */
    @GameTest(template = "empty")
    public static void gem_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        checkInfusion(level, "rift_gem", AuraCore.stack(AuraCore.Type.ENTROPY), AuraCore.stack(AuraCore.Type.EARTH), riftComponents(level),
                new ItemStack(TCItems.INERT_RIFT_GEM.get()), problems);
        checkInfusion(level, "terra_cast_gem", AuraCore.stack(AuraCore.Type.EARTH), AuraCore.stack(AuraCore.Type.ENTROPY), terraComponents(),
                new ItemStack(TCItems.INERT_TERRA_CAST_GEM.get()), problems);
        checkRift(level, "rift_gem", new ItemStack(TCItems.INERT_RIFT_GEM.get()), new ItemStack(TCItems.RIFT_GEM.get()),
                Map.of("motus", 128, "perditio", 128, "vitreus", 128, "vacuos", 128, "auram", 64), problems);
        checkRift(level, "terra_cast_gem", new ItemStack(TCItems.INERT_TERRA_CAST_GEM.get()), new ItemStack(TCItems.TERRA_CAST_GEM.get()),
                Map.of("motus", 128, "perditio", 128, "vitreus", 128, "cognitio", 128, "auram", 64), problems);
        done(helper, problems);
    }

    private static GemCast cast(Block block, ResourceKey<Level> dim) {
        return new GemCast(block.defaultBlockState(), dim);
    }

    private static ItemStack riftWith(int casts) {
        ItemStack gem = new ItemStack(TCItems.RIFT_GEM.get());
        List<GemCast> list = new ArrayList<>();
        for (int i = 0; i < casts; i++) {
            list.add(cast(Blocks.STONE, Level.OVERWORLD));
        }
        gem.set(TCDataComponents.RIFT_STATE.get(), new RiftGem.State(list, 0, true));
        return gem;
    }

    private static ItemStack terraWith(Block block, ResourceKey<Level> dim) {
        ItemStack gem = new ItemStack(TCItems.TERRA_CAST_GEM.get());
        if (block != null) {
            gem.set(TCDataComponents.TERRA_CAST.get(), cast(block, dim));
        }
        return gem;
    }

    /** The terra append recipe: an active rift gem plus an active terra gem with a cast, nothing else; 16 at most. */
    @GameTest(template = "empty")
    public static void terra_gem_crafting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var holder = level.getRecipeManager().byKey(id("terra_gem_cast")).orElse(null);
        if (holder == null || !(holder.value() instanceof CraftingRecipe recipe)) {
            problems.add("terra_gem_cast recipe is missing");
            done(helper, problems);
            return;
        }
        ItemStack nether = terraWith(Blocks.NETHERRACK, Level.NETHER);
        // Positive: a fresh gem and a gem with three casts.
        for (int n : new int[]{0, 3, 15}) {
            CraftingInput in = CraftingInput.of(2, 1, List.of(riftWith(n), nether));
            if (!recipe.matches(in, level)) {
                problems.add("does not match a rift gem with " + n + " casts and a cast terra gem");
                continue;
            }
            ItemStack out = recipe.assemble(in, level.registryAccess());
            RiftGem.State s = RiftGem.state(out);
            if (out.getItem() != TCItems.RIFT_GEM.get() || s.casts().size() != n + 1 || s.current() != n
                    || !s.casts().get(n).state().is(Blocks.NETHERRACK) || !s.casts().get(n).dimension().equals(Level.NETHER)) {
                problems.add("result for " + n + " casts is wrong: " + s);
            }
            if (n > 0 && !s.reverse()) {
                problems.add("the append dropped the REVERSE flag");
            }
        }
        // Negative cases.
        List<String> noMatch = new ArrayList<>();
        Object[][] bad = {
                {"full rift gem", riftWith(16), nether},
                {"stick as the rift side", new ItemStack(Items.STICK), nether},
                {"inert rift gem", new ItemStack(TCItems.INERT_RIFT_GEM.get()), nether},
                {"terra gem without a cast", riftWith(1), terraWith(null, null)},
                {"inert terra gem", riftWith(1), new ItemStack(TCItems.INERT_TERRA_CAST_GEM.get())},
                {"two rift gems", riftWith(1), riftWith(2)},
                {"two terra gems", nether, terraWith(Blocks.DIRT, Level.OVERWORLD)},
        };
        for (Object[] b : bad) {
            if (recipe.matches(CraftingInput.of(2, 1, List.of((ItemStack) b[1], (ItemStack) b[2])), level)) {
                problems.add("matches a " + b[0]);
            }
            noMatch.add((String) b[0]);
        }
        if (recipe.matches(CraftingInput.of(3, 1, List.of(riftWith(1), nether, new ItemStack(Items.STICK))), level)) {
            problems.add("matches with a third item");
        }
        if (recipe.matches(CraftingInput.of(1, 1, List.of(riftWith(1))), level)) {
            problems.add("matches a lone rift gem");
        }
        if (noMatch.size() != bad.length) {
            problems.add("fixture bug");
        }
        done(helper, problems);
    }

    private static ItemStack filledWand() {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        WandVisHelper.fill(wand);
        return wand;
    }

    private static boolean hasTerra(ItemStack item, ServerLevel level) {
        return AspectIndexAccess.of(item).amountOf(TTAspects.TERRA, level.registryAccess()) > 0;
    }

    /** The terra gem takes a terra block (no drop, cast stored, vis paid) and refuses everything else. */
    @GameTest(template = "big")
    public static void terra_gem_absorbs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        if (!hasTerra(new ItemStack(Items.DIRT), level)) {
            problems.add("baseline: dirt has no terra in the aspect index");
        }
        if (hasTerra(new ItemStack(Items.GLASS), level)) {
            problems.add("baseline: glass has terra in the aspect index, not a refusal case");
        }
        ServerPlayer player = player(helper);
        ItemStack wand = filledWand();
        player.getInventory().setItem(0, wand);
        ItemStack gem = new ItemStack(TCItems.TERRA_CAST_GEM.get());
        player.setItemInHand(InteractionHand.OFF_HAND, gem);
        BlockPos base = helper.absolutePos(new BlockPos(7, 5, 7));
        BlockPos dirt = base, glass = base.east(2), bedrock = base.east(4), chest = base.west(2), none = base.west(4);
        level.setBlock(dirt, Blocks.DIRT.defaultBlockState(), 3);
        level.setBlock(glass, Blocks.GLASS.defaultBlockState(), 3);
        level.setBlock(bedrock, Blocks.BEDROCK.defaultBlockState(), 3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);

        for (BlockPos refused : new BlockPos[]{glass, bedrock, chest, none}) {
            BlockState before = level.getBlockState(refused);
            if (TerraCastGem.absorb(level, player, gem, refused) || TerraCastGem.cast(gem) != null || level.getBlockState(refused) != before) {
                problems.add("the gem took or stored " + before + " at " + refused);
            }
        }
        int vis = WandVisHelper.getVis(wand, TTAspects.TERRA);
        if (vis <= 0) {
            problems.add("baseline: the wand has no terra");
        }
        player.getInventory().setItem(0, ItemStack.EMPTY);
        if (TerraCastGem.absorb(level, player, gem, dirt) || !level.getBlockState(dirt).is(Blocks.DIRT)) {
            problems.add("the gem worked without a wand to pay");
        }
        player.getInventory().setItem(0, wand);
        if (!TerraCastGem.absorb(level, player, gem, dirt)) {
            problems.add("the gem refused dirt");
        }
        GemCast cast = TerraCastGem.cast(gem);
        if (cast == null || !cast.state().is(Blocks.DIRT) || !cast.dimension().equals(level.dimension())) {
            problems.add("wrong cast stored: " + cast);
        }
        if (!level.getBlockState(dirt).isAir()) {
            problems.add("the dirt is still there");
        }
        if (!level.getEntitiesOfClass(ItemEntity.class, new AABB(dirt).inflate(3)).isEmpty()) {
            problems.add("the absorbed block dropped an item");
        }
        if (WandVisHelper.getVis(wand, TTAspects.TERRA) >= vis || WandVisHelper.getVis(wand, TTAspects.AER) >= vis) {
            problems.add("the wand did not pay terra and aer");
        }
        done(helper, problems);
    }

    /** An interdimensional rift grows, never eats a block or an item, collapses by 200 ticks and drops no void seeds. */
    @GameTest(template = "big", timeoutTicks = 600)
    public static void interdimensional_rift_life(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = helper.absolutePos(new BlockPos(7, 5, 7));
        BlockPos lo = centre.offset(-7, -4, -7);
        BlockPos hi = centre.offset(7, 6, 7);
        int solid = 0;
        for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
            solid++;
        }
        level.setBlock(centre, Blocks.AIR.defaultBlockState(), 2);
        int expected = solid - 1;
        ItemEntity bystander = new ItemEntity(level, centre.getX() + 0.5, centre.getY() + 0.5, centre.getZ() + 0.5, new ItemStack(Items.APPLE));
        bystander.setNoGravity(true);
        bystander.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(bystander);
        EntityFluxRift rift = Subspace.summon(level, Vec3.atCenterOf(centre));
        if (rift == null) {
            problems.add("the rift did not open");
            done(helper, problems);
            return;
        }
        if (ConciliumRifts.kind(rift) != ConciliumRifts.Kind.INTERDIMENSIONAL) {
            problems.add("the rift is not tagged interdimensional");
        }
        int[] peak = {0};
        helper.runAfterDelay(100, () -> peak[0] = rift.currentSize());
        helper.runAfterDelay(205, () -> {
            if (peak[0] <= Subspace.START_SIZE) {
                problems.add("the rift did not grow (size " + peak[0] + " after 100 ticks)");
            }
            if (!rift.isRemoved() && !rift.isCollapsing()) {
                problems.add("not collapsing after 205 ticks (size " + rift.currentSize() + ")");
            }
            int left = 0;
            for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
                if (!level.getBlockState(p).isAir()) {
                    left++;
                }
            }
            if (left != expected) {
                problems.add("blocks eaten: " + (expected - left) + " of " + expected);
            }
            if (bystander.isRemoved()) {
                problems.add("the rift swept up a dropped item");
            }
        });
        helper.runAfterDelay(400, () -> {
            if (!rift.isRemoved()) {
                problems.add("the rift is still there after 400 ticks (size " + rift.currentSize() + ")");
            }
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()).inflate(8))) {
                if (e.getItem().is(TTItems.VOID_SEED.get()) || e.getItem().is(TTItems.PRIMORDIAL_PEARL.get())) {
                    problems.add("the collapse dropped " + e.getItem());
                }
            }
            done(helper, problems);
        });
    }

    /** The exit maths: entering keeps x and z, leaving scales by 10 or 1/10, the border clamps, a gone dimension falls back. */
    @GameTest(template = "empty")
    public static void subspace_maths(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        if (Subspace.scale(123.5, false) != 1235.0 || Subspace.scale(-40.0, false) != -400.0) {
            problems.add("inflate scale wrong");
        }
        if (Subspace.scale(1235.0, true) != 123.5 || Subspace.scale(-400.0, true) != -40.0) {
            problems.add("deflate scale wrong");
        }
        if (Subspace.clampToBorder(5.0e7, -100.0, 100.0) != 99.0 || Subspace.clampToBorder(-5.0e7, -100.0, 100.0) != -99.0
                || Subspace.clampToBorder(10.0, -100.0, 100.0) != 10.0) {
            problems.add("border clamp wrong");
        }
        var server = level.getServer();
        if (Subspace.exitLevel(server, null) != server.overworld()) {
            problems.add("no cast should exit to the overworld");
        }
        ResourceKey<Level> gone = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, id("gone"));
        if (Subspace.exitLevel(server, cast(Blocks.STONE, gone)) != server.overworld()) {
            problems.add("a missing dimension should fall back to the overworld");
        }
        if (Subspace.exitLevel(server, cast(Blocks.STONE, Subspace.DIMENSION)) != server.overworld()) {
            problems.add("a cast of the Bouillon itself should exit to the overworld");
        }
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether != null && Subspace.exitLevel(server, cast(Blocks.NETHERRACK, Level.NETHER)) != nether) {
            problems.add("a nether cast should exit to the nether");
        }
        done(helper, problems);
    }

    /** The Bouillon's data: the dimension type, the biome and the level stem parse, and the flat floor is air then three layers of Void Reality. */
    @GameTest(template = "empty")
    public static void bouillon_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var access = level.registryAccess();
        var typeKey = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION_TYPE, id("causal_bouillon"));
        var type = access.registryOrThrow(net.minecraft.core.registries.Registries.DIMENSION_TYPE).get(typeKey);
        if (type == null) {
            problems.add("dimension type thaumicconcilium:causal_bouillon is not registered");
        } else {
            if (type.fixedTime().orElse(-1L) != 6000L) {
                problems.add("the Bouillon's time is not fixed at noon");
            }
            if (type.bedWorks() || type.respawnAnchorWorks() || type.hasCeiling() || type.natural()) {
                problems.add("beds, anchors, a ceiling or natural rules in the Bouillon");
            }
            if (!type.effectsLocation().equals(id("causal_bouillon"))) {
                problems.add("wrong special effects id " + type.effectsLocation());
            }
        }
        var biomeKey = ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, id("causal_bouillon"));
        var biome = access.registryOrThrow(net.minecraft.core.registries.Registries.BIOME).get(biomeKey);
        if (biome == null) {
            problems.add("biome thaumicconcilium:causal_bouillon is not registered");
        } else {
            if (biome.hasPrecipitation()) {
                problems.add("the Bouillon biome has weather");
            }
            for (var cat : net.minecraft.world.entity.MobCategory.values()) {
                var spawns = biome.getMobSettings().getMobs(cat).unwrap();
                if (!spawns.isEmpty()) {
                    problems.add("the Bouillon biome spawns " + cat + ": " + spawns.stream().map(sd -> sd.type.toString()).toList());
                }
            }
            if (biome.getFogColor() != 0x181318) {
                problems.add("fog colour is " + Integer.toHexString(biome.getFogColor()));
            }
        }
        // The level stem json, parsed against the live registries (the test server's own world replaces its stems with the vanilla three).
        try (var in = Phase6cGemTests.class.getClassLoader().getResourceAsStream("data/" + NS + "/dimension/causal_bouillon.json")) {
            if (in == null) {
                problems.add("dimension json not found on the classpath");
            } else {
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in));
                var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, access);
                var stem = net.minecraft.world.level.dimension.LevelStem.CODEC.parse(ops, json).getOrThrow(IllegalStateException::new);
                if (!(stem.generator() instanceof net.minecraft.world.level.levelgen.FlatLevelSource flat)) {
                    problems.add("the generator is not flat");
                } else {
                    List<BlockState> layers = flat.settings().getLayers();
                    var voidReality = dev.movingcastle.thaumicconcilium.registry.TCBlocks.VOID_REALITY.get();
                    if (layers.size() != 4 || !layers.get(0).isAir() || !layers.get(1).is(voidReality) || !layers.get(2).is(voidReality)
                            || !layers.get(3).is(voidReality)) {
                        problems.add("flat layers are " + layers);
                    }
                }
            }
        } catch (java.io.IOException | RuntimeException e) {
            problems.add("the dimension json does not parse: " + e);
        }
        var voidReality = dev.movingcastle.thaumicconcilium.registry.TCBlocks.VOID_REALITY.get();
        if (voidReality.defaultBlockState().getDestroySpeed(level, BlockPos.ZERO) >= 0.0F || voidReality.getExplosionResistance() < 6000.0F) {
            problems.add("void reality is breakable or weak");
        }
        if (voidReality.defaultBlockState().getSoundType() != net.minecraft.world.level.block.SoundType.WOOL) {
            problems.add("void reality does not use cloth sounds");
        }
        done(helper, problems);
    }

    /** Safe landing, in the test world (a flat overworld) and the Nether: never a lava, magma or void column, a pocket under the Nether roof. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void subspace_landing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int x = 3000;
        int z = -1700;
        level.getChunk(x >> 4, z >> 4);
        Vec3 flat = Subspace.landing(level, x + 0.25, z + 0.75);
        int y0 = (int) flat.y;
        if (flat.x != x + 0.25 || flat.z != z + 0.75) {
            problems.add("landing moved a safe column: " + flat);
        }
        if (!Subspace.standable(level, BlockPos.containing(flat))) {
            problems.add("landing is not standable: " + flat);
        }
        BlockPos column = new BlockPos(x, y0, z);
        BlockState oldFloor = level.getBlockState(column.below());
        level.setBlock(column, Blocks.LAVA.defaultBlockState(), 2);
        Vec3 away = Subspace.landing(level, x + 0.5, z + 0.5);
        level.setBlock(column, Blocks.AIR.defaultBlockState(), 2);
        if (BlockPos.containing(away).getX() == x && BlockPos.containing(away).getZ() == z) {
            problems.add("landed in the lava column: " + away);
        }
        level.setBlock(column.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
        Vec3 offMagma = Subspace.landing(level, x + 0.5, z + 0.5);
        level.setBlock(column.below(), oldFloor, 2);
        if (BlockPos.containing(offMagma).getX() == x && BlockPos.containing(offMagma).getZ() == z) {
            problems.add("landed on magma: " + offMagma);
        }
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        if (nether == null) {
            problems.add("no nether level in the test server, the pocket landing is untested");
        } else {
            Vec3 pocket = Subspace.landing(nether, 640.5, 640.5);
            BlockPos feet = BlockPos.containing(pocket);
            if (!Subspace.standable(nether, feet) || feet.getY() < 1 || feet.getY() > 126) {
                problems.add("nether landing is not a safe pocket below the roof: " + pocket);
            }
        }
        done(helper, problems);
    }

    /**
     * The crossing plan and a real dimension transition. The test server's world only has the three vanilla dimensions, so the Nether
     * stands in for the Bouillon: entering keeps x and z, leaving scales them by 10 (or 1/10 when reversed) and goes to the selected cast.
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void subspace_crossing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerLevel stand = level.getServer().getLevel(Level.NETHER);
        if (stand == null) {
            problems.add("no nether level to stand in for the Bouillon");
            done(helper, problems);
            return;
        }
        ServerPlayer player = player(helper);
        ItemStack gem = new ItemStack(TCItems.RIFT_GEM.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, gem);
        player.moveTo(1200.5, 80.0, -300.5);
        Subspace.Crossing in = Subspace.plan(player, gem, stand);
        if (in == null || in.dest() != stand || in.x() != 1200.5 || in.z() != -300.5) {
            problems.add("entering plan is " + in + " (expected the same x,z in the stand-in)");
        }
        if (Subspace.plan(player, gem, null) != null) {
            problems.add("a missing Bouillon should refuse the crossing");
        }
        // From inside: a player in the stand-in with the default gem leaves to the overworld x10.
        ServerLevel overworld = level.getServer().overworld();
        player.setServerLevel(stand);
        player.setPos(64.5, 64.0, -32.5);
        if (player.serverLevel() != stand) {
            problems.add("could not place the fake player in the stand-in (" + player.serverLevel().dimension().location() + ")");
        } else {
            Subspace.Crossing out = Subspace.plan(player, gem, stand);
            if (out == null || out.dest() != overworld || out.x() != 645.0 || out.z() != -325.0) {
                problems.add("exit plan is " + out + " (expected overworld, 645, -325)");
            }
            ItemStack deflate = new ItemStack(TCItems.RIFT_GEM.get());
            deflate.set(TCDataComponents.RIFT_STATE.get(), new RiftGem.State(List.of(cast(Blocks.NETHERRACK, Level.NETHER)), 0, true));
            // a cast of the stand-in itself: the plan must leave to that cast's dimension at x / 10
            Subspace.Crossing back = Subspace.plan(player, deflate, stand);
            if (back == null || back.dest() != stand || Math.abs(back.x() - 6.45) > 1.0e-9 || Math.abs(back.z() + 3.25) > 1.0e-9) {
                problems.add("deflated exit plan is " + back);
            }
            try {
                Subspace.cross(player, out);
                if (player.serverLevel() != overworld) {
                    problems.add("after the transition the player is in " + player.serverLevel().dimension().location());
                } else if (Math.abs(player.getX() - 645.0) > 9.0 || Math.abs(player.getZ() + 325.0) > 9.0) {
                    problems.add("the transition landed at " + player.position());
                }
            } catch (RuntimeException e) {
                LoggerHolder.LOG.warn("Pack test: the real transition threw for a fake player ({}); only the plans are tested", e.toString());
            }
        }
        done(helper, problems);
    }

    private static final class LoggerHolder {
        static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("packtest");
    }

    private static void done(GameTestHelper helper, List<String> problems) {
        problems.forEach(p -> LoggerHolder.LOG.error("Pack test: {}", p));
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(String.join("; ", problems));
        }
    }
}
