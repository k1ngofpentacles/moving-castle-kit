package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectCapabilities;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.IAspectSource;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaAccess;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.api.golems.seals.SealPos;
import com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.content.golem.GolemProperties;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealEntity;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealHandler;
import com.leclowndu93150.thaumaturge.api.golems.tasks.Task;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal;
import com.leclowndu93150.thaumaturge.content.infusion.EssentiaSources;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTGolemParts;
import dev.movingcastle.gadomancy.condenser.CondenserColumn;
import dev.movingcastle.gadomancy.condenser.CondenserPart;
import dev.movingcastle.gadomancy.condenser.EssentiaCondenserBlock;
import dev.movingcastle.gadomancy.condenser.EssentiaCondenserEntity;
import dev.movingcastle.gadomancy.golem.CarriedEssentia;
import dev.movingcastle.gadomancy.item.ElementOfDarknessItem;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GItems;
import dev.movingcastle.gadomancy.registry.GSeals;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G3-3: the Essentia Condenser (forming and the vis it costs, the storage caps, the pull from sources, the golem's Fill seal, tubes never
 * connecting, the matrix and mirror source, consuming an Element from an ancient pedestal, breaking, saving, the entity pull) and the
 * Element of Darkness (blindness within 8, no despawn).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyCondenserTests {
    private static final String BATCH = "gadomancy_condenser";
    private static final ResourceKey<IAspect> AQUA = TTAspects.AQUA;

    private GadomancyCondenserTests() {
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    /** Three unformed condensers; returns the lowest position. */
    private static BlockPos stack(ServerLevel level, BlockPos lowest) {
        for (int i = 0; i < 3; i++) {
            level.setBlock(lowest.above(i), GBlocks.ESSENTIA_CONDENSER.get().defaultBlockState(), 3);
        }
        return lowest;
    }

    private static EssentiaCondenserEntity formed(ServerLevel level, BlockPos lowest, int amountAqua, int size) {
        stack(level, lowest);
        CondenserColumn.form(level, lowest);
        EssentiaCondenserEntity master = (EssentiaCondenserEntity) level.getBlockEntity(lowest);
        AspectList list = AspectList.EMPTY;
        if (amountAqua > 0) {
            list = list.add(aspect(level, AQUA), amountAqua);
        }
        master.setMasterAspects(list, size);
        return master;
    }

    private static EssentiaCondenserEntity at(ServerLevel level, BlockPos pos) {
        return (EssentiaCondenserEntity) level.getBlockEntity(pos);
    }

    private static CondenserPart part(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.is(GBlocks.ESSENTIA_CONDENSER.get()) ? s.getValue(EssentiaCondenserBlock.PART) : null;
    }

    private static AbstractBlockEntityJar jar(ServerLevel level, BlockPos pos, int amount) {
        level.setBlock(pos, TTBlocks.JAR_NORMAL.get().defaultBlockState(), 3);
        AbstractBlockEntityJar jar = (AbstractBlockEntityJar) level.getBlockEntity(pos);
        if (amount > 0) {
            jar.fill(aspect(level, AQUA), amount);
        }
        return jar;
    }

    private static boolean strike(ServerPlayer player, BlockPos pos) {
        PlayerInteractEvent.RightClickBlock event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
        NeoForge.EVENT_BUS.post(event);
        return event.isCanceled();
    }

    /** A wand click needs the research, three unformed condensers and the vis (aqua 140, terra 80, aer 150, ordo 20, perditio 140); it pays exactly once. */
    @GameTest(batch = BATCH, template = "empty")
    public static void condenser_forming_needs_research_and_pays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos low = stack(level, helper.absolutePos(new BlockPos(7, 1, 7)));
        ServerPlayer player = TestSupport.player(helper, "g33f");
        ItemStack wand = TestSupport.fullWand();
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        int aquaBefore = WandVisHelper.getVis(wand, TTAspects.AQUA);
        if (strike(player, low.above()) || part(level, low) != CondenserPart.NONE) {
            problems.add("formed or consumed the click without the research");
        }
        ResearchManager.complete(player, CondenserColumn.RESEARCH);
        if (!strike(player, low.above())) {
            problems.add("a click on the middle block with the research was not consumed");
        }
        if (part(level, low) != CondenserPart.BOTTOM || part(level, low.above()) != CondenserPart.MIDDLE || part(level, low.above(2)) != CondenserPart.TOP) {
            problems.add("parts are " + part(level, low) + "/" + part(level, low.above()) + "/" + part(level, low.above(2)) + " (bottom/middle/top)");
        }
        int paid = aquaBefore - WandVisHelper.getVis(wand, TTAspects.AQUA);
        int exact = (int) (14000.0F * WandVisHelper.getConsumptionModifier(wand, player, TTAspects.AQUA, true));
        if (paid != exact) {
            problems.add("paid " + paid + " centivis of aqua, the original's arithmetic gives " + exact);
        }
        int aer = WandVisHelper.getVis(wand, TTAspects.AER);
        strike(player, low);
        if (WandVisHelper.getVis(wand, TTAspects.AER) != aer) {
            problems.add("a click on a formed column paid again");
        }
        // two stacked only: nothing forms
        BlockPos two = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlock(two, GBlocks.ESSENTIA_CONDENSER.get().defaultBlockState(), 3);
        level.setBlock(two.above(), GBlocks.ESSENTIA_CONDENSER.get().defaultBlockState(), 3);
        if (strike(player, two) || part(level, two) != CondenserPart.NONE) {
            problems.add("two condensers formed");
        }
        TestSupport.done(helper, problems);
    }

    /** Every aspect up to 800 at size 0 and 2200 at size 1; the cap is respected and simulate changes nothing. */
    @GameTest(batch = BATCH, template = "empty")
    public static void condenser_caps_800_and_2200(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        EssentiaCondenserEntity master = formed(level, low, 0, 0);
        EssentiaCondenserEntity middle = at(level, low.above());
        Holder<IAspect> aqua = aspect(level, AQUA);
        Holder<IAspect> aer = aspect(level, TTAspects.AER);
        if (middle.insert(aqua, 5, Direction.NORTH, true) != 5 || master.getAspects().amountOf(aqua) != 0) {
            problems.add("a simulated insert changed or refused");
        }
        int in = middle.insert(aqua, 1000, Direction.NORTH, false);
        if (in != 800 || master.getAspects().amountOf(aqua) != 800 || middle.insert(aqua, 1, Direction.EAST, false) != 0) {
            problems.add("size 0 took " + in + " (want 800) and refused more: " + master.getAspects().amountOf(aqua));
        }
        if (middle.insert(aer, 10, Direction.SOUTH, false) != 10) {
            problems.add("a second aspect was not stored beside the first");
        }
        master.setMasterAspects(AspectList.EMPTY, 1);
        if (middle.insert(aqua, 5000, Direction.WEST, false) != 2200) {
            problems.add("size 1 did not take 2200");
        }
        master.setMasterAspects(AspectList.EMPTY, 8);
        if (EssentiaCondenserEntity.capacityFor(8) != 12000 || middle.insert(aqua, 20000, Direction.NORTH, false) != 12000) {
            problems.add("size 8 is not 12000");
        }
        // faces: only the middle's four sides
        if (middle.insert(aqua, 1, Direction.UP, true) != 0 || at(level, low).insert(aqua, 1, Direction.NORTH, true) != 0
                || at(level, low.above(2)).insert(aqua, 1, Direction.NORTH, true) != 0) {
            problems.add("a face other than the middle's four sides took essentia");
        }
        TestSupport.done(helper, problems);
    }

    /** One essentia per 10 ticks from a source holding no more in total than the condenser; none from a fuller one. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void condenser_pulls_one_per_ten_ticks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        EssentiaCondenserEntity master = formed(level, low, 5, 0);
        AbstractBlockEntityJar poor = jar(level, low.east(2), 4);
        AbstractBlockEntityJar rich = jar(level, low.west(2), 10);
        helper.runAfterDelay(125, () -> {
            List<String> problems = new ArrayList<>();
            Holder<IAspect> aqua = aspect(level, AQUA);
            // the poor jar (4 <= 5) gave at ticks 100, 110 and 120, the rich one (10 > total) at no point until the total passed it
            if (poor.amount() + rich.amount() + master.getAspects().amountOf(aqua) != 19) {
                problems.add("essentia was created or lost: " + poor.amount() + " + " + rich.amount() + " + " + master.getAspects().amountOf(aqua));
            }
            if (poor.amount() != 1 || master.getAspects().amountOf(aqua) != 8 || rich.amount() != 10) {
                problems.add("after 125 ticks: poor jar " + poor.amount() + " (want 1), condenser " + master.getAspects().amountOf(aqua)
                        + " (want 8), rich jar " + rich.amount() + " (want 10)");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** An empty condenser pulls nothing (the original: the first bit must be inserted by a golem). */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void condenser_empty_pulls_nothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        EssentiaCondenserEntity master = formed(level, low, 0, 0);
        AbstractBlockEntityJar jar = jar(level, low.east(2), 4);
        helper.runAfterDelay(125, () -> {
            List<String> problems = new ArrayList<>();
            if (jar.amount() != 4 || !master.getAspects().isEmpty()) {
                problems.add("an empty condenser pulled from a jar: jar " + jar.amount());
            }
            TestSupport.done(helper, problems);
        });
    }

    /** A golem with our Fill seal on a middle side delivers; the other parts and a tube never connect. */
    @GameTest(batch = BATCH, template = "empty")
    public static void condenser_fill_seal_delivers_and_tubes_never_connect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        EssentiaCondenserEntity master = formed(level, low, 0, 0);
        BlockPos middle = low.above();
        for (Direction d : Direction.values()) {
            IEssentiaConduit c = EssentiaAccess.conduit(level, middle, d);
            if (c == null || c.connectsOn(d) || c.releasesOn(d)) {
                problems.add("the middle connects or releases on " + d + " (tubes must never connect)");
            }
            if (c != null && c.receivesOn(d) != d.getAxis().isHorizontal()) {
                problems.add("receivesOn(" + d + ") is " + c.receivesOn(d));
            }
            IEssentiaConduit other = EssentiaAccess.conduit(level, low, d);
            if (other != null && (other.receivesOn(d) || other.connectsOn(d))) {
                problems.add("the master takes essentia on " + d);
            }
        }
        IEssentiaConduit north = EssentiaAccess.conduit(level, middle, Direction.NORTH);
        if (north == null || north.pull(Direction.NORTH).strength() != 16 || north.pull(Direction.NORTH).aspect() != null) {
            problems.add("the middle's pull on a side is not any(16)");
        }
        BlockPos src = low.east(3);
        AbstractBlockEntityJar source = jar(level, src, 250);
        ServerPlayer p = TestSupport.player(helper, "g33s");
        EntityThaumaturgeGolem golem = TTEntities.THAUMATURGE_GOLEM.get().create(level);
        golem.setValidSpawn();
        golem.applyBuild(GolemProperties.createDefault().withMaterial(TTGolemParts.IRON.get()));
        golem.setPos(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        golem.setNoAi(true);
        level.addFreshEntity(golem);
        SealPos drawAt = new SealPos(src, Direction.UP);
        SealPos fillAt = new SealPos(middle, Direction.NORTH);
        boolean placedDraw = SealHandler.place(level, drawAt, ResourceLocation.fromNamespaceAndPath("gadomancy", "essentia_draw"), GSeals.ESSENTIA_DRAW.get(), p);
        boolean placedFill = SealHandler.place(level, fillAt, ResourceLocation.fromNamespaceAndPath("gadomancy", "essentia_fill"), GSeals.ESSENTIA_FILL.get(), p);
        if (!placedDraw || !placedFill) {
            problems.add("could not place the seals (draw " + placedDraw + ", fill on the middle's north face " + placedFill + ")");
        } else {
            SealEntity draw = SealHandler.getSealEntity(level, drawAt);
            SealEntity fill = SealHandler.getSealEntity(level, fillAt);
            Task drawTask = Task.atBlock(draw.pos(), draw.pos().pos());
            if (!draw.behavior().canPerform(draw, golem, drawTask)) {
                problems.add("the golem could not draw");
            } else {
                draw.behavior().completeTask(level, draw, golem, drawTask);
            }
            Task fillTask = Task.atBlock(fill.pos(), fill.pos().pos());
            if (!fill.behavior().canPerform(fill, golem, fillTask)) {
                problems.add("the golem carrying essentia could not take the Fill task at the middle block");
            } else {
                fill.behavior().completeTask(level, fill, golem, fillTask);
                int got = master.getAspects().amountOf(aspect(level, AQUA));
                if (got != 125 || source.amount() != 125 || CarriedEssentia.get(golem) != null) {
                    problems.add("after the Fill task: condenser " + got + " (want 125), source " + source.amount() + " (want 125)");
                }
            }
            SealHandler.removeSealEntity(level, drawAt, true);
            SealHandler.removeSealEntity(level, fillAt, true);
        }
        golem.discard();
        TestSupport.done(helper, problems);
    }

    /** The host infusion matrix and the essentia mirrors draw from the middle and mirrors may insert into it. */
    @GameTest(batch = BATCH, template = "empty")
    public static void condenser_is_a_source_for_the_matrix(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        EssentiaCondenserEntity master = formed(level, low, 10, 0);
        Holder<IAspect> aqua = aspect(level, AQUA);
        for (BlockPos p : new BlockPos[] {low, low.above(), low.above(2)}) {
            Object c = level.getCapability(AspectCapabilities.CONTAINER, p, null);
            if ((p.equals(low.above())) != (c instanceof IAspectSource)) {
                problems.add("the aspect container capability at " + p.subtract(low) + " is " + c);
            }
        }
        EssentiaSources sources = new EssentiaSources(low.east(4), 12);
        if (!sources.drain(level, aqua, 20) || master.getAspects().amountOf(aqua) != 9) {
            problems.add("the host's EssentiaSources.drain did not take one from the middle: " + master.getAspects().amountOf(aqua));
        }
        EssentiaSources into = new EssentiaSources(low.east(4), 12);
        if (!into.insert(level, aqua, 20) || master.getAspects().amountOf(aqua) != 10) {
            problems.add("the host's EssentiaSources.insert did not put one into the middle: " + master.getAspects().amountOf(aqua));
        }
        IAspectSource source = (IAspectSource) level.getCapability(AspectCapabilities.CONTAINER, low.above(), Direction.UP);
        if (source == null || source.isBlocked() || source.drain(aqua, 11) || !source.drain(aqua, 10) || master.getAspects().amountOf(aqua) != 0) {
            problems.add("drain is not all or nothing");
        }
        TestSupport.done(helper, problems);
    }

    /** An Element on an ancient pedestal in the 7 x 7 is consumed after 400 ticks: size + 1, the pedestal empty. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 700)
    public static void condenser_consumes_an_element_from_a_pedestal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        EssentiaCondenserEntity master = formed(level, low, 0, 0);
        BlockPos ped = low.offset(2, 0, -1);
        level.setBlock(ped, TTBlocks.PEDESTAL_ANCIENT.get().defaultBlockState(), 3);
        BlockEntityPedestal pedestal = (BlockEntityPedestal) level.getBlockEntity(ped);
        pedestal.setItem(new ItemStack(GItems.ELEMENT_OF_DARKNESS.get()));
        BlockPos plain = low.offset(-2, 0, 0);
        level.setBlock(plain, TTBlocks.PEDESTAL_ANCIENT.get().defaultBlockState(), 3);
        ((BlockEntityPedestal) level.getBlockEntity(plain)).setItem(new ItemStack(net.minecraft.world.item.Items.STICK));
        helper.runAfterDelay(300, () -> {
            if (master.size() != 0 || pedestal.getItem().isEmpty() || master.absorbCode() == 0) {
                TestSupport.done(helper, List.of("at tick 300: size " + master.size() + ", pedestal " + pedestal.getItem() + ", absorb code " + master.absorbCode()
                        + " (want 0, held, set)"));
            }
        });
        helper.runAfterDelay(500, () -> {
            List<String> problems = new ArrayList<>();
            if (master.size() != 1 || !pedestal.getItem().isEmpty() || master.absorbCode() != 0) {
                problems.add("after 500 ticks: size " + master.size() + " (want 1), pedestal " + pedestal.getItem() + " (want empty), absorb " + master.absorbCode());
            }
            if (level.getBlockEntity(plain) instanceof BlockEntityPedestal other && other.getItem().isEmpty()) {
                problems.add("a pedestal without an Element was emptied");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Breaking a part of a formed, filled column removes the other two without drops, drops the broken one, leaves flux and one taint seed. */
    @GameTest(batch = BATCH, template = "empty")
    public static void condenser_breaking_a_part_explodes_the_column(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos low = helper.absolutePos(new BlockPos(7, 4, 7));
        formed(level, low, 50, 2);
        ServerPlayer player = TestSupport.player(helper, "g33b");
        player.setPos(low.getX() + 0.5, low.getY(), low.getZ() + 6.5);
        player.gameMode.destroyBlock(low.above());
        if (part(level, low) != null || part(level, low.above()) != null || part(level, low.above(2)) != null) {
            problems.add("the column did not go: " + part(level, low) + "/" + part(level, low.above()) + "/" + part(level, low.above(2)));
        }
        AABB around = new AABB(low).inflate(8);
        long drops = level.getEntitiesOfClass(ItemEntity.class, around, e -> e.getItem().is(GItems.ESSENTIA_CONDENSER.get())).stream()
                .mapToInt(e -> e.getItem().getCount()).sum();
        if (drops > 1) {
            problems.add(drops + " condenser items dropped (want at most the broken block's: flux can dissolve it)");
        }
        int flux = 0;
        for (BlockPos p : BlockPos.betweenClosed(low.offset(-6, -6, -6), low.offset(6, 8, 6))) {
            BlockState s = level.getBlockState(p);
            if (s.is(TTBlocks.FLUX_GOO.get()) || s.is(TTBlocks.FLUX_GAS.get())) {
                flux++;
            }
        }
        if (flux == 0) {
            problems.add("no flux was placed");
        }
        if (level.getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.entity.AbstractTaintSeed.class, new AABB(low).inflate(8)).size() != 1) {
            problems.add("no taint seed (want 1: the condenser held essentia)");
        }
        
        TestSupport.scrubTaint(level, low, 40);
        // an empty one leaves no seed
        BlockPos low2 = helper.absolutePos(new BlockPos(7, 4, 1));
        formed(level, low2, 0, 0);
        level.removeBlock(low2.above(2), false);
        if (part(level, low2) != null || part(level, low2.above()) != null) {
            problems.add("removing the top left the rest standing");
        }
        if (!level.getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.entity.AbstractTaintSeed.class, new AABB(low2).inflate(8)).isEmpty()) {
            problems.add("an empty condenser left a taint seed");
        }
        TestSupport.scrubTaint(level, low2, 40);
        TestSupport.done(helper, problems);
    }

    /** The contents and size are saved with the master and read back, capacity included. */
    @GameTest(batch = BATCH, template = "empty")
    public static void condenser_saves_and_loads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        EssentiaCondenserEntity master = formed(level, low, 1234, 3);
        master.setMasterAspects(master.getAspects().add(aspect(level, TTAspects.AER), 77), 3);
        CompoundTag tag = master.saveWithFullMetadata(level.registryAccess());
        EssentiaCondenserEntity copy = new EssentiaCondenserEntity(low, level.getBlockState(low));
        copy.setLevel(level);
        copy.loadWithComponents(tag, level.registryAccess());
        if (copy.size() != 3 || copy.getAspects().amountOf(aspect(level, AQUA)) != 1234 || copy.getAspects().amountOf(aspect(level, TTAspects.AER)) != 77) {
            problems.add("reloaded: size " + copy.size() + ", aqua " + copy.getAspects().amountOf(aspect(level, AQUA)));
        }
        if (EssentiaCondenserEntity.capacityFor(3) != 800 + 3 * 1400) {
            problems.add("capacity formula");
        }
        TestSupport.done(helper, problems);
    }

    /** Once enlarged, the core pulls entities toward its middle (both sides run the same code); size 0 does nothing. */
    @GameTest(batch = BATCH, template = "empty")
    public static void condenser_pulls_entities_once_enlarged(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos low = helper.absolutePos(new BlockPos(7, 1, 7));
        formed(level, low, 0, 2);
        ItemEntity item = new ItemEntity(level, low.getX() + 3.5, low.getY() + 1.5, low.getZ() + 0.5, new ItemStack(net.minecraft.world.item.Items.STICK));
        item.setNoGravity(true);
        item.setPickUpDelay(32767);
        item.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(item);
        helper.runAfterDelay(2, () -> {
            List<String> problems = new ArrayList<>();
            if (item.getDeltaMovement().x >= -1.0E-4) {
                problems.add("the item was not pulled toward the condenser: " + item.getDeltaMovement());
            }
            item.discard();
            TestSupport.done(helper, problems);
        });
    }

    /** The Element blinds living things within 8 for 100 ticks (not farther) and its item entity never despawns. */
    @GameTest(batch = BATCH, template = "empty")
    public static void element_of_darkness_blinds_within_eight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Vec3 centre = helper.absoluteVec(new Vec3(7.5, 1.0, 7.5));
        Zombie near = EntityType.ZOMBIE.create(level);
        near.setNoAi(true);
        near.setPos(centre.add(5, 0, 0));
        level.addFreshEntity(near);
        Zombie far = EntityType.ZOMBIE.create(level);
        far.setNoAi(true);
        far.setPos(centre.add(12, 0, 0));
        level.addFreshEntity(far);
        ItemStack stack = new ItemStack(GItems.ELEMENT_OF_DARKNESS.get());
        ItemEntity entity = new ItemEntity(level, centre.x, centre.y, centre.z, stack);
        level.addFreshEntity(entity);
        ((ElementOfDarknessItem) stack.getItem()).onEntityItemUpdate(stack, entity);
        if (!near.hasEffect(MobEffects.BLINDNESS) || near.getEffect(MobEffects.BLINDNESS).getDuration() != 100 || near.getEffect(MobEffects.BLINDNESS).getAmplifier() != 0) {
            problems.add("a zombie 5 blocks away is not blinded for 100 ticks at amplifier 0");
        }
        if (far.hasEffect(MobEffects.BLINDNESS)) {
            problems.add("a zombie 12 blocks away was blinded");
        }
        if (entity.lifespan != Short.MAX_VALUE) {
            problems.add("the dropped Element can still despawn");
        }
        if (GItems.ELEMENT_OF_DARKNESS.get().getDefaultInstance().getRarity() != net.minecraft.world.item.Rarity.EPIC) {
            problems.add("not epic");
        }
        near.discard();
        far.discard();
        entity.discard();
        TestSupport.done(helper, problems);
    }
}
