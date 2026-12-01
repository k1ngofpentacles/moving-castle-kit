package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.entity.trait.MobTraits;
import com.leclowndu93150.thaumaturge.content.taint.ecology.TaintBiomeManager;
import com.leclowndu93150.thaumaturge.data.worldgen.biome.TTBiomes;
import com.leclowndu93150.thaumaturge.mixin.world.entity.MobAccessor;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTMobEffects;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumichorizons.species.Ember;
import dev.movingcastle.thaumichorizons.species.Endersteed;
import dev.movingcastle.thaumichorizons.species.Familiar;
import dev.movingcastle.thaumichorizons.species.Gravekeeper;
import dev.movingcastle.thaumichorizons.species.GuardianPanther;
import dev.movingcastle.thaumichorizons.species.LunarWolf;
import dev.movingcastle.thaumichorizons.species.NetherHound;
import dev.movingcastle.thaumichorizons.species.Nightmare;
import dev.movingcastle.thaumichorizons.species.Seawolf;
import dev.movingcastle.thaumichorizons.species.SpeciesConversion;
import dev.movingcastle.thaumichorizons.species.UndeadHorses;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.CatSitOnBlockGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowOwnerGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.material.Fluids;
import dev.movingcastle.thaumichorizons.registry.THInfusion;
import dev.movingcastle.thaumichorizons.registry.THSpecies;
import dev.movingcastle.thaumichorizons.species.ChromaticSheep;
import dev.movingcastle.thaumichorizons.species.GoldChicken;
import dev.movingcastle.thaumichorizons.species.OreBoar;
import dev.movingcastle.thaumichorizons.species.ScholarChicken;
import dev.movingcastle.thaumichorizons.species.SelfShearingSheep;
import dev.movingcastle.thaumichorizons.species.Sheeder;
import dev.movingcastle.thaumichorizons.species.Taintfeeder;
import dev.movingcastle.thaumichorizons.vat.CreatureInfusionRecipe;
import dev.movingcastle.thaumichorizons.vat.InfusionData;
import dev.movingcastle.thaumichorizons.vat.VatBlockEntity;
import dev.movingcastle.thaumichorizons.vat.VatRitual;
import dev.movingcastle.thaumichorizons.vat.VatStructure;
import dev.movingcastle.thaumichorizons.vat.trait.InfusionTraits;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Thaumic Horizons H3-1: the species infusions of cow, sheep, pig and chicken. Data and numbers, each species recipe through the
 * real vat ritual (data, traits and costs kept), one species per creature, and each mob's product, timer, drop and goal numbers.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsSpeciesTests {
    private static final String BATCH = "horizons_h3_species";
    private static final String NS = "thaumichorizons";

    private HorizonsSpeciesTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    // ------------------------------------------------------------------ helpers (vat)

    private static void raw(GameTestHelper helper, BlockPos o) {
        for (int dy = 0; dy < 4; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    boolean centre = dx == 1 && dz == 1;
                    net.minecraft.world.level.block.state.BlockState s;
                    if (dy == 0 || dy == 3) {
                        s = centre ? TTBlocks.ALCHEMICAL_CONSTRUCT.get().defaultBlockState() : TTBlocks.PLANK_GREATWOOD.get().defaultBlockState();
                    } else {
                        s = centre ? Blocks.WATER.defaultBlockState() : Blocks.GLASS.defaultBlockState();
                    }
                    helper.getLevel().setBlock(o.offset(dx, dy, dz), s, 3);
                }
            }
        }
    }

    /** A formed vat with the matrix on its lid: returns the controller. */
    private static BlockPos vat(GameTestHelper helper) {
        BlockPos o = helper.absolutePos(new BlockPos(5, 1, 5));
        raw(helper, o);
        VatStructure.form(helper.getLevel(), o);
        BlockPos c = o.offset(1, 3, 1);
        helper.getLevel().setBlock(c.above(), THInfusion.VAT_MATRIX.get().defaultBlockState(), 3);
        return c;
    }

    private static VatBlockEntity be(GameTestHelper helper, BlockPos c) {
        return (VatBlockEntity) helper.getLevel().getBlockEntity(c);
    }

    private static void tick(GameTestHelper helper, BlockPos c, int n) {
        for (int i = 0; i < n; i++) {
            VatBlockEntity.serverTick(helper.getLevel(), c, helper.getLevel().getBlockState(c), be(helper, c));
        }
    }

    private static final int[][] SPOTS = {{-4, 0}, {4, 0}, {0, -4}, {0, 4}, {-6, 0}, {6, 0}};

    private static void layout(GameTestHelper helper, BlockPos c, List<ItemStack> items) {
        for (int[] s : SPOTS) {
            helper.getLevel().setBlock(c.offset(s[0], -3, s[1]), Blocks.AIR.defaultBlockState(), 3);
        }
        for (int i = 0; i < items.size(); i++) {
            BlockPos p = c.offset(SPOTS[i][0], -3, SPOTS[i][1]);
            helper.getLevel().setBlock(p, TTBlocks.PEDESTAL_ARCANE.get().defaultBlockState(), 3);
            ((com.leclowndu93150.thaumaturge.content.infusion.BlockEntityPedestal) helper.getLevel().getBlockEntity(p)).setItem(items.get(i));
        }
    }

    private static ServerPlayer player(GameTestHelper helper, boolean research) {
        ServerPlayer p = TestSupport.player(helper, "species");
        if (research) {
            TestSupport.grantResearch(p);
        }
        return p;
    }

    private static List<RecipeHolder<CreatureInfusionRecipe>> speciesRecipes(ServerLevel level) {
        List<RecipeHolder<CreatureInfusionRecipe>> out = new ArrayList<>();
        for (RecipeHolder<CreatureInfusionRecipe> h : level.getRecipeManager().getAllRecipesFor(THInfusion.CREATURE_INFUSION_TYPE.get())) {
            // Horizons' own species recipes only: other mods (Concilium's Bydlo chain) add their own, tested there.
            if (h.value().species().isPresent() && h.id().getNamespace().equals("thaumichorizons")) {
                out.add(h);
            }
        }
        return out;
    }

    private static String typeId(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
    }

    private static AABB around(GameTestHelper helper, BlockPos rel, double r) {
        return new AABB(helper.absolutePos(rel)).inflate(r);
    }

    /** Counts and removes the item entities near {@code rel}: item -> total count. */
    private static Map<Item, Integer> collect(GameTestHelper helper, BlockPos rel) {
        Map<Item, Integer> out = new HashMap<>();
        for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, around(helper, rel, 8.0))) {
            out.merge(e.getItem().getItem(), e.getItem().getCount(), Integer::sum);
            e.discard();
        }
        return out;
    }

    // ------------------------------------------------------------------ data

    @GameTest(template = "big", batch = BATCH)
    public static void species_data_numbers_and_registry(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        // name -> input, output, instability, aspect map as "aspect:amount,..."
        Map<String, String[]> want = new LinkedHashMap<>();
        want.put("ore_boar", new String[]{"minecraft:pig", "thaumichorizons:ore_boar", "4", "terra:8,desiderium:8,metallum:16,ignis:8"});
        want.put("taintfeeder", new String[]{"minecraft:pig", "thaumichorizons:taintfeeder", "6", "vitium:6,victus:8,herba:8,desiderium:16"});
        want.put("scholar_chicken", new String[]{"minecraft:chicken", "thaumichorizons:scholar_chicken", "2", "tenebrae:4,aqua:4,permutatio:2"});
        want.put("gold_chicken", new String[]{"minecraft:chicken", "thaumichorizons:gold_chicken", "6", "desiderium:8,metallum:8,fabrico:16"});
        want.put("mooshroom", new String[]{"minecraft:cow", "minecraft:mooshroom", "2", "herba:8,bestia:4"});
        want.put("chocolate_cow", new String[]{"minecraft:cow", "thaumichorizons:chocolate_cow", "2", "desiderium:4,permutatio:2"});
        want.put("chromatic_sheep", new String[]{"minecraft:sheep", "thaumichorizons:chromatic_sheep", "2", "sensus:8,permutatio:4"});
        want.put("self_shearing_sheep", new String[]{"minecraft:sheep", "thaumichorizons:self_shearing_sheep", "2", "instrumentum:8,fabrico:4"});
        want.put("sheeder_from_sheep", new String[]{"minecraft:sheep", "thaumichorizons:sheeder", "5", "fabrico:32,permutatio:8,mortuus:4,alkimia:4"});
        want.put("sheeder_from_spider", new String[]{"minecraft:spider", "thaumichorizons:sheeder", "5", "fabrico:32,permutatio:8,cognitio:16"});
        // H3-2 (the cat line takes the cat; Thaumaturge's balanced-shard gap is bridged by an order and an entropy crystal)
        want.put("guardian_panther", new String[]{"minecraft:cat", "thaumichorizons:guardian_panther", "2", "bestia:8,aversio:8"});
        want.put("gravekeeper", new String[]{"minecraft:cat", "thaumichorizons:gravekeeper", "6", "ordo:16,mortuus:8,lux:24"});
        want.put("familiar", new String[]{"minecraft:cat", "thaumichorizons:familiar", "4", "vinculum:8,auram:4,potentia:16"});
        want.put("seawolf", new String[]{"minecraft:wolf", "thaumichorizons:seawolf", "2", "aqua:8,aer:8,permutatio:4,motus:8"});
        want.put("lunar_wolf", new String[]{"minecraft:wolf", "thaumichorizons:lunar_wolf", "4", "lux:8,vacuos:8,praecantatio:16,permutatio:4"});
        want.put("nether_hound", new String[]{"minecraft:wolf", "thaumichorizons:nether_hound", "6", "ignis:24,aversio:8,bestia:8"});
        want.put("endersteed", new String[]{"minecraft:horse", "thaumichorizons:endersteed", "6", "alienis:16,motus:16,vacuos:24"});
        want.put("zombie_horse", new String[]{"minecraft:horse", "minecraft:zombie_horse", "2", "mortuus:8,exanimis:8"});
        want.put("skeleton_horse", new String[]{"minecraft:horse", "minecraft:skeleton_horse", "2", "mortuus:8,exanimis:8"});
        // the input is the exact Endersteed type: a plain horse does not match (the original's assignability bug)
        want.put("nightmare", new String[]{"thaumichorizons:endersteed", "thaumichorizons:nightmare", "8", "ignis:32,motus:16,vacuos:16"});
        if (speciesRecipes(level).size() != want.size()) {
            problems.add("species recipes: " + speciesRecipes(level).size());
        }
        want.forEach((name, w) -> {
            var holder = level.getRecipeManager().byKey(id("creature_infusion/" + name));
            if (holder.isEmpty() || !(holder.get().value() instanceof CreatureInfusionRecipe r) || r.species().isEmpty()) {
                problems.add("no species recipe " + name);
                return;
            }
            if (!r.species().get().input().toString().equals(w[0]) || !r.species().get().output().toString().equals(w[1])) {
                problems.add(name + " types " + r.species().get());
            }
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(r.species().get().input()) || !BuiltInRegistries.ENTITY_TYPE.containsKey(r.species().get().output())) {
                problems.add(name + " names an unknown entity type");
            }
            if (r.instability() != Integer.parseInt(w[2])) {
                problems.add(name + " instability " + r.instability());
            }
            Map<String, Integer> got = new LinkedHashMap<>();
            r.aspectMap().forEach((k, v) -> got.put(k.location().getPath(), v));
            Map<String, Integer> exp = new LinkedHashMap<>();
            for (String pair : w[3].split(",")) {
                exp.put(pair.split(":")[0], Integer.parseInt(pair.split(":")[1]));
            }
            if (!got.equals(exp)) {
                problems.add(name + " aspects " + got);
            }
            if (r.research().isEmpty()) {
                problems.add(name + " is not research-gated");
            }
            if (level.getRecipeManager().byKey(id("infusion/display_" + name)).isEmpty()) {
                problems.add("no research display page for " + name);
            }
        });
        // research entries at the original cells, parent general_infusion (sheeder: sheep_infusion)
        Map<String, int[]> cells = Map.of("cow_infusion", new int[]{9, -5}, "sheep_infusion", new int[]{10, -5}, "chicken_infusion", new int[]{11, -5},
                "pig_infusion", new int[]{12, -5}, "sheeder_infusion", new int[]{10, -7}, "cat_infusion", new int[]{13, -5},
                "dog_infusion", new int[]{14, -5}, "horse_infusion", new int[]{15, -5}, "nightmare_infusion", new int[]{17, -7});
        var resources = level.getServer().getResourceManager();
        cells.forEach((name, cell) -> {
            var res = resources.getResource(id("thaumaturge/research_entry/" + name + ".json"));
            if (res.isEmpty()) {
                problems.add("research " + name + " missing");
                return;
            }
            try (var in = new InputStreamReader(res.get().open())) {
                JsonObject j = JsonParser.parseReader(in).getAsJsonObject();
                String parent = name.equals("sheeder_infusion") ? "thaumichorizons:sheep_infusion"
                        : name.equals("nightmare_infusion") ? "thaumichorizons:horse_infusion" : "thaumichorizons:general_infusion";
                if (name.equals("nightmare_infusion") && !j.getAsJsonArray("parents").toString().contains("thaumaturge:levitator")) {
                    problems.add("nightmare_infusion is not gated on the levitator: " + j.getAsJsonArray("parents"));
                }
                if (j.get("column").getAsInt() != cell[0] || j.get("row").getAsInt() != cell[1]) {
                    problems.add(name + " is at " + j.get("column") + "," + j.get("row"));
                }
                if (!j.getAsJsonArray("parents").get(0).getAsString().equals(parent)) {
                    problems.add(name + " parent " + j.getAsJsonArray("parents"));
                }
            } catch (Exception ex) {
                problems.add(name + ": " + ex);
            }
        });
        // entity types, eggs with real colours (bug fix: the original showed only the purple secondary)
        Map<String, Integer> eggs = new LinkedHashMap<>(Map.of("chocolate_cow", 8667136, "chromatic_sheep", 16777215, "self_shearing_sheep", 16777215,
                "sheeder", 16777215, "scholar_chicken", 0, "gold_chicken", 13873152, "ore_boar", 9671571, "taintfeeder", 3801179));
        eggs.putAll(Map.of("guardian_panther", 16761600, "gravekeeper", 16776960, "familiar", 0, "seawolf", 32, "nether_hound", 16714752,
                "lunar_wolf", 16777215, "endersteed", 10813695, "nightmare", 16777215));
        eggs.forEach((name, colour) -> {
            Item egg = BuiltInRegistries.ITEM.get(id(name + "_spawn_egg"));
            if (!(egg instanceof DeferredSpawnEggItem spawn)) {
                problems.add("no spawn egg " + name);
                return;
            }
            if (spawn.getColor(0) != (colour | 0xFF000000) && spawn.getColor(0) != colour) {
                problems.add(name + " egg primary colour " + spawn.getColor(0));
            }
            if ((spawn.getColor(1) & 0xFFFFFF) != 0xA500FF) {
                problems.add(name + " egg secondary colour " + spawn.getColor(1));
            }
            Entity e = BuiltInRegistries.ENTITY_TYPE.get(id(name)).create(level);
            if (!(e instanceof Mob mob) || mob.getMaxHealth() <= 0) {
                problems.add(name + " entity cannot be created");
            }
        });
        // loot tables exist
        for (String n : new String[]{"chocolate_cow", "chromatic_sheep", "self_shearing_sheep", "sheeder", "scholar_chicken", "gold_chicken", "ore_boar", "taintfeeder",
                "guardian_panther", "gravekeeper", "familiar", "seawolf", "lunar_wolf", "nether_hound", "endersteed", "nightmare"}) {
            LootTable t = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id("entities/" + n)));
            if (t == LootTable.EMPTY && !n.equals("sheeder")) {
                problems.add("no loot table " + n);
            }
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ the ritual: every recipe through the vat

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 300)
    public static void every_species_recipe_converts_and_keeps_data(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        boolean events = VatRitual.eventsEnabled;
        VatRitual.eventsEnabled = false;
        try {
            BlockPos c = vat(helper);
            VatBlockEntity be = be(helper, c);
            ServerPlayer p = player(helper, true);
            for (RecipeHolder<CreatureInfusionRecipe> h : speciesRecipes(level)) {
                CreatureInfusionRecipe r = h.value();
                String name = h.id().getPath().substring("creature_infusion/".length());
                EntityType<?> in = BuiltInRegistries.ENTITY_TYPE.get(r.species().get().input());
                LivingEntity e = (LivingEntity) in.create(level);
                boolean full = name.equals("sheeder_from_sheep");
                e.setHealth(full ? e.getMaxHealth() : 3.0F);
                e.setCustomName(net.minecraft.network.chat.Component.literal("Betty"));
                if (e instanceof AgeableMob a) {
                    a.setAge(-500);
                }
                MobTraits.add(e, InfusionTraits.QUICKSILVER_LIMBS);
                CompoundTag tag = new CompoundTag();
                e.save(tag);
                be.setOccupant(tag);
                List<ItemStack> items = new ArrayList<>();
                for (var comp : r.components()) {
                    items.add(comp.getItems()[0].copy());
                }
                layout(helper, c, items);
                if (!be.startInfusion(level, p)) {
                    problems.add(name + ": the infusion did not start");
                    continue;
                }
                be.ritual().instability = 0;
                tick(helper, c, 1);
                r.aspectMap().forEach((a, n) -> be.accept(a, n, false));
                int ticks = 1;
                while (be.mode() == VatBlockEntity.MODE_INFUSION && ticks < 900) {
                    tick(helper, c, 1);
                    ticks++;
                }
                LivingEntity occ = be.occupant(level);
                if (be.mode() != VatBlockEntity.MODE_CURATIVE || occ == null) {
                    problems.add(name + ": did not finish");
                    continue;
                }
                if (!typeId(occ).equals(r.species().get().output().toString())) {
                    problems.add(name + ": the occupant is a " + typeId(occ));
                    continue;
                }
                if (occ.getCustomName() == null || !occ.getCustomName().getString().equals("Betty")) {
                    problems.add(name + ": the name was lost");
                }
                if (occ instanceof AgeableMob a && a.getAge() != -500) {
                    problems.add(name + ": age " + a.getAge());
                }
                if (!MobTraits.has(occ, InfusionTraits.key("quicksilver_limbs"))) {
                    problems.add(name + ": the earlier trait was lost");
                }
                if (!InfusionData.of(occ).costKeys().equals(r.aspectMap())) {
                    problems.add(name + ": costs " + InfusionData.of(occ).costKeys());
                }
                float wantHealth = full ? occ.getMaxHealth() : 3.0F;
                if (Math.abs(occ.getHealth() - wantHealth) > 0.01F) {
                    problems.add(name + ": health " + occ.getHealth() + " want " + wantHealth);
                }
                if (name.equals("sheeder_from_sheep") && occ.getMaxHealth() != 16.0F) {
                    problems.add("a Sheeder made from a sheep has " + occ.getMaxHealth() + " health (a spider's 16)");
                }
                if (!(occ instanceof Mob m && m.isPersistenceRequired())) {
                    problems.add(name + ": not persistent");
                }
                // one species per creature: the output is another type, so no species recipe matches it again
                for (RecipeHolder<CreatureInfusionRecipe> other : speciesRecipes(level)) {
                    if (other.value().species().get().input().toString().equals(typeId(occ))) {
                        continue; // a recipe made for this very type (Endersteed -> Nightmare) is a legitimate next step
                    }
                    List<ItemStack> again = new ArrayList<>();
                    for (var comp : other.value().components()) {
                        again.add(comp.getItems()[0].copy());
                    }
                    layout(helper, c, again);
                    if (be.startInfusion(level, p)) {
                        problems.add(name + ": a second species infusion (" + other.id().getPath() + ") started on the " + typeId(occ));
                        be.ritual().instability = 0;
                        break;
                    }
                }
                // the same data round-trips
                LivingEntity back = (LivingEntity) EntityType.create(be.occupantData(), level).orElse(null);
                if (back == null || !typeId(back).equals(typeId(occ)) || !MobTraits.has(back, InfusionTraits.key("quicksilver_limbs"))) {
                    problems.add(name + ": the converted creature does not survive saving");
                }
            }
        } finally {
            VatRitual.eventsEnabled = events;
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void species_start_rules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper);
        VatBlockEntity be = be(helper, c);
        CreatureInfusionRecipe choc = (CreatureInfusionRecipe) level.getRecipeManager().byKey(id("creature_infusion/chocolate_cow")).get().value();
        List<ItemStack> items = new ArrayList<>();
        choc.components().forEach(i -> items.add(i.getItems()[0].copy()));
        layout(helper, c, items);
        CompoundTag cow = new CompoundTag();
        EntityType.COW.create(level).save(cow);
        be.setOccupant(cow);
        if (be.startInfusion(level, player(helper, false))) {
            problems.add("started without the cow research");
        }
        // the wrong creature: a sheep does not take the cow recipe
        CompoundTag sheep = new CompoundTag();
        EntityType.SHEEP.create(level).save(sheep);
        be.setOccupant(sheep);
        if (be.startInfusion(level, player(helper, true))) {
            problems.add("the cow recipe started on a sheep");
        }
        // a Mooshroom (a vanilla Cow subclass) is another type: no cow recipe applies to it
        CompoundTag moo = new CompoundTag();
        EntityType.MOOSHROOM.create(level).save(moo);
        be.setOccupant(moo);
        if (be.startInfusion(level, player(helper, true))) {
            problems.add("the cow recipe started on a mooshroom");
        }
        be.setOccupant(cow);
        if (!be.startInfusion(level, player(helper, true))) {
            problems.add("the cow recipe did not start on a cow");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ chocolate

    @GameTest(template = "big", batch = BATCH)
    public static void chocolate_cow_milks_chocolate_and_the_bucket_cures(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var cow = helper.spawnWithNoFreeWill(THSpecies.CHOCOLATE_COW.get(), new BlockPos(3, 1, 3));
        ServerPlayer p = player(helper, false);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        InteractionResult r = cow.mobInteract(p, InteractionHand.MAIN_HAND);
        if (!r.consumesAction() || !p.getMainHandItem().is(THSpecies.CHOCOLATE_BUCKET.get())) {
            problems.add("an empty bucket on the chocolate cow gave " + p.getMainHandItem());
        }
        // a calf cannot be milked (the original's missing baby check is fixed)
        var calf = helper.spawnWithNoFreeWill(THSpecies.CHOCOLATE_COW.get(), new BlockPos(5, 1, 3));
        calf.setAge(-1000);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        calf.mobInteract(p, InteractionHand.MAIN_HAND);
        if (!p.getMainHandItem().is(Items.BUCKET)) {
            problems.add("a calf was milked");
        }
        // a vanilla cow is untouched
        var plain = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(7, 1, 3));
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        plain.mobInteract(p, InteractionHand.MAIN_HAND);
        if (!p.getMainHandItem().is(Items.MILK_BUCKET)) {
            problems.add("a vanilla cow stopped giving milk");
        }
        // drinking: cures like milk, returns the bucket
        p.addEffect(new MobEffectInstance(MobEffects.POISON, 600));
        ItemStack choc = new ItemStack(THSpecies.CHOCOLATE_BUCKET.get());
        ItemStack left = choc.getItem().finishUsingItem(choc, level, p);
        if (p.hasEffect(MobEffects.POISON)) {
            problems.add("the chocolate milk did not cure poison");
        }
        if (!left.is(Items.BUCKET)) {
            problems.add("drinking left " + left);
        }
        if (new ItemStack(THSpecies.CHOCOLATE_BUCKET.get()).getUseDuration(p) != 32 || new ItemStack(THSpecies.CHOCOLATE_BUCKET.get()).getMaxStackSize() != 1) {
            problems.add("bucket use time or stack size");
        }
        // food numbers: bar 1 nutrition x2.0, ice cream 3 x4.0
        var bar = new ItemStack(THSpecies.CHOCOLATE_BAR.get()).get(net.minecraft.core.component.DataComponents.FOOD);
        var ice = new ItemStack(THSpecies.CHOCOLATE_ICE_CREAM.get()).get(net.minecraft.core.component.DataComponents.FOOD);
        if (bar == null || bar.nutrition() != 1 || Math.abs(bar.saturation() - 4.0F) > 1.0e-4) {
            problems.add("chocolate bar food " + bar);
        }
        if (ice == null || ice.nutrition() != 3 || Math.abs(ice.saturation() - 24.0F) > 1.0e-4) {
            problems.add("ice cream food " + ice);
        }
        // recipes: bar from the bucket (bucket returned), block both ways, ice cream (arcane), golden egg smelts to a nugget
        for (String rid : new String[]{"chocolate_bar", "chocolate_block", "chocolate_bar_from_block", "arcane_workbench/chocolate_ice_cream",
                "golden_egg_smelting"}) {
            if (level.getRecipeManager().byKey(id(rid)).isEmpty()) {
                problems.add("no recipe " + rid);
            }
        }
        var smelt = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(new ItemStack(THSpecies.GOLDEN_EGG.get())), level);
        if (smelt.isEmpty() || !smelt.get().value().getResultItem(level.registryAccess()).is(Items.GOLD_NUGGET) || smelt.get().value().getExperience() != 1.0F) {
            problems.add("golden egg smelting " + smelt);
        }
        if (THSpecies.TENEBROUS_EGG.get().getDefaultInstance().getMaxStackSize() != 16 || THSpecies.GOLDEN_EGG.get().getDefaultInstance().getMaxStackSize() != 16) {
            problems.add("egg stack sizes");
        }
        if (!new ItemStack(THSpecies.TENEBROUS_EGG.get()).is(net.minecraft.tags.ItemTags.create(ResourceLocation.parse("c:dyes/black")))) {
            problems.add("the ink egg is not a black dye");
        }
        if (THSpecies.CHOCOLATE_BLOCK.get().defaultBlockState().getDestroySpeed(level, BlockPos.ZERO) != 0.5F) {
            problems.add("block hardness");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ sheep

    @GameTest(template = "big", batch = BATCH)
    public static void chromatic_sheep_cycles_and_self_shearing_sheep_shears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ChromaticSheep chroma = THSpecies.CHROMATIC_SHEEP.get().create(level);
        chroma.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1.0, 3.5)));
        chroma.setColor(DyeColor.WHITE);
        for (int i = 1; i <= 17; i++) {
            chroma.tickCount = 30 * i;
            chroma.aiStep();
            DyeColor want = DyeColor.byId(i % 16);
            if (chroma.getColor() != want) {
                problems.add("step " + i + ": colour " + chroma.getColor() + ", want " + want);
                break;
            }
        }
        DyeColor before = chroma.getColor();
        chroma.tickCount = 31;
        chroma.aiStep();
        if (chroma.getColor() != before) {
            problems.add("the colour changed off the 30-tick beat");
        }
        chroma.setSheared(true);
        chroma.tickCount = 60;
        chroma.aiStep();
        if (chroma.getColor() == before || !chroma.isSheared()) {
            problems.add("a sheared sheep stopped cycling or lost its sheared state");
        }

        SelfShearingSheep sheep = THSpecies.SELF_SHEARING_SHEEP.get().create(level);
        sheep.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(8.5, 1.0, 8.5)));
        sheep.setColor(DyeColor.RED);
        sheep.tickCount = 99;
        sheep.aiStep();
        if (sheep.isSheared()) {
            problems.add("sheared off the 100-tick beat");
        }
        sheep.tickCount = 100;
        sheep.aiStep();
        Map<Item, Integer> drops = collect(helper, new BlockPos(8, 1, 8));
        int wool = drops.getOrDefault(Items.RED_WOOL, 0);
        if (!sheep.isSheared() || wool < 1 || wool > 3) {
            problems.add("self-shearing gave " + wool + " red wool, sheared " + sheep.isSheared());
        }
        sheep.tickCount = 200;
        sheep.aiStep();
        if (collect(helper, new BlockPos(8, 1, 8)).getOrDefault(Items.RED_WOOL, 0) != 0) {
            problems.add("a sheared sheep dropped wool again");
        }
        sheep.ate();
        sheep.tickCount = 300;
        sheep.aiStep();
        if (collect(helper, new BlockPos(8, 1, 8)).getOrDefault(Items.RED_WOOL, 0) < 1) {
            problems.add("wool grown back was not sheared");
        }
        SelfShearingSheep lamb = THSpecies.SELF_SHEARING_SHEEP.get().create(level);
        lamb.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(8.5, 1.0, 8.5)));
        lamb.setBaby(true);
        lamb.tickCount = 100;
        lamb.aiStep();
        if (lamb.isSheared()) {
            problems.add("a lamb sheared itself");
        }
        // offspring are plain sheep
        Sheep child = sheep.getBreedOffspring(level, sheep);
        if (child == null || child.getType() != EntityType.SHEEP) {
            problems.add("offspring type " + (child == null ? null : child.getType()));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void sheeder_shears_regrows_climbs_and_fights_back(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Sheeder d = helper.spawn(THSpecies.SHEEDER.get(), new BlockPos(4, 1, 4));
        ServerPlayer p = player(helper, false);
        if (!d.readyForShearing() || d.isSheared()) {
            problems.add("a new sheeder is not ready for shearing");
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        InteractionResult r = d.mobInteract(p, InteractionHand.MAIN_HAND);
        int string = collect(helper, new BlockPos(4, 1, 4)).getOrDefault(Items.STRING, 0);
        if (!r.consumesAction() || !d.isSheared() || string < 2 || string > 5) {
            problems.add("shearing gave " + string + " string, result " + r + ", sheared " + d.isSheared());
        }
        if (p.getMainHandItem().getDamageValue() != 1) {
            problems.add("shears were not damaged once");
        }
        if (d.readyForShearing()) {
            problems.add("a sheared sheeder is ready again at once");
        }
        d.mobInteract(p, InteractionHand.MAIN_HAND);
        if (!collect(helper, new BlockPos(4, 1, 4)).isEmpty()) {
            problems.add("a sheared sheeder dropped string again");
        }
        d.ate();
        if (d.isSheared() || !d.readyForShearing()) {
            problems.add("eating grass did not regrow the silk");
        }
        // the 2-5 range over many shearings
        int lo = 99;
        int hi = 0;
        for (int i = 0; i < 80; i++) {
            d.setSheared(false);
            d.shear(SoundSource.PLAYERS);
            int n = collect(helper, new BlockPos(4, 1, 4)).getOrDefault(Items.STRING, 0);
            lo = Math.min(lo, n);
            hi = Math.max(hi, n);
        }
        if (lo != 2 || hi != 5) {
            problems.add("string per shearing ranges " + lo + ".." + hi + ", want 2..5");
        }
        // save and load keeps the shorn state
        d.setSheared(true);
        CompoundTag t = new CompoundTag();
        d.save(t);
        Sheeder loaded = (Sheeder) EntityType.create(t, level).get();
        if (!loaded.isSheared()) {
            problems.add("the sheared flag was not saved");
        }
        // behaviour: spider body (climbs), sheep habits, never goes for players but fights back
        List<Class<?>> goals = ((MobAccessor) d).thaumaturge$getGoalSelector().getAvailableGoals().stream().<Class<?>>map(g -> g.getGoal().getClass()).toList();
        for (Class<?> want : List.of(MeleeAttackGoal.class, LeapAtTargetGoal.class, EatBlockGoal.class, TemptGoal.class)) {
            if (!goals.contains(want)) {
                problems.add("no " + want.getSimpleName());
            }
        }
        List<Class<?>> targets = ((MobAccessor) d).thaumaturge$getTargetSelector().getAvailableGoals().stream().<Class<?>>map(g -> g.getGoal().getClass()).toList();
        if (!targets.contains(HurtByTargetGoal.class) || targets.contains(NearestAttackableTargetGoal.class)) {
            problems.add("target goals " + targets);
        }
        if (!(d.getNavigation() instanceof WallClimberNavigation)) {
            problems.add("it does not climb walls");
        }
        if (d.isPreventingPlayerRest(p)) {
            problems.add("a sheeder prevents sleeping");
        }
        if (d.getType().getCategory() != net.minecraft.world.entity.MobCategory.CREATURE) {
            problems.add("category " + d.getType().getCategory());
        }
        d.hurt(level.damageSources().playerAttack(p), 1.0F);
        if (d.getLastHurtByMob() != p) {
            problems.add("a hit sheeder does not remember its attacker");
        }
        // death: 1 string while it wears its silk, none shorn, no looting extras in the table
        Sheeder wool = helper.spawnWithNoFreeWill(THSpecies.SHEEDER.get(), new BlockPos(10, 1, 10));
        wool.kill();
        int dropped = collect(helper, new BlockPos(10, 1, 10)).getOrDefault(Items.STRING, 0);
        if (dropped != 1) {
            problems.add("a silk-clad sheeder dropped " + dropped + " string");
        }
        Sheeder shorn = helper.spawnWithNoFreeWill(THSpecies.SHEEDER.get(), new BlockPos(10, 1, 10));
        shorn.setSheared(true);
        shorn.kill();
        dropped = collect(helper, new BlockPos(10, 1, 10)).getOrDefault(Items.STRING, 0);
        if (dropped != 0) {
            problems.add("a shorn sheeder dropped " + dropped + " string");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ chickens

    @GameTest(template = "big", batch = BATCH)
    public static void chickens_lay_their_own_products(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        net.minecraft.world.phys.Vec3 at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1.0, 3.5));
        ScholarChicken s = THSpecies.SCHOLAR_CHICKEN.get().create(level);
        s.setPos(at);
        s.egg = 1;
        s.feather = 2;
        s.eggTime = 1;
        s.aiStep();
        Map<Item, Integer> got = collect(helper, new BlockPos(3, 1, 3));
        if (got.getOrDefault(THSpecies.TENEBROUS_EGG.get(), 0) != 1 || got.containsKey(Items.EGG) || got.containsKey(Items.FEATHER)) {
            problems.add("scholar first tick laid " + got);
        }
        if (s.egg < 6000 || s.egg > 11999) {
            problems.add("scholar egg timer reset to " + s.egg);
        }
        s.aiStep();
        got = collect(helper, new BlockPos(3, 1, 3));
        if (got.getOrDefault(Items.FEATHER, 0) != 1 || got.size() != 1 || s.feather < 4000 || s.feather > 7999) {
            problems.add("scholar feather " + got + " timer " + s.feather);
        }
        CompoundTag t = new CompoundTag();
        s.save(t);
        if (t.getInt("egg") != s.egg || t.getInt("feather") != s.feather) {
            problems.add("scholar timers not saved");
        }
        ScholarChicken chick = THSpecies.SCHOLAR_CHICKEN.get().create(level);
        chick.setPos(at);
        chick.setBaby(true);
        chick.egg = 1;
        chick.feather = 1;
        chick.aiStep();
        if (!collect(helper, new BlockPos(3, 1, 3)).isEmpty() || chick.egg != 1) {
            problems.add("a chick laid");
        }
        ScholarChicken jockey = THSpecies.SCHOLAR_CHICKEN.get().create(level);
        jockey.setPos(at);
        jockey.setChickenJockey(true);
        jockey.egg = 1;
        jockey.aiStep();
        if (!collect(helper, new BlockPos(3, 1, 3)).isEmpty()) {
            problems.add("a chicken jockey laid");
        }

        GoldChicken g = THSpecies.GOLD_CHICKEN.get().create(level);
        g.setPos(at);
        g.egg = 1;
        g.eggTime = 1;
        g.aiStep();
        got = collect(helper, new BlockPos(3, 1, 3));
        if (got.getOrDefault(THSpecies.GOLDEN_EGG.get(), 0) != 1 || got.size() != 1 || g.egg < 8000 || g.egg > 15999) {
            problems.add("gold chicken laid " + got + " timer " + g.egg);
        }
        // the ranges over many resets
        int lo = Integer.MAX_VALUE;
        int hi = 0;
        for (int i = 0; i < 400; i++) {
            g.egg = 1;
            g.aiStep();
            lo = Math.min(lo, g.egg);
            hi = Math.max(hi, g.egg);
        }
        collect(helper, new BlockPos(3, 1, 3));
        if (lo < 8000 || hi > 15999 || hi - lo < 4000) {
            problems.add("gold egg timer range " + lo + ".." + hi);
        }
        // offspring are plain chickens
        Chicken child = g.getBreedOffspring(level, g);
        if (child == null || child.getType() != EntityType.CHICKEN) {
            problems.add("chicken offspring type");
        }
        TestSupport.done(helper, problems);
    }

    // ------------------------------------------------------------------ pigs

    @GameTest(template = "big", batch = BATCH)
    public static void ore_boar_table_eating_and_loot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        // the nugget table by roll
        for (int roll = 0; roll < 75; roll++) {
            Item item = OreBoar.nuggetFor(roll);
            if (roll < 6 && item != Items.GOLD_NUGGET) {
                problems.add("roll " + roll + " gave " + item);
            }
            if (roll >= 40 && roll < 50 && item != BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumaturge", "nugget_quicksilver"))) {
                problems.add("roll " + roll + " gave " + item + ", want the quicksilver drop");
            }
            if (roll >= 50 && (item == null || !BuiltInRegistries.ITEM.getKey(item).getPath().contains("iron"))) {
                problems.add("roll " + roll + " gave " + item + ", want an iron nugget");
            }
        }
        // statistics: weights 6 gold, 6 silver, 8 copper, 10 tin, 10 lead, 10 quicksilver, 25 iron; a missing metal is re-rolled
        int[] weights = {6, 6, 8, 10, 10, 10, 25};
        int[] rolls = {0, 6, 12, 20, 30, 40, 50};
        double total = 0;
        for (int i = 0; i < weights.length; i++) {
            if (OreBoar.nuggetFor(rolls[i]) != null) {
                total += weights[i];
            }
        }
        RandomSource rand = RandomSource.create(7);
        int n = 8000;
        int gold = 0;
        int iron = 0;
        for (int i = 0; i < n; i++) {
            ItemStack s = OreBoar.rollNugget(rand);
            if (s.is(Items.GOLD_NUGGET)) {
                gold++;
            } else if (BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().contains("iron")) {
                iron++;
            }
        }
        if (Math.abs(gold / (double) n - 6 / total) > 0.025 || Math.abs(iron / (double) n - 25 / total) > 0.03) {
            problems.add("nugget shares gold " + gold / (double) n + " iron " + iron / (double) n + " of total weight " + total);
        }
        // eating: 1-15 per cobblestone, a nugget at 100 with the remainder kept
        OreBoar boar = helper.spawnWithNoFreeWill(THSpecies.ORE_BOAR.get(), new BlockPos(1, 1, 7));
        boar.nuggetPercent = 0;
        int lo = 99;
        int hi = 0;
        for (int i = 0; i < 400; i++) {
            boar.nuggetPercent = 0;
            boar.eatStone();
            lo = Math.min(lo, boar.nuggetPercent);
            hi = Math.max(hi, boar.nuggetPercent);
        }
        if (lo != 1 || hi != 15) {
            problems.add("one cobblestone adds " + lo + ".." + hi + ", want 1..15");
        }
        collect(helper, new BlockPos(1, 1, 7));
        boar.nuggetPercent = 99;
        boar.eatStone();
        if (boar.nuggetPercent < 0 || boar.nuggetPercent > 14 || collect(helper, new BlockPos(1, 1, 7)).values().stream().mapToInt(Integer::intValue).sum() != 1) {
            problems.add("at 100 the boar should drop one nugget and keep the remainder: " + boar.nuggetPercent);
        }
        CompoundTag t = new CompoundTag();
        boar.nuggetPercent = 42;
        boar.save(t);
        if (t.getInt("percent") != 42) {
            problems.add("percent not saved");
        }
        // the goal: finds cobblestone up to 16 blocks (the original's effective reach was 11), eats one per bite
        ItemEntity far = new ItemEntity(level, helper.absoluteVec(new net.minecraft.world.phys.Vec3(14.5, 1.0, 7.5)).x, boar.getY(), boar.getZ(),
                new ItemStack(Items.COBBLESTONE, 3));
        far.setPickUpDelay(0);
        level.addFreshEntity(far);
        OreBoar.EatStoneGoal goal = new OreBoar.EatStoneGoal(boar);
        if (!goal.canUse()) {
            problems.add("cobblestone 13 blocks away was not found");
        }
        far.setPos(boar.getX() + 1.0, boar.getY(), boar.getZ());
        boar.nuggetPercent = 0;
        goal.canUse();
        goal.start();
        goal.tick();
        if (far.getItem().getCount() != 2 || boar.nuggetPercent < 1 || boar.nuggetPercent > 15) {
            problems.add("one bite left " + far.getItem().getCount() + " cobblestone, percent " + boar.nuggetPercent);
        }
        far.getItem().setCount(1);
        goal.tick();
        if (!far.isRemoved()) {
            problems.add("the last cobblestone was not eaten away");
        }
        ItemEntity stone = new ItemEntity(level, boar.getX() + 1.0, boar.getY(), boar.getZ(), new ItemStack(Items.STONE));
        stone.setPickUpDelay(0);
        level.addFreshEntity(stone);
        if (new OreBoar.EatStoneGoal(boar).canUse()) {
            problems.add("it ate plain stone");
        }
        stone.discard();
        // loot: 1-3 stone, no pork
        int minStone = 99;
        int maxStone = 0;
        for (int i = 0; i < 60; i++) {
            OreBoar dead = helper.spawnWithNoFreeWill(THSpecies.ORE_BOAR.get(), new BlockPos(12, 1, 2));
            dead.kill();
            Map<Item, Integer> loot = collect(helper, new BlockPos(12, 1, 2));
            int stones = loot.getOrDefault(Items.STONE, 0);
            minStone = Math.min(minStone, stones);
            maxStone = Math.max(maxStone, stones);
            if (loot.containsKey(Items.PORKCHOP) || loot.containsKey(Items.COOKED_PORKCHOP)) {
                problems.add("an ore boar dropped pork");
                break;
            }
        }
        if (minStone != 1 || maxStone != 3) {
            problems.add("stone drops range " + minStone + ".." + maxStone + ", want 1..3");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 100)
    public static void taintfeeder_ignores_the_taint_effects(GameTestHelper helper) {
        Taintfeeder pig = helper.spawnWithNoFreeWill(THSpecies.TAINTFEEDER.get(), new BlockPos(3, 1, 3));
        // spawnWithNoFreeWill removes goals but the server AI step still runs
        pig.addEffect(new MobEffectInstance(TTMobEffects.FLUX_TAINT, 2000));
        pig.addEffect(new MobEffectInstance(TTMobEffects.VIS_EXHAUST, 2000));
        pig.addEffect(new MobEffectInstance(TTMobEffects.INFECTIOUS_VIS_EXHAUST, 2000));
        pig.addEffect(new MobEffectInstance(MobEffects.POISON, 2000));
        helper.runAfterDelay(5, () -> {
            List<String> problems = new ArrayList<>();
            if (pig.hasEffect(TTMobEffects.FLUX_TAINT) || pig.hasEffect(TTMobEffects.VIS_EXHAUST) || pig.hasEffect(TTMobEffects.INFECTIOUS_VIS_EXHAUST)) {
                problems.add("a taint effect stayed on the taintfeeder");
            }
            if (!pig.hasEffect(MobEffects.POISON)) {
                problems.add("it lost an ordinary effect too");
            }
            TestSupport.done(helper, problems);
        });
    }

    @GameTest(template = "big", batch = BATCH)
    public static void taintfeeder_eats_taint(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Taintfeeder pig = helper.spawn(THSpecies.TAINTFEEDER.get(), new BlockPos(7, 1, 7));
        BlockPos pigPos = pig.blockPosition();
        BlockPos rock = pigPos.offset(1, 0, 0);
        // a taint block with air above is food; one buried under another block is not (the eater reaches the open ones)
        level.setBlock(rock, TTBlocks.TAINT_ROCK.get().defaultBlockState(), 3);
        if (!Taintfeeder.edible(level, rock)) {
            problems.add("an exposed taint block is not edible");
        }
        level.setBlock(rock.above(), Blocks.STONE.defaultBlockState(), 3);
        if (Taintfeeder.edible(level, rock)) {
            problems.add("a buried taint block is edible");
        }
        level.setBlock(rock.above(), Blocks.AIR.defaultBlockState(), 3);
        pig.setHealth(5.0F);
        Taintfeeder.EatTaintGoal goal = new Taintfeeder.EatTaintGoal(pig);
        if (!goal.canUse()) {
            problems.add("the goal did not find the taint block");
        } else {
            goal.start();
            goal.tick();
            if (!level.getBlockState(rock).isAir()) {
                problems.add("the taint block was not eaten");
            }
            if (Math.abs(pig.getHealth() - 6.0F) > 0.01F) {
                problems.add("a bite healed " + (pig.getHealth() - 5.0F));
            }
            // the cooldown: no new target for 60 ticks
            level.setBlock(rock, TTBlocks.TAINT_ROCK.get().defaultBlockState(), 3);
            boolean early = false;
            for (int i = 0; i < 60; i++) {
                early |= goal.canUse();
            }
            if (early) {
                problems.add("it bit again inside the cooldown");
            }
            if (!goal.canUse()) {
                problems.add("it did not bite again after the cooldown");
            }
        }
        level.setBlock(rock, Blocks.AIR.defaultBlockState(), 3);
        // grass in a tainted biome becomes dirt and the column is restored
        BlockPos grass = pigPos.offset(0, -1, 2);
        level.setBlock(grass, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
        level.setBlock(grass.above(), Blocks.AIR.defaultBlockState(), 3);
        if (Taintfeeder.edible(level, grass) && !TaintBiomeManager.isTainted(level, grass)) {
            problems.add("grass outside the taint is edible");
        }
        TaintBiomeManager.replaceColumn(level, grass, TTBiomes.TAINTED_LANDS);
        if (TaintBiomeManager.isTainted(level, grass)) {
            if (!Taintfeeder.edible(level, grass) || !pig.eat(level, grass)) {
                problems.add("grass in a tainted biome was not eaten");
            } else if (!level.getBlockState(grass).is(Blocks.DIRT)) {
                problems.add("the eaten grass became " + level.getBlockState(grass));
            } else if (TaintBiomeManager.isTainted(level, grass)) {
                problems.add("the column kept its tainted biome");
            }
        }
        TestSupport.scrubTaint(level, pigPos, 40);
        TestSupport.done(helper, problems);
    }

    // ================================================================== H3-2: cat, dog and horse lines

    private static List<Class<?>> goalsOf(Mob mob) {
        return ((MobAccessor) mob).thaumaturge$getGoalSelector().getAvailableGoals().stream().<Class<?>>map(g -> g.getGoal().getClass()).toList();
    }

    private static List<Class<?>> targetsOf(Mob mob) {
        return ((MobAccessor) mob).thaumaturge$getTargetSelector().getAvailableGoals().stream().<Class<?>>map(g -> g.getGoal().getClass()).toList();
    }

    private static void floor(GameTestHelper helper, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                for (int y = 1; y <= 6; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1.0e-4;
    }

    @GameTest(template = "big", batch = BATCH)
    public static void guardian_panther_numbers_goals_and_food(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        GuardianPanther p = THSpecies.GUARDIAN_PANTHER.get().create(level);
        if (!near(p.getAttributeValue(Attributes.MAX_HEALTH), 24.0) || !near(p.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.5)
                || !near(p.getAttributeValue(Attributes.ATTACK_DAMAGE), 6.0)) {
            problems.add("panther numbers " + p.getMaxHealth() + " " + p.getAttributeValue(Attributes.MOVEMENT_SPEED) + " " + p.getAttributeValue(Attributes.ATTACK_DAMAGE));
        }
        if (!p.isTame()) {
            problems.add("the panther is not tame");
        }
        if (Math.abs(p.getBbWidth() - 1.2F) > 1.0e-3 || Math.abs(p.getBbHeight() - 1.6F) > 1.0e-3) {
            problems.add("panther size " + p.getBbWidth() + " x " + p.getBbHeight());
        }
        List<Class<?>> goals = goalsOf(p);
        for (Class<?> want : List.of(FloatGoal.class, SitWhenOrderedToGoal.class, LeapAtTargetGoal.class, MeleeAttackGoal.class, FollowOwnerGoal.class, BreedGoal.class)) {
            if (!goals.contains(want)) {
                problems.add("panther lacks " + want.getSimpleName());
            }
        }
        for (Class<?> not : List.of(TemptGoal.class, CatSitOnBlockGoal.class, AvoidEntityGoal.class)) {
            if (goals.stream().anyMatch(g -> not.isAssignableFrom(g))) {
                problems.add("panther has " + not.getSimpleName());
            }
        }
        List<Class<?>> targets = targetsOf(p);
        if (!targets.contains(OwnerHurtByTargetGoal.class) || !targets.contains(OwnerHurtTargetGoal.class) || !targets.contains(HurtByTargetGoal.class)) {
            problems.add("panther targets " + targets);
        }
        // any food heals it by the nutrition, one item; at full health it is not eaten
        ServerPlayer player = player(helper, false);
        p.setHealth(5.0F);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF, 2));
        p.mobInteract(player, InteractionHand.MAIN_HAND);
        if (Math.abs(p.getHealth() - 13.0F) > 0.01F || player.getMainHandItem().getCount() != 1) {
            problems.add("the food gave health " + p.getHealth() + ", items left " + player.getMainHandItem().getCount());
        }
        p.setHealth(p.getMaxHealth());
        p.mobInteract(player, InteractionHand.MAIN_HAND);
        if (player.getMainHandItem().getCount() != 1) {
            problems.add("a full-health panther ate");
        }
        // the infused-stats reset: a cat rebuilt by the infusion gets the panther's numbers, not the cat's
        Cat cat = EntityType.CAT.create(level);
        LivingEntity made = SpeciesConversion.convert(level, cat, id("guardian_panther"));
        if (!(made instanceof GuardianPanther) || !near(made.getMaxHealth(), 24.0) || !near(made.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.5)
                || !near(made.getAttributeValue(Attributes.ATTACK_DAMAGE), 6.0)) {
            problems.add("a converted cat has " + (made == null ? "nothing" : made.getMaxHealth() + " health"));
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void guardian_panther_skin_variant_and_ocelot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        // a converted black cat keeps its variant and does not wear the ocelot skin
        Cat cat = EntityType.CAT.create(level);
        cat.setVariant(level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CAT_VARIANT).getHolderOrThrow(net.minecraft.world.entity.animal.CatVariant.ALL_BLACK));
        LivingEntity made = SpeciesConversion.convert(level, cat, id("guardian_panther"));
        if (!(made instanceof GuardianPanther converted)) {
            problems.add("conversion gave " + made);
        } else {
            if (converted.hasOcelotSkin()) {
                problems.add("a converted cat wears the ocelot skin");
            }
            if (!converted.getVariant().is(net.minecraft.world.entity.animal.CatVariant.ALL_BLACK)) {
                problems.add("converted variant " + converted.getVariant().getRegisteredName());
            }
            // save/load round trip
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            converted.save(tag);
            converted.setOcelotSkin(true);
            net.minecraft.world.entity.Entity back = EntityType.create(tag, level).orElse(null);
            if (!(back instanceof GuardianPanther b) || b.hasOcelotSkin() || !b.getVariant().is(net.minecraft.world.entity.animal.CatVariant.ALL_BLACK)) {
                problems.add("round trip of the converted panther failed");
            }
            net.minecraft.nbt.CompoundTag tag2 = new net.minecraft.nbt.CompoundTag();
            converted.save(tag2);
            net.minecraft.world.entity.Entity back2 = EntityType.create(tag2, level).orElse(null);
            if (!(back2 instanceof GuardianPanther b2) || !b2.hasOcelotSkin()) {
                problems.add("the ocelot flag did not survive a round trip");
            }
        }
        // a spawned panther is the ocelot
        GuardianPanther spawned = THSpecies.GUARDIAN_PANTHER.get().create(level);
        if (spawned.hasOcelotSkin()) {
            problems.add("a bare panther already has the flag");
        }
        spawned.finalizeSpawn(level, level.getCurrentDifficultyAt(spawned.blockPosition()), net.minecraft.world.entity.MobSpawnType.SPAWN_EGG, null);
        if (!spawned.hasOcelotSkin()) {
            problems.add("a spawned panther lacks the ocelot flag");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void gravekeeper_goal_fix_bite_and_aura(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Gravekeeper gk = THSpecies.GRAVEKEEPER.get().create(level);
        List<Class<?>> goals = goalsOf(gk);
        // bug fix: the sit-on-block goal is the one removed; the leap stays
        if (goals.contains(CatSitOnBlockGoal.class)) {
            problems.add("the gravekeeper still idles on blocks");
        }
        if (!goals.contains(LeapAtTargetGoal.class) || !goals.contains(SitWhenOrderedToGoal.class)) {
            problems.add("the gravekeeper lost the leap or the sit order: " + goals);
        }
        if (!targetsOf(gk).contains(NearestAttackableTargetGoal.class)) {
            problems.add("the gravekeeper does not hunt");
        }
        if (!gk.isTame() || !near(gk.getAttributeValue(Attributes.ATTACK_DAMAGE), Gravekeeper.BITE)) {
            problems.add("tame or bite damage");
        }
        gk.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(5.5, 1.0, 5.5)));
        var near = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(7, 1, 5));
        var far = helper.spawnWithNoFreeWill(EntityType.SKELETON, new BlockPos(5, 1, 14));
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(5, 1, 7));
        // the bite: nothing to the undead, 2 to anything else
        float zombieHealth = near.getHealth();
        boolean hit = gk.doHurtTarget(near);
        if (!hit || near.getHealth() != zombieHealth) {
            problems.add("the bite harmed an undead creature");
        }
        float cowHealth = cow.getHealth();
        gk.doHurtTarget(cow);
        if (Math.abs(cowHealth - cow.getHealth() - 2.0F) > 0.01F) {
            problems.add("the bite did " + (cowHealth - cow.getHealth()));
        }
        // the aura: undead within 5 blocks burn for a second, others and the far undead do not
        near.setRemainingFireTicks(0);
        gk.tickCount = Gravekeeper.AURA_INTERVAL;
        gk.customServerAiStep();
        if (near.getRemainingFireTicks() != Gravekeeper.FIRE_TICKS) {
            problems.add("the near zombie burns for " + near.getRemainingFireTicks());
        }
        if (far.getRemainingFireTicks() > 0) {
            problems.add("a skeleton 9 blocks away burns");
        }
        if (cow.getRemainingFireTicks() > 0) {
            problems.add("a cow burns");
        }
        // off the beat nothing is refreshed
        near.setRemainingFireTicks(0);
        gk.tickCount = Gravekeeper.AURA_INTERVAL + 1;
        gk.customServerAiStep();
        if (near.getRemainingFireTicks() != 0) {
            problems.add("the aura ran off its beat");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void familiar_and_lunar_wolf_charge_wands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "wandcharge");
        player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(5.5, 1.0, 5.5)));
        level.addFreshEntity(player); // the fake player is not in the level by itself, and the pulse looks for players there
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.STAFF_SILVERWOOD.get(), false);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        Familiar fam = helper.spawnWithNoFreeWill(THSpecies.FAMILIAR.get(), new BlockPos(7, 1, 5));
        // every 10 ticks: +1 centivis of every primal
        fam.tickCount = 10;
        fam.customServerAiStep();
        for (var primal : com.leclowndu93150.thaumaturge.api.aspect.TTAspects.PRIMALS) {
            if (WandVisHelper.getVis(wand, primal) != 1) {
                problems.add("familiar: " + primal.location().getPath() + " is " + WandVisHelper.getVis(wand, primal));
            }
        }
        fam.tickCount = 15;
        fam.customServerAiStep();
        if (WandVisHelper.getVis(wand, TTAspects.AER) != 1) {
            problems.add("the familiar charged off its beat");
        }
        // familiars add up
        Familiar second = helper.spawnWithNoFreeWill(THSpecies.FAMILIAR.get(), new BlockPos(3, 1, 5));
        fam.tickCount = 20;
        second.tickCount = 20;
        fam.customServerAiStep();
        second.customServerAiStep();
        if (WandVisHelper.getVis(wand, TTAspects.IGNIS) != 3) {
            problems.add("two familiars gave " + WandVisHelper.getVis(wand, TTAspects.IGNIS) + " (want 3)");
        }
        // out of range (6 blocks from the box edge) nothing
        Familiar far = helper.spawnWithNoFreeWill(THSpecies.FAMILIAR.get(), new BlockPos(5, 1, 14));
        far.tickCount = 10;
        far.customServerAiStep();
        if (WandVisHelper.getVis(wand, TTAspects.IGNIS) != 3) {
            problems.add("a distant familiar charged the wand");
        }
        // a lunar wolf: night only, interval 3,4,5,6,7 by the moon
        LunarWolf wolf = helper.spawnWithNoFreeWill(THSpecies.LUNAR_WOLF.get(), new BlockPos(5, 1, 7));
        float[] moons = {1.0F, 0.75F, 0.5F, 0.25F, 0.0F};
        int[] want = {3, 4, 5, 6, 7};
        for (int i = 0; i < moons.length; i++) {
            if (LunarWolf.interval(moons[i]) != want[i]) {
                problems.add("moon " + moons[i] + " interval " + LunarWolf.interval(moons[i]));
            }
        }
        int before = WandVisHelper.getVis(wand, TTAspects.TERRA);
        wolf.tickCount = 12;
        if (wolf.moonTick(false, 1.0F) != 0 || WandVisHelper.getVis(wand, TTAspects.TERRA) != before) {
            problems.add("the lunar wolf charged by day");
        }
        if (wolf.moonTick(true, 1.0F) != 1 || WandVisHelper.getVis(wand, TTAspects.TERRA) != before + 1) {
            problems.add("the lunar wolf did not charge on the full-moon beat (12 % 3)");
        }
        wolf.tickCount = 13;
        if (wolf.moonTick(true, 1.0F) != 0) {
            problems.add("the lunar wolf charged off the full-moon beat");
        }
        wolf.tickCount = 14;
        if (wolf.moonTick(true, 0.0F) != 1) {
            problems.add("the lunar wolf did not charge on the new-moon beat (14 % 7)");
        }
        if (LunarWolf.isNight(level) == level.isDay() && !level.dimensionType().hasFixedTime()) {
            problems.add("isNight disagrees with the level");
        }
        player.discard();
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void seawolf_swims_and_never_drowns(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.WATER);
        helper.setBlock(new BlockPos(5, 2, 5), Blocks.WATER);
        helper.setBlock(new BlockPos(7, 1, 5), Blocks.WATER);
        helper.setBlock(new BlockPos(7, 2, 5), Blocks.WATER);
        Seawolf sea = helper.spawnWithNoFreeWill(THSpecies.SEAWOLF.get(), new BlockPos(5, 1, 5));
        Wolf plain = helper.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(7, 1, 5));
        if (sea.getPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER) != 0.0F
                || plain.getPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER) == 0.0F) {
            problems.add("the seawolf does not path through water as air");
        }
        for (Wolf w : List.of(sea, plain)) {
            w.setYRot(0.0F);
            w.setDeltaMovement(0.0, 0.0, 0.0);
            w.setAirSupply(100);
            w.baseTick();
        }
        sea.setAirSupply(100);
        plain.setAirSupply(100);
        double sz = sea.getDeltaMovement().z;
        double pz = plain.getDeltaMovement().z;
        sea.aiStep();
        plain.aiStep();
        if (sea.getAirSupply() != Seawolf.AIR) {
            problems.add("the seawolf's air is " + sea.getAirSupply());
        }
        if (plain.getAirSupply() == Seawolf.AIR) {
            problems.add("a plain wolf kept its air");
        }
        // 0.025 of forward thrust (south = +z at yaw 0) that the plain wolf lacks
        double thrustSea = sea.getDeltaMovement().z - sz;
        double thrustPlain = plain.getDeltaMovement().z - pz;
        if (thrustSea - thrustPlain < 0.01) {
            problems.add("no extra thrust: " + thrustSea + " vs " + thrustPlain);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void nether_hound_breathes_fire_on_ticks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        if (!THSpecies.NETHER_HOUND.get().fireImmune() || !THSpecies.NIGHTMARE.get().fireImmune() || THSpecies.SEAWOLF.get().fireImmune()
                || EntityType.WOLF.fireImmune()) {
            problems.add("fire immunity of the nether hound and the nightmare only");
        }
        NetherHound hound = helper.spawnWithNoFreeWill(THSpecies.NETHER_HOUND.get(), new BlockPos(5, 1, 5));
        var target = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(5, 1, 8));
        hound.setYRot(0.0F);
        hound.setXRot(0.0F);
        hound.setYHeadRot(0.0F);
        hound.setTarget(target);
        if (hound.breathTarget() != target || !hound.isLookingAt(target)) {
            problems.add("the hound does not look at a target 3 blocks ahead");
        }
        hound.setYRot(180.0F);
        hound.setYHeadRot(180.0F);
        if (hound.isLookingAt(target)) {
            problems.add("the hound looks at a target behind it");
        }
        hound.setYRot(0.0F);
        hound.setYHeadRot(0.0F);
        // the lookup on a target out of its 7 blocks
        var distant = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(5, 1, 15));
        hound.setTarget(distant);
        if (hound.isLookingAt(distant)) {
            problems.add("the hound breathes at 10 blocks");
        }
        hound.setTarget(target);
        // embers on the tick timer (every 2 ticks), none off it
        AABB box = new AABB(helper.absolutePos(new BlockPos(5, 1, 5))).inflate(12.0);
        hound.tickCount = 11;
        hound.aiStep();
        int off = level.getEntitiesOfClass(Ember.class, box).size();
        hound.tickCount = 12;
        hound.aiStep();
        int on = level.getEntitiesOfClass(Ember.class, box).size();
        if (off != 0 || on != 1) {
            problems.add("embers: " + off + " off the beat, " + on + " on it");
        }
        level.getEntitiesOfClass(Ember.class, box).forEach(Entity::discard);
        // an ember on a creature: 1 damage, 4 seconds of fire; none on one that is fire-proof
        var victim = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(8, 1, 5)); // unarmoured: a zombie has armour 2
        victim.setRemainingFireTicks(0);
        float hp = victim.getHealth();
        net.minecraft.world.phys.Vec3 aim = victim.getBoundingBox().getCenter().subtract(hound.getEyePosition()).normalize();
        Ember ember = Ember.launch(level, THSpecies.EMBER.get(), hound, aim);
        level.addFreshEntity(ember);
        for (int i = 0; i < 6 && !ember.isRemoved(); i++) {
            ember.tick();
        }
        if (Math.abs(hp - victim.getHealth() - Ember.DAMAGE) > 0.01F || victim.getRemainingFireTicks() < Ember.FIRE_SECONDS * 20 - 20) {
            problems.add("an ember did " + (hp - victim.getHealth()) + " damage and " + victim.getRemainingFireTicks() + " fire ticks");
        }
        var blaze = helper.spawnWithNoFreeWill(EntityType.BLAZE, new BlockPos(8, 1, 8));
        float blazeHp = blaze.getHealth();
        net.minecraft.world.phys.Vec3 aim2 = blaze.getBoundingBox().getCenter().subtract(hound.getEyePosition()).normalize();
        Ember second = Ember.launch(level, THSpecies.EMBER.get(), hound, aim2);
        level.addFreshEntity(second);
        for (int i = 0; i < 8 && !second.isRemoved(); i++) {
            second.tick();
        }
        if (blaze.getHealth() != blazeHp) {
            problems.add("an ember hurt a blaze");
        }
        // an ember goes out after 20 ticks
        Ember stray = Ember.launch(level, THSpecies.EMBER.get(), hound, new net.minecraft.world.phys.Vec3(0.0, 1.0, 0.0));
        level.addFreshEntity(stray);
        stray.tickCount = Ember.LIFE;
        stray.tick();
        if (!stray.isRemoved()) {
            problems.add("an ember outlived its 20 ticks");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void endersteed_bonuses_and_blink(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Endersteed e = THSpecies.ENDERSTEED.get().create(level);
        double speed = e.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue();
        double jump = e.getAttribute(Attributes.JUMP_STRENGTH).getBaseValue();
        double health = e.getAttribute(Attributes.MAX_HEALTH).getBaseValue();
        e.applyBonuses();
        e.applyBonuses();
        if (!near(e.getAttributeValue(Attributes.MOVEMENT_SPEED), speed * 1.1) || !near(e.getAttributeValue(Attributes.JUMP_STRENGTH), jump * 1.25)
                || !near(e.getAttributeValue(Attributes.MAX_HEALTH), health + 4.0)) {
            problems.add("endersteed bonuses (twice applied): speed " + e.getAttributeValue(Attributes.MOVEMENT_SPEED) + "/" + speed
                    + ", jump " + e.getAttributeValue(Attributes.JUMP_STRENGTH) + "/" + jump + ", health " + e.getAttributeValue(Attributes.MAX_HEALTH) + "/" + health);
        }
        // bug fix: health is +4, never x5; converting a 20-health horse gives 24
        Horse horse = EntityType.HORSE.create(level);
        horse.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
        LivingEntity made = SpeciesConversion.convert(level, horse, id("endersteed"));
        if (!(made instanceof Endersteed) || !near(made.getMaxHealth(), 24.0)) {
            problems.add("a 20-health horse became " + (made == null ? "nothing" : made.getMaxHealth()));
        }
        CompoundTag saved = new CompoundTag();
        made.save(saved);
        Entity back = EntityType.create(saved, level).orElse(null);
        if (!(back instanceof Endersteed b) || !near(b.getMaxHealth(), 24.0)) {
            problems.add("the endersteed's bonuses doubled or vanished on reload: " + (back instanceof LivingEntity l ? l.getMaxHealth() : "gone"));
        }
        // the blink distance: power / 7, at most 14
        if (!near(Endersteed.blinkBlocks(0), 0.0) || !near(Endersteed.blinkBlocks(70), 10.0) || !near(Endersteed.blinkBlocks(100), 14.0)
                || !near(Endersteed.blinkBlocks(250), 14.0)) {
            problems.add("blink distances " + Endersteed.blinkBlocks(70) + " " + Endersteed.blinkBlocks(100));
        }
        floor(helper, 0, 8, 0, 20);
        Endersteed ride = helper.spawnWithNoFreeWill(THSpecies.ENDERSTEED.get(), new BlockPos(3, 1, 2));
        ride.setYRot(0.0F);
        double z0 = ride.getZ();
        double y0 = ride.getY();
        // through a wall
        for (int y = 1; y <= 3; y++) {
            helper.setBlock(new BlockPos(3, y, 5), Blocks.STONE);
            helper.setBlock(new BlockPos(2, y, 5), Blocks.STONE);
            helper.setBlock(new BlockPos(4, y, 5), Blocks.STONE);
        }
        ride.onJumpRelease(70);
        if (!near(ride.getZ() - z0, 10.0) || !near(ride.getY(), y0)) {
            problems.add("the blink moved " + (ride.getZ() - z0) + " forward, " + (ride.getY() - y0) + " up (want 10, 0 through a wall)");
        }
        // facing east it goes along +x? (yaw -90 is east: x grows)
        ride.setYRot(-90.0F);
        double x0 = ride.getX();
        ride.blink(4.0);
        if (!near(ride.getX() - x0, 4.0)) {
            problems.add("a blink to the east moved x by " + (ride.getX() - x0));
        }
        // a blocked landing: nowhere free in the column, nothing happens
        ride.setYRot(0.0F);
        ride.teleportTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1.0, 2.5)).x, helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1.0, 2.5)).y,
                helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1.0, 2.5)).z);
        for (int x = 2; x <= 4; x++) {
            for (int z = 8; z <= 10; z++) {
                for (int y = 1; y <= 6; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
        double bz = ride.getZ();
        if (ride.blink(7.0) || !near(ride.getZ(), bz)) {
            problems.add("it blinked into solid rock");
        }
        // with no rider the server ignores a release report
        ride.handleStartJump(100);
        if (!near(ride.getZ(), bz)) {
            problems.add("a riderless endersteed blinked");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void nightmare_body_lava_and_jump_rules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        floor(helper, 0, 8, 0, 20);
        Nightmare nm = helper.spawnWithNoFreeWill(THSpecies.NIGHTMARE.get(), new BlockPos(3, 1, 3));
        if (!nm.canStandOnFluid(Fluids.LAVA.defaultFluidState()) || nm.canStandOnFluid(Fluids.WATER.defaultFluidState())) {
            problems.add("the nightmare stands on lava, and only on lava");
        }
        Endersteed plain = THSpecies.ENDERSTEED.get().create(level);
        if (plain.canStandOnFluid(Fluids.LAVA.defaultFluidState())) {
            problems.add("an endersteed stands on lava");
        }
        // grass under it becomes dirt; leaves, web, vine and a flower in its cell and the one above are burnt away
        BlockPos feet = nm.blockPosition();
        level.setBlock(feet.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
        level.setBlock(feet, Blocks.COBWEB.defaultBlockState(), 3);
        level.setBlock(feet.above(), Blocks.OAK_LEAVES.defaultBlockState(), 3);
        nm.tick();
        if (!level.getBlockState(feet.below()).is(Blocks.DIRT)) {
            problems.add("grass under the nightmare stayed " + level.getBlockState(feet.below()));
        }
        if (!level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()) {
            problems.add("web and leaves were not burnt: " + level.getBlockState(feet) + " " + level.getBlockState(feet.above()));
        }
        if (!Nightmare.burnable(Blocks.VINE.defaultBlockState()) || !Nightmare.burnable(Blocks.DANDELION.defaultBlockState())
                || Nightmare.burnable(Blocks.STONE.defaultBlockState()) || Nightmare.burnable(Blocks.WATER.defaultBlockState())) {
            problems.add("burnable blocks");
        }
        // over lava it never falls and in lava it floats up (0.1 a tick, at most 0.25)
        level.setBlock(feet.below(), Blocks.LAVA.defaultBlockState(), 3);
        nm.setDeltaMovement(0.0, -0.5, 0.0);
        nm.fallDistance = 4.0F;
        nm.tick();
        if (nm.fallDistance != 0.0F) {
            problems.add("it accumulated fall damage over lava");
        }
        // jump rules: below 90 it is the Endersteed's blink, 90 and over the plane shift
        double z0 = nm.getZ();
        floor(helper, 0, 8, 0, 20);
        nm.teleportTo(nm.getX(), helper.absoluteVec(new net.minecraft.world.phys.Vec3(0, 1, 0)).y, helper.absoluteVec(new net.minecraft.world.phys.Vec3(0, 1, 3.5)).z);
        nm.setYRot(0.0F);
        z0 = nm.getZ();
        nm.onJumpRelease(63);
        if (!near(nm.getZ() - z0, 9.0)) {
            problems.add("a jump of 63 blinked " + (nm.getZ() - z0) + " (want 9)");
        }
        // destinations
        if (Nightmare.destination(level) == null || Nightmare.destination(level).dimension() != net.minecraft.world.level.Level.NETHER) {
            problems.add("the overworld's destination is not the nether");
        }
        ServerLevel nether = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        if (nether != null) {
            if (Nightmare.destination(nether) == null || Nightmare.destination(nether).dimension() != net.minecraft.world.level.Level.OVERWORLD) {
                problems.add("the nether's destination is not the overworld");
            }
            net.minecraft.world.phys.Vec3 hole = Nightmare.findHole(nether, 20.0, 60.0, 20.0, Nightmare.SEARCH_RADIUS);
            if (hole == null) {
                problems.add("no hole found in the nether near (20, 60, 20)");
            } else {
                BlockPos floorPos = BlockPos.containing(hole).below();
                if (Math.abs(hole.x - 20.0) > 17.0 || Math.abs(hole.z - 20.0) > 17.0) {
                    problems.add("the hole is outside the search radius: " + hole);
                }
                if (hole.y > nether.getLogicalHeight() - 5) {
                    problems.add("the hole is under the roof of the nether? " + hole);
                }
                if (!nether.getFluidState(floorPos).isEmpty() || nether.getBlockState(floorPos).is(Blocks.LAVA) || nether.getBlockState(floorPos).isAir()) {
                    problems.add("the hole's floor is " + nether.getBlockState(floorPos));
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH, timeoutTicks = 400)
    public static void nightmare_plane_shift_carries_the_horse_and_any_rider(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        ServerLevel nether = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        if (nether == null) {
            helper.succeed();
            return;
        }
        floor(helper, 0, 8, 0, 20);
        Nightmare nm = helper.spawnWithNoFreeWill(THSpecies.NIGHTMARE.get(), new BlockPos(3, 1, 3));
        // a rider that is not a player: the original cast it to a player and crashed
        var rider = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(3, 1, 3));
        rider.startRiding(nm, true);
        java.util.UUID horseId = nm.getUUID();
        java.util.UUID riderId = rider.getUUID();
        boolean shifted = nm.planeShift(level);
        if (!shifted) {
            problems.add("the plane shift found no way through");
        } else {
            Entity arrived = nether.getEntity(horseId);
            Entity rider2 = nether.getEntity(riderId);
            if (!(arrived instanceof Nightmare)) {
                problems.add("the nightmare did not arrive in the nether");
            } else {
                if (rider2 == null || rider2.getVehicle() != arrived) {
                    problems.add("its passenger did not ride along: " + rider2);
                }
                arrived.discard();
            }
            if (rider2 != null) {
                rider2.discard();
            }
            if (level.getEntity(horseId) != null && !level.getEntity(horseId).isRemoved()) {
                problems.add("the nightmare is still in the overworld");
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void zombie_and_skeletal_horses_keep_their_bonuses(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        // a trained horse: 20 health, 0.2 speed (non-default bases survive), plus the infusion's bonus
        for (String kind : new String[]{"zombie_horse", "skeleton_horse"}) {
            Horse horse = EntityType.HORSE.create(level);
            horse.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
            horse.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.2);
            horse.setHealth(20.0F);
            LivingEntity made = SpeciesConversion.convert(level, horse, ResourceLocation.withDefaultNamespace(kind));
            boolean zombie = kind.equals("zombie_horse");
            if (made == null || !made.getType().is(net.minecraft.tags.EntityTypeTags.UNDEAD)) {
                problems.add(kind + " is not undead: " + made);
                continue;
            }
            double wantHealth = zombie ? 40.0 : 20.0;
            double wantSpeed = zombie ? 0.2 : 0.3;
            if (!near(made.getMaxHealth(), wantHealth) || !near(made.getAttributeValue(Attributes.MOVEMENT_SPEED), wantSpeed)) {
                problems.add(kind + ": health " + made.getMaxHealth() + " (want " + wantHealth + "), speed " + made.getAttributeValue(Attributes.MOVEMENT_SPEED) + " (want " + wantSpeed + ")");
            }
            // the bonus is saved: it survives a reload and is not doubled
            CompoundTag tag = new CompoundTag();
            made.save(tag);
            Entity back = EntityType.create(tag, level).orElse(null);
            if (!(back instanceof LivingEntity l) || !near(l.getMaxHealth(), wantHealth) || !near(l.getAttributeValue(Attributes.MOVEMENT_SPEED), wantSpeed)) {
                problems.add(kind + " lost its bonus on reload");
            }
            UndeadHorses.applyBonus(made);
            if (!near(made.getMaxHealth(), wantHealth) || !near(made.getAttributeValue(Attributes.MOVEMENT_SPEED), wantSpeed)) {
                problems.add(kind + " doubled its bonus");
            }
        }
        // an untouched horse (the default 53 health) takes the zombie horse's own base
        LivingEntity def = SpeciesConversion.convert(level, EntityType.HORSE.create(level), ResourceLocation.withDefaultNamespace("zombie_horse"));
        if (def == null || !near(def.getMaxHealth(), 35.0)) {
            problems.add("a default horse became a zombie horse with " + (def == null ? "nothing" : def.getMaxHealth()) + " health (want 15 + 20)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "big", batch = BATCH)
    public static void a_plain_horse_cannot_be_infused_to_a_nightmare(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        BlockPos c = vat(helper);
        VatBlockEntity be = be(helper, c);
        CreatureInfusionRecipe nightmare = (CreatureInfusionRecipe) level.getRecipeManager().byKey(id("creature_infusion/nightmare")).get().value();
        List<ItemStack> items = new ArrayList<>();
        nightmare.components().forEach(i -> items.add(i.getItems()[0].copy()));
        layout(helper, c, items);
        ServerPlayer p = player(helper, true);
        CompoundTag horse = new CompoundTag();
        EntityType.HORSE.create(level).save(horse);
        be.setOccupant(horse);
        if (be.startInfusion(level, p)) {
            problems.add("the nightmare recipe started on a plain horse");
        }
        CompoundTag steed = new CompoundTag();
        THSpecies.ENDERSTEED.get().create(level).save(steed);
        be.setOccupant(steed);
        if (!be.startInfusion(level, p)) {
            problems.add("the nightmare recipe did not start on an endersteed");
        }
        TestSupport.done(helper, problems);
    }
}