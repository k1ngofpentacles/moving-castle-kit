package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.research.pool.AspectPools;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.entity.LostSoul;
import dev.movingcastle.thaumichorizons.focus.Containment;
import dev.movingcastle.thaumichorizons.item.KnowledgeFragmentItem;
import dev.movingcastle.thaumichorizons.jar.Jars;
import dev.movingcastle.thaumichorizons.registry.THBlocks;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THEntities;
import dev.movingcastle.thaumichorizons.registry.THItems;
import dev.movingcastle.thaumichorizons.soul.InspiratronBlockEntity;
import dev.movingcastle.thaumichorizons.soul.SoulBinding;
import dev.movingcastle.thaumichorizons.soul.SoulBeaconBlockEntity;
import dev.movingcastle.thaumichorizons.soul.SoulDeath;
import dev.movingcastle.thaumichorizons.soul.SoulPad;
import dev.movingcastle.thaumichorizons.soul.SoulSieveBlockEntity;
import dev.movingcastle.thaumichorizons.soul.SoulforgeBlockEntity;
import dev.movingcastle.thaumichorizons.soul.Souls;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

/** Thaumic Horizons H2 cycle 1: the soul machines, the Knowledge Fragment, the Soul Beacon and the Mirrored Amulet, and the Lost Soul. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsSoulTests {
    private static final String BATCH = "horizons_h2_souls";

    private HorizonsSoulTests() {
    }

    private static void tick(SoulSieveBlockEntity be, ServerLevel level, BlockPos pos, int n) {
        for (int i = 0; i < n; i++) {
            SoulSieveBlockEntity.serverTick(level, pos, level.getBlockState(pos), be);
        }
    }

    private static int itemsNear(ServerLevel level, BlockPos pos, net.minecraft.world.item.Item item) {
        int n = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2.0))) {
            if (e.getItem().is(item)) {
                n += e.getItem().getCount();
            }
        }
        return n;
    }

    /** Sieve over a Soulforge: 1200 ticks sieve one sand into 1200 bits, one sand drops, and the sand is taken only with a receiver. */
    @GameTest(template = "empty", batch = BATCH)
    public static void sieve_feeds_the_soulforge(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos sieve = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos forge = sieve.above();
        level.setBlock(sieve, THBlocks.SOUL_SIEVE.get().defaultBlockState(), 3);
        SoulSieveBlockEntity se = (SoulSieveBlockEntity) level.getBlockEntity(sieve);
        se.setItem(0, new ItemStack(Items.SOUL_SAND, 1));
        // no receiver: nothing is taken (original bug 7.1: one sand was burned)
        tick(se, level, sieve, 40);
        if (se.getItem(0).getCount() != 1 || se.ticksLeft() != 0) {
            problems.add("with nothing above, sand was taken: " + se.getItem(0).getCount() + " left, ticksLeft " + se.ticksLeft());
        }
        level.setBlock(forge, THBlocks.SOULFORGE.get().defaultBlockState(), 3);
        SoulforgeBlockEntity fe = (SoulforgeBlockEntity) level.getBlockEntity(forge);
        fe.setState(0, SoulforgeBlockEntity.ESSENTIA_MAX);
        // the receiver check runs every 10 ticks when idle; 1200 ticks of work follow
        tick(se, level, sieve, 1212);
        if (se.getItem(0).getCount() != 0) {
            problems.add("the sand should have been used up, " + se.getItem(0).getCount() + " left");
        }
        if (fe.progress() != 1200) {
            problems.add("the forge took " + fe.progress() + " bits, expected about 1200");
        }
        if (fe.essentia() != SoulforgeBlockEntity.ESSENTIA_MAX - fe.progress()) {
            problems.add("essentia " + fe.essentia() + " does not match the bits used " + fe.progress());
        }
        if (itemsNear(level, sieve, Items.SAND) != 1) {
            problems.add("expected one sand dropped below, found " + itemsNear(level, sieve, Items.SAND));
        }
        TestSupport.done(helper, problems);
    }

    /** A full inventory below keeps the sand from vanishing (original bug 7.1): it is dropped. */
    @GameTest(template = "empty", batch = BATCH)
    public static void sieve_drops_sand_a_full_chest_refuses(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos chest = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos sieve = chest.above();
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ChestBlockEntity cbe = (ChestBlockEntity) level.getBlockEntity(chest);
        for (int i = 0; i < cbe.getContainerSize(); i++) {
            cbe.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        level.setBlock(sieve, THBlocks.SOUL_SIEVE.get().defaultBlockState(), 3);
        level.setBlock(sieve.above(), THBlocks.INSPIRATRON.get().defaultBlockState(), 3);
        ((InspiratronBlockEntity) level.getBlockEntity(sieve.above())).setItem(0, new ItemStack(Items.PAPER, 4));
        SoulSieveBlockEntity se = (SoulSieveBlockEntity) level.getBlockEntity(sieve);
        se.setItem(0, new ItemStack(Items.SOUL_SAND, 1));
        tick(se, level, sieve, 1212);
        if (itemsNear(level, sieve, Items.SAND) != 1) {
            problems.add("the sand was not dropped (found " + itemsNear(level, sieve, Items.SAND) + ")");
        }
        TestSupport.done(helper, problems);
    }

    /** Sieve under a jar brain: about 1% of 1200 bits become experience (12 on average). */
    @GameTest(template = "empty", batch = BATCH)
    public static void sieve_feeds_a_jar_brain(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos sieve = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(sieve, THBlocks.SOUL_SIEVE.get().defaultBlockState(), 3);
        level.setBlock(sieve.above(), TTBlocks.JAR_BRAIN.get().defaultBlockState(), 3);
        var brain = (com.leclowndu93150.thaumaturge.content.essentia.jar.BlockEntityJarBrain) level.getBlockEntity(sieve.above());
        SoulSieveBlockEntity se = (SoulSieveBlockEntity) level.getBlockEntity(sieve);
        se.setItem(0, new ItemStack(Items.SOUL_SAND, 1));
        tick(se, level, sieve, 1212);
        if (brain.xp() < 1 || brain.xp() > 60) {
            problems.add("the jar brain gained " + brain.xp() + " xp from one sand, expected about 12");
        }
        brain.setXp(com.leclowndu93150.thaumaturge.content.essentia.jar.BlockEntityJarBrain.XP_MAX);
        se.setItem(0, new ItemStack(Items.SOUL_SAND, 1));
        tick(se, level, sieve, 60);
        if (se.getItem(0).getCount() != 1) {
            problems.add("a full brain still took sand");
        }
        TestSupport.done(helper, problems);
    }

    /** Inspiratron: 3% of the bits count, 100 progress spend a paper for a fragment, and a full output refuses souls. */
    @GameTest(template = "empty", batch = BATCH)
    public static void inspiratron_writes_fragments(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, THBlocks.INSPIRATRON.get().defaultBlockState(), 3);
        InspiratronBlockEntity be = (InspiratronBlockEntity) level.getBlockEntity(pos);
        if (be.canAcceptSouls()) {
            problems.add("accepts souls without paper");
        }
        be.setItem(0, new ItemStack(Items.PAPER, 64));
        for (int i = 0; i < 100; i++) {
            be.addSoulBits(1000);
        }
        int made = be.getItem(1).getCount();
        int total = made * 100 + be.progress();
        if (total < 2400 || total > 3600) {
            problems.add("100000 bits made " + total + " progress, expected about 3000 (3%)");
        }
        if (be.getItem(0).getCount() != 64 - made) {
            problems.add("paper " + be.getItem(0).getCount() + " does not match " + made + " fragments");
        }
        if (made > 0 && !be.getItem(1).is(THItems.KNOWLEDGE_FRAGMENT.get())) {
            problems.add("the output is not a Knowledge Fragment");
        }
        be.setItem(1, new ItemStack(THItems.KNOWLEDGE_FRAGMENT.get(), 64));
        be.setItem(0, new ItemStack(Items.PAPER, 10));
        be.addSoulBits(100000);
        if (be.canAcceptSouls() || be.getItem(1).getCount() != 64) {
            problems.add("the output grew past a full stack (" + be.getItem(1).getCount() + ")");
        }
        TestSupport.done(helper, problems);
    }

    /** Using a fragment gives 1 to 2 of every primal. */
    @GameTest(template = "empty", batch = BATCH)
    public static void fragment_grants_every_primal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "hz21");
        int[] before = new int[6];
        for (int i = 0; i < 6; i++) {
            before[i] = AspectPools.amount(player, Aspects.resolve(level, TTAspects.PRIMALS.get(i)));
        }
        int total = KnowledgeFragmentItem.grant(player);
        for (int i = 0; i < 6; i++) {
            int gain = AspectPools.amount(player, Aspects.resolve(level, TTAspects.PRIMALS.get(i))) - before[i];
            if (gain < 1 || gain > 4) {   // 1 or 2, plus 2 for a first discovery
                problems.add(TTAspects.PRIMALS.get(i).location() + " gained " + gain);
            }
        }
        if (total < 6) {
            problems.add("grant reported " + total);
        }
        TestSupport.done(helper, problems);
    }

    /** Soulforge: the lid's essentia is the limit, souls stop at 16, and an empty jar turns a soul into a profession soul jar. */
    @GameTest(template = "empty", batch = BATCH)
    public static void soulforge_consumes_and_produces(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, THBlocks.SOULFORGE.get().defaultBlockState(), 3);
        SoulforgeBlockEntity be = (SoulforgeBlockEntity) level.getBlockEntity(pos);
        if (be.canAcceptSouls()) {
            problems.add("accepts souls with no essentia");
        }
        be.setState(0, 3000);
        be.addSoulBits(5000);   // only 3000 thousandths are there to use: never below zero
        if (be.essentia() != 0 || be.progress() != 3000) {
            problems.add("after 5000 bits on 3000 essentia: essentia " + be.essentia() + ", progress " + be.progress());
        }
        for (int i = 0; i < 3; i++) {
            be.setState(be.souls(), 4000);
            be.addSoulBits(4000);
        }
        if (be.souls() != 1 || be.progress() != 15000 - SoulforgeBlockEntity.PROGRESS_MAX) {
            problems.add("15000 bits gave " + be.souls() + " souls, progress " + be.progress());
        }
        ServerPlayer player = TestSupport.player(helper, "hz22");
        ItemStack jars = new ItemStack(TTItems.JAR_NORMAL.get(), 2);
        player.getInventory().add(jars);
        ItemStack held = player.getInventory().items.get(0);
        if (!be.activate(player, held) || be.souls() != 0) {
            problems.add("activation with a jar failed (souls " + be.souls() + ")");
        }
        ItemStack soul = ItemStack.EMPTY;
        int jarsLeft = 0;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(THItems.SOUL_JAR.get())) {
                soul = s;
            }
            if (s.is(TTItems.JAR_NORMAL.get())) {
                jarsLeft += s.getCount();
            }
        }
        if (jarsLeft != 1) {
            problems.add("one jar should be used up, " + jarsLeft + " left");
        }
        var data = soul.isEmpty() ? null : soul.get(THDataComponents.CRITTER.get());
        CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
        if (!tag.getBoolean(Jars.SOUL)) {
            problems.add("the jar is not a soul jar");
        }
        if (!tag.contains(Souls.VILLAGER_TYPE) || !Souls.professions().stream().anyMatch(p -> p.toString().equals(tag.getString(Souls.VILLAGER_TYPE)))) {
            problems.add("the soul has no known profession: '" + tag.getString(Souls.VILLAGER_TYPE) + "'");
        }
        if (be.activate(player, new ItemStack(TTItems.JAR_NORMAL.get()))) {
            problems.add("activated with no souls left");
        }
        be.setState(16, 4000);
        be.addSoulBits(100000);
        if (be.souls() != 16 || be.canAcceptSouls()) {
            problems.add("souls went past 16: " + be.souls());
        }
        TestSupport.done(helper, problems);
    }

    private static final class Pad implements SoulPad {
        boolean ready = true;
        ServerPlayer received;
        final Vec3 landing;

        Pad(Vec3 landing) {
            this.landing = landing;
        }

        @Override
        public boolean ready() {
            return this.ready;
        }

        @Override
        public Vec3 landing() {
            return this.landing;
        }

        @Override
        public void receive(ServerPlayer player) {
            this.received = player;
        }
    }

    /** A bound beacon over a ready pad turns a real death into a full-health reincarnation; everything else is dropped, the binding is spent. */
    @GameTest(template = "empty", batch = BATCH)
    public static void beacon_cancels_a_death(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos beacon = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(beacon, THBlocks.SOUL_BEACON.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(beacon) instanceof SoulBeaconBlockEntity)) {
            problems.add("no beacon block entity");
        }
        Pad pad = new Pad(Vec3.atCenterOf(beacon.below(2)));
        SoulPad.Finder finder = (lvl, below) -> below.equals(beacon.below()) ? pad : null;
        SoulPad.FINDERS.add(finder);
        try {
            ServerPlayer player = TestSupport.player(helper, "hz23");
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
            player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            player.getInventory().add(new ItemStack(Items.DIAMOND, 5));
            // not bound: the death goes ahead
            if (SoulDeath.runBeacon(player)) {
                problems.add("an unbound player was reincarnated");
            }
            SoulBinding.set(player, GlobalPos.of(level.dimension(), beacon));
            pad.ready = false;
            if (SoulDeath.runBeacon(player)) {
                problems.add("reincarnated into a pad that is not ready");
            }
            pad.ready = true;
            player.setHealth(0.0F);
            boolean fired = SoulDeath.runBeacon(player);
            if (!fired) {
                problems.add("runBeacon returned false for a bound player over a ready pad");
            }
            if (!player.isAlive() || player.getHealth() < player.getMaxHealth() - 0.01F) {
                problems.add("the death was not cancelled and healed (alive " + player.isAlive() + ", health " + player.getHealth() + ")");
            }
            if (pad.received != player) {
                problems.add("the pad was not given the player");
            }
            if (SoulBinding.of(player).beacon().isPresent()) {
                problems.add("the binding was not spent");
            }
            if (!player.getInventory().isEmpty() || itemsNear(level, player.blockPosition(), Items.DIAMOND) != 5) {
                problems.add("the rest of the inventory was not dropped (diamonds near: " + itemsNear(level, player.blockPosition(), Items.DIAMOND) + ")");
            }
            if (player.position().distanceTo(pad.landing) > 1.0) {
                problems.add("the player is at " + player.position() + ", expected near " + pad.landing);
            }
            // a stale binding (beacon gone) is cleared and the death goes ahead
            SoulBinding.set(player, GlobalPos.of(level.dimension(), beacon.east(3)));
            if (SoulDeath.runBeacon(player) || SoulBinding.of(player).beacon().isPresent()) {
                problems.add("a stale binding was kept or used");
            }
        } finally {
            SoulPad.FINDERS.remove(finder);
        }
        TestSupport.done(helper, problems);
    }

    /** The same through the death event (posted by hand: FakePlayer.die is empty): dying with a bound beacon and a ready pad leaves the player alive at full health. */
    @GameTest(template = "empty", batch = BATCH)
    public static void death_event_reincarnates(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos beacon = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(beacon, THBlocks.SOUL_BEACON.get().defaultBlockState(), 3);
        Pad pad = new Pad(Vec3.atCenterOf(beacon.below(2)));
        SoulPad.Finder finder = (lvl, below) -> below.equals(beacon.below()) ? pad : null;
        SoulPad.FINDERS.add(finder);
        try {
            ServerPlayer player = TestSupport.player(helper, "hz27");
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
            player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            SoulBinding.set(player, GlobalPos.of(level.dimension(), beacon));
            // FakePlayer.die does nothing, so the event Player.die posts is posted by hand
            var event = new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(player, level.damageSources().genericKill());
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
            if (!event.isCanceled()) {
                problems.add("the death event was not cancelled");
            }
            if (pad.received != player || SoulBinding.of(player).beacon().isPresent()) {
                problems.add("the death event did not reach the beacon (received " + (pad.received != null) + ")");
            }
            if (player.getHealth() < player.getMaxHealth() - 0.01F) {
                problems.add("health after the death event is " + player.getHealth());
            }
        } finally {
            SoulPad.FINDERS.remove(finder);
        }
        TestSupport.done(helper, problems);
    }

    private static int mirrorCount(ServerLevel level, BlockPos mirror) {
        CompoundTag tag = level.getBlockEntity(mirror).saveWithoutMetadata(level.registryAccess());
        return tag.contains("Items", 9) ? ((ListTag) tag.get("Items")).size() : 0;
    }

    /** The amulet sends armour, off hand, inventory and other curios through its mirror, then is destroyed and drops a pearl. */
    @GameTest(template = "empty", batch = BATCH)
    public static void amulet_sends_everything_through_the_mirror(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos mirror = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(mirror, TTBlocks.MIRROR.get().defaultBlockState(), 3);
        ServerPlayer player = TestSupport.player(helper, "hz24");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        ItemStack amulet = new ItemStack(THItems.MIRRORED_AMULET.get());
        amulet.set(TTDataComponents.MIRROR_LINK.get(), GlobalPos.of(level.dimension(), mirror));
        var curios = CuriosApi.getCuriosInventory(player).orElse(null);
        if (curios == null || curios.getStacksHandler("necklace").isEmpty()) {
            problems.add("the test player has no necklace slot");
            TestSupport.done(helper, problems);
            return;
        }
        curios.getStacksHandler("necklace").get().getStacks().setStackInSlot(0, amulet);
        player.getInventory().armor.set(2, new ItemStack(Items.IRON_CHESTPLATE));
        player.getInventory().offhand.set(0, new ItemStack(Items.SHIELD));
        player.getInventory().add(new ItemStack(Items.DIAMOND, 7));
        player.getInventory().add(new ItemStack(Items.APPLE, 3));
        if (!SoulDeath.runAmulet(player)) {
            problems.add("nothing was transported");
        }
        if (!player.getInventory().isEmpty()) {
            problems.add("the inventory still holds items");
        }
        if (mirrorCount(level, mirror) != 4) {
            problems.add("the mirror holds " + mirrorCount(level, mirror) + " stacks, expected 4");
        }
        if (!curios.getStacksHandler("necklace").get().getStacks().getStackInSlot(0).isEmpty()) {
            problems.add("the amulet was not destroyed");
        }
        if (itemsNear(level, player.blockPosition(), TTItems.PRIMORDIAL_PEARL.get()) != 1) {
            problems.add("no primordial pearl dropped");
        }
        // an amulet with no link transports nothing and stays
        curios.getStacksHandler("necklace").get().getStacks().setStackInSlot(0, new ItemStack(THItems.MIRRORED_AMULET.get()));
        player.getInventory().add(new ItemStack(Items.DIAMOND, 2));
        if (SoulDeath.runAmulet(player) || player.getInventory().isEmpty()) {
            problems.add("an unlinked amulet moved items");
        }
        // a link to a mirror that is gone clears itself and stops the transport
        ItemStack broken = new ItemStack(THItems.MIRRORED_AMULET.get());
        broken.set(TTDataComponents.MIRROR_LINK.get(), GlobalPos.of(level.dimension(), mirror.east(5)));
        curios.getStacksHandler("necklace").get().getStacks().setStackInSlot(0, broken);
        if (SoulDeath.runAmulet(player) || player.getInventory().isEmpty()) {
            problems.add("a broken link moved items");
        }
        if (broken.has(TTDataComponents.MIRROR_LINK.get())) {
            problems.add("a broken link was not cleared");
        }
        TestSupport.done(helper, problems);
    }

    /** The Containment beam on a Lost Soul gives a bare soul jar and takes one empty jar. */
    @GameTest(template = "empty", batch = BATCH)
    public static void lost_soul_capture_gives_a_soul_jar(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "hz25");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 0.3));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        player.getInventory().add(new ItemStack(TTItems.JAR_NORMAL.get(), 2));
        LostSoul soul = THEntities.LOST_SOUL.get().create(helper.getLevel());
        Vec3 sp = helper.absoluteVec(new Vec3(1.5, 1.5, 1.7));
        soul.moveTo(sp.x, sp.y, sp.z);
        helper.getLevel().addFreshEntity(soul);
        if (soul.hurt(helper.getLevel().damageSources().generic(), 5.0F) || !soul.isAlive()) {
            problems.add("a Lost Soul can be hurt");
        }
        long now = 5000;
        Containment.Result r = Containment.Result.PROGRESS;
        int pulses = 0;
        while (r == Containment.Result.PROGRESS && pulses < 40) {
            r = Containment.pulse(player, soul, 0, 0, now);
            now += 5;
            pulses++;
        }
        if (r != Containment.Result.CAPTURED) {
            problems.add("the soul was not captured (" + r + ")");
        }
        ItemStack jar = ItemStack.EMPTY;
        int empty = 0;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(THItems.SOUL_JAR.get())) {
                jar = s;
            }
            if (s.is(TTItems.JAR_NORMAL.get())) {
                empty += s.getCount();
            }
        }
        var data = jar.isEmpty() ? null : jar.get(THDataComponents.CRITTER.get());
        CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
        if (!tag.getBoolean(Jars.SOUL) || tag.contains("id")) {
            problems.add("the jar is not a bare soul jar: " + tag);
        }
        if (empty != 1) {
            problems.add("expected one empty jar left, found " + empty);
        }
        if (!soul.isRemoved()) {
            problems.add("the Lost Soul is still in the world");
        }
        TestSupport.done(helper, problems);
    }

    /** A soul jar placed as a block keeps its soul and cannot be released by a wand. */
    @GameTest(template = "empty", batch = BATCH)
    public static void soul_jar_keeps_its_soul(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, THBlocks.SOUL_JAR.get().defaultBlockState(), 3);
        var be = (dev.movingcastle.thaumichorizons.jar.SoulJarBlockEntity) level.getBlockEntity(pos);
        ItemStack stack = Souls.soulJar(null);
        be.setCritter(stack.get(THDataComponents.CRITTER.get()));
        if (!be.isSoul()) {
            problems.add("the placed jar is not a soul");
        }
        ServerPlayer player = TestSupport.player(helper, "hz26");
        if (Jars.release(level, pos, player) || !level.getBlockState(pos).is(THBlocks.SOUL_JAR.get())) {
            problems.add("a wand released or destroyed a soul jar");
        }
        TestSupport.done(helper, problems);
    }
}
