package dev.movingcastle.packtest;

import com.mojang.serialization.JsonOps;
import dev.movingcastle.thaumicconcilium.item.PontifexRobe;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.world.Chained;
import dev.movingcastle.thaumicconcilium.world.CrimsonState;
import dev.movingcastle.thaumicconcilium.world.PontifexToggle;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5b cycle 1: the crimson player state, the ethereal state, flesh, the chained countdown and the robe toggle on top of them. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5bStateTests {
    private static final String BATCH = "phase5b_state";

    private Phase5bStateTests() {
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

    private static void tick(ServerPlayer player) {
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }

    private static boolean incoming(ServerPlayer player, DamageSource source) {
        LivingIncomingDamageEvent e = new LivingIncomingDamageEvent(player, new DamageContainer(source, 4.0F));
        NeoForge.EVENT_BUS.post(e);
        return e.isCanceled();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void state_round_trip(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        CrimsonState.State s = new CrimsonState.State(7, true, true, 55, 3);
        check(problems, !s.equals(CrimsonState.State.DEFAULT), "test setup: the sample state equals the default");
        var json = CrimsonState.State.CODEC.encodeStart(JsonOps.INSTANCE, s).result();
        check(problems, json.isPresent(), "the codec did not encode");
        if (json.isPresent()) {
            var back = CrimsonState.State.CODEC.parse(JsonOps.INSTANCE, json.get()).result();
            check(problems, back.isPresent() && back.get().equals(s), "codec round trip gave " + back);
        }
        var empty = CrimsonState.State.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).result();
        check(problems, empty.isPresent() && empty.get().equals(CrimsonState.State.DEFAULT), "an empty object did not decode to the default");
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        CrimsonState.State.STREAM_CODEC.encode(buf, s);
        check(problems, CrimsonState.State.STREAM_CODEC.decode(buf).equals(s), "stream codec round trip failed");
        ServerPlayer p = TestSupport.player(helper, "state");
        check(problems, !p.hasData(CrimsonState.ATTACHMENT), "a fresh player already carries crimson state");
        CrimsonState.set(p, s);
        check(problems, CrimsonState.get(p).equals(s), "get after set gave " + CrimsonState.get(p));
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void ethereal_damage_and_heal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = TestSupport.player(helper, "damage");
        var sources = helper.getLevel().damageSources();
        check(problems, !incoming(p, sources.generic()), "baseline: a normal player's damage was cancelled");
        LivingHealEvent baseHeal = new LivingHealEvent(p, 2.0F);
        NeoForge.EVENT_BUS.post(baseHeal);
        check(problems, !baseHeal.isCanceled(), "baseline: a normal player's healing was cancelled");
        CrimsonState.set(p, CrimsonState.get(p).withEthereal(true));
        check(problems, incoming(p, sources.generic()), "ethereal: generic damage went through");
        check(problems, incoming(p, sources.lava()), "ethereal: lava damage went through");
        check(problems, incoming(p, sources.genericKill()), "ethereal: the kill damage went through");
        check(problems, CrimsonState.get(p).fleshAmount() == 1, "the kill damage did not add flesh: " + CrimsonState.get(p).fleshAmount());
        check(problems, incoming(p, sources.fellOutOfWorld()), "ethereal: void damage went through (faithful: it is cancelled)");
        check(problems, CrimsonState.get(p).fleshAmount() == 2, "the void damage did not add flesh: " + CrimsonState.get(p).fleshAmount());
        LivingHealEvent heal = new LivingHealEvent(p, 2.0F);
        NeoForge.EVENT_BUS.post(heal);
        check(problems, heal.isCanceled(), "ethereal: healing went through");
        // real calls too
        p.setHealth(10.0F);
        p.heal(5.0F);
        check(problems, p.getHealth() == 10.0F, "ethereal: heal() changed health to " + p.getHealth());
        CrimsonState.set(p, CrimsonState.get(p).withEthereal(false));
        p.heal(5.0F);
        check(problems, p.getHealth() == 15.0F, "after leaving the state heal() gave " + p.getHealth());
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void flesh_gain_rules(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = TestSupport.player(helper, "gain");
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(1.5, 2, 1.5));
        NeoForge.EVENT_BUS.post(new AttackEntityEvent(p, zombie));
        check(problems, CrimsonState.get(p).fleshAmount() == 0, "flesh grew while not ethereal");
        CrimsonState.set(p, CrimsonState.get(p).withEthereal(true));
        NeoForge.EVENT_BUS.post(new AttackEntityEvent(p, zombie));
        check(problems, CrimsonState.get(p).fleshAmount() == 1, "an attack while ethereal gave flesh " + CrimsonState.get(p).fleshAmount());
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND));
        check(problems, CrimsonState.get(p).fleshAmount() == 2, "a use while ethereal gave flesh " + CrimsonState.get(p).fleshAmount());
        // a wand in hand costs nothing
        ItemStack wand = TestSupport.fullWand();
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        NeoForge.EVENT_BUS.post(new AttackEntityEvent(p, zombie));
        check(problems, CrimsonState.get(p).fleshAmount() == 2, "an attack with a wand gave flesh");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        // six protolimbs stop the gain
        CrimsonState.set(p, CrimsonState.get(p).withProtolimbs(6));
        NeoForge.EVENT_BUS.post(new AttackEntityEvent(p, zombie));
        check(problems, CrimsonState.get(p).fleshAmount() == 2, "flesh grew with six protolimbs");
        CrimsonState.set(p, CrimsonState.get(p).withProtolimbs(0));
        // creative players gain none
        p.setGameMode(GameType.CREATIVE);
        NeoForge.EVENT_BUS.post(new AttackEntityEvent(p, zombie));
        check(problems, CrimsonState.get(p).fleshAmount() == 2, "a creative player gained flesh");
        p.setGameMode(GameType.SURVIVAL);
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void flesh_max_health_modifier(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = TestSupport.player(helper, "modifier");
        var max = p.getAttribute(Attributes.MAX_HEALTH);
        double base = max.getBaseValue();
        check(problems, base >= 10, "test setup: base max health " + base);
        check(problems, max.getModifier(CrimsonState.FLESH_ID) == null, "the modifier exists with no flesh");
        p.setHealth((float) base);
        CrimsonState.set(p, CrimsonState.get(p).withFlesh(5));
        check(problems, p.getMaxHealth() == base - 5, "flesh 5 gave max health " + p.getMaxHealth());
        check(problems, p.getHealth() == base - 5, "health was not clamped to the new maximum: " + p.getHealth());
        CrimsonState.set(p, CrimsonState.get(p).withFlesh(500));
        check(problems, p.getMaxHealth() == 2.0F, "huge flesh left max health at " + p.getMaxHealth() + " (the floor is 2)");
        CrimsonState.set(p, CrimsonState.get(p).withFlesh(0));
        check(problems, p.getMaxHealth() == base && max.getModifier(CrimsonState.FLESH_ID) == null, "flesh 0 did not restore max health " + p.getMaxHealth());
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void respawn_rule(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var full = CrimsonState.respawnRule(new CrimsonState.State(25, true, true, 80, 4), 20.0);
        check(problems, full.fleshAmount() == 18, "ethereal with flesh over HP respawned with flesh " + full.fleshAmount() + ", expected 18");
        check(problems, !full.ethereal() && !full.pontifexRobeToggle() && full.protolimbs() == 0 && full.chainedTime() == 0, "respawn did not clear the flags: " + full);
        var low = CrimsonState.respawnRule(new CrimsonState.State(5, true, false, 0, 0), 20.0);
        check(problems, low.fleshAmount() == 5, "flesh under HP changed to " + low.fleshAmount());
        var notEthereal = CrimsonState.respawnRule(new CrimsonState.State(25, false, false, 0, 0), 20.0);
        check(problems, notEthereal.fleshAmount() == 25, "flesh of a player who died not ethereal changed to " + notEthereal.fleshAmount());
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void chained_blocks_and_counts_down(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = TestSupport.player(helper, "chain");
        var use = new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND);
        NeoForge.EVENT_BUS.post(use);
        check(problems, !use.isCanceled(), "baseline: a free player's use was cancelled");
        Chained.chain(p, 3);
        check(problems, Chained.isChained(p), "chain(3) did not chain");
        var use2 = new PlayerInteractEvent.RightClickItem(p, InteractionHand.MAIN_HAND);
        NeoForge.EVENT_BUS.post(use2);
        check(problems, use2.isCanceled(), "a chained player's use went through");
        var zombie = helper.spawn(EntityType.ZOMBIE, new Vec3(1.5, 2, 1.5));
        var attack = new AttackEntityEvent(p, zombie);
        NeoForge.EVENT_BUS.post(attack);
        check(problems, attack.isCanceled(), "a chained player's attack went through");
        tick(p);
        tick(p);
        check(problems, CrimsonState.get(p).chainedTime() == 1, "after two ticks chainedTime is " + CrimsonState.get(p).chainedTime());
        tick(p);
        check(problems, !Chained.isChained(p), "three ticks did not free the player");
        Chained.chain(p, 50);
        Chained.free(p);
        check(problems, !Chained.isChained(p), "free() left the player chained");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void ethereal_flight_and_idle(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer idle = TestSupport.player(helper, "idle");
        tick(idle);
        check(problems, !idle.hasData(CrimsonState.ATTACHMENT), "ticking an idle player attached state (idle work)");
        ServerPlayer p = TestSupport.player(helper, "fly");
        p.setDeltaMovement(0, 1.0, 0);
        CrimsonState.set(p, CrimsonState.get(p).withEthereal(true));
        tick(p);
        check(problems, p.noPhysics, "ethereal: no-clip is off");
        check(problems, p.getDeltaMovement().y == 0.0, "ethereal: vertical velocity " + p.getDeltaMovement().y + " not zeroed");
        p.setShiftKeyDown(true);
        p.setDeltaMovement(0, -0.5, 0);
        tick(p);
        check(problems, p.getDeltaMovement().y == -0.5, "sneaking ethereal player's vertical velocity was zeroed");
        p.setShiftKeyDown(false);
        CrimsonState.set(p, CrimsonState.get(p).withEthereal(false));
        check(problems, !p.noPhysics, "leaving the state left no-clip on");
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void robe_toggle_on_state(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = TestSupport.player(helper, "robe");
        wearSet(p, 4);
        check(problems, PontifexToggle.toggle(p), "the toggle did not work with the full set");
        CrimsonState.State s = CrimsonState.get(p);
        check(problems, s.pontifexRobeToggle() && s.ethereal() && s.chainedTime() == PontifexToggle.CHAIN_TICKS, "toggle on gave " + s);
        tick(p);
        check(problems, CrimsonState.get(p).ethereal() && CrimsonState.get(p).chainedTime() == PontifexToggle.CHAIN_TICKS - 1, "a tick while on gave " + CrimsonState.get(p));
        // 21 ticks later the chain was topped up again, never running out
        for (int i = 0; i < 40; i++) {
            tick(p);
        }
        check(problems, CrimsonState.get(p).chainedTime() > 60, "the chain ran down while the toggle was on: " + CrimsonState.get(p).chainedTime());
        wearSet(p, 3);
        tick(p);
        s = CrimsonState.get(p);
        check(problems, !s.pontifexRobeToggle() && !s.ethereal(), "removing a piece left the state on: " + s);
        check(problems, !PontifexRobe.isFullSet(p), "test setup: still the full set");
        // ethereal by other means (the Peeler): the key does not toggle it away
        wearSet(p, 4);
        CrimsonState.set(p, CrimsonState.get(p).withEthereal(true));
        check(problems, !PontifexToggle.toggle(p) && CrimsonState.get(p).ethereal(), "the key cancelled a non-toggle ethereal state");
        TestSupport.done(helper, problems);
    }
}
