package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.api.warp.ItemWarp;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.spell.casting.SpellCasting;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandParts;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttachments;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTDataMaps;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletCastGate;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletChannelEndedEvent;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletKind;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletStance;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import dev.movingcastle.thaumicbases.bracelet.TBBracelets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;

/**
 * Thaumic Bases B2: the thirteen casting bracelets and the bracelet API (parts, the elemental recharge, the keyed cast at bracelet
 * prices, a stance and a gate registered here, the channel-ended event, recipes and research). Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB2Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";
    private static final List<String> KINDS = List.of("iron", "gold", "greatwood", "thaumium", "silverwood", "reed", "bone", "obsidian",
            "blaze", "ice", "quartz", "void", "primal");
    /** capacity, cap, rim-less facts of the spec table (vis, cap id). */
    private static final Map<String, Object[]> TABLE = new LinkedHashMap<>();

    static {
        TABLE.put("iron", new Object[]{10, "iron", false, 0});
        TABLE.put("gold", new Object[]{15, "gold", false, 0});
        TABLE.put("greatwood", new Object[]{17, "gold", false, 0});
        TABLE.put("thaumium", new Object[]{20, "thaumicbases:thauminite", false, 1}); // B3: 1.3 thauminite cap
        TABLE.put("silverwood", new Object[]{23, "thaumium", false, 0});
        TABLE.put("reed", new Object[]{23, "thaumium", false, 1});
        TABLE.put("bone", new Object[]{25, "thaumium", false, 1});
        TABLE.put("obsidian", new Object[]{25, "thaumium", false, 1});
        TABLE.put("blaze", new Object[]{25, "thaumium", true, 1});
        TABLE.put("ice", new Object[]{25, "thaumium", false, 1});
        TABLE.put("quartz", new Object[]{25, "thaumium", false, 1});
        TABLE.put("void", new Object[]{27, "thaumium", false, 1});
        TABLE.put("primal", new Object[]{30, "void", false, 1});
    }

    private BasesB2Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static ItemStack item(String kind) {
        return new ItemStack(BuiltInRegistries.ITEM.get(id(kind + "_bracelet")));
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = TestSupport.player(helper, "basesb2");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        player.setData(dev.movingcastle.thaumicbases.registry.TBAttachments.BRACELET_COOLDOWN, 0L);
        TestSupport.grantResearch(player);
        TestSupport.grantAspects(player, 100);
        return player;
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    private static int cooldown(ServerPlayer player) {
        return (int) Math.max(0L, player.getData(TTAttachments.CASTER_COOLDOWN) - player.level().getGameTime());
    }

    private static void wear(ServerPlayer player, ItemStack bracelet) {
        CuriosApi.getCuriosInventory(player).flatMap(inv -> inv.getStacksHandler("bracelet"))
                .orElseThrow(() -> new GameTestAssertException("players have no Curios bracelet slot"))
                .getStacks().setStackInSlot(0, bracelet);
    }

    private static SpellNode node(String part, SpellNode... children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(TT, part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of(children));
    }

    /** A host-only focus on the biggest tier: origin -> projectile -> fire. */
    private static ItemStack focus(CastStyle style) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(style, new SpellNode(Spell.ORIGIN, Optional.empty(), java.util.Map.of(),
                List.of(node("projectile", node("fire"))))));
        return focus;
    }

    private static ItemStack bracelet(String kind, ItemStack focus) {
        ItemStack stack = item(kind);
        WandVisHelper.fill(stack);
        ((CastingBracelet) stack.getItem()).socketFocus(stack, focus);
        return stack;
    }

    /** A plain Thaumaturge wand with the bracelet's own cap and rod: the baseline a bracelet is measured against. */
    private static ItemStack matchingWand(ItemStack bracelet, ItemStack focus) {
        WandParts parts = WandVisHelper.getParts(bracelet);
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), parts.cap(), parts.rod(), false);
        WandVisHelper.fill(wand);
        ((ItemWand) wand.getItem()).socketFocus(wand, focus);
        return wand;
    }

    /** One instant cast from a plain wand: {cost in centivis, cooldown ticks}. */
    private static int[] wandCast(GameTestHelper helper, ItemStack wand, ItemStack focus) {
        ServerPlayer player = player(helper);
        int before = totalVis(wand);
        SpellCasting.use(player.level(), player, InteractionHand.MAIN_HAND, wand, focus);
        return new int[]{before - totalVis(wand), cooldown(player)};
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    // ---------------------------------------------------------------- the thirteen kinds

    /** Capacity, cap, rod recharge and glow of every kind; the rod is a wand rod (workbench slot), the item is a bracelet. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_parts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        expect(problems, BraceletApi.kinds().stream().filter(k -> k.id().getNamespace().equals(NS)).count() == 14,
                "expected 14 registered Bases kinds (13 from 1.3 + brass, B4), got " + BraceletApi.kinds().size());
        for (String name : KINDS) {
            Object[] row = TABLE.get(name);
            ItemStack stack = item(name);
            if (!(stack.getItem() instanceof CastingBracelet bracelet)) {
                problems.add(name + ": the item is " + stack);
                continue;
            }
            BraceletKind kind = bracelet.kind();
            expect(problems, BraceletApi.kindOf(stack) == kind && BraceletApi.isBracelet(stack), name + ": kindOf / isBracelet");
            expect(problems, kind.id().equals(id(name)) && kind.itemPath().equals(name + "_bracelet"), name + ": id " + kind.id());
            WandParts parts = WandVisHelper.getParts(stack);
            ResourceLocation cap = TTWandParts.caps().getKey(parts.cap());
            expect(problems, (((String) row[1]).contains(":") ? ResourceLocation.parse((String) row[1]) : ResourceLocation.fromNamespaceAndPath(TT, (String) row[1])).equals(cap), name + ": cap " + cap + ", expected " + row[1]);
            expect(problems, WandVisHelper.getMaxVis(stack) == (int) row[0] * 100,
                    name + ": holds " + WandVisHelper.getMaxVis(stack) / 100 + " vis, expected " + row[0]);
            expect(problems, !parts.rod().staff(), name + ": the rod is a staff, so the Arcane Workbench's wand slot refuses it");
            expect(problems, parts.rod().glow() == (boolean) row[2] && kind.glow() == (boolean) row[2], name + ": glow " + parts.rod().glow());
            expect(problems, (parts.rod().onUpdate() != null) == ((int) row[3] == 1), name + ": recharge " + parts.rod().onUpdate());
            ResourceLocation rodId = TTWandParts.rods().getKey(parts.rod());
            expect(problems, id("bracelet_" + name).equals(rodId), name + ": rod id " + rodId);
        }
        TestSupport.done(helper, problems);
    }

    /** 1.3's rods: a worn elemental bracelet restores its own primal (tick 60), the all-primal ones one depleted primal (tick 20). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_recharge(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Map<String, ResourceKey<IAspect>> elemental = Map.of("reed", TTAspects.AER, "bone", TTAspects.PERDITIO, "obsidian", TTAspects.TERRA,
                "blaze", TTAspects.IGNIS, "ice", TTAspects.AQUA, "quartz", TTAspects.ORDO);
        for (String name : KINDS) {
            ServerPlayer player = player(helper);
            ItemStack stack = item(name);
            wear(player, stack);
            player.tickCount = 60;
            SlotContext slot = new SlotContext("bracelet", player, 0, false, true);
            ((CastingBracelet) stack.getItem()).curioTick(slot, stack);
            int total = totalVis(stack);
            if (elemental.containsKey(name)) {
                expect(problems, WandVisHelper.getVis(stack, elemental.get(name)) > 0 && total == WandVisHelper.getVis(stack, elemental.get(name)),
                        name + ": restored " + total + " centivis, own primal " + WandVisHelper.getVis(stack, elemental.get(name)));
            } else if ((int) TABLE.get(name)[3] == 1) {
                expect(problems, total > 0, name + ": restored nothing at tick 60");
                int depleted = 0;
                for (ResourceKey<IAspect> p : TTAspects.PRIMALS) {
                    depleted += WandVisHelper.getVis(stack, p) > 0 ? 1 : 0;
                }
                expect(problems, depleted == 1, name + ": restored " + depleted + " primals in one tick");
            } else {
                expect(problems, total == 0, name + ": has no recharge but gained " + total);
            }
            BraceletApi.cancel(player);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the keyed cast

    /** The cast key (press) from a worn Bases bracelet: two thirds of a wand's vis, half its cooldown. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_casting(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack focus = focus(CastStyle.INSTANT);
        int[] wand = wandCast(helper, matchingWand(bracelet("void", focus), focus), focus);
        if (wand[0] <= 0 || wand[1] <= 0) {
            problems.add("baseline wand cast spent " + wand[0] + " centivis with cooldown " + wand[1] + ": nothing to compare");
        } else {
            for (String where : List.of("curio", "offhand", "mainhand", "rightclick")) {
                ServerPlayer player = player(helper);
                ItemStack bracelet = bracelet("void", focus);
                switch (where) {
                    case "curio" -> wear(player, bracelet);
                    case "offhand" -> player.setItemInHand(InteractionHand.OFF_HAND, bracelet);
                    default -> player.setItemInHand(InteractionHand.MAIN_HAND, bracelet);
                }
                int before = totalVis(bracelet);
                if (where.equals("rightclick")) {
                    bracelet.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
                } else {
                    BraceletApi.press(player);
                }
                int spent = before - totalVis(bracelet);
                // U-3: the cast key has its own cooldown; right-click stays on the host's
                int cd = where.equals("rightclick") ? cooldown(player) : BraceletApi.cooldown(player);
                if (where.equals("mainhand")) {
                    expect(problems, spent == 0 && cd == 0, "the cast key fired a main-hand bracelet (spent " + spent + ", cooldown " + cd + ")");
                    continue;
                }
                int expected = Math.round(wand[0] * 2.0F / 3.0F);
                expect(problems, Math.abs(spent - expected) <= TTAspects.PRIMALS.size(),
                        where + ": spent " + spent + " centivis, expected about " + expected + " (wand " + wand[0] + ")");
                expect(problems, cd == Math.max(1, wand[1] / 2), where + ": cooldown " + cd + ", expected " + Math.max(1, wand[1] / 2) + " (wand " + wand[1] + ")");
                if (!where.equals("rightclick")) {
                    expect(problems, BraceletApi.worn(player) == bracelet, where + ": BraceletApi.worn does not find it");
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the hooks: a stance and a gate

    private static final String STANCE_TAG = "bases_test_stance";
    private static final String REFUSE_TAG = "bases_test_refuse";
    private static final String GATE_TAG = "bases_test_gate";
    private static final AtomicInteger STANCE_RUNS = new AtomicInteger();
    private static final AtomicInteger GATE_ASKS = new AtomicInteger();
    private static final List<Boolean> GATE_STANCE_ARG = new ArrayList<>();
    private static boolean hooked;

    /** Registered once, and only ever applying to a tagged test player, so no other test sees them. */
    private static synchronized void hook() {
        if (hooked) {
            return;
        }
        hooked = true;
        BraceletApi.addStance(new BraceletStance() {
            @Override
            public boolean applies(LivingEntity entity) {
                return entity.getTags().contains(STANCE_TAG);
            }

            @Override
            public boolean allow(ServerPlayer player, ItemStack focus) {
                return !player.getTags().contains(REFUSE_TAG);
            }

            @Override
            public void run(ServerPlayer player, Runnable cast) {
                STANCE_RUNS.incrementAndGet();
                cast.run();
            }
        });
        BraceletApi.addCastGate((ServerPlayer player, ItemStack bracelet, ItemStack focus, boolean stance) -> {
            if (!player.getTags().contains(GATE_TAG)) {
                return true;
            }
            GATE_ASKS.incrementAndGet();
            GATE_STANCE_ARG.add(stance);
            return false;
        });
    }

    /**
     * A stance: the main-hand bracelet casts from the cast key on plain wand terms (no discount, no halved cooldown), its
     * right-click passes, the stance's run wraps the cast, and a refusal spends nothing. A gate: asked on the press, a false answer
     * spends nothing and starts no cooldown.
     */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_stance_gate(GameTestHelper helper) {
        hook();
        List<String> problems = new ArrayList<>();
        ItemStack focus = focus(CastStyle.INSTANT);
        int[] wand = wandCast(helper, matchingWand(bracelet("void", focus), focus), focus);
        expect(problems, wand[0] > 0 && wand[1] > 0, "baseline wand cast spent " + wand[0] + " with cooldown " + wand[1]);

        // plain main-hand terms
        ServerPlayer player = player(helper);
        player.addTag(STANCE_TAG);
        ItemStack main = bracelet("void", focus);
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        expect(problems, BraceletApi.inStance(player), "inStance is false for a tagged player holding a bracelet");
        expect(problems, BraceletApi.caster(player) == main, "caster is not the main-hand bracelet in the stance");
        InteractionResultHolder<ItemStack> click = main.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
        expect(problems, click.getResult() == net.minecraft.world.InteractionResult.PASS, "the main-hand right-click does not pass in the stance: " + click.getResult());
        int runs = STANCE_RUNS.get();
        int before = totalVis(main);
        BraceletApi.press(player);
        int spent = before - totalVis(main);
        expect(problems, STANCE_RUNS.get() == runs + 1, "the stance's run did not wrap the cast");
        expect(problems, spent == wand[0], "stance cast spent " + spent + ", a wand spends " + wand[0] + " (no discount)");
        expect(problems, BraceletApi.cooldown(player) == wand[1], "stance cooldown " + BraceletApi.cooldown(player) + ", a wand's is " + wand[1] + " (not halved)");

        // refused by the stance: nothing is spent
        ServerPlayer refused = player(helper);
        refused.addTag(STANCE_TAG);
        refused.addTag(REFUSE_TAG);
        ItemStack mainRefused = bracelet("void", focus);
        refused.setItemInHand(InteractionHand.MAIN_HAND, mainRefused);
        int beforeRefused = totalVis(mainRefused);
        BraceletApi.press(refused);
        expect(problems, totalVis(mainRefused) == beforeRefused && BraceletApi.cooldown(refused) == 0,
                "a refused stance cast spent " + (beforeRefused - totalVis(mainRefused)) + " with cooldown " + BraceletApi.cooldown(refused));

        // a gate
        ServerPlayer gated = player(helper);
        gated.addTag(GATE_TAG);
        ItemStack worn = bracelet("void", focus);
        wear(gated, worn);
        int asks = GATE_ASKS.get();
        int beforeGated = totalVis(worn);
        BraceletApi.press(gated);
        expect(problems, GATE_ASKS.get() == asks + 1 && GATE_STANCE_ARG.get(GATE_STANCE_ARG.size() - 1) == Boolean.FALSE,
                "the gate was not asked once with stance=false");
        expect(problems, totalVis(worn) == beforeGated && BraceletApi.cooldown(gated) == 0,
                "a gated cast spent " + (beforeGated - totalVis(worn)) + " with cooldown " + BraceletApi.cooldown(gated));
        gated.removeTag(GATE_TAG);
        BraceletApi.press(gated);
        expect(problems, totalVis(worn) < beforeGated, "the cast did not go through once the gate let it");
        TestSupport.done(helper, problems);
    }

    /** A held (charged) cast let go on the cast key posts the channel-ended event with the spell and the ticks held. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_channel_ended(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack focus = focus(CastStyle.CHARGED);
        ServerPlayer player = player(helper);
        ItemStack bracelet = bracelet("void", focus);
        wear(player, bracelet);
        List<BraceletChannelEndedEvent> seen = new ArrayList<>();
        Consumer<BraceletChannelEndedEvent> listener = e -> {
            seen.add(e);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            BraceletApi.press(player);
            BraceletApi.release(player);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        expect(problems, seen.size() == 1, "expected one channel-ended event, got " + seen.size());
        if (seen.size() == 1) {
            BraceletChannelEndedEvent e = seen.get(0);
            expect(problems, e.player() == player && e.spell().equals(Spells.spellOf(focus)) && e.ticksUsed() >= 0,
                    "the event carries " + e.player() + ", " + e.spell() + ", " + e.ticksUsed());
        }
        // a release without a press posts nothing
        seen.clear();
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            BraceletApi.release(player);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        expect(problems, seen.isEmpty(), "a release without a press posted an event");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- recipes and research

    /** All 13 recipes exist, are gated on their own entry (stage 1), and the entries exist. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        for (String name : KINDS) {
            String dir = List.of("iron", "gold", "greatwood", "thaumium").contains(name) ? "arcane_workbench/" : "infusion/";
            var holder = level.getRecipeManager().byKey(id(dir + name + "_bracelet")).orElse(null);
            if (holder == null) {
                problems.add("recipe " + dir + name + "_bracelet is missing");
                continue;
            }
            if (!(holder.value() instanceof ResearchGated gated) || gated.researchGate().isEmpty()) {
                problems.add(name + ": recipe is not research gated");
                continue;
            }
            ResearchGate gate = gated.researchGate().get();
            expect(problems, gate.entry().equals(id(name + "_bracelet")) && gate.stage().orElse(-1) == 1, name + ": gated on " + gate);
            expect(problems, entries.containsKey(id(name + "_bracelet")), name + ": entry missing");
        }
        // two infusions match their ingredients and make their results
        ItemStack capTh = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:wand_cap_thaumium")));
        ItemStack crystal = new ItemStack(TTItems.ESSENTIA_CRYSTAL.get());
        crystal.set(TTDataComponents.CRYSTAL_ASPECT.get(), new AspectInstance(level.registryAccess()
                .registryOrThrow(IAspect.REGISTRY_KEY).getHolderOrThrow(TTAspects.AER), 1));
        ItemStack reedRod = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:wand_rod_reed")));
        infusionCase(level, problems, "reed", reedRod, List.of(capTh.copy(), crystal.copy(), capTh.copy(), crystal.copy()));
        ItemStack charm = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:primal_charm")));
        ItemStack voidCap = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:wand_cap_void")));
        infusionCase(level, problems, "primal", charm, List.of(voidCap.copy(), item("reed"), item("bone"), item("obsidian"), voidCap.copy(),
                item("blaze"), item("ice"), item("quartz")));
        TestSupport.done(helper, problems);
    }

    private static void infusionCase(ServerLevel level, List<String> problems, String kind, ItemStack catalyst, List<ItemStack> components) {
        var holder = level.getRecipeManager().byKey(id("infusion/" + kind + "_bracelet")).orElse(null);
        if (holder == null || !(holder.value() instanceof InfusionJobRecipe recipe)) {
            problems.add(kind + " infusion is missing");
            return;
        }
        InfusionInput input = new InfusionInput(catalyst, new ArrayList<>(components));
        expect(problems, recipe.matches(input, level), kind + " infusion does not match its ingredients");
        ItemStack out = recipe.jobResult(input, net.minecraft.util.RandomSource.create(0L), level.registryAccess());
        expect(problems, out.getItem() == BuiltInRegistries.ITEM.get(id(kind + "_bracelet")), kind + " infusion makes " + out);
    }

    /** The 13 entries on the original's cells: tab, complexity, hidden parents of the host copies, metas, the void research warp. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {
                {"iron", -5, 0, 1, 0, "round"}, {"gold", -8, -1, 1, 0, null}, {"greatwood", -11, -1, 1, 0, null},
                {"thaumium", -11, 2, 1, 0, null}, {"silverwood", -13, -3, 1, 0, null}, {"void", -13, 0, 3, 2, null},
                {"reed", -17, -6, 2, 0, null}, {"blaze", -15, -5, 2, 0, null}, {"obsidian", -17, -4, 2, 0, null},
                {"ice", -16, -2, 2, 0, null}, {"quartz", -18, -1, 2, 0, null}, {"bone", -16, 0, 2, 0, null},
                {"primal", -19, -4, 3, 0, "spiky"}};
        Map<String, String> hostParent = Map.of("gold", "cap_gold", "greatwood", "rod_greatwood", "silverwood", "rod_silverwood",
                "reed", "rod_reed", "blaze", "rod_blaze", "obsidian", "rod_obsidian", "ice", "rod_ice", "quartz", "rod_quartz",
                "bone", "rod_bone", "primal", "staff_primal");
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name + "_bracelet"));
            if (e == null) {
                problems.add("entry " + name + "_bracelet is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.complexity() == (int) row[3], name + " complexity " + e.complexity());
            expect(problems, e.stages().get(0).warp() == (int) row[4], name + " research warp " + e.stages().get(0).warp());
            expect(problems, e.hasMeta(ResearchEntryMeta.HIDDEN) == !(name.equals("iron") || name.equals("gold")), name + " hidden " + e.hasMeta(ResearchEntryMeta.HIDDEN));
            if (row[5] != null) {
                expect(problems, e.hasMeta(ResearchEntryMeta.valueOf(((String) row[5]).toUpperCase())), name + " lacks meta " + row[5]);
            }
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            if (hostParent.containsKey(name)) {
                String host = hostParent.get(name);
                boolean found = e.parents().stream().anyMatch(p -> p.id().toString().equals("thaumaturge:" + host) && p.inherit());
                expect(problems, found, name + " parents " + e.parents() + " lack the hidden host parent " + host);
            }
        }
        // the primal bracelet carries item warp 3, the others none
        for (String name : KINDS) {
            ItemWarp w = item(name).getItem().builtInRegistryHolder().getData(TTDataMaps.ITEM_WARP);
            int want = name.equals("primal") ? 3 : 0;
            expect(problems, (w == null ? 0 : w.amount()) == want, name + " item warp " + (w == null ? 0 : w.amount()));
        }
        TestSupport.done(helper, problems);
    }

    /** The Curios tag and the Gadomancy attunement tag list all 13, and the bracelet slot exists for players. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_bracelet_tags(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String name : KINDS) {
            ItemStack stack = item(name);
            expect(problems, stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                    ResourceLocation.fromNamespaceAndPath("curios", "bracelet"))), name + " is not in the curios:bracelet tag");
            expect(problems, stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                    ResourceLocation.fromNamespaceAndPath("gadomancy", "no_core_attunement"))), name + " is not in gadomancy:no_core_attunement");
        }
        ServerPlayer player = player(helper);
        wear(player, item("iron"));
        expect(problems, BraceletApi.curio(player).getItem() == item("iron").getItem(), "a worn iron bracelet is not found by BraceletApi.curio");
        TestSupport.done(helper, problems);
    }

    @SuppressWarnings("unused")
    private static Class<?> keep() {
        return TBBracelets.class;
    }
}
