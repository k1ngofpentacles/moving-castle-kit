package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.event.SpellEffectEvent;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttachments;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import com.leclowndu93150.thaumaturge.content.casters.CasterManager;
import dev.movingcastle.thaumicconcilium.network.BashFxPayload;
import dev.movingcastle.thaumicconcilium.spell.Bash;
import dev.movingcastle.thaumicconcilium.spell.BashDash;
import dev.movingcastle.thaumicconcilium.spell.GuardSync;
import dev.movingcastle.thaumicconcilium.spell.ShieldFoci;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * S5b part 1, Bash as a dash and shove (docs/design/s5-bash-design.md "S5b build"): the gate, the dash, the wall stop, path shoves, the
 * cone at the midpoint, the cap of eight, the price at the end, the fall rule, the recast, the terrasteel cone, and the guard tag.
 * A fake player has no client to move it, so {@code runDash} moves it by its own delta each tick and drives {@code BashDash.tick}. Casts go through the worn bracelet's cast
 * key ({@code BraceletApi.press}) so the guard gate and the cast gate are on the path. The player stands at (2.5, 2, 2.5) facing
 * +z (yaw 0); a target at distance d in front is at z = 2.5 + d.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseS5Tests {
    private static final Logger LOG = LoggerFactory.getLogger("packtest");
    private static final String BATCH = "concilium_s5";
    private static final String TC = "thaumicconcilium";
    private static final String TT = "thaumaturge";

    private PhaseS5Tests() {
    }

    // ------------------------------------------------------------------------------ helpers

    private static SpellNode node(String ns, String part, SpellNode... children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of(children));
    }

    private static ItemStack focusOf(SpellNode... children) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(CastStyle.INSTANT, new SpellNode(Spell.ORIGIN, Optional.empty(), Map.of(), List.of(children))));
        return focus;
    }

    static ItemStack bashFocus() {
        return focusOf(node(TC, "bash", node(TC, "signal")));
    }

    private static boolean exists(String kind) {
        ResourceLocation id = ResourceLocation.parse(kind);
        return BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_bracelet"));
    }

    static ItemStack bracelet(String kind, ItemStack focus) {
        ResourceLocation id = ResourceLocation.parse(kind);
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(
                ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_bracelet")));
        WandVisHelper.fill(stack);
        ((CastingBracelet) stack.getItem()).socketFocus(stack, focus);
        return stack;
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    /** S5b-8: the shield foci need a shield of the thaumic line. */
    static net.minecraft.world.item.Item shieldItem() {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:thaumium_shield"));
    }

    static ItemStack thaumiumShield() {
        return new ItemStack(shieldItem());
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_refused_with_a_vanilla_shield(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack b = bracelet("thaumicbases:void", bashFocus());
        ServerPlayer p = shielded(helper, b, false);
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        p.startUsingItem(InteractionHand.OFF_HAND);   // raised, but not a thaumic shield
        Zombie z = zombie(helper, 0.0, 2.0);
        int before = totalVis(b);
        BraceletApi.press(p);
        if (totalVis(b) != before) {
            problems.add("a bash with a vanilla shield spent " + (before - totalVis(b)) + " vis");
        }
        if (pushed(z) || BashDash.active(p)) {
            problems.add("a refused bash moved something");
        }
        finish(helper, "bash vanilla shield refusal", 2, problems);
    }

    /** A fresh player at (2.5, 2, 2.5) facing +z, wearing the bracelet, a shield in the off hand; raised when {@code raised}. */
    static ServerPlayer shielded(GameTestHelper helper, ItemStack bracelet, boolean raised) {
        ServerPlayer p = TestSupport.player(helper, "s5bash");
        p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        BraceletApi.setCooldown(p, 0);
        TestSupport.grantResearch(p);
        TestSupport.grantAspects(p, 100);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        p.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        CuriosApi.getCuriosInventory(p).flatMap(inv -> inv.getStacksHandler("bracelet"))
                .orElseThrow(() -> new GameTestAssertException("players have no Curios bracelet slot"))
                .getStacks().setStackInSlot(0, bracelet);
        p.setItemInHand(InteractionHand.OFF_HAND, thaumiumShield());
        if (raised) {
            p.startUsingItem(InteractionHand.OFF_HAND);
        }
        return p;
    }

    /** A still zombie {@code ahead} blocks in front of the player and {@code right} to the side (z grows ahead). */
    private static Zombie zombie(GameTestHelper helper, double right, double ahead) {
        Vec3 at = helper.absoluteVec(new Vec3(2.5 + right, 2.0, 2.5 + ahead));
        Zombie z = EntityType.ZOMBIE.create(helper.getLevel());
        z.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        z.setNoAi(true);
        helper.getLevel().addFreshEntity(z);
        return z;
    }

    /** Counts the effects that land on each living creature (and cancels them). */
    private static Consumer<SpellEffectEvent> count(Map<LivingEntity, Integer> hits) {
        Consumer<SpellEffectEvent> listener = e -> e.target().entity().ifPresent(t -> {
            if (t instanceof LivingEntity living) {
                hits.merge(living, 1, Integer::sum);
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(listener);
        return listener;
    }

    private static boolean pushed(Zombie z) {
        return z.getDeltaMovement().horizontalDistanceSqr() > 0.01;
    }

    static void finish(GameTestHelper helper, String what, int tested, List<String> problems) {
        if (tested <= 0) {
            problems.add(what + ": nothing was tested");
        }
        problems.forEach(p -> LOG.error("Pack test: {}", p));
        LOG.info("Pack test: {} {} tested, {} problems", tested, what, problems.size());
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------------------ tests

    @GameTest(batch = BATCH, template = "big")
    public static void bash_refused_without_raised_shield(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack b = bracelet("thaumicbases:void", bashFocus());
        ServerPlayer p = shielded(helper, b, false);   // a shield, but not raised
        Zombie z = zombie(helper, 0.0, 2.0);
        int before = totalVis(b);
        BraceletApi.press(p);
        if (totalVis(b) != before) {
            problems.add("a bash with the shield down spent " + (before - totalVis(b)) + " vis");
        }
        if (pushed(z)) {
            problems.add("a refused bash shoved the zombie");
        }
        if (p.getCooldowns().isOnCooldown(shieldItem())) {
            problems.add("a refused bash cost the shield its cooldown");
        }
        finish(helper, "bash refusals", 3, problems);
    }

    /** S5b-7: a cast that is not from the worn bracelet (a wand's cast: the spell cast by the player alone) is refused even with the shield raised. */
    @GameTest(batch = BATCH, template = "big")
    public static void bash_refused_from_a_wand(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack b = bracelet("thaumicbases:void", bashFocus());
        ServerPlayer p = shielded(helper, b, true);   // shield raised, bracelet worn but not the caster
        p.setItemInHand(InteractionHand.MAIN_HAND, TestSupport.fullWand());
        Zombie z = zombie(helper, 0.0, 2.0);
        int before = totalVis(b);
        Spells.cast(p, Spells.spellOf(bashFocus()), 1.0F);
        if (BashDash.active(p)) {
            problems.add("a wand cast started a dash");
        }
        if (pushed(z)) {
            problems.add("a wand cast shoved the zombie");
        }
        if (p.getCooldowns().isOnCooldown(shieldItem())) {
            problems.add("a wand cast cost the shield its cooldown");
        }
        if (totalVis(b) != before) {
            problems.add("a wand cast spent bracelet vis");
        }
        finish(helper, "bash wand refusal", 4, problems);
    }

    // ------------------------------------------------------------------------------ the dash (S5b)

    /** Every Bash message the server sends while a test runs. */
    private static final List<BashFxPayload> SENT = new ArrayList<>();

    private static void listen() {
        SENT.clear();
        GuardSync.bashTap = SENT::add;
    }

    private static void unlisten() {
        GuardSync.bashTap = null;
    }

    private static long count(byte kind) {
        return SENT.stream().filter(m -> m.kind() == kind).count();
    }

    /**
     * Plays a started dash to its end the way the client would: a fake player has no client to move it, so each tick the test
     * moves it by its own delta movement (real collision, {@code Entity.move}) and runs the ticker at the next game time.
     * Returns the horizontal distance travelled.
     */
    static double runDash(ServerPlayer p, long startTick) {
        Vec3 from = p.position();
        for (int n = 1; n <= 12 && BashDash.active(p); n++) {
            Vec3 d = p.getDeltaMovement();
            p.move(MoverType.SELF, new Vec3(d.x, 0.0, d.z));
            BashDash.tick(startTick + n);
        }
        Vec3 to = p.position();
        return Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_dashes_three_blocks_in_four_ticks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            if (!BashDash.active(p)) {
                problems.add("the cast did not start a dash");
            }
            if (count(BashFxPayload.START) != 1) {
                problems.add("bashStart was sent " + count(BashFxPayload.START) + " times");
            } else {
                BashFxPayload s = SENT.get(0);
                if (s.n() != BashDash.DASH_TICKS || Math.abs(s.f1() - 3.0F) > 0.01F || s.tick() != t0) {
                    problems.add("bashStart carries " + s.n() + " ticks, " + s.f1() + " blocks, tick " + s.tick());
                }
            }
            double travelled = runDash(p, t0);
            if (Math.abs(travelled - 3.0) > 0.15) {
                problems.add("the dash travelled " + travelled + " blocks, expected about 3");
            }
            if (BashDash.active(p)) {
                problems.add("the dash is still running after 12 ticks");
            }
            BashFxPayload end = SENT.stream().filter(m -> m.kind() == BashFxPayload.END).findFirst().orElse(null);
            if (end == null) {
                problems.add("no bashEnd was sent");
            } else if (end.flag()) {
                problems.add("a dash on flat ground stopped early");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash dash", 4, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_stops_early_at_a_wall(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            for (int x = 0; x <= 5; x++) {
                for (int y = 2; y <= 4; y++) {
                    helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);   // z 4: the face is 1.5 blocks ahead of the player's centre
                }
            }
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            double travelled = runDash(p, t0);
            if (travelled > 1.5) {
                problems.add("the dash went " + travelled + " blocks into a wall 1.2 blocks away");
            }
            BashFxPayload end = SENT.stream().filter(m -> m.kind() == BashFxPayload.END).findFirst().orElse(null);
            if (end == null || !end.flag()) {
                problems.add("bashEnd did not report stoppedEarly at a wall");
            }
            if (!p.getCooldowns().isOnCooldown(shieldItem())) {
                problems.add("a dash stopped by a wall still pays the price");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash wall", 3, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_path_shoves_forward_out_and_runs_children_once(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        Map<LivingEntity, Integer> hits = new IdentityHashMap<>();
        var listener = count(hits);
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            Zombie onPath = zombie(helper, 0.3, 1.5);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            runDash(p, t0);
            Vec3 m = onPath.getDeltaMovement();
            if (m.z <= 0.05 || m.x <= 0.05) {
                problems.add("a zombie on the path right of the line was not shoved forward and outward (" + m + ")");
            }
            if (hits.getOrDefault(onPath, 0) != 1) {
                problems.add("the zombie on the path took the spell " + hits.getOrDefault(onPath, 0) + " times, expected once");
            }
            long pathShoves = SENT.stream().filter(s -> s.kind() == BashFxPayload.SHOVE && !s.flag() && s.targetId() == onPath.getId()).count();
            if (pathShoves != 1) {
                problems.add("bashShove(atCone=false) was sent " + pathShoves + " times for it");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            unlisten();
        }
        finish(helper, "bash path shove", 3, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_cone_fires_from_the_midpoint(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        Map<LivingEntity, Integer> hits = new IdentityHashMap<>();
        var listener = count(hits);
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            Zombie pastStop = zombie(helper, 0.0, 3.8);       // 0.8 beyond the stop (dash ends 3 ahead): shoved on the path or by the cone
            Zombie inCone = zombie(helper, 1.2, 3.5);         // clear of the path, 31 degrees off the axis from the midpoint
            Zombie besideStart = zombie(helper, 2.0, 0.0);    // 2 to the side of the start: behind the midpoint, outside the cone
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            runDash(p, t0);
            if (hits.getOrDefault(pastStop, 0) != 1) {
                problems.add("the zombie just past the stop took the spell " + hits.getOrDefault(pastStop, 0) + " times, expected once");
            }
            if (hits.getOrDefault(inCone, 0) != 1 || !pushed(inCone)) {
                problems.add("the zombie in the cone from the midpoint was hit " + hits.getOrDefault(inCone, 0) + " times, pushed " + pushed(inCone));
            }
            if (hits.containsKey(besideStart) || pushed(besideStart)) {
                problems.add("the zombie 2 blocks beside the start was hit: the cone is not at the midpoint");
            }
            BashFxPayload end = SENT.stream().filter(m -> m.kind() == BashFxPayload.END).findFirst().orElse(null);
            if (end == null || Math.abs(end.f1() - 45.0F) > 0.01F || Math.abs(end.f2() - 3.0F) > 0.01F) {
                problems.add("bashEnd did not carry the 45 degree cone of reach 3");
            } else if (Math.abs(end.b().z - (helper.absoluteVec(new Vec3(0.0, 0.0, 4.0)).z)) > 0.2) {
                problems.add("stoppedEarly=" + end.flag() + " sent=" + SENT.size() + " start=" + SENT.get(0).a() + " dir=" + SENT.get(0).b()
                        + " the cone apex " + end.b() + " end " + end.a() + " is not the midpoint of the dash, expected z "
                        + helper.absoluteVec(new Vec3(0.0, 0.0, 4.0)).z);
            }
            if (SENT.stream().noneMatch(s -> s.kind() == BashFxPayload.SHOVE && s.flag() && s.targetId() == inCone.getId())) {
                problems.add("no bashShove(atCone=true) for the zombie in the cone");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            unlisten();
        }
        finish(helper, "bash cone", 5, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_caps_at_eight_and_never_twice(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        Map<LivingEntity, Integer> hits = new IdentityHashMap<>();
        var listener = count(hits);
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            List<Zombie> zombies = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                zombies.add(zombie(helper, 0.0, 1.0 + 0.5 * i));              // on the path
            }
            for (int i = 0; i < 10; i++) {
                zombies.add(zombie(helper, 1.15 + 0.03 * i, 3.4 + 0.02 * i));   // for the cone
            }
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            runDash(p, t0);
            if (hits.size() != 8) {
                problems.add("13 creatures: " + hits.size() + " took the spell, expected 8");
            }
            for (Map.Entry<LivingEntity, Integer> e : hits.entrySet()) {
                if (e.getValue() != 1) {
                    problems.add("a creature took the spell " + e.getValue() + " times");
                }
            }
            if (count(BashFxPayload.SHOVE) != 8) {
                problems.add(count(BashFxPayload.SHOVE) + " bashShove messages, expected 8");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            unlisten();
        }
        finish(helper, "bash cap", 3, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_pays_the_price_at_the_end(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            zombie(helper, 0.0, 2.0);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            ItemStack shield = p.getOffhandItem();
            if (p.getCooldowns().isOnCooldown(shieldItem()) || shield.getDamageValue() != 0 || !p.isUsingItem()) {
                problems.add("the price was paid at the cast, not at the end of the dash");
            }
            runDash(p, t0);
            if (!p.getCooldowns().isOnCooldown(shieldItem()) || p.getCooldowns().getCooldownPercent(shieldItem(), 0.0F) < 0.9F) {
                problems.add("the shield has no fresh cooldown after the dash");
            }
            if (p.isUsingItem()) {
                problems.add("the player is still using the shield after the dash");
            }
            if (shield.getDamageValue() != Bash.WEAR_PER_CREATURE) {
                problems.add("the shield wear is " + shield.getDamageValue() + ", expected " + Bash.WEAR_PER_CREATURE + " for one creature");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash price", 4, problems);
    }

    /** S5b-12: a miss costs no durability (the shield still drops); N creatures struck cost N. */
    @GameTest(batch = BATCH, template = "big")
    public static void bash_wear_is_one_per_creature_struck(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", bashFocus()), true);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            runDash(p, t0);
            if (p.getOffhandItem().getDamageValue() != 0) {
                problems.add("a miss wore the shield by " + p.getOffhandItem().getDamageValue());
            }
            if (!p.getCooldowns().isOnCooldown(shieldItem())) {
                problems.add("a miss did not drop the shield");
            }
            if (SENT.stream().anyMatch(m -> m.kind() == BashFxPayload.END && m.n() != 0)) {
                problems.add("a completed dash's END message carried n != 0");
            }
        } finally {
            unlisten();
        }
        listen();
        try {
            ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", bashFocus()), true);
            zombie(helper, 0.0, 1.5);
            zombie(helper, 0.6, 2.5);
            zombie(helper, -0.6, 3.0);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            runDash(p, t0);
            long struck = count(BashFxPayload.SHOVE);
            if (struck != 3) {
                problems.add(struck + " creatures shoved, expected 3");
            }
            if (p.getOffhandItem().getDamageValue() != struck * Bash.WEAR_PER_CREATURE) {
                problems.add("the shield wear is " + p.getOffhandItem().getDamageValue() + " for " + struck + " creatures");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash wear per creature", 2, problems);
    }

    /** S5b-13: a dash cancelled while the player lives keeps the shield up (no cooldown), starts the recast, wears per creature, sends n == 1. */
    @GameTest(batch = BATCH, template = "big")
    public static void bash_cancelled_dash_keeps_the_shield_up(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", bashFocus()), true);
            zombie(helper, 0.0, 1.5);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            for (int n = 1; n <= 2; n++) {   // two steps, moved as runDash does: the path shove strikes the zombie
                Vec3 d = p.getDeltaMovement();
                p.move(MoverType.SELF, new Vec3(d.x, 0.0, d.z));
                BashDash.tick(t0 + n);
            }
            BashDash.tick(t0 + BashDash.MAX_AGE + 1);   // past the safety limit: cancelled while alive
            if (BashDash.active(p)) {
                problems.add("the dash is still running after the safety limit");
            }
            if (p.getCooldowns().isOnCooldown(shieldItem())) {
                problems.add("a cancelled dash put the shield on cooldown");
            }
            if (!p.isUsingItem()) {
                problems.add("a cancelled dash lowered the shield");
            }
            long struck = count(BashFxPayload.SHOVE);
            if (struck < 1 || p.getOffhandItem().getDamageValue() != struck * Bash.WEAR_PER_CREATURE) {
                problems.add("the cancelled dash wore the shield by " + p.getOffhandItem().getDamageValue() + " for " + struck + " struck");
            }
            float remaining = (float) BraceletApi.cooldown(p);   // the synthetic clock ran 11 ticks ahead: slack
            if (remaining < BashDash.MIN_RECAST_TICKS - 15) {
                problems.add("a cancelled dash left the cast cooldown at " + remaining + " ticks, expected the recast of about 100");
            }
            BashFxPayload end = SENT.stream().filter(m -> m.kind() == BashFxPayload.END).findFirst().orElse(null);
            if (end == null || end.n() != 1) {
                problems.add("the cancelled END message did not carry n == 1");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash cancel", 5, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_refused_on_a_lethal_fall_and_halves_a_survivable_one(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            p.fallDistance = 50.0F;   // 47 raw damage, half 23.5, against 20 health
            if (!Bash.fallWouldKill(p)) {
                problems.add("fallWouldKill is false for a 50 block fall at 20 health");
            }
            int before = totalVis(b);
            BraceletApi.press(p);
            if (totalVis(b) != before || BashDash.active(p)) {
                problems.add("a lethal-fall bash spent vis or started a dash");
            }
            if (SENT.stream().noneMatch(m -> m.kind() == BashFxPayload.REFUSED && m.n() == BashFxPayload.Reason.LETHAL_FALL.ordinal())) {
                problems.add("no bashRefused(LETHAL_FALL) was sent");
            }

            ServerPlayer q = shielded(helper, bracelet("thaumicbases:void", bashFocus()), true);
            q.fallDistance = 10.0F;   // 7 raw damage, half 3.5
            float health = q.getHealth();
            if (Bash.fallWouldKill(q)) {
                problems.add("fallWouldKill is true for a 10 block fall at full health");
            }
            // a fake player is invulnerable (NeoForge FakePlayer), so the damage itself cannot be read: the half is checked as a number
            if (Math.abs(Bash.halfFallDamage(q) - 3.5F) > 0.01F) {
                problems.add("half the damage of a 10 block fall is " + Bash.halfFallDamage(q) + ", expected 3.5");
            }
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(q);
            runDash(q, t0);   // finish it, so no dash outlives the test and ends inside the next one
            if (q.fallDistance != 0.0F) {
                problems.add("the fall distance was not reset");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash fall", 5, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_recast_waits_at_least_100_ticks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            runDash(p, t0);
            // the ticker ran on a synthetic clock (the cast tick plus n), the attachment counts from the real one: a few ticks of slack
            float remaining = (float) BraceletApi.cooldown(p);
            if (remaining < BashDash.MIN_RECAST_TICKS - 8) {
                problems.add("the cast cooldown is " + remaining + " ticks after a bash, expected at least about 100");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash recast", 1, problems);
    }

    @GameTest(batch = "concilium_dual_casting", template = "big")
    public static void bash_recast_on_v_cooldown(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        listen();
        try {
            ItemStack b = bracelet("thaumicbases:void", bashFocus());
            ServerPlayer p = shielded(helper, b, true);
            long t0 = helper.getLevel().getGameTime();
            BraceletApi.press(p);
            runDash(p, t0);
            if (BraceletApi.cooldown(p) < BashDash.MIN_RECAST_TICKS - 8) {
                problems.add("V's cooldown is " + BraceletApi.cooldown(p) + " after a bash, expected at least about 100");
            }
            if (p.getData(TTAttachments.CASTER_COOLDOWN) > helper.getLevel().getGameTime()) {
                problems.add("the bash touched the host's cast cooldown");
            }
        } finally {
            unlisten();
        }
        finish(helper, "bash recast on V", 2, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_terrasteel_cone_is_wider(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!exists("thaumicconcilium:terrasteel")) {
            LOG.info("Pack test: terrasteel bash skipped, Botania absent");
            helper.succeed();
            return;
        }
        int tested = 0;
        // 50 degrees off the axis at 2 blocks from the midpoint: outside the plain 90 degree cone, inside the terrasteel 120.
        for (String kind : List.of("thaumicbases:void", "thaumicconcilium:terrasteel")) {
            boolean terrasteel = kind.endsWith("terrasteel");
            listen();
            Map<LivingEntity, Integer> hits = new IdentityHashMap<>();
            var listener = count(hits);
            try {
                ServerPlayer p = shielded(helper, bracelet(kind, bashFocus()), true);
                Zombie z = zombie(helper, 1.53, 2.79);
                long t0 = helper.getLevel().getGameTime();
                BraceletApi.press(p);
                runDash(p, t0);
                tested++;
                if (pushed(z) != terrasteel) {
                    problems.add(kind + ": a zombie 50 degrees off was " + (pushed(z) ? "pushed" : "not pushed"));
                }
                if (terrasteel) {
                    if (hits.getOrDefault(z, 0) != 1) {
                        problems.add("the volley hit the zombie " + hits.getOrDefault(z, 0) + " times, expected one bash");
                    }
                    long struck = count(BashFxPayload.SHOVE);   // creatures of both rounds can stand in the cone: wear follows the shoves
                    if (struck < 1 || p.getOffhandItem().getDamageValue() != struck * Bash.WEAR_PER_CREATURE) {
                        problems.add("the volley wore the shield by " + p.getOffhandItem().getDamageValue() + " for " + struck + " struck");
                    }
                    BashFxPayload end = SENT.stream().filter(m -> m.kind() == BashFxPayload.END).findFirst().orElse(null);
                    if (end == null || Math.abs(end.f1() - 60.0F) > 0.01F) {
                        problems.add("bashEnd did not carry the 60 degree half angle");
                    }
                }
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
                unlisten();
            }
        }
        finish(helper, "bash terrasteel", tested, problems);
    }

    @GameTest(batch = BATCH, template = "big")
    public static void bash_is_guard_castable(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var reg = helper.getLevel().registryAccess();
        if (!ShieldFoci.castableBehindShield(bashFocus(), reg)) {
            problems.add("the guard stance refuses bash > effect");
        }
        if (!ShieldFoci.castableBehindShield(focusOf(node(TT, "widen", node(TC, "bash", node(TC, "signal")))), reg)) {
            problems.add("the guard stance refuses widen > bash > effect");
        }
        finish(helper, "bash guard tag", 2, problems);
    }
}
