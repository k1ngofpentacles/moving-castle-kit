package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.entity.EntityFluxRift;
import com.leclowndu93150.thaumaturge.content.research.ResearchManager;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import dev.movingcastle.thaumicconcilium.entity.MaterialPeeler;
import dev.movingcastle.thaumicconcilium.item.ResearchHint;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.rift.ConciliumRifts;
import dev.movingcastle.thaumicconcilium.rift.Hexes;
import dev.movingcastle.thaumicconcilium.rift.Subspace;
import dev.movingcastle.thaumicconcilium.world.CrimsonState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5b cycle 2: the Peeler of Matter (its anchor, its touch, the Primordial Life route, the research that the Pontifex's note opens). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5bPeelerTests {
    private static final String BATCH = "phase5b_peeler";

    private Phase5bPeelerTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    @GameTest(template = "big", batch = BATCH)
    public static void bursts_without_hex(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(5.5, 4, 5.5));
        MaterialPeeler peeler = MaterialPeeler.summon(level, at, null);
        check(problems, peeler.isAlive(), "the Peeler was dead on arrival");
        check(problems, !MaterialPeeler.hexBelow(level, peeler.blockPosition()), "test setup: a hex lies below the empty spot");
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (peeler.isAlive()) {
                        throw new net.minecraft.gametest.framework.GameTestAssertException("the Peeler is still there");
                    }
                })
                .thenExecute(() -> TestSupport.done(helper, problems));
    }

    @GameTest(template = "big", batch = BATCH)
    public static void survives_above_hex(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos hex = helper.absolutePos(new BlockPos(5, 2, 5));
        Hexes.form(level, hex, false);
        MaterialPeeler peeler = MaterialPeeler.summon(level, Vec3.atCenterOf(hex), hex);
        check(problems, peeler.blockPosition().equals(hex.above(2)), "the Peeler is at " + peeler.blockPosition() + ", expected two above the hex " + hex);
        check(problems, MaterialPeeler.hexBelow(level, peeler.blockPosition()), "no hex below the Peeler over a formed hex");
        check(problems, MaterialPeeler.peelerAbove(level, hex), "the box above the hex does not see its Peeler (the wand would tear a rift)");
        check(problems, !MaterialPeeler.peelerAbove(level, hex.offset(6, 0, 0)), "the box over another spot sees a Peeler");
        helper.runAfterDelay(30, () -> {
            check(problems, peeler.isAlive(), "the Peeler burst above a hex");
            check(problems, peeler.getBoundingBox().getXsize() == 1.0, "the Peeler is not 1 wide");
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void touch_flips_ethereal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "peeler");
        MaterialPeeler peeler = new MaterialPeeler(TCEntities.MATERIAL_PEELER.get(), level);
        check(problems, !CrimsonState.get(p).ethereal(), "test setup: the player starts ethereal");
        check(problems, peeler.touch(p) && CrimsonState.get(p).ethereal(), "the first touch did not make the player ethereal");
        var nausea = p.getEffect(MobEffects.CONFUSION);
        check(problems, nausea != null && nausea.getAmplifier() == MaterialPeeler.NAUSEA_AMPLIFIER && nausea.getDuration() > 190,
                "the touch left nausea " + nausea);
        check(problems, peeler.touch(p) && !CrimsonState.get(p).ethereal(), "the second touch did not flip the player back");
        // the 20-tick cadence of the real contact callback
        peeler.tickCount = 7;
        peeler.playerTouch(p);
        check(problems, !CrimsonState.get(p).ethereal(), "a touch off the 20-tick beat flipped the state");
        peeler.tickCount = 20;
        peeler.playerTouch(p);
        check(problems, CrimsonState.get(p).ethereal(), "a touch on the 20-tick beat did not flip the state");
        // the robe's toggle holds its wearer: nothing happens
        CrimsonState.set(p, CrimsonState.State.DEFAULT.withToggle(true).withEthereal(true));
        check(problems, !peeler.touch(p) && CrimsonState.get(p).ethereal(), "the Peeler flipped a wearer holding the robe toggle");
        // nothing can hurt it, nothing moves it
        check(problems, !peeler.hurt(level.damageSources().generic(), 100.0F), "the Peeler took damage");
        Vec3 before = peeler.position();
        peeler.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(1, 1, 1));
        check(problems, peeler.position().equals(before), "the Peeler moved");
        check(problems, peeler.canBeCollidedWith(), "the Peeler does not collide");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 600)
    public static void primordial_life_route(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = TestSupport.player(helper, "peelerroute");
        BlockPos hex = helper.absolutePos(new BlockPos(5, 2, 5));
        Hexes.form(level, hex, false);
        Vec3 at = new Vec3(hex.getX() + 0.5, hex.getY() + 3.5, hex.getZ() + 0.5);
        EntityFluxRift rift = TTEntities.FLUX_RIFT.get().create(level);
        rift.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        rift.resize(20);
        level.addFreshEntity(rift);
        ConciliumRifts.mark(rift, ConciliumRifts.Kind.CHAINED, hex);
        AABB area = new AABB(hex).inflate(6.0);

        ItemEntity thrown = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(TCItems.PRIMORDIAL_LIFE.get()));
        thrown.setThrower(player);
        level.addFreshEntity(thrown);
        check(problems, !ConciliumRifts.peelerOffering(level, rift), "the route worked without the Material Peeler research");
        check(problems, thrown.isAlive() && ConciliumRifts.kind(rift) == ConciliumRifts.Kind.CHAINED, "the rift took the Primordial Life without the research");
        check(problems, ResearchManager.complete(player, Subspace.PEELER_RESEARCH), "could not grant the Material Peeler research for the test");
        thrown.discard();
        ItemEntity stick = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STICK));
        stick.setThrower(player);
        level.addFreshEntity(stick);
        check(problems, !ConciliumRifts.peelerOffering(level, rift), "a stick opened the route");
        stick.discard();
        ItemEntity loose = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(TCItems.PRIMORDIAL_LIFE.get()));
        level.addFreshEntity(loose);
        check(problems, !ConciliumRifts.peelerOffering(level, rift), "a Primordial Life nobody threw opened the route");
        loose.discard();
        ItemEntity offering = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(TCItems.PRIMORDIAL_LIFE.get()));
        offering.setThrower(player);
        level.addFreshEntity(offering);
        check(problems, ConciliumRifts.peelerOffering(level, rift), "the route did not work with the research");
        check(problems, !offering.isAlive(), "the Primordial Life was not eaten");
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (level.getEntitiesOfClass(MaterialPeeler.class, area).isEmpty()) {
                        throw new net.minecraft.gametest.framework.GameTestAssertException("no Peeler yet");
                    }
                })
                .thenExecute(() -> {
                    List<MaterialPeeler> peelers = level.getEntitiesOfClass(MaterialPeeler.class, area);
                    check(problems, peelers.size() == 1, peelers.size() + " Peelers from the rift, expected 1");
                    check(problems, peelers.stream().allMatch(e -> e.blockPosition().equals(hex.above(2))), "the Peeler is not two above the hex: " + peelers);
                    check(problems, peelers.stream().allMatch(e -> MaterialPeeler.hexBelow(level, e.blockPosition())), "the Peeler has no hex below it");
                    peelers.forEach(MaterialPeeler::discard);
                })
                .thenExecute(() -> TestSupport.done(helper, problems));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void note_resolves_to_research(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var access = helper.getLevel().registryAccess();
        check(problems, ResearchHint.exists(access, ResearchHint.MATERIAL_PEELER), "the Pontifex's Peeler note points at a missing research entry");
        IResearchEntry entry = access.registryOrThrow(IResearchEntry.REGISTRY_KEY).get(ResearchHint.MATERIAL_PEELER);
        check(problems, entry != null, "material_peeler entry missing");
        if (entry != null) {
            var obtain = entry.stages().get(0).obtain();
            check(problems, obtain.size() == 1 && obtain.get(0).matches(ResearchHint.stack(ResearchHint.MATERIAL_PEELER)), "its own note does not satisfy the gate");
            check(problems, obtain.size() == 1 && !obtain.get(0).matches(ResearchHint.stack(ResearchHint.PONTIFEX_ROBE)), "another note satisfies the gate");
        }
        TestSupport.done(helper, problems);
    }
}
