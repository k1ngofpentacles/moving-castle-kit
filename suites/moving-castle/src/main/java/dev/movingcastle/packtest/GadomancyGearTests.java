package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionRunicAugmentRecipe;
import com.leclowndu93150.thaumaturge.content.research.PlayerKnowledge;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTItemTags;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import com.mojang.serialization.JsonOps;
import dev.movingcastle.gadomancy.familiar.EtherealFamiliarItem;
import dev.movingcastle.gadomancy.familiar.FamiliarAugment;
import dev.movingcastle.gadomancy.familiar.FamiliarAugments;
import dev.movingcastle.gadomancy.familiar.FamiliarBolts;
import dev.movingcastle.gadomancy.familiar.FamiliarController;
import dev.movingcastle.gadomancy.familiar.FamiliarEvents;
import dev.movingcastle.gadomancy.registry.GDataComponents;
import dev.movingcastle.gadomancy.registry.GItems;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;

/**
 * G5-1: the Ethereal Familiar (item and server combat). Numbers, the augment rules, the equip gate, the necklace slot without the runic
 * shielding route, targets (range cube, line of sight, hostile only), damage credit, the elements, the vis rules and the one-in-three
 * payment. Batch {@code gadomancy_gear} (no mobs) and one batch per combat scenario (a familiar's cube reaches into a neighbouring
 * test's mobs when two tests of one batch stand close): {@code gadomancy_gear_<scenario>}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyGearTests {
    private static final String NUMBERS = "gadomancy_gear";
    private static final float EPS = 0.002F;
    private static final double BIG_HEALTH = 1000.0;

    private GadomancyGearTests() {
    }

    // ------------------------------------------------------------------ helpers

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    /** A stone floor (radius r) one block below the position. */
    private static void floor(ServerLevel level, BlockPos pos, int r) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                level.setBlock(pos.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
    }

    /** Removes the floor and anything built above it (up to {@code up} blocks) around the position. */
    private static void clearArena(ServerLevel level, BlockPos pos, int r, int up) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -4; dy <= up; dy++) {
                    level.setBlock(pos.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
    }

    private static void learn(ServerPlayer player) {
        PlayerKnowledge knowledge = (PlayerKnowledge) PlayerResearchAccess.of(player);
        knowledge.learn(EtherealFamiliarItem.RESEARCH);
        knowledge.markComplete(EtherealFamiliarItem.RESEARCH);
    }

    /** A wearer (research done) standing at the block's centre. */
    private static ServerPlayer wearer(GameTestHelper helper, BlockPos pos, boolean creative) {
        ServerPlayer player = TestSupport.player(helper, "fam");
        learn(player);
        player.setGameMode(creative ? GameType.CREATIVE : GameType.SURVIVAL);
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        FamiliarController.drop(player.getUUID());
        setAura(helper.getLevel(), pos, 20.0F);
        return player;
    }

    private static <T extends Mob> T hostile(ServerLevel level, EntityType<T> type, double x, double y, double z) {
        T mob = type.create(level);
        mob.moveTo(x, y, z, 0.0F, 0.0F);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(BIG_HEALTH);
        mob.setHealth((float) BIG_HEALTH);
        level.addFreshEntity(mob);
        return mob;
    }

    /** The test target (a spider: hostile, burns not, takes magic damage; but it is immune to poison, see {@link #creeper}). */
    /** Sets the chunk aura's vis at the position to about {@code amount} (drains it, then adds). */
    private static void setAura(ServerLevel level, BlockPos pos, float amount) {
        float have = AuraHelper.getVis(level, pos);
        if (have > 0.0F) {
            AuraHelper.drainVis(level, pos, have, false);
        }
        if (amount > 0.0F) {
            AuraHelper.addVis(level, pos, amount);
        }
    }

    private static Spider spider(ServerLevel level, double x, double y, double z) {
        return hostile(level, EntityType.SPIDER, x, y, z);
    }

    /** A hostile mob that poison works on (spiders are immune to it). */
    private static net.minecraft.world.entity.monster.Creeper creeper(ServerLevel level, double x, double y, double z) {
        return hostile(level, EntityType.CREEPER, x, y, z);
    }

    private static float taken(LivingEntity mob) {
        return mob.getMaxHealth() - mob.getHealth();
    }

    private static ItemStack emptyWand() {
        return ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
    }

    /** One attempt, as if the cooldown had run out. */
    private static void attempt(ServerPlayer player, ItemStack familiar) {
        FamiliarController controller = FamiliarController.of(player);
        controller.setCooldown(0);
        controller.tick(player, familiar);
    }

    private static Map<ResourceKey<IAspect>, Integer> cost(Object... pairs) {
        Map<ResourceKey<IAspect>, Integer> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            @SuppressWarnings("unchecked")
            ResourceKey<IAspect> key = (ResourceKey<IAspect>) pairs[i];
            map.put(key, (Integer) pairs[i + 1]);
        }
        return map;
    }

    /** What the host takes from this wand for these base centivis (a payment on a copy), per primal. */
    private static Map<ResourceKey<IAspect>, Integer> scaled(ItemStack wand, ServerPlayer player, Map<ResourceKey<IAspect>, Integer> base) {
        ItemStack copy = wand.copy();
        WandVisHelper.payCosts(copy, player, base, true, true);
        Map<ResourceKey<IAspect>, Integer> lost = new HashMap<>();
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            int diff = WandVisHelper.getVis(wand, primal) - WandVisHelper.getVis(copy, primal);
            if (diff != 0) {
                lost.put(primal, diff);
            }
        }
        return lost;
    }

    private static Map<ResourceKey<IAspect>, Integer> vis(ItemStack wand) {
        Map<ResourceKey<IAspect>, Integer> map = new HashMap<>();
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            map.put(primal, WandVisHelper.getVis(wand, primal));
        }
        return map;
    }

    /** A random whose {@code nextInt(bound)} is {@code intResult} and whose {@code nextBoolean} is {@code bool}. */
    private static RandomSource scripted(boolean bool, int intResult) {
        return new LegacyRandomSource(1L) {
            @Override
            public int nextInt(int bound) {
                return Math.min(intResult, bound - 1);
            }

            @Override
            public boolean nextBoolean() {
                return bool;
            }
        };
    }

    private static MobEffectInstance effect(LivingEntity mob, Holder<MobEffect> effect) {
        return mob.getEffect(effect);
    }

    private static String describe(MobEffectInstance e) {
        return e == null ? "none" : e.getDuration() + " ticks, amplifier " + e.getAmplifier();
    }

    private static void expectEffect(List<String> problems, String what, LivingEntity mob, Holder<MobEffect> effect, int duration, int amplifier) {
        MobEffectInstance e = effect(mob, effect);
        if (e == null || e.getDuration() != duration || e.getAmplifier() != amplifier) {
            problems.add(what + ": " + describe(e) + ", expected " + duration + " ticks, amplifier " + amplifier);
        }
    }

    private static void expectNoEffect(List<String> problems, String what, LivingEntity mob, Holder<MobEffect> effect) {
        if (effect(mob, effect) != null) {
            problems.add(what + ": has " + describe(effect(mob, effect)) + ", expected none");
        }
    }

    private static void near(List<String> problems, String what, double got, double want) {
        if (Math.abs(got - want) > 0.001) {
            problems.add(what + ": " + got + ", expected " + want);
        }
    }

    // ------------------------------------------------------------------ the numbers (no mobs)

    /** Damage, range, cooldown, element changes, target counts and per-attack costs for the original's augment sets. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_numbers_match_the_original(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        FamiliarAugments plain = FamiliarAugments.EMPTY;
        near(problems, "plain damage", FamiliarController.damage(plain), 1.0);
        near(problems, "plain range", FamiliarController.range(plain), 6.0);
        if (FamiliarController.cooldownTicks(plain) != 32) {
            problems.add("plain cooldown " + FamiliarController.cooldownTicks(plain));
        }
        double[] damage = {2.1, 3.2, 4.3};
        for (int level = 1; level <= 3; level++) {
            near(problems, "damage " + level, FamiliarController.damage(plain.with(FamiliarAugment.DAMAGE, level)), damage[level - 1]);
        }
        near(problems, "range 1", FamiliarController.range(plain.with(FamiliarAugment.RANGE, 1)), 7.8);
        near(problems, "range 2", FamiliarController.range(plain.with(FamiliarAugment.RANGE, 2)), 9.6);
        if (FamiliarController.cooldownTicks(plain.with(FamiliarAugment.SPEED, 1)) != 26 || FamiliarController.cooldownTicks(plain.with(FamiliarAugment.SPEED, 2)) != 20) {
            problems.add("cooldown per speed level is not 26 / 20");
        }
        for (int level = 1; level <= 3; level++) {
            near(problems, "shock damage " + level, FamiliarController.elementDamage(FamiliarAugment.SHOCK, level), 0.8 * level);
            near(problems, "fire damage " + level, FamiliarController.elementDamage(FamiliarAugment.FIRE, level), 0.5 * level);
            near(problems, "weakness damage " + level, FamiliarController.elementDamage(FamiliarAugment.WEAKNESS, level), -0.3 * level);
            near(problems, "poison damage " + level, FamiliarController.elementDamage(FamiliarAugment.POISON, level), 0.0);
            near(problems, "poison range " + level, FamiliarController.elementRange(FamiliarAugment.POISON, level), 0.6 * level);
            near(problems, "shock range " + level, FamiliarController.elementRange(FamiliarAugment.SHOCK, level), 0.0);
            int targets = FamiliarController.targetCount(FamiliarAugment.WEAKNESS, level);
            if (targets != (level == 3 ? 3 : 1)) {
                problems.add("weakness " + level + " takes " + targets + " targets");
            }
            if (FamiliarController.targetCount(FamiliarAugment.SHOCK, level) != 1) {
                problems.add("shock takes more than one target");
            }
        }
        // the per-attack costs of the five creative variants, in centivis (the original's amounts, host aspects)
        costs(problems, "fire 3 + damage 3", plain.with(FamiliarAugment.FIRE, 3).with(FamiliarAugment.DAMAGE, 3),
                cost(TTAspects.IGNIS, 21, TTAspects.ORDO, 6));
        costs(problems, "shock 3 + speed 2", plain.with(FamiliarAugment.SHOCK, 3).with(FamiliarAugment.SPEED, 2),
                cost(TTAspects.AER, 9, TTAspects.PERDITIO, 6, TTAspects.ORDO, 4, TTAspects.IGNIS, 2));
        costs(problems, "poison 3 + speed 2", plain.with(FamiliarAugment.POISON, 3).with(FamiliarAugment.SPEED, 2),
                cost(TTAspects.AQUA, 9, TTAspects.PERDITIO, 12, TTAspects.ORDO, 4, TTAspects.IGNIS, 2));
        costs(problems, "weakness 3 + range 2", plain.with(FamiliarAugment.WEAKNESS, 3).with(FamiliarAugment.RANGE, 2),
                cost(TTAspects.PERDITIO, 9, TTAspects.TERRA, 9, TTAspects.AER, 4, TTAspects.ORDO, 2));
        costs(problems, "plain", plain, Map.of());
        // the bolt colours (the original's five, as 0xRRGGBB)
        int[][] colours = {{FamiliarBolts.Kind.SHOCK.rgb(), 0x99991A}, {FamiliarBolts.Kind.POISON.rgb(), 0x1AFF1A},
                {FamiliarBolts.Kind.FIRE.rgb(), 0x991A1A}, {FamiliarBolts.Kind.WEAKNESS.rgb(), 0x993399},
                {FamiliarBolts.Kind.DEFAULT.rgb(), 0xBFFFFF}};
        for (int[] c : colours) {
            if (c[0] != c[1]) {
                problems.add("bolt colour " + Integer.toHexString(c[0]) + ", expected " + Integer.toHexString(c[1]));
            }
        }
        TestSupport.done(helper, problems);
    }

    private static void costs(List<String> problems, String what, FamiliarAugments augments, Map<ResourceKey<IAspect>, Integer> expected) {
        Map<ResourceKey<IAspect>, Integer> got = augments.attackCost();
        if (!got.equals(expected)) {
            problems.add(what + " costs " + got + ", expected " + expected);
        }
    }

    /** Level N needs N-1, the four elements and damage/range/speed exclude each other, damage/range/speed need an element. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_augment_rules_match_the_original(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        FamiliarAugments none = FamiliarAugments.EMPTY;
        for (FamiliarAugment a : FamiliarAugment.values()) {
            boolean want = a.isElement();
            if (FamiliarAugment.canAdd(none, a) != want) {
                problems.add("on a plain familiar, " + a + " canAdd " + !want + ", expected " + want);
            }
        }
        for (FamiliarAugment element : FamiliarAugment.ELEMENTS) {
            FamiliarAugments with = none.with(element, 1);
            for (FamiliarAugment a : FamiliarAugment.values()) {
                boolean want = a == element || a.needsElement();
                if (FamiliarAugment.canAdd(with, a) != want) {
                    problems.add("with " + element + " 1, " + a + " canAdd " + !want + ", expected " + want);
                }
            }
        }
        // a level needs exactly the one below
        FamiliarAugments poison2 = none.with(FamiliarAugment.POISON, 2);
        if (FamiliarAugment.POISON.canSetLevel(poison2, 3) != true || FamiliarAugment.POISON.canSetLevel(poison2, 2)
                || FamiliarAugment.POISON.canSetLevel(poison2, 4) || FamiliarAugment.POISON.canSetLevel(poison2, 1)
                || FamiliarAugment.POISON.canSetLevel(poison2, 0)) {
            problems.add("poison level steps are wrong on poison 2");
        }
        if (FamiliarAugment.POISON.canSetLevel(none, 2) || !FamiliarAugment.POISON.canSetLevel(none, 1)) {
            problems.add("a new augment must start at level 1");
        }
        // damage, range and speed exclude each other (the second only after an element), with a level of their own
        FamiliarAugments damage1 = none.with(FamiliarAugment.SHOCK, 1).with(FamiliarAugment.DAMAGE, 1);
        if (!FamiliarAugment.canAdd(damage1, FamiliarAugment.DAMAGE)) {
            problems.add("damage 2 refused beside shock");
        }
        if (FamiliarAugment.canAdd(damage1, FamiliarAugment.RANGE) || FamiliarAugment.canAdd(damage1, FamiliarAugment.SPEED)) {
            problems.add("range or speed accepted beside damage");
        }
        FamiliarAugments range1 = none.with(FamiliarAugment.FIRE, 3).with(FamiliarAugment.RANGE, 1);
        if (FamiliarAugment.canAdd(range1, FamiliarAugment.DAMAGE) || FamiliarAugment.canAdd(range1, FamiliarAugment.SPEED)
                || !FamiliarAugment.canAdd(range1, FamiliarAugment.RANGE)) {
            problems.add("range 1 does not exclude damage and speed, or refuses range 2");
        }
        // max levels (recipes): 3 elements and damage, 2 range and speed
        int[] max = {3, 3, 3, 3, 3, 2, 2};
        for (FamiliarAugment a : FamiliarAugment.values()) {
            if (a.maxLevel() != max[a.ordinal()]) {
                problems.add(a + " max level " + a.maxLevel());
            }
        }
        // conflicts are bidirectional
        for (FamiliarAugment a : FamiliarAugment.values()) {
            for (FamiliarAugment b : a.conflicts()) {
                if (!b.conflicts().contains(a)) {
                    problems.add(a + " conflicts with " + b + " but not the other way");
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The five creative variants, and the components through both codecs (data and network). */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_variants_and_components_round_trip(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // weather = thaumadditions:ventus when registered, else aer (resolved from the registry)
        ResourceKey<IAspect> ventusKey = ResourceKey.create(IAspect.REGISTRY_KEY,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumadditions", "ventus"));
        boolean ventus = helper.getLevel().registryAccess().lookup(IAspect.REGISTRY_KEY).map(l -> l.get(ventusKey).isPresent()).orElse(false);
        List<ItemStack> variants = EtherealFamiliarItem.creativeVariants(helper.getLevel().registryAccess());
        if (!ventus && !EtherealFamiliarItem.aspect(EtherealFamiliarItem.creativeVariants().get(2)).equals(TTAspects.AER)) {
            problems.add("the weather variant's fallback is not aer");
        }
        if (variants.size() != 5) {
            problems.add(variants.size() + " creative variants, expected 5");
        }
        Object[][] expected = {
                {TTAspects.PRAECANTATIO, FamiliarAugments.EMPTY},
                {TTAspects.IGNIS, FamiliarAugments.EMPTY.with(FamiliarAugment.FIRE, 3).with(FamiliarAugment.DAMAGE, 3)},
                {ventus ? ventusKey : TTAspects.AER, FamiliarAugments.EMPTY.with(FamiliarAugment.SHOCK, 3).with(FamiliarAugment.SPEED, 2)},
                {TTAspects.MORTUUS, FamiliarAugments.EMPTY.with(FamiliarAugment.POISON, 3).with(FamiliarAugment.SPEED, 2)},
                {TTAspects.AVERSIO, FamiliarAugments.EMPTY.with(FamiliarAugment.WEAKNESS, 3).with(FamiliarAugment.RANGE, 2)}};
        for (int i = 0; i < variants.size() && i < expected.length; i++) {
            ItemStack stack = variants.get(i);
            if (!EtherealFamiliarItem.aspect(stack).equals(expected[i][0]) || !EtherealFamiliarItem.augments(stack).equals(expected[i][1])) {
                problems.add("variant " + i + " is " + EtherealFamiliarItem.aspect(stack) + " " + EtherealFamiliarItem.augments(stack));
            }
            if (stack.getMaxStackSize() != 1) {
                problems.add("variant " + i + " stacks to " + stack.getMaxStackSize());
            }
            if (stack.getRarity() != dev.movingcastle.gadomancy.registry.GRarity.SACRED.getValue()) {
                problems.add("variant " + i + " is " + stack.getRarity() + ", expected Sacred (gp4 Q2 a)");
            }
            // stack codec (what the server saves) and network codec
            ItemStack decoded = ItemStack.CODEC.parse(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE),
                    ItemStack.CODEC.encodeStart(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow())
                    .getOrThrow();
            if (!ItemStack.isSameItemSameComponents(stack, decoded)) {
                problems.add("variant " + i + " changed through the save codec");
            }
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            ItemStack.STREAM_CODEC.encode(buf, stack);
            if (!ItemStack.isSameItemSameComponents(stack, ItemStack.STREAM_CODEC.decode(buf))) {
                problems.add("variant " + i + " changed through the network codec");
            }
        }
        // a plain familiar from the item's default has neither component
        ItemStack bare = new ItemStack(GItems.ETHEREAL_FAMILIAR.get());
        if (bare.has(GDataComponents.FAMILIAR_ASPECT.get()) || !EtherealFamiliarItem.augments(bare).isEmpty()) {
            problems.add("a bare familiar carries data");
        }
        // JSON codec too (a datapack / command could write it)
        var json = FamiliarAugments.CODEC.encodeStart(JsonOps.INSTANCE, FamiliarAugments.EMPTY.with(FamiliarAugment.SHOCK, 2)).getOrThrow();
        if (!FamiliarAugments.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().equals(FamiliarAugments.EMPTY.with(FamiliarAugment.SHOCK, 2))) {
            problems.add("augments changed through the json codec: " + json);
        }
        if (!EtherealFamiliarItem.roman(1).equals("I") || !EtherealFamiliarItem.roman(2).equals("II") || !EtherealFamiliarItem.roman(3).equals("III")
                || !EtherealFamiliarItem.roman(4).equals("IV")) {
            problems.add("roman numerals are wrong");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ equip gate, the necklace slot, runic shielding

    /**
     * The familiar fits the necklace slot only for a player who has the research (the real Curios slot handler: validity and
     * {@code canEquip}), fits no other slot, and the host's other necklace items still fit as before.
     */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_equip_needs_the_research_and_fits_the_necklace_slot(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "fam");
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, 1);
        var handler = CuriosApi.getCuriosInventory(player).orElseThrow(() -> new IllegalStateException("no Curios inventory"))
                .getStacksHandler("necklace").orElseThrow(() -> new IllegalStateException("no necklace slot")).getStacks();
        if (handler.isItemValid(0, familiar)) {
            problems.add("a player without the research can wear a familiar");
        }
        learn(player);
        if (!handler.isItemValid(0, familiar)) {
            problems.add("a player with the research cannot wear a familiar in the necklace slot");
        }
        // unequip is always allowed
        SlotContext ctx = new SlotContext("necklace", player, 0, false, true);
        PlayerKnowledge knowledge = (PlayerKnowledge) PlayerResearchAccess.of(player);
        knowledge.clearComplete(EtherealFamiliarItem.RESEARCH);
        if (!((EtherealFamiliarItem) familiar.getItem()).canUnequip(ctx, familiar)) {
            problems.add("the familiar cannot be taken off");
        }
        knowledge.markComplete(EtherealFamiliarItem.RESEARCH);
        // the slots the familiar is valid in: the necklace slot only
        var slots = CuriosApi.getItemStackSlots(familiar, player).keySet();
        if (!slots.contains("necklace") || slots.contains("ring") || slots.contains("head") || slots.contains("belt") || slots.contains("charm")) {
            problems.add("the familiar's slots are " + slots);
        }
        // the host's own necklace items are unchanged by the added validator
        ItemStack amulet = new ItemStack(TTItems.AMULET_FANCY.get());
        var amuletSlots = CuriosApi.getItemStackSlots(amulet, player).keySet();
        if (!amuletSlots.contains("necklace") || amuletSlots.contains("ring") || !handler.isItemValid(0, amulet)) {
            problems.add("the host's fancy amulet's slots are " + amuletSlots);
        }
        if (handler.isItemValid(0, new ItemStack(net.minecraft.world.item.Items.STICK))) {
            problems.add("a stick fits the necklace slot");
        }
        // inserting through the slot handler equips it (the real route)
        ItemStack rest = handler.insertItem(0, familiar.copy(), false);
        if (!rest.isEmpty() || !(handler.getStackInSlot(0).getItem() instanceof EtherealFamiliarItem)) {
            problems.add("insertItem did not equip the familiar");
        }
        handler.setStackInSlot(0, ItemStack.EMPTY);
        TestSupport.done(helper, problems);
    }

    /** Runic shielding excluded (Q5 b): the familiar is not shieldable, a host amulet is. The route is the Curios validator, not a mixin. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_familiar_is_not_runic_shieldable(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.IGNIS);
        if (InfusionRunicAugmentRecipe.isShieldable(familiar)) {
            problems.add("isShieldable(familiar) is true");
        }
        if (familiar.is(TTItemTags.RUNIC_SHIELDABLE)) {
            problems.add("the familiar is in thaumaturge:runic_shieldable");
        }
        if (familiar.is(net.minecraft.tags.ItemTags.create(net.minecraft.resources.ResourceLocation.parse("curios:necklace")))) {
            problems.add("the familiar is in the curios:necklace tag (the validator route needs it out)");
        }
        for (var item : List.of(TTItems.AMULET_FANCY.get(), TTItems.AMULET_MUNDANE.get(), TTItems.AMULET_VIS.get())) {
            if (!InfusionRunicAugmentRecipe.isShieldable(new ItemStack(item))) {
                problems.add("control: " + item + " is not shieldable (the host tag changed?)");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Controllers: none until the first tick of a worn familiar, dropped on unequip and logout; only the first familiar acts. */
    @GameTest(batch = "gadomancy_gear_first", template = "empty", timeoutTicks = 80)
    public static void gear_only_the_first_familiar_acts_and_the_controller_is_dropped(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 6);
        ServerPlayer player = wearer(helper, pos, true);
        ItemStack first = EtherealFamiliarItem.stack(TTAspects.IGNIS);
        ItemStack second = EtherealFamiliarItem.stack(TTAspects.IGNIS);
        var handler = CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler("necklace").orElseThrow().getStacks();
        handler.setStackInSlot(0, first);
        helper.runAfterDelay(2, () -> {
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            if (FamiliarController.has(player.getUUID())) {
                problems.add("a controller exists before any tick");
            }
            EtherealFamiliarItem item = (EtherealFamiliarItem) first.getItem();
            item.curioTick(new SlotContext("necklace", player, 1, false, true), second);
            if (taken(spider) != 0.0F || FamiliarController.has(player.getUUID())) {
                problems.add("a second familiar acted (damage " + taken(spider) + ")");
            }
            item.curioTick(new SlotContext("necklace", player, 0, false, true), first);
            if (Math.abs(taken(spider) - 1.0F) > EPS) {
                problems.add("the first familiar did not strike through curioTick (damage " + taken(spider) + ")");
            }
            if (FamiliarController.of(player).cooldown() != 32) {
                problems.add("cooldown after a plain attack is " + FamiliarController.of(player).cooldown());
            }
            // a worn familiar's cooldown counts down once per tick of the first familiar
            item.curioTick(new SlotContext("necklace", player, 0, false, true), first);
            if (FamiliarController.of(player).cooldown() != 31) {
                problems.add("cooldown did not count down (" + FamiliarController.of(player).cooldown() + ")");
            }
            // unequip drops the controller
            item.onUnequip(new SlotContext("necklace", player, 0, false, true), ItemStack.EMPTY, first);
            if (FamiliarController.has(player.getUUID())) {
                problems.add("the controller survived the unequip");
            }
            // logout drops it too
            FamiliarController.of(player);
            FamiliarEvents.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            if (FamiliarController.has(player.getUUID())) {
                problems.add("the controller survived the logout");
            }
            handler.setStackInSlot(0, ItemStack.EMPTY);
            spider.discard();
            clearArena(level, pos, 6, 3);
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ targets

    /**
     * A plain familiar's targets: a hostile mob inside the range cube is hit (also in a corner farther than 6 blocks by distance, the cube),
     * one behind a wall is not (Q2 b), one just outside the cube is not, a sheep and another player are never hit.
     */
    @GameTest(batch = "gadomancy_gear_targets", template = "empty", timeoutTicks = 120)
    public static void gear_targets_cube_sight_and_hostile_only(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 12);
        ServerPlayer player = wearer(helper, pos, false);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.PRAECANTATIO);
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        helper.runAfterDelay(2, () -> {
            Spider inside = spider(level, x + 3.0, pos.getY(), z);
            attempt(player, familiar);
            if (Math.abs(taken(inside) - 1.0F) > EPS) {
                problems.add("a spider in range took " + taken(inside) + ", expected 1.0");
            }
            inside.discard();

            Spider corner = spider(level, x + 5.0, pos.getY(), z + 5.0);
            attempt(player, familiar);
            if (Math.abs(taken(corner) - 1.0F) > EPS) {
                problems.add("a spider in the cube's corner (7.07 away) took " + taken(corner) + ", expected 1.0 (the range is a cube)");
            }
            corner.discard();

            Spider edgeIn = spider(level, x + 6.9, pos.getY(), z);
            attempt(player, familiar);
            if (Math.abs(taken(edgeIn) - 1.0F) > EPS) {
                problems.add("a spider whose body reaches into the cube took " + taken(edgeIn) + ", expected 1.0");
            }
            edgeIn.discard();

            Spider outside = spider(level, x + 7.6, pos.getY(), z);
            attempt(player, familiar);
            if (taken(outside) != 0.0F) {
                problems.add("a spider just outside the cube took " + taken(outside));
            }
            outside.discard();

            // a wall between wearer and mob (two blocks thick, three high, seven wide)
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    level.setBlock(pos.offset(2, dy, dz), Blocks.STONE.defaultBlockState(), 3);
                    level.setBlock(pos.offset(3, dy, dz), Blocks.STONE.defaultBlockState(), 3);
                }
            }
            Spider behind = spider(level, x + 5.0, pos.getY(), z);
            attempt(player, familiar);
            if (taken(behind) != 0.0F) {
                problems.add("a spider behind a wall took " + taken(behind) + " (Q2 b: only mobs the wearer can see)");
            }
            behind.discard();

            Spider sideOfWall = spider(level, x, pos.getY(), z + 5.0);
            attempt(player, familiar);
            if (Math.abs(taken(sideOfWall) - 1.0F) > EPS) {
                problems.add("a spider around the end of the wall took " + taken(sideOfWall) + ", expected 1.0");
            }
            sideOfWall.discard();

            // passive mobs and players are never hit
            var sheep = EntityType.SHEEP.create(level);
            sheep.moveTo(x, pos.getY(), z + 3.0, 0.0F, 0.0F);
            sheep.setNoAi(true);
            level.addFreshEntity(sheep);
            ServerPlayer other = TestSupport.player(helper, "other");
            other.setGameMode(GameType.SURVIVAL);
            other.moveTo(x - 3.0, pos.getY(), z, 0.0F, 0.0F);
            level.addFreshEntity(other);
            float otherBefore = other.getHealth();
            attempt(player, familiar);
            if (taken(sheep) != 0.0F) {
                problems.add("a sheep took " + taken(sheep));
            }
            if (other.getHealth() != otherBefore) {
                problems.add("another player took " + (otherBefore - other.getHealth()));
            }
            sheep.discard();
            other.discard();
            clearArena(level, pos, 12, 4);
            TestSupport.done(helper, problems);
        });
    }

    /** The range of the weakness 3 + range 2 variant is 9.6 (a cube of half-width 10.1): a body at 9.3 is hit, one at 11.2 is not. */
    @GameTest(batch = "gadomancy_gear_range", template = "empty", timeoutTicks = 120)
    public static void gear_range_follows_the_augments(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 14);
        ServerPlayer player = wearer(helper, pos, true);
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        ItemStack variant = EtherealFamiliarItem.creativeVariants().get(4);
        ItemStack poison = EtherealFamiliarItem.stack(TTAspects.MORTUUS, FamiliarAugment.POISON, 3);
        helper.runAfterDelay(2, () -> {
            Spider far = spider(level, x + 9.3, pos.getY(), z);
            attempt(player, variant);
            if (taken(far) <= 0.0F) {
                problems.add("weakness 3 + range 2 missed a spider at 9.3 blocks");
            }
            far.discard();
            Spider tooFar = spider(level, x + 11.2, pos.getY(), z);
            attempt(player, variant);
            if (taken(tooFar) != 0.0F) {
                problems.add("weakness 3 + range 2 hit a spider at 11.2 blocks");
            }
            tooFar.discard();
            // poison 3: 6 + 1.8 = 7.8, body reach 8.5 + 0.7
            var poisonIn = creeper(level, x + 7.9, pos.getY(), z);
            attempt(player, poison);
            if (taken(poisonIn) <= 0.0F || effect(poisonIn, MobEffects.POISON) == null) {
                problems.add("poison 3 missed a spider at 7.9 blocks");
            }
            poisonIn.discard();
            var poisonOut = creeper(level, x + 9.2, pos.getY(), z);
            attempt(player, poison);
            if (taken(poisonOut) != 0.0F) {
                problems.add("poison 3 hit a spider at 9.2 blocks");
            }
            poisonOut.discard();
            clearArena(level, pos, 14, 3);
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ damage, credit, the elements

    /** Damage per augment set (the five creative variants and the plain familiar, measured on a mob) and the cooldown after the hit. */
    @GameTest(batch = "gadomancy_gear_damage", template = "empty", timeoutTicks = 120)
    public static void gear_damage_and_cooldown_per_variant(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, true);
        List<ItemStack> stacks = new ArrayList<>(EtherealFamiliarItem.creativeVariants());
        stacks.add(0, EtherealFamiliarItem.stack(TTAspects.PRAECANTATIO));
        // plain (x2: the variant list's own first entry is plain too), fire 3 + damage 3, shock 3 + speed 2, poison 3 + speed 2, weakness 3 + range 2
        double[] damage = {1.0, 1.0, 1.0 + 3.3 + 1.5, 1.0 + 2.4, 1.0, 1.0 - 0.9};
        int[] cooldown = {32, 32, 32, 20, 20, 32};
        helper.runAfterDelay(2, () -> {
            for (int i = 0; i < stacks.size(); i++) {
                Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
                attempt(player, stacks.get(i));
                if (Math.abs(taken(spider) - damage[i]) > EPS) {
                    problems.add("variant " + i + " dealt " + taken(spider) + ", expected " + damage[i]);
                }
                if (FamiliarController.of(player).cooldown() != cooldown[i]) {
                    problems.add("variant " + i + " cooldown " + FamiliarController.of(player).cooldown() + ", expected " + cooldown[i]);
                }
                spider.discard();
            }
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Q6 b: the damage is the wearer's (kill credit, experience orbs, the mob's revenge target). */
    @GameTest(batch = "gadomancy_gear_credit", template = "empty", timeoutTicks = 120)
    public static void gear_damage_is_credited_to_the_wearer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, true);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.PRAECANTATIO);
        helper.runAfterDelay(2, () -> {
            Spider hurt = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            attempt(player, familiar);
            if (hurt.getLastHurtByMob() != player) {
                problems.add("the struck mob's revenge target is " + hurt.getLastHurtByMob() + ", expected the wearer");
            }
            if (hurt.getKillCredit() != player) {
                problems.add("the kill credit is " + hurt.getKillCredit() + ", expected the wearer");
            }
            if (!hurt.getLastDamageSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)) {
                problems.add("the damage type is " + hurt.getLastDamageSource().typeHolder().getRegisteredName() + ", expected minecraft:magic");
            }
            hurt.discard();
            // a kill
            Spider dying = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            dying.setHealth(0.5F);
            AABB box = new AABB(pos).inflate(8.0);
            level.getEntitiesOfClass(ExperienceOrb.class, box).forEach(ExperienceOrb::discard);
            attempt(player, familiar);
            if (dying.isAlive()) {
                problems.add("a mob with 0.5 health survived a 1.0 hit");
            }
            if (level.getEntitiesOfClass(ExperienceOrb.class, box).isEmpty()) {
                problems.add("no experience orbs dropped from the familiar's kill (it must count as a player kill)");
            }
            if (dying.getKillCredit() != player) {
                problems.add("the killed mob's credit is " + dying.getKillCredit());
            }
            level.getEntitiesOfClass(ExperienceOrb.class, box).forEach(ExperienceOrb::discard);
            dying.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Enervation III strikes three of four mobs, levels 1 and 2 strike one; every struck mob is weakened, the fourth is untouched. */
    @GameTest(batch = "gadomancy_gear_multi", template = "empty", timeoutTicks = 120)
    public static void gear_weakness_three_strikes_three_of_four(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, true);
        helper.runAfterDelay(2, () -> {
            for (int level0 = 1; level0 <= 3; level0++) {
                ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.AVERSIO, FamiliarAugment.WEAKNESS, level0);
                for (int round = 0; round < 6; round++) {
                    List<Spider> spiders = new ArrayList<>();
                    for (int i = 0; i < 4; i++) {
                        spiders.add(spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5 - 3.0 + 2.0 * i));
                    }
                    attempt(player, familiar);
                    long hit = spiders.stream().filter(s -> taken(s) > 0.0F).count();
                    long weakened = spiders.stream().filter(s -> effect(s, MobEffects.WEAKNESS) != null).count();
                    int want = level0 == 3 ? 3 : 1;
                    if (hit != want || weakened != want) {
                        problems.add("weakness " + level0 + " round " + round + ": " + hit + " mobs hit, " + weakened + " weakened, expected " + want);
                    }
                    spiders.forEach(Spider::discard);
                }
            }
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Each element's effects and durations at every level, on one mob. */
    @GameTest(batch = "gadomancy_gear_elements", template = "empty", timeoutTicks = 200)
    public static void gear_element_effects(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, true);
        helper.runAfterDelay(2, () -> {
            for (int lv = 1; lv <= 3; lv++) {
                // fire: 28 / 56 / 112 seconds, level 3 also Sun Scorned III (amplifier 2) for a minute
                Spider burn = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
                attempt(player, EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, lv));
                int seconds = 14 << lv;
                if (burn.getRemainingFireTicks() != seconds * 20) {
                    problems.add("fire " + lv + ": burning for " + burn.getRemainingFireTicks() + " ticks, expected " + seconds * 20);
                }
                if (lv == 3) {
                    expectEffect(problems, "fire 3 sun scorned", burn, TTMobEffects.SUN_SCORNED, 1200, 2);
                } else {
                    expectNoEffect(problems, "fire " + lv + " sun scorned", burn, TTMobEffects.SUN_SCORNED);
                }
                if (Math.abs(taken(burn) - (1.0F + 0.5F * lv)) > EPS) {
                    problems.add("fire " + lv + " damage " + taken(burn));
                }
                burn.discard();

                // poison: 600 ticks, amplifier 1 from level 2; level 3 also Hunger IV (amplifier 3) for 2400 (original Potion.field_76438_s =
                // hunger, FamiliarController.java:194); never Wither (0.16.2 applied Wither IV, found by the Oculifelis port audit)
                var sick = creeper(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
                attempt(player, EtherealFamiliarItem.stack(TTAspects.MORTUUS, FamiliarAugment.POISON, lv));
                expectEffect(problems, "poison " + lv, sick, MobEffects.POISON, 600, lv > 1 ? 1 : 0);
                if (lv == 3) {
                    expectEffect(problems, "poison 3 hunger", sick, MobEffects.HUNGER, 2400, 3);
                } else {
                    expectNoEffect(problems, "poison " + lv + " hunger", sick, MobEffects.HUNGER);
                }
                expectNoEffect(problems, "poison " + lv + " wither", sick, MobEffects.WITHER);
                if (Math.abs(taken(sick) - 1.0F) > EPS) {
                    problems.add("poison " + lv + " damage " + taken(sick));
                }
                sick.discard();

                // weakness: Weakness and Slowness 600 ticks, amplifier 1 at level 3
                Spider weak = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
                attempt(player, EtherealFamiliarItem.stack(TTAspects.AVERSIO, FamiliarAugment.WEAKNESS, lv));
                expectEffect(problems, "weakness " + lv, weak, MobEffects.WEAKNESS, 600, lv == 3 ? 1 : 0);
                expectEffect(problems, "weakness " + lv + " slowness", weak, MobEffects.MOVEMENT_SLOWDOWN, 600, lv == 3 ? 1 : 0);
                if (Math.abs(taken(weak) - (1.0F - 0.3F * lv)) > EPS) {
                    problems.add("weakness " + lv + " damage " + taken(weak));
                }
                weak.discard();

                // shock: knock-back 0.4 x level away from the wearer when the coin says yes, none when it says no; damage 1 + 0.8 x level
                for (boolean yes : new boolean[] {true, false}) {
                    Spider shocked = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
                    FamiliarController.of(player).setRandom(scripted(yes, 0));
                    attempt(player, EtherealFamiliarItem.stack(TTAspects.AER, FamiliarAugment.SHOCK, lv));
                    FamiliarController.of(player).setRandom(RandomSource.create());
                    var motion = shocked.getDeltaMovement();
                    if (yes) {
                        near(problems, "shock " + lv + " knock-back x", motion.x, 0.4 * lv);
                        near(problems, "shock " + lv + " knock-back y", motion.y, 0.0);
                    } else if (motion.lengthSqr() > 1.0E-9) {
                        problems.add("shock " + lv + " moved a mob when the coin said no: " + motion);
                    }
                    if (Math.abs(taken(shocked) - (1.0F + 0.8F * lv)) > EPS) {
                        problems.add("shock " + lv + " damage " + taken(shocked));
                    }
                    shocked.discard();
                }
            }
            // shock knock-back from above is forced upward: the wearer stands four blocks up on a single block, the mob on the floor
            level.setBlock(pos.above(3), Blocks.STONE.defaultBlockState(), 3);
            player.moveTo(pos.getX() + 0.5, pos.getY() + 4.0, pos.getZ() + 0.5, 0.0F, 0.0F);
            Spider below = spider(level, pos.getX() + 4.5, pos.getY(), pos.getZ() + 0.5);
            FamiliarController.of(player).setRandom(scripted(true, 0));
            attempt(player, EtherealFamiliarItem.stack(TTAspects.AER, FamiliarAugment.SHOCK, 2));
            if (taken(below) <= 0.0F) {
                problems.add("the mob below the wearer was not hit (sight blocked by the floor?)");
            } else if (below.getDeltaMovement().y <= 0.0) {
                problems.add("knock-back of a mob below the wearer points down: " + below.getDeltaMovement());
            }
            below.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ vis

    /** A plain familiar spends no vis, ever, and strikes with no wand at all; its cooldown is 32 with or without a target. */
    @GameTest(batch = "gadomancy_gear_plain", template = "empty", timeoutTicks = 120)
    public static void gear_plain_familiar_spends_nothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, false);
        ItemStack wand = TestSupport.fullWand();
        player.getInventory().setItem(4, wand);
        Map<ResourceKey<IAspect>, Integer> before = vis(wand);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.PRAECANTATIO);
        helper.runAfterDelay(2, () -> {
            FamiliarController.of(player).setRandom(scripted(true, 0));
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            for (int i = 0; i < 5; i++) {
                spider.invulnerableTime = 0;
                attempt(player, familiar);
            }
            if (Math.abs(taken(spider) - 5.0F) > EPS) {
                problems.add("five plain attacks dealt " + taken(spider));
            }
            if (!vis(wand).equals(before)) {
                problems.add("a plain familiar spent vis: " + vis(wand) + " from " + before);
            }
            spider.discard();
            attempt(player, familiar);
            if (FamiliarController.of(player).cooldown() != 32) {
                problems.add("a plain familiar with no target has cooldown " + FamiliarController.of(player).cooldown() + ", expected 32");
            }
            player.getInventory().clearContent();
            Spider again = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            attempt(player, familiar);
            if (Math.abs(taken(again) - 1.0F) > EPS) {
                problems.add("a plain familiar with no wand at all dealt " + taken(again));
            }
            again.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** An augmented familiar needs the vis: an empty wand or none means no attack and a retry in 10 ticks; with vis it attacks. */
    @GameTest(batch = "gadomancy_gear_vis", template = "empty", timeoutTicks = 120)
    public static void gear_augmented_familiar_needs_vis(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, false);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, 1);
        helper.runAfterDelay(2, () -> {
            FamiliarController.of(player).setRandom(scripted(true, 0));
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            // no wand
            attempt(player, familiar);
            if (taken(spider) != 0.0F || FamiliarController.of(player).cooldown() != FamiliarController.RETRY_TICKS) {
                problems.add("no wand: damage " + taken(spider) + ", cooldown " + FamiliarController.of(player).cooldown());
            }
            // an empty wand
            ItemStack empty = emptyWand();
            player.getInventory().setItem(2, empty);
            attempt(player, familiar);
            if (taken(spider) != 0.0F || FamiliarController.of(player).cooldown() != FamiliarController.RETRY_TICKS) {
                problems.add("empty wand: damage " + taken(spider) + ", cooldown " + FamiliarController.of(player).cooldown());
            }
            // a wand that holds only some of the costs (ignis but no ordo) cannot pay, and is not drained
            ItemStack partial = emptyWand();
            WandVisHelper.storeVis(partial, TTAspects.IGNIS, 1000);
            int ignisBefore = WandVisHelper.getVis(partial, TTAspects.IGNIS);
            player.getInventory().setItem(2, partial);
            attempt(player, familiar);
            if (ignisBefore <= 0 || taken(spider) != 0.0F || WandVisHelper.getVis(partial, TTAspects.IGNIS) != ignisBefore) {
                problems.add("a wand missing one aspect: damage " + taken(spider) + ", ignis " + WandVisHelper.getVis(partial, TTAspects.IGNIS));
            }
            // a full wand: it attacks, the cooldown is the speed cooldown
            ItemStack full = TestSupport.fullWand();
            player.getInventory().setItem(2, full);
            Map<ResourceKey<IAspect>, Integer> before = vis(full);
            FamiliarController.of(player).setRandom(scripted(true, 1)); // nextInt(3) != 0: this hit is not paid
            attempt(player, familiar);
            if (Math.abs(taken(spider) - 1.5F) > EPS || FamiliarController.of(player).cooldown() != 32) {
                problems.add("full wand: damage " + taken(spider) + ", cooldown " + FamiliarController.of(player).cooldown());
            }
            if (!vis(full).equals(before)) {
                problems.add("an unpaid hit (the dice said no) still took vis");
            }
            // no target: no cooldown beyond the retry and no vis, even where the dice would pay
            spider.discard();
            FamiliarController.of(player).setRandom(scripted(true, 0));
            attempt(player, familiar);
            if (FamiliarController.of(player).cooldown() != FamiliarController.RETRY_TICKS || !vis(full).equals(before)) {
                problems.add("no target: cooldown " + FamiliarController.of(player).cooldown() + ", vis changed " + !vis(full).equals(before));
            }
            // a paid hit takes exactly the costs: fire 1 = ignis 4, ordo 2 (centivis, scaled by the wand)
            Spider again = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            Map<ResourceKey<IAspect>, Integer> owed = scaled(full, player, cost(TTAspects.IGNIS, 4, TTAspects.ORDO, 2));
            attempt(player, familiar);
            Map<ResourceKey<IAspect>, Integer> after = vis(full);
            Map<ResourceKey<IAspect>, Integer> lost = new HashMap<>();
            for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
                if (!before.get(primal).equals(after.get(primal))) {
                    lost.put(primal, before.get(primal) - after.get(primal));
                }
            }
            if (!lost.equals(owed) || owed.isEmpty()) {
                problems.add("a paid hit took " + lost + ", expected " + owed);
            }
            again.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Over many hits about one in three is paid (counted against the same seeded dice), each paid hit takes exactly the costs. */
    @GameTest(batch = "gadomancy_gear_ratio", template = "empty", timeoutTicks = 200)
    public static void gear_one_hit_in_three_is_paid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, false);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, 1);
        ItemStack wand = TestSupport.fullWand();
        player.getInventory().setItem(1, wand);
        helper.runAfterDelay(2, () -> {
            final long seed = 20261127L;
            final int hits = 90;
            FamiliarController.of(player).setRandom(RandomSource.create(seed));
            RandomSource replay = RandomSource.create(seed);
            int expectedPaid = 0;
            for (int i = 0; i < hits; i++) {
                if (replay.nextInt(3) == 0) {
                    expectedPaid++;
                }
            }
            Map<ResourceKey<IAspect>, Integer> perHit = scaled(wand, player, cost(TTAspects.IGNIS, 4, TTAspects.ORDO, 2));
            Map<ResourceKey<IAspect>, Integer> start = vis(wand);
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            int paid = 0;
            for (int i = 0; i < hits; i++) {
                spider.invulnerableTime = 0;
                Map<ResourceKey<IAspect>, Integer> before = vis(wand);
                attempt(player, familiar);
                Map<ResourceKey<IAspect>, Integer> after = vis(wand);
                if (!after.equals(before)) {
                    paid++;
                    for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
                        int lost = before.get(primal) - after.get(primal);
                        if (lost != perHit.getOrDefault(primal, 0)) {
                            problems.add("hit " + i + ": " + primal.location() + " lost " + lost + ", expected " + perHit.getOrDefault(primal, 0));
                            break;
                        }
                    }
                }
            }
            if (paid != expectedPaid) {
                problems.add(paid + " of " + hits + " hits paid, the dice say " + expectedPaid);
            }
            if (paid < hits / 6 || paid > hits / 2) {
                problems.add(paid + " of " + hits + " hits paid: not about one in three");
            }
            if (Math.abs(taken(spider) - 1.5F * hits) > 0.05F * hits) {
                problems.add("the hits dealt " + taken(spider));
            }
            if (!start.equals(vis(wand)) && paid == 0) {
                problems.add("vis changed without a paid hit");
            }
            spider.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Creative pays nothing (not even from a full wand), and strikes without any wand. */
    @GameTest(batch = "gadomancy_gear_creative", template = "empty", timeoutTicks = 120)
    public static void gear_creative_pays_nothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, true);
        ItemStack wand = TestSupport.fullWand();
        player.getInventory().setItem(1, wand);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, 3, FamiliarAugment.DAMAGE, 3);
        helper.runAfterDelay(2, () -> {
            FamiliarController.of(player).setRandom(scripted(true, 0)); // the dice would pay every hit
            Map<ResourceKey<IAspect>, Integer> before = vis(wand);
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            for (int i = 0; i < 6; i++) {
                spider.invulnerableTime = 0;
                attempt(player, familiar);
            }
            if (taken(spider) < 5.0F) {
                problems.add("a creative wearer's familiar dealt " + taken(spider) + " in six attacks");
            }
            if (!vis(wand).equals(before)) {
                problems.add("a creative wearer paid vis");
            }
            player.getInventory().clearContent();
            spider.invulnerableTime = 0;
            float was = taken(spider);
            attempt(player, familiar);
            if (taken(spider) <= was) {
                problems.add("a creative wearer with no wand did not attack");
            }
            spider.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** The upkeep: 1 vis from the chunk aura on the first worn tick and every 200 ticks after, for a plain familiar too. */
    @GameTest(batch = "gadomancy_gear_upkeep", template = "empty", timeoutTicks = 100)
    public static void gear_upkeep_takes_one_vis_every_200_ticks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 4);
        ServerPlayer player = wearer(helper, pos, true);
        helper.runAfterDelay(2, () -> {
            setAura(level, pos, 20.0F);
            float start = AuraHelper.getVis(level, pos);
            if (start < 5.0F) {
                problems.add("the test chunk holds only " + start + " vis after adding 20");
            }
            ItemStack plain = EtherealFamiliarItem.stack(TTAspects.PRAECANTATIO);
            FamiliarController controller = FamiliarController.of(player);
            controller.tick(player, plain);
            near(problems, "after the first tick", start - AuraHelper.getVis(level, pos), 1.0);
            if (!controller.active()) {
                problems.add("not active after a successful draw");
            }
            for (int i = 2; i <= 200; i++) {
                controller.tick(player, plain);
            }
            near(problems, "after 200 ticks", start - AuraHelper.getVis(level, pos), 1.0);
            controller.tick(player, plain);
            near(problems, "after 201 ticks", start - AuraHelper.getVis(level, pos), 2.0);
            setAura(level, pos, 0.0F);
            clearArena(level, pos, 4, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** An empty aura idles the familiar (plain or augmented): no attack, no fuel; it draws again every 20 ticks and attacks once vis is back. */
    @GameTest(batch = "gadomancy_gear_idle", template = "empty", timeoutTicks = 100)
    public static void gear_familiar_idles_without_aura(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, false);
        ItemStack wand = TestSupport.fullWand();
        player.getInventory().setItem(2, wand);
        Map<ResourceKey<IAspect>, Integer> before = vis(wand);
        helper.runAfterDelay(2, () -> {
            setAura(level, pos, 0.0F);
            if (AuraHelper.getVis(level, pos) >= 1.0F) {
                problems.add("could not empty the chunk aura: " + AuraHelper.getVis(level, pos));
            }
            FamiliarController controller = FamiliarController.of(player);
            controller.setRandom(scripted(true, 0));
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            ItemStack fire = EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, 1);
            ItemStack plain = EtherealFamiliarItem.stack(TTAspects.PRAECANTATIO);
            for (ItemStack familiar : List.of(fire, plain)) {
                controller.setCooldown(0);
                controller.tick(player, familiar);
                if (controller.active() || taken(spider) != 0.0F || !vis(wand).equals(before)) {
                    problems.add("an unfed familiar acted: active " + controller.active() + ", damage " + taken(spider));
                }
            }
            // vis back: the next draw is at most 20 ticks away (the retry), then the familiar attacks
            AuraHelper.addVis(level, pos, 5.0F);
            int ticks = 0;
            while (!controller.active() && ticks < 30) {
                controller.setCooldown(0);
                controller.tick(player, fire);
                ticks++;
            }
            if (!controller.active() || ticks > 20) {
                problems.add("the familiar woke after " + ticks + " ticks (active " + controller.active() + "), expected within 20");
            }
            if (taken(spider) <= 0.0F) {
                problems.add("a fed familiar did not attack");
            }
            spider.discard();
            setAura(level, pos, 0.0F);
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Fuel order: main inventory last slot first, then the offhand, then a wand worn as a curio; each pays when nothing before it can. */
    @GameTest(batch = "gadomancy_gear_fuel", template = "empty", timeoutTicks = 120)
    public static void gear_fuel_sources_in_order(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, false);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, 1);
        ItemStack first = TestSupport.fullWand();
        ItemStack last = TestSupport.fullWand();
        ItemStack offhand = TestSupport.fullWand();
        ItemStack worn = TestSupport.fullWand();
        player.getInventory().setItem(3, first);
        player.getInventory().setItem(20, last);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, offhand);
        var charm = CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler("charm").orElseThrow().getStacks();
        charm.setStackInSlot(0, worn);
        helper.runAfterDelay(2, () -> {
            FamiliarController controller = FamiliarController.of(player);
            controller.setRandom(scripted(true, 0)); // every hit paid
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            ItemStack[] order = {last, first, offhand, worn};
            String[] names = {"the last main-inventory wand", "the earlier main-inventory wand", "the offhand wand", "the worn wand"};
            for (int i = 0; i < order.length; i++) {
                List<Map<ResourceKey<IAspect>, Integer>> snap = new ArrayList<>();
                for (ItemStack w : order) {
                    snap.add(vis(w));
                }
                spider.invulnerableTime = 0;
                attempt(player, familiar);
                for (int j = 0; j < order.length; j++) {
                    boolean changed = !vis(order[j]).equals(snap.get(j));
                    if (changed != (j == i)) {
                        problems.add("step " + i + ": " + names[j] + (changed ? " paid" : " did not pay") + ", expected " + names[i] + " only");
                    }
                }
                // empty the one that paid so the next source is next
                ItemStack empty = emptyWand();
                switch (i) {
                    case 0 -> player.getInventory().setItem(20, empty);
                    case 1 -> player.getInventory().setItem(3, empty);
                    case 2 -> player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, empty);
                    default -> {
                    }
                }
            }
            charm.setStackInSlot(0, ItemStack.EMPTY);
            spider.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    /** Vis is taken from the wand in the highest main-inventory slot that can pay all of it; a wand that cannot is skipped. */
    @GameTest(batch = "gadomancy_gear_wands", template = "empty", timeoutTicks = 120)
    public static void gear_vis_comes_from_the_last_wand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos pos = at(helper, 8, 2, 8);
        floor(level, pos, 8);
        ServerPlayer player = wearer(helper, pos, false);
        ItemStack familiar = EtherealFamiliarItem.stack(TTAspects.IGNIS, FamiliarAugment.FIRE, 1);
        ItemStack low = TestSupport.fullWand();
        ItemStack high = TestSupport.fullWand();
        player.getInventory().setItem(3, low);
        player.getInventory().setItem(20, high);
        helper.runAfterDelay(2, () -> {
            FamiliarController.of(player).setRandom(scripted(true, 0)); // every hit paid
            Spider spider = spider(level, pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
            Map<ResourceKey<IAspect>, Integer> lowBefore = vis(low);
            Map<ResourceKey<IAspect>, Integer> highBefore = vis(high);
            Map<ResourceKey<IAspect>, Integer> owed = scaled(high, player, cost(TTAspects.IGNIS, 4, TTAspects.ORDO, 2));
            attempt(player, familiar);
            if (!vis(low).equals(lowBefore)) {
                problems.add("the lower wand paid although a higher one could");
            }
            Map<ResourceKey<IAspect>, Integer> highAfter = vis(high);
            for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
                int lost = highBefore.get(primal) - highAfter.get(primal);
                if (lost != owed.getOrDefault(primal, 0)) {
                    problems.add("the last wand lost " + lost + " " + primal.location() + ", expected " + owed.getOrDefault(primal, 0));
                }
            }
            // the last wand can no longer pay: the lower one does
            player.getInventory().setItem(20, emptyWand());
            spider.invulnerableTime = 0;
            Map<ResourceKey<IAspect>, Integer> owedLow = scaled(low, player, cost(TTAspects.IGNIS, 4, TTAspects.ORDO, 2));
            attempt(player, familiar);
            for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
                int lost = lowBefore.get(primal) - WandVisHelper.getVis(low, primal);
                if (lost != owedLow.getOrDefault(primal, 0)) {
                    problems.add("the first wand lost " + lost + " " + primal.location() + ", expected " + owedLow.getOrDefault(primal, 0));
                }
            }
            spider.discard();
            clearArena(level, pos, 8, 3);
            TestSupport.done(helper, problems);
        });
    }

    // ------------------------------------------------------------------ G5-2: recipes and research

    private static final String FAM = "infusion/familiar_";

    private static dev.movingcastle.gadomancy.familiar.FamiliarInfusionRecipe famRecipe(ServerLevel level, String key) {
        var holder = level.getRecipeManager().byKey(dev.movingcastle.gadomancy.Gadomancy.id(FAM + key));
        if (holder.isEmpty() || !(holder.get().value() instanceof dev.movingcastle.gadomancy.familiar.FamiliarInfusionRecipe r)) {
            throw new IllegalStateException("no familiar recipe " + key);
        }
        return r;
    }

    private static ItemStack crystalOf(ServerLevel level, ResourceKey<IAspect> aspect) {
        return com.leclowndu93150.thaumaturge.content.taint.item.EssentiaCrystalFactory.of(level.registryAccess(), aspect);
    }

    /** The matrix input of a recipe: the recipe's own listed items, and a crystal of {@code aspect} on every wisp slot. */
    private static com.leclowndu93150.thaumaturge.content.infusion.InfusionInput inputFor(ServerLevel level,
            dev.movingcastle.gadomancy.familiar.FamiliarInfusionRecipe recipe, ItemStack centre, ResourceKey<IAspect> aspect) {
        List<ItemStack> parts = new ArrayList<>();
        for (net.minecraft.world.item.crafting.Ingredient ingredient : recipe.components()) {
            ItemStack first = ingredient.getItems()[0].copyWithCount(1);
            parts.add(first.is(TTItems.ESSENTIA_CRYSTAL.get()) ? crystalOf(level, aspect) : first);
        }
        return new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(centre, parts);
    }

    private static boolean matches(ServerLevel level, dev.movingcastle.gadomancy.familiar.FamiliarInfusionRecipe recipe,
            com.leclowndu93150.thaumaturge.content.infusion.InfusionInput input) {
        return recipe.matches(input, level);
    }

    private static ItemStack famAt(ResourceKey<IAspect> aspect, Object... augmentsAndLevels) {
        return EtherealFamiliarItem.stack(aspect, augmentsAndLevels);
    }

    /** The 20 recipes resolve (one base and 19 upgrades, in the host's infusion type), every ingredient exists and every gate names a loaded entry. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_the_20_recipes_resolve(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var entries = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        int count = 0;
        int bases = 0;
        for (var holder : level.getRecipeManager().getAllRecipesFor(com.leclowndu93150.thaumaturge.registry.TTRecipeTypes.INFUSION.get())) {
            if (!((Object) holder.value() instanceof dev.movingcastle.gadomancy.familiar.FamiliarInfusionRecipe r)) {
                continue;
            }
            count++;
            bases += r.augment().isEmpty() ? 1 : 0;
            String id = holder.id().toString();
            if (r.catalyst().isEmpty() || r.catalyst().getItems().length == 0) {
                problems.add(id + ": no centre item");
            }
            for (net.minecraft.world.item.crafting.Ingredient ingredient : r.components()) {
                if (ingredient.getItems().length == 0 || ingredient.getItems()[0].isEmpty()) {
                    problems.add(id + ": an ingredient has no item");
                }
            }
            if (r.resultItem().isEmpty() || !r.resultItem().is(GItems.ETHEREAL_FAMILIAR.get())) {
                problems.add(id + ": result is not a familiar");
            }
            var gate = r.researchGate();
            if (gate.isEmpty() || entries.get(gate.get().entry()) == null) {
                problems.add(id + ": gate " + gate + " is not a loaded research entry");
            }
        }
        if (count != 20 || bases != 1) {
            problems.add(count + " familiar recipes (" + bases + " base), expected 20 (1 base)");
        }
        TestSupport.done(helper, problems);
    }

    /** The base: a runic-shielded Fancy Amulet and two same-aspect crystals match and give that aspect; a plain amulet and mixed crystals do not. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_base_recipe_takes_a_shielded_amulet_and_one_aspect(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var base = famRecipe(level, "base");
        ItemStack shielded = new ItemStack(TTItems.AMULET_FANCY.get());
        shielded.set(com.leclowndu93150.thaumaturge.registry.TTDataComponents.RUNIC_CHARGE.get(), 2);
        var good = inputFor(level, base, shielded, TTAspects.AURAM);
        if (!matches(level, base, good)) {
            problems.add("a shielded amulet with two auram crystals does not match");
        } else {
            ItemStack out = base.jobResult(good, level.getRandom(), level.registryAccess());
            if (!out.is(GItems.ETHEREAL_FAMILIAR.get()) || !TTAspects.AURAM.equals(EtherealFamiliarItem.aspect(out)) || !EtherealFamiliarItem.augments(out).isEmpty()) {
                problems.add("the base result is " + out + " " + EtherealFamiliarItem.aspect(out));
            }
            if (base.jobComponents(good) == null || base.jobComponents(good).size() != 6) {
                problems.add("the base consumes " + (base.jobComponents(good) == null ? null : base.jobComponents(good).size()) + " items, expected 6");
            }
            var cost = base.jobEssentia(good);
            var access = level.registryAccess();
            if (cost.amountOf(TTAspects.AURAM, access) != 22 || cost.amountOf(TTAspects.PRAECANTATIO, access) != 18 || cost.totalAmount() != 40) {
                problems.add("an auram familiar costs " + cost + ", expected auram 22 (10 + 12) and praecantatio 18");
            }
        }
        var ignis = inputFor(level, base, shielded, TTAspects.IGNIS);
        var cost = base.jobEssentia(ignis);
        var access = level.registryAccess();
        if (cost.amountOf(TTAspects.IGNIS, access) != 10 || cost.amountOf(TTAspects.AURAM, access) != 12 || cost.amountOf(TTAspects.PRAECANTATIO, access) != 18) {
            problems.add("an ignis familiar costs " + cost + ", expected ignis 10, auram 12, praecantatio 18");
        }
        var praec = base.jobEssentia(inputFor(level, base, shielded, TTAspects.PRAECANTATIO));
        if (praec.amountOf(TTAspects.PRAECANTATIO, access) != 28) {
            problems.add("a praecantatio familiar costs praecantatio " + praec.amountOf(TTAspects.PRAECANTATIO, access) + ", expected 28 (10 + 18)");
        }
        // a plain amulet, an amulet with charge 0, a familiar as the centre
        if (matches(level, base, inputFor(level, base, new ItemStack(TTItems.AMULET_FANCY.get()), TTAspects.AURAM))) {
            problems.add("a plain Fancy Amulet matches");
        }
        if (matches(level, base, inputFor(level, base, new ItemStack(TTItems.AMULET_MUNDANE.get()), TTAspects.AURAM))) {
            problems.add("a mundane amulet matches");
        }
        if (matches(level, base, inputFor(level, base, famAt(TTAspects.AURAM), TTAspects.AURAM))) {
            problems.add("a familiar as the centre matches the base recipe");
        }
        // mixed crystals
        List<ItemStack> mixed = new ArrayList<>(good.components());
        int swapped = 0;
        for (int i = 0; i < mixed.size() && swapped < 1; i++) {
            if (mixed.get(i).is(TTItems.ESSENTIA_CRYSTAL.get())) {
                mixed.set(i, crystalOf(level, TTAspects.IGNIS));
                swapped++;
            }
        }
        if (matches(level, base, new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(shielded, mixed))) {
            problems.add("crystals of two aspects match");
        }
        // a wrong item on a slot, and a missing component
        List<ItemStack> wrong = new ArrayList<>(good.components());
        wrong.set(wrong.size() - 1, new ItemStack(net.minecraft.world.item.Items.STICK));
        if (matches(level, base, new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(shielded, wrong))) {
            problems.add("a stick in place of a component matches");
        }
        if (matches(level, base, new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(shielded, good.components().subList(0, 5)))) {
            problems.add("five components match");
        }
        TestSupport.done(helper, problems);
    }

    /** An upgrade: own-aspect crystals match, another aspect refuses, the output is one level higher with the aspect and the other augments kept. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_upgrade_takes_own_aspect_crystals_and_adds_a_level(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var shock1 = famRecipe(level, "shock_1");
        ItemStack plain = famAt(TTAspects.IGNIS);
        var good = inputFor(level, shock1, plain, TTAspects.IGNIS);
        if (!matches(level, shock1, good)) {
            problems.add("shock I does not match an ignis familiar with ignis crystals");
        } else {
            ItemStack out = shock1.jobResult(good, level.getRandom(), level.registryAccess());
            if (!TTAspects.IGNIS.equals(EtherealFamiliarItem.aspect(out)) || EtherealFamiliarItem.augments(out).level(FamiliarAugment.SHOCK) != 1) {
                problems.add("shock I result: " + EtherealFamiliarItem.aspect(out) + " " + EtherealFamiliarItem.augments(out));
            }
            if (shock1.jobComponents(good).size() != 8) {
                problems.add("shock I consumes " + shock1.jobComponents(good).size() + " items, expected 8");
            }
            // motion 14, a 16, air 20; the familiar's aspect (ignis here) at the listed own amount
            var cost = shock1.jobEssentia(good);
            var access = level.registryAccess();
            if (cost.amountOf(TTAspects.IGNIS, access) != 16 || cost.amountOf(TTAspects.MOTUS, access) != 14 || cost.amountOf(TTAspects.AER, access) != 20) {
                problems.add("shock I (ignis) costs " + cost);
            }
            // fire I with an ignis familiar: the familiar's aspect sums with the listed ignis 12 -> 26
            var fire1 = famRecipe(level, "fire_1");
            var fireCost = fire1.jobEssentia(inputFor(level, fire1, plain, TTAspects.IGNIS));
            if (fireCost.amountOf(TTAspects.IGNIS, access) != 26) {
                problems.add("fire I on an ignis familiar costs ignis " + fireCost.amountOf(TTAspects.IGNIS, access) + ", expected 26 (12 + 14)");
            }
        }
        // another aspect's crystals refuse (the centre is ignis)
        if (matches(level, shock1, inputFor(level, shock1, plain, TTAspects.AER))) {
            problems.add("aer crystals match an ignis familiar");
        }
        // a plain amulet or a familiar without an aspect is no centre
        if (matches(level, shock1, inputFor(level, shock1, new ItemStack(GItems.ETHEREAL_FAMILIAR.get()), TTAspects.IGNIS))) {
            problems.add("a familiar with no aspect matches");
        }
        if (matches(level, shock1, inputFor(level, shock1, new ItemStack(TTItems.AMULET_FANCY.get()), TTAspects.IGNIS))) {
            problems.add("an amulet matches an upgrade");
        }
        // a second level keeps the other augments (damage on a shock familiar keeps shock)
        var damage1 = famRecipe(level, "damage_1");
        ItemStack shocked = famAt(TTAspects.AER, FamiliarAugment.SHOCK, 2);
        var dIn = inputFor(level, damage1, shocked, TTAspects.AER);
        if (!matches(level, damage1, dIn)) {
            problems.add("damage I does not match a shock II familiar");
        } else {
            ItemStack out = damage1.jobResult(dIn, level.getRandom(), level.registryAccess());
            var a = EtherealFamiliarItem.augments(out);
            if (a.level(FamiliarAugment.SHOCK) != 2 || a.level(FamiliarAugment.DAMAGE) != 1) {
                problems.add("damage I on shock II gave " + a);
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Q11 a (user): each level has its own recipe and takes only a familiar exactly one level below it; the levels stop at 3/3/3/3/3/2/2. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_each_level_takes_only_the_level_below(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ResourceKey<IAspect> aspect = TTAspects.AER;
        for (FamiliarAugment augment : FamiliarAugment.values()) {
            for (int recipeLevel = 1; recipeLevel <= augment.maxLevel(); recipeLevel++) {
                var recipe = famRecipe(level, augment.getSerializedName() + "_" + recipeLevel);
                for (int have = 0; have <= augment.maxLevel() + 1; have++) {
                    Object[] augments = augment.isElement() ? new Object[] {augment, have} : new Object[] {FamiliarAugment.SHOCK, 1, augment, have};
                    ItemStack centre = famAt(aspect, stripZero(augments));
                    boolean expected = have == recipeLevel - 1;
                    if (matches(level, recipe, inputFor(level, recipe, centre, aspect)) != expected) {
                        problems.add(augment.getSerializedName() + " recipe " + recipeLevel + " on a level " + have + " familiar: expected " + (expected ? "match" : "refuse"));
                    }
                }
            }
        }
        // the cap: no recipe for the level after the last, and the last recipe refuses a familiar already at the cap
        int recipes = 0;
        for (var holder : level.getRecipeManager().getAllRecipesFor(com.leclowndu93150.thaumaturge.registry.TTRecipeTypes.INFUSION.get())) {
            if ((Object) holder.value() instanceof dev.movingcastle.gadomancy.familiar.FamiliarInfusionRecipe r && r.augment().isPresent()) {
                recipes++;
                if (r.previousLevel() >= r.augment().get().maxLevel()) {
                    problems.add(holder.id() + " takes a familiar already at the cap");
                }
            }
        }
        if (recipes != 19) {
            problems.add(recipes + " upgrade recipes, expected 19");
        }
        TestSupport.done(helper, problems);
    }

    private static Object[] stripZero(Object[] pairs) {
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (!pairs[i + 1].equals(0)) {
                out.add(pairs[i]);
                out.add(pairs[i + 1]);
            }
        }
        return out.toArray();
    }

    /** Conflicts and the element precondition refuse (fire on a shock familiar, range on damage, damage on a plain one); a legal pair matches. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_upgrade_conflicts_and_precondition_refuse(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ResourceKey<IAspect> aspect = TTAspects.AER;
        var fire1 = famRecipe(level, "fire_1");
        if (matches(level, fire1, inputFor(level, fire1, famAt(aspect, FamiliarAugment.SHOCK, 1), aspect))) {
            problems.add("fire I matches a shock familiar");
        }
        var range1 = famRecipe(level, "range_1");
        if (matches(level, range1, inputFor(level, range1, famAt(aspect, FamiliarAugment.SHOCK, 1, FamiliarAugment.DAMAGE, 1), aspect))) {
            problems.add("range I matches a familiar that has damage");
        }
        var speed1 = famRecipe(level, "speed_1");
        if (matches(level, speed1, inputFor(level, speed1, famAt(aspect, FamiliarAugment.SHOCK, 1, FamiliarAugment.RANGE, 1), aspect))) {
            problems.add("speed I matches a familiar that has range");
        }
        var damage1 = famRecipe(level, "damage_1");
        if (matches(level, damage1, inputFor(level, damage1, famAt(aspect), aspect))) {
            problems.add("damage I matches a plain familiar (no element)");
        }
        if (!matches(level, damage1, inputFor(level, damage1, famAt(aspect, FamiliarAugment.WEAKNESS, 1), aspect))) {
            problems.add("damage I does not match a weakness familiar");
        }
        if (!matches(level, range1, inputFor(level, range1, famAt(aspect, FamiliarAugment.POISON, 2), aspect))) {
            problems.add("range I does not match a poison II familiar");
        }
        TestSupport.done(helper, problems);
    }

    private static final Map<String, int[]> CELLS = Map.of("ethereal_familiar", new int[] {5, 1}, "familiar_shock", new int[] {3, -1},
            "familiar_fire", new int[] {6, -1}, "familiar_poison", new int[] {3, 2}, "familiar_weakness", new int[] {2, 0},
            "familiar_damage", new int[] {8, 2}, "familiar_range", new int[] {6, 4}, "familiar_speed", new int[] {8, 5});

    private static com.leclowndu93150.thaumaturge.api.research.IResearchEntry entry(ServerLevel level, String id) {
        return level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY)
                .get(dev.movingcastle.gadomancy.Gadomancy.id(id));
    }

    /** The 8 entries load in their cells with the parents of the original; every recipe the entries list exists. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_familiar_entries_load_in_their_cells(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Map<String, List<String>> parents = Map.of(
                "ethereal_familiar", List.of("thaumaturge:runic_shielding"),
                "familiar_shock", List.of("gadomancy:ethereal_familiar"), "familiar_fire", List.of("gadomancy:ethereal_familiar"),
                "familiar_poison", List.of("gadomancy:ethereal_familiar"), "familiar_weakness", List.of("gadomancy:ethereal_familiar"),
                "familiar_damage", List.of("gadomancy:ethereal_familiar", "thaumaturge:base_eldritch"),
                "familiar_range", List.of("gadomancy:ethereal_familiar"),
                "familiar_speed", List.of("gadomancy:familiar_damage", "gadomancy:familiar_range", "thaumaturge:primordial_pearl"));
        for (var cell : CELLS.entrySet()) {
            var entry = entry(level, cell.getKey());
            if (entry == null) {
                problems.add(cell.getKey() + " is not loaded");
                continue;
            }
            if (entry.column() != cell.getValue()[0] || entry.row() != cell.getValue()[1]) {
                problems.add(cell.getKey() + " is at (" + entry.column() + ", " + entry.row() + "), expected (" + cell.getValue()[0] + ", " + cell.getValue()[1] + ")");
            }
            List<String> have = entry.parents().stream().map(p -> p.id().toString()).sorted().toList();
            if (!have.equals(parents.get(cell.getKey()).stream().sorted().toList())) {
                problems.add(cell.getKey() + " parents " + have);
            }
            for (var parent : entry.parents()) {
                if (level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY).get(parent.id()) == null) {
                    problems.add(cell.getKey() + " has a parent that is not loaded: " + parent.id());
                }
            }
            for (var stage : entry.stages()) {
                for (var recipe : stage.recipes()) {
                    if (level.getRecipeManager().byKey(recipe).isEmpty()) {
                        problems.add(cell.getKey() + " lists the missing recipe " + recipe);
                    }
                }
            }
        }
        // the recipes shown: shock 3, fire 3, poison 3, weakness 3, damage 3, range 2, speed 2, base 1
        Map<String, Integer> shown = Map.of("ethereal_familiar", 1, "familiar_shock", 3, "familiar_fire", 3, "familiar_poison", 3, "familiar_weakness", 3,
                "familiar_damage", 3, "familiar_range", 2, "familiar_speed", 2);
        for (var e : shown.entrySet()) {
            var entry = entry(level, e.getKey());
            int n = entry == null ? -1 : entry.stages().stream().mapToInt(s -> s.recipes().size()).sum();
            if (n != e.getValue()) {
                problems.add(e.getKey() + " lists " + n + " recipes, expected " + e.getValue());
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The add-on aspect rule: Lightning Impact has ventus 2 when Thaumic Additions is loaded (aer 3 otherwise, both in aer 6 with AIR's 3); Silverwood has corpus 2 (victus 3). */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_addon_aspects_with_their_fallbacks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var access = level.registryAccess();
        ResourceKey<IAspect> ventus = ResourceKey.create(IAspect.REGISTRY_KEY, net.minecraft.resources.ResourceLocation.parse("thaumadditions:ventus"));
        ResourceKey<IAspect> corpus = ResourceKey.create(IAspect.REGISTRY_KEY, net.minecraft.resources.ResourceLocation.parse("forbiddenmagic:corpus"));
        var shock = entry(level, "familiar_shock");
        var silver = entry(level, "golem_silverwood");
        boolean additions = net.neoforged.fml.ModList.get().isLoaded("thaumadditions");
        boolean fm = net.neoforged.fml.ModList.get().isLoaded("forbiddenmagic");
        if (shock == null || silver == null) {
            problems.add("an entry is not loaded");
            TestSupport.done(helper, problems);
            return;
        }
        if (additions) {
            if (shock.noteAspects().amountOf(ventus, access) != 2 || shock.noteAspects().amountOf(TTAspects.AER, access) != 3) {
                problems.add("Lightning Impact with Thaumic Additions: " + shock.noteAspects() + ", expected ventus 2 and aer 3");
            }
        } else if (shock.noteAspects().amountOf(TTAspects.AER, access) != 6) {
            problems.add("Lightning Impact without Thaumic Additions: " + shock.noteAspects() + ", expected aer 6 (3 fallback + 3)");
        }
        if (fm) {
            if (silver.noteAspects().amountOf(corpus, access) != 2 || silver.noteAspects().amountOf(TTAspects.VICTUS, access) != 0) {
                problems.add("Silverwood with Forbidden Magic: " + silver.noteAspects() + ", expected corpus 2 and no victus");
            }
        } else if (silver.noteAspects().amountOf(TTAspects.VICTUS, access) != 3) {
            problems.add("Silverwood without Forbidden Magic: " + silver.noteAspects() + ", expected victus 3");
        }
        // the fallback files in the mod's own data (the values the rule asks for)
        problems.addAll(fallbackFile("/data/gadomancy/thaumaturge/research_entry/familiar_shock.json", "thaumaturge:aer", 6, "thaumadditions:ventus"));
        problems.addAll(fallbackFile("/data/gadomancy/thaumaturge/research_entry/golem_silverwood.json", "thaumaturge:victus", 3, "forbiddenmagic:corpus"));
        // the add-on files hold the add-on aspect
        problems.addAll(fallbackFile("/resourcepacks/addon_thaumadditions/data/gadomancy/thaumaturge/research_entry/familiar_shock.json", "thaumadditions:ventus", 2, null));
        problems.addAll(fallbackFile("/resourcepacks/addon_forbiddenmagic/data/gadomancy/thaumaturge/research_entry/golem_silverwood.json", "forbiddenmagic:corpus", 2, null));
        TestSupport.done(helper, problems);
    }

    /** Reads an entry file from the mod and checks one note aspect's amount; {@code absent} must not occur in it. */
    private static List<String> fallbackFile(String path, String aspect, int amount, String absent) {
        List<String> problems = new ArrayList<>();
        try (var in = dev.movingcastle.gadomancy.Gadomancy.class.getResourceAsStream(path)) {
            if (in == null) {
                problems.add(path + " is missing");
                return problems;
            }
            var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            int got = 0;
            for (var n : json.getAsJsonArray("note_aspects")) {
                String id = n.getAsJsonObject().get("aspect").getAsString();
                if (id.equals(aspect)) {
                    got += n.getAsJsonObject().get("amount").getAsInt();
                }
                if (id.equals(absent)) {
                    problems.add(path + " names " + absent);
                }
            }
            if (got != amount) {
                problems.add(path + " carries " + aspect + " " + got + ", expected " + amount);
            }
        } catch (java.io.IOException e) {
            problems.add(path + ": " + e);
        }
        return problems;
    }

    /** Damage and range stay locked until any one of the four elements is researched (the original's IfAnyParentResearchItem, host unlock conditions). */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_damage_and_range_need_any_one_element(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "famres");
        PlayerKnowledge knowledge = (PlayerKnowledge) PlayerResearchAccess.of(player);
        com.leclowndu93150.thaumaturge.api.capability.PlayerResearch research = knowledge;
        for (String locked : List.of("familiar_damage", "familiar_range")) {
            var id = dev.movingcastle.gadomancy.Gadomancy.id(locked);
            if (com.leclowndu93150.thaumaturge.api.research.ResearchUnlockConditions.passes(player, research, id)) {
                problems.add(locked + " is open with no element researched");
            }
        }
        if (!com.leclowndu93150.thaumaturge.api.research.ResearchUnlockConditions.passes(player, research, dev.movingcastle.gadomancy.Gadomancy.id("familiar_shock"))) {
            problems.add("an element entry is locked by the any-element rule");
        }
        for (String element : List.of("familiar_shock", "familiar_fire", "familiar_poison", "familiar_weakness")) {
            var id = dev.movingcastle.gadomancy.Gadomancy.id(element);
            knowledge.learn(id);
            knowledge.markComplete(id);
            for (String open : List.of("familiar_damage", "familiar_range")) {
                if (!com.leclowndu93150.thaumaturge.api.research.ResearchUnlockConditions.passes(player, research, dev.movingcastle.gadomancy.Gadomancy.id(open))) {
                    problems.add(open + " stays locked with " + element + " researched");
                }
            }
            knowledge.clearComplete(id);
            for (String locked : List.of("familiar_damage", "familiar_range")) {
                if (com.leclowndu93150.thaumaturge.api.research.ResearchUnlockConditions.passes(player, research, dev.movingcastle.gadomancy.Gadomancy.id(locked))) {
                    problems.add(locked + " is open with " + element + " cleared");
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ G5-3: Thaumic Sight

    private static final net.minecraft.resources.ResourceLocation SIGHT_RECIPE = dev.movingcastle.gadomancy.Gadomancy.id("infusion_enchantment/thaumic_sight");

    private static ItemStack sightHelmet(ServerLevel level) {
        ItemStack helmet = new ItemStack(net.minecraft.world.item.Items.IRON_HELMET);
        helmet.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(dev.movingcastle.gadomancy.sight.ThaumicSight.KEY), 1);
        return helmet;
    }

    private static com.leclowndu93150.thaumaturge.content.infusion.InfusionInput sightInput(ItemStack centre) {
        return new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(centre, List.of(new ItemStack(TTItems.GOGGLES_REVEALING.get()),
                new ItemStack(TTItems.SALIS_MUNDUS.get()), new ItemStack(TTItems.SALIS_MUNDUS.get())));
    }

    /** The enchantment: registered, level 1, helmets only, in no vanilla enchantment tag, never offered by the table. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_sight_enchantment_is_head_armour_level_one_and_out_of_every_tag(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var registry = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var holder = registry.get(dev.movingcastle.gadomancy.sight.ThaumicSight.KEY).orElse(null);
        if (holder == null) {
            problems.add("gadomancy:thaumic_sight is not registered");
            TestSupport.done(helper, problems);
            return;
        }
        if (holder.value().getMaxLevel() != 1) {
            problems.add("max level " + holder.value().getMaxLevel());
        }
        if (holder.value().getWeight() != 1 || holder.value().getAnvilCost() != 8) {
            problems.add("weight " + holder.value().getWeight() + " anvil cost " + holder.value().getAnvilCost());
        }
        if (holder.value().getMinCost(1) != 15 || holder.value().getMaxCost(1) != 65) {
            problems.add("costs " + holder.value().getMinCost(1) + ".." + holder.value().getMaxCost(1) + ", expected 15..65");
        }
        for (var helmet : List.of(net.minecraft.world.item.Items.IRON_HELMET, net.minecraft.world.item.Items.DIAMOND_HELMET, net.minecraft.world.item.Items.TURTLE_HELMET,
                TTItems.GOGGLES_REVEALING.get())) {
            if (!new ItemStack(helmet).supportsEnchantment(holder)) {
                problems.add(helmet + " does not support it");
            }
        }
        for (var other : List.of(net.minecraft.world.item.Items.IRON_CHESTPLATE, net.minecraft.world.item.Items.IRON_SWORD, net.minecraft.world.item.Items.STICK)) {
            if (new ItemStack(other).supportsEnchantment(holder)) {
                problems.add(other + " supports it");
            }
        }
        for (var tag : List.of(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE, net.minecraft.tags.EnchantmentTags.TRADEABLE,
                net.minecraft.tags.EnchantmentTags.ON_RANDOM_LOOT, net.minecraft.tags.EnchantmentTags.NON_TREASURE, net.minecraft.tags.EnchantmentTags.TREASURE,
                net.minecraft.tags.EnchantmentTags.ON_TRADED_EQUIPMENT, net.minecraft.tags.EnchantmentTags.ON_MOB_SPAWN_EQUIPMENT,
                net.minecraft.tags.EnchantmentTags.CURSE, net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE)) {
            if (holder.is(tag)) {
                problems.add("it is in the tag " + tag.location());
            }
        }
        registry.listTags().forEach(named -> {
            if (named.key().location().getPath().startsWith("trades/") && holder.is(named.key())) {
                problems.add("it is in the tag " + named.key().location());
            }
        });
        // the table: the enchantment list of a helmet at level 30, many seeds, never holds it
        var table = registry.get(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE).orElseThrow();
        for (int seed = 0; seed < 400; seed++) {
            for (int power : new int[] {1, 15, 30, 45}) {
                for (var instance : net.minecraft.world.item.enchantment.EnchantmentHelper.selectEnchantment(RandomSource.create(seed),
                        new ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET), power, table.stream())) {
                    if (instance.enchantment.is(dev.movingcastle.gadomancy.sight.ThaumicSight.KEY)) {
                        problems.add("the table offered it (seed " + seed + ", power " + power + ")");
                    }
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /** The recipe resolves in the host's enchantment infusion type, its ingredients exist, the host scan finds it and not another recipe. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_sight_recipe_resolves_and_is_the_one_the_matrix_finds(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var holder = level.getRecipeManager().byKey(SIGHT_RECIPE).orElse(null);
        if (holder == null || !(holder.value() instanceof dev.movingcastle.gadomancy.sight.ThaumicSightRecipe recipe)) {
            problems.add("no thaumic sight recipe");
            TestSupport.done(helper, problems);
            return;
        }
        if (recipe.getType() != com.leclowndu93150.thaumaturge.registry.TTRecipeTypes.INFUSION_ENCHANTMENT.get()) {
            problems.add("wrong recipe type " + recipe.getType());
        }
        if (level.getRecipeManager().getAllRecipesFor(com.leclowndu93150.thaumaturge.registry.TTRecipeTypes.INFUSION_ENCHANTMENT.get()).stream()
                .noneMatch(h -> h.id().equals(SIGHT_RECIPE))) {
            problems.add("the host's enchantment infusion type does not list it (book and JEI would not show it)");
        }
        var access = level.registryAccess();
        if (recipe.instability() != 2 || recipe.aspects().amountOf(TTAspects.SENSUS, access) != 16 || recipe.aspects().amountOf(TTAspects.PRAECANTATIO, access) != 8
                || recipe.aspects().totalAmount() != 24) {
            problems.add("instability " + recipe.instability() + " aspects " + recipe.aspects() + ", expected 2 and sensus 16 + praecantatio 8");
        }
        if (recipe.researchGate().isEmpty() || !recipe.researchGate().get().entry().equals(dev.movingcastle.gadomancy.Gadomancy.id("revealer"))) {
            problems.add("research gate " + recipe.researchGate());
        }
        if (recipe.components().size() != 3 || recipe.components().stream().anyMatch(i -> i.isEmpty())) {
            problems.add("components " + recipe.components());
        }
        if (recipe.resultItem().isEmpty()) {
            problems.add("no display stack");
        }
        // the host scan: Thaumaturge's own recipes and ours, in its order, find this one for these inputs
        ServerPlayer player = TestSupport.player(helper, "sight");
        var match = com.leclowndu93150.thaumaturge.content.infusion.InfusionRecipeMatcher.find(level, player, sightInput(new ItemStack(net.minecraft.world.item.Items.IRON_HELMET)));
        if (match == null || !match.holder().id().equals(SIGHT_RECIPE)) {
            problems.add("the matrix finds " + (match == null ? null : match.holder().id()) + " for a helmet + goggles + 2 salis mundus");
        }
        TestSupport.done(helper, problems);
    }

    /** What the recipe takes and gives: a helmet (with an enchantment and a name) matches and keeps everything; a second infusion and a chestplate refuse. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_sight_recipe_adds_the_enchantment_and_keeps_the_rest(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var recipe = (dev.movingcastle.gadomancy.sight.ThaumicSightRecipe) level.getRecipeManager().byKey(SIGHT_RECIPE).orElseThrow().value();
        var access = level.registryAccess();
        var enchants = access.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        ItemStack plain = new ItemStack(net.minecraft.world.item.Items.IRON_HELMET);
        var input = sightInput(plain);
        if (!recipe.matches(input, level)) {
            problems.add("a plain iron helmet does not match");
        } else {
            ItemStack out = recipe.jobResult(input, RandomSource.create(1L), access);
            if (!dev.movingcastle.gadomancy.sight.ThaumicSight.has(out) || out.getCount() != 1 || !out.is(net.minecraft.world.item.Items.IRON_HELMET)) {
                problems.add("the plain result is " + out);
            }
            var cost = recipe.jobEssentia(input);
            if (cost.amountOf(TTAspects.SENSUS, access) != 16 || cost.amountOf(TTAspects.PRAECANTATIO, access) != 8) {
                problems.add("a plain helmet costs " + cost);
            }
            var consumed = recipe.jobComponents(input);
            if (consumed == null || consumed.size() != 3) {
                problems.add("components consumed " + consumed);
            }
        }
        ItemStack rich = new ItemStack(net.minecraft.world.item.Items.IRON_HELMET);
        rich.enchant(enchants.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 3);
        rich.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Seer's Helm"));
        rich.setDamageValue(7);
        var richInput = sightInput(rich);
        if (!recipe.matches(richInput, level)) {
            problems.add("an enchanted, named helmet does not match");
        } else {
            ItemStack out = recipe.jobResult(richInput, RandomSource.create(5L), access);
            var enchantments = out.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
            if (!dev.movingcastle.gadomancy.sight.ThaumicSight.has(out) || enchantments.getLevel(enchants.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION)) != 3) {
                problems.add("the rich result lost an enchantment: " + enchantments);
            }
            if (out.getHoverName().getString().equals(rich.getItem().getDescription().getString()) || !"Seer's Helm".equals(out.getHoverName().getString())
                    || out.getDamageValue() != 7) {
                problems.add("the rich result lost its name or damage: " + out.getHoverName().getString() + " " + out.getDamageValue());
            }
            var cost = recipe.jobEssentia(richInput);
            if (cost.amountOf(TTAspects.SENSUS, access) != (int) (16 * 1.33F) || cost.amountOf(TTAspects.PRAECANTATIO, access) != (int) (8 * 1.33F)) {
                problems.add("one other enchantment costs " + cost + " (the host's x1.33)");
            }
            // the warp roll: with one other enchantment the host rolls one in ten (random.nextInt(10) < 1); with a seed that rolls 0 it adds one warp
            int warped = 0;
            for (int seed = 0; seed < 200; seed++) {
                if (recipe.jobResult(richInput, RandomSource.create(seed), access).getOrDefault(com.leclowndu93150.thaumaturge.registry.TTDataComponents.STACK_WARP.get(), 0) > 0) {
                    warped++;
                }
            }
            if (warped < 5 || warped > 45) {
                problems.add("a one-in-ten warp roll warped " + warped + " of 200");
            }
        }
        ItemStack sighted = sightHelmet(level);
        if (recipe.matches(sightInput(sighted), level)) {
            problems.add("a helmet that already has Thaumic Sight matches again");
        }
        if (recipe.matches(sightInput(new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE)), level)) {
            problems.add("a chestplate matches");
        }
        if (recipe.matches(sightInput(ItemStack.EMPTY), level)) {
            problems.add("an empty centre matches");
        }
        if (recipe.matches(new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(plain,
                List.of(new ItemStack(TTItems.GOGGLES_REVEALING.get()), new ItemStack(TTItems.SALIS_MUNDUS.get()))), level)) {
            problems.add("one salis mundus is enough");
        }
        if (recipe.matches(new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(plain,
                List.of(new ItemStack(net.minecraft.world.item.Items.IRON_HELMET), new ItemStack(TTItems.SALIS_MUNDUS.get()), new ItemStack(TTItems.SALIS_MUNDUS.get()))), level)) {
            problems.add("a plain helmet stands in for the goggles");
        }
        TestSupport.done(helper, problems);
    }

    /** The reveal: the mixin on {@code GogglesAccess.isRevealing}; head slot, Curios head slot, and the host goggles unchanged. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_sight_reveals_like_goggles(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var access = com.leclowndu93150.thaumaturge.api.items.GogglesAccess.class;
        ItemStack sighted = sightHelmet(level);
        if (!com.leclowndu93150.thaumaturge.api.items.GogglesAccess.isRevealing(sighted)) {
            problems.add("an enchanted helmet is not revealing");
        }
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.isRevealing(new ItemStack(net.minecraft.world.item.Items.IRON_HELMET))) {
            problems.add("a plain helmet is revealing");
        }
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.isRevealing(ItemStack.EMPTY)) {
            problems.add("an empty stack is revealing");
        }
        ItemStack other = new ItemStack(net.minecraft.world.item.Items.IRON_HELMET);
        other.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 2);
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.isRevealing(other)) {
            problems.add("a helmet with another enchantment is revealing");
        }
        if (!com.leclowndu93150.thaumaturge.api.items.GogglesAccess.isRevealing(new ItemStack(TTItems.GOGGLES_REVEALING.get()))) {
            problems.add("the host goggles stopped revealing");
        }
        // any head armour, not only helmets in the helmet sense: a chestplate cannot carry it, so only the head-armour supported items matter here
        ServerPlayer player = TestSupport.player(helper, "sight");
        var handler = CuriosApi.getCuriosInventory(player).orElseThrow(() -> new IllegalStateException("no Curios inventory"))
                .getStacksHandler("head").orElseThrow(() -> new IllegalStateException("no head slot")).getStacks();
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.wearsRevealingGear(player)) {
            problems.add("a bare player wears revealing gear");
        }
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, sighted.copy());
        if (!com.leclowndu93150.thaumaturge.api.items.GogglesAccess.wearsRevealingGear(player)) {
            problems.add("a player in the enchanted helmet does not wear revealing gear");
        }
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.wearsRevealingGear(player)) {
            problems.add("a player in a plain helmet wears revealing gear");
        }
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
        handler.setStackInSlot(0, sighted.copy());
        if (!com.leclowndu93150.thaumaturge.api.items.GogglesAccess.wearsRevealingGear(player)) {
            problems.add("the enchanted helmet in the Curios head slot (head slot empty) does not reveal");
        }
        handler.setStackInSlot(0, ItemStack.EMPTY);
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.wearsRevealingGear(player)) {
            problems.add("an emptied Curios head slot still reveals");
        }
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(TTItems.GOGGLES_REVEALING.get()));
        if (!com.leclowndu93150.thaumaturge.api.items.GogglesAccess.wearsRevealingGear(player)) {
            problems.add("the host goggles on the head do not reveal");
        }
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.wearsRevealingGear(null)) {
            problems.add("null wears revealing gear");
        }
        // no vis discount from the enchantment: the discount is an attribute of the goggles' item modifiers, not of the reveal
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, sighted.copy());
        if (com.leclowndu93150.thaumaturge.api.items.GogglesAccess.totalVisDiscount(player) != 0) {
            problems.add("the enchanted helmet gives a vis discount of " + com.leclowndu93150.thaumaturge.api.items.GogglesAccess.totalVisDiscount(player));
        }
        TestSupport.done(helper, problems);
    }

    /** The entry loads in its cell with both parents and lists its recipe. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_sight_entry_loads_in_its_cell(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var entry = entry(level, "revealer");
        if (entry == null) {
            problems.add("revealer is not loaded");
            TestSupport.done(helper, problems);
            return;
        }
        if (entry.column() != 1 || entry.row() != 3) {
            problems.add("revealer is at (" + entry.column() + ", " + entry.row() + "), expected (1, 3)");
        }
        List<String> have = entry.parents().stream().map(p -> p.id().toString()).sorted().toList();
        if (!have.equals(List.of("thaumaturge:infusion_enchantment", "thaumaturge:unlock_artifice"))) {
            problems.add("parents " + have);
        }
        for (var parent : entry.parents()) {
            if (level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY).get(parent.id()) == null) {
                problems.add("a parent is not loaded: " + parent.id());
            }
        }
        int recipes = entry.stages().stream().mapToInt(s -> s.recipes().size()).sum();
        if (recipes != 1 || entry.stages().stream().flatMap(s -> s.recipes().stream()).noneMatch(SIGHT_RECIPE::equals)) {
            problems.add("the entry lists " + entry.stages().stream().flatMap(s -> s.recipes().stream()).toList());
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ G5-4: Armour Disguise

    private static final net.minecraft.resources.ResourceLocation DISGUISE_RECIPE = dev.movingcastle.gadomancy.Gadomancy.id("infusion/armor_disguise");
    private static final net.minecraft.resources.ResourceLocation DISGUISE_TWIN = dev.movingcastle.gadomancy.Gadomancy.id("infusion/armor_disguise_transparent");

    private static ItemStack invisibilityPotion(net.minecraft.world.item.Item potion) {
        return net.minecraft.world.item.alchemy.PotionContents.createItemStack(potion, net.minecraft.world.item.alchemy.Potions.INVISIBILITY);
    }

    private static com.leclowndu93150.thaumaturge.content.infusion.InfusionInput disguiseInput(ItemStack centre, ItemStack disguise) {
        return new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(centre, List.of(new ItemStack(net.minecraft.world.item.Items.SLIME_BALL),
                new ItemStack(TTItems.QUICKSILVER.get()), new ItemStack(net.minecraft.world.item.Items.SLIME_BALL), new ItemStack(TTItems.QUICKSILVER.get()), disguise));
    }

    private static dev.movingcastle.gadomancy.disguise.ArmorDisguiseRecipe disguiseRecipe(ServerLevel level, net.minecraft.resources.ResourceLocation id) {
        var holder = level.getRecipeManager().byKey(id).orElse(null);
        return holder != null && holder.value() instanceof dev.movingcastle.gadomancy.disguise.ArmorDisguiseRecipe r ? r : null;
    }

    /** The recipe: type, numbers, gate, five pedestals, the display twin, and the host scan finds it for these inputs. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_disguise_recipe_resolves_and_is_the_one_the_matrix_finds(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var recipe = disguiseRecipe(level, DISGUISE_RECIPE);
        var twin = disguiseRecipe(level, DISGUISE_TWIN);
        if (recipe == null || twin == null) {
            problems.add("armor disguise recipes missing: " + recipe + ", " + twin);
            TestSupport.done(helper, problems);
            return;
        }
        if (recipe.getType() != com.leclowndu93150.thaumaturge.registry.TTRecipeTypes.INFUSION.get()) {
            problems.add("wrong recipe type " + recipe.getType());
        }
        var access = level.registryAccess();
        if (recipe.instability() != 0 || recipe.aspects().amountOf(TTAspects.AQUA, access) != 12 || recipe.aspects().amountOf(TTAspects.PRAEMUNIO, access) != 10
                || recipe.aspects().amountOf(TTAspects.PRAECANTATIO, access) != 8 || recipe.aspects().totalAmount() != 30) {
            problems.add("instability " + recipe.instability() + " aspects " + recipe.aspects() + ", expected 0 and aqua 12 + praemunio 10 + praecantatio 8");
        }
        for (var r : List.of(recipe, twin)) {
            if (r.researchGate().isEmpty() || !r.researchGate().get().entry().equals(dev.movingcastle.gadomancy.Gadomancy.id("armor_disguise"))) {
                problems.add("research gate " + r.researchGate());
            }
            if (r.components().size() != 5 || r.components().stream().anyMatch(i -> i.isEmpty())) {
                problems.add("components " + r.components());
            }
        }
        ItemStack shown = recipe.resultItem();
        var shownDisguise = dev.movingcastle.gadomancy.disguise.Disguise.of(shown);
        if (!shown.is(net.minecraft.world.item.Items.IRON_CHESTPLATE) || shownDisguise == null || !shownDisguise.piece().is(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE)) {
            problems.add("display result " + shown + " " + shownDisguise);
        }
        var shownTwin = dev.movingcastle.gadomancy.disguise.Disguise.of(twin.resultItem());
        if (shownTwin == null || !shownTwin.transparent()) {
            problems.add("the potion page's result is not transparent: " + shownTwin);
        }
        if (twin.matches(disguiseInput(new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE), new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE)), level)) {
            problems.add("the display-only twin matches");
        }
        ServerPlayer player = TestSupport.player(helper, "disguise");
        TestSupport.grantResearch(player);
        var armour = com.leclowndu93150.thaumaturge.content.infusion.InfusionRecipeMatcher.find(level, player,
                disguiseInput(new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE), new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE)));
        if (armour == null || !armour.holder().id().equals(DISGUISE_RECIPE)) {
            problems.add("the matrix finds " + (armour == null ? null : armour.holder().id()) + " for iron + golden chestplate");
        }
        var potion = com.leclowndu93150.thaumaturge.content.infusion.InfusionRecipeMatcher.find(level, player,
                disguiseInput(new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE), invisibilityPotion(net.minecraft.world.item.Items.POTION)));
        if (potion == null || !potion.holder().id().equals(DISGUISE_RECIPE)) {
            problems.add("the matrix finds " + (potion == null ? null : potion.holder().id()) + " for iron chestplate + invisibility potion");
        }
        TestSupport.done(helper, problems);
    }

    /** The result is the centre with every component kept (enchantment, name) plus the disguise; armour value and attribute modifiers are untouched. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_disguise_result_keeps_the_stats(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var recipe = disguiseRecipe(level, DISGUISE_RECIPE);
        ItemStack centre = new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        centre.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 2);
        centre.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"));
        ItemStack golden = new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE);
        golden.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Shiny"));
        var input = disguiseInput(centre, golden);
        if (recipe == null || !recipe.matches(input, level)) {
            problems.add("iron chestplate + golden chestplate does not match");
            TestSupport.done(helper, problems);
            return;
        }
        ItemStack out = recipe.assemble(input, level.registryAccess());
        var disguise = dev.movingcastle.gadomancy.disguise.Disguise.of(out);
        if (disguise == null || disguise.transparent() || !disguise.piece().is(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE) || disguise.piece().getCount() != 1) {
            problems.add("disguise " + disguise);
        } else if (!"Shiny".equals(disguise.piece().getHoverName().getString())) {
            problems.add("the disguise piece lost its own components: " + disguise.piece().getHoverName().getString());
        }
        if (!out.is(net.minecraft.world.item.Items.IRON_CHESTPLATE) || out.getCount() != 1) {
            problems.add("result " + out);
        }
        if (out.getEnchantmentLevel(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION)) != 2
                || !"Mine".equals(out.getHoverName().getString())) {
            problems.add("the centre's enchantment or name was lost");
        }
        if (!java.util.Objects.equals(centre.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS), out.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS))
                || out.getItem() instanceof net.minecraft.world.item.ArmorItem a && a.getDefense() != 6) {
            problems.add("the attribute modifiers or armour value changed");
        }
        // the input stack itself is untouched, and the consumed list holds all five items
        if (dev.movingcastle.gadomancy.disguise.Disguise.isDisguised(centre)) {
            problems.add("the input centre was changed");
        }
        var consumed = recipe.jobComponents(input);
        if (consumed == null || consumed.size() != 5) {
            problems.add("consumed " + consumed);
        }
        // the component survives the network and save codecs
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        dev.movingcastle.gadomancy.disguise.Disguise.STREAM_CODEC.encode(buf, disguise);
        var back = dev.movingcastle.gadomancy.disguise.Disguise.STREAM_CODEC.decode(buf);
        if (!back.equals(disguise)) {
            problems.add("stream codec round trip " + back);
        }
        var saved = dev.movingcastle.gadomancy.disguise.Disguise.CODEC.encodeStart(net.minecraft.resources.RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), disguise).result().orElse(null);
        var loaded = saved == null ? null : dev.movingcastle.gadomancy.disguise.Disguise.CODEC.parse(net.minecraft.resources.RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), saved).result().orElse(null);
        if (loaded == null || !loaded.equals(disguise)) {
            problems.add("save codec round trip " + loaded);
        }
        TestSupport.done(helper, problems);
    }

    /** Slot rules (user Q8 a): the same slot only; pumpkin, mob heads and the turtle helmet count; the elytra and a disguised piece never do. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_disguise_slot_rules(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var recipe = disguiseRecipe(level, DISGUISE_RECIPE);
        ItemStack ironChest = new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        ItemStack ironHelmet = new ItemStack(net.minecraft.world.item.Items.IRON_HELMET);
        record Case(String what, ItemStack centre, ItemStack disguise, boolean expected) {
        }
        ItemStack already = new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        already.set(GDataComponents.DISGUISE.get(), dev.movingcastle.gadomancy.disguise.Disguise.TRANSPARENT);
        ItemStack alreadyGolden = new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE);
        alreadyGolden.set(GDataComponents.DISGUISE.get(), new dev.movingcastle.gadomancy.disguise.Disguise(new ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE)));
        List<Case> cases = List.of(
                new Case("chestplate as chestplate", ironChest, new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE), true),
                new Case("chestplate and helmet", ironChest, new ItemStack(net.minecraft.world.item.Items.GOLDEN_HELMET), false),
                new Case("helmet and chestplate", ironHelmet, new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE), false),
                new Case("boots as boots", new ItemStack(net.minecraft.world.item.Items.IRON_BOOTS), new ItemStack(net.minecraft.world.item.Items.LEATHER_BOOTS), true),
                new Case("leggings as leggings", new ItemStack(net.minecraft.world.item.Items.IRON_LEGGINGS), new ItemStack(net.minecraft.world.item.Items.GOLDEN_LEGGINGS), true),
                new Case("carved pumpkin on a helmet", ironHelmet, new ItemStack(net.minecraft.world.item.Items.CARVED_PUMPKIN), true),
                new Case("helmet on a carved pumpkin", new ItemStack(net.minecraft.world.item.Items.CARVED_PUMPKIN), ironHelmet, true),
                new Case("zombie head on a helmet", ironHelmet, new ItemStack(net.minecraft.world.item.Items.ZOMBIE_HEAD), true),
                new Case("zombie head on a chestplate", ironChest, new ItemStack(net.minecraft.world.item.Items.ZOMBIE_HEAD), false),
                new Case("turtle helmet on a helmet", ironHelmet, new ItemStack(net.minecraft.world.item.Items.TURTLE_HELMET), true),
                new Case("turtle helmet as the centre", new ItemStack(net.minecraft.world.item.Items.TURTLE_HELMET), ironHelmet, true),
                new Case("elytra as the centre", new ItemStack(net.minecraft.world.item.Items.ELYTRA), ironChest, false),
                new Case("elytra as the disguise", ironChest, new ItemStack(net.minecraft.world.item.Items.ELYTRA), false),
                new Case("elytra on elytra", new ItemStack(net.minecraft.world.item.Items.ELYTRA), new ItemStack(net.minecraft.world.item.Items.ELYTRA), false),
                new Case("a sword as the centre", new ItemStack(net.minecraft.world.item.Items.IRON_SWORD), ironChest, false),
                new Case("a stick as the disguise", ironChest, new ItemStack(net.minecraft.world.item.Items.STICK), false),
                new Case("an empty centre", ItemStack.EMPTY, ironChest, false),
                new Case("an already disguised centre", already, new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE), false),
                new Case("an already disguised disguise", ironChest, alreadyGolden, false));
        if (recipe == null) {
            problems.add("no recipe");
        } else {
            for (Case c : cases) {
                boolean got = recipe.matches(disguiseInput(c.centre(), c.disguise()), level);
                if (got != c.expected()) {
                    problems.add(c.what() + ": matches " + got + ", expected " + c.expected());
                }
            }
            // a wrong component set, and a disguise missing, never match
            var four = new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(ironChest, List.of(new ItemStack(net.minecraft.world.item.Items.SLIME_BALL),
                    new ItemStack(TTItems.QUICKSILVER.get()), new ItemStack(net.minecraft.world.item.Items.SLIME_BALL), new ItemStack(TTItems.QUICKSILVER.get())));
            if (recipe.matches(four, level)) {
                problems.add("four items (no disguise) match");
            }
            var wrong = new com.leclowndu93150.thaumaturge.content.infusion.InfusionInput(ironChest, List.of(new ItemStack(net.minecraft.world.item.Items.SLIME_BALL),
                    new ItemStack(net.minecraft.world.item.Items.SLIME_BALL), new ItemStack(net.minecraft.world.item.Items.SLIME_BALL), new ItemStack(TTItems.QUICKSILVER.get()),
                    new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE)));
            if (recipe.matches(wrong, level)) {
                problems.add("three slime balls and one quicksilver match");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** An invisibility potion (plain, splash, lingering, long, or a custom effect) gives a transparent result; water and other potions refuse. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_disguise_invisibility_potion_makes_it_transparent(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var recipe = disguiseRecipe(level, DISGUISE_RECIPE);
        ItemStack chest = new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        ItemStack custom = new ItemStack(net.minecraft.world.item.Items.POTION);
        custom.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(java.util.Optional.empty(),
                java.util.Optional.empty(), List.of(new MobEffectInstance(MobEffects.INVISIBILITY, 600))));
        List<ItemStack> good = List.of(invisibilityPotion(net.minecraft.world.item.Items.POTION), invisibilityPotion(net.minecraft.world.item.Items.SPLASH_POTION),
                invisibilityPotion(net.minecraft.world.item.Items.LINGERING_POTION),
                net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION, net.minecraft.world.item.alchemy.Potions.LONG_INVISIBILITY),
                custom);
        ItemStack water = net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER);
        List<ItemStack> bad = List.of(water, net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION, net.minecraft.world.item.alchemy.Potions.SWIFTNESS),
                new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE), net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.TIPPED_ARROW,
                        net.minecraft.world.item.alchemy.Potions.INVISIBILITY));
        if (recipe == null) {
            problems.add("no recipe");
        } else {
            for (ItemStack potion : good) {
                var input = disguiseInput(chest, potion);
                if (!recipe.matches(input, level)) {
                    problems.add("an invisibility potion is refused: " + potion);
                    continue;
                }
                var disguise = dev.movingcastle.gadomancy.disguise.Disguise.of(recipe.assemble(input, level.registryAccess()));
                if (disguise == null || !disguise.transparent()) {
                    problems.add("the result is not transparent: " + disguise);
                }
            }
            for (ItemStack other : bad) {
                if (recipe.matches(disguiseInput(chest, other), level)) {
                    problems.add("accepted as a disguise: " + other);
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Spawns a disguised chestplate on a Purifying Fluid (or other) block inside a walled cell; after the delay, runs {@code check}. */
    private static void disguiseCell(GameTestHelper helper, int x, ItemStack worn, net.minecraft.world.level.block.state.BlockState fluid,
            java.util.function.BiConsumer<List<ItemEntity>, List<String>> check) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        BlockPos spot = at(helper, x, 2, 2);
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            level.setBlockAndUpdate(spot.relative(side), Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(spot.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(spot, fluid);
        ItemEntity item = new ItemEntity(level, spot.getX() + 0.5, spot.getY() + 0.3, spot.getZ() + 0.5, worn);
        item.setDeltaMovement(0, 0, 0);
        level.addFreshEntity(item);
        if (dev.movingcastle.gadomancy.disguise.DisguiseRemoval.trackedIn(level) < 1) {
            problems.add("the disguised item entity was not tracked at join");
        }
        helper.runAfterDelay(150, () -> {
            AABB around = new AABB(spot).inflate(1.5);
            List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, around);
            check.accept(items, problems);
            level.setBlockAndUpdate(spot, Blocks.AIR.defaultBlockState());
            items.forEach(ItemEntity::discard);
            TestSupport.done(helper, problems);
        });
    }

    private static ItemStack disguisedChest(dev.movingcastle.gadomancy.disguise.Disguise disguise) {
        ItemStack chest = new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        chest.set(GDataComponents.DISGUISE.get(), disguise);
        return chest;
    }

    /** A disguised chestplate in a Purifying Fluid source: the disguise comes off, the golden chestplate drops, the source block is used up. */
    @GameTest(batch = NUMBERS + "_purify_a", template = "empty", timeoutTicks = 220)
    public static void gear_disguise_purifying_source_removes_it(GameTestHelper helper) {
        BlockPos spot = at(helper, 0, 2, 2);
        disguiseCell(helper, 0, disguisedChest(new dev.movingcastle.gadomancy.disguise.Disguise(new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE))),
                com.leclowndu93150.thaumaturge.registry.TTBlocks.PURIFYING_FLUID.get().defaultBlockState(), (items, problems) -> {
                    long plain = items.stream().filter(i -> i.getItem().is(net.minecraft.world.item.Items.IRON_CHESTPLATE) && !dev.movingcastle.gadomancy.disguise.Disguise.isDisguised(i.getItem())).count();
                    long golden = items.stream().filter(i -> i.getItem().is(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE)).count();
                    if (plain != 1 || golden != 1 || items.size() != 2) {
                        problems.add("after the delay: " + items.stream().map(i -> i.getItem().toString()).toList());
                    }
                    if (!helper.getLevel().getBlockState(spot).isAir()) {
                        problems.add("the source block is still " + helper.getLevel().getBlockState(spot));
                    }
                });
    }

    /** A transparent piece loses the disguise and the source block, and nothing drops. */
    @GameTest(batch = NUMBERS + "_purify_b", template = "empty", timeoutTicks = 220)
    public static void gear_disguise_transparent_drops_nothing(GameTestHelper helper) {
        BlockPos spot = at(helper, 0, 2, 2);
        disguiseCell(helper, 0, disguisedChest(dev.movingcastle.gadomancy.disguise.Disguise.TRANSPARENT),
                com.leclowndu93150.thaumaturge.registry.TTBlocks.PURIFYING_FLUID.get().defaultBlockState(), (items, problems) -> {
                    if (items.size() != 1 || !items.get(0).getItem().is(net.minecraft.world.item.Items.IRON_CHESTPLATE)
                            || dev.movingcastle.gadomancy.disguise.Disguise.isDisguised(items.get(0).getItem())) {
                        problems.add("after the delay: " + items.stream().map(i -> i.getItem().toString()).toList());
                    }
                    if (!helper.getLevel().getBlockState(spot).isAir()) {
                        problems.add("the source block is still " + helper.getLevel().getBlockState(spot));
                    }
                });
    }

    /** Flowing Purifying Fluid (not a source) and plain water do nothing. */
    @GameTest(batch = NUMBERS + "_purify_c", template = "empty", timeoutTicks = 220)
    public static void gear_disguise_flowing_fluid_and_water_do_nothing(GameTestHelper helper) {
        BlockPos flowSpot = at(helper, 0, 2, 2);
        disguiseCell(helper, 0, disguisedChest(new dev.movingcastle.gadomancy.disguise.Disguise(new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE))),
                com.leclowndu93150.thaumaturge.registry.TTBlocks.PURIFYING_FLUID.get().defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 3), (items, problems) -> {
                    if (items.size() != 1 || !dev.movingcastle.gadomancy.disguise.Disguise.isDisguised(items.get(0).getItem())) {
                        problems.add("flowing fluid: " + items.stream().map(i -> i.getItem().toString()).toList());
                    }
                });
    }

    @GameTest(batch = NUMBERS + "_purify_d", template = "empty", timeoutTicks = 220)
    public static void gear_disguise_water_does_nothing(GameTestHelper helper) {
        disguiseCell(helper, 0, disguisedChest(new dev.movingcastle.gadomancy.disguise.Disguise(new ItemStack(net.minecraft.world.item.Items.GOLDEN_CHESTPLATE))),
                Blocks.WATER.defaultBlockState(), (items, problems) -> {
                    if (items.size() != 1 || !dev.movingcastle.gadomancy.disguise.Disguise.isDisguised(items.get(0).getItem())) {
                        problems.add("water: " + items.stream().map(i -> i.getItem().toString()).toList());
                    }
                });
    }

    /** The entry loads in col -2 row 0 under infusion enchantment and lists both recipe pages. */
    @GameTest(batch = NUMBERS, template = "empty")
    public static void gear_disguise_entry_loads_in_its_cell(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var entry = entry(level, "armor_disguise");
        if (entry == null) {
            problems.add("armor_disguise is not loaded");
            TestSupport.done(helper, problems);
            return;
        }
        if (entry.column() != -2 || entry.row() != 0) {
            problems.add("armor_disguise is at (" + entry.column() + ", " + entry.row() + "), expected (-2, 0)");
        }
        List<String> have = entry.parents().stream().map(p -> p.id().toString()).sorted().toList();
        if (!have.equals(List.of("thaumaturge:infusion_enchantment"))) {
            problems.add("parents " + have);
        }
        for (var parent : entry.parents()) {
            if (level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY).get(parent.id()) == null) {
                problems.add("a parent is not loaded: " + parent.id());
            }
        }
        List<net.minecraft.resources.ResourceLocation> recipes = entry.stages().stream().flatMap(s -> s.recipes().stream()).toList();
        if (recipes.size() != 2 || !recipes.contains(DISGUISE_RECIPE) || !recipes.contains(DISGUISE_TWIN)) {
            problems.add("the entry lists " + recipes);
        }
        TestSupport.done(helper, problems);
    }
}
