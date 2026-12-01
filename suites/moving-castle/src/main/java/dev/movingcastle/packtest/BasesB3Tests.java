package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.items.IVisDiscountGear;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGate;
import com.leclowndu93150.thaumaturge.api.recipe.ResearchGated;
import com.leclowndu93150.thaumaturge.api.research.IResearchEntry;
import com.leclowndu93150.thaumaturge.api.research.ResearchEntryMeta;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.content.spell.casting.SpellCasting;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.ItemWandCap;
import com.leclowndu93150.thaumaturge.content.wands.WandParts;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTAttachments;
import com.leclowndu93150.thaumaturge.registry.TTAttributes;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicbases.api.bracelet.CastingBracelet;
import dev.movingcastle.thaumicbases.compass.SpawnerFinder;
import dev.movingcastle.thaumicbases.registry.TBBlocks;
import dev.movingcastle.thaumicbases.registry.TBItems;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Bases B3: thauminite (tier and armour numbers, vis discount, the wand cap and the thaumium bracelet's cap, recipes, research,
 * tags) and the Thauminite Compass' spawner finder. Batch {@code bases_}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class BasesB3Tests {
    private static final String NS = "thaumicbases";
    private static final String TT = "thaumaturge";
    private static final List<String> TOOLS = List.of("sword", "pickaxe", "axe", "shovel", "hoe", "shears");
    private static final List<String> ARMOUR = List.of("helmet", "chestplate", "leggings", "boots");

    private BasesB3Tests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static Item item(String path) {
        ResourceLocation id = id(path);
        if (!BuiltInRegistries.ITEM.containsKey(id)) {
            throw new IllegalStateException("item " + id + " is not registered");
        }
        return BuiltInRegistries.ITEM.get(id);
    }

    private static void expect(List<String> problems, boolean ok, String what) {
        if (!ok) {
            problems.add(what);
        }
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = TestSupport.player(helper, "basesb3");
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

    // ---------------------------------------------------------------- items, tier, armour, block

    /** Every B3 item is registered; tool tier numbers (diamond level, 974, 7.0, 2.8, 15), the damage attributes, shears durability. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_thauminite_tier(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String n : List.of("nugget", "ingot", "block", "sword", "pickaxe", "axe", "shovel", "hoe", "shears", "helmet", "chestplate",
                "leggings", "boots")) {
            expect(problems, BuiltInRegistries.ITEM.containsKey(id("thauminite_" + n)), "item thauminite_" + n + " missing");
        }
        expect(problems, BuiltInRegistries.ITEM.containsKey(id("wand_cap_thauminite")), "wand_cap_thauminite missing");
        expect(problems, BuiltInRegistries.ITEM.containsKey(id("thauminite_compass")), "thauminite_compass missing");
        expect(problems, new ItemStack(item("thauminite_compass")).getMaxStackSize() == 1, "the compass stacks");
        for (String n : TOOLS) {
            ItemStack stack = new ItemStack(item("thauminite_" + n));
            expect(problems, stack.getMaxDamage() == 974, n + " durability " + stack.getMaxDamage());
            if (stack.getItem() instanceof TieredItem tiered) {
                var t = tiered.getTier();
                expect(problems, t.getUses() == 974 && t.getSpeed() == 7.0F && t.getAttackDamageBonus() == 2.8F && t.getEnchantmentValue() == 15,
                        n + " tier " + t.getUses() + "/" + t.getSpeed() + "/" + t.getAttackDamageBonus() + "/" + t.getEnchantmentValue());
                expect(problems, t.getIncorrectBlocksForDrops() == BlockTags.INCORRECT_FOR_DIAMOND_TOOL, n + " harvest level " + t.getIncorrectBlocksForDrops());
                expect(problems, t.getRepairIngredient().test(new ItemStack(item("thauminite_ingot"))), n + " is not repaired by ingots");
            } else if (!n.equals("shears")) {
                problems.add(n + " is not a tiered item");
            }
        }
        // attack damage = tier bonus 2.8 + the host's thaumium-shaped base
        double[][] damage = {{3.0}, {1.0}, {4.5}, {1.5}, {-3.0}};
        for (int i = 0; i < 5; i++) {
            double[] sum = {0};
            new ItemStack(item("thauminite_" + TOOLS.get(i))).forEachModifier(EquipmentSlot.MAINHAND, (attr, mod) -> {
                if (attr.is(Attributes.ATTACK_DAMAGE)) {
                    sum[0] += mod.amount();
                }
            });
            double want = damage[i][0] + 2.8;
            expect(problems, Math.abs(sum[0] - want) < 0.001, TOOLS.get(i) + " attack damage " + sum[0] + ", expected " + want);
        }
        TestSupport.done(helper, problems);
    }

    /** Armour 3/8/6/3, durability factor 27, enchantability 17, toughness 1.0, repair by ingot; the block like iron. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_thauminite_armour(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int[] defence = {3, 8, 6, 3};
        for (int i = 0; i < 4; i++) {
            ItemStack stack = new ItemStack(item("thauminite_" + ARMOUR.get(i)));
            if (!(stack.getItem() instanceof ArmorItem armor)) {
                problems.add(ARMOUR.get(i) + " is not armour");
                continue;
            }
            ArmorMaterial m = armor.getMaterial().value();
            expect(problems, armor.getDefense() == defence[i], ARMOUR.get(i) + " defence " + armor.getDefense());
            expect(problems, stack.getMaxDamage() == armor.getType().getDurability(27), ARMOUR.get(i) + " durability " + stack.getMaxDamage());
            expect(problems, m.enchantmentValue() == 17 && m.toughness() == 1.0F, ARMOUR.get(i) + " enchantability/toughness " + m.enchantmentValue()
                    + "/" + m.toughness());
            expect(problems, m.repairIngredient().get().test(new ItemStack(item("thauminite_ingot"))), ARMOUR.get(i) + " repair");
        }
        var block = TBBlocks.THAUMINITE_BLOCK.get().defaultBlockState();
        expect(problems, block.requiresCorrectToolForDrops() && TBBlocks.THAUMINITE_BLOCK.get().defaultDestroyTime() == 5.0F
                && TBBlocks.THAUMINITE_BLOCK.get().getExplosionResistance() == 6.0F, "block hardness/resistance/tool");
        TestSupport.done(helper, problems);
    }

    /** The host's vis_discount attribute: 5/2/3/1 per piece, 11 percent for the set. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_thauminite_vis_discount(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        int[] want = {5, 2, 3, 1};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        double total = 0;
        for (int i = 0; i < 4; i++) {
            ItemStack stack = new ItemStack(item("thauminite_" + ARMOUR.get(i)));
            expect(problems, stack.getItem() instanceof IVisDiscountGear g && g.getVisDiscount(stack) == want[i], ARMOUR.get(i) + " getVisDiscount");
            double[] sum = {0};
            stack.forEachModifier(slots[i], (attr, mod) -> {
                if (attr.is(TTAttributes.VIS_DISCOUNT)) {
                    sum[0] += mod.amount();
                }
            });
            expect(problems, Math.abs(sum[0] - want[i] / 100.0) < 1.0E-6, ARMOUR.get(i) + " attribute " + sum[0] + ", expected " + want[i] / 100.0);
            total += sum[0];
        }
        expect(problems, Math.abs(total - 0.11) < 1.0E-6, "set discount " + total);
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the cap

    /** The cap is registered (0.85, craft cost 6), in the wand caps tag, builds a wand; the thaumium bracelet carries it. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_thauminite_cap(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var cap = TTWandParts.caps().get(id("thauminite"));
        if (cap == null) {
            problems.add("cap thaumicbases:thauminite is not registered");
            TestSupport.done(helper, problems);
            return;
        }
        expect(problems, cap.baseCostModifier() == 0.85F && cap.craftCost() == 6 && cap.specialCostAspects().isEmpty(),
                "cap numbers " + cap.baseCostModifier() + "/" + cap.craftCost());
        ItemStack capItem = new ItemStack(item("wand_cap_thauminite"));
        expect(problems, capItem.getItem() instanceof ItemWandCap c && c.cap() == cap, "the cap item holds another cap");
        expect(problems, capItem.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(TT, "wand_caps"))), "not in thaumaturge:wand_caps");
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), cap, TTWandParts.rods().get(ResourceLocation.fromNamespaceAndPath(TT, "greatwood")), false);
        expect(problems, WandVisHelper.getParts(wand).cap() == cap, "a wand built with the cap has " + WandVisHelper.getParts(wand).cap());

        ItemStack bracelet = new ItemStack(item("thaumium_bracelet"));
        WandParts parts = WandVisHelper.getParts(bracelet);
        expect(problems, TTWandParts.caps().getKey(parts.cap()).equals(id("thauminite")), "thaumium bracelet cap " + TTWandParts.caps().getKey(parts.cap()));
        expect(problems, parts.cap().baseCostModifier() == 0.85F, "thaumium bracelet cost modifier " + parts.cap().baseCostModifier());

        // cast cost: the thauminite wand spends 0.85/0.9 of the same wand with a thaumium cap; the bracelet 2/3 of its twin wand
        ItemStack focus = focus();
        WandVisHelper.fill(bracelet);
        ((CastingBracelet) bracelet.getItem()).socketFocus(bracelet, focus);
        int thauminite = cast(helper, twin(bracelet, parts.cap(), focus), focus);
        var thaumiumCap = TTWandParts.caps().get(ResourceLocation.fromNamespaceAndPath(TT, "thaumium"));
        int thaumium = cast(helper, twin(bracelet, thaumiumCap, focus), focus);
        expect(problems, thauminite > 0 && thaumium > 0 && Math.abs(thauminite - Math.round(thaumium * 0.85F / 0.9F)) <= 6,
                "wand cast cost thauminite " + thauminite + " vs thaumium " + thaumium + " (ratio should be 0.85/0.9)");
        ServerPlayer player = player(helper);
        player.setItemInHand(InteractionHand.OFF_HAND, bracelet);
        int before = totalVis(bracelet);
        BraceletApi.press(player);
        int spent = before - totalVis(bracelet);
        int expected = Math.round(thauminite * 2.0F / 3.0F);
        expect(problems, Math.abs(spent - expected) <= TTAspects.PRIMALS.size(), "bracelet cast spent " + spent + ", expected about " + expected);
        TestSupport.done(helper, problems);
    }

    private static ItemStack focus() {
        SpellNode fire = new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(TT, "fire")),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of());
        SpellNode projectile = new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(TT, "projectile")),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of(fire));
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(CastStyle.INSTANT, new SpellNode(Spell.ORIGIN, Optional.empty(), java.util.Map.of(), List.of(projectile))));
        return focus;
    }

    private static ItemStack twin(ItemStack bracelet, com.leclowndu93150.thaumaturge.api.wands.WandCap cap, ItemStack focus) {
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), cap, WandVisHelper.getParts(bracelet).rod(), false);
        WandVisHelper.fill(wand);
        ((ItemWand) wand.getItem()).socketFocus(wand, focus);
        return wand;
    }

    private static int cast(GameTestHelper helper, ItemStack wand, ItemStack focus) {
        ServerPlayer player = player(helper);
        int before = totalVis(wand);
        SpellCasting.use(player.level(), player, InteractionHand.MAIN_HAND, wand, focus);
        return before - totalVis(wand);
    }

    // ---------------------------------------------------------------- recipes, research, tags

    private static void gated(ServerLevel level, List<String> problems, String recipe, String entry, int stage) {
        var holder = level.getRecipeManager().byKey(id(recipe)).orElse(null);
        if (holder == null) {
            problems.add("recipe " + recipe + " is missing");
            return;
        }
        if (!(holder.value() instanceof ResearchGated g) || g.researchGate().isEmpty()) {
            problems.add(recipe + " is not research gated");
            return;
        }
        ResearchGate gate = g.researchGate().get();
        expect(problems, gate.entry().equals(id(entry)) && gate.stage().orElse(-1) == stage, recipe + " gated on " + gate);
    }

    /** Every recipe present and gated; crucible yields 8 nuggets; round trips; the compass infusion; the bracelet's cap ingredient. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_thauminite_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var rm = level.getRecipeManager();
        for (String n : List.of("axe", "hoe", "shovel", "sword", "pickaxe", "shears", "helmet", "chestplate", "leggings", "boots")) {
            gated(level, problems, "arcane_workbench/thauminite_" + n, "thauminite", 1);
        }
        gated(level, problems, "arcane_workbench/wand_cap_thauminite", "cap_thauminite", 1);
        gated(level, problems, "crucible/thauminite", "thauminite", 1);
        gated(level, problems, "infusion/thauminite_compass", "thauminite_compass", 1);
        var crucible = rm.byKey(id("crucible/thauminite")).orElse(null);
        if (crucible != null) {
            ItemStack out = crucible.value().getResultItem(level.registryAccess());
            expect(problems, out.is(item("thauminite_nugget")) && out.getCount() == 8, "crucible makes " + out);
        }
        Object[][] round = {{"thauminite_nugget_from_ingot", "thauminite_nugget", 9, 1}, {"thauminite_ingot_from_nuggets", "thauminite_ingot", 1, 9},
                {"thauminite_block", "thauminite_block", 1, 9}, {"thauminite_ingot_from_block", "thauminite_ingot", 9, 1}};
        for (Object[] row : round) {
            var holder = rm.byKey(id((String) row[0])).orElse(null);
            if (holder == null) {
                problems.add("recipe " + row[0] + " is missing");
                continue;
            }
            ItemStack out = holder.value().getResultItem(level.registryAccess());
            expect(problems, out.is(item((String) row[1])) && out.getCount() == (int) row[2] && holder.value().getIngredients().size() == (int) row[3],
                    row[0] + ": " + out + ", " + holder.value().getIngredients().size() + " ingredients");
        }
        var bracelet = rm.byKey(id("arcane_workbench/thaumium_bracelet")).orElse(null);
        expect(problems, bracelet != null && bracelet.value().getIngredients().stream().anyMatch(i -> i.test(new ItemStack(item("wand_cap_thauminite")))),
                "the thaumium bracelet recipe does not take the thauminite cap");
        expect(problems, bracelet != null && bracelet.value().getIngredients().stream().noneMatch(i -> i.test(new ItemStack(TTItems.WAND_CAP_THAUMIUM.get()))),
                "the thaumium bracelet recipe still takes the thaumium cap");
        var holder = rm.byKey(id("infusion/thauminite_compass")).orElse(null);
        if (holder != null && holder.value() instanceof InfusionJobRecipe recipe) {
            ItemStack ingot = new ItemStack(item("thauminite_ingot"));
            ItemStack compass = new ItemStack(Items.COMPASS);
            ItemStack salis = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TT, "salis_mundus")));
            InfusionInput input = new InfusionInput(new ItemStack(Items.LODESTONE),
                    new ArrayList<>(List.of(ingot.copy(), compass.copy(), ingot.copy(), salis.copy(), ingot.copy(), compass.copy(), ingot.copy(), salis.copy())));
            expect(problems, recipe.matches(input, level), "the compass infusion does not match its ingredients");
            ItemStack out = recipe.jobResult(input, net.minecraft.util.RandomSource.create(0L), level.registryAccess());
            expect(problems, out.is(item("thauminite_compass")), "the compass infusion makes " + out);
            expect(problems, !recipe.matches(new InfusionInput(new ItemStack(Items.COMPASS), input.components()), level),
                    "the compass infusion accepts a plain compass as its catalyst");
        } else {
            problems.add("compass infusion missing");
        }
        TestSupport.done(helper, problems);
    }

    /** The three entries: cells, parents, metas, complexity, recipes listed exist. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_thauminite_research(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var entries = level.registryAccess().registryOrThrow(IResearchEntry.REGISTRY_KEY);
        Object[][] table = {{"thauminite", 9, 0, true, "metallurgy", null}, {"cap_thauminite", 10, -2, true, null, "thauminite"},
                {"thauminite_compass", 11, 0, false, "infusion", "thauminite"}};
        for (Object[] row : table) {
            String name = (String) row[0];
            IResearchEntry e = entries.get(id(name));
            if (e == null) {
                problems.add("entry " + name + " is missing");
                continue;
            }
            expect(problems, e.column() == (int) row[1] && e.row() == (int) row[2], name + " is at " + e.column() + "," + e.row());
            expect(problems, e.complexity() == 2, name + " complexity " + e.complexity());
            expect(problems, e.hasMeta(ResearchEntryMeta.HIDDEN) == (boolean) row[3], name + " hidden " + e.hasMeta(ResearchEntryMeta.HIDDEN));
            expect(problems, e.category().unwrapKey().map(k -> k.location().equals(id("thaumicbases"))).orElse(false), name + " is not in the tab");
            if (row[4] != null) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(ResourceLocation.fromNamespaceAndPath(TT, (String) row[4])) && p.inherit()),
                        name + " parents " + e.parents() + " lack the hidden host parent " + row[4]);
            }
            if (row[5] != null) {
                expect(problems, e.parents().stream().anyMatch(p -> p.id().equals(id((String) row[5])) && !p.inherit()), name + " parents " + e.parents());
            }
            expect(problems, e.stages().size() == 2 && !e.stages().get(1).recipes().isEmpty(), name + " has no recipe page");
            for (var recipe : e.stages().get(1).recipes()) {
                expect(problems, level.getRecipeManager().byKey(recipe).isPresent(), name + " lists missing recipe " + recipe);
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Tags: metal tags, the wand cap tag, mineable, and the compass targets (D2 A: mob spawner and trial spawner). */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_thauminite_tags(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var block = TBBlocks.THAUMINITE_BLOCK.get().defaultBlockState();
        expect(problems, block.is(BlockTags.MINEABLE_WITH_PICKAXE) && block.is(BlockTags.NEEDS_IRON_TOOL) && block.is(BlockTags.BEACON_BASE_BLOCKS),
                "block tags (pickaxe, iron tool, beacon base)");
        expect(problems, block.is(TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "storage_blocks/thauminite"))), "c:storage_blocks/thauminite");
        for (String[] t : new String[][]{{"ingots/thauminite", "thauminite_ingot"}, {"nuggets/thauminite", "thauminite_nugget"},
                {"storage_blocks/thauminite", "thauminite_block"}}) {
            expect(problems, new ItemStack(item(t[1])).is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", t[0]))), t[1] + " not in c:" + t[0]);
        }
        expect(problems, TBItems.THAUMINITE_SWORD.get().getDefaultInstance().is(net.minecraft.tags.ItemTags.SWORDS), "sword tag");
        expect(problems, TBItems.THAUMINITE_HELMET.get().getDefaultInstance().is(net.minecraft.tags.ItemTags.HEAD_ARMOR), "helmet tag");
        expect(problems, Blocks.SPAWNER.defaultBlockState().is(SpawnerFinder.COMPASS_TARGETS), "compass_targets lacks minecraft:spawner");
        expect(problems, Blocks.TRIAL_SPAWNER.defaultBlockState().is(SpawnerFinder.COMPASS_TARGETS), "compass_targets lacks minecraft:trial_spawner");
        expect(problems, !Blocks.CHEST.defaultBlockState().is(SpawnerFinder.COMPASS_TARGETS), "compass_targets holds a chest");
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- the compass finder

    /** Nearest in range, trial spawners count, other block entities do not, none when none or out of range. */
    @GameTest(batch = "bases_", template = "empty")
    public static void bases_compass_finder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 2, 1));
        Vec3 eye = Vec3.atCenterOf(origin);
        TagKey<net.minecraft.world.level.block.Block> tag = SpawnerFinder.COMPASS_TARGETS;
        BlockPos far = origin.offset(40, 0, 0);
        BlockPos mid = origin.offset(0, 0, 12);
        BlockPos near = origin.offset(5, 1, 0);
        BlockPos chest = origin.offset(2, 0, 0);
        try {
            expect(problems, SpawnerFinder.nearest(level, eye, 4, tag) == null, "found a spawner in an empty area");
            level.setBlockAndUpdate(far, Blocks.SPAWNER.defaultBlockState());
            expect(problems, far.equals(SpawnerFinder.nearest(level, eye, 4, tag)), "spawner 40 blocks away not found within 4 chunks");
            expect(problems, SpawnerFinder.nearest(level, eye, 0, tag) == null, "chunk radius 0 reached a spawner 40 blocks away");
            level.setBlockAndUpdate(mid, Blocks.SPAWNER.defaultBlockState());
            expect(problems, mid.equals(SpawnerFinder.nearest(level, eye, 4, tag)), "nearest is not the 12-block spawner");
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            expect(problems, mid.equals(SpawnerFinder.nearest(level, eye, 4, tag)), "a chest changed the answer");
            level.setBlockAndUpdate(near, Blocks.TRIAL_SPAWNER.defaultBlockState());
            expect(problems, near.equals(SpawnerFinder.nearest(level, eye, 4, tag)), "the nearer trial spawner is not found");
            level.setBlockAndUpdate(near, Blocks.AIR.defaultBlockState());
            expect(problems, mid.equals(SpawnerFinder.nearest(level, eye, 4, tag)), "a broken spawner is still reported");
        } finally {
            for (BlockPos p : List.of(far, mid, near, chest)) {
                level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            }
        }
        TestSupport.done(helper, problems);
    }
}
