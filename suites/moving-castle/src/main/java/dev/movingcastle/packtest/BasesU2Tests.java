package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.items.RechargeAccess;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.event.SpellCastEvent;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.spell.casting.SpellCasting;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttachments;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import dev.movingcastle.thaumicbases.item.UkuleleItem;
import dev.movingcastle.thaumicbases.registry.TBItems;
import dev.movingcastle.thaumicbases.ukulele.UkuleleCasting;
import dev.movingcastle.thaumicbases.ukulele.UkuleleStance;
import dev.movingcastle.thaumicbases.ukulele.UkuleleVariant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases U-2 part 1: the ukulele stance, playing a song from the strumming bracelet's focus, the song gate, the battery and the
 * song discount, one ukulele. Batch {@code bases_u2_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesU2Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";

    private BasesU2Tests() {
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

    private static Spell spell(CastStyle style, SpellNode... children) {
        return new Spell(style, new SpellNode(Spell.ORIGIN, Optional.empty(), java.util.Map.of(), List.of(children)));
    }

    private static ItemStack focus(Spell spell) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, spell);
        return focus;
    }

    private static ItemStack bracelet(ItemStack focus) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(NS, "iron_bracelet")));
        WandVisHelper.fill(stack);
        if (!focus.isEmpty()) {
            ((CastingBracelet) stack.getItem()).socketFocus(stack, focus);
        }
        return stack;
    }

    private static ItemStack fullUkulele() {
        ItemStack stack = new ItemStack(TBItems.UKULELE.get());
        RechargeAccess.addVis(stack, UkuleleVariant.CAPACITY);
        return stack;
    }

    private static ServerPlayer player(GameTestHelper helper, String prefix) {
        ServerPlayer p = TestSupport.player(helper, prefix);
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        p.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        p.setData(dev.movingcastle.thaumicbases.registry.TBAttachments.BRACELET_COOLDOWN, 0L);
        TestSupport.grantResearch(p);
        TestSupport.grantAspects(p, 100);
        return p;
    }

    /** Bracelet main hand, ukulele off hand, playing. */
    private static void stance(ServerPlayer p, ItemStack bracelet, ItemStack ukulele) {
        p.setItemInHand(InteractionHand.MAIN_HAND, bracelet);
        p.setItemInHand(InteractionHand.OFF_HAND, ukulele);
        p.startUsingItem(InteractionHand.OFF_HAND);
    }

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (ResourceKey<IAspect> primal : com.leclowndu93150.thaumaturge.api.aspect.TTAspects.PRIMALS) {
            sum += WandVisHelper.getVis(wand, primal);
        }
        return sum;
    }

    /** The stance applies only with a bracelet in the main hand and the ukulele in the off hand. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_stance_applies(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2sa");
        ItemStack b = bracelet(ItemStack.EMPTY);
        p.setItemInHand(InteractionHand.MAIN_HAND, b);
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        expect(problems, !UkuleleStance.inStance(p) && !BraceletApi.inStance(p), "stance without a ukulele");
        p.setItemInHand(InteractionHand.OFF_HAND, fullUkulele());
        expect(problems, UkuleleStance.inStance(p) && BraceletApi.inStance(p), "no stance with bracelet main and ukulele off");
        expect(problems, !UkuleleStance.isPlaying(p), "playing before use");
        p.startUsingItem(InteractionHand.OFF_HAND);
        expect(problems, UkuleleStance.isPlaying(p), "not playing while using the ukulele");
        p.setItemInHand(InteractionHand.MAIN_HAND, fullUkulele());
        p.setItemInHand(InteractionHand.OFF_HAND, bracelet(ItemStack.EMPTY));
        expect(problems, !UkuleleStance.inStance(p), "stance with the hands swapped");
        expect(problems, UkuleleStance.strummingArm(p) == p.getMainArm() && UkuleleStance.frettingArm(p) == p.getMainArm().getOpposite(), "arms");
        TestSupport.done(helper, problems);
    }

    /** songsOf, currentSong, isSong. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_songs_of(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2so");
        ItemStack f = focus(spell(CastStyle.INSTANT, node(TT, "self", node(NS, "song_growth")), node(TT, "touch", node(NS, "song_love"), node(NS, "song_growth"))));
        List<UkuleleVariant> songs = UkuleleStance.songsOf(f);
        expect(problems, songs.equals(List.of(UkuleleVariant.GROWTH, UkuleleVariant.LOVE)), "songsOf " + songs);
        expect(problems, UkuleleStance.songsOf(ItemStack.EMPTY).isEmpty() && UkuleleStance.songsOf(focus(spell(CastStyle.INSTANT, node(TT, "self")))).isEmpty(), "songs in a plain focus");
        expect(problems, UkuleleStance.isSong(ResourceLocation.fromNamespaceAndPath(NS, "song_electric")) && !UkuleleStance.isSong(ResourceLocation.fromNamespaceAndPath(NS, "drain"))
                && !UkuleleStance.isSong(ResourceLocation.fromNamespaceAndPath(TT, "song_electric")), "isSong");
        p.setItemInHand(InteractionHand.MAIN_HAND, bracelet(f));
        expect(problems, UkuleleStance.currentSong(p) == UkuleleVariant.GROWTH, "currentSong " + UkuleleStance.currentSong(p));
        p.setItemInHand(InteractionHand.MAIN_HAND, bracelet(focus(spell(CastStyle.INSTANT, node(TT, "self")))));
        expect(problems, UkuleleStance.currentSong(p) == UkuleleVariant.SIMPLE, "currentSong without a song");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        expect(problems, UkuleleStance.currentSong(p) == UkuleleVariant.SIMPLE && UkuleleStance.strummingBracelet(p).isEmpty(), "no bracelet");
        TestSupport.done(helper, problems);
    }

    /** Plain play: a growth song in the strumming bracelet's focus grows a plant and pays from the ukulele; nothing without a bracelet. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_plain_play(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2pp");
        BlockPos wart = BlockPos.containing(p.position()).east();
        level.setBlockAndUpdate(wart, Blocks.NETHER_WART.defaultBlockState());
        ItemStack uke = fullUkulele();
        stance(p, bracelet(focus(spell(CastStyle.INSTANT, node(TT, "self", node(NS, "song_growth"))))), uke);
        int pulses = 0;
        for (; pulses < 300 && level.getBlockState(wart).getValue(NetherWartBlock.AGE) == 0; pulses++) {
            UkuleleItem.play(level, p, uke, 10);
        }
        expect(problems, level.getBlockState(wart).getValue(NetherWartBlock.AGE) > 0, "the plant did not grow in 300 pulses");
        expect(problems, RechargeAccess.storedVis(uke) == 300 - pulses, "paid " + (300 - RechargeAccess.storedVis(uke)) + " for " + pulses + " pulses");
        // no bracelet in the main hand: music only
        level.setBlockAndUpdate(wart, Blocks.NETHER_WART.defaultBlockState());
        ItemStack uke2 = fullUkulele();
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        for (int i = 0; i < 100; i++) {
            UkuleleItem.play(level, p, uke2, 10);
        }
        expect(problems, level.getBlockState(wart).getValue(NetherWartBlock.AGE) == 0 && RechargeAccess.storedVis(uke2) == 300, "play without a bracelet did something");
        // a bracelet whose focus has no song: nothing either
        p.setItemInHand(InteractionHand.MAIN_HAND, bracelet(focus(spell(CastStyle.INSTANT, node(TT, "self")))));
        for (int i = 0; i < 100; i++) {
            UkuleleItem.play(level, p, uke2, 10);
        }
        expect(problems, RechargeAccess.storedVis(uke2) == 300, "play with a song-less focus paid");
        level.setBlockAndUpdate(wart, Blocks.AIR.defaultBlockState());
        TestSupport.done(helper, problems);
    }

    /** The gate: a wand cast of a song spell by a player who is not playing is cancelled and costs nothing; playing, it casts and costs. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_gate(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2g");
        ItemStack f = focus(spell(CastStyle.INSTANT, node(TT, "self", node(NS, "song_knowledge"))));
        ItemStack wand = TestSupport.fullWand();
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        int before = totalVis(wand);
        int xp = p.totalExperience;
        SpellCasting.use(p.level(), p, InteractionHand.MAIN_HAND, wand, f);
        expect(problems, totalVis(wand) == before && p.totalExperience == xp, "a song cast went through without playing: vis " + (before - totalVis(wand)));
        SpellCastEvent.Pre pre = new SpellCastEvent.Pre(p, f, Spells.spellOf(f), 1.0F, 5.0F);
        NeoForge.EVENT_BUS.post(pre);
        expect(problems, pre.isCanceled(), "the Pre event was not cancelled");
        p.setData(TTAttachments.CASTER_COOLDOWN, 0L);
        p.setData(dev.movingcastle.thaumicbases.registry.TBAttachments.BRACELET_COOLDOWN, 0L);
        p.setItemInHand(InteractionHand.OFF_HAND, fullUkulele());
        p.startUsingItem(InteractionHand.OFF_HAND);
        SpellCasting.use(p.level(), p, InteractionHand.MAIN_HAND, wand, f);
        ItemStack uke = p.getOffhandItem();
        expect(problems, RechargeAccess.storedVis(uke) < 300 && totalVis(wand) == before, "playing: the ukulele should pay a wand cast, store " + RechargeAccess.storedVis(uke));
        // a spell with no song is never gated
        ItemStack plain = focus(spell(CastStyle.INSTANT, node(TT, "self")));
        p.stopUsingItem();
        SpellCastEvent.Pre pre2 = new SpellCastEvent.Pre(p, plain, Spells.spellOf(plain), 1.0F, 5.0F);
        NeoForge.EVENT_BUS.post(pre2);
        expect(problems, !pre2.isCanceled(), "a song-less spell was cancelled");
        TestSupport.done(helper, problems);
    }

    /** The battery and the discount: the ukulele pays first, and the song share of the cost is discounted by a quarter. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_battery_discount(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2bd");
        Spell mixed = spell(CastStyle.INSTANT, node(TT, "self", node(NS, "song_knowledge")));
        Spell only = spell(CastStyle.INSTANT, node(NS, "song_electric"));
        float shareMixed = UkuleleCasting.songShare(mixed, p.level().registryAccess());
        float shareOnly = UkuleleCasting.songShare(only, p.level().registryAccess());
        expect(problems, shareMixed > 0.0F && shareMixed < 1.0F && Math.abs(shareOnly - 1.0F) < 1e-4F, "shares " + shareMixed + " " + shareOnly);
        ItemStack uke = fullUkulele();
        stance(p, bracelet(ItemStack.EMPTY), uke);
        SpellCastEvent.Pre pre = new SpellCastEvent.Pre(p, ItemStack.EMPTY, mixed, 1.0F, 10.0F);
        NeoForge.EVENT_BUS.post(pre);
        int expected = (int) Math.ceil(10.0F * (1.0F - UkuleleCasting.SONG_DISCOUNT * shareMixed));
        expect(problems, 300 - RechargeAccess.storedVis(uke) == expected, "the ukulele paid " + (300 - RechargeAccess.storedVis(uke)) + ", expected " + expected);
        expect(problems, pre.visCost() == 0.0F, "the bracelet still pays " + pre.visCost());
        // a nearly empty ukulele pays what it has; the bracelet pays the rest of the discounted cost
        ItemStack low = new ItemStack(TBItems.UKULELE.get());
        RechargeAccess.addVis(low, 3);
        p.stopUsingItem();
        p.setItemInHand(InteractionHand.OFF_HAND, low);
        p.startUsingItem(InteractionHand.OFF_HAND);
        float cost = 10.0F * (1.0F - UkuleleCasting.SONG_DISCOUNT * shareMixed);
        SpellCastEvent.Pre pre2 = new SpellCastEvent.Pre(p, ItemStack.EMPTY, mixed, 1.0F, 10.0F);
        NeoForge.EVENT_BUS.post(pre2);
        expect(problems, RechargeAccess.storedVis(low) == 0 && Math.abs(pre2.visCost() - (cost - 3.0F)) < 1e-3F, "partial: store " + RechargeAccess.storedVis(low) + ", rest " + pre2.visCost());
        // an empty ukulele: no discount, no payment
        SpellCastEvent.Pre pre3 = new SpellCastEvent.Pre(p, ItemStack.EMPTY, mixed, 1.0F, 10.0F);
        NeoForge.EVENT_BUS.post(pre3);
        expect(problems, pre3.visCost() == 10.0F, "an empty ukulele changed the cost to " + pre3.visCost());
        TestSupport.done(helper, problems);
    }

    /** A stance cast while playing pays from the ukulele first: the bracelet's own vis is untouched. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_stance_cast(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2sc");
        ItemStack b = bracelet(focus(spell(CastStyle.INSTANT, node(TT, "self", node(NS, "song_knowledge")))));
        ItemStack uke = fullUkulele();
        stance(p, b, uke);
        int before = totalVis(b);
        BraceletApi.press(p);
        expect(problems, RechargeAccess.storedVis(uke) < 300, "the ukulele paid nothing");
        expect(problems, totalVis(b) == before, "the bracelet paid " + (before - totalVis(b)));
        TestSupport.done(helper, problems);
    }

    /** A charged focus is refused in the stance while playing, and allowed when not playing. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_charged_refused(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2cr");
        ItemStack charged = focus(spell(CastStyle.CHARGED, node(TT, "self", node(NS, "song_knowledge"))));
        ItemStack instant = focus(spell(CastStyle.INSTANT, node(TT, "self", node(NS, "song_knowledge"))));
        stance(p, bracelet(charged), fullUkulele());
        expect(problems, !UkuleleStance.STANCE.allow(p, charged), "a charged cast was allowed while playing");
        expect(problems, UkuleleStance.STANCE.allow(p, instant), "an instant cast was refused while playing");
        p.stopUsingItem();
        expect(problems, UkuleleStance.STANCE.allow(p, charged), "a charged cast was refused while not playing");
        TestSupport.done(helper, problems);
    }

    /** One ukulele: the variant items are gone. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_one_ukulele(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (UkuleleVariant v : UkuleleVariant.values()) {
            boolean present = BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(NS, v.itemPath()));
            expect(problems, present == (v == UkuleleVariant.SIMPLE), v.itemPath() + " registered: " + present);
        }
        TestSupport.done(helper, problems);
    }

    // ---- part 2: the graft

    private static List<String> parts(SpellNode n) {
        List<String> out = new ArrayList<>();
        n.forEach(x -> out.add(x.part().location().getPath()));
        return out;
    }

    private static void wear(ServerPlayer player, ItemStack bracelet) {
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).flatMap(inv -> inv.getStacksHandler("bracelet"))
                .orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("players have no Curios bracelet slot"))
                .getStacks().setStackInSlot(0, bracelet);
    }

    /** A 7x7 stone floor with air above, 150 blocks over the test slot (the slot's walls would stop a ray); the player stands on it facing +z. */
    private static void arena(GameTestHelper helper, ServerPlayer p) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(2, 151, 2));
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlock(centre.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), 18);
                for (int dy = 1; dy <= 6; dy++) {
                    level.setBlock(centre.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 18);
                }
            }
        }
        p.moveTo(centre.getX() + 0.5D, centre.getY() + 1.0D, centre.getZ() - 2.5D, 0.0F, 0.0F);
    }

    private static boolean onCooldown(ServerPlayer p, ItemStack bracelet) {
        return BraceletApi.onCooldown(p) && !p.getCooldowns().isOnCooldown(bracelet.getItem());   // U-3: V sets no vanilla item cooldown
    }

    private static void emptyVis(ItemStack wand) {
        for (ResourceKey<IAspect> primal : com.leclowndu93150.thaumaturge.api.aspect.TTAspects.PRIMALS) {
            WandVisHelper.storeVis(wand, primal, 0);
        }
    }

    /** build: the headstock's delivery and modifiers stay, its effects go, the strumming effects (with subtrees) hang under the delivery end. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_graft_build(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var reg = helper.getLevel().registryAccess();
        Spell head = spell(CastStyle.CHANNELED, node(TT, "bolt", node(TT, "fire")));
        Spell strum = spell(CastStyle.INSTANT, node(TT, "self", node(TT, "frost"), node(NS, "song_calming")));
        Spell g = dev.movingcastle.thaumicbases.ukulele.UkuleleGraft.build(head, strum, reg);
        expect(problems, g != null && g.style() == CastStyle.CHANNELED, "no graft or wrong style");
        if (g != null) {
            expect(problems, parts(g.root()).equals(List.of("origin", "bolt", "frost", "song_calming")), "graft tree " + parts(g.root()));
        }
        // modifier above the headstock effect stays above the strumming effects
        Spell headMod = spell(CastStyle.INSTANT, node(TT, "bolt", node(TT, "amplify", node(TT, "fire"))));
        Spell g2 = dev.movingcastle.thaumicbases.ukulele.UkuleleGraft.build(headMod, strum, reg);
        expect(problems, g2 != null && parts(g2.root()).equals(List.of("origin", "bolt", "amplify", "frost", "song_calming")), "modifier graft " + (g2 == null ? "null" : parts(g2.root())));
        // no delivery in the headstock spell
        expect(problems, dev.movingcastle.thaumicbases.ukulele.UkuleleGraft.build(spell(CastStyle.INSTANT, node(TT, "fire")), strum, reg) == null, "headstock without a delivery gave a graft");
        // no effect in the strumming spell
        expect(problems, dev.movingcastle.thaumicbases.ukulele.UkuleleGraft.build(head, spell(CastStyle.INSTANT, node(TT, "self")), reg) == null, "strumming without an effect gave a graft");
        // the strumming deliveries are ignored (no second self, no touch)
        Spell strum2 = spell(CastStyle.INSTANT, node(TT, "touch", node(TT, "frost")), node(TT, "self", node(NS, "song_calming")));
        Spell g3 = dev.movingcastle.thaumicbases.ukulele.UkuleleGraft.build(head, strum2, reg);
        expect(problems, g3 != null && parts(g3.root()).equals(List.of("origin", "bolt", "frost", "song_calming")), "strumming deliveries leaked " + (g3 == null ? "null" : parts(g3.root())));
        TestSupport.done(helper, problems);
    }

    /** A played instant graft (headstock bolt + fire, strumming song_electric) hurts a zombie in front, pays from the ukulele, sets the cooldown on the main-hand bracelet. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_graft_cast(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2gc");
        arena(helper, p);
        wear(p, bracelet(focus(spell(CastStyle.INSTANT, node(TT, "bolt", node(TT, "fire"))))));
        ItemStack b = bracelet(focus(spell(CastStyle.INSTANT, node(NS, "song_electric"))));
        ItemStack uke = fullUkulele();
        stance(p, b, uke);
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        z.setPos(p.getX(), p.getY(), p.getZ() + 3.0D);
        z.setNoAi(true);
        z.setHealth(20.0F);
        level.addFreshEntity(z);
        int before = totalVis(b);
        BraceletApi.press(p);
        expect(problems, RechargeAccess.storedVis(uke) < 300, "the ukulele paid nothing");
        expect(problems, totalVis(b) == before, "the bracelet paid " + (before - totalVis(b)));
        expect(problems, onCooldown(p, b), "no cooldown on the main-hand bracelet");
        helper.runAfterDelay(10, () -> {
            expect(problems, z.getHealth() < 19.0F, "the zombie was not hurt: " + z.getHealth() + " (zombie at " + z.position() + ", player " + p.position() + ")");
            z.discard();
            TestSupport.done(helper, problems);
        });
    }

    /** A charged headstock spell is refused, nothing is paid and nothing is cast. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_graft_charged_refused(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2gr");
        arena(helper, p);
        wear(p, bracelet(focus(spell(CastStyle.CHARGED, node(TT, "bolt", node(TT, "fire"))))));
        ItemStack b = bracelet(focus(spell(CastStyle.INSTANT, node(NS, "song_electric"))));
        ItemStack uke = fullUkulele();
        stance(p, b, uke);
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        z.setPos(p.getX(), p.getY(), p.getZ() + 3.0D);
        z.setNoAi(true);
        z.setHealth(20.0F);
        level.addFreshEntity(z);
        int before = totalVis(b);
        BraceletApi.press(p);
        expect(problems, z.getHealth() == 20.0F, "a refused graft hurt the zombie");
        expect(problems, RechargeAccess.storedVis(uke) == 300 && totalVis(b) == before, "a refused graft paid");
        expect(problems, !onCooldown(p, b), "a refused graft set a cooldown");
        z.discard();
        TestSupport.done(helper, problems);
    }

    /** Not playing: the stance has no override and a plain stance cast pays from the bracelet; playing it does. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_override_only_while_playing(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2ov");
        ItemStack b = bracelet(focus(spell(CastStyle.INSTANT, node(TT, "self", node(TT, "heal")))));
        ItemStack uke = fullUkulele();
        p.setItemInHand(InteractionHand.MAIN_HAND, b);
        p.setItemInHand(InteractionHand.OFF_HAND, uke);
        expect(problems, UkuleleStance.STANCE.override(p, b) == null, "an override while not playing");
        p.setHealth(10.0F);
        int before = totalVis(b);
        BraceletApi.press(p);
        expect(problems, totalVis(b) < before && RechargeAccess.storedVis(uke) == 300, "plain stance cast paid wrong: bracelet " + (before - totalVis(b)) + ", ukulele " + (300 - RechargeAccess.storedVis(uke)));
        expect(problems, p.getHealth() > 10.0F, "the plain cast did not heal");
        p.startUsingItem(InteractionHand.OFF_HAND);
        expect(problems, UkuleleStance.STANCE.override(p, b) != null, "no override while playing");
        TestSupport.done(helper, problems);
    }

    /** Playing with no headstock and a bracelet with no vis: the strumming focus casts its own spell, paid by the ukulele. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_own_spell_paid_by_ukulele(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2ow");
        ItemStack b = bracelet(focus(spell(CastStyle.INSTANT, node(TT, "self", node(TT, "heal")))));
        emptyVis(b);
        ItemStack uke = fullUkulele();
        stance(p, b, uke);
        p.setHealth(10.0F);
        BraceletApi.press(p);
        expect(problems, p.getHealth() > 10.0F, "the cast did not happen");
        expect(problems, RechargeAccess.storedVis(uke) < 300, "the ukulele paid nothing");
        expect(problems, totalVis(b) == 0, "the bracelet paid " + totalVis(b));
        expect(problems, onCooldown(p, b), "no cooldown on the main-hand bracelet");
        TestSupport.done(helper, problems);
    }

    // ---- part 3: channel end, from the tip, the QA command

    private static Spell beamSpell() {
        return spell(CastStyle.CHANNELED, node(TT, "beam", node(TT, "fire")));
    }

    /** A channel graft ends (not active) when the cast is cancelled, as a focus change does. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_graft_cancel_ends(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2ce");
        arena(helper, p);
        wear(p, bracelet(focus(beamSpell())));
        ItemStack b = bracelet(focus(spell(CastStyle.INSTANT, node(NS, "song_electric"))));
        stance(p, b, fullUkulele());
        BraceletApi.press(p);
        expect(problems, dev.movingcastle.thaumicbases.ukulele.UkuleleGraftCast.active(p), "the channel did not start");
        dev.movingcastle.thaumicbases.bracelet.BraceletCasting.cancel(p);
        expect(problems, !dev.movingcastle.thaumicbases.ukulele.UkuleleGraftCast.active(p), "the channel stayed active after cancel");
        TestSupport.done(helper, problems);
    }

    /** A channel graft ends within a tick of playing stopping. */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_graft_stop_playing_ends(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2sp");
        arena(helper, p);
        wear(p, bracelet(focus(beamSpell())));
        ItemStack b = bracelet(focus(spell(CastStyle.INSTANT, node(NS, "song_electric"))));
        stance(p, b, fullUkulele());
        BraceletApi.press(p);
        expect(problems, dev.movingcastle.thaumicbases.ukulele.UkuleleGraftCast.active(p), "the channel did not start");
        p.stopUsingItem();
        p.doTick();   // the test player is not in the level's player list, so nothing ticks it
        helper.runAfterDelay(3, () -> {
            expect(problems, !dev.movingcastle.thaumicbases.ukulele.UkuleleGraftCast.active(p), "the channel stayed active after playing stopped");
            TestSupport.done(helper, problems);
        });
    }

    /** The graft target starts at the headstock tip and heads for what the eye ray hits (a mob 6 blocks ahead). */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_graft_from_tip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2ft");
        arena(helper, p);
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        z.setPos(p.getX(), p.getY(), p.getZ() + 6.0D);
        z.setNoAi(true);
        level.addFreshEntity(z);
        Vec3 eye = dev.movingcastle.thaumicbases.ukulele.UkuleleHeadstock.origin(p, 1.0F);
        Vec3 look = dev.movingcastle.thaumicbases.ukulele.UkuleleHeadstock.direction(p, 1.0F).normalize();
        var hit = z.getBoundingBox().inflate(0.3D).clip(eye, eye.add(look.scale(64.0D)));
        expect(problems, hit.isPresent(), "the test ray misses the mob");
        var target = dev.movingcastle.thaumicbases.ukulele.UkuleleGraftCast.graftTarget(p);
        Vec3 tip = dev.movingcastle.thaumicbases.ukulele.UkuleleFrame.tip(p, 1.0F);
        expect(problems, target.position().distanceTo(tip) < 0.05D, "position " + target.position() + " is not the tip " + tip);
        if (hit.isPresent()) {
            Vec3 want = hit.get().subtract(tip).normalize();
            expect(problems, target.direction().distanceTo(want) < 0.05D, "direction " + target.direction() + " wanted " + want);
        }
        z.discard();
        TestSupport.done(helper, problems);
    }

    /** The QA command kits the player and starts playing; press makes the graft (the zombie ahead is hurt). */
    @GameTest(batch = "bases_u2_", template = "empty")
    public static void bases_u2_qa_command(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer p = player(helper, "u2qa");
        arena(helper, p);
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        z.setPos(p.getX(), p.getY(), p.getZ() + 3.0D);
        z.setNoAi(true);
        z.setHealth(20.0F);
        level.addFreshEntity(z);
        var server = level.getServer();
        var source = p.createCommandSourceStack().withPermission(2);
        server.getCommands().performPrefixedCommand(source, "thaumicbases qa ukulele instant");
        expect(problems, UkuleleStance.inStance(p) && UkuleleStance.isPlaying(p), "not playing after the command");
        expect(problems, RechargeAccess.storedVis(p.getOffhandItem()) == 300, "ukulele not charged");
        server.getCommands().performPrefixedCommand(source, "thaumicbases qa ukulele press");
        expect(problems, RechargeAccess.storedVis(p.getOffhandItem()) < 300, "the press paid nothing");
        helper.runAfterDelay(10, () -> {
            expect(problems, z.getHealth() < 19.0F, "the zombie was not hurt: " + z.getHealth());
            z.discard();
            server.getCommands().performPrefixedCommand(source, "thaumicbases qa ukulele stop");
            expect(problems, !UkuleleStance.isPlaying(p), "still playing after stop");
            TestSupport.done(helper, problems);
        });
    }
}
