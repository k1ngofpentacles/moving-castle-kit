package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.api.golems.GolemDispatch;
import com.leclowndu93150.thaumaturge.api.golems.parts.GolemMaterial;
import com.leclowndu93150.thaumaturge.api.golems.seals.SealPos;
import com.leclowndu93150.thaumaturge.api.golems.tasks.Task;
import com.leclowndu93150.thaumaturge.content.essentia.jar.AbstractBlockEntityJar;
import com.leclowndu93150.thaumaturge.content.essentia.smeltery.BlockEntityAlembic;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.content.golem.GolemProperties;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealEntity;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealHandler;
import com.leclowndu93150.thaumaturge.content.golem.tasks.TaskBoard;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTGolemParts;
import com.leclowndu93150.thaumaturge.registry.TTSeals;
import dev.movingcastle.gadomancy.golem.CarriedEssentia;
import dev.movingcastle.gadomancy.golem.EssentiaCarry;
import dev.movingcastle.gadomancy.registry.GGolems;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G3-E1: essentia golems. The carry table, the two seals (registration, placement rules, recipes, research), Draw taking essentia from a
 * jar and from an alembic stack (the fullest first), Fill giving it to a jar and the jars connected to it in the original's order, the host's
 * item seals never seeing the carried essentia, the carry saving with the golem, and blocks that take no essentia being left alone.
 * Golems here run with their AI off and the seals' behaviours are called directly (the way a golem's task goal would).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyGolemEssentiaTests {
    private static final String BATCH = "gadomancy_golem_essentia";
    private static final String NS = "gadomancy";
    private static final ResourceKey<IAspect> AQUA = TTAspects.AQUA;
    private static final ResourceKey<IAspect> AER = TTAspects.AER;

    private GadomancyGolemEssentiaTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static ResourceLocation host(String path) {
        return ResourceLocation.fromNamespaceAndPath("thaumaturge", path);
    }

    private static EntityThaumaturgeGolem golem(GameTestHelper helper, GolemMaterial material, boolean hauler) {
        ServerLevel level = helper.getLevel();
        EntityThaumaturgeGolem golem = TTEntities.THAUMATURGE_GOLEM.get().create(level);
        golem.setValidSpawn();
        GolemProperties props = GolemProperties.createDefault().withMaterial(material);
        if (hauler) {
            props = props.withAddon(TTGolemParts.ADDON_HAULER.get());
        }
        golem.applyBuild(props);
        golem.setPos(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        golem.setNoAi(true);
        level.addFreshEntity(golem);
        return golem;
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    /** A host jar of the given kind with an optional label and contents (aspect null = empty). */
    private static AbstractBlockEntityJar jar(ServerLevel level, BlockPos pos, boolean voidJar, ResourceKey<IAspect> label, ResourceKey<IAspect> contents,
                                              int amount) {
        level.setBlock(pos, (voidJar ? TTBlocks.JAR_VOID.get() : TTBlocks.JAR_NORMAL.get()).defaultBlockState(), 3);
        AbstractBlockEntityJar jar = (AbstractBlockEntityJar) level.getBlockEntity(pos);
        if (label != null) {
            jar.setAspectFilter(label);
            jar.setAspectFromLabel(label);
        }
        if (contents != null && amount > 0) {
            jar.fill(aspect(level, contents), amount);
        }
        return jar;
    }

    private static SealEntity place(ServerLevel level, BlockPos pos, ResourceLocation typeId, com.leclowndu93150.thaumaturge.api.golems.seals.SealType type,
                                    ServerPlayer owner, List<String> problems) {
        SealPos at = new SealPos(pos, Direction.UP);
        if (!SealHandler.place(level, at, typeId, type, owner)) {
            problems.add("could not place seal " + typeId + " at " + pos);
            return null;
        }
        return SealHandler.getSealEntity(level, at);
    }

    /** Offers the seal's behaviour a task as a golem's task goal would: returns whether the golem could do it, and does it. */
    private static boolean work(ServerLevel level, SealEntity seal, EntityThaumaturgeGolem golem) {
        Task task = Task.atBlock(seal.pos(), seal.pos().pos());
        if (!seal.behavior().canPerform(seal, golem, task)) {
            return false;
        }
        seal.behavior().completeTask(level, seal, golem, task);
        return true;
    }

    private static void remove(ServerLevel level, SealEntity... seals) {
        for (SealEntity s : seals) {
            if (s != null) {
                SealHandler.removeSealEntity(level, s.pos(), true);
            }
        }
    }

    private static int carried(Entity golem) {
        CarriedEssentia c = CarriedEssentia.get(golem);
        return c == null ? 0 : c.amount();
    }

    // ---------------------------------------------------------------- the carry table

    /** Wood 16, clay 31, silverwood 31, brass 62, iron/thaumium/void 125, unknown 31; hauler adds 16, 31, 31, 62, 62, 62, 62, 31. */
    @GameTest(batch = BATCH, template = "empty")
    public static void carry_table_is_the_decided_one(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Object[][] table = {
                {"thaumaturge:wood", 16, 16}, {"thaumaturge:clay", 31, 31}, {"gadomancy:silverwood", 31, 31}, {"thaumaturge:brass", 62, 62},
                {"thaumaturge:iron", 125, 62}, {"thaumaturge:thaumium", 125, 62}, {"thaumaturge:void", 125, 62}, {"other:thing", 31, 31}};
        for (Object[] row : table) {
            ResourceLocation m = ResourceLocation.parse((String) row[0]);
            if (EssentiaCarry.limit(m, false) != (int) row[1]) {
                problems.add(row[0] + " carries " + EssentiaCarry.limit(m, false) + ", want " + row[1]);
            }
            if (EssentiaCarry.limit(m, true) != (int) row[1] + (int) row[2]) {
                problems.add(row[0] + " with the hauler carries " + EssentiaCarry.limit(m, true) + ", want " + ((int) row[1] + (int) row[2]));
            }
        }
        // the same numbers through real golems (material id from the host registry, hauler from the addon)
        int[] want = {16, 31, 62, 125, 125, 125, 31};
        List<GolemMaterial> mats = List.of(TTGolemParts.WOOD.get(), TTGolemParts.CLAY.get(), TTGolemParts.BRASS.get(), TTGolemParts.IRON.get(),
                TTGolemParts.THAUMIUM.get(), TTGolemParts.VOID.get(), GGolems.SILVERWOOD.get());
        for (int i = 0; i < mats.size(); i++) {
            EntityThaumaturgeGolem plain = golem(helper, mats.get(i), false);
            EntityThaumaturgeGolem hauling = golem(helper, mats.get(i), true);
            if (EssentiaCarry.limit(plain) != want[i]) {
                problems.add("golem of material " + TTGolemParts.materials().getKey(mats.get(i)) + " carries " + EssentiaCarry.limit(plain) + ", want " + want[i]);
            }
            if (EssentiaCarry.limit(hauling) <= EssentiaCarry.limit(plain)) {
                problems.add("a hauler golem of " + TTGolemParts.materials().getKey(mats.get(i)) + " carries no more: " + EssentiaCarry.limit(hauling));
            }
            plain.discard();
            hauling.discard();
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the seals

    @GameTest(batch = BATCH, template = "empty")
    public static void seals_are_registered_with_their_rules(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var draw = GolemDispatch.sealType(id("essentia_draw")).orElse(null);
        var fill = GolemDispatch.sealType(id("essentia_fill")).orElse(null);
        if (draw == null || fill == null) {
            problems.add("a seal is not in the host's seal registry: draw=" + draw + " fill=" + fill);
            TestSupport.done(helper, problems);
            return;
        }
        for (var type : List.of(draw, fill)) {
            if (type.filter().isPresent()) {
                problems.add("a seal has a filter slot (the original core had none): " + type.filter());
            }
            if (!type.requiredTraits().isEmpty() || !type.forbiddenTraits().isEmpty()) {
                problems.add("a seal requires or forbids golem traits (Q5 a: any golem)");
            }
        }
        if (draw.placer() != GItems.SEAL_ESSENTIA_DRAW.get() || fill.placer() != GItems.SEAL_ESSENTIA_FILL.get()) {
            problems.add("a seal's placer item is wrong");
        }
        BlockPos jarPos = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos stonePos = helper.absolutePos(new BlockPos(0, 1, 0));
        jar(level, jarPos, false, null, null, 0);
        level.setBlock(stonePos, Blocks.STONE.defaultBlockState(), 3);
        if (!draw.placement().allows(level, jarPos, Direction.UP) || !fill.placement().allows(level, jarPos, Direction.UP)) {
            problems.add("a seal cannot be placed on a jar");
        }
        if (draw.placement().allows(level, stonePos, Direction.UP) || fill.placement().allows(level, stonePos, Direction.UP)) {
            problems.add("a seal can be placed on plain stone");
        }
        // recipes and research
        for (String r : List.of("infusion/seal_essentia_draw", "infusion/seal_essentia_fill")) {
            if (level.getServer().getRecipeManager().byKey(id(r)).isEmpty()) {
                problems.add("recipe " + id(r) + " is missing");
            }
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- draw and fill

    /** A golem with a Draw seal on a full jar and a Fill seal on an empty jar moves the essentia, up to what it carries. */
    @GameTest(batch = BATCH, template = "empty")
    public static void draw_and_fill_move_essentia(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "ge1");
        BlockPos src = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos dst = helper.absolutePos(new BlockPos(2, 1, 0));
        AbstractBlockEntityJar source = jar(level, src, false, null, AQUA, 250);
        AbstractBlockEntityJar target = jar(level, dst, false, null, null, 0);
        SealEntity draw = place(level, src, id("essentia_draw"), GSeals.ESSENTIA_DRAW.get(), p, problems);
        SealEntity fill = place(level, dst, id("essentia_fill"), GSeals.ESSENTIA_FILL.get(), p, problems);
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.IRON.get(), false);
        if (draw != null && fill != null) {
            if (work(level, fill, golem)) {
                problems.add("a golem carrying nothing took a Fill task");
            }
            if (!work(level, draw, golem)) {
                problems.add("the golem could not draw from a full jar");
            }
            if (carried(golem) != 125 || source.amount() != 125) {
                problems.add("after drawing: golem " + carried(golem) + " (want 125), jar " + source.amount() + " (want 125)");
            }
            if (!work(level, fill, golem)) {
                problems.add("the golem could not fill the empty jar");
            }
            if (carried(golem) != 0 || target.amount() != 125 || !AQUA.equals(target.aspectKey())) {
                problems.add("after filling: golem " + carried(golem) + ", target " + target.amount() + " of " + target.aspectKey());
            }
            if (CarriedEssentia.get(golem) != null || golem.hasData(dev.movingcastle.gadomancy.registry.GAttachments.CARRIED_ESSENTIA)) {
                problems.add("an empty carry left the attachment on the golem");
            }
        }
        remove(level, draw, fill);
        golem.discard();
        TestSupport.done(helper, problems);
    }

    /** Draw: min(available, room); one aspect at a time; hands must be empty; a full golem draws nothing; a hauler carries more. */
    @GameTest(batch = BATCH, template = "empty")
    public static void draw_takes_what_fits_and_one_aspect(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "ge2");
        BlockPos src = helper.absolutePos(new BlockPos(0, 1, 0));
        AbstractBlockEntityJar source = jar(level, src, false, null, AQUA, 20);
        SealEntity draw = place(level, src, id("essentia_draw"), GSeals.ESSENTIA_DRAW.get(), p, problems);
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.WOOD.get(), false);
        if (draw != null) {
            // a wooden golem carries 16: of 20 it takes 16, then is full
            if (!work(level, draw, golem) || carried(golem) != 16 || source.amount() != 4) {
                problems.add("wood golem: carried " + carried(golem) + " (want 16), jar " + source.amount() + " (want 4)");
            }
            if (work(level, draw, golem)) {
                problems.add("a full golem drew again");
            }
            // another aspect is never mixed in: the golem carries aqua, the source holds aer
            CarriedEssentia.set(golem, AQUA, 5);
            source.emptyJar();
            source.fill(aspect(level, AER), 10);
            if (work(level, draw, golem)) {
                problems.add("the golem drew aer while carrying aqua");
            }
            // hands must be empty
            CarriedEssentia.set(golem, null, 0);
            golem.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
            if (work(level, draw, golem)) {
                problems.add("a golem holding an item drew essentia");
            }
            golem.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            if (!work(level, draw, golem) || carried(golem) != 10 || !AER.equals(CarriedEssentia.get(golem).aspect())) {
                problems.add("an empty-handed golem did not draw the 10 aer: " + CarriedEssentia.get(golem));
            }
            // the seal posts a task when its source holds essentia, and not when empty
            source.fill(aspect(level, AER), 5);
            for (int i = 0; i < 25; i++) {
                draw.behavior().tick(level, draw);
            }
            boolean posted = false;
            for (Task t : TaskBoard.of(level).openBlockTasks(null, golem)) {
                if (draw.pos().equals(t.origin())) {
                    posted = true;
                }
            }
            if (!posted) {
                problems.add("the Draw seal posted no task over a source holding essentia");
            }
        }
        remove(level, draw);
        golem.discard();
        TestSupport.done(helper, problems);
    }

    /** The alembic stack (original AIEssentiaGather): alembics up to five above the sealed block, gaps allowed, the fullest first. */
    @GameTest(batch = BATCH, template = "empty")
    public static void draw_reads_the_alembic_stack_fullest_first(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "ge3");
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(base, Blocks.STONE.defaultBlockState(), 3);
        List<BlockEntityAlembic> alembics = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            level.setBlock(base.above(i), TTBlocks.ALEMBIC.get().defaultBlockState(), 3);
            alembics.add((BlockEntityAlembic) level.getBlockEntity(base.above(i)));
        }
        level.setBlock(base.above(2), Blocks.AIR.defaultBlockState(), 3); // a gap: the original reads past it
        alembics.get(0).setStorageContents(AQUA, 40);
        alembics.get(2).setStorageContents(AQUA, 30);
        SealEntity draw = place(level, base, id("essentia_draw"), GSeals.ESSENTIA_DRAW.get(), p, problems);
        if (!GSeals.ESSENTIA_DRAW.get().placement().allows(level, base, Direction.UP)) {
            problems.add("the Draw seal cannot sit under an alembic stack");
        }
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.IRON.get(), false);
        if (draw != null) {
            if (!work(level, draw, golem) || carried(golem) != 40 || alembics.get(0).amount() != 0 || alembics.get(2).amount() != 30) {
                problems.add("first draw: carried " + carried(golem) + " (want 40 from the fuller bottom one), bottom " + alembics.get(0).amount()
                        + ", top " + alembics.get(2).amount());
            }
            if (!work(level, draw, golem) || carried(golem) != 70 || alembics.get(2).amount() != 0) {
                problems.add("second draw: carried " + carried(golem) + " (want 70 with the top one past the gap), top " + alembics.get(2).amount());
            }
        }
        remove(level, draw);
        golem.discard();
        TestSupport.done(helper, problems);
    }

    /** A sealed jar fills the jars connected to it too; one delivery per task, fuller jars of the aspect first. */
    @GameTest(batch = BATCH, template = "empty")
    public static void connected_jars_fill_too(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "ge4");
        BlockPos a = helper.absolutePos(new BlockPos(0, 1, 1));
        BlockPos b = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos c = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractBlockEntityJar sealed = jar(level, a, false, null, AQUA, 200);
        AbstractBlockEntityJar next = jar(level, b, false, null, null, 0);
        AbstractBlockEntityJar above = jar(level, c, false, null, null, 0);
        SealEntity fill = place(level, a, id("essentia_fill"), GSeals.ESSENTIA_FILL.get(), p, problems);
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.IRON.get(), false);
        CarriedEssentia.set(golem, AQUA, 125);
        if (fill != null) {
            if (!work(level, fill, golem) || sealed.amount() != 250 || carried(golem) != 75) {
                problems.add("first delivery: sealed jar " + sealed.amount() + " (want 250), golem " + carried(golem) + " (want 75)");
            }
            if (!work(level, fill, golem) || carried(golem) != 0 || (next.amount() + above.amount()) != 75) {
                problems.add("second delivery into a connected jar: golem " + carried(golem) + ", neighbours " + next.amount() + " and " + above.amount());
            }
            if (next.amount() != 75 && above.amount() != 75) {
                problems.add("the 75 should land in one jar: " + next.amount() + " / " + above.amount());
            }
            CarriedEssentia.set(golem, AQUA, 10);
            sealed.emptyJar();
            sealed.fill(aspect(level, AER), 250);
            next.emptyJar();
            next.fill(aspect(level, AER), 250);
            above.emptyJar();
            above.fill(aspect(level, AER), 250);
            if (work(level, fill, golem)) {
                problems.add("a golem delivered aqua into jars holding aer");
            }
        }
        remove(level, fill);
        golem.discard();
        TestSupport.done(helper, problems);
    }

    /** The original's order: a labelled jar before an unlabelled one, a partly filled one before an empty one, void jars last. */
    @GameTest(batch = BATCH, template = "empty")
    public static void fill_chooses_jars_in_the_originals_order(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "ge5");
        BlockPos sealedPos = helper.absolutePos(new BlockPos(1, 1, 1));
        // sealed: unlabelled, partly full of aqua (tier 4). Neighbours: an empty labelled aqua jar (tier 2), an unlabelled void jar (tier 6).
        AbstractBlockEntityJar sealed = jar(level, sealedPos, false, null, AQUA, 100);
        AbstractBlockEntityJar labelled = jar(level, sealedPos.east(), false, AQUA, null, 0);
        AbstractBlockEntityJar voidJar = jar(level, sealedPos.west(), true, null, AQUA, 5);
        SealEntity fill = place(level, sealedPos, id("essentia_fill"), GSeals.ESSENTIA_FILL.get(), p, problems);
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.WOOD.get(), false);
        CarriedEssentia.set(golem, AQUA, 10);
        if (fill != null) {
            work(level, fill, golem);
            if (labelled.amount() != 10 || sealed.amount() != 100 || voidJar.amount() != 5) {
                problems.add("labelled-first: labelled " + labelled.amount() + " (want 10), sealed " + sealed.amount() + " (want 100), void " + voidJar.amount());
            }
            // the labelled jar now holds aqua and is partly full: tier 1 beats everything
            CarriedEssentia.set(golem, AQUA, 10);
            work(level, fill, golem);
            if (labelled.amount() != 20) {
                problems.add("a partly full labelled jar was not chosen first: " + labelled.amount());
            }
            // fill the labelled jar and the sealed jar: the void jar takes the rest and voids the excess
            labelled.fill(aspect(level, AQUA), 250);
            sealed.fill(aspect(level, AQUA), 250);
            CarriedEssentia.set(golem, AQUA, 16);
            if (!work(level, fill, golem)) {
                problems.add("a void jar was not offered once the others were full");
            } else if (voidJar.amount() < 5 || carried(golem) != 0) {
                problems.add("the void jar took " + voidJar.amount() + " and the golem still carries " + carried(golem));
            }
            // an unlabelled void jar that is partly full is tier 4 as in the original (no void exclusion there); a full one is tier 6, after an
            // empty unlabelled normal jar (tier 5)
            voidJar.fill(aspect(level, AQUA), 250);
            AbstractBlockEntityJar plain = jar(level, sealedPos.south(), false, null, null, 0);
            CarriedEssentia.set(golem, AQUA, 4);
            int voidBefore = voidJar.amount();
            work(level, fill, golem);
            if (plain.amount() != 4 || voidJar.amount() != voidBefore) {
                problems.add("tier 5 before tier 6: plain " + plain.amount() + " (want 4), void " + voidJar.amount() + " (was " + voidBefore + ")");
            }
        }
        remove(level, fill);
        golem.discard();
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the host's item seals, saving, other blocks

    /** A host Store seal with an open filter on a chest takes nothing from a golem that carries essentia (it is not an item). */
    @GameTest(batch = BATCH, template = "empty")
    public static void host_fill_seal_does_not_see_carried_essentia(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "ge6");
        BlockPos chest = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        SealEntity store = place(level, chest, host("fill"), TTSeals.FILL.get(), p, problems);
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.IRON.get(), false);
        CarriedEssentia.set(golem, AQUA, 100);
        if (store != null) {
            Task task = Task.atBlock(store.pos(), chest);
            if (store.behavior().canPerform(store, golem, task)) {
                problems.add("the host Store seal accepted a golem that holds only essentia");
            }
            if (golem.hands().contents().stream().anyMatch(s -> !s.isEmpty())) {
                problems.add("carried essentia appeared in the golem's hands: " + golem.hands().contents());
            }
            // and the other way round: our Fill seal does nothing for a golem holding an item and no essentia
            SealEntity ours = place(level, chest.above(), id("essentia_fill"), GSeals.ESSENTIA_FILL.get(), p, problems);
            CarriedEssentia.set(golem, null, 0);
            golem.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
            if (ours != null && ours.behavior().canPerform(ours, golem, Task.atBlock(ours.pos(), ours.pos().pos()))) {
                problems.add("the Fill seal took a task for a golem holding an item");
            }
            remove(level, ours);
        }
        remove(level, store);
        golem.discard();
        TestSupport.done(helper, problems);
    }

    /** The carried essentia saves with the golem and loads back. */
    @GameTest(batch = BATCH, template = "empty")
    public static void carried_essentia_survives_save_and_load(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.BRASS.get(), false);
        CarriedEssentia.set(golem, AQUA, 42);
        CompoundTag tag = new CompoundTag();
        golem.saveWithoutId(tag);
        EntityThaumaturgeGolem copy = TTEntities.THAUMATURGE_GOLEM.get().create(helper.getLevel());
        copy.load(tag);
        CarriedEssentia back = CarriedEssentia.get(copy);
        if (back == null || back.amount() != 42 || !AQUA.equals(back.aspect())) {
            problems.add("the carry did not survive save and load: " + back);
        }
        CarriedEssentia.set(golem, null, 0);
        CompoundTag empty = new CompoundTag();
        golem.saveWithoutId(empty);
        EntityThaumaturgeGolem clean = TTEntities.THAUMATURGE_GOLEM.get().create(helper.getLevel());
        clean.load(empty);
        if (CarriedEssentia.get(clean) != null) {
            problems.add("a golem that carries nothing loaded with a carry: " + CarriedEssentia.get(clean));
        }
        golem.discard();
        TestSupport.done(helper, problems);
    }

    /** Jars keep the host's tube faces whatever seals sit on them, and a block that takes no essentia on the sealed face gets none. */
    @GameTest(batch = BATCH, template = "empty")
    public static void tubes_and_other_blocks_are_untouched(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "ge7");
        BlockPos jarPos = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos alembicPos = helper.absolutePos(new BlockPos(2, 1, 0));
        AbstractBlockEntityJar jar = jar(level, jarPos, false, null, AQUA, 50);
        level.setBlock(alembicPos, TTBlocks.ALEMBIC.get().defaultBlockState(), 3);
        BlockEntityAlembic alembic = (BlockEntityAlembic) level.getBlockEntity(alembicPos);
        boolean[] before = faces(jar);
        SealEntity fill = place(level, jarPos, id("essentia_fill"), GSeals.ESSENTIA_FILL.get(), p, problems);
        SealEntity onAlembic = place(level, alembicPos, id("essentia_fill"), GSeals.ESSENTIA_FILL.get(), p, problems);
        EntityThaumaturgeGolem golem = golem(helper, TTGolemParts.IRON.get(), false);
        CarriedEssentia.set(golem, AQUA, 30);
        if (onAlembic != null) {
            if (work(level, onAlembic, golem)) {
                problems.add("a Fill seal on an alembic (which takes no essentia) accepted a delivery");
            }
            if (alembic.amount() != 0) {
                problems.add("the alembic received essentia: " + alembic.amount());
            }
        }
        if (fill != null && !work(level, fill, golem)) {
            problems.add("the sealed jar did not take the delivery");
        }
        boolean[] after = faces(jar);
        for (int i = 0; i < before.length; i++) {
            if (before[i] != after[i]) {
                problems.add("the jar's tube behaviour changed at slot " + i);
            }
        }
        remove(level, fill, onAlembic);
        golem.discard();
        TestSupport.done(helper, problems);
    }

    private static boolean[] faces(AbstractBlockEntityJar jar) {
        IEssentiaConduit c = jar;
        boolean[] out = new boolean[18];
        int i = 0;
        for (Direction d : Direction.values()) {
            out[i++] = c.connectsOn(d);
            out[i++] = c.receivesOn(d);
            out[i++] = c.releasesOn(d);
        }
        return out;
    }
}
