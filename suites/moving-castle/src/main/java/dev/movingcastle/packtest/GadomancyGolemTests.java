package dev.movingcastle.packtest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.leclowndu93150.thaumaturge.api.golems.accessory.GolemAccessories;
import com.leclowndu93150.thaumaturge.api.golems.accessory.GolemAccessory;
import com.leclowndu93150.thaumaturge.api.golems.parts.GolemMaterial;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.content.golem.GolemProperties;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionInput;
import com.leclowndu93150.thaumaturge.content.infusion.InfusionJobRecipe;
import com.leclowndu93150.thaumaturge.registry.TTEntities;
import com.leclowndu93150.thaumaturge.registry.TTGolemParts;
import com.leclowndu93150.thaumaturge.registry.TTGolemTraits;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.gadomancy.golem.GolemShieldEvents;
import dev.movingcastle.gadomancy.golem.RunicGolemShield;
import dev.movingcastle.gadomancy.registry.GGolems;
import dev.movingcastle.gadomancy.registry.GItems;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * G2-1 (golems): the Silverwood material, the frame and girdle infusions, the Runic Golem Girdle accessory with its shield
 * (limit, whole-point absorption, recharge by ticks, excluded damage), and the four research entries.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class GadomancyGolemTests {
    private static final String BATCH = "gadomancy_g2";
    private static final String NS = "gadomancy";
    private static final float EPS = 0.06F;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("packtest");

    private GadomancyGolemTests() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    /** A commissioned host golem of the material, full health, standing in the test. */
    private static EntityThaumaturgeGolem golem(GameTestHelper helper, GolemMaterial material) {
        ServerLevel level = helper.getLevel();
        EntityThaumaturgeGolem golem = TTEntities.THAUMATURGE_GOLEM.get().create(level);
        golem.setValidSpawn();
        golem.applyBuild(GolemProperties.createDefault().withMaterial(material));
        golem.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1.0, 2.5)));
        level.addFreshEntity(golem);
        golem.setHealth(golem.getMaxHealth());
        return golem;
    }

    /**
     * Fits the girdle through the host's own {@code addAccessory} (what a right-click by the owner calls): a test player is not in the
     * level's entity lookup, so the host's owner check would refuse the click.
     */
    private static boolean wearGirdle(GameTestHelper helper, EntityThaumaturgeGolem golem, List<String> problems) {
        try {
            var method = EntityThaumaturgeGolem.class.getDeclaredMethod("addAccessory", GolemAccessory.class, ItemStack.class);
            method.setAccessible(true);
            ItemStack girdle = new ItemStack(GItems.RUNIC_GOLEM_GIRDLE.get());
            GolemAccessory accessory = GolemAccessories.forItem(girdle).orElseThrow();
            boolean added = (Boolean) method.invoke(golem, accessory, girdle);
            if (!added) {
                problems.add("the host refused to fit the girdle");
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            problems.add("fitting the girdle: " + e);
        }
        boolean worn = golem.getAccessories().contains(GolemShieldEvents.RUNIC_GIRDLE);
        if (!worn) {
            problems.add("the girdle is not among the golem's accessories: " + golem.getAccessories());
        }
        return worn;
    }

    /** Sets the shield to exactly {@code charge} points (the original's setCharge). */
    private static void setCharge(EntityThaumaturgeGolem golem, float charge) {
        long now = golem.level().getGameTime();
        long last = now - Math.round(charge / RunicGolemShield.RECHARGE_PER_TICK);
        golem.updateAccessoryState(RunicGolemShield.BEHAVIOR, old -> last);
    }

    private static DamageSource generic(ServerLevel level) {
        return level.damageSources().generic();
    }

    /** Health 6, armour 4, damage 1, trait light; research gate; base component the frame; texture the host silverwood planks. */
    @GameTest(batch = BATCH, template = "empty")
    public static void silverwood_material_is_registered_with_the_decided_numbers(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        GolemMaterial m = TTGolemParts.materials().get(id("silverwood"));
        if (m == null) {
            problems.add("gadomancy:silverwood is not in the golem material registry");
            TestSupport.done(helper, problems);
            return;
        }
        if (m != GGolems.SILVERWOOD.get()) {
            problems.add("the registry entry is not our holder's value");
        }
        if (m.healthMod() != 6 || m.armor() != 4 || m.damage() != 1) {
            problems.add("health/armour/damage " + m.healthMod() + "/" + m.armor() + "/" + m.damage() + ", want 6/4/1");
        }
        if (m.traits().size() != 1 || m.traits().get(0).value() != TTGolemTraits.LIGHT.get()) {
            problems.add("traits are " + m.traits() + ", want [light]");
        }
        if (!m.research().equals(List.of(id("golem_silverwood")))) {
            problems.add("research is " + m.research());
        }
        if (!m.texture().equals(ResourceLocation.fromNamespaceAndPath("thaumaturge", "textures/block/plank_silverwood.png"))) {
            problems.add("texture is " + m.texture());
        }
        if (m.base().getItem() != GItems.SILVERWOOD_GOLEM_FRAME.get()) {
            problems.add("base component is " + m.base());
        }
        if (m.mechanism().getItem() != TTItems.MECHANISM_SIMPLE.get()) {
            problems.add("mechanism component is " + m.mechanism());
        }
        // the builder bill: how the host consumes componentBase (two for the body, one per base slot of the parts)
        GolemProperties props = GolemProperties.createDefault().withMaterial(m);
        int frames = 0;
        for (ItemStack s : props.components()) {
            if (s.getItem() == GItems.SILVERWOOD_GOLEM_FRAME.get()) {
                frames += s.getCount();
            }
        }
        LOG.info("Pack test info: silverwood default golem bill uses {} frames", frames);
        if (frames < 2) {
            problems.add("the default silverwood golem's bill has only " + frames + " frames");
        }
        if (!props.hasTrait(TTGolemTraits.LIGHT.get())) {
            problems.add("a silverwood golem build is not light");
        }
        TestSupport.done(helper, problems);
    }

    /** Both infusions load and match their ring, give their item, and are gated on their research entry. */
    @GameTest(batch = BATCH, template = "empty")
    public static void frame_and_girdle_infusions_load_with_their_gates(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var manager = level.getRecipeManager();

        ItemStack log = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:log_silverwood")));
        List<ItemStack> ring = new ArrayList<>(List.of(new ItemStack(TTItems.PRIMAL_CHARM.get()), new ItemStack(TTItems.SALIS_MUNDUS.get()),
                new ItemStack(TTItems.CURIO_KNOWLEDGE.get()), new ItemStack(TTItems.QUICKSILVER.get()), new ItemStack(TTItems.SALIS_MUNDUS.get()),
                new ItemStack(TTItems.CURIO_KNOWLEDGE.get()), new ItemStack(TTItems.QUICKSILVER.get())));
        var frame = manager.byKey(id("infusion/silverwood_golem_frame")).orElse(null);
        if (frame == null || !(frame.value() instanceof InfusionJobRecipe recipe)) {
            problems.add("infusion/silverwood_golem_frame is missing");
        } else {
            if (!recipe.matches(new InfusionInput(log, ring), level)) {
                problems.add("the frame infusion does not match log + charm + 2 salis + 2 curiosity + 2 quicksilver");
            }
            if (recipe.matches(new InfusionInput(new ItemStack(net.minecraft.world.item.Items.OAK_LOG), ring), level)) {
                problems.add("the frame infusion accepts an oak log");
            }
            if (recipe.matches(new InfusionInput(log, new ArrayList<>(ring.subList(1, 7))), level)) {
                problems.add("the frame infusion matches without the primal charm");
            }
            ItemStack out = recipe.jobResult(new InfusionInput(log, ring), net.minecraft.util.RandomSource.create(0L), level.registryAccess());
            if (out.getItem() != GItems.SILVERWOOD_GOLEM_FRAME.get()) {
                problems.add("the frame infusion gives " + out);
            }
        }
        ItemStack belt = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumaturge:girdle_fancy")));
        List<ItemStack> salis = new ArrayList<>(List.of(new ItemStack(TTItems.SALIS_MUNDUS.get()), new ItemStack(TTItems.SALIS_MUNDUS.get())));
        var girdle = manager.byKey(id("infusion/runic_golem_girdle")).orElse(null);
        if (girdle == null || !(girdle.value() instanceof InfusionJobRecipe recipe)) {
            problems.add("infusion/runic_golem_girdle is missing");
        } else {
            if (!recipe.matches(new InfusionInput(belt, salis), level)) {
                problems.add("the girdle infusion does not match a fancy belt + 2 salis mundus");
            }
            if (recipe.matches(new InfusionInput(belt, new ArrayList<>(salis.subList(1, 2))), level)) {
                problems.add("the girdle infusion matches with one salis mundus");
            }
            ItemStack out = recipe.jobResult(new InfusionInput(belt, salis), net.minecraft.util.RandomSource.create(0L), level.registryAccess());
            if (out.getItem() != GItems.RUNIC_GOLEM_GIRDLE.get()) {
                problems.add("the girdle infusion gives " + out);
            }
        }
        // gates, from the shipped JSON (stage 1 of the matching entry: the page that shows the recipe)
        var resources = level.getServer().getResourceManager();
        for (String[] g : new String[][] {{"silverwood_golem_frame", "golem_silverwood"}, {"runic_golem_girdle", "golem_runic_shield"}}) {
            JsonObject json = readJson(resources, id("recipe/infusion/" + g[0] + ".json"), problems);
            if (json != null) {
                JsonObject research = json.getAsJsonObject("research");
                if (research == null || !research.get("entry").getAsString().equals(NS + ":" + g[1])) {
                    problems.add(g[0] + " gate is " + research + ", want " + g[1]);
                }
                if (research != null && research.has("stage") && research.get("stage").getAsInt() != 1) {
                    problems.add(g[0] + " gate stage is " + research.get("stage"));
                }
            }
        }
        TestSupport.done(helper, problems);
    }

    private static JsonObject readJson(net.minecraft.server.packs.resources.ResourceManager resources, ResourceLocation rl, List<String> problems) {
        var res = resources.getResource(rl);
        if (res.isEmpty()) {
            problems.add("resource " + rl + " is not loaded");
            return null;
        }
        try (var in = new InputStreamReader(res.get().open())) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (Exception e) {
            problems.add(rl + ": " + e);
            return null;
        }
    }

    /** The item binds through the host data map; the accessory has no bonuses, group "other", and our behaviour. */
    @GameTest(batch = BATCH, template = "empty")
    public static void girdle_binds_as_a_golem_accessory(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        GolemAccessory acc = GolemAccessories.forItem(new ItemStack(GItems.RUNIC_GOLEM_GIRDLE.get())).orElse(null);
        if (acc == null) {
            problems.add("the girdle item is not bound to an accessory (data map thaumaturge:golem_accessory)");
        } else {
            if (acc != GolemShieldEvents.RUNIC_GIRDLE || !acc.id().equals(id("runic_golem_girdle"))) {
                problems.add("bound accessory is " + acc.id());
            }
            if (!acc.group().equals(GolemAccessory.Group.NONE)) {
                problems.add("group is " + acc.group());
            }
            if (acc.healthBonus() != 0 || acc.armorBonus() != 0 || acc.rangeFactor() != 1.0F || acc.speedFactor() != 1.0F
                    || acc.regenFactor() != 1.0F || acc.killCredit()) {
                problems.add("the accessory carries stat bonuses: " + acc);
            }
            if (acc.behavior().isEmpty() || acc.behavior().get() != RunicGolemShield.BEHAVIOR) {
                problems.add("the accessory has no shield behaviour");
            }
        }
        EntityThaumaturgeGolem golem = golem(helper, GGolems.SILVERWOOD.get());
        if (wearGirdle(helper, golem, problems)) {
            if (golem.accessoryState(RunicGolemShield.BEHAVIOR).isEmpty()) {
                problems.add("a golem wearing the girdle has no shield state");
            } else if (RunicGolemShield.charge(golem) > EPS) {
                problems.add("a freshly fitted girdle starts with charge " + RunicGolemShield.charge(golem));
            }
            // the shield state survives a save and load
            setCharge(golem, 3.0F);
            CompoundTag tag = new CompoundTag();
            golem.saveWithoutId(tag);
            EntityThaumaturgeGolem copy = TTEntities.THAUMATURGE_GOLEM.get().create(helper.getLevel());
            copy.load(tag);
            if (copy.accessoryState(RunicGolemShield.BEHAVIOR).isEmpty() || !copy.accessoryState(RunicGolemShield.BEHAVIOR).equals(golem.accessoryState(RunicGolemShield.BEHAVIOR))) {
                problems.add("the shield state did not survive save and load: " + copy.accessoryState(RunicGolemShield.BEHAVIOR));
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Silverwood: the limit is max health; any other golem: max health / 2.6 (truncated). */
    @GameTest(batch = BATCH, template = "empty")
    public static void shield_limit_is_larger_for_silverwood(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        EntityThaumaturgeGolem silver = golem(helper, GGolems.SILVERWOOD.get());
        EntityThaumaturgeGolem iron = golem(helper, TTGolemParts.IRON.get());
        EntityThaumaturgeGolem wood = golem(helper, TTGolemParts.WOOD.get());
        wearGirdle(helper, silver, problems);
        wearGirdle(helper, iron, problems);
        wearGirdle(helper, wood, problems);
        int want = (int) silver.getMaxHealth();
        if (RunicGolemShield.limit(silver) != want) {
            problems.add("silverwood limit " + RunicGolemShield.limit(silver) + ", want max health " + want);
        }
        int wantIron = (int) ((double) iron.getMaxHealth() / 2.6);
        if (RunicGolemShield.limit(iron) != wantIron) {
            problems.add("iron limit " + RunicGolemShield.limit(iron) + ", want " + wantIron + " (max health " + iron.getMaxHealth() + ")");
        }
        int wantWood = (int) ((double) wood.getMaxHealth() / 2.6);
        if (RunicGolemShield.limit(wood) != wantWood) {
            problems.add("wood limit " + RunicGolemShield.limit(wood) + ", want " + wantWood);
        }
        if (RunicGolemShield.limit(silver) <= RunicGolemShield.limit(wood)) {
            problems.add("silverwood's shield is not larger than a wooden golem's");
        }
        LOG.info("Pack test info: shield limits silverwood {} wood {} iron {}",
                RunicGolemShield.limit(silver), RunicGolemShield.limit(wood), RunicGolemShield.limit(iron));
        // the charge never passes the limit, however long the golem has waited
        silver.updateAccessoryState(RunicGolemShield.BEHAVIOR, old -> 0L);
        if (RunicGolemShield.charge(silver) > want + EPS) {
            problems.add("charge " + RunicGolemShield.charge(silver) + " passed the limit " + want);
        }
        TestSupport.done(helper, problems);
    }

    /** Whole points absorb first; the rest passes; a fraction under one point never absorbs; no girdle, no change. */
    @GameTest(batch = BATCH, template = "empty")
    public static void shield_absorbs_whole_points_and_passes_the_rest(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        EntityThaumaturgeGolem golem = golem(helper, GGolems.SILVERWOOD.get());
        float bare = RunicGolemShield.absorb(golem, 4.0F, generic(level));
        if (bare != 4.0F) {
            problems.add("a golem without the girdle changed damage 4 to " + bare);
        }
        if (!wearGirdle(helper, golem, problems)) {
            TestSupport.done(helper, problems);
            return;
        }
        int limit = RunicGolemShield.limit(golem);
        if (limit < 6) {
            problems.add("shield limit " + limit + " is too small for this test");
            TestSupport.done(helper, problems);
            return;
        }
        // under one point: nothing absorbed, nothing spent
        setCharge(golem, 0.8F);
        float a = RunicGolemShield.absorb(golem, 3.0F, generic(level));
        if (a != 3.0F || Math.abs(RunicGolemShield.charge(golem) - 0.8F) > EPS) {
            problems.add("charge 0.8 absorbed: left " + a + ", charge now " + RunicGolemShield.charge(golem));
        }
        // 5.5 charge, damage 2: all absorbed, 3.5 remain
        setCharge(golem, 5.5F);
        float b = RunicGolemShield.absorb(golem, 2.0F, generic(level));
        if (b != 0.0F || Math.abs(RunicGolemShield.charge(golem) - 3.5F) > EPS) {
            problems.add("charge 5.5, damage 2: left " + b + ", charge now " + RunicGolemShield.charge(golem) + " (want 0 and 3.5)");
        }
        // 5.5 charge, damage 8: five whole points absorbed, 3 pass, the 0.5 fraction remains
        setCharge(golem, 5.5F);
        float c = RunicGolemShield.absorb(golem, 8.0F, generic(level));
        if (Math.abs(c - 3.0F) > 1.0E-4F || Math.abs(RunicGolemShield.charge(golem) - 0.5F) > EPS) {
            problems.add("charge 5.5, damage 8: left " + c + ", charge now " + RunicGolemShield.charge(golem) + " (want 3 and 0.5)");
        }
        // a real hit through the damage event: absorbed in full when charged (health unchanged), taken when not
        setCharge(golem, (float) limit);
        float health = golem.getHealth();
        golem.hurt(generic(level), 2.0F);
        if (golem.getHealth() != health) {
            problems.add("a charged golem lost health to a generic hit: " + health + " -> " + golem.getHealth());
        }
        if (RunicGolemShield.charge(golem) > limit - 1.5F) {
            problems.add("the hit did not spend charge: " + RunicGolemShield.charge(golem) + " of " + limit);
        }
        golem.invulnerableTime = 0;
        setCharge(golem, 0.0F);
        golem.hurt(generic(level), 2.0F);
        if (golem.getHealth() >= health) {
            problems.add("an empty shield still absorbed a real hit");
        }
        TestSupport.done(helper, problems);
    }

    /** 0.02 per tick: charge after n ticks is n x 0.02 (here 25 ticks = 0.5 more). */
    @GameTest(batch = BATCH, template = "empty")
    public static void shield_recharges_by_ticks(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        EntityThaumaturgeGolem golem = golem(helper, GGolems.SILVERWOOD.get());
        if (!wearGirdle(helper, golem, problems)) {
            TestSupport.done(helper, problems);
            return;
        }
        setCharge(golem, 2.0F);
        float before = RunicGolemShield.charge(golem);
        helper.runAfterDelay(50, () -> {
            float after = RunicGolemShield.charge(golem);
            if (Math.abs((after - before) - 1.0F) > EPS) {
                problems.add("50 ticks added " + (after - before) + ", want 1.0 (0.02 per tick)");
            }
            TestSupport.done(helper, problems);
        });
    }

    /** Drowning, wither, falling out of the world and starvation pass through (user Q5); a generic hit and a fire hit do not. */
    @GameTest(batch = BATCH, template = "empty")
    public static void shield_ignores_drowning_wither_void_and_starvation(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        EntityThaumaturgeGolem golem = golem(helper, GGolems.SILVERWOOD.get());
        if (!wearGirdle(helper, golem, problems)) {
            TestSupport.done(helper, problems);
            return;
        }
        setCharge(golem, (float) RunicGolemShield.limit(golem));
        float charged = RunicGolemShield.charge(golem);
        var sources = new DamageSource[] {level.damageSources().drown(), level.damageSources().wither(),
                level.damageSources().fellOutOfWorld(), level.damageSources().starve()};
        for (DamageSource s : sources) {
            float left = RunicGolemShield.absorb(golem, 2.0F, s);
            if (left != 2.0F || Math.abs(RunicGolemShield.charge(golem) - charged) > EPS) {
                problems.add(s.getMsgId() + " was absorbed: left " + left + ", charge " + RunicGolemShield.charge(golem) + " of " + charged);
            }
        }
        for (DamageSource s : new DamageSource[] {generic(level), level.damageSources().inFire(), level.damageSources().magic(),
                level.damageSources().mobAttack(golem)}) {
            setCharge(golem, (float) RunicGolemShield.limit(golem));
            float left = RunicGolemShield.absorb(golem, 1.0F, s);
            if (left != 0.0F) {
                problems.add(s.getMsgId() + " was not absorbed: left " + left);
            }
        }
        // through the event: drowning damages a fully charged golem
        setCharge(golem, (float) RunicGolemShield.limit(golem));
        float health = golem.getHealth();
        golem.hurt(level.damageSources().drown(), 2.0F);
        if (golem.getHealth() >= health) {
            problems.add("a drowning hit did not damage a charged golem");
        }
        TestSupport.done(helper, problems);
    }

    /** The four entries load, sit where the brief says, and every parent is a real entry. */
    @GameTest(batch = BATCH, template = "empty")
    public static void golem_research_entries_load_with_parents(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var resources = helper.getLevel().getServer().getResourceManager();
        Object[][] want = {
                {"golem_silverwood", 1, -2, List.of("thaumaturge:mat_stud_wood")},
                {"golem_runic_shield", 0, 0, List.of("gadomancy:golem_silverwood", "thaumaturge:runic_shielding", "thaumaturge:golem_accessories")},
                {"golem_bodyguard", 5, -3, List.of("thaumaturge:seal_guard", "thaumaturge:golem_direct", "thaumaturge:elemental_tools", "thaumaturge:boots_traveller")},
                {"golem_break", 3, -3, List.of("thaumaturge:seal_harvest", "thaumaturge:elemental_tools")}};
        for (Object[] w : want) {
            String name = (String) w[0];
            JsonObject json = readJson(resources, id("thaumaturge/research_entry/" + name + ".json"), problems);
            if (json == null) {
                continue;
            }
            if (!json.get("category").getAsString().equals("gadomancy:gadomancy")) {
                problems.add(name + " is not in the gadomancy tab");
            }
            if (json.get("column").getAsInt() != (Integer) w[1] || json.get("row").getAsInt() != (Integer) w[2]) {
                problems.add(name + " is at " + json.get("column") + "," + json.get("row"));
            }
            List<String> parents = new ArrayList<>();
            json.getAsJsonArray("parents").forEach(p -> parents.add(p.getAsString()));
            if (!parents.equals(w[3])) {
                problems.add(name + " parents " + parents + ", want " + w[3]);
            }
            for (String p : parents) {
                ResourceLocation pid = ResourceLocation.parse(p);
                if (resources.getResource(pid.withPath("thaumaturge/research_entry/" + pid.getPath() + ".json")).isEmpty()) {
                    problems.add(name + " parent " + p + " is not a loaded research entry");
                }
            }
            boolean hidden = false;
            if (json.has("meta")) {
                for (var m : json.getAsJsonArray("meta")) {
                    hidden |= m.getAsString().equals("hidden");
                }
            }
            if (!hidden) {
                problems.add(name + " is not concealed");
            }
        }
        TestSupport.done(helper, problems);
    }
}
