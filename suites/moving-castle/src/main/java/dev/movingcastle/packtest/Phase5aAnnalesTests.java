package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.content.entity.EntityFluxRift;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.mob.LesserCrimsonPortal;
import dev.movingcastle.thaumicconcilium.item.CrimsonAnnales;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.rift.ConciliumRifts;
import dev.movingcastle.thaumicconcilium.rift.Subspace;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5a, cycle 4a: the Crimson Annales, its research, the rift route to the boss portal, and the loot entries. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5aAnnalesTests {
    private static final String BATCH = "phase5a_annales";

    private Phase5aAnnalesTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static ResourceKey<LootTable> table(String id) {
        return ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(id));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void annales_use(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "annales");
        ItemStack book = new ItemStack(TCItems.CRIMSON_ANNALES.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, book);
        var access = PlayerResearchAccess.of(player);
        check(problems, !access.hasCompleted(CrimsonAnnales.PREREQUISITE) && !access.hasCompleted(CrimsonAnnales.RESEARCH), "player already has the research");
        // without the Crimson Rites research: nothing is learned
        book.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        check(problems, !access.hasCompleted(CrimsonAnnales.RESEARCH), "the Annales taught the research without Crimson Rites");
        // with it: the research completes, and the book is not consumed
        check(problems, ResearchManager.complete(player, CrimsonAnnales.PREREQUISITE), "could not grant Crimson Rites for the test");
        book.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        check(problems, access.hasCompleted(CrimsonAnnales.RESEARCH), "the Annales did not complete the research with Crimson Rites done");
        check(problems, player.getMainHandItem().getCount() == 1, "the book was consumed");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void rift_route_sets_boss_flag(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "pontifexroute");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        EntityFluxRift rift = TTEntities.FLUX_RIFT.get().create(level);
        rift.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        rift.resize(20);
        level.addFreshEntity(rift);
        ConciliumRifts.mark(rift, ConciliumRifts.Kind.CHAINED, null);
        AABB area = new AABB(rift.blockPosition()).inflate(8.0);

        // a Crimson Rites thrown in by a player without the research: nothing
        ItemEntity rites = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(TTItems.CURIO_RITES.get()));
        rites.setThrower(player);
        level.addFreshEntity(rites);
        check(problems, !ConciliumRifts.crimsonOffering(level, rift), "the route worked without the Crimson Pontifex research");
        check(problems, rites.isAlive() && ConciliumRifts.kind(rift) == ConciliumRifts.Kind.CHAINED, "the rift took the item without the research");
        // another item with the research: nothing
        check(problems, ResearchManager.complete(player, Subspace.PONTIFEX_RESEARCH), "could not grant the Pontifex research for the test");
        ItemEntity stick = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STICK));
        stick.setThrower(player);
        level.addFreshEntity(stick);
        rites.discard();
        check(problems, !ConciliumRifts.crimsonOffering(level, rift), "a stick opened the route");
        stick.discard();
        // an unowned Crimson Rites (a dropper, a hopper): nothing
        ItemEntity loose = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(TTItems.CURIO_RITES.get()));
        level.addFreshEntity(loose);
        check(problems, !ConciliumRifts.crimsonOffering(level, rift), "an item nobody threw opened the route");
        loose.discard();
        // the real route
        ItemEntity offering = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(TTItems.CURIO_RITES.get()));
        offering.setThrower(player);
        level.addFreshEntity(offering);
        check(problems, ConciliumRifts.crimsonOffering(level, rift), "the route did not work with the research");
        check(problems, !offering.isAlive(), "the Crimson Rites was not eaten");
        check(problems, ConciliumRifts.kind(rift) == ConciliumRifts.Kind.INTERDIMENSIONAL, "the rift is " + ConciliumRifts.kind(rift) + ", expected interdimensional");
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (level.getEntitiesOfClass(LesserCrimsonPortal.class, area).isEmpty()) {
                        throw new net.minecraft.gametest.framework.GameTestAssertException("no portal yet");
                    }
                })
                .thenExecute(() -> {
                    List<LesserCrimsonPortal> portals = level.getEntitiesOfClass(LesserCrimsonPortal.class, area);
                    check(problems, portals.size() == 1, portals.size() + " portals from the rift, expected 1");
                    check(problems, portals.stream().allMatch(LesserCrimsonPortal::isBoss), "the portal from the rift does not carry the boss flag");
                    portals.forEach(LesserCrimsonPortal::discard);
                })
                .thenExecute(() -> TestSupport.done(helper, problems));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void annales_loot_entries(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        String annales = "thaumicconcilium:crimson_annales";
        // the original's per-chest chance 1 - (1 - w/T)^n (tools/gen_phase5a_data.py, CHESTS), in percent
        String[][] chests = {{"minecraft:chests/simple_dungeon", "40.33"}, {"minecraft:chests/jungle_temple", "36.38"},
                {"minecraft:chests/desert_pyramid", "36.38"}, {"minecraft:chests/abandoned_mineshaft", "21.46"},
                {"minecraft:chests/stronghold_corridor", "11.16"}, {"minecraft:chests/stronghold_crossing", "16.78"},
                {"minecraft:chests/stronghold_library", "43.61"}};
        int rolls = 3000;
        int tested = 0;
        for (String[] c : chests) {
            LootTable lt = level.getServer().reloadableRegistries().getLootTable(table(c[0]));
            int hits = 0;
            for (int i = 0; i < rolls; i++) {
                SimpleContainer box = new SimpleContainer(27);
                lt.fill(box, new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(new Vec3(1, 1, 1))).create(LootContextParamSets.CHEST),
                        level.random.nextLong());
                for (int s = 0; s < box.getContainerSize(); s++) {
                    if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(box.getItem(s).getItem()).toString().equals(annales)) {
                        hits++;
                    }
                }
            }
            double expected = Double.parseDouble(c[1]) / 100.0 * rolls;
            check(problems, hits > expected * 0.6 && hits < expected * 1.4, c[0] + ": " + hits + " Annales in " + rolls + " chests, expected about " + (int) expected);
            tested++;
        }
        // a chest with no entry never has one (negative case)
        LootTable plain = level.getServer().reloadableRegistries().getLootTable(table("minecraft:chests/spawn_bonus_chest"));
        for (int i = 0; i < 500; i++) {
            SimpleContainer box = new SimpleContainer(27);
            plain.fill(box, new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(new Vec3(1, 1, 1))).create(LootContextParamSets.CHEST),
                    level.random.nextLong());
            for (int s = 0; s < box.getContainerSize(); s++) {
                check(problems, !box.getItem(s).is(TCItems.CRIMSON_ANNALES.get()), "the bonus chest held an Annales");
            }
        }
        // the Pontifex's loot bag (thaumaturge:loot_bag_rare) carries it at 30%
        LootTable bag = level.getServer().reloadableRegistries().getLootTable(table("thaumaturge:gameplay/loot_bag_rare"));
        int hits = 0;
        for (int i = 0; i < rolls; i++) {
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(new Vec3(1, 1, 1))).create(LootContextParamSets.CHEST);
            for (ItemStack s : bag.getRandomItems(params)) {
                if (s.is(TCItems.CRIMSON_ANNALES.get())) {
                    hits++;
                }
            }
        }
        check(problems, hits > 0.6 * 0.1051 * rolls && hits < 1.4 * 0.1051 * rolls, "loot bag: " + hits + " Annales in " + rolls + " bags, expected about " + (int) (0.1051 * rolls));
        tested++;
        org.slf4j.LoggerFactory.getLogger("packtest").info("Pack test: {} Annales loot tables tested, {} problems", tested, problems.size());
        TestSupport.done(helper, problems);
    }
}
