package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.content.aspect.EntityAspects;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.research.pool.AspectPools;
import com.leclowndu93150.thaumaturge.content.wands.EntityAspectOrb;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import com.leclowndu93150.thaumaturge.registry.TTRecipeTypes;
import dev.movingcastle.thaumicbases.enchantment.TBEnchantInfusion;
import dev.movingcastle.thaumicbases.enchantment.TBEnchantmentEffects;
import dev.movingcastle.thaumicbases.enchantment.TBEnchantments;
import dev.movingcastle.thaumicbases.enchantment.TaintedNodeRoute;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.item.ItemExpireEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B8 part A: the five enchantments (registered numbers, exclusive sets, tags, Eldritch Bane's data damage, Tainted's damage and poison,
 * the three kill effects' pure cores and the death event, the five infusion recipes, the tainted node route, the research). Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB8Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";
    private static final String[] NAMES = {"elder_knowledge", "eldritch_bane", "magic_touch", "tainted", "vaporising"};

    private BasesB8Tests() {
    }

    /** A random source per seed; consecutive small seeds give correlated first draws in java.util.Random, so the seed is spread first. */
    private static RandomSource mix(int seed) {
        return RandomSource.create(seed * 0x9E3779B97F4A7C15L + 12345L);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static Holder<Enchantment> ench(ServerLevel level, ResourceKey<Enchantment> key) {
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    }

    private static ItemStack enchanted(ServerLevel level, ItemStack stack, ResourceKey<Enchantment> key, int lvl) {
        stack.enchant(ench(level, key), lvl);
        return stack;
    }

    private static LivingEntity mob(ServerLevel level, EntityType<?> type, BlockPos at) {
        Entity e = type.create(level);
        if (!(e instanceof LivingEntity living)) {
            throw new IllegalStateException(type + " is not a living entity");
        }
        living.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return living;
    }

    /** A 7x7 stone floor with six blocks of air above, 150 blocks over the test slot; returns its centre block. */
    private static BlockPos arena(GameTestHelper helper) {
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
        return centre;
    }

    private static void clear(ServerLevel level, BlockPos centre) {
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-3, -1, -3), centre.offset(3, 12, 3))) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 18);
            }
        }
        AABB box = new AABB(centre).inflate(8, 14, 8);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box)) {
            e.discard();
        }
        for (EntityAspectOrb e : level.getEntitiesOfClass(EntityAspectOrb.class, box)) {
            e.discard();
        }
    }

    // ---------------------------------------------------------------- registration

    /** The five enchantments with the design's numbers, the exclusive sets, the tags (Tainted at no table) and the damage data effect. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_enchantments_registered(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        // name, weight, max level, anvil cost, min cost at level 1 and 2, max cost at level 1 and 2
        Object[][] table = {{"elder_knowledge", 12, 5, 1, 6, 11, 11, 16}, {"eldritch_bane", 7, 5, 2, 6, 11, 11, 16},
                {"magic_touch", 11, 3, 1, 11, 16, 21, 26}, {"tainted", 9, 3, 2, 11, 16, 21, 26}, {"vaporising", 6, 3, 2, 11, 16, 21, 26}};
        TagKey<Enchantment> table_ = TagKey.create(Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace("in_enchanting_table"));
        TagKey<Enchantment> loot = TagKey.create(Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace("on_random_loot"));
        TagKey<Enchantment> trade = TagKey.create(Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace("tradeable"));
        for (Object[] row : table) {
            String name = (String) row[0];
            ResourceKey<Enchantment> key = ResourceKey.create(Registries.ENCHANTMENT, id(name));
            Holder<Enchantment> h = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key).orElse(null);
            if (h == null) {
                problems.add("enchantment " + name + " is not registered");
                continue;
            }
            Enchantment e = h.value();
            var def = e.definition();
            expect(problems, def.weight() == (int) row[1], name + " weight " + def.weight());
            expect(problems, def.maxLevel() == (int) row[2], name + " max level " + def.maxLevel());
            expect(problems, def.anvilCost() == (int) row[3], name + " anvil cost " + def.anvilCost());
            expect(problems, def.minCost().calculate(1) == (int) row[4] && def.minCost().calculate(2) == (int) row[6]
                    && def.maxCost().calculate(1) == (int) row[5] && def.maxCost().calculate(2) == (int) row[7],
                    name + " costs " + def.minCost().calculate(1) + "/" + def.maxCost().calculate(1) + " then " + def.minCost().calculate(2) + "/" + def.maxCost().calculate(2));
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            expect(problems, e.isSupportedItem(sword) && e.isPrimaryItem(sword), name + " does not take an iron sword");
            expect(problems, !e.isSupportedItem(new ItemStack(Items.IRON_PICKAXE)) && !e.isSupportedItem(new ItemStack(Items.BOW)), name + " takes a pickaxe or a bow");
            expect(problems, e.isSupportedItem(new ItemStack(BuiltInRegistries.ITEM.get(id("thauminite_sword")))), name + " refuses the thauminite sword");
            expect(problems, e.isSupportedItem(new ItemStack(BuiltInRegistries.ITEM.get(id("herobrines_scythe")))), name + " refuses Herobrine's Scythe (it is in the sword tag)");
            boolean four = !name.equals("tainted");
            expect(problems, h.is(table_) == four && h.is(loot) == four && h.is(trade) == four, name + " tags: table " + h.is(table_) + " loot " + h.is(loot) + " trade " + h.is(trade));
        }
        // exclusive sets: the four aspect-kill ones refuse each other; Eldritch Bane and the damage enchantments refuse each other; the rest mix
        String[] kill = {"elder_knowledge", "magic_touch", "tainted", "vaporising"};
        for (String a : kill) {
            for (String b : kill) {
                if (!a.equals(b)) {
                    expect(problems, !Enchantment.areCompatible(ench(level, ResourceKey.create(Registries.ENCHANTMENT, id(a))),
                            ench(level, ResourceKey.create(Registries.ENCHANTMENT, id(b)))), a + " and " + b + " are compatible");
                }
            }
        }
        Holder<Enchantment> bane = ench(level, TBEnchantments.ELDRITCH_BANE);
        for (var other : List.of(Enchantments.SHARPNESS, Enchantments.SMITE, Enchantments.BANE_OF_ARTHROPODS)) {
            expect(problems, !Enchantment.areCompatible(bane, ench(level, other)), "Eldritch Bane is compatible with " + other.location());
            expect(problems, !Enchantment.areCompatible(ench(level, other), bane), other.location() + " is compatible with Eldritch Bane");
        }
        for (var k : List.of(TBEnchantments.ELDER_KNOWLEDGE, TBEnchantments.MAGIC_TOUCH, TBEnchantments.TAINTED, TBEnchantments.VAPORISING)) {
            expect(problems, Enchantment.areCompatible(bane, ench(level, k)), "Eldritch Bane refuses " + k.location());
            expect(problems, Enchantment.areCompatible(ench(level, k), ench(level, Enchantments.SHARPNESS)), k.location() + " refuses Sharpness");
            expect(problems, Enchantment.areCompatible(ench(level, k), ench(level, Enchantments.FIRE_ASPECT)), k.location() + " refuses Fire Aspect");
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- Eldritch Bane and Tainted

    /** Eldritch Bane: +5 per level against an enderman and an eldritch mob, nothing against a zombie. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_eldritch_bane_damage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = helper.absolutePos(new BlockPos(2, 151, 2));
        DamageSource source = level.damageSources().generic();
        ItemStack sword2 = enchanted(level, new ItemStack(Items.IRON_SWORD), TBEnchantments.ELDRITCH_BANE, 2);
        ItemStack sword5 = enchanted(level, new ItemStack(Items.IRON_SWORD), TBEnchantments.ELDRITCH_BANE, 5);
        LivingEntity enderman = mob(level, EntityType.ENDERMAN, centre);
        LivingEntity zombie = mob(level, EntityType.ZOMBIE, centre);
        EntityType<?> crab = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(TT, "eldritch_crab"));
        float vsEnder2 = EnchantmentHelper.modifyDamage(level, sword2, enderman, source, 10.0f);
        float vsEnder5 = EnchantmentHelper.modifyDamage(level, sword5, enderman, source, 10.0f);
        float vsZombie = EnchantmentHelper.modifyDamage(level, sword5, zombie, source, 10.0f);
        expect(problems, vsEnder2 == 20.0f, "level 2 against an enderman: " + vsEnder2 + " (want 20)");
        expect(problems, vsEnder5 == 35.0f, "level 5 against an enderman: " + vsEnder5 + " (want 35)");
        expect(problems, vsZombie == 10.0f, "against a zombie: " + vsZombie + " (want 10)");
        if (crab == EntityType.PIG || !(BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.fromNamespaceAndPath(TT, "eldritch_crab")))) {
            problems.add("thaumaturge:eldritch_crab is not registered");
        } else {
            float vsCrab = EnchantmentHelper.modifyDamage(level, sword2, mob(level, crab, centre), source, 10.0f);
            expect(problems, vsCrab == 20.0f, "level 2 against an eldritch crab: " + vsCrab + " (want 20)");
        }
        TestSupport.done(helper, problems);
    }

    /** Tainted: 3 per level against a zombie (through the damage event), nothing against a tainted mob, Taint Poison with amplifier level - 1. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_tainted_damage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = helper.absolutePos(new BlockPos(2, 151, 2));
        ServerPlayer player = TestSupport.player(helper, "b8t");
        player.setItemInHand(InteractionHand.MAIN_HAND, enchanted(level, new ItemStack(Items.IRON_SWORD), TBEnchantments.TAINTED, 3));
        DamageSource hit = level.damageSources().playerAttack(player);
        LivingEntity zombie = mob(level, EntityType.ZOMBIE, centre);
        LivingEntity crawler = mob(level, BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(TT, "taint_crawler")), centre);
        LivingEntity tainted = crawler;
        // through the event, as a real hit
        LivingDamageEvent.Pre onZombie = new LivingDamageEvent.Pre(zombie, new DamageContainer(hit, 10.0f));
        NeoForge.EVENT_BUS.post(onZombie);
        expect(problems, onZombie.getNewDamage() == 19.0f, "level 3 Tainted against a zombie: " + onZombie.getNewDamage() + " (want 19)");
        MobEffectInstance poison = zombie.getEffect(TTMobEffects.FLUX_TAINT);
        expect(problems, poison != null && poison.getAmplifier() == 2 && poison.getDuration() <= 200 && poison.getDuration() > 190,
                "level 3 Tainted always poisons, amplifier 2, 200 ticks: " + poison);
        LivingDamageEvent.Pre onTainted = new LivingDamageEvent.Pre(tainted, new DamageContainer(hit, 10.0f));
        NeoForge.EVENT_BUS.post(onTainted);
        expect(problems, onTainted.getNewDamage() == 10.0f, "Tainted against a tainted mob: " + onTainted.getNewDamage() + " (want 10)");
        expect(problems, tainted.getEffect(TTMobEffects.FLUX_TAINT) == null, "a tainted mob was poisoned");
        // an arrow is not the player's hit (the original read the direct source)
        LivingEntity second = mob(level, EntityType.ZOMBIE, centre);
        LivingDamageEvent.Pre indirect = new LivingDamageEvent.Pre(second, new DamageContainer(level.damageSources().magic(), 10.0f));
        NeoForge.EVENT_BUS.post(indirect);
        expect(problems, indirect.getNewDamage() == 10.0f, "a non-player hit was changed: " + indirect.getNewDamage());
        // the pure core: level 1 poisons one time in three, level 2 one in two
        int poisoned1 = 0;
        int poisoned2 = 0;
        for (int seed = 0; seed < 300; seed++) {
            LivingEntity a = mob(level, EntityType.ZOMBIE, centre);
            float extra = TBEnchantmentEffects.tainted(a, 1, mix(seed));
            expect(problems, extra == 3.0f, "level 1 extra damage " + extra);
            if (a.hasEffect(TTMobEffects.FLUX_TAINT)) {
                poisoned1++;
            }
            LivingEntity b = mob(level, EntityType.ZOMBIE, centre);
            TBEnchantmentEffects.tainted(b, 2, mix(seed));
            if (b.hasEffect(TTMobEffects.FLUX_TAINT)) {
                poisoned2++;
            }
        }
        expect(problems, poisoned1 > 60 && poisoned1 < 140, "level 1 poisoned " + poisoned1 + " of 300 (want about 100, one in three)");
        expect(problems, poisoned2 > 110 && poisoned2 < 190, "level 2 poisoned " + poisoned2 + " of 300 (want about 150, one in two)");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the kill effects

    /** G2: amounts divide by 2.5, rounded, at least 1. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_host_scale(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int[][] table = {{1, 1}, {2, 1}, {3, 1}, {4, 2}, {5, 2}, {10, 4}, {15, 6}, {20, 8}, {25, 10}};
        for (int[] row : table) {
            expect(problems, TBEnchantmentEffects.scaled(row[0]) == row[1], "scaled(" + row[0] + ") = " + TBEnchantmentEffects.scaled(row[0]) + " (want " + row[1] + ")");
        }
        expect(problems, TBEnchantmentEffects.HOST_SCALE == 2.5f, "HOST_SCALE is " + TBEnchantmentEffects.HOST_SCALE);
        TestSupport.done(helper, problems);
    }

    private static AspectList list(ServerLevel level, Object... pairs) {
        AspectList out = AspectList.EMPTY;
        for (int i = 0; i < pairs.length; i += 2) {
            @SuppressWarnings("unchecked")
            ResourceKey<com.leclowndu93150.thaumaturge.api.aspect.IAspect> key = (ResourceKey<com.leclowndu93150.thaumaturge.api.aspect.IAspect>) pairs[i];
            out = out.add(Aspects.resolve(level, key), (int) pairs[i + 1]);
        }
        return out;
    }

    /** Elder Wisdom: the roll is one in max(1, 7 - level); a roll that passes grants at least one and at most all of the mob's aspects, into the pool. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_elder_knowledge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "b8e");
        AspectList aspects = list(level, TTAspects.MORTUUS, 20, TTAspects.VICTUS, 10, TTAspects.HUMANUS, 5);
        int hits1 = 0;
        int hits5 = 0;
        int most = 0;
        for (int seed = 0; seed < 400; seed++) {
            int g1 = TBEnchantmentEffects.elderKnowledge(player, aspects, 1, mix(seed));
            int g5 = TBEnchantmentEffects.elderKnowledge(player, aspects, 5, mix(seed));
            hits1 += g1 > 0 ? 1 : 0;
            hits5 += g5 > 0 ? 1 : 0;
            most = Math.max(most, Math.max(g1, g5));
        }
        expect(problems, hits1 > 35 && hits1 < 100, "level 1 granted " + hits1 + " of 400 (want about 67, one in six)");
        expect(problems, hits5 > 150 && hits5 < 250, "level 5 granted " + hits5 + " of 400 (want about 200, one in two)");
        expect(problems, most >= 1 && most <= 3, "most points in one kill: " + most + " (the mob has three aspects)");
        int before = AspectPools.amount(player, Aspects.resolve(level, TTAspects.MORTUUS));
        for (int seed = 0; seed < 100 && AspectPools.amount(player, Aspects.resolve(level, TTAspects.MORTUUS)) == before; seed++) {
            TBEnchantmentEffects.elderKnowledge(player, aspects, 5, mix(seed));
        }
        expect(problems, AspectPools.amount(player, Aspects.resolve(level, TTAspects.MORTUUS)) > before, "the pool did not grow");
        TestSupport.done(helper, problems);
    }

    /** Magic Touched: orbs of primal aspects, each of 1 to the scaled amount, at most one per primal per round; none for a mob without aspects. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_magic_touch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            LivingEntity zombie = mob(level, EntityType.ZOMBIE, centre.above());
            // two primals of 10 each: 10 scales to 4, so every orb holds 1 to 4
            AspectList aspects = list(level, TTAspects.AER, 10, TTAspects.TERRA, 10);
            expect(problems, !aspects.isEmpty(), "no test aspects");
            int total = 0;
            int biggest = 0;
            int maxPerRun = 0;
            for (int seed = 0; seed < 60; seed++) {
                var orbs = TBEnchantmentEffects.magicTouch(level, zombie, aspects, 1, mix(seed));
                maxPerRun = Math.max(maxPerRun, orbs.size());
                total += orbs.size();
                for (EntityAspectOrb orb : orbs) {
                    biggest = Math.max(biggest, orb.getValue());
                    expect(problems, orb.getValue() >= 1 && orb.getValue() <= 4, "an orb holds " + orb.getValue() + " (want 1 to 4)");
                    expect(problems, orb.level() == level && orb.isAlive(), "an orb was not added to the world");
                }
            }
            expect(problems, total > 0, "level 1 never made an orb");
            expect(problems, maxPerRun <= 2, "level 1 made " + maxPerRun + " orbs in one kill from two primals (one round)");
            expect(problems, biggest == 4, "the biggest orb was " + biggest + " (want 4 reached)");
            int level3 = 0;
            for (int seed = 0; seed < 60; seed++) {
                level3 = Math.max(level3, TBEnchantmentEffects.magicTouch(level, zombie, aspects, 3, mix(seed)).size());
            }
            expect(problems, level3 > 2 && level3 <= 6, "level 3 made at most " + level3 + " orbs (want 3 to 6: up to three rounds of two primals)");
            expect(problems, TBEnchantmentEffects.magicTouch(level, zombie, AspectList.EMPTY, 3, RandomSource.create(1)).isEmpty(), "a mob without aspects made orbs");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** Vaporising: crystals of the mob's own aspects (a compound stays a compound), counts within max(1, scaled / 2), none at all one time in five at level... */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_vaporising(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            LivingEntity zombie = mob(level, EntityType.ZOMBIE, centre.above());
            AspectList aspects = list(level, TTAspects.VICTUS, 10, TTAspects.MORTUUS, 5);   // scaled 4 and 2: stacks of at most 2 and 1
            int stacks = 0;
            int runsWithDrops = 0;
            for (int seed = 0; seed < 200; seed++) {
                var drops = TBEnchantmentEffects.vaporising(level, zombie, aspects, 3, mix(seed));
                runsWithDrops += drops.isEmpty() ? 0 : 1;
                stacks += drops.size();
                for (ItemEntity drop : drops) {
                    ItemStack s = drop.getItem();
                    AspectInstance crystal = s.get(TTDataComponents.CRYSTAL_ASPECT.get());
                    expect(problems, s.is(TTItems.ESSENTIA_CRYSTAL.get()) && crystal != null && crystal.amount() == 1, "a drop is not a one-aspect crystal: " + s);
                    if (crystal != null) {
                        int cap = crystal.aspect().is(TTAspects.VICTUS) ? 2 : 1;
                        expect(problems, s.getCount() >= 1 && s.getCount() <= cap, "crystal stack of " + s.getCount() + " for " + crystal.aspect().getRegisteredName() + " (cap " + cap + ")");
                    }
                    expect(problems, Math.abs(drop.getY() - (zombie.getY() + zombie.getEyeHeight())) < 0.01, "a crystal is not at head height");
                }
            }
            // level 3: the roll is one in two
            expect(problems, runsWithDrops > 30 && runsWithDrops < 160, "level 3 made drops in " + runsWithDrops + " of 200 kills (the roll is one in two, then 50% each)");
            expect(problems, stacks > 0, "no crystals at all");
            expect(problems, TBEnchantmentEffects.vaporising(level, zombie, AspectList.EMPTY, 3, RandomSource.create(1)).isEmpty(), "a mob without aspects dropped crystals");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** The death event: a player's melee kill with a Vaporising sword drops crystals; a hit by anything else, or a bare hand, drops none. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_death_event(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            ServerPlayer player = TestSupport.player(helper, "b8d");
            LivingEntity probe = mob(level, EntityType.ZOMBIE, centre.above());
            expect(problems, !EntityAspects.of(probe).isEmpty(), "a zombie has no aspects in the host data");
            player.setItemInHand(InteractionHand.MAIN_HAND, enchanted(level, new ItemStack(Items.IRON_SWORD), TBEnchantments.VAPORISING, 3));
            for (int i = 0; i < 60; i++) {
                LivingEntity zombie = mob(level, EntityType.ZOMBIE, centre.above());
                NeoForge.EVENT_BUS.post(new LivingDeathEvent(zombie, level.damageSources().magic()));
            }
            expect(problems, level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8)).isEmpty(), "a non-player kill dropped crystals");
            for (int i = 0; i < 60; i++) {
                LivingEntity zombie = mob(level, EntityType.ZOMBIE, centre.above());
                NeoForge.EVENT_BUS.post(new LivingDeathEvent(zombie, level.damageSources().playerAttack(player)));
            }
            long crystals = level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8)).stream()
                    .filter(e -> e.getItem().is(TTItems.ESSENTIA_CRYSTAL.get())).count();
            expect(problems, crystals > 0, "60 kills with Vaporising III dropped no crystals");
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8))) {
                e.discard();
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            for (int i = 0; i < 60; i++) {
                LivingEntity zombie = mob(level, EntityType.ZOMBIE, centre.above());
                NeoForge.EVENT_BUS.post(new LivingDeathEvent(zombie, level.damageSources().playerAttack(player)));
            }
            expect(problems, level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8)).isEmpty(), "a plain sword dropped crystals");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- infusion

    private static List<ItemStack> parts(Object... items) {
        List<ItemStack> out = new ArrayList<>();
        for (Object o : items) {
            out.add(o instanceof ItemStack s ? s : new ItemStack((net.minecraft.world.item.Item) o));
        }
        return out;
    }

    private static List<ItemStack> componentsOf(String name) {
        var salis = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "salis_mundus"));
        var brain = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "brain"));
        var goo = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "tainted_goo"));
        var tendril = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "taint_tendril"));
        return switch (name) {
            case "elder_knowledge" -> parts(Items.PAPER, Items.PAPER, Items.PAPER, brain, salis);
            case "eldritch_bane" -> parts(Items.ENDER_PEARL, Items.ENDER_EYE, salis, salis);
            case "magic_touch" -> parts(salis, salis, salis, Items.PAPER);
            case "vaporising" -> parts(salis, salis, Items.DIAMOND);
            default -> parts(goo, tendril, salis);
        };
    }

    /** The five recipes: right type and serializer, gated on their own entry (Eldritch Bane's own id), match a sword, refuse a pickaxe, a conflicting enchantment and the top level; apply the level. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_infusion_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        for (String name : NAMES) {
            RecipeHolder<?> holder = level.getRecipeManager().byKey(id("infusion_enchantment/" + name)).orElse(null);
            if (holder == null || !(holder.value() instanceof TBEnchantInfusion recipe)) {
                problems.add("infusion recipe " + name + " is missing or of another class");
                continue;
            }
            ResourceKey<Enchantment> key = ResourceKey.create(Registries.ENCHANTMENT, id(name));
            expect(problems, recipe.getType() == TTRecipeTypes.INFUSION_ENCHANTMENT.get(), name + " is not of the host's infusion enchantment type");
            expect(problems, BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer()).equals(id("infusion_enchantment")), name + " serializer");
            expect(problems, holder.value() instanceof ResearchGated g && g.researchGate().isPresent() && g.researchGate().get().entry().equals(id(name)),
                    name + " is not gated on its own entry");
            int max = ench(level, key).value().getMaxLevel();
            List<ItemStack> comps = componentsOf(name);
            InfusionInput onSword = new InfusionInput(new ItemStack(Items.IRON_SWORD), new ArrayList<>(comps));
            expect(problems, recipe.matches(onSword, level), name + " does not match an iron sword");
            ItemStack made = recipe.jobResult(onSword, RandomSource.create(0L), level.registryAccess());
            expect(problems, TBEnchantments.level(made, key) == 1, name + " gave level " + TBEnchantments.level(made, key));
            InfusionInput second = new InfusionInput(made, new ArrayList<>(comps));
            expect(problems, recipe.matches(second, level), name + " does not go to level 2");
            ItemStack top = enchanted(level, new ItemStack(Items.IRON_SWORD), key, max);
            expect(problems, !recipe.matches(new InfusionInput(top, new ArrayList<>(comps)), level), name + " matches a sword at its top level");
            expect(problems, !recipe.matches(new InfusionInput(new ItemStack(Items.IRON_PICKAXE), new ArrayList<>(comps)), level), name + " matches a pickaxe");
            expect(problems, !recipe.matches(new InfusionInput(new ItemStack(Items.IRON_SWORD), parts(Items.PAPER)), level), name + " matches the wrong components");
            ResourceKey<Enchantment> conflict = name.equals("eldritch_bane") ? Enchantments.SHARPNESS : name.equals("elder_knowledge") ? TBEnchantments.VAPORISING : TBEnchantments.ELDER_KNOWLEDGE;
            if (name.equals("elder_knowledge")) {
                conflict = TBEnchantments.MAGIC_TOUCH;
            }
            ItemStack clash = enchanted(level, new ItemStack(Items.IRON_SWORD), conflict, 1);
            expect(problems, !recipe.matches(new InfusionInput(clash, new ArrayList<>(comps)), level), name + " matches a sword already holding " + conflict.location());
            ItemStack fine = enchanted(level, new ItemStack(Items.IRON_SWORD), Enchantments.FIRE_ASPECT, 1);
            expect(problems, recipe.matches(new InfusionInput(fine, new ArrayList<>(comps)), level), name + " refuses a sword with Fire Aspect");
            // Tainted costs vitium only; the others three aspects
            expect(problems, recipe.aspects().size() == (name.equals("tainted") ? 1 : 3), name + " aspects " + recipe.aspects());
        }
        // Eldritch Bane is no longer the misspelled key: its entry exists and is its own
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        expect(problems, entries.get(id("eldritch_bane")) != null, "the eldritch_bane entry is missing");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the tainted node route

    /** A sword despawning at the centre of a Tainted node gets Tainted 1 to 3 and 1000 ticks of life; nothing on a normal node, a pickaxe, a clashing sword or one that has it. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_tainted_node_route(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        BlockPos pos = centre.above(2);
        try {
            level.setBlock(pos, TTBlocks.NODE.get().defaultBlockState(), 3);
            BlockEntityNode node = level.getBlockEntity(pos) instanceof BlockEntityNode n ? n : null;
            if (node == null) {
                problems.add("the host node block has no node block entity");
                TestSupport.done(helper, problems);
                return;
            }
            node.setNodeType(NodeType.TAINTED);
            boolean[] seen = new boolean[4];
            for (int i = 0; i < 80; i++) {
                ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Items.DIAMOND_SWORD));
                ItemExpireEvent event = new ItemExpireEvent(item);
                NeoForge.EVENT_BUS.post(event);
                int got = TBEnchantments.level(item.getItem(), TBEnchantments.TAINTED);
                expect(problems, got >= 1 && got <= 3, "a sword on a tainted node got Tainted " + got);
                expect(problems, event.getExtraLife() == 1000, "extra life " + event.getExtraLife() + " (want 1000)");
                if (got >= 1 && got <= 3) {
                    seen[got] = true;
                }
                // once Tainted, the second despawn changes nothing
                ItemExpireEvent again = new ItemExpireEvent(item);
                NeoForge.EVENT_BUS.post(again);
                expect(problems, TBEnchantments.level(item.getItem(), TBEnchantments.TAINTED) == got && again.getExtraLife() == 0, "a Tainted sword was radiated again");
            }
            expect(problems, seen[1] && seen[2] && seen[3], "the levels 1, 2 and 3 were not all seen in 80 swords");
            // refusals
            ItemEntity pick = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Items.DIAMOND_PICKAXE));
            ItemExpireEvent pickEvent = new ItemExpireEvent(pick);
            NeoForge.EVENT_BUS.post(pickEvent);
            expect(problems, TBEnchantments.level(pick.getItem(), TBEnchantments.TAINTED) == 0 && pickEvent.getExtraLife() == 0, "a pickaxe was radiated");
            ItemEntity clash = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5,
                    enchanted(level, new ItemStack(Items.DIAMOND_SWORD), TBEnchantments.VAPORISING, 2));
            NeoForge.EVENT_BUS.post(new ItemExpireEvent(clash));
            expect(problems, TBEnchantments.level(clash.getItem(), TBEnchantments.TAINTED) == 0, "a sword with Vaporising was radiated");
            ItemEntity fine = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5,
                    enchanted(level, new ItemStack(Items.DIAMOND_SWORD), Enchantments.SHARPNESS, 2));
            NeoForge.EVENT_BUS.post(new ItemExpireEvent(fine));
            expect(problems, TBEnchantments.level(fine.getItem(), TBEnchantments.TAINTED) > 0, "a Sharpness sword was refused");
            // a normal node does nothing; a sword away from the node does nothing
            node.setNodeType(NodeType.NORMAL);
            ItemEntity normal = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Items.DIAMOND_SWORD));
            ItemExpireEvent normalEvent = new ItemExpireEvent(normal);
            NeoForge.EVENT_BUS.post(normalEvent);
            expect(problems, TBEnchantments.level(normal.getItem(), TBEnchantments.TAINTED) == 0 && normalEvent.getExtraLife() == 0, "a normal node radiated a sword");
            node.setNodeType(NodeType.TAINTED);
            ItemEntity away = new ItemEntity(level, pos.getX() + 2.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Items.DIAMOND_SWORD));
            NeoForge.EVENT_BUS.post(new ItemExpireEvent(away));
            expect(problems, TBEnchantments.level(away.getItem(), TBEnchantments.TAINTED) == 0, "a sword beside the node was radiated");
            expect(problems, TaintedNodeRoute.radiate(level, pos.east(5), new ItemStack(Items.DIAMOND_SWORD), RandomSource.create(1)) == 0, "radiate worked away from a node");
        } finally {
            level.removeBlock(pos, false);
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- research

    /** The stub and the five entries: the original's cells, the hidden host parent, the recipe page, warp 3 for Tainted. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_enchantment_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        // name, column, row
        Object[][] table = {{"enchantments", -3, 2}, {"elder_knowledge", -5, 3}, {"eldritch_bane", -4, 4}, {"magic_touch", -4, 2}, {"vaporising", -3, 3}, {"tainted", -5, 4}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath(TT, "infusion_enchantment")) && p.inherit()),
                    name + " lacks the hidden host parent: " + e.parents());
            if (name.equals("enchantments")) {
                expect(problems, e.stages().size() == 1, "the stub has " + e.stages().size() + " stages");
                continue;
            }
            expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(id("enchantments")) && !p.inherit()), name + " parents " + e.parents());
            expect(problems, e.stages().size() == 2 && e.stages().get(1).recipes().size() == 1, name + " has no single recipe page");
            for (var recipe : e.stages().get(1).recipes()) {
                expect(problems, recipe.equals(id("infusion_enchantment/" + name)) && level.getRecipeManager().byKey(recipe).isPresent(), name + " lists " + recipe);
            }
            expect(problems, e.stages().get(0).warp() == (name.equals("tainted") ? 3 : 0), name + " warp " + e.stages().get(0).warp());
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ part B: the four wand foci

    private static int totalVis(ItemStack wand) {
        int sum = 0;
        for (var key : TTAspects.PRIMALS) {
            sum += com.leclowndu93150.thaumaturge.content.wands.WandVisHelper.getVis(wand, key);
        }
        return sum;
    }

    private static ServerPlayer caster(GameTestHelper helper, String prefix) {
        ServerPlayer player = TestSupport.player(helper, prefix);
        player.setItemInHand(InteractionHand.MAIN_HAND, TestSupport.fullWand());
        return player;
    }

    /** The four parts load with their settings and vis; each recipe result is a ready focus whose spell analyses without problems for a player with the research. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_focus_parts_and_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var parts = level.registryAccess().registryOrThrow(com.leclowndu93150.thaumaturge.api.spell.part.SpellPart.REGISTRY_KEY);
        // part, focus entry, vis, settings: key -> max
        Object[][] table = {{"drain", "focus_drain", 1.0F, new String[]{"mode:3"}}, {"experience", "focus_experience", 10.0F, new String[]{"mode:5"}},
                {"flux_scrub", "focus_flux", 1.0F, new String[]{"mode:5"}}, {"remote_use", "focus_activation", 0.15F, new String[0]}};
        ServerPlayer player = TestSupport.player(helper, "b8f");
        TestSupport.grantResearch(player);
        for (Object[] row : table) {
            String part = (String) row[0];
            var p = parts.get(id(part));
            if (p == null) {
                problems.add("spell part " + part + " is missing");
                continue;
            }
            expect(problems, p.behavior().type().kind() == com.leclowndu93150.thaumaturge.api.spell.part.SpellPartKind.EFFECT, part + " is not an effect");
            expect(problems, p.vis() == (float) row[2], part + " vis " + p.vis());
            expect(problems, p.research().isPresent() && p.research().get().entry().equals(id((String) row[1])), part + " research gate " + p.research());
            String[] settings = (String[]) row[3];
            expect(problems, p.settings().size() == settings.length, part + " has " + p.settings().size() + " settings");
            for (int i = 0; i < settings.length; i++) {
                String[] kv = settings[i].split(":");
                var spec = p.settings().get(i);
                expect(problems, spec.key().equals(kv[0]) && spec.max() == Integer.parseInt(kv[1]) && spec.labels().isPresent()
                        && spec.labels().get().size() == spec.max() - spec.min() + 1, part + " setting " + spec.key());
            }
            var holder = level.getRecipeManager().byKey(id("infusion/" + row[1])).orElse(null);
            if (holder == null || !(holder.value() instanceof ResearchGated g)) {
                problems.add("recipe infusion/" + row[1] + " is missing");
                continue;
            }
            expect(problems, g.researchGate().isPresent() && g.researchGate().get().entry().equals(id((String) row[1])), row[1] + " recipe gate");
            ItemStack result = holder.value().getResultItem(level.registryAccess());
            expect(problems, result.is(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "focus_1"))), row[1] + " does not make a focus");
            var spell = com.leclowndu93150.thaumaturge.api.spell.Spells.spellOf(result);
            if (spell == null) {
                problems.add(row[1] + " result has no spell");
                continue;
            }
            var summary = com.leclowndu93150.thaumaturge.api.spell.Spells.analyze(spell, com.leclowndu93150.thaumaturge.api.spell.Spells.tierOf(result).orElse(null),
                    level.registryAccess(), player);
            expect(problems, summary.problems().isEmpty(), row[1] + " spell has problems: " + summary.problems().stream().map(x -> x.message().getString()).toList());
            boolean channelled = part.equals("drain") || part.equals("flux_scrub");
            expect(problems, (spell.style() == com.leclowndu93150.thaumaturge.api.spell.CastStyle.CHANNELED) == channelled, part + " cast style " + spell.style());
        }
        TestSupport.done(helper, problems);
    }

    /** G3: each level of Amplify (power x 1.25 each) is one potency; below 1 is 0; five at most. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_potency(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        float[] powers = {0.2F, 0.8F, 1.0F, 1.25F, 1.5F, 1.75F, 2.0F, 9.0F};
        int[] want = {0, 0, 0, 1, 2, 3, 4, 5};
        for (int i = 0; i < powers.length; i++) {
            int got = dev.movingcastle.thaumicbases.spell.TBFocusCosts.potency(powers[i]);
            expect(problems, got == want[i], "potency(" + powers[i] + ") = " + got + " (want " + want[i] + ")");
        }
        TestSupport.done(helper, problems);
    }

    /** Drain: the ray finds the water, the block goes to air with no flow in, lava stays without Netheric and needs vis with it, Aquatic leaves crystals. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_drain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            ServerPlayer player = caster(helper, "b8dr");
            BlockPos water = centre.above();
            level.setBlock(water, Blocks.WATER.defaultBlockState(), 2);
            level.setBlock(water.east(), Blocks.WATER.defaultBlockState(), 2);
            // the ray from above
            net.minecraft.world.phys.Vec3 eye = net.minecraft.world.phys.Vec3.atCenterOf(water.above(3));
            BlockPos seen = dev.movingcastle.thaumicbases.spell.DrainEffect.target(level, player, eye, new net.minecraft.world.phys.Vec3(0, -1, 0), 8.0);
            expect(problems, water.equals(seen), "the ray found " + seen + " (want " + water + ")");
            expect(problems, dev.movingcastle.thaumicbases.spell.DrainEffect.target(level, player, eye, new net.minecraft.world.phys.Vec3(0, 1, 0), 8.0) == null,
                    "the ray found something looking up");
            boolean drained = dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, water, false, false, mix(1));
            expect(problems, drained && level.getBlockState(water).isAir(), "water was not drained");
            expect(problems, level.getBlockState(water.east()).is(Blocks.WATER), "the neighbouring water flowed or went");
            expect(problems, !dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, water, false, false, mix(1)), "air was drained");
            // lava
            BlockPos lava = centre.above().west();
            level.setBlock(lava, Blocks.LAVA.defaultBlockState(), 2);
            expect(problems, !dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, lava, false, false, mix(2)) && level.getBlockState(lava).is(Blocks.LAVA),
                    "lava was drained without Netheric");
            ItemStack wand = player.getMainHandItem();
            int before = totalVis(wand);
            expect(problems, dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, lava, true, false, mix(2)) && level.getBlockState(lava).isAir(),
                    "lava was not drained with Netheric");
            int spent = before - totalVis(wand);
            expect(problems, spent >= 2 && spent <= 4, "lava cost " + spent + " centivis (want 3)");
            level.setBlock(lava, Blocks.LAVA.defaultBlockState(), 2);
            ServerPlayer bare = TestSupport.player(helper, "b8db");
            expect(problems, !dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, bare, lava, true, false, mix(2)) && level.getBlockState(lava).is(Blocks.LAVA),
                    "lava was drained with no wand to pay");
            level.setBlock(lava, Blocks.AIR.defaultBlockState(), 2);
            // a waterlogged block is not a liquid block and stays
            level.setBlock(water, Blocks.OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.WATERLOGGED, true), 2);
            expect(problems, !dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, water, false, false, mix(3)) && !level.getBlockState(water).isAir(),
                    "a waterlogged slab was removed");
            level.setBlock(water, Blocks.AIR.defaultBlockState(), 2);
            // mode 2 (Aquatic) leaves lava; mode 1 and mode 3 give no crystals
            level.setBlock(lava, Blocks.LAVA.defaultBlockState(), 2);
            expect(problems, !dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, lava, false, true, mix(4)) && level.getBlockState(lava).is(Blocks.LAVA),
                    "lava was drained in Aquatic mode");
            level.setBlock(lava, Blocks.AIR.defaultBlockState(), 2);
            for (int i = 0; i < 200; i++) {
                level.setBlock(water, Blocks.WATER.defaultBlockState(), 2);
                dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, water, i % 2 == 1, false, mix(500 + i));
            }
            int stray = level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8)).size();
            expect(problems, stray == 0, "mode 1 and 3 left " + stray + " crystals");
            level.setBlock(water, Blocks.AIR.defaultBlockState(), 2);
            // Aquatic: 40% leave a crystal, one in ten of those vitium
            int aqua = 0;
            int vitium = 0;
            for (int i = 0; i < 400; i++) {
                level.setBlock(water, Blocks.WATER.defaultBlockState(), 2);
                dev.movingcastle.thaumicbases.spell.DrainEffect.drainAt(level, player, water, false, true, mix(100 + i));
            }
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8))) {
                AspectInstance c = e.getItem().get(TTDataComponents.CRYSTAL_ASPECT.get());
                if (c != null && c.aspect().is(TTAspects.AQUA)) {
                    aqua++;
                } else if (c != null && c.aspect().is(TTAspects.VITIUM)) {
                    vitium++;
                }
            }
            expect(problems, aqua + vitium > 120 && aqua + vitium < 200, "Aquatic made " + (aqua + vitium) + " crystals from 400 blocks (want about 160)");
            expect(problems, vitium >= 3 && vitium <= 35 && aqua > vitium * 3, "vitium " + vitium + " of " + (aqua + vitium) + " (want about one in ten)");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** Experience: stone goes, with 2 x (potency + 1) experience; bedrock and air refuse; a claim that cancels stops it; no wand, no break; Vaporizing leaves crystals. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_experience_blocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            ServerPlayer player = caster(helper, "b8xp");
            BlockPos pos = centre.above();
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 18);
            int before = totalVis(player.getMainHandItem());
            expect(problems, dev.movingcastle.thaumicbases.spell.ExperienceEffect.consume(level, player, pos, 0, 1, mix(1)) && level.getBlockState(pos).isAir(), "stone was not consumed");
            int spent = before - totalVis(player.getMainHandItem());
            expect(problems, spent >= 850 && spent <= 1100, "stone (hardness 1.5) cost " + spent + " centivis (want 900, the wand adds its own factor)");
            expect(problems, level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8)).isEmpty(), "the block dropped items");
            var orbs = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new AABB(centre).inflate(8, 14, 8));
            expect(problems, orbs.size() == 1 && orbs.get(0).getValue() == 2, "stone gave " + orbs.stream().map(o -> o.getValue()).toList() + " (want 2)");
            orbs.forEach(o -> o.discard());
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 18);
            dev.movingcastle.thaumicbases.spell.ExperienceEffect.consume(level, player, pos, 2, 1, mix(1));
            orbs = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new AABB(centre).inflate(8, 14, 8));
            expect(problems, orbs.size() == 1 && orbs.get(0).getValue() == 6, "stone at potency 2 gave " + orbs.stream().map(o -> o.getValue()).toList() + " (want 6)");
            orbs.forEach(o -> o.discard());
            // refusals
            level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), 18);
            expect(problems, !dev.movingcastle.thaumicbases.spell.ExperienceEffect.consume(level, player, pos, 0, 1, mix(1)) && level.getBlockState(pos).is(Blocks.BEDROCK), "bedrock was consumed");
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 18);
            java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.BreakEvent> claim = e -> e.setCanceled(true);
            NeoForge.EVENT_BUS.addListener(claim);
            boolean claimed;
            try {
                claimed = dev.movingcastle.thaumicbases.spell.ExperienceEffect.consume(level, player, pos, 0, 1, mix(1));
            } finally {
                NeoForge.EVENT_BUS.unregister(claim);
            }
            expect(problems, !claimed && level.getBlockState(pos).is(Blocks.STONE), "a claim did not stop the break");
            ServerPlayer bare = TestSupport.player(helper, "b8xb");
            expect(problems, !dev.movingcastle.thaumicbases.spell.ExperienceEffect.consume(level, bare, pos, 0, 1, mix(1)) && level.getBlockState(pos).is(Blocks.STONE),
                    "a block was consumed with no wand to pay");
            // Vaporizing II: a log's aspects as crystals
            level.setBlock(pos, Blocks.OAK_LOG.defaultBlockState(), 18);
            expect(problems, !com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess.of(new ItemStack(Items.OAK_LOG)).isEmpty(), "the aspect index has no aspects for an oak log");
            dev.movingcastle.thaumicbases.spell.ExperienceEffect.consume(level, player, pos, 0, 5, mix(1));
            long crystals = level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8)).stream().filter(e -> e.getItem().is(TTItems.ESSENTIA_CRYSTAL.get())
                    && e.getItem().get(TTDataComponents.CRYSTAL_ASPECT.get()) != null).count();
            expect(problems, level.getBlockState(pos).isAir() && crystals >= 1, "Vaporizing II made " + crystals + " crystals");
            level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new AABB(centre).inflate(8, 14, 8)).forEach(o -> o.discard());
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** Decomposing: a zombie dies for floor(health x 3) experience, a player, a boss and a dead creature are refused, the cost halves at level II. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_experience_decomposing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            ServerPlayer player = caster(helper, "b8dc");
            net.minecraft.world.entity.monster.Zombie zombie = (net.minecraft.world.entity.monster.Zombie) mob(level, EntityType.ZOMBIE, centre.above());
            zombie.setHealth(4.0F);
            level.addFreshEntity(zombie);
            int before = totalVis(player.getMainHandItem());
            expect(problems, dev.movingcastle.thaumicbases.spell.ExperienceEffect.decompose(level, player, zombie, 1) && !zombie.isAlive(), "the zombie was not decomposed");
            int spent = before - totalVis(player.getMainHandItem());
            expect(problems, spent >= 2200 && spent <= 2800, "4 health at level I cost " + spent + " centivis (want 2400)");
            var orbs = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new AABB(centre).inflate(8, 14, 8));
            expect(problems, orbs.size() >= 1 && orbs.stream().anyMatch(o -> o.getValue() == 12), "orbs " + orbs.stream().map(o -> o.getValue()).toList() + " (want one of 12)");
            orbs.forEach(o -> o.discard());
            net.minecraft.world.entity.monster.Zombie second = (net.minecraft.world.entity.monster.Zombie) mob(level, EntityType.ZOMBIE, centre.above());
            second.setHealth(4.0F);
            level.addFreshEntity(second);
            before = totalVis(player.getMainHandItem());
            dev.movingcastle.thaumicbases.spell.ExperienceEffect.decompose(level, player, second, 2);
            spent = before - totalVis(player.getMainHandItem());
            expect(problems, spent >= 1100 && spent <= 1400, "4 health at level II cost " + spent + " centivis (want 1200)");
            expect(problems, !dev.movingcastle.thaumicbases.spell.ExperienceEffect.decompose(level, player, player, 1), "a player was decomposed");
            LivingEntity wither = mob(level, EntityType.WITHER, centre.above());
            expect(problems, !dev.movingcastle.thaumicbases.spell.ExperienceEffect.decompose(level, player, wither, 1) && wither.isAlive(), "a boss was decomposed");
            expect(problems, !dev.movingcastle.thaumicbases.spell.ExperienceEffect.decompose(level, player, second, 1), "a dead creature was decomposed");
            ServerPlayer bare = TestSupport.player(helper, "b8db2");
            net.minecraft.world.entity.monster.Zombie third = (net.minecraft.world.entity.monster.Zombie) mob(level, EntityType.ZOMBIE, centre.above());
            level.addFreshEntity(third);
            expect(problems, !dev.movingcastle.thaumicbases.spell.ExperienceEffect.decompose(level, bare, third, 1) && third.isAlive(), "a creature died with no wand to pay");
            third.discard();
            level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new AABB(centre).inflate(8, 14, 8)).forEach(o -> o.discard());
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** Flux Scrubber: goo along the line goes (the first one only), nothing without; Warping and Calming move warp; Crystallization I and II drop crystals. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_flux_scrub(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            ServerPlayer player = caster(helper, "b8fx");
            net.minecraft.world.phys.Vec3 eye = net.minecraft.world.phys.Vec3.atCenterOf(centre.above());
            net.minecraft.world.phys.Vec3 east = new net.minecraft.world.phys.Vec3(1, 0, 0);
            BlockPos near = centre.above().east(2);
            BlockPos far = centre.above().east(3);
            expect(problems, dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 6, 1, mix(1)) == null, "scrubbed with no flux about");
            com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux.placeGoo(level, near, 8);
            com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux.placeGas(level, far, 8);
            expect(problems, level.getBlockState(near).is(TTBlocks.FLUX_GOO.get()), "the test goo was not placed");
            BlockPos got = dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 6, 1, mix(1));
            expect(problems, near.equals(got) && level.getBlockState(near).isAir() && !level.getBlockState(far).isAir(), "scrub took " + got + " (want the near goo only)");
            expect(problems, dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 6, 1, mix(1)) != null && level.getBlockState(far).isAir(),
                    "the gas was not scrubbed on the next pulse");
            expect(problems, dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 2, 1, mix(1)) == null, "scrubbed with nothing left");
            // warping
            var warp = com.leclowndu93150.thaumaturge.api.warp.WarpHelper.getWarp(player);
            int temporary = warp.get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY);
            int normal = warp.get(com.leclowndu93150.thaumaturge.api.warp.WarpType.NORMAL);
            int normalGain = 0;
            for (int i = 0; i < 100; i++) {
                com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux.placeGoo(level, near, 8);
                dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 6, 2, mix(200 + i));
            }
            int tGain = warp.get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY) - temporary;
            normalGain = warp.get(com.leclowndu93150.thaumaturge.api.warp.WarpType.NORMAL) - normal;
            expect(problems, tGain >= 90, "Warping gave " + tGain + " temporary warp in 100 blocks (want 100, the host may cap)");
            expect(problems, normalGain >= 2 && normalGain <= 25, "Warping gave " + normalGain + " normal warp in 100 blocks (want about 10)");
            // calming
            warp.set(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY, 50);
            warp.set(com.leclowndu93150.thaumaturge.api.warp.WarpType.NORMAL, 50);
            for (int i = 0; i < 20; i++) {
                com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux.placeGoo(level, near, 8);
                dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 6, 3, mix(300 + i));
            }
            expect(problems, warp.get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY) == 30, "Calming left " + warp.get(com.leclowndu93150.thaumaturge.api.warp.WarpType.TEMPORARY) + " temporary warp (want 30)");
            int normalLeft = warp.get(com.leclowndu93150.thaumaturge.api.warp.WarpType.NORMAL);
            expect(problems, normalLeft < 50 && normalLeft >= 30, "Calming left " + normalLeft + " normal warp (want a few removed, about 8 of 20)");
            // crystallization
            level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8)).forEach(e -> e.discard());
            com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux.placeGoo(level, near, 8);
            dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 6, 4, mix(5));
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8));
            AspectInstance one = drops.isEmpty() ? null : drops.get(0).getItem().get(TTDataComponents.CRYSTAL_ASPECT.get());
            expect(problems, drops.size() == 1 && one != null && one.aspect().is(TTAspects.POTENTIA), "Crystallization I dropped " + drops);
            drops.forEach(e -> e.discard());
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < 40; i++) {
                com.leclowndu93150.thaumaturge.content.taint.flux.PhysicalFlux.placeGoo(level, near, 8);
                dev.movingcastle.thaumicbases.spell.FluxScrubEffect.scrub(level, player, eye, east, 6, 5, mix(400 + i));
            }
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(8, 14, 8))) {
                AspectInstance c = e.getItem().get(TTDataComponents.CRYSTAL_ASPECT.get());
                if (c != null) {
                    seen.add(c.aspect().getRegisteredName());
                }
            }
            expect(problems, seen.size() >= 8, "Crystallization II dropped only " + seen.size() + " kinds in 40 blocks");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** Activation: binds through the wand's socketed focus, uses a lever from 20 blocks, refuses at 33 with potency 0 and accepts at 42 with potency 1, refuses another dimension and an unbound focus. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_remote_use(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos centre = arena(helper);
        try {
            ServerPlayer player = caster(helper, "b8ru");
            ItemStack wand = player.getMainHandItem();
            var casterItem = (com.leclowndu93150.thaumaturge.api.casters.FocusCaster) wand.getItem();
            ItemStack blank = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "focus_1")));
            casterItem.socketFocus(wand, blank);
            expect(problems, dev.movingcastle.thaumicbases.spell.RemoteUseEffect.boundTarget(player) == null, "a fresh focus is bound");
            expect(problems, dev.movingcastle.thaumicbases.spell.RemoteUseEffect.use(player, null, 0) == dev.movingcastle.thaumicbases.spell.RemoteUseEffect.Result.NOT_BOUND, "unbound use");
            BlockPos lever = centre.above();
            level.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(net.minecraft.world.level.block.LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR), 3);
            net.minecraft.core.GlobalPos gp = net.minecraft.core.GlobalPos.of(level.dimension(), lever);
            expect(problems, dev.movingcastle.thaumicbases.spell.RemoteUseEffect.bind(player, gp), "bind found no focus");
            expect(problems, gp.equals(dev.movingcastle.thaumicbases.spell.RemoteUseEffect.boundTarget(player)), "the bound block was not read back from the wand's focus");
            expect(problems, gp.equals(casterItem.socketedFocus(wand).get(dev.movingcastle.thaumicbases.registry.TBDataComponents.ACTIVATION_TARGET.get())), "the focus does not carry the component");
            var use = dev.movingcastle.thaumicbases.spell.RemoteUseEffect.Result.values();
            // distances use the block's corner coordinates, as the original did
            boolean[] powered = new boolean[1];
            Object[][] cases = {{20, 0, "USED"}, {32, 0, "USED"}, {33, 0, "TOO_FAR"}, {42, 1, "USED"}, {43, 1, "TOO_FAR"}, {82, 5, "USED"}, {83, 5, "TOO_FAR"}};
            for (Object[] c : cases) {
                level.setBlock(lever, level.getBlockState(lever).setValue(net.minecraft.world.level.block.LeverBlock.POWERED, false), 3);
                player.setPos(lever.getX() + (int) c[0], lever.getY(), lever.getZ());
                var result = dev.movingcastle.thaumicbases.spell.RemoteUseEffect.use(player, gp, (int) c[1]);
                expect(problems, result.name().equals(c[2]), "at " + c[0] + " with potency " + c[1] + ": " + result + " (want " + c[2] + ")");
                boolean on = level.getBlockState(lever).getValue(net.minecraft.world.level.block.LeverBlock.POWERED);
                expect(problems, on == c[2].equals("USED"), "at " + c[0] + " the lever is " + (on ? "on" : "off"));
            }
            player.setPos(lever.getX() + 5, lever.getY(), lever.getZ());
            var other = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.NETHER, lever);
            expect(problems, dev.movingcastle.thaumicbases.spell.RemoteUseEffect.use(player, other, 0) == dev.movingcastle.thaumicbases.spell.RemoteUseEffect.Result.WRONG_DIMENSION, "another dimension was used");
            expect(problems, dev.movingcastle.thaumicbases.spell.RemoteUseEffect.range(0) == 32 && dev.movingcastle.thaumicbases.spell.RemoteUseEffect.range(3) == 62, "range numbers");
        } finally {
            clear(level, centre);
        }
        TestSupport.done(helper, problems);
    }

    /** The four focus entries on the original's cells, with the hidden host parents and the recipe page. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_b8_focus_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {{"focus_drain", -1, -20, "infusion,focus_break,warded_jars"}, {"focus_experience", -2, -20, "infusion,focus_break"},
                {"focus_flux", -1, -19, "infusion,warded_jars,flux_scrubber"}, {"focus_activation", -2, -19, "infusion,mirror_hand"}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            for (String parent : ((String) row[3]).split(",")) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath(TT, parent)) && p.inherit()), name + " lacks hidden parent " + parent);
                expect(problems, level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY).containsKey(ResourceLocation.fromNamespaceAndPath(TT, parent)),
                        "host entry " + parent + " does not exist");
            }
            expect(problems, e.stages().size() == 2 && e.stages().get(1).recipes().size() == 1
                    && level.getRecipeManager().byKey(e.stages().get(1).recipes().get(0)).isPresent(), name + " recipe page");
        }
        TestSupport.done(helper, problems);
    }
}
