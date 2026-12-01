package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.golems.GolemDispatch;
import com.leclowndu93150.thaumaturge.api.golems.seals.SealPos;
import com.leclowndu93150.thaumaturge.api.golems.tasks.Task;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealEntity;
import com.leclowndu93150.thaumaturge.content.golem.seals.SealHandler;
import com.leclowndu93150.thaumaturge.content.golem.seals.behavior.UseBehavior;
import com.leclowndu93150.thaumaturge.content.golem.tasks.TaskBoard;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.golem.ValetBehavior;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.registry.TCSeals;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 7, cycle 1: the Valet seal. Each test uses its own player (the seal owner) and its own phrase, so tests running side
 * by side in the shared level never arm each other's seals. Seals are removed again at the end.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase7ValetTests {
    private static final ResourceLocation VALET = ThaumicConcilium.id("valet");
    private static final String BATCH = "phase7_valet";

    private Phase7ValetTests() {
    }

    private static ItemStack named(String name) {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    /** A Valet seal on top of {@code pos} owned by {@code owner}, with its phrase item (null = none) in filter slot 1. */
    private static SealEntity place(ServerLevel level, BlockPos pos, ServerPlayer owner, String phrase) {
        SealPos at = new SealPos(pos, Direction.UP);
        if (!SealHandler.place(level, at, VALET, TCSeals.VALET.get(), owner)) {
            throw new IllegalStateException("could not place the Valet seal at " + pos);
        }
        SealEntity seal = SealHandler.getSealEntity(level, at);
        if (phrase != null) {
            seal.filter().orElseThrow().setStack(ValetBehavior.PHRASE_SLOT, named(phrase));
        }
        return seal;
    }

    private static boolean armed(SealEntity seal) {
        return ((ValetBehavior) seal.behavior()).isArmed();
    }

    private static void chat(ServerPlayer p, String message, List<String> problems) {
        ServerChatEvent event = new ServerChatEvent(p, message, Component.literal(message));
        NeoForge.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            problems.add("the Valet listener cancelled the chat message " + message);
        }
    }

    private static List<Task> openTasks(ServerLevel level, SealEntity seal, Entity viewer) {
        List<Task> out = new ArrayList<>();
        for (Task t : TaskBoard.of(level).openBlockTasks(null, viewer)) {
            if (seal.pos().equals(t.origin()) && !t.isEnded()) {
                out.add(t);
            }
        }
        return out;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void valet_registered_placed_and_saved(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p7reg");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var type = GolemDispatch.sealType(VALET).orElse(null);
        if (type == null) {
            problems.add("thaumicconcilium:valet is not in Thaumaturge's seal registry");
        } else {
            if (type.filter().isEmpty() || type.filter().get().slots() != 2) {
                problems.add("the Valet filter should have 2 slots: " + type.filter());
            }
            if (type.placer() != TCItems.SEAL_VALET.get()) {
                problems.add("placer item is not seal_valet: " + type.placer());
            }
        }
        if (level.getServer().getRecipeManager().byKey(ThaumicConcilium.id("infusion/seal_valet")).isEmpty()) {
            problems.add("the infusion recipe thaumicconcilium:infusion/seal_valet is missing");
        }
        helper.getLevel().setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        // the placer item makes the seal, owned by the placer
        ItemStack placer = new ItemStack(TCItems.SEAL_VALET.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, placer);
        UseOnContext ctx = new UseOnContext(level, p, InteractionHand.MAIN_HAND, placer,
                new BlockHitResult(Vec3.atCenterOf(pos.below()).add(0, 0.5, 0), Direction.UP, pos.below(), false));
        InteractionResult res = ((com.leclowndu93150.thaumaturge.content.golem.ItemSealPlacer) placer.getItem()).onItemUseFirst(placer, ctx);
        SealPos at = new SealPos(pos.below(), Direction.UP);
        SealEntity seal = SealHandler.getSealEntity(level, at);
        try {
            if (seal == null) {
                problems.add("the placer item placed no seal (result " + res + ")");
            } else {
                if (!p.getUUID().equals(seal.owner())) {
                    problems.add("seal owner is " + seal.owner());
                }
                if (!(seal.behavior() instanceof ValetBehavior)) {
                    problems.add("behaviour is " + seal.behavior());
                }
                // the phrase item's custom name survives the ghost slot (setStack) and a save and load
                seal.filter().orElseThrow().setStack(1, named("  Mixed Case phrase "));
                var enc = SealEntity.CODEC.encodeStart(NbtOps.INSTANCE, seal);
                if (enc.result().isEmpty()) {
                    problems.add("seal did not encode: " + enc.error());
                } else {
                    var dec = SealEntity.CODEC.parse(NbtOps.INSTANCE, enc.result().get());
                    if (dec.result().isEmpty()) {
                        problems.add("seal did not decode: " + dec.error());
                    } else {
                        String phrase = ValetBehavior.phrase(dec.result().get());
                        if (!"  Mixed Case phrase ".equals(phrase)) {
                            problems.add("phrase after save and load: '" + phrase + "'");
                        }
                        if (dec.result().get().type() != TCSeals.VALET.get()) {
                            problems.add("type after load: " + dec.result().get().type());
                        }
                    }
                }
            }
        } finally {
            SealHandler.removeSealEntity(level, at, true);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void valet_chat_arms_exact_phrase_in_range_for_owner(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p7chat");
        ServerPlayer other = TestSupport.player(helper, "p7chatother");
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        List<SealEntity> placed = new ArrayList<>();
        try {
            SealEntity a = place(level, base, p, "open sesame");
            SealEntity b = place(level, base.east(), p, "open sesame");
            SealEntity differentPhrase = place(level, base.south(), p, "close sesame");
            SealEntity unnamed = place(level, base.north(), p, null);
            SealEntity foreign = place(level, base.west(), other, "open sesame");
            placed.addAll(List.of(a, b, differentPhrase, unnamed, foreign));
            SealEntity plain = place(level, base.above(), p, null);
            plain.filter().orElseThrow().setStack(1, new ItemStack(Items.PAPER));   // an item without a custom name
            placed.add(plain);
            Vec3 near = Vec3.atCenterOf(base);

            // out of earshot (40 blocks): nothing, even for the exact phrase
            p.setPos(near.add(40, 0, 0));
            chat(p, "open sesame", problems);
            int farArmed = (armed(a) ? 1 : 0) + (armed(b) ? 1 : 0);
            if (farArmed != 0) {
                problems.add("seals armed from 40 blocks away: " + farArmed);
            }
            // near, but not the exact phrase: case, spaces, a prefix, empty
            p.setPos(near.add(20, 0, 0));
            for (String wrong : new String[] {"Open sesame", "open sesame ", " open sesame", "open", "open  sesame", ""}) {
                chat(p, wrong, problems);
            }
            if (armed(a) || armed(b)) {
                problems.add("a wrong phrase armed a seal");
            }
            // the exact phrase, 20 blocks away: every matching seal of the owner arms, no others
            chat(p, "open sesame", problems);
            if (!armed(a) || !armed(b)) {
                problems.add("matching seals not both armed: " + armed(a) + " " + armed(b));
            }
            if (armed(differentPhrase)) {
                problems.add("a seal with a different phrase armed");
            }
            if (armed(unnamed) || armed(plain)) {
                problems.add("a seal whose phrase item has no custom name armed");
            }
            if (armed(foreign)) {
                problems.add("another owner's seal armed");
            }
            // the other owner speaking arms theirs and not ours
            other.setPos(near);
            chat(other, "open sesame", problems);
            if (!armed(foreign)) {
                problems.add("the other owner's own seal did not arm for them");
            }
        } finally {
            placed.forEach(s -> SealHandler.removeSealEntity(level, s.pos(), true));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void valet_bell_arms_like_the_phrase(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p7bell");
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        SealEntity seal = place(level, base, p, "ring the bell");
        try {
            p.setPos(Vec3.atCenterOf(base).add(0, 3, 6));
            p.setXRot(-90.0F);   // looking at the sky: no seal is aimed at
            ItemStack bell = new ItemStack(TTItems.GOLEM_BELL.get());
            // an unnamed bell arms nothing
            p.setItemInHand(InteractionHand.MAIN_HAND, bell);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND));
            if (armed(seal)) {
                problems.add("an unnamed bell armed the seal");
            }
            // a named bell, sneaking: the bell's own gesture, not a ring
            bell.set(DataComponents.CUSTOM_NAME, Component.literal("ring the bell"));
            p.setShiftKeyDown(true);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND));
            p.setShiftKeyDown(false);
            if (armed(seal)) {
                problems.add("a sneaking ring armed the seal");
            }
            // a named bell with another name
            bell.set(DataComponents.CUSTOM_NAME, Component.literal("ring the other bell"));
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND));
            if (armed(seal)) {
                problems.add("a bell with another name armed the seal");
            }
            // any other item with the name does nothing
            ItemStack paper = named("ring the bell");
            p.setItemInHand(InteractionHand.MAIN_HAND, paper);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND));
            if (armed(seal)) {
                problems.add("a renamed paper armed the seal through the bell hook");
            }
            // the renamed bell, rung in the air
            bell.set(DataComponents.CUSTOM_NAME, Component.literal("ring the bell"));
            p.setItemInHand(InteractionHand.MAIN_HAND, bell);
            PlayerInteractEvent.RightClickItem ring = new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND);
            NeoForge.EVENT_BUS.post(ring);
            if (!armed(seal)) {
                problems.add("a renamed bell did not arm the seal");
            }
            if (ring.isCanceled()) {
                problems.add("the bell hook cancelled the ring");
            }
        } finally {
            SealHandler.removeSealEntity(level, seal.pos(), true);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void valet_armed_click_toggles_a_lever_once(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p7click");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pos, Blocks.LEVER.defaultBlockState(), 3);
        p.setPos(Vec3.atCenterOf(pos).add(0, 0, 4));
        SealEntity seal = place(level, pos, p, "pull it");
        seal.setSetting(UseBehavior.BARE_HANDED, true);
        ValetBehavior valet = (ValetBehavior) seal.behavior();
        try {
            // unarmed: nothing is posted however often it ticks
            for (int i = 0; i < 10; i++) {
                valet.tick(level, seal);
            }
            if (!openTasks(level, seal, p).isEmpty()) {
                problems.add("an unarmed seal posted a task");
            }
            if (valet.isArmed()) {
                problems.add("a fresh seal is armed");
            }
            chat(p, "pull it", problems);
            if (!valet.isArmed()) {
                problems.add("chat did not arm the seal");
            }
            valet.tick(level, seal);
            valet.tick(level, seal);
            List<Task> tasks = openTasks(level, seal, p);
            if (tasks.size() != 1) {
                problems.add("an armed seal should have posted exactly one task, found " + tasks.size());
            } else {
                var golem = TTEntities.THAUMATURGE_GOLEM.get().create(level);
                golem.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5, 0, 0);
                level.addFreshEntity(golem);
                BlockState before = level.getBlockState(pos);
                boolean done = valet.completeTask(level, seal, golem, tasks.get(0));
                BlockState after = level.getBlockState(pos);
                if (!done || !tasks.get(0).isEnded()) {
                    problems.add("completeTask returned " + done + ", task ended " + tasks.get(0).isEnded());
                }
                if (before.getValue(LeverBlock.POWERED) == after.getValue(LeverBlock.POWERED)) {
                    problems.add("the lever did not toggle (powered " + before.getValue(LeverBlock.POWERED) + ")");
                }
                if (valet.isArmed()) {
                    problems.add("the seal is still armed after its click");
                }
                golem.discard();
                // disarmed: further ticks post nothing, so there is no second click
                for (int i = 0; i < 10; i++) {
                    valet.tick(level, seal);
                }
                if (!openTasks(level, seal, p).isEmpty()) {
                    problems.add("a task was posted after the click");
                }
            }
            // a target that is not ready (nothing there but air, 'click empty air' off) disarms at once
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            chat(p, "pull it", problems);
            valet.tick(level, seal);
            if (valet.isArmed() || !openTasks(level, seal, p).isEmpty()) {
                problems.add("an armed seal with no target should disarm and post nothing");
            }
        } finally {
            SealHandler.removeSealEntity(level, seal.pos(), true);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void valet_expires_unserved_and_idles_free(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "p7expire");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pos, Blocks.LEVER.defaultBlockState(), 3);
        p.setPos(Vec3.atCenterOf(pos).add(0, 0, 4));
        SealEntity seal = place(level, pos, p, "wait for it");
        Task[] posted = new Task[1];
        helper.startSequence()
                .thenIdle(30)   // natural ticks: an unarmed seal posts nothing
                .thenExecute(() -> {
                    if (!openTasks(level, seal, p).isEmpty()) {
                        problems.add("an unarmed seal posted a task over 30 ticks");
                    }
                    chat(p, "wait for it", problems);
                })
                .thenIdle(10)   // natural ticks post the task of the armed seal
                .thenExecute(() -> {
                    List<Task> tasks = openTasks(level, seal, p);
                    if (tasks.size() != 1) {
                        problems.add("armed seal: expected 1 task after 10 ticks, found " + tasks.size());
                    } else {
                        posted[0] = tasks.get(0);
                    }
                    if (!armed(seal)) {
                        problems.add("seal lost its arming within 10 ticks");
                    }
                })
                .thenIdle(ValetBehavior.ARMED_TICKS + 20)   // no golem takes it: the arming lapses
                .thenExecute(() -> {
                    if (armed(seal)) {
                        problems.add("the seal is still armed after the expiry");
                    }
                    if (posted[0] == null || !posted[0].isEnded()) {
                        problems.add("the unserved task was not ended at the expiry");
                    }
                    if (!openTasks(level, seal, p).isEmpty()) {
                        problems.add("an open task remains after the expiry");
                    }
                    SealHandler.removeSealEntity(level, seal.pos(), true);
                    TestSupport.done(helper, problems);
                })
                .thenSucceed();
    }
}
