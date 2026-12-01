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
import dev.movingcastle.thaumicconcilium.client.GuardFxState;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import dev.movingcastle.thaumicconcilium.registry.TCEffects;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.network.GuardFxPayload;
import dev.movingcastle.thaumicconcilium.spell.AegisCover;
import dev.movingcastle.thaumicconcilium.spell.GuardSync;
import dev.movingcastle.thaumicconcilium.spell.Riposte;
import dev.movingcastle.thaumicconcilium.spell.ShieldFoci;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Shield foci cycle 1 (docs/design/shield-foci-design.md section 6): the guard stance gate, Riposte (arming, the parry release,
 * range, expiry, volley charges, no shield) and Aegis (forced blocks, wear, aura sharing, forced block feeding Riposte).
 * FakePlayers are invulnerable, so blocks are posted as {@code LivingShieldBlockEvent}s straight to the bus (what
 * {@code LivingEntity.hurt} does); the raise time is set on the player's use-item counter.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class ShieldFociTests {
    private static final Logger LOG = LoggerFactory.getLogger("packtest");
    private static final String TC = "thaumicconcilium";
    private static final String TT = "thaumaturge";

    private ShieldFociTests() {
    }

    // ------------------------------------------------------------------------------ helpers

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = TestSupport.player(helper, "shieldfoci");
        p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        BraceletApi.setCooldown(p, 0);
        TestSupport.grantResearch(p);
        TestSupport.grantAspects(p, 100);
        Riposte.clear(p.getUUID());
        return p;
    }

    private static SpellNode node(String ns, String part, SpellNode... children) {
        return node(ns, part, Map.of(), children);
    }

    private static SpellNode node(String ns, String part, Map<String, Integer> settings, SpellNode... children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(settings), List.of(children));
    }

    private static ItemStack focusOf(SpellNode... children) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(CastStyle.INSTANT, new SpellNode(Spell.ORIGIN, Optional.empty(), Map.of(), List.of(children))));
        return focus;
    }

    /** The item of a bracelet kind id ({@code thaumicbases:void}, {@code thaumicconcilium:terrasteel}): {@code <ns>:<path>_bracelet}. */
    private static ResourceLocation braceletId(String kind) {
        ResourceLocation id = ResourceLocation.parse(kind);
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_bracelet");
    }

    private static boolean exists(String kind) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(braceletId(kind));
    }

    private static ItemStack bracelet(String kind, ItemStack focus) {
        ItemStack stack = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(braceletId(kind)));
        WandVisHelper.fill(stack);
        ((CastingBracelet) stack.getItem()).socketFocus(stack, focus);
        return stack;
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

    private static int cooldown(ServerPlayer player) {
        return BraceletApi.cooldown(player);   // V's own cooldown (U-3)
    }

    private static ServerPlayer shielded(GameTestHelper helper, ItemStack bracelet) {
        ServerPlayer p = player(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        p.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        wear(p, bracelet);
        p.setItemInHand(InteractionHand.OFF_HAND, thaumiumShield());
        return p;
    }

    /** S5b-8: the shield foci need a shield of the thaumic line. */
    private static ItemStack thaumiumShield() {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:thaumium_shield")));
    }

    /** Raises the off-hand shield and sets how many ticks ago that was (a shield blocks from tick 5). */
    private static void raise(ServerPlayer p, int ticksAgo) {
        p.stopUsingItem();
        p.startUsingItem(InteractionHand.OFF_HAND);
        try {
            Field f = LivingEntity.class.getDeclaredField("useItemRemaining");
            f.setAccessible(true);
            f.setInt(p, p.getUseItem().getUseDuration(p) - ticksAgo);
        } catch (ReflectiveOperationException e) {
            throw new GameTestAssertException("cannot set the shield raise time: " + e);
        }
    }

    private static LivingShieldBlockEvent block(ServerPlayer p, DamageSource source, float amount, boolean original) {
        LivingShieldBlockEvent event = new LivingShieldBlockEvent(p, new DamageContainer(source, amount), original);
        NeoForge.EVENT_BUS.post(event);
        return event;
    }

    private static Zombie zombie(GameTestHelper helper, Vec3 at) {
        Zombie z = EntityType.ZOMBIE.create(helper.getLevel());
        z.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        z.setNoAi(true);
        helper.getLevel().addFreshEntity(z);
        return z;
    }

    private static DamageSource melee(GameTestHelper helper, LivingEntity attacker) {
        return helper.getLevel().damageSources().mobAttack(attacker);
    }

    /** Collects (and cancels) the effects that land on {@code victim}: their powers. */
    private static Consumer<SpellEffectEvent> watch(LivingEntity victim, List<Float> powers) {
        Consumer<SpellEffectEvent> listener = e -> {
            if (e.target().entity().orElse(null) == victim) {
                powers.add(e.power());
                e.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        return listener;
    }

    private static ItemStack riposteFocus(int window) {
        return focusOf(node(TC, "riposte", Map.of("window", window), node(TC, "signal")));
    }

    private static void finish(GameTestHelper helper, String what, int tested, List<String> problems) {
        if (tested <= 0) {
            problems.add(what + ": nothing was tested");
        }
        problems.forEach(p -> LOG.error("Pack test: {}", p));
        LOG.info("Pack test: {} {} tested, {} problems", tested, what, problems.size());
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------------------ the guard stance

    @GameTest(batch = "shield_", template = "empty")
    public static void guard_gate_walk(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var reg = helper.getLevel().registryAccess();
        Map<String, ItemStack> allowed = new LinkedHashMap<>();
        allowed.put("self > effect", focusOf(node(TT, "self", node(TC, "signal"))));
        allowed.put("aura > effect", focusOf(node(TT, "aura", node(TC, "signal"))));
        allowed.put("cloud > effect", focusOf(node(TT, "cloud", node(TC, "signal"))));
        allowed.put("touch > effect", focusOf(node(TT, "touch", node(TC, "signal"))));
        allowed.put("wall > effect", focusOf(node(TT, "wall", node(TC, "signal"))));
        allowed.put("riposte > effect", riposteFocus(2));
        allowed.put("effect straight off the origin", focusOf(node(TC, "signal")));
        allowed.put("self > projectile (the self delivery chose the target)", focusOf(node(TT, "self", node(TT, "projectile", node(TC, "signal")))));
        Map<String, ItemStack> refused = new LinkedHashMap<>();
        refused.put("projectile > effect", focusOf(node(TT, "projectile", node(TC, "signal"))));
        refused.put("beam > effect", focusOf(node(TT, "beam", node(TC, "signal"))));
        refused.put("self + projectile branches", focusOf(node(TT, "self", node(TC, "signal")), node(TT, "projectile", node(TC, "signal"))));
        refused.put("self > aimed effect", focusOf(node(TT, "self", node(TC, "ethereal_manipulator"))));
        refused.put("aimed effect straight off the origin", focusOf(node(TC, "warp_extraction")));
        int tested = 0;
        for (var e : allowed.entrySet()) {
            tested++;
            if (!ShieldFoci.castableBehindShield(e.getValue(), reg)) {
                problems.add("the guard stance refused " + e.getKey());
            }
        }
        for (var e : refused.entrySet()) {
            tested++;
            if (ShieldFoci.castableBehindShield(e.getValue(), reg)) {
                problems.add("the guard stance allowed " + e.getKey());
            }
        }
        finish(helper, "guard walks", tested, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void guard_gate_press(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack castable = focusOf(node(TT, "self", node(TC, "signal")));
        ItemStack aimed = focusOf(node(TT, "projectile", node(TC, "signal")));
        int tested = 0;
        for (String where : List.of("castable_shield", "aimed_shield", "aimed_no_shield", "aimed_mainhand_shield")) {
            ItemStack bracelet = bracelet("thaumicbases:void", where.startsWith("castable") ? castable : aimed);
            ServerPlayer p = shielded(helper, bracelet);
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));   // the guard stance takes any shield
            if (where.equals("aimed_no_shield")) {
                p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            } else if (where.equals("aimed_mainhand_shield")) {
                p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
            }
            int before = totalVis(bracelet);
            BraceletApi.press(p);
            int spent = before - totalVis(bracelet);
            boolean cast = spent > 0 && cooldown(p) > 0;
            boolean expected = !where.equals("aimed_shield");
            tested++;
            if (cast != expected) {
                problems.add(where + ": spent " + spent + " cooldown " + cooldown(p) + ", expected " + (expected ? "a cast" : "a refusal with nothing spent"));
            }
        }
        finish(helper, "guard presses", tested, problems);
    }

    // ------------------------------------------------------------------------------ Riposte

    @GameTest(batch = "shield_", template = "empty")
    public static void riposte_arm_release_parry(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", riposteFocus(2)));
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 4.5)));
        List<Float> hits = new ArrayList<>();
        var listener = watch(z, hits);
        try {
            ItemStack b = BraceletApi.worn(p);
            int before = totalVis(b);
            BraceletApi.press(p);
            if (before - totalVis(b) <= 0 || cooldown(p) <= 0) {
                problems.add("arming did not pay or start the cooldown (spent " + (before - totalVis(b)) + ", cooldown " + cooldown(p) + ")");
            }
            if (Riposte.charges(p) != 1) {
                problems.add("armed charges " + Riposte.charges(p) + ", expected 1");
            }
            if (!hits.isEmpty()) {
                problems.add("the spell fired at arming: " + hits);
            }
            raise(p, 7);
            LivingShieldBlockEvent e = block(p, melee(helper, z), 4.0F, true);
            if (hits.size() != 1 || Math.abs(hits.get(0) - 1.5F) > 0.01F) {
                problems.add("the riposte landed " + hits + " on the attacker, expected one effect at power 1.5");
            }
            if (Math.abs(e.shieldDamage() - 5.0F) > 0.01F) {
                problems.add("shield damage " + e.shieldDamage() + ", expected the blocked 4 plus 1");
            }
            if (Riposte.charges(p) != 0) {
                problems.add("a charge is left after the release: " + Riposte.charges(p));
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        finish(helper, "riposte parries", 5, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void riposte_past_window_and_same_raise(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (!exists("thaumicconcilium:terrasteel")) {
            finish(helper, "riposte windows (Botania absent)", 0, problems);
            return;
        }
        ServerPlayer p = shielded(helper, bracelet("thaumicconcilium:terrasteel", riposteFocus(2)));
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 4.5)));
        List<Float> hits = new ArrayList<>();
        var listener = watch(z, hits);
        try {
            BraceletApi.press(p);
            int charges = Riposte.charges(p);
            if (charges != 10) {
                problems.add("a volley armed " + charges + " charges, expected 10");
            }
            raise(p, 30);
            LivingShieldBlockEvent late = block(p, melee(helper, z), 4.0F, true);
            if (!hits.isEmpty() || Riposte.charges(p) != charges) {
                problems.add("a block past the parry window released (" + hits + ", charges " + Riposte.charges(p) + ")");
            }
            if (Math.abs(late.shieldDamage() - 4.0F) > 0.01F || !late.getBlocked()) {
                problems.add("past the window the shield should just block (shield damage " + late.shieldDamage() + ")");
            }
            raise(p, 7);
            block(p, melee(helper, z), 4.0F, true);
            LivingShieldBlockEvent second = block(p, melee(helper, z), 4.0F, true);
            if (hits.size() != 1 || Riposte.charges(p) != charges - 1) {
                problems.add("two hits in one raise released " + hits.size() + " times (charges " + Riposte.charges(p) + "), expected 1 and " + (charges - 1));
            }
            if (!second.getBlocked() || Math.abs(second.shieldDamage() - 4.0F) > 0.01F) {
                problems.add("the second hit of a raise should only block (shield damage " + second.shieldDamage() + ")");
            }
            raise(p, 6);   // lowered and raised again: a new raise
            block(p, melee(helper, z), 4.0F, true);
            if (hits.size() != 2 || Riposte.charges(p) != charges - 2) {
                problems.add("a new raise did not release again (" + hits.size() + " releases, charges " + Riposte.charges(p) + ")");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        finish(helper, "riposte windows and volley charges", 7, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void riposte_archer_range(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", riposteFocus(2)));
        int tested = 0;
        for (double distance : new double[] {12.0, 6.0}) {
            Skeleton archer = EntityType.SKELETON.create(helper.getLevel());
            Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)).add(0.0, 0.0, distance);
            archer.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            archer.setNoAi(true);
            helper.getLevel().addFreshEntity(archer);
            Arrow arrow = EntityType.ARROW.create(helper.getLevel());
            arrow.setOwner(archer);
            arrow.moveTo(p.getX(), p.getY() + 1.0, p.getZ() + 1.0);
            List<Float> hits = new ArrayList<>();
            var listener = watch(archer, hits);
            try {
                p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
                BraceletApi.setCooldown(p, 0);
                if (Riposte.charges(p) == 0) {
                    BraceletApi.press(p);
                }
                raise(p, 7);
                block(p, helper.getLevel().damageSources().arrow(arrow, archer), 3.0F, true);
                tested++;
                boolean released = hits.size() == 1;
                if (released != (distance < 8.0)) {
                    problems.add("archer at " + distance + " blocks: " + hits.size() + " releases (range is 8)");
                }
                if (!released && Riposte.charges(p) != 1) {
                    problems.add("a far archer spent the charge");
                }
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        }
        finish(helper, "archer ranges", tested, problems);
    }

    @GameTest(batch = "shield_", template = "empty", timeoutTicks = 400)
    public static void riposte_expiry(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", riposteFocus(1)));
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 4.5)));
        List<Float> hits = new ArrayList<>();
        var listener = watch(z, hits);
        BraceletApi.press(p);
        if (Riposte.charges(p) != 1) {
            problems.add("not armed after the cast");
        }
        helper.runAfterDelay(110, () -> {
            try {
                raise(p, 7);
                if (Riposte.charges(p) != 0) {
                    problems.add("the arming outlived its 5 second window");
                }
                block(p, melee(helper, z), 4.0F, true);
                if (!hits.isEmpty()) {
                    problems.add("an expired Riposte released " + hits);
                }
                if (Riposte.isArmed(p)) {
                    problems.add("the expired arming was not dropped by the block event");
                }
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
            finish(helper, "riposte expiry checks", 3, problems);
        });
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void riposte_needs_shield_and_cleanup(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack bracelet = bracelet("thaumicbases:void", riposteFocus(2));
        ServerPlayer p = shielded(helper, bracelet);
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        int before = totalVis(bracelet);
        BraceletApi.press(p);
        if (before != totalVis(bracelet) || cooldown(p) != 0 || Riposte.charges(p) != 0) {
            problems.add("Riposte without a shield was not refused (spent " + (before - totalVis(bracelet)) + ", cooldown " + cooldown(p)
                    + ", charges " + Riposte.charges(p) + ")");
        }
        p.setItemInHand(InteractionHand.OFF_HAND, thaumiumShield());
        BraceletApi.press(p);
        if (before == totalVis(bracelet) || Riposte.charges(p) != 1) {
            problems.add("Riposte with a shield did not arm");
        }
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(p));
        if (Riposte.isArmed(p)) {
            problems.add("logout left the arming behind");
        }
        finish(helper, "riposte rules", 3, problems);
    }

    /** S5b-7b: a shield focus cast from a wand (bracelet worn but not the caster) is refused before vis, with a shield raised. */
    private static void refusedFromAWand(GameTestHelper helper, ItemStack focus, String what) {
        List<String> problems = new ArrayList<>();
        ItemStack bracelet = bracelet("thaumicbases:void", focus);
        ServerPlayer p = shielded(helper, bracelet);
        ItemStack wand = TestSupport.fullWand();
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        int braceletBefore = totalVis(bracelet);
        int wandBefore = totalVis(wand);
        Spells.cast(p, Spells.spellOf(focus), 1.0F);
        if (totalVis(bracelet) != braceletBefore || totalVis(wand) != wandBefore) {
            problems.add(what + " from a wand spent vis (bracelet " + (braceletBefore - totalVis(bracelet)) + ", wand " + (wandBefore - totalVis(wand)) + ")");
        }
        if (Riposte.charges(p) != 0 || p.hasEffect(TCEffects.AEGIS)) {
            problems.add(what + " from a wand took effect");
        }
        finish(helper, what + " wand refusal", 2, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void riposte_refused_from_a_wand(GameTestHelper helper) {
        refusedFromAWand(helper, riposteFocus(2), "riposte");
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_refused_from_a_wand(GameTestHelper helper) {
        refusedFromAWand(helper, focusOf(node(TT, "self", node(TC, "aegis", Map.of("duration", 2)))), "aegis");
    }

    /** S5b-8: a plain vanilla shield in the off hand refuses a shield focus before vis. */
    private static void refusedWithVanillaShield(GameTestHelper helper, ItemStack focus, String what) {
        List<String> problems = new ArrayList<>();
        ItemStack bracelet = bracelet("thaumicbases:void", focus);
        ServerPlayer p = shielded(helper, bracelet);
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        int before = totalVis(bracelet);
        BraceletApi.press(p);
        if (totalVis(bracelet) != before || cooldown(p) != 0 || Riposte.charges(p) != 0 || p.hasEffect(TCEffects.AEGIS)) {
            problems.add(what + " with a vanilla shield was not refused (spent " + (before - totalVis(bracelet)) + ")");
        }
        p.setItemInHand(InteractionHand.OFF_HAND, thaumiumShield());
        BraceletApi.press(p);
        if (totalVis(bracelet) == before) {
            problems.add(what + " with a thaumium shield did not cast");
        }
        finish(helper, what + " vanilla shield refusal", 2, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void riposte_refused_with_a_vanilla_shield(GameTestHelper helper) {
        refusedWithVanillaShield(helper, riposteFocus(2), "riposte");
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_refused_with_a_vanilla_shield(GameTestHelper helper) {
        refusedWithVanillaShield(helper, focusOf(node(TT, "self", node(TC, "aegis", Map.of("duration", 2)))), "aegis");
    }

    // ------------------------------------------------------------------------------ Aegis

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_blocks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack bracelet = bracelet("thaumicbases:void", focusOf(node(TT, "self", node(TC, "aegis", Map.of("duration", 2)))));
        ServerPlayer p = shielded(helper, bracelet);
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 4.5)));
        int before = totalVis(bracelet);
        BraceletApi.press(p);
        if (before == totalVis(bracelet) || !p.hasEffect(TCEffects.AEGIS)) {
            problems.add("self > Aegis did not cast or give the effect (spent " + (before - totalVis(bracelet)) + ")");
        } else if (p.getEffect(TCEffects.AEGIS).getDuration() < 150 || p.getEffect(TCEffects.AEGIS).getDuration() > 200) {
            problems.add("Aegis duration " + p.getEffect(TCEffects.AEGIS).getDuration() + " ticks, expected 200 (setting 2 = 10 s)");
        }
        // Raised: a hit the shield missed (original false) is blocked at double wear, from any side.
        raise(p, 7);
        LivingShieldBlockEvent behind = block(p, melee(helper, z), 4.0F, false);
        if (!behind.getBlocked() || Math.abs(behind.shieldDamage() - 8.0F) > 0.01F) {
            problems.add("raised: a hit from behind was blocked=" + behind.getBlocked() + " shield damage " + behind.shieldDamage() + ", expected blocked at 8");
        }
        LivingShieldBlockEvent magic = block(p, helper.getLevel().damageSources().magic(), 3.0F, false);
        if (!magic.getBlocked()) {
            problems.add("raised: magic damage was not blocked");
        }
        // Never fall, fire or the void.
        for (var bad : List.of(helper.getLevel().damageSources().fall(), helper.getLevel().damageSources().inFire(),
                helper.getLevel().damageSources().fellOutOfWorld(), helper.getLevel().damageSources().starve())) {
            if (block(p, bad, 3.0F, false).getBlocked()) {
                problems.add("Aegis blocked " + bad.getMsgId());
            }
        }
        // Lowered: nothing.
        p.stopUsingItem();
        if (block(p, melee(helper, z), 4.0F, false).getBlocked()) {
            problems.add("lowered: Aegis blocked a hit");
        }
        finish(helper, "aegis blocks", 8, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_aura_shares(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack bracelet = bracelet("thaumicbases:void", focusOf(node(TT, "aura", node(TC, "aegis"))));
        ServerPlayer p = shielded(helper, bracelet);
        Pig pig = EntityType.PIG.create(helper.getLevel());
        Vec3 at = p.position().add(2.0, 0.0, 0.0);
        pig.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        pig.setNoAi(true);
        helper.getLevel().addFreshEntity(pig);
        raise(p, 7);
        BraceletApi.press(p);
        // S5b-10: through an Aura the caster holds cover; the creatures it picks get no effect of their own
        if (pig.hasEffect(TCEffects.AEGIS)) {
            problems.add("aura > Aegis gave a creature two blocks away its own Aegis effect (it is cover now)");
        }
        if (!AegisCover.active(p)) {
            problems.add("aura > Aegis did not start the caster's cover");
        }
        finish(helper, "aegis aura is cover", 2, problems);
    }

    /** Casts the focus from a shielded caster with nobody near (the Aura picks nobody) and returns the caster. */
    private static ServerPlayer castAlone(GameTestHelper helper, SpellNode root, List<dev.movingcastle.thaumicconcilium.network.AegisCoverPayload> sent) {
        GuardSync.coverTap = sent::add;
        ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", focusOf(root)));
        raise(p, 7);
        BraceletApi.press(p);
        return p;
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_starts_with_nobody_in_range(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<dev.movingcastle.thaumicconcilium.network.AegisCoverPayload> sent = new ArrayList<>();
        try {
            ServerPlayer p = castAlone(helper, node(TT, "aura", Map.of("radius", 4), node(TC, "aegis", Map.of("duration", 2))), sent);
            if (!AegisCover.active(p)) {
                problems.add("Aura > Aegis with nobody in range did not start the cover");
            }
            long active = sent.stream().filter(m -> m.kind() == dev.movingcastle.thaumicconcilium.network.AegisCoverPayload.COVER && m.active()).count();
            if (active != 1) {
                problems.add("expected one active COVER message, got " + active + ": " + sent);
            }
            // an ally who walks in afterwards is covered
            ServerPlayer ally = TestSupport.player(helper, "ally");
            ally.moveTo(p.getX() + 2.0, p.getY(), p.getZ(), 0.0F, 0.0F);
            Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 6.5)));
            raise(p, 7);
            if (hit(helper, ally, z) != 0.0F) {
                problems.add("an ally who came into range after the cast was not covered");
            }
            if (AegisCover.count(p) != 1) {
                problems.add("count is " + AegisCover.count(p) + ", expected 1 (one cover, one tank)");
            }
        } finally {
            GuardSync.coverTap = null;
        }
        finish(helper, "aegis cover at the cast", 4, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_duration_follows_extend(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<dev.movingcastle.thaumicconcilium.network.AegisCoverPayload> sent = new ArrayList<>();
        try {
            ServerPlayer p = castAlone(helper, node(TT, "aura", node(TC, "aegis", Map.of("duration", 2))), sent);
            long plain = (long) AegisCover.meterMax(p);
            long life = AegisCover.until(p) - p.level().getGameTime();
            if (life < 6 * plain - 5 || life > 6 * plain) {
                problems.add("lifetime " + life + " ticks, expected 6 x the meter maximum " + plain);
            }
            ServerPlayer q = TestSupport.player(helper, "shieldfoci2");
            q.setData(TTAttachments.CASTER_COOLDOWN, 0L);
            BraceletApi.setCooldown(q, 0);
            TestSupport.grantResearch(q);
            TestSupport.grantAspects(q, 100);
            Vec3 at = helper.absoluteVec(new Vec3(5.5, 2.0, 5.5));
            q.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            wear(q, bracelet("thaumicbases:void", focusOf(node(TT, "extend", Map.of("level", 1),
                    node(TT, "aura", node(TC, "aegis", Map.of("duration", 2)))))));
            q.setItemInHand(InteractionHand.OFF_HAND, thaumiumShield());
            raise(q, 7);
            BraceletApi.press(q);
            long extended = (long) AegisCover.meterMax(q);
            if (plain < 150 || plain > 250) {
                problems.add("plain duration " + plain + " ticks, expected about 200 (2 x 5 s)");
            }
            if (extended <= plain) {
                problems.add("Extend did not lengthen the cover: " + extended + " vs " + plain);
            }
        } finally {
            GuardSync.coverTap = null;
        }
        finish(helper, "aegis cover duration", 2, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_forced_block_triggers_riposte(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", riposteFocus(2)));
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 4.5)));
        List<Float> hits = new ArrayList<>();
        var listener = watch(z, hits);
        try {
            BraceletApi.press(p);
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(TCEffects.AEGIS, 200));
            raise(p, 7);
            LivingShieldBlockEvent e = block(p, melee(helper, z), 4.0F, false);   // the shield alone would have missed this one
            if (!e.getBlocked() || hits.size() != 1) {
                problems.add("a block Aegis forced: blocked=" + e.getBlocked() + ", riposte releases " + hits.size() + ", expected 1");
            }
            if (Math.abs(e.shieldDamage() - 9.0F) > 0.01F) {
                problems.add("forced block with a riposte: shield damage " + e.shieldDamage() + ", expected double wear (8) plus 1");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        finish(helper, "forced block riposte", 2, problems);
    }

    // ------------------------------------------------------------------------------ the look's messages (cycle 2)

    /**
     * What clients are told (GuardSync) through arming, the Aegis, a forced block with its release, and the effect's end, and what
     * the client state (GuardFxState, no client class) makes of it: armed and warded, the flash and release eases, the halo and
     * ring alphas of docs/design/shield-foci-look.md, and that it empties itself.
     */
    @GameTest(batch = "shield_", template = "empty")
    public static void guard_look_messages(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", riposteFocus(2)));
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 4.5)));
        List<GuardFxPayload> sent = new ArrayList<>();
        long now = helper.getLevel().getGameTime();
        GuardFxState.clear();
        GuardSync.tap = m -> {
            if (m.entityId() == p.getId()) {
                sent.add(m);
            }
        };
        try {
            BraceletApi.press(p);
            if (sent.size() != 1 || sent.get(0).kind() != GuardFxPayload.ARMED || sent.get(0).charges() != 1 || sent.get(0).until() <= now) {
                problems.add("arming told clients " + sent + ", expected one ARMED with 1 charge and a later expiry");
            }
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(TCEffects.AEGIS, 200));
            if (sent.size() != 2 || sent.get(1).kind() != GuardFxPayload.AEGIS_ON || sent.get(1).until() != now + 200) {
                problems.add("the Aegis told clients " + sent + ", expected AEGIS_ON until " + (now + 200));
            }
            sent.forEach(m -> GuardFxState.apply(m, now));
            GuardFxState.State s = GuardFxState.get(p.getId());
            if (s == null || !s.armed(now) || !s.aegis(now) || s.aegis(now + 201)) {
                problems.add("client state after arming and Aegis: armed/warded wrong");
            } else {
                float halo = s.haloAlpha(now + 20);
                if (halo < 0.1F || halo > 0.3F) {
                    problems.add("armed halo alpha " + halo + " at rest, expected 0.1 to 0.3 (a faint rim beside the shell)");
                }
                if (s.haloAlpha(now) < s.haloAlpha(now + 32) + 0.2F) {
                    problems.add("the arming did not lift the halo: " + s.haloAlpha(now) + " against " + s.haloAlpha(now + 32) + " a breath later");
                }
                if (s.ringAlpha(now + 20, 4.0F) != 0.0F || s.ringAlpha(now + 20, 9.0F) < 0.4F || s.ringAlpha(now + 20, 9.0F) > 0.6F) {
                    problems.add("ring alpha: " + s.ringAlpha(now + 20, 4.0F) + " before blocking (expected 0), " + s.ringAlpha(now + 20, 9.0F) + " raised (expected 0.4 to 0.6)");
                }
            }
            if (s != null && (s.shellAlpha(now + 20) < 0.2F || s.shellAlpha(now + 20) > 0.45F || s.shellScale(now) != 0.6F || s.shellScale(now + 8) != 1.0F)) {
                problems.add("ward shell with one charge: alpha " + s.shellAlpha(now + 20) + " (expected 0.2 to 0.45), scale " + s.shellScale(now)
                        + " forming to " + s.shellScale(now + 8) + " (expected 0.6 to 1)");
            }
            if (GuardFxState.shellLayers(1) != 1 || GuardFxState.shellLayers(2) != 2 || GuardFxState.shellLayers(5) != 2
                    || GuardFxState.shellLayers(6) != 3 || GuardFxState.shellLayers(10) != 3) {
                problems.add("ward shell layers are not 1 / 2 (2 to 5 charges) / 3 (6 to 10)");
            }
            raise(p, 7);
            block(p, melee(helper, z), 4.0F, false);   // forced by the Aegis, then released
            if (sent.size() != 4 || sent.get(2).kind() != GuardFxPayload.AEGIS_BLOCK || sent.get(3).kind() != GuardFxPayload.RELEASED
                    || sent.get(3).charges() != 0) {
                problems.add("a forced block with a release told clients " + sent + ", expected AEGIS_BLOCK then RELEASED with 0 charges");
            } else {
                Vec3 to = z.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
                GuardFxPayload r = sent.get(3);
                if (to.dot(new Vec3(r.dx(), r.dy(), r.dz())) < 0.99) {
                    problems.add("the release points (" + r.dx() + ", " + r.dy() + ", " + r.dz() + "), not at the attacker " + to);
                }
                GuardFxState.apply(sent.get(2), now);
                GuardFxState.apply(r, now);
                if (s != null && (s.armed(now) || s.releaseEase(now) != 1.0F || s.releaseEase(now + 10) != 0.0F || s.haloAlpha(now) != 1.0F
                        || s.flashEase(now) != 1.0F || s.flashEase(now + 10) != 0.0F || s.haloAlpha(now + 11) != 0.0F
                        || s.shellAlpha(now) != 0.0F || s.burstScale(now) != 1.0F || Math.abs(s.burstScale(now + 10) - 1.6F) > 1.0E-4F)) {
                    problems.add("client state after the release: still armed, or the flash/release eases are not 1 falling to 0 in 10 ticks");
                }
            }
            p.removeEffect(TCEffects.AEGIS);
            if (sent.isEmpty() || sent.get(sent.size() - 1).kind() != GuardFxPayload.AEGIS_OFF) {
                problems.add("removing the Aegis did not tell clients AEGIS_OFF");
            } else {
                GuardFxState.apply(sent.get(sent.size() - 1), now);
                GuardFxState.prune(now + 11);
                if (!GuardFxState.isEmpty()) {
                    problems.add("the client state did not empty itself 11 ticks after the last cue");
                }
            }
        } finally {
            GuardSync.tap = null;
            GuardFxState.clear();
        }
        finish(helper, "guard look messages", 6, problems);
    }

    // ------------------------------------------------------------------------------ S5b-9 / S5b-10: Aegis needs a thaumic shield; Aura > Aegis is cover

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_refused_with_no_shield(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack bracelet = bracelet("thaumicbases:void", focusOf(node(TT, "self", node(TC, "aegis", Map.of("duration", 2)))));
        ServerPlayer p = shielded(helper, bracelet);
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        int before = totalVis(bracelet);
        BraceletApi.press(p);
        if (totalVis(bracelet) != before || p.hasEffect(TCEffects.AEGIS)) {
            problems.add("Aegis with an empty off hand was not refused (spent " + (before - totalVis(bracelet)) + ")");
        }
        finish(helper, "aegis no-shield refusal", 1, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_force_needs_a_thaumic_shield(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = shielded(helper, bracelet("thaumicbases:void", focusOf()));
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 4.5)));
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(TCEffects.AEGIS, 200));
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        raise(p, 7);
        if (block(p, melee(helper, z), 4.0F, false).getBlocked()) {
            problems.add("Aegis forced a block on a vanilla shield");
        }
        p.setItemInHand(InteractionHand.OFF_HAND, thaumiumShield());
        raise(p, 7);
        if (!block(p, melee(helper, z), 4.0F, false).getBlocked()) {
            problems.add("Aegis did not force a block on a thaumium shield");
        }
        finish(helper, "aegis force shield check", 2, problems);
    }

    private record Covered(ServerPlayer caster, ItemStack bracelet, ServerPlayer ally, Zombie attacker, Pig pig) {
    }

    /** A caster casting Aura (radius 4) > Aegis with a thaumium shield, a pig as the Aura's pick, and another player two blocks off. */
    private static Covered coverCast(GameTestHelper helper) {
        ItemStack bracelet = bracelet("thaumicbases:void", focusOf(node(TT, "aura", Map.of("radius", 4), node(TC, "aegis", Map.of("duration", 2)))));
        ServerPlayer p = shielded(helper, bracelet);
        Pig pig = EntityType.PIG.create(helper.getLevel());
        Vec3 at = p.position().add(1.5, 0.0, 0.0);
        pig.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        pig.setNoAi(true);
        helper.getLevel().addFreshEntity(pig);
        ServerPlayer ally = TestSupport.player(helper, "ally");
        ally.moveTo(p.getX() + 2.0, p.getY(), p.getZ(), 0.0F, 0.0F);
        Zombie z = zombie(helper, helper.absoluteVec(new Vec3(2.5, 2.0, 6.5)));
        raise(p, 7);
        BraceletApi.press(p);
        return new Covered(p, bracelet, ally, z, pig);
    }

    /**
     * Posts the incoming-damage event for one hit on {@code victim} (a fake player is invulnerable and never reaches it through
     * {@code hurt}) and returns the damage that would land: 4, or 0 when a listener cancelled it.
     */
    private static float hit(GameTestHelper helper, LivingEntity victim, LivingEntity attacker) {
        var event = new net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent(victim,
                new DamageContainer(melee(helper, attacker), 4.0F));
        NeoForge.EVENT_BUS.post(event);
        return event.isCanceled() ? 0.0F : 4.0F;
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_tanks_for_a_nearby_player(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<dev.movingcastle.thaumicconcilium.network.AegisCoverPayload> sent = new ArrayList<>();
        GuardSync.coverTap = sent::add;
        try {
            Covered c = coverCast(helper);
            if (sent.isEmpty() || sent.get(0).kind() != dev.movingcastle.thaumicconcilium.network.AegisCoverPayload.COVER
                    || !sent.get(0).active() || Math.abs(sent.get(0).radius() - 4.0F) > 0.01F) {
                problems.add("the cast sent " + sent + ", expected a COVER message, active, radius 4");
            }
            if (c.pig().hasEffect(TCEffects.AEGIS)) {
                problems.add("the picked pig got an Aegis effect");
            }
            raise(c.caster(), 7);
            int visBefore = totalVis(c.bracelet());
            int[] wear = {1, 1, 2, 3};
            int[] vis = {1, 1, 1, 1};
            for (int i = 0; i < wear.length; i++) {
                int damageBefore = c.caster().getOffhandItem().getDamageValue();
                float lost = hit(helper, c.ally(), c.attacker());
                int worn = c.caster().getOffhandItem().getDamageValue() - damageBefore;
                if (lost != 0.0F || worn != wear[i]) {
                    problems.add("tanked hit " + (i + 1) + ": ally lost " + lost + ", shield wore " + worn + ", expected 0 and " + wear[i]);
                }
            }
            if (totalVis(c.bracelet()) >= visBefore) {
                problems.add("tanking spent no vis");
            }
            if (AegisCover.count(c.caster()) != 4) {
                problems.add("count is " + AegisCover.count(c.caster()) + ", expected 4");
            }
            var last = sent.get(sent.size() - 1);
            if (last.kind() != dev.movingcastle.thaumicconcilium.network.AegisCoverPayload.TANK || last.k() != 4 || last.nextCost() != 5
                    || last.allyId() != c.ally().getId()) {
                problems.add("the last tank message was " + last + ", expected k 4, nextCost 5");
            }
            if (AegisCover.costOf(1) != 1 || AegisCover.costOf(2) != 1 || AegisCover.costOf(6) != 8 || AegisCover.visOf(1) != 1
                    || AegisCover.visOf(6) != 4) {
                problems.add("the cost curve is wrong: " + AegisCover.costOf(6) + " / " + AegisCover.visOf(6));
            }
        } finally {
            GuardSync.coverTap = null;
        }
        finish(helper, "aegis cover tanks", 6, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_limits(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Covered c = coverCast(helper);
        // lowered: the hit lands
        c.caster().stopUsingItem();
        if (hit(helper, c.ally(), c.attacker()) == 0.0F) {
            problems.add("covered while the caster's shield was lowered");
        }
        raise(c.caster(), 7);
        // beyond the radius
        c.ally().moveTo(c.caster().getX() + 6.0, c.caster().getY(), c.caster().getZ(), 0.0F, 0.0F);
        if (hit(helper, c.ally(), c.attacker()) == 0.0F) {
            problems.add("covered beyond the Aura's radius");
        }
        c.ally().moveTo(c.caster().getX() + 2.0, c.caster().getY(), c.caster().getZ(), 0.0F, 0.0F);
        // other mobs never covered
        if (hit(helper, c.pig(), c.attacker()) == 0.0F) {
            problems.add("a pig was covered");
        }
        // the caster is never covered by their own cover
        if (hit(helper, c.caster(), c.attacker()) == 0.0F) {
            problems.add("the caster was covered by their own cover");
        }
        // a pet the caster tamed is; another player's is not
        net.minecraft.world.entity.animal.Wolf mine = EntityType.WOLF.create(helper.getLevel());
        mine.moveTo(c.caster().getX() + 2.0, c.caster().getY(), c.caster().getZ() + 1.0, 0.0F, 0.0F);
        mine.setNoAi(true);
        mine.tame(c.caster());
        helper.getLevel().addFreshEntity(mine);
        net.minecraft.world.entity.animal.Wolf theirs = EntityType.WOLF.create(helper.getLevel());
        theirs.moveTo(c.caster().getX() + 2.0, c.caster().getY(), c.caster().getZ() - 1.0, 0.0F, 0.0F);
        theirs.setNoAi(true);
        theirs.tame(c.ally());
        helper.getLevel().addFreshEntity(theirs);
        if (hit(helper, mine, c.attacker()) != 0.0F) {
            problems.add("the caster's own pet was not covered");
        }
        if (hit(helper, theirs, c.attacker()) == 0.0F) {
            problems.add("another player's pet was covered");
        }
        // out of vis: not covered
        for (var primal : TTAspects.PRIMALS) {
            WandVisHelper.storeVis(c.bracelet(), primal, 0);
        }
        if (hit(helper, c.ally(), c.attacker()) == 0.0F) {
            problems.add("covered with no vis left");
        }
        finish(helper, "aegis cover limits", 8, problems);
    }

    @GameTest(batch = "shield_", template = "empty", timeoutTicks = 400)
    public static void aegis_cover_count_resets(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Covered c = coverCast(helper);
        raise(c.caster(), 7);
        hit(helper, c.ally(), c.attacker());
        hit(helper, c.ally(), c.attacker());
        hit(helper, c.ally(), c.attacker());
        if (AegisCover.count(c.caster()) != 3) {
            problems.add("count is " + AegisCover.count(c.caster()) + " after three hits, expected 3");
        }
        helper.runAfterDelay(105, () -> {
            raise(c.caster(), 7);
            if (AegisCover.count(c.caster()) != 0) {
                problems.add("the count did not reset after 100 ticks");
            }
            int before = c.caster().getOffhandItem().getDamageValue();
            float lost = hit(helper, c.ally(), c.attacker());
            int worn = c.caster().getOffhandItem().getDamageValue() - before;
            if (lost != 0.0F || worn != 1) {
                problems.add("after the reset: lost " + lost + ", shield wore " + worn + ", expected 0 and 1");
            }
            finish(helper, "aegis cover count reset", 3, problems);
        });
    }

    // ------------------------------------------------------------------------------ S5b-11: the cover is a buff with an up-time meter

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_refused_when_not_blocking(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack bracelet = bracelet("thaumicbases:void", focusOf(node(TT, "aura", node(TC, "aegis", Map.of("duration", 2)))));
        ServerPlayer p = shielded(helper, bracelet);
        int before = totalVis(bracelet);
        BraceletApi.press(p);   // shield held but not raised
        if (totalVis(bracelet) != before || AegisCover.active(p)) {
            problems.add("Aura > Aegis with the shield lowered was not refused (spent " + (before - totalVis(bracelet)) + ")");
        }
        finish(helper, "aegis cover needs a raised shield", 1, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_meter_math(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // raised: falls 1 per tick, never below 0
        if (AegisCover.meterAt(200, 0, true, 50, 200) != 150.0F || AegisCover.meterAt(200, 0, true, 500, 200) != 0.0F) {
            problems.add("raised drain is wrong");
        }
        // lowered at 80: holds 100 ticks, then 0.5 per tick, up to the maximum
        if (AegisCover.meterAt(80, 0, false, 100, 200) != 80.0F || AegisCover.meterAt(80, 0, false, 140, 200) != 100.0F
                || AegisCover.meterAt(80, 0, false, 1000, 200) != 200.0F) {
            problems.add("hold and refill are wrong: " + AegisCover.meterAt(80, 0, false, 100, 200) + " "
                    + AegisCover.meterAt(80, 0, false, 140, 200) + " " + AegisCover.meterAt(80, 0, false, 1000, 200));
        }
        // a lowered meter does not drain
        if (AegisCover.meterAt(80, 0, false, 50, 200) != 80.0F) {
            problems.add("a lowered meter changed in the hold");
        }
        finish(helper, "aegis meter math", 3, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_empty_meter_ends_the_buff(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<dev.movingcastle.thaumicconcilium.network.AegisCoverPayload> sent = new ArrayList<>();
        GuardSync.coverTap = sent::add;
        try {
            Covered c = coverCast(helper);
            ServerPlayer p = c.caster();
            raise(p, 7);
            AegisCover.setMeter(p, 0.0F);
            if (hit(helper, c.ally(), c.attacker()) == 0.0F) {
                problems.add("a hit was covered with an empty meter");
            }
            AegisCover.setMeter(p, 50.0F);
            long now = p.level().getGameTime();
            AegisCover.tick(now + 10, p.getUUID());
            if (!AegisCover.active(p)) {
                problems.add("the buff ended with the meter at 40");
            }
            AegisCover.tick(now + 80, p.getUUID());   // raised the whole time: the meter ran out
            if (AegisCover.active(p) || sent.stream().noneMatch(m -> m.kind() == dev.movingcastle.thaumicconcilium.network.AegisCoverPayload.COVER && !m.active())) {
                problems.add("the buff did not end, or sent no inactive COVER, when the meter ran out");
            }
            // spent: the next cast is refused before vis
            p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
            BraceletApi.setCooldown(p, 0);
            raise(p, 7);
            int before = totalVis(c.bracelet());
            BraceletApi.press(p);
            if (totalVis(c.bracelet()) != before || AegisCover.active(p)) {
                problems.add("Aegis was cast with a spent meter");
            }
        } finally {
            GuardSync.coverTap = null;
        }
        finish(helper, "aegis empty meter", 4, problems);
    }

    @GameTest(batch = "shield_", template = "empty")
    public static void aegis_cover_lifetime_ends_it_and_recast_keeps_the_meter(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<dev.movingcastle.thaumicconcilium.network.AegisCoverPayload> sent = new ArrayList<>();
        GuardSync.coverTap = sent::add;
        try {
            Covered c = coverCast(helper);
            ServerPlayer p = c.caster();
            raise(p, 7);
            AegisCover.setMeter(p, 120.0F);
            AegisCover.start(p, 4.0, 200);   // a recast
            float kept = AegisCover.meter(p);
            if (kept < 118.0F || kept > 120.0F) {
                problems.add("a recast did not keep the meter: " + kept);
            }
            AegisCover.tick(AegisCover.until(p) + 1, p.getUUID());
            if (AegisCover.active(p) || sent.stream().noneMatch(m -> m.kind() == dev.movingcastle.thaumicconcilium.network.AegisCoverPayload.COVER && !m.active())) {
                problems.add("the lifetime did not end the buff");
            }
            if (AegisCover.meter(p) < 0.0F) {
                problems.add("the meter did not survive the buff");
            }
            if (sent.stream().noneMatch(m -> m.kind() == dev.movingcastle.thaumicconcilium.network.AegisCoverPayload.METER)) {
                problems.add("no aegisMeter message was sent");
            }
        } finally {
            GuardSync.coverTap = null;
        }
        finish(helper, "aegis lifetime and recast", 4, problems);
    }
}
