package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.entity.EntityCultist;
import dev.movingcastle.thaumicconcilium.entity.mob.CrimsonPaladin;
import dev.movingcastle.thaumicconcilium.entity.mob.LesserCrimsonPortal;
import dev.movingcastle.thaumicconcilium.entity.mob.MadThaumaturge;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.spell.effect.CrimsonRaidEffect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5b cycle 4: Crimson Initiation (blade + robe on a Mad Thaumaturge) and the Crimson Raid (owned, single, 400 tick portal). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5bCrimsonTests {
    private static final String BATCH = "phase5b_crimson";

    private Phase5bCrimsonTests() {
    }

    private static void check(List<String> problems, boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static void wearSet(ServerPlayer player, int pieces) {
        List<ItemStack> set = List.of(new ItemStack(TCItems.PONTIFEX_HELM.get()), new ItemStack(TCItems.PONTIFEX_CHEST.get()),
                new ItemStack(TCItems.PONTIFEX_LEGS.get()), new ItemStack(TCItems.PONTIFEX_BOOTS.get()));
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            player.setItemSlot(slots[i], i < pieces ? set.get(i) : ItemStack.EMPTY);
        }
    }

    private static MadThaumaturge mad(GameTestHelper helper, double x) {
        ServerLevel level = helper.getLevel();
        MadThaumaturge mad = TCEntities.MAD_THAUMATURGE.get().create(level);
        mad.moveTo(helper.absoluteVec(new Vec3(x, 1.0, 1.5)));
        level.addFreshEntity(mad);
        return mad;
    }

    private static boolean initiate(GameTestHelper helper, ServerPlayer player, MadThaumaturge mad, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.interactOn(mad, InteractionHand.MAIN_HAND);
        return mad.isRemoved();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void initiation_needs_blade_and_robe(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "initiate");
        // The pack test's own datapack puts Thaumaturge's Crimson Blade in thaumicconcilium:initiation_tools (ours is empty).
        ItemStack blade = new ItemStack(com.leclowndu93150.thaumaturge.registry.TTItems.CRIMSON_BLADE.get());
        check(problems, MadThaumaturge.initiationTool(blade), "test setup: the blade is not in the initiation_tools tag");
        wearSet(p, 4);
        MadThaumaturge withOther = mad(helper, 1.5);
        check(problems, !initiate(helper, p, withOther, new ItemStack(Items.STICK)), "a stick in the robe initiated");
        MadThaumaturge withNothing = mad(helper, 2.5);
        check(problems, !initiate(helper, p, withNothing, ItemStack.EMPTY), "an empty hand in the robe initiated");
        wearSet(p, 3);
        MadThaumaturge partial = mad(helper, 3.5);
        check(problems, !initiate(helper, p, partial, blade.copy()), "the blade in three robe pieces initiated");
        wearSet(p, 0);
        MadThaumaturge bare = mad(helper, 4.5);
        check(problems, !initiate(helper, p, bare, blade.copy()), "the blade without the robe initiated");
        wearSet(p, 4);
        MadThaumaturge target = mad(helper, 5.5);
        check(problems, initiate(helper, p, target, blade.copy()), "the blade in the full robe did not initiate");
        AABB box = new AABB(helper.absolutePos(new BlockPos(5, 1, 1))).inflate(2.0);
        List<Mob> cultists = level.getEntitiesOfClass(Mob.class, box, m -> m instanceof EntityCultist || m instanceof CrimsonPaladin);
        check(problems, cultists.size() == 1, "expected one cultist where the Mad Thaumaturge stood, found " + cultists.size());
        check(problems, cultists.stream().noneMatch(m -> m.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && m.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()), "the new cultist was not equipped (not finalised)");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void raid_needs_robe_and_one_portal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "raid");
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 3.0, 3.5));
        wearSet(p, 0);
        check(problems, CrimsonRaidEffect.raid(level, p, at) == null, "a portal opened without the robe");
        wearSet(p, 3);
        check(problems, CrimsonRaidEffect.raid(level, p, at) == null, "a portal opened in three robe pieces");
        wearSet(p, 4);
        LesserCrimsonPortal portal = CrimsonRaidEffect.raid(level, p, at);
        check(problems, portal != null, "no portal opened in the full robe");
        if (portal != null) {
            check(problems, p.getUUID().equals(portal.owner()), "the portal is not owned by the caster");
            check(problems, portal.stage() == 0, "the portal opened at stage " + portal.stage());
            check(problems, portal.lifetime() == 400, "the portal lives " + portal.lifetime() + " ticks, expected 400");
            check(problems, !portal.isBoss(), "a raid portal is a boss portal");
            check(problems, CrimsonRaidEffect.raid(level, p, at.add(2, 0, 0)) == null, "a second portal opened for the same caster");
            ServerPlayer other = TestSupport.player(helper, "raidother");
            wearSet(other, 4);
            LesserCrimsonPortal theirs = CrimsonRaidEffect.raid(level, other, at.add(4, 0, 0));
            check(problems, theirs != null && other.getUUID().equals(theirs.owner()), "a second caster could not open their own portal");
            if (theirs != null) {
                theirs.discard();
            }
            portal.discard();
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 520)
    public static void raid_portal_despawns(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "raidlife");
        wearSet(p, 4);
        LesserCrimsonPortal portal = CrimsonRaidEffect.raid(level, p, helper.absoluteVec(new Vec3(3.5, 3.0, 3.5)));
        if (portal == null) {
            helper.fail("no portal opened in the full robe");
            return;
        }
        helper.runAfterDelay(200, () -> {
            if (portal.isRemoved()) {
                helper.fail("the raid portal was gone after 200 ticks");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(portal.isRemoved(), "the raid portal is still there");
            helper.assertTrue(CrimsonRaidEffect.raid(level, p, helper.absoluteVec(new Vec3(3.5, 3.0, 3.5))) != null,
                    "no new raid portal could open once the first was gone");
        });
    }
}
