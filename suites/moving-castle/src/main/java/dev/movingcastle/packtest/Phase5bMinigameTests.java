package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.infusion.InfusionCraftedEvent;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityInfusionMatrix;
import com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPaladin;
import dev.movingcastle.thaumicconcilium.entity.mob.LesserCrimsonPortal;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.world.Chained;
import dev.movingcastle.thaumicconcilium.world.BindingData;
import dev.movingcastle.thaumicconcilium.world.BindingSessions;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * D1 option C, The Offertory: the Crimson Dagger's binding minigame (world/BindingSessions). Each test builds a real altar (matrix, four
 * pillars, centre pedestal, six ring pedestals, two spare pedestals), starts the dagger infusion through the matrix's own right-click and
 * lets the session run. No essentia source exists, so the craft never finishes by itself; the matrix's stability is held up so its native
 * outcomes do not disturb the checks. Fake players are invulnerable, so the tests use a vulnerable subclass (and register it with the session).
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5bMinigameTests {
    private static final String BATCH = "phase5b_minigame";
    private static int players;

    private Phase5bMinigameTests() {
    }

    // ---------------------------------------------------------------- helpers
    /** An altar: matrix at (7,4,7), pedestals at matrix-2. */
    private record Altar(GameTestHelper helper, ServerLevel level, BlockPos matrix, BlockEntityInfusionMatrix be, List<BlockPos> ring, BlockPos spare,
                         BlockPos spare2) {
        BlockPos centre() {
            return this.matrix.below(2);
        }

        ItemStack at(BlockPos pos) {
            return ((BlockEntityPedestal) this.level.getBlockEntity(pos)).getItem();
        }

        void put(BlockPos pos, ItemStack stack) {
            ((BlockEntityPedestal) this.level.getBlockEntity(pos)).setItem(stack);
        }
    }

    private static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
    }

    private static Altar altar(GameTestHelper helper, List<ItemStack> ring, ItemStack centre) {
        ServerLevel level = helper.getLevel();
        BlockPos m = helper.absolutePos(new BlockPos(7, 4, 7));
        level.setBlock(m, TTBlocks.INFUSION_MATRIX.get().defaultBlockState(), 3);
        level.setBlock(m.below(2), TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        for (int[] c : new int[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
            level.setBlock(m.offset(c[0], -2, c[1]), TTBlocks.PILLAR_ARCANE.get().defaultBlockState(), 3);
        }
        int[][] spots = {{-4, -4}, {-4, 0}, {-4, 4}, {4, -4}, {4, 0}, {4, 4}};
        List<BlockPos> ringPos = new ArrayList<>();
        for (int[] s : spots) {
            BlockPos p = m.offset(s[0], -2, s[1]);
            level.setBlock(p, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
            ringPos.add(p);
        }
        BlockPos spare = m.offset(0, -2, -4);
        BlockPos spare2 = m.offset(0, -2, 4);
        level.setBlock(spare, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        level.setBlock(spare2, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
        Altar a = new Altar(helper, level, m, (BlockEntityInfusionMatrix) level.getBlockEntity(m), ringPos, spare, spare2);
        a.put(a.centre(), centre);
        for (int i = 0; i < ring.size(); i++) {
            a.put(ringPos.get(i), ring.get(i));
        }
        helper.onEachTick(() -> stabilise(a));
        return a;
    }

    private static List<ItemStack> daggerRing() {
        return List.of(stack("thaumaturge:brain"), stack("thaumaturge:tallow"), stack("thaumaturge:tallow"), stack("thaumaturge:phial"),
                stack("minecraft:bone"), stack("thaumaturge:void_sword"));
    }

    private static Altar daggerAltar(GameTestHelper helper) {
        return altar(helper, daggerRing(), stack("thaumaturge:curio_rites"));
    }

    /** Keeps the matrix's stability up (no essentia source makes it sink, and a negative one rolls native outcomes). */
    private static void stabilise(Altar a) {
        if (a.be().isCrafting() && a.be().stability() < 10.0F) {
            HolderLookup.Provider registries = a.level().registryAccess();
            CompoundTag tag = a.be().saveWithFullMetadata(registries);
            tag.putFloat("Stability", 25.0F);
            a.be().loadWithComponents(tag, registries);
        }
    }

    private static ServerPlayer player(GameTestHelper helper, double x, double z) {
        int n = players++;
        FakePlayer p = new FakePlayer(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("mg-" + n).getBytes()), "mg_" + n)) {
            @Override
            public boolean isInvulnerableTo(DamageSource source) {
                return false;
            }
        };
        p.setGameMode(GameType.SURVIVAL);
        try {   // FakePlayer.tick does nothing, so the 60 ticks of spawn protection a new ServerPlayer carries never run out
            java.lang.reflect.Field f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(p, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot clear the spawn protection of the test player", e);
        }
        p.setPos(helper.absoluteVec(new Vec3(x, 2.0, z)));
        TestSupport.grantResearch(p);
        BindingSessions.track(p);
        return p;
    }

    /** Right-click the matrix: the first activates it; the second queues the binding then starts the craft. Returns whether it queued. */
    private static boolean start(Altar a, ServerPlayer p) {
        a.be().onRightClick(a.level(), p);
        boolean queued = BindingSessions.tryOpen(a.level(), a.matrix(), p);
        a.be().onRightClick(a.level(), p);
        return queued;
    }

    private static BindingData.Session session(Altar a) {
        return BindingSessions.session(a.level(), a.matrix());
    }

    private static Item demanded(BindingData.Session s) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(s.demand));
    }

    private static List<String> offerings() {
        return List.of("thaumicconcilium:crimson_blood", "thaumaturge:brain", "minecraft:rotten_flesh", "thaumaturge:flesh_block");
    }

    /** Binds the starter, then snaps the chain at once: the rite completes and the raid opens. Runs inside a sequence after the session exists. */
    private static void snapNow(Altar a) {
        BindingSessions.snap(a.level(), session(a), "health");
    }

    private static List<CrimsonPaladin> champions(Altar a) {
        // by the raid record of this altar's pedestal (neighbouring tests run beside this one)
        List<CrimsonPaladin> out = new ArrayList<>();
        for (BindingData.Raid r : BindingSessions.data(a.level()).raids().values()) {
            if (r.pedestal().equals(a.centre()) && a.level().getEntity(r.champion()) instanceof CrimsonPaladin c) {
                out.add(c);
            }
        }
        return out;
    }

    private static List<LesserCrimsonPortal> portals(Altar a) {
        return a.level().getEntitiesOfClass(LesserCrimsonPortal.class, new AABB(a.matrix()).inflate(8), LesserCrimsonPortal::isHostileRaid);
    }

    /** Removes what a raid left standing (persistent mobs would outlive the test). */
    private static void clearRaid(Altar a) {
        for (net.minecraft.world.entity.Mob m : a.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(a.matrix()).inflate(9),
                m -> m instanceof com.leclowndu93150.thaumaturge.content.entity.EntityCultist || m instanceof LesserCrimsonPortal)) {
            m.discard();
        }
        for (ItemEntity e : a.level().getEntitiesOfClass(ItemEntity.class, new AABB(a.matrix()).inflate(9))) {
            e.discard();
        }
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    // ---------------------------------------------------------------- opening
    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void minigame_opens_for_the_dagger_and_binds_the_starter(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        boolean queued = start(a, p);
        check(problems, queued, "tryOpen did not queue the dagger recipe");
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(a.be().isCrafting(), "the dagger craft did not start");
            helper.assertTrue(session(a) != null, "no binding session opened");
        }).thenExecute(() -> {
            BindingData.Session s = session(a);
            check(problems, s.player.equals(p.getUUID()), "bound to " + s.player + ", expected the starter");
            // the hard gate lets a bound dagger through, and the session closes with the craft
            InfusionCraftedEvent event = new InfusionCraftedEvent(a.level(), a.matrix(), p, stack("thaumaturge:curio_rites"), new ItemStack(TCItems.CRIMSON_DAGGER.get()));
            NeoForge.EVENT_BUS.post(event);
            check(problems, event.getResult().is(TCItems.CRIMSON_DAGGER.get()), "a bound craft lost its dagger");
            check(problems, session(a) == null, "the session survived the crafted event");
        }).thenExecute(() -> TestSupport.done(helper, problems));
    }

    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void minigame_not_for_another_infusion(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // the Crimson Plating infusion: iron block, 2 blood, 4 gold nuggets
        List<ItemStack> ring = new ArrayList<>(List.of(new ItemStack(TCItems.CRIMSON_BLOOD.get()), new ItemStack(TCItems.CRIMSON_BLOOD.get())));
        for (int i = 0; i < 4; i++) {
            ring.add(new ItemStack(Items.GOLD_NUGGET));
        }
        Altar a = altar(helper, ring, new ItemStack(Items.IRON_BLOCK));
        ServerPlayer p = player(helper, 5.5, 5.5);
        check(problems, !start(a, p), "tryOpen queued a binding for the plating recipe");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(a.be().isCrafting(), "the plating craft did not start"))
                .thenIdle(10).thenExecute(() -> {
                    check(problems, session(a) == null, "a plating craft opened a binding");
                    TestSupport.done(helper, problems);
                });
    }

    @GameTest(template = "big", timeoutTicks = 100, batch = BATCH)
    public static void minigame_not_for_a_wrong_ring(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = altar(helper, daggerRing().subList(1, 6), stack("thaumaturge:curio_rites"));   // no brain
        ServerPlayer p = player(helper, 5.5, 5.5);
        check(problems, !start(a, p), "tryOpen queued a binding for a ring missing its brain");
        check(problems, !a.be().isCrafting(), "an incomplete ring started a craft");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", timeoutTicks = 100, batch = BATCH)
    public static void minigame_offering_before_the_start_blocks_the_recipe(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        a.put(a.spare(), stack("minecraft:rotten_flesh"));
        ServerPlayer p = player(helper, 5.5, 5.5);
        check(problems, !start(a, p), "tryOpen queued a binding with an offering already on a pedestal");
        check(problems, !a.be().isCrafting(), "the craft started with an offering on a pedestal");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the drain, the demands
    @GameTest(template = "big", timeoutTicks = 300, batch = BATCH)
    public static void minigame_drains_the_binder_only_and_demands_at_40(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        ServerPlayer helperPlayer = player(helper, 9.5, 5.5);
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> {
            BindingData.Session s = session(a);
            helper.assertTrue(s != null && !s.demand.isEmpty(), "no demand yet");
        }).thenExecute(() -> {
            BindingData.Session s = session(a);
            check(problems, offerings().contains(s.demand), "demand " + s.demand + " is not an offering");
            check(problems, s.elapsed >= BindingSessions.FIRST_DEMAND && s.elapsed < BindingSessions.FIRST_DEMAND + 5, "first demand at tick " + s.elapsed);
            check(problems, p.getHealth() <= 18.5F && p.getHealth() >= 17.5F, "binder health after two drains: " + p.getHealth());
            check(problems, helperPlayer.getHealth() == 20.0F, "the second player was drained: " + helperPlayer.getHealth());
            check(problems, s.windowEnd - s.elapsed == BindingSessions.DEMAND_WINDOW, "window length " + (s.windowEnd - s.elapsed));
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", timeoutTicks = 400, batch = BATCH)
    public static void minigame_offering_is_eaten_and_pauses_the_drain(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        float[] h0 = new float[1];
        int[] e0 = new int[1];
        helper.startSequence().thenWaitUntil(() -> {
            BindingData.Session s = session(a);
            helper.assertTrue(s != null && !s.demand.isEmpty(), "no demand yet");
        }).thenExecute(() -> a.put(a.spare2(), new ItemStack(demanded(session(a)))))
                .thenWaitUntil(() -> {
                    helper.assertTrue(a.at(a.spare2()).isEmpty(), "the offering was not eaten");
                    helper.assertTrue(session(a).mode == BindingData.Mode.PAUSED, "the drain is not paused: " + session(a).mode);
                }).thenExecute(() -> {
                    h0[0] = p.getHealth();
                    e0[0] = session(a).elapsed;
                    check(problems, session(a).demand.isEmpty(), "the demand stayed open after it was met");
                    check(problems, e0[0] <= BindingSessions.FIRST_DEMAND + BindingSessions.SCAN_EVERY, "fed late, at tick " + e0[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(session(a).elapsed >= e0[0] + 60, "waiting 60 ticks"))
                .thenExecute(() -> {
                    check(problems, p.getHealth() == h0[0], "health changed while paused: " + h0[0] + " to " + p.getHealth());
                    TestSupport.done(helper, problems);
                });
    }

    @GameTest(template = "big", timeoutTicks = 400, batch = BATCH)
    public static void minigame_wrong_and_ring_items_are_not_eaten_and_a_miss_bites(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        float[] h1 = new float[1];
        helper.startSequence().thenWaitUntil(() -> {
            BindingData.Session s = session(a);
            helper.assertTrue(s != null && !s.demand.isEmpty(), "no demand yet");
        }).thenExecute(() -> {
            h1[0] = p.getHealth();
            String wrong = offerings().stream().filter(o -> !o.equals(session(a).demand)).findFirst().orElseThrow();
            a.put(a.spare(), stack(wrong));
        }).thenWaitUntil(() -> {
            helper.assertTrue(session(a).demand.isEmpty(), "the window has not lapsed");
        }).thenExecute(() -> {
            BindingData.Session s = session(a);
            check(problems, s.mode == BindingData.Mode.STARVED, "mode after a miss: " + s.mode);
            check(problems, s.drainInterval() == 10, "drain interval after a miss: " + s.drainInterval());
            check(problems, h1[0] - p.getHealth() >= BindingSessions.BITE, "a miss cost " + (h1[0] - p.getHealth()) + " HP, expected at least 5");
            check(problems, !a.at(a.spare()).isEmpty(), "a wrong item was eaten");
            for (BlockPos r : a.ring()) {
                check(problems, !a.at(r).isEmpty(), "a ring item was eaten at " + r);
            }
            check(problems, !a.at(a.centre()).isEmpty(), "the Rites left the centre");
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", timeoutTicks = 300, batch = BATCH)
    public static void minigame_an_unpulled_ring_brain_is_never_eaten_but_a_spare_brain_is(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null && !session(a).demand.isEmpty(), "no demand yet")).thenExecute(() -> {
            BindingData.Session s = session(a);
            s.demand = "thaumaturge:brain";   // force the brain: it is also the ring's first ingredient
            s.windowEnd = s.elapsed + BindingSessions.DEMAND_WINDOW;
            check(problems, a.ring().stream().anyMatch(r -> a.at(r).is(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:brain")))), "the ring holds no brain");
        }).thenIdle(20).thenExecute(() -> {
            check(problems, a.ring().stream().anyMatch(r -> a.at(r).is(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:brain")))),
                    "the ring brain was eaten as an offering");
            check(problems, !session(a).demand.isEmpty(), "the demand was met by the ring brain");
            a.put(a.spare2(), stack("thaumaturge:brain"));
        }).thenWaitUntil(() -> helper.assertTrue(a.at(a.spare2()).isEmpty(), "the spare brain was not eaten"))
                .thenExecute(() -> TestSupport.done(helper, problems));
    }

    // ---------------------------------------------------------------- the Yank
    @GameTest(template = "big", timeoutTicks = 300, batch = BATCH)
    public static void minigame_yank_pulls_and_chains_for_60_ticks_then_releases(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 10.5, 7.5);
        start(a, p);
        Vec3 centre = Vec3.atCenterOf(a.matrix());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null, "no session")).thenExecute(() -> {
            check(problems, BindingSessions.onInstability(a.level(), a.matrix().offset(40, 0, 40)), "a matrix without a binding lost its native outcome");
            check(problems, !BindingSessions.onInstability(a.level(), a.matrix()), "a bound matrix kept its native outcome");
            check(problems, session(a).telegraph == BindingSessions.YANK_TELEGRAPH, "telegraph " + session(a).telegraph);
            check(problems, !Chained.isChained(p), "chained before the telegraph ended");
            check(problems, !BindingSessions.onInstability(a.level(), a.matrix()) && session(a).telegraph <= BindingSessions.YANK_TELEGRAPH,
                    "a second trigger stacked or ran natively");
        }).thenWaitUntil(() -> helper.assertTrue(Chained.isChained(p), "not yanked yet")).thenExecute(() -> {
            int ticks = dev.movingcastle.thaumicconcilium.world.CrimsonState.get(p).chainedTime();
            check(problems, ticks > 0 && ticks <= BindingSessions.YANK_CHAINED, "chained for " + ticks);
            double flat = Math.hypot(p.getX() - centre.x, p.getZ() - centre.z);
            check(problems, flat <= 2.6, "pulled to " + flat + " blocks from the altar, from 3");
            check(problems, session(a) != null && session(a).telegraph == 0, "the session or its telegraph is wrong after the pull");
            check(problems, !BindingSessions.onInstability(a.level(), a.matrix()) && session(a).telegraph == 0, "a trigger while chained started another yank");
            for (int i = 0; i < BindingSessions.YANK_CHAINED; i++) {
                NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));   // fake players do not tick: count the shackles down
            }
            check(problems, !Chained.isChained(p), "still chained after 60 ticks");
            check(problems, !BindingSessions.onInstability(a.level(), a.matrix()) && session(a).telegraph == BindingSessions.YANK_TELEGRAPH,
                    "a trigger after the release did not yank again");
            TestSupport.done(helper, problems);
        });
    }

    // ---------------------------------------------------------------- the snap
    @GameTest(template = "big", timeoutTicks = 300, batch = BATCH)
    public static void minigame_snaps_at_the_health_floor(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        p.setHealth(5.0F);
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(session(a) == null, "not snapped yet");
            helper.assertTrue(a.at(a.centre()).is(TCItems.CRIMSON_DAGGER.get()), "the centre pedestal holds " + a.at(a.centre()));
        }).thenExecute(() -> {
            boolean rites = false;
            for (ItemEntity e : a.level().getEntitiesOfClass(ItemEntity.class, new AABB(a.centre()).inflate(3))) {
                rites |= e.getItem().is(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:curio_rites")));
            }
            check(problems, !rites, "the Rites was dropped: a snap consumes it");
            check(problems, p.isAlive() && p.getHealth() > 0.0F, "the player did not survive the snap (health " + p.getHealth() + ")");
            check(problems, p.hasEffect(MobEffects.WEAKNESS), "no Weakness after the snap");
            check(problems, p.getHealth() >= 5.0F - 0.001F, "the chain drank past the floor: " + p.getHealth());
            check(problems, portals(a).size() == 1, "raid portals: " + portals(a).size());
            check(problems, champions(a).size() == 1, "champions: " + champions(a).size());
            clearRaid(a);   // the champion would otherwise kill the five-health test player before the matrix's cycle comes round
            for (ItemEntity e : a.level().getEntitiesOfClass(ItemEntity.class, new AABB(a.matrix()).inflate(9))) {
                e.discard();
            }
        }).thenWaitUntil(() -> helper.assertTrue(!a.be().isCrafting(), "the matrix still crafts"))
                .thenExecute(() -> {
                    check(problems, a.at(a.centre()).is(TCItems.CRIMSON_DAGGER.get()), "the matrix's failing cycle took the dagger: " + a.at(a.centre()));
                    check(problems, p.isAlive(), "the matrix's own failure killed the binder");
                    clearRaid(a);
                    TestSupport.done(helper, problems);
                });
    }

    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void minigame_snap_opens_a_hostile_persistent_raid_with_one_champion(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null, "no session")).thenExecute(() -> {
            snapNow(a);
            check(problems, session(a) == null, "the session survived the snap");
            check(problems, a.at(a.centre()).is(TCItems.CRIMSON_DAGGER.get()), "no dagger on the pedestal");
            List<LesserCrimsonPortal> portals = portals(a);
            check(problems, portals.size() == 1, "portals " + portals.size());
            if (!portals.isEmpty()) {
                LesserCrimsonPortal portal = portals.get(0);
                check(problems, portal.isHostileRaid() && portal.owner() != null && !portal.owner().equals(p.getUUID()), "the portal is not hostile and ownerless");
                check(problems, portal.lifetime() == LesserCrimsonPortal.RAID_LIFETIME, "portal lifetime " + portal.lifetime());
                double d = Math.hypot(portal.getX() - (a.matrix().getX() + 0.5), portal.getZ() - (a.matrix().getZ() + 0.5));
                check(problems, d >= 3.99 && d <= 6.01, "the portal opened " + d + " blocks from the altar");
                for (LesserCrimsonPortal.Minion kind : LesserCrimsonPortal.Minion.values()) {
                    check(problems, portal.spawnMinion(a.level(), kind).isPersistenceRequired(), "a raid " + kind + " is not persistent");
                }
                portal.fire(a.level(), true);
                for (var m : a.level().getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.entity.EntityCultist.class, new AABB(a.matrix()).inflate(16))) {
                    check(problems, m.isPersistenceRequired(), "a portal cultist is not persistent: " + m);
                }
            }
            LesserCrimsonPortal own = LesserCrimsonPortal.summon(a.level(), Vec3.atCenterOf(a.matrix()).add(0, 8, 0), false);
            check(problems, own != null && !own.spawnMinion(a.level(), LesserCrimsonPortal.Minion.KNIGHT).isPersistenceRequired(),
                    "an ordinary portal's cultists became persistent");
            if (own != null) {
                own.discard();
            }
            List<CrimsonPaladin> champs = champions(a);
            check(problems, champs.size() == 1, "champions " + champs.size());
            if (champs.size() == 1) {
                CrimsonPaladin champion = champs.get(0);
                check(problems, champion.isPersistenceRequired() && champion.hasCustomName(), "the champion is not persistent or named");
                check(problems, BindingSessions.data(a.level()).raids().containsKey(champion.getUUID()), "no raid record");
                // the champion survives a save and load with its mark
                CompoundTag tag = new CompoundTag();
                champion.saveWithoutId(tag);
                check(problems, tag.getBoolean("RaidChampion"), "the champion mark is not saved");
            }
            clearRaid(a);
            TestSupport.done(helper, problems);
        });
    }

    /** A snapped altar: the dagger on the pedestal, the raid open. Returns the champion. */
    private static CrimsonPaladin snapped(Altar a) {
        snapNow(a);
        return champions(a).get(0);
    }

    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void minigame_champion_takes_the_dagger_from_the_pedestal_and_drops_it(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        UUID[] deadChampion = new UUID[1];
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null, "no session")).thenExecute(() -> {
            CrimsonPaladin champion = snapped(a);
            deadChampion[0] = champion.getUUID();
            // the ring's unpulled ingredients were consumed by the snap
            for (BlockPos r : a.ring()) {
                check(problems, a.at(r).isEmpty(), "a ring item survived the snap at " + r);
            }
            // another player's death does not count: only the binder
            ServerPlayer other = player(helper, 9.5, 5.5);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(other, a.level().damageSources().mobAttack(champion), new ArrayList<>(), false));
            check(problems, champion.heldDagger().isEmpty(), "the champion took the dagger when somebody else died");
            // the binder dies of any cause (lava here, not the raid) before they picked it up
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(p, a.level().damageSources().lava(), new ArrayList<>(), false));
            check(problems, champion.heldDagger().is(TCItems.CRIMSON_DAGGER.get()), "the champion did not take the dagger");
            check(problems, a.at(a.centre()).isEmpty(), "the dagger is still on the pedestal");
            // killed, the champion drops it with certainty
            champion.hurt(a.level().damageSources().genericKill(), 1000.0F);
        }).thenIdle(2).thenExecute(() -> {
            boolean dropped = false;
            for (ItemEntity e : a.level().getEntitiesOfClass(ItemEntity.class, new AABB(a.matrix()).inflate(9))) {
                dropped |= e.getItem().is(TCItems.CRIMSON_DAGGER.get());
            }
            check(problems, dropped, "the dead champion did not drop the dagger");
            check(problems, !BindingSessions.data(a.level()).raids().containsKey(deadChampion[0]), "the raid record outlived its champion");
            clearRaid(a);
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void minigame_champion_takes_the_dagger_from_the_binders_drops(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null, "no session")).thenExecute(() -> {
            CrimsonPaladin champion = snapped(a);
            a.put(a.centre(), ItemStack.EMPTY);   // the binder picked it up and carries it
            List<ItemEntity> drops = new ArrayList<>();
            drops.add(new ItemEntity(a.level(), p.getX(), p.getY(), p.getZ(), new ItemStack(Items.STICK)));
            drops.add(new ItemEntity(a.level(), p.getX(), p.getY(), p.getZ(), new ItemStack(TCItems.CRIMSON_DAGGER.get())));
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(p, a.level().damageSources().mobAttack(champion), drops, false));
            check(problems, champion.heldDagger().is(TCItems.CRIMSON_DAGGER.get()), "the champion did not take the dagger from the drops");
            check(problems, drops.size() == 1 && drops.get(0).getItem().is(Items.STICK), "the dagger stayed in the drops, or something else left them: " + drops.size());
            // survives a save: the held dagger is part of the champion
            CompoundTag tag = new CompoundTag();
            champion.saveWithoutId(tag);
            check(problems, tag.toString().contains("crimson_dagger"), "the held dagger is not saved");
            clearRaid(a);
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void minigame_binder_who_survives_keeps_the_dagger(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null, "no session")).thenExecute(() -> {
            CrimsonPaladin champion = snapped(a);
            // killing the champion first ends the claim: nothing is taken afterwards
            champion.hurt(a.level().damageSources().genericKill(), 1000.0F);
            a.put(a.centre(), ItemStack.EMPTY);
            List<ItemEntity> drops = new ArrayList<>();
            drops.add(new ItemEntity(a.level(), p.getX(), p.getY(), p.getZ(), new ItemStack(TCItems.CRIMSON_DAGGER.get())));
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(p, a.level().damageSources().mobAttack(champion), drops, false));
            check(problems, drops.size() == 1, "a dead champion took the dagger from the drops");
            clearRaid(a);
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", timeoutTicks = 200, batch = BATCH)
    public static void minigame_snaps_when_the_player_is_far(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null, "no session"))
                .thenExecute(() -> p.setPos(helper.absoluteVec(new Vec3(7.5, 2.0, 19.5))))   // 12 blocks off
                .thenWaitUntil(() -> {
                    helper.assertTrue(session(a) == null, "still bound 12 blocks away");
                    helper.assertTrue(!a.be().isCrafting(), "the craft goes on");
                }).thenExecute(() -> {
                    check(problems, a.at(a.centre()).is(TCItems.CRIMSON_DAGGER.get()), "the centre pedestal holds " + a.at(a.centre()));
                    check(problems, p.isAlive(), "the player died");
                    check(problems, champions(a).size() == 1, "no raid champion");
                    clearRaid(a);
                    TestSupport.done(helper, problems);
                });
    }

    private static void hit(ServerPlayer p, DamageSource source, float health, float amount) {
        p.setHealth(health);
        p.invulnerableTime = 0;
        p.hurt(source, amount);
    }

    @GameTest(template = "big", timeoutTicks = 300, batch = BATCH)
    public static void minigame_ritual_damage_never_kills_but_mobs_and_lava_land(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Altar a = daggerAltar(helper);
        ServerPlayer p = player(helper, 5.5, 5.5);
        start(a, p);
        net.minecraft.world.entity.monster.Zombie zombie = new net.minecraft.world.entity.monster.Zombie(a.level());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(session(a) != null, "no session")).thenExecute(() -> {
            var sources = a.level().damageSources();
            hit(p, sources.magic(), 3.0F, 10.0F);
            check(problems, p.isAlive() && p.getHealth() == 1.0F, "bound: a zap left " + p.getHealth());
            hit(p, sources.explosion(null, null), 3.0F, 10.0F);
            check(problems, p.isAlive() && p.getHealth() == 1.0F, "bound: an explosion left " + p.getHealth());
            hit(p, sources.mobAttack(zombie), 10.0F, 3.0F);
            check(problems, p.getHealth() == 7.0F, "bound: a mob attack left " + p.getHealth() + ", expected 7");
            hit(p, sources.lava(), 10.0F, 4.0F);
            check(problems, p.getHealth() == 6.0F, "bound: lava left " + p.getHealth() + ", expected 6");
            p.setHealth(20.0F);
            p.setPos(helper.absoluteVec(new Vec3(7.5, 2.0, 19.5)));
        }).thenWaitUntil(() -> helper.assertTrue(session(a) == null, "not snapped")).thenExecute(() -> {
            var sources = a.level().damageSources();
            hit(p, sources.magic(), 3.0F, 10.0F);
            check(problems, p.isAlive() && p.getHealth() == 1.0F, "after a snap: a zap left " + p.getHealth());
            hit(p, sources.mobAttack(zombie), 10.0F, 3.0F);
            check(problems, p.getHealth() == 7.0F, "after a snap: a mob attack left " + p.getHealth());
            hit(p, sources.lava(), 10.0F, 4.0F);
            check(problems, p.getHealth() == 6.0F, "after a snap: lava left " + p.getHealth());
            clearRaid(a);
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", timeoutTicks = 100, batch = BATCH)
    public static void minigame_hard_gate_returns_the_rites(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ItemStack rites = stack("thaumaturge:curio_rites");
        InfusionCraftedEvent event = new InfusionCraftedEvent(level, helper.absolutePos(new BlockPos(2, 2, 2)), null, rites, new ItemStack(TCItems.CRIMSON_DAGGER.get()));
        NeoForge.EVENT_BUS.post(event);
        check(problems, event.getResult().is(rites.getItem()), "an unbound dagger craft was not turned into the Rites: " + event.getResult());
        InfusionCraftedEvent other = new InfusionCraftedEvent(level, helper.absolutePos(new BlockPos(2, 2, 2)), null, rites, new ItemStack(TCItems.CRIMSON_PLATING.get()));
        NeoForge.EVENT_BUS.post(other);
        check(problems, other.getResult().is(TCItems.CRIMSON_PLATING.get()), "the gate touched another recipe's result");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- data
    @GameTest(template = "empty", batch = BATCH)
    public static void minigame_saved_data_round_trip(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        HolderLookup.Provider registries = helper.getLevel().registryAccess();
        BindingData data = new BindingData();
        UUID id = UUID.randomUUID();
        BindingData.Session s = new BindingData.Session(new BlockPos(3, 70, -9), id, 1234L);
        s.elapsed = 321;
        s.demands = 4;
        s.demand = "minecraft:spider_eye";
        s.windowEnd = 340;
        s.mode = BindingData.Mode.STARVED;
        s.drainTimer = 7;
        s.away = 9;
        s.telegraph = 13;
        s.ring.put(new BlockPos(1, 2, 3), "thaumaturge:brain");
        data.put(s);
        UUID champion = UUID.randomUUID();
        data.putRaid(new BindingData.Raid(id, champion, new BlockPos(3, 68, -9)));
        BindingData back = BindingData.factory().deserializer().apply(data.save(new CompoundTag(), registries), registries);
        BindingData.Session r = back.get(new BlockPos(3, 70, -9));
        check(problems, r != null, "the session was lost");
        if (r != null) {
            check(problems, r.player.equals(id) && r.elapsed == 321 && r.started == 1234L && r.demands == 4 && r.demand.equals("minecraft:spider_eye")
                    && r.windowEnd == 340 && r.mode == BindingData.Mode.STARVED && r.drainTimer == 7 && r.away == 9
                    && r.telegraph == 13 && "thaumaturge:brain".equals(r.ring.get(new BlockPos(1, 2, 3))), "a field changed in the round trip");
        }
        BindingData.Raid raid = back.raids().get(champion);
        check(problems, raid != null && raid.binder().equals(id) && raid.pedestal().equals(new BlockPos(3, 68, -9)), "the raid record was lost");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void minigame_offering_tag_and_recipe_data(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<String> ring = List.of("thaumaturge:brain", "thaumaturge:tallow", "thaumaturge:phial", "minecraft:bone", "thaumaturge:void_sword", "thaumaturge:curio_rites");
        var tag = BuiltInRegistries.ITEM.getTag(BindingSessions.OFFERINGS);
        check(problems, tag.isPresent(), "the offerings tag is missing");
        tag.ifPresent(set -> {
            List<String> ids = new ArrayList<>();
            set.forEach(h -> ids.add(BuiltInRegistries.ITEM.getKey(h.value()).toString()));
            check(problems, ids.size() == 4 && ids.containsAll(offerings()), "the offerings are " + ids);
            // the zombie brain is both a ring item and an offering (an unpulled ring brain is protected, see the ring test); nothing else is
            check(problems, ids.stream().filter(ring::contains).allMatch("thaumaturge:brain"::equals), "an offering other than the brain is a ring item");
        });
        for (String yes : List.of("thaumicconcilium:crimson_blood", "thaumaturge:brain", "minecraft:rotten_flesh")) {
            check(problems, stack(yes).is(BindingSessions.OFFERINGS), yes + " is not accepted as an offering");
        }
        for (String no : List.of("minecraft:beef", "minecraft:porkchop", "minecraft:spider_eye", "thaumaturge:tallow")) {
            check(problems, !stack(no).is(BindingSessions.OFFERINGS), no + " is accepted as an offering");
        }
        var damage = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE);
        check(problems, damage.getHolder(BindingSessions.BINDING_DAMAGE).isPresent(), "the binding damage type is missing");
        check(problems, damage.getHolder(BindingSessions.BINDING_DAMAGE).map(h -> h.is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR)).orElse(false),
                "the binding damage type does not bypass armour");
        TestSupport.done(helper, problems);
    }
}
