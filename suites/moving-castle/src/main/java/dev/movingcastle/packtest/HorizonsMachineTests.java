package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.aura.VisRelayCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.transaction.Transaction;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.aura.relay.BlockEntityVisRelay;
import com.leclowndu93150.thaumaturge.content.taint.item.EssentiaCrystalFactory;
import com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import dev.movingcastle.thaumichorizons.machine.EssentiaDynamoBlockEntity;
import dev.movingcastle.thaumichorizons.machine.EtherealShardBlockEntity;
import dev.movingcastle.thaumichorizons.machine.NodeMonitorBlock;
import dev.movingcastle.thaumichorizons.machine.NodeMonitorBlockEntity;
import dev.movingcastle.thaumichorizons.machine.PrimalOutput;
import dev.movingcastle.thaumichorizons.machine.VisDynamoBlockEntity;
import dev.movingcastle.thaumichorizons.registry.THMachines;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H6-1: the Balanced Shard and its stand-ins, the Vis Dynamo, Essentia Dynamo, Node Monitor, Ethereal Shard and the five potions. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsMachineTests {
    private static final String BATCH = "horizons_h6_machines";
    private static final ResourceKey<IAspect> AER = TTAspects.AER;

    private HorizonsMachineTests() {
    }

    private static ResourceLocation th(String path) {
        return ResourceLocation.fromNamespaceAndPath("thaumichorizons", path);
    }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static ServerPlayer player(GameTestHelper helper, String prefix, BlockPos where) {
        ServerPlayer player = TestSupport.player(helper, prefix);
        player.moveTo(where.getX() + 0.5, where.getY(), where.getZ() + 0.5, 0.0F, 0.0F);
        return player;
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    private static ItemStack emptyWand() {
        ItemStack wand = TestSupport.fullWand();
        for (ResourceKey<IAspect> p : PrimalOutput.ORDER) {
            WandVisHelper.storeVis(wand, p, 0);
        }
        return wand;
    }

    // ================================================================ the Balanced Shard
    @GameTest(template = "empty", batch = BATCH)
    public static void balanced_shard_is_shapeless_from_six_primal_crystals_and_tagged(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(th("balanced_shard"));
        if (holder.isEmpty() || !(holder.get().value() instanceof CraftingRecipe recipe)) {
            problems.add("no crafting recipe thaumichorizons:balanced_shard");
            TestSupport.done(helper, problems);
            return;
        }
        List<ItemStack> six = new ArrayList<>();
        for (ResourceKey<IAspect> p : PrimalOutput.ORDER) {
            six.add(EssentiaCrystalFactory.of(aspect(level, p), 1));
        }
        for (int shuffle = 0; shuffle < 3; shuffle++) {
            List<ItemStack> grid = new ArrayList<>(six);
            java.util.Collections.rotate(grid, shuffle * 2);
            while (grid.size() < 9) {
                grid.add(ItemStack.EMPTY);
            }
            CraftingInput input = CraftingInput.of(3, 3, grid);
            if (!recipe.matches(input, level)) {
                problems.add("six different primal crystals (rotation " + shuffle + ") do not craft it");
            } else if (!recipe.assemble(input, level.registryAccess()).is(THMachines.BALANCED_SHARD.get())) {
                problems.add("the result is " + recipe.assemble(input, level.registryAccess()));
            }
        }
        List<ItemStack> five = new ArrayList<>(six.subList(0, 5));
        while (five.size() < 9) {
            five.add(ItemStack.EMPTY);
        }
        if (recipe.matches(CraftingInput.of(3, 3, five), level)) {
            problems.add("five crystals craft it");
        }
        List<ItemStack> twin = new ArrayList<>(six.subList(0, 5));
        twin.add(EssentiaCrystalFactory.of(aspect(level, TTAspects.AER), 1));
        while (twin.size() < 9) {
            twin.add(ItemStack.EMPTY);
        }
        if (recipe.matches(CraftingInput.of(3, 3, twin), level)) {
            problems.add("two air crystals and no entropy crystal craft it");
        }
        List<ItemStack> compound = new ArrayList<>(six.subList(0, 5));
        compound.add(EssentiaCrystalFactory.of(aspect(level, ResourceKey.create(IAspect.REGISTRY_KEY,
                ResourceLocation.fromNamespaceAndPath("thaumaturge", "humanus"))), 1));
        while (compound.size() < 9) {
            compound.add(ItemStack.EMPTY);
        }
        if (recipe.matches(CraftingInput.of(3, 3, compound), level)) {
            problems.add("a compound crystal in place of the entropy crystal crafts it");
        }
        TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:balanced_shards"));
        if (!new ItemStack(THMachines.BALANCED_SHARD.get()).is(tag)) {
            problems.add("the Balanced Shard is not in c:balanced_shards");
        }
        TestSupport.done(helper, problems);
    }

    /** Every recipe that used a stand-in now asks for the tag (read from the data, so a regeneration cannot quietly bring the crystal back). */
    @GameTest(template = "empty", batch = BATCH)
    public static void stand_ins_are_replaced_by_the_balanced_shard(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var resources = helper.getLevel().getServer().getResourceManager();
        for (String path : List.of("recipe/self_infusion/morphic.json", "recipe/creature_infusion/familiar.json", "recipe/infusion/ethereal_shard.json",
                "recipe/crucible/shard_trans_aer.json", "recipe/crucible/shard_trans_perditio.json")) {
            var res = resources.getResource(th(path));
            if (res.isEmpty()) {
                problems.add("missing " + path);
                continue;
            }
            try (var reader = res.get().openAsReader()) {
                String text = reader.lines().collect(java.util.stream.Collectors.joining(" "));
                if (!text.contains("c:balanced_shards")) {
                    problems.add(path + " does not use the c:balanced_shards tag");
                }
                if (path.contains("shard_trans") && text.contains("crystal_aspect") && text.indexOf("crystal_aspect") < text.indexOf("result")) {
                    problems.add(path + " still has a primal crystal as its catalyst");
                }
                if (path.contains("morphic") && text.contains("essentia_crystal")) {
                    problems.add(path + " still holds an essentia crystal");
                }
                if (path.contains("familiar") && text.contains("essentia_crystal")) {
                    problems.add(path + " still holds an essentia crystal");
                }
            } catch (java.io.IOException e) {
                problems.add(path + ": " + e);
            }
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ Vis Dynamo
    @GameTest(template = "empty", batch = BATCH)
    public static void vis_dynamo_hold_costs_and_output(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        level.setBlock(pos, THMachines.VIS_DYNAMO.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(pos) instanceof VisDynamoBlockEntity dynamo)) {
            problems.add("no vis dynamo block entity");
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer p = player(helper, "h6d", pos.east(1));
        // an empty wand pays nothing and does not start it
        if (dynamo.hold(level, p, emptyWand()) || dynamo.isActive()) {
            problems.add("an empty wand started the dynamo");
        }
        // a full wand pays 40 cV per primal through its own discount
        ItemStack wand = TestSupport.fullWand();
        int[] before = new int[6];
        for (int i = 0; i < 6; i++) {
            before[i] = WandVisHelper.getVis(wand, PrimalOutput.ORDER.get(i));
        }
        if (!dynamo.hold(level, p, wand) || !dynamo.isActive()) {
            problems.add("a full wand did not start it");
        }
        for (int i = 0; i < 6; i++) {
            ResourceKey<IAspect> key = PrimalOutput.ORDER.get(i);
            int expected = (int) (40 * WandVisHelper.getConsumptionModifier(wand, p, key, false));
            int paid = before[i] - WandVisHelper.getVis(wand, key);
            if (expected <= 0 || paid != expected) {
                problems.add(key.location().getPath() + ": paid " + paid + ", wanted " + expected + " (40 cV through the wand's discount)");
            }
        }
        VisDynamoBlockEntity.serverTick(level, pos, level.getBlockState(pos), dynamo);
        for (ResourceKey<IAspect> key : PrimalOutput.ORDER) {
            if (dynamo.output().availableCentivis(key) != 5) {
                problems.add(key.location().getPath() + ": offers " + dynamo.output().availableCentivis(key) + " cV, want 5 per tick");
            }
        }
        if (!dynamo.output().canSupply()) {
            problems.add("it cannot supply (a relay would never link to it)");
        }
        // a drain takes at most the tick's 5 and a rolled-back drain gives it back
        try (Transaction tx = Transaction.openRoot()) {
            int got = dynamo.output().drainCentivis(AER, 8, tx);
            if (got != 5) {
                problems.add("a drain of 8 returned " + got);
            }
            if (dynamo.output().availableCentivis(AER) != 0) {
                problems.add("the tick's budget survived a drain");
            }
        }
        if (dynamo.output().availableCentivis(AER) != 5) {
            problems.add("an uncommitted drain was not rolled back");
        }
        try (Transaction tx = Transaction.openRoot()) {
            dynamo.output().drainCentivis(AER, 3, tx);
            tx.commit();
        }
        if (dynamo.output().availableCentivis(AER) != 2) {
            problems.add("a committed drain of 3 left " + dynamo.output().availableCentivis(AER));
        }
        // a disabled primal is neither paid nor offered
        dynamo.toggle(0);
        int aerBefore = WandVisHelper.getVis(wand, AER);
        dynamo.hold(level, p, wand);
        if (WandVisHelper.getVis(wand, AER) != aerBefore) {
            problems.add("a disabled primal was paid for");
        }
        VisDynamoBlockEntity.serverTick(level, pos, level.getBlockState(pos), dynamo);
        if (dynamo.output().availableCentivis(AER) != 0 || dynamo.output().availableCentivis(TTAspects.TERRA) != 5) {
            problems.add("toggle: aer " + dynamo.output().availableCentivis(AER) + ", terra " + dynamo.output().availableCentivis(TTAspects.TERRA));
        }
        // it lets go 10 ticks after the last payment
        helper.runAfterDelay(VisDynamoBlockEntity.LINGER + 4, () -> {
            if (dynamo.isActive() || dynamo.output().availableCentivis(TTAspects.TERRA) != 0) {
                problems.add("still supplying 14 ticks after the last payment");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** The hold itself: the use-tick event, a wand aimed at the block, every 5 ticks, unfocused wands only. */
    @GameTest(template = "empty", batch = BATCH)
    public static void vis_dynamo_hold_event_needs_an_aimed_unfocused_wand(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 0);
        level.setBlock(pos, THMachines.VIS_DYNAMO.get().defaultBlockState(), 3);
        VisDynamoBlockEntity dynamo = (VisDynamoBlockEntity) level.getBlockEntity(pos);
        ServerPlayer p = TestSupport.player(helper, "h6e");
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5, 0.0F, 0.0F);
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
        ItemStack wand = TestSupport.fullWand();
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        int before = WandVisHelper.getVis(wand, AER);
        // off the 5 tick beat: nothing
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Tick(p, wand, 71999));
        if (WandVisHelper.getVis(wand, AER) != before || dynamo.isActive()) {
            problems.add("a tick off the 5 tick beat paid");
        }
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Tick(p, wand, 70000));
        if (WandVisHelper.getVis(wand, AER) >= before || !dynamo.isActive()) {
            problems.add("the aimed hold did not pay (aer " + before + " -> " + WandVisHelper.getVis(wand, AER) + ", active " + dynamo.isActive() + ")");
        }
        // looking away: nothing
        ItemStack wand2 = TestSupport.fullWand();
        VisDynamoBlockEntity other = dynamo;
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5, 0.0F, -80.0F);
        int b2 = WandVisHelper.getVis(wand2, AER);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Tick(p, wand2, 70000));
        if (WandVisHelper.getVis(wand2, AER) != b2) {
            problems.add("a wand aimed at the sky paid " + other);
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ Essentia Dynamo
    @GameTest(template = "empty", batch = BATCH)
    public static void essentia_dynamo_numbers(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        level.setBlock(pos, THMachines.ESSENTIA_DYNAMO.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(pos) instanceof EssentiaDynamoBlockEntity dynamo)) {
            problems.add("no essentia dynamo block entity");
            TestSupport.done(helper, problems);
            return;
        }
        Holder<IAspect> aer = aspect(level, AER);
        // connects and pulls from below only
        for (Direction d : Direction.values()) {
            if (dynamo.connectsOn(d) != (d == Direction.DOWN)) {
                problems.add("connectsOn(" + d + ") is " + dynamo.connectsOn(d));
            }
        }
        if (dynamo.pull(Direction.DOWN).strength() != 128 || dynamo.pull(Direction.UP).strength() != 0) {
            problems.add("suction: down " + dynamo.pull(Direction.DOWN).strength() + ", up " + dynamo.pull(Direction.UP).strength());
        }
        if (dynamo.insert(aer, 1, Direction.UP, false) != 0 || dynamo.ticksProvided() != 0) {
            problems.add("it took essentia from the top");
        }
        if (dynamo.insert(aer, 1, Direction.DOWN, false) != 1 || dynamo.ticksProvided() != 21) {
            problems.add("one unit gave " + dynamo.ticksProvided() + " ticks, want 21");
        }
        if (dynamo.insert(aer, 1, Direction.DOWN, true) != 0 || dynamo.pull(Direction.DOWN).strength() != 0) {
            problems.add("it takes a second unit while 21 ticks are left");
        }
        // 21 ticks of 12 cV on the one primal = 252 cV, then nothing
        long offered = dynamo.output().availableCentivis(AER);
        int ticks = 1;
        for (int i = 0; i < 30; i++) {
            EssentiaDynamoBlockEntity.serverTick(level, pos, level.getBlockState(pos), dynamo);
            long now = dynamo.output().availableCentivis(AER);
            if (now > 0) {
                ticks++;
            }
            offered += now;
        }
        if (offered != 252 || ticks != 21) {
            problems.add("an air unit offered " + offered + " cV over " + ticks + " ticks, want 252 over 21");
        }
        if (dynamo.pull(Direction.DOWN).strength() != 128) {
            problems.add("no suction once the unit is spent");
        }
        // the split: 12 / primal count each, whole numbers
        int tested = 0;
        for (Holder.Reference<IAspect> a : level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY).holders().toList()) {
            int n = EssentiaDynamoBlockEntity.primalsOf(a).size();
            if (n == 0) {
                continue;
            }
            int[] split = EssentiaDynamoBlockEntity.split(level, a.key());
            int each = 12 / n;
            int sum = 0;
            int nonzero = 0;
            for (int v : split) {
                sum += v;
                if (v != 0) {
                    nonzero++;
                    if (v != each) {
                        problems.add(a.key().location() + ": a primal gets " + v + ", want " + each);
                    }
                }
            }
            if (nonzero != n || sum != each * n) {
                problems.add(a.key().location() + ": " + nonzero + " primals / sum " + sum + " for " + n);
            }
            tested++;
        }
        if (tested < 40) {
            problems.add("only " + tested + " aspects tested");
        }
        // capabilities: a vis source and an essentia conduit
        if (level.getCapability(VisRelayCapabilities.SOURCE, pos, null) == null) {
            problems.add("no vis relay source capability");
        }
        if (level.getCapability(EssentiaCapabilities.CONDUIT, pos, Direction.DOWN) == null) {
            problems.add("no essentia conduit capability");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ Node Monitor
    @GameTest(template = "empty", batch = BATCH)
    public static void node_monitor_signals_at_one_point_or_nothing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos nodePos = at(helper, 1, 1, 1);
        BlockPos monPos = nodePos.east();
        level.setBlock(nodePos, TTBlocks.NODE.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(nodePos) instanceof BlockEntityNode node)) {
            problems.add("no node");
            TestSupport.done(helper, problems);
            return;
        }
        Holder<IAspect> aer = aspect(level, AER);
        Holder<IAspect> ignis = aspect(level, TTAspects.IGNIS);
        node.setAspects(AspectList.of(new AspectInstance(aer, 5), new AspectInstance(ignis, 4)));
        BlockState monitor = THMachines.NODE_MONITOR.get().defaultBlockState().setValue(NodeMonitorBlock.FACING, Direction.WEST);
        if (!monitor.canSurvive(level, monPos)) {
            problems.add("it cannot be placed against a node");
        }
        if (monitor.setValue(NodeMonitorBlock.FACING, Direction.EAST).canSurvive(level, monPos)) {
            problems.add("it can be placed against nothing");
        }
        level.setBlock(monPos, monitor, 3);
        if (!(level.getBlockEntity(monPos) instanceof NodeMonitorBlockEntity)) {
            problems.add("no monitor block entity");
        }
        java.util.function.IntSupplier signal = () -> level.getBlockState(monPos).getSignal(level, monPos, Direction.EAST);
        java.util.function.Consumer<String> poll = what -> NodeMonitorBlockEntity.poll(level, monPos, level.getBlockState(monPos));
        poll.accept("start");
        if (signal.getAsInt() != 0) {
            problems.add("a full node gives " + signal.getAsInt());
        }
        node.drain(aer, 3);   // 2 left
        poll.accept("2");
        if (signal.getAsInt() != 0) {
            problems.add("2 points left gives " + signal.getAsInt());
        }
        node.drain(aer, 1);   // 1 left
        poll.accept("1");
        if (signal.getAsInt() != 15 || level.getBlockState(monPos).getDirectSignal(level, monPos, Direction.EAST) != 15) {
            problems.add("1 point left gives " + signal.getAsInt() + " (want 15, weak and strong)");
        }
        node.fill(aer, 4);
        poll.accept("refilled");
        if (signal.getAsInt() != 0) {
            problems.add("a recovered aspect still gives " + signal.getAsInt());
        }
        node.drain(ignis, 4);   // drained to 0: the original missed this
        poll.accept("0");
        if (signal.getAsInt() != 15) {
            problems.add("an aspect drained to 0 gives " + signal.getAsInt() + " (want 15)");
        }
        // a node with no aspects at all is not an alarm
        node.setAspects(AspectList.EMPTY);
        poll.accept("none");
        if (signal.getAsInt() != 0) {
            problems.add("an empty node gives " + signal.getAsInt());
        }
        // the node goes: the monitor goes with it
        level.setBlock(nodePos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        if (!level.getBlockState(monPos).isAir()) {
            problems.add("the monitor stayed after its node was removed");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ Ethereal Shard
    @GameTest(template = "empty", batch = BATCH)
    public static void ethereal_shard_capacity_tapping_and_drops(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = at(helper, 1, 1, 1);
        level.setBlock(pos, THMachines.ETHEREAL_SHARD.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(pos) instanceof EtherealShardBlockEntity shard)) {
            problems.add("no shard block entity");
            TestSupport.done(helper, problems);
            return;
        }
        if (!(shard instanceof BlockEntityNode)) {
            problems.add("it is not a node");
        }
        Holder<IAspect> aer = aspect(level, AER);
        ServerPlayer p = player(helper, "h6s", pos.east(2));
        if (!shard.getAspectsBase().isEmpty()) {
            problems.add("a new shard has capacity");
        }
        // right-click with 3 air essences: +12 capacity, the whole stack is used
        // an essentia crystal is no longer taken (it was the stand-in)
        ItemStack crystal = EssentiaCrystalFactory.of(aer, 2);
        level.getBlockState(pos).useItemOn(crystal, level, p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        if (!shard.getAspectsBase().isEmpty() || crystal.getCount() != 2) {
            problems.add("an essentia crystal changed the shard");
        }
        ItemStack stack = dev.movingcastle.thaumichorizons.item.WispEssenceItem.of(aer, 3);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        level.getBlockState(pos).useItemOn(stack, level, p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        if (shard.getAspectsBase().amountOf(aer) != 12 || !stack.isEmpty()) {
            problems.add("3 essences gave capacity " + shard.getAspectsBase().amountOf(aer) + " and left " + stack);
        }
        // an item that is not an essence does nothing
        ItemStack dirt = new ItemStack(Items.DIRT, 2);
        level.getBlockState(pos).useItemOn(dirt, level, p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        if (shard.getAspectsBase().amountOf(aer) != 12 || dirt.getCount() != 2) {
            problems.add("dirt changed the shard");
        }
        // it never fills itself (no feeding, no decay): ticks without a relay change nothing
        for (int i = 0; i < 100; i++) {
            shard.serverTick(level, pos);
        }
        if (shard.stored(aer) != 0 || shard.getAspectsBase().amountOf(aer) != 12) {
            problems.add("it changed by itself: stored " + shard.stored(aer) + ", capacity " + shard.getAspectsBase().amountOf(aer));
        }
        // wands tap it like a node, capped by what it holds
        shard.fill(aer, 12);
        ItemStack wand = TestSupport.fullWand();
        WandVisHelper.storeVis(wand, AER, 0);
        boolean tapped = false;
        for (int i = 0; i < 6 && !tapped; i++) {
            tapped = shard.drainToWand(level, p, wand, 5);
        }
        if (!tapped || WandVisHelper.getVis(wand, AER) <= 0 || shard.stored(aer) >= 12) {
            problems.add("tapping: tapped " + tapped + ", wand aer " + WandVisHelper.getVis(wand, AER) + ", shard " + shard.stored(aer));
        }
        // breaking it drops the block and capacity / 4 essences of each aspect, whatever it still holds
        level.destroyBlock(pos, true);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0));
        int essences = 0;
        int blocks = 0;
        for (ItemEntity e : drops) {
            if (e.getItem().is(THMachines.ETHEREAL_SHARD_ITEM.get())) {
                blocks += e.getItem().getCount();
            } else if (e.getItem().is(THPlanar.WISP_ESSENCE.get())
                    && dev.movingcastle.thaumichorizons.item.WispEssenceItem.aspectOf(e.getItem()) != null
                    && dev.movingcastle.thaumichorizons.item.WispEssenceItem.aspectOf(e.getItem()).equals(aer)) {
                essences += e.getItem().getCount();
            }
        }
        if (essences != 3 || blocks != 1) {
            problems.add("breaking dropped " + essences + " essences and " + blocks + " shards, want 3 and 1");
        }
        TestSupport.done(helper, problems);
    }

    /** A vis dynamo held full, a relay, and a shard with room: the shard fills from the relay at the dynamo's rate. */
    @GameTest(template = "big", batch = BATCH, timeoutTicks = 600)
    public static void ethereal_shard_fills_from_a_relay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos dynamoPos = at(helper, 2, 1, 2);
        BlockPos relayPos = at(helper, 5, 1, 2);
        BlockPos shardPos = at(helper, 8, 1, 2);
        level.setBlock(dynamoPos, THMachines.VIS_DYNAMO.get().defaultBlockState(), 3);
        level.setBlock(relayPos, TTBlocks.VIS_RELAY.get().defaultBlockState(), 3);
        level.setBlock(shardPos, THMachines.ETHEREAL_SHARD.get().defaultBlockState(), 3);
        VisDynamoBlockEntity dynamo = (VisDynamoBlockEntity) level.getBlockEntity(dynamoPos);
        EtherealShardBlockEntity shard = (EtherealShardBlockEntity) level.getBlockEntity(shardPos);
        Holder<IAspect> aer = aspect(level, AER);
        shard.setCapacity(AspectList.of(new AspectInstance(aer, 4)));
        ((BlockEntityVisRelay) level.getBlockEntity(relayPos)).refreshLink(level);
        ServerPlayer p = player(helper, "h6r", dynamoPos.south(2));
        ItemStack wand = TestSupport.fullWand();
        helper.onEachTick(() -> {
            if (level.getGameTime() % 5 == 0) {
                WandVisHelper.fill(wand);
                dynamo.hold(level, p, wand);
            }
        });
        helper.succeedWhen(() -> {
            if (shard.stored(aer) < 2) {
                helper.fail("the shard holds " + shard.stored(aer) + " air after " + helper.getTick() + " ticks");
            }
        });
    }

    // ================================================================ the potions
    @GameTest(template = "empty", batch = BATCH)
    public static void potions_do_what_the_original_did(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos spot = at(helper, 1, 1, 1);
        for (String id : List.of("vis_boost", "vis_generation", "item_vacuum", "static_shock", "photosynthesis")) {
            if (!BuiltInRegistries.MOB_EFFECT.containsKey(th(id))) {
                problems.add("effect " + id + " is not registered");
            }
        }
        ServerPlayer p = player(helper, "h6p", spot);
        // Vis Generation: every 20 - 3 x amplifier ticks, a primal orb of 1
        if (!THMachines.VIS_GENERATION.value().shouldApplyEffectTickThisTick(20, 0) || THMachines.VIS_GENERATION.value().shouldApplyEffectTickThisTick(19, 0)
                || !THMachines.VIS_GENERATION.value().shouldApplyEffectTickThisTick(11, 3) || THMachines.VIS_GENERATION.value().shouldApplyEffectTickThisTick(10, 3)) {
            problems.add("vis generation beat is not 20 - 3 x amplifier");
        }
        THMachines.VIS_GENERATION.value().applyEffectTick(p, 0);
        List<EntityAspectOrb> orbs = level.getEntitiesOfClass(EntityAspectOrb.class, new AABB(spot).inflate(4.0));
        if (orbs.size() != 1 || orbs.get(0).getValue() != 1 || orbs.get(0).getAspect() == null || !TTAspects.PRIMALS.contains(orbs.get(0).getAspect())) {
            problems.add("vis generation made " + orbs.size() + " orbs");
        }
        // Item Vacuum: items within 10 + 2 x amplifier are pulled toward the bearer by 0.1 a tick, items beyond are not
        ItemEntity near = new ItemEntity(level, spot.getX() + 5.5, spot.getY() + 0.5, spot.getZ() + 0.5, new ItemStack(Items.DIRT));
        ItemEntity mid = new ItemEntity(level, spot.getX() + 13.5, spot.getY() + 0.5, spot.getZ() + 0.5, new ItemStack(Items.DIRT));
        ItemEntity far = new ItemEntity(level, spot.getX() + 20.5, spot.getY() + 0.5, spot.getZ() + 0.5, new ItemStack(Items.DIRT));
        for (ItemEntity e : List.of(near, mid, far)) {
            e.setDeltaMovement(Vec3.ZERO);
            e.setNoGravity(true);
            level.addFreshEntity(e);
        }
        THMachines.ITEM_VACUUM.value().applyEffectTick(p, 0);
        if (near.getDeltaMovement().x > -0.05 || mid.getDeltaMovement().x != 0.0 || far.getDeltaMovement().x != 0.0) {
            problems.add("vacuum 0: near " + near.getDeltaMovement().x + ", 13 blocks " + mid.getDeltaMovement().x + ", far " + far.getDeltaMovement().x);
        }
        THMachines.ITEM_VACUUM.value().applyEffectTick(p, 2);
        if (mid.getDeltaMovement().x > -0.05) {
            problems.add("vacuum 2 does not reach 13 blocks");
        }
        for (int i = 0; i < 10; i++) {
            THMachines.ITEM_VACUUM.value().applyEffectTick(p, 0);
        }
        if (near.getDeltaMovement().x < -0.35 - 1.0E-6) {
            problems.add("vacuum speed passed the 0.35 cap: " + near.getDeltaMovement().x);
        }
        // Static Shock: amplifier 49 makes the chance certain; one point to a neighbour within 10, none beyond
        Mob target = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 1, 1);
        Mob distant = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 1, 13);
        float before = target.getHealth();
        float distantBefore = distant.getHealth();
        THMachines.STATIC_SHOCK.value().applyEffectTick(p, 49);
        // (a zombie may wear armor: the hit is 1 point before it)
        if (target.getHealth() >= before || target.getHealth() < before - 1.0F || distant.getHealth() != distantBefore) {
            problems.add("shock: near " + before + " -> " + target.getHealth() + ", far " + distantBefore + " -> " + distant.getHealth());
        }
        TestSupport.done(helper, problems);
    }

    /** Photosynthesis heals 0.5 in daylight under open sky only (the sky brightness follows the clock a tick later, hence the waits). */
    @GameTest(template = "empty", batch = BATCH)
    public static void photosynthesis_heals_only_in_daylight(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        LivingEntity patient = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 2, 1, 2);
        patient.setInvulnerable(true);
        patient.setHealth(5.0F);
        if (!level.canSeeSky(patient.blockPosition())) {
            problems.add("the test arena has no open sky");
            TestSupport.done(helper, problems);
            return;
        }
        level.setDayTime(18000);
        helper.runAfterDelay(4, () -> {
            THMachines.PHOTOSYNTHESIS.value().applyEffectTick(patient, 0);
            if (patient.getHealth() != 5.0F) {
                problems.add("photosynthesis healed at night: " + patient.getHealth());
            }
            level.setDayTime(6000);
            helper.runAfterDelay(4, () -> {
                THMachines.PHOTOSYNTHESIS.value().applyEffectTick(patient, 0);
                if (patient.getHealth() != 5.5F) {
                    problems.add("photosynthesis in daylight: 5.0 -> " + patient.getHealth());
                }
                if (!THMachines.PHOTOSYNTHESIS.value().shouldApplyEffectTickThisTick(15, 0) || THMachines.PHOTOSYNTHESIS.value().shouldApplyEffectTickThisTick(14, 0)
                        || !THMachines.PHOTOSYNTHESIS.value().shouldApplyEffectTickThisTick(9, 3)) {
                    problems.add("photosynthesis beat is not 15 - 2 x amplifier");
                }
                TestSupport.done(helper, problems);
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void serconverter_has_the_vis_potions_back(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var seroconverter = dev.movingcastle.thaumichorizons.blood.SyringeAffinity.class;
        List<ResourceLocation> aspects = dev.movingcastle.thaumichorizons.blood.SyringeAffinity.aspects();
        int vis = 0;
        for (int i = 0; i < aspects.size(); i++) {
            for (var e : dev.movingcastle.thaumichorizons.blood.SyringeAffinity.weights(i).keySet()) {
                if (e.getNamespace().equals("thaumichorizons")) {
                    vis++;
                    if (!BuiltInRegistries.MOB_EFFECT.containsKey(e)) {
                        problems.add(e + " is in the affinity table but not registered");
                    }
                }
            }
        }
        if (vis < 10 || seroconverter == null) {
            problems.add("only " + vis + " Horizons potion rows in the table");
        }
        TestSupport.done(helper, problems);
    }
}
