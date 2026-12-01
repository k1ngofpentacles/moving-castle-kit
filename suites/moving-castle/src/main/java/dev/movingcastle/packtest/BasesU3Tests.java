package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.api.casters.FocusCaster;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.spell.event.SpellCastEvent;
import com.leclowndu93150.thaumaturge.api.spell.event.SpellNodeEvent;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletGraft;
import dev.movingcastle.thaumicbases.api.bracelet.DualGraftEvent;
import dev.movingcastle.thaumicbases.bracelet.DualGraftCast;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.items.RechargeAccess;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttachments;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletEquipRefusedEvent;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletStance;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import dev.movingcastle.thaumicbases.registry.TBAttachments;
import dev.movingcastle.thaumicbases.registry.TBItems;
import dev.movingcastle.thaumicbases.ukulele.UkuleleVariant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;

/**
 * Thaumic Bases U-3 parts B1 and B2 (the held-caster graft): the cast key's own cooldown, one off-hand bracelet, the graft gate, the channel queries, stance priority.
 * Batch {@code bases_u3_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesU3Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";

    private BasesU3Tests() {
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static SpellNode node(String ns, String part, SpellNode... children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of(children));
    }

    private static ItemStack focus(CastStyle style, SpellNode... children) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(style, new SpellNode(Spell.ORIGIN, Optional.empty(), java.util.Map.of(), List.of(children))));
        return focus;
    }

    private static ItemStack fireFocus(CastStyle style) {
        return focus(style, node(TT, "projectile", node(TT, "fire")));
    }

    private static ItemStack bracelet(String kind, ItemStack focus) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(NS, kind + "_bracelet")));
        WandVisHelper.fill(stack);
        if (!focus.isEmpty()) {
            ((CastingBracelet) stack.getItem()).socketFocus(stack, focus);
        }
        return stack;
    }

    private static ServerPlayer player(GameTestHelper helper, String prefix) {
        ServerPlayer p = TestSupport.player(helper, prefix);
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        p.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        p.setData(TBAttachments.BRACELET_COOLDOWN, 0L);
        TestSupport.grantResearch(p);
        TestSupport.grantAspects(p, 100);
        return p;
    }

    private static void wear(ServerPlayer player, ItemStack bracelet) {
        CuriosApi.getCuriosInventory(player).flatMap(inv -> inv.getStacksHandler("bracelet"))
                .orElseThrow(() -> new GameTestAssertException("players have no Curios bracelet slot"))
                .getStacks().setStackInSlot(0, bracelet);
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    private static long host(ServerPlayer p) {
        return p.getData(TTAttachments.CASTER_COOLDOWN);
    }

    /** A V cast sets V's cooldown and leaves the host's alone (even while the host's runs); right-click sets the host's and leaves V's. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_cooldown_split(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack focus = fireFocus(CastStyle.INSTANT);
        // V cast with the host's cooldown ready
        ServerPlayer v = player(helper, "u3cs");
        ItemStack worn = bracelet("void", focus);
        wear(v, worn);
        int before = totalVis(worn);
        BraceletApi.press(v);
        expect(problems, totalVis(worn) < before, "the V cast spent nothing");
        expect(problems, BraceletApi.cooldown(v) > 0 && BraceletApi.onCooldown(v), "V's cooldown is not set: " + BraceletApi.cooldown(v));
        expect(problems, host(v) == 0L, "the V cast changed the host's cooldown to " + host(v));
        expect(problems, !v.getCooldowns().isOnCooldown(worn.getItem()), "V set a vanilla item cooldown (it would block right-click of the same kind)");
        // V cast while the host's cooldown runs: V is independent, and the host's value is kept
        ServerPlayer both = player(helper, "u3cb");
        ItemStack worn2 = bracelet("void", focus);
        wear(both, worn2);
        long hostEnd = both.level().getGameTime() + 400L;
        both.setData(TTAttachments.CASTER_COOLDOWN, hostEnd);
        int before2 = totalVis(worn2);
        BraceletApi.press(both);
        expect(problems, totalVis(worn2) < before2 && BraceletApi.cooldown(both) > 0, "a V cast was refused while only the host's cooldown ran");
        expect(problems, host(both) == hostEnd, "the host's cooldown was " + host(both) + ", expected the kept " + hostEnd);
        // right-click on a held bracelet: the host's cooldown, not V's
        ServerPlayer hand = player(helper, "u3ch");
        ItemStack held = bracelet("void", focus);
        hand.setItemInHand(InteractionHand.MAIN_HAND, held);
        int before3 = totalVis(held);
        held.getItem().use(hand.level(), hand, InteractionHand.MAIN_HAND);
        expect(problems, totalVis(held) < before3, "the right-click cast spent nothing");
        expect(problems, host(hand) > hand.level().getGameTime(), "right-click set no host cooldown");
        expect(problems, BraceletApi.cooldown(hand) == 0, "right-click set V's cooldown " + BraceletApi.cooldown(hand));
        // set / clear
        BraceletApi.setCooldown(hand, 30);
        expect(problems, BraceletApi.cooldown(hand) == 30, "setCooldown 30 gave " + BraceletApi.cooldown(hand));
        BraceletApi.setCooldown(hand, 0);
        expect(problems, !BraceletApi.onCooldown(hand), "setCooldown 0 did not clear");
        TestSupport.done(helper, problems);
    }

    /** V is refused while V cools though the host's is ready; right-click works while only V cools. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_v_refused_while_cooling(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack focus = fireFocus(CastStyle.INSTANT);
        ServerPlayer p = player(helper, "u3vr");
        ItemStack worn = bracelet("void", focus);
        wear(p, worn);
        BraceletApi.setCooldown(p, 200);
        int before = totalVis(worn);
        BraceletApi.press(p);
        expect(problems, totalVis(worn) == before, "V cast while V cooled, spent " + (before - totalVis(worn)));
        expect(problems, host(p) == 0L, "the refused press touched the host's cooldown");
        ItemStack held = bracelet("gold", focus);
        p.setItemInHand(InteractionHand.MAIN_HAND, held);
        int beforeHeld = totalVis(held);
        held.getItem().use(p.level(), p, InteractionHand.MAIN_HAND);
        expect(problems, totalVis(held) < beforeHeld && host(p) > p.level().getGameTime(), "right-click did not cast while only V cooled");
        TestSupport.done(helper, problems);
    }

    private static ItemStack fullUkulele() {
        ItemStack stack = new ItemStack(TBItems.UKULELE.get());
        RechargeAccess.addVis(stack, UkuleleVariant.CAPACITY);
        return stack;
    }

    /** The ukulele graft (a stance V cast) sets V's cooldown, not the host's. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_ukulele_graft_cooldown(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3ug");
        wear(p, bracelet("iron", focus(CastStyle.INSTANT, node(TT, "bolt", node(TT, "fire")))));
        ItemStack b = bracelet("iron", focus(CastStyle.INSTANT, node(NS, "song_electric")));
        p.setItemInHand(InteractionHand.MAIN_HAND, b);
        p.setItemInHand(InteractionHand.OFF_HAND, fullUkulele());
        p.startUsingItem(InteractionHand.OFF_HAND);
        BraceletApi.press(p);
        expect(problems, BraceletApi.cooldown(p) > 0, "the graft set no V cooldown");
        expect(problems, host(p) == 0L, "the graft set the host's cooldown " + host(p));
        expect(problems, !p.getCooldowns().isOnCooldown(b.getItem()), "the graft set a vanilla item cooldown");
        TestSupport.done(helper, problems);
    }

    private static final AtomicInteger REFUSED = new AtomicInteger();

    /** Only one off-hand bracelet: Curios refuses while the off hand holds one; the off hand bounces while one is worn; the event fires. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_one_offhand_bracelet(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3eq");
        ItemStack gold = bracelet("gold", ItemStack.EMPTY);
        ItemStack iron = bracelet("iron", ItemStack.EMPTY);
        SlotContext slot = new SlotContext("bracelet", p, 0, false, true);
        CastingBracelet item = (CastingBracelet) iron.getItem();
        expect(problems, item.canEquip(slot, iron), "Curios refused a bracelet with an empty off hand");
        p.setItemInHand(InteractionHand.OFF_HAND, gold);
        expect(problems, !item.canEquip(slot, iron), "Curios accepted a bracelet while the off hand holds one");
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);

        // a bracelet worn; a second moved into the off hand bounces back to the inventory
        wear(p, iron);
        Consumer<BraceletEquipRefusedEvent> listener = e -> {
            if (e.player() == p && e.bracelet().getItem() == gold.getItem()) {
                REFUSED.incrementAndGet();
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        int seen = REFUSED.get();
        try {
            p.setItemInHand(InteractionHand.OFF_HAND, gold.copy());
            NeoForge.EVENT_BUS.post(new LivingEquipmentChangeEvent(p, EquipmentSlot.OFFHAND, ItemStack.EMPTY, gold));
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        expect(problems, p.getOffhandItem().isEmpty(), "the off-hand bracelet stayed: " + p.getOffhandItem());
        expect(problems, p.getInventory().countItem(gold.getItem()) == 1, "the bounced bracelet is not in the inventory");
        expect(problems, REFUSED.get() == seen + 1, "BraceletEquipRefusedEvent fired " + (REFUSED.get() - seen) + " times");

        // with none worn, the off hand takes one
        ServerPlayer q = player(helper, "u3eq2");
        q.setItemInHand(InteractionHand.OFF_HAND, gold.copy());
        NeoForge.EVENT_BUS.post(new LivingEquipmentChangeEvent(q, EquipmentSlot.OFFHAND, ItemStack.EMPTY, gold));
        expect(problems, q.getOffhandItem().getItem() == gold.getItem(), "a lone off-hand bracelet was bounced");
        TestSupport.done(helper, problems);
    }

    /** The graft gate: a registered one refuses and graftRefusal returns it; with none registered, null. Registered once, tag-bound. */
    private static boolean gated;

    private static void ensureGate() {
        synchronized (BasesU3Tests.class) {
            if (!gated) {
                gated = true;
                BraceletApi.registerGraftGate((player, focus) -> player.getTags().contains("u3_gate") ? Component.literal("u3 refused") : null);
            }
        }
    }

    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_gate(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer plain = player(helper, "u3gg");
        ItemStack tone = fireFocus(CastStyle.INSTANT);
        expect(problems, BraceletApi.graftRefusal(plain, tone) == null, "a refusal with no gate registered");
        ensureGate();
        expect(problems, BraceletApi.graftRefusal(plain, tone) == null, "an untagged player was refused");
        ServerPlayer tagged = player(helper, "u3gg2");
        tagged.addTag("u3_gate");
        Component refusal = BraceletApi.graftRefusal(tagged, tone);
        expect(problems, refusal != null && refusal.getString().equals("u3 refused"), "graftRefusal gave " + refusal);
        TestSupport.done(helper, problems);
    }

    /** vChannelling is true during a V channel and false after release; mainCaster is empty unless the main hand is in use. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_channel_queries(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3cq");
        ItemStack worn = bracelet("void", fireFocus(CastStyle.CHANNELED));
        wear(p, worn);
        expect(problems, !BraceletApi.vChannelling(p), "channelling before the press");
        BraceletApi.press(p);
        expect(problems, BraceletApi.vChannelling(p), "not channelling after pressing a channel");
        BraceletApi.release(p);
        expect(problems, !BraceletApi.vChannelling(p), "channelling after the release");

        ItemStack wand = TestSupport.fullWand();
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        expect(problems, BraceletApi.mainCaster(p).isEmpty(), "mainCaster not empty while not using");
        p.startUsingItem(InteractionHand.MAIN_HAND);
        expect(problems, BraceletApi.mainCaster(p) == wand || (!BraceletApi.mainCaster(p).isEmpty() && BraceletApi.mainCaster(p).getItem() == wand.getItem()),
                "mainCaster is " + BraceletApi.mainCaster(p) + " while the main-hand wand is in use");
        p.stopUsingItem();
        expect(problems, BraceletApi.mainCaster(p).isEmpty(), "mainCaster not empty after stopping");
        p.setItemInHand(InteractionHand.OFF_HAND, TestSupport.fullWand());
        p.startUsingItem(InteractionHand.OFF_HAND);
        expect(problems, BraceletApi.mainCaster(p).isEmpty(), "mainCaster returned an off-hand use");
        p.stopUsingItem();
        TestSupport.done(helper, problems);
    }

    private static boolean prioritised;

    private static BraceletStance stance(String tag, int priority) {
        return new BraceletStance() {
            @Override
            public boolean applies(LivingEntity entity) {
                return entity.getTags().contains(tag);
            }

            @Override
            public int priority() {
                return priority;
            }
        };
    }

    /** The applying stance with the highest priority wins; ties go to the first registered. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_stance_priority(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BraceletStance[] all = new BraceletStance[3];
        synchronized (BasesU3Tests.class) {
            if (!prioritised) {
                prioritised = true;
                SAVED[0] = stance("u3_a", 0);
                SAVED[1] = stance("u3_b", 1);
                SAVED[2] = stance("u3_c", 0);
                for (BraceletStance s : SAVED) {
                    BraceletApi.addStance(s);
                }
            }
        }
        all = SAVED;
        ServerPlayer p = player(helper, "u3sp");
        p.addTag("u3_a");
        expect(problems, BraceletApi.stanceOf(p) == all[0], "a alone should apply");
        p.addTag("u3_c");
        expect(problems, BraceletApi.stanceOf(p) == all[0], "a tie should go to the first registered");
        p.addTag("u3_b");
        expect(problems, BraceletApi.stanceOf(p) == all[1], "priority 1 should win over priority 0");
        p.removeTag("u3_b");
        p.removeTag("u3_a");
        expect(problems, BraceletApi.stanceOf(p) == all[2], "c alone should apply");
        TestSupport.done(helper, problems);
    }


    // ------------------------------------------------------------------ B2: the held-caster graft

    private static ItemStack wandWith(ItemStack focus) {
        ItemStack wand = TestSupport.fullWand();
        ((FocusCaster) wand.getItem()).socketFocus(wand, focus);
        return wand;
    }

    private static Spell spellOf(ItemStack focus) {
        return Spells.spellOf(focus);
    }

    /** Records the dual graft's phases and the spells cast (Post) by one player while it is registered. */
    private static final class Watch {
        final List<DualGraftEvent.Phase> phases = new ArrayList<>();
        final List<Spell> cast = new ArrayList<>();
        /** Parts of the nodes that really ran (a cancelled node is not seen) for this player. */
        final List<String> nodes = new ArrayList<>();
        private final ServerPlayer player;
        private final Consumer<SpellNodeEvent> onNode;
        private final Consumer<DualGraftEvent> onPhase;
        private final Consumer<SpellCastEvent.Post> onPost;

        Watch(ServerPlayer player) {
            this.player = player;
            this.onPhase = e -> {
                if (e.player() == player) {
                    phases.add(e.phase());
                }
            };
            this.onPost = e -> {
                if (e.caster() == player) {
                    cast.add(e.spell());
                }
            };
            this.onNode = e -> {
                if (e.context().caster() == player) {
                    nodes.add(e.context().partKey().location().getPath());
                }
            };
            NeoForge.EVENT_BUS.addListener(this.onNode);
            NeoForge.EVENT_BUS.addListener(this.onPhase);
            NeoForge.EVENT_BUS.addListener(this.onPost);
        }

        void close() {
            NeoForge.EVENT_BUS.unregister(this.onNode);
            NeoForge.EVENT_BUS.unregister(this.onPhase);
            NeoForge.EVENT_BUS.unregister(this.onPost);
        }
    }

    /** One host pulse of the main-hand channel: the used ticks are the main spell's pulse interval. */
    private static void pulse(ServerPlayer p) {
        ItemStack use = p.getUseItem();
        Spell spell = Spells.spellOf(((FocusCaster) use.getItem()).socketedFocus(use));
        int interval = Spells.analyze(spell, null, p.level().registryAccess(), p).pulseInterval();
        use.getItem().onUseTick(p.level(), p, use, use.getItem().getUseDuration(use, p) - interval);
    }

    /** The host's release of a charge held for {@code ticks}. */
    private static void releaseCharge(ServerPlayer p, int ticks) {
        ItemStack use = p.getUseItem();
        use.getItem().releaseUsing(use, p.level(), p, use.getItem().getUseDuration(use, p) - ticks);
    }

    private static int chargeTicks(ServerPlayer p) {
        ItemStack use = p.getUseItem();
        Spell spell = Spells.spellOf(((FocusCaster) use.getItem()).socketedFocus(use));
        return Spells.analyze(spell, null, p.level().registryAccess(), p).chargeTicks();
    }

    private static ItemStack boltFrost(CastStyle style) {
        return focus(style, node(TT, "bolt", node(TT, "frost")));
    }

    private static ItemStack fireTone() {
        return focus(CastStyle.INSTANT, node(TT, "projectile", node(TT, "fire")));
    }

    /** The vis per primal the graft should cost from {@code stack}: the same payment made on a copy, by the graft's own aspects. */
    private static ItemStack expectedStore(ServerPlayer p, ItemStack stack, Spell graft, float share) {
        ItemStack copy = stack.copy();
        var reg = p.level().registryAccess();
        var summary = Spells.analyze(graft, null, reg, p);
        int centivis = Math.round(summary.vis() * share * 100.0F);
        var split = WandVisHelper.primalSplit(centivis, com.leclowndu93150.thaumaturge.content.spell.item.FocusItems.aspects(summary, reg));
        WandVisHelper.payCosts(copy, p, split, true, false);
        return copy;
    }

    private static boolean sameStore(ItemStack a, ItemStack b) {
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            if (WandVisHelper.getVis(a, primal) != WandVisHelper.getVis(b, primal)) {
                return false;
            }
        }
        return true;
    }

    private static Spell expectedGraft(ServerPlayer p, ItemStack mainFocus, ItemStack tone) {
        return BraceletGraft.build(spellOf(mainFocus), spellOf(tone), p.level().registryAccess());
    }

    /** V during a main-hand channel casts the bracelet's effects at each pulse, paid by the main hand, V's cooldown untouched; V release ends it. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_channel(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3g1");
        expect(problems, PlayerResearchAccess.of(p).hasCompleted(DualGraftCast.RESEARCH), "the research grant did not include dual_casting");
        ItemStack mainFocus = boltFrost(CastStyle.CHANNELED);
        ItemStack tone = fireTone();
        ItemStack worn = bracelet("void", tone);
        wear(p, worn);
        ItemStack wand = wandWith(mainFocus);
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        p.startUsingItem(InteractionHand.MAIN_HAND);
        ItemStack use = p.getUseItem();
        Spell graft = expectedGraft(p, mainFocus, tone);
        expect(problems, graft != null, "the test graft does not build");
        Watch watch = new Watch(p);
        try {
            int wornBefore = totalVis(worn);
            int mainBefore = totalVis(use);
            BraceletApi.press(p);
            expect(problems, DualGraftCast.channelling(p), "V did not start a graft channel");
            float shareC = Spells.analyze(spellOf(mainFocus), null, p.level().registryAccess(), p).pulseInterval() / 20.0F;
            ItemStack expected = expectedStore(p, use, graft, shareC);
            ItemStack mainSplitCopy = use.copy();
            pulse(p);
            expect(problems, sameStore(use, expected), "the pulse did not spend exactly the graft's own aspects");
            expect(problems, !sameStore(use, mainSplitCopy), "the pulse spent nothing");
            expect(problems, totalVis(use) < mainBefore, "the main-hand caster paid nothing for the pulse");
            expect(problems, totalVis(worn) == wornBefore, "the worn bracelet paid " + (wornBefore - totalVis(worn)));
            expect(problems, BraceletApi.cooldown(p) == 0 && !BraceletApi.onCooldown(p), "V's cooldown was set: " + BraceletApi.cooldown(p));
            expect(problems, host(p) == 0L, "a channel graft set the host's cooldown " + host(p));
            expect(problems, graft != null && watch.cast.contains(graft), "the grafted spell was not cast: " + watch.cast.size() + " casts");
            expect(problems, watch.nodes.contains("fire") && !watch.nodes.contains("frost"), "nodes that ran: " + watch.nodes);
            // V released: the graft ends, the main-hand channel goes on as itself
            BraceletApi.release(p);
            expect(problems, !DualGraftCast.channelling(p), "the graft channel ran on after V was let go");
            expect(problems, p.isUsingItem(), "the main-hand use stopped with V's release");
            watch.nodes.clear();
            pulse(p);
            expect(problems, watch.nodes.contains("frost") && !watch.nodes.contains("fire"), "the main-hand channel did not pulse as itself after V's release: " + watch.nodes);
            expect(problems, watch.phases.equals(List.of(DualGraftEvent.Phase.CHANNEL_START, DualGraftEvent.Phase.CHANNEL_END)),
                    "phases " + watch.phases);
        } finally {
            watch.close();
        }
        TestSupport.done(helper, problems);
    }

    /** An instant main-hand focus never combines: V casts the worn bracelet alone. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_instant_main_alone(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3g2");
        ItemStack worn = bracelet("void", fireTone());
        wear(p, worn);
        p.setItemInHand(InteractionHand.MAIN_HAND, wandWith(fireTone()));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        int before = totalVis(worn);
        BraceletApi.press(p);
        expect(problems, !DualGraftCast.channelling(p) && !DualGraftCast.marked(p), "an instant main-hand focus grafted");
        expect(problems, totalVis(worn) < before && BraceletApi.cooldown(p) > 0, "V did not cast the worn bracelet alone");
        TestSupport.done(helper, problems);
    }

    /** Without the research, V casts the worn bracelet alone. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_needs_research(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3g3");
        PlayerResearchAccess.of(p).forget(DualGraftCast.RESEARCH);
        ItemStack worn = bracelet("void", fireTone());
        wear(p, worn);
        p.setItemInHand(InteractionHand.MAIN_HAND, wandWith(boltFrost(CastStyle.CHANNELED)));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        int before = totalVis(worn);
        BraceletApi.press(p);
        expect(problems, !DualGraftCast.channelling(p), "a graft started without the research");
        expect(problems, totalVis(worn) < before && BraceletApi.cooldown(p) > 0, "V did not cast the worn bracelet alone");
        TestSupport.done(helper, problems);
    }

    private static boolean stanced;

    /** A stance that applies keeps V: no graft. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_stance_keeps_v(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        synchronized (BasesU3Tests.class) {
            if (!stanced) {
                stanced = true;
                BraceletApi.addStance(stance("u3_b2_stance", 0));
            }
        }
        ServerPlayer p = player(helper, "u3g4");
        p.addTag("u3_b2_stance");
        ItemStack worn = bracelet("void", fireTone());
        wear(p, worn);
        p.setItemInHand(InteractionHand.MAIN_HAND, wandWith(boltFrost(CastStyle.CHANNELED)));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        BraceletApi.press(p);
        expect(problems, !DualGraftCast.channelling(p), "a graft started while a stance applied");
        TestSupport.done(helper, problems);
    }

    /** The graft gate refuses: nothing is cast or spent, and the refusal is announced. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_gate_refuses(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ensureGate();
        ServerPlayer p = player(helper, "u3g5");
        p.addTag("u3_gate");
        ItemStack worn = bracelet("void", fireTone());
        wear(p, worn);
        ItemStack wand = wandWith(boltFrost(CastStyle.CHANNELED));
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        p.startUsingItem(InteractionHand.MAIN_HAND);
        ItemStack use = p.getUseItem();
        Watch watch = new Watch(p);
        try {
            int wornBefore = totalVis(worn);
            int mainBefore = totalVis(use);
            BraceletApi.press(p);
            pulse(p);
            expect(problems, !DualGraftCast.channelling(p), "a refused graft started");
            expect(problems, totalVis(worn) == wornBefore, "the worn bracelet paid " + (wornBefore - totalVis(worn)));
            expect(problems, BraceletApi.cooldown(p) == 0, "a refused press set V's cooldown");
            expect(problems, watch.phases.equals(List.of(DualGraftEvent.Phase.REFUSED)), "phases " + watch.phases);
            // the refused press cast nothing of its own: the only vis spent is the main hand's own pulse
            expect(problems, totalVis(use) <= mainBefore, "main-hand vis rose");
        } finally {
            watch.close();
        }
        TestSupport.done(helper, problems);
    }

    /** A bracelet with no effect has nothing to lend: refused, nothing spent. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_no_effects_refused(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3g6");
        ItemStack worn = bracelet("void", focus(CastStyle.INSTANT, node(TT, "projectile")));
        wear(p, worn);
        p.setItemInHand(InteractionHand.MAIN_HAND, wandWith(boltFrost(CastStyle.CHANNELED)));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        int before = totalVis(worn);
        Watch watch = new Watch(p);
        try {
            BraceletApi.press(p);
            expect(problems, !DualGraftCast.channelling(p), "a graft with no tone effect started");
            expect(problems, totalVis(worn) == before, "the worn bracelet paid");
            expect(problems, watch.phases.equals(List.of(DualGraftEvent.Phase.REFUSED)), "phases " + watch.phases);
        } finally {
            watch.close();
        }
        TestSupport.done(helper, problems);
    }

    /** A charged main-hand spell: V marks it, the release fires the grafted spell with the host's numbers, the main hand pays and cools. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_charged_fires(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3g7");
        ItemStack mainFocus = boltFrost(CastStyle.CHARGED);
        ItemStack tone = fireTone();
        ItemStack worn = bracelet("void", tone);
        wear(p, worn);
        p.setItemInHand(InteractionHand.MAIN_HAND, wandWith(mainFocus));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        ItemStack use = p.getUseItem();
        Spell graft = expectedGraft(p, mainFocus, tone);
        Watch watch = new Watch(p);
        try {
            int wornBefore = totalVis(worn);
            int mainBefore = totalVis(use);
            BraceletApi.press(p);
            expect(problems, DualGraftCast.marked(p) && !DualGraftCast.channelling(p), "V did not mark the charge");
            BraceletApi.release(p);
            expect(problems, DualGraftCast.marked(p), "V's release unmarked the charge");
            expect(problems, watch.cast.isEmpty(), "the mark itself cast something");
            ItemStack expectedC = expectedStore(p, use, graft, 1.0F);
            releaseCharge(p, chargeTicks(p));
            expect(problems, sameStore(use, expectedC), "the release did not spend exactly the graft's own aspects");
            int graftCd = Spells.analyze(graft, null, p.level().registryAccess(), p).cooldown();
            expect(problems, host(p) - p.level().getGameTime() == graftCd / 2,
                    "host cooldown " + (host(p) - p.level().getGameTime()) + ", expected the graft's " + graftCd + " halved");
            expect(problems, graft != null && watch.cast.contains(graft), "the release did not fire the grafted spell: " + watch.cast.size());
            expect(problems, watch.nodes.contains("fire") && !watch.nodes.contains("frost"), "nodes that ran: " + watch.nodes);
            expect(problems, totalVis(use) < mainBefore, "the main hand paid nothing");
            expect(problems, totalVis(worn) == wornBefore, "the worn bracelet paid");
            expect(problems, BraceletApi.cooldown(p) == 0, "V's cooldown was set");
            expect(problems, !DualGraftCast.marked(p), "the mark stayed after the release");
            expect(problems, watch.phases.equals(List.of(DualGraftEvent.Phase.CHARGE_MARK, DualGraftEvent.Phase.CHARGE_RELEASE)),
                    "phases " + watch.phases);
        } finally {
            watch.close();
        }
        TestSupport.done(helper, problems);
    }

    /** A marked charge released below the host's minimum fires nothing and spends nothing; the mark goes. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_charged_below_minimum(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u3g8");
        ItemStack worn = bracelet("void", fireTone());
        wear(p, worn);
        p.setItemInHand(InteractionHand.MAIN_HAND, wandWith(boltFrost(CastStyle.CHARGED)));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        ItemStack use = p.getUseItem();
        Watch watch = new Watch(p);
        try {
            int mainBefore = totalVis(use);
            BraceletApi.press(p);
            expect(problems, DualGraftCast.marked(p), "V did not mark the charge");
            releaseCharge(p, 1);
            p.stopUsingItem();
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
            expect(problems, watch.cast.isEmpty(), "something was cast below the minimum charge");
            expect(problems, totalVis(use) == mainBefore && host(p) == 0L, "something was spent or cooled below the minimum");
            expect(problems, !DualGraftCast.marked(p), "the mark stayed after the charge was dropped");
            expect(problems, watch.phases.equals(List.of(DualGraftEvent.Phase.CHARGE_MARK, DualGraftEvent.Phase.CHARGE_CANCEL)), "phases " + watch.phases);
        } finally {
            watch.close();
        }
        TestSupport.done(helper, problems);
    }

    /** A held bracelet as the aim pays at bracelet prices: the same as its own channel pulse without a graft. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_held_bracelet_prices(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack mainFocus = focus(CastStyle.CHANNELED, node(TT, "bolt", node(TT, "fire")));
        ItemStack tone = fireTone();
        ServerPlayer control = player(helper, "u3g9c");
        ItemStack heldC = bracelet("iron", mainFocus);
        control.setItemInHand(InteractionHand.MAIN_HAND, heldC);
        control.startUsingItem(InteractionHand.MAIN_HAND);
        ItemStack useC = control.getUseItem();
        int beforeC = totalVis(useC);
        pulse(control);
        int paidControl = beforeC - totalVis(useC);

        ServerPlayer p = player(helper, "u3g9");
        ItemStack worn = bracelet("void", tone);
        wear(p, worn);
        p.setItemInHand(InteractionHand.MAIN_HAND, bracelet("iron", mainFocus));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        ItemStack use = p.getUseItem();
        int before = totalVis(use);
        int wornBefore = totalVis(worn);
        BraceletApi.press(p);
        expect(problems, DualGraftCast.channelling(p), "a held bracelet as the aim did not graft");
        pulse(p);
        expect(problems, paidControl > 0, "the control pulse paid nothing");
        expect(problems, before - totalVis(use) == paidControl, "the graft paid " + (before - totalVis(use)) + ", a plain bracelet pulse " + paidControl);
        expect(problems, totalVis(worn) == wornBefore, "the worn bracelet paid");
        TestSupport.done(helper, problems);
    }

    /** The phase ids are the look's numbering; death ends a running graft channel (every end path tells the clients). */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_death_ends_and_ids(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int[] ids = {1, 2, 3, 4, 5, 6};
        DualGraftEvent.Phase[] all = DualGraftEvent.Phase.values();
        for (int i = 0; i < ids.length; i++) {
            expect(problems, all[i].id() == ids[i], all[i] + " has id " + all[i].id());
        }
        ServerPlayer p = player(helper, "u3gd");
        wear(p, bracelet("void", fireTone()));
        p.setItemInHand(InteractionHand.MAIN_HAND, wandWith(boltFrost(CastStyle.CHANNELED)));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        Watch watch = new Watch(p);
        try {
            BraceletApi.press(p);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(p, p.damageSources().generic()));
            expect(problems, !DualGraftCast.channelling(p), "the graft ran on after death");
            expect(problems, watch.phases.equals(List.of(DualGraftEvent.Phase.CHANNEL_START, DualGraftEvent.Phase.CHANNEL_END)), "phases " + watch.phases);
        } finally {
            watch.close();
        }
        TestSupport.done(helper, problems);
    }

    /** The research entry exists on the Bases tab with the bracelet entry as its parent. */
    @GameTest(batch = "bases_u3_", template = "empty")
    public static void bases_u3_graft_research_entry(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var entries = helper.getLevel().registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        IResearchEntry e = entries.get(ResourceLocation.fromNamespaceAndPath(NS, "dual_casting"));
        if (e == null) {
            problems.add("research entry thaumicbases:dual_casting is missing");
        } else {
            expect(problems, e.parents().stream().anyMatch(par -> par.id().equals(ResourceLocation.fromNamespaceAndPath(NS, "iron_bracelet"))),
                    "parents " + e.parents() + " lack the bracelet entry");
            expect(problems, e.stages().size() == 2, "stages " + e.stages().size());
        }
        TestSupport.done(helper, problems);
    }

    private static final BraceletStance[] SAVED = new BraceletStance[3];
}
