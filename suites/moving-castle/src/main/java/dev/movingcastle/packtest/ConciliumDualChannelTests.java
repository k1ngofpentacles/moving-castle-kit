package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.api.casters.FocusCaster;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttachments;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import dev.movingcastle.thaumicbases.bracelet.DualGraftCast;
import dev.movingcastle.thaumicbases.registry.TBAttachments;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.spell.FocusPresets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

/** U-3 DC-C4: one channel of the five at a time across both hands (Concilium part 2). Batch {@code concilium_dual_channel}. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class ConciliumDualChannelTests {
    private static final String BATCH = "concilium_dual_channel";
    private static final String[] FIVE = {"spotlight", "warp_extraction", "vis_conductor", "reflection", "ethereal_manipulator"};

    private ConciliumDualChannelTests() {
    }

    private static ItemStack five(String name) {
        return switch (name) {
            case "spotlight" -> FocusPresets.SPOTLIGHT.stack();
            case "warp_extraction" -> FocusPresets.WARP_EXTRACTION.stack();
            case "vis_conductor" -> FocusPresets.VIS_CONDUCTOR.stack();
            case "reflection" -> FocusPresets.REFLECTION.stack();
            default -> FocusPresets.ETHEREAL_MANIPULATOR.stack();
        };
    }

    private static ServerPlayer player(GameTestHelper helper, String prefix, boolean research) {
        ServerPlayer p = TestSupport.player(helper, prefix);
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        p.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        p.setData(TBAttachments.BRACELET_COOLDOWN, 0L);
        TestSupport.grantResearch(p);
        TestSupport.grantAspects(p, 100);
        if (!research) {
            PlayerResearchAccess.of(p).forget(DualGraftCast.RESEARCH);
        }
        CuriosApi.getCuriosInventory(p).flatMap(inv -> inv.getStacksHandler("ring"))
                .orElseThrow(() -> new GameTestAssertException("players have no Curios ring slot"))
                .getStacks().setStackInSlot(0, new ItemStack(TCItems.RING_OF_BLUSTERING_LIGHT.get()));
        return p;
    }

    /** Wears a void bracelet holding {@code focus}. */
    private static ItemStack wear(ServerPlayer p, ItemStack focus) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumicbases", "void_bracelet")));
        WandVisHelper.fill(stack);
        ((CastingBracelet) stack.getItem()).socketFocus(stack, focus);
        CuriosApi.getCuriosInventory(p).flatMap(inv -> inv.getStacksHandler("bracelet"))
                .orElseThrow(() -> new GameTestAssertException("players have no Curios bracelet slot"))
                .getStacks().setStackInSlot(0, stack);
        return stack;
    }

    /** Puts a full wand with {@code focus} in the main hand and starts using it. */
    private static ItemStack hold(ServerPlayer p, ItemStack focus) {
        ItemStack wand = TestSupport.fullWand();
        ((FocusCaster) wand.getItem()).socketFocus(wand, focus);
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        p.startUsingItem(InteractionHand.MAIN_HAND);
        return p.getUseItem();
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    /** One host pulse of the main-hand channel. */
    private static void pulse(ServerPlayer p) {
        ItemStack use = p.getUseItem();
        Spell spell = Spells.spellOf(((FocusCaster) use.getItem()).socketedFocus(use));
        int interval = Spells.analyze(spell, null, p.level().registryAccess(), p).pulseInterval();
        use.getItem().onUseTick(p.level(), p, use, use.getItem().getUseDuration(use, p) - interval);
    }

    /** Posts the host's Pre for a main-hand pulse of {@code focus} and tells whether a listener cancelled it. */
    private static boolean preCanceled(ServerPlayer p, ItemStack focus, Spell spell) {
        com.leclowndu93150.thaumaturge.api.spell.event.SpellCastEvent.Pre pre =
                new com.leclowndu93150.thaumaturge.api.spell.event.SpellCastEvent.Pre(p, focus, spell, 1.0F, 1.0F);
        NeoForge.EVENT_BUS.post(pre);
        return pre.isCanceled();
    }

    /** A channelled Reflection on a beam: a five-channel with something to aim, so a graft can build on it. */
    private static ItemStack aimedReflection() {
        com.leclowndu93150.thaumaturge.api.spell.SpellNode refl = new com.leclowndu93150.thaumaturge.api.spell.SpellNode(
                dev.movingcastle.thaumicconcilium.spell.SpellTrees.part("reflection"), java.util.Optional.empty(),
                new java.util.LinkedHashMap<>(), List.of());
        com.leclowndu93150.thaumaturge.api.spell.SpellNode beam = new com.leclowndu93150.thaumaturge.api.spell.SpellNode(
                ResourceKey.create(com.leclowndu93150.thaumaturge.api.spell.part.SpellPart.REGISTRY_KEY,
                        ResourceLocation.fromNamespaceAndPath("thaumaturge", "beam")),
                java.util.Optional.empty(), new java.util.LinkedHashMap<>(java.util.Map.of("range", 8)), List.of(refl));
        ItemStack focus = new ItemStack(com.leclowndu93150.thaumaturge.registry.TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(com.leclowndu93150.thaumaturge.api.spell.CastStyle.CHANNELED,
                new com.leclowndu93150.thaumaturge.api.spell.SpellNode(Spell.ORIGIN, java.util.Optional.empty(), java.util.Map.of(), List.of(beam))));
        return focus;
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static List<String[]> pairs() {
        List<String[]> pairs = new ArrayList<>();
        for (String name : FIVE) {
            pairs.add(new String[] {name, name});
        }
        pairs.add(new String[] {"spotlight", "reflection"});
        return pairs;
    }

    /** V holds one of the five open; the wand's right-click start of another is refused: nothing paid, the use stops. */
    @GameTest(batch = BATCH, template = "empty")
    public static void v_open_refuses_right_click(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (String[] pair : pairs()) {
            String what = "V " + pair[0] + " / wand " + pair[1];
            ServerPlayer ctl = player(helper, "dcc" + n, false);   // control: the wand alone does pay for a pulse
            ItemStack cu = hold(ctl, five(pair[1]));
            int cb = totalVis(cu);
            pulse(ctl);
            boolean pays = totalVis(cu) < cb;   // some of the five (Spotlight, Reflection) pay nothing on a bare iron wand pulse
            Spell wandSpell = Spells.spellOf(five(pair[1]));
            expect(problems, !preCanceled(ctl, five(pair[1]), wandSpell), what + ": the control Pre (no V) was cancelled");
            ServerPlayer p = player(helper, "dc" + n++, false);
            wear(p, five(pair[0]));
            BraceletApi.press(p);
            expect(problems, BraceletApi.vChannelling(p), what + ": V did not open its channel");
            expect(problems, preCanceled(p, five(pair[1]), wandSpell), what + ": the wand's Pre was not cancelled");
            ItemStack use = hold(p, five(pair[1]));
            int before = totalVis(use);
            pulse(p);
            expect(problems, totalVis(use) == before, what + ": the refused pulse spent " + (before - totalVis(use)));
            expect(problems, !pays || !p.isUsingItem(), what + ": the wand stayed in use");
            expect(problems, BraceletApi.vChannelling(p), what + ": V's running channel was cut");
        }
        TestSupport.done(helper, problems);
    }

    /** The wand holds one of the five open (no graft research): V's start of another is refused: nothing paid, no hold. */
    @GameTest(batch = BATCH, template = "empty")
    public static void wand_open_refuses_v(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (String[] pair : pairs()) {
            String what = "wand " + pair[0] + " / V " + pair[1];
            ServerPlayer p = player(helper, "dcr" + n++, false);
            ItemStack worn = wear(p, five(pair[1]));
            hold(p, five(pair[0]));
            int before = totalVis(worn);
            BraceletApi.press(p);
            expect(problems, !BraceletApi.vChannelling(p), what + ": V opened a channel");
            expect(problems, totalVis(worn) == before, what + ": the refusal spent " + (before - totalVis(worn)));
            expect(problems, p.isUsingItem(), what + ": the wand's running channel was cut");
        }
        TestSupport.done(helper, problems);
    }

    /** A channel outside the five never meets a refusal, in either order. */
    @GameTest(batch = BATCH, template = "empty")
    public static void other_channels_allowed(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // V holds a five, the wand channels cooling
        ServerPlayer a = player(helper, "dco1", false);
        wear(a, five("spotlight"));
        BraceletApi.press(a);
        ItemStack use = hold(a, FocusPresets.COOLING.stack());
        int before = totalVis(use);
        pulse(a);
        expect(problems, totalVis(use) < before && a.isUsingItem(), "cooling beside V's Spotlight was refused");
        // the wand channels a five, V holds cooling
        ServerPlayer b = player(helper, "dco2", false);
        ItemStack worn = wear(b, FocusPresets.COOLING.stack());
        hold(b, five("spotlight"));
        BraceletApi.press(b);
        expect(problems, BraceletApi.vChannelling(b), "V's cooling beside the wand's Spotlight was refused");
        // V holds cooling, the wand channels a five
        ServerPlayer c = player(helper, "dco3", false);
        wear(c, FocusPresets.COOLING.stack());
        BraceletApi.press(c);
        expect(problems, !preCanceled(c, five("spotlight"), Spells.spellOf(five("spotlight"))), "Spotlight beside V's cooling was refused");
        TestSupport.done(helper, problems);
    }

    /** With the dual casting research, V during a wand channel of the five is a graft, not a second channel. */
    @GameTest(batch = BATCH, template = "empty")
    public static void graft_not_refused(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "dcg", true);
        ItemStack worn = wear(p, five("ethereal_manipulator"));
        ItemStack use = hold(p, aimedReflection());
        List<String> seen = new ArrayList<>();
        java.util.function.Consumer<dev.movingcastle.thaumicbases.api.bracelet.DualGraftEvent> listener =
                e -> seen.add(e.phase() + " " + (e.refusal() == null ? "" : e.refusal().getString()));
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            BraceletApi.press(p);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        expect(problems, DualGraftCast.channelling(p) || DualGraftCast.marked(p), "the graft did not form: " + seen);
        expect(problems, p.isUsingItem(), "the wand's channel stopped");
        TestSupport.done(helper, problems);
    }

    /** Warp Extraction's throw ends only its own source. */
    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 200)
    public static void warp_throw_ends_own_source(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // from the wand: V's cooling channel runs on
        ServerPlayer a = player(helper, "dcw1", false);
        wear(a, FocusPresets.COOLING.stack());
        BraceletApi.press(a);
        hold(a, five("warp_extraction"));
        a.setShiftKeyDown(true);
        pulse(a);
        expect(problems, !a.isUsingItem(), "the wand's throw did not stop the wand");
        expect(problems, BraceletApi.vChannelling(a), "the wand's throw cut V's other channel");
        a.setShiftKeyDown(false);
        // from V: the wand's cooling channel runs on
        ServerPlayer b = player(helper, "dcw2", false);
        wear(b, five("warp_extraction"));
        BraceletApi.press(b);
        hold(b, FocusPresets.COOLING.stack());
        b.setShiftKeyDown(true);
        int[] ticks = {0};
        helper.onEachTick(() -> {
            if (ticks[0]++ < 40 && BraceletApi.vChannelling(b)) {
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(b));
            }
        });
        helper.runAfterDelay(45, () -> {
            b.setShiftKeyDown(false);
            expect(problems, !BraceletApi.vChannelling(b), "V's throw did not end V's channel (no pulse in 40 ticks?)");
            expect(problems, b.isUsingItem(), "V's throw cut the wand's other channel");
            TestSupport.done(helper, problems);
        });
    }
}
