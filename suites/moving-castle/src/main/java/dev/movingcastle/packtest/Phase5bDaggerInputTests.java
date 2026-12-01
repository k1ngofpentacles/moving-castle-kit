package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.effect.Bleeding;
import dev.movingcastle.thaumicconcilium.item.CrimsonDagger;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * D8 (dagger animation): the two stab inputs. The trunk's release-then-stab path (D9-a, always on) and the stab while raised
 * (D9-b, {@link CrimsonDagger#STAB_WHILE_RAISED}): the server side of the client's attack-key poll, the charge it spends
 * ({@link CrimsonDagger#STAB_SPENDS_CHARGE}) and the recharge.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5bDaggerInputTests {
    private static final String BATCH = "phase5b_dagger_input";

    private Phase5bDaggerInputTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static ServerPlayer holder(GameTestHelper helper, String prefix) {
        ServerPlayer p = TestSupport.player(helper, prefix);
        p.setPos(helper.absoluteVec(new Vec3(5.5, 1.0, 5.5)));
        p.setYRot(0.0F);
        p.setXRot(0.0F);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(TCItems.CRIMSON_DAGGER.get()));
        return p;
    }

    private static Zombie zombieAhead(GameTestHelper helper) {
        Zombie z = EntityType.ZOMBIE.create(helper.getLevel());
        z.moveTo(helper.absoluteVec(new Vec3(5.5, 1.0, 7.0)));
        z.setNoAi(true);
        z.setPersistenceRequired();
        helper.getLevel().addFreshEntity(z);
        return z;
    }

    /** D9-b: a stab needs a completed raise, bleeds what is in front, spends the charge, and the raise recharges. */
    @GameTest(template = "empty", batch = BATCH)
    public static void dagger_stab_while_raised(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = holder(helper, "stabraised");
        Zombie zombie = zombieAhead(helper);
        int raise = CrimsonDagger.RAISE_TICKS;
        check(problems, CrimsonDagger.STAB_WHILE_RAISED, "STAB_WHILE_RAISED is not on in this build");
        check(problems, !CrimsonDagger.stab(p, raise - 1), "a stab went off one tick short of RAISE_TICKS");
        check(problems, Bleeding.counters(zombie) == 0, "an unraised stab bled");
        check(problems, CrimsonDagger.stab(p, raise), "a raised stab did not go off");
        check(problems, Bleeding.counters(zombie) == 1, "a raised stab did not bleed what was in front (counters " + Bleeding.counters(zombie) + ")");
        check(problems, !CrimsonDagger.primed(p), "the stab left the release window open");
        if (CrimsonDagger.STAB_SPENDS_CHARGE) {
            int used = raise + 1;
            check(problems, !CrimsonDagger.stab(p, used), "a second stab went off at once (the charge was not spent)");
            check(problems, !CrimsonDagger.raised(p, raise + CrimsonDagger.STAB_TICKS + raise - 1), "the raise recharged one tick early");
            check(problems, CrimsonDagger.raised(p, raise + CrimsonDagger.STAB_TICKS + raise), "the raise did not recharge after RAISE_TICKS");
            // The release path honours the spent charge too: releasing during the recharge opens no window.
            ItemStack dagger = p.getMainHandItem();
            ServerLevel level = helper.getLevel();
            ((CrimsonDagger) dagger.getItem()).releaseUsing(dagger, level, p, CrimsonDagger.USE_DURATION - (raise + CrimsonDagger.STAB_TICKS + 3));
            check(problems, !CrimsonDagger.primed(p), "releasing a spent raise opened the stab window");
            // After the release the spent counter is cleared: a fresh raise is charged from zero.
            check(problems, CrimsonDagger.raised(p, raise), "the spent charge outlived the release");
        }
        TestSupport.done(helper, problems);
    }

    /** A stab at empty air still plays and still spends the charge (no target, nothing bled). */
    @GameTest(template = "empty", batch = BATCH)
    public static void dagger_stab_at_air(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = holder(helper, "stabair");
        p.setYRot(180.0F);
        p.setYHeadRot(180.0F);
        Zombie zombie = zombieAhead(helper);
        check(problems, CrimsonDagger.stab(p, CrimsonDagger.RAISE_TICKS), "a raised stab at nothing did not go off");
        check(problems, Bleeding.counters(zombie) == 0, "a stab looking away bled something behind the player (yaw " + p.getYRot() + " view " + p.getViewVector(1.0F)
                + " eye " + p.getEyePosition() + " zombie " + zombie.position() + ")");
        if (CrimsonDagger.STAB_SPENDS_CHARGE) {
            check(problems, !CrimsonDagger.raised(p, CrimsonDagger.RAISE_TICKS + 1), "a stab at air did not spend the charge");
        }
        TestSupport.done(helper, problems);
    }

    /** D9-a stays: release a completed raise, then the stab bleeds inside STAB_WINDOW_TICKS (the trunk's input). */
    @GameTest(template = "empty", batch = BATCH)
    public static void dagger_release_then_stab(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = holder(helper, "relstab");
        Zombie zombie = zombieAhead(helper);
        ItemStack dagger = p.getMainHandItem();
        CrimsonDagger item = (CrimsonDagger) dagger.getItem();
        item.releaseUsing(dagger, helper.getLevel(), p, CrimsonDagger.USE_DURATION - CrimsonDagger.RAISE_TICKS);
        check(problems, CrimsonDagger.primed(p), "releasing a completed raise did not open the stab window");
        item.hurtEnemy(dagger, zombie, p);
        check(problems, Bleeding.counters(zombie) == 1, "a stab inside the window did not bleed");
        TestSupport.done(helper, problems);
    }

    /**
     * The self-cut is paid when the animation's blade meets the palm ({@link CrimsonDagger#CUT_MARK_TICK}), not at the
     * click: nothing is paid at use, the cooldown starts at once, and the LP goes in on the mark. Needs Neo Vitae.
     */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void dagger_cut_pays_at_mark(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!net.neoforged.fml.ModList.get().isLoaded("neovitae")) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerLevel level = helper.getLevel();
        ServerPlayer p = holder(helper, "cutmark");
        var altar = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("neovitae", "ara_vitae"));
        level.setBlock(helper.absolutePos(new net.minecraft.core.BlockPos(5, 1, 7)), altar.defaultBlockState(), 3);
        // A test player takes no damage, so the cut is proven in creative (no health taken, LP still paid), as the trunk test does.
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        p.setShiftKeyDown(true);
        long start = level.getGameTime();
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        p.setShiftKeyDown(false);
        check(problems, p.getCooldowns().isOnCooldown(TCItems.CRIMSON_DAGGER.get()), "the cut did not start its cooldown at the click");
        check(problems, CrimsonDagger.cutPaidAt(p) < start, "the cut was paid at the click, not at the mark");
        helper.runAfterDelay(CrimsonDagger.CUT_MARK_TICK - 2, () ->
                check(problems, CrimsonDagger.cutPaidAt(p) < start, "the cut was paid before tick " + CrimsonDagger.CUT_MARK_TICK));
        helper.runAfterDelay(CrimsonDagger.CUT_MARK_TICK + 2, () -> {
            long paid = CrimsonDagger.cutPaidAt(p);
            check(problems, paid >= start + CrimsonDagger.CUT_MARK_TICK && paid <= start + CrimsonDagger.CUT_MARK_TICK + 1,
                    "the cut was paid at tick " + (paid - start) + " of the motion, expected " + CrimsonDagger.CUT_MARK_TICK);
            TestSupport.done(helper, problems);
        });
    }
}
