package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityInfusionMatrix;
import com.leclowndu93150.thaumaturge.content.research.PlayerKnowledge;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.gadomancy.api.ClawTarget;
import dev.movingcastle.gadomancy.api.ClawTargets;
import dev.movingcastle.gadomancy.claw.ClawInstability;
import dev.movingcastle.gadomancy.claw.ClawMenu;
import dev.movingcastle.gadomancy.claw.InfusionClawEntity;
import dev.movingcastle.gadomancy.claw.OwnerKnowledge;
import dev.movingcastle.gadomancy.registry.GBlocks;
import dev.movingcastle.gadomancy.registry.GItems;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * G3-4: the Infusion Claw. Timeline checks call the claw's own ticker in a loop (the cooldown only counts server ticks), so a 440-tick run
 * takes no real time. The matrix altar is the one Concilium's tests build: a matrix, an arcane pedestal under it, pillars, and eight ring
 * pedestals; the recipe is Gadomancy's Element of Darkness (a void seed and eight items).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyClawTests {
    private static final String BATCH = "gadomancy_claw";
    private static int owners;

    private GadomancyClawTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static ItemStack wand(boolean sceptre, boolean focused, boolean full) {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.ROD_WOOD.get(), sceptre);
        if (full) {
            WandVisHelper.fill(wand);
        }
        if (focused) {
            ((ItemWand) wand.getItem()).socketFocus(wand, new ItemStack(TTItems.FOCUS_3.get()));
        }
        return wand;
    }

    private static ItemStack stack(String id) {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)));
    }

    /** A fake player the tests use as an owner or crafter; research granted on request. */
    private static FakePlayer person(GameTestHelper helper, boolean research) {
        int n = owners++;
        FakePlayer p = new FakePlayer(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("claw-owner-" + n).getBytes()), "claw_owner_" + n));
        if (research) {
            TestSupport.grantResearch(p);
        }
        return p;
    }

    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> playerList(GameTestHelper helper) {
        try {
            java.lang.reflect.Field field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
            field.setAccessible(true);
            return (List<ServerPlayer>) field.get(helper.getLevel().getServer().getPlayerList());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The matrix altar for the Element of Darkness infusion with a claw on top of the matrix. */
    private record Altar(ServerLevel level, BlockPos matrix, BlockPos claw, BlockEntityInfusionMatrix be, InfusionClawEntity clawBe) {
    }

    private static Altar altar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos m = helper.absolutePos(new BlockPos(7, 4, 7));
        level.setBlock(m, TTBlocks.INFUSION_MATRIX.get().defaultBlockState(), 3);
        BlockPos centre = m.below(2);
        level.setBlock(centre, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        for (int[] c : new int[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
            level.setBlock(m.offset(c[0], -2, c[1]), TTBlocks.PILLAR_ARCANE.get().defaultBlockState(), 3);
        }
        int[][] spots = {{-4, -4}, {-4, 0}, {-4, 4}, {4, -4}, {4, 0}, {4, 4}, {0, -4}, {0, 4}};
        List<ItemStack> ring = List.of(stack("thaumaturge:alumentum"), stack("thaumaturge:ingot_void"), stack("thaumaturge:ingot_void"),
                stack("thaumaturge:salis_mundus"), stack("thaumaturge:alumentum"), stack("thaumaturge:ingot_void"), stack("thaumaturge:ingot_void"),
                stack("thaumaturge:salis_mundus"));
        for (int i = 0; i < spots.length; i++) {
            BlockPos p = m.offset(spots[i][0], -2, spots[i][1]);
            level.setBlock(p, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
            ((com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal) level.getBlockEntity(p)).setItem(ring.get(i));
        }
        ((com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal) level.getBlockEntity(centre)).setItem(stack("thaumaturge:void_seed"));
        BlockPos claw = m.above();
        level.setBlock(claw, GBlocks.INFUSION_CLAW.get().defaultBlockState(), 3);
        // the claw sits ABOVE the matrix in the world: its target is the block below it
        return new Altar(level, m, claw, (BlockEntityInfusionMatrix) level.getBlockEntity(m), (InfusionClawEntity) level.getBlockEntity(claw));
    }

    /** The claw above the matrix: a claw's target is {@code below()}, so the matrix is activated by hand once (the second wand click starts the craft). */
    private static void activate(Altar a, Player by) {
        a.be.onRightClick(a.level, by);
    }

    private static void tick(Altar a, int n) {
        for (int i = 0; i < n; i++) {
            InfusionClawEntity.serverTick(a.level, a.claw, a.level.getBlockState(a.claw), a.clawBe);
        }
    }

    private static void pulse(InfusionClawEntity be) {
        be.updateRedstone(false);
        be.updateRedstone(true);
    }

    private static int vis(ItemStack wand, ResourceKey<IAspect> aspect) {
        return WandVisHelper.getVis(wand, aspect);
    }

    // ------------------------------------------------------------------ the slot and automation

    @GameTest(batch = BATCH, template = "big")
    public static void slot_refuses_sceptres_and_focused_wands(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = altar(helper);
        if (!a.clawBe.canPlaceItem(0, wand(false, false, true))) {
            problems.add("a plain wand was refused");
        }
        if (a.clawBe.canPlaceItem(0, wand(true, false, true))) {
            problems.add("a sceptre was taken");
        }
        if (a.clawBe.canPlaceItem(0, wand(false, true, true))) {
            problems.add("a wand with a focus was taken");
        }
        if (a.clawBe.canPlaceItem(0, new ItemStack(net.minecraft.world.item.Items.STICK))) {
            problems.add("a stick was taken");
        }
        // the menu slot says the same
        FakePlayer p = person(helper, false);
        ClawMenu menu = (ClawMenu) a.clawBe.createMenu(1, p.getInventory(), p);
        Slot slot = menu.slots.get(0);
        if (slot.mayPlace(wand(true, false, true)) || !slot.mayPlace(wand(false, false, true))) {
            problems.add("the menu slot disagrees with the container");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void owner_is_set_by_a_real_player_and_never_a_fake_one(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = altar(helper);
        FakePlayer fake = person(helper, false);
        if (a.clawBe.setOwner(fake) || a.clawBe.hasOwner()) {
            problems.add("a fake player became the owner");
        }
        ServerPlayer real = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "claw_real"),
                net.minecraft.server.level.ClientInformation.createDefault()) {
            @Override
            public void sendSystemMessage(Component message) {
            }
        };
        a.level.setBlock(a.claw, Blocks.AIR.defaultBlockState(), 3);
        a.level.setBlock(a.claw, GBlocks.INFUSION_CLAW.get().defaultBlockState(), 3);
        InfusionClawEntity be = (InfusionClawEntity) a.level.getBlockEntity(a.claw);
        GBlocks.INFUSION_CLAW.get().setPlacedBy(a.level, a.claw, a.level.getBlockState(a.claw), real, new ItemStack(GItems.INFUSION_CLAW.get()));
        if (!real.getUUID().equals(be.ownerId())) {
            problems.add("the placer did not become the owner");
        }
        // an unowned claw takes the first right-click's player
        a.level.setBlock(a.claw, Blocks.AIR.defaultBlockState(), 3);
        a.level.setBlock(a.claw, GBlocks.INFUSION_CLAW.get().defaultBlockState(), 3);
        be = (InfusionClawEntity) a.level.getBlockEntity(a.claw);
        boolean[] told = {false};
        ServerPlayer clicker = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "claw_click"),
                net.minecraft.server.level.ClientInformation.createDefault()) {
            @Override
            public void sendSystemMessage(Component message) {
                told[0] = message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                        && t.getKey().equals("gadomancy.info.InfusionClaw.owner");
            }
        };
        a.level.getBlockState(a.claw).useWithoutItem(a.level, clicker,
                new net.minecraft.world.phys.BlockHitResult(a.claw.getCenter(), Direction.UP, a.claw, false));
        if (!clicker.getUUID().equals(be.ownerId()) || !told[0]) {
            problems.add("an unowned claw did not take its first clicker as owner and say so");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void hopper_insert_any_face_but_down_and_lock_blocks_extraction(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = altar(helper);
        IItemHandler top = a.level.getCapability(Capabilities.ItemHandler.BLOCK, a.claw, Direction.UP);
        IItemHandler bottom = a.level.getCapability(Capabilities.ItemHandler.BLOCK, a.claw, Direction.DOWN);
        IItemHandler side = a.level.getCapability(Capabilities.ItemHandler.BLOCK, a.claw, Direction.NORTH);
        if (top == null || bottom == null || side == null) {
            helper.fail("the claw has no item handler");
            return;
        }
        ItemStack full = wand(false, false, true);
        if (!bottom.insertItem(0, full, false).equals(full)) {
            problems.add("the bottom face took a wand");
        }
        if (side.insertItem(0, wand(true, false, true), true).isEmpty()) {
            problems.add("a sceptre went in through a side");
        }
        if (!side.insertItem(0, full, false).isEmpty() || a.clawBe.getWand().isEmpty()) {
            problems.add("a wand did not go in through a side face");
        }
        // lock on and a usable wand: pipes cannot take it out
        a.clawBe.setLocked(true);
        if (!top.extractItem(0, 1, true).isEmpty()) {
            problems.add("a locked claw let a usable wand out");
        }
        // below the gate (no vis) it opens
        WandVisHelper.setAllVis(a.clawBe.getWand(), com.leclowndu93150.thaumaturge.api.wands.WandVis.EMPTY);
        if (top.extractItem(0, 1, true).isEmpty()) {
            problems.add("a locked claw kept an empty wand");
        }
        if (!bottom.extractItem(0, 1, true).isEmpty()) {
            problems.add("the bottom face gave a wand out");
        }
        // unlocked: out at once, even with full vis
        WandVisHelper.fill(a.clawBe.getWand());
        a.clawBe.setLocked(false);
        if (top.extractItem(0, 1, false).isEmpty() || !a.clawBe.getWand().isEmpty()) {
            problems.add("an unlocked claw kept its wand");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the formula

    @GameTest(batch = BATCH, template = "empty")
    public static void instability_formula_on_host_wand_parts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int iron = ClawInstability.of(wand(false, false, false));
        if (iron != 14) {
            problems.add("iron cap and wood rod gave " + iron + ", expected 14");
        }
        ItemStack voidStaff = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_VOID.get(), TTWandParts.STAFF_PRIMAL.get(), false);
        int better = ClawInstability.of(voidStaff);
        if (better >= iron || better < -10) {
            problems.add("a void-capped primal staff gave " + better + " (the best wand must be steadier than the worst, not absurd)");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the run on a matrix

    /** The rising edge starts once; the click is at tick 290; a started infusion costs 14 stability; vis is spent in the 50..250 band per primal. */
    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void rising_edge_runs_and_clicks_at_tick_290(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = altar(helper);
        FakePlayer owner = person(helper, true);
        playerList(helper).add(owner);
        try {
            a.clawBe.setOwnerRaw(owner.getUUID(), owner.getGameProfile().getName());
            ItemStack wand = wand(false, false, true);
            a.clawBe.setItem(0, wand);
            activate(new Altar(a.level, a.matrix, a.claw, a.be, a.clawBe), owner);
            if (!a.be.isActive()) {
                problems.add("the matrix did not activate (altar fixture)");
            }
            Altar alt = a;
            // a held signal does not start a run: the first reading only seeds the state
            a.clawBe.updateRedstone(true);
            if (a.clawBe.isRunning()) {
                problems.add("a signal already present started a run");
            }
            pulse(a.clawBe);
            if (!a.clawBe.isRunning()) {
                problems.add("a rising edge did not start a run");
            }
            int before = vis(wand, TTAspects.AER);
            float stability = a.be.stability();
            tick(alt, 289);
            if (a.be.isCrafting() || vis(wand, TTAspects.AER) != before) {
                problems.add("the click came before tick 290");
            }
            tick(alt, 1);
            if (!a.be.isCrafting()) {
                problems.add("no infusion started at tick 290 (research: " + (PlayerResearchAccess.of(owner) != null) + ")");
            }
            float drop = stability - a.be.stability();
            if (Math.abs(drop - 14.0F) > 0.01F) {
                problems.add("stability fell by " + drop + ", expected 14");
            }
            for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
                int spent = before - vis(wand, primal);
                int fullBefore = 2500;
                if (spent < 55 || spent > 275) {
                    problems.add(primal.location() + " spent " + spent + " centivis, outside the 55..275 band (iron cap 1.1 x 50..250)");
                }
                if (vis(wand, primal) > fullBefore) {
                    problems.add("vis above the wand's capacity");
                }
            }
            if (a.clawBe.comparator() != 15) {
                problems.add("the comparator reads " + a.clawBe.comparator() + " while crafting, expected 15");
            }
            tick(alt, 150);
            if (a.clawBe.isRunning()) {
                problems.add("the run did not end at tick 440");
            }
            // the held signal after the run: no new run
            a.clawBe.updateRedstone(true);
            if (a.clawBe.isRunning()) {
                problems.add("a held signal restarted the claw");
            }
        } finally {
            playerList(helper).remove(owner);
        }
        TestSupport.done(helper, problems);
    }

    /** A claw whose wand is below the gate never starts; one that drops below it before the click spends nothing and starts nothing. */
    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void no_vis_means_no_click_and_nothing_spent(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = altar(helper);
        FakePlayer owner = person(helper, true);
        playerList(helper).add(owner);
        try {
            a.clawBe.setOwnerRaw(owner.getUUID(), owner.getGameProfile().getName());
            ItemStack wand = wand(false, false, false);
            a.clawBe.setItem(0, wand);
            activate(a, owner);
            pulse(a.clawBe);
            if (a.clawBe.isRunning()) {
                problems.add("an empty wand started a run");
            }
            WandVisHelper.fill(wand);
            pulse(a.clawBe);
            if (!a.clawBe.isRunning()) {
                problems.add("a full wand did not start a run");
            }
            WandVisHelper.setAllVis(wand, com.leclowndu93150.thaumaturge.api.wands.WandVis.EMPTY);
            tick(a, 300);
            if (a.be.isCrafting()) {
                problems.add("an infusion started with no vis in the wand");
            }
            for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
                if (vis(wand, primal) != 0) {
                    problems.add("vis appeared or was spent: " + primal.location());
                }
            }
        } finally {
            playerList(helper).remove(owner);
        }
        TestSupport.done(helper, problems);
    }

    /** The owner's research: an owner without any leaves the infusion locked (and the fake crafter's chat message harmless); one read from a player file works. */
    @GameTest(batch = BATCH, template = "big", timeoutTicks = 200)
    public static void offline_owner_research_comes_from_the_player_file(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        // 1. an owner with no file: no research, the host's locked message goes to a fake player and nothing starts
        Altar a = altar(helper);
        a.clawBe.setOwnerRaw(UUID.nameUUIDFromBytes("claw-nobody".getBytes()), "nobody");
        a.clawBe.setItem(0, wand(false, false, true));
        activate(a, person(helper, true));
        pulse(a.clawBe);
        tick(a, 290);
        if (a.be.isCrafting()) {
            problems.add("an owner with no research started a locked infusion");
        }
        // 2. an owner whose file holds the knowledge attachment
        FakePlayer source = person(helper, true);
        PlayerKnowledge knowledge = (PlayerKnowledge) PlayerResearchAccess.of(source);
        RegistryOps<net.minecraft.nbt.Tag> ops = RegistryOps.create(NbtOps.INSTANCE, level.registryAccess());
        net.minecraft.nbt.Tag encoded = PlayerKnowledge.CODEC.codec().encodeStart(ops, knowledge).getOrThrow();
        CompoundTag attachments = new CompoundTag();
        attachments.put(OwnerKnowledge.KEY, encoded);
        CompoundTag root = new CompoundTag();
        root.put(OwnerKnowledge.ATTACHMENTS, attachments);
        UUID offline = UUID.nameUUIDFromBytes("claw-offline-owner".getBytes());
        Path file = level.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(offline + ".dat");
        try {
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(root, file);
            PlayerKnowledge back = OwnerKnowledge.read(level.getServer(), offline);
            if (!back.knows(net.minecraft.resources.ResourceLocation.parse("gadomancy:essentia_condenser"))) {
                problems.add("the player file did not decode to the written research");
            }
            Altar b = altar(helper);
            b.clawBe.setOwnerRaw(offline, "offline");
            b.clawBe.setItem(0, wand(false, false, true));
            activate(b, person(helper, true));
            pulse(b.clawBe);
            tick(b, 290);
            if (!b.be.isCrafting()) {
                problems.add("an offline owner's research from the player file did not unlock the infusion");
            }
        } catch (IOException e) {
            problems.add("could not write the player file: " + e);
        } finally {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
            }
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the open target list

    /** A target registered by another mod is clicked with the claw's wand in a fake player's hand; its instability is the formula's value. */
    @GameTest(batch = BATCH, template = "big")
    public static void a_registered_target_is_clicked(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlock(base, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
        BlockPos clawPos = base.above();
        level.setBlock(clawPos, GBlocks.INFUSION_CLAW.get().defaultBlockState(), 3);
        InfusionClawEntity be = (InfusionClawEntity) level.getBlockEntity(clawPos);
        be.setOwnerRaw(UUID.randomUUID(), "gold");
        ItemStack wand = wand(false, false, true);
        be.setItem(0, wand);
        boolean[] working = {false};
        List<String> log = new ArrayList<>();
        ClawTarget gold = new ClawTarget() {
            @Override
            public boolean matches(Level l, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
                return state.is(Blocks.GOLD_BLOCK);
            }

            @Override
            public boolean costsVis() {
                return false;
            }

            @Override
            public boolean isWorking(Level l, BlockPos pos) {
                return working[0];
            }

            @Override
            public void addInstability(ServerLevel l, BlockPos pos, int amount) {
                log.add("instability " + amount);
            }

            @Override
            public boolean click(ServerLevel l, BlockPos pos, ItemStack held, Player fake) {
                log.add("click holding same wand " + (fake.getMainHandItem() == held && held == wand) + " fake " + (fake instanceof FakePlayer));
                working[0] = true;
                return true;
            }
        };
        ClawTargets.register(gold);
        try {
            if (be.comparator() != 0) {
                problems.add("an idle target gave a comparator signal");
            }
            pulse(be);
            if (!be.isRunning()) {
                problems.add("a target that costs no vis did not start a run");
            }
            for (int i = 0; i < 290; i++) {
                InfusionClawEntity.serverTick(level, clawPos, level.getBlockState(clawPos), be);
            }
            if (!log.contains("click holding same wand true fake true")) {
                problems.add("the click did not happen with the claw's own wand in the fake player's hand: " + log);
            }
            if (!log.contains("instability 14")) {
                problems.add("the instability was not the formula's 14: " + log);
            }
            if (be.comparator() != 15) {
                problems.add("a working target did not give 15");
            }
            if (!be.getWand().is(wand.getItem()) || vis(be.getWand(), TTAspects.AER) != 2500) {
                problems.add("a vis-free target touched the wand's vis");
            }
        } finally {
            ClawTargets.unregister(gold);
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ breaking and saving

    @GameTest(batch = BATCH, template = "big")
    public static void breaking_drops_the_wand_and_saving_keeps_the_state(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = altar(helper);
        UUID id = UUID.nameUUIDFromBytes("claw-save".getBytes());
        ItemStack wand = wand(false, false, true);
        a.clawBe.setOwnerRaw(id, "saver");
        a.clawBe.setItem(0, wand);
        a.clawBe.setLocked(true);
        var registries = a.level.registryAccess();
        CompoundTag tag = a.clawBe.saveWithFullMetadata(registries);
        InfusionClawEntity fresh = new InfusionClawEntity(a.claw, a.level.getBlockState(a.claw));
        fresh.loadWithComponents(tag, registries);
        if (!id.equals(fresh.ownerId()) || !"saver".equals(fresh.ownerName()) || !fresh.isLocked() || fresh.getWand().isEmpty()
                || vis(fresh.getWand(), TTAspects.AER) != 2500) {
            problems.add("owner, wand or lock did not survive saving");
        }
        // the run itself is not saved
        pulse(a.clawBe);
        InfusionClawEntity reloaded = new InfusionClawEntity(a.claw, a.level.getBlockState(a.claw));
        reloaded.loadWithComponents(a.clawBe.saveWithFullMetadata(registries), registries);
        if (reloaded.isRunning()) {
            problems.add("a run was saved");
        }
        a.level.destroyBlock(a.claw, true);
        boolean dropped = false;
        for (ItemEntity e : a.level.getEntitiesOfClass(ItemEntity.class, new AABB(a.claw).inflate(2))) {
            if (e.getItem().getItem() instanceof ItemWand) {
                dropped = true;
            }
        }
        if (!dropped) {
            problems.add("breaking the claw did not drop its wand");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the salis claw target (gp4 Q1 a)

    /** An owned claw over {@code below}; the click at tick 290, then 90 server ticks for the host's 50-tick swap; {@code check} judges. */
    private static void salisClaw(GameTestHelper helper, net.minecraft.world.level.block.Block below, boolean research,
            java.util.function.BiConsumer<List<String>, BlockPos> check) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlock(base, below.defaultBlockState(), 3);
        BlockPos clawPos = base.above();
        level.setBlock(clawPos, GBlocks.INFUSION_CLAW.get().defaultBlockState(), 3);
        InfusionClawEntity be = (InfusionClawEntity) level.getBlockEntity(clawPos);
        FakePlayer owner = person(helper, research);
        playerList(helper).add(owner);
        be.setOwnerRaw(owner.getUUID(), owner.getGameProfile().getName());
        ItemStack wand = wand(false, false, true);
        be.setItem(0, wand);
        if (be.comparator() != 0) {
            problems.add("an idle claw gave a comparator signal");
        }
        pulse(be);
        if (!be.isRunning()) {
            problems.add("a free target did not start a run");
        }
        // the owner is in the player list only for the click's research copy: a connection-less player left there crashes the time sync
        try {
            for (int i = 0; i < 300; i++) {
                InfusionClawEntity.serverTick(level, clawPos, level.getBlockState(clawPos), be);
                if (be.comparator() != 0) {
                    problems.add("the comparator was not 0 during the run");
                    break;
                }
            }
        } finally {
            playerList(helper).remove(owner);
        }
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            if (vis(be.getWand(), primal) != 2500) {
                problems.add("the wand's vis changed: " + primal.location() + " " + vis(be.getWand(), primal));
            }
        }
        helper.runAfterDelay(90, () -> {
            check.accept(problems, base);
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 300)
    public static void claw_turns_a_bookshelf_into_a_thaumonomicon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        salisClaw(helper, Blocks.BOOKSHELF, true, (problems, base) -> {
            if (!level.getBlockState(base).isAir()) {
                problems.add("the bookshelf is still there: " + level.getBlockState(base));
            }
            boolean found = !level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(2.0),
                    e -> e.getItem().is(TTItems.THAUMONOMICON.get())).isEmpty();
            if (!found) {
                problems.add("no Thaumonomicon item lies where the bookshelf was");
            }
        });
    }

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 300)
    public static void claw_turns_an_empty_cauldron_into_a_crucible(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        salisClaw(helper, Blocks.CAULDRON, true, (problems, base) -> {
            if (!level.getBlockState(base).is(TTBlocks.CRUCIBLE.get())) {
                problems.add("the cauldron did not become a crucible: " + level.getBlockState(base));
            }
        });
    }

    @GameTest(batch = BATCH, template = "big", timeoutTicks = 300)
    public static void claw_does_nothing_without_the_owners_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        salisClaw(helper, Blocks.CAULDRON, false, (problems, base) -> {
            if (!level.getBlockState(base).is(Blocks.CAULDRON)) {
                problems.add("a cauldron changed for an owner without research: " + level.getBlockState(base));
            }
        });
    }
}
