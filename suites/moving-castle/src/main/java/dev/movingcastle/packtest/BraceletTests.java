package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.cast.SpellTarget;
import com.leclowndu93150.thaumaturge.api.spell.event.SpellCastEvent;
import com.leclowndu93150.thaumaturge.api.spell.event.SpellEffectEvent;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.entity.EntityTaintacle;
import com.leclowndu93150.thaumaturge.content.spell.engine.SpellEngine;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import dev.movingcastle.thaumicconcilium.TCConfig;
import dev.movingcastle.thaumicconcilium.spell.DrumCastable;
import dev.movingcastle.thaumicconcilium.spell.DrumStance;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.casters.CasterManager;
import com.leclowndu93150.thaumaturge.content.spell.casting.SpellCasting;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandParts;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttachments;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.logging.LogUtils;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletChannelEndedEvent;
import dev.movingcastle.thaumicconcilium.spell.ChannelEvents;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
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
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameType;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Behaviour tests for the casting bracelets and the Botania wand parts, run through the mods' own code with a mock
 * survival player: what can be checked without a screen. Rendering, the arm pose and particles are left to the render
 * harness and the user.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BraceletTests {
    private static final Logger LOG = LogUtils.getLogger();

    private BraceletTests() {
    }

    private static int players;

    /**
     * A survival player in the test's level. NeoForge's FakePlayer, not GameTest's mock player: the mock one "logs in",
     * and pack mods (Sable, KubeJS) then send it payloads its fake connection refuses, failing the test.
     */
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(("packtest" + players).getBytes()), "packtest" + players++));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        BraceletApi.setCooldown(player, 0);
        // Spells refuse to cast for parts and aspects the caster hasn't researched.
        com.leclowndu93150.thaumaturge.content.research.ResearchGrants.grantAll(player);
        com.leclowndu93150.thaumaturge.content.research.pool.AspectPools.grantAllForCommand(player, 100);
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
        return BraceletApi.cooldown(player);   // V's own cooldown (U-3)
    }

    /** The host's cooldown (right-click on a held caster, a wand cast). */
    private static int hostCooldown(ServerPlayer player) {
        return (int) Math.max(0L, player.getData(TTAttachments.CASTER_COOLDOWN) - player.level().getGameTime());
    }

    private static void wear(ServerPlayer player, ItemStack bracelet) {
        CuriosApi.getCuriosInventory(player).flatMap(inv -> inv.getStacksHandler("bracelet"))
                .orElseThrow(() -> new GameTestAssertException("players have no Curios bracelet slot"))
                .getStacks().setStackInSlot(0, bracelet);
    }

    /** The item of a bracelet kind id ({@code thaumicbases:void}, {@code thaumicconcilium:terrasteel}): {@code <ns>:<path>_bracelet}. */
    private static ResourceLocation braceletId(String kind) {
        ResourceLocation id = ResourceLocation.parse(kind);
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_bracelet");
    }

    private static boolean exists(String kind) {
        return BuiltInRegistries.ITEM.containsKey(braceletId(kind));
    }

    private static ItemStack bracelet(String kind, ItemStack focus) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(braceletId(kind)));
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

    /** Casts one instant spell from a wand: {cost in centivis, cooldown ticks}. */
    private static int[] wandCast(GameTestHelper helper, ItemStack wand, ItemStack focus) {
        ServerPlayer player = player(helper);
        int before = totalVis(wand);
        SpellCasting.use(player.level(), player, InteractionHand.MAIN_HAND, wand, focus);
        return new int[]{before - totalVis(wand), hostCooldown(player)};
    }

    private static void finish(GameTestHelper helper, String what, int tested, List<String> problems) {
        problems.forEach(p -> LOG.error("Pack test: {}", p));
        LOG.info("Pack test: {} {} tested, {} problems", tested, what, problems.size());
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(problems.size() + " " + what + " problems (see log)");
        }
    }

    /**
     * Concilium's seven bracelets (Bases' own six... thirteen are BasesB2Tests') carry their kind's cap and rod, hold their
     * capacity, are wand rods (workbench slot), recharge as before (rod tick present, none for none), glow, and the terrasteel
     * one volleys; the Botania ones exist only with Botania, the blood one only with Neo Vitae.
     */
    @GameTest(batch = "bracelet_", template = "empty")
    public static void bracelet_parts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int tested = 0;
        // kind: capacity, cap, glow, volley (every one of the seven has a rod recharge)
        Object[][] table = {
                {"livingwood", 30, "forbiddenmagic:manasteel", false, false}, {"dreamwood", 50, "forbiddenmagic:elementium", false, false},
                {"terrasteel", 50, "forbiddenmagic:terrasteel", false, true}, {"infernal", 35, "thaumaturge:thaumium", true, false},
                {"tainted", 35, "thaumaturge:thaumium", false, false}, {"eldritch", 90, "thaumaturge:void", true, false},
                {"blood", 50, "forbiddenmagic:alchemical", false, false}};
        boolean botania = ModList.get().isLoaded("botania");
        boolean neoVitae = ModList.get().isLoaded("neovitae");
        for (Object[] row : table) {
            String name = (String) row[0];
            String kindId = TC + ":" + name;
            boolean shouldExist = switch (name) {
                case "livingwood", "dreamwood", "terrasteel" -> botania;
                case "blood" -> neoVitae;
                default -> true;
            };
            if (exists(kindId) != shouldExist) {
                problems.add(name + (shouldExist ? ": missing" : ": registered although its mod is absent"));
            }
            if (!exists(kindId)) {
                continue;
            }
            tested++;
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(braceletId(kindId)));
            if (!(stack.getItem() instanceof CastingBracelet bracelet) || BraceletApi.kindOf(stack) != bracelet.kind()) {
                problems.add(name + ": not a Bases casting bracelet: " + stack);
                continue;
            }
            WandParts parts = WandVisHelper.getParts(stack);
            ResourceLocation cap = TTWandParts.caps().getKey(parts.cap());
            if (!ResourceLocation.parse((String) row[2]).equals(cap)) {
                problems.add(name + ": cap " + cap + ", expected " + row[2]);
            }
            if (WandVisHelper.getMaxVis(stack) != (int) row[1] * 100) {
                problems.add(name + ": holds " + WandVisHelper.getMaxVis(stack) / 100 + " vis, expected " + row[1]);
            }
            if (parts.rod().staff()) {
                problems.add(name + ": rod is a staff, so the Arcane Workbench's wand slot refuses it");
            }
            if (parts.rod().onUpdate() == null) {
                problems.add(name + ": the rod has no recharge");
            }
            if (parts.rod().glow() != (boolean) row[3] || bracelet.kind().glow() != (boolean) row[3]) {
                problems.add(name + ": glow " + parts.rod().glow() + ", expected " + row[3]);
            }
            if (bracelet.kind().volley() != (boolean) row[4]) {
                problems.add(name + ": volley " + bracelet.kind().volley() + ", expected " + row[4]);
            }
            ResourceLocation rodId = TTWandParts.rods().getKey(parts.rod());
            if (!ResourceLocation.fromNamespaceAndPath(TC, "bracelet_" + name).equals(rodId)) {
                problems.add(name + ": rod id " + rodId);
            }
        }
        // The three moved kinds are gone from Concilium (they are Bases' now).
        for (String moved : List.of("iron", "thaumium", "void")) {
            if (BuiltInRegistries.ITEM.containsKey(braceletId(TC + ":" + moved))) {
                problems.add(moved + ": thaumicconcilium still registers its old bracelet");
            }
        }
        finish(helper, "bracelets", tested, problems);
    }

    /**
     * Worn and in the shield slot (cast key), and held in the main hand (right-click, as a wand), a bracelet casts for two
     * thirds of the vis a wand with the same parts spends and cools down in half the time. The cast key ignores a
     * main-hand bracelet, and a worn bracelet behind a shield casts only shield foci.
     */
    @GameTest(batch = "bracelet_", template = "empty")
    public static void bracelet_casting(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack focus = FocusPresets.SIGNAL.stack();
        ItemStack probe = bracelet("thaumicbases:void", focus);
        int[] wand = wandCast(helper, matchingWand(probe, focus), focus);
        if (wand[0] <= 0 || wand[1] <= 0) {
            problems.add("baseline wand cast spent " + wand[0] + " centivis with cooldown " + wand[1] + ": nothing to compare");
        } else {
            for (String where : List.of("curio", "offhand", "mainhand", "rightclick", "curio_shield")) {
                ServerPlayer player = player(helper);
                ItemStack bracelet = bracelet("thaumicbases:void", focus);
                switch (where) {
                    case "curio" -> wear(player, bracelet);
                    case "curio_shield" -> {
                        // The guard stance refuses aimed spells (an effect straight off the origin, like Signal, now passes).
                        ((CastingBracelet) bracelet.getItem()).socketFocus(bracelet,
                                focusOf(CastStyle.INSTANT, node(TT, "projectile", node(TC, "signal"))));
                        wear(player, bracelet);
                        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(net.minecraft.world.item.Items.SHIELD));
                    }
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
                int cd = where.equals("rightclick") ? hostCooldown(player) : cooldown(player);
                if (where.equals("curio_shield")) {
                    if (spent != 0 || cd != 0) {
                        problems.add("a worn bracelet cast a non-shield focus past a shield (spent " + spent + ", cooldown " + cd + ")");
                    }
                    continue;
                }
                if (where.equals("mainhand")) {
                    if (spent != 0 || cd != 0) {
                        problems.add("the cast key fired a main-hand bracelet (spent " + spent + ", cooldown " + cd + ")");
                    }
                    continue;
                }
                int expected = Math.round(wand[0] * 2.0F / 3.0F);
                if (Math.abs(spent - expected) > TTAspects.PRIMALS.size()) {
                    problems.add(where + ": spent " + spent + " centivis, expected about " + expected + " (wand " + wand[0] + ")");
                }
                if (cd != Math.max(1, wand[1] / 2)) {
                    problems.add(where + ": cooldown " + cd + ", expected " + Math.max(1, wand[1] / 2) + " (wand " + wand[1] + ")");
                }
                if (!where.equals("rightclick") && BraceletApi.worn(player) != bracelet) {
                    problems.add(where + ": BraceletCasting.worn doesn't find it");
                }
            }
        }
        finish(helper, "bracelet casts", 5, problems);
    }

    private static ItemStack drum() {
        return new ItemStack(TCItems.THAUMATURGE_DRUM.get());
    }

    // ------------------------------------------------------------------------------ drum stance (rules A to C)

    private static final String TC = "thaumicconcilium";
    private static final String TT = "thaumaturge";

    private static SpellNode node(String ns, String part, SpellNode... children) {
        return node(ns, part, Map.of(), children);
    }

    private static SpellNode node(String ns, String part, Map<String, Integer> settings, SpellNode... children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(settings), List.of(children));
    }

    /** A focus holding {@code origin -> children}, on the biggest tier so only the spell's shape matters. */
    private static ItemStack focusOf(CastStyle style, SpellNode... children) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(style, new SpellNode(Spell.ORIGIN, Optional.empty(), Map.of(), List.of(children))));
        return focus;
    }

    /** What one drum-stance press did. */
    private record Stance(int spent, int cooldown, float preCost, List<Integer> hits, boolean unaimed, boolean played) {
    }

    private static final double[] PIGS = {2.75, 3.25, 4.25, 4.75, 5.75};

    /**
     * One press in the drum stance (VOID bracelet in the main hand, drum in the off hand, {@code playing} = the drum in
     * use) with a pig at each of {@link #PIGS} blocks from the caster. Every effect that would land on a pig is
     * recorded (and cancelled) through Thaumaturge's own SpellEffectEvent, and the vis price as Thaumaturge's cast
     * saw it (SpellCastEvent.Pre, last).
     */
    private static Stance stancePress(GameTestHelper helper, ItemStack focus, boolean playing) {
        ServerPlayer player = player(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        ItemStack main = bracelet("thaumicbases:void", focus);
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        player.setItemInHand(InteractionHand.OFF_HAND, drum());
        if (playing) {
            player.startUsingItem(InteractionHand.OFF_HAND);
        }
        List<Pig> pigs = new ArrayList<>();
        for (int i = 0; i < PIGS.length; i++) {
            Pig pig = EntityType.PIG.create(helper.getLevel());
            double angle = i * 2.0 * Math.PI / PIGS.length;
            pig.moveTo(at.x + Math.cos(angle) * PIGS[i], at.y, at.z + Math.sin(angle) * PIGS[i], 0.0F, 0.0F);
            pig.setNoAi(true);
            helper.getLevel().addFreshEntity(pig);
            pigs.add(pig);
        }
        List<Integer> hits = new ArrayList<>();
        boolean[] flags = new boolean[2];
        float[] pre = new float[1];
        Consumer<SpellEffectEvent> onEffect = e -> {
            flags[0] |= DrumStance.unaimed();
            flags[1] |= DrumStance.played();
            if (e.target().entity().orElse(null) instanceof Pig pig && pigs.contains(pig)) {
                hits.add(pigs.indexOf(pig));
                e.setCanceled(true);
            }
        };
        Consumer<SpellCastEvent.Pre> onPre = e -> pre[0] = e.visCost();
        NeoForge.EVENT_BUS.addListener(onEffect);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, onPre);
        int before = totalVis(main);
        try {
            BraceletApi.press(player);
        } finally {
            NeoForge.EVENT_BUS.unregister(onEffect);
            NeoForge.EVENT_BUS.unregister(onPre);
            pigs.forEach(Pig::discard);
            player.stopUsingItem();
        }
        return new Stance(before - totalVis(main), cooldown(player), pre[0], hits, flags[0], flags[1]);
    }

    /** The plain wand's own cast of the same focus, through the same event: {vis spent, cooldown, price Pre saw}. */
    private static Object[] wandBaseline(GameTestHelper helper, ItemStack focus) {
        float[] pre = new float[1];
        Consumer<SpellCastEvent.Pre> onPre = e -> pre[0] = e.visCost();
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, onPre);
        try {
            int[] cast = wandCast(helper, matchingWand(bracelet("thaumicbases:void", focus), focus), focus);
            return new Object[]{cast[0], cast[1], pre[0]};
        } finally {
            NeoForge.EVENT_BUS.unregister(onPre);
        }
    }

    private static String describe(Stance s) {
        return "spent " + s.spent + ", cooldown " + s.cooldown + ", price " + s.preCost + ", hit pigs " + s.hits;
    }

    /**
     * Drum stance (bracelet in the main hand, drum in the off hand): rules A to C of 2026-11-21. Castable when the
     * root delivery acts on an area around the caster or on the caster (aura, self, cloud, an effect with no delivery
     * such as Thaumaturge's burst), whatever the effects; refused (no vis, no cooldown) for a projectile, ray or touch
     * root even with an area part later, and for an effect that reads the look. Held silent: plain wand cost and
     * cooldown, base radius. Drum in use: vis x drumVisCostMultiplier and area radius x drumRadiusMultiplier, measured
     * through Thaumaturge's own cast; the configs change both.
     */
    @GameTest(batch = "bracelet_", template = "empty")
    public static void bracelet_drum_stance(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var registries = helper.getLevel().registryAccess();
        ServerPlayer checker = player(helper);
        Map<String, ItemStack> castable = new LinkedHashMap<>();
        castable.put("aura>frost", focusOf(CastStyle.INSTANT, node(TT, "aura", node(TT, "frost"))));
        castable.put("widen>aura>frost", focusOf(CastStyle.INSTANT, node(TT, "widen", node(TT, "aura", node(TT, "frost")))));
        castable.put("burst>frost (area effect with no delivery, single-target effect beneath)",
                focusOf(CastStyle.INSTANT, node(TT, "burst", node(TT, "frost"))));
        castable.put("self>heal", focusOf(CastStyle.INSTANT, node(TT, "self", node(TT, "heal"))));
        castable.put("aura>projectile>frost (deeper delivery under an area root)",
                focusOf(CastStyle.INSTANT, node(TT, "aura", node(TT, "projectile", node(TT, "frost")))));
        castable.put("aura>positive_burst", focusOf(CastStyle.INSTANT, node(TT, "aura", node(TC, "positive_burst"))));
        castable.put("positive burst preset (effect with no delivery)", FocusPresets.POSITIVE_BURST.stack());
        castable.put("wrath attraction preset", FocusPresets.WRATH_ATTRACTION.stack());
        Map<String, ItemStack> refused = new LinkedHashMap<>();
        refused.put("projectile>frost", focusOf(CastStyle.INSTANT, node(TT, "projectile", node(TT, "frost"))));
        refused.put("projectile>aura>frost (area part later in the chain)",
                focusOf(CastStyle.INSTANT, node(TT, "projectile", node(TT, "aura", node(TT, "frost")))));
        refused.put("beam>frost", focusOf(CastStyle.INSTANT, node(TT, "beam", node(TT, "frost"))));
        refused.put("touch>frost", focusOf(CastStyle.INSTANT, node(TT, "touch", node(TT, "frost"))));
        refused.put("signal preset (compressed blast)", FocusPresets.SIGNAL.stack());

        // Rule A: castable ones cast on plain wand terms with the drum held silent.
        for (var entry : castable.entrySet()) {
            ItemStack focus = entry.getValue();
            var summary = Spells.analyze(Spells.spellOf(focus), Spells.tierOf(focus).orElse(null), registries, checker);
            if (!summary.valid()) {
                problems.add(entry.getKey() + ": the test spell is invalid (" + summary.problems() + ")");
                continue;
            }
            if (!DrumCastable.isCastable(focus, registries)) {
                problems.add(entry.getKey() + " isn't drum-castable");
                continue;
            }
            Object[] wand = wandBaseline(helper, focus);
            Stance stance = stancePress(helper, focus, false);
            if ((int) wand[0] <= 0 || (int) wand[1] <= 0) {
                problems.add(entry.getKey() + ": the wand baseline is " + wand[0] + " vis, cooldown " + wand[1] + ": nothing to compare");
            } else if (stance.spent != (int) wand[0] || stance.cooldown != (int) wand[1] || stance.preCost != (float) wand[2]) {
                problems.add(entry.getKey() + " silent: " + describe(stance) + ", the wand's " + wand[0] + " / " + wand[1] + " / " + wand[2]);
            }
            // (a carrier under the area, such as a projectile, resolves later: no effect event in this cast to read the flags from)
            if (stance.played || (!stance.unaimed && !entry.getKey().contains("deeper"))) {
                problems.add(entry.getKey() + " silent: played flag " + stance.played + ", unaimed flag " + stance.unaimed);
            }
        }
        for (var entry : refused.entrySet()) {
            ItemStack focus = entry.getValue();
            if (DrumCastable.isCastable(focus, registries)) {
                problems.add(entry.getKey() + " is drum-castable");
            }
            for (boolean playing : new boolean[]{false, true}) {
                Stance stance = stancePress(helper, focus, playing);
                if (stance.spent != 0 || stance.cooldown != 0) {
                    problems.add(entry.getKey() + " (drum " + (playing ? "played" : "silent") + ") was cast: " + describe(stance));
                }
            }
        }
        if (!DrumCastable.isCastable(FocusPresets.TAINT_ANIMATION.stack(), registries)) {
            problems.add("Taint Animation isn't drum-castable");
        }

        // Rule B: the played drum. Aura>frost with pigs at 2.75, 3.25, 4.25, 4.75 and 5.75 blocks (base radius 3).
        ItemStack aura = castable.get("aura>frost");
        Stance silent = stancePress(helper, aura, false);
        Stance played = stancePress(helper, aura, true);
        if (silent.spent <= 0 || silent.preCost <= 0.0F) {
            problems.add("the silent stance cast spent " + silent.spent + " at price " + silent.preCost + ": no baseline");
        } else {
            float vis = TCConfig.DRUM_VIS_COST_MULTIPLIER.get().floatValue();
            if (Math.abs(played.preCost - silent.preCost * vis) > 1.0E-4F || !played.played) {
                problems.add("played price " + played.preCost + ", expected " + silent.preCost + " x " + vis);
            }
            if (Math.abs(played.spent - silent.spent * vis) > TTAspects.PRIMALS.size()) {
                problems.add("played spent " + played.spent + " centivis, expected about " + silent.spent + " x " + vis);
            }
            if (played.cooldown != silent.cooldown) {
                problems.add("played cooldown " + played.cooldown + " differs from the silent " + silent.cooldown);
            }
        }
        if (silent.hits.isEmpty()) {
            problems.add("the silent aura reached no pig: no radius baseline (" + describe(silent) + ")");
        } else if (!silent.hits.equals(List.of(0))) {
            problems.add("the silent aura reached pigs " + silent.hits + ", expected only the one at " + PIGS[0]);
        }
        if (!new TreeSet<>(played.hits).equals(new TreeSet<>(List.of(0, 1, 2)))) {
            problems.add("the played aura (radius 3 x " + TCConfig.DRUM_RADIUS_MULTIPLIER.get() + ") reached pigs " + played.hits
                    + ", expected those at " + PIGS[0] + ", " + PIGS[1] + " and " + PIGS[2] + " only");
        }
        // The same through Widen: (3 + 1) x 1.5 = 6 reaches the pig at 5.75.
        Stance widenedPlayed = stancePress(helper, castable.get("widen>aura>frost"), true);
        if (!new TreeSet<>(widenedPlayed.hits).equals(new TreeSet<>(List.of(0, 1, 2, 3, 4)))) {
            problems.add("the played widened aura reached pigs " + widenedPlayed.hits + ", expected all five (radius (3+1) x 1.5)");
        }
        // The multipliers are config: change them and the results change; nothing lingers afterwards.
        double radiusConfig = TCConfig.DRUM_RADIUS_MULTIPLIER.get();
        double visConfig = TCConfig.DRUM_VIS_COST_MULTIPLIER.get();
        try {
            TCConfig.DRUM_RADIUS_MULTIPLIER.set(2.0);
            TCConfig.DRUM_VIS_COST_MULTIPLIER.set(2.0);
            Stance doubled = stancePress(helper, aura, true);
            if (silent.spent > 0 && Math.abs(doubled.spent - silent.spent * 2.0) > TTAspects.PRIMALS.size()) {
                problems.add("with the vis config at 2 the played cast spent " + doubled.spent + ", expected about " + silent.spent * 2);
            }
            if (!new TreeSet<>(doubled.hits).equals(new TreeSet<>(List.of(0, 1, 2, 3, 4)))) {
                problems.add("with the radius config at 2 (radius 6) the aura reached pigs " + doubled.hits + ", expected all five");
            }
            TCConfig.DRUM_RADIUS_MULTIPLIER.set(1.0);
            Stance flat = stancePress(helper, aura, true);
            if (!flat.hits.equals(silent.hits) || Math.abs(flat.preCost - silent.preCost * 2.0F) > 1.0E-4F) {
                problems.add("with the radius config at 1 the played aura hit " + flat.hits + " at price " + flat.preCost
                        + ", expected the silent " + silent.hits + " at twice " + silent.preCost);
            }
        } catch (RuntimeException e) {
            problems.add("couldn't change the drum configs in the test: " + e);
        } finally {
            TCConfig.DRUM_RADIUS_MULTIPLIER.set(radiusConfig);
            TCConfig.DRUM_VIS_COST_MULTIPLIER.set(visConfig);
        }
        Stance after = stancePress(helper, aura, false);
        if (after.spent != silent.spent || !after.hits.equals(silent.hits)) {
            problems.add("a silent cast after the played ones differs: " + describe(after) + " versus " + describe(silent));
        }
        // No drum: nothing; a worn bracelet and a main-hand one: the main-hand one casts.
        ServerPlayer player = player(helper);
        ItemStack main = bracelet("thaumicbases:void", aura);
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        BraceletApi.press(player);
        if (totalVis(main) != totalVis(bracelet("thaumicbases:void", aura)) || cooldown(player) != 0) {
            problems.add("a main-hand bracelet cast without the drum");
        }
        player = player(helper);
        ItemStack worn = bracelet("thaumicbases:iron", aura);
        main = bracelet("thaumicbases:void", aura);
        wear(player, worn);
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        player.setItemInHand(InteractionHand.OFF_HAND, drum());
        int wornBefore = totalVis(worn);
        int mainBefore = totalVis(main);
        BraceletApi.press(player);
        if (mainBefore - totalVis(main) <= 0 || wornBefore != totalVis(worn)) {
            problems.add("worn + main-hand bracelet + drum: main spent " + (mainBefore - totalVis(main)) + ", worn spent "
                    + (wornBefore - totalVis(worn)));
        }
        // Ready-made foci: which are castable now.
        for (FocusPresets.Preset preset : FocusPresets.ALL) {
            boolean ok = DrumCastable.isCastable(preset.stack(), registries);
            boolean expected = EXPECTED_PRESETS.contains(preset);
            if (ok != expected) {
                problems.add(preset.id() + (ok ? " is" : " is not") + " drum-castable");
            }
        }
        LOG.info("Pack test: drum-castable presets: {}", FocusPresets.ALL.stream()
                .filter(p -> DrumCastable.isCastable(p.stack(), registries)).map(FocusPresets.Preset::id).toList());
        finish(helper, "drum stance checks", castable.size() + refused.size() * 2 + 16, problems);
    }

    private static final List<FocusPresets.Preset> EXPECTED_PRESETS = List.of(FocusPresets.REFLECTION, FocusPresets.POSITIVE_BURST, FocusPresets.WRATH_ATTRACTION, FocusPresets.TAINT_ANIMATION);

    /**
     * Taint Animation in the stance never resolves an aimed target. Command mode: the tainted go for the nearest foe
     * (behind the caster), not the one in the line of sight; outside the stance, the same cast takes the one looked at.
     * Animate mode: the taintacle it raises gets no target, outside the stance it gets the one looked at. And the
     * channelled cast through the cast key spends vis on a pulse.
     */
    @GameTest(batch = "bracelet_", template = "empty", timeoutTicks = 100)
    public static void bracelet_drum_taint(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (boolean stance : new boolean[]{true, false}) {
            for (int mode : new int[]{2, 1}) {
                ServerPlayer player = player(helper);
                Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
                player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);   // looking along +z
                // Batches reuse grid positions: gadomancy_grow_boom_b (runs just before this batch) leaves flux goo/gas, stone, dirt
                // and an emitter here, and animate mode picks a RANDOM flux block near the target, so leftovers raised no taintacle.
                var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                // Only flux and fibre go in the wide cube (it reaches past this test's plot; other blocks there may be a neighbour's).
                BlockPos lo = BlockPos.containing(at.x - 6, at.y - 6, at.z - 6);
                for (BlockPos clear : BlockPos.betweenClosed(BlockPos.containing(at.x - 1, at.y, at.z - 5), BlockPos.containing(at.x + 3, at.y + 3, at.z + 5))) {
                    if (!helper.getLevel().getBlockState(clear).isAir()) {
                        helper.getLevel().setBlockAndUpdate(clear, air);
                    }
                }
                for (BlockPos clear : BlockPos.betweenClosed(lo, BlockPos.containing(at.x + 6, at.y + 5, at.z + 6))) {
                    var s = helper.getLevel().getBlockState(clear);
                    if (s.is(TTBlocks.FLUX_GAS.get()) || s.is(TTBlocks.FLUX_GOO.get()) || s.is(TTBlocks.TAINT_FIBRE.get())) {
                        helper.getLevel().setBlockAndUpdate(clear, air);
                    }
                }
                helper.getLevel().setBlockAndUpdate(BlockPos.containing(at.x + 2.5, at.y - 1, at.z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                helper.getLevel().getEntitiesOfClass(EntityTaintacle.class, new net.minecraft.world.phys.AABB(lo).inflate(12.0)).forEach(net.minecraft.world.entity.Entity::discard);
                helper.getLevel().getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.entity.EntityTaintSwarm.class, new net.minecraft.world.phys.AABB(lo).inflate(12.0)).forEach(net.minecraft.world.entity.Entity::discard);
                Zombie near = zombie(helper, at.add(0.0, 0.0, -3.0));
                Zombie far = zombie(helper, at.add(0.0, 0.0, 4.5));
                Mob crawler = (Mob) TTEntities.TAINT_CRAWLER.get().create(helper.getLevel());
                crawler.moveTo(at.x + 2.0, at.y, at.z + 1.0, 0.0F, 0.0F);
                crawler.setNoAi(true);
                helper.getLevel().addFreshEntity(crawler);
                helper.getLevel().setBlockAndUpdate(BlockPos.containing(at.x + 2.5, at.y, at.z), TTBlocks.TAINT_FIBRE.get().defaultBlockState());
                ItemStack focus = focusOf(CastStyle.INSTANT, node(TC, "taint_animation", Map.of("mode", mode)));
                Spell spell = Spells.spellOf(focus);
                Runnable cast = () -> SpellEngine.execute(player, focus, spell, List.of(SpellTarget.origin(player)), 1.0F);
                if (stance) {
                    DrumStance.run(player, cast);
                } else {
                    cast.run();
                }
                String what = (stance ? "stance" : "no stance") + " [look " + player.getLookAngle() + " eye " + player.getEyePosition() + " far " + far.position() + " clip " + player.level().clip(new net.minecraft.world.level.ClipContext(player.getEyePosition(), player.getEyePosition().add(player.getLookAngle().scale(32.0)), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getBlockPos() + " sees " + dev.movingcastle.thaumicconcilium.spell.Looking.at(player, 32.0, 0.2) + "]" + ", mode " + (mode == 2 ? "command" : "animate");
                if (mode == 2) {
                    Object target = crawler.getTarget();
                    LivingEntity expected = stance ? near : far;
                    if (target != expected) {
                        problems.add(what + ": the tainted creature went for " + target + ", expected the "
                                + (stance ? "nearest foe" : "one looked at"));
                    }
                } else {
                    List<EntityTaintacle> raised = helper.getLevel().getEntitiesOfClass(EntityTaintacle.class,
                            player.getBoundingBox().inflate(8.0));
                    if (raised.isEmpty()) {
                        int flux = 0;
                        for (BlockPos scan : BlockPos.betweenClosed(BlockPos.containing(at.x - 6, at.y - 6, at.z - 6), BlockPos.containing(at.x + 6, at.y + 5, at.z + 6))) {
                            var s = helper.getLevel().getBlockState(scan);
                            if (s.is(TTBlocks.FLUX_GAS.get()) || s.is(TTBlocks.FLUX_GOO.get()) || s.is(TTBlocks.TAINT_FIBRE.get())) {
                                flux++;
                            }
                        }
                        problems.add(what + ": no taintacle was raised (baseline); " + flux + " flux blocks inside the scan cube");
                    } else {
                        LivingEntity target = raised.get(0).getTarget();
                        if (stance ? target != null : target != far) {
                            problems.add(what + ": the taintacle's target is " + target + ", expected "
                                    + (stance ? "none" : "the one looked at"));
                        }
                    }
                }
                helper.getLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16.0)).forEach(Mob::discard);
            }
        }
        // Positive Burst: in the stance the orbs rise straight up whichever way the caster faces (same result at opposite
        // yaw); outside the stance they follow the look (the baseline, so a zero baseline fails the comparison).
        for (boolean stance : new boolean[]{true, false}) {
            double[][] results = new double[2][];
            for (int k = 0; k < 2; k++) {
                float yaw = k == 0 ? 0.0F : 180.0F;
                ServerPlayer player = player(helper);
                Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
                player.moveTo(at.x, at.y, at.z, yaw, 0.0F);
                ItemStack focus = FocusPresets.POSITIVE_BURST.stack();
                Spell spell = Spells.spellOf(focus);
                Runnable cast = () -> SpellEngine.execute(player, focus, spell, List.of(SpellTarget.origin(player)), 1.0F);
                if (stance) {
                    DrumStance.run(player, cast);
                } else {
                    cast.run();
                }
                List<dev.movingcastle.thaumicconcilium.entity.PositiveBurstOrb> orbs = helper.getLevel().getEntitiesOfClass(
                        dev.movingcastle.thaumicconcilium.entity.PositiveBurstOrb.class, player.getBoundingBox().inflate(6.0));
                double sx = 0, sy = 0, sz = 0;
                for (var orb : orbs) {
                    Vec3 v = orb.getDeltaMovement();
                    sx += v.x;
                    sy += v.y;
                    sz += v.z;
                }
                int n = orbs.size();
                results[k] = n == 0 ? null : new double[]{sx / n, sy / n, sz / n};
                orbs.forEach(net.minecraft.world.entity.Entity::discard);
            }
            String what = "Positive Burst " + (stance ? "in the stance" : "outside it");
            if (results[0] == null || results[1] == null) {
                problems.add(what + ": no orbs were released (baseline)");
            } else if (stance) {
                for (double[] r : results) {
                    if (Math.abs(r[0]) > 0.2 || Math.abs(r[2]) > 0.2 || r[1] < 0.8) {
                        problems.add(what + ": mean orb velocity " + java.util.Arrays.toString(r) + " isn't straight up");
                    }
                }
                if (Math.abs(results[0][0] - results[1][0]) > 0.2 || Math.abs(results[0][2] - results[1][2]) > 0.2
                        || Math.abs(results[0][1] - results[1][1]) > 0.2) {
                    problems.add(what + ": the result depends on the look (" + java.util.Arrays.toString(results[0]) + " vs "
                            + java.util.Arrays.toString(results[1]) + ")");
                }
            } else if (results[0][2] < 0.6 || results[1][2] > -0.6) {
                problems.add(what + ": the orbs don't follow the look (" + java.util.Arrays.toString(results[0]) + " vs "
                        + java.util.Arrays.toString(results[1]) + ")");
            }
        }
        // The cast key: a channelled Taint Animation in the stance is accepted and pulses (vis spent), drum played.
        ServerPlayer player = player(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        ItemStack main = bracelet("thaumicbases:void", FocusPresets.TAINT_ANIMATION.stack());
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        player.setItemInHand(InteractionHand.OFF_HAND, drum());
        player.startUsingItem(InteractionHand.OFF_HAND);
        int before = totalVis(main);
        BraceletApi.press(player);
        helper.onEachTick(() -> dev.movingcastle.thaumicbases.bracelet.BraceletCasting.tick(new PlayerTickEvent.Post(player)));
        helper.runAtTickTime(40, () -> {
            BraceletApi.release(player);
            player.stopUsingItem();
            if (before - totalVis(main) <= 0) {
                problems.add("the channelled Taint Animation spent no vis in the stance");
            }
            finish(helper, "Taint Animation and Positive Burst stance checks", 9, problems);
        });
    }

    private static Zombie zombie(GameTestHelper helper, Vec3 at) {
        Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
        zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        zombie.setNoAi(true);
        helper.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    /**
     * The drum plays from the off hand: with the main hand empty, and with a bracelet there (whose own use passes the
     * click on); a bracelet's use still casts as a wand with any other off-hand item.
     */
    @GameTest(batch = "bracelet_", template = "empty")
    public static void drum_offhand(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (boolean withBracelet : new boolean[]{false, true}) {
            ServerPlayer player = player(helper);
            ItemStack main = withBracelet ? bracelet("thaumicbases:void", FocusPresets.SIGNAL.stack()) : ItemStack.EMPTY;
            player.setItemInHand(InteractionHand.MAIN_HAND, main);
            player.setItemInHand(InteractionHand.OFF_HAND, drum());
            if (withBracelet) {
                var pass = main.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
                if (pass.getResult() != net.minecraft.world.InteractionResult.PASS) {
                    problems.add("the main-hand bracelet doesn't pass the click to the off-hand drum: " + pass.getResult());
                }
                if (totalVis(main) != totalVis(bracelet("thaumicbases:void", FocusPresets.SIGNAL.stack())) || cooldown(player) != 0) {
                    problems.add("the main-hand bracelet cast on the click that belongs to the drum");
                }
            }
            ItemStack drum = player.getOffhandItem();
            drum.getItem().use(player.level(), player, InteractionHand.OFF_HAND);
            if (!player.isUsingItem() || player.getUsedItemHand() != InteractionHand.OFF_HAND) {
                problems.add("the off-hand drum isn't used (bracelet " + withBracelet + ")");
                continue;
            }
            var box = player.getBoundingBox().inflate(64.0, 32.0, 64.0);
            // Wisps that spawned naturally nearby would hit the drum's cap of sixteen.
            helper.getLevel().getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.entity.WispEntity.class, box).forEach(net.minecraft.world.entity.Entity::discard);
            int wisps = helper.getLevel().getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.entity.WispEntity.class, box).size();
            drum.getItem().onUseTick(player.level(), player, drum, drum.getItem().getUseDuration(drum, player));
            int after = helper.getLevel().getEntitiesOfClass(com.leclowndu93150.thaumaturge.content.entity.WispEntity.class, box).size();
            if (after != wisps + 1) {
                problems.add("the off-hand drum's first beat didn't call a wisp (" + wisps + " -> " + after + ")");
            }
            player.stopUsingItem();
        }
        // Not a drum in the off hand: the bracelet's click is its own (casts, as the existing test checks).
        ServerPlayer player = player(helper);
        ItemStack main = bracelet("thaumicbases:void", FocusPresets.SIGNAL.stack());
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        if (main.getItem().use(player.level(), player, InteractionHand.MAIN_HAND).getResult() == net.minecraft.world.InteractionResult.PASS) {
            problems.add("the bracelet passes its click on without a drum");
        }
        finish(helper, "off-hand drum checks", 3, problems);
    }

    /** The terrasteel volley: ten casts at the original 3.0 cost modifier each, triple cooldown. */
    @GameTest(batch = "bracelet_", template = "empty")
    public static void bracelet_volley(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!exists("thaumicconcilium:terrasteel")) {
            finish(helper, "volleys (Botania absent)", 0, problems);
            return;
        }
        ItemStack focus = FocusPresets.SIGNAL.stack();
        ItemStack bracelet = bracelet("thaumicconcilium:terrasteel", focus);
        ItemStack wand = matchingWand(bracelet, focus);
        float cap = WandVisHelper.getParts(bracelet).cap().baseCostModifier();
        int[] base = wandCast(helper, wand, focus);
        if (base[0] <= 0 || base[1] <= 0) {
            problems.add("baseline wand cast spent " + base[0] + " centivis with cooldown " + base[1] + ": nothing to compare");
            finish(helper, "volleys", 1, problems);
            return;
        }
        ServerPlayer player = player(helper);
        wear(player, bracelet);
        int before = totalVis(bracelet);
        BraceletApi.press(player);
        int spent = before - totalVis(bracelet);
        int expected = Math.round(base[0] * 10 * 3.0F / cap);
        if (Math.abs(spent - expected) > 10 * TTAspects.PRIMALS.size()) {
            problems.add("volley spent " + spent + " centivis, expected about " + expected + " (one wand cast " + base[0] + ", cap " + cap + ")");
        }
        if (cooldown(player) != base[1] * 3) {
            problems.add("volley cooldown " + cooldown(player) + ", expected " + base[1] * 3);
        }
        finish(helper, "volleys", 1, problems);
    }

    /** Mana into vis: livingwood bracelet worn, Forbidden Magic's livingwood wand on the hotbar (and not off it). */
    @GameTest(batch = "bracelet_", template = "empty")
    public static void botania_mana_refill(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("botania")) {
            finish(helper, "mana refills (Botania absent)", 0, problems);
            return;
        }
        // Bracelet: 6 mana per centivis, one vis (100 centivis) per primal per pass.
        ServerPlayer player = player(helper);
        ItemStack tablet = BotaniaAccess.fullTablet();
        player.getInventory().setItem(8, tablet);
        ItemStack bracelet = new ItemStack(BuiltInRegistries.ITEM.get(braceletId("thaumicconcilium:livingwood")));
        wear(player, bracelet);
        int manaBefore = BotaniaAccess.mana(tablet);
        player.tickCount = 40;
        WandVisHelper.getParts(bracelet).rod().onUpdate().onUpdate(bracelet, player);
        int gained = totalVis(bracelet);
        int paid = manaBefore - BotaniaAccess.mana(tablet);
        if (gained != 600 || paid != 6 * 600) {
            problems.add("livingwood bracelet gained " + gained + " centivis for " + paid + " mana, expected 600 for 3600");
        }
        // Forbidden Magic wand: livingwood rod + manasteel cap, 6 mana per centivis, only on the hotbar.
        var rod = TTWandParts.rods().get(ResourceLocation.fromNamespaceAndPath("forbiddenmagic", "livingwood"));
        var cap = TTWandParts.caps().get(ResourceLocation.fromNamespaceAndPath("forbiddenmagic", "manasteel"));
        if (rod == null || cap == null) {
            problems.add("Forbidden Magic's livingwood rod or manasteel cap isn't registered");
        } else {
            for (int slot : new int[]{0, 20}) {
                ServerPlayer p = player(helper);
                ItemStack t = BotaniaAccess.fullTablet();
                p.getInventory().setItem(8, t);
                ItemStack wand = ItemWand.create(TTItems.WAND.get(), cap, rod, false);
                p.getInventory().setItem(slot, wand);
                p.tickCount = 40;
                int before = BotaniaAccess.mana(t);
                rod.onUpdate().onUpdate(wand, p);
                int v = totalVis(wand);
                int m = before - BotaniaAccess.mana(t);
                boolean hotbar = slot < 9;
                if (hotbar && (v != 600 || m != 3600)) {
                    problems.add("livingwood wand on the hotbar gained " + v + " for " + m + " mana, expected 600 for 3600");
                } else if (!hotbar && v != 0) {
                    problems.add("livingwood wand off the hotbar refilled (" + v + "); the original only drew on the hotbar");
                }
            }
        }
        finish(helper, "mana refills", 3, problems);
    }

    /**
     * The Botania wand parts can be assembled (Thaumaturge generates the recipes), their research gates exist, and
     * the mana pool steps are loaded.
     */
    @GameTest(batch = "bracelet_", template = "empty")
    public static void botania_wand_parts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!ModList.get().isLoaded("botania")) {
            finish(helper, "Botania wand parts (Botania absent)", 0, problems);
            return;
        }
        var recipes = helper.getLevel().getServer().getRecipeManager();
        String[] assemblies = {
                "wand/assembly/forbiddenmagic_manasteel_forbiddenmagic_livingwood",
                "wand/assembly/forbiddenmagic_elementium_forbiddenmagic_dreamwood",
                "wand/assembly/forbiddenmagic_elementium_forbiddenmagic_dreamwood_staff",
                "wand/sceptre/forbiddenmagic_manasteel_forbiddenmagic_livingwood",
        };
        for (String path : assemblies) {
            if (recipes.byKey(ResourceLocation.fromNamespaceAndPath("thaumaturge", path)).isEmpty()) {
                problems.add("no assembly recipe thaumaturge:" + path);
            }
        }
        for (String path : new String[]{"livingwood_rod", "dreamwood_rod", "manasteel_cap"}) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("forbiddenmagic", "mana_infusion/" + path);
            RecipeHolder<?> holder = recipes.byKey(id).orElse(null);
            if (holder == null) {
                problems.add("mana pool recipe " + id + " isn't loaded");
            } else if (!BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType()).toString().equals("botania:mana_infusion")) {
                problems.add(id + " has type " + BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType()));
            } else if (!BuiltInRegistries.ITEM.getKey(holder.value().getResultItem(helper.getLevel().registryAccess()).getItem())
                    .equals(ResourceLocation.fromNamespaceAndPath("forbiddenmagic", path))) {
                problems.add(id + " gives the wrong item");
            }
        }
        finish(helper, "Botania wand parts", assemblies.length + 3, problems);
    }

    // ------------------------------------------------------------------------------ U-3 dual casting, Concilium part 1

    private static ItemStack auraFocus() {
        return focusOf(CastStyle.INSTANT, node(TT, "aura", node(TT, "frost")));
    }

    /** Spotlight's overheat goes to the cooldown of the source that channelled: the bracelet to V's, a held caster to the host's. */
    @GameTest(batch = "concilium_dual_casting", template = "empty")
    public static void spotlight_overheat_by_source(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var spell = Spells.spellOf(FocusPresets.SPOTLIGHT.stack());
        if (spell == null) {
            problems.add("the Spotlight preset has no spell");
        } else {
            ServerPlayer p = player(helper);
            NeoForge.EVENT_BUS.post(new BraceletChannelEndedEvent(p, spell, 50));
            if (Math.abs(cooldown(p) - 120) > 3 || hostCooldown(p) != 0) {
                problems.add("a bracelet channel end left V's cooldown " + cooldown(p) + " (expected about 120) and the host's " + hostCooldown(p) + " (expected 0)");
            }
            ServerPlayer q = player(helper);
            ChannelEvents.channelEnded(q, spell, 50, false);
            if (cooldown(q) != 0 || hostCooldown(q) < 100) {
                problems.add("a held-caster channel end left V's cooldown " + cooldown(q) + " (expected 0) and the host's " + hostCooldown(q) + " (expected about 120)");
            }
        }
        finish(helper, "spotlight overheat", 2, problems);
    }

    /** The two cooldowns do not block each other: V casts from the worn bracelet on the host's cooldown, a held wand casts on V's. */
    @GameTest(batch = "concilium_dual_casting", template = "empty")
    public static void hand_cooldowns_independent(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack focus = FocusPresets.SIGNAL.stack();
        ServerPlayer p = player(helper);
        ItemStack worn = bracelet("thaumicbases:void", focus);
        wear(p, worn);
        p.setData(TTAttachments.CASTER_COOLDOWN, p.level().getGameTime() + 200L);
        int before = totalVis(worn);
        BraceletApi.press(p);
        if (totalVis(worn) >= before || cooldown(p) <= 0) {
            problems.add("V did not cast from the worn bracelet while the host's cooldown ran (spent " + (before - totalVis(worn)) + ")");
        }
        ServerPlayer q = player(helper);
        ItemStack wand = matchingWand(bracelet("thaumicbases:void", focus), focus);
        q.setItemInHand(InteractionHand.MAIN_HAND, wand);
        BraceletApi.setCooldown(q, 200);
        int wandBefore = totalVis(wand);
        wand.getItem().use(q.level(), q, InteractionHand.MAIN_HAND);
        if (totalVis(wand) >= wandBefore) {
            problems.add("a main-hand wand did not cast on right-click while V's cooldown ran");
        }
        finish(helper, "independent cooldowns", 2, problems);
    }

    /** A main-hand bracelet and an off-hand drum with a bracelet also worn: V fires the main-hand one. */
    @GameTest(batch = "concilium_dual_casting", template = "empty")
    public static void drum_stance_v_with_worn_bracelet(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper);
        ItemStack main = bracelet("thaumicbases:void", auraFocus());
        ItemStack worn = bracelet("thaumicbases:void", auraFocus());
        p.setItemInHand(InteractionHand.MAIN_HAND, main);
        p.setItemInHand(InteractionHand.OFF_HAND, drum());
        wear(p, worn);
        int mainBefore = totalVis(main);
        int wornBefore = totalVis(worn);
        BraceletApi.press(p);
        if (totalVis(main) >= mainBefore) {
            problems.add("the main-hand bracelet did not fire in the drum stance");
        }
        if (totalVis(worn) != wornBefore) {
            problems.add("the worn bracelet fired (spent " + (wornBefore - totalVis(worn)) + ") though the drum stance belongs to the main hand");
        }
        finish(helper, "drum stance with a worn bracelet", 2, problems);
    }

    /** DC-C1: the registered graft gate refuses a shield focus as the tone, and lets another focus through. */
    @GameTest(batch = "concilium_dual_casting", template = "empty")
    public static void shield_focus_graft_refused(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper);
        for (String part : List.of("riposte", "aegis", "bash")) {
            var refusal = BraceletApi.graftRefusal(p, focusOf(CastStyle.INSTANT, node(TC, part, node(TC, "signal"))));
            if (refusal == null || !refusal.getString().contains("Shield foci")) {
                problems.add(part + " as a graft tone was not refused with the shield-focus message: " + refusal);
            }
        }
        var other = BraceletApi.graftRefusal(p, FocusPresets.SIGNAL.stack());
        if (other != null) {
            problems.add("an ordinary focus was refused: " + other.getString());
        }
        finish(helper, "graft gate", 4, problems);
    }
}
