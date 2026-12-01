package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.block.LithographerBlockEntity;
import dev.movingcastle.thaumicconcilium.block.RedPoweredMindBlock;
import dev.movingcastle.thaumicconcilium.block.RedPoweredMindBlockEntity;
import dev.movingcastle.thaumicconcilium.entity.mob.RedPoweredMind;
import dev.movingcastle.thaumicconcilium.item.AstralMonitor;
import dev.movingcastle.thaumicconcilium.item.SeeingEye;
import dev.movingcastle.thaumicconcilium.lithograph.Lithograph;
import dev.movingcastle.thaumicconcilium.lithograph.PartyStats;
import dev.movingcastle.thaumicconcilium.lithograph.PartyUpdates;
import dev.movingcastle.thaumicconcilium.network.PartyStatusPayload;
import dev.movingcastle.thaumicconcilium.registry.TCBlocks;
import dev.movingcastle.thaumicconcilium.registry.TCDataComponents;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.world.MindRecord;
import dev.movingcastle.thaumichorizons.registry.THInfusion;
import dev.movingcastle.thaumichorizons.vat.CreatureInfusionRecipe;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * U-2: the Red-Powered Mind (block power, record, no server ticker, creature, recipe), the Seeing Eye (binding, clearing), the Astral
 * Monitor and Lithographer reading a bound eye, and the party payload's {@code brains}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseU2MindTests {
    private static final String BATCH = "phaseu2_mind";

    private PhaseU2MindTests() {
    }

    private static ItemStack boundEye(ServerLevel level, BlockPos pos) {
        ItemStack eye = new ItemStack(TCItems.SEEING_EYE.get());
        eye.set(TCDataComponents.SEEING_EYE_LINK.get(), new SeeingEye.Link(level.dimension(), pos));
        return eye;
    }

    private static ItemStack monitorWith(ItemStack inside) {
        ItemStack monitor = new ItemStack(TCItems.ASTRAL_MONITOR.get());
        monitor.set(TCDataComponents.MONITOR_WAND.get(), inside);
        return monitor;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void block_stores_best_neighbour_signal_and_record_follows(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        BlockPos pos = helper.absolutePos(rel);
        helper.setBlock(rel, TCBlocks.RED_POWERED_MIND.get().defaultBlockState());
        MindRecord record = MindRecord.get(level);
        if (record.power(pos) != 0) {
            problems.add("after placing, the record reads " + record.power(pos) + ", want 0");
        }
        if (!(level.getBlockEntity(pos) instanceof RedPoweredMindBlockEntity be)) {
            problems.add("no block entity");
            TestSupport.done(helper, problems);
            return;
        }
        helper.setBlock(rel.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        if (be.power() != 15 || record.power(pos) != 15) {
            problems.add("redstone block beside it: tile " + be.power() + ", record " + record.power(pos) + ", want 15");
        }
        // saves and loads Power, and the update tag carries it
        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        if (saved.getInt("Power") != 15 || be.getUpdateTag(level.registryAccess()).getInt("Power") != 15) {
            problems.add("saved Power " + saved.getInt("Power"));
        }
        BlockEntity loaded = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        if (!(loaded instanceof RedPoweredMindBlockEntity again) || again.power() != 15) {
            problems.add("loaded tile reads " + (loaded instanceof RedPoweredMindBlockEntity a ? a.power() : "no tile"));
        }
        helper.setBlock(rel.east(), Blocks.AIR.defaultBlockState());
        if (be.power() != 0 || record.power(pos) != 0) {
            problems.add("redstone removed: tile " + be.power() + ", record " + record.power(pos) + ", want 0");
        }
        // the block does not emit
        if (level.getBlockState(pos).getSignal(level, pos, net.minecraft.core.Direction.NORTH) != 0
                || level.getBlockState(pos).isSignalSource()) {
            problems.add("the mind emits a signal");
        }
        // the record forgets a removed mind
        helper.setBlock(rel, Blocks.AIR.defaultBlockState());
        if (record.power(pos) != MindRecord.NONE) {
            problems.add("removed mind still in the record: " + record.power(pos));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void mind_placed_beside_power_reads_it_a_tick_later_and_has_no_server_ticker(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(3, 1, 3);
        BlockPos pos = helper.absolutePos(rel);
        helper.setBlock(rel.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        helper.setBlock(rel, TCBlocks.RED_POWERED_MIND.get().defaultBlockState());
        if (level.getBlockEntity(pos) instanceof RedPoweredMindBlockEntity be
                && TCBlocks.RED_POWERED_MIND.get().getTicker(level, level.getBlockState(pos), TCBlocks.RED_POWERED_MIND_BLOCK_ENTITY.get()) != null) {
            problems.add("the block has a server ticker");
        }
        helper.runAfterDelay(4, () -> {
            if (!(level.getBlockEntity(pos) instanceof RedPoweredMindBlockEntity be) || be.power() != 15 || MindRecord.get(level).power(pos) != 15) {
                problems.add("a mind placed beside a redstone block did not read 15 after the scheduled tick");
            }
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void creature_infusion_recipe_loads(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "creature_infusion/red_powered_mind"));
        if (holder.isEmpty() || !(holder.get().value() instanceof CreatureInfusionRecipe recipe)) {
            problems.add("no creature_infusion/red_powered_mind recipe");
        } else {
            if (recipe.components().size() != 12) {
                problems.add("components: " + recipe.components().size());
            }
            if (recipe.instability() != 4) {
                problems.add("instability " + recipe.instability());
            }
            var amounts = new ArrayList<String>();
            recipe.aspects().forEach(a -> amounts.add(a.aspect().getPath() + a.amount()));
            if (!amounts.equals(List.of("vitreus64", "cognitio64", "sensus32", "machina32"))) {
                problems.add("aspects " + amounts);
            }
            if (recipe.species().isEmpty() || !recipe.species().get().input().equals(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "mad_thaumaturge"))
                    || !recipe.species().get().output().equals(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "red_powered_mind"))) {
                problems.add("species " + recipe.species());
            }
            int buckets = 0;
            int blocks = 0;
            for (var ingredient : recipe.components()) {
                if (ingredient.test(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "liquid_death_bucket"))))) {
                    buckets++;
                }
                if (ingredient.test(new ItemStack(net.minecraft.world.item.Items.REDSTONE_BLOCK))) {
                    blocks++;
                }
            }
            if (buckets != 3 || blocks != 6) {
                problems.add("buckets " + buckets + ", redstone blocks " + blocks);
            }
        }
        if (level.getRecipeManager().getAllRecipesFor(THInfusion.CREATURE_INFUSION_TYPE.get()).stream()
                .noneMatch(h -> h.id().getPath().equals("creature_infusion/red_powered_mind"))) {
            problems.add("the recipe is not of the creature infusion type");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void creature_places_the_block_in_air_and_drops_it_otherwise(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos air = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos stone = helper.absolutePos(new BlockPos(4, 1, 4));
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.STONE.defaultBlockState());
        RedPoweredMind inAir = TCEntities.RED_POWERED_MIND.get().create(level);
        inAir.moveTo(air.getX() + 0.5, air.getY(), air.getZ() + 0.5);
        level.addFreshEntity(inAir);
        RedPoweredMind inStone = TCEntities.RED_POWERED_MIND.get().create(level);
        inStone.moveTo(stone.getX() + 0.5, stone.getY(), stone.getZ() + 0.5);
        level.addFreshEntity(inStone);
        helper.runAfterDelay(3, () -> {
            if (!level.getBlockState(air).is(TCBlocks.RED_POWERED_MIND.get()) || !inAir.isRemoved()) {
                problems.add("in air: block " + level.getBlockState(air).getBlock() + ", creature removed " + inAir.isRemoved());
            }
            if (!level.getBlockState(stone).is(Blocks.STONE) || !inStone.isRemoved()) {
                problems.add("in stone: block " + level.getBlockState(stone).getBlock() + ", creature removed " + inStone.isRemoved());
            }
            boolean dropped = !level.getEntitiesOfClass(ItemEntity.class, new AABB(stone).inflate(1.5),
                    e -> e.getItem().is(TCItems.RED_POWERED_MIND.get())).isEmpty();
            if (!dropped) {
                problems.add("the block item was not dropped where the cell was not air");
            }
            level.getEntitiesOfClass(ItemEntity.class, new AABB(stone).inflate(2.0)).forEach(ItemEntity::discard);
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void eye_binds_to_any_block_and_crafting_clears_it(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "u2eye");
        BlockPos mindRel = new BlockPos(2, 1, 2);
        BlockPos stoneRel = new BlockPos(4, 1, 2);
        helper.setBlock(mindRel, TCBlocks.RED_POWERED_MIND.get().defaultBlockState());
        helper.setBlock(stoneRel, Blocks.STONE.defaultBlockState());
        ItemStack onStone = new ItemStack(TCItems.SEEING_EYE.get());
        InteractionResult r1 = onStone.useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, onStone,
                new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(stoneRel)), net.minecraft.core.Direction.UP, helper.absolutePos(stoneRel), false)));
        var stoneLink = SeeingEye.link(onStone);
        if (!r1.consumesAction() || stoneLink.isEmpty() || !stoneLink.get().pos().equals(helper.absolutePos(stoneRel))) {
            problems.add("the eye did not bind to stone (U2b B): " + r1 + ", " + stoneLink);
        }
        // a monitor bound to stone reads no mind: the record says -1 and the monitor holds no reading (dark glyphs)
        if (MindRecord.power(level.getServer(), level.dimension(), helper.absolutePos(stoneRel)) != MindRecord.NONE) {
            problems.add("a mind is recorded on stone");
        }
        ItemStack stoneMonitor = monitorWith(onStone);
        if (!AstralMonitor.watching(stoneMonitor)) {
            problems.add("a monitor holding a stone-bound eye is not accepted");
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, stoneMonitor);
        player.tickCount = 10;
        PartyUpdates.step(player);
        if (stoneMonitor.get(TCDataComponents.MONITOR_STATS.get()) != null) {
            problems.add("a stone-bound monitor holds a reading: " + stoneMonitor.get(TCDataComponents.MONITOR_STATS.get()));
        }
        ItemStack onMind = new ItemStack(TCItems.SEEING_EYE.get());
        InteractionResult r2 = onMind.useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, onMind,
                new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(mindRel)), net.minecraft.core.Direction.UP, helper.absolutePos(mindRel), false)));
        var link = SeeingEye.link(onMind);
        if (!r2.consumesAction() || link.isEmpty() || !link.get().pos().equals(helper.absolutePos(mindRel)) || link.get().dimension() != level.dimension()) {
            problems.add("the eye did not bind to the mind: " + r2 + ", " + link);
        }
        // crafting an eye alone gives a fresh one
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(1, 1, List.of(onMind)), level);
        if (recipe.isEmpty()) {
            problems.add("no crafting recipe takes a lone Seeing Eye");
        } else {
            ItemStack result = recipe.get().value().assemble(CraftingInput.of(1, 1, List.of(onMind)), level.registryAccess());
            if (!result.is(TCItems.SEEING_EYE.get()) || SeeingEye.bound(result)) {
                problems.add("crafting did not clear the link: " + result);
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void monitor_accepts_a_bound_eye_and_not_an_unbound_one(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        if (AstralMonitor.fits(new ItemStack(TCItems.SEEING_EYE.get()))) {
            problems.add("an unbound eye fits the monitor");
        }
        if (!AstralMonitor.fits(boundEye(level, pos))) {
            problems.add("a bound eye does not fit the monitor");
        }
        if (AstralMonitor.fits(new ItemStack(net.minecraft.world.item.Items.SPIDER_EYE))) {
            problems.add("a spider eye fits the monitor");
        }
        ItemStack with = monitorWith(boundEye(level, pos));
        if (!AstralMonitor.watching(with) || AstralMonitor.watching(new ItemStack(TCItems.ASTRAL_MONITOR.get()))) {
            problems.add("watching(): bound eye " + AstralMonitor.watching(with));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void held_monitor_gets_the_power_within_ten_ticks_and_only_on_change(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(2, 1, 2);
        BlockPos pos = helper.absolutePos(rel);
        helper.setBlock(rel, TCBlocks.RED_POWERED_MIND.get().defaultBlockState());
        MindRecord.get(level).set(pos, 9);
        ItemStack monitor = monitorWith(boundEye(level, pos));
        ServerPlayer player = TestSupport.player(helper, "u2held");
        player.setItemInHand(InteractionHand.MAIN_HAND, monitor);
        player.tickCount = 9;
        PartyUpdates.step(player);
        if (monitor.get(TCDataComponents.MONITOR_STATS.get()) != null) {
            problems.add("the monitor was written off its ten tick beat");
        }
        player.tickCount = 10;
        PartyUpdates.step(player);
        PartyStats first = monitor.get(TCDataComponents.MONITOR_STATS.get());
        if (first == null || first.brains() != 9 || first.present()) {
            problems.add("monitor reading after one beat: " + first);
        }
        player.tickCount = 20;
        PartyUpdates.step(player);
        if (monitor.get(TCDataComponents.MONITOR_STATS.get()) != first) {
            problems.add("an unchanged reading was written again");
        }
        MindRecord.get(level).set(pos, 5);
        player.tickCount = 30;
        PartyUpdates.step(player);
        PartyStats changed = monitor.get(TCDataComponents.MONITOR_STATS.get());
        if (changed == null || changed.brains() != 5) {
            problems.add("monitor after the power changed: " + changed);
        }
        // the mind is gone: the reading goes
        MindRecord.get(level).remove(pos);
        player.tickCount = 40;
        PartyUpdates.step(player);
        if (monitor.get(TCDataComponents.MONITOR_STATS.get()) != null) {
            problems.add("the reading stayed after the mind was removed");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void a_mind_in_an_unloaded_chunk_still_reads_its_last_power(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos far = new BlockPos(2_000_000, 70, 2_000_000);
        if (level.hasChunkAt(far)) {
            problems.add("the far position is loaded already");
        }
        MindRecord.get(level).set(far, 13);
        int read = MindRecord.power(level.getServer(), level.dimension(), far);
        if (read != 13) {
            problems.add("read " + read + ", want 13");
        }
        if (level.hasChunkAt(far)) {
            problems.add("reading the record loaded the chunk");
        }
        if (MindRecord.power(level.getServer(), level.dimension(), far.above()) != MindRecord.NONE) {
            problems.add("a mind where none stands");
        }
        MindRecord.get(level).remove(far);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void lithographer_writes_the_mind_descriptor_and_the_party_carries_brains(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 4));
        ItemStack monitor = monitorWith(boundEye(level, pos));
        String want = "mind:minecraft:overworld;" + pos.getX() + ";" + pos.getY() + ";" + pos.getZ();
        if (!LithographerBlockEntity.descriptor(monitor).equals(want)) {
            problems.add("descriptor " + LithographerBlockEntity.descriptor(monitor) + ", want " + want);
        }
        if (!LithographerBlockEntity.descriptor(new ItemStack(TCItems.ASTRAL_MONITOR.get())).isEmpty()) {
            problems.add("an empty monitor has a descriptor");
        }
        var parsed = Lithograph.parseMind(want);
        if (parsed == null || !parsed.pos().equals(pos) || parsed.dimension() != level.dimension()) {
            problems.add("the descriptor does not parse back: " + parsed);
        }
        if (Lithograph.parseMind("player:abc") != null || Lithograph.parseMind("mind:bad") != null) {
            problems.add("a foreign or malformed descriptor parsed");
        }
        // the payload: player slots -1, mind slots the power, round trip through the codec
        PartyStats player = new PartyStats(5, -1, -1, -1);
        PartyStats mind = PartyStats.mind(11);
        if (player.minded() || player.brains() != -1 || !mind.minded() || mind.present() || mind.brains() != 11) {
            problems.add("slot kinds: player " + player + ", mind " + mind);
        }
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        PartyStatusPayload.STREAM_CODEC.encode(buf, new PartyStatusPayload(List.of(player, mind, PartyStats.NONE, PartyStats.mind(0))));
        var back = PartyStatusPayload.STREAM_CODEC.decode(buf).party();
        if (back.size() != 4 || back.get(0).brains() != -1 || back.get(1).brains() != 11 || back.get(2).brains() != -1 || back.get(3).brains() != 0) {
            problems.add("payload round trip: " + back);
        }
        // an old save's stats (no brains) still load
        var old = PartyStats.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString("{\"health\":3,\"blood\":-1,\"mana\":-1,\"runes\":-1}")).result();
        if (old.isEmpty() || old.get().brains() != -1 || old.get().health() != 3) {
            problems.add("old monitor_stats do not load: " + old);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void research_pages_and_lang_exist(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var research = level.registryAccess().registry(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY).orElse(null);
        var id = ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "red_powered_mind");
        var entry = research == null ? null : research.get(id);
        if (entry == null) {
            problems.add("no research entry red_powered_mind");
        }
        for (String path : List.of("infusion/display_red_powered_mind", "crucible/seeing_eye", "creature_infusion/red_powered_mind", "seeing_eye_clear")) {
            if (level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", path)).isEmpty()) {
                problems.add("no recipe " + path);
            }
        }
        for (String key : List.of("research.thaumicconcilium.red_powered_mind.title", "research.thaumicconcilium.red_powered_mind.stage_0",
                "research.thaumicconcilium.red_powered_mind.stage_1", "block.thaumicconcilium.red_powered_mind", "entity.thaumicconcilium.red_powered_mind",
                "item.thaumicconcilium.seeing_eye", "thaumicconcilium.tooltip.seeing_eye", "message.thaumicconcilium.seeing_eye.bound")) {
            if (!langHas(key)) {
                problems.add("lang key missing: " + key);
            }
        }
        TestSupport.done(helper, problems);
    }

    private static boolean langHas(String key) {
        try {
            var path = net.neoforged.fml.ModList.get().getModFileById("thaumicconcilium").getFile().findResource("assets/thaumicconcilium/lang/en_us.json");
            var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject();
            return json.has(key);
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }
}
